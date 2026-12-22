#!/usr/bin/env bash
# Installs the preview build (R8 and resource shrinking, as released) on the booted
# emulator and checks what shrinking can break: starting, opening a link and
# restoring the tab after the process is gone. Reports start-up time and memory.
set -uo pipefail

package=in.evorez.browser.preview
activity=$package/in.evorez.browser.MainActivity
api=$(adb shell getprop ro.build.version.sdk | tr -d '\r')
# Next to the instrumentation screenshots, so they are published with them.
out=app/build/outputs/connected_android_test_additional_output/smoke
site=$(mktemp -d)
mkdir -p "$out"
printf '<!doctype html><meta name="viewport" content="width=device-width,initial-scale=1"><title>EVO smoke page</title><h1>EVO smoke page</h1>\n' > "$site/index.html"
python3 -u -m http.server 8765 --directory "$site" > smoke-server.log 2>&1 &
server=$!
trap 'kill "$server" 2>/dev/null' EXIT

encode() { sed -e 's/%/%25/g' -e 's/\r//g' | awk '{ printf "%s%%0A", $0 }'; }

fail() {
  adb exec-out screencap -p > "$out/smoke-failed-api$api.png" || true
  echo "::error title=release smoke test (API $api)::$1%0A$(adb logcat -d -v brief AndroidRuntime:E '*:S' | grep -v '^---' | tail -30 | encode)"
  exit 1
}

# Waits until the screen has [text], as the accessibility tree reports it.
# Searches use here-strings: with pipefail, grep -q closing a pipe early would fail it.
shows() {
  for _ in $(seq 1 40); do
    adb shell uiautomator dump /sdcard/smoke.xml > /dev/null 2>&1
    grep -qF "$1" <<< "$(adb shell cat /sdcard/smoke.xml 2> /dev/null)" && return 0
    sleep 1
  done
  return 1
}

requests() { grep -c '"GET / HTTP' smoke-server.log; }

# A cold start, from the launcher or with a link; prints the time Android measured.
start() {
  local result
  result=$(adb shell am start -W -n "$activity" "$@" | tr -d '\r')
  grep -q '^Status: ok' <<< "$result" || fail "Could not start the app: $(encode <<< "$result")"
  sed -n 's/^TotalTime: //p' <<< "$result"
}

adb uninstall "$package" > /dev/null 2>&1
adb install -r app/build/outputs/apk/preview/app-preview.apk || fail "The preview APK did not install"
adb logcat -c || true

# A link from another app, into a fresh install.
first=$(start -a android.intent.action.VIEW -d http://10.0.2.2:8765/) || { echo "$first"; exit 1; }
shows 'Address: 10.0.2.2' || fail "The link did not open"
[ "$(requests)" -ge 1 ] || fail "The page was never requested"
sleep 3
adb exec-out screencap -p > "$out/smoke-page-api$api.png"
memory=$(adb shell dumpsys meminfo "$package" | tr -d '\r' | awk '/TOTAL PSS:/ { print $3; exit } /^ *TOTAL / { print $2; exit }')

# The tab comes back after the app is stopped and its process killed.
adb shell input keyevent KEYCODE_HOME
sleep 2
adb shell am force-stop "$package"
before=$(requests)
cold=$(start -a android.intent.action.MAIN -c android.intent.category.LAUNCHER) || { echo "$cold"; exit 1; }
shows 'Address: 10.0.2.2' || fail "The tab was not restored"
for _ in $(seq 1 20); do
  [ "$(requests)" -gt "$before" ] && break
  sleep 1
done
[ "$(requests)" -gt "$before" ] || fail "The restored tab did not load its page"
sleep 3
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
