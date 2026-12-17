const c=document.querySelector('canvas').getContext('2d',{alpha:false}),W=1280,H=720,R=60,D=32
const paper='#fff6df',acid='#81f3d9',orange='#ff875f',fog='#bed2da',sun='#ffdd83',ink='#091d2b'
const sat=x=>Math.min(1,Math.max(0,x)),ease=x=>1-(1-sat(x))**4
const B='reserveA-play',C='reserveA-play'
const clips=[[0,4,B,165,0],[4,9,B,165,1],[9,15,B,169.5,0],[15,21,B,169.5,0],[21,26,B,170,1],[26,32,B,174,0]]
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
const data=[[[[["lava", "air", "air", "air", "air", "gravel", "gravel", "netherrack", "netherrack"], ["lava", "air", "air", "air", "air", "gravel", "netherrack", "netherrack", "netherrack"]], [14, 0]], [[["lava", "air", "air", "air", "air", "air", "air", "air", "air"], ["lava", "air", "air", "air", "air", "air", "air", "air", "air"]], [0, 0]]], [[3489, 392.466, 38.0, 132.501, "......."], [3490, 392.466, 37.922, 132.501, "......."], [3491, 392.466, 37.766, 132.501, "......."], [3492, 392.466, 37.536, 132.501, "......."], [3493, 392.466, 37.232, 132.501, "......."], [3494, 392.466, 36.855, 132.501, "......."], [3495, 392.466, 36.407, 132.501, "......."], [3496, 392.486, 35.89, 132.501, "F.....C"], [3497, 392.509, 35.305, 132.501, "F.....C"], [3498, 392.531, 34.654, 132.501, "......C"], [3500, 392.55, 33.937, 132.495, "..L.SJ."], [3501, 392.554, 33.156, 132.475, ".BL.SJ."], [3502, 392.543, 32.312, 132.443, ".BL.SJ."], [3503, 392.527, 31.406, 132.433, ".B.RSJ."], [3504, 392.505, 30.48, 132.443, ".B.RSJ."]]]
function paint(t,[src]){
 const i=clips.findIndex(([a,b])=>t>=a&&t<b),[a,b,n,o,v]=clips[i],u=t-a,col=orange
 rect(0,0,W,H,ink);c.imageSmoothingEnabled=false
 label('UNIONCLEF     /     FIELD NOTES    35',40,49,22,paper,'Mono')
 label('SURVIVAL    /    LOSS REPORT',1240,49,21,col,'Mono','right')
 line(40,74,1240,74,'#466173');line(40,650,1240,650,'#466173');line(40,650,40+1200*t/D,650,col,4)
 let notes=['Raw checkpoint resume    /    earlier assistance','','Saved terrain    /    X 392, Z 132    /    before and after the run','Client trace    /    slowed    /    sequence IDs','','Investigation open    /    no fix verified']
 label(v?n+'.mp4    /    '+(o+u).toFixed(2)+' s    /    1x':notes[i],40,692,19,fog,'Mono')
 label('3NDETZ LABS',1240,692,19,paper,'Mono','right')
 if(i===0){
 label('THE FLOOR',40,226,120)
 label('RESIGNED.',40,352,128,orange)
 label('14 pearls. No blaze rods.',44,470,34,paper,'Mono')
 label('Still looking for a fortress.',44,524,34,sun,'Italic')
 for(let j=0;j<14;j++){let a=t*.3+j*Math.PI/7;pearl(959+211*Math.cos(a),357+211*Math.sin(a),26*ease(1+u-j*.052),t)}
 c.save();c.translate(959,464);c.scale(1.47,1.47);robot(0,0,t,0);c.restore()
 }else if(v){
 rect(371,98,874,494,i===1?acid:orange);c.drawImage(src,374,101,868,488)
 let [h,k,l,m]=i===1?['NEXT','COLUMN','Dig at X 393.','Feet at X 392.']:['53 TICKS','IN LAVA','One death.','Empty hotbar.']
 label(h,40,230,80,paper,'Tall','left',307);label(k,40,325,87,i===1?acid:orange,'Tall','left',308)
 label(l,40,465,26,paper,'Mono');label(m,40,514,26,sun,'Mono')
 label(i===1?'Walker rejects the next step as hazardous.':'Server death confirmed. Respawn in the Overworld.',375,626,26,sun,'Italic')
 }else if(i===2){
 label('BELOW THE BOOTS',40,191,79,paper,'Tall','left',614)
 label('Two gravel blocks.',42,298,34,paper,'Mono')
 label('Four blocks of air.',42,355,34,fog,'Mono')
 label('Then lava.',42,414,34,orange,'Mono')
 label('Both gravel blocks are gone',42,520,32,sun,'Italic')
 label('in the later save.',42,565,32,sun,'Italic')
 for(let k=0;k<2;k++){
 c.save();c.globalAlpha=ease(u*1.6-k*.94);let x=765+k*236
 label(k?'AFTER':'BEFORE',x+89,143,26,k?orange:acid,'Mono','center')
 for(let j=0;j<7;j++){
 let y=551-62*j,h=data[0][k][0][0][j]
 rect(x,y,178,60,h==='gravel'?'#77727b':j?'#132f41':'#d74822')
 if(h!=='air')for(let q=0;q<23;q++)rect(x+5+(q*41)%156,y+4+(q*q*7+j)%45,11,8,j?(q%2?'#98939b':'#4a4651'):sun)
 else label('AIR',x+89,y+37,19,'#7c9ba8','Mono','center')
 if(!k)label('Y '+(31+j),x-14,y+38,21,fog,'Mono','right')
 }c.restore()}}
 else if(i===3){
 let r=data[1][Math.min(14,Math.floor(Math.max(0,u-.36)*2.8))], [seq,x,y,z,keys]=r
 label('THE FALL STARTS HERE',40,180,69,paper,'Tall','left',710)
 label('SEQ  '+seq,42,258,37,acid,'Mono')
 label('X   '+x.toFixed(3),42,334,39,paper,'Mono')
 label('Y   '+y.toFixed(3),42,393,39,sun,'Mono')
 label('Z   '+z.toFixed(3),42,452,39,paper,'Mono')
 label('No movement keys through seq 3495.',42,553,27,fog,'Mono')
 label('First lava flag at seq 3504.',42,600,27,orange,'Mono')
 rect(814,109,365,493,'#122e3c');rect(814,519,365,83,'#a03522')
 for(let j=0;j<7;j++){line(814,207+j*52,1179,207+j*52,'#3b5866');label(38-j,1200,214+j*52,18,fog,'Mono')}
 label('LAVA',839,585,22,sun,'Mono')
 line(814,519,1179,519,orange,4)
 c.save();c.translate(997+(x-392.466)*52,207+(38-y)*52);c.scale(.65,.65);robot(0,0,t,0);c.restore()
 }else{
 label('14 PEARLS LOST',40,217,119,orange)
 label('Checkpoint',42,319,35,paper,'Mono')
 label('After respawn',42,412,35,paper,'Mono')
 for(let j=0;j<14;j++){
 let x=422+j*58
 pearl(x,304,20,t);circle(x,397,20,'#577280',3,ease(u*1.4-j*.085))}
 label('405 to 456 known chunks. No fortress. No rods.',42,527,34,paper,'Mono','left',1175)
 label('One run. The next route may differ.',42,594,31,sun,'Italic')
 }
}
