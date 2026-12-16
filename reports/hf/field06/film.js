const c=document.querySelector('canvas').getContext('2d',{alpha:false}),W=1280,H=720,R=60,D=50
const paper='#fff6df',acid='#81f3d9',orange='#ff875f',fog='#bed2da',sun='#ffdd83',ink='#091d2b'
const sat=x=>Math.min(1,Math.max(0,x)),ease=x=>1-(1-sat(x))**4
const B='packControl-play',C='packRaw-play'
const clips=[[0,3,B,35,1],[3,6,B,51,1],[6,9,B,101,1],[9,12,C,0,1],[12,19,C,6.5,1],[19,22,C,45,1],[22,26,C,90,1],[26,36,C,94,1],[36,40,C,165,1],[40,44,C,178,1],[44,50,B,35,1]]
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
const scenes=[
 ['128 BLOCKS','All in the pack.','IN HAND','NOTHING'],
 ['SAME BRIDGE','Still looking down.','FIRST STEP REJECTED','289 TIMES'],
 ['STILL HERE','The lava is patient.','FOOD LEVEL','15 TO 11'],
 ['REWIND','Same save. Same hand.','COBBLESTONE','128 BLOCKS'],
 ['USE THE POCKETS','Move blocks to the hotbar.','RESTOCKS','0 TO 5'],
 ['LAND AT LAST','A rather red beach.','FIRST-STEP REJECTIONS','289 TO 0'],
 ['PORTAL TOLL','One piglin at the door.','DAMAGE TAKEN','4.9'],
 ['GOING HOME','Five pearls on board.','DESTINATION','OVERWORLD'],
 ['THE SMOKER','One porkchop, please.','ON THE MENU','PORK'],
 ['LUNCH BREAK','Snow with a view.','FINAL FOOD LEVEL','20 / 20']
]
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
function tally(t){
 rect(0,0,W,H,ink)
 label('OFF THE BRIDGE',39,165,99,paper)
 label('Two runs from dec15-step-threeNearC',44,212,33,acid,'Italic')
 label('CONTROL',641,250,20,orange,'Mono','center')
 label('AFTER RESTOCK FIX',990,250,20,acid,'Mono','center')
 let rows=[['Bridge first-step rejections','289','0'],['All rejected queue steps','311','1'],['Cobblestone remaining','128','95'],['Final location','Nether','Overworld']]
 rows.forEach(([s,a,b],j)=>{
 let y=308+j*66,m=ease((t-44-.15*j)/.55)
 line(44,y-39,1236,y-39,'#355361')
 label(s,45,y,23,paper,'Mono')
 label(a,641,y,28,orange,'Mono','center')
 c.save();c.globalAlpha=m;label(b,990,y,28,acid,'Mono','center');c.restore()
 })
 label('The remaining rejection was a diagonal step elsewhere.',44,568,22,fog,'Mono')
 for(let j=0;j<5;j++)pearl(64+j*54,618,17,t+j)
 label('5 PEARLS     /     20 HP     /     0 DEATHS     /     4.9 DAMAGE',343,629,23,paper,'Mono')
}
function paint(t,[src]){
 let i=clips.findIndex(([a,b])=>t>=a&&t<b),[a,b,n,o]=clips[i],u=t-a
 let col=i<3||i===6?orange:acid
 rect(0,0,W,H,ink)
 if(i===10)tally(t)
 else{
 let [title,sub,id,num]=scenes[i]
 if(i===7&&u>7.95){title='DAYLIGHT';sub='And a lot of snow.'}
 c.imageSmoothingEnabled=false
 c.drawImage(src,413,97,832,468)
 rect(413,565,832,53,'#153343')
 label(n+'.mp4',430,600,20,paper,'Mono')
 label((o+u).toFixed(2)+' s    /    1×',1228,600,19,col,'Mono','right')
 c.save();c.translate(0,i===0?0:18*(1-ease(u/.39)))
 label(title,34,176,87,paper,'Tall','left',360)
 label(sub,36,220,30,col,'Italic','left',354);c.restore()
 if(i<6){
 let progress=i<4?0:i===4?u/7:1
 let x=114+progress*135
 for(let j=0;j<6;j++){
 let xx=60+j*53,yy=397+j*12
 if(j<3||j<=2+Math.ceil(progress*3))block(xx,yy,1.1,j>=3?acid:paper)
 else circle(xx,yy,15,orange,2,.81)
 }
 robot(x,398+progress*25,t,i>=4?1:0)
 if(i<3){let z=(t%1.35)/1.35;circle(219,433,16+z*28,'rgba(255,132,90,'+(1-z)+')',3)}
 }else if(i===7){
 for(let j=0;j<12;j++){
 c.save();c.translate(208,365);c.rotate(j*.055+t*.4);c.beginPath();c.ellipse(0,0,66+j*3,113,0,0,Math.PI*2);c.strokeStyle=j%3?'#af84ff':paper;c.lineWidth=2;c.stroke();c.restore()}
 for(let j=0;j<5;j++)pearl(78+j*65,363+18*Math.sin(t*3+j),18,t+j)
 }else{
 let pct=i===6?1-.245*ease((u-2.8)/.3):ease(u/2.5)
 circle(206,362,97,'#284759',17);circle(206,362,97,col,17,pct)
 label(i===6?'HP':i===8?'1':'FOOD',206,387,67,paper,'Tall','center')
 }
 label(id,39,533,18,fog,'Mono');label(num,35,613,81,col,'Tall','left',350)
 if(i&&u<.22)rect(413,97,832*(1-ease(u/.22)),521,col)
 }
 label('UNIONCLEF     /     FIELD NOTES    06',38,48,21,paper,'Mono')
 label(i<3?'CONTROL   /   NETHER':i===10?'SAVED PLAYER DATA  +  LOGS':'AFTER   /   RESTOCK FIX',1240,48,21,col,'Mono','right')
 line(38,70,1240,70,'#496171')
 line(38,651,1240,651,'#496171');line(38,651,38+1202*t/D,651,col,4)
 let footer=i<4?'START    /    dec15-step-threeNearC    /    5 PEARLS    /    20 HP':i<6?'FIRST STEP    /    X 144    Y 38    Z 101 OR 105':i===6?'ONE DAMAGE EVENT RECORDED':i===7?'OVERWORLD CONFIRMED AT THE 118 s POLL':i<10?'FINAL SAVE    /    dec15-step-packRaw':'LOW CLIENT FPS    /    NO SPEED COMPARISON'
 label(footer,38,694,19,paper,'Mono');label('3NDETZ LABS',1240,694,19,fog,'Mono','right')
}
