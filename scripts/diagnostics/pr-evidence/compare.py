#!/usr/bin/env python3
"""Compare trusted Git source with the worktree using the same offline API observations.

No network, checkout, build or artifact mutation. Only execute a baseline you trust:
  PYTHONDONTWRITEBYTECODE=1 python3 scripts/diagnostics/pr-evidence/compare.py
"""
from __future__ import annotations

import argparse
import json
from pathlib import Path
import subprocess
import sys
import types
from unittest.mock import patch

ROOT = Path(__file__).resolve().parents[3]
sys.path.insert(0, str(ROOT / "scripts/ci"))
import reuse_pr_verification
from test_reuse_pr_verification import EvidenceApi, pull


def load_baseline(ref: str):
    source = subprocess.check_output(
        ["git", "show", f"{ref}:scripts/ci/reuse_pr_verification.py"], cwd=ROOT, text=True)
    module = types.ModuleType("baseline_pr_evidence")
    sys.modules[module.__name__] = module
    exec(compile(source, f"{ref}:reuse_pr_verification.py", "exec"), module.__dict__)
    return module


def measure(implementation, count: int, case: str) -> dict:
    api = EvidenceApi(count)
    if case == "old_jobs_unavailable":
        for run_id in range(1, count):
            api.responses[api.job_path(run_id)] = OSError("historical jobs unavailable")
    elif case == "latest_jobs_unavailable":
        api.responses[api.job_path(count)] = OSError("selected jobs unavailable")
    elif case == "latest_failed":
        api.responses[api.runs_path]["workflow_runs"][-1]["conclusion"] = "failure"
    elif case == "ambiguous_pr":
        api.responses[api.pulls_path].append(pull(number=8))
    elif case == "tree_mismatch":
        api.responses[api.head_path] = {"tree": {"sha": "2" * 40}}
    elif case == "incomplete_jobs":
        api.responses[api.job_path(count)]["total_count"] += 1
    elif case == "incomplete_runs":
        api.responses[api.runs_path]["total_count"] += 1
    with patch("test_reuse_pr_verification.live_decision", implementation.live_decision):
        decision = api.decide()
    return {"requests": len(api.calls), "job_requests": len(api.job_calls),
            "job_rows": sum(len(api.responses[path].get("jobs", [])) for path in api.job_calls
                            if isinstance(api.responses[path], dict)),
            "reuse": decision.reuse, "reason": decision.reason, "run_id": decision.run_id}


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--baseline", default="4ec6924dce2acdc4180541a4b86d7536699c1249")
    args = parser.parse_args()
    baseline = load_baseline(args.baseline)
    for count in (1, 10):
        for case in ("normal", "old_jobs_unavailable", "latest_jobs_unavailable", "latest_failed",
                     "ambiguous_pr", "tree_mismatch", "incomplete_jobs", "incomplete_runs"):
            print(json.dumps({"runs": count, "case": case,
                              "before": measure(baseline, count, case),
                              "after": measure(reuse_pr_verification, count, case)}, sort_keys=True))


if __name__ == "__main__":
    main()
