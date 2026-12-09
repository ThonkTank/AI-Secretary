#!/usr/bin/env python3
"""Validate selected job outcomes and the classifier contract, failing closed."""
from __future__ import annotations

import argparse
import json
import os
import re

from change_scope import ChangeScope, POLICY_VERSION


def validate(stage: str, needs: dict, *, event: str, ref: str,
             run_id: str | None = None, run_attempt: str | None = None,
             commit: str | None = None) -> None:
    def result(job: str, expected: str = "success") -> None:
        actual = needs.get(job, {}).get("result")
        if actual != expected:
            raise ValueError(f"{job}: expected {expected}, got {actual!r}")

    result("release_scope")
    outputs = needs["release_scope"].get("outputs", {})
    if not re.fullmatch(r"[0-9a-f]{40}", outputs.get("verification_tree", "")):
        raise ValueError("Missing or invalid checked-out content tree")
    if outputs.get("verification_policy") != POLICY_VERSION:
        raise ValueError("Unsupported or missing policy version")
    if outputs.get("release_required") not in {"true", "false"}:
        raise ValueError("Missing release decision")
    if outputs.get("soak_required") not in {"true", "false"}:
        raise ValueError("Missing soak decision")
    scope = ChangeScope(outputs.get("verification_profile"), outputs["release_required"] == "true",
                        soak_required=outputs["soak_required"] == "true")
    expected = dict(line.split("=", 1) for line in scope.github_output().splitlines())
    for key, value in expected.items():
        if key == "verification_reasons":
            continue
        if outputs.get(key) != value:
            raise ValueError(f"Inconsistent scope output: {key}")
    reuse = outputs.get("reuse_pr_verification")
    if reuse not in {"true", "false"}:
        raise ValueError("Missing reuse decision")
    if reuse == "true":
        if event != "push" or ref != "refs/heads/main":
            raise ValueError("Reuse is only allowed on main push")
        if not all(outputs.get(key) for key in (
                "verification_pr_number", "verification_pr_head_sha", "verification_run_id")):
            raise ValueError("Reuse proof identifiers missing")
    if stage == "policy":
        return
    if stage in {"candidate", "publish"}:
        if not scope.release_required or event == "pull_request" or ref != "refs/heads/main":
            raise ValueError("Candidate consumption requires a release on main")
        result("package")
        candidate = needs["package"].get("outputs", {})
        if candidate.get("already_published") != "false":
            raise ValueError("Missing or already-published candidate")
        for name, value in (
            ("current run ID", run_id), ("current run attempt", run_attempt),
            ("candidate artifact ID", candidate.get("candidate_artifact_id")),
            ("upgrade evidence artifact ID", candidate.get("upgrade_evidence_artifact_id")),
            ("candidate run ID", candidate.get("candidate_run_id")),
            ("candidate run attempt", candidate.get("candidate_run_attempt")),
        ):
            if not isinstance(value, str) or re.fullmatch(r"[1-9][0-9]*", value) is None:
                raise ValueError(f"{name} must be a single positive decimal integer")
        if candidate["candidate_artifact_id"] == candidate["upgrade_evidence_artifact_id"]:
            raise ValueError("Candidate and upgrade evidence must be distinct artifacts")
        if candidate["candidate_run_id"] != run_id:
            raise ValueError("Candidate belongs to a different workflow run")
        # A selective downstream rerun retains the successful producer's outputs.
        # Bind to that producer instead of requiring a fresh package on every retry.
        if int(candidate["candidate_run_attempt"]) > int(run_attempt):
            raise ValueError("Candidate belongs to a future workflow attempt")
        for name, length in (("candidate_commit_sha", 40), ("candidate_apk_sha256", 64)):
            value = candidate.get(name)
            if not isinstance(value, str) or re.fullmatch(rf"[0-9a-f]{{{length}}}", value) is None:
                raise ValueError(f"Missing or invalid {name}")
        if candidate["candidate_commit_sha"] != commit:
            raise ValueError("Candidate belongs to a different commit")
        if stage == "publish":
            result("current-upgrade")
        return
    result("verification-policy")
    result("verification-content")

    def selected(job: str, required: bool) -> None:
        result(job, "success" if required and reuse != "true" else "skipped")

    if stage == "quality":
        if not scope.quality_required:
            raise ValueError("Quality aggregate must be skipped for docs")
        selected("quality-host", True)
        selected("quality-android", scope.instrumentation_required)
    elif stage in {"android", "pr"}:
        result("quality", "success" if scope.quality_required else "skipped")
        if stage == "android":
            selected("quality-android", scope.instrumentation_required)
            selected("gesture-soak", scope.soak_required)
        else:
            if event != "pull_request":
                raise ValueError("PR gate requires a pull_request event")
            result("instrumentation-gate")
    else:
        raise ValueError(f"Unknown gate stage: {stage}")


def main() -> int:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("stage", choices=("policy", "quality", "android", "pr", "candidate", "publish"))
    args = parser.parse_args()
    try:
        candidate_context = {}
        if args.stage in {"candidate", "publish"}:
            candidate_context = {"run_id": os.environ["GITHUB_RUN_ID"],
                                 "run_attempt": os.environ["GITHUB_RUN_ATTEMPT"],
                                 "commit": os.environ["GITHUB_SHA"]}
        validate(args.stage, json.loads(os.environ["VERIFICATION_NEEDS"]),
                 event=os.environ["GITHUB_EVENT_NAME"], ref=os.environ["GITHUB_REF"],
                 **candidate_context)
    except (ValueError, KeyError, TypeError, AttributeError) as error:
        parser.exit(1, f"Verification denied: {error}\n")
    print(f"{args.stage}: selected verification contract satisfied")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
