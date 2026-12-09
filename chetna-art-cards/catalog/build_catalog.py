"""Builds catalog.html: the Chetna Art portfolio & catalogue (A4, 13 pages)."""
import sys, pathlib, math
HERE = pathlib.Path(__file__).parent
sys.path.insert(0, str(HERE.parent))
from common import (splatter, mandala, warli_person, tri_band, qr, i_phone, i_wa, i_ig,
                    palette_icon, DEFS, PH1, PH2, HANDLE)

W, H = 794, 1123

def img(name, x, y, w, h, cls="", pos="50% 50%", rot=0, cap=None, capcls="", extra=""):
    c = f'<div class="cap {capcls}"><b>{cap[0]}</b><span>{cap[1]}</span></div>' if cap else ""
    r = f"transform:rotate({rot}deg);" if rot else ""
    return (f'<div class="fig {cls}" style="left:{x}px;top:{y}px;width:{w}px;height:{h}px;{r}{extra}">'
            f'<img src="img/{name}.jpg" style="object-position:{pos}">{c}</div>')

def blob(x, y, rx, ry, c, o=.85):
    return f'<ellipse cx="{x}" cy="{y}" rx="{rx}" ry="{ry}" fill="{c}" opacity="{o}"/>'

def bg(inner, blobs=""):
    return f'<svg class="bg" viewBox="0 0 {W} {H}" preserveAspectRatio="none"><g filter="url(#wc)">{blobs}</g>{inner}</svg>'

def head(num, kicker, title, accent, x=50, y=60, w=694, dark=False, acc_color="var(--coral)"):
    return (f'<div class="head {"on-dark" if dark else ""}" style="left:{x}px;top:{y}px;width:{w}px">'
            f'<div class="num">{num}</div><div class="kick">{kicker}</div>'
            f'<h2>{title} <em style="color:{acc_color}">{accent}</em></h2></div>')

def folio(n, dark=False):
    return f'<div class="folio {"on-dark" if dark else ""}"><span>Chetna Art · Portfolio &amp; Catalogue</span><b>{n:02d}</b></div>'

def tape(x, y, rot=-6, c1="#ffd166", c2="#ffb703", w=110):
    return (f'<div class="tape" style="left:{x}px;top:{y}px;width:{w}px;transform:rotate({rot}deg);'
            f'background:repeating-linear-gradient(45deg,{c1}dd 0 10px,{c2}dd 10px 20px)"></div>')

def page(cls, body):
    return f'<section class="page {cls}">{body}</section>'

pages = []

# ---------------- 1. COVER ----------------
pages.append(page("dark cover", bg(
    splatter(101, 150, 160, 260, 70, "#f26b5b", 6) + splatter(102, 700, 300, 230, 50, "#9b5de5", 5)
    + splatter(103, 120, 980, 220, 40, "#2ec4b6", 5) + splatter(104, 700, 1000, 200, 40, "#ffd166", 5)
    + '<g filter="url(#brush)"><rect x="-30" y="905" width="520" height="22" rx="11" fill="#ffd166" opacity=".8" transform="rotate(-4 200 915)"/>'
      '<rect x="420" y="128" width="420" height="16" rx="8" fill="#2ec4b6" opacity=".8" transform="rotate(3 600 135)"/></g>',
    blob(110, 170, 300, 230, "#f26b5b", .9) + blob(720, 270, 250, 300, "#9b5de5", .85) + blob(80, 1010, 300, 200, "#2ec4b6", .8)
    + blob(780, 1060, 260, 170, "#ffd166", .85) + blob(640, 640, 150, 130, "#f15bb5", .55)) + f'''
<div class="halftone" style="right:-40px;top:420px;width:260px;height:260px"></div>
<div class="topbar"><span>Portfolio &amp; Catalogue</span><span>{HANDLE}</span></div>
<div class="arch" style="left:210px;top:118px;width:374px;height:478px"><img src="img/radha-krishna.jpg" style="object-position:50% 30%"></div>
{img("street-lamp", 52, 395, 175, 250, "pola", rot=-9)}
{tape(88, 385, -14)}
{img("portrait", 572, 360, 170, 215, "pola", "50% 25%", rot=8)}
{tape(612, 352, 10, "#2ec4b6", "#1a9e92")}
<div class="cover-brand"><div class="w1">Chetna <span>Art</span></div></div>
<div class="cover-tag">Hand-painted art for walls, homes &amp; hearts</div>
<div class="cover-strip">Canvas · Portraits · Sketches · Murals · Warli · Madhubani · Lippan · Mandala · Glass Art</div>
<div class="cover-foot"><span>{i_phone("#ffd166")} {PH1}</span><span>{i_wa("#25d366")} {PH2}</span></div>
'''))

