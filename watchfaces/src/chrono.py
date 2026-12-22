"""CHRONO GT: ceramic tachymeter, hobnail guilloche dial, beating open-heart balance at 9."""
from kit import *
OUT = sys.argv[1]; ONLY = sys.argv[2].split(',') if len(sys.argv) > 2 else None
want = lambda k: ONLY is None or k in ONLY
METAL = {'steel': ('#cfd3d9', '#eceef1'), 'gold': ('#eabb68', '#f8d592'), 'rose': ('#e09a74', '#f3b797')}
DIAL = {'slate': ('#5c7697', '#f2f5f9'), 'white': ('#e9eaec', '#15161a'), 'black': ('#15171b', '#f2f2f2'), 'ice': ('#93c8e4', '#0c2140'), 'green': ('#0b4a33', '#f2f5ef'), 'salmon': ('#dc9273', '#2a1610')}
SUBC = {'black': '#111214', 'slate': '#22344c', 'green': '#06301f', 'wine': '#4a0c18'}
CER = {'black': '#08090a', 'slate': '#23364e', 'green': '#05291b', 'wine': '#3f0914', 'steel': '#b9bdc4'}
ACC = {'red': '#c8101c', 'orange': '#ff6a13', 'yellow': '#f2b400', 'blue': '#1f7ae0', 'white': '#f0f2f4'}
SUB = {'heart': (-.90, 0), 'right': (.90, 0), 'bottom': (0, -.90)}; SR = .52

def M(k='steel'):
    a, b = METAL[k]
    return dict(st=mat('st', a, rough=.09), hi=mat('hi', b, rough=.05), lume=mat('lume', '#f4f8ee', metal=0, rough=.5, emit=.2), gold=mat('gold', '#d9a45a', rough=.15),
                steel=mat('steel', '#cdd1d7', rough=.09), blk=mat('blk', '#0b0c0e', rough=.3, metal=.5), sp=mat('sp', '#f3f4f5', metal=0, rough=.5, emit=.1), blued=mat('blued', '#1c49c8', rough=.12))

def dials():
    for v, (d, ink) in DIAL.items():
        reset(.12); M()
        dm = mat('dial', d, metal=.75, rough=.20, coat=.3); fl = mat('flat', d, metal=.65, rough=.33, brushed='ray', grain=.12); pr = mat('pr', ink, metal=0, rough=.5, emit=.05)
        solid(disc(2.0).difference(disc(SR - .02, SUB['heart'])), -.06, .05, fl, .004)
        P = .068; vs = []; fs = []; n = 26
        keep = disc(1.56).difference(unary_union([disc(SR - .05, c) for k, c in SUB.items() if k != 'heart'] + [disc(SR + .055, SUB['heart']), disc(.17, pol(1.29, 135)), box(-.50, .80, .50, 1.0)]))
        for i in range(-n, n):
            for j in range(-n, n):
                x, y = (i + .5) * P, (j + .5) * P
                if not keep.contains(Point(x, y)): continue
                b = len(vs); q = P * .485; t = P * .13
                vs += [(x - q, y - q, -.01), (x + q, y - q, -.01), (x + q, y + q, -.01), (x - q, y + q, -.01), (x - t, y - t, .014), (x + t, y - t, .014), (x + t, y + t, .014), (x - t, y + t, .014)]
                fs += [tuple(b + z for z in f) for f in ((0, 1, 5, 4), (1, 2, 6, 5), (2, 3, 7, 6), (3, 0, 4, 7), (4, 5, 6, 7))]
        mesh(vs, fs, dm)
        solid(ring(1.50, 1.93), -.01, .035, fl, .012)
        for i in range(300):
            mid = i % 5 == 0
            solid(bar(pol(1.80 if mid else 1.85, 1.2 * i), pol(1.895, 1.2 * i), .018 if mid else .008), .025, .003, pr, .0005)
        text('CHRONO GT', (0, .90), .225, pr, -.010, .004, 'SairaXC-Bold.ttf', bevel=0, space=1.16)
        render(f'{OUT}/dial_{v}.png', samples=120)

