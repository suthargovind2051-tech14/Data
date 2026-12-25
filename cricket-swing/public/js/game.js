import { Laptop } from './link.js';
import { SwingTracker, ahead, headingFrom, squareUp, turnAbout, restHands, BatAngle, local, swingSpeed } from './motion.js';
import { Feet, toWorld } from './feet.js';
import { Mates } from './mates.js';
import { makeDelivery, strike, foresee, block, onPads, fly, HELP, lineName, lengthName, timingWord, fullSwing, flight, BALLS, SPEEDS, DT, BOUNDARY, PITCH_MID, WINDOW } from './play.js';
import { lineUp, fieldBall, preset, nameOf, PRESETS } from './field.js';
import { newMatch, addBall, batting, bowling, oversText, chase, result, target } from './match.js';
import { FieldMap, cleanSpots } from './fieldmap.js';
import { Team, loadPlayers } from './players.js';
import { Batter } from './batter.js';
import { Ground } from './scene.js';
import { Trace, timing, shotMap, radar } from './charts.js';
import * as snd from './sound.js';
import { Setup, Space } from './setup.js'; import { BodyCam } from './cam.js';
const $ = id => document.getElementById(id), KMH = 3.6, now = () => performance.now();
const keep = { get(k, d) { try { return localStorage.getItem('cs.' + k) ?? d; } catch { return d; } }, set(k, v) { try { localStorage.setItem('cs.' + k, v); } catch { /* private mode */ } } };
const opt = { ball: BALLS[keep.get('ball')] ? keep.get('ball') : 'mix', speed: SPEEDS[keep.get('speed')] ? keep.get('speed') : 'medium', path: keep.get('path') === 'off' ? 'off' : 'on', replay: keep.get('replay') === 'off' ? 'off' : 'on', auto: keep.get('auto') === 'off' ? 'off' : 'on', spots: cleanSpots(keep.get('field')), hand: keep.get('bat') === '-1' ? -1 : 1, cam: keep.get('cam') === 'on' ? 'on' : 'off', gfx: keep.get('gfx') === 'fast' ? 'fast' : 'high', help: HELP[keep.get('help')] ? keep.get('help') : 'normal', side: keep.get('side') === 'on' ? 'on' : 'off', view: ['side', 'eyes'].includes(keep.get('view')) ? keep.get('view') : 'behind', adj: Math.max(-150, Math.min(150, Number(keep.get('adj', 0)) || 0)) };

let ground = null;
try { ground = new Ground($('cv')); ground.quality(opt.gfx); } catch (e) { console.error(e); $('call').style.top = '40%'; $('callBig').textContent = '3D is off'; $('callSub').textContent = 'Turn on hardware acceleration in the browser settings. The tracker still works.'; }
const feet = new Feet(), angle = new BatAngle(); let team = null, batter = null, mates = null, assist = [0, 0, 0], match = null, bowlerLink = null, roll = 0, inning = 0;
let  teamState = ground ? 'loading' : 'none', men = [];
if (ground) loadPlayers(ground.r).then(A => { team = new Team(ground.s, A); batter = ground.batter = new Batter(ground.s, A); mates = new Mates(ground.s, A); mates.hand = opt.hand; mates.update(.016, { mode: 'stand' }); batter.update(.016, { hand: opt.hand, feet, g: restHands(0), blade: [0, -1, 0], face: [0, 0, -1], cut: true }); layout(); team.update(.016, cx, ground.camPos); ground.warm(); teamState = 'ready'; }).catch(e => { console.warn(e); teamState = 'none'; });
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
    .on('close', mine(was => { $('pair').hidden = false; $('pairTitle').textContent = was ? 'Phone disconnected' : 'Couldn\'t connect'; $('pairMsg').textContent = was ? 'It should reconnect by itself. If not, scan again.' : 'Check that both are on the same Wi-Fi, or connect this laptop to the phone\'s hotspot, then scan again.'; status('No phone', was ? 'bad' : ''); tracker.setHeading(null); frame = null; stopSetup(); $('setupBtn').disabled = true; if (ground) ground.bat.visible = false; setOn(false); $('bowl').disabled = true; }))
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
    tracker.setHeading(h); faceSet = false; cam.steps.center(); $('setupBtn').disabled = false;
    $('pair').hidden = $('banner').hidden = true; $('bowl').disabled = false; bowlerLink?.say(); call('Take guard', match ? `${batting(match).name} to bat. Press Start bowling when you're ready.` : 'Swing freely to warm up. Start bowling when you\'re ready.', 5000); tellState(); if (!match && !mapping && keep.get('setup') !== 'done') setTimeout(() => { if (st.s === 'free' && !mapping && !match) startSetup(); }, 900);
  }
  if (m.type === 'bowl') { if (mapping) stopSetup(); setOn(!!m.on); }
  if (m.type === 'move' && (m.dir === 1 || m.dir === -1)) move(m.dir);
  if (m.type === 'depth' && (m.dir === 1 || m.dir === -1)) move(0, m.dir);
}
let faceSet = false;
const tellState = () => { link.tell({ type: 'state', on }); link.tell({ type: 'stance', label: where() }); };

/* ---------- the laptop's camera: the batter steps when the player does ---------- */
const cam = new BodyCam($('camVideo'), $('camDraw')); cam.cpu = true; // the graphics card is busy with the game
cam.onNote = t => { if ($('camNote').textContent !== t) $('camNote').textContent = t; };
cam.onBody = (b, out, dt) => {
  const df = out.z - feet.cam.z, ds = (out.x - feet.cam.x) * opt.hand; feet.cam = { ...out }; const H = tracker.hands; if (!H.p) return; if (H.felt > .5) H.give(df, ds); // the phone felt this step too: it was the body moving, not the hands
  if (!b.hands || mapping || !frame || frame.speed > 1.5 || tracker.cand) return; if (!cam.rest) { if (cam.steps.home && frame.lift < 40 && Math.hypot(...H.off) < .1) cam.rest = b.hands; return; }
  const up = b.hands[1] - cam.rest[1], side = (b.hands[0] - cam.rest[0]) * opt.hand, near = (v, o) => Math.abs(v - o) < .06 || Math.abs(v) > .6 ? null : v; H.nudge([null, near(up, H.off[1]), near(side, H.off[2])], 1 - Math.exp(-dt * 1.2)); // the camera sees the hands too, and slowly corrects the phone's own guess
};
async function camera(v) {
  $('camBox').hidden = v !== 'on'; $('stage').classList.toggle('filming', v === 'on'); cam.rest = null; if (v !== 'on') { cam.stop(); feet.cam = { x: 0, z: 0 }; return; }
  try { await cam.start(); } catch (e) { $('camBox').hidden = true; opt.cam = 'off'; keep.set('cam', 'off'); press('cam', 'off'); $('camHelp').textContent = e.message; call('Camera is off', e.message, 6000); }
}

/* ---------- moving: left and right, forward and deep in the crease ---------- */
const where = () => feet.label, here = () => feet.x, liveBall = () => (st.s === 'live' && !st.done) || (st.s === 'run' && now() - st.t > st.dur - 500);
function move(dir, depth) { // dir 0 = back to the centre. No sidestepping in the middle of a swing
  if ((dir || depth) && frame && now() - lastMotion < 250 && frame.speed > 6) return;
  if (depth) feet.depth(depth, liveBall()); else if (dir) feet.side(dir); else { feet.base = { x: 0, z: 0 }; feet.own = { x: 0, z: 0 }; }
  $('stance').textContent = where(); link?.tell({ type: 'stance', label: where() }); if (st.s === 'show') lineUpHint();
}
const plane = () => -1.1 - feet.z, gapNow = (d, x) => (d.pos(d.when(plane()))[0] - x) * opt.hand - .1; // where the ball will be when it reaches the batter
function lineUpHint() { const d = st.d, g = gapNow(d, feet.base.x), side = g * opt.hand > 0 ? 'right' : 'left', len = d.zB > -5.7 ? 'Full: go forward to it.' : d.zB < -8.4 ? 'Short: go back in your crease.' : ''; call('Next ball: ' + d.name, Math.abs(g) > HELP[opt.help].side + .1 ? `It's wide of you. Move ${side}.` : `${d.kmh} km/h. ${len || d.note + '.'}`); }

