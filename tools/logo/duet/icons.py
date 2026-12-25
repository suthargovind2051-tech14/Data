#!/usr/bin/env python3
"""Cuts the launcher icons, the mark and the TV banner out of mark.png: python tools/logo/duet/icons.py (needs Pillow).
mark.png is the whole 108dp launcher canvas, drawn with `python render.py mark 1296 110 4`."""
from pathlib import Path
from PIL import Image, ImageDraw, ImageFont
here = Path(__file__).parent; root = here.parents[2]; res = root / "vids/src/main/res"
mark = Image.open(here / "mark.png").convert("RGB")
def at(im, s): return im.resize((s, s), Image.LANCZOS)
for d, s in dict(mdpi=108, hdpi=162, xhdpi=216, xxhdpi=324, xxxhdpi=432).items():
    at(mark, s).save(res / f"mipmap-{d}/ic_launcher_fg.png", optimize=True)
    # Under the picture, for launchers that move the two: the colour of its edge.
    Image.new("RGB", (s, s), mark.getpixel((8, mark.height // 2))).save(res / f"mipmap-{d}/ic_launcher_bg.png", optimize=True)
e = mark.width * 17 // 108
face = mark.crop((e, e, mark.width - e, mark.height - e))
at(face, 384).save(res / "drawable-nodpi/brand_mark.png", optimize=True)
def rounded(s):
    k = Image.new("L", (4 * s, 4 * s)); ImageDraw.Draw(k).rounded_rectangle((0, 0, 4 * s, 4 * s), 4 * s * .235, fill=255)
    return at(face, s), k.resize((s, s), Image.LANCZOS)
for d, k in (("xhdpi", 1), ("xxxhdpi", 2)):
    b = Image.new("RGB", (640 * k, 360 * k), (15, 15, 18)); s = 190 * k
    f = ImageFont.truetype(str(res / "font/instrument_sans.ttf"), 120 * k); f.set_variation_by_axes([700, 100])
    w = f.getlength("Duet"); x = round((640 * k - s - 34 * k - w) / 2)
    im, m = rounded(s); b.paste(im, (x, 85 * k), m)
    ImageDraw.Draw(b).text((x + s + 34 * k, 180 * k), "Duet", font=f, fill=(255, 255, 255), anchor="lm")
    b.save(res / f"drawable-{d}/tv_banner.png", optimize=True)
