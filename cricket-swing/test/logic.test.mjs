import test from 'node:test'; import assert from 'node:assert/strict';
import { quatFromEuler, rotate, headingFrom, toGame, SwingTracker, Dejitter, ClockSync, REACH, squareUp, turnAbout, rotate as rot, restHands } from '../public/js/motion.js';
import { makeDelivery, strike, block, onPads, bounceOff, HELP, DEEP, OUT, flight, fly, CONTACT_Z, MOVE_MAX, fullSwing, timingWord, BALLS, SPEEDS, BOUNDARY, PITCH_MID, DT } from '../public/js/play.js';
import { newMatch, addBall, batting, target, chase, result, oversText } from '../public/js/match.js'; import { release } from '../public/js/aim.js';
import { Feet, toWorld } from '../public/js/feet.js'; import { Setup } from '../public/js/setup.js'; import { locate, Steps } from '../public/js/cam.js';
import { run as phone, shot, sm } from './phone.mjs';
import { fieldBall, lineUp, preset, PRESETS, SPOTS, nameOf, clampSpot, ran } from '../public/js/field.js';
const D = Math.PI / 180, near = (a, b, e = 1e-6) => assert.ok(Math.abs(a - b) < e, `${a} vs ${b}`);
export const mul = (a, b) => [a[3]*b[0]+a[0]*b[3]+a[1]*b[2]-a[2]*b[1], a[3]*b[1]-a[0]*b[2]+a[1]*b[3]+a[2]*b[0], a[3]*b[2]+a[0]*b[1]-a[1]*b[0]+a[2]*b[3], a[3]*b[3]-a[0]*b[0]-a[1]*b[1]-a[2]*b[2]];
const ax = (v, deg) => { const s = Math.sin(deg*D/2); return [v[0]*s, v[1]*s, v[2]*s, Math.cos(deg*D/2)]; };
// pose with the toe at angle th from straight down (positive = forwards to the bowler, who is north), tilted `side` towards east
const pose = (th, side = 0) => mul(ax([0,1,0], -side), mul(ax([1,0,0], th), ax([1,0,0], -90)));

