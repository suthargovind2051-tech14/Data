// The batter: a full player whose hands hold the bat exactly where the phone points it. The phone is the handle, so
// the blade turns about the hands, and the body follows the bat: backlift, step, contact, follow-through.
import { cloth, simplify, shade } from './players.js';
const T = window.THREE, H = window.Human3D, { smooth, clamp } = H, V = (x, y, z) => new T.Vector3(x, y, z);
import { restHands, BatAngle } from './motion.js';
import { gait, STAND, blend } from './players.js';
// Rig space: the batter faces +z (their off side) and the bowler is along +x. Left-handers are a mirror image.
const mix = (a, b, k) => a.map((x, i) => x + (b[i] - x) * k), PI = Math.PI;

class Foot { // stays planted where it is until the body needs it somewhere else, then steps there
  constructor() { this.p = null; this.t = 1; }
  update(dt, to, yaw, o) { // to: world [x, z]. o: { cut, busy: the other foot is in the air, quick, vel }
    if (!this.p || o.cut) { this.p = to.slice(); this.yaw = yaw; this.t = 1; return; }
    if (this.t >= 1) { const d = Math.hypot(to[0] - this.p[0], to[1] - this.p[1]); if (d > (o.quick ? .05 : .085) && !o.busy) { this.from = this.p.slice(); this.yf = this.yaw; this.t = 0; this.len = d; this.T = o.quick ? .15 + Math.min(.13, d * .16) : .3; } else { this.yaw += (yaw - this.yaw) * (1 - Math.exp(-dt * 9)); return; } }
    this.t = Math.min(1, this.t + dt / this.T); const k = smooth(this.t), lead = o.vel.map(v => v * this.T * .5 * (1 - this.t)); this.p = this.from.map((x, i) => x + (to[i] + lead[i] - x) * k); this.yaw = this.yf + (yaw - this.yf) * k;
  }
  get lift() { return this.t < 1 ? Math.sin(PI * this.t) * Math.min(.16, .035 + .13 * this.len) : 0; }
}

