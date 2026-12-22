"""SOVEREIGN: fluted bezel, sunray dial, applied faceted batons, real moonphase."""
from kit import *
OUT = sys.argv[1]; ONLY = sys.argv[2].split(',') if len(sys.argv) > 2 else None
want = lambda k: ONLY is None or k in ONLY
METAL = {'steel': ('#cfd3d9', '#eceef1'), 'gold': ('#eec274', '#fbdc9c'), 'rose': ('#e5a582', '#f6c0a2')}
DIALS = {'slate': '#4b6585', 'sapphire': '#0b3a94', 'emerald': '#04633c', 'oxblood': '#6e0f1e', 'onyx': '#17181b', 'champagne': '#d9b26a', 'silver': '#c9ccd1'}
FILL = .30
MP = (0, -.86); MR = .46

def M(k):
    a, b = METAL[k]
    return dict(m=mat('m', a, rough=.10), hi=mat('hi', b, rough=.05), sat=mat('sat', a, rough=.24, brushed='circ', grain=.3))

def aperture():
    """Classic moonphase window: half disc with two humps hiding the moons."""
    up = disc(MR, MP).intersection(box(-1, MP[1] - .06, 1, MP[1] + 1))
    hum = [disc(.195, (MP[0] + s * .262, MP[1] - .06)) for s in (1, -1)]
    return up.difference(unary_union(hum))

def baton(a, r1, r2, w, m, z=0, h=.075):
    """Roof-shaped applied marker with bevelled ends."""
    vs = [(-w, r1, 0), (w, r1, 0), (w, r2, 0), (-w, r2, 0), (-w, r1, h * .35), (w, r1, h * .35), (w, r2, h * .35), (-w, r2, h * .35), (0, r1 + w * 1.1, h), (0, r2 - w * 1.1, h)]
    fs = [(0, 1, 5, 4), (1, 2, 6, 5), (2, 3, 7, 6), (3, 0, 4, 7), (4, 5, 8), (5, 6, 9, 8), (6, 7, 9), (7, 4, 8, 9)]
    return mesh(vs, fs, m, at=(0, 0, z), rot=math.radians(-a))

def dials():
    for n, c in DIALS.items():
        reset()
        solid(disc(2.0).difference(aperture()).difference(box(1.20, -.155, 1.56, .155)), -.05, .05, mat('d', c, metal=.88, rough=.27, aniso=.93, radial=False, brushed='ray', grain=.16, coat=.7), .006)
        w = mat('w', '#15161a' if n in ('champagne', 'silver') else '#f3f1ea', metal=0, rough=.5, emit=.1)
        for i in range(240):
            if i % 4: continue
            solid(bar(pol(1.80, 1.5 * i), pol(1.87, 1.5 * i), .012 if i % 20 else .022), 0, .004, w, .001)
        render(f'{OUT}/dial_{n}.png', samples=140)

def moondisc():
    """Night disc carrying two gold moons; half a turn per lunation."""
    reset()
    n = mat('n', '#081a4e', metal=.7, rough=.30, brushed='circ', grain=.3, coat=.6)
    solid(disc(.52), -.05, .05, n, .004)
    g = mat('mg', '#f0cf8a', rough=.30, grain=.55, grain_scale=16); s = mat('st', '#f6dfae', rough=.2, emit=.3)
    R = .262
    rs = np.random.default_rng(3)
    for a in (90, 270):
        x, y = pol(R, a); ball_ = solid(disc(.158, (x, y)), 0, .03, g, .014, 4)
    for a in (0, 180):
        for k in range(16):
            x, y = pol(rs.uniform(.12, .47), a + rs.uniform(-52, 52)); r = rs.choice([.007, .009, .015])
            star = unary_union([Polygon([(x - r * 2.2, y), (x, y - r * .45), (x + r * 2.2, y), (x, y + r * .45)]), Polygon([(x, y - r * 2.2), (x - r * .45, y), (x, y + r * 2.2), (x + r * .45, y)])]) if r > .01 else disc(r, (x, y), 6)
            solid(star, 0, .006, s, .001)
    render(f'{OUT}/moondisc.png', size=1.08, samples=100)

