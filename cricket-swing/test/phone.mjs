// A pretend phone and a pretend player, for testing the engine without either. Noisy, slightly tilted, slightly late sensors.
import { SwingTracker, rotate, swingSpeed } from '../public/js/motion.js'; import { strike, foresee, makeDelivery, HELP } from '../public/js/play.js';
const D = Math.PI / 180, mul = (a, b) => [a[3]*b[0]+a[0]*b[3]+a[1]*b[2]-a[2]*b[1], a[3]*b[1]-a[0]*b[2]+a[1]*b[3]+a[2]*b[0], a[3]*b[2]+a[0]*b[1]-a[1]*b[0]+a[2]*b[3], a[3]*b[3]-a[0]*b[0]-a[1]*b[1]-a[2]*b[2]], ax = (v, d) => { const s = Math.sin(d * D / 2); return [v[0] * s, v[1] * s, v[2] * s, Math.cos(d * D / 2)]; }, inv = q => [-q[0], -q[1], -q[2], q[3]];
let seed = 1; const rnd = () => (seed = seed * 16807 % 2147483647) / 2147483647, g = () => Math.sqrt(-2 * Math.log(rnd())) * Math.cos(6.283 * rnd());
export const sm = x => { x = Math.max(0, Math.min(1, x)); return x * x * x * (10 - 15 * x + 6 * x * x); };
// path: where the hands are [right, towards the bowler, up] in metres. th: the bat's angle round the batter, in degrees
export function run(path, th, T, { noise = 1, hz = 60, late = .008, yaw = () => 0, roll = () => 0 } = {}) {
  const tr = new SwingTracker(); tr.setHeading(Math.PI / 2); const dt = 1 / hz, out = [], tilt = ax([rnd() - .5, rnd() - .5, 0].map((v, i, a) => v / Math.hypot(...a)), 1.5 * noise), bias = [g() * .08 * noise, g() * .08 * noise, g() * .08 * noise];
  const Q = t => mul(ax([0, 0, 1], yaw(t)), mul(mul(ax([1, 0, 0], th(t)), ax([1, 0, 0], -90)), ax([0, 1, 0], roll(t)))), S = t => { const p = path(t), b = rotate(Q(t), [0, 1, 0]); return p.map((x, i) => x + b[i] * .055); };
  for (let t = 0; t < T; t += dt) {
    const u = t - late, h = .004, a = S(u + h).map((x, i) => (x - 2 * S(u)[i] + S(u - h)[i]) / h / h), q = Q(t), felt = rotate(inv(Q(u)), a).map((x, i) => x + bias[i] + g() * .06 * noise), qa = Q(t - .004), qb = Q(t + .004), w = 2 * Math.acos(Math.min(1, Math.abs(qa[0]*qb[0] + qa[1]*qb[1] + qa[2]*qb[2] + qa[3]*qb[3]))) / D / .008;
    const r = tr.push({ t: t * 1000, q: mul(tilt, q), gyro: w, acc: Math.hypot(...a), a: felt }); if (r) { const p = path(t); out.push({ t, g: r.frame.g, true: [p[1], p[2], p[0]], swing: r.swing, frame: r.frame, off: tr.hands.off.slice() }); }
  } return out;
}
// one ball played: err = ms late, side = degrees towards the off side, adv = metres down the pitch
export function shot({ err = 0, type = 'fast', speed = .7, help = 'normal', power = 1, kind = 'drive', side = 0, rnd = Math.random, adv = 0, face = 0, arms = 1, full = 13 } = {}) {
  const d = makeDelivery({ type, speed, hand: 1, rnd }), T0 = 1.3, Ts = .40 / power, B = t => sm((t - T0 + .45) / .4), F = t => sm((t - T0) / Ts); let path, th, yaw = () => -side, roll = () => face;
  if (kind === 'drive') { th = t => -105 * B(t) + 215 * F(t); path = t => [.37 - arms * (.08 * B(t) - .05 * F(t)), .06 + arms * (-.22 * B(t) + .45 * F(t)), .84 + arms * (.28 * B(t) - .22 * F(t) + .4 * sm((t - T0 - Ts * .6) / .3))]; }
  else { const low = kind === 'sweep' ? 62 : 88; th = t => low * B(t); yaw = t => -150 * B(t) + 170 * F(t); roll = t => 90 * B(t); path = t => [.37 + arms * (.05 * B(t) - .2 * F(t)), .06 + arms * (-.2 * B(t) + .45 * F(t)), .84 + (kind === 'sweep' ? -.25 : type === 'bouncer' ? .45 : .05) * arms * B(t)]; }
  const out = run(path, th, T0 + Ts * .5 + .075, { yaw, roll }), sw = out.findLast(o => o.swing)?.swing; if (!sw) return { none: true, d };
  const ideal = kind === 'drive' ? -1.22 : -1.17, rel = T0 * 1000 + Ts * (kind === 'drive' ? .52 : .5) * 1000 - d.when(ideal - adv) * 1000 - err - 22;
  const bat = out.map(o => ({ t: o.t * 1000, h: [-.28 + o.g[2], o.g[1], -.82 - adv - o.g[0]], blade: o.frame.blade, face: o.frame.face }));
  // the same ball as the game sees it, one reading at a time
  let live = null, first = null, seenAt = 0; for (let i = 6; i < bat.length && !live; i++) { const f = out[i].frame; if (f.fwd < 1.8 || bat[i].t < sw.t - 260) continue; const p = foresee({ bat: bat.slice(Math.max(0, i - 18), i + 1), speed: swingSpeed(out.slice(0, i + 1).map(x => x.frame)), lift: f.lift, d, rel, hand: 1, full, help: HELP[help] }); if (!p || p.hit.power < .28) continue; first ??= bat[i].t; if (p.now) { live = p; seenAt = bat[i].t; } }
  return { d, sw, hit: strike({ bat, swing: sw, d, rel, hand: 1, full, help: HELP[help] }), live, wait: live && seenAt - live.hit.tb, warn: live && live.hit.tb - first };
}
