import { Laptop } from './link.js';
import { SwingTracker, ahead, headingFrom, toGame, rotate } from './motion.js';
import { makeDelivery, judge, lineGap, REACH_EASY, MOVE_MAX, MOVE_STEP, flight, BALLS, SPEEDS, DT, BOUNDARY, PITCH_MID, WINDOW } from './play.js';
import { lineUp, fieldBall, preset } from './field.js';
import { FieldMap, cleanSpots } from './fieldmap.js';
import { Team, loadPlayers } from './players.js';
import { Ground } from './scene.js';
import { Trace, timing, shotMap } from './charts.js';
import * as snd from './sound.js';
const $ = id => document.getElementById(id), KMH = 3.6, now = () => performance.now();
const keep = { get(k, d) { try { return localStorage.getItem('cs.' + k) ?? d; } catch { return d; } }, set(k, v) { try { localStorage.setItem('cs.' + k, v); } catch { /* private mode */ } } };
const opt = { ball: BALLS[keep.get('ball')] ? keep.get('ball') : 'mix', speed: SPEEDS[keep.get('speed')] ? keep.get('speed') : 'medium', path: keep.get('path') === 'off' ? 'off' : 'on', spots: cleanSpots(keep.get('field')), hand: keep.get('hand') === '1' ? 1 : -1, view: keep.get('view') === 'side' ? 'side' : 'behind', adj: Math.max(-150, Math.min(150, Number(keep.get('adj', 0)) || 0)) };

let ground = null;
try { ground = new Ground($('cv')); } catch (e) { console.error(e); $('call').style.top = '40%'; $('callBig').textContent = '3D is off'; $('callSub').textContent = 'Turn on hardware acceleration in the browser settings. The tracker still works.'; }
let team = null, teamState = ground ? 'loading' : 'none', men = [];
if (ground) loadPlayers(ground.r).then(A => { team = new Team(ground.s, A); layout(); team.update(.016, cx, ground.camPos); ground.warm(); teamState = 'ready'; }).catch(e => { console.warn(e); teamState = 'none'; });
let cx = { mode: 'stand' }; // what the fielding side should be doing
const tracker = new SwingTracker(), speedT = new Trace($('cSpeed'), { color: 'volt', min: 40, unit: 'km/h' }), forceT = new Trace($('cForce'), { color: 'ice', min: 4, unit: 'g' });
let link, frame = null, prevFrame = null, hist = [], force = [], marks = [], raw = [], balls = [], swings = [], best = 0, t0 = now(), lastMotion = 0;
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
  if (m.type === 'move' && (m.dir === 1 || m.dir === -1)) move(m.dir);
}
let faceSet = false;
const tellState = () => { link.tell({ type: 'state', on }); link.tell({ type: 'stance', label: where() }); };

/* ---------- moving left and right in front of the stumps ---------- */
let stance = 0; const where = () => stance ? `${Math.round(Math.abs(stance) * 100)} cm ${stance < 0 ? 'left' : 'right'}` : 'Centre', here = () => ground ? ground.shift : stance;
function move(dir) { // dir 0 = back to the centre. No sidestepping in the middle of a swing
  if (dir && frame && now() - lastMotion < 250 && frame.speed > 4) return; stance = dir ? Math.max(-MOVE_MAX, Math.min(MOVE_MAX, Math.round((stance + dir * MOVE_STEP) * 100) / 100)) : 0;
  if (ground) ground.stance = stance; $('stance').textContent = where(); link?.tell({ type: 'stance', label: where() }); if (st.s === 'show') lineUpHint();
}
const gapNow = (d, x) => lineGap(d.pos(d.arrive)[0], x, opt.hand);
function lineUpHint() { const d = st.d, g = gapNow(d, stance), side = g * opt.hand > 0 ? 'right with +' : 'left with −'; call(d.name, Math.abs(g) > REACH_EASY ? `It's wide of you. Move ${side}` : `${d.kmh} km/h. ${d.note}.`); }

