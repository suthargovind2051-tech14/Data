"""Builds cards.html: 5 visiting card designs (front + back) for Chetna Art."""
import math, random, base64, pathlib

HERE = pathlib.Path(__file__).parent
A = HERE / "assets"

def b64(p):
    return "data:image/jpeg;base64," + base64.b64encode((A / p).read_bytes()).decode()

KRISHNA, LAMP = b64("krishna.jpg"), b64("lamp.jpg")
QRT = (A / "qr_template.svg").read_text()

def qr(bg, dot, finder):
    return QRT.replace("BG", bg).replace("DOT", dot).replace("FINDER", finder)

PH1, PH2 = "+91 81280 29065", "+91 96620 76034"
HANDLE = "@chetna6974"
SERVICES = ["Wall Painting", "Switch Board Art", "Canvas Portrait", "Sketches",
            "Wooden Art", "Warli Painting", "Lippan Art", "Mandala Art", "Madhubani Painting"]

# ---------- icons ----------
def i_phone(c):
    return f'<svg class="ic" viewBox="0 0 24 24"><path fill="{c}" d="M6.62 10.79c1.44 2.83 3.76 5.14 6.59 6.59l2.2-2.2c.27-.27.67-.36 1.02-.24 1.12.37 2.33.57 3.57.57.55 0 1 .45 1 1V20c0 .55-.45 1-1 1-9.39 0-17-7.61-17-17 0-.55.45-1 1-1h3.5c.55 0 1 .45 1 1 0 1.25.2 2.45.57 3.57.11.35.03.74-.25 1.02l-2.2 2.2z"/></svg>'

def i_wa(c, inner="#fff"):
    return (f'<svg class="ic" viewBox="0 0 24 24"><path fill="{c}" d="M12 1.5a10.5 10.5 0 0 0-9.06 15.8L1.5 22.5l5.35-1.4A10.5 10.5 0 1 0 12 1.5z"/>'
            f'<g transform="translate(6.2 6.2) scale(.48)"><path fill="{inner}" d="M6.62 10.79c1.44 2.83 3.76 5.14 6.59 6.59l2.2-2.2c.27-.27.67-.36 1.02-.24 1.12.37 2.33.57 3.57.57.55 0 1 .45 1 1V20c0 .55-.45 1-1 1-9.39 0-17-7.61-17-17 0-.55.45-1 1-1h3.5c.55 0 1 .45 1 1 0 1.25.2 2.45.57 3.57.11.35.03.74-.25 1.02l-2.2 2.2z"/></g></svg>')

def i_ig(c):
    return (f'<svg class="ic" viewBox="0 0 24 24" fill="none" stroke="{c}" stroke-width="2.2"><rect x="2.5" y="2.5" width="19" height="19" rx="5.5"/>'
            f'<circle cx="12" cy="12" r="4.4"/><circle cx="17.6" cy="6.4" r="1.2" fill="{c}" stroke="none"/></svg>')

def palette_icon(size=80):
    return (f'<svg width="{size}" height="{size}" viewBox="0 0 100 100"><path d="M50 6C24 6 5 25 5 48c0 22 18 38 36 38 7 0 9-4 9-8 0-5-4-7-4-12 0-5 4-8 9-8h12c15 0 28-10 28-26C95 18 74 6 50 6z" fill="#f4c27a" stroke="#7a4a1d" stroke-width="3"/>'
            '<circle cx="27" cy="42" r="8" fill="#e63946"/><circle cx="38" cy="22" r="8" fill="#ffb703"/><circle cx="60" cy="19" r="8" fill="#2a9d8f"/>'
            '<circle cx="78" cy="32" r="8" fill="#3a86ff"/><circle cx="30" cy="64" r="8" fill="#8338ec"/>'
            '<path d="M58 92 L88 40" stroke="#5b3a1a" stroke-width="5" stroke-linecap="round"/><path d="M88 40 l6 -12 -3 -2 -8 11z" fill="#e76f51"/></svg>')

# ---------- generators ----------
def splatter(seed, cx, cy, spread, n, color, rmax=7):
    r = random.Random(seed)
    out = []
    for _ in range(n):
        a = r.uniform(0, 2 * math.pi)
        d = spread * (0.6 + r.random() ** 0.6)
        out.append(f'<circle cx="{cx + d*math.cos(a):.1f}" cy="{cy + d*math.sin(a):.1f}" r="{r.uniform(1.2, rmax):.1f}" fill="{color}"/>')
    return "".join(out)

