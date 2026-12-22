"""ORRERY: a four-armed celestial carousel. Dial, tourbillon, Earth and a cut moonstone orbit a star field."""
from kit import *
OUT = sys.argv[1]; ONLY = sys.argv[2].split(',') if len(sys.argv) > 2 else None
want = lambda k: ONLY is None or k in ONLY
MET = {'steel': ('#bcc6d4', '#e3e9f2'), 'gold': ('#e0ab55', '#f5cd85'), 'rose': ('#d98f66', '#efae8a')}
STONE = {'sapphire': ('#0b1f7a', '#2a56d8', '#fff3e6'), 'ice': ('#8fb6e8', '#dfeaff', '#1a4fa8'), 'emerald': ('#04492c', '#12935a', '#f4fff6'), 'ruby': ('#6a0416', '#c8142e', '#fff0ea'), 'diamond': ('#dfe6f0', '#ffffff', '#8fb6e8')}
SKY = {'slate': (.55, 1.0, 1.35), 'violet': (1.7, .75, 1.15), 'aurora': (.45, 1.75, .95), 'onyx': (.35, .30, .24)}
PLATE = {'slate': ('#3a5270', '#f2f6fb'), 'navy': ('#0a1030', '#f2f6fb'), 'black': ('#0c0d10', '#f2f6fb'), 'pearl': ('#eef0f4', '#20242c')}
RD = 1.08                          # orbit radius of the satellites

def M(k='rose'):
    a, b = MET[k]
    return dict(au=mat('au', a, rough=.13), aus=mat('aus', a, rough=.22, brushed='circ', grain=.25), hi=mat('hi', b, rough=.07),
                steel=mat('steel', '#d4d6da', rough=.10), white=mat('white', '#f4f4f4', metal=0, rough=.5, emit=.12),
                gold=mat('gold', '#d9a45a', rough=.15), blue=mat('blue', '#1433a0', rough=.12))

def sky(tint):
    """Aventurine-glass sky painted directly: nebula, milky way, gold flecks and engraved star chart."""
    rs = np.random.default_rng(7); n = 1350
    y, x = np.mgrid[0:n, 0:n] / (n / 4.5) - 2.25; y = -y; r = np.hypot(x, y)
    from scipy.ndimage import gaussian_filter as gf, zoom
    def fbm(seed, base=4, octs=6):
        g = np.random.default_rng(seed); o = np.zeros((n, n))
        for i in range(octs):
            k = base * 2 ** i + 3; o += zoom(g.standard_normal((k, k)), n / k, order=3, mode='nearest', grid_mode=True)[:n, :n] * .55 ** i
        return (o - o.min()) / np.ptp(o)
    a, b = fbm(1), fbm(2); t = (x * .62 + y * .78) + .45 * (b - .5)
    milk = np.exp(-(t / .55) ** 2) * (.35 + a) ** 2.2
    col = np.array([5, 9, 26.]) * (1.25 - .30 * r)[..., None]
    col = col + milk[..., None] * np.array([46, 66, 142.]) + (np.exp(-(t / .28) ** 2) * b ** 3)[..., None] * np.array([150, 96, 150.])
    dust = np.exp(-((t - .05) / .12) ** 2) * (a > .5) * (a - .5) * 2.4; col *= (1 - .75 * dust.clip(0, 1))[..., None]
    col = col * np.array(tint); st = np.zeros((n, n, 3))
    for cnt, amp, sig in ((5200, 210, .55), (900, 900, .8), (120, 4200, 1.25)):
        l = np.zeros((n, n, 3)); px = rs.integers(0, n, (cnt, 2)); w = rs.power(.5, cnt)[:, None]
        tint = np.where(rs.random((cnt, 1)) < .3, [[1, .82, .55]], [[.86, .92, 1]]); l[px[:, 0], px[:, 1]] = amp * w * tint
        st += gf(l, (sig, sig, 0)) * 2.4
    col += st
    line = lambda d, w: np.clip(1 - np.abs(d) / w, 0, 1)
    eng = line(r - 1.72, .006) + .6 * line(r - 1.08, .005) + .5 * line(np.hypot(x - .28, y + .16) - 1.2, .005)
    th = np.arctan2(x, y); eng += (np.abs(r - 1.76) < .035) * line(((th / math.tau * 72) % 1 - .5) * 2 * math.pi * 1.76 / 72, .006)
    col += eng[..., None] * np.array([120, 92, 66.]) * .8
    v = np.clip(1.05 - (r / 2.3) ** 4 * .8, 0, 1); col *= v[..., None]
    im = Image.fromarray(np.dstack([col.clip(0, 255), np.full((n, n), 255)]).astype(np.uint8), 'RGBA')
    return down(im, 450)

