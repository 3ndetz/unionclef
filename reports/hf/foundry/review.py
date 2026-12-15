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
  grid=Image.new('RGB',(1029,194*((len(targets)+2)//3)))
  for i,t in enumerate(targets):
   page.evaluate("""async t=>{let v=document.querySelector('video');if(v.readyState>0){await new Promise(r=>{v.onseeked=r;v.currentTime=t;setTimeout(r,1500)})}let a=document.querySelector('#accounts');if(t>T.numbers&&t<T.walk){await new Promise(r=>{a.onseeked=r;a.currentTime=t-T.numbers;setTimeout(r,1400)})}window.__timelines.film.time(t)}""",t)
   img=Image.open(io.BytesIO(page.screenshot(type='jpeg',quality=92)))
   grid.paste(img.resize((343,193)),(343*(i%3),194*(i//3)))
  grid.save('work/'+p+'.jpg',quality=93)
  br.close()
if __name__=='__main__':
 review('promo',[.76,3.54,5.75,8.35,14.93,18.3,20.36,22.58,25,30,32.95,33.78,36.57,39.6,42.68,49.60,55.42,57.94,62,65.6,67.63,72.69,78.53,82.64,85.6,90.34,94.77,97.32,100.48,102.2])
