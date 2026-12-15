from world import *
def ledger(a,t,s):
 jump=ramp(s,7.77,8.52)
 a.start((.2,-.55,2.77),-.69+.89*curve(s/12),.28+.07*sin(t),14-2.27*curve(s/11)-1.5*jump,navy,x=.392)
 hall(a,t,'press')
 a.box((0,-1.7,1.66),(7.81,2.09,.29),14)
 a.box((0,-1.7,1.49),(7.83,2.09,.088),9)
 for j in [-1,1]:
  a.box((j*3.13,-1.7,.73),(.32,1.82,1.46),3)
  a.box((j*3.13,-2.62,.73),(.14,.02,1.41),8)
 a.box((0,-1.79,1.89),(2.99,1.05,.17),1)
 for i in range(-5,6):
  for j in range(3):
   a.box((i*.25,-1.54-.25*j,2.018+.043*sin(25*t+5*i+j)),(.216,.2,.129),12 if i!=5 else 8)
 # Paired stacks of carbon copies rise as the operator types.
 for j in [-1,1]:
  for i in range(min(25,int(s*3.3)+2)):
   dt=s-(i-2)/3.3
   z=1.872+i*(.109 if j==1 else .081)+1.9*(1-ease(3.1*dt))
   a.box((2.61*j+.11*sin(i*26.1),-1.6,z),(1.54,1.24,.094 if j==1 else .076),9 if i%7==6 else 0,(0,0,.17*sin(i*3.5)))
 a.unit(t,angle=-.05,aim=.09*sin(11*t),bend=.105+.062*sin(t*8))
 # Lamp, shade and pull chain.
 a.rod((3.41,-.59,1.71),(3.41,-.59,5.76),.12,9)
 a.rod((3.41,-.59,5.76),(2.09,-.59,6.11),.119,9)
 a.oval((2.09,-.59,5.85),(1.31,1.21,.67),8)
 a.wheel((2.09,-.59,5.71),(1.3,1.21,.14),7)
 a.rod((2.64,-.63,5.73),(2.64,-.63,4.87),.026,9)
 a.oval((2.64,-.63,4.86),(.113,)*3,9)
 for i in range(5):
  h=(s*.69+i*.2)%1
  a.box((3.55-7.9*h,.65+sin(i*4.11),4.21+1.75*sin(pi*h+.97*i)),(.96,1.32,.022),0,(t*.93+i,2*h+i,t+i))
if __name__=='__main__':
 a=Foundry();a.typing=True
 T=json.loads(Path('work/cut.json').read_text())
 with av.open('work/accounts.mp4','w') as out:
  v=out.add_stream('h264_nvenc',rate=60);v.width=W;v.height=H;v.pix_fmt='yuv420p'
  v.options={'rc':'constqp','qp':'13','preset':'p3','g':'30'}
  for i in range(720):
   t=i/60+T['numbers']
   ledger(a,t,i/60)
   f=av.VideoFrame.from_ndarray(a.render(),format='rgb24');f.pts=i
   out.mux(v.encode(f))
  out.mux(v.encode())
