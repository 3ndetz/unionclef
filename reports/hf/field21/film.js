const c=document.querySelector('canvas').getContext('2d',{alpha:false}),W=1280,H=720,R=60,D=64
const paper='#fff6df',acid='#81f3d9',orange='#ff875f',fog='#bed2da',sun='#ffdd83',ink='#091d2b'
const sat=x=>Math.min(1,Math.max(0,x)),ease=x=>1-(1-sat(x))**4
const B='spanA-east',C='roomA-play',E='roomA-east'
const clips=[[0,5,B,3,0],[5,7,B,3,1],[7,9,B,121.5,1],[9,11,B,179,1],[11,13,B,297,1],[13,22,C,1,1],[22,25,C,9,0],[25,29,C,12.5,1],[29,34,C,20,1],[34,38,C,35,1],[38,48,C,9,0],[48,58,E,18,1],[58,64,E,27,0]]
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
function pack(x,y,s,t){
 c.save();c.translate(x,y);c.scale(s,s)
 for(let j=0;j<36;j++){
 let a=(j%9)*53,b=Math.floor(j/9)*53
 rect(a,b,49,49,'#234254')
 let k=ease((t-j*.052)/.28)
 if(k>0)block(a+24,b+16,.78*k,j%9===1?sun:acid)
 }c.restore()
}
function paint(t,[src]){
 let i=clips.findIndex(([a,b])=>t>=a&&t<b),[a,b,n,o,v]=clips[i],u=t-a,col=i>0&&i<5||i>=11?orange:acid
 rect(0,0,W,H,ink)
 for(let x=0;x<1280;x+=40)for(let y=90;y<650;y+=40)rect(x,y,2,2,'#20404b')
 c.imageSmoothingEnabled=false
 if(!i){
 label('MAKE ROOM',42,237,157,paper)
 label('One missing pickaxe.',45,328,47,sun,'Italic')
 label('36 / 36',44,483,122,acid)
 label('SLOTS OCCUPIED',46,558,47,paper)
 pack(667,242,1.15,t)
 label('20 HP    /    14 PEARLS',935,557,27,fog,'Mono','center')
 }else if(i===6){
 label('THERE IT IS.',45,233,128,paper)
 label('Stone pickaxe',46,320,49,acid,'Italic')
 label('CRAFTING OUTPUT',47,411,26,sun,'Mono')
 c.drawImage(src,178,65,123,54,549,186,676.5,297)
 c.strokeStyle=sun;c.lineWidth=5;c.strokeRect(1056,276,145,145)
 label('roomA-play.mp4    /    9.00 s    /    STILL',46,593,24,fog,'Mono')
 }else if(i===10){
 label('FROM THE GROUND UP',42,176,91,paper)
 label('Same starting inventory. Different observation windows.',46,235,33,acid,'Italic')
 ;[['SERVER COUNTERS','ORIGINAL','RELOAD'],['Warped stems mined','9','1'],['Warped stems collected','0','6'],['Stone picks made','0','1']].forEach((row,j)=>{
 let h=301+j*55;line(43,h+13,1235,h+13,'#385566')
 row.forEach((v,k)=>label(v,[45,731,1031][k],h,j?29:22,j?(k===2?acid:k===1?orange:paper):fog,'Mono'))})
 label('Dropped 14 granite and 22 dirt. Picked up all 22 dirt.',46,545,36,sun,'Italic')
 label('SAVE    /    dec15-room-pick    /    14 PEARLS    /    20 HP',46,610,23,paper,'Mono')
 }else if(i===12){
 label('ONE BLOCK SHORT',43,202,114,paper)
 label('A different crossing. Still unresolved.',47,271,38,orange,'Italic')
 label('X 529    /    FLOOR Y 32',47,366,25,fog,'Mono')
 label('14 → 0 pearls',48,465,52,paper,'Mono')
 label('Deaths    3,327 → 3,328',48,555,32,orange,'Mono')
 for(let j=0;j<2;j++){
 let x=808+j*239
 label('Z '+(159+j),x,188,28,paper,'Mono','center')
 if(j===0)block(x,362,4.35,'#c57564')
 else{c.save();c.setLineDash([6,6]);c.strokeStyle=orange;c.lineWidth=3;c.strokeRect(x-98,303,196,126);c.restore();label('AIR',x,381,36,orange,'Mono','center')}
 block(x,467,4.35,sun);label('LAVA',x,475,25,ink,'Mono','center')
 }
 }else{
 let [title,sub]=i===1?['STUCK','Right by the lava.']:i<5?['STILL FULL','Chasing loose drops.']:i===5?(u<1.55?['RELOAD','Same lava. Same pack.']:u<6.57?['CUT AGAIN','One more stem.']:u<8.33?['CRAFTING','Four planks. One table.']:['NEXT TASK','Search for a fortress.']):i===7?['PICK IN HAND','Back to work.']:i<11?['BRIDGING','Over the lava.']:u<5.05?['NEXT BRIDGE','A different crossing.']:u<8.08?['ON FIRE','The bot falls in.']:u<9?['LOADING','Back to spawn.']:['RESPAWN','Empty hotbar.']
 label(i<5?'ORIGINAL RUN':i===11?'LATER IN THE REPLAY':'RAW RELOAD',39,130,21,col,'Mono')
 label(title,36,217,87,paper,'Tall','left',324)
 if(i<5){pack(46,304,.64,3);label('36 / 36 SLOTS',197,507,25,orange,'Mono','center')}
 else{
 for(let j=0;j<4;j++)block(86+71*j,477-j*30,1.42,j===3&&i===11?orange:fog)
 let k=i===11?sat(u/5):i<8?.5:sat(u/4)
 c.save();c.translate(86+213*k,474-90*k+(i===11?90*sat((u-5)/.52):0));c.scale(.79,.79);robot(0,0,t,i<11||u<5?1:0);c.restore()
 }
 label(sub,39,605,30,paper,'Italic','left',320)
 c.drawImage(src,379,102,864,486)
 label(n+'.mp4',380,627,21,paper,'Mono')
 label((o+u*v).toFixed(2)+' s    /    1×',1240,627,20,col,'Mono','right')
 }
 label('UNIONCLEF     /     FIELD NOTES    21',40,49,22,paper,'Mono')
 label('SURVIVAL    /    THE NETHER',1238,49,20,col,'Mono','right')
 line(40,74,1240,74,'#466173');line(40,650,1240,650,'#466173');line(40,650,40+1200*t/D,650,col,4)
 let footer=i===0?'START    /    dec15-span-stem':i<5?'ORIGINAL CONTINUATION    /    dec15-step-spanA':i<10?'REPLAY FROM dec15-span-stem    /    SAME SAVED PLAYER':i===10?'THROUGH THE CRAFTING SAVE    /    NO NEW DAMAGE OR DEATH':i===11?'LATER BRIDGE    /    X 529    Z 160':'SAVED TERRAIN    /    LAVA AT Y 31    /    dec15-step-roomA'
 label(footer,40,692,19,fog,'Mono');label('3NDETZ LABS',1240,692,19,paper,'Mono','right')
}
