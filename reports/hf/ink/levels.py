import sys
from pathlib import Path
import numpy as np
from scipy.io import wavfile
from scipy.signal import find_peaks
def stats(p):
 r,x=wavfile.read(p);x=x.astype('f')
 if x.ndim==2:x=x.mean(1)
 x/=np.max(abs(x))
 f=[]
 for i in range(0,len(x)-r//24,r//100):
  a=x[i:i+r//24]
  if a.std()<.04:continue
  ac=np.correlate(a,a,'full')[len(a)-1:]
  lo=r//339;hi=r//68
  peak=np.argmax(ac[lo:hi])+lo
  if ac[peak]>.42*ac[0]:f.append(r/peak)
 print(p.stem,round(len(x)/r,2),*(np.percentile(f,[12,50,91]).round().astype(int) if f else []))
if __name__=='__main__':
 for p in sorted(Path('voice').glob('*.wav')):stats(p)
 for i in (3,4,6):stats(Path(f'../../pitch/voice/pick/l0{i}.wav'))
