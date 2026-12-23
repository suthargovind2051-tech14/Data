// The fielding side: model loading, the bowler's run-up, and running, catching, jumping, diving, sliding and throwing.
import { ran } from './field.js';
const T = window.THREE, H = window.Human3D, PI = Math.PI, { smooth, clamp } = H, V = (x, y, z) => new T.Vector3(x, y, z);
export const BOWL_X = 0.42, BOWL_Z = -20.12;

/* ---------- model ---------- */
const NOISE = 'float h21(vec2 p){p=fract(p*vec2(123.34,456.21));p+=dot(p,p+45.32);return fract(p.x*p.y);}\nfloat vn(vec2 p){vec2 i=floor(p),f=fract(p);f=f*f*(3.-2.*f);return mix(mix(h21(i),h21(i+vec2(1,0)),f.x),mix(h21(i+vec2(0,1)),h21(i+vec2(1,1)),f.x),f.y);}\n';
const BUMP = 'vec3 bump(vec3 nn, float h, float k){ vec3 dx = dFdx(-vViewPosition), dy = dFdy(-vViewPosition); vec3 n = nn, r1 = cross(dy, n), r2 = cross(n, dx); float det = dot(dx, r1); vec3 g = sign(det) * (dFdx(h) * r1 + dFdy(h) * r2); return normalize(abs(det) * n - k * g); }\nfloat crease(vec2 p){ float a = vn(p), b = vn(p * vec2(1.9, 1.7) + 7.3); return pow(1. - abs(2. * a - 1.), 2.2) * .7 + pow(1. - abs(2. * b - 1.), 2.6) * .4; }\n';
export function cloth(key, o, code, normal) {
  const { plain, uni, even, ...q } = o, m = plain ? new T.MeshLambertMaterial({ color: 0xffffff, side: T.DoubleSide, ...q }) : new T.MeshStandardMaterial({ color: 0xffffff, roughness: 0.86, side: T.DoubleSide, envMapIntensity: 0.8, ...q });
  m.onBeforeCompile = s => {
    if (uni) { Object.assign(s.uniforms, uni); s.fragmentShader = Object.keys(uni).map(k => `uniform float ${k};\n`).join('') + s.fragmentShader; }
    s.vertexShader = 'varying vec3 vRest; varying float vAo; attribute vec4 ao;\n' + s.vertexShader.replace('#include <begin_vertex>', '#include <begin_vertex>\nvRest = position; vAo = ' + (even ? '1.' : 'mix(1., ao.y, .92)') + ';');
    s.fragmentShader = 'varying vec3 vRest; varying float vAo;\n' + NOISE + s.fragmentShader.replace('void main() {', (normal ? BUMP : '') + 'void main() {').replace('#include <map_fragment>', '#include <map_fragment>\nvec3 r = vRest; float ax = abs(r.x);\n' + code)
      .replace('#include <normal_fragment_maps>', '#include <normal_fragment_maps>\n' + (normal || '')).replace('#include <aomap_fragment>', '#include <aomap_fragment>\nreflectedLight.indirectDiffuse *= vAo; reflectedLight.indirectSpecular *= vAo; reflectedLight.directDiffuse *= mix(1., vAo, .35);\n');
  };
  m.customProgramCacheKey = () => key; return m;
}
function kit(skinMap, env) {
  const k = '', m = {}, n = s => s;
  m.skin = [0xffffff, 0xd2ab8c, 0xa67c5e].map(c => cloth('skin' + k, { map: skinMap, color: c, roughness: 0.52, side: T.FrontSide }, '')); // three skin tones
  m.shirt = cloth('shirt' + k, {}, 'if (r.y < 1.046 && ax < .23) discard; vec3 c = vec3(.80,.145,.022); float side = smoothstep(.004,-.004, ax < .235 ? .150 - ax + .30 * max(0., abs(r.z - .02) - .055) : 1.); c = mix(c, vec3(.012,.026,.075), side * smoothstep(1.36,1.33,r.y)); float u = dot(vec3(ax,r.y,r.z) - vec3(.184,1.496,.019), vec3(.662,-.749,.014)); c = mix(c, vec3(.012,.026,.075), step(.18,ax) * smoothstep(.180,.184,u)); diffuseColor.rgb = c * (.93 + .10 * vn(r.xy * 500.));',
    n('vec3 q = vRest; float aa = atan(q.x, q.z - .01); float tw = smoothstep(1.30, 1.08, q.y); float hh = mix(crease(vec2(aa * 2.6 + q.y * 3.5, q.y * 7. + aa * 1.3)) * (.45 + .55 * tw), crease(vec2(q.y * 13. + q.x * 9., q.z * 9.)), step(.215, abs(q.x))); normal = bump(normal, hh * .0062, 1.);'));
  m.trousers = cloth('trousers' + k, {}, 'vec3 c = vec3(.014,.030,.085); float cx = r.y > .53 ? mix(.158,.124,(r.y - .53) / .46) : mix(.211,.158,(r.y - .08) / .45); c = mix(c, vec3(.80,.145,.022), step(cx + .02, ax) * smoothstep(.013,.011, abs(r.z - .005 - .03 * smoothstep(.2,.9,r.y)))); diffuseColor.rgb = c * (.92 + .12 * vn(r.xy * 500.));',
    n('vec3 q = vRest; float sx = q.x < 0. ? -1. : 1.; float aa = atan(q.x - sx * .16, q.z); float hh = crease(vec2(aa * 1.4 + q.y * 2., q.y * 6. + aa * .8)) * .55 + exp(-pow((q.y - .56) / .10, 2.)) * crease(vec2(aa * 1.6 + 3., q.y * 21. + aa)); normal = bump(normal, hh * .0058, 1.);'));
  m.shoes = cloth('shoes' + k, { roughness: 0.55 }, 'diffuseColor.rgb = mix(vec3(.80,.81,.80), vec3(.035,.05,.10), smoothstep(.024,.022,r.y));');
  m.pads = cloth('pads' + k, { roughness: 0.62 }, 'diffuseColor.rgb = vec3(.80,.80,.775);'); m.straps = cloth('pads' + k, { roughness: .8 }, 'diffuseColor.rgb = vec3(.80,.80,.775);');
  m.gloves = cloth('gloves' + k, { roughness: 0.68 }, 'diffuseColor.rgb = vec3(.62,.30,.05);');
  m.cap = cloth('cap' + k, {}, 'vec3 c = vec3(.012,.026,.075); c = mix(c, vec3(.80,.145,.022), smoothstep(.007,.005,length(r - vec3(0.,1.881,.05)) - .004)); diffuseColor.rgb = c;');
  m.hair = cloth('hair' + k, { roughness: 0.62, side: T.FrontSide }, 'if (r.y > 1.802 + .012 * step(r.z, .0)) discard; diffuseColor.rgb = vec3(.004,.003,.003);');
  for (const x of Object.values(m)) for (const y of [x].flat()) y.envMap = env;
  return m;
}
export function simplify(g, cell) { // far-away version: snap corners to a coarse grid and drop triangles that vanish
  const p = g.attributes.position.array, src = g.index.array, seen = new Map(), rep = new Uint32Array(p.length / 3), out = [];
  for (let i = 0; i < rep.length; i++) { const k = Math.round(p[i * 3] / cell) + ',' + Math.round(p[i * 3 + 1] / cell) + ',' + Math.round(p[i * 3 + 2] / cell); if (!seen.has(k)) seen.set(k, i); rep[i] = seen.get(k); }
  for (let i = 0; i < src.length; i += 3) { const a = rep[src[i]], b = rep[src[i + 1]], c = rep[src[i + 2]]; if (a !== b && b !== c && a !== c) out.push(a, b, c); }
  const o = new T.BufferGeometry(); for (const k in g.attributes) o.setAttribute(k, g.attributes[k]); o.setIndex(out); o.boundingSphere = g.boundingSphere; return o;
}
// One small mesh for a player far away: all parts merged, plain colours painted on, about a tenth of the triangles.
export const PAINT = { helmet: () => [.05, .12, .42], skin: (x, y, z, t) => t, hands: (x, y, z, t) => t, gloves: () => [.62, .30, .05], pads: () => [.8, .8, .775], straps: () => [.8, .8, .775], shoes: (x, y) => y < .023 ? [.035, .05, .1] : [.8, .81, .8], hair: () => [.004, .003, .003], cap: () => [.012, .026, .075], trousers: () => [.014, .03, .085],
  shirt: (x, y, z) => { const a = Math.abs(x); return (a < .235 ? a > .15 + .3 * Math.max(0, Math.abs(z - .02) - .055) : (a - .184) * .662 - (y - 1.496) * .749 > .18) && y < 1.36 ? [.012, .026, .075] : [.80, .145, .022]; } };
