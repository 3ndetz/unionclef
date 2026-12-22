const c=document.querySelector('canvas').getContext('2d',{alpha:false}),W=1280,H=720
const clock={s:0},gs=gsap.timeline({paused:true}).to(clock,{s:D,duration:D,ease:'none'})
window.__timelines={film:gs}
const ink='#102a32',dark='#091d25',sea='#087874',mint='#84e0c3',cream='#fff0cc',paper='#f7e6bf',red='#c73c25',gold='#ffbc45',blue='#51befd',white='#fffae9',pi=Math.PI
const sat=x=>Math.min(1,Math.max(0,x)),E=x=>1-(1-sat(x))**4,S=x=>.5-.5*Math.cos(pi*sat(x)),pop=x=>1-Math.cos(sat(x)*4.71)*(1-sat(x))**3
function box(x,y,w,h,col){c.fillStyle=col;c.fillRect(x,y,w,h)}
function line(a,b,x,y,col,w=2){c.beginPath();c.moveTo(a,b);c.lineTo(x,y);c.strokeStyle=col;c.lineWidth=w;c.stroke()}
function poly(pts,col,stroke,w=1){c.beginPath();pts.forEach(([x,y])=>c.lineTo(x,y));c.closePath();if(col){c.fillStyle=col;c.fill()}if(stroke){c.lineWidth=w;c.strokeStyle=stroke;c.stroke()}}
function dot(x,y,r,col,b,w=1){c.beginPath();c.arc(x,y,r,0,2*pi);if(col){c.fillStyle=col;c.fill()}if(b){c.lineWidth=w;c.strokeStyle=b;c.stroke()}}
function txt(s,x,y,size,color=ink,font='Tall',align='left',max=1180){
 c.font=size+'px '+font;c.textAlign=align;c.fillStyle=color;c.fillText(s,x,y,max)}
function mid(s,y,z,h=cream,f='Tall',mx=1110){txt(s,640,y,z,h,f,'center',mx)}
function save(x=0,y=0,z=1,a=0){c.save();c.translate(x,y);c.rotate(a);c.scale(z,z)}
function back(){c.restore()}
function plate(im,x=0,y=0,w=W,h=H,z=1,u=.5,v=.5){
 if(!im)return;let r=Math.max(w/im.width,h/im.height)*z
 let sw=w/r,sh=h/r;c.drawImage(im,(im.width-sw)*u,(im.height-sh)*v,sw,sh,x,y,w,h)}
function shade(x,y,r,col){let g=c.createRadialGradient(x,y,0,x,y,r);g.addColorStop(0,col);g.addColorStop(1,'#00000000');box(0,0,W,H,g)}
function rule(str,x,y,w,b=ink,a=cream){box(x,y,w,42,b);txt(str,x+14,y+29,20,a,'Mono','left',w-26)}
function stamp(str,x,y,w,t,color=red){
 if(t<0)return;save(x+Math.sin(91*t)*Math.exp(-20*t)*10,y,1+1.6*(1-E(t*7)),-.134)
 c.globalAlpha=sat(t*18);box(-w/2,-42,w,84,cream);c.strokeStyle=color;c.lineWidth=5;c.strokeRect(-w/2,-42,w,84);c.lineWidth=1.6;c.strokeRect(-w/2+6,-36,w-12,72)
 txt(str,0,23,63,color,'Tall','center',w-29)
 for(let i=1;i<210;i++)box((Math.sin(i*42)*.48)*w,Math.cos(i*66)*39,2+i%4,1,cream)
 back()}
function gear(x,y,r,t,color,n=24){
 save(x,y,r/100,t)
 for(let i=0;i<n;i++){c.rotate(pi*2/n);box(-4,-100,8,14,color)}
 dot(0,0,85,null,color,7);dot(0,0,69,null,color,1);dot(0,0,26,null,color,6)
 for(let j=0;j<6;j++){c.rotate(pi/3);line(0,29,0,80,color,6)}back()}
