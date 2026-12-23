// Small canvas charts for the tracker. One series per chart, one axis each.
const css = n => getComputedStyle(document.documentElement).getPropertyValue(n).trim();
const C = { ink: css('--ink'), mute: css('--mute'), line: css('--line'), volt: css('--volt'), ice: css('--ice'), ember: css('--ember'), panel: css('--panel') };
const sizes = new WeakMap(), watch = new ResizeObserver(l => l.forEach(e => sizes.set(e.target, e.contentRect)));
function fit(cv) { let r = sizes.get(cv); if (!r) { r = cv.getBoundingClientRect(); sizes.set(cv, r); watch.observe(cv); } const d = Math.min(2, devicePixelRatio || 1), w = Math.round(r.width * d), h = Math.round(r.height * d); if (cv.width !== w || cv.height !== h) { cv.width = w; cv.height = h; } const g = cv.getContext('2d'); g.setTransform(d, 0, 0, d, 0, 0); g.clearRect(0, 0, r.width, r.height); g.font = '12px Inter, system-ui, sans-serif'; return [g, r.width, r.height]; }

export class Trace { // last few seconds of one measurement
  constructor(cv, { color, min, unit, span = 8000 }) { Object.assign(this, { cv, color: C[color], min, unit, span, top: min, hover: null }); cv.addEventListener('pointermove', e => { this.hover = e.offsetX; }); cv.addEventListener('pointerleave', () => { this.hover = null; }); }
  draw(data, now, marks) {
    const [g, w, h] = fit(this.cv); if (!w) return; const L = 34, B = h - 18, Tp = 8, X = t => w - 4 - (now - t) / this.span * (w - L - 4);
    let max = this.min; for (const p of data) if (p.t > now - this.span && p.v > max) max = p.v;
    const step = [1, 2, 5, 10, 20, 25, 50, 100].find(s => Math.max(max, this.top) / s <= 4.5) || 200, goal = Math.ceil(max / step) * step; this.top += (goal - this.top) * (goal > this.top ? .5 : .06); const Y = v => B - v / this.top * (B - Tp);
    g.lineWidth = 1; g.textBaseline = 'middle'; g.textAlign = 'right';
    for (let v = 0; v <= this.top + .01; v += step) { g.strokeStyle = C.line; g.beginPath(); g.moveTo(L, Y(v)); g.lineTo(w - 4, Y(v)); g.stroke(); g.fillStyle = C.mute; if (Y(v) > Tp - 3) g.fillText(v, L - 6, Y(v)); }
    g.textBaseline = 'alphabetic'; g.textAlign = 'left'; g.fillText(this.span / 1000 + ' s ago', L, h - 3); g.textAlign = 'right'; g.fillText('now', w - 4, h - 3);
    g.save(); g.beginPath(); g.rect(L, 0, w - L, h); g.clip();
    let lx = -99; for (const m of marks) { if (m.t < now - this.span) continue; const x = X(m.t); g.strokeStyle = C.mute; g.setLineDash([3, 3]); g.beginPath(); g.moveTo(x, Tp); g.lineTo(x, B); g.stroke(); g.setLineDash([]); if (x - lx > 58) { g.fillStyle = C.ink; g.textAlign = x > w - 60 ? 'right' : 'left'; g.fillText(m.label, x + (x > w - 60 ? -4 : 4), Tp + 9); lx = x; } }
    g.strokeStyle = this.color; g.lineWidth = 2; g.lineJoin = 'round'; g.beginPath(); let prev = null; for (const p of data) { if (p.t < now - this.span - 100) continue; const x = X(p.t), y = Y(p.v); prev && p.t - prev < 300 ? g.lineTo(x, y) : g.moveTo(x, y); prev = p.t; } g.stroke(); g.restore();
    if (this.hover !== null && this.hover > L) { const t = now - (w - 4 - this.hover) / (w - L - 4) * this.span; let b = null; for (const p of data) if (!b || Math.abs(p.t - t) < Math.abs(b.t - t)) b = p; if (b && Math.abs(b.t - t) < 200) { const x = X(b.t), s = `${b.v.toFixed(this.unit === 'g' ? 1 : 0)} ${this.unit}`; g.strokeStyle = C.ink; g.lineWidth = 1; g.beginPath(); g.moveTo(x, Tp); g.lineTo(x, B); g.stroke(); const tw = g.measureText(s).width + 12, bx = Math.min(w - tw - 4, Math.max(L, x + 6)); g.fillStyle = C.ink; g.fillRect(bx, B - 26, tw, 20); g.fillStyle = C.panel; g.textAlign = 'left'; g.fillText(s, bx + 6, B - 12); } }
  }
}
export function timing(cv, balls) { // each ball's error around perfect, newest at the bottom
  const [g, w, h] = fit(cv); if (!w) return; const M = 200, X = e => w / 2 + Math.max(-1, Math.min(1, e / M)) * (w / 2 - 10), rows = balls.filter(b => b.err !== null).slice(-10), top = 20;
  g.fillStyle = C.line; g.fillRect(X(-40), top, X(40) - X(-40), h - top); g.fillStyle = C.mute; g.textAlign = 'left'; g.fillText('Early', 4, 12); g.textAlign = 'right'; g.fillText('Late', w - 4, 12); g.textAlign = 'center'; g.fillText('Middled', w / 2, 12);
  g.strokeStyle = C.mute; g.lineWidth = 1; g.beginPath(); g.moveTo(w / 2, top); g.lineTo(w / 2, h); g.stroke();
  rows.forEach((b, i) => { const y = top + 11 + i * (h - top - 16) / 9.5, x = X(b.err), last = i === rows.length - 1; g.beginPath(); g.arc(x, y, last ? 6 : 4.5, 0, 7); g.lineWidth = 2; if (b.contact) { g.fillStyle = last ? C.volt : C.ice; g.fill(); } else { g.strokeStyle = last ? C.volt : C.mute; g.stroke(); } if (last) { g.fillStyle = C.ink; const r = b.err < 100; g.textAlign = r ? 'left' : 'right'; g.fillText(`${Math.abs(Math.round(b.err))} ms`, x + (r ? 11 : -11), y + 4); } });
}
export function shotMap(cv, balls, bound, mid, men = []) { // seen from above, bowler at the top
  const [g, w, h] = fit(cv); if (!w) return; const R = Math.min(w, h) / 2 - 8, k = R / bound, X = x => w / 2 + x * k, Y = z => h / 2 + (z - mid) * k;
  g.strokeStyle = C.mute; g.lineWidth = 1.5; g.beginPath(); g.arc(w / 2, h / 2, R, 0, 7); g.stroke(); g.strokeStyle = C.line; g.beginPath(); g.arc(w / 2, h / 2, 27.4 * k, 0, 7); g.stroke(); g.fillStyle = C.line; g.fillRect(X(-2), Y(-20), 4 * k, 20 * k);
  g.fillStyle = C.ember; for (const m of men) { g.beginPath(); g.arc(X(m[0]), Y(m[1]), 2.5, 0, 7); g.fill(); } const hits = balls.filter(b => b.end); hits.forEach((b, i) => { const last = i === hits.length - 1; g.strokeStyle = last ? C.volt : C.ice; g.globalAlpha = last ? 1 : .55; g.lineWidth = last ? 3 : 2; g.beginPath(); g.moveTo(X(0), Y(-1.4)); g.lineTo(X(b.end[0]), Y(b.end[2])); g.stroke(); g.globalAlpha = 1; if (last || b.runs >= 4 || b.out) { g.fillStyle = C.ink; g.textAlign = 'center'; g.textBaseline = 'middle'; const q = b.runs >= 4 ? .88 : 1; g.fillText(b.out ? 'W' : b.runs, X(b.end[0] * q) + 8, Y(b.end[2] * q + mid * (1 - q)) + 8); g.textBaseline = 'alphabetic'; } });
}

