from pathlib import Path
import sys,subprocess,re
sys.path.insert(0,'../../pitch')
import tts
for n in sys.argv[1:]:
 p=Path('work/test-'+n+'.wav')
 if not p.exists():
  file='work/'+n+('.flac' if n in ['factory','orbit'] else '.wav')
  subprocess.run(['ffmpeg','-v','error','-y','-threads','1','-i',file,'-ac','1','-ar','24000',str(p)],check=True)
 try:
  s=tts.stt(p)
  Path('work/'+n+'.asr').write_text(s,encoding='utf8')
  print(n,len(s),s[:850],flush=True)
 except Exception as e:print(n,type(e).__name__,getattr(e,'code',None))
