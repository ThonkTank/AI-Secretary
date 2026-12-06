import copy
import json
import os
from pathlib import Path
import subprocess
import sys
import tempfile
import unittest

from change_scope import ChangeScope
from verification_gate import validate


CANDIDATE_CONTEXT = {"run_id": "42", "run_attempt": "2", "commit": "a" * 40}


def evidence(profile, reuse=False):
    scope = ChangeScope(profile, profile in {"today", "editor-ui", "full"})
    outputs = dict(line.split("=", 1) for line in scope.github_output().splitlines())
    outputs.update(verification_tree="1" * 40, reuse_pr_verification=str(reuse).lower(), verification_pr_number="7",
                   verification_pr_head_sha="head", verification_run_id="42")
    needs = {"release_scope": {"result": "success", "outputs": outputs},
             "verification-policy": {"result": "success"},
             "verification-content": {"result": "success"},
             "instrumentation-gate": {"result": "success"},
             "quality": {"result": "success" if scope.quality_required else "skipped"}}
    for job, required in {
        "quality-contracts": scope.quality_required, "quality-goldens": scope.goldens_required,
        "quality-build": scope.build_required, "instrumentation": scope.normal_instrumentation_required,
        "animation-instrumentation": scope.instrumentation_required,
    }.items():
        needs[job] = {"result": "success" if required and not reuse else "skipped"}
    return needs


def candidate_evidence(profile="full", attempt="1"):
    needs = evidence(profile)
    needs.update(package={"result": "success", "outputs": {
        "already_published": "false",
        "candidate_artifact_id": "314",
        "candidate_run_id": CANDIDATE_CONTEXT["run_id"],
        "candidate_run_attempt": attempt,
        "candidate_commit_sha": CANDIDATE_CONTEXT["commit"],
        "candidate_apk_sha256": "b" * 64,
    }}, **{"current-upgrade": {"result": "success"}})
    return needs


