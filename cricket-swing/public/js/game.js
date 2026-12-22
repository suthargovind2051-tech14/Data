import { Laptop } from './link.js';
import { SwingTracker, headingFrom, toGame, rotate } from './motion.js';
import { makeDelivery, judge, flight, PACES, BOUNDARY, PITCH_MID, WINDOW } from './play.js';
import { Ground } from './scene.js';
import { Trace, timing, shotMap } from './charts.js';
import * as snd from './sound.js';
const $ = id => document.getElementById(id), KMH = 3.6, now = () => performance.now();
const keep = { get(k, d) { try { return localStorage.getItem('cs.' + k) ?? d; } catch { return d; } }, set(k, v) { try { localStorage.setItem('cs.' + k, v); } catch { /* private mode */ } } };
const opt = { pace: PACES[keep.get('pace')] ? keep.get('pace') : 'medium', hand: keep.get('hand') === '1' ? 1 : -1, view: keep.get('view') === 'side' ? 'side' : 'behind', adj: Math.max(-150, Math.min(150, Number(keep.get('adj', 0)) || 0)) };

let ground = null;
try { ground = new Ground($('cv')); } catch (e) { console.error(e); $('call').style.top = '40%'; $('callBig').textContent = '3D is off'; $('callSub').textContent = 'Turn on hardware acceleration in the browser settings. The tracker still works.'; }
const tracker = new SwingTracker(), speedT = new Trace($('cSpeed'), { color: 'volt', min: 40, unit: 'km/h' }), forceT = new Trace($('cForce'), { color: 'ice', min: 4, unit: 'g' });
let link, frame = null, hist = [], force = [], marks = [], raw = [], balls = [], swings = [], best = 0, t0 = now(), lastMotion = 0;
let on = false, st = { s: 'free', t: 0 }, tab = 'B', dirty = true;

/* ---------- pairing ---------- */
function pair(fresh) {
  if (link) { link.stopped = true; link.pc && link.down(); }
  const l = link = new Laptop(); let saved; try { saved = sessionStorage.getItem('room'); } catch { /* fine */ }
  if (!fresh && /^[A-HJ-NP-Z2-9]{6}$/.test(saved || '')) l.room = saved; try { sessionStorage.setItem('room', l.room); } catch { /* fine */ }
  const q = window.qrcode(0, 'M'); q.addData(`${location.origin}/bat.html#${l.room}`); q.make(); $('qr').innerHTML = q.createSvgTag({ cellSize: 4, margin: 0, scalable: true });
  $('code').textContent = l.room; $('url').textContent = location.host + '/bat.html'; $('fresh').hidden = true;
  $('pairTitle').textContent = 'Scan with your phone'; const intro = 'Your phone becomes the bat. Keep it on the same Wi-Fi as this laptop.'; $('pairMsg').textContent = intro;
  const mine = f => d => { if (link === l) f(d); };
  l.on('joining', mine(() => { $('pairTitle').textContent = 'Phone found'; $('pairMsg').textContent = 'Connecting.'; }))
    .on('open', mine(() => { $('pairTitle').textContent = 'Phone connected'; $('pairMsg').textContent = 'Now point the phone at this screen and tap Ready on it.'; status('Connected', 'on'); tellState(); }))
    .on('close', mine(was => { $('pair').hidden = false; $('pairTitle').textContent = was ? 'Phone disconnected' : 'Couldn\'t connect'; $('pairMsg').textContent = was ? 'It should reconnect by itself. If not, scan again.' : 'Check that both are on the same Wi-Fi, or connect this laptop to the phone\'s hotspot, then scan again.'; status('No phone', was ? 'bad' : ''); tracker.setHeading(null); frame = null; if (ground) ground.bat.visible = false; setOn(false); $('bowl').disabled = true; }))
    .on('server', mine(ok => { $('pairMsg').textContent = ok ? intro : 'Can\'t reach the pairing server. Check this laptop\'s internet connection.'; }))
    .on('expired', mine(() => { $('pairTitle').textContent = 'This code has expired'; $('pairMsg').textContent = ''; $('fresh').hidden = false; }))
    .on('msg', mine(onMsg)).on('motion', mine(onMotion));
  l.listen();
}
const status = (t, c = '') => { $('linkState').textContent = t; $('linkState').className = c; };
$('fresh').onclick = () => pair(true);

