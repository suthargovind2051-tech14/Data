"""Four original heroes. Openings (eyes, visors, cracks) are real holes, so live energy layers move behind them."""
from kit import *
from scipy.ndimage import gaussian_filter as gf, zoom, map_coordinates
OUT = sys.argv[1]; ONLY = sys.argv[2].split(',') if len(sys.argv) > 2 else None
want = lambda k: ONLY is None or k in ONLY
ENERGY = {'cyan': '#19d3ff', 'orange': '#ff7a12', 'magenta': '#ff2fa8', 'lime': '#8dff2a', 'gold': '#ffc83a', 'violet': '#9a5bff'}
V1 = bool(os.environ.get('V'))                 # draft: first colourway only
pick = lambda d: dict(list(d.items())[:1]) if V1 else d
rgb = lambda h: np.array([int(h[i:i + 2], 16) for i in (1, 3, 5)], float)

VIEW = {'ronin': (4.86, (0, .06)), 'kitsu': (5.05, (0, -.12)), 'basalt': (5.15, (0, -.20))}
# ------------------------------------------------------------ painted light
def fbm(n, seed, base=4, octs=6, gain=.55):
    g = np.random.default_rng(seed); o = np.zeros((n, n))
    for i in range(octs):
        k = base * 2 ** i + 3; o += zoom(g.standard_normal((k, k)), n / k, order=3, mode='nearest', grid_mode=True)[:n, :n] * gain ** i
    return (o - o.min()) / np.ptp(o)
def grid(n=900):
    y, x = np.mgrid[0:n, 0:n] / (n / 4.5) - 2.25; return x, -y, np.hypot(x, y), np.arctan2(x, -y)
def save(rgb_, a, name, px=450):
    im = Image.fromarray(np.dstack([rgb_.clip(0, 255), (a * 255).clip(0, 255)]).astype(np.uint8), 'RGBA'); down(im, px).save(f'{OUT}/{name}.png')
def glow(mask, color, name, px=450, core=1.0):
    """White-hot core falling off to the energy colour."""
    m = mask.clip(0, 1); c = rgb(color)[None, None]; w = (m ** 3 * core)[..., None]
    save(c * (1 - w) + 255 * w, m, name, px)

def plasma():
    """Turbulent energy disc: spun slowly behind eyes, visors and cracks."""
    n = 900; x, y, r, th = grid(n); a, b = fbm(n, 11, 5), fbm(n, 12, 5)
    yy, xx = np.mgrid[0:n, 0:n]; w = map_coordinates(fbm(n, 13, 6), [yy + 160 * (a - .5), xx + 160 * (b - .5)], order=1, mode='reflect')
    v = np.clip((1 - np.abs(w - .5) * 6), 0, 1) ** 1.5 * .75 + .30 * a
    for k, c in ENERGY.items():
        col = rgb(c); t = v[..., None]; im = col * (.40 + .75 * t) + 255 * (t ** 3) * .75
        save(im, np.clip((1.22 - r) / .16, 0, 1), f'core_{k}')

def poly_glow(polys, view, blur, gain=1.5, cap=.75, scale=1.03, fill=0):
    """Blurred light spilling from openings, drawn in the same camera window as the sculpt."""
    from PIL import ImageDraw
    n = 900; S, (cx, cy) = VIEW[view]; K = n / S; im = Image.new('L', (n, n)); d = ImageDraw.Draw(im)
    for g in polys: d.polygon([(n / 2 + (a * scale - cx) * K, n / 2 - (b * scale - cy) * K) for a, b in g], fill=255)
    e = np.asarray(im) / 255.; return np.maximum(np.clip(gf(e, blur) * gain, 0, cap), e * fill)

def glows():
    n = 900; x, y, r, th = grid(n)
    mirror = lambda pts: [pts, [(-a, b) for a, b in pts]]
    slit = [[(-1.0, .26), (-.46, .06), (0, -.02), (.46, .06), (1.0, .26), (1.0, .08), (.30, -.18), (0, -.22), (-.30, -.18), (-1.0, .08)]]
    fox = mirror([(.20, -.06), (.56, -.10), (.84, .34), (.48, .28)])
    a, b = poly_glow(slit, 'ronin', 14, 1.3, .60), poly_glow(fox, 'kitsu', 15, 1.6, .70)
    sc = np.maximum(np.exp(-(x / .13) ** 2 - (y / .42) ** 2), .55 * np.exp(-(x / .38) ** 2 - (y / .30) ** 2))
    for k, c in ENERGY.items(): glow(a, c, f'slit_{k}', core=.3); glow(b, c, f'foxglow_{k}', core=.3); glow(sc, c, f'scan_{k}', core=1.3)
    save(np.zeros((n, n, 3)), .72 * np.exp(-(x / 1.15) ** 4 - ((y + 1.42) / .42) ** 4) * (r < 2.06), 'scrim')