/* ---------- motion ---------- */
function onMotion(s) {
  lastMotion = now(); tracker.side = opt.hand; const r = tracker.push(s); if (!r) return;
  prevFrame = frame; const f = frame = r.frame, kmh = f.speed * KMH;
  const settle = () => { roll = squareUp(f.blade, f.face); faceSet = true; };
  // however the phone is gripped, the way it sits in the stance is taken as the bat facing the bowler
  if (squareNow || (f.lift < 50 && (!faceSet || st.s === 'guard') && !mapping && tracker.still(350))) { settle(); squareNow = false; }
  f.face = turnAbout(f.face, f.blade, roll); f.see = steady(prevFrame?.see, f); const g = feet.carry(f.g); hist.push({ t: f.t, v: kmh, blade: f.blade, face: f.face, g, h: onGround(toWorld(g, feet, opt.hand), f.blade), see: f.see, feet: { x: feet.x, z: feet.z, s: feet.s, bk: feet.bk } }); force.push({ t: f.t, v: s.g });
  while (hist[0]?.t < f.t - 22000) hist.shift(); while (force[0]?.t < f.t - 9000) force.shift();
  if (raw.length < 200000) raw.push([f.t - t0, ...s.q, s.gyro, s.acc, s.g, ...f.blade, kmh, f.lift, ...f.g]);
  if (mapping) { mapBat(f, s); return; }
  if (st.s === 'live' && !st.done) watch(f); if (r.swing) onSwing(r.swing); else if (st.s === 'live' && !st.done) dead(f);
}
// the bat on screen: calm when the hands are calm, exact when they move fast
function steady(a, f) { if (!a) return { t: f.t, blade: f.blade, face: f.face, g: f.g }; const k = Math.min(1, .3 + f.speed / 3), m = (p, q) => { const v = p.map((x, i) => x + (q[i] - x) * k), l = Math.hypot(...v) || 1; return v.map(x => x / l); }; return { t: f.t, blade: m(a.blade, f.blade), face: m(a.face, f.face), g: a.g.map((x, i) => x + (f.g[i] - x) * Math.min(1, k + .15)) }; }
const onGround = (h, blade) => { const toe = h[1] + blade[1] * .755; if (toe < .012) h[1] += .012 - toe; return h; };
const sector = b => { const h = Math.hypot(b[0], b[2]); if (h < .35) return b[1] < 0 ? 'Down' : 'Up'; const o = b[0] * opt.hand, a = Math.atan2(o, -b[2]) * 180 / Math.PI; return Math.abs(a) < 30 ? 'Bowler' : Math.abs(a) > 150 ? 'Keeper' : a > 0 ? 'Off side' : 'Leg side'; };

// The bat is on its way down: see it meet the ball before it does, so the hit, the sound and the phone's buzz all come at the very moment they touch
const fullNow = () => fullSwing(swings.map(x => x.speed / KMH));
function watch(f) {
  if (!tracker.cand || f.fwd < 1.8 || (f.t + opt.adj - st.rel) / 1000 < st.d.when(-9)) { st.plan = null; return; }
  const p = foresee({ bat: hist.slice(-18), speed: swingSpeed(tracker.h.slice(-8)), lift: f.lift, d: st.d, rel: st.rel, adj: opt.adj, hand: opt.hand, full: fullNow(), help: HELP[opt.help] }); st.plan = p && p.hit.power >= .28 && !(st.pad && p.hit.uc > st.pad.u) && !st.taken ? p : null;
  if (st.plan?.now) contact(p.hit, Math.round(swingSpeed(tracker.h.slice(-8)) * KMH), { backlift: Math.round(Math.max(...tracker.h.filter(x => f.t - x.t < 900).map(x => x.lift))) }, st.rel + (p.hit.uc + p.lag) * 1000);
}

function onSwing(s) {
  const speed = Math.round(s.speed * KMH); best = Math.max(best, speed);
  const rec = { n: swings.length + 1, t: s.t, speed, gyro: Math.round(s.gyro), backlift: Math.round(s.backlift), lift: Math.round(s.lift), dir: sector(s.v.map(x => x / Math.max(.01, s.speed))), use: 'Practice' };
  swings.push(rec); dirty = true; marks.push({ t: s.t, label: speed + '' });
  if (st.s === 'field' && !st.timed && st.hit.name !== 'Block' && Math.abs(s.t - st.hit.tb) < 200) { // the swing is complete, so now it can be judged: early or late?
    const { hit } = st, e = strike({ bat: hist.filter(h => h.t > s.t - 260), swing: s, d: st.d, rel: st.rel, adj: opt.adj, hand: opt.hand, full: fullNow(), help: HELP[opt.help] }).err; st.timed = true; rec.use = 'Ball ' + (balls.length + 1); if (Math.abs(e) < 330) { hit.err = e; st.when = timingWord(e); } meter(hit.err, hit.grade); st.speed = Math.max(st.speed, speed); return;
  }
  if (st.s === 'live' && !st.done) {
    const full = fullSwing(swings.slice(0, -1).map(x => x.speed / KMH)), hit = strike({ bat: hist.filter(h => h.t > s.t - 260), swing: s, d: st.d, rel: st.rel, adj: opt.adj, hand: opt.hand, full, help: HELP[opt.help] });
    if (hit.err < -330) { rec.use = 'Before the ball'; return; }
    if (hit.power < .28 && Math.abs(hit.err) > WINDOW.middle) { rec.use = 'Bat waggle'; return; } // a small nudge at the wrong time isn't a shot
    rec.use = 'Ball ' + (balls.length + 1);
    if (hit.contact && !st.taken && !(st.pad && hit.uc > st.pad.u)) contact(hit, speed, rec, st.rel + hit.uc * 1000 + (st.lag || 0) * 1000); else if (!st.miss || Math.abs(hit.err) < Math.abs(st.miss.err)) st.miss = { ...hit, speed, power: Math.min(1, hit.power), backlift: rec.backlift };
  } else if (!on) { call(speed + ' km/h', 'Practice swing', 1400); link.tell({ type: 'swing', speed }); }
}

// no swing, but the bat is down and in the way: a block
function dead(f) { const u = (f.t + opt.adj - st.rel) / 1000, from = st.checked ?? u - .02; st.checked = u; if (tracker.cand || f.speed > 5 || u < .1) return; const hit = block({ bat: hist.slice(-8), d: st.d, rel: st.rel, t: f.t, since: from, adj: opt.adj, hand: opt.hand, help: HELP[opt.help] }); if (hit) contact(hit, Math.round(f.speed * KMH), { backlift: Math.round(f.lift) }); }

/* ---------- setting up the bat: put it where the drawing is ---------- */
let mapping = null, squareNow = false; const space = new Space($('suMap')); tracker.hands.gain = (() => { try { const v = JSON.parse(keep.get('reach')); return Array.isArray(v) && v.length === 3 && v.every(x => x >= .7 && x <= 1.8) ? v : [1, 1, 1]; } catch { return [1, 1, 1]; } })();
function startSetup() {
  if (tracker.heading === null || match) return; if (on) setOn(false); panel(null); if (st.s !== 'free') free(); move(0); mapping = new Setup({ hand: opt.hand, camera: cam.state === 'on' }); tracker.hands.gain = [1, 1, 1]; space.trail = []; $('stage').classList.add('setting-up'); $('setupBox').hidden = false; $('move').hidden = true; ground?.shot('setup'); showStep();
}
function stopSetup() { if (!mapping) return; mapping = null; $('setupBox').hidden = true; $('move').hidden = false; $('stage').classList.remove('setting-up'); ground?.target(null); ground?.shot('behind'); link?.tell({ type: 'setup', end: true }); }
function showStep(good) {
  const s = mapping.step, n = mapping.i + 1, of = mapping.steps.length, end = mapping.done; for (const [id, v] of [['suGo', end], ['suAgain', end], ['suSkip', !end], ['suStop', !end]]) $(id).hidden = !v;
  const cm = Math.round((mapping.drift || 0) * 100), title = end ? 'Your bat is mapped' : s.title, text = !end ? s.text : mapping.drift === null ? 'You skipped some steps, so the bat may be a little less exact.' : cm > 14 ? `After moving all round, the bat came back ${cm} cm from where it began. Try again a little slower for a closer match.` : `After moving all round, the bat came back within ${Math.max(1, cm)} cm of where it began.`;
  $('suStep').textContent = end ? 'Done' : `Step ${n} of ${of}`; $('suTitle').textContent = title; $('suText').textContent = text; $('suHint').textContent = ''; $('suBar').style.transform = `scaleX(${end ? 1 : 0})`; link?.tell({ type: 'setup', big: title, step: end ? '' : `Step ${n} of ${of}`, sub: text, good: !!good });
}
function mapBat(f, s) {
  const M = mapping, dt = Math.min(.1, (f.t - (M.t || f.t - 16)) / 1000); M.t = f.t; const w = toWorld(f.g, feet, opt.hand); space.add([w[0] - feet.x, w[1], f.g[0]]);
  if (M.done) return; const id = M.step.id, r = M.update({ dt, q: s.q, blade: local(f.blade, opt.hand), off: tracker.hands.off, still: tracker.still(380), seen: !!cam.body?.whole && !!cam.steps.home, tracker });
  if (id === 'stand' && r) { squareNow = true; cam.rest = cam.body?.hands || null; } if (r) { snd.hit(.8, .3); if (r === 'done') { keep.set('setup', 'done'); keep.set('reach', JSON.stringify(tracker.hands.gain)); } showStep(true); }
}
function drawSetup() { if (!mapping) return; const M = mapping, a = M.goal, w = a && toWorld(a.g, feet, opt.hand); ground?.target(a && [a.blade[2] * opt.hand, a.blade[1], -a.blade[0]], w, M.on || 0); $('suBar').style.transform = `scaleX(${M.done ? 1 : M.on || 0})`; set('suHint', M.done ? '' : M.on > .1 ? 'Good. Hold it there' : M.hint || ''); space.draw(a && [w[0] - feet.x, w[1], a.g[0]], M.marks.map(m => { const p = restHands(0), q = toWorld(p.map((x, i) => x + m[i]), feet, opt.hand); return [q[0] - feet.x, q[1], p[0] + m[0]]; }), opt.hand); }
$('setupBtn').onclick = () => { snd.unlock(); startSetup(); $('setupBtn').blur(); }; $('suAgain').onclick = () => { stopSetup(); startSetup(); }; $('suGo').onclick = $('suStop').onclick = () => { keep.set('setup', 'done'); stopSetup(); }; $('suSkip').onclick = () => { const M = mapping; M.i++; M.held = M.on = M.since = 0; if (M.i >= M.steps.length) M.done = true; if (M.done) keep.set('setup', 'done'); showStep(); };

