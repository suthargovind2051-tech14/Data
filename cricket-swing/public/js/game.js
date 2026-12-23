import { Laptop } from './link.js';
import { SwingTracker, ahead, headingFrom, squareUp, turnAbout } from './motion.js';
import { makeDelivery, judge, lineGap, lineName, lengthName, timingWord, fullSwing, REACH_EASY, MOVE_MAX, MOVE_STEP, flight, BALLS, SPEEDS, DT, BOUNDARY, PITCH_MID, WINDOW } from './play.js';
import { lineUp, fieldBall, preset, nameOf, PRESETS } from './field.js';
import { newMatch, addBall, batting, bowling, oversText, chase, result, target } from './match.js';
import { FieldMap, cleanSpots } from './fieldmap.js';
import { Team, loadPlayers } from './players.js';
import { Batter } from './batter.js';
import { Ground } from './scene.js';
import { Trace, timing, shotMap, radar } from './charts.js';
import * as snd from './sound.js';
const $ = id => document.getElementById(id), KMH = 3.6, now = () => performance.now();
const keep = { get(k, d) { try { return localStorage.getItem('cs.' + k) ?? d; } catch { return d; } }, set(k, v) { try { localStorage.setItem('cs.' + k, v); } catch { /* private mode */ } } };
const opt = { ball: BALLS[keep.get('ball')] ? keep.get('ball') : 'mix', speed: SPEEDS[keep.get('speed')] ? keep.get('speed') : 'medium', path: keep.get('path') === 'off' ? 'off' : 'on', replay: keep.get('replay') === 'off' ? 'off' : 'on', auto: keep.get('auto') === 'off' ? 'off' : 'on', spots: cleanSpots(keep.get('field')), hand: keep.get('hand') === '1' ? 1 : -1, view: ['side', 'eyes'].includes(keep.get('view')) ? keep.get('view') : 'behind', adj: Math.max(-150, Math.min(150, Number(keep.get('adj', 0)) || 0)) };

let ground = null;
try { ground = new Ground($('cv')); } catch (e) { console.error(e); $('call').style.top = '40%'; $('callBig').textContent = '3D is off'; $('callSub').textContent = 'Turn on hardware acceleration in the browser settings. The tracker still works.'; }
let team = null, batter = null, match = null, bowlerLink = null, roll = 0, inning = 0;
let  teamState = ground ? 'loading' : 'none', men = [];
if (ground) loadPlayers(ground.r).then(A => { team = new Team(ground.s, A); batter = ground.batter = new Batter(ground.s, A); batter.update(.016, { hand: opt.hand, shift: 0, blade: [0, -1, 0], face: [0, 0, -1], cut: true }); layout(); team.update(.016, cx, ground.camPos); ground.warm(); teamState = 'ready'; }).catch(e => { console.warn(e); teamState = 'none'; });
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
    tracker.setHeading(h); faceSet = false;
    $('pair').hidden = $('banner').hidden = true; $('bowl').disabled = false; bowlerLink?.say(); call('Take guard', match ? `${batting(match).name} to bat. Press Start bowling when you're ready.` : 'Swing freely to warm up. Start bowling when you\'re ready.', 5000); tellState();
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
function lineUpHint() { const d = st.d, g = gapNow(d, stance), side = g * opt.hand > 0 ? 'right with +' : 'left with −'; call('Next ball: ' + d.name, Math.abs(g) > REACH_EASY ? `It's wide of you. Move ${side}` : `${d.kmh} km/h. ${d.note}.`); }

