// Field settings and fielding: who can get to the ball in time, and how (catch, jump, dive, slide).
import { BOUNDARY, PITCH_MID, DT, fly } from './play.js';
// Positions for a right-hander: x = off side, z = behind the batter, bowler at -20. Mirrored for left-handers.
export const SPOTS = {
  'First slip': [2.3, 12], 'Second slip': [4, 11.6], 'Third slip': [5.7, 11], 'Gully': [9, 7], 'Leg slip': [-2.8, 11],
  'Silly point': [3.4, -2.6], 'Short leg': [-3.4, -2.8], 'Point': [23, -1.5], 'Backward point': [21, 7], 'Cover point': [23, -9], 'Cover': [21, -16], 'Extra cover': [17, -23], 'Short cover': [11, -11],
  'Mid off': [9, -31], 'Mid on': [-9, -31], 'Midwicket': [-20, -15], 'Short midwicket': [-11, -10], 'Square leg': [-23, -1], 'Backward square leg': [-21, 8],
  'Third man': [28, 37], 'Fine leg': [-28, 37], 'Long leg': [-39, 28], 'Deep point': [56, -5], 'Deep backward point': [51, 14], 'Deep cover': [53, -25], 'Deep extra cover': [44, -43], 'Long off': [19, -63],
  'Long on': [-19, -63], 'Cow corner': [-35, -54], 'Deep midwicket': [-48, -38], 'Deep square leg': [-56, -2]
};
export const PRESETS = {
  balanced: ['First slip', 'Point', 'Cover', 'Mid off', 'Mid on', 'Midwicket', 'Deep square leg', 'Fine leg', 'Third man'],
  attacking: ['First slip', 'Second slip', 'Gully', 'Point', 'Cover', 'Mid off', 'Mid on', 'Midwicket', 'Short leg'],
  defensive: ['Third man', 'Deep point', 'Deep extra cover', 'Long off', 'Long on', 'Deep midwicket', 'Deep square leg', 'Short cover', 'Short midwicket'],
  spin: ['First slip', 'Short leg', 'Point', 'Cover', 'Mid off', 'Mid on', 'Midwicket', 'Deep square leg', 'Long on']
};
export const preset = n => PRESETS[n].map(k => SPOTS[k].slice());
export function nameOf([x, z]) { let b = '', d = 1e9; for (const [n, s] of Object.entries(SPOTS)) { const r = Math.hypot(...s), q = Math.hypot(x - s[0], z - s[1]) / (4 + r * 0.25); if (q < d) { d = q; b = n; } } return b; }
export function clampSpot([x, z]) { // inside the rope, off the pitch
  const dz = z - PITCH_MID, r = Math.hypot(x, dz), m = BOUNDARY - 1.5; if (r > m) { x *= m / r; z = PITCH_MID + dz * m / r; }
  if (Math.abs(x) < 2.2 && z > -24 && z < 2.5) x = x < 0 ? -2.2 : 2.2; return [x, z];
}
// All eleven, in world coordinates. Slips and gully stand level with the keeper, so they come up for spin.
export function lineUp(spots, hand, d, bowlerAt = [0.9, -15.5]) {
  const k = d.keeperZ / 13, list = spots.map(s => { let [x, z] = s; const name = nameOf(s); if (z > 4 && z < 16 && Math.abs(x) < 12) { z = Math.max(d.spin ? 1.9 : 3, z * k); x *= 0.45 + 0.55 * k; } return { name, x: x * hand, z }; });
  list.push({ name: 'Keeper', x: d.pos(d.tKeeper)[0] * 0.6 + 0.25 * hand, z: d.keeperZ, keeper: true }, { name: 'Bowler', x: bowlerAt[0], z: bowlerAt[1], bowler: true });
  return list.map(f => ({ ...f, react: f.bowler ? 0.42 : f.keeper ? 0.13 : Math.hypot(f.x, f.z) < 16 ? 0.17 : 0.3 }));
}

const ACC = 5.5, VMAX = 7, TA = VMAX / ACC;
export const ran = t => t <= 0 ? 0 : t < TA ? 0.5 * ACC * t * t : VMAX * (t - TA / 2);   // metres covered t seconds after setting off
const REACH = { stand: 0.75, jump: 0.55, dive: 2.1, pick: 0.6, slide: 1.8 };
const clamp = (x, a, b) => Math.max(a, Math.min(b, x));
const speedAt = (p, i) => { const a = p[Math.max(0, i - 1)], b = p[Math.min(p.length - 1, Math.max(1, i))]; return Math.hypot(b[0] - a[0], b[1] - a[1], b[2] - a[2]) / DT; };

