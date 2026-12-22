from pathlib import Path
import json,subprocess as sp,hashlib,ctypes
from scipy.io import wavfile
import numpy as np
from scipy.signal import correlate
ctypes.windll.kernel32.SetPriorityClass(-1,0x4000)
p=Path('out/UnionclefIntro.mp4')
T,D=json.loads(Path('work/time.json').read_text())
def ff(*args):
 sp.run(['ffmpeg','-nostdin','-v','error','-xerror','-threads','2','-i',str(p),*args],check=True,creationflags=sp.CREATE_NO_WINDOW)
data=json.loads(sp.check_output(['ffprobe','-v','error','-show_entries','stream=codec_name,avg_frame_rate,duration,nb_frames,width,height','-of','json',str(p)],creationflags=sp.CREATE_NO_WINDOW))
v,a=data['streams']
assert v['width']==1920 and v['height']==1080 and v['avg_frame_rate']=='60/1' and int(v['nb_frames'])==D*60 and abs(float(a['duration'])-D)<.041
ff('-map','0:v','-f','null','-','-map','0:a','-ac','2','-ar','48000','-c:a','pcm_f32le','-y','work/qc.wav')
_,s=wavfile.read('work/qc.wav');_,ref=wavfile.read('work/mix.wav')
lags=[]
for t in range(1,D-1,4):
 q=t*48000
 x=correlate(s[q-4800:q+52800,0],ref[q:q+48000,0].astype('f'),mode='valid')
 lags.append(int(x.argmax())-4800)
result=dict(sha256=hashlib.sha256(p.read_bytes()).hexdigest(),frames=int(v['nb_frames']),duration=D,peakDB=float(20*np.log10(abs(s).max())),rmsDB=float(10*np.log10(np.mean(s*s))),minLag=min(lags),maxLag=max(lags))
print(result)
assert result['peakDB']<0 and -26<result['rmsDB']<-9 and max(map(abs,lags))<2100
Path('work/qc.json').write_text(json.dumps(result,indent=2))
