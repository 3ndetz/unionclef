from pathlib import Path
import sys,json,shutil
sys.path.insert(0,'../../pitch')
import tts
p=Path('voice')
p.mkdir(exist_ok=True)
if not (p/'0.wav').exists() and Path('work/a.wav').exists():shutil.copy('work/a.wav',p/'0.wav')
for i,line in enumerate(Path('script.txt').read_text(encoding='utf-8-sig').splitlines()):
 f=p/f'{i}.wav'
 try:
  if not f.exists():tts.tts(line,f)
  if not f.with_suffix('.txt').exists():f.with_suffix('.txt').write_text(tts.stt(f),encoding='utf8')
  print(i,f.with_suffix('.txt').read_text(encoding='utf8'),flush=True)
 except Exception as e: print(i,type(e).__name__,flush=True)
