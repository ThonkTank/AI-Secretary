import tempfile
import subprocess
import unittest
from pathlib import Path
from unittest.mock import patch

from change_scope import (Change, ChangeScope, POLICY_VERSION, TARGET_API, SOAK_INPUTS, SOAK_JOB,
                          classify, classify_changes, git_scope, parse_name_status, required_jobs)

COORDINATOR = 'today-core/src/main/java/de/thonktank/autosecretary/presentation/today/TodayCoordinator.java'
PRIMITIVES = ('app/src/main/kotlin/de/thonktank/autosecretary/presentation/editor/'
              'TaskEditorComposePrimitives.kt')


def cli_scope(*args, stdin='', cwd=None):
    script = Path(__file__).resolve().with_name('change_scope.py')
    output = subprocess.check_output(['python3', str(script), *args], input=stdin, cwd=cwd, text=True)
    fields = dict(line.split('=', 1) for line in output.splitlines())
    return fields['verification_profile'], fields['release_required'], fields['soak_required']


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

    def test_former_today_and_editor_shortcuts_now_require_the_full_target_suite(self):
        for path in (COORDINATOR, PRIMITIVES):
            for paths in ([path], [path, 'app/src/test/java/example/OtherTest.java']):
                scope = classify(paths)
                self.assertEqual('full', scope.profile)
                self.assertTrue(scope.quality_required)
                self.assertTrue(scope.instrumentation_required)
                self.assertTrue(scope.release_required)
                self.assertEqual(TARGET_API, scope.native_api)

    def test_host_test_renames_and_deletions_stay_host_only(self):
        first = 'app/src/test/java/example/FirstTest.java'
        second = 'today-core/src/test/java/example/SecondTest.java'
        for change in (Change('D', first), Change('R100', second, first),
                       Change('C100', second, first)):
            scope = classify_changes([change])
            self.assertEqual('host', scope.profile)
            self.assertFalse(scope.release_required)
            self.assertFalse(scope.instrumentation_required)
        for change in (Change('T', first), Change('U', first),
                       Change('R100', second, 'app/src/main/Old.java')):
            self.assertEqual('full', classify_changes([change]).profile)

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
                    self.assertTrue(scope.instrumentation_required)
                    self.assertEqual('37.0', scope.native_api)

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

    def test_soak_selection_includes_both_paths_and_preserves_release_decision(self):
        for path in SOAK_INPUTS:
            for change in (Change('M', path), Change('D', path),
                           Change('R100', 'docs/renamed.md', path),
                           Change('R100', path, 'docs/old.md'),
                           Change('C100', 'docs/copied.md', path),
                           Change('C100', path, 'docs/old.md')):
                with self.subTest(change=change):
                    scope = classify_changes([change, Change('M', 'README.md')])
                    self.assertEqual('full', scope.profile)
                    self.assertTrue(scope.soak_required)
        for path in (COORDINATOR, PRIMITIVES, 'README.md', 'app/src/test/java/HostTest.java',
                     'app/src/androidTest/java/DeviceTest.java', '.github/workflows/verify.yml'):
            self.assertFalse(classify([path]).soak_required, path)
        self.assertTrue(classify_changes([Change('X', 'README.md')]).soak_required)
        output = dict(line.split('=', 1) for line in classify(SOAK_INPUTS).github_output().splitlines())
        self.assertEqual('true', output['soak_required'])
        self.assertIn(SOAK_JOB, required_jobs('full', soak_required=True))
        self.assertNotIn(SOAK_JOB, required_jobs('full'))
        self.assertIn('verification-policy (5, full, soak=true)', required_jobs('full', soak_required=True))
        for profile in ('docs', 'host'):
            with self.assertRaises(ValueError):
                ChangeScope(profile, False, soak_required=True)

    def test_explicit_full_requires_soak(self):
        self.assertEqual(('full', 'true', 'true'), cli_scope('--all'))

    def test_incomplete_git_options_never_use_stdin(self):
        for args in (('--base', ''), ('--base', '', '--head', 'HEAD'), ('--head', 'HEAD'),
                     ('--head', ''), ('--working-tree',)):
            for stdin in ('', 'README.md\n'):
                with self.subTest(args=args, stdin=stdin):
                    self.assertEqual(('full', 'true', 'true'), cli_scope(*args, stdin=stdin))

    def test_cli_without_git_options_reads_paths(self):
        self.assertEqual(('docs', 'false', 'false'), cli_scope())
        self.assertEqual(('host', 'false', 'false'), cli_scope(stdin='scripts/ci/test_change_scope.py\n'))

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
        self.assertTrue(scope.soak_required)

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
            readme = Path(folder, 'README.md')
            readme.write_text('baseline')
            Path(folder, '.gitignore').write_bytes((Path(__file__).resolve().parents[2] / '.gitignore').read_bytes())
            git('add', '.')
            git('-c', 'user.name=Scope test', '-c', 'user.email=scope@example.invalid',
                'commit', '-qm', 'baseline')
            base = git('rev-parse', 'HEAD').strip()
            self.assertEqual(('docs', 'false', 'false'), cli_scope('--base', base, stdin=COORDINATOR, cwd=folder))
            self.assertEqual(('docs', 'false', 'false'), cli_scope('--base', base, '--head', 'HEAD', cwd=folder))
            self.assertEqual(('full', 'true', 'true'), cli_scope('--base', base, '--head', '', cwd=folder))
            readme.write_text('updated')
            apk = Path(folder, 'app/build/outputs/apk/debug/app-debug.apk')
            apk.parent.mkdir(parents=True)
            apk.touch()
            self.assertEqual(('docs', 'false', 'false'), cli_scope('--base', base, '--working-tree', cwd=folder))
            source = Path(folder, 'app/src/main/java/New.java')
            source.parent.mkdir(parents=True)
            source.touch()
            self.assertEqual(('full', 'true', 'false'), cli_scope('--base', base, '--working-tree', cwd=folder))
            source.unlink()
            git('checkout', '--', 'README.md')
            path.write_text('forwarding change')
            self.assertEqual('full', git_scope(base, working_tree=True, cwd=folder).profile)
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
        self.assertEqual('full', output['verification_profile'])
        self.assertEqual('5', POLICY_VERSION)
        self.assertEqual(POLICY_VERSION, output['verification_policy'])
        self.assertEqual('true', output['instrumentation_required'])
        self.assertEqual('37.0', output['native_api'])
        base_jobs = {'release_scope', 'instrumentation-gate', 'pull-request-gate'}
        for profile in ('docs', 'host', 'full'):
            expected = base_jobs | {f'verification-policy (5, {profile}, soak=false)'}
            if profile != 'docs':
                expected |= {'quality', 'quality-host'}
            if profile == 'full':
                expected.add('quality-android')
            self.assertEqual(expected, required_jobs(profile))
        for profile in ('unknown', 'today', 'editor-ui'):
            with self.assertRaises(ValueError):
                required_jobs(profile)
        with self.assertRaises(ValueError):
            ChangeScope('docs', True)
        with self.assertRaises(ValueError):
            ChangeScope('host', True)


if __name__ == '__main__':
    unittest.main()
