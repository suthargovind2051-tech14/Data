// Motion maths: phone orientation -> bat pose in the game world -> swings.
// Game world: x right, y up, bowler towards -z. Phone top edge = toe of the bat.
export const REACH = 1.15;        // metres from shoulder pivot to sweet spot (estimate used for bat speed)
const D = Math.PI / 180;

export function quatFromEuler(alpha, beta, gamma) { // W3C order: Z (alpha), X (beta), Y (gamma)
  const z = alpha * D / 2, x = beta * D / 2, y = gamma * D / 2;
  const cz = Math.cos(z), sz = Math.sin(z), cx = Math.cos(x), sx = Math.sin(x), cy = Math.cos(y), sy = Math.sin(y);
  return [
    sx * cy * cz - cx * sy * sz,
    cx * sy * cz + sx * cy * sz,
    cx * cy * sz + sx * sy * cz,
    cx * cy * cz - sx * sy * sz
  ];
}
export function rotate(q, v) {
  const [x, y, z, w] = q, [a, b, c] = v;
  const tx = 2 * (y * c - z * b), ty = 2 * (z * a - x * c), tz = 2 * (x * b - y * a);
  return [a + w * tx + y * tz - z * ty, b + w * ty + z * tx - x * tz, c + w * tz + x * ty - y * tx];
}
export const dot = (a, b) => a[0] * b[0] + a[1] * b[1] + a[2] * b[2];
export const len = a => Math.hypot(a[0], a[1], a[2]);

// Heading (radians) of the phone's top edge when it is pointed at the screen; null if held too upright.
export function headingFrom(q) {
  const y = rotate(q, [0, 1, 0]), h = Math.hypot(y[0], y[1]);
  return h < 0.5 ? null : Math.atan2(y[1], y[0]);
}
export function toGame(v, heading) { // earth (x east, y north, z up) -> game
  const c = Math.cos(heading), s = Math.sin(heading);
  return [v[0] * s - v[1] * c, v[2], -(v[0] * c + v[1] * s)];
}

// Browser sensor events arrive with jittery timestamps although the sensor is regular.
// This smooths them, which matters because speed = change / time.
export class Dejitter {
  constructor() { this.last = null; this.period = 1000 / 60; }
  push(t) {
    if (this.last === null || t - this.last > this.period * 3 || t < this.last - 40) { this.last = t; return t; }
    const raw = t - this.last;
    if (raw > 2) this.period += (Math.min(40, Math.max(4, raw)) - this.period) * 0.04;
    const err = t - (this.last + this.period);
    const out = Math.abs(err) > this.period * 1.6 ? t : this.last + this.period + err * 0.12;
    this.last = Math.max(out, this.last + 1);
    return this.last;
  }
}

/* ---------- where the hands are ----------
   A phone knows its angle very well but not its place. It does feel every push, though, so moving it can be worked out by
   adding those pushes up (twice). Small errors grow fast that way, so three things keep it honest: when the phone is still its
   speed must be zero, the hands stay within an arm's reach, and they drift slowly back to where a batter holds a bat at
   that angle. Local directions: [towards the bowler, up, towards the off side], metres from the batter's middle and the ground. */
