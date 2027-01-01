"""Exercise the repository's local quality entry points without launching Gradle."""
from collections import Counter
import os
from pathlib import Path
import shutil
import shlex
import subprocess
import sys
import tempfile
import unittest

from change_scope import classify


ROOT = Path(__file__).resolve().parents[2]
CORE_TASKS = [":core-domain:test", ":today-core:test"]
APP_TEST = ":app:testInstrumentationUnitTest"
FULL_BUILDS = ["--stacktrace", "lintDebug", "assembleDebug", "assembleInstrumentation",
               "assembleInstrumentationAndroidTest", "assembleRelease"]


class QualityRunnerTest(unittest.TestCase):
    def setUp(self):
        temporary = tempfile.TemporaryDirectory()
        self.addCleanup(temporary.cleanup)
        self.repo = Path(temporary.name)
        ci = self.repo / "scripts/ci"
        ci.mkdir(parents=True)
        (self.repo / "scripts/release").mkdir()
        shutil.copy2(ROOT / "scripts/ci/check-changes.sh", ci)
        shutil.copy2(ROOT / "scripts/ci/change_scope.py", ci)
        # Exercise the actual classifier; its nested Python suites run in the real CI job.
        self.executable("python3", 'if [ "$1" = scripts/ci/change_scope.py ]; then\n'
                        f'  exec {shlex.quote(sys.executable)} "$@"\nfi\n'
                        'printf "%s\\n" "$*" >> python-calls\n'
                        'if [ "$1" = scripts/ci/check-assistant-apk.py ] && '
                        '[ "$2" = "$REJECT_APK" ]; then exit 29; fi\nexit 0')
        self.executable("gradlew", 'printf "%s\\n" "$@" >> gradle-arguments\nexit "$GRADLE_RESULT"')
        self.executable("scripts/ci/verify-instrumentation-identity.sh", "touch checked-identity")
        for path in ("app/build/outputs/apk/debug/app-debug.apk",
                     "app/build/outputs/apk/release/app-release-unsigned.apk",
                     "app/src/main/res/font/test.ttf"):
            artifact = self.repo / path
            artifact.parent.mkdir(parents=True, exist_ok=True)
            artifact.touch()

    def executable(self, path, script):
        target = self.repo / path
        target.write_text("#!/bin/sh\n" + script + "\n")
        target.chmod(0o755)

    def run_profile(self, profile, gradle_result=0, build_only=False, reject_apk=""):
        command = [self.repo / "scripts/ci/check-changes.sh", "--profile", profile]
        if build_only:
            command.append("--build-only")
        return subprocess.run(command, cwd=self.repo,
                              env={**os.environ, "PATH": f"{self.repo}:{os.environ['PATH']}",
                                   "GRADLE_RESULT": str(gradle_result), "REJECT_APK": reject_apk},
                              capture_output=True, text=True)

    def test_only_card_parser_test_uses_host_without_release(self):
        test = "scripts/benchmark/test_compare_task_card.py"
        scope = classify([test])
        self.assertEqual("host", scope.profile)
        self.assertFalse(scope.release_required)
        for path in ("scripts/benchmark/compare_task_card.py", "scripts/benchmark/run_task_card.py",
                     "scripts/benchmark/test_other.py", "card-benchmark/build.gradle.kts",
                     "app/src/main/AndroidManifest.xml"):
            with self.subTest(path=path):
                scope = classify([test, path])
                self.assertEqual("full", scope.profile)
                self.assertTrue(scope.release_required)

    def test_profiles_execute_each_required_task_once(self):
        for profile, build_only, expected, verify_identity in (
            ("docs", False, [], False),
            ("host", False, CORE_TASKS + [APP_TEST], False),
            ("full", False, CORE_TASKS + [APP_TEST] + FULL_BUILDS, True),
            ("full", True, FULL_BUILDS, True),
        ):
            with self.subTest(profile=profile, build_only=build_only):
                log = self.repo / "gradle-arguments"
                identity = self.repo / "checked-identity"
                calls = self.repo / "python-calls"
                calls.unlink(missing_ok=True)
                log.unlink(missing_ok=True)
                identity.unlink(missing_ok=True)
                result = self.run_profile(profile, build_only=build_only)
                self.assertEqual(0, result.returncode, result.stderr)
                args = log.read_text().splitlines() if log.exists() else []
                self.assertEqual(Counter(expected), Counter(args))
                self.assertEqual(verify_identity, identity.exists())
                parser = "scripts/benchmark/test_compare_task_card.py -v"
                self.assertEqual(0 if build_only else 1, calls.read_text().splitlines().count(parser))

    def test_gradle_failure_reaches_every_caller(self):
        for profile, build_only in (("host", False), ("full", False), ("full", True)):
            with self.subTest(profile=profile, build_only=build_only):
                self.assertEqual(19, self.run_profile(profile, gradle_result=19,
                                                       build_only=build_only).returncode)
                self.assertFalse((self.repo / "checked-identity").exists())

    def test_full_build_checks_both_apk_budgets_and_propagates_rejection(self):
        apks = [("app/build/outputs/apk/debug/app-debug.apk", 10),
                ("app/build/outputs/apk/release/app-release-unsigned.apk", 8)]
        self.assertEqual(0, self.run_profile("full", build_only=True).returncode)
        self.assertEqual([f"scripts/ci/check-assistant-apk.py {path} {budget}" for path, budget in apks],
                         (self.repo / "python-calls").read_text().splitlines())
        for path, _ in apks:
            with self.subTest(apk=path):
                self.assertEqual(29, self.run_profile("full", build_only=True,
                                                     reject_apk=path).returncode)

    def test_font_budget_rejects_the_boundary_and_accepts_one_byte_less(self):
        fonts = self.repo / "app/src/main/res/font"
        with (fonts / "other.ttf").open("wb") as stream:
            stream.truncate(800000)
        for size, accepted in ((1677721, True), (1677722, False)):
            with self.subTest(total_bytes=size):
                with (fonts / "test.ttf").open("wb") as stream:
                    stream.truncate(size - 800000)
                result = self.run_profile("full", build_only=True)
                self.assertEqual(accepted, result.returncode == 0, result.stderr)

    def test_editor_product_diff_selects_full_and_propagates_failure(self):
        primitive = self.repo / "app/src/main/kotlin/example/Editor.kt"
        primitive.parent.mkdir(parents=True)
        primitive.write_text("baseline")
        for arguments in (("init", "-q"), ("add", "."),
                          ("-c", "user.name=Scope test", "-c", "user.email=scope@example.invalid",
                           "commit", "-qm", "baseline")):
            subprocess.run(["git", *arguments], cwd=self.repo, check=True, capture_output=True)
        primitive.write_text("presentation change")
        result = subprocess.run([self.repo / "scripts/ci/check-changes.sh", "HEAD"], cwd=self.repo,
                                env={**os.environ, "PATH": f"{self.repo}:{os.environ['PATH']}",
                                     "GRADLE_RESULT": "19"}, capture_output=True, text=True)
        self.assertEqual(19, result.returncode, result.stderr)
        self.assertIn("verification_profile=full", result.stdout)
        self.assertEqual(CORE_TASKS + [APP_TEST], (self.repo / "gradle-arguments").read_text().splitlines())
        self.assertFalse((self.repo / "checked-identity").exists())

    def test_build_only_cannot_be_used_with_a_partial_profile(self):
        for profile in ("docs", "host", "today", "editor-ui"):
            self.assertNotEqual(0, self.run_profile(profile, build_only=True).returncode)
