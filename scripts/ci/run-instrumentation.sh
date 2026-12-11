#!/usr/bin/env bash
set -uo pipefail

api_level="${INSTRUMENTATION_API_LEVEL:-unknown}"
attempt="${INSTRUMENTATION_ATTEMPT:-1}"
report_root="${INSTRUMENTATION_REPORT_ROOT:-build/reports/instrumentation}"
report_dir="$report_root/api-$api_level/attempt-$attempt"
results_dir="${INSTRUMENTATION_RESULTS_DIR:-app/build/outputs/androidTest-results/connected}"
script_dir=$(CDPATH='' cd -- "$(dirname -- "$0")" && pwd)
test_class="${INSTRUMENTATION_TEST_CLASS:-}"
expected_selection="$test_class"
runner_exclusions=()
exact_evidence=()
complete_class="${INSTRUMENTATION_COMPLETE_CLASS:-false}"
if [ "${INSTRUMENTATION_FULL_SUITE:-false}" = true ]; then
  if [ -n "$test_class" ] || [ "$complete_class" = true ]; then
    echo 'Full native suite cannot use a class selector or complete class mode' >&2
    exit 45
  fi
  expected_selection=$(python3 "$script_dir/instrumentation_results.py" inventory \
    --source-root "$script_dir/../../app/src/androidTest") || exit 45
  exact_evidence=(--exact)
  # The legacy two-phase upgrade adapter is not a regular test; the signed gate runs separately.
  runner_exclusions=(-Pandroid.testInstrumentationRunnerArguments.notClass=de.thonktank.autosecretary.UpgradePersistenceTest)
elif [ "$complete_class" = true ]; then
  expected_selection=$(python3 "$script_dir/instrumentation_results.py" inventory \
    --source-root "$script_dir/../../app/src/androidTest" --test-class "$test_class") || exit 45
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
gradle_arguments+=("${runner_exclusions[@]}")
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

# Temporary #500 diagnosis: retain selected errors from the whole native run,
# not just the circular logcat buffer after all tests have completed.
diagnostic_log_pid=
stop_diagnostic_log() {
  if [ -n "$diagnostic_log_pid" ]; then
    kill "$diagnostic_log_pid" 2>/dev/null || true
    wait "$diagnostic_log_pid" 2>/dev/null || true
    diagnostic_log_pid=
  fi
}
trap stop_diagnostic_log EXIT
if [ "$status" -eq 0 ]; then
  if [ "${INSTRUMENTATION_FULL_SUITE:-false}" = true ]; then
    adb logcat -b main -b system -b crash -v threadtime -T 1 \
      AndroidRuntime:E TodayViewModel:E FlowWakeScheduler:E FlowWakeWorker:E \
      ActivityTaskManager:E ActivityManager:E '*:S' \
      > "$report_dir/selected-errors.txt" 2>&1 &
    diagnostic_log_pid=$!
  fi
  "$gradle_executable" "${gradle_arguments[@]}"
  status=$?
  gradle_status=$status
  stop_diagnostic_log
fi

if [ "$status" -eq 0 ]; then
  python3 "$script_dir/instrumentation_results.py" verify --results "$results_dir" \
    --selection "$expected_selection" --api-level "$api_level" --report "$report_dir/test-results.json" "${exact_evidence[@]}" \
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
  if [ -f "$report_dir/selected-errors.txt" ]; then
    echo 'Selected Android errors (first and last 80 lines):' >&2
    head -n 80 "$report_dir/selected-errors.txt" >&2
    tail -n 80 "$report_dir/selected-errors.txt" >&2
  fi
  adb shell getevent -lp > "$report_dir/input-devices.txt" 2>&1 || true
  adb shell dumpsys input > "$report_dir/dumpsys-input.txt" 2>&1 || true
  adb shell dumpsys display > "$report_dir/dumpsys-display.txt" 2>&1 || true
  adb shell dumpsys window > "$report_dir/dumpsys-window.txt" 2>&1 || true
  adb shell getprop > "$report_dir/device-properties.txt" 2>&1 || true
else
  rm -f "$report_dir/selected-errors.txt"
fi

exit "$status"
