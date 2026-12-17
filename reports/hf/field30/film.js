const c=document.querySelector('canvas').getContext('2d',{alpha:false}),W=1280,H=720,R=60,D=44
const paper='#fff6df',acid='#81f3d9',orange='#ff875f',fog='#bed2da',sun='#ffdd83',ink='#091d2b'
const sat=x=>Math.min(1,Math.max(0,x)),ease=x=>1-(1-sat(x))**4
const B='stepA-play'
const clips=[[0,5,B,843,0],[5,24,B,843,1],[24,32,B,857,0],[32,39,B,857,0],[39,44,B,861,0]]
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
const trace=[[17.48, 0], [13.05, 0], [13.05, 0], [13.05, 0], [13.05, 0], [13.05, 0], [13.05, 0], [13.05, 0], [13.05, 0], [13.05, 0], [13.05, 0], [13.05, 0], [13.05, 0], [13.05, 0], [13.05, 0], [13.05, 0], [13.05, 0], [13.05, 0], [13.05, 1], [13.05, 1], [13.05, 1], [8.62, 1], [8.62, 1], [8.62, 1], [8.62, 1], [8.62, 1], [8.62, 1], [8.62, 1], [8.62, 0], [8.62, 0], [8.62, 0], [8.62, 0], [8.62, 0], [8.62, 0], [8.62, 0], [8.62, 0], [8.62, 0], [8.62, 0], [8.62, 0], [8.62, 0], [8.62, 0], [8.62, 1], [8.62, 1], [8.62, 1], [8.62, 1], [8.62, 1], [8.62, 0], [8.62, 0], [8.62, 0], [8.62, 0], [8.62, 0], [8.62, 0], [8.62, 0], [8.62, 0], [8.62, 0], [8.62, 0], [8.62, 0], [8.62, 0], [8.62, 0], [8.62, 0], [8.62, 0], [8.62, 0], [8.62, 0], [9.62, 0], [9.62, 0], [9.62, 0], [9.62, 0], [9.62, 0], [9.62, 0], [9.62, 0], [9.62, 0], [9.62, 0], [9.62, 0], [9.62, 0], [9.62, 0], [9.62, 0], [9.62, 0], [9.62, 0], [9.62, 0], [9.62, 0], [9.62, 0], [9.62, 0], [9.62, 0], [9.62, 0], [9.62, 0], [9.62, 0], [9.62, 0], [9.62, 0], [9.62, 0], [9.62, 0], [9.62, 0], [9.62, 0], [9.62, 0], [9.62, 0], [9.62, 0], [9.62, 0], [9.82, 0], [9.82, 0], [9.82, 0], [9.82, 0], [9.82, 0], [9.82, 0], [9.82, 0], [9.82, 0], [9.82, 0], [9.82, 0], [9.85, 0], [9.85, 0]]
function rim(x,y,t,k){
 c.save();c.translate(x,y)
 for(let j=0;j<20;j++){
 let d=8*Math.sin(t*5+j*.72);rect(-205+j*21,81+d,21,59-d,j%3?'#d64531':orange)
 rect(-205+j*21,81+d,21,5,sun)}
 for(let j=0;j<4;j++){let X=-205+j*60;rect(X,0,59,139,'#194248');rect(X,0,59,11,acid)
 for(let a=0;a<5;a++)rect(X+7+(23*a)%38,18+(27*a)%104,12,8,'#276164')}
 c.save();c.translate(-81+80*k,0);c.scale(1,1-k*.19);robot(0,0,t,0);c.restore()
 c.restore()
}
function orbit(x,y,t,u){
 for(let j=0;j<14;j++){
 const a=j*Math.PI/7+t*.17,k=ease(u*1.25-j*.084)
 if(!k)continue
 pearl(x+182*Math.cos(a),y+182*Math.sin(a),26*k,t+j*.45)}
 label('14',x,y+41,142,paper,'Tall','center')
 label('PEARLS',x,y+94,25,acid,'Mono','center')
}
function paint(t,[src]){
 const i=clips.findIndex(([a,b])=>t>=a&&t<b),u=t-clips[i][0],col=i===1&&u>13&&u<14.5?sun:acid
 rect(0,0,W,H,ink);c.imageSmoothingEnabled=false
 let footer=''
 if(i===0||i===4){
 const end=i===4
 label(end?'FOURTEEN OUT':'FOURTEEN IN',38,245,135,paper,'Tall','left',724)
 label(end?'The pearls stayed in the pack.':'Same save. Different route.',45,322,48,sun,'Italic')
 label(end?'19.69 HP    /    0 DEATHS':'20 HP    /    NETHER',46,438,34,acid,'Mono')
 label(end?'0 BLAZE RODS    /    FAIL':'dec15-step-latchA',46,537,31,end?orange:fog,'Mono')
 orbit(995,360,t,u)
 footer=end?'405 KNOWN CHUNKS    /    ONE OBSERVATION    /    FORTRESS SEARCH STILL OPEN':'FOLLOW-UP TO FIELD NOTES 28    /    RAW RESUME WITH EARLIER ASSISTANCE'
 }else if(i===1){
 let [h,s]=u<3?['SEARCH','Warped forest.']:u<4.2?['CONTACT','Sword drawn.']:u<5?['DEFENSE','Sword breaks.']:u<10.9?['AXE','Fight continues.']:u<13.45?['DEFENSE','Near the rim.']:u<14.5?['THE EDGE','Lava below.']:u<16?['SEARCH','Back on task.']:['DIGGING','Moving on.']
 c.drawImage(src,374,101,868,488)
 label('SURVIVAL RUN',40,139,25,col,'Mono');label(h,37,235,84,paper,'Tall','left',307)
 c.save();c.translate(193,398);c.scale(.67,.67);rim(0,0,t,ease((u-10.7)/2.5)*(1-ease((u-14.5)/2)));c.restore()
 label(s,40,578,34,sun,'Italic','left',308)
 label('stepA-play.mp4',375,626,21,paper,'Mono')
 label((843+u).toFixed(2)+' s    /    1x',1240,626,21,fog,'Mono','right')
 footer='ONE CONTINUOUS CLIP    /    SCHEMATIC AT LEFT'
 }else if(i===2){
 label('AT THE RIM',38,184,100)
 label('Second melee guard interval',44,240,38,fog,'Italic')
 const X=j=>107+j*6.45,Y=h=>488-h*10
 for(let h of [0,5,10,15,20]){line(105,Y(h),804,Y(h),'#395061');label(String(h),88,Y(h)+7,20,fog,'Mono','right')}
 for(let j=0;j<trace.length&&j<=u*26;j++){
 let [hp,s]=trace[j]
 if(j){let prev=trace[j-1][0];line(X(j-1),Y(prev),X(j),Y(prev),acid,4);line(X(j),Y(prev),X(j),Y(hp),acid,4)}
 rect(X(j)-2,505,5,22,s?sun:'#385060')}
 label('1',105,565,21,fog,'Mono');label('108',801,565,21,fog,'Mono','right')
 label('CLIENT TICKS',450,565,20,fog,'Mono','center')
 ;[['LOWEST HEALTH','8.62 HP'],['SNEAKING','15 ticks'],['LAVA CONTACT','0 ticks']].forEach(([s,v],j)=>{
 label(s,865,263+j*121,22,fog,'Mono');label(v,865,325+j*121,49,j===1?sun:acid,'Mono')})
 footer='TEAL    /    HEALTH IN HP       YELLOW    /    SNEAKING       CLIENT TRACE'
 }else{
 label('TWO DIFFERENT FIGHTS',38,179,93)
 label('Both started with fourteen pearls.',44,238,38,sun,'Italic')
 ;[['SERVER STATS','EARLIER RUN','THIS RUN'],['Endermen killed','1','1'],['Stone swords broken','1','1'],['Deaths','1','0'],['Pearls at save','0','14']].forEach((row,j)=>{
 const y=314+j*68;line(43,y+16,1236,y+16,'#385567')
 row.forEach((s,l)=>label(s,[46,657,1010][l],y,j?31:24,!j?fog:j<3||!l?paper:l===1?orange:acid,'Mono'))})
 footer='sillA AND stepA    /    DIFFERENT ROUTES    /    NO LEDGE FIX CONFIRMED'
 }
 label('UNIONCLEF     /     FIELD NOTES    30',40,49,22,paper,'Mono')
 label('SURVIVAL    /    FORTRESS SEARCH',1238,49,20,col,'Mono','right')
 line(40,74,1240,74,'#466173');line(40,650,1240,650,'#466173');line(40,650,40+1200*t/D,650,col,4)
 label(footer,40,692,19,fog,'Mono');label('3NDETZ LABS',1240,692,19,paper,'Mono','right')
}
