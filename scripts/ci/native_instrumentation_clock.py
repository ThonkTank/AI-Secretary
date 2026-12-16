#!/usr/bin/env python3
"""Start native CI interaction tests at UTC noon without changing local test invocations."""

import os
from pathlib import Path
import subprocess
import sys

from emulator_clock import isolated_emulator_clock


def run_native_instrumentation(api_level: str) -> int:
    expected_sdk = {"26": "26", "35": "35", "37": "37", "37.0": "37"}.get(api_level)
    if expected_sdk is None:
        raise ValueError("Native clock fixture requires an explicit selected CI API level")
    with isolated_emulator_clock(expected_sdk) as clock:
        day = clock.today_utc()
        noon = clock.set_noon(day)
        print(f"Native CI starts on {clock.serial}, API {expected_sdk}, {day} at UTC noon; clock keeps running", flush=True)
        runner = Path(__file__).with_name("run-instrumentation.sh")
        result = subprocess.run([str(runner)], check=False,
                                env={**os.environ, "ANDROID_SERIAL": clock.serial})
        try:
            clock.verify_day(day, not_before=noon)
        except ValueError as error:
            if result.returncode == 0:
                raise
            print(f"Native CI clock verification also failed: {error}", file=sys.stderr)
        return result.returncode


def measure_boot():
    import re
    import time
    package = "de.thonktank.autosecretary.test"
    helper = package + ".test"
    component = helper + "/de.thonktank.autosecretary.NormalDiagnosticRecoveryInstrumentation"
    base = "app/build/outputs/apk/"
    samples = []

    def sample(clock, phase):
        clock.adb("shell", "am", "force-stop", package)
        output = clock.adb("shell", "am", "instrument", "-w", "-r", "-e", "bootProbe", "523",
                           component, read=True, timeout=100)
        print(phase, output, flush=True)
        match = re.search(r"BOOT523 (\d+) (\d+) (\d+) (\d+) (\d+) (\d+) ([0-9a-f-]+)", output)
        if not match:
            raise ValueError("No app evidence for " + phase)
        uid, pid, version, count, recreated, wall = map(int, match.groups()[:6])
        boot = clock.adb("shell", "cat", "/proc/sys/kernel/random/boot_id", read=True)
        print(phase, "kernel boot", boot, flush=True)
        if count != recreated or not boot:
            raise ValueError("Recreation/boot identity invalid")
        samples.append((uid, pid, version, count, wall, match[7], boot))

    with isolated_emulator_clock("37") as clock:
        serial = clock.serial
        if clock.adb("shell", "pm", "list", "packages", package, read=True):
            raise ValueError("Expected fresh isolated emulator")
        for apk in ("build/boot523-v1.apk", base + "androidTest/instrumentation/app-instrumentation-androidTest.apk"):
            clock.adb("install", "-t", apk, timeout=180)
        sample(clock, "cold")
        sample(clock, "restart")
        clock.adb("shell", "date", "-u", "@" + str(clock.epoch() + 3600))
        sample(clock, "wall")
        clock.adb("install", "-r", "-t", base + "instrumentation/app-instrumentation.apk", timeout=180)
        sample(clock, "upgrade")

    # Clock, automatic time settings and adbd restored before the real restart.
    clock.adb("reboot")
    time.sleep(8)
    clock.adb("wait-for-device", timeout=180)
    for _ in range(90):
        if clock.adb("shell", "getprop", "sys.boot_completed", read=True) == "1":
            break
        time.sleep(2)
    else:
        raise ValueError("No completed reboot")
    with isolated_emulator_clock("37") as clock:
        if clock.serial != serial:
            raise ValueError("Emulator changed")
        clock.adb("shell", "wm", "dismiss-keyguard")
        sample(clock, "reboot")
        for name in (helper, package):
            clock.adb("uninstall", name, timeout=90)
    uid, pid, version, count, wall, token, boot = samples[0]
    if (any(s[0] != uid or s[5] != token for s in samples)
            or samples[1][1] == pid or [s[2] for s in samples] != [1, 1, 1, 2, 2]
            or samples[2][4] - samples[1][4] < 3500000
            or any(s[3] != count or s[6] != boot for s in samples[:-1])
            or samples[-1][6] == boot or samples[-1][3] == count):
        raise ValueError("Boot evidence incomplete or contradictory")
    print("BOOT523 verified", flush=True)


if __name__ == "__main__":
    try:
        if os.environ.get("GITHUB_ACTIONS") == "true" and os.environ.get("INSTRUMENTATION_API_LEVEL") == "37.0":
            measure_boot()
        sys.exit(run_native_instrumentation(os.environ.get("INSTRUMENTATION_API_LEVEL", "")))
    except (OSError, ValueError, subprocess.SubprocessError) as error:
        print(f"Native CI clock: {error}", file=sys.stderr)
        sys.exit(1)
