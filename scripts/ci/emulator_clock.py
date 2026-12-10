"""Scoped wall-clock fixtures for the explicitly selected, isolated CI emulator."""

from contextlib import contextmanager, ExitStack
from datetime import date, datetime, time, timezone
from math import ceil
import re
import subprocess
from time import monotonic


def adb_command(serial: str, *arguments: str, read: bool = False, timeout: int = 30) -> str:
    result = subprocess.run(["adb", "-s", serial, *arguments], check=True, timeout=timeout,
                            text=True, capture_output=read)
    return result.stdout.strip() if read else ""


class EmulatorClock:
    def __init__(self, serial: str):
        self.serial = serial

    def adb(self, *arguments: str, read: bool = False, timeout: int = 30) -> str:
        return adb_command(self.serial, *arguments, read=read, timeout=timeout)

    def epoch(self) -> int:
        return int(self.adb("shell", "date", "-u", "+%s", read=True))

    def today_utc(self) -> date:
        return datetime.fromtimestamp(self.epoch(), timezone.utc).date()

    def verify_day(self, expected: date, *, not_before: int | None = None) -> None:
        observed = self.adb("shell", "date", "+%F%z", read=True)
        midnight = int(datetime.combine(expected, time(), tzinfo=timezone.utc).timestamp())
        epoch = self.epoch()
        if observed != f"{expected}+0000" or not midnight <= epoch < midnight + 86400:
            raise ValueError(f"Clock fixture requires {expected} in UTC, emulator reports {observed} ({epoch})")
        if not_before is not None and epoch < not_before:
            raise ValueError("Emulator clock moved before the fixture start")

    def set_noon(self, day: date) -> int:
        noon = int(datetime.combine(day, time(12), tzinfo=timezone.utc).timestamp())
        started = monotonic()
        # Positional SET also works on older Toybox versions without the -s alias.
        self.adb("shell", "date", "-u", f"@{noon}")
        self.verify_day(day, not_before=noon)
        # A successful shell exit alone does not prove that the wall clock changed.
        observed = self.epoch()
        if observed > noon + ceil(monotonic() - started) + 1:
            raise ValueError(f"Emulator did not start at UTC noon: {observed}")
        return noon


@contextmanager
def isolated_emulator_clock(expected_sdk: str):
    if expected_sdk not in {"26", "35", "37"}:
        raise ValueError("Clock fixture is limited to the selected native CI API levels")
    serial = subprocess.check_output(["adb", "get-serialno"], text=True, timeout=30).strip()
    if not re.fullmatch(r"emulator-\d+", serial):
        raise ValueError("Clock fixture requires an isolated emulator")
    clock = EmulatorClock(serial)
    if clock.adb("shell", "getprop", "ro.kernel.qemu", read=True) != "1":
        raise ValueError("Clock fixture requires a verified Android emulator")
    actual_sdk = clock.adb("shell", "getprop", "ro.build.version.sdk", read=True)
    if actual_sdk != expected_sdk:
        raise ValueError(f"Clock fixture requires API {expected_sdk}, emulator reports {actual_sdk}")

    def restore_setting(key: str, value: str) -> None:
        if value == "null":
            clock.adb("shell", "settings", "delete", "global", key)
        else:
            clock.adb("shell", "settings", "put", "global", key, value)

    def restore_clock(original_epoch: int, started: float) -> None:
        clock.adb("shell", "date", "-u", f"@{original_epoch + int(monotonic() - started)}")

    initial_uid = clock.adb("shell", "id", "-u", read=True)

    def unroot() -> None:
        # Like root, unroot may close the transport during a successful restart.
        # Reconnect and prove restoration of the original UID even on exit 0.
        unroot_error = None
        try:
            clock.adb("unroot")
        except subprocess.CalledProcessError as error:
            unroot_error = error
        clock.adb("wait-for-device")
        if clock.adb("shell", "id", "-u", read=True) != initial_uid:
            raise ValueError("The CI emulator did not restore its original shell UID") from unroot_error

    with ExitStack() as cleanup:
        if initial_uid != "0":
            # adbd can close the transport while restarting as root, even though
            # the request actually succeeded. Require the reconnected UID proof,
            # never treat a nonzero root command as success by itself.
            root_error = None
            try:
                clock.adb("root")
            except subprocess.CalledProcessError as error:
                root_error = error
            cleanup.callback(unroot)
            clock.adb("wait-for-device")
            if clock.adb("shell", "id", "-u", read=True) != "0":
                raise ValueError("The CI emulator does not allow setting the clock") from root_error
        for setting in ("auto_time", "auto_time_zone"):
            initial = clock.adb("shell", "settings", "get", "global", setting, read=True)
            cleanup.callback(restore_setting, setting, initial)
            clock.adb("shell", "settings", "put", "global", setting, "0")
            if clock.adb("shell", "settings", "get", "global", setting, read=True) != "0":
                raise ValueError(f"Could not disable emulator {setting}")
        initial_epoch = clock.epoch()
        cleanup.callback(restore_clock, initial_epoch, monotonic())
        yield clock
