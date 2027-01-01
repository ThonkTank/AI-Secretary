#!/usr/bin/env python3
"""Fail-closed proof that a main squash has already passed the selected PR gate."""

from __future__ import annotations

import argparse
from dataclasses import dataclass
import json
import os
import re
import subprocess
from typing import Callable, Iterable, Mapping, Sequence


from change_scope import ChangeScope, POLICY_VERSION, policy_job, required_jobs


@dataclass(frozen=True)
class ReuseDecision:
    reuse: bool
    reason: str
    pr_number: int | None = None
    pr_head_sha: str = ""
    run_id: int | None = None

    @staticmethod
    def denied(reason: str) -> "ReuseDecision":
        return ReuseDecision(False, reason)


def decide(
    *,
    event_name: str,
    ref: str,
    release_required: bool,
    profile: str,
    policy_version: str,
    soak_required: bool,
    main_sha: str,
    main_tree: str,
    pulls: Sequence[Mapping[str, object]],
    head_trees: Mapping[str, str],
    runs: Sequence[Mapping[str, object]],
    jobs_by_run: Mapping[int, Sequence[Mapping[str, object]]],
) -> ReuseDecision:
    return _decide(
        event_name=event_name, ref=ref, release_required=release_required,
        profile=profile, policy_version=policy_version, soak_required=soak_required,
        main_sha=main_sha, pulls_for_main=lambda: pulls,
        trees_for_head=lambda head_sha: (main_tree, head_trees.get(head_sha)),
        runs_for_head=lambda _head: runs, jobs_for_run=lambda run_id: jobs_by_run.get(run_id, ()),
    )


def _decide(
    *, event_name: str, ref: str, release_required: bool, profile: str,
    policy_version: str, soak_required: bool, main_sha: str,
    pulls_for_main: Callable[[], Sequence[Mapping[str, object]]],
    trees_for_head: Callable[[str], tuple[object, object]],
    runs_for_head: Callable[[str], Sequence[Mapping[str, object]]],
    jobs_for_run: Callable[[int], Sequence[Mapping[str, object]]],
) -> ReuseDecision:
    """Select authoritative evidence before requesting each dependent observation.

    Stored observations and GitHub use this same sequence. In particular, jobs may
    only be requested for the latest matching green run of the unique merged PR.
    Unrelated historical jobs are neither dependencies nor fallback witnesses.
    """
    if event_name != "push" or ref != "refs/heads/main":
        return ReuseDecision.denied("not_main_push")
    try:
        policy_job(profile, policy_version, soak_required=soak_required)
    except ValueError:
        return ReuseDecision.denied("unsupported_policy_or_profile")
    try:
        ChangeScope(profile, release_required, soak_required=soak_required)
    except ValueError:
        return ReuseDecision.denied("invalid_profile_release")
    merged = [
        pull
        for pull in pulls_for_main()
        if pull.get("merged_at")
        and pull.get("merge_commit_sha") == main_sha
        and _nested(pull, "base", "ref") == "main"
        and isinstance(_nested(pull, "head", "sha"), str)
    ]
    if len(merged) != 1:
        return ReuseDecision.denied("merged_pr_not_unique")
    pull = merged[0]
    head_sha = str(_nested(pull, "head", "sha"))
    main_tree, head_tree = trees_for_head(head_sha)
    if (not isinstance(main_tree, str) or not re.fullmatch(r"[0-9a-f]{40}", main_tree)
            or head_tree != main_tree):
        return ReuseDecision.denied("tree_mismatch")
    eligible = [
        run
        for run in runs_for_head(head_sha)
        if run.get("event") == "pull_request"
        and run.get("head_sha") == head_sha
        and isinstance(run.get("id"), int)
    ]
    # A later failed/incomplete run must not be hidden by an older green one.
    if any(not isinstance(run.get("created_at"), str) or not run["created_at"].strip()
           for run in eligible):
        return ReuseDecision.denied("selected_pr_evidence_missing")
    run = max(eligible, key=lambda value: (value["created_at"], int(value["id"])), default=None)
    if run is None:
        return ReuseDecision.denied("selected_pr_evidence_missing")
    if run.get("status") != "completed" or run.get("conclusion") != "success":
        return ReuseDecision.denied("latest_pr_run_not_green")
    run_id = int(run["id"])
    jobs = jobs_for_run(run_id)
    content_job = f"verification-content ({main_tree})"
    expected = (*required_jobs(profile, soak_required=soak_required), content_job)
    selected = {name: [job for job in jobs if job.get("name") == name]
                for name in expected}
    witnesses = [job.get("name") for job in jobs
                 if str(job.get("name", "")).startswith("verification-policy (")]
    content_witnesses = [job.get("name") for job in jobs
                         if str(job.get("name", "")).startswith("verification-content (")]
    if (witnesses == [policy_job(profile, policy_version, soak_required=soak_required)]
            and content_witnesses == [content_job]
            and all(len(matches) == 1
                    and matches[0].get("status") == "completed"
                    and matches[0].get("conclusion") == "success"
                    for matches in selected.values())):
        return ReuseDecision(
            True,
            "identical_tree_and_green_pr",
            int(pull["number"]),
            head_sha,
            run_id,
        )
    return ReuseDecision.denied("selected_pr_evidence_missing")


