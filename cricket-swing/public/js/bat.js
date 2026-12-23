import { Phone } from './link.js';
import { quatFromEuler, headingFrom, rotate, Dejitter } from './motion.js';
const $ = id => document.getElementById(id);
const show = id => ['start', 'join', 'aim', 'play'].forEach(s => { $(s).hidden = s !== id; });
let room = (location.hash.slice(1).match(/^[A-HJ-NP-Z2-9]{6}$/i) || [''])[0].toUpperCase();
let link = null, q = null, gyro = 0, acc = 0, grav = 1, push = null, sign = 0, lastSend = 0, seen = 0, aimed = false, running = false, listening = false;
const clock = new Dejitter();
$('codeBox').hidden = !!room;

function stamp(e) { const n = performance.now(), t = e.timeStamp; return t > n - 80 && t <= n + 1 ? t : n; }
function onOrient(e) {
  if (e.alpha === null || e.beta === null || e.gamma === null) return;
  seen++; q = quatFromEuler(e.alpha, e.beta, e.gamma);
  if (link?.open) { lastSend = performance.now(); link.sample(clock.push(stamp(e)), q, gyro, acc, grav, push); }
}
function onMotion(e) {
  const r = e.rotationRate, a = e.acceleration, g = e.accelerationIncludingGravity;
  if (r && r.alpha !== null) gyro = Math.hypot(r.alpha, r.beta, r.gamma);
  if (a && a.x !== null) {
    acc = Math.hypot(a.x, a.y, a.z);
    // iPhones report pushes the opposite way round to Android. Gravity tells which this is: a phone at rest should read +1 g upwards
    if (g && g.x !== null && q) { const up = rotate(q, [g.x - a.x, g.y - a.y, g.z - a.z])[2]; if (Math.abs(up) > 6) sign = Math.max(-20, Math.min(20, sign + Math.sign(up))); }
    const s = sign < 0 ? -1 : 1; push = [a.x * s, a.y * s, a.z * s];
  }
  if (g && g.x !== null) grav = Math.hypot(g.x, g.y, g.z) / 9.81;
  // browsers stop sending orientation while the phone is still, so keep the laptop fed
  if (q && link?.open && performance.now() - lastSend > 45) { lastSend = performance.now(); link.sample(clock.push(stamp(e)), q, gyro, acc, grav, push); }
}
const buzz = p => { try { navigator.vibrate?.(p); } catch { /* not supported */ } };
let lock; const awake = async () => { try { lock = await navigator.wakeLock?.request('screen'); } catch { /* fine without */ } };
document.addEventListener('visibilitychange', () => { if (!document.hidden && link) awake(); });

$('allow').onclick = async () => {
  $('startErr').textContent = '';
  if (!room) {
    const c = $('code').value.trim().toUpperCase();
    if (!/^[A-HJ-NP-Z2-9]{6}$/.test(c)) { $('startErr').textContent = 'Enter the 6-character code from the laptop.'; return; }
    room = c;
  }
  if (!window.isSecureContext || !('DeviceOrientationEvent' in window)) { $('startErr').textContent = 'This browser can\'t share motion. Use Chrome on Android or Safari on iPhone.'; return; }
  const asks = [window.DeviceOrientationEvent, window.DeviceMotionEvent].filter(x => typeof x?.requestPermission === 'function').map(x => x.requestPermission()); // iPhone: both inside the same tap
  const said = await Promise.all(asks.map(x => x.catch(() => 'denied')));
  if (!listening) { listening = true; addEventListener('deviceorientation', onOrient); addEventListener('devicemotion', onMotion); }
  if (said.some(x => x !== 'granted')) { // some browsers refuse one sensor yet still send the readings we need
    await new Promise(r => setTimeout(r, 700));
    if (!seen) { $('startErr').textContent = 'Motion access was refused. Close this tab, scan the code again and choose Allow.'; return; }
  }
  awake(); join();
  setTimeout(() => { if (!seen) { show('start'); link?.pc?.close(); link = null; $('startErr').textContent = 'No motion data from this device. Check that motion sensors are allowed in the browser\'s site settings.'; } }, 2500);
};

