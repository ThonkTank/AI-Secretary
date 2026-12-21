import json
import os
import pathlib
import subprocess
import tempfile
import textwrap
import unittest
from unittest.mock import patch

from instrumentation_results import class_inventory, inventory
from test_verification_gate import evidence
from verification_gate import validate


ROOT = pathlib.Path(__file__).resolve().parents[2]
RUNNER = ROOT / "scripts" / "ci" / "run-instrumentation.sh"


class InstrumentationRunnerTest(unittest.TestCase):
    def setUp(self):
        temporary = tempfile.TemporaryDirectory(prefix="instrumentation-results-")
        self.addCleanup(temporary.cleanup)
        self.results = pathlib.Path(temporary.name) / "results"
        self.environment = patch.dict(os.environ, {
            "INSTRUMENTATION_RESULTS_DIR": str(self.results),
            "INSTRUMENTATION_REPORT_ROOT": str(pathlib.Path(temporary.name) / "reports"),
            "INSTRUMENTATION_TEST_CLASS": "",
            "INSTRUMENTATION_COMPLETE_CLASS": "false",
            "INSTRUMENTATION_FULL_SUITE": "false",
        })
        self.environment.start()
        self.addCleanup(self.environment.stop)

    def test_failure_exit_code_is_preserved_and_diagnostics_are_collected(self):
        with tempfile.TemporaryDirectory() as directory:
            temporary = pathlib.Path(directory)
            gradle = self._executable(temporary / "gradle", "#!/usr/bin/env bash\nexit 23\n")
            adb_log = temporary / "adb-calls.txt"
            self._executable(
                temporary / "adb",
                textwrap.dedent(
                    """\
                    #!/usr/bin/env bash
                    printf '%s\n' "$*" >> "$ADB_CALL_LOG"
                    if [ "$1" = pull ]; then
                      printf '<hierarchy />\n' > "$3"
                    else
                      printf 'captured %s\n' "$*"
                    fi
                    """
                ),
            )
            report_root = temporary / "reports"
            environment = os.environ.copy()
            environment.update(
                {
                    "ADB_CALL_LOG": str(adb_log),
                    "INSTRUMENTATION_API_LEVEL": "35",
                    "INSTRUMENTATION_ATTEMPT": "4",
                    "INSTRUMENTATION_GRADLE_EXECUTABLE": str(gradle),
                    "INSTRUMENTATION_REPORT_ROOT": str(report_root),
                    "PATH": str(temporary) + os.pathsep + environment["PATH"],
                }
            )

            result = subprocess.run([str(RUNNER)], cwd=ROOT, env=environment, check=False)

            self.assertEqual(23, result.returncode)
            report = report_root / "api-35" / "attempt-4"
            self.assertIn("gradle_exit_code=23", (report / "run-context.txt").read_text())
            self.assertTrue((report / "screenshot.png").is_file())
            self.assertTrue((report / "ui-hierarchy.xml").is_file())
            self.assertTrue((report / "logcat.txt").is_file())
            calls = adb_log.read_text()
            for command in (
                "exec-out screencap -p",
                "shell uiautomator dump",
                "logcat -d -v threadtime",
                "shell getevent -lp",
                "shell dumpsys input",
                "shell dumpsys display",
            ):
                with self.subTest(command=command):
                    self.assertIn(command, calls)

    def test_diagnostic_failure_blocks_lane_after_successful_gradle(self):
        with tempfile.TemporaryDirectory() as directory:
            temporary = pathlib.Path(directory)
            gradle = self._successful_gradle(temporary)
            diagnostic = self._executable(temporary / "diagnostic", "#!/usr/bin/env bash\nexit 31\n")
            self._executable(temporary / "adb", "#!/usr/bin/env bash\nexit 0\n")
            environment = os.environ.copy()
            environment.update({
                "INSTRUMENTATION_GRADLE_EXECUTABLE": str(gradle),
                "INSTRUMENTATION_DIAGNOSTIC_LIFECYCLE": "true",
                "INSTRUMENTATION_DIAGNOSTIC_EXECUTABLE": str(diagnostic),
                "INSTRUMENTATION_REPORT_ROOT": str(temporary / "reports"),
                "PATH": str(temporary) + os.pathsep + environment["PATH"],
            })
            result = subprocess.run([str(RUNNER)], cwd=ROOT, env=environment, check=False)
            self.assertEqual(31, result.returncode)
            report = temporary / "reports/api-unknown/attempt-1/run-context.txt"
            self.assertIn("gradle_exit_code=0", report.read_text())
            self.assertIn("exit_code=31", report.read_text())

    def test_default_wrapper_executes_the_native_task_with_fresh_results(self):
        with tempfile.TemporaryDirectory() as directory:
            temporary = pathlib.Path(directory)
            self._executable(temporary / "gradlew", '#!/bin/sh\n'
                             'printf "%s\\n" "$@" > gradle-arguments\nexit 23\n')
            self._executable(temporary / "adb", "#!/bin/sh\nexit 0\n")
            environment = {**os.environ, "PATH": str(temporary) + os.pathsep + os.environ["PATH"]}
            environment.pop("INSTRUMENTATION_GRADLE_EXECUTABLE", None)
            result = subprocess.run([str(RUNNER)], cwd=temporary, env=environment,
                                    capture_output=True, text=True)
            self.assertEqual(23, result.returncode, result.stderr)
            self.assertEqual(["connectedInstrumentationAndroidTest", "--rerun", "--stacktrace"],
                             (temporary / "gradle-arguments").read_text().splitlines())

    def test_success_does_not_create_failure_artifacts(self):
        with tempfile.TemporaryDirectory() as directory:
            temporary = pathlib.Path(directory)
            gradle = self._successful_gradle(temporary)
            report_root = temporary / "reports"
            environment = os.environ.copy()
            environment.update(
                {
                    "INSTRUMENTATION_GRADLE_EXECUTABLE": str(gradle),
                    "INSTRUMENTATION_REPORT_ROOT": str(report_root),
                }
            )

            result = subprocess.run([str(RUNNER)], cwd=ROOT, env=environment, check=False)

            self.assertEqual(0, result.returncode)
            report = report_root / "api-unknown/attempt-1"
            proof = json.loads((report / "test-results.json").read_text())
            self.assertEqual("passed", proof["status"])
            self.assertEqual(1, proof["executed"])
            self.assertFalse((report / "screenshot.png").exists())
            self.assertFalse((report / "run-context.txt").exists())

    def test_requested_animation_scale_is_set_and_verified_before_gradle(self):
        with tempfile.TemporaryDirectory() as directory:
            temporary = pathlib.Path(directory)
            gradle_marker = temporary / "gradle-ran.txt"
            gradle = self._successful_gradle(temporary,
                before="printf 'yes\\n' > \"$GRADLE_MARKER\"\n")
            adb_log = temporary / "adb-calls.txt"
            self._executable(
                temporary / "adb",
                textwrap.dedent(
                    """\
                    #!/usr/bin/env bash
                    printf '%s\n' "$*" >> "$ADB_CALL_LOG"
                    if [ "$1 $2 $3" = "shell settings get" ]; then
                      if [ "$5" = hide_error_dialogs ]; then
                        printf '1\n'
                      else
                        printf '%s\n' "$EXPECTED_SCALE"
                      fi
                    fi
                    """
                ),
            )
            environment = os.environ.copy()
            environment.update(
                {
                    "ADB_CALL_LOG": str(adb_log),
                    "EXPECTED_SCALE": "1.0",
                    "GRADLE_MARKER": str(gradle_marker),
                    "INSTRUMENTATION_ANIMATION_SCALE": "1.0",
                    "INSTRUMENTATION_PREPARE_INTERACTION_DEVICE": "true",
                    "INSTRUMENTATION_GRADLE_EXECUTABLE": str(gradle),
                    "PATH": str(temporary) + os.pathsep + environment["PATH"],
                }
            )

            result = subprocess.run([str(RUNNER)], cwd=ROOT, env=environment, check=False)

            self.assertEqual(0, result.returncode)
            self.assertTrue(gradle_marker.is_file())
            calls = adb_log.read_text()
            for command in (
                "shell settings put global hide_error_dialogs 1",
                "shell settings get global hide_error_dialogs",
                "shell input keyevent KEYCODE_WAKEUP",
                "shell wm dismiss-keyguard",
                "shell input keyevent 82",
            ):
                with self.subTest(command=command):
                    self.assertIn(command, calls)
            for setting in (
                "window_animation_scale",
                "transition_animation_scale",
                "animator_duration_scale",
            ):
                with self.subTest(setting=setting):
                    self.assertIn(f"shell settings put global {setting} 1.0", calls)
                    self.assertIn(f"shell settings get global {setting}", calls)

    def test_error_dialog_suppression_mismatch_fails_before_gradle(self):
        with tempfile.TemporaryDirectory() as directory:
            temporary = pathlib.Path(directory)
            gradle_marker = temporary / "gradle-ran.txt"
            gradle = self._executable(
                temporary / "gradle",
                "#!/usr/bin/env bash\nprintf 'yes\\n' > \"$GRADLE_MARKER\"\n",
            )
            self._executable(
                temporary / "adb",
                textwrap.dedent(
                    """\
                    #!/usr/bin/env bash
                    if [ "$1 $2 $3" = "shell settings get" ]; then
                      printf '0\n'
                    fi
                    """
                ),
            )
            report_root = temporary / "reports"
            environment = os.environ.copy()
            environment.update(
                {
                    "GRADLE_MARKER": str(gradle_marker),
                    "INSTRUMENTATION_API_LEVEL": "35",
                    "INSTRUMENTATION_PREPARE_INTERACTION_DEVICE": "true",
                    "INSTRUMENTATION_GRADLE_EXECUTABLE": str(gradle),
                    "INSTRUMENTATION_REPORT_ROOT": str(report_root),
                    "PATH": str(temporary) + os.pathsep + environment["PATH"],
                }
            )

            result = subprocess.run([str(RUNNER)], cwd=ROOT, env=environment, check=False)

            self.assertEqual(44, result.returncode)
            self.assertFalse(gradle_marker.exists())
            report = report_root / "api-35" / "attempt-1"
            self.assertIn(
                "hide_error_dialogs=0",
                (report / "interaction-settings.txt").read_text(),
            )

    def test_animation_scale_mismatch_fails_before_gradle_and_is_diagnosed(self):
        with tempfile.TemporaryDirectory() as directory:
            temporary = pathlib.Path(directory)
            gradle_marker = temporary / "gradle-ran.txt"
            gradle = self._executable(
                temporary / "gradle",
                "#!/usr/bin/env bash\nprintf 'yes\\n' > \"$GRADLE_MARKER\"\n",
            )
            self._executable(
                temporary / "adb",
                textwrap.dedent(
                    """\
                    #!/usr/bin/env bash
                    if [ "$1 $2 $3" = "shell settings get" ]; then
                      printf '0.0\n'
                    fi
                    """
                ),
            )
            report_root = temporary / "reports"
            environment = os.environ.copy()
            environment.update(
                {
                    "GRADLE_MARKER": str(gradle_marker),
                    "INSTRUMENTATION_ANIMATION_SCALE": "1.0",
                    "INSTRUMENTATION_API_LEVEL": "37",
                    "INSTRUMENTATION_GRADLE_EXECUTABLE": str(gradle),
                    "INSTRUMENTATION_REPORT_ROOT": str(report_root),
                    "PATH": str(temporary) + os.pathsep + environment["PATH"],
                }
            )

            result = subprocess.run([str(RUNNER)], cwd=ROOT, env=environment, check=False)

            self.assertEqual(42, result.returncode)
            self.assertFalse(gradle_marker.exists())
            report = report_root / "api-37" / "attempt-1"
            self.assertIn("animation_scale=1.0", (report / "run-context.txt").read_text())
            self.assertIn(
                "animator_duration_scale=0.0",
                (report / "animation-scales.txt").read_text(),
            )

    def test_selected_class_and_method_are_proved_with_sdk_skips_recorded(self):
        xml = '''<testsuite tests="3" failures="0" errors="0" skipped="1">
          <testcase classname="example.EditorTest" name="edit"/>
          <testcase classname="example.EditorTest" name="anotherSdk"><skipped/></testcase>
          <testcase classname="example.PaletteTest" name="live"/>
        </testsuite>'''
        result, report = self._run_fixture(xml, "example.EditorTest,example.PaletteTest#live")
        self.assertEqual(0, result.returncode, result.stdout + result.stderr)
        proof = json.loads((report / "test-results.json").read_text())
        self.assertEqual(2, proof["executed"])
        self.assertEqual(1, proof["skipped"])
        self.assertEqual(["example.EditorTest", "example.PaletteTest#live"], proof["required"])
        self.assertEqual(["example.EditorTest#edit", "example.PaletteTest#live"], proof["tests"])
        self.assertEqual("35", proof["api_level"])
        self.assertEqual(64, len(proof["sources"][0]["sha256"]))
        validate("android", evidence("full"), event="pull_request", ref="refs/pull/7/merge")

    def test_successful_gradle_with_incomplete_results_keeps_lane_and_gates_red(self):
        cases = {
            "missing": None,
            "malformed": "<testsuite>",
            "not_junit": "<results/>",
            "zero": '<testsuite tests="0"/>',
            "skipped_only": '<testsuite><testcase classname="example.EditorTest" name="edit"><skipped/></testcase></testsuite>',
            "failed": '<testsuite><testcase classname="example.EditorTest" name="edit"><failure>Injected failure</failure></testcase></testsuite>',
            "errored": '<testsuite><testcase classname="example.EditorTest" name="edit"><error>Injected error</error></testcase></testsuite>',
            "truncated": '<testsuite tests="2"><testcase classname="example.EditorTest" name="edit"/></testsuite>',
            "failed_counter": '<testsuite failures="1"><testcase classname="example.EditorTest" name="edit"/></testsuite>',
            "missing_identity": '<testsuite><testcase name="edit"/></testsuite>',
            "duplicate": '<testsuite><testcase classname="example.EditorTest" name="edit"/><testcase classname="example.EditorTest" name="edit"/></testsuite>',
            "wrong_class": '<testsuite><testcase classname="example.OtherTest" name="edit"/></testsuite>',
            "selected_class_skipped": '<testsuite><testcase classname="example.OtherTest" name="edit"/><testcase classname="example.EditorTest" name="edit"><skipped/></testcase></testsuite>',
        }
        for label, xml in cases.items():
            with self.subTest(case=label):
                result, report = self._run_fixture(xml, "example.EditorTest")
                self.assertEqual(45, result.returncode, result.stdout + result.stderr)
                self.assertFalse((report / "test-results.json").exists())
                self.assertIn("Native evidence rejected", (report / "test-results-error.txt").read_text())
                self.assertIn("gradle_exit_code=0", (report / "run-context.txt").read_text())
                needs = evidence("full")
                needs["quality-android"]["result"] = "failure"
                with self.assertRaises(ValueError):
                    validate("android", needs, event="pull_request", ref="refs/pull/7/merge")
                needs["instrumentation-gate"]["result"] = "failure"
                with self.assertRaises(ValueError):
                    validate("pr", needs, event="pull_request", ref="refs/pull/7/merge")

    def test_full_suite_uses_independent_discovery_and_exact_method_evidence(self):
        methods = inventory(ROOT / "app/src/androidTest")
        cases = [f'<testcase classname="{name.split("#")[0]}" name="{name.split("#")[1]}"/>'
                 for name in methods]
        self.assertGreater(len(cases), 1)
        def xml(items):
            return "<testsuite>" + "".join(items) + "</testsuite>"
        with patch.dict(os.environ, {"INSTRUMENTATION_FULL_SUITE": "true"}):
            result, report = self._run_fixture(xml(cases), "")
            self.assertEqual(0, result.returncode, result.stdout + result.stderr)
            proof = json.loads((report / "test-results.json").read_text())
            self.assertEqual(list(methods), proof["required"])
            self.assertEqual(list(methods), proof["tests"])
            arguments = (report.parent.parent / "gradle-arguments.txt").read_text().splitlines()
            self.assertFalse(any("RunnerArguments.class=" in arg for arg in arguments))
            self.assertFalse(any("RunnerArguments.notClass=" in arg for arg in arguments))
            for items in (cases[1:], cases + ['<testcase classname="example.Extra" name="extra"/>']):
                result, _ = self._run_fixture(xml(items), "")
                self.assertEqual(45, result.returncode, result.stdout + result.stderr)
            result, report = self._run_fixture(xml(cases), "example.EditorTest")
            self.assertEqual(45, result.returncode)
            self.assertFalse((report.parent.parent / "gradle-arguments.txt").exists())

    def test_complete_class_rejects_partial_or_extra_results_without_method_filter(self):
        target = "de.thonktank.autosecretary.ui.today.TodayInteractionInstrumentationTest"
        methods = class_inventory(ROOT / "app/src/androidTest", target)
        cases = [f'<testcase classname="{target}" name="{name.split("#")[1]}"/>'
                 for name in methods]
        self.assertGreater(len(cases), 1)
        def xml(items):
            return "<testsuite>" + "".join(items) + "</testsuite>"
        invalid = (cases[1:], cases + [cases[0]], cases + [
            f'<testcase classname="{target}" name="unexpected"/>'],
            [cases[0].replace("/>", "><skipped/></testcase>")] + cases[1:],
            [cases[0].replace("/>", "><failure/></testcase>")] + cases[1:])
        with patch.dict(os.environ, {"INSTRUMENTATION_COMPLETE_CLASS": "true"}):
            result, report = self._run_fixture(xml(cases), target)
            self.assertEqual(0, result.returncode, result.stdout + result.stderr)
            proof = json.loads((report / "test-results.json").read_text())
            self.assertEqual(list(methods), proof["required"])
            self.assertEqual(list(methods), proof["tests"])
            arguments = (report.parent.parent / "gradle-arguments.txt").read_text().splitlines()
            self.assertIn("-Pandroid.testInstrumentationRunnerArguments.class=" + target, arguments)
            self.assertFalse(any("#" in argument for argument in arguments))
            for items in invalid:
                result, _ = self._run_fixture(xml(items), target)
                self.assertEqual(45, result.returncode, result.stdout + result.stderr)
            for selection in ("", target + "#unknown", target + ",example.Other", "example.Missing"):
                result, report = self._run_fixture(xml(cases), selection)
                self.assertEqual(45, result.returncode, result.stdout + result.stderr)
                self.assertFalse((report.parent.parent / "gradle-arguments.txt").exists())
            with patch.dict(os.environ, {"INSTRUMENTATION_FULL_SUITE": "true"}):
                result, _ = self._run_fixture(xml(cases), "")
                self.assertEqual(45, result.returncode)
        result, _ = self._run_fixture(xml(cases[:1]), target)
        self.assertEqual(0, result.returncode, result.stdout + result.stderr)

    def test_required_method_and_selector_format_cannot_be_substituted(self):
        xml = '<testsuite><testcase classname="example.PaletteTest" name="other"/></testsuite>'
        for selection in ("example.PaletteTest#live", "example.PaletteTest,",
                          "example.PaletteTest,example.PaletteTest"):
            with self.subTest(selection=selection):
                result, _ = self._run_fixture(xml, selection)
                self.assertEqual(45, result.returncode, result.stdout + result.stderr)
        skipped = '<testsuite><testcase classname="example.PaletteTest" name="other"/><testcase classname="example.PaletteTest" name="live"><skipped/></testcase></testsuite>'
        result, _ = self._run_fixture(skipped, "example.PaletteTest#live")
        self.assertEqual(45, result.returncode)

    def test_android_aggregate_ignored_count_does_not_turn_assumptions_into_executions(self):
        # ddmlib 32.2 XmlTestRunListener: the outer skipped count excludes assumptions;
        # its per-suite count and testcase nodes include both ignored and assumptions.
        xml = '''<testsuites tests="3" failures="0" errors="0" skipped="1">
          <testsuite tests="3" failures="0" errors="0" skipped="2">
            <testcase classname="example.EditorTest" name="edit"/>
            <testcase classname="example.EditorTest" name="ignored"><skipped/></testcase>
            <testcase classname="example.EditorTest" name="assumed"><skipped/></testcase>
          </testsuite>
        </testsuites>'''
        result, report = self._run_fixture(xml, "example.EditorTest")
        self.assertEqual(0, result.returncode, result.stdout + result.stderr)
        proof = json.loads((report / "test-results.json").read_text())
        self.assertEqual(1, proof["executed"])
        self.assertEqual(2, proof["skipped"])
        for invalid, selected in ((xml, "example.EditorTest#assumed"),
                                  (xml.replace('skipped="2"', 'skipped="1"'), "example.EditorTest"),
                                  (xml.replace('skipped="1"', 'skipped="4"'), "example.EditorTest")):
            result, _ = self._run_fixture(invalid, selected)
            self.assertEqual(45, result.returncode, result.stdout + result.stderr)

    def test_skipped_invocation_cannot_reuse_previous_results_or_success_report(self):
        success, report = self._run_fixture(self._passing_xml(), "example.EditorTest")
        self.assertEqual(0, success.returncode)
        self.assertTrue(list(self.results.rglob("*.xml")))
        failure, repeated_report = self._run_fixture(None, "example.EditorTest", report_root=report.parents[1])
        self.assertEqual(report, repeated_report)
        self.assertEqual(45, failure.returncode)
        self.assertFalse(list(self.results.rglob("*.xml")))
        self.assertFalse((report / "test-results.json").exists())

    def _run_fixture(self, xml, selection, report_root=None):
        temporary = tempfile.TemporaryDirectory(prefix="instrumentation-runner-")
        self.addCleanup(temporary.cleanup)
        root = pathlib.Path(temporary.name)
        report_root = report_root or root / "reports"
        script = "#!/usr/bin/env bash\n"
        script += 'mkdir -p "$INSTRUMENTATION_REPORT_ROOT"\n'
        script += 'printf "%s\\n" "$@" > "$INSTRUMENTATION_REPORT_ROOT/gradle-arguments.txt"\n'
        if xml is not None:
            script += 'mkdir -p "$INSTRUMENTATION_RESULTS_DIR/device"\n'
            script += 'cat > "$INSTRUMENTATION_RESULTS_DIR/device/TEST-result.xml" <<\'JUNIT\'\n' + xml + "\nJUNIT\n"
        script += "exit 0\n"
        gradle = self._executable(root / "gradle", script)
        self._executable(root / "adb", "#!/usr/bin/env bash\nexit 0\n")
        environment = {**os.environ, "INSTRUMENTATION_API_LEVEL": "35",
                       "INSTRUMENTATION_TEST_CLASS": selection,
                       "INSTRUMENTATION_GRADLE_EXECUTABLE": str(gradle),
                       "INSTRUMENTATION_REPORT_ROOT": str(report_root),
                       "PATH": str(root) + os.pathsep + os.environ["PATH"]}
        result = subprocess.run([str(RUNNER)], cwd=ROOT, env=environment,
                                check=False, capture_output=True, text=True)
        return result, report_root / "api-35/attempt-1"

    @staticmethod
    def _passing_xml():
        return '<testsuite tests="1" failures="0" errors="0" skipped="0"><testcase classname="example.EditorTest" name="edit"/></testsuite>'

    def _successful_gradle(self, temporary, before=""):
        return self._executable(temporary / "gradle", "#!/usr/bin/env bash\n" + before
            + 'mkdir -p "$INSTRUMENTATION_RESULTS_DIR"\n'
            + 'cat > "$INSTRUMENTATION_RESULTS_DIR/TEST-result.xml" <<\'JUNIT\'\n'
            + self._passing_xml() + "\nJUNIT\n")

    @staticmethod
    def _executable(path: pathlib.Path, contents: str) -> pathlib.Path:
        path.write_text(contents, encoding="utf-8")
        path.chmod(0o755)
        return path


if __name__ == "__main__":
    unittest.main()
