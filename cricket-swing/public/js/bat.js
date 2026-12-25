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
// Press and hold: the buzz starts light and slow and builds until the button goes off with one heavy thump.
// Phones only know buzz on or off, so stronger means longer buzzes with shorter gaps.
const HOLD = 900, BUILD = []; for (let t = 0; t < HOLD - 40;) { const k = t / HOLD, on = Math.round(8 + 62 * k * k), off = Math.round(90 - 78 * k); BUILD.push(on, off); t += on + off; }
function hold(btn, f) {
  let t; const off = () => { if (!t) return; clearTimeout(t); t = 0; btn.classList.remove('on'); }, stop = () => { if (t) buzz(0); off(); };
  btn.addEventListener('pointerdown', () => { stop(); btn.classList.add('on'); buzz(BUILD); t = setTimeout(() => { off(); f(); buzz(180); }, HOLD); });
  ['pointerup', 'pointercancel', 'pointerleave'].forEach(n => btn.addEventListener(n, stop));
  btn.addEventListener('keydown', e => { if (e.key === 'Enter' && !e.repeat) f(); });
}
hold($('recentre'), () => { aimed = false; show('aim'); link?.tell({ type: 'bowl', on: false }); });
hold($('bowl'), () => { link?.tell({ type: 'bowl', on: !running }); });
document.querySelectorAll('.pad button').forEach(b => { // acts on touch; keep holding to keep moving
  let t; const go = () => link?.tell(b.dataset.depth ? { type: 'depth', dir: Number(b.dataset.depth) } : { type: 'move', dir: Number(b.dataset.move) }), off = () => clearInterval(t);
  b.addEventListener('pointerdown', () => { off(); go(); buzz(35); t = setInterval(go, 260); }); ['pointerup', 'pointercancel', 'pointerleave'].forEach(n => b.addEventListener(n, off)); b.addEventListener('keydown', e => { if (e.key === 'Enter' || e.key === ' ') go(); });
});
addEventListener('contextmenu', e => e.preventDefault()); document.addEventListener('selectstart', e => { if (e.target.id !== 'code') e.preventDefault(); });
document.querySelectorAll('.hold, .pad button').forEach(b => b.addEventListener('touchstart', e => { if (e.cancelable) e.preventDefault(); }, { passive: false })); // stops the browser's own long press, which selects text

// Bat meets ball: felt through the hand. iPhones don't let web pages buzz, so there it is a low knock from the speaker instead.
let audio; addEventListener('pointerdown', () => { if (navigator.vibrate) return; try { audio ||= new AudioContext(); audio.resume(); } catch { /* silent then */ } });
const HIT = { Middled: k => 90 + Math.round(90 * k), 'Good contact': k => 70 + Math.round(70 * k), Mistimed: () => [70, 35, 70, 35, 50], Edged: () => [30, 25, 30, 25, 30, 25, 30] };
function feel(m) {
  const k = Math.min(1, (m.power || 50) / 100); buzz(m.block ? 60 : (HIT[m.grade] || HIT['Good contact'])(k)); $('flash').animate([{ opacity: .55 }, { opacity: 0 }], 220);
  if (audio && !navigator.vibrate) { const t = audio.currentTime, o = audio.createOscillator(), g = audio.createGain(); o.frequency.setValueAtTime(m.grade === 'Edged' ? 900 : 210, t); o.frequency.exponentialRampToValueAtTime(m.grade === 'Edged' ? 500 : 60, t + .16); g.gain.setValueAtTime(.4 + .6 * k, t); g.gain.exponentialRampToValueAtTime(.001, t + .18); o.connect(g).connect(audio.destination); o.start(t); o.stop(t + .2); }
}

const say = (big, spd, sub) => { $('big').textContent = big; $('spd').textContent = spd; $('sub').textContent = sub; };
function onMsg(m) {
  if (m.type === 'state') { running = !!m.on; $('bowl').firstElementChild.textContent = running ? 'Pause bowling' : 'Start bowling'; }
  if (m.type === 'stance') $('stance').textContent = String(m.label);
  if (m.type === 'swap') { aimed = false; show('aim'); $('aimErr').textContent = String(m.text); buzz([80, 60, 80]); return; }
  if (!aimed) return;
  if (m.type === 'setup') { if (m.end) say('Take guard', '', 'Hold the bottom of the phone like a bat handle, top edge to the floor.'); else { say(String(m.big), String(m.step || ''), String(m.sub)); if (m.good) buzz(130); } return; }
  if (m.type === 'count') { say(String(m.n), '', 'Take guard. Point the blade at the floor.'); buzz(20); }
  if (m.type === 'choosing') say(String(m.name) + ' is choosing', '', 'Take guard and hold the bat still.');
  if (m.type === 'next') say(String(m.name), '', 'Hold the bat still and the bowler comes in.');
  if (m.type === 'run') say('Bowler running in', '', '');
  if (m.type === 'ball') say('Watch the ball', '', '');
  if (m.type === 'contact') feel(m);
  if (m.type === 'result') { say(String(m.big), m.speed ? m.speed + ' km/h bat speed' : '', String(m.sub)); if (m.out) buzz([200, 80, 200]); }
  if (m.type === 'swing') say('Swing', m.speed + ' km/h bat speed', 'Free movement. Hold Start bowling when you\'re ready.');
}
