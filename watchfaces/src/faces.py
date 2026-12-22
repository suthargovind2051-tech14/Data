"""Scene graphs for the four faces, written as Watch Face Format v1 XML.

Every visual choice is its own ListConfiguration so parts can be mixed freely on the watch.
"""
from xml.sax.saxutils import quoteattr as q

SEC = '[SECOND_MILLISECOND]'
META = {}          # sprite name -> (w, h, pivotX, pivotY), filled in by build.py

def el(tag, *kids, **a):
    for k in ('x', 'y', 'width', 'height'):                      # the format wants whole pixels
        if isinstance(a.get(k), float): a[k] = round(a[k])
    at = ''.join(f' {k}={q(str(v))}' for k, v in a.items() if v is not None)
    body = ''.join(k for k in kids if k)
    return f'<{tag}{at}>{body}</{tag}>' if body else f'<{tag}{at}/>'

def amb(v, target='alpha'): return el('Variant', mode='AMBIENT', target=target, value=v)
def turn(expr): return el('Transform', target='angle', value=expr) if expr else ''

_n = 0
def group(*kids, x=0, y=0, w=450, h=450, angle=None, ambient=None, gyro=None, alpha=None, name=None):
    global _n; _n += 1
    return el('Group', turn(angle), amb(ambient) if ambient is not None else '', el('Gyro', **gyro) if gyro else '', *kids,
              name=name or f'g{_n}', x=round(x, 2), y=round(y, 2), width=w, height=h, pivotX=.5, pivotY=.5, alpha=alpha)

def img(res, cx=225, cy=225, angle=None, ambient=None, gyro=None, alpha=None, dx=0, dy=0, **tf):
    """Sprite placed by its original centre. Extra keywords are animated targets, e.g. scaleX='...'."""
    w, h, px, py = META[res]
    return el('PartImage', turn(angle), *[el('Transform', target=t.rstrip('_'), value=v) for t, v in tf.items()], amb(ambient) if ambient is not None else '', el('Gyro', **gyro) if gyro else '', el('Image', resource=res),
              x=round(cx - w * px + dx, 2), y=round(cy - h * py + dy, 2), width=w, height=h, pivotX=px, pivotY=py, alpha=alpha)

def spin(res, cx, cy, angle, dx=2, dy=3):
    """Moving part plus a shadow that turns with it but always falls the same way."""
    return img(res + '_sh', cx, cy, angle, dx=dx, dy=dy) + img(res, cx, cy, angle)

def pulse(res, expr, *a): return img(res, *a, alpha_=expr)

def anim(res, cx, cy, w, h): 
    return el('PartAnimatedImage', el('AnimationController', play='ON_VISIBLE', delayPlay=0, delayRepeat=0, repeat='TRUE', loopCount=1, resumePlayBack='TRUE', beforePlaying='DO_NOTHING', afterPlaying='DO_NOTHING'),
              el('AnimatedImage', resource=res, format='WEBP', thumbnail=res + '_still'), x=round(cx - w / 2, 2), y=round(cy - h / 2, 2), width=w, height=h)

def text(expr, x, y, w, h, size, font, color, ambient=None, fmt='%s', name=None):
    return el('PartText', amb(ambient) if ambient is not None else '', el('Text', el('Font', el('Template', fmt, el('Parameter', expression=expr)), family=font, size=round(size), color=color), align='CENTER'), x=x, y=y, width=w, height=h, name=name)

def clock(kind, res, cx=225, cy=225, R=225, dx=0, dy=0, ambient=None, alpha=None):
    w, h, px, py = META[res]
    tag = {'h': 'HourHand', 'm': 'MinuteHand', 's': 'SecondHand'}[kind]
    hand = el(tag, el('Sweep', frequency=15) if kind == 's' else '', resource=res, x=round(R - w * px, 2), y=round(R - h * py, 2), width=w, height=h, pivotX=px, pivotY=py)
    return el('AnalogClock', hand, amb(ambient) if ambient is not None else '', x=cx - R + dx, y=cy - R + dy, width=2 * R, height=2 * R, alpha=alpha)

