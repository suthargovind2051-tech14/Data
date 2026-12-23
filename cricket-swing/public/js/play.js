// Cricket rules: ball types and their path, timing judgement, shot naming, and the ball's flight off the bat.
const G = 9.81, D = Math.PI / 180, R = 0.036;
export const RELEASE = [0.465, 2.161, -19.103]; // where the bowler's hand lets go, measured from the bowling action
export const CONTACT_Z = -1.4, BOUNDARY = 60, PITCH_MID = -10.06;
export const SPEEDS = { easy: 0.55, medium: 0.7, fast: 0.85, real: 1 };   // share of true match speed
export const WINDOW = { middle: 50, good: 100, edge: 170 };                // ms either side of perfect

// kmh: true speed. zB: where it pitches. swing: metres it curves in the air, spin: degrees it turns off the pitch.
// side: 'in' / 'away' move relative to the batter; a number is a fixed direction (+x is a right-hander's off side).
export const BALLS = {
  fast:     { name: 'Fast ball',   kmh: 136, zB: [-7.6, -5.6], note: 'Straight, on a good length' },
  outswing: { name: 'Outswinger',  kmh: 128, zB: [-6.4, -4.6], swing: [0.45, 0.75], side: 'away', note: 'Curves away from you in the air' },
  inswing:  { name: 'Inswinger',   kmh: 128, zB: [-6.2, -4.2], swing: [0.45, 0.75], side: 'in', note: 'Curves in towards you in the air' },
  yorker:   { name: 'Yorker',      kmh: 134, zB: [-1.9, -1.5], line: [-0.06, 0.1], note: 'Lands at your feet' },
  bouncer:  { name: 'Bouncer',     kmh: 134, zB: [-11.4, -10.2], line: [-0.1, 0.2], bounce: 1.12, note: 'Short, and rises to your chest' },
  slower:   { name: 'Slower ball', kmh: 102, zB: [-5.6, -4], note: 'Same run-up, much less pace' },
  cutter:   { name: 'Off-cutter',  kmh: 118, zB: [-6.8, -5.2], spin: [2.5, 4], side: -1, note: 'Moves sideways off the pitch' },
  offspin:  { name: 'Off spin',    kmh: 86, zB: [-5.4, -3.8], spin: [5, 8], side: -1, slow: true, note: 'Turns after it bounces' },
  legspin:  { name: 'Leg spin',    kmh: 82, zB: [-5.2, -3.8], spin: [6, 9], side: 1, slow: true, note: 'Turns the other way to off spin' },
  googly:   { name: 'Googly',      kmh: 82, zB: [-5.2, -3.8], spin: [5, 8], side: -1, slow: true, note: 'Looks like leg spin, turns like off spin' }
};
const MIX = ['fast', 'fast', 'outswing', 'outswing', 'inswing', 'inswing', 'yorker', 'bouncer', 'slower', 'cutter', 'offspin', 'offspin', 'legspin', 'legspin', 'googly'];
const clamp = (x, a, b) => Math.max(a, Math.min(b, x));

