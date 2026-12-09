#!/usr/bin/env bash
set -uo pipefail

api_level="${INSTRUMENTATION_API_LEVEL:-unknown}"
attempt="${INSTRUMENTATION_ATTEMPT:-1}"
report_root="${INSTRUMENTATION_REPORT_ROOT:-build/reports/instrumentation}"
report_dir="$report_root/api-$api_level/attempt-$attempt"
results_dir="${INSTRUMENTATION_RESULTS_DIR:-app/build/outputs/androidTest-results/connected}"
script_dir=$(CDPATH='' cd -- "$(dirname -- "$0")" && pwd)
test_class="${INSTRUMENTATION_TEST_CLASS:-}"
exact_evidence=()
if [ "${INSTRUMENTATION_FULL_SUITE:-false}" = true ]; then
  if [ -n "$test_class" ]; then
    echo 'Full native suite cannot use a partial class selector' >&2
    exit 45
  fi
  test_class=$(python3 "$script_dir/instrumentation_results.py" inventory \
    --source-root "$script_dir/../../app/src/androidTest") || exit 45
  exact_evidence=(--exact)
fi
gradle_executable="${INSTRUMENTATION_GRADLE_EXECUTABLE:-./gradlew}"
animation_scale="${INSTRUMENTATION_ANIMATION_SCALE:-}"
prepare_interaction_device="${INSTRUMENTATION_PREPARE_INTERACTION_DEVICE:-false}"
diagnostic_lifecycle="${INSTRUMENTATION_DIAGNOSTIC_LIFECYCLE:-false}"
diagnostic_executable="${INSTRUMENTATION_DIAGNOSTIC_EXECUTABLE:-./scripts/ci/run-diagnostic-lifecycle.py}"
animation_settings=(window_animation_scale transition_animation_scale animator_duration_scale)
error_dialog_setting=hide_error_dialogs

# Rerun this device-test task, not its compilation/packaging dependencies. Even a
# cacheable test task must execute instead of restoring an earlier XML report.
gradle_arguments=(connectedInstrumentationAndroidTest --rerun --stacktrace)
if [ -n "$test_class" ]; then
  gradle_arguments+=("-Pandroid.testInstrumentationRunnerArguments.class=$test_class")
fi
if [ "${INSTRUMENTATION_RERUN_TASKS:-false}" = true ]; then
  gradle_arguments+=(--rerun-tasks)
fi

status=0
gradle_status=not_run
mkdir -p "$report_dir" || exit 45
rm -f "$report_dir/test-results.json" "$report_dir/test-results-error.txt" || exit 45
if [ "$prepare_interaction_device" = true ]; then
  adb shell settings put global "$error_dialog_setting" 1 || status=43
  actual=$(adb shell settings get global "$error_dialog_setting") || status=43
  if [ "$actual" != 1 ]; then
    printf 'Expected %s=1, got %s\n' "$error_dialog_setting" "$actual" >&2
    status=44
  fi
  adb shell input keyevent KEYCODE_WAKEUP || status=43
  adb shell wm dismiss-keyguard || status=43
  adb shell input keyevent 82 || status=43
fi
if [ -n "$animation_scale" ]; then
  for setting in "${animation_settings[@]}"; do
    adb shell settings put global "$setting" "$animation_scale" || status=41
  done
  for setting in "${animation_settings[@]}"; do
    actual=$(adb shell settings get global "$setting") || status=41
    if [ "$actual" != "$animation_scale" ]; then
      printf 'Expected %s=%s, got %s\n' "$setting" "$animation_scale" "$actual" >&2
      status=42
    fi
  done
fi

if [ "$status" -eq 0 ]; then
  python3 "$script_dir/instrumentation_results.py" prepare --results "$results_dir" || status=45
fi

if [ "$status" -eq 0 ]; then
  "$gradle_executable" "${gradle_arguments[@]}"
  status=$?
  gradle_status=$status
fi

# Temporary #501 draft-only probe: inspect the same XML files that the existing
# failure bundle uploads. Never alter the original Gradle exit status.
if [ "$gradle_status" != not_run ] && [ "$gradle_status" -ne 0 ]; then
  python3 - "$results_dir" <<'PY' || echo 'PROBE 501 XML CHECK FAILED'
