// The other people in the middle: the batter's partner at the bowler's end, and the umpire with his signals.
import { merge, simplify, gait, blend, STAND, PAINT } from './players.js';
const T = window.THREE, H = window.Human3D, PI = Math.PI, { smooth } = H, V = (x, y, z) => new T.Vector3(x, y, z);
const BLUE = { ...PAINT, shirt: (x, y) => y < 1.33 && Math.abs(x) > .15 && Math.abs(x) < .235 ? [.016, .09, .34] : [.030, .165, .60], trousers: () => [.022, .115, .42], gloves: () => [.8, .8, .78] };
const UMP = { ...PAINT, shirt: () => [.78, .79, .80], trousers: () => [.012, .013, .016], cap: () => [.75, .75, .74], shoes: () => [.01, .01, .012] };
const LEAN = { ...STAND, pel: [0, .90, -.04], ch: [.1, .30, 0], fl: [.17, .16, .2, 0, 0], fr: [-.15, -.10, -.3, 0, 0], ar: [-.28, -.93, .28, .97, 0] };
const POSES = { out: { ...STAND, ar: [-.10, .97, .22, .97, 0], er: [-.9, 0, .2] }, six: { ...STAND, al: [.22, .97, .1, .98, 0], ar: [-.22, .97, .1, .98, 0], el: [.9, 0, .2], er: [-.9, 0, .2] }, four: { ...STAND, ar: [-.4, .05, .92, .95, 0], er: [-.6, -.7, -.1] }, watch: { ...STAND, pel: [0, .86, -.10], pr: [0, .20, 0], ch: [0, .50, 0], al: [.05, -.80, .45, .75, 0], ar: [-.05, -.80, .45, .75, 0], fl: [.17, .03, .25, 0, 0], fr: [-.17, 0, -.25, 0, 0] } };
export class Mates {
  constructor(scene, A) {
    this.t = 0; this.hand = 1; const c = document.createElement('canvas'); c.width = c.height = 64; const g = c.getContext('2d'), k = g.createRadialGradient(32, 32, 2, 32, 32, 32); k.addColorStop(0, 'rgba(0,0,0,.42)'); k.addColorStop(1, 'rgba(0,0,0,0)'); g.fillStyle = k; g.fillRect(0, 0, 64, 64);
    const blob = new T.MeshBasicMaterial({ map: new T.CanvasTexture(c), transparent: true, depthWrite: false }), disc = new T.PlaneGeometry(1.15, 1.15).rotateX(-PI / 2), mats = { skin: A.mats.skin[1] };
    const lo = { ...A.lo }; for (const n of ['skin', 'shirt', 'trousers', 'pads', 'gloves', 'shoes', 'helmet', 'cap', 'hands']) lo[n] = simplify(A.geo[n], /gloves|hands/.test(n) ? .018 : .029);
    const make = (parts, paint, tone) => { const rig = new H.Rig(A, { parts: [], mats }), m = new T.SkinnedMesh(merge(lo, parts, tone, paint), A.far), sh = new T.Mesh(disc, blob); m.bind(rig.skel, new T.Matrix4()); m.frustumCulled = false; rig.root.add(m); scene.add(rig.root, sh); return { rig, sh, cur: { ...STAND }, ph: 0, hand: V(0, 0, 0) }; };
    this.mate = make(['skin', 'gloves', 'shirt', 'trousers', 'shoes', 'pads', 'straps', 'helmet'], BLUE, [.31, .11, .05]); this.ump = make(['skin', 'hands', 'shirt', 'trousers', 'shoes', 'cap'], UMP, [.46, .235, .15]);
    const bat = this.bat = new T.Group(); bat.add(new T.Mesh(A.geo.blade, new T.MeshLambertMaterial({ color: 0xd8b878 })), new T.Mesh(A.geo.handle, new T.MeshLambertMaterial({ color: 0x1b2a4a }))); this.mate.rig.root.add(bat);
  }
  signal(kind) { this.sign = kind; this.since = this.t; }
  put(m, x, z, yaw, pose, look, dt, rate = 9) {
    const r = m.rig.root; r.position.set(x, 0, z); r.quaternion.setFromEuler(new T.Euler(0, yaw, 0)); r.updateMatrixWorld(true); m.cur = blend(m.cur, pose, 1 - Math.exp(-dt * rate)); const p = { ...m.cur }; if (look) p.look = r.worldToLocal(V(...look)); m.rig.solve(p); m.sh.position.set(x, .015, z);
  }
  holdBat(tilt) { const m = this.mate; m.rig.ballInHand(m.hand); this.bat.position.copy(m.hand); this.bat.quaternion.setFromEuler(new T.Euler(tilt, 0, -.1)); }
  update(dt, c, replay) {
    this.t += dt; const h = this.hand, ball = c.ball || [0, 1, 0], up = c.mode === 'live' || c.mode === 'field' ? 1 : c.mode === 'run' ? .25 : 0; this.up = (this.up || 0) + (up - (this.up || 0)) * (1 - Math.exp(-dt * 2.5));
    const mz = -19.0 + 1.5 * this.up; this.put(this.mate, -1.15, mz, .12, this.up > .15 && this.up < .85 && c.mode !== 'stand' ? gait(this.t * 7, 1.6) : LEAN, ball, dt); this.holdBat(-.42);
    const s = this.sign && this.t - this.since < 3.6 && !replay ? this.sign : '', far = c.mode === 'run' || c.mode === 'live'; let pose = POSES[s] || (far ? POSES.watch : STAND); if (s === 'four') { const w = Math.sin(this.t * 6) * .8; pose = { ...pose, ar: [w * .8 - .1, .05, .9, .95, 0] }; }
    this.put(this.ump, -.42, -22.0, 0, pose, ball, dt, 7);
  }
  run(r, side) { const m = this.mate, z = r.back ? -1.3 - r.into : -18.9 + r.into; m.ph += r.v / 60 / (.95 + .09 * r.v) * PI; const pose = gait(this.t * r.v * 2, r.v); this.put(m, -side, z, r.back ? PI : 0, pose, null, 1, 9); this.holdBat(-1.0); }
}
