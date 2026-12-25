"""Uses the release build on an emulator the way a person would, and checks what only a real Android can show:
the shrunk app runs, an update keeps the login, and the backup reminders ring with the app closed, once, and after a restart."""
import json, os, re, subprocess, sys, time, xml.etree.ElementTree as ET
from datetime import datetime, timedelta, timezone

apks, demo, out = sys.argv[1], json.load(open(sys.argv[2])), sys.argv[3]
os.makedirs(out, exist_ok=True)
P, results = 'app.cricfy', []

def adb(*a, t=60, ok=True):
    r = subprocess.run(['adb', *a], capture_output=True, text=True, timeout=t)
    if ok and r.returncode: print('adb', a, r.stdout[-300:], r.stderr[-300:])
    return r.stdout
def sh(c, t=60): return adb('shell', c, t=t, ok=False)
def shot(n):
    with open(f'{out}/{n}.png', 'wb') as f: f.write(subprocess.run(['adb', 'exec-out', 'screencap', '-p'], capture_output=True, timeout=60).stdout)
def nodes():
    for _ in range(4):
        sh('uiautomator dump /sdcard/u.xml'); x = sh('cat /sdcard/u.xml')
        try: return list(ET.fromstring(x[x.index('<?xml'):] if '<?xml' in x else x).iter('node'))
        except Exception: time.sleep(1)
    return []
def match(n, t): return t.lower() in (n.get('text', '') + ' ' + n.get('content-desc', '')).lower()
def find(t, sec=25, exact=False):
    end = time.time() + sec
    while time.time() < end:
        l = [n for n in nodes() if (t in (n.get('text'), n.get('content-desc')) if exact else match(n, t))]
        if l: return l[-1]
        time.sleep(.6)
    raise AssertionError(f'never saw "{t}". On screen: ' + ' | '.join(filter(None, (n.get('text') or n.get('content-desc') for n in nodes())))[:900])
def tap(t, exact=True, **k):
    a, b, c, d = map(int, re.findall(r'\d+', find(t, exact=exact, **k).get('bounds'))); sh(f'input tap {(a + c) // 2} {(b + d) // 2}'); time.sleep(.8)
def go(where): sh(f"am start -n {P}/.MainActivity -a android.intent.action.VIEW -d 'cricfy://go/{where}'"); time.sleep(1.2)
def check(name):
    def wrap(f):
        try: f(); results.append((True, name, '')); print('ok  ', name, flush=True)
        except Exception as e:
            results.append((False, name, str(e))); print('FAIL', name, e, flush=True)
            try: shot('fail-' + re.sub(r'\W+', '-', name)[:40])
            except Exception: pass
    return wrap
def notes(): return sh('dumpsys notification --noredact')
def set_clock(t): sh('settings put global auto_time 0'); sh('date ' + t.astimezone(timezone.utc).strftime('%m%d%H%M%Y.%S') + '; am broadcast -a android.intent.action.TIME_SET > /dev/null 2>&1')

adb('root'); time.sleep(3); adb('wait-for-device'); sh('setprop persist.sys.timezone Asia/Kolkata'); sh('settings put system screen_off_timeout 1800000'); adb('logcat', '-c')

@check('The release build installs and opens')
def _():
    print(adb('install', '-r', f'{apks}/v1.apk', t=180)); sh(f'am start -n {P}/.MainActivity'); find('Create account', 60); time.sleep(2); shot('01-welcome')

@check('Log in and see the matches')
def _():
    tap('Log in'); tap('Username'); sh('input text arjun_11'); tap('Password'); sh('input text cover-drive-77'); sh('input keyevent 66'); find('Green Galaxy', 40); time.sleep(1.5); shot('02-home')
    if int(sh('getprop ro.build.version.sdk')) >= 33: sh(f'pm grant {P} android.permission.POST_NOTIFICATIONS')

@check('Every screen opens')
def _():
    for n, (to, text) in enumerate([('money', 'You owe'), ('friends', 'Meera'), ('venues', 'Smash Arena'), (f"match/{demo['next']}", 'You host this match'), ('plan', 'Plan a match'), (f"bill/{demo['over']}", 'Who played'), (f"review/{demo['pay']}", 'To check'), (f"pay/{demo['owe']}", 'Copy UPI ID'), (f"venue/{demo['galaxy']}", 'Estimated price'), ('activity', 'Activity'), ('profile', '@arjun_11'), ('myqr', 'Copy UPI ID'), ('reminders', 'Notifications are')]):
        go(to); find(text); time.sleep(.8); shot(f"{n + 3:02d}-{to.split('/')[0]}")