def hands(h, m, amb_alpha=190, d=(3, 5), **k):
    """Hour and minute hands with layered shadows."""
    return (clock('h', h + '_sh', dx=d[0], dy=d[1], ambient=0, **k) + clock('h', h, ambient=amb_alpha, **k) +
            clock('m', m + '_sh', dx=d[0] + 2, dy=d[1] + 2, ambient=0, **k) + clock('m', m, ambient=amb_alpha, **k))
def second(s, d=(6, 9)): return clock('s', s + '_sh', dx=d[0], dy=d[1], ambient=0) + clock('s', s, ambient=0)

def choose(cid, opts, fn):
    return el('ListConfiguration', *[el('ListOption', group(fn(o)), id=o) for o in opts], id=cid)
def flag(cid, on, off=None):
    return el('BooleanConfiguration', el('BooleanOption', group(on), id='TRUE'), *( [el('BooleanOption', group(off), id='FALSE')] if off else []), id=cid)

def tilt(n): 
    c = lambda s: f'({n}/45) * clamp([ACCELEROMETER_ANGLE_{s}], -45, 45)'
    return dict(x=c('X'), y=c('Y'))

def slot(i, name, x, y, w, h, size, font, color, provider, ptype, r=6, title=False):
    """User-assignable data window (any app's complication)."""
    P = el; bx = dict(x=0, y=0, width=w, height=h)
    def txt(expr, yy, hh, sz, col): return P('PartText', P('Text', P('Font', P('Template', '%s', P('Parameter', expression=expr)), family=font, size=round(sz), color=col), align='CENTER', ellipsis='TRUE', maxLines=1), x=0, y=yy, width=w, height=hh)
    st = txt('[COMPLICATION.TEXT]', 0, h, size, color)
    if title:
        st = P('Condition', P('Expressions', P('Expression', '<![CDATA[[COMPLICATION.TITLE] != null]]>', name='t')),
               P('Compare', group(txt('[COMPLICATION.TITLE]', h * .10, h * .32, size * .62, color) + txt('[COMPLICATION.TEXT]', h * .40, h * .46, size, color), w=w, h=h), expression='t'),
               P('Default', group(txt('[COMPLICATION.TEXT]', h * .25, h * .5, size, color), w=w, h=h)))
    s = min(w, h) * .72
    ic = P('PartImage', P('Image', resource='[COMPLICATION.MONOCHROMATIC_IMAGE]'), x=round((w - s) / 2, 2), y=round((h - s) / 2, 2), width=round(s, 2), height=round(s, 2), tintColor=color)
    return P('ComplicationSlot', P('DefaultProviderPolicy', defaultSystemProvider=provider, defaultSystemProviderType=ptype), P('BoundingRoundBox', **bx, cornerRadius=r), amb(0),
             P('Complication', st, type='SHORT_TEXT'), P('Complication', st, type='RANGED_VALUE'), P('Complication', ic, type='MONOCHROMATIC_IMAGE'),
             x=x, y=y, width=w, height=h, slotId=i, name=name.replace(' ', '_'), displayName=name, supportedTypes='SHORT_TEXT RANGED_VALUE MONOCHROMATIC_IMAGE EMPTY', isCustomizable='TRUE')

def P(x, y): return 225 + 100 * x, 225 - 100 * y