/* ---------- motion ---------- */
function onMotion(s) {
  lastMotion = now(); const r = tracker.push(s); if (!r) return;
  prevFrame = frame; const f = frame = r.frame, kmh = f.speed * KMH;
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
    const hit = judge(s, err, st.d.kmh, opt.hand, st.d.pos(st.d.arrive)[1], gapNow(st.d, here())); rec.use = 'Ball ' + (balls.length + 1);
    if (hit.contact) contact(s, hit, speed, rec); else if (!st.miss || Math.abs(err) < Math.abs(st.miss.err)) st.miss = { ...hit, speed, backlift: rec.backlift };
  } else if (!on) { call(speed + ' km/h', 'Practice swing', 1400); link.tell({ type: 'swing', speed }); }
}

/* ---------- a ball: path shown, guard, run-up, live, then fielding ---------- */
const COMING = ['show', 'guard', 'run'];
function setOn(v) { if (v && (tracker.heading === null || !link.open)) v = false; on = v; $('bowl').textContent = on ? 'Pause bowling' : 'Start bowling'; if (on) { panel(null); if (st.s === 'free') next(); } if (!on && COMING.includes(st.s)) { free(); call('', ''); } link?.tell({ type: 'state', on }); }
function clearBall() { if (!ground) return; ground.setBall(null); ground.setBallTrail(null); ground.showPath(null); ground.bowled(false); ground.shot('behind'); }
function free() { st = { s: 'free', t: now() }; clearBall(); layout(); }
function layout(d) { cx = { mode: 'stand', d };  men = lineUp(opt.spots, opt.hand, d || makeDelivery({ type: 'fast', speed: SPEEDS[opt.speed], hand: opt.hand, rnd: () => .5 })); team?.place(men); }
function next() {
  clearBall(); const d = makeDelivery({ type: opt.ball, speed: SPEEDS[opt.speed], hand: opt.hand }); layout(d); st = { s: 'show', t: now(), d };
  if (opt.path === 'on') { ground?.shot('track'); lineUpHint(); link.tell({ type: 'next', name: d.name }); } else { st.s = 'guard'; call('Get ready', 'Hold the bat still, toe down, and the bowler comes in.'); }
}
function contact(s, hit, speed, rec) {
  const d = st.d, at = Math.max(st.rel + 1, Math.min(s.t, st.rel + d.arrive * 1000 + 60)), from = d.pos((at - st.rel) / 1000), res = fieldBall(flight(from, hit, opt.hand), men);
  if (hit.name === 'Defence' && !res.out) { res.runs = 0; res.end = Math.min(res.end, 2.6); }
  snd.hit(hit.grade === 'Middled' ? 1 : hit.grade === 'Edged' ? .3 : .8); link.tell({ type: 'contact', grade: hit.grade });
  const when = Math.abs(hit.err) <= 15 ? 'Perfect timing' : `${Math.abs(Math.round(hit.err))} ms ${hit.err < 0 ? 'early' : 'late'}`, last = res.events.at(-1);
  st = { s: 'field', done: true, t: now(), rel: st.rel, t0: at, d, hit, res, speed, rec, when, seen: 0, told: res.out ? last.t + .12 : res.rope ? (res.path.length - 1) * DT : res.end - .5, reach: res.path.reduce((m, p) => Math.max(m, Math.hypot(p[0], p[2])), 0) };
  if (ground) { ground.setBall(from); ground.showPath(null); ground.shot(hit.name === 'Defence' ? 'behind' : 'follow', { behind: res.path[Math.min(res.path.length - 1, 40)][2] > 1.5 }); }
  call(hit.name, `${hit.grade}. ${when}. ${speed} km/h bat speed.`, 1500);
}
const HOW = { stand: 'Caught', jump: 'Jumping catch', dive: 'Diving catch' }, SAVE = { pick: 'Fielded', slide: 'Sliding stop' };
const by = n => n === 'Keeper' || n === 'Bowler' ? `by the ${n.toLowerCase()}` : /slip|gully|leg$|point$|man$/i.test(n) ? `at ${n.toLowerCase()}` : `by ${n.toLowerCase()}`;
function tellResult() {
  const { hit, res, speed, rec } = st, e = res.events.at(-1), ran = e ? Math.round(e.d) : 0; st.said = true; let big, sub;
  if (res.out) { big = 'Caught!'; sub = `${HOW[res.mode]} ${by(res.by)}${ran > 3 ? `, from ${ran} m away` : ''}`; snd.thud(); snd.cheer(); }
  else { big = res.runs === 6 ? 'Six!' : res.rope ? 'Four!' : res.runs ? `${res.runs} run${res.runs > 1 ? 's' : ''}` : 'No run'; sub = `${hit.name}, ${Math.round(st.reach)} m${res.by ? `. ${SAVE[res.mode]} ${by(res.by)}` : ''}`; if (res.rope) snd.cheer(); }
  record({ err: hit.err, contact: true, shot: hit.name, grade: hit.grade, speed, runs: res.runs, out: res.out, how: res.out ? 'Caught' : '', fielder: res.by || '', end: res.path.at(-1), dist: Math.round(st.reach), backlift: rec.backlift });
  call(big, sub); link.tell({ type: 'result', big, sub: `${hit.name}. ${st.when}.`, speed, out: res.out });
}
function finishMiss() {
  const d = st.d, m = st.miss, out = d.hitsStumps, big = out ? 'Bowled!' : m?.wide ? 'Out of reach' : m ? 'Missed' : 'Left alone', sub = m?.wide ? 'Move closer to the ball with − and +' : m ? `Swung ${Math.abs(Math.round(m.err))} ms ${m.err < 0 ? 'early' : 'late'}` : 'No swing';
  record({ err: m ? m.err : null, contact: false, shot: m ? 'Miss' : 'No shot', grade: m ? m.grade : '', speed: m ? m.speed : 0, runs: 0, out, how: out ? 'Bowled' : '', fielder: '', end: null, dist: 0, backlift: m ? m.backlift : 0 });
  call(big, sub); link.tell({ type: 'result', big, sub, speed: m ? m.speed : 0, out }); ground?.shot('track'); st = { ...st, s: 'over', live: true, t: now(), ms: 2600, out };
}
function record(b) { balls.push({ n: balls.length + 1, type: st.d.name, pace: st.d.kmh, ...b }); dirty = true; }
let callT; function call(a, b = '', ms) { clearTimeout(callT); $('callBig').textContent = a; $('callSub').textContent = b; if (ms) callT = setTimeout(() => { $('callBig').textContent = $('callSub').textContent = ''; }, ms); }

