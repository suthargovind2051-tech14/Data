const W = 794, H = 1123;
let seed = 1; const R = () => (seed = (seed * 16807) % 2147483647) / 2147483647;
const setSeed = s => { seed = s; };
const f = n => +n.toFixed(1);

// ---------- shared defs ----------
const petal = 'M0,0 C-7,-3 -8,-13 -5,-18 Q-2.5,-21 0,-18.5 Q2.5,-21 5,-18 C8,-13 7,-3 0,0Z';
function mariSym(id, c1, c2, c3, edge) {
  let s = `<radialGradient id="${id}G" cx="50%" cy="85%" r="90%"><stop offset="0" stop-color="${c1}"/><stop offset=".55" stop-color="${c2}"/><stop offset="1" stop-color="${c3}"/></radialGradient>`;
  s += `<symbol id="${id}" viewBox="-30 -30 60 60" overflow="visible"><g>`;
  const rings = [[22, 1.25, 0], [18, 1.05, 9], [14, .82, 4], [10, .6, 13]];
  rings.forEach(([n, sc, off], ri) => {
    for (let i = 0; i < n; i++) s += `<path d="${petal}" transform="rotate(${f(i * 360 / n + off)}) scale(${sc})" fill="url(#${id}G)" stroke="${edge}" stroke-width=".45" opacity="${ri ? 1 : .95}"/>`;
  });
  s += `<circle r="5" fill="${c3}"/>`;
  for (let i = 0; i < 9; i++) s += `<circle cx="${f(Math.cos(i * .7) * 2.5)}" cy="${f(Math.sin(i * .7) * 2.5)}" r="1.1" fill="${c1}"/>`;
  s += `<circle r="24" fill="url(#mariShade)"/></g></symbol>`;
  return s;
}
const commonDefs = () => `
<radialGradient id="mariShade"><stop offset=".55" stop-color="#000" stop-opacity="0"/><stop offset="1" stop-color="#5a1a00" stop-opacity=".35"/></radialGradient>
${mariSym('mO', '#ffd04a', '#ff8a00', '#d9480f', '#a63300')}
${mariSym('mY', '#fff59d', '#ffc107', '#f39c00', '#b86e00')}
<linearGradient id="gold" x1="0" y1="0" x2="1" y2="1"><stop offset="0" stop-color="#fff3c0"/><stop offset=".25" stop-color="#e9b949"/><stop offset=".5" stop-color="#a8741a"/><stop offset=".75" stop-color="#f3d27a"/><stop offset="1" stop-color="#b88328"/></linearGradient>
<linearGradient id="goldV" x1="0" y1="0" x2="0" y2="1"><stop offset="0" stop-color="#fff3c0"/><stop offset=".3" stop-color="#e9b949"/><stop offset=".6" stop-color="#a8741a"/><stop offset="1" stop-color="#f3d27a"/></linearGradient>
<linearGradient id="leafG" x1="0" y1="0" x2="1" y2="0"><stop offset="0" stop-color="#1b5e20"/><stop offset=".5" stop-color="#43a047"/><stop offset="1" stop-color="#2e7d32"/></linearGradient>
<symbol id="leaf" viewBox="-10 -2 20 50" overflow="visible"><path d="M0,0 C10,10 10,30 0,46 C-10,30 -10,10 0,0Z" fill="url(#leafG)" stroke="#124116" stroke-width=".8"/><path d="M0,2 L0,44" stroke="#a5d6a7" stroke-width=".9"/>${[10, 18, 26, 34].map(y => `<path d="M0,${y} l6,-5 M0,${y} l-6,-5" stroke="#81c784" stroke-width=".5"/>`).join('')}</symbol>
<filter id="b2"><feGaussianBlur stdDeviation="2"/></filter>
<filter id="b5" x="-50%" y="-50%" width="200%" height="200%"><feGaussianBlur stdDeviation="5"/></filter>
<filter id="b10" x="-60%" y="-60%" width="220%" height="220%"><feGaussianBlur stdDeviation="10"/></filter>
<filter id="b20" x="-80%" y="-80%" width="260%" height="260%"><feGaussianBlur stdDeviation="20"/></filter>
<filter id="noise" x="0" y="0" width="100%" height="100%"><feTurbulence type="fractalNoise" baseFrequency=".9" numOctaves="3" stitchTiles="stitch"/><feColorMatrix type="saturate" values="0"/><feComponentTransfer><feFuncA type="table" tableValues="0 .10"/></feComponentTransfer></filter>
<filter id="shadow" x="-20%" y="-20%" width="140%" height="160%"><feDropShadow dx="0" dy="3" stdDeviation="3" flood-color="#2a0800" flood-opacity=".45"/></filter>
<radialGradient id="flameGlow"><stop offset="0" stop-color="#fff2b0" stop-opacity=".95"/><stop offset=".35" stop-color="#ffb030" stop-opacity=".45"/><stop offset="1" stop-color="#ff6a00" stop-opacity="0"/></radialGradient>
<linearGradient id="flame" x1="0" y1="1" x2="0" y2="0"><stop offset="0" stop-color="#ff4d00"/><stop offset=".45" stop-color="#ffa000"/><stop offset=".8" stop-color="#ffe680"/><stop offset="1" stop-color="#fffbe6"/></linearGradient>
<linearGradient id="clay" x1="0" y1="0" x2="0" y2="1"><stop offset="0" stop-color="#d9772f"/><stop offset=".5" stop-color="#a64812"/><stop offset="1" stop-color="#5c2205"/></linearGradient>
<linearGradient id="clayRim" x1="0" y1="0" x2="1" y2="0"><stop offset="0" stop-color="#7a3109"/><stop offset=".5" stop-color="#f0a058"/><stop offset="1" stop-color="#7a3109"/></linearGradient>
<linearGradient id="copper" x1="0" y1="0" x2="1" y2="0"><stop offset="0" stop-color="#7a3a12"/><stop offset=".3" stop-color="#e8a050"/><stop offset=".45" stop-color="#ffe0a8"/><stop offset=".65" stop-color="#c8742c"/><stop offset="1" stop-color="#5e2a0a"/></linearGradient>
`;

