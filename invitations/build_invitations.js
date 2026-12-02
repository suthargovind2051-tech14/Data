const { chromium } = require('playwright');
const fs = require('fs');
const OUT = '/home/user/Data/invitations';
const MAP = 'https://maps.app.goo.gl/SQd1Qq14R7pV6v84A?g_st=ac';
const W = 794, H = 1123;

// seeded random
let seed = 7; const rnd = () => (seed = (seed * 16807) % 2147483647) / 2147483647;

function mandala(cx, cy) {
  let s = `<g transform="translate(${cx},${cy})" fill="none" stroke="url(#gold)" stroke-width="1.2">`;
  const rings = [[60, 12, 26], [110, 16, 40], [175, 24, 52], [250, 32, 60], [330, 40, 64]];
  for (const [r, n, len] of rings) {
    s += `<circle r="${r}" stroke-width="0.8"/><circle r="${r + 4}" stroke-width="0.5"/>`;
    for (let i = 0; i < n; i++) {
      const a = (360 / n) * i;
      const w = (Math.PI * 2 * r / n) / 2;
      s += `<path transform="rotate(${a})" d="M${-w},${-r - 4} Q${-w},${-r - len * 0.7} 0,${-r - len} Q${w},${-r - len * 0.7} ${w},${-r - 4}" />`;
      s += `<path transform="rotate(${a})" d="M${-w * 0.5},${-r - 6} Q0,${-r - len * 0.75} ${w * 0.5},${-r - 6}" stroke-width="0.6"/>`;
      s += `<circle transform="rotate(${a + 180 / n})" cx="0" cy="${-r - len * 0.45}" r="2" fill="url(#gold)" stroke="none"/>`;
    }
  }
  for (let i = 0; i < 8; i++) s += `<path transform="rotate(${i * 45})" d="M0,0 Q18,-30 0,-58 Q-18,-30 0,0Z" fill="url(#gold)" fill-opacity=".5"/>`;
  s += `<circle r="10" fill="url(#gold)"/></g>`;
  return s;
}

function toran() {
  let s = '<g>';
  // rope
  s += `<path d="M0,22 L${W},22" stroke="#7a3b00" stroke-width="3"/>`;
  // scallop garlands
  const hang = []; for (let x = 0; x <= W; x += 113.4) hang.push(x);
  for (let i = 0; i < hang.length - 1; i++) {
    const x1 = hang[i], x2 = hang[i + 1];
    const pts = 9;
    for (let k = 0; k <= pts; k++) {
      const t = k / pts, x = x1 + (x2 - x1) * t, y = 30 + Math.sin(Math.PI * t) * 52;
      s += `<use href="#mg${k % 2 ? 'y' : 'o'}" transform="translate(${x},${y}) scale(.62)"/>`;
    }
  }
  // leaves along top
  for (let x = 10; x < W; x += 28) {
    const rot = (x / 28) % 2 ? 18 : -18;
    s += `<use href="#leaf" transform="translate(${x},28) rotate(${rot}) scale(.9)"/>`;
  }
  // top line dense marigolds
  for (let x = 0; x <= W; x += 21) s += `<use href="#mg${(x / 21) % 3 ? 'o' : 'y'}" transform="translate(${x},20) scale(.78)"/>`;
  // hanging strands
  hang.forEach((x, i) => {
    if (i === 0 || i === hang.length - 1) return;
    s += `<line x1="${x}" y1="22" x2="${x}" y2="150" stroke="#7a3b00" stroke-width="1.4"/>`;
    for (let k = 0; k < 5; k++) s += `<use href="#mg${k % 2 ? 'y' : 'o'}" transform="translate(${x},${40 + k * 20}) scale(.66)"/>`;
    s += `<use href="#bell" transform="translate(${x},152)"/>`;
  });
  return s + '</g>';
}

function sparkles(n) {
  let s = '';
  for (let i = 0; i < n; i++) {
    let x = rnd() * 150; if (rnd() > .5) x = W - x; y = 170 + rnd() * (H - 300), r = 1.5 + rnd() * 4, o = .25 + rnd() * .55;
    s += `<path transform="translate(${x.toFixed(1)},${y.toFixed(1)})" d="M0,${-r * 2}L${r * .35},${-r * .35}L${r * 2},0L${r * .35},${r * .35}L0,${r * 2}L${-r * .35},${r * .35}L${-r * 2},0L${-r * .35},${-r * .35}Z" fill="#ffe7a3" opacity="${o.toFixed(2)}"/>`;
  }
  return s;
}

