"""Builds cards.html: 5 visiting card designs (front + back) for Chetna Art."""
from common import *

cards = []

def add(name, tag, front, back):
    cards.append((name, tag, front, back))

# ================= 1. PAINT SPLASH =================
f = f'''<div class="card c1">
<svg class="bg" viewBox="0 0 1050 600">
 <g filter="url(#wc)">
  <ellipse cx="330" cy="225" rx="270" ry="175" fill="#f26b5b" opacity=".9"/>
  <ellipse cx="390" cy="260" rx="170" ry="110" fill="#ff8a65" opacity=".55"/>
  <ellipse cx="960" cy="560" rx="170" ry="80" fill="#ffd166" opacity=".8"/>
  <ellipse cx="80" cy="560" rx="150" ry="60" fill="#5ec2b7" opacity=".7"/>
 </g>
 <g filter="url(#brush)"><rect x="-20" y="470" width="560" height="26" rx="13" fill="#2a9d8f" opacity=".75" transform="rotate(-3 250 480)"/>
 <rect x="560" y="40" width="460" height="18" rx="9" fill="#9b5de5" opacity=".55" transform="rotate(2 780 50)"/></g>
 {splatter(1, 330, 225, 260, 70, "#f26b5b", 6)}{splatter(2, 960, 560, 150, 25, "#f4a261", 5)}{splatter(3, 900, 70, 120, 18, "#9b5de5", 4)}
</svg>
<div class="logo1"><div class="pal">{palette_icon(86)}</div><div class="w1">Chetna</div><div class="w2">Art</div></div>
<div class="tag1">PAINT &nbsp;•&nbsp; CREATE &nbsp;•&nbsp; INSPIRE</div>
<div class="pola p1" style="--r:-7deg"><img src="{KRISHNA}"><span>made with love ♥</span></div>
<div class="pola p2" style="--r:6deg"><img src="{LAMP}"><span>colours of night</span></div>
<div class="tape t1"></div><div class="tape t2"></div>
{contacts("ct1", "#e63946", "#25d366", "#c13584")}
</div>'''
chips = "".join(f'<span class="chip" style="--c:{c};--r:{r}deg">{s}</span>' for s, c, r in zip(SERVICES,
        ["#ffd6cc", "#d0f4ea", "#ffe8a3", "#e4d7ff", "#ffd6e8", "#cdeaff", "#ffe0c2", "#d9f7be", "#ffd3d3"],
        [-2, 1.5, -1, 2, -1.5, 1, -2, 1.5, -1]))
b = f'''<div class="card c1">
<svg class="bg" viewBox="0 0 1050 600"><g filter="url(#wc)">
 <ellipse cx="820" cy="300" rx="230" ry="250" fill="#f26b5b" opacity=".85"/>
 <ellipse cx="60" cy="40" rx="160" ry="70" fill="#ffd166" opacity=".8"/>
 <ellipse cx="360" cy="590" rx="260" ry="50" fill="#5ec2b7" opacity=".55"/></g>
 {splatter(5, 820, 300, 270, 60, "#f26b5b", 6)}{splatter(6, 60, 40, 170, 18, "#f4a261", 4)}</svg>
<div class="h1b">What I Paint</div>
<div class="chips">{chips}</div>
<div class="order1">✦ All types of orders accepted ✦</div>
<div class="qrwrap1"><div class="tape t3"></div>{qr("#ffffff", "#2b2d42", "#e63946")}<div class="scan">Scan &amp; follow on Instagram</div></div>
</div>'''
add("Option 1 — Paint Splash", "Watercolour splashes, polaroids &amp; washi tape. Closest to your current style, but cleaner and brighter.", f, b)