function blueprint(t){
 box(0,0,W,H,ink);shade(750,300,780,'#12626a')
 for(let j=0;j<38;j++){let v=j*38+t*8%38;line(v,0,v,H,'#a6edd821',1);line(0,v,W,v,'#a6edd821',1)}
 gear(1160,58,197,t*.12,'#ffecb220');gear(86,612,146,-t*.16,'#ffecb220')}
function sheet(x,y,w,h){
 box(x+13,y+15,w,h,'#0005');box(x,y,w,h,paper);c.strokeStyle='#906843';c.lineWidth=2;c.strokeRect(x+10,y+10,w-20,h-20)
 for(let i=0;i<5;i++)dot(x+25,y+52+i*(h-104)/4,6,ink)}
function rays(t,x,y){
 save(x,y,1,t*.035);for(let i=0;i<36;i++){c.rotate(pi/18);poly([[0,0],[1800,-62],[1800,62]],'#ffd56720')}back()}
function pearl(x,y,s,t){
 save(x,y,s/25);dot(0,0,25,dark,white,1.8);dot(1,1,20,sea);dot(4,4,14,'#24ab92');dot(1,1,10,ink);dot(-8,-9,5,white);dot(11,10,3,mint);back()}
function crate(q){
 for(let side of [-1,1]){
 save(640+side*(209+860*E(q)),335,1,q>0?side*S(q)*.65:0)
 box(-210,-208,420,416,'#512919')
 for(let i=0;i<8;i++){
 box(-205,-203+i*51,410,49,i%2?'#b76632':'#c77d42')
 for(let j=0;j<12;j++){let a=j*7+i;line(-197+(a*123)%160,-201+i*51+j*4,190-(a*31)%120,-202+i*51+j*4,'#65371e65',1)}}
 for(let i of [-1,1]){
 box(-206,i*171-24,412,48,'#e5a159')
 box(i*177-16,-201,32,402,'#473c32')
 for(let j of [-1,1])dot(i*177,j*173,6,'#cfbca0')}
 save(0,0,1,-side*.1)
 if(side<0){box(-139,-75,278,150,cream);txt('ONE BODY',0,3,69,ink,'Tall','center');txt('C.O.D.   /   UC–01',0,47,19,red,'Mono','center')}
 else{txt('↑  ↑',0,-2,90,ink,'Book','center');txt('THIS END UP',0,63,45,ink,'Tall','center')}
 back();back()}}
function desk(t){
 save(640,427+390*(1-E(t*2)),pop(t*2))
 for(let i of [-1,1]){box(i*300-77,-4,154,168,'#622c20');for(let j=0;j<3;j++){box(i*300-73,2+j*51,146,46,'#9b4e2e');box(i*300-22,22+j*51,44,6,gold)}}
 box(-406,-33,812,37,'#683224');poly([[-406,-33],[-315,-113],[315,-113],[406,-33]],'#c9884a',gold,3)
 box(-105,-86,210,56,'#1c3739');txt('C. JOHNSON',0,-45,37,cream,'Tall','center')
 for(let j=0;j<6;j++){box(-299,-80-7*j,122,5,white)}
 line(255,-75,255,-205,ink,9);line(255,-205,179,-257,ink,8)
 poly([[138,-227],[162,-272],[198,-261],[221,-222]],sea,gold,3)
 poly([[140,-224],[220,-222],[308,-84],[62,-84]],'#ffe59d44')
 back()}
function cube(x,y,s,h,top,l,r){
 poly([[x-s,y],[x,y+s*.5],[x,y+h+s*.5],[x-s,y+h]],l,ink,1)
 poly([[x+s,y],[x,y+s*.5],[x,y+h+s*.5],[x+s,y+h]],r,ink,1)
 poly([[x-s,y],[x,y-s*.5],[x+s,y],[x,y+s*.5]],top,ink,1)}
