"""Builds splash.html: variations of the 'Paint Splash' visiting card (Option 1)."""
from common import *

THEMES = {
    "coral": dict(
        name="1A · Coral Splash (original)", note="The one you picked: coral watercolour, teal and yellow accents.",
        bg="#fbf5ec", dots="#0000000a", ink="#2b2d42", logo="#ffffff", logo_sh="#b23a48", art="#2b2d42", art_sh="#ffd166", tag="#b23a48",
        main=[(330, 225, 270, 175, "#f26b5b", .9), (390, 260, 170, 110, "#ff8a65", .55)],
        back_main=[(820, 300, 230, 250, "#f26b5b", .85)],
        c2="#ffd166", c3="#5ec2b7", brush1="#2a9d8f", brush2="#9b5de5", spl=["#f26b5b", "#f4a261", "#9b5de5"],
        tape1=("#ffd166", "#ffb703"), tape2=("#5ec2b7", "#2a9d8f"), finder="#e63946",
        chips=["#ffd6cc", "#d0f4ea", "#ffe8a3", "#e4d7ff", "#ffd6e8", "#cdeaff", "#ffe0c2", "#d9f7be", "#ffd3d3"]),
    "ocean": dict(
        name="1B · Ocean Splash", note="Cool turquoise and blue watercolour with sunny yellow. Fresh and calm.",
        bg="#f2f8fb", dots="#02304710", ink="#023047", logo="#ffffff", logo_sh="#03506f", art="#023047", art_sh="#ffc93c", tag="#0077b6",
        main=[(330, 225, 270, 175, "#1f9bb5", .88), (390, 260, 170, 110, "#4cc9f0", .55)],
        back_main=[(820, 300, 230, 250, "#1f9bb5", .85)],
        c2="#ffc93c", c3="#ff8fab", brush1="#0077b6", brush2="#ff8fab", spl=["#1f9bb5", "#ffc93c", "#ff8fab"],
        tape1=("#ff8fab", "#fb6f92"), tape2=("#ffc93c", "#f9a620"), finder="#0096c7",
        chips=["#cdeefa", "#fff1c1", "#ffd9e4", "#d6f5ef", "#e0e7ff", "#cdeefa", "#fff1c1", "#ffd9e4", "#d6f5ef"]),
    "rainbow": dict(
        name="1C · Rainbow Burst", note="Several paint colours blended behind your name, like a painter's palette. The most colourful.",
        bg="#fffdf8", dots="#0000000a", ink="#2e1a5e", logo="#ffffff", logo_sh="#2e1a5e", art="#2e1a5e", art_sh="#ffd60a", tag="#d6336c",
        main=[(230, 200, 190, 150, "#ff5d8f", .85), (430, 170, 180, 140, "#ffb703", .85), (380, 300, 210, 115, "#8338ec", .75), (190, 300, 150, 95, "#06d6a0", .75)],
        back_main=[(760, 230, 180, 170, "#ff5d8f", .85), (900, 330, 170, 180, "#ffb703", .85), (780, 430, 170, 130, "#8338ec", .7)],
        c2="#3a86ff", c3="#06d6a0", brush1="#ff5d8f", brush2="#3a86ff", spl=["#ff5d8f", "#ffb703", "#8338ec"],
        tape1=("#3a86ff", "#4361ee"), tape2=("#06d6a0", "#2a9d8f"), finder="#d6336c",
        chips=["#ffd1dc", "#fff0b3", "#e2d4ff", "#c9f5e6", "#d4e4ff", "#ffd1dc", "#fff0b3", "#e2d4ff", "#c9f5e6"]),
    "kraft": dict(
        name="1D · Kraft Paper", note="Brown handmade-paper look with white and coral paint. Earthy and handcrafted.",
        bg="#c9a37c", dots="#3e2a1c22", ink="#3e2a1c", logo="#f26b5b", logo_sh="#3e2a1c", art="#3e2a1c", art_sh="#ffd166", tag="#3e2a1c",
        main=[(330, 225, 275, 180, "#fffaf2", .95), (420, 270, 150, 95, "#ffd166", .45)],
        back_main=[(820, 300, 230, 250, "#fffaf2", .95)],
        c2="#f26b5b", c3="#fffaf2", brush1="#f26b5b", brush2="#fffaf2", spl=["#fffaf2", "#f26b5b", "#3e2a1c"],
        tape1=("#f26b5b", "#e63946"), tape2=("#fffaf2", "#efe3cf"), finder="#c0392b",
        chips=["#fffaf2"] * 9),
    "lavender": dict(
        name="1E · Lavender Dream", note="Purple and pink watercolour with lemon and sky-blue accents. Soft and dreamy.",
        bg="#fbf7ff", dots="#2d1e4a0c", ink="#2d1e4a", logo="#ffffff", logo_sh="#5a189a", art="#2d1e4a", art_sh="#fee440", tag="#9b5de5",
        main=[(330, 225, 270, 175, "#9b5de5", .85), (390, 260, 170, 110, "#f15bb5", .55)],
        back_main=[(820, 300, 230, 250, "#9b5de5", .82)],
        c2="#fee440", c3="#00bbf9", brush1="#f15bb5", brush2="#00bbf9", spl=["#9b5de5", "#f15bb5", "#00bbf9"],
        tape1=("#fee440", "#ffd60a"), tape2=("#00bbf9", "#00a6e0"), finder="#9b5de5",
        chips=["#eadcff", "#ffd6ef", "#fff8b8", "#d2f3ff", "#eadcff", "#ffd6ef", "#fff8b8", "#d2f3ff", "#eadcff"]),
}