# ================= 2. NEON DRIP =================
f = f'''<div class="card c2">
<svg class="bg" viewBox="0 0 1050 600">
 {drips(21, "#2de2e6", 70)}{drips(22, "#ffd23f", 44)}{drips(23, "#ff3d9a", 22)}
 {splatter(24, 860, 470, 150, 30, "#ff3d9a", 5)}{splatter(25, 120, 520, 120, 20, "#2de2e6", 4)}
</svg>
<div class="logo2">Chetna <span>Art</span></div>
<div class="tag2">HAND-PAINTED ART STUDIO</div>
<div class="frames2"><div class="fr" style="--r:-5deg;--g:#ff3d9a"><img src="{KRISHNA}"></div><div class="fr" style="--r:5deg;--g:#2de2e6"><img src="{LAMP}"></div></div>
{contacts("ct2", "#2de2e6", "#25d366", "#ff3d9a", "#14112b")}
</div>'''
lst = "".join(f'<li style="--c:{c}">{s}</li>' for s, c in zip(SERVICES, ["#ff3d9a", "#2de2e6", "#ffd23f", "#9d4edd", "#06d6a0", "#ff3d9a", "#2de2e6", "#ffd23f", "#9d4edd"]))
b = f'''<div class="card c2">
<svg class="bg" viewBox="0 0 1050 600">{drips(31, "#9d4edd", 34, maxL=55)}{drips(32, "#ff3d9a", 20, maxL=45)}{drips(33, "#ffd23f", 8, maxL=35)}{splatter(34, 950, 560, 120, 25, "#ff3d9a", 4)}</svg>
<div class="h2b">I paint <span>anything</span> you imagine</div>
<ul class="list2">{lst}</ul>
<div class="qrwrap2">{qr("#ffffff", "#14112b", "#ff3d9a")}<div class="scan2">SCAN • FOLLOW • ORDER</div></div>
<div class="order2">All types of orders accepted</div>
</div>'''
add("Option 2 — Neon Drip", "Dark background with dripping neon paint and glowing type. Bold and modern, stands out in a stack of cards.", f, b)

# ================= 3. FOLK FUSION =================
border3 = (tri_band(22, 22, 1006, 22, ["#1b1b1b", "#f6c445"], 22) +
           tri_band(22, 556, 1006, 22, ["#f6c445", "#1b1b1b"], 22))
f = f'''<div class="card c3">
<svg class="bg" viewBox="0 0 1050 600">
 <rect x="14" y="14" width="1022" height="572" fill="none" stroke="#f6ead2" stroke-width="3"/>
 <rect x="50" y="50" width="950" height="500" fill="none" stroke="#f6ead2" stroke-width="2"/>
 {border3}
 {warli_ring(275, 300, 162, 16, 40, "#f6ead2")}
 <circle cx="280" cy="300" r="20" fill="none"/>
 {warli_tree(960, 520, 70, "#f6ead2")}
 <g fill="#f6ead2"><circle cx="958" cy="98" r="16"/>{"".join(f'<path d="M958 98 L{958+30*math.cos(a):.0f} {98+30*math.sin(a):.0f}" stroke="#f6ead2" stroke-width="3"/>' for a in [i*math.pi/6 for i in range(12)])}</g>
</svg>
<div class="logo3">Chetna <span>Art</span></div>
<div class="tag3">Traditional &amp; Modern Handmade Art</div>
<div class="forms3">Warli · Madhubani · Lippan · Mandala</div>
{contacts("ct3", "#f6c445", "#f6c445", "#f6c445", "#b5482d")}
</div>'''
back3 = (tri_band(0, 0, 1050, 26, ["#b5482d", "#1b1b1b", "#f6c445"], 26) +
         f'<g transform="translate(0 600) scale(1 -1)">{tri_band(0, 0, 1050, 26, ["#b5482d", "#1b1b1b", "#f6c445"], 26)}</g>')
people = "".join(warli_person(70 + i * 46, 540, 36, 0, "#b5482d", "up" if i % 2 else "side") for i in range(11))
lst3 = "".join(f"<li>{s}</li>" for s in SERVICES)
b = f'''<div class="card c3b">
<svg class="bg" viewBox="0 0 1050 600">{back3}{people}{warli_tree(600, 548, 46, "#b5482d")}</svg>
<div class="h3b">Our Art Forms</div>
<ul class="list3">{lst3}</ul>
<div class="qrwrap3">{qr("#fff8ea", "#5a1e0f", "#b5482d")}<div class="scan3">Scan to see my work</div></div>
<div class="order3">All types of orders accepted</div>
</div>'''
add("Option 3 — Folk Fusion", "Warli dancers and a Madhubani triangle border on terracotta. Shows off your traditional art forms at a glance.", f, b)

