#!/usr/bin/env python3
"""Pin the current published upgrade source once, before building the candidate."""
from __future__ import annotations

import argparse
import base64
from datetime import datetime, time, timedelta, timezone
import hashlib
import json
from pathlib import Path
import re
import subprocess
import sys

from release_tool import version_from_tag, file_sha256
from room_schema import database_version, latest_export, local_schema_version
from upgrade_fixture_tool import (COMMIT, UpgradeFixtureError,
                                  read_json, write_json, validate_current_smoke, verify_source)


def select_source(plan: dict, releases: list[dict]) -> dict:
    prefix = plan["tagPrefix"]
    candidates = []
    for release in releases:
        if release.get("draft") is not False or release.get("prerelease") is not False:
            continue
        tag = release.get("tag_name", "")
        version = version_from_tag(tag, prefix)
        if version is None:
            continue
        candidates.append((version, release))
    if not candidates:
        raise UpgradeFixtureError("Current published production source is missing")
    highest = max(version for version, _ in candidates)
    latest = [release for version, release in candidates if version == highest]
    if len(latest) != 1:
        raise UpgradeFixtureError("Current published source is ambiguous")
    if highest >= plan["versionCode"]:
        raise UpgradeFixtureError("Candidate must be newer than current published source")
    release = latest[0]
    if not COMMIT.fullmatch(release.get("target_commitish", "")):
        raise UpgradeFixtureError("Current release does not pin an immutable commit")
    assets = [asset.get("name") for asset in release.get("assets", [])]
    for asset in (plan["apkAsset"], plan["metadataAsset"]):
        if assets.count(asset) != 1:
            raise UpgradeFixtureError(f"Current release is missing a unique {asset}")
    return release


def fixture(plan: dict, release: dict, tag_ref: dict, metadata_path: Path, apk_path: Path,
            source_version: int, target_version: int, template: dict,
            fixture_id: str = "current-production") -> dict:
    if template.get("databaseVersion") != source_version:
        raise UpgradeFixtureError(f"No current smoke template for source schema {source_version}")
    metadata = read_json(metadata_path)
    for field in ("packageName", "apkAsset", "signerSha256"):
        if metadata.get(field) != plan[field]:
            raise UpgradeFixtureError(f"Current source {field} is incompatible")
    if metadata["versionCode"] >= plan["versionCode"]:
        raise UpgradeFixtureError("Current smoke requires a higher application version")
    day = datetime.now(timezone.utc).date()
    tomorrow = day + timedelta(days=1)
    morning = datetime.combine(day, time(8), timezone.utc)

    rendered = bind_calendar_day(template, {
        "${TODAY}": day.isoformat(), "${TOMORROW}": tomorrow.isoformat(),
        "${TODAY_0800_UTC_MILLIS}": int(morning.timestamp() * 1000),
        "${TOMORROW_0800_UTC_MILLIS}": int((morning + timedelta(days=1)).timestamp() * 1000),
    })
    seed = rendered["seed"]
    expected = rendered["expectedTarget"]
    result = {
        "contractVersion": 2, "kind": "current-smoke", "id": fixture_id,
        "source": {
            "tag": release["tag_name"], "versionName": metadata["versionName"],
            "versionCode": metadata["versionCode"], "databaseVersion": source_version,
            "commitSha": release["target_commitish"], "packageName": metadata["packageName"],
            "apkAsset": plan["apkAsset"], "metadataAsset": plan["metadataAsset"],
            "apkSha256": file_sha256(apk_path),
            "metadataSha256": hashlib.sha256(metadata_path.read_bytes()).hexdigest(),
            "signerSha256": plan["signerSha256"],
        },
        "targetDatabaseVersion": target_version,
        "seed": seed, "expectedTarget": expected,
    }
    validate_current_smoke(result)
    verify_source(result, release, tag_ref, metadata_path, apk_path)
    return result


def bind_calendar_day(value: object, markers: dict) -> object:
    """Resolve the template's exact day marker without changing historical dates."""
    if isinstance(value, dict):
        return {key: bind_calendar_day(item, markers) for key, item in value.items()}
    if isinstance(value, list):
        return [bind_calendar_day(item, markers) for item in value]
    return markers.get(value, value) if isinstance(value, str) else value


def gh_json(endpoint: str) -> dict:
    return json.loads(subprocess.check_output(["gh", "api", endpoint], text=True))