/* ---------- a ball: countdown, (path shown or bowler chooses), guard, run-up, live, fielding, replay ---------- */
const COMING = ['ready', 'wait', 'show', 'guard', 'run'];
function setOn(v) {
  if (v && mapping) stopSetup();
  if (v && (tracker.heading === null || !link.open)) v = false; if (v && match && (match.done || !bowlerLink?.open)) { v = false; panel('matchBox'); } const was = on; on = v; $('bowl').textContent = on ? 'Pause bowling' : 'Start bowling';
  if (on && !was) { panel(null); $('banner').hidden = true; if (st.s === 'free') { st = { s: 'ready', t: now(), secs: balls.length > inning ? 3 : 5, n: 0 }; ground?.shot('behind'); } }
  if (!on && COMING.includes(st.s)) { free(); call('', ''); if (match) bowlerSay({ type: 'wait', text: 'Bowling is paused.' }); } link?.tell({ type: 'state', on });
}
function clearBall() { $('meter').hidden = $('gun').hidden = true; replayOff(); if (!ground) return; ground.setBall(null); ground.setBallTrail(null); ground.showPath(null); ground.bowled(false); ground.shot('behind'); }
function free() { st = { s: 'free', t: now() }; clearBall(); layout(); }
function layout(d) { cx = { mode: 'stand', d }; men = lineUp(opt.spots, opt.hand, d || makeDelivery({ type: 'fast', speed: SPEEDS[opt.speed], hand: opt.hand, rnd: () => .5 })); team?.place(men); }
function next() {
  clearBall(); if (!match) return deliver(makeDelivery({ type: opt.ball, speed: SPEEDS[opt.speed], hand: opt.hand }));
  layout(); st = { s: 'wait', t: now() }; call(`${bowling(match).name} is choosing`, 'Take guard. The ball is a secret.'); link.tell({ type: 'choosing', name: bowling(match).name }); askBowler();
}
function deliver(d) {
  layout(d); st = { s: 'show', t: now(), d };
  if (opt.path === 'on' && !match) { ground?.showPath(d); lineUpHint(); link.tell({ type: 'next', name: d.name }); } else { st.s = 'guard'; call('Get ready', faceSet ? 'Hold the bat still, up or down, and the bowler comes in.' : 'Hold the bat still, blade down, and the bowler comes in.'); link.tell({ type: 'next', name: 'Get ready' }); }
}
// at: when they touch, on this computer's clock
function contact(hit, speed, rec, at = st.rel + (hit.uc + (st.lag || 0)) * 1000) {
  link.tell({ type: 'contact', grade: hit.grade, block: hit.name === 'Block', power: Math.round(Math.min(1, hit.power) * 100) }); // first of all, so it is felt straight away
  const d = st.d, uc = hit.uc; let shot = flight(hit), res; // uc: when the ball meets the bat, seconds after release
  const i = shot.path.findIndex((p, k) => k && p[2] >= 0 && shot.path[k - 1][2] < 0), on = i > 0 && Math.abs(shot.path[i][0]) < .15 && shot.path[i][1] < .75; // off the bat and on to the stumps
  res = on ? { path: shot.path.slice(0, i + 1), events: [], out: true, on: true, runs: 0, rope: false, end: i * DT + 1.6, by: null, mode: null } : fieldBall(shot, men);
  if (/Defence|Block/.test(hit.name) && !res.out) { res.runs = 0; res.end = Math.min(res.end, 2.4); }
  snd.hit(hit.good, hit.power, hit.grade === 'Edged');
  const when = hit.name === 'Block' ? '' : timingWord(hit.err), last = res.events.at(-1);
  st = { s: 'field', done: true, t: now(), rel: st.rel, t0: at, uc, d, hit, res, speed, rec, when, seen: 0, shift: here(), told: res.on ? i * DT + .15 : res.out ? last.t + .12 : res.rope ? (res.path.length - 1) * DT : res.end - .5, reach: res.path.reduce((m, p) => Math.max(m, Math.hypot(p[0], p[2])), 0), top: res.path.reduce((m, p) => Math.max(m, p[1]), 0) };
  if (ground) { ground.setBall(hit.p); ground.fx.chips(hit.p); ground.kick(hit.power * hit.good); ground.shot(/Defence|Block/.test(hit.name) || res.on ? 'behind' : 'follow', { behind: res.path[Math.min(res.path.length - 1, 40)][2] > 1.5, late: .32 }); }
  if (hit.power > .5 && hit.good > .5) snd.roar(.35 + hit.good * .4, res.rope ? 2.6 : 1.4);
  call(hit.name, `${hit.grade === 'Edged' ? 'Edged' : hit.grade}, to ${place(res.path.at(-1))}`, 1500); if (when) meter(hit.err, hit.grade);
}
const place = p => nameOf([p[0] * opt.hand, p[2]]).toLowerCase();
// the timing bar: how early or late the bat met the ball
function meter(err, grade) { const m = $('meter'); m.hidden = false; $('meterDot').style.left = 50 + Math.max(-1, Math.min(1, err / 220)) * 50 + '%'; $('meterText').textContent = `${timingWord(err)}${Math.abs(err) > 20 ? `, ${Math.abs(Math.round(err))} ms` : ''}`; $('meterText').className = grade === 'Middled' ? 'good' : grade === 'Good contact' ? '' : 'bad'; $('meterTip').textContent = Math.abs(err) <= WINDOW.middle ? '' : err < 0 ? 'Swing a little later' : 'Swing a little sooner'; }
const HOW = { stand: 'Caught', jump: 'Jumping catch', dive: 'Diving catch' }, SAVE = { pick: 'Fielded', slide: 'Sliding stop' };
const by = n => n === 'Keeper' || n === 'Bowler' ? `by the ${n.toLowerCase()}` : /slip|gully|leg$|point$|man$/i.test(n) ? `at ${n.toLowerCase()}` : `by ${n.toLowerCase()}`;
function tellResult() {
  const { hit, res, speed, rec } = st, e = res.events.at(-1), ran = e ? Math.round(e.d) : 0; st.said = true; let big, sub;
  if (res.on) { big = 'Bowled!'; sub = 'Played on: off the bat and into the stumps'; snd.stumps(); snd.cheer(); ground?.bowled(true); }
  else if (res.out) { big = 'Caught!'; sub = `${HOW[res.mode]} ${by(res.by)}${ran > 3 ? `, from ${ran} m away` : ''}`; snd.thud(); snd.cheer(); }
  else { big = res.runs === 6 ? 'Six!' : res.rope ? 'Four!' : res.runs ? `${res.runs} run${res.runs > 1 ? 's' : ''}` : 'No run'; sub = `${hit.name}, ${Math.round(st.reach)} m${res.by ? `. ${SAVE[res.mode]} ${by(res.by)}` : ''}`; if (res.rope) snd.cheer(); }
  st.big = big; $('gun').hidden = false; if (res.rope) ground?.celebrate(res.runs); if (res.out || res.rope) ground?.excite(1); else if (res.runs) ground?.excite(.3); call(big, sub); link.tell({ type: 'result', big, sub: `${hit.name}. ${st.when || 'Solid defence'}.`, speed, out: res.out });
  if (res.out || res.rope || res.runs) mates?.signal(res.on || res.out ? 'out' : res.runs === 6 ? 'six' : res.rope ? 'four' : '');
  record({ err: st.when ? hit.err : null, contact: true, where: hit.where, shot: hit.name, grade: hit.grade, speed, power: hit.power, runs: res.runs, out: res.out, how: res.on ? 'Bowled' : res.out ? 'Caught' : '', fielder: res.by || '', end: res.path.at(-1), dist: Math.round(st.reach), backlift: rec.backlift });
}
function finishMiss() {
  const d = st.d, m = st.miss, h = opt.hand, pad = st.pad, landed = d.pos(d.bounce)[0] * h, lbw = pad && d.hitsStumps && landed > -.15 && (Math.abs(pad.p[0]) < .16 || !m), stumped = !pad && !d.hitsStumps && d.spin && !d.wide && feet.z > .5;
  const out = pad ? lbw : d.hitsStumps || stumped, wide = !!match && d.wide && !m, how = lbw ? 'LBW' : stumped ? 'Stumped' : out ? 'Bowled' : '', big = out ? how + (how === 'LBW' ? '' : '!') : wide ? 'Wide' : pad ? 'Hit on the pad' : m?.wide ? 'Out of reach' : m ? 'Missed' : 'Left alone';
  const sub = lbw ? 'It was hitting the stumps' : stumped ? 'Out of your crease, and the keeper was quick' : wide ? 'One run, and the ball is bowled again' : m?.wide ? 'Move closer to the ball, or reach for it' : m ? timingWord(m.err) : out ? 'Swing, or put the bat in its way' : 'Good leave';
  st = { ...st, s: 'over', live: true, t: now(), ms: 1900, out, how, big, shift: here(), when: m ? timingWord(m.err) : '' }; if (m && !m.wide) meter(m.err, 'Edged'); if (stumped) { snd.stumps(); ground?.bowled(true); } if (out) { snd.cheer(); mates?.signal('out'); } else if (m) snd.gasp();
  $('gun').hidden = false; if (out) ground?.excite(1); call(big, sub); link.tell({ type: 'result', big, sub, speed: m ? m.speed : 0, out });
  record({ err: m ? m.err : null, contact: false, where: '', shot: m ? 'Miss' : 'No shot', grade: m ? m.grade : '', speed: m ? m.speed : 0, power: m ? m.power : 0, runs: wide ? 1 : 0, wide, out, how, fielder: '', end: null, dist: 0, backlift: m ? m.backlift : 0 });
}
function record(b) {
  balls.push({ n: balls.length + 1, type: st.d.name, pace: st.d.kmh, adj: opt.adj, ...b }); dirty = true;
  if (match) { st.ended = addBall(match, b); bowlerSay({ type: 'result', big: st.big, sub: `${b.speed ? `${st.when}. ` : ''}${scoreLine()}` }); }
  if (opt.auto === 'on') { const e = balls.filter(x => x.err !== null && Math.abs(x.err) < 260).slice(-6).map(x => x.adj - x.err).sort((x, y) => x - y), want = e.length > 3 ? Math.max(-150, Math.min(150, Math.round(e[e.length >> 1] / 5) * 5)) : opt.adj; if (Math.abs(want - opt.adj) >= 20) setAdj(Math.round((opt.adj + want) / 10) * 5); } // half way there, a ball at a time
}
let callT; function call(a, b = '', ms) { clearTimeout(callT); $('callBig').textContent = a; $('callSub').textContent = b; if (ms) callT = setTimeout(() => { $('callBig').textContent = $('callSub').textContent = ''; }, ms); }