export function merge(lo, parts, tone, paint = PAINT) {
  const P = [], N = [], C = [], SI = [], SW = [], I = [];
  for (const n of parts) { const g = lo[n], a = g.attributes, map = new Map(), keep = i => !(n === 'shirt' && a.position.getY(i) < 1.046 && Math.abs(a.position.getX(i)) < .23) && !(n === 'hair' && a.position.getY(i) > 1.805);
    const at = i => { if (map.has(i)) return map.get(i); const k = P.length / 3, x = a.position.getX(i), y = a.position.getY(i), z = a.position.getZ(i), nb = a.normal.data.array; P.push(x, y, z); N.push(nb[i * 4] / 127, nb[i * 4 + 1] / 127, nb[i * 4 + 2] / 127); C.push(...paint[n](x, y, z, tone)); for (let j = 0; j < 4; j++) { SI.push(a.skinIndex.array[i * 4 + j]); SW.push(a.skinWeight.array[i * 4 + j]); } map.set(i, k); return k; };
    const q = g.index.array; for (let i = 0; i < q.length; i += 3) if (keep(q[i]) || keep(q[i + 1]) || keep(q[i + 2])) I.push(at(q[i]), at(q[i + 1]), at(q[i + 2])); }
  const g = new T.BufferGeometry(); g.setAttribute('position', new T.Float32BufferAttribute(P, 3)); g.setAttribute('normal', new T.Float32BufferAttribute(N, 3)); g.setAttribute('color', new T.Float32BufferAttribute(C, 3)); g.setAttribute('skinIndex', new T.BufferAttribute(new Uint8Array(SI), 4)); g.setAttribute('skinWeight', new T.BufferAttribute(new Uint8Array(SW), 4, true)); g.setIndex(I); g.boundingSphere = lo.skin.boundingSphere; return g;
}
export async function loadPlayers(renderer, base = '/players/') {
  const get = async (n, kind) => { const r = await fetch(base + n); if (!r.ok) throw new Error(n + ' missing'); return r[kind](); };
  const [meta, buf, envB, skin] = await Promise.all([get('player.json', 'json'), get('player.bin', 'arrayBuffer'), get('env_dusk.bin', 'arrayBuffer'), new T.TextureLoader().loadAsync(base + 'skin.jpg')]);
  skin.encoding = T.sRGBEncoding; skin.anisotropy = 4; const hi = {}, lo = {}, ball = new T.Sphere(V(0, 1, 0), 2.6);
  for (const p of meta.parts) {
    const g = new T.BufferGeometry(), nb = new T.InterleavedBuffer(new Int8Array(buf, p.nor, p.nv * 4), 4);
    g.setAttribute('position', new T.BufferAttribute(new Float32Array(buf, p.pos, p.nv * 3), 3)); g.setAttribute('normal', new T.InterleavedBufferAttribute(nb, 3, 0, true)); g.setAttribute('uv', new T.BufferAttribute(new Float32Array(buf, p.uv, p.nv * 2), 2));
    g.setAttribute('skinIndex', new T.BufferAttribute(new Uint8Array(buf, p.si, p.nv * 4), 4)); g.setAttribute('skinWeight', new T.BufferAttribute(new Uint8Array(buf, p.sw, p.nv * 4), 4, true));
    g.setIndex(new T.BufferAttribute(p.nv > 65535 ? new Uint32Array(buf, p.idx, p.ni) : new Uint16Array(buf, p.idx, p.ni), 1)); g.setAttribute('ao', new T.BufferAttribute(new Uint8Array(buf, p.ao, p.nv * 4), 4, true));
    g.boundingSphere = ball; hi[p.name] = g; if (['blade', 'handle', 'grille'].includes(p.name)) continue; lo[p.name] = simplify(g, p.name === 'hands' || p.name === 'gloves' ? .02 : .034);
  }
  const s = new Uint16Array(envB), w = 256, h = 128, o = new Uint16Array(w * h * 4); for (let y = 0; y < h; y++) for (let x = 0; x < w; x++) { const i = ((h - 1 - y) * w + x) * 3, j = (y * w + x) * 4; o[j] = s[i]; o[j + 1] = s[i + 1]; o[j + 2] = s[i + 2]; o[j + 3] = 15360; }
  const e = new T.DataTexture(o, w, h, T.RGBAFormat, T.HalfFloatType); e.mapping = T.EquirectangularReflectionMapping; e.magFilter = e.minFilter = T.LinearFilter; e.needsUpdate = true;
  const pm = new T.PMREMGenerator(renderer), env = pm.fromEquirectangular(e).texture; pm.dispose(); e.dispose();
  return { meta, geo: hi, lo, mats: kit(skin, env), far: new T.MeshLambertMaterial({ vertexColors: true, side: T.DoubleSide }) };
}