def backdrops():
    n = 900; x, y, r, th = grid(n); a, b = fbm(n, 21), fbm(n, 22)
    vig = np.clip(1.12 - (r / 2.25) ** 2.2, 0, 1)
    hexa = np.zeros((n, n)); s = .20
    for (ox, oy) in ((0, 0), (s * 1.5, s * .866)):
        u = (x - ox + s * 1.5) % (s * 3) - s * 1.5; v = (y - oy + s * .866) % (s * 1.732) - s * .866
        d = np.maximum(np.abs(v) / .866, np.abs(u) + np.abs(v) / 1.732); hexa = np.maximum(hexa, np.where(d < s, d / s, 0))
    line = np.clip((hexa - .90) / .08, 0, 1)
    for k, (lo, hi) in {'slate': ('#0a1422', '#3f6596'), 'carbon': ('#060608', '#3a3c42'), 'crimson': ('#140306', '#8a1020'), 'royal': ('#0c0520', '#4a2a9c'), 'jade': ('#03140f', '#0f6b50')}.items():
        f = np.clip(np.exp(-(r / 1.45) ** 2) * (.55 + .8 * a), 0, 1)[..., None]
        base = rgb(lo) * (1 - f) + rgb(hi) * f
        ray = (np.clip(np.cos(th * 18), 0, 1) ** 6 * np.clip((r - .8) / 1.4, 0, 1) * .22)[..., None]
        save((base * (1 + .7 * line[..., None] * np.clip(b * 2 - .5, 0, 1)[..., None]) + rgb(hi) * ray) * (.25 + .75 * vig[..., None]), np.ones((n, n)), f'bg_{k}')

def particles():
    n = 900; x, y, r, th = grid(n); rs = np.random.default_rng(4)
    for i in (1, 2):
        m = np.zeros((n, n)); p = rs.uniform(0, n, (70, 2)).astype(int)
        for (py, px), s in zip(p, rs.choice([1.2, 2, 3.2], 70)):
            yy, xx = np.ogrid[-12:13, -12:13]; k = np.exp(-(xx ** 2 + yy ** 2) / (2 * s * s))
            y0, x0 = np.clip(py, 12, n - 13), np.clip(px, 12, n - 13); m[y0 - 12:y0 + 13, x0 - 12:x0 + 13] = np.maximum(m[y0 - 12:y0 + 13, x0 - 12:x0 + 13], k * rs.uniform(.4, 1))
        for k, c in ENERGY.items(): glow(m, c, f'sparks{i}_{k}')

def frame():
    """Armoured outer ring with minute lugs; energy ticks are tinted separately."""
    for k, c in {'gunmetal': '#4a4e56', 'silver': '#cfd3d9', 'gold': '#e6b45c', 'slate': '#54749e'}.items():
        reset(.10); m = mat('fr', c, rough=.20, brushed='circ', grain=.2); hi = mat('hi', c, rough=.07); dk = mat('dk', '#0b0c0f', rough=.4, metal=.6)
        lathe([(2.34, .2), (2.33, .34), (2.24, .40), (2.10, .40), (2.075, .36), (2.07, .1)], dk)
        for i in range(12):
            a = 30 * i; s = Polygon([pol(2.045, a + t) for t in range(-11, 12)] + [pol(2.32, a + t) for t in range(9, -10, -1)])
            anglage(s.buffer(-.008), .38, .09, hi, m, .022, .022)
            screw(pol(2.19, a + 7), .030, .46, mat('sc', '#d4d6da', rough=.1), ang=a * 2); screw(pol(2.19, a - 7), .030, .46, mat('sc', '#d4d6da', rough=.1), ang=a * 3)
            w = .055 if i % 3 else .085
            solid(rot(box(-w / 2, 2.07, w / 2, 2.27), a), .462, .012, dk, .003)
        im = render(f'{OUT}/frame_{k}_raw.png', size=4.68, px=450, samples=90); with_shadow(im, 4, 6, 6, .8).save(f'{OUT}/frame_{k}.png')
    n = 900; x, y, r, th = grid(n); m = np.zeros((n, n))
    from PIL import ImageDraw
    im = Image.new('L', (n, n)); d = ImageDraw.Draw(im); T = lambda p: (n / 2 + p[0] * 198, n / 2 - p[1] * 198)
    for i in range(60):
        if i % 5 == 0:
            w = .030 if i % 15 else .056
            d.polygon([T(q) for q in list(rot(box(-w / 2, 2.09, w / 2, 2.25), 6 * i).exterior.coords)], fill=255)
    m = np.asarray(im) / 255.; m = np.maximum(gf(m, 1), np.clip(gf(m, 7) * 1.6, 0, .55))
    for k, c in ENERGY.items(): glow(m, c, f'ticks_{k}')