def live_decision(
    *,
    event_name: str,
    ref: str,
    release_required: bool,
    profile: str,
    policy_version: str,
    soak_required: bool,
    repository: str,
    main_sha: str,
    workflow: str,
    request: Callable[[str], object],
) -> ReuseDecision:
    def pulls_for_main() -> Sequence[Mapping[str, object]]:
        pulls = _sequence(request(f"repos/{repository}/commits/{main_sha}/pulls?per_page=100"))
        if len(pulls) >= 100:
            raise ValueError("Associated pull request evidence may be truncated")
        return pulls

    def trees_for_head(head_sha: str) -> tuple[object, object]:
        def tree(sha: str) -> object:
            return _nested(_mapping(request(f"repos/{repository}/git/commits/{sha}")), "tree", "sha")
        return tree(main_sha), tree(head_sha)

    def runs_for_head(head_sha: str) -> Sequence[Mapping[str, object]]:
        payload = _mapping(request(
            f"repos/{repository}/actions/workflows/{workflow}/runs"
            f"?head_sha={head_sha}&event=pull_request&per_page=100"
        ))
        runs = _sequence(payload.get("workflow_runs", []))
        if payload.get("total_count") != len(runs):
            raise ValueError("PR run evidence is truncated or lacks a count")
        return runs

    def jobs_for_run(run_id: int) -> Sequence[Mapping[str, object]]:
        payload = _mapping(request(f"repos/{repository}/actions/runs/{run_id}/jobs?per_page=100"))
        jobs = _sequence(payload.get("jobs", []))
        if payload.get("total_count") != len(jobs):
            raise ValueError("PR job evidence is truncated or lacks a count")
        return jobs

    try:
        return _decide(
            event_name=event_name, ref=ref, release_required=release_required,
            profile=profile, policy_version=policy_version, soak_required=soak_required,
            main_sha=main_sha, pulls_for_main=pulls_for_main, trees_for_head=trees_for_head,
            runs_for_head=runs_for_head, jobs_for_run=jobs_for_run,
        )
    except (KeyError, TypeError, ValueError, json.JSONDecodeError,
            subprocess.SubprocessError, OSError):
        return ReuseDecision.denied("evidence_unavailable")


def gh_request(endpoint: str) -> object:
    completed = subprocess.run(
        ["gh", "api", endpoint],
        check=True,
        capture_output=True,
        text=True,
    )
    return json.loads(completed.stdout)


def write_outputs(decision: ReuseDecision, destination: str | None) -> None:
    values = {
        "reuse_pr_verification": str(decision.reuse).lower(),
        "verification_reason": decision.reason,
        "verification_pr_number": "" if decision.pr_number is None
            else str(decision.pr_number),
        "verification_pr_head_sha": decision.pr_head_sha,
        "verification_run_id": "" if decision.run_id is None else str(decision.run_id),
    }
    content = "".join(f"{key}={value}\n" for key, value in values.items())
    if destination:
        with open(destination, "a", encoding="utf-8") as output:
            output.write(content)
    else:
        print(content, end="")


def _nested(value: Mapping[str, object], *path: str) -> object:
    current: object = value
    for key in path:
        if not isinstance(current, Mapping):
            return None
        current = current.get(key)
    return current


def _mapping(value: object) -> Mapping[str, object]:
    if not isinstance(value, Mapping):
        raise TypeError("Expected a JSON object")
    return value


def _sequence(value: object) -> Sequence[Mapping[str, object]]:
    if not isinstance(value, list) or any(not isinstance(item, Mapping) for item in value):
        raise TypeError("Expected a JSON object list")
    return value


def main(argv: Iterable[str] | None = None) -> int:
    parser = argparse.ArgumentParser(
        description="Prove whether main can reuse a content-identical green PR verification."
    )
    parser.add_argument("--event-name", required=True)
    parser.add_argument("--ref", required=True)
    parser.add_argument("--release-required", choices=("true", "false"), required=True)
    parser.add_argument("--profile", required=True)
    parser.add_argument("--policy-version", required=True)
    parser.add_argument("--soak-required", choices=("true", "false"), required=True)
    parser.add_argument("--repository", required=True)
    parser.add_argument("--main-sha", required=True)
    parser.add_argument("--workflow", default="verify.yml")
    arguments = parser.parse_args(argv)
    decision = live_decision(
        event_name=arguments.event_name,
        ref=arguments.ref,
        release_required=arguments.release_required == "true",
        profile=arguments.profile,
        policy_version=arguments.policy_version,
        soak_required=arguments.soak_required == "true",
        repository=arguments.repository,
        main_sha=arguments.main_sha,
        workflow=arguments.workflow,
        request=gh_request,
    )
    write_outputs(decision, os.environ.get("GITHUB_OUTPUT"))
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
