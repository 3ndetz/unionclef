from pathlib import Path
import json,hashlib,subprocess
from playwright.sync_api import sync_playwright
from PIL import Image
p=Path('out/Field-Notes-11.mp4')
data=json.loads(subprocess.check_output(['ffprobe','-v','error','-show_entries','stream=codec_name,avg_frame_rate,duration,nb_frames,width,height','-of','json',str(p)]))
v,a=data['streams']
assert v['width']==1280 and v['height']==720 and v['avg_frame_rate']=='60/1' and int(v['nb_frames'])==3600 and abs(float(a['duration'])-60)<.04
with sync_playwright() as pw:
 br=pw.chromium.launch(channel='chrome',headless=True,args=['--disable-gpu','--allow-file-access-from-files','--disable-background-networking'])
 page=br.new_page(viewport={'width':1280,'height':720})
 page.goto(Path('promo/index.html').resolve().as_uri())
 page.set_input_files('#local',p.resolve())
 result=page.evaluate("""async()=>{
 let file=document.querySelector('input').files[0],v=document.createElement('video');v.src=URL.createObjectURL(file)
 await new Promise(r=>v.onloadedmetadata=r)
 let n=await new OfflineAudioContext(2,48000,48000).decodeAudioData(await file.arrayBuffer()),peak=0,energy=0
 for(let j=0;j<2;j++){let x=n.getChannelData(j);for(let y of x){peak=Math.max(peak,Math.abs(y));energy+=y*y}}
 window.player=v
 return {peakDB:20*Math.log10(peak),rmsDB:10*Math.log10(energy/(2*n.length)),duration:v.duration}}""")
 print(result,flush=True)
 assert -26<result['rmsDB']<-9 and result['peakDB']<0
 page.evaluate("""async()=>{let v=window.player;await new Promise(r=>{v.onseeked=r;v.currentTime=47.95});let ctx=document.querySelector('canvas').getContext('2d');ctx.drawImage(v,0,0)}""")
 page.screenshot(path='work/qa.jpg',type='jpeg',quality=96)
 Image.open('work/qa.jpg').resize((320,180)).save('work/poster.jpg',quality=95)
 br.close()
result.update(sha256=hashlib.sha256(p.read_bytes()).hexdigest(),frames=int(v['nb_frames']))
print(result)
Path('work/Field-Notes-11-qc.json').write_text(json.dumps(result,indent=2))
