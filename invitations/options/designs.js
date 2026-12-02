const L = require('./lib');
const { W, H, R, setSeed, f, commonDefs, kalashDefs, marigold, leaf, garland, strand, bell, diya, lantern, kalash, lotus, mandala, page } = L;

// ======================= 1. ROYAL PALACE =======================
function cuspedArch(cx, cy, r, bottom, n) {
  let d = `M${cx - r},${bottom} L${cx - r},${cy}`;
  for (let i = 0; i < n; i++) {
    const a2 = Math.PI + Math.PI * (i + 1) / n;
    const x = cx + r * Math.cos(a2), y = cy + r * Math.sin(a2);
    const chord = 2 * r * Math.sin(Math.PI / n / 2);
    d += ` A${f(chord * .62)},${f(chord * .62)} 0 0 1 ${f(x)},${f(y)}`;
  }
  return d + ` L${cx + r},${bottom}`;
}
function royal(t) {
  setSeed(11);
  const cx = W / 2, cy = 440, AR = 272, bottom = 1035;
  const arch = r => cuspedArch(cx, cy, r, bottom, 11);
  // drapes
  const drape = `<path d="M24,24 L200,24 C178,140 126,300 84,430 C74,480 58,580 24,720 Z" fill="url(#velvet)"/>
    <path d="M24,24 L200,24 C178,140 126,300 84,430 C74,480 58,580 24,720 Z" fill="url(#drapeShade)"/>
    <path d="M200,24 C178,140 126,300 84,430 C74,480 58,580 24,720" fill="none" stroke="url(#goldV)" stroke-width="5"/>
    <path d="M194,24 C172,140 120,300 78,430 C68,480 52,580 22,712" fill="none" stroke="#fff1b8" stroke-width=".8" opacity=".6"/>
    <g transform="translate(86,430)"><ellipse rx="26" ry="9" fill="url(#gold)" transform="rotate(-20)"/><path d="M-22,4 Q0,14 22,-6" stroke="#8a5a00" stroke-width="1" fill="none"/>
      <circle cx="4" cy="8" r="7" fill="url(#gold)"/><path d="M-2,12 h12 l6,50 h-24z" fill="url(#goldV)"/>${[-6, -2, 2, 6, 10].map(d => `<line x1="${d}" y1="20" x2="${d * 1.3}" y2="62" stroke="#8a5a00" stroke-width=".6"/>`).join('')}</g>`;
  let swags = '';
  const xs = [24, 272, 522, W - 24];
  for (let i = 0; i < 3; i++) {
    const a = xs[i], b = xs[i + 1], m = (a + b) / 2, dip = i === 1 ? 128 : 150;
    swags += `<path d="M${a},22 L${b},22 Q${m},${dip + 40} ${a},22Z" fill="url(#velvetV)"/>`;
    swags += `<path d="M${a + 30},30 Q${m},${dip} ${b - 30},30" stroke="#3a0008" stroke-width="2" fill="none" opacity=".5"/><path d="M${a + 60},28 Q${m},${dip - 30} ${b - 60},28" stroke="#3a0008" stroke-width="2" fill="none" opacity=".4"/>`;
    swags += `<path d="M${a},22 Q${m},${dip + 40} ${b},22" stroke="url(#goldV)" stroke-width="4" fill="none"/>`;
    for (let k = 1; k < 40; k++) {
      const tt = k / 40, x = (1 - tt) ** 2 * a + 2 * (1 - tt) * tt * m + tt * tt * b, y = (1 - tt) ** 2 * 22 + 2 * (1 - tt) * tt * (dip + 40) + tt * tt * 22;
      swags += `<line x1="${f(x)}" y1="${f(y)}" x2="${f(x)}" y2="${f(y + 11)}" stroke="#d9a93c" stroke-width="1.6"/><circle cx="${f(x)}" cy="${f(y + 12)}" r="1.6" fill="#f3d27a"/>`;
    }
  }
  [272, 522].forEach(x => swags += `<g transform="translate(${x},22)"><circle r="9" fill="url(#gold)"/><path d="M-6,8 h12 l7,58 h-26z" fill="url(#goldV)"/>${[-8, -4, 0, 4, 8].map(d => `<line x1="${d * .7}" y1="14" x2="${d * 1.4}" y2="66" stroke="#7a4b00" stroke-width=".6"/>`).join('')}<circle cy="12" r="5" fill="#a01025"/></g>`);
  // border band motifs
  let band = '';
  for (let x = 30; x < W - 20; x += 26) band += `<path transform="translate(${x},11)" d="M0,-6 L6,0 L0,6 L-6,0Z" fill="url(#gold)"/><path transform="translate(${x},${H - 11})" d="M0,-6 L6,0 L0,6 L-6,0Z" fill="url(#gold)"/>`;
  for (let y = 30; y < H - 20; y += 26) band += `<path transform="translate(11,${y})" d="M0,-6 L6,0 L0,6 L-6,0Z" fill="url(#gold)"/><path transform="translate(${W - 11},${y})" d="M0,-6 L6,0 L0,6 L-6,0Z" fill="url(#gold)"/>`;
  // arch beads
  let beads = '';
  const svg = `<svg class="bg" viewBox="0 0 ${W} ${H}" xmlns="http://www.w3.org/2000/svg"><defs>${commonDefs()}${kalashDefs}
   <linearGradient id="velvet" x1="0" x2=".22" spreadMethod="reflect"><stop offset="0" stop-color="#4a0010"/><stop offset=".5" stop-color="#9e1630"/><stop offset="1" stop-color="#5a0414"/></linearGradient>
   <linearGradient id="velvetV" x1="0" y1="0" x2="0" y2="1"><stop offset="0" stop-color="#5a0414"/><stop offset=".6" stop-color="#a3172f"/><stop offset="1" stop-color="#6b0a1c"/></linearGradient>
   <linearGradient id="drapeShade" x1="0" x2="1"><stop offset="0" stop-color="#000" stop-opacity=".35"/><stop offset=".6" stop-color="#000" stop-opacity="0"/><stop offset="1" stop-color="#000" stop-opacity=".25"/></linearGradient>
   <radialGradient id="archIn" cx="50%" cy="38%" r="65%"><stop offset="0" stop-color="#fffdf6"/><stop offset=".7" stop-color="#fbf1dc"/><stop offset="1" stop-color="#efd9b0"/></radialGradient>
   <radialGradient id="paperR" cx="50%" cy="40%" r="80%"><stop offset="0" stop-color="#f3e2c0"/><stop offset="1" stop-color="#d9bb84"/></radialGradient>
   <pattern id="jaali" width="34" height="34" patternUnits="userSpaceOnUse"><path d="M17,0 Q24,10 17,17 Q10,24 17,34 M0,17 Q10,10 17,17 Q24,24 34,17" stroke="#a87a2a" stroke-width="1" fill="none" opacity=".45"/><circle cx="17" cy="17" r="2.2" fill="#a87a2a" opacity=".5"/></pattern>
  </defs>
  <rect width="${W}" height="${H}" fill="url(#paperR)"/>
  <rect width="${W}" height="${H}" fill="url(#jaali)"/>
  <!-- arch -->
  <path d="${arch(AR + 26)}Z" fill="#7a0f22" filter="url(#shadow)"/>
  <path d="${arch(AR + 26)}" fill="none" stroke="url(#gold)" stroke-width="5"/>
  <path d="${arch(AR + 13)}" fill="none" stroke="url(#gold)" stroke-width="2" stroke-dasharray="1 7" stroke-linecap="round"/>
  <path d="${arch(AR)}Z" fill="url(#archIn)"/>
  <path d="${arch(AR)}" fill="none" stroke="url(#gold)" stroke-width="6"/>
  <path d="${arch(AR - 8)}" fill="none" stroke="#b8862b" stroke-width="1"/>
  <g opacity=".11">${mandala(cx, 460, 1.05, '#8a5a12')}</g>
  <!-- capitals -->
  ${[cx - AR - 13, cx + AR + 13].map(x => `<g transform="translate(${x},${cy})"><rect x="-22" y="-6" width="44" height="12" rx="3" fill="url(#gold)"/><rect x="-16" y="6" width="32" height="7" fill="url(#goldV)"/><circle cy="-12" r="6" fill="url(#gold)"/></g><g transform="translate(${x},${bottom})"><rect x="-24" y="-10" width="48" height="14" rx="3" fill="url(#gold)"/></g>`).join('')}
  <!-- spandrel rosettes -->
  ${[[150, 230], [W - 150, 230]].map(([x, y]) => `<g opacity=".9">${mandala(x, y, .17)}</g><circle cx="${x}" cy="${y}" r="9" fill="#a01025" stroke="url(#gold)" stroke-width="2"/>`).join('')}
  <rect width="${W}" height="${H}" filter="url(#noise)"/>
  ${drape}<g transform="translate(${W},0) scale(-1,1)">${drape}</g>
  ${swags}
  <!-- border band -->
  <path d="M0,0H${W}V${H}H0Z M22,22V${H - 22}H${W - 22}V22Z" fill="#6b0a1c" fill-rule="evenodd"/>
  ${band}
  <rect x="22" y="22" width="${W - 44}" height="${H - 44}" fill="none" stroke="url(#gold)" stroke-width="3"/>
  <rect x="3" y="3" width="${W - 6}" height="${H - 6}" fill="none" stroke="url(#gold)" stroke-width="1.5"/>
  <!-- bottom -->
  ${lotus(250, 1078, .62)}${lotus(W - 250, 1078, .62)}
  ${diya(150, 1088, .75, .8)}${diya(W - 150, 1088, .75, .8)}
  ${kalash(cx, 1022, .62)}
  </svg>`;
  const css = `body{background:#d9bb84;--acc:#a8741a;--bgc:#fffaf0;font-family:'Cormorant Garamond',serif;color:#4a1a10}
  .c{left:150px;right:150px;top:196px;bottom:142px}
  .shloka{font-family:'Cinzel',serif;font-weight:700;font-size:13px;letter-spacing:2px;color:#8a1022}
  .hands{font-size:40px;margin:6px 0 4px}
  .invite{font-family:'Great Vibes',cursive;font-size:31px;color:#7a0f22}
  .occ{font-family:'Cinzel',serif;font-weight:700;font-size:21px;letter-spacing:5px;color:#5a0a18;text-transform:uppercase}.occ i{width:40px}
  .of{font-style:italic;font-size:18px;color:#7a4a20}
  .name{font-family:'Cinzel Decorative',serif;font-weight:900;font-size:62px;line-height:1.02;margin-top:8px;background:linear-gradient(180deg,#b3122e,#7a0a1e 55%,#4a0010);-webkit-background-clip:text;background-clip:text;color:transparent;filter:drop-shadow(0 1.5px 0 #e9b949) drop-shadow(0 4px 6px rgba(90,20,0,.25))}
  .div{margin:4px 0}
  .tag{font-family:'Cinzel',serif;font-weight:700;font-size:12.5px;letter-spacing:2.5px;color:#a8741a}
  .intro{font-size:17.5px;line-height:1.42;margin:8px 0 12px;color:#4a2a18;font-weight:500}
  .card{width:100%;border:1.5px solid #b8862b;outline:1px solid #b8862b;outline-offset:3px;border-radius:4px;background:rgba(255,250,236,.85);padding:8px 22px 14px}
  .row{padding:5px 0;border-bottom:1px solid rgba(184,134,43,.35);font-size:19px;font-weight:700;color:#3a1208}
  .row b{font-family:'Cinzel',serif;width:105px;font-size:13px;letter-spacing:2px;color:#8a1022}
  .loc{padding-top:8px}.loc b{font-family:'Cinzel',serif;font-size:13px;letter-spacing:2px;color:#8a1022}
  .addr{font-size:19px;font-weight:700;line-height:1.3;margin:2px 0 9px;color:#3a1208}
  .btn{padding:8px 20px;border-radius:3px;background:linear-gradient(180deg,#a3172f,#6b0a1c);border:1.5px solid #e9b949;color:#ffe9a8;font-family:'Cinzel',serif;font-weight:700;font-size:13px;letter-spacing:1.5px;box-shadow:0 3px 8px rgba(80,0,10,.35)}
  .close{font-family:'Great Vibes',cursive;font-size:25px;color:#7a0f22;margin-top:10px}
  .sign{font-family:'Cinzel',serif;font-weight:700;font-size:13px;letter-spacing:3px;color:#a8741a}`;
  return page({ fonts: 'family=Cinzel+Decorative:wght@900&family=Cinzel:wght@500;700&family=Great+Vibes&family=Cormorant+Garamond:ital,wght@0,500;0,700;1,500', css, svg, t });
}

