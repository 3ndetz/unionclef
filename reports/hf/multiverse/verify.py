"""Decode the delivered master, check the timeline and compare AAC against the mix."""
import numpy as np,av,sys,os,json,hashlib,ctypes
from pathlib import Path
from scipy.io import wavfile
from PIL import Image
from fractions import Fraction
if os.name=='nt':ctypes.windll.kernel32.SetPriorityClass(-1,0x4000)
proof='proof' in sys.argv
name='Field-Notes' if proof else 'Original-Branch'
duration=59 if proof else 77.4583333
path=Path('out/'+name+'.mp4')
frames=[.8,4,9,13,16.9,21.5,23.5,25.9,28.7,31.5,34,37,41,45,51,55,58] if proof else [.55,2.4,6.8,9.52,11.38,14,17.92,21,24,27.23,29.7,31.22,33.15,37.14,42,44.38,46.6,53.42,56.2,57.4,58.8,60.1,62.7,63.92,66.94,67.48,71.64,75.45]
R,ref=wavfile.read('work/'+('test' if proof else 'mix')+'.wav')
out=av.open('out/'+name+'-preview.mp4','w',options={'movflags':'+faststart'})
v=out.add_stream('libx264',rate=24);v.width=960;v.height=540;v.pix_fmt='yuv420p';v.thread_count=1
v.options={'crf':'21','preset':'veryfast','maxrate':'2080k','bufsize':'2200k'}
a=out.add_stream('aac',rate=48000);a.layout='stereo';a.bit_rate=160000
idx=0;last=-1;N=0;audio=[];grid=Image.new('RGB',(1408,198*((len(frames)+3)//4)))
with av.open(str(path)) as f:
 s=f.streams.video[0];s.thread_count=1
 assert s.width==1920 and s.height==1080
 rs=av.AudioResampler(format='fltp',layout='stereo',rate=48000)
 for frame in f.decode():
  if isinstance(frame,av.AudioFrame):
   for sample in rs.resample(frame):
    audio.append(sample.to_ndarray());out.mux(a.encode(sample))
  else:
   if last>=0:assert .04<frame.time-last<.043
   last=frame.time
   if idx<len(frames) and frame.time>=frames[idx]:
    pic=frame.reformat(width=352,height=198,format='rgb24').to_image()
    grid.paste(pic,(352*(idx%4),198*(idx//4)));idx+=1
   small=frame.reformat(width=960,height=540,format='yuv420p');small.pts=N;small.time_base=Fraction(1,24)
   out.mux(v.encode(small));N+=1
 out.mux(v.encode());out.mux(a.encode());out.close()
grid.save('work/'+name+'-check.jpg',quality=95)
audio=np.concatenate(audio,1).T
n=min(len(audio),len(ref))
corr=np.corrcoef(audio[:n:7,0],ref[:n:7,0])[0,1]
result=dict(frames=N,duration=last+1/24,audioSeconds=len(audio)/R,peakDB=float(20*np.log10(abs(audio).max())),rmsDB=float(20*np.log10(audio.std())),mixCorrelation=corr,checks=idx,sha256=hashlib.sha256(path.read_bytes()).hexdigest())
print(result)
Path('work/'+name+'-qc.json').write_text(json.dumps(result,indent=2))
assert idx==len(frames) and abs(last+1/24-len(audio)/R)<.07 and corr>.965 and N==round(duration*24) and result['peakDB']<0
