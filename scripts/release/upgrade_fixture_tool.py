#!/usr/bin/env python3
"""Validate the signed production upgrade fixtures and source identity."""

from __future__ import annotations

import argparse
from release_tool import file_sha256
import hashlib
import json
from pathlib import Path
import re
import sys
from zipfile import BadZipFile, ZipFile


COMMIT = re.compile(r"^[0-9a-f]{40}$")
SHA256 = re.compile(r"^[0-9a-f]{64}$")
SOURCE_FIELDS = {
    "tag", "versionName", "versionCode", "databaseVersion", "commitSha", "packageName",
    "apkAsset", "metadataAsset", "apkSha256", "metadataSha256", "signerSha256",
}
METADATA_FIELDS = {
    "schemaVersion", "versionCode", "versionName", "packageName", "apkAsset",
    "apkSizeBytes", "sha256", "signerSha256", "commitSha",
}


class UpgradeFixtureError(ValueError):
    pass


def read_json(path: Path):
    with path.open(encoding="utf-8") as source:
        return json.load(source)


def write_json(path: Path, value) -> None:
    path.parent.mkdir(parents=True, exist_ok=True)
    with path.open("w", encoding="utf-8", newline="\n") as target:
        json.dump(value, target, ensure_ascii=False, indent=2)
        target.write("\n")


def _plain_asset(value, field: str) -> str:
    if not isinstance(value, str) or not value or Path(value).name != value:
        raise UpgradeFixtureError(f"{field} must be a plain asset name")
    return value


def _positive_integer(value, field: str) -> int:
    if isinstance(value, bool) or not isinstance(value, int) or value <= 0:
        raise UpgradeFixtureError(f"{field} must be a positive integer")
    return value


def validate_current_smoke(fixture: dict) -> dict:
    required = {"contractVersion", "kind", "id", "source", "seed",
                "expectedTarget", "targetDatabaseVersion"}
    if not isinstance(fixture, dict) or set(fixture) != required:
        raise UpgradeFixtureError("Unexpected fields in upgrade fixture")
    if fixture["contractVersion"] != 2 or fixture["kind"] != "current-smoke":
        raise UpgradeFixtureError("Invalid signed upgrade fixture contract")
    fixture_id = fixture["id"]
    if fixture_id not in {"baseline-production", "current-production"}:
        raise UpgradeFixtureError("Invalid signed upgrade source id")
    source = fixture.get("source")
    if not isinstance(source, dict) or set(source) != SOURCE_FIELDS:
        raise UpgradeFixtureError(f"Fixture {fixture_id} source fields are incomplete")
    version_code = _positive_integer(source["versionCode"], "source.versionCode")
    source_version = _positive_integer(source["databaseVersion"], "source.databaseVersion")
    target_version = _positive_integer(fixture["targetDatabaseVersion"], "targetDatabaseVersion")
    if target_version < source_version:
        raise UpgradeFixtureError("Source schema is newer than the candidate")
    if source["tag"] != f"forest-offline-{version_code}":
        raise UpgradeFixtureError(f"Fixture {fixture_id} tag and versionCode differ")
    if not isinstance(source["versionName"], str) or not source["versionName"]:
        raise UpgradeFixtureError(f"Fixture {fixture_id} source versionName is missing")
    if not isinstance(source["packageName"], str) or not source["packageName"]:
        raise UpgradeFixtureError(f"Fixture {fixture_id} source packageName is missing")
    _plain_asset(source["apkAsset"], "source.apkAsset")
    _plain_asset(source["metadataAsset"], "source.metadataAsset")
    if not COMMIT.fullmatch(source["commitSha"]):
        raise UpgradeFixtureError(f"Fixture {fixture_id} source commit is invalid")
    for field in ("apkSha256", "metadataSha256", "signerSha256"):
        if not SHA256.fullmatch(source[field]):
            raise UpgradeFixtureError(f"Fixture {fixture_id} source {field} is invalid")

    seed = fixture.get("seed")
    if not isinstance(seed, list) or not seed:
        raise UpgradeFixtureError(f"Fixture {fixture_id} has no seed tables")
    seed_tables: set[str] = set()
    for entry in seed:
        if not isinstance(entry, dict) or set(entry) != {"table", "conflict", "rows"}:
            raise UpgradeFixtureError(f"Fixture {fixture_id} has an invalid seed entry")
        table = entry["table"]
        if not isinstance(table, str) or not table or table in seed_tables:
            raise UpgradeFixtureError(f"Fixture {fixture_id} has a duplicate or invalid seed table")
        seed_tables.add(table)
        if entry["conflict"] not in ("ABORT", "REPLACE"):
            raise UpgradeFixtureError(f"Fixture {fixture_id} has an invalid conflict mode")
        if not isinstance(entry["rows"], list) or not entry["rows"]:
            raise UpgradeFixtureError(f"Fixture {fixture_id} seed table {table} has no rows")
        if not all(isinstance(row, dict) and row for row in entry["rows"]):
            raise UpgradeFixtureError(f"Fixture {fixture_id} seed table {table} has invalid rows")

    expected = fixture.get("expectedTarget")
    if not isinstance(expected, list) or not expected:
        raise UpgradeFixtureError(f"Fixture {fixture_id} has no target expectations")
    for entry in expected:
        if not isinstance(entry, dict) or set(entry) not in (
                {"table", "where", "values"}, {"table", "where", "absent"}):
            raise UpgradeFixtureError(f"Fixture {fixture_id} has an invalid target expectation")
        if not isinstance(entry["table"], str) or not entry["table"]:
            raise UpgradeFixtureError(f"Fixture {fixture_id} target table is invalid")
        if not isinstance(entry["where"], dict) or not entry["where"]:
            raise UpgradeFixtureError(f"Fixture {fixture_id} target selector is empty")
        if "absent" in entry:
            if entry["absent"] is not True:
                raise UpgradeFixtureError(f"Fixture {fixture_id} target absent must be true")
        elif not isinstance(entry["values"], dict) or not entry["values"]:
            raise UpgradeFixtureError(f"Fixture {fixture_id} target values are empty")
        identifiers = [entry["table"], *entry["where"], *entry.get("values", {})]
        if any(not isinstance(name, str) or not re.fullmatch(r"[A-Za-z_][A-Za-z0-9_]*", name)
               for name in identifiers):
            raise UpgradeFixtureError(f"Fixture {fixture_id} target identifier is invalid")
    return fixture