// ======================= 2. MIDNIGHT DIYAS =======================
function midnight(t) {
  setSeed(23);
  let bokeh = '';
  const cols = ['#ffcf66', '#ff9a3d', '#ff6fa8', '#ffe9a8', '#ffb347'];
  for (let i = 0; i < 90; i++) {
    const x = R() * W, y = R() * H, r = 4 + R() ** 2 * 46, c = cols[Math.floor(R() * cols.length)];
    const centerFade = Math.abs(x - W / 2) < 250 && y > 220 && y < 960 ? .35 : 1;
    const op = (.12 + R() * .4) * centerFade;
    const fl = r > 28 ? 'b10' : r > 14 ? 'b5' : 'b2';
    bokeh += `<circle cx="${f(x)}" cy="${f(y)}" r="${f(r)}" fill="${c}" opacity="${f(op)}" filter="url(#${fl})"/>`;
    if (r > 20 && R() > .5) bokeh += `<circle cx="${f(x)}" cy="${f(y)}" r="${f(r)}" fill="none" stroke="${c}" stroke-width="1.5" opacity="${f(op * .9)}" filter="url(#b2)"/>`;
  }
  const lights = (y0, dip, n) => {
    let s = `<path d="M-10,${y0} Q${W / 2},${y0 + dip * 2} ${W + 10},${y0}" stroke="#3a2a1a" stroke-width="1.3" fill="none"/>`;
    for (let i = 1; i < n; i++) {
      const tt = i / n, x = (1 - tt) ** 2 * -10 + 2 * (1 - tt) * tt * W / 2 + tt * tt * (W + 10), y = y0 + 2 * (1 - tt) * tt * dip * 2;
      s += `<circle cx="${f(x)}" cy="${f(y + 6)}" r="12" fill="#ffc861" opacity=".45" filter="url(#b5)"/><ellipse cx="${f(x)}" cy="${f(y + 6)}" rx="3.4" ry="5" fill="#fff1c0"/><rect x="${f(x - 2.2)}" y="${f(y - 1)}" width="4.4" height="3" fill="#6b5030"/>`;
    }
    return s;
  };
  let petals = '';
  for (let i = 0; i < 60; i++) {
    const x = 40 + R() * (W - 80), y = 1040 + R() * 60;
    petals += `<ellipse cx="${f(x)}" cy="${f(y)}" rx="${f(3 + R() * 3)}" ry="${f(2 + R() * 2)}" fill="${R() > .5 ? '#ff8a00' : '#ffc107'}" transform="rotate(${f(R() * 180)} ${f(x)} ${f(y)})" opacity=".9"/>`;
  }
  const corner = `<g fill="none" stroke="url(#gold)" stroke-width="1.6"><path d="M0,120 V30 Q0,0 30,0 H120"/><path d="M12,100 V40 Q12,12 40,12 H100" stroke-width=".8"/>
    <circle cx="30" cy="30" r="5" fill="url(#gold)"/><path d="M30,30 L70,70" stroke-width=".8"/><path d="M40,30 A30,30 0 0 0 30,40" stroke-width=".8"/><circle cx="74" cy="20" r="3" fill="url(#gold)"/><circle cx="20" cy="74" r="3" fill="url(#gold)"/>
    <path d="M46,8 q14,-8 30,0 M8,46 q-8,14 0,30" /></g>`;
  const svg = `<svg class="bg" viewBox="0 0 ${W} ${H}" xmlns="http://www.w3.org/2000/svg"><defs>${commonDefs()}
    <radialGradient id="night" cx="50%" cy="38%" r="80%"><stop offset="0" stop-color="#4a1a5e"/><stop offset=".45" stop-color="#22093a"/><stop offset="1" stop-color="#08030f"/></radialGradient>
    <linearGradient id="floor" x1="0" y1="0" x2="0" y2="1"><stop offset="0" stop-color="#ff8a00" stop-opacity="0"/><stop offset="1" stop-color="#ff8a00" stop-opacity=".25"/></linearGradient>
  </defs>
  <rect width="${W}" height="${H}" fill="url(#night)"/>
  <ellipse cx="${W / 2}" cy="500" rx="360" ry="330" fill="#ffb347" opacity=".08" filter="url(#b20)"/>
  <g opacity=".09">${mandala(W / 2, 520, 1.2)}</g>
  ${bokeh}
  ${lights(-6, 40, 22)}${lights(10, 75, 26)}
  ${lantern(70, 0, 150, .8, ['#ff7043', '#b71c1c'])}${lantern(178, 0, 40, .65, ['#ffca28', '#e65100'])}
  ${lantern(W - 178, 0, 40, .65, ['#f06292', '#880e4f'])}${lantern(W - 70, 0, 150, .8, ['#ff7043', '#b71c1c'])}
  <rect y="990" width="${W}" height="${H - 990}" fill="url(#floor)"/>
  ${petals}
  ${diya(105, 1082, .95, 1.1)}${diya(240, 1096, .72)}${diya(W / 2, 1090, .9, 1.1)}${diya(W - 240, 1096, .72)}${diya(W - 105, 1082, .95, 1.1)}
  ${marigold(170, 1100, .5)}${marigold(320, 1104, .45, true)}${marigold(W - 320, 1104, .45)}${marigold(W - 170, 1100, .5, true)}
  <rect x="20" y="20" width="${W - 40}" height="${H - 40}" fill="none" stroke="url(#gold)" stroke-width="1.6" opacity=".9"/>
  <g transform="translate(26,26)">${corner}</g><g transform="translate(${W - 26},26) scale(-1,1)">${corner}</g>
  <g transform="translate(26,${H - 26}) scale(1,-1)">${corner}</g><g transform="translate(${W - 26},${H - 26}) scale(-1,-1)">${corner}</g>
  <rect width="${W}" height="${H}" filter="url(#noise)" opacity=".6"/>
  </svg>`;
  const gold = `background:linear-gradient(180deg,#fff7d6 0%,#f7d27a 35%,#c8902a 60%,#ffe7a0 85%,#d9a441 100%);-webkit-background-clip:text;background-clip:text;color:transparent;`;
  const css = `body{background:#08030f;--acc:#e9b949;--bgc:#2a0d3d;font-family:'Cormorant Garamond',serif;color:#f6ead8}
  .c{left:100px;right:100px;top:196px;bottom:148px}
  .shloka{font-family:'Cinzel',serif;font-size:14px;letter-spacing:3px;color:#f3d27a}
  .hands{font-size:46px;margin:10px 0 4px;filter:drop-shadow(0 0 14px rgba(255,190,80,.9))}
  .invite{font-family:'Pinyon Script',cursive;font-size:30px;color:#ffe9c4}
  .occ{font-family:'Cinzel',serif;font-weight:700;font-size:22px;letter-spacing:7px;color:#fff;text-transform:uppercase;margin-top:2px}
  .of{font-style:italic;font-size:18px;color:#e6cfa8}
  .name{font-family:'Great Vibes',cursive;font-size:92px;line-height:.92;margin:4px 0 0;${gold}filter:drop-shadow(0 0 16px rgba(255,190,70,.55)) drop-shadow(0 3px 0 rgba(60,20,0,.8))}
  .name span:last-child{margin-top:-6px}
  .tag{font-family:'Cinzel',serif;font-size:13px;letter-spacing:3.5px;color:#f3d27a;margin-top:2px}
  .intro{font-size:17.5px;line-height:1.42;max-width:560px;margin:8px 0 12px;color:#efdfc8}
  .card{width:100%;max-width:540px;border:1px solid rgba(243,210,122,.7);border-radius:18px;background:linear-gradient(160deg,rgba(255,255,255,.10),rgba(255,255,255,.03));box-shadow:0 10px 40px rgba(0,0,0,.45),inset 0 1px 0 rgba(255,255,255,.15);padding:10px 28px 16px}
  .row{padding:5px 0;border-bottom:1px solid rgba(243,210,122,.22);font-size:19px;font-weight:700;color:#fff6e4}
  .row b{font-family:'Cinzel',serif;width:110px;font-size:13px;letter-spacing:2.5px;color:#f3d27a;font-weight:500}
  .loc{padding-top:9px}.loc b{font-family:'Cinzel',serif;font-weight:500;font-size:13px;letter-spacing:2.5px;color:#f3d27a}
  .addr{font-size:20px;font-weight:700;line-height:1.3;margin:2px 0 10px}
  .btn{padding:9px 22px;border-radius:40px;background:linear-gradient(180deg,#ffe08a,#e2a93a 55%,#b9781c);color:#3a0a2a;font-family:'Cinzel',serif;font-weight:700;font-size:13.5px;letter-spacing:1px;box-shadow:0 0 22px rgba(255,190,70,.55)}
  .close{font-family:'Pinyon Script',cursive;font-size:25px;color:#ffe9c4;margin-top:12px}
  .sign{font-family:'Cinzel',serif;font-size:13px;letter-spacing:3px;color:#f3d27a}`;
  return page({ fonts: 'family=Cinzel:wght@500;700&family=Great+Vibes&family=Pinyon+Script&family=Cormorant+Garamond:ital,wght@0,500;0,700;1,500', css, svg, t });
}

