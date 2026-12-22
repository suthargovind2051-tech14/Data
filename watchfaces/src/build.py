"""Pack rendered layers into Watch Face Format resource APKs and web-preview assets.

usage: build.py RENDERS OUT [--apk] [face ...]     needs ANDROID_HOME for --apk
"""
import base64, io, json, os, re, shutil, subprocess, sys
from PIL import Image, ImageDraw, ImageFilter
import numpy as np
import faces as F
A = [a for a in sys.argv[1:] if not a.startswith('--')]; APK = '--apk' in sys.argv
R, OUT, ONLY = A[0], A[1], A[2:] or list(F.FACES)
HERE = os.path.dirname(os.path.abspath(__file__)); FONTS = os.path.join(HERE, '..', 'fonts')
FONT = {'saira': 'SairaXC-SemiBold.ttf', 'marcellus': 'Marcellus.ttf', 'chakra': 'ChakraPetch-BoldItalic.ttf'}

def aod(face):
    """Always-on plate: hairline markers only, a few percent of pixels lit."""
    n = 1350; im = Image.new('RGBA', (n, n)); d = ImageDraw.Draw(im); c = (150, 170, 196, 255) if face != 'sovereign' else (176, 176, 170, 255); s = n / 450
    P = lambda r, a: (n / 2 + r * s * np.sin(np.radians(a)), n / 2 - r * s * np.cos(np.radians(a)))
    if face != 'orrery':
        for h in range(12):
            for da in ((-3.2, 3.2) if h == 0 else (0,)): d.line([P(176 if h % 3 else 168, 30 * h + da), P(200, 30 * h + da)], fill=c, width=int((3 if h % 3 else 5) * s))
    if face == 'apex': d.ellipse([n / 2 - 66 * s, n / 2 + 24 * s, n / 2 + 66 * s, n / 2 + 156 * s], outline=(96, 110, 130, 255), width=int(1.5 * s))
    if face == 'chrono':
        for x, y in ((-90, 0), (90, 0), (0, 90)): d.ellipse([n / 2 + (x - 52) * s, n / 2 + (y - 52) * s, n / 2 + (x + 52) * s, n / 2 + (y + 52) * s], outline=(80, 92, 110, 255), width=int(1.2 * s))
    if face == 'orrery': d.ellipse([n / 2 - 196 * s, n / 2 - 196 * s, n / 2 + 196 * s, n / 2 + 196 * s], outline=(60, 72, 96, 255), width=int(1.2 * s))
    return im.resize((450, 450), Image.LANCZOS)

def load(face, name):
    d = 'heroes' if face in F.HEROES else face
    if name == 'aod': return aod(face)
    if name == 'datewheel':
        im = Image.new('RGBA', (450, 450)); ImageDraw.Draw(im).rounded_rectangle([344, 209, 381, 241], 2, fill=(244, 242, 236, 255)); return im
    sh = name.endswith('_sh'); im = Image.open(f'{R}/{d}/{name[:-3] if sh else name}.png').convert('RGBA')
    if sh:
        big = Image.new('RGBA', (im.width + 16, im.height + 16)); big.paste(im, (8, 8)); a = big.getchannel('A').filter(ImageFilter.GaussianBlur(2.6)).point(lambda v: int(v * .55))
        im = Image.new('RGBA', big.size); im.putalpha(a)
    return im

