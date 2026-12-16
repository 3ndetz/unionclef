const c=document.querySelector('canvas').getContext('2d',{alpha:false}),W=1280,H=720,R=60,D=50
const paper='#fff6df',acid='#81f3d9',orange='#ff875f',fog='#bed2da',sun='#ffdd83',ink='#091d2b'
const sat=x=>Math.min(1,Math.max(0,x)),ease=x=>1-(1-sat(x))**4
const clips=[[0,5.5,'postB',31.7,1],[5.5,11,'postB',10,1],[11,15,'postB',10,1],[15,23,'postB',14,2],[23,26,'postB',26,1],[26,34.5,'postB',30,1],[34.5,44,'postB',39.5,1],[44,50,'postB',42,1]]
const clock={s:0},gs=gsap.timeline({paused:true}).to(clock,{s:D,duration:D,ease:'none'})
window.__timelines={film:gs}
const lut=Uint8Array.from({length:256},(_,i)=>Math.round(255*Math.pow(i/255,.633)))
const bright=document.createElement('canvas');bright.width=640;bright.height=360
const cc=bright.getContext('2d',{willReadFrequently:true})
function correct(src){
 cc.drawImage(src,0,0);let im=cc.getImageData(0,0,640,360),p=im.data
 for(let i=0;i<p.length;i+=4){p[i]=lut[p[i]];p[i+1]=lut[p[i+1]];p[i+2]=lut[p[i+2]]}
 cc.putImageData(im,0,0);return bright}
function label(text,x,y,size,color=paper,font='Tall',align='left',max=1170){
 c.font=size+'px '+font;c.textAlign=align;c.fillStyle=color;c.fillText(text,x,y,max)}
function rect(x,y,w,h,col){c.fillStyle=col;c.fillRect(x,y,w,h)}
function face(points,color,stroke='#071d28',weight=2){
 c.beginPath();for(let point of points)c.lineTo(...point);c.closePath()
 if(color){c.fillStyle=color;c.fill()}c.lineWidth=weight;c.strokeStyle=stroke;c.stroke()}
function line(x,y,X,Y,col,w=2){c.strokeStyle=col;c.lineWidth=w;c.beginPath();c.moveTo(x,y);c.lineTo(X,Y);c.stroke()}
function circle(x,y,r,col,w=2,k=1){c.beginPath();c.arc(x,y,r,-1.57,-1.57+6.283*sat(k));c.lineWidth=w;c.strokeStyle=col;c.stroke()}
function shot(src,z=1,dy=0,x=0,y=0,w=W,h=H){
 let sw=Math.min(640,360*w/h)/z,sh=sw*h/w
 c.drawImage(src,320-sw/2,Math.max(0,Math.min(360-sh,180-sh/2+dy)),sw,sh,x,y,w,h)}
function edge(){
 let g=c.createLinearGradient(0,0,0,720)
 for(let [p,v] of [[0,'#061322ff'],[.11,'#08172add'],[.28,'#08172600'],[.53,'#07142400'],[.72,'#071424db'],[1,'#081827ff']])g.addColorStop(p,v)
 rect(0,0,W,H,g)}
function mast(text,rate=''){
 rect(0,0,1280,76,'#081b2bf5')
 label('UNIONCLEF   /   FIELD NOTES  03',45,47,21,acid,'Mono')
 label(text,797,47,21,paper,'Mono','center')
 label(rate,1232,47,21,sun,'Mono','right')
 line(45,76,1232,76,'#92d3ce69')}
function subtitle(u,a,b){
 label(a,47+43*(1-ease(u*3)),583,78)
 label(b,50,646,34,paper,'Italic')}
function grid(t){
 for(let i=-1;i<30;i++)line(i*52+t*5%52,0,i*52+t*5%52,720,'#c7e9f609',1)
 for(let i=0;i<14;i++)line(0,52*i,W,52*i,'#c7e9f609',1)}
