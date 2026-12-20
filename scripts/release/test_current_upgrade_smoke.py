from copy import deepcopy
from datetime import date, datetime, timezone
from unittest.mock import patch
import base64
import hashlib
import json
from pathlib import Path
import sqlite3
import tempfile
import unittest
from zipfile import ZipFile

from current_upgrade_smoke import fixture, prepare, published_schema, select_source, select_sources
from room_schema import database_version, latest_export, local_schema_version
from upgrade_fixture_tool import (UpgradeFixtureError,
                                  validate_current_smoke, verify_source, verify_upgrade_evidence)

ROOT = Path(__file__).resolve().parents[2]


class CurrentUpgradeSmokeTest(unittest.TestCase):
    def setUp(self):
        temporary = tempfile.TemporaryDirectory()
        self.addCleanup(temporary.cleanup)
        self.root = Path(temporary.name)
        self.plan = dict(repository="owner/repo", tagPrefix="forest-offline-", versionCode=1017301,
                         packageName="de.thonktank.autosecretary", apkAsset="AutoSecretary.apk",
                         metadataAsset="release-metadata.json", signerSha256="a" * 64)
        self.release = dict(tag_name="forest-offline-1017201", target_commitish="b" * 40,
                            draft=False, prerelease=False,
                            assets=[dict(name=self.plan[k]) for k in ("apkAsset", "metadataAsset")])
        self.tag = dict(ref="refs/tags/forest-offline-1017201", object=dict(type="commit", sha="b" * 40))
        self.apk = self.root / "AutoSecretary.apk"
        self.apk.write_bytes(b"synthetic apk bytes; cryptographic certificate checked by Android tooling")
        self.metadata = self.root / "release-metadata.json"
        self.metadata.write_text(json.dumps(dict(
            schemaVersion=1, versionCode=1017201, versionName="0.2.172",
            packageName=self.plan["packageName"], apkAsset=self.apk.name,
            apkSizeBytes=self.apk.stat().st_size, sha256=hashlib.sha256(self.apk.read_bytes()).hexdigest(),
            signerSha256=self.plan["signerSha256"], commitSha="b" * 40)))
        self.target_version = local_schema_version(ROOT / "app/schemas")
        self.source_version = json.loads((ROOT / "release/upgrade-baseline.json").read_text())["databaseVersion"]
        self.scenario = json.loads(
            (ROOT / "release/current-smoke/scenario.json").read_text())

    def build(self, **overrides):
        arguments = dict(plan=self.plan, release=self.release, tag_ref=self.tag,
                         metadata_path=self.metadata, apk_path=self.apk,
                         source_version=self.source_version,
                         target_version=self.target_version, scenario=self.scenario, day=date(2026, 9, 12))
        arguments.update(overrides)
        return fixture(**arguments)


    def test_upgrade_evidence_binds_producer_probe_and_exact_fixture(self):
        fixture_data = self.build(day=date(2031, 6, 17))
        external = self.root / f"{fixture_data['id']}.json"
        original = json.dumps(fixture_data).encode()
        external.write_bytes(original)
        asset = f"assets/{external.name}"
        probe = self.root / "probe.apk"
        context = dict(run_id="42", run_attempt="1", commit="a" * 40,
                       candidate_apk_sha256="b" * 64)

        def write_probe(entries):
            with ZipFile(probe, "w") as archive:
                for name, value in entries:
                    archive.writestr(name, value)

        def binding():
            return dict(run_id=context["run_id"], run_attempt=context["run_attempt"],
                        commit_sha=context["commit"],
                        candidate_apk_sha256=context["candidate_apk_sha256"],
                        probe_apk_sha256=hashlib.sha256(probe.read_bytes()).hexdigest())

        write_probe([(asset, original)])
        valid = binding()
        verify_upgrade_evidence(valid, probe, external, **context)
        for field in valid:
            for wrong in (None, "2" if field == "run_attempt" else "wrong"):
                with self.subTest(field=field, wrong=wrong), self.assertRaises(UpgradeFixtureError):
                    invalid = dict(valid)
                    if wrong is None:
                        del invalid[field]
                    else:
                        invalid[field] = wrong
                    verify_upgrade_evidence(invalid, probe, external, **context)

        with self.assertRaises(UpgradeFixtureError):
            verify_upgrade_evidence(valid, probe, external, **dict(context, run_attempt="2"))

        different_day = json.dumps(self.build(day=date(2031, 6, 18))).encode()
        self.assertNotEqual(original, different_day)
        external.write_bytes(different_day)
        with self.assertRaises(UpgradeFixtureError):
            verify_upgrade_evidence(valid, probe, external, **context)
        external.write_bytes(original)
        for entries in ([], [(asset, different_day)]):
            write_probe(entries)
            with self.assertRaises(UpgradeFixtureError):
                verify_upgrade_evidence(binding(), probe, external, **context)
        with self.assertWarns(UserWarning):
            write_probe([(asset, original), (asset, original)])
        with self.assertRaises(UpgradeFixtureError):
            verify_upgrade_evidence(binding(), probe, external, **context)
        write_probe([(asset, original), ("extra", b"different probe")])
        with self.assertRaises(UpgradeFixtureError):
            verify_upgrade_evidence(valid, probe, external, **context)

    def test_current_work_and_placement_share_the_bound_day_without_rewriting_history(self):
        before = deepcopy(self.scenario)
        for day in ("2026-09-12", "2031-06-18"):
            result = self.build(day=date.fromisoformat(day))
            seeded = {(entry["table"], row["id"]): row
                      for entry in result["seed"] for row in entry["rows"] if "id" in row}
            expected = {(entry["table"], entry["where"]["id"]): entry["values"]
                        for entry in result["expectedTarget"] if "id" in entry["where"] and "values" in entry}
            for rows in (seeded, expected):
                self.assertEqual(day, rows["occurrences", "current-smoke-open"]["scheduledOn"])
                self.assertEqual(day, rows["today_placements", "current-smoke-open"]["displayOn"])
                self.assertEqual("2000-01-01", rows["occurrences", "current-smoke-history"]["scheduledOn"])
                self.assertEqual("COMPLETED", rows["occurrences", "current-smoke-history"]["state"])
                self.assertEqual("COLLAPSE", rows["tasks", "current-smoke-task"]["missedOccurrenceMode"])
            self.assertNotIn("${TODAY}", json.dumps(result))
        self.assertEqual(before, self.scenario)

    def test_current_smoke_keeps_its_explicit_contract_across_a_schema_upgrade(self):
        result = self.build()
        self.assertEqual(self.source_version, result["source"]["databaseVersion"])
        self.assertEqual(self.target_version, result["targetDatabaseVersion"])
        validate_current_smoke(result)
        with self.assertRaises(UpgradeFixtureError):
            self.build(target_version=self.target_version + 1)
        result["kind"] = "historical"
        with self.assertRaises(UpgradeFixtureError):
            validate_current_smoke(result)

    def test_package_binds_both_sources_to_one_scenario_day(self):
        plan = dict(self.plan, upgradeFromTag=self.release["tag_name"], versionCode=1017401)
        latest = dict(self.release, tag_name="forest-offline-1017301", target_commitish="d" * 40)
        baseline = {key: value for key, value in self.build()["source"].items()
                    if key in {"tag", "commitSha", "databaseVersion", "versionCode", "versionName",
                               "apkSha256", "metadataSha256"}}
        output = self.root / "package"
        def download(command, check):
            directory = Path(command[command.index("--dir") + 1])
            (directory / self.apk.name).write_bytes(self.apk.read_bytes())
            metadata = json.loads(self.metadata.read_text())
            if latest["tag_name"] in command:
                metadata.update(versionCode=1017301, versionName="0.2.173", commitSha="d" * 40)
            (directory / self.metadata.name).write_text(json.dumps(metadata))

        tags = [self.tag, dict(ref="refs/tags/" + latest["tag_name"], object=dict(type="commit", sha="d" * 40))]
        schemas = [(Path(f"{v}.json"), {"formatVersion": 1, "database": {"version": v}})
                   for v in (self.source_version, self.target_version)]
        with (patch("current_upgrade_smoke.gh_json", side_effect=tags),
              patch("current_upgrade_smoke.published_schema", side_effect=schemas),
              patch("current_upgrade_smoke.subprocess.run", side_effect=download),
              patch("current_upgrade_smoke.datetime") as clock):
            clock.now.side_effect = [datetime(2031, 6, 17, 23, 59, tzinfo=timezone.utc),
                                     datetime(2031, 6, 18, tzinfo=timezone.utc)]
            prepare(plan, [self.release, latest], self.target_version,
                    ROOT / "release/current-smoke", output, baseline)
        sources = json.loads((output / "sources.json").read_text())
        self.assertEqual(["baseline-production", "current-production"], sources)
        first, second = [json.loads((output / "assets" / f"{name}.json").read_text()) for name in sources]
        self.assertEqual(self.source_version, first["source"]["databaseVersion"])
        self.assertEqual(self.target_version, second["source"]["databaseVersion"])
        self.assertNotEqual(first["seed"], second["seed"])
        self.assertEqual(self.build(day=date(2031, 6, 17))["expectedTarget"], first["expectedTarget"])
        self.assertEqual(first["expectedTarget"], second["expectedTarget"])

    def test_baseline_is_mandatory_and_deduplicated_only_when_also_latest(self):
        pin = {"tag": self.release["tag_name"], "commitSha": self.release["target_commitish"]}
        plan = dict(self.plan, upgradeFromTag=pin["tag"], versionCode=1017401)
        self.assertEqual({"current-production": self.release}, select_sources(plan, [self.release], pin))
        latest = dict(self.release, tag_name="forest-offline-1017301", target_commitish="d" * 40)
        self.assertEqual({"current-production": latest, "baseline-production": self.release},
                         select_sources(plan, [latest, self.release], pin))
        for releases in ([latest], [dict(self.release, target_commitish="c" * 40)]):
            with self.assertRaises(UpgradeFixtureError):
                select_sources(plan, releases, pin)

    def test_current_source_is_highest_published_and_never_silently_falls_back(self):
        old = deepcopy(self.release)
        old["tag_name"] = "forest-offline-1017101"
        self.assertEqual(self.release, select_source(self.plan, [old, self.release]))
        for defect in ("assets", "mutable", "duplicate", "missing", "future"):
            bad = deepcopy(self.release)
            if defect == "assets": bad["assets"] = []
            if defect == "mutable": bad["target_commitish"] = "main"
            if defect == "future": bad["tag_name"] = "forest-offline-1017401"
            releases = [old, bad]
            if defect == "duplicate": releases.append(deepcopy(bad))
            if defect == "missing": releases = []
            with self.subTest(defect=defect), self.assertRaises(UpgradeFixtureError):
                select_source(self.plan, releases)

    def test_source_metadata_format_is_not_used_as_database_version(self):
        self.assertEqual(1, json.loads(self.metadata.read_text())["schemaVersion"])
        with self.assertRaises(ValueError):
            self.build(source_version=1)
        with self.assertRaises(UpgradeFixtureError):
            self.build(target_version=self.source_version - 1)

    def test_source_export_is_selected_numerically_at_the_pinned_commit(self):
        commit = self.release["target_commitish"]
        directory = "app/schemas/any.renamed.Database"
        schema = {"formatVersion": 1, "database": {"version": 36}}
        tree = {"truncated": False, "tree": [{"type": "blob", "path": path} for path in
                [f"{directory}/9.json", f"{directory}/36.json", "other/99.json"]]}
        content = {"encoding": "base64", "content": base64.b64encode(json.dumps(schema).encode()).decode()}
        with patch("current_upgrade_smoke.gh_json", side_effect=[tree, content]) as request:
            path, document = published_schema("owner/repo", commit)
        self.assertEqual(36, database_version(path, document))
        self.assertEqual([f"repos/owner/repo/git/trees/{commit}?recursive=1",
                          f"repos/owner/repo/contents/{directory}/36.json?ref={commit}"],
                         [call.args[0] for call in request.call_args_list])
        with patch("current_upgrade_smoke.gh_json", return_value=dict(tree, truncated=True)):
            with self.assertRaisesRegex(UpgradeFixtureError, "incomplete"):
                published_schema("owner/repo", commit)
        with self.assertRaisesRegex(ValueError, "does not match"):
            database_version(Path("37.json"), document)
        for paths in ([], ["first/36.json", "second/37.json"]):
            with self.assertRaisesRegex(ValueError, "exactly one"):
                latest_export(paths)

    def test_release_identity_tag_and_metadata_must_agree(self):
        for field, value in (("packageName", "other"), ("signerSha256", "0" * 64),
                             ("commitSha", "0" * 40), ("versionCode", 1017301),
                             ("sha256", "0" * 64)):
            original = self.metadata.read_text()
            data = json.loads(original)
            data[field] = value
            self.metadata.write_text(json.dumps(data))
            with self.subTest(field=field), self.assertRaises(UpgradeFixtureError):
                self.build()
            self.metadata.write_text(original)
        tag = deepcopy(self.tag)
        tag["object"]["sha"] = "c" * 40
        with self.assertRaises(UpgradeFixtureError):
            self.build(tag_ref=tag)

    def test_after_pinning_every_source_byte_is_bound(self):
        result = self.build()
        for path in (self.apk, self.metadata):
            original = path.read_bytes()
            path.write_bytes(original + b" ")
            with self.assertRaises(UpgradeFixtureError):
                verify_source(result, self.release, self.tag, self.metadata, self.apk)
            path.write_bytes(original)

    def test_all_physical_sources_share_an_independent_target(self):
        before = deepcopy(self.scenario)
        expected = self.build(source_version=self.target_version)["expectedTarget"]
        for version in range(self.source_version, self.target_version + 1):
            with self.subTest(version=version):
                fixture = self.build(source_version=version)
                self.assertEqual(expected, fixture["expectedTarget"])
                rows = {entry["table"]: entry["rows"] for entry in fixture["seed"]}
                self.assertEqual(version == 36, "reward_assignments" in rows)
                if version == 36:
                    self.assertEqual({"diagnostic-booking", "upgrade-transferred-original"},
                                     {row["bookingId"] for row in rows["reward_assignments"]})
                for timer in rows["timer_sessions"]:
                    self.assertEqual(version >= 39, "bootCount" in timer)
                rows["tasks"][0]["title"] = "corrupted"
                self.assertEqual(expected, fixture["expectedTarget"])
        self.assertEqual(before, self.scenario)

    def test_current_fixture_is_valid_in_real_sqlite_and_preserves_all_seed_values(self):
        for version in range(self.source_version, self.target_version + 1):
            with self.subTest(source_version=version):
                result = self.build(source_version=version)
                self.verify_seed_and_target_contract(version, result)

    def verify_seed_and_target_contract(self, version, result):
        def exported_schema(number):
            return json.loads(next((ROOT / "app/schemas").rglob(f"{number}.json")).read_text())["database"]

        schema = exported_schema(version)
        target_columns = {
            entity["tableName"]: {field["columnName"] for field in entity["fields"]}
            for entity in exported_schema(self.target_version)["entities"]
        }
        database = sqlite3.connect(":memory:")
        self.addCleanup(database.close)
        database.execute("PRAGMA foreign_keys=ON")
        columns = {}
        for entity in schema["entities"]:
            table = entity["tableName"]
            database.execute(entity["createSql"].replace("${TABLE_NAME}", table))
            columns[table] = {field["columnName"] for field in entity["fields"]}
        for entry in result["seed"]:
            for row in entry["rows"]:
                self.assertEqual(columns[entry["table"]], set(row))
                names = ",".join('"' + key + '"' for key in row)
                marks = ",".join("?" for _ in row)
                inserted = database.execute(f'INSERT INTO "{entry["table"]}" ({names}) VALUES ({marks})', list(row.values()))
                actual = database.execute(f'SELECT {names} FROM "{entry["table"]}" WHERE rowid=?',
                                          (inserted.lastrowid,)).fetchone()
                self.assertEqual(tuple(row.values()), actual)
        self.assertEqual([], database.execute("PRAGMA foreign_key_check").fetchall())
        # These four sentinels deliberately have independent, gapped source orders
        # on 36/37. Only their position is allowed to change in the 38 cutover.
        positions = {
            ("task_steps", "upgrade-position-template-a"): (6, 0),
            ("task_steps", "upgrade-position-template-b"): (8, 1),
            ("occurrence_steps", "upgrade-position-snapshot-b"): (6, 0),
            ("occurrence_steps", "upgrade-position-snapshot-a"): (8, 1),
        }
        checked_positions = set()
        for expected in result["expectedTarget"]:
            table = expected["table"]
            self.assertIn(table, target_columns)
            self.assertTrue(set(expected["where"]) <= target_columns[table])
            if expected.get("absent"):
                self.assertEqual(("timer_sessions", {"id": "diagnostic-timer"}),
                                 (table, expected["where"]))
                self.assertEqual(1, database.execute(
                    "SELECT COUNT(*) FROM timer_sessions ts JOIN occurrence_steps s ON s.id=ts.stepId "
                    "WHERE ts.id=? AND s.done=1", (expected["where"]["id"],)).fetchone()[0])
                continue
            self.assertTrue(set(expected["values"]) <= target_columns[table])
            # The old source cannot contain new target columns. The registered Room
            # migration and signed upgrade probe assert those values on the real target.
            # Unchanged sentinel columns still have to match the physical source.
            shared = {key: value for key, value in expected["values"].items() if key in columns[table]}
            self.assertTrue(shared)
            self.assertTrue(set(expected["where"]) <= columns[table])
            sentinel = (table, expected["where"].get("id"))
            if sentinel in positions:
                source_position, target_position = positions[sentinel]
                self.assertEqual(target_position, shared["position"])
                shared["position"] = source_position if version < 38 else target_position
                self.assertNotIn(sentinel, checked_positions)
                checked_positions.add(sentinel)
            names = ",".join('"' + key + '"' for key in shared)
            where = " AND ".join('"' + key + '" = ?' for key in expected["where"])
            actual = database.execute(f'SELECT {names} FROM "{table}" WHERE {where}',
                                      list(expected["where"].values())).fetchall()
            self.assertEqual([tuple(shared.values())], actual)
        self.assertEqual(set(positions), checked_positions)
        self.assertEqual(1, database.execute("SELECT count(*) FROM occurrences WHERE state='COMPLETED'").fetchone()[0])
        self.assertEqual(1, database.execute("SELECT count(*) FROM today_placements").fetchone()[0])