/* ---------- motion ---------- */
function onMotion(s) {
  lastMotion = now(); const r = tracker.push(s); if (!r) return;
  prevFrame = frame; const f = frame = r.frame, kmh = f.speed * KMH;
  const settle = () => { roll = squareUp(f.blade, f.face); faceSet = true; };
  // however the phone is gripped, the way it sits in the stance is taken as the bat facing the bowler
  if (f.lift < 50 && (!faceSet || st.s === 'guard') && tracker.still(350)) settle();
  f.face = turnAbout(f.face, f.blade, roll); f.see = steady(prevFrame?.see, f); hist.push({ t: f.t, v: kmh, blade: f.blade, face: f.face }); force.push({ t: f.t, v: s.g });
  while (hist[0]?.t < f.t - 22000) hist.shift(); while (force[0]?.t < f.t - 9000) force.shift();
  if (raw.length < 200000) raw.push([f.t - t0, ...s.q, s.gyro, s.acc, s.g, ...f.blade, kmh, f.lift]);
  if (r.swing) onSwing(r.swing);
}
// the bat on screen: calm when the hands are calm, exact when they move fast
function steady(a, f) { if (!a) return { t: f.t, blade: f.blade, face: f.face }; const k = Math.min(1, .3 + f.speed / 3), m = (p, q) => { const v = p.map((x, i) => x + (q[i] - x) * k), l = Math.hypot(...v) || 1; return v.map(x => x / l); }; return { t: f.t, blade: m(a.blade, f.blade), face: m(a.face, f.face) }; }
const sector = b => { const h = Math.hypot(b[0], b[2]); if (h < .35) return b[1] < 0 ? 'Down' : 'Up'; const o = b[0] * opt.hand, a = Math.atan2(o, -b[2]) * 180 / Math.PI; return Math.abs(a) < 30 ? 'Bowler' : Math.abs(a) > 150 ? 'Keeper' : a > 0 ? 'Off side' : 'Leg side'; };

function onSwing(s) {
  const speed = Math.round(s.speed * KMH); best = Math.max(best, speed);
  const rec = { n: swings.length + 1, t: s.t, speed, gyro: Math.round(s.gyro), backlift: Math.round(s.backlift), lift: Math.round(s.lift), dir: sector(s.v.map(x => x / Math.max(.01, s.speed))), use: 'Practice' };
  swings.push(rec); dirty = true; marks.push({ t: s.t, label: speed + '' });
  if (st.s === 'live' && !st.done) {
    const err = s.t + opt.adj - (st.rel + st.d.arrive * 1000);
    if (err < -330) { rec.use = 'Before the ball'; return; }
    const full = fullSwing(swings.slice(0, -1).map(x => x.speed / KMH)), hit = judge(s, err, st.d.kmh, opt.hand, st.d.pos(st.d.arrive)[1], gapNow(st.d, here()), full);
    if (hit.contact && hit.power < .28 && Math.abs(err) > WINDOW.middle) { rec.use = 'Bat waggle'; return; } // a small nudge at the wrong time isn't a shot
    rec.use = 'Ball ' + (balls.length + 1);
    if (hit.contact) contact(s, hit, speed, rec); else if (!st.miss || Math.abs(err) < Math.abs(st.miss.err)) st.miss = { ...hit, speed, power: Math.min(1, s.speed / full), backlift: rec.backlift };
  } else if (!on) { call(speed + ' km/h', 'Practice swing', 1400); link.tell({ type: 'swing', speed }); }
}