const marigold = (x, y, s, y2 = false, rot = 0) => `<use href="#${y2 ? 'mY' : 'mO'}" x="-30" y="-30" width="60" height="60" transform="translate(${f(x)},${f(y)}) rotate(${f(rot)}) scale(${s})"/>`;
const leaf = (x, y, rot, s = 1) => `<use href="#leaf" x="-10" y="-2" width="20" height="50" transform="translate(${f(x)},${f(y)}) rotate(${f(rot)}) scale(${s})"/>`;

// garland along quadratic from p0 to p2 with control p1
function garland(p0, p1, p2, step, sc, leaves = true) {
  const pts = []; let len = 0, prev = p0;
  for (let t = 0; t <= 1.0001; t += .002) {
    const x = (1 - t) ** 2 * p0[0] + 2 * (1 - t) * t * p1[0] + t * t * p2[0];
    const y = (1 - t) ** 2 * p0[1] + 2 * (1 - t) * t * p1[1] + t * t * p2[1];
    len += Math.hypot(x - prev[0], y - prev[1]); prev = [x, y];
    if (!pts.length || len >= pts.length * step) pts.push([x, y]);
  }
  let s = '', l = '';
  pts.forEach(([x, y], i) => {
    if (leaves && i % 3 === 1) l += leaf(x, y + 4, (R() - .5) * 70, .7 * sc);
    s += marigold(x, y, sc * (.9 + R() * .2), R() > .55, R() * 360);
  });
  return l + s;
}
function strand(x, y0, n, step, sc, endBell = true) {
  let s = `<line x1="${x}" y1="${y0}" x2="${x}" y2="${y0 + n * step}" stroke="#6d3b0a" stroke-width="1.2"/>`;
  for (let i = 0; i < n; i++) s += marigold(x + (R() - .5) * 2, y0 + i * step, sc * (.9 + R() * .15), i % 2 === 1, R() * 360);
  if (endBell) s += bell(x, y0 + n * step - step / 2 + 4, sc * 1.6);
  return s;
}
const bell = (x, y, s = 1) => `<g transform="translate(${f(x)},${f(y)}) scale(${f(s)})"><path d="M-1,0 h2 v3 h-2z" fill="#8a5a00"/><path d="M-8,15 C-8,4 -5,3 0,3 C5,3 8,4 8,15 L10,17.5 L-10,17.5Z" fill="url(#gold)" stroke="#7a4b00" stroke-width=".6"/><path d="M-5,13 C-5,7 -3,5 0,5" stroke="#fff6cf" stroke-width="1" fill="none" opacity=".8"/><circle cy="20" r="2.6" fill="url(#gold)"/></g>`;