// ======================= 3. MARIGOLD FESTIVE =======================
function festive(t) {
  setSeed(5);
  let dots = '';
  const svgPanel = `M118,1040 L118,330 C118,262 160,232 230,222 C300,212 350,196 397,150 C444,196 494,212 564,222 C634,232 676,262 676,330 L676,1040 Z`;
  const svg = `<svg class="bg" viewBox="0 0 ${W} ${H}" xmlns="http://www.w3.org/2000/svg"><defs>${commonDefs()}${kalashDefs}
    <radialGradient id="fest" cx="50%" cy="45%" r="80%"><stop offset="0" stop-color="#ff7a1a"/><stop offset=".45" stop-color="#e0245e"/><stop offset="1" stop-color="#6d0b3e"/></radialGradient>
    <pattern id="bandhani" width="30" height="30" patternUnits="userSpaceOnUse"><g fill="#fff3d6" opacity=".22"><circle cx="15" cy="11" r="1.6"/><circle cx="15" cy="19" r="1.6"/><circle cx="11" cy="15" r="1.6"/><circle cx="19" cy="15" r="1.6"/><circle cx="0" cy="0" r="1.3"/><circle cx="30" cy="0" r="1.3"/><circle cx="0" cy="30" r="1.3"/><circle cx="30" cy="30" r="1.3"/></g><circle cx="15" cy="15" r="1.2" fill="#ffd54f" opacity=".35"/></pattern>
    <radialGradient id="cream" cx="50%" cy="35%" r="75%"><stop offset="0" stop-color="#fffdf7"/><stop offset=".8" stop-color="#fff3dc"/><stop offset="1" stop-color="#fbe3b8"/></radialGradient>
  </defs>
  <rect width="${W}" height="${H}" fill="url(#fest)"/>
  <rect width="${W}" height="${H}" fill="url(#bandhani)"/>
  <g opacity=".14">${mandala(W / 2, 560, 1.5, '#ffe9a8')}</g>
  <!-- side strands -->
  ${strand(42, 40, 50, 20.5, .55, false)}${strand(W - 42, 40, 50, 20.5, .55, false)}
  ${strand(84, 120, 24, 20, .48)}${strand(W - 84, 120, 24, 20, .48)}
  <!-- panel -->
  <path d="${svgPanel}" fill="#7a0f2e" transform="translate(0,6)" opacity=".45" filter="url(#b10)"/>
  <path d="${svgPanel}" fill="url(#cream)"/>
  <g opacity=".08">${mandala(W / 2, 560, .95, '#b3122e')}</g>
  <path d="${svgPanel}" fill="none" stroke="url(#gold)" stroke-width="7"/>
  <path d="${svgPanel}" fill="none" stroke="#c2185b" stroke-width="1.5" transform="translate(${W / 2},600) scale(.965,.975) translate(${-W / 2},-600)"/>
  <rect width="${W}" height="${H}" filter="url(#noise)" opacity=".5"/>
  <!-- top swags -->
  ${garland([0, 20], [W / 4, 250], [W / 2, 20], 17, .6)}
  ${garland([W / 2, 20], [W * 3 / 4, 250], [W, 20], 17, .6)}
  ${garland([0, 14], [W / 4, 170], [W / 2, 14], 17, .5)}
  ${garland([W / 2, 14], [W * 3 / 4, 170], [W, 14], 17, .5)}
  ${(() => { let s = ''; for (let x = 0; x <= W; x += 16) s += marigold(x, 12, .58, (x / 16) % 3 === 0, R() * 360); return s; })()}
  ${bell(W / 4, 140, 1.5)}${bell(W * 3 / 4, 140, 1.5)}
  ${kalash(W / 2, 140, .8)}
  <!-- bottom -->
  ${lotus(W / 2, 1098, .7)}${lotus(W / 2 - 110, 1106, .5, ['#fff3b0', '#ffb300', '#e65100'])}${lotus(W / 2 + 110, 1106, .5, ['#fff3b0', '#ffb300', '#e65100'])}
  ${diya(215, 1105, .78)}${diya(W - 215, 1105, .78)}
  </svg>`;
  const css = `body{background:#6d0b3e;--acc:#d4891c;--bgc:#fff8ea;font-family:'Lora',serif;color:#4a0f24}
  .c{left:146px;right:146px;top:232px;bottom:96px}
  .shloka{font-family:'Lora',serif;font-weight:700;font-size:13px;letter-spacing:2px;color:#c2185b}
  .hands{font-size:40px;margin:6px 0 2px}
  .invite{font-family:'Kaushan Script',cursive;font-size:25px;color:#d84315}
  .occ{font-family:'Lora',serif;font-weight:700;font-size:21px;letter-spacing:5px;color:#880e4f;text-transform:uppercase}.occ i{width:40px}
  .of{font-style:italic;font-size:16.5px;color:#8d4a2a}
  .name{font-family:'Yeseva One',serif;font-size:72px;line-height:1;margin-top:8px;background:linear-gradient(180deg,#ff8f00,#e64a19 40%,#c2185b 75%,#880e4f);-webkit-background-clip:text;background-clip:text;color:transparent;filter:drop-shadow(0 2px 0 #ffd27a) drop-shadow(0 5px 8px rgba(136,14,79,.25))}
  .div{margin:4px 0}
  .tag{font-weight:700;font-size:12.5px;letter-spacing:2.5px;color:#d4891c;text-transform:uppercase}
  .intro{font-size:16px;line-height:1.5;margin:8px 0 12px;color:#4a2a1a}
  .card{width:100%;border-radius:16px;background:linear-gradient(180deg,#fff,#fff6e6);border:2px solid #f0b43c;box-shadow:0 6px 18px rgba(194,24,91,.15);padding:8px 22px 14px}
  .row{padding:5px 0;border-bottom:1px dashed rgba(194,24,91,.3);font-size:17.5px;font-weight:700;color:#3a0a1a}
  .row b{width:96px;font-size:12px;letter-spacing:2px;color:#c2185b;text-transform:uppercase}
  .loc{padding-top:8px}.loc b{font-size:12px;letter-spacing:2px;color:#c2185b;text-transform:uppercase}
  .addr{font-size:17.5px;font-weight:700;line-height:1.3;margin:2px 0 9px;color:#3a0a1a}
  .btn{padding:8px 20px;border-radius:40px;background:linear-gradient(90deg,#ff8f00,#e64a19,#c2185b);color:#fff;font-weight:700;font-size:13.5px;letter-spacing:.5px;box-shadow:0 4px 12px rgba(194,24,91,.4)}
  .close{font-family:'Kaushan Script',cursive;font-size:20px;color:#d84315;margin-top:10px}
  .sign{font-weight:700;font-size:13px;letter-spacing:3px;color:#880e4f}`;
  return page({ fonts: 'family=Yeseva+One&family=Kaushan+Script&family=Lora:ital,wght@0,400;0,700;1,400', css, svg, t });
}