function diagram(t,x,y,size,stage,caption){
 c.save();c.translate(x,y);c.scale(size,size)
 let theta=.76+.12*Math.sin(t*.92)
 let a=Math.cos(theta)*94,b=Math.sin(theta)*94
 let xy=(i,j,z)=>[i*a-j*b,(i*b+j*a)*.47-z*81]
 function cube(i,j,h,k,post=false){
  if(k<=0)return
  let z=h+2.25*(1-ease(k)),diamond=(l)=>[[i-.49,j-.49],[i+.49,j-.49],[i+.49,j+.49],[i-.49,j+.49]].map(([r,q])=>xy(r,q,l))
  let p=diamond(z),q=diamond(z-.96)
  c.globalAlpha=ease(k*2)
  face([p[1],p[2],q[2],q[1]],post?'#ec6632':'#338985')
  face([p[2],p[3],q[3],q[2]],post?'#923c36':'#215867')
  face(p,post?sun:acid)
  c.globalAlpha=1}
 circle(0,32,251,'#90d7cc42',1.8)
 for(let i=0;i<48;i++){
  let r=i*Math.PI/24,s=i%4?245:235
  line(s*Math.cos(r),32+s*Math.sin(r),251*Math.cos(r),32+251*Math.sin(r),'#87bdc25c',2)}
 for(let i=-2.5;i<3;i++){
  line(...xy(-2.51,i,-1.5),...xy(2.51,i,-1.5),'#84c4c963')
  line(...xy(i,-2.51,-1.5),...xy(i,2.51,-1.5),'#84c4c963')}
 // Rotate local drawing axes to expose the support at the edge facing the viewer.
 for(let j=0;j<3;j++)cube(0,2,j-.71,(stage+.46-j*.12)*3,true)
 for(let i=-1;i<=1;i++)for(let j=-1;j<=1;j++){
  let idx=(i+1)*3+j+1
  cube(i,j,1.29,(stage-idx*.28)*2.8)}
 if(caption){
 let p=xy(0,2,.36)
 line(...p,-207,104,orange,3);line(-207,104,-277,104,orange,3)
 label('SIDE POST',-270,89,29,sun)
 label('3 × 3',124,-189,49,acid,'Mono')
 line(122,-174,217,-174,acid,3);line(122,-174,60,-107,acid,3)}
 c.restore()}
function paint(t,images){
 let im=images[0],slot=clips.find(z=>t>=z[0]&&t<z[1]),s=t-slot[0]
 if(t<5.5){
 shot(im,1.16+.015*s,-10);edge();mast('OPEN FIELD   /   AFTER','1×')
 subtitle(s,'No roof? Build one.','Two Endermen. One side post. No damage.')
 }else if(t<11){
 rect(0,0,W,H,ink);grid(s);mast('ORIGINAL SHELTER TEST','LOG')
 label('What went wrong',49,193,81)
 label('DAMAGE TAKEN',1230,178,24,orange,'Mono','right')
 for(let [i,[amount,desc]] of [[11.3,'One kill'],[15.5,'Bot died']].entries()){
 let y=310+122*i,k=ease((s-.33-i*.6)*.95)
 label(i?'Retry':'First run',53,y,43)
 rect(273,y-36,545,33,'#38515c')
 rect(273,y-36,545*k*amount/15.5,33,orange)
 label(amount.toFixed(1),951,y,55,orange,'Tall','right')
 label(desc,1222,y,37,paper,'Italic','right')}
 label('Same field, same kit, 10 HP at the start.',52,565,43)
 label('The new test also checks the roof and its support.',52,625,31,fog,'Italic')
 }else if(t<26){
 rect(0,0,W,H,ink);grid(t)
 let start=t<15,finish=t>=23
 shot(im,1.025+.016*s,-4,0,83,744,451)
 line(743,83,743,534,acid,3)
 diagram(t,1010,318,.807,t<17.72?Math.min(-.01,t-13.06):t-17.72,finish)
 mast('OPEN FIELD   /   CONSTRUCTION',t>=15&&t<23?'2×':'1×')
 label(start?'One post in an empty field':finish?'All nine blocks verified':'The roof goes on from below',44,624,65)
 label(start?'The first block goes beside the bot.':finish?'The server also found the post at (0, −2).':'One block at a time, under the moon.',46,680,29,fog,'Italic')
 label('SCHEMATIC',1012,557,20,acid,'Mono','center')
 }else if(t<44){
 shot(im,1.08+.012*s,-8);edge()
 mast('OPEN FIELD   /   RECORDED TRIAL','1×')
 let second=t>=34.5
 subtitle(s,second?'The second comes to the roof':'The first reaches the edge',second?'Both kills were credited to the bot.':'The bot stays underneath.')
 label(second?'02 / 02':'01 / 02',1216,613,37,acid,'Mono','right')
 }else{
 rect(0,0,W,H,ink);grid(s);mast('OPEN FIELD   /   SERVER CHECKS','2 RUNS')
 diagram(t,972,363,.92,4,true)
 label('Two clean runs',46,194,88)
 label('KILLS',424,270,24,fog,'Mono','center');label('DAMAGE',614,270,24,fog,'Mono','center')
 for(let i=0;i<2;i++){
 let y=361+102*i
 line(48,y-70,680,y-70,'#28515d')
 label(i?'Audit log':'Recorded run',48,y,43)
 if(s>i*.41){label('2',424,y,65,acid,'Tall','center');label('0',614,y,65,acid,'Tall','center')}}
 label('Both targets engaged from cover in each run.',48,555,32,paper,'Italic')
 line(48,605,1226,605,'#28515d')
 label('Controlled arena only. Survival is still in progress.',48,664,35,sun)}
 rect(0,715,1280*t/D,5,acid)
}