# ---------------- 2. HELLO ----------------
feat = [("#f26b5b", "100% Hand-painted", "Every piece is painted by hand. No prints, no shortcuts."),
        ("#2ec4b6", "Made for you", "Your idea, your colours, your size. Every order is custom."),
        ("#9b5de5", "Small to huge", "From a switch board to a full wall, and every canvas in between.")]
icons = ['<path d="M4 20c2 0 4-1 4-4 0-1.7 1.3-3 3-3s3 1.3 3 3c0 3-3 4-10 4z"/><path d="M13.5 11.5L20 5a1.4 1.4 0 0 0-2-2l-6.5 6.5"/>',
         '<path d="M12 21s-7-4.5-7-10a4 4 0 0 1 7-2.6A4 4 0 0 1 19 11c0 5.5-7 10-7 10z"/>',
         '<rect x="3" y="3" width="18" height="18" rx="2"/><path d="M3 9h18M9 21V9"/>']
fc = "".join(f'<div class="feat" style="--c:{c}"><svg viewBox="0 0 24 24" fill="none" stroke="{c}" stroke-width="2" stroke-linecap="round" stroke-linejoin="round">{ic}</svg><b>{t}</b><p>{d}</p></div>'
             for (c, t, d), ic in zip(feat, icons))
pages.append(page("cream", bg(splatter(201, 740, 80, 120, 30, "#f26b5b", 4) + splatter(202, 90, 1000, 160, 25, "#2ec4b6", 4),
    blob(720, 90, 230, 170, "#f26b5b", .45) + blob(60, 1060, 240, 150, "#2ec4b6", .55) + blob(760, 760, 120, 160, "#ffd166", .5)) + f'''
<div class="ghost" style="left:30px;top:20px">HELLO</div>
<div class="arch light" style="left:55px;top:200px;width:320px;height:520px"><img src="img/chetna-closeup.jpg" style="object-position:50% 40%"></div>
{tape(165, 186, -5)}
<div class="col" style="left:410px;top:220px;width:330px">
 <div class="kick">About the artist</div>
 <h2 class="big">Every wall has a story. <em>I paint it.</em></h2>
 <p>Hi, I'm <b>Chetna</b>, the artist behind <b>Chetna Art</b>. I make hand-painted art that brings colour, feeling and personality into homes, offices, cafés and schools.</p>
 <p>My work ranges from detailed canvas paintings and realistic portraits to big, playful wall murals and traditional Indian folk art: <b>Warli, Madhubani, Lippan and Mandala</b>.</p>
 <p>Whether it's a gift for someone you love or a wall you walk past every day, I'd love to paint it for you.</p>
 <div class="sign">Chetna</div>
</div>
<div class="feats" style="left:55px;top:790px;width:684px">{fc}</div>
{folio(2)}'''))

# ---------------- 3. INSIDE ----------------
tiles = [("radha-krishna", "50% 30%", "Canvas Paintings", "Colourful originals", 4, "#f26b5b"),
         ("portrait", "50% 25%", "Portraits", "From your photo", 6, "#ffd166"),
         ("eye-charcoal", "50% 50%", "Sketches", "Pencil, charcoal &amp; ink", 7, "#cfcfe0"),
         ("jungle-mural", "50% 30%", "Kids &amp; Nature Walls", "Murals for happy spaces", 8, "#2ec4b6"),
         ("pop-art", "50% 40%", "Statement Walls", "Cafés, homes &amp; offices", 9, "#f15bb5"),
         ("bodhisattva", "50% 35%", "Divine Art", "Devotional paintings", 10, "#e9c46a"),
         ("baby-krishna", "50% 40%", "Glass Painting", "Bright &amp; glossy", 10, "#4cc9f0"),
         ("warli-door", "50% 45%", "Folk Art", "Warli · Madhubani · Lippan", 11, "#f4a261"),
         ("chetna-painting", "60% 50%", "Custom Orders", "How to order", 12, "#9b5de5")]
