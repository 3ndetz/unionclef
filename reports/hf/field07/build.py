from pathlib import Path
import shutil,sys,ctypes,os
from playwright.sync_api import sync_playwright
from PIL import Image
if os.name=='nt':ctypes.windll.kernel32.SetPriorityClass(-1,0x4000)
p=Path('promo');p.mkdir(exist_ok=True)
Path('out').mkdir(exist_ok=True)
for f in ['../field02/work/node_modules/mediabunny/dist/bundles/mediabunny.mjs','../multiverse/work/node_modules/gsap/dist/gsap.min.js','export.js','film.js']:shutil.copy2(f,p/Path(f).name)
css=''
for k,v in {'Mono':'IBMPlexMono-Bold','Tall':'BebasNeue-Regular','Italic':'DMSerifDisplay-Italic'}.items():
 shutil.copy2('../../pitch/hf/assets/'+v+'.ttf',p/(k+'.ttf'))
 css+=f'@font-face{{font-family:{k};src:url({k}.ttf)}}'
(p/'index.html').write_text('<!doctype html><meta charset=utf-8><title>Field Notes 07</title><style>body{margin:0}'+css+'</style><div data-composition-id="film" data-width="1280" data-height="720" data-duration="50" data-start="0"><canvas width="1280" height="720"></canvas></div><input hidden type=file multiple id=local><script src="gsap.min.js"></script><script src="film.js"></script><script type=module src="export.js"></script>')
src=Path('../../../deploy/runner/artifacts/survival-20261215')
files=[src/(n+'.mp4') for n in ('packedBase-edge','packedFlat-edge','packRaw-play','campRaw-play')]+list(Path('../ink/work').glob('*.flac'))
with sync_playwright() as pw:
 br=pw.chromium.launch(channel='chrome',headless=True,args=['--disable-gpu','--allow-file-access-from-files','--disable-background-networking','--disable-accelerated-video-decode','--disable-accelerated-video-encode'])
 page=br.new_page(viewport={'width':1280,'height':720},accept_downloads=True)
 page.on('pageerror',lambda e: print(str(e)[:110]))
 page.on('console',lambda m:print(m.text[:64],flush=True) if m.text.startswith('complete') else None)
 page.goto((p/'index.html').resolve().as_uri())
 page.set_input_files('#local',[x.resolve() for x in files])
 if 'render' in sys.argv:
  with page.expect_download(timeout=700000) as download:page.evaluate('render()')
  download.value.save_as('out/Field-Notes-07.mp4')
 else:
  times=[0,3.8,6.6,10.8,12.6,14.75,16.3,18,22,24.5,27,31.5,34.8,38,41,43.32,45,49.8]
  grid=Image.new('RGB',(1152,216*6))
  def shot(t):
   f='work/t'+str(t)+'.jpg'
   page.screenshot(path=f,type='jpeg',quality=93)
   i=times.index(t);grid.paste(Image.open(f).resize((384,216)),(384*(i%3),216*(i//3)))
  page.evaluate('prep()')
  for t in times:
   page.evaluate('t=>preview([t])',t);shot(t)
  grid.save('work/frames.jpg',quality=95)
 br.close()