async function join(tries = 0) {
  show('join'); $('retry').hidden = true; $('joinMsg').textContent = tries ? 'Connection dropped. Reconnecting.' : 'This takes a few seconds. Keep both on the same Wi-Fi.';
  const l = link = new Phone(room);
  l.on('msg', onMsg).on('open', () => { aimed = false; l.tell({ type: 'hello' }); show('aim'); buzz(40); })
    .on('close', was => { if (was && link === l) join(1); });
  try { await l.connect(); }
  catch (e) {
    if (link !== l) return;
    $('joinMsg').textContent = e.message === 'nolaptop' ? 'The laptop didn\'t answer. Check that its page is open and shows the code ' + room + '.'
      : e.message === 'blocked' ? 'This network is blocking a direct link. Put both on the same home Wi-Fi, or connect the laptop to this phone\'s hotspot.'
      : 'Couldn\'t reach the pairing server. Check your internet connection.';
    $('retry').hidden = false;
  }
}
$('retry').onclick = () => join();

function aim() {
  if (!q || headingFrom(q) === null) { $('aimErr').textContent = 'Hold it flatter, with the top edge towards the laptop.'; buzz([30, 60, 30]); return false; }
  $('aimErr').textContent = ''; link.tell({ type: 'aim', q }); return true;
}
// full screen while batting, so a stray thumb can't reach the browser bar or a link (iPhones may not allow it)
async function immerse() { try { await document.querySelector('main').requestFullscreen({ navigationUI: 'hide' }); await screen.orientation.lock('portrait'); } catch { /* plays fine without */ } }
$('ready').onclick = () => { if (aim()) { immerse(); aimed = true; show('play'); say('Take guard', '', 'Hold the bottom of the phone like a bat handle. The blade comes out of the top edge, so point it at the floor.'); buzz(60); } };
function hold(btn, f) {
  let t; const off = () => { clearTimeout(t); btn.classList.remove('on'); };
  btn.addEventListener('pointerdown', () => { btn.classList.add('on'); t = setTimeout(() => { off(); f(); }, 600); });
  ['pointerup', 'pointercancel', 'pointerleave'].forEach(n => btn.addEventListener(n, off));
  btn.addEventListener('keydown', e => { if (e.key === 'Enter' && !e.repeat) f(); });
}
hold($('recentre'), () => { aimed = false; show('aim'); link?.tell({ type: 'bowl', on: false }); buzz(30); });
hold($('bowl'), () => { link?.tell({ type: 'bowl', on: !running }); buzz(30); });
document.querySelectorAll('.pad button').forEach(b => { // acts on touch; keep holding to keep moving
  let t; const go = () => link?.tell(b.dataset.depth ? { type: 'depth', dir: Number(b.dataset.depth) } : { type: 'move', dir: Number(b.dataset.move) }), off = () => clearInterval(t);
  b.addEventListener('pointerdown', () => { off(); go(); buzz(12); t = setInterval(go, 260); }); ['pointerup', 'pointercancel', 'pointerleave'].forEach(n => b.addEventListener(n, off)); b.addEventListener('keydown', e => { if (e.key === 'Enter' || e.key === ' ') go(); });
});
addEventListener('contextmenu', e => e.preventDefault());

const say = (big, spd, sub) => { $('big').textContent = big; $('spd').textContent = spd; $('sub').textContent = sub; };
function onMsg(m) {
  if (m.type === 'state') { running = !!m.on; $('bowl').firstElementChild.textContent = running ? 'Pause bowling' : 'Start bowling'; }
  if (m.type === 'stance') $('stance').textContent = String(m.label);
  if (m.type === 'swap') { aimed = false; show('aim'); $('aimErr').textContent = String(m.text); buzz([80, 60, 80]); return; }
  if (!aimed) return;
  if (m.type === 'count') { say(String(m.n), '', 'Take guard. Point the blade at the floor.'); buzz(20); }
  if (m.type === 'choosing') say(String(m.name) + ' is choosing', '', 'Take guard and hold the bat still.');
  if (m.type === 'next') say(String(m.name), '', 'Hold the bat still and the bowler comes in.');
  if (m.type === 'run') say('Bowler running in', '', '');
  if (m.type === 'ball') say('Watch the ball', '', '');
  if (m.type === 'contact') buzz(m.grade === 'Middled' ? 25 + Math.round((m.power || 50) * .4) : m.grade === 'Edged' ? [15, 25, 15, 25, 15] : m.grade === 'Mistimed' ? [60, 30, 60] : 80);
  if (m.type === 'result') { say(String(m.big), m.speed ? m.speed + ' km/h bat speed' : '', String(m.sub)); if (m.out) buzz([200, 80, 200]); }
  if (m.type === 'swing') say('Swing', m.speed + ' km/h bat speed', 'Free movement. Hold Start bowling when you\'re ready.');
}
