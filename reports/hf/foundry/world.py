"""UC-01 / cutaway test hall, terrain samples and a repeatable search illustration."""
from rounds import *
from heapq import heappop,heappush
from random import Random
class Foundry(Draft):
 def __init__(self):
  super().__init__();self.sets={}
 def scenery(self,key,maker):
  # Bake static dressing once. Keep the rig, pistons and lights separate.
  if key not in self.sets:
   data=[]
   def block(x,y,z,w,d,h,k):
    a=props();a[:,:3]=a[:,:3]*(w,d,h)+(x,y,z);a[:,7]=k;a[:,8]=700+len(data);data.append(a)
   maker(block)
   buf=self.c.buffer(np.vstack(data).astype('f').tobytes())
   self.sets[key]=self.c.vertex_array(self.p,[(buf,'3f 3f 3f','position','normal','id')])
  self.objects.append((self.sets[key],xf().T.astype('f').tobytes(),-1))
def hall(a,t,mode='lab'):
 night=mode in ['shaft','press','assembly']
 floor=mode!='shaft'
 y=9 if mode!='assembly' else 14
 def make(b):
  for i in range(-10,11):
   x=i*2.7
   for j in range(8):
    b(x,y,j*2.4-3,2.69,.2,2.38,4 if night else 12)
   if i%4==0:
    b(x,y-.31,5,.43,.84,20,3)
    b(x,y-.78,5,.19,.16,20,9 if not night else 6)
   else:
    b(x,y-.23,3.54,2.61,.3,5.63,1)
    b(x,y-.43,3.54,2.31,.14,5.34,11)
    for j in range(6):
     b(x,y-.56,1.14+.43*j,2.24,.15,.36,4 if j%2 else 3)
     for k in range(6):
      b(x-1+k*.188,y-.663,1.14+.43*j,.086,.04,.119,[9,8,2,6,5,3][(j+k+i)%6])
     b(x+.58,y-.669,1.14+.43*j,.63,.03,.063,2)
    b(x,y-.62,5.95,1.85,.13,.114,7)
   if floor:
    for j in range(-7,6):b(x,j*2.65,-.28,2.685,2.638,.54,11 if night else 12)
  for z,k in [(.42,1),(.67,8),(6.44,3),(6.63,9),(9.42,3),(10.9,8)]:
   b(0,y-.59,z,56,.42,.14,k)
  for z in [8,10]:
   b(0,y-.61,z,56,.54,.42,1)
   for i in range(-10,11):b(i*2.7,y-.9,z,2.35,.2,.214,5 if night else 7)
  for x in [-17,17]:
   b(x,3,5,.48,.66,16,1)
   for z in range(11):b(x,2.61,z,.35,.15,.69,8 if z%3==0 else 6)
  if floor:
   for j in [-1,1]:
    b(0,3.68*j,.003,49,.16,.01,8)
    for i in range(-24,25):b(i,3.91*j,.003,.55,.09,.01,1)
  if mode=='shaft':
   b(0,0,-4,52,34,.5,13)
   for i in range(-12,13):
    b(i*1.52,6.1,-.38,1.49,1.37,4.2,3)
    b(i*1.52,5.38,.71,1.21,.04,.14,8)
 def wheel(x,z,dir):
  a.wheel((x,y-.65,z),(1.01,1.01,.22),1,(pi/2,0,0))
  a.wheel((x,y-.8,z),(.88,.88,.12),6,(pi/2,0,0))
  for j in range(3):
   q=t*2*dir+j*2*pi/3
   a.wheel((x+.261*cos(q),y-.885,z+.261*sin(q)),(.217,.217,.059),2,(pi/2,0,0))
 a.scenery(mode,make)
 for i in range(-4,5):
  if i%4==0:continue
  for k in [-1,1]:wheel(i*2.7+.55*k,4.86,k)
  a.box((i*2.7+.65*sin(4*t+i),y-.75,3.83),(.25,.04,.1),5)
 if mode=='shaft':
  for j in range(35):
   h=(t*(.86+(j%4)*.26)+17*j*.31)%5.92
   a.box((10*sin(437*j)+.33*sin(t+j),4.6*sin(j*114),-3.65+h),(.085,.085,.127),16,(t,t,2*t))
