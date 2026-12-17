const c=document.querySelector('canvas').getContext('2d',{alpha:false}),W=1280,H=720,R=60,D=32
const paper='#fff6df',acid='#81f3d9',orange='#ff875f',fog='#bed2da',sun='#ffdd83',ink='#091d2b'
const sat=x=>Math.min(1,Math.max(0,x)),ease=x=>1-(1-sat(x))**4
const B='roomGateSearch-play'
const clips=[[0,5,B,63,0],[5,14,B,63,1],[14,20,B,67.89,0],[20,26,B,70,0],[26,32,B,70,0]]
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
const trace=[[770, 82.9005], [771, 83.23024], [772, 83.55577], [773, 83.85201], [774, 84.12158], [775, 84.36689], [776, 84.59013], [777, 84.79327], [778, 84.99478], [779, 85.18208], [780, 85.35598], [781, 85.51423], [782, 85.92801], [783, 86.17942], [784, 86.43363], [785, 86.69038], [786, 86.94946], [787, 87.21066], [788, 87.47373], [789, 87.73849], [790, 87.97943], [791, 88.2239], [792, 88.4717], [793, 88.72257], [794, 89.25201], [795, 89.56452], [796, 89.87182], [797, 90.17552], [798, 90.47593], [799, 90.77306], [800, 91.04346], [801, 91.28952], [802, 91.51343], [803, 91.73554], [804, 91.956], [805, 92.18201], [806, 92.71479], [807, 93.03111], [808, 93.03111], [809, 93.34435], [810, 93.62941], [811, 93.88881], [812, 94.12486], [813, 94.33967], [814, 94.53515], [815, 94.69117], [816, 94.69117], [817, 94.7], [818, 94.7], [819, 94.68187], [820, 94.68187]]
function paint(t,[src]){
 const i=clips.findIndex(([a,b])=>t>=a&&t<b),u=t-clips[i][0]
 rect(0,0,W,H,ink);stars(t);c.imageSmoothingEnabled=false
 if(i===0){
 label('THE MISSING TICK',40,238,140,paper,'Tall','left',805)
 label('We landed twice. The test failed twice.',45,316,44,violet,'Italic')
 label('Both checks missed the last six blocks.',45,396,28,fog,'Mono')
 label('NEW TRIAL    /    CHECK EVERY TICK',45,532,29,acid,'Mono')
 ring(1030,333,135,t,violet);label('@test outer',1030,570,26,paper,'Mono','center')
 }else if(i===1){
 c.drawImage(src,379,102,864,486)
 label(u<4.81?'APPROACH':u<5?'AIM':'LANDED',39,195,82,paper,'Tall','left',315)
 ring(190,363,89,t,u<5?violet:acid)
 label(u<4.81?'Gateway ahead.':u<5?'One pearl.':'Outer pad.',42,562,37,acid,'Italic')
 label('roomGateSearch-play.mp4',380,627,21,paper,'Mono')
 label((63+u).toFixed(2)+' s    /    1x',1240,627,21,fog,'Mono','right')
 }else if(i===2){
 label('TICK 799',38,207,122)
 label('Inside the six-block zone.',45,272,46,acid,'Italic')
 label('X 90.773    Y 75.252    Z 0.849',44,340,30,paper,'Mono')
 c.drawImage(src,775,106,464,261)
 const px=j=>80+(j-770)*22,py=x=>546-(x-83)*12
 for(let j=770;j<=820;j+=10){line(px(j),390,px(j),558,'#365067');label(j+'',px(j),590,20,fog,'Mono','center')}
 for(let j=1;j<trace.length;j++){let [q,x]=trace[j],[p,y]=trace[j-1];if(j>u*19)break
 line(px(p),py(y),px(q),py(x),q<=799?violet:acid,5)}
 if(u>1.5){circle(px(799),py(90.773),14+4*Math.sin(t*6),sun,4);label('799',px(799),412,24,sun,'Mono','center')}
 label('X POSITION BY CLIENT TICK',80,421,21,paper,'Mono')
 }else if(i===3){
 label('ONE PEARL LATER',39,197,101)
 label('Outer pad verified in the End.',44,265,42,violet,'Italic')
 label('840.46, 90.00, 8.52',44,355,41,acid,'Mono')
 label('HUD task time',44,466,30,fog,'Mono');label('37.7 s',426,466,30,paper,'Mono')
 label('Runner observation',44,539,30,fog,'Mono');label('41.78 s',426,539,30,paper,'Mono')
 c.drawImage(src,648,227,592,333)
 }else{
 label('PASS',36,286,226,acid)
 label('One new trial.',46,367,55,paper,'Italic')
 label('1 pearl spent    /    0 deaths',45,452,31,paper,'Mono')
 label('Field Notes 20 still has two failed checks.',46,558,34,orange,'Italic')
 ring(998,343,155,t,acid)
 }
 label('UNIONCLEF     /     FIELD NOTES    23',40,49,22,paper,'Mono')
 label('STAGED TEST    /    END GATEWAY SEARCH',1238,49,20,acid,'Mono','right')
 line(40,74,1240,74,'#466173');line(40,650,1240,650,'#466173');line(40,650,40+1200*t/D,650,acid,4)
 label(['VISIBLE EXIT    /    GATEWAY INITIALLY READ AS void_air','PREPARED WALKWAY, GATEWAY AND LANDING PAD','CLIENT TRACE    /    APPROACH FRAME HELD FOR REFERENCE','SERVER CHECK    /    NO RETURN TO THE OVERWORLD','CONTROLLED COURSE    /    ONE CLIENT'][i],40,692,19,fog,'Mono')
 label('3NDETZ LABS',1240,692,19,paper,'Mono','right')
}
