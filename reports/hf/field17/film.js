const c=document.querySelector('canvas').getContext('2d',{alpha:false}),W=1280,H=720,R=60,D=38
const paper='#fff6df',acid='#81f3d9',orange='#ff875f',fog='#bed2da',sun='#ffdd83',ink='#091d2b'
const sat=x=>Math.min(1,Math.max(0,x)),ease=x=>1-(1-sat(x))**4
const B='archPortal-play'
const clips=[[0,4,B,33,0],[4,9,B,33,0],[9,11,B,33,1],[11,21,B,38,1],[21,24,B,89,0],[24,32,B,89,1],[32,38,B,96,0]]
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
function map(x,y,s,t,p,around){
 c.save();c.translate(x,y);c.scale(s,s)
 for(let j=0;j<5;j++)for(let k=0;k<5;k++){
 let a=j*38-94,b=k*38-94
 if(j>0&&j<4&&k>0&&k<4){rect(a,b,38,38,'#030915');continue}
 if((j===0||j===4)&&(k===0||k===4))continue
 rect(a,b,36,36,'#226268');rect(a,b,36,5,acid);rect(a+6,b+8,24,22,'#061d28');circle(a+18,b+19,7,sun,2)
 }
 for(let j=0;j<100;j++){
 let a=j*31.7+t*.24,d=54*Math.sqrt((j*.23+t*.31)%1)
 rect(Math.cos(a)*d,Math.sin(a)*d,j%3?2:4,2,j%2?acid:paper)
 }
 let q=around?[[0,167],[115,116],[125,0],[114,-117],[0,-160]]:[[0,167],[0,0]]
 let step=sat(p)*(q.length-1),idx=Math.min(q.length-2,Math.floor(step)),f=step-idx
 let a=q[idx],b=q[idx+1],xx=a[0]+(b[0]-a[0])*f,yy=a[1]+(b[1]-a[1])*f
 c.beginPath();for(let z of q.slice(0,idx+1))c.lineTo(...z);c.lineTo(xx,yy);c.lineWidth=7;c.strokeStyle=around?sun:acid;c.stroke()
 circle(xx,yy,13,ink,8);circle(xx,yy,10,paper,8);circle(xx,yy,21+3*Math.sin(t*7),around?sun:acid,2)
 c.restore()
}
function paint(t,[src]){
 let i=clips.findIndex(([a,b])=>t>=a&&t<b),[a,b,n,o]=clips[i],u=t-a,col=i===1?orange:i===4||i===5?sun:acid
 rect(0,0,W,H,ink)
 for(let x=0;x<1280;x+=40)for(let y=90;y<650;y+=40)rect(x,y,2,2,'#20404b')
 c.imageSmoothingEnabled=false
 if(i===0||i===4){
 let around=i===4
 label(around?'GO AROUND.':'ONE PORTAL.',40,240,149,paper)
 label(around?'Same start. Different destination.':'Two very different instructions.',45,316,45,col,'Italic')
 label(around?'@goto 19 -60 0':'@goto END',45,451,58,col,'Mono')
 label(around?'Stay in the Overworld.':'Enter the End.',46,538,48,paper)
 map(966,360,1.35,t,sat((u-.35)/(around?2.2:2.6)),around)
 }else if(i===1){
 label('TWO FAILED ATTEMPTS',40,200,112,paper)
 label('@goto END',45,282,44,orange,'Mono')
 for(let j=0;j<2;j++){
 let y=381+j*98
 label('TRIAL 0'+(j+1),47,y,28,fog,'Mono');rect(257,y-27,473,25,'#28495b')
 rect(257,y-27,473*sat((u-j*1.6)/1.07),25,orange)
 label('45 s',755,y,29,paper,'Mono');label('OVERWORLD',1230,y,32,orange,'Mono','right')
 }
 label('Both trials ended on the starting side.',46,591,42,paper,'Italic')
 }else if(i===6){
 label('BOTH ORDERS FOLLOWED',42,187,111,paper)
 label('Server-confirmed destinations',44,253,41,acid,'Italic')
 ;[['COMMAND','DIMENSION','MIN HP','DEATHS'],['@goto END','the_end','20','0'],['@goto 19 -60 0','overworld','20','0']].forEach((row,j)=>{
 let y=335+j*83;line(43,y+23,1231,y+23,'#375265')
 row.forEach((v,k)=>label(v,[45,538,893,1091][k],y,j?34:22,j===0?fog:j===1?acid:sun,'Mono'))})
 label('Zero lava entries in either test.',45,603,40,paper,'Italic')
 }else{
 let around=i===5
 let [title,sub]=i===2?['THE SETUP','Active portal over lava.']:around?(u<2.64?['RESET','Same portal.']:u<7.3?['RIGHT SIDE','Leave the portal alone.']:['ARRIVED','Still in the Overworld.']):u<2.94?['STEP IN','Aim for the centre.']:u<4.2?['LOADING','Mind the stars.']:['THE END','Entry confirmed.']
 label(around?'@goto 19 -60 0':'@goto END',39,130,26,col,'Mono')
 label(title,36,211,85,paper,'Tall','left',324)
 map(194,392,.88,t,i===2?0:around?sat((u-2.67)/3.7):sat((u-1.17)/1.65),around)
 label(sub,39,605,31,paper,'Italic','left',320)
 c.drawImage(src,379,102,864,486)
 label(n+'.mp4',380,627,21,paper,'Mono')
 label((o+u).toFixed(2)+' s    /    1×',1240,627,20,col,'Mono','right')
 }
 label('UNIONCLEF     /     FIELD NOTES    17',40,49,22,paper,'Mono')
 label('STAGED TEST    /    END PORTAL',1238,49,20,col,'Mono','right')
 line(40,74,1240,74,'#466173');line(40,650,1240,650,'#466173');line(40,650,40+1200*t/D,650,col,4)
 let foot=i===1?'CONTROL LOG    /    cornerPortalUpper.log':i===0||i===4?'SCHEMATIC    /    ACTIVE 3 × 3 PORTAL    /    PREPARED FLAT COURSE':i===6?'archPortal.log    /    STAGED COURSE    /    SURVIVAL ENTRY UNVERIFIED':'OLD DEATH MESSAGE IN CHAT    /    TEST RESET BEFORE THE START'
 label(foot,40,692,19,fog,'Mono');label('3NDETZ LABS',1240,692,19,paper,'Mono','right')
}