@check('Vote OUT and IN with animations')
def _():
    go(f"match/{demo['next']}"); find('You host this match'); rec = subprocess.Popen(['adb', 'shell', 'screenrecord --time-limit 14 --bit-rate 8000000 /sdcard/v.mp4']); time.sleep(1.5); sh(f'dumpsys gfxinfo {P} reset')
    tap('OUT'); time.sleep(1); tap('IN'); time.sleep(1.5); g = sh(f'dumpsys gfxinfo {P}'); rec.wait(40); adb('pull', '/sdcard/v.mp4', f'{out}/vote.mp4')
    print('\n'.join(re.findall(r'(?:Total frames|Janky frames:|50th|90th).*', g))); find('You host this match')

@check('A venue is saved and its price is used')
def _():
    go('venueEdit'); tap('Venue name'); sh('input text Cover%sPoint'); sh('input keyevent 4'); tap('Same price every day'); tap('Every day'); sh('input text 1300'); sh('input keyevent 4'); tap('Save venue'); go('plan'); find('Cover Point', 20); shot('20-plan-new-venue')

@check('An update keeps the login')
def _():
    r = adb('install', '-r', f'{apks}/v2.apk', t=180); assert 'Success' in r, r; assert 'versionCode=2' in sh(f'dumpsys package {P}'); sh(f'am start -n {P}/.MainActivity'); find('Green Galaxy', 40); shot('21-after-update')

# Clock tests: the server's own reminders stay on real time, so what shows here comes from the phone alone.
r = subprocess.run(['curl', '-s', 'http://localhost:8787/v1/auth/login', '-H', 'content-type: application/json', '-d', '{"username":"arjun_11","password":"cover-drive-77","device_name":"ci"}'], capture_output=True, text=True).stdout
tok = json.loads(r)['token']; m = json.loads(subprocess.run(['curl', '-s', f"http://localhost:8787/v1/matches/{demo['next']}", '-H', f'authorization: Bearer {tok}'], capture_output=True, text=True).stdout); start = datetime.fromisoformat(m['start_at'].replace('Z', '+00:00'))

@check('The 2-hour backup reminder rings with the app closed and the screen off, once')
def _():
    sh('input keyevent 3'); time.sleep(1); sh(f'am kill {P}'); a = sh('dumpsys alarm'); assert P in a, 'no alarm set'
    sh('input keyevent 223'); set_clock(start - timedelta(minutes=117, seconds=40)); time.sleep(75); n = notes(); sh('input keyevent 224'); sh('wm dismiss-keyguard'); assert 'Match in 2 hours. Be on time!' in n, 'no reminder'; assert len(set(re.findall(r'NotificationRecord\(0x[0-9a-f]+: pkg=' + P + r'[^)]*match_reminders', n))) <= 1
    sh('cmd statusbar expand-notifications'); time.sleep(2); shot('22-reminder'); sh('cmd statusbar collapse')

@check('After a restart the 1-hour reminder still rings, without opening the app')
def _():
    sh('service call notification 1'); adb('reboot', ok=False); time.sleep(12); adb('wait-for-device', t=240)
    for _ in range(90):
        if sh('getprop sys.boot_completed').strip() == '1': break
        time.sleep(2)
    time.sleep(15); adb('root'); time.sleep(3); adb('wait-for-device'); set_clock(start - timedelta(minutes=57, seconds=50)); time.sleep(100); n = notes(); sh('input keyevent 224'); sh('wm dismiss-keyguard'); assert 'Match in 1 hour' in n, 'no reminder. Alarms: ' + ' '.join(l.strip() for l in sh('dumpsys alarm').splitlines() if P in l)[:500]
    sh('cmd statusbar expand-notifications'); time.sleep(2); shot('23-reminder-after-restart'); sh('cmd statusbar collapse')

@check('No crash in the log')
def _():
    log = sh('logcat -d -b crash,main -v brief', t=90); open(f'{out}/log.txt', 'w').write('\n'.join(l for l in log.splitlines() if P in l or 'AndroidRuntime' in l)[-200000:]); bad = [l for l in log.splitlines() if 'FATAL EXCEPTION' in l or f'Process: {P}' in l]; assert not bad, bad[:3]

open(f'{out}/result.txt', 'w').write('\n'.join(('ok   ' if a else 'FAIL ') + b + (': ' + c if c else '') for a, b, c in results) + '\n')
sys.exit(0 if all(r[0] for r in results) else 1)
