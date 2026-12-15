import av,json,sys,ctypes,os
from pathlib import Path
import numpy as np
from PIL import Image
from scipy.io import wavfile
if os.name=='nt':ctypes.windll.kernel32.SetPriorityClass(-1,0x4000)
p=Path('out/Unionclef-The-Lease.mp4')
preview='preview' in sys.argv
C=json.loads(Path('captions.json').read_text())
times=sorted([(a+b)/2 for a,b,s in C]+[3.2,8.75,13.4,21.5,23.44,30,38.44,49.94,51.9,53.8,58.4,65,68.6,70.9,72.5,75.2])
with av.open(str(p)) as c:
 s=c.streams.video[0];s.thread_count=1
 idx=0;last=-1;N=0;audio=[]
 if preview:
  o=av.open('out/Lease-preview.mp4','w',options={'movflags':'+faststart'})
  v=o.add_stream('libx264',rate=24);v.width=960;v.height=540;v.pix_fmt='yuv420p';v.thread_count=1
  v.options={'crf':'23','preset':'veryfast','maxrate':'1950k','bufsize':'2200k'}
  a=o.add_stream('aac',rate=48000);a.layout='stereo';a.bit_rate=128000
 for f in c.decode():
  if isinstance(f,av.AudioFrame):
   audio.append(f.to_ndarray())
   if preview:o.mux(a.encode(f))
  else:
   assert f.time>last and f.time-last<.043 if last>=0 else f.time==0
   last=f.time;N+=1
   if idx<len(times) and f.time>=times[idx]:
    if idx%18==0:grid=Image.new('RGB',(1260,6*237))
    pic=f.reformat(width=420,height=236,format='rgb24').to_image()
    grid.paste(pic,(420*(idx%3),237*(idx%18//3)))
    if idx%18==17 or idx==len(times)-1:grid.save(f'work/q{idx//18}.jpg',quality=94)
    idx+=1
   if preview:
    small=f.reformat(width=960,height=540,format='yuv420p');small.pts=N-1;small.time_base=v.codec_context.time_base or __import__('fractions').Fraction(1,24)
    o.mux(v.encode(small))
 if preview:o.mux(v.encode());o.mux(a.encode());o.close()
 audio=np.concatenate(audio,1).T
 R,ref=wavfile.read('work/mix.wav')
 n=min(len(audio),len(ref))
 corr=np.corrcoef(audio[:n:7,0],ref[:n:7,0])[0,1]
 print('frames',N,'duration',last+1/24,'audio',len(audio)/R,'peak dB',20*np.log10(abs(audio).max()),'RMS dB',20*np.log10(audio.std()),'master correlation',corr,'checks',idx)
 assert idx==len(times) and abs(last+1/24-len(audio)/R)<.06 and corr>.97 and N==1839
