const c=document.querySelector('canvas').getContext('2d',{alpha:false}),W=1280,H=720,R=60,D=52
const paper='#fff6df',acid='#81f3d9',orange='#ff875f',fog='#bed2da',sun='#ffdd83',ink='#091d2b'
const sat=x=>Math.min(1,Math.max(0,x)),ease=x=>1-(1-sat(x))**4
const B='horizonA-fort',C='cornerA-play'
const clips=[[0,3,B,23,1],[3,7,B,30,1],[7,10,B,38,1],[10,13,B,46,1],[13,16,B,53,1],[16,17,B,143,1],[17,18,B,238.27,1],[18,19,B,333.5,1],[19,20,B,428.73,1],[20,21,B,523.97,1],[21,26,B,143,0],[26,30,C,0,0],[30,45,C,0,1],[45,52,C,14,0]]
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
const times=[539,562,586,614,656,681,706,728,754,779,802,826,851,876,900,925,948,981,1006,1029,1052,1077,1099]
function bend(x,y,s,t,p){
 c.save();c.translate(x,y);c.scale(s,s)
 for(let j=0;j<20;j++){
 let a=j*47%290,b=(j*31-t*16+1200)%130
 line(a-145,b-28,a-127,b-28,j%2?'#a4462c':'#703b2c',5)
 }
 for(let [a,b] of [[-90,-10],[-45,-32],[0,-54],[45,-76],[90,-98],[-45,12],[0,34],[45,56],[90,78]])block(a,b,.98,'#8fb1b4')
 let h=sat(p*2),v=sat(p*2-1),X=90-180*h+180*v,Y=78-88*h-88*v
 line(90,78,90-180*h,78-88*h,acid,4)
 if(v)line(-90,-10,X,Y,acid,4)
 c.save();c.translate(X,Y);c.scale(.54,.54);robot(0,0,t,0);c.restore()
 c.restore()
}
function paint(t,[src]){
 let i=clips.findIndex(([a,b])=>t>=a&&t<b),[a,b,n,o]=clips[i],u=t-a,col=i<11?orange:acid
 rect(0,0,W,H,ink)
 for(let x=0;x<1280;x+=40)for(let y=90;y<650;y+=40)rect(x,y,2,2,'#20404b')
 c.imageSmoothingEnabled=false
 if(i===10){
 label('560 SECONDS',40,218,148,paper)
 label('Twenty-three samples. Same spot.',44,295,49,orange,'Italic')
 label('X 120.5    Y 38.0    Z 82.6',1232,208,27,acid,'Mono','right')
 for(let j=0;j<times.length;j++){
 let x=66+(times[j]-539)*2.04
 line(x,366,x,505,'#264553',2)
 if(u>=j*.14){line(x,440,x,506,'#ab503a',4);circle(x,429,8,orange,5)}
 }
 line(49,506,1232,506,fog)
 label('539 s',49,566,33,paper,'Mono');label('ORIGINAL RUN CLOCK',640,566,25,fog,'Mono','center')
 label('1,099 s',1230,566,33,paper,'Mono','right')
 }else if(i===11){
 label('CHECK BOTH COLUMNS',42,190,103,paper)
 label('FastPlanner now checks for lava',45,298,39,acid,'Italic')
 label('down both sides of the corner,',45,349,39,acid,'Italic')
 label('just as Walker does.',45,400,39,acid,'Italic')
 label('FIRST TURN    /    CLIENT LOG',45,518,24,sun,'Mono')
 label('The camera starts on the bridge.',45,582,34,paper,'Italic')
 bend(956,443,1.22,t,sat((u-.35)/3))
 }else if(i===13){
 label('OFF THE BRIDGE',42,194,116,paper)
 label('68 blocks east at the 26 s sample.',46,264,42,acid,'Italic')
 for(let j=0;j<14;j++)pearl(854+(j%7)*57,142+Math.floor(j/7)*69,21,t+j)
 line(44,309,1236,309,'#446670')
 label('RETAINED SAVE   /   dec15-over-bend',45,357,25,fog,'Mono')
 label('14 PEARLS     /     20 HP',44,443,80,paper)
 label('No new damage or deaths to this save.',46,491,32,acid,'Italic')
 rect(43,527,1194,95,'#41272b')
 label('LATER IN THE SAME RUN',64,586,23,orange,'Mono')
 label('Died in lava at X 186, Z 222.',510,591,42,paper,'Italic')
 }else{
 let [title,sub]=i===0?['THE BEND','A little to the left.']:i===1?['REFUSED','Walker spots the lava.']:i===2?['NO PROGRESS','Still here.']:i===3?['TRY AGAIN','Recovery kicks in.']:i===4?['REFUSED','Same corner. Same veto.']:i<10?['STILL HERE','Lovely view, though.']:u<4?['ACROSS','Lava on both sides.']:u<6?['CANOPY','The far side.']:u<10.5?['DIG DOWN','Above the lava.']:['IN THE WOODS','Warped forest.']
 label(i<10?'ORIGINAL RUN':'RAW REPLAY',39,130,22,col,'Mono')
 label(title,36,217,89,paper,'Tall','left',324)
 if(i>=5&&i<10){
 label(o.toFixed(2),38,398,73,orange,'Mono','left',313)
 label('VIDEO TIME IN SECONDS',39,458,22,fog,'Mono')
 }else bend(188,404,.92,t,i===12?1:i===0?.34*sat(u/2):.34)
 label(sub,39,605,32,paper,'Italic','left',320)
 c.drawImage(src,379,102,864,486)
 label(n+'.mp4',380,627,21,paper,'Mono')
 label((o+u).toFixed(2)+' s    /    1×',1240,627,20,col,'Mono','right')
 }
 label('UNIONCLEF     /     FIELD NOTES    14',40,49,22,paper,'Mono')
 label('SURVIVAL    /    AROUND THE BEND',1238,49,20,col,'Mono','right')
 line(40,74,1240,74,'#466173');line(40,650,1240,650,'#466173');line(40,650,40+1200*t/D,650,col,4)
 let footer=i<10?'NETHER    /    FORTRESS SEARCH':i===10?'horizonA.log    /    CONSECUTIVE POSITION SAMPLES':i===11?'SCHEMATIC    /    cornerA-underway.log    /    23:20:55 UTC':i===12?'cp1217-0150-t634    /    SEARCH HISTORY CHANGED ON RESTORE':'ONE CROSSING    /    FORTRESS SEARCH INCOMPLETE'
 label(footer,40,692,19,fog,'Mono');label('3NDETZ LABS',1240,692,19,paper,'Mono','right')
}
