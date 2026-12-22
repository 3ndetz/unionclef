"""One worker. Use only with a confirmed Filmsmith reservation."""
from pathlib import Path
import shutil,json,sys,ctypes,os
from playwright.sync_api import sync_playwright
from PIL import Image
ctypes.windll.kernel32.SetPriorityClass(-1,0x4000)
ctypes.windll.kernel32.SetProcessAffinityMask(-1,0x300)
p=Path('promo');p.mkdir(exist_ok=True)
Path('out').mkdir(exist_ok=True)
T,D=json.loads(Path('work/time.json').read_text())
for f in ['../field02/work/node_modules/mediabunny/dist/bundles/mediabunny.mjs','../multiverse/work/node_modules/gsap/dist/gsap.min.js','export.js','film.js']:shutil.copy2(f,p/Path(f).name)
css=''
for k,v in {'Mono':'IBMPlexMono-Bold','Tall':'BebasNeue-Regular','Italic':'DMSerifDisplay-Italic','Book':'DMSerifDisplay-Regular','Sans':'Inter'}.items():
 shutil.copy2('../../pitch/hf/assets/'+v+'.ttf',p/(k+'.ttf'))
 css+=f'@font-face{{font-family:{k};src:url({k}.ttf)}}'
data=[T,D,json.loads(Path('weeks.json').read_text()),json.loads(Path('captions.json').read_text())]
(p/'index.html').write_text(f'''<!doctype html><meta charset=utf-8><title>Office Furniture • Unionclef</title><style>body{{margin:0;background:#102328}}canvas{{display:block;width:100vw}}{css}</style><div data-composition-id="film" data-width="1920" data-height="1080" data-duration="{D}" data-start="0"><canvas width="1920" height="1080"></canvas></div><input hidden type=file multiple id=local><script src="gsap.min.js"></script><script>const [T,D,weeks,caps]={json.dumps(data)}</script><script src="film.js"></script><script type=module src="export.js"></script>''',encoding='utf8')
src=Path('../../../deploy/runner/artifacts/survival-20261215')
files=[src/(n+'.mp4') for n in ('gravelA-play','elytra-goto','reserveB-play')]+[Path('../../pitch/work/gamer_pitch.mp4'),Path('work/mix.wav')]
with sync_playwright() as pw:
 br=pw.chromium.launch(executable_path='C:/Program Files/Google/Chrome/Application/chrome.exe',headless=True,args=['--disable-gpu','--allow-file-access-from-files','--disable-background-networking','--disable-accelerated-video-decode','--disable-accelerated-video-encode','--no-default-browser-check','--no-first-run','--disable-crash-reporter'])
 page=br.new_page(viewport={'width':960,'height':540},accept_downloads=True)
 page.on('pageerror',lambda e: print(str(e)[:190]))
 page.on('console',lambda m:print(m.text[:110],flush=True) if m.text.startswith('complete') else None)
 page.goto((p/'index.html').resolve().as_uri())
 page.set_input_files('#local',[x.resolve() for x in files])
 if 'render' in sys.argv:
  with page.expect_download(timeout=1800000) as down:page.evaluate('render()')
  down.value.save_as('out/UnionclefIntro.mp4')
 else:
  times=[('agenda',3.3),('answer',2.6),('reveal',1.45),('name',3.84),('poem',2.9),('poem',4.85),('desk',3.4),('inside',4.1),('brain',1.3),('brain',4.32),('path',3.35),('path',4.74),('jump',1.3),('jump',4.9),('punch',1.2),('punch',4.8),('wings',3.6),('expense',3.27),('chart',4),('profit',4.3),('field',3.83),('brick',2.6),('blaze',1.29),('rod',1.74),('pause',1.15),('death',1.66),('ledger',4.3),('ledger',5.96),('end',4.4),('tag',1),('button',2.4),('call',4.73)]
  page.evaluate('prep()')
  for i,(k,u) in enumerate(times):
   if i%8==0:grid=Image.new('RGB',(800,900))
   page.evaluate('t=>preview(t)',min(D-.2,T[k]+u))
   f='work/'+str(i)+'.jpg'
   page.screenshot(path=f,type='jpeg',quality=92)
   grid.paste(Image.open(f).resize((400,225)),(400*(i%2),225*((i%8)//2)))
   if i%8==7:grid.save('work/grid'+str(i//8)+'.jpg',quality=93)
 br.close()
