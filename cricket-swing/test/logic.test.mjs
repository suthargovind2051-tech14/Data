import test from 'node:test'; import assert from 'node:assert/strict';
import { quatFromEuler, rotate, headingFrom, toGame, SwingTracker, Dejitter, ClockSync, REACH } from '../public/js/motion.js';
import { makeDelivery, judge, flight, CONTACT_Z } from '../public/js/play.js';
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
test('deliveries are playable', () => {
  for (const k of [62, 80, 105]) for (let i = 0; i < 300; i++) { const d = makeDelivery(k), p = d.pos(d.arrive); near(p[2], CONTACT_Z, 1e-6); assert.ok(p[1] > 0.1 && p[1] < 1.5, `${k} h ${p[1]}`); assert.ok(d.arrive > .5 && d.arrive < 1.4); }
});
const sw = (o = {}) => ({ speed: 18, fwd: 18, v: [0, 0, -18], lift: 10, ...o });
test('timing and swing direction choose the shot', () => {
  assert.equal(judge(sw(), 0, 80, 1).name, 'Straight drive');
  assert.equal(judge(sw({ v: [14, 0, -11] }), 15, 80, 1).name, 'Cover drive');
  assert.equal(judge(sw({ v: [-14, 0, -11] }), 15, 80, -1).name, 'Cover drive');
  assert.equal(judge(sw({ v: [-12, 1, -11], lift: 80 }), -20, 80, 1).name, 'Pull');
  assert.equal(judge(sw({ v: [12, -1, -11], lift: 75 }), 20, 80, 1).name, 'Cut');
  assert.equal(judge(sw({ speed: 3, fwd: 3 }), 0, 80, 1).name, 'Defence');
  assert.equal(judge(sw(), 200, 80, 1).contact, false); assert.equal(judge(sw(), 120, 80, 1).name, 'Outside edge');
});
test('a fast sideways swing is not a defensive push', () => assert.notEqual(judge(sw({ speed: 15, fwd: 4, v: [14, 0, -4] }), 0, 80, 1).name, 'Defence'));
test('hits travel sensibly and mirror for left-handers', () => {
  const f = [0, .7, CONTACT_Z], h = (o) => ({ az: 0, el: 3, exit: 25, ...o });
  assert.equal(flight(f, h({ el: 38, exit: 38 }), 1).runs, 6); assert.equal(flight(f, h({ exit: 34 }), 1).runs, 4); assert.equal(flight(f, h({ exit: 4 }), 1).runs, 0);
  const r = flight(f, h({ az: 50 }), 1).path.at(-1), l = flight(f, h({ az: 50 }), -1).path.at(-1); near(r[0], -l[0], 1e-6); assert.ok(r[0] > 0);
});
