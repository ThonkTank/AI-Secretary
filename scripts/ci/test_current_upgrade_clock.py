from contextlib import ExitStack
from datetime import date, datetime, timezone
import json
from pathlib import Path
import subprocess
import tempfile
import unittest
from unittest.mock import call, patch

import current_upgrade_clock
import emulator_clock


class EmulatorClockFixture:
    original_epoch = int(datetime(2026, 12, 6, 23, 59, 59, tzinfo=timezone.utc).timestamp())

    def setUp(self):
        contexts = ExitStack()
        self.addCleanup(contexts.close)
        self.serial, self.sdk, self.qemu = "emulator-5554", "35", "1"
        self.rooted = False
        self.failed_phase = None
        self.observed_days = None
        self.ignore_clock_set = False
        self.advance_day_during_run = False
        self.elapsed = self.clock_set_at = 5
        self.device_epoch = self.original_epoch
        self.settings = {"auto_time": "1", "auto_time_zone": "null"}
        self.runner_code = 0
        self.adb = contexts.enter_context(patch.object(
            emulator_clock, "adb_command", side_effect=self.emulator_command))
        contexts.enter_context(patch.object(subprocess, "check_output",
                                           side_effect=lambda *a, **k: self.serial + "\n"))
        self.runner = contexts.enter_context(patch.object(
            subprocess, "run", side_effect=self.run_command))
        contexts.enter_context(patch.object(emulator_clock, "monotonic", side_effect=lambda: self.elapsed))

    def run_command(self, command, **kwargs):
        self.elapsed += 16
        if self.advance_day_during_run:
            self.device_epoch += 86400
        return subprocess.CompletedProcess(command, self.runner_code)

    def epoch(self):
        return self.device_epoch + self.elapsed - self.clock_set_at

    def emulator_command(self, serial, *arguments, read=False, timeout=30):
        self.assertEqual("emulator-5554", serial)
        if arguments == ("root",):
            self.rooted = True
        if arguments == ("unroot",):
            self.rooted = False
        if arguments[:3] == ("shell", "am", "instrument"):
            return "Process crashed." if self.failed_phase in arguments else "OK (1 probe)"
        if arguments[:4] == ("shell", "settings", "put", "global"):
            self.settings[arguments[4]] = arguments[5]
        if arguments[:4] == ("shell", "settings", "delete", "global"):
            self.settings[arguments[4]] = "null"
        if (arguments[:3] == ("shell", "date", "-u") and len(arguments) == 4
                and arguments[3].startswith("@") and not self.ignore_clock_set):
            self.device_epoch = int(arguments[3].removeprefix("@"))
            self.clock_set_at = self.elapsed
        if not read:
            return ""
        if arguments[:4] == ("shell", "settings", "get", "global"):
            return self.settings[arguments[4]]
        if arguments == ("shell", "date", "+%F%z"):
            if self.observed_days is not None:
                return next(self.observed_days)
            return datetime.fromtimestamp(self.epoch(), timezone.utc).strftime("%Y-%m-%d+0000")
        return {
            ("shell", "getprop", "ro.kernel.qemu"): self.qemu,
            ("shell", "getprop", "ro.build.version.sdk"): self.sdk,
            ("shell", "id", "-u"): "0" if self.rooted else "2000",
            ("shell", "date", "-u", "+%s"): str(self.epoch()),
        }[arguments]

    def assert_clock_restored(self, elapsed=16):
        self.assertEqual(self.original_epoch + elapsed, self.epoch())
        self.assertEqual({"auto_time": "1", "auto_time_zone": "null"}, self.settings)
        self.assertEqual([
            call("emulator-5554", "shell", "date", "-u", f"@{self.original_epoch + elapsed}", read=False, timeout=30),
            call("emulator-5554", "shell", "settings", "delete", "global", "auto_time_zone", read=False, timeout=30),
            call("emulator-5554", "shell", "settings", "put", "global", "auto_time", "1", read=False, timeout=30),
            call("emulator-5554", "unroot", read=False, timeout=30),
            call("emulator-5554", "wait-for-device", read=False, timeout=30),
        ], self.adb.call_args_list[-5:])
        self.assertFalse(self.rooted)

    def assert_no_device_mutation(self):
        self.assertFalse([c for c in self.adb.call_args_list if not c.kwargs["read"]])
        self.runner.assert_not_called()


