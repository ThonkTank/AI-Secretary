#!/usr/bin/env python3
"""Run the signed upgrade on the explicitly selected emulator and pinned fixture day."""

from datetime import date, timedelta
import json
import os
from pathlib import Path
import subprocess
import sys

from emulator_clock import isolated_emulator_clock


def fixture_day(path: Path) -> date:
    fixture = json.loads(path.read_text(encoding="utf-8"))
    if fixture["id"] not in {"current-production", "baseline-production"} or fixture["kind"] != "current-smoke":
        raise ValueError("The current upgrade requires its pinned production fixture")
    days = {row["displayOn"] for entry in fixture["seed"]
            if entry["table"] == "today_placements" for row in entry["rows"]}
    if len(days) != 1:
        raise ValueError("The pinned fixture must specify one Today placement day")
    return date.fromisoformat(days.pop())


def run_current_upgrade(day: date, upgrade_arguments: list[str], fixture_id: str = "current-production",
                        *, expected_api: str = "37.0") -> None:
    # API 35 is retained only for the signed transition. Never infer the
    # expected API from the connected device or relax the emulator boundary.
    supported = {"35": "35", "37.0": "37"}
    if expected_api not in supported:
        raise ValueError(f"Unsupported signed upgrade API: {expected_api}")
    with isolated_emulator_clock(supported[expected_api]) as clock:
        clock.set_noon(day)
        print(f"Current signed upgrade starts on API {expected_api}, fixture day {day} (UTC)", flush=True)
        runner = Path(__file__).with_name("run-upgrade-test.sh")
        subprocess.run([str(runner), *upgrade_arguments, fixture_id], check=True,
                       env={**os.environ, "ANDROID_SERIAL": clock.serial})
        clock.verify_day(day)
        clock.set_noon(day + timedelta(days=1))
        package = upgrade_arguments[3]
        for phase in ("resume", "retry"):
            clock.adb("shell", "am", "force-stop", package)
            proof = clock.adb("shell", "am", "instrument", "-w", "-r",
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
        run_current_upgrade(fixture_day(path), sys.argv[2:], path.stem,
                            expected_api=os.environ.get("UPGRADE_API_LEVEL", "37.0"))
    except (OSError, KeyError, TypeError, ValueError, subprocess.SubprocessError) as error:
        print(f"Current signed upgrade: {error}", file=sys.stderr)
        sys.exit(1)
