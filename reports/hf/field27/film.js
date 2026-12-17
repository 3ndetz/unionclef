const c=document.querySelector('canvas').getContext('2d',{alpha:false}),W=1280,H=720,R=60,D=52
const paper='#fff6df',acid='#81f3d9',orange='#ff875f',fog='#bed2da',sun='#ffdd83',ink='#091d2b'
const sat=x=>Math.min(1,Math.max(0,x)),ease=x=>1-(1-sat(x))**4
const B='firmMixed-play',C='latchPost-play'
const clips=[[0,4,B,131.85,0],[0,4,B,132.01,0],[4,18,B,130.5,1],[18,23,B,143.8,0],[23,44,C,53,1],[44,52,C,73,0]]
const clock={s:0},gs=gsap.timeline({paused:true}).to(clock,{s:D,duration:D,ease:'none'})
window.__timelines={film:gs}
function label(text,x,y,size,color=paper,font='Tall',align='left',max=1170){
 c.font=size+'px '+font;c.textAlign=align;c.fillStyle=color;c.fillText(text,x,y,max)}
function rect(x,y,w,h,col){c.fillStyle=col;c.fillRect(x,y,w,h)}
function face(points,color,stroke='#071d28',weight=2){
 c.beginPath();for(let point of points)c.lineTo(...point);c.closePath()
 if(color){c.fillStyle=color;c.fill()}c.lineWidth=weight;c.strokeStyle=stroke;c.stroke()}