const ARC = [[-200, [-.16, 1.22, .20]], [-130, [-.20, 1.14, .27]], [-80, [-.14, 1.02, .31]], [-35, [-.04, .90, .35]], [0, [.06, .84, .37]], [50, [.24, .92, .40]], [100, [.34, 1.14, .38]], [150, [.30, 1.36, .28]], [200, [.18, 1.44, .18]]];
const soft = x => { x = Math.max(0, Math.min(1, x)); return x * x * (3 - 2 * x); };
export function restHands(a, off = 0) { // a: how far round the bat is, 0 toe down, minus = backlift, plus = through towards the bowler
  let i = 0; while (i < ARC.length - 2 && a > ARC[i + 1][0]) i++; const [p, u] = ARC[i], [q, w] = ARC[i + 1], k = soft((a - p) / (q - p)), g = u.map((x, j) => x + (w[j] - x) * k); g[2] += .10 * off; return g;
}
export const local = (v, side) => [-v[2], v[1], v[0] * side];        // world direction -> batter's own directions
export class BatAngle { // the bat's angle round the batter, kept on its own side when it goes past straight up
  constructor() { this.a = 0; }
  push(b) { if (Math.hypot(b[0], b[1]) < .35) return this.a; let a = Math.atan2(b[0], -b[1]) / D; if (Math.abs(a) > 60) { const alt = a > 0 ? a - 360 : a + 360; if (Math.abs(alt - this.a) < Math.abs(a - this.a) && Math.abs(alt) < 215) a = alt; } return this.a = a; }
}
const GRIP = .055; // the sensor sits a little up the phone from the hands
export class Hands {
  constructor() { this.angle = new BatAngle(); this.gain = [1, 1, 1]; this.reset(); } // gain: how much further your own reach should count, from the bat setup
  reset() { this.p = null; this.v = [0, 0, 0]; this.quiet = 0; this.felt = 1; this.off = [0, 0, 0]; }
  // blade, acc: batter's directions. acc in m/s2 without gravity, or null if this phone doesn't give it
  push(dt, blade, acc, gyro) {
    const rest = restHands(this.angle.push(blade), blade[2]); if (!this.p || !(dt > 0) || dt > .12) { if (!this.p || dt > .12) { this.p = rest.slice(); this.v = [0, 0, 0]; } this.off = this.p.map((x, i) => x - rest[i]); return this.p; }
    const size = acc ? Math.hypot(...acc) : 0; if (gyro > 220 && size < .15) this.felt = Math.max(0, this.felt - dt * 3); else if (size > .6) this.felt = Math.min(1, this.felt + dt * 6); // some phones have no usable push reading
    this.quiet = gyro < 36 && size < .5 ? this.quiet + dt : 0; const arm = blade.map(x => x * GRIP), was = this.arm || arm; this.arm = arm; const still = this.quiet > .13;
    if (acc) for (let i = 0; i < 3; i++) this.v[i] += acc[i] * this.gain[i] * dt;
    // come to rest: whatever speed is left was a slip that built up evenly along the way, so take its share back out of the place too
    if (still) { if (this.busy) { for (let i = 0; i < 3; i++) this.p[i] -= Math.max(-.12, Math.min(.12, this.v[i] * Math.min(1, this.busy) * .5)); this.busy = 0; } this.v = [0, 0, 0]; } else this.busy = (this.busy || 0) + dt;
    const slow = Math.exp(-dt / 6), back = 1 - Math.exp(-dt / (this.felt < .5 ? .05 : still ? 9 : 4));
    for (let i = 0; i < 3; i++) { this.v[i] *= slow; this.p[i] += this.v[i] * dt - (arm[i] - was[i]); this.p[i] += (rest[i] - this.p[i]) * back; }
    // an arm's reach
    const o = this.p.map((x, i) => x - rest[i]), m = [o[0] > 0 ? .62 : .42, o[1] > 0 ? .5 : .42, o[2] > 0 ? .55 : .42], r = Math.hypot(o[0] / m[0], o[1] / m[1], o[2] / m[2]);
    if (r > 1) for (let i = 0; i < 3; i++) { o[i] /= r; this.p[i] = rest[i] + o[i]; if (this.v[i] * o[i] > 0) this.v[i] *= .6; }
    this.off = o; return this.p;
  }
  // the batter's feet took up some of the movement, or the batter is back on guard
  give(x, z) { if (this.p) { this.p[0] -= x; this.p[2] -= z; } }
  // put the hands at this distance from a normal hold: the setup knows where they are, or the camera can see them
  nudge(off, k = 1) { if (this.p) for (let i = 0; i < 3; i++) if (off[i] !== null) { const d = (off[i] - this.off[i]) * k; this.p[i] += d; this.off[i] += d; } }
  settle(k) { if (this.p) for (let i = 0; i < 3; i++) this.p[i] -= this.off[i] * k; }
}

