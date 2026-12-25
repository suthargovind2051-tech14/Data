// Footwork: where the batter stands, and how they move to the ball. x: left/right, z: metres out of the crease (minus = deep, near the stumps).
// The buttons move the batter, and so does the camera when it is on (cam). Moving the phone moves the bat and the hands, never the feet.
import { MOVE_MAX, DEEP, OUT, DEPTH_STEP, MOVE_STEP } from './play.js';
const clamp = (x, a, b) => Math.max(a, Math.min(b, x)), ease = (dt, k) => 1 - Math.exp(-dt * k);
export const toWorld = (g, f, hand) => [f.x - .28 * hand + g[2] * hand, g[1], -.82 - f.z - g[0]];
export class Feet {
  constructor() { this.base = { x: 0, z: 0 }; this.cam = { x: 0, z: 0 }; this.reset(); this.x = this.z = 0; }
  reset() { this.own = { x: 0, z: 0 }; this.s = this.bk = 0; this.want = null; this.v = [0, 0]; }
  get label() { const { x, z } = this.base, a = x ? `${Math.round(Math.abs(x) * 100)} cm ${x < 0 ? 'left' : 'right'}` : '', b = z > .01 ? `${Math.round(z * 100)} cm forward` : z < -.01 ? `${Math.round(-z * 100)} cm deep` : ''; return [a, b].filter(Boolean).join(', ') || 'Centre'; }
  side(dir) { this.base.x = clamp(Math.round((this.base.x + dir * MOVE_STEP) * 100) / 100, -MOVE_MAX, MOVE_MAX); }
  depth(dir, live) { // during a ball this is a quick step just for that ball; before it, it is where you take guard
    if (live) { this.own.z = clamp(this.own.z + dir * .42, DEEP - this.base.z, OUT - this.base.z); this.want = dir > 0 ? 'fwd' : 'back'; } else this.base.z = clamp(Math.round((this.base.z + dir * DEPTH_STEP) * 100) / 100, DEEP, 1.2);
  }
  // o: { phase: free|guard|run|live|after, d, hands: Hands, calm: the bat isn't being swung }
  update(dt, o) {
    const { phase, d, hands } = o;
    if (phase === 'guard') { const k = ease(dt, 4); this.own.x -= this.own.x * k; this.own.z -= this.own.z * k; this.want = null; if (o.calm) hands?.settle(ease(dt, .3)); } // back to where you took guard; the bat is only eased very slowly, so it stays where the phone holds it
    const quick = phase === 'live' ? 3.8 : 1.9, go = (at, to, i) => { const want = clamp((to - at) * 9, -quick, quick); this.v[i] += (want - this.v[i]) * ease(dt, 14); return at + this.v[i] * dt; }, n = Math.ceil(dt / .017), whole = dt; dt /= n; // small steps, so slow computers don't overshoot
    for (let i = 0; i < n; i++) { this.x = go(this.x, clamp(this.base.x + this.own.x + this.cam.x, -MOVE_MAX, MOVE_MAX), 0); this.z = go(this.z, clamp(this.base.z + this.own.z + this.cam.z, DEEP, OUT), 1); } dt = whole;
    let s = 0, bk = 0; if (d && (phase === 'live' || phase === 'after')) { if (this.want) { s = this.want === 'fwd' ? 1 : 0; bk = 1 - s; } }
    const k = ease(dt, phase === 'live' ? 9 : 4); this.s += (s - this.s) * k; this.bk += (bk - this.bk) * k;
  }
  // the step to the ball carries the hands with it
  carry(g) { return [g[0] + .38 * this.s - .15 * this.bk, g[1] + .03 * this.s + .05 * this.bk, g[2]]; }
}
