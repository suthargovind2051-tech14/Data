/* Nets3D: realistic practice-nets replay. Needs THREE (r149) and human3d (human.js).
   World: y up; batter's stumps z = 0, bowler's stumps z = -20.12; off side of a right-hander is +x. */
(function () {
  'use strict';
  var T = window.THREE, HU = window.Human3D, PI = Math.PI, G = 9.81, BR = 0.036;
  var clamp = HU.clamp, smooth = HU.smooth, vec = function (x, y, z) { return new T.Vector3(x, y, z); };
  var DELIV = { good: { bx: 0.02, bz: -6.8, pace: 34.5 }, yorker: { bx: 0.02, bz: -0.8, pace: 34.5 }, bouncer: { bx: -0.08, bz: -11.2, pace: 35.5 }, full: { bx: 0.10, bz: -3.7, pace: 34.5 } };
  var CAMS = { // x is mirrored for left-handers
    bat: {
      behind: { pos: [0.24, 1.62, 2.42], look: [-0.34, 1.06, -2.6], fov: 48, follow: 0.55, max: 2.6 },
      side: { pos: [3.30, 1.25, -2.95], look: [-0.12, 0.96, -1.22], fov: 38, follow: 0.35, max: 0.45 },
      front: { pos: [0.95, 1.45, -6.6], look: [-0.20, 0.95, -1.0], fov: 30, follow: 0.22, max: 0.35 },
      top: { pos: [0, 10.5, -4.2], look: [0, 0, -4.21], fov: 52, follow: 0 }
    },
    bowl: {
      behind: { pos: [0.75, 2.15, -5.6], look: [0.05, 1.0, 6], fov: 44, follow: 0.35, rel: 1 },
      side: { pos: [-4.4, 1.35, 1.7], look: [0.1, 1.05, 0.2], fov: 40, follow: 0.45, max: 0.9, rel: 1 },
      batter: { pos: [0.28, 1.55, 1.6], look: [0.02, 1.25, -18.6], fov: 21, follow: 0.12 },
      top: { pos: [0, 21, -11.2], look: [0, 0, -11.21], fov: 58, follow: 0 }
    }
  };

  /* ================= assets ================= */
  var A = null, loading = null;
  function preload(base, onProgress) {
    if (loading) return loading; base = base || ''; var done = 0, total = 13;
    function tick(x) { done++; if (onProgress) onProgress(done / total); return x; }
    function bin(n) { return fetch(base + n).then(function (r) { if (!r.ok) throw new Error(n + ' missing'); return n.slice(-4) === 'json' ? r.json() : r.arrayBuffer(); }).then(tick); }
    function tex(n, srgb, rep) { return new Promise(function (ok, no) { new T.TextureLoader().load(base + n, function (t) { if (srgb) t.encoding = T.sRGBEncoding; if (rep) t.wrapS = t.wrapT = T.RepeatWrapping; t.anisotropy = 8; ok(tick(t)); }, undefined, function () { no(new Error(n + ' missing')); }); }); }
    loading = Promise.all([bin('player.json'), bin('player.bin'), bin('env_day.bin'), bin('env_dusk.bin'), tex('sky_day.jpg', true), tex('sky_dusk.jpg', true), tex('grass.jpg', true, true), tex('grass_n.jpg', false, true), tex('pitch.jpg', true, true), tex('pitch_n.jpg', false, true), tex('skin.jpg', true)]).then(function (r) {
      var meta = r[0], buf = r[1], geo = {};
      meta.parts.forEach(function (p) {
        var g = new T.BufferGeometry(); g.setAttribute('position', new T.BufferAttribute(new Float32Array(buf, p.pos, p.nv * 3), 3));
        var nb = new T.InterleavedBuffer(new Int8Array(buf, p.nor, p.nv * 4), 4); g.setAttribute('normal', new T.InterleavedBufferAttribute(nb, 3, 0, true)); g.setAttribute('uv', new T.BufferAttribute(new Float32Array(buf, p.uv, p.nv * 2), 2));
        g.setAttribute('skinIndex', new T.BufferAttribute(new Uint8Array(buf, p.si, p.nv * 4), 4)); g.setAttribute('skinWeight', new T.BufferAttribute(new Uint8Array(buf, p.sw, p.nv * 4), 4, true));
        g.setIndex(new T.BufferAttribute(p.nv > 65535 ? new Uint32Array(buf, p.idx, p.ni) : new Uint16Array(buf, p.idx, p.ni), 1)); if (p.ao) g.setAttribute('ao', new T.BufferAttribute(new Uint8Array(buf, p.ao, p.nv * 4), 4, true)); geo[p.name] = g;
      });
      function env(b, mir) { // RGB half floats, top row first -> RGBA, bottom row first
        var s = new Uint16Array(b), w = 256, h = 128, o = new Uint16Array(w * h * 4); for (var y = 0; y < h; y++) for (var x = 0; x < w; x++) { var i = ((h - 1 - y) * w + (mir ? (w * 1.5 - 1 - x) % w : x)) * 3, j = (y * w + x) * 4; o[j] = s[i]; o[j + 1] = s[i + 1]; o[j + 2] = s[i + 2]; o[j + 3] = 15360; }
        var t = new T.DataTexture(o, w, h, T.RGBAFormat, T.HalfFloatType); t.mapping = T.EquirectangularReflectionMapping; t.magFilter = t.minFilter = T.LinearFilter; t.wrapS = T.RepeatWrapping; t.needsUpdate = true; return t;
      }
      A = { meta: meta, geo: geo, envDay: [env(r[2]), env(r[2], 1)], envDusk: [env(r[3]), env(r[3], 1)], skyDay: r[4], skyDusk: r[5], grass: r[6], grassN: r[7], pitch: r[8], pitchN: r[9], skin: r[10] }; tick(); tick(); return A;
    });
    return loading;
  }

  /* ================= shader helpers ================= */
  var NOISE = 'float h21(vec2 p){p=fract(p*vec2(123.34,456.21));p+=dot(p,p+45.32);return fract(p.x*p.y);}\nfloat vn(vec2 p){vec2 i=floor(p),f=fract(p);f=f*f*(3.-2.*f);return mix(mix(h21(i),h21(i+vec2(1,0)),f.x),mix(h21(i+vec2(0,1)),h21(i+vec2(1,1)),f.x),f.y);}\nfloat fbm(vec2 p){return .5*vn(p)+.25*vn(p*2.1)+.15*vn(p*4.3)+.1*vn(p*8.7);}\n';
  function patch(m, o) { // inject world/rest position + custom colour, normal and roughness code
    m.onBeforeCompile = function (s) {
      if (o.uniforms) for (var k in o.uniforms) s.uniforms[k] = o.uniforms[k];
      s.vertexShader = 'varying vec3 vRest; varying vec3 vWp; varying float vAo;\n' + (o.ao ? 'attribute vec4 ao;\n' : '') + (o.vhead || '') + s.vertexShader.replace('#include <begin_vertex>', '#include <begin_vertex>\nvRest = position; vAo = ' + (o.ao ? 'mix(1., ' + (o.bowl ? 'ao.y' : 'ao.x') + ', .92)' : '1.') + ';\n' + (o.vert || ''))
        .replace('#include <project_vertex>', '#include <project_vertex>\nvWp = (modelMatrix * vec4(transformed, 1.)).xyz;');
      s.fragmentShader = 'varying vec3 vRest; varying vec3 vWp; varying float vAo;\n' + NOISE + s.fragmentShader.replace('void main() {', (o.head || '') + '\nvoid main() {').replace('#include <map_fragment>', '#include <map_fragment>\n' + (o.color || ''))
        .replace('#include <roughnessmap_fragment>', '#include <roughnessmap_fragment>\n' + (o.rough || '')).replace('#include <normal_fragment_maps>', '#include <normal_fragment_maps>\n' + (o.normal || ''))
        .replace('#include <aomap_fragment>', '#include <aomap_fragment>\n' + (o.ao ? 'reflectedLight.indirectDiffuse *= vAo; reflectedLight.indirectSpecular *= vAo; reflectedLight.directDiffuse *= mix(1., vAo, .35);\n' : '') + (o.light || '')).replace('#include <encodings_fragment>', '#include <encodings_fragment>\n' + (o.post || ''));
    };
    m.customProgramCacheKey = function () { return o.key; }; return m;
  }
  function std(o) { return new T.MeshStandardMaterial(o); }
  var patch0 = patch;
  // cloth creases as a bump on the rest shape, so they travel with the fabric
  var BUMP = 'vec3 bump(vec3 nn, float h, float k){ vec3 dx = dFdx(-vViewPosition), dy = dFdy(-vViewPosition); vec3 n = nn, r1 = cross(dy, n), r2 = cross(n, dx); float det = dot(dx, r1); vec3 g = sign(det) * (dFdx(h) * r1 + dFdy(h) * r2); return normalize(abs(det) * n - k * g); }\nfloat crease(vec2 p){ float a = vn(p) , b = vn(p * vec2(1.9, 1.7) + 7.3); return pow(1. - abs(2. * a - 1.), 2.2) * .7 + pow(1. - abs(2. * b - 1.), 2.6) * .4; }\n';

  function playerMats(hasAo, bowl) {
    var ao = hasAo, m = {}; function patch(m2, o) { o.bowl = bowl; o.key += bowl ? 'w' : 'b'; return patch0(m2, o); }
    m.skin = patch(std({ map: A.skin, roughness: 0.50, envMapIntensity: 0.9 }), { key: 'skin', ao: ao, rough: 'roughnessFactor = .46 + .16 * vn(vRest.xy * 260.);', light: 'reflectedLight.directDiffuse += diffuseColor.rgb * vec3(.10,.028,.014) * (1. - abs(dot(normal, normalize(vViewPosition))));' }); m.hands = m.skin;
    // training shirt: deep navy body, brighter side panels, volt trim (no lettering, it would flip for left-handers)
    m.shirt = patch(std({ color: 0xffffff, roughness: 0.86, side: T.DoubleSide, envMapIntensity: 0.85 }), { key: 'shirt', ao: ao, color:
      'if (vRest.y < 1.046 && abs(vRest.x) < .23) discard; vec3 navy = vec3(.008,.045,.026), blue = vec3(.016,.115,.062), volt = vec3(.86,.70,.40); vec3 r = vRest; float ax = abs(r.x);\n' +
      'float side = smoothstep(.004,-.004, ax < .235 ? .150 - ax + .30 * max(0., abs(r.z - .02) - .055) : 1.); float cy = r.y; vec3 c = mix(navy, blue, side * smoothstep(1.36,1.33,cy));\n' +
      'float ln = ax < .235 ? abs(.146 - ax + .30 * max(0., abs(r.z - .02) - .055)) : 1.; c = mix(c, volt, smoothstep(.0042,.0026,ln) * smoothstep(1.36,1.33,cy));\n' +
      'float u = dot(vec3(ax,r.y,r.z) - vec3(.184,1.496,.019), vec3(.662,-.749,.014)); c = mix(c, volt, step(.18,ax) * smoothstep(.186,.188,u) * smoothstep(.199,.197,u));\n' +
      'float hx = .5 + .5 * sin((r.x + r.y) * 95.) ; float hy = .5 + .5 * sin((r.x - r.y) * 95.); c *= 1. + .16 * smoothstep(.55,.9,hx * hy) * smoothstep(1.15,1.45,cy);\n' +
      'c *= .93 + .10 * vn(r.xy * 900.); diffuseColor.rgb = c;', head: BUMP, normal: 'vec3 q = vRest; float aa = atan(q.x, q.z - .01); float sl = step(.215, abs(q.x)); float tw = smoothstep(1.30, 1.08, q.y); float hh = mix(crease(vec2(aa * 2.6 + q.y * 3.5, q.y * 7. + aa * 1.3)) * (.45 + .55 * tw) + .8 * tw * crease(vec2(aa * 7., q.y * 11.)), crease(vec2(q.y * 13. + q.x * 9., q.z * 9.)), sl); float grain = vn(q.xy * 1500.) * .012; normal = bump(normal, hh * .0062 + grain * .02, 1.);', light: 'reflectedLight.indirectDiffuse += diffuseColor.rgb * .10 * pow(1. - abs(dot(normal, normalize(vViewPosition))), 2.);' });
    m.trousers = patch(std({ color: 0xffffff, roughness: 0.88, side: T.DoubleSide, envMapIntensity: 0.85 }), { key: 'trousers', ao: ao, color:
      'vec3 r = vRest; float ax = abs(r.x); vec3 c = vec3(.011,.026,.074); float cx = r.y > .53 ? mix(.158,.124,(r.y - .53) / .46) : mix(.211,.158,(r.y - .08) / .45); float sd = step(cx + .02, ax) * smoothstep(.013,.011, abs(r.z - .005 - .03 * smoothstep(.2,.9,r.y))); c = mix(c, vec3(.62,.92,.05), sd * smoothstep(1.,.9,r.y)); c = mix(c, vec3(.016,.05,.15), smoothstep(1.018,1.020,r.y)); c *= .92 + .12 * vn(r.xy * 900.); diffuseColor.rgb = c;', head: BUMP, normal: 'vec3 q = vRest; float sx = q.x < 0. ? -1. : 1.; float aa = atan(q.x - sx * .16, q.z); float kn = exp(-pow((q.y - .56) / .10, 2.)), hp = exp(-pow((q.y - .90) / .07, 2.)), an = exp(-pow((q.y - .16) / .09, 2.)); float hh = crease(vec2(aa * 1.4 + q.y * 2., q.y * 6. + aa * .8)) * .55 + (kn + an) * crease(vec2(aa * 1.6 + 3., q.y * 21. + aa)) + hp * crease(vec2(aa * 2., q.y * 15. + q.x * 14.)); normal = bump(normal, hh * .0058, 1.);' });
    m.shoes = patch(std({ color: 0xffffff, roughness: 0.55 }), { key: 'shoes', ao: ao, color:
      'vec3 r = vRest; vec3 c = vec3(.80,.81,.80); float x = abs(r.x) - .2125; c = mix(c, vec3(.035,.05,.10), smoothstep(.024,.022,r.y)); c = mix(c, vec3(.62,.92,.05), smoothstep(.0275,.026,r.y) * smoothstep(.022,.0235,r.y)); float st = fract((r.z * .9 + r.y * .55) * 26.); c = mix(c, vec3(.05,.12,.34), step(.03,r.y) * step(r.y,.075) * smoothstep(.030,.026,abs(r.z - .02 - (r.y - .05) * 1.2)) * step(abs(st - st),.5)); float lace = step(.055,r.y) * step(.035,r.z) * step(r.z,.135) * step(abs(x),.018); c = mix(c, mix(vec3(.10),vec3(.86),step(.45,fract(r.z * 72.))), lace); c = mix(c, vec3(.03), step(.099,r.y) * smoothstep(.034,.030,length(vec2(x, (r.z + .012) * .8)))); diffuseColor.rgb = c * (.94 + .08 * vn(r.xz * 300.));' });
    m.pads = patch(std({ color: 0xffffff, roughness: 0.62, side: T.DoubleSide }), { key: 'pads', ao: ao, color: 'vec3 r = vRest; vec3 c = vec3(.80,.80,.775); c *= .92 + .10 * fbm(r.xy * 22.); c = mix(c, c * vec3(.86,.78,.66), .45 * smoothstep(.30,.0,r.y) * fbm(r.xy * 34. + 3.)); diffuseColor.rgb = c;' });
    m.straps = patch(std({ color: 0x1a2a55, roughness: 0.8, side: T.DoubleSide }), { key: 'straps', ao: ao });
    m.gloves = patch(std({ color: 0xffffff, roughness: 0.68, side: T.DoubleSide }), { key: 'gloves', ao: ao, color: 'vec3 r = vRest; vec3 c = vec3(.82,.82,.80); float ax = abs(r.x); vec3 h = vec3(.519,1.139,.225), e = vec3(.378,1.277,.023); float u = dot(vec3(ax,r.y,r.z) - h, normalize(h - e)); c = mix(c, vec3(.03,.09,.30), smoothstep(-.030,-.032,u) * smoothstep(-.052,-.050,u)); c = mix(c, vec3(.62,.92,.05), smoothstep(-.054,-.056,u)); c *= .92 + .10 * vn(r.xy * 200.); diffuseColor.rgb = c;' });
    m.helmet = patch(new T.MeshPhysicalMaterial({ color: 0x04102e, roughness: 0.5, clearcoat: 0.45, clearcoatRoughness: 0.22, envMapIntensity: 0.7, side: T.DoubleSide }), { key: 'helmet', ao: ao, color: 'vec3 r = vRest; float s = abs(r.x); diffuseColor.rgb = mix(diffuseColor.rgb, vec3(.55,.82,.05), smoothstep(.0075,.0065,abs(s - .026)) * step(1.80,r.y));' });
    m.grille = patch(std({ color: 0x9aa3ad, metalness: 0.9, roughness: 0.32 }), { key: 'grille', ao: ao });
    m.cap = patch(std({ color: 0xffffff, roughness: 0.85, side: T.DoubleSide }), { key: 'cap', ao: ao, color: 'vec3 r = vRest; vec3 c = vec3(.012,.034,.110); float a = atan(r.x, r.z - .05); float seam = min(abs(fract(a / 1.0472 + .5) - .5) * 1.0472, 1.); c *= 1. - .45 * smoothstep(.022,.008,seam) * step(1.79,r.y); c = mix(c, vec3(.62,.92,.05), smoothstep(.007,.005,length(r - vec3(0.,1.881,.05)) - .004)); c *= .9 + .16 * vn(r.xy * 700.); diffuseColor.rgb = c;' });
    m.hair = patch(std({ color: 0x0c0807, roughness: 0.62 }), { key: 'hair', ao: ao, color: (bowl ? 'if (vRest.y > 1.802 + .012 * step(vRest.z, .0)) discard; ' : '') + 'float a = atan(vRest.x, vRest.z - .04); diffuseColor.rgb *= .55 + 1.3 * vn(vec2(a * 70., vRest.y * 24.));' });
    m.blade = patch(std({ color: 0xffffff, roughness: 0.46 }), { key: 'blade', color:
      'vec3 r = vRest; float g = .5 + .5 * sin((r.x + .006 * vn(vec2(r.y * 5.,1.))) * 900.); vec3 c = mix(vec3(.72,.50,.27), vec3(.80,.61,.36), g * .5 + .5 * vn(vec2(r.x * 260., r.y * 5.))); c = mix(c, vec3(.52,.33,.17), .35 * smoothstep(.62,.9,vn(vec2(r.x * 60. + 7., r.y * 2.5))));\n' +
      'float y = -r.y; vec3 nv = vec3(.012,.04,.16), vt = vec3(.62,.92,.05); float d = y - .215 - r.x * .55; if (r.z < .002) d = y - .22 + abs(r.x) * .7; c = mix(c, nv, step(0.,d) * step(d,.115)); c = mix(c, vt, step(.120,d) * step(d,.132)); c = mix(c, vt, step(.045,d) * step(d,.053)); float bm = smoothstep(.075,.02,length(vec2(r.x * 1.2, (y - .50) * .8))) * step(.004,r.z); c = mix(c, c * vec3(.84,.70,.62), bm * .5 * vn(r.xy * 120.)); c = mix(c, vec3(.55,.20,.13), .5 * bm * smoothstep(.70,.85,vn(r.xy * 60. + 4.))); diffuseColor.rgb = c;' });
    m.handle = patch(std({ color: 0xffffff, roughness: 0.75 }), { key: 'handle', color: 'float s = vRest.y > .152 ? 0. : fract((vRest.y * 26.) + atan(vRest.x, vRest.z) * .159); diffuseColor.rgb = mix(vec3(.02,.05,.17), vec3(.62,.92,.05), smoothstep(.80,.84,s));' });
    return m;
  }

  /* ================= physics ================= */
  function sim(p0, v0, o) {
    var dt = 1 / 240, p = p0.clone(), v = v0.clone(), out = [], ev = {}, bounced = !!o.bounced, hit = false;
    for (var i = 0; i < o.max; i++) {
      out.push(p.x, p.y, p.z); if (o.stopZ !== undefined && p.z >= o.stopZ) { ev.stop = i; break; }
      v.y -= G * dt; if (bounced) v.multiplyScalar(1 - 0.06 * dt); p.addScaledVector(v, dt);
      if (p.y < BR && v.y < 0) {
        p.y = BR; if (!bounced) { bounced = true; ev.bounce = { i: i + 1, pos: p.clone() }; v.y = -v.y * (o.e || 0.62); v.x *= 0.93; v.z *= 0.90; }
        else { if (v.y < -0.6 && !ev.land) ev.land = { i: i + 1, pos: p.clone() }; v.y = -v.y * 0.42; v.x *= 0.82; v.z *= 0.82; if (v.y < 0.4) v.y = 0; }
      }
      if (p.y <= BR + 0.0005 && v.y === 0) { v.x *= 1 - 1.6 * dt; v.z *= 1 - 1.6 * dt; }
      if (o.nets) {
        var n = null; if (p.x > 1.84) { p.x = 1.84; n = [-1, 0, 0]; v.x *= -0.10; } else if (p.x < -1.84) { p.x = -1.84; n = [1, 0, 0]; v.x *= -0.10; } else if (p.y > 3.2) { p.y = 3.2; n = [0, -1, 0]; v.y *= -0.1; } else if (p.z > 3.12) { p.z = 3.12; n = [0, 0, -1]; v.z *= -0.10; }
        if (n) { v.x *= n[0] ? 1 : 0.3; v.y *= n[1] ? 1 : 0.3; v.z *= n[2] ? 1 : 0.3; if (!ev.net) ev.net = { i: i + 1, pos: p.clone(), n: vec(n[0], n[1], n[2]) }; }
      }
      if (o.stumps && !hit && p.z >= -0.05 && p.z <= 0.06 && Math.abs(p.x) < 0.15 && p.y < 0.76) { hit = true; ev.stumps = { i: i + 1, pos: p.clone() }; v.z *= 0.22; v.x += p.x * 6; v.y = Math.abs(v.y) * 0.3 + 0.7; }
      if (ev.crease === undefined && p.z >= 0 && o.trackCrease) ev.crease = { i: i + 1, pos: p.clone() };
    }
    return { pts: out, dt: dt, ev: ev, n: out.length / 3 };
  }
  function at(s, k, out) { k = clamp(k, 0, s.n - 1.0001); var i = Math.floor(k), f = k - i, p = s.pts, a = i * 3, b = Math.min(s.n - 1, i + 1) * 3; return out.set(p[a] + (p[b] - p[a]) * f, p[a + 1] + (p[b + 1] - p[a + 1]) * f, p[a + 2] + (p[b + 2] - p[a + 2]) * f); }
  function launch(R, B, pace) { var dx = B.x - R.x, dz = B.z - R.z, t = Math.hypot(dx, dz) / pace; return vec(dx / t, (B.y - R.y + 0.5 * G * t * t) / t, dz / t); }
  /* find the pitch spot from which the ball rises exactly to the bat's sweet spot */
  function aim(R, C, pace) {
    var bx = C.x * 0.85, best = null, prev = null, E = 0.62;
    function end(bz) { var s = sim(R, launch(R, vec(bx, BR, bz), pace), { max: 700, stopZ: C.z, e: E }), e = s.pts, n = (s.n - 1) * 3; return { x: e[n], y: e[n + 1], s: s }; }
    for (var it = 0; it < 5; it++) {
      best = null; prev = null;
      for (var bz = C.z - 0.8; bz > -14; bz -= 0.35) { var e = end(bz), d = e.y - C.y; if (prev && prev.d * d <= 0) { var a = prev.bz, b = bz, da = prev.d; for (var j = 0; j < 14; j++) { var m = (a + b) / 2, dm = end(m).y - C.y; if (dm * da <= 0) b = m; else { a = m; da = dm; } } best = (a + b) / 2; break; } prev = { bz: bz, d: d }; }
      if (best === null || (best < -10.6 && E < 0.95)) { if (E < 1.1) { E += 0.07; it = -1; continue; } best = -8; } bx += (C.x - end(best).x) * (best - R.z) / (C.z - R.z); // a short ball drifts further after it pitches, so correct by the distance ratio
    }
    var out = vec(bx, BR, best); out.e = E; return out;
  }

  /* ================= engine ================= */
  function create(o) {
    if (!A) throw new Error('3D files are still loading');
    var canvas = o.canvas, mode = o.mode, HS = o.lefty ? -1 : 1, dead = false, raf = 0, self = {};
    var st = { t: 0, T0: 0, T: 4, speed: o.speed || 0.5, playing: !o.still, hold: 0, cam: o.cam, item: o.item, data: o.data || {}, yaw: 0, tilt: 0, zoom: 1, snap: true, theme: o.theme || 'dark', dirty: 3 };
    var r = new T.WebGLRenderer({ canvas: canvas, antialias: true, alpha: false, powerPreference: 'high-performance' });
    var ratio = Math.min(o.ratio || window.devicePixelRatio || 1, 2.25); r.setPixelRatio(ratio); r.outputEncoding = T.sRGBEncoding; r.toneMapping = T.ACESFilmicToneMapping; r.shadowMap.enabled = true; r.shadowMap.type = T.PCFSoftShadowMap;
    var scene = new T.Scene(), cam = new T.PerspectiveCamera(45, 1, 0.08, 400), camPos = vec(0, 0, 0), camLook = vec(0, 0, 0), camFov = 45;
    var pm = new T.PMREMGenerator(r), envC = {}; function envOf(t) { var k = t + SX; if (!envC[k]) envC[k] = pm.fromEquirectangular(A[t === 'light' ? 'envDay' : 'envDusk'][SX < 0 ? 1 : 0]).texture; return envC[k]; }
    scene.fog = new T.Fog(0xbfd2e6, 30, 190);

    /* sky photo */
    var SX = 1, skyU = { tex: { value: A.skyDay }, k: { value: 1 }, sx: { value: 1 } };
    var sky = new T.Mesh(new T.SphereGeometry(180, 48, 32), new T.ShaderMaterial({ side: T.BackSide, depthWrite: false, fog: false, uniforms: skyU, vertexShader: 'varying vec3 d; void main(){ d = position; vec4 p = projectionMatrix * vec4(mat3(viewMatrix) * position, 1.); gl_Position = p.xyww; }',
      fragmentShader: 'uniform sampler2D tex; uniform float k, sx; varying vec3 d; void main(){ vec3 n = normalize(d); n.x *= sx; float u = atan(n.z, n.x) * .15915494 + .5; float v = .5 - asin(clamp(n.y,-1.,1.)) / 3.14159265; v = clamp((v - .10) / .52, .002, .998); gl_FragColor = vec4(texture2DLodEXT(tex, vec2(u, 1. - v), 0.).rgb * k, 1.);\n#include <encodings_fragment>\n }'.replace('texture2DLodEXT(tex, vec2(u, 1. - v), 0.)', 'textureLod(tex, vec2(u, 1. - v), 0.)') + '' }));
    sky.material.glslVersion = null; sky.frustumCulled = false; sky.renderOrder = -10; scene.add(sky);

    /* lights */
    var sun = new T.DirectionalLight(0xffffff, 2), rim = new T.DirectionalLight(0xffffff, 0.5); sun.castShadow = true; sun.shadow.mapSize.set(2048, 2048); sun.shadow.bias = -0.0004; sun.shadow.normalBias = 0.012; sun.shadow.radius = 2.2;
    var sc = sun.shadow.camera; sc.left = sc.bottom = -2.7; sc.right = sc.top = 2.7; sc.near = 1; sc.far = 40; scene.add(sun, sun.target, rim, rim.target); var sunDir = vec(0, 1, 0);

    /* ground */
    var gu = { sky: skyU.tex, sx: skyU.sx,  gT: { value: A.grass }, gN: { value: A.grassN }, pT: { value: A.pitch }, pN: { value: A.pitchN }, gK: { value: new T.Color(1, 1, 1) }, bl: { value: 0 } };
    var ground = new T.Mesh(new T.PlaneGeometry(120, 120), patch(std({ color: 0xffffff, roughness: 0.95, transparent: true, envMapIntensity: 0.8 }), { key: 'ground', uniforms: gu, head: 'uniform sampler2D gT, gN, pT, pN, sky; uniform vec3 gK; uniform float sx; float pm; vec2 W; float lineM;\nfloat ln(float v, float w){ return smoothstep(w * .5 + .006, w * .5 - .006, abs(v)); }\nfloat box(vec2 p, vec2 c, vec2 h){ vec2 d = abs(p - c) - h; return smoothstep(.007, -.007, max(d.x, d.y)); }\n',
      color: 'W = vWp.xz; float dist = length(W - vec2(0., -9.));\n' +
        'vec3 g1 = texture2D(gT, W / 1.35).rgb, g2 = texture2D(gT, W.yx / 3.9 + .37).rgb; vec3 g = mix(g1, g2, .38); float mac = fbm(W * .33); g *= .78 + .48 * mac; float mow = sin((W.y + .15 * vn(W * .8)) * 2.1); g *= 1. + .075 * smoothstep(-.35,.35,mow); g *= gK;\n' +
        'float lx = W.x; float lane = lx - 3.8 * clamp(floor(lx / 3.8 + .5), -1., 1.); float ed = fbm(W * 3.1) * .22 + vn(W * 14.) * .07; float lx2 = 1.52 - abs(lane) - ed + .10; float lz = min(1.75 - W.y, W.y + 21.9) - ed; pm = smoothstep(-.05, .09, min(lx2, lz));\n' +
        'vec3 c1 = texture2D(pT, W / 1.15).rgb, c2 = texture2D(pT, W.yx / 2.7 + .21).rgb; vec3 c = mix(c1, c2, .45); c = pow(c, vec3(1.08)) * vec3(1.16, 1.04, .86); float bl = fbm(W * vec2(1.7, .55) + 9.); c *= .80 + .40 * bl; float gr = smoothstep(.56,.80, fbm(W * vec2(2.6,1.2) + 31.)); c = mix(c, c * .5 + g * .55, gr * .55);\n' +
        'float zc = abs(W.y + 10.06); float foot = smoothstep(.75,.0, length((vec2(abs(lane) - .32, zc - 8.95)) / vec2(.55,.9))); c *= 1. - .22 * foot * (.4 + vn(W * 9.)); float cr = 1. - smoothstep(.0,.035, abs(vn(W * 5.3) - .5)); c *= 1. - .10 * cr * bl;\n' +
        'float z2 = W.y > -10.06 ? -W.y : W.y + 20.12; float al = abs(lane); lineM = max(ln(z2 - 1.22, .05) * step(al, 1.60), ln(z2, .05) * step(al, 1.32)); lineM = max(lineM, ln(al - 1.32, .05) * step(-1.2, z2) * step(z2, 1.245)); float wear = smoothstep(.16,.52, vn(W * 38.) * .55 + fbm(W * 7.) * .75 - .18 * foot); lineM *= wear * .92;\n' +
        'vec3 m = mix(g, c, pm); m = mix(m, vec3(.80,.80,.77), lineM); diffuseColor.rgb = m; diffuseColor.a = 1. - smoothstep(26., 52., dist);',
      rough: 'roughnessFactor = mix(.96, .86, pm);', post: 'vec3 fd = normalize(vWp - cameraPosition); float fu = atan(fd.z, fd.x * sx) * .15915494 + .5; vec3 ph = textureLod(sky, vec2(fu, 1. - (.572 - .10) / .52), 5.).rgb; ph = mix(ph * 12.92, 1.055 * pow(ph, vec3(.41666)) - .055, step(.0031308, ph)); gl_FragColor.rgb = mix(gl_FragColor.rgb, ph, .92 * smoothstep(9., 27., dist) * (1. - pm));',
      normal: 'vec3 n1 = texture2D(gN, W / 1.35).xyz * 2. - 1.; vec3 n2 = texture2D(pN, W / 1.15).xyz * 2. - 1.; vec3 nn = mix(n1 * vec3(1.1,1.1,1.), n2 * vec3(.9,.9,1.), pm); normal = normalize((viewMatrix * vec4(normalize(vec3(nn.x, nn.z, -nn.y)), 0.)).xyz);' }));
    ground.rotation.x = -PI / 2; ground.position.z = -9; ground.receiveShadow = true; ground.renderOrder = -5; scene.add(ground);
    /* grass tufts beside the strip */
    (function () {
      var b = new T.BufferGeometry(), P = [], N = [], ix = []; for (var k = 0; k < 7; k++) { var a = k * 2.4, w = 0.0022, h = 0.022 + 0.016 * ((k * 7) % 5) / 5, x = Math.cos(a) * 0.014, z = Math.sin(a) * 0.014, lx = Math.cos(a) * 0.012, lz = Math.sin(a) * 0.012, i = P.length / 3; P.push(x - w * lz * 80, 0, z + w * lx * 80, x + w * lz * 80, 0, z - w * lx * 80, x + lx, h, z + lz); for (var q = 0; q < 3; q++) N.push(0, 1, 0); ix.push(i, i + 1, i + 2); }
      b.setAttribute('position', new T.Float32BufferAttribute(P, 3)); b.setAttribute('normal', new T.Float32BufferAttribute(N, 3)); b.setIndex(ix);
      var n = 5200, im = new T.InstancedMesh(b, patch(std({ color: 0xffffff, roughness: 0.9, side: T.DoubleSide }), { key: 'tuft', normal: 'normal = normalize((viewMatrix * vec4(0., 1., 0., 0.)).xyz);' }), n), mm = new T.Matrix4(), q4 = new T.Quaternion(), c = new T.Color(), s = 7; function rnd() { s = (s * 16807) % 2147483647; return s / 2147483647; }
      for (var i2 = 0; i2 < n; i2++) { var sd = rnd() < 0.5 ? -1 : 1, x2 = sd * (1.36 + Math.pow(rnd(), 1.3) * 1.5), z2 = 3.4 - 24.5 * Math.pow(rnd(), 1.25); if (mode === 'bowl') z2 = -13 - 9 * rnd(); if (rnd() < 0.12) { z2 = mode === 'bowl' ? -22.2 - 6 * rnd() : 1.9 + 1.6 * rnd(); x2 = (rnd() - 0.5) * 3.4; } q4.setFromAxisAngle(vec(0, 1, 0), rnd() * 6.3); mm.compose(vec(x2, 0, z2), q4, vec(1, 0.6 + rnd() * 0.9, 1)); im.setMatrixAt(i2, mm); c.setRGB(0.075 + 0.06 * rnd(), 0.11 + 0.06 * rnd(), 0.022); im.setColorAt(i2, c); }
      im.receiveShadow = true; im.frustumCulled = false; scene.add(im); st.tufts = im;
    })();

    /* nets */
    var netTex = (function () { var c = document.createElement('canvas'), n = 256, q = 4; c.width = c.height = n; var g = c.getContext('2d'); g.fillStyle = 'rgba(255,255,255,0)'; g.clearRect(0, 0, n, n); g.strokeStyle = '#fff'; g.lineWidth = 2.6; var s = n / q; for (var i = -q; i <= 2 * q; i++) { g.beginPath(); g.moveTo(i * s, 0); g.lineTo(i * s + n, n); g.stroke(); g.beginPath(); g.moveTo(i * s, 0); g.lineTo(i * s - n, n); g.stroke(); } g.fillStyle = '#fff'; for (var a = 0; a <= q; a++) for (var b = 0; b <= q; b++) { g.beginPath(); g.arc(a * s, b * s, 3.6, 0, 7); g.arc(a * s + s / 2, b * s + s / 2, 3.6, 0, 7); g.fill(); } var t = new T.CanvasTexture(c); t.wrapS = t.wrapT = T.RepeatWrapping; t.anisotropy = 8; return t; })();
    var netU = { hp: { value: vec(0, -99, 0) }, hn: { value: vec(0, 0, 1) }, ht: { value: 0 }, op: { value: 1 } }, netCol = new T.Color();
    function net(w, h, sx, sy, near) {
      var m = patch(new T.MeshLambertMaterial({ map: netTex, transparent: true, depthWrite: false, side: T.DoubleSide, color: 0x0e1512 }), { key: 'net' + (near ? 1 : 0), uniforms: netU, vhead: 'uniform vec3 hp, hn; uniform float ht;\n', vert: 'vec3 wq = (modelMatrix * vec4(position, 1.)).xyz; float dd = distance(wq, hp); float am = exp(-dd * dd * 2.2) * .42 * exp(-ht * 2.6) * cos(ht * 9.) + .05 * exp(-dd * .8) * exp(-ht * 2.) * sin(dd * 7. - ht * 16.) * step(.001, ht); transformed += (inverse(modelMatrix) * vec4(-hn * am, 0.)).xyz * step(-50., hp.y);\n', head: 'uniform float op;\n', color: 'float vd = length(vViewPosition); diffuseColor.a *= op * mix(.06, 1., smoothstep(1.2, 7.5, vd));' });
      var g = new T.PlaneGeometry(w, h, Math.max(2, Math.round(w * 2.5)), Math.max(2, Math.round(h * 3.5))), uv = g.attributes.uv, p = g.attributes.position; for (var i = 0; i < uv.count; i++) { var x = p.getX(i), y = p.getY(i); uv.setXY(i, (x + w / 2) / 0.24, (y + h / 2) / 0.24); var bay = Math.sin(((x + w / 2) / sx % 1) * PI); p.setZ(i, 0.035 * bay * Math.sin((y / h + 0.5) * PI) + 0.012 * Math.sin(x * 5 + y * 3)); if (sy) p.setY(i, y - 0.05 * bay * smooth(y / h + 0.5)); } g.computeVertexNormals(); var me = new T.Mesh(g, m); scene.add(me); return me;
    }
    var L = 24.9, zm = 3.2 - L / 2, H = 3.3; [-1.9, 1.9, -5.7, 5.7].forEach(function (x) { var n = net(L, H, 4.15, 1, 1); n.rotation.y = PI / 2; n.position.set(x, H / 2, zm); });
    [0, -3.8, 3.8].forEach(function (x) { var n = net(3.8, H, 3.8, 1, 1); n.position.set(x, H / 2, 3.2); }); var roof = net(11.4, L, 3.8, 0, 1); roof.rotation.x = -PI / 2; roof.position.set(0, H, zm);
    var steel = std({ color: 0x8d9499, metalness: 0.85, roughness: 0.45 }), pg = new T.CylinderGeometry(0.03, 0.03, H + 0.05, 14), npole = 0, pz = [], i;
    for (i = 0; i <= 6; i++) pz.push(3.2 - i * 4.15); var poles = new T.InstancedMesh(pg, steel, 28), M4 = new T.Matrix4(); [-5.7, -1.9, 1.9, 5.7].forEach(function (x) { pz.forEach(function (z) { M4.makeTranslation(x, H / 2, z); poles.setMatrixAt(npole++, M4); }); }); poles.castShadow = true; poles.frustumCulled = false; scene.add(poles);
    function bar(a, b, rad) { var d = b.clone().sub(a), m = new T.Mesh(new T.CylinderGeometry(rad, rad, d.length(), 8), steel); m.position.copy(a).add(b).multiplyScalar(0.5); m.quaternion.setFromUnitVectors(vec(0, 1, 0), d.normalize()); scene.add(m); return m; }
    [-5.7, -1.9, 1.9, 5.7].forEach(function (x) { bar(vec(x, H, 3.2), vec(x, H, 3.2 - L), 0.014); }); pz.forEach(function (z) { bar(vec(-5.7, H, z), vec(5.7, H, z), 0.014); });

    /* stumps */
    var wood = patch(std({ color: 0xffffff, roughness: 0.42 }), { key: 'wood', color: 'float a = atan(vRest.x, vRest.z); vec3 c = mix(vec3(.62,.40,.19), vec3(.74,.53,.29), vn(vec2(a * 9., vRest.y * 4.))); c *= 1. - .35 * smoothstep(.004,.0,abs(abs(vRest.y - .16) - .012)); diffuseColor.rgb = c;' });
    var sg = new T.LatheGeometry([[0, -0.36], [0.0175, -0.355], [0.0182, -0.30], [0.0182, 0.335], [0.0165, 0.350], [0.006, 0.352], [0, 0.349]].map(function (p) { return new T.Vector2(p[0], p[1]); }), 20), bgm = new T.LatheGeometry([[0, -0.055], [0.0055, -0.054], [0.0062, -0.036], [0.0105, -0.028], [0.0112, 0], [0.0105, 0.026], [0.0062, 0.034], [0.0055, 0.053], [0, 0.055]].map(function (p) { return new T.Vector2(p[0], p[1]); }), 14); bgm.rotateZ(PI / 2);
    var stumps = [], bails = []; [0, -20.12].forEach(function (z) { [-0.0955, 0, 0.0955].forEach(function (x) { var g = new T.Group(), m = new T.Mesh(sg, wood); m.position.y = 0.36; m.castShadow = m.receiveShadow = true; g.add(m); g.position.set(x, 0, z); scene.add(g); if (z === 0) stumps.push(g); }); [-0.048, 0.048].forEach(function (x) { var b = new T.Mesh(bgm, wood); b.position.set(x, 0.72, z); b.castShadow = true; scene.add(b); if (z === 0) bails.push({ m: b, home: b.position.clone() }); }); });

    /* ball: leather with a raised, stitched seam */
    var ballMat = { light: 0x7a0c10, dark: 0xe9e6dc }, leather = patch(new T.MeshPhysicalMaterial({ color: 0x7a0c10, roughness: 0.42, clearcoat: 0.5, clearcoatRoughness: 0.28 }), { key: 'ball', head: 'uniform float dk;\n', uniforms: { dk: st.dk = { value: 0 } }, color: 'float y = vRest.y / .036, a = atan(vRest.x, vRest.z); vec3 sm = mix(vec3(.80,.76,.64), vec3(.05,.16,.10), dk); float ay = abs(y); float th = step(.45, fract(a * 13.)); float rows = max(smoothstep(.035,.022,abs(ay - .075)), smoothstep(.030,.018,abs(ay - .155))); diffuseColor.rgb = mix(diffuseColor.rgb, sm, rows * th); diffuseColor.rgb *= 1. - .45 * smoothstep(.022,.008,ay); diffuseColor.rgb *= .85 + .28 * vn(vec2(a * 4., y * 6.));' });
    var ballG = new T.SphereGeometry(BR, 40, 28); (function () { var p = ballG.attributes.position; for (var i = 0; i < p.count; i++) { var y = p.getY(i) / BR, k = 1 + 0.03 * smooth((0.2 - Math.abs(y)) / 0.06); p.setXYZ(i, p.getX(i) * k, p.getY(i), p.getZ(i) * k); } })();
    var ball = new T.Mesh(ballG, leather); ball.castShadow = true; scene.add(ball); var spare = [[1.55, 2.7], [1.3, 2.95], [-1.62, 2.4], [1.68, -0.6], [-1.7, -5.2], [-1.45, 2.9]]; spare.forEach(function (q, i) { var b = new T.Mesh(ballG, leather); b.position.set(q[0], BR, q[1]); b.rotation.set(i * 1.3, i, i * 2.1); b.castShadow = true; scene.add(b); });
    function blob(rx, rz, op) { var c = document.createElement('canvas'); c.width = c.height = 64; var g = c.getContext('2d'), gr = g.createRadialGradient(32, 32, 0, 32, 32, 32); gr.addColorStop(0, 'rgba(0,0,0,1)'); gr.addColorStop(0.45, 'rgba(0,0,0,.55)'); gr.addColorStop(1, 'rgba(0,0,0,0)'); g.fillStyle = gr; g.fillRect(0, 0, 64, 64); var m = new T.Mesh(new T.PlaneGeometry(rx * 2, rz * 2), new T.MeshBasicMaterial({ map: new T.CanvasTexture(c), transparent: true, depthWrite: false, opacity: op, fog: false, toneMapped: false })); m.rotation.x = -PI / 2; m.position.y = 0.006; m.renderOrder = 1; scene.add(m); return m; }
    var ballSh = blob(0.09, 0.09, 0.5), footSh = [blob(0.14, 0.22, 0.5), blob(0.14, 0.22, 0.5)]; footSh.forEach(function (m) { m.rotation.order = 'YXZ'; });

    /* players */
    var mats = playerMats(!!A.geo.skin.attributes.ao, mode === 'bowl'), rig, motion = null, bowlM = null;
    if (mode === 'bat') rig = new HU.Rig(A, { parts: ['skin', 'shirt', 'trousers', 'shoes', 'pads', 'straps', 'gloves', 'helmet', 'grille'], mats: mats, bat: true });
    else { rig = new HU.Rig(A, { parts: ['skin', 'hands', 'shirt', 'trousers', 'shoes', 'hair', 'cap'], mats: mats }); bowlM = new HU.BowlMotion(); }
    scene.add(rig.root);
    // the ball being compared with: a see-through bat doing what the forearm did on that one
    var other = null, oBat = null, oMat = null; if (mode === 'bat') { oBat = new T.Group(); oMat = new T.MeshBasicMaterial({ color: 0xffffff, transparent: true, opacity: 0.5, toneMapped: false, fog: false }); ['blade', 'handle'].forEach(function (n) { var m = new T.Mesh(A.geo[n], oMat); m.frustumCulled = false; m.userData.ei = true; m.renderOrder = 3; oBat.add(m); }); oBat.visible = false; rig.root.add(oBat); }

    /* ball machine */
    if (mode === 'bat') (function () {
      var g = new T.Group(), dk = std({ color: 0x15181c, roughness: 0.55 }), rd = std({ color: 0x0b2a66, roughness: 0.4 }), ru = std({ color: 0x24272b, roughness: 0.9 }), al = std({ color: 0xaab0b5, metalness: 0.9, roughness: 0.35 });
      function add(geo, m, x, y, z, rx, ry, rz) { var q = new T.Mesh(geo, m); q.position.set(x, y, z); q.rotation.set(rx || 0, ry || 0, rz || 0); q.castShadow = true; g.add(q); return q; }
      [0, 2.094, 4.189].forEach(function (a) { var f = vec(Math.sin(a) * 0.48, 0, Math.cos(a) * 0.48), t = vec(Math.sin(a) * 0.07, 1.06, Math.cos(a) * 0.07), d = t.clone().sub(f), m = new T.Mesh(new T.CylinderGeometry(0.017, 0.017, d.length(), 10), al); m.position.copy(f).add(t).multiplyScalar(0.5); m.quaternion.setFromUnitVectors(vec(0, 1, 0), d.normalize()); m.castShadow = true; g.add(m); });
      add(new T.CylinderGeometry(0.08, 0.08, 0.08, 18), dk, 0, 1.08, 0); add(new T.BoxGeometry(0.13, 0.22, 0.42), rd, 0, 1.22, -0.10); add(new T.BoxGeometry(0.60, 0.05, 0.12), rd, 0, 1.20, 0.10); st.wheels = [];
      [-0.20, 0.20].forEach(function (x) { var w = new T.Group(); var ty = new T.Mesh(new T.TorusGeometry(0.125, 0.036, 14, 36), ru), hb = new T.Mesh(new T.CylinderGeometry(0.10, 0.10, 0.045, 24), al); ty.rotation.x = PI / 2; ty.castShadow = true; w.add(ty, hb); [0, 1, 2, 3, 4].forEach(function (k) { var h = new T.Mesh(new T.CylinderGeometry(0.018, 0.018, 0.05, 10), dk); h.position.set(Math.cos(k * 1.257) * 0.062, 0, Math.sin(k * 1.257) * 0.062); w.add(h); }); w.position.set(x, 1.32, 0.10); g.add(w); st.wheels.push(w); add(new T.CylinderGeometry(0.05, 0.05, 0.16, 18), dk, x, 1.42, 0.10); });
      add(new T.CylinderGeometry(0.045, 0.045, 0.5, 16, 1, true), al, 0, 1.34, -0.26, PI / 2 - 0.12); add(new T.BoxGeometry(0.24, 0.16, 0.18), dk, 0.34, 0.09, -0.45);
      g.position.set(0, 0, -20.75); scene.add(g); var bk = new T.Mesh(new T.CylinderGeometry(0.17, 0.13, 0.30, 24, 1, true), std({ color: 0x123a86, roughness: 0.5, side: T.DoubleSide })); bk.position.set(-0.75, 0.15, -21.0); bk.castShadow = true; scene.add(bk); for (var i = 0; i < 9; i++) { var b = new T.Mesh(ballG, leather); b.position.set(-0.75 + Math.cos(i * 2.4) * 0.028 * Math.sqrt(i), 0.27 + 0.01 * (i % 3), -21.0 + Math.sin(i * 2.4) * 0.028 * Math.sqrt(i)); scene.add(b); }
    })();
    /* evening floodlights */
    var flood = new T.Group(); (function () { var c = document.createElement('canvas'); c.width = c.height = 128; var g = c.getContext('2d'), gr = g.createRadialGradient(64, 64, 0, 64, 64, 64); gr.addColorStop(0, 'rgba(255,250,235,1)'); gr.addColorStop(0.12, 'rgba(255,246,222,.55)'); gr.addColorStop(0.4, 'rgba(220,230,255,.12)'); gr.addColorStop(1, 'rgba(200,215,255,0)'); g.fillStyle = gr; g.fillRect(0, 0, 128, 128); var gt = new T.CanvasTexture(c);
      [[-13, -27], [13, -27], [-15, 6], [15, 6]].forEach(function (p) { var m = new T.Mesh(new T.CylinderGeometry(0.09, 0.16, 13, 12), steel); m.position.set(p[0], 6.5, p[1]); flood.add(m); var h = new T.Group(); h.position.set(p[0], 12.9, p[1]); for (var i = 0; i < 6; i++) { var l = new T.Mesh(new T.BoxGeometry(0.42, 0.34, 0.08), new T.MeshBasicMaterial({ color: 0xfffaf0, toneMapped: false, fog: false })); l.position.set((i % 3 - 1) * 0.52, Math.floor(i / 3) * 0.44, 0); h.add(l); } h.lookAt(0, 0, -9); flood.add(h); var s = new T.Sprite(new T.SpriteMaterial({ map: gt, blending: T.AdditiveBlending, depthWrite: false, transparent: true, fog: false, toneMapped: false })); s.position.set(p[0], 13.1, p[1]); s.scale.setScalar(7); flood.add(s); }); scene.add(flood); })();

    /* tracers */
    function ribbon(n, w, op) { var g = new T.BufferGeometry(), P = new Float32Array(n * 6), C = new Float32Array(n * 8), ix = []; for (var i = 0; i < n - 1; i++) { var a = i * 2; ix.push(a, a + 1, a + 2, a + 1, a + 3, a + 2); } g.setAttribute('position', new T.BufferAttribute(P, 3)); g.setAttribute('color', new T.BufferAttribute(C, 4)); g.setIndex(ix); var m = new T.Mesh(g, new T.MeshBasicMaterial({ vertexColors: true, transparent: true, depthWrite: false, side: T.DoubleSide, toneMapped: false, fog: false, opacity: op })); m.frustumCulled = false; m.renderOrder = 5; scene.add(m); return { g: g, P: P, C: C, n: n, w: w, m: m, c: new T.Color() }; }
    var tr = ribbon(56, 0.013, 0.62), arc = ribbon(34, 0, 0.42), ghost = ribbon(64, 0.05, 0.75), arc2 = ribbon(34, 0, 0.42);
    function strip(rb, from, to, fn, pw) { rb.m.visible = to > from + 1e-3; if (!rb.m.visible) return; var p = vec(), q = vec(), a = vec(), b = vec(); for (var i = 0; i < rb.n; i++) { var f = i / (rb.n - 1); fn(from + (to - from) * f, p); fn(from + (to - from) * Math.min(1.02, f + 0.01), q); if (i === rb.n - 1) { fn(from + (to - from) * 0.985, q); a.copy(p).sub(q); } else a.copy(q).sub(p); b.copy(cam.position).sub(p); a.cross(b).normalize().multiplyScalar(rb.w * (0.25 + 0.75 * f)); rb.P.set([p.x + a.x, p.y + a.y, p.z + a.z, p.x - a.x, p.y - a.y, p.z - a.z], i * 6); var al = Math.pow(f, pw || 1.4); rb.C.set([rb.c.r, rb.c.g, rb.c.b, al, rb.c.r, rb.c.g, rb.c.b, al], i * 8); } rb.g.attributes.position.needsUpdate = rb.g.attributes.color.needsUpdate = true; }
    /* pitch mark, dust, landing ring */
    function ring(a, b, col, op) { var m = new T.Mesh(new T.RingGeometry(a, b, 48), new T.MeshBasicMaterial({ color: col, transparent: true, depthWrite: false, opacity: op, toneMapped: false, fog: false, side: T.DoubleSide })); m.rotation.x = -PI / 2; m.renderOrder = 4; scene.add(m); return m; }
    var mark = ring(0, 0.052, 0xf7f2e4, 0), markR = ring(0.07, 0.085, 0xf7f2e4, 0), land = ring(0.8, 1.0, 0xf0ddb0, 0), DN = 70, dG = new T.BufferGeometry(), dP = new Float32Array(DN * 3), dV = [], s0 = 11; function rn() { s0 = (s0 * 16807) % 2147483647; return s0 / 2147483647; }
    for (i = 0; i < DN; i++) dV.push([(rn() - 0.5) * 1.6, 0.5 + rn() * 1.6, (rn() - 0.3) * 2.0]); dG.setAttribute('position', new T.BufferAttribute(dP, 3));
    var dustT = (function () { var c = document.createElement('canvas'); c.width = c.height = 32; var g = c.getContext('2d'), gr = g.createRadialGradient(16, 16, 0, 16, 16, 16); gr.addColorStop(0, 'rgba(255,255,255,.9)'); gr.addColorStop(1, 'rgba(255,255,255,0)'); g.fillStyle = gr; g.fillRect(0, 0, 32, 32); return new T.CanvasTexture(c); })(), dust = new T.Points(dG, new T.PointsMaterial({ map: dustT, size: 0.05, color: 0xb59a74, transparent: true, depthWrite: false, opacity: 0 })); dust.frustumCulled = false; scene.add(dust);
    var zones = []; if (mode === 'bowl') [[-0.05, -2, 0xf0ddb0], [-2, -5.2, 0xf0ddb0], [-5.2, -8.2, 0xf0ddb0], [-8.2, -13, 0xf0ddb0]].forEach(function (z) { var m = new T.Mesh(new T.PlaneGeometry(2.3, z[0] - z[1] - 0.06), new T.MeshBasicMaterial({ color: z[2], transparent: true, opacity: 0, depthWrite: false, toneMapped: false })); m.rotation.x = -PI / 2; m.position.set(0, 0.008, (z[0] + z[1]) / 2); m.renderOrder = 2; m.userData.z = z; scene.add(m); zones.push(m); });

    /* ---------- choreography ---------- */
    var tmp = vec(), look = vec(), ZB = -20.12;
    function toLocal(p) { return rig.root.worldToLocal(p.clone()); }
    function poseBat(t) { var tt = t - st.ti, lk = vec(3.4, 1.25, 0.45); if (st.ready) { ballAt(t, tmp); if (tt > 0.05) { var k = smooth((tt - 0.05) / 0.25); var aft = ballAt(st.ti + 0.03, vec()); tmp.lerp(aft, 0); lk = toLocal(tmp.lerp(st.C, 1 - k)); } else lk = toLocal(t < st.tRel ? st.R : tmp); } rig.solve(motion.pose(tt, lk)); if (other) { var g = other.pose(tt, lk); oBat.position.set(g.g[0], g.g[1], g.g[2]); oBat.quaternion.copy(g.bq); } rig.root.updateMatrixWorld(true); }
    function poseBowl(t) { var lk = vec(-0.3, 0.9, 19.5 + 0); if (t > st.tRel + 0.1 && st.s1) { ballAt(t, tmp); lk = toLocal(tmp); } rig.solve(bowlM.pose(t, lk)); rig.root.updateMatrixWorld(true); }
    function pose(t) { mode === 'bat' ? poseBat(t) : poseBowl(t); }
    function sweet(out, y) { return rig.bat.localToWorld(out.set(0, y === undefined ? -HU.SWEET : y, y === undefined ? 0.010 + BR * 0.92 : 0)); }
    function setup() {
      st.hold = 0; st.ready = false; rig.root.scale.x = HS; var d = st.data || {};
      if (mode === 'bat') {
        var typ = new HU.BatMotion(st.item), s = typ.shot; motion = d.path ? new HU.RealMotion(rig, typ, d.path, HS < 0, d.top) : typ; other = null;
        if (d.other && d.other.path && motion.real) { other = new HU.RealMotion(rig, typ, d.other.path, HS < 0, d.top); if (!other.real) other = null; } oBat.visible = !!other; paintOther();
        rig.root.rotation.y = HS * PI / 2; rig.root.position.set(-0.45 * HS, 0, -1.0); st.T0 = 0; st.tRel = 0.62; st.ti = 0; poseBat(0); st.C = sweet(vec());
        st.miss = !!d.miss; var R = st.R = vec(0, 1.32, -20.45), aimC = st.C.clone(); if (st.miss) { if (st.item === 'pull' || st.item === 'cut') aimC.y += 0.17; else aimC.x += (st.item === 'flick' ? 0.17 : 0.13) * HS; }
        var B = aim(R, aimC, 32.5); st.s1 = sim(R, launch(R, B, 32.5), { max: st.miss ? 3.4 * 240 : 700, stopZ: st.miss ? undefined : aimC.z, nets: st.miss, e: B.e }); st.B = st.s1.ev.bounce ? st.s1.ev.bounce.pos : B; st.tb = st.tRel + (st.s1.ev.bounce ? st.s1.ev.bounce.i : 0) * st.s1.dt;
        if (st.miss) { var q = 0; while (q < st.s1.n - 1 && st.s1.pts[q * 3 + 2] < aimC.z) q++; st.ti = st.tRel + q * st.s1.dt; } else { var ze = st.s1.pts, zn = (st.s1.n - 1) * 3 + 2; st.ti = st.tRel + (st.s1.n - 1 - clamp((ze[zn] - aimC.z) / (ze[zn] - ze[zn - 3]), 0, 1)) * st.s1.dt; }
        var deg = s.a; if (typeof d.dirDeg === 'number' && isFinite(d.dirDeg)) deg = Math.abs(d.dirDeg - s.a) > 75 ? s.a : clamp(d.dirDeg, s.a - 22, s.a + 22); var a = HS * deg * PI / 180, dir = st.dir = vec(Math.sin(a), 0, -Math.cos(a)), sp = s.s * (st.item === 'defence' ? 1 : clamp((d.batKmh || 95) / 95, 0.6, 1.25));
        st.s2 = st.miss ? null : sim(st.C, vec(dir.x * sp, s.vy, dir.z * sp), { max: 2.7 * 240, nets: true, bounced: true }); st.T = st.ti + (st.item === 'defence' || st.miss ? 1.9 : 2.3);
        st.L = clamp(d.distM || s.L, 6, 95); st.Hh = s.H * (st.L / s.L); land.position.set(st.C.x + dir.x * st.L, 0.03, st.C.z + dir.z * st.L); st.ready = true;
        st.info = { ti: st.ti, contact: [st.C.x, st.C.y, st.C.z], dir: [dir.x, dir.z], shift: rig.dbg.shift, bounceZ: st.B.z, miss: st.miss, real: !!motion.real, other: !!other };
      } else {
        var dv = DELIV[st.item] || DELIV.good; rig.root.rotation.y = 0; rig.root.position.set(0.42 * HS, 0, ZB); st.T0 = 0.55; st.tRel = bowlM.k.tR; st.s1 = null; poseBowl(st.tRel); var R2 = st.R = rig.root.localToWorld(rig.ballInHand(vec())), pc = d.paceKmh > 40 ? clamp(d.paceKmh / 3.6 * 0.95, 18, 41) : dv.pace;
        st.s1 = sim(R2, launch(R2, vec(dv.bx * HS, BR, dv.bz), pc), { max: 2.9 * 240, nets: true, stumps: true, trackCrease: true }); var ev = st.s1.ev, dt = st.s1.dt; st.tb = st.tRel + (ev.bounce ? ev.bounce.i : 0) * dt; st.B = ev.bounce ? ev.bounce.pos : vec(dv.bx, BR, dv.bz); st.tc = st.tRel + (ev.crease ? ev.crease.i : 0) * dt; st.tSt = ev.stumps ? st.tRel + ev.stumps.i * dt : null; st.ti = st.tc; st.T = st.tc + 1.5; st.ready = true;
        st.info = { ti: st.tc, releaseH: R2.y, release: [R2.x, R2.y, R2.z], hitStumps: !!ev.stumps, bounceZ: st.B.z };
      }
      st.arcT = mode === 'bat' ? [st.ti - 0.16, st.ti + 0.20] : [bowlM.k.tF - 0.06, st.tRel + 0.05]; st.arcP = new Float32Array(61 * 6); st.arcO = other ? new Float32Array(61 * 6) : null; var e1 = vec(), e2 = vec();
      for (var w = 0; w <= 60; w++) { var tw = st.arcT[0] + (st.arcT[1] - st.arcT[0]) * w / 60; pose(tw); if (mode === 'bat') { sweet(e1, -0.26); sweet(e2, -0.665); } else { rig.root.localToWorld(rig.ballInHand(e2)); rig.root.localToWorld(e1.copy(rig.P[rig.ix.upperarm_r])).lerp(e2, 0.72); } st.arcP.set([e1.x, e1.y, e1.z, e2.x, e2.y, e2.z], w * 6); if (other) { oBat.updateMatrixWorld(true); oBat.localToWorld(e1.set(0, -0.26, 0)); oBat.localToWorld(e2.set(0, -0.665, 0)); st.arcO.set([e1.x, e1.y, e1.z, e2.x, e2.y, e2.z], w * 6); } }
      mark.position.set(st.B.x, 0.012, st.B.z); markR.position.copy(mark.position); st.t = st.T0; st.lastPh = ''; st.snap = true; st.dirty = 3; if (o.onSetup) o.onSetup(self.info());
    }
    function ballAt(t, out) {
      if (t < st.tRel) { if (mode === 'bat') return out.copy(st.R).setZ(st.R.z - 0.5 * smooth((st.tRel - t) / 0.12)).setY(st.R.y + 0.03 * smooth((st.tRel - t) / 0.12)); return rig.root.localToWorld(rig.ballInHand(out)); }
      if (mode === 'bat' && !st.miss && t > st.ti) return at(st.s2, (t - st.ti) / st.s2.dt, out); return at(st.s1, (t - st.tRel) / st.s1.dt, out);
    }
    function netHit() { var s = mode === 'bat' && !st.miss ? st.s2 : st.s1, b = mode === 'bat' && !st.miss ? st.ti : st.tRel; return s && s.ev.net ? { t: b + s.ev.net.i * s.dt, p: s.ev.net.pos, n: s.ev.net.n } : null; }

    function sweep(rb, tb, a0, h0, h1, end, t) { rb.m.material.opacity = 0.40 * (1 - smooth((t - end + 0.03) / 0.18)); for (var i = 0; i < rb.n; i++) { var f = i / (rb.n - 1), q = clamp((a0 + (h1 - a0) * f - h0) / (end - h0) * 60, 0, 59.999), q0 = Math.floor(q), qf = q - q0; for (var c = 0; c < 6; c++) rb.P[i * 6 + c] = tb[q0 * 6 + c] * (1 - qf) + tb[q0 * 6 + 6 + c] * qf; var al = f * f; rb.C.set([rb.c.r, rb.c.g, rb.c.b, 0.02 * al, rb.c.r, rb.c.g, rb.c.b, al], i * 8); } rb.g.attributes.position.needsUpdate = rb.g.attributes.color.needsUpdate = true; }
    function paintOther() { if (!oMat) return; var o = st.data && st.data.other, c = { early: [0x55aeff, 0x1668b8], good: [0xc4ee4a, 0x6e9e12], late: [0xff7a3d, 0xb23a08] }[o && o.tone] || [0xf7f2e4, 0xf7f2e4], h = c[st.theme === 'light' ? 1 : 0]; oMat.color.setHex(h); arc2.c.setHex(h); }
    function frame(real) {
      var t = st.t;
      var i, al, h0 = st.arcT[0], h1 = Math.min(t, st.arcT[1]), a0 = Math.max(h0, t - 0.17), end = st.arcT[1]; arc.m.visible = h1 > a0 + 0.004 && t < end + 0.16; // swing arc, sampled once per ball in setup
      if (arc.m.visible) sweep(arc, st.arcP, a0, h0, h1, end, t); arc2.m.visible = arc.m.visible && !!st.arcO; if (arc2.m.visible) sweep(arc2, st.arcO, a0, h0, h1, end, t);
      if (other) { var ow = smooth((t - st.ti + 0.95) / 0.3) * (1 - smooth((t - st.ti - 0.75) / 0.3)); oBat.visible = ow > 0.02; oMat.opacity = 0.6 * ow; }
      if (st.wheels) { st.wheels[0].rotation.y = t * 60; st.wheels[1].rotation.y = -t * 60; }
      pose(t); ballAt(t, ball.position); var spin = t > st.tRel ? (t - st.tRel) : 0, fl = mode === 'bat' && !st.miss && t > st.ti ? 2 : 1; ball.rotation.set(-spin * (fl === 2 ? 34 : 46), 0, PI / 2 + 0.12); ball.visible = !(mode === 'bat' && t < st.tRel - 0.13);
      ballSh.position.set(ball.position.x, 0.007, ball.position.z); var bh = ball.position.y; ballSh.scale.setScalar(1 + bh * 0.8); ballSh.material.opacity = 0.55 * Math.exp(-bh * 2.2); ballSh.visible = ball.visible;
      ['l', 'r'].forEach(function (s, i) { var b = rig.P[rig.ix['foot_' + s]].clone(), e = rig.P[rig.ix['ball_' + s]]; b.lerp(e, 0.55); var y = Math.min(rig.P[rig.ix['foot_' + s]].y - 0.08, e.y - 0.01); rig.root.localToWorld(b); var dx = e.x - rig.P[rig.ix['foot_' + s]].x, dz = e.z - rig.P[rig.ix['foot_' + s]].z; footSh[i].position.set(b.x, 0.0065, b.z); footSh[i].rotation.set(-PI / 2, rig.root.rotation.y + HS * Math.atan2(dx, dz), 0); footSh[i].material.opacity = 0.62 * Math.exp(-Math.max(0, y) * 14); });
      /* camera */
      var pr = CAMS[mode][st.cam] || CAMS[mode].behind, pos = vec(pr.pos[0] * HS, pr.pos[1], pr.pos[2]), lk = vec(pr.look[0] * HS, pr.look[1], pr.look[2]), fov = pr.fov, kf;
      if (pr.rel) { var pz2 = rig.P[rig.ix.pelvis].z + ZB; var hold = Math.min(pz2, ZB + 3.0); if (st.cam === 'behind') hold = Math.min(pz2, ZB + 0.6); pos.z += hold; lk.z += hold; if (t > st.tRel) { kf = smooth((t - st.tRel) / 0.7) * pr.follow; var lq = ball.position.clone().sub(lk).multiplyScalar(kf); if (lq.length() > (pr.max || 99)) lq.setLength(pr.max); lk.add(lq); } }
      else if (pr.follow && t > (mode === 'bat' ? st.ti : st.tRel)) { kf = smooth((t - (mode === 'bat' ? st.ti + 0.05 : st.tRel)) / 0.9) * pr.follow; var lm = ball.position.clone().sub(lk).multiplyScalar(kf), ml = pr.max || 9; if (lm.length() > ml) lm.setLength(ml); lk.add(lm); }
      if (st.cam === 'behind' && mode === 'bat') { var push = smooth((t - st.ti + 0.6) / 0.6) * (1 - smooth((t - st.ti - 0.3) / 0.9)); fov -= 4 * push; }
      if (st.yaw || st.tilt || st.zoom !== 1) { var dx = pos.x - lk.x, dz = pos.z - lk.z, dy = pos.y - lk.y, cy = Math.cos(st.yaw), sy = Math.sin(st.yaw); if (st.cam === 'top') { cam.up.set(Math.sin(st.yaw), 0, -Math.cos(st.yaw)); } else { var L2 = Math.hypot(dx, dz), e = clamp(Math.atan2(dy, L2) + st.tilt, 0.0, 1.35), LL = Math.hypot(L2, dy) * st.zoom, ang = Math.atan2(dx, dz) + st.yaw; pos.set(lk.x + Math.sin(ang) * Math.cos(e) * LL, Math.max(0.25, lk.y + Math.sin(e) * LL), lk.z + Math.cos(ang) * Math.cos(e) * LL); } if (st.cam === 'top') pos.y *= st.zoom; }
      if (st.cam !== 'top' || !st.yaw) cam.up.set(0, st.cam === 'top' ? 0 : 1, st.cam === 'top' ? -1 : 0);
      var ease = st.snap ? 1 : 1 - Math.exp(-(real || 0.016) * 7); camPos.lerp(pos, ease); camLook.lerp(lk, ease); camFov += (fov * (cam.aspect < 0.8 ? 1 + (0.8 - cam.aspect) * 0.6 : 1) - camFov) * ease; if (camPos.distanceToSquared(pos) > 1e-5 || camLook.distanceToSquared(lk) > 1e-5) st.dirty = Math.max(st.dirty, 1); st.snap = false; cam.position.copy(camPos); cam.lookAt(camLook); if (Math.abs(cam.fov - camFov) > 0.01) { cam.fov = camFov; cam.updateProjectionMatrix(); }
      sky.position.set(0, 0, 0);
      /* light follows the action so shadows stay crisp */
      var foc = mode === 'bat' ? vec(-0.2 * HS, 0.7, -1.35) : vec(0.35 * HS, 0.7, rig.P[rig.ix.pelvis].z + ZB + 0.2); sun.target.position.copy(foc); sun.position.copy(foc).addScaledVector(sunDir, 16); rim.target.position.copy(foc);
      /* tracers and marks */
      if (t > st.tRel) strip(tr, Math.max(st.tRel, t - 0.55), t, ballAt, 1.6); else tr.m.visible = false;
      netU.hp.value.y = -99; var nh = netHit(); if (nh && t >= nh.t) { netU.hp.value.copy(nh.p); netU.hn.value.copy(nh.n); netU.ht.value = Math.max(0.0015, t - nh.t); }
      var mo = smooth((t - st.tb) * 8); mark.material.opacity = mo * 0.85; var mu = (t - st.tb) / 0.5; markR.material.opacity = mu > 0 && mu < 1 ? 1 - mu : 0; markR.scale.setScalar(1 + Math.max(0, mu) * 2.4);
      var du = (t - st.tb) / 0.55; if (du > 0 && du < 1) { var s = t - st.tb; for (i = 0; i < DN; i++) { dP[i * 3] = st.B.x + dV[i][0] * s * (1 - s * 0.6); dP[i * 3 + 1] = Math.max(0.01, 0.01 + dV[i][1] * s - 3.4 * s * s); dP[i * 3 + 2] = st.B.z + dV[i][2] * s * (1 - s * 0.6); } dG.attributes.position.needsUpdate = true; dust.material.opacity = 0.55 * (1 - du); } else dust.material.opacity = 0;
      if (mode === 'bat') { // projected path beyond the net
        var sh2 = st.miss || st.item === 'defence' ? 0 : smooth((t - st.ti - 0.35) / 0.5); land.material.opacity = sh2 * 0.8; ghost.m.material.opacity = 0.6 * sh2; if (sh2 > 0) strip(ghost, 0, 1, function (q, out) { q = Math.min(1, q); return out.set(st.C.x + st.dir.x * st.L * q, st.Hh > 0 ? st.C.y * (1 - q) + st.Hh * 4 * q * (1 - q) + 0.05 : 0.07 + (st.C.y - 0.07) * Math.pow(1 - q, 6), st.C.z + st.dir.z * st.L * q); }, 0.7); else ghost.m.visible = false;
      } else {
        ghost.m.visible = false; zones.forEach(function (m) { var z = m.userData.z, on = st.B.z <= z[0] && st.B.z > z[1]; m.material.opacity = (on ? 0.20 : 0.05) * smooth((t - st.tb) * 5); });
        var ts = st.tSt; stumps.forEach(function (p, i) { var k = ts !== null && t > ts ? 1 - Math.exp(-(t - ts) * 5) : 0, mid = Math.abs(st.s1.ev.stumps ? st.s1.ev.stumps.pos.x - p.position.x : 9) < 0.06; p.rotation.x = k * (mid ? 1.05 : 0.22); p.rotation.z = k * (1 - i) * 0.10; });
        bails.forEach(function (b, i) { if (ts !== null && t > ts) { var s = t - ts; b.m.position.set(b.home.x + (i ? 0.7 : -0.5) * s, Math.max(0.012, b.home.y + 2.9 * s - 4.9 * s * s), b.home.z + 1.7 * Math.min(s, 0.85)); var q = Math.min(s, 0.85); b.m.rotation.set(q * 15, q * 9, q * 5); } else { b.m.position.copy(b.home); b.m.rotation.set(0, 0, 0); } });
      }
      r.render(scene, cam);
      if (o.onProgress) o.onProgress((t - st.T0) / (st.T - st.T0)); var ph;
      if (mode === 'bat') ph = t < st.tRel ? 'ready' : t < st.tb ? 'air' : t < st.ti ? 'pitch' : t < st.ti + 0.5 ? 'hit' : 'shot'; else ph = t < bowlM.k.tB - 0.31 ? 'run' : t < st.tRel ? 'gather' : t < st.tb ? 'air' : t < st.tc ? 'pitch' : 'arrive';
      if (ph !== st.lastPh) { st.lastPh = ph; if (o.onPhase) o.onPhase(ph); }
    }

    /* touch: drag to orbit, pinch to zoom */
    var pts = {}, pin = 0; function cnt() { return Object.keys(pts).length; } function gap() { var k = Object.keys(pts); return Math.hypot(pts[k[0]].x - pts[k[1]].x, pts[k[0]].y - pts[k[1]].y); }
    function pd(e) { pts[e.pointerId] = { x: e.clientX, y: e.clientY }; if (cnt() === 2) pin = gap(); try { canvas.setPointerCapture(e.pointerId); } catch (x) {} }
    function pmv(e) { var p = pts[e.pointerId]; if (!p) return; var dx = e.clientX - p.x, dy = e.clientY - p.y; p.x = e.clientX; p.y = e.clientY; if (cnt() === 1) { st.yaw -= dx * 0.008; st.tilt = clamp(st.tilt + dy * 0.005, -0.6, 1.2); } else if (cnt() === 2) { var g = gap(); st.zoom = clamp(st.zoom * pin / Math.max(20, g), 0.45, 1.8); pin = g; } st.dirty = 2; }
    function pu(e) { delete pts[e.pointerId]; }
    canvas.addEventListener('pointerdown', pd); canvas.addEventListener('pointermove', pmv); canvas.addEventListener('pointerup', pu); canvas.addEventListener('pointercancel', pu);
    var parent = canvas.parentElement; function resize() { var w = parent.clientWidth || 390, h = parent.clientHeight || 520; r.setPixelRatio(ratio); r.setSize(w, h, false); cam.aspect = w / h; cam.updateProjectionMatrix(); st.dirty = 3; st.snap = true; } resize(); var ro = window.ResizeObserver ? new ResizeObserver(resize) : null; if (ro) ro.observe(parent);
    var last = performance.now(), slow = 0, nf = 0;
    function loop(now) {
      if (dead) return; raf = requestAnimationFrame(loop); var real = (now - last) / 1000, dt = Math.min(0.05, real); last = now;
      if (st.playing) { // automatic slow-motion through the key moment
        var k = Math.exp(-Math.pow((st.t - (mode === 'bat' ? st.ti : st.tRel)) / 0.11, 2)), sp = st.speed * (1 - 0.55 * k * (st.speed > 0.3 ? 1 : 0.4)); if (st.t < st.T) st.t = Math.min(st.T, st.t + dt * sp); else { st.hold += dt; if (st.hold > 1.4) { st.hold = 0; st.t = st.T0; } } st.dirty = Math.max(st.dirty, 1);
        if (real < 0.25) { slow += real; if (++nf >= 45) { var av = slow / nf; nf = 0; slow = 0; if (av > 0.027 && ratio > 0.95 && !o.fixedRatio) { ratio = Math.max(0.95, ratio * 0.82); resize(); st.snap = false; } } }
      }
      if (st.dirty > 0) { st.dirty--; frame(real); }
    }
    self.__rig = rig; // for the checks
    self.info = function () { var s = st.T - st.T0; return { dur: s, rel: (st.tRel - st.T0) / s, bounce: (st.tb - st.T0) / s, key: (st.ti - st.T0) / s, data: st.info }; };
    self.setTheme = function (t) {
      st.theme = t; paintOther(); var Lt = t === 'light'; SX = mode === 'bat' ? HS : -HS; skyU.sx.value = SX; scene.environment = envOf(Lt ? 'light' : 'dark'); skyU.tex.value = Lt ? A.skyDay : A.skyDusk; scene.fog.color.set(Lt ? 0xc3d3df : 0x0e1420); flood.visible = !Lt; leather.color.setHex(ballMat[Lt ? 'light' : 'dark']); st.dk.value = Lt ? 0 : 1;
      if (Lt) { sunDir.set(0.80 * SX, 0.62, -0.42).normalize(); sun.color.set(0xfff0d8); sun.intensity = 2.5; rim.intensity = 0.25; rim.color.set(0xbfd6ff); rim.position.set(-8 * SX, 6, 6); r.toneMappingExposure = 0.95; gu.gK.value.setRGB(0.92, 1.05, 0.55); netCol.set(0x0d1410); }
      else { sunDir.set(0.55 * SX, 0.78, -0.62).normalize(); sun.color.set(0xfff6e6); sun.intensity = 1.55; rim.intensity = 0.7; rim.color.set(0xcfe0ff); rim.position.set(-10 * SX, 9, 8); r.toneMappingExposure = 0.95; gu.gK.value.setRGB(0.55, 0.72, 0.42); netCol.set(0x1e2627); }
      [tr.c, arc.c, ghost.c].forEach(function (c, i) { c.set(i === 0 ? 0xff5a45 : 0xf0ddb0); }); scene.traverse(function (x) { if (x.material && x.material.isMeshLambertMaterial) x.material.color.copy(netCol); if (x.material && x.material.isMeshStandardMaterial && !x.userData.ei) { x.material.userData.e = x.material.userData.e || x.material.envMapIntensity; x.material.envMapIntensity = x.material.userData.e * (Lt ? 1.0 : 0.95); } }); st.dirty = 3;
    };
    self.setItem = function (k, d) { st.item = k; st.data = d || {}; setup(); }; self.setLefty = function (l) { var h = l ? -1 : 1; if (h !== HS) { HS = h; setup(); self.setTheme(st.theme); } };
    self.setCam = function (k) { st.cam = k; st.yaw = st.tilt = 0; st.zoom = 1; st.snap = (k === 'top'); st.dirty = 3; }; self.setSpeed = function (v) { st.speed = v; };
    self.play = function () { if (st.t >= st.T - 0.01) st.t = st.T0; st.playing = true; }; self.pause = function () { st.playing = false; }; self.isPlaying = function () { return st.playing; };
    self.restart = function () { st.t = st.T0; st.hold = 0; st.playing = true; st.snap = true; }; self.seek = function (f) { st.t = st.T0 + clamp(f, 0, 1) * (st.T - st.T0); st.playing = false; st.dirty = 2; }; self.still = function () { st.playing = false; st.t = st.ti + (mode === 'bat' ? 0.0 : 0.1); st.dirty = 3; };
    self.renderAt = function (f, c) { st.playing = false; if (c) { st.cam = c.cam || st.cam; st.yaw = c.yaw || 0; st.tilt = c.tilt || 0; st.zoom = c.zoom || 1; } st.t = f.abs !== undefined ? f.abs : f.key !== undefined ? (mode === 'bat' ? st.ti : st.tRel) + f.key : st.T0 + f * (st.T - st.T0); st.snap = true; frame(1); st.dirty = 0; return { dbg: rig.dbg, info: st.info, tri: r.info.render.triangles, calls: r.info.render.calls }; };
    self._ = { rig: rig, st: st, cam: cam, scene: scene, r: r, CAMS: CAMS };
    self.destroy = function () { dead = true; cancelAnimationFrame(raf); if (ro) ro.disconnect(); canvas.removeEventListener('pointerdown', pd); canvas.removeEventListener('pointermove', pmv); canvas.removeEventListener('pointerup', pu); canvas.removeEventListener('pointercancel', pu); scene.traverse(function (x) { if (x.material && x.material.dispose) x.material.dispose(); }); r.dispose(); };
    setup(); self.setTheme(st.theme); if (o.still) self.still(); raf = requestAnimationFrame(loop); return self;
  }
  window.Nets3D = { create: create, preload: preload, ready: function () { return !!A; } };
})();
