#!/bin/bash
# Runs inside the Android emulator job: installs the APK, walks through the main
# screens and saves screenshots + error logs into ./screens for review.
set -u
OUT=screens
mkdir -p "$OUT"
PKG=com.ipopulse.app
APK=$(ls apk/*.apk | head -1)

shot() { sleep "${2:-3}"; adb exec-out screencap -p > "$OUT/$1.png"; echo "shot $1"; }

# Tap the centre of the first on-screen element whose text/description matches.
tap_text() {
  adb shell uiautomator dump /sdcard/ui.xml >/dev/null 2>&1
  adb pull /sdcard/ui.xml /tmp/ui.xml >/dev/null 2>&1
  python3 - "$1" "${2:-0}" <<'PY'
import re, subprocess, sys
want, nth = sys.argv[1], int(sys.argv[2])
xml = open('/tmp/ui.xml', encoding='utf-8', errors='ignore').read()
hits = []
for m in re.finditer(r'<node [^>]*>', xml):
    n = m.group(0)
    t = re.search(r' text="([^"]*)"', n); d = re.search(r'content-desc="([^"]*)"', n)
    b = re.search(r'bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"', n)
    if not b: continue
    if (t and t.group(1).startswith(want)) or (d and d.group(1).startswith(want)):
        x1, y1, x2, y2 = map(int, b.groups()); hits.append(((x1 + x2) // 2, (y1 + y2) // 2))
if len(hits) > nth:
    x, y = hits[nth]; subprocess.run(['adb', 'shell', 'input', 'tap', str(x), str(y)]); print('tapped', want, x, y)
else:
    print('NOT FOUND', want)
PY
}

swipe_up() { adb shell input swipe 540 1900 540 700 400; }

adb install -r "$APK"
adb shell pm grant $PKG android.permission.POST_NOTIFICATIONS || true
adb logcat -c
adb shell am start -n $PKG/.MainActivity
shot 01-home-loading 8
shot 02-home 40
tap_text "Upcoming"; shot 03-upcoming
tap_text "Past"; shot 04-past
tap_text "Ongoing"; sleep 2
tap_text "GMP" 0; shot 05-detail 12
swipe_up; shot 06-detail-2
swipe_up; shot 07-detail-3
swipe_up; shot 08-detail-4
adb shell input keyevent KEYCODE_BACK; sleep 2
tap_text "Allotment"; shot 09-allotment
tap_text "PANs"; shot 10-pans
swipe_up; shot 11-pans-settings
adb shell uiautomator dump /sdcard/ui.xml >/dev/null 2>&1; adb pull /sdcard/ui.xml "$OUT/last-ui.xml" >/dev/null 2>&1
adb logcat -d -v brief AndroidRuntime:E System.err:W "*:S" > "$OUT/logcat-errors.txt" || true
adb logcat -d -v brief | grep -iE "ipopulse|FATAL" | tail -300 > "$OUT/logcat-app.txt" || true
ls -la "$OUT"