def hands():
    for kind, L, W in (('hour', 1.05, .10), ('min', 1.62, .078)):
        for k, c in ENERGY.items():
            reset(.2); m = mat('hm', '#e8eaee', rough=.08); e = mat('e', c, metal=0, rough=.4, emit=.9); dk = mat('dk', '#101216', rough=.3)
            o = Polygon([(-W * .5, .16), (-W, .34), (-W, L * .86), (0, L), (W, L * .86), (W, .34), (W * .5, .16)])
            solid(unary_union([o, bar((0, -.24), (0, .3), .05), disc(.115)]), 0, .055, dk, .02, 3)
            solid(o.buffer(-.014).difference(o.buffer(-.036)), .052, .012, m, .003); solid(o.buffer(-.050), .05, .012, e, .003)
            solid(ring(.06, .09), .055, .02, e, .005); solid(disc(.055), .055, .04, m, .015, 3)
            render(f'{OUT}/{kind}_{k}.png', size=4.0, samples=56)

def shoot(name, view, **k):
    s, c = VIEW[view]; return render(f'{OUT}/{name}.png', size=s, center=c, px=450, **k)

# --------------------------------------------------------------- sculpting
def facets(V, F, mats_, bevel=.010, z=0):
    """Mirrored low-poly shell. V: name -> (x,y,z) for the right half, F: (material, names...)."""
    vs = []; idx = {}
    for k, (x, y, h) in V.items():
        idx[k] = len(vs); vs.append((x, y, h + z))
        if abs(x) > 1e-6: idx['-' + k] = len(vs); vs.append((-x, y, h + z))
        else: idx['-' + k] = idx[k]
    fs = []; mi = []; names = list(mats_)
    for m, *f in F:
        fs.append([idx[k] for k in f]); mi.append(names.index(m)); g = [idx['-' + k] for k in reversed(f)]
        if set(g) != set(fs[-1]): fs.append(g); mi.append(names.index(m))
    o = mesh(vs, fs, mats_[names[0]])
    for k in names[1:]: o.data.materials.append(mats_[k])
    for p, i in zip(o.data.polygons, mi): p.material_index = i
    import bmesh
    b = bmesh.new(); b.from_mesh(o.data); bmesh.ops.recalc_face_normals(b, faces=b.faces); b.to_mesh(o.data); b.free()
    if sum(p.normal.z for p in o.data.polygons) < 0: o.data.flip_normals()
    if bevel:
        q = o.modifiers.new('b', 'BEVEL'); q.width = bevel; q.segments = 2; q.limit_method = 'ANGLE'; q.angle_limit = math.radians(8); q.harden_normals = False
    so = o.modifiers.new('s', 'SOLIDIFY'); so.thickness = .05; so.offset = -1
    return o
def mir(s): return unary_union([s, A.scale(s, -1, 1, origin=(0, 0))])

SUITS = {'slate': ('#55708f', '#dfe6ee', '#141b26'), 'pearl': ('#e6e8ec', '#4a6d9c', '#1b1e24'), 'obsidian': ('#1c1e23', '#b98a4a', '#0a0a0c'), 'teal': ('#0b7a78', '#e8c27a', '#071c1f'), 'copper': ('#c26a3a', '#2b2f38', '#160c08')}