tl = "".join(f'<div class="tile" style="--c:{c}"><img src="img/{n}.jpg" style="object-position:{p}"><div class="tn">{i+1:02d}</div>'
             f'<div class="tt"><b>{t}</b><span>{s}</span></div><div class="tp">p.{pg:02d}</div></div>'
             for i, (n, p, t, s, pg, c) in enumerate(tiles))
pages.append(page("dark", bg(splatter(301, 700, 120, 150, 30, "#f15bb5", 4),
    blob(720, 110, 220, 160, "#9b5de5", .7) + blob(60, 1100, 260, 120, "#f26b5b", .6)) + f'''
{head("", "What's inside", "Art for every", "space &amp; story", y=70, dark=True, acc_color="#ffd166")}
<div class="grid9">{tl}</div>
{folio(3, True)}'''))

# ---------------- 4. CANVAS I ----------------
pages.append(page("cream", bg(splatter(401, 760, 140, 80, 25, "#f26b5b", 4),
    blob(680, 190, 220, 170, "#f26b5b", .3) + blob(720, 1040, 200, 140, "#ffd166", .55)) + f'''
<div class="fig" style="left:0;top:0;width:470px;height:1123px"><img src="img/radha-krishna.jpg" style="object-position:55% 50%">
 <div class="cap big" style="left:28px;bottom:36px"><b>Radha Krishna</b><span>Canvas painting</span></div></div>
<div class="seam" style="left:470px"></div>
{head("01", "Canvas Paintings", "Colours that", "come alive", x=505, y=70, w=250)}
<div class="col" style="left:505px;top:380px;width:245px"><p>Rich, layered canvas paintings: spiritual themes, dreamy landscapes and everyday moments. Each one is painted by hand and signed.</p>
<p class="small">Made to order in any size, in your favourite colours and theme.</p></div>
{img("street-lamp", 520, 590, 215, 322, "frame", rot=3, cap=("Lamp-lit Evening", "Canvas painting"))}
{folio(4)}'''))

# ---------------- 5. CANVAS II ----------------
pages.append(page("dark", bg(splatter(501, 600, 120, 160, 30, "#2ec4b6", 4),
    blob(700, 90, 220, 130, "#2ec4b6", .55) + blob(40, 1100, 220, 110, "#f26b5b", .5)) + f'''
{head("01", "Canvas Paintings", "More from", "the easel", y=60, dark=True, acc_color="#2ec4b6")}
{img("woman-pot", 50, 230, 300, 600, "frame dk", "50% 45%", cap=("By the River", "Canvas painting"))}
{img("moon-lake", 370, 230, 374, 360, "frame dk", cap=("Moonrise Lake", "Canvas painting"))}
{img("rain-couple", 370, 610, 374, 220, "frame dk", "50% 45%", cap=("Love in the Rain", "Canvas painting"))}
{img("sepia-couple", 50, 850, 160, 205, "frame dk", "50% 40%")}
<div class="cta dk" style="left:230px;top:862px;width:514px"><div class="kick" style="color:#ffd166">Commission a painting</div>
 <h3>Have a scene in mind?</h3><p>Send a reference, a memory or just a mood. I'll turn it into a one-of-a-kind canvas, in any size and colours you like.</p></div>
{folio(5, True)}'''))

# ---------------- 6. PORTRAITS ----------------
styles = "".join(f"<li>{s}</li>" for s in ["Realistic colour portraits", "Pencil &amp; charcoal portraits", "Bold stencil art", "Couple &amp; family portraits", "Perfect as gifts"])
pages.append(page("cream", bg(splatter(601, 560, 380, 220, 45, "#ffd166", 5),
    blob(560, 380, 290, 300, "#ffd166", .6) + blob(80, 690, 140, 110, "#f26b5b", .35)) + f'''
{head("02", "Portraits", "Your photo,", "turned into art", y=70, w=300)}
<div class="col" style="left:50px;top:400px;width:260px"><p>A portrait is the most personal gift there is. Send me a clear photo and I'll paint a lifelike portrait or a striking stencil piece.</p></div>
{img("portrait", 335, 110, 410, 515, "frame thick", "50% 30%", cap=("Portrait Study", "Canvas painting"))}
{img("stencil-glasses", 50, 680, 222, 290, "frame", "50% 35%", cap=("Shades", "Stencil art"))}
{img("stencil-pirate", 290, 680, 222, 290, "frame", "50% 35%", cap=("The Captain", "Stencil art"))}
<div class="card dkcard" style="left:532px;top:680px;width:212px;height:290px"><div class="kick" style="color:#ffd166">Portrait styles</div><ul>{styles}</ul></div>
{folio(6)}'''))

