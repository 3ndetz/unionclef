"""Transparent studio logo and editable Blender model for handoff."""
from pathlib import Path
from playwright.sync_api import sync_playwright
from PIL import Image
import zipfile,subprocess
s=Path('motion.js').read_text(encoding='utf-8-sig')
js=s[:s.index('function annotate')]
page_src=Path('promo/index.html').read_text(encoding='utf8')
html=page_src[:page_src.index('<body>')]+"""<body style="background:transparent"><canvas id="art" width="1920" height="1080"></canvas><script>"""+js+"""
function draw(t){c.clearRect(0,0,1920,1080);brand(t,570,540,2.52,milk)}
document.fonts.load('160px Tall');document.fonts.load('40px Mono')
</script></body></html>"""
Path('promo/logo.html').write_text(html,encoding='utf8')
folder=Path('work/ident');folder.mkdir(exist_ok=True)
with sync_playwright() as pw:
 br=pw.chromium.launch(channel='chrome',headless=True,args=['--disable-gpu','--allow-file-access-from-files'])
 page=br.new_page(viewport={'width':1920,'height':1080})
 page.goto(Path('promo/logo.html').resolve().as_uri())
 page.evaluate('document.fonts.ready')
 for j in range(65):
  page.evaluate('t=>draw(t)',j/60)
  f=folder/f'{j:03}.png'
  page.screenshot(path=str(f),omit_background=True)
 im=Image.open(f)
 print(im.mode,im.getbbox())
 assert im.mode=='RGBA' and im.getpixel((0,0))[3]==0
 im.crop(im.getbbox()).save('out/3ndetz-Labs.png')
 bg=Image.new('RGB',im.size,'#202027');bg.paste(im,mask=im.getchannel('A'));bg.resize((640,360)).save('work/ident.jpg')
 br.close()
subprocess.run(['ffmpeg','-loglevel','error','-y','-threads','1','-framerate','60','-i','work/ident/%03d.png','-vf','tpad=stop_mode=clone:stop_duration=1,format=yuva420p','-an','-c:v','libvpx-vp9','-threads','1','-auto-alt-ref','0','-lossless','1','-speed','5','out/3ndetz-Labs-alpha.webm'],check=True)
with zipfile.ZipFile('out/UC-02.zip','w',zipfile.ZIP_DEFLATED) as z:
 for f in ('3ndetz-Labs-alpha.webm','3ndetz-Labs.png','UC-02.blend'):z.write('out/'+f,f)
 for f in sorted(folder.glob('*.png')):z.write(f,'RGBA/'+f.name)
 z.writestr('README.txt','UC-02 / Blender 5.2.5 / frames 1 to 600 at 60 fps. The film uses a separate ink shader. 3NDETZ LABS / Transparent WebM and PNG. For editors without VP9 alpha support import RGBA as a 60 fps image sequence and hold the last frame. White lettering for dark backgrounds.')