def woods(a,t,snow=False):
 def make(b):
  rng=Random(311)
  for i in range(-12,13):
   for j in range(-5,9):
    x=i*1.56;y=j*1.56;h=0 if j<3 else int((j-2)*(.61+.52*sin(i*.75+j*.17)))*.87
    b(x,y,h-.92,1.559,1.559,1.65,14)
    b(x,y,h-.065,1.56,1.56,.131,0 if snow else (15 if (i+j)%3 else 17))
    if j>1 and rng.random()<.23:
     b(x,y,h+.12,.047,.045,.36,15);b(x,y,h+.33,.176,.175,.13,9 if i%2 else 8)
    if j==6 or (j in [3,4] and abs(i)>3 and i%3==0):
     if j==6 and rng.random()>.45:continue
     ht=rng.uniform(1.7,3.31)
     b(x,y,h+ht/2,.529,.529,ht,14)
     for v in range(4):
      d=(3.01-v*.64)*rng.uniform(.78,1.16)
      b(x,y,h+ht-.7+.64*v,d,d,.86,4 if v%2 else 15)
      if snow:b(x,y,h+ht-.25+.64*v,d+.04,d+.04,.14,0)
  for i in range(-12,13):
   x=i*2.8
   h=3+6*abs(sin(i*.65+.12))
   b(x,19,h*.5,2.8,5,h,18);b(x,19,h,2.8,5,.85,0)
   b(x,18,h+.5,1.72,4,1.16,0)
 a.scenery('snow' if snow else 'forest',make)
 for j in range(9):
  x=21*sin(j*245)+.32*(t%15)
  a.box((x,14,9.3+1.6*sin(j*44)),(3+j%3,1,.43),0)
 for j in range(39):
  a.box((sin(113*j)*8+.47*sin(t+j),sin(56*j)*5+3,((j*2.67-t*1.42)%8)),(.056,.067,.067),7 if snow else 16,(t,j,t))
def tree(a,x,b):
 def cube(o,y,z,w,d,h,k):
  angle=min(1.22,b*2.3)
  a.box((x+o*cos(angle)+(z-1.42)*sin(angle)+b*2,y,1.42+(z-1.42)*cos(angle)-o*sin(angle)+2*b-4*b*b),(w,d,h),k,(0,angle,0))
 a.box((x,0,.68),(1.27,1.27,1.36),14)
 for j in range(3):cube(0,0,1.99+1.14*j,1.21,1.21,1.134,14)
 for j in range(3):
  for i in range(-2,3):
   for k in range(-2,3):
    if abs(i)+abs(k)>3-j or (j==0 and not i and not k):continue
    cube(i*.89,k*.89,4.13+j*.89,.892,.894,.892,15 if (i+k+j)%3 else 17)
 if b>0:
  for i in range(19):
   a.box((x+b*4*sin(i*31),-1-b*(1.9+cos(i)),1.6+b*(i%7+3)-8*b*b),(.19,.21,.23),14 if i%3 else 9,(b*7,i,b*5))
# Four-neighbour pursuit. The costed route on the same board may mine one tile.
start=(-5,0);finish=(5,0)
rock={(-2,j) for j in range(-3,2)}|{(1,j) for j in range(-1,4)}|{(3,-2),(3,-3),(4,2)}
def plan(costed):
 q=[(0,0,start)];distance={start:0};parent={};order=[]
 while q:
  _,g,p=heappop(q)
  if p in order:continue
  order.append(p)
  if p==finish:break
  for dx,dy in [(1,0),(0,1),(-1,0),(0,-1)]:
   x=p[0]+dx;y=p[1]+dy;n=x,y
   if abs(x)>5 or abs(y)>3 or (n in rock and not costed):continue
   v=g+(3 if n in rock else 1)
   if v>=distance.get(n,999):continue
   distance[n]=v;parent[n]=p
   heappush(q,(v+(abs(5-x)+abs(y) if costed else 0),v,n))
 path=[finish]
 while path[-1]!=start:path.append(parent[path[-1]])
 return order,path[::-1],distance
bfs,astar=plan(False),plan(True)
def grid(a,t,s):
 fast=s>=2.51
 order,path,depth=astar if fast else bfs
 a.start((0,0,.01),.68-.51*curve(s/6.2),.82+.13*sin(.73*s),20.31-.96*curve(s/6),navy,x=.246,y=.015)
 a.box((0,0,-.545),(11.5,7.51,.64),3)
 a.box((0,0,-.65),(11.61,7.61,.09),5)
 v=sat((s-4.4)/1.44) if fast else sat((s-1.7)/.74)
 n=(len(path)-1)*v
 for x in range(-5,6):
  for y in range(-3,4):
   p=x,y
   active=p in order and (s>2.56+order.index(p)*.055 if fast else s>.092*depth[p])
   on=p in path and path.index(p)<=n
   k=(13 if fast else 5) if on else (18 if fast else 19) if active else 11
   a.box((x,y,-.132),(.969,.969,.27),k)
   if p in rock:
    q=0 if not fast or p not in path else ramp(n,path.index(p)-1.04,path.index(p)-.08)
    if q<1:a.box((x,y,.415+.65*q),(.97*(1-q),.97*(1-q),.827*(1-q)),12,(q,q,0))
    if 0<q<1:
     for j in range(5):a.box((x+.74*q*sin(j*16),y+.76*q*cos(j*16),.89+q*(2+j*.2)-2*q*q),(.21,.21,.21),6,(3*q,j,q))
   if active and not on and p not in rock:a.wheel((x,y,.028),(.14,.14,.045),7)
 a.ring((5,0,.084),(.86,.86,.08),8)
 a.rod((5,0,.05),(5,0,1.4),.072,6)
 a.box((5.27,0,1.19),(.57,.083,.43),8)
 m=min(len(path)-2,int(n));u=n-m
 x,y=np.array(path[m])*(1-u)+np.array(path[m+1])*u
 a.unit(t,(x,y,.05+.08*abs(sin(n*pi))),size=.36,angle=1.42,walk=1,step=n*pi)