function woods(t){
 box(0,0,W,H,'#95c9c5');dot(955,190,154,'#ffe7a4');rays(t,955,190)
 for(let j=0;j<3;j++)for(let i=-1;i<15;i++){
 let x=i*113-(t*19*(j+1))%113,h=190+j*65+Math.sin(i*9)*60
 poly([[x-115,520],[x,h],[x+120,520]],['#6fa6a1','#448386','#1a5d5e'][j])}
 box(0,485,W,240,'#294c42')
 for(let i=0;i<15;i++){let x=i*97;poly([[x-83,566],[x,268+Math.cos(i*12)*104],[x+83,566]],ink)}
 save(954,484,1+.025*Math.sin(t*2))
 cube(0,0,253,115,'#76a34c','#865438','#5b3829')
 cube(0,-230,43,229,'#be8c49','#804c26','#522d1b')
 for(let j=0;j<3;j++)cube(0,-233-j*57,175-34*j,69,'#b1d760','#679f46','#326142')
 back()}
function grid(t){
 blueprint(t)
 let gap=E((t-3.68)*2.1)
 txt('01    /    COMBAT',55,77,25,gold,'Mono');txt('Breadth-first',55,169,81,white);txt('search',55,250,81,white)
 txt('One layer at a time.',56,309,29,cream,'Italic')
 let a=7*sat(t/3.3)
 for(let i=0;i<7;i++){box(59,384+24*i,27+26*i,13,i<a?blue:'#315566')}
 save(784,172+6*t,.92+.018*t)
 for(let j=0;j<7;j++)for(let i=0;i<8;i++){
 let d=Math.abs(i-2)+Math.abs(j-3),q=E((a-d+.3)*2)
 let y=(j+i)*27-(q*(1-q))*62,x=(i-j)*54
 if(i===4)y+=gap*700
 cube(x,y,54,38,d===0?gold:q>0?'#54bcfa':'#f9e1b5',q?'#20649a':'#916843',q?'#274565':'#5f4637')
 if(i===2&&j===3){cube(x,y-58,22,55,'#fffada','#d8c797','#b8a26b');cube(x,y-90,26,34,white,paper,'#b6b5a2');dot(x-11,y-70,6,ink)}
 if(i===7&&j===3){line(x,y,x,y-86,white,4);poly([[x,y-86],[x+44,y-67],[x,y-49]],red)}
 }back()
 rule('GRID MODEL   /   ILLUSTRATION',54,581,389,cream,ink)}
function physics(t){
 blueprint(t);txt('TUNGSTEN',50,136,127,cream);rule('02    /    PATHFINDING',50,162,326,gold,ink)
 txt('Costed A* route',1225,82,39,mint,'Italic','right');txt('Simulated inputs',1225,138,39,cream,'Italic','right')
 for(let i=0;i<14;i++)if(i<4||i>9)cube(48+91*i,477,47,200,cream,'#966541','#704632')
 for(let j=0;j<6;j++){
 let reach=288+j*75
 for(let k=0;k<49*S(t*.92-j*.045);k++){
 let q=k/48,x=305+reach*q,y=440-4*(144+j*12)*q*(1-q)+(j<5?215*q**5:0)
 dot(x,y,j===5?5:3,j===5?gold:'#73ccd5aa')}}
 txt('ILLUSTRATIVE JUMP TRAJECTORIES',640,573,18,cream,'Mono','center')}

