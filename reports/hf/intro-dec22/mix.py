"""Original score: Office Furniture, 132 bpm. Stereo, dry centre dialogue."""
import numpy as np,json,ctypes
from scipy.io import wavfile
from scipy.signal import butter,sosfilt,resample_poly
from pathlib import Path
ctypes.windll.kernel32.SetPriorityClass(-1,0x4000)
S=48000
T={};t=.48;voices=[]
lines=json.loads(Path('lines.json').read_text())
for k in lines:
 r,x=wavfile.read('voice/'+k+'.wav')
 x=x.astype(float)/32768
 if x.ndim==2:x=x.mean(1)
 x=resample_poly(x,S,r)
 x=sosfilt(butter(2,75,fs=S,btype='high',output='sos'),x)
 i=np.where(abs(x)>.008)[0]
 x=x[max(0,i[0]-2400):i[-1]+4800]
 x=x*.115/np.mean(x*x)**.5
 x=.68*np.tanh(x/.68)
 x[:360]*=np.linspace(0,1,360);x[-510:]*=np.linspace(1,0,510)
 t=round(t*60)/60;T[k]=t;voices.append((t,x));t+=len(x)/S
 t+=dict(agenda=.61,answer=.75,reveal=.44,name=.87,desk=.6,inside=.55,jump=.85,punch=.74,expense=.8,profit=.95,field=.63,brick=.45,blaze=.7,rod=1.04,pause=.78,death=1.2,ledger=.87,end=.65,tag=.97,button=.96,call=2.3).get(k,.39)
D=int(np.ceil(t));N=D*S
Path('work/time.json').write_text(json.dumps([T,D]))
print(T,D)
v=np.zeros(N,'f');duck=np.ones(N,'f');m=np.zeros((N,2),'f');fx=m.copy()
for t,x in voices:
 i=round(t*S);j=i+len(x);v[i:j]=x
 duck[i:j]=.43
 for a,b,y,z in [(max(i-10560,0),i,1,.43),(j,min(N,j+19920),.43,1)]:
  duck[a:b]=np.minimum(duck[a:b],np.linspace(y,z,b-a))
def add(a,t,x,pan=0):
 i=round(t*S)
 if i<0 or i>=N:return
 x=x[:N-i]
 a[i:i+len(x),0]+=x*(1-pan)**.5
 a[i:i+len(x),1]+=x*(1+pan)**.5
rng=np.random.default_rng(42)
tau=np.pi*2
def note(t,n,d,g,kind='bell',pan=0):
 x=np.arange(int(d*S))/S;u=x/d;p=tau*440*2**((n-69)/12)*x
 e=np.minimum(1,x*150)*np.minimum(1,(d-x)*37)
 if kind=='bass':y=np.sin(p+.65*np.exp(-25*x)*np.sin(p))+.28*np.sin(2*p);e*=np.exp(-2*u)
 elif kind=='brass':
  y=sum(np.sin(j*p+.036*j*np.sin(30*x)+.13*j*np.exp(-60*x))/j**.85 for j in range(1,8))
  e*=np.minimum(1,x*33)*(.65+.45*np.exp(-10*x))
 elif kind=='keys':y=np.sin(p+1.5*np.exp(-10*x)*np.sin(2.004*p))+.19*np.sin(3.008*p);e*=np.exp(-4*u)
 elif kind=='strings':y=sum(np.sin(p*j*(1+b)+.05*j*np.sin(26*x))/j for b in (-.003,.003) for j in range(1,5));e*=np.minimum(1,6*x)*np.minimum(1,6*(d-x))
 else:y=np.sin(p)+.25*np.sin(3.98*p)*np.exp(-25*x);e*=np.exp(-5*u)
 add(m,t,y*e*g,pan)
def noise(t,d,g,f,pan=0,a=m):
 x=np.arange(int(d*S))/S
 y=sosfilt(butter(2,f,fs=S,btype='bandpass',output='sos'),rng.normal(size=len(x)))
 add(a,t,g*y*np.exp(-5*x/d),pan)
def hit(t,g=.16):
 x=np.arange(12000)/S;add(fx,t,g*np.sin(tau*(49*x+2.6*(1-np.exp(-66*x))))*np.exp(-18*x))
 noise(t,.145,g*1.1,[120,2700],0,fx);noise(t+.064,.11,g*.45,[800,6800],.25,fx)
def whoosh(t):
 x=np.arange(19200)/S
 y=sosfilt(butter(2,[280,4500],fs=S,btype='bandpass',output='sos'),rng.normal(size=len(x)))
 add(fx,t-.32,y*np.sin(np.pi*x/.4)**4*.048,-.32)