def published_schema(repository: str, commit: str) -> tuple[Path, dict]:
    tree = gh_json(f"repos/{repository}/git/trees/{commit}?recursive=1")
    if tree.get("truncated") is not False:
        raise UpgradeFixtureError("Cannot select a schema from an incomplete source tree")
    paths = (item["path"] for item in tree["tree"]
             if item["type"] == "blob" and re.fullmatch(r"app/schemas/[^/]+/[^/]+\.json", item["path"]))
    path = latest_export(paths)
    encoded = gh_json(f"repos/{repository}/contents/{path.as_posix()}?ref={commit}")
    if encoded.get("encoding") != "base64":
        raise UpgradeFixtureError("Source schema content is unavailable")
    return path, json.loads(base64.b64decode(encoded["content"]))


def select_sources(plan: dict, releases: list[dict], baseline: dict) -> dict[str, dict]:
    current = select_source(plan, releases)
    if baseline["tag"] != plan["upgradeFromTag"]:
        raise UpgradeFixtureError("Release plan and pinned baseline differ")
    matches = [r for r in releases if r.get("tag_name") == baseline["tag"]
               and r.get("draft") is False and r.get("prerelease") is False]
    if len(matches) != 1 or matches[0].get("target_commitish") != baseline["commitSha"]:
        raise UpgradeFixtureError("Pinned baseline release is missing or changed")
    if current["tag_name"] == baseline["tag"]:
        return {"current-production": current}
    return {"baseline-production": matches[0], "current-production": current}


def prepare_source(plan: dict, release: dict, fixture_id: str, target_version: int,
                   templates: Path, output: Path, baseline: dict) -> None:
    repository = plan["repository"]
    source = output / fixture_id
    source.mkdir()
    tag = release["tag_name"]
    commit = release["target_commitish"]
    tag_ref = gh_json(f"repos/{repository}/git/ref/tags/{tag}")
    path, schema = published_schema(repository, commit)
    version = database_version(path, schema)
    template = read_json(templates / f"schema-{version}.json")
    subprocess.run(["gh", "release", "download", tag, "--repo", repository, "--dir", str(source),
                    "--pattern", plan["apkAsset"], "--pattern", plan["metadataAsset"]], check=True)
    result = fixture(plan, release, tag_ref, source / plan["metadataAsset"],
                     source / plan["apkAsset"], version, target_version, template, fixture_id)
    if tag == baseline["tag"] and any(result["source"][field] != value for field, value in baseline.items()):
        raise UpgradeFixtureError("Downloaded baseline differs from fixed release identity")
    write_json(source / "release.json", release)
    write_json(source / "tag-ref.json", tag_ref)
    write_json(source / path.name, schema)
    write_json(output / "assets" / f"{fixture_id}.json", result)


def prepare(plan: dict, releases: list[dict], target_version: int, templates: Path,
            output: Path, baseline: dict) -> None:
    required = {"tag", "commitSha", "databaseVersion", "versionCode", "versionName",
                "apkSha256", "metadataSha256"}
    if set(baseline) != required:
        raise UpgradeFixtureError("Pinned release identity is incomplete")
    sources = select_sources(plan, releases, baseline)
    output.mkdir(parents=True, exist_ok=False)
    for fixture_id, release in sources.items():
        prepare_source(plan, release, fixture_id, target_version, templates, output, baseline)
    write_json(output / "sources.json", list(sources))


def main() -> int:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--plan", type=Path, required=True)
    parser.add_argument("--releases", type=Path, required=True)
    parser.add_argument("--schemas", type=Path, default=Path("app/schemas"))
    parser.add_argument("--baseline", type=Path, default=Path("release/upgrade-baseline.json"))
    parser.add_argument("--templates", type=Path, default=Path("release/current-smoke"))
    parser.add_argument("--output-dir", type=Path, required=True)
    args = parser.parse_args()
    try:
        prepare(read_json(args.plan), read_json(args.releases), local_schema_version(args.schemas),
                args.templates, args.output_dir, read_json(args.baseline))
        return 0
    except (OSError, ValueError, KeyError, TypeError, subprocess.SubprocessError) as error:
        print(f"Current upgrade source rejected: {error}", file=sys.stderr)
        return 1


if __name__ == "__main__":
    raise SystemExit(main())