function graph(t,im){
 plate(im,0,0,W,H,1.08+.02*t);box(0,0,W,H,'#0c17276a')
 let side=S((t-(T.profit-T.chart)-3.38)*1.95)
 save(640,334,(.83+.17*E(t*4))*(1-side*.49),-side*pi/2)
 sheet(-566,-281,1132,562)
 txt('ENGINEERING  /  MAIN',-513,-225,19,red,'Mono')
 txt('WEEKLY COMMITS',-512,-148,78)
 let a=t<3.36?sat(t/3.36):1,sum=0,total=weeks.reduce((x,y)=>x+y)
 let h=316
 for(let j=0;j<=4;j++)line(-505,182-j*67,509,182-j*67,'#bba885',1)
 let path=[[-500,182]]
 for(let j=0;j<weeks.length;j++){
  let b=weeks[j],e=E(a*41-j),x=j*24.4-498
  box(x,182,19,-b*e*.415,sea)
  if(e>0){sum+=b*e;path.push([x+9,182-sum/total*h])}}
 for(let j=1;j<path.length;j++)line(...path[j-1],...path[j],red,5)
 dot(...path[path.length-1],8,red)
 txt(Math.floor(sum).toLocaleString('en-US'),505,-164,85,red,'Tall','right')
 txt('CUMULATIVE',504,-236,17,ink,'Mono','right')
 txt('16 MAR 2026',-504,229,19,ink,'Mono')
 txt('22 DEC 2026',504,229,19,ink,'Mono','right')
 txt('f5dc1fed',0,229,18,sea,'Mono','center')
 back()
 if(side>.8)stamp('NO COMMENT',815,354,386,t-(T.profit-T.chart)-3.8)}
function rocket(x,y,z){
 save(x,y,z,.58)
 poly([[-8,4],[-20,19],[20,19],[8,4]],red)
 box(-9,-17,18,32,white);poly([[-11,-16],[0,-36],[11,-16]],red)
 dot(0,-7,4,blue);poly([[-5,19],[0,33],[5,19]],gold);back()}
