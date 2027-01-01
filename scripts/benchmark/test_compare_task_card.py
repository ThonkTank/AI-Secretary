"""Synthetic AndroidX-shaped reports exercise rejection of misleading/incomplete evidence."""

import copy
import json
from pathlib import Path
import re
import shutil
import tempfile
import unittest
from unittest.mock import patch

from compare_task_card import CLASS, MODES, ORDERS, RENDERERS, SCENARIOS, compare, markdown, sha256
import run_task_card


class BenchmarkContractTest(unittest.TestCase):
    def test_driver_and_fixture_cover_the_same_four_scenarios_before_device_runs(self):
        root = run_task_card.ROOT
        driver = (root / "card-benchmark/src/main/java/de/thonktank/autosecretary"
                  / "cardbenchmark/TaskCardBenchmark.kt").read_text()
        fixture = (root / "app/src/cardPrototype/kotlin/de/thonktank/autosecretary"
                   / "CardPrototypeSession.kt").read_text()
        self.assertEqual(("training", "routine", "stress", "list"), SCENARIOS)
        for source, field in ((driver, "cases"), (fixture, "SCENARIOS")):
            declaration = re.search(rf"val {field}(?:: List<String>)?\s*=\s*listOf\(([^)]*)\)", source)
            self.assertIsNotNone(declaration, field)
            self.assertCountEqual(SCENARIOS, re.findall(r'"([^"]+)"', declaration[1]))
        self.assertIn(f'const val TARGET = "{run_task_card.TARGET}"', driver)
        self.assertRegex(driver, r"const val ITERATIONS = 5\b")

    def test_packaged_target_driver_and_visibility_must_agree(self):
        target = "de.thonktank.autosecretary.benchmark"
        driver = "de.thonktank.autosecretary.cardbenchmark"
        package = f'<manifest package="{target}"/>'
        manifest = (f'<manifest xmlns:android="http://schemas.android.com/apk/res/android" package="{driver}">'
                    f'<instrumentation android:targetPackage="{driver}"/>'
                    f'<queries><package android:name="{target}"/></queries></manifest>')
        apks = {"target.apk": "target-path", "driver.apk": "driver-path"}
        with patch.object(run_task_card.shutil, "which", return_value="apkanalyzer"), \
                patch.object(run_task_card, "capture") as capture:
            capture.side_effect = [package, manifest]
            run_task_card.verify_apks(apks)
            self.assertEqual([("apkanalyzer", "manifest", "print", path) for path in apks.values()],
                             [call.args for call in capture.call_args_list])
            for app, test, error in (
                (package.replace(target, "other"), manifest, "target APK"),
                (package, manifest.replace(driver, "other", 1), "driver APK"),
                (package, manifest.replace("targetPackage", "other"), "self-instrumenting"),
                (package, manifest.replace(target, "other"), "queries"),
            ):
                with self.subTest(error=error), self.assertRaisesRegex(ValueError, error):
                    capture.side_effect = [app, test]
                    run_task_card.verify_apks(apks)


