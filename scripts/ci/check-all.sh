#!/usr/bin/env bash
set -euo pipefail

repo_root=$(CDPATH='' cd -- "$(dirname -- "$0")/../.." && pwd)
cd "$repo_root"

python3 -m unittest discover -s scripts/ci -p 'test_*.py' -v
python3 -m unittest discover -s scripts/release -p 'test_*.py' -v
# Incremental APK packaging can leave the old dex's space in the ZIP.
# Measure the same freshly packaged artifacts as the release build.
rm -f app/build/outputs/apk/debug/app-debug.apk \
  app/build/outputs/apk/release/app-release-unsigned.apk
./gradlew :core-domain:test --rerun :today-core:test --rerun \
  :app:testInstrumentationUnitTest --rerun \
  lintDebug assembleDebug assembleInstrumentation \
  assembleInstrumentationAndroidTest assembleRelease
./scripts/ci/verify-instrumentation-identity.sh
python3 scripts/ci/check-assistant-apk.py app/build/outputs/apk/debug/app-debug.apk 10
python3 scripts/ci/check-assistant-apk.py app/build/outputs/apk/release/app-release-unsigned.apk 8
test "$(du -cb app/src/main/res/font/*.ttf | tail -1 | cut -f1)" -lt 1677722