def ronin():
    """RONIN-X: lamellar mech helm with a swept crescent crest and one continuous visor slit."""
    for k, (c1, c2, c3) in pick(SUITS).items():
        reset(.42); a = mat('a', c1, metal=.95, rough=.17, coat=.6); b = mat('b', c2, metal=.95, rough=.13); d = mat('d', c3, metal=.7, rough=.32); s = mat('s', '#c9ccd2', rough=.1)
        for i in range(4):                                         # shoulder lamellae
            y = -1.66 + .19 * i; w = 1.62 - .16 * i
            for j in range(-7, 8):
                x = j * w / 7.2
                solid(box(x - w / 15, y - .30, x + w / 15, y).buffer(.012), -.45 + .07 * i, .06, a if i % 2 else d, .022)
                solid(disc(.018, (x, y - .06), 8), -.38 + .07 * i, .02, b, .005)
        for i in range(4):                                         # flared neck guard
            R0 = 1.62 - .16 * i; y0 = -.10 - .06 * i
            seg = Polygon([(R0 * math.sin(math.radians(t)) , y0 + R0 * .92 * math.cos(math.radians(t))) for t in range(74, 141, 4)] + [((R0 - .24) * math.sin(math.radians(t)), y0 + (R0 - .24) * .92 * math.cos(math.radians(t))) for t in range(140, 73, -4)])
            anglage(mir(seg), -.10 + .10 * i, .07, b, a if i % 2 else d, .018, .02)
        V = dict(top=(0, 1.18, .42), tc=(0, .78, .92), bc=(0, .34, 1.12), t1=(.44, 1.08, .40), t2=(.42, .70, .86), t3=(.36, .34, 1.02), s1=(.82, .74, .30), s2=(.80, .42, .62), s3=(1.02, .30, .20), s4=(.92, .10, .42), vb=(.40, .20, .98))
        facets(V, [('a', 'top', 't1', 't2', 'tc'), ('b', 'tc', 't2', 't3', 'bc'), ('a', 't1', 's1', 's2', 't2'), ('d', 's1', 's3', 's4', 's2'), ('a', 't2', 's2', 't3')], dict(a=a, b=b, d=d), .02)
        brow = Polygon([(0, .22), (.42, .30), (1.00, .54), (1.10, .40), (1.00, .28), (.46, .08), (0, .00)])
        anglage(mir(brow), 1.02, .12, b, a, .022, .028)
        # mask below the slit: cheek, nose guard, chin with breather vents
        V = dict(n0=(0, -.22, 1.20), n1=(0, -.62, 1.28), n2=(0, -.86, 1.04), c0=(.30, -.18, 1.08), c1=(1.00, .06, .62), c2=(.98, -.34, .52), c3=(.42, -.62, 1.02), c4=(.78, -.78, .58), j0=(0, -1.38, .86), j1=(.36, -1.34, .72), j2=(.62, -1.12, .52))
        facets(V, [('a', 'n0', 'c0', 'c3', 'n1'), ('b', 'c0', 'c1', 'c2', 'c3'), ('a', 'c3', 'c2', 'c4'), ('d', 'n1', 'c3', 'n2'), ('a', 'n2', 'c3', 'c4', 'j2'), ('b', 'n2', 'j2', 'j1', 'j0')], dict(a=a, b=b, d=d), .02)
        for i in range(3): solid(mir(bar((.15 + .10 * i, -.90 - .03 * i), (.10 + .09 * i, -1.16), .042)), 1.02 - .10 * i, .05, d, .008)
        for sx in (1, -1): screw((sx * .88, -.12), .07, .74, s, slot='spline')
        # crest: twin swept blades from a central boss (no known emblem)
        bl = Polygon([(.06, .52), (.34, .78), (.74, 1.20), (1.16, 1.94), (1.02, 1.22), (.70, .74), (.30, .44)])
        anglage(mir(bl), 1.10, .10, b, b, .03, .03)
        solid(mir(Polygon([(.16, .56), (.60, .90), (1.00, 1.56), (.66, .82), (.30, .52)])), 1.20, .015, d, .003)
        solid(rot(box(-.19, -.19, .19, .19), 45, (0, 0)).buffer(.02), 1.14, .12, d, .03).location.y += .52
        solid(rot(box(-.13, -.13, .13, .13), 45, (0, 0)), 1.255, .03, b, .01).location.y += .52
        im = shoot(f'ronin_{k}_raw', 'ronin', samples=110); with_shadow(im, 5, 7, 8, .7).save(f'{OUT}/ronin_{k}.png')

