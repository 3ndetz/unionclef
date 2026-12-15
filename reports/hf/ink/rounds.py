from draw import *
gray=(.673,.682,.662); coal=(.132,.128,.145);ivory=(.874,.853,.796); navy=(.078,.163,.239)
def sat(x):return min(1,max(0,x))
def ramp(s,a,b):return curve((s-a)/(b-a))
def punch(s,a=.28,b=.44):return ramp(s,a-.27,a)-ramp(s,b,b+.34)
def shape(name):
 def sample(i,j):
  u=i*2*pi/36
  if name=='oval':
   v=pi*(j/18-.5);n=(sin(u)*cos(v),cos(u)*cos(v),sin(v))
   return [k*.5 for k in n]+list(n)
  if name=='ring':
   v=2*pi*j/12;r=.48+.02*cos(v)
   return [r*sin(u),r*cos(u),.5*sin(v),sin(u)*cos(v),cos(u)*cos(v),sin(v)]
  k=[(0,-.5,0,-1),(.479,-.5,0,-1),(.495,-.48,.707,-.707),(.5,-.452,1,0),(.5,.452,1,0),(.495,.48,.707,.707),(.479,.5,0,1),(0,.5,0,1)][j]
  return [k[0]*sin(u),k[0]*cos(u),k[1],sin(u)*k[2],cos(u)*k[2],k[3]]
 data=[]
 for i in range(36):
  for j in range(dict(oval=18,ring=12,lathe=7)[name]):
   for a,b in [(0,0),(1,0),(1,1),(1,1),(0,1),(0,0)]:data.append(sample(i+a,j+b)+[0,0,0])
 return np.asarray(data,dtype='f')
class Draft(Studio):
 def __init__(self):
  super().__init__()
  self.parts={}
  for n in ('oval','ring','lathe'):
   data=shape(n)
   for i in range(17):
    data[:,7]=i;data[:,8]=510+i
    self.parts[n,i]=self.c.vertex_array(self.p,[(self.c.buffer(data.tobytes()),'3f 3f 3f','position','normal','id')])
 def item(self,m,n,x,d,k,shadow=True):
  self.objects.append((self.parts[n,k],m.T.astype('f').tobytes(),0 if shadow and x[2]>.16 else -1))
 def oval(self,x,d,k,r=(0,0,0)):self.item(xf(x,r,d),'oval',x,d,k)
 def wheel(self,x,d,k,r=(0,0,0)):self.item(xf(x,r,d),'lathe',x,d,k)
 def ring(self,x,d,k,r=(0,0,0)):self.item(xf(x,r,d),'ring',x,d,k)
 def rod(self,x,y,w,k):
  v=np.array(y)-x;l=np.linalg.norm(v)
  mid=(np.array(x)+y)*.5
  mat=xf(mid,(0,math.acos(v[2]/l),math.atan2(v[1],v[0])),(w,w,l))
  self.item(mat,'lathe',mid,(w,w,l),k)
def oak(a,x,b):
 # Hand-shaped tree, four main boughs and individually placed leaf clusters.
 def pt(i,j,k):
  if k<1.6:return (x+i,j,k)
  q=b*max(0,k-1.6)*.49
  return (x+i+1.5*b+q,j+.28*b,k+2.03*b-6.64*b*b)
 a.rod((x,0,0),(x-.13,0,1.58),.84,14)
 for i in range(5):
  h=2*pi*i/5
  a.rod((x,0,.47),(x+.82*sin(h),.82*cos(h),.07),.228,14)
 a.rod(pt(-.13,0,1.6),pt(.22,0,3.54),.63,14)
 for i,(dx,dy,z) in enumerate([(-1.06,0,4.61),(.69,1.02,4.5),(.96,-.55,4.36),(.01,.06,5.68),(-.39,-.83,4.76)]):
  a.rod(pt(.15,0,3.02),pt(dx,dy,z),.276,14)
  a.oval(pt(dx,dy,z),(2.03,1.87,1.68),15,(0,i*.8,1))
  for j in range(4):
   h=i*1.1+j*pi/2
   a.oval(pt(dx+.78*cos(h),dy+.69*sin(h),z+.34*sin(3*h)),(.92,.97,.935),15)
 for i in range(6):
  if b>0:
   a.oval((x-.3+b*(i-1),-b*i*.67,2.1+b*(i+3)-8*b*b),(.21,.22,.38),14,(i*b,6*b,0))
def dais(a,x,y,h,r,accent=8):
 a.wheel((x,y,h-.277),(r,r,.53),3);a.wheel((x,y,h-.09),(r+.032,r+.032,.163),6)
 a.wheel((x,y,h-.024),(r*.952,r*.952,.091),0);a.ring((x,y,h+.023),(r*.857,r*.857,.037),accent)
def array(a,t,s):
 u=curve(s/2.95)
 a.start((0,.8+u*1.45,2.21),-.74+.48*u,.45-.14*u,28-10.95*u-.18*s,coal)
 for j in range(3):
  b=3.64*j
  for side in (-1,1):
   a.rod((-19,b+1.2*side,-.21),(19,b+1.2*side,-.21),.139,6)
  for i in range(-4,5):
   x=3.64*i+(1.86 if j%2 else 0)+s*1.37-1.86
   if abs(x)>14:continue
   dais(a,x,b,-.015,3.36,8)
   a.unit(t+i+j,(x,b,.01),angle=-.31+.25*ease((s-j*.13-i*.06)*1.8),size=.775,paint=(i+j*3)%5)
