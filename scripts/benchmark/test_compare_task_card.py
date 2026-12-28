"""Synthetic AndroidX-shaped reports exercise rejection of misleading/incomplete evidence."""

import copy
import json
from pathlib import Path
import tempfile
import unittest
from unittest.mock import patch

from compare_task_card import CLASS, MODES, ORDERS, RENDERERS, SCENARIOS, compare, markdown, sha256
import run_task_card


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
            records = []
            for scenario in SCENARIOS:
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
            (directory / "benchmarkData.json").write_text(json.dumps({
                "context": {"build": {"fingerprint": "synthetic"}}, "benchmarks": records,
            }))
            for index in range(len(records) * 5):
                (directory / f"synthetic-{index}.perfetto-trace").write_bytes(b"synthetic-trace")

    def write_metadata(self):
        (self.directory / "run.json").write_text(json.dumps(self.metadata))

    def change_report(self, mutate, order=ORDERS[0]):
        path = self.directory / order / "metrics/benchmarkData.json"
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
            selected = [r for r in data["benchmarks"] if f"scenario={scenario}," in r["name"]]
            metrics = outputs / "connected_android_test_additional_output"
            metrics.mkdir(parents=True)
            (metrics / report.name).write_text(json.dumps({**data, "benchmarks": selected}))
            for index in range(len(selected) * 5):
                (metrics / f"{index}.perfetto-trace").write_bytes(b"synthetic-trace")
            results = outputs / "androidTest-results/connected"
            results.mkdir(parents=True)
            (results / "test.xml").write_text(scenario)

        with patch.object(run_task_card, "ROOT", self.directory), patch.object(run_task_card, "MODULE", module), \
                patch.object(run_task_card, "run_logged", fake_gradle):
            for order in ORDERS:
                block = self.directory / order
                report = block / "metrics/benchmarkData.json"
                data = json.loads(report.read_text())
                report.parent.rename(block / "original")
                report.parent.mkdir()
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
            self.change_report(mix, order)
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
        with self.assertRaisesRegex(ValueError, "Fewer than five"):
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
        path = self.directory / ORDERS[0] / "metrics/synthetic-0.perfetto-trace"
        path.unlink()
        with self.assertRaisesRegex(ValueError, "Missing raw traces"):
            compare(self.directory)
        path.write_bytes(b"")
        with self.assertRaisesRegex(ValueError, "Missing raw traces"):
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