/* ---------- replay: the same ball again, slowly, from the bowler's side, with its numbers ---------- */
function facts() {
  const { d, hit, miss, res, rec } = st, m = hit || miss, h = opt.hand, move = d.turn > .5 ? [['Turn', `${d.turn.toFixed(1)}°`]] : d.bend > .1 ? [['Swing', `${Math.round(d.bend * 100)} cm`]] : [['Movement', 'None']];
  const off = Math.abs(d.line) - .15, stumps = d.hitsStumps ? 'Hitting' : off > 0 && d.height < .9 ? `Missing by ${Math.max(1, Math.round(off * 100))} cm` : 'Going over';
  const ball = [['Ball', d.name], ['Speed', `${d.kmh} km/h`], ['Speed at the bat', `${Math.round(Math.hypot(...d.vel(hit ? st.uc : d.arrive)) * KMH)} km/h`], ['Length', lengthName(d.zB)], ['Line', lineName(d.line, h)], ...move, ['Time to react', `${d.arrive.toFixed(2)} s`]];
  const step = st.foot, foot = !step ? '' : step.z > .5 ? 'Down the pitch' : step.s > .55 ? 'Front foot' : step.bk > .5 ? 'Back foot' : 'In the crease'; const swing = m && !(hit && !st.when) ? [['Timing', `${timingWord(m.err)}`], ['Off by', `${Math.abs(Math.round(m.err))} ms`], ['Bat speed', `${hit ? st.speed : miss.speed} km/h`], ['Power', `${Math.round(Math.min(1, m.power) * 100)}%`], ['Backlift', `${rec ? rec.backlift : miss.backlift}°`], ['Contact', hit ? hit.where : 'None'], ['Footwork', foot || 'In the crease']] : [['Timing', hit ? 'Bat held still' : 'No swing'], ['Contact', hit ? hit.where : 'None'], ['Footwork', foot || 'In the crease']];
  const out = hit ? [['Shot', hit.name], ['Placement', place(res.path.at(-1)).replace(/^./, c => c.toUpperCase())], ['Ball speed', `${Math.round(hit.exit * KMH)} km/h`], ['Launch angle', `${Math.round(hit.el)}°`], ['Distance', `${Math.round(st.reach)} m`], ['Highest point', `${st.top.toFixed(1)} m`], ['Result', st.big.replace('!', '')], ...(res.by ? [['Fielder', `${res.by}${res.mode === 'dive' ? ', diving' : res.mode === 'jump' ? ', jumping' : res.mode === 'slide' ? ', sliding' : ''}`]] : [])] : [['Result', st.big.replace('!', '')], ['At the stumps', stumps], ['Height there', `${Math.round(d.height * 100)} cm`]];
  return [['The ball', ball], ['Your swing', swing], ['The result', out]];
}
function startReplay(t) {
  const { d, hit, res, uc, rel, shift } = st, move = hit ? uc * 1000 + rel - hit.tb : balls.at(-1)?.adj ?? opt.adj, bat = hist.filter(x => x.t > rel - 500 - Math.abs(move) && x.t < rel + d.end * 1000 + 1500).map(x => ({ u: (x.t + move - rel) / 1000, blade: x.blade, face: x.face, g: x.g, see: x.see, feet: x.feet }));
  const stop = hit ? uc : d.arrive, at = bat.reduce((a, x) => Math.abs(x.u - stop) < Math.abs((a?.u ?? 99) - stop) ? x : a, null); st = { ...st, s: 'replay', t, u: Math.max(0, stop - 1.05), last: t, bat, stop, till: hit ? uc + Math.min(1.5, res.path.length * DT) : d.end + .35, shift, k: 0, foot: at?.feet };
  $('stage').classList.add('replaying'); $('meter').hidden = true; const box = $('stats'); box.replaceChildren(...facts().map(([name, rows]) => { const s = document.createElement('section'), h = document.createElement('h3'), l = document.createElement('dl'); h.textContent = name; for (const [a, b] of rows) { const w = document.createElement('div'), x = document.createElement('dt'), y = document.createElement('dd'); x.textContent = a; y.textContent = b; w.append(x, y); l.append(w); } s.append(h, l); return s; })); $('replay').hidden = false; call('', '');
  contactCard(hit); if (ground) { ground.bowled(false); ground.setBall(d.pos(st.u)); ground.shot('replay', { angle: opt.angle || (balls.length % 2 ? 'side' : 'front') }); } mates?.signal(''); team?.place(men); press('angle', ground?.so.angle);
}
function replayOff() { $('replay').hidden = true; $('stage').classList.remove('replaying'); }
function afterBall() {
  const end = match && st.ended; replayOff(); $('meter').hidden = true; call('', '');
  if (end === 'innings' || end === 'match') { inning = balls.length; setOn(false); free(); return end === 'match' ? matchOver() : inningsOver(); }
  if (end === 'over') { const s = batting(match); clearBall(); layout(); call('End of the over', `${s.name} ${s.runs}/${s.outs}. ${chase(match)}`); st = { s: 'pause', t: now(), ms: 2200 }; return; }
  on ? next() : free();
}
document.querySelectorAll('[data-angle]').forEach(b => { b.onclick = () => { opt.angle = b.dataset.angle; press('angle', opt.angle); if (st.s === 'replay') { ground?.shot('replay', { ...ground.so, angle: opt.angle }); st = { ...st, u: Math.max(0, st.stop - .7), k: 0, knock: false, fell: false }; ground?.bowled(false); } b.blur(); }; });
$('skip').onclick = () => { if (st.s === 'replay') afterBall(); $('skip').blur(); };

