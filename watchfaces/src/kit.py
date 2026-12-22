"""Tiny watchmaking CAD kit: shapely outlines -> bevelled solids -> Cycles sprites.

1 unit = 100 px on the 450 px dial. +y is 12 o'clock. The key light is top-left.
"""
import math, os, sys, time
import bpy, numpy as np
from mathutils import Vector
from PIL import Image, ImageFilter
from shapely.geometry import Point, Polygon, LineString, box, MultiPolygon
from shapely.ops import unary_union
from shapely import affinity as A

HERE = os.path.dirname(os.path.abspath(__file__))
FONTS = os.path.join(HERE, '..', 'fonts')
Q = float(os.environ.get('Q', 1))          # quality multiplier for samples
SS = float(os.environ.get('SS', 1.5))      # supersampling before the final Lanczos reduction
CAM = 16.0

# ---------------------------------------------------------------- scene
def reset(fill=0):
    bpy.ops.wm.read_factory_settings(use_empty=True)
    s = bpy.context.scene
    s.render.engine = 'CYCLES'
    c = s.cycles
    c.device = 'CPU'; c.samples = max(8, int(96 * Q)); c.use_denoising = True
    c.denoising_prefilter = 'FAST'; c.denoising_quality = 'BALANCED'; s.render.use_persistent_data = False
    c.use_adaptive_sampling = True; c.adaptive_threshold = 0.02
    c.max_bounces = 6; c.sample_clamp_indirect = 6
    c.caustics_reflective = False; c.caustics_refractive = False
    s.render.film_transparent = True
    s.render.image_settings.file_format = 'PNG'
    s.render.image_settings.color_mode = 'RGBA'
    s.render.image_settings.color_depth = '16'
    s.view_settings.view_transform = 'Khronos PBR Neutral'
    cam = bpy.data.objects.new('cam', bpy.data.cameras.new('cam'))
    cam.location = (0, 0, CAM); s.collection.objects.link(cam); s.camera = cam
    cam.data.sensor_width = 36
    world(s, fill=fill)
    sun = bpy.data.objects.new('sun', bpy.data.lights.new('sun', 'SUN'))
    sun.data.energy = 2.2; sun.data.angle = math.radians(9)
    sun.rotation_euler = Vector((0.62, -0.80, -1.55)).to_track_quat('-Z', 'Y').to_euler()
    s.collection.objects.link(sun)
    MATS.clear()

def world(s, strength=1.0, fill=0):
    """Photographer's light tent: soft zenith gradient, bright key bank, thin rim strips."""
    H, W = 256, 512
    v, u = np.mgrid[0:H, 0:W]
    el = (v + .5) / H * math.pi - math.pi / 2
    az = (u + .5) / W * 2 * math.pi - math.pi
    x, y, z = np.cos(el) * np.cos(az), np.cos(el) * np.sin(az), np.sin(el)
    def bank(d, inner, outer):
        d = np.array(d, float); d /= np.linalg.norm(d)
        a = np.degrees(np.arccos(np.clip(x * d[0] + y * d[1] + z * d[2], -1, 1)))
        return np.clip((outer - a) / (outer - inner), 0, 1) ** 1.5
    L = 0.08 + 0.26 * np.clip(z, 0, 1) ** 2
    ph = -.6 * x + .8 * y                      # overhead strips: streaks on satin flats
    L += np.clip(z, 0, 1) ** 10 * (.34 * np.cos(ph * 24 + .6) + .20 * np.cos(ph * 51))
    L += 1.1 * np.clip(z, 0, 1) ** 8 * np.clip(.35 + 1.5 * (-.6 * x + .8 * y), 0, 2)
    L += fill * (.75 + .5 * np.clip(ph, -1, 1))
    L += 4.2 * bank((-.72, .80, .75), 16, 34)
    L += 1.9 * bank((.95, .25, .55), 8, 22)
    L += 1.3 * bank((.45, -.95, .5), 8, 24)
    L += 0.9 * bank((-1, -.45, .45), 6, 20)
    warm = np.stack([L * 1.02, L, L * .97, np.ones_like(L)], -1).astype(np.float32)
    im = bpy.data.images.new('env', W, H, float_buffer=True)
    im.pixels.foreach_set(warm.ravel()); im.update()
    w = bpy.data.worlds.new('w'); s.world = w; w.use_nodes = True
    n = w.node_tree; n.nodes.clear()
    e = n.nodes.new('ShaderNodeTexEnvironment'); e.image = im
    b = n.nodes.new('ShaderNodeBackground'); b.inputs[1].default_value = strength
    o = n.nodes.new('ShaderNodeOutputWorld')
    n.links.new(e.outputs[0], b.inputs[0]); n.links.new(b.outputs[0], o.inputs[0])

