"""APEX RS: skeleton tourbillon. Titanium, thin-ply carbon, one racing accent."""
from kit import *
OUT = sys.argv[1]; ONLY = sys.argv[2].split(',') if len(sys.argv) > 2 else None
want = lambda k: ONLY is None or k in ONLY
ACC = {'slate': '#5f8fd0', 'red': '#d80a14', 'yellow': '#f2b400', 'orange': '#f25500', 'green': '#0fae4a', 'white': '#eef0f2'}
FLANGE = {'black': ('#050607', '#4a4f56'), 'slate': ('#0f1b2c', '#6f8fb8'), 'white': ('#8f959c', '#f4f5f6'), 'ember': ('#0a0506', '#8e1016')}
BRIDGE = {'dlc': ('#c9c7c4', '#3b3d41'), 'titanium': ('#d6d5d2', '#a9a8a5'), 'rose': ('#efb08d', '#d08a66'), 'slate': ('#c9d6e6', '#3d5676')}
HANDS = {'titanium': ('#d2d1ce', '#f1f5ea'), 'black': ('#26282c', '#f1f5ea'), 'rose': ('#eba883', '#f7efe6')}
T = (0, -.90); TR = .64            # tourbillon centre and aperture radius
B = (0, .98); BR = .56             # barrel
GEARS = {'g1': ((.70, .20), .44, 44, 5), 'g2': ((-.68, .26), .38, 38, 4), 'g3': ((.86, -.42), .27, 26, 4), 'g4': ((-.84, -.36), .29, 28, 5)}

def mats():
    g = {}
    g['ti'] = mat('ti', '#8f8c88', rough=.34, grain=.10, grain_scale=260)
    g['tip'] = mat('tip', '#c9c7c4', rough=.13)
    g['dark'] = mat('dark', '#26282c', rough=.36, grain=.25, grain_scale=220)
    g['black'] = mat('black', '#0c0d0f', rough=.42, grain=.35, grain_scale=300)
    g['steel'] = mat('steel', '#d4d6da', rough=.10)
    g['gold'] = mat('gold', '#d9a45a', rough=.16)
    g['brass'] = mat('brass', '#c79a57', rough=.24, brushed='circ', grain=.3)
    g['lume'] = mat('lume', '#eef3e6', metal=0, rough=.5, emit=.2)
    g['white'] = mat('white', '#f4f4f4', metal=0, rough=.5, emit=.12)
    return g

def base():
    reset(); g = mats()
    solid(disc(2.3), -.35, .05, mat('void', '#030304', rough=.6), .01)
    # mainplate with perlage-dark finish and deep cut-outs
    plate = disc(1.92)
    cuts = [disc(TR + .06, T), disc(BR + .05, B)]
    for (c, r, *_ ) in GEARS.values(): cuts.append(disc(r * .80, c))
    for s in (1, -1):
        cuts += [Polygon([pol(1.72, s * a) for a in range(24, 60, 3)] + [pol(1.12, s * a) for a in range(56, 30, -3)]),
                 Polygon([pol(1.74, s * a) for a in range(120, 156, 3)] + [pol(1.22, s * a) for a in range(148, 126, -3)]),
                 Polygon([pol(1.74, s * a) for a in range(74, 108, 3)] + [pol(1.36, s * a) for a in range(104, 78, -3)])]
    p = plate.difference(unary_union(cuts)).buffer(-.02).buffer(.02)
    solid(p, -.10, .10, geneva('main', '#3a3e45', .17, 35, .26), .022, 3)
    # machined pockets catch light at their polished edges
    for (c, r, *_) in GEARS.values(): solid(ring(r * .80, r * .86, c), -.02, .035, g['tip'], .012)
    # structural truss seen through the openings
    for a in range(0, 180, 30):
        solid(bar(pol(1.9, a), pol(-1.9, a), .05), -.28, .06, g['dark'], .012)
    solid(ring(.92, .97), -.26, .06, g['dark'], .012); solid(ring(1.48, 1.53), -.26, .06, g['dark'], .012)
    # barrel: toothed drum, open cover, coiled mainspring
    solid(A.translate(gear_shape(BR, 72, .035, 0), *B), .02, .09, g['brass'], .010)
    solid(disc(BR - .07, B), .11, .012, mat('drum', '#121315', rough=.4), .004)
    pts = []
    for i in range(1500):
        th = i / 1500 * 2 * math.pi * 8.5; r = .13 + (BR - .23) * (i / 1500) ** .82
        pts.append((B[0] + r * math.cos(th), B[1] + r * math.sin(th), .135))
    tube(pts, .0085, mat('spring', '#9fb4d8', rough=.12))
    # jewel cups on plate
    for a in (18, -18, 162, -162): screw(pol(1.80, a), .055, 0, g['tip'], ang=a + 20)
    # tourbillon well
    lathe([(TR + .07, .02), (TR + .05, .05), (TR + .0, .05), (TR - .02, -.02), (TR - .02, -.30)], g['tip'], at=T)
    solid(disc(TR, T), -.31, .02, mat('well', '#0a0b0d', rough=.35, brushed='circ', grain=.5), .004)
    for a in range(0, 360, 6):
        c = pol(TR - .035, a); q = pol(TR - (.09 if a % 30 else .13), a)
        solid(bar((T[0] + c[0], T[1] + c[1]), (T[0] + q[0], T[1] + q[1]), .012), -.285, .01, g['white'], .002)
    im = render(f'{OUT}/base.png')
    return im