def kitsu():
    """KITSU: faceted fox mask with real eye openings, plus one tail sprite reused nine times."""
    for k, (c1, c2, c3) in pick(SUITS).items():
        reset(.20); a = mat('a', c1, metal=.55, rough=.20, coat=.7); b = mat('b', c2, metal=.6, rough=.16, coat=.6); d = mat('d', c3, metal=.5, rough=.3, coat=.4)
        V = dict(N=(0, -1.06, .92), P=(0, -.84, 1.06), B=(0, -.16, .80), C=(0, .30, .72), F=(0, .82, .42), I=(.20, -.06, .66), O=(.84, .34, .30), E=(.56, -.10, .46), U=(.48, .28, .56), M=(.25, -.74, .74), K=(.46, -.46, .54), T=(1.26, -.30, .0),
                 J=(.24, -1.24, .40), L=(.62, -.94, .20), W=(1.00, -.74, .0), Ai=(.20, .84, .40), G=(1.06, .56, .08), H=(1.02, 1.74, .10), X=(.62, .98, .24), Z=(.80, .74, .20), Q=(0, -1.30, .42), S=(.22, .52, .58))
        facets(V, [('b', 'C', 'S', 'F'), ('a', 'S', 'Ai', 'F'), ('a', 'C', 'U', 'S'), ('a', 'S', 'U', 'Z', 'Ai'), ('a', 'U', 'O', 'G', 'Z'), ('a', 'B', 'I', 'U', 'C'), ('b', 'B', 'P', 'I'), ('b', 'I', 'P', 'M', 'K'), ('a', 'I', 'K', 'E'), ('a', 'E', 'K', 'T'), ('a', 'E', 'T', 'O'), ('b', 'O', 'T', 'G'),
                   ('b', 'K', 'W', 'T'), ('b', 'K', 'L', 'W'), ('b', 'K', 'M', 'L'), ('d', 'P', 'N', 'M'), ('b', 'M', 'N', 'J'), ('a', 'M', 'J', 'L'), ('b', 'N', 'Q', 'J'), ('a', 'Ai', 'X', 'H'), ('d', 'Ai', 'Z', 'X'), ('d', 'X', 'Z', 'H'), ('a', 'Z', 'G', 'H')], dict(a=a, b=b, d=d), .012)
        ln = lambda pts, w: LineString(pts).buffer(w / 2, cap_style=2)
        for q in (-.02, .10): solid(mir(Polygon([(.66 + q, -.40 - q * 1.2), (1.02 + q * .6, -.42 - q * 1.6), (.70 + q, -.46 - q * 1.2)])), .46 - q, .03, d, .004)   # whisker marks
        solid(Polygon([(0, .74), (.075, .56), (0, .40), (-.075, .56)]), .70, .04, d, .012)
        im = shoot(f'kitsu_{k}_raw', 'kitsu', samples=110); with_shadow(im, 5, 7, 8, .7).save(f'{OUT}/kitsu_{k}.png')
        # winking eyelid (right side of the mask), drawn just inside the eye opening
        reset(.20); a = mat('a', c1, metal=.55, rough=.26, coat=.7); d = mat('d', c3, metal=.5, rough=.3)
        solid(Polygon([(.17, -.08), (.56, -.13), (.88, .36), (.48, .31)]), .30, .05, a, .01); solid(ln([(.24, .0), (.54, .04), (.80, .28)], .045), .35, .03, d, .008)
        shoot(f'lidr_{k}', 'kitsu', samples=40)
        im = Image.open(f'{OUT}/lidr_{k}.png'); fl = im.transpose(Image.FLIP_LEFT_RIGHT); Image.alpha_composite(im, fl).save(f'{OUT}/lid_{k}.png')
        reset(.16); a = mat('a', c1, metal=.45, rough=.30, coat=.5); b = mat('b', c2, metal=.5, rough=.25, coat=.5)     # tail: root at origin, tip up
        prof = [(0, .05), (.35, .10), (.8, .19), (1.2, .25), (1.55, .22), (1.85, .11), (2.05, .0)]
        cx = lambda t: .16 * math.sin(t * 1.9)
        for q in range(len(prof) - 1):
            (y0, w0), (y1, w1) = prof[q], prof[q + 1]
            for sd in (1, -1):
                vs = [(cx(y0), y0, .16 + w0 * .5), (cx(y0) + sd * w0, y0, 0), (cx(y1) + sd * w1, y1, 0), (cx(y1), y1, .16 + w1 * .5)]
                mesh(vs, [(0, 1, 2, 3) if sd > 0 else (3, 2, 1, 0)], b if q >= 3 else a)
        render(f'{OUT}/tail_{k}.png', size=4.4, samples=40)

