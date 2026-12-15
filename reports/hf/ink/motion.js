const c=document.querySelector('#art').getContext('2d'),clock={s:0},master=gsap.timeline({paused:true}),P=Math.PI,A=P*2,
ink='#1e2026',red='#bc301b',milk='#fffef6',orange='#ff5429',gold='#ffd46b',clip=x=>Math.min(1,Math.max(0,x)),ease=x=>1-(1-clip(x))**4,bounce=x=>1-Math.exp(-9*clip(x))*Math.cos(14*clip(x))
function group(x,y,s,r,a,fn){if(a<=0||s<=0)return;c.save();c.translate(x,y);c.rotate(r);c.scale(s,s);c.globalAlpha*=clip(a);fn();c.restore()}
function txt(s,x,y,size,color=ink,font='Tall',align='center',space=0){
 c.font=size+'px '+font;c.textAlign=align;c.fillStyle=color;c.letterSpacing=space+'px';c.fillText(s,x,y)}
function path(points,col,w=3,dash=[]){c.beginPath();for(let [x,y] of points)c.lineTo(x,y);c.strokeStyle=col;c.lineWidth=w;c.setLineDash(dash);c.stroke();c.setLineDash([])}
function arc(x,y,r,col,w=2,start=0,end=A){c.beginPath();c.arc(x,y,r,start,end);if(!w){c.fillStyle=col;c.fill()}else{c.strokeStyle=col;c.lineWidth=w;c.stroke()}}
function crest(t,col){
 const q=ease(t*1.6)
 group(0,0,bounce(t*1.6),-4.9*(1-q),1,()=>{
 for(let i=0;i<3;i++)group(0,0,1,i*A/3,1,()=>{
 c.beginPath();c.moveTo(-97,17);c.bezierCurveTo(-128,-60,-5,-148,56,-78);c.bezierCurveTo(-2,-95,-66,-30,-54,20);c.quadraticCurveTo(-76,2,-92,41);c.fillStyle=col;c.fill()})
 txt('3',1,32,89,col)})
}
function brand(t,x,y,size,col){
 group(x,y,size,0,ease(t*5),()=>{
 crest(t,col)
 group(115+200*(1-ease(t*2.7)),0,1,0,ease((t-.1)*3),()=>{
 txt('3NDETZ',0,24,112,col,'Tall','left',1);txt('L A B O R A T O R I E S',5,67,24,col,'Mono','left')})})}
function annotate(t,x,y,X,Y,title,sub,col=ink){
 let k=ease(t*3),d=X>x?1:-1,a=d>0?'left':'right',u=x+(X-x)*.43
 group(0,0,1,0,k,()=>{
 arc(x,y,10,col,3);arc(x,y,4,col,0);path([[x,y],[x+(u-x)*k,y+(Y-y)*k],[x+(X-x)*k,y+(Y-y)*k]],col,2)
 group(X+d*16,Y,1,0,ease((t-.11)*4),()=>{txt(title,0,8,56,col,'Tall',a,1);txt(sub,0,48,27,col,'Mono',a)})})}
function shock(t,x,y,col=milk){
 if(t<0||t>.37)return
 group(x,y,1,0,1-t/.37,()=>{for(let j=0;j<35;j++){
 let a=j*A/35,r=65+ease(t*3)*250+(j%4)*19
 group(0,0,1,a,1,()=>path([[r,0],[r+18+(j%3)*24,0]],col,3+j%2*4))}
 arc(0,0,90+270*ease(3*t),col,6)})}
function stamp(t,x,y,title,sub,rot=0,size=1,color=red){
 if(t<-.073)return
 shock(t,x,y)
 group(x,y,size*(1+Math.max(0,-t)*12-.16*Math.exp(-21*Math.max(0,t))*Math.cos(48*t)),rot,clip(1+t*14),()=>{
 group(0,0,1,0,.91,()=>arc(0,0,198,color===milk?ink:'#f3ede0',0))
 let layer=document.createElement('canvas');layer.width=450;layer.height=450
 const b=layer.getContext('2d');b.translate(225,225);b.strokeStyle=b.fillStyle=color;b.textAlign='center'
 for(let r of [191,177,150]){b.beginPath();b.lineWidth=r===191?9:3;b.arc(0,0,r,0,A);b.stroke()}
 b.lineWidth=5
 for(let dir of [-1,1]){b.beginPath();b.moveTo(-162,dir*60);b.lineTo(162,dir*60);b.stroke()}
 b.font='90px Tall';b.fillText(title,0,38,309);b.font='bold 34px Mono';b.fillText(sub,0,106,210)
 let word='3NDETZ LABS'
 for(let i=0;i<word.length;i++){b.save();b.rotate((i-5)*.177);b.font='32px Mono';b.fillText(word[i],0,-107);b.restore()}
 b.globalCompositeOperation='destination-out'
 for(let i=0;i<2000;i++)b.fillRect(Math.sin(i*42)*211,Math.sin(i*13.9)*210,1+i%6,1+i%3)
 c.drawImage(layer,-225,-225)})}
