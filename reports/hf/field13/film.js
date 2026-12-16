const c=document.querySelector('canvas').getContext('2d',{alpha:false}),W=1280,H=720,R=60,D=52
const paper='#fff6df',acid='#81f3d9',orange='#ff875f',fog='#bed2da',sun='#ffdd83',ink='#091d2b'
const sat=x=>Math.min(1,Math.max(0,x)),ease=x=>1-(1-sat(x))**4
const B='groveA-wander',C='horizonA-play'
const clips=[[0,4,B,673,0],[4,8,B,673,1],[8,12,B,692,1],[12,16,B,749,1],[16,21,B,673,0],[21,25,C,71,1],[25,29,C,93,1],[29,46,C,456,1],[46,52,C,470,0]]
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
const violet='#d5a4ff'
function gate(x,y,s,t){
 c.save();c.translate(x,y);c.scale(s,s)
 c.shadowColor='#9a42ff';c.shadowBlur=22
 rect(-44,-129,88,130,'#6326a1');c.shadowBlur=0
 for(let j=0;j<20;j++){
 let q=1-((j/20+t*.31)%1),w=43*q
 c.strokeStyle=j%3?'#ac65ec':'#ecd6ff';c.lineWidth=1.5
 c.strokeRect(-w,-65-63*q,2*w,126*q)
 }
 for(let j=0;j<4;j++)for(let k=0;k<5;k++){
 if((j===1||j===2)&&k>0&&k<4)continue
 let a=(j-2)*42,b=(k-4)*42
 rect(a,b,41,41,'#201734');rect(a,b,39,4,'#805ea4');rect(a,b,4,36,'#473364')
 }
 for(let j=0;j<18;j++){let v=(t*.55+j*.69)%1;rect(Math.cos(j*11)*(42+72*v),-142*v+20*Math.sin(j),4,4,violet)}
 c.restore()
}
function world(t,u,replay){
 let x=325,y=336
 label(replay?'RESTORE THE ADDRESS':'THE LONG WAY HOME',42,183,103,paper)
 label(replay?'One checkpoint. Two destinations.':'The portal was right where we left it.',46,227,35,acid,'Italic')
 c.save();c.translate(0,43);for(let j=0;j<25;j++){
 let h=j>17?338:316
 for(let k=0;k<5;k++){let a=49+j*48,b=h+k*56
 rect(a,b,46,54,k===0?'#315361':k>2?'#142e3c':'#1c3948')
 rect(a,b,46,3,k===0?acid:'#375062')
 if((j+k*3)%7===0)rect(a+11,b+19,7,5,'#678289')
 }}
 let v=sat((u-.35)/1.9)
 line(x,311,x,310+224*v,orange,6)
 if(v>.01)circle(x,310+224*v,10,orange,4)
 rect(56,457,245,80,ink);label('BUILD TARGET',70,488,20,orange,'Mono');label('Y = −55',70,522,28,paper,'Mono')
 let z=replay?ease((u-1.6)/1.8):0
 line(x,309,x+735*z,309,acid,5)
 c.save();c.translate(x+735*z,303);c.scale(.66,.66);robot(0,0,t,0);c.restore()
 gate(1105,283,.97,t);c.restore()
 rect(677,381,521,130,ink)
 label(replay?'LAST PORTAL    /    691, 56, 714':'DISTANCE TO LAST PORTAL',705,425,23,violet,'Mono')
 label('About 150 blocks',705,491,52,paper)
}
function paint(t,[src]){
 let i=clips.findIndex(([a,b])=>t>=a&&t<b),[a,b,n,o]=clips[i],u=t-a,col=i>0&&i<4?orange:acid
 rect(0,0,W,H,ink)
 for(let x=0;x<1280;x+=40)for(let y=90;y<650;y+=40)rect(x,y,2,2,'#20404b')
 c.imageSmoothingEnabled=false
 if(i===0||i===4)world(t,u,i===4)
 else if(i===8){
 label('THE TUNNEL BILL',40,193,111,paper)
 label('Pickaxe uses, including preparation',44,253,34,fog,'Italic')
 let k=ease(u/1.1)
 ;[['IRON',226,acid],['STONE',105,orange]].forEach(([name,val,h],j)=>{
 let y=315+j*85;label(name,47,y+30,25,paper,'Mono');rect(155,y,412,35,'#253c49');rect(155,y,val*1.82*k,35,h);label(String(val),590,y+30,31,h,'Mono')
 })
 label('331 uses. One sleep.',45,554,47,sun,'Italic')
 line(710,138,710,585,'#39616e')
 for(let j=0;j<14;j++)pearl(795+j%7*63,203+Math.floor(j/7)*70,22,t+j)
 label('14 PEARLS KEPT',763,399,72,paper)
 label('20 HP    /    20 FOOD',765,453,27,acid,'Mono')
 label('Fortress search continues.',765,554,38,violet,'Italic')
 }else{
 let [title,sub,id]=i===1?['DIG DOWN','Build a new portal.','TARGET Y = −55']:i===2?['DEEPER','Still digging.','VERTICAL SHAFT']:i===3?['DEEPSLATE','Still in the Overworld.','END SAVE Y = −45.46']:i===5?['GO BACK','Use the last portal.','691, 56, 714']:i===6?['TUNNEL','Bring a spare pick.','RETURN ROUTE']:u<2.17?['BREAK OUT','Almost there.','TUNNEL EXIT']:u<4.35?['DAYLIGHT','Snow at last.','OVERWORLD']:u<6?['OBSIDIAN','Found the frame.','LAST PORTAL']:u<10.35?['IN TRANSIT','Mind the colours.','PORTAL ACTIVE']:['BACK IN','All fourteen aboard.','THE NETHER']
 label(i<4?'ORIGINAL RUN':'CHECKPOINT REPLAY',39,130,22,col,'Mono')
 label(title,36,217,89,paper,'Tall','left',324)
 label(id,39,528,23,col,'Mono','left',320)
 label(sub,39,605,32,paper,'Italic','left',320)
 if(i<4){
 for(let j=0;j<5;j++)for(let k=0;k<4;k++){
 if(j===2&&k<Math.min(4,i+Math.floor(u*.6)))continue
 block(93+51*j,278+k*48,1.04,k===0?fog:'#517487')
 }
 c.save();c.translate(195,281+Math.min(4,i-1+u*.58)*45);c.scale(.54,.54);robot(0,0,t,0);c.restore()
 }else{
 gate(200,414,1.06,t)
 if(i===7&&u>10.35)pearl(200,349,33,t)
 }
 c.drawImage(src,379,102,864,486)
 if(i===1||i===5){
 let y=i===1?63:52
 rect(395,127,825,57,'#07101b')
 c.drawImage(src,158,y,210,13,402,131,812,52)
 }
 label(n+'.mp4',380,627,21,paper,'Mono')
 label((o+u).toFixed(2)+' s    /    1×',1240,627,20,col,'Mono','right')
 }
 label('UNIONCLEF     /     FIELD NOTES    13',40,49,22,paper,'Mono')
 label('SURVIVAL    /    PORTAL MEMORY',1238,49,20,col,'Mono','right')
 line(40,74,1240,74,'#466173');line(40,650,1240,650,'#466173');line(40,650,40+1200*t/D,650,col,4)
 let footer=i===0||i===4?'SCHEMATIC    /    ORIGINAL RUN AND REPLAY DIFFER IN LENGTH':i<4?'ORIGINAL RUN    /    CONTAINS THE STARTING CHECKPOINT':i<8?'REPLAY    /    cp1217-0123-t709    /    PORTAL MEMORY RESTORED':'dec15-return-nether    /    NO ADDITIONAL DAMAGE OR DEATH'
 label(footer,40,692,19,fog,'Mono');label('3NDETZ LABS',1240,692,19,paper,'Mono','right')
}
