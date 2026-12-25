// Cricket rules: ball types and their path, timing judgement, shot naming, and the ball's flight off the bat.
const G = 9.81, D = Math.PI / 180, R = 0.036;
export const RELEASE = [0.465, 2.161, -19.103]; // where the bowler's hand lets go, measured from the bowling action
export const CONTACT_Z = -1.1, BOUNDARY = 60, PITCH_MID = -10.06;
export const SPEEDS = { easy: 0.55, medium: 0.7, fast: 0.85, real: 1 };   // share of true match speed
export const WINDOW = { middle: 50, good: 100, edge: 170 };                // ms either side of perfect

// kmh: true speed. zB: where it pitches. swing: metres it curves in the air. rpm: how hard it is spun sideways, over: forward spin (minus = backspin).
// side: 'in' / 'away' move relative to the batter; a number is a fixed direction (+x is a right-hander's off side).
export const BALLS = {
  fast:     { name: 'Fast ball',   kmh: 136, zB: [-7.6, -5.6], note: 'Straight, on a good length' },
  outswing: { name: 'Outswinger',  kmh: 128, zB: [-6.4, -4.6], swing: [0.45, 0.75], side: 'away', note: 'Curves away from you in the air' },
  inswing:  { name: 'Inswinger',   kmh: 128, zB: [-6.2, -4.2], swing: [0.45, 0.75], side: 'in', note: 'Curves in towards you in the air' },
  yorker:   { name: 'Yorker',      kmh: 134, zB: [-1.9, -1.5], line: [-0.06, 0.1], note: 'Lands at your feet' },
  bouncer:  { name: 'Bouncer',     kmh: 134, zB: [-11.4, -10.2], line: [-0.1, 0.2], bounce: 1.26, note: 'Short, and rises to your chest' },
  slower:   { name: 'Slower ball', kmh: 102, zB: [-5.6, -4], over: 300, note: 'Same run-up, much less pace' },
  cutter:   { name: 'Off-cutter',  kmh: 118, zB: [-6.8, -5.2], rpm: [1000, 1500], side: -1, note: 'Moves sideways off the pitch' },
  offspin:  { name: 'Off spin',    kmh: 86, zB: [-5.4, -3.8], rpm: [1500, 2100], over: 700, side: -1, slow: true, note: 'Turns after it bounces' },
  legspin:  { name: 'Leg spin',    kmh: 82, zB: [-5.2, -3.8], rpm: [1700, 2400], over: 500, side: 1, slow: true, note: 'Turns the other way to off spin' },
  googly:   { name: 'Googly',      kmh: 82, zB: [-5.2, -3.8], rpm: [1500, 2100], over: 900, side: -1, slow: true, note: 'Looks like leg spin, turns like off spin' }
};
const MIX = ['fast', 'fast', 'outswing', 'outswing', 'inswing', 'inswing', 'yorker', 'bouncer', 'slower', 'cutter', 'offspin', 'offspin', 'legspin', 'legspin', 'googly'];
const clamp = (x, a, b) => Math.max(a, Math.min(b, x)), RPM = Math.PI / 30;
const cross = (a, b) => [a[1] * b[2] - a[2] * b[1], a[2] * b[0] - a[0] * b[2], a[0] * b[1] - a[1] * b[0]], dot = (a, b) => a[0] * b[0] + a[1] * b[1] + a[2] * b[2], unit = v => { const l = Math.hypot(...v) || 1; return v.map(x => x / l); };

