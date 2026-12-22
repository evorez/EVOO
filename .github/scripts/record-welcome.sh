#!/usr/bin/env bash
# Capture the welcome walkthrough on the already-booted API 36 emulator.
set -euo pipefail
mkdir -p recordings
adb shell settings put global window_animation_scale 1
adb shell settings put global transition_animation_scale 1
adb shell settings put global animator_duration_scale 1
adb shell rm -f /sdcard/evo-welcome.mp4
adb shell 'nohup screenrecord --time-limit 45 --bit-rate 2500000 /sdcard/evo-welcome.mp4 >/sdcard/evo-welcome-record.log 2>&1 </dev/null &'
sleep 2
set +e
adb shell am instrument -w \
  -e class 'in.evorez.browser.ScreensTest#theWelcomeSetsUpTheBrowserOnce' \
  in.evorez.browser.debug.test/androidx.test.runner.AndroidJUnitRunner \
  | tee recordings/welcome-instrumentation.txt
status=${PIPESTATUS[0]}
set -e
# SIGINT finalizes the MP4 container instead of leaving an unplayable partial file.
adb shell 'p=$(pidof screenrecord); [ -z "$p" ] || kill -INT $p' || true
sleep 2
adb pull /sdcard/evo-welcome.mp4 recordings/welcome-api36.mp4
if [[ $status -ne 0 ]] || ! grep -q 'OK (1 test)' recordings/welcome-instrumentation.txt; then
  echo 'Welcome walkthrough instrumentation failed' >&2
  exit 1
fi
if [[ ! -s recordings/welcome-api36.mp4 ]]; then
  echo 'Welcome walkthrough recording is empty' >&2
  exit 1
fi
.github/scripts/publish-blob.sh recordings/welcome-api36.mp4