# ---------------- 7. SKETCHES ----------------
pages.append(page("paper", bg("") + f'''
{head("03", "Sketches", "Shades of", "grey", y=60, w=694, acc_color="#f26b5b")}
<div class="col" style="left:430px;top:110px;width:314px"><p class="small">Graphite, charcoal and ink. Patient, detailed drawings where every line and shadow is done by hand.</p></div>
{img("eye-charcoal", 50, 225, 440, 300, "frame", cap=("Reflection", "Charcoal sketch"))}
{img("brushes-pot", 510, 225, 234, 300, "frame", "50% 60%", cap=("Studio Still Life", "Pencil sketch"))}
{img("eye-hand", 50, 545, 440, 300, "frame", cap=("Trapped", "Pencil sketch"))}
{img("motorcycle", 510, 545, 234, 300, "frame", "50% 40%", cap=("Café Racer", "Ink drawing"))}
{img("holding-hands", 50, 865, 165, 190, "frame", "50% 45%")}
<div class="quote" style="left:240px;top:880px;width:500px">“Every line is drawn by hand, one shade at a time.”<span>Sketches from photos and references, made to order.</span></div>
{folio(7)}'''))

# ---------------- 8. MURALS I ----------------
leaves = "".join(f'<path d="M{x} {y} q18 -26 40 -6 q-18 24 -40 6z" fill="#2a9d8f" opacity=".55" transform="rotate({r} {x} {y})"/>'
                 for x, y, r in [(700, 70, 20), (740, 120, -30), (660, 140, 60), (30, 1040, 10), (80, 1080, -40)])
tags = "".join(f"<span>{t}</span>" for t in ["Kids' rooms", "Schools", "Play areas", "Gardens", "Cafés", "Clinics"])
pages.append(page("white", bg(leaves + splatter(801, 700, 100, 120, 25, "#2a9d8f", 4)) + f'''
{head("04", "Wall Murals", "Walls that", "tell stories", y=60, w=694, acc_color="#2a9d8f")}
{img("jungle-mural", 0, 215, 794, 470, "", "50% 25%", cap=("Jungle Friends", "Garden wall mural"), capcls="big")}
{img("parrots", 50, 715, 300, 345, "frame", "40% 45%", cap=("Macaw Pair", "Wall mural"))}
{img("blue-birds", 370, 715, 374, 210, "frame", "45% 50%", cap=("Little Nest", "Wall mural"))}
<div class="col" style="left:370px;top:945px;width:374px"><p class="small"><b>Painted on site</b>, straight onto your wall. Fun, colourful scenes that make any space happier.</p><div class="tags">{tags}</div></div>
{folio(8)}'''))

# ---------------- 9. STATEMENT WALLS ----------------
pages.append(page("mustard", bg(splatter(901, 720, 1000, 100, 20, "#1d1b2e", 3),
    blob(700, 80, 220, 120, "#f15bb5", .55) + blob(60, 1080, 200, 120, "#1d1b2e", .25)) + f'''
{head("04", "Wall Murals", "Statement", "walls", y=60, w=694, acc_color="#c2185b")}
<div class="col" style="left:430px;top:105px;width:314px"><p class="small">Bold murals for cafés, offices, shops and homes, designed to match your space and your brand.</p></div>
{img("rainbow-woman", 50, 225, 222, 560, "frame", "45% 35%", cap=("Rainbow Saree", "Wall mural"))}
{img("pop-art", 286, 225, 222, 560, "frame", "45% 40%", cap=("Pop Art Girl", "Wall mural"))}
{img("bicycle", 522, 225, 222, 560, "frame", "50% 45%", cap=("Evening Ride", "Wall mural"))}
{img("camera-hands", 50, 810, 300, 240, "frame", cap=("Say Cheese", "Wall painting"))}
<div class="cta" style="left:375px;top:820px;width:369px"><div class="kick">Any wall, any size</div><h3>Let's transform your wall</h3>
<p>Share a photo of the wall and its size. I'll suggest designs, colours and a quote.</p></div>
{folio(9)}'''))

