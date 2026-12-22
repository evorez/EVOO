#!/usr/bin/env bash
# Runs the instrumentation tests on the booted emulator. Test progress and crashes
# are streamed to a file, so a hung run still shows where it stopped.
set -uo pipefail

adb logcat -c || true
adb logcat -v time 'TestRunner:I' 'AndroidRuntime:E' 'ActivityManager:E' 'chromium:E' '*:S' > testlog.txt 2>/dev/null &
follower=$!
timeout 25m ./gradlew --no-configuration-cache :app:connectedDebugAndroidTest 2>&1 | tee build.log
status=${PIPESTATUS[0]}
kill "$follower" 2>/dev/null || true
exit "$status"