# ------------------------------------------------------------------ faces
def apex():
    T = P(0, -.90)
    acc = ['orange', 'slate', 'red', 'yellow', 'green', 'white']; hd = ['titanium', 'black', 'rose']
    gears = (spin('g1', *P(.70, .20), f'{SEC} * 6') + spin('g2', *P(-.68, .26), f'{SEC} * -7.5') + spin('g3', *P(.86, -.42), f'{SEC} * -10.5') + spin('g4', *P(-.84, -.36), f'{SEC} * 9.6'))
    tb = spin('balance', *T, f'115 * sin({SEC} * 9.42477796)', 2, 3) + spin('cage', *T, f'{SEC} * 6', 3, 5) + choose('accent', acc, lambda a: img(f'tip_{a}', *T, f'{SEC} * 6'))
    ptr = lambda a: (group(img(f'ptr_{a}', 225 - 131, 225, '90'), angle='(50 - [BATTERY_PERCENT]) * 0.52') +
                     group(img(f'ptr_{a}', 225 + 131, 225, '-90'), angle='(clamp([STEP_PERCENT], 0, 100) - 50) * -0.52'))
    scene = (group(group(img('base'), gears, tb, gyro=tilt(3)),
                   choose('bridge', ['dlc', 'slate', 'titanium', 'rose'], lambda b: img(f'bridge_{b}')),
                   choose('bezel', ['slate', 'black', 'white', 'ember'], lambda f: img(f'flange_{f}')),
                   choose('accent', acc, lambda a: img(f'accent_{a}') + ptr(a)), ambient=0, name='movement') +
             img('aod', alpha=0, ambient=255) +
             slot(0, 'Left window', 98, 311, 49, 29, 17.5, 'saira', '#F2F4F7', 'DAY_OF_WEEK', 'SHORT_TEXT') +
             slot(1, 'Right window', 303, 311, 49, 29, 17.5, 'saira', '#F2F4F7', 'DATE', 'SHORT_TEXT') +
             choose('hands', hd, lambda h: hands(f'hour_{h}', f'min_{h}')) +
             flag('seconds', choose('accent', acc, lambda a: second(f'sec_{a}'))))
    cfg = [('accent', 'Accent colour', acc), ('bezel', 'Carbon bezel', ['slate', 'black', 'white', 'ember']), ('bridge', 'Bridges', ['dlc', 'slate', 'titanium', 'rose']),
           ('hands', 'Hands', hd), ('seconds', 'Seconds hand', bool)]
    return scene, cfg

def sovereign():
    M = ['steel', 'gold', 'rose']; dials = ['slate', 'sapphire', 'emerald', 'oxblood', 'onyx', 'champagne', 'silver']
    bz = [f'{s}_{m}' for s in ('fluted', 'smooth', 'gem') for m in M]
    moon = '[MOON_PHASE_POSITION] * 6.0952'      # days since new moon -> half a turn per lunation
    dcol = lambda d: '#15161A' if d in ('champagne', 'silver') else '#F6F3EA'
    date = lambda d: text('[DAY]', 344, 208, 38, 34, 24, 'marcellus', '#15161A')
    scene = (group(img('moondisc', *P(0, -.86), angle=moon),
                   choose('dial', dials, lambda d: img(f'dial_{d}')), img('datewheel'), date(0),
                   img('shimmer', gyro=dict(angle='[ACCELEROMETER_ANGLE_X] * 1.3 + [ACCELEROMETER_ANGLE_Y] * 0.9')),
                   choose('markers', M, lambda m: img(f'marker_{m}')), choose('bezel', bz, lambda b: img(f'bezel_{b}')), ambient=0, name='dialgroup') +
             img('aod', alpha=0, ambient=255) +
             slot(0, 'Dial window', 104, 199, 64, 52, 19, 'marcellus', '#F6F3EA', 'EMPTY', 'EMPTY', 26, True) +
             choose('hands', M, lambda m: hands(f'hour_{m}', f'min_{m}')) +
             flag('seconds', choose('hands', M, lambda m: second(f'sec_{m}'))))
    cfg = [('dial', 'Dial', dials), ('bezel', 'Bezel', bz), ('markers', 'Markers', M), ('hands', 'Hands', M), ('seconds', 'Seconds hand', bool)]
    return scene, cfg

