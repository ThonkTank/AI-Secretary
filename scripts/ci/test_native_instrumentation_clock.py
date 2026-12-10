from datetime import datetime, timezone
from pathlib import Path
import unittest
import subprocess

import native_instrumentation_clock
from test_current_upgrade_clock import EmulatorClockFixture


class NativeInstrumentationClockTest(EmulatorClockFixture, unittest.TestCase):
    def test_midnight_start_moves_to_noon_clock_runs_and_state_is_restored(self):
        self.sdk = "26"
        self.assertEqual(0, native_instrumentation_clock.run_native_instrumentation("26"))
        noon = int(datetime(2026, 12, 6, 12, tzinfo=timezone.utc).timestamp())
        set_times = [c.args[-1] for c in self.adb.call_args_list
                     if c.args[1:4] == ("shell", "date", "-u") and c.args[-1].startswith("@")]
        self.assertEqual([f"@{noon}", f"@{self.original_epoch + 16}"], set_times)
        command, = self.runner.call_args.args
        self.assertEqual("run-instrumentation.sh", Path(command[0]).name)
        self.assertFalse(self.runner.call_args.kwargs["check"])
        self.assertEqual("emulator-5554", self.runner.call_args.kwargs["env"]["ANDROID_SERIAL"])
        self.assert_clock_restored()

    def test_test_failure_exit_code_survives_cleanup(self):
        self.runner_code = 23
        self.assertEqual(23, native_instrumentation_clock.run_native_instrumentation("35"))
        self.assert_clock_restored()

    def test_day_escape_fails_an_otherwise_successful_run_and_restores(self):
        self.advance_day_during_run = True
        with self.assertRaisesRegex(ValueError, "Clock fixture requires"):
            native_instrumentation_clock.run_native_instrumentation("35")
        self.assert_clock_restored()

    def test_ignored_noon_change_is_rejected_before_tests(self):
        self.ignore_clock_set = True
        with self.assertRaisesRegex(ValueError, "did not start at UTC noon"):
            native_instrumentation_clock.run_native_instrumentation("35")
        self.runner.assert_not_called()
        self.assert_clock_restored(elapsed=0)

    def test_guard_rejects_physical_device_false_emulator_and_mismatched_sdk(self):
        for serial, qemu, sdk in (("physical-device", "0", "35"),
                                 ("emulator-5554", "0", "35"),
                                 ("emulator-5554", "1", "26")):
            with self.subTest(serial=serial, qemu=qemu, sdk=sdk):
                self.serial, self.qemu, self.sdk = serial, qemu, sdk
                self.adb.reset_mock()
                with self.assertRaises(ValueError):
                    native_instrumentation_clock.run_native_instrumentation("35")
                self.assert_no_device_mutation()

    def test_preview_alias_matches_api37_and_keeps_existing_root_state(self):
        self.sdk, self.rooted = "37", True
        self.assertEqual(0, native_instrumentation_clock.run_native_instrumentation("37.0"))
        self.assertTrue(self.rooted)
        self.assertFalse([c for c in self.adb.call_args_list if c.args[1] in ("root", "unroot")])
        self.assertEqual(self.original_epoch + 16, self.epoch())
        self.assertEqual({"auto_time": "1", "auto_time_zone": "null"}, self.settings)

    def test_root_transport_closure_is_accepted_only_after_reconnected_uid_proof(self):
        self.sdk = "37"
        def reconnect(serial, *arguments, **kwargs):
            result = self.emulator_command(serial, *arguments, **kwargs)
            if arguments == ("root",):
                raise subprocess.CalledProcessError(1, ["adb", "root"], stderr="closed")
            return result
        self.adb.side_effect = reconnect
        self.assertEqual(0, native_instrumentation_clock.run_native_instrumentation("37.0"))
        self.assert_clock_restored()

    def test_failed_root_without_uid_proof_never_mutates_clock_or_runs_tests(self):
        self.sdk = "37"
        def denied(serial, *arguments, **kwargs):
            if arguments == ("root",):
                raise subprocess.CalledProcessError(1, ["adb", "root"], stderr="closed")
            return self.emulator_command(serial, *arguments, **kwargs)
        self.adb.side_effect = denied
        with self.assertRaisesRegex(ValueError, "does not allow setting the clock"):
            native_instrumentation_clock.run_native_instrumentation("37.0")
        self.runner.assert_not_called()
        self.assertFalse(any(c.args[1:4] in (("shell", "settings", "put"), ("shell", "date", "-u"))
                             and len(c.args) > 4 and c.args[-1].startswith("@")
                             for c in self.adb.call_args_list))
        self.assertFalse(self.rooted)

    def test_unroot_transport_closure_is_accepted_only_after_reconnected_uid_proof(self):
        self.sdk = "37"

        def reconnect(serial, *arguments, **kwargs):
            result = self.emulator_command(serial, *arguments, **kwargs)
            if arguments == ("unroot",):
                raise subprocess.CalledProcessError(1, ["adb", "unroot"], stderr="closed")
            return result

        self.adb.side_effect = reconnect
        self.assertEqual(0, native_instrumentation_clock.run_native_instrumentation("37.0"))
        self.assert_clock_restored()

    def test_unroot_requires_uid_restoration_even_if_command_succeeds(self):
        self.sdk = "37"
        for exit_error in (False, True):
            with self.subTest(exit_error=exit_error):
                self.rooted = False

                def denied(serial, *arguments, **kwargs):
                    if arguments == ("unroot",):
                        if exit_error:
                            raise subprocess.CalledProcessError(1, ["adb", "unroot"], stderr="closed")
                        return ""
                    return self.emulator_command(serial, *arguments, **kwargs)

                self.adb.side_effect = denied
                with self.assertRaisesRegex(ValueError, "did not restore its original shell UID"):
                    native_instrumentation_clock.run_native_instrumentation("37.0")
                self.assertTrue(self.rooted)
                self.assertEqual({"auto_time": "1", "auto_time_zone": "null"}, self.settings)

    def test_missing_selected_ci_lane_is_rejected_before_any_adb_call(self):
        with self.assertRaisesRegex(ValueError, "explicit selected CI API"):
            native_instrumentation_clock.run_native_instrumentation("")
        self.adb.assert_not_called()
        self.runner.assert_not_called()
