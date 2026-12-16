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


if __name__ == "__main__":
    try:
        sys.exit(run_native_instrumentation(os.environ.get("INSTRUMENTATION_API_LEVEL", "")))
    except (OSError, ValueError, subprocess.SubprocessError) as error:
        print(f"Native CI clock: {error}", file=sys.stderr)
        sys.exit(1)