def drips(seed, color, base, w=1050, flip=False, maxL=120):
    r = random.Random(seed)
    p = f"M0 0 H{w} V{base}"
    x = w
    while x > 0:
        dw = r.uniform(16, 34)
        gap = r.uniform(25, 90)
        L = r.uniform(20, maxL)
        x0 = x - gap
        if x0 - dw < 0:
            break
        p += f" L{x0:.0f} {base} C{x0:.0f} {base+L*0.5:.0f} {x0-1:.0f} {base+L:.0f} {x0-dw/2:.0f} {base+L:.0f}"
        p += f" C{x0-dw+1:.0f} {base+L:.0f} {x0-dw:.0f} {base+L*0.5:.0f} {x0-dw:.0f} {base}"
        x = x0 - dw
    p += f" L0 {base} Z"
    t = ' transform="translate(0 600) scale(1 -1)"' if flip else ""
    return f'<path d="{p}" fill="{color}"{t}/>'

def warli_person(x, y, s, rot, col, arms="up"):
    h = s
    g = f'<g transform="translate({x:.1f} {y:.1f}) rotate({rot:.1f})" fill="{col}" stroke="{col}" stroke-width="{s*0.07:.2f}" stroke-linecap="round">'
    g += f'<circle cx="0" cy="{-h*1.05:.1f}" r="{h*0.2:.1f}" stroke="none"/>'
    g += f'<path d="M{-h*0.28:.1f} {-h*0.82:.1f} L{h*0.28:.1f} {-h*0.82:.1f} L0 {-h*0.45:.1f}Z" stroke="none"/>'
    g += f'<path d="M{-h*0.24:.1f} {-h*0.08:.1f} L{h*0.24:.1f} {-h*0.08:.1f} L0 {-h*0.45:.1f}Z" stroke="none"/>'
    if arms == "up":
        g += f'<path d="M{-h*0.25:.1f} {-h*0.78:.1f} L{-h*0.45:.1f} {-h*0.6:.1f} L{-h*0.55:.1f} {-h*0.85:.1f} M{h*0.25:.1f} {-h*0.78:.1f} L{h*0.45:.1f} {-h*0.6:.1f} L{h*0.55:.1f} {-h*0.85:.1f}" fill="none"/>'
    else:  # holding hands sideways
        g += f'<path d="M{-h*0.25:.1f} {-h*0.78:.1f} L{-h*0.55:.1f} {-h*0.55:.1f} M{h*0.25:.1f} {-h*0.78:.1f} L{h*0.55:.1f} {-h*0.55:.1f}" fill="none"/>'
    g += f'<path d="M{-h*0.15:.1f} {-h*0.1:.1f} L{-h*0.3:.1f} {h*0.2:.1f} L{-h*0.22:.1f} {h*0.4:.1f} M{h*0.15:.1f} {-h*0.1:.1f} L{h*0.3:.1f} {h*0.2:.1f} L{h*0.22:.1f} {h*0.4:.1f}" fill="none"/>'
    return g + "</g>"

def warli_tree(x, y, s, col):
    g = f'<g transform="translate({x} {y})" stroke="{col}" stroke-width="{s*0.05:.1f}" fill="none" stroke-linecap="round"><path d="M0 0 V{-s*1.6}"/>'
    for i in range(6):
        yy = -s * (0.4 + i * 0.22)
        L = s * (0.7 - i * 0.09)
        g += f'<path d="M0 {yy:.1f} q{L*0.5:.1f} {-s*0.12:.1f} {L:.1f} {-s*0.25:.1f} M0 {yy:.1f} q{-L*0.5:.1f} {-s*0.12:.1f} {-L:.1f} {-s*0.25:.1f}"/>'
    return g + "</g>"

def warli_ring(cx, cy, R, n, s, col):
    out = f'<circle cx="{cx}" cy="{cy}" r="{R*0.5}" fill="none" stroke="{col}" stroke-width="2" stroke-dasharray="2 7" stroke-linecap="round"/>'
    for i in range(n):
        a = 2 * math.pi * i / n
        out += warli_person(cx + R * math.sin(a), cy - R * math.cos(a) + s * 0.2, s, math.degrees(a), col, arms="side")
    for k in range(2):
        out += warli_ring_inner(cx, cy, R * 0.62 - k * 0, n - 6, s * 0.78, col) if k == 0 else ""
    out += warli_person(cx, cy + s * 0.4, s * 0.9, 0, col, "up")
    return out

def warli_ring_inner(cx, cy, R, n, s, col):
    out = ""
    for i in range(n):
        a = 2 * math.pi * (i + 0.5) / n
        out += warli_person(cx + R * math.sin(a), cy - R * math.cos(a) + s * 0.2, s, math.degrees(a), col, arms="side")
    return out

def tri_band(x, y, w, h, colors, step=None, vertical=False):
    step = step or h
    out = ""
    n = int(w / step)
    for i in range(n):
        c = colors[i % len(colors)]
        if not vertical:
            x0 = x + i * step
            out += f'<path d="M{x0:.1f} {y+h:.1f} L{x0+step/2:.1f} {y:.1f} L{x0+step:.1f} {y+h:.1f}Z" fill="{c}"/>'
        else:
            y0 = y + i * step
            out += f'<path d="M{x+h:.1f} {y0:.1f} L{x:.1f} {y0+step/2:.1f} L{x+h:.1f} {y0+step:.1f}Z" fill="{c}"/>'
    return out