function step(t) {
  const d = st.d, hold = team?.handPos(); cx = { mode: 'stand', d };
  if (st.s === 'show') {
    const u = (t - st.t) / 1000, k = Math.min(1, u / (d.tKeeper * 1.45)); if (ground) { ground.showPath(d, d.tKeeper * Math.max(.02, k)); ground.setGhost(d.pos(d.tKeeper * k)); }
    if (u > d.tKeeper * 1.45 + .8) { ground?.setGhost(null); ground?.shot('behind'); st = { s: 'guard', t, d }; call('', ''); }
  } else if (st.s === 'guard') {
    const wait = teamState === 'loading'; if (t - st.t > 1600) call(wait ? 'Players walking out' : 'Get ready', wait ? 'The first ball takes a moment to load.' : 'Hold the bat still, toe down, and the bowler comes in.');
    if (!wait && t - st.t > 500 && frame && t - lastMotion < 250 && frame.lift < 75 && tracker.still(400)) { st = { s: 'run', t, d, dur: (team ? team.dur(d) : 2.4) * 1000, foot: 0 }; call('', ''); link.tell({ type: 'run' }); }
  } else if (st.s === 'run') {
    const u = t - st.t, n = Math.floor(u / 285); cx = { mode: 'run', d, tb: u / 1000 }; if (n > st.foot && u < st.dur - 400) { st.foot = n; snd.step(.05 + .12 * u / st.dur); }
    if (ground && opt.path === 'on') ground.path.m.material.opacity = .5 * Math.min(1, Math.max(0, (st.dur - u) / 700));
    if (u >= st.dur) { ground?.showPath(null); const rel = st.t + st.dur; st = { s: 'live', t, rel, d }; marks.push({ t: rel + d.arrive * 1000 - opt.adj, label: 'Ball' }); snd.release(); link.tell({ type: 'ball' }); }
  }
  if (st.s === 'live' || (st.s === 'over' && st.live)) {
    const u = (t - st.rel) / 1000; cx = { mode: 'live', d, since: u, ball: d.pos(Math.min(u, d.end)), cheer: st.out }; ground?.setBall(!d.hitsStumps && u > d.tKeeper && hold ? hold : cx.ball); ground?.showPath(d, Math.max(.02, Math.min(u, d.end))); // trail behind the ball, from the batter's view
    if (u > d.end && !st.taken) { st.taken = true; if (d.hitsStumps) { snd.stumps(); snd.cheer(); ground?.bowled(true); } else snd.thud(); }
    if (st.s === 'live' && u * 1000 > Math.max(d.end * 1000, d.arrive * 1000 + WINDOW.edge - Math.min(0, opt.adj)) + 130) finishMiss();
  } else if (st.s === 'field') {
    const r = st.res, u = (t - st.t0) / 1000, i = Math.min(r.path.length - 1, Math.floor(u / DT)), done = i === r.path.length - 1, e = r.events[st.seen]; let ball = r.path[i];
    if (done && r.throwAt && u > r.throwAt) { const a = st.from ||= hold || ball, T = r.back - r.throwAt, k = Math.min(1, (u - r.throwAt) / T); ball = k < 1 ? a.map((v, j) => v + (r.to[j] - v) * k + (j === 1 ? 4.9 * T * T * k * (1 - k) : 0)) : hold || r.to; }
    else if (done && !r.rope && hold) ball = hold;
    if (e && u > e.t) { st.seen++; if (e.kind === 'drop') { snd.gasp(); call('Dropped!', by(e.name).replace(/^./, c => c.toUpperCase()), 1300); } else if (e.kind === 'misfield') call('Misfield', '', 900); else if (e.kind === 'stop') snd.thud(); }
    cx = { mode: 'field', u, d, res: r, ball, cheer: r.out && u > r.events.at(-1).t + .5 }; if (ground) { ground.setBall(ball); ground.setBallTrail(r.path, i); }
    if (!st.said && u > st.told) tellResult(); if (st.said && u > r.end && u > st.told + 1.1) { // then show the ball that was bowled, from where the batter stood
      ground?.setBallTrail(null); ground?.shot('track'); ground?.showPath(d, (st.t0 - st.rel) / 1000); call(d.name, `${d.kmh} km/h. ${st.when}.`); st = { s: 'over', t, d, ms: 2000, meet: d.pos((st.t0 - st.rel) / 1000) }; layout(d);
    }
  }
  if (st.s === 'over' && st.meet) ground?.setBall(st.meet);
  if (st.s === 'over' && t - st.t > st.ms) { call('', ''); on ? next() : free(); }
  if ((st.s === 'guard' || st.s === 'run' || st.s === 'show') && ground) ground.setBall(hold);
}

