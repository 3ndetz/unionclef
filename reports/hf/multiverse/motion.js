// 3ndetz Labs. All overlays share the HyperFrames clock.
const meal=new Image();meal.src='meal.jpg'
const c=document.querySelector('#art').getContext('2d'), W=1920,H=1080,pi=Math.PI,
 paper='#f3f5ef',ink='#101e27',cyan='#51ecff',amber='#ff681f',grey='#96b4c3',deep='#081923';
const clamp=x=>Math.min(1,Math.max(0,x)),E=gsap.parseEase('power3.out'),S=gsap.parseEase('power2.inOut'),
 ease=x=>E(clamp(x)),smooth=x=>S(clamp(x)),mix=(a,b,u)=>a+(b-a)*u;
function scope(x,y,sc,angle,alpha,fn){c.save();c.translate(x,y);c.scale(sc,sc);c.rotate(angle);c.globalAlpha*=clamp(alpha);fn();c.restore()}
function box(x,y,w,h,col){c.fillStyle=col;c.fillRect(x,y,w,h)}
function dot(x,y,r,col){if(r<=0)return;c.beginPath();c.arc(x,y,r,0,2*pi);c.fillStyle=col;c.fill()}
function path(pts,col,width=2,close=false){c.beginPath();pts.forEach(([x,y],i)=>i?c.lineTo(x,y):c.moveTo(x,y));if(close){c.closePath();c.fillStyle=col;c.fill()}else{c.lineWidth=width;c.strokeStyle=col;c.stroke()}}
function poly(a,k){path(a,k,0,true)}
function txt(s,x,y,size,color=paper,bold=700,align='left',sp=0,mono=false){
 c.font=mono?size+'px Mono':bold+' '+size+'px Inter';c.textAlign=align;c.textBaseline='middle';c.fillStyle=color;c.letterSpacing=sp+'px';c.fillText(s,x,y);c.letterSpacing='0px'
}
function mono(s,x,y,size=25,k=paper,align='left',sp=1){txt(s,x,y,size,k,700,align,sp,true)}
function circle(x,y,r,col,w=2,a=0,b=2*pi){c.beginPath();c.arc(x,y,r,a,b);c.strokeStyle=col;c.lineWidth=w;c.stroke()}
function grid(t,k='#9bdcf213',pitch=64){
 for(let x=t%pitch;x<W;x+=pitch)box(x,0,1,H,k)
 for(let y=0;y<H;y+=pitch)box(0,y,W,1,k)
 for(let y=128;y<H;y+=256)for(let x=128+t%256;x<W;x+=256){box(x-5,y,11,1,'#a2e3ff42');box(x,y-5,1,11,'#a2e3ff42')}
}
function pool(x,y,r,color){let f=c.createRadialGradient(x,y,0,x,y,r);f.addColorStop(0,color);f.addColorStop(1,'#10243100');box(0,0,W,H,f)}
// Three folded, interlocking satellites encircle the missing voxel.
function mark(x,y,size,p=1,color=paper){
 scope(x,y,size/200,(1-smooth(p))*-pi*.85,1,()=>{
  for(let i=0;i<3;i++){
   let k=ease((p-i*.09)*1.32)
   scope(0,0,1,i*2*pi/3,k,()=>scope(0,-(1-k)*385,1,0,1,()=>{
    poly([[-85,-50],[0,-99],[85,-50],[53,-31],[0,-61],[-53,-31]],i===0?amber:color)
    poly([[-46,-27],[0,-53],[45,-27],[17,-10],[0,-20],[-17,-10]],i===0?amber:color)
   }))
  }
 })
}
function signature(t,dark=false){
 let k=dark?ink:paper
 mark(81,70,62,1,k);txt('3NDETZ',129,69,32,k,850,'left',-1);txt('LABS',270,69,31,k,340)
}
function wordmark(s,last=false){
 box(0,0,W,H,deep);pool(930,480,1180,'#28536798');grid(7*s)
 for(let i=0;i<3;i++){
  const p=clamp((s-.14*i)/1.44)
  circle(960,484,80+p*(510+i*98),'rgba(94,208,239,'+(.35*(1-p))+')',2)
 }
 let q=last?ease(s*1.6):smooth((s-.72)/.79)
 mark(960-517*q,487,358-96*q,clamp(s*1.63))
 scope(655,496,1,0,q,()=>{
  c.beginPath();c.rect(-32,-148,1030*q,310);c.clip()
  txt('3NDETZ',-10,0,159,paper,865,'left',-9)
  txt('LABS',625,0,156,paper,300,'left',-7)
 })
 const f=ease((s-1.42)*2.25)
 if(!last){
  scope(960,692+29*(1-f),1,0,f,()=>{mono('APERTURE SCIENCE     /     ORIGINAL BRANCH',0,0,29,cyan,'center',4)})
  mono('UNIVERSE   00',87,993,22,grey);mono('MOTION PICTURE DIVISION',1822,993,22,grey,'right')
 }else{
  scope(960,697,1,0,ease(s-.56),()=>{
   txt('UNIONCLEF',0,-9,74,paper,830,'center',-3);mono('github.com/3ndetz/unionclef',0,88,34,cyan,'center')
   mono('INDEPENDENT FAN FILM     /     MUSIC REARRANGED WITH ACE-LAB',0,300,19,grey,'center',1.8)
  })
 }
}
function universe(s){
 box(0,0,W,H,deep);pool(1158,476,1070,'#11546c');grid(s*15)
 for(let j=0;j<90;j++){const x=(j*287.23+s*12)%W,y=(j*137.1)%H;dot(x,y,j%4*.53,'#79bfc9')}
 for(let j=0;j<4;j++)scope(1150,531,1,-.36,1,()=>{
  c.beginPath();c.ellipse(0,0,465+160*j,181+j*76,0,0,pi*2);c.strokeStyle='#7ed6eb4a';c.lineWidth=2;c.stroke()
  let h=s*.45+j*2.35;dot((465+160*j)*Math.cos(h),(181+j*76)*Math.sin(h),8,amber)
 })
 const q=ease(s*1.65),r=237*q
 scope(1285,495,r/237,s*.08,1,()=>{
  dot(0,0,239,'#183446');circle(0,0,238,cyan,4)
  for(let j=-4;j<=4;j++){
   c.beginPath();c.ellipse(0,0,Math.abs(235*Math.cos(s*.46+j*pi/9)),237,0,0,pi*2);c.strokeStyle='#55c6e7ad';c.lineWidth=1.6;c.stroke()
   let y=216*j/4,u=Math.sqrt(236**2-y*y);path([[-u,y],[u,y]],'#55c6e7ad',1.7)
  }
 })
 const p=ease((s-.69)*2.6)
 scope(1240,537,.89+.11*p,-.055,p,()=>{
  box(-177,-108,354,216,ink);c.strokeStyle=paper;c.lineWidth=12;c.strokeRect(-177,-108,354,216)
  box(-12,108,24,52,paper);box(-75,153,150,12,paper);mark(0,0,135,clamp((s-.66)*1.8))
 })
 scope(124,462+50*(1-q),1,0,q,()=>{
  mono('PARALLEL BRANCH    /    01',0,-126,29,amber)
  txt('Your universe',0,0,101,paper,770,'left',-5)
  txt('Aperture is a video game.',4,111,46,paper,390,'left',-1.3)
 })
}
function tag(t,id,title,sub,x=83,y=824){
 let u=ease(t*2.4)
 scope(x-48*(1-u),y,1,0,u,()=>{
  box(0,0,741,160,'#081923f5');box(0,0,10,160,amber);mono(id,38,38,23,cyan)
  txt(title,36,101,49,paper,740,'left',-1.5)
  if(sub)mono(sub,0,199,24,paper)
 })
}
function callout(p,x,y,x2,y2,heading,detail){
 let u=ease(p*1.85),v=ease((p-.27)*2.1),l=x2<x?-1:1,elbow=x2-43*l
 if(u<=0)return
 dot(x,y,7,amber);circle(x,y,15,ink,2)
 path([[x,y],[mix(x,elbow,u),mix(y,y2,u)]],ink,2.4)
 path([[elbow,y2],[elbow+(l*350+43*l)*v,y2]],ink,2.4)
 scope(x2,y2,1,0,v,()=>{
  txt(heading,0,-38,37,ink,790,l===1?'left':'right',-1)
  mono(detail,0,36,23,ink,l===1?'left':'right',0)
 })
}
function cube(x,y,w,h,k,l,r){
 poly([[x-w,y],[x,y+w*.5],[x,y+w*.5+h],[x-w,y+h]],l)
 poly([[x+w,y],[x,y+w*.5],[x,y+w*.5+h],[x+w,y+h]],r)
 poly([[x-w,y],[x,y-w*.5],[x+w,y],[x,y+w*.5]],k)
}
function search(s){
 box(0,0,W,H,deep);pool(1190,541,1090,'#174559');grid(s*11)
 let a=smooth((s-2.37)*2.9),b=ease((s-4.39)*2.22)
 let px=(x,y)=>[1219+73*(x-y),208+36.5*(x+y)]
 let route=[[0,4],[1,4],[2,4],[3,4],[4,4],[5,4],[6,4],[7,4],[8,4]]
 let walls=[[3,1],[3,2],[3,3],[3,4],[3,5],[5,5],[5,6],[5,7],[7,2],[7,3]]
 let dist={'0,4':0},queue=[[0,4]]
 for(let [x,y] of queue)for(let [u,v] of [[x-1,y],[x+1,y],[x,y-1],[x,y+1]]){
  if(u<0||u>8||v<0||v>8||dist[[u,v]]!=null||walls.some(([m,n])=>u===m&&v===n))continue
  dist[[u,v]]=dist[[x,y]]+1;queue.push([u,v])
 }
 for(let z=0;z<17;z++)for(let j=0;j<9;j++){
  const i=z-j;if(i<0||i>8)continue
  let [x,y]=px(i,j),entry=ease((s-z*.018)*3.2)
  let d=dist[[i,j]]??90,u=ease((s-.33-.126*d)*4)*(1-a)
  let blocked=walls.some(([m,n])=>m===i&&n===j),chosen=j===4?ease((s-2.69-i*.19)*4):0
  let rise=blocked?93*(i===3&&j===4?1-b:1):0
  y-=rise+u*7+chosen*14
  let top=blocked&&rise>0?'#e7eeee':chosen>0?amber:u>0?'#3adfed':'#345162'
  scope(0,120*(1-entry),1,0,entry,()=>{
   cube(x,y,69,34+rise,top,blocked?'#677e88':'#1f384a',blocked?'#9db0b4':'#152b39')
   if(i===0&&j===4)cube(x,y-41,34,38,paper,'#b3c5ca','#8296aa')
   if(i===8&&j===4){circle(x,y-18,23,paper,5);dot(x,y-18,9,amber)}
  })
 }
 if(b>0&&b<1)for(let i=0;i<16;i++){
  let [x,y]=px(3,4);cube(x+Math.sin(i*42)*b*198,y-67-b*185+Math.cos(i)*b*98,12*(1-b),14*(1-b),paper,grey,cyan)
 }
 let p=ease(s*2.6)
 scope(102-41*(1-p),433,1,0,p,()=>{
  mono('TUNGSTEN    /    BLOCK SPACE',0,-141,24,cyan)
  txt(a<.5?'BFS':'A*',-9,-4,168,paper,820,'left',-8)
  txt(a<.5?'Find the target.':b<.3?'Price the route.':'Dig a shortcut.',0,126,49,paper,510,'left',-1.8)
  mono(a<.5?'COMBAT PATHFINDER':'FAST PLANNER',0,209,24,amber)
 })
 mono('SCHEMATIC     /     9 × 9 CELLS',1826,993,22,grey,'right')
}