FUNC = {'power': (-120, 120, 20, (('0', -120), ('50', 0), ('100', 120)), 'POWER'), 'steps': (-150, 150, 20, (('0', -150), ('50', 0), ('100', 150)), 'STEPS'),
        'seconds': (0, 354, 59, (('60', 0), ('15', 90), ('30', 180), ('45', 270)), ''), 'day24': (0, 345, 23, (('24', 0), ('6', 90), ('12', 180), ('18', 270)), ''),
        'week': (0, 360 * 6 / 7, 6, tuple((s, i * 360 / 7) for i, s in enumerate('SMTWTFS')), '')}
def subs():
    for n, c in SUBC.items():
        reset(.05); solid(disc(SR + .01), -.03, .03, mat('sub', c, metal=.7, rough=.26, brushed='circ', grain=.6, coat=.3), .004)
        render(f'{OUT}/sub_{n}.png', size=1.10, samples=80)
    for n, (lo, hi, N, lab, cap) in FUNC.items():
        reset(); g = M(); red = mat('rd', '#e01a22', metal=0, emit=.2)
        step = {'seconds': 15, 'day24': 6, 'week': 1}.get(n, 5)
        for i in range(N + 1):
            a = lo + (hi - lo) * i / N; major = i % step == 0
            if n == 'seconds' and i % 5 and not major: r1 = .45
            else: r1 = .40 if major else .44
            solid(bar(pol(r1, a), pol(.475, a), .018 if major else .009), 0, .004, red if (n == 'power' and i <= 4) else g['sp'], .0005)
        for s, a in lab: text(s, pol(.31, a), .125, g['sp'] if s != 'S' or a else red, 0, .004, 'SairaC-Medium.ttf', bevel=0)
        if cap: text(cap, (0, -.185), .080, g['sp'], 0, .004, 'SairaC-Medium.ttf', bevel=0, space=1.08)
        render(f'{OUT}/func_{n}.png', size=1.10, samples=40)

def heart():
    reset(); g = M()
    solid(disc(.60), -.30, .03, geneva('gv', '#6d7178', .13, 30, .22), .004)
    solid(A.translate(gear_shape(.24, 30, .03, 5, .045, .06, .03), -.24, .26), -.27, .04, g['gold'], .008)
    jewel((.30, .28), .045, -.27, g['gold']); jewel((.28, -.30), .045, -.27, g['gold']); screw((-.30, -.27), .055, -.27, g['blued'], ang=35)
    render(f'{OUT}/well.png', size=1.14, samples=100)
    reset(); g = M()
    solid(ring(.33, .385), 0, .06, g['gold'], .014, 3)
    for i in range(3): solid(rot(bar((0, 0), (0, .35), .055, .038), 120 * i), .005, .035, g['gold'], .010)
    for i in range(12): solid(disc(.021, pol(.40, 30 * i + 15), 10), .008, .05, g['steel'], .006)
    tube([((.05 + .18 * i / 700) * math.cos(i / 700 * math.tau * 5), (.05 + .18 * i / 700) * math.sin(i / 700 * math.tau * 5), .08) for i in range(700)], .0045, mat('hair', '#2f5fe0', rough=.15))
    render(f'{OUT}/balance.png', size=.90, samples=100)

TACH = [400, 300, 240, 200, 180, 160, 140, 130, 120, 110, 100, 90, 80, 70, 60]
def bezels():
    for v, c in CER.items():
        reset()
        cer = mat('cer', c, metal=0, rough=.14, coat=.45, spec=.4) if v != 'steel' else mat('cer', c, rough=.26, brushed='circ', grain=.3)
        lathe([(2.275, .28), (2.26, .335), (2.24, .345), (2.015, .40), (1.99, .39)], cer)
        inl = mat('inl', '#eef0f3' if v != 'steel' else '#101114', metal=.1, rough=.4, emit=.15 if v != 'steel' else 0)
        for t in TACH:
            a = 21600 / t; flip = 100 < a < 260
            text(str(t), pol(2.135, a), .155, inl, .378, .004, 'SairaXC-SemiBold.ttf', rot=-a + (180 if flip else 0), bevel=0, space=1.04)
        for i, ch in enumerate('TACHYMETRE'): text(ch, pol(2.135, 9.5 + 3.35 * i), .112, inl, .378, .004, 'SairaXC-SemiBold.ttf', rot=-(9.5 + 3.35 * i), bevel=0)
        for a in (63, 81, 99, 114, 127.5, 144.5, 160, 173, 188, 206, 228, 255, 289.5, 334.5): solid(disc(.014, pol(2.135, a), 8), .378, .004, inl, .001)
        render(f'{OUT}/bezel_{v}.png', samples=120)

