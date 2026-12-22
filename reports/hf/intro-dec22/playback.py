"""Additional playback check in a real-time browser. Record stalls and cadence."""
from pathlib import Path
from playwright.sync_api import sync_playwright
import json,ctypes
ctypes.windll.kernel32.SetPriorityClass(-1,0x4000)
with sync_playwright() as pw:
 br=pw.chromium.launch(executable_path='C:/Program Files/Google/Chrome/Application/chrome.exe',headless=True,args=['--disable-gpu','--allow-file-access-from-files','--disable-background-networking','--autoplay-policy=no-user-gesture-required'])
 page=br.new_page(viewport={'width':1280,'height':720})
 page.set_content('<input type=file hidden id=local>')
 page.set_input_files('#local',Path('out/UnionclefIntro.mp4').resolve())
 result=page.evaluate("""async()=>{
 let file=document.querySelector('input').files[0],v=document.createElement('video');v.src=URL.createObjectURL(file)
 document.body.replaceChildren(v)
 await new Promise(r=>v.oncanplay=r)
 let stalls=0;v.onwaiting=()=>stalls++
 let started=performance.now(),done=new Promise(r=>v.onended=r)
 await v.play();await done
 let q=v.getVideoPlaybackQuality()
 return {duration:v.currentTime,rate:v.playbackRate,muted:v.muted,elapsed:(performance.now()-started)/1000,frames:q.totalVideoFrames,dropped:q.droppedVideoFrames,stalls}
 }""")
 print(result)
 Path('work/playback.json').write_text(json.dumps(result,indent=2))
 br.close()