// aim: what a human bowler chose. { x, z: where it lands, in metres, pace: 0.6 to 1 }
export function makeDelivery({ type = 'mix', speed = 0.7, hand = 1, p0, rnd = Math.random, aim } = {}) {
  const key = BALLS[type] ? type : MIX[Math.floor(rnd() * MIX.length) % MIX.length], b = BALLS[key], mix = r => r[0] + (r[1] - r[0]) * rnd();
  p0 ||= RELEASE;
  const kmh = Math.max(b.slow ? 56 : 60, b.kmh * speed * (aim ? clamp(aim.pace, 0.6, 1) : 0.97 + rnd() * 0.06)), v = kmh / 3.6, spin = !!b.slow;
  const keeperZ = spin ? 1.7 : clamp(3 + (kmh - 60) * 0.15, 4, 13.5);
  const zB = aim ? clamp(aim.z, -11.6, -1.5) : mix(b.zB), xT = aim ? clamp(aim.x, -1.1, 1.1) : mix(b.line || [-0.12, 0.34]) * hand;             // line at the stumps, mostly around off stump
  const dir = b.side === 'in' ? -hand : b.side === 'away' ? hand : b.side || 0;
  const t1 = (zB - p0[2]) / v, v2 = v * (spin ? 0.8 : 0.88), t2 = -zB / v2;
  const ax = b.swing ? dir * mix(b.swing) * 2 / (t1 * t1) * 0.5 : 0, kick = b.spin ? dir * Math.tan(mix(b.spin) * D) * v2 : 0;
  const k = v2 / v, toStumps = x => (x - p0[0] - 0.5 * ax * t1 * t1 - ax * t1 * k * t2 - kick * t2) / (t1 + k * t2), most = 1.5;
  let vx = aim ? (xT - p0[0] - 0.5 * ax * t1 * t1) / t1 : toStumps(xT); // aimed so it ends on that line, or lands where a human bowler put it
  if (aim) vx = clamp(vx, toStumps(-most), toStumps(most)); // never wilder than this
  const vy0 = (R - p0[1] + 0.5 * G * t1 * t1) / t1, down = -(vy0 - G * t1);
  const segs = [{ t: 0, p: p0, v: [vx, vy0, v], ax }];
  let t = t1, p = [p0[0] + vx * t1 + 0.5 * ax * t1 * t1, R, zB], up = down * clamp(0.66 - (v - 16) * 0.006, 0.5, 0.66) * (b.bounce || 1), vel = [(vx + ax * t1) * k + kick, up, v2];
  for (let i = 0; i < 6; i++) { segs.push({ t, p, v: vel, ax: 0 }); const d = 2 * vel[1] / G; p = [p[0] + vel[0] * d, R, p[2] + vel[2] * d]; t += d; vel = [vel[0] * 0.8, vel[1] * 0.5, vel[2] * 0.8]; if (p[2] > keeperZ + 2) break; }
  const pos = time => { let s = segs[0]; for (const x of segs) if (time >= x.t) s = x; const u = Math.max(0, time - s.t); return [s.p[0] + s.v[0] * u + 0.5 * s.ax * u * u, Math.max(R, s.p[1] + s.v[1] * u - 0.5 * G * u * u), s.p[2] + s.v[2] * u]; };
  const when = z => { for (let i = segs.length - 1; i >= 0; i--) if (z >= segs[i].p[2]) return segs[i].t + (z - segs[i].p[2]) / segs[i].v[2]; return 0; };
  const tStumps = when(0), s = pos(tStumps), hitsStumps = Math.abs(s[0]) < 0.15 && s[1] < 0.75, tKeeper = when(keeperZ);
  const turn = b.spin ? Math.atan(Math.abs(kick) / v2) / D : 0, bend = Math.abs(ax) * t1 * t1 / 2;
  return { turn, bend, wide: Math.abs(s[0]) > 0.9, line: s[0], type: key, name: b.name, note: b.note, spin, kmh: Math.round(kmh), bounce: t1, arrive: when(CONTACT_Z), tStumps, tKeeper, keeperZ, end: hitsStumps ? tStumps : tKeeper, pos, zB, hitsStumps };
}

export const lengthName = z => z > -2.2 ? 'Yorker' : z > -4.6 ? 'Full' : z > -7.9 ? 'Good length' : z > -9.8 ? 'Back of a length' : 'Short';
export function lineName(x, hand) { const o = x * hand; return o > 0.9 ? 'Wide of off stump' : o > 0.2 ? 'Outside off stump' : o > 0.06 ? 'Off stump' : o > -0.06 ? 'Middle stump' : o > -0.2 ? 'Leg stump' : 'Down the leg side'; }
export function timingWord(e) { const a = Math.abs(e), side = e < 0 ? 'early' : 'late'; return a <= 20 ? 'Perfect timing' : a <= WINDOW.middle ? `Slightly ${side}` : a <= WINDOW.good ? (e < 0 ? 'Early' : 'Late') : a <= WINDOW.edge ? `Very ${side}` : `Far too ${side}`; }

// Phones and arms differ, so power is measured against the player's own hard swings. speeds: recent peak speeds in m/s.
export function fullSwing(speeds) { const s = speeds.filter(v => v > 4).slice(-12).sort((a, b) => b - a); return s.length < 3 ? 11 : clamp(s[1] * 0.92, 7, 18); }

// How far the ball is from where the bat naturally swings, in metres. Positive = wide on the off side.
export const REACH_EASY = 0.4, REACH_MAX = 0.65, MOVE_MAX = 0.75, MOVE_STEP = 0.15;
export const lineGap = (ballX, stance, hand) => (ballX - stance) * hand - 0.1;

