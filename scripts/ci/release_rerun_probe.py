#!/usr/bin/env python3
"""Temporary Actions transport probe; never builds, signs, installs or publishes an APK.

Run from the repository root. Only the event/ref parameters supplied to the real gate
are simulated; needs results, candidate outputs, run identity, attempt and commit all
come from the actual probe run. Keep this helper on the temporary probe branch.
"""
from __future__ import annotations

import argparse
import json
import os
from pathlib import Path
import subprocess
import sys


ROOT = Path.cwd()
sys.path.insert(0, str(ROOT / "scripts" / "ci"))
sys.path.insert(0, str(ROOT / "scripts" / "release"))

from change_scope import ChangeScope
from release_tool import (
    build_metadata,
    load_json,
    read_properties,
    release_plan,
    validate_metadata,
    write_json,
)
from verification_gate import validate


def output(values: dict[str, str]) -> None:
    with Path(os.environ["GITHUB_OUTPUT"]).open("a", encoding="utf-8") as target:
        for key, value in values.items():
            if "\n" in value or "\r" in value:
                raise ValueError(f"Probe output {key} contains a newline")
            target.write(f"{key}={value}\n")


def summary(title: str, values: dict) -> None:
    rendered = json.dumps(values, sort_keys=True, indent=2)
    print(f"{title}\n{rendered}", flush=True)
    with Path(os.environ["GITHUB_STEP_SUMMARY"]).open("a", encoding="utf-8") as target:
        target.write(f"### {title}\n\n```json\n{rendered}\n```\n\n")


def context() -> dict[str, str]:
    return {
        "run_id": os.environ["GITHUB_RUN_ID"],
        "run_attempt": os.environ["GITHUB_RUN_ATTEMPT"],
        "commit": os.environ["GITHUB_SHA"],
    }


def needs() -> dict:
    return json.loads(os.environ["VERIFICATION_NEEDS"])


def gate(stage: str) -> None:
    # This explicit fixture context is local to this test call. The production
    # workflow and gate keep their real event/ref checks unchanged.
    validate(stage, needs(), event="push", ref="refs/heads/main", **context())
    print(f"Real {stage} gate accepted the probe needs (simulated push/main).", flush=True)


def candidate_outputs() -> dict[str, str]:
    return needs()["package"]["outputs"]


def candidate_dir() -> Path:
    return Path(os.environ["RUNNER_TEMP"]) / "release-rerun-candidate"


def identity() -> dict[str, str]:
    producer = candidate_outputs()
    return {
        "candidate_artifact_id": producer["candidate_artifact_id"],
        "candidate_run_id": producer["candidate_run_id"],
        "candidate_run_attempt": producer["candidate_run_attempt"],
        "candidate_commit_sha": producer["candidate_commit_sha"],
        "candidate_apk_sha256": producer["candidate_apk_sha256"],
        "consumer_run_attempt": os.environ["GITHUB_RUN_ATTEMPT"],
        "actual_ref": os.environ["GITHUB_REF"],
        "scope": "synthetic payload; no Android/signature verification",
    }


def validate_payload() -> None:
    folder = candidate_dir()
    plan = load_json(folder / "release-plan.json")
    metadata = load_json(folder / plan["metadataAsset"])
    validate_metadata(
        metadata,
        folder / plan["apkAsset"],
        plan,
        expected_commit=os.environ["GITHUB_SHA"],
        expected_apk_sha256=candidate_outputs()["candidate_apk_sha256"],
    )


def scope() -> None:
    values = dict(line.split("=", 1) for line in ChangeScope("full", True).github_output().splitlines())
    values.update(
        verification_tree=subprocess.check_output(
            ["git", "rev-parse", "HEAD^{tree}"], text=True, cwd=ROOT
        ).strip(),
        reuse_pr_verification="false",
    )
    output(values)
    summary("Probe scope", {**context(), "verification_tree": values["verification_tree"]})


def prepare() -> None:
    folder = candidate_dir()
    folder.mkdir(parents=True, exist_ok=True)
    contract = read_properties(ROOT / "release" / "release.properties")
    contract.update(
        packageName="example.release.rerun.probe",
        apkAsset="ProbePayload.bin",
        metadataAsset="probe-metadata.json",
        expectedSignerSha256="b" * 64,
    )
    plan = release_plan(contract, os.environ["GITHUB_SHA"], [])
    payload = folder / plan["apkAsset"]
    payload.write_text(
        "Synthetic release rerun fixture. This is not an APK.\n"
        + json.dumps(context(), sort_keys=True)
        + "\n",
        encoding="utf-8",
    )
    metadata = build_metadata(plan, payload)
    write_json(folder / "release-plan.json", plan)
    write_json(folder / plan["metadataAsset"], metadata)
    values = {
        "candidate_run_id": os.environ["GITHUB_RUN_ID"],
        "candidate_run_attempt": os.environ["GITHUB_RUN_ATTEMPT"],
        "candidate_commit_sha": os.environ["GITHUB_SHA"],
        "candidate_apk_sha256": metadata["sha256"],
        "already_published": "false",
        "upgrade_sources": '["baseline-production","current-production"]',
    }
    output(values)
    summary("Prepared synthetic candidate", values)


def record_package() -> None:
    summary("Uploaded immutable candidate", {
        **context(),
        "candidate_artifact_id": os.environ["PROBE_ARTIFACT_ID"],
        "candidate_apk_sha256": os.environ["PROBE_APK_SHA256"],
    })


def consume() -> None:
    gate("candidate")
    source = os.environ["UPGRADE_SOURCE"]
    observed = {**identity(), "source": source}
    if source == "current-production" and os.environ["GITHUB_RUN_ATTEMPT"] == "1":
        summary("Intentional failure before candidate consumption", observed)
        raise ValueError("Controlled first-attempt consumer failure; rerun failed jobs.")
    validate_payload()
    summary("Candidate consumed with verified bytes", observed)


def publish() -> None:
    gate("publish")
    validate_payload()
    observed = identity()
    if int(os.environ["GITHUB_RUN_ATTEMPT"]) < 3:
        summary("Intentional failure before the publish marker", observed)
        raise ValueError("Controlled publish failure; rerun only this publish job.")
    marker = {**observed, "probe_publish_marker": True}
    write_json(Path(os.environ["RUNNER_TEMP"]) / "rerun-probe-publish-marker.json", marker)
    summary("PROBE PUBLISH MARKER", marker)


def main() -> int:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("command", choices=("scope", "prepare", "record-package", "gate", "consume", "publish"))
    parser.add_argument("--stage", choices=("candidate", "publish"))
    args = parser.parse_args()
    try:
        if args.command == "gate":
            if args.stage is None:
                parser.error("gate requires --stage")
            gate(args.stage)
        else:
            {
                "scope": scope,
                "prepare": prepare,
                "record-package": record_package,
                "consume": consume,
                "publish": publish,
            }[args.command]()
    except (ValueError, KeyError, TypeError, OSError) as error:
        print(f"Probe stopped: {error}", file=sys.stderr, flush=True)
        return 1
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
