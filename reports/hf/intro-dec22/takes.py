from pathlib import Path
import sys,base64,json,re
sys.path.insert(0,'../../pitch')
import tts
P=Path('voice');P.mkdir(exist_ok=True)
lines=json.loads(Path("lines.json").read_text(encoding="utf8"))
if __name__=='__main__':
 for n in sys.argv[1:] or lines:
  k=n.split('-')[0];line=lines[k]
  f=P/(n+'.wav')
  try:
   if not f.exists():
    ref='data:audio/wav;base64,'+base64.b64encode(Path(tts.REF).read_bytes()).decode()
    data=tts.post('/tts',dict(text=line,ref_audio=ref,ref_text=tts.REF_TEXT,seed=25131+list(lines).index(k)+int(n.split('-')[-1] if '-' in n else 0)*191,temperature=.86,top_p=.94))
    f.write_bytes(base64.b64decode(data['audio'].split('base64,')[-1]))
   print(n, f.stat().st_size,flush=True)
  except Exception as e:print(n,type(e).__name__,getattr(e,'code',None),flush=True)
