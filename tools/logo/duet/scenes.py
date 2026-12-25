def half(cx,cy,h,rc=.1): return D(cx,cy,h/2+rc,h,rc)
def s_1night():
    look((0,-1.5,9.8),(0,-.02,.1)); world('3A3D4C',.7); floor(mat('f','1C1C22',.45))
    a=D(0,0,2.25,2.6,.3); b=D(.04,0,1.3,1.6,.18)
    shape([a,b],.24,.16,.09,mat('k','101014',.16,coat=1))
    tube([(x,y,.05) for x,y in D(.04,0,1.22,1.52,.15)],.024,mat('e','FFFFFF',emit=('FF9A5C',9)),True)
    light((-3.5,3.5,3),2.2,300,'DDE6FF'); light((3.5,2.5,2),1.0,170,'FFFFFF'); light((0,-6,2),4,70,'FFD8C0')
def s_2pair():
    look((0,-1.7,9.7),(0,0,.1)); world('F2F0F5',.55); floor(mat('f','EFEDF1',.5))
    L=arc(-.98,.84,.35,0,pi,48)+arc(-.98,-.84,.35,pi,2*pi,48)
    shape([L],.4,.04,.32,mat('a','0E0E12',.1,coat=1),24)
    shape([half(.33,0,2.38,.36)],.4,.04,.32,mat('b','F0B98C',.2,metal=1),24)
    light((-3,4,5),2.4,460); light((4,2,4),1.6,170,'FFF0E0'); light((0,-5,3),3,90)
def s_3layers():
    look((0,-1.3,9.8),(0,0,.2)); world('FFF0E4',.5); floor(mat('f','E9C9B4',.7))
    for i,c in enumerate(['FFFDF9','FFD2B0','FF9F73','F0644A','B8324A','5E1A3C']):
        k=1-i*.15; shape([D(-.02+i*.07,0,2.3*k,2.66*k,.3*k)],.08+i*.17,.06,.035,mat('p%d'%i,c,.38,coat=.25))
    light((-3.5,3.5,5),1.4,520,'FFF6EC'); light((4,-1,4),4,90,'FFE0D0')
def s_4twins():
    look((0,-1.5,9.8),(0,0,.2)); world('F7F6FA',.8); floor(mat('f','F6F5F9',.6))
    shape([D(-.38,.16,1.75,2.1,.26)],.22,.1,.07,mat('g1','FFA878',.04,trans=1,ior=1.3,coat=1))
    shape([D(.38,-.16,1.75,2.1,.26)],.66,.1,.07,mat('g2','B4C0FF',.12,trans=1,ior=1.3,coat=1))
    light((-3,4,6),1.6,560); light((4,-1,5),3,170)
def s_5dawn():
    look((0,-1.5,9.8),(0,0,.2)); world('FFFFFF',.22)
    f=mat('f','FFFFFF',.6); grad(f,'FF3A1E','2410D0','X',-2.1,2.1); floor(f)
    shape([D(0,0,2.2,2.55,.32)],.5,.22,.2,mat('g','FFFFFF',.02,trans=1,ior=1.42,coat=1),20)
    light((-3,4,5),1.6,420); light((3.5,3,4),1,170); light((0,-6,3),4,90)
def s_6bands():
    look((0,-2.0,9.6),(0,-.04,.2)); world('30343A',.6); floor(mat('f','0E2A2A',.35))
    def band(w,h,t,z,m): shape([D(0,0,w,h,.34*h/2.6),D(0,0,w-2*t,h-2*t,max(.05,.34*h/2.6-t))],z,z-.02,.018,m)
    band(2.3,2.66,.1,.42,mat('a','EFB266',.25,metal=1)); band(1.62,1.98,.1,.3,mat('b','F4EFE6',.25,coat=1)); band(.94,1.3,.1,.18,mat('c','EFB266',.25,metal=1))
    light((-3.5,3.5,4),2,420,'FFF4E4'); light((4,1,3),1.2,200,'E0FFF6'); light((0,-5,4),3,160,'FFE8CC'); light((0,2.6,10),6,170,'FFF3E2')
# ---- The four logos in the app. Each comes three ways: its launcher picture, cut out (no floor to
# see, "_cut") and the mask for that ("_mask"). ------------------------------------------------------
def canvas(): cam.lens=36*9.87/6.2
def s_two(cut=False):
    canvas(); look((0,-1.7,9.7),(0,-.03,.1)); world('F2F0F5',.42 if not cut else .34)
    if not cut: floor(mat('f','F3F1F5',.5))
    r=.42; L=arc(-.86,.83,r,0,pi,48)+arc(-.86,-.83,r,pi,2*pi,48)
    shape([L],.4,.04,.42,mat('a','08080B' if not cut else '23232B',.09 if not cut else .16,coat=1),28)
    shape([D(.54,0,1.64,2.5,.375)],.4,.04,.36,mat('b','F0B273',.19,metal=1),28)
    light((-3,4,5),2.2,480); light((4,2,4),1.6,190,'FFE9D0'); light((0,-5,3),3,110); light((1.4,2.4,5),.9,170,'FFF1DD',(.6,.2,.8))
def s_layers(cut=False):
    canvas(); look((0,-1.3,9.8),(0,-.04,.2)); world('FFF0E4',.5)
    if not cut: floor(mat('f','E9C9B4',.7))
    for i,c in enumerate(['FFFDF9','FFD2B0','FF9F73','F0644A','B8324A','5E1A3C']):
        k=1-i*.15; shape([D(-.02+i*.07,0,2.3*k,2.66*k,.3*k)],.08+i*.17,.06,.035,mat('p%d'%i,c,.38,coat=.25))
    light((-3.5,3.5,5),1.4,520,'FFF6EC'); light((4,-1,4),4,90,'FFE0D0')
def s_twins(cut=False):
    canvas(); look((0,-1.5,9.8),(0,-.02,.2)); world('F7F6FA',.8); floor(mat('f','F6F5F9',.6))
    shape([D(-.38,.16,1.75,2.1,.26)],.22,.1,.07,mat('g1','FFA070',.04,trans=1,ior=1.3,coat=1))
    shape([D(.38,-.16,1.75,2.1,.26)],.66,.1,.07,mat('g2','A4B2FF',.12,trans=1,ior=1.3,coat=1))
    light((-3,4,6),1.6,560); light((4,-1,5),3,170)
def s_dawn(cut=False):
    canvas(); look((0,-1.5,9.8),(0,-.02,.2)); world('FFFFFF',.22)
    w=2.1 if not cut else 1.35; f=mat('f','FFFFFF',.6); grad(f,'FF3A1E','2410D0','X',-w,w); floor(f)
    shape([D(0,0,2.2,2.55,.32)],.5,.22,.2,mat('g','FFFFFF',.02,trans=1,ior=1.42,coat=1),20)
    light((-3,4,5),1.6,420); light((3.5,3,4),1,170); light((0,-6,3),4,90)
def _cut(name):
    globals()['s_'+name](True); S.render.film_transparent=True
def _mask(name):
    globals()['s_'+name](True); S.render.film_transparent=True
    m=mat('m','FFFFFF',emit=('FFFFFF',1))
    for o in list(S.collection.objects):
        if o.type=='MESH' and o.name.startswith('Plane'): bpy.data.objects.remove(o)
        elif o.type=='CURVE': o.data.materials.clear(); o.data.materials.append(m)
for _n in ('two','layers','twins','dawn'):
    globals()[f's_{_n}_cut']=lambda n=_n: _cut(n); globals()[f's_{_n}_mask']=lambda n=_n: _mask(n)