def loft(pts, radii, m, sides=6, twist=0):
    """Tapered faceted spike along a curve."""
    vs = []; fs = []; n = len(pts)
    for i, (p, r) in enumerate(zip(pts, radii)):
        p = Vector(p); t = (Vector(pts[min(i + 1, n - 1)]) - Vector(pts[max(i - 1, 0)])).normalized(); u = t.cross(Vector((0, 0, 1))).normalized(); w = t.cross(u)
        for j in range(sides): a = math.tau * j / sides + twist * i; vs.append(tuple(p + (u * math.cos(a) + w * math.sin(a)) * r))
    for i in range(n - 1):
        for j in range(sides): k = (j + 1) % sides; fs.append((i * sides + j, i * sides + k, (i + 1) * sides + k, (i + 1) * sides + j))
    o = mesh(vs, fs, m); import bmesh
    b = bmesh.new(); b.from_mesh(o.data); bmesh.ops.recalc_face_normals(b, faces=b.faces); b.to_mesh(o.data); b.free(); return o

def horns(c1, c2):
    cr = mat('cr', c2, metal=.55, rough=.10, coat=1); tk = mat('tk', '#ece4d2', metal=.1, rough=.28, coat=.6); bd = mat('bd', c1, metal=.2, rough=.5, grain=.8, grain_scale=9)
    for s in (1, -1):
        loft([(s * .62, 1.00, .30), (s * .98, 1.20, .42), (s * 1.30, 1.22, .46), (s * 1.53, 1.42, .40), (s * 1.50, 1.80, .25)], [.27, .25, .19, .12, .005], cr, 6, .25)
        loft([(s * .60, .98, .36), (s * .80, 1.16, .42)], [.34, .31], bd, 7)
        loft([(s * .28, 1.18, .30), (s * .40, 1.52, .36), (s * .46, 1.86, .25)], [.15, .11, .004], cr, 5)
        loft([(s * .60, -1.02, .80), (s * .74, -.80, 1.02), (s * .72, -.50, 1.06)], [.10, .075, .004], tk, 6)