function flight(t,f){
 let q=t-T.wings,m=t-T.expense
 blueprint(q);rays(t,1065,336)
 save(0,0);c.beginPath();c.roundRect(35,104,868,490,20);c.clip();plate(f,35,104,868,490,1.04+.04*Math.sin(q*2));back()
 c.strokeStyle=cream;c.lineWidth=6;c.beginPath();c.roundRect(35,104,868,490,20);c.stroke()
 rule('FLIGHT RANGE   /   ISSUED ELYTRA',32,40,456,gold,ink)
 txt('@goto 500 -60 0',900,70,23,white,'Mono','right')
 let x=1081,y=262
 dot(x,y,151,dark,cream,6)
 for(let i=0;i<53;i++){let a=pi*.76+i*pi*1.48/52,u=Math.cos(a),v=Math.sin(a)
 line(x+u*137,y+v*137,x+u*(i%4?128:116),y+v*(i%4?128:116),i>44?red:paper,3)}
 let a=pi*(.76+1.48*E(q/4.64))
 line(x,y,x+Math.cos(a)*110,y+Math.sin(a)*110,gold,5);dot(x,y,12,gold)
 txt('TARGET',x,226,19,mint,'Mono','center')
 txt('500',x,338,81,white,'Tall','center');txt('BLOCKS',x,367,19,gold,'Mono','center')
 if(m<0){txt('TEST KIT',1081,505,62,cream,'Tall','center');txt('Flat world',1081,551,30,mint,'Italic','center')}
 else{for(let i=0;i<3;i++)rocket(995+i*85,482,1.35*pop((m-.18*i)*3))
 txt('3 ROCKETS',1080,585,54,cream,'Tall','center')
 stamp('STAIRS?',666,205,256,m-2.92)}
}
function survival(t,f){
 let u=t-T.field,b=t-T.brick,v=t-T.blaze,d=t-T.death
 box(0,0,W,H,dark);shade(830,403,806,'#b64218')
 for(let j=0;j<60;j++){let x=(j*237+14*t)%1280,y=720-(j*173+t*(33+j%12))%760
 line(x,y,x-2,y+7,'#ffb64371',2)}
 let title=d>=0?'WITHER SKELETON':t>=T.pause?'OVER THE LAVA':t>=T.rod?'NO ROD DROP':v>=0?'BLAZE CONTACT':b>=0?'NETHER BRICK':u<2.35?'SPARE PICK':'THE SEARCH'
 let zoom=b>=0&&b<3.25?1+.7*S((b-.68)*2.1):v>=0&&v<3.9?1.38+.04*v:1.04+.045*Math.sin(t*2)
 let x=32,y=94,w=880,h=495
 box(x-4,y-4,w+8,h+8,cream);plate(f,x,y,w,h,zoom,.56,.45)
 rule('SURVIVAL   /   CHECKPOINT RESUME',30,29,443,red,white)
 txt('Earlier assistance in save history',912,60,21,paper,'Mono','right')
 txt('NETHER',950,143,29,gold,'Mono')
 let words=title.split(' ')
 words.forEach((s,j)=>txt(s,947,232+j*83,87,cream,'Tall','left',303))
 if(v<0){
 for(let j=0;j<14;j++)pearl(967+42*(j%7),454+Math.floor(j/7)*47,17*pop((u-j*.043)*3),t)
 txt('14 PEARLS',947,573,49,mint)
 if(b>.74&&b<2.96){
 let k=E((b-.74)*6);dot(457,212,80*k,null,gold,6);line(526,171,682,159,gold,4);rule('FORTRESS',681,134,173,gold,ink)}
 }else if(d<0){
 txt('01',948,515,121,gold);txt('ATTEMPT SHOWN',951,563,22,white,'Mono')
 if(t>=T.rod)stamp('0 RODS',705,477,220,t-T.rod-.35)}
 else{txt('LAVA',950,486,88,gold);txt('14 → 0 pearls',950,547,27,cream,'Mono')
 stamp('RESPAWN',692,201,294,d-2.53)}
}
function ledger(t,im){
 let a=t-T.ledger
 if(a>4.54){plate(im,0,0,W,H,1.19-.045*(a-4.54));box(0,0,W,H,'#180b1455')
 rule('ARTIST’S IMPRESSION',51,58,292,cream,ink);stamp('DRAGON UNTOUCHED',836,485,536,a-4.83);return}
 box(0,0,W,H,sea);rays(t,955,279)
 save(640,324,1,-.019);sheet(-549,-268,1098,551)
 txt('RECEIVING DEPARTMENT',-490,-158,75)
 txt('NETHER   /   2 ATTEMPTS',489,-172,21,red,'Mono','right')
 line(-489,-126,490,-126,ink,3)
 for(let j=0;j<3;j++)txt(['SAVE','BLAZES KILLED','RODS COLLECTED'][j],[-482,-80,233][j],-78,21,sea,'Mono')
 for(let j=0;j<2;j++){let y=2+84*j;line(-489,y+23,489,y+23,'#b7a488');txt(['gravelA','brickA'][j],-480,y,41,ink,'Italic')
 if(a>j*.59+.65)txt('1',-8,y,62)
 if(a>2.65+j*.28)txt('0',312,y,62,red)}
 txt('TOTAL',-475,215,56);txt('2',-8,215,63)
 if(a>3.74)stamp('ZERO',315,187,209,a-3.74)
 back()}
function captions(t,k){
 let u=t-T[k],arr=caps[k].filter(q=>q[0]<=u)
 if(!arr.length||k==='call'&&u>3.84)return
 let s=arr.at(-1)[1]
 c.font='600 30px Sans'
 let w=Math.min(1182,c.measureText(s).width+44)
 box(640-w/2,625,w,61,'#08171bf5');box(640-w/2,625,6,61,gold)
 c.fillStyle=white;c.textAlign='center';c.fillText(s,642,666,w-34)}