def metals():
    for k in METAL:
        reset(.18); g = M(k)
        lathe([(2.36, .20), (2.35, .33), (2.31, .36), (2.275, .35), (2.265, .28)], g['st'])
        lathe([(2.005, .37), (1.985, .425), (1.955, .43), (1.94, .40), (1.915, .02)], g['hi'])
        for h in range(12):
            a = 30 * h
            if h in (3, 6, 9): solid(rot(box(-.055, 1.56, .055, 1.72).buffer(.008), a), .02, .08, g['hi'], .02, 3); continue
            for d in ((-3.1, 3.1) if h == 0 else (0,)):
                r1 = 1.34 if h else 1.30
                solid(rot(box(-.052, r1, .052, 1.74).buffer(.008), a + d), .02, .09, g['hi'], .022, 3)
                solid(rot(box(-.028, r1 + .035, .028, 1.70), a + d), .105, .012, g['lume'], .003)
        for n, c in SUB.items():
            w = .06 if n == 'heart' else .035
            solid(ring(SR - .012, SR + w, c), .0, .075 if n == 'heart' else .05, g['hi'], .018, 3)
        c = SUB['heart']; s = unary_union([bar((c[0], c[1]), (c[0], c[1] - .53), .11, .20), disc(.10, c)])
        solid(fillet(s, .05).intersection(disc(SR, c)), .0, .07, g['st'], .022, 3); jewel(c, .045, .07, g['gold']); screw((c[0], c[1] - .40), .042, .07, g['blued'], ang=30)
        q = pol(1.29, 135); solid(ring(.155, .200, q), .0, .06, g['hi'], .017, 3); solid(disc(.157, q), -.005, .008, g['blk'], .001)
        im = render(f'{OUT}/metal_{k}_raw.png', samples=120)
        with_shadow(im, 3, 4, 3, .6).save(f'{OUT}/metal_{k}.png')

def hands():
    for k in METAL:
        for kind, L, W in (('hour', 1.06, .084), ('min', 1.60, .066)):
            reset(.18); g = M(k)
            o = Polygon([(-W * .7, 0), (-W, L * .30), (-W, L * .90), (0, L), (W, L * .90), (W, L * .30), (W * .7, 0), (W * .55, -.28), (-W * .55, -.28)])
            solid(unary_union([o, disc(.125)]), 0, .055, g['hi'], .024, 3)
            solid(Polygon([(-W * .5, L * .34), (-W * .5, L * .87), (0, L * .93), (W * .5, L * .87), (W * .5, L * .34)]), .05, .010, g['lume'], .003)
            solid(disc(.07), .055, .03, g['st'], .012, 3)
            render(f'{OUT}/{kind}_{k}.png', size=4.0, samples=80)
    for n, c in ACC.items():
        reset(); g = M(); ac = mat('ac', c, metal=.1, rough=.4, emit=.1)
        solid(unary_union([Polygon([(-.022, -.50), (.022, -.50), (.006, 1.86), (-.006, 1.86)]), disc(.085), Polygon([(-.07, -.55), (.07, -.55), (.035, -.24), (-.035, -.24)])]), 0, .03, ac, .008, 3)
        solid(disc(.05), .03, .04, g['hi'], .014, 3); render(f'{OUT}/sec_{n}.png', size=4.0, samples=64)
    reset(.4); g = M()
    solid(unary_union([Polygon([(-.024, -.11), (.024, -.11), (.008, .43), (-.008, .43)]), disc(.05)]), 0, .025, g['hi'], .007, 3); solid(disc(.022), .025, .02, g['st'], .006)
    render(f'{OUT}/subhand.png', size=.92, samples=64)

for f in (dials, subs, heart, bezels, metals, hands):
    if want(f.__name__): f()
