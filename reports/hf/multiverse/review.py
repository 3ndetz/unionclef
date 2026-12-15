from pathlib import Path
from playwright.sync_api import sync_playwright
from PIL import Image
import io,sys
def review(p,targets):
 with sync_playwright() as pw:
  br=pw.chromium.launch(channel='chrome',headless=True,args=['--disable-gpu','--allow-file-access-from-files','--disable-background-networking'])
  page=br.new_page(viewport={'width':1920,'height':1080})
  page.on('pageerror',lambda e: print(str(e)[:160]))
  page.goto((Path(p)/'index.html').resolve().as_uri())
  page.evaluate('document.fonts.ready')
  grid=Image.new('RGB',(1260,237*((len(targets)+2)//3)))
  for i,t in enumerate(targets):
   page.evaluate("""async t=>{let v=document.querySelector('video');if(v.readyState>0){await new Promise(r=>{v.onseeked=r;v.currentTime=t;setTimeout(r,1500)})}window.__timelines.film.time(t)}""",t)
   img=Image.open(io.BytesIO(page.screenshot(type='jpeg',quality=92)))
   grid.paste(img.resize((420,236)),(420*(i%3),237*(i//3)))
  grid.save('work/'+p+'.jpg',quality=93)
  br.close()
if __name__=='__main__':
 if 'proof' in sys.argv:review('proof',[1,6,10,14,18,22,25,28,31,34,37,41,46,52,56,58])
 else:review('promo',[2.7,6.6,9.7,11,14,17.87,20.5,24.7,27.6,29.3,31.42,33.36,37.24,41.96,44.31,46.6,52.8,56.2,60,62.76,64.57,66.94,71.8,75.2])
