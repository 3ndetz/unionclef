const c=document.querySelector('canvas').getContext('2d',{alpha:false}),W=1280,H=720,R=60,D=56
const paper='#fff6df',acid='#81f3d9',orange='#ff875f',fog='#bed2da',sun='#ffdd83',ink='#091d2b'
const sat=x=>Math.min(1,Math.max(0,x)),ease=x=>1-(1-sat(x))**4
const B='archGateSearch-play',C='spanGateSearch-play'
const clips=[[0,5,B,34,0],[5,8,B,34,1],[8,11,B,45,1],[11,14,B,56.5,1],[14,20,C,32.5,1],[20,23,C,43,1],[23,26,C,54,1],[26,39,C,62,1],[39,42,C,167,1],[42,46,C,72.667,0],[46,56,C,73.5,0]]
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
const violet='#c4abff'
function stars(t){
 for(let j=0;j<175;j++){
 let x=(j*137.1+t*2)%1280,y=83+(j*j*17.73)%551
 rect(x,y,2,2,j%2?'#284458':'#393a5f')
 }
}
function ring(x,y,r,t,active){
 c.save();c.translate(x,y)
 for(let j=0;j<5;j++){
 c.beginPath();c.ellipse(0,0,r*(1+j*.12),r*(.33+j*.13),-.32,0,Math.PI*2)
 c.strokeStyle=j===3?active:'#434f66';c.lineWidth=2;c.stroke()
 }
 for(let j=0;j<6;j++){let v=t*.6+j*1.047
 let a=Math.cos(v)*r*1.44,b=Math.sin(v)*r*1.44*.85
 rect(.95*a+.315*b-3,.95*b-.315*a-3,6,6,active)}
 pearl(0,0,r*.5,t);c.restore()
}
function paint(t,[src]){
 let i=clips.findIndex(([a,b])=>t>=a&&t<b),[a,b,n,o,v]=clips[i],u=t-a,col=i<4||i===10?orange:acid
 rect(0,0,W,H,ink);stars(t)
 c.imageSmoothingEnabled=false
 if(i===0){
 label('WRONG EXIT',39,263,183,paper)
 label('Find the outer islands.',46,343,55,violet,'Italic')
 label('@test outer',45,451,45,acid,'Mono')
 label('Start   /   −47.5, 74, 0.5',45,540,27,fog,'Mono')
 ring(986,347,145,t,violet)
 label('GATEWAY    /    96, 75, 0',985,590,23,paper,'Mono','center')
 }else if(i===10){
 label('TWO LANDINGS. TWO FAILS.',39,185,104,paper)
 label('Neither trial logged a position within six blocks.',45,247,36,orange,'Italic')
 ;[['TRIAL','PEARLS SPENT','DEATHS','POLL TIME','OVERALL'],['01','1','0','40.52 s','FAIL'],['02','1','0','41.25 s','FAIL']].forEach((row,j)=>{
 let h=323+j*78;line(43,h+19,1237,h+19,'#385566')
 row.forEach((v,k)=>label(v,[45,212,538,750,1065][k],h,j?33:22,j?(k===4?orange:acid):fog,'Mono'))})
 label('Outer pad    /    840.5, 90, 8.5',44,584,34,paper,'Mono')
 }else{
 let [title,sub]=[['',''],['THE FOUNTAIN','The visible exit.'],['THE CREDITS','Wrong destination.'],['STILL HERE','One pearl left.'],['SEARCH','Gateway out of sight.'],['CLIMB','Up the pillar.'],['LOOK AROUND','A caged crystal.'],['APPROACH','Gateway in view.'],['REPEAT','Same outer pad.'],['AT THE GATE','The camera caught it.']][i]
 if(i===7&&u<.85){title='SEARCH';sub='Checking sites.'}
 if(i===7&&u>10.62){title='ONE PEARL';sub='Target at 96, 75, 0.'}
 if(i===7&&u>=11.22){title='LANDED';sub='Outer pad reached.'}
 label(i<4?'CONTROL':i===8?'TRIAL 02':i===9?'TRIAL 01   /   STILL':'TRIAL 01',39,130,22,col,'Mono')
 label(title,36,217,85,paper,'Tall','left',324)
 ring(190,372,89,t,col)
 label(i<4?'EXIT FOUNTAIN':i===8||i===7&&u>=11.22?'840.5, 90, 8.5':'96, 75, 0',192,517,24,col,'Mono','center')
 label(sub,39,605,30,paper,'Italic','left',320)
 c.drawImage(src,379,102,864,486)
 if(i===9){
 c.strokeStyle=sun;c.lineWidth=4;c.strokeRect(748,313,125,124)
 rect(471,151,684,79,'#0b1120')
 c.drawImage(src,298,31,98,12,544,157,539,66)
 }
 label(n+'.mp4',380,627,21,paper,'Mono')
 label((o+u*v).toFixed(2)+' s    /    '+(v?'1×':'STILL'),1240,627,20,col,'Mono','right')
 }
 label('UNIONCLEF     /     FIELD NOTES    20',40,49,22,paper,'Mono')
 label('STAGED TEST    /    END GATEWAY SEARCH',1238,49,20,col,'Mono','right')
 line(40,74,1240,74,'#466173');line(40,650,1240,650,'#466173');line(40,650,40+1200*t/D,650,col,4)
 let footer=i===10?'RUNNER OBSERVATION TIMES    /    BOTH CHECKS FAILED':i===9?'VIDEO EVIDENCE    /    NO POSITION SAMPLE WITHIN SIX BLOCKS':i<4?'VISIBLE EXIT    /    INITIAL GATEWAY READS void_air':i<7?'PREPARED EXIT, WALKWAY AND GATEWAY    /    RESISTANCE ACTIVE':'PREPARED LANDING PAD    /    RESISTANCE ACTIVE'
 label(footer,40,692,19,fog,'Mono');label('3NDETZ LABS',1240,692,19,paper,'Mono','right')
}
