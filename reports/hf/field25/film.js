const c=document.querySelector('canvas').getContext('2d',{alpha:false}),W=1280,H=720,R=60,D=44
const paper='#fff6df',acid='#81f3d9',orange='#ff875f',fog='#bed2da',sun='#ffdd83',ink='#091d2b'
const sat=x=>Math.min(1,Math.max(0,x)),ease=x=>1-(1-sat(x))**4
const B='firmA-play',C='latchA-play'
const clips=[[0,3,B,421,1],[3,5,B,444.5,1],[5,7,B,478,1],[7,11,B,479,0],[11,13.5,C,145,1],[13.5,15.5,C,147.5,0],[15.5,20,C,147.5,1],[20,28,C,259,1],[28,34,C,265,0],[34,36,C,856,1],[36,38,C,897,1],[38,44,C,898,0]]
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
const data=[[[0, 0.0], [30, 0.0], [97, 0.0], [131, 0.0], [198, 0.0], [232, 0.0], [278, 0.0], [343, 0.0], [383, 0.0], [473, 0.3837], [500, 0.5454], [534, 0.743], [579, 1.2784]], [[0, 0.0], [61, 0.0], [147, 0.0], [150, 0.0], [262, 0.0], [267, 0.0], [296, 0.0], [345, 0.0], [442, 0.3837], [469, 0.5454], [503, 0.743], [555, 1.2784]]]
function pick(x,y,a,s=1){
 c.save();c.translate(x,y);c.rotate(a);c.scale(s,s)
 line(-34,36,25,-24,'#783c32',15);line(-34,32,25,-28,sun,7)
 face([[-21,-42],[4,-50],[32,-43],[50,-22],[54,13],[37,-11],[13,-27]],paper,ink,3)
 c.restore()
}
function paint(t,[src]){
 const i=clips.findIndex(([a,b])=>t>=a&&t<b),[a,b,n,o,v]=clips[i],u=t-a,col=t<11||t>=34?orange:acid
 rect(0,0,W,H,ink);c.imageSmoothingEnabled=false
 let footer=''
 if(i===3){
 label('452.7 SECONDS',38,246,154,paper)
 label('Nineteen polls. One position.',46,320,49,sun,'Italic')
 label('Nether   /   563.3, 6.0, 64.3',46,401,32,fog,'Mono')
 for(let j=0;j<19;j++){let x=54+64*j;line(x,469,x,513,'#335565',3);circle(x,490,11,j<=u*8?orange:'#385262',6)}
 label('463.6 s',42,583,26,paper,'Mono');label('916.3 s',1238,583,26,paper,'Mono','right')
 footer='FIRMA    /    POSITION SAMPLES    /    RUNNER CLOCK'
 }else if(i===5){
 label('ONE STONE PICK',40,202,107)
 label('In the output slot.',45,284,45,acid,'Italic')
 c.drawImage(src,152,52,174,68,528,228,696,272)
 c.strokeStyle=sun;c.lineWidth=5;c.strokeRect(1000,343,112,112)
 pick(232,437,.18*Math.sin(u*6),2.1)
 footer='LATCHA    /    FIRST CRAFT    /    FREEZE FRAME AT 147.50 s'
 }else if(i===8){
 label('BACK IN MOTION',40,175,97)
 label('First sample over one block from the closing position',45,234,37,acid,'Italic')
 for(let j=0;j<2;j++){
 let x=46+606*j,y=532,z=data[j],m=sat((u-.12-j*1.94)/1.78)*600,k=j?sun:acid
 label('CRAFT 0'+(j+1),x,307,23,paper,'Mono')
 label(z.at(-1)[0]+' ms',x+531,307,33,k,'Mono','right')
 for(let q=0;q<4;q++)line(x+q*177,339,x+q*177,y,'#2d495b')
 line(x,y,x+531,y,fog);line(x,y-131,x+531,y-131,'#8ba4b5')
 label('1 block',x+5,y-144,18,fog,'Mono')
 for(let p=1;p<z.length;p++){let [a,b]=z[p-1],[d,e]=z[p];if(m<d)break
 line(x+a*.885,y-131*b,x+d*.885,y-131*e,k,4);circle(x+d*.885,y-131*e,4,k,4)}
 label('0',x,569,21,fog,'Mono');label('600 ms',x+531,569,21,fog,'Mono','right')
 }
 footer='CLIENT TICKS    /    TIME SINCE TABLE CLOSED    /    DISPLACEMENT IN BLOCKS'
 }else if(i===11){
 label('TWO MADE. THREE BROKEN.',40,194,108,paper,'Tall','left',1185)
 label('Two spare sticks under the second table.',46,262,42,sun,'Italic')
 ;[['PEARLS','14'],['HEALTH','20 HP'],['BLAZE RODS','0']].forEach(([s,m],j)=>{
 const x=47+400*j;line(x,332,x+366,332,'#466173');label(s,x,387,27,fog,'Mono');label(m,x,492,94,j===2?orange:paper)})
 label('FAIL    /    No new survival stage.',46,595,37,orange,'Mono')
 footer='LATCHA    /    NO DAMAGE    /    SEARCH FOR THE FORTRESS CONTINUES'
 }else{
 let first=i===0,table=i===1||i===2,late=i>=9,craft=i===4||i===7&&u<4.4
 const title=first?'TABLE FOR ONE':table?(i===1?'TABLE OPEN':'STILL OPEN'):late?'NO PICK':craft?(i===4?'CRAFT 01':'CRAFT 02'):i===6?'MINING':'MOVING'
 let caption=first?'A mining trip.':table?'Same menu.':late?'No pick equipped.':craft?'Stone pick.':i===6?'Back to work.':'On the move.'
 label(n===B?'ORIGINAL RUN':'RESUMED RUN',39,143,24,col,'Mono')
 label(title,37,229,79,paper,'Tall','left',315)
 c.drawImage(src,379,102,864,486)
 if(table){circle(198,394,93,'#335065',9);circle(198,394,93,orange,9,.2+(t-3)*.18)
 let a=t*3;line(198,394,198+71*Math.cos(a),394+71*Math.sin(a),paper,6);line(198,394,181,345,sun,6)}
 else{robot(146,474,t,0);if(!late)pick(235,390,.6*Math.sin(t*9),.94)
 line(54,481,320,481,'#55727b',3)}
 label(caption,40,579,36,sun,'Italic')
 label(n+'.mp4',380,627,21,paper,'Mono')
 label((o+u).toFixed(2)+' s    /    1x',1240,627,21,fog,'Mono','right')
 footer=first?'NETHER    /    SEARCHING FOR A FORTRESS':table?'ORIGINAL RUN    /    TWO EXCERPTS FROM THE SAME OPEN MENU':late?'LATER IN THE RESUMED RUN    /    NO PICK EQUIPPED':'FIVE-MINUTE SAVE    /    SAME WORLD, DIFFERENT ROUTE'
 }
 label('UNIONCLEF     /     FIELD NOTES    25',40,49,22,paper,'Mono')
 label('SURVIVAL    /    NETHER',1238,49,20,col,'Mono','right')
 line(40,74,1240,74,'#466173');line(40,650,1240,650,'#466173');line(40,650,40+1200*t/D,650,col,4)
 label(footer,40,692,19,fog,'Mono');label('3NDETZ LABS',1240,692,19,paper,'Mono','right')
}
