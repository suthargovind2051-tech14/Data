/* Minimal Watch Face Format player: runs the same watchface.xml that ships in the APKs on a canvas. */
const D2R = Math.PI / 180;
const FN = { sin: Math.sin, cos: Math.cos, tan: Math.tan, abs: Math.abs, floor: Math.floor, ceil: Math.ceil, round: Math.round, sqrt: Math.sqrt, fract: x => x - Math.floor(x), clamp: (x, a, b) => Math.min(b, Math.max(a, x)) };
const memo = new Map();

/* expression -> closure over the value table (no eval) */
function compile(src) {
  if (memo.has(src)) return memo.get(src);
  const t = src.match(/\[[A-Z0-9_.]+\]|\d+\.?\d*|[a-z]\w*|==|!=|<=|>=|&&|\|\||[-+*/%()<>?:,]/g) || [];
  let i = 0; const eat = x => t[i] === x && ++i;
  const bin = (next, ops) => () => { let a = next(); while (ops[t[i]]) { const f = ops[t[i++]], l = a, r = next(); a = v => f(l(v), r(v)); } return a; };
  const prim = () => {
    const k = t[i++];
    if (k === '(') { const e = tern(); eat(')'); return e; }
    if (k === '-') { const e = prim(); return v => -e(v); }
    if (k[0] === '[') { const n = k.slice(1, -1); return v => v[n] ?? null; }
    if (k === 'null') return () => null;
    if (/^\d/.test(k)) { const n = +k; return () => n; }
    eat('('); const a = []; while (t[i] !== ')') { a.push(tern()); eat(','); } i++;
    const f = FN[k]; return v => f(...a.map(g => g(v)));
  };
  const mul = bin(prim, { '*': (a, b) => a * b, '/': (a, b) => a / b, '%': (a, b) => a % b });
  const add = bin(mul, { '+': (a, b) => a + b, '-': (a, b) => a - b });
  const cmp = bin(add, { '>': (a, b) => a > b, '<': (a, b) => a < b, '>=': (a, b) => a >= b, '<=': (a, b) => a <= b, '==': (a, b) => a == b, '!=': (a, b) => a != b });
  const tern = () => { const c = cmp(); if (!eat('?')) return c; const a = tern(); eat(':'); const b = tern(); return v => c(v) ? a(v) : b(v); };
  const f = tern(); memo.set(src, f); return f;
}

function values(now, tilt, data) {
  const h = now.getHours(), m = now.getMinutes(), s = now.getSeconds() + now.getMilliseconds() / 1000;
  const syn = 29.530588, age = (((now - Date.UTC(2000, 0, 6, 18, 14)) / 864e5) % syn + syn) % syn;
  return { SECOND_MILLISECOND: s, SECOND: Math.floor(s), MINUTE: m, SECONDS_IN_DAY: h * 3600 + m * 60 + s, DAY: now.getDate(), DAY_OF_WEEK: now.getDay() + 1, MOON_PHASE_POSITION: Math.min(28, Math.floor(age)),
    BATTERY_PERCENT: data.battery, STEP_PERCENT: data.steps / 100, ACCELEROMETER_ANGLE_X: tilt[0], ACCELEROMETER_ANGLE_Y: tilt[1], H: h, M: m, S: s };
}
const argb = c => c && c.length === 9 ? `rgba(${[3, 5, 7].map(i => parseInt(c.slice(i, i + 2), 16))},${parseInt(c.slice(1, 3), 16) / 255})` : c;

