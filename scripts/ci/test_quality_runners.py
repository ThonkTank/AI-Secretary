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


ROOT = Path(__file__).resolve().parents[2]
CORE_TASKS = [":core-domain:test", ":today-core:test"]
APP_TEST = ":app:testInstrumentationUnitTest"
FULL_BUILDS = ["lintDebug", "assembleDebug", "assembleInstrumentation",
               "assembleInstrumentationAndroidTest", "assembleRelease"]


class QualityRunnerTest(unittest.TestCase):
    def setUp(self):
        temporary = tempfile.TemporaryDirectory()
        self.addCleanup(temporary.cleanup)
        self.repo = Path(temporary.name)
        ci = self.repo / "scripts/ci"
        ci.mkdir(parents=True)
        (self.repo / "scripts/release").mkdir()
        for name in ("all", "fast", "host", "goldens", "docs", "changes"):
            shutil.copy2(ROOT / f"scripts/ci/check-{name}.sh", ci)
        shutil.copy2(ROOT / "scripts/ci/change_scope.py", ci)
        # Exercise the actual classifier; its nested Python suites run in the real CI job.
        self.executable("python3", 'if [ "$1" = scripts/ci/change_scope.py ]; then\n'
                        f'  exec {shlex.quote(sys.executable)} "$@"\nfi\nexit 0')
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

    def run_profile(self, profile, gradle_result=0):
        return subprocess.run([self.repo / f"scripts/ci/check-{profile}.sh"], cwd=self.repo,
                              env={**os.environ, "PATH": f"{self.repo}:{os.environ['PATH']}",
                                   "GRADLE_RESULT": str(gradle_result)},
                              capture_output=True, text=True)

    def test_selected_tasks_filters_and_identity_check(self):
        expectations = {
            "fast": CORE_TASKS + [APP_TEST, "-PqualityContractsOnly=true"],
            "host": CORE_TASKS + [APP_TEST],
            "all": CORE_TASKS + [APP_TEST] + FULL_BUILDS,
            "goldens": [APP_TEST, "--tests", "*Golden*", "--tests", "*DesignSystemTest"],
        }
        for profile, expected in expectations.items():
            with self.subTest(profile=profile):
                log = self.repo / "gradle-arguments"
                identity = self.repo / "checked-identity"
                log.unlink(missing_ok=True)
                identity.unlink(missing_ok=True)
                result = self.run_profile(profile)
                self.assertEqual(0, result.returncode, result.stderr)
                args = log.read_text().splitlines()
                # Gradle also accepts unqualified task selectors from the root project.
                args = [APP_TEST if arg == "testInstrumentationUnitTest" else arg for arg in args]
                self.assertEqual(Counter(expected), Counter(args))
                if profile == "goldens":
                    self.assertCountEqual([args[i + 1] for i, arg in enumerate(args) if arg == "--tests"],
                                          ["*Golden*", "*DesignSystemTest"])
                self.assertEqual(profile == "all", identity.exists())

    def test_gradle_failure_reaches_every_caller(self):
        for profile in ("fast", "host", "all", "goldens"):
            with self.subTest(profile=profile):
                self.assertEqual(19, self.run_profile(profile, gradle_result=19).returncode)
                self.assertFalse((self.repo / "checked-identity").exists())

    def test_editor_change_dispatches_to_complete_host_suite_and_propagates_failure(self):
        from change_scope import EDITOR_UI_PRODUCTION
        primitive = self.repo / next(iter(EDITOR_UI_PRODUCTION))
        primitive.parent.mkdir(parents=True)
        primitive.write_text("baseline")
        for arguments in (("init", "-q"), ("add", "."),
                          ("-c", "user.name=Scope test", "-c", "user.email=scope@example.invalid",
                           "commit", "-qm", "baseline")):
            subprocess.run(["git", *arguments], cwd=self.repo, check=True, capture_output=True)
        primitive.write_text("presentation change")
        for exit_code in (0, 19):
            log = self.repo / "gradle-arguments"
            log.unlink(missing_ok=True)
            result = subprocess.run([self.repo / "scripts/ci/check-changes.sh", "HEAD"], cwd=self.repo,
                                    env={**os.environ, "PATH": f"{self.repo}:{os.environ['PATH']}",
                                         "GRADLE_RESULT": str(exit_code)}, capture_output=True, text=True)
            with self.subTest(gradle_exit=exit_code):
                self.assertEqual(exit_code, result.returncode, result.stderr)
                self.assertIn("verification_profile=editor-ui", result.stdout)
                self.assertEqual(CORE_TASKS + [APP_TEST], log.read_text().splitlines())
                self.assertFalse((self.repo / "checked-identity").exists())