class ComparisonTest(unittest.TestCase):
    def setUp(self):
        self.temporary = tempfile.TemporaryDirectory()
        self.addCleanup(self.temporary.cleanup)
        self.directory = Path(self.temporary.name)
        (self.directory / "source.tar.gz").write_bytes(b"synthetic-source-for-parser-test")
        (self.directory / "apks").mkdir()
        apks = []
        for name in ("target.apk", "driver.apk"):
            path = self.directory / "apks" / name
            path.write_bytes(b"synthetic-apk-for-parser-test")
            apks.append({"name": name, "sha256": sha256(path)})
        self.metadata = {
            "schemaVersion": 1, "status": "complete", "orders": list(ORDERS),
            "sourceCommit": "a" * 40, "sourceArchiveSha256": sha256(self.directory / "source.tar.gz"),
            "apks": apks, "targetPackage": "de.thonktank.autosecretary.benchmark",
            "compilationMode": "Full", "emulatorExploration": True,
            "device": {"sdk": 35, "emulator": True, "fingerprint": "synthetic", "model": "Test"},
        }
        self.write_metadata()
        for order in ORDERS:
            directory = self.directory / order / "metrics"
            directory.mkdir(parents=True)
            for scenario in SCENARIOS:
                folder = directory / scenario
                folder.mkdir()
                records = []
                for renderer in RENDERERS:
                    # These values are deliberately artificial and are never product measurements.
                    value = 10 if renderer == "native" else 12
                    for mode in MODES:
                        record = {"className": CLASS,
                                  "name": f"{mode}[scenario={scenario},renderer={renderer},order={order}]",
                                  "metrics": {}, "sampledMetrics": {}}
                        if mode == "coldStartup":
                            for metric in ("timeToInitialDisplayMs", "timeToFullDisplayMs"):
                                record["metrics"][metric] = {"runs": [value] * 5}
                        else:
                            record["sampledMetrics"] = {
                                "frameDurationCpuMs": {"runs": [[1, value, value + 1]] * 5},
                                "frameOverrunMs": {"runs": [[-10, -5, -2]] * 5},
                            }
                            for metric in ("memoryRssAnonMaxKb", "memoryRssFileMaxKb"):
                                record["metrics"][metric] = {"runs": [value * 1024] * 5}
                        records.append(record)
                        for iteration in range(5):
                            trace = f"TaskCardBenchmark_{record['name']}_iter{iteration:03d}_20270101.perfetto-trace"
                            (folder / trace).write_bytes(b"synthetic-trace")
                (folder / "benchmarkData.json").write_text(json.dumps({
                    "context": {"build": {"fingerprint": "synthetic"}}, "benchmarks": records,
                }))

    def write_metadata(self):
        (self.directory / "run.json").write_text(json.dumps(self.metadata))

    def change_report(self, mutate, order=ORDERS[0], scenario="training"):
        path = self.directory / order / "metrics" / scenario / "benchmarkData.json"
        data = json.loads(path.read_text())
        mutate(data)
        path.write_text(json.dumps(data))

    def test_runner_separates_same_named_outputs_and_preserves_every_pair(self):
        baseline = compare(self.directory)
        module = self.directory / "module"
        outputs = module / "build/outputs"
        self.metadata["commands"] = []
        for apk in self.metadata["apks"]:
            apk["sourcePath"] = f"apks/{apk['name']}"

        def fake_gradle(command, log, env):
            self.assertIn(f"-Pandroid.testInstrumentationRunnerArguments.rendererOrder={order}", command)
            self.assertIn(f"-Pandroid.testInstrumentationRunnerArguments.cardBenchmarkScenario={scenario}", command)
            metrics = outputs / "connected_android_test_additional_output"
            shutil.copytree(block / "original" / scenario, metrics)
            results = outputs / "androidTest-results/connected"
            results.mkdir(parents=True)
            (results / "test.xml").write_text(scenario)

        with patch.object(run_task_card, "ROOT", self.directory), patch.object(run_task_card, "MODULE", module), \
                patch.object(run_task_card, "run_logged", fake_gradle):
            for order in ORDERS:
                block = self.directory / order
                (block / "metrics").rename(block / "original")
                (block / "metrics").mkdir()
                (block / "test-results").mkdir()
                for scenario in SCENARIOS:
                    run_task_card.measure_pair(block, scenario, self.metadata, {})
                    self.assertEqual(scenario, (block / "test-results" / scenario / "test.xml").read_text())
        result = compare(self.directory)
        self.assertEqual(len(ORDERS) * len(SCENARIOS), len(result["evidence"]))
        self.assertEqual(baseline["traceCount"], result["traceCount"])
        self.assertEqual(baseline["comparisons"], result["comparisons"])

    def test_per_iteration_deadlines_exclude_zero_and_keep_the_denominator(self):
        def mix(data):
            for entry in data["benchmarks"]:
                if entry["name"].startswith("warmInteraction[scenario=list,renderer=compose"):
                    entry["sampledMetrics"]["frameOverrunMs"]["runs"] = [[-1, 0, 1, 2]] * 5
        for order in ORDERS:
            self.change_report(mix, order, "list")
        rows = {r["metric"]: r for r in compare(self.directory)["comparisons"] if r["scenario"] == "list"}
        self.assertEqual(0, rows["missedFrameDeadlines"]["nativeMedian"])
        self.assertEqual(2, rows["missedFrameDeadlines"]["composeMedian"])
        self.assertEqual(50, rows["missedFramePercent"]["composeMedian"])

    def test_complete_result_keeps_iterations_and_exploratory_classification(self):
        report = compare(self.directory)
        self.assertEqual("exploratory-emulator", report["classification"])
        self.assertEqual("manual-review-required", report["migrationDecision"])
        self.assertEqual(160, report["traceCount"])
        row = next(r for r in report["comparisons"] if r["metric"] == "timeToInitialDisplayMs")
        self.assertEqual((10, 12, 2, 10), (row["nativeMedian"], row["composeMedian"], row["delta"],
                                         row["iterationsPerRenderer"]))
        self.assertAlmostEqual(20, row["deltaPercent"])
        self.assertTrue(report["unavailable"])
        self.assertIn("not a migration approval", markdown(report))

    def test_negative_frame_budget_has_no_percentage_and_frames_are_not_replicates(self):
        report = compare(self.directory)
        row = next(r for r in report["comparisons"] if r["metric"] == "frameOverrunMs:P95")
        self.assertIsNone(row["deltaPercent"])
        self.assertEqual(10, row["iterationsPerRenderer"])

    def test_missing_renderer_is_rejected(self):
        self.change_report(lambda data: data["benchmarks"].pop())
        with self.assertRaisesRegex(ValueError, "Incomplete native-first"):
            compare(self.directory)

    def test_three_repeats_are_not_a_successful_measurement(self):
        self.change_report(lambda data: data["benchmarks"][0]["metrics"]["timeToInitialDisplayMs"]
                           .update(runs=[1, 2, 3]))
        with self.assertRaisesRegex(ValueError, "exactly five"):
            compare(self.directory)

    def test_missing_full_display_is_not_replaced_with_initial_display(self):
        self.change_report(lambda data: data["benchmarks"][0]["metrics"].pop("timeToFullDisplayMs"))
        with self.assertRaisesRegex(ValueError, "Missing metric timeToFullDisplayMs"):
            compare(self.directory)

    def test_non_finite_samples_are_rejected(self):
        self.change_report(lambda data: data["benchmarks"][0]["metrics"]["timeToInitialDisplayMs"]
                           .update(runs=[1, 2, 3, 4, float("nan")]))
        with self.assertRaisesRegex(ValueError, "Invalid sample"):
            compare(self.directory)

    def test_old_output_is_not_silently_counted_twice(self):
        self.change_report(lambda data: data["benchmarks"].append(copy.deepcopy(data["benchmarks"][0])))
        with self.assertRaisesRegex(ValueError, "Duplicate measurement"):
            compare(self.directory)

    def test_missing_raw_trace_rejects_complete_report(self):
        path = next((self.directory / ORDERS[0] / "metrics/training").glob("*.perfetto-trace"))
        path.unlink()
        with self.assertRaisesRegex(ValueError, "Missing raw traces"):
            compare(self.directory)
        path.write_bytes(b"")
        with self.assertRaisesRegex(ValueError, "Missing raw traces"):
            compare(self.directory)

    def test_six_plus_five_is_rejected_even_with_matching_extra_traces(self):
        def extend(data):
            for record in data["benchmarks"]:
                for group in ("metrics", "sampledMetrics"):
                    for metric in record[group].values():
                        metric["runs"].append(metric["runs"][0])
        self.change_report(extend)
        folder = self.directory / ORDERS[0] / "metrics/training"
        for trace in folder.glob("*_iter000_*"):
            trace.with_name(trace.name.replace("iter000", "iter005")).write_bytes(b"extra")
        with self.assertRaisesRegex(ValueError, "five iterations"):
            compare(self.directory)

    def test_trace_in_another_scenario_cannot_cover_a_gap(self):
        folder = self.directory / ORDERS[1] / "metrics"
        trace = next((folder / "list").glob("*.perfetto-trace"))
        trace.rename(folder / "stress" / trace.name)
        with self.assertRaisesRegex(ValueError, "raw traces"):
            compare(self.directory)

    def test_profiling_traces_neither_duplicate_nor_replace_a_measurement(self):
        folder = self.directory / ORDERS[0] / "metrics/list"
        trace = next(folder.glob("*_iter000_*"))
        for profiler in ("methodTracing", "memoryProfiling"):
            extra = trace.with_name(trace.name.replace("iter000", f"iter000-{profiler}"))
            extra.write_bytes(b"profiling")
        self.assertEqual(160, compare(self.directory)["traceCount"])
        trace.unlink()
        with self.assertRaisesRegex(ValueError, "Missing raw traces"):
            compare(self.directory)

    def test_duplicate_iteration_cannot_replace_another_in_the_same_scenario(self):
        folder = self.directory / ORDERS[0] / "metrics/routine"
        trace = next(folder.glob("*_iter003_*"))
        trace.rename(trace.with_name(trace.name.replace("iter003", "iter001").replace("20270101", "20270102")))
        with self.assertRaisesRegex(ValueError, "raw traces"):
            compare(self.directory)

    def test_swapping_reports_without_moving_traces_is_rejected(self):
        folder = self.directory / ORDERS[1] / "metrics"
        first, second = (folder / scenario / "benchmarkData.json" for scenario in SCENARIOS[:2])
        original = first.read_bytes()
        first.write_bytes(second.read_bytes())
        second.write_bytes(original)
        with self.assertRaisesRegex(ValueError, "Wrong scenario directory"):
            compare(self.directory)

    def test_wrong_target_package(self):
        self.metadata["targetPackage"] = "de.thonktank.autosecretary"
        self.write_metadata()
        with self.assertRaisesRegex(ValueError, "target package"):
            compare(self.directory)

    def test_modified_source_or_apk_rejects_identity(self):
        for path, error in ((self.directory / "source.tar.gz", "Source archive"),
                            (self.directory / "apks/target.apk", "APK")):
            with self.subTest(path=path):
                original = path.read_bytes()
                path.write_bytes(b"changed")
                with self.assertRaisesRegex(ValueError, error):
                    compare(self.directory)
                path.write_bytes(original)

    def test_failed_run_and_unmarked_emulator_are_rejected(self):
        self.metadata["status"] = "failed"
        self.write_metadata()
        with self.assertRaisesRegex(ValueError, "incomplete or failed"):
            compare(self.directory)
        self.metadata.update(status="complete", emulatorExploration=False)
        self.write_metadata()
        with self.assertRaisesRegex(ValueError, "exploratory marker"):
            compare(self.directory)

    def test_complete_manifest_with_recorded_error_is_rejected(self):
        self.metadata["error"] = "Comparison output could not be written"
        self.write_metadata()
        with self.assertRaisesRegex(ValueError, "recorded error"):
            compare(self.directory)

    def test_wrong_device_or_order_are_rejected(self):
        self.change_report(lambda data: data["context"]["build"].update(fingerprint="other-device"))
        with self.assertRaisesRegex(ValueError, "recorded device"):
            compare(self.directory)
        self.change_report(lambda data: data["benchmarks"][0].update(
            params={"order": "compose-first"}))
        with self.assertRaisesRegex(ValueError, "Wrong renderer order"):
            compare(self.directory)


if __name__ == "__main__":
    unittest.main()