def bezel():
    """Sloped seat in metal; 60 baguette stones as their own layer."""
    for k in MET:
        reset(.12); g = M(k)
        lathe([(2.34, .30), (2.34, .52), (2.24, .52), (2.215, .50), (2.21, .44), (1.98, .30), (1.965, .32), (1.93, .32), (1.915, .29), (1.915, .05)], g['au'])
        im = render(f'{OUT}/bezel_{k}_raw.png', samples=90)
        with_shadow(im, 4, 6, 6, .8).save(f'{OUT}/bezel_{k}.png')
    import colorsys
    for name in [*STONE, 'rainbow']:
        reset(.10); n = 60
        for i in range(n):
            a = 6 * i; w = math.radians(6) * .43; vs = []
            for r, z, s in ((2.00, .325, 1), (2.195, .445, 1), (2.04, .395, .52), (2.155, .465, .52)):
                for sg in (-1, 1): vs.append((r * math.sin(sg * w * s), r * math.cos(sg * w * s), z))
            fs = [f[::-1] for f in ((4, 5, 7, 6), (0, 1, 5, 4), (2, 6, 7, 3), (0, 4, 6, 2), (1, 3, 7, 5))]
            if name == 'rainbow':
                c = '#%02x%02x%02x' % tuple(int(255 * v) for v in colorsys.hsv_to_rgb((i / n + .97) % 1, .86, .92)); m = mat(f'rb{i}', c, metal=.5, rough=.05, coat=1)
            else:
                d, l, hr = STONE[name]; m = mat('hr', hr, metal=.55, rough=.05, coat=1) if i % 5 == 0 else mat(f'st{i % 3}', d if i % 3 else l, metal=.55, rough=.05 + .02 * (i % 3), coat=1)
            mesh(vs, fs, m, rot=math.radians(-a))
        render(f'{OUT}/stone_{name}.png', samples=90)

def arms():
    for k in MET:
        reset(); g = M(k)
        seat = {0: .78, 90: .36, 180: .56, 270: .40}
        s = [ring(.30, .40), disc(.20)]
        for a in seat:
            c = pol(RD, a); r = seat[a]
            for d in (-1, 1):                                    # twin curved struts per arm
                p0 = Vector(pol(.33, a + 38 * d)); p2 = Vector(pol(RD - r * .80, a + (26 if r > .5 else 16) * d)); p1 = Vector(pol(.55, a + 8 * d))
                pts = [tuple((1 - t) ** 2 * p0 + 2 * t * (1 - t) * p1 + t * t * p2) for t in np.linspace(0, 1, 20)]
                s.append(LineString(pts).buffer(.030))
            s.append(ring(r - .02, r + .045, c))
        for a in (45, 135, 225, 315): s.append(bar((0, 0), pol(.36, a), .05))
        body = fillet(unary_union(s), .035)
        for a in seat: body = body.difference(disc(seat[a] - .02, pol(RD, a)))
        anglage(body, 0, .11, g['hi'], g['aus'], .020, .024)
        for a in seat:
            c = pol(RD, a); r = seat[a]
            for j in range(3): 
                q = pol(r + .012, a + 60 + 120 * j); screw((c[0] + q[0], c[1] + q[1]), .030, .10, g['steel'], ang=a + 40 * j)
        # centre: sun wheel under a brilliant-cut stone
        solid(gear_shape(.27, 40, .03, 0), .09, .06, g['gold'], .010)
        from orrery_gem import brilliant; brilliant((0, 0), .17, .15, mat('sun', '#ffb84a', metal=.5, rough=.04, coat=1))
        im = render(f'{OUT}/arms_{k}.png', samples=110)

