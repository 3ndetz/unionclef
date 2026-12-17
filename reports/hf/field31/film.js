const c=document.querySelector('canvas').getContext('2d',{alpha:false}),W=1280,H=720,R=60,D=48
const paper='#fff6df',acid='#81f3d9',orange='#ff875f',fog='#bed2da',sun='#ffdd83',ink='#091d2b'
const sat=x=>Math.min(1,Math.max(0,x)),ease=x=>1-(1-sat(x))**4
const B='latchCraft-play',C='sillCraft-play',F='stepCraft-play'
const clips=[[0,5,F,53,1],[5,10,F,95,0],[10,14.5,B,27.5,1],[14.5,17.5,B,31,0],[17.5,21.5,C,52,1],[21.5,27,F,93.5,1],[27,33,F,95,0],[33,39,F,133,1],[39,43,F,136.5,0],[43,48,F,138.5,0]]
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
const stock=[[0, 1, "FAIL"], [0, 1, "FAIL"], [2, 0, "PASS"], [2, 0, "PASS"]]
function stick(x,y,r,s,pick=false){
 c.save();c.translate(x,y);c.rotate(r);c.scale(s,s)
 rect(-8,-57,16,114,'#874830');rect(-6,-57,7,111,sun)
 if(pick){
 face([[-64,-24],[-47,-58],[-20,-72],[20,-72],[47,-58],[64,-24],[35,-43],[-35,-43]],paper,ink,3)
 rect(-37,-51,74,7,fog);rect(-9,-70,18,26,'#956044')}
 c.restore()
}
function paint(t,[src]){
 const i=clips.findIndex(([a,b])=>t>=a&&t<b),[a,b,n,o,v]=clips[i],u=t-a,col=i===2||i===3?orange:acid
 rect(0,0,W,H,ink);c.imageSmoothingEnabled=false
 const chapter=['BIRCH START','FULL PACK','CONTROL 01','CONTROL 01','RETEST 01','RETEST 02','STOCK CHECK','BATCH CRAFT','BATCH CRAFT','TEST SUITE'][i]
 label('UNIONCLEF     /     FIELD NOTES    31',40,49,22,paper,'Mono')
 label('STAGED TEST    /    '+chapter,1240,49,21,col,'Mono','right')
 line(40,74,1240,74,'#466173');line(40,650,1240,650,'#466173');line(40,650,40+1200*t/D,650,col,4)
 label(i===0?'@gamer    /    gamer_birch_start':i<7?'craft_keep_sticks    /    36 occupied slots':i<9?'craft_pack_picks    /    separate test':'stepCraft    /    40545b89',40,692,20,fog,'Mono')
 label('3NDETZ LABS',1240,692,19,paper,'Mono','right')
 function art(x,y){
 for(let j=0;j<3;j++)circle(x,y,122+j*23,'#264657',2,.82)
 for(let j=0;j<36;j++){let a=j*.17453+t*.22;line(x+146*Math.cos(a),y+146*Math.sin(a),x+156*Math.cos(a),y+156*Math.sin(a),j%3?fog:acid,2)}
 stick(x,y+18,.65+.12*Math.sin(4*t)+.85*(1-ease(u*2)),1.62,true)}
 if(i===0&&u<1.6){
 art(1006,351);label('KEEP THE',40,303,145);label('CHANGE',40,460,167,acid)
 label('Four sticks. No room.',44,555,39,sun,'Italic')
 }else if(v){
 const grid=i===2&&u<3.36||i===4&&u>=.2&&u<2.45||i===5&&u<2.27||i===7&&u<3.8
 rect(371,98,874,494,col)
 if(grid)c.drawImage(src,88,44,304,171,374,101,868,488)
 else c.drawImage(src,374,101,868,488)
 label(n+'.mp4',375,626,21,paper,'Mono');label((o+u).toFixed(2)+' s    /    1x',1240,626,21,fog,'Mono','right')
 let [l,h,p,q]=({0:['KEEP THE','CHANGE','Birch to wooden pick','Then dig for stone.'],2:['ONE PICK','MADE','Two sticks used.','Two spare.'],4:['SAND','OUT','One slot freed.','Two sticks kept.'],5:['STICKS','IN','Another full pack.','Same two spares.'],7:['ONE PICK','IN STOCK','Order two more.','Same crafting grid.']})[i]
 label(l,40,186,83,paper,'Tall','left',304);label(h,40,272,92,col,'Tall','left',304)
 if(i===4||i===5){
 for(let j=0;j<2;j++)stick(139+56*j,395+42*(1-ease(u*2-j*.35)),.62,1.35)
 }else stick(170,414,.67+.2*Math.sin(t*5),1.37,true)
 label(p,40,555,23,paper,'Mono','left',312);label(q,40,591,23,fog,'Mono','left',312)
 }else if(i===1){
 label('EVERY SLOT IS TAKEN.',40,187,94)
 label('What goes when the pick comes in?',42,241,35,sun,'Italic')
 for(let j=0;j<4;j++)stick(78+78*j,388+24*(1-ease(u*2-j*.3)),.55,1.42)
 block(632,356,3.8,sun);pearl(1038,390,84,t)
 for(let [x,h,p] of [[196,'4 STICKS','2 for the pick, 2 spare'],[632,'1 SAND BLOCK','One block in one slot'],[1038,'14 PEARLS','Kept in the pack']]){
 label(h,x,550,54,acid,'Tall','center');label(p,x,596,21,paper,'Mono','center')}
 }else if(i===3){
 c.drawImage(src,155,0,222,141,550,116,687,436)
 label('TWO STICKS',40,237,88);label('DROPPED.',40,339,88,orange,'Tall','left',484)
 label('The sand got a seat.',42,459,36,sun,'Italic')
 label('latchCraft-play.mp4    /    31.00 s    /    HOLD',550,602,21,fog,'Mono')
 }else if(i===6){
 label('WHAT STAYED IN THE PACK?',40,166,77)
 for(let [j,h] of ['TRIAL','STICKS','SAND','PICK','RESULT'].entries())label(h,[42,440,662,867,1050][j],234,24,fog,'Mono')
 stock.forEach(([s,d,r],j)=>{
 let y=311+j*90,k=j<2?orange:acid;c.save();c.globalAlpha=ease(u*1.6-j*.45)
 line(40,y-52,1240,y-52,'#284858')
 label(['Control 1','Control 2','sillCraft','stepCraft'][j],42,y,34,paper,'Mono')
 ;[s,d,1,r].forEach((value,m)=>label(value,[447,672,875,1050][m],y,46,k));c.restore()})
 }else if(i===8){
 c.drawImage(src,152,52,174,166,690,103,522,498)
 c.strokeStyle=sun;c.lineWidth=4
 ;[[311,180],[205,144],[284,95]].forEach(([x,y],j)=>{
 if(u>j*.42)c.strokeRect(690+(x-152)*3-28,103+(y-52)*3-28,56,56)})
 label('1 TO 3 PICKS',40,229,103,acid,'Tall','left',606)
 label('6 cobblestone blocks',43,314,35,paper,'Mono')
 label('4 sticks',43,370,35,paper,'Mono')
 label('Two stored. One in the output.',42,484,35,sun,'Italic','left',613)
 label('stepCraft-play.mp4    /    136.50 s    /    HOLD',42,596,21,fog,'Mono')
 }else{
 art(1006,351)
 label('10 / 10',40,335,241,acid)
 label('STAGED TESTS PASSED',42,446,72,paper,'Tall','left',762)
 label('The sand has left the building.',42,556,40,sun,'Italic')}
}