function diya(x, y, s = 1, glow = 1) {
  return `<g transform="translate(${f(x)},${f(y)}) scale(${s})">
  <ellipse cx="0" cy="-34" rx="${60 * glow}" ry="${70 * glow}" fill="url(#flameGlow)" opacity=".75"/>
  <ellipse cx="0" cy="-30" rx="16" ry="26" fill="#ffb300" filter="url(#b10)" opacity=".9"/>
  <path d="M0,-60 C11,-42 10,-26 0,-18 C-10,-26 -11,-42 0,-60Z" fill="url(#flame)"/>
  <path d="M0,-44 C4.5,-35 4.5,-27 0,-22 C-4.5,-27 -4.5,-35 0,-44Z" fill="#fffdf0"/>
  <path d="M0,-20 l0,4" stroke="#3a1a05" stroke-width="2"/>
  <path d="M-44,-16 Q0,-8 44,-16 Q50,-20 58,-30 Q54,-14 40,4 Q24,20 0,21 Q-28,20 -42,2 Q-48,-6 -44,-16Z" fill="url(#clay)"/>
  <ellipse cx="0" cy="-15" rx="44" ry="6" fill="url(#clayRim)"/>
  <ellipse cx="0" cy="-15" rx="38" ry="3.6" fill="#3d1503"/>
  <path d="M-34,0 Q0,12 34,0" stroke="#ffd27a" stroke-width="1.4" fill="none" opacity=".85"/>
  ${[-24, -12, 0, 12, 24].map((d, i) => `<circle cx="${d}" cy="${f(5 + 3 - Math.abs(d) / 10)}" r="1.8" fill="${i % 2 ? '#2e7d32' : '#ffd27a'}"/>`).join('')}
  <path d="M-38,-6 Q-30,8 -14,14" stroke="#ffbf80" stroke-width="2.2" fill="none" opacity=".35"/>
  </g>`;
}

function lantern(x, y, len, s = 1, hue = ['#ff6a3d', '#c2185b']) {
  const id = 'ln' + Math.floor(R() * 1e6);
  return `<g transform="translate(${f(x)},0)">
  <line x1="0" y1="${y}" x2="0" y2="${y + len}" stroke="#d4a84a" stroke-width="1.2" opacity=".85"/>
  <g transform="translate(0,${y + len}) scale(${s})">
    <defs><radialGradient id="${id}" cx="50%" cy="55%" r="60%"><stop offset="0" stop-color="#fff3c4"/><stop offset=".35" stop-color="${hue[0]}"/><stop offset="1" stop-color="${hue[1]}"/></radialGradient></defs>
    <ellipse cx="0" cy="46" rx="70" ry="80" fill="url(#flameGlow)" opacity=".55"/>
    <path d="M-10,0 h20 l4,8 h-28z" fill="url(#gold)"/>
    <path d="M0,8 C34,16 38,64 0,86 C-38,64 -34,16 0,8Z" fill="url(#${id})" stroke="url(#gold)" stroke-width="2"/>
    <path d="M0,8 C16,20 18,66 0,86 M0,8 C-16,20 -18,66 0,86 M0,8 V86" stroke="url(#gold)" stroke-width="1.4" fill="none"/>
    <path d="M-32,46 Q0,54 32,46" stroke="url(#gold)" stroke-width="1.6" fill="none"/>
    <path d="M-26,26 Q0,32 26,26 M-26,66 Q0,72 26,66" stroke="url(#gold)" stroke-width="1" fill="none" opacity=".8"/>
    ${[[-18, 38], [18, 38], [-12, 58], [12, 58], [0, 30], [0, 62]].map(([a, b]) => `<circle cx="${a}" cy="${b}" r="2.2" fill="#fff7d6" opacity=".9"/>`).join('')}
    <path d="M-12,86 h24 l-4,8 h-16z" fill="url(#gold)"/>
    ${[-6, -3, 0, 3, 6].map(d => `<line x1="${d}" y1="94" x2="${d * 1.4}" y2="126" stroke="${hue[1]}" stroke-width="1.6"/>`).join('')}
    <circle cy="96" r="3.5" fill="url(#gold)"/>
  </g></g>`;
}