FN = {'power': '[BATTERY_PERCENT] * 2.4 - 120', 'steps': 'clamp([STEP_PERCENT], 0, 100) * 3 - 150', 'seconds': f'{SEC} * 6', 'day24': '[SECONDS_IN_DAY] / 240', 'week': '([DAY_OF_WEEK] - 1) * 51.42857'}
def chrono():
    M = ['steel', 'gold', 'rose']; dials = ['slate', 'white', 'black', 'ice', 'green', 'salmon']; subs = ['slate', 'black', 'green', 'wine']
    bz = ['slate', 'black', 'green', 'wine', 'steel']; acc = ['orange', 'red', 'yellow', 'blue', 'white']; H = P(-.90, 0)
    fn = lambda c, o: choose(c, o, lambda f: img(f'func_{f}', *(P(.90, 0) if c == 'right' else P(0, -.90))) + spin('subhand', *(P(.90, 0) if c == 'right' else P(0, -.90)), FN[f], 1.5, 2.5))
    ro = ['power', 'steps', 'seconds', 'day24', 'week']; bo = ['steps', 'power', 'seconds', 'day24', 'week']
    scene = (group(group(img('well', *H), spin('balance', *H, f'120 * sin({SEC} * 9.42477796)', 3, 5), gyro=tilt(2)),
                   choose('dial', dials, lambda d: img(f'dial_{d}')),
                   choose('subdials', subs, lambda s: img(f'sub_{s}', *P(.90, 0)) + img(f'sub_{s}', *P(0, -.90))),
                   choose('metal', M, lambda m: img(f'metal_{m}')), choose('bezel', bz, lambda b: img(f'bezel_{b}')),
                   fn('right', ro), fn('bottom', bo), text('[DAY]', 301, 301, 30, 30, 17.5, 'saira', '#FFFFFF'), ambient=0, name='dialgroup') +
             img('aod', alpha=0, ambient=255) +
             choose('metal', M, lambda m: hands(f'hour_{m}', f'min_{m}')) + flag('seconds', choose('accent', acc, lambda a: second(f'sec_{a}'))))
    cfg = [('dial', 'Dial', dials), ('bezel', 'Ceramic bezel', bz), ('subdials', 'Subdials', subs), ('metal', 'Metal and hands', M), ('accent', 'Seconds colour', acc),
           ('right', 'Right subdial shows', ro), ('bottom', 'Lower subdial shows', bo), ('seconds', 'Seconds hand', bool)]
    return scene, cfg

def orrery():
    M = ['steel', 'gold', 'rose']; st = ['sapphire', 'ice', 'emerald', 'ruby', 'diamond', 'rainbow']; sk = ['slate', 'violet', 'aurora', 'onyx']; pl = ['slate', 'navy', 'black', 'pearl']
    spd = {'slow': f'([MINUTE] % 10) * 36 + {SEC} * 0.6', 'lively': f'{SEC} * 6', 'still': '0'}; R = 108
    def carousel(s):
        A = spd[s]; up = f'0 - ({A})'
        def sat(kids, dx, dy, w): return group(kids, x=225 + dx - w / 2, y=225 + dy - w / 2, w=w, h=w, angle=up)
        c = lambda k: 83
        dial = (group(choose('dial', pl, lambda p: img(f'plate_{p}', 83, 83)), w=166, h=166, ambient=0) + choose('metal', M, lambda m: img(f'rim_{m}', 83, 83, ambient=120)) +
                choose('metal', M, lambda m: (clock('h', f'hour_{m}_sh', 83, 83, 72, 1.5, 2.5, 0) + clock('h', f'hour_{m}', 83, 83, 72, ambient=220) + clock('m', f'min_{m}_sh', 83, 83, 72, 2, 3.5, 0) + clock('m', f'min_{m}', 83, 83, 72, ambient=220))))
        tb = choose('metal', M, lambda m: img(f'well_{m}', 58, 58)) + spin('bal', 58, 58, f'115 * sin({SEC} * 9.42477796)', 1.5, 2.5) + spin('cage', 58, 58, f'{SEC} * 6', 2, 3.5)
        return group(group(choose('metal', M, lambda m: img(f'arms_{m}')), sat(anim('moon', 36, 36, 72, 72), R, 0, 72), sat(anim('earth', 40, 40, 80, 80), -R, 0, 80), sat(tb, 0, R, 116), ambient=0),
                     sat(dial, 0, -R, 166), angle=A, name='carousel_' + s)
    scene = (group(choose('sky', sk, lambda s: img(f'sky_{s}')), ambient=0, gyro=tilt(4)) +
             el('ListConfiguration', *[el('ListOption', carousel(s), id=s) for s in spd], id='speed') +
             group(choose('metal', M, lambda m: img(f'bezel_{m}')), choose('stones', st, lambda s: img(f'stone_{s}')), ambient=0))
    cfg = [('metal', 'Metal', M), ('stones', 'Bezel stones', st), ('sky', 'Sky', sk), ('dial', 'Time dial', pl), ('speed', 'Carousel speed', list(spd))]
    return scene, cfg