/* ---------- two-player match: one phone bats, the other bowls ---------- */
const scoreLine = () => { const s = batting(match); return `${s.name} ${s.runs}/${s.outs} after ${oversText(s.balls)} overs. ${chase(match)}`; };
const bowlerSay = m => bowlerLink?.tell(m);
function askBowler() { if (st.s === 'wait') bowlerSay({ type: 'turn', hand: opt.hand, name: bowling(match).name, score: scoreLine() }); }
function pairBowler() {
  if (bowlerLink) return; const l = bowlerLink = new Laptop(), q = window.qrcode(0, 'M'); q.addData(`${location.origin}/bowl.html#${l.room}`); q.make(); $('bqr').innerHTML = q.createSvgTag({ cellSize: 4, margin: 0, scalable: true }); $('bcode').textContent = l.room; $('burl').textContent = location.host + '/bowl.html';
  const say = () => { $('bstate').textContent = l.open ? 'Bowler\'s phone connected' : 'Second phone: scan to bowl'; $('bqr').hidden = $('balt').hidden = l.open; $('startMatch').disabled = !l.open || tracker.heading === null; $('mhint').textContent = !l.open ? 'Connect the bowler\'s phone to start.' : tracker.heading === null ? 'Now connect the bat phone.' : ''; }; l.say = say; say();
  l.on('open', () => { say(); if (match) { bowlerSay({ type: 'wait', text: 'Connected. Waiting for the batter.' }); askBowler(); } else bowlerSay({ type: 'wait', text: 'Connected. Start the match on the laptop.' }); })
    .on('close', () => { say(); if (match && !match.done && COMING.includes(st.s)) { setOn(false); call('Bowler\'s phone dropped out', 'It should reconnect by itself. Then start bowling again.', 6000); } })
    .on('expired', () => { bowlerLink = null; if (!$('matchBox').hidden) pairBowler(); }).on('msg', onBowler); l.listen();
}
function onBowler(m) {
  if (m.type === 'hello' && !match) bowlerSay({ type: 'wait', text: 'Connected. Start the match on the laptop.' });
  if (!match || st.s !== 'wait') return;
  if (m.type === 'field' && PRESETS[m.name]) { opt.spots = preset(m.name); layout(); dirty = true; }
  if (m.type === 'deliver' && BALLS[m.ball] && [m.x, m.z, m.pace].every(Number.isFinite)) { bowlerSay({ type: 'wait', text: 'Running in when the batter is still.' }); deliver(makeDelivery({ type: m.ball, speed: SPEEDS[opt.speed], hand: opt.hand, aim: { x: m.x, z: m.z, pace: m.pace } })); }
}
function banner(big, sub, go) { $('bannerBig').textContent = big; $('bannerSub').textContent = sub; $('bannerGo').textContent = go; $('banner').hidden = false; }
function inningsOver() {
  const s = match.sides[0], o = match.sides[1]; match.inn = 1; tracker.setHeading(null); frame = null; dirty = true;
  banner(`${o.name} needs ${target(match)} to win`, `${s.name} made ${s.runs}/${s.outs}. Now swap phones: ${o.name} takes the bat phone, points it at this screen and taps Ready.`, 'Got it');
  link.tell({ type: 'swap', text: `${o.name} bats now` }); bowlerSay({ type: 'swap', text: `${s.name} bowls now. Waiting for the batter.` }); $('bowl').disabled = true;
}
function matchOver() { const r = result(match); dirty = true; snd.cheer(); banner(r.win ? `${r.win} wins` : 'It\'s a tie', `${r.by}. ${match.sides.map(s => `${s.name} ${s.runs}/${s.outs} (${oversText(s.balls)})`).join(', ')}.`, 'Play again'); link.tell({ type: 'result', big: r.win ? `${r.win} wins` : 'Tie', sub: r.by, speed: 0 }); bowlerSay({ type: 'wait', text: r.win ? `${r.win} wins ${r.by}.` : 'It\'s a tie.' }); }
$('bannerGo').onclick = () => { $('banner').hidden = true; if (match?.done) { endMatch(); panel('matchBox'); } };
$('startMatch').onclick = () => { setOn(false); free(); const v = id => $(id).value; match = newMatch({ overs: v('overs'), wickets: v('wkts'), names: [v('n1'), v('n2')] }); $('overs').value = match.overs; $('wkts').value = match.wickets; inning = balls.length; stage(); panel(null); setOn(true); };
function endMatch() { match = null; $('banner').hidden = true; if (st.s === 'wait' || on) { setOn(false); if (st.s !== 'field' && st.s !== 'over') free(); } bowlerSay({ type: 'wait', text: 'The match has ended. Start another on the laptop.' }); stage(); }
$('endMatch').onclick = () => { if (match?.done || confirm('End this match?')) { endMatch(); panel(null); } };
function stage() { $('stage').classList.toggle('match', !!match); $('setup').hidden = !!match; $('endMatch').hidden = !match; $('matchBtn').textContent = match ? 'Match' : '2 players'; dirty = true; }
for (const b of document.querySelectorAll('[data-step]')) b.onclick = () => { const i = $(b.dataset.for); i.value = Math.max(+i.min, Math.min(+i.max, (Math.round(+i.value) || +i.min) + Number(b.dataset.step))); };