// One step of a ball through the air: gravity, drag that grows with speed, and the push spin gives it (Magnus).
const DRAG = 0.0062, MAGNUS = 0.00042;
function airStep(p, v, w, dt, side = 0) {
  const sp = Math.hypot(v[0], v[1], v[2]), k = DRAG * sp, m = cross(w, v);
  v[0] += (side - k * v[0] + MAGNUS * m[0]) * dt; v[1] += (-G - k * v[1] + MAGNUS * m[1]) * dt; v[2] += (-k * v[2] + MAGNUS * m[2]) * dt;
  p[0] += v[0] * dt; p[1] += v[1] * dt; p[2] += v[2] * dt;
}
// A bounce: the ground pushes up, and grips the bottom of the ball, which is what makes spin turn and pace drop.
export function bounceOff(v, w, e, mu) {
  const s = [v[0] + w[2] * R, v[2] - w[0] * R], l = Math.hypot(...s) || 1e-9, most = mu * (1 + e) * Math.abs(v[1]), dv = Math.min(most, l * 2 / 7), dx = -s[0] / l * dv, dz = -s[1] / l * dv, c = 5 / (2 * R);
  v[0] += dx; v[2] += dz; v[1] = -e * v[1]; w[0] -= c * dz; w[2] += c * dx;
}

// aim: what a human bowler chose. { x, z: where it lands, in metres, pace: 0.6 to 1 }
const STEP = 1 / 240;
export function makeDelivery({ type = 'mix', speed = 0.7, hand = 1, p0, rnd = Math.random, aim } = {}) {
  const key = BALLS[type] ? type : MIX[Math.floor(rnd() * MIX.length) % MIX.length], b = BALLS[key], mix = r => r[0] + (r[1] - r[0]) * rnd();
  p0 ||= RELEASE;
  const kmh = Math.max(b.slow ? 56 : 60, b.kmh * speed * (aim ? clamp(aim.pace, 0.6, 1) : 0.97 + rnd() * 0.06)), v = kmh / 3.6, spin = !!b.slow;
  const keeperZ = spin ? 1.7 : clamp(3 + (kmh - 60) * 0.15, 4, 13.5);
  const zB = aim ? clamp(aim.z, -11.6, -1.5) : mix(b.zB), xT = aim ? clamp(aim.x, -1.1, 1.1) : mix(b.line || [-0.12, 0.34]) * hand;             // line at the stumps, mostly around off stump
  const dir = b.side === 'in' ? -hand : b.side === 'away' ? hand : b.side || 0, tFly = (zB - p0[2]) / v;
  const w0 = [(b.over ?? -500) * RPM, 0, b.rpm ? -dir * mix(b.rpm) * RPM * clamp(speed + 0.1, 0.6, 1) : 0], curve = b.swing ? dir * mix(b.swing) * 3.1 / (tFly * tFly) * 0.5 : 0;
  const e1 = clamp(0.73 - (v - 16) * 0.006, 0.55, 0.71) * (b.bounce || 1) * (spin ? 0.84 : 1), grip = spin ? 0.5 : 0.42;
  const run = (vx, vy, until) => { // until: 'land' or the whole way
    const p = p0.slice(), vel = [vx, vy, v], w = w0.slice(), path = [p.slice()]; let land = null, n = 0;
    for (let i = 1; i < 240 * 5; i++) {
      const y = p[1], late = i * STEP / tFly; airStep(p, vel, w, STEP, land ? 0 : curve * (0.3 + 1.5 * late)); // the ball swings late, as the old one does
      if (p[1] < R && vel[1] < 0) {
        const k = (y - R) / Math.max(1e-6, y - p[1]), at = [p[0] - vel[0] * STEP * (1 - k), R, p[2] - vel[2] * STEP * (1 - k)], before = vel.slice();
        bounceOff(vel, w, n++ ? 0.5 : e1, grip); if (!land) { land = { t: (i - 1 + k) * STEP, p: at, before, after: vel.slice() }; if (until === 'land') return { land, path }; }
        for (let j = 0; j < 3; j++) p[j] = at[j] + vel[j] * STEP * (1 - k); p[1] = Math.max(R, p[1]);
      }
      path.push(p.slice()); if (p[2] > keeperZ + 2) break;
    }
    return { land, path };
  };
  const atZ = (path, z) => { let i = 1; while (i < path.length - 1 && path[i][2] < z) i++; const a = path[i - 1], c = path[i], k = clamp((z - a[2]) / ((c[2] - a[2]) || 1), 0, 1); return [i - 1 + k, a.map((q, j) => q + (c[j] - q) * k)]; };
  // find the throw that lands it on that length and ends it on that line
  let vy = (R - p0[1]) / tFly + 0.5 * G * tFly, vx = (xT - p0[0]) / ((-p0[2]) / v);
  const reach = () => { for (let i = 0; i < 7; i++) { const z = run(vx, vy, 'land').land.p[2], z2 = run(vx, vy + 0.05, 'land').land.p[2], q = (z2 - z) / 0.05; if (Math.abs(z - zB) < 0.004) break; vy += clamp((zB - z) / (q || 1), -1.5, 1.5); } }; reach();
  const solve = (goal, get) => { for (let i = 0; i < 4; i++) { const a = get(vx), c = get(vx + 0.1); if (Math.abs(a - goal) < 0.002) break; vx += (goal - a) / ((c - a) / 0.1 || 1); } }, line = x => atZ(run(x, vy).path, 0)[1][0];
  if (aim) { solve(xT, x => run(x, vy, 'land').land.p[0]); const end = line(vx); if (Math.abs(end) > 1.5) solve(Math.sign(end) * 1.5, line); reach(); } else solve(xT, line); // a human bowler picks where it lands, but never wilder than this
  const { land, path } = run(vx, vy), last = path.length - 1;
  const pos = t => { const i = clamp(t / STEP, 0, last), k = Math.floor(i), a = path[k], c = path[Math.min(last, k + 1)], f = i - k; return [a[0] + (c[0] - a[0]) * f, a[1] + (c[1] - a[1]) * f, a[2] + (c[2] - a[2]) * f]; };
  const when = z => atZ(path, z)[0] * STEP, vel = t => { const h = STEP, a = pos(Math.max(0, t - h)), c = pos(t); return c.map((q, i) => (q - a[i]) / Math.min(h, Math.max(1e-6, t))); };
  const tStumps = when(0), s = pos(tStumps), hitsStumps = Math.abs(s[0]) < 0.15 && s[1] < 0.746, tKeeper = when(keeperZ);
  const ang = q => Math.atan2(q[0], q[2]) / D, turn = b.rpm ? Math.abs(ang(land.after) - ang(land.before)) : 0;
  let bend = 0; for (let i = 0; i * STEP < land.t; i += 6) { const k = i * STEP / land.t; bend = Math.max(bend, Math.abs(path[i][0] - (p0[0] + (land.p[0] - p0[0]) * k))); }
  return { turn, bend: bend * 2, wide: Math.abs(s[0]) > 0.9, line: s[0], height: s[1], type: key, name: b.name, note: b.note, spin, kmh: Math.round(kmh), bounce: land.t, arrive: when(CONTACT_Z), tStumps, tKeeper, keeperZ, end: hitsStumps ? tStumps : tKeeper, pos, vel, when, zB: land.p[2], hitsStumps };
}

