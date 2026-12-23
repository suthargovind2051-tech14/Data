#!/usr/bin/env bash
# Installs the app and its tests on the connected device or emulator, runs them, and collects what they saw in ./seen
cd "$(dirname "$0")/../.." || exit 1
A=CricketCoach/mobile/build/outputs/apk; P=com.cricketcoach; mkdir -p seen
adb install -r -g $A/debug/mobile-debug.apk && adb install -r -g $A/androidTest/debug/mobile-debug-androidTest.apk || exit 1
adb shell settings put global hide_error_dialogs 1; [ -n "$CI" ] && sleep 40 # let a fresh emulator settle
adb logcat -c
adb shell am instrument -w -r $P.test/androidx.test.runner.AndroidJUnitRunner | tee seen/result.txt | grep -E "^OK|FAILURES|INSTRUMENTATION_STATUS: (test|stack)|Tests run|Error|Exception" 
adb logcat -d > seen/log.txt; grep -E " SEEN |Recorder|AndroidRuntime" seen/log.txt | tail -60
adb pull /sdcard/Android/data/$P/files/seen seen/pictures > /dev/null
grep -q "^OK (" seen/result.txt
