"""Shared helpers (icons, QR, SVG generators) for the Chetna Art card builders."""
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