function paint(t,im,r,f){
 c.setTransform(1.5,0,0,1.5,0,0);box(0,0,W,H,ink)
 let k=Object.keys(T).filter(n=>t>=T[n]-.000001).at(-1)||'agenda',a=t-T[k]
 if(k==='agenda'||k==='answer'||k==='reveal'){
 plate(im.board,0,0,W,H,1.03+t*.018)
 if(t<T.answer+1.35){
 box(0,0,W,H,'#21170d44');save(641,321+850*(1-E(t*2.7)),1+.004*t,-.035)
 sheet(-398,-261,796,532)
 txt('3NDETZ LABS',-337,-197,36,ink)
 txt('BOARD MEETING     /     01',340,-201,19,red,'Mono','right')
 line(-342,-171,342,-171,ink,3)
 txt('Purchase order',-329,-79,74,ink,'Italic')
 txt('ITEM',-329,-9,22,sea,'Mono');txt('QTY',314,-9,22,sea,'Mono','right')
 if(t>T.agenda+1.9){txt('HUMAN BODY',-332,97,102,ink,'Tall','left',510);txt('1',296,98,102,ink,'Tall','right')}
 line(-334,122,334,122,ink,2);txt('Authorized by',-327,195,31,ink,'Italic')
 stamp('ME',168,182,193,t-T.answer-.37);back()
 }else{
 let b=t-T.reveal
 if(b>0)plate(r,0,0,W,H,1.02)
 save(640,331+800*(1-E((t-T.answer-1.35)*3)),1,-.027)
 c.translate(-640,-335);crate((b-.51)*2.1);back()
 if(b>.96)rule('UC–01   /   CONTENTS AS SHIPPED',46,48,426,ink,gold)
 }}
 else if(k==='name'){
 plate(im.lab,0,0,W,H,1.21-.19*S(a/4));box(0,0,W,H,'#10232658');rays(a,640,337)
 save(640,306,1+1.25*(1-E(a*2.5)),-.045)
 txt('3NDETZ LABS',0,-115,65,white,'Tall','center')
 txt('MULTIVERSE DIVISION',0,-69,23,cream,'Mono','center')
 if(a>1.92){
 box(-509,-38,1018,228,ink);box(-500,-33,1000,3,gold);box(-500,181,1000,3,gold)
 let letters='UNIONCLEF';c.font='211px Tall';let left=-c.measureText(letters).width/2-48;for(let j=0;j<9;j++){let v=pop((a-1.92-j*.059)*2.35),width=c.measureText(letters[j]).width
 save(left+width/2,146,v);left+=width+12;txt('UNIONCLEF'[j],4,6,211,red,'Tall','center',130);txt('UNIONCLEF'[j],0,0,211,white,'Tall','center',114);back()}}
 back()}
 else if(k==='poem'){
 woods(a);save(334,300,1,-.045);sheet(-278,-224,556,454)
 txt('A Sonnet to an Oak',-223,-124,49,ink,'Italic')
 let verse=['Shall I compare thee','to a summer’s day?','Thou art more lovely','and more…']
 verse.forEach((s,j)=>txt(s.slice(0,Math.floor(sat((a-j*.63-.2)/.67)*s.length)),-221,-42+j*51,33,sea,'Book'))
 back()
 if(a>3.74){box(0,0,W,H,'#091d255a');desk(a-3.74);stamp('DELIVER THIS',751,196,409,a-4.34)}}
 else if(k==='desk'){
 plate(f,0,0,W,H,1.38+.09*Math.sin(t*3),.55,.45)
 rule('ARCHIVE   /   TIMBER PROCUREMENT',36,44,469,ink,white)
 if(a>2.65)stamp('POETRY IN MOTION',848,482,493,a-3.3)}
 else if(k==='inside'||k==='brain'){
 plate(r);let b=t-T.inside
 if(k==='inside'){rule('UC–01    /    SERVICE MANUAL',41,44,400,ink,gold)
 if(b>2.04&&b<3.41){box(0,0,W,H,'#10232adc');gear(640,310,196,b,cream);dot(640,310,133,ink)
 mid('COVER',342,80,cream);mid('USER GUIDE    /    VOL. I',571,24,cream,'Mono')}
 if(b>3.46)stamp('OTHER COVER',336,482,407,b-3.46)}
 else {
 rule('3NDETZ LABS    /    CUTAWAY',39,42,383)
 if(a<2.1){let points=[[619,372],[650,369],[672,352],[740,326],[829,269],[862,226],[866,226],[863,225],[849,233],[813,241]],p=a*4,i=Math.floor(p),j=p-i,px=points[i][0]*(1-j)+points[i+1][0]*j,py=points[i][1]*(1-j)+points[i+1][1]*j;line(px,py,1005,160,ink,3);dot(px,py,9,gold,ink,3)
 rule('AGENT  /  GOAL',974,124,252,ink,cream);rule('MCP   +   PYTHON',975,171,251,sea,white)}
 else{rule('TUNGSTEN',46,280,220,ink,white);rule('MOTION',46,325,173,sea,white)
 if(a>3.3)rule('ALTOCLEF   /   TASKS',936,152,304,ink,white)
 if(a>4.1)stamp('FILED',990,460,246,a-4.1)}
 }}
 else if(k==='path')grid(a)
 else if(k==='jump'&&a<2)physics(a)
 else if(k==='jump'||k==='punch'){
 plate(r);rule(k==='jump'?'03   /   LANDING TEST':a<2.47?'03 B   /   SHORT JUMP':'SIMULATED WORKFORCE',36,44,337,gold,ink)
 if(k==='punch'&&a>3.38){
 save(945,338+840*(1-E((a-3.38)*3)),1,.087);sheet(-220,-223,440,446)
 txt('ACCIDENT REPORT',-173,-133,55);txt('FORM  0–H',-172,-91,20,sea,'Mono')
 for(let j=0;j<6;j++)line(-172,-56+j*44,166,-56+j*44,'#987454')
 stamp('IMAGINARY',9,66,306,a-4.3);back()}
 }
 else if(k==='wings'||k==='expense')flight(t,f)
 else if(k==='chart'||k==='profit')graph(t-T.chart,im.board)
 else if(t<T.ledger)survival(t,f)
 else if(k==='ledger')ledger(t,im.dragon)
 else if(k==='end'&&a<3.3){plate(r);rule('3NDETZ LABS   /   STAFF PHOTO',38,42,423,gold,ink)}
 else if(t<T.call){
 plate(im.board,0,0,W,H,1.27-.18*S((t-T.end-3.3)/5))
 if(k==='end'){box(0,0,W,H,'#180b145d');mid('HELL',313,209,cream);mid('& back',443,116,gold,'Italic')}
 if(k==='button'){desk(Math.max(0,a-.02));stamp('RECEIVED',885,207,359,a-1.92)}
 }
 else{
 blueprint(t);rays(t,640,292)
 if(r)c.drawImage(r,255,-85,770,433)
 save(640,380,pop((a-.3)*2));txt('UNIONCLEF',0,29,216,cream,'Tall','center');back()
 if(a>.88)mid('github.com/3ndetz/unionclef',502,37,gold,'Mono')
 if(a>1.43)mid('OPEN SOURCE     /     MINECRAFT JAVA     /     FABRIC',566,21,mint,'Mono')
 if(a>3.84)mid('Independent fan film   •   Synthetic narration   •   Original score “Office Furniture”',661,19,white,'Mono')}
 let v=c.createRadialGradient(640,345,266,640,345,793);v.addColorStop(0,'#0000');v.addColorStop(1,'#0e0a0672');box(0,0,W,H,v)
 if(t>=T.agenda)captions(t,k)
 if(['name','inside','path','jump','wings','chart','field','ledger','call'].includes(k)&&a<.16){let x=-40+1550*S(a/.16);poly([[x-260,0],[x,0],[x-172,H],[x-432,H]],gold);poly([[x-150,0],[x-37,0],[x-209,H],[x-322,H]],red)}
 if(t<.27||D-t<.37)box(0,0,W,H,'rgba(8,19,23,'+(1-S(Math.min(t/.27,(D-t)/.37)))+')')
}