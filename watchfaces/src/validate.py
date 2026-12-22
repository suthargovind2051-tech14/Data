"""Validate generated watchface.xml files against Google's published WFF v1 schema.
usage: validate.py path/to/wff/specification/documents/1 build_dir | --dry"""
import sys, glob, os, xmlschema, collections
import faces as F
x = xmlschema.XMLSchema11(os.path.join(sys.argv[1], 'watchface.xsd'))
def docs():
    if sys.argv[2] == '--dry':
        class D(dict): __missing__ = lambda s, k: (100, 100, .5, .5)
        for f, (t, fn) in F.FACES.items():
            F.META = D(); s, cfg = fn(); c = ''.join(F.el('BooleanConfiguration', id=i, displayName=l, defaultValue='TRUE') if o is bool else F.el('ListConfiguration', *[F.el('ListOption', id=k, displayName=k) for k in o], id=i, displayName=l, defaultValue=o[0]) for i, l, o in cfg)
            yield f, F.el('WatchFace', F.el('UserConfigurations', c), F.el('Scene', s), width=450, height=450)
    else:
        for p in sorted(glob.glob(sys.argv[2] + '/*/res/raw/watchface.xml')): yield p.split('/')[-4], open(p).read()
bad = 0
for f, d in docs():
    e = collections.Counter((er.path or '').split('/')[-1] + ': ' + (er.reason or '')[:170] for er in x.iter_errors(d)); bad += bool(e)
    print(f, 'VALID' if not e else 'INVALID', *(f'\n   {n}x {k}' for k, n in e.most_common(5)))
sys.exit(bad)
