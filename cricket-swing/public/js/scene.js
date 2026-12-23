// 3D ground, bat and ball. Uses global THREE (r149).
import { BOUNDARY, PITCH_MID } from './play.js';
const T = window.THREE;
const mat = (c, r = 0.8, x = {}) => new T.MeshStandardMaterial({ color: c, roughness: r, ...x });
const flat = (c, x = {}) => new T.MeshLambertMaterial({ color: c, ...x }); // cheap lighting for everything that fills the screen
const smooth = x => { x = Math.max(0, Math.min(1, x)); return x * x * (3 - 2 * x); }, V = (x, y, z) => new T.Vector3(x, y, z);

function canvasTex(w, h, draw) { const c = document.createElement('canvas'); c.width = w; c.height = h; draw(c.getContext('2d'), w, h); const t = new T.CanvasTexture(c); t.encoding = T.sRGBEncoding; t.anisotropy = 6; return t; }

class Ribbon { // a line with real width that always faces the camera
  constructor(scene, n, opacity) {
    this.n = n; this.pts = []; const g = this.g = new T.BufferGeometry(), idx = []; g.setAttribute('position', new T.BufferAttribute(new Float32Array(n * 6), 3)); g.setAttribute('color', new T.BufferAttribute(new Float32Array(n * 6), 3));
    for (let i = 0; i < n - 1; i++) { const a = i * 2; idx.push(a, a + 1, a + 2, a + 1, a + 3, a + 2); } g.setIndex(idx); g.setDrawRange(0, 0);
    this.m = new T.Mesh(g, new T.MeshBasicMaterial({ vertexColors: true, transparent: true, opacity, side: T.DoubleSide, depthWrite: false, toneMapped: false, fog: false })); this.m.frustumCulled = false; scene.add(this.m);
  }
  set(pts, col, w = .0042) { this.pts = pts || []; this.col = col; this.w = w; if (!pts) this.g.setDrawRange(0, 0); }
  face(cam) {
    const P = this.pts, n = Math.min(P.length, this.n); if (n < 2) { this.g.setDrawRange(0, 0); return; } const a = this.g.attributes.position.array, c = this.g.attributes.color.array;
    const dash = this.dash; for (let i = 0; i < n; i++) {
      const p = P[i], q = P[Math.max(0, i - 1)], r = P[Math.min(n - 1, i + 1)], tx = r[0] - q[0], ty = r[1] - q[1], tz = r[2] - q[2], ex = cam.x - p[0], ey = cam.y - p[1], ez = cam.z - p[2];
      let sx = ty * ez - tz * ey, sy = tz * ex - tx * ez, sz = tx * ey - ty * ex; const l = Math.hypot(sx, sy, sz) || 1, w = Math.max(.018, Math.hypot(ex, ey, ez) * this.w) / l * (dash && i % 4 > 1 ? 0 : 1); sx *= w; sy *= w; sz *= w;
      a.set([p[0] + sx, Math.max(.02, p[1] + sy), p[2] + sz, p[0] - sx, Math.max(.02, p[1] - sy), p[2] - sz], i * 6); const k = this.col(i); c.set([...k, ...k], i * 6);
    }
    this.g.attributes.position.needsUpdate = this.g.attributes.color.needsUpdate = true; this.g.setDrawRange(0, (n - 1) * 6);
  }
}
const rgb = h => { const c = new T.Color(h); return [c.r, c.g, c.b]; }, ICE = rgb(0x5ce1ff), VOLT = rgb(0xd4ff3a);

const RES = [1.5, 1.2, 1, .75, .55]; // picture sharpness, from best to fastest

