#!/bin/bash
# Runs inside the Android emulator job: installs the APK, walks through the main
# screens and saves screenshots + error logs into ./screens for review.
set -u
OUT=screens
mkdir -p "$OUT"
PKG=com.ipopulse.app
APK=$(ls apk/*.apk | head -1)

# Dismiss any system "isn't responding" dialog so it never covers the app.
dismiss() {
  adb shell uiautomator dump /sdcard/ui.xml >/dev/null 2>&1
  adb pull /sdcard/ui.xml /tmp/ui.xml >/dev/null 2>&1
  if grep -q "isn't responding\|has stopped\|keeps stopping" /tmp/ui.xml 2>/dev/null; then
    python3 - <<'PY'
import re, subprocess
xml = open('/tmp/ui.xml', encoding='utf-8', errors='ignore').read()
for label in ('Wait', 'Close app', 'OK'):
    m = re.search(r'text="%s"[^>]*bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"' % label, xml)
    if m:
        x1, y1, x2, y2 = map(int, m.groups())
        subprocess.run(['adb', 'shell', 'input', 'tap', str((x1 + x2) // 2), str((y1 + y2) // 2)])
        print('dismissed dialog via', label); break
PY
    sleep 1
  fi
}

shot() { sleep "${2:-3}"; dismiss; adb exec-out screencap -p > "$OUT/$1.png"; echo "shot $1"; }

# Tap the centre of the first on-screen element whose text/description matches.
tap_text() {
  dismiss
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
    if (t and t.group(1) == want) or (d and d.group(1) == want):
        x1, y1, x2, y2 = map(int, b.groups()); hits.append(((x1 + x2) // 2, (y1 + y2) // 2))
if hits and (nth == -1 or len(hits) > nth):
    x, y = hits[nth]; subprocess.run(['adb', 'shell', 'input', 'tap', str(x), str(y)]); print('tapped', want, x, y)
else:
    print('NOT FOUND', want)
PY
}

swipe_up() { adb shell input swipe 540 1900 540 700 400; }

adb shell settings put global hide_error_dialogs 1 || true
sleep 15
adb install -r "$APK"
adb shell pm grant $PKG android.permission.POST_NOTIFICATIONS || true
adb logcat -c
adb shell am start -n $PKG/.MainActivity
shot 01-home-loading 6
shot 02-home 45
tap_text "Upcoming"; shot 03-upcoming
tap_text "Past"; shot 04-past 4
tap_text "Issue price" 0; shot 05-past-detail 10
swipe_up; shot 06-past-detail-2
adb shell input keyevent KEYCODE_BACK; sleep 2
tap_text "Open"; sleep 2
tap_text "Price" 0; shot 07-detail 12
swipe_up; shot 08-detail-2
swipe_up; shot 09-detail-3
swipe_up; shot 10-detail-4
adb shell input keyevent KEYCODE_BACK; sleep 2
tap_text "Allotment" -1; shot 11-allotment
tap_text "Account" -1; shot 12-account
tap_text "Back up to Google Drive"; shot 13-drive-picker 6
adb shell input keyevent KEYCODE_BACK; sleep 3
swipe_up; shot 14-account-2
swipe_up; shot 15-account-3
tap_text "Dark"; sleep 2
tap_text "IPOs" -1; shot 16-home-dark 4
tap_text "Price" 0; shot 17-detail-dark 8
adb shell input keyevent KEYCODE_BACK; sleep 1
tap_text "Account" -1; sleep 2; swipe_up; swipe_up; tap_text "Light"; sleep 1
adb shell uiautomator dump /sdcard/ui.xml >/dev/null 2>&1; adb pull /sdcard/ui.xml "$OUT/last-ui.xml" >/dev/null 2>&1
adb logcat -d -v brief AndroidRuntime:E System.err:W "*:S" > "$OUT/logcat-errors.txt" || true
adb logcat -d -v brief | grep -iE "ipopulse|FATAL" | tail -300 > "$OUT/logcat-app.txt" || true
ls -la "$OUT"
