#!/usr/bin/env python3
"""Summarize complete, order-balanced Macrobenchmark evidence; never approve a migration."""

import argparse
import hashlib
import json
import math
from pathlib import Path
import re
import statistics
import sys

TARGET = "de.thonktank.autosecretary.benchmark"
ITERATIONS = 5
ORDERS = ("native-first", "compose-first")
SCENARIOS = ("training", "routine", "stress", "list")
RENDERERS = ("native", "compose")
MODES = ("coldStartup", "warmInteraction")
CLASS = "de.thonktank.autosecretary.cardbenchmark.TaskCardBenchmark"


def sha256(path):
    with path.open("rb") as stream:
        return hashlib.file_digest(stream, "sha256").hexdigest()


def require(condition, message):
    if not condition:
        raise ValueError(message)


def percentile(values, fraction):
    """Linear interpolation on one iteration's samples, not independent frame replicates."""
    values = sorted(values)
    position = (len(values) - 1) * fraction
    low, high = math.floor(position), math.ceil(position)
    return values[low] + (values[high] - values[low]) * (position - low)


def runs(record, metric, sampled=False, optional=False):
    entry = record.get("sampledMetrics" if sampled else "metrics", {}).get(metric)
    if optional and entry is None:
        return None
    require(isinstance(entry, dict), f"Missing metric {metric} in {record['name']}")
    values = entry.get("runs")
    require(isinstance(values, list) and len(values) == ITERATIONS,
            f"Expected exactly five iterations for {metric} in {record['name']}")
    flattened = []
    for value in values:
        samples = value if sampled else [value]
        require(isinstance(samples, list) and bool(samples), f"Empty iteration for {metric}")
        require(all(isinstance(x, (int, float)) and not isinstance(x, bool) and math.isfinite(x)
                    for x in samples), f"Invalid sample for {metric}")
        require(metric == "frameOverrunMs" or all(x >= 0 for x in samples),
                f"Negative sample for {metric}")
        flattened.append(percentile(samples, .95) if sampled else value)
    return flattened


def check_traces(directory, order, measurements):
    # Macrobenchmark adds _iterNNN and a timestamp to the parameterized JUnit name.
    # Ignore punctuation that may be sanitized while copying files to the host.
    def normalize(label):
        return re.sub(r"[^a-zA-Z0-9]", "", label)

    expected = {
        (scenario, normalize(f"{mode}[scenario={scenario},renderer={renderer},order={order}]_iter{i:03d}"))
        for scenario, renderer, mode in measurements for i in range(ITERATIONS)
    }
    missing = expected.copy()
    prefix = CLASS.rsplit(".", 1)[1]
    for path in directory.rglob("*.perfetto-trace"):
        if not path.is_file() or not path.stat().st_size:
            continue
        # Only the measurement label goes straight to the timestamp. Extra profiling
        # phases append -methodTracing or -memoryProfiling after the iteration number.
        iteration = re.search(r"_iter[0-9]{3}(?=_|$)", path.stem)
        if not iteration:
            continue
        label = normalize(path.stem[:iteration.end()]).partition(prefix)[2]
        key = (path.relative_to(directory).parts[0], label)
        require(key in missing, f"Unexpected or duplicate raw traces in {order}: {path}")
        missing.remove(key)
    require(not missing, f"Missing raw traces in {order}: {sorted(missing)}")
    return len(expected)


