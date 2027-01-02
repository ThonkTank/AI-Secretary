# Task-card prototype benchmark

This module compares the existing native task-card renderer with the experimental Compose card in
`TaskCardComparisonActivity`. It uses the same fixed fixtures and the same Today owner/actions for
both renderers. It does not measure the production Today screen or authorize its replacement.

## What is measured

The scenarios are `training`, `routine`, `stress` and `list`. The last one seeds a level-eight
calendar, the routine and 63 additional executions with real streaks. It measures the complete
scrolling list, including a five-gesture round trip with the cards collapsed. The Android screenshot
suite records fully visible row counts with the calendar visible and after scrolling it away.
Each scenario runs with `native` and
`compose`, using five repetitions for each of two separate measurements:

- **Cold startup:** `StartupTimingMetric` records the first displayed frame and `reportFullyDrawn`
  after final layout and a subsequent pre-draw with the latest requested contours applied to every
  visible native `WoodGrainView`. The read-only readiness signal checks publication into the view,
  not merely an empty background queue. A missing result remains a visible startup failure. Room
  fixture setup is part of startup. Later warm updates keep their regular first-render marker.
- **Warm interactions:** after a fresh fixture launch, the training driver first skips the REST
  persisted by its seeded first set through the regular reset action and waits for the released
  timer snapshot. Then the driver starts a real duration timer, acknowledges the existing capability
  notice and resets the timer. It verifies that the committed task/step fingerprint is unchanged
  across both preparations. Comparisons before the atomic set/rest contract (#518) do not share
  this exact timer baseline. After this unmeasured preparation and a collapse/expand/scroll
  warmup, the driver collapses/expands three times, performs two identical scroll round trips and
  advances one real step. The report counts frames with positive `frameOverrunMs` samples and
  gives their share per iteration alongside the 95th percentile. `MemoryUsageMetric(Max)` records
  sampled anonymous/file-backed process RSS peaks. Startup is excluded. GC-dependent ART heap
  metrics are not requested, so missing GC events cannot invalidate an otherwise complete run.

Both use `CompilationMode.Full()` to hold compilation policy constant. This is a controlled
comparison of the prototype renderers, not a prediction of first-install or baseline-profile
performance. The warm setup resets the process and in-memory database for every repetition.

`run_task_card.py` executes two complete blocks: native first, then Compose first. Each block
contains all scenarios and both measurements. This gives ten observations per renderer/scenario/
measurement and exposes order sensitivity; it is not an alternating or randomized trial of
individual iterations. Each block and its raw iteration values remain separately identifiable.
Each instrumentation invocation runs both renderers for one scenario. This limits each ADB
transfer to 20 Perfetto traces. The runner archives the reports under the order and scenario,
verifies both APKs after each pair and rejects an incomplete comparison.

## Run

Use a committed, clean checkout, Python 3.11+, the project's Android build toolchain and exactly one
authorized, unlocked device. The standard Macrobenchmark environment checks remain enabled. The
target APK uses the separate `de.thonktank.autosecretary.benchmark` application ID, is minified and
non-debuggable, and is profileable. The benchmark driver is a separate, self-instrumenting APK.

```bash
./gradlew :app:assembleCardBenchmark :card-benchmark:assembleCardBenchmark
python3 scripts/benchmark/run_task_card.py
```

Use the same physical device, orientation, font/display scale and animation settings for both
renderers. Avoid unrelated foreground/background work. The runner records the device build,
display settings and battery state before and after each block. Prefer API 31+ for frame-overrun
metrics; older supported devices cannot supply that metric. Detailed hardware, thermal and workload
conditions still need review before drawing a conclusion.

An emulator requires an explicit exploratory run:

```bash
python3 scripts/benchmark/run_task_card.py --emulator-exploration
```

This permits only Macrobenchmark's `EMULATOR` warning. It does not suppress `DEBUGGABLE`,
`NOT-PROFILEABLE`, low battery or other errors. The test itself rejects broader suppression lists.
Emulator observations remain **exploratory** and cannot satisfy the physical-device migration gate.

Pull requests affecting this prototype compile both APKs, test the evidence parser and execute the
exploratory API 35 comparison in `card-benchmark.yml`. The workflow has narrow path filters for the
prototype, benchmark and their build configuration. A separate manual run is available through
`workflow_dispatch` with `run_emulator=true`. The existing native test matrix and product
verification continue independently.

## Read and retain evidence

The runner writes a new timestamped directory under `build/reports/card-benchmark/`. It retains:

- the exact Git source archive, commit/tree identity, target and driver APKs, SHA-256 hashes and
  the target's R8 mapping;
- device/build/settings metadata, commands, Gradle logs and native test results;
- original AndroidX JSON reports and all Perfetto traces, separately for both renderer orders;
- `comparison.json` with per-iteration observations and `comparison.md` with the comparison.

CI also uploads a small `card-prototype-report-*` artifact with `run.json`, both comparison files,
raw `*benchmarkData.json` reports and test XMLs. This supports review when the complete source/APK/
trace bundle exceeds a download limit; the complete evidence artifact remains available separately.
The comparison is printed in the job log as well as the workflow summary. Metadata is checkpointed
before long commands, so an interrupted run remains explicitly incomplete. Regenerating the full
identity-checked comparison below still requires the complete bundle.

For frame investigations, `card-prototype-traces-native-first-*` and
`card-prototype-traces-compose-first-*` retain each order's original Perfetto traces and AndroidX
JSON reports alongside `run.json` and the comparison. These smaller artifacts exclude APKs and
the source archive; they are review copies, not substitutes for the full bundle's APK/source
identity verification. The source commit identifies the exact measured candidate. Uploads also
run after failures, so an artifact may contain only metadata: upload success does not prove that
both trace sets are complete. Require a successful measurement and parser outcome, `status=complete`
without an `error`, and the expected reports and traces before using the data as a full comparison.

To regenerate a summary from a complete retained bundle:

```bash
python3 scripts/benchmark/compare_task_card.py build/reports/card-benchmark/<run>
python3 -m unittest discover -s scripts/benchmark -p 'test_*.py' -v
```

The parser rejects missing scenarios/renderers, incomplete or unequal repeats, missing required
metrics/traces, duplicate reports, a recorded run error (even with a legacy `complete` status),
wrong source/APK identity and unmatched device builds. ART heap
measurements remain unavailable in this primary workload. It never substitutes zero for missing
measurements.

For frame timings, the comparison uses each iteration's P95 and then the median across iterations.
It does not count individual frames as independent repetitions. It shows absolute and percentage
differences and the two separate block differences. Percentages are omitted when the native
baseline is zero or negative, as can happen with frame overrun. RSS includes the process's memory;
it is not a native-versus-Java allocation breakdown or a leak test.

No unmeasured budget or automatic pass/fail threshold is imposed. A successful runner means
complete evidence was collected and parsed. Functional/visual/accessibility parity and review of
physical-device timing and memory remain necessary before considering a Today migration.

## Harness contract

The target Activity accepts `renderer=native|compose` and `scenario=training|routine|stress|list` and
starts expanded. Toolbar controls remain outside the scroll viewport. The black-box driver uses
these native resource IDs:

| Resource ID | Contract |
|---|---|
| `card_prototype_toggle` | Collapse/expand through the shared owner |
| `card_prototype_advance` | Dispatch the first actionable real step through the shared action sink |
| `card_prototype_timer_probe` | Reset a blocking rest of the first step, otherwise start/reset a real duration timer; description `card-prototype-timer:rest-blocked\|idle\|running\|paused\|finished` follows the owner |
| `card_prototype_scroll` | Common outer viewport for identical gestures |
| `card_prototype_state` | Persistent TextView; description `card-prototype:<renderer>:<scenario>:open\|closed` only after a ready render; text contains the projection fingerprint |

The fingerprint changes after a real step action has produced a new rendered projection. Timer
ticks alone do not change it. The benchmark waits for this change rather than treating a delivered
click as a successful operation.

## Reproducing the task-list baseline

Use the same revision, API level, screen settings and fixtures for both renderers within each
run. Keep both start orders and all five repetitions. Compare the same scenario and metric
across revisions, retaining the raw samples, medians, spread and run metadata. In particular,
keep the 64-execution `list` benchmark separate from the 1,200-row viewport tests.

For the host-side comparison run from the repository root:

```sh
./gradlew :app:testInstrumentationUnitTest \
  --tests '*DashboardCharacterizationTest' --tests '*TodayActionIntegrationRobolectricTest' \
  --tests '*TodayComposeHostRobolectricTest' --tests '*Golden*' --tests '*DesignSystemTest'
```

- `sharedListControlsAndSelectionUseLoadedRowsWithoutRoomReads` measures a warm two-task
  sequence with synchronous workers. The initial catalog read and first projection check
  the probes. Compare selection, search, switching to All, resetting controls and collapse.
  Counts cover DAO reads and list projections, not recompositions or elapsed time.
- `tenTimerTicksUpdateTheOpenStepWithoutRebuildingTheLargeList` covers the 1,200-row timer
  and focus path. See the [device scenarios](../docs/implementation/tagesliste-compose.md)
  for scrolling, gestures and return from chat.
- Preserve the [versioned reference images](../app/src/test/resources/golden) at the base
  revision. Check the [risk register](../app/src/test/resources/golden-risks.tsv) for
  HS-01/03/05/06/08/20–22/25–26 and AT-01/04–06. Compare the generated review manifest
  with the expected cases before accepting a visual run. Do not refresh images to hide drift.

## References

- [Android Macrobenchmark setup](https://developer.android.com/topic/performance/benchmarking/macrobenchmark-overview)
- [AndroidX Benchmark versions](https://developer.android.com/jetpack/androidx/releases/benchmark)
- [Macrobenchmark metrics](https://developer.android.com/topic/performance/benchmarking/macrobenchmark-metrics)
- [Instrumentation arguments and environment checks](https://developer.android.com/topic/performance/benchmarking/macrobenchmark-instrumentation-args)
- [MemoryUsageMetric API](https://developer.android.com/reference/kotlin/androidx/benchmark/macro/MemoryUsageMetric)
- [AndroidX JSON writer contract](https://android.googlesource.com/platform/frameworks/support/+/refs/heads/androidx-main/benchmark/benchmark-common/src/androidTest/java/androidx/benchmark/ResultWriterTest.kt)