# ------------------------------------------------------------ materials
MATS = {}
def srgb(h):
    h = h.lstrip('#'); c = [int(h[i:i + 2], 16) / 255 for i in (0, 2, 4)]
    return tuple((v / 12.92 if v <= .04045 else ((v + .055) / 1.055) ** 2.4) for v in c) + (1,)

def mat(name, color='#c8c8c8', metal=1.0, rough=.25, aniso=0, grain=0, grain_scale=60,
        radial=False, coat=0, emit=0, trans=0, ior=1.45, brushed=None, spec=.5, sheen=None):
    """brushed: None | 'x' | 'y' | 'circ' directional micro-grain."""
    if name in MATS: return MATS[name]
    m = bpy.data.materials.new(name); m.use_nodes = True; t = m.node_tree
    p = t.nodes['Principled BSDF']; I = p.inputs
    I['Base Color'].default_value = srgb(color); I['Metallic'].default_value = metal
    I['Roughness'].default_value = rough; I['IOR'].default_value = ior
    I['Specular IOR Level'].default_value = spec
    I['Coat Weight'].default_value = coat; I['Coat Roughness'].default_value = .04
    I['Transmission Weight'].default_value = trans
    if emit:
        I['Emission Color'].default_value = srgb(color); I['Emission Strength'].default_value = emit
    if aniso:
        I['Anisotropic'].default_value = aniso
        tg = t.nodes.new('ShaderNodeTangent'); tg.direction_type = 'RADIAL'; tg.axis = 'Z'
        t.links.new(tg.outputs[0], I['Tangent'])
        if radial: I['Anisotropic Rotation'].default_value = .25
    if brushed or grain:
        co = t.nodes.new('ShaderNodeTexCoord'); src = co.outputs['Object']
        if brushed == 'circ' or brushed == 'ray':
            sp = t.nodes.new('ShaderNodeSeparateXYZ'); t.links.new(src, sp.inputs[0])
            ln = t.nodes.new('ShaderNodeVectorMath'); ln.operation = 'LENGTH'
            fl = t.nodes.new('ShaderNodeVectorMath'); fl.operation = 'MULTIPLY'; fl.inputs[1].default_value = (1, 1, 0)
            nm = t.nodes.new('ShaderNodeVectorMath'); nm.operation = 'NORMALIZE'
            t.links.new(src, fl.inputs[0]); t.links.new(fl.outputs[0], ln.inputs[0]); t.links.new(fl.outputs[0], nm.inputs[0])
            sc = t.nodes.new('ShaderNodeVectorMath'); sc.operation = 'SCALE'
            t.links.new(nm.outputs[0], sc.inputs[0]); sc.inputs['Scale'].default_value = 1.2 if brushed == 'circ' else 60
            cb = t.nodes.new('ShaderNodeCombineXYZ'); 
            mu = t.nodes.new('ShaderNodeMath'); mu.operation = 'MULTIPLY'; mu.inputs[1].default_value = 90 if brushed == 'circ' else .6
            t.links.new(ln.outputs['Value'], mu.inputs[0]); t.links.new(mu.outputs[0], cb.inputs[2])
            ad = t.nodes.new('ShaderNodeVectorMath'); ad.operation = 'ADD'
            t.links.new(sc.outputs[0], ad.inputs[0]); t.links.new(cb.outputs[0], ad.inputs[1])
            src = ad.outputs[0]; scale = 1
        else:
            mp = t.nodes.new('ShaderNodeMapping'); t.links.new(src, mp.inputs[0])
            mp.inputs['Scale'].default_value = {'x': (.03, 1, 1), 'y': (1, .03, 1), None: (1, 1, 1)}[brushed]
            src = mp.outputs[0]; scale = grain_scale
        nz = t.nodes.new('ShaderNodeTexNoise'); nz.inputs['Scale'].default_value = scale
        nz.inputs['Detail'].default_value = 3; t.links.new(src, nz.inputs['Vector'])
        bp = t.nodes.new('ShaderNodeBump'); bp.inputs['Strength'].default_value = grain or .15
        bp.inputs['Distance'].default_value = .01
        t.links.new(nz.outputs[0], bp.inputs['Height']); t.links.new(bp.outputs[0], I['Normal'])
    MATS[name] = m
    return m

