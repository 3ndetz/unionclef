from film import *
C=json.loads(Path('captions.json').read_text()) if Path('captions.json').exists() else []
def frame(t):
 im=scene(t)
 for a,d,line in C:
  if a<=t<d:
   w=font(49,3).getlength(line)
   rect(im,(930-w/2,923,990+w/2,1014),ink);text(im,960,966,line,49,cream,3);break
 return im
if 'check' in sys.argv:
 shots=[1,3,5.6,8.6,12.97,16.9,21.5,23,27,30,32,37.9,39.7,42,44.7,47.5,49.2,50,52.4,53.6,55.7,58,59.6,61.5,65,68.3,69.9,71,72,74.9]
 grid=Image.new('RGB',(1408,1980))
 for j,t in enumerate(shots):grid.paste(frame(t).resize((352,198)),(j%4*352,j//4*198))
 grid.crop((0,0,1408,1584)).save('work/edit.jpg',quality=93)
 sys.exit()
assert C
os.makedirs('out',exist_ok=True)
with av.open('out/Unionclef-The-Lease.mp4','w',options={'movflags':'+faststart'}) as out,av.open('work/mix.wav') as audio:
 v=out.add_stream('libx264',rate=F);v.width=W;v.height=H;v.pix_fmt='yuv420p';v.thread_count=2
 v.options={'crf':'18','preset':'veryfast','maxrate':'12M','bufsize':'18M','x264-params':'threads=2:lookahead-threads=1'}
 ac=out.add_stream('aac',rate=48000);ac.layout='stereo';ac.bit_rate=224000
 ai=audio.decode(audio=0);af=next(ai)
 for j in range(round(T[-1]*F)):
  if j%120==0:print(j//F,flush=True)
  while af is not None and af.time<=j/F+.05:
   out.mux(ac.encode(af));af=next(ai,None)
  f=av.VideoFrame.from_image(frame(j/F));f.pts=j
  out.mux(v.encode(f))
 out.mux(v.encode());out.mux(ac.encode())