/* ---------- poses (rig space: facing +z, left = +x) ---------- */
const EL = [.5, .1, -.9], ER = [-.5, .1, -.9];
export const STAND = { pel: [0, .965, 0], pr: [0, .02, 0], ch: [0, .05, 0], fl: [.13, .02, .15, 0, 0], fr: [-.13, -.02, -.15, 0, 0], al: [.24, -.97, .08, .94, 0], ar: [-.24, -.97, .08, .94, 0], el: EL, er: ER };
const READY = { pel: [0, .74, -.14], pr: [0, .35, 0], ch: [0, .80, 0], fl: [.29, .04, .3, .1, 0], fr: [-.29, 0, -.3, .1, 0], al: [.02, -.85, .5, .78, 0], ar: [-.02, -.85, .5, .78, 0], el: [.8, 0, -.5], er: [-.8, 0, -.5] };
const SQUAT = { pel: [0, .50, -.16], pr: [0, .25, 0], ch: [0, .62, 0], fl: [.30, .06, .4, .25, 0], fr: [-.30, .02, -.4, .25, 0], al: [-.12, -.55, .8, .72, 0], ar: [.12, -.55, .8, .72, 0], el: [.8, -.2, -.3], er: [-.8, -.2, -.3] };
const REACH = { ...STAND, pel: [0, .93, 0], ch: [0, -.05, 0], fl: [.2, .12, .2, 0, 0], fr: [-.2, -.12, -.2, .2, 0], el: [.8, -.4, 0], er: [-.8, -.4, 0] };
const BEND = { ...STAND, pel: [0, .60, -.1], pr: [0, .55, 0], ch: [0, 1.15, 0], fl: [.2, .28, .1, 0, 0], fr: [-.18, -.30, -.3, .7, 0], el: [.8, .2, -.4], er: [-.8, .2, -.4] };
const AIR = { ...STAND, pel: [0, .97, 0], pr: [0, -.05, 0], ch: [0, -.12, 0], fl: [.12, -.06, .1, .8, .03], fr: [-.12, -.22, -.1, .9, .16], el: [.8, -.2, -.2], er: [-.8, -.2, -.2] };
const DIVE = { ...AIR, pel: [0, 1.0, 0], ch: [0, -.16, 0], fl: [.10, -.08, .1, 1.0, -.10], fr: [-.10, -.14, -.1, 1.0, -.06] };
const SLIDE = { ...STAND, pel: [0, .17, -.12], pr: [0, -.25, 0], ch: [0, .62, 0], fl: [.14, .70, .1, -.3, 0], fr: [-.26, .20, -.9, .5, 0], el: [.8, 0, -.5], er: [-.8, 0, -.5] };
const CHEER = { ...STAND, ch: [0, -.1, 0], al: [.32, .92, .12, .93, 0], ar: [-.32, .92, .12, .93, 0], el: [.9, 0, .2], er: [-.9, 0, .2] };
const COCK = { ...STAND, pel: [0, .92, -.06], pr: [-.7, 0, 0], ch: [-1.0, -.12, .05], fl: [.12, .42, -.1, -.1, .03], fr: [-.14, -.22, -1.1, 0, 0], al: [.25, .25, .9, .85, 0], ar: [-.75, .25, -.6, .7, 0], er: [-.6, -.6, -.4] };
const THROW = { ...STAND, pel: [0, .90, .16], pr: [.35, .15, 0], ch: [.6, .45, -.2], fl: [.12, .42, -.1, 0, 0], fr: [-.14, -.25, -.4, .9, 0], al: [.4, -.7, -.4, .6, 0], ar: [.05, .15, .98, .97, 0], er: [-.8, .2, -.2] };
const KEYS = ['pel', 'pr', 'ch', 'fl', 'fr', 'al', 'ar', 'el', 'er'];
export { mix as blend };
const mix = (a, b, w) => { const o = {}; for (const k of KEYS) o[k] = a[k].map((x, i) => x + (b[k][i] - x) * w); return o; };
export function gait(ph, v) { // running at v m/s; ph advances by pi each step
  const e = clamp(v / 7, 0, 1), a = (.95 + .09 * v) * .3, leg = (off, sx) => { const u = ((ph / (2 * PI) + .15 + off) % 1 + 1) % 1;
    if (u < .3) { const s = u / .3; return [sx, a - 2 * a * s, 0, .75 * e * s ** 2.2, 0]; }
    const s = (u - .3) / .7, m = smooth(s) * .6 + s * .4; return [sx, -a + 2 * a * m, 0, e * (.75 * (1 - smooth(s * 1.25)) + .45 * Math.sin(PI * Math.min(1, s * 1.25)) ** 2 - .22 * smooth((s - .7) / .3)), .42 * e * Math.sin(PI * s ** .75) ** 1.1]; };
  const sw = Math.cos(ph), arm = (g, s) => [g * .22 - g * .2 * Math.max(0, s), -.72 + .1 * Math.abs(s), .1 + .72 * s * e, .7 - .05 * s, 0], r = arm(-1, sw), l = arm(1, -sw);
  return mix(STAND, { pel: [0, .90 - .03 * Math.cos(2 * ph), 0], pr: [-.14 * sw, .12, -.03 * sw], ch: [.22 * sw, .24, 0], fl: leg(0, .09), fr: leg(.5, -.09), al: l, ar: r, el: [.25, -l[2], l[1]], er: [-.25, -r[2], r[1]] }, clamp(v / 2.2, 0, 1));
}