def blobs(lst):
    return "".join(f'<ellipse cx="{x}" cy="{y}" rx="{rx}" ry="{ry}" fill="{c}" opacity="{o}"/>' for x, y, rx, ry, c, o in lst)

def style(t):
    return (f"--bg:{t['bg']};--dots:{t['dots']};--ink:{t['ink']};--logo:{t['logo']};--logo-sh:{t['logo_sh']};--art:{t['art']};"
            f"--art-sh:{t['art_sh']};--tag:{t['tag']};--tp1a:{t['tape1'][0]}cc;--tp1b:{t['tape1'][1]}cc;--tp2a:{t['tape2'][0]}cc;--tp2b:{t['tape2'][1]}cc")

def chips(t, scale=""):
    rots = [-2, 1.5, -1, 2, -1.5, 1, -2, 1.5, -1]
    return "".join(f'<span class="chip{scale}" style="--c:{c};--r:{r}deg">{s}</span>' for s, c, r in zip(SERVICES, t["chips"], rots))

def logo(cls=""):
    return f'<div class="logo {cls}"><div class="pal">{palette_icon(86)}</div><div class="w1">Chetna</div><div class="w2">Art</div></div>'

def polas(cls=""):
    return (f'<div class="pola p1 {cls}" style="--r:-7deg"><img src="{KRISHNA}"><span>made with love ♥</span></div>'
            f'<div class="pola p2 {cls}" style="--r:6deg"><img src="{LAMP}"><span>colours of night</span></div>'
            f'<div class="tape t1 {cls}"></div><div class="tape t2 {cls}"></div>')

def ctc(t, cls):
    return contacts(cls, t["finder"], "#25d366", "#c13584")

def front(t):
    s1, s2, s3 = t["spl"]
    return f'''<div class="card sp" style="{style(t)}">
<svg class="bg" viewBox="0 0 1050 600"><g filter="url(#wc)">{blobs(t["main"])}
 <ellipse cx="960" cy="560" rx="170" ry="80" fill="{t["c2"]}" opacity=".8"/><ellipse cx="80" cy="560" rx="150" ry="60" fill="{t["c3"]}" opacity=".7"/></g>
 <g filter="url(#brush)"><rect x="-20" y="470" width="560" height="26" rx="13" fill="{t["brush1"]}" opacity=".75" transform="rotate(-3 250 480)"/>
 <rect x="560" y="40" width="460" height="18" rx="9" fill="{t["brush2"]}" opacity=".55" transform="rotate(2 780 50)"/></g>
 {splatter(1, 330, 225, 260, 70, s1, 6)}{splatter(2, 960, 560, 150, 25, s2, 5)}{splatter(3, 900, 70, 120, 18, s3, 4)}</svg>
{logo()}<div class="tag">PAINT &nbsp;•&nbsp; CREATE &nbsp;•&nbsp; INSPIRE</div>
{polas()}{ctc(t, "ct")}</div>'''

