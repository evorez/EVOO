#!/usr/bin/env bash
# Runs the instrumentation tests on the booted emulator. Test progress and crashes
# are streamed to a file, so a hung run still shows where it stopped.
set -uo pipefail

# A slow emulator's System UI often "isn't responding" just after boot, and that dialog
# would cover the app for the whole run. With dialogs hidden, the culprit is restarted.
adb shell settings put global hide_error_dialogs 1 || true
adb logcat -c || true
adb logcat -v time 'TestRunner:I' 'AndroidRuntime:E' 'ActivityManager:E' 'chromium:E' '*:S' > testlog.txt 2>/dev/null &
follower=$!
timeout 25m ./gradlew --no-configuration-cache :app:connectedDebugAndroidTest 2>&1 | tee build.log
status=${PIPESTATUS[0]}
kill "$follower" 2>/dev/null || true
# One moving walkthrough, with animations enabled, supplements the still screenshots.
if [[ "${1:-}" == "36" && "$status" -eq 0 ]]; then
  bash .github/scripts/record-welcome.sh || status=1
fi
# The release build gets a smoke test too, whether or not the tests passed.
bash .github/scripts/smoke.sh || status=1
exit "$status"
