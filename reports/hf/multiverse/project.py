from pathlib import Path
import shutil,json,sys
from scipy.io import wavfile
import numpy as np
from sound import read,env,level,R
def generate(report):
 p=Path('proof' if report else 'promo')
 p.mkdir(exist_ok=True)
 d=59 if report else 77.458333
 if report:
  music=read('work/score.flac')
  bed=env(level(music[12*R:71*R].copy(),-18.5),.18,.74)
  wavfile.write('work/test.wav',R,(np.tanh(bed)*31000).astype('int16'))
 for src,dst in [('work/meal.jpg','meal.jpg'),('work/node_modules/gsap/dist/gsap.min.js','gsap.min.js'),('../../pitch/hf/assets/Inter.ttf','Inter.ttf'),('../../pitch/hf/assets/IBMPlexMono-Bold.ttf','Mono.ttf'),('work/'+('evidence2' if report else 'picture')+'.mp4','plate.mp4'),('work/'+('test' if report else 'mix')+'.wav','score.wav')]:
  if Path(src).exists() and (not (p/dst).exists() or Path(src).stat().st_mtime>(p/dst).stat().st_mtime):shutil.copy2(src,p/dst)
 (p/'index.html').write_text(f"""<!doctype html>
<html lang="en"><head><meta charset="utf-8"><title>3ndetz Labs / {'Field notes' if report else 'The original branch'}</title>
<style>@font-face{{font-family:Inter;src:url('Inter.ttf')}}@font-face{{font-family:Mono;src:url('Mono.ttf')}}*{{margin:0}}body{{background:#0b1922}}#film,video,canvas{{position:absolute;inset:0;width:1920px;height:1080px;overflow:hidden}}canvas{{z-index:3}}</style>
<script src="gsap.min.js"></script></head><body>
<div id="film" data-composition-id="film" data-start="0" data-duration="{d}" data-width="1920" data-height="1080">
<video id="plate" class="clip" data-start="0" data-duration="{d}" data-track-index="0" muted playsinline preload="auto" src="plate.mp4"></video>
<audio id="score" class="clip" data-start="0" data-duration="{d}" data-track-index="1" data-volume="1" src="score.wav"></audio>
<canvas id="art" width="1920" height="1080"></canvas></div>
<script>const report={str(report).lower()},lengthSec={d},T={Path('work/time.json').read_text()};</script>
<script>{Path('motion.js').read_text(encoding='utf-8-sig')}</script></body></html>""",encoding='utf8')
if __name__=='__main__':
 generate(False);generate(True)
