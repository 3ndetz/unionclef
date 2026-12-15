"""Transparent studio ident, derived directly from the film geometry."""
from pathlib import Path
from playwright.sync_api import sync_playwright
from PIL import Image
import zipfile,io,subprocess
s=Path('motion.js').read_text(encoding='utf8')
a=s[s.index('function wordmark'):s.index('function universe')].split(' if(!last)')[0]
a=a[:a.index(' box(')]+a[a.index(' let q='):]+'\n}'
js=s[:s.index('function wordmark')]+a
html="""<!doctype html><meta charset="UTF-8"><style>@font-face{font-family:Inter;src:url('Inter.ttf')}body{margin:0;background:transparent}canvas{width:1920px;height:1080px}</style>
<script src="gsap.min.js"></script><canvas id="art" width="1920" height="1080"></canvas><script>"""+js+"""
function draw(t){c.clearRect(0,0,W,H);c.save();c.translate(-25,52);wordmark(t);c.restore()}
document.fonts.load('800 160px Inter')
</script>"""
Path('promo/logo.html').write_text(html,encoding='utf8')
folder=Path('work/ident');folder.mkdir(exist_ok=True)
with sync_playwright() as pw:
 br=pw.chromium.launch(channel='chrome',headless=True,args=['--disable-gpu','--allow-file-access-from-files'])
 page=br.new_page(viewport={'width':1920,'height':1080})
 page.goto(Path('promo/logo.html').resolve().as_uri())
 page.evaluate('document.fonts.ready')
 for j in range(39):
  page.evaluate('t=>draw(t)',j/24)
  f=folder/f'{j:03}.png'
  page.screenshot(path=str(f),omit_background=True)
  if j==38:
   im=Image.open(f);print(im.mode,im.getbbox())
   assert im.mode=='RGBA' and im.getpixel((0,0))[3]==0
   im.crop((215,350,1705,730)).save('out/3ndetz-Labs.png')
   bg=Image.new('RGB',im.size,'#0b1c28');bg.paste(im,mask=im.getchannel('A'));bg.resize((768,432)).save('work/ident.jpg')
 br.close()
subprocess.run(['ffmpeg','-loglevel','error','-y','-threads','1','-framerate','24','-i','work/ident/%03d.png','-vf','tpad=stop_mode=clone:stop_duration=1.375,format=yuva420p','-an','-c:v','libvpx-vp9','-threads','1','-auto-alt-ref','0','-lossless','1','-speed','4','out/3ndetz-Labs-alpha.webm'],check=True)
with zipfile.ZipFile('out/3ndetz-Labs.zip','w',zipfile.ZIP_DEFLATED) as z:
 for f in ('3ndetz-Labs-alpha.webm','3ndetz-Labs.png'):z.write('out/'+f,f)
 for f in sorted(folder.glob('*.png')):z.write(f,'RGBA/'+f.name)
 z.writestr('README.txt','3NDETZ LABS / 24 fps. Transparent WebM and PNG. For editors without VP9 alpha support import RGBA as a 24 fps image sequence and hold the last frame. White lettering for dark backgrounds.')
