// The laptop's camera watches where the player stands, so the batter can move with them.
const L = { nose: 0, shL: 11, shR: 12, wrL: 15, wrR: 16, hipL: 23, hipR: 24, anL: 27, anR: 28 }, BONES = [[11, 12], [11, 13], [13, 15], [12, 14], [14, 16], [11, 23], [12, 24], [23, 24], [23, 25], [25, 27], [24, 26], [26, 28]];
const FOCAL = .74; // in picture widths: a usual laptop camera sees about 68 degrees across
const mid = (a, b) => a.map((x, i) => (x + b[i]) / 2), clamp = (x, a, b) => Math.max(a, Math.min(b, x));
// Where is the body? x: metres to the player's own right of the camera, z: metres from it. hands: from the hips, [right, up], or null if hidden.
export function locate({ lm, world }, aspect) {
  const seen = i => lm[i][2] > .5, core = [L.shL, L.shR, L.hipL, L.hipR]; if (!core.every(seen)) return null;
  // how big the body looks, against how big it is in the same pose, tells how far away it is; bending over doesn't fool it
  const use = core.concat([25, 26, 27, 28].filter(seen)), flat = use.map(i => [lm[i][0], lm[i][1] / aspect]), real = use.map(i => [world[i][0], world[i][1]]), spread = p => { const c = p.reduce((a, q) => [a[0] + q[0] / p.length, a[1] + q[1] / p.length], [0, 0]); return Math.sqrt(p.reduce((s, q) => s + (q[0] - c[0]) ** 2 + (q[1] - c[1]) ** 2, 0)); };
  const z = clamp(FOCAL * spread(real) / Math.max(1e-4, spread(flat)), .4, 8), hip = mid(lm[L.hipL], lm[L.hipR]), hw = mid(world[L.hipL], world[L.hipR]), hand = seen(L.wrL) && seen(L.wrR) ? mid(world[L.wrL], world[L.wrR]) : null;
  const ys = [L.nose, L.anL, L.anR].map(i => lm[i]), whole = ys.every(p => p[2] > .5 && p[1] > .01 && p[1] < .99);
  return { x: -(hip[0] - .5) * z / FOCAL, z, hands: hand && [-(hand[0] - hw[0]), -(hand[1] - hw[1])], whole, close: z < 1.3 };
}
// Turns those places into steps: smooth when standing, quick when moving, and still when the player only sways
export class Steps {
  constructor() { this.home = null; this.now = null; this.out = { x: 0, z: 0 }; }
  center() { this.home = null; this.pool = []; }
  push(b, dt) {
    if (!this.now) this.now = { x: b.x, z: b.z }; const n = this.now; for (const [k, slow, fast] of [['x', 5, .03], ['z', 3, .10]]) { const e = b[k] - n[k]; n[k] += e * (1 - Math.exp(-dt * (slow + 14 * clamp((Math.abs(e) - fast) / .12, 0, 1)))); }
    if (!this.home) { const p = this.pool ||= []; this.clock = (this.clock || 0) + dt; p.push([n.x, n.z, this.clock]); while (this.clock - p[0][2] > .9) p.shift(); const r = i => Math.max(...p.map(q => q[i])) - Math.min(...p.map(q => q[i])); if (p.length < 4 || this.clock - p[0][2] < .6 || r(0) > .08 || r(1) > .16) return this.out; this.home = { x: n.x, z: n.z }; }
    const ease = (v, d) => Math.sign(v) * Math.max(0, Math.abs(v) - d); this.out = { x: ease(n.x - this.home.x, .04) * 1.1, z: ease(this.home.z - n.z, .08) * 1.15 }; return this.out;
  }
}
export class BodyCam {
  constructor(video, canvas) { this.video = video; this.canvas = canvas; this.steps = new Steps(); this.state = 'off'; this.last = 0; }
  async start() {
    if (this.state !== 'off') return; const run = this.run = {}; this.set('Asking for the camera');
    try { this.stream = await navigator.mediaDevices.getUserMedia({ video: { width: { ideal: 640 }, height: { ideal: 480 }, frameRate: { ideal: 30 }, facingMode: 'user' }, audio: false }); }
    catch (e) { this.state = 'off'; throw new Error(e.name === 'NotAllowedError' ? 'Camera access was refused. Allow it from the icon in the address bar, then turn this on again.' : e.name === 'NotFoundError' ? 'This laptop has no camera.' : 'The camera couldn\'t start. Another app may be using it.'); }
    if (this.run !== run) { this.stream.getTracks().forEach(t => t.stop()); return; }
    this.video.srcObject = this.stream; await this.video.play().catch(() => {}); this.set('Loading body tracking');
    const w = this.worker = new Worker('/js/cam-worker.js'); await new Promise((ok, no) => { const late = setTimeout(() => no(new Error('Body tracking took too long to load. Check the internet connection and try again.')), 60000); w.onerror = e => { console.warn('camera worker', e.message); clearTimeout(late); no(new Error('Body tracking couldn\'t load in this browser.')); }; w.onmessage = ({ data }) => { clearTimeout(late); if (data.error) console.warn('camera worker', data.error); data.ready ? ok() : no(new Error('Body tracking couldn\'t load in this browser.')); }; w.postMessage({ start: true, cpu: this.cpu }); }).catch(e => { this.stop(); throw e; });
    if (this.run !== run) return; w.onmessage = ({ data }) => this.seen(data); this.state = 'on'; this.set('Stand where the camera can see you'); this.busy = false; this.tick(run);
  }
  stop() { this.run = null; this.state = 'off'; this.worker?.terminate(); this.worker = null; this.stream?.getTracks().forEach(t => t.stop()); this.stream = null; this.video.srcObject = null; this.steps = new Steps(); this.body = null; this.canvas.getContext('2d').clearRect(0, 0, 1e4, 1e4); }
  set(text) { this.note = text; this.onNote?.(text); }
  async tick(run) { // at most one picture at a time, 24 a second
    if (this.run !== run) return; const t = performance.now(), v = this.video;
    if (!this.busy && v.readyState >= 2 && t - this.last > 40) { this.last = t; this.busy = true; this.aspect = v.videoWidth / v.videoHeight || 4 / 3; try { const pic = await createImageBitmap(v, { resizeWidth: 384, resizeHeight: Math.round(384 / this.aspect) }); if (this.run === run) this.worker.postMessage({ pic, t }, [pic]); } catch { this.busy = false; } }
    setTimeout(() => this.tick(run), 8);
  }
  seen({ body, t }) {
    this.busy = false; const dt = clamp((t - (this.at || t - 40)) / 1000, .01, .3); this.at = t; const b = this.body = body && locate(body, this.aspect); this.rate = (this.rate || 0) * .9 + .1 / dt;
    if (b) { this.steps.push(b, dt); this.lost = 0; } else this.lost = (this.lost || 0) + dt;
    this.set(!b ? 'Can\'t see you. Step back into view' : b.close ? 'Step back a little' : this.steps.home ? 'Following you' : 'Stand still for a moment'); this.draw(body); if (b) this.onBody?.(b, this.steps.out, dt);
  }
  draw(body) {
    const c = this.canvas, g = c.getContext('2d'), W = c.width, H = c.height; g.clearRect(0, 0, W, H); if (!body) return; const P = i => [(1 - body.lm[i][0]) * W, body.lm[i][1] * H]; g.strokeStyle = this.steps.home ? '#D4FF3A' : '#fff'; g.lineWidth = 5; g.lineCap = 'round';
    for (const [a, b] of BONES) if (body.lm[a][2] > .4 && body.lm[b][2] > .4) { g.beginPath(); g.moveTo(...P(a)); g.lineTo(...P(b)); g.stroke(); }
  }
}