test('euler matches the W3C rotation order', () => {
  const [a,b,g] = [30, 40, 50]; const q = mul(ax([0,0,1],a), mul(ax([1,0,0],b), ax([0,1,0],g)));
  quatFromEuler(a,b,g).forEach((x,i) => near(x, q[i]));
});
test('pointing at the screen sets forward; upright is refused', () => {
  const h = headingFrom(quatFromEuler(0,0,0)); near(h, Math.PI/2);
  near(toGame([0,1,0], h)[2], -1); near(toGame([1,0,0], h)[0], 1); near(toGame([0,0,1], h)[1], 1);
  assert.equal(headingFrom(quatFromEuler(0,90,0)), null);
});
function run(angle, { noise = 0, dur = 1600, side = 0, off = 0 } = {}) {
  const tr = new SwingTracker(); tr.setHeading(Math.PI/2); const out = [];
  for (let t = 0; t < dur; t += 1000/60) { const r = tr.push({ t, q: pose(angle(t) + noise*Math.sin(t*1.7), side), gyro: 0, acc: 0 }); if (r?.swing) out.push(r.swing); }
  return out;
}
// backlift to -110 deg by 600ms, then swing through to +110, fastest at 800ms
const swing = t => t < 300 ? 0 : t < 600 ? -110*(t-300)/300 : t < 1000 ? -110*Math.cos((t-600)/400*Math.PI) : 110;
test('one swing found, peak time within 8 ms, speed right', () => {
  const s = run(swing); assert.equal(s.length, 1); near(s[0].t, 800, 8);
  near(s[0].speed, 110*D*Math.PI/0.4*REACH, 1.2); assert.ok(s[0].backlift > 100);
});
test('stance, shake, backlift alone and slow raise are not swings', () => {
  assert.equal(run(() => 0).length, 0); assert.equal(run(() => 0, { noise: 1.2 }).length, 0);
  assert.equal(run(t => t < 300 ? 0 : t < 600 ? -110*(t-300)/300 : -110).length, 0);
  assert.equal(run(t => t/1600*60).length, 0);
  assert.equal(run(t => t < 300 ? 0 : t < 600 ? -165*(t-300)/300 : -165).length, 0); // big loop over the shoulder
});
test('timestamp smoothing removes most jitter without drifting', () => {
  const d = new Dejitter(); let seed = 3; const r = () => (seed = seed*16807%2147483647)/2147483647; let e = 0, n = 0, bias = 0;
  for (let i = 0; i < 600; i++) { const o = d.push(i*16.667 + r()*8); if (i > 100) { const x = o - i*16.667 - 4; e += x*x; bias += x; n++; } }
  assert.ok(Math.sqrt(e/n) < 1.6, 'rms ' + Math.sqrt(e/n)); assert.ok(Math.abs(bias/n) < 1);
});
test('clock sync trusts the fastest ping', () => { const c = new ClockSync(); c.add(1000, 5010, 1020); c.add(2000, 6090, 2100); near(c.offset, -4000); });
const seeded = (n = 7) => () => (n = n * 16807 % 2147483647) / 2147483647;
test('every ball type is playable at every speed, and reaches the keeper', () => {
  for (const type of Object.keys(BALLS)) for (const [k, speed] of Object.entries(SPEEDS)) for (const hand of [1, -1]) { const rnd = seeded(); for (let i = 0; i < 60; i++) {
    const d = makeDelivery({ type, speed, hand, rnd }), p = d.pos(d.arrive), g = d.pos(d.tKeeper), at = `${type} ${k}`;
    near(p[2], CONTACT_Z, 1e-6); near(g[2], d.keeperZ, 1e-6); assert.ok(p[1] < 1.95 && p[1] > 0.03, `${at} height ${p[1]}`); assert.ok(Math.abs(p[0]) < 0.9, `${at} line ${p[0]}`);
    assert.ok(g[1] < 2.6 && Math.abs(g[0]) < 2.2, `${at} keeper ${g}`); assert.ok(d.arrive > 0.4 && d.arrive < 1.4, `${at} time ${d.arrive}`); } } });
