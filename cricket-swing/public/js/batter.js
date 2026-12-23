// The batter: a full player whose hands hold the bat exactly where the phone points it. The phone is the handle, so
// the blade turns about the hands, and the body follows the bat: backlift, step, contact, follow-through.
import { cloth, simplify } from './players.js';
const T = window.THREE, H = window.Human3D, { smooth, clamp } = H, V = (x, y, z) => new T.Vector3(x, y, z);
// Rig space: the batter faces +z (their off side) and the bowler is along +x. Left-handers are a mirror image.
// a: how far round the bat is, in degrees: 0 toe down, minus = backlift, plus = through towards the bowler.
const ARC = [[-200, [-.16, 1.22, .20]], [-130, [-.20, 1.14, .27]], [-80, [-.14, 1.02, .31]], [-35, [-.04, .90, .35]], [0, [.06, .84, .37]], [50, [.24, .92, .40]], [100, [.34, 1.14, .38]], [150, [.30, 1.36, .28]], [200, [.18, 1.44, .18]]];
const at = a => { let i = 0; while (i < ARC.length - 2 && a > ARC[i + 1][0]) i++; const [p, u] = ARC[i], [q, w] = ARC[i + 1], k = smooth((a - p) / (q - p)); return u.map((x, j) => x + (w[j] - x) * k); };
const mix = (a, b, k) => a.map((x, i) => x + (b[i] - x) * k);

