#!/usr/bin/env python3
"""Temporary, bounded Task Output Cache experiment; never publishes or runs tests.

Every build starts with a new export of the same product tree at the same absolute
path. This deliberately matches GitHub's stable checkout path: Room's processor
receives an absolute schemaLocation. Dependency/toolchain caches remain warm;
the two task-output seeds are isolated and their consumers cannot write to them.
Network cache transfer is outside this single-runner experiment.
"""
from __future__ import annotations

import argparse
from datetime import datetime, timezone
import hashlib
import json
import os
from pathlib import Path
import re
import shutil
import signal
import statistics
import subprocess
import sys
import tarfile
import time
import zipfile


NORMAL_TASKS = [":app:assembleInstrumentation", ":app:assembleInstrumentationAndroidTest"]
PACKAGE_TASKS = [":app:assembleRelease", ":app:assembleInstrumentationAndroidTest"]
APKS = {
    "app": "app/build/outputs/apk/instrumentation/app-instrumentation.apk",
    "tests": "app/build/outputs/apk/androidTest/instrumentation/app-instrumentation-androidTest.apk",
    "release": "app/build/outputs/apk/release/app-release-unsigned.apk",
}
SIGNING_VARIABLES = (
    "SIGNING_STORE_FILE", "SIGNING_STORE_PASSWORD", "SIGNING_KEY_ALIAS", "SIGNING_KEY_PASSWORD",
    "ORG_GRADLE_PROJECT_assistantRuntimeDirectory", "ORG_GRADLE_PROJECT_upgradeProbeRunner",
    "ORG_GRADLE_PROJECT_currentUpgradeSmokeAssets", "ORG_GRADLE_PROJECT_versionCode",
    "ORG_GRADLE_PROJECT_versionName", "ORG_GRADLE_PROJECT_requireReleaseSigning",
)
INIT_SCRIPT = """// Temporary probe configuration, identical in every measured build.
gradle.settingsEvaluated { settings ->
    if (settings.buildCache.remote != null) {
        throw new GradleException("Probe requires the repository's local-only cache topology")
    }
    settings.buildCache {
        local {
            directory = new File(System.getenv("BUILD_CACHE_PROBE_DIRECTORY"))
            enabled = true
            push = System.getenv("BUILD_CACHE_PROBE_PUSH") == "true"
        }
    }
}
"""


def now():
    return datetime.now(timezone.utc).isoformat()


def digest(path):
    with path.open("rb") as stream:
        return hashlib.file_digest(stream, "sha256").hexdigest()


def save_json(path, value):
    temporary = path.with_suffix(path.suffix + ".tmp")
    temporary.write_text(json.dumps(value, indent=2, sort_keys=True) + "\n")
    temporary.replace(path)


def git(source, *arguments):
    return subprocess.check_output(["git", "-C", str(source), *arguments], text=True).strip()


def cache_inventory(path):
    entries = {}
    if path.exists():
        for item in sorted(path.rglob("*")):
            # Gradle's access journals and locks can change on a read. Cache-entry
            # bytes must not; include only content-addressed output entries.
            if item.is_file() and re.fullmatch(r"[0-9a-f]{32,64}", item.name):
                entries[item.relative_to(path).as_posix()] = {
                    "bytes": item.stat().st_size, "sha256": digest(item),
                }
    return {"entries": entries, "entry_count": len(entries),
            "entry_bytes": sum(value["bytes"] for value in entries.values())}


def apk_evidence(path):
    with zipfile.ZipFile(path) as archive:
        names = archive.namelist()
        if len(names) != len(set(names)):
            raise ValueError(f"APK has duplicate ZIP entries: {path.name}")
        payload = {}
        for name in sorted(names):
            info = archive.getinfo(name)
            if info.is_dir():
                continue
            with archive.open(name) as stream:
                payload[name] = {"bytes": info.file_size,
                                 "sha256": hashlib.file_digest(stream, "sha256").hexdigest()}
    return {"bytes": path.stat().st_size, "sha256": digest(path), "payload": payload}