function step(t, dt) {
  const d = st.d, hold = team?.handPos(); cx = { mode: 'stand', d };
  if (st.s === 'ready') { // time to walk back from the laptop and take guard
    const left = Math.ceil(st.secs - (t - st.t) / 1000); if (left !== st.n && left > 0) { st.n = left; call(String(left), 'Take guard: hold the phone like the bat\'s handle, blade pointing at the floor'); snd.step(.2); link.tell({ type: 'count', n: left }); } if (left <= 0) next();
  } else if (st.s === 'pause') { if (t - st.t > st.ms) { call('', ''); on ? next() : free(); }
  } else if (st.s === 'show') { if (t - st.t > 2300) { st = { s: 'guard', t, d }; call('', ''); }
  } else if (st.s === 'guard') {
    const wait = teamState === 'loading'; if (t - st.t > 1600) call(wait ? 'Players walking out' : 'Get ready', wait ? 'The first ball takes a moment to load.' : faceSet ? 'Hold the bat still, up or down, and the bowler comes in.' : 'Hold the bat still, blade down, and the bowler comes in.');
    if (!wait && t - st.t > 700 && frame && t - lastMotion < 250 && (faceSet || frame.lift < 75) && tracker.still(450)) { st = { s: 'run', t, d, dur: (team ? team.dur(d) : 2.4) * 1000, foot: 0 }; call('', ''); link.tell({ type: 'run' }); if (match) bowlerSay({ type: 'wait', text: 'Running in.' }); }
  } else if (st.s === 'run') {
    const u = t - st.t, n = Math.floor(u / 285); cx = { mode: 'run', d, tb: u / 1000 }; if (n > st.foot && u < st.dur - 400) { st.foot = n; snd.step(.05 + .12 * u / st.dur); }
    if (ground && opt.path === 'on' && !match) { const o = .85 * Math.min(1, Math.max(0, (st.dur - 500 - u) / 900)); ground.path.m.material.opacity = o; if (!o) ground.showPath(null); }
    if (u >= st.dur) { ground?.showPath(null); const rel = st.t + st.dur; st = { s: 'live', t, rel, d }; marks.push({ t: rel + d.arrive * 1000 - opt.adj, label: 'Ball' }); snd.release(); $('gunKmh').textContent = `${d.kmh} km/h`; $('gunName').textContent = match || opt.path === 'off' ? '' : d.name; link.tell({ type: 'ball' }); st.foot = null; }
  }
  if (st.s === 'live' || (st.s === 'over' && st.live)) {
    const p = st.s === 'live' && st.plan, real = (t - st.rel) / 1000; st.lag = (st.lag || 0) + ((p ? p.lag : 0) - (st.lag || 0)) * (p ? Math.min(1, dt / Math.max(.012, p.hit.uc + p.lag - real)) : 1 - Math.exp(-dt * 6)); // ease the ball so that it is at the bat when the bat gets there
    const u = real - st.lag; st.now = u; if (st.s === 'live' && !st.pad && batter?.legs && u > .1) { const p = onPads(d, batter.legs, st.padded || 0, u); st.padded = u; if (p) { st.pad = { ...p, path: fly(p.p, [(p.p[0] > here() ? 1 : -1) * 1.3, .9, -1.9]).path }; snd.pad(); } }
    if (u > d.bounce && !st.puff) { st.puff = true; ground?.fx.dust(d.pos(d.bounce), d.spin ? .8 : 1.1); }
    cx = { mode: 'live', d, since: u, ball: missBall(st, u), cheer: st.out, pad: !!st.pad }; ground?.setBall(!d.hitsStumps && !st.pad && u > d.tKeeper && hold ? hold : cx.ball);
    if (u > d.end + .04 && !st.taken && !st.pad) { st.taken = true; if (d.hitsStumps) { snd.stumps(); snd.cheer(); ground?.bowled(true); } else snd.thud(); }
    if (st.s === 'live' && u * 1000 > Math.max(d.end * 1000, d.arrive * 1000 + WINDOW.edge - Math.min(0, opt.adj)) + 130) finishMiss();
  } else if (st.s === 'field') {
    const r = st.res, u = (t - st.t0) / 1000, ball = fieldAt(r, u, hold), e = r.events[st.seen];
    if (e && u > e.t) { st.seen++; if (e.kind === 'drop') { snd.gasp(); call('Dropped!', by(e.name).replace(/^./, c => c.toUpperCase()), 1300); } else if (e.kind === 'misfield') call('Misfield', '', 900); else if (e.kind === 'stop') snd.thud(); }
    cx = { mode: 'field', u, d, res: r, ball, cheer: r.out && u > (r.events.at(-1)?.t ?? r.end - 1.6) + .5, runs: running(r, u) }; ground?.setBall(ball); ground?.flash(u >= 0 && u < .05 && st.hit.power > .2 ? st.hit.p : null, u);
    if (!st.said && u > st.told) tellResult(); if (st.said && u > r.end && u > st.told + 1.1) opt.replay === 'on' ? startReplay(t) : afterBall();
  } else if (st.s === 'replay') {
    const dt = Math.min(.3, (t - st.last) / 1000), near = st.u - st.stop; st.last = t; st.u += dt * (near < -.2 ? .5 : near < -.05 ? .16 : near < .05 ? .055 : near < .16 ? .2 : .55); // nearly stopped as bat meets ball
    const u = st.u, r = st.res, hitU = r ? u - st.uc : -1;
    const ball = hitU >= 0 ? r.path[Math.min(r.path.length - 1, Math.floor(hitU / DT))] : missBall(st, u); cx = hitU >= 0 ? { mode: 'field', u: hitU, d, res: r, ball } : { mode: 'live', d, since: u, ball };
    if (ground) { ground.setBall(ball); const tr = []; for (let x = 0; x < Math.min(u, r ? st.uc : st.pad ? st.pad.u : d.end); x += .02) tr.push(d.pos(x)); if (r) for (let i = 0; i * DT < hitU && i < r.path.length; i += 3) tr.push(r.path[i]); tr.push(ball); ground.setBallTrail(tr, tr.length - 1); Object.assign(ground.so, { away: (hitU - .17) / .5, near }); ground.flash(hitU >= 0 && hitU < .05 ? st.hit.p : null, hitU); if ((r?.on ? hitU > (r.path.length - 1) * DT : !r && d.hitsStumps && !st.pad && u > d.end) && !st.fell) { st.fell = true; ground.bowled(true); } }
    if (hitU >= 0 && !st.knock) { st.knock = true; snd.hit(st.hit.good, .4, st.hit.grade === 'Edged'); } if (u > st.till + .55) afterBall();
  }
  if (st.s === 'over' && t - st.t > st.ms) opt.replay === 'on' ? startReplay(t) : afterBall();
  if (['ready', 'wait', 'guard', 'run', 'show', 'pause'].includes(st.s) && ground) ground.setBall(hold);
}
const missBall = (s, u) => { const { d, pad } = s; if (!pad || u < pad.u) return d.pos(Math.min(u, d.end)); return pad.path[Math.min(pad.path.length - 1, Math.floor((u - pad.u) / DT))]; };
function running(r, u) { // between the wickets: how far the batters have run, both cross once per run
  if (!r.runs || r.rope || r.out || u < .55) return null; const L = 17.6, all = r.runs * L, k = Math.min(1, (u - .55) / (r.back - .8)), e = k < .15 ? k * k / .3 : k - .075, d = all * Math.min(1, e / .925), n = Math.min(r.runs - 1, Math.floor(d / L)), into = Math.min(L, d - n * L); return { back: n % 2 === 1, into, L, v: k >= 1 ? 0 : all / (r.back - .8) };
}
function fieldAt(r, u, hold) { // where the ball is u seconds after it was hit, including the throw back
  const i = Math.max(0, Math.min(r.path.length - 1, Math.floor(u / DT))), done = i === r.path.length - 1;
  if (done && r.throwAt && u > r.throwAt) { const a = st.from ||= hold || r.path[i], T = r.back - r.throwAt, k = Math.min(1, (u - r.throwAt) / T); return k < 1 ? a.map((v, j) => v + (r.to[j] - v) * k + (j === 1 ? 4.9 * T * T * k * (1 - k) : 0)) : hold || r.to; }
  return done && !r.rope && hold ? hold : r.path[i];
}
// feet first, then the bat the player is holding; in a replay, both as they were recorded
function footwork(t, dt) {
  const phase = st.s === 'live' ? 'live' : st.s === 'run' ? 'run' : ['field', 'over', 'replay'].includes(st.s) ? 'after' : st.s === 'free' ? 'free' : 'guard';
  feet.update(dt, { phase, d: st.d, u: st.now || 0, hand: opt.hand, hands: frame ? tracker.hands : null, calm: !frame || (!tracker.cand && frame.speed < 5) }); if (ground) { ground.shift = feet.x; ground.adv = feet.z; }
}
const unitMix = (a, b, k) => { const v = a.map((x, i) => x + (b[i] - x) * k), l = Math.hypot(...v) || 1; return v.map(x => x / l); }, mix = (a, b, k) => a.map((x, i) => x + (b[i] - x) * k), smooth = x => { x = Math.max(0, Math.min(1, x)); return x * x * (3 - 2 * x); };
function drawBat(t, dt) {
  if (!ground) return; const h = opt.hand; let see = null, g, F = feet, cut = false, help = [0, 0, 0], k = 1 - Math.exp(-dt * 4);
  const live = ['live', 'field'].includes(st.s) || (st.s === 'over' && st.live), o = { hand: h, play: live, ball: ground.ball.position.y > -1 ? ground.ball.position.toArray() : [.4, 1.6, -19], shot: st.hit && st.s === 'field' ? st.hit.name : '' };
  if (st.s === 'field' && cx.runs && batter) { const r = cx.runs, z = r.back ? -18.9 + r.into : -1.3 - r.into, side = -1.05 * h; batter.jog(dt, side, z, r.v ? (r.back ? 0 : Math.PI) : 0, r.v); ground.batOn = true; ground.setTrail([]); mates?.run(r, side); return; }
  if (st.s === 'replay') {
    const b = st.bat; while (st.k < b.length - 1 && b[st.k + 1].u < st.u) st.k++; const p = b[st.k], q = b[Math.min(b.length - 1, st.k + 1)]; if (!p) return; const w = q.u > p.u ? Math.max(0, Math.min(1, (st.u - p.u) / (q.u - p.u))) : 0; see = { blade: unitMix(p.blade, q.blade, w), face: unitMix(p.face, q.face, w) }; g = mix(p.g, q.g, w); F = Object.fromEntries(['x', 'z', 's', 'bk'].map(n => [n, p.feet[n] + (q.feet[n] - p.feet[n]) * w]));
    o.play = true; if (!st.begun) st.begun = cut = true; if (st.hit) { o.shot = st.u > st.uc + .02 ? st.hit.name : ''; help = st.hit.fix.map(x => x * smooth((st.u - st.uc + .3) / .28) * (1 - smooth((st.u - st.uc - .06) / .35))); k = 1; }
  } else if (frame) {
    see = prevFrame?.see && t - lastMotion < 120 ? ahead(prevFrame.see, frame.see, t - frame.t) : frame.see; g = feet.carry(see.g);
    if (st.s === 'live') { // the hands drift to the ball's line as it arrives, within what the help setting allows
      const w = toWorld(g, feet, h), z = w[2] + see.blade[2] * .53, when = st.d.when(Math.min(-.3, z)), u = (t - st.rel) / 1000, H = HELP[opt.help]; if (u > when - .5 && u < when + .05) { const p = st.d.pos(when), dx = p[0] - w[0] - see.blade[0] * .53, dy = p[1] - w[1] - see.blade[1] * .53, flat = 1 - Math.abs(see.blade[1]); if (Math.abs(dx) < H.side * 1.4) help = [Math.max(-H.side, Math.min(H.side, dx)) * .45, Math.max(-H.up, Math.min(H.up, dy)) * smooth(flat * 2) * .45, 0]; k = 1 - Math.exp(-dt * 11); } else k = 1 - Math.exp(-dt * 7); }
    if (st.s === 'live' && st.plan) { help = st.plan.hit.fix; k = Math.min(1, dt / Math.max(.012, st.plan.hit.uc + st.plan.lag - (t - st.rel) / 1000)); }
    else if (st.s === 'field' && t - st.t < 110) { help = st.hit.fix; k = 1 - Math.exp(-dt * 40); }
  }
  if (!see) return; assist = mix(assist, help, k); const a = local(assist, h); g = g.map((x, i) => x + a[i]); const w = onGround(toWorld(g, F, h), see.blade); g[1] = w[1]; const rest = F.s === undefined ? g : feet.carry.call(F, restHands(angle.push(local(see.blade, h)), see.blade[0] * h));
  ground.batOn = true; if (batter) { batter.update(dt, { ...o, ...see, feet: F, g, dev: g.map((x, i) => x - rest[i]), cut }); ground.setTrail(batter.trail); } ground.pose(see.blade, see.face, w);
}

