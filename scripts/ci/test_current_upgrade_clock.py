from contextlib import ExitStack
from datetime import date, datetime, timezone
import json
from pathlib import Path
import subprocess
import tempfile
import unittest
from unittest.mock import call, patch

import current_upgrade_clock


class CurrentUpgradeClockTest(unittest.TestCase):
    day = date(2026, 11, 28)
    original_epoch = 1795910400
    runner_args = ["source.apk", "candidate.apk", "probe.apk", "org.example", "123"]

    def setUp(self):
        contexts = ExitStack()
        self.addCleanup(contexts.close)
        fixture_file = contexts.enter_context(tempfile.TemporaryDirectory())
        self.fixture = Path(fixture_file) / "current-production.json"
        self.fixture.write_text(json.dumps({
            "id": "current-production", "kind": "current-smoke",
            "seed": [{"table": "today_placements", "rows": [{"displayOn": str(self.day)}]}],
        }), encoding="utf-8")
        self.rooted = False
        self.failed_phase = None
        self.observed_days = iter(["2026-11-28+0000", "2026-11-28+0000", "2026-11-29+0000"])
        self.adb = contexts.enter_context(patch.object(
            current_upgrade_clock, "adb_command", side_effect=self.emulator_command))
        contexts.enter_context(patch.object(
            subprocess, "check_output", return_value="emulator-5554\n"))
        self.runner = contexts.enter_context(patch.object(subprocess, "run"))
        contexts.enter_context(patch.object(current_upgrade_clock, "monotonic", side_effect=[5, 21]))

    def emulator_command(self, serial, *arguments, read=False, timeout=30):
        self.assertEqual("emulator-5554", serial)
        if arguments == ("root",):
            self.rooted = True
        if arguments == ("unroot",):
            self.rooted = False
        if arguments[:3] == ("shell", "am", "instrument"):
            return "Process crashed." if self.failed_phase in arguments else "OK (1 probe)"
        if not read:
            return ""
        return {
            ("shell", "getprop", "ro.build.version.sdk"): lambda: "35",
            ("shell", "id", "-u"): lambda: "0" if self.rooted else "2000",
            ("shell", "settings", "get", "global", "auto_time"): lambda: "1",
            ("shell", "settings", "get", "global", "auto_time_zone"): lambda: "null",
            ("shell", "date", "-u", "+%s"): lambda: str(self.original_epoch),
            ("shell", "date", "+%F%z"): lambda: next(self.observed_days),
        }[arguments]()

    def test_current_upgrade_uses_the_pinned_day_and_restores_the_emulator(self):
        day = current_upgrade_clock.fixture_day(self.fixture)
        current_upgrade_clock.run_current_upgrade(day, self.runner_args)
        noon = int(datetime(2026, 11, 28, 12, tzinfo=timezone.utc).timestamp())
        self.adb.assert_any_call("emulator-5554", "shell", "date", "-u", "-s", f"@{noon}", read=False)
        self.assertEqual(3, self.adb.call_args_list.count(
            call("emulator-5554", "shell", "date", "+%F%z", read=True)))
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
        self.assert_clock_restored()

    def assert_clock_restored(self):
        self.assertEqual([
            call("emulator-5554", "shell", "date", "-u", "-s", f"@{self.original_epoch + 16}", read=False),
            call("emulator-5554", "shell", "settings", "delete", "global", "auto_time_zone", read=False),
            call("emulator-5554", "shell", "settings", "put", "global", "auto_time", "1", read=False),
            call("emulator-5554", "unroot", read=False),
            call("emulator-5554", "wait-for-device", read=False),
        ], self.adb.call_args_list[-5:])
        self.assertFalse(self.rooted)
