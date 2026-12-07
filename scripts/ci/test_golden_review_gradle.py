"""Run production reporting/gate integrations against tiny, real JUnit test tasks.

CI enables these cases after Java/Gradle setup. Local contract-only checks do not
download a runtime; opt in with GOLDEN_REVIEW_GRADLE_TESTS=true when it is available.
"""
import json
import os
from pathlib import Path
import shlex
import shutil
import subprocess
import sys
import tempfile
import textwrap
import unittest

from test_verification_gate import evidence
from verification_gate import validate


ROOT = Path(__file__).resolve().parents[2]
ENABLED = os.environ.get("GOLDEN_REVIEW_GRADLE_TESTS") == "true"


class GoldenReviewWiringContractTest(unittest.TestCase):
    def test_application_and_required_ci_job_use_the_exercised_integration(self):
        build = (ROOT / "app/build.gradle.kts").read_text()
        self.assertIn('apply(from = rootProject.file("scripts/ci/golden-review.gradle.kts"))', build)
        workflow = (ROOT / ".github/workflows/verify.yml").read_text()
        contracts = workflow.split("\n  quality-contracts:\n", 1)[1].split("\n  quality-goldens:\n", 1)[0]
        execution, upload = contracts.split("      - name: Upload contract failure diagnostics\n", 1)
        self.assertIn('          GOLDEN_REVIEW_GRADLE_TESTS: "true"', execution)
        self.assertIn("./scripts/ci/check-host.sh", execution)
        self.assertIn("./scripts/ci/check-fast.sh", execution)
        self.assertIn("        if: failure()", upload)
        self.assertIn("            app/build/reports/goldens/", upload)
        goldens = workflow.split("\n  quality-goldens:\n", 1)[1].split("\n  quality-build:\n", 1)[0]
        self.assertIn("            app/build/reports/goldens/", goldens)