function corner(tx, ty, sx, sy) {
  return `<g transform="translate(${tx},${ty}) scale(${sx},${sy})" fill="none" stroke="url(#gold)" stroke-width="2">
    <path d="M0,90 Q0,0 90,0"/><path d="M12,110 Q12,12 110,12" stroke-width="1"/>
    <path d="M24,70 C24,40 40,24 70,24 C55,34 44,46 40,62 C36,48 30,58 24,70Z" fill="url(#gold)" fill-opacity=".85"/>
    <circle cx="40" cy="40" r="6" fill="url(#gold)"/>
    <path d="M60,40 q20,-14 40,0 q-20,14 -40,0z M40,60 q-14,20 0,40 q14,-20 0,-40z" fill="url(#gold)" fill-opacity=".6"/>
    <circle cx="112" cy="40" r="3" fill="url(#gold)"/><circle cx="40" cy="112" r="3" fill="url(#gold)"/>
  </g>`;
}

function diya(x, y, s = 1) {
  return `<g transform="translate(${x},${y}) scale(${s})">
    <ellipse cx="0" cy="-30" rx="34" ry="44" fill="url(#glow)"/>
    <path d="M0,-52 C10,-36 9,-22 0,-16 C-9,-22 -10,-36 0,-52Z" fill="url(#flame)"/>
    <path d="M0,-40 C4,-32 4,-24 0,-20 C-4,-24 -4,-32 0,-40Z" fill="#fff6c8"/>
    <path d="M-38,-14 Q0,-6 38,-14 Q32,16 0,18 Q-32,16 -38,-14Z" fill="url(#clay)" stroke="#ffd36b" stroke-width="1.2"/>
    <path d="M-30,-6 Q0,2 30,-6" stroke="#ffd36b" stroke-width="1" fill="none" opacity=".8"/>
    <circle cx="-16" cy="4" r="2" fill="#ffd36b"/><circle cx="0" cy="7" r="2" fill="#ffd36b"/><circle cx="16" cy="4" r="2" fill="#ffd36b"/>
    <path d="M38,-14 Q48,-18 50,-24" stroke="#ffd36b" stroke-width="2" fill="none"/>
  </g>`;
}

function rangoli(cx, cy) {
  let s = `<g transform="translate(${cx},${cy})">`;
  const cols = ['#ff6f00', '#ffc107', '#e91e63', '#2e7d32'];
  for (let i = 0; i < 16; i++) s += `<path transform="rotate(${i * 22.5})" d="M0,0 Q14,-40 0,-78 Q-14,-40 0,0Z" fill="${cols[i % 4]}" opacity=".85"/>`;
  for (let i = 0; i < 16; i++) s += `<path transform="rotate(${i * 22.5 + 11.25})" d="M0,0 Q9,-26 0,-50 Q-9,-26 0,0Z" fill="${cols[(i + 2) % 4]}"/>`;
  s += `<circle r="18" fill="#ffd54f"/><circle r="9" fill="#d84315"/></g>`;
  return s;
}

