const c=document.querySelector('canvas').getContext('2d',{alpha:false}),W=1280,H=720,R=60,D=68
const paper='#fff6df',acid='#81f3d9',orange='#ff875f',fog='#bed2da',sun='#ffdd83',ink='#091d2b'
const sat=x=>Math.min(1,Math.max(0,x)),ease=x=>1-(1-sat(x))**4
const B='rimA-play',P='rimA-drift',C='archA-play'
const clips=[[0,8,B,28,1],[8,9.5,P,0,1],[9.5,11,P,222.22,1],[11,12.5,P,444.44,1],[12.5,14,P,611.11,1],[14,20,P,0,0],[20,26,C,0,0],[26,31,C,0,1],[31,35,C,6,1],[35,42,C,35.5,1],[42,48,C,40,0],[48,61,'archA-fort',265,1],[61,68,C,40,0]]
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
function lava(x,y,w,h,t){
 c.save();c.beginPath();c.rect(x,y,w,h);c.clip()
 let g=c.createLinearGradient(0,y,0,y+h)
 g.addColorStop(0,'#ffb34a');g.addColorStop(.13,'#ec5d28');g.addColorStop(1,'#792c32')
 rect(x,y,w,h,g)
 for(let j=0;j<68;j++){
 let a=x+((j*97+t*(14+j%27))%(w+50))-50,b=y+((j*47)%(h-6))
 rect(a,b,13+j%37,4+j%5,j%3?'#ffc45955':'#832d2533')
 }
 c.restore()
}
function shelf(x,y,w,h){
 rect(x,y,w,h,'#144659')
 for(let j=0;j<8;j++)rect(x+w*j/8,y,w/8-2,18+(j*37)%26,'#247577')
 rect(x,y,w,8,acid)
}
function section(t,u){
 let v=sat((u-3.85)/1.45),k=v*v*(3-2*v),x=877+239*k
 label('0.022',42,271,189,sun)
 label('BLOCKS OF SUPPORT',47,339,63,paper)
 label('The edge of the player’s hitbox',46,413,31,fog,'Italic')
 label('barely touched the shelf.',46,454,31,fog,'Italic')
 label('29 TICKS    /    STEER BACK',47,562,25,acid,'Mono')
 lava(604,479,374,130,t);shelf(978,479,254,130)
 label('LAVA',745,558,28,paper,'Mono');label('SHELF',1066,558,28,paper,'Mono')
 c.save();c.setLineDash([6,7]);line(978,162,978,479,acid,2);c.restore()
 rect(x-109,192,218,287,'#81f3d910')
 c.strokeStyle=paper;c.lineWidth=2;c.strokeRect(x-109,192,218,287)
 c.save();c.translate(x,476);c.scale(1.61,1.61);robot(0,0,t,0);c.restore()
 rect(978,468,x+109-978,11,sun)
 if(u<3.86){
 line(982,470,732,403,sun,2);circle(982,472,19+3*Math.sin(t*7),sun,3)
 label('CONTACT',605,399,23,sun,'Mono')
 }
 label('X = 191',978,146,23,acid,'Mono','center')
}
function paint(t,[src]){
 let i=clips.findIndex(([a,b])=>t>=a&&t<b),[a,b,n,o]=clips[i],u=t-a,col=i<6||i>10?orange:acid
 rect(0,0,W,H,ink)
 for(let x=0;x<1280;x+=40)for(let y=90;y<650;y+=40)rect(x,y,2,2,'#20404b')
 c.imageSmoothingEnabled=false
 if(i===5){
 label('804.6 SECONDS',40,233,147,paper)
 label('33 readings at one position.',44,304,52,orange,'Italic')
 label('X 190.7    Y 32    Z 84.7',1232,212,26,acid,'Mono','right')
 for(let j=0;j<33;j++){
 let x=63+j*36
 circle(x,394,11,'#385763',2)
 if(u>=j*.095)circle(x,394,8,orange,7)
 }
 label('46.8 s',48,462,25,fog,'Mono');label('851.4 s',1230,462,25,fog,'Mono','right')
 line(44,502,1232,502,'#375265')
 label('1,402 route refusals across the full original run.',44,588,46,paper,'Italic')
 }else if(i===6)section(t,u)
 else if(i===10){
 label('THE FIRST CLIMB',41,193,111,paper)
 label('Same run. Two early saves.',44,260,40,acid,'Italic')
 for(let j=0;j<14;j++)pearl(871+j%7*55,158+Math.floor(j/7)*55,19,t+j)
 label('SAVE',45,348,22,fog,'Mono');label('X',620,348,24,fog,'Mono');label('Y',833,348,24,fog,'Mono');label('Z',985,348,24,fog,'Mono')
 ;[['dec15-north-lip','190.72','32','84.70'],['dec15-over-lip','207.64','35','88.50']].forEach((row,j)=>{
 let y=412+j*72;line(43,y-46,1231,y-46,'#375265')
 row.forEach((v,k)=>label(v,[45,620,833,985][k],y,34,j?acid:paper,'Mono'))})
 label('14 PEARLS    /    20 HP',44,584,49,paper)
 label('No new damage or deaths to this save.',1230,580,31,sun,'Italic','right')
 }else if(i===11){
 let [title,sub]=u<2.19?['MINING','Further east.']:u<4.25?['BROKEN PICK','A new wood task.']:u<6.74?['PILLAR','Above the lava.']:u<9.26?['FOUR STEPS','Movement queue.']:u<12.45?['ON FIRE','The crossing fails.']:['RESPAWN','Empty hotbar.']
 label('LATER IN THE RUN',39,130,22,orange,'Mono')
 label(title,36,217,85,paper,'Tall','left',324)
 lava(40,460,310,80,t)
 for(let j=0;j<4;j++)block(86+71*j,401-j*24,1.43,j===3?orange:fog)
 label(sub,39,605,32,paper,'Italic','left',320)
 c.drawImage(src,379,102,864,486)
 label(n+'.mp4',380,627,21,paper,'Mono')
 label((o+u).toFixed(2)+' s    /    1×',1240,627,20,col,'Mono','right')
 }else if(i===12){
 label('LOST IN LAVA',42,199,119,paper)
 label('The next crossing cost all 14 pearls.',46,266,45,orange,'Italic')
 ;[['SAVE','HP','PEARLS','DEATHS'],['dec15-fort-east','20','14','3,327'],['On fire, falling','12.33','14','3,327'],['dec15-step-archA','20','0','3,328']].forEach((row,j)=>{
 let y=350+j*76;line(43,y+18,1231,y+18,'#375265')
 row.forEach((v,k)=>label(v,[45,618,835,1062][k],y,j?32:22,j===0?fog:j===1?acid:orange,'Mono'))})
 }else{
 let [title,sub]=i===0?(u<2.6?['LAVA LINE','Watch the footing.']:u<4.8?['TIMBER','One trunk in the way.']:['ON THE LIP','Now nobody move.']):i<5?['SAME VIEW','Still on the shelf.']:i===7?['CLIMBING','Back on the terrace.']:i===8?['CUT THROUGH','Along the lava.']:['FOREST','The hunt goes on.']
 label(i<5?'ORIGINAL RUN':'RAW REPLAY',39,130,22,col,'Mono')
 label(title,36,217,89,paper,'Tall','left',324)
 if(i>0&&i<5){
 label(o.toFixed(2),38,398,73,orange,'Mono','left',313)
 label('CLIP START IN SECONDS',39,458,22,fog,'Mono')
 }else{
 lava(40,461,144,61,t);shelf(184,461,164,61)
 let x=i===0?255-94*sat((u-3)/1.8):260
 c.save();c.translate(x,458);c.scale(1.16,1.16);robot(0,0,t,0);c.restore()
 }
 label(sub,39,605,32,paper,'Italic','left',320)
 c.drawImage(src,379,102,864,486)
 label(n+'.mp4',380,627,21,paper,'Mono')
 label((o+u).toFixed(2)+' s    /    1×',1240,627,20,col,'Mono','right')
 }
 label('UNIONCLEF     /     FIELD NOTES    16',40,49,22,paper,'Mono')
 label('SURVIVAL    /    A NARROW MARGIN',1238,49,20,col,'Mono','right')
 line(40,74,1240,74,'#466173');line(40,650,1240,650,'#466173');line(40,650,40+1200*t/D,650,col,4)
 let footer=i<5?'NETHER    /    FORTRESS SEARCH':i===5?'rimA.log    /    SAMPLE ORDER    /    RUN CLOCK':i===6?'SCHEMATIC    /    dec15-north-lip    /    BEFORE VIDEO CAPTURE':i===7?'RECORDING BEGINS DURING THE CLIMB    /    RUN TIME +2.66 s':i===12?'PLAYER NBT AND SERVER STATS    /    NO FORTRESS FOUND':i===11?'LATER CROSSING    /    X 532    Z 99    /    SAME REPLAY':i<10?'SAME SAVED POSITION    /    FRESH EXPLORATION LIST':'CHECKPOINT AT 27 s    /    LATER SAMPLE AT 77 s    /    X = 258.7'
 label(footer,40,692,19,fog,'Mono');label('3NDETZ LABS',1240,692,19,paper,'Mono','right')
}
