const c=document.querySelector('canvas').getContext('2d',{alpha:false}),W=1280,H=720,R=60,D=32
const paper='#fff6df',acid='#81f3d9',orange='#ff875f',fog='#bed2da',sun='#ffdd83',ink='#091d2b'
const sat=x=>Math.min(1,Math.max(0,x)),ease=x=>1-(1-sat(x))**4
const B='sillReturn-play',C='stowReturn-play'
const clips=[[0,4,B,67,0],[4,7,B,67,1],[7,10,B,243.17,1],[10,14,B,68,0],[14,17.5,C,51,1],[17.5,21,C,188,1],[21,26,C,189,0],[26,32,C,190,0]]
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
const data=[[[57, 60, 59, 0.87], [52, 55, 54, 0.91], [53, 56, 115, 0.846], [51, 54, 53, 0.91], [52, 55, 54, 0.881], [1, 5, 17, 1.006], [1, 5, 17, 1.006], [1, 7, 6, 0.804], [1, 7, 6, 0.802], [1, 7, 6, 0.803]], [[0, -0.08], [1, -0.0545], [2, 0.2961], [3, 0.4875], [4, 0.6617], [5, 0.8202], [6, 0.9067], [7, 0.954], [8, 0.9798], [9, 0.9939], [10, 1.0016], [11, 1.0058], [12, 1.0058], [13, 1.0058], [14, 1.0058], [15, 0.6784], [16, 0.4996], [17, 0.3369], [18, 0.1889], [19, 0.1081], [20, 0.064], [21, 0.0399], [22, 0.0267]]]
function paint(t,[src]){
 const i=clips.findIndex(([a,b])=>t>=a&&t<b),[a,b,n,o,v]=clips[i],u=t-a,col=i===1||i===2?orange:acid
 rect(0,0,W,H,ink);c.imageSmoothingEnabled=false
 label('UNIONCLEF     /     FIELD NOTES    34',40,49,22,paper,'Mono')
 label('STAGED TEST    /    mob_endermen_return',1240,49,21,col,'Mono','right')
 line(40,74,1240,74,'#466173');line(40,650,1240,650,'#466173');line(40,650,40+1200*t/D,650,col,4)
 let notes=['Field Notes 29 follow-up    /    controlled displacement','','','Client ticks from correction    /    five trials per build','','','Retest 1    /    X position by client tick    /    boundary at X = 1','20 grounded ticks inside the cell with movement keys up    /    start tick']
 label(v?n+'.mp4    /    '+(o+u).toFixed(2)+' s    /    1x':notes[i],40,692,19,fog,'Mono')
 label('3NDETZ LABS',1240,692,19,paper,'Mono','right')
 if(i===0){
 label('BACK BY',40,218,122);label('A WHISKER',40,346,119,acid)
 label('Move the bot 0.58 blocks.',44,470,34,paper,'Italic')
 label('When does it move back?',44,524,34,sun,'Italic')
 for(let j=0;j<9;j++){let x=730+j%3*160,y=120+Math.floor(j/3)*160
 rect(x,y,156,156,j===4?'#156062':'#153145')}
 let x=968-93*ease((u-.68)*2)
 circle(968,358,54,acid,2);line(968,358,x,358,sun,6)
 c.save();c.translate(x,430);c.scale(1.09,1.09);robot(0,0,t,0);c.restore()
 label('3 x 3 ROOF',967,181,24,acid,'Mono','center')
 label('X  0.50  to  -0.08',967,556,22,paper,'Mono','center')
 }else if(v){
 const old=i<3,which=i===1||i===4?0:2,r=data[0][which+(old?0:5)]
 c.save();c.filter=old?'brightness(160%)':'none';c.drawImage(src,374,101,868,488);c.restore()
 label((old?'CONTROL  ':'RETEST  ')+(which+1),42,161,29,col,'Mono')
 label(r[0],40,309,146,col)
 label('FIRST INPUT',42,355,29,paper,'Mono')
 label(r[1],40,500,118,paper)
 label('BACK IN CELL',42,549,29,paper,'Mono')
 label('CLIENT TICKS',42,613,21,fog,'Mono')
 label('Return requires ground contact and shelter control.',375,626,23,sun,'Italic')
 }else if(i===3){
 label('FIRST MOVEMENT INPUT',40,177,86)
 for(let j=0;j<5;j++){
 let y=245+j*69
 label('0'+(j+1),44,y,25,fog,'Mono')
 for(let k=0;k<2;k++){
 let x=k?954:124,val=data[0][j+k*5][0],h=val*12*ease(2*u-j*.27)
 rect(x,y-23,h,22,k?acid:orange)
 label(val,x+h+20,y,28,k?acid:orange,'Mono')
 }}
 label('BEFORE    /    51 to 57 ticks',124,602,27,orange,'Mono')
 label('AFTER    /    1 tick',922,602,23,acid,'Mono')
 }else if(i===6){
 label('BACK. THEN A LITTLE TOO FAR.',40,166,72)
 label('Two retests crossed the far edge. Extra jump under review.',42,220,29,sun,'Italic')
 let X=j=>112+j*48,Y=x=>525-x*226
 rect(112,Y(1),1056,226,'#113e49')
 line(112,Y(1),1170,Y(1),orange,3);line(112,Y(0),1170,Y(0),fog)
 label('1',65,Y(1)+7,24,orange,'Mono');label('0',65,Y(0)+7,24,paper,'Mono')
 for(let j of [0,5,11,17,22]){
 line(X(j),Y(1),X(j),560,'#47727c',1)
 label(j,X(j),587,23,fog,'Mono','center')}
 let pts=data[1]
 for(let j=0;j<pts.length;j++){
 let [tick,x]=pts[j];if(j>u*7.7)break
 if(j)line(X(j-1),Y(pts[j-1][1]),X(j),Y(x),acid,4)
 circle(X(j),Y(x),x>=1?7:4,x>=1?orange:paper,4)}
 if(u>1.3)label('X = 1.006',X(11),272,26,orange,'Mono','center')
 label('TICK',1194,588,18,fog,'Mono')
 }else{
 label('RETURN AND SETTLE',40,161,77)
 label('5/5 each    /    2 kills, 0 damage per trial',1240,149,22,acid,'Mono','right',535)
 for(let [j,h] of ['CLIENT TICKS','BEFORE','AFTER'].entries())label(h,[42,431,878][j],234,24,fog,'Mono')
 for(let j=0;j<3;j++){
 let y=307+j*78;line(40,y-47,1240,y-47,'#365260')
 label(['First input','Back in cell','Settled'][j],42,y,32,paper,'Mono')
 for(let k=0;k<2;k++)label(data[0].slice(k*5,k*5+5).map(r=>r[j]).join('  '),k?878:431,y,31,k?acid:orange,'Mono')}
 label('Shelter control can resume after the quiet stretch begins.',42,549,31,sun,'Italic')
 label('One cell only. Client FPS differed across builds.',42,605,23,fog,'Mono')
 }
}
