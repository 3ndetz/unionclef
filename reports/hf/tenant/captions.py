import sys,json,re,base64,io,wave
from pathlib import Path
sys.path.insert(0,'../../pitch')
import tts
def align(i):
 path=Path(f'work/{i}.json')
 if not path.exists():
  with wave.open(f'voice/{i}.wav') as f:
   p=f.getparams();data=f.readframes(p.nframes)
  out=io.BytesIO()
  with wave.open(out,'wb') as f:
   f.setparams(p);f.writeframes(bytes(int(p.framerate*.8)*p.nchannels*p.sampwidth)+data)
  r=tts.post('/stt',{'audio':'data:audio/wav;base64,'+base64.b64encode(out.getvalue()).decode(),'num_speakers':1})
  items=[(w['text'],round(w['offset_ms']/1000-.8,3)) for e in r['events'] if e['event']=='final' for w in e.get('words',[])]
  path.write_text(json.dumps(items))
 return json.loads(path.read_text())
T=json.loads(Path('work/time.json').read_text())
caps=[]
for i,l in enumerate(Path('script.txt').read_text().splitlines()):
 words=[w for w in align(i) if w[0].isalnum() or len(w[0])>1];parts=l.replace('Union Clef','Unionclef').replace('forty three','forty-three').split()
 print(i,' '.join(w[0] for w in words),flush=True)
 start=T[i]
 for j in range(len(parts)):
  if j==0:k=0
  if j+1==len(parts) or (len(parts)-j>3 and ((j+1 in {4:[2,8],12:[6],3:[6],11:[3,6,12]}.get(i,[])) or (i not in (4,12,3,11) and (len(' '.join(parts[k:j+1]))>=42 or (j-k>=2 and parts[j][-1] in '.,!?'))))):
   idx=round((j+1)*len(words)/len(parts))
   end=T[i+1]-.1 if j+1==len(parts) else T[i]+max(0,words[idx][1] if words else (T[i+1]-T[i])*(j+1)/len(parts))
   if i==18 and j+1==len(parts):end=T[i]+3.62
   caps.append([start,end,' '.join(parts[k:j+1])]);k=j+1;start=end
Path('captions.json').write_text(json.dumps(caps,indent=1))