/* ---------- drawing ---------- */
function bigScreen() { // the stadium screens show the score, and the big moments
  const M = match && batting(match); ground?.screen(st.big && ['field', 'over'].includes(st.s) && /^(FOUR|SIX|OUT|Four|Six|Bowled|Caught|LBW|Stumped)/i.test(st.big) ? { big: st.big.replace(/!$/, '').toUpperCase(), out: !/four|six/i.test(st.big) } : { name: M ? M.name : 'You', score: `${M ? M.runs : balls.reduce((a, b) => a + b.runs, 0)}-${M ? M.outs : balls.filter(b => b.out).length}`, overs: $('bOvers').textContent, note: (M && chase(match)) || (balls.at(-1)?.shot ? `Last ball: ${balls.at(-1).shot}` : '') });
}

const set = (id, v) => { const e = $(id); if (e.textContent !== v) e.textContent = v; };
let last = now(), slow = 0;
function loop() {
  requestAnimationFrame(loop); const t = now(), dt = Math.min(.1, (t - last) / 1000); last = t; step(t, dt); footwork(t, dt); if (mates) { mates.hand = opt.hand; mates.update(dt, cx, st.s === 'replay'); } if (team) { team.slow = ground.low >= 3; team.update(dt, cx, ground.camPos); }
  drawBat(t, dt); drawSetup();
  ground?.render(dt);
  if (t - slow > (st.s === 'live' || st.s === 'run' ? 125 : 80)) { slow = t; bigScreen(); mini(); tiles(t); while (marks[0]?.t < t - 9000) marks.shift(); if (!$('tracker').hidden) { speedT.draw(hist, t, marks); forceT.draw(force, t, []); } $('stage').classList.toggle('busy', ['run', 'live', 'field', 'over'].includes(st.s)); $('stage').classList.toggle('free', st.s === 'free' && tracker.heading !== null && $('call').textContent === '' && !document.querySelector('.pop:not([hidden])')); if (dirty) { dirty = false; summary(); } }
}
function mini() { const p = ground?.ball.position, m = team ? team.men.map(m => [m.px ?? m.x, m.pz ?? m.z]) : men.map(f => [f.x, f.z]), i = st.res ? Math.min(st.res.path.length - 1, Math.max(0, Math.floor((st.s === 'replay' ? st.u - st.uc : (now() - st.t0) / 1000) / DT))) : 0; radar($('mini'), m, p && p.y > -1 ? [p.x, p.z] : null, st.res && ['field', 'replay'].includes(st.s) ? st.res.path.slice(0, i + 1) : null, here(), BOUNDARY, PITCH_MID); }
let tileT = 0;
function tiles(t) {
  if (t - tileT < 120) return; tileT = t; const live = frame && t - lastMotion < 600, f = frame, x = link.stats;
  if (link.open) status(live ? `Live${ground?.fps ? `, ${ground.fps} fps` : ''}` : frame ? 'No motion arriving' : 'Connected', live || !frame ? 'on' : 'bad');
  set('tSpeed', live ? String(Math.round(Math.max(...hist.slice(-7).map(h => h.v)))) : '–'); set('tBest', best ? String(best) : '–');
  set('tLift', live ? Math.round(f.lift) + '°' : '–'); set('tDir', live ? sector(f.blade) : '–');
  const fz = live ? f.face : null; set('tFace', live ? (Math.hypot(fz[0], fz[2]) < .3 ? 'Flat' : Math.round(Math.abs(Math.atan2(fz[0], -fz[2]) * 180 / Math.PI)) + '°') : '–');
  const o = live ? tracker.hands.off.map(x => String(Math.round(x * 100))) : ['–', '–', '–']; set('tFwd', o[0]); set('tUp', o[1]); set('tOff', o[2]);
  set('tGyro', live ? String(Math.round(f.gyro)) : '–'); set('tG', live ? force[force.length - 1].v.toFixed(1) : '–');
  set('tDelay', link.open && x.delay !== null ? x.delay.toFixed(x.delay < 10 ? 1 : 0) : '–'); set('tRate', link.open ? String(x.rate) : '–'); set('tLoss', link.open ? x.loss.toFixed(1) : '–');
}
function summary() {
  const M = match && batting(match), free = balls.slice(inning), over = M ? M.last.slice(-6) : free.slice(-6).map(b => b.out ? 'W' : b.runs), legal = free.filter(b => !b.wide).length;
  set('bName', M ? M.name : 'You'); set('runs', String(M ? M.runs : balls.reduce((a, b) => a + b.runs, 0))); set('outs', String(M ? M.outs : balls.filter(b => b.out).length)); set('balls', String(balls.length)); set('bOvers', M ? `${oversText(M.balls)} of ${match.overs} overs` : `${oversText(legal)} overs`); set('mNeed', M ? chase(match) : '');
  $('last').replaceChildren(...over.map(v => { const i = document.createElement('i'); v = String(v); i.textContent = v === '0' ? '•' : v; i.className = v === '4' ? 'four' : v === '6' ? 'six' : /W$/.test(v) && !/wd/i.test(v) ? 'out' : ''; return i; })); if ($('tracker').hidden) return;
  timing($('cTime'), balls); shotMap($('cMap'), balls, BOUNDARY, PITCH_MID, opt.spots.map(s => [s[0] * opt.hand, s[1]]));
  const e = balls.filter(b => b.err !== null).slice(-8).map(b => b.err).sort((a, b) => a - b), med = e.length ? e[e.length >> 1] : 0, sug = Math.max(-150, Math.min(150, Math.round((opt.adj - med) / 5) * 5));
  $('auto').hidden = opt.auto === 'on' || e.length < 5 || Math.abs(med) < 25 || sug === opt.adj; $('auto').textContent = `Set to ${sug} ms, from your last ${e.length} swings`; $('auto').dataset.v = sug;
  const B = tab === 'B', cols = B ? ['Ball', 'Type', 'Shot', 'Timing', 'Result'] : ['Swing', 'Speed', 'Backlift', 'Towards', 'Used for'];
  const rows = B ? balls.slice().reverse().map(b => [b.n, b.type, b.shot, b.err === null ? '–' : `${Math.abs(Math.round(b.err))} ms ${b.err < 0 ? 'early' : 'late'}`, b.out ? b.how : b.wide ? 'Wide' : b.contact ? b.runs + (b.runs === 1 ? ' run' : ' runs') : '–']) : swings.slice(-200).reverse().map(s => [s.n, s.speed + ' km/h', s.backlift + '°', s.dir, s.use]);
  const row = (tag, a) => { const r = document.createElement('tr'); a.forEach(v => { const c = document.createElement(tag); c.textContent = v; r.append(c); }); return r; };
  const tb = document.querySelector('#log table'); tb.hidden = !rows.length; tb.tHead.replaceChildren(row('th', cols)); tb.tBodies[0].replaceChildren(...rows.map(r => row('td', r)));
  $('empty').textContent = rows.length ? '' : B ? 'Balls you face will be listed here.' : 'Every swing is listed here, with or without a ball.';
  $('csvLog').disabled = !balls.length && !swings.length; $('csvRaw').disabled = !swings.length && !balls.length && raw.length < 2; $('clear').disabled = $('csvRaw').disabled;
}
addEventListener('resize', () => { dirty = true; });

// a picture of the bat with the spot where the ball met it
function contactCard(hit) {
  const c = $('cBat'), g = c.getContext('2d'), W = c.width, H = c.height, y = s => 74 + (s - .13) / .63 * (H - 84), x = v => W / 2 + v * 640; g.clearRect(0, 0, W, H);
  g.fillStyle = '#26384f'; g.fillRect(W / 2 - 11, 0, 22, 62); g.fillStyle = '#E3C68F'; g.beginPath(); g.moveTo(W / 2 - 12, 52); g.quadraticCurveTo(x(-.054), 60, x(-.054), 92); g.lineTo(x(-.054), H - 22); g.quadraticCurveTo(x(-.05), H - 6, W / 2, H - 5); g.quadraticCurveTo(x(.05), H - 6, x(.054), H - 22); g.lineTo(x(.054), 92); g.quadraticCurveTo(x(.054), 60, W / 2 + 12, 52); g.fill();
  const k = g.createRadialGradient(W / 2, y(.53), 2, W / 2, y(.53), 34); k.addColorStop(0, 'rgba(60,140,20,.75)'); k.addColorStop(1, 'rgba(60,140,20,0)'); g.fillStyle = k; g.save(); g.translate(0, y(.53)); g.scale(1, 1.7); g.translate(0, -y(.53)); g.fillRect(0, y(.53) - 40, W, 80); g.restore();
  $('touchText').textContent = hit ? hit.where : 'Didn\'t touch it'; if (!hit) return; const [px, s] = hit.at, X = x(Math.max(-.095, Math.min(.095, px))), Y = y(s); g.fillStyle = '#fff'; g.strokeStyle = '#D92D20'; g.lineWidth = 5; g.beginPath(); g.arc(X, Y, 14, 0, 7); g.fill(); g.stroke();
}