function onMsg(m) {
  if (m.type === 'aim' && Array.isArray(m.q) && m.q.length === 4 && m.q.every(Number.isFinite)) {
    const h = headingFrom(m.q); if (h === null) return;
    tracker.setHeading(h); if (ground) ground.face = toGame(rotate(m.q, [0, 0, 1]), h)[1] >= 0 ? 1 : -1; faceSet = false;
    $('pair').hidden = true; $('bowl').disabled = false; call('Take guard', 'Swing freely to warm up. Start bowling when you\'re ready.', 5000); tellState();
  }
  if (m.type === 'bowl') setOn(!!m.on);
}
let faceSet = false;
const tellState = () => link.tell({ type: 'state', on });

/* ---------- motion ---------- */
function onMotion(s) {
  lastMotion = now(); const r = tracker.push(s); if (!r) return;
  const f = frame = r.frame, kmh = f.speed * KMH;
  // whichever side of the phone faces the bowler when the player first settles is the bat's face
  if (!faceSet && f.lift < 50 && tracker.still(350)) { if (ground) ground.face = f.face[2] <= 0 ? 1 : -1; faceSet = true; }
  hist.push({ t: f.t, v: kmh, blade: f.blade }); force.push({ t: f.t, v: s.g });
  while (hist[0]?.t < f.t - 9000) hist.shift(); while (force[0]?.t < f.t - 9000) force.shift();
  if (raw.length < 200000) raw.push([f.t - t0, ...s.q, s.gyro, s.acc, s.g, ...f.blade, kmh, f.lift]);
  if (r.swing) onSwing(r.swing);
}
const sector = b => { const h = Math.hypot(b[0], b[2]); if (h < .35) return b[1] < 0 ? 'Down' : 'Up'; const o = b[0] * opt.hand, a = Math.atan2(o, -b[2]) * 180 / Math.PI; return Math.abs(a) < 30 ? 'Bowler' : Math.abs(a) > 150 ? 'Keeper' : a > 0 ? 'Off side' : 'Leg side'; };

function onSwing(s) {
  const speed = Math.round(s.speed * KMH); best = Math.max(best, speed);
  const rec = { n: swings.length + 1, t: s.t, speed, gyro: Math.round(s.gyro), backlift: Math.round(s.backlift), lift: Math.round(s.lift), dir: sector(s.v.map(x => x / Math.max(.01, s.speed))), use: 'Practice' };
  swings.push(rec); dirty = true; marks.push({ t: s.t, label: speed + '' });
  if (st.s === 'live' && !st.done) {
    const err = s.t + opt.adj - (st.rel + st.d.arrive * 1000);
    if (err < -330) { rec.use = 'Before the ball'; return; }
    const hit = judge(s, err, st.d.kmh, opt.hand); rec.use = 'Ball ' + (balls.length + 1);
    if (hit.contact) contact(s, hit, speed, rec); else if (!st.miss || Math.abs(err) < Math.abs(st.miss.err)) st.miss = { ...hit, speed, backlift: rec.backlift };
  } else if (!on) { call(speed + ' km/h', 'Practice swing', 1400); link.tell({ type: 'swing', speed }); }
}