import hashlib
from pathlib import Path
import sys
import xml.etree.ElementTree as ET

matches = []
for path in Path(sys.argv[1]).rglob("*.xml"):
    raw = path.read_bytes()
    for case in ET.fromstring(raw).iter("testcase"):
        if (case.get("classname") == "de.thonktank.autosecretary.NativeSearchDiagnosticProbe"
                and case.get("name") == "aMissingElementOnMarkedScreen"):
            matches.append((path, raw, case))
assert len(matches) == 1, f"Expected exactly one probe testcase, got {len(matches)}"
path, raw, case = matches[0]
failure = case.find("failure")
assert failure is not None, "Missing original failed assertion"
message = failure.get("message", "") + "\n" + (failure.text or "")
for marker in ("Native element not reachable:", "probe:absent:501",
               "Native search snapshot", "probe-before-failure-501",
               "all-tasks:row:empty:SEARCH", "Snapshot visited="):
    assert marker in message, f"Missing XML marker: {marker}"
assert "probe-after-failure-501" not in message, "Later screen in failure XML"
print(f"PROBE 501 XML CHECK PASSED: {path} sha256={hashlib.sha256(raw).hexdigest()} failureChars={len(message)}")
PY
fi

if [ "$status" -eq 0 ]; then
  python3 "$script_dir/instrumentation_results.py" verify --results "$results_dir" \
    --selection "$test_class" --api-level "$api_level" --report "$report_dir/test-results.json" "${exact_evidence[@]}" \
    2> "$report_dir/test-results-error.txt" || status=45
  if [ "$status" -ne 0 ]; then
    cat "$report_dir/test-results-error.txt" >&2
  fi
fi

if [ "$status" -eq 0 ] && [ "$diagnostic_lifecycle" = true ]; then
  "$diagnostic_executable" --report-dir "$report_dir/diagnostic-lifecycle"
  status=$?
fi

if [ "$status" -ne 0 ]; then
  mkdir -p "$report_dir"
  printf 'api_level=%s\nattempt=%s\ntest_class=%s\nanimation_scale=%s\nprepare_interaction_device=%s\ndiagnostic_lifecycle=%s\ngradle_exit_code=%s\nexit_code=%s\n' \
    "$api_level" "$attempt" "${test_class:-all}" "${animation_scale:-unchanged}" \
    "$prepare_interaction_device" "$diagnostic_lifecycle" "$gradle_status" "$status" \
    > "$report_dir/run-context.txt"
  for setting in "${animation_settings[@]}"; do
    printf '%s=%s\n' "$setting" "$(adb shell settings get global "$setting" 2>/dev/null \
      || printf unreadable)"
  done > "$report_dir/animation-scales.txt"
  printf '%s=%s\n' "$error_dialog_setting" \
    "$(adb shell settings get global "$error_dialog_setting" 2>/dev/null || printf unreadable)" \
    > "$report_dir/interaction-settings.txt"
  adb devices -l > "$report_dir/adb-devices.txt" 2>&1 || true
  adb exec-out screencap -p > "$report_dir/screenshot.png" \
    2> "$report_dir/screenshot-error.txt" || true
  adb shell uiautomator dump /sdcard/auto-secretary-window.xml \
    > "$report_dir/ui-hierarchy-command.txt" 2>&1 || true
  adb pull /sdcard/auto-secretary-window.xml "$report_dir/ui-hierarchy.xml" \
    > "$report_dir/ui-hierarchy-pull.txt" 2>&1 || true
  adb logcat -d -v threadtime > "$report_dir/logcat.txt" 2>&1 || true
  adb shell getevent -lp > "$report_dir/input-devices.txt" 2>&1 || true
  adb shell dumpsys input > "$report_dir/dumpsys-input.txt" 2>&1 || true
  adb shell dumpsys display > "$report_dir/dumpsys-display.txt" 2>&1 || true
  adb shell dumpsys window > "$report_dir/dumpsys-window.txt" 2>&1 || true
  adb shell getprop > "$report_dir/device-properties.txt" 2>&1 || true
fi

exit "$status"