/* ---------- controls ---------- */
if (opt.cam === 'on') camera('on');
const statsOpen = v => { $('tracker').hidden = !v; $('app').classList.toggle('open', v); $('statsBtn').setAttribute('aria-expanded', String(v)); keep.set('stats', v ? 'on' : 'off'); dirty = true; }; $('statsBtn').onclick = () => { statsOpen($('tracker').hidden); $('statsBtn').blur(); }; $('statsX').onclick = () => statsOpen(false); if (keep.get('stats') === 'on') statsOpen(true);
let wake; $('stage').addEventListener('pointermove', () => { $('stage').classList.add('awake'); clearTimeout(wake); wake = setTimeout(() => $('stage').classList.remove('awake'), 1800); });
function press(attr, val) { document.querySelectorAll(`[data-${attr}]`).forEach(b => b.setAttribute('aria-pressed', String(b.dataset[attr] === String(val)))); }
for (const a of ['hand', 'help', 'gfx', 'cam', 'view', 'path', 'replay', 'auto']) { press(a, opt[a]); document.querySelectorAll(`[data-${a}]`).forEach(b => { b.onclick = () => { opt[a] = a === 'hand' ? Number(b.dataset[a]) : b.dataset[a]; keep.set(a === 'hand' ? 'bat' : a, opt[a]); press(a, opt[a]); if (a === 'cam') { camera(opt.cam); return; } if (mapping) stopSetup(); apply(); }; }); }
$('ball').append(...Object.entries(BALLS).map(([k, v]) => new Option(v.name, k)));
for (const a of ['ball', 'speed']) { $(a).value = opt[a]; $(a).onchange = () => { opt[a] = $(a).value; keep.set(a, opt[a]); $(a).blur(); }; }
const map = new FieldMap($('map'), $('mapNote'), (spots, done) => { opt.spots = spots; if (done) keep.set('field', JSON.stringify(spots)); press('field', map.which()); if (st.s === 'free') layout(); dirty = true; });
document.querySelectorAll('[data-field]').forEach(b => { b.onclick = () => { map.set(preset(b.dataset.field), opt.hand); map.onChange(map.spots, true); }; });
function panel(id) { for (const [b, p] of [['fieldBtn', 'fieldBox'], ['optBtn', 'optBox'], ['matchBtn', 'matchBox']]) { const show = p === id; $(p).hidden = !show; $(b).setAttribute('aria-expanded', String(show)); } if (id === 'fieldBox') { if (on) setOn(false); map.set(opt.spots, opt.hand); press('field', map.which()); } $('radar').hidden = !!id; if (id === 'matchBox') { pairBowler(); bowlerLink.say(); } if (st.s === 'free') ground?.shot(id === 'fieldBox' ? 'field' : 'behind'); }
$('radar').onclick = () => panel('fieldBox'); $('matchBtn').onclick = () => panel($('matchBox').hidden ? 'matchBox' : null); $('fieldBtn').onclick = () => panel($('fieldBox').hidden ? 'fieldBox' : null); $('optBtn').onclick = () => panel($('optBox').hidden ? 'optBox' : null); $('fieldDone').onclick = () => panel(null); $('cv').addEventListener('pointerdown', () => panel(null));
addEventListener('keydown', e => { if (e.key === 'Escape') panel(null); });
const apply = () => { if (ground) { ground.hand = opt.hand; ground.view = opt.view; ground.quality(opt.gfx); } tracker.side = opt.hand; tracker.hands.reset(); if (st.s === 'free') layout(); dirty = true; };
document.querySelectorAll('#move [data-move]').forEach(b => { b.onclick = () => { move(Number(b.dataset.move)); b.blur(); }; }); document.querySelectorAll('#move [data-depth]').forEach(b => { b.onclick = () => { move(0, Number(b.dataset.depth)); b.blur(); }; }); $('stance').onclick = () => { move(0); $('stance').blur(); };
addEventListener('keydown', e => { const k = { '+': 1, '=': 1, ArrowRight: 1, '-': -1, '_': -1, ArrowLeft: -1 }[e.key]; if (k && !e.ctrlKey && !e.metaKey && !/INPUT|SELECT|^g$/.test(document.activeElement.tagName)) { e.preventDefault(); move(k); } const z = { ArrowUp: 1, ArrowDown: -1 }[e.key]; if (z && !/INPUT|SELECT|^g$/.test(document.activeElement.tagName) && !document.activeElement.closest?.('aside')) { e.preventDefault(); move(0, z); } });
$('bowl').onclick = () => { snd.unlock(); setOn(!on); };
addEventListener('pointerdown', () => snd.unlock(), { once: true });
addEventListener('keydown', e => { if (e.code === 'Space' && !/BUTTON|INPUT|SELECT|g/.test(document.activeElement.tagName) && !$('bowl').disabled) { e.preventDefault(); snd.unlock(); setOn(!on); } });
const setAdj = v => { opt.adj = v; keep.set('adj', v); $('adj').value = v; $('adjOut').textContent = (v > 0 ? '+' : '') + v + ' ms'; dirty = true; };
const byHand = () => { opt.auto = 'off'; keep.set('auto', 'off'); press('auto', 'off'); }; $('adj').oninput = e => { byHand(); setAdj(Number(e.target.value)); }; $('auto').onclick = () => setAdj(Number($('auto').dataset.v)); setAdj(opt.adj);
const pick = x => { tab = x; $('tabB').setAttribute('aria-selected', String(x === 'B')); $('tabM').setAttribute('aria-selected', String(x === 'M')); dirty = true; };
$('tabB').onclick = () => pick('B'); $('tabM').onclick = () => pick('M');
function save(name, rows) { const a = document.createElement('a'); a.href = URL.createObjectURL(new Blob([rows.map(r => r.join(',')).join('\n')], { type: 'text/csv' })); a.download = name; a.click(); setTimeout(() => URL.revokeObjectURL(a.href), 5000); }
const n1 = v => Number.isFinite(v) ? +v.toFixed(4) : '';
$('csvLog').onclick = () => { const h = ['type', 'number', 'pace_kmh', 'ball_type', 'shot', 'contact', 'timing_ms', 'bat_speed_kmh', 'power_pct', 'backlift_deg', 'runs', 'distance_m', 'out', 'fielder', 'time_s', 'rotation_deg_s', 'direction', 'used_for']; save('cricket-swing-log.csv', [h, ...balls.map(b => ['ball', b.n, b.pace, b.type, b.shot, b.grade, b.err === null ? '' : Math.round(b.err), b.speed, Math.round(Math.min(1, b.power || 0) * 100), b.backlift, b.runs, b.dist, b.how, b.fielder, '', '', '', '']), ...swings.map(s => ['swing', s.n, '', '', '', '', '', s.speed, '', s.backlift, '', '', '', '', ((s.t - t0) / 1000).toFixed(2), s.gyro, s.dir, s.use])]); };
$('csvRaw').onclick = () => save('cricket-swing-raw-motion.csv', [['time_ms', 'qx', 'qy', 'qz', 'qw', 'rotation_deg_s', 'acceleration_ms2', 'force_g', 'toe_right', 'toe_up', 'toe_back', 'bat_speed_kmh', 'bat_lift_deg', 'hands_forward_m', 'hands_up_m', 'hands_off_side_m'], ...raw.map(r => r.map(n1))]);
$('clear').onclick = () => { if (!confirm('Clear all balls, swings and motion from this session?')) return; balls = []; swings = []; raw = []; best = 0; t0 = now(); dirty = true; };
window.cricket = { get bowler() { return team ? team.men[10].z : null; }, get state() { return st.s; }, get shift() { return feet.x; }, get depth() { return feet.z; }, get hands() { return hist.at(-1)?.h; }, get last() { return st.hit || st.miss; }, get now() { return { s: st.s, u: st.s === 'replay' ? st.u : st.now, hit: st.uc ?? null, ball: ground?.ball.position.toArray() }; }, plan(u) { return st.d.pos(u); }, get cam() { return { state: cam.state, note: cam.note, rate: cam.rate, home: !!cam.steps.home, ...feet.cam }; }, get mapping() { return mapping && { i: mapping.i, id: mapping.step?.id, done: mapping.done, drift: mapping.drift, gain: tracker.hands.gain }; }, get off() { return tracker.hands.off; }, get trail() { return !!ground && (ground.ballTrail.pts.length > 1 || ground.path.pts.length > 1); }, get fps() { return ground?.fps; }, get quality() { return ground?.low || 0; } }; // read-only, for checks
stage(); apply(); pair(); loop();
