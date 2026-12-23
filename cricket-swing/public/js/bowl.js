// The bowler's phone in a two-player match: pick a ball, aim it on the pitch, then stop the needle in the green.
import { Phone } from './link.js';
import { BALLS, lengthName, lineName } from './play.js';
import { release } from './aim.js';
const $ = id => document.getElementById(id), show = id => ['start', 'wait', 'turn'].forEach(s => { $(s).hidden = s !== id; });
const buzz = p => { try { navigator.vibrate?.(p); } catch { /* not supported */ } };
let room = (location.hash.slice(1).match(/^[A-HJ-NP-Z2-9]{6}$/i) || [''])[0].toUpperCase(), link = null, hand = -1, type = 'fast', at = { x: .1, z: -6.5 }, run = 0; $('codeBox').hidden = !!room;
const wait = (a, b, retry) => { cancelAnimationFrame(run); run = 0; $('wBig').textContent = a; $('wSub').textContent = b || ''; $('retry').hidden = !retry; show('wait'); };

$('go').onclick = () => { if (!room) { const c = $('code').value.trim().toUpperCase(); if (!/^[A-HJ-NP-Z2-9]{6}$/.test(c)) { $('err').textContent = 'Enter the 6-character bowler\'s code from the laptop.'; return; } room = c; } awake(); join(); };
let lock; const awake = async () => { try { lock = await navigator.wakeLock?.request('screen'); } catch { /* fine without */ } }; document.addEventListener('visibilitychange', () => { if (!document.hidden && link) awake(); });
async function join(again) {
  wait(again ? 'Reconnecting' : 'Connecting', 'Keep both phones and the laptop on the same Wi-Fi.'); const l = link = new Phone(room);
  l.on('msg', onMsg).on('open', () => { l.tell({ type: 'hello' }); buzz(40); }).on('close', was => { if (was && link === l) join(true); });
  try { await l.connect(); } catch (e) { if (link === l) wait('Couldn\'t connect', e.message === 'nolaptop' ? 'The laptop didn\'t answer. Check that the match box is open on it and shows the code ' + room + '.' : e.message === 'blocked' ? 'This network is blocking a direct link. Use the same home Wi-Fi, or a phone hotspot.' : 'Couldn\'t reach the pairing server. Check your internet connection.', true); }
}
$('retry').onclick = () => join();
function onMsg(m) {
  if (m.type === 'wait') wait(String(m.text), '');
  if (m.type === 'swap') { wait(String(m.text), 'Swap phones now if you haven\'t.'); buzz([80, 60, 80]); }
  if (m.type === 'result') { wait(String(m.big), String(m.sub)); buzz(60); }
  if (m.type === 'turn') { hand = m.hand === 1 ? 1 : -1; $('score').textContent = String(m.score); $('field').value = ''; $('bowl').textContent = 'Start run-up'; $('needle').style.left = 0; run = 0; pick(type, true); show('turn'); draw(); buzz(40); }
}