function kalash(x, y, s = 1) {
  let leaves = '';
  for (let i = -4; i <= 4; i++) leaves += leaf(0, -48, 180 + i * 17, 1.25);
  return `<g transform="translate(${f(x)},${f(y)}) scale(${s})" filter="url(#shadow)">
   ${leaves}
   <ellipse cx="0" cy="-74" rx="24" ry="30" fill="#7b4a1e"/>
   <ellipse cx="0" cy="-74" rx="24" ry="30" fill="url(#coco)"/>
   <path d="M-6,-100 Q0,-112 6,-100" stroke="#5b3410" stroke-width="3" fill="none"/>
   <path d="M-28,-48 h56 l-6,10 h-44z" fill="url(#copper)"/>
   <path d="M-22,-38 C-20,-30 -48,-22 -50,8 C-52,42 -22,60 0,60 C22,60 52,42 50,8 C48,-22 20,-30 22,-38Z" fill="url(#copper)"/>
   <path d="M-46,0 Q0,14 46,0" stroke="#c62828" stroke-width="5" fill="none"/>
   <path d="M-46,0 Q0,14 46,0" stroke="#ffd54f" stroke-width="1.4" fill="none" stroke-dasharray="3 3"/>
   <circle cx="0" cy="26" r="7" fill="#c62828"/><circle cx="0" cy="26" r="3" fill="#ffd54f"/>
   <circle cx="-16" cy="30" r="2.5" fill="#c62828"/><circle cx="16" cy="30" r="2.5" fill="#c62828"/>
   <ellipse cx="0" cy="62" rx="40" ry="7" fill="url(#copper)"/>
  </g>`;
}
const kalashDefs = `<radialGradient id="coco" cx="35%" cy="30%" r="80%"><stop offset="0" stop-color="#c98a4b" stop-opacity=".9"/><stop offset=".6" stop-color="#7b4a1e" stop-opacity=".4"/><stop offset="1" stop-color="#3a1f08"/></radialGradient>`;

function lotus(x, y, s = 1, c = ['#ffd1e1', '#ec407a', '#ad1457']) {
  const id = 'lt' + Math.floor(R() * 1e6);
  let p = `<defs><linearGradient id="${id}" x1="0" y1="1" x2="0" y2="0"><stop offset="0" stop-color="${c[2]}"/><stop offset=".55" stop-color="${c[1]}"/><stop offset="1" stop-color="${c[0]}"/></linearGradient></defs>`;
  const petal = (rot, sc) => `<path transform="rotate(${rot}) scale(${sc})" d="M0,0 C16,-10 18,-40 0,-62 C-18,-40 -16,-10 0,0Z" fill="url(#${id})" stroke="${c[2]}" stroke-width=".8"/>`;
  [-78, 78, -55, 55].forEach(r => p += petal(r, .85));
  [-32, 32].forEach(r => p += petal(r, 1));
  p += petal(0, 1.1);
  p += `<ellipse cx="0" cy="4" rx="46" ry="8" fill="#2e7d32"/><ellipse cx="0" cy="3" rx="40" ry="5" fill="#66bb6a"/>`;
  return `<g transform="translate(${f(x)},${f(y)}) scale(${s})">${p}</g>`;
}

function mandala(cx, cy, scale, stroke = 'url(#gold)') {
  let s = `<g transform="translate(${cx},${cy}) scale(${scale})" fill="none" stroke="${stroke}" stroke-width="1.1">`;
  const rings = [[40, 8, 22], [70, 12, 30], [110, 16, 40], [160, 24, 46], [215, 32, 52], [275, 40, 56]];
  for (const [r, n, len] of rings) {
    s += `<circle r="${r}" stroke-width=".8"/>`;
    for (let i = 0; i < n; i++) {
      const a = 360 / n * i, w = Math.PI * r / n;
      s += `<path transform="rotate(${f(a)})" d="M${f(-w)},${-r} C${f(-w)},${-r - len * .5} ${f(-w * .3)},${-r - len * .8} 0,${-r - len} C${f(w * .3)},${-r - len * .8} ${f(w)},${-r - len * .5} ${f(w)},${-r}"/>`;
      s += `<path transform="rotate(${f(a)})" d="M${f(-w * .5)},${-r - 3} Q0,${f(-r - len * .7)} ${f(w * .5)},${-r - 3}" stroke-width=".6"/>`;
      s += `<circle transform="rotate(${f(a + 180 / n)})" cy="${f(-r - len * .4)}" r="1.8" fill="${stroke}" stroke="none"/>`;
    }
  }
  return s + '</g>';
}

