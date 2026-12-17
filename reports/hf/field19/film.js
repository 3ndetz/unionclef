const c=document.querySelector('canvas').getContext('2d',{alpha:false}),W=1280,H=720,R=60,D=50
const paper='#fff6df',acid='#81f3d9',orange='#ff875f',fog='#bed2da',sun='#ffdd83',ink='#091d2b'
const sat=x=>Math.min(1,Math.max(0,x)),ease=x=>1-(1-sat(x))**4
const B='archA-fort',C='spanA-play'
const clips=[[0,5,B,267,0],[5,16,B,267,1],[16,22,C,167,0],[22,41,C,167,1],[41,50,C,185,0]]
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
function cube(x,y,s,k){
 c.save();c.translate(x,y);c.scale(s,s)
 face([[0,-24],[48,0],[0,24],[-48,0]],k,ink)
 face([[0,24],[48,0],[48,37],[0,61]],k===sun?'#ca5031':'#793439',ink)
 face([[0,24],[-48,0],[-48,37],[0,61]],k===sun?'#f78336':'#9e4545',ink)
 for(let j=0;j<5;j++)rect(-20+((j*23)%40),-7+(j*7)%14,8,4,'#59213444')
 c.restore()
}
function grid(t,u,after){
 label(after?'ONE BLOCK SOUTH':'THE MISSING FLOOR',41,184,105,paper)
 label(after?'One lower, too.':'X 532 had no floor.',45,247,40,after?acid:orange,'Italic')
 label(after?'REPLAY    /    Z 99':'ORIGINAL    /    Z 98',45,348,28,fog,'Mono')
 label(after?'Y 32':'Y 33',43,461,100,after?acid:orange)
 label(after?'Five blocks over lava.':'A gap above lava.',44,553,39,paper,'Italic')
 for(let j=4;j>=0;j--){
 let x=667+j*116,y=459-j*53
 cube(x,y+64,1.2,sun)
 if(after){
 let f=ease((u-1.08-j*.52)/.36)
 if(f>0){c.save();c.globalAlpha=f;cube(x,y-48*(1-f),1.2,'#dc7461');c.restore()}
 }else if(j===0||j===3)cube(x,y-46,1.2,j===3?acid:'#dc7461')
 else {let b=y-46;c.save();c.setLineDash([6,4]);face([[x,b-29],[x+58,b],[x,b+29],[x-58,b]],'#07152266',j===1?orange:fog,3);c.restore()}
 label(String(531+j),x,y+168,21,fog,'Mono','center')
 }
 if(!after){circle(783,360,61+3*Math.sin(t*5),orange,3);label('GAP',783,368,23,paper,'Mono','center')}
 else if(u>1.45){let v=ease((u-3.57)/2.3);c.save();c.translate(667+464*v,457-212*v);c.scale(.62,.62);robot(0,0,t,1);c.restore()}
}
function paint(t,[src]){
 let i=clips.findIndex(([a,b])=>t>=a&&t<b),[a,b,n,o]=clips[i],u=t-a,col=i<2?orange:acid
 rect(0,0,W,H,ink)
 for(let x=0;x<1280;x+=40)for(let y=90;y<650;y+=40)rect(x,y,2,2,'#20404b')
 c.imageSmoothingEnabled=false
 if(i===0||i===2)grid(t,u,i===2)
 else if(i===4){
 label('FULL PACK. NO PICKUP.',43,185,101,paper)
 label('Five warped stems mined. Zero collected.',45,248,39,sun,'Italic')
 for(let j=0;j<36;j++){
 let x=49+(j%9)*58,y=302+Math.floor(j/9)*61
 rect(x,y,53,56,'#244458')
 rect(x+8,y+8,37,40,'#427177')
 if(u>.035*j)line(x+13,y+38,x+38,y+16,acid,5)
 }
 label('36 / 36 SLOTS OCCUPIED',46,605,30,fog,'Mono')
 label('CROSSING SAVES',657,325,24,fog,'Mono')
 label('14 PEARLS    /    20 HP',656,409,64,paper)
 label('No new damage or deaths.',657,472,36,acid,'Italic')
 label('Approach cost 1 HP,',658,554,26,sun,'Mono')
 label('later recovered.',658,590,26,sun,'Mono')
 }else{
 let before=i===1
 let [title,sub]=before?(u<2.25?['BROKEN PICK','A new wood task.']:u<4.74?['PILLAR','Over the lava.']:u<7.26?['FOUR STEPS','A gap at X 532.']:u<10.42?['ON FIRE','The bot falls in.']:['RESPAWN','Empty hotbar.']):(u<3.33?['MINING','Restored checkpoint.']:u<5?['BROKEN PICK','That looks familiar.']:u<6.67?['CLIMB','One block south.']:u<11.6?['BACKING UP','Over the lava.']:u<15.2?['WARPED STEM','No room in the pack.']:['FAR SIDE','The crossing holds.'])
 label(before?'ORIGINAL RUN':'RAW REPLAY',39,130,22,col,'Mono')
 label(title,36,217,88,paper,'Tall','left',324)
 let k=before?1:sat((u-6.67)/3.3)*4
 for(let j=4;j>=0;j--){let x=74+j*61,y=438-j*28
 cube(x,y+(before?64:34),.64,sun)
 if(before?(j===0||j===3):j<=k)cube(x,y,.64,before&&j===3?acid:'#dc7461')
 }
 if(before)circle(135,410,40,orange,3)
 else if(u>=6.67){c.save();c.translate(74+61*k,437-28*k);c.scale(.5,.5);robot(0,0,t,0);c.restore()}
 label(sub,39,605,30,paper,'Italic','left',320)
 c.drawImage(src,379,102,864,486)
 label(n+'.mp4',380,627,21,paper,'Mono')
 label((o+u).toFixed(2)+' s    /    1×',1240,627,20,col,'Mono','right')
 }
 label('UNIONCLEF     /     FIELD NOTES    19',40,49,22,paper,'Mono')
 label('SURVIVAL    /    THE NETHER',1238,49,20,col,'Mono','right')
 line(40,74,1240,74,'#466173');line(40,650,1240,650,'#466173');line(40,650,40+1200*t/D,650,col,4)
 let foot=['SCHEMATIC    /    ORIGINAL FLOOR AT Y 33    /    X 531–535','ORIGINAL RUN    /    FLOOR Y 33    /    Z 98','SCHEMATIC    /    REPLAY FLOOR AT Y 32    /    LAVA AT Y 31','dec15-fort-east    /    PARALLEL ROUTE    /    Z 99','dec15-span-pick   TO   dec15-span-stem    /    ONE CROSSING'][i]
 label(foot,40,692,19,fog,'Mono');label('3NDETZ LABS',1240,692,19,paper,'Mono','right')
}