/* ---------- a ball ---------- */
function setOn(v) { if (v && (tracker.heading === null || !link.open)) v = false; on = v; $('bowl').textContent = on ? 'Pause bowling' : 'Start bowling'; if (on && st.s === 'free') go('wait'); if (!on && (st.s === 'wait' || st.s === 'lamps')) { go('free'); call('', ''); } link?.tell({ type: 'state', on }); }
function go(s, x = {}) {
  st = { s, t: now(), ...x };
  if (s === 'wait') { if (ground) { ground.follow = null; ground.setBall(null); ground.setBallTrail(null); ground.bowled(false); ground.setMark(); ground.setLamps(0); } call('Get ready', 'Hold the bat still, toe down, and the next ball comes.'); }
  if (s === 'free' && ground) { ground.follow = null; ground.setLamps(0); ground.setBall(null); ground.setBallTrail(null); ground.bowled(false); ground.setMark(); }
}
function contact(s, hit, speed, rec) {
  st.done = true; const at = Math.max(st.rel + st.d.bounce * 0 + 1, Math.min(s.t, st.rel + st.d.arrive * 1000 + 60)), from = st.d.pos((at - st.rel) / 1000), f = flight(from, hit, opt.hand);
  snd.hit(hit.grade === 'Middled' ? 1 : hit.grade === 'Edged' ? .3 : .8); link.tell({ type: 'contact', grade: hit.grade });
  const runs = hit.name === 'Defence' ? 0 : f.runs; st = { s: 'hit', t: now(), t0: at, f, d: st.d, hit, runs, speed };
  if (ground) { ground.follow = hit.name !== 'Defence'; ground.setBallTrail(null); }
  const when = Math.abs(hit.err) <= 15 ? 'Perfect timing' : `${Math.abs(Math.round(hit.err))} ms ${hit.err < 0 ? 'early' : 'late'}`;
  record({ err: hit.err, contact: true, shot: hit.name, grade: hit.grade, speed, runs, out: false, end: f.path[f.path.length - 1], dist: Math.round(f.dist), backlift: rec.backlift });
  call(hit.name, `${hit.grade}. ${when}. ${speed} km/h bat speed.`); st.when = when;
}
function finishMiss() {
  const d = st.d, m = st.miss, out = d.hitsStumps, big = out ? 'Bowled' : m ? 'Missed' : 'Left alone';
  const sub = m ? `Swung ${Math.abs(Math.round(m.err))} ms ${m.err < 0 ? 'early' : 'late'}` : 'No swing';
  record({ err: m ? m.err : null, contact: false, shot: m ? 'Miss' : 'No shot', grade: m ? m.grade : '', speed: m ? m.speed : 0, runs: 0, out, end: null, dist: 0, backlift: m ? m.backlift : 0 });
  call(big, sub); if (out) { snd.stumps(); ground?.bowled(true); } link.tell({ type: 'result', big, sub, speed: m ? m.speed : 0, out }); go2('over', 2300);
}
const go2 = (s, ms) => { st = { ...st, s, t: now(), ms }; };
function record(b) { balls.push({ n: balls.length + 1, pace: st.d.kmh, length: st.d.length, ...b }); dirty = true; }
let callT; function call(a, b = '', ms) { clearTimeout(callT); $('callBig').textContent = a; $('callSub').textContent = b; if (ms) callT = setTimeout(() => { $('callBig').textContent = $('callSub').textContent = ''; }, ms); }

function step(t) {
  if (st.s === 'wait') { if (t - st.t > 900 && frame && t - lastMotion < 250 && frame.lift < 75 && tracker.still(400)) { go('lamps', { n: 0 }); call('', ''); } }
  else if (st.s === 'lamps') { const n = Math.min(3, 1 + Math.floor((t - st.t) / 550)); if (n !== st.n) { st.n = n; ground?.setLamps(n); snd.lamp(n); } if (t - st.t > 1100 + 120) { const d = makeDelivery(PACES[opt.pace]); st = { s: 'live', t, rel: t, d }; marks.push({ t: t + d.arrive * 1000 - opt.adj, label: 'Ball' }); snd.release(); link.tell({ type: 'ball' }); } }
  else if (st.s === 'live') {
    const u = (t - st.rel) / 1000, d = st.d; ground?.setBall(u < d.tStumps + (d.hitsStumps ? 0 : .25) ? d.pos(u) : d.hitsStumps ? d.pos(d.tStumps) : null);
    if (ground && u > d.bounce && !st.b) { st.b = 1; const p = d.pos(d.bounce); ground.setMark(p[0], p[2]); }
    if (u * 1000 > Math.max(d.tStumps * 1000, d.arrive * 1000 + WINDOW.edge - Math.min(0, opt.adj)) + 130) finishMiss();
  } else if (st.s === 'hit') {
    const i = Math.min(st.f.path.length - 1, Math.floor((t - st.t0) / 1000 / st.f.dt)); if (ground) { ground.setBall(st.f.path[i]); ground.setBallTrail(st.f.path, i); }
    if (i === st.f.path.length - 1 || t - st.t > 6500) { const r = st.runs, big = r === 6 ? 'Six!' : r === 4 ? 'Four!' : r ? `${r} run${r > 1 ? 's' : ''}` : 'No run'; call(big, `${st.hit.name}, ${Math.round(st.f.dist)} m`); if (r >= 4) snd.cheer(); link.tell({ type: 'result', big, sub: `${st.hit.name}. ${st.when}.`, speed: st.speed }); go2('over', 1900); }
  } else if (st.s === 'over' && t - st.t > st.ms) { call('', ''); go(on ? 'wait' : 'free'); }
}

