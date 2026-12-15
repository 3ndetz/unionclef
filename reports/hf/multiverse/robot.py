"""Blender 5.2. A rigged field unit with a removable navigation cassette."""
import bpy as b, math, sys, os, time
from mathutils import Vector
from math import sin,cos,pi
from pathlib import Path
b.ops.wm.read_factory_settings(use_empty=True)
S=b.context.scene
S.render.engine='CYCLES'
S.cycles.samples=11
S.cycles.max_bounces=3
S.cycles.use_denoising=True
S.cycles.use_adaptive_sampling=False
S.render.use_persistent_data=True
S.render.threads_mode='FIXED';S.render.threads=3
S.render.resolution_x=1920;S.render.resolution_y=1080;S.render.resolution_percentage=100
S.render.image_settings.file_format='PNG';S.render.image_settings.compression=8
S.render.fps=24
S.world=b.data.worlds.new('Studio');S.world.use_nodes=True
bg=S.world.node_tree.nodes.get('Background')
bg.inputs[0].default_value=(.51,.64,.76,1);bg.inputs[1].default_value=.45
S.view_settings.view_transform='AgX';S.view_settings.look='AgX - Medium High Contrast'
def paint(name,c,metal=0,r=.29,e=0):
 m=b.data.materials.new(name);m.use_nodes=True
 p=m.node_tree.nodes.get('Principled BSDF')
 p.inputs['Base Color'].default_value=(*c,1);p.inputs['Metallic'].default_value=metal;p.inputs['Roughness'].default_value=r
 if e:p.inputs['Emission Color'].default_value=(*c,1);p.inputs['Emission Strength'].default_value=e
 return m
white=paint('Porcelain',(.83,.88,.89),.24,.23);dark=paint('Graphite',(.018,.034,.045),.6,.29)
glass=paint('Smoked glass',(.004,.012,.02),.52,.14);grey=paint('Anodised',(.17,.24,.29),.85,.23)
silver=paint('Brushed aluminium',(.53,.61,.65),.9,.26);orange=paint('Enamel',(.98,.149,.008),.32,.22)
copper=paint('Copper',(.78,.28,.066),.8,.22);teal=paint('Chip',(.002,.17,.19),.5,.24)
blue=paint('Status',(.016,.68,1),.2,.22,4);fire=paint('Power',(1,.17,.004),.1,.24,4)
light=paint('Luminaire',(.84,1,1),.1,.28,5);floor=paint('Cyclorama',(.66,.735,.77),.08,.54)
def link(o,parent,pos):
 if o.name not in S.collection.objects:S.collection.objects.link(o)
 o.parent=parent;o.location=pos;return o
def joint(name,p,x):return link(b.data.objects.new(name,None),p,x)
proto={}
def part(p,x,d,m,w=.024,shape='cube',rot=None):
 key=(d,m.name,w,shape)
 if key in proto:
  o=proto[key].copy();o.data=proto[key].data
 else:
  if shape=='cube':b.ops.mesh.primitive_cube_add(size=1)
  elif shape=='disc':b.ops.mesh.primitive_cylinder_add(vertices=64,radius=.5,depth=1)
  elif shape=='ring':b.ops.mesh.primitive_torus_add(major_radius=d[0],minor_radius=d[1],major_segments=64,minor_segments=10)
  o=b.context.object
  if shape!='ring':
   from mathutils import Matrix
   o.data.transform(Matrix.Diagonal((*d,1)))
  for face in o.data.polygons:face.use_smooth=True
  if shape!='ring':
   if w:
    mod=o.modifiers.new('Fillet','BEVEL');mod.width=w;mod.segments=4;mod.harden_normals=True
   o.modifiers.new('Weighted normals','WEIGHTED_NORMAL')
  o.data.materials.append(m);proto[key]=o
 o.name=m.name+' '+shape;o.rotation_euler=rot or (0,0,0)
 return link(o,p,x)
def disk(p,x,r,h,m,axis='y',w=.012):return part(p,x,(r*2,r*2,h),m,w,'disc',{'x':(0,pi/2,0),'y':(pi/2,0,0),'z':(0,0,0)}[axis])
def ring(p,x,r,t,m,axis='y'):return part(p,x,(r,t),m,0,'ring',{'x':(0,pi/2,0),'y':(pi/2,0,0),'z':(0,0,0)}[axis])
def cable(p,points,m,r=.026):
 c=b.data.curves.new('Braid','CURVE');c.dimensions='3D';c.bevel_depth=r;c.bevel_resolution=3
 spline=c.splines.new('BEZIER');spline.bezier_points.add(len(points)-1)
 for q,v in zip(spline.bezier_points,points):q.co=v;q.handle_left_type=q.handle_right_type='AUTO'
 c.materials.append(m);return link(b.data.objects.new('Braid',c),p,(0,0,0))
def label(p,pos,txt,size,m):
 c=b.data.curves.new('Decal','FONT');c.body=txt;c.size=size;c.align_x='CENTER';c.align_y='CENTER';c.extrude=.001
 c.materials.append(m);o=link(b.data.objects.new(txt,c),p,pos);o.rotation_euler.x=pi/2
 return o