def bezels():
    for k in METAL:
        for style in ('fluted', 'smooth', 'gem'):
            reset(FILL); g = M(k)
            lathe([(2.02, .40), (1.985, .425), (1.955, .43), (1.93, .40), (1.90, .02), (1.895, 0)], g['m'])
            if style == 'fluted':
                N = 72; vs = []; fs = []                          # crisp V-cut flutes: ridge and valley per tooth
                for i in range(2 * N):
                    a = math.tau * i / (2 * N); up = i % 2 == 0
                    for r, z in ((2.015, .425 if up else .345), (2.31, .345 if up else .235)): vs.append((r * math.cos(a), r * math.sin(a), z))
                for i in range(2 * N):
                    j = (i + 1) % (2 * N); fs.append((2 * i, 2 * i + 1, 2 * j + 1, 2 * j))
                mesh(vs, fs, g['hi'])
            else:
                lathe([(2.02, .40), (2.06, .43), (2.14, .43), (2.23, .385), (2.31, .27)], g['m'] if style == 'smooth' else mat('chan', '#16181c', rough=.3))
            if style == 'gem':
                from orrery_gem import brilliant
                for i in range(52): 
                    ms = [mat(f'dia{q}', c, metal=1, rough=.02) for q, c in enumerate(('#ffffff', '#cfe0ff', '#f4ecff'))]
                    brilliant(pol(2.125, i * 360 / 52), .108, .40, ms[i % 3], i * .7)
            im = render(f'{OUT}/bezel_{style}_{k}_raw.png', samples=120)
            with_shadow(im, 3, 5, 4, .7).save(f'{OUT}/bezel_{style}_{k}.png')

def markers():
    for k in METAL:
        reset(FILL); g = M(k)
        for h in range(12):
            a = 30 * h
            if h == 3: continue
            if h == 0:
                for d in (-2.6, 2.6): baton(a + d, 1.30, 1.74, .052, g['hi'])
            elif h == 6: baton(a, 1.50, 1.74, .060, g['hi'])
            else: baton(a, 1.32, 1.74, .058 if h != 9 else .072, g['hi'])
        solid(box(1.17, -.185, 1.59, .185).buffer(.02).difference(box(1.215, -.14, 1.545, .14)), 0, .07, g['m'], .022, 3)
        ap = aperture(); solid(ap.buffer(.030).difference(ap), 0, .05, g['hi'], .013, 3)
        solid(ring(MR + .085, MR + .097, MP).difference(box(-1, MP[1] - 1, 1, MP[1] - .10)).difference(ap.buffer(.04)), 0, .012, g['m'], .003)
        text('SOVEREIGN', (0, .84), .165, g['hi'], 0, .02, 'Cinzel.ttf', bevel=.003, space=1.12)
        im = render(f'{OUT}/marker_{k}_raw.png', samples=120)
        with_shadow(im, 3, 4, 3, .65).save(f'{OUT}/marker_{k}.png')

def hands():
    for k in METAL:
        for kind, L, W in (('hour', 1.06, .100), ('min', 1.62, .078)):
            reset(FILL); g = M(k)
            # faceted dauphine with central ridge
            h = .07; vs = [(0, -.26, 0), (W, .10, 0), (0, L, 0), (-W, .10, 0), (0, -.24, h * .7), (0, L * .985, .02), (0, .10, h)]
            fs = [(0, 1, 6, 4), (1, 2, 5, 6), (2, 3, 6, 5), (3, 0, 4, 6)]
            mesh(vs, fs, g['hi'])
            solid(disc(.105), .02, .06, g['m'], .02, 3); solid(disc(.05), .08, .03, g['hi'], .012, 3)
            render(f'{OUT}/{kind}_{k}.png', size=4.0, samples=90)
        reset(FILL); g = M(k)
        solid(unary_union([Polygon([(-.016, -.46), (.016, -.46), (.006, 1.76), (-.006, 1.76)]), disc(.06), ring(.045, .08, (0, -.50))]), 0, .03, g['hi'], .008, 3)
        solid(disc(.035), .03, .03, g['m'], .01, 3)
        render(f'{OUT}/sec_{k}.png', size=4.0, samples=64)

def shimmer():
    """Light sweep that follows wrist tilt: soft hourglass of light."""
    n = 900; y, x = np.mgrid[0:n, 0:n] / (n / 4.5) - 2.25; y = -y; r = np.hypot(x, y); th = np.arctan2(x, y)
    fine = np.random.default_rng(5).standard_normal(4096); fine = np.convolve(np.r_[fine, fine, fine], np.ones(5) / 5, 'same')[4096:8192]
    f = fine[((th / math.tau + .5) * 4095).astype(int)]
    a = np.exp(-(np.abs(np.sin(th + .6)) / .20) ** 2) * (.30 + .05 * f) * np.clip(r / .5, 0, 1) * np.clip((1.88 - r) / .03, 0, 1)
    down(Image.fromarray(np.dstack([np.full((n, n, 3), 255), (a.clip(0, 1) * 255)]).astype(np.uint8), 'RGBA'), 450).save(f'{OUT}/shimmer.png')

if want('dials'): dials()
if want('moondisc'): moondisc()
if want('bezels'): bezels()
if want('markers'): markers()
if want('hands'): hands()
if want('shimmer'): shimmer()
