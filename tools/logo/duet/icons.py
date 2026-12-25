#!/usr/bin/env python3
"""Makes every logo picture of the app: python tools/logo/duet/icons.py <folder with the renders> (needs Pillow).
The folder holds, for each of two, layers, twins and dawn, what render.py draws, for example
  python render.py two 1296 110 4; python render.py two_cut 900 72 4; python render.py two_mask 900 40 4"""
import sys
from pathlib import Path
from PIL import Image, ImageDraw, ImageFont
from cut import cut
here = Path(__file__).resolve().parent; src = Path(sys.argv[1]); res = here.parents[2] / "vids/src/main/res"
def at(im, s): return im.resize((s, s), Image.LANCZOS)
def put(im, path, q=93): path.parent.mkdir(exist_ok=True); im.save(path, quality=q, method=6)
# The one-colour icon of each: two parts, a D in a D, two over each other, one D.
D = "M{x},{y} h{a} a{r},{r} 0 0 1 0,{h} h-{a} a{c},{c} 0 0 1 -{c},-{c} v-{v} a{c},{c} 0 0 1 {c},-{c} z"
def d(x, y, w, h, c): return D.format(x=round(x + c, 2), y=y, a=round(w - h / 2 - c, 2), r=h / 2, h=h, c=c, v=h - 2 * c)
MONO = dict(layers=[(d(34, 33, 40, 42, 6), .4), (d(41, 40, 27, 28, 4), .6), (d(48, 46.5, 15, 15, 2.5), 1)], twins=[(d(32, 36, 30, 34, 5), .6), (d(46, 40, 30, 34, 5), .75)], dawn=[(d(35, 33, 38, 42, 6), 1)])
for n in ("two", "layers", "twins", "dawn"):
    face = Image.open(src / f"{n}.png").convert("RGB"); tail = "" if n == "two" else "_" + n
    edge = "#%02X%02X%02X" % face.getpixel((8, face.height // 2))
    if n == "two":
        for dpi, s in dict(mdpi=108, hdpi=162, xhdpi=216, xxhdpi=324, xxxhdpi=432).items():
            put(at(face, s), res / f"mipmap-{dpi}/ic_launcher_fg.webp"); put(Image.new("RGB", (s, s), edge), res / f"mipmap-{dpi}/ic_launcher_bg.webp")
    else:
        put(at(face, 432), res / f"mipmap-xxxhdpi/ic_launcher{tail}_fg.webp")
        (res / f"drawable/ic_launcher{tail}_bg.xml").write_text(f'<?xml version="1.0" encoding="utf-8"?>\n<shape xmlns:android="http://schemas.android.com/apk/res/android"><solid android:color="{edge}" /></shape>\n')
        (res / f"mipmap-anydpi-v26/ic_launcher{tail}.xml").write_text(f'''<?xml version="1.0" encoding="utf-8"?>
<adaptive-icon xmlns:android="http://schemas.android.com/apk/res/android">
    <background android:drawable="@drawable/ic_launcher{tail}_bg" />
    <foreground android:drawable="@mipmap/ic_launcher{tail}_fg" />
    <monochrome android:drawable="@drawable/ic_launcher{tail}_mono" />
</adaptive-icon>
''')
        paths = "".join(f'    <path android:fillColor="#FFFFFF" android:fillAlpha="{a}" android:pathData="{p}" />\n' for p, a in MONO[n])
        (res / f"drawable/ic_launcher{tail}_mono.xml").write_text(f'<?xml version="1.0" encoding="utf-8"?>\n<!-- Themed (one-colour) launcher icon. -->\n<vector xmlns:android="http://schemas.android.com/apk/res/android"\n    android:width="108dp" android:height="108dp"\n    android:viewportWidth="108" android:viewportHeight="108">\n{paths}</vector>\n')
    put(cut(src, n, 384), res / f"drawable-nodpi/brand_mark{tail}.webp")
    b = Image.new("RGB", (1280, 720), (15, 15, 18)); s = 470
    f = ImageFont.truetype(str(res / "font/instrument_sans.ttf"), 250); f.set_variation_by_axes([700, 100])
    w = f.getlength("Duet"); x = round((1280 - s - 20 - w) / 2); m = cut(src, n, s)
    b.paste(m, (x, 125), m); ImageDraw.Draw(b).text((x + s + 20, 360), "Duet", font=f, fill=(255, 255, 255), anchor="lm")
    put(b, res / f"drawable-xxxhdpi/tv_banner{tail}.webp"); put(b.resize((640, 360), Image.LANCZOS), res / f"drawable-xhdpi/tv_banner{tail}.webp")