def equivalent(first, second):
    return {
        "apk_bytes_equal": all(first["apks"][kind]["sha256"] == second["apks"][kind]["sha256"]
                               for kind in ("app", "tests")),
        "apk_payload_equal": all(first["apks"][kind]["payload"] == second["apks"][kind]["payload"]
                                 for kind in ("app", "tests")),
    }


class Probe:
    def __init__(self, args):
        self.args = args
        self.source = args.source.resolve()
        self.output = args.output.resolve()
        if self.output.exists():
            raise ValueError("Output must be a new directory; previous evidence is never overwritten")
        if self.source == self.output or self.source in self.output.parents:
            raise ValueError("Probe output must be outside the source checkout")
        if not (args.smoke_assets / "current-production.json").is_file():
            raise ValueError("Real prepared current-production smoke assets are required")
        self.output.mkdir(parents=True)
        self.evidence = self.output / "evidence"
        self.evidence.mkdir()
        self.workspace = self.output / "workspace"
        self.runtime = self.output / "runtime"
        self.runtime.mkdir()
        self.init = self.output / "probe-build-cache.init.gradle"
        self.init.write_text(INIT_SCRIPT)
        shutil.copy2(self.init, self.evidence / self.init.name)
        self.archive = self.output / "product-source.tar"
        commit = git(self.source, "rev-parse", args.source_ref + "^{commit}")
        tree = git(self.source, "rev-parse", commit + "^{tree}")
        subprocess.run(["git", "-C", str(self.source), "archive", "--format=tar",
                        "--output", str(self.archive), commit], check=True)
        self.started = time.monotonic()
        self.manifest = {
            "schema_version": 1, "status": "running", "started_at": now(),
            "product_commit": commit, "product_tree": tree,
            "probe_commit": git(self.source, "rev-parse", "HEAD"),
            "probe_script_sha256": digest(Path(__file__)),
            "probe_tracked_changes": git(self.source, "status", "--porcelain", "--untracked-files=no"),
            "source_export_sha256": digest(self.archive),
            "checkout_path": str(self.workspace), "source_mode": "fresh git archive at a fixed absolute path",
            "runner": {key: os.environ.get(key) for key in (
                "RUNNER_OS", "RUNNER_ARCH", "RUNNER_NAME", "ImageOS", "ImageVersion", "GITHUB_RUN_ID", "GITHUB_RUN_ATTEMPT",
                "JAVA_HOME", "ANDROID_HOME", "GRADLE_USER_HOME")},
            "package_properties": {"versionCode": args.version_code, "versionName": args.version_name,
                                   "upgradeProbeRunner": True, "release_signing": "unsigned; signing environment removed"},
            "smoke_assets": {p.name: digest(p) for p in sorted(args.smoke_assets.glob("*.json"))},
            "method": {
                "dependencies": "warm shared Gradle User Home; isolated local task-output caches",
                "checkout": "all files including .gradle, build outputs and .cxx recreated before each build",
                "daemon": "--no-daemon for every build; no warm daemon advantage",
                "consumer_cache": "read only (push=false); entry inventories checked against producer",
                "network_cache_transfer": "not measured; no claim of complete net CI improvement",
                "fresh_tests": "no tests executed; this experiment measures APK preparation only",
                "max_pairs": args.pairs, "max_seconds": args.max_seconds,
                "early_stop": "after first real pair if no :app: task is FROM-CACHE",
            },
            "runs": [], "comparisons": [], "caches": {},
        }
        self.write()

    def write(self):
        self.manifest["elapsed_seconds"] = round(time.monotonic() - self.started, 3)
        save_json(self.output / "run.json", self.manifest)
        lines = ["# Bounded Gradle build-cache experiment", "",
                 f"Status: **{self.manifest['status']}**", "",
                 f"Product commit: `{self.manifest['product_commit']}`; tree `{self.manifest['product_tree']}`.",
                 f"Probe commit: `{self.manifest['probe_commit']}`.", "",
                 "Fresh source exports use one fixed absolute path. Dependency caches remain warm; "
                 "each consumer receives an unchanged, read-only task-output seed. The package-shaped "
                 "producer is unsigned and uses the real prepared upgrade assets and version inputs.", "",
                 "**These are local build measurements. Actions cache network transfer is not measured. "
                 "No tests, signed upgrades or complete CI speedup are demonstrated by this probe.**", "",
                 "| Run | Gradle wall time | Cache hits | App cache hits | Free disk before |",
                 "| --- | ---: | ---: | ---: | ---: |"]
        for run in self.manifest["runs"]:
            lines.append(f"| {run['name']} | {run.get('wall_seconds', 0):.2f} s | "
                         f"{len(run.get('cache_hits', []))} | {len(run.get('app_cache_hits', []))} | "
                         f"{run['disk_free_before'] / 2**30:.2f} GiB |")
        lines += ["", "| Comparison | Baseline − cached build | APK bytes equal | APK payload equal |",
                  "| --- | ---: | --- | --- |"]
        for comparison in self.manifest["comparisons"]:
            lines.append(f"| {comparison['name']} | {comparison['saved_seconds']:.2f} s | "
                         f"{comparison['apk_bytes_equal']} | {comparison['apk_payload_equal']} |")
        lines += ["", "The compatible technical control compares a cache-writing producer with its consumer. "
                  "It establishes reuse, not an independent cache-off timing baseline. Only the package-origin "
                  "pairs below compare explicit `--no-build-cache` with `--build-cache` consumers."]
        real = [item["saved_seconds"] for item in self.manifest["comparisons"] if item["kind"] == "package"]
        if real:
            lines += ["", f"Median local saving for the package-origin pairs: **{statistics.median(real):.2f} s**."]
        for name, cache in self.manifest["caches"].items():
            lines += ["", f"{name} seed: {cache['entry_count']} entries, {cache['entry_bytes'] / 2**20:.2f} MiB. "
                      "Producer build time is reported separately above; it is not assumed to be free or an added CI cost."]
        if self.manifest.get("decision"):
            lines += ["", "## Decision supported by this probe", "", self.manifest["decision"]]
        if self.manifest.get("error"):
            lines += ["", "## Incomplete evidence", "", self.manifest["error"]]
        lines += ["", "Full task outcomes, input identities, APK entry hashes and command lines are in `run.json`. "
                  "Each run's log and unmodified Gradle HTML profile are under `evidence/`. "
                  "Task-log timestamps are not used to calculate individual task durations.", ""]
        (self.output / "summary.md").write_text("\n".join(lines))

    def prepare_checkout(self):
        if self.workspace.exists():
            shutil.rmtree(self.workspace)
        self.workspace.mkdir()
        with tarfile.open(self.archive) as source:
            source.extractall(self.workspace, filter="data")

    def build(self, name, *, cache=None, push=False, package=False, warmup=False):
        remaining = self.args.max_seconds - (time.monotonic() - self.started)
        if remaining < 60:
            raise TimeoutError("Probe time budget exhausted before starting another build")
        self.prepare_checkout()
        directory = self.evidence / name
        directory.mkdir()
        environment = dict(os.environ)
        for key in SIGNING_VARIABLES:
            environment.pop(key, None)
        environment["BUILD_CACHE_PROBE_DIRECTORY"] = str(cache or self.output / "unused-output-cache")
        environment["BUILD_CACHE_PROBE_PUSH"] = str(push).lower()
        tasks = PACKAGE_TASKS if package else NORMAL_TASKS
        if warmup:
            tasks = [*NORMAL_TASKS, ":app:assembleRelease"]
        command = [str(self.workspace / "gradlew"), *tasks,
                   "--build-cache" if cache else "--no-build-cache", "--no-daemon", "--console=plain",
                   "--profile", "--info", "--stacktrace", "--init-script", str(self.init)]
        if package:
            command += [f"-PversionCode={self.args.version_code}", f"-PversionName={self.args.version_name}",
                        "-PupgradeProbeRunner=true", f"-PcurrentUpgradeSmokeAssets={self.args.smoke_assets.resolve()}"]
        elif not warmup:
            command.append(f"-PassistantRuntimeDirectory={self.runtime}")
        record = {"name": name, "started_at": now(), "command": command,
                  "disk_free_before": shutil.disk_usage(self.output).free,
                  "cache_enabled": bool(cache), "cache_push": push, "package_shaped": package,
                  "log": (directory / "gradle.log").relative_to(self.output).as_posix()}
        self.manifest["runs"].append(record)
        self.write()
        print(f"Starting {name}; {record['disk_free_before'] / 2**30:.2f} GiB free", flush=True)
        started = time.monotonic()
        result = None
        try:
            with (directory / "gradle.log").open("w") as log:
                process = subprocess.Popen(command, cwd=self.workspace, env=environment,
                                           stdout=log, stderr=subprocess.STDOUT, start_new_session=True)
                try:
                    while True:
                        remaining = self.args.max_seconds - (time.monotonic() - self.started)
                        if remaining <= 0:
                            raise TimeoutError("Probe time budget exhausted during build")
                        try:
                            result = process.wait(timeout=min(30, remaining))
                            break
                        except subprocess.TimeoutExpired:
                            print(f"{name}: {time.monotonic() - started:.0f} seconds elapsed", flush=True)
                except BaseException:
                    os.killpg(process.pid, signal.SIGTERM)
                    try:
                        process.wait(timeout=10)
                    except subprocess.TimeoutExpired:
                        os.killpg(process.pid, signal.SIGKILL)
                        process.wait()
                    raise
            record["exit_code"] = result
            if result:
                raise RuntimeError(f"{name} failed with exit {result}; see {record['log']}")
        finally:
            record["wall_seconds"] = round(time.monotonic() - started, 3)
            record["completed_at"] = now()
            log_text = (directory / "gradle.log").read_text(errors="replace")
            outcomes = {}
            for line in log_text.splitlines():
                match = re.match(r"> Task (:\S+)(?: (FROM-CACHE|UP-TO-DATE|NO-SOURCE|SKIPPED|FAILED))?$", line)
                if match:
                    outcomes[match.group(1)] = match.group(2) or "EXECUTED"
            record["task_outcomes"] = outcomes
            record["cache_hits"] = sorted(task for task, outcome in outcomes.items() if outcome == "FROM-CACHE")
            record["app_cache_hits"] = [task for task in record["cache_hits"] if task.startswith(":app:")]
            record["gradle_summary"] = [line for line in log_text.splitlines()
                                        if "actionable tasks:" in line or line.startswith("BUILD ")]
            profiles = self.workspace / "build/reports/profile"
            if profiles.is_dir():
                shutil.copytree(profiles, directory / "profile")
                record["profiles"] = sorted(p.relative_to(self.output).as_posix()
                                             for p in (directory / "profile").rglob("*.html"))
            if result == 0:
                required = ("tests", "release") if package else ("app", "tests")
                if warmup:
                    required = ("app", "tests", "release")
                record["apks"] = {kind: apk_evidence(self.workspace / APKS[kind]) for kind in required}
                save_json(directory / "apk-hashes.json", record["apks"])
                if warmup:
                    with zipfile.ZipFile(self.workspace / APKS["release"]) as apk:
                        libraries = [item for item in apk.namelist()
                                     if re.fullmatch(r"lib/[^/]+/libautosecretary_assistant\.so", item)]
                        if {Path(item).parts[1] for item in libraries} != {"arm64-v8a", "armeabi-v7a", "x86", "x86_64"}:
                            raise ValueError("Warmup APK must provide all four verified native runtime ABIs")
                        for item in libraries:
                            target = self.runtime / Path(item).relative_to("lib")
                            target.parent.mkdir(parents=True, exist_ok=True)
                            with apk.open(item) as source, target.open("wb") as destination:
                                shutil.copyfileobj(source, destination)
                    self.manifest["native_libraries"] = {
                        p.relative_to(self.runtime).as_posix(): digest(p) for p in sorted(self.runtime.rglob("*.so"))}
            # Only this disposable, freshly exported workspace is ever removed.
            shutil.rmtree(self.workspace)
            self.write()
        print(f"Finished {name}: {record['wall_seconds']:.2f}s, {len(record['cache_hits'])} cache hits", flush=True)
        return record

    def remember_cache(self, name, path):
        inventory = cache_inventory(path)
        self.manifest["caches"][name] = inventory
        save_json(self.evidence / f"{name}-cache-inventory.json", inventory)
        self.write()
        return inventory

    def compare(self, name, kind, baseline, cached):
        comparison = {"name": name, "kind": kind, "baseline": baseline["name"], "cached": cached["name"],
                      "saved_seconds": round(baseline["wall_seconds"] - cached["wall_seconds"], 3),
                      **equivalent(baseline, cached)}
        self.manifest["comparisons"].append(comparison)
        self.write()

    def execute(self):
        try:
            self.build("00-dependency-and-native-warmup", warmup=True)
            compatible = self.output / "compatible-output-cache"
            producer = self.build("01-compatible-producer", cache=compatible, push=True)
            snapshot = self.remember_cache("compatible", compatible)
            consumer = self.build("02-compatible-consumer", cache=compatible)
            if cache_inventory(compatible) != snapshot:
                raise ValueError("Compatible consumer changed the supposedly read-only output seed")
            self.compare("compatible technical control", "compatible", producer, consumer)
            shutil.rmtree(compatible)

            package = self.output / "package-output-cache"
            self.build("03-package-shaped-producer", cache=package, push=True, package=True)
            snapshot = self.remember_cache("package", package)
            for pair in range(1, self.args.pairs + 1):
                cases = ("baseline", "cached") if pair % 2 else ("cached", "baseline")
                runs = {}
                for case in cases:
                    runs[case] = self.build(f"pair-{pair}-{case}", cache=package if case == "cached" else None)
                if cache_inventory(package) != snapshot:
                    raise ValueError("Package-origin consumer changed the supposedly read-only output seed")
                self.compare(f"package-origin pair {pair}", "package", runs["baseline"], runs["cached"])
                if pair == 1 and not runs["cached"]["app_cache_hits"]:
                    self.manifest["early_stop_reason"] = "No app task-output hit from the real producer shape"
                    break
            shutil.rmtree(package)
            comparisons = [c for c in self.manifest["comparisons"] if c["kind"] == "package"]
            if not all(c["apk_payload_equal"] for c in self.manifest["comparisons"]):
                decision = "Do not adopt: APK payload equivalence has not been demonstrated; inspect the retained entry hashes."
            elif self.manifest.get("early_stop_reason"):
                decision = "Do not adopt from this evidence: the package-shaped seed produces no app task-output hits. The same-input control is not evidence for the regular producer topology."
            elif statistics.median(c["saved_seconds"] for c in comparisons) <= 0:
                decision = "Do not adopt from this evidence: the package-origin pairs show no positive median local build-time saving. Network transfer would be additional work."
            else:
                decision = "Locally plausible only: package-origin reuse saves build time. Before adoption, measure the real Actions cache transfer and prove fresh required test execution; this probe does not establish net CI improvement."
            self.manifest["decision"] = decision
            self.manifest["status"] = "complete"
            self.manifest["completed_at"] = now()
            self.write()
            return 0
        except Exception as error:
            self.manifest["status"] = "failed"
            self.manifest["error"] = f"{type(error).__name__}: {error}"
            self.manifest["completed_at"] = now()
            self.write()
            print(self.manifest["error"], file=sys.stderr, flush=True)
            return 1
        finally:
            if self.workspace.exists():
                shutil.rmtree(self.workspace)
            self.archive.unlink(missing_ok=True)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--source", type=Path, required=True)
    parser.add_argument("--source-ref", required=True)
    parser.add_argument("--output", type=Path, required=True)
    parser.add_argument("--smoke-assets", type=Path, required=True)
    parser.add_argument("--version-code", type=int, required=True)
    parser.add_argument("--version-name", required=True)
    parser.add_argument("--pairs", type=int, choices=(1, 2, 3), default=3)
    parser.add_argument("--max-seconds", type=int, default=2700)
    args = parser.parse_args()
    if args.version_code <= 0 or args.max_seconds < 120:
        parser.error("Version code must be positive and the time budget at least 120 seconds")
    try:
        return Probe(args).execute()
    except Exception as error:
        print(f"Probe preparation failed: {error}", file=sys.stderr)
        return 1


if __name__ == "__main__":
    raise SystemExit(main())