// ======================= 4. BLACK & GOLD FARSAN =======================
function tube(d, w = 7) { return `<path d="${d}" stroke="url(#gold)" stroke-width="${w}" fill="none" stroke-linecap="round" stroke-linejoin="round"/><path d="${d}" stroke="#0f0c08" stroke-width="${w - 3.6}" fill="none" stroke-linecap="round" stroke-linejoin="round"/>`; }
function line(d, w = 1.8, fill = 'none') { return `<path d="${d}" stroke="url(#gold)" stroke-width="${w}" fill="${fill}" stroke-linecap="round" stroke-linejoin="round"/>`; }
function spiral(cx, cy, turns, a, b, wob) {
  let d = '';
  for (let th = 0; th <= turns * Math.PI * 2; th += .12) {
    const r = a + b * th + Math.sin(th * 5) * wob;
    d += (d ? 'L' : 'M') + f(cx + r * Math.cos(th)) + ',' + f(cy + r * Math.sin(th));
  }
  return d;
}
function jalebi(x, y, s) {
  return `<g transform="translate(${x},${y}) scale(${s})">${line('M-90,40 Q0,70 90,40 Q100,30 90,22 Q0,50 -90,22 Q-100,30 -90,40Z', 1.8)}
  ${tube(spiral(-48, 8, 2.1, 3, 2.7, .8), 9)}${tube(spiral(46, 10, 2.1, 3, 2.7, .8), 9)}${tube(spiral(0, -14, 2.2, 3, 2.8, .8), 9)}</g>`;
}
function samosa(x, y, s) {
  const tri = (ox, oy, r) => `<g transform="translate(${ox},${oy}) rotate(${r})">${line('M0,-46 Q4,-44 48,30 Q48,36 40,36 L-40,36 Q-48,36 -48,30 Q-4,-44 0,-46Z', 2.2)}
    ${line('M0,-46 Q6,-6 0,36', 1.3)}${line('M-40,36 ' + Array.from({ length: 10 }, (_, i) => `q4,5 8,0`).join(' '), 1.3)}
    ${[[-14, 6], [14, 14], [-6, 22], [18, -6], [-22, 22]].map(([a, b]) => `<circle cx="${a}" cy="${b}" r="1.4" fill="url(#gold)"/>`).join('')}</g>`;
  return `<g transform="translate(${x},${y}) scale(${s})">${line('M-90,52 Q0,80 90,52 Q100,42 90,34 Q0,62 -90,34 Q-100,42 -90,52Z')}${tri(-34, 0, -8)}${tri(36, 6, 10)}
  <g transform="translate(78,-34)">${line('M-16,0 h32 q-2,16 -16,16 q-14,0 -16,-16Z')}${line('M-14,2 q14,6 28,0', 1)}</g></g>`;
}
function dhokla(x, y, s) {
  const cube = (ox, oy) => `<g transform="translate(${ox},${oy})">${line('M0,-14 L26,-2 L0,10 L-26,-2Z')}${line('M-26,-2 V16 L0,28 V10 M26,-2 V16 L0,28', 2)}
   ${[[-8, -4], [6, -6], [0, 2], [12, 0], [-14, 0], [0, -9]].map(([a, b]) => `<circle cx="${a}" cy="${b}" r="1.5" fill="url(#gold)"/>`).join('')}</g>`;
  return `<g transform="translate(${x},${y}) scale(${s})">${line('M-95,48 Q0,78 95,48 Q105,38 95,30 Q0,58 -95,30 Q-105,38 -95,48Z')}
   ${cube(-30, 14)}${cube(30, 14)}${cube(0, -6)}${cube(0, 26)}
   <g transform="translate(-58,-26) rotate(-30)">${line('M0,0 C8,-6 22,-6 30,0 C22,6 8,6 0,0Z M0,0 L30,0', 1.4)}</g>
   <g transform="translate(46,-34) rotate(20)">${line('M0,0 C6,-5 16,-5 22,0 C16,5 6,5 0,0Z M0,0 L22,0', 1.4)}</g></g>`;
}
function fafda(x, y, s) {
  const strip = (oy, r) => `<g transform="translate(0,${oy}) rotate(${r})">${line('M-70,0 C-40,-8 -20,6 10,-2 C40,-10 55,2 70,-4 L72,8 C55,14 40,2 10,10 C-20,18 -40,4 -70,12Z', 1.8)}${[-50, -24, 4, 30, 56].map(a => `<circle cx="${a}" cy="${f(4 + Math.sin(a) * 2)}" r="1.3" fill="url(#gold)"/>`).join('')}</g>`;
  return `<g transform="translate(${x},${y}) scale(${s})">${line('M-95,50 Q0,78 95,50 Q105,40 95,32 Q0,60 -95,32 Q-105,40 -95,50Z')}${strip(-8, -6)}${strip(10, 3)}${strip(26, -2)}
   <g transform="translate(-30,-30) rotate(-18)">${line('M0,0 C20,-6 50,-4 66,6 C50,4 20,6 0,0Z', 1.8)}${line('M0,0 q-6,-4 -10,-10', 1.8)}</g>
   <g transform="translate(70,-28)">${line('M-18,0 h36 q-3,18 -18,18 q-15,0 -18,-18Z')}${line('M-12,4 q12,5 24,0', 1)}</g></g>`;
}
function blackgold(t) {
  setSeed(3);
  let rays = '';
  for (let i = 0; i < 44; i++) { const a = Math.PI + Math.PI * i / 43; rays += `<line x1="${W / 2}" y1="300" x2="${f(W / 2 + Math.cos(a) * 420)}" y2="${f(300 + Math.sin(a) * 420)}" stroke="url(#gold)" stroke-width="${i % 2 ? .6 : 1.4}"/>`; }
  const deco = `<g fill="none" stroke="url(#gold)"><path d="M0,0 H150 M0,0 V150" stroke-width="2.4"/><path d="M12,12 H110 M12,12 V110" stroke-width="1"/>
   <path d="M0,40 H40 V0" stroke-width="1.4"/><path d="M0,52 H52 V0" stroke-width=".8"/>
   ${[0, 1, 2, 3, 4].map(i => `<path d="M26,26 L${26 + 70 * Math.cos(i * Math.PI / 8)},${26 + 70 * Math.sin(i * Math.PI / 8)}" stroke-width=".8"/>`).join('')}
   <path d="M96,26 A70,70 0 0 1 26,96" stroke-width="1.2"/><circle cx="26" cy="26" r="5" fill="url(#gold)"/></g>`;
  const svg = `<svg class="bg" viewBox="0 0 ${W} ${H}" xmlns="http://www.w3.org/2000/svg"><defs>${commonDefs()}
    <radialGradient id="ink" cx="50%" cy="40%" r="80%"><stop offset="0" stop-color="#231b11"/><stop offset=".6" stop-color="#120e09"/><stop offset="1" stop-color="#050403"/></radialGradient>
    <pattern id="fan" width="48" height="24" patternUnits="userSpaceOnUse"><g fill="none" stroke="#c9a24a" stroke-width=".7" opacity=".09"><path d="M0,24 A24,24 0 0 1 48,24"/><path d="M8,24 A16,16 0 0 1 40,24"/><path d="M16,24 A8,8 0 0 1 32,24"/><path d="M-24,12 A24,24 0 0 1 24,12 M24,12 A24,24 0 0 1 72,12"/></g></pattern>
    <radialGradient id="rayFade" cx="50%" cy="27%" r="40%"><stop offset="0" stop-color="#fff" stop-opacity=".5"/><stop offset="1" stop-color="#fff" stop-opacity="0"/></radialGradient>
    <mask id="rm"><rect width="${W}" height="${H}" fill="url(#rayFade)"/></mask>
  </defs>
  <rect width="${W}" height="${H}" fill="url(#ink)"/>
  <rect width="${W}" height="${H}" fill="url(#fan)"/>
  <g mask="url(#rm)" opacity=".6">${rays}</g>
  <ellipse cx="${W / 2}" cy="430" rx="300" ry="200" fill="#e9b949" opacity=".07" filter="url(#b20)"/>
  <rect x="22" y="22" width="${W - 44}" height="${H - 44}" fill="none" stroke="url(#gold)" stroke-width="1.2"/>
  <rect x="34" y="34" width="${W - 68}" height="${H - 68}" fill="none" stroke="url(#gold)" stroke-width="2.5"/>
  <g transform="translate(34,34)">${deco}</g><g transform="translate(${W - 34},34) scale(-1,1)">${deco}</g>
  <g transform="translate(34,${H - 34}) scale(1,-1)">${deco}</g><g transform="translate(${W - 34},${H - 34}) scale(-1,-1)">${deco}</g>
  ${jalebi(150, 170, .72)}${samosa(W - 150, 172, .74)}
  ${dhokla(150, H - 112, .62)}${fafda(W - 150, H - 112, .62)}
  <g opacity=".55">${[[60, 560], [W - 60, 560]].map(([x, y]) => `<g transform="translate(${x},${y})">${line('M0,-60 L10,0 L0,60 L-10,0Z', 1.2)}<circle r="3" fill="url(#gold)"/></g>`).join('')}</g>
  <rect width="${W}" height="${H}" filter="url(#noise)" opacity=".5"/>
  </svg>`;
  const gold = `background:linear-gradient(180deg,#fff6cf 0%,#f2cd6b 30%,#a8741a 55%,#f7dc8c 78%,#c08a2e 100%);-webkit-background-clip:text;background-clip:text;color:transparent;`;
  const css = `body{background:#050403;--acc:#d9ae52;--bgc:#14100b;font-family:'Montserrat',sans-serif;color:#efe3c8}
  .c{left:120px;right:120px;top:222px;bottom:150px}
  .shloka{font-weight:500;font-size:11px;letter-spacing:4px;color:#d9ae52;text-transform:uppercase}
  .hands{font-size:40px;margin:8px 0 4px;filter:drop-shadow(0 0 10px rgba(233,185,73,.6))}
  .invite{font-family:'Parisienne',cursive;font-size:29px;color:#f2dca4}
  .occ{font-weight:600;font-size:16px;letter-spacing:8px;text-transform:uppercase;color:#fff;margin-top:4px}
  .of{font-family:'Bodoni Moda',serif;font-style:italic;font-size:16px;color:#cdb98e;margin-top:2px}
  .name{font-family:'Bodoni Moda',serif;font-weight:700;font-size:58px;letter-spacing:6px;text-transform:uppercase;line-height:1.08;margin-top:8px;${gold}filter:drop-shadow(0 2px 0 #000) drop-shadow(0 0 14px rgba(233,185,73,.3))}
  .div{margin:6px 0}
  .tag{font-weight:500;font-size:11px;letter-spacing:4px;color:#d9ae52;text-transform:uppercase}
  .intro{font-weight:300;font-size:14px;line-height:1.6;margin:8px 0 12px;color:#e4d6b8}
  .card{width:100%;border:1px solid #b8862b;padding:10px 26px 16px;background:rgba(20,16,11,.7);position:relative;box-shadow:inset 0 0 0 5px #0f0c08,inset 0 0 0 6px rgba(184,134,43,.45)}
  .row{padding:5px 0;border-bottom:1px solid rgba(184,134,43,.25);font-family:'Bodoni Moda',serif;font-size:18px;font-weight:500;color:#fff4dc}
  .row b{font-family:'Montserrat',sans-serif;width:110px;font-size:10.5px;letter-spacing:3px;font-weight:600;color:#d9ae52;text-transform:uppercase}
  .loc{padding-top:10px}.loc b{font-size:10.5px;letter-spacing:3px;font-weight:600;color:#d9ae52;text-transform:uppercase}
  .addr{font-family:'Bodoni Moda',serif;font-size:18px;font-weight:500;line-height:1.35;margin:3px 0 10px;color:#fff4dc}
  .btn{padding:10px 22px;background:linear-gradient(180deg,#f7dc8c,#c8902a);color:#120e09;font-weight:700;font-size:11px;letter-spacing:2.5px;text-transform:uppercase}
  .close{font-family:'Parisienne',cursive;font-size:23px;color:#f2dca4;margin-top:14px}
  .sign{font-weight:500;font-size:11px;letter-spacing:4px;color:#d9ae52;text-transform:uppercase}`;
  return page({ fonts: 'family=Bodoni+Moda:ital,opsz,wght@0,6..96,500;0,6..96,700;1,6..96,500&family=Parisienne&family=Montserrat:wght@300;500;600;700', css, svg, t });
}

module.exports = { royal, midnight, festive, blackgold };