export class Batter {
  constructor(scene, A) {
    const m = A.mats, env = m.pads.envMap, std = (c, r, o = {}) => new T.MeshStandardMaterial({ color: c, roughness: r, envMap: env, envMapIntensity: .8, ...o });
    const kit = (key, code, k = 1.35) => cloth(key, { plain: true, color: new T.Color(k, k, k) }, code), white = kit('padsB', 'diffuseColor.rgb = vec3(.84,.80,.76) * diffuse;', 2.1);
    const mats = { skin: m.skin[1], pads: white, straps: white, gloves: white, shoes: m.shoes, helmet: std(0x0c2f6b, .4, { side: T.DoubleSide }), grille: std(0x9aa3ad, .35, { metalness: .8 }), blade: std(0xe3c68f, .5), handle: std(0x1b2a4a, .8),
      shirt: kit('shirtB', 'if (r.y < 1.046 && ax < .23) discard; vec3 c = vec3(.030,.165,.60); float side = smoothstep(.004,-.004, ax < .235 ? .150 - ax + .30 * max(0., abs(r.z - .02) - .055) : 1.); c = mix(c, vec3(.016,.09,.34), side * smoothstep(1.36,1.33,r.y)); diffuseColor.rgb = diffuse * c * (.93 + .10 * vn(r.xy * 500.));'),
      trousers: kit('trousersB', 'diffuseColor.rgb = diffuse * vec3(.022,.115,.42) * (.92 + .12 * vn(r.xy * 500.));') };
    // lighter copies of the detailed parts: at this distance they look the same and draw much faster
    const geo = { ...A.geo }; for (const [n, c] of Object.entries({ skin: .011, shirt: .017, trousers: .019, pads: .017, straps: .012, gloves: .010, shoes: .012, helmet: .009, grille: .004 })) geo[n] = simplify(A.geo[n], c);
    this.rig = new H.Rig({ ...A, geo }, { parts: ['skin', 'shirt', 'trousers', 'shoes', 'pads', 'straps', 'gloves', 'helmet', 'grille'], mats, bat: true }); this.root = this.rig.root; this.root.rotation.order = 'YXZ'; scene.add(this.root);
    for (const x of Object.values(this.rig.mesh)) { x.receiveShadow = false; x.castShadow = ['shirt', 'trousers', 'pads', 'helmet'].includes(Object.keys(this.rig.mesh).find(k => this.rig.mesh[k] === x)); }
    const c = document.createElement('canvas'); c.width = c.height = 64; const g = c.getContext('2d'), k = g.createRadialGradient(32, 32, 2, 32, 32, 32); k.addColorStop(0, 'rgba(0,0,0,.45)'); k.addColorStop(1, 'rgba(0,0,0,0)'); g.fillStyle = k; g.fillRect(0, 0, 64, 64);
    this.sh = new T.Mesh(new T.PlaneGeometry(1.2, 1.2).rotateX(-Math.PI / 2), new T.MeshBasicMaterial({ map: new T.CanvasTexture(c), transparent: true, depthWrite: false })); this.sh.position.y = .016; scene.add(this.sh);
    this.a = 0; this.step = 0; this.g = [0, .84, .37]; this.reach = 0; this.grip = { l: [3.5, .85], r: [.35, .8] }; this.t = 0; this.trail = []; this.M = new T.Matrix4();
  }
  set visible(v) { this.root.visible = this.sh.visible = v; }
  get visible() { return this.root.visible; }
  // o: { hand, shift, blade, face, ball: [x,y,z], play: true while a ball is on its way or being hit, gap: metres to reach, cut: jump straight to the pose }
  update(dt, o) {
    const h = o.hand, r = this.root; this.t += dt; r.position.set(o.shift - .28 * h, 0, -.82); r.rotation.set(0, h * Math.PI / 2, 0); r.scale.set(h, 1, 1); r.updateMatrixWorld(true);
    // world -> rig: bowler (-z) is +x, off side (x * hand) is +z
    const loc = v => [-v[2], v[1], v[0] * h], b = loc(o.blade), f = loc(o.face), k = x => o.cut ? 1 : 1 - Math.exp(-dt * x);
    let a = Math.atan2(b[0], -b[1]) * 180 / Math.PI; const flat = Math.hypot(b[0], b[1]) < .35; if (flat) a = this.a; else if (Math.abs(a) > 60) { const alt = a > 0 ? a - 360 : a + 360; if (Math.abs(alt - this.a) < Math.abs(a - this.a) && Math.abs(alt) < 215) a = alt; } // keep a big backlift on its own side
    const quick = (a - this.a) / Math.max(dt, .004); this.a = a; if (o.play && a > -70 && quick > 220) this.going = this.t; const on = o.step ?? (this.t - (this.going ?? -9) < (o.play ? 1.3 : .5) ? 1 : 0); this.step += (on - this.step) * k(on ? 16 : 4);
    this.reach += ((o.play ? clamp(o.gap || 0, -.25, .4) : 0) - this.reach) * k(9);
    const s = smooth(this.step), th = smooth(a / 130), back = smooth(-a / 90), g0 = at(a); g0[0] += .40 * s * (1 - back * .8); g0[1] += .04 * s; g0[2] += .10 * b[2] + this.reach; this.g = mix(this.g, g0, k(22));
    const pose = {
      pel: mix([-.02 - .04 * back, .885, -.05], [.27, .815, .0], s), pr: mix([.10 - .05 * back, .30, 0], [.28 + .30 * th, .31, 0], s), ch: mix([.18 - .12 * back + .35 * th, .52 - .06 * back, 0], [.34 + .46 * th - .2 * back, .58 - .24 * th, -.06], s),
      fl: mix([.20, .02, .18, 0, 0], [.62, .07 + this.reach * .5, .72, 0, .10 * Math.sin(Math.PI * this.step) * (on ? 1 : .5)], s), fr: mix([-.20, 0, -.05, 0, 0], [-.18, 0, .12, .5 + .2 * th, 0], s),
      el: mix([.75, -.1 + .1 * back, .4], [.8, .35 - .4 * th, .15], Math.max(s, th)), er: mix([-.8, -.5, .1], [-.3 + .4 * th, -.8, .1 + .4 * th], Math.max(s, th))
    };
    pose.pel[1] += Math.sin(this.t * 2.2) * .003 * (1 - s); if (o.ball) pose.look = r.worldToLocal(V(...o.ball));
    const y = V(-b[0], -b[1], -b[2]).normalize(), z = V(...f); z.addScaledVector(y, -z.dot(y)).normalize(); pose.bq = new T.Quaternion().setFromRotationMatrix(this.M.makeBasis(y.clone().cross(z), y, z)); pose.g = this.g;
    // let the hands turn on the handle to wherever the wrists are most comfortable: try a little each way, keep the best
    const G = this.grip, d = this.rig.dbg, cost = q => Math.max(0, d['wrist_' + q] - .3) ** 2 + .1 * Math.abs(d['twist_' + q]), base = {}, best = {}, turns = o.cut || !this.set ? [.5, 1, 1.5, 2, 2.5, 3.14, -.5, -1, -1.5, -2, -2.5] : [.22, -.22]; this.set = true;
    pose.hands = { l: [...G.l, 0], r: [...G.r, 0] }; this.rig.solve(pose); for (const q of 'lr') best[q] = [cost(q) - .02, G[q][0]];
    for (const t of turns) { pose.hands = { l: [G.l[0] + t, G.l[1], 0], r: [G.r[0] + t, G.r[1], 0] }; this.rig.solve(pose); for (const q of 'lr') { const c = cost(q); if (c < best[q][0]) best[q] = [c, G[q][0] + t]; } }
    for (const q of 'lr') G[q][0] = best[q][1]; pose.hands = { l: [...G.l, 0], r: [...G.r, 0] }; this.rig.solve(pose);
    this.sh.position.x = r.position.x; this.sh.position.z = r.position.z - pose.pel[0];
    const bat = this.rig.bat, q = d => r.localToWorld(V(0, -d, 0).applyQuaternion(bat.quaternion).add(bat.position)).toArray(); this.trail.push([this.t, q(.42), q(.74)]); while (this.trail[0][0] < this.t - .32) this.trail.shift(); this.sweet = q(.55);
  }
}