class Meta(dict):
    """Lazily crops each sprite to its ink while remembering where its original centre was."""
    def __init__(s, face, res): s.face, s.res = face, res
    def __missing__(s, name):
        im = load(s.face, name); w, h = im.size; bb = im.getchannel('A').point(lambda v: 255 if v > 2 else 0).getbbox() or (0, 0, w, h)
        x0, y0, x1, y1 = min(bb[0], w // 2), min(bb[1], h // 2), max(bb[2], w // 2 + 1), max(bb[3], h // 2 + 1); im = im.crop((x0, y0, x1, y1))
        im.save(f'{s.res}/{name}.webp', lossless=False, quality=94, alpha_quality=100, method=5)
        s[name] = (x1 - x0, y1 - y0, round((w / 2 - x0) / (x1 - x0), 5), round((h / 2 - y0) / (y1 - y0), 5)); return s[name]

ANIM = {'earth': ('orrery', 'earth_', 96), 'moon': ('orrery', 'moon_', 80)}
def animation(face, name, res):
    d, pre, ms = ANIM.get(name) or ('heroes', name + '_', 125)
    fs = sorted(f for f in os.listdir(f'{R}/{d}') if re.fullmatch(re.escape(pre) + r'\d\d\.png', f)); ims = [Image.open(f'{R}/{d}/{f}').convert('RGBA') for f in fs]
    ims[0].save(f'{res}/{name}.webp', save_all=True, append_images=ims[1:], duration=ms, loop=0, quality=86, method=4)
    ims[0].save(f'{res}/{name}_still.webp', quality=92)
    s = min(ims[0].width, 420); st = Image.new('RGBA', (s * len(ims), s)); [st.paste(i.resize((s, s), Image.LANCZOS), (s * k, 0)) for k, i in enumerate(ims)]
    os.makedirs(f'{OUT}/strips', exist_ok=True); st.save(f'{OUT}/strips/{name}_strip.webp', quality=84)

def thumb(face, cid, o, res):
    """Settings icon: the part itself, or a colour chip."""
    cand = {'accent': 'accent_{}' if face == 'apex' else 'sec_{}', 'bridge': 'bridge_{}', 'hands': 'min_{}', 'markers': 'marker_{}', 'metal': 'arms_{}' if face == 'orrery' else 'metal_{}', 'stones': 'stone_{}', 'subdials': 'sub_{}', 'right': 'func_{}', 'bottom': 'func_{}',
            'dial': 'plate_{}' if face == 'orrery' else 'dial_{}', 'bezel': 'flange_{}' if face == 'apex' else 'bezel_{}', 'energy': 'core_{}', 'bg': 'bg_{}', 'frame': 'frame_{}', 'sky': 'sky_{}',
            'look': {'solstice': 'cloak_{}_still'}.get(face, face + '_{}')}.get(cid)
    if not cand: return None
    p = f'{res}/{cand.format(o)}.webp'
    if not os.path.exists(p): F.META[cand.format(o)]             # not used by the scene itself
    im = Image.open(p).convert('RGBA'); im = im.crop(im.getchannel('A').getbbox()); 
    if cid == 'accent': im = Image.new('RGBA', (80, 80)); src = np.asarray(Image.open(p).convert('RGBA')); c = np.median(src[src[..., 3] > 250][:, :3], 0).astype(int); ImageDraw.Draw(im).ellipse([4, 4, 76, 76], fill=tuple(int(v) for v in c) + (255,))
    m = max(im.size); sq = Image.new('RGBA', (m, m)); sq.paste(im, ((m - im.width) // 2, (m - im.height) // 2)); bg = Image.new('RGBA', (72, 72)); 
    if cid in ('right', 'bottom', 'hands'): ImageDraw.Draw(bg).ellipse([0, 0, 71, 71], fill=(24, 28, 36, 255))
    bg.alpha_composite(sq.resize((72, 72), Image.LANCZOS)); n = f'ic_{cid}_{o}' if cid != 'look' else f'ic_{face}_{o}'; bg.save(f'{res}/{n}.webp', quality=88); return n

def chip(cid, res):
    """Icon for a setting that has no part of its own to show."""
    im = Image.new('RGBA', (288, 288)); d = ImageDraw.Draw(im); d.ellipse([4, 4, 283, 283], fill=(24, 28, 36, 255), outline=(91, 110, 132, 255), width=14)
    d.line([144, 170, 144, 60], fill=(242, 244, 247, 255), width=14); d.line([144, 144, 208, 190], fill=(255, 106, 26, 255), width=14); d.ellipse([128, 128, 160, 160], fill=(242, 244, 247, 255))
    im.resize((72, 72), Image.LANCZOS).save(f'{res}/ic_{cid}.webp', quality=88); return f'ic_{cid}'

def xml(face):
    title, fn = F.FACES[face]; root = f'{OUT}/{face}'; shutil.rmtree(root, ignore_errors=True); res = f'{root}/res/drawable-nodpi'
    for d in ('drawable-nodpi', 'raw', 'values', 'xml', 'font'): os.makedirs(f'{root}/res/{d}')
    F.META = Meta(face, res); F._n = 0; scene, cfg = fn()
    for a in sorted(set(re.findall(r'<AnimatedImage resource="(\w+)"', scene))): animation(face, a, res)
    strs = {'app_name': title}; cx = ''
    for cid, label, opts in cfg:
        strs['c_' + cid] = label
        if opts is bool: cx += F.el('BooleanConfiguration', id=cid, displayName='c_' + cid, icon=chip(cid, res), defaultValue='TRUE'); continue
        os_ = ''; first = None
        for o in opts:
            strs['o_' + o] = F.nice(o); ic = thumb(face, cid, o, res); first = first or ic; os_ += F.el('ListOption', id=o, displayName='o_' + o, icon=ic)
        cx += F.el('ListConfiguration', os_, id=cid, displayName='c_' + cid, icon=first or chip(cid, res), defaultValue=opts[0])
    for s in re.findall(r'displayName="([A-Z][^"]+)"', scene): strs['s_' + re.sub(r'\W', '_', s.lower())] = s
    scene = re.sub(r'displayName="([A-Z][^"]+)"', lambda m: 'displayName="s_' + re.sub(r'\W', '_', m[1].lower()) + '"', scene)
    head = '<?xml version="1.0" encoding="utf-8"?>\n'
    doc = head + F.el('WatchFace', F.el('Metadata', key='CLOCK_TYPE', value='ANALOG'), F.el('Metadata', key='PREVIEW_TIME', value='10:08:32'), F.el('UserConfigurations', cx), F.el('Scene', scene, backgroundColor='#FF000000'), width=450, height=450, clipShape='CIRCLE')
    open(f'{root}/res/raw/watchface.xml', 'w').write(doc)
    open(f'{root}/res/values/strings.xml', 'w').write(head + '<resources>' + ''.join(f'<string name="{k}">{v}</string>' for k, v in strs.items()) + '</resources>')
    open(f'{root}/res/xml/watch_face_info.xml', 'w').write(head + '<WatchFaceInfo><Preview value="@drawable/preview"/><Category value="CATEGORY_EMPTY"/><AvailableInRetail value="true"/><MultipleInstancesAllowed value="true"/><Editable value="true"/></WatchFaceInfo>')
    for k in set(re.findall(r'family="(\w+)"', scene)): shutil.copy(f'{FONTS}/{FONT[k]}', f'{root}/res/font/{k}.ttf')
    open(f'{root}/AndroidManifest.xml', 'w').write(head + f'''<manifest xmlns:android="http://schemas.android.com/apk/res/android" package="app.atelier.face.{face}" android:versionCode="1" android:versionName="1.0">
  <uses-sdk android:minSdkVersion="33" android:targetSdkVersion="34"/>
  <uses-feature android:name="android.hardware.type.watch"/>
  <application android:label="@string/app_name" android:icon="@drawable/preview" android:hasCode="false">
    <meta-data android:name="com.google.android.wearable.standalone" android:value="true"/>
    <property android:name="com.google.wear.watchface.format.version" android:value="1"/>
  </application>
</manifest>''')
    pv = f'{HERE}/../previews/{face}.png'
    (Image.open(pv).convert('RGBA').resize((450, 450), Image.LANCZOS) if os.path.exists(pv) else Image.new('RGBA', (450, 450), (0, 0, 0, 255))).save(f'{res}/preview.png')
    used = set(re.findall(r'resource="(\w+)"', doc)); miss = [u for u in used if not os.path.exists(f'{res}/{u}.webp')]; assert not miss, miss
    mb = sum(np.prod(Image.open(f'{res}/{u}.webp').size) * 4 * getattr(Image.open(f'{res}/{u}.webp'), 'n_frames', 1) for u in used) / 1e6
    print(f'{face}: {len(used)} sprites, {len(doc) // 1024} KB xml, all variants decoded {mb:.0f} MB', flush=True); return root

def apk(root, face):
    sdk = os.environ['ANDROID_HOME']; bt = f'{sdk}/build-tools/' + sorted(os.listdir(f'{sdk}/build-tools'))[-1]; run = lambda *a: subprocess.run(a, check=True, stdout=subprocess.DEVNULL)
    dst = f'{HERE}/../dist'; os.makedirs(dst, exist_ok=True); ks = os.environ.get('KEYSTORE', f'{HERE}/../atelier.jks')
    if not os.path.exists(ks): run('keytool', '-genkeypair', '-keystore', ks, '-alias', 'a', '-keyalg', 'RSA', '-keysize', '2048', '-validity', '10000', '-storepass', 'atelier', '-keypass', 'atelier', '-dname', 'CN=Atelier Faces')
    run(f'{bt}/aapt2', 'compile', '--dir', f'{root}/res', '-o', f'{root}/c.zip')
    run(f'{bt}/aapt2', 'link', '-o', f'{root}/u.apk', '-I', f'{sdk}/platforms/android-34/android.jar', '--manifest', f'{root}/AndroidManifest.xml', f'{root}/c.zip')
    run(f'{bt}/zipalign', '-f', '4', f'{root}/u.apk', f'{root}/a.apk'); run(f'{bt}/apksigner', 'sign', '--ks', ks, '--ks-pass', 'pass:atelier', '--out', f'{dst}/{face}.apk', f'{root}/a.apk')
    if os.path.exists(f'{dst}/{face}.apk.idsig'): os.remove(f'{dst}/{face}.apk.idsig')
    print(f'{face}.apk {os.path.getsize(f"{dst}/{face}.apk") / 1e6:.1f} MB', flush=True)

def web(roots):
    """Preview site data: the untouched XML in faces.json, and sprites packed one JSON per face (heroes also share one)."""
    W = f'{OUT}/web'; shutil.rmtree(W, ignore_errors=True); os.makedirs(W); rows = []; use = {}
    b64 = lambda f: base64.b64encode(open(f, 'rb').read()).decode()
    for face, root in roots.items():
        doc = open(f'{root}/res/raw/watchface.xml').read(); an = set(re.findall(r'<AnimatedImage resource="(\w+)"', doc))
        use[face] = {u: f'{root}/res/drawable-nodpi/{u}.webp' for u in set(re.findall(r'(?:resource|icon)="(\w+)"', doc)) - an} | {f'{u}_strip': f'{OUT}/strips/{u}_strip.webp' for u in an}
    hs = [use[f] for f in roots if f in F.HEROES]; shared = {u: f for h in hs for u, f in h.items() if sum(u in x for x in hs) > 1}
    def pack(name, d): open(f'{W}/{name}.json', 'w').write('[\n' + ',\n'.join(json.dumps({'name': u, 'webp': b64(f)}) for u, f in sorted(d.items())) + '\n]')
    if shared: pack('heroes', shared)
    for face, root in roots.items():
        hero = face in F.HEROES; pack(face, {u: f for u, f in use[face].items() if not (hero and u in shared)})
        st = dict(re.findall(r'<string name="(\w+)">([^<]*)<', open(f'{root}/res/values/strings.xml').read())); pv = f'{HERE}/../previews/{face}.png'; buf = io.BytesIO()
        if os.path.exists(pv): Image.open(pv).resize((184, 184), Image.LANCZOS).save(buf, 'WEBP', quality=88)
        rows.append(json.dumps({'id': face, 'packs': [face] + ['heroes'] * (hero and bool(shared)), 'title': F.FACES[face][0], 'preview': base64.b64encode(buf.getvalue()).decode(), 'strings': st, 'xml': open(f'{root}/res/raw/watchface.xml').read()}))
    open(f'{W}/faces.json', 'w').write('[\n' + ',\n'.join(rows) + '\n]')
    for k, v in FONT.items(): shutil.copy(f'{FONTS}/{v}', f'{W}/{k}.ttf')
    for f in ('index.html', 'player.js'): shutil.copy(f'{HERE}/../web/{f}', f'{W}/{f}')
    print('web files', len(os.listdir(W)), 'MB', round(sum(os.path.getsize(f'{W}/{x}') for x in os.listdir(W)) / 1e6, 1))

def one(f):
    r = xml(f)
    if APK: apk(r, f)
    return f, r

if __name__ == '__main__':
    from multiprocessing import Pool
    with Pool(4) as p: roots = dict(p.map(one, ONLY, chunksize=1))
    if '--web' in sys.argv: web(roots)
