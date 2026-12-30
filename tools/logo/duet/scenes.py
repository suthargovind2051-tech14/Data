"""Duet's logo, "Sunset": a D whose back is a music note and whose belly is half a record with play in its label."""
def g3(m,stops,ax=(1,0,0),lo=-1.4,hi=1.4):
    """colour along a direction, any number of stops"""
    t=m.node_tree; n=t.nodes; g=n.new('ShaderNodeNewGeometry'); d=n.new('ShaderNodeVectorMath'); d.operation='DOT_PRODUCT'; v=Vector(ax).normalized(); d.inputs[1].default_value=v
    r=n.new('ShaderNodeMapRange'); r.inputs['From Min'].default_value=lo; r.inputs['From Max'].default_value=hi; c=n.new('ShaderNodeValToRGB'); e=c.color_ramp.elements
    while len(e)<len(stops): e.new(.5)
    for i,h in enumerate(stops): e[i].position=i/(len(stops)-1); e[i].color=col(h)
    t.links.new(g.outputs['Position'],d.inputs[0]); t.links.new(d.outputs['Value'],r.inputs['Value']); t.links.new(r.outputs[0],c.inputs[0]); t.links.new(c.outputs[0],n['Principled BSDF'].inputs['Base Color']); return m
def rpoly(P,r,n=24):
    """polygon with round corners"""
    out=[]; k=len(P)
    for i in range(k):
        a,b,c=Vector(P[i-1]),Vector(P[i]),Vector(P[(i+1)%k]); u=(a-b).normalized(); w=(c-b).normalized(); half=u.angle(w)/2; t=r/math.tan(half); o=b+(u+w).normalized()*(r/sin(half))
        p=b+u*t; q=b+w*t; a0=math.atan2(p.y-o.y,p.x-o.x); a1=math.atan2(q.y-o.y,q.x-o.x); d=(a1-a0+pi)%(2*pi)-pi
        out+=[(o.x+r*cos(a0+d*j/n),o.y+r*sin(a0+d*j/n)) for j in range(n+1)]
    return out
def play(cx,cy,s,r): return rpoly([(cx-s*.5,cy-s*.87),(cx+s,cy),(cx-s*.5,cy+s*.87)],r)
def satin(stops,ax,lo=-1.3,hi=1.3,rough=.32,coat=.55): return g3(mat('s','FFFFFF',rough,0,0,1.5,coat),stops,ax,lo,hi)
def head(cx,cy,a,b,k): return [(cx+a*cos(q)*cos(k)-b*sin(q)*sin(k),cy+a*cos(q)*sin(k)+b*sin(q)*cos(k)) for q in [2*pi*i/120 for i in range(120)]]
def conic(m,cx,cy,stops,off=0,em=.3):
    """a full sweep of colour round a point"""
    t=m.node_tree; n=t.nodes; g=n.new('ShaderNodeNewGeometry'); s=n.new('ShaderNodeSeparateXYZ'); t.links.new(g.outputs['Position'],s.inputs[0])
    def M(op,a,b):
        k=n.new('ShaderNodeMath'); k.operation=op
        for i,v in enumerate((a,b)):
            if isinstance(v,(int,float)): k.inputs[i].default_value=v
            else: t.links.new(v,k.inputs[i])
        return k.outputs[0]
    a=M('ARCTAN2',M('SUBTRACT',s.outputs['Y'],cy),M('SUBTRACT',s.outputs['X'],cx)); f=M('ADD',M('DIVIDE',a,pi),.5)
    c=n.new('ShaderNodeValToRGB'); e=c.color_ramp.elements; c.color_ramp.interpolation='EASE'
    while len(e)<len(stops): e.new(.5)
    for i,(p,h) in enumerate(stops): e[i].position=p; e[i].color=col(h)
    t.links.new(f,c.inputs[0]); b=n['Principled BSDF']; t.links.new(c.outputs[0],b.inputs['Base Color']); t.links.new(c.outputs[0],b.inputs['Emission Color']); b.inputs['Emission Strength'].default_value=em; return m
def sunset(cut):
    cam.lens=60;   # the middle two thirds are what a home screen shows
    look((-.12,-2.35,9.55),(-.12,-.02,.15)); world('FFFFFF',.17)
    if not cut:
        fl=g3(mat('f','FFFFFF',.75,0,0,1.2,0),['FF7A1F','FF3D5E','E01F9A','8A1FF0'],(.35,.95,0),-2.0,2.2); floor(fl)
    else: S.render.film_transparent=True
    cx,cy,R=-.225,.12,1.19; z=.46
    # colour from low on the left (violet) over the middle (pink) to the top (gold)
    v=conic(mat('v','FFFFFF',.38,.1,0,1.5,.35),cx,cy,[(0,'09090C'),(.16,'15151C'),(.27,'70708C'),(.38,'111117'),(.62,'111117'),(.73,'8A8AA8'),(.84,'15151C'),(1,'09090C')],0,.12)
    half=lambda r:arc(cx,cy,r,-pi/2,pi/2,200)
    shape([half(R)],z,.09,.055,v,14)
    gm=mat('gr','34343F',.4,.2)
    for i in range(11): r=.74+i*.037; tube([(x,y,z+.1445) for x,y in arc(cx,cy,r,-pi/2+.035,pi/2-.035,180)],.0048,gm)
    au=mat('au','FFD98A',.28,.55,0,1.5,.6)
    pearl=mat('p','FFFFFF',.16,0,0,1.52,1)
    tube([(x,y,z+.135) for x,y in arc(cx,cy,R-.022,-pi/2+.03,pi/2-.03,200)],.022,au); tube([(x,y,z+.165) for x,y in arc(cx,cy,.665,-pi/2+.02,pi/2-.02,160)],.022,au)
    shape([half(.66)],z+.15,.03,.022,mat('lb','FF8A1F',.35,0,0,1.5,.5))
    shape([play(cx+.27,cy,.375,.068)],z+.235,.045,.035,satin(['FFFFFF','FFFFFF','FFF0E0'],(.8,-.5,0),-.2,.5,.2,.8),14)
    # the note stands a little higher and drops its shadow on the record
    shape([rpoly([(-.65,cy-R),(-.262,cy-R),(-.262,cy+R),(-.65,cy+R)],.17)],z+.09,.15,.125,pearl,16)
    shape([head(-.76,cy-R+.05,.53,.385,.36)],z+.10,.15,.20,pearl,20)
    light((-3.2,3.8,5.6),1.5,430,'FFFBF6'); light((4.6,1.0,3.0),.8,70,'C9A2FF',sy=5); light((-4.8,-1.0,2.6),.6,55,'9DB2FF',sy=5); light((.3,-5.4,3.4),3,55,'FFD6E6')

def s_sunset(): sunset(False)
def s_sunset_cut(): sunset(True)
