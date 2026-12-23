// Direct phone <-> laptop link (WebRTC). The server is only used to introduce them.
import { ClockSync } from './motion.js';
const ICE = [{ urls: ['stun:stun.l.google.com:19302', 'stun:stun.cloudflare.com:3478'] }];
const ALPHA = 'ABCDEFGHJKLMNPQRSTUVWXYZ23456789';
const wait = ms => new Promise(r => setTimeout(r, ms));
const rnd = (n, set) => [...crypto.getRandomValues(new Uint8Array(n))].map(b => set[b % set.length]).join('');
export const newRoom = () => rnd(6, ALPHA);
const api = (room, kind, id) => `/api/signal?room=${room}&kind=${kind}${id ? '&id=' + id : ''}`;
async function send(room, kind, body) {
  const r = await fetch(api(room, kind), { method: 'POST', body: JSON.stringify(body) });
  if (!r.ok) throw new Error('Pairing server said ' + r.status);
}
const gathered = pc => pc.iceGatheringState === 'complete' ? Promise.resolve() :
  Promise.race([wait(2500), new Promise(r => pc.addEventListener('icegatheringstatechange', () => pc.iceGatheringState === 'complete' && r()))]);

class Base extends EventTarget {
  emit(type, detail) { this.dispatchEvent(new CustomEvent(type, { detail })); }
  on(type, f) { this.addEventListener(type, e => f(e.detail)); return this; }
  open = false;
  setup(pc) {
    this.pc = pc; let lost;
    this.motion = pc.createDataChannel('motion', { negotiated: true, id: 1, ordered: false, maxRetransmits: 0 });
    this.ctl = pc.createDataChannel('ctl', { negotiated: true, id: 2 });
    this.motion.binaryType = 'arraybuffer';
    const live = () => { if (!this.open && this.pc === pc && this.motion.readyState === 'open' && this.ctl.readyState === 'open') { this.open = true; this.emit('open'); } };
    const down = () => { if (this.pc !== pc) return; clearTimeout(lost); const was = this.open; this.open = false; this.pc = null; pc.close(); this.emit('close', was); };
    this.motion.onopen = this.ctl.onopen = live; this.ctl.onclose = down;
    this.ctl.onmessage = e => { let m; try { m = JSON.parse(e.data); } catch { return; } this.emit('msg', m); };
    this.motion.onmessage = e => this.onMotion(e.data);
    pc.onconnectionstatechange = () => {
      clearTimeout(lost);
      if (pc.connectionState === 'failed') down();
      if (pc.connectionState === 'disconnected') lost = setTimeout(down, 4000);
    };
    this.down = down;
  }
  tell(m) { if (this.ctl?.readyState === 'open') this.ctl.send(JSON.stringify(m)); }
}