/* ---------- drawing ---------- */
const set = (id, v) => { const e = $(id); if (e.textContent !== v) e.textContent = v; };
let last = now(), slow = 0;
function loop() {
  requestAnimationFrame(loop); const t = now(), dt = Math.min(.1, (t - last) / 1000); last = t; step(t);
  if (frame && ground) { ground.pose(frame.blade, frame.face); ground.setSwing(hist.filter(h => h.t > frame.t - 380).map(h => h.blade)); }
  ground?.render(dt);
  if (t - slow > 66) { slow = t; tiles(t); while (marks[0]?.t < t - 9000) marks.shift(); speedT.draw(hist, t, marks); forceT.draw(force, t, []); if (dirty) { dirty = false; summary(); } }
}
let tileT = 0;
function tiles(t) {
  if (t - tileT < 120) return; tileT = t; const live = frame && t - lastMotion < 600, f = frame, x = link.stats;
  if (link.open) status(live ? 'Live' : frame ? 'No motion arriving' : 'Connected', live || !frame ? 'on' : 'bad');
  set('tSpeed', live ? String(Math.round(Math.max(...hist.slice(-7).map(h => h.v)))) : '–'); set('tBest', best ? String(best) : '–');
  set('tLift', live ? Math.round(f.lift) + '°' : '–'); set('tDir', live ? sector(f.blade) : '–');
  const fz = live ? f.face.map(v => v * (ground?.face ?? 1)) : null; set('tFace', live ? (Math.hypot(fz[0], fz[2]) < .3 ? 'Flat' : Math.round(Math.abs(Math.atan2(fz[0], -fz[2]) * 180 / Math.PI)) + '°') : '–');
  set('tGyro', live ? String(Math.round(f.gyro)) : '–'); set('tG', live ? force[force.length - 1].v.toFixed(1) : '–');
  set('tDelay', link.open && x.delay !== null ? x.delay.toFixed(x.delay < 10 ? 1 : 0) : '–'); set('tRate', link.open ? String(x.rate) : '–'); set('tLoss', link.open ? x.loss.toFixed(1) : '–');
}
function summary() {
  set('runs', String(balls.reduce((a, b) => a + b.runs, 0))); set('outs', String(balls.filter(b => b.out).length)); set('balls', String(balls.length));
  timing($('cTime'), balls); shotMap($('cMap'), balls, BOUNDARY, PITCH_MID);
  const e = balls.filter(b => b.err !== null).slice(-8).map(b => b.err).sort((a, b) => a - b), med = e.length ? e[e.length >> 1] : 0, sug = Math.max(-150, Math.min(150, Math.round((opt.adj - med) / 5) * 5));
  $('auto').hidden = e.length < 5 || Math.abs(med) < 25 || sug === opt.adj; $('auto').textContent = `Set to ${sug} ms, from your last ${e.length} swings`; $('auto').dataset.v = sug;
  const B = tab === 'B', cols = B ? ['Ball', 'Shot', 'Timing', 'Speed', 'Result'] : ['Swing', 'Speed', 'Backlift', 'Towards', 'Used for'];
  const rows = B ? balls.slice().reverse().map(b => [b.n, b.shot, b.err === null ? '–' : `${Math.abs(Math.round(b.err))} ms ${b.err < 0 ? 'early' : 'late'}`, b.speed ? b.speed + ' km/h' : '–', b.out ? 'Bowled' : b.contact ? b.runs + (b.runs === 1 ? ' run' : ' runs') : '–']) : swings.slice(-200).reverse().map(s => [s.n, s.speed + ' km/h', s.backlift + '°', s.dir, s.use]);
  const row = (tag, a) => { const r = document.createElement('tr'); a.forEach(v => { const c = document.createElement(tag); c.textContent = v; r.append(c); }); return r; };
  const tb = document.querySelector('#log table'); tb.hidden = !rows.length; tb.tHead.replaceChildren(row('th', cols)); tb.tBodies[0].replaceChildren(...rows.map(r => row('td', r)));
  $('empty').textContent = rows.length ? '' : B ? 'Balls you face will be listed here.' : 'Every swing is listed here, with or without a ball.';
  $('csvLog').disabled = !balls.length && !swings.length; $('csvRaw').disabled = !swings.length && !balls.length && raw.length < 2; $('clear').disabled = $('csvRaw').disabled;
}
addEventListener('resize', () => { dirty = true; });