/* ---------- shadows ---------- */
// At night there are four towers, so everyone has four faint shadows and a darker spot at their feet.
export function shade(near = .42, far = .2) {
  const c = document.createElement('canvas'); c.width = c.height = 256; const g = c.getContext('2d'), spot = (r, a) => { const k = g.createRadialGradient(0, 0, 0, 0, 0, r); k.addColorStop(0, `rgba(0,6,2,${a})`); k.addColorStop(.55, `rgba(0,6,2,${a * .5})`); k.addColorStop(1, 'rgba(0,6,2,0)'); g.fillStyle = k; g.beginPath(); g.arc(0, 0, r, 0, 7); g.fill(); };
  g.translate(128, 128); for (const [x, z] of [[-70, -68], [70, -68], [-70, 68], [70, 68]]) { g.save(); g.rotate(Math.atan2(-z, -x)); g.translate(54, 0); g.scale(3.6, 1); spot(17, far); g.restore(); } spot(25, near);
  return { blob: new T.MeshBasicMaterial({ map: new T.CanvasTexture(c), transparent: true, depthWrite: false }), disc: new T.PlaneGeometry(5.4, 5.4).rotateX(-PI / 2) };
}

/* ---------- the team ---------- */
export class Team {
  constructor(scene, A) {
    this.A = A; this.m = new H.BowlMotion(); this.t = 0; this.frame = 0; const cache = {};
    const { blob, disc } = shade();
    this.men = Array.from({ length: 11 }, (_, i) => {
      const keeper = i === 9, parts = ['skin', keeper ? 'gloves' : 'hands', 'shirt', 'trousers', 'shoes', 'hair', 'cap', ...(keeper ? ['pads', 'straps'] : [])], tone = [0, 1, 2, 1, 0, 2, 1, 0, 1, 2, 1][i], mats = { ...A.mats, skin: A.mats.skin[tone], hands: A.mats.skin[tone] };
      const rig = new H.Rig(A, { parts, mats }), key = tone + (keeper ? 'k' : ''), geo = cache[key] ||= merge(A.lo, parts, [[.46, .235, .15], [.31, .11, .05], [.19, .05, .02]][tone]), far = new T.SkinnedMesh(geo, A.far), sh = new T.Mesh(disc, blob); far.bind(rig.skel, new T.Matrix4()); rig.root.add(far); scene.add(rig.root, sh);
      for (const x of Object.values(rig.mesh)) { x.frustumCulled = true; x.receiveShadow = false; x.castShadow = i > 8; }
      return { i, rig, far, sh, fine: null, keeper, bowler: i === 10, x: 0, z: 0, yaw: 0, y: 0, lean: 0, cur: { ...STAND }, ph: i, hand: V(0, 0, 0), seed: i * 1.7 };
    });
  }
  dur(d) { return this.lead(d).ramp + (this.m.k.tR - this.lead(d).t0) / (d.spin ? .92 : 1); } // seconds from the first step to release
  lead(d) { return d.spin ? { t0: .86, ramp: 1.1 } : { t0: 0, ramp: 1.4 }; }
  place(list) { this.list = list; list.forEach((f, i) => { const m = this.men[i]; m.home = f; m.x = f.x; m.z = f.z; m.yaw = Math.atan2(-f.x, -1 - f.z); m.y = m.lean = 0; m.cur = { ...STAND }; m.carry = false; m.free = false; }); }
  // c: { mode: stand|run|live|field, tb: seconds since the run-up began, d, u: seconds since contact, since: seconds since release, res, ball, cheer }
  update(dt, c, cam) {
    if (!this.list) return; this.t += dt; this.frame++; this.holder = null;
    for (const m of this.men) {
      const dist = Math.hypot(cam.x - m.x, cam.z - m.z), fine = dist < (m.fine ? 15 : 13) && !this.slow; if (fine !== m.fine) { m.fine = fine; m.far.visible = !fine; for (const x of Object.values(m.rig.mesh)) x.visible = fine; }
      m.rig.root.visible = (dist > 1.8 || c.mode === 'field') && !(m.keeper && cam.z > m.z - .5 && cam.z < 6 && Math.abs(cam.x) < 2.5 && c.mode !== 'field'); // never stand inside the camera or between it and the batter
      const calm = !m.bowler && !m.keeper && !fine && (c.mode === 'stand' || (c.mode === 'field' && !m.moving && !c.res.events.some(e => e.who === m.i))); if (calm && (this.frame + m.i) % 3) continue; // someone just standing there doesn't need every frame
      const step = calm ? dt * 3 : dt; m.bowler && c.mode !== 'field' && !m.free ? this.bowl(m, c) : this.man(m, c, step);
      m.sh.position.set(m.px, .015, m.pz); m.sh.scale.setScalar(m.lean > .8 ? 1.4 : 1);
    }
  }
  solve(m, pose, ball, tw, look = ball) {
    const r = m.rig.root; r.updateMatrixWorld(true); pose.tgt = null; if (look) pose.look = r.worldToLocal(V(...look)); if (ball && tw > 0) { pose.tgt = r.worldToLocal(V(...ball)); pose.tw = tw; }
    m.rig.solve(pose); m.rig.ballInHand(m.hand); r.localToWorld(m.hand); m.px = m.x; m.pz = m.z;
  }
  bowl(m, c) { // run-up, delivery and follow-through
    const M = this.m, r = m.rig.root, d = c.d, L = this.lead(d || {}), rate = d?.spin ? .92 : 1; r.position.set(BOWL_X, 0, BOWL_Z); r.quaternion.identity(); m.y = m.lean = 0;
    const s = c.mode === 'run' ? c.tb : c.mode === 'live' ? this.dur(d) + c.since : 0, t = L.t0 + Math.max(0, s - L.ramp) * rate, full = M.v * L.ramp / 2; let pose, w = 0;
    if (s < L.ramp + .25) { const v = M.v * Math.min(1, s / L.ramp), left = s < L.ramp ? full - M.v * s * s / (2 * L.ramp) : 0, z = s < L.ramp ? M.pz(L.t0) - left : M.pz(t); pose = gait(s < L.ramp ? M.phase(L.t0) - left / M.len * PI : M.phase(t), v); pose = { ...pose, pel: [pose.pel[0], pose.pel[1], pose.pel[2] + z], fl: pose.fl.slice(), fr: pose.fr.slice() }; pose.fl[1] += z; pose.fr[1] += z; if (s === 0) { pose.ar = [-.1, -.5, .8, .55, 0]; } w = 1; }
    if (s > L.ramp) { const p = M.pose(t, V(-.3, .9, 19.5)); if (w) pose = mix(pose, p, smooth((s - L.ramp) / .25)); else pose = p; }
    if (t > M.k.tR + 1.6) { m.free = true; }
    const [px, py, pz] = pose.pel; pose = { ...pose, hold: t < M.k.tR + .05, drop: .06, pel: [0, py, 0], fl: pose.fl.slice(), fr: pose.fr.slice() }; for (const q of [pose.fl, pose.fr]) { q[0] -= px; q[1] -= pz; }
    m.x = BOWL_X + px; m.z = BOWL_Z + pz; m.yaw = 0; r.position.set(m.x, 0, m.z); m.cur = mix(pose, pose, 0); this.solve(m, pose, null, 0, c.mode === 'live' && c.ball ? c.ball : [0, 1.1, 0]);
    if (c.mode !== 'live') this.holder = m;
  }
  man(m, c, dt) {
    const f = m.home, u = c.u, ball = c.ball, e = c.mode === 'field' && c.res.events.find(e => e.who === m.i && (e.kind === 'catch' || e.kind === 'stop' || u < e.t + .75));
    if (m.bowler) m.free = true;
    let gx = m.x, gz = m.z, pose = null, look = ball || [0, 1, -1], tgt = ball, tw = 0, lean = 0, y = 0, rate = 14, face = null, v = 0, exact = false;
    const T0 = this.t + m.seed; m.moving = false;
    if (e) {
      const [bx, by, bz] = e.p, dx = bx - e.start[0], dz = bz - e.start[1], d = Math.hypot(dx, dz) || .001, ux = dx / d, uz = dz / d, k = u - e.t, off = { stand: .42, jump: .22, pick: .5, slide: .75, dive: Math.min(2, Math.max(.6, d)) }[e.mode];
      const goal = Math.max(0, d - off), need = ran(e.t - e.react) || 1, s = goal * Math.min(1, ran(u - e.react) / Math.min(need, Math.max(goal, .01))); exact = true;
      gx = e.start[0] + ux * s; gz = e.start[1] + uz * s; v = s < goal - .01 && u > e.react ? Math.min(7, ran(u - e.react + .02) * 50 - ran(u - e.react) * 50) : 0; tw = 0;
      const dir = Math.atan2(ux, uz), lead = { stand: .32, jump: .34, dive: .3, pick: .3, slide: .42 }[e.mode], w = smooth((k + lead) / lead); if (v > .8 || e.mode === 'dive' || e.mode === 'slide') face = dir;
      const up = e.kind === 'catch' ? 1 : 0, h = Math.max(.02, d - s);
      if (e.mode === 'stand' || e.mode === 'jump') { pose = w > 0 ? (by < .7 ? BEND : by < 1.25 ? { ...REACH, pel: [0, .82, -.05], ch: [0, .3, 0] } : REACH) : null; tw = w * (k < .45 ? 1 : 1 - smooth((k - .45) / .3)); if (e.mode === 'jump') { const j = 1 - ((k + .02) / .3) ** 2; if (j > 0) { y = j * (Math.max(0, by - 2.2) + .22); pose = AIR; } } tgt = k > 0 ? [bx - ux * .18, Math.min(by, 1.35), bz - uz * .18] : e.p; if (e.mode === 'jump' && k < .15) tgt = e.p; }
      if (e.mode === 'dive') { const th = Math.min(1.45, Math.atan2(h, Math.max(.12, by - .1))), slip = .7 * (1 - Math.exp(-Math.max(0, k) * 4)), rise = smooth((k - 1) / .7); pose = w > 0 ? (rise > .3 ? (rise > .8 ? STAND : BEND) : DIVE) : null; lean = k < 0 ? th * w : (th + (1.5 - th) * smooth(k / .16)) * (1 - rise); y = (k < 0 ? .16 * Math.sin(PI * w * .8) : .13) * (1 - rise); gx += ux * slip; gz += uz * slip; tw = w * (1 - smooth((k - .9) / .4)); tgt = k > 0 ? [bx + ux * slip, .14, bz + uz * slip] : e.p; rate = 20; }
      if (e.mode === 'pick') { pose = w > 0 && k < .28 ? BEND : null; tw = k < 0 ? w : 1 - smooth((k - .05) / .2); tgt = e.p; }
      if (e.mode === 'slide') { const slip = .55 * (1 - Math.exp(-Math.max(0, k) * 5)), rise = smooth((k - .45) / .4); pose = w > 0 && rise < .5 ? SLIDE : null; gx += ux * slip; gz += uz * slip; tw = k < 0 ? w : 1 - smooth((k - .3) / .2); tgt = [bx + ux * Math.min(slip, .5), .1, bz + uz * Math.min(slip, .5)]; }
      if (k > 0 && (e.kind === 'catch' || e.kind === 'stop')) {
        const th = c.res.throwAt; if (!(th && u > th)) { this.holder = m; this.both = tw > .3; }
        if (th && u > th - .42 && u < th + .32) { pose = u < th - .08 ? COCK : THROW; const q = c.res.to; face = Math.atan2(q[0] - gx, q[2] - gz); tw = 0; rate = 22; lean = 0; y = 0; }
        if (up && k > (e.mode === 'dive' ? 1.7 : .7)) { pose = CHEER; tw = 0; y = Math.abs(Math.sin(k * 7)) * .14; look = [0, 2, -10]; }
      }
      if (e.mode === 'stand' && v < .8) face = Math.atan2(bx - gx, bz - gz) || dir;
    } else if (c.mode === 'field') { // not in the play: cover the stumps, chase, or watch
      let go = null; const r = c.res, end = r.path[r.path.length - 1];
      if (c.cheer) { pose = CHEER; y = Math.abs(Math.sin(T0 * 7)) * .12; }
      else if (r.to && ((m.keeper && r.to[2] === 0) || (m.bowler && r.to[2] < -9))) { go = m.keeper ? [r.to[0] + .1, .75] : [.1, r.to[2] - .75]; if (u > r.back - .3) { tw = smooth((u - r.back + .3) / .3); tgt = u > r.back ? r.to : ball; pose = REACH; } if (u > r.back) this.holder = m; }
      else if (!r.out && u > .35 && u < r.end - .5) { const D = this.list.map((q, i) => [Math.hypot(q.x - end[0], q.z - end[2]), i]).filter(q => q[1] !== r.events.at(-1)?.who && q[1] < 9).sort((a, b) => a[0] - b[0]); if (D[0]?.[1] === m.i || D[1]?.[1] === m.i) { const k = Math.max(0, 1 - 5 / (D[0][0] || 1)); go = [f.x + (end[0] - f.x) * k, f.z + (end[2] - f.z) * k]; } }
      if (go) { const dx = go[0] - m.x, dz = go[1] - m.z, d = Math.hypot(dx, dz), sp = Math.min(6, d * 3); if (d > .1) { gx = m.x + dx / d * Math.min(d, sp * dt); gz = m.z + dz / d * Math.min(d, sp * dt); v = sp; if (sp > 1) face = Math.atan2(dx, dz); } }
      if (!pose && v < .5) pose = u < .6 ? READY : STAND;
    } else if (m.keeper) {
      const up = c.mode === 'live' ? smooth((c.since - c.d.bounce + .1) / .3) : 0, p = c.d && c.d.pos(c.d.tKeeper), low = c.mode === 'run' || c.mode === 'live'; pose = low ? mix(SQUAT, READY, up) : STAND;
      if (c.mode === 'live') { const k = smooth((c.since - c.d.tKeeper + .4) / .4); gx = f.x + (p[0] - f.x) * k * .8; tw = k; tgt = c.since > c.d.tKeeper ? p : ball; if (c.pad) tw = 0; if (c.since > c.d.tKeeper && !c.d.hitsStumps && !c.pad) this.holder = m; if (c.cheer) { pose = CHEER; tw = 0; y = Math.abs(Math.sin(T0 * 7)) * .12; } gz = f.z + .28; }
      else gz = f.z + .28;
    } else { const near = c.mode === 'run' ? smooth((c.tb - this.dur(c.d) + 1.3) / .7) : c.mode === 'live' ? 1 : 0; pose = mix(STAND, READY, near); if (c.cheer) { pose = CHEER; y = Math.abs(Math.sin(T0 * 7)) * .12; } }
    m.moving = v > .2 || !!c.cheer; if (!pose || (v > .8 && !tw)) { m.ph += v * dt / (.95 + .09 * v) * PI; const g = gait(m.ph, v); pose = pose && v < .8 ? pose : g; rate = Math.max(rate, 26); }
    const sway = v < .5 && !tw ? Math.sin(T0 * 1.6) * .006 : 0, k = 1 - Math.exp(-dt * rate); m.cur = mix(m.cur, pose, k); const out = { ...m.cur, pel: [m.cur.pel[0], m.cur.pel[1] + sway, m.cur.pel[2]] };
    const kp = exact ? 1 - Math.exp(-dt * 30) : 1; m.x += (gx - m.x) * kp; m.z += (gz - m.z) * kp; if (face === null) face = Math.atan2(look[0] - m.x, look[2] - m.z); let da = (face - m.yaw) % (2 * PI); if (da > PI) da -= 2 * PI; if (da < -PI) da += 2 * PI; m.yaw += da * (1 - Math.exp(-dt * 11));
    m.lean += (lean - m.lean) * (1 - Math.exp(-dt * 26)); m.y += (y - m.y) * (1 - Math.exp(-dt * 30));
    const r = m.rig.root; r.position.set(m.x, m.y, m.z); r.quaternion.setFromEuler(new T.Euler(m.lean, m.yaw, 0, 'YXZ')); this.solve(m, out, tgt, tw, look);
    if (m.lean > .8) { m.px = m.x + Math.sin(m.yaw) * .9; m.pz = m.z + Math.cos(m.yaw) * .9; }
    if (tw > .3 && this.holder === m) m.hand.lerp(V(...tgt), clamp(tw, 0, 1) * .9);
  }
  handPos() { return this.holder ? this.holder.hand.toArray() : null; }
}
