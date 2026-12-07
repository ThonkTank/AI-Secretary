import hashlib
import pathlib
import re
import unittest
import sys
import xml.etree.ElementTree as ET


ROOT = pathlib.Path(__file__).resolve().parents[2]
sys.path.insert(0, str(ROOT / "scripts/ci"))
from change_scope import ChangeScope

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
REUSE_PR_VERIFICATION = (
    ROOT / "scripts" / "ci" / "reuse_pr_verification.py"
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
        self.assertIn("assembleInstrumentationAndroidTest", WORKFLOW)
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
        quality_contracts = WORKFLOW.split("\n  quality-contracts:", 1)[1].split(
            "\n  quality-goldens:", 1
        )[0]
        quality_goldens = WORKFLOW.split("\n  quality-goldens:", 1)[1].split(
            "\n  quality-build:", 1
        )[0]
        quality_build = WORKFLOW.split("\n  quality-build:", 1)[1].split(
            "\n  quality:", 1
        )[0]
        instrumentation = WORKFLOW.split("\n  instrumentation:", 1)[1].split(
            "\n  animation-instrumentation:", 1
        )[0]
        animation = WORKFLOW.split("\n  animation-instrumentation:", 1)[1].split(
            "\n  instrumentation-gate:", 1
        )[0]
        upgrade = WORKFLOW.split("\n  current-upgrade:", 1)[1].split("\n  publish:", 1)[0]

        self.assertIn("./scripts/ci/check-fast.sh", quality_contracts)
        self.assertIn("./scripts/ci/check-goldens.sh", quality_goldens)
        self.assertIn("lintDebug assembleDebug assembleInstrumentation", quality_build)
        for lane in (quality_contracts, quality_goldens):
            self.assertIn("timeout-minutes: 15", lane)
            self.assertIn("timeout-minutes: 12", lane)
            self.assertIn("if: failure()", lane)
            self.assertNotIn("retry", lane.lower())
        self.assertIn("timeout-minutes: 30", quality_build)
        self.assertIn("timeout-minutes: 25", quality_build)
        self.assertIn("if: failure()", quality_build)
        self.assertNotIn("retry", quality_build.lower())
        for emulator_lane in (instrumentation, animation, upgrade):
            self.assertIn("timeout-minutes: 20", emulator_lane)
            self.assertNotIn("retry", emulator_lane.lower())

        self.assertIn('providers.gradleProperty("qualityContractsOnly")', APP_BUILD)
        self.assertIn('exclude("**/*Golden*")', APP_BUILD)
        self.assertIn('exclude("**/DesignSystemTest.*")', APP_BUILD)
        self.assertIn('if (!useUpgradeProbeRunner)', APP_BUILD)
        self.assertIn('applicationIdSuffix = ".test"', APP_BUILD)
        self.assertIn(
            'manifestPlaceholders["appLabel"] = "Auto Secretary Test"', APP_BUILD
        )
        self.assertIn(
            'manifestPlaceholders["appLabel"] = "Auto Secretary"', APP_BUILD
        )
        self.assertIn('android:label="${appLabel}"', MAIN_MANIFEST)
        self.assertIn("./scripts/ci/verify-instrumentation-identity.sh", quality_build)
        self.assertIn("de.thonktank.autosecretary.test.test", INSTRUMENTATION_IDENTITY)
        self.assertIn("Auto Secretary Test", INSTRUMENTATION_IDENTITY)
        self.assertIn("instrumentation_manifest.py --mode regular", INSTRUMENTATION_IDENTITY)
        self.assertIn("de.thonktank.autosecretary.test", INSTRUMENTATION_IDENTITY)
        self.assertIn("Unexpected production probe package", WORKFLOW)
        self.assertIn("instrumentation_manifest.py --mode upgrade", WORKFLOW)

    def test_phase_2c_sizes_api_37_and_release_install_paths_are_mandatory(self):
        quality_build = WORKFLOW.split("\n  quality-build:", 1)[1].split(
            "\n  quality:", 1
        )[0]
        instrumentation = WORKFLOW.split("\n  instrumentation:", 1)[1].split(
            "\n  animation-instrumentation:", 1
        )[0]
        animation = WORKFLOW.split("\n  animation-instrumentation:", 1)[1].split(
            "\n  instrumentation-gate:", 1
        )[0]
        upgrade = WORKFLOW.split("\n  current-upgrade:", 1)[1].split("\n  publish:", 1)[0]

        self.assertIn(
            'python3 scripts/ci/check-assistant-apk.py app/build/outputs/apk/release/app-release-unsigned.apk 8',
            quality_build,
        )
        self.assertIn(
            'test "$(du -cb app/src/main/res/font/*.ttf | tail -1 | cut -f1)" -lt 1677722',
            quality_build,
        )
        self.assertIn("MAX_APK_BYTES = 768 * 1024 * 1024", RELEASE_TOOL)
        for job in (instrumentation, animation):
            with self.subTest(job=job[:40]):
                self.assertIn("fromJSON(needs.release_scope.outputs.native_matrix)", job)
                self.assertIn("if: matrix.channel != 'stable'", job)
                self.assertIn("./scripts/ci/prepare-preview-sdk-tools.sh", job)
                self.assertIn("channel: ${{ matrix.channel }}", job)
                self.assertIn("pre-emulator-launch-script: adb start-server", job)
        self.assertIn("fromJSON(needs.package.outputs.upgrade_sources)", upgrade)
        self.assertIn("pre-emulator-launch-script: adb start-server", upgrade)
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
        release_scope = WORKFLOW.split("\n  release_scope:", 1)[1].split(
            "\n  quality-contracts:", 1
        )[0]
        quality_contracts = WORKFLOW.split("\n  quality-contracts:", 1)[1].split(
            "\n  quality-goldens:", 1
        )[0]
        quality_goldens = WORKFLOW.split("\n  quality-goldens:", 1)[1].split(
            "\n  quality-build:", 1
        )[0]
        quality_build = WORKFLOW.split("\n  quality-build:", 1)[1].split(
            "\n  quality:", 1
        )[0]
        quality = WORKFLOW.split("\n  quality:", 1)[1].split(
            "\n  instrumentation:", 1
        )[0]
        instrumentation = WORKFLOW.split("\n  instrumentation:", 1)[1].split(
            "\n  instrumentation-gate:", 1
        )[0]
        package = WORKFLOW.split("\n  package:", 1)[1].split("\n  current-upgrade:", 1)[0]

        self.assertIn("quality_required:", release_scope)
        self.assertIn("instrumentation_required:", release_scope)
        self.assertIn("release_required:", release_scope)
        self.assertIn("reuse_pr_verification:", release_scope)
        self.assertIn("scripts/ci/reuse_pr_verification.py", release_scope)
        self.assertIn("python3 scripts/ci/change_scope.py", release_scope)
        self.assertNotIn("app_changed", WORKFLOW)
        for quality_lane, flag in ((quality_contracts, "quality_required"),
                                   (quality_goldens, "goldens_required"), (quality_build, "build_required")):
            self.assertIn(f"outputs.{flag} == 'true'", quality_lane)
        self.assertIn(
            "needs: [release_scope, verification-policy, verification-content, quality-contracts, quality-goldens, quality-build]",
            quality,
        )
        self.assertIn("outputs.instrumentation_required == 'true'", instrumentation)
        self.assertIn(
            'INSTRUMENTATION_PREPARE_INTERACTION_DEVICE: "true"', instrumentation
        )
        self.assertNotIn("github.event_name != 'pull_request'", instrumentation)
        self.assertIn("outputs.release_required == 'true'", package)

    def test_main_reuses_only_content_identical_profile_matched_green_pr_verification(self):
        release_scope = WORKFLOW.split("\n  release_scope:", 1)[1].split(
            "\n  quality-contracts:", 1
        )[0]
        quality_contracts = WORKFLOW.split("\n  quality-contracts:", 1)[1].split(
            "\n  quality-goldens:", 1
        )[0]
        quality_goldens = WORKFLOW.split("\n  quality-goldens:", 1)[1].split(
            "\n  quality-build:", 1
        )[0]
        quality_build = WORKFLOW.split("\n  quality-build:", 1)[1].split(
            "\n  quality:", 1
        )[0]
        quality = WORKFLOW.split("\n  quality:", 1)[1].split(
            "\n  instrumentation:", 1
        )[0]
        instrumentation = WORKFLOW.split("\n  instrumentation:", 1)[1].split(
            "\n  animation-instrumentation:", 1
        )[0]
        animation = WORKFLOW.split("\n  animation-instrumentation:", 1)[1].split(
            "\n  instrumentation-gate:", 1
        )[0]
        gate = WORKFLOW.split("\n  instrumentation-gate:", 1)[1].split(
            "\n  pr-gate:", 1
        )[0]
        package = WORKFLOW.split("\n  package:", 1)[1].split("\n  current-upgrade:", 1)[0]
        upgrade = WORKFLOW.split("\n  current-upgrade:", 1)[1].split("\n  publish:", 1)[0]
        publish = WORKFLOW.split("\n  publish:", 1)[1]

        self.assertIn("actions: read", release_scope)
        self.assertIn("pull-requests: read", release_scope)
        self.assertIn("github.event_name == 'push'", release_scope)
        self.assertIn("github.ref == 'refs/heads/main'", release_scope)
        self.assertIn("--release-required", release_scope)
        for job in (
            quality_contracts,
            quality_goldens,
            quality_build,
            instrumentation,
            animation,
        ):
            self.assertIn(
                "outputs.reuse_pr_verification != 'true'", job
            )
        self.assertIn("verification_gate.py quality", quality)
        self.assertIn("verification_gate.py android", gate)
        self.assertIn("needs.quality.result == 'success'", package)
        self.assertIn("outputs.reuse_pr_verification == 'true'", package)
        self.assertIn("needs.instrumentation-gate.result == 'success'", package)
        self.assertIn("needs: [package, release_scope]", upgrade)
        self.assertNotIn("needs: [instrumentation, package]", upgrade)
        self.assertIn("always()", upgrade)
        self.assertIn("needs.package.result == 'success'", upgrade)
        self.assertIn("always()", publish)
        self.assertIn("needs.package.result == 'success'", publish)
        self.assertIn("needs.current-upgrade.result == 'success'", publish)
        self.assertIn("required_jobs(profile)", REUSE_PR_VERIFICATION)
        self.assertIn('--profile "${{ steps.scope.outputs.verification_profile }}"', release_scope)
        self.assertIn('--policy-version "${{ steps.scope.outputs.verification_policy }}"', release_scope)
        self.assertIn('event_name != "push"', REUSE_PR_VERIFICATION)
        self.assertIn('ref != "refs/heads/main"', REUSE_PR_VERIFICATION)
        self.assertIn('pull.get("merge_commit_sha") == main_sha', REUSE_PR_VERIFICATION)
        self.assertIn('head_trees.get(head_sha) != main_tree', REUSE_PR_VERIFICATION)
        self.assertIn('ReuseDecision.denied("evidence_unavailable")', REUSE_PR_VERIFICATION)

    def test_current_source_is_pinned_before_build_and_all_selected_upgrades_gate_publish(self):
        package = WORKFLOW.split("\n  package:", 1)[1].split("\n  current-upgrade:", 1)[0]
        current = WORKFLOW.split("\n  current-upgrade:", 1)[1].split("\n  publish:", 1)[0]
        publish = WORKFLOW.split("\n  publish:", 1)[1]
        self.assertLess(package.index("current_upgrade_smoke.py"), package.index("./gradlew assembleRelease"))
        self.assertIn("-PcurrentUpgradeSmokeAssets=", package)
        self.assertIn('cp -R "$RUNNER_TEMP/current-upgrade-smoke"', package)
        self.assertIn("upgrade_fixture_tool.py", current)
        self.assertNotIn("gh release download", current)
        self.assertNotIn("releases/latest", current)
        self.assertIn('"$SOURCE_APK" "$CANDIDATE/$APK_ASSET" "$CANDIDATE/upgrade-test.apk"', current)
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

        for stage, consumer in (("candidate", current), ("publish", publish)):
            with self.subTest(stage=stage):
                selectors = re.findall(r"(?m)^\s+artifact-ids:\s*(.+)$", consumer)
                self.assertEqual(["${{ needs.package.outputs.candidate_artifact_id }}"], selectors)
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
        instrumentation = WORKFLOW.split("\n  instrumentation:", 1)[1].split(
            "\n  instrumentation-gate:", 1
        )[0]
        animation_instrumentation = WORKFLOW.split(
            "\n  animation-instrumentation:", 1
        )[1].split("\n  instrumentation-gate:", 1)[0]
        instrumentation_gate = WORKFLOW.split("\n  instrumentation-gate:", 1)[1].split(
            "\n  pr-gate:", 1
        )[0]
        pull_request_gate = WORKFLOW.split("\n  pr-gate:", 1)[1].split(
            "\n  package:", 1
        )[0]
        package = WORKFLOW.split("\n  package:", 1)[1].split("\n  current-upgrade:", 1)[0]

        self.assertIn("script: python3 scripts/ci/native_instrumentation_clock.py", instrumentation)
        self.assertIn("-timezone Etc/UTC", instrumentation)
        self.assertIn("name: instrumentation-gate", instrumentation_gate)
        self.assertIn("fromJSON(needs.release_scope.outputs.native_matrix)", animation_instrumentation)
        self.assertEqual([26, 35, "37.0"], [lane["api-level"] for lane in
                         ChangeScope("full", True).native_matrix["include"]])
        # Both profiles retain the same device lanes; full additionally exercises the card prototype.
        platform_lanes = lambda profile: [
            {key: value for key, value in lane.items() if key != "test-classes"}
            for lane in ChangeScope(profile, True).native_matrix["include"]
        ]
        self.assertEqual(platform_lanes("full"), platform_lanes("editor-ui"))
        self.assertEqual([35], [lane["api-level"] for lane in
                         ChangeScope("today", True).native_matrix["include"]])
        self.assertIn(
            "name: Update SDK tools for minor-versioned preview packages",
            animation_instrumentation,
        )
        self.assertIn("if: matrix.channel != 'stable'", animation_instrumentation)
        self.assertIn(
            "run: ./scripts/ci/prepare-preview-sdk-tools.sh",
            animation_instrumentation,
        )
        self.assertIn("pre-emulator-launch-script: adb start-server", animation_instrumentation)
        self.assertIn("disable-animations: false", animation_instrumentation)
        self.assertIn('INSTRUMENTATION_ANIMATION_SCALE: "1.0"', animation_instrumentation)
        self.assertIn(
            'INSTRUMENTATION_PREPARE_INTERACTION_DEVICE: "true"',
            animation_instrumentation,
        )
        self.assertIn("INSTRUMENTATION_TEST_CLASS: ${{ matrix.test-classes }}", animation_instrumentation)
        # Test selections are matrix metadata, not part of the stable required job identity.
        suffix = "(${{ matrix.api-level }}, ${{ matrix.target }}, ${{ matrix.arch }}, ${{ matrix.channel }})"
        self.assertIn("name: instrumentation " + suffix, instrumentation)
        self.assertIn("name: animation-instrumentation " + suffix, animation_instrumentation)
        self.assertNotIn("INSTRUMENTATION_RERUN_TASKS", animation_instrumentation)
        self.assertIn(
            "needs: [quality, release_scope, verification-policy, verification-content, instrumentation, animation-instrumentation]",
            instrumentation_gate,
        )
        self.assertIn("verification_gate.py android", instrumentation_gate)
        self.assertIn("VERIFICATION_NEEDS: ${{ toJSON(needs) }}", instrumentation_gate)
        self.assertIn("name: pull-request-gate", pull_request_gate)
        self.assertIn(
            "needs: [quality, release_scope, verification-policy, verification-content, instrumentation-gate]", pull_request_gate
        )
        self.assertIn("verification_gate.py pr", pull_request_gate)
        self.assertIn("needs: [quality, instrumentation-gate, release_scope]", package)

    def test_animation_filters_execute_applicable_editor_paths_from_the_single_policy(self):
        animation = WORKFLOW.split("\n  animation-instrumentation:", 1)[1].split(
            "\n  instrumentation-gate:", 1
        )[0]
        filters = [line.split(":", 1)[1].strip() for line in animation.splitlines()
                   if line.strip().startswith("INSTRUMENTATION_TEST_CLASS:")]
        self.assertEqual(["${{ matrix.test-classes }}"], filters)
        self.assertEqual(
            "de.thonktank.autosecretary.ui.today.TodayInteractionInstrumentationTest",
            ChangeScope("today", True).native_matrix["include"][0]["test-classes"],
        )
        for profile in ("editor-ui", "full"):
            for lane in ChangeScope(profile, True).native_matrix["include"]:
                api = int(str(lane["api-level"]).split(".")[0])
                selected = lane["test-classes"].split(",")
                self.assertEqual(len(selected), len(set(selected)))
                for name in ("StepQuickEditInstrumentationTest", "StepNoteDialogInstrumentationTest"):
                    self.assertIn(f"de.thonktank.autosecretary.ui.today.{name}", selected)
                for selector in selected:
                    qualified_name, _, method = selector.partition("#")
                    short_name = qualified_name.rsplit(".", 1)[-1]
                    relative = qualified_name.replace(".", "/")
                    sources = [ROOT / f"app/src/androidTest/{language}/{relative}.{extension}"
                               for language, extension in (("java", "java"), ("kotlin", "kt"))]
                    existing = [source for source in sources if source.is_file()]
                    with self.subTest(profile=profile, api=api, selector=selector):
                        self.assertEqual(1, len(existing), "Every selected test must have one source")
                        source = existing[0].read_text(encoding="utf-8")
                        header = source.split("class " + short_name, 1)[0]
                        for annotation in re.findall(r"@SdkSuppress\(([^)]*)\)", header):
                            minimum = re.search(r"minSdkVersion\s*=\s*(\d+)", annotation)
                            maximum = re.search(r"maxSdkVersion\s*=\s*(\d+)", annotation)
                            if minimum:
                                self.assertGreaterEqual(api, int(minimum.group(1)))
                            if maximum:
                                self.assertLessEqual(api, int(maximum.group(1)))
                        if method:
                            self.assertRegex(source, r"\b(?:fun|void)\s+" + re.escape(method) + r"\s*\(")
        self.assertIn("script: python3 scripts/ci/native_instrumentation_clock.py", animation)
        self.assertIn("-timezone Etc/UTC", animation)
        self.assertIn('"-Pandroid.testInstrumentationRunnerArguments.class=$test_class"',
                      INSTRUMENTATION_RUNNER)
        regular = WORKFLOW.split("\n  instrumentation:", 1)[1].split("\n  animation-instrumentation:", 1)[0]
        self.assertNotIn("INSTRUMENTATION_TEST_CLASS", regular)
        self.assertIn("INSTRUMENTATION_FULL_SUITE: ${{ matrix.api-level == '37.0' }}", regular)
        self.assertIn("INSTRUMENTATION_ANIMATION_SCALE: ${{ matrix.api-level == '37.0' && '1.0' || '' }}", regular)
        self.assertIn("inventory", INSTRUMENTATION_RUNNER)
        self.assertIn("--exact", INSTRUMENTATION_RUNNER)

    def test_card_images_and_native_execution_evidence_are_both_retained(self):
        for job, image_prefix, evidence_prefix in (
            ("instrumentation", "card-comparison-", "native-test-evidence-"),
            ("animation-instrumentation", "card-comparison-animation-", "animation-test-evidence-"),
        ):
            block = WORKFLOW.split(f"\n  {job}:", 1)[1].split("\n  instrumentation-gate:", 1)[0]
            if job == "instrumentation":
                block = block.split("\n  animation-instrumentation:", 1)[0]
            with self.subTest(job=job):
                suffix = "${{ matrix.api-level }}-${{ github.sha }}-${{ github.run_attempt }}"
                self.assertIn("name: " + image_prefix + suffix, block)
                self.assertIn("path: app/build/outputs/connected_android_test_additional_output/**/card-comparison/", block)
                self.assertIn("name: " + evidence_prefix + suffix, block)
                self.assertIn("build/reports/instrumentation/api-${{ matrix.api-level }}/attempt-1/test-results.json", block)
                self.assertIn("app/build/outputs/androidTest-results/connected/**/*.xml", block)

    def test_instrumentation_failures_are_captured_before_the_emulator_stops(self):
        instrumentation = WORKFLOW.split("\n  instrumentation:", 1)[1].split(
            "\n  instrumentation-gate:", 1
        )[0]

        self.assertIn("INSTRUMENTATION_API_LEVEL: ${{ matrix.api-level }}", instrumentation)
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

    def test_manual_soak_runs_five_clean_today_gesture_suites_per_api(self):
        self.assertIn("workflow_dispatch:", SOAK_WORKFLOW)
        self.assertIn("api-level: 26", SOAK_WORKFLOW)
        self.assertIn("api-level: 35", SOAK_WORKFLOW)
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
        self.assertIn("INSTRUMENTATION_RERUN_TASKS=true", SOAK_RUNNER)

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