EN = ['cyan', 'orange', 'magenta', 'lime', 'gold', 'violet']; EHEX = dict(cyan='#7BE9FF', orange='#FFB06B', magenta='#FF8AD0', lime='#C6FF8A', gold='#FFE08A', violet='#C9A8FF')
BG = ['slate', 'carbon', 'crimson', 'royal', 'jade']; FR = ['gunmetal', 'silver', 'gold', 'slate']
wave = lambda hz, ph=0: f'sin({SEC} * {round(6.28318531 * hz, 6)} + {ph})'          # hz * 60 must be whole so minutes join up

def hero(body, looks, look_name, bgs, energy, ring_over=False):
    """Shared chassis: backdrop, sparks, frame ring, time readout and two data slots."""
    def face(col, x, y, a=0): return el('DigitalClock', amb(a) if a is not None else '', el('TimeText', el('Font', family='chakra', size=62, color=col), format='hh:mm', align='CENTER', x=0, y=0, width=240, height=74), x=x, y=y, width=240, height=74)
    digital = face('#B0000000', 107, 334) + face('#FFFFFF', 105, 331, 200)
    analog = choose('energy', energy, lambda e: hands(f'hour_{e}', f'min_{e}', 170))
    ring_ = choose('frame', FR, lambda k: img(f'frame_{k}')) + choose('energy', energy, lambda e: img(f'ticks_{e}'))
    sparks = lambda e: group(img(f'sparks1_{e}', angle=f'{SEC} * 6'), img(f'sparks2_{e}', angle=f'{SEC} * -6'), gyro=tilt(9))
    slots = ''.join(slot(i, n, x, 287, 62, 50, 20, 'saira', '#FFFFFF', p, 'SHORT_TEXT', 18, True) for i, n, x, p in ((0, 'Left data', 48, 'STEP_COUNT'), (1, 'Right data', 340, 'WATCH_BATTERY')))
    scene = (group(choose('bg', bgs, lambda b: img(f'bg_{b}')), choose('energy', energy, sparks), '' if ring_over else ring_, body, ring_ if ring_over else '', img('scrim'), ambient=0, name='hero') +
             img('aod', alpha=0, ambient=255) + slots +
             el('ListConfiguration', el('ListOption', group(digital), id='digital'), el('ListOption', group(analog), id='analog'), el('ListOption', group(digital, analog), id='both'), id='time'))
    return scene, [('look', look_name, looks), ('energy', 'Energy colour', energy), ('bg', 'Backdrop', bgs), ('frame', 'Outer ring', FR), ('time', 'Time style', ['digital', 'analog', 'both'])]
first = lambda a, L: [a] + [x for x in L if x != a]
SU = ['slate', 'pearl', 'obsidian', 'teal', 'copper']

def ronin():
    """Plasma churns behind the visor slit while a scanner sweeps across it."""
    en = first('orange', EN)
    body = (choose('energy', en, lambda e: img(f'core_{e}', 225, 226, angle=f'{SEC} * 6', scaleX='0.72', scaleY='0.72') + img(f'scan_{e}', 225, 216, x=f'165 + 84 * {wave(.4)}')) +
            choose('look', SU, lambda k: img(f'ronin_{k}')) + choose('energy', en, lambda e: pulse(f'slit_{e}', f'150 + 90 * {wave(.5)}')))
    return hero(body, SU, 'Armour', BG, en)

def kitsu():
    """Nine tails sway out of phase; both eyes blink, then one winks every ten seconds."""
    en = first('magenta', EN)
    tails = lambda k: ''.join(group(img(f'tail_{k}'), angle=f'{a} + {4 + abs(a) / 20:.2f} * {wave(.25, round(a / 34, 3))}') for a in (-88, 88, -66, 66, -44, 44, -22, 22, 0))
    t = f'({SEC} % 10)'
    lids = lambda k: pulse(f'lidr_{k}', f'({t} > 9.4) ? 255 : 0') + pulse(f'lid_{k}', f'({t} > 4.0) ? (({t} > 4.18) ? 0 : 255) : 0')
    body = (choose('look', SU, tails) + choose('energy', en, lambda e: img(f'core_{e}', 225, 218, angle=f'{SEC} * 6', scaleX='0.74', scaleY='0.74')) + choose('look', SU, lambda k: lids(k) + img(f'kitsu_{k}')) +
            choose('energy', en, lambda e: pulse(f'foxglow_{e}', f'130 + 80 * {wave(.5)}')))
    return hero(body, SU, 'Mask', first('royal', BG), en)

