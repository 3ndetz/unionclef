const c=document.querySelector('canvas').getContext('2d',{alpha:false}),W=1280,H=720,R=60,D=46
const paper='#fff6df',acid='#81f3d9',orange='#ff875f',fog='#bed2da',sun='#ffdd83',ink='#091d2b'
const sat=x=>Math.min(1,Math.max(0,x)),ease=x=>1-(1-sat(x))**4
const B='spanTools-play',C='roomTools-play'
const clips=[[0,5,B,42,0],[5,13.5,B,42,1],[13.5,19,B,42,0],[19,36.5,C,36,1],[36.5,40,C,52,0],[40,46,C,52,0]]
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
function wood(x,y,s){
 c.save();c.translate(x,y);c.scale(s,s)
 face([[0,-24],[48,0],[0,24],[-48,0]],'#f6d18b',ink)
 face([[0,24],[48,0],[48,52],[0,76]],'#a86833',ink)
 face([[0,24],[-48,0],[-48,52],[0,76]],'#674126',ink)
 for(let j=1;j<=3;j++)face([[0,-6*j],[12*j,0],[0,6*j],[-12*j,0]],null,'#ae743f',1.8)
 for(let j=1;j<8;j++){let v=j*6;line(v,25-v/2,v,66-v/2,'#754a28',2);line(-v,30-v/2,-v,70-v/2,'#432f23',2)}
 c.restore()
}
function path(x,y,s,t,p,win){
 c.save();c.translate(x,y);c.scale(s,s)
 for(let j=0;j<20;j++){let a=(t*25+j*37)%360;rect(a,60+(j*11)%83,20,5,j%3?orange:sun)}
 for(let j=0;j<8;j++){
 if(j>0&&j<7&&j>p)continue
 block(26+j*47,60-j*13,.98,j===7?acid:'#cd755b')
 }
 for(let j=0;j<3;j++)wood(355,-57-j*51,.71)
 let v=Math.min(win?6:2,p)
 c.save();c.translate(26+v*47,57-v*13+(win?0:105*sat(p-2)));c.scale(.67,.67);robot(0,0,t,1);c.restore()
 c.restore()
}
function paint(t,[src]){
 let i=clips.findIndex(([a,b])=>t>=a&&t<b),[a,b,n,o,v]=clips[i],u=t-a,col=i===1||i===2?orange:acid
 rect(0,0,W,H,ink)
 for(let x=0;x<1280;x+=40)for(let y=90;y<650;y+=40)rect(x,y,2,2,'#20404b')
 c.imageSmoothingEnabled=false
 if(i===0){
 label('ONE LOG, PLEASE',43,215,112,paper)
 label('@get oak_log 1',46,319,50,acid,'Mono')
 label('A perfectly ordinary errand.',45,396,40,sun,'Italic')
 label('START    /    0.5, −57, 0.5',45,532,24,fog,'Mono')
 label('32 netherrack. No oak logs.',45,596,33,paper,'Italic')
 path(691,390,1.34,t,0,true)
 }else if(i===2){
 label('THE LAST FEW TICKS',42,187,110,paper)
 label('First control attempt',44,253,38,orange,'Italic')
 ;[['SEQUENCE','X','QUEUE','PLAYER'],['43','3.192','Active','On ground'],['44','3.305','Inactive','On ground'],['47','3.366','Inactive','Falling']].forEach((row,j)=>{
 let h=322+j*73;line(43,h+20,1237,h+20,'#385566')
 row.forEach((v,k)=>label(v,[45,327,609,923][k],h,j?31:22,j?(j===3?orange:paper):fog,'Mono'))})
 label('Both controls ended with zero logs.',45,619,32,sun,'Italic')
 }else if(i===4){
 label('FOUR LOGS',42,218,122,paper)
 label('One would have done.',46,301,43,sun,'Italic')
 for(let j=0;j<4;j++)wood(95+j*123,452-24*ease((u-j*.15)/.39),1.1)
 c.drawImage(src,136,246,200,24,585,192,636,76)
 c.strokeStyle=sun;c.lineWidth=4;c.strokeRect(811,193,70,71)
 c.drawImage(src,0,221,186,11,585,342,636,38)
 label('TASK TIMER    /    13.9 s',587,468,26,acid,'Mono')
 label('roomTools-play.mp4    /    52.00 s    /    STILL',46,612,22,fog,'Mono')
 }else if(i===5){
 label('DID WE GET THE WOOD?',42,174,103,paper)
 ;[['METRIC','CONTROL 1','CONTROL 2','NEW TRIAL'],['Oak logs','0','0','4'],['Lava entries','2','2','0'],['Scored deaths','1','1','0'],['Result','FAIL','FAIL','PASS']].forEach((row,j)=>{
 let h=258+j*65;line(43,h+17,1237,h+17,'#385566')
 row.forEach((v,k)=>label(v,[45,496,769,1042][k],h,j?32:22,j?(k===0?paper:k===3?acid:orange):fog,'Mono'))})
 label('New trial    /    25 of 32 blocks left. Minimum sampled HP 20.',45,595,35,paper,'Italic')
 }else{
 let before=i===1
 let [title,sub]=before?(u<1.82?['THE PILLAR','No logs yet.']:u<3.64?['BACKING UP','Over the lava.']:u<5.45?['ON FIRE','First lava entry.']:u<6.36?['RESPAWN','One scored death.']:['IN AGAIN','Second lava entry.']):(u<1.56?['SAME START','Same command.']:u<6.25?['BRIDGING','Building over lava.']:u<10?['AT THE TREE','Oak within reach.']:u<15.26?['COLLECT','Follow the drops.']:['FINISHED','Four logs in the pack.'])
 label(before?'CONTROL   /   FIRST RUN':'NEW BUILD   /   ONE RUN',39,130,21,col,'Mono')
 label(title,36,217,88,paper,'Tall','left',324)
 let k=before?3*sat((u-1.6)/2.4):6*sat((u-1.56)/3.3)
 path(52,413,.76,t,k,!before)
 label(sub,39,605,30,paper,'Italic','left',320)
 c.drawImage(src,379,102,864,486)
 label(n+'.mp4',380,627,21,paper,'Mono')
 label((o+u*v).toFixed(2)+' s    /    1×',1240,627,20,col,'Mono','right')
 }
 label('UNIONCLEF     /     FIELD NOTES    22',40,49,22,paper,'Mono')
 label('STAGED TEST    /    mine_bridge_log',1238,49,20,col,'Mono','right')
 line(40,74,1240,74,'#466173');line(40,650,1240,650,'#466173');line(40,650,40+1200*t/D,650,col,4)
 let footer=['SCHEMATIC    /    PREPARED COURSE OVER LAVA','ORIGINAL BUILD    /    SAME PILLAR AND STARTING KIT','CLIENT TRACE    /    bridge-ticks.jsonl','75 COMMITTED TRACE ROWS    /    NO EARLY HANDOFF DETECTED','INVENTORY CHECK    /    FOUR OAK LOGS','ONE NEW BRIDGE TRIAL    /    SURVIVAL FALL AT Z 160 UNRESOLVED'][i]
 label(footer,40,692,19,fog,'Mono');label('3NDETZ LABS',1240,692,19,paper,'Mono','right')
}