export const lengthName = z => z > -2.2 ? 'Yorker' : z > -4.6 ? 'Full' : z > -7.9 ? 'Good length' : z > -9.8 ? 'Back of a length' : 'Short';
export function lineName(x, hand) { const o = x * hand; return o > 0.9 ? 'Wide of off stump' : o > 0.2 ? 'Outside off stump' : o > 0.06 ? 'Off stump' : o > -0.06 ? 'Middle stump' : o > -0.2 ? 'Leg stump' : 'Down the leg side'; }
export function timingWord(e) { const a = Math.abs(e), side = e < 0 ? 'early' : 'late'; return a <= 20 ? 'Perfect timing' : a <= WINDOW.middle ? `Slightly ${side}` : a <= WINDOW.good ? (e < 0 ? 'Early' : 'Late') : a <= WINDOW.edge ? `Very ${side}` : `Far too ${side}`; }

// Phones and arms differ, so power is measured against the player's own hard swings. speeds: recent peak speeds in m/s.
export function fullSwing(speeds) { const s = speeds.filter(v => v > 4).slice(-12).sort((a, b) => b - a); return s.length < 3 ? 11 : clamp(s[1] * 0.92, 7, 18); }

export const MOVE_MAX = 0.75, MOVE_STEP = 0.15, DEEP = -0.4, OUT = 1.9, DEPTH_STEP = 0.3;

