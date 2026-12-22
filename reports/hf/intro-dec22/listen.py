from pathlib import Path
import json,wave,subprocess as sp,sys
v=Path('voice')
names=sys.argv[2:] or list(json.loads(Path('lines.json').read_text()))+sorted(f.stem for f in v.glob('*-*.wav'))
p=Path('work/'+sys.argv[1])
t=0
with wave.open(str(p)+'.wav','wb') as o:
 for n in names:
  with wave.open(str(v/(n+'.wav'))) as a:
   if not t:o.setparams(a.getparams())
   assert o.getframerate()==a.getframerate()
   print(n,round(t,2),round(a.getnframes()/a.getframerate(),2))
   o.writeframes(a.readframes(a.getnframes())+bytes(round(a.getframerate()*.32)*a.getsampwidth()*a.getnchannels()))
   t+=a.getnframes()/a.getframerate()+.32
sp.run(['ffmpeg','-loglevel','error','-y','-f','lavfi','-i','color=s=128x72:r=1','-i',str(p)+'.wav','-threads','1','-shortest',str(p)+'.mp4'],creationflags=sp.CREATE_NO_WINDOW,check=True)