def basalt():
    """BASALT: a head assembled from cracked rock plates; the gaps are open to the lava layer behind."""
    from scipy.spatial import Voronoi
    STONE = {'slate': ('#5d7391', '#8fa6c4'), 'basalt': ('#3b3c40', '#66686e'), 'sandstone': ('#b08a5c', '#d8b98c'), 'amethyst': ('#5a3d86', '#9a78c8'), 'frost': ('#a9c6d8', '#e4f1f8')}
    sil = mir(Polygon([(0, 1.30), (.42, 1.34), (.86, 1.12), (1.10, .70), (1.12, .22), (1.26, -.10), (1.16, -.62), (.96, -1.10), (.52, -1.46), (0, -1.52)])).buffer(.02)
    eye = mir(Polygon([(.20, .00), (.42, -.10), (.86, .10), (.80, .22), (.50, .12)])); mouth = Polygon([(-.56, -.86), (-.30, -.76), (0, -.80), (.30, -.76), (.56, -.86), (.44, -.98), (0, -.92), (-.44, -.98)])
    rs = np.random.default_rng(19); pts = []
    while len(pts) < 46:
        p = rs.uniform((0.02, -1.5), (1.3, 1.4))
        if all(np.hypot(*(p - q)) > .19 for q in pts): pts.append(p)
    pts = np.array(pts); jit = pts * [-1, 1] + rs.normal(0, .035, pts.shape); allp = np.vstack([pts, jit, [[9, 9], [-9, 9], [9, -9], [-9, -9]]]); vor = Voronoi(allp)
    def height(x, y):
        h = .95 * math.sqrt(max(0, 1 - (x / 1.45) ** 2 - (y / 1.75) ** 2)); ax = abs(x)
        h += .34 * math.exp(-((y - .34) / .15) ** 2) * math.exp(-(ax / .95) ** 4)                    # heavy brow
        h += .30 * math.exp(-(ax / .20) ** 2 - ((y + .30) / .30) ** 2) + .20 * math.exp(-((ax - .62) / .25) ** 2 - ((y + .28) / .22) ** 2)
        h += .30 * math.exp(-(ax / .55) ** 2 - ((y + 1.22) / .20) ** 2) - .18 * math.exp(-((ax - .45) / .3) ** 2 - ((y - .02) / .14) ** 2)
        return h
    for k, (c1, c2) in pick(STONE).items():
        reset(.10); horns(c1, c2); ms = [mat(f'r{i}', c, metal=.12, rough=.62, grain=.9, grain_scale=9, spec=.6) for i, c in enumerate((c1, c2, c1))]
        import bmesh
        for i in range(len(allp) - 4):
            reg = vor.regions[vor.point_region[i]]
            if -1 in reg or not reg: continue
            cell = Polygon(vor.vertices[reg]).intersection(sil).buffer(-.020).difference(eye.buffer(.012)).difference(mouth.buffer(.012))
            for pg in (cell.geoms if hasattr(cell, 'geoms') else [cell]):
                if pg.is_empty or pg.area < .004: continue
                c0 = pg.representative_point(); co = [Point(p) for p in list(pg.exterior.segmentize(.10).coords)[:-1]]; n = len(co); vs = []; g = pg.centroid
                for s, dz in ((1, -.42), (1, -.07), (.84, .0), (.45, .035)):
                    for p in co: 
                        x, y = g.x + (p.x - g.x) * s, g.y + (p.y - g.y) * s; vs.append((x, y, height(x, y) + dz + rs.normal(0, .010)))
                vs.append((g.x, g.y, height(g.x, g.y) + .035)); fs = []
                for l in range(3): fs += [(l * n + a, l * n + (a + 1) % n, (l + 1) * n + (a + 1) % n, (l + 1) * n + a) for a in range(n)]
                fs += [(3 * n + a, 3 * n + (a + 1) % n, 4 * n) for a in range(n)]
                o = mesh(vs, fs, ms[i % 3]); b = bmesh.new(); b.from_mesh(o.data); bmesh.ops.recalc_face_normals(b, faces=b.faces); b.to_mesh(o.data); b.free()
        im = shoot(f'basalt_{k}_raw', 'basalt', samples=110); with_shadow(im, 4, 6, 8, .6).save(f'{OUT}/basalt_{k}.png')
        for j in range(3):                                       # loose shards that hover around the head
            reset(.10); m = mat('r', c1 if j else c2, metal=.12, rough=.6, grain=.9, grain_scale=9)
            import mathutils
            bpy.ops.mesh.primitive_ico_sphere_add(subdivisions=1, radius=.17 + .03 * j); o = bpy.context.object; o.scale = (1, .72 + .14 * j, .8); o.rotation_euler = (.5 * j, .4, .9 * j); o.data.materials.append(m)
            for v in o.data.vertices: v.co *= 1 + .16 * math.sin(v.index * 7.3 + j)
            render(f'{OUT}/shard{j}_{k}.png', size=.56, samples=40)
    n = 900; x, y, r, th = grid(n)
    from PIL import ImageDraw
    S_, (_, CY) = VIEW['basalt']; K = n / S_; im = Image.new('L', (n, n)); d = ImageDraw.Draw(im)
    for g in (*eye.geoms, mouth): d.polygon([(n / 2 + a * 1.045 * K, n / 2 - (b * 1.045 - CY) * K) for a, b in g.exterior.coords], fill=255)
    e = np.asarray(im) / 255.; halo = np.clip(gf(e, 16) * 1.5, 0, .7); back = np.exp(-(np.maximum(r - .9, 0) / .75) ** 2) * .75
    for k, c in ENERGY.items(): glow(halo, c, f'rage_{k}', core=.4); glow(back, c, f'heat_{k}', core=.2)

