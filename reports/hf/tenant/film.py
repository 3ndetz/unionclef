"""Render the existing HyperFrames rushes and new title artwork with a bounded CPU footprint."""
import av,cv2,sys,math,json,os,ctypes
from pathlib import Path
from functools import lru_cache
import numpy as np
from PIL import Image,ImageDraw,ImageFont,ImageOps
from fractions import Fraction
if os.name=='nt':ctypes.windll.kernel32.SetPriorityClass(-1,0x4000)
cv2.setNumThreads(1)
W,H,F=1920,1080,24
A=Path('../../pitch/hf/assets')
T=json.loads(Path('work/time.json').read_text())
L=Path('script.txt').read_text().splitlines()
ink='#102329';cream='#f8edd3';red='#cb3925';gold='#ffb736';mint='#76e0cc'
@lru_cache(None)
def font(size,k=0):
 f=ImageFont.truetype(str(A/['BebasNeue-Regular','IBMPlexMono-Bold','DMSerifDisplay-Italic','Inter','DMSerifDisplay-Regular'][k])+'.ttf',size)
 if k==3:f.set_variation_by_name('Bold')
 return f
def text(im,x,y,s,size,col=cream,k=0,anchor='mm',stroke=0):
 f=font(size,k)
 if f.getlength(s)>1830:raise ValueError(s)
 ImageDraw.Draw(im).text((int(x),int(y)),s,font=f,fill=col,anchor=anchor,stroke_width=stroke,stroke_fill=ink)
