const c=document.querySelector('canvas').getContext('2d',{alpha:false}),W=1280,H=720,R=60,D=56
const paper='#fff6df',acid='#81f3d9',orange='#ff875f',fog='#bed2da',sun='#ffdd83',ink='#091d2b'
const sat=x=>Math.min(1,Math.max(0,x)),ease=x=>1-(1-sat(x))**4
const B='gateMine-play',P='porchMine-play',C='cornerMine-play'
const clips=[[0,4.5,B,18,1],[4.5,10,P,39.8,1],[10,16,B,18,0],[16,25,B,170,1],[25,30,P,116,1],[30,35,P,138,1],[35,47.5,C,39,1],[47.5,56,C,51,0]]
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
function tool(x,y,s,r,wood=false){
 c.save();c.translate(x,y);c.rotate(r);c.scale(s,s)
 c.lineJoin='round'
 line(0,40,0,-52,'#341f1e',19);line(0,39,0,-54,'#ce8147',12);line(-3,39,-3,-50,sun,3)
 face([[-67,-18],[-48,-48],[-12,-59],[12,-59],[48,-48],[67,-18],[39,-31],[11,-36],[-11,-36],[-39,-31]],wood?'#dca366':'#b3d2db',ink,4)
 line(-45,-46,-6,-55,paper,4);line(6,-55,45,-46,paper,4)
 rect(-10,-62,20,30,'#586974');rect(-6,-57,12,16,wood?sun:acid);c.restore()
}
function badge(i,t,u){
 if(i===0){
 let a=u*3
 for(let j=0;j<20;j++){let v=a-j*.11;rect(192+116*Math.cos(v),380+70*Math.sin(v),5,5,'#49647b')}
 tool(192+103*Math.cos(a),380+63*Math.sin(a),.84,a,true)
 block(192,368,1.19,sun)
 }else if(i===4||i===5){
 circle(192,371,103,fog,3)
 for(let j=0;j<12;j++){let a=j*.523599;line(192+89*Math.cos(a),371+89*Math.sin(a),192+100*Math.cos(a),371+100*Math.sin(a),fog,4)}
 let a=t*3;line(192,371,192+78*Math.cos(a),371+78*Math.sin(a),orange,5)
 tool(192,386,.95,i===4?0:Math.sin(u*9)*.35)
 }else if(i===3&&u>.65&&u<2.6){
 let v=sat((u-.65)/.55)
 for(let j=0;j<12;j++){let r=j*2.39;rect(185+Math.cos(r)*100*v,365+Math.sin(r)*95*v,15,12,j%3?fog:orange)}
 label('SNAP',192,407,79,orange,'Tall','center')
 }else if(i===6&&u>=3&&u<7||i===3&&u>=2.6&&u<4.8){
 for(let j=0;j<9;j++){
 let a=99+(j%3)*66,b=270+Math.floor(j/3)*66
 rect(a,b,62,62,'#1c3e4e')
 if(j<3)block(a+31,b+22,.8,fog)
 if(j===4||j===7)line(a+20,b+43,a+42,b+16,sun,9)
 }
 }else{
 let moving=i===1||i===6&&u>7||i===3&&u>4.8
 block(158,424,1.85,fog)
 tool(201,357,1.25,moving?.66+Math.sin(t*12)*.87:.7)
 if(!moving){rect(92,484,200,9,'#354759');rect(92,484,9,9,orange)}
 }
}
function chart(last,u){
 label(last?'ONE PICK MADE. NONE BROKEN.':'TWO BLOCKS OF SAND.',42,174,90,paper)
 label(last?'Five ore blocks mined. Four coal in the pack.':'Ten drops. Ten pickups. Same sand.',44,235,38,acid,'Italic')
 let rows=last?[['Stone picks made',1,1],['Stone picks broken',1,0],['Sand drops',10,0],['Sand pickups',8,0],['Wooden pick drops',5,0]]:[['Ore blocks mined',5,5],['Sand drops',10,0],['Sand pickups',10,0],['Wooden pick drops',6,0]]
 label('CONTROL',638,292,21,orange,'Mono')
 label(last?'FINAL':'AFTER',978,292,21,acid,'Mono')
 rows.forEach(([l,a,b],j)=>{
 let y=343+j*(last?54:69)
 line(44,y-35,1234,y-35,'#385566')
 label(l,46,y,26,paper,'Mono')
 for(let [x,v,k] of [[638,a,orange],[978,b,acid]]){
 rect(x,y-18,162,12,'#243f4e')
 rect(x,y-18,16.2*v*ease((u-.11*j)/.55),12,k)
 label(String(v),x+233,y,30,k,'Mono','right')
 }})
 label(last?'One screen cooldown released. Zero blocks rejected.':'Counts include repeated drops of the same items.',45,621,29,sun,'Italic')
}
function paint(t,[src]){
 let i=clips.findIndex(([a,b])=>t>=a&&t<b),[a,b,n,o]=clips[i],u=t-a,col=i===0||i===3?orange:i===4||i===5?sun:acid
 rect(0,0,W,H,ink)
 for(let x=0;x<1280;x+=40)for(let y=90;y<650;y+=40)rect(x,y,2,2,'#20404b')
 c.imageSmoothingEnabled=false
 if(i===2||i===7)chart(i===7,u)
 else{
 let [title,sub]=i===0?['IT CAME BACK','The wooden pick. Again.']:i===1?['KEEP IT','Five ore blocks mined.']:i===3?(u<.65?['ONE USE LEFT','Stone pick equipped.']:u<2.6?['BROKEN','There goes the pick.']:['REPLACE IT','One made. One broken.']):i===4?['SPARE READY','Any minute now.']:i===5?['A LITTLE JIG','Then back to work.']:u<3?['ONE USE LEFT','Same starting kit.']:u<7?['MAKE A SPARE','Save the worn pick.']:['BACK TO WORK','Coal and XP.']
 label(i===0||i===3?'CONTROL':i===4||i===5?'INTERMEDIATE':i===1?'AFTER':'FINAL',39,130,22,col,'Mono')
 label(title,36,217,85,paper,'Tall','left',324)
 badge(i,t,u)
 label(sub,39,605,32,paper,'Italic','left',320)
 c.drawImage(src,379,102,864,486)
 label(n+'.mp4',380,627,21,paper,'Mono')
 label((o+u).toFixed(2)+' s    /    1×',1240,627,20,col,'Mono','right')
 }
 label('UNIONCLEF     /     FIELD NOTES    15',40,49,22,paper,'Mono')
 label(i<3?'#37    /    THE RETURNING PICK':'#38    /    ONE USE LEFT',1238,49,20,col,'Mono','right')
 line(40,74,1240,74,'#466173');line(40,650,1240,650,'#466173');line(40,650,40+1200*t/D,650,col,4)
 label(i<3?'STAGED TEST    /    gamer_mine_chamber    /    RESET STONE SEAM':'STAGED TEST    /    gamer_mine_worn    /    SAME STARTING KIT',40,692,19,fog,'Mono')
 label('3NDETZ LABS',1240,692,19,paper,'Mono','right')
}
