/* Step-by-step animation player and the scene renderers it uses.
   A generator (gen.js) turns an input into a list of frames; each frame is a full
   snapshot (data + highlight classes + message + pseudo-code line + variables),
   so the player can step forward and backward freely. */
const esc = s => String(s ?? '').replace(/[&<>"]/g, c => ({ '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;' }[c]));

const Render = {
  bars(stage, f) {
    if (!stage._bars) { stage.innerHTML = '<div class="bars"></div>'; stage._bars = { el: stage.firstChild, map: new Map() }; }
    const { el, map } = stage._bars;
    const W = el.clientWidth || 300, H = 210, n = f.a.length;
    const max = Math.max(1, ...f.a.map(Math.abs)), slot = W / n, bw = Math.max(8, Math.min(46, slot * 0.72));
    const keep = new Set();
    f.a.forEach((v, i) => {
      const id = f.ids ? f.ids[i] : 'i' + i; keep.add(id);
      let b = map.get(id);
      if (!b) { b = document.createElement('div'); b.className = 'barv'; b.innerHTML = '<b></b>'; el.appendChild(b); map.set(id, b); }
      b.style.left = (i * slot + (slot - bw) / 2) + 'px';
      b.style.width = bw + 'px';
      b.style.height = Math.max(6, Math.abs(v) / max * (H - 56)) + 'px';
      b.className = 'barv ' + ((f.cls && f.cls[i]) || '');
      b.firstChild.textContent = v;
    });
    for (const [id, b] of map) if (!keep.has(id)) { b.remove(); map.delete(id); }
    el.querySelectorAll('.idx,.ptr').forEach(x => x.remove());
    for (let i = 0; i < n; i++) el.insertAdjacentHTML('beforeend', `<span class="idx" style="left:${i * slot + slot / 2}px">${i}</span>`);
    const byIdx = {};
    for (const [name, i] of Object.entries(f.ptrs || {})) if (i >= 0 && i < n) (byIdx[i] = byIdx[i] || []).push(name);
    for (const [i, names] of Object.entries(byIdx))
      el.insertAdjacentHTML('beforeend', `<span class="ptr" style="left:${i * slot + slot / 2}px;bottom:-16px">▲${esc(names.join(','))}</span>`);
    el.style.marginBottom = Object.keys(byIdx).length ? '24px' : '8px';
  },

  boxes(stage, f) {
    const prev = stage._seen || new Set(), seen = new Set();
    stage.innerHTML = '<div class="boxes">' + f.groups.map(g => {
      const items = g.items.map((it, k) => {
        seen.add(it.id);
        const anim = prev.has(it.id) ? ' style="animation:none"' : '';
        const box = `<div class="bx ${it.c || ''}"${anim}>${esc(it.v)}</div>`;
        const cell = it.tag ? `<div class="bcell">${box}<div class="tagline">${esc(it.tag)}</div></div>` : box;
        return (g.arrows && k ? `<span class="arrow ${it.ac || ''}">→</span>` : '') + cell;
      }).join('');
      const nul = g.nullEnd ? `${g.items.length ? '<span class="arrow">→</span>' : ''}<div class="bx null" style="animation:none">null</div>` : '';
      const empty = !g.items.length && !g.nullEnd ? '<span class="muted small">(empty)</span>' : '';
      return `<div>${g.title ? `<div class="small muted" style="margin-bottom:4px">${esc(g.title)}</div>` : ''}
        <div class="bgroup ${g.col ? 'col' : ''}">${g.label != null ? `<span class="glabel">${esc(g.label)}</span>` : ''}${items}${nul}${empty}</div></div>`;
    }).join('') + '</div>';
    stage._seen = seen;
  },

  graph(stage, f, spec) {
    const ns = f.ns || {}, es = f.es || {}, sub = f.sub || {};
    const ek = (a, b) => es[a + '-' + b] || (spec.directed ? '' : es[b + '-' + a]) || '';
    const pos = Object.fromEntries(spec.nodes.map(n => [n.id, n]));
    let s = `<svg class="gsvg" viewBox="0 0 340 ${spec.h || 230}"><defs><marker id="ah" viewBox="0 0 10 10" refX="9" refY="5" markerWidth="5" markerHeight="5" orient="auto-start-reverse"><path d="M0,0L10,5L0,10z" fill="#8A8FC4"/></marker></defs>`;
    for (const e of spec.edges) {
      const A = pos[e.a], B = pos[e.b];
      let x1 = A.x, y1 = A.y, x2 = B.x, y2 = B.y;
      if (spec.directed) { const d = Math.hypot(x2 - x1, y2 - y1); x2 -= (x2 - x1) / d * 19; y2 -= (y2 - y1) / d * 19; }
      s += `<line class="edge ${ek(e.a, e.b)}" x1="${x1}" y1="${y1}" x2="${x2}" y2="${y2}" ${spec.directed ? 'marker-end="url(#ah)"' : ''}/>`;
      if (e.w != null) s += `<text class="ew" x="${(A.x + B.x) / 2 + 4}" y="${(A.y + B.y) / 2 - 4}">${e.w}</text>`;
    }
    for (const n of spec.nodes) {
      s += `<g class="node ${ns[n.id] || ''}"><circle cx="${n.x}" cy="${n.y}" r="17"/><text x="${n.x}" y="${n.y}">${esc(n.label ?? n.id)}</text>`;
      if (sub[n.id] != null) s += `<text class="sub" x="${n.x}" y="${n.y - 26}">${esc(sub[n.id])}</text>`;
      s += '</g>';
    }
    stage.innerHTML = s + '</svg>';
  },

  tree(stage, f) {
    // x = in-order position, y = depth; nodes are keyed by value so they glide when the tree changes.
    const pos = {}, edges = []; let i = 0, depth = 0;
    (function walk(n, d, parent) {
      if (!n) return; depth = Math.max(depth, d);
      walk(n.l, d + 1, n); pos[n.v] = { i: i++, d }; walk(n.r, d + 1, n);
      if (parent) edges.push([parent.v, n.v]);
    })(f.tree, 0, null);
    const W = 340, H = Math.max(150, (depth + 1) * 58 + 30), count = Math.max(1, i);
    const X = k => (W / count) * (pos[k].i + 0.5), Y = k => 30 + pos[k].d * 58;
    if (!stage._tree) { stage.innerHTML = `<svg class="gsvg"><g class="eg"></g><g class="ng"></g></svg>`; stage._tree = { map: new Map() }; }
    const svg = stage.firstChild; svg.setAttribute('viewBox', `0 0 ${W} ${H}`);
    const es = f.es || {};
    svg.querySelector('.eg').innerHTML = edges.map(([a, b]) => `<line class="edge ${es[a + '-' + b] || ''}" x1="${X(a)}" y1="${Y(a)}" x2="${X(b)}" y2="${Y(b)}"/>`).join('');
    const ng = svg.querySelector('.ng'), map = stage._tree.map, keep = new Set();
    for (const k of Object.keys(pos)) {
      keep.add(k);
      let g = map.get(k);
      if (!g) {
        g = document.createElementNS('http://www.w3.org/2000/svg', 'g');
        g.innerHTML = `<circle cx="0" cy="0" r="17"/><text x="0" y="0">${esc(k)}</text><text class="sub" x="0" y="-26"></text>`;
        ng.appendChild(g); map.set(k, g); g.style.transform = `translate(${X(k)}px,${Y(k)}px)`;
        g.setAttribute('class', 'node new');
      }
      g.style.transform = `translate(${X(k)}px,${Y(k)}px)`;
      g.setAttribute('class', 'node ' + ((f.ns || {})[k] || '') + (g.classList.contains('new') && !g._shown ? ' new' : ''));
      g._shown = true;
      g.querySelector('.sub').textContent = (f.sub || {})[k] ?? '';
    }
    for (const [k, g] of map) if (!keep.has(k)) { g.remove(); map.delete(k); }
    if (!i) stage.firstChild.querySelector('.ng').innerHTML = '';
  },

  grid(stage, f) {
    const R = f.cells.length, C = f.cells[0].length, cls = f.cls || {};
    const sig = R + 'x' + C + (f.board ? 'b' : '') + (f.colH || []).join('|') + (f.rowH || []).join('|');
    if (stage._sig !== sig) {
      let h = `<div class="gridwrap"><table class="dp ${f.board ? 'board' : ''}">`;
      if (f.colH) h += '<tr><th></th>' + f.colH.map(c => `<th>${esc(c)}</th>`).join('') + '</tr>';
      for (let r = 0; r < R; r++) {
        h += '<tr>' + (f.rowH ? `<th>${esc(f.rowH[r])}</th>` : (f.colH ? '<th></th>' : ''));
        for (let c = 0; c < C; c++) h += `<td data-k="${r},${c}"></td>`;
        h += '</tr>';
      }
      stage.innerHTML = h + '</table></div>'; stage._sig = sig;
    }
    stage.querySelectorAll('td').forEach(td => {
      const [r, c] = td.dataset.k.split(',').map(Number);
      const v = f.cells[r][c];
      td.textContent = v == null ? '' : v;
      td.className = ((f.board && (r + c) % 2) ? 'dark ' : '') + (cls[r + ',' + c] || '');
    });
  },

  intervals(stage, f) {
    const max = f.max, pct = x => (x / max * 100) + '%';
    let h = '<div class="ivs">';
    for (const it of f.items) h += `<div class="iv"><i class="${(f.cls || {})[it.id] || ''}" style="left:${pct(it.s)};width:${pct(it.e - it.s)}">${esc(it.label)}</i></div>`;
    h += '<div class="axis">' + Array.from({ length: 7 }, (_, k) => `<span>${Math.round(max * k / 6)}</span>`).join('') + '</div></div>';
    stage.innerHTML = h;
  },
};

function rowsHtml(rows) {
  if (!rows || !rows.length) return '';
  return rows.map(r => `<div class="bgroup" style="margin:6px 0">${r.label != null ? `<span class="glabel">${esc(r.label)}</span>` : ''}${
    r.vals.length ? r.vals.map((v, i) => `<div class="bcell"><div class="bx ${(r.hl || {})[i] || ''}" style="animation:none;min-width:34px;height:34px">${esc(v)}</div>${r.idx ? `<div class="tagline" style="color:var(--muted)">${i}</div>` : ''}</div>`).join('')
    : '<span class="muted small">(empty)</span>'}</div>`).join('');
}

class Player {
  constructor(host, { type, frames, spec, pseudo, onEnd }) {
    Object.assign(this, { type, frames, spec, pseudo, onEnd, i: 0, timer: null, speed: 1 });
    host.innerHTML = `
      <div class="stage"></div>
      <div class="rows"></div>
      <div class="msg"><span class="mascot">🦊</span><span class="mt"></span></div>
      <div class="vars"></div>
      <div class="progressline"><i></i></div>
      <div class="controls">
        <button class="btn" data-a="first" aria-label="Start">⏮</button>
        <button class="btn" data-a="prev" aria-label="Previous step">◀</button>
        <button class="btn primary play" data-a="play" aria-label="Play">▶ Play</button>
        <button class="btn" data-a="next" aria-label="Next step">▶|</button>
        <button class="btn" data-a="last" aria-label="End">⏭</button>
      </div>
      <div class="speed"><span>🐢</span><input type="range" min="0.25" max="3" step="0.25" value="1" aria-label="Speed"><span>🐇</span><span class="sp">1×</span><span style="flex:1"></span><span class="cnt"></span></div>
      ${pseudo ? '<div class="pseudo">' + pseudo.map(l => `<div>${esc(l)}</div>`).join('') + '</div>' : ''}`;
    this.host = host;
    this.stage = host.querySelector('.stage');
    host.querySelector('.controls').onclick = e => {
      const a = e.target.closest('button')?.dataset.a; if (!a) return;
      if (a === 'play') return this.toggle();
      this.pause();
      if (a === 'first') this.go(0); if (a === 'last') this.go(this.frames.length - 1);
      if (a === 'prev') this.go(this.i - 1); if (a === 'next') this.go(this.i + 1);
    };
    const sp = host.querySelector('input[type=range]');
    sp.oninput = () => { this.speed = +sp.value; host.querySelector('.sp').textContent = sp.value + '×'; };
    this.go(0);
  }
  go(i) {
    this.i = Math.max(0, Math.min(this.frames.length - 1, i));
    const f = this.frames[this.i];
    Render[this.type](this.stage, f, this.spec);
    this.host.querySelector('.rows').innerHTML = rowsHtml(f.rows);
    this.host.querySelector('.mt').innerHTML = f.msg || '';
    this.host.querySelector('.vars').innerHTML = Object.entries(f.vars || {}).map(([k, v]) => `<span>${esc(k)} = ${esc(v)}</span>`).join('');
    this.host.querySelector('.progressline i').style.width = (this.frames.length > 1 ? this.i / (this.frames.length - 1) * 100 : 100) + '%';
    this.host.querySelector('.cnt').textContent = `step ${this.i + 1}/${this.frames.length}`;
    this.host.querySelectorAll('.pseudo div').forEach((d, k) => d.classList.toggle('on', k === f.line));
    if (this.i === this.frames.length - 1) { this.pause(); this.onEnd && this.onEnd(); }
  }
  toggle() { this.timer ? this.pause() : this.play(); }
  play() {
    if (this.i >= this.frames.length - 1) this.go(0);
    this.host.querySelector('.play').textContent = '⏸ Pause';
    const tick = () => { this.go(this.i + 1); if (this.timer) this.timer = setTimeout(tick, 900 / this.speed); };
    this.timer = setTimeout(tick, 400 / this.speed);
  }
  pause() { clearTimeout(this.timer); this.timer = null; const p = this.host.querySelector('.play'); if (p) p.textContent = '▶ Play'; }
  destroy() { this.pause(); }
}
