import sys,json,math,ctypes,os,time
from pathlib import Path
sys.path.insert(0,'../ink/work/deps')
import moderngl as gl,numpy as np,cv2,av
from math import sin,cos,pi,sqrt
from scipy.spatial.transform import Rotation
if os.name=='nt':ctypes.windll.kernel32.SetPriorityClass(-1,0x4000)
cv2.setNumThreads(1)
W,H,F=1920,1080,60
def norm(a):return a/np.linalg.norm(a)
def ease(s):return 1-(1-min(1,max(0,s)))**4
def curve(s):
 u=max(0,min(s,1));return u*u*u*(10+u*(-15+6*u))
def spring(s):
 s=max(0,s);return 1-cos(s*8)*math.exp(-5.4*s)
def xf(x=(0,0,0),r=(0,0,0),size=1):
 a=np.eye(4);a[:3,3]=x;a[:3,:3]=Rotation.from_euler('xyz',r).as_matrix()*size
 return a
def props():
 # Unit solids on the same transform palette as the character.
 cube=[]
 for i in range(3):
  for sign in (-1,1):
   n=[0,0,0];n[i]=sign
   for a,b in [(-1,-1),(1,-1),(1,1),(1,1),(-1,1),(-1,-1)]:
    p=n.copy();p[(i+1)%3]=a;p[(i+2)%3]=b
    cube.append([x*.5 for x in p]+n+[0,0,0])
 return np.asarray(cube,dtype='f')
class Studio:
 def __init__(self):
  self.c=c=gl.create_standalone_context(require=430)
  src=Path('surface.vert').read_text(encoding='utf-8-sig')
  self.p=p=c.program(vertex_shader=src,fragment_shader=Path('surface.frag').read_text(encoding='utf-8-sig'))
  self.post=q=c.program(vertex_shader="""#version 430
out vec2 uv;
void main(){uv=vec2((gl_VertexID<<1)&2,gl_VertexID&2);gl_Position=vec4(uv*2.-1.,0.,1.);}""",fragment_shader=Path('paper.frag').read_text(encoding='utf-8-sig'))
  self.rig=json.loads(Path('work/rig.json').read_text())[0]
  self.objects=[]
  def geo(data):return c.vertex_array(p,[(c.buffer(data.tobytes()),'3f 3f 3f','position','normal','id')])
  self.bot=geo(np.load('work/mesh.npy'))
  self.cubes=[]
  for i in range(20):
   a=props();a[:,7]=i;a[:,8]=500+i;self.cubes.append(geo(a))
  self.quad=c.vertex_array(q,[])
  self.z=c.depth_texture((W,H));self.z.compare_func=''
  self.geom=c.texture((W,H),4,dtype='f2')
  self.col=c.texture((W,H),4)
  self.fbo=c.framebuffer([self.col,self.geom],self.z)
  self.out=c.simple_framebuffer((W,H),components=3)
  for i,(name,tex) in enumerate(zip(['ink','info','z'],[self.col,self.geom,self.z])):
   tex.filter=(gl.NEAREST,gl.NEAREST);tex.repeat_x=tex.repeat_y=False;tex.use(i);q[name].value=i
  q['res'].value=(W,H)
 def start(self,target=(0,0,2.2),az=.41,el=.32,width=10,bg=(.676,.69,.661),x=0,y=0):
  self.objects=[]
  eye=np.array([sin(az)*cos(el),-cos(az)*cos(el),sin(el)])
  right=norm(np.cross([0,0,1],eye));up=np.cross(eye,right)
  vp=np.eye(4);vp[:3,:3]=np.array([right*2/width,up*2/width*16/9,-eye/70])
  vp[:3,3]=-vp[:3,:3]@target+[x,y,0]
  self.p['vp'].write(vp.T.astype('f').tobytes());self.p['eye'].value=tuple(eye)
  self.vp=vp;self.post['field'].value=bg;self.post['dots'].value=.72
 def box(self,x,d,col,r=(0,0,0)):
  self.objects.append((self.cubes[col],xf(x,r,d).T.astype('f').tobytes(),-1 if x[2]<.16 else 0))
 def unit(self,t,x=(0,0,0),angle=0,paint=0,e=0,wings=0,walk=0,step=0,leap=0,punch=0,aim=0,size=1,spin=0,core=0,bend=0,focus=0):
  matrices=[]
  for j,(n,parent,p) in enumerate(self.rig):
   a,b,h=p;rx=ry=rz=0;z=1;side=1 if n.endswith('R') else -1
   if n=='body':
    matrices.append(xf(x,(bend,0,angle),size));continue
   if n=='head':h+=.94*e;rz=.215*sin(t*3.35)+aim;rx=.086*cos(t*4.86)-bend*.75
   elif n=='eye':a=.077*sin(4*t)+focus;rz=.155*sin(t*4.3)
   elif n=='chip':a=.47*e;b=-.134-1.801*e*e-1.2*core;rz=.36*spin
   elif n=='rotor':ry=2.56*t+6.28*core;b-=.47*core
   elif n=='lid':a=-1.87*e;b-=1.1*e;rz=-.25*e-1.07*core;h+=.11*e+1.38*core
   elif 'arm' in n:
    a+=side*1.35*e;ry=-side*(.097+.1*e+.22*wings+.44*leap)
    rx=1.14+.145*sin(t*24)*side if getattr(self,"typing",False) else side*(.076*sin(t*3.1)-walk*.74*sin(step)-leap*1.22)-(punch if side==-1 else 0)
   elif 'leg' in n:a+=side*.33*e;rx=side*(.79*walk*sin(step)+.94*leap)
   elif 'wing' in n:z=.0001+wings;ry=-side*(1.17*wings+.12*sin(t*9))
   matrices.append(matrices[parent]@xf((a,b,h),(rx,ry,rz),z))
  self.objects.append((self.bot,np.array(matrices,dtype='f').transpose(0,2,1).tobytes(),paint))
 def render(self):
  c=self.c;self.fbo.use();self.fbo.clear();c.enable(gl.DEPTH_TEST)
  for passno in [1,0]:
   self.p['shadow'].value=passno
   for vao,mats,style in self.objects:
    if passno and (style<0 or getattr(self,"void",False)):continue
    self.p['style'].value=style
    if len(mats)<768:mats=mats+bytes(768-len(mats))
    self.p['bones'].write(mats);vao.render()
  c.disable(gl.DEPTH_TEST);self.out.use();self.quad.render(vertices=3)
  return np.frombuffer(self.out.read(components=3,alignment=1),dtype=np.uint8).reshape((H,W,3))[::-1].copy()
if __name__=='__main__':
 a=Studio()
 for i in range(4):
  a.start(width=13.5 if i!=2 else 21,az=.53 if i==1 else -.52 if i==0 else .44,bg=(.676,.69,.661) if i!=2 else (.122,.122,.13))
  if i==2:
   for j in range(5):a.unit(j,((j-2)*3.95,0,0),paint=j)
  else:a.unit(i,e=i==1,wings=i==3)
  cv2.imwrite(f'work/b{i}.jpg',cv2.resize(a.render()[:,:,::-1],(720,405),interpolation=cv2.INTER_AREA))
