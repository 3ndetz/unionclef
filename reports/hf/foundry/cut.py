from pathlib import Path
import numpy as np,av,sys,json
from scipy import signal
from scipy.io import wavfile
sys.path.insert(0,'../multiverse')
from sound import read,env,level,R,pos
P=Path('work')
rng=np.random.default_rng(8643)
# Punchline positions follow the recorded takes, including the dead air before the reply.
edit=[
 ('lab','0',.095),('world','1',.055),('him','2',.22),
 ('poem','l03',.18),('body','l04',.07),('union','union-2',.07),
 ('apart','apart',.49),('brains','5',.065),('core','6',.08),
 ('engine','7',.18),('gap','gap',.09),('physics','9',.14),
 ('branch','10',.17),('hired','promotion',.2),('test','l06',.24),
 ('chart','l11',.09),('numbers','l12',.22),
 ('walk','walk',.085),('wings','wings',.11),('fly','flight',.08),('land','arrival',.34),
 ('poem2','18',.08),('send','19',.22),('paper','wood-2',.11),('punch','contract-2',.31),('logo','last',1.45)]
def build():
 t=.38;T={};v=np.zeros((140*R,2),'f');gain=np.ones(len(v),'f')
 for key,name,rest in edit:
  old=name[0]=='l' and name[1:].isdigit()
  x=read(Path('../../pitch/voice/pick' if old else '../multiverse/voice' if name.isdigit() else '../ink/voice')/(name+'.wav'))
  if name=='l06':
   take=read('voice/rack-4.wav')
   take=take[:np.flatnonzero(abs(take[:,0])>.009)[-1]+1900]
   x=np.vstack([level(take,-17),level(x[pos(2.26):],-17)])
  if name=='l03':x=x[pos(1.16):]
  if name=='l04':x=x[:pos(1.22)]
  k=np.flatnonzero(abs(x[:,0])>.009)
  x=x[max(0,k[0]-2200):k[-1]+3000]
  # Retain short explosive breaths and the original pace of the pitch.
  if key in ['gap','fly','core','brains','chart','numbers','poem2']:
   x=signal.resample_poly(x,100,104,axis=0)
  x=signal.sosfilt(signal.butter(2,89,'high',fs=R,output='sos'),x,axis=0).astype('f')
  x=.78*x+.31*signal.sosfilt(signal.butter(1,[650,3950],fs=R,btype='bandpass',output='sos'),x,axis=0)
  x=level(x,-17.8 if key=='void' else -14.9 if key in ['apart','wings','punch','him'] else -16.3)
  x=env(x,.005,.021)
  T[key]=round(t,4);j=pos(t);end=j+len(x)
  v[j:end]+=x;v[j+2160:end+2160]+=x*.055;v[j+3472:end+3472]+=x*.032
  if key=='apart' or key=='wings':
   for delta in [.103,.195]:v[j+pos(delta):end+pos(delta)]+=x*(.065 if delta>.16 else .13)
  gain[j:end]= .60;d=pos(.13);gain[j-d:j]=np.minimum(gain[j-d:j],np.linspace(1,.60,d));gain[end:end+d]=np.minimum(gain[end:end+d],np.linspace(.60,1,d))
  t+=len(x)/R+rest
 T['out']=round(t*60)/60;P.joinpath('cut.json').write_text(json.dumps(T,indent=2))
 print(' '.join(f'{k}={v:.2f}' for k,v in T.items()))
 np.save(P/'dialog.npy',v[:pos(T['out'])]);np.save(P/'gain.npy',gain[:pos(T['out'])])
if __name__=='__main__':build()
