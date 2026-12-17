const c=document.querySelector('canvas').getContext('2d',{alpha:false}),W=1280,H=720,R=60,D=50
const paper='#fff6df',acid='#81f3d9',orange='#ff875f',fog='#bed2da',sun='#ffdd83',ink='#091d2b'
const sat=x=>Math.min(1,Math.max(0,x)),ease=x=>1-(1-sat(x))**4
const B='porchNeighbour-play',P='cornerMixed-play',C='archMixed-play'
const clips=[[0,4,B,51.81,0],[4,9,B,51.5,1],[9,12,B,54.18,0],[12,16,P,60,1],[16,20,P,62.17,0],[20,26,C,35,1],[26,30,C,46,1],[30,36,C,51.5,1],[36,42,C,59,1],[42,50,C,64.66,0]]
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
function pulse(x,y,w,t,k){
 c.save();c.beginPath();c.rect(x,y-80,w,160);c.clip()
 c.beginPath()
 for(let j=0;j<w;j++){let v=((j-t*132)%155+155)%155
 let a=(v<13?Math.sin(v*.24)*9:v>50&&v<60?(v-50)*-1:v>=60&&v<72?(v-60)*5-10:v>=72&&v<84?50-(v-72)*6:v>=84&&v<96?(v-96)*1.84:v>110&&v<143?Math.sin((v-110)*.095)*12:0)
 c.lineTo(x+j,y-a)}
 c.strokeStyle=k;c.lineWidth=4;c.stroke();c.restore()
}
function drawshot(src,x,y,w,h,night){
 c.save();if(night)c.filter='brightness(290%)'
 c.drawImage(src,x,y,w,h);c.restore()
}
function paint(t,[src]){
 let i=clips.findIndex(([a,b])=>t>=a&&t<b),[a,b,n,o]=clips[i],u=t-a,col=i===1||i===2?orange:i===3||i===4?sun:acid
 rect(0,0,W,H,ink)
 for(let x=0;x<1280;x+=40)for(let y=90;y<650;y+=40)rect(x,y,2,2,'#20404b')
 c.imageSmoothingEnabled=false
 if(i===0){
 label('GOOD NEIGHBOURS',41,215,110,paper)
 label('Two Endermen. One bystander.',45,289,41,acid,'Italic')
 label('NEUTRAL ZOMBIFIED PIGLIN',45,386,26,fog,'Mono')
 label('20 HP',44,541,137,paper)
 pulse(345,492,354,t,acid)
 c.drawImage(src,295,54,151,154,775,111,450,459)
 rect(775,570,450,58,'#144357');label('BEFORE    /    51.81 s',1000,608,22,acid,'Mono','center')
 }else if(i===9){
 label('NEIGHBOUR HEALTH',42,186,102,paper)
 label('All five trials started at 20 HP.',44,246,36,acid,'Italic')
 ;[['VERSION','FIRST','REPEAT'],['Control','13.42','14.36'],['Intermediate','19.06','19.06'],['Final','20.00','Untested']].forEach((row,j)=>{
 let h=316+j*73,k=[fog,orange,sun,acid][j]
 line(44,h+19,1235,h+19,'#385566')
 label(row[0],47,h,j?31:22,j?paper:fog,'Mono')
 for(let m of [1,2]){
 let x=m===1?476:882
 if(j&&row[m]!=='Untested'){
 rect(x,h-21,187,17,'#264354')
 rect(x,h-21,187*(+row[m])/20*ease((u-.17*j)/.55),17,k)
 }
 label(row[m],x+337,h,j?30:22,k,'Mono','right')
 }})
 label('Two kills under cover. Zero player damage in every trial.',45,622,32,paper,'Italic')
 }else{
 let still=i===2||i===4,night=i===3||i===4
 let [title,sub]=i===1?['BOTH FLASH','Watch the right side.']:i===2?['13.42 HP','First control result.']:i===3?['CLOSER','One flash remains.']:i===4?['19.06 HP','The repeat matched.']:i===5?['RIGHT HERE','Same neutral neighbour.']:i===6?['THE TURN','Now look to the left.']:i===8&&u>3.1?['ON THE FLOOR','Zero pearls at the check.']:['STILL AT 20','Only the target flashes.']
 label(i<=2?'CONTROL':night?'INTERMEDIATE':'FINAL   /   ONE TRIAL',39,130,21,col,'Mono')
 label(title,36,217,87,paper,'Tall','left',324)
 if(i===8&&u>3.1)pearl(191,387,84,t)
 else{
 pulse(40,360,301,t,col)
 label('NEIGHBOUR HP',39,463,22,fog,'Mono')
 label(i<=2?'20 → 13.42':night?'20 → 19.06':'20 → 20',38,531,46,col,'Mono','left',321)
 }
 label(sub,39,605,30,paper,'Italic','left',320)
 drawshot(src,379,102,864,486,night)
 if(still){c.strokeStyle=col;c.lineWidth=4;c.strokeRect(930,206,251,264)}
 label(n+'.mp4',380,627,21,paper,'Mono')
 label((o+u*clips[i][4]).toFixed(2)+' s    /    '+(still?'STILL':'1×'),1240,627,20,col,'Mono','right')
 }
 label('UNIONCLEF     /     FIELD NOTES    18',40,49,22,paper,'Mono')
 label('STAGED TEST    /    mob_endermen_neighbour',1238,49,20,col,'Mono','right')
 line(40,74,1240,74,'#466173');line(40,650,1240,650,'#466173');line(40,650,40+1200*t/D,650,col,4)
 let footer=i===0?'porchNeighbour-play.mp4    /    CROPPED STILL':i===9?'SERVER READINGS    /    STAGED COURSE ONLY':i===3||i===4?'NIGHT FOOTAGE BRIGHTENED    /    START AND END HP':'STATIONARY NEIGHBOUR    /    START AND END HP'
 label(footer,40,692,19,fog,'Mono');label('3NDETZ LABS',1240,692,19,paper,'Mono','right')
}
