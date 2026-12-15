"""Decode the delivered master, check the timeline and compare AAC against the mix."""
import numpy as np,av,sys,os,json,hashlib,ctypes
from pathlib import Path
from scipy.io import wavfile
from PIL import Image
from fractions import Fraction
if os.name=='nt':ctypes.windll.kernel32.SetPriorityClass(-1,0x4000)
name='Disassembly'
duration=4459/60
path=Path('out/'+name+'.mp4')
frames=[.5,2.1,5,8,11.9,13.3,14.89,18.3,20.52,22,24,25.9,27.1,28.5,31.1,33.6,35.6,39.3,43,46.6,48,51.7,54.44,56.9,58.4,61,63.7,65,67.1,69.3,71,74.1]
R,ref=wavfile.read('work/'+'mix'+'.wav')
out=av.open('out/'+name+'-preview.mp4','w',options={'movflags':'+faststart'})
v=out.add_stream('libx264',rate=60);v.width=960;v.height=540;v.pix_fmt='yuv420p';v.thread_count=1
v.options={'crf':'21','preset':'veryfast','maxrate':'2080k','bufsize':'2200k'}
a=out.add_stream('aac',rate=48000);a.layout='stereo';a.bit_rate=160000
dup=0;longest=0;prev=None;idx=0;last=-1;N=0;audio=[];grid=Image.new('RGB',(1408,198*((len(frames)+3)//4)))
with av.open(str(path)) as f:
 s=f.streams.video[0];s.thread_count=1
 assert s.width==1920 and s.height==1080
 rs=av.AudioResampler(format='fltp',layout='stereo',rate=48000)
 for frame in f.decode():
  if isinstance(frame,av.AudioFrame):
   for sample in rs.resample(frame):
    audio.append(sample.to_ndarray());out.mux(a.encode(sample))
  else:
   if last>=0:assert .01665<frame.time-last<.01669
   last=frame.time
   if idx<len(frames) and frame.time>=frames[idx]:
    pic=frame.reformat(width=352,height=198,format='rgb24').to_image()
    grid.paste(pic,(352*(idx%4),198*(idx//4)));idx+=1
   small=frame.reformat(width=960,height=540,format='yuv420p');small.pts=N;small.time_base=Fraction(1,60)
   signature=hashlib.blake2b(memoryview(small.planes[0]),digest_size=8).digest()
   dup=dup+1 if signature==prev else 0
   longest=max(longest,dup);prev=signature
   out.mux(v.encode(small));N+=1
 out.mux(v.encode());out.mux(a.encode());out.close()
grid.save('work/'+name+'-check.jpg',quality=95)
audio=np.concatenate(audio,1).T
n=min(len(audio),len(ref))
corr=np.corrcoef(audio[:n:7,0],ref[:n:7,0])[0,1]
result=dict(longestDuplicateRun=longest,frames=N,duration=last+1/60,audioSeconds=len(audio)/R,peakDB=float(20*np.log10(abs(audio).max())),rmsDB=float(20*np.log10(audio.std())),mixCorrelation=corr,checks=idx,sha256=hashlib.sha256(path.read_bytes()).hexdigest())
print(result)
Path('work/'+name+'-qc.json').write_text(json.dumps(result,indent=2))
assert longest<8 and idx==len(frames) and abs(last+1/60-len(audio)/R)<.07 and corr>.965 and N==round(duration*60) and result['peakDB']<0