// err: ms, negative = early. hand: +1 right, -1 left. az: degrees, positive = off side, 0 = back past the bowler, 180 = behind.
// height: how high the ball is when it reaches the bat. gap: from lineGap.
export function judge(swing, err, ballKmh, hand, height = 0.7, gap = 0, full = 11) {
  const e = Math.abs(err), wide = Math.abs(gap);
  if (wide > REACH_MAX) return { contact: false, wide: true, err, grade: 'Out of reach' };
  if (e > WINDOW.edge) return { contact: false, err, grade: err < 0 ? 'Too early' : 'Too late' };
  const power = clamp(swing.speed / full, 0, 1.1), cross = swing.lift > 52, soft = power < 0.28, vb = ballKmh / 3.6; // cross = bat near level at impact
  const off = swing.v[0] * hand, fwd = Math.max(0.01, -swing.v[2]), hor = Math.hypot(off, fwd);
  const swingAz = clamp(Math.atan2(off, fwd) / D, -80, 80) * (cross ? 1.25 : 0.8);
  let az = swingAz + err * 0.45 + gap * 35;                                  // late goes to off, early to leg
  let g = e <= WINDOW.middle ? 2 : e <= WINDOW.good ? 1 : 0;
  // a straight bat to a chest-high ball, or a level bat to one at your feet, is a harder shot
  let el = clamp(Math.atan2(swing.v[1], hor) / D * 0.65 - err * 0.05 + 3 + 6.5 * g * clamp((power - 0.6) / 0.4, 0, 1), -8, 48); // a full, clean swing lifts the ball
  const awkward = !soft && ((height > 1.2 && !cross) || (height < 0.3 && cross));
  if (awkward) { g = Math.max(0, g - 1); if (height > 1.2) el = Math.max(el, 24); }
  if (wide > REACH_EASY && !soft) g = Math.max(0, g - 1);   // reaching for it
  const grade = ['Edged', 'Good contact', 'Middled'][g];
  let exit = [0.42, 0.84, 1][g] * (8 + 27 * power + vb * 0.2), name;
  if (soft) { name = 'Defence'; exit = Math.min(exit, 4); el = Math.min(el, 2); }
  else if (!g && awkward) { name = height > 1.2 ? 'Top edge' : 'Bottom edge'; el = height > 1.2 ? 55 : -8; exit = Math.min(Math.max(exit, 12), 17); az += 25; }
  else if (!g && err > 0) { name = 'Outside edge'; az = 172 - (WINDOW.edge - e) / (WINDOW.edge - WINDOW.good) * 45; el = 7; exit = vb * 0.75; } // thinnest edges go to the keeper
  else if (!g) { name = 'Leading edge'; el = 46; exit = Math.min(exit, 16); }
  else if (cross) name = az > 35 ? 'Cut' : az < -30 ? 'Pull' : 'Slog';
  else name = az > 78 ? 'Late cut' : az > 40 ? 'Cover drive' : az > 15 ? 'Off drive' : az >= -15 ? 'Straight drive' : az >= -42 ? 'On drive' : 'Flick';
  if (!soft && g && el > 20) name = 'Lofted ' + name.toLowerCase();
  return { contact: true, power, err, grade, name, az, el, exit: clamp(exit, 1, 46), cross };
}

// Ball flight, 120 steps a second, until it stops or crosses the rope. air = index of the first bounce.
export const DT = 1 / 120;
export function fly(p, v, bounced = false) {
  p = p.slice(); v = v.slice(); const path = [p.slice()]; let air = bounced ? 0 : Infinity, rope = false, roll = false;
  for (let i = 1; i < 120 * 16; i++) {
    if (!roll) {
      v[1] -= G * DT; const drag = 1 - 0.006 * Math.hypot(...v) * DT; v = v.map(x => x * drag); p = p.map((x, k) => x + v[k] * DT);
      if (p[1] < R && v[1] < 0) { p[1] = R; if (air === Infinity) air = i; v[1] *= -0.45; v[0] *= 0.86; v[2] *= 0.86; if (v[1] < 0.5) { roll = true; v[1] = 0; } }
    } else { const sp = Math.hypot(v[0], v[2]); if (sp < 0.4) break; const k = Math.max(0, 1 - 2.9 * DT / sp); v[0] *= k; v[2] *= k; p[0] += v[0] * DT; p[2] += v[2] * DT; }
    path.push(p.slice());
    if (Math.hypot(p[0], p[2] - PITCH_MID) >= BOUNDARY) { rope = true; break; }
  }
  return { path, air: Math.min(air, path.length), rope };
}
export function flight(from, hit, hand) {
  const a = hit.az * D * hand, el = hit.el * D, h = hit.exit * Math.cos(el);
  return fly([from[0], Math.max(0.05, from[1]), from[2]], [h * Math.sin(a), hit.exit * Math.sin(el), -h * Math.cos(a)]);
}