/* ---------- a ball: countdown, (path shown or bowler chooses), guard, run-up, live, fielding, replay ---------- */
const COMING = ['ready', 'wait', 'show', 'guard', 'run'];
function setOn(v) {
  if (v && (tracker.heading === null || !link.open)) v = false; if (v && match && (match.done || !bowlerLink?.open)) { v = false; panel('matchBox'); } const was = on; on = v; $('bowl').textContent = on ? 'Pause bowling' : 'Start bowling';
  if (on && !was) { panel(null); $('banner').hidden = true; if (st.s === 'free') { st = { s: 'ready', t: now(), secs: balls.length > inning ? 3 : 5, n: 0 }; ground?.shot('behind'); } }
  if (!on && COMING.includes(st.s)) { free(); call('', ''); if (match) bowlerSay({ type: 'wait', text: 'Bowling is paused.' }); } link?.tell({ type: 'state', on });
}
function clearBall() { $('meter').hidden = true; replayOff(); if (!ground) return; ground.setBall(null); ground.setBallTrail(null); ground.showPath(null); ground.bowled(false); ground.shot('behind'); }
function free() { st = { s: 'free', t: now() }; clearBall(); layout(); }
function layout(d) { cx = { mode: 'stand', d }; men = lineUp(opt.spots, opt.hand, d || makeDelivery({ type: 'fast', speed: SPEEDS[opt.speed], hand: opt.hand, rnd: () => .5 })); team?.place(men); }
function next() {
  clearBall(); if (!match) return deliver(makeDelivery({ type: opt.ball, speed: SPEEDS[opt.speed], hand: opt.hand }));
  layout(); st = { s: 'wait', t: now() }; call(`${bowling(match).name} is choosing`, 'Take guard. The ball is a secret.'); link.tell({ type: 'choosing', name: bowling(match).name }); askBowler();
}
function deliver(d) {
  layout(d); st = { s: 'show', t: now(), d };
  if (opt.path === 'on' && !match) { ground?.showPath(d); lineUpHint(); link.tell({ type: 'next', name: d.name }); } else { st.s = 'guard'; call('Get ready', 'Hold the bat still, blade down, and the bowler comes in.'); link.tell({ type: 'next', name: 'Get ready' }); }
}
function contact(s, hit, speed, rec) {
  const d = st.d, uc = d.arrive + Math.max(-.06, Math.min(.06, hit.err / 1000)), from = d.pos(uc), res = fieldBall(flight(from, hit, opt.hand), men); // uc: when the ball meets the bat, seconds after release
  if (hit.name === 'Defence' && !res.out) { res.runs = 0; res.end = Math.min(res.end, 2.6); }
  snd.hit(hit.grade === 'Middled' ? 1 : hit.grade === 'Edged' ? .3 : .8); link.tell({ type: 'contact', grade: hit.grade });
  const when = timingWord(hit.err), last = res.events.at(-1);
  st = { s: 'field', done: true, t: now(), rel: st.rel, t0: st.rel + uc * 1000, uc, d, hit, res, speed, rec, when, seen: 0, shift: here(), told: res.out ? last.t + .12 : res.rope ? (res.path.length - 1) * DT : res.end - .5, reach: res.path.reduce((m, p) => Math.max(m, Math.hypot(p[0], p[2])), 0), top: res.path.reduce((m, p) => Math.max(m, p[1]), 0) };
  if (ground) { ground.setBall(from); ground.shot(hit.name === 'Defence' ? 'behind' : 'follow', { behind: res.path[Math.min(res.path.length - 1, 40)][2] > 1.5 }); }
  call(hit.name, `${hit.grade}, to ${place(res.path.at(-1))}`, 1500); meter(hit.err, hit.grade);
}
const place = p => nameOf([p[0] * opt.hand, p[2]]).toLowerCase();
// the timing bar: how early or late the bat met the ball
function meter(err, grade) { const m = $('meter'); m.hidden = false; $('meterDot').style.left = 50 + Math.max(-1, Math.min(1, err / 220)) * 50 + '%'; $('meterText').textContent = `${timingWord(err)}${Math.abs(err) > 20 ? `, ${Math.abs(Math.round(err))} ms` : ''}`; $('meterText').className = grade === 'Middled' ? 'good' : grade === 'Good contact' ? '' : 'bad'; $('meterTip').textContent = Math.abs(err) <= WINDOW.middle ? '' : err < 0 ? 'Swing a little later' : 'Swing a little sooner'; }
const HOW = { stand: 'Caught', jump: 'Jumping catch', dive: 'Diving catch' }, SAVE = { pick: 'Fielded', slide: 'Sliding stop' };
const by = n => n === 'Keeper' || n === 'Bowler' ? `by the ${n.toLowerCase()}` : /slip|gully|leg$|point$|man$/i.test(n) ? `at ${n.toLowerCase()}` : `by ${n.toLowerCase()}`;
function tellResult() {
  const { hit, res, speed, rec } = st, e = res.events.at(-1), ran = e ? Math.round(e.d) : 0; st.said = true; let big, sub;
  if (res.out) { big = 'Caught!'; sub = `${HOW[res.mode]} ${by(res.by)}${ran > 3 ? `, from ${ran} m away` : ''}`; snd.thud(); snd.cheer(); }
  else { big = res.runs === 6 ? 'Six!' : res.rope ? 'Four!' : res.runs ? `${res.runs} run${res.runs > 1 ? 's' : ''}` : 'No run'; sub = `${hit.name}, ${Math.round(st.reach)} m${res.by ? `. ${SAVE[res.mode]} ${by(res.by)}` : ''}`; if (res.rope) snd.cheer(); }
  st.big = big; call(big, sub); link.tell({ type: 'result', big, sub: `${hit.name}. ${st.when}.`, speed, out: res.out });
  record({ err: hit.err, contact: true, shot: hit.name, grade: hit.grade, speed, power: hit.power, runs: res.runs, out: res.out, how: res.out ? 'Caught' : '', fielder: res.by || '', end: res.path.at(-1), dist: Math.round(st.reach), backlift: rec.backlift });
}
function finishMiss() {
  const d = st.d, m = st.miss, out = d.hitsStumps, wide = !!match && d.wide && !m, big = out ? 'Bowled!' : wide ? 'Wide' : m?.wide ? 'Out of reach' : m ? 'Missed' : 'Left alone', sub = wide ? 'One run, and the ball is bowled again' : m?.wide ? 'Move closer to the ball with − and +' : m ? timingWord(m.err) : 'No swing';
  st = { ...st, s: 'over', live: true, t: now(), ms: 1900, out, big, shift: here(), when: m ? timingWord(m.err) : '' }; if (m && !m.wide) meter(m.err, 'Edged');
  call(big, sub); link.tell({ type: 'result', big, sub, speed: m ? m.speed : 0, out });
  record({ err: m ? m.err : null, contact: false, shot: m ? 'Miss' : 'No shot', grade: m ? m.grade : '', speed: m ? m.speed : 0, power: m ? m.power : 0, runs: wide ? 1 : 0, wide, out, how: out ? 'Bowled' : '', fielder: '', end: null, dist: 0, backlift: m ? m.backlift : 0 });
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
  const off = Math.abs(d.line) - .15, stumps = d.hitsStumps ? 'Hitting' : off > 0 ? `Missing by ${Math.max(1, Math.round(off * 100))} cm` : 'Going over';
  const ball = [['Ball', d.name], ['Speed', `${d.kmh} km/h`], ['Length', lengthName(d.zB)], ['Line', lineName(d.line, h)], ...move, ['Time to react', `${d.arrive.toFixed(2)} s`]];
  const swing = m ? [['Timing', `${timingWord(m.err)}`], ['Off by', `${Math.abs(Math.round(m.err))} ms`], ['Bat speed', `${hit ? st.speed : miss.speed} km/h`], ['Power', `${Math.round(Math.min(1, m.power) * 100)}%`], ['Backlift', `${rec ? rec.backlift : miss.backlift}°`], ['Contact', hit ? hit.grade : 'None']] : [['Timing', 'No swing']];
  const out = hit ? [['Shot', hit.name], ['Placement', place(res.path.at(-1)).replace(/^./, c => c.toUpperCase())], ['Ball speed', `${Math.round(hit.exit * KMH)} km/h`], ['Launch angle', `${Math.round(hit.el)}°`], ['Distance', `${Math.round(st.reach)} m`], ['Highest point', `${st.top.toFixed(1)} m`], ['Result', st.big.replace('!', '')], ...(res.by ? [['Fielder', `${res.by}${res.mode === 'dive' ? ', diving' : res.mode === 'jump' ? ', jumping' : res.mode === 'slide' ? ', sliding' : ''}`]] : [])] : [['Result', st.big.replace('!', '')], ['At the stumps', stumps]];
  return [['The ball', ball], ['Your swing', swing], ['The result', out]];
}
function startReplay(t) {
  const { d, hit, res, uc, rel, shift } = st, adj = opt.adj, bat = hist.filter(x => x.t > rel - 400 - Math.abs(adj) && x.t < rel + d.end * 1000 + 1500).map(x => ({ u: (x.t + (balls.at(-1)?.adj ?? adj) - rel) / 1000, blade: x.blade, face: x.face }));
  const stop = hit ? uc : d.arrive; st = { ...st, s: 'replay', t, u: Math.max(0, stop - .95), last: t, bat, stop, till: hit ? uc + Math.min(1.5, res.path.length * DT) : d.end + .35, shift, k: 0 };
  $('stage').classList.add('replaying'); $('meter').hidden = true; const box = $('stats'); box.replaceChildren(...facts().map(([name, rows]) => { const s = document.createElement('section'), h = document.createElement('h3'), l = document.createElement('dl'); h.textContent = name; for (const [a, b] of rows) { const w = document.createElement('div'), x = document.createElement('dt'), y = document.createElement('dd'); x.textContent = a; y.textContent = b; w.append(x, y); l.append(w); } s.append(h, l); return s; })); $('replay').hidden = false; call('', '');
  if (ground) { ground.bowled(false); ground.setBall(d.pos(st.u)); ground.shot('replay'); } team?.place(men);
}
function replayOff() { $('replay').hidden = true; $('stage').classList.remove('replaying'); }
function afterBall() {
  const end = match && st.ended; replayOff(); $('meter').hidden = true; call('', '');
  if (end === 'innings' || end === 'match') { inning = balls.length; setOn(false); free(); return end === 'match' ? matchOver() : inningsOver(); }
  if (end === 'over') { const s = batting(match); clearBall(); layout(); call('End of the over', `${s.name} ${s.runs}/${s.outs}. ${chase(match)}`); st = { s: 'pause', t: now(), ms: 2200 }; return; }
  on ? next() : free();
}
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

