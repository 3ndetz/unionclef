from pathlib import Path
import numpy as np,av,json,math
from scipy import signal
from scipy.io import wavfile
R=48000
rng=np.random.default_rng(358)
def read(file):
 with av.open(str(file)) as c:
  rs=av.AudioResampler(format='fltp',layout='stereo',rate=R)
  return np.concatenate([a.to_ndarray() for f in c.decode(audio=0) for a in rs.resample(f)],1).T
def level(x,d):
 return x*10**(d/20)/max(.0001,np.sqrt(np.mean(x*x)))
def env(x,up=.015,down=.04):
 for m,y in [(up,x),(down,x[::-1])]:
  n=min(len(y),max(1,int(R*m)));y[:n]*=np.linspace(0,1,n)[:,None]
 return x
def pos(t):return int(t*R)
if __name__=='__main__':
 lines=Path('script.txt').read_text(encoding='utf-8-sig').splitlines()
 mix=np.zeros((110*R,2),'f')
 gain=np.ones(len(mix),'f')
 def add(t,x):
  i=pos(t);mix[i:i+len(x)]+=x
 t=.72
 T=[];D=[]
 for i,l in enumerate(lines):
  x=read(f'voice/{i}.wav')
  x=signal.sosfilt(signal.butter(2,95,'high',fs=R,output='sos'),x,axis=0).astype('f')
  idx=np.flatnonzero(abs(x[:,0])>.009)
  x=x[max(0,idx[0]-3100):idx[-1]+5200]
  x=env(level(x,-16.2),.006,.025)
  T.append(round(t,3));D.append(round(len(x)/R,3));add(t,x)
  for j in range(4):add(t+.041+j*.039,x*(.065*.61**j)*np.array([.56,1])[::(-1)**j])
  g=pos(t);h=g+len(x);gain[g:h]=.34
  gain[g-pos(.16):g]=np.minimum(gain[g-pos(.16):g],np.linspace(1,.34,pos(.16)))
  gain[h:h+pos(.38)]=np.minimum(gain[h:h+pos(.38)],np.linspace(.34,1,pos(.38)))
  t+=len(x)/R+[.31,.26,.7,.54,.31,.38,.35,.28,.46,.58,.23,.69,.22,.35,.72,.69,.47,.68,.44,3.54][i]
 T.append(round(t,3));print(T)
 Path('work/time.json').write_text(json.dumps(T));Path('work/duration.json').write_text(json.dumps(D))
 song=read('work/score.flac')
 song=signal.sosfilt(signal.butter(1,[500,4600],btype='bandstop',fs=R,output='sos'),song,axis=0)*.39+.61*song
 print('music',len(song)/R,[round(20*np.log10(1e-6+np.std(song[i:i+5*R]))) for i in range(0,len(song),5*R)])
 def bed(a,b,start,vol,fade=.25):
  x=song[pos(start):pos(start)+pos(b-a)].copy()
  add(a,env(level(x,vol),.04,fade)*gain[pos(a):pos(a)+len(x),None])
 bed(.03,T[15]-.33,0,-18,.13)
 bed(T[16]-.36,T[-1],len(song)/R-(T[-1]-T[16]+.38),-16,.42)
 def fx(at,kind='hit',pitch=1,vol=1,pan=0):
  u=np.arange(int(R*.96))/R
  noise=rng.normal(size=len(u));w=u*6.283*pitch
  if kind=='hit':s=np.sin(6.283*(46*u-3*np.exp(-42*u)))*np.exp(-8*u)+.33*noise*np.exp(-55*u)
  if kind=='ding':s=(np.sin(w*880)+.34*np.sin(w*1762))*np.exp(-5*u)
  if kind=='click':s=(noise*.54+np.sin(w*654))*np.exp(-86*u)+np.sin(w*191)*np.exp(-34*u)
  if kind=='servo':s=(np.sin(w*(205+410*u))+np.sin(w*(510+610*u)))*np.exp(-((u-.152)/.103)**2)*.34
  if kind=='air':s=signal.sosfilt(signal.butter(2,1100,fs=R,output='sos'),noise)*np.exp(-((u-.38)/.18)**2)*2.1
  if kind=='fire':s=signal.sosfilt(signal.butter(2,650,fs=R,output='sos'),noise)*np.sin(u*3.23)
  add(at,env(np.stack([s*(1-pan),s*(1+pan)],1),.002,.08)*(.31 if kind=='hit' else .103)*vol)
 for i in [0,2,3,4,6,8,11,12,16,17,19]:fx(T[i]-.07)
 for i in [1,2,3,4,6,7,8,10,12,14,16,17,18,19]:fx(T[i]-.44,'air')
 for j,f in enumerate([.5,.75,1,1.25]):fx(.07+.139*j,'ding',f,.6)
 for i in [4,5,6,16]:
  fx(T[i]+.18,'servo');fx(T[i]+.55,'click')
 for i in range(12):fx(T[7]+i*.18,'click',.62+i*.08,.43,(i-6)*.11)
 for i in range(5):fx(T[9]+i*.29,'ding',.33+.13*i,.44)
 for i in range(3):fx(T[16]+1.8+i*1.04,'fire',1,1.25)
 fx(T[10]+2.5,'fire');fx(T[11],'ding',1,.84);fx(T[15]+.04,'ding',1.45,.7)
 for j,f in enumerate([.5,.75,1,1.25]):fx(T[-1]-2.94+.155*j,'ding',f,.86)
 mix=mix[:pos(T[-1])];mix=.87*np.tanh(mix*1.26)
 wavfile.write('work/mix.wav',R,(mix*32767).astype('int16'))
 print('mix RMS',20*np.log10(np.std(mix)))