// ---------- shared text block ----------
const MAP = 'https://maps.app.goo.gl/SQd1Qq14R7pV6v84A?g_st=ac';
const TXT = {
  en: {
    shloka: '|| Shree Ganeshaya Namah ||', invite: 'You are cordially invited to the', occasion: 'Grand Inauguration',
    of: 'of our new farsan shop', name: ['Chandrika', 'Farsan'], tag: 'Fresh · Pure · Authentic Gujarati Farsan',
    intro: 'With the blessings of the Almighty, we joyfully invite you and your family to grace the auspicious opening of our shop and share the sweetness of this new beginning with us.',
    rows: [['Date', '13 December 2026, Sunday'], ['Host', 'Jitubhai'], ['Contact', '<a href="tel:+916355339299">+91 63553 39299</a>']],
    loc: 'Venue', addr: '19, Yogiraj Residency, Nr. VIP School,<br>Nikol, Ahmedabad', btn: 'Tap to Open in Google Maps',
    close: 'Your presence will make our day special', sign: '— Jitubhai',
  },
};
function textBlock(t) {
  return `<div class="c">
  <div class="shloka">${t.shloka}</div>
  <div class="hands">🙏</div>
  <div class="invite">${t.invite}</div>
  <div class="occ"><i></i>${t.occasion}<i></i></div>
  <div class="of">${t.of}</div>
  <div class="name"><span>${t.name[0]}</span><span>${t.name[1]}</span></div>
  <svg class="div" viewBox="0 0 300 22"><path d="M0,11 H118 M182,11 H300" stroke="var(--acc)" stroke-width="1.3"/><path d="M150,1 L160,11 L150,21 L140,11Z" fill="var(--acc)"/><path d="M150,6 L155,11 L150,16 L145,11Z" fill="var(--bgc,#fff)"/><circle cx="128" cy="11" r="3" fill="var(--acc)"/><circle cx="172" cy="11" r="3" fill="var(--acc)"/></svg>
  <div class="tag">${t.tag}</div>
  <div class="intro">${t.intro}</div>
  <div class="card">
    ${t.rows.map(([k, v]) => `<div class="row"><b>${k}</b><span>${v}</span></div>`).join('')}
    <div class="loc"><b>📍 ${t.loc}</b><a class="addr" href="${MAP}">${t.addr}</a>
    <a class="btn" href="${MAP}"><svg viewBox="0 0 24 24"><path fill="currentColor" d="M12 2a7 7 0 0 0-7 7c0 5.2 7 13 7 13s7-7.8 7-13a7 7 0 0 0-7-7zm0 9.5A2.5 2.5 0 1 1 12 6.5a2.5 2.5 0 0 1 0 5z"/></svg>${t.btn}</a></div>
  </div>
  <div class="close">🙏 ${t.close} 🙏</div>
  <div class="sign">${t.sign}</div>
</div>`;
}
const baseCSS = `@page{size:A4;margin:0}*{box-sizing:border-box;margin:0;padding:0}
html,body{width:${W}px;height:${H}px}body{position:relative;overflow:hidden;-webkit-print-color-adjust:exact;print-color-adjust:exact}
.bg{position:absolute;inset:0;width:100%;height:100%}
.c{position:absolute;display:flex;flex-direction:column;align-items:center;text-align:center}
.hands{line-height:1}.name span{display:block}.occ{display:flex;align-items:center;gap:14px}.occ i{display:block;width:56px;height:1.5px;background:var(--acc)}
.div{width:280px;height:22px}a{color:inherit;text-decoration:none}
.row{display:flex;align-items:center}.row b{text-align:left}.row span{flex:1;text-align:left}
.loc b{display:block}.addr{display:block}.btn{display:inline-flex;align-items:center;gap:9px}.btn svg{width:18px;height:18px}`;
function page({ fonts, css, svg, t }) {
  return `<!doctype html><html><head><meta charset="utf-8"><link href="https://fonts.googleapis.com/css2?${fonts}&display=block" rel="stylesheet"><style>${baseCSS}${css}</style></head><body>${svg}${textBlock(t)}</body></html>`;
}
module.exports = { W, H, R, setSeed, f, commonDefs, kalashDefs, marigold, leaf, garland, strand, bell, diya, lantern, kalash, lotus, mandala, TXT, page };