function step(t) {
  const d = st.d, hold = team?.handPos(); cx = { mode: 'stand', d };
  if (st.s === 'ready') { // time to walk back from the laptop and take guard
    const left = Math.ceil(st.secs - (t - st.t) / 1000); if (left !== st.n && left > 0) { st.n = left; call(String(left), 'Take guard: hold the phone like the bat\'s handle, blade pointing at the floor'); snd.step(.2); link.tell({ type: 'count', n: left }); } if (left <= 0) next();
  } else if (st.s === 'pause') { if (t - st.t > st.ms) { call('', ''); on ? next() : free(); }
  } else if (st.s === 'show') { if (t - st.t > 2300) { st = { s: 'guard', t, d }; call('', ''); }
  } else if (st.s === 'guard') {
    const wait = teamState === 'loading'; if (t - st.t > 1600) call(wait ? 'Players walking out' : 'Get ready', wait ? 'The first ball takes a moment to load.' : 'Hold the bat still, blade down, and the bowler comes in.');
    if (!wait && t - st.t > 700 && frame && t - lastMotion < 250 && frame.lift < 75 && tracker.still(450)) { st = { s: 'run', t, d, dur: (team ? team.dur(d) : 2.4) * 1000, foot: 0 }; call('', ''); link.tell({ type: 'run' }); if (match) bowlerSay({ type: 'wait', text: 'Running in.' }); }
  } else if (st.s === 'run') {
    const u = t - st.t, n = Math.floor(u / 285); cx = { mode: 'run', d, tb: u / 1000 }; if (n > st.foot && u < st.dur - 400) { st.foot = n; snd.step(.05 + .12 * u / st.dur); }
    if (ground && opt.path === 'on' && !match) { const o = .85 * Math.min(1, Math.max(0, (st.dur - 500 - u) / 900)); ground.path.m.material.opacity = o; if (!o) ground.showPath(null); }
    if (u >= st.dur) { ground?.showPath(null); const rel = st.t + st.dur; st = { s: 'live', t, rel, d }; marks.push({ t: rel + d.arrive * 1000 - opt.adj, label: 'Ball' }); snd.release(); link.tell({ type: 'ball' }); }
  }
  if (st.s === 'live' || (st.s === 'over' && st.live)) {
    const u = (t - st.rel) / 1000; st.now = u; cx = { mode: 'live', d, since: u, ball: d.pos(Math.min(u, d.end)), cheer: st.out }; ground?.setBall(!d.hitsStumps && u > d.tKeeper && hold ? hold : cx.ball);
    if (u > d.end && !st.taken) { st.taken = true; if (d.hitsStumps) { snd.stumps(); snd.cheer(); ground?.bowled(true); } else snd.thud(); }
    if (st.s === 'live' && u * 1000 > Math.max(d.end * 1000, d.arrive * 1000 + WINDOW.edge - Math.min(0, opt.adj)) + 130) finishMiss();
  } else if (st.s === 'field') {
    const r = st.res, u = (t - st.t0) / 1000, ball = fieldAt(r, u, hold), e = r.events[st.seen];
    if (e && u > e.t) { st.seen++; if (e.kind === 'drop') { snd.gasp(); call('Dropped!', by(e.name).replace(/^./, c => c.toUpperCase()), 1300); } else if (e.kind === 'misfield') call('Misfield', '', 900); else if (e.kind === 'stop') snd.thud(); }
    cx = { mode: 'field', u, d, res: r, ball, cheer: r.out && u > r.events.at(-1).t + .5 }; ground?.setBall(ball);
    if (!st.said && u > st.told) tellResult(); if (st.said && u > r.end && u > st.told + 1.1) opt.replay === 'on' ? startReplay(t) : afterBall();
  } else if (st.s === 'replay') {
    const dt = Math.min(.1, (t - st.last) / 1000), near = st.u - st.stop; st.last = t; st.u += dt * (near < -.16 ? .55 : near < .07 ? .16 : .6); const u = st.u, r = st.res, hitU = r ? u - st.uc : -1;
    const ball = hitU >= 0 ? r.path[Math.min(r.path.length - 1, Math.floor(hitU / DT))] : d.pos(Math.min(u, d.end)); cx = hitU >= 0 ? { mode: 'field', u: hitU, d, res: r, ball } : { mode: 'live', d, since: u, ball };
    if (ground) { ground.setBall(ball); const tr = []; for (let x = 0; x < Math.min(u, r ? st.uc : d.end); x += .02) tr.push(d.pos(x)); if (r) for (let i = 0; i * DT < hitU && i < r.path.length; i += 3) tr.push(r.path[i]); tr.push(ball); ground.setBallTrail(tr, tr.length - 1); ground.so = { away: (hitU - .03) / .5 }; if (!r && d.hitsStumps && u > d.end && !st.fell) { st.fell = true; ground.bowled(true); } }
    if (hitU >= 0 && !st.knock) { st.knock = true; snd.hit(.5); } if (u > st.till + .55) afterBall();
  }
  if (st.s === 'over' && t - st.t > st.ms) opt.replay === 'on' ? startReplay(t) : afterBall();
  if (['ready', 'wait', 'guard', 'run', 'show', 'pause'].includes(st.s) && ground) ground.setBall(hold);
}
function fieldAt(r, u, hold) { // where the ball is u seconds after it was hit, including the throw back
  const i = Math.max(0, Math.min(r.path.length - 1, Math.floor(u / DT))), done = i === r.path.length - 1;
  if (done && r.throwAt && u > r.throwAt) { const a = st.from ||= hold || r.path[i], T = r.back - r.throwAt, k = Math.min(1, (u - r.throwAt) / T); return k < 1 ? a.map((v, j) => v + (r.to[j] - v) * k + (j === 1 ? 4.9 * T * T * k * (1 - k) : 0)) : hold || r.to; }
  return done && !r.rope && hold ? hold : r.path[i];
}
// the batter follows the phone; in a replay, the recorded swing
function drawBat(t, dt) {
  if (!ground) return; let see = null, o = { hand: opt.hand, shift: ground.shift, play: ['live', 'field'].includes(st.s) || (st.s === 'over' && st.live), gap: st.d && ['live', 'field', 'over', 'replay'].includes(st.s) ? gapNow(st.d, st.shift ?? ground.shift) : 0, ball: ground.ball.position.y > -1 ? ground.ball.position.toArray() : [.4, 1.6, -19] };
  if (st.s === 'replay') { const b = st.bat; while (st.k < b.length - 1 && b[st.k + 1].u < st.u) st.k++; const p = b[st.k], q = b[Math.min(b.length - 1, st.k + 1)]; if (p) { const k = q.u > p.u ? Math.max(0, Math.min(1, (st.u - p.u) / (q.u - p.u))) : 0, m = n => { const v = p[n].map((x, i) => x + (q[n][i] - x) * k), l = Math.hypot(...v) || 1; return v.map(x => x / l); }; see = { blade: m('blade'), face: m('face') }; } o.play = true; o.shift = st.shift; o.step = st.hit || st.miss ? (st.u > st.stop - .3 ? 1 : 0) : 0; if (!st.begun) { st.begun = o.cut = true; } }
  else if (frame) see = prevFrame?.see && t - lastMotion < 120 ? ahead(prevFrame.see, frame.see, t - frame.t) : frame.see;
  if (!see) return; ground.batOn = true; if (batter) { batter.update(dt, { ...o, ...see }); if (ground.view !== 'eyes') ground.setTrail(batter.trail); } if (!batter || ground.view === 'eyes') { ground.pose(see.blade, see.face); ground.setSwing(hist.filter(h => h.t > t - 380).map(h => h.blade)); }
}