def read_block(directory, order, sdk):
    records, report_paths, contexts = {}, [], []
    for path in sorted(directory.rglob("*.json")):
        report = json.loads(path.read_text())
        if not isinstance(report, dict) or "benchmarks" not in report:
            continue
        report_paths.append(path)
        contexts.append(report.get("context", {}))
        for record in report["benchmarks"]:
            if record.get("className") != CLASS:
                continue
            name = record.get("name", "")
            mode = name.split("[", 1)[0]
            params = record.get("params", {})
            # AndroidX extracts name=value parameters in supported runners. Retain compatibility
            # with runners that keep them only in the JUnit display name.
            named = dict(re.findall(r"(scenario|renderer|order)=([a-z-]+)", name))
            require(all(params.get(k, v) == v for k, v in named.items()),
                    f"Wrong renderer order or conflicting parameters in {path}: {name}")
            params = {**named, **params}
            key = (params.get("scenario"), params.get("renderer"), mode)
            require(params.get("order") == order, f"Wrong renderer order in {path}: {name}")
            require(path.relative_to(directory).parts[0] == key[0],
                    f"Wrong scenario directory for {name} in {path}")
            require(key not in records, f"Duplicate measurement {key} in {directory}")
            measurements = {}
            if mode == "coldStartup":
                for metric in ("timeToInitialDisplayMs", "timeToFullDisplayMs"):
                    measurements[metric] = runs(record, metric)
            elif mode == "warmInteraction":
                measurements["frameDurationCpuMs:P95"] = runs(record, "frameDurationCpuMs", True)
                overrun = runs(record, "frameOverrunMs", True, optional=sdk < 31)
                if overrun is not None:
                    measurements["frameOverrunMs:P95"] = overrun
                    # AndroidX reports a positive overrun for a missed frame deadline.
                    frames = record["sampledMetrics"]["frameOverrunMs"]["runs"]
                    measurements["missedFrameDeadlines"] = [
                        sum(sample > 0 for sample in iteration) for iteration in frames
                    ]
                    measurements["missedFramePercent"] = [
                        100 * count / len(iteration)
                        for count, iteration in zip(measurements["missedFrameDeadlines"], frames)
                    ]
                for metric in ("memoryRssAnonMaxKb", "memoryRssFileMaxKb", "memoryHeapSizeMaxKb"):
                    values = runs(record, metric, optional=metric == "memoryHeapSizeMaxKb")
                    if values is not None:
                        measurements[metric] = values
            require(bool(measurements), f"Unexpected measurement {name}")
            records[key] = measurements
    expected = {(s, r, m) for s in SCENARIOS for r in RENDERERS for m in MODES}
    require(set(records) == expected, f"Incomplete {order}: missing {expected - set(records)}; "
            f"unexpected {set(records) - expected}")
    trace_count = check_traces(directory, order, expected)
    return records, report_paths, contexts, trace_count


def compare(directory):
    metadata = json.loads((directory / "run.json").read_text())
    require(metadata.get("schemaVersion") == 1, "Unsupported run metadata")
    require(metadata.get("status") == "complete", "Measurement run is incomplete or failed")
    require("error" not in metadata, "Measurement run has a recorded error")
    require(metadata.get("orders") == list(ORDERS), "Both opposite renderer orders are required")
    require(re.fullmatch(r"[0-9a-f]{40}", metadata.get("sourceCommit", "")) is not None,
            "Missing source commit")
    require(sha256(directory / "source.tar.gz") == metadata.get("sourceArchiveSha256"),
            "Source archive does not match run metadata")
    require(metadata.get("targetPackage") == TARGET,
            "Wrong benchmark target package")
    require(metadata.get("compilationMode") == "Full", "Unexpected compilation mode")
    require({apk["name"] for apk in metadata.get("apks", [])} == {"target.apk", "driver.apk"},
            "Both target and driver APK identities are required")
    for apk in metadata["apks"]:
        require(sha256(directory / "apks" / apk["name"]) == apk["sha256"],
                f"APK does not match run metadata: {apk['name']}")
    device = metadata["device"]
    sdk = int(device["sdk"])
    exploratory = metadata.get("emulatorExploration") is True
    require(not device.get("emulator") or exploratory, "Emulator result lacks exploratory marker")
    blocks, evidence, contexts, trace_count = {}, [], [], 0
    for order in ORDERS:
        block, paths, block_contexts, traces = read_block(directory / order / "metrics", order, sdk)
        blocks[order] = block
        contexts.extend(block_contexts)
        trace_count += traces
        evidence.extend(str(path.relative_to(directory)) for path in paths)
    require(contexts and all(c.get("build", {}).get("fingerprint") == device["fingerprint"]
                             for c in contexts), "Reports do not match the recorded device build")

    comparisons, unavailable = [], []
    for scenario in SCENARIOS:
        for mode in MODES:
            keys = {(scenario, renderer, mode) for renderer in RENDERERS}
            metric_sets = [set(blocks[order][key]) for order in ORDERS for key in keys]
            shared = set.intersection(*metric_sets)
            unavailable.extend(f"{scenario}/{mode}/{metric}: not captured in every block/renderer"
                               for metric in sorted(set.union(*metric_sets) - shared))
            if mode == "warmInteraction" and "memoryHeapSizeMaxKb" not in shared:
                unavailable.append(f"{scenario}: ART heap peak not measured; primary workload collects RSS")
            for metric in sorted(shared):
                per_block = []
                all_values = {renderer: [] for renderer in RENDERERS}
                for order in ORDERS:
                    measurements = {r: blocks[order][(scenario, r, mode)][metric] for r in RENDERERS}
                    for renderer, values in measurements.items():
                        all_values[renderer].extend(values)
                    per_block.append({"order": order, **measurements,
                                      "medianDelta": statistics.median(measurements["compose"]) -
                                      statistics.median(measurements["native"])})
                native, compose = (statistics.median(all_values[r]) for r in RENDERERS)
                comparisons.append({
                    "scenario": scenario, "mode": mode, "metric": metric,
                    "iterationsPerRenderer": len(all_values["native"]),
                    "nativeMedian": native, "composeMedian": compose, "delta": compose - native,
                    # Negative/zero frame overrun has no meaningful percentage denominator.
                    "deltaPercent": (compose / native - 1) * 100 if native > 0 else None,
                    "blocks": per_block,
                })
    return {
        "classification": "exploratory-emulator" if exploratory else "physical-device-observation",
        "migrationDecision": "manual-review-required",
        "sourceCommit": metadata["sourceCommit"], "device": device,
        "compilationMode": "Full", "evidence": evidence, "traceCount": trace_count,
        "comparisons": comparisons, "unavailable": unavailable,
    }