def basalt():
    """Lava really flows behind open cracks and swells with his heartbeat; shards hover around him."""
    en = first('orange', EN); ST = ['slate', 'basalt', 'sandstone', 'amethyst', 'frost']; beat = f'(0.5 + 0.5 * {wave(.5)})'
    lava = lambda e: pulse(f'heat_{e}', f'140 + 115 * {beat}') + img(f'core_{e}', 225, 205, angle=f'{SEC} * 6')
    shard = lambda j, k, x, y, ph: el('Group', el('Transform', target='y', value=f'{y} + 9 * {wave(.25, ph)}'), img(f'shard{j}_{k}', 28, 28, angle=f'14 * {wave(.2, ph)}'), name=f'shard{j}_{k}', x=x, y=y, width=56, height=56, pivotX=.5, pivotY=.5)
    body = (choose('energy', en, lava) + choose('look', ST, lambda k: img(f'basalt_{k}') + shard(0, k, 44, 196, 0) + shard(1, k, 350, 206, 2.1) + shard(2, k, 336, 120, 4.0)) +
            choose('energy', en, lambda e: pulse(f'rage_{e}', f'70 + 150 * {beat}')))
    return hero(body, ST, 'Stone', first('crimson', BG), en)

def solstice():
    """Three shells of stars streak past, a galaxy turns inside the hood, and the cloak ripples."""
    en = EN; CL = ['slate', 'ivory', 'plum', 'forest', 'midnight']
    def warp(ph):
        t = f'fract({SEC} / 4 + {ph})'; s = f'0.5 + 1.3 * {t}'
        return group(img('warp', alpha=0, scaleX=s, scaleY=s, alpha_=f'255 * sin(3.14159 * {t})'), angle=str(round(ph * 200)))
    blink = f'(({SEC} % 6) > 5.82) ? 30 : (215 + 40 * {wave(.5)})'
    body = (warp(0) + warp(.33) + warp(.66) + choose('energy', en, lambda e: img(f'halo_{e}', angle=f'{SEC} * 6') + img(f'galaxy_{e}', angle=f'{SEC} * -6') + pulse(f'eyes_{e}', blink)) +
            choose('look', CL, lambda k: anim(f'cloak_{k}', 225, 225, 450, 450)))
    return hero(body, CL, 'Cloak', BG, en, ring_over=True)

FACES = {'apex': ('Apex RS', apex), 'sovereign': ('Sovereign', sovereign), 'chrono': ('Chrono GT', chrono), 'orrery': ('Orrery', orrery),
         'ronin': ('Ronin-X', ronin), 'kitsu': ('Kitsu', kitsu), 'basalt': ('Basalt', basalt), 'solstice': ('Solstice', solstice)}
HEROES = ('ronin', 'kitsu', 'basalt', 'solstice')
NAMES = {'dlc': 'Black DLC', 'slate': 'Slate blue', 'white': 'White', 'black': 'Black', 'ember': 'Ember red', 'titanium': 'Titanium', 'rose': 'Rose gold', 'gold': 'Yellow gold', 'steel': 'Steel', 'day24': '24-hour', 'week': 'Weekday',
         'power': 'Battery', 'steps': 'Steps', 'slow': '10-minute orbit', 'lively': '1-minute orbit', 'still': 'Parked', 'gem': 'Gem-set', 'digital': 'Digital', 'analog': 'Analog', 'both': 'Digital + analog', 'gunmetal': 'Gunmetal', 'royal': 'Royal violet', 'jade': 'Jade'}
def nice(o):
    if o in NAMES: return NAMES[o]
    if '_' in o: a, b = o.split('_'); return f"{NAMES.get(a, a.title())} {NAMES.get(b, b).lower()}"
    return o.title()