def carbon(name, dark='#050607', light='#4a4f56', scale=15, stretch=15, rough=.36, angle=6, warp=.42):
    """Layered thin-ply carbon: warped damascus-like bands."""
    if name in MATS: return MATS[name]
    m = bpy.data.materials.new(name); m.use_nodes = True; t = m.node_tree; N = t.nodes; Lk = t.links.new
    p = N['Principled BSDF']
    co = N.new('ShaderNodeTexCoord'); mp = N.new('ShaderNodeMapping'); Lk(co.outputs['Object'], mp.inputs[0])
    mp.inputs['Rotation'].default_value = (0, 0, math.radians(angle))
    nz = N.new('ShaderNodeTexNoise'); nz.inputs['Scale'].default_value = 1.6; nz.inputs['Detail'].default_value = 2
    Lk(mp.outputs[0], nz.inputs['Vector'])
    sb = N.new('ShaderNodeVectorMath'); sb.operation = 'SCALE'; sb.inputs['Scale'].default_value = warp; Lk(nz.outputs['Color'], sb.inputs[0])
    ad = N.new('ShaderNodeVectorMath'); Lk(mp.outputs[0], ad.inputs[0]); Lk(sb.outputs[0], ad.inputs[1])
    s2 = N.new('ShaderNodeVectorMath'); s2.operation = 'MULTIPLY'; s2.inputs[1].default_value = (1 / stretch, 1, 1); Lk(ad.outputs[0], s2.inputs[0])
    n2 = N.new('ShaderNodeTexNoise'); n2.inputs['Scale'].default_value = scale; n2.inputs['Detail'].default_value = 5; n2.inputs['Roughness'].default_value = .62
    Lk(s2.outputs[0], n2.inputs['Vector'])
    r = N.new('ShaderNodeValToRGB'); e = r.color_ramp.elements
    e[0].position = .44; e[0].color = srgb(dark); e[1].position = .62; e[1].color = srgb(light)
    k = e.new(.50); k.color = tuple(.75 * a + .25 * b for a, b in zip(srgb(dark), srgb(light)))
    Lk(n2.outputs[0], r.inputs[0]); Lk(r.outputs[0], p.inputs['Base Color'])
    p.inputs['Metallic'].default_value = .35; p.inputs['Roughness'].default_value = rough
    MATS[name] = m; return m

def geneva(name, color, width=.20, angle=35, rough=.24, strength=.5):
    """Cotes de Geneve: parallel scalloped stripes."""
    if name in MATS: return MATS[name]
    m = mat(name, color, rough=rough); t = m.node_tree; N = t.nodes; p = N['Principled BSDF']
    co = N.new('ShaderNodeTexCoord'); mp = N.new('ShaderNodeMapping'); mp.inputs['Rotation'].default_value = (0, 0, math.radians(angle))
    w = N.new('ShaderNodeTexWave'); w.wave_type = 'BANDS'; w.bands_direction = 'X'; w.wave_profile = 'SAW'; w.inputs['Scale'].default_value = .314 / width
    b = N.new('ShaderNodeBump'); b.inputs['Strength'].default_value = strength; b.inputs['Distance'].default_value = width * .25
    t.links.new(co.outputs['Object'], mp.inputs[0]); t.links.new(mp.outputs[0], w.inputs['Vector'])
    t.links.new(w.outputs['Fac'], b.inputs['Height']); t.links.new(b.outputs[0], p.inputs['Normal'])
    return m

def anglage(shape, z, h, edge, top, w=.026, bevel=.022):
    """Polished bevelled body with an inset satin top: the hand-finished bridge look."""
    solid(shape, z, h, edge, bevel, 3)
    solid(shape.buffer(-w), z + h - .004, .008, top, .002)

def holdout(objs):
    for o in objs:
        if o: o.is_holdout = True

# ------------------------------------------------------------- geometry
def link(o, m=None):
    bpy.context.scene.collection.objects.link(o)
    if m: o.data.materials.append(m)
    return o