export function chance(mode, v, time, used, h, keeper) { // likelihood of holding on
  let p = mode === 'stand' ? 0.985 - 0.012 * Math.max(0, v - 18) - Math.max(0, 0.35 - time) * 0.9
    : mode === 'jump' ? 0.76 - 0.012 * Math.max(0, v - 15) - 0.3 * (h - 2.15) / 0.8
    : 0.72 - 0.012 * Math.max(0, v - 15) - 0.25 * used;
  return clamp(p + (keeper ? 0.1 : 0), 0.05, 0.99);
}
function tryCatch(f, path, air, from) { // easiest catch this fielder can really get to before the ball lands
  let hard = null;
  for (let i = from; i < Math.min(air, path.length); i++) {
    const t = i * DT, run = t - f.react; if (run < 0.02) continue; const [x, y, z] = path[i], d = Math.hypot(x - f.x, z - f.z), can = ran(run);
    if (y >= 0.12 && y <= 2.15 && d <= can + REACH.stand) return { i, t, mode: 'stand', d, used: 0, run };
    if (hard) continue;
    if (y > 2.15 && y <= 2.95 && d <= can + REACH.jump) hard = { i, t, mode: 'jump', d, used: 0, run };
    else if (y >= 0.05 && y <= 1.5 && run > 0.12 && d <= can + Math.min(REACH.dive, run * 6)) hard = { i, t, mode: 'dive', d, used: clamp((d - can) / REACH.dive, 0, 1), run };
  }
  return hard;
}
function tryStop(f, path, from) {
  let low = null;
  for (let i = from; i < path.length; i++) {
    const t = i * DT, run = t - f.react; if (run < 0.02) continue; const [x, y, z] = path[i], d = Math.hypot(x - f.x, z - f.z), can = ran(run);
    if (low && t - low.t > 0.35) return low;
    if (y < 2 && d <= can + REACH.pick) return { i, t, mode: 'pick', d, run };
    if (!low && y < 0.7 && run > 0.15 && d <= can + Math.min(REACH.slide, run * 5)) low = { i, t, mode: 'slide', d, run };
  }
  return low;
}

// Plays the ball out. Returns the full ball path, every fielding attempt, and the result.
export function fieldBall(shot, fielders, rnd = Math.random) {
  const rest = (p, over) => over ? p : p.concat(Array(Math.round(7 / DT)).fill(p.at(-1))); // a ball that stops lies there until someone gets to it
  let { path, air, rope } = shot, from = 0; path = rest(path, rope); const fs = fielders.map(f => ({ ...f })), events = [], done = new Set();
  const log = (n, a, kind) => { const p = path[a.i], f = fs[n]; events.push({ who: n, name: f.name, kind, mode: a.mode, t: a.t, p, start: [f.x, f.z], react: f.react, d: a.d }); };
  const cont = (i, v) => { const more = fly(path[i], v, true); rope = more.rope; path = rest(path.slice(0, i + 1).concat(more.path.slice(1)), rope); air = Math.min(air, i); from = i + 1; };
  for (let guard = 0; guard < 11; guard++) { // catches, in the order the ball reaches people
    let best = null; fs.forEach((f, n) => { if (done.has(n)) return; const a = tryCatch(f, path, air, from); if (a && (!best || a.i < best.a.i)) best = { n, a }; });
    if (!best) break; const { n, a } = best, v = speedAt(path, a.i); done.add(n);
    if (rnd() < chance(a.mode, v, a.run, a.used, path[a.i][1], fs[n].keeper)) { log(n, a, 'catch'); return { path: path.slice(0, a.i + 1), events, out: true, runs: 0, rope: false, end: a.t + 1.9, by: fs[n].name, mode: a.mode }; }
    log(n, a, 'drop'); const q = path[a.i], w = path[Math.max(0, a.i - 1)], s = 0.22 / DT, th = (rnd() - 0.5) * 1.6, dx = (q[0] - w[0]) * s, dz = (q[2] - w[2]) * s;
    cont(a.i, [dx * Math.cos(th) - dz * Math.sin(th), 1.4, dx * Math.sin(th) + dz * Math.cos(th)]);
    fs[n].x = q[0]; fs[n].z = q[2]; fs[n].react = a.t + 0.9;
  }
  from = Math.max(from, Math.min(air, path.length)); done.clear();
  for (let guard = 0; guard < 11; guard++) {
    let best = null; fs.forEach((f, n) => { if (done.has(n)) return; const a = tryStop(f, path, from); if (a && (!best || a.i < best.a.i)) best = { n, a }; });
    if (!best) break; const { n, a } = best, v = speedAt(path, a.i);
    if (rnd() > clamp((a.mode === 'pick' ? 1.02 : 0.95) - 0.018 * Math.max(0, v - 12), 0.2, 1)) { log(n, a, 'misfield'); done.add(n); const q = path[a.i], w = path[Math.max(0, a.i - 1)], k = 0.55 / DT; cont(a.i, [(q[0] - w[0]) * k, 0.8, (q[2] - w[2]) * k]); continue; }
    log(n, a, 'stop'); const p = path[a.i], end = Math.hypot(p[0], p[2]) < Math.hypot(p[0], p[2] + 20.12) ? 0 : -20.12, dist = Math.hypot(p[0], p[2] - end);
    const tThrow = a.t + (a.mode === 'pick' ? 0.55 : 1.15), tBack = dist < 4 ? a.t + 0.4 : tThrow + dist / 27 + 0.1, runs = [3.2, 6.6, 10.6].filter(x => tBack >= x).length;
    return { path: path.slice(0, a.i + 1), events, out: false, runs, rope: false, throwAt: dist < 4 ? null : tThrow, back: tBack, to: [0, 0.8, end], end: tBack + 0.5, by: fs[n].name, mode: a.mode };
  }
  const t = (path.length - 1) * DT, bounced = air < path.length - 1; // over the rope
  return { path, events, out: false, runs: rope ? (bounced ? 4 : 6) : 3, rope, end: t + 1.3, by: null, mode: null };
}
