#!/usr/bin/env python3
"""Run both renderer orders on one device and retain source, APKs, metrics and traces."""

import argparse
from datetime import datetime, timezone
import json
import os
from pathlib import Path
import shutil
import subprocess
import sys
import xml.etree.ElementTree as ET

from compare_task_card import CLASS, ORDERS, SCENARIOS, TARGET, require, sha256, write_comparison

ROOT = Path(__file__).resolve().parents[2]
MODULE = ROOT / "card-benchmark"


def capture(*command):
    return subprocess.check_output(command, cwd=ROOT, text=True).strip()


def run_logged(command, destination, env):
    print("Running: " + " ".join(command), flush=True)
    with destination.open("w") as log:
        process = subprocess.Popen(command, cwd=ROOT, env=env, text=True,
                                   stdout=subprocess.PIPE, stderr=subprocess.STDOUT)
        for line in process.stdout:
            print(line, end="", flush=True)
            log.write(line)
        if process.wait() != 0:
            raise RuntimeError(f"Command failed; see {destination}")


def apk_paths():
    result = {}
    for module, name in (("app", "target.apk"), ("card-benchmark", "driver.apk")):
        matches = [p for p in (ROOT / module / "build/outputs/apk").rglob("*.apk")
                   if "cardbenchmark" in [part.lower() for part in p.parts]]
        if len(matches) != 1:
            raise RuntimeError(f"Expected one cardBenchmark APK for {module}, found {matches}")
        result[name] = matches[0]
    return result


def verify_apks(apks):
    """Check the packaged manifests before starting the first instrumentation pair."""
    analyzer = shutil.which("apkanalyzer")
    if not analyzer:
        sdk = os.getenv("ANDROID_HOME") or os.getenv("ANDROID_SDK_ROOT")
        if not sdk:
            raise RuntimeError("Set ANDROID_HOME or put apkanalyzer on PATH")
        analyzer = Path(sdk) / "cmdline-tools/latest/bin/apkanalyzer"

    def manifest(name):
        try:
            return ET.fromstring(capture(analyzer, "manifest", "print", apks[name]))
        except ET.ParseError as error:
            raise ValueError(f"Invalid manifest for {name}") from error

    android = "{http://schemas.android.com/apk/res/android}"
    require(manifest("target.apk").get("package") == TARGET, "Wrong target APK package")
    driver = manifest("driver.apk")
    package = CLASS.rsplit(".", 1)[0]
    require(driver.get("package") == package, "Wrong driver APK package")
    require([entry.get(android + "targetPackage") for entry in driver.findall("instrumentation")]
            == [package], "Expected self-instrumenting benchmark driver")
    require(TARGET in {entry.get(android + "name") for entry in driver.findall("queries/package")},
            "Missing target in driver APK queries")


def save_metadata(destination, metadata):
    # Keep cancellation evidence readable even if CI terminates a long instrumentation command.
    temporary = destination / "run.json.tmp"
    temporary.write_text(json.dumps(metadata, indent=2) + "\n")
    temporary.replace(destination / "run.json")


