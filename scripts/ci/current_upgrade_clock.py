#!/usr/bin/env python3
"""Run the current signed upgrade with the API 35 emulator on the pinned fixture day."""

from contextlib import ExitStack
from datetime import date, datetime, time, timedelta, timezone
import json
import os
from pathlib import Path
import re
import subprocess
import sys
from time import monotonic


def fixture_day(path: Path) -> date:
    fixture = json.loads(path.read_text(encoding="utf-8"))
    if fixture["id"] not in {"current-production", "baseline-production"} or fixture["kind"] != "current-smoke":
        raise ValueError("The current upgrade requires its pinned production fixture")
    days = {row["displayOn"] for entry in fixture["seed"]
            if entry["table"] == "today_placements" for row in entry["rows"]}
    if len(days) != 1:
        raise ValueError("The pinned fixture must specify one Today placement day")
    return date.fromisoformat(days.pop())


def adb_command(serial: str, *arguments: str, read: bool = False, timeout: int = 30) -> str:
    result = subprocess.run(["adb", "-s", serial, *arguments], check=True, timeout=timeout,
                            text=True, capture_output=read)
    return result.stdout.strip() if read else ""


def run_current_upgrade(day: date, upgrade_arguments: list[str], fixture_id: str = "current-production") -> None:
    serial = subprocess.check_output(["adb", "get-serialno"], text=True, timeout=30).strip()
    if not re.fullmatch(r"emulator-\d+", serial):
        raise ValueError("The current upgrade clock requires an isolated emulator")

    def adb(*arguments: str, read: bool = False) -> str:
        return adb_command(serial, *arguments, read=read)

    def verify_day(expected: date) -> None:
        observed = adb("shell", "date", "+%F%z", read=True)
        if observed != f"{expected}+0000":
            raise ValueError(f"Current upgrade requires {expected} in UTC, emulator reports {observed}")

    def restore_setting(key: str, value: str) -> None:
        if value == "null":
            adb("shell", "settings", "delete", "global", key)
        else:
            adb("shell", "settings", "put", "global", key, value)

    def restore_clock(original_epoch: int, started: float) -> None:
        elapsed = int(monotonic() - started)
        adb("shell", "date", "-u", "-s", f"@{original_epoch + elapsed}")

    def unroot() -> None:
        adb("unroot")
        adb("wait-for-device")

    if adb("shell", "getprop", "ro.build.version.sdk", read=True) != "35":
        raise ValueError("Only the API 35 current-upgrade emulator may change its clock")
    with ExitStack() as cleanup:
        if adb("shell", "id", "-u", read=True) != "0":
            adb("root")
            cleanup.callback(unroot)
            adb("wait-for-device")
            if adb("shell", "id", "-u", read=True) != "0":
                raise ValueError("The current-upgrade emulator does not allow setting the clock")
        for setting in ("auto_time", "auto_time_zone"):
            initial = adb("shell", "settings", "get", "global", setting, read=True)
            cleanup.callback(restore_setting, setting, initial)
            adb("shell", "settings", "put", "global", setting, "0")
        initial_epoch = int(adb("shell", "date", "-u", "+%s", read=True))
        cleanup.callback(restore_clock, initial_epoch, monotonic())
        noon = datetime.combine(day, time(12), tzinfo=timezone.utc)
        adb("shell", "date", "-u", "-s", f"@{int(noon.timestamp())}")
        verify_day(day)
        print(f"Current signed upgrade starts on fixture day {day} (UTC)", flush=True)
        runner = Path(__file__).with_name("run-upgrade-test.sh")
        subprocess.run([str(runner), *upgrade_arguments, fixture_id], check=True,
                       env={**os.environ, "ANDROID_SERIAL": serial})
        verify_day(day)
        next_noon = noon + timedelta(days=1)
        adb("shell", "date", "-u", "-s", f"@{int(next_noon.timestamp())}")
        verify_day(next_noon.date())
        package = upgrade_arguments[3]
        for phase in ("resume", "retry"):
            adb("shell", "am", "force-stop", package)
            proof = adb_command(serial, "shell", "am", "instrument", "-w", "-r",
                                "-e", "upgradePhase", phase, "-e", "upgradeFixture", fixture_id,
                                f"{package}.test/{package}.UpgradeProbeInstrumentation", read=True, timeout=90)
            if "OK (1 probe)" not in proof:
                raise ValueError(f"Next-day {phase} failed: {proof}")
            print(f"Signed candidate passed next-day {phase}", flush=True)


if __name__ == "__main__":
    try:
        if len(sys.argv) != 7:
            raise ValueError("Usage: current_upgrade_clock.py FIXTURE SOURCE_APK "
                             "CANDIDATE_APK TEST_APK PACKAGE CANDIDATE_VERSION")
        path = Path(sys.argv[1])
        run_current_upgrade(fixture_day(path), sys.argv[2:], path.stem)
    except (OSError, KeyError, TypeError, ValueError, subprocess.SubprocessError) as error:
        print(f"Current signed upgrade: {error}", file=sys.stderr)
        sys.exit(1)
