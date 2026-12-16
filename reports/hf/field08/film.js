const c=document.querySelector('canvas').getContext('2d',{alpha:false}),W=1280,H=720,R=60,D=64
const paper='#fff6df',acid='#81f3d9',orange='#ff875f',fog='#bed2da',sun='#ffdd83',ink='#091d2b'
const sat=x=>Math.min(1,Math.max(0,x)),ease=x=>1-(1-sat(x))**4
const B='pocketFlat-repeat',F='campFlat-pillar',P='hillA-play',C='hillB-play'
const clips=[[0,2,B,90.6,1],[2,5,F,79,1],[5,7,F,90,1],[7,11,F,103,1],[11,15,P,131,1],[15,18,P,155.5,1],[18,21,P,162,1],[21,23,C,8,1],[23,26,C,60,1],[26,30,C,108,1],[30,32,C,126,1],[32,35,C,137,1],[35,38,C,216.5,1],[38,40,C,221,1],[40,42,C,228.5,1],[42,46,C,255,1],[46,48,C,455,1],[48,55,C,462,1],[55,58,C,470.3,1],[58,64,B,90.6,1]]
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
const beats=[
 ['THREE HIGH','A short flight down.','CONTROL   /   KNOCKBACK'],
 ['ADD ONE','From three blocks to four.','TEST   /   RAISE THE PILLAR'],
 ['FIRST VISITOR','Stay on top.','TARGET ONE'],
 ['SECOND VISITOR','Two kills. No pearls.','TEST   /   ZERO DAMAGE'],
 ['THE HILL','Six pearls in the pack.','CONTROL   /   CLIMB'],
 ['IN THE OPEN','The chase leaves cover.','CONTROL   /   CONTACT'],
 ['SIX LOST','Slain by an Enderman.','CONTROL   /   ONE DEATH'],
 ['BACK TO SIX','Reload the same save.','CANDIDATE   /   LAVA BELOW'],
 ['CLIMB','Build underfoot.','CANDIDATE   /   ASCENT'],
 ['BUILD A ROOF','Leave room for the bot.','CANDIDATE   /   SHELTER'],
 ['COMPANY','Mind your head.','APPROACH'],
 ['UNDER COVER','Hold the roof line.','CONTACT'],
 ['SEVEN','One more in the bag.','FIRST PICKUP'],
 ['STAY PUT','Another visitor.','UNDER THE ROOF'],
 ['DELIVERY','He brought a block.','UNDER THE ROOF'],
 ['EIGHT','Two more than at the start.','SECOND PICKUP'],
 ['EIGHT SAVED','Zero damage at this save.','MID-RUN CHECKPOINT'],
 ['OUTSIDE','The next fight gets messy.','MOB DEFENSE'],
 ['NINE','Time to look for food.','THIRD PICKUP CONFIRMED']
]
function roof(x,y,u){
 c.save();c.translate(x,y)
 for(let j=0;j<3;j++)block(-70,44-j*35,1.66,acid)
 for(let j=0;j<9;j++){
 let a=j%3,b=Math.floor(j/3),m=ease((u-j*.18)/.5)
 if(m>0)block(-18+(a-b)*35,-111+(a+b)*17-68*(1-m),1.48*m,j===4?sun:acid)}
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
function summary(t){
 label('NINE IN THE NETHER',40,195,120,paper)
 label('Six kills. Five targets counted under cover.',45,254,38,acid,'Italic')
 const rows=[['START','6','0','0'],['MID-RUN SAVE','8','3','0'],['FINAL SAVE','9','6','4.4']]
 for(let [x,h] of [[48,'HILL B'],[480,'PEARLS'],[760,'KILLS'],[1040,'DAMAGE']])label(h,x,323,21,fog,'Mono')
 rows.forEach(([s,q,k,d],j)=>{
  let y=393+j*77,m=ease((t-58-j*.3)/.6)
  line(44,y-47,1236,y-47,'#36515f')
  label(s,48,y,37,paper,'Tall')
  c.save();c.globalAlpha=m;label(q,481,y,38,acid,'Mono');label(k,761,y,38,paper,'Mono');label(d,1041,y,38,j===2?orange:paper,'Mono')
  c.restore()
 })
 label('20 HP    /    FOOD 20    /    0 DEATHS    /    NO NEW ITEM CLASS',46,613,23,sun,'Mono')
}
function paint(t,[src]){
 let i=clips.findIndex(([a,b])=>t>=a&&t<b),[a,b,n,o]=clips[i],u=t-a
 let col=i===0||i>=4&&i<7||i===17?orange:i<4?sun:acid
 rect(0,0,W,H,ink)
 if(i===19)summary(t)
 else{
 let [title,sub,id]=beats[i]
 let count=i<6?6:i===6?(u<1.38?6:0):i<12?6:i===12&&u<1.75?6:i<15?7:i===15&&u<2.82?7:i<18?8:9
 if(i===6&&u<1.38){title="NO ROOF";sub="Nowhere to hide.";id="CONTROL   /   CONTACT"}
 if(i===12&&u<1.75||i===15&&u<2.82){title='PICKUP';sub='Watch slot four.'}
 c.imageSmoothingEnabled=false
 c.save()
 if(i<4)c.filter='brightness(148%)'
 c.drawImage(src,420,104,816,459);c.restore()
 rect(420,563,816,62,'#143340')
 label(n+'.mp4',440,604,20,paper,'Mono')
 label((o+u).toFixed(2)+' s    /    1×',1216,604,19,col,'Mono','right')
 label(id,39,125,18,col,'Mono','left',360)
 label(title,36,205,83,paper,'Tall','left',360)
 label(sub,38,611,31,col,'Italic','left',355)
 if(i<4){
  const k=i===0?0:i===1?ease((u-.35)/.7):1
  for(let j=0;j<3;j++)block(180,502-j*40,1.9,paper)
  if(k>0)block(180,382-60*(1-k),1.9*k,sun)
  c.save();let fall=i===0?ease((u-1.2)/.73):0
  c.translate(180+fall*82,400-k*42+fall*97);c.rotate(fall*1.35);c.scale(.75,.75);robot(0,0,t,0);c.restore()
  label(k>.9?'4':'3',48,462,94,col)
  label('BLOCKS',43,493,17,fog,'Mono')
 }else if(i===9||i===10||i===11||i===13||i===14){
  roof(218,413,i===9?u:3)
  label('SHELTER   /   SCHEMATIC',42,547,18,fog,'Mono')
 }else{
  counter(count,t,i===12?u-1.75:i===15?u-2.82:i===18?u:5)
  if(i===12||i===15||i===18){
   c.drawImage(src,148,247,182,23,39,520,353,45)
   c.strokeStyle=sun;c.lineWidth=3;c.strokeRect(159,521,39,43)
  }
 }
 if(i&&u<.21)rect(420,104,816*(1-ease(u/.21)),521,col)
 }
 label('UNIONCLEF     /     FIELD NOTES    08',40,49,22,paper,'Mono')
 label(i<4?'01    /    CONTROLLED PILLAR TEST':'02    /    SURVIVAL    /    NETHER',1238,49,20,col,'Mono','right')
 line(40,74,1240,74,'#466173');line(40,650,1240,650,'#466173');line(40,650,40+1200*t/D,650,col,4)
 let footer=i<4?'FLAT ARENA    /    TWO TARGETS    /    ONE CANDIDATE TRIAL':i<9?'SAME START    /    dec15-step-campRaw    /    6 PEARLS':i===16?'cp1216-2158-t300    /    8 PEARLS    /    0 DAMAGE SO FAR':i===19?'dec15-step-hillB    /    PROGRESSION CHECK FAILED':'SURVIVAL    /    DIFFERENT RUN LENGTHS    /    NO SPEED COMPARISON'
 label(footer,40,692,19,fog,'Mono');label('3NDETZ LABS',1240,692,19,paper,'Mono','right')
}