def measure_pair(block, scenario, metadata, env):
    # Keep both renderers together but limit each ADB transfer to one scenario's traces.
    command = ["./gradlew", ":card-benchmark:connectedCheck",
               f"-Pandroid.testInstrumentationRunnerArguments.class={CLASS}",
               f"-Pandroid.testInstrumentationRunnerArguments.rendererOrder={block.name}",
               f"-Pandroid.testInstrumentationRunnerArguments.cardBenchmarkScenario={scenario}"]
    if metadata["emulatorExploration"]:
        command += ["-Pandroid.testInstrumentationRunnerArguments.androidx.benchmark.suppressErrors=EMULATOR",
                    "-Pandroid.testInstrumentationRunnerArguments.cardBenchmarkEmulatorExploration=true"]
    metadata["commands"].append(command)
    save_metadata(block.parent, metadata)
    generated = MODULE / "build/outputs/connected_android_test_additional_output"
    results = MODULE / "build/outputs/androidTest-results/connected"
    # Never attribute stale Gradle output to a later scenario if a build fails before startup.
    for path in (generated, results):
        if path.exists():
            shutil.rmtree(path)
    try:
        run_logged(command, block / f"{scenario}.log", env)
    finally:
        for path, group in ((generated, "metrics"), (results, "test-results")):
            if path.exists():
                shutil.move(path, block / group / scenario)
    for apk in metadata["apks"]:
        if sha256(ROOT / apk["sourcePath"]) != apk["sha256"]:
            raise RuntimeError("APK changed during measurement; comparison is invalid")


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--output", type=Path, default=ROOT / "build/reports/card-benchmark" /
                        datetime.now(timezone.utc).strftime("%Y%m%dT%H%M%SZ"))
    parser.add_argument("--emulator-exploration", action="store_true",
                        help="Opt in to EMULATOR suppression; all results remain exploratory")
    args = parser.parse_args()
    destination = args.output.resolve()
    metadata = {"schemaVersion": 1, "status": "running", "orders": list(ORDERS),
                "targetPackage": TARGET, "compilationMode": "Full",
                "emulatorExploration": args.emulator_exploration, "commands": [],
                "startedUtc": datetime.now(timezone.utc).isoformat()}
    created = False
    try:
        if capture("git", "status", "--porcelain", "--untracked-files=normal"):
            raise RuntimeError("Commit the complete benchmark candidate first; evidence requires a clean tree")
        devices = [line.split()[0] for line in capture("adb", "devices").splitlines()[1:]
                   if line.endswith("\tdevice")]
        if len(devices) != 1:
            raise RuntimeError("Connect exactly one authorized device for the comparison")
        serial = devices[0]
        adb = ["adb", "-s", serial]
        prop = lambda name: capture(*adb, "shell", "getprop", name)
        emulator = prop("ro.kernel.qemu") == "1"
        if emulator and not args.emulator_exploration:
            raise RuntimeError("Emulator detected: use --emulator-exploration for an exploratory run")
        destination.mkdir(parents=True, exist_ok=False)
        created = True
        metadata["sourceCommit"] = capture("git", "rev-parse", "HEAD")
        metadata["sourceTree"] = capture("git", "rev-parse", "HEAD^{tree}")
        metadata["device"] = {
            "serial": serial, "model": prop("ro.product.model"), "sdk": int(prop("ro.build.version.sdk")),
            "fingerprint": prop("ro.build.fingerprint"), "hardware": prop("ro.hardware"),
            "emulator": emulator, "size": capture(*adb, "shell", "wm", "size"),
            "density": capture(*adb, "shell", "wm", "density"),
            "fontScale": capture(*adb, "shell", "settings", "get", "system", "font_scale"),
            "animationScales": {name: capture(*adb, "shell", "settings", "get", "global", name)
                                for name in ("window_animation_scale", "transition_animation_scale",
                                             "animator_duration_scale")},
        }
        capture("git", "archive", "--format=tar.gz", f"--output={destination / 'source.tar.gz'}", "HEAD")
        metadata["sourceArchiveSha256"] = sha256(destination / "source.tar.gz")
        env = {**os.environ, "ANDROID_SERIAL": serial}
        build = ["./gradlew", ":app:assembleCardBenchmark", ":card-benchmark:assembleCardBenchmark"]
        metadata["commands"].append(build)
        save_metadata(destination, metadata)
        run_logged(build, destination / "build.log", env)
        apks = apk_paths()
        verify_apks(apks)
        (destination / "apks").mkdir()
        metadata["apks"] = []
        for name, path in apks.items():
            shutil.copy2(path, destination / "apks" / name)
            metadata["apks"].append({"name": name, "sourcePath": str(path.relative_to(ROOT)),
                                     "sha256": sha256(path)})
        mapping = ROOT / "app/build/outputs/mapping/cardBenchmark/mapping.txt"
        shutil.copy2(mapping, destination / "r8-mapping.txt")
        metadata["r8MappingSha256"] = sha256(mapping)
        for order in ORDERS:
            block = destination / order
            block.mkdir()
            (block / "metrics").mkdir()
            (block / "test-results").mkdir()
            (block / "battery-before.txt").write_text(capture(*adb, "shell", "dumpsys", "battery") + "\n")
            for scenario in SCENARIOS:
                measure_pair(block, scenario, metadata, env)
            (block / "battery-after.txt").write_text(capture(*adb, "shell", "dumpsys", "battery") + "\n")
        if capture("git", "rev-parse", "HEAD") != metadata["sourceCommit"] or capture(
                "git", "status", "--porcelain", "--untracked-files=normal"):
            raise RuntimeError("Source changed during measurement")
        metadata["status"] = "complete"
        metadata["finishedUtc"] = datetime.now(timezone.utc).isoformat()
        save_metadata(destination, metadata)
        write_comparison(destination)
        print(f"Evidence retained: {destination}")
        print("Physical-device and visual/functional review remain required for a migration decision.")
        return 0
    except (OSError, ValueError, RuntimeError, subprocess.SubprocessError) as error:
        if created:
            metadata["status"] = "failed"
            metadata["error"] = str(error)
            save_metadata(destination, metadata)
        print(f"Benchmark not completed: {error}", file=sys.stderr)
        return 1


if __name__ == "__main__":
    sys.exit(main())