/* ---------- bat on ball ----------
   The bat is a real slab moving through the air: 10.8 cm wide, blade from 17 to 74 cm below the top hand. We find when its
   face sweeps through the ball, where on the blade that is, and how fast that point is moving. Everything else follows.
   Nobody can judge depth on a flat screen, so the help setting moves the bat a little towards the ball, in space and in time. */
export const HELP = {
  easy:   { name: 'Easy',   time: 70, side: 0.50, up: 0.42, face: 0.30 },
  normal: { name: 'Normal', time: 34, side: 0.34, up: 0.30, face: 0.5 },
  pro:    { name: 'Pro',    time: 10, side: 0.15, up: 0.14, face: 0.75 }
};
export const SWEET = 0.53, HALF = 0.054; const TOP = 0.13, TOE = 0.76, FACE = 0.012 + R, BAT_MAX = 27.5; // m/s at the sweet spot, for a player's own hardest swing
const lerp3 = (a, b, k) => [a[0] + (b[0] - a[0]) * k, a[1] + (b[1] - a[1]) * k, a[2] + (b[2] - a[2]) * k];
export function batAt(bat, t) { // the bat at time t (ms), carried on at the speed it was turning if the readings stop before then
  const n = bat.length; let i = n - 1; while (i > 0 && bat[i - 1].t > t) i--; if (n < 2) return bat[0];
  if (t > bat[n - 1].t) { let j = n - 2; while (j > 0 && bat[n - 1].t - bat[j].t < 12) j--; const a = bat[j], b = bat[n - 1], k = Math.min(100, t - b.t) / (b.t - a.t), turn = (p, q) => { const c = clamp(dot(p, q), -1, 1), an = Math.acos(c); if (an < 1e-3) return q; const o = q.map((x, m) => (x * c - p[m]) / Math.sin(an)), g = an * k; return q.map((x, m) => x * Math.cos(g) + o[m] * Math.sin(g)); }; return { h: b.h.map((x, m) => x + (x - a.h[m]) * k), blade: turn(a.blade, b.blade), face: turn(a.face, b.face) }; }
  if (i === 0) return bat[0]; const a = bat[i - 1], b = bat[i], k = (t - a.t) / (b.t - a.t); return { h: lerp3(a.h, b.h, k), blade: unit(lerp3(a.blade, b.blade, k)), face: unit(lerp3(a.face, b.face, k)) };
}
// The help is given in the world: so far sideways, so far up or down. Returns where on the bat the ball now lands, and how much of the help it took.
function helped(f, s0, x0, h, side = h.side) {
  const more = 1 + 0.8 * clamp((0.75 - Math.abs(f.blade[1])) / 0.4, 0, 1); side *= more; // a level bat has to find the ball's height and line at once, so it gets more help
  const up = h.up * more, e = f.blade.map((b, i) => b * (s0 - SWEET) + f.wide[i] * x0), far = Math.max(Math.abs(e[0]) / side, Math.abs(e[1]) / up); e[0] = pull(e[0], side, 0.02); e[1] = pull(e[1], up, 0.03); return [SWEET + dot(e, f.blade), dot(e, f.wide), Math.min(1, far)];
}
const pull = (d, most, keep) => { const a = Math.abs(d); return Math.sign(d) * (a <= most ? a / most * keep : keep + a - most); }; // what is left of a miss after help
// Follow the bat for the part of the swing that counts and see whether its face passes through the ball.
function sweep(frames, ballAt, shift, h) {
  let was = null, best = null;
  for (const f of frames) {
    const p = ballAt(f.t - shift); if (!p) { was = null; continue; } const r = [p[0] - f.h[0], p[1] - f.h[1], p[2] - f.h[2]], n = dot(r, f.face) - FACE;
    if (was && was.n > 0 && n <= 0) { const k = was.n / (was.n - n), s0 = was.s + (dot(r, f.blade) - was.s) * k, x0 = was.x + (dot(r, f.wide) - was.x) * k, [s, x, far] = helped(f, s0, x0, h);
      if (s > TOP && s < TOE && Math.abs(x) < HALF + R * 0.85) { const q = ((s - SWEET) / 0.2) ** 2 + (x / 0.05) ** 2 + 0.5 * ((s0 - SWEET) / 0.5) ** 2 + 0.4 * (x0 / 0.4) ** 2; if (!best || q < best.q) best = { t: was.t + (f.t - was.t) * k, s, x, s0, x0, q, far }; } }
    was = { t: f.t, n, s: dot(r, f.blade), x: dot(r, f.wide) };
  }
  return best;
}
// bat: recent frames { t (ms), h: hands in the world, blade, face }. swing: from SwingTracker. rel: when the ball was released (ms, same clock).
// adj: timing correction (ms). full: the player's own hard swing. Returns the contact, or why there wasn't one. err: ms, negative = early.
export function strike({ bat, swing, d, rel, adj = 0, hand = 1, full = 11, help = HELP.normal }) {
  const from = swing.t - 170, to = swing.t + 95, frames = []; for (let t = from; t <= to; t += 4) { const f = batAt(bat, t), face = f.face.slice(), wide = cross(f.blade, face); frames.push({ t: t + adj, h: f.h, blade: f.blade, face, wide }); }
  const mid = batAt(bat, swing.t), dirOf = i => unit(frames[Math.min(frames.length - 1, i + 1)].blade.map((x, k) => x - frames[Math.max(0, i - 1)].blade[k])), at = clamp(Math.round((swing.t - from) / 4), 1, frames.length - 2), going = dirOf(at);
  if (dot(mid.face, going) < 0) for (const f of frames) { f.face = f.face.map(x => -x); f.wide = f.wide.map(x => -x); }                 // hitting with whichever side is leading
  const reachZ = mid.h[2] + mid.blade[2] * SWEET, end = d.tKeeper, ballAt = t => { const u = (t - rel) / 1000; return u < 0 || u > end ? null : d.pos(u); }, guess = swing.t + adj - (rel + d.when(clamp(reachZ, -6, -0.2)) * 1000);
  const power = clamp(swing.speed / full, 0, 1.1); if (Math.abs(guess) > 330) return { contact: false, err: guess, power, grade: guess < 0 ? 'Too early' : 'Too late' };
  let ideal = null; for (let e = -88; e <= 88; e += 8) { const c = sweep(frames, ballAt, guess + e, { ...help, side: 0.6, up: 0.6 }); if (c) { const q = c.q + (e / 90) ** 2 * 0.4; if (!ideal || q < ideal.q) ideal = { ...c, q, err: guess + e }; } }
  const err = ideal ? ideal.err : guess, miss = { contact: false, err, power, grade: err < 0 ? 'Too early' : 'Too late' };
  const left = Math.sign(err) * Math.max(0, Math.abs(err) - help.time), c = sweep(frames, ballAt, err - left, help);  // timing help lines the ball up as well as it is allowed to
  if (!c) { const far = ideal && Math.abs(ideal.x0) > help.side; return far && Math.abs(left) < 45 ? { ...miss, wide: true, grade: 'Out of reach' } : miss; }
  const f = batAt(frames, c.t), i = clamp(Math.round((c.t - adj - from) / 4), 1, frames.length - 2), sw = dirOf(i), wide = cross(f.blade, f.face), uc = clamp((c.t - (err - left) - rel) / 1000, 0.02, end), p = d.pos(uc), vb = d.vel(uc);
  return finish({ power, err, uc, p, vb, blade: f.blade, face: f.face, wide, move: sw, s: c.s, x: c.x, far: c.far, off: Math.max(Math.abs(left), Math.abs(err) * 0.3), hand, help, swing, speed: BAT_MAX * power * clamp(c.s / SWEET, 0.65, 1.12), h: f.h, tb: c.t - adj });
}
// Called with every reading while the bat is coming down: will it meet the ball, where and when? The answer firms up as the bat
// arrives, and `now` turns true as they touch, so the hit happens then and with the speed the bat has then, not once the swing is over.
export function foresee({ bat, speed, lift = 0, d, rel, adj = 0, hand = 1, full = 11, help = HELP.normal }) {
  const n = bat.length, last = bat[n - 1]; if (n < 4) return null; const from = Math.max(bat[0].t, last.t - 60), frames = []; for (let t = from; t <= last.t + 96; t += 4) { const f = batAt(bat, t); frames.push({ t: t + adj, h: f.h, blade: f.blade, face: f.face.slice(), wide: cross(f.blade, f.face) }); }
  const at = clamp(Math.round((last.t - from) / 4), 1, frames.length - 2), dirOf = i => unit(frames[Math.min(frames.length - 1, i + 1)].blade.map((x, k) => x - frames[Math.max(0, i - 1)].blade[k])), going = dirOf(at);
  if (dot(frames[at].face, going) < 0) for (const f of frames) { f.face = f.face.map(x => -x); f.wide = f.wide.map(x => -x); }
  const end = d.tStumps + 0.03, ballAt = t => { const u = (t - rel) / 1000; return u < 0 || u > end ? null : d.pos(u); };
  let best = null; for (let k = -5; k <= 5; k++) { const e = k / 5 * help.time, c = sweep(frames, ballAt, e, help); if (c) { const q = c.q * 0.6 + (k / 5) ** 2; if (!best || q < best.q) best = { ...c, q, e }; } } // the real meeting of bat and ball if there is one, else the nearest one the help setting allows
  if (!best) return null; const f = batAt(frames, best.t), uc = clamp((best.t - best.e - rel) / 1000, 0.02, end), i = clamp(Math.round((best.t - adj - from) / 4), 1, frames.length - 2), power = clamp(speed / full, 0, 1.1), tb = best.t - adj;
  const hit = finish({ power, err: best.e, uc, p: d.pos(uc), vb: d.vel(uc), blade: f.blade, face: f.face, wide: cross(f.blade, f.face), move: dirOf(i), s: best.s, x: best.x, far: best.far, off: Math.abs(best.e) * 0.5, hand, help, swing: { lift }, speed: BAT_MAX * power * clamp(best.s / SWEET, 0.65, 1.12), h: f.h, tb });
  return { hit, now: tb <= last.t + 12, lag: (tb - rel) / 1000 - uc }; // lag: how far the ball on screen has to be held back (or hurried, if negative) to be at the bat when the bat is there
}
// Nobody swung, but the bat was in the way: a dead-bat block.
export function block({ bat, d, rel, t, since, adj = 0, hand = 1, help = HELP.normal }) { // since: how far (seconds after release) this was already checked
  const f = batAt(bat, t), end = Math.min((t + adj - rel) / 1000, d.tStumps); if (f.blade[1] > -0.72 || dot(f.face, [0, 0, -1]) < 0.35) return null;
  const n = v => dot(v.map((x, i) => x - f.h[i]), f.face) - FACE; let u = Math.max(0.05, since), p = d.pos(u); if (end <= u || n(p) <= 0 || n(d.pos(end)) > 0) return null; while (n(p) > 0 && u < end) { u += 0.002; p = d.pos(u); }
  const r = p.map((x, i) => x - f.h[i]), wide = cross(f.blade, f.face), [s, x, far] = helped({ ...f, wide }, dot(r, f.blade), dot(r, wide), help, help.side * 0.45); if (s < TOP || s > TOE || Math.abs(x) > HALF + R * 0.85) return null;
  return finish({ power: 0, err: 0, uc: u, p, vb: d.vel(u), blade: f.blade, face: f.face, wide, move: f.face, s, x, far, off: 0, hand, help, swing: { lift: 0 }, speed: 0.4, h: f.h, tb: t, block: true });
}
function finish(c) {
  const { hand, help, s, x, vb, power, err } = c, soft = power < 0.28, D3 = v => Math.hypot(...v), X = c.wide;
  // where it struck: the middle is lively, the toe and the shoulder are dead, and past the flat of the face it is an edge
  const long = (s - SWEET) / 0.2, edge = clamp((Math.abs(x) - 0.036) / (HALF + R * 0.85 - 0.036), 0, 1), late = clamp(c.off / 55, 0, 1), slant = c.block || (Math.abs(c.blade[1]) < 0.62 && Math.abs(c.blade[0]) > 0.45) ? 0 : clamp((Math.abs(Math.asin(clamp(c.face[1] * help.face + c.move[1] * (1 - help.face), -1, 1))) / D - 16) / 46, 0, 1), good = clamp(1 - 0.75 * long * long - 1.6 * (x / 0.05) ** 2 * 0.5 - 0.6 * late - 0.16 * c.far ** 2 - 0.55 * slant, 0, 1), q = -0.18 + 0.4 * good;
  let n = unit(c.face.map((f, i) => f * help.face + c.move[i] * (1 - help.face)));                                                     // face angle and swing path together set the direction
  if (edge) { const a = (12 + 72 * edge) * D, side = Math.sign(x); n = unit(n.map((k, i) => k * Math.cos(a) + X[i] * side * Math.sin(a))); }
  const vc = c.move.map(k => k * c.speed * (0.78 + 0.22 * good) * (1 - 0.38 * slant)), vn = dot(vb, n), cn = Math.max(0, dot(vc, n)), into = cn - vn, tang = vb.map((k, i) => k - vn * n[i]);
  let out = into <= 0 ? vb.slice() : n.map((k, i) => k * (cn * (1 + q) - q * vn) + tang[i] * (edge > 0.3 ? 0.9 : 0.35));
  if (c.block || soft) { const cap = c.block ? 2.6 + 2.2 * Math.abs(x) / HALF : 3 + 14 * power, l = D3(out); if (edge < 0.3 && l > cap) out = out.map(k => k * cap / l); if (edge < 0.3) out[1] = Math.min(out[1], 0.4); }
  const flat = Math.hypot(out[0], out[2]); let el = Math.atan2(out[1], flat) / D, az = Math.atan2(out[0] * hand, -out[2]) / D, exit = D3(out);
  if (!edge && !soft) { el = 6 + 40 * Math.tanh((el - 6) / 46) * (el > 6 ? 0.8 : 1); el += 27 * good * clamp((power - 0.76) / 0.2, 0, 1) * clamp((el + 18) / 18, 0, 1); az += err * 0.12; }                                                   // hands roll and wrists give a little, which softens extremes; a full, clean swing lifts the ball
  exit = clamp(exit, 0.6, 46); const h = exit * Math.cos(el * D), a = az * D * hand, v = [h * Math.sin(a), exit * Math.sin(el * D), -h * Math.cos(a)]; if (az > 180) az -= 360; if (az < -180) az += 360;
  const cross_ = Math.abs(c.blade[1]) < 0.62 && Math.abs(c.blade[0]) > 0.45, y = c.p[1], offEdge = X[0] * Math.sign(x) * hand, grade = edge > 0.12 ? 'Edged' : good > 0.72 ? 'Middled' : good > 0.3 ? 'Good contact' : 'Mistimed';
  const where = edge > 0.12 ? (cross_ ? (X[1] * x > 0 ? 'Top edge' : 'Bottom edge') : offEdge > 0 ? 'Outside edge' : 'Inside edge') : s > 0.66 ? 'Toe of the bat' : s < 0.36 ? 'High on the bat' : good > 0.72 ? 'Sweet spot' : 'Middle of the blade';
  let name;
  if (edge > 0.12) name = where; else if (c.block) name = 'Block'; else if (soft) name = 'Defence';
  else if (cross_) name = y < 0.5 && az < 20 ? (az < -100 ? 'Paddle sweep' : 'Sweep') : az > 105 ? 'Ramp' : az > 32 ? (y > 1.25 ? 'Upper cut' : 'Cut') : az < (y > 0.85 ? 12 : -28) ? (y > 1.4 ? 'Hook' : 'Pull') : 'Slog';
  else name = az > 105 ? 'Late cut' : az > 72 ? 'Square drive' : az > 38 ? 'Cover drive' : az > 14 ? 'Off drive' : az >= -14 ? 'Straight drive' : az >= -42 ? 'On drive' : az >= -95 ? 'Flick' : 'Leg glance';
  if (!soft && !cross_ && y > 0.95 && /drive/.test(name)) name = 'Back-foot punch'; if (!soft && edge <= 0.12 && el > 20 && !/Ramp|Upper|Hook/.test(name)) name = 'Lofted ' + name.toLowerCase();
  return { contact: true, power, err, grade, where, name, az, el, exit, cross: cross_, v, spin: soft ? [0, 0, 0] : [-120 * clamp(el / 30, -0.5, 1) * Math.cos(a), 0, -120 * clamp(el / 30, -0.5, 1) * Math.sin(a)], p: c.p, uc: c.uc, at: [x, s], good, tb: c.tb,
    fix: c.p.map((k, i) => k - (c.h[i] + c.blade[i] * s + X[i] * x + c.face[i] * FACE)) }; // how far the bat has to be nudged for the picture to show the touch
}

