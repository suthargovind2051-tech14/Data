#!/usr/bin/env python3
"""Makes every logo picture of the phone and the watch app: python tools/logo/duet/icons.py <folder> (needs Pillow).
The folder holds what render.py draws (needs Blender's bpy):
  python render.py sunset 1296 40 4; python render.py sunset_cut 1296 40 4"""
import math, sys
from pathlib import Path
from PIL import Image, ImageDraw, ImageFont
from cut import cut
here = Path(__file__).resolve().parent; src = Path(sys.argv[1]); root = here.parents[2]
phone, watch = root / "vids/src/main/res", root / "wear/src/main/res"
def at(im, s): return im.resize((s, s), Image.LANCZOS)
def put(im, path, q=93): path.parent.mkdir(exist_ok=True); im.save(path, quality=q, method=6)
face = Image.open(src / "sunset.png").convert("RGB"); mark = cut(src, "sunset", 384)
for res, sizes in ((phone, dict(mdpi=108, hdpi=162, xhdpi=216, xxhdpi=324, xxxhdpi=432)), (watch, dict(hdpi=162, xhdpi=216, xxhdpi=324))):
    for dpi, s in sizes.items():
        put(at(face, s), res / f"mipmap-{dpi}/ic_launcher_fg.webp"); put(Image.new("RGB", (s, s), "#C4268A"), res / f"mipmap-{dpi}/ic_launcher_bg.webp")
    put(mark, res / "drawable-nodpi/brand_mark.webp")
b = Image.new("RGB", (1280, 720), (15, 15, 18)); s = 470
f = ImageFont.truetype(str(phone / "font/instrument_sans.ttf"), 250); f.set_variation_by_axes([700, 100])
x = round((1280 - s - 20 - f.getlength("Duet")) / 2); m = cut(src, "sunset", s)
b.paste(m, (x, 125), m); ImageDraw.Draw(b).text((x + s + 20, 360), "Duet", font=f, fill=(255, 255, 255), anchor="lm")
put(b, phone / "drawable-xxxhdpi/tv_banner.webp"); put(b.resize((640, 360), Image.LANCZOS), phone / "drawable-xhdpi/tv_banner.webp")
# In one colour, for the status bar and themed icons: the note, half a record, and play as a hole in it.
def shape(cx, cy, u):
    """[u]: how large; the shape is 20 high."""
    p = lambda a, b: f"{round(cx + a * u, 2)},{round(cy + b * u, 2)}"; n = lambda v: round(v * u, 2)
    t = math.radians(-20); hx, hy, rx, ry = -5.6, 7.7, 4.5, 3.3; dx, dy = rx * math.cos(t), rx * math.sin(t)
    note = f"M{p(-4.9, -9.6)} a{n(1.4)},{n(1.4)} 0 0 1 {n(1.4)},{n(-1.4)} h0 a{n(1.4)},{n(1.4)} 0 0 1 {n(1.4)},{n(1.4)} v{n(16.6)} h{n(-2.8)} z"
    head = f"M{p(hx - dx, hy - dy)} a{n(rx)},{n(ry)} -20 1 1 {n(2 * dx)},{n(2 * dy)} a{n(rx)},{n(ry)} -20 1 1 {n(-2 * dx)},{n(-2 * dy)} z"
    disc = f"M{p(-.9, -10.6)} a{n(9.4)},{n(9.4)} 0 0 1 0,{n(18.8)} z M{p(1.2, -5)} v{n(7.6)} l{n(5.4)},{n(-3.8)} z"
    return note, head, disc
def vector(path, size, word, u):
    c = size / 2; note, head, disc = shape(c, c, u)
    path.write_text(f'<?xml version="1.0" encoding="utf-8"?>\n<!-- {word} -->\n<vector xmlns:android="http://schemas.android.com/apk/res/android"\n    android:width="{size}dp" android:height="{size}dp"\n    android:viewportWidth="{size}" android:viewportHeight="{size}">\n'
        + "".join(f'    <path android:fillColor="#FFFFFF" android:pathData="{q}" />\n' for q in (note, head)) + f'    <path android:fillColor="#FFFFFF" android:fillType="evenOdd" android:pathData="{disc}" />\n</vector>\n')
for res in (phone, watch):
    vector(res / "drawable/ic_launcher_mono.xml", 108, "Themed (one-colour) launcher icon.", 2.0); vector(res / "drawable/ic_notification.xml", 24, "The logo in one colour, for the status bar.", .97)
