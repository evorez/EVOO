#!/usr/bin/env bash
# Capture the welcome walkthrough on the already-booted API 36 emulator.
set -euo pipefail
mkdir -p recordings
test_outputs=(
  app/build/outputs/connected_android_test_additional_output
  app/build/outputs/androidTest-results
  app/build/reports/androidTests
)
test_output_backup="${RUNNER_TEMP:-/tmp}/evo-welcome-test-outputs"
test_outputs_restored=0
restore_test_outputs() {
  if [[ "$test_outputs_restored" -eq 1 ]]; then return; fi
  for output in "${test_outputs[@]}"; do
    if [[ -d "$test_output_backup/$output" ]]; then
      rm -rf "$output"
      mv "$test_output_backup/$output" "$output"
    fi
  done
  test_outputs_restored=1
}
restore_animation_scales() {
  adb shell settings put global window_animation_scale 0 || true
  adb shell settings put global transition_animation_scale 0 || true
  adb shell settings put global animator_duration_scale 0 || true
}
trap 'restore_test_outputs; restore_animation_scales' EXIT
adb shell settings put global window_animation_scale 1
adb shell settings put global transition_animation_scale 1
adb shell settings put global animator_duration_scale 1
rm -rf "$test_output_backup"
for output in "${test_outputs[@]}"; do
  if [[ -d "$output" ]]; then
    mkdir -p "$test_output_backup/$(dirname "$output")"
    cp -a "$output" "$test_output_backup/$(dirname "$output")/"
  fi
done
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
# The filtered Gradle run replaces the full suite's reports and screenshots; restore them.
restore_test_outputs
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