function line(x,y,X,Y,col,w=2){c.strokeStyle=col;c.lineWidth=w;c.beginPath();c.moveTo(x,y);c.lineTo(X,Y);c.stroke()}
function circle(x,y,r,col,w=2,k=1){c.beginPath();c.arc(x,y,r,-1.57,-1.57+6.283*sat(k));c.lineWidth=w;c.strokeStyle=col;c.stroke()}
function pearl(x,y,r,t){
 c.save();c.translate(x,y);c.scale(r,r)
 let a=t*.8,gr=c.createRadialGradient(-.36,-.45,.02,0,0,1)
 ;['#fffde6','#8bfff6','#13bfaf','#065663','#051331','#35b99d'].forEach((col,i)=>gr.addColorStop([0,.16,.34,.64,.89,1][i],col))
 c.beginPath();c.arc(0,0,1,0,7);c.fillStyle=gr;c.fill()
 c.rotate(a)
 for(let j=0;j<6;j++){
 c.beginPath();c.ellipse(0,0,1,.04+.9*Math.abs(Math.sin(j*.52+a)),0,0,7)
 c.strokeStyle='#cfffff55';c.lineWidth=.009;c.stroke()}
 circle(0,0,1.1,acid,.017,.66);circle(0,0,1.19,paper,.01,.28)
 c.restore()
}
function block(x,y,s,k){
 c.save();c.translate(x,y);c.scale(s,s)
 face([[0,-12],[24,0],[0,12],[-24,0]],k,ink)
 face([[0,12],[24,0],[24,21],[0,33]],'#3a7982',ink)
 face([[0,12],[-24,0],[-24,21],[0,33]],'#175260',ink)
 c.restore()
}
function robot(x,y,t,k){
 c.save();c.translate(x,y)
 for(let s of [-1,1]){
 let a=s*12*Math.sin(t*7)*k
 line(12*s,-29,13*s+a,-5,paper,10);line(13*s+a,-5,22*s+a,-5,acid,9)
 }
 rect(-25,-74,50,45,paper);rect(-19,-67,38,25,ink)
 for(let i=0;i<3;i++)rect(-13+i*10,-57,6,9,orange)
 c.save();c.translate(0,Math.sin(t*4)*2)
 rect(-39,-134,78,56,paper);rect(-34,-126,67,36,ink)
 for(let i of [-7,16]){circle(i,-108,8,acid,3);rect(i,-110,4,4,paper)}
 line(-22,-134,-22,-148,paper,3);circle(-22,-150,5,orange,3)
 c.restore()
 line(24,-66,46,-46,paper,11);line(46,-46,64,-51+6*Math.sin(t*5),paper,10)
 if(k)block(77,-60+6*Math.sin(t*5),.72,sun)
 c.restore()
}
const trials=[["FAIL", 1, 15.3, 1, 28.3], ["PASS", 2, 0.0, 0, 29.5], ["PASS", 2, 0.0, 0, 28.5], ["PASS", 2, 0.0, 0, 29.7], ["PASS", 2, 0.0, 0, 29.8], ["PASS", 2, 0.0, 0, 29.4], ["PASS", 2, 0.0, 0, 29.1]]
function roof(x,y,t,k) {
 c.save();c.translate(x,y)
 for(let j=0;j<3;j++){
 rect(-112+62*j,-184,61,24,'#854453')
 rect(-112+62*j,-184,61,4,orange)}
 rect(-110,-160,15,160,'#934350');line(-127,0,151,0,paper,3)
 c.save();c.translate(-31+130*k,0);c.scale(.79,.79);robot(0,0,t,0);c.restore()
 for(let j=0;j<2;j++){let v=103+j*28
 circle(v,-143+Math.sin(4*t+j)*4,6,'#d7a1ff',6)}
 c.restore()
}
function paint(t,[src,next]){
 const i=clips.findIndex(([a,b])=>t>=a&&t<b),[a,b,n,o,v]=clips[i],u=t-a,col=i<4?orange:acid
 rect(0,0,W,H,'#10172b');c.imageSmoothingEnabled=false
 let footer=''
 if(i===0){
 label('WHO TOOK OVER?',39,183,108)
 label('Two frames. Two different jobs.',46,245,40,sun,'Italic')
 label('131.83 s    /    SHELTER',44,312,24,acid,'Mono')
 c.drawImage(src,0,31,470,23,44,345,1175,57.5)
 label('132.00 s    /    MOB DEFENSE',44,482,24,orange,'Mono')
 c.drawImage(next,0,5,470,24,44,514,1175,60)
 line(32,327,32,427,acid,5)
 line(32,496,32,596,orange,5*ease(u*2))
 footer='FIRMMIXED    /    FIRST ATTEMPT    /    ADJACENT HUD FRAMES'
 }else if(i===2||i===4){
 const old=i===2
 let h=old?(u<1.5?'SHELTER':u<4.2?'DEFENSE':u<6.4?'OUTSIDE':u<9?'FLEEING':u<12.8?'LOW HP':'RESPAWN'):(u<3?'THE ROOF':u<6?'WAITING':u<12?'FIGHT 01':u<18.5?'FIGHT 02':'AFTER')
 let sub=old?(u<1.5?'Heading in.':u<4.2?'Priority 65.':u<12.8?'Out in the open.':'One death.'):(u<6?'Under cover.':u<18.5?'From cover.':'Zero damage.')
 c.save();c.filter='brightness(145%)';c.drawImage(src,379,102,864,486);c.restore()
 label(old?'FIRST ATTEMPT':'SEPARATE SERIES',40,143,25,col,'Mono')
 label(h,39,239,80,paper,'Tall','left',312)
 roof(184,477,t,old?ease((u-4.1)*1.1):0)
 label(sub,40,575,34,sun,'Italic')
 label(n+'.mp4',380,627,21,paper,'Mono')
 label((o+u).toFixed(2)+' s    /    1x',1240,627,21,fog,'Mono','right')
 footer=old?'ORIGINAL RUN    /    ONE TARGET ATTACKED FROM COVER':'ONE FILMED EXCERPT    /    BOTH TARGETS ATTACKED FROM COVER'
 }else if(i===3){
 label('THE RETRY PASSED',39,196,110)
 label('The failure was intermittent.',45,263,42,sun,'Italic')
 ;[['ORIGINAL RUN','FROM COVER','DAMAGE','DEATHS','RESULT'],...trials.slice(0,2).map(([v,r,d,k],j)=>[j?'Retry':'Attempt 1',r+' of 2',d.toFixed(1),String(k),v])].forEach((row,j)=>{
 const y=347+j*88
 line(45,y+25,1236,y+25,'#4e5471')
 row.forEach((s,l)=>label(s,[46,388,675,882,1094][l],y,j?32:24,j?(l===4?j===1?orange:acid:paper):fog,'Mono'))})
 footer='SAME STAGED LAYOUT    /    FIRST ATTEMPT AND IMMEDIATE RETRY'
 }else{
 label('FIVE MORE TRIALS',39,173,95)
 label('Both targets attacked from cover in every trial.',44,235,38,acid,'Italic')
 ;[['TRIAL','TARGETS','DAMAGE','DEATHS','RESULT'],...trials.slice(2).map(([v,r,d,k],j)=>['0'+(j+1),r+' of 2',d.toFixed(1),String(k),v])].forEach((row,j)=>{
 const y=301+j*48
 line(45,y+13,1236,y+13,'#404a65')
 row.forEach((s,l)=>label(s,[46,299,590,856,1096][l],y,j?28:22,!j||u<.2+(j-1)*.37?fog:l===4?acid:paper,'Mono'))})
 label('No chase observed. The cause is still unknown.',44,615,36,sun,'Italic')
 footer='INSTRUMENTED SERIES    /    STAGED ONLY    /    NO COMBAT FIX CONFIRMED'
 }
 label('UNIONCLEF     /     FIELD NOTES    27',40,49,22,paper,'Mono')
 label('STAGED TEST    /    mob_endermen_post_edge',1238,49,20,col,'Mono','right')
 line(40,74,1240,74,'#466173');line(40,650,1240,650,'#466173');line(40,650,40+1200*t/D,650,col,4)
 label(footer,40,692,19,fog,'Mono');label('3NDETZ LABS',1240,692,19,paper,'Mono','right')
}