def rect(im,b,c):ImageDraw.Draw(im).rectangle(b,fill=c)
def seal(im,x,y,s,angle=-8,color=red):
 f=font(86);a=Image.new('RGBA',(int(f.getlength(s))+68,129))
 ImageDraw.Draw(a).rounded_rectangle((4,4,a.width-5,124),10,cream,color,7)
 text(a,a.width//2,71,s,86,color)
 a=a.rotate(angle,Image.Resampling.BICUBIC,expand=True)
 im.paste(a,(int(x-a.width/2),int(y-a.height/2)),a)
def strip(im,x,y,s,c=gold):
 w=int(font(33,1).getlength(s))+44
 rect(im,(x,y,x+w,y+65),c);text(im,x+22,y+32,s,33,ink,1,'lm')
@lru_cache(None)
def art(n):
 return np.array(ImageOps.fit(Image.open(A/(n+'.jpg')).convert('RGB'),(W,H)))
def back(n,t,dim=.69):
 a=art(n);z=1+.016*t
 return Image.fromarray(cv2.convertScaleAbs(cv2.warpAffine(a,cv2.getRotationMatrix2D((960,540),0,z),(W,H)),alpha=dim))
def ease(t):return 1-(1-min(1,max(0,t)))**4
@lru_cache(None)
def paper(which):
 a=Image.new('RGB',(1160,752),cream)
 rect(a,(0,0,1159,20),red)
 for x in range(32,1150,40):ImageDraw.Draw(a).ellipse((x,710,x+17,727),fill='#b9aa89')
 text(a,60,74,'THE END    /    PROPERTY MANAGEMENT',31,ink,1,'lm')
 text(a,1100,74,'FORM  01',31,ink,1,'rm')
 rect(a,(61,120,1100,124),ink)
 if which==0:
  text(a,58,224,'RENT DUE',172,ink,0,'lm')
  text(a,1094,220,'64 emeralds',70,red,2,'rm')
  for j,(k,v) in enumerate([('TENANT','Aperture Science'),('PREMISES','One (1) word'),('LANDLORD','The Ender Dragon')]):
   y=352+j*109;rect(a,(60,y-52,1099,y-50),'#a69575');text(a,60,y,k,32,ink,1,'lm');text(a,1098,y,v,54,ink,4,'rm')
 else:
  text(a,56,215,'LEASE AGREEMENT',125,ink,0,'lm')
  text(a,62,326,'SECTION  8    /    FIRE SAFETY',36,red,1,'lm')
  for j,s in enumerate(['In the event of a fire, the landlord','must attend the premises in person.']):
   text(a,60,430+j*88,s,58,ink,4,'lm')
  rect(a,(762,563,993,570),red)
 return a.rotate(2.6,Image.Resampling.BICUBIC,expand=True,fillcolor=ink)
def document(im,t,k):
 a=paper(k);x=960-a.width//2;y=int(79+1010*(1-ease(t*3)))
 im.paste(a,(x,y))
 if t>(1.04 if not k else 4.82):seal(im,1430,810,'PAST DUE' if not k else 'IN PERSON',-11)
class Reel:
 def __init__(self):self.src=None
 def get(self,v,n,p):
  path=f'../cave-johnson-0.95.{v}/hf/videos/v{n}.mp4' if v else '../../pitch/work/gamer_pitch.mp4'
  if self.src!=path or p<self.p-.04:
   if self.src:self.c.close()
   self.c=av.open(path);self.s=self.c.streams.video[0];self.s.thread_count=1
   self.src=path;self.c.seek(int(p/self.s.time_base),stream=self.s)
   self.it=self.c.decode(video=0);self.fr=next(self.it)
  self.p=p
  while self.fr.time<p-.022:
   f=next(self.it,None)
   if f is None:break
   self.fr=f
  return self.fr.to_ndarray(format='rgb24')
r=Reel();b=Reel()
def clip(v,n,t,z=1.28):
 a=r.get(v,n,t);h,w=a.shape[:2];dw=min(w,h*16/9)/z;dh=dw*9/16
 return Image.fromarray(cv2.resize(a[int((h-dh)/2):int((h+dh)/2),int((w-dw)/2):int((w+dw)/2)],(W,H)))
def scene(t):
 i=max(0,sum(t>=u for u in T)-1);s=t-T[i];u=t-T[0]
 if i==0:
  im=back('dragon',t,.83);strip(im,80,74,'3NDETZ LABS    /    INCOMING MAIL')
  if s>1.65:seal(im,1395,760,'SHE WROTE BACK',-6)
 elif i<3:
  im=back('board',t-4,.54);document(im,t-T[1],0)
  if i==2 and s>1.64:seal(im,771,546,'THE END',5)
 elif i==3:
  im=back('lab',s,.52)
  text(im,960,223,'A P E R T U R E    S C I E N C E',46,cream,1)
  text(im,960,342,'returns to Minecraft',86,cream,2)
  if s>.65:
   y=583+int((1-ease((s-.65)*4))*470)
   text(im,972,y+14,'UNIONCLEF',334,red,0,stroke=8);text(im,960,y,'UNIONCLEF',334,cream,0,stroke=6)
  if s>2.65:seal(im,1370,753,'THE RENT IS DUE',-7)
 elif i==4 and s<3.12:
  im=clip(0,0,2+s*2.7);strip(im,64,61,'SURVIVAL    /    FIRST CONTACT')
 elif i==4:
  im=back('board',s,.49)
  a=Image.new('RGB',(1160,752),cream);rect(a,(0,0,1159,23),red)
  text(a,108,190,'Dear Tree,',91,ink,2,'lm')
  msg='I hope this email finds you well.'
  text(a,110,338,msg[:int((s-3.1)*21)],55,ink,4,'lm')
  text(a,108,517,'Kind regards,',54,ink,2,'lm');text(a,108,610,'Artificial Intelligence',52,ink,1,'lm')
  im.paste(a,(370,69))
  if s>5.04:seal(im,1360,649,'UNREAD')
 elif i==5:
  im=clip(0,0,37.98+s*.92,1.54);strip(im,64,61,'CRAFTING    /    OFFICE FURNITURE')
 elif i==6:
  im=clip(61,12,5.25+s*.65,1.33);strip(im,64,61,'TUNGSTEN    /    CANDIDATE MOVES')
 elif i==7:
  im=clip(66,2,2.4+s);strip(im,64,61,'LAVA PIT    /    ENTRY')
  if s>.43:seal(im,960,532,'PROMOTION DENIED')
 elif i in [8,9,10]:
  a=t-T[8];im=Image.new('RGB',(W,H),ink)
  text(im,960,81,'TUNGSTEN     /     TWO-BLOCK LAVA PIT     /     SELECTED RUNS',37,cream,1)
  for j,(reader,n,d,name,c) in enumerate([(r,37,9.34,'BEFORE',gold),(b,39,7.86,'AFTER',mint)]):
   x=53+j*925;raw=reader.get(66,n,min(d,a*1.48))
   im.paste(Image.fromarray(cv2.resize(raw,(888,500))),(x,187))
   rect(im,(x,174,x+887,186),c)
   label=['43.7 S','6.0 S'][j] if a*1.48>=d else 'IN TEST'
   text(im,x,791,name,75,cream,0,'lm');text(im,x+850,790,label,106,c,0,'rm')
  if i==10:seal(im,964,468,'DOOR OPEN',-8)
 elif i==11:
  if s<2.5:im=clip(61,26,s+.12)
  elif s<4.96:im=clip(60,23,1+(s-2.5)*2.5)
  else:im=clip(58,66,2.7+(s-4.96)*1.45)
  strip(im,64,61,'PORTAL WORKS    /    OBSIDIAN')
 elif i==12:
  if s<.92:im=clip(61,14,s)
  elif s<1.78:im=clip(61,2,s-.92)
  else:im=clip(61,35,3.04+(s-1.78)*1.02)
  strip(im,64,61,'NETHER    /    SITE INSPECTION')
 elif i==13:
  im=clip(61,35,4.36+s*.13,1.31+s*.24);seal(im,1308,694,'UP TO CODE',-7)
 elif i==14 and s<2.18:
  im=clip(62,47,.3+1.6*s);strip(im,64,61,'NETHER    /    FIELD RECORDING')
 elif i==14 or (i==15 and s<.88):
  im=back('dragon',t-T[14],.82)
  strip(im,64,61,'THE END    /    ARTIST’S IMPRESSION')
  if i==15:seal(im,960,568,'STILL ALIVE')
 elif i<=16:
  im=back('board',t-T[15],.45);document(im,t-T[15]-.88,1)
 elif i==17:
  im=clip(58,66,2+s*1.5,1.4);strip(im,64,61,'FACILITIES    /    BUCKET REQUEST')
 elif s<3.4:
  if s<1.1:im=clip(61,14,s)
  elif s<2.2:im=clip(61,2,(s-1.1)*.77)
  else:im=clip(60,36,1.4+(s-2.2)*1.6)
 else:
  im=back('dragon',s-3.4,.42)
  text(im,960,221,'3 N D E T Z    L A B S',41,cream,1)
  text(im,960,474,'UNIONCLEF',306,cream,stroke=6)
  text(im,960,691,'github.com/3ndetz/unionclef',55,gold,1)
  text(im,960,937,'MUSIC   /   CO-OP PROTOCOL     •     ACE-LAB',31,cream,1)
  if s>4.44:seal(im,1390,577,'SHE’S HOME',-8)
 return im
