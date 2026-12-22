// Cricket rules of the MVP: the delivery, timing judgement, shot naming and where the ball goes.
const G = 9.81, D = Math.PI / 180;
export const RELEASE_Z = -18.7, CONTACT_Z = -1.4, BOUNDARY = 60, PITCH_MID = -10.06;
export const PACES = { slow: 62, medium: 80, fast: 105 };       // km/h
export const WINDOW = { middle: 40, good: 85, edge: 150 };       // ms either side of perfect

export function makeDelivery(kmh, rnd = Math.random) {
  const v = kmh / 3.6, p0 = [-0.35, 2.1, RELEASE_Z];
  const zB = -(3.6 + rnd() * 3.6), xEnd = -0.22 + rnd() * 0.5;    // bounce point; line at the stumps
  const t1 = (zB - p0[2]) / v, vy0 = (0.036 - p0[1] + 0.5 * G * t1 * t1) / t1;
  const vy1 = -(vy0 - G * t1) * 0.58, v2 = v * 0.88;
  const T = t1 - zB / v2, vx = (xEnd - p0[0]) / T;
  const pos = t => t <= t1
    ? [p0[0] + vx * t, p0[1] + vy0 * t - 0.5 * G * t * t, p0[2] + v * t]
    : (() => { const u = t - t1; return [p0[0] + vx * t, Math.max(0.036, 0.036 + vy1 * u - 0.5 * G * u * u), zB + v2 * u]; })();
  const arrive = t1 + (CONTACT_Z - zB) / v2, tStumps = T;
  const s = pos(tStumps);
  return { kmh, bounce: t1, arrive, tStumps, pos, zB, length: zB > -4.6 ? 'Full' : zB > -6.2 ? 'Good length' : 'Short of a length',
    hitsStumps: Math.abs(s[0]) < 0.15 && s[1] < 0.74 };
}

const clamp = (x, a, b) => Math.max(a, Math.min(b, x));

// err: ms, negative = early. hand: +1 right, -1 left. az: degrees, positive = off side, 0 = back past the bowler.
export function judge(swing, err, ballKmh, hand) {
  const e = Math.abs(err);
  if (e > WINDOW.edge) return { contact: false, err, grade: err < 0 ? 'Too early' : 'Too late' };
  const cross = swing.lift > 52;                                  // bat near horizontal at impact
  const soft = swing.speed < 5;
  const off = swing.v[0] * hand, fwd = Math.max(0.01, -swing.v[2]), hor = Math.hypot(off, fwd);
  const swingAz = clamp(Math.atan2(off, fwd) / D, -80, 80) * (cross ? 1.25 : 0.8);
  let az = swingAz + err * 0.45;                                  // late goes to off, early to leg
  let el = clamp(Math.atan2(swing.v[1], hor) / D * 0.6 - err * 0.08 + 3, -8, 48);
  const grade = e <= WINDOW.middle ? 'Middled' : e <= WINDOW.good ? 'Good contact' : 'Edged';
  const q = grade === 'Middled' ? 1 : grade === 'Good contact' ? 0.78 : 0.38;
  let exit = q * (swing.speed * 1.1 + ballKmh / 3.6 * 0.25);
  let name;
  if (soft) { name = 'Defence'; exit = Math.min(exit, 5); el = Math.min(el, 4); }
  else if (grade === 'Edged' && err > 0) { name = 'Outside edge'; az = 105 + (e - WINDOW.good) * 0.8; el = 8; exit = ballKmh / 3.6 * 0.6; }
  else if (grade === 'Edged') { name = 'Leading edge'; el = 46; exit = Math.min(exit, 15); }
  else if (cross) name = az > 35 ? 'Cut' : az < -30 ? 'Pull' : 'Slog';
  else name = az > 78 ? 'Late cut' : az > 40 ? 'Cover drive' : az > 15 ? 'Off drive' : az >= -15 ? 'Straight drive' : az >= -42 ? 'On drive' : 'Flick';
  if (!soft && grade !== 'Edged' && el > 20) name = 'Lofted ' + name.toLowerCase();
  exit = clamp(exit, 1, 46);
  return { contact: true, err, grade, name, az, el, exit, cross };
}

// Flight after contact, 120 steps a second, until it stops or crosses the rope.
export function flight(from, hit, hand) {
  const a = hit.az * D * hand, el = hit.el * D, h = hit.exit * Math.cos(el);
  const v = [h * Math.sin(a), hit.exit * Math.sin(el), -h * Math.cos(a)];
  const p = [from[0], Math.max(0.05, from[1]), from[2]], path = [p.slice()], dt = 1 / 120;
  let bounced = false, rope = false, roll = false, carry = 0;
  const far = () => Math.hypot(p[0], p[2] - PITCH_MID);
  for (let i = 0; i < 120 * 14; i++) {
    const sp = Math.hypot(v[0], v[2]);
    if (!roll) {
      v[1] -= G * dt; const drag = 1 - 0.006 * Math.hypot(...v) * dt; v[0] *= drag; v[1] *= drag; v[2] *= drag;
      p[0] += v[0] * dt; p[1] += v[1] * dt; p[2] += v[2] * dt;
      if (p[1] < 0.036 && v[1] < 0) {
        p[1] = 0.036; if (!bounced) carry = Math.hypot(p[0] - from[0], p[2] - from[2]);
        bounced = true; v[1] *= -0.45; v[0] *= 0.86; v[2] *= 0.86;
        if (v[1] < 0.5) { roll = true; v[1] = 0; }
      }
    } else {
      if (sp < 0.4) break;
      const k = Math.max(0, 1 - 2.9 * dt / sp); v[0] *= k; v[2] *= k;
      p[0] += v[0] * dt; p[2] += v[2] * dt;
    }
    path.push(p.slice());
    if (far() >= BOUNDARY) { rope = true; break; }
  }
  if (!bounced) carry = Math.hypot(p[0] - from[0], p[2] - from[2]);
  const dist = Math.hypot(p[0] - from[0], p[2] - from[2]);
  const runs = rope ? (bounced ? 4 : 6) : dist > 45 ? 2 : dist > 16 ? 1 : 0;
  return { path, dt, runs, rope, dist, carry };
}
