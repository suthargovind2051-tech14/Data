#!/usr/bin/env python3
"""Makes the fonts, icons and sounds that are bundled in the app.

  python3 tools/make_assets.py <Archivo[wdth,wght].ttf>

Needs: fonttools, numpy, and ffmpeg. Every sound here is made from scratch by this script.
"""
import math, pathlib, subprocess, sys, tempfile, wave
import numpy as np
from fontTools import subset
from fontTools.ttLib import TTFont
from fontTools.varLib import instancer

RES = pathlib.Path(__file__).resolve().parent.parent / 'app/src/main/res'
for d in ('font', 'raw', 'drawable', 'mipmap-anydpi-v26', 'mipmap-anydpi-v33'):
    (RES / d).mkdir(parents=True, exist_ok=True)

# ---------- fonts: four cuts of Archivo, with Latin letters, ₹ and equal-width figures ----------
def fonts(src):
    chars = [*range(0x20, 0x7F), *range(0xA0, 0x180), 0x20B9, *range(0x2010, 0x2027), 0x2030, 0x2039, 0x203A, 0x20AC, 0x2122, 0x2190, 0x2191, 0x2192, 0x2193, 0x2212, 0x00D7]
    for name, wght, wdth in (('archivo_regular', 400, 100), ('archivo_medium', 500, 100), ('archivo_bold', 700, 100), ('archivo_wide', 800, 112)):
        f = instancer.instantiateVariableFont(TTFont(src), {'wght': wght, 'wdth': wdth})
        o = subset.Options(); o.layout_features = ['kern', 'liga', 'mark', 'mkmk', 'ccmp', 'locl', 'tnum', 'lnum']; o.name_IDs = ['*']; o.notdef_outline = True
        s = subset.Subsetter(o); s.populate(unicodes=chars); s.subset(f)
        assert 0x20B9 in f.getBestCmap()
        f.save(RES / f'font/{name}.ttf')

# ---------- icon ----------
CORNERS = ['M32,42v-6a4,4 0 0 1 4,-4h6', 'M66,32h6a4,4 0 0 1 4,4v6', 'M76,66v6a4,4 0 0 1 -4,4h-6', 'M42,76h-6a4,4 0 0 1 -4,-4v-6']
def seam():
    """The seam and its stitches, already cut to the edge of the ball."""
    out = [('M54,37.6V70.4', 2.4)]
    for x in (49, 59):
        half, y, d = math.sqrt(17 ** 2 - 5 ** 2) - 0.6, 40.0, ''
        while y < 68:
            a, b = max(y, 54 - half), min(y + 2.2, 54 + half)
            if b > a: d += f'M{x},{a:.2f}V{b:.2f}'
            y += 5.8
        out.append((d, 2.0))
    return out
HEAD = '<?xml version="1.0" encoding="utf-8"?>\n<vector xmlns:android="http://schemas.android.com/apk/res/android" xmlns:aapt="http://schemas.android.com/aapt"\n    android:width="{w}dp" android:height="{w}dp" android:viewportWidth="{v}" android:viewportHeight="{v}">\n'
def path(d, w, c='#FFFFFFFF'): return f'  <path android:pathData="{d}" android:strokeColor="{c}" android:strokeWidth="{w}" android:strokeLineCap="round" android:strokeLineJoin="round"/>\n'
CIRCLE = 'M54,37a17,17 0 1 1 0,34a17,17 0 1 1 0,-34z'
def icons():
    bg = HEAD.format(w=108, v=108) + '''  <path android:pathData="M0,0h108v108h-108z">
    <aapt:attr name="android:fillColor"><gradient android:type="linear" android:startX="0" android:startY="0" android:endX="108" android:endY="108" android:startColor="#FF3B62FF" android:endColor="#FF132A9E"/></aapt:attr>
  </path>\n</vector>\n'''
    ball = f'''  <path android:pathData="{CIRCLE}">
    <aapt:attr name="android:fillColor"><gradient android:type="radial" android:centerX="49.2" android:centerY="47.2" android:gradientRadius="27.2">
      <item android:offset="0" android:color="#FFFFA861"/><item android:offset="0.55" android:color="#FFF26A1B"/><item android:offset="1" android:color="#FFC2410C"/>
    </gradient></aapt:attr>
  </path>\n'''
    turn = '  <group android:rotation="32" android:pivotX="54" android:pivotY="54">\n'
    stitches = ''.join(path(d, w) for d, w in seam())
    fg = HEAD.format(w=108, v=108) + ''.join(path(d, 4.5) for d in CORNERS) + turn + ball + stitches + '  </group>\n</vector>\n'
    mono = HEAD.format(w=108, v=108) + ''.join(path(d, 4.5) for d in CORNERS) + turn + path('M54,38.5a15.5,15.5 0 1 1 0,31a15.5,15.5 0 1 1 0,-31z', 3) + path('M54,40V68', 2.4) + '  </group>\n</vector>\n'
    note = HEAD.format(w=24, v=24) + '  <group android:rotation="32" android:pivotX="12" android:pivotY="12">\n' + path('M12,3a9,9 0 1 1 0,18a9,9 0 1 1 0,-18z', 2) + path('M12,4V20', 1.6) + path('M8.6,7.2v1.4M8.6,11.3v1.4M8.6,15.4v1.4M15.4,7.2v1.4M15.4,11.3v1.4M15.4,15.4v1.4', 1.4) + '  </group>\n</vector>\n'
    for n, x in (('ic_launcher_background', bg), ('ic_launcher_foreground', fg), ('ic_launcher_monochrome', mono), ('ic_notification', note)):
        (RES / f'drawable/{n}.xml').write_text(x)
    a = '<?xml version="1.0" encoding="utf-8"?>\n<adaptive-icon xmlns:android="http://schemas.android.com/apk/res/android">\n  <background android:drawable="@drawable/ic_launcher_background"/>\n  <foreground android:drawable="@drawable/ic_launcher_foreground"/>\n{m}</adaptive-icon>\n'
    (RES / 'mipmap-anydpi-v26/ic_launcher.xml').write_text(a.format(m=''))
    (RES / 'mipmap-anydpi-v33/ic_launcher.xml').write_text(a.format(m='  <monochrome android:drawable="@drawable/ic_launcher_monochrome"/>\n'))

