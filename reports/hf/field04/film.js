const c=document.querySelector('canvas').getContext('2d',{alpha:false}),W=1280,H=720,R=60,D=50
const paper='#fff6df',acid='#81f3d9',orange='#ff875f',fog='#bed2da',sun='#ffdd83',ink='#091d2b'
const sat=x=>Math.min(1,Math.max(0,x)),ease=x=>1-(1-sat(x))**4
const clips=[[0,5,'wroof',51,1],[5,9,'wfood',33,2],[9,15,'wfood',41,2],[15,20,'wfood',47,1],[20,30,'wroof',47,1],[30,34,'wroof',72,1],[34,44,'wroof',84,1],[44,50,'wroof',51,1]]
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
const scenes=[
 ['THE THIRD PEARL','Survival log','PICKUP  /  PREVIEW'],
 ['PACK A LUNCH','Back through the snow.','RETURN TO THE PORTAL'],
 ['GOING DOWN','Mind the change in climate.','PORTAL CROSSING'],
 ['LUNCH MANIFEST','Same two pearls.','NETHER ENTRY  /  SAVED DATA'],
 ['THE HUNT','Two in the bag.','TRACKING AN ENDERMAN'],
 ['A SHORT BREAK','Above a lake of lava.','WAITING OVER LAVA'],
 ['ONE MORE?','The next one hits back.','SECOND ENCOUNTER'],
 ['SAVED IN TIME','Three in the checkpoint.','PRE-DEATH SAVE  /  PLAYER DATA']
]
function paint(t,[src]){
 const i=clips.findIndex(([a,b])=>t>=a&&t<b),[a,b,n,o,v]=clips[i],u=t-a
 let [title,sub,event]=scenes[i],accent=i===6?orange:i===2?'#e4baff':acid
 let save=i===7||i===3,hero=i===0||save,hit=i===4&&u>=6.33
 if(i===4&&u>=4.2){title=hit?'THREE.':'PICK IT UP';sub=hit?'Eleven to go.':'One pearl on the ground.';event=hit?'HUNT COUNTER UPDATED':'COLLECTING THE DROP'}
 if(i===6&&u>=5){title=u<8.95?'SLAIN BY ENDERMAN':'RESPAWN';sub=u<8.95?'So much for lunch.':'Back on the grass.';event='DEATH  /  SERVER LOG'}
 rect(0,0,W,H,ink)
 c.save()
 let scale=1+.04*ease(u/5),offset=hero?150:60
 c.translate(640+offset,360);c.scale(scale,scale)
 c.imageSmoothingEnabled=false;c.drawImage(src,-640,-360,1280,720)
 c.restore()
 let veil=c.createLinearGradient(0,0,W,0)
 veil.addColorStop(0,ink);veil.addColorStop(.32,ink);veil.addColorStop(hero?.55:.405,hero?'#091d2be9':'#091d2bca');veil.addColorStop(hero?.91:.58,'#091d2b00')
 rect(0,0,W,H,veil)
 rect(0,0,W,66,ink);rect(0,647,W,73,ink)
 label('UNIONCLEF   /   FIELD NOTES    04',44,43,21,paper,'Mono')
 label('SURVIVAL     +     '+(save?'CHECKPOINT':v+'× PLAYBACK'),1235,43,20,accent,'Mono','right')
 c.save();c.translate(i===0?0:-45*(1-ease(u/.53)),0)
 label('0'+(i+1)+'   /   '+event,46,130,18,accent,'Mono')
 line(46,153,46+355*ease(u/.6),153,accent,2)
 label(title,43,hero?255:278,hero?105:98,paper,'Tall','left',hero?605:480)
 label(sub,46,hero?308:336,36,accent,'Italic','left',hero?540:460)
 c.restore()
 if(save){
 let end=i===7
 if(end){
 rect(700,66,580,581,ink)
 for(let j=0;j<14;j++){
 let a=j*Math.PI/7-Math.PI/2
 let x=968+240*Math.cos(a),y=355+240*Math.sin(a)
 if(j<3)pearl(x,y,21,t+j)
 else circle(x,y,16,'#466072',2)
 }
 pearl(968,355,146+6*Math.sin(t*2),t*.53)
 }
 label(end?'NETHER ENTRY     PRE-DEATH':'BEFORE PORTAL    NETHER ENTRY',296,373,16,fog,'Mono')
 let rows=end?[['ENDER PEARLS',2,3],['COOKED PORK',6,5],['HEALTH',20,20]]:[['RAW PORK',1,3],['COOKED PORK',0,6],['HEALTH',20,20]]
 rows.forEach(([s,x,y],k)=>{
 let h=420+k*59
 label(s,48,h,23,paper,'Mono');label(x,350,h,29,fog,'Mono','center')
 let m=ease((u-.32*k)/.7)
 line(398,h-9,398+90*m,h-9,accent,2)
 if(m>.95){face([[489,h-15],[498,h-9],[489,h-3]],accent,accent);label(y,558,h,33,accent,'Mono','center')}
 })
 label(end?'death341-1216-1630-t321':'No healing, fire resistance or mob clearing',47,595,20,sun,'Mono')
 if(!end)label('commands on this crossing.',47,622,20,sun,'Mono')
 }else if(i===0||i===4){
 let d=u-(i===0?2.33:6.33),q=d>=0?3:2
 for(let j=0;j<14;j++){
 let x=68+(j%7)*54,y=538+Math.floor(j/7)*53
 if(j<q)pearl(x,y,16,t+j)
 else circle(x,y,17,'#638294',2)
 }
 label('0'+q,44,480,148,paper);label('/ 14',186,478,76,fog)
 pearl(393,422,56+15*Math.sin(Math.PI*sat(d/.6)),t)
 if(d>0&&d<.8)circle(393,422,84+d*50,'rgba(120,255,225,'+(1-d/.8)+')',3)
 }else if(i===1||i===2){
 for(let j=0;j<9;j++){
 c.save();c.translate(202,486);c.rotate(-.53+j*.045+.06*t)
 c.beginPath();c.ellipse(j*10,0,54+j*2,106,0,0,Math.PI*2)
 c.lineWidth=2;c.strokeStyle=j%3?accent:paper;c.stroke();c.restore()}
 }else{
 let death=i===6&&u>=5
 label(death?'13:36:16 UTC':i===5?'THE NETHER':'CONTACT',45,507,75,accent)
 label(death?'tester1 was slain by Enderman':i===5?'03 PEARLS  /  14 NEEDED':'ENDERMAN  /  02',48,561,20,paper,'Mono')
 }
 line(0,648,W*t/D,648,accent,4)
 label(n+'.mp4    /    '+(o+u*v).toFixed(1)+' s',44,694,20,fog,'Mono')
 label(i===7?'CHECKPOINT  /  BEFORE DEATH':i===3?'NETHER ENTRY  /  REPLAY':'3NDETZ LABS     /     MINECRAFT',1235,694,19,paper,'Mono','right')
 if(i&&u<.32){let x=-90+1500*ease(u/.32);face([[x-100,66],[x,66],[x-85,646],[x-185,646]],accent,accent)}
}
