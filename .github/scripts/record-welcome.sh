#!/usr/bin/env bash
# Capture the welcome walkthrough on the already-booted API 36 emulator.
set -euo pipefail
mkdir -p recordings
screenshot_output=app/build/outputs/connected_android_test_additional_output
screenshot_backup="${RUNNER_TEMP:-/tmp}/evo-welcome-screenshots"
screenshots_restored=0
restore_screenshots() {
  if [[ "$screenshots_restored" -eq 0 && -d "$screenshot_backup/connected_android_test_additional_output" ]]; then
    rm -rf "$screenshot_output"
    mv "$screenshot_backup/connected_android_test_additional_output" "$screenshot_output"
    screenshots_restored=1
  fi
}
restore_animation_scales() {
  adb shell settings put global window_animation_scale 0 || true
  adb shell settings put global transition_animation_scale 0 || true
  adb shell settings put global animator_duration_scale 0 || true
}
trap 'restore_screenshots; restore_animation_scales' EXIT
adb shell settings put global window_animation_scale 1
adb shell settings put global transition_animation_scale 1
adb shell settings put global animator_duration_scale 1
if [[ -d "$screenshot_output" ]]; then
  mkdir -p "$screenshot_backup"
  cp -a "$screenshot_output" "$screenshot_backup/"
fi
adb shell rm -f /sdcard/evo-welcome.mp4
adb shell 'nohup screenrecord --time-limit 180 --bit-rate 2500000 /sdcard/evo-welcome.mp4 >/sdcard/evo-welcome-record.log 2>&1 </dev/null &'
sleep 2
set +e
./gradlew --no-configuration-cache \
  :app:connectedDebugAndroidTest \
  -Pandroid.testInstrumentationRunnerArguments.class=in.evorez.browser.ScreensTest#theWelcomeSetsUpTheBrowserOnce \
  2>&1 | tee recordings/welcome-instrumentation.txt
status=${PIPESTATUS[0]}
set -e
# The filtered Gradle run replaces its instrumentation-output folder; keep the full suite.
restore_screenshots
# SIGINT finalizes the MP4 container instead of leaving an unplayable partial file.
adb shell 'p=$(pidof screenrecord); [ -z "$p" ] || kill -INT $p' || true
sleep 2
adb pull /sdcard/evo-welcome.mp4 recordings/welcome-api36.mp4
if [[ $status -ne 0 ]]; then
  echo 'Welcome walkthrough instrumentation failed' >&2
  exit 1
fi
if [[ ! -s recordings/welcome-api36.mp4 ]]; then
  echo 'Welcome walkthrough recording is empty' >&2
  exit 1
fi
echo "Welcome recording ready: recordings/welcome-api36.mp4"