/* ---------- controls ---------- */
function press(attr, val) { document.querySelectorAll(`[data-${attr}]`).forEach(b => b.setAttribute('aria-pressed', String(b.dataset[attr] === String(val)))); }
for (const a of ['pace', 'hand', 'view']) { press(a, opt[a]); document.querySelectorAll(`[data-${a}]`).forEach(b => { b.onclick = () => { opt[a] = a === 'hand' ? Number(b.dataset[a]) : b.dataset[a]; keep.set(a, opt[a]); press(a, opt[a]); apply(); }; }); }
const apply = () => { if (ground) { ground.hand = opt.hand; ground.view = opt.view; } };
$('bowl').onclick = () => { snd.unlock(); setOn(!on); };
addEventListener('pointerdown', () => snd.unlock(), { once: true });
addEventListener('keydown', e => { if (e.code === 'Space' && !/BUTTON|INPUT/.test(document.activeElement.tagName) && !$('bowl').disabled) { e.preventDefault(); snd.unlock(); setOn(!on); } });
const setAdj = v => { opt.adj = v; keep.set('adj', v); $('adj').value = v; $('adjOut').textContent = (v > 0 ? '+' : '') + v + ' ms'; dirty = true; };
$('adj').oninput = e => setAdj(Number(e.target.value)); $('auto').onclick = () => setAdj(Number($('auto').dataset.v)); setAdj(opt.adj);
const pick = x => { tab = x; $('tabB').setAttribute('aria-selected', String(x === 'B')); $('tabM').setAttribute('aria-selected', String(x === 'M')); dirty = true; };
$('tabB').onclick = () => pick('B'); $('tabM').onclick = () => pick('M');
function save(name, rows) { const a = document.createElement('a'); a.href = URL.createObjectURL(new Blob([rows.map(r => r.join(',')).join('\n')], { type: 'text/csv' })); a.download = name; a.click(); setTimeout(() => URL.revokeObjectURL(a.href), 5000); }
const n1 = v => Number.isFinite(v) ? +v.toFixed(4) : '';
$('csvLog').onclick = () => { const h = ['type', 'number', 'pace_kmh', 'length', 'shot', 'contact', 'timing_ms', 'bat_speed_kmh', 'backlift_deg', 'runs', 'distance_m', 'bowled', 'time_s', 'rotation_deg_s', 'direction', 'used_for']; save('cricket-swing-log.csv', [h, ...balls.map(b => ['ball', b.n, b.pace, b.length, b.shot, b.grade, b.err === null ? '' : Math.round(b.err), b.speed, b.backlift, b.runs, b.dist, b.out, '', '', '', '']), ...swings.map(s => ['swing', s.n, '', '', '', '', '', s.speed, s.backlift, '', '', '', ((s.t - t0) / 1000).toFixed(2), s.gyro, s.dir, s.use])]); };
$('csvRaw').onclick = () => save('cricket-swing-raw-motion.csv', [['time_ms', 'qx', 'qy', 'qz', 'qw', 'rotation_deg_s', 'acceleration_ms2', 'force_g', 'toe_right', 'toe_up', 'toe_back', 'bat_speed_kmh', 'bat_lift_deg'], ...raw.map(r => r.map(n1))]);
$('clear').onclick = () => { if (!confirm('Clear all balls, swings and motion from this session?')) return; balls = []; swings = []; raw = []; best = 0; t0 = now(); dirty = true; };
apply(); pair(); loop();
