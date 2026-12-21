import hashlib
import pathlib
import re
import shlex
import unittest
import sys
import xml.etree.ElementTree as ET


ROOT = pathlib.Path(__file__).resolve().parents[2]
sys.path.insert(0, str(ROOT / "scripts/ci"))
from change_scope import ChangeScope, TARGET_API, required_jobs

APP_BUILD = (ROOT / "app" / "build.gradle.kts").read_text(encoding="utf-8")
JAVA_VERSION = (ROOT / ".java-version").read_text(encoding="utf-8").strip()
DAEMON_JVM = (ROOT / "gradle" / "gradle-daemon-jvm.properties").read_text(
    encoding="utf-8"
)
GRADLE_WRAPPER_JAR = ROOT / "gradle" / "wrapper" / "gradle-wrapper.jar"
GRADLE_UNIX_LAUNCHER = (ROOT / "gradlew").read_text(encoding="utf-8")
GRADLE_WINDOWS_LAUNCHER = (ROOT / "gradlew.bat").read_text(encoding="utf-8")
MAIN_MANIFEST = (ROOT / "app" / "src" / "main" / "AndroidManifest.xml").read_text(
    encoding="utf-8"
)
DEBUG_PROGUARD = (ROOT / "app" / "proguard-debug.pro").read_text(encoding="utf-8")
RELEASE_PROGUARD = (ROOT / "app" / "proguard-release.pro").read_text(encoding="utf-8")
WORKFLOW = (ROOT / ".github" / "workflows" / "verify.yml").read_text(encoding="utf-8")
SOAK_WORKFLOW = (ROOT / ".github" / "workflows" / "instrumentation-soak.yml").read_text(
    encoding="utf-8"
)
QUALITY_RUNNER = (ROOT / "scripts/ci/check-changes.sh").read_text(encoding="utf-8")
INSTRUMENTATION_RUNNER = (ROOT / "scripts" / "ci" / "run-instrumentation.sh").read_text(
    encoding="utf-8"
)
INSTRUMENTATION_IDENTITY = (
    ROOT / "scripts" / "ci" / "verify-instrumentation-identity.sh"
).read_text(encoding="utf-8")
PREVIEW_SDK_RUNNER = (
    ROOT / "scripts" / "ci" / "prepare-preview-sdk-tools.sh"
).read_text(encoding="utf-8")
UPGRADE_RUNNER = (ROOT / "scripts" / "ci" / "run-upgrade-test.sh").read_text(
    encoding="utf-8"
)
UPGRADE_FIXTURE_TOOL = (
    ROOT / "scripts" / "release" / "upgrade_fixture_tool.py"
).read_text(encoding="utf-8")
UPGRADE_INSTRUMENTATION = (
    ROOT
    / "app"
    / "src"
    / "androidTest"
    / "java"
    / "de"
    / "thonktank"
    / "autosecretary"
    / "UpgradeProbeInstrumentation.java"
).read_text(encoding="utf-8")
UPGRADE_PROBE = (
    ROOT
    / "app"
    / "src"
    / "androidTest"
    / "java"
    / "de"
    / "thonktank"
    / "autosecretary"
    / "UpgradePersistenceProbe.java"
).read_text(encoding="utf-8")
RELEASE_TOOL = (ROOT / "scripts" / "release" / "release_tool.py").read_text(
    encoding="utf-8"
)
SOAK_RUNNER = (ROOT / "scripts" / "ci" / "run-instrumentation-soak.sh").read_text(
    encoding="utf-8"
)
TODAY_GESTURE_TEST = (
    ROOT
    / "app"
    / "src"
    / "androidTest"
    / "java"
    / "de"
    / "thonktank"
    / "autosecretary"
    / "ui"
    / "today"
    / "TodayInteractionInstrumentationTest.java"
).read_text(encoding="utf-8")
EDITOR_INTERACTION_TEST = (
    ROOT
    / "app"
    / "src"
    / "androidTest"
    / "kotlin"
    / "de"
    / "thonktank"
    / "autosecretary"
    / "TaskEditorComposeInstrumentationTest.kt"
).read_text(encoding="utf-8")
TOUCH_DRIVER = (
    ROOT
    / "app"
    / "src"
    / "androidTest"
    / "java"
    / "de"
    / "thonktank"
    / "autosecretary"
    / "ui"
    / "today"
    / "TouchGestureDriver.java"
).read_text(encoding="utf-8")
DEBUG_PRESENTATION_TRACE = (
    ROOT
    / "app"
    / "src"
    / "debug"
    / "java"
    / "de"
    / "thonktank"
    / "autosecretary"
    / "PresentationTrace.java"
).read_text(encoding="utf-8")
RELEASE_PRESENTATION_TRACE = (
    ROOT
    / "app"
    / "src"
    / "release"
    / "java"
    / "de"
    / "thonktank"
    / "autosecretary"
    / "PresentationTrace.java"
).read_text(encoding="utf-8")


def job(name):
    start = WORKFLOW.index("\n  " + name + ":\n")
    tail = WORKFLOW[start + len(name) + 5:]
    return re.split(r"(?m)^  [\w-]+:\s*$", tail, maxsplit=1)[0]