def press(a,s):
 for i in range(3):
  x=4.34*(i-1);at=[1.91,3.18,4.83][i]
  act=ramp(s,at-.185,at)-ramp(s,at+.074,at+.38)
  y=1.88*(1-act)
  dais(a,x,0,.39,3.92)
  a.wheel((x,0,4.23),(2.58,2.58,.44),3)
  a.oval((x,0,4.44),(2.59,2.59,.77),0)
  a.oval((x,0,4.88),(.336,.336,.31),5 if s>at else 3)
  for k in [-1,1]:
   a.rod((x+1.33*k,.09,.22),(x+1.04*k,.09,4.34),.162,6)
   a.wheel((x+1.33*k,.09,.52),(.384,.384,.66),3)
  a.rod((x,0,.89+y),(x,0,4.12),.44,6)
  a.wheel((x,0,3.84),(.688,.688,.74),11)
  a.oval((x,0,.879+y),(2.06,2.06,.591),8)
  a.wheel((x,0,.752+y),(2.22,2.22,.274),8)
  a.wheel((x,0,.579+y),(2.13,2.13,.185),1)
  a.wheel((x,0,.439),(2.63,2.63,.042),0)
def display(a,t,s):
 u=curve(s/3.5)
 a.start((0,0,2.35),-.38+.71*u,.24,15-3.1*ease(s*.93),ivory,x=.29)
 dais(a,0,0,.518,5.11,3)
 a.wheel((0,0,.68),(2.11,2.11,.47),3)
 a.ring((0,.02,2.66),(5.15,5.15,.22),(6),(pi/2,s*.6,.22+u))
 a.ring((0,.02,2.66),(5.72,5.72,.126),8,(pi/2-.48,s*.47,-.32+u*.44))
 for k in range(3):
  q=s*1.5+k*2*pi/3
  a.oval((2.44*sin(q),-1.24*sin(q),2.61+2.47*cos(q)),(.34,.34,.34),8 if not k else 0)
 a.unit(t,(0,0,.858),angle=(s-.63)*2.02,size=.765)
def lanes(a,t,s,show):
 if show==0:
  q=ease(s*.92)
  a.start((.3,0,2.34),.48-.51*q,.62-.43*q,11+10*q-.52*s,gray)
  a.unit(t,(-4.85,0,0),angle=1.34,aim=.37*sin(t*5),bend=.28*curve(s/.5))
 elif show==1:
  u=s/5.027;v=sat((s-.41)/4.04)
  h=4*3.06*v*(1-v);x=-4.85+9.42*v
  a.start((x*.55,0,2.3+h*.62),-.18+u*.44,.2+sin(pi*u)*.21,18.1+sin(pi*u)*3.3,navy)
  a.unit(t,(x,0,h),angle=1.45,aim=-.11,leap=sin(pi*v),bend=.13*sin(pi*v))
 else:
  u=sat((s-.28)/1.44);v=sat((s-1.42)/1.42)
  a.start((.35,0,2.3),-.61+.61*curve(s/3.91),.49-.19*curve(s/3.91),24.7-3.78*curve(s/3.8),gray)
  for j,q in enumerate([u,v]):
   x=-5+(10.1 if j==0 else 5.37)*q;h=12.2*q*(1-q)
   if j and s>2.84:h=-9*(s-2.84)-7*(s-2.84)**2
   a.unit(t+j,(x,3.8-7.6*j,h),angle=1.53-.88*ease((s-2.45)/1.7),leap=sin(pi*q),paint=2 if j else 0,bend=.18*sin(pi*q)+(.52*sat(s-2.35) if j else 0))
 for lane in ([0] if show<2 else [3.8,-3.8]):
  for dx in [-5.47,5.47]:
   dais(a,dx,lane,0,5.45)
   a.wheel((dx,lane,-6.62),(3.86,3.86,12.67),11)
   for j in range(4):a.wheel((dx,lane,-.85-j*.59),(4.5,4.5,.161),6 if j else 8)
def rack(a,t,s):
 a.start((0,0,.76),.48+.38*curve(s/8.4),.83,26.85-1.31*curve(s/5),gray,x=-.056,y=-.016)
 for j in range(18):
  r=7.6 if j<12 else 3.91
  u=2*pi*j/(12 if j<12 else 6)+s*.18*(1 if j<12 else -1)
  x=r*cos(u);y=r*sin(u);h=-13*(1-spring((s-.098*j)*2.09))
  dais(a,x,y,h,3.51,8 if j%3 else 3)
  a.unit(t+j,(x+.34*sin(s*4+j),y,h+.03+.35*abs(sin(s*4+j))),size=.38,angle=-u,paint=j%4,walk=1,step=s*9+j)
 if s>6.98:
  h=-6+7.86*spring((s-6.98)*1.77)
  dais(a,0,0,h,3.78,8);a.oval((0,0,h+.66),(1.6,1.6,1.6),8)
