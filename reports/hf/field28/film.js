const c=document.querySelector('canvas').getContext('2d',{alpha:false}),W=1280,H=720,R=60,D=40
const paper='#fff6df',acid='#81f3d9',orange='#ff875f',fog='#bed2da',sun='#ffdd83',ink='#091d2b'
const sat=x=>Math.min(1,Math.max(0,x)),ease=x=>1-(1-sat(x))**4
const B='sillA-play'
const clips=[[0,5,B,99,0],[5,26,B,99,1],[26,34,B,116.5,0],[34,40,B,119,0]]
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
const trace=[[2452, 7.72, false], [2453, 7.72, false], [2454, 7.72, false], [2455, 7.72, false], [2456, 7.72, false], [2457, 7.72, false], [2458, 7.72, false], [2459, 7.72, false], [2460, 7.72, false], [2461, 7.72, false], [2462, 7.72, false], [2463, 7.72, false], [2464, 3.78, true], [2465, 3.78, true], [2466, 3.78, true], [2467, 3.78, true], [2468, 3.78, true], [2469, 3.78, true], [2470, 3.78, true], [2471, 3.78, true], [2472, 3.78, true], [2473, 3.78, true], [2474, 3.78, true], [2475, 3.78, true], [2476, 3.78, true], [2477, 0.0, true]]
function shelf(x,y,t,k){
 c.save();c.translate(x,y)
 for(let j=0;j<20;j++){
 let d=8*Math.sin(t*5+j*.72);rect(-205+j*21,81+d,21,59-d,j%3?'#d64531':orange)
 rect(-205+j*21,81+d,21,5,sun)}
 for(let j=0;j<4;j++){let X=-205+j*60;rect(X,0,59,139,'#194248');rect(X,0,59,11,acid)
 for(let a=0;a<5;a++)rect(X+7+(23*a)%38,18+(27*a)%104,12,8,'#276164')}
 c.save();c.translate(-61+144*sat(k*2),100*k*k);c.rotate(k*.8);robot(0,0,t,0);c.restore()
 c.restore()
}
function stash(x,y,t,loss){
 for(let j=0;j<14;j++){
 let p=sat((loss-j*.084)*1.8),z=j%7
 c.save();c.globalAlpha=1-p
 pearl(x+z*72,y+Math.floor(j/7)*72+3*Math.sin(t*2+j)+108*p*p,26,t+j*.4)
 c.restore()}
}
function paint(t,[src]){
 let i=clips.findIndex(([a,b])=>t>=a&&t<b),u=t-clips[i][0],col=t<22.35?acid:orange
 rect(0,0,W,H,ink);c.imageSmoothingEnabled=false
 if(i===0){
 label('THE LAST STEP',40,226,137)
 label('Fourteen pearls. No pick.',46,312,51,sun,'Italic')
 stash(77,407,t,-2)
 shelf(1016,453,t,0)
 label('20 HP    /    20 FOOD    /    0 BLAZE RODS',45,607,25,fog,'Mono')
 }else if(i===1){
 let [h,s]=u<1.7?['CRAFT','A stone pick.']:u<9.5?['SEARCH','Find a fortress.']:u<10?['CONTACT','By the lava.']:u<11?['DEFENSE','Stone sword.']:u<12?['DEFENSE','Sword broken.']:u<16.83?['THE AXE','Fight continues.']:u<17.33?['SEARCH','Back on task.']:u<18?['LAVA','Escape attempt.']:u<19.2?['RELOAD','One death.']:['RESPAWN','Empty hotbar.']
 c.drawImage(src,374,101,868,488)
 label('SURVIVAL RUN',40,139,25,col,'Mono');label(h,37,235,84,paper,'Tall','left',307)
 c.save();c.translate(193,398);c.scale(.67,.67);shelf(0,0,t,ease((u-16.94)/.7));c.restore()
 label(s,40,578,34,sun,'Italic','left',308)
 label('sillA-play.mp4',375,626,21,paper,'Mono')
 label((99+u).toFixed(2)+' s    /    1x',1240,626,21,fog,'Mono','right')
 }else if(i===2){
 label('THE FINAL HIT POINTS',38,184,99)
 label('Health by client record',44,244,36,fog,'Italic')
 let X=j=>65+j*29,Y=h=>539-h*29
 rect(X(12),284,X(25)-X(12),256,'#48292a')
 for(let h of [0,4,8])line(65,Y(h),790,Y(h),'#506272')
 for(let j=1;j<trace.length;j++){
 if(j>u*5)break
 const p=trace[j-1],q=trace[j]
 line(X(j-1),Y(p[1]),X(j),Y(p[1]),p[2]?orange:acid,5)
 line(X(j),Y(p[1]),X(j),Y(q[1]),q[2]?orange:acid,5)
 circle(X(j),Y(q[1]),3,q[2]?orange:acid,4)}
 ;[0,12,25].forEach((j,l)=>{
 let [seq,h,lava]=trace[j],color=lava?orange:acid
 label(''+seq,X(j),583,22,fog,'Mono','center')
 label(['BEFORE LAVA','IN LAVA','DEATH'][l],877,270+121*l,23,fog,'Mono')
 label(h.toFixed(2)+' HP',877,331+121*l,49,color,'Mono')})
 label('LAVA',X(12)+17,324,21,sun,'Mono')
 }else{
 label('ONE KILL. ONE DEATH.',39,194,108,paper)
 label('The fight ended. The search resumed.',45,263,42,sun,'Italic')
 label('PEARLS IN INVENTORY',46,354,24,fog,'Mono')
 label('14',39,514,162,acid)
 label('to',207,478,54,fog,'Italic')
 label('0',293,514,162,orange)
 stash(652,392,t,u-.2)
 if(u>1.9){c.save();c.globalAlpha=ease((u-1.9)*2);c.drawImage(src,145,246,190,24,598,383,627,79);c.restore()}
 label('FAIL    /    Overworld respawn',46,603,32,orange,'Mono')
 }
 label('UNIONCLEF     /     FIELD NOTES    28',40,49,22,paper,'Mono')
 label('SURVIVAL    /    FORTRESS SEARCH',1238,49,20,col,'Mono','right')
 line(40,74,1240,74,'#466173');line(40,650,1240,650,'#466173');line(40,650,40+1200*t/D,650,col,4)
 label(['RAW RESUME    /    dec15-step-latchA    /    EARLIER ASSISTANCE','ONE CONTINUOUS CLIP    /    NETHER TO OVERWORLD','CLIENT TRACE    /    RECORDS 2452 TO 2477','SERVER STATS    /    ONE ENDERMAN KILLED    /    ONE PLAYER DEATH'][i],40,692,19,fog,'Mono')
 label('3NDETZ LABS',1240,692,19,paper,'Mono','right')
}