@unittest.skipUnless(ENABLED, "real Gradle integration is enabled in the quality-contracts CI job")
class GoldenReviewGradleTest(unittest.TestCase):
    def setUp(self):
        temporary = tempfile.TemporaryDirectory(prefix="golden-gradle-")
        self.addCleanup(temporary.cleanup)
        self.repo = Path(temporary.name)
        for suite in ("ci", "release"):
            (self.repo / "scripts" / suite).mkdir(parents=True)
            # The real quality runner requires nonempty, successful Python discovery.
            self.write(f"scripts/{suite}/test_fixture_contract.py", """
                import os
                from pathlib import Path
                import unittest

                class FixtureRepositoryContractTest(unittest.TestCase):
                    def test_gradle_entry_point_is_executable(self):
                        wrapper = Path(__file__).resolve().parents[2] / "gradlew"
                        self.assertTrue(wrapper.is_file())
                        self.assertTrue(os.access(wrapper, os.X_OK))
            """)
        (self.repo / "app/src/test/java").mkdir(parents=True)
        shutil.copy2(ROOT / "scripts/ci/golden-review.gradle.kts", self.repo / "scripts/ci")
        shutil.copy2(ROOT / "scripts/ci/check-goldens.sh", self.repo / "scripts/ci")
        self.write("settings.gradle.kts", """
            rootProject.name = "GoldenReviewIntegration"
            include(":app")
            buildCache { local { directory = file("gradle-cache") } }
        """)
        self.write("app/build.gradle.kts", """
            plugins { java }
            repositories { mavenCentral() }
            dependencies { testImplementation("junit:junit:4.13.2") }
            tasks.named<JavaCompile>("compileTestJava") {
                inputs.property("fixtureCompileFailure", providers.gradleProperty("fixtureCompileFailure").orElse("false"))
                doFirst {
                    if (providers.gradleProperty("fixtureCompileFailure").orNull == "true") {
                        throw GradleException("Deliberate fixture compilation failure")
                    }
                }
            }
            tasks.register<Test>("testInstrumentationUnitTest") {
                testClassesDirs = sourceSets.test.get().output.classesDirs
                classpath = sourceSets.test.get().runtimeClasspath
                useJUnit()
                filter { includeTestsMatching("FixtureGoldenTest") }
                systemProperty("fixture.fail", providers.gradleProperty("fixtureTestFailure").orElse("false").get())
                systemProperty("fixture.executions", layout.projectDirectory.file("golden-executions.txt").asFile.absolutePath)
            }
            // A real JUnit task supplies the native runner's XML contract without an emulator.
            tasks.register<Test>("connectedInstrumentationAndroidTest") {
                testClassesDirs = sourceSets.test.get().output.classesDirs
                classpath = sourceSets.test.get().runtimeClasspath
                useJUnit()
                filter { includeTestsMatching("fixture.NativeInteractionTest") }
                reports.junitXml.outputLocation.set(layout.buildDirectory.dir("outputs/androidTest-results/connected/fixture"))
                systemProperty("fixture.fail", providers.gradleProperty("fixtureNativeFailure").orElse("false").get())
                systemProperty("fixture.executions", layout.projectDirectory.file("native-executions.txt").asFile.absolutePath)
            }
            apply(from = rootProject.file("scripts/ci/golden-review.gradle.kts"))
        """)
        self.write("app/src/test/java/FixtureGoldenTest.java", """
            import java.nio.file.Files;
            import java.nio.file.Path;
            import java.nio.file.StandardOpenOption;
            import org.junit.Test;
            import static org.junit.Assert.*;

            public class FixtureGoldenTest {
                @Test public void actualJUnitOutcome() throws Exception {
                    Files.writeString(Path.of(System.getProperty("fixture.executions")), "executed\\n",
                        StandardOpenOption.CREATE, StandardOpenOption.APPEND);
                    String run = System.getProperty("golden.review.runId");
                    String root = System.getProperty("golden.review.root");
                    assertNotNull("The actual test receives the new run identity", run);
                    assertNotNull("The actual test receives the output directory", root);
                    assertTrue(Files.readString(Path.of(root, "review/run.json")).contains(run));
                    if (Boolean.getBoolean("fixture.fail")) fail("Deliberate golden fixture failure");
                }
            }
        """)
        (self.repo / "app/src/test/java/fixture").mkdir()
        self.write("app/src/test/java/fixture/NativeInteractionTest.java", """
            package fixture;
            import java.nio.file.Files;
            import java.nio.file.Path;
            import java.nio.file.StandardOpenOption;
            import org.junit.Test;
            import static org.junit.Assert.*;
            public class NativeInteractionTest {
                @Test public void selectedInteraction() throws Exception {
                    Files.writeString(Path.of(System.getProperty("fixture.executions")), "executed\\n",
                        StandardOpenOption.CREATE, StandardOpenOption.APPEND);
                    assertFalse("Deliberate interaction fixture failure", Boolean.getBoolean("fixture.fail"));
                }
            }
        """)
        # The CLI's own tests exercise manifest validation. This recorder isolates the
        # real Gradle lifecycle and asserts the exact contract sent to that CLI.
        self.write("scripts/ci/golden_review.py", """
            import argparse, json, os, pathlib, shutil, uuid
            parser = argparse.ArgumentParser()
            parser.add_argument("command")
            parser.add_argument("--repo-root", type=pathlib.Path, required=True)
            parser.add_argument("--reports", type=pathlib.Path, required=True)
            parser.add_argument("--junit", type=pathlib.Path)
            parser.add_argument("--test-outcome")
            parser.add_argument("--run-id")
            args = parser.parse_args()
            event = {"command": args.command, "outcome": args.test_outcome, "run_id": args.run_id}
            if args.command == "begin":
                shutil.rmtree(args.reports, ignore_errors=True)
                (args.reports / "review").mkdir(parents=True)
                event["run_id"] = str(uuid.uuid4())
                (args.reports / "review/run.json").write_text(json.dumps({"run_id": event["run_id"]}))
            else:
                event["junit_exists"] = bool(args.junit and list(args.junit.glob("TEST-*.xml")))
            with (args.repo_root / "review-invocations.jsonl").open("a") as log:
                log.write(json.dumps(event) + "\\n")
            if args.command == "report" and os.environ.get("GOLDEN_FIXTURE_REPORT_FAIL") == "true":
                raise SystemExit(29)
        """)
        wrapper = self.repo / "gradlew"
        wrapper.write_text("#!/bin/sh\nexec " + shlex.quote(str(ROOT / "gradlew"))
                           + " --project-dir " + shlex.quote(str(self.repo))
                           + ' --console=plain --max-workers=2 "$@"\n')
        wrapper.chmod(0o755)

    def write(self, name, content):
        (self.repo / name).write_text(textwrap.dedent(content).lstrip())

    def gradle(self, *arguments, extra_env=None):
        return subprocess.run([self.repo / "gradlew", *arguments], cwd=self.repo,
                              env={**os.environ, **(extra_env or {})},
                              capture_output=True, text=True, timeout=180)

    def events(self):
        return [json.loads(line) for line in (self.repo / "review-invocations.jsonl").read_text().splitlines()]

    def assert_result(self, result, success):
        if success:
            self.assertEqual(0, result.returncode, result.stdout + result.stderr)
        else:
            self.assertNotEqual(0, result.returncode, result.stdout + result.stderr)

    def test_failed_real_test_keeps_finalizer_and_quality_and_pr_gates_red(self):
        result = subprocess.run([self.repo / "scripts/ci/check-goldens.sh"], cwd=self.repo,
                                env={**os.environ, "ORG_GRADLE_PROJECT_fixtureTestFailure": "true"},
                                capture_output=True, text=True, timeout=180)
        self.assert_result(result, False)
        begun, reported = self.events()
        self.assertEqual("begin", begun["command"])
        self.assertEqual("failed", reported["outcome"])
        self.assertEqual(begun["run_id"], reported["run_id"])
        self.assertTrue(reported["junit_exists"])

        needs = evidence("full")
        needs["quality-goldens"]["result"] = "failure" if result.returncode else "success"
        with self.assertRaisesRegex(ValueError, "quality-goldens"):
            validate("quality", needs, event="pull_request", ref="refs/pull/7/merge")
        needs["quality"]["result"] = "failure"
        with self.assertRaisesRegex(ValueError, "quality"):
            validate("pr", needs, event="pull_request", ref="refs/pull/7/merge")

    def test_pass_skip_cache_tool_failure_and_upstream_failure_keep_distinct_origins(self):
        task = ":app:testInstrumentationUnitTest"
        passed = self.gradle(task, "--build-cache")
        self.assert_result(passed, True)
        self.assertEqual(["begin", "report"], [event["command"] for event in self.events()])
        self.assertEqual("passed", self.events()[-1]["outcome"])

        repeated = self.gradle(task, "--build-cache")
        self.assert_result(repeated, True)
        self.assertIn("testInstrumentationUnitTest UP-TO-DATE", repeated.stdout)
        self.assertEqual(1, sum(event["command"] == "begin" for event in self.events()))
        self.assertEqual("skipped", self.events()[-1]["outcome"])
        self.assertIsNone(self.events()[-1]["run_id"])

        cached = self.gradle(":app:clean", task, "--build-cache")
        self.assert_result(cached, True)
        self.assertIn("testInstrumentationUnitTest FROM-CACHE", cached.stdout)
        self.assertEqual(1, sum(event["command"] == "begin" for event in self.events()))
        self.assertEqual("skipped", self.events()[-1]["outcome"])
        self.assertIsNone(self.events()[-1]["run_id"])

        broken_report = self.gradle(task, "--rerun-tasks",
                                    extra_env={"GOLDEN_FIXTURE_REPORT_FAIL": "true"})
        self.assert_result(broken_report, False)
        self.assertEqual("passed", self.events()[-1]["outcome"])
        self.assertIn("reportInstrumentationGoldens FAILED", broken_report.stdout)

        previous_begins = sum(event["command"] == "begin" for event in self.events())
        compile_failure = self.gradle(task, "-PfixtureCompileFailure=true")
        self.assert_result(compile_failure, False)
        self.assertIn("Deliberate fixture compilation failure", compile_failure.stdout + compile_failure.stderr)
        self.assertEqual(previous_begins, sum(event["command"] == "begin" for event in self.events()))
        # Gradle may omit a finalizer when an upstream task prevents Test from running.
        # In either case it cannot emit a newly bound successful review run.
        if self.events()[-1]["run_id"] is None:
            self.assertIn(self.events()[-1]["outcome"], {"skipped", "incomplete"})

    def test_host_runner_reuses_compilation_but_executes_cached_tests_and_rejects_failure(self):
        self.write("gradle.properties", "org.gradle.caching=true\n")
        settings = self.repo / "settings.gradle.kts"
        settings.write_text(settings.read_text() + '\ninclude(":core-domain", ":today-core")\n')
        for script in ("check-host.sh", "check-docs.sh"):
            shutil.copy2(ROOT / "scripts/ci" / script, self.repo / "scripts/ci")
        modules = ("core-domain", "today-core")
        for module in modules:
            (self.repo / module / "src/test/java").mkdir(parents=True)
            self.write(f"{module}/build.gradle.kts", """
                plugins { java }
                repositories { mavenCentral() }
                dependencies { testImplementation("junit:junit:4.13.2") }
                tasks.named<Test>("test") {
                    useJUnit()
                    systemProperty("fixture.executions", layout.projectDirectory.file("executions.txt").asFile.absolutePath)
                    systemProperty("fixture.failureFile", layout.projectDirectory.file("force-assertion-failure").asFile.absolutePath)
                }
            """)
            self.write(f"{module}/src/test/java/HostContractTest.java", """
                import java.nio.file.Files;
                import java.nio.file.Path;
                import java.nio.file.StandardOpenOption;
                import org.junit.Test;
                import static org.junit.Assert.*;
                public class HostContractTest {
                    @Test public void actualHostContract() throws Exception {
                        Files.writeString(Path.of(System.getProperty("fixture.executions")), "executed\\n",
                            StandardOpenOption.CREATE, StandardOpenOption.APPEND);
                        assertFalse("Deliberate host fixture failure",
                            Files.exists(Path.of(System.getProperty("fixture.failureFile"))));
                    }
                }
            """)
        tasks = (":core-domain:test", ":today-core:test", ":app:testInstrumentationUnitTest")
        clean_tasks = tuple(f":{module}:clean" for module in (*modules, "app"))
        markers = {module: self.repo / module / "executions.txt" for module in modules}
        markers["app"] = self.repo / "app/golden-executions.txt"

        def execution_counts():
            return {module: len(path.read_text().splitlines()) for module, path in markers.items()}

        def run_host():
            return subprocess.run([self.repo / "scripts/ci/check-host.sh"], cwd=self.repo,
                                  capture_output=True, text=True, timeout=180)

        def run_gates(result):
            needs = evidence("host")
            needs["quality-contracts"]["result"] = "failure" if result.returncode else "success"
            environment = {**os.environ, "GITHUB_EVENT_NAME": "pull_request",
                           "GITHUB_REF": "refs/pull/7/merge"}

            def gate(stage):
                return subprocess.run([sys.executable, ROOT / "scripts/ci/verification_gate.py", stage],
                                      env={**environment, "VERIFICATION_NEEDS": json.dumps(needs)},
                                      capture_output=True, text=True, timeout=30)

            quality = gate("quality")
            needs["quality"]["result"] = "failure" if quality.returncode else "success"
            return quality, gate("pr")

        self.assert_result(self.gradle(*tasks), True)
        self.assertEqual(dict.fromkeys(markers, 1), execution_counts())
        first_run = self.events()[-1]["run_id"]
        cached = self.gradle(*clean_tasks, *tasks)
        self.assert_result(cached, True)
        for task in tasks:
            self.assertIn(f"> Task {task} FROM-CACHE", cached.stdout)
        self.assertEqual(dict.fromkeys(markers, 1), execution_counts())
        self.assertEqual("skipped", self.events()[-1]["outcome"])

        self.assert_result(self.gradle(*clean_tasks), True)
        passed = run_host()
        self.assert_result(passed, True)
        self.assertEqual(dict.fromkeys(markers, 2), execution_counts())
        for module in markers:
            self.assertIn(f"> Task :{module}:compileTestJava FROM-CACHE", passed.stdout)
        for task in tasks:
            self.assertNotIn(f"> Task {task} FROM-CACHE", passed.stdout)
            self.assertNotIn(f"> Task {task} UP-TO-DATE", passed.stdout)
        self.assertEqual("passed", self.events()[-1]["outcome"])
        self.assertNotEqual(first_run, self.events()[-1]["run_id"])

        # This fixture-only runtime condition deliberately leaves the successful
        # test's cache key unchanged. A cached result would hide the real assertion.
        failure = self.repo / "core-domain/force-assertion-failure"
        failure.touch()
        failed = run_host()
        self.assert_result(failed, False)
        self.assertIn("> Task :core-domain:test FAILED", failed.stdout)
        self.assertEqual(3, execution_counts()["core-domain"])
        failure_report = self.repo / "core-domain/build/test-results/test/TEST-HostContractTest.xml"
        self.assertIn("java.lang.AssertionError", failure_report.read_text())
        self.assertIn("Deliberate host fixture failure", failure_report.read_text())
        quality, pr = run_gates(failed)
        self.assert_result(quality, False)
        self.assertIn("quality-contracts", quality.stderr)
        self.assert_result(pr, False)
        self.assertIn("quality", pr.stderr)

        before_restoring = execution_counts()
        failure.unlink()
        restored = run_host()
        self.assert_result(restored, True)
        self.assertEqual({module: count + 1 for module, count in before_restoring.items()}, execution_counts())
        self.assertEqual("passed", self.events()[-1]["outcome"])
        for gate in run_gates(restored):
            self.assert_result(gate, True)

    def test_native_runner_checks_real_junit_and_test_failure_reaches_final_gates(self):
        self.write("gradle.properties", "org.gradle.caching=true\n")
        executions = self.repo / "app/native-executions.txt"
        task = ":app:connectedInstrumentationAndroidTest"
        self.assert_result(self.gradle(task), True)
        self.assertEqual(1, len(executions.read_text().splitlines()))
        cached = self.gradle(":app:clean", task)
        self.assert_result(cached, True)
        self.assertIn("connectedInstrumentationAndroidTest FROM-CACHE", cached.stdout)
        self.assertEqual(1, len(executions.read_text().splitlines()))
        adb = self.repo / "adb"
        adb.write_text("#!/bin/sh\nexit 0\n")
        adb.chmod(0o755)
        environment = {**os.environ,
                       "PATH": str(self.repo) + os.pathsep + os.environ["PATH"],
                       "INSTRUMENTATION_API_LEVEL": "35",
                       "INSTRUMENTATION_TEST_CLASS": "fixture.NativeInteractionTest#selectedInteraction",
                       "INSTRUMENTATION_GRADLE_EXECUTABLE": str(self.repo / "gradlew"),
                       "INSTRUMENTATION_RESULTS_DIR": str(self.repo / "app/build/outputs/androidTest-results/connected"),
                       "INSTRUMENTATION_REPORT_ROOT": str(self.repo / "native-evidence")}
        proof = self.repo / "native-evidence/api-35/attempt-1/test-results.json"

        def run(fail):
            return subprocess.run([ROOT / "scripts/ci/run-instrumentation.sh"], cwd=self.repo,
                                  env={**environment, "ORG_GRADLE_PROJECT_fixtureNativeFailure": str(fail).lower()},
                                  capture_output=True, text=True, timeout=180)

        passed = run(False)
        self.assert_result(passed, True)
        self.assertNotIn("connectedInstrumentationAndroidTest FROM-CACHE", passed.stdout)
        self.assertEqual(2, len(executions.read_text().splitlines()), "The runner must execute the test despite its cached output")
        self.assertEqual(["fixture.NativeInteractionTest#selectedInteraction"], json.loads(proof.read_text())["tests"])

        failed = run(True)
        self.assert_result(failed, False)
        self.assertIn("connectedInstrumentationAndroidTest FAILED", failed.stdout)
        self.assertFalse(proof.exists(), "Failed invocation must remove the previous success witness")
        needs = evidence("editor-ui")
        needs["animation-instrumentation"]["result"] = "failure" if failed.returncode else "success"
        with self.assertRaisesRegex(ValueError, "animation-instrumentation"):
            validate("android", needs, event="pull_request", ref="refs/pull/7/merge")
        needs["instrumentation-gate"]["result"] = "failure"
        with self.assertRaisesRegex(ValueError, "instrumentation-gate"):
            validate("pr", needs, event="pull_request", ref="refs/pull/7/merge")

        restored = run(False)
        self.assert_result(restored, True)
        self.assertEqual(4, len(executions.read_text().splitlines()))
        self.assertEqual(1, json.loads(proof.read_text())["executed"])
        validate("android", evidence("editor-ui"), event="pull_request", ref="refs/pull/7/merge")
        validate("pr", evidence("editor-ui"), event="pull_request", ref="refs/pull/7/merge")
