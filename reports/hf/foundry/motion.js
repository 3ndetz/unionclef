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
 group([-340,-246,-181,-114,-20,74,164,246,328][i],0,q,.1*(1-q),q,()=>txt(l,0,0,191,col))}
 path([[-377,31],[-377+754*ease((t-.2)*2),31]],col,4)
 txt(foot,0,95,37,col,'Serif')})}
const assets={}
for(let k of ['board','lab','grain']){
 let img=new Image()
 img.src=k+(k==='grain'?'.png':'.jpg')
 assets[k]=img
}
const teal='#0b716f',blue='#51e4fb'
function still(k){let img=assets[k];if(img.naturalWidth)c.drawImage(img,0,0,1920,1080)}
function shade(x,y,r,alpha=.84){
 let g=c.createRadialGradient(x,y,0,x,y,r);g.addColorStop(0,'rgba(6,23,27,'+alpha+')');g.addColorStop(.54,'rgba(6,23,27,'+alpha*.83+')');g.addColorStop(1,'#08181f00');c.fillStyle=g;c.fillRect(0,0,1920,1080)
}
function board(t){
 let k=ease((t-.85)*.5),z=2.04-1.04*k
 group(960,540,z,0,1,()=>{
 c.translate(-1028+68*k,-336-204*k);still('board')
 brand(t,887,306,.8,ink)
 txt('Aperture Science',1029,424,46,ink,'Serif')
 txt('THE ORIGINAL BRANCH',1029,470,21,red,'Mono','center',3)
 })
}
function plot(s){
 const x=i=>159+i*56.1, y=859,top=239,scale=.89
 c.fillStyle='#efe1c0';c.fillRect(0,0,1920,1080)
 group(0,0,1,0,.09,()=>still('grain'))
 txt('COMMITS PER WEEK',132,137,101,ink,'Tall','left')
 txt('16 MAR – 28 SEP 2026',1788,96,36,ink,'Mono','right')
 txt('From the lab archive',1788,149,42,red,'Serif','right')
 for(let j=0;j<=3;j++){
 let Y=y-200*j*scale
 path([[123,Y],[1796,Y]],j?'#b4ab96':ink,j?2:4,j?[6,8]:[])
 txt(String(j*200),107,Y+8,26,ink,'Mono','right')
 }
 for(let [j,m] of [[0,'MAR'],[3,'APR'],[7,'MAY'],[11,'JUN'],[16,'JUL'],[20,'AUG'],[25,'SEP']]){
 txt(m,x(j),919,36,ink,'Mono')
 }
 const n=stats.commits.length
 for(let [i,v] of stats.commits.entries()){
 let delay=i<16?.16+i*.081:4.29+(i-16)*.214
 let h=v*scale*bounce((s-delay)*1.6)
 if(h<=0)continue
 c.fillStyle=i===18?red:teal;c.fillRect(x(i)-20,y-h,40,h)
 c.fillStyle='#fff5';c.fillRect(x(i)-20,y-h,7,h)
 }
 if(s<4.64){
 let q=ease((s-1.65)*1.8)
 group(594,594,q,-.124,q,()=>{
 txt('“Almost nothing.”',0,0,64,red,'Serif')
 c.beginPath();c.moveTo(-162,23);c.quadraticCurveTo(-218,95,-88,187);c.strokeStyle=red;c.lineWidth=5;c.stroke()
 path([[-124,180],[-88,187],[-98,154]],red,5)})
 }else{
 let q=ease((s-4.72)*1.3)
 group(0,0,1,0,q,()=>{
 path([[x(16)-31,860],[x(16)-31,216]],red,3,[10,7])
 txt('JULY',x(16)-54,322,90,red,'Tall','right')
 txt('AI starts working on the AI.',x(16)-54,392,49,ink,'Serif','right')
 })
 }
 let line=clip((s-6.82)/1.62)*(n-1)
 if(line>0){
 let pts=[]
 for(let i=0;i<=Math.floor(line);i++)pts.push([x(i),y-stats.cum_commits[i]*.152])
 let i=Math.floor(line)
 if(i<n-1)pts.push([x(line),y-.152*(stats.cum_commits[i]+(line-i)*stats.commits[i+1])])
 path(pts,milk,12);path(pts,red,6);arc(...pts.at(-1),11,red,0)
 }
 txt('Weekly commits',165,1000,30,teal,'Mono','left')
 if(s>6.82){
 txt('Cumulative commits',1374,1000,30,red,'Mono','left')
 for(let j=0;j<=4;j++)txt(String(j*1000),1801,867-152*j,25,red,'Mono','left')
 }
}
function statsPage(s){
 shade(160,534,1320,.99)
 for(let [i,[at,v,label]] of [[0,3763,'COMMITS'],[2.15,131,'RELEASES'],[5.2,0,'HOURS OF SLEEP']].entries()){
 let k=ease((s-at)*1.3)
 if(k===0)continue
 let y=369+193*i
 group(487,y,1,0,k,()=>{
 txt(Math.round(v*k).toLocaleString('en-US'),0,0,153,gold,'Tall','right')
 txt(label,32,-16,74,milk,'Tall','left')})
 }
 txt('LAB ARCHIVE    /    SEPTEMBER 2026',516,133,30,milk,'Mono','center',2)
 if(s>5.42)txt(s>9.2?'Payroll has requested a second accountant.':'Sleep figures supplied by management.',558,948,38,milk,'Serif')
}
function brochure(t){
 const s=t-T.send
 let scale=ease(s*2.7),v=ease((t-T.punch-.39)*2.8)
 group(372-930*v,542-352*(1-scale),scale,-.108-.68*(1-scale)-.46*v,1,()=>{
 c.shadowColor='#03161a80';c.shadowBlur=26;c.shadowOffsetY=20
 c.fillStyle='#f7e9c7';c.fillRect(-261,-360,522,720);c.shadowColor='#0000'
 c.drawImage(assets.lab,-239,-166,478,286)
 txt('UNIONCLEF',0,-209,99,ink,'Tall')
 brand(1,-91,-316,.39,teal)
 txt('A guide to',0,194,44,ink,'Serif')
 txt('NOT WALKING',0,281,85,red,'Tall')
 path([[-205,312],[205,312]],teal,4)
 })
}
function draw(t){
 const b=T,p=t-b.poem,tx=t-b.test,a=t-b.apart,f=t-b.logo,h=t-b.punch
 if(t<b.world){
 board(t)
 }else if(t<b.him){
 let q=ease((t-b.world)*3)
 shade(204,546,820)
 group(124-360*(1-q),452,1,0,q,()=>{txt('YOUR',0,0,124,milk,'Tall','left');txt('UNIVERSE',0,146,176,milk,'Tall','left')
 txt('A video game by Valve.',0,227,51,gold,'Serif','left')})
 }else if(t<b.poem){
 shade(955,1160,821)
 txt('Our universe. Now available in five colours.',960,1004,49,milk,'Serif')
 }else if(p<5.43){
 for(let [i,[v,w,z]] of [[1.91,'SONNET','WRITTEN'],[3.18,'BAR EXAM','PASSED'],[4.83,'DIVORCE','EXPLAINED']].entries())stamp(p-v,438+522*i,833,w,z,[-.22,.09,-.13][i],.91)
 }else if(t<b.body){
 stamp(p-7.9,947,694,'NO ARMS','FAILED',-.25,1.06)
 }else if(t<b.union){
 shade(952,1126,721);txt('Batteries included. Judgment sold separately.',960,997,44,milk,'Serif')
 }else if(t<b.apart){shade(1479,547,750,.98);name(t-b.union,1410,520,milk,'Some disassembly required.')}
 else if(t<b.core-.25){
 let u=t-b.brains
 if(a>.71){
 shade(1607,167,538);shade(330,768,638);shade(1775,520,490)
 annotate(a-.71,1028,253,1278,173,'Agent','Decision making',milk)
 annotate(a-.82,870,663,559,770,'Tungsten','Movement',milk)
 annotate(a-.93,1281,598,1440,506,'Actuator','Arm control',milk)
 stamp(a-1.11,345,356,'VOID','WARRANTY',-.23,.88)
 if(u>2.65){
 let k=ease((u-2.65)*2)
 group(953,238,1,0,k,()=>{arc(0,0,160,orange,6,-1.2,-1.2+k*A);arc(0,0,177,milk,3,.4,.4+k*5)})}
 }
 }else if(t<b.engine){
 let k=ease((t-b.core)*2)
 group(0,0,1,0,k,()=>{shade(1021,1079,786);txt('TUNGSTEN',960,966,122,milk,'Tall','center',6)})
 }else if(t<b.gap){
 let u=t-b.engine,v=u>=2.51,w=u>4.49,z=v?u-2.51:u
 shade(60,540,675,.63)
 group(107-200*(1-ease(z*3)),457,1,0,ease(z*3),()=>{
 txt(v?'A*':'BFS',0,0,193,v?orange:blue,'Tall','left')
 txt(v?'A-STAR SEARCH':'BREADTH-FIRST SEARCH',2,74,47,milk,'Tall','left',1)
 txt(v?w?'Dig through.':'Price every step.':'Explore in waves.',2,154,49,milk,'Serif','left')
 txt(v?'10 STEPS  /  2 BLOCKS MINED':'18 STEPS  /  DETOUR',2,247,26,v?gold:blue,'Mono','left')})
 }else if(t<b.physics){
 let k=ease((t-b.gap-.43)*2)
 group(960,664,1,0,k,()=>{for(let d of [-1,1]){path([[0,0],[250*d*k,0],[d*(250*k-23),-14]],milk,4);path([[250*d*k,0],[d*(250*k-23),14]],milk,4)}
 txt('ROAD',0,-52,65,milk);txt('(missing)',0,70,43,gold,'Serif')})
 }else if(t<b.branch){
 let u=t-b.physics
 shade(952,1135,560)
 txt('PHYSICS SIMULATION',960,944,62,milk,'Tall','center',3)
 txt('Different inputs. Same gap.',960,1001,41,gold,'Serif')
 }else if(t<b.test){stamp(t-b.hired-.31,866,355,'HIRED','TRIAL RUN',.19,.95)}
 else if(t<b.chart){
 group(222,517,.9,0,ease(tx*3),()=>{
 arc(0,0,211,'#eeeade',0);arc(0,0,199,ink,3);arc(0,0,190,ink,1);txt('COURSES',0,-89,57);txt(Math.min(18,Math.max(0,Math.floor((tx-.147)/.098)+1))+' / 18',0,37,134);txt('v0.95.53',0,96,31,ink,'Mono');txt('Archive',0,144,38,ink,'Serif')})
 if(tx<7.2)stamp(tx-4,1707,559,'PASSED','ALL 18',.22,.98)
 else stamp(tx-7.2,1707,559,'NO. 19','PENDING',-.19,1)
 }else if(t<b.numbers){
 plot(t-b.chart)
 }else if(t<b.walk){
 statsPage(t-b.numbers)
 }else if(t>=b.wings&&t<b.fly){
 shade(1724,300,460)
 annotate(t-b.wings-.39,1260,479,1451,300,'Elytra','Give him wings!',milk)
 }else if(t>=b.fly&&t<b.poem2){
 let g=c.createLinearGradient(0,0,0,298);g.addColorStop(0,'#08101af2');g.addColorStop(1,'#08101a00');c.fillStyle=g;c.fillRect(0,0,1920,300)
 txt('@goto 500 -60 0',82,101,57,milk,'Mono','left')
 txt('Flat test world   /   Issued elytra   /   3 rockets   /   4× playback',86,171,38,milk,'Serif','left')
 if(t>b.land+.32)stamp(t-b.land-.42,1572,414,'LANDED','ON TARGET',-.18,1.15,milk)
 }else if(t>=b.poem2&&t<b.send){
 shade(955,1248,643,.85)
 txt('Meanwhile, in a parallel universe…',960,1000,51,milk,'Serif')
 }else if(t>=b.send&&t<b.logo){
 brochure(t)
 shock(h-.42,1020,557);stamp(h-.42,393,352,'PUNCHED','ONE TREE',.15,1.05)
 }else if(f>=0){
 shade(1450,538,935,.99)
 brand(f,1175,257,.88,milk)
 name(f-.18,1385,565,milk,'github.com/3ndetz/unionclef')
 txt('An independent fan production.',1385,938,32,milk,'Serif')
 }
 if(t>=b.world&&t<b.logo&&!(t>=b.fly&&t<b.poem2)&&t<b.send&&!(t>=b.chart&&t<b.walk))group(108,96,.55,0,.8,()=>brand(1,0,0,1,milk))
 for(let cut of [b.poem,b.body,b.engine,b.test,b.chart,b.walk,b.fly,b.logo]){
 let u=(t-cut)*6
 if(Math.abs(u)<.5)group(960,540,1,0,.91*(1-Math.abs(2*u))**2,()=>{for(let i=0;i<9;i++)group(0,0,1,A*i/9+u,1,()=>{
 c.beginPath();c.moveTo(0,0);c.quadraticCurveTo(571,-238,1250,-603);c.lineTo(1250,278);c.closePath();c.fillStyle=i%2?'#173842':'#1f434d';c.fill()})})}
}
function paint(){document.querySelector("#accounts").style.opacity=clock.s>=T.numbers&&clock.s<T.walk?1:0;c.clearRect(0,0,1920,1080);draw(clock.s)}
master.to(clock,{s:lengthSec,duration:lengthSec,ease:'none',onUpdate:paint},0)
window.__timelines={film:master}
for(let font of ['Tall','Mono','Serif'])document.fonts.load('64px '+font)
document.fonts.ready.then(paint);paint()
