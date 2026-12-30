import bpy,sys,math
from math import pi,sin,cos
from mathutils import Vector
which=sys.argv[1]; px=int(sys.argv[2]); spp=int(sys.argv[3]); th=int(sys.argv[4])
bpy.ops.wm.read_factory_settings(use_empty=True)
S=bpy.context.scene
def col(h): 
    v=[int(h[i:i+2],16)/255 for i in (0,2,4)]; return [x/12.92 if x<.04045 else ((x+.055)/1.055)**2.4 for x in v]+[1]
def mat(name,c,rough=.3,metal=0,trans=0,ior=1.45,coat=0,film=0,sss=0,emit=None,aniso=0):
    m=bpy.data.materials.new(name); m.use_nodes=True; n=m.node_tree.nodes; b=n.get('Principled BSDF') or n.new('ShaderNodeBsdfPrincipled')
    I=b.inputs; I['Base Color'].default_value=col(c); I['Roughness'].default_value=rough; I['Metallic'].default_value=metal; I['IOR'].default_value=ior
    I['Transmission Weight'].default_value=trans; I['Coat Weight'].default_value=coat; I['Coat Roughness'].default_value=.04
    if film: I['Thin Film Thickness'].default_value=film
    if sss: I['Subsurface Weight'].default_value=sss; I['Subsurface Radius'].default_value=(.3,.15,.1)
    if emit: I['Emission Color'].default_value=col(emit[0]); I['Emission Strength'].default_value=emit[1]
    return m
def grad(m,a,b,axis='Y',lo=-1,hi=1):
    """colour from a to b along the object"""
    t=m.node_tree; n=t.nodes; g=n.new('ShaderNodeNewGeometry'); s=n.new('ShaderNodeSeparateXYZ'); r=n.new('ShaderNodeMapRange'); c=n.new('ShaderNodeMix'); c.data_type='RGBA'
    r.inputs['From Min'].default_value=lo; r.inputs['From Max'].default_value=hi
    t.links.new(g.outputs['Position'],s.inputs[0]); t.links.new(s.outputs[axis],r.inputs['Value']); t.links.new(r.outputs[0],c.inputs[0])
    c.inputs[6].default_value=col(a); c.inputs[7].default_value=col(b); t.links.new(c.outputs[2],n['Principled BSDF'].inputs['Base Color']); return m
def shape(loops,z,h,bev,m,seg=10):
    cu=bpy.data.curves.new('c','CURVE'); cu.dimensions='2D'; cu.fill_mode='BOTH'; cu.extrude=h; cu.bevel_depth=bev; cu.bevel_resolution=seg; cu.offset=-bev
    for L in loops:
        L=[p for i,p in enumerate(L) if math.dist(p,L[i-1])>1e-4]; sp=cu.splines.new('POLY'); sp.points.add(len(L)-1); sp.use_cyclic_u=True
        for i,(x,y) in enumerate(L): sp.points[i].co=(x,y,0,1)
    o=bpy.data.objects.new('o',cu); o.location.z=z; S.collection.objects.link(o); o.data.materials.append(m); return o
def tube(pts,r,m,cyc=False,flat=None):
    cu=bpy.data.curves.new('t','CURVE'); cu.dimensions='3D'; cu.bevel_depth=r; cu.bevel_resolution=16; cu.use_fill_caps=True
    sp=cu.splines.new('NURBS' if False else 'POLY'); sp.points.add(len(pts)-1); sp.use_cyclic_u=cyc
    for i,p in enumerate(pts): sp.points[i].co=(*p,1)
    sp.use_smooth=True
    o=bpy.data.objects.new('t',cu); S.collection.objects.link(o); o.data.materials.append(m); return o
def arc(cx,cy,r,a0,a1,n=64): return [(cx+r*cos(a0+(a1-a0)*i/n),cy+r*sin(a0+(a1-a0)*i/n)) for i in range(n+1)]
def D(cx,cy,w,h,rc=.12):
    """D: straight back, round belly"""
    r=h/2; x0=cx-w/2; bx=x0+w-r
    return arc(bx,cy,r,-pi/2,pi/2,96)+arc(x0+rc,cy+r-rc,rc,pi/2,pi,16)+arc(x0+rc,cy-r+rc,rc,pi,1.5*pi,16)
def light(loc,size,power,c='FFFFFF',to=(0,0,0),sy=None):
    l=bpy.data.lights.new('l','AREA'); l.energy=power; l.color=col(c)[:3]; l.size=size
    if sy: l.shape='RECTANGLE'; l.size_y=sy
    o=bpy.data.objects.new('l',l); o.location=loc; o.rotation_euler=(Vector(to)-Vector(loc)).to_track_quat('-Z','Y').to_euler(); S.collection.objects.link(o)
def floor(m,z=0):
    bpy.ops.mesh.primitive_plane_add(size=30,location=(0,0,z)); bpy.context.object.data.materials.append(m)
W=bpy.data.worlds.new('w'); S.world=W; W.use_nodes=True
def world(c,s): 
    b=W.node_tree.nodes.get('Background'); b.inputs[0].default_value=col(c); b.inputs[1].default_value=s
cam=bpy.data.cameras.new('c'); cam.lens=85; co=bpy.data.objects.new('c',cam); S.collection.objects.link(co); S.camera=co
def look(loc,to=(0,0,.1),fov=None):
    co.location=loc; co.rotation_euler=(Vector(to)-Vector(loc)).to_track_quat('-Z','Y').to_euler()
look((0,-2.2,9.6))
exec(open(__import__('os').path.join(__import__('os').path.dirname(__import__('os').path.abspath(__file__)),'scenes.py')).read())
globals()['s_'+which]()
S.render.engine='CYCLES'; S.cycles.samples=spp; S.cycles.use_denoising=True; S.cycles.max_bounces=14; S.cycles.transmission_bounces=12
S.render.resolution_x=S.render.resolution_y=px; S.render.threads_mode='FIXED'; S.render.threads=th
S.view_settings.view_transform='Standard'; S.view_settings.look='None'; S.view_settings.exposure=-.25
S.render.image_settings.color_mode='RGBA' if S.render.film_transparent else 'RGB'
S.render.filepath=f'{__import__("os").getcwd()}/{which}.png'; bpy.ops.render.render(write_still=True)
