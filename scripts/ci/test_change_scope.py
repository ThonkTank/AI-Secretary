import tempfile
import subprocess
import unittest
from pathlib import Path
from unittest.mock import patch

from change_scope import (Change, ChangeScope, EDITOR_UI_PRODUCTION, EDITOR_UI_TESTS,
                          FLOW_PALETTE_TEST, POLICY_VERSION, TODAY_PRODUCTION, TODAY_TESTS,
                          classify, classify_changes, git_scope, parse_name_status, required_jobs)

COORDINATOR = next(p for p in TODAY_PRODUCTION if p.endswith('/TodayCoordinator.java'))
PRIMITIVES = ('app/src/main/kotlin/de/thonktank/autosecretary/presentation/editor/'
              'TaskEditorComposePrimitives.kt')


class ChangeScopeTest(unittest.TestCase):
    def test_empty_and_documentation_changes_have_no_android_or_release(self):
        for paths in ([], ['README.md', 'AGENTS.md', 'docs/releasing.md']):
            scope = classify(paths)
            self.assertEqual('docs', scope.profile)
            self.assertFalse(scope.quality_required)
            self.assertFalse(scope.instrumentation_required)
            self.assertFalse(scope.release_required)

    def test_host_tests_include_new_tests_without_device_or_release(self):
        for path in (
            'app/src/test/java/example/ProjectionTest.java',
            'core-domain/src/test/java/example/GraphTest.java',
            'core-domain/src/testFixtures/java/example/ExecutionStore.java',
            'today-core/src/test/java/example/ReducerTest.java',
            'scripts/release/test_release_tool.py',
        ):
            scope = classify_changes([Change('A', path)])
            self.assertEqual('host', scope.profile)
            self.assertTrue(scope.quality_required)
            self.assertFalse(scope.instrumentation_required)
            self.assertFalse(scope.release_required)

    def test_today_fixture_diff_selects_host_but_product_changes_still_publish(self):
        fixture = 'today-core/src/testFixtures/java/de/thonktank/autosecretary/FocusTaskFixtures.java'
        product = fixture.replace('/testFixtures/', '/main/')
        for status in ('A', 'M'):
            scope = classify_changes([Change(status, fixture)])
            self.assertEqual('host', scope.profile)
            self.assertFalse(scope.release_required)
            self.assertFalse(scope.instrumentation_required)
        for changes in ([Change('M', fixture), Change('M', product)],
                        [Change('R100', fixture, product)], [Change('R100', product, fixture)]):
            scope = classify_changes(changes)
            self.assertEqual('full', scope.profile)
            self.assertTrue(scope.release_required)

    def test_only_audited_today_files_and_direct_tests_use_today_profile(self):
        scope = classify([COORDINATOR, *TODAY_TESTS, 'docs/releasing.md'])
        self.assertEqual('today', scope.profile)
        self.assertTrue(scope.build_required)
        self.assertTrue(scope.release_required)
        self.assertFalse(scope.goldens_required)
        self.assertFalse(scope.normal_instrumentation_required)
        self.assertEqual([35], [r['api-level'] for r in scope.native_matrix['include']])

    def test_today_mixed_with_an_unrelated_test_is_full(self):
        self.assertEqual('full', classify([COORDINATOR, 'app/src/test/java/example/OtherTest.java']).profile)

    def test_existing_editor_primitives_and_only_the_three_direct_goldens_are_audited(self):
        self.assertEqual({PRIMITIVES}, EDITOR_UI_PRODUCTION)
        expected_tests = {
            'app/src/test/kotlin/de/thonktank/autosecretary/TaskEditorComposeGoldenRobolectricTest.kt',
            'app/src/test/kotlin/de/thonktank/autosecretary/StepQuickEditorGoldenRobolectricTest.kt',
            'app/src/test/kotlin/de/thonktank/autosecretary/FlowTileEditorRenderTest.kt',
        }
        self.assertEqual(expected_tests, EDITOR_UI_TESTS)
        for paths in ([PRIMITIVES], [PRIMITIVES, *expected_tests, 'docs/architecture/teststrategie.md']):
            scope = classify(paths)
            self.assertEqual('editor-ui', scope.profile)
            self.assertTrue(scope.quality_required)
            self.assertTrue(scope.goldens_required)
            self.assertTrue(scope.build_required)
            self.assertTrue(scope.release_required)
            self.assertTrue(scope.instrumentation_required)
            self.assertFalse(scope.normal_instrumentation_required)
            self.assertEqual([26, 35, '37.0'], [r['api-level'] for r in scope.native_matrix['include']])
        self.assertEqual('host', classify(expected_tests).profile)

    def test_editor_inputs_state_resources_baselines_and_unrelated_tests_remain_full(self):
        excluded = [
            PRIMITIVES.replace('Primitives.kt', 'Inputs.kt'),
            PRIMITIVES.replace('Primitives.kt', 'HostView.kt'),
            PRIMITIVES.replace('Primitives.kt', 'Pages.kt'),
            PRIMITIVES.replace('Primitives.kt', 'Steps.kt'),
            PRIMITIVES.replace('Primitives.kt', 'Screen.kt'),
            PRIMITIVES.replace('TaskEditorComposePrimitives.kt', 'StepEditorComposeHostView.kt'),
            'app/src/main/kotlin/de/thonktank/autosecretary/TaskEditorSessionStore.kt',
            'app/src/main/kotlin/de/thonktank/autosecretary/editor/TaskEditorStateReducer.kt',
            'app/src/main/java/de/thonktank/autosecretary/TaskEditorViewModel.java',
            'app/src/main/java/de/thonktank/autosecretary/data/local/RoomStepEditRepository.java',
            'app/src/main/res/values/strings.xml',
            'app/src/test/resources/golden/step-editor/compact-light.png',
            'app/src/test/resources/golden-risks.tsv',
            'app/src/test/java/de/thonktank/autosecretary/ArchitectureBoundaryTest.java',
            'app/src/test/java/example/OtherTest.java',
            'app/src/androidTest/java/example/NativeTest.java',
            'unknown-input.conf',
            COORDINATOR,
        ]
        for path in excluded:
            with self.subTest(path=path):
                scope = classify([PRIMITIVES, path])
                self.assertEqual('full', scope.profile)
                self.assertTrue(scope.normal_instrumentation_required)
                self.assertTrue(scope.release_required)

    def test_editor_structural_changes_and_the_policy_introduction_are_full(self):
        for change in (Change('A', PRIMITIVES), Change('D', PRIMITIVES), Change('T', PRIMITIVES),
                       Change('R100', PRIMITIVES, 'app/src/main/Old.kt'),
                       Change('R100', 'docs/disguised.md', PRIMITIVES),
                       Change('C100', PRIMITIVES, 'app/src/main/Old.kt')):
            with self.subTest(change=change):
                self.assertEqual('full', classify_changes([change]).profile)
        for path in EDITOR_UI_TESTS:
            self.assertEqual('full', classify_changes([Change('M', PRIMITIVES), Change('A', path)]).profile)
        for path in ('scripts/ci/change_scope.py', '.github/workflows/verify.yml',
                     'scripts/ci/check-changes.sh', 'scripts/ci/run-instrumentation.sh',
                     'scripts/ci/reuse_pr_verification.py', 'scripts/ci/verification_gate.py'):
            with self.subTest(policy_input=path):
                self.assertEqual('full', classify([PRIMITIVES, path]).profile)

    def test_editor_and_full_keep_all_applicable_animation_entries_and_live_palette_on_35(self):
        prefix = 'de.thonktank.autosecretary.'
        for profile in ('editor-ui', 'full'):
            for lane in ChangeScope(profile, True).native_matrix['include']:
                selected = lane['test-classes'].split(',')
                with self.subTest(profile=profile, api=lane['api-level']):
                    self.assertEqual(len(selected), len(set(selected)))
                    for name in ('FlowTileEditorInstrumentationTest', 'FlowProductEditorInstrumentationTest',
                                 'ui.today.StepQuickEditInstrumentationTest', 'ui.today.StepNoteDialogInstrumentationTest',
                                 'ui.today.TodayInteractionInstrumentationTest'):
                        self.assertIn(prefix + name, selected)
                    preview = lane['api-level'] == '37.0'
                    for family in ('TaskEditor', 'TaskManagement'):
                        self.assertEqual(not preview, prefix + family + 'ComposeInstrumentationTest' in selected)
                        self.assertEqual(preview, prefix + family + 'ComposeApi37InstrumentationTest' in selected)
                    self.assertEqual(not preview, prefix + 'FlowTileEditorAccessibleInstrumentationTest' in selected)
                    self.assertEqual(lane['api-level'] == 35, FLOW_PALETTE_TEST in selected)

    def test_only_full_adds_the_applicable_card_prototype_and_comparison_tests(self):
        prefix = 'de.thonktank.autosecretary.'
        full = ChangeScope('full', True).native_matrix['include']
        editor = ChangeScope('editor-ui', True).native_matrix['include']
        for full_lane, editor_lane in zip(full, editor):
            with self.subTest(api=full_lane['api-level']):
                full_selected = set(full_lane['test-classes'].split(','))
                editor_selected = set(editor_lane['test-classes'].split(','))
                prototype = ('TaskCardPrototypeApi37InstrumentationTest'
                             if full_lane['api-level'] == '37.0'
                             else 'TaskCardPrototypeInstrumentationTest')
                required = {prefix + prototype, prefix + 'TaskCardComparisonInstrumentationTest'}
                self.assertEqual(editor_selected | required, full_selected)
                self.assertFalse(any('TaskCard' in name for name in editor_selected))
        today = ChangeScope('today', True).native_matrix['include'][0]
        self.assertEqual(prefix + 'ui.today.TodayInteractionInstrumentationTest', today['test-classes'])

    def test_unknown_and_platform_storage_build_policy_changes_are_full(self):
        paths = [
            'app/src/main/java/example/Main.java', 'app/src/main/AndroidManifest.xml',
            'app/src/main/java/example/WidgetReceiver.java', 'app/src/main/java/example/DatabaseMigrations.java',
            'app/src/main/java/de/thonktank/autosecretary/presentation/today/TodayViewModel.java',
            'core-domain/src/main/java/example/Rule.java', 'today-core/src/main/java/example/State.java',
            'app/build.gradle.kts', 'gradle/wrapper/gradle-wrapper.properties',
            'scripts/ci/change_scope.py', 'scripts/ci/new-policy.py', '.github/workflows/verify.yml',
            'scripts/ci/reuse_pr_verification.py', 'scripts/ci/run-upgrade-test.sh',
            'scripts/release/release_tool.py', 'unknown-input.conf',
        ]
        for path in paths:
            with self.subTest(path=path):
                for changes in ([path], [COORDINATOR, path], [PRIMITIVES, path]):
                    scope = classify(changes)
                    self.assertEqual('full', scope.profile)
                    self.assertTrue(scope.release_required)
                    self.assertTrue(scope.normal_instrumentation_required)
                    self.assertEqual(3, len(scope.native_matrix['include']))

    def test_test_apks_harnesses_and_exports_still_do_not_publish(self):
        for path in ('app/src/androidTest/java/example/DeviceTest.java', 'app/src/debug/java/Host.java',
                     'app/schemas/de.example/27.json', 'app/proguard-debug.pro'):
            scope = classify([path])
            self.assertEqual('full', scope.profile)
            self.assertTrue(scope.instrumentation_required)
            self.assertFalse(scope.release_required)

    def test_signed_upgrade_probe_and_corpus_are_full_release_inputs(self):
        for path in ('app/src/androidTest/java/de/thonktank/autosecretary/UpgradeProbeInstrumentation.java',
                     'app/src/androidTest/java/de/thonktank/autosecretary/UpgradePersistenceProbe.java',
                     'app/src/androidTest/java/de/thonktank/autosecretary/SignedAssistantProbe.java',
                     'app/src/androidTest/java/de/thonktank/autosecretary/EarlyDiagnosticInstrumentation.java',
                     'app/src/androidTest/java/de/thonktank/autosecretary/DiagnosticProbeInstrumentation.java',
                     'app/src/androidTest/AndroidManifest.xml',
                     'app/src/androidTest/AndroidManifest-upgrade.xml',
                     'release/upgrade-fixtures/schema-20-organic-flow.json',
                     'scripts/release/upgrade_fixture_tool.py'):
            scope = classify([path])
            self.assertEqual('full', scope.profile)
            self.assertTrue(scope.release_required)

    def test_new_production_file_rename_deletion_and_type_change_never_take_today_shortcut(self):
        for change in [Change('A', COORDINATOR), Change('D', COORDINATOR), Change('T', COORDINATOR),
                       Change('R100', COORDINATOR, 'app/src/main/java/Old.java'),
                       Change('R100', 'docs/disguised.md', COORDINATOR),
                       Change('C100', COORDINATOR, 'app/src/main/java/Old.java')]:
            scope = classify_changes([change])
            self.assertEqual('full', scope.profile)
            self.assertTrue(scope.release_required)

    def test_invalid_paths_and_unknown_status_fail_closed(self):
        for change in [Change('X', 'README.md'), Change('MALFORMED', 'README.md'), Change('R200', 'README.md', 'old.md'), Change('', COORDINATOR),
                       Change('M', COORDINATOR+'\n'), Change('M', '../README.md'),
                       Change('M', '/README.md'), Change('M', COORDINATOR.replace('/', '\\'))]:
            scope = classify_changes([change])
            self.assertEqual('full', scope.profile)
            self.assertTrue(scope.release_required)

    def test_git_parser_retains_both_rename_paths(self):
        raw = f'M\0{COORDINATOR}\0R100\0app/src/main/Old.java\0docs/new.md\0'
        self.assertEqual((Change('M', COORDINATOR), Change('R100', 'docs/new.md', 'app/src/main/Old.java')),
                         parse_name_status(raw))
        for malformed in ('M', 'M\0', 'R100\0old\0'):
            with self.assertRaises(ValueError):
                parse_name_status(malformed)

    def test_missing_git_basis_is_full_not_an_empty_diff(self):
        with patch('change_scope.subprocess.check_output', side_effect=subprocess.CalledProcessError(128, 'git')):
            scope = git_scope('missing-base')
        self.assertEqual('full', scope.profile)
        self.assertTrue(scope.release_required)
        self.assertIn('diff_evidence_unavailable', scope.reasons)

    def test_local_untracked_production_input_is_included(self):
        with patch('change_scope.subprocess.check_output', side_effect=['a' * 40, f'M\0{COORDINATOR}\0',
                                                                      'app/src/main/java/New.java\0']):
            scope = git_scope('main', working_tree=True)
        self.assertEqual('full', scope.profile)
        self.assertTrue(scope.release_required)

    def test_real_git_status_and_untracked_paths_are_used_without_option_injection(self):
        with tempfile.TemporaryDirectory() as folder:
            def git(*args):
                return subprocess.check_output(['git', *args], cwd=folder, text=True, stderr=subprocess.PIPE)
            git('init', '-q')
            path = Path(folder, COORDINATOR)
            path.parent.mkdir(parents=True)
            path.write_text('baseline')
            git('add', '.')
            git('-c', 'user.name=Scope test', '-c', 'user.email=scope@example.invalid',
                'commit', '-qm', 'baseline')
            base = git('rev-parse', 'HEAD').strip()
            path.write_text('forwarding change')
            self.assertEqual('today', git_scope(base, working_tree=True, cwd=folder).profile)
            Path(folder, 'unknown-build-input').write_text('new')
            self.assertEqual('full', git_scope(base, working_tree=True, cwd=folder).profile)
            self.assertEqual('full', git_scope('--output=unexpected', cwd=folder).profile)
            self.assertFalse(Path(folder, 'unexpected').exists())
            Path(folder, 'unknown-build-input').unlink()
            path.unlink()
            self.assertEqual('full', git_scope(base, working_tree=True, cwd=folder).profile)

    def test_outputs_and_required_jobs_bind_policy_and_selected_individual_jobs(self):
        scope = classify([COORDINATOR])
        output = dict(line.split('=', 1) for line in scope.github_output().splitlines())
        self.assertEqual('today', output['verification_profile'])
        self.assertEqual(POLICY_VERSION, output['verification_policy'])
        self.assertEqual('true', output['build_required'])
        jobs = required_jobs('today')
        self.assertIn('verification-policy (2, today)', jobs)
        self.assertIn('quality-contracts', jobs)
        self.assertIn('quality-build', jobs)
        self.assertIn('animation-instrumentation (35, google_apis, x86_64, stable)', jobs)
        self.assertNotIn('quality-goldens', jobs)
        editor_jobs = required_jobs('editor-ui')
        self.assertIn('verification-policy (2, editor-ui)', editor_jobs)
        self.assertIn('quality-goldens', editor_jobs)
        self.assertIn('quality-build', editor_jobs)
        self.assertEqual(3, len([j for j in editor_jobs if j.startswith('animation-instrumentation (')]))
        self.assertFalse(any(j.startswith('instrumentation (') for j in editor_jobs))
        self.assertEqual(6, len([j for j in required_jobs('full') if '-instrumentation (' in j or j.startswith('instrumentation (')]))
        with self.assertRaises(ValueError):
            required_jobs('unknown')
        with self.assertRaises(ValueError):
            ChangeScope('docs', True)
        with self.assertRaises(ValueError):
            ChangeScope('editor-ui', False)


if __name__ == '__main__':
    unittest.main()