def solid(shape, z, h, m, bevel=.012, seg=2, org=(0, 0)):
    """Extrude a shapely (multi)polygon from z to z+h with a polished bevel. org: texture centre."""
    if shape.is_empty: return None
    polys = shape.geoms if hasattr(shape, 'geoms') else [shape]
    out = None
    for pg in polys:
        if pg.geom_type != 'Polygon' or pg.area < 1e-5: continue
        inner = pg.simplify(.0008)
        if inner.geom_type != 'Polygon': continue
        cu = bpy.data.curves.new('s', 'CURVE'); cu.dimensions = '2D'; cu.fill_mode = 'BOTH'
        b = min(bevel, h * .45); cu.bevel_depth = b; cu.bevel_resolution = seg; cu.offset = -b
        cu.extrude = max(h / 2 - b, 0)
        for ring in [inner.exterior, *inner.interiors]:
            pts = list(ring.coords)[:-1]
            if len(pts) < 3: continue
            sp = cu.splines.new('POLY'); sp.points.add(len(pts) - 1); sp.use_cyclic_u = True
            for q, (x, y, *_) in zip(sp.points, pts): q.co = (x - org[0], y - org[1], 0, 1)
        o = bpy.data.objects.new('s', cu); o.location = (*org, z + h / 2)
        out = link(o, m)
    return out

def lathe(profile, m, seg=256, at=(0, 0), smooth=True):
    """Revolve [(r,z),...] about z."""
    vs, fs = [], []
    n = len(profile)
    for i in range(seg):
        a = 2 * math.pi * i / seg
        for r, z in profile: vs.append((r * math.cos(a), r * math.sin(a), z))
    for i in range(seg):
        j = (i + 1) % seg
        for k in range(n - 1): fs.append((i * n + k, j * n + k, j * n + k + 1, i * n + k + 1))
    me = bpy.data.meshes.new('l'); me.from_pydata(vs, [], fs); me.update()
    if smooth:
        me.polygons.foreach_set('use_smooth', [True] * len(me.polygons))
        me.set_sharp_from_angle(angle=math.radians(25))
    o = bpy.data.objects.new('l', me); o.location = (*at, 0); return link(o, m)

def mesh(vs, fs, m, at=(0, 0, 0), rot=0):
    me = bpy.data.meshes.new('m'); me.from_pydata(vs, [], fs); me.update(calc_edges=True)
    o = bpy.data.objects.new('m', me); o.location = at; o.rotation_euler.z = rot; return link(o, m)