beat=60/132
chords=[(38,[53,57,60,64]),(43,[53,57,59,64]),(36,[52,55,59,62]),(45,[55,58,61,64]),(38,[53,57,60,64]),(43,[53,56,59,62]),(41,[52,55,57,60]),(40,[50,56,59,65])]
for anchor,stop,style in [('agenda','reveal',0),('name','profit',1),('field','rod',2),('ledger','tag',1),('call',None,3)]:
 s=T[anchor]-.15;end=T[stop]-.08 if stop else D-1.6
 for bar,t in enumerate(np.arange(s,end,beat*4)):
  root,ch=chords[bar%8];hero=style>=2 or T['jump']<t<T['expense']
  for j in range(4):
   a=t+j*beat
   if a>=end:break
   note(a,root+[0,7,12,7][j],.38,.074,'bass')
   if j%2==0:
    x=np.arange(9800)/S;add(m,a,.095*np.sin(tau*(54*x-2*np.exp(-42*x)))*np.exp(-20*x))
   else:noise(a,.2,.08,[400,5400],-.15)
   for h in [0,.62]:noise(a+h*beat,.135,.029,[6100,14100],.35)
   if hero:
    for n in ch:note(a,n-12,.22,.019,'brass',-.34)
    for n in ch[1:3]:note(a,n+12,.64,.011,'strings',.48)
   if j in [0,2,3]:
    for k,n in enumerate(ch):note(a+(.6 if j!=2 else 0)*beat+.006*k,n,.66,.033,'keys',-.33)
   if style and j in [0,1,3]:
    note(a+(j==1)*.62*beat,ch[[2,3,1,0][(bar+j)%4]]+12,.27 if j else .43,.033,'brass' if hero or bar%4==0 else 'bell',.25)
   if j==3 and bar%2:note(a+.62*beat,ch[2]+12,.22,.036,'bell',.46)
for j,n in enumerate([50,57,62,65,69,76]):note(D-1.8+j*.055,n,1.42,.045,'brass' if j<4 else 'bell',j*.18-.45)
for k in ['name','inside','path','jump','wings','chart','field','ledger','call']:
 whoosh(T[k]);hit(T[k])
for k,dt in [('answer',.4),('reveal',.55),('poem',4.35),('desk',3.3),('inside',3.52),('brain',4.14),('path',4.38),('punch',4.35),('expense',2.92),('profit',3.9),('brick',1.64),('blaze',1.6),('blaze',2.16),('death',1.2),('ledger',3.9),('button',2.16),('call',3.64)]: hit(T[k]+dt,.135)
# Two parts to the hand press: lever, then plate.
for k,dt in [('answer',.37),('poem',4.34),('desk',3.30),('inside',3.46),('brain',4.1),('punch',4.30),('expense',2.92),('profit',3.8),('rod',.35),('death',2.53),('ledger',3.74),('ledger',4.83),('button',1.92)]:
 at=T[k]+dt
 noise(at-.054,.074,.13,[700,4100],-.15,fx)
 hit(at+.092,.215)
 x=np.arange(6600)/S
 add(fx,at+.096,.115*(np.sin(tau*x*179)+.39*np.sin(tau*x*480))*np.exp(-36*x),.21)
for k,dt in [('inside',3.5),('profit',3.8),('death',.5),('button',1.7)]:whoosh(T[k]+dt)
for k,num,step in [('path',13,.12),('chart',41,.079),('brain',7,.132),('desk',6,.21)]:
 for j in range(num):
  at=T[k]+.2+j*step;noise(at,.05,.042,[820,4200],(-1)**j*.47,fx)
  note(at,55+j%14,.113,.013,'keys')
for i in range(3):noise(T['wings']+1+i*1.48,.65,.105,[330,5600],.5-i*.45,fx)
for i in range(2):note(T['rod']+2.12+i*.22,88-i*7,.49,.038)
for j in range(32):noise(T['call']-.68+rng.random()*2.53,.1,.047,[700,4400],rng.uniform(-.7,.7),fx)
for delay,g in [(.071,.115),(.138,.09),(.217,.074),(.332,.048)]:
 i=int(delay*S);m[i:]+=m[:-i,::-1]*g
wavfile.write('work/Office-Furniture.wav',S,(np.clip(m*2.35,-1,1)*32767).astype('int16'))
y=(v[:,None]+m*duck[:,None]*.91+fx)*1.38
y=.85*np.tanh(y/.85)
y[-S:]*=np.linspace(1,0,S)[:,None]
wavfile.write('work/mix.wav',S,(y*32767).astype('int16'))