class WorkflowContractTest(unittest.TestCase):
    def test_product_activities_are_locked_to_portrait(self):
        android_namespace = "{http://schemas.android.com/apk/res/android}"
        manifest = ET.fromstring(MAIN_MANIFEST)
        activities = {
            activity.attrib[f"{android_namespace}name"]: activity.attrib.get(
                f"{android_namespace}screenOrientation"
            )
            for activity in manifest.findall("./application/activity")
        }

        self.assertEqual(
            {
                ".FlowRunsActivity": "portrait",
                ".FlowSetupActivity": "portrait",
                ".MainActivity": "portrait",
            },
            activities,
        )

    def test_wrapper_integrity_and_portable_daemon_toolchain(self):
        self.assertEqual(
            "55243ef57851f12b070ad14f7f5bb8302daceeebc5bce5ece5fa6edb23e1145c",
            hashlib.sha256(GRADLE_WRAPPER_JAR.read_bytes()).hexdigest(),
        )
        self.assertIn('-jar "$APP_HOME/gradle/wrapper/gradle-wrapper.jar"', GRADLE_UNIX_LAUNCHER)
        self.assertIn(
            '-jar "%APP_HOME%\\gradle\\wrapper\\gradle-wrapper.jar"',
            GRADLE_WINDOWS_LAUNCHER,
        )
        self.assertIn(f"toolchainVersion={JAVA_VERSION}", DAEMON_JVM)
        self.assertNotIn("/tmp/", DAEMON_JVM)
        self.assertNotIn("/home/", DAEMON_JVM)

    def test_phase_5b_product_compose_keeps_both_apk_budgets_without_test_leakage(self):
        self.assertIn("isMinifyEnabled = true", APP_BUILD)
        release_build = APP_BUILD.split('getByName("release")', 1)[1].split(
            "testBuildType", 1
        )[0]
        self.assertIn("isShrinkResources = true", release_build)
        self.assertIn('"proguard-release.pro"', release_build)
        self.assertIn('create("instrumentation")', APP_BUILD)
        self.assertIn('testBuildType = "instrumentation"', APP_BUILD)
        self.assertIn('getByName("instrumentation").setRoot("src/debug")', APP_BUILD)
        instrumentation_build = APP_BUILD.split('create("instrumentation")', 1)[1].split(
            'getByName("release")', 1
        )[0]
        self.assertIn("isMinifyEnabled = false", instrumentation_build)
        self.assertNotIn("ui-test-manifest", APP_BUILD)
        self.assertIn("-keep class de.thonktank.autosecretary.** { *; }", DEBUG_PROGUARD)
        self.assertIn("-keepattributes SourceFile,LineNumberTable", DEBUG_PROGUARD)
        self.assertNotIn("-keep class kotlin.** { *; }", RELEASE_PROGUARD)
        self.assertIn("assembleInstrumentationAndroidTest", QUALITY_RUNNER)
        self.assertNotIn("assembleDebugAndroidTest", WORKFLOW)
        self.assertIn(
            "app/build/outputs/apk/androidTest/instrumentation/"
            "app-instrumentation-androidTest.apk",
            WORKFLOW,
        )
        self.assertIn("-PupgradeProbeRunner=true", WORKFLOW)
        self.assertIn('providers.gradleProperty("upgradeProbeRunner")', APP_BUILD)
        self.assertIn(
            '"de.thonktank.autosecretary.UpgradeProbeInstrumentation"', APP_BUILD
        )
        self.assertIn("extends Instrumentation", UPGRADE_INSTRUMENTATION)
        self.assertNotIn("androidx.", UPGRADE_INSTRUMENTATION + UPGRADE_PROBE)
        self.assertNotIn("org.junit", UPGRADE_INSTRUMENTATION + UPGRADE_PROBE)
        for product_api in (
            "AutoSecretaryApplication",
            "AppDatabase",
            "DatabaseContract",
            "data.local",
            "UiThemeMode",
            "CalendarPolicy",
        ):
            self.assertNotIn(product_api, UPGRADE_PROBE)
        self.assertIn("SQLiteDatabase.OPEN_READONLY", UPGRADE_PROBE)
        self.assertNotIn("TARGET_DATABASE_VERSION", UPGRADE_PROBE)
        self.assertNotIn("SOURCE_DATABASE_VERSION", UPGRADE_PROBE)
        self.assertIn('getInt("targetDatabaseVersion")', UPGRADE_PROBE)
        self.assertIn('getInt("databaseVersion")', UPGRADE_PROBE)
        self.assertIn("PREVIOUS_DATABASE_VERSION", UPGRADE_PROBE)
        self.assertIn("awaitDatabaseVersion(targetContext", UPGRADE_PROBE)
        self.assertIn("System.currentTimeMillis()", UPGRADE_PROBE)
        self.assertIn(".putLong(EXPECTED_LAST_CHECK, expectedLastCheck)", UPGRADE_PROBE)
        seed_method = UPGRADE_PROBE.split("static void seed(", 1)[1].split(
            "static void verify(", 1
        )[0]
        self.assertLess(
            seed_method.index("startMainActivity(targetContext, instrumentation)"),
            seed_method.index("awaitDatabaseVersion(targetContext"),
        )
        verify_method = UPGRADE_PROBE.split("static void verify(", 1)[1].split(
            "private static Activity startMainActivity", 1
        )[0]
        activity_start = verify_method.index("startMainActivity(context, instrumentation)")
        after_start = verify_method.index("verifyPreferencesAfterActivityStart(context")
        self.assertLess(activity_start, after_start)
        self.assertIn(
            'equal(expectedLastCheck, updates.getLong("last_update_check", -1L))',
            UPGRADE_PROBE,
        )
        self.assertIn("OK (1 probe)", UPGRADE_INSTRUMENTATION)

    def test_phase_7_verification_is_split_bounded_and_test_app_isolated(self):
        host, android, upgrade = job("quality-host"), job("quality-android"), job("current-upgrade")
        self.assertIn("check-changes.sh --profile host", host)
        self.assertIn("check-changes.sh --profile full --build-only", android)
        self.assertIn(":core-domain:test :today-core:test :app:testInstrumentationUnitTest", QUALITY_RUNNER)
        self.assertIn("lintDebug assembleDebug assembleInstrumentation", QUALITY_RUNNER)
        self.assertNotIn("qualityContractsOnly", APP_BUILD)
        self.assertIn("timeout-minutes: 30", host)
        self.assertIn("timeout-minutes: 70", android)
        self.assertIn("timeout-minutes: 40", android)
        self.assertIn("timeout-minutes: 20", upgrade)
        for lane in (host, android):
            self.assertIn("if: failure()", lane)
            self.assertIn("needs: [release_scope]", lane)
            self.assertNotIn("retry", lane.lower())
        self.assertNotIn("assistant-runtime-${{ github.run_id }}", WORKFLOW)
        self.assertNotIn("ORG_GRADLE_PROJECT_assistantRuntimeDirectory", android)
        self.assertLess(android.index("check-changes.sh --profile full --build-only"),
                        android.index("native_instrumentation_clock.py"))
        self.assertLess(android.index("sha256sum app/build/outputs/apk/"),
                        android.index("native_instrumentation_clock.py"))
        self.assertGreater(android.index("sha256sum -c build/reports/instrumentation/apk-pair.sha256"),
                           android.index("native_instrumentation_clock.py"))
        self.assertIn('if (!useUpgradeProbeRunner)', APP_BUILD)
        self.assertIn('applicationIdSuffix = ".test"', APP_BUILD)
        self.assertIn(
            'manifestPlaceholders["appLabel"] = "Auto Secretary Test"', APP_BUILD
        )
        self.assertIn(
            'manifestPlaceholders["appLabel"] = "Auto Secretary"', APP_BUILD
        )
        self.assertIn('android:label="${appLabel}"', MAIN_MANIFEST)
        self.assertIn("./scripts/ci/verify-instrumentation-identity.sh", QUALITY_RUNNER)
        self.assertIn("de.thonktank.autosecretary.test.test", INSTRUMENTATION_IDENTITY)
        self.assertIn("Auto Secretary Test", INSTRUMENTATION_IDENTITY)
        self.assertIn("instrumentation_manifest.py --mode regular", INSTRUMENTATION_IDENTITY)
        self.assertIn("de.thonktank.autosecretary.test", INSTRUMENTATION_IDENTITY)
        self.assertIn("instrumentation_manifest.py --mode upgrade", WORKFLOW)

    def test_phase_2c_sizes_api_37_and_release_install_paths_are_mandatory(self):
        android, upgrade = job("quality-android"), job("current-upgrade")
        self.assertIn(
            'python3 scripts/ci/check-assistant-apk.py app/build/outputs/apk/release/app-release-unsigned.apk 8',
            QUALITY_RUNNER)
        self.assertIn(
            'test "$(du -cb app/src/main/res/font/*.ttf | tail -1 | cut -f1)" -lt 1677722',
            QUALITY_RUNNER)
        self.assertIn("MAX_APK_BYTES = 768 * 1024 * 1024", RELEASE_TOOL)
        for lane in (android, upgrade):
            self.assertIn("./scripts/ci/prepare-preview-sdk-tools.sh", lane)
            self.assertIn("channel: canary", lane)
            self.assertIn("pre-emulator-launch-script: adb start-server", lane)
            self.assertIn("arch: x86_64", lane)
        # One fixed device API, with every pinned source still mandatory.
        self.assertEqual(["          api-level: '37.0'"],
                         [line for line in upgrade.splitlines() if "api-level:" in line])
        self.assertNotIn("matrix.api-level", upgrade)
        self.assertNotIn("matrix.channel", upgrade)
        self.assertNotIn("UPGRADE_API_LEVEL", upgrade)
        self.assertNotIn("channel: stable", upgrade)
        self.assertIn("      - name: Prepare API 37 SDK tools\n        run:", upgrade)
        self.assertIn("fail-fast: false", upgrade)
        self.assertNotIn("continue-on-error:", upgrade)
        self.assertIn("fromJSON(needs.package.outputs.upgrade_sources)", upgrade)
        self.assertNotIn('cmdline-tools;latest', WORKFLOW)
        self.assertIn('sdkmanager" --install "cmdline-tools;latest"', PREVIEW_SDK_RUNNER)
        self.assertIn('test -x "$new_tools/bin/avdmanager"', PREVIEW_SDK_RUNNER)
        self.assertIn('"$current_tools/bin/avdmanager" list device', PREVIEW_SDK_RUNNER)
        self.assertIn('test "$tools_major" -ge 22', PREVIEW_SDK_RUNNER)

        fresh_install = UPGRADE_RUNNER.index('install_apk "$candidate_apk"')
        clean_remove = UPGRADE_RUNNER.index('adb uninstall "$package_name"')
        source_install = UPGRADE_RUNNER.index('install_apk "$source_apk"')
        upgrade_install = UPGRADE_RUNNER.index('install_apk "$candidate_apk" upgrade')
        self.assertLess(fresh_install, clean_remove)
        self.assertLess(clean_remove, source_install)
        self.assertLess(source_install, upgrade_install)
        self.assertEqual(2, UPGRADE_RUNNER.count("\nverify_installed_version\n"))
        self.assertEqual(2, UPGRADE_RUNNER.count("\nverify_package_absent\n"))
        self.assertEqual(2, UPGRADE_RUNNER.count("\nstart_main_activity\n"))
        self.assertIn('*"Status: ok"*', UPGRADE_RUNNER)
        self.assertIn('pm list packages "$package_name"', UPGRADE_RUNNER)
        self.assertNotIn('pm path "$package_name"', UPGRADE_RUNNER)

    def test_change_scope_separates_quality_instrumentation_and_release(self):
        release_scope = job("release_scope")
        for field in ("quality_required", "instrumentation_required", "release_required",
                      "native_api", "reuse_pr_verification", "soak_required"):
            self.assertIn(field + ":", release_scope)
        self.assertIn("scripts/ci/reuse_pr_verification.py", release_scope)
        self.assertIn("python3 scripts/ci/change_scope.py", release_scope)
        self.assertNotIn("app_changed", WORKFLOW)
        self.assertIn("outputs.quality_required == 'true'", job("quality-host"))
        self.assertIn("outputs.instrumentation_required == 'true'", job("quality-android"))
        self.assertIn("needs: [release_scope, verification-policy, verification-content, quality-host, quality-android]",
                      job("quality"))
        self.assertIn("outputs.release_required == 'true'", job("package"))

    def test_main_serializes_release_planning_through_publication_without_replacing_waiters(self):
        # A job-level lock would release the version between package and publish.
        header = WORKFLOW.split("\njobs:", 1)[0]
        self.assertIn(
            "concurrency:\n"
            "  group: verify-${{ github.ref == 'refs/heads/main' && 'main' || github.sha }}\n"
            "  cancel-in-progress: false\n"
            "  queue: max\n",
            header,
        )
        for phase in ("package", "publish"):
            steps = job(phase)
            self.assertLess(steps.index("fetch-depth: 0"), steps.index("release_tool.py plan"))
            self.assertIn("release_tool.py plan --verify-history", steps)
        publish = job("publish")
        self.assertIn("commitSha productionTag productionCommit; do", publish)
        self.assertLess(publish.index("Release plan changed"), publish.index("gh release create"))

    def test_main_reuses_only_content_identical_profile_matched_green_pr_verification(self):
        release_scope, package, upgrade, publish = (job(name) for name in
            ("release_scope", "package", "current-upgrade", "publish"))
        self.assertIn("actions: read", release_scope)
        self.assertIn("pull-requests: read", release_scope)
        self.assertIn("github.event_name == 'push'", release_scope)
        self.assertIn("github.ref == 'refs/heads/main'", release_scope)
        self.assertIn("--release-required", release_scope)
        for name in ("quality-host", "quality-android", "gesture-soak"):
            self.assertIn("outputs.reuse_pr_verification != 'true'", job(name))
        self.assertIn("verification_gate.py quality", job("quality"))
        self.assertIn("verification_gate.py android", job("instrumentation-gate"))
        self.assertIn("needs.quality.result == 'success'", package)
        self.assertIn("outputs.reuse_pr_verification == 'true'", package)
        self.assertIn("needs.instrumentation-gate.result == 'success'", package)
        self.assertIn("needs: [package, release_scope]", upgrade)
        self.assertIn("always()", upgrade)
        self.assertIn("needs.package.result == 'success'", upgrade)
        self.assertIn("always()", publish)
        self.assertIn("needs.package.result == 'success'", publish)
        self.assertIn("needs.current-upgrade.result == 'success'", publish)
        self.assertIn('--soak-required "${{ steps.scope.outputs.soak_required }}"', release_scope)
        self.assertIn('--profile "${{ steps.scope.outputs.verification_profile }}"', release_scope)
        self.assertIn('--policy-version "${{ steps.scope.outputs.verification_policy }}"', release_scope)

    def test_current_source_is_pinned_before_build_and_all_selected_upgrades_gate_publish(self):
        package = WORKFLOW.split("\n  package:", 1)[1].split("\n  current-upgrade:", 1)[0]
        current = WORKFLOW.split("\n  current-upgrade:", 1)[1].split("\n  publish:", 1)[0]
        publish = WORKFLOW.split("\n  publish:", 1)[1]
        self.assertLess(package.index("current_upgrade_smoke.py"), package.index("./gradlew assembleRelease"))
        self.assertIn("-PcurrentUpgradeSmokeAssets=", package)
        self.assertIn('mv "$RUNNER_TEMP/current-upgrade-smoke" "$EVIDENCE/current-upgrade"', package)
        self.assertIn("upgrade_fixture_tool.py", current)
        self.assertNotIn("gh release download", current)
        self.assertNotIn("releases/latest", current)
        self.assertIn('"$SOURCE_APK" "$CANDIDATE/$APK_ASSET" "$EVIDENCE/upgrade-test.apk"', current)
        self.assertIn('CURRENT_FIXTURE=%s', current)
        self.assertIn('-timezone Etc/UTC', current)
        self.assertIn('python3 scripts/ci/current_upgrade_clock.py "$CURRENT_FIXTURE"', current)
        self.assertIn("needs.current-upgrade.result == 'success'", publish)
        self.assertIn("needs: [package, current-upgrade, release_scope]", publish)
        self.assertLess(publish.index("verification_gate.py publish"), publish.index("gh release create"))

    def test_release_consumers_use_the_successful_package_identity_before_download(self):
        package = WORKFLOW.split("\n  package:", 1)[1].split("\n  current-upgrade:", 1)[0]
        current = WORKFLOW.split("\n  current-upgrade:", 1)[1].split("\n  publish:", 1)[0]
        publish = WORKFLOW.split("\n  publish:", 1)[1]
        producers = {
            "candidate_artifact_id": "steps.upload.outputs.artifact-id",
            "upgrade_evidence_artifact_id": "steps.upload_upgrade.outputs.artifact-id",
            "candidate_run_id": "steps.candidate.outputs.run_id",
            "candidate_run_attempt": "steps.candidate.outputs.run_attempt",
            "candidate_commit_sha": "steps.candidate.outputs.commit_sha",
            "candidate_apk_sha256": "steps.candidate.outputs.apk_sha256",
        }
        for output, producer in producers.items():
            self.assertRegex(package, rf"(?m)^\s+{output}:\s+\$\{{\{{\s*{re.escape(producer)}\s*\}}\}}$")
        self.assertIn("id: candidate", package)
        self.assertIn("id: upload", package)
        self.assertIn("production-release-candidate-${{ github.sha }}-${{ github.run_attempt }}", package)

        self.assertIn("id: upload_upgrade", package)
        self.assertEqual(2, package.count("uses: actions/upload-artifact@"))
        self.assertEqual(2, package.count("retention-days: 2"))
        self.assertEqual(2, package.count("if-no-files-found: error"))
        self.assertIn("production-upgrade-evidence-${{ github.sha }}-${{ github.run_attempt }}", package)
        self.assertIn("path: ${{ runner.temp }}/release-candidate/", package)
        self.assertIn("path: ${{ runner.temp }}/upgrade-evidence/", package)
        self.assertNotIn("$CANDIDATE/current-upgrade", WORKFLOW)
        self.assertNotIn("$CANDIDATE/upgrade-test.apk", WORKFLOW)
        self.assertIn('"$EVIDENCE/binding.json"', package)
        self.assertIn('--binding "$EVIDENCE/binding.json"', current)
        self.assertIn('--probe-apk "$EVIDENCE/upgrade-test.apk"', current)
        self.assertIn('--run-id "$CANDIDATE_RUN_ID"', current)
        self.assertIn('--run-attempt "$CANDIDATE_RUN_ATTEMPT"', current)
        self.assertIn("CANDIDATE_RUN_ID: ${{ needs.package.outputs.candidate_run_id }}", current)
        self.assertIn("CANDIDATE_RUN_ATTEMPT: ${{ needs.package.outputs.candidate_run_attempt }}", current)
        self.assertLess(current.index("upgrade_fixture_tool.py"), current.index("Enable KVM"))
        self.assertNotIn("upgrade-evidence", publish)

        for stage, consumer in (("candidate", current), ("publish", publish)):
            with self.subTest(stage=stage):
                selectors = re.findall(r"(?m)^\s+artifact-ids:\s*(.+)$", consumer)
                expected_ids = ["${{ needs.package.outputs.candidate_artifact_id }}"]
                expected_paths = ["${{ runner.temp }}/release-candidate"]
                if stage == "candidate":
                    expected_ids.append("${{ needs.package.outputs.upgrade_evidence_artifact_id }}")
                    expected_paths.append("${{ runner.temp }}/upgrade-evidence")
                self.assertEqual(expected_ids, selectors)
                self.assertEqual(expected_paths, re.findall(r"(?m)^\s+path:\s*(.+)$", consumer))
                self.assertEqual(len(expected_ids), consumer.count("uses: actions/download-artifact@"))
                self.assertNotIn("production-upgrade-evidence-", consumer)
                self.assertNotIn("production-release-candidate-", consumer)
                self.assertLess(consumer.index(f"verification_gate.py {stage}"),
                                consumer.index("uses: actions/download-artifact@"))
                self.assertIn("VERIFICATION_NEEDS: ${{ toJSON(needs) }}", consumer)
                self.assertIn("CANDIDATE_APK_SHA256: ${{ needs.package.outputs.candidate_apk_sha256 }}", consumer)
                validations = [line for line in consumer.replace("\\\n", " ").splitlines()
                               if "python3 scripts/release/release_tool.py validate " in line]
                self.assertEqual(1 if stage == "candidate" else 2, len(validations))
                for command in validations:
                    self.assertIn('--expected-commit "$GITHUB_SHA"', command)
                    self.assertIn('--expected-apk-sha256 "$CANDIDATE_APK_SHA256"', command)

    def test_release_apk_identity_checks_keep_producer_and_consumer_expectations(self):
        package, current = job("package"), job("current-upgrade")

        def checks(lane):
            result = []
            for line in lane.replace("\\\n", " ").splitlines():
                arguments = shlex.split(line.strip()) if "python3 scripts/release/verify_apk.py " in line else []
                if arguments:
                    self.assertEqual(["python3", "scripts/release/verify_apk.py"], arguments[:2])
                    options = arguments[2:]
                    self.assertEqual(0, len(options) % 2)
                    mapping = dict(zip(options[::2], options[1::2]))
                    self.assertEqual(len(options) // 2, len(mapping))
                    result.append(mapping)
            return result

        producer = {"--build-tools": "$ANDROID_HOME/build-tools/$ANDROID_BUILD_TOOLS",
                    "--signer": "$EXPECTED_SIGNER"}
        consumer = {"--build-tools": "$ANDROID_HOME/build-tools/$BUILD_TOOLS",
                    "--signer": "$EXPECTED_SIGNER"}
        self.assertEqual([
            {**producer, "--apk": "$CANDIDATE/$APK_ASSET", "--package-name": "$PACKAGE_NAME",
             "--version-code": "$VERSION_CODE", "--version-name": "$VERSION_NAME"},
            {**producer, "--apk": "$EVIDENCE/upgrade-test.apk", "--package-name": "$PACKAGE_NAME.test"},
        ], checks(package))
        self.assertEqual([
            {**consumer, "--apk": "$SOURCE_APK", "--package-name": "$PACKAGE_NAME",
             "--version-code": "$SOURCE_VERSION_CODE", "--version-name": "$SOURCE_VERSION_NAME",
             "--older-than": "$CANDIDATE_VERSION"},
            {**consumer, "--apk": "$SIGNED_APK"},
        ], checks(current))
        self.assertIn('for SIGNED_APK in "$CANDIDATE/$APK_ASSET" "$EVIDENCE/upgrade-test.apk"; do', current)
        self.assertIn('SOURCE_VERSION_NAME=$(jq -r .source.versionName "$FIXTURE")', current)
        self.assertIn('SOURCE_VERSION_CODE=$(jq -r .source.versionCode "$FIXTURE")', current)
        self.assertIn('EXPECTED_SIGNER=$(jq -r .signerSha256 "$PLAN")', current)
        self.assertLess(package.index('"$APKSIGNER" sign'), package.index("verify_apk.py"))
        self.assertLess(package.index("verify_apk.py"), package.index("instrumentation_manifest.py --mode upgrade"))
        self.assertLess(current.index("upgrade_fixture_tool.py"), current.index("verify_apk.py"))
        self.assertLess(current.index("verify_apk.py"), current.index("Enable KVM"))

    def test_signing_alias_and_passwords_are_independent_inputs(self):
        self.assertIn("SIGNING_KEY_ALIAS: ${{ secrets.KEYSTORE_ALIAS || 'release' }}", WORKFLOW)
        self.assertIn(
            "SIGNING_KEY_PASSWORD: ${{ secrets.KEY_PASSWORD || secrets.KEYSTORE_PASSWORD }}",
            WORKFLOW,
        )
        self.assertIn('-alias "$SIGNING_KEY_ALIAS"', WORKFLOW)
        self.assertIn('--ks-key-alias "$SIGNING_KEY_ALIAS"', WORKFLOW)
        self.assertIn("--ks-pass env:SIGNING_STORE_PASSWORD", WORKFLOW)
        self.assertIn("--key-pass env:SIGNING_KEY_PASSWORD", WORKFLOW)
        self.assertNotIn("--ks-key-alias release", WORKFLOW)
        self.assertNotIn("--key-pass env:KEYSTORE_PASSWORD", WORKFLOW)

    def test_pull_requests_have_one_stable_aggregate_check(self):
        android, gate, pr = (job(name) for name in
                            ("quality-android", "instrumentation-gate", "pr-gate"))
        self.assertEqual("37.0", TARGET_API)
        self.assertEqual(TARGET_API, ChangeScope("full", True).native_api)
        self.assertIn("api-level: ${{ needs.release_scope.outputs.native_api }}", android)
        self.assertIn("script: python3 scripts/ci/native_instrumentation_clock.py", android)
        self.assertIn("-timezone Etc/UTC", android)
        self.assertIn("-vsync-rate 30", android)
        self.assertIn("disable-animations: false", android)
        self.assertIn('INSTRUMENTATION_ANIMATION_SCALE: "1.0"', android)
        self.assertIn('INSTRUMENTATION_FULL_SUITE: "true"', android)
        self.assertIn('INSTRUMENTATION_PREPARE_INTERACTION_DEVICE: "true"', android)
        self.assertIn('INSTRUMENTATION_DIAGNOSTIC_LIFECYCLE: "true"', android)
        self.assertNotIn("matrix:", android)
        self.assertNotIn("INSTRUMENTATION_TEST_CLASS", android)
        self.assertNotIn("INSTRUMENTATION_RERUN_TASKS", android)
        for obsolete in ("quality-contracts", "quality-goldens", "quality-build",
                         "instrumentation", "animation-instrumentation"):
            self.assertNotIn("\n  " + obsolete + ":", WORKFLOW)
        self.assertIn("needs: [quality, release_scope, verification-policy, verification-content, quality-android, gesture-soak]", gate)
        self.assertIn("verification_gate.py android", gate)
        self.assertIn("VERIFICATION_NEEDS: ${{ toJSON(needs) }}", gate)
        self.assertIn("name: pull-request-gate", pr)
        self.assertIn("needs: [quality, release_scope, verification-policy, verification-content, instrumentation-gate]", pr)
        self.assertIn("verification_gate.py pr", pr)
        self.assertIn("needs: [quality, instrumentation-gate, release_scope]", job("package"))
        self.assertIn("quality-android", required_jobs("full"))
        self.assertNotIn("quality-android", required_jobs("host"))

    def test_full_target_uses_source_derived_exact_native_method_evidence(self):
        from instrumentation_results import inventory
        selected = inventory(ROOT / "app/src/androidTest")
        self.assertEqual(len(selected), len(set(selected)))
        for family in ("TaskEditorComposeInstrumentationTest",
                       "TaskManagementComposeInstrumentationTest", "TaskCardPrototypeInstrumentationTest",
                       "FlowRunsComposeInstrumentationTest", "FlowTileEditorInstrumentationTest",
                       "FlowProductEditorInstrumentationTest", "FlowMonitorLiveInstrumentationTest",
                       "GraphFlowRunWaitInstrumentationTest", "BundledAssistantInstrumentationTest",
                       "StepQuickEditInstrumentationTest", "StepNoteDialogInstrumentationTest",
                       "TodayInteractionInstrumentationTest"):
            self.assertTrue(any(f".{family}#" in name for name in selected), family)
        self.assertIn("inventory", INSTRUMENTATION_RUNNER)
        self.assertIn("--exact", INSTRUMENTATION_RUNNER)
        self.assertIn('--selection "$expected_selection"', INSTRUMENTATION_RUNNER)
        self.assertIn("INSTRUMENTATION_COMPLETE_CLASS=true", SOAK_RUNNER)

    def test_card_images_and_native_execution_evidence_are_both_retained(self):
        android = job("quality-android")
        self.assertIn("card-comparison-${{ needs.release_scope.outputs.native_api }}-", android)
        self.assertIn("path: app/build/outputs/connected_android_test_additional_output/**/card-comparison/", android)
        self.assertIn("native-test-evidence-${{ needs.release_scope.outputs.native_api }}-", android)
        self.assertIn("build/reports/instrumentation/api-${{ needs.release_scope.outputs.native_api }}/attempt-1/test-results.json", android)
        self.assertIn("build/reports/instrumentation/apk-pair.sha256", android)
        self.assertIn("app/build/outputs/androidTest-results/connected/**/*.xml", android)
        self.assertIn("diagnostic-lifecycle-", android)
        self.assertIn("host-test-evidence-", job("quality-host"))

    def test_instrumentation_failures_are_captured_before_the_emulator_stops(self):
        instrumentation = job("quality-android")
        self.assertIn("INSTRUMENTATION_API_LEVEL: ${{ needs.release_scope.outputs.native_api }}", instrumentation)
        self.assertIn("if: failure()", instrumentation)
        self.assertIn("build/reports/instrumentation/", instrumentation)
        self.assertIn("androidTests/connected/", instrumentation)
        self.assertIn("./gradlew", INSTRUMENTATION_RUNNER)
        self.assertIn("connectedInstrumentationAndroidTest", INSTRUMENTATION_RUNNER)
        self.assertIn("status=$?", INSTRUMENTATION_RUNNER)
        self.assertIn('exit "$status"', INSTRUMENTATION_RUNNER)
        self.assertIn("hide_error_dialogs", INSTRUMENTATION_RUNNER)
        self.assertIn("interaction-settings.txt", INSTRUMENTATION_RUNNER)
        for diagnostic in (
            "screencap -p",
            "uiautomator dump",
            "logcat -d",
            "getevent -lp",
            "dumpsys input",
            "dumpsys display",
        ):
            with self.subTest(diagnostic=diagnostic):
                self.assertIn(diagnostic, INSTRUMENTATION_RUNNER)

    def test_quality_gradle_cache_writes_are_limited_to_main_and_same_repo_pr_merge_refs(self):
        guard = (
            "cache-read-only: ${{ github.ref != 'refs/heads/main' && "
            "!(github.event_name == 'pull_request' && "
            "github.event.pull_request.head.repo.full_name == github.repository && "
            "github.ref == format('refs/pull/{0}/merge', github.event.pull_request.number)) }}"
        )
        for name, lane in (
            ("host", job("quality-host")),
            ("android", job("quality-android")),
            ("soak", SOAK_WORKFLOW),
        ):
            with self.subTest(lane=name):
                self.assertEqual(lane.count(guard), 1)
        self.assertNotIn("cache-read-only:", job("package"))
        self.assertEqual(WORKFLOW.count(guard), 2)

    def test_targeted_soak_runs_five_clean_today_gesture_suites(self):
        self.assertIn("workflow_dispatch:", SOAK_WORKFLOW)
        self.assertIn("workflow_call:", SOAK_WORKFLOW)
        self.assertNotIn("pull_request:", SOAK_WORKFLOW)
        self.assertIn("name: soak", SOAK_WORKFLOW)
        self.assertIn("expected_tree:", SOAK_WORKFLOW)
        self.assertIn("EXPECTED_TREE: ${{ inputs.expected_tree }}", SOAK_WORKFLOW)
        self.assertIn("github.run_id || github.ref", SOAK_WORKFLOW)
        mandatory = job("gesture-soak")
        self.assertIn("name: gesture-soak", mandatory)
        self.assertIn("outputs.soak_required == 'true'", mandatory)
        self.assertIn("uses: ./.github/workflows/instrumentation-soak.yml", mandatory)
        self.assertIn("expected_tree: ${{ needs.release_scope.outputs.verification_tree }}", mandatory)
        self.assertIn("soak=${{ needs.release_scope.outputs.soak_required }}", job("verification-policy"))
        self.assertIn("gesture-soak / soak", required_jobs("full", soak_required=True))
        self.assertNotIn("gesture-soak / soak", required_jobs("full"))
        self.assertIn("api-level: '37.0'", SOAK_WORKFLOW)
        self.assertNotIn("api-level: 26", SOAK_WORKFLOW)
        self.assertNotIn("api-level: 35", SOAK_WORKFLOW)
        self.assertIn("SOAK_REPETITIONS: 5", SOAK_WORKFLOW)
        self.assertIn("./scripts/ci/run-instrumentation-soak.sh", SOAK_WORKFLOW)
        self.assertIn("if: failure()", SOAK_WORKFLOW)
        self.assertIn("TodayInteractionInstrumentationTest", SOAK_RUNNER)
        self.assertIn('SOAK_REPETITIONS:-5', SOAK_RUNNER)
        self.assertIn(
            "\n  adb uninstall de.thonktank.autosecretary.test.test ", SOAK_RUNNER
        )
        self.assertIn(
            "\n  adb uninstall de.thonktank.autosecretary.test ", SOAK_RUNNER
        )
        self.assertNotIn(
            "\n  adb uninstall de.thonktank.autosecretary ", SOAK_RUNNER
        )
        self.assertNotIn("INSTRUMENTATION_RERUN_TASKS=true", SOAK_RUNNER)
        self.assertIn("native_instrumentation_clock.py", SOAK_RUNNER)

    def test_today_gesture_failures_are_isolated_and_owned_by_one_driver(self):
        for method in (
            "longPressStartsReorder",
            "dragPreviewsAndDropPersistsReorder",
            "holdingAtBottomEdgeScrolls",
            "accessibilityReorderPersists",
            "recreationCancelsActiveReorder",
        ):
            with self.subTest(method=method):
                self.assertIn("@Test public void " + method, TODAY_GESTURE_TEST)
        self.assertIn("class TouchGestureDriver", TOUCH_DRIVER)
        self.assertIn("TOOL_TYPE_FINGER", TOUCH_DRIVER)
        self.assertIn("touchDeviceId", TOUCH_DRIVER)
        self.assertIn("displayId", TOUCH_DRIVER)
        self.assertIn("downTime", TOUCH_DRIVER)
        self.assertIn("actions=", TODAY_GESTURE_TEST)
        self.assertIn("scrollDistance=", TODAY_GESTURE_TEST)

    def test_critical_interaction_tests_use_signals_instead_of_polling(self):
        native_screen = (ROOT / "app/src/androidTest/kotlin/de/thonktank/autosecretary/NativeScreen.kt").read_text(encoding="utf-8")
        self.assertIn("ui.await", EDITOR_INTERACTION_TEST)
        self.assertNotIn("createAndroidComposeRule", EDITOR_INTERACTION_TEST)
        state_wait = native_screen.split("fun await(", 1)[1].split("fun find(", 1)[0]
        self.assertIn("PresentationAwaiter.await", state_wait)
        self.assertNotIn("SystemClock.sleep", state_wait)
        self.assertIn("ActivityScenario", native_screen)
        self.assertNotIn("SystemClock.sleep", EDITOR_INTERACTION_TEST)
        self.assertNotIn("UI_POLL_MILLIS", EDITOR_INTERACTION_TEST)
        self.assertIn("PresentationAwaiter.await", TODAY_GESTURE_TEST)
        self.assertNotIn("SystemClock.sleep", TODAY_GESTURE_TEST)
        self.assertNotIn("UI_POLL_MILLIS", TODAY_GESTURE_TEST)

        self.assertIn(
            "recreationKeepsTheAuthoritativeDraftAndCurrentPage", EDITOR_INTERACTION_TEST
        )
        self.assertIn(
            "focusedInputAndPageScrollSurviveRecreation",
            EDITOR_INTERACTION_TEST,
        )

    def test_presentation_trace_is_bounded_in_debug_and_disabled_in_release(self):
        self.assertIn("CAPACITY = 256", DEBUG_PRESENTATION_TRACE)
        self.assertIn("boolean enabled() { return true; }", DEBUG_PRESENTATION_TRACE)
        self.assertIn("boolean enabled() { return false; }", RELEASE_PRESENTATION_TRACE)
        self.assertNotIn("ArrayDeque", RELEASE_PRESENTATION_TRACE)
        self.assertNotIn("CopyOnWriteArrayList", RELEASE_PRESENTATION_TRACE)


if __name__ == "__main__":
    unittest.main()