export class Ground {
  constructor(canvas) {
    this.canvas = canvas; this.hand = -1; this.stance = 0; this.shift = 0; this.view = 'behind'; this.mode = 'behind'; this.face = 1;
    const r = this.r = new T.WebGLRenderer({ canvas, antialias: true, powerPreference: 'high-performance', stencil: false });
    r.outputEncoding = T.sRGBEncoding; r.toneMapping = T.ACESFilmicToneMapping; r.toneMappingExposure = 1.0;
    r.shadowMap.enabled = true; r.shadowMap.type = T.PCFShadowMap;
    const s = this.s = new T.Scene(); s.fog = new T.Fog(0x16232f, 90, 260);
    this.cam = new T.PerspectiveCamera(48, 1, 0.05, 500); this.look = V(0, 0.9, -11); this.camPos = V(0, 1.7, 1.6);
    this.build(); this.resize(); new ResizeObserver(() => this.resize()).observe(canvas.parentElement);
  }
  resize() {
    const b = this.canvas.parentElement.getBoundingClientRect(); if (!b.width || !b.height) return;
    this.r.setPixelRatio(Math.min(devicePixelRatio, RES[this.low || 0])); this.r.setSize(b.width, b.height, false);
    this.cam.aspect = b.width / b.height; this.cam.fov = this.cam.aspect < 1 ? 64 : 52; this.cam.updateProjectionMatrix();
  }
  add(geo, m, x = 0, y = 0, z = 0, parent = this.s, shadow = true) { const o = new T.Mesh(geo, m); o.position.set(x, y, z); o.castShadow = shadow; o.receiveShadow = true; parent.add(o); return o; }
  build() {
    const s = this.s;
    s.add(new T.HemisphereLight(0x8fb4d8, 0x1c3322, 0.42));
    const key = new T.DirectionalLight(0xfff1d8, 1.05); key.position.set(-9, 17, 7); key.target.position.set(0, 0, -5); key.castShadow = true;
    Object.assign(key.shadow.camera, { left: -7, right: 7, top: 14, bottom: -14, near: 1, far: 45 }); key.shadow.mapSize.set(1024, 1024); key.shadow.bias = -0.0004; s.add(key, key.target);
    const fill = new T.DirectionalLight(0x9cc8ff, 0.22); fill.position.set(14, 12, -30); s.add(fill);
    // dusk sky
    const sky = canvasTex(8, 512, (g, w, h) => { const k = g.createLinearGradient(0, 0, 0, h); [[0, '#081019'], [.32, '#102338'], [.45, '#2c4b62'], [.5, '#7b7f7c'], [.52, '#16232f'], [1, '#16232f']].forEach(a => k.addColorStop(...a)); g.fillStyle = k; g.fillRect(0, 0, w, h); });
    const dome = new T.Mesh(new T.SphereGeometry(300, 32, 24), new T.MeshBasicMaterial({ map: sky, side: T.BackSide, fog: false, toneMapped: false })); dome.renderOrder = 10; s.add(dome); // drawn last, so only where nothing covers it
    // outfield with mown stripes
    const grass = canvasTex(1024, 1024, (g, w, h) => {
      for (let i = 0; i < 20; i++) { g.fillStyle = i % 2 ? '#2f6b34' : '#387a3c'; g.fillRect(i * w / 20, 0, w / 20 + 1, h); }
      const d = g.getImageData(0, 0, w, h); for (let i = 0; i < d.data.length; i += 4) { const n = (Math.random() - .5) * 16; d.data[i] += n; d.data[i + 1] += n; d.data[i + 2] += n * .6; } g.putImageData(d, 0, 0);
    });
    const field = this.add(new T.CircleGeometry(120, 96), flat(0xffffff, { map: grass }), 0, 0, PITCH_MID, s, false); field.rotation.x = -Math.PI / 2; field.receiveShadow = false; field.renderOrder = 9; field.material.color.setRGB(1.45, .98, 1.12);
    const near = this.add(new T.PlaneGeometry(8, 24), new T.ShadowMaterial({ opacity: .45, depthWrite: false }), 0, .012, PITCH_MID + 1, s, false); near.rotation.x = -Math.PI / 2; near.renderOrder = 1; // shadows only near the pitch
    const ring = (a, b, c, y) => { const o = this.add(new T.RingGeometry(a, b, 128), new T.MeshBasicMaterial({ color: c }), 0, y, PITCH_MID, s, false); o.rotation.x = -Math.PI / 2; };
    ring(27.35, 27.5, 0xbfd6c0, 0.012);
    const rope = this.add(new T.TorusGeometry(BOUNDARY, 0.14, 8, 160), flat(0xf4f4ee, { emissive: 0x444440 }), 0, 0.12, PITCH_MID, s, false); rope.rotation.x = Math.PI / 2;
    // boards and stands
    const N = 44, inst = (geo, m, rad, y, col) => { const o = new T.InstancedMesh(geo, m, N), d = new T.Object3D(); for (let i = 0; i < N; i++) { const a = i / N * Math.PI * 2; d.position.set(Math.sin(a) * rad, y, PITCH_MID + Math.cos(a) * rad); d.lookAt(0, y, PITCH_MID); d.updateMatrix(); o.setMatrixAt(i, d.matrix); if (col) o.setColorAt(i, new T.Color(col[i % col.length])); } s.add(o); };
    inst(new T.BoxGeometry(9, 1, .2), flat(0xffffff), 64, .5, [0x12303f, 0x1d4a3a, 0x25323d]);
    const crowd = canvasTex(256, 128, (g, w, h) => { g.fillStyle = '#121a22'; g.fillRect(0, 0, w, h); const c = ['#2c3743', '#46525e', '#1f4c5f', '#4d4638', '#26313b', '#66717b']; for (let y = 5; y < h; y += 9) for (let x = 3; x < w; x += 7) if (Math.random() < .85) { g.fillStyle = c[Math.random() * c.length | 0]; g.fillRect(x + Math.random() * 2, y + Math.random() * 2, 4, 5); } });
    inst(new T.BoxGeometry(12, 9, 6).rotateX(-0.45), flat(0xffffff, { map: crowd }), 78, 4.2);
    for (const [x, z] of [[-62, -72], [62, -72], [-62, 50], [62, 50]]) {
      this.add(new T.CylinderGeometry(.5, .8, 36, 8), flat(0x3b4650), x, 18, z, s, false);
      const l = this.add(new T.PlaneGeometry(9, 6), new T.MeshBasicMaterial({ color: 0xfffbe8, fog: false, side: T.DoubleSide }), x, 37, z, s, false); l.lookAt(0, 0, -10);
    }
    // pitch and creases
    const clay = canvasTex(256, 1024, (g, w, h) => { g.fillStyle = '#b79f73'; g.fillRect(0, 0, w, h); for (let i = 0; i < 5000; i++) { g.fillStyle = `rgba(${Math.random() < .5 ? '80,62,34' : '222,203,160'},${Math.random() * .16})`; g.fillRect(Math.random() * w, Math.random() * h, 1 + Math.random() * 3, 1 + Math.random() * 9); } });
    const pitch = this.add(new T.PlaneGeometry(3.05, 22.6), flat(0xffffff, { map: clay }), 0, 0.01, PITCH_MID, s, false); pitch.rotation.x = -Math.PI / 2; pitch.receiveShadow = false;
    const line = (x, z, w, d) => { const o = this.add(new T.PlaneGeometry(w, d), new T.MeshBasicMaterial({ color: 0xf5f5f0 }), x, .02, z, s, false); o.rotation.x = -Math.PI / 2; };
    for (const [st, cr] of [[0, -1.22], [-20.12, -18.9]]) { line(0, st, 2.64, .05); line(0, cr, 3.05, .05); for (const x of [-1.32, 1.32]) line(x, (st + cr) / 2, .05, 1.3); }
    this.wickets = [0, -20.12].map(z => { const g = new T.Group(); g.position.z = z; s.add(g); const w = mat(0xe8d3a0, .5); g.stumps = [-.095, 0, .095].map(x => { const p = new T.Group(); p.position.x = x; g.add(p); this.add(new T.CylinderGeometry(.018, .018, .71, 12), w, 0, .355, 0, p); return p; }); g.bails = [-.05, .05].map(x => { const b = this.add(new T.CylinderGeometry(.011, .011, .1, 8), w, x, .72, 0, g); b.rotation.z = Math.PI / 2; return b; }); return g; });
    // bat and gloves: hands at the origin, toe along -y, face along +z
    const bat = this.bat = new T.Group(); s.add(bat); const willow = mat(0xe9cf98, .55);
    const sh = new T.Shape(); sh.moveTo(-.03, 0); sh.quadraticCurveTo(-.054, -.02, -.054, -.08); sh.lineTo(-.054, -.52); sh.quadraticCurveTo(-.05, -.57, 0, -.572); sh.quadraticCurveTo(.05, -.57, .054, -.52); sh.lineTo(.054, -.08); sh.quadraticCurveTo(.054, -.02, .03, 0);
    this.add(new T.ExtrudeGeometry(sh, { depth: .022, bevelEnabled: true, bevelSize: .004, bevelThickness: .006, bevelSegments: 3 }), willow, 0, -.17, -.011, bat);
    const spine = this.add(new T.CylinderGeometry(.03, .038, .46, 3, 1), willow, 0, -.45, -.018, bat); spine.scale.z = .7; spine.rotation.y = Math.PI;
    this.add(new T.PlaneGeometry(.075, .2), new T.MeshStandardMaterial({ color: 0x17303c, roughness: .5 }), 0, -.3, .0185, bat, false);
    this.add(new T.CylinderGeometry(.0165, .0175, .32, 14), mat(0x17303c, .9), 0, -.02, 0, bat);
    const pad = mat(0xf0f2ee, .7), palm = mat(0x9db3bd, .8);
    for (const y of [.055, -.075]) { this.add(new T.CapsuleGeometry(.036, .05, 6, 14), palm, 0, y, 0, bat); for (let i = 0; i < 4; i++) { const f = this.add(new T.CapsuleGeometry(.0145, .055, 4, 10), pad, 0, y + .042 - i * .028, .037, bat); f.rotation.z = Math.PI / 2; } const cuff = this.add(new T.CylinderGeometry(.045, .052, .1, 16), pad, .055, y + .02, -.06, bat); cuff.rotation.set(1.1, 0, -.7); }
    bat.visible = false;
    this.ball = this.add(new T.SphereGeometry(.052, 24, 18), mat(0xffffff, .35, { emissive: 0x888888 }), 0, -5, 0);
    const strip = (n, c, o) => { const g = new T.BufferGeometry(); g.setAttribute('position', new T.BufferAttribute(new Float32Array(n * 6), 3)); const idx = []; for (let i = 0; i < n - 1; i++) { const a = i * 2; idx.push(a, a + 1, a + 2, a + 1, a + 3, a + 2); } g.setIndex(idx); g.setDrawRange(0, 0); const o2 = new T.Mesh(g, new T.MeshBasicMaterial({ color: c, transparent: true, opacity: o, side: T.DoubleSide, depthWrite: false })); o2.frustumCulled = false; s.add(o2); return o2; };
    this.swingTrail = strip(60, 0xd4ff3a, .3); this.ballTrail = new Ribbon(s, 240, .8); this.path = new Ribbon(s, 130, .85); this.path.dash = true;
    this.ghost = this.add(new T.SphereGeometry(.05, 20, 14), new T.MeshBasicMaterial({ color: 0xffffff }), 0, -5, 0, s, false);
    this.mark = this.add(new T.RingGeometry(.07, .1, 32), new T.MeshBasicMaterial({ color: 0xffffff, transparent: true, opacity: .8 }), 0, -5, 0, s, false); this.mark.rotation.x = -Math.PI / 2;
  }
  hands(blade) { // first-person view only: plausible hand position for a given bat direction: arms swing with the bat
    const d = V(blade[0] * .7 + .32 * this.hand, blade[1] * .7 - .4, blade[2] * .7 - .3).normalize();
    return V(-.42 * this.hand + this.shift, 1.32, -1.0).addScaledVector(d, .6);
  }
  pose(blade, face) {
    const y = V(-blade[0], -blade[1], -blade[2]).normalize(), z = V(...face).multiplyScalar(this.face); z.addScaledVector(y, -z.dot(y)).normalize();
    this.bat.quaternion.setFromRotationMatrix(new T.Matrix4().makeBasis(new T.Vector3().crossVectors(y, z), y, z)); this.bat.position.copy(this.hands(blade)); this.batOn = true;
  }
  setTrail(list) { // the same ribbon from the batter's real bat: [time, mid-blade, toe]
    const p = this.swingTrail.geometry.attributes.position, n = Math.min(60, list.length), o = list.length - n; for (let i = 0; i < n; i++) { p.setXYZ(i * 2, ...list[o + i][1]); p.setXYZ(i * 2 + 1, ...list[o + i][2]); } p.needsUpdate = true; this.swingTrail.geometry.setDrawRange(0, Math.max(0, (n - 1) * 6));
  }
  setSwing(list) { // ribbon of recent bat positions, from mid-blade to toe
    const p = this.swingTrail.geometry.attributes.position, n = Math.min(60, list.length);
    for (let i = 0; i < n; i++) { const b = list[list.length - n + i], h = this.hands(b), d = V(...b); const a = h.clone().addScaledVector(d, .45), t = h.addScaledVector(d, .74); p.setXYZ(i * 2, a.x, a.y, a.z); p.setXYZ(i * 2 + 1, t.x, t.y, t.z); }
    p.needsUpdate = true; this.swingTrail.geometry.setDrawRange(0, Math.max(0, (n - 1) * 6));
  }
  setBallTrail(path, upto) { if (!path) { this.ballTrail.set(null); return; } const k = Math.max(1, Math.ceil(upto / 230)), p = []; for (let i = 0; i <= upto; i += k) p.push(path[i]); if (upto % k) p.push(path[upto]); this.ballTrail.set(p, () => ICE, .0026); }
  showPath(d, until = d?.tKeeper) { // the ball's path from the bowler's hand, up to `until` seconds after release
    if (!d) { this.path.set(null); this.setMark(); this.ghost.position.y = -5; return; }
    const p = [], n = 120; let hit = 0; for (let i = 0; i <= n; i++) { const t = until * i / n; if (t <= d.bounce) hit = i; p.push(d.pos(t)); }
    this.path.set(p, i => i <= hit ? ICE : VOLT, .0034); this.path.m.material.opacity = .85; const m = d.pos(d.bounce); until > d.bounce ? this.setMark(m[0], m[2]) : this.setMark();
  }
  setGhost(p) { p ? this.ghost.position.set(...p) : this.ghost.position.set(0, -5, 0); }
  setBall(p) { p ? this.ball.position.set(...p) : this.ball.position.set(0, -5, 0); this.ball.scale.setScalar(p ? 1 + this.camPos.distanceTo(this.ball.position) * (this.mode === 'follow' ? .06 : .012) : 1); } // grows with distance so it stays visible
  setMark(x, z) { this.mark.position.set(x ?? 0, x === undefined ? -5 : .025, z ?? 0); }
  // behind (while batting: see `view`) | replay (from the bowler's side, looking back at the batter) | follow (the ball in the field) | field (setting the field)
  shot(mode, o = {}) { const cut = mode !== this.mode && (o.behind || (mode !== 'follow' && ['follow', 'field', 'replay'].includes(this.mode)) || mode === 'field' || mode === 'replay'); this.mode = mode; this.so = o; this.age2 = 0; if (cut) { const [p, l] = this.aim(); this.camPos.copy(p); this.look.copy(l); } }
  aim() {
    const h = this.hand, x = this.shift, b = this.ball.position, o = this.so || {};
    if (this.mode === 'replay') { const k = smooth(o.away || 0); return [V(3.1 * h + x * .5, 1.3, -5.1), V(.05 * h + x * .6, .85, -1.3).lerp(V(b.x, Math.max(.6, b.y), b.z), k)]; }
    if (this.mode === 'field') { const x = this.cam.aspect > 1.1 ? 34 : 0; return [V(x, 82, 36), V(x, 0, -14)]; };
    if (this.mode === 'follow') { const dx = b.x, dz = b.z + 1.4, d = Math.hypot(dx, dz) || 1, k = Math.min(11, d + 4.5), up = 2 + Math.min(4, d * .12); return o.behind ? [V(b.x * .4 + 1.5 * h, 2.3, Math.min(-6, b.z - 14)), V(b.x, Math.max(.5, b.y * .8), b.z)] : [V(b.x - dx / d * k + dz / d * 2.2, up + b.y * .25, b.z - dz / d * k - dx / d * 2.2), V(b.x, Math.max(.7, b.y * .85), b.z)]; }
    if (this.view === 'behind') return this.fall ? [V(1.1 * h, 1.9, 4.2), V(0, .5, -2.5)] : [V(.62 * h + x * .8, 2.15, 3.5), V(.16 * h + x * .5, .35, -7)];
    if (this.view === 'side') return [V(4.1 * h + x, 1.45, -1.9), V(x, .95, -1.6)];
    if (this.fall) return [V(1.1 * h, 1.7, 3.1), V(0, .5, -2.5)];
    return [V(.2 * h + x, 1.7, 1.6), V(.02 * h + x * .5, -.05, -7)];
  }
  bowled(on) { this.fall = on ? performance.now() : 0; if (!on) { const w = this.wickets[0]; w.stumps.forEach(s => s.rotation.set(0, 0, 0)); w.bails.forEach((b, i) => { b.position.set(i ? .05 : -.05, .72, 0); b.rotation.set(0, 0, Math.PI / 2); }); } }
  pace(dt) { // keep it smooth: if frames run late, soften the picture a step; if that doesn't help, put it back
    this.age = (this.age || 0) + dt; if (this.age < 1 || dt > .09) return; this.sum = (this.sum || 0) + dt; this.n = (this.n || 0) + 1; if (this.sum < 1.2) return;
    const avg = this.sum / this.n; this.sum = this.n = 0; this.fps = Math.round(1 / avg);
    if (this.trial) { const gain = this.trial.avg / avg; if (gain < 1.08) { if (++this.dud >= 2) { this.low = this.trial.keep; this.fixed = true; } } else { this.dud = 0; } this.trial = null; if (this.fixed) { this.resize(); return; } }
    if (avg > .0205 && !this.fixed && (this.low || 0) < 4) { const from = this.low || 0; if (!this.dud) { this.dud = 0; this.safe = from; } this.trial = { avg, keep: this.safe }; this.low = from + 1; this.age = .5; this.resize(); this.onQuality?.(this.low); }
  }
  warm(team) { // build every shader and upload every model now, not in the middle of a ball
    const hid = []; this.s.traverse(o => { if (o.isMesh) { hid.push([o, o.visible, o.frustumCulled]); o.visible = true; o.frustumCulled = false; } }); this.r.compile(this.s, this.cam); this.r.render(this.s, this.cam); const gl = this.r.getContext(); gl.readPixels(0, 0, 1, 1, gl.RGBA, gl.UNSIGNED_BYTE, new Uint8Array(4)); // waits until it is really done
    hid.forEach(([o, v, f]) => { o.visible = v; o.frustumCulled = f; }); this.age = 0;
  }
  render(dt) {
    this.pace(dt); const to = this.stance - this.shift; this.shift += Math.sign(to) * Math.min(Math.abs(to), dt * 1.8); // sidestep at walking speed
    if (this.fall) { const t = Math.min(1.1, (performance.now() - this.fall) / 1000), w = this.wickets[0]; w.stumps.forEach((s, i) => { s.rotation.x = Math.min(1.35, t * [2.2, 4, 1.6][i]); s.rotation.z = [.3, 0, -.25][i] * Math.min(1, t * 3); }); w.bails.forEach((b, i) => { b.position.set((i ? 1 : -1) * (.05 + t * .7), Math.max(.012, .72 + 2.4 * t - 4.9 * t * t), t * 1.6); b.rotation.x = t * 14; }); }
    this.age2 = (this.age2 || 0) + dt; const [pos, look] = this.aim(), f = this.mode === 'follow'; this.camPos.lerp(pos, 1 - Math.exp(-dt * (f ? Math.min(3.2, .6 + this.age2 * 3) : 5))); this.look.lerp(look, 1 - Math.exp(-dt * (f ? 9 : 5)));
    const rep = this.mode === 'replay'; if (rep !== !!this.off || (rep && this.off !== this.canvas.width)) { const W = this.canvas.width, H = this.canvas.height; this.off = rep ? W : 0; rep ? this.cam.setViewOffset(W, H, 0, H * .19, W, H) : this.cam.clearViewOffset(); } // in a replay the numbers sit at the bottom, so lift the action clear of them
    this.cam.position.copy(this.camPos); this.cam.lookAt(this.look); this.eyes = this.view === 'eyes' && this.mode === 'behind'; this.bat.visible = this.batOn && (this.eyes || !this.batter) && this.mode === 'behind'; if (this.batter) this.batter.visible = this.batOn && !this.eyes && this.mode !== 'field'; this.swingTrail.visible = this.bat.visible || (this.batter?.visible && this.mode !== 'follow'); this.ballTrail.face(this.camPos); this.path.face(this.camPos); this.r.render(this.s, this.cam);
  }
}