class CurrentUpgradeClockTest(EmulatorClockFixture, unittest.TestCase):
    day = date(2026, 11, 28)
    runner_args = ["source.apk", "candidate.apk", "probe.apk", "org.example", "123"]

    def setUp(self):
        super().setUp()
        self.sdk = "37"
        temporary = tempfile.TemporaryDirectory()
        self.addCleanup(temporary.cleanup)
        self.fixture = Path(temporary.name) / "current-production.json"
        self.fixture.write_text(json.dumps({
            "id": "current-production", "kind": "current-smoke",
            "seed": [{"table": "today_placements", "rows": [{"displayOn": str(self.day)}]}],
        }), encoding="utf-8")

    def test_current_upgrade_uses_the_pinned_day_and_restores_the_emulator(self):
        day = current_upgrade_clock.fixture_day(self.fixture)
        current_upgrade_clock.run_current_upgrade(day, self.runner_args)
        noon = int(datetime(2026, 11, 28, 12, tzinfo=timezone.utc).timestamp())
        self.adb.assert_any_call("emulator-5554", "shell", "date", "-u", f"@{noon}", read=False, timeout=30)
        self.adb.assert_any_call("emulator-5554", "shell", "date", "-u", f"@{noon + 86400}", read=False, timeout=30)
        self.assertEqual(3, self.adb.call_args_list.count(
            call("emulator-5554", "shell", "date", "+%F%z", read=True, timeout=30)))
        phases = [c.args[c.args.index("upgradePhase") + 1] for c in self.adb.call_args_list
                  if "upgradePhase" in c.args]
        self.assertEqual(["resume", "retry"], phases)
        self.runner.assert_called_once()
        command, = self.runner.call_args.args
        self.assertEqual("run-upgrade-test.sh", Path(command[0]).name)
        self.assertEqual([*self.runner_args, "current-production"], command[1:])
        self.assertEqual("emulator-5554", self.runner.call_args.kwargs["env"]["ANDROID_SERIAL"])
        self.assert_clock_restored()

    def test_missing_retry_proof_fails_and_restores_clock(self):
        self.failed_phase = "retry"
        with self.assertRaisesRegex(ValueError, "Next-day retry failed"):
            current_upgrade_clock.run_current_upgrade(self.day, self.runner_args)
        self.assert_clock_restored()

    def test_a_guest_that_still_reports_the_next_day_blocks_the_upgrade(self):
        self.observed_days = iter(["2026-11-29+0000"])
        with self.assertRaisesRegex(ValueError, "emulator reports 2026-11-29"):
            current_upgrade_clock.run_current_upgrade(self.day, self.runner_args)
        self.runner.assert_not_called()
        self.assert_clock_restored(elapsed=0)

    def test_upgrade_api37_boundary_remains_before_any_mutation(self):
        self.sdk = "35"
        with self.assertRaisesRegex(ValueError, "API 37"):
            current_upgrade_clock.run_current_upgrade(self.day, self.runner_args)
        self.assert_no_device_mutation()

    def test_transition_api35_preserves_the_same_signed_and_next_day_probes(self):
        self.sdk = "35"
        current_upgrade_clock.run_current_upgrade(self.day, self.runner_args, expected_api="35")
        command, = self.runner.call_args.args
        self.assertEqual([*self.runner_args, "current-production"], command[1:])
        self.assertEqual(["resume", "retry"], [
            c.args[c.args.index("upgradePhase") + 1] for c in self.adb.call_args_list
            if "upgradePhase" in c.args])
        self.assert_clock_restored()

    def test_transition_api35_cannot_be_substituted_by_api37(self):
        with self.assertRaisesRegex(ValueError, "API 35"):
            current_upgrade_clock.run_current_upgrade(self.day, self.runner_args, expected_api="35")
        self.assert_no_device_mutation()

    def test_other_upgrade_apis_are_rejected_before_device_access(self):
        with self.assertRaisesRegex(ValueError, "Unsupported signed upgrade API"):
            current_upgrade_clock.run_current_upgrade(self.day, self.runner_args, expected_api="26")
        self.adb.assert_not_called()
        self.runner.assert_not_called()

    def test_upgrade_still_requires_the_pinned_fixture(self):
        self.fixture.write_text(json.dumps({"id": "editor-test", "kind": "current-smoke"}))
        with self.assertRaisesRegex(ValueError, "pinned production fixture"):
            current_upgrade_clock.fixture_day(self.fixture)
        self.assert_no_device_mutation()