def gears():
    for k, (c, r, n, sp) in GEARS.items():
        reset(); g = mats()
        m = g['brass'] if k in ('g1', 'g4') else mat('rhod', '#b9bcc2', rough=.2, brushed='circ', grain=.3)
        solid(gear_shape(r, n, .042, sp, rim=.055, hub=.085, spoke_w=.04), 0, .05, m, .010)
        solid(gear_shape(r * .30, 12, .03, 0), .05, .07, g['steel'], .006)
        jewel((0, 0), .035, .10)
        render(f'{OUT}/{k}.png', size=r * 2 + .06, samples=64)

def tourbillon():
    # balance: oscillates inside the cage
    reset(); g = mats()
    solid(ring(.335, .385), 0, .06, g['gold'], .014, 3)
    for i in range(3): solid(rot(bar((0, 0), (0, .35), .05, .035), 120 * i), .005, .035, g['gold'], .010)
    for i in range(12):
        x, y = pol(.40, 30 * i + 15); solid(disc(.022, (x, y), 10), .008, .05, g['steel'], .006)
    pts = [((.05 + .17 * i / 700) * math.cos(i / 700 * math.tau * 5), (.05 + .17 * i / 700) * math.sin(i / 700 * math.tau * 5), .08) for i in range(700)]
    tube(pts, .0045, mat('hair', '#5577cc', rough=.15))
    solid(disc(.05), .05, .05, g['steel'], .012)
    render(f'{OUT}/balance.png', size=.90, samples=96)
    # cage: three polished arms, outer rim, seconds pointer
    reset(); g = mats()
    solid(ring(.515, .555), 0, .05, g['tip'], .014, 3)
    arms = []
    for i in range(3):
        arms.append(rot(unary_union([bar((0, 0), (.0, .53), .07, .035), LineString([pol(.53, t) for t in range(-26, 27, 2)]).buffer(.028)]), 120 * i))
    cage = fillet(unary_union(arms + [disc(.10)]), .035)
    solid(cage, .10, .055, g['steel'], .020, 3)
    for i in range(3): screw(pol(.50, 120 * i), .034, .15, g['gold'], ang=40)
    jewel((0, 0), .042, .15, g['gold'])
    render(f'{OUT}/cage.png', size=1.24, samples=96)

