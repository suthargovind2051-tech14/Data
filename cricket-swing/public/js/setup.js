// Setting up the bat: the screen draws a bat, the player puts theirs on it. Each step teaches the game something:
// how the phone sits in the hands, where the bowler is, and how far this player's arms really move.
import { restHands } from './motion.js';
const len = a => Math.hypot(...a), DOWN = [0, -1, 0];
export const STEPS = [
  { id: 'see', cam: true, title: 'Let the camera see you', text: 'Step back until your whole body is in the small picture, then stand still.' },
  { id: 'point', title: 'Point at the bowler', text: 'Hold the bottom of the phone in both hands, like a bat handle, and point it straight at the laptop screen. Keep still.', blade: [1, 0, 0], off: [0, 0, 0] },
  { id: 'stand', title: 'Stand ready', text: 'Keep the same grip and take your batting stance, top edge of the phone straight down to the floor. Keep still.', blade: DOWN, off: [0, 0, 0] },
  { id: 'off', title: 'Reach to the off side', text: 'Bat still pointing down, move both hands across onto the drawn bat. Keep still.', blade: DOWN, off: [0, .02, .30], axis: 2 },
  { id: 'leg', title: 'Reach to the leg side', text: 'Now move both hands the other way, onto the drawn bat. Keep still.', blade: DOWN, off: [0, .02, -.22], axis: 2 },
  { id: 'up', title: 'Lift the bat', text: 'Bring your hands to the middle and lift the bat straight up onto the drawing.', blade: DOWN, off: [0, .30, 0], axis: 1 },
  { id: 'back', title: 'Back to the start', text: 'Bring the bat back down to where you began. Keep still.', blade: DOWN, off: [0, 0, 0] }
];
export class Setup {
  constructor({ hand, camera }) { this.hand = hand; this.steps = STEPS.filter(s => !s.cam || camera); this.i = 0; this.held = 0; this.since = 0; this.gain = [1, 1, 1]; this.marks = []; this.took = []; this.done = false; this.drift = null; }
  get step() { return this.steps[this.i]; }
  // where the drawn bat goes: hands in the batter's own directions, and which way the blade points
  get goal() { const s = this.step; if (!s?.blade) return null; const r = restHands(s.id === 'point' ? 90 : 0); return { g: r.map((x, i) => x + s.off[i]), blade: s.blade }; }
  // o: { dt, q, blade (batter's directions), off, still, gyro, seen: camera sees the whole body, tracker }. Returns 'step' when one is finished, 'done' at the end
  update(o) {
    const s = this.step, T = o.tracker; if (!s || this.done) return ''; this.since += o.dt; this.hint = ''; let ok = false, need = .8, learn = false;
    if (s.id === 'see') { ok = o.seen; need = 1; }
    else if (s.id === 'stand') { ok = o.blade[1] < -.75 && o.still; if (o.blade[1] >= -.75) this.hint = 'Point the top of the phone at the floor'; }
    else if (s.id === 'point') { const up = o.blade[1], ahead = o.blade[0]; ok = Math.abs(up) < .42 && ahead > .5 && o.still; this.hint = up < -.42 ? 'Lift the end of the bat until it is level' : up > .42 ? 'Lower the end of the bat until it is level' : ahead <= .5 ? 'Turn it towards the screen' : ''; }
    else {
      const d = s.off.map((x, i) => x - o.off[i]), down = o.blade[1] < -.8, far = Math.hypot(d[1], d[2]), a = s.axis; this.far = far;
      if (!down) this.hint = 'Point the bat at the floor'; else if (s.id === 'back') { this.top = Math.max(this.top || 0, far); ok = o.still && (far < .16 || (this.since > 4 && far < Math.min(.4, this.top - .1))); if (!ok) this.hint = this.way(d); } // well short of the start still counts once they have clearly moved and stopped, and is reported as it is
      else { ok = o.still && far < .09; if (far >= .09) this.hint = this.way(d); if (!ok && o.still && this.since > 3 && o.off[a] / s.off[a] > .3 && Math.abs(o.off[3 - a] - s.off[3 - a]) < .2) { ok = learn = true; need = 1.4; this.hint = 'Hold it there'; } } // they are sure it is there, so this is how far their arms count
    }
    this.held = ok ? this.held + o.dt : Math.max(0, this.held - o.dt * 3); this.on = Math.min(1, this.held / need); if (this.held < need) return '';
    // done: remember what this step showed
    if (s.id === 'stand' && !T.straighten(o.q)) { this.held = 0; this.hint = 'Hold the phone with its top edge down'; return ''; }
    if (s.id === 'point') this.ahead = o.q; if (s.id === 'stand' && this.ahead) T.face(this.ahead); // now that the grip is known, the pointing tells exactly where the bowler is
    if (s.axis) { const k = learn ? Math.max(.7, Math.min(1.8, s.off[s.axis] / o.off[s.axis])) : 1; this.took.push([s.axis, k]); const l = this.took.filter(t => t[0] === s.axis); this.gain[s.axis] = T.hands.gain[s.axis] = l.reduce((a, t) => a + t[1], 0) / l.length; this.marks.push(s.off); T.hands.nudge(s.off); }
    if (s.id === 'back') { this.drift = len(o.off.slice(1)); T.hands.nudge([0, 0, 0]); this.gain[0] = T.hands.gain[0] = (this.gain[1] + this.gain[2]) / 2; }
    this.i++; this.held = this.on = this.since = 0; if (this.i >= this.steps.length) { this.done = true; return 'done'; } return 'step';
  }
  way(d) { const side = d[2] * this.hand, a = []; if (Math.abs(side) > .06) a.push(`${Math.round(Math.abs(side) * 100)} cm ${side > 0 ? 'right' : 'left'}`); if (Math.abs(d[1]) > .06) a.push(`${Math.round(Math.abs(d[1]) * 100)} cm ${d[1] > 0 ? 'up' : 'down'}`); return a.length ? 'Move ' + a.join(', ') : ''; }
}
// Two small plans of the space around the player: from behind, and from above. Everywhere the bat has been stays lit
export class Space {
  constructor(canvas) { this.c = canvas; this.trail = []; }
  add(p, feet) { const l = this.trail.at(-1); if (!l || Math.hypot(...p.map((x, i) => x - l[i])) > .015) this.trail.push(p); if (this.trail.length > 900) this.trail.shift(); this.at = p; this.feet = feet; }
  draw(goal, marks, hand) { // points are [right, up, forward] in metres from between the batter's feet
    const c = this.c, g = c.getContext('2d'), W = c.width / 2, H = c.height, S = 118; g.clearRect(0, 0, c.width, H); const paint = (x0, cx, cy, j, name) => {
      const P = p => [x0 + cx + p[0] * S, cy - p[j] * S]; g.save(); g.beginPath(); g.rect(x0, 0, W - 6, H); g.clip(); g.fillStyle = '#0a0f15'; g.fillRect(x0, 0, W - 6, H); g.strokeStyle = '#1d2731'; g.lineWidth = 1; for (let k = -10; k < 11; k++) { g.beginPath(); g.moveTo(x0 + cx + k * S * .2, 0); g.lineTo(x0 + cx + k * S * .2, H); g.moveTo(x0, cy - k * S * .2); g.lineTo(x0 + W, cy - k * S * .2); g.stroke(); }
      g.fillStyle = '#2b3743'; if (j === 1) { g.beginPath(); g.ellipse(x0 + cx, cy - 1.62 * S, 11, 14, 0, 0, 7); g.fill(); g.beginPath(); g.roundRect(x0 + cx - 20, cy - 1.45 * S, 40, 72, 14); g.fill(); g.fillRect(x0 + cx - 15, cy - .86 * S, 12, .86 * S); g.fillRect(x0 + cx + 3, cy - .86 * S, 12, .86 * S); } else { g.beginPath(); g.ellipse(x0 + cx, cy, 22, 13, 0, 0, 7); g.fill(); g.beginPath(); g.arc(x0 + cx, cy - 3, 9, 0, 7); g.fillStyle = '#3a4957'; g.fill(); }
      g.fillStyle = 'rgba(92,225,255,.16)'; for (const p of this.trail) { g.beginPath(); g.arc(...P(p), 9, 0, 7); g.fill(); } for (const m of marks) { g.fillStyle = '#D4FF3A'; g.beginPath(); g.arc(...P(m), 4, 0, 7); g.fill(); }
      if (goal) { g.strokeStyle = '#5CE1FF'; g.lineWidth = 2.5; g.beginPath(); g.arc(...P(goal), 11, 0, 7); g.stroke(); } if (this.at) { g.fillStyle = '#fff'; g.beginPath(); g.arc(...P(this.at), 6, 0, 7); g.fill(); } g.fillStyle = '#9AA7B4'; g.font = '600 13px Inter, system-ui, sans-serif'; g.fillText(name, x0 + 9, 18); g.restore(); };
    paint(0, W / 2 - 3, H - 14, 1, 'From behind'); paint(W + 6, W / 2 - 3, H - 78, 2, 'From above');
  }
}