// Ball flight, 120 steps a second, until it stops or crosses the rope. air = index of the first bounce.
export const DT = 1 / 120;
export function fly(p, v, bounced = false, spin = [0, 0, 0]) {
  p = p.slice(); v = v.slice(); const w = spin.slice(), path = [p.slice()]; let air = bounced ? 0 : Infinity, rope = false, roll = false;
  for (let i = 1; i < 120 * 16; i++) {
    if (!roll) {
      airStep(p, v, w, DT);
      if (p[1] < R && v[1] < 0) { p[1] = R; if (air === Infinity) air = i; bounceOff(v, w, 0.42, 0.32); if (v[1] < 0.5) { roll = true; v[1] = 0; } }
    } else { const sp = Math.hypot(v[0], v[2]); if (sp < 0.4) break; const k = Math.max(0, 1 - (5.4 + 0.02 * sp) * DT / sp); v[0] *= k; v[2] *= k; p[0] += v[0] * DT; p[2] += v[2] * DT; }
    path.push(p.slice());
    if (Math.hypot(p[0], p[2] - PITCH_MID) >= BOUNDARY) { rope = true; break; }
  }
  return { path, air: Math.min(air, path.length), rope };
}
export const flight = hit => fly([hit.p[0], Math.max(0.05, hit.p[1]), hit.p[2]], hit.v, false, hit.spin);
// A ball that gets past the bat can still hit a leg. legs: [{ x, z, r }] in the world. Returns when and where, or null.
export function onPads(d, legs, from = 0, to = d.tStumps) {
  for (let u = from; u < Math.min(to, d.tStumps); u += 0.004) { const p = d.pos(u); for (const l of legs) if (p[1] < 0.72 && Math.hypot(p[0] - l.x, p[2] - l.z) < l.r + R) return { u, p }; }
  return null;
}
