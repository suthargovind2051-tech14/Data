#!/bin/bash
# Usage: test_on_emulator.sh FACE...   Best with one face per fresh emulator.
# Installs each APK on the connected Wear OS device, makes it the active face, and captures it awake and always-on.
mkdir -p shots
for i in $(seq 40); do adb shell dumpsys package com.google.android.wearable.app >/dev/null 2>&1 && break; sleep 3; done
adb shell dumpsys battery unplug; adb shell dumpsys battery set level 82          # otherwise the charging screen covers the face
adb shell settings put secure doze_always_on 1; adb shell settings put global ambient_enabled 1
adb shell settings put system screen_off_timeout 600000
sleep 25
key() { adb shell input keyevent "KEYCODE_$1"; }
state() { adb logcat -d | grep -o "State changed visible .*" | tail -1; }
# Switching faces over adb sometimes leaves the new one marked hidden; cycle the screen until Wear OS shows it.
until_state() { for try in 1 2 3 4 5 6; do [[ "$(state)" == *"$1"* ]] && return 0; key SLEEP; sleep 2; key WAKEUP; sleep 3; done; echo "NOT VISIBLE $f"; return 1; }
for f in "$@"; do
  apk=watchfaces/dist/$f.apk; adb logcat -c
  adb install -r "$apk" || { echo "INSTALL FAILED $f"; continue; }
  adb shell am broadcast -a com.google.android.wearable.app.DEBUG_SURFACE --es operation set-watchface --es watchFaceId "app.atelier.face.$f"
  sleep 4; until_state "visible [ true ] ambient [ false ]"; sleep 2
  for n in 1 2 3; do adb exec-out screencap -p > "shots/$f-$n.png"; sleep 1; done
  sleep 8; for n in 4 5; do adb exec-out screencap -p > "shots/$f-$n.png"; done    # loops must still be moving
  adb shell dumpsys meminfo com.google.wear.watchface.runtime > "shots/$f.mem"
  key SLEEP; sleep 4; adb exec-out screencap -p > "shots/$f-aod.png"; key WAKEUP; sleep 1
  adb logcat -d > "shots/$f.log"; echo "$f: $(grep -cE 'FATAL EXCEPTION|OutOfMemory' "shots/$f.log") crashes"
done