def dial():
    for p, (c, ink) in PLATE.items():
        reset(); M(); w = mat('ink', ink, metal=0, rough=.5, emit=.12)
        solid(disc(.735), 0, .06, mat('dl', c, metal=.6 if p != 'pearl' else .25, rough=.28, aniso=.8, coat=.4), .01)
        for i in range(60):
            if i % 5: solid(bar(pol(.655, 6 * i), pol(.692, 6 * i), .011), .06, .008, w, .001)
        text('ORRERY', (0, -.30), .092, w, .06, .008, 'Marcellus.ttf', bevel=.001, space=1.15)
        render(f'{OUT}/plate_{p}.png', size=1.66, samples=100)
    for k in MET:
        reset(.25); g = M(k)
        lathe([(.78, .0), (.78, .13), (.745, .14), (.725, .11), (.72, .06)], g['hi'])
        solid(ring(.700, .707), .06, .006, g['au'], .001)
        for i in range(0, 60, 5): solid(bar(pol(.555 if i % 15 else .52, 6 * i), pol(.685, 6 * i), .042 if i % 15 else .056), .06, .03, g['hi'], .010)
        text('XII', (0, .395), .16, g['hi'], .06, .02, 'Marcellus.ttf', bevel=.002)
        im = render(f'{OUT}/rim_{k}_raw.png', size=1.66, samples=100); with_shadow(im, 1, 2, 1.5, .55).save(f'{OUT}/rim_{k}.png')
        for kind, L, W in (('hour', .43, .060), ('min', .655, .046)):
            reset(.25); g = M(k)
            o = Polygon([(-W * .35, -.09), (-W, L * .45), (0, L), (W, L * .45), (W * .35, -.09)])
            solid(unary_union([o, disc(.05)]), 0, .035, g['hi'], .012, 3)
            solid(Polygon([(0, .10), (-W * .42, L * .47), (0, L * .86), (W * .42, L * .47)]), .03, .008, mat('lum', '#f6fbff', metal=0, rough=.5, emit=.35), .002)
            solid(disc(.03), .035, .03, g['steel'], .01, 3)
            render(f'{OUT}/{kind}_{k}.png', size=1.44, samples=64)

def tourb():
    for k in MET:
        reset(); g = M(k)
        solid(disc(.55), -.12, .02, mat('w', '#07080c', rough=.4, metal=.3), .004)
        lathe([(.56, -.1), (.56, .06), (.53, .07), (.515, .04), (.515, -.12)], g['hi'])
        for a in range(0, 360, 12): solid(bar(pol(.47, a), pol(.50, a), .010), -.1, .01, g['white'], .001)
        render(f'{OUT}/well_{k}.png', size=1.16, samples=80)
    reset(); g = M('gold')
    if 1:
        solid(ring(.255, .30), 0, .05, g['gold'], .012, 3)
        for i in range(2): solid(rot(bar((0, -.27), (0, .27), .035), 90 * i), .005, .03, g['gold'], .009)
        for i in range(8): solid(disc(.018, pol(.312, 45 * i + 22), 8), .008, .04, g['steel'], .005)
        tube([((.03 + .13 * i / 500) * math.cos(i / 500 * math.tau * 4.5), (.03 + .13 * i / 500) * math.sin(i / 500 * math.tau * 4.5), .07) for i in range(500)], .004, g['blue'])
        render(f'{OUT}/bal.png', size=.72, samples=80)
        reset(); g = M('steel')
        arms_ = [rot(unary_union([bar((0, 0), (0, .45), .055, .03), LineString([pol(.45, t) for t in range(-34, 35, 2)]).buffer(.020)]), 120 * i) for i in range(3)]
        solid(fillet(unary_union(arms_ + [disc(.075)]), .03), .1, .05, g['hi'], .017, 3)
        solid(ring(.445, .47), .0, .04, g['steel'], .01, 3)
        for i in range(3): screw(pol(.42, 120 * i), .026, .145, g['steel'], ang=30)
        jewel((0, 0), .034, .145, g['gold'])
        render(f'{OUT}/cage.png', size=1.0, samples=80)

def land_mask():
    import json
    p = os.path.join(HERE, '..', 'assets', 'ne_110m_land.geojson'); W, H = 1024, 512
    from PIL import ImageDraw
    im = Image.new('L', (W, H), 0); d = ImageDraw.Draw(im)
    for f in json.load(open(p))['features']:
        g = f['geometry']; ps = [g['coordinates']] if g['type'] == 'Polygon' else g['coordinates']
        for poly in ps: d.polygon([((x + 180) / 360 * W, (90 - y) / 180 * H) for x, y in poly[0]], fill=255)
    return im

