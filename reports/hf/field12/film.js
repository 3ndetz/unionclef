const c=document.querySelector('canvas').getContext('2d',{alpha:false}),W=1280,H=720,R=60,D=42
const paper='#fff6df',acid='#81f3d9',orange='#ff875f',fog='#bed2da',sun='#ffdd83',ink='#091d2b'
const sat=x=>Math.min(1,Math.max(0,x)),ease=x=>1-(1-sat(x))**4
const B='porchA-play',C='groveA-play'
const clips=[[0,4,B,78,0],[4,18,B,78,1],[18,21,B,78,0],[21,33,C,31,1],[33,37,C,40,0],[37,42,C,40,0]]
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
function rack(x,y,n,t,start){
 for(let j=0;j<14;j++){
 let a=x+(j%7)*85,b=y+Math.floor(j/7)*87
 circle(a,b,32,j===13?sun:'#30606a',2)
 let k=ease((t-start-.087*j)/.27)
 if(j<n&&k>0)pearl(a,b,25*k,t+.18*j)
 else if(j===13)label('?',a,b+11,34,sun,'Mono','center')
 }
}
function paint(t,[src]){
 let i=clips.findIndex(([a,b])=>t>=a&&t<b),[a,b,n,o]=clips[i],u=t-a,col=i===1?orange:acid
 rect(0,0,W,H,ink)
 for(let x=0;x<1280;x+=40)for(let y=90;y<650;y+=40)rect(x,y,2,2,'#20404b')
 c.imageSmoothingEnabled=false
 if(i===0||i===5){
 let done=i===5
 label(done?'FOURTEEN':'ONE SHORT',39,225,147,paper)
 label(done?'14 pearls saved in the Nether.':'Thirteen pearls. One left to collect.',44,282,37,acid,'Italic')
 rack(678,169,done?14:13,u,0)
 line(44,331,1236,331,'#427177')
 if(!done){
 c.save();c.translate(166,563);c.scale(1.23,1.23);robot(0,0,t,0);c.restore()
 label('ONE SAVE     /     TWO ROUTES',340,420,26,sun,'Mono')
 label('What could possibly go wrong?',337,508,62,paper,'Italic')
 label('Seed 12345     /     Starting health 20 HP',340,581,24,fog,'Mono')
 }else{
 ;[['PEARL PICKUPS','23 → 24'],['ENDERMEN KILLED','39 → 40'],['HEALTH','20 HP']].forEach(([l,v],j)=>{
 let x=45+j*415;label(l,x,400,24,fog,'Mono')
 label(v,x,490,58,acid,'Mono')})
 label('Find a fortress.',43,603,58,paper,'Italic')
 label('NO BLAZE RODS YET',1224,596,24,sun,'Mono','right')
 }
 }else if(i===2){
 for(let j=0;j<13;j++){let v=sat(u*.95-j*.025),h=j*2.4;pearl(640+Math.cos(h)*(600-320*ease(v)),370+Math.sin(h)*(260-85*ease(v)),21,t+j)}
 label('RELOAD',640,365,120,paper,'Tall','center')
 label('Same 13 pearls. Different route.',640,430,33,sun,'Italic','center')
 }else if(i===4){
 label('READ THE FINE PRINT',43,205,98,paper)
 label('groveA-play.mp4    /    40.00 s    /    STILL',1234,197,18,acid,'Mono','right')
 c.drawImage(src,199,230,82,40,75,264,738,360)
 c.strokeStyle=sun;c.lineWidth=4;c.strokeRect(165,426,181,190)
 line(353,527,850,527,sun,3);line(492,319,850,319,acid,3)
 label('13   /   XP LEVEL',878,332,33,acid,'Mono')
 label('14   /   PEARLS',878,540,33,sun,'Mono')
 label('HOTBAR SLOT 4',879,586,22,paper,'Mono')
 }else{
 let win=i===3,got=win&&u>=8.48
 let [title,sub]=!win?(u<1?['THIRTEEN','Room for one more.']:u<9?['COMPANY','A piglin drops in.']:u<13?['PICK IT UP','A task is not a pickup.']:['TOO LATE','All thirteen dropped.']):(u<2.87?['UNDER COVER','Sword out. Roof up.']:u<7.23?['LAVA FALLS','Mind the scenery.']:!got?['ONE DROP','Still thirteen.']:['FOURTEEN','Now find a fortress.'])
 label(win?'ROUTE B   /   GROVE':'ROUTE A   /   PORCH',40,132,22,col,'Mono')
 label(title,36,222,90,paper,'Tall','left',323)
 if(!win&&u>=13){for(let j=0;j<13;j++)pearl(200+Math.cos(j*2.4)*120,365+((u-13)*160+j*19)%188,13,t+j)}
 else{pearl(194,382,96+(got?15*Math.exp(-5*(u-8.48)):0),t)
 c.shadowColor=ink;c.shadowBlur=10;label(got?'14':'13',194,412,78,paper,'Mono','center');c.shadowBlur=0}
 label(sub,39,602,32,col,'Italic','left',324)
 c.drawImage(src,379,102,864,486)
 if(got){
 c.strokeStyle=sun;c.lineWidth=3;c.strokeRect(753,548,42,38)
 c.drawImage(src,288,30,123,14,727,113,492,56)
 }
 label(n+'.mp4',380,627,21,paper,'Mono')
 label((o+u).toFixed(2)+' s    /    1×',1240,627,20,col,'Mono','right')
 }
 label('UNIONCLEF     /     FIELD NOTES    12',40,49,22,paper,'Mono')
 label('SURVIVAL    /    THE NETHER',1238,49,20,col,'Mono','right')
 line(40,74,1240,74,'#466173');line(40,650,1240,650,'#466173');line(40,650,40+1200*t/D,650,col,4)
 let footer=['RAW RESUME    /    EARLIER SAVES USED ASSISTANCE','FIRST ATTEMPT    /    NO PEARL PICKUP','RESTORED    /    death272-1216-2347-t87','SECOND ATTEMPT    /    SAME STARTING SAVE','INVENTORY CHECK    /    FOURTH SLOT','cp1217-0123-t49    /    NO DAMAGE OR DEATH TO THIS SAVE'][i]
 label(footer,40,692,19,fog,'Mono');label('3NDETZ LABS',1240,692,19,paper,'Mono','right')
}