function name(t,x,y,col,foot){
 group(x,y,1,0,ease(t*6),()=>{
 for(let [i,l] of [...'UNIONCLEF'].entries()){
 let q=bounce((t-i*.024)*2.65)
 group((i-4)*86,0,q,.1*(1-q),q,()=>txt(l,0,0,191,col))}
 path([[-377,31],[-377+754*ease((t-.2)*2),31]],col,4)
 txt(foot,0,95,37,col,'Serif')})}
function graph(s){
 let star=s>2.47,u=star?s-2.47:s
 group(1375,491,.91,0,ease(s*4),()=>{
 arc(0,0,465,'#ecebe2',0)
 for(let j=0;j<90;j++)group(0,0,1,j*A/90,1,()=>path([[438,0],[j%5?448:459,0]],ink,2))
 arc(0,0,433,ink);arc(0,0,427,ink)
 txt('T U N G S T E N',0,-290,43,red,'Tall')
 let nodes=[[0,0]]
 for(let j=1;j<=3;j++)for(let i=0;i<6*j;i++)nodes.push([84*j*Math.cos(A*i/(6*j)),84*j*Math.sin(A*i/(6*j))])
 let route=[0,5,16,30],v=ease(u*.62)*3
 for(let [i,p] of nodes.entries())for(let j=0;j<i;j++)if(Math.hypot(p[0]-nodes[j][0],p[1]-nodes[j][1])<106)path([p,nodes[j]],'#858587',2)
 if(star)for(let i=1;i<4;i++){let p=nodes[route[i-1]],q=nodes[route[i]],k=clip(v-i+1);path([p,p.map((x,j)=>x+(q[j]-x)*k)],red,10)}
 else arc(0,0,1+v*87,red,3)
 for(let [i,[x,y]] of nodes.entries()){
 let hit=star?route.includes(i)&&v>=route.indexOf(i):Math.hypot(x,y)<=v*86
 arc(x,y,hit?16:10,hit?red:ink,0);arc(x,y,5,milk,0)}
 txt(star?'A*   /   ROUTE':'BFS   /   CHASE',0,351,65)})}
