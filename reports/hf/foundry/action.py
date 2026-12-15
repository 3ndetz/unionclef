from world import *
from math import exp
import random
cuts=json.loads(Path('work/cut.json').read_text())
N=round(cuts['out']*F)
gray=(.673,.682,.662); coal=(.132,.128,.145);ivory=(.874,.853,.796); navy=(.078,.163,.239)
def sat(x):return min(1,max(0,x))
def ramp(s,a,b):return curve((s-a)/(b-a))
def punch(s,a=.28,b=.44):return ramp(s,a-.27,a)-ramp(s,b,b+.34)
def action(a,t):
 key=max((k for k in cuts if cuts[k]<=t),key=lambda k:cuts[k]) if t>=cuts['lab'] else 'lab'
 s=t-cuts[key]
 a.void=key in ["gap","physics","branch","hired","test","core","engine"]
 if key in ['lab','chart','numbers']:
  a.start(bg=gray)
 elif key=='world':display(a,t,s);hall(a,t)
 elif key=='him':array(a,t,s);hall(a,t,"assembly")
 elif key=='poem':
  if s<5.43:
   a.start((0,0,2.03),-.135+.27*curve(s/5.4),.32,16.3-.14*s,gray)
   press(a,s);hall(a,t,"press")
  else:
   v=s-5.43
   a.start((-.32,0,3.44),.55-.86*curve(v/4.5),.31,16.81-.44*v,(.47,.79,.92))
   woods(a,t);tree(a,2.34,0)
   # A brain without actuators, suspended by an overhead cable.
   x=-2.7+.51*sin(v*4.55)*ease(v*2)
   a.rod((x,0,3.98),(x,0,10),.063,1)
   a.oval((x,0,3.34),(2.68,1.58,2.04),0)
   a.oval((x,-.456,3.33),(2.49,.959,1.35),1)
   for i in range(5):a.oval((x+(i-2)*.34,-.919+.034*(i-2)**2,3.33),(.164,.126,.153+.36*abs(sin(v*6+i*.63))),5)
 elif key in ['body','union']:
  u=t-cuts['body']
  if u<1.24:
   a.start((0,0,2.26),1.81-1.24*ease(u),.28,21.8-3.36*curve(u/1.27),coal)
   for j in range(5):a.unit(t+j,((j-2)*3.46,0,7*(1-spring((u-.078*j)*1.71))),angle=-.12,paint=[1,3,0,2,5][j])
  else:
   a.start((0,0,2.48),.71-.99*curve(s/2.38),.185,11.38-.71*ease(s*.87),gray,x=-.27)
   a.unit(t,angle=.06,aim=.16*sin(t*4.44))
  hall(a,t,'assembly' if u<1.24 else 'lab')
 elif key in ['apart','brains','core']:
  u=t-cuts['apart']
  q=spring((u-.37)*1.9)
  zoom=ramp(t-cuts["core"],-.31,.58)
  a.start((.3*zoom,-1.92*zoom,2.48+.38*q-.46*zoom),.28+.28*curve(u/2.8)-.84*ramp(u,3.28,5.9),.29-.13*zoom,11.2+2.9*q-10.36*zoom,gray)
  a.unit(t,e=q,aim=.13*sin(u*3.26),spin=.44*zoom)
  hall(a,t)
  for j in range(12):
   dt=u-.55-.051*j
   if dt<0:continue
   a.oval((.35+sin(28*j)*dt*2.88,-1.86+.68*cos(21*j)*dt,max(.08,2.36+(j%4)*dt-6.1*dt*dt)),(.13,.14,.212),9,(dt*7,dt*3,dt*5))
 elif key=='engine':grid(a,t,s)
 elif key in ['gap','physics','branch','hired']:
  j=0 if key=='gap' else 1 if key=='physics' else 2
  lanes(a,t,s if j<2 else t-cuts['branch'],j)
  hall(a,t,'shaft')
  if j==1:
   for m in range(3):
    for i in range(28):
     v=i/27
     if s<.08+i*.031+m*.38:continue
     a.oval((-4.85+v*(9.42-m*1.98),-.08*m,1.56+(12.24-m*1.32)*v*(1-v)-(m*2.35)*v**4),(.175,)*3,5 if m==0 else 13)
 elif key=='test':rack(a,t,s);hall(a,t,'assembly')
 elif key in ['walk','wings']:
  u=t-cuts['walk'];z=t-cuts['wings'];v=ramp(z,.22,.74)
  a.start((0,0,2.4),1.52-1.98*ramp(u,1.34,2.55),.18+.16*sin(.7*u),11.03+3.89*v,gray)
  woods(a,t,True);dais(a,0,0,0,5.25)
  for j in range(12):
   h=u*2+j*pi/6
   a.oval((2.02*sin(h),2.02*cos(h),.034),(.25,.25,.061),8)
  a.unit(t,(0,0,.13*abs(sin(u*8.63))+16*ramp(z,1,1.88)),angle=1.38*(1-v),walk=1-v,step=u*8.63,wings=v,leap=.37*v,bend=.16)
 elif key=='poem2':
  x=s*2.8-4
  a.start((x,0,2.64),.8-.51*curve(s/4.15),.17,15.2-3.54*curve(s/4.17),(.53,.73,.85))
  woods(a,t,True)
  a.unit(t,(x,0,.135*abs(sin(t*8.15))),angle=1.55,walk=1,step=t*8.15,paint=1)
 elif key in ['send','paper','punch']:
  u=t-cuts['send'];f=t-cuts['punch']
  a.start((-.11,0,3.35),-.38+.74*curve(u/5.22),.29,16.01-.18*u+1.22*ease((f-.28)*3),(.48,.78,.85))
  woods(a,t);tree(a,1.46,max(0,f-.42))
  a.unit(t,(-.949,.25,0),angle=pi/2-.224,aim=-.16,bend=.19*punch(f,.38,.76),punch=1.75*punch(f,.425,.69)-.66*punch(f,.067,.117))
 elif key=='logo':
  a.start((0,0,2.48),.65-.95*curve(s/4.66),.22,12.61-.55*ease(s),coal,x=-.505)
  a.unit(t,angle=.08,wings=.85*spring(s*1.26));hall(a,t,"press")
 else:a.start(bg=gray)
 return a.render()