body=joint('UC-01',None,(0,0,0));head=joint('Optics',body,(0,0,3.8))
part(head,(0,0,0),(1.73,1.35,1.29),white,.22)
part(head,(0,-.565,.045),(1.68,.37,.904),dark,.177)
part(head,(0,-.64,.045),(1.59,.297,.81),glass,.139)
eye=joint('Gimbal',head,(0,-.78,.05))
for idx,(r,m) in enumerate([(.356,dark),(.309,grey),(.266,glass),(.204,teal),(.158,glass),(.085,blue)]):
 disk(eye,(0,-idx*.023,0),r,.044,m)
ring(eye,(0,-.065,0),.24,.022,blue);ring(eye,(0,-.091,0),.168,.009,silver)
disk(eye,(-.041,-.137,.052),.027,.01,light)
for side in [-1,1]:
 for j in range(3):part(head,(side*(.486+.067*j),-.793,.05),(.027,.013,.145-.035*j),blue,.005)
 for j,(r,m) in enumerate([(.39,dark),(.324,orange),(.244,white),(.13,grey)]):disk(head,(side*(.847+j*.052),.012,.03),r,.09,m,'x')
 for j in range(4):part(head,(side*.86,.31+j*.059,-.19),(.018,.033,.195),dark,.006)
part(head,(.49,.018,.642),(.084,.94,.01),orange,.004)
label(head,(0,-.683,-.475),'3 N D E T Z    /    0 1',.084,dark)
for z in [3.02,3.10,3.18]:disk(body,(0,0,z),.4,.07,grey,'z')
part(body,(0,.06,2.38),(1.53,.91,1.31),dark,.137)
part(body,(0,.49,2.38),(1.27,.28,1.14),white,.087)
core=joint('Route controller',body,(0,-.434,2.414))
cover=joint('Hull',body,(0,-.60,2.408))
part(cover,(0,0,0),(1.55,.283,1.247),white,.134)
part(cover,(-.512,-.145,0),(.106,.011,1.02),orange,.005)
label(cover,(.066,-.15,.115),'UC',.513,dark)
label(cover,(.065,-.151,-.158),'T U N G S T E N',.079,dark)
for j in range(7):part(cover,(-.188+j*.082,-.15,-.366),(.058,.02,.062),blue if j<5 else grey,.005)
for side in [-1,1]:
 for z in [-.44,.44]:disk(cover,(side*.641,-.146,z),.036,.02,grey)
part(core,(0,0,0),(1.29,.125,1.1),teal,.052)
for side in [-1,1]:
 for i in range(9):part(core,(side*.551,-.094,(i-4)*.101),(.138,.06,.044),copper,.008)
 for z in [-.44,.44]:
  for i in range(5):part(core,(side*(.11+i*.079),-.099,z),(.042,.065,.091),silver,.005)
for j,(rad,m) in enumerate([(.427,silver),(.392,dark),(.316,copper),(.278,glass),(.22,blue),(.158,dark)]):
 disk(core,(0,-.09-j*.042,0),rad,.065,m)
rotor=joint('Search rotor',core,(0,-.304,0))
for i in range(24):
 a=i*pi/12
 part(rotor,(.354*sin(a),0,.354*cos(a)),(.032,.032,.066),blue if i%3==0 else silver,.006,rot=(0,a,0))
part(rotor,(0,-.053,0),(.159,.153,.159),blue,.02,rot=(.45,.42,.55))
arms=[];legs=[];wings=[]
for side in [-1,1]:
 a=joint('Arm',body,(side*1.085,0,2.74));arms.append(a)
 disk(a,(-side*.299,0,0),.275,.28,silver,'x')
 part(a,(0,0,-.13),(.595,.799,.8),white,.115)
 part(a,(0,0,-.33),(.608,.805,.11),orange,.024)
 disk(a,(side*.289,0,-.032),.202,.054,dark,'x');disk(a,(side*.314,0,-.032),.126,.04,silver,'x')
 disk(a,(0,0,-.65),.238,.506,grey,'x')
 part(a,(0,-.047,-1.01),(.558,.735,.681),white,.098)
 part(a,(0,-.41,-1.02),(.31,.038,.263),dark,.021)
 for j in range(3):part(a,(0,-.435,-.953-j*.067),(.19,.012,.021),orange,.005)
 part(a,(0,-.07,-1.464),(.443,.54,.274),grey,.052)
 for j in range(3):part(a,(0,-.29+.195*j,-1.647),(.411,.168,.218),dark,.052)
 part(a,(-side*.196,-.27,-1.507),(.172,.242,.292),dark,.04)
 cable(a,[(0,.3,-.24),(0,.44,-.58),(0,.338,-.94)],orange,.044)
 leg=joint('Leg',body,(side*.417,0,1.673));legs.append(leg)
 part(leg,(0,0,-.266),(.672,.746,.62),grey,.062)
 part(leg,(0,-.346,-.255),(.602,.169,.48),white,.058)
 disk(leg,(0,0,-.663),.226,.716,dark,'x')
 disk(leg,(side*.347,0,-.663),.144,.062,orange,'x')
 part(leg,(0,.008,-1.042),(.688,.737,.68),white,.093)
 part(leg,(0,-.37,-1.022),(.32,.048,.282),grey,.035)
 for j in range(3):part(leg,(0,-.393,-.939-.068*j),(.244,.018,.03),dark,.008)
 part(leg,(0,-.121,-1.436),(.764,1.088,.387),dark,.084)
 part(leg,(0,-.413,-1.402),(.76,.533,.254),white,.064)
 part(leg,(0,-.117,-1.622),(.746,1.06,.094),orange,.021)
 wing=joint('Wing',body,(side*.564,.553,2.786));wings.append(wing)
 for j in range(5):
  h=2.62-j*.23
  part(wing,(side*(.2+j*.315),.122,-h/2),(.329,.159,h),white if j<4 else orange,.046)
  part(wing,(side*(.2+j*.315),.021,-.231),(.312,.08,.105),grey,.012)