def back(t):
    s1, s2, _ = t["spl"]
    return f'''<div class="card sp" style="{style(t)}">
<svg class="bg" viewBox="0 0 1050 600"><g filter="url(#wc)">{blobs(t["back_main"])}
 <ellipse cx="60" cy="40" rx="160" ry="70" fill="{t["c2"]}" opacity=".8"/><ellipse cx="360" cy="590" rx="260" ry="50" fill="{t["c3"]}" opacity=".55"/></g>
 {splatter(5, 820, 300, 270, 60, s1, 6)}{splatter(6, 60, 40, 170, 18, s2, 4)}</svg>
<div class="hb">What I Paint</div><div class="chips">{chips(t)}</div>
<div class="order">✦ All types of orders accepted ✦</div>
<div class="qrwrap"><div class="tape t3"></div>{qr("#ffffff", t["ink"], t["finder"])}<div class="scan">Scan &amp; follow on Instagram</div></div></div>'''

def vfront(t):
    s1, s2, s3 = t["spl"]
    return f'''<div class="card sp vert" style="{style(t)}">
<svg class="bg" viewBox="0 0 600 1050"><g filter="url(#wc)">
 <ellipse cx="300" cy="260" rx="290" ry="210" fill="{t["main"][0][4]}" opacity=".9"/><ellipse cx="360" cy="300" rx="170" ry="120" fill="{t["main"][1][4] if len(t["main"])>1 else t["c2"]}" opacity=".5"/>
 <ellipse cx="560" cy="1010" rx="170" ry="80" fill="{t["c2"]}" opacity=".8"/><ellipse cx="40" cy="760" rx="120" ry="70" fill="{t["c3"]}" opacity=".7"/></g>
 <g filter="url(#brush)"><rect x="40" y="845" width="420" height="22" rx="11" fill="{t["brush1"]}" opacity=".7" transform="rotate(-3 250 855)"/></g>
 {splatter(41, 300, 260, 290, 70, s1, 6)}{splatter(42, 560, 1010, 140, 22, s2, 5)}{splatter(43, 60, 760, 110, 16, s3, 4)}</svg>
{logo("lv")}<div class="tag tv">PAINT • CREATE • INSPIRE</div>
{polas("pv")}{ctc(t, "ct ctv")}</div>'''

def vback(t):
    s1, s2, _ = t["spl"]
    return f'''<div class="card sp vert" style="{style(t)}">
<svg class="bg" viewBox="0 0 600 1050"><g filter="url(#wc)"><ellipse cx="300" cy="720" rx="280" ry="250" fill="{t["main"][0][4]}" opacity=".85"/>
 <ellipse cx="70" cy="50" rx="170" ry="80" fill="{t["c2"]}" opacity=".8"/></g>{splatter(44, 300, 720, 290, 60, s1, 6)}{splatter(45, 70, 50, 160, 16, s2, 4)}</svg>
<div class="hb hv">What I Paint</div><div class="chips cv">{chips(t, " sm")}</div>
<div class="qrwrap qv"><div class="tape t3"></div>{qr("#ffffff", t["ink"], t["finder"])}<div class="scan">Scan &amp; follow on Instagram</div></div>
<div class="order ov">✦ All types of orders accepted ✦</div></div>'''

def onesided(t):
    s1, s2, s3 = t["spl"]
    return f'''<div class="card sp" style="{style(t)}">
<svg class="bg" viewBox="0 0 1050 600"><g filter="url(#wc)">
 <ellipse cx="250" cy="120" rx="240" ry="125" fill="{t["main"][0][4]}" opacity=".9"/><ellipse cx="300" cy="140" rx="140" ry="80" fill="{t["main"][1][4] if len(t["main"])>1 else t["c2"]}" opacity=".5"/>
 <ellipse cx="850" cy="230" rx="200" ry="210" fill="{t["c2"]}" opacity=".55"/><ellipse cx="60" cy="590" rx="170" ry="50" fill="{t["c3"]}" opacity=".6"/></g>
 {splatter(51, 250, 120, 240, 55, s1, 5)}{splatter(52, 850, 230, 220, 25, s2, 4)}{splatter(53, 60, 590, 140, 12, s3, 4)}</svg>
{logo("lo")}<div class="tag to">PAINT • CREATE • INSPIRE</div>
<div class="chips co">{chips(t, " sm")}</div>
<div class="order oo">✦ All types of orders accepted ✦</div>
<div class="qrwrap qo"><div class="tape t3"></div>{qr("#ffffff", t["ink"], t["finder"])}<div class="scan so">Scan for my work</div></div>
{ctc(t, "ct cto")}</div>'''

