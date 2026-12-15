from pathlib import Path
import json
duration=json.loads(Path('work/cut.json').read_text())['out']

import shutil
p=Path('promo')
p.mkdir(exist_ok=True)
Path('out').mkdir(exist_ok=True)
fonts={'Mono':'IBMPlexMono-Bold','Tall':'BebasNeue-Regular','Serif':'DMSerifDisplay-Italic'}
for src,dst in [('../../pitch/hf/assets/'+f,f) for f in ['board.jpg','lab.jpg','grain.png']]+[('../multiverse/work/node_modules/gsap/dist/gsap.min.js','gsap.min.js'),('work/accounts.mp4','accounts.mp4'),('work/plate.mp4','plate.mp4'),('work/mix.wav','score.wav')]+[('../../pitch/hf/assets/'+v+'.ttf',k+'.ttf') for k,v in fonts.items()]:
 if not (p/dst).exists() or Path(src).stat().st_mtime>(p/dst).stat().st_mtime:shutil.copy2(src,p/dst)
html='<!doctype html>\n<html lang="en"><head><meta charset="utf-8"><title>3ndetz Labs / The Brochure</title>\n<style>@font-face{font-family:Mono;src:url(\'Mono.ttf\')}@font-face{font-family:Tall;src:url(\'Tall.ttf\')}@font-face{font-family:Serif;src:url(\'Serif.ttf\')}*{margin:0}body{background:#0b1922}#film,video,canvas{position:absolute;inset:0;width:1920px;height:1080px;overflow:hidden}canvas{z-index:3}</style>\n<script src="gsap.min.js"></script></head><body>\n<div id="film" data-composition-id="film" data-start="0" data-duration="DURATION" data-width="1920" data-height="1080">\n<video id="plate" class="clip" data-start="0" data-duration="DURATION" data-track-index="0" muted playsinline preload="auto" src="plate.mp4"></video>\n<audio id="score" class="clip" data-start="0" data-duration="DURATION" data-track-index="1" data-volume="1" src="score.wav"></audio>\n<canvas id="art" width="1920" height="1080"></canvas></div>\n'.replace('DURATION',str(duration))
T=json.loads(Path('work/cut.json').read_text())
ledger=f'<video id="accounts" class="clip" data-start="{T["numbers"]}" data-duration="{T["walk"]-T["numbers"]}" data-track-index="2" muted playsinline preload="auto" style="opacity:0" src="accounts.mp4"></video>'
html=html.replace('<canvas id="art"',ledger+'<canvas id="art"')
html+='<script>const lengthSec='+str(duration)+',T='+Path('work/cut.json').read_text()+',stats='+Path('../../pitch/data.json').read_text()+';</script>'
html+='<script>'+Path('motion.js').read_text(encoding='utf-8-sig')+'</script></body></html>'
(p/'index.html').write_text(html,encoding='utf8')