def bridges(g):
    """Skeleton top bridges as one flowing part."""
    parts = []
    for s in (1, -1):
        for a, r2, w in ((38, 1.88, .15), (136, 1.88, .15)):
            parts.append(bar(pol(.20, s * a), pol(r2, s * a), .15, w))
        parts.append(LineString([pol(1.33, s * a) for a in range(38, 137, 3)]).buffer(.045))      # side rails
    # tourbillon and barrel hoops
    parts += [ring(TR + .015, TR + .10, T), ring(BR - .02, BR + .075, B)]
    parts += [bar((0, .1), (0, BR * -1 + B[1]), .13), bar((0, -.1), (0, T[1] + TR + .05), .13), disc(.23)]
    parts += [bar((0, B[1] + BR), (0, 1.9), .16), bar((0, T[1] - TR), (0, -1.9), .16)]
    for (c, r, *_ ) in GEARS.values(): parts.append(disc(.085, c))
    gs = [v[0] for v in GEARS.values()]
    parts += [bar(gs[0], pol(1.33, 74), .07), bar(gs[1], pol(1.33, -70), .07), bar(gs[2], pol(1.33, 112), .07), bar(gs[3], pol(1.33, -108), .07)]
    s = fillet(unary_union(parts), .07)
    return s.difference(unary_union([disc(TR + .015, T), disc(BR - .02, B)]))

def bridge_layer():
    for n, (edge, top) in BRIDGE.items():
        reset(); g = mats(); g['tip'] = mat('edge', edge, rough=.13)
        br = bridges(g)
        anglage(br, .22, .13, g['tip'], mat('dlc', top, rough=.36, grain=.12, grain_scale=260), .024, .026)
        slot = []
        for s in (1, -1):                                        # lightening slots with dark floors
            for a in (38, 136): slot.append(bar(pol(.62 if a == 136 else .50, s * a), pol(1.16, s * a), .055))
        solid(unary_union(slot), .352, .010, g['black'], .003)
        for a in (60, 180, 300):                                 # barrel cross and ratchet
            q = pol(BR, a); solid(bar(B, (B[0] + q[0], B[1] + q[1]), .06, .075), .24, .08, g['tip'], .02, 3)
        solid(A.translate(gear_shape(.17, 24, .028, 0), *B), .32, .04, g['steel'], .008)
        screw(B, .085, .36, g['gold'], ang=55)
        for (c, r, *_ ) in GEARS.values(): jewel(c, .036, .35, g['gold'])
        for s in (1, -1):
            for a, r in ((38, 1.52), (136, 1.60), (38, .36), (136, .42)): screw(pol(r, s * a), .052, .35, g['steel'], ang=17 * s + a)
        screw((0, 1.70), .05, .35, g['steel'], ang=80); screw((0, -1.70), .05, .35, g['steel'], ang=10)
        for s in (1, -1):                                        # two data windows
            x, y = 1.02 * s, -1.0
            w = box(x - .235, y - .145, x + .235, y + .145).buffer(.035)
            solid(w.buffer(.055), .34, .10, g['tip'], .022, 3); solid(w, .435, .012, mat('win', '#050506', metal=0, rough=.35), .003)
        for s in (1, -1):                                        # power (left) and steps (right) scales
            arc = Polygon([pol(1.435, s * a) for a in range(62, 119, 2)] + [pol(1.60, s * a) for a in range(118, 61, -2)])
            solid(arc.buffer(.02), .33, .05, g['black'], .012)
            for i in range(11):
                a = 64 + 5.2 * i; hot = (i >= 9 and s == -1)
                solid(bar(pol(1.46, s * a), pol(1.53 if i % 5 else 1.575, s * a), .016), .38, .008, mat('hot', '#e01010', metal=0, emit=.15) if hot else g['white'], .001)
        im = render(f'{OUT}/bridge_{n}_raw.png', samples=110)
        with_shadow(im, 5, 7, 5, .75).save(f'{OUT}/bridge_{n}.png')

def flange_layer():
    for n, (d, l) in FLANGE.items():
        reset(); g = mats()
        solid(ring(1.93, 2.32), .42, .20, carbon('cf', d, l), .03, 3)
        solid(ring(1.885, 1.94), .40, .17, g['tip'], .02, 3)
        plots(g)
        pr = mat('dk', '#101216', metal=0, rough=.5) if n == 'white' else g['white']
        for m_ in range(60):
            if m_ % 5: solid(bar(pol(2.13, 6 * m_), pol(2.19, 6 * m_), .013), .62, .006, pr, .001)
        for h in range(12): screw(pol(2.07, 30 * h + 15), .062, .60, g['tip'], slot='spline')
        im = render(f'{OUT}/flange_{n}_raw.png', samples=110)
        with_shadow(im, 5, 7, 5, .75).save(f'{OUT}/flange_{n}.png')

