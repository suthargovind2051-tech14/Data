#!/bin/bash
# Installs each APK on the connected Wear OS device, makes it the active face, and screenshots it.
mkdir -p shots
for i in $(seq 40); do adb shell dumpsys package com.google.android.wearable.app >/dev/null 2>&1 && break; sleep 3; done
adb shell dumpsys battery unplug; adb shell dumpsys battery set level 82; adb shell settings put secure doze_always_on 1; adb shell settings put global ambient_enabled 1   # otherwise the charging screen covers the face
adb shell settings put system screen_off_timeout 600000
sleep 25
for apk in watchfaces/dist/*.apk; do
  f=$(basename "$apk" .apk); adb logcat -c
  adb install -r "$apk" || { echo "INSTALL FAILED $f"; continue; }
  adb shell am broadcast -a com.google.android.wearable.app.DEBUG_SURFACE --es operation set-watchface --es watchFaceId "app.atelier.face.$f"
  sleep 5; adb shell input keyevent KEYCODE_SLEEP; sleep 5; adb exec-out screencap -p > "shots/$f-aod.png"   # always-on view
  adb shell input keyevent KEYCODE_WAKEUP; sleep 4
  for n in 1 2 3; do adb exec-out screencap -p > "shots/$f-$n.png"; sleep 1; done
  adb shell dumpsys meminfo com.google.wear.watchface.runtime > "shots/$f.mem"
  adb logcat -d > "shots/$f.log"; grep -iE "watchface|wff|dwf" "shots/$f.log" | grep -iE " E | W |exception|error" | head -15
done