def ball(r, at, m, seg=64):
    bpy.ops.mesh.primitive_uv_sphere_add(segments=seg, ring_count=seg // 2, radius=r, location=at)
    o = bpy.context.object; bpy.ops.object.shade_smooth(); o.data.materials.append(m); return o

def tube(pts, r, m, cyclic=False):
    cu = bpy.data.curves.new('t', 'CURVE'); cu.dimensions = '3D'; cu.bevel_depth = r; cu.bevel_resolution = 3
    sp = cu.splines.new('POLY'); sp.points.add(len(pts) - 1); sp.use_cyclic_u = cyclic
    for q, p in zip(sp.points, pts): q.co = (*p, 1)
    return link(bpy.data.objects.new('t', cu), m)

_fonts = {}
def text(s, at, size, m, z, h=.02, font='SairaXC-Bold.ttf', rot=0, bevel=.003, space=1, align='CENTER'):
    if font not in _fonts or _fonts[font] not in list(bpy.data.fonts):
        _fonts[font] = bpy.data.fonts.load(os.path.join(FONTS, font))
    cu = bpy.data.curves.new('x', 'FONT'); cu.body = s; cu.font = _fonts[font]; cu.size = size
    cu.align_x = align; cu.align_y = 'CENTER'; cu.extrude = h / 2; cu.bevel_depth = bevel; cu.space_character = space
    o = bpy.data.objects.new('x', cu); o.location = (*at, z + h / 2); o.rotation_euler.z = math.radians(rot)
    return link(o, m)

def pol(r, deg):           # clock angle: 0 = 12 o'clock, clockwise
    a = math.radians(90 - deg); return (r * math.cos(a), r * math.sin(a))
def disc(r, at=(0, 0), n=48): return Point(at).buffer(r, quad_segs=n)
def ring(r1, r2, at=(0, 0)): return disc(r2, at, 64).difference(disc(r1, at, 64))
def rot(s, deg, o=(0, 0)): return A.rotate(s, -deg, origin=o)
def soften(s, r): return s.buffer(r).buffer(-2 * r).buffer(r)
def fillet(s, r): return s.buffer(r).buffer(-r)          # fill inside corners
def bar(p, q, w1, w2=None):
    w2 = w2 or w1
    return unary_union([Point(p).buffer(w1 / 2), Point(q).buffer(w2 / 2)]).convex_hull

def gear_shape(r, teeth, depth, spokes=5, rim=.07, hub=.10, spoke_w=.045):
    pts = []
    for i in range(teeth):
        a0 = 2 * math.pi * i / teeth; p = 2 * math.pi / teeth
        for f, rr in ((-.30, r - depth), (-.13, r - depth * .25), (-.05, r), (.05, r), (.13, r - depth * .25), (.30, r - depth)):
            pts.append((rr * math.cos(a0 + f * p), rr * math.sin(a0 + f * p)))
    g = Polygon(pts)
    if spokes:
        hole = disc(r - depth - rim).difference(disc(hub))
        sp = unary_union([rot(box(-spoke_w / 2, 0, spoke_w / 2, r), 360 / spokes * i) for i in range(spokes)])
        g = g.difference(hole.difference(sp).buffer(-.012).buffer(.012))
    return g

def screw(at, r, z, m, slot='line', ang=30, dark=None):
    s = disc(r, at)
    if slot == 'line': cut = A.rotate(box(at[0] - r * 1.1, at[1] - r * .16, at[0] + r * 1.1, at[1] + r * .16), ang, origin=at)
    else:   # spline socket
        cut = unary_union([disc(r * .40, at)] + [disc(r * .15, (at[0] + r * .42 * math.cos(i * math.tau / 12), at[1] + r * .42 * math.sin(i * math.tau / 12)), 8) for i in range(12)])
    solid(s, z, .02, dark or mat('screwpit', '#101114', rough=.5), .004)
    solid(s.difference(cut), z + .02, .035, m, .010)

def jewel(at, r, z, setting=None):
    ru = mat('ruby', '#c0083a', metal=0, rough=.05, coat=1, emit=.10)
    solid(disc(r, at).difference(disc(r * .28, at)), z, .05, ru, .02, 3)
    solid(disc(r * .3, at), z, .03, mat('pivot', '#e8e8ea', rough=.12), .008)
    if setting: solid(ring(r, r * 1.42, at), z, .045, setting, .012, 3)

# --------------------------------------------------------------- output
def render(path, size=4.5, center=(0, 0), px=None, samples=None):
    """Render a size x size unit window to px (default 100 px/unit), supersampled."""
    if os.environ.get('RESUME') and os.path.exists(path): return Image.open(path).convert('RGBA')
    s = bpy.context.scene; px = px or round(size * 100)
    s.render.resolution_x = s.render.resolution_y = round(px * SS)
    s.camera.location.x, s.camera.location.y = center
    s.camera.data.lens = 36 * CAM / size
    if samples: s.cycles.samples = max(8, int(samples * Q))
    t = time.time(); tmp = path + '.tmp.png'; s.render.filepath = tmp
    os.makedirs(os.path.dirname(path) or '.', exist_ok=True)
    bpy.ops.render.render(write_still=True)
    im = down(Image.open(tmp).convert('RGBA'), px); os.remove(tmp); im.save(path)
    print(f'{os.path.basename(path)} {px}px {time.time() - t:.0f}s', flush=True)
    return im

def down(im, px):
    a = np.asarray(im).astype(np.float32) / 255; a[..., :3] *= a[..., 3:]
    ch = [np.asarray(Image.fromarray(a[..., i]).resize((px, px), Image.LANCZOS)) for i in range(4)]
    a = np.stack(ch, -1).clip(0, 1); al = np.maximum(a[..., 3:], 1e-4); a[..., :3] = (a[..., :3] / al).clip(0, 1)
    return Image.fromarray((a * 255 + .5).astype(np.uint8), 'RGBA')

def shadow_of(im, blur, opacity, grow=0):
    """Soft black silhouette used as a moving part's cast shadow."""
    a = im.getchannel('A')
    if grow: a = a.filter(ImageFilter.MaxFilter(grow * 2 + 1))
    a = a.filter(ImageFilter.GaussianBlur(blur)).point(lambda v: int(v * opacity))
    o = Image.new('RGBA', im.size, (0, 0, 0, 0)); o.putalpha(a); return o

def with_shadow(im, dx, dy, blur, opacity):
    """Bake a drop shadow beneath a static upper layer so it falls on moving parts below."""
    sh = Image.new('RGBA', im.size, (0, 0, 0, 0)); sh.paste(shadow_of(im, blur, opacity), (dx, dy))
    return Image.alpha_composite(sh, im)
