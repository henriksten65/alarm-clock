#!/bin/bash
# smoke.sh [--no-install] – a quick end-to-end check of the debug build on the running emulator:
# the app starts, all tabs open, and a 5-second timer really rings (ring screen, sound) and stops.
#
# It works on io.github.henriksten65.alarmclock.debug only and CLEARS ITS DATA before and after
# (that app holds test data only). The release app and com.example.alarmclock are not touched.
# With several emulators running, pick one: ANDROID_SERIAL=emulator-5556 tools/emulator/smoke.sh
set -euo pipefail
cd "$(dirname "$0")/../.."
ADB=${ANDROID_HOME:-$HOME/Android/Sdk}/platform-tools/adb
UI="python3 tools/emulator/ui.py"
PKG=io.github.henriksten65.alarmclock.debug
export JAVA_HOME=${JAVA_HOME:-/mnt/data2/dev/android-studio/jbr}

fail() { echo "SMOKE FAIL: $*" >&2; echo "on screen:" >&2; $UI dump >&2 || true; $ADB shell pm clear $PKG >/dev/null || true; exit 1; }
step() { echo "· $*"; }
# Taps the button labelled $1 (see ui.py), or fails showing what is on screen.
tap() { $UI tap "$@" || fail "couldn't tap \"$1\""; }
# Waits up to $2 seconds for the text $1 on screen.
wait_for() { for _ in $(seq "$2"); do $UI has "$1" && return 0; sleep 1; done; return 1; }
top() { $ADB shell dumpsys activity activities | grep -m1 -E "topResumedActivity|mResumedActivity"; }

[ "${1:-}" = --no-install ] || { step "installing the debug build"; ./gradlew -q installDebug; }
$ADB shell pm clear $PKG >/dev/null
# Android 13+ only; older versions have no such permission.
[ "$($ADB shell getprop ro.build.version.sdk | tr -d '\r')" -ge 33 ] && $ADB shell pm grant $PKG android.permission.POST_NOTIFICATIONS
$ADB logcat -c

step "starting the app"
$ADB shell am start -n $PKG/io.github.henriksten65.alarmclock.MainActivity >/dev/null
wait_for "Alarms" 10 || fail "the alarm list didn't appear"

for tab in Stopwatch Timer; do
    step "opening the $tab tab"
    tap "$tab"; sleep 1
    $ADB shell pidof $PKG >/dev/null || fail "the app crashed on the $tab tab"
done

step "starting a 5-second timer"
$UI has "Add timer" && { tap "Add timer"; sleep 1; }
tap 5; tap Start
for _ in $(seq 20); do top | grep -q RingActivity && break; sleep 1; done
top | grep -q RingActivity || fail "the ring screen didn't open"
# "Time's up" with the timer's name below it, as separate texts (since 3.18).
wait_for "0:05 timer" 5 && $UI has "Time's up" || fail "the ring screen doesn't say what rang"
$ADB shell dumpsys audio | grep -q "state:started.*usage=USAGE_ALARM" || fail "no alarm sound is playing"

step "stopping it"
tap Stop; sleep 2
$ADB shell dumpsys activity services $PKG | grep -q AlarmService && fail "still ringing after Stop"

$ADB logcat -d | grep -q "FATAL EXCEPTION" && fail "a crash was logged (adb logcat)"
$ADB shell pm clear $PKG >/dev/null
echo "SMOKE OK"