function background() {
  return `<svg class="bg" viewBox="0 0 ${W} ${H}" xmlns="http://www.w3.org/2000/svg" preserveAspectRatio="none">
  <defs>
    <radialGradient id="bgGrad" cx="50%" cy="42%" r="75%">
      <stop offset="0" stop-color="#9c1c22"/><stop offset=".45" stop-color="#6d0f18"/><stop offset="1" stop-color="#2b0309"/>
    </radialGradient>
    <linearGradient id="gold" x1="0" y1="0" x2="1" y2="1">
      <stop offset="0" stop-color="#fff1b8"/><stop offset=".35" stop-color="#f2c14e"/><stop offset=".65" stop-color="#c8902a"/><stop offset="1" stop-color="#ffe08a"/>
    </linearGradient>
    <radialGradient id="mgO"><stop offset="0" stop-color="#ffb300"/><stop offset=".6" stop-color="#ff7a00"/><stop offset="1" stop-color="#d84a00"/></radialGradient>
    <radialGradient id="mgY"><stop offset="0" stop-color="#fff176"/><stop offset=".6" stop-color="#ffc400"/><stop offset="1" stop-color="#f09000"/></radialGradient>
    <radialGradient id="glow"><stop offset="0" stop-color="#ffd54f" stop-opacity=".8"/><stop offset=".5" stop-color="#ff9800" stop-opacity=".25"/><stop offset="1" stop-color="#ff6f00" stop-opacity="0"/></radialGradient>
    <linearGradient id="flame" x1="0" y1="1" x2="0" y2="0"><stop offset="0" stop-color="#ff5722"/><stop offset=".6" stop-color="#ffb300"/><stop offset="1" stop-color="#fff59d"/></linearGradient>
    <linearGradient id="clay" x1="0" y1="0" x2="0" y2="1"><stop offset="0" stop-color="#c0561e"/><stop offset="1" stop-color="#6b2408"/></linearGradient>
    <radialGradient id="vign" cx="50%" cy="50%" r="70%"><stop offset=".6" stop-color="#000" stop-opacity="0"/><stop offset="1" stop-color="#000" stop-opacity=".55"/></radialGradient>
    <radialGradient id="halo" cx="50%" cy="50%" r="50%"><stop offset="0" stop-color="#ffcf6b" stop-opacity=".28"/><stop offset="1" stop-color="#ffcf6b" stop-opacity="0"/></radialGradient>
    <pattern id="damask" width="60" height="60" patternUnits="userSpaceOnUse">
      <path d="M30,6 C40,18 40,26 30,30 C20,26 20,18 30,6Z M30,54 C40,42 40,34 30,30 C20,34 20,42 30,54Z M6,30 C18,20 26,20 30,30 C26,40 18,40 6,30Z M54,30 C42,20 34,20 30,30 C34,40 42,40 54,30Z" fill="#f2c14e" opacity=".07"/>
      <circle cx="0" cy="0" r="3" fill="#f2c14e" opacity=".08"/><circle cx="60" cy="0" r="3" fill="#f2c14e" opacity=".08"/><circle cx="0" cy="60" r="3" fill="#f2c14e" opacity=".08"/><circle cx="60" cy="60" r="3" fill="#f2c14e" opacity=".08"/>
    </pattern>
    <g id="mgo"><circle r="12" fill="#c43e00"/>${Array.from({ length: 10 }, (_, i) => `<circle transform="rotate(${i * 36})" cx="0" cy="-8" r="5.5" fill="url(#mgO)"/>`).join('')}<circle r="7" fill="url(#mgO)"/><circle r="2.5" fill="#8a2b00"/></g>
    <g id="mgy"><circle r="12" fill="#e08a00"/>${Array.from({ length: 10 }, (_, i) => `<circle transform="rotate(${i * 36})" cx="0" cy="-8" r="5.5" fill="url(#mgY)"/>`).join('')}<circle r="7" fill="url(#mgY)"/><circle r="2.5" fill="#a65c00"/></g>
    <g id="leaf"><path d="M0,0 C8,10 8,26 0,40 C-8,26 -8,10 0,0Z" fill="#2e7d32" stroke="#1b5e20" stroke-width="1"/><path d="M0,2 L0,38" stroke="#81c784" stroke-width=".8"/></g>
    <g id="bell"><path d="M-9,14 Q-9,0 0,0 Q9,0 9,14 L11,17 L-11,17Z" fill="url(#gold)" stroke="#8a5a00" stroke-width=".8"/><circle cy="20" r="3" fill="url(#gold)"/></g>
  </defs>
  <rect width="${W}" height="${H}" fill="url(#bgGrad)"/>
  <rect width="${W}" height="${H}" fill="url(#damask)"/>
  <ellipse cx="${W / 2}" cy="470" rx="420" ry="420" fill="url(#halo)"/>
  <g opacity=".16">${mandala(W / 2, 470)}</g>
  <g opacity=".12">${mandala(0, H)}${mandala(W, H)}</g>
  ${sparkles(70)}
  <rect width="${W}" height="${H}" fill="url(#vign)"/>
  <!-- frame -->
  <rect x="22" y="22" width="${W - 44}" height="${H - 44}" fill="none" stroke="url(#gold)" stroke-width="3" rx="6"/>
  <rect x="32" y="32" width="${W - 64}" height="${H - 64}" fill="none" stroke="url(#gold)" stroke-width="1" rx="4"/>
  ${corner(28, 28, 1, 1)}${corner(W - 28, 28, -1, 1)}${corner(28, H - 28, 1, -1)}${corner(W - 28, H - 28, -1, -1)}
  ${toran()}
  <!-- ground: rangoli + diyas -->
  ${diya(92, H - 58, 1)}${diya(W - 92, H - 58, 1)}
</svg>`;
}

