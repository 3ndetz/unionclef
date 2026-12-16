const c=document.querySelector('canvas').getContext('2d',{alpha:false}),W=1280,H=720,R=60,D=60
const paper='#fff6df',acid='#81f3d9',orange='#ff875f',fog='#bed2da',sun='#ffdd83',ink='#091d2b'
const sat=x=>Math.min(1,Math.max(0,x)),ease=x=>1-(1-sat(x))**4
const B='foodShip-play',C='gateA-play'
const clips=[[0,4,B,38,1],[4,8,B,42,1],[8,12,B,38,1],[12,15,C,12.5,1],[15,19,C,63.5,1],[19,25,B,38,1],[25,29,C,218,1],[29,32,C,223,1],[32,39,C,237,1],[39,48,C,246,1],[48,54,C,259,1],[54,60,B,38,1]]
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
function counter(q,t,pulse){
 for(let j=0;j<14;j++){
  let a=(j-3.5)*Math.PI/7,x=208+116*Math.cos(a),y=367+116*Math.sin(a)
  if(j<q)pearl(x,y,17,t*.7+j)
  else circle(x,y,17,'#42606b')
  if(j===q-1&&pulse>=0&&pulse<.6)circle(x,y,22+26*pulse,sun,2,1-pulse)}
 label(q,205,398,117,paper,'Tall','center')
 label('OF 14',207,435,21,acid,'Mono','center')
}
const notes=[
 ['TWO FRAMES','The nearest one is a display.','END SHIP FIXTURE'],
 ['KEEP WALKING','The treasure is by the chests.','COMMAND    /    @get elytra'],
 [],['ELEVEN','A pearl on the ground.','PICKUP    /    01'],
 ['TWELVE','Another by the lava.','PICKUP    /    02'],
 [],['UP WE GO','A pillar in the forest.','PILLAR'],
 ['CONTACT','One visitor below.','FIRST CONTACT'],
 ['WAIT FOR IT','The bot holds position.','UNDER COVER'],
 ['PLAN B. OR C.','Defend. Rebuild. Repeat.','MOB DEFENSE'],
 ['TOO LATE','The Enderman closes in.','LAST CONTACT']
]
function wing(x,y,t,k){
 c.save();c.translate(x,y)
 for(let s of [-1,1]){
 c.save();c.scale(s,1);c.rotate(.14*Math.sin(t*3)-.19)
 for(let j=0;j<5;j++){
 let q=1-j*.13
 face([[6,-49+j*19],[118*q,-98+j*42],[151*q,-86+j*44],[87*q,9+j*29],[19,28+j*11]],j%2?'#6da4b2':'#a3d8d1',ink,3)
 line(19,-26+j*19,110*q,-69+j*42,paper,1)}
 c.restore()}
 face([[-15,-54],[15,-54],[22,14],[0,59],[-22,14]],k,ink,3);circle(0,-16,10,ink,4)
 c.restore()
}
function card10(i,u,t){
 if(i===2){
 label('ONE PAIR OF WINGS',44,202,111,paper)
 label('The display kept its pair.',49,276,43,acid,'Italic')
 wing(993,352,t,sun)
 const rows=[['DISPLAY FRAME','FULL','FULL'],['TREASURE FRAME','FULL','EMPTY'],['INVENTORY','0','1']]
 rows.forEach(([s,x,y],j)=>{
 let h=377+j*81
 line(48,h-43,698,h-43,'#406273')
 label(s,48,h,23,fog,'Mono');label(x,393,h,29,paper,'Mono');label(y,580,h,29,acid,'Mono')})
 label('BEFORE',395,324,16,fog,'Mono');label('AFTER',580,324,16,acid,'Mono')
 label('Controlled test in the End. The survival run is separate.',46,607,23,sun,'Mono')
 return}
 let last=i===11
 label(last?'THIRTEEN, THEN ZERO':'TWO LOOSE PEARLS',40,196,108,paper)
 label(last?'The checkpoint survived. The bot didn’t.':'Two pickups. No new Enderman kills.',45,260,40,last?orange:acid,'Italic')
 const rows=last?[['Before the fight','13','0','Nether'],['After respawn','0','1','Overworld']]:[['Start','11','21','39'],['First save','12','22','39'],['Second save','13','23','39']]
 for(let [x,h] of [[48,'SNAPSHOT'],[525,'PEARLS'],[762,last?'DEATHS ADDED':'PICKUPS'],[1023,last?'DIMENSION':'KILLS']])label(h,x,323,20,fog,'Mono')
 rows.forEach(([s,q,k,d],j)=>{
 let h=393+j*72
 line(44,h-47,1236,h-47,'#36515f')
 label(s,48,h,34,paper,'Tall')
 c.save();c.globalAlpha=ease((u-j*.23)/.55)
 label(q,525,h,35,last&&j===1?orange:acid,'Mono');label(k,763,h,31,paper,'Mono');label(d,1023,h,30,paper,'Mono');c.restore()})
 if(last){
 label('death272-1216-2347-t87    /    13 pearls saved',48,544,24,acid,'Mono')
 label('cp1216-2347-t412          /    0 after respawn',48,598,24,orange,'Mono')
 }else label('Through the second save only    /    0 damage    /    1 pickaxe replaced',45,607,21,sun,'Mono')
}
function paint(t,[src]){
 const i=clips.findIndex(([a,b])=>t>=a&&t<b),[a,b,n,o]=clips[i],u=t-a,col=i<3?sun:i>=9?orange:acid
 rect(0,0,W,H,ink)
 if([2,5,11].includes(i))card10(i,u,t)
 else{
 let [title,sub,id]=notes[i]
 if(i===1&&u>=3){title='GOT THEM';sub='Wings in slot one.'} if(i===3&&u>=1.5){title='TWELVE';sub='One loose pearl collected.'}
 if(i===4&&u>=1.75){title='THIRTEEN';sub='One short of the goal.'}
 if(i===8&&u>5.1){title='MOVING OUT';id='LEAVING COVER';sub='The bot leaves cover.'}
 if(i===10&&u>=4.2){title='SLAIN';sub='The hotbar is empty.'}
 c.imageSmoothingEnabled=false;c.drawImage(src,420,104,816,459)
 rect(420,563,816,62,'#143340')
 label(n+'.mp4',440,604,20,paper,'Mono')
 label((o+u).toFixed(2)+' s    /    1×',1216,604,19,col,'Mono','right')
 label(id,39,125,18,col,'Mono','left',360)
 label(title,36,205,83,paper,'Tall','left',360)
 label(sub,38,611,31,col,'Italic','left',355)
 if(i<2){
 wing(212,379,t,sun)
 if(i===1&&u>2.65){
 c.drawImage(src,148,247,182,23,39,516,353,45)
 c.strokeStyle=sun;c.lineWidth=3;c.strokeRect(41,517,39,43)}}
 else if(i<5||i===10){
 let q=i===3?(u<1.5?11:12):i===4?(u<1.75?12:13):(u<4.2?13:0)
 counter(q,t,i===3?u-1.5:i===4?u-1.75:5)
 c.drawImage(src,148,247,182,23,39,520,353,45)
 if(i!==10){c.strokeStyle=sun;c.lineWidth=3;c.strokeRect(159,521,39,43)}
 }else{
 let k=i===6?Math.min(4,1+Math.floor(u*1.45)):4
 for(let j=0;j<k;j++)block(170,465-37*j,1.8,j===k-1?sun:paper)
 const leave=i===9?1:i===8?ease((u-5.1)/1.35):0
 if(leave>0){block(309,486,1.8,paper)};c.save();c.translate(170+leave*139,445-37*(k-1)+leave*132-35*Math.sin(leave*Math.PI));c.scale(.75,.75);robot(0,0,t,0);c.restore()
 label('PILLAR    /    SCHEMATIC',38,560,18,fog,'Mono')
 }
 if(i&&u<.21)rect(420,104,816*(1-ease(u/.21)),521,col)
 }
 label('UNIONCLEF     /     FIELD NOTES    10',40,49,22,paper,'Mono')
 label(i<3?'01    /    END SHIP TEST    /    STAGED':'02    /    SURVIVAL    /    GATE A',1238,49,20,col,'Mono','right')
 line(40,74,1240,74,'#466173');line(40,650,1240,650,'#466173');line(40,650,40+1200*t/D,650,col,4)
 let footer=i<3?'end_ship_wings    /    CONTROLLED ARENA':i<5?'START    /    cp1216-2245-t688    /    11 PEARLS':i===5?'SERVER TOTALS    /    PICKUPS AND KILLS ARE CUMULATIVE':i===11?'TWO SAVES    /    SURVIVAL IN PROGRESS':'SURVIVAL    /    AFTER THE 13-PEARL CHECKPOINT'
 label(footer,40,692,19,fog,'Mono');label('3NDETZ LABS',1240,692,19,paper,'Mono','right')
}