/* ---------- drawing ---------- */
const set = (id, v) => { const e = $(id); if (e.textContent !== v) e.textContent = v; };
let last = now(), slow = 0;
function loop() {
  requestAnimationFrame(loop); const t = now(), dt = Math.min(.1, (t - last) / 1000); last = t; step(t); if (team) { team.slow = ground.low >= 3; team.update(dt, cx, ground.camPos); }
  drawBat(t, dt);
  ground?.render(dt);
  if (t - slow > (st.s === 'live' || st.s === 'run' ? 125 : 80)) { slow = t; mini(); tiles(t); while (marks[0]?.t < t - 9000) marks.shift(); speedT.draw(hist, t, marks); forceT.draw(force, t, []); if (dirty) { dirty = false; summary(); } }
}
function mini() { const p = ground?.ball.position, m = team ? team.men.map(m => [m.px ?? m.x, m.pz ?? m.z]) : men.map(f => [f.x, f.z]), i = st.res ? Math.min(st.res.path.length - 1, Math.max(0, Math.floor((st.s === 'replay' ? st.u - st.uc : (now() - st.t0) / 1000) / DT))) : 0; radar($('mini'), m, p && p.y > -1 ? [p.x, p.z] : null, st.res && ['field', 'replay'].includes(st.s) ? st.res.path.slice(0, i + 1) : null, here(), BOUNDARY, PITCH_MID); }
let tileT = 0;
function tiles(t) {
  if (t - tileT < 120) return; tileT = t; const live = frame && t - lastMotion < 600, f = frame, x = link.stats;
  if (link.open) status(live ? `Live${ground?.fps ? `, ${ground.fps} fps` : ''}` : frame ? 'No motion arriving' : 'Connected', live || !frame ? 'on' : 'bad');
  set('tSpeed', live ? String(Math.round(Math.max(...hist.slice(-7).map(h => h.v)))) : '–'); set('tBest', best ? String(best) : '–');
  set('tLift', live ? Math.round(f.lift) + '°' : '–'); set('tDir', live ? sector(f.blade) : '–');
  const fz = live ? f.face : null; set('tFace', live ? (Math.hypot(fz[0], fz[2]) < .3 ? 'Flat' : Math.round(Math.abs(Math.atan2(fz[0], -fz[2]) * 180 / Math.PI)) + '°') : '–');
  set('tGyro', live ? String(Math.round(f.gyro)) : '–'); set('tG', live ? force[force.length - 1].v.toFixed(1) : '–');
  set('tDelay', link.open && x.delay !== null ? x.delay.toFixed(x.delay < 10 ? 1 : 0) : '–'); set('tRate', link.open ? String(x.rate) : '–'); set('tLoss', link.open ? x.loss.toFixed(1) : '–');
}
function summary() {
  set('runs', String(balls.reduce((a, b) => a + b.runs, 0))); set('outs', String(balls.filter(b => b.out).length)); set('balls', String(balls.length));
  $('mscore').hidden = !match; $('score').hidden = !!match; if (match) { const s = batting(match); set('mName', s.name); set('mRuns', `${s.runs}/${s.outs}`); set('mOvers', `${oversText(s.balls)} of ${match.overs} overs`); set('mNeed', chase(match)); set('mLast', s.last.join('  ')); }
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

/* ---------- controls ---------- */
function press(attr, val) { document.querySelectorAll(`[data-${attr}]`).forEach(b => b.setAttribute('aria-pressed', String(b.dataset[attr] === String(val)))); }
for (const a of ['hand', 'view', 'path', 'replay', 'auto']) { press(a, opt[a]); document.querySelectorAll(`[data-${a}]`).forEach(b => { b.onclick = () => { opt[a] = a === 'hand' ? Number(b.dataset[a]) : b.dataset[a]; keep.set(a, opt[a]); press(a, opt[a]); apply(); }; }); }
$('ball').append(...Object.entries(BALLS).map(([k, v]) => new Option(v.name, k)));
for (const a of ['ball', 'speed']) { $(a).value = opt[a]; $(a).onchange = () => { opt[a] = $(a).value; keep.set(a, opt[a]); $(a).blur(); }; }
const map = new FieldMap($('map'), $('mapNote'), (spots, done) => { opt.spots = spots; if (done) keep.set('field', JSON.stringify(spots)); press('field', map.which()); if (st.s === 'free') layout(); dirty = true; });
document.querySelectorAll('[data-field]').forEach(b => { b.onclick = () => { map.set(preset(b.dataset.field), opt.hand); map.onChange(map.spots, true); }; });
function panel(id) { for (const [b, p] of [['fieldBtn', 'fieldBox'], ['optBtn', 'optBox'], ['matchBtn', 'matchBox']]) { const show = p === id; $(p).hidden = !show; $(b).setAttribute('aria-expanded', String(show)); } if (id === 'fieldBox') { if (on) setOn(false); map.set(opt.spots, opt.hand); press('field', map.which()); } $('radar').hidden = !!id; if (id === 'matchBox') { pairBowler(); bowlerLink.say(); } if (st.s === 'free') ground?.shot(id === 'fieldBox' ? 'field' : 'behind'); }
$('radar').onclick = () => panel('fieldBox'); $('matchBtn').onclick = () => panel($('matchBox').hidden ? 'matchBox' : null); $('fieldBtn').onclick = () => panel($('fieldBox').hidden ? 'fieldBox' : null); $('optBtn').onclick = () => panel($('optBox').hidden ? 'optBox' : null); $('fieldDone').onclick = () => panel(null); $('cv').addEventListener('pointerdown', () => panel(null));
addEventListener('keydown', e => { if (e.key === 'Escape') panel(null); });
const apply = () => { if (ground) { ground.hand = opt.hand; ground.view = opt.view; } if (st.s === 'free') layout(); dirty = true; };
document.querySelectorAll('#move [data-move]').forEach(b => { b.onclick = () => { move(Number(b.dataset.move)); b.blur(); }; }); $('stance').onclick = () => { move(0); $('stance').blur(); };
addEventListener('keydown', e => { const k = { '+': 1, '=': 1, ArrowRight: 1, '-': -1, '_': -1, ArrowLeft: -1 }[e.key]; if (k && !e.ctrlKey && !e.metaKey && !/INPUT|SELECT|^g$/.test(document.activeElement.tagName)) { e.preventDefault(); move(k); } });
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
$('csvRaw').onclick = () => save('cricket-swing-raw-motion.csv', [['time_ms', 'qx', 'qy', 'qz', 'qw', 'rotation_deg_s', 'acceleration_ms2', 'force_g', 'toe_right', 'toe_up', 'toe_back', 'bat_speed_kmh', 'bat_lift_deg'], ...raw.map(r => r.map(n1))]);
$('clear').onclick = () => { if (!confirm('Clear all balls, swings and motion from this session?')) return; balls = []; swings = []; raw = []; best = 0; t0 = now(); dirty = true; };
window.cricket = { get bowler() { return team ? team.men[10].z : null; }, get state() { return st.s; }, get shift() { return ground ? ground.shift : stance; }, get now() { return { s: st.s, u: st.s === 'replay' ? st.u : st.now, hit: st.uc ?? null, ball: ground?.ball.position.toArray() }; }, plan(u) { return st.d.pos(u); }, get trail() { return !!ground && (ground.ballTrail.pts.length > 1 || ground.path.pts.length > 1); }, get fps() { return ground?.fps; }, get quality() { return ground?.low || 0; } }; // read-only, for checks
stage(); apply(); pair(); loop();
