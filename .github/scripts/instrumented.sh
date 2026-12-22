#!/usr/bin/env bash
# Runs the instrumentation tests on the booted emulator and keeps the crash log.
set -uo pipefail

adb logcat -c || true
./gradlew --no-configuration-cache :app:connectedDebugAndroidTest 2>&1 | tee build.log
status=${PIPESTATUS[0]}
adb logcat -d -v brief '*:E' > logcat.txt 2>/dev/null || true
exit "$status"