class Player {
  constructor(xml, dir, load) {
    const doc = new DOMParser().parseFromString(xml, 'text/xml'); this.scene = doc.querySelector('Scene'); this.dir = dir; this.load = load; this.img = {}; this.cfg = {};
    this.settings = [...doc.querySelector('UserConfigurations').children].map(c => ({ id: c.getAttribute('id'), label: c.getAttribute('displayName'), bool: c.tagName[0] === 'B', def: c.getAttribute('defaultValue'),
      options: [...c.children].map(o => ({ id: o.getAttribute('id'), label: o.getAttribute('displayName'), icon: o.getAttribute('icon') })) }));
    for (const s of this.settings) this.cfg[s.id] = s.def;
    const num = (e, k, d) => e.hasAttribute(k) ? +e.getAttribute(k) : d;
    const prep = e => { const n = { tag: e.tagName, e, x: num(e, 'x', 0), y: num(e, 'y', 0), w: num(e, 'width', 0), h: num(e, 'height', 0), px: num(e, 'pivotX', .5), py: num(e, 'pivotY', .5), angle: num(e, 'angle', 0), alpha: num(e, 'alpha', 255), id: e.getAttribute('id'), res: e.getAttribute('resource'), tf: [], amb: [], gyro: null, kids: [] };
      for (const c of e.children) { const g = k => c.getAttribute(k);
        if (c.tagName === 'Transform') n.tf.push([g('target'), compile(g('value'))]); else if (c.tagName === 'Variant') n.amb.push([g('target'), +g('value')]);
        else if (c.tagName === 'Gyro') n.gyro = ['x', 'y', 'angle'].filter(k => c.hasAttribute(k)).map(k => [k, compile(g(k))]); else n.kids.push(prep(c)); }
      return n; };
    this.root = prep(this.scene);
  }
  pic(name) { let p = this.img[name]; if (!p) { p = this.img[name] = this.load(`${this.dir}/${name}.webp`); } return p.complete && p.naturalWidth ? p : null; }
  busy() { return Object.values(this.img).some(p => !p.complete); }
  draw(ctx, V, ambient, data) { this.V = V; this.amb = ambient; this.data = data; for (const k of this.root.kids) this.node(ctx, k); }
  kids(ctx, n) { for (const k of n.kids) this.node(ctx, k); }
  node(ctx, n) {
    const V = this.V, T = n.tag;
    if (T === 'ListConfiguration' || T === 'BooleanConfiguration') { const o = n.kids.find(k => k.id === this.cfg[n.id]); if (o) this.kids(ctx, o); return; }
    if (T === 'Condition') { const ok = n.e.querySelector('Expression').textContent.includes('TITLE') && V['COMPLICATION.TITLE']; const c = n.kids.find(k => k.tag === (ok ? 'Compare' : 'Default')); if (c) this.kids(ctx, c); return; }
    const p = { x: n.x, y: n.y, angle: n.angle, alpha: n.alpha, scaleX: 1, scaleY: 1 };
    for (const [k, f] of n.tf) p[k] = f(V);
    if (this.amb) for (const [k, v] of n.amb) p[k] = v; else if (n.gyro) for (const [k, f] of n.gyro) p[k] += f(V);
    if (!(p.alpha > 0)) return;
    if (T === 'HourHand') p.angle = (V.H % 12 + V.M / 60) * 30; if (T === 'MinuteHand') p.angle = (V.M + V.S / 60) * 6; if (T === 'SecondHand') p.angle = Math.floor(V.S * 15) / 15 * 6;
    ctx.save(); ctx.globalAlpha *= Math.min(255, p.alpha) / 255; ctx.translate(p.x, p.y);
    if (p.angle || p.scaleX !== 1 || p.scaleY !== 1) { const a = n.w * n.px, b = n.h * n.py; ctx.translate(a, b); ctx.rotate(p.angle * D2R); ctx.scale(p.scaleX, p.scaleY); ctx.translate(-a, -b); }
    if (T === 'Group' || T === 'AnalogClock' || T === 'DigitalClock') this.kids(ctx, n);
    else if (/Hand$/.test(T)) { const i = this.pic(n.res); i && ctx.drawImage(i, 0, 0, n.w, n.h); }
    else if (T === 'PartImage') { const r = n.kids[0].res, i = r[0] !== '[' && this.pic(r); i && ctx.drawImage(i, 0, 0, n.w, n.h); }
    else if (T === 'PartAnimatedImage') { const a = n.kids.find(k => k.tag === 'AnimatedImage').res, i = this.pic(a + '_strip'); if (i) { const c = i.naturalWidth / i.naturalHeight, f = Math.floor(performance.now() / (a === 'earth' ? 96 : a === 'moon' ? 80 : 125)) % c, s = i.naturalHeight; ctx.drawImage(i, f * s, 0, s, s, 0, 0, n.w, n.h); } }
    else if (T === 'TimeText') this.say(ctx, n, `${String(V.H).padStart(2, '0')}:${String(V.M).padStart(2, '0')}`);
    else if (T === 'PartText') { const x = n.e.querySelector('Parameter').getAttribute('expression'), v = compile(x)(V); if (v != null) this.say(ctx, n, String(v)); }
    else if (T === 'ComplicationSlot') { const d = this.data.slots[n.e.querySelector('DefaultProviderPolicy').getAttribute('defaultSystemProvider')]; if (d) { V['COMPLICATION.TEXT'] = d[0]; V['COMPLICATION.TITLE'] = d[1]; const c = n.kids.find(k => k.tag === 'Complication'); this.kids(ctx, c); } }
    ctx.restore();
  }
  say(ctx, n, s) { const f = n.e.querySelector('Font'), z = +f.getAttribute('size'); ctx.font = `${z}px ${f.getAttribute('family')}`; ctx.fillStyle = argb(f.getAttribute('color')); ctx.textAlign = 'center'; ctx.textBaseline = 'alphabetic'; ctx.fillText(s, n.w / 2, n.h / 2 + z * .345); }
}
