// 3D ground, bat and ball. Uses global THREE (r149).
import { BOUNDARY, PITCH_MID } from './play.js';
import { Fx } from './fx.js';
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
    this.canvas = canvas; this.hand = 1; this.shift = 0; this.adv = 0; this.shake = 0; this.view = 'behind'; this.mode = 'behind'; this.face = 1;
    const r = this.r = new T.WebGLRenderer({ canvas, antialias: true, powerPreference: 'high-performance', stencil: false });
    r.outputEncoding = T.sRGBEncoding; r.toneMapping = T.ACESFilmicToneMapping; r.toneMappingExposure = 1.0;
    r.shadowMap.enabled = true; r.shadowMap.type = T.PCFSoftShadowMap;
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
    s.add(new T.HemisphereLight(0xa9c6ea, 0x2a4a2c, 0.5));
    const key = this.key = new T.DirectionalLight(0xfff1d8, 1.05); key.position.set(-9, 17, 7); key.target.position.set(0, 0, -5); key.castShadow = true;
    Object.assign(key.shadow.camera, { left: -7, right: 7, top: 14, bottom: -14, near: 1, far: 45 }); key.shadow.mapSize.set(2048, 2048); key.shadow.bias = -0.0004; s.add(key, key.target);
    const fill = new T.DirectionalLight(0x9cc8ff, 0.22); fill.position.set(14, 12, -30); s.add(fill);
    // evening sky: deep blue overhead, warm at the horizon, thin cloud
    const sky = canvasTex(1024, 512, (g, w, h) => {
      const k = g.createLinearGradient(0, 0, 0, h); [[0, '#060d1c'], [.25, '#0e2140'], [.40, '#2a4a72'], [.47, '#6f7f95'], [.5, '#d99a6a'], [.52, '#16232f'], [1, '#16232f']].forEach(a => k.addColorStop(...a)); g.fillStyle = k; g.fillRect(0, 0, w, h);
      for (let i = 0; i < 140; i++) { g.fillStyle = `rgba(255,255,255,${Math.random() * .5})`; g.fillRect(Math.random() * w, Math.random() * h * .3, 1, 1); }
      for (let i = 0; i < 46; i++) { const x = Math.random() * w, y = h * (.30 + Math.random() * .17), r = 40 + Math.random() * 120, c = g.createRadialGradient(0, 0, 0, 0, 0, r); c.addColorStop(0, `rgba(${y > h * .41 ? '255,186,140' : '150,175,215'},.10)`); c.addColorStop(1, 'rgba(0,0,0,0)'); g.save(); g.translate(x, y); g.scale(1, .09); g.fillStyle = c; g.fillRect(-r, -r, r * 2, r * 2); g.restore(); }
    });
    const dome = new T.Mesh(new T.SphereGeometry(300, 32, 24), new T.MeshBasicMaterial({ map: sky, side: T.BackSide, fog: false, toneMapped: false })); dome.renderOrder = 10; s.add(dome); // drawn last, so only where nothing covers it
    // outfield with mown stripes
    const grass = canvasTex(1024, 1024, (g, w, h) => { // mown in rings and crossed with straight bands, as groundsmen do
      g.fillStyle = '#33713a'; g.fillRect(0, 0, w, h); for (let r = 14; r > 0; r--) { g.fillStyle = r % 2 ? '#2f6b35' : '#3a7d40'; g.beginPath(); g.arc(w / 2, h / 2, r * w / 27, 0, 7); g.fill(); }
      g.globalAlpha = .16; for (let i = 0; i < 24; i++) { g.fillStyle = i % 2 ? '#0d3a16' : '#8fd07f'; g.fillRect(i * w / 24, 0, w / 24 + 1, h); } g.globalAlpha = 1;
      const d = g.getImageData(0, 0, w, h); for (let i = 0; i < d.data.length; i += 4) { const n = (Math.random() - .5) * 22; d.data[i] += n * .8; d.data[i + 1] += n; d.data[i + 2] += n * .5; } g.putImageData(d, 0, 0);
    });
    const field = this.add(new T.CircleGeometry(120, 96), flat(0xffffff, { map: grass }), 0, 0, PITCH_MID, s, false); field.rotation.x = -Math.PI / 2; field.receiveShadow = false; field.renderOrder = 9; field.material.color.setRGB(1.0, .74, .86);
    // blades of grass close to the players, fading out with distance so the ground doesn't look painted
    const blades = canvasTex(512, 512, (g, w, h) => { g.clearRect(0, 0, w, h); for (let i = 0; i < 15000; i++) { const x = Math.random() * w, y = Math.random() * h; g.strokeStyle = Math.random() < .5 ? `rgba(12,44,14,${.1 + Math.random() * .28})` : `rgba(190,226,140,${.05 + Math.random() * .16})`; g.beginPath(); g.moveTo(x, y); g.lineTo(x + (Math.random() - .5) * 5, y - 3 - Math.random() * 7); g.stroke(); } }); blades.wrapS = blades.wrapT = T.RepeatWrapping;
    field.material.onBeforeCompile = q => { q.uniforms.uBlades = { value: blades }; q.vertexShader = q.vertexShader.replace('void main() {', 'varying vec3 vAt; void main() { vAt = (modelMatrix * vec4(position, 1.)).xyz;'); q.fragmentShader = 'uniform sampler2D uBlades; varying vec3 vAt;\n' + q.fragmentShader.replace('#include <map_fragment>', '#include <map_fragment>\nfloat nearK = 1. - smoothstep(10., 26., distance(vAt, cameraPosition)); if (nearK > 0.) { vec4 bl = texture2D(uBlades, vAt.xz * .54); diffuseColor.rgb = mix(diffuseColor.rgb, bl.rgb * bl.rgb, bl.a * nearK); }'); };
    const near = this.add(new T.PlaneGeometry(8, 24), new T.ShadowMaterial({ opacity: .45, depthWrite: false }), 0, .012, PITCH_MID + 1, s, false); near.rotation.x = -Math.PI / 2; near.renderOrder = 1; // shadows only near the pitch
    const ring = (a, b, c, y) => { const o = this.add(new T.RingGeometry(a, b, 128), new T.MeshBasicMaterial({ color: c }), 0, y, PITCH_MID, s, false); o.rotation.x = -Math.PI / 2; };
    ring(27.35, 27.5, 0xbfd6c0, 0.012);
    const rope = this.add(new T.TorusGeometry(BOUNDARY, 0.14, 8, 160), flat(0xf4f4ee, { emissive: 0x444440 }), 0, 0.12, PITCH_MID, s, false); rope.rotation.x = Math.PI / 2;
    // boards and stands
    const N = 44, inst = (geo, m, rad, y, col) => { const o = new T.InstancedMesh(geo, m, N), d = new T.Object3D(); for (let i = 0; i < N; i++) { const a = i / N * Math.PI * 2; d.position.set(Math.sin(a) * rad, y, PITCH_MID + Math.cos(a) * rad); d.lookAt(0, y, PITCH_MID); d.updateMatrix(); o.setMatrixAt(i, d.matrix); if (col) o.setColorAt(i, new T.Color(col[i % col.length])); } s.add(o); };
    // lit advertising boards
    const ads = [['#0b2d6b', '#fff', 'CRICKET SWING'], ['#d4ff3a', '#0a0c0e', 'PHONE IS THE BAT'], ['#7a1020', '#fff', 'HIT IT STRAIGHT'], ['#0c4a3a', '#fff', 'PLAY TOGETHER']], drawAds = (g, w, h, list) => { list.forEach(([bg, c, t], i) => { const n = list.length, k = g.createLinearGradient(0, 0, 0, h); g.fillStyle = bg; g.fillRect(i * w / n, 0, w / n, h); k.addColorStop(0, 'rgba(255,255,255,.16)'); k.addColorStop(.5, 'rgba(255,255,255,0)'); g.fillStyle = k; g.fillRect(i * w / n, 0, w / n, h); g.fillStyle = c; g.font = '800 58px "Barlow Condensed", sans-serif'; g.textAlign = 'center'; g.textBaseline = 'middle'; g.fillText(t, (i + .5) * w / n, h / 2 + 4, w / n - 40); }); };
    const board = canvasTex(2048, 96, (g, w, h) => drawAds(g, w, h, ads)); this.led = text => { drawAds(board.image.getContext('2d'), 2048, 96, text ? Array(4).fill(0).map((_, i) => i % 2 ? ['#d4ff3a', '#0a0c0e', text] : ['#101820', '#d4ff3a', text]) : ads); board.needsUpdate = true; this.ledUntil = text ? performance.now() + 4500 : 0; }; this.board = board;
    board.wrapS = T.RepeatWrapping; const strip2 = new T.CylinderGeometry(63.5, 63.5, 1.05, 96, 1, true), wall = new T.MeshBasicMaterial({ map: board, side: T.BackSide, color: 0x9a9a9a, fog: false }); board.repeat.set(-11, 1); this.add(strip2, wall, 0, .53, PITCH_MID, s, false);
    // two tiers of people, a walkway between them and a roof with lights along its edge. The crowd sways, and jumps when something happens
    this.crowd = { value: 0 }; this.joy = { value: 0 };
    // one sheet of 128 spectators, red = shirt, green = skin, blue = anything pale. The shader gives each seat its own person, colours and movement
    const people = canvasTex(1024, 512, (g, w, h) => { g.fillStyle = '#000'; g.fillRect(0, 0, w, h); const S = 64; for (let r = 0; r < 8; r++) for (let c = 0; c < 16; c++) {
      const x = c * S + 32 + (Math.random() - .5) * 6, y = r * S + 27 + Math.random() * 5, up = r < 4, k = 170 + Math.random() * 85 | 0, shirt = `rgb(${k},0,0)`, dark = `rgb(${k * .62 | 0},0,0)`, skin = `rgb(0,${k},0)`, W = 15 + Math.random() * 3; g.save(); g.beginPath(); g.rect(c * S, r * S, S, S); g.clip(); g.lineCap = 'round';
      const arm = (sx, ex, ey) => { g.strokeStyle = dark; g.lineWidth = 8; g.beginPath(); g.moveTo(x + sx * (W - 3), y + 17); g.lineTo(x + (sx * W + ex) / 2, (y + 17 + ey) / 2); g.stroke(); g.strokeStyle = skin; g.lineWidth = 6; g.beginPath(); g.moveTo(x + (sx * W + ex) / 2, (y + 17 + ey) / 2); g.lineTo(x + ex, ey); g.stroke(); };
      g.fillStyle = shirt; g.beginPath(); g.ellipse(x, y + 30, W, 20, 0, 0, 7); g.fill(); g.fillStyle = dark; g.fillRect(x - 1, y + 14, 2, 30);
      if (up) { arm(-1, -17 - Math.random() * 6, y - 14 - Math.random() * 8); arm(1, 17 + Math.random() * 6, y - 14 - Math.random() * 8); } else if (c % 4 === 0) { arm(-1, -4, y + 24); arm(1, 5, y + 24); } else if (c % 4 === 1) { arm(1, 19, y + 2); g.fillStyle = '#0000c0'; g.fillRect(x + 14, y - 8, 11, 8); }
      g.fillStyle = skin; g.beginPath(); g.ellipse(x, y, 7.6, 9.4, 0, 0, 7); g.fill(); if (c % 5) { g.fillStyle = '#060006'; g.beginPath(); g.ellipse(x, y - 4, 8.2, 7, 0, Math.PI, 0); g.fill(); } else { g.fillStyle = shirt; g.beginPath(); g.ellipse(x, y - 4, 8.6, 6.5, 0, Math.PI, 0); g.fill(); g.fillRect(x - 9, y - 5, 18, 2.6); } g.restore(); } });
    people.encoding = T.LinearEncoding; people.anisotropy = 4;
    const tier = (r0, r1, y0, y1, seats, rows, lit) => { const g = new T.CylinderGeometry(r1, r0, y1 - y0, 96, 1, true), m = new T.MeshBasicMaterial({ map: people, side: T.BackSide, fog: false });
      m.onBeforeCompile = q => { q.uniforms.uT = this.crowd; q.uniforms.uJ = this.joy; q.fragmentShader = `uniform float uT; uniform float uJ; float hs(vec2 p) { p = fract(p * vec2(.1031, .1130)); p += dot(p, p.yx + 33.33); return fract((p.x + p.y) * p.x * 7.13); }\n` + q.fragmentShader.replace('#include <map_fragment>', `
        vec2 N = vec2(${seats}., ${rows}.), gr = vUv * N, id = floor(gr), f = gr - id; float a = hs(id), b = hs(id + 71.7), e = hs(id + 19.1), block = floor(id.x / 32.), team = hs(vec2(block, 3.));
        float glad = step(a, uJ * 1.3), hop = glad * .2 * abs(sin(uT * (6. + b * 4.) + b * 30.)) + .025 * sin(uT * (1.1 + b * 1.7) + e * 40.); vec2 w = vec2((f.x - .5) * .70 + .5, (f.y - hop) * .74 + .17); vec4 c = vec4(0.);
        if (w.y > .01) c = textureGrad(map, (vec2(floor(a * 16.), floor(b * 4.) + 4. * max(glad, step(.965, e))) + vec2(w.x, w.y)) / vec2(16., 8.), dFdx(gr) * vec2(.70, .74) / vec2(16., 8.), dFdy(gr) * vec2(.70, .74) / vec2(16., 8.));
        vec3 kit = team < .62 ? vec3(.03, .16, .62) : team < .8 ? vec3(.78, .20, .03) : vec3(.55), own = b < .22 ? vec3(.62, .62, .60) : b < .38 ? vec3(.50, .05, .04) : b < .52 ? vec3(.62, .40, .05) : b < .66 ? vec3(.05, .06, .09) : b < .8 ? vec3(.06, .30, .16) : vec3(.20, .24, .32);
        vec3 seat = vec3(.012, .020, .040) * (.6 + .8 * step(.16, f.y)); float there = step(a * .5 + e * .5, .93); vec3 col = seat * (1. - there * max(c.r, c.g)) + there * (c.r * c.r * mix(own, kit, step(fract(e * 5.3), .6)) + c.g * c.g * mix(vec3(.10, .04, .018), vec3(.52, .28, .17), fract(b * 9.1)) + c.b * vec3(.55));
        if (mod(id.x, 32.) < 1.) col = vec3(.075, .08, .09) * (.45 + .55 * step(.5, fract(f.y * 2.))); // steps between the blocks
        col *= mix(1.7, .8, vUv.y) * ${lit}; float fl = step(.9994 - uJ * .004, fract(e * 7.13 + floor(uT * 9. + a * 9.) * .1373)) * step(length(f - vec2(.5, .6)), .16); diffuseColor.rgb = col + fl * vec3(2.);`); };
      m.customProgramCacheKey = () => 'crowd' + seats; this.add(g, m, 0, (y0 + y1) / 2, PITCH_MID, s, false); };
    tier(66, 80, 1.4, 9.5, 704, 18, '1.0'); tier(81, 96, 12.4, 22, 832, 20, '.85');
    const band = (r, y, d, c, side = T.BackSide) => this.add(new T.CylinderGeometry(r, r, d, 96, 1, true), new T.MeshBasicMaterial({ color: c, side, fog: false }), 0, y, PITCH_MID, s, false); band(80.4, 11, 3, 0x030507); band(80.2, 12.25, .22, 0x5c93c4); band(97, 23.4, 3, 0x020305); band(65.6, 1.2, .5, 0x05080c);
    const roof = this.add(new T.RingGeometry(84, 100, 96), new T.MeshBasicMaterial({ color: 0x020406, side: T.DoubleSide, fog: false }), 0, 25, PITCH_MID, s, false); roof.rotation.x = -Math.PI / 2; band(84, 25, .35, 0xf4f8ff);
    const glow = canvasTex(128, 128, (g, w) => { const k = g.createRadialGradient(64, 64, 2, 64, 64, 64); k.addColorStop(0, 'rgba(255,252,235,1)'); k.addColorStop(.18, 'rgba(255,248,220,.55)'); k.addColorStop(1, 'rgba(180,205,255,0)'); g.fillStyle = k; g.fillRect(0, 0, w, w); });
    for (const [x, z] of [[-70, -78], [70, -78], [-70, 58], [70, 58]]) { this.add(new T.CylinderGeometry(.6, 1, 46, 8), flat(0x3b4650), x, 23, z, s, false); const l = this.add(new T.PlaneGeometry(11, 7), new T.MeshBasicMaterial({ color: 0xfffdf0, fog: false, side: T.DoubleSide }), x, 48, z, s, false); l.lookAt(0, 0, -10); const g = new T.Sprite(new T.SpriteMaterial({ map: glow, blending: T.AdditiveBlending, depthWrite: false, fog: false, toneMapped: false })); g.position.set(x * .95, 48, z * .95); g.scale.setScalar(46); g.renderOrder = 11; s.add(g); }
    // big screens with the live score
    const big = this.big = canvasTex(768, 320, () => {}), bez = new T.MeshBasicMaterial({ color: 0x010203, fog: false }), face = new T.MeshBasicMaterial({ map: big, fog: false, color: 0xc8c8c8 });
    for (const [x, z] of [[-31, -84], [31, -84], [-31, 63], [31, 63]]) { const g = new T.Group(); g.position.set(x, 17.2, z); s.add(g); this.add(new T.BoxGeometry(20.4, 8.9, .8), bez, 0, 0, -.5, g, false); this.add(new T.PlaneGeometry(19.6, 8.17), face, 0, 0, 0, g, false); for (const q of [-7, 7]) this.add(new T.BoxGeometry(.5, 7, .5), bez, q, -7, -.6, g, false); g.lookAt(0, 6, -10); }
    this.screen({});
    // sight screens, so the ball is easy to pick up out of the hand
    for (const z of [-73.2, 53.1]) { const w = this.add(new T.PlaneGeometry(13, 5.4), new T.MeshBasicMaterial({ color: 0x010203, side: T.DoubleSide, fog: false }), 0, 2.75, z, s, false); w.renderOrder = 2; }
    // pitch and creases
    const clay = canvasTex(512, 2048, (g, w, h) => { g.fillStyle = '#b79f73'; g.fillRect(0, 0, w, h); for (let i = 0; i < 5000; i++) { g.fillStyle = `rgba(${Math.random() < .5 ? '80,62,34' : '222,203,160'},${Math.random() * .16})`; g.fillRect(Math.random() * w, Math.random() * h, 1 + Math.random() * 3, 1 + Math.random() * 9); }
      const y = z => (z - PITCH_MID + 11.3) / 22.6 * h; for (let i = 0; i < 260; i++) { const end = Math.random() < .5, z = end ? -1.6 - Math.random() * 1.8 : -18.6 + Math.random() * 1.8, x = w * (.5 + (Math.random() - .5) * .62), r = 5 + Math.random() * 24, c = g.createRadialGradient(x, y(z), 0, x, y(z), r); c.addColorStop(0, 'rgba(96,72,40,.17)'); c.addColorStop(1, 'rgba(96,72,40,0)'); g.fillStyle = c; g.fillRect(x - r, y(z) - r, r * 2, r * 2); } // worn by feet near both creases
      g.strokeStyle = 'rgba(84,64,36,.26)'; g.lineWidth = 1; for (let i = 0; i < 70; i++) { let x = Math.random() * w, v = Math.random() * h; g.beginPath(); g.moveTo(x, v); for (let j = 0; j < 6; j++) g.lineTo(x += (Math.random() - .5) * 26, v += (Math.random() - .3) * 10); g.stroke(); }
      for (let i = 0; i < 900; i++) { const y = Math.random() * h; g.fillStyle = `rgba(96,112,52,${.05 + Math.random() * .14})`; g.fillRect(Math.random() * w, y, 1 + Math.random() * 2, 3 + Math.random() * 9); } // a little dry grass left on it
      g.globalCompositeOperation = 'destination-out'; for (let i = 0; i < 5200; i++) { const l = 1 + Math.random() ** 3 * 13, y = Math.random() * h, left = i % 2; g.fillStyle = `rgba(0,0,0,${.35 + Math.random() * .65})`; g.beginPath(); g.moveTo(left ? 0 : w, y - 1.6); g.lineTo(left ? l : w - l, y); g.lineTo(left ? 0 : w, y + 1.6); g.fill(); } }); // the turf grows over its edges
    const pitch = this.add(new T.PlaneGeometry(3.05, 22.6), flat(0xdedad2, { map: clay, transparent: true, depthWrite: false }), 0, 0.01, PITCH_MID, s, false); pitch.rotation.x = -Math.PI / 2; pitch.receiveShadow = false;
    const line = (x, z, w, d) => { const o = this.add(new T.PlaneGeometry(w, d), new T.MeshBasicMaterial({ color: 0xf5f5f0 }), x, .02, z, s, false); o.rotation.x = -Math.PI / 2; };
    for (const [st, cr] of [[0, -1.22], [-20.12, -18.9]]) { line(0, st, 2.64, .05); line(0, cr, 3.05, .05); for (const x of [-1.32, 1.32]) line(x, (st + cr) / 2, .05, 1.3); }
    this.wickets = [0, -20.12].map(z => { const g = new T.Group(); g.position.z = z; s.add(g); const w = g.wood = mat(0xf0ead8, .4); g.stumps = [-.095, 0, .095].map(x => { const p = new T.Group(); p.position.x = x; g.add(p); this.add(new T.CylinderGeometry(.018, .018, .71, 12), w, 0, .355, 0, p); return p; }); g.bails = [-.05, .05].map(x => { const b = this.add(new T.CylinderGeometry(.011, .011, .1, 8), w, x, .72, 0, g); b.rotation.z = Math.PI / 2; return b; }); return g; });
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
    const seam = canvasTex(256, 128, (g, w, h) => { g.fillStyle = '#fbfaf5'; g.fillRect(0, 0, w, h); g.fillStyle = '#d9d4c6'; g.fillRect(0, h / 2 - 7, w, 14); g.strokeStyle = '#3d6b4a'; g.lineWidth = 1.6; for (const y of [-6, -2, 2, 6]) for (let x = 0; x < w; x += 5) { g.beginPath(); g.moveTo(x, h / 2 + y - 1); g.lineTo(x + 2.6, h / 2 + y + 1); g.stroke(); } });
    this.ball = this.add(new T.SphereGeometry(.052, 32, 24), mat(0xffffff, .28, { emissive: 0x707070, map: seam, emissiveMap: seam }), 0, -5, 0);
    const strip = (n, c, o) => { const g = new T.BufferGeometry(); g.setAttribute('position', new T.BufferAttribute(new Float32Array(n * 6), 3)); const idx = []; for (let i = 0; i < n - 1; i++) { const a = i * 2; idx.push(a, a + 1, a + 2, a + 1, a + 3, a + 2); } g.setIndex(idx); g.setDrawRange(0, 0); const o2 = new T.Mesh(g, new T.MeshBasicMaterial({ color: c, transparent: true, opacity: o, side: T.DoubleSide, depthWrite: false })); o2.frustumCulled = false; s.add(o2); return o2; };
    this.swingTrail = strip(60, 0xd4ff3a, .3); this.ballTrail = new Ribbon(s, 240, .8); this.path = new Ribbon(s, 130, .85); this.path.dash = true;
    this.ghost = this.add(new T.SphereGeometry(.05, 20, 14), new T.MeshBasicMaterial({ color: 0xffffff }), 0, -5, 0, s, false);
    this.fx = new Fx(s);
    this.spark = this.add(new T.RingGeometry(.07, .1, 40), new T.MeshBasicMaterial({ color: 0xffffff, transparent: true, depthWrite: false, side: T.DoubleSide }), 0, -5, 0, s, false); this.spark.visible = false;
    this.mark = this.add(new T.RingGeometry(.07, .1, 32), new T.MeshBasicMaterial({ color: 0xffffff, transparent: true, opacity: .8 }), 0, -5, 0, s, false); this.mark.rotation.x = -Math.PI / 2;
  }
  // the drawn bat to put yours on. on: 0 to 1, how long it has been held there; null takes it away
  target(blade, at, on = 0) {
    if (!this.aimBat) { const g = this.aimBat = new T.Group(), m = this.aimMat = new T.MeshBasicMaterial({ color: 0xffffff, transparent: true, opacity: .5, depthTest: false, side: T.DoubleSide, toneMapped: false, fog: false }), e = this.aimEdge = new T.LineBasicMaterial({ color: 0xffffff, depthTest: false, transparent: true, toneMapped: false, fog: false }); for (const [w, h, d, y] of [[.115, .56, .05, -.39], [.04, .3, .04, .02]]) { const b = new T.BoxGeometry(w, h, d).translate(0, y, 0), q = new T.Mesh(b, m), l = new T.LineSegments(new T.EdgesGeometry(b), e); q.renderOrder = 20; l.renderOrder = 21; g.add(q, l); } this.s.add(g); }
    const g = this.aimBat; g.visible = !!blade; this.wickets[0].visible = !blade; if (!blade) return; const y = V(-blade[0], -blade[1], -blade[2]).normalize(), z = Math.abs(blade[2]) > .7 ? V(0, 1, 0) : V(0, 0, -1); z.addScaledVector(y, -z.dot(y)).normalize(); g.quaternion.setFromRotationMatrix(new T.Matrix4().makeBasis(new T.Vector3().crossVectors(y, z), y, z)); g.position.set(...at);
    this.aimMat.color.setHex(on ? 0xd4ff3a : 0x5ce1ff); this.aimEdge.color.copy(this.aimMat.color); this.aimMat.opacity = on ? .35 + .45 * on : .28 + .1 * Math.sin(performance.now() / 260);
  }
  screen(o) { // { name, score, overs, big, note }
    const key = JSON.stringify(o); if (key === this.was) return; this.was = key; const g = this.big.image.getContext('2d'), w = 768, h = 320, F = (z, k = 800) => `${k} ${z}px "Barlow Condensed", sans-serif`, k = g.createLinearGradient(0, 0, w, h); k.addColorStop(0, '#0a1a38'); k.addColorStop(1, '#050a14'); g.fillStyle = k; g.fillRect(0, 0, w, h); g.textBaseline = 'middle';
    if (o.big) { g.fillStyle = o.out ? '#e0342a' : '#d4ff3a'; g.fillRect(0, 0, w, h); g.fillStyle = o.out ? '#fff' : '#0a0c0e'; g.textAlign = 'center'; g.font = F(210); g.fillText(o.big, w / 2, h / 2 + 12, w - 50); }
    else { g.fillStyle = '#d4ff3a'; g.fillRect(0, 0, w, 78); g.fillStyle = '#0a0c0e'; g.textAlign = 'left'; g.font = F(60); g.fillText((o.name || 'Cricket Swing').toUpperCase(), 28, 43, 470); g.textAlign = 'right'; g.font = F(46, 700); g.fillText(o.overs || '', w - 28, 43, 230); g.fillStyle = '#fff'; g.textAlign = 'left'; g.font = F(180); g.fillText(o.score || '0-0', 28, 178, w - 56); g.fillStyle = '#9fc3ff'; g.font = F(48, 700); g.fillText(o.note || 'Phone is the bat', 30, 282, w - 60); }
    this.big.needsUpdate = true;
  }
  celebrate(runs) { if (runs < 4) return; this.led(runs === 6 ? 'SIX' : 'FOUR'); this.fx.party(runs === 6); }
  pose(blade, face, at) { // first-person view: the same bat, in the same place, without the batter around it
    const y = V(-blade[0], -blade[1], -blade[2]).normalize(), z = V(...face); z.addScaledVector(y, -z.dot(y)).normalize();
    this.bat.quaternion.setFromRotationMatrix(new T.Matrix4().makeBasis(new T.Vector3().crossVectors(y, z), y, z)); this.bat.position.set(...at); this.batOn = true;
  }
  quality(q) { if (q === this.q) return; this.q = q; this.key.castShadow = q !== 'fast'; this.low = q === 'fast' ? 2 : 0; this.fixed = false; this.trial = null; this.dud = this.age = this.sum = this.n = 0; this.resize(); } // fast: a softer picture and only simple shadows
  excite(k) { this.joy.value = Math.max(this.joy.value, k); }
  kick(k) { this.shake = Math.max(this.shake, k); } // a small jolt when the bat meets the ball
  flash(p, u) { const f = this.spark; f.visible = !!p; if (p) { f.position.set(...p); f.lookAt(this.camPos); f.scale.setScalar(.4 + u * 26); f.material.opacity = .8 * (1 - u / .05); } }
  setTrail(list) { // the same ribbon from the batter's real bat: [time, mid-blade, toe]
    const p = this.swingTrail.geometry.attributes.position, n = Math.min(60, list.length), o = list.length - n; for (let i = 0; i < n; i++) { p.setXYZ(i * 2, ...list[o + i][1]); p.setXYZ(i * 2 + 1, ...list[o + i][2]); } p.needsUpdate = true; this.swingTrail.geometry.setDrawRange(0, Math.max(0, (n - 1) * 6));
  }
  setBallTrail(path, upto) { if (!path) { this.ballTrail.set(null); return; } const k = Math.max(1, Math.ceil(upto / 230)), p = []; for (let i = 0; i <= upto; i += k) p.push(path[i]); if (upto % k) p.push(path[upto]); this.ballTrail.set(p, () => ICE, .0026); }
  showPath(d, until = d?.tKeeper) { // the ball's path from the bowler's hand, up to `until` seconds after release
    if (!d) { this.path.set(null); this.setMark(); this.ghost.position.y = -5; return; }
    const p = [], n = 120; let hit = 0; for (let i = 0; i <= n; i++) { const t = until * i / n; if (t <= d.bounce) hit = i; p.push(d.pos(t)); }
    this.path.set(p, i => i <= hit ? ICE : VOLT, .0034); this.path.m.material.opacity = .85; const m = d.pos(d.bounce); until > d.bounce ? this.setMark(m[0], m[2]) : this.setMark();
  }
  setGhost(p) { p ? this.ghost.position.set(...p) : this.ghost.position.set(0, -5, 0); }
  setBall(p) { if (p && this.ballAt) { const dx = p[0] - this.ballAt[0], dz = p[2] - this.ballAt[2], l = Math.hypot(dx, dz); if (l > .001 && l < 4) this.ball.rotateOnWorldAxis(V(dz / l, 0, -dx / l), Math.min(.9, l * 2.2)); } this.ballAt = p && [...p]; p ? this.ball.position.set(...p) : this.ball.position.set(0, -5, 0); this.ball.scale.setScalar(p ? 1 + this.camPos.distanceTo(this.ball.position) * (this.mode === 'follow' ? .06 : this.eyes ? .026 : .012) : 1); } // grows with distance so it stays visible
  setMark(x, z) { this.mark.position.set(x ?? 0, x === undefined ? -5 : .025, z ?? 0); }
  // behind (while batting: see `view`) | replay (from the bowler's side, looking back at the batter) | follow (the ball in the field) | field (setting the field)
  shot(mode, o = {}) { if (mode === 'replay' && mode === this.mode && o.angle !== this.so.angle) this.mode = ''; if (o.late && mode !== this.mode) { const s = {}; this.later = s; setTimeout(() => { if (this.later === s) this.shot(mode, { ...o, late: 0 }); }, o.late * 1000); return; } this.later = null; const cut = mode !== this.mode && (o.behind || (mode !== 'follow' && ['follow', 'field', 'replay', ''].includes(this.mode)) || mode === 'field' || mode === 'replay' || mode === 'setup' || this.mode === 'setup'); this.mode = mode; this.so = o; this.age2 = 0; if (cut) { const [p, l] = this.aim(); this.camPos.copy(p); this.look.copy(l); } }
  aim() {
    const h = this.hand, x = this.shift, z = this.adv, b = this.ball.position, o = this.so || {};
    if (this.mode === 'replay') { // the camera drifts round the batter while time slows down
      const k = smooth(o.away || 0), w = Math.max(-1.05, Math.min(.35, o.near ?? -1)), c = V(-.12 * h + x, .92, -1.35 - z), look = c.clone().lerp(V(b.x, Math.max(.6, b.y), b.z), k * (o.angle === 'top' ? .3 : 1));
      const orbit = (a, r, y) => V(c.x + Math.sin(a) * r * h, y, c.z - Math.cos(a) * r);
      return o.angle === 'front' ? [orbit(.20 + w * .22, 3.7, 1.15), look] : o.angle === 'stumps' ? [V(.42 * h + x * .3, .95 + k * .7, 1.35), look.setY(Math.max(.75, look.y))] : o.angle === 'top' ? [V(c.x + .3 * h, 5.2, c.z + .9), look.setY(.3)] : [orbit(.86 + w * .34, 3.8, 1.25), look];
    }
    if (this.mode === 'field') { const x = this.cam.aspect > 1.1 ? 34 : 0; return [V(x, 82, 36), V(x, 0, -14)]; };
    if (this.mode === 'follow') { const dx = b.x, dz = b.z + 1.4, d = Math.hypot(dx, dz) || 1, k = Math.min(11, d + 4.5), up = 2 + Math.min(4, d * .12); return o.behind ? [V(b.x * .4 + 1.5 * h, 2.3, Math.min(-6, b.z - 14)), V(b.x, Math.max(.5, b.y * .8), b.z)] : [V(b.x - dx / d * k + dz / d * 2.2, up + b.y * .25, b.z - dz / d * k - dx / d * 2.2), V(b.x, Math.max(.7, b.y * .85), b.z)]; }
    if (this.mode === 'setup') return [V(.34 * h + x, 1.62, 1.55 - z), V(.12 * h + x, .86, -1.1 - z)]; // close behind the bat, to see exactly where it is
    if (this.view === 'behind') return this.fall ? [V(1.1 * h, 1.9, 4.2), V(0, .5, -2.5)] : [V(.62 * h + x * .8, 2.1, 3.35 - z * .75), V(.16 * h + x * .5, .38, -7 - z * .5)];
    if (this.view === 'side') return [V(4.1 * h + x, 1.45, -1.9 - z * .8), V(x, .95, -1.6 - z)];
    if (this.fall) return [V(1.1 * h, 1.7, 3.1), V(0, .5, -2.5)];
    return [V(-.16 * h + x, 1.60, .12 - z), V(.02 * h + x * .85, .52, -3.1 - z)];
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
    this.pace(dt); this.crowd.value += dt; this.board.offset.x += dt * .006; if (this.ledUntil && performance.now() > this.ledUntil) this.led(''); this.fx.update(Math.min(dt, .05), this.canvas.height * .95); this.joy.value *= Math.exp(-dt * .5);
    { const w = this.wickets[0].wood, on = this.fall && (performance.now() - this.fall) % 260 < 170; w.emissive.setRGB(on ? 1.6 : 0, on ? .05 : 0, on ? .02 : 0); }
    if (this.fall) { const t = Math.min(1.1, (performance.now() - this.fall) / 1000), w = this.wickets[0]; w.stumps.forEach((s, i) => { s.rotation.x = Math.min(1.35, t * [2.2, 4, 1.6][i]); s.rotation.z = [.3, 0, -.25][i] * Math.min(1, t * 3); }); w.bails.forEach((b, i) => { b.position.set((i ? 1 : -1) * (.05 + t * .7), Math.max(.012, .72 + 2.4 * t - 4.9 * t * t), t * 1.6); b.rotation.x = t * 14; }); }
    this.age2 = (this.age2 || 0) + dt; const [pos, look] = this.aim(), f = this.mode === 'follow'; this.camPos.lerp(pos, 1 - Math.exp(-dt * (f ? Math.min(3.2, .6 + this.age2 * 3) : 5))); this.look.lerp(look, 1 - Math.exp(-dt * (f ? 9 : 5)));
    const rep = this.mode === 'replay'; if (rep !== !!this.off || (rep && this.off !== this.canvas.width)) { const W = this.canvas.width, H = this.canvas.height; this.off = rep ? W : 0; rep ? this.cam.setViewOffset(W, H, 0, H * .13, W, H) : this.cam.clearViewOffset(); } // in a replay the numbers sit at the bottom, so lift the action clear of them
    this.cam.position.copy(this.camPos); if (this.shake > .01) { const t = performance.now() / 1000, j = this.shake * .035; this.cam.position.x += Math.sin(t * 71) * j; this.cam.position.y += Math.sin(t * 93 + 1) * j; this.shake *= Math.exp(-dt * 9); } this.cam.lookAt(this.look); this.eyes = this.view === 'eyes' && this.mode === 'behind' && !this.fall; const wide = this.eyes ? 82 : this.cam.aspect < 1 ? 64 : 52; if (Math.abs(this.cam.fov - wide) > .01) { this.cam.fov = wide; this.cam.updateProjectionMatrix(); } this.bat.visible = this.batOn && !this.batter && this.mode === 'behind'; if (this.batter) { this.batter.visible = this.batOn && this.mode !== 'field'; this.batter.headless = this.eyes; } this.swingTrail.visible = this.batOn && !['follow', 'field'].includes(this.mode); this.ballTrail.face(this.camPos); this.path.face(this.camPos); this.r.render(this.s, this.cam);
  }
}