export class Laptop extends Base {
  constructor() { super(); this.room = newRoom(); this.clock = new ClockSync(); this.got = 0; this.lost = 0; this.seq = null; this.times = []; }
  async listen() { // look for a phone until one connects
    const began = Date.now(); let bad = 0; this.stopped = false;
    while (!this.stopped) {
      if (!this.open && !this.pc && !document.hidden) {
        try {
          const r = await fetch(api(this.room, 'offer')); if (r.status === 200) await this.accept(await r.json()); else if (!r.ok) throw 0;
          if (bad > 2) this.emit('server', true); bad = 0;
        } catch { if (++bad === 3) this.emit('server', false); }
        if (!this.everOpen && Date.now() - began > 20 * 60e3) { this.stopped = true; this.emit('expired'); return; }
      }
      await wait(Date.now() - began > 180e3 ? 2500 : 1100);
    }
  }
  async accept(o) {
    const pc = new RTCPeerConnection({ iceServers: ICE }); this.setup(pc);
    this.clock = new ClockSync(); this.seq = null; this.got = this.lost = 0; this.times = [];
    this.emit('joining');
    setTimeout(() => { if (this.pc === pc && !this.open) this.down(); }, 15000);
    try {
      await pc.setRemoteDescription({ type: 'offer', sdp: o.sdp }); await pc.setLocalDescription(await pc.createAnswer()); await gathered(pc);
      await send(this.room, 'answer', { id: o.id, sdp: pc.localDescription.sdp });
    } catch (e) { this.down(); throw e; }
    this.addEventListener('open', () => { this.everOpen = true; this.ping(pc, 0); }, { once: true });
  }
  ping(pc, n) {
    if (this.pc !== pc) return;
    if (this.motion.readyState === 'open') this.motion.send(JSON.stringify({ p: performance.now() }));
    setTimeout(() => this.ping(pc, n + 1), n < 20 ? 120 : 700);
  }
  onMotion(d) {
    const now = performance.now();
    if (typeof d === 'string') { let m; try { m = JSON.parse(d); } catch { return; } if (Number.isFinite(m.p) && Number.isFinite(m.b)) this.clock.add(m.p, m.b, now); return; }
    if (d.byteLength !== 56) return;
    const v = new DataView(d), f = i => v.getFloat32(12 + i * 4, true), seq = v.getUint32(8, true);
    const s = { tp: v.getFloat64(0, true), q: [f(0), f(1), f(2), f(3)], gyro: f(4), acc: f(5), g: f(6), a: [f(7), f(8), f(9)] };
    if (!Number.isFinite(s.tp) || s.q.some(x => !Number.isFinite(x))) return; if (s.a.some(x => !Number.isFinite(x) || Math.abs(x) > 400)) s.a = null;
    if (this.seq !== null) { if (seq <= this.seq) return; this.lost += seq - this.seq - 1; }
    this.seq = seq; this.got++;
    if (!this.clock.best) return;
    s.t = s.tp + this.clock.offset; s.age = now - s.t;
    this.times.push(now); while (this.times[0] < now - 1000) this.times.shift();
    this.emit('motion', s);
  }
  get stats() { const rtt = this.clock.rtt; return { delay: rtt === null ? null : rtt / 2, rate: this.times.filter(t => t > performance.now() - 1000).length, loss: this.got ? this.lost / (this.got + this.lost) * 100 : 0 }; }
}

export class Phone extends Base {
  constructor(room) { super(); this.room = room; this.seq = 0; this.buf = new ArrayBuffer(56); }
  async connect() {
    const id = rnd(12, 'abcdefghijklmnopqrstuvwxyz0123456789'), pc = new RTCPeerConnection({ iceServers: ICE }); this.setup(pc);
    try {
      await pc.setLocalDescription(await pc.createOffer()); await gathered(pc);
      await send(this.room, 'offer', { id, sdp: pc.localDescription.sdp });
      for (let i = 0; i < 25 && this.pc === pc; i++) {
        await wait(700); const r = await fetch(api(this.room, 'answer', id));
        if (r.status === 200) {
          await pc.setRemoteDescription({ type: 'answer', sdp: (await r.json()).sdp });
          for (let k = 0; k < 120 && this.pc === pc; k++) { if (this.open) return 'ok'; await wait(100); }
          throw new Error('blocked');
        }
        if (r.status >= 400) throw new Error('server');
      }
      throw new Error('nolaptop');
    } catch (e) { if (this.pc === pc) { this.pc = null; pc.close(); } throw e; }
  }
  onMotion(d) { if (typeof d !== 'string') return; let m; try { m = JSON.parse(d); } catch { return; } if (this.motion.readyState === 'open') this.motion.send(JSON.stringify({ p: m.p, b: performance.now() })); }
  sample(t, q, gyro, acc, g, a) {
    if (this.motion?.readyState !== 'open' || this.motion.bufferedAmount > 2000) return;
    const v = new DataView(this.buf); v.setFloat64(0, t, true); v.setUint32(8, this.seq++, true);
    [...q, gyro, acc, g, ...(a || [NaN, NaN, NaN]), 0].forEach((x, i) => v.setFloat32(12 + i * 4, x, true)); this.motion.send(this.buf);
  }
}
