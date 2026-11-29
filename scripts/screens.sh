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
  timeout 25 adb shell uiautomator dump /sdcard/ui.xml >/dev/null 2>&1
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

# If the app has left the foreground (and we didn't mean it to), bring it back.
ALLOW_OTHER=0
ensure_app() {
  [ "$ALLOW_OTHER" = "1" ] && return
  if ! adb shell dumpsys window | grep -E "mCurrentFocus" | grep -q "$PKG"; then
    echo "app not in front, relaunching"; adb shell am start -n $PKG/.MainActivity >/dev/null; sleep 3
  fi
}

shot() { sleep "${2:-3}"; dismiss; ensure_app; adb exec-out screencap -p > "$OUT/$1.png"; echo "shot $1"; }

# Tap the centre of the first on-screen element whose text/description matches.
tap_text() {
  dismiss
  ensure_app
  timeout 25 adb shell uiautomator dump /sdcard/ui.xml >/dev/null 2>&1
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

# Filters and search
tap_text "SME"; shot 03-filter-sme
tap_text "All"; sleep 1
tap_text "Search IPOs"; sleep 1; adb shell input text "crystal"; shot 04-search 3
adb shell input keyevent 111; tap_text "Clear search"; sleep 1

# Upcoming IPO page
tap_text "Upcoming"; shot 05-upcoming
tap_text "Price" 0; shot 06-upcoming-detail 10
swipe_up; shot 07-upcoming-detail-2
adb shell input keyevent KEYCODE_BACK; sleep 2

# Past / listed IPO page
tap_text "Past"; shot 08-past 3
tap_text "Issue price" 0; shot 09-listed-detail 10
swipe_up; shot 10-listed-detail-2
swipe_up; shot 11-listed-detail-3
adb shell input keyevent KEYCODE_BACK; sleep 2

# Open IPO page, full scroll, summary expand, mark applied
tap_text "Open"; sleep 2
tap_text "Price" 0; shot 12-open-detail 12
tap_text "Show all" 0 || true
python3 - <<'PY' >/dev/null 2>&1 || true
PY
timeout 25 adb shell uiautomator dump /sdcard/ui.xml >/dev/null 2>&1; adb pull /sdcard/ui.xml /tmp/ui.xml >/dev/null 2>&1
python3 - <<'PY'
import re, subprocess
xml = open('/tmp/ui.xml', encoding='utf-8', errors='ignore').read()
m = re.search(r'text="(Show all \d+ points)"[^>]*bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"', xml)
if m:
    x1, y1, x2, y2 = map(int, m.groups()[1:]); subprocess.run(['adb','shell','input','tap',str((x1+x2)//2),str((y1+y2)//2)]); print('expanded points')
PY
shot 13-open-detail-points 2
swipe_up; shot 14-open-detail-2
tap_text "I applied for this IPO"; shot 15-applied 2
swipe_up; shot 16-open-detail-3
swipe_up; shot 17-open-detail-4
swipe_up; shot 18-open-detail-5
swipe_up; shot 19-open-detail-6
adb shell input keyevent KEYCODE_BACK; sleep 2

# Account: add PANs (one valid, one invalid)
tap_text "Account" -1; shot 20-account
tap_text "Add a PAN card"; sleep 2
tap_text "Whose card (e.g. Me, Mom)"; adb shell input text "Me"
tap_text "PAN number"; adb shell input text "ABCDE1234F"
shot 21-add-pan 1
tap_text "Save PAN"; shot 22-pan-saved 2
tap_text "Add another PAN card"; sleep 2
tap_text "Whose card (e.g. Me, Mom)"; adb shell input text "Mom"
tap_text "PAN number"; adb shell input text "ABC12"
tap_text "Save PAN"; shot 23-pan-invalid 2
tap_text "Cancel"; sleep 1
ALLOW_OTHER=1; tap_text "Back up to Google Drive"; sleep 6; adb exec-out screencap -p > "$OUT/24-drive-picker.png"
adb shell input keyevent KEYCODE_BACK; sleep 3; ALLOW_OTHER=0
swipe_up; shot 25-account-2
tap_text "Send a test alert"; sleep 2
ALLOW_OTHER=1; adb shell cmd statusbar expand-notifications; sleep 2; adb exec-out screencap -p > "$OUT/26-notification.png"
adb shell cmd statusbar collapse; sleep 1; ALLOW_OTHER=0
swipe_up; shot 27-account-3

# Allotment tab with a PAN saved, then the checker on a real registrar page
tap_text "Allotment" -1; shot 28-allotment 3
tap_text "Check 1 PAN card" 0; ALLOW_OTHER=0; shot 29-checker 20
adb shell input keyevent KEYCODE_BACK; sleep 2

# Dark mode
tap_text "Account" -1; sleep 2; swipe_up; swipe_up; tap_text "Dark"; sleep 2
tap_text "IPOs" -1; shot 30-home-dark 4
tap_text "Price" 0; shot 31-detail-dark 8
adb shell input keyevent KEYCODE_BACK; sleep 1
tap_text "Allotment" -1; shot 32-allotment-dark 3
tap_text "Account" -1; sleep 2; swipe_up; swipe_up; tap_text "Light"; sleep 1
timeout 25 adb shell uiautomator dump /sdcard/ui.xml >/dev/null 2>&1; adb pull /sdcard/ui.xml "$OUT/last-ui.xml" >/dev/null 2>&1
adb logcat -d -v brief AndroidRuntime:E System.err:W "*:S" > "$OUT/logcat-errors.txt" || true
adb logcat -d -v brief | grep -iE "ipopulse|FATAL" | tail -300 > "$OUT/logcat-app.txt" || true
ls -la "$OUT"
