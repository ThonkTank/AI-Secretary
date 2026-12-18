import hashlib
import json
import subprocess
import sys
import tempfile
import unittest
from pathlib import Path

from release_tool import (
    ReleaseContractError,
    allocate_version,
    build_metadata,
    previous_release,
    read_properties,
    release_plan,
    validate_tag_ref,
    validate_metadata,
)


COMMIT = "a" * 40
SIGNER = "b" * 64


class ReleaseToolTest(unittest.TestCase):
    def setUp(self):
        self.temporary = tempfile.TemporaryDirectory()
        self.root = Path(self.temporary.name)
        self.properties = self.root / "release.properties"
        self.properties.write_text(
            "repositoryOwner=ThonkTank\n"
            "repositoryName=AI-Secretary\n"
            "packageName=de.thonktank.autosecretary\n"
            "apkAsset=AutoSecretary.apk\n"
            "metadataAsset=release-metadata.json\n"
            "tagPrefix=forest-android-\n"
            "versionSeries=0.2\n"
            "versionCodeFloor=1000000\n"
            f"expectedSignerSha256={SIGNER}\n"
            "androidBuildTools=35.0.0\n"
            "supportedUpgradeTag=forest-android-1008001\n",
            encoding="utf-8",
        )
        self.contract = read_properties(self.properties)

    def tearDown(self):
        self.temporary.cleanup()

    def candidate(self, apk_bytes=b"signed apk bytes", commit=COMMIT):
        apk = self.root / "AutoSecretary.apk"
        apk.write_bytes(apk_bytes)
        return build_metadata(release_plan(self.contract, commit, []), apk), apk

    def test_production_plan_requires_a_descendant_of_the_latest_stable_source(self):
        def git(*args):
            return subprocess.check_output([
                "git", "-c", "user.name=Release Test", "-c", "user.email=test@example.invalid",
                "-c", "commit.gpgsign=false", *args,
            ], cwd=self.root, text=True).strip()

        git("init", "--quiet")
        git("commit", "--allow-empty", "-qm", "unpublished older commit")
        old = git("rev-parse", "HEAD")
        git("commit", "--allow-empty", "-qm", "published successor")
        published = git("rev-parse", "HEAD")
        git("commit", "--allow-empty", "-qm", "next candidate")
        candidate = git("rev-parse", "HEAD")
        git("checkout", "--quiet", "--detach", old)
        git("commit", "--allow-empty", "-qm", "diverged")
        sibling = git("rev-parse", "HEAD")

        stable = dict(tag_name="forest-android-1008901", target_commitish=published,
                      draft=False, prerelease=False)
        releases = self.root / "releases.json"
        output = self.root / "plan.json"

        def plan(commit, *others):
            releases.write_text(json.dumps([stable, *others]), encoding="utf-8")
            output.unlink(missing_ok=True)
            return subprocess.run([
                sys.executable, str(Path(__file__).resolve().with_name("release_tool.py")), "plan",
                "--properties", str(self.properties), "--commit", commit, "--releases", str(releases),
                "--output", str(output), "--verify-history",
            ], cwd=self.root, text=True, capture_output=True)

        draft = dict(stable, tag_name="forest-android-1009001", draft=True, target_commitish=old)
        preview = dict(stable, tag_name="forest-android-1009101", prerelease=True, target_commitish=sibling)
        # Version allocation alone would incorrectly make the older source a newer update.
        self.assertEqual(1009001, release_plan(self.contract, old, [stable])["versionCode"])
        for commit, extra in [(old, []), (old, [draft]), (sibling, []), ("f" * 40, [])]:
            with self.subTest(commit=commit, extra=extra):
                result = plan(commit, *extra)
                self.assertNotEqual(0, result.returncode)
                self.assertIn("ancestry", result.stderr)
                self.assertFalse(output.exists())

        for commit, action, extra in [(published, "already_published", []),
                                      (candidate, "create_draft", [draft, preview]),
                                      (candidate, "resume_draft", [dict(draft, target_commitish=candidate)])]:
            with self.subTest(action=action):
                result = plan(commit, *extra)
                self.assertEqual(0, result.returncode, result.stderr)
                data = json.loads(output.read_text(encoding="utf-8"))
                self.assertEqual(action, data["action"])
                if action != "already_published":
                    self.assertEqual(stable["tag_name"], data["productionTag"])
                    self.assertEqual(published, data["productionCommit"])

    def test_versions_advance_from_the_last_published_product_not_ci_runs(self):
        releases = [{"tag_name": "forest-android-1008901", "draft": False}]
        self.assertEqual((1_009_001, "0.2.90"), allocate_version(self.contract, releases))

        releases.append({"tag_name": "forest-android-1009001", "draft": True})
        self.assertEqual((1_009_002, "0.2.90-r2"), allocate_version(self.contract, releases))

    def test_new_release_plan_contains_the_public_tag_contract(self):
        plan = release_plan(self.contract, COMMIT, [])
        self.assertEqual("create_draft", plan["action"])
        self.assertEqual("forest-android-1000101", plan["tag"])
        self.assertEqual("0.2.1", plan["versionName"])
        self.assertEqual("ThonkTank/AI-Secretary", plan["repository"])
        self.assertEqual("forest-android-1008001", plan["upgradeFromTag"])

    def test_abandoned_draft_does_not_skip_a_visible_product_version(self):
        releases = [{
            "tag_name": "forest-android-1000101",
            "target_commitish": "c" * 40,
            "draft": True,
            "assets": [],
        }]
        plan = release_plan(self.contract, COMMIT, releases)
        self.assertEqual("forest-android-1000102", plan["tag"])
        self.assertEqual("0.2.1-r2", plan["versionName"])

    def test_draft_with_existing_assets_is_resumed(self):
        releases = [{
            "id": 42,
            "tag_name": "forest-android-1000101",
            "target_commitish": COMMIT,
            "draft": True,
            "assets": [{"name": "AutoSecretary.apk"}],
        }]
        plan = release_plan(self.contract, COMMIT, releases)
        self.assertEqual("resume_draft", plan["action"])
        self.assertEqual(42, plan["releaseId"])
        self.assertEqual(["AutoSecretary.apk"], plan["existingAssets"])
        self.assertEqual(1_000_101, plan["versionCode"])
        self.assertEqual("0.2.1", plan["versionName"])

    def test_published_commit_stops_duplicate_release(self):
        releases = [{
            "id": 43,
            "tag_name": "forest-android-1000101",
            "target_commitish": COMMIT,
            "draft": False,
            "assets": [],
        }]
        self.assertEqual("already_published",
                         release_plan(self.contract, COMMIT, releases)["action"])

    def test_existing_tag_must_point_to_the_planned_commit(self):
        plan = release_plan(self.contract, COMMIT, [])
        validate_tag_ref(plan, {
            "ref": "refs/tags/forest-android-1000101",
            "object": {"type": "commit", "sha": COMMIT},
        })
        with self.assertRaises(ReleaseContractError):
            validate_tag_ref(plan, {
                "ref": "refs/tags/forest-android-1000101",
                "object": {"type": "commit", "sha": "c" * 40},
            })

    def test_metadata_schema_hash_and_size_are_derived_from_apk(self):
        apk = self.root / "AutoSecretary.apk"
        apk.write_bytes(b"signed apk bytes")
        plan = release_plan(self.contract, COMMIT, [])
        metadata = build_metadata(plan, apk)
        self.assertEqual(len(b"signed apk bytes"), metadata["apkSizeBytes"])
        self.assertEqual(hashlib.sha256(b"signed apk bytes").hexdigest(), metadata["sha256"])
        validate_metadata(metadata, apk, plan)
        apk.write_bytes(b"tampered")
        with self.assertRaises(ReleaseContractError):
            validate_metadata(metadata, apk, plan)

    def test_apk_larger_than_eight_mib_is_rejected(self):
        apk = self.root / "AutoSecretary.apk"
        with apk.open("wb") as target:
            target.truncate(768 * 1024 * 1024 + 1)
        plan = release_plan(self.contract, COMMIT, [])
        with self.assertRaises(ReleaseContractError):
            build_metadata(plan, apk)

    def test_metadata_can_be_bound_to_expected_commit_and_apk_bytes(self):
        metadata, apk = self.candidate()
        validate_metadata(metadata, apk, expected_commit=COMMIT,
                          expected_apk_sha256=hashlib.sha256(b"signed apk bytes").hexdigest())

    def test_binding_rejects_an_internally_valid_candidate_from_another_commit(self):
        metadata, apk = self.candidate(commit="c" * 40)
        validate_metadata(metadata, apk)
        with self.assertRaisesRegex(ReleaseContractError, "commit differs"):
            validate_metadata(metadata, apk, expected_commit=COMMIT,
                              expected_apk_sha256=metadata["sha256"])

    def test_binding_rejects_internally_consistent_replacement_apk_bytes(self):
        metadata, apk = self.candidate(apk_bytes=b"replacement signed apk bytes")
        validate_metadata(metadata, apk)
        with self.assertRaisesRegex(ReleaseContractError, "SHA-256 differs"):
            validate_metadata(metadata, apk, expected_commit=COMMIT,
                              expected_apk_sha256=hashlib.sha256(b"signed apk bytes").hexdigest())

    def test_binding_requires_both_nonempty_lowercase_hex_expectations(self):
        metadata, apk = self.candidate()
        digest = metadata["sha256"]
        invalid = [
            (None, digest), (COMMIT, None), ("", ""),
            ("", digest), (COMMIT, ""),
            (COMMIT.upper(), digest), (COMMIT, digest.upper()),
            ("g" * 40, digest), (COMMIT, "g" * 64),
            (COMMIT[:-1], digest), (COMMIT, digest[:-1]),
            (COMMIT + "a", digest), (COMMIT, digest + "a"),
            (" " + COMMIT, digest), (COMMIT, digest + "\n"),
            (42, digest), (COMMIT, 42),
        ]
        for expected_commit, expected_digest in invalid:
            with self.subTest(commit=expected_commit, digest=expected_digest):
                with self.assertRaises(ReleaseContractError):
                    validate_metadata(metadata, apk, expected_commit=expected_commit,
                                      expected_apk_sha256=expected_digest)

    def test_binding_still_checks_actual_apk_bytes(self):
        metadata, apk = self.candidate()
        apk.write_bytes(b"forged apk bytes")
        self.assertEqual(metadata["apkSizeBytes"], apk.stat().st_size)
        with self.assertRaisesRegex(ReleaseContractError, "APK bytes do not match"):
            validate_metadata(metadata, apk, expected_commit=COMMIT,
                              expected_apk_sha256=metadata["sha256"])

    def test_binding_does_not_replace_release_plan_validation(self):
        metadata, apk = self.candidate()
        plan = release_plan(self.contract, COMMIT, [])
        plan["packageName"] = "another.package"
        with self.assertRaisesRegex(ReleaseContractError, "packageName differs"):
            validate_metadata(metadata, apk, plan, expected_commit=COMMIT,
                              expected_apk_sha256=metadata["sha256"])

    def test_validate_cli_binding_controls_exit_status(self):
        metadata, apk = self.candidate()
        metadata_path = self.root / "release-metadata.json"
        metadata_path.write_text(json.dumps(metadata), encoding="utf-8")
        digest = metadata["sha256"]
        cases = [
            ([], 0),
            (["--expected-commit", COMMIT, "--expected-apk-sha256", digest], 0),
            (["--expected-commit", "c" * 40, "--expected-apk-sha256", digest], 1),
            (["--expected-commit", COMMIT, "--expected-apk-sha256", "c" * 64], 1),
            (["--expected-commit", COMMIT], 1),
            (["--expected-apk-sha256", digest], 1),
            (["--expected-commit", "", "--expected-apk-sha256", ""], 1),
            (["--expected-commit", COMMIT.upper(), "--expected-apk-sha256", digest], 1),
            (["--expected-commit", COMMIT, "--expected-apk-sha256", "invalid"], 1),
        ]
        for arguments, expected_status in cases:
            with self.subTest(arguments=arguments):
                result = subprocess.run(
                    [sys.executable, str(Path(__file__).with_name("release_tool.py")),
                     "validate", "--metadata", str(metadata_path), "--apk", str(apk),
                     *arguments], capture_output=True, text=True, check=False,
                )
                self.assertEqual(expected_status, result.returncode, result.stderr)
                if expected_status:
                    self.assertIn("release_tool:", result.stderr)

    def test_upgrade_release_is_the_explicit_supported_production_version(self):
        releases = [
            {"tag_name": "forest-android-1008001", "draft": False, "prerelease": False},
            {"tag_name": "forest-android-1008901", "draft": False, "prerelease": False},
        ]
        plan = release_plan(self.contract, COMMIT, releases)
        self.assertEqual("forest-android-1008001", previous_release(plan, releases))

    def test_missing_supported_upgrade_release_is_rejected(self):
        releases = [{
            "tag_name": "forest-android-1008901", "draft": False, "prerelease": False,
        }]
        plan = release_plan(self.contract, COMMIT, releases)
        with self.assertRaises(ReleaseContractError):
            previous_release(plan, releases)

    def test_unknown_release_property_is_rejected(self):
        with self.properties.open("a", encoding="utf-8") as target:
            target.write("unexpected=true\n")
        with self.assertRaises(ReleaseContractError):
            read_properties(self.properties)


if __name__ == "__main__":
    unittest.main()
