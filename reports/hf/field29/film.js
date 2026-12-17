const c=document.querySelector('canvas').getContext('2d',{alpha:false}),W=1280,H=720,R=60,D=54
const paper='#fff6df',acid='#81f3d9',orange='#ff875f',fog='#bed2da',sun='#ffdd83',ink='#091d2b'
const sat=x=>Math.min(1,Math.max(0,x)),ease=x=>1-(1-sat(x))**4
const B='latchReturn-play',C='sillReturn-play'
const clips=[[0,5,B,53,0],[5,13,B,53,1],[13,19,B,339+5/6,1],[19,24,B,340,0],[24,44.5,C,64.5,1],[44.5,54,C,84,0]]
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
const trials=[["FAIL", 1, 4.8, false, 21.8], ["PASS", 2, 0.0, true, 29.4], ["FAIL", 1, 3.8, false, 25.1], ["PASS", 2, 0.0, true, 29.8], ["PASS", 2, 0.0, true, 29.4], ["PASS", 2, 0.0, true, 25.2], ["PASS", 2, 0.0, true, 27.1], ["PASS", 2, 0.0, true, 26.8], ["PASS", 2, 0.0, true, 26.6], ["PASS", 2, 0.0, true, 29.1]]
const times=[[52, 116, 5782], [0, 56, 2849], [52, null, null], [0, 56, 2828], [0, 57, 2860], [0, 60, 2951], [0, 55, 2722], [0, 56, 2812], [0, 54, 2729], [0, 55, 2748]]
function map(x,y,s,k){
 c.save();c.translate(x,y);c.scale(s,s)
 for(let j=0;j<9;j++){
 const z=j===4;rect((j%3-1.5)*103+2,(Math.floor(j/3)-1.5)*103+2,99,99,z?'#254753':'#1a3644')}
 let X=-59.74*k
 circle(0,0,26,'#62938d',2);line(0,0,X,0,sun,6)
 rect(X-19,-19,38,38,paper);rect(X-14,-10,28,21,ink)
 for(let j of [-7,6])rect(X+j-2,-4,5,8,acid)
 for(let j of [-1,1]){circle(198,72*j,17,'#ce96ff',3);circle(198,72*j,6,'#ce96ff',6)}
 c.restore()
}
function paint(t,[src]){
 const i=clips.findIndex(([a,b])=>t>=a&&t<b),[a,b,n,o,v]=clips[i],u=t-a,col=i<4?orange:acid
 rect(0,0,W,H,'#0e1b29');c.imageSmoothingEnabled=false
 let footer=''
 if(i===0){
 label('A SMALL SHOVE',39,228,127,paper,'Tall','left',704)
 label('Still under the roof.',45,308,50,sun,'Italic')
 label('0.58 blocks',44,447,76,acid,'Mono')
 label('X 0.50   to   X -0.08',44,523,31,paper,'Mono')
 map(959,341,1.19,ease((t-1.68)*2.5))
 label('3 x 3 ROOF    /    TOP VIEW',954,594,23,fog,'Mono','center')
 footer='SERVER POSITION CORRECTION AFTER THE FIRST ATTACK    /    TWO TARGETS'
 }else if(i===3||i===5){
 const old=i===3,z=old?0:5
 label(old?'THREE OF FIVE PASSED':'FIVE OF FIVE PASSED',39,175,95)
 label(old?'Two attempts turned into a chase.':'No chase or retreat in this series.',44,235,38,col,'Italic')
 ;[['TRIAL','KILLS','DAMAGE',old?'CHASE TICKS':'RETURN TICKS','RESULT'],...trials.slice(z,z+5).map(([v,r,d],j)=>['0'+(j+1),String(r),d.toFixed(1),String(times[z+j][old?0:1]),v])].forEach((row,j)=>{
 const y=303+j*48
 line(45,y+13,1236,y+13,'#404a65')
 row.forEach((s,l)=>label(s,[46,268,485,735,1096][l],y,j?28:22,!j||u<.2+(j-1)*.32?fog:l===4?(s==='FAIL'?orange:acid):paper,'Mono'))})
 label(old?'Each chase lasted 52 client ticks.':'The return still took 2.72 to 2.95 seconds.',44,612,35,sun,'Italic')
 footer=old?'CONTROL GROUP    /    ALL FIVE ATTEMPTS':'PROTECTED RETURN    /    FIVE STAGED TRIALS    /    NO SPEED CLAIM'
 }else{
 let old=i<3,dt=i===1?1:i===2?2.67:1.15
 let h=old?(u<dt?'CONTACT':'HANDOFF'):u<1?'READY':u<2?'CONTACT':u<5?'RETURN':u<10?'FIGHT 01':u<17.5?'FIGHT 02':'AFTER'
 let sub=old?(u<dt?'Under cover.':'52 chase ticks.'):(u<5?'Under cover.':u<17.5?'From cover.':'Two kills.')
 c.save();c.filter='brightness(165%)';c.drawImage(src,379,102,864,486);c.restore()
 label(old?'CONTROL   /   0'+(i===1?1:3):'PROTECTED RETURN',40,143,25,col,'Mono')
 label(h,39,239,80,paper,'Tall','left',312)
 map(169,388,.69,ease((u-dt)*3)*(old?1:1-ease((u-3.68)*2)))
 label('ROOF PLAN',169,531,18,fog,'Mono','center')
 label(sub,40,584,34,sun,'Italic')
 label(n+'.mp4',380,627,21,paper,'Mono')
 label((o+u).toFixed(2)+' s    /    1x',1240,627,21,fog,'Mono','right')
 footer=old?'SCHEMATIC OFFSET    /    ONE KILL    /    '+(i===1?'4.8':'3.8')+' DAMAGE':'SCHEMATIC RETURN    /    ONE FILMED TRIAL'
 }
 label('UNIONCLEF     /     FIELD NOTES    29',40,49,22,paper,'Mono')
 label('STAGED TEST    /    mob_endermen_return',1238,49,20,col,'Mono','right')
 line(40,74,1240,74,'#466173');line(40,650,1240,650,'#466173');line(40,650,40+1200*t/D,650,col,4)
 label(footer,40,692,19,fog,'Mono');label('3NDETZ LABS',1240,692,19,paper,'Mono','right')
}
