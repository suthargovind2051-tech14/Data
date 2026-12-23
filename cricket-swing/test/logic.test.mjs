import test from 'node:test'; import assert from 'node:assert/strict';
import { quatFromEuler, rotate, headingFrom, toGame, SwingTracker, Dejitter, ClockSync, REACH, squareUp, turnAbout, rotate as rot } from '../public/js/motion.js';
import { makeDelivery, judge, flight, fly, CONTACT_Z, lineGap, MOVE_MAX, fullSwing, timingWord, BALLS, SPEEDS, BOUNDARY, PITCH_MID, DT } from '../public/js/play.js';
import { newMatch, addBall, batting, target, chase, result, oversText } from '../public/js/match.js'; import { release } from '../public/js/aim.js';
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
const sw = (o = {}) => ({ speed: 18, fwd: 18, v: [0, 0, -18], lift: 10, ...o });
test('timing and swing direction choose the shot', () => {
  assert.equal(judge(sw(), 0, 80, 1).name, 'Straight drive');
  assert.equal(judge(sw({ v: [14, 0, -11] }), 15, 80, 1).name, 'Cover drive');
  assert.equal(judge(sw({ v: [-14, 0, -11] }), 15, 80, -1).name, 'Cover drive');
  assert.equal(judge(sw({ v: [-12, 1, -11], lift: 80 }), -20, 80, 1, .7, 0, 24).name, 'Pull');
  assert.equal(judge(sw({ v: [12, -1, -11], lift: 75 }), 20, 80, 1).name, 'Cut');
  assert.equal(judge(sw({ speed: 3, fwd: 3 }), 0, 80, 1).name, 'Defence');
  assert.equal(judge(sw(), 200, 80, 1).contact, false); assert.equal(judge(sw(), 120, 80, 1).name, 'Outside edge');
});
test('a fast sideways swing is not a defensive push', () => assert.notEqual(judge(sw({ speed: 15, fwd: 4, v: [14, 0, -4] }), 0, 80, 1).name, 'Defence'));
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
test('thin edge carries to the keeper or slips', () => {
  const rnd = seeded(5); let c = 0; for (let i = 0; i < 40; i++) { const d = makeDelivery({ type: 'outswing', rnd }), h = judge(sw(), 128 + i % 20, d.kmh, 1, .7); const r = fieldBall(flight(d.pos(d.arrive), h, 1), lineUp(preset('attacking'), 1, d), rnd); if (r.out) c++; } assert.ok(c > 15, 'caught ' + c + '/40');
});
test('field settings are legal, named, and mirrored', () => {
  for (const n of Object.keys(PRESETS)) { const p = preset(n); assert.equal(p.length, 9); p.forEach((s, i) => { assert.equal(nameOf(s), PRESETS[n][i]); const c = clampSpot(s); near(c[0], s[0], 1e-9); near(c[1], s[1], 1e-9); }); }
  const d = makeDelivery({ type: 'fast', rnd: () => .5 }), a = lineUp(preset('balanced'), 1, d), b = lineUp(preset('balanced'), -1, d); assert.equal(a.length, 11); near(a[1].x, -b[1].x, 1e-9);
  const c = clampSpot([200, 0]); assert.ok(Math.hypot(c[0], c[1] - PITCH_MID) < BOUNDARY); assert.ok(Math.abs(clampSpot([0, -10])[0]) > 2);
});
test('a clean lofted hit goes for six, a flatter one for four', () => {
  const go = (up, full) => { const d = makeDelivery({ type: 'fast', rnd: () => .5 }), f = 20 * Math.cos(up), h = judge(sw({ speed: 20, v: [0, 20 * Math.sin(up), -f], lift: 30 }), 0, d.kmh, 1, .7, 0, full); return fieldBall(flight(d.pos(d.arrive), h, 1), lineUp(preset('balanced'), 1, d)).runs; }; assert.equal(go(.8, 18), 6); assert.equal(go(.1, 30), 4);
});
test('awkward heights make mis-hits', () => { assert.equal(judge(sw(), 60, 90, 1, 1.5).name, 'Top edge'); assert.notEqual(judge(sw({ lift: 80, v: [-12, 1, -11] }), 0, 90, 1, 1.5).grade, 'Edged'); });
test('a match-like innings gives a believable spread', () => {
  const rnd = seeded(11), tally = { out: 0, 0: 0, 1: 0, 2: 0, 3: 0, 4: 0, 6: 0 }, N = 600; for (let i = 0; i < N; i++) { const hand = i % 2 ? 1 : -1, d = makeDelivery({ hand, rnd }), a = (rnd() - .5) * 2.4, s = 9 + rnd() * 14, up = (rnd() - .35) * 8; const h = judge(sw({ speed: s, fwd: s * Math.cos(a), v: [Math.sin(a) * s, up, -Math.cos(a) * s], lift: rnd() < .35 ? 75 : 15 }), (rnd() + rnd() + rnd() - 1.5) * 130, d.kmh, hand, d.pos(d.arrive)[1], 0, 20); if (!h.contact) continue; const r = fieldBall(flight(d.pos(d.arrive), h, hand), lineUp(preset('balanced'), hand, d), rnd); assert.ok(Number.isFinite(r.end) && r.end < 20); tally[r.out ? 'out' : r.runs]++; }
  console.log('# spread', JSON.stringify(tally)); assert.ok(tally.out / N < .3 && tally.out > 20); assert.ok(tally[4] + tally[6] > 40); assert.ok(tally[1] > 60);
});
test('moving sideways changes reach and shot direction', () => {
  const rnd = seeded(3); for (const type of Object.keys(BALLS)) for (const hand of [1, -1]) for (let i = 0; i < 100; i++) { const d = makeDelivery({ type, hand, rnd }), g = lineGap(d.pos(d.arrive)[0], 0, hand); assert.ok(Math.abs(g) <= .42, `${type} comfortable from the centre: ${g}`); }
  near(lineGap(.1, 0, 1), 0, 1e-9); near(lineGap(-.1, 0, -1), 0, 1e-9);
  assert.ok(judge(sw(), 0, 90, 1, .7, .7).wide); assert.equal(judge(sw(), 0, 90, 1, .7, .7).contact, false); assert.equal(judge(sw(), 0, 90, 1, .7, .5).grade, 'Good contact'); assert.equal(judge(sw(), 0, 90, 1, .7, 0).grade, 'Middled');
  assert.ok(judge(sw(), 0, 90, 1, .7, .3).az > judge(sw(), 0, 90, 1, .7, -.3).az); assert.ok(Math.abs(lineGap(.2, -MOVE_MAX, 1)) > .65);
});
test('a hard swing goes far, a soft one doesn\'t, whatever the player\'s strength', () => {
  const d = makeDelivery({ type: 'fast', rnd: () => .5 }), far = (speed, full, err = 0) => { const p = flight(d.pos(d.arrive), judge(sw({ speed, v: [0, 0, -speed] }), err, d.kmh, 1, .7, 0, full), 1); return p.rope ? 99 : Math.max(...p.path.map(q => Math.hypot(q[0], q[2]))); };
  assert.equal(far(11, 11), 99); assert.equal(far(8, 8), 99); assert.equal(far(11, 11, 80), 99); assert.ok(far(2, 11) < 12); assert.ok(far(5, 11) > far(3.5, 11));
  assert.equal(fullSwing([]), 11); near(fullSwing([9, 9, 9, 2, 1]), 8.28, 1e-9); near(fullSwing([30, 5, 6, 5]), 7, 1e-9); assert.equal(fullSwing([30, 30, 30]), 18); // one freak reading doesn't count
});
test('timing words', () => assert.deepEqual([0, -40, 80, -140, 300].map(timingWord), ['Perfect timing', 'Slightly early', 'Late', 'Very early', 'Far too late']));
test('fast swings are measured by the gyroscope too, within reason', () => {
  const tr = new SwingTracker(); tr.setHeading(Math.PI / 2); let out; for (let t = 0; t < 1200; t += 1000 / 60) { const g = Math.abs(swing(t + 1) - swing(t - 1)) / 2 * 1000; const r = tr.push({ t, q: pose(swing(t)), gyro: g * 1.3, acc: 0 }); if (r?.swing) out = r.swing; } near(out.speed, 110 * D * Math.PI / .4 * REACH * 1.3, 1.5);
});
test('any grip on the handle ends up facing the bowler', () => {
  for (const g of [0, 40, 90, 170, -120]) { const q = mul(pose(5), ax([0, 1, 0], g)), b = toGame(rot(q, [0, 1, 0]), Math.PI / 2), f = toGame(rot(q, [0, 0, 1]), Math.PI / 2), s = turnAbout(f, b, squareUp(b, f)); assert.ok(s[2] < -.98 && Math.abs(s[0]) < .01, `${g}: ${s}`); }
});
test('a human bowler\'s ball lands where it was aimed and stays playable', () => {
  const rnd = seeded(9); for (const type of Object.keys(BALLS)) for (const speed of Object.values(SPEEDS)) for (const x of [-1, 0, 1]) for (const z of [-11.5, -6, -1.5]) for (const hand of [1, -1]) { const d = makeDelivery({ type, speed, hand, rnd, aim: { x, z, pace: .8 } }), b = d.pos(d.bounce), p = d.pos(d.arrive), at = `${type} ${speed} ${x} ${z}`; if (Math.abs(d.line) < 1.49) near(b[0], x, 1e-6); near(b[2], z, 1e-6); assert.ok(p.every(Number.isFinite) && p[1] < 2.3 && Math.abs(p[0]) < 1.6, `${at} ${p}`); assert.ok(d.arrive < 1.7 && d.tKeeper > d.arrive, at); }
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
