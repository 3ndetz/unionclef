const c=document.querySelector('canvas').getContext('2d',{alpha:false}),W=1280,H=720,R=60,D=32
const paper='#fff6df',acid='#81f3d9',orange='#ff875f',fog='#bed2da',sun='#ffdd83',ink='#091d2b'
const sat=x=>Math.min(1,Math.max(0,x)),ease=x=>1-(1-sat(x))**4
const B='batchGrid-play',C='stowGrid-play'
const clips=[[0,4,C,118.5,0],[4,6,B,142,0],[6,8,B,157,0],[8,9.5,B,204,0],[9.5,11,B,219,0],[11,15,C,118.5,0],[15,19,C,117.5,1],[19,21,C,119,0],[21,26,C,158,1],[26,32,C,160,0]]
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

 c.restore()
}
const data=[[0, 0, 1, 0, 0], [0, 0, 1, 0, 0], [1, 0, 1, 0, 6], [1, 0, 1, 0, 6]]
function bench(x,y,s,t){
 c.save();c.translate(x,y);c.scale(s,s);c.rotate(.06*Math.sin(t*4))
 face([[-86,-50],[0,-94],[86,-50],[0,-5]],'#efac64',ink,5)
 face([[-86,-50],[0,-5],[0,85],[-86,40]],'#a45131',ink,5)
 face([[86,-50],[0,-5],[0,85],[86,40]],'#703325',ink,5)
 for(let j=1;j<=3;j++){
 let a=j/4
 for(let d of [-1,1]){
 line(d*86*a,-94+44*a,d*86*(a-1),-50+45*a,'#582c21',4)
 line(d*86*a,-5-45*a,d*86*a,85-45*a,'#522b26',4)}}
 for(let d of [-1,1]){
 line(4*d,14,81*d,-26,sun,6);line(42*d,9,42*d,42,paper,8);line(30*d,14,55*d,1,paper,9)}
 c.restore()
}
function paint(t,[src]){
 const i=clips.findIndex(([a,b])=>t>=a&&t<b),[a,b,n,o,v]=clips[i],u=t-a,col=i>0&&i<5?orange:acid
 rect(0,0,W,H,ink);c.imageSmoothingEnabled=false
 label('UNIONCLEF     /     FIELD NOTES    33',40,49,22,paper,'Mono')
 label('STAGED TEST    /    gamer_packed_table',1240,49,21,col,'Mono','right')
 line(40,74,1240,74,'#466173');line(40,650,1240,650,'#466173');line(40,650,40+1200*t/D,650,col,4)
 label(i===0?'36 occupied slots    /    14 pearls    /    low ceiling':i===5?'Pickup rule    /    schematic':i===9?'Server counters    /    one row per trial':n+'.mp4    /    '+(o+v*u).toFixed(2)+' s    /    '+(v?'1x':'HOLD'),40,692,20,fog,'Mono')
 label('3NDETZ LABS',1240,692,19,paper,'Mono','right')
 if(i===0||i===5){
 const intro=i===0
 label(intro?'TABLE':'CHECK FOR',42,228,116,paper,'Tall','left',620)
 label(intro?'FOR ONE':'CONTACT',42,351,128,acid,'Tall','left',622)
 label(intro?'The pack is full.':'Make room at the item.',45,467,34,paper,'Mono')
 label(intro?'The table is at our feet.':'Pick it up before leaving.',45,526,34,sun,'Italic')
 let x=943,y=348
 for(let j=0;j<3;j++){c.save();c.translate(x,y);c.rotate(t*(j%2?1:-1)*.52+j*2);circle(0,0,202+j*20,j===1?acid:'#375464',j===1?3:2,.77);c.restore()}
 if(intro)bench(x,y+22*Math.sin(t*3),1.8*ease(.24+u*1.6),t)
 else {
 let progress=ease((u-1.6)*1.1)
 line(775,468,1120,468,acid,5)
 c.save();c.translate(829+94*ease(u*.85),462);c.scale(1.99,1.99);robot(0,0,t,u<1?1:0);c.restore()
 bench(1060,425-70*progress,.43,t)
 if(progress>.9)circle(1060,355,63,acid,4,ease(u-2.1))
 }
 }else if(i===9){
 label('WHO GOT THE TABLE?',40,168,84)
 let fields=['TRIAL','PICKED UP','CRAFTED','SAND OUT','STONE OUT'],xs=[42,410,660,900,1130]
 fields.forEach((s,j)=>label(s,xs[j],238,22,fog,'Mono',j?'center':'left'))
 data.forEach((row,j)=>{
 const y=303+j*66,k=j<2?orange:acid
 line(40,y-44,1240,y-44,'#345365')
 label(['Control 1','Control 2','Retest 1','Retest 2'][j],42,y,29,k,'Mono')
 row.slice(0,4).forEach((m,h)=>label(m,xs[h+1],y,38,h===0?k:paper,'Tall','center'))})
 label('Same sand bill. Two tables recovered.',42,602,43,sun,'Italic')
 }else{
 const bad=i<5
 label(bad?'CONTROL  '+(i<3?'01':'02'):'RETEST  '+(i<8?'01':'02'),40,150,31,col,'Mono')
 label(bad?([1,3].includes(i)?'FULL PACK':'NO TABLE'):i===7?'GOT IT.':'WATCH SLOT 4',40,244,77,paper,'Tall','left',540)
 label(bad?([1,3].includes(i)?'Sand in the fourth slot.':'Sand dropped. Table missed.'):i===7?'Picked up. None crafted.':'Sand out. Table in.',40,307,31,sun,'Italic','left',500)
 c.drawImage(src,730,108,500,281)
 c.strokeStyle=col;c.lineWidth=3;c.strokeRect(730+210*500/480,108+248*281/270,21,21)
 line(959,389,959,407,col);line(959,407,510,407,col);line(510,407,510,443,col)
 c.drawImage(src,150,248,180,22,55,446,1170,143)
 c.lineWidth=5;c.strokeRect(445,443,130,148)
 label('04',510,629,25,col,'Mono','center')
 label('HOTBAR    /    6.5x',1226,629,19,fog,'Mono','right')
 }
}