def mandala(cx, cy, R, col, accent, mirrors=True):
    o = f'<g transform="translate({cx} {cy})" fill="none" stroke="{col}" stroke-width="2">'
    rings = [(0.16, 8, 0.10), (0.28, 12, 0.12), (0.44, 16, 0.16), (0.62, 24, 0.17), (0.82, 32, 0.18), (1.0, 48, 0.13)]
    prev = 0.0
    for idx, (rr, n, ph) in enumerate(rings):
        r0 = prev * R
        r1 = rr * R
        o += f'<circle r="{r1:.1f}" stroke-width="1.6"/>'
        for i in range(n):
            a = 360 * i / n + (180 / n if idx % 2 else 0)
            w = math.pi * r1 / n * 0.95
            if idx % 2 == 0:
                d = f"M0 {-r0:.1f} C{w:.1f} {-(r0+(r1-r0)*0.3):.1f} {w*0.6:.1f} {-(r1-(r1-r0)*0.15):.1f} 0 {-r1-ph*R*0.5:.1f} C{-w*0.6:.1f} {-(r1-(r1-r0)*0.15):.1f} {-w:.1f} {-(r0+(r1-r0)*0.3):.1f} 0 {-r0:.1f}"
            else:
                d = f"M{-w*0.5:.1f} {-r0:.1f} Q0 {-(r1+ph*R*0.3):.1f} {w*0.5:.1f} {-r0:.1f}"
            o += f'<path d="{d}" transform="rotate({a:.2f})"/>'
            if idx >= 2:
                o += f'<circle cx="0" cy="{-(r0+r1)/2:.1f}" r="{max(1.5,R*0.008):.1f}" fill="{accent}" stroke="none" transform="rotate({a:.2f})"/>'
        prev = rr
    if mirrors:
        for i in range(16):
            a = 360 * i / 16
            o += (f'<g transform="rotate({a}) translate(0 {-0.72*R:.1f})"><circle r="{R*0.035:.1f}" fill="url(#mirror)" stroke="{col}" stroke-width="2"/>'
                  f'<circle r="{R*0.05:.1f}" stroke-dasharray="3 3"/></g>')
    o += f'<circle r="{R*0.07:.1f}" fill="url(#mirror)"/>'
    return o + "</g>"

def burst(cx, cy, r1, r2, n, fill, stroke):
    pts = []
    for i in range(2 * n):
        r = r1 if i % 2 == 0 else r2
        a = math.pi * i / n
        pts.append(f"{cx + r*math.cos(a):.1f},{cy + r*math.sin(a):.1f}")
    return f'<polygon points="{" ".join(pts)}" fill="{fill}" stroke="{stroke}" stroke-width="6" stroke-linejoin="round"/>'

def contacts(cls, phone_c, wa_c, ig_c, wa_inner="#fff"):
    return (f'<div class="contacts {cls}">'
            f'<div>{i_phone(phone_c)}<span>{PH1}</span></div>'
            f'<div>{i_wa(wa_c, wa_inner)}<span>{PH2}</span></div>'
            f'<div>{i_ig(ig_c)}<span>{HANDLE}</span></div></div>')

DEFS = ('<svg width="0" height="0" style="position:absolute"><defs>'
        '<filter id="wc" x="-20%" y="-20%" width="140%" height="140%"><feTurbulence type="fractalNoise" baseFrequency="0.018" numOctaves="3" seed="7"/>'
        '<feDisplacementMap in="SourceGraphic" scale="55" xChannelSelector="R" yChannelSelector="G"/></filter>'
        '<filter id="wc2" x="-20%" y="-20%" width="140%" height="140%"><feTurbulence type="fractalNoise" baseFrequency="0.035" numOctaves="2" seed="3"/>'
        '<feDisplacementMap in="SourceGraphic" scale="28" xChannelSelector="R" yChannelSelector="G"/></filter>'
        '<filter id="brush" x="-5%" y="-30%" width="110%" height="160%"><feTurbulence type="fractalNoise" baseFrequency="0.04 0.6" numOctaves="2" seed="11"/>'
        '<feDisplacementMap in="SourceGraphic" scale="14"/></filter>'
        '<radialGradient id="mirror" cx=".35" cy=".35" r=".8"><stop offset="0" stop-color="#ffffff"/><stop offset=".45" stop-color="#cfd8e3"/><stop offset="1" stop-color="#7d8a99"/></radialGradient>'
        '<linearGradient id="goldg" x1="0" y1="0" x2="1" y2="1"><stop offset="0" stop-color="#f7e08a"/><stop offset=".5" stop-color="#d4a437"/><stop offset="1" stop-color="#a8771c"/></linearGradient>'
        '</defs></svg>')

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