/* ---------- choosing ---------- */
$('types').append(...Object.entries(BALLS).map(([k, b]) => { const e = document.createElement('button'); e.textContent = b.name; e.dataset.k = k; e.onclick = () => pick(k); return e; }));
function pick(k, keep) { type = k; const b = BALLS[k]; for (const e of $('types').children) { const on = e.dataset.k === k; e.setAttribute('aria-pressed', String(on)); if (on) e.scrollIntoView({ block: 'nearest', inline: 'nearest' }); } if (!keep) at = { x: (b.line ? (b.line[0] + b.line[1]) / 2 : .1) * hand, z: (b.zB[0] + b.zB[1]) / 2 }; draw(); }
// the pitch from the bowler's end: far away at the top is the batter. The batter's world has x the other way round from here
const NS = 'http://www.w3.org/2000/svg', svg = $('pitch'), W = 200, H = 260, Z0 = -12, Z1 = .8, X = x => W / 2 - x * 62, Y = z => H - 12 - (z - Z0) / (Z1 - Z0) * (H - 34);
svg.setAttribute('viewBox', `0 0 ${W} ${H}`); const el = (n, a, t) => { const e = document.createElementNS(NS, n); for (const k in a) e.setAttribute(k, a[k]); if (t) e.textContent = t; svg.append(e); return e; };
el('rect', { x: 0, y: 0, width: W, height: H, rx: 12, fill: '#1d3d25' }); el('rect', { x: X(1.32), y: 6, width: X(-1.32) - X(1.32), height: H - 6, fill: '#b79f73' });
for (const [z, n] of [[-1.5, 'Yorker'], [-3.6, 'Full'], [-6.3, 'Good length'], [-10.2, 'Short']]) el('text', { x: X(1.27), y: Y(z) + 3, 'font-size': 8, 'font-weight': 600, fill: '#4a3a18' }, n);
el('path', { d: `M${X(1.32)} ${Y(-1.22)}H${X(-1.32)}M${X(1.32)} ${Y(0)}H${X(-1.32)}`, stroke: '#fff', 'stroke-width': 1.5 }); for (const x of [-.11, 0, .11]) el('path', { d: `M${X(x)} ${Y(0)}v-14`, stroke: '#fff', 'stroke-width': 3 });
const offT = el('text', { y: 18, 'font-size': 9, 'font-weight': 600, fill: '#fff', 'text-anchor': 'middle' }), legT = el('text', { y: 18, 'font-size': 9, 'font-weight': 600, fill: '#fff', 'text-anchor': 'middle' }), ring = el('circle', { r: 13, fill: 'none', stroke: '#D4FF3A', 'stroke-width': 3 }), dot = el('circle', { r: 5, fill: '#fff', stroke: '#0A0C0E' });
function draw() { offT.textContent = 'Off side'; legT.textContent = 'Leg side'; offT.setAttribute('x', X(1.05 * hand)); legT.setAttribute('x', X(-1.05 * hand)); for (const c of [ring, dot]) { c.setAttribute('cx', X(at.x)); c.setAttribute('cy', Y(at.z)); } $('hint').textContent = `${BALLS[type].note.replace(' you', ' the batter').replace('your feet', 'the batter\'s feet').replace('your chest', 'chest height')}. Aimed at: ${lengthName(at.z).toLowerCase()}, ${lineName(at.x, hand).toLowerCase()}.`; }
function drag(e) { if (run) return; const m = svg.getScreenCTM().inverse(), p = new DOMPoint(e.clientX, e.clientY).matrixTransform(m); at = { x: Math.max(-1, Math.min(1, (W / 2 - p.x) / 62)), z: Math.max(-11.5, Math.min(-1.5, Z0 + (H - 12 - p.y) / (H - 34) * (Z1 - Z0))) }; draw(); }
svg.addEventListener('pointerdown', e => { svg.setPointerCapture(e.pointerId); drag(e); }); svg.addEventListener('pointermove', e => { if (e.buttons) drag(e); });
$('field').onchange = () => { if ($('field').value) link?.tell({ type: 'field', name: $('field').value }); };

/* ---------- the run-up: a needle that sweeps back and forth ---------- */
let began = 0; const needle = () => { const p = ((performance.now() - began) / 1100) % 2; return p < 1 ? p : 2 - p; };
$('bowl').onclick = () => {
  if (!run) { began = performance.now(); $('bowl').textContent = 'Let go of the ball'; const f = () => { $('needle').style.left = needle() * 100 + '%'; run = requestAnimationFrame(f); }; f(); return; }
  const n = needle(); cancelAnimationFrame(run); run = 0; buzz(30); const r = release(at, n); link?.tell({ type: 'deliver', ball: type, ...r }); wait(r.good ? 'Perfect release' : n > .93 ? 'Overcooked it' : 'Off target', '');
};