# ================= 4. MANDALA & LIPPAN =================
f = f'''<div class="card c4">
<svg class="bg" viewBox="0 0 1050 600">{mandala(930, 300, 330, "url(#goldg)", "#f7e08a")}
 {mandala(40, 560, 110, "#d4a43755", "#d4a43777", False)}</svg>
<div class="logo4"><div class="w1">Chetna</div><div class="w2">ART</div></div>
<div class="orn4"><span></span>✦<span></span></div>
<div class="tag4">Fine Handmade Art &amp; Décor</div>
{contacts("ct4", "#e9c46a", "#e9c46a", "#e9c46a", "#4a0e1f")}
</div>'''
lst4 = "".join(f"<li>{s}</li>" for s in SERVICES)
b = f'''<div class="card c4b">
<svg class="bg" viewBox="0 0 1050 600">{mandala(0, 0, 140, "#7a1a33", "#d4a437", False)}{mandala(1050, 600, 170, "#7a1a33", "#d4a437", False)}</svg>
<div class="h4b">Commissions Open</div>
<ul class="list4">{lst4}</ul>
<div class="order4">All types of orders accepted</div>
<div class="qrwrap4">{qr("#ffffff", "#4a0e1f", "#b8862b")}<div class="scan4">@chetna6974</div></div>
</div>'''
add("Option 4 — Mandala &amp; Lippan Gold", "Maroon and gold with a hand-drawn mandala and Lippan mirror dots. Premium and elegant.", f, b)

# ================= 5. POP ART =================
f = f'''<div class="card c5">
<svg class="bg" viewBox="0 0 1050 600">{burst(870, 150, 150, 112, 18, "#ff2e63", "#111")}</svg>
<div class="burst5">ALL ORDERS<br>ACCEPTED!</div>
<div class="logo5"><div class="w1">CHETNA</div><div class="w2">ART!</div></div>
<div class="bubble5">Wall paintings, portraits, folk art &amp; more!</div>
<div class="panels5"><div class="pn" style="--r:-4deg"><img src="{KRISHNA}"></div><div class="pn" style="--r:3deg"><img src="{LAMP}"></div></div>
<div class="bar5">{i_phone("#ffde2e")}<span>{PH1}</span>{i_wa("#ffde2e", "#111")}<span>{PH2}</span></div>
</div>'''
caps = "".join(f'<span class="cap" style="--r:{r}deg;--c:{c}">{s}</span>' for s, r, c in zip(SERVICES,
        [-2, 1, -1, 2, -2, 1, -1, 2, -1], ["#ffde2e", "#fff", "#ffde2e", "#fff", "#ffde2e", "#fff", "#ffde2e", "#fff", "#ffde2e"]))
b = f'''<div class="card c5b">
<div class="caps5"><div class="h5b">POW! I PAINT:</div>{caps}</div>
<div class="sbub5">{qr("#ffffff", "#111111", "#ff2e63")}<div class="scan5">SCAN ME!</div></div>
<div class="ig5">{i_ig("#111")}<span>{HANDLE}</span></div>
</div>'''
add("Option 5 — Pop Art Comic", "Comic-book halftones, starburst and speech bubbles. The most playful option.", f, b)

CSS = (HERE / "cards.css").read_text()
html = ['<!DOCTYPE html><html><head><meta charset="utf-8"><title>Chetna Art: Visiting Card Options</title>',
        '<link href="https://fonts.googleapis.com/css2?family=Bangers&family=Cinzel+Decorative:wght@700&family=Kalam:wght@700&family=Kaushan+Script&family=Playfair+Display:ital,wght@0,600;1,600;1,700&family=Poppins:wght@500;600;700;800&family=Yatra+One&display=block" rel="stylesheet">',
        f"<style>{CSS}</style></head><body>{DEFS}<h1>Chetna Art: Visiting Card Options</h1>"
        '<p class="sub">Standard size 3.5 × 2 in (89 × 51 mm). Front on the left, back on the right. The QR code opens instagram.com/chetna6974.</p>']
for i, (name, tag, fr, bk) in enumerate(cards, 1):
    html.append(f'<section><h2>{name}</h2><p>{tag}</p><div class="pair"><div id="o{i}f" class="wrap">{fr}</div><div id="o{i}b" class="wrap">{bk}</div></div></section>')
html.append("</body></html>")
(HERE / "cards.html").write_text("".join(html))
print("built", len(cards))
