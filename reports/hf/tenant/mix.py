import numpy as np,av,glob,json,os
from pathlib import Path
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
  n=min(len(y),int(R*m));y[:n]*=np.linspace(0,1,n)[:,None]
 return x
def pos(t):return int(t*R)
lines=Path('script.txt').read_text(encoding='utf-8-sig').splitlines()
mix=np.zeros((105*R,2),'f')
def add(t,x):
 i=pos(t);mix[i:i+len(x)]+=x
t=.36
T=[]
for i,l in enumerate(lines):
 x=read(f'voice/{i}.wav')
 x=signal.sosfilt(signal.butter(2,85,'high',fs=R,output='sos'),x,axis=0).astype('f')
 idx=np.flatnonzero(abs(x[:,0])>.009)
 x=x[max(0,idx[0]-3500):idx[-1]+5300]
 x=env(level(x,-17),.006,.025)
 T.append(round(t,3));add(t,x);add(t+.064,x*.053)
 t+=len(x)/R+[.65,.5,.75,.45,.27,.25,.25,.48,1.8,.47,.42,.25,.35,.38,.7,.43,.65,.85,3.8][i]
T.append(round(t,3));print(T)
Path('work/time.json').write_text(json.dumps(T))
song=read(glob.glob('C:/Repos/pet/ace-lab/masters/51 -*')[0])
print('music',len(song)/R, [round(20*np.log10(1e-6+np.std(song[i:i+5*R]))) for i in range(0,len(song),5*R)])
def bed(a,b,start,vol,fade=.25):
 x=song[pos(start):pos(start)+pos(b-a)].copy()
 add(a,env(level(x,vol),.04,fade))
bed(.03,T[1]-.12,0,-29,.04)
bed(T[3]-.24,T[7],30,-27,.07)
bed(T[8]+.65,T[10]-.24,55,-26,.08)
bed(T[11]-.16,T[14]+2.25,74,-27,.09)
bed(T[15]+.4,T[17]-.22,14,-31,.2)
bed(T[18]+1.05,T[-1],60,-22,.8)
def fx(at,kind):
 u=np.arange(int(R*.8))/R
 noise=rng.normal(size=len(u))
 if kind=='hit':s=np.sin(6.283*(46*u-3*np.exp(-42*u)))*np.exp(-8*u)+.33*noise*np.exp(-55*u)
 if kind=='ding':s=(np.sin(6.283*880*u)+.34*np.sin(6.283*1762*u))*np.exp(-5*u)
 if kind=='paper':s=noise*np.exp(-((u-.083)/.052)**2)*.22
 if kind=='flame':s=signal.sosfilt(signal.butter(2,650,fs=R,output='sos'),noise)*np.sin(u*3.92)
 add(at,np.stack([s,s],1)*(.35 if kind=='hit' else .115))
for i in [1,3,7,9,15,17,18]:fx(T[i]-.07,'hit')
for i in [1,2,4,10,16]:fx(T[i]-.2,'paper')
for i in [5,13,18]:fx(T[i]+.13,'ding')
for i in [7,11,12,17]:fx(T[i]+.23,'flame')
mix=mix[:pos(T[-1])]
mix=.87*np.tanh(mix*1.35)
wavfile.write('work/mix.wav',R,(mix*32767).astype('int16'))
print('mix RMS',20*np.log10(np.std(mix)))