export class Batter {
  constructor(scene, A) {
    const m = A.mats, env = m.pads.envMap, std = (c, r, o = {}) => new T.MeshStandardMaterial({ color: c, roughness: r, envMap: env, envMapIntensity: .8, ...o });
    // artwork: the number on the back, and the bat's stickers, grain and toe guard
    const art = (w, h, f) => { const c = document.createElement('canvas'); c.width = w; c.height = h; f(c.getContext('2d'), w, h); const t = new T.CanvasTexture(c); t.encoding = T.sRGBEncoding; t.anisotropy = 8; return t; }, type = (g, z, k = 800) => { g.font = `${k} ${z}px "Barlow Condensed", sans-serif`; g.textAlign = 'center'; g.textBaseline = 'middle'; };
    const print = art(256, 256, (g, w) => { g.fillStyle = '#fff'; type(g, 46); g.fillText('SWING', w / 2, 34); type(g, 210); g.fillText('10', w / 2, 158); });
    const wood = art(512, 1024, (g, w, h) => { for (const o of [0, 256]) { g.fillStyle = '#e9cf9f'; g.fillRect(o, 0, 256, h); for (let i = 0; i < 13; i++) { const x = o + 8 + i * 20 + Math.random() * 4; g.strokeStyle = `rgba(158,112,62,${.16 + Math.random() * .2})`; g.lineWidth = 2.5; g.beginPath(); g.moveTo(x, 0); g.lineTo(x + 3, h); g.stroke(); } g.fillStyle = '#20262e'; g.fillRect(o, h - 26, 256, 26); }
      g.fillStyle = '#0a1f52'; g.beginPath(); g.moveTo(0, 60); g.lineTo(256, 60); g.lineTo(256, 400); g.lineTo(128, 470); g.lineTo(0, 400); g.fill(); g.strokeStyle = '#d4ff3a'; g.lineWidth = 12; g.beginPath(); g.moveTo(0, 418); g.lineTo(128, 488); g.lineTo(256, 418); g.stroke(); g.save(); g.translate(128, 230); g.rotate(-Math.PI / 2); g.fillStyle = '#d4ff3a'; type(g, 128); g.fillText('SWING', 0, 8, 300); g.restore();
      for (let i = 0; i < 14; i++) { const x = 60 + Math.random() * 136, y = 620 + Math.random() * 260, k = g.createRadialGradient(x, y, 2, x, y, 26); k.addColorStop(0, 'rgba(140,96,60,.16)'); k.addColorStop(1, 'rgba(140,96,60,0)'); g.fillStyle = k; g.fillRect(x - 26, y - 26, 52, 52); } // marks where it has met the ball
      g.fillStyle = '#d4ff3a'; g.fillRect(256, 250, 256, 150); g.fillStyle = '#0a1f52'; g.fillRect(256, 240, 256, 10); g.fillRect(256, 400, 256, 10); type(g, 96); g.fillText('SWING', 384, 330, 220); });
    const uni = this.uni = { uSide: { value: 1 } }, FOLD = 'vec3 q = vRest; float aa = atan(q.x, q.z - .01); float tw = smoothstep(1.30, 1.08, q.y); float hh = mix(crease(vec2(aa * 2.6 + q.y * 3.5, q.y * 7. + aa * 1.3)) * (.45 + .55 * tw), crease(vec2(q.y * 13. + q.x * 9., q.z * 9.)), step(.215, abs(q.x))); normal = bump(normal, hh * .0075, 1.);';
    const LEGS = 'vec3 q = vRest; float sx = q.x < 0. ? -1. : 1.; float aa = atan(q.x - sx * .16, q.z); float hh = crease(vec2(aa * 1.4 + q.y * 2., q.y * 6. + aa * .8)) * .55 + exp(-pow((q.y - .56) / .10, 2.)) * crease(vec2(aa * 1.6 + 3., q.y * 21. + aa)); normal = bump(normal, hh * .0072, 1.);';
    const kit = (key, code, k = 1.35, o = {}, n) => cloth(key, { plain: true, color: new T.Color(k, k, k), ...o }, code, n), W = 'vec3(.84,.80,.76)', NAVY = 'vec3(.010,.030,.13)', VOLT = 'vec3(.62,.95,.05)';
    const pads = kit('padsB2', `vec3 c = ${W} * (.9 + .1 * vn(r.xy * 260.)); c = mix(c, ${NAVY} * 1.4, smoothstep(.004,.002, abs(r.y - .492)) + smoothstep(.004,.002, abs(r.y - .575)) + smoothstep(.681,.684, r.y)); diffuseColor.rgb = c * diffuse;`, 2.0), strap = kit('strapB', `diffuseColor.rgb = ${NAVY} * diffuse;`, 1.6), gloves = kit('glovesB', `vec3 c = mix(${W}, ${NAVY} * 1.5, smoothstep(.462,.458, ax) + .9 * smoothstep(.0035,.0015, abs(ax - .535))); diffuseColor.rgb = c * diffuse;`, 2.0);
    const mats = { skin: cloth('skinB', { map: m.skin[1].map, color: m.skin[1].color, roughness: .52, side: T.FrontSide, envMap: env }, ''), pads, straps: strap, gloves, shoes: m.shoes, grille: std(0xb4bcc4, .3, { metalness: .85 }),
      helmet: cloth('helmetB', { roughness: .3, envMap: env, envMapIntensity: .55 }, `vec3 c = vec3(.006,.022,.12); c = mix(c, ${VOLT}, smoothstep(.0165,.0155, ax) * smoothstep(.010,.011, ax) * step(1.79, r.y)); c = mix(c, vec3(.8), smoothstep(.019,.018, length(r.xy - vec2(0., 1.812))) * step(.10, r.z)); diffuseColor.rgb = c;`),
      blade: cloth('bladeB', { even: true, roughness: .42, envMap: env, envMapIntensity: .5, map: wood, uni }, 'float back = step(r.z, -.004); vec2 bu = vec2(.25 + (back > .5 ? -1. : 1.) * uSide * r.x / .108 * .49 + back * .5, (r.y + .668) / .553); diffuseColor.rgb = texture2D(map, bu).rgb;'),
      handle: cloth('handleB', { even: true, roughness: .7 }, `diffuseColor.rgb = mix(${NAVY} * 1.2, ${VOLT}, smoothstep(.42,.5, abs(fract(r.y * 17. + atan(r.x, r.z) / 6.2832) - .5)));`),
      shirt: kit('shirtB2', `if (r.y < 1.046 && ax < .23) discard; vec3 c = vec3(.016,.105,.47); float side = smoothstep(.004,-.004, ax < .235 ? .150 - ax + .30 * max(0., abs(r.z - .02) - .055) : 1.); c = mix(c, ${NAVY}, side * smoothstep(1.36,1.33,r.y)); float u = dot(vec3(ax,r.y,r.z) - vec3(.184,1.496,.019), vec3(.662,-.749,.014)); c = mix(c, ${VOLT}, step(.18,ax) * step(1.13, r.y) * smoothstep(.176,.179,u)); c = mix(c, ${VOLT}, smoothstep(.0055,.004, abs(r.y - 1.50 + ax * .35 + .02)) * step(.10, ax) * step(ax, .235));
        if (r.z < .02 && ax < .15 && r.y > 1.14 && r.y < 1.46) { vec4 t = texture2D(map, vec2(.5 - uSide * r.x / .30, (r.y - 1.14) / .32)); c = mix(c, vec3(.86), t.a); } if (r.z > .05) { c = mix(c, ${VOLT}, smoothstep(.012,.0105, length(r.xy - vec2(uSide * .075, 1.40))) * step(1.3, r.y)); } diffuseColor.rgb = diffuse * c * (.90 + .14 * vn(r.xy * 500.));`, 1.35, { map: print, uni }, FOLD),
      trousers: kit('trousersB2', `vec3 c = vec3(.012,.075,.34); float cx = r.y > .53 ? mix(.158,.124,(r.y - .53) / .46) : mix(.211,.158,(r.y - .08) / .45); c = mix(c, ${VOLT}, step(cx + .02, ax) * step(r.y, .90) * smoothstep(.013,.011, abs(r.z - .005 - .03 * smoothstep(.2,.9,r.y)))); diffuseColor.rgb = diffuse * c * (.90 + .14 * vn(r.xy * 500.));`, 1.35, {}, LEGS) };
    // lighter copies of the detailed parts: at this distance they look the same and draw much faster
    const geo = { ...A.geo }; for (const [n, c] of Object.entries({ skin: .011, shirt: .017, trousers: .019, pads: .017, straps: .012, gloves: .010, shoes: .012, grille: .004 })) geo[n] = simplify(A.geo[n], c);
    this.rig = new H.Rig({ ...A, geo }, { parts: ['skin', 'shirt', 'trousers', 'shoes', 'pads', 'straps', 'gloves', 'helmet', 'grille'], mats, bat: true }); this.root = this.rig.root; this.root.rotation.order = 'YXZ'; scene.add(this.root);
    for (const x of this.rig.bat.children) x.receiveShadow = false; for (const x of Object.values(this.rig.mesh)) { x.receiveShadow = false; x.castShadow = ['shirt', 'trousers', 'pads', 'helmet'].includes(Object.keys(this.rig.mesh).find(k => this.rig.mesh[k] === x)); }
    const s4 = shade(.45, .13); this.sh = new T.Mesh(s4.disc, s4.blob); this.sh.position.y = .016; scene.add(this.sh);
    this.ang = new BatAngle(); this.lean = [0, 0, 0]; this.x = this.sw = this.push = 0; this.foot = { l: new Foot(), r: new Foot() }; this.grip = { l: [3.5, .85], r: [.35, .8] }; this.t = 0; this.trail = []; this.M = new T.Matrix4();
  }
  set visible(v) { this.root.visible = this.sh.visible = v; }
  set headless(v) { for (const n of ['skin', 'helmet', 'grille', 'shirt', 'trousers', 'pads', 'straps', 'shoes']) this.rig.mesh[n].visible = !v; } // through the batter's own eyes: just the gloves and bat
  get visible() { return this.root.visible; }
  // o: { hand, feet: Feet, g: hands in the batter's own directions, dev: how far that is from a normal hold, blade, face, ball, play: a ball is on its way or being hit, shot: what was hit, cut: jump straight to the pose }
  update(dt, o) {
    const h = o.hand, r = this.root, F = o.feet, k = x => o.cut ? 1 : 1 - Math.exp(-dt * x); this.t += dt; if (this.hand && h !== this.hand) o.cut = true; this.hand = h; this.uni.uSide.value = h;
    const rx = F.x - .28 * h, rz = -.82 - F.z, vel = this.at && !o.cut ? [(rx - this.at[0]) / Math.max(dt, .001), (rz - this.at[1]) / Math.max(dt, .001)] : [0, 0]; this.at = [rx, rz];
    r.position.set(rx, 0, rz); r.rotation.set(0, h * PI / 2, 0); r.scale.set(h, 1, 1); r.updateMatrixWorld(true);
    // world -> rig: bowler (-z) is +x, off side (x * hand) is +z
    const loc = v => [-v[2], v[1], v[0] * h], b = loc(o.blade), f = loc(o.face), a = this.ang.push(b), g = o.g, d = o.dev || [0, 0, 0];
    // what kind of shot is this turning into? A level bat swung across the line is a pull, cut or sweep; everything else is played straight
    const was = this.pb || b, fast = Math.hypot(b[0] - was[0], b[1] - was[1], b[2] - was[2]) / Math.max(dt, .004); this.pb = b; this.push += ((fast > 5 ? 1 : 0) - this.push) * k(fast > 5 ? 14 : 2.2);
    const name = o.shot || '', level = smooth((.72 - Math.abs(b[1])) / .3), crossing = o.play ? level * this.push * (Math.abs(b[2]) > .45 || this.x > .3 ? 1 : 0) : 0, isX = /pull|hook|cut|slog|sweep/i.test(name) ? 1 : name ? 0 : crossing;
    this.x += (isX - this.x) * k(isX > this.x ? 13 : 5); 
    const round = Math.atan2(b[0], b[2]), turn = smooth((round + .5) / 2.7), off = /cut|cover|square|late/i.test(name) ? 1 : 0; this.sw += ((level > .3 || this.x > .3 ? turn * (1 - .75 * off) : 0) - this.sw) * k(13);
    const s = smooth(F.s) * (1 - .5 * this.x), bk = smooth(F.bk), th = smooth(a / 130) * (1 - this.x), back = smooth(-a / 90), X = this.x, sw = this.sw * X, loft = /loft|slog/i.test(name) ? 1 : 0;
    // body: guard -> stride or back-foot press -> level-bat turn -> sweep, then lean towards wherever the hands really are
    let pel = mix([-.02 - .04 * back, .885, -.05], [.27, .80, .0], s), pr = mix([.10 - .05 * back, .30, 0], [.28 + .30 * th, .31, 0], s), ch = mix([.18 - .12 * back + .35 * th, .52 - .06 * back, 0], [.34 + .46 * th - .2 * back, .58 - .24 * th, -.06], s);
    pel = mix(pel, [-.17 + .12 * th, .90, -.05], bk); ch = mix(ch, [.12 + .45 * th - .1 * back, .40 - .1 * th, .05], bk * .8); pr = mix(pr, [.12 + .3 * th, .22, 0], bk * .7);
    pr = mix(pr, [-.12 + 1.25 * sw, .20, 0], X); ch = mix(ch, [-.30 + 1.9 * sw, .34 - .12 * sw, .10 * (1 - sw)], X); pel = mix(pel, [mix([.02], [-.12], bk)[0] + .05 * sw, .86, -.08], X);
    ch[2] += .14 * loft * th; ch[1] -= .12 * loft * th; pel[1] += .03 * loft * th;
    const L = this.lean; pel[0] += clamp(L[0], -.09, .09); pel[2] += clamp(L[2], -.09, .09); pel[1] += clamp(.2 * d[1] + L[1], -.13, .04); ch[1] += clamp(.7 * d[2] + 1.2 * L[2] - .5 * d[1], -.4, .6); ch[0] += clamp(.35 * d[0], -.2, .25); // the feet and hips stay put; the arms and shoulders do the reaching
    pel[1] += Math.sin(this.t * 2.2) * .003 * (1 - s) + (o.play && !this.push ? .008 * Math.abs(Math.sin(this.t * 5)) * (1 - s) : 0);
    // feet, planted on the ground
    const line = clamp(d[2], -.3, .4), want = { l: mix(mix(mix([.21, .02, .18], [.63, .08 + line * .6, .72], s), [-.02, .05, .30], bk), [.21, .02, .55 + .7 * sw], X * (1 - .4 * bk)), r: mix(mix(mix([-.21, 0, -.05], [-.18, 0, .12], s), [-.47, .10, .12], bk), [-.21, 0, .1 + .9 * sw], X * (1 - .6 * bk)) };
    const world = p => [rx + p[1] * h, rz - p[0]], quick = !!o.play, Q = this.foot, first = F.bk > .4 ? ['r', 'l'] : ['l', 'r']; for (const q of first) Q[q].update(dt, world(want[q]), want[q][2], { cut: o.cut, busy: Q[q === 'l' ? 'r' : 'l'].t < .72, quick, vel });
    const foot = (q, heel) => { const p = Q[q].p; return [-(p[1] - rz), (p[0] - rx) * h, Q[q].yaw, Math.max(heel, Q[q].t < 1 ? .35 * Math.sin(PI * Q[q].t) : 0), Q[q].lift]; };
    const pose = { pel, pr, ch, fl: foot('l', .35 * bk * th + .25 * sw * bk), fr: foot('r', Math.max(s * (.42 + .35 * th), .75 * sw * (1 - bk) * X)),
      el: mix([.75, -.1 + .1 * back, .4], [.8, .35 - .4 * th, .15], Math.max(s, th, X)), er: mix([-.8, -.5, .1], [-.3 + .4 * th, -.8, .1 + .4 * th], Math.max(s, th, X * .8)) };
    if (o.ball) pose.look = r.worldToLocal(V(...o.ball));
    const y = V(-b[0], -b[1], -b[2]).normalize(), z = V(...f); z.addScaledVector(y, -z.dot(y)).normalize(); pose.bq = new T.Quaternion().setFromRotationMatrix(this.M.makeBasis(y.clone().cross(z), y, z)); pose.g = g;
    // let the hands turn on the handle to wherever the wrists are most comfortable: try a little each way, keep the best
    const G = this.grip, D = this.rig.dbg, cost = q => Math.max(0, D['wrist_' + q] - .3) ** 2 + .1 * Math.abs(D['twist_' + q]), best = {}, turns = o.cut || !this.set ? [.5, 1, 1.5, 2, 2.5, 3.14, -.5, -1, -1.5, -2, -2.5] : [.22, -.22]; this.set = true;
    pose.hands = { l: [...G.l, 0], r: [...G.r, 0] }; this.rig.solve(pose); for (const q of 'lr') best[q] = [cost(q) - .02, G[q][0]];
    for (const t of turns) { pose.hands = { l: [G.l[0] + t, G.l[1], 0], r: [G.r[0] + t, G.r[1], 0] }; this.rig.solve(pose); for (const q of 'lr') { const c = cost(q); if (c < best[q][0]) best[q] = [c, G[q][0] + t]; } }
    for (const q of 'lr') G[q][0] = best[q][1]; pose.hands = { l: [...G.l, 0], r: [...G.r, 0] }; this.rig.solve(pose);
    // if the arms still couldn't get there, bring the body a little closer next time
    const bat = this.rig.bat, miss = [g[0] - bat.position.x, g[1] - bat.position.y, g[2] - bat.position.z]; this.lean = L.map((v, i) => clamp(v * (1 - .04 * Math.min(1, dt * 60)) + miss[i] * (o.cut ? .8 : .35), i === 1 ? -.15 : -.3, i === 1 ? .1 : .3));
    this.legs = ['l', 'r'].map(q => { const p = this.rig.P[this.rig.ix['calf_' + q]].clone(); r.localToWorld(p); return { x: p.x, z: p.z, r: .085 }; });
    this.sh.position.x = rx + pel[2] * h * .5; this.sh.position.z = rz - pel[0]; const q = m => r.localToWorld(V(0, -m, 0).applyQuaternion(bat.quaternion).add(bat.position)).toArray(); this.trail.push([this.t, q(.42), q(.74)]); while (this.trail[0][0] < this.t - .32) this.trail.shift(); this.sweet = q(.53);
  }
  // running between the wickets: bat in the right hand, position and direction in the world
  jog(dt, x, z, yaw, v) {
    const r = this.root; this.t += dt; this.ph = (this.ph || 0) + v * dt / (.95 + .09 * v) * PI; r.position.set(x, 0, z); r.rotation.set(0, yaw, 0); r.scale.set(1, 1, 1); r.updateMatrixWorld(true); const pose = { ...gait(this.ph, v), drop: .06 }; if (v < .4) pose.ar = [-.2, -.9, .3, .9, 0]; this.rig.solve(pose);
    const hand = this.rig.ballInHand(V(0, 0, 0)); this.rig.bat.position.copy(hand); this.rig.bat.quaternion.setFromEuler(new T.Euler(-1.0, 0, -.25)); this.sh.position.x = x; this.sh.position.z = z; this.trail.length = 0; this.at = null; this.foot.l.p = this.foot.r.p = null; this.jogged = true;
  }
}
