"""Two branches of a single launch and the production floor."""
from pathlib import Path
src=Path('robot.py').read_text(encoding='utf8')
exec(src[:src.index("if 'preview' in args:")])
S.cycles.samples=8
pose(2)
for o in list(S.objects):
 if o.type=='MESH' and o.parent==None:o.hide_render=True
bg.inputs[0].default_value=(.042,.078,.115,1);bg.inputs[1].default_value=.36
key.energy=1270;fill.energy=310;rim.energy=1800;top.energy=450
S.objects["Softbox"].location=(-2,-5,9);S.objects["Edge"].location=(2,4,6)
for ob in [key,rim,fill,top]:
 for o in S.objects:
  if o.type=='LIGHT' and o.data==ob:aim(o,(0,0,2))
# Deep test well, inset glazed panels, recessed strip lighting
wall=paint('Bakelite',(.06,.099,.136),.52,.38)
ceram=paint('Ash',(.354,.423,.451),.2,.36)
ash=paint('Ash dark',(.191,.25,.29),.3,.32)
amber=paint('Thermal',(1,.072,.001),.2,.33,2.4)
def arena():
 part(None,(0,6,0),(46,1,30),dark,.018)
 for x in range(-10,11):
  for j in range(-3,6):
   part(None,(x*2,5.36,j*2),(1.975,.26,1.976),wall if (x+j*7)%11 else dark,.037)
  if x%3==0:
   part(None,(x*2,5.15,3.8),(.11,.12,14),dark,.02)
   part(None,(x*2,5.066,4.52),(.047,.06,2.5),blue,.01)
 for x in range(-7,8):
  if abs(x)<=1:continue
  for y in range(-3,3):
   part(None,(x*2,y*2,-2.14),(1.96,1.96,4),ash if (x+y)%3 else ceram,.04)
   part(None,(x*2,y*2,-.104),(1.972,1.973,.21),white,.038)
   if abs(x)==2:
    part(None,(x*1.562,y*2,.012),(.17,1.95,.018),orange,.003)
    part(None,(x*1.497,y*2,-.39),(.063,1.89,.114),fire,.005)
 for x in range(-3,4):
  for y in range(-5,6):
   part(None,(x*.95,y,-3.93+.088*sin(x*3+y*31)),(.943,.99,.31),fire if (x-y)%4 else amber,.039)
 hot=lamp('Magma',(0,0,-2.86),870,4,(1,.184,.023))
 label(None,(0,5.16,2.9),'03',3.65,grey);label(None,(0,5.15,1.19),'P H Y S I C S    /    A R C    T E S T',.178,white)
 for side in (-1,1):
  for j in range(5):part(None,(side*(4+j*1.41),5.08,.64),(.86,.06,.053),blue,.004)
def jump(t,win):
 # One metre per block in the solver, 2.4 scene units per metre.
 u=min(1,max(0,(t-.75)/1.69));h=4*3*u*(1-u)
 x=-4.31+(8.73 if win else 5.38)*u
 if t<.75:x=-7.65+3.34*t/.75
 if t>2.44:
  dt=t-2.44
  if win:x+=1.38*(1-math.exp(-dt*3))
  else:h-=dt*7+dt*dt*7
 body.location=(x,0,h)
 body.rotation_euler.z=pi/2-.16
 body.rotation_euler.x=.12*sin(pi*u)+(.63*ease((t-2.26)/.6) if not win else 0)
 for j,side in enumerate((-1,1)):
  a=sin(10*t)*.46 if t<.75 else .44+.53*sin(pi*u)
  if t>2.44:a=.44*math.cos(10*(t-2.44))*math.exp(-3.9*(t-2.44))
  legs[j].rotation_euler.x=side*a
  arms[j].rotation_euler.x=-side*a*1.42-.35*sin(pi*u)
  arms[j].rotation_euler.y=side*(-.15-1.6*ease((t-2.23)/.33) if not win else -.16)
 head.rotation_euler.z=-.29-.73*ease((t-2.62)/.54)
 eye.location.x=.087*cos(4*t)
 cam.location=(3.4-2.38*t,-20,7.47-1.2*t)
 aim(cam,(x*.29,0,2.22+1.39*sin(pi*u)))
 cam.data.ortho_scale=18.82-.55*t
def line():
 part(None,(0,0,-.18),(130,130,.35),wall,.01)
 for k in range(-8,9):part(None,(0,3.4*k-1.38,.001),(75,.026,.008),blue,.001)
 anchors=[]
 collection=b.data.collections.new('Product')
 for o in [body]+list(body.children_recursive):collection.objects.link(o)
 for j in range(0,6):
  for i in range(-6,7):
   if j==0 and i==0:continue
   inst=joint('Copy',None,(i*3.48+1.74*(j%2),j*3.4,0));inst.instance_type='COLLECTION';inst.instance_collection=collection
   anchors.append(inst)
 for j in [-1,1]:lamp('Array',(j*6,7,10),2100,9,(.41,.63,1))
 def shot(t):
  cam.data.type='PERSP';cam.data.lens=44
  u=ease(t/3.2)
  cam.location=(2.18+6.6*u,-8.19-9.3*u,2.78+9*u);aim(cam,(0,u*5,2.43))
  head.rotation_euler.z=.4*cos(t*2);eye.location.x=.155*cos(t*3)
  for i,inst in enumerate(anchors):inst.rotation_euler.z=.13*sin(i*.7+t)
 return shot
def take(name,anim,n):
 if 'preview' in args:
  S.render.resolution_percentage=35;S.cycles.samples=4
  frames=[2,n//2,n-4] if name!='fall' else [n-12]
 else:frames=range(n)
 for i in frames:
  f=Path(f'work/{name}/{i:03}.png') if 'preview' not in args else Path(f'work/{name}{i}.png')
  if not f.exists():
   anim(i/24);S.frame_set(i+1);render(f)
if 'line' in args:take('fleet',line(),80)
else:
 arena()
 take('jump',lambda t:jump(t,True),86)
 take('fall',lambda t:jump(t,False),82)
