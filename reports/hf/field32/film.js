const c=document.querySelector('canvas').getContext('2d',{alpha:false}),W=1280,H=720,R=60,D=32
const paper='#fff6df',acid='#81f3d9',orange='#ff875f',fog='#bed2da',sun='#ffdd83',ink='#091d2b'
const sat=x=>Math.min(1,Math.max(0,x)),ease=x=>1-(1-sat(x))**4
const B='batchShaftDiag-play',C='stowShaft-play'
const clips=[[0,5,B,41,0],[5,8,B,41,1],[8,11,B,62,1],[11,15,B,64,0],[15,20,C,45,1],[20,25,C,48,0],[25,29,C,89,1],[29,32,C,92,0]]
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
const data=[[688, 681, 45, 26], [[0.49, -60.0], [0.49, -60.0], [0.49, -60.0], [0.49, -60.0], [0.49, -60.0], [0.49, -60.0], [0.49, -60.0], [0.49, -60.0], [0.49, -60.0], [0.49, -60.0], [0.49, -60.0], [0.49, -60.0], [0.49, -60.0], [0.49, -60.0], [0.49, -60.0], [0.498, -60.0], [0.503, -59.58], [0.506, -59.247], [0.508, -58.999], [0.51, -58.834], [0.512, -58.751], [0.514, -58.748], [0.515, -58.823], [0.517, -58.976], [0.518, -59.0], [0.519, -59.0], [0.519, -59.0], [0.519, -59.0], [0.519, -59.0], [0.519, -59.0], [0.519, -59.0], [0.519, -59.0], [0.519, -59.0], [0.519, -59.0], [0.519, -59.0], [0.519, -59.0], [0.519, -59.0], [0.7, -58.58], [0.7, -58.247], [0.725, -57.999], [0.774, -57.834], [0.843, -57.751], [0.932, -57.748], [1.038, -57.823], [1.16, -57.976], [1.296, -58.0], [1.547, -58.0], [1.684, -58.0], [1.759, -58.0], [1.8, -58.0], [1.822, -58.0], [1.834, -58.0], [1.841, -58.0], [1.845, -58.0], [1.845, -58.0], [1.845, -58.0], [1.845, -58.0], [1.845, -58.0], [1.845, -58.0], [1.845, -58.0], [1.845, -58.0], [1.845, -58.0]]]
function shaft(u,run){
 const p=run?Math.min(59,u*13):0,j=Math.floor(p),a=data[1][j],b=data[1][j+1]
 const x=576+144*(a[0]+(b[0]-a[0])*(p-j)),y=535-144*(60+a[1]+(b[1]-a[1])*(p-j))
 for(let i=0;i<5;i++){
 let X=432+i*144,Y=i===1?535:247
 for(let h=Y;h<610;h+=144){
 rect(X,h,142,Math.min(142,610-h),'#562934')
 for(let z=0;z<10;z++)rect(X+7+(z*51+h)%110,h+4+(z*39)%56,22,10,z%2?'#783d42':'#412636')}
 if(i!==1){rect(X,Y,142,14,acid);rect(X,Y+14,142,13,'#166563')}}
 rect(1152,281,84,329,'#a13e2d')
 for(let i=0;i<7;i++)rect(1152+12*i,274+Math.sin(u*6+i)*7,12,24,sun)
 if(p>=19){rect(576,391,142,142,'#a74638');for(let h=0;h<4;h++)line(588,408+h*32,706,408+h*32,orange,3)}
 if(p<49){block(986,193+6*Math.sin(u*6),1.38,acid);label('STEM',1048,205,20,paper,'Mono')}
 for(let i=0;i<j;i+=2){let [X,Y]=data[1][i];circle(576+X*144,535-144*(60+Y),3,sun,4)}
 c.save();c.translate(x,y);c.scale(1.42,1.42);robot(0,0,u,run?1:0);c.restore()
 label('Y -58',1040,365,24,paper,'Mono');label('Y -60',768,574,24,paper,'Mono')
}
function paint(t,[src]){
 const i=clips.findIndex(([a,b])=>t>=a&&t<b),[a,b,n,o,v]=clips[i],u=t-a,col=i>0&&i<4?orange:acid
 rect(0,0,W,H,ink);c.imageSmoothingEnabled=false
 label('UNIONCLEF     /     FIELD NOTES    32',40,49,22,paper,'Mono')
 label('STAGED TEST    /    pickup_shaft_lip',1240,49,21,col,'Mono','right')
 line(40,74,1240,74,'#466173');line(40,650,1240,650,'#466173');line(40,650,40+1200*t/D,650,col,4)
 label(i===5?'Trial 1    /    X-Y trace, slowed    /    schematic terrain':i===0?'Recreated from a survival problem    /    @get log 1':'Controlled pickup test    /    one client',40,692,20,fog,'Mono')
 label('3NDETZ LABS',1240,692,19,paper,'Mono','right')
 if(v){
 rect(371,98,874,494,col);c.drawImage(src,374,101,868,488)
 label(n+'.mp4',375,626,21,paper,'Mono');label((o+u).toFixed(2)+' s    /    1x',1240,626,21,fog,'Mono','right')
 const [k,h,l,m,q]=({1:['CONTROL 1','A WALL.','An axe.','One loose stem','two blocks up.'],2:['SAME TRIAL','STILL','A WALL.','21 seconds later.','No pickup.'],4:['RETEST 1','ONE','BLOCK','Place underfoot.','Jump to the rim.'],6:['RETEST 2','ONE','STEM','48 to 47 blocks.','14 pearls kept.']})[i]
 label(k,40,148,25,col,'Mono');label(h,40,260,90,paper,'Tall','left',303);label(l,40,356,90,col,'Tall','left',310)
 label(m,40,497,25,paper,'Mono','left',302);label(q,40,539,25,fog,'Mono','left',305)
 }else if(i===0||i===5){
 c.save();c.translate(152,165);c.scale(.79,.76);shaft(u,i===5);c.restore()
 let r=i===5
 label(r?'PILLAR':'ONE BLOCK',40,210,82,paper,'Tall','left',365)
 label(r?'THEN JUMP':'SHORT',40,298,83,acid,'Tall','left',365)
 label(r?'One block placed.':'Two blocks up.',40,430,27,paper,'Mono')
 label(r?'One normal jump.':'One log to fetch.',40,478,27,sun,'Mono')
 }else{
 let r=i===7
 label(r?'2 / 2':'0 / 2',40,286,172,col)
 label(r?'STEMS COLLECTED':'PICKUPS',42,383,60,paper,'Tall','left',490)
 label(r?'Grounded on top':'Stranded below',618,174,50,paper)
 for(let k=0;k<2;k++){
 let w=data[0][(r?2:0)+k],y=261+k*99
 label('RUN '+(k+1),620,y,24,fog,'Mono');rect(746,y-24,235*w/(r?45:688)*ease(u*3-k*.3),23,col)
 label(w+' ticks',1225,y,30,paper,'Mono','right')}
 line(40,438,1240,438,'#345365')
 label(r?'One stem each. 20 HP. Zero lava ticks.':'The planner tried a two-block step.',40,528,52,sun,'Italic')
 label(r?'Ticks from GetToDropTask to landing. Landing time only.':'Client ticks observed from GetToDropTask until trace end.',42,602,24,fog,'Mono')
 }
}