function title(s,x,y,t){
 const p=ease(t*2.9)
 scope(x-37*(1-p),y,1,0,p,()=>txt(s,0,0,81,ink,840,'left',-4))
}
function panels(s,physics=false,full=false){
 let u=ease((s-.3)*2.1)
 let y=full?211:197
 for(let j=0;j<2;j++){
  const x=j?977:58,k=(physics?!j:j)?cyan:amber
  box(x,y-8,884,8,k)
  mono(physics?(j?'BRANCH  02    /    SHORT':'BRANCH  01    /    CLEAR'):(j?'AFTER    /    ROUTEHAZARDS':'BEFORE    /    ROUTEHAZARDS'),x,144,31,k)
  if(physics){
   if(s>2.54)scope(x+442,839,.7+.3*ease((s-2.54)*4),0,ease((s-2.54)*6),()=>txt(j?'VACANCY':'HIRED',0,0,91,k,800,'center',-3))
  }else{
   const hit=ease((s-(full?2.45:4.48)-.32*j)*1.3)
   const first=full?1.38:1.75
   if(s<first){mono(j?'SAME START':'SAME SEED',x,802,38,paper);continue}
   scope(x,803+26*(1-hit),1,0,ease((s-first)*3),()=>{
    txt(j?'6 / 6':'1 / 6',0,0,83,paper,790,'left',-4)
    mono('DISTINCT POSITIONS',235,2,24,grey)
    if(hit>0){txt(j?'0':String(Math.round(hit*51)),837,-2,89,k,815,'right',-3);mono('REFUSALS',838,71,23,k,'right')}
    mono(j?'10 FPS   /   MEDIAN':'19 FPS   /   MEDIAN',0,68,23,grey)
   })
  }
 }
 if(!physics){
  mono(full?'01    /    SEALED LAVA POCKET':'MINECRAFT    /    MATCHED RUNS',58,56,24,paper)
  mono('cp1215-1532-t321    /    SEED 12345',1858,56,24,grey,'right')
  box(58,936,1803,2,'#34505a')
  let l=full?(s<4?'Restored and healed   /   470 items   /   Start (43.7, 53, 142.5)':s<8?'At 27 s, X moved from 43.7 to 52.7 in the new run.':'Both runs missed the next inventory milestone.'):'The stall cleared. Both runs missed the next inventory milestone.'
  txt(l,960,995,35,paper,460,'center',-.6)
 }
}
function arcs(s){
 for(let j=0;j<6;j++){
  let p=ease((s-.17*j)*.83),ok=j===4
  let h=158+55*j,run=430+118*j
  for(let k=0;k<35*p;k++){
   let x=k/34,y=736-4*h*x*(1-x)
   let color=ok?cyan:(j<3?amber:paper)
   scope(0,0,1,0,ok?1:.76,()=>dot(583+x*run,y,ok?6:3.3,color))
  }
 }
 tag(s,'03    /    PHYSICS SEARCH','Simulated inputs')
 box(1365,952,488,66,ink);mono('ILLUSTRATIVE TRAJECTORIES',1609,985,22,paper,'center')
}
function shutter(t,pivot,k){
 let v=(t-pivot+.24)/.48
 if(v<0||v>1)return
 for(let j=0;j<3;j++){
  let u=smooth((v-j*.055)*1.15),x=u*3800-1610
  poly([[x,0],[x+1215,0],[x+863,H],[x-352,H]],[cyan,paper,k][j])
 }
}
function drawPromo(t){
 let i=Math.max(0,T.filter(x=>x<=t).length-1),s=t-T[i]
 if(i===0)wordmark(t)
 else if(i===1)universe(s)
 else if(i===2){
  box(0,0,W,H,'#0315233a');signature(s);tag(s,'PARALLEL BRANCH    /    00','Our universe')
 }else if(i===3){
  if(s>1.17){
   let a=s-1.17
   scope(0,0,1,0,ease(a*2.7),()=>{
    mono('FIELD UNIT     /     01',93,411,26,ink)
    title('Unionclef',88,505,a)
    box(93,583,379*ease((a-.08)*2.2),9,amber)
    mono('FABRIC    +    MINECRAFT',93,646,23,ink)
   })
   scope(1692,483,1,0,ease(a-.72),()=>{
    for(let n=0;n<47;n++)box(-124+5*n,-49,1+(n*51%3),79-10*(n%2),ink)
    mono('UC  000  001',-10,63,20,ink,'center')
   })
  }
 }else if(i===4||i===5){
  const u=t-T[4]-1.12
  if(u>0){
   callout(u,1032,217,1399,198,'Agent interface','MCP  /  PY4J')
   callout(u+.05,835,616,448,537,'Tungsten','ROUTE CONTROLLER')
   callout(u-.35,1320,738,1499,746,'Actuators','MOVEMENT INPUTS')
   callout(u-.49,892,879,488,878,'Chassis','REFUNDABLE')
  }
 }else if(i===6){
  if(s>.98)tag(s-.98,'02    /    NAVIGATION','Tungsten')
 }else if(i===7)search(s)
 else if(i===8){signature(s);tag(s,'TEST CHAMBER    /    03','Mind the gap.')}
 else if(i===9)arcs(s)
 else if(i===10)panels(s,true)
 else if(i===11)tag(s,'BRANCH    /    01','Hired.')
 else if(i===12||i===13)panels(t-T[12])
 else if(i===14)tag(s,'MINECRAFT    /    AFTER',s<1.17?'Pillar ascent':s<2.33?'Crimson Forest':'Return portal')
 else if(i===15){
  if(meal.complete&&meal.naturalWidth){
   let a=1.35+.82*ease(s*1.41)
   c.drawImage(meal,960-945*a,520-611*a,W*a,H*a)
  }
  scope(960,880,.57+.15*ease(s*6),-.055,1,()=>{
   box(-401,-93,802,186,amber);txt('OUT TO LUNCH',0,0,92,ink,840,'center',-4)
  })
 }else if(i===16&&s<2.12){
  title('Elytra',90,439,s);mono('OPTIONAL EQUIPMENT',96,524,24,ink)
 }else if(i===16||i===17){
  tag(t-T[16]-2.12,'FLAT TEST WORLD    /    ISSUED GEAR',i===16?'@goto 500 -60 0':s<1.53?'Final approach':'Landing block reached')
  box(1420,58,431,72,ink);mono(i===17&&s>1.53?'3 ROCKETS    /    PASS':'ELYTRA    /    GOTO',1636,95,25,cyan,'center')
 }else if(i===18){
  signature(s)
  if(s>1.34)tag(s-1.34,'OTHER UNIVERSES','Mileage may vary.')
 }else wordmark(s,true)
 for(let p of [T[1],T[2],T[7],T[8],T[12],T[16],T[19]])shutter(t,p,ink)
 if(t>lengthSec-.36)box(0,0,W,H,'rgba(3,10,15,'+smooth((t-lengthSec+.36)/.36)+')')
}
function drawProof(t){
 if(t<12)panels(t,false,true)
 else if(t<27){
  let k=t<16?0:t<20?1:t<23?2:3
  tag(t-[12,16,20,23][k],'ROUTEHAZARDS    /    AFTER',['Pillar ascent','Crimson Forest','Return portal','Overworld for food'][k])
  box(1251,55,603,68,ink);mono('EDITED PLAYBACK   /   AFTER',1552,90,25,paper,'center')
 }else if(t<39){
  tag(t-27,'02  /  RESUME   dec15-step-candidate',t<30?'Portal exit':t<33?'Snow rabbit':t<35.5?'Crafting':'Restocking food')
  box(70,49,1166,83,ink)
  mono(t<33?'FOLLOW-UP RUN     /     OVERWORLD':'88 s   +1 COOKED RABBIT      206 s   +4 COOKED PORKCHOPS',103,92,27,cyan)
 }else if(t<44){
  pool(1340,527,1100,'#1d535c');grid(t*7)
  mono('01    /    ROUTEHAZARDS     +     9ce45876',108,116,29,cyan)
  for(let n=0;n<5;n++){
   const k=ease((t-39-n*.12)*2)
   scope(1454,721-n*116-92*(1-k),1,0,k,()=>{
    cube(0,0,124,99,n===0?amber:n===4?cyan:'#7094a1',n===0?'#b33108':'#344859',n===0?'#f34417':'#426777')
    mono('Y = '+(49+n),167,39,26,n===0?amber:n===4?cyan:paper)
   })
  }
  mono('SOLID STEP',1455,145,27,cyan,'center')
  mono('SEALED LAVA',1455,962,27,amber,'center')
  txt('The tunnel cleared.',96,300,95,paper,830,'left',-6)
  txt('Inventory goal missed.',96,455,95,paper,830,'left',-6)
  mono('BEFORE    FAIL           AFTER    FAIL',108,611,43,amber)
  txt('No deaths. All twelve samples showed 20 HP.',105,756,42,paper,470)
  txt('Different frame rates rule out a speed comparison.',105,840,42,paper,470)
 }else{
  let u=t-44
  tag(u,'03    /    ELYTRA     +     ISSUED GEAR',u<3?'Automatic takeoff':u<10?'Three rockets':u<13?'Final approach':'Landing confirmed')
  box(74,54,888,75,ink);mono('@goto 500 -60 0     /     FLAT TEST WORLD',107,92,29,paper)
  if(u>=13.1){box(955,842,880,135,ink);mono('PASS     /     NO SEPARATE FLIGHT CALL',995,883,27,cyan);mono('FINAL    (500.785, -60, 0.299)',995,940,27,paper)}
 }
 shutter(t,44,amber)
}
const master=gsap.timeline({paused:true}),clock={s:0}
function paint(){c.clearRect(0,0,W,H);(report?drawProof:drawPromo)(clock.s)}
master.to(clock,{s:lengthSec,duration:lengthSec,ease:'none',onUpdate:paint},0)
window.__timelines=window.__timelines||{};window.__timelines.film=master
document.fonts.load('800 64px Inter');document.fonts.load('32px Mono');document.fonts.ready.then(paint);paint()