def plots(g):
    r = []
    for h in range(12):
        a = 30 * h
        if h == 0: r += [plot(g, a + d, .085) for d in (-3.4, 3.4)]
        else: r.append(plot(g, a, .13 if h % 3 == 0 else .095))
    return r

def plot(g, a, w):
    s = rot(box(-w / 2, 1.68, w / 2, 2.10).buffer(.012), a)
    o = solid(s, .56, .12, g['tip'], .022, 3)
    solid(rot(box(-w / 2 + .022, 1.705, w / 2 - .022, 2.075), a), .672, .02, g['lume'], .006)
    return o

def accent():
    for n, col in ACC.items():
        reset(); holdout(plots(mats())); m = mat('acc', col, metal=.1, rough=.35, coat=.5, emit=.05)
        solid(ring(1.845, 1.893), .44, .09, m, .016, 3)
        solid(ring(TR - .025, TR + .02, T), .24, .10, m, .012, 3)
        solid(ring(BR - .055, BR - .015, B), .26, .08, m, .012, 3)
        for s in (1, -1):
            for a in (38,): solid(bar(pol(1.24, s * a), pol(1.38, s * a), .045), .355, .02, m, .008)
        for a in range(0, 360, 30):
            if a % 90 == 0 and a: solid(Polygon([pol(2.20, a - 1.6), pol(2.20, a + 1.6), pol(2.245, a + 2.4), pol(2.245, a - 2.4)]), .62, .012, m, .003)
        render(f'{OUT}/accent_{n}.png', samples=48)

def hands():
    for n, col in ACC.items():
        reset(); g = mats(); m = mat('acc', col, metal=.1, rough=.35, coat=.5, emit=.06)
        s = unary_union([Polygon([(-.020, -.42), (.020, -.42), (.008, 1.80), (-.008, 1.80)]), disc(.075), bar((0, -.40), (0, -.22), .085, .06)])
        solid(s, .16, .03, m, .008); solid(disc(.045), .19, .03, g['steel'], .012, 3); render(f'{OUT}/sec_{n}.png', size=4.2, samples=48)
        reset(); m = mat('acc', col, metal=.1, rough=.4, emit=.1)      # tourbillon seconds tip, gauge pointer
        solid(Polygon([(-.035, .47), (.035, .47), (0, .60)]), .2, .02, m, .004); render(f'{OUT}/tip_{n}.png', size=1.24, samples=32)
        reset(); m = mat('acc', col, metal=.1, rough=.4, emit=.1)
        solid(Polygon([(-.050, 0), (0, .10), (.050, 0)]), .2, .02, m, .006); render(f'{OUT}/ptr_{n}.png', size=.24, samples=32)
    for n, (metal, lum_) in HANDS.items():
        for kind, L, W in (('hour', 1.16, .150), ('min', 1.70, .118)):
            reset(); g = mats(); tip = mat('hm', metal, rough=.13); z = 0
            o = Polygon([(-W * .42, 0), (-W, L * .55), (-W, L * .80), (-.018, L), (.018, L), (W, L * .80), (W, L * .55), (W * .42, 0), (W * .34, -.30), (-W * .34, -.30)])
            i1 = Polygon([(-W * .30, .20), (-W * .66, L * .53), (W * .66, L * .53), (W * .30, .20)])
            lum = Polygon([(-W * .66, L * .59), (-W * .66, L * .785), (0, L * .93), (W * .66, L * .785), (W * .66, L * .59)])
            solid(unary_union([o, disc(.13)]).difference(i1).difference(lum.buffer(-.004)), z, .055, tip, .020, 3)
            solid(lum, z + .015, .03, mat('hl', lum_, metal=0, rough=.5, emit=.2), .006)
            solid(disc(.075), .05, .05, g['steel'], .018, 3)
            render(f'{OUT}/{kind}_{n}.png', size=4.2, samples=80)

if want('base'): base()
if want('gears'): gears()
if want('tourb'): tourbillon()
if want('bridge'): bridge_layer()
if want('flange'): flange_layer()
if want('accent'): accent()
if want('hands'): hands()