# ---------- sounds: short and quiet ----------
SR = 44100
rng = np.random.default_rng(11)
def t(s): return np.arange(int(SR * s)) / SR
def tone(f, s, decay, harm=((1, 1),)): x = t(s); return sum(a * np.sin(2 * np.pi * f * h * x) for h, a in harm) * np.exp(-x * decay)
def noise(s, decay, lo, hi):
    n = int(SR * s); spec = np.fft.rfft(rng.standard_normal(n)); f = np.fft.rfftfreq(n, 1 / SR)
    spec *= np.exp(-((np.log(np.maximum(f, 1)) - math.log(math.sqrt(lo * hi))) / (math.log(hi / lo) / 2)) ** 2)
    y = np.fft.irfft(spec, n); return y / np.abs(y).max() * np.exp(-t(s)[:n] * decay)
def mix(s, *parts):
    out = np.zeros(int(SR * s))
    for at, p in parts:
        i = int(at * SR); p = p[:len(out) - i]; out[i:i + len(p)] += p
    return out
def save(name, y, level=0.42):
    y = y / np.abs(y).max() * level
    k = int(SR * .012); y[-k:] *= np.linspace(1, 0, k); y[:40] *= np.linspace(0, 1, 40)
    with tempfile.NamedTemporaryFile(suffix='.wav') as f:
        w = wave.open(f.name, 'wb'); w.setnchannels(1); w.setsampwidth(2); w.setframerate(SR); w.writeframes((y * 32767).astype('<i2').tobytes()); w.close()
        subprocess.run(['ffmpeg', '-y', '-loglevel', 'error', '-i', f.name, '-c:a', 'libvorbis', '-q:a', '4', str(RES / f'raw/{name}.ogg')], check=True)
def sounds():
    save('bat', mix(.22, (0, noise(.03, 160, 900, 5000) * .9), (0, tone(420, .22, 38, ((1, 1), (2.3, .5), (3.9, .2)))), (0, tone(165, .22, 26) * .7)), .5)
    save('stumps', mix(.32, (0, tone(980, .2, 42, ((1, 1), (1.51, .6)))), (0, noise(.02, 200, 1500, 6000) * .5), (.09, tone(1240, .15, 48, ((1, .7), (1.6, .4)))), (.16, tone(830, .14, 44) * .5)), .36)
    save('friends', mix(.6, (0, tone(659.25, .5, 9, ((1, 1), (2, .25), (3, .08)))), (.14, tone(987.77, .46, 8, ((1, 1), (2, .25), (3, .08))))), .34)
    x = t(.4); save('whoosh', noise(.4, 0, 500, 2600) * np.sin(np.pi * x / .4) ** 2, .22)
    save('coin', mix(.34, (0, tone(1975.5, .1, 30, ((1, 1), (2, .3)))), (.05, tone(2637, .29, 14, ((1, 1), (2, .3))))), .26)
    save('stamp', mix(.26, (0, tone(95, .26, 22, ((1, 1), (2, .5)))), (0, noise(.05, 90, 200, 1800) * .7)), .55)
    s = .69; x = t(s); crowd = sum(noise(s, 0, lo, hi) * a for lo, hi, a in ((400, 1100, 1), (900, 2400, .7), (2400, 5000, .25)))
    save('cheer', crowd * np.minimum(x / .12, 1) * np.exp(-np.maximum(x - .22, 0) * 4.5) * (1 + .22 * np.sin(2 * np.pi * 7 * x)) + mix(s, (.02, tone(784, .5, 7) * .3), (.12, tone(988, .5, 7) * .3), (.22, tone(1175, .45, 7) * .3)), .34)

if __name__ == '__main__':
    fonts(sys.argv[1]); icons(); sounds()