/* ---------- drawing ---------- */
const set = (id, v) => { const e = $(id); if (e.textContent !== v) e.textContent = v; };
let last = now(), slow = 0;
function loop() {
  requestAnimationFrame(loop); const t = now(), dt = Math.min(.1, (t - last) / 1000); last = t; step(t); if (team) { team.slow = ground.low >= 3; team.update(dt, cx, ground.camPos); }
  if (frame && ground) { const a = prevFrame && t - lastMotion < 120 ? ahead(prevFrame, frame, t - frame.t) : frame; ground.pose(a.blade, a.face); ground.setSwing(hist.filter(h => h.t > frame.t - 380).map(h => h.blade)); }
  ground?.render(dt);
  if (t - slow > (st.s === 'live' || st.s === 'run' ? 125 : 80)) { slow = t; tiles(t); while (marks[0]?.t < t - 9000) marks.shift(); speedT.draw(hist, t, marks); forceT.draw(force, t, []); if (dirty) { dirty = false; summary(); } }
}
let tileT = 0;
function tiles(t) {
  if (t - tileT < 120) return; tileT = t; const live = frame && t - lastMotion < 600, f = frame, x = link.stats;
  if (link.open) status(live ? `Live${ground?.fps ? `, ${ground.fps} fps` : ''}` : frame ? 'No motion arriving' : 'Connected', live || !frame ? 'on' : 'bad');
  set('tSpeed', live ? String(Math.round(Math.max(...hist.slice(-7).map(h => h.v)))) : '–'); set('tBest', best ? String(best) : '–');
  set('tLift', live ? Math.round(f.lift) + '°' : '–'); set('tDir', live ? sector(f.blade) : '–');
  const fz = live ? f.face.map(v => v * (ground?.face ?? 1)) : null; set('tFace', live ? (Math.hypot(fz[0], fz[2]) < .3 ? 'Flat' : Math.round(Math.abs(Math.atan2(fz[0], -fz[2]) * 180 / Math.PI)) + '°') : '–');
  set('tGyro', live ? String(Math.round(f.gyro)) : '–'); set('tG', live ? force[force.length - 1].v.toFixed(1) : '–');
  set('tDelay', link.open && x.delay !== null ? x.delay.toFixed(x.delay < 10 ? 1 : 0) : '–'); set('tRate', link.open ? String(x.rate) : '–'); set('tLoss', link.open ? x.loss.toFixed(1) : '–');
}
function summary() {
  set('runs', String(balls.reduce((a, b) => a + b.runs, 0))); set('outs', String(balls.filter(b => b.out).length)); set('balls', String(balls.length));
  timing($('cTime'), balls); shotMap($('cMap'), balls, BOUNDARY, PITCH_MID, opt.spots.map(s => [s[0] * opt.hand, s[1]]));
  const e = balls.filter(b => b.err !== null).slice(-8).map(b => b.err).sort((a, b) => a - b), med = e.length ? e[e.length >> 1] : 0, sug = Math.max(-150, Math.min(150, Math.round((opt.adj - med) / 5) * 5));
  $('auto').hidden = e.length < 5 || Math.abs(med) < 25 || sug === opt.adj; $('auto').textContent = `Set to ${sug} ms, from your last ${e.length} swings`; $('auto').dataset.v = sug;
  const B = tab === 'B', cols = B ? ['Ball', 'Type', 'Shot', 'Timing', 'Result'] : ['Swing', 'Speed', 'Backlift', 'Towards', 'Used for'];
  const rows = B ? balls.slice().reverse().map(b => [b.n, b.type, b.shot, b.err === null ? '–' : `${Math.abs(Math.round(b.err))} ms ${b.err < 0 ? 'early' : 'late'}`, b.out ? b.how : b.contact ? b.runs + (b.runs === 1 ? ' run' : ' runs') : '–']) : swings.slice(-200).reverse().map(s => [s.n, s.speed + ' km/h', s.backlift + '°', s.dir, s.use]);
  const row = (tag, a) => { const r = document.createElement('tr'); a.forEach(v => { const c = document.createElement(tag); c.textContent = v; r.append(c); }); return r; };
  const tb = document.querySelector('#log table'); tb.hidden = !rows.length; tb.tHead.replaceChildren(row('th', cols)); tb.tBodies[0].replaceChildren(...rows.map(r => row('td', r)));
  $('empty').textContent = rows.length ? '' : B ? 'Balls you face will be listed here.' : 'Every swing is listed here, with or without a ball.';
  $('csvLog').disabled = !balls.length && !swings.length; $('csvRaw').disabled = !swings.length && !balls.length && raw.length < 2; $('clear').disabled = $('csvRaw').disabled;
}
addEventListener('resize', () => { dirty = true; });

