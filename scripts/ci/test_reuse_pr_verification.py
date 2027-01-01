import unittest

from change_scope import POLICY_VERSION, SOAK_JOB, policy_job, required_jobs
from reuse_pr_verification import ReuseDecision, decide, live_decision


MAIN = "main-sha"
HEAD = "head-sha"
TREE = "1" * 40
RUN = 42


def pull(number=7, main_sha=MAIN, head_sha=HEAD, base="main", merged=True):
    return {
        "number": number,
        "merged_at": "2026-09-07T10:00:00Z" if merged else None,
        "merge_commit_sha": main_sha,
        "base": {"ref": base},
        "head": {"sha": head_sha},
    }


def run(run_id=RUN, head_sha=HEAD, conclusion="success", created="2026-09-07"):
    return {
        "id": run_id,
        "event": "pull_request",
        "head_sha": head_sha,
        "status": "completed",
        "conclusion": conclusion,
        "created_at": created,
    }


def jobs(conclusion="success", profile="full", soak=False):
    return [
        {"name": name, "status": "completed", "conclusion": conclusion}
        for name in (*required_jobs(profile, soak_required=soak), f"verification-content ({TREE})")
    ]


def decision(**overrides):
    values = dict(
        event_name="push",
        ref="refs/heads/main",
        release_required=True,
        profile="full",
        policy_version=POLICY_VERSION,
        soak_required=False,
        main_sha=MAIN,
        main_tree=TREE,
        pulls=[pull()],
        head_trees={HEAD: TREE},
        runs=[run()],
        jobs_by_run={RUN: jobs()},
    )
    values.update(overrides)
    return decide(**values)


class EvidenceApi:
    """Explicit endpoint observations; unexpected or unavailable reads fail the test."""

    def __init__(self, count):
        self.calls = []
        self.pulls_path = f"repos/owner/repo/commits/{MAIN}/pulls?per_page=100"
        self.head_path = f"repos/owner/repo/git/commits/{HEAD}"
        self.runs_path = (f"repos/owner/repo/actions/workflows/verify.yml/runs"
                          f"?head_sha={HEAD}&event=pull_request&per_page=100")
        self.latest = count
        self.responses = {
            self.pulls_path: [pull()],
            f"repos/owner/repo/git/commits/{MAIN}": {"tree": {"sha": TREE}},
            self.head_path: {"tree": {"sha": TREE}},
            # Equal timestamps also exercise the run-ID tie breaker, independently of API order.
            self.runs_path: {"workflow_runs": [run(run_id=i) for i in range(1, count + 1)],
                             "total_count": count},
        }
        for i in range(1, count + 1):
            self.responses[self.job_path(i)] = {"jobs": jobs(), "total_count": len(jobs())}

    def job_path(self, run_id):
        return f"repos/owner/repo/actions/runs/{run_id}/jobs?per_page=100"

    def request(self, endpoint):
        self.calls.append(endpoint)
        response = self.responses[endpoint]
        if isinstance(response, Exception):
            raise response
        return response

    def decide(self, **overrides):
        args = dict(event_name="push", ref="refs/heads/main", release_required=True,
                    profile="full", policy_version=POLICY_VERSION, soak_required=False,
                    repository="owner/repo", main_sha=MAIN, workflow="verify.yml",
                    request=self.request)
        args.update(overrides)
        return live_decision(**args)

    @property
    def job_calls(self):
        return [path for path in self.calls if "/jobs?" in path]


