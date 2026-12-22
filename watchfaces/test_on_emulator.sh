#!/bin/bash
# Installs each APK on the connected Wear OS device, makes it the active face, and screenshots it.
mkdir -p shots
for i in $(seq 40); do adb shell dumpsys package com.google.android.wearable.app >/dev/null 2>&1 && break; sleep 3; done
sleep 25
for apk in watchfaces/dist/*.apk; do
  f=$(basename "$apk" .apk); adb logcat -c
  adb install -r "$apk" || { echo "INSTALL FAILED $f"; continue; }
  adb shell am broadcast -a com.google.android.wearable.app.DEBUG_SURFACE --es operation set-watchface --es watchFaceId "app.atelier.face.$f"
  sleep 12; adb shell input keyevent KEYCODE_WAKEUP; sleep 2
  adb exec-out screencap -p > "shots/$f-1.png"; sleep 2; adb exec-out screencap -p > "shots/$f-2.png"
  adb logcat -d > "shots/$f.log"; grep -iE "watchface|wff|dwf" "shots/$f.log" | grep -iE " E | W |exception|error" | head -15
done