/* ---------- controls ---------- */
function press(attr, val) { document.querySelectorAll(`[data-${attr}]`).forEach(b => b.setAttribute('aria-pressed', String(b.dataset[attr] === String(val)))); }
for (const a of ['hand', 'view', 'path']) { press(a, opt[a]); document.querySelectorAll(`[data-${a}]`).forEach(b => { b.onclick = () => { opt[a] = a === 'hand' ? Number(b.dataset[a]) : b.dataset[a]; keep.set(a, opt[a]); press(a, opt[a]); apply(); }; }); }
$('ball').append(...Object.entries(BALLS).map(([k, v]) => new Option(v.name, k)));
for (const a of ['ball', 'speed']) { $(a).value = opt[a]; $(a).onchange = () => { opt[a] = $(a).value; keep.set(a, opt[a]); $(a).blur(); }; }
const map = new FieldMap($('map'), $('mapNote'), (spots, done) => { opt.spots = spots; if (done) keep.set('field', JSON.stringify(spots)); press('field', map.which()); if (st.s === 'free') layout(); dirty = true; });
document.querySelectorAll('[data-field]').forEach(b => { b.onclick = () => { map.set(preset(b.dataset.field), opt.hand); map.onChange(map.spots, true); }; });
function panel(id) { for (const [b, p] of [['fieldBtn', 'fieldBox'], ['optBtn', 'optBox']]) { const show = p === id; $(p).hidden = !show; $(b).setAttribute('aria-expanded', String(show)); } if (id === 'fieldBox') { if (on) setOn(false); map.set(opt.spots, opt.hand); press('field', map.which()); } if (st.s === 'free') ground?.shot(id === 'fieldBox' ? 'field' : 'behind'); }
$('fieldBtn').onclick = () => panel($('fieldBox').hidden ? 'fieldBox' : null); $('optBtn').onclick = () => panel($('optBox').hidden ? 'optBox' : null); $('fieldDone').onclick = () => panel(null); $('cv').addEventListener('pointerdown', () => panel(null));
addEventListener('keydown', e => { if (e.key === 'Escape') panel(null); });
const apply = () => { if (ground) { ground.hand = opt.hand; ground.view = opt.view; } if (st.s === 'free') layout(); dirty = true; };
document.querySelectorAll('#move [data-move]').forEach(b => { b.onclick = () => { move(Number(b.dataset.move)); b.blur(); }; }); $('stance').onclick = () => { move(0); $('stance').blur(); };
addEventListener('keydown', e => { const k = { '+': 1, '=': 1, ArrowRight: 1, '-': -1, '_': -1, ArrowLeft: -1 }[e.key]; if (k && !e.ctrlKey && !e.metaKey && !/INPUT|SELECT|^g$/.test(document.activeElement.tagName)) { e.preventDefault(); move(k); } });
$('bowl').onclick = () => { snd.unlock(); setOn(!on); };
addEventListener('pointerdown', () => snd.unlock(), { once: true });
addEventListener('keydown', e => { if (e.code === 'Space' && !/BUTTON|INPUT|SELECT|g/.test(document.activeElement.tagName) && !$('bowl').disabled) { e.preventDefault(); snd.unlock(); setOn(!on); } });
const setAdj = v => { opt.adj = v; keep.set('adj', v); $('adj').value = v; $('adjOut').textContent = (v > 0 ? '+' : '') + v + ' ms'; dirty = true; };
$('adj').oninput = e => setAdj(Number(e.target.value)); $('auto').onclick = () => setAdj(Number($('auto').dataset.v)); setAdj(opt.adj);
const pick = x => { tab = x; $('tabB').setAttribute('aria-selected', String(x === 'B')); $('tabM').setAttribute('aria-selected', String(x === 'M')); dirty = true; };
$('tabB').onclick = () => pick('B'); $('tabM').onclick = () => pick('M');
function save(name, rows) { const a = document.createElement('a'); a.href = URL.createObjectURL(new Blob([rows.map(r => r.join(',')).join('\n')], { type: 'text/csv' })); a.download = name; a.click(); setTimeout(() => URL.revokeObjectURL(a.href), 5000); }
const n1 = v => Number.isFinite(v) ? +v.toFixed(4) : '';
$('csvLog').onclick = () => { const h = ['type', 'number', 'pace_kmh', 'ball_type', 'shot', 'contact', 'timing_ms', 'bat_speed_kmh', 'backlift_deg', 'runs', 'distance_m', 'out', 'fielder', 'time_s', 'rotation_deg_s', 'direction', 'used_for']; save('cricket-swing-log.csv', [h, ...balls.map(b => ['ball', b.n, b.pace, b.type, b.shot, b.grade, b.err === null ? '' : Math.round(b.err), b.speed, b.backlift, b.runs, b.dist, b.how, b.fielder, '', '', '', '']), ...swings.map(s => ['swing', s.n, '', '', '', '', '', s.speed, s.backlift, '', '', '', '', ((s.t - t0) / 1000).toFixed(2), s.gyro, s.dir, s.use])]); };
$('csvRaw').onclick = () => save('cricket-swing-raw-motion.csv', [['time_ms', 'qx', 'qy', 'qz', 'qw', 'rotation_deg_s', 'acceleration_ms2', 'force_g', 'toe_right', 'toe_up', 'toe_back', 'bat_speed_kmh', 'bat_lift_deg'], ...raw.map(r => r.map(n1))]);
$('clear').onclick = () => { if (!confirm('Clear all balls, swings and motion from this session?')) return; balls = []; swings = []; raw = []; best = 0; t0 = now(); dirty = true; };
window.cricket = { get bowler() { return team ? team.men[10].z : null; }, get state() { return st.s; }, get shift() { return ground ? ground.shift : stance; }, get fps() { return ground?.fps; }, get quality() { return ground?.low || 0; } }; // read-only, for checks
apply(); pair(); loop();