def verify_source(fixture: dict, release: dict, tag_ref: dict,
                  metadata_path: Path, apk_path: Path) -> None:
    validate_current_smoke(fixture)
    source = fixture["source"]
    if (release.get("tag_name") != source["tag"] or release.get("draft") is not False
            or release.get("prerelease") is not False
            or release.get("target_commitish", "").lower() != source["commitSha"]):
        raise UpgradeFixtureError("Source release identity differs from fixture")
    if tag_ref.get("ref") != f'refs/tags/{source["tag"]}':
        raise UpgradeFixtureError("Source tag name differs from fixture")
    target = tag_ref.get("object", {})
    if target.get("type") != "commit" or target.get("sha", "").lower() != source["commitSha"]:
        raise UpgradeFixtureError("Source tag does not point to fixture commit")
    if hashlib.sha256(metadata_path.read_bytes()).hexdigest() != source["metadataSha256"]:
        raise UpgradeFixtureError("Source metadata bytes differ from fixture")
    metadata = read_json(metadata_path)
    if set(metadata) != METADATA_FIELDS or metadata.get("schemaVersion") != 1:
        raise UpgradeFixtureError("Source release metadata contract is invalid")
    expected_metadata = {
        "versionCode": source["versionCode"],
        "versionName": source["versionName"],
        "packageName": source["packageName"],
        "apkAsset": source["apkAsset"],
        "sha256": source["apkSha256"],
        "signerSha256": source["signerSha256"],
        "commitSha": source["commitSha"],
    }
    for field, expected in expected_metadata.items():
        if metadata.get(field) != expected:
            raise UpgradeFixtureError(f"Source metadata {field} differs from fixture")
    if apk_path.stat().st_size != metadata["apkSizeBytes"]:
        raise UpgradeFixtureError("Source APK size differs from metadata")
    if file_sha256(apk_path) != source["apkSha256"]:
        raise UpgradeFixtureError("Source APK bytes differ from fixture")


def verify_upgrade_evidence(binding: dict, probe_apk: Path, fixture_path: Path, *,
                            run_id: str, run_attempt: str, commit: str,
                            candidate_apk_sha256: str) -> None:
    """Bind the separated upgrade payload to the successful package producer."""
    expected = {
        "run_id": run_id,
        "run_attempt": run_attempt,
        "commit_sha": commit,
        "candidate_apk_sha256": candidate_apk_sha256,
        "probe_apk_sha256": file_sha256(probe_apk),
    }
    if binding != expected:
        raise UpgradeFixtureError("Upgrade evidence differs from the package producer or probe APK")
    fixture = validate_current_smoke(read_json(fixture_path))
    asset_name = f"assets/{fixture['id']}.json"
    if fixture_path.name != f"{fixture['id']}.json":
        raise UpgradeFixtureError("Selected fixture name differs from its ID")
    with ZipFile(probe_apk) as probe:
        entries = [entry for entry in probe.infolist() if entry.filename == asset_name]
        if len(entries) != 1 or probe.read(entries[0]) != fixture_path.read_bytes():
            raise UpgradeFixtureError("External fixture differs from the unique signed probe asset")


def main() -> int:
    parser = argparse.ArgumentParser(description="Verify the pinned source of a signed upgrade")
    parser.add_argument("--fixture", type=Path, required=True)
    parser.add_argument("--release-json", type=Path, required=True)
    parser.add_argument("--tag-ref-json", type=Path, required=True)
    parser.add_argument("--metadata", type=Path, required=True)
    parser.add_argument("--apk", type=Path, required=True)
    parser.add_argument("--binding", type=Path, required=True)
    parser.add_argument("--probe-apk", type=Path, required=True)
    parser.add_argument("--run-id", required=True)
    parser.add_argument("--run-attempt", required=True)
    parser.add_argument("--commit", required=True)
    parser.add_argument("--candidate-apk-sha256", required=True)
    args = parser.parse_args()
    try:
        verify_upgrade_evidence(read_json(args.binding), args.probe_apk, args.fixture,
                                run_id=args.run_id, run_attempt=args.run_attempt,
                                commit=args.commit, candidate_apk_sha256=args.candidate_apk_sha256)
        verify_source(read_json(args.fixture), read_json(args.release_json),
                      read_json(args.tag_ref_json), args.metadata, args.apk)
        return 0
    except (OSError, KeyError, TypeError, json.JSONDecodeError, BadZipFile, UpgradeFixtureError) as error:
        print(f"upgrade_fixture_tool: {error}", file=sys.stderr)
        return 1


if __name__ == "__main__":
    raise SystemExit(main())
