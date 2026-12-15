from pathlib import Path
import cv2,numpy as np,av,sys,json,ctypes,os
from functools import lru_cache
from fractions import Fraction
if os.name=='nt':ctypes.windll.kernel32.SetPriorityClass(-1,0x4000)
cv2.setNumThreads(1)
W,H,F=1920,1080,24
T=json.loads(Path('work/time.json').read_text())
D=Path('../../../deploy/runner/artifacts/survival-20261215')
class Feed:
 def __init__(self,n):
  self.c=cv2.VideoCapture(str(D/(n+'.mp4')),cv2.CAP_FFMPEG,[cv2.CAP_PROP_N_THREADS,1])
  self.rate=self.c.get(5);self.last=-1
 def get(self,t):
  i=int(t*self.rate)
  if i<self.last or i-self.last>24:self.c.set(1,i);self.last=i-1
  while i>self.last:
   assert self.c.grab()
   self.last+=1
  return self.c.retrieve()[1]
@lru_cache(None)
def feed(n):return Feed(n)
def smooth(t):
 t=max(0,min(1,t));return t*t*(3-2*t)
@lru_cache(10)
def png(name,i):
 p=Path(f'work/{name}/{i:03}.png')
 if not p.exists():raise FileNotFoundError(p)
 return cv2.imread(str(p))
def bot(i):return png('bot',max(0,min(239,round(i))))
def fill(a,w=W,h=H,z=1):
 y,x=a.shape[:2];u=min(x,y*w/h)/z;v=u*h/w
 return cv2.resize(a[int((y-v)*.5):int((y+v)*.5),int((x-u)*.5):int((x+u)*.5)],(w,h),interpolation=cv2.INTER_LINEAR)
def blank():return np.full((H,W,3),(37,26,12),dtype='uint8')
def panel(a,b,report=False):
 img=blank();y=211 if report else 197
 for x,c in [(58,a),(977,b)]:img[y:y+497,x:x+884]=fill(c,884,497)
 return img
def mc(n,t):return feed(n).get(t)
def scene(t):
 i=max(0,sum(t>=u for u in T)-1);s=t-T[i]
 if i<2:return blank()
 if i==2:return png('fleet',min(79,int(s*26)))
 if i==3:return bot(s*13.4)
 if i==4:return bot(63+s*13.56)
 if i==5:return bot(96+min(1.75,1.58*s))
 if i==6:return bot(98+16.9*s)
 if i==7:return blank()
 if i==8:return png('jump',int(s*6))
 if i==9:
  u=s/(T[10]-T[9])
  return png('jump',int(13+18*smooth(u*2.7)+9*u))
 if i==10:
  j=min(81,round(s*22))
  return panel(png('jump',j),png('fall',j))
 if i==11:return fill(png('jump',min(85,62+int(s*11))),z=1+.13*s)
 if i in (12,13):
  u=t-T[12];return panel(mc('control-view',18+1.65*u),mc('candidate-view',14+1.38*u))
 if i==14:
  if s<1.17:at=42+s*6
  elif s<2.33:at=71+(s-1.17)*7
  else:at=113.4+(s-2.33)*2.4
  return fill(mc('candidate-view',at),z=1.27)
 if i==15:return fill(mc('candidate-view',136+s*3),z=1.22)
 if i==16 and s<2.12:return bot(187+s*24.7)
 if i==16:return fill(mc('elytra-goto',1.2+(s-2.12)*5.38),z=1.1)
 if i==17:return fill(mc('elytra-goto',13.37+3.46*s),z=1.08)
 if i==18:return png('fleet',min(79,int(s*16.5)))
 return blank()
def report(t):
 if t<12:return panel(mc('control-view',18+t*1.41),mc('candidate-view',14+t*1.2),True)
 if t<16:return fill(mc('candidate-view',42+(t-12)*2.45),z=1.12)
 if t<20:return fill(mc('candidate-view',71+(t-16)*3.1),z=1.14)
 if t<23:return fill(mc('candidate-view',113+(t-20)*1.12),z=1.11)
 if t<27:return fill(mc('candidate-view',128+(t-23)*5),z=1.12)
 if t<30:return fill(mc('hunt',14+(t-27)*1.92),z=1.2)
 if t<33:return fill(mc('hunt',40.59+(t-30)*.66),z=1.24)
 if t<35.5:return fill(mc('hunt',56.85+(t-33)*.68),z=1.2)
 if t<39:return fill(mc('hunt',71+(t-35.5)*3.56),z=1.14)
 if t<44:return blank()
 return fill(mc('elytra-goto',.32+(t-44)*1.52),z=1.04)
def build(name,duration,fn):
 with av.open(f'work/{name}.mp4','w',options={'movflags':'+faststart'}) as out:
  v=out.add_stream('libx264',rate=F);v.width=W;v.height=H;v.pix_fmt='yuv420p';v.thread_count=1
  v.options={'crf':'14','preset':'veryfast','x264-params':'threads=1:lookahead-threads=1:keyint=24'}
  for j in range(round(duration*F)):
   if j%240==0:print(name,j//24,flush=True)
   f=av.VideoFrame.from_ndarray(fn(j/F),format='bgr24');f.pts=j
   out.mux(v.encode(f))
  out.mux(v.encode())
if __name__=='__main__':
 assert cv2.imwrite('work/meal.jpg',mc('hunt',41.0),[cv2.IMWRITE_JPEG_QUALITY,97])
 if 'report' in sys.argv:build('evidence2',59,report)
 else:build('picture',T[-1],scene)
