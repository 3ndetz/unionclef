const c=document.querySelector('canvas').getContext('2d',{alpha:false}),W=1280,H=720,R=60,D=68
const paper='#fff6df',acid='#81f3d9',orange='#ff875f',fog='#bed2da',sun='#ffdd83',ink='#091d2b'
const sat=x=>Math.min(1,Math.max(0,x)),ease=x=>1-(1-sat(x))**4
const B='hillC-play',C='foodA-play'
const clips=[[0,3,B,9,1],[3,6,B,600,1],[6,9,B,641,1],[9,16,B,657,1],[16,22,C,71,1],[22,26,C,80,1],[26,29,C,514,1],[29,32,C,521,1],[32,40,C,577,1],[40,45,C,645,1],[45,49,C,655,1],[49,54,C,679,1],[54,60,C,715,1],[60,68,B,9,1]]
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
function counter(q,t,pulse){
 for(let j=0;j<14;j++){
  let a=(j-3.5)*Math.PI/7,x=208+116*Math.cos(a),y=367+116*Math.sin(a)
  if(j<q)pearl(x,y,17,t*.7+j)
  else circle(x,y,17,'#42606b')
  if(j===q-1&&pulse>=0&&pulse<.6)circle(x,y,22+26*pulse,sun,2,1-pulse)}
 label(q,205,398,117,paper,'Tall','center')
 label('OF 14',207,435,21,acid,'Mono','center')
}
const notes=[
 ['NINE PEARLS','One portal to find.','START   /   THE NETHER'],
 ['TEN MINUTES','Still on the same ledge.','PORTAL SEARCH'],
 ['THE TERRACE','No way down?','AT THE EDGE'],
 ['THE GAP','There is a way down.','THE FALL'],
 ['TRY AGAIN','Same save. Same nine.','PORTAL APPROACH'],
 ['SNOW DAY','Back for supplies.','NETHER TO OVERWORLD'],
 ['PACK A LUNCH','18 berries for the trip.','RETURN TO THE PORTAL'],
 ['BACK TO WORK','All nine still in the pack.','OVERWORLD TO NETHER'],
 ['UNDER COVER','Watch the fourth slot.','FIRST PICKUP'],
 ['BUILD UP','A pillar over lava.','CLIMB'],
 ['THE VIEW','Mind the last step.','ABOVE THE LAVA'],
 ['CONTACT','One more in the pack?','MOB DEFENSE'],
 ['HOME AGAIN','All eleven on board.','NETHER TO OVERWORLD']
]
function portal(t,u,reverse){
 c.save();c.translate(212,371)
 for(let j=0;j<20;j++){
 let a=(t*.45+j/20)%1
 c.beginPath();c.ellipse(0,0,45+82*a,66+86*a,.28*Math.sin(t*.6),0,Math.PI*2)
 c.strokeStyle=j%4?'#966bcd':'#edc3ff';c.globalAlpha=.16+.72*Math.sin(a*Math.PI);c.lineWidth=1+3*a;c.stroke()}
 c.globalAlpha=1
 let p=ease(u/2.6)
 c.translate((reverse?1:-1)*(p-.5)*140,44+Math.sin(7*t)*5);c.scale(.66,.66);robot(0,0,t,0);c.restore()
}
function routeDiagram(t,i){
 let fall=i===3?ease((t-13.25)/1.28):0
 for(let j=0;j<4;j++)block(62+54*j,371+j*20,1.17,paper)
 block(361,478,1.18,orange)
 c.save();c.translate(208+73*fall,412+119*fall);c.rotate(1.48*fall);c.scale(.81,.81);robot(0,0,t,0);c.restore()
 if(!fall){
 for(let j=0;j<6;j++){let q=((t*1.35+j/6)%1);circle(251+71*q,436+50*q*q,4,sun,2)}
 }
 label(i===3&&t>=14.5?'0 PEARLS LEFT':'9 PEARLS AT START',39,552,21,i===3&&t>=14.5?orange:fog,'Mono')
}
function result9(t){
 label('ELEVEN HOME',39,193,118,paper)
 label('Two 14-minute runs from the same save.',45,247,36,acid,'Italic')
 label('CONTROL',710,284,21,orange,'Mono','center')
 label('CANDIDATE',1055,284,21,acid,'Mono','center')
 let rows=[['Goal cancellations','133','11'],['Routes ending at the start','7,100','39'],['Pearls in the final save','0','11'],['Deaths','1','0']]
 rows.forEach(([s,x,y],j)=>{
 let h=346+j*68
 line(40,h-43,1240,h-43,'#3b5866')
 label(s,46,h,23,paper,'Mono');label(x,710,h,35,orange,'Mono','center')
 let p=ease((t-60-j*.32)/.54);c.save();c.globalAlpha=p;label(y,1055,h,35,acid,'Mono','center');c.restore()
 })
 label('OVERWORLD    /    RECOVERED TO 20 HP    /    FOOD 17    /    2 PEARLS GAINED',44,622,21,sun,'Mono')
}
function paint(t,[src]){
 const i=clips.findIndex(([a,b])=>t>=a&&t<b),[a,b,n,o]=clips[i],u=t-a,col=i<4?orange:acid
 rect(0,0,W,H,ink)
 if(i===13)result9(t)
 else{
 let [title,sub,id]=notes[i]
 if(i===3&&u>=5.5){title='NINE LOST';sub='One fatal fall.'}
 if(i===8&&u>=6){title='TEN';sub='One pearl picked up.'}
 if(i===11&&u>=3.8){title='ELEVEN';sub='The fourth slot says yes.'}
 c.imageSmoothingEnabled=false;c.drawImage(src,420,104,816,459)
 rect(420,563,816,62,'#143340')
 label(n+'.mp4',440,604,20,paper,'Mono')
 label((o+u).toFixed(2)+' s    /    1×',1216,604,19,col,'Mono','right')
 label(id,39,125,18,col,'Mono','left',360)
 label(title,36,205,83,paper,'Tall','left',360)
 label(sub,38,611,31,col,'Italic','left',355)
 if(i<4)routeDiagram(t,i)
 else if(i<8||i===12)portal(t,u,i===6||i===7)
 else if(i===9||i===10){
 let k=i===9?Math.min(5,1+Math.floor(u*1.25)):5
 for(let j=0;j<k;j++)block(184,473-36*j,1.72,j===k-1?sun:paper)
 c.save();c.translate(184,448-36*(k-1));c.scale(.64,.64);robot(0,0,t,0);c.restore()
 label('PILLAR    /    SCHEMATIC',38,560,18,fog,'Mono')
 }else{
 counter(i===8?(u>=6?10:9):(u>=3.8?11:10),t,i===8?u-6:u-3.8)
 c.drawImage(src,148,247,182,23,39,520,353,45)
 c.strokeStyle=sun;c.lineWidth=3;c.strokeRect(159,521,39,43)
 }
 if(i&&u<.21)rect(420,104,816*(1-ease(u/.21)),521,col)
 }
 label('UNIONCLEF     /     FIELD NOTES    09',40,49,22,paper,'Mono')
 label(i<4?'CONTROL    /    HILL C':i===13?'WHOLE RUNS    /    LOGS AND SAVES':'CANDIDATE    /    FOOD A',1238,49,20,col,'Mono','right')
 line(40,74,1240,74,'#466173');line(40,650,1240,650,'#466173');line(40,650,40+1200*t/D,650,col,4)
 let footer=i<5?'SAME START    /    dec15-step-hillB    /    9 PEARLS':i===13?'MEDIAN CLIENT FPS    /    17 AND 22    /    NO SPEED COMPARISON':i===12?'FINAL SAVE    /    dec15-step-foodA    /    11 PEARLS':(i===8&&u<6||i===11&&u<3.8)?'MOB ENCOUNTER    /    WATCH SLOT FOUR':i<8?'RESUPPLY    /    18 BERRIES AT THE 533 s POLL':i<11?'CHECKPOINT    /    cp1216-2245-t604    /    10 PEARLS':'CHECKPOINT    /    cp1216-2245-t688    /    11 PEARLS'
 label(footer,40,692,19,fog,'Mono');label('3NDETZ LABS',1240,692,19,paper,'Mono','right')
}