// Turns a stream of poses into bat angles, bat speed and swing events.
export class SwingTracker {
  constructor() { this.heading = null; this.side = 1; this.axis = [0, 1, 0]; this.hands = new Hands(); this.reset(); }
  reset() { this.hands.reset(); this.h = []; this.cand = null; this.lastSwing = -1e9; }
  // axis: which way along the phone the bat really points in this player's grip. Known once the bat has been held straight down
  straighten(q) { const a = rotate([-q[0], -q[1], -q[2], q[3]], [0, 0, -1]); if (a[1] < .7) return false; this.axis = a; this.reset(); return true; }
  // the bat has been pointed at the bowler, so that is where the bowler is
  face(q) { const v = rotate(q, this.axis); if (Math.hypot(v[0], v[1]) < .6) return false; this.setHeading(Math.atan2(v[1], v[0])); return true; }
  setHeading(h) { this.heading = h; this.reset(); }

  // s: {t(ms, laptop clock), q, gyro(deg/s), acc(m/s2)} -> {frame, swing|null}
  push(s) {
    if (this.heading === null) return null;
    const ax = this.axis, up = [-ax[2] * ax[0], -ax[2] * ax[1], 1 - ax[2] * ax[2]], ul = len(up), blade = toGame(rotate(s.q, ax), this.heading);
    const face = toGame(rotate(s.q, up.map(x => x / ul)), this.heading);
    const f = { t: s.t, blade, face, gyro: s.gyro, acc: s.acc, v: [0, 0, 0], fwd: 0, speed: 0,
      lift: Math.acos(Math.max(-1, Math.min(1, -blade[1]))) / D, tm: s.t };
    const p = this.h[this.h.length - 1];
    if (p) {
      const dt = (s.t - p.t) / 1000;
      if (dt <= 0.002) return null;
      if (dt < 0.12) {
        f.raw = blade.map((b, i) => (b - p.blade[i]) / dt * REACH);
        f.tm = (s.t + p.t) / 2;
        const r = p.raw || f.raw;
        f.v = f.raw.map((x, i) => x * 0.65 + r[i] * 0.35);   // light smoothing
        f.tm -= dt * 1000 * 0.35;                              // and its delay
        f.speed = len(f.v);
        f.fwd = f.lift < 105 ? -f.v[2] : 0;                    // toe above the hands = still in the backlift
      } else this.cand = null;
    }
    const a = s.a ? toGame(rotate(s.q, s.a), this.heading) : null;
    f.g = this.hands.push(p ? (s.t - p.t) / 1000 : 0, local(blade, this.side), a && local(a, this.side), s.gyro || 0).slice();
    this.h.push(f);
    while (this.h.length && s.t - this.h[0].t > 1600) this.h.shift();
    return { frame: f, swing: this.detect(f) };
  }

  // A swing is a peak in the toe's speed TOWARDS the bowler, so backlifts and waggles don't count.
  detect(f) {
    const c = this.cand;
    if (!c) {
      if (f.fwd > 1.8 && f.t - this.lastSwing > 260) this.cand = { peak: f, i: 1 };
      return null;
    }
    if (f.fwd > c.peak.fwd) { c.peak = f; return null; }
    if (f.fwd > c.peak.fwd * 0.9 && f.t - c.peak.t < 60) return null;
    this.cand = null;
    const k = this.h.indexOf(c.peak);
    if (k < 1 || c.peak.fwd < 2.4) return null;
    this.lastSwing = c.peak.t;
    const a = this.h[k - 1], b = this.h[k], d = this.h[k + 1] || b;
    // finer peak time from a parabola through three samples
    let t = b.tm;
    const den = a.fwd - 2 * b.fwd + d.fwd;
    if (den < -1e-6) t += Math.max(-0.5, Math.min(0.5, 0.5 * (a.fwd - d.fwd) / den)) * (d.tm - a.tm) / 2;
    const near = this.h.filter(x => x.t >= b.t - 45 && x.t <= b.t + 22);
    const v = [0, 0, 0]; near.forEach(x => x.v.forEach((n, i) => { v[i] += n / near.length; }));
    // the gyroscope catches the top of a fast swing that the slower orientation readings smooth away
    const spin = Math.max(0, ...this.h.filter(x => Math.abs(x.t - b.t) < 50).map(x => x.gyro || 0)) * D * REACH, speed = Math.max(b.speed, Math.min(spin, b.speed * 1.5));
    const before = this.h.filter(x => x.t >= b.t - 900 && x.t <= b.t);
    return {
      t, speed, fwd: b.fwd, v, blade: b.blade, lift: b.lift,
      backlift: Math.max(...before.map(x => x.lift)),
      gyro: Math.max(...before.map(x => x.gyro)),
      path: this.h.filter(x => x.t >= b.t - 450 && x.t <= b.t + 150).map(x => ({ t: x.t - b.t, blade: x.blade }))
    };
  }
  still(ms = 450) {
    if (!this.h.length) return false;
    const t = this.h[this.h.length - 1].t;
    const r = this.h.filter(x => t - x.t < ms);
    return t - this.h[0].t > ms * 0.9 && r.every(x => x.speed < 1.6);
  }
}