function draw(t){
 const b=T,p=t-b.poem,tx=t-b.test,a=t-b.apart,f=t-b.logo,h=t-b.punch
 if(t<b.world){
 group(622,469,2.17-.15*t/3.39,0,1,()=>brand(t,0,0,1,ink))
 group(960,740,1,0,ease((t-.66)*3),()=>{txt('Aperture Science',0,0,66,ink,'Serif');txt('THE ORIGINAL BRANCH',0,65,32,red,'Mono','center',6)})
 }else if(t<b.him){
 let q=ease((t-b.world)*3)
 group(145-360*(1-q),464,1,0,q,()=>{txt('YOUR',0,0,127,ink,'Tall','left');txt('UNIVERSE',0,147,178,ink,'Tall','left')
 txt('A video game by Valve.',0,227,51,red,'Serif','left')})
 }else if(t<b.poem){
 txt('Our universe. Now available in five colours.',960,1004,49,milk,'Serif')
 }else if(p<5.43){
 for(let [i,[v,w,z]] of [[1.91,'SONNET','WRITTEN'],[3.18,'BAR EXAM','PASSED'],[4.83,'DIVORCE','EXPLAINED']].entries())stamp(p-v,438+522*i,833,w,z,[-.22,.09,-.13][i],.91)
 }else if(t<b.body){
 stamp(p-7.9,947,694,'NO ARMS','FAILED',-.25,1.06)
 }else if(t<b.union){
 txt('Batteries included. Judgment sold separately.',960,997,44,milk,'Serif')
 }else if(t<b.apart){name(t-b.union,1410,520,ink,'Some disassembly required.')}
 else if(a<4.22){
 annotate(a-.71,1028,253,1278,173,'Agent','Decision making')
 annotate(a-.82,870,663,559,770,'Tungsten','Movement')
 annotate(a-.93,1281,598,1440,506,'Actuator','Right or left')
 stamp(t-b.void+.03,345,356,'VOID','WARRANTY',-.23,.88)
 }else if(t>=b.engine&&t<b.gap)graph(t-b.engine)
 else if(t>=b.gap&&t<b.physics){
 let k=ease((t-b.gap-.43)*2)
 group(960,687,1,0,k,()=>{for(let d of [-1,1]){path([[0,0],[250*d*k,0],[d*(250*k-23),-14]],ink,4);path([[250*d*k,0],[d*(250*k-23),14]],ink,4)}
 txt('ROAD',0,-52,65);txt('(missing)',0,70,43,red,'Serif')})
 }else if(t>=b.physics&&t<b.branch){
 let u=t-b.physics
 for(let j=0;j<3;j++){
 let pts=[],n=Math.floor(85*clip((u-j*.31)*1.3))
 for(let i=0;i<=n;i++){let x=i/85;pts.push([430+(990-j*182)*x,836-(560-j*88)*4*x*(1-x)+j*92*x])}
 path(pts,j?orange:milk,j?3:5,j?[9,14]:[22,6])
 if(n>0)arc(...pts[n],10,j?orange:milk,0)}
 txt('PHYSICS SIMULATION',960,994,57,milk,'Tall','center',4)
 }else if(t>=b.branch&&t<b.test){stamp(t-b.hired-.31,866,355,'HIRED','TRIAL RUN',.19,.95)}
 else if(t>=b.test&&t<b.walk){
 group(222,517,.9,0,ease(tx*3),()=>{
 arc(0,0,211,'#eeeade',0);arc(0,0,199,ink,3);arc(0,0,190,ink,1);txt('COURSES',0,-89,57);txt(Math.min(18,Math.max(0,Math.floor((tx-.147)/.098)+1))+' / 18',0,37,134);txt('v0.95.53',0,96,31,ink,'Mono');txt('Archive',0,144,38,ink,'Serif')})
 if(tx<7.2)stamp(tx-4,1707,559,'PASSED','ALL 18',.22,.98)
 else stamp(tx-7.2,1707,559,'NO. 19','PENDING',-.19,1)
 }else if(t>=b.wings&&t<b.fly){
 annotate(t-b.wings-.39,1260,479,1451,300,'Elytra','Give him wings!')
 }else if(t>=b.fly&&t<b.poem2){
 let g=c.createLinearGradient(0,0,0,298);g.addColorStop(0,'#08101af2');g.addColorStop(1,'#08101a00');c.fillStyle=g;c.fillRect(0,0,1920,300)
 txt('@goto 500 -60 0',82,101,57,milk,'Mono','left')
 txt('Flat test world   /   Issued elytra   /   3 rockets   /   4× playback',86,171,38,milk,'Serif','left')
 if(t>b.land+.32)stamp(t-b.land-.42,1572,414,'LANDED','ON TARGET',-.18,1.15,milk)
 }else if(t>=b.paper&&t<b.logo){
 let u=t-b.paper
 group(386-780*ease((h-.42)*2),421,bounce(u*2),-.142+.045*Math.sin(u*3),1,()=>{
 txt('Ode to',0,0,98,ink,'Serif');txt('a Tree',0,123,128,ink,'Serif')
 c.beginPath();c.moveTo(-179,160);c.bezierCurveTo(100,109,312,177,83,187);c.strokeStyle=red;c.lineWidth=5;c.stroke()})
 shock(h-.42,1020,557);stamp(h-.42,393,352,'PUNCHED','ONE TREE',.15,1.05)
 }else if(f>=0){
 brand(f,1175,257,.88,milk)
 name(f-.18,1385,565,milk,'github.com/3ndetz/unionclef')
 txt('An independent fan production.',1385,938,32,milk,'Serif')
 }
 if(t>=b.world&&t<b.logo&&!(t>=b.fly&&t<b.poem2))group(108,96,.55,0,.62,()=>brand(1,0,0,1,milk))
 for(let cut of [b.world,b.him,b.poem,b.poem+5.43,b.body,b.apart+.42,b.physics,b.branch,b.test,b.fly,b.poem2,b.logo]){
 let u=(t-cut)*6
 if(Math.abs(u)<.5)group(960,540,1,0,.91*(1-Math.abs(2*u))**2,()=>{for(let i=0;i<9;i++)group(0,0,1,A*i/9+u,1,()=>{
 c.beginPath();c.moveTo(0,0);c.quadraticCurveTo(571,-238,1250,-603);c.lineTo(1250,278);c.closePath();c.fillStyle=i%2?'#38393b':ink;c.fill()})})}
}
function paint(){c.clearRect(0,0,1920,1080);draw(clock.s)}
master.to(clock,{s:lengthSec,duration:lengthSec,ease:'none',onUpdate:paint},0)
window.__timelines={film:master}
for(let font of ['Tall','Mono','Serif'])document.fonts.load('64px '+font)
document.fonts.ready.then(paint);paint()