const L = {
  en: {
    lang: 'en',
    fonts: 'family=Cinzel+Decorative:wght@700;900&family=Great+Vibes&family=Cormorant+Garamond:ital,wght@0,500;0,600;0,700;1,500&family=Cinzel:wght@500;700',
    head: `'Cinzel Decorative', serif`, script: `'Great Vibes', cursive`, body: `'Cormorant Garamond', serif`, label: `'Cinzel', serif`,
    shloka: '|| Shree Ganeshaya Namah ||',
    invite: 'You are cordially invited to the',
    occasion: 'Grand Inauguration',
    of: 'of our new farsan shop',
    name1: 'Chandrika', name2: 'Farsan',
    tag: 'Fresh · Pure · Authentic Gujarati Farsan',
    intro: 'With the blessings of the Almighty, we joyfully invite you and your family to grace the auspicious opening of our shop and share the sweetness of this new beginning with us.',
    rows: [['Date', '13 December 2026, Sunday'], ['Host', 'Jitubhai'], ['Contact', '<a href="tel:+916355339299">+91 63553 39299</a>']],
    locLabel: 'Venue',
    addr: '19, Yogiraj Residency, Nr. VIP School,<br>Nikol, Ahmedabad',
    btn: 'Tap to Open in Google Maps',
    close: 'Your presence will make our day special',
    sign: '— Jitubhai',
    nameSize: 76, file: 'Chandrika_Farsan_Invitation_English.pdf',
  },
  gu: {
    lang: 'gu',
    fonts: 'family=Baloo+Bhai+2:wght@600;700;800&family=Hind+Vadodara:wght@400;500;600;700&family=Rasa:wght@500;600;700',
    head: `'Baloo Bhai 2', sans-serif`, script: `'Rasa', serif`, body: `'Hind Vadodara', sans-serif`, label: `'Baloo Bhai 2', sans-serif`,
    shloka: '|| શ્રી ગણેશાય નમઃ ||',
    invite: 'ભાવભર્યું આમંત્રણ',
    occasion: 'શુભ ઉદ્ઘાટન',
    of: 'અમારી નવી ફરસાણની દુકાનનું',
    name1: 'ચંદ્રિકા', name2: 'ફરસાણ',
    tag: 'તાજું · શુદ્ધ · સ્વાદિષ્ટ ગુજરાતી ફરસાણ',
    intro: 'પરમકૃપાળુ પરમાત્માના આશીર્વાદથી અમારી નવી દુકાનના શુભ ઉદ્ઘાટન પ્રસંગે આપને સહ પરિવાર પધારવા અમારું ભાવભર્યું નિમંત્રણ છે.',
    rows: [['તારીખ', '૧૩ ડિસેમ્બર ૨૦૨૬, રવિવાર'], ['યજમાન', 'જીતુભાઈ'], ['સંપર્ક', '<a href="tel:+916355339299">૬૩૫૫૩ ૩૯૨૯૯</a>']],
    locLabel: 'સ્થળ',
    addr: '૧૯, યોગીરાજ રેસિડેન્સી, વી.આઈ.પી. સ્કૂલ પાસે,<br>નિકોલ, અમદાવાદ',
    btn: 'નકશામાં સ્થળ જોવા અહીં ક્લિક કરો',
    close: 'આપની ઉપસ્થિતિ અમારા આનંદમાં વધારો કરશે',
    sign: '— જીતુભાઈ',
    nameSize: 84, file: 'Chandrika_Farsan_Invitation_Gujarati.pdf',
  },
};