test('ball types do what their names say', () => {
  const m = (type, hand) => { const d = makeDelivery({ type, hand, rnd: () => .5 }), a = d.pos(0), b = d.pos(d.bounce), h = d.pos(d.bounce / 2); return { bend: (b[0] - 2 * h[0] + a[0]) * hand, turn: ((d.pos(d.bounce + .1)[0] - b[0]) / .1 - (b[0] - d.pos(d.bounce - .1)[0]) / .1), y: d.pos(d.arrive)[1], d }; };
  for (const h of [1, -1]) { assert.ok(m('outswing', h).bend > .05); assert.ok(m('inswing', h).bend < -.05); }
  assert.ok(m('offspin', 1).turn < -1); assert.ok(m('legspin', 1).turn > 1); assert.ok(m('googly', 1).turn < -1);
  assert.ok(m('bouncer', 1).y > 1.1, 'bouncer ' + m('bouncer', 1).y); assert.ok(m('yorker', 1).y < .3); assert.ok(m('yorker', 1).d.hitsStumps); assert.ok(m('offspin', 1).d.keeperZ < 2);
});
const many = (o, n = 40, seed = 5) => { const rnd = seeded(seed); return Array.from({ length: n }, () => shot({ rnd, ...o })).filter(s => !s.none); }, share = (l, f) => l.filter(f).length / l.length, mid = l => l.sort((a, b) => a - b)[l.length >> 1];
test('the way the bat is swung chooses the shot', () => {
  const names = o => many(o).filter(s => s.hit.contact).map(s => s.hit), az = o => mid(names(o).map(h => h.az)); assert.ok(az({ side: 25 }) > az({}) + 12, 'opening up goes to the off side'); assert.ok(az({ side: -25 }) < az({}) - 12, 'closing goes to the leg side');
  const most = (o, re) => { const l = names(o); assert.ok(l.length > 20 && share(l, h => re.test(h.name)) > .5, `${re} ${[...new Set(l.map(h => h.name))]}`); }; most({ power: .6 }, /drive|flick/i); most({ kind: 'pull', type: 'bouncer' }, /pull|hook/i); most({ kind: 'sweep', type: 'offspin' }, /sweep|slog|pull/i);
});
test('timing: on time is hit, far out is missed, and Pro forgives least', () => {
  const hit = o => share(many(o), s => s.hit.contact); assert.ok(hit({}) > .85, 'on time ' + hit({})); assert.ok(hit({ err: 230 }) < .1); assert.ok(hit({ err: -230 }) < .1);
  const [e, n, p] = ['easy', 'normal', 'pro'].map(help => hit({ err: 80, help }) + hit({ err: -80, help })); assert.ok(e >= n && n > p, `${e} ${n} ${p}`); const g = o => mid(many(o).filter(s => s.hit.contact).map(s => s.hit.good)); assert.ok(g({}) > g({ err: 80 }), 'better timing is a cleaner hit');
});
const at = (o) => [{ name: 'A', x: 0, z: -30, react: .3, ...o }], yes = () => 0, no = () => .999;
test('catches need time to get there', () => {
  const up = fly([0, 1, -1.4], [0, 16, -9]), land = up.path[up.air];                            // steep, lands about 29 m out
  let r = fieldBall(up, at({ z: land[2] }), yes); assert.ok(r.out && r.mode === 'stand');
  r = fieldBall(up, at({ z: land[2] - 14 }), yes); assert.ok(r.out, 'can run 14 m in the hang time');
  r = fieldBall(up, at({ z: land[2] - 27 }), yes); assert.ok(!r.out, 'cannot run 27 m');
  const e = r.events[0]; assert.ok(e.d <= ran(e.t - .3) + 2.1);
});
test('low and wide needs a dive, high needs a jump', () => {
  const flat = fly([0, 1, -1.4], [0, 3, -28]), find = o => fieldBall(flat, at(o), yes);
  assert.equal(find({ x: 1.7, z: -18 }).mode, 'dive'); assert.equal(find({ x: 0, z: -18 }).mode, 'stand');
  const high = fly([0, 1, -1.4], [0, 9.2, -30]); const j = fieldBall(high, at({ x: 0, z: -11.2, react: .1 }), yes); assert.ok(high.path.some(p => Math.abs(p[2] + 11.2) < .3 && p[1] > 2.15));
  const js = [-8, -9, -10].map(z => fieldBall(fly([0, 1, -1.4], [0, 7, -30]), at({ z, react: .05 }), yes).events[0]); assert.ok(js.some(q => q?.kind === 'catch' && q.mode === 'jump'), JSON.stringify(js.map(q => q?.mode)) + j.mode);
});
test('drops stay in play; ground balls give sensible runs', () => {
  const up = fly([0, 1, -1.4], [0, 16, -9]), d = fieldBall(up, at({ z: -30 }), (() => { let n = 0; return () => n++ ? .4 : .999; })()); assert.equal(d.events[0].kind, 'drop'); assert.ok(!d.out);
  const g = v => fly([0, .5, -1.4], [v, 0, 0]); assert.equal(fieldBall(g(16), at({ x: 22, z: -1.5 }), yes).runs, 0);
  const deep = fieldBall(g(26), at({ x: 56, z: -5 }), yes); assert.ok(deep.runs === 1 || deep.runs === 2, 'deep ' + deep.runs); assert.equal(fieldBall(g(38), at({ x: -40 }), yes).runs, 4);
  assert.equal(fieldBall(fly([0, 1, -1.4], [0, 23, -29]), at({ x: 50 }), yes).runs, 6);
});
test('a ball that stops in a gap is picked up, not left for three', () => { const r = fieldBall(fly([0, .4, -1.4], [3, 0, -5]), at({ z: -30 }), yes); assert.equal(r.events.at(-1).kind, 'stop'); assert.ok(r.runs <= 1, 'runs ' + r.runs); });
test('thin edge carries to the keeper or slips', () => {
  const rnd = seeded(5); let c = 0, n = 0; for (let i = 0; i < 40; i++) { const d = makeDelivery({ type: 'outswing', rnd }), u = d.arrive, p = d.pos(u), v = d.vel(u), r = fieldBall(fly(p, [v[0] + 2.6 + rnd() * 1.6, 1.6 + rnd() * 1.4, v[2] * .92]), lineUp(preset('attacking'), 1, d), rnd); n++; if (r.out) c++; } assert.ok(c > 15, `caught ${c}/${n}`);
});
test('field settings are legal, named, and mirrored', () => {
  for (const n of Object.keys(PRESETS)) { const p = preset(n); assert.equal(p.length, 9); p.forEach((s, i) => { assert.equal(nameOf(s), PRESETS[n][i]); const c = clampSpot(s); near(c[0], s[0], 1e-9); near(c[1], s[1], 1e-9); }); }
  const d = makeDelivery({ type: 'fast', rnd: () => .5 }), a = lineUp(preset('balanced'), 1, d), b = lineUp(preset('balanced'), -1, d); assert.equal(a.length, 11); near(a[1].x, -b[1].x, 1e-9);
  const c = clampSpot([200, 0]); assert.ok(Math.hypot(c[0], c[1] - PITCH_MID) < BOUNDARY); assert.ok(Math.abs(clampSpot([0, -10])[0]) > 2);
});
test('a clean hard hit reaches the rope, a tame one does not', () => {
  const runs = o => many(o, 40).filter(s => s.hit.contact && s.hit.grade === 'Middled').map(s => fieldBall(flight(s.hit), lineUp(preset('balanced'), 1, s.d), seeded(3))), hard = runs({ power: 1.1 }), tame = runs({ power: .55, full: 18 }); assert.ok(hard.length > 8); assert.ok(share(hard, r => r.rope) > .3, 'hard ' + share(hard, r => r.rope)); assert.ok(share(tame, r => r.rope) < share(hard, r => r.rope));
});
test('a match-like innings gives a believable spread', () => {
  const rnd = seeded(11), n = () => (rnd() + rnd() + rnd() - 1.5) * 1.6, tally = { out: 0, 0: 0, 1: 0, 2: 0, 3: 0, 4: 0, 6: 0 }, N = 400; let c = 0;
  for (let i = 0; i < N; i++) { const s = shot({ rnd, type: 'mix', err: n() * 45, power: .6 + .4 * rnd(), kind: rnd() < .75 ? 'drive' : 'pull', side: n() * 28, face: n() * 8, arms: rnd() }); if (s.none) continue; if (!s.hit.contact) { if (s.d.hitsStumps) tally.out++; continue; } c++; const r = fieldBall(flight(s.hit), lineUp(preset('balanced'), 1, s.d), rnd); assert.ok(Number.isFinite(r.end) && r.end < 20); tally[r.out ? 'out' : r.runs]++; }
  console.log('# spread', JSON.stringify(tally), 'contact', (c / N).toFixed(2)); assert.ok(tally.out / N < .25 && tally.out > 12); assert.ok(tally[4] + tally[6] > 25); assert.ok(tally[1] + tally[2] > 40); assert.ok(c / N > .55 && c / N < .97);
});
test('the bat goes where the phone goes', () => {
  const rest = [.37, .06, .84], hold = () => 0, end = (p, T = 2.2) => phone(p, hold, T).at(-1), off = (i, by) => { const o = end(t => rest.map((x, j) => x + (j === i ? by * sm((t - 1) / .5) : 0))); return o.g.map((v, j) => Math.abs(v - o.true[j])); };
  for (const [i, by] of [[0, .3], [0, -.2], [1, .35], [2, .3]]) assert.ok(Math.max(...off(i, by)) < .12, `axis ${i} moved ${by}: ${off(i, by).map(x => x.toFixed(2))}`);
  const still = phone(() => rest, hold, 6).at(-1); assert.ok(Math.hypot(...still.off) < .05, 'does not wander'); assert.ok(restHands(-110)[1] > restHands(0)[1]);
});
test('going forward and deep moves the batter, the bat, and when the ball arrives', () => {
  const f = new Feet(), step = (phase, n = 120, o = {}) => { for (let i = 0; i < n; i++) f.update(1 / 60, { phase, hand: 1, calm: true, ...o }); }; f.depth(1); assert.equal(f.label, '30 cm forward'); step('guard'); near(f.z, .3, .01); f.depth(-1); f.depth(-1); f.depth(-1); f.depth(-1); step('guard'); near(f.z, DEEP, .01);
  f.base.z = 0; step('guard', 300); f.depth(1, true); f.depth(1, true); f.depth(1, true); step('live', 60, { d: makeDelivery({ type: 'offspin', rnd: () => .5 }), u: .3 }); assert.ok(f.z > .9 && f.z <= OUT, 'charging ' + f.z); f.reset(); step('guard', 240); near(f.z, 0, .02);
  const a = toWorld([0, .8, .37], { x: 0, z: 0 }, 1), b = toWorld([0, .8, .37], { x: .2, z: 1 }, 1); near(b[2], a[2] - 1); near(b[0], a[0] + .2); const d = makeDelivery({ type: 'fast', rnd: () => .5 }); assert.ok(d.when(-2.6) < d.when(-1.5) - .04, 'less time when forward'); assert.ok(share(many({ type: 'legspin', adv: 1.2 }), s => s.hit.contact) > .7);
  const fr = new Feet(), d2 = makeDelivery({ type: 'yorker', rnd: () => .5 }), hands = { off: [.5, .2, .4], p: [0, 0, 0], settle() {} }; for (let i = 0; i < 60; i++) fr.update(1 / 60, { phase: 'live', d: d2, u: .3 + i / 60, hand: 1, hands, calm: true }); assert.deepEqual([fr.x, fr.z, fr.s, fr.bk], [0, 0, 0, 0], 'moving the phone or a ball arriving never moves the feet'); fr.depth(1, true); for (let i = 0; i < 40; i++) fr.update(1 / 60, { phase: 'live', d: d2, u: .3, hand: 1, hands, calm: true }); assert.ok(fr.z > .3 && fr.s > .8); fr.reset(); fr.depth(-1, true); for (let i = 0; i < 40; i++) fr.update(1 / 60, { phase: 'live', d: d2, u: .3, hand: 1 }); assert.ok(fr.bk > .8 && fr.s < .1);
});
test('a still bat blocks a straight ball, one held away does not, and pads stop what gets past', () => {
  const d = makeDelivery({ type: 'yorker', rnd: () => .5 }), at = d.pos(d.when(-1.35)), bat = [0, 16, 32].map(t => ({ t, h: [at[0], .75, -1.35], blade: [0, -1, 0], face: [0, 0, -1] })), go = b => { let seen = 0; for (let u = .016; u < d.tStumps; u += .016) { const h = block({ bat: b.map(f => ({ ...f, t: f.t + u * 1000 - 32 })), d, rel: 0, t: u * 1000, since: seen }); seen = u; if (h) return h; } return null; };
  const h = go(bat); assert.equal(h?.name, 'Block'); assert.ok(h.exit < 6 && h.v[1] < 1); assert.equal(go(bat.map(f => ({ ...f, h: [at[0] + 1, .75, -1.35] }))), null); assert.equal(go(bat.map(f => ({ ...f, blade: [0, .5, .86] }))), null);
  const p = onPads(d, [{ x: at[0], z: -1.0, r: .1 }]); assert.ok(p && p.p[2] < -.85 && p.u < d.tStumps); assert.equal(onPads(d, [{ x: at[0] + .6, z: -1, r: .1 }]), null);
});
test('left and right-handers get the same game, mirrored', () => {
  const mirror = v => [-v[0], v[1], v[2]], rnd = () => .5, r = makeDelivery({ type: 'fast', hand: 1, rnd, aim: { x: .1, z: -6, pace: 1 } });
  const frames = Array.from({ length: 40 }, (_, i) => { const a = (-100 + i * 6) * D; return { t: i * 10, h: [.1, .85, -1.4], blade: [0, -Math.cos(a), -Math.sin(a)], face: [0, Math.sin(a), -Math.cos(a)] }; }), swing = { t: 170, speed: 12, lift: 100 }, rel = 170 - r.when(-1.4) * 1000;
  const a = strike({ bat: frames, swing, d: r, rel, hand: 1 }), b = strike({ bat: frames.map(f => ({ ...f, h: mirror(f.h), blade: mirror(f.blade), face: mirror(f.face) })), swing, d: { ...r, pos: u => mirror(r.pos(u)), vel: u => mirror(r.vel(u)) }, rel, hand: -1 }); assert.ok(a.contact && b.contact); near(a.az, b.az, 1e-6); near(a.v[0], -b.v[0], 1e-6); assert.equal(a.where, b.where);
});
test('a spinning ball grips and turns, and every bounce loses speed', () => { const v = [0, -6, 20], w = [0, 0, 150], before = Math.hypot(...v); bounceOff(v, w, .5, .4); assert.ok(v[1] > 2 && v[1] < 4); assert.ok(Math.abs(v[0]) > .3); assert.ok(Math.hypot(...v) < before); });
test('the hit comes at the moment bat meets ball, and the ball never has to jump back', () => {
  for (const o of [{}, { err: -50 }, { err: 50 }, { kind: 'pull' }, { kind: 'sweep', type: 'offspin' }, { type: 'legspin', adv: 1.2 }]) { const l = many(o, 30), L = l.filter(s => s.live); assert.ok(L.length > l.length * .9, JSON.stringify(o) + ` ${L.length} of ${l.length}`); assert.ok(L.every(s => Math.abs(s.wait) < 25), 'late by ' + Math.max(...L.map(s => s.wait))); assert.ok(L.every(s => Math.abs(s.live.lag) <= HELP.normal.time / 1000 + 1e-6)); assert.ok(mid(L.map(s => s.warn)) > 20); }
  const both = many({}, 40).filter(s => s.live && s.hit.contact); assert.ok(mid(both.map(s => Math.abs(s.live.hit.az - s.hit.az))) < 8, 'same shot as judging the whole swing'); assert.ok(share(many({ err: 230 }), s => s.live) < .1); assert.ok(share(many({ err: -230 }), s => s.live) < .1);
});
test('a mistimed swing glances the ball and loses power', () => { const ex = o => mid(many(o).filter(s => s.live).map(s => s.live.hit.exit)); assert.ok(ex({}) > ex({ err: -90 }) + 8 && ex({}) > ex({ err: 90 }) + 8, `${ex({})} ${ex({ err: -90 })} ${ex({ err: 90 })}`); });
test('a hard swing goes further than a soft one, and one freak reading does not set the scale', () => {
  const far = o => mid(many(o).filter(s => s.hit.contact).map(s => s.hit.exit)); assert.ok(far({ power: 1 }) > far({ power: .6 }) + 4, `${far({ power: 1 })} ${far({ power: .6 })}`);
  assert.equal(fullSwing([]), 11); near(fullSwing([9, 9, 9, 2, 1]), 8.28, 1e-9); near(fullSwing([30, 5, 6, 5]), 7, 1e-9); assert.equal(fullSwing([30, 30, 30]), 18);
});
test('bat setup learns the grip and where the bowler is, then checks itself', () => {
  const tilt = ax([1, 0, 0], 14), skew = 11, q = (th) => mul(ax([0, 0, 1], -skew), mul(pose(th), tilt)), tr = new SwingTracker(); tr.setHeading(Math.PI / 2); const S = new Setup({ hand: 1, camera: false }); let t = 0, last;
  const hold = (th, secs, off) => { for (let k = 0; k < secs * 60; k++) { t += 1000 / 60; const r = tr.push({ t, q: q(th), gyro: 0, acc: 0, a: [0, 0, 0] }); if (!r) continue; if (off) tr.hands.nudge(off); last = r.frame; S.update({ dt: 1 / 60, q: q(th), blade: [-last.blade[2], last.blade[1], last.blade[0]], off: tr.hands.off, still: k > 24, tracker: tr }); } };
  assert.equal(S.step.id, 'point'); hold(90, 2); assert.equal(S.step.id, 'stand'); hold(0, 2.4); assert.equal(S.step.id, 'off'); assert.ok(last.blade[1] < -.999, 'hangs straight ' + last.blade); hold(90, .3); assert.ok(last.blade[2] < -.995 && Math.abs(last.blade[0]) < .05, 'points at the bowler ' + last.blade.map(x => x.toFixed(2)));
  assert.match(S.hint, /floor/); hold(0, .1, [0, 0, 0]); assert.match(S.hint, /30 cm right/); hold(0, 1.6, [0, .02, .28]); assert.equal(S.step.id, 'leg'); hold(0, 6, [0, .02, -.13]); assert.equal(S.step.id, 'up'); assert.ok(tr.hands.gain[2] > 1.2 && tr.hands.gain[2] <= 1.8, 'learned a longer reach ' + tr.hands.gain[2]);
  hold(0, 2, [0, .30, 0]); assert.equal(S.step.id, 'back'); hold(0, 2, [0, .29, 0]); assert.equal(S.step.id, 'back', 'must really come back'); hold(0, 1.5, [0, .05, .02]); assert.ok(S.done); near(S.drift, Math.hypot(.05, .02), .02);
});
test('the camera turns the player\'s steps into the batter\'s', () => {
  const man = (x, z, lean = 0) => { const J = { 0: [0, 1.6], 11: [.2 * 1, 1.4], 12: [-.2, 1.4], 15: [.1, .9], 16: [-.1, .9], 23: [.12, .95], 24: [-.12, .95], 25: [.12, .5], 26: [-.12, .5], 27: [.12, .08], 28: [-.12, .08] }, lm = [], world = []; for (let i = 0; i < 33; i++) { const [a, b] = J[i] || [0, 1], bend = b > .95 ? (b - .95) * lean : 0; world.push([a + bend, .95 - b + bend * .3, 0]); lm.push([.5 + (a + bend - x) * .74 / z, .5 + (1.0 - b + bend * .3) * .74 / z * 4 / 3, 1]); } return locate({ lm, world }, 4 / 3); };
  const b = man(.3, 2.5); near(b.x, .3, .02); near(b.z, 2.5, .05); assert.ok(b.whole); near(man(0, 2.5, .8).z, 2.5, .1); assert.equal(locate({ lm: Array(33).fill([.5, .5, .1]), world: Array(33).fill([0, 0, 0]) }, 1.33), null);
  const s = new Steps(), go = (x, z, n) => { for (let i = 0; i < n; i++) s.push(man(x + (i % 2 ? .01 : -.01), z), .05); return s.out; }; go(0, 2.5, 40); assert.ok(s.home); assert.ok(Math.hypot(s.out.x, s.out.z) < .02, 'swaying is not a step'); near(go(.4, 2.5, 40).x, .4, .05); const f = go(0, 1.9, 60); assert.ok(f.z > .45 && f.z < .7 && Math.abs(f.x) < .03); s.center(); go(0, 1.9, 40); near(s.out.z, 0, .02);
});
test('timing words', () => assert.deepEqual([0, -40, 80, -140, 300].map(timingWord), ['Perfect timing', 'Slightly early', 'Late', 'Very early', 'Far too late']));
test('fast swings are measured by the gyroscope too, within reason', () => {
  const tr = new SwingTracker(); tr.setHeading(Math.PI / 2); let out; for (let t = 0; t < 1200; t += 1000 / 60) { const g = Math.abs(swing(t + 1) - swing(t - 1)) / 2 * 1000; const r = tr.push({ t, q: pose(swing(t)), gyro: g * 1.3, acc: 0 }); if (r?.swing) out = r.swing; } near(out.speed, 110 * D * Math.PI / .4 * REACH * 1.3, 1.5);
});
test('any grip on the handle ends up facing the bowler', () => {
  for (const g of [0, 40, 90, 170, -120]) { const q = mul(pose(5), ax([0, 1, 0], g)), b = toGame(rot(q, [0, 1, 0]), Math.PI / 2), f = toGame(rot(q, [0, 0, 1]), Math.PI / 2), s = turnAbout(f, b, squareUp(b, f)); assert.ok(s[2] < -.98 && Math.abs(s[0]) < .01, `${g}: ${s}`); }
});
test('a human bowler\'s ball lands where it was aimed and stays playable', () => {
  const rnd = seeded(9); for (const type of Object.keys(BALLS)) for (const speed of Object.values(SPEEDS)) for (const x of [-1, 0, 1]) for (const z of [-11.5, -6, -1.5]) for (const hand of [1, -1]) { const d = makeDelivery({ type, speed, hand, rnd, aim: { x, z, pace: .8 } }), b = d.pos(d.bounce), p = d.pos(d.arrive), at = `${type} ${speed} ${x} ${z}`; if (Math.abs(d.line) < 1.49) near(b[0], x, .02); near(b[2], z, .01); assert.ok(p.every(Number.isFinite) && p[1] < 2.3 && Math.abs(p[0]) < 1.6, `${at} ${p}`); assert.ok(d.arrive < 1.7 && d.tKeeper > d.arrive, at); }
  assert.ok(makeDelivery({ type: 'fast', rnd, aim: { x: 1.1, z: -4, pace: 1 } }).wide); assert.ok(!makeDelivery({ type: 'fast', rnd, aim: { x: .1, z: -6, pace: 1 } }).wide);
  const w = makeDelivery({ type: 'fast', rnd, aim: { x: 99, z: 99, pace: 99 } }); assert.ok(w.kmh < 100 && w.bounce > 0);
  const ok = release({ x: .1, z: -6 }, .87); assert.ok(ok.good && ok.x === .1 && ok.pace === 1); const bad = release({ x: .1, z: -6 }, .3, () => 1); assert.ok(!bad.good && bad.x > .5 && bad.pace < .85);
});
test('match: overs, wickets, wides, chase and results', () => {
  const m = newMatch({ overs: 1, wickets: 2, names: ['A', ''] }), play = (...l) => l.map(b => addBall(m, { runs: 0, out: false, ...b })).at(-1); assert.equal(m.sides[1].name, 'Player 2');
  assert.equal(play({ runs: 4 }, { runs: 1, wide: true }, { out: true }), null); assert.equal(oversText(batting(m).balls), '0.2'); assert.equal(play({}, {}, {}, { runs: 1 }), 'innings'); assert.equal(m.sides[0].runs, 6);
  m.inn = 1; assert.equal(target(m), 7); assert.equal(chase(m), 'Needs 7 from 6 balls'); assert.equal(play({ runs: 3 }), null); assert.equal(play({ runs: 4 }), 'match'); assert.deepEqual(result(m), { win: 'Player 2', by: 'by 2 wickets' }); assert.equal(play({ runs: 6 }), 'match'); assert.equal(m.sides[1].runs, 7);
  const t = newMatch({ overs: 2, wickets: 1 }); for (let i = 0; i < 5; i++) addBall(t, { runs: 0 }); assert.equal(addBall(t, { runs: 0 }), 'over'); assert.equal(addBall(t, { runs: 0, out: true }), 'innings'); t.inn = 1; assert.equal(addBall(t, { runs: 0, out: true }), 'match'); assert.deepEqual(result(t), { win: null, by: 'Scores level' });
  const c = newMatch({ overs: 'x', wickets: 99 }); assert.deepEqual([c.overs, c.wickets], [2, 10]);
});
test('pairing works on the Vercel cache too, and each message is read only once', async () => {
  const { handle } = await import('../lib/signal-core.mjs'), { cacheStore } = await import('../lib/cache-store.mjs'), m = new Map(), ttl = [];
  const s = cacheStore({ get: async k => m.get(k) ?? null, set: async (k, v, o) => { m.set(k, v); ttl.push(o.ttl); }, delete: async k => void m.delete(k) }), u = 'http://x/api/signal?room=ABC234&kind=offer', b = { id: 'abcdefgh1234', sdp: 'v=0 test' };
  assert.equal((await handle(new Request(u), s)).status, 204); assert.equal((await handle(new Request(u, { method: 'POST', body: JSON.stringify(b) }), s)).status, 200); assert.deepEqual(await (await handle(new Request(u), s)).json(), b); assert.equal((await handle(new Request(u), s)).status, 204); assert.ok(ttl[0] > 60 && ttl[0] <= 3600);
});