# ---------------- 10. DIVINE & GLASS ----------------
pages.append(page("maroon", bg(mandala(794, 0, 300, "#d4a43740", "#d4a43760", False) + mandala(0, 1123, 240, "#d4a43730", "#d4a43750", False)) + f'''
{head("05", "Divine Art &amp; Glass Painting", "Devotion in", "every stroke", y=60, w=694, dark=True, acc_color="#e9c46a")}
{img("bodhisattva", 50, 225, 360, 465, "frame gold", cap=("Bodhisattva", "Painting"))}
{img("shiva-parvati", 430, 225, 314, 380, "frame gold", "50% 55%", cap=("Shiva &amp; Parvati", "Glass painting"))}
{img("shiva", 50, 710, 360, 345, "frame gold", "50% 30%", cap=("Mahadev", "Textured painting"))}
{img("baby-krishna", 430, 625, 314, 330, "frame gold", "50% 45%", cap=("Baby Krishna", "Glass painting"))}
<div class="col on-dark" style="left:430px;top:975px;width:314px"><p class="small">Bright, glossy glass paintings and devotional art for your mandir, home or as a gift.</p></div>
{folio(10, True)}'''))

# ---------------- 11. FOLK ----------------
def fish(cx, cy):
    return (f'<g transform="translate({cx} {cy})" fill="none" stroke="#1b1b1b" stroke-width="2.2">'
            '<path d="M-48 0 C-20 -34 30 -34 44 0 C30 34 -20 34 -48 0z" fill="#f6c445"/><path d="M44 0 L66 -20 L62 0 L66 20z" fill="#e63946"/>'
            '<circle cx="-30" cy="-4" r="5" fill="#fff"/><circle cx="-30" cy="-4" r="2" fill="#1b1b1b"/>'
            '<path d="M-12 -22 V22 M0 -24 V24 M12 -22 V22 M24 -16 V16" stroke-width="1.6"/>'
            + "".join(f'<circle cx="{x}" cy="{y}" r="2.4" fill="#e63946" stroke="none"/>' for x, y in [(-6, -12), (6, -12), (18, -8), (-6, 12), (6, 12), (18, 8)])
            + "</g>")
lippan = "".join(f'<g transform="rotate({a} 75 70) translate(75 30)"><circle r="9" fill="url(#mirror)" stroke="#fff" stroke-width="2"/><circle r="14" fill="none" stroke="#fff" stroke-width="1.5" stroke-dasharray="2 3"/></g>' for a in range(0, 360, 45))
motifs = [
    ("Mandala Art", "Intricate, calming patterns on walls, canvas &amp; décor.", "#3b0d1a",
     f'<svg viewBox="0 0 150 140">{mandala(75, 70, 62, "#e9c46a", "#f7e08a", False)}</svg>'),
    ("Lippan Art", "Kutch-style mud &amp; mirror work that sparkles in the light.", "#a0472a",
     f'<svg viewBox="0 0 150 140"><circle cx="75" cy="70" r="58" fill="none" stroke="#fff" stroke-width="2"/>{lippan}<circle cx="75" cy="70" r="14" fill="url(#mirror)" stroke="#fff" stroke-width="2"/></svg>'),
    ("Madhubani Painting", "Bold lines, fish, peacocks &amp; nature from Mithila.", "#f6ead2",
     f'<svg viewBox="0 0 150 140">{tri_band(0, 0, 150, 14, ["#e63946", "#1b1b1b", "#f6c445"], 14)}<g transform="translate(0 140) scale(1 -1)">{tri_band(0, 0, 150, 14, ["#2a9d8f", "#1b1b1b", "#f6c445"], 14)}</g>{fish(68, 70)}</svg>'),
]
mt = "".join(f'<div class="motif" style="background:{bgc};{"color:#1b1b1b" if bgc == "#f6ead2" else ""}">{svg}<div><b>{t}</b><p>{d}</p><span>Made to order</span></div></div>' for t, d, bgc, svg in motifs)
pages.append(page("terracotta", bg(tri_band(0, 0, 794, 20, ["#1b1b1b", "#f6c445"], 20)
    + f'<g transform="translate(0 1123) scale(1 -1)">{tri_band(0, 0, 794, 20, ["#1b1b1b", "#f6c445"], 20)}</g>'
    + "".join(warli_person(560 + i * 34, 165, 26, 0, "#f6ead2", "up" if i % 2 else "side") for i in range(6))) + f'''
{head("06", "Folk &amp; Traditional Art", "Roots of", "Indian art", y=55, w=520, dark=True, acc_color="#f6c445")}
{img("warli-door", 50, 225, 360, 790, "frame cream", "48% 50%", cap=("Warli Celebration", "Warli art on a door"))}
{img("dot-bottles", 430, 225, 314, 300, "frame cream", "50% 55%", cap=("Dot Mandala Bottles", "Bottle art"))}
<div class="motifs" style="left:430px;top:545px;width:314px">{mt}</div>
{folio(11, True)}'''))

