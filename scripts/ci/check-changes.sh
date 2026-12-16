#!/usr/bin/env bash
set -euo pipefail
repo_root=$(CDPATH='' cd -- "$(dirname -- "$0")/../.." && pwd)
cd "$repo_root"

usage() {
  echo 'Usage: check-changes.sh [BASE_COMMIT|--all|--profile docs|host|full [--build-only]]' >&2
  exit 2
}

build_only=false
case "${1:-}" in
  --profile)
    [ "$#" -ge 2 ] && [ "$#" -le 3 ] || usage
    profile="$2"
    if [ "$#" -eq 3 ]; then
      [ "$3" = --build-only ] && [ "$profile" = full ] || usage
      build_only=true
    fi
    ;;
  --all)
    [ "$#" -eq 1 ] || usage
    scope=$(python3 scripts/ci/change_scope.py --all)
    printf '%s\n' "$scope"
    profile=$(printf '%s\n' "$scope" | sed -n 's/^verification_profile=//p')
    ;;
  *)
    [ "$#" -le 1 ] || usage
    scope=$(python3 scripts/ci/change_scope.py --base "${1:-origin/main}" --working-tree)
    printf '%s\n' "$scope"
    profile=$(printf '%s\n' "$scope" | sed -n 's/^verification_profile=//p')
    ;;
esac
case "$profile" in docs|host|full) ;; *) usage ;; esac

if [ "$build_only" = false ]; then
  python3 -m unittest discover -s scripts/ci -p 'test_*.py' -v
  python3 -m unittest discover -s scripts/release -p 'test_*.py' -v
  if [ "$profile" != docs ]; then
    ./gradlew :core-domain:test :today-core:test :app:testInstrumentationUnitTest
  fi
fi
if [ "$profile" = full ]; then
  if [ "$build_only" = true ] && [ "${GITHUB_ACTIONS:-}" = true ] && [ "${INSTRUMENTATION_API_LEVEL:-}" = 37.0 ]; then
    ./gradlew :app:assembleInstrumentation -PversionCode=1
    mkdir -p build
    cp app/build/outputs/apk/instrumentation/app-instrumentation.apk build/boot523-v1.apk
  fi
  # Measure freshly packaged artifacts, not stale dex space in an old ZIP.
  rm -f app/build/outputs/apk/debug/app-debug.apk \
    app/build/outputs/apk/release/app-release-unsigned.apk
  ./gradlew lintDebug assembleDebug assembleInstrumentation \
    assembleInstrumentationAndroidTest assembleRelease
  ./scripts/ci/verify-instrumentation-identity.sh
  python3 scripts/ci/check-assistant-apk.py app/build/outputs/apk/debug/app-debug.apk 10
  python3 scripts/ci/check-assistant-apk.py app/build/outputs/apk/release/app-release-unsigned.apk 8
  test "$(du -cb app/src/main/res/font/*.ttf | tail -1 | cut -f1)" -lt 1677722
fi