def game(i):
 global stream
 t=i/F
 if stream is None:
  stream=cv2.VideoCapture('../../../deploy/runner/artifacts/survival-20261215/elytra-goto.mp4',cv2.CAP_FFMPEG,[cv2.CAP_PROP_N_THREADS,1])
  stream.set(1,21)
 ok,fr=stream.read();assert ok
 return cv2.resize(fr,(W,H),interpolation=cv2.INTER_CUBIC)[:,:,::-1].copy()
stream=None
if __name__=='__main__':
 a=Foundry()
 if 'test' in sys.argv:
  times=[5.7,8.35,12.4,17.3,20.36,22.64,25,27,30.23,32.95,33.78,36.57,39.6,42.68,47.02,53.42,57.94,cuts['wings']+.78,cuts['poem2']+1.42,cuts['send']+1.7,cuts['logo']+2]
  im=np.vstack([np.hstack([cv2.resize(action(a,t),(432,243),interpolation=cv2.INTER_AREA) for t in times[j:j+3]]) for j in range(0,len(times),3)])
  cv2.imwrite('work/action.jpg',im[:,:,::-1]);sys.exit()
 with av.open('work/plate.mp4','w') as out:
  v=out.add_stream('h264_nvenc',rate=60);v.width=W;v.height=H;v.pix_fmt='yuv420p';v.thread_count=2
  v.options={'rc':'constqp','qp':'13','preset':'p3','g':'30'}
  for i in range(12 if 'probe' in sys.argv else N):
   t=i/F
   if not i%300:print(i,time.strftime('%H:%M:%S'),flush=True)
   img=game(i) if cuts['fly']<=t<cuts['poem2'] else action(a,t)
   f=av.VideoFrame.from_ndarray(img,format='rgb24');f.pts=i
   out.mux(v.encode(f))
  out.mux(v.encode())