export function radar(cv, men, ball, path, stance, bound, mid) { // live field from above: fielders, the ball and where it was hit
  const [g, w, h] = fit(cv); if (!w) return; const R = Math.min(w, h) / 2 - 3, k = R / (bound + 3), X = x => w / 2 + x * k, Y = z => h / 2 + (z - mid) * k;
  g.fillStyle = '#1d3d25d9'; g.beginPath(); g.arc(w / 2, h / 2, R, 0, 7); g.fill(); g.strokeStyle = C.ink; g.lineWidth = 1.5; g.beginPath(); g.arc(w / 2, h / 2, bound * k, 0, 7); g.stroke();
  g.strokeStyle = '#ffffff55'; g.lineWidth = 1; g.beginPath(); g.arc(w / 2, h / 2, 27.4 * k, 0, 7); g.stroke(); g.fillStyle = '#c9ae7c'; g.fillRect(X(-1.7), Y(-20.1), 3.4 * k, 20.1 * k);
  if (path?.length > 1) { g.strokeStyle = C.volt; g.lineWidth = 2; g.beginPath(); for (let i = 0; i < path.length; i += 6) i ? g.lineTo(X(path[i][0]), Y(path[i][2])) : g.moveTo(X(path[i][0]), Y(path[i][2])); g.lineTo(X(path.at(-1)[0]), Y(path.at(-1)[2])); g.stroke(); }
  const dot = (x, z, r, c) => { g.fillStyle = c; g.beginPath(); g.arc(X(x), Y(z), r, 0, 7); g.fill(); }; for (const m of men) dot(m[0], m[1], 3, C.ember); dot(stance * 3, -1, 3.2, C.ice); if (ball) dot(ball[0], ball[1], 2.6, '#fff');
}
