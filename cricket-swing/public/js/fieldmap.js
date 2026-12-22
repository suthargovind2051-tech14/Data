// Drag-and-drop field setting, seen from above with the bowler at the top.
import { BOUNDARY, PITCH_MID } from './play.js';
import { PRESETS, preset, nameOf, clampSpot } from './field.js';
const N = 'http://www.w3.org/2000/svg', el = (t, a, p) => { const e = document.createElementNS(N, t); for (const k in a) e.setAttribute(k, a[k]); p?.append(e); return e; };
export class FieldMap { // spots are stored for a right-hander; `hand` mirrors them on screen
  constructor(svg, note, onChange) {
    this.svg = svg; this.note = note; this.onChange = onChange; svg.setAttribute('viewBox', `-64 ${PITCH_MID - 64} 128 128`);
    el('circle', { cx: 0, cy: PITCH_MID, r: BOUNDARY, class: 'rope' }, svg); el('circle', { cx: 0, cy: PITCH_MID, r: 27.4, class: 'ring' }, svg); el('rect', { x: -1.5, y: -21.4, width: 3, height: 22.7, class: 'strip' }, svg);
    for (const [x, y, t] of [[0, 9, 'Keeper'], [0, -26, 'Bowler']]) { el('circle', { cx: x, cy: y, r: 1.7, class: 'fixed' }, svg); el('text', { x, y: y + (y > 0 ? 6 : -3), class: 'lbl' }, svg).textContent = t; }
    this.sides = [el('text', { x: -46, y: PITCH_MID + 61, class: 'side' }, svg), el('text', { x: 46, y: PITCH_MID + 61, class: 'side' }, svg)];
    this.men = Array.from({ length: 9 }, (_, i) => {
      const g = el('g', { tabindex: 0, role: 'button', class: 'man' }, svg); el('circle', { r: 6.5, class: 'hit' }, g); el('circle', { r: 2.7, class: 'dot' }, g); const t = el('text', { y: -4.4, class: 'lbl' }, g);
      const at = e => { const m = svg.getScreenCTM().inverse(), p = new DOMPoint(e.clientX, e.clientY).matrixTransform(m); this.move(i, [p.x * this.hand, p.y]); };
      g.addEventListener('pointerdown', e => { e.preventDefault(); g.focus(); g.setPointerCapture(e.pointerId); this.drag = i; g.classList.add('drag'); }); g.addEventListener('pointermove', e => { if (this.drag === i) at(e); });
      for (const n of ['pointerup', 'pointercancel']) g.addEventListener(n, () => { if (this.drag === i) { this.drag = null; g.classList.remove('drag'); this.draw(); this.onChange(this.spots, true); } });
      g.addEventListener('keydown', e => { const d = { ArrowLeft: [-1, 0], ArrowRight: [1, 0], ArrowUp: [0, -1], ArrowDown: [0, 1] }[e.key]; if (!d) return; e.preventDefault(); const s = this.spots[i]; this.move(i, [s[0] + d[0] * this.hand, s[1] + d[1]]); this.onChange(this.spots, true); });
      return { g, t };
    });
  }
  set(spots, hand) { this.spots = spots; this.hand = hand; this.draw(); }
  move(i, p) { this.spots[i] = clampSpot(p); this.draw(i); this.onChange(this.spots, false); }
  which() { const same = (a, b) => a.every((s, i) => Math.hypot(s[0] - b[i][0], s[1] - b[i][1]) < .01); return Object.keys(PRESETS).find(n => same(this.spots, preset(n))) || ''; }
  draw() {
    this.sides[this.hand > 0 ? 0 : 1].textContent = 'Leg side'; this.sides[this.hand > 0 ? 1 : 0].textContent = 'Off side'; const used = [[0, 15, 13], [0, -29, 13], [0, 9, 3], [0, -26, 3]];
    this.men.forEach((m, i) => { const s = this.spots[i], x = s[0] * this.hand, y = s[1], n = nameOf(s); m.g.setAttribute('transform', `translate(${x} ${y})`); m.g.setAttribute('aria-label', `${n}. Use the arrow keys to move.`); m.t.textContent = n;
      const anchor = x > 42 ? 'end' : x < -42 ? 'start' : 'middle'; m.t.style.textAnchor = anchor; let dy = -4.4; const w = n.length * 2; for (const c of [-4.4, 7.4, -9, 12]) { dy = c; if (!used.some(u => Math.abs(u[0] - x) < (u[2] + w) / 2 && Math.abs(u[1] - (y + c)) < 4.2)) break; } used.push([x, y + dy, w]); m.t.setAttribute('y', dy); });
  }
}
export function cleanSpots(v) { try { const a = JSON.parse(v); if (Array.isArray(a) && a.length === 9 && a.every(p => Array.isArray(p) && p.length === 2 && p.every(Number.isFinite))) return a.map(clampSpot); } catch { /* use the default */ } return preset('balanced'); }