class ReusePrVerificationTest(unittest.TestCase):
    def test_identical_squash_and_green_product_gate_are_reused(self):
        self.assertEqual(
            ReuseDecision(True, "identical_tree_and_green_pr", 7, HEAD, RUN),
            decision(),
        )

    def test_full_proof_requires_matching_tree_policy_and_target_job(self):
        self.assertTrue(decision().reuse)
        self.assertFalse(decision(head_trees={HEAD: "2" * 40}).reuse)
        self.assertFalse(decision(policy_version="2").reuse)
        self.assertFalse(decision(policy_version="4").reuse)
        old = [dict(job, name="verification-policy (4, full, soak=false)")
               if job["name"] == policy_job("full") else job for job in jobs()]
        self.assertFalse(decision(jobs_by_run={RUN: old}).reuse)
        self.assertFalse(decision(runs=[run(conclusion="failure")]).reuse)
        missing = [job for job in jobs() if job["name"] != "quality-android"]
        self.assertFalse(decision(jobs_by_run={RUN: missing}).reuse)
        obsolete = [dict(job, name="verification-policy (2, full)")
                    if job["name"] == policy_job("full") else job for job in jobs()]
        self.assertFalse(decision(jobs_by_run={RUN: obsolete}).reuse)

    def test_soak_reuse_requires_the_matching_policy_and_unique_green_job(self):
        good = jobs(soak=True)
        self.assertTrue(decision(soak_required=True, jobs_by_run={RUN: good}).reuse)
        self.assertFalse(decision(jobs_by_run={RUN: good}).reuse)
        self.assertFalse(decision(soak_required=True).reuse)
        self.assertFalse(decision(soak_required=True, policy_version="3", jobs_by_run={RUN: good}).reuse)
        matched = next(job for job in good if job["name"] == SOAK_JOB)
        variants = [
            [job for job in good if job is not matched],
            good + [dict(matched)],
            [dict(job, name="soak") if job is matched else job for job in good],
            [dict(job, status="in_progress") if job is matched else job for job in good],
        ]
        for outcome in ("failure", "cancelled", "skipped", None):
            variants.append([dict(job, conclusion=outcome) if job is matched else job for job in good])
        for evidence in variants:
            self.assertFalse(decision(soak_required=True, jobs_by_run={RUN: evidence}).reuse)
        self.assertFalse(decision(soak_required=True, head_trees={HEAD: "2" * 40},
                                  jobs_by_run={RUN: good}).reuse)
        self.assertFalse(decision(soak_required=True, runs=[run(run_id=43, conclusion="failure",
                                                               created="2026-09-08"), run()],
                                  jobs_by_run={RUN: good}).reuse)

    def test_non_main_and_manual_runs_never_reuse(self):
        self.assertEqual("not_main_push", decision(event_name="pull_request").reason)
        self.assertEqual("not_main_push", decision(ref="refs/heads/other").reason)

    def test_non_product_profiles_can_reuse_complete_matching_proof(self):
        for profile in ("docs", "host", "full"):
            self.assertTrue(decision(release_required=False, profile=profile,
                                    jobs_by_run={RUN: jobs(profile=profile)}).reuse)

    def test_profile_and_policy_must_match(self):
        self.assertFalse(decision(profile="today").reuse)
        self.assertFalse(decision(profile="editor-ui").reuse)
        self.assertFalse(decision(profile="unknown").reuse)
        self.assertFalse(decision(policy_version="old").reuse)
        self.assertFalse(decision(profile="host").reuse)
        self.assertFalse(decision(profile="host", release_required=False).reuse)
        self.assertFalse(decision(jobs_by_run={RUN: jobs() + [
            {"name": policy_job("host"), "status": "completed", "conclusion": "success"}
        ]}).reuse)

    def test_merge_pr_must_be_unique_and_target_main(self):
        self.assertEqual("merged_pr_not_unique", decision(pulls=[]).reason)
        self.assertEqual("merged_pr_not_unique", decision(pulls=[pull(main_sha="other")]).reason)
        self.assertEqual(
            "merged_pr_not_unique",
            decision(pulls=[pull(), pull(number=8)]).reason,
        )
        self.assertEqual(
            "merged_pr_not_unique", decision(pulls=[pull(base="release")]).reason
        )
        self.assertEqual(
            "merged_pr_not_unique", decision(pulls=[pull(merged=False)]).reason
        )

    def test_tree_mismatch_falls_back_to_full_main_verification(self):
        self.assertEqual("tree_mismatch", decision(head_trees={HEAD: "other"}).reason)
        self.assertEqual("tree_mismatch", decision(main_tree="").reason)

    def test_each_selected_job_must_have_succeeded(self):
        for name in required_jobs("full"):
            with self.subTest(name=name):
                incomplete = jobs()
                for job in incomplete:
                    if job["name"] == name:
                        job["conclusion"] = "skipped"
                self.assertEqual(
                    "selected_pr_evidence_missing",
                    decision(jobs_by_run={RUN: incomplete}).reason,
                )

    def test_latest_bad_run_cannot_reuse_an_older_green_run(self):
        newer = run(run_id=43, created="2026-09-08")
        selected = decision(
            runs=[newer, run()],
            jobs_by_run={43: jobs("failure"), RUN: jobs()},
        )
        self.assertFalse(selected.reuse)

    def test_failed_or_wrong_head_workflow_is_not_evidence(self):
        self.assertEqual(
            "latest_pr_run_not_green",
            decision(runs=[run(conclusion="failure")]).reason,
        )
        self.assertEqual(
            "selected_pr_evidence_missing",
            decision(runs=[run(head_sha="other")]).reason,
        )

    def test_missing_duplicate_incomplete_or_red_individual_jobs_are_rejected(self):
        for profile in ("docs", "host", "full"):
            for name in required_jobs(profile):
                good = jobs(profile=profile)
                matched = next(j for j in good if j["name"] == name)
                variants = [
                    [j for j in good if j["name"] != name],
                    good + [dict(matched)],
                ]
                for conclusion in ("failure", "skipped", "cancelled", None):
                    variants.append([dict(j, conclusion=conclusion) if j["name"] == name else j
                                     for j in good])
                variants.append([dict(j, status="in_progress") if j["name"] == name else j
                                 for j in good])
                for evidence in variants:
                    with self.subTest(profile=profile, job=name, evidence=evidence):
                        self.assertFalse(decision(profile=profile,
                            release_required=profile == "full",
                            jobs_by_run={RUN: evidence}).reuse)

    def test_tested_merge_tree_must_match_even_when_pr_head_matches_main(self):
        name = f"verification-content ({TREE})"
        good = jobs()
        witness = next(job for job in good if job["name"] == name)
        variants = [
            [job for job in good if job["name"] != name],
            good + [dict(witness)],
            [dict(job, name=f"verification-content ({'2' * 40})")
             if job["name"] == name else job for job in good],
        ]
        for outcome in ("failure", "skipped", "cancelled", None):
            variants.append([dict(job, conclusion=outcome) if job["name"] == name else job
                             for job in good])
        variants.append([dict(job, status="in_progress") if job["name"] == name else job
                         for job in good])
        for evidence in variants:
            with self.subTest(evidence=evidence):
                self.assertFalse(decision(jobs_by_run={RUN: evidence}).reuse)
        self.assertFalse(decision(main_tree="bad", head_trees={HEAD: "bad"}).reuse)
        self.assertFalse(decision(pulls=[pull(head_sha=MAIN)], runs=[run(head_sha=MAIN)],
                                  head_trees={MAIN: "2" * 40}).reuse)

    def test_live_job_evidence_must_be_complete(self):
        for count in (len(jobs()), len(jobs()) + 1, None):
            responses = {
                f"repos/owner/repo/git/commits/{MAIN}": {"tree": {"sha": TREE}},
                f"repos/owner/repo/commits/{MAIN}/pulls?per_page=100": [pull()],
                f"repos/owner/repo/git/commits/{HEAD}": {"tree": {"sha": TREE}},
                f"repos/owner/repo/actions/workflows/verify.yml/runs?head_sha={HEAD}&event=pull_request&per_page=100": {"workflow_runs": [run()], "total_count": 1},
                f"repos/owner/repo/actions/runs/{RUN}/jobs?per_page=100": {"jobs": jobs(), "total_count": count},
            }
            result = live_decision(event_name="push", ref="refs/heads/main", release_required=True,
                profile="full", policy_version=POLICY_VERSION, soak_required=False, repository="owner/repo", main_sha=MAIN,
                workflow="verify.yml", request=responses.__getitem__)
            self.assertEqual(count == len(jobs()), result.reuse)
            if count != len(jobs()):
                self.assertEqual("evidence_unavailable", result.reason)

    def test_live_reads_only_the_selected_run_at_normal_and_tenfold_history(self):
        for count in (1, 10):
            api = EvidenceApi(count)
            # Both missing and failing historical endpoints must be irrelevant.
            for run_id in range(1, count):
                if run_id % 2:
                    api.responses[api.job_path(run_id)] = OSError("old jobs unavailable")
                else:
                    del api.responses[api.job_path(run_id)]
            result = api.decide()
            self.assertTrue(result.reuse)
            self.assertEqual(count, result.run_id)
            self.assertEqual(5, len(api.calls))
            self.assertEqual([api.job_path(count)], api.job_calls)

    def test_live_selected_failure_never_falls_back_to_old_green_jobs(self):
        for count in (1, 10):
            for failure in (OSError("latest unavailable"),
                            {"jobs": jobs("failure"), "total_count": len(jobs())}):
                api = EvidenceApi(count)
                api.responses[api.job_path(count)] = failure
                result = api.decide()
                self.assertFalse(result.reuse)
                self.assertEqual([api.job_path(count)], api.job_calls)
            for status, conclusion in (("completed", "failure"), ("in_progress", None),
                                       ("queued", None), ("completed", "cancelled")):
                api = EvidenceApi(count)
                api.responses[api.runs_path]["workflow_runs"][-1].update(
                    status=status, conclusion=conclusion)
                self.assertEqual("latest_pr_run_not_green", api.decide().reason)
                self.assertEqual([], api.job_calls)
                self.assertEqual(4, len(api.calls))

    def test_live_missing_run_timestamp_prevents_reuse_before_job_lookup(self):
        api = EvidenceApi(2)
        newer = api.responses[api.runs_path]["workflow_runs"][-1]
        newer["conclusion"] = "failure"
        del newer["created_at"]
        self.assertFalse(api.decide().reuse)
        self.assertEqual([], api.job_calls)
        self.assertEqual(4, len(api.calls))

    def test_live_rejects_identity_before_reading_dependent_evidence(self):
        for count in (1, 10):
            api = EvidenceApi(count)
            api.responses[api.pulls_path] = [pull(main_sha="other")]
            self.assertEqual("merged_pr_not_unique", api.decide().reason)
            self.assertEqual([api.pulls_path], api.calls)
            api = EvidenceApi(count)
            api.responses[api.pulls_path].append(pull(number=8))
            self.assertEqual("merged_pr_not_unique", api.decide().reason)
            self.assertEqual([api.pulls_path], api.calls)
            api = EvidenceApi(count)
            api.responses[api.head_path] = {"tree": {"sha": "2" * 40}}
            self.assertEqual("tree_mismatch", api.decide().reason)
            self.assertEqual(3, len(api.calls))
            self.assertNotIn(api.runs_path, api.calls)

    def test_live_requires_complete_run_and_job_observations(self):
        for count in (1, 10):
            for collection in ("runs", "jobs"):
                for invalid_count in (None, 0, 1000):
                    api = EvidenceApi(count)
                    path = api.runs_path if collection == "runs" else api.job_path(count)
                    api.responses[path]["total_count"] = invalid_count
                    self.assertEqual("evidence_unavailable", api.decide().reason)
                    self.assertEqual([] if collection == "runs" else [api.job_path(count)],
                                     api.job_calls)

    def test_live_interruption_at_each_selected_boundary_is_fail_closed_and_retryable(self):
        for count in (1, 10):
            api = EvidenceApi(count)
            self.assertTrue(api.decide().reuse)
            sequence = list(api.calls)
            for endpoint in sequence:
                interrupted = EvidenceApi(count)
                original = interrupted.responses[endpoint]
                interrupted.responses[endpoint] = OSError("interrupted")
                self.assertEqual("evidence_unavailable", interrupted.decide().reason)
                self.assertEqual(sequence[:sequence.index(endpoint) + 1], interrupted.calls)
                interrupted.responses[endpoint] = original
                interrupted.calls.clear()
                self.assertTrue(interrupted.decide().reuse)
                self.assertEqual(sequence, interrupted.calls)

    def test_live_ineligible_policy_never_reads_evidence(self):
        for overrides in ({"event_name": "pull_request"}, {"ref": "refs/heads/other"},
                          {"policy_version": "old"}, {"profile": "host"}):
            api = EvidenceApi(10)
            self.assertFalse(api.decide(**overrides).reuse)
            self.assertEqual([], api.calls)

    def test_live_selects_latest_only_among_matching_pr_runs(self):
        api = EvidenceApi(10)
        for irrelevant in (dict(run(run_id=11), event="push"), run(run_id=12, head_sha="other")):
            api.responses[api.runs_path]["workflow_runs"].append(irrelevant)
        api.responses[api.runs_path]["total_count"] += 2
        self.assertEqual(10, api.decide().run_id)
        self.assertEqual([api.job_path(10)], api.job_calls)

    def test_live_api_failure_is_fail_closed(self):
        def broken(_endpoint):
            raise OSError("offline")

        result = live_decision(
            event_name="push",
            ref="refs/heads/main",
            release_required=True,
            profile="full",
            policy_version=POLICY_VERSION,
            soak_required=False,
            repository="owner/repo",
            main_sha=MAIN,
            workflow="verify.yml",
            request=broken,
        )
        self.assertFalse(result.reuse)
        self.assertEqual("evidence_unavailable", result.reason)


if __name__ == "__main__":
    unittest.main()