# ---------------- 12. HOW TO ORDER ----------------
steps = [("Share your idea", "WhatsApp a photo, a reference, your wall size or just a feeling.", "#f26b5b"),
         ("Design &amp; quote", "We finalise the sketch, colours, size and price together.", "#ffd166"),
         ("Hand-painting", "Canvases are painted in the studio. Walls are painted on site.", "#2ec4b6"),
         ("Delivered with love", "Your artwork is ready to hang, gift or show off.", "#9b5de5")]
st = "".join(f'<div class="step" style="--c:{c}"><div class="sn">{i+1}</div><b>{t}</b><p>{d}</p></div>' for i, (t, d, c) in enumerate(steps))
also = "".join(f"<span>{t}</span>" for t in ["Switch Board Art", "Wooden Art", "Bottle Art", "Custom Gifts", "Home Décor", "Gift Portraits"])
pages.append(page("cream", bg(splatter(1201, 680, 1000, 140, 30, "#f26b5b", 4),
    blob(720, 1060, 200, 120, "#f26b5b", .5) + blob(40, 640, 120, 160, "#2ec4b6", .35)) + f'''
<div class="fig" style="left:0;top:0;width:794px;height:430px"><img src="img/chetna-painting.jpg" style="object-position:50% 40%"><div class="shade"></div>
 <div class="ontitle"><div class="kick" style="color:#ffd166">Behind the brush</div><h2>Made by hand, <em>made with heart</em></h2></div></div>
{head("07", "How to order", "From your idea to", "your wall", y=465, w=694)}
<div class="steps" style="left:50px;top:640px;width:694px">{st}</div>
<div class="also" style="left:50px;top:900px;width:694px"><div class="kick">Also made to order</div><div class="tags big">{also}</div>
<div class="allorders">✦ All types of orders accepted ✦</div></div>
{folio(12)}'''))

# ---------------- 13. END ----------------
thumbs = [("radha-krishna", -8), ("jungle-mural", 5), ("portrait", -4), ("warli-door", 6), ("street-lamp", -6), ("baby-krishna", 4)]
th = "".join(f'<div class="thumb" style="transform:rotate({r}deg)"><img src="img/{n}.jpg"></div>' for n, r in thumbs)
pages.append(page("dark end", bg(splatter(1301, 130, 150, 220, 60, "#f26b5b", 6) + splatter(1302, 700, 250, 200, 40, "#9b5de5", 5)
    + splatter(1303, 400, 1000, 300, 40, "#ffd166", 4),
    blob(110, 140, 280, 200, "#f26b5b", .85) + blob(730, 220, 230, 260, "#9b5de5", .8) + blob(60, 860, 200, 160, "#2ec4b6", .6)
    + blob(760, 820, 180, 150, "#ffd166", .6)) + f'''
<div class="end-title"><div class="kick" style="color:#ffd166">Let's create together</div><h1>Let's paint <em>your story</em></h1>
<p>Canvas, portrait, sketch, mural or folk art: tell me your idea and I'll bring it to life.</p></div>
<div class="end-qr">{qr("#ffffff", "#12101f", "#f26b5b")}<b>Scan to see more on Instagram</b></div>
<div class="end-contacts">
 <div>{i_phone("#ffd166")}<span>{PH1}</span></div>
 <div>{i_wa("#25d366")}<span>{PH2}</span></div>
 <div>{i_ig("#f15bb5")}<span>{HANDLE}</span></div>
 <div class="pill">✦ All types of orders accepted</div>
</div>
<div class="thumbs">{th}</div>
<div class="end-brand"><div class="pal">{palette_icon(60)}</div>Chetna <span>Art</span></div>
<div class="thanks">Thank you for looking through my work!</div>
'''))

CSS = (HERE / "catalog.css").read_text()
FONTS = (HERE / "fonts.css").read_text()
html = (f'<!DOCTYPE html><html><head><meta charset="utf-8"><title>Chetna Art: Portfolio &amp; Catalogue</title>'
        f'<style>{FONTS}</style><style>{CSS}</style></head><body>{DEFS}{"".join(pages)}</body></html>')
(HERE / "catalog.html").write_text(html)
print("pages:", len(pages))