def solstice(frames=16):
    """SOLSTICE: a hooded cosmic guardian. The face is open space, with a galaxy turning inside it."""
    CLOAK = {'slate': ('#4a6587', '#e6c27c'), 'ivory': ('#e9e4d8', '#c79a4e'), 'plum': ('#4a1f5e', '#e6c27c'), 'forest': ('#0f4a3c', '#e0b566'), 'midnight': ('#141a30', '#cfd6e2')}
    U, W = 240, 44
    def cloak(c1, c2, phase):
        reset(.14); a = mat('a', c1, metal=.25, rough=.42, spec=.5); t = mat('t', c2, rough=.16)
        vs = []; fs = []
        for i in range(U):
            th = math.tau * i / U; sx, cy = math.sin(th), math.cos(th)
            ix, iy = .70 * sx, .10 + .86 * cy + (.10 * max(0, cy) ** 3)                         # almond opening
            low = max(0, -cy) ** .8
            ox, oy = (1.22 + .95 * low) * sx, .12 + (1.52 + .95 * low) * cy + .34 * max(0, cy) ** 8
            for j in range(W):
                v = j / (W - 1); q = v ** .9; x, y = ix + (ox - ix) * q, iy + (oy - iy) * q
                z = 1.15 * math.sin(math.pi * min(1, .16 + v * .84)) ** .8 * (1 - .35 * low) - .55 * v
                fold = (.050 + .10 * low) * v * (math.sin(th * 14 + 3 * v + phase) + .5 * math.sin(th * 23 - 5 * v - phase))
                vs.append((x, y, z + fold))
        for i in range(U):
            for j in range(W - 1): p = ((i + 1) % U) * W; fs.append((i * W + j, i * W + j + 1, p + j + 1, p + j))
        o = mesh(vs, fs, a); o.data.polygons.foreach_set('use_smooth', [True] * len(fs))
        tube([vs[i * W + 1] for i in range(U)], .028, t, True); tube([vs[i * W + 7] for i in range(U)], .009, t, True)
        # clasp: eight-point sunburst of our own
        st = Polygon([pol(.27 if i % 4 == 0 else (.18 if i % 2 == 0 else .085), i * 22.5) for i in range(16)])
        o = solid(st, 1.10, .08, t, .025, 3); o.location.y -= .98; from orrery_gem import brilliant; brilliant((0, -.98), .085, 1.18, mat('g', '#bfe6ff', metal=.8, rough=.03, coat=1))
    for k, (c1, c2) in pick(CLOAK).items():
        for f in range(frames):
            cloak(c1, c2, math.tau * f / frames); render(f'{OUT}/cloak_{k}_{f:02d}.png', samples=24, px=450)
    n = 900; x, y, r, th = grid(n); a = fbm(n, 31); b = fbm(n, 32); rs = np.random.default_rng(8)
    arm = (.5 + .5 * np.cos(2 * th - 7.5 * np.log(r + .16))) ** 2 * np.exp(-(r / .95) ** 2) * (.5 + a); core = np.exp(-(r / .17) ** 2)
    st = np.zeros((n, n)); p = rs.integers(0, n, (2600, 2)); st[p[:, 0], p[:, 1]] = rs.power(.4, 2600) * 9; st = gf(st, .9)
    for k, c in ENERGY.items():
        col = rgb(c); im = rgb('#04050d') + col * (arm * .95)[..., None] + 255 * (core * .35 + arm ** 2 * .30 + st)[..., None]; save(im, np.clip((1.5 - r) / .1, 0, 1), f'galaxy_{k}')
        e = sum(np.exp(-(((x - s * .30) * .93 + (y - .16) * s * -.36) / .175) ** 4 - (((y - .16) * .93 + (x - s * .30) * s * -.36) / .056) ** 2) for s in (1, -1))
        glow(np.maximum(e, np.clip(gf(e, 14) * 1.1, 0, .6)), c, f'eyes_{k}')
        hal = np.clip(np.cos(th * 30), 0, 1) ** 10 * np.clip((r - 1.45) / .1, 0, 1) * np.clip((1.62 + .28 * (np.round(th / math.tau * 60) % 5 == 0) - r) / .06, 0, 1); ringl = np.exp(-((r - 1.44) / .016) ** 2)
        m = np.maximum(hal, ringl); glow(np.maximum(m, np.clip(gf(m, 8) * .9, 0, .5)), c, f'halo_{k}')
    m = np.zeros((n, n))                                       # warp streaks, scaled outwards at run time
    for i in range(150):
        an = rs.uniform(0, math.tau); r0 = rs.uniform(.25, 2.0); L = r0 * rs.uniform(.05, .16); d = np.abs(((th - an + math.pi) % math.tau) - math.pi) * r
        m = np.maximum(m, np.exp(-(d / .009) ** 2) * ((r > r0) & (r < r0 + L)) * rs.uniform(.4, 1))
    save(np.full((n, n, 3), 255.), gf(m, .8), 'warp')

for f in (plasma, glows, backdrops, particles, frame, hands, ronin, kitsu, basalt):
    if want(f.__name__): f()
if want('solstice'): solstice(int(os.environ.get('F', 16)))