function html(t) {
  seed = 7;
  const goldText = `background:linear-gradient(180deg,#fff4c4 0%,#f6cf5f 40%,#c98f22 70%,#ffe28a 100%);-webkit-background-clip:text;background-clip:text;color:transparent;`;
  return `<!doctype html><html lang="${t.lang}"><head><meta charset="utf-8">
<link href="https://fonts.googleapis.com/css2?${t.fonts}&display=block" rel="stylesheet">
<style>
@page{size:A4;margin:0}
*{box-sizing:border-box;margin:0;padding:0}
html,body{width:${W}px;height:${H}px;background:#2b0309}
body{position:relative;overflow:hidden;font-family:${t.body};color:#fff4dc;-webkit-print-color-adjust:exact;print-color-adjust:exact}
.bg{position:absolute;inset:0;width:100%;height:100%}
.c{position:absolute;left:70px;right:70px;top:166px;bottom:58px;display:flex;flex-direction:column;align-items:center;text-align:center}
.shloka{font-family:${t.label};font-size:17px;letter-spacing:${t.lang === 'en' ? 2 : 0}px;color:#ffd77a}
.hands{font-size:50px;line-height:1;margin:10px 0 2px;filter:drop-shadow(0 0 12px rgba(255,200,80,.8))}
.invite{font-family:${t.script};font-size:${t.lang === 'en' ? 34 : 30}px;color:#ffe9b0;${t.lang === 'gu' ? 'font-weight:600;' : ''}}
.occ{font-family:${t.label};font-weight:700;font-size:${t.lang === 'en' ? 26 : 34}px;letter-spacing:${t.lang === 'en' ? 6 : 1}px;text-transform:uppercase;color:#fff;margin-top:2px;display:flex;align-items:center;gap:14px}
.occ:before,.occ:after{content:"";width:60px;height:1.5px;background:linear-gradient(90deg,transparent,#f2c14e)}
.occ:after{transform:scaleX(-1)}
.of{font-size:${t.lang === 'en' ? 20 : 19}px;font-style:${t.lang === 'en' ? 'italic' : 'normal'};color:#ffdca0;margin-top:2px}
.name{font-family:${t.head};font-weight:900;font-size:${t.nameSize}px;line-height:${t.lang === 'en' ? 1.02 : 1.0};${goldText}filter:drop-shadow(0 3px 0 rgba(90,20,0,.9)) drop-shadow(0 0 18px rgba(255,190,60,.45));margin-top:8px}
.name span{display:block}
.div{width:300px;height:22px;margin:6px 0}
.tag{font-family:${t.label};font-size:${t.lang === 'en' ? 15 : 18}px;letter-spacing:${t.lang === 'en' ? 3 : .5}px;color:#ffcf6b}
.intro{font-size:${t.lang === 'en' ? 19 : 17}px;line-height:1.5;max-width:560px;margin:10px 0 14px;color:#fbe9cf}
.card{width:100%;max-width:560px;border:1.5px solid rgba(242,193,78,.75);border-radius:14px;background:linear-gradient(180deg,rgba(40,3,8,.55),rgba(70,8,14,.55));box-shadow:0 0 0 5px rgba(242,193,78,.12),inset 0 0 30px rgba(0,0,0,.35);padding:10px 26px 14px}
.row{display:flex;align-items:center;padding:7px 0;border-bottom:1px dashed rgba(242,193,78,.35);font-size:${t.lang === 'en' ? 21 : 19}px}
.row b{font-family:${t.label};font-weight:700;width:120px;text-align:left;color:#f6cf5f;font-size:${t.lang === 'en' ? 15 : 19}px;letter-spacing:${t.lang === 'en' ? 2 : 0}px;text-transform:uppercase}
.row span{flex:1;text-align:left;font-weight:600}
a{color:inherit;text-decoration:none}
.loc{padding-top:10px}
.loc b{display:block;font-family:${t.label};color:#f6cf5f;font-size:${t.lang === 'en' ? 15 : 19}px;letter-spacing:${t.lang === 'en' ? 2 : 0}px;text-transform:uppercase}
.addr{display:block;font-size:${t.lang === 'en' ? 21 : 19}px;font-weight:600;line-height:1.35;margin:3px 0 10px}
.btn{display:inline-flex;align-items:center;gap:9px;padding:9px 22px;border-radius:40px;background:linear-gradient(180deg,#ffe08a,#e2a93a 55%,#b9781c);color:#4a0a0f;font-family:${t.label};font-weight:700;font-size:${t.lang === 'en' ? 15 : 17}px;letter-spacing:${t.lang === 'en' ? 1 : 0}px;box-shadow:0 3px 0 #7a4a08,0 0 18px rgba(255,200,80,.45)}
.btn svg{width:18px;height:18px}
.close{max-width:470px;line-height:1.25;font-family:${t.script};font-size:${t.lang === 'en' ? 28 : 21}px;color:#ffe9b0;margin-top:14px;${t.lang === 'gu' ? 'font-weight:600;' : ''}}
.sign{font-family:${t.label};font-size:${t.lang === 'en' ? 16 : 19}px;letter-spacing:${t.lang === 'en' ? 3 : 0}px;color:#f6cf5f;margin-top:2px}
</style></head><body>
${background()}
<div class="c">
  <div class="shloka">${t.shloka}</div>
  <div class="hands">🙏</div>
  <div class="invite">${t.invite}</div>
  <div class="occ">${t.occasion}</div>
  ${t.lang === 'gu' ? `<div class="of">${t.of}</div>` : `<div class="of">${t.of}</div>`}
  <div class="name"><span>${t.name1}</span><span>${t.name2}</span></div>
  <svg class="div" viewBox="0 0 300 22"><defs><linearGradient id="g2" x1="0" x2="1"><stop offset="0" stop-color="#f2c14e" stop-opacity="0"/><stop offset=".5" stop-color="#ffe08a"/><stop offset="1" stop-color="#f2c14e" stop-opacity="0"/></linearGradient></defs>
    <path d="M0,11 H120 M180,11 H300" stroke="url(#g2)" stroke-width="1.5"/><path d="M150,1 L160,11 L150,21 L140,11Z" fill="#f2c14e"/><circle cx="128" cy="11" r="3" fill="#f2c14e"/><circle cx="172" cy="11" r="3" fill="#f2c14e"/></svg>
  <div class="tag">${t.tag}</div>
  <div class="intro">${t.intro}</div>
  <div class="card">
    ${t.rows.map(([k, v]) => `<div class="row"><b>${k}</b><span>${v}</span></div>`).join('')}
    <div class="loc"><b>📍 ${t.locLabel}</b>
      <a class="addr" href="${MAP}">${t.addr}</a>
      <a class="btn" href="${MAP}"><svg viewBox="0 0 24 24"><path fill="#7a0f16" d="M12 2a7 7 0 0 0-7 7c0 5.2 7 13 7 13s7-7.8 7-13a7 7 0 0 0-7-7zm0 9.5A2.5 2.5 0 1 1 12 6.5a2.5 2.5 0 0 1 0 5z"/></svg>${t.btn}</a>
    </div>
  </div>
  <div class="close">🙏 ${t.close} 🙏</div>
  <div class="sign">${t.sign}</div>
</div>
</body></html>`;
}

(async () => {
  const b = await chromium.launch();
  for (const k of ['en', 'gu']) {
    const t = L[k];
    const f = `${__dirname}/${k}.html`;
    fs.writeFileSync(f, html(t));
    const p = await b.newPage({ viewport: { width: W, height: H } });
    await p.goto('file://' + f, { waitUntil: 'networkidle' });
    await p.evaluate(() => document.fonts.ready);
    const ov = await p.evaluate(() => { const c = document.querySelector('.c'); return [c.scrollHeight, c.clientHeight]; });
    console.log(k, 'content', ov);
    await p.screenshot({ path: `${__dirname}/${k}.png` });
    await p.pdf({ path: `${OUT}/${t.file}`, width: '210mm', height: '297mm', printBackground: true, pageRanges: '1', preferCSSPageSize: true });
    await p.close();
  }
  await b.close();
})();