def globe(frames=48):
    """Enamel and gold Earth turning on its axis; baked as animation frames."""
    reset(); W, H = 1024, 512
    lm = np.asarray(land_mask().filter(ImageFilter.GaussianBlur(.8))).astype(np.float32)[::-1] / 255
    img = bpy.data.images.new('land', W, H, float_buffer=True, is_data=True)
    img.pixels.foreach_set(np.dstack([lm] * 3 + [np.ones_like(lm)]).astype(np.float32).ravel()); img.update()
    m = bpy.data.materials.new('earth'); m.use_nodes = True; t = m.node_tree; p = t.nodes['Principled BSDF']
    tx = t.nodes.new('ShaderNodeTexImage'); tx.image = img; mx = t.nodes.new('ShaderNodeMix'); mx.data_type = 'RGBA'
    mx.inputs[6].default_value = srgb('#0b3fb0'); mx.inputs[7].default_value = srgb('#e0ac62')
    t.links.new(tx.outputs[0], mx.inputs[0]); t.links.new(mx.outputs[2], p.inputs['Base Color'])
    t.links.new(tx.outputs[0], p.inputs['Metallic']); bp = t.nodes.new('ShaderNodeBump'); bp.inputs['Distance'].default_value = .02; bp.inputs['Strength'].default_value = .6
    t.links.new(tx.outputs[0], bp.inputs['Height']); t.links.new(bp.outputs[0], p.inputs['Normal'])
    p.inputs['Roughness'].default_value = .22; p.inputs['Coat Weight'].default_value = .8; p.inputs['Coat Roughness'].default_value = .05
    o = ball(.37, (0, 0, 0), m, 96)
    ims = []
    for i in range(frames):
        q = 2 * math.pi * i / frames
        from mathutils import Matrix
        o.matrix_world = Matrix.Rotation(math.radians(-68), 4, 'X') @ Matrix.Rotation(math.radians(12), 4, 'Y') @ Matrix.Rotation(q, 4, 'Z')
        ims.append(render(f'{OUT}/earth_{i:02d}.png', size=.80, samples=40))
    return ims

def moon(frames=24):
    """A many-faceted cut stone that sparkles as it turns; loops every 1/12 turn."""
    reset(); r = .33; rows = 6; n = 12; vs = [(0, 0, r)]; fs = []
    for a in range(1, rows + 1):
        th = math.pi * .52 * a / rows
        for i in range(n): ph = math.tau * (i + .5 * (a % 2)) / n; vs.append((r * math.sin(th) * math.cos(ph), r * math.sin(th) * math.sin(ph), r * math.cos(th)))
    for i in range(n): fs.append((0, 1 + i, 1 + (i + 1) % n))
    for a in range(1, rows):
        A0 = 1 + (a - 1) * n; B0 = 1 + a * n; o = a % 2
        for i in range(n):
            j = (i + 1) % n
            if o: fs += [(A0 + i, B0 + j, A0 + j), (A0 + i, B0 + i, B0 + j)]
            else: fs += [(A0 + i, B0 + i, A0 + j), (B0 + i, B0 + j, A0 + j)]
    ms = [mat(f'cz{i}', c, metal=1, rough=.03) for i, c in enumerate(('#ffffff', '#b9d2ff', '#e9dcff', '#8fb0ea'))]
    s = bpy.context.scene; s.world.node_tree.nodes['Background'].inputs[1].default_value = 1.0
    o = mesh(vs, fs, ms[0])
    for q in ms[1:]: o.data.materials.append(q)
    for i, f in enumerate(o.data.polygons): f.material_index = (i // 2 + (i // 24)) % 2 + 2 * (i % 2)   # repeats every 30 degrees
    # tiny point lamps make single facets flash
    for i, (x, y, z) in enumerate(((-4, 5, 7), (3, 4, 8), (-5, -2, 7), (5, -3, 6), (1, 7, 6), (-1, -6, 7), (6, 1, 5))):
        l = bpy.data.lights.new('p', 'AREA'); l.energy = 260; l.size = .8; q = bpy.data.objects.new('p', l); q.location = (x, y, z)
        q.rotation_euler = (-Vector((x, y, z))).to_track_quat('-Z', 'Y').to_euler(); s.collection.objects.link(q)
    for i in range(frames):
        o.rotation_euler = (math.radians(14), math.radians(-10), 0); o.rotation_mode = 'XYZ'
        o.rotation_euler.z = math.tau / 12 * i / frames
        render(f'{OUT}/moon_{i:02d}.png', size=.72, samples=32)

if want('sky'):
    for n, t in SKY.items(): sky(t).save(f'{OUT}/sky_{n}.png')
if want('bezel'): bezel()
if want('arms'): arms()
if want('dial'): dial()
if want('tourb'): tourb()
if want('globe'): globe(int(os.environ.get('F', 48)))
if want('moon'): moon(int(os.environ.get('F', 24)))
