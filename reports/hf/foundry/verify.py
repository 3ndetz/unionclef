"""Decode the delivered master, check the timeline and compare AAC against the mix."""
import numpy as np,av,sys,os,json,hashlib,ctypes
from pathlib import Path
from scipy.io import wavfile
from PIL import Image
from fractions import Fraction
if os.name=='nt':ctypes.windll.kernel32.SetPriorityClass(-1,0x4000)
name='The-Brochure'
duration=json.loads(Path('work/cut.json').read_text())['out']
path=Path('out/'+name+'.mp4')
frames=[.55,2.4,5.6,8.35,12.2,14.95,18.43,20.55,22,24,25,27.8,30.23,32.95,33.78,36.57,39.6,42.68,47.02,49.7,53.42,57.94,62.12,65.6,67.72,70.2,72.7,75.61,78.83,80.8,82.71,85,87.79,90.13,94.5,97.18,98.77,101.7,102.4,102.5]
R,ref=wavfile.read('work/'+'mix'+'.wav')
out=av.open('out/'+name+'-preview.mp4','w',options={'movflags':'+faststart'})
v=out.add_stream('libx264',rate=60);v.width=960;v.height=540;v.pix_fmt='yuv420p';v.thread_count=1
v.options={'crf':'21','preset':'veryfast','maxrate':'1540k','bufsize':'1700k'}
a=out.add_stream('aac',rate=48000);a.layout='stereo';a.bit_rate=160000
T=json.loads(Path('work/cut.json').read_text())
# The projector holds the logo and the chart deliberately pauses before the July reveal.
# Check the moving shots separately and measure near-still intervals on the image itself.
dup=0;longest=0;prev=None;holds=[];motionDup=0;longestMotion=0;dark=[];lastLuma=None;delta=[]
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
   if last>=0:assert .01665<frame.time-last<.01669
   last=frame.time
   if idx<len(frames) and frame.time>=frames[idx]:
    pic=frame.reformat(width=352,height=198,format='rgb24').to_image()
    grid.paste(pic,(352*(idx%4),198*(idx//4)));idx+=1
   small=frame.reformat(width=960,height=540,format='yuv420p');small.pts=N;small.time_base=Fraction(1,60)
   plane=small.planes[0]
   luma=np.frombuffer(plane,dtype='uint8').reshape(-1,plane.line_size)[:540,:960]
   signature=hashlib.blake2b(luma.tobytes(),digest_size=8).digest()
   motionDup=motionDup+1 if signature==prev and (T['world']<last<T['chart'] or T['numbers']<last) else 0
   longestMotion=max(longestMotion,motionDup)
   low=luma[::5,::5].astype('int16')
   if low.mean()<25:dark.append(round(last,3))
   if lastLuma is not None:delta.append(abs(low-lastLuma).mean())
   lastLuma=low
   if signature!=prev and dup>=5:holds.append([round(last-(dup+1)/60,2),round(last,2)])
   dup=dup+1 if signature==prev else 0
   longest=max(longest,dup);prev=signature
   out.mux(v.encode(small));N+=1
 out.mux(v.encode());out.mux(a.encode());out.close()
grid.save('work/'+name+'-check.jpg',quality=95)
audio=np.concatenate(audio,1).T
n=min(len(audio),len(ref))
corr=np.corrcoef(audio[:n:7,0],ref[:n:7,0])[0,1]
slow=np.flatnonzero(np.asarray(delta)<.11)
near=[[round(int(g[0])/60,2),round(int(g[-1])/60,2)] for g in np.split(slow,np.flatnonzero(np.diff(slow)>1)+1) if len(g)>=14]
result=dict(movingDuplicates=longestMotion,holds=holds,nearStatic=near,dark=len(dark),longestDuplicateRun=longest,frames=N,duration=last+1/60,audioSeconds=len(audio)/R,peakDB=float(20*np.log10(abs(audio).max())),rmsDB=float(20*np.log10(audio.std())),mixCorrelation=corr,checks=idx,sha256=hashlib.sha256(path.read_bytes()).hexdigest())
print(result)
Path('work/'+name+'-qc.json').write_text(json.dumps(result,indent=2))
assert longestMotion<8 and idx==len(frames) and abs(last+1/60-len(audio)/R)<.07 and corr>.965 and N==round(duration*60) and result['peakDB']<0
