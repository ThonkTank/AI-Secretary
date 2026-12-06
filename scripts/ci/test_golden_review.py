"""Exercise real review commands against isolated Git repositories and PNG artifacts."""
import hashlib
import json
import os
from pathlib import Path
import shutil
import struct
import subprocess
import sys
import tempfile
import unittest
import xml.etree.ElementTree as ET
import zlib

import golden_review as review


SCRIPT = Path(review.__file__).resolve()
CLASS = "example.ComponentGoldenTest"


def png(red, width=1, height=1):
    def chunk(name, data):
        return (struct.pack(">I", len(data)) + name + data
                + struct.pack(">I", zlib.crc32(name + data)))
    pixels = b"".join(b"\x00" + bytes((red, 20, 30, 255)) * width for _ in range(height))
    return (b"\x89PNG\r\n\x1a\n"
            + chunk(b"IHDR", struct.pack(">IIBBBBB", width, height, 8, 6, 0, 0, 0))
            + chunk(b"IDAT", zlib.compress(pixels)) + chunk(b"IEND", b""))


class GoldenReviewTest(unittest.TestCase):
    def setUp(self):
        temporary = tempfile.TemporaryDirectory()
        self.addCleanup(temporary.cleanup)
        self.folder = Path(temporary.name)
        self.repo = self.folder / "repo"
        self.repo.mkdir()
        self.git("init", "-q")
        self.git("config", "user.name", "Golden Review Test")
        self.git("config", "user.email", "golden@example.invalid")
        self.write(".gitignore", "build/\n__pycache__/\n*.pyc\n")
        self.write("src/App.java", "class App {}\n")
        self.baselines = self.repo / review.BASELINES
        self.reports = self.repo / review.REPORTS
        self.junit = self.repo / "app/build/test-results/testInstrumentationUnitTest"
        self.registered = ["component/one.png", "component/two.png", "component/new.png",
                           "task-editor/wizard/locked.png", "all-tasks/locked.png",
                           "step-editor/locked.png"]
        self.write_register()
        for identity in self.registered:
            if identity != "component/new.png":
                self.write(review.BASELINES + "/" + identity, png(10))
        self.git("add", ".")
        self.git("commit", "-qm", "Initial test source")
        self.env = {key: value for key, value in os.environ.items()
                    if key not in {"CI", "GITHUB_ACTIONS"}}

    def git(self, *args):
        return subprocess.check_output(["git", *args], cwd=self.repo, stderr=subprocess.PIPE)

    def write(self, relative, value):
        path = self.repo / relative
        path.parent.mkdir(parents=True, exist_ok=True)
        path.write_bytes(value if isinstance(value, bytes) else value.encode())
        return path

    def write_register(self):
        return self.write(review.REGISTER, "risk_id\tpath\trisk\n" + "".join(
            f"R-{index}\t{identity}\tRisk {index}\n"
            for index, identity in enumerate(self.registered)))

    def command(self, name, *args, expected=0, env=None, reports=None):
        command = [sys.executable, str(SCRIPT), name, "--repo-root", str(self.repo)]
        if reports is not None:
            command.extend(("--reports", str(reports)))
        result = subprocess.run(command + list(args), cwd=self.repo,
                                env=env or self.env, text=True, capture_output=True)
        self.assertEqual(expected, result.returncode, result.stdout + result.stderr)
        return result

    def begin(self):
        self.run = json.loads(self.command("begin").stdout)
        return self.run

    def comparison(self, identity="component/one.png", *, status="mismatch",
                   update_allowed=True, actual=None, test_class=CLASS):
        target = self.baselines / identity
        expected = target.read_bytes() if target.exists() else None
        if actual is None:
            actual = expected if status == "matched" else png(90)
        actual_width, actual_height = review.png_dimensions(actual)
        stem = identity.removesuffix(".png")
        def artifact(kind, data):
            if data is None:
                return None
            path = stem + "-" + kind + ".png"
            self.write(review.REPORTS + "/" + path, data)
            return {"path": path, "sha256": hashlib.sha256(data).hexdigest()}
        value = {
            "schema_version": 1, "run_id": self.run["run_id"], "id": identity,
            "test_class": test_class, "status": status, "update_allowed": update_allowed,
            "baseline_sha256": review.digest(expected) if expected is not None else None,
            "expected": artifact("expected", expected), "actual": artifact("actual", actual),
            "diff": artifact("diff", png(250)) if status == "mismatch" else None,
            "expected_width": 1 if status in {"matched", "mismatch"} else None,
            "expected_height": 1 if status in {"matched", "mismatch"} else None,
            "actual_width": actual_width, "actual_height": actual_height,
            "channel_tolerance": 0, "maximum_changed_ratio": 0,
            "changed_ratio": (0 if status == "matched" else 1) if status in {"matched", "mismatch"} else None,
        }
        self.write(review.REPORTS + "/" + stem + "-comparison.json", review.json_bytes(value))
        return value

    def junit_result(self, *, failed=False, skipped=False, classes=(CLASS,)):
        suite = ET.Element("testsuite", tests=str(len(classes)), failures="0", errors="0", skipped="0")
        for name in classes:
            case = ET.SubElement(suite, "testcase", classname=name, name="compared")
            if failed:
                # Deliberately keep the header at zero: the reader must inspect actual failures.
                ET.SubElement(case, "failure", message="Injected golden mismatch")
            if skipped:
                ET.SubElement(case, "skipped")
        return self.write("app/build/test-results/testInstrumentationUnitTest/TEST-fixture.xml",
                          ET.tostring(suite, encoding="utf-8"))

    def finish(self, *, outcome="failed", failed=True, expected=0):
        self.junit_result(failed=failed)
        self.command("report", "--junit", str(self.junit), "--run-id", self.run["run_id"],
                     "--test-outcome", outcome, expected=expected)
        return review.read_json(self.reports / "review/manifest.json")

    def ready(self, identities=("component/one.png", "component/two.png")):
        self.begin()
        for identity in identities:
            self.comparison(identity)
        return self.finish()

    def accept(self, *identities, **kwargs):
        return self.command("apply", *[part for identity in identities for part in ("--accept", identity)],
                            **kwargs)

    def unchanged(self, function):
        before = {path.relative_to(self.baselines).as_posix(): path.read_bytes()
                  for path in self.baselines.rglob("*.png")}
        function()
        after = {path.relative_to(self.baselines).as_posix(): path.read_bytes()
                 for path in self.baselines.rglob("*.png")}
        self.assertEqual(before, after)

    def test_selective_apply_and_fresh_golden_counterexample(self):
        manifest = self.ready()
        self.assertEqual("failed", manifest["result"])
        self.assertEqual(1, manifest["junit"]["failures"])
        gallery = (self.reports / "review/index.html").read_text()
        self.assertIn("Vorher", gallery)
        self.assertIn("Nachher", gallery)
        self.assertIn("Differenz", gallery)
        self.assertIn("R-0: Risk 0", gallery)
        self.accept("component/one.png")
        self.assertEqual(png(90), (self.baselines / "component/one.png").read_bytes())
        self.assertEqual(png(10), (self.baselines / "component/two.png").read_bytes())
        # A fresh comparison still fails for the unaccepted second image.
        self.begin()
        self.comparison("component/one.png", status="matched")
        self.comparison("component/two.png")
        self.assertEqual("failed", self.finish()["result"])
        self.accept("component/two.png")
        self.begin()
        self.comparison("component/one.png", status="matched")
        self.comparison("component/two.png", status="matched")
        self.assertEqual("passed", self.finish(outcome="passed", failed=False)["result"])

    def test_all_acceptances_are_validated_before_the_first_write(self):
        self.ready()
        (self.baselines / "component/two.png").write_bytes(png(30))
        self.unchanged(lambda: self.accept("component/one.png", "component/two.png", expected=1))

    def test_candidate_diff_and_expected_mutations_are_rejected(self):
        for kind in ("actual", "diff", "expected"):
            with self.subTest(kind=kind):
                self.ready()
                (self.reports / f"component/one-{kind}.png").write_bytes(png(77))
                self.unchanged(lambda: self.accept("component/one.png", expected=1))

    def test_readonly_policy_and_authoritative_directories_cannot_be_accepted(self):
        self.begin()
        self.comparison(update_allowed=False)
        self.finish()
        self.unchanged(lambda: self.accept("component/one.png", expected=1))
        for identity in self.registered[3:]:
            with self.subTest(identity=identity):
                self.begin()
                self.comparison(identity, update_allowed=True)
                self.finish()
                self.unchanged(lambda: self.accept(identity, expected=1))

    def test_new_reference_requires_explicit_missing_status_and_registered_risk(self):
        self.begin()
        self.comparison("component/new.png", status="missing")
        self.finish()
        self.accept("component/new.png")
        self.assertEqual(png(90), (self.baselines / "component/new.png").read_bytes())
        self.begin()
        self.comparison("component/unknown.png", status="missing")
        self.finish()
        self.unchanged(lambda: self.accept("component/unknown.png", expected=1))

    def test_no_selection_unknown_duplicate_and_matched_selection_are_rejected(self):
        self.ready()
        self.command("apply", expected=2)  # argparse requires an explicit selection
        for selected in (("unknown.png",), ("component/one.png", "component/one.png")):
            self.unchanged(lambda: self.accept(*selected, expected=1))
        self.begin()
        self.comparison(status="matched")
        self.finish(outcome="passed", failed=False)
        self.unchanged(lambda: self.accept("component/one.png", expected=1))

    def test_ci_never_updates_even_after_a_valid_review(self):
        self.ready()
        for variable in ("CI", "GITHUB_ACTIONS"):
            self.unchanged(lambda: self.accept("component/one.png", expected=1,
                                               env={**self.env, variable: "true"}))

    def test_staged_unstaged_and_new_source_changes_invalidate_acceptance(self):
        for kind in ("unstaged", "staged", "untracked"):
            with self.subTest(kind=kind):
                self.git("reset", "--hard", "-q", "HEAD")
                (self.repo / "src/New.java").unlink(missing_ok=True)
                self.ready()
                if kind == "untracked":
                    self.write("src/New.java", "class New {}\n")
                else:
                    self.write("src/App.java", "class Changed {}\n")
                    if kind == "staged":
                        self.git("add", "src/App.java")
                        self.write("src/App.java", "class App {}\n")
                self.unchanged(lambda: self.accept("component/one.png", expected=1))

    def test_identical_source_in_another_commit_and_portable_artifact_are_accepted(self):
        self.ready()
        original_revision = self.run["source"]["revision"]
        self.git("commit", "--allow-empty", "-qm", "Identical source in another commit")
        self.assertNotEqual(original_revision, self.git("rev-parse", "HEAD").decode().strip())
        imported = self.folder / "imported-golden-artifact"
        shutil.copytree(self.reports, imported)
        self.accept("component/one.png", reports=imported)
        self.assertEqual(png(90), (self.baselines / "component/one.png").read_bytes())

    def test_source_change_during_test_run_marks_report_invalid(self):
        self.begin()
        self.comparison(status="matched")
        self.write("src/App.java", "class ChangedDuringTest {}\n")
        manifest = self.finish(outcome="passed", failed=False, expected=1)
        self.assertEqual("invalid", manifest["result"])
        self.assertIn("Source inputs changed", manifest["problems"][0])

    def test_stale_sidecar_and_duplicate_identity_invalidate_the_report(self):
        self.begin()
        self.comparison()
        sidecar = self.reports / "component/one-comparison.json"
        value = review.read_json(sidecar)
        value["run_id"] = "0" * 32
        sidecar.write_bytes(review.json_bytes(value))
        self.assertEqual("invalid", self.finish(expected=1)["result"])
        self.begin()
        self.comparison()
        shutil.copy2(self.reports / "component/one-comparison.json", self.reports / "duplicate.json")
        self.assertEqual("invalid", self.finish(expected=1)["result"])

    def test_missing_stale_and_skipped_junit_never_claim_success(self):
        self.begin()
        self.comparison(status="matched")
        self.command("report", "--run-id", self.run["run_id"], "--test-outcome", "passed", expected=1)
        self.assertEqual("invalid", review.read_json(self.reports / "review/manifest.json")["result"])
        old = self.junit_result()
        os.utime(old, ns=(1, 1))
        self.command("report", "--run-id", self.run["run_id"], "--junit", str(self.junit),
                     "--test-outcome", "passed", expected=1)
        self.junit_result(skipped=True)
        self.command("report", "--run-id", self.run["run_id"], "--junit", str(self.junit),
                     "--test-outcome", "passed", expected=1)
        self.unchanged(lambda: self.accept("component/one.png", expected=1))

    def test_no_golden_target_and_nonexecuted_task_are_not_a_green_golden_suite(self):
        self.begin()
        manifest = self.finish(outcome="passed", failed=False)
        self.assertEqual("no-goldens", manifest["result"])
        self.command("report", "--test-outcome", "skipped")
        manifest = review.read_json(self.reports / "review/manifest.json")
        self.assertEqual("skipped", manifest["result"])
        self.assertFalse(manifest["current_run"])
        shutil.rmtree(self.reports)
        self.command("report", "--test-outcome", "incomplete")
        self.assertEqual("incomplete", review.read_json(self.reports / "review/manifest.json")["result"])

    def test_failed_test_with_matching_screenshot_remains_failed(self):
        self.begin()
        self.comparison(status="matched")
        manifest = self.finish(outcome="passed", failed=True, expected=1)
        self.assertEqual("failed", manifest["result"])
        self.assertEqual(1, manifest["junit"]["failures"])

    def test_comparison_mismatch_cannot_be_hidden_by_green_junit(self):
        self.begin()
        self.comparison()
        manifest = self.finish(outcome="passed", failed=False, expected=1)
        self.assertEqual("failed", manifest["result"])

    def test_corrupt_and_unavailable_baseline_bytes_are_visible_but_not_acceptable(self):
        (self.baselines / "component/one.png").write_bytes(b"not a PNG")
        self.begin()
        self.comparison(status="unreadable")
        self.assertEqual("failed", self.finish()["result"])
        self.unchanged(lambda: self.accept("component/one.png", expected=1))
        sidecar = self.reports / "component/one-comparison.json"
        value = review.read_json(sidecar)
        value["baseline_sha256"] = None
        value["expected"] = None
        sidecar.write_bytes(review.json_bytes(value))
        self.assertEqual("failed", self.finish()["result"])

    def test_path_escape_and_symlink_are_rejected_before_baseline_mutation(self):
        self.ready()
        for identity in ("../escape.png", "/tmp/escape.png", "component/../one.png", "C:/escape.png"):
            self.unchanged(lambda: self.accept(identity, expected=1))
        actual = self.reports / "component/one-actual.png"
        outside = self.folder / "outside.png"
        outside.write_bytes(actual.read_bytes())
        actual.unlink()
        actual.symlink_to(outside)
        self.unchanged(lambda: self.accept("component/one.png", expected=1))
        self.assertEqual(png(90), outside.read_bytes())

    def test_baseline_symlink_cannot_escape_the_owned_tree(self):
        self.ready()
        target = self.baselines / "component/one.png"
        outside = self.folder / "outside.png"
        outside.write_bytes(target.read_bytes())
        target.unlink()
        target.symlink_to(outside)
        self.accept("component/one.png", expected=1)
        self.assertEqual(png(10), outside.read_bytes())

    def test_report_and_sidecar_tampering_are_rejected(self):
        self.ready()
        sidecar = self.reports / "component/one-comparison.json"
        value = review.read_json(sidecar)
        value["test_class"] = "another.GoldenTest"
        sidecar.write_bytes(review.json_bytes(value))
        self.unchanged(lambda: self.accept("component/one.png", expected=1))
        self.ready()
        manifest_path = self.reports / "review/manifest.json"
        manifest = review.read_json(manifest_path)
        manifest["comparisons"].append(manifest["comparisons"][0])
        manifest_path.write_bytes(review.json_bytes(manifest))
        self.unchanged(lambda: self.accept("component/one.png", expected=1))

    def test_begin_only_clears_its_owned_outputs(self):
        self.write("app/build/reports/unrelated.txt", "keep me")
        self.write(review.REPORTS + "/old-diff.png", png(9))
        self.begin()
        self.assertFalse((self.reports / "old-diff.png").exists())
        self.assertEqual("keep me", (self.repo / "app/build/reports/unrelated.txt").read_text())
        self.command("begin", reports=self.repo, expected=1)
        self.assertTrue((self.repo / "src/App.java").is_file())

    def test_size_change_is_not_cropped_in_the_gallery(self):
        self.begin()
        self.comparison(actual=png(90, width=2, height=3))
        self.finish()
        self.assertIn("1 × 1 → 2 × 3", (self.reports / "review/index.html").read_text())
        self.accept("component/one.png")
        self.assertEqual((2, 3), review.png_dimensions((self.baselines / "component/one.png").read_bytes()))

    def test_promised_manifest_argument_selects_only_that_review(self):
        self.ready()
        self.command("apply", "--manifest", str(self.reports / "review/manifest.json"),
                     "--accept", "component/one.png")
        self.assertEqual(png(90), (self.baselines / "component/one.png").read_bytes())
        self.command("apply", "--manifest", str(self.reports / "wrong.json"),
                     "--accept", "component/two.png", expected=1)

    def test_source_file_and_parent_symlinks_are_not_valid_source_identity(self):
        outside = self.folder / "outside.java"
        outside.write_text("class External {}\n")
        source = self.repo / "src/App.java"
        source.unlink()
        source.symlink_to(outside)
        self.command("begin", expected=1)
        self.assertFalse((self.reports / "review/run.json").exists())
        source.unlink()
        source.write_text("class App {}\n")
        self.ready()
        external = self.folder / "external-source"
        shutil.move(self.repo / "src", external)
        (self.repo / "src").symlink_to(external, target_is_directory=True)
        self.accept("component/one.png", expected=1)

    def test_incomplete_passed_task_exits_nonzero_without_claiming_success(self):
        self.begin()
        self.command("report", "--run-id", self.run["run_id"],
                     "--test-outcome", "passed", expected=1)
        self.assertEqual("incomplete", review.read_json(self.reports / "review/manifest.json")["result"])

    def test_junit_suite_failure_cannot_be_hidden_by_missing_child_element(self):
        self.begin()
        self.comparison(status="matched")
        path = self.junit_result()
        path.write_text(path.read_text().replace('failures="0"', 'failures="1"'))
        self.command("report", "--run-id", self.run["run_id"], "--junit", str(self.junit),
                     "--test-outcome", "passed", expected=1)
        manifest = review.read_json(self.reports / "review/manifest.json")
        self.assertEqual("failed", manifest["result"])
        self.assertEqual(1, manifest["junit"]["failures"])


if __name__ == "__main__":
    unittest.main()