items = []  # (id, title, note, [(label, html)], vertical)
for i, (k, t) in enumerate(THEMES.items()):
    items.append((k, t["name"], t["note"], [("Front", front(t)), ("Back", back(t))], False))
c = THEMES["coral"]
items.append(("vertical", "1F · Vertical Card", "The same coral design, but as a portrait (standing) card. Stands out because most cards are landscape.",
              [("Front", vfront(c)), ("Back", vback(c))], True))
items.append(("onesided", "1G · One-Sided", "Everything on one side: logo, services, QR and phone numbers. Cheaper to print (single-side only).",
              [("Front", onesided(c))], False))

CSS = (HERE / "splash.css").read_text()
html = ['<!DOCTYPE html><html><head><meta charset="utf-8"><title>Chetna Art: Paint Splash Variations</title>',
        '<style>' + (A / "fonts" / "fonts-embedded.css").read_text() + '</style>',
        f"<style>{CSS}</style></head><body>{DEFS}<h1>Chetna Art: Paint Splash Variations</h1>"
        '<p class="sub">Variations of Option 1. Card size 3.5 × 2 in (89 × 51 mm). The QR code opens instagram.com/chetna6974.</p>']
for k, title, note, sides, vert in items:
    html.append(f'<section><h2>{title}</h2><p>{note}</p><div class="pair">')
    for label, h in sides:
        html.append(f'<div id="{k}-{label.lower()}" class="wrap{" wv" if vert else ""}">{h}</div>')
    html.append("</div></section>")
html.append("</body></html>")
(HERE / "splash.html").write_text("".join(html))
(HERE / "splash-ids.txt").write_text("\n".join(f"{k}-{l.lower()}" for k, _, _, s, _ in items for l, _ in s))
print("built", len(items))

# ---------- print-ready pages ----------
FONTS = html[1]  # the embedded @font-face <style> block

def page(cards):
    body = "".join(f'<div class="pg {"port" if v else "land"}"><div class="z">{h}</div></div>' for h, v in cards)
    return f'<!DOCTYPE html><html><head><meta charset="utf-8"><title>print</title>{FONTS}<style>{CSS}</style></head><body class="print">{DEFS}{body}</body></html>'

def crops():
    out = ""
    xs = [16.1, 16.1 + 88.9, 16.1 + 177.8]
    ys = [21.5 + 50.8 * i for i in range(6)]
    for x in xs:
        out += f'<div class="crop" style="left:{x-0.1}mm;top:12mm;width:.2mm;height:7mm"></div><div class="crop" style="left:{x-0.1}mm;top:278mm;width:.2mm;height:7mm"></div>'
    for y in ys:
        out += f'<div class="crop" style="left:6mm;top:{y-0.1}mm;width:8mm;height:.2mm"></div><div class="crop" style="left:196mm;top:{y-0.1}mm;width:8mm;height:.2mm"></div>'
    return out

def a4(card, label):
    cells = "".join(f'<div class="cell"><div class="z">{card}</div></div>' for _ in range(10))
    return f'<div class="pg a4"><div class="sheetlabel">{label}</div><div class="sheet">{cells}</div>{crops()}</div>'

c = THEMES["coral"]
(HERE / "print-option1.html").write_text(page([(front(c), False), (back(c), False)]))
(HERE / "print-variations.html").write_text(page([(h, k == "vertical") for k, _, _, sides, _ in items for _, h in sides]))
(HERE / "print-option1-a4.html").write_text(
    f'<!DOCTYPE html><html><head><meta charset="utf-8"><title>print</title>{FONTS}<style>{CSS}</style></head><body class="print">{DEFS}'
    + a4(front(c), "Chetna Art: FRONT (10 cards). Print at 100% / Actual size, then cut on the marks.")
    + a4(back(c), "Chetna Art: BACK (10 cards). Print on the reverse, flip on long edge.") + "</body></html>")
