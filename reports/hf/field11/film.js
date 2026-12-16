const c=document.querySelector('canvas').getContext('2d',{alpha:false}),W=1280,H=720,R=60,D=60
const paper='#fff6df',acid='#81f3d9',orange='#ff875f',fog='#bed2da',sun='#ffdd83',ink='#091d2b'
const sat=x=>Math.min(1,Math.max(0,x)),ease=x=>1-(1-sat(x))**4
const B='foodGate-control',C='gateEnd-play',V='foodVineSecond-play'
const clips=[[0,4,B,120,1],[4,8,B,166,1],[8,17,C,39,1],[17,22,B,120,1],[22,29,C,170,1],[29,34,B,120,1],[34,38,V,33,1],[38,44,V,95,1],[44,52,C,236,1],[52,60,B,120,1]]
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
const notes=[
 ['SO CLOSE','Get within four blocks.','CONTROL   /   APPROACH'],
 ['STILL SHORT','Even the best try missed.','CONTROL   /   SECOND VIEW'],
 ['CLOSE ENOUGH','Same 26-block approach.','CANDIDATE   /   PREPARED EXIT'],
 [],['ONE WAY OUT','One pearl. One prepared exit.','SEPARATE TRANSIT TEST'],[],
 ['MIND THE GAP','The vines don’t catch us.','CONTROL   /   FALL 01'],
 ['ONCE MORE','Same drop. Same bill.','CONTROL   /   FALL 02'],
 ['CLEAR THE GAP','Watch the far ledge.','CANDIDATE   /   JUMP']
]
function gateway(t,u,i){
 let active=i===2||i===4
 let travel=active?sat((u-(i===2?6.75:5.06))/.42):0
 c.save();c.translate(237,366)
 for(let j=0;j<20;j++){
 let q=(j/20+t*.31)%1
 c.beginPath();c.ellipse(0,0,50+56*q,76+62*q,.16*Math.sin(t*1.6)+q*.3,0,Math.PI*2)
 c.strokeStyle=j%3?'#ac80ec':'#eee8ff';c.lineWidth=j%4?1:3
 c.globalAlpha=.22+.65*Math.sin(q*Math.PI);c.stroke()}
 c.globalAlpha=1
 for(let j=0;j<32;j++){
 let x=Math.sin(6.7*j+t*.32)*Math.cos(j*2.7)*76,y=Math.cos(j*4.83+t*.73)*81
 rect(x,y,2+2*(j%3),2+2*(j%3),j%3?acid:paper)}
 c.restore()
 if(travel<1)pearl(68+165*travel,430-60*travel-70*Math.sin(travel*Math.PI),26,t)
 else circle(237,366,46+53*Math.sin(3*t)**2,acid,3)
}
function jump(t,u,i){
 let good=i===8,p=good?sat((u-3.5)/1.04):sat((u-(i===6?0:2.17))/.8)
 for(let j of [0,1,4,5])block(60+j*57,405,1.26,acid)
 for(let j=0;j<4;j++)block(116+j*57,527,1.26,'#364c5c')
 for(let j=0;j<2;j++){
 c.beginPath();for(let h=0;h<9;h++)c.lineTo(144+112*j+4*Math.sin(h*2+t),403+h*9)
 c.strokeStyle='#4bb9ad';c.lineWidth=5;c.stroke()}
 let x=111+(good?181:85)*p,y=386+(good?-360*p*(1-p):122*p*p)
 for(let j=0;j<13;j++){
 let f=j/13
 circle(111+(good?181:85)*f,386+(good?-360*f*(1-f):122*f*f),2,good?sun:orange,2)}
 c.save();c.translate(x,y);c.scale(.54,.54);robot(0,0,t,0);c.restore()
}
function sheet(i,u,t){
 if(i===3){
 label('HOW CLOSE?',42,194,116,paper)
 label('Closest distance to the gateway in blocks',46,254,39,acid,'Italic')
 let cut=382+4*121
 for(let j=0;j<3;j++){
 let h=332+j*100,v=[5.1,4.5,2][j],k=j===2?acid:orange
 label(['CONTROL 01','CONTROL 02','CANDIDATE'][j],48,h+28,37,paper)
 rect(382,h,682,29,'#233e4b');rect(382,h,121*v*ease((u-j*.2)/.8),29,k)
 label(v.toFixed(1),1126,h+29,33,k,'Mono')}
 line(cut,310,cut,572,sun,3);label('4-BLOCK LIMIT',cut,609,20,sun,'Mono','center')
 }else if(i===5){
 label('THE OTHER SIDE',42,190,115,paper)
 label('One pearl spent. Zero deaths.',46,255,42,acid,'Italic')
 let p=ease(u/2.5)
 for(let j=0;j<2;j++){
 let x=167+j*903
 for(let l=0;l<3;l++)block(x+62*(l-1),450,1.38,j?acid:sun)
 label(j?'EXIT PAD':'ENTRANCE',x,551,30,paper,'Tall','center')
 label(j?'840.5, 90, 8.5':'0.5, 78, 0.5',x,595,22,fog,'Mono','center')}
 for(let f=0;f<=p;f+=.022)circle(167+903*f,420-108*Math.sin(f*Math.PI),3,acid,2)
 pearl(167+903*p,420-108*Math.sin(p*Math.PI),23,t)
 }else{
 label('LANDED',42,190,115,paper)
 label('The follow-up check waited for touchdown.',46,250,39,acid,'Italic')
 label('CONTROL × 2',665,320,21,orange,'Mono','center');label('LANDING CHECK',1046,320,21,acid,'Mono','center')
 let rows=[['Lowest Y','−60','−51'],['Minimum HP','16','20'],['Upper ledge','Missed','Reached']]
 rows.forEach(([s,x,y],j)=>{
 let h=389+j*70
 line(45,h-46,1238,h-46,'#42606b')
 label(s,46,h,33,paper,'Tall');label(x,665,h,31,orange,'Mono','center')
 c.save();c.globalAlpha=ease((u-.24*j)/.47);label(y,1046,h,31,acid,'Mono','center');c.restore()})
 label('FINAL POSITION    /    14.62, −51, 0.34',46,612,27,sun,'Mono')
 }
}
function paint(t,[src]){
 const i=clips.findIndex(([a,b])=>t>=a&&t<b),[a,b,n,o]=clips[i],u=t-a,col=i<2||i===6||i===7?orange:acid
 rect(0,0,W,H,ink)
 if([3,5,9].includes(i))sheet(i,u,t)
 else{
 let [title,sub,id]=notes[i]
 if(i===2&&u>=7){title='PEARL AWAY';sub=u>=8?'Remote Getaway.':'Through the gateway.'}
 if(i===4&&u>=5.83){title='TOUCHDOWN';sub='The outer pad is in view.'}
 if(i===8&&u>6.25){title='FINISHED';sub='Now check the landing.'}
 c.imageSmoothingEnabled=false;c.drawImage(src,420,104,816,459)
 rect(420,563,816,62,'#143340')
 label(n+'.mp4',440,604,20,paper,'Mono')
 label((o+u).toFixed(2)+' s    /    1×',1216,604,19,col,'Mono','right')
 label(id,39,125,18,col,'Mono','left',360)
 label(title,36,205,83,paper,'Tall','left',360)
 label(sub,38,611,31,col,'Italic','left',355)
 if(i<6)gateway(t,u,i);else jump(t,u,i)
 if(i&&u<.21)rect(420,104,816*(1-ease(u/.21)),521,col)
 }
 label('UNIONCLEF     /     FIELD NOTES    11',40,49,22,paper,'Mono')
 label(i<4?'01    /    END GATEWAY    /    APPROACH':i<6?'02    /    END GATEWAY    /    TRANSIT':'03    /    VINE GAP    /    FLAT COURSE',1238,49,20,col,'Mono','right')
 line(40,74,1240,74,'#466173');line(40,650,1240,650,'#466173');line(40,650,40+1200*t/D,650,col,4)
 let footer=i<4?'CONTROLLED TEST    /    FLAT FLOOR    /    START 26 BLOCKS AWAY':i<6?'STAGED IN THE END    /    PREPARED EXIT    /    RESISTANCE ACTIVE':i===9?'gateJump.log    /    SEPARATE LANDING CHECK    /    FLAT COURSE':'CONTROLLED TEST    /    GAP BASED ON THE HILL C FALL'
 label(footer,40,692,19,fog,'Mono');label('3NDETZ LABS',1240,692,19,paper,'Mono','right')
}
