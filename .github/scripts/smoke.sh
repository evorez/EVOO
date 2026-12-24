#!/usr/bin/env bash
# Installs a build on the booted emulator (the preview one, shrunk by R8 like a
# release, unless SMOKE_APK and SMOKE_PACKAGE say otherwise) and checks what shrinking can break: starting, opening a link and
# restoring the tab after the process is gone. Reports start-up time and memory.
set -uo pipefail

apk=${SMOKE_APK:-app/build/outputs/apk/preview/app-preview.apk}
package=${SMOKE_PACKAGE:-in.evorez.browser.preview}
activity=$package/in.evorez.browser.MainActivity
api=$(adb shell getprop ro.build.version.sdk | tr -d '\r')
# Next to the instrumentation screenshots, so they are published with them.
out=app/build/outputs/connected_android_test_additional_output/smoke
site=$(mktemp -d)
mkdir -p "$out"
# A background colour of its own, so a screenshot proves the page was drawn.
printf '<!doctype html><meta name="viewport" content="width=device-width,initial-scale=1"><title>EVO smoke page</title><body style="background:#1f8a5b"><h1>EVO smoke page</h1>\n' > "$site/index.html"
python3 -m http.server 8765 --directory "$site" > /dev/null 2>&1 &
server=$!
trap 'kill "$server" 2>/dev/null' EXIT

encode() { sed -e 's/%/%25/g' -e 's/\r//g' | awk '{ printf "%s%%0A", $0 }'; }

fail() {
  adb exec-out screencap -p > "$out/smoke-failed-api$api.png" || true
  # What was on screen and on top, so a failure can be diagnosed from the
  # annotation alone (the screenshot itself is uploaded with the job).
  adb shell uiautomator dump /sdcard/smoke-fail.xml > /dev/null 2>&1 || true
  echo "::error title=release smoke test (API $api)::$1%0A$(adb shell cat /sdcard/smoke-fail.xml 2>/dev/null | tr -d '\r' | head -c 2500 | encode)%0A---TOP---%0A$(adb shell dumpsys activity activities 2>/dev/null | grep -m1 ResumedActivity | encode)%0A---EXIT---%0A$(adb shell dumpsys activity exit-info "$package" 2>/dev/null | head -30 | encode)%0A---LOG---%0A$(adb logcat -d -v brief AndroidRuntime:E ActivityManager:E lowmemorykiller:E libc:E DEBUG:E '*:S' | grep -v '^---' | tail -40 | encode)"
  exit 1
}

# Waits until the screen has [text], as the accessibility tree reports it.
# Searches use here-strings: with pipefail, grep -q closing a pipe early would fail it.
# Generous: shared runners boot and start apps at very varying speeds.
shows() {
  for _ in $(seq 1 75); do
    adb shell uiautomator dump /sdcard/smoke.xml > /dev/null 2>&1
    grep -qF "$1" <<< "$(adb shell cat /sdcard/smoke.xml 2> /dev/null)" && return 0
    sleep 1
  done
  return 1
}

# Waits until the middle of the screen has the page's background colour.
drawn() {
  for _ in $(seq 1 40); do
    adb exec-out screencap > "$site/screen.raw"
    python3 - "$site/screen.raw" <<'PY' && return 0
import struct, sys
data = open(sys.argv[1], "rb").read()
width, height = struct.unpack_from("<II", data)
start = len(data) - width * height * 4  # after a header of 12 or 16 bytes
pixel = data[start + (height // 2 * width + width // 2) * 4:][:3]
sys.exit(0 if all(abs(a - b) <= 12 for a, b in zip(pixel, (0x1f, 0x8a, 0x5b))) else 1)
PY
    sleep 1
  done
  return 1
}

# A cold start, from the launcher or with a link; prints the time Android measured.
start() {
  local result
  result=$(adb shell am start -W -n "$activity" "$@" | tr -d '\r')
  grep -q '^Status: ok' <<< "$result" || fail "Could not start the app: $(encode <<< "$result")"
  sed -n 's/^TotalTime: //p' <<< "$result"
}

# Emulators under load occasionally lose the app process in the first seconds
# (the launcher ends up on top, with no crash in the log). One relaunch from
# the launcher: the tab from the link is already saved by then, and the
# checks that follow judge the relaunch exactly like the first start.
ensureForeground() {
  sleep 2
  if ! adb shell dumpsys activity activities 2>/dev/null | grep -m1 topResumedActivity | grep -q "$package"; then
    start -a android.intent.action.MAIN -c android.intent.category.LAUNCHER > /dev/null || true
    sleep 2
  fi
}

adb uninstall "$package" > /dev/null 2>&1
adb install -r "$apk" || fail "$apk did not install"
adb logcat -c || true

# A link from another app, into a fresh install.
first=$(start -a android.intent.action.VIEW -d http://10.0.2.2:8765/) || { echo "$first"; exit 1; }
ensureForeground
shows 'Address: 10.0.2.2' || fail "The link did not open"
drawn || fail "The page was not shown"
adb exec-out screencap -p > "$out/smoke-page-api$api.png"
memory=$(adb shell dumpsys meminfo "$package" | tr -d '\r' | awk '/TOTAL PSS:/ { print $3; exit } /^ *TOTAL / { print $2; exit }')

# The tab comes back after the app is stopped and its process killed.
adb shell input keyevent KEYCODE_HOME
sleep 2
adb shell am force-stop "$package"
cold=$(start -a android.intent.action.MAIN -c android.intent.category.LAUNCHER) || { echo "$cold"; exit 1; }
ensureForeground
shows 'Address: 10.0.2.2' || fail "The tab was not restored"
drawn || fail "The restored tab did not show its page"
adb exec-out screencap -p > "$out/smoke-restored-api$api.png"

# Two more cold starts, for a steadier figure.
times=$cold
for _ in 1 2; do
  adb shell am force-stop "$package"
  again=$(start -a android.intent.action.MAIN -c android.intent.category.LAUNCHER) || { echo "$again"; exit 1; }
  times="$times $again"
  sleep 3
done

grep -qF "$package" <<< "$(adb logcat -d -v brief AndroidRuntime:E '*:S')" && fail "The app crashed"
echo "::notice title=release smoke test (API $api)::Passed. Cold start with a link ${first} ms; from the launcher ${times// / ms, } ms; memory after loading a page ${memory:-?} KB (emulator figures)."
