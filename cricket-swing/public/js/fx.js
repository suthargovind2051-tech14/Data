// Sparks, dust, flames and fireworks: one small cloud of points that everything shares.
const T = window.THREE, N = 700;
export class Fx {
  constructor(scene) {
    this.i = 0; this.live = 0; this.p = Array.from({ length: N }, () => ({ t: 1, life: 0 })); this.todo = [];
    const g = this.g = new T.BufferGeometry(); g.setAttribute('position', new T.BufferAttribute(new Float32Array(N * 3), 3)); g.setAttribute('tint', new T.BufferAttribute(new Float32Array(N * 4), 4)); g.setAttribute('size', new T.BufferAttribute(new Float32Array(N), 1)); g.setAttribute('glow', new T.BufferAttribute(new Float32Array(N), 1));
    this.u = { h: { value: 800 } }; this.m = new T.Points(g, new T.ShaderMaterial({ uniforms: this.u, transparent: true, depthWrite: false, blending: T.CustomBlending, blendSrc: T.OneFactor, blendDst: T.OneMinusSrcAlphaFactor,
      vertexShader: 'attribute vec4 tint; attribute float size; attribute float glow; uniform float h; varying vec4 c; varying float a; void main() { c = tint; a = glow; vec4 p = modelViewMatrix * vec4(position, 1.); gl_Position = projectionMatrix * p; gl_PointSize = min(220., size * h / max(.2, -p.z)); }',
      fragmentShader: 'varying vec4 c; varying float a; void main() { float d = length(gl_PointCoord - .5) * 2.; if (d > 1. || c.a < .004) discard; float k = mix(1. - d * d, exp(-d * d * 5.), a) * c.a; gl_FragColor = vec4(c.rgb * k, k * (1. - a)); }' }));
    this.m.frustumCulled = false; this.m.visible = false; this.m.renderOrder = 12; scene.add(this.m);
  }
  add(o) { Object.assign(this.p[this.i], { t: 0, g: 9.8, drag: .6, grow: 0, glow: 0, a: 1 }, o); this.i = (this.i + 1) % N; }
  dust([x, , z], k = 1) { for (let i = 0; i < 26; i++) { const a = Math.random() * 6.28, v = (.3 + Math.random() * 1.1) * k; this.add({ p: [x, .03, z], v: [Math.cos(a) * v, .5 + Math.random() * 1.5 * k, Math.sin(a) * v + .9], life: .35 + Math.random() * .5, size: .035 + Math.random() * .05, grow: .16, c: [.62, .50, .33], a: .34, g: 3, drag: 2.6 }); } }
  chips([x, y, z]) { for (let i = 0; i < 16; i++) this.add({ p: [x, y, z], v: [(Math.random() - .5) * 3, Math.random() * 2, (Math.random() - .5) * 3 - 1], life: .18 + Math.random() * .2, size: .012 + Math.random() * .014, c: [1, .95, .8], glow: 1, a: .9 }); }
  burst([x, y, z], c) { for (let i = 0; i < 90; i++) { const u = Math.random() * 2 - 1, a = Math.random() * 6.28, s = Math.sqrt(1 - u * u), v = 24 + Math.random() * 7; this.add({ p: [x, y, z], v: [Math.cos(a) * s * v, u * v, Math.sin(a) * s * v], life: 1.2 + Math.random() * 1, size: 1.15, c, glow: 1, g: 4, drag: 1.5 }); } }
  flame([x, z], T0 = 1.1) { this.todo.push({ t: 0, end: T0, x, z }); }
  // a four: flames by the rope. A six: fireworks over the roof as well
  party(six) { for (const [x, z] of [[-34, -56], [-18, -65], [18, -65], [34, -56], [-52, 16], [52, 16]]) this.flame([x, z], six ? 2 : 1.2); if (six) for (let i = 0; i < 7; i++) this.todo.push({ t: -.3 - i * .38, boom: [(i % 2 ? 1 : -1) * (14 + Math.random() * 42), 36 + Math.random() * 12, -84 + Math.random() * 10], c: [[1, .55, .15], [.35, .7, 1], [.8, 1, .25], [1, .3, .45]][i % 4] }); }
  update(dt, height) {
    this.todo = this.todo.filter(o => { o.t += dt; if (o.boom) { if (o.t < 0) return true; this.burst(o.boom, o.c); return false; } for (let i = 0; i < 2; i++) this.add({ p: [o.x + (Math.random() - .5) * .5, .4, o.z], v: [(Math.random() - .5) * 1.2, 10 + Math.random() * 4, (Math.random() - .5) * 1.2], life: .45 + Math.random() * .3, size: 1.7, grow: 1.4, c: [1, .42 + Math.random() * .2, .08], glow: 1, a: .75, g: 3, drag: 1.2 }); return o.t < o.end; });
    const A = this.g.attributes; let live = 0; this.p.forEach((q, i) => { if (q.t >= q.life) { if (A.size.array[i]) { A.size.array[i] = 0; A.tint.array[i * 4 + 3] = 0; live = 1; } return; } live++; q.t += dt; const f = Math.max(0, 1 - q.t / q.life), d = Math.exp(-q.drag * dt); for (let j = 0; j < 3; j++) { q.v[j] *= d; if (j === 1) q.v[1] -= q.g * dt; q.p[j] += q.v[j] * dt; } if (q.p[1] < .02) { q.p[1] = .02; q.v[1] = 0; } A.position.array.set(q.p, i * 3); A.tint.array.set([...q.c, q.a * f], i * 4); A.size.array[i] = q.size + q.grow * q.t; A.glow.array[i] = q.glow; });
    if (live || this.live) for (const k in A) A[k].needsUpdate = true; this.live = live; this.m.visible = live > 0; this.u.h.value = height;
  }
}