class VerificationGateTest(unittest.TestCase):
    def test_all_profiles_and_verified_main_reuse_select_exact_jobs(self):
        for profile in ("docs", "host", "today", "editor-ui", "full"):
            for reuse in (False, True):
                for stage in ("policy", "quality", "android", "pr"):
                    if (stage == "quality" and profile == "docs") or (stage == "pr" and reuse):
                        continue
                    with self.subTest(profile=profile, reuse=reuse, stage=stage):
                        validate(stage, evidence(profile, reuse),
                                 event="push" if reuse else "pull_request", ref="refs/heads/main")

    def test_missing_red_or_unexpected_skipped_dependencies_are_denied(self):
        stages = {
            "quality": ("release_scope", "verification-policy", "verification-content", "quality-contracts", "quality-goldens", "quality-build"),
            "android": ("release_scope", "verification-policy", "verification-content", "quality", "instrumentation", "animation-instrumentation"),
            "pr": ("release_scope", "verification-policy", "verification-content", "quality", "instrumentation-gate"),
        }
        for stage, dependencies in stages.items():
            for dependency in dependencies:
                for result in (None, "skipped", "failure", "cancelled"):
                    needs = evidence("full")
                    needs[dependency]["result"] = result
                    with self.subTest(stage=stage, dependency=dependency, result=result):
                        with self.assertRaises(ValueError):
                            validate(stage, needs, event="pull_request", ref="refs/pull/7/merge")

    def test_tampered_scope_outputs_do_not_silently_skip_work(self):
        good = evidence("full")
        for key in good["release_scope"]["outputs"]:
            if key in {"verification_reasons", "verification_pr_number", "verification_pr_head_sha", "verification_run_id"}:
                continue
            needs = copy.deepcopy(good)
            needs["release_scope"]["outputs"][key] = ""
            with self.subTest(key=key), self.assertRaises(ValueError):
                validate("policy", needs, event="pull_request", ref="refs/pull/7/merge")

    def test_editor_required_outcomes_and_exact_native_selection_cannot_be_downgraded(self):
        for stage, required in {
            "quality": ("quality-contracts", "quality-goldens", "quality-build"),
            "android": ("quality", "animation-instrumentation"),
            "pr": ("quality", "instrumentation-gate"),
        }.items():
            for job in required:
                for outcome in (None, "failure", "cancelled", "skipped"):
                    needs = evidence("editor-ui")
                    needs[job]["result"] = outcome
                    with self.subTest(stage=stage, job=job, outcome=outcome), self.assertRaises(ValueError):
                        validate(stage, needs, event="pull_request", ref="refs/pull/7/merge")
        for key in ("goldens_required", "instrumentation_required", "build_required", "release_required"):
            needs = evidence("editor-ui")
            needs["release_scope"]["outputs"][key] = "false"
            with self.subTest(flag=key), self.assertRaises(ValueError):
                validate("policy", needs, event="pull_request", ref="refs/pull/7/merge")
        good_matrix = ChangeScope("editor-ui", True).native_matrix
        variants = [
            {"include": good_matrix["include"][:-1]},
            {"include": good_matrix["include"] + [good_matrix["include"][0]]},
            {"include": [dict(lane, **{"test-classes": ""}) for lane in good_matrix["include"]]},
        ]
        for matrix in variants:
            needs = evidence("editor-ui")
            needs["release_scope"]["outputs"]["native_matrix"] = json.dumps(matrix, separators=(",", ":"))
            with self.subTest(matrix=matrix), self.assertRaises(ValueError):
                validate("policy", needs, event="pull_request", ref="refs/pull/7/merge")
        needs = evidence("editor-ui")
        needs["release_scope"]["outputs"]["verification_policy"] = "1"
        with self.assertRaises(ValueError):
            validate("policy", needs, event="pull_request", ref="refs/pull/7/merge")

    def test_reuse_on_pr_manual_run_or_without_proof_is_denied(self):
        for event, ref in (("pull_request", "refs/pull/7/merge"),
                           ("workflow_dispatch", "refs/heads/main"), ("push", "refs/heads/other")):
            with self.assertRaises(ValueError):
                validate("policy", evidence("full", True), event=event, ref=ref)
        for key in ("verification_pr_number", "verification_pr_head_sha", "verification_run_id"):
            needs = evidence("full", True)
            del needs["release_scope"]["outputs"][key]
            with self.assertRaises(ValueError):
                validate("policy", needs, event="push", ref="refs/heads/main")

    def test_an_unselected_job_must_be_skipped(self):
        needs = evidence("today")
        needs["instrumentation"]["result"] = "failure"
        with self.assertRaises(ValueError):
            validate("android", needs, event="pull_request", ref="refs/pull/7/merge")
        needs = evidence("host")
        needs["quality-build"]["result"] = "success"
        with self.assertRaises(ValueError):
            validate("quality", needs, event="pull_request", ref="refs/pull/7/merge")

    def test_publish_requires_all_selected_sources_and_package(self):
        for profile in ("today", "editor-ui", "full"):
            needs = candidate_evidence(profile)
            validate("publish", needs, event="push", ref="refs/heads/main", **CANDIDATE_CONTEXT)
            for job in ("package", "current-upgrade"):
                for outcome in (None, "failure", "cancelled", "skipped", "success"):
                    if outcome == needs[job]["result"]:
                        continue
                    bad = copy.deepcopy(needs)
                    bad[job]["result"] = outcome
                    with self.subTest(profile=profile, job=job, outcome=outcome), self.assertRaises(ValueError):
                        validate("publish", bad, event="push", ref="refs/heads/main", **CANDIDATE_CONTEXT)
            for event, ref in (("pull_request", "refs/heads/main"), ("push", "refs/heads/other")):
                with self.assertRaises(ValueError):
                    validate("publish", needs, event=event, ref=ref, **CANDIDATE_CONTEXT)
            needs["package"]["outputs"]["already_published"] = "true"
            with self.assertRaises(ValueError):
                validate("publish", needs, event="push", ref="refs/heads/main", **CANDIDATE_CONTEXT)
        for profile in ("docs", "host"):
            with self.assertRaises(ValueError):
                validate("publish", candidate_evidence(profile), event="push", ref="refs/heads/main",
                         **CANDIDATE_CONTEXT)

    def test_candidate_from_previous_or_current_attempt_is_valid_for_both_gates(self):
        for stage in ("candidate", "publish"):
            for attempt in ("1", "2"):
                for event in ("push", "workflow_dispatch"):
                    with self.subTest(stage=stage, attempt=attempt, event=event):
                        validate(stage, candidate_evidence(attempt=attempt), event=event,
                                 ref="refs/heads/main", **CANDIDATE_CONTEXT)

    def test_candidate_gate_precedes_upgrade_but_still_requires_package_and_release(self):
        needs = candidate_evidence()
        del needs["current-upgrade"]
        validate("candidate", needs, event="push", ref="refs/heads/main", **CANDIDATE_CONTEXT)
        for outcome in (None, "failure", "cancelled", "skipped"):
            bad = copy.deepcopy(needs)
            bad["package"]["result"] = outcome
            with self.subTest(outcome=outcome), self.assertRaises(ValueError):
                validate("candidate", bad, event="push", ref="refs/heads/main", **CANDIDATE_CONTEXT)
        for value in (None, "", "true"):
            bad = copy.deepcopy(needs)
            bad["package"]["outputs"]["already_published"] = value
            with self.subTest(already_published=value), self.assertRaises(ValueError):
                validate("candidate", bad, event="push", ref="refs/heads/main", **CANDIDATE_CONTEXT)
        for profile in ("docs", "host"):
            with self.subTest(profile=profile), self.assertRaises(ValueError):
                validate("candidate", candidate_evidence(profile), event="push", ref="refs/heads/main",
                         **CANDIDATE_CONTEXT)
        for event, ref in (("pull_request", "refs/heads/main"), ("push", "refs/heads/other")):
            with self.subTest(event=event, ref=ref), self.assertRaises(ValueError):
                validate("candidate", needs, event=event, ref=ref, **CANDIDATE_CONTEXT)

    def test_missing_or_malformed_candidate_outputs_are_denied_by_both_gates(self):
        invalid = {
            "candidate_artifact_id": (None, "", "0", "-1", "+314", "0314", "3.14", "314,315", "314 315", "314\n315", 314, [314]),
            "candidate_run_id": (None, "", "0", "-42", "042", "42 ", 42, "43"),
            "candidate_run_attempt": (None, "", "0", "-1", "01", "1.0", "1,2", 1, "3"),
            "candidate_commit_sha": (None, "", "a" * 39, "a" * 41, "A" * 40, "c" * 40, "a" * 40 + "\n"),
            "candidate_apk_sha256": (None, "", "b" * 63, "b" * 65, "B" * 64, "g" * 64, "b" * 64 + "\n"),
        }
        for stage in ("candidate", "publish"):
            for field, values in invalid.items():
                for value in values:
                    needs = candidate_evidence()
                    if value is None:
                        del needs["package"]["outputs"][field]
                    else:
                        needs["package"]["outputs"][field] = value
                    with self.subTest(stage=stage, field=field, value=value), self.assertRaises(ValueError):
                        validate(stage, needs, event="push", ref="refs/heads/main", **CANDIDATE_CONTEXT)

    def test_candidate_context_is_required_and_must_match(self):
        for stage in ("candidate", "publish"):
            for field, values in {
                "run_id": (None, "", "0", "43"),
                "run_attempt": (None, "", "0", "earlier"),
                "commit": (None, "", "c" * 40),
            }.items():
                for value in values:
                    context = dict(CANDIDATE_CONTEXT, **{field: value})
                    with self.subTest(stage=stage, field=field, value=value), self.assertRaises(ValueError):
                        validate(stage, candidate_evidence(), event="push", ref="refs/heads/main", **context)

    def run_cli_with_marker(self, stage, needs, marker, *, context=True):
        environment = dict(os.environ, VERIFICATION_NEEDS=json.dumps(needs),
                           GITHUB_EVENT_NAME="push", GITHUB_REF="refs/heads/main")
        for name, value in {
            "GITHUB_RUN_ID": CANDIDATE_CONTEXT["run_id"],
            "GITHUB_RUN_ATTEMPT": CANDIDATE_CONTEXT["run_attempt"],
            "GITHUB_SHA": CANDIDATE_CONTEXT["commit"],
        }.items():
            if context:
                environment[name] = value
            else:
                environment.pop(name, None)
        return subprocess.run([
            "bash", "-c", 'set -e\n"$1" "$2" "$3"\nprintf "allowed\\n" > "$4"\n',
            "verification-gate-probe", sys.executable,
            str(Path(__file__).with_name("verification_gate.py")), stage, str(marker),
        ], env=environment, capture_output=True, text=True, check=False)

    def test_cli_bad_candidate_blocks_publish(self):
        needs = candidate_evidence()
        needs["package"]["outputs"]["candidate_artifact_id"] = "314,315"
        with tempfile.TemporaryDirectory() as directory:
            marker = Path(directory) / "published"
            result = self.run_cli_with_marker("publish", needs, marker)
            self.assertNotEqual(0, result.returncode, result.stdout + result.stderr)
            self.assertFalse(marker.exists())
            self.assertIn("Verification denied:", result.stderr)

    def test_cli_valid_rerun_reaches_marker_and_invalid_evidence_stops_next_step(self):
        cases = []
        for stage in ("candidate", "publish"):
            cases.append((stage, "valid previous attempt", candidate_evidence(), True))
            for field, value in (("candidate_artifact_id", ""),
                                 ("candidate_run_id", "43"),
                                 ("candidate_run_attempt", "3"),
                                 ("candidate_commit_sha", "c" * 40)):
                needs = candidate_evidence()
                needs["package"]["outputs"][field] = value
                cases.append((stage, field, needs, False))
        for outcome in ("failure", "skipped"):
            needs = candidate_evidence()
            needs["current-upgrade"]["result"] = outcome
            cases.append(("publish", outcome + " upgrade", needs, False))
        for stage, reason, needs, success in cases:
            with self.subTest(stage=stage, reason=reason), tempfile.TemporaryDirectory() as directory:
                marker = Path(directory) / "next-step"
                result = self.run_cli_with_marker(stage, needs, marker)
                self.assertEqual(success, result.returncode == 0, result.stdout + result.stderr)
                self.assertEqual(success, marker.exists())
                if success:
                    self.assertEqual("allowed\n", marker.read_text())
                else:
                    self.assertIn("Verification denied:", result.stderr)

    def test_cli_requires_candidate_context_only_for_candidate_and_publish(self):
        for stage in ("policy", "candidate", "publish"):
            with self.subTest(stage=stage), tempfile.TemporaryDirectory() as directory:
                marker = Path(directory) / "next-step"
                result = self.run_cli_with_marker(stage, candidate_evidence(), marker, context=False)
                self.assertEqual(stage == "policy", result.returncode == 0, result.stdout + result.stderr)
                self.assertEqual(stage == "policy", marker.exists())