for side in [-1,1]:
 for j in range(3):
  x=side*(.364+j*.088)
  cable(body,[(x,-.35,2.86),(x,-.574,2.534),(x,-.51,2.01),(side*.24,-.34,1.725)],copper if j==2 else dark,.033)
part(body,(0,0,1.735),(1.256,.729,.283),dark,.063)
disk(body,(0,-.36,1.734),.117,.06,orange)
# Continuous studio cove
part(None,(0,0,-.127),(200,200,.25),floor,.02)
def aim(o,pt):o.rotation_euler=(Vector(pt)-o.location).to_track_quat('-Z','Y').to_euler()
def lamp(name,loc,watts,size,color):
 d=b.data.lights.new(name,'AREA');d.shape='DISK';d.energy=watts;d.size=size;d.color=color
 o=link(b.data.objects.new(name,d),None,loc);aim(o,(0,0,2));return d
key=lamp('Softbox',(-4,-5,8),1080,5,(1,.91,.8))
rim=lamp('Edge',(3,3,6),1450,4,(.62,.84,1))
fill=lamp('Strip',(5,-4,4),560,4,(.74,.94,1))
top=lamp('Roof',(0,1,9),700,4,(1,1,1))
cam=link(b.data.objects.new('Camera',b.data.cameras.new('Optical')),None,(5,-12,5));S.camera=cam
cam.data.type='ORTHO';cam.data.ortho_scale=9.35
def ease(x):x=max(0,min(1,x));return x*x*(3-2*x)
def pose(t):
 e=ease((t-2.6)/1.38);q=ease((t-4)/1.6);n=ease((t-6.3)/1.27);e*=1-n
 wing=ease((t-8.1)/.83)
 head.location.z=3.8+.93*e
 head.rotation_euler.z=.33*sin(t*2.7)*max(0,1-e)
 eye.location.x=.22*sin(4*t)*max(0,1-e)
 for j,side in enumerate([-1,1]):
  arms[j].location.x=side*(1.085+1.23*e)
  arms[j].rotation_euler.y=side*(-.106-.21*e-.31*wing)
  arms[j].rotation_euler.x=.092*side*sin(t*3)
  legs[j].location.x=side*(.417+.42*e)
  wings[j].scale=(wing+.001,)*3;wings[j].rotation_euler.y=side*(-1.15*wing)
 cover.location=(-1.63*e,-.60-1.11*e,2.408+.13*e)
 cover.rotation_euler.z=-.18*e
 core.location=(.43*e,-.145-1.78*e**2,2.414)
 rotor.rotation_euler.y=t*1.78
 az=.64-.52*ease(t/2.5)+.46*e-.81*q+.88*n-.84*wing
 center=(.42*e*q,-.3*e-1.56*q*e,2.245+.16*e)
 cam.location=(center[0]+sin(az)*13,center[1]-cos(az)*13,center[2]+2.25+1.55*e)
 aim(cam,center);cam.data.ortho_scale=9.55+2.55*e-9.35*q*e+3.46*wing
 if t<1:
  u=ease(t);cam.data.ortho_scale=2.27+7.28*u;aim(cam,(0,-.72*(1-u),3.83-1.585*u))
 S.frame_set(round(t*24)+1)
def render(file):
 S.render.filepath=str(Path(file).resolve());b.ops.render.render(write_still=True)
args=sys.argv[sys.argv.index('--')+1:]
if 'cpu' not in args:
 pref=b.context.preferences.addons['cycles'].preferences;pref.compute_device_type='OPTIX';pref.get_devices()
 for d in pref.devices:d.use=d.type=='OPTIX'
 assert any(d.use for d in pref.devices)
 S.cycles.device='GPU';S.cycles.denoiser='OPTIX'
if 'preview' in args:
 S.render.resolution_percentage=39;S.cycles.samples=4
 for t in (2,4,9.5):
  pose(t);render('work/proof'+str(t)+'.png')
else:
 pose(2);b.ops.wm.save_as_mainfile(filepath=str(Path('work/UC01.blend').resolve()))
 for i in range(240):
  f=Path(f'work/bot/{i:03}.png')
  if not f.exists():pose(i/24);render(f)