def markdown(report):
    lines = ["# Task-card A/B measurement", "", f"Classification: **{report['classification']}**.",
             f"Source: `{report['sourceCommit']}`. Device: {report['device']['model']} "
             f"(API {report['device']['sdk']}). Compilation: `Full`.", "",
             "This is measurement evidence, not a migration approval. Emulator observations cannot "
             "establish physical-device performance. Functional, visual, accessibility and "
             "physical-device review remain separate requirements.", "",
             "Five iterations per renderer/scenario/mode in each of two opposite-order blocks. "
             "Frame rows summarize the median of each iteration's P95; individual frames are "
             "not treated as independent repetitions. Δ = Compose − native; lower is better. "
             "Memory rows are sampled process peaks in KiB, not allocations or a native/Java split.",
             "", "| Scenario | Metric | n/renderer | Native | Compose | Δ | Δ % |",
             "|---|---|---:|---:|---:|---:|---:|"]
    for row in report["comparisons"]:
        percent = "—" if row["deltaPercent"] is None else f"{row['deltaPercent']:+.1f}%"
        lines.append(f"| {row['scenario']} | {row['metric']} | {row['iterationsPerRenderer']} | "
                     f"{row['nativeMedian']:.2f} | {row['composeMedian']:.2f} | "
                     f"{row['delta']:+.2f} | {percent} |")
    lines += ["", "## Opposite-order blocks", "",
              "Differences below expose order sensitivity; they are not significance tests.", "",
              "| Scenario | Metric | Native-first Δ | Compose-first Δ |", "|---|---|---:|---:|"]
    for row in report["comparisons"]:
        lines.append(f"| {row['scenario']} | {row['metric']} | "
                     f"{row['blocks'][0]['medianDelta']:+.2f} | {row['blocks'][1]['medianDelta']:+.2f} |")
    lines += ["", "## Evidence and limits", "", f"Retained Perfetto traces: {report['traceCount']}.",
              "Raw per-iteration values and paths to the AndroidX reports are in `comparison.json`. "
              "`run.json` records commands, APK hashes, device settings and the source archive hash. "
              "No threshold or statistical claim is inferred from this small experiment."]
    if report["unavailable"]:
        lines += [""] + [f"- {value}" for value in report["unavailable"]]
    return "\n".join(lines) + "\n"


def write_comparison(directory):
    report = compare(directory)
    (directory / "comparison.json").write_text(json.dumps(report, indent=2) + "\n")
    (directory / "comparison.md").write_text(markdown(report))


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("directory", type=Path)
    args = parser.parse_args()
    try:
        write_comparison(args.directory)
    except (ValueError, KeyError, OSError, TypeError) as error:
        print(f"Incomplete benchmark evidence: {error}", file=sys.stderr)
        return 1
    print(args.directory / "comparison.md")
    return 0


if __name__ == "__main__":
    sys.exit(main())
