"""Exercise the APK verifier CLI with SDK processes, including failed tools."""
import json
import os
from pathlib import Path
import subprocess
import sys
import tempfile
import unittest

VERIFY = Path(__file__).with_name('verify_apk.py')
SIGNER = 'ab' * 32
PACKAGE = 'de.thonktank.autosecretary'


class VerifyApkTest(unittest.TestCase):
    def setUp(self):
        temporary = tempfile.TemporaryDirectory(prefix='apk identity ')
        self.addCleanup(temporary.cleanup)
        self.root = Path(temporary.name)
        self.sdk = self.root / 'build tools'
        self.sdk.mkdir()
        self.apk = self.root / 'actual candidate.apk'
        self.apk.write_bytes(b'SDK fixture input')
        self.calls = self.root / 'calls.jsonl'
        self.state_file = self.root / 'sdk.json'
        self.state = {
            'verify --verbose': {'stdout': 'Verified\n'},
            'verify --print-certs': {'stdout': f'Signer #1 certificate SHA-256 digest: {SIGNER}\n'},
            'dump badging': {'stdout': f"package: name='{PACKAGE}' versionCode='42' versionName='1.2'\n"},
        }
        script = '#!' + sys.executable + '\n' + '''import json, os, pathlib, sys
arguments = sys.argv[1:]
with open(os.environ['SDK_CALLS'], 'a') as log:
    log.write(json.dumps([pathlib.Path(sys.argv[0]).name, *arguments]) + '\\n')
state = json.loads(pathlib.Path(os.environ['SDK_STATE']).read_text())
result = state[' '.join(arguments[:2])]
sys.stdout.write(result.get('stdout', ''))
sys.stderr.write(result.get('stderr', ''))
sys.exit(result.get('status', 0))
'''
        for tool in ('apksigner', 'aapt'):
            executable = self.sdk / tool
            executable.write_text(script)
            executable.chmod(0o755)

    def verify(self, *expectations):
        self.calls.unlink(missing_ok=True)
        self.state_file.write_text(json.dumps(self.state))
        return subprocess.run(
            [sys.executable, str(VERIFY), '--build-tools', str(self.sdk),
             '--apk', str(self.apk), '--signer', SIGNER, *expectations],
            env={**os.environ, 'SDK_STATE': str(self.state_file), 'SDK_CALLS': str(self.calls)},
            capture_output=True, text=True)

    def observed_calls(self):
        return [json.loads(line) for line in self.calls.read_text().splitlines()] if self.calls.exists() else []

    def product(self, *extra):
        return self.verify('--package-name', PACKAGE, '--version-code', '42',
                           '--version-name', '1.2', *extra)

    def test_product_verifies_actual_file_with_both_signer_commands_and_badging(self):
        result = self.product()
        self.assertEqual(0, result.returncode, result.stderr)
        self.assertEqual([
            ['apksigner', 'verify', '--verbose', str(self.apk)],
            ['apksigner', 'verify', '--print-certs', str(self.apk)],
            ['aapt', 'dump', 'badging', str(self.apk)],
        ], self.observed_calls())
        self.assertIn('Verified', result.stdout)

    def test_signer_only_consumers_do_not_invent_package_or_version_requirements(self):
        del self.state['dump badging']
        result = self.verify()
        self.assertEqual(0, result.returncode, result.stderr)
        self.assertEqual(2, len(self.observed_calls()))

    def test_probe_requires_its_package_without_product_version(self):
        self.state['dump badging']['stdout'] = f"package: name='{PACKAGE}.test' versionCode='1' versionName=''\n"
        result = self.verify('--package-name', PACKAGE + '.test')
        self.assertEqual(0, result.returncode, result.stderr)
        self.assertNotEqual(0, self.product().returncode)

    def test_signer_contract_keeps_case_normalization_and_other_signer_handling(self):
        self.state['verify --print-certs']['stdout'] = (
            f'Signer #1 certificate SHA-256 digest: {SIGNER.upper()}\n'
            f"Signer #2 certificate SHA-256 digest: {'cd' * 32}\n")
        result = self.product()
        self.assertEqual(0, result.returncode, result.stderr)

    def test_wrong_missing_malformed_or_duplicate_first_signer_is_rejected(self):
        valid = f'Signer #1 certificate SHA-256 digest: {SIGNER}\n'
        for output in (valid.replace(SIGNER, 'cd' * 32), '', 'certificate: ' + SIGNER,
                       valid + valid, valid.replace('\n', '\r\n')):
            with self.subTest(output=output):
                self.state['verify --print-certs']['stdout'] = output
                result = self.product()
                self.assertNotEqual(0, result.returncode)
                self.assertIn('Unexpected signer', result.stderr)
                self.assertEqual(2, len(self.observed_calls()))

    def test_each_sdk_process_failure_blocks_even_with_valid_looking_output(self):
        for index, command in enumerate(self.state):
            with self.subTest(command=command):
                self.state[command].update(status=23, stderr='SDK failure\n')
                result = self.product()
                self.assertNotEqual(0, result.returncode)
                self.assertIn('SDK failure', result.stderr)
                self.assertIn('failed (23)', result.stderr)
                self.assertEqual(index + 1, len(self.observed_calls()))
                del self.state[command]['status']
                del self.state[command]['stderr']

    def test_missing_sdk_tool_fails(self):
        (self.sdk / 'apksigner').unlink()
        self.assertNotEqual(0, self.product().returncode)
        self.assertEqual([], self.observed_calls())

    def test_package_code_and_name_must_match_on_first_badging_line(self):
        good = self.state['dump badging']['stdout']
        for output in ('', 'not package data', 'warning\n' + good,
                       good.replace(PACKAGE, PACKAGE + '.other'),
                       good.replace("'42'", "'43'"), good.replace("'1.2'", "'1.3'"),
                       good.replace("'42'", '42')):
            with self.subTest(output=output):
                self.state['dump badging']['stdout'] = output
                result = self.product()
                self.assertNotEqual(0, result.returncode)
                self.assertIn('Unexpected package/version', result.stderr)

    def test_version_markers_are_ordered_with_unrelated_sdk_fields_allowed(self):
        self.state['dump badging']['stdout'] = (
            f"package: name='{PACKAGE}' platformBuildVersionName='17' "
            "versionCode='42' versionName='1.2' compileSdkVersion='37'\nother output\n")
        self.assertEqual(0, self.product().returncode)
        self.state['dump badging']['stdout'] = (
            f"package: name='{PACKAGE}' versionName='1.2' versionCode='42'\n")
        self.assertNotEqual(0, self.product().returncode)

    def test_source_version_must_be_numerically_older_than_candidate(self):
        for candidate, valid in (('43', True), ('100', True), ('42', False), ('9', False)):
            with self.subTest(candidate=candidate):
                result = self.product('--older-than', candidate)
                self.assertEqual(valid, result.returncode == 0, result.stderr)
        self.state['dump badging']['stdout'] = self.state['dump badging']['stdout'].replace(
            "versionName='1.2'", "versionName='1.2' versionCode='41'")
        self.assertNotEqual(0, self.product('--older-than', '43').returncode)

    def test_incomplete_expectations_fail_before_running_sdk_tools(self):
        for arguments in (('--version-code', '42'), ('--version-name', '1.2'),
                          ('--version-code', '42', '--version-name', '1.2'),
                          ('--older-than', '43')):
            with self.subTest(arguments=arguments):
                self.assertNotEqual(0, self.verify(*arguments).returncode)
                self.assertEqual([], self.observed_calls())


if __name__ == '__main__':
    unittest.main()