// How fast the sweet spot is moving right now. The gyroscope catches the top of a fast swing that the slower orientation readings smooth away.
export function swingSpeed(frames) { const l = frames[frames.length - 1], spin = Math.max(0, ...frames.filter(x => l.t - x.t < 40).map(x => x.gyro || 0)) * D * REACH, s = Math.max(...frames.filter(x => l.t - x.t < 20).map(x => x.speed)); return Math.max(s, Math.min(spin, s * 1.5)); }

// Laptop and phone clocks differ; the fastest of the recent pings gives the best estimate.
export class ClockSync {
  constructor() { this.s = []; }
  add(t0, tPhone, t1) { this.s.push({ rtt: t1 - t0, off: (t0 + t1) / 2 - tPhone }); if (this.s.length > 24) this.s.shift(); }
  get best() { return this.s.reduce((a, b) => (!a || b.rtt < a.rtt ? b : a), null); }
  get offset() { return this.best ? this.best.off : 0; }
  get rtt() { if (!this.s.length) return null; const r = this.s.slice(-8).map(x => x.rtt).sort((a, b) => a - b); return r[r.length >> 1]; }
}

// Where the bat will be `ms` after its last reading, from how it was turning. Hides the delay between phone and picture.
export function ahead(prev, cur, ms) {
  const dt = cur.t - prev.t, k = dt > 4 && dt < 60 ? Math.min(35, Math.max(0, ms)) / dt : 0;
  const turn = (a, b) => { const d = Math.max(-1, Math.min(1, a[0] * b[0] + a[1] * b[1] + a[2] * b[2])), an = Math.acos(d); if (an < .01 || an > 1) return b; const o = [0, 1, 2].map(i => (b[i] * d - a[i]) / Math.sin(an)), w = an * k; return b.map((x, i) => x * Math.cos(w) + o[i] * Math.sin(w)); };
  return { blade: turn(prev.blade, cur.blade), face: turn(prev.face, cur.face), g: cur.g && prev.g ? cur.g.map((x, i) => x + Math.max(-.2, Math.min(.2, (x - prev.g[i]) * k))) : cur.g };
}

// The phone is the bat's handle, and people grip it with the screen facing any way. This is how far to turn the bat
// around the handle so that its face looks at the bowler (-z) in the stance.
export function squareUp(blade, face) {
  const flat = v => { const k = dot(v, blade), o = v.map((x, i) => x - k * blade[i]), l = len(o) || 1; return o.map(x => x / l); }, a = flat(face), b = flat([0, 0, -1]);
  const c = [a[1] * b[2] - a[2] * b[1], a[2] * b[0] - a[0] * b[2], a[0] * b[1] - a[1] * b[0]]; return Math.atan2(dot(c, blade), dot(a, b));
}
export function turnAbout(v, axis, a) {
  const c = Math.cos(a), s = Math.sin(a), k = dot(axis, v) * (1 - c), x = [axis[1] * v[2] - axis[2] * v[1], axis[2] * v[0] - axis[0] * v[2], axis[0] * v[1] - axis[1] * v[0]];
  return v.map((n, i) => n * c + x[i] * s + axis[i] * k);
}
