const c=document.querySelector('canvas').getContext('2d',{alpha:false}),W=1280,H=720,R=60,D=50
const paper='#fff6df',acid='#81f3d9',orange='#ff875f',fog='#bed2da',sun='#ffdd83',ink='#091d2b'
const sat=x=>Math.min(1,Math.max(0,x)),ease=x=>1-(1-sat(x))**4
const B='packedBase-edge',F='packedFlat-edge',P='packRaw-play',C='campRaw-play'
const clips=[[0,3,B,6,1],[3,5,B,24,1],[5,9,F,42,1],[9,12,F,47,1],[12,17,F,51,1],[17,23,P,98,1],[23,26,C,105,1],[26,32,C,113,1],[32,36,C,136,1],[36,40,C,151,1],[40,46,C,209,1],[46,50,B,6,1]]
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
const titles=[
 ['TWO BLOCKS','And 62 in the wrong pocket.','CONTROL   /   2 OF 6'],
 ['STILL TWO','Both attempts timed out.','120 s EACH'],
 ['TRY AGAIN','Six cells. Two blocks ready.','HOTBAR   /   2'],
 ['EMPTY HAND','Time to check the pockets.','SLOT 35   /   62'],
 ['ALL SIX','Four more from the pack.','58 LEFT   /   20 HP'],
 ['OUT FOR LUNCH','The old route went home.','BEFORE   /   5 PEARLS'],
 ['EAT LOCAL','Build a furnace instead.','AFTER   /   NETHER'],
 ['THE LUNCH SHIFT','Three chops. One coal.','3 COOKED'],
 ['BACK TO WORK','Dinner can travel.','HUNT   /   5 OF 14'],
 ['WARPED FOREST','Still in the Nether.','HUNT   /   5 OF 14'],
 ['PICKUP','Watch the fourth slot.','HUNT   /   5 OF 14']
]
function furnace(x,y,t){
 c.save();c.translate(x,y)
 face([[-82,-43],[-42,-77],[119,-77],[80,-43]],fog)
 face([[80,-43],[119,-77],[119,25],[80,61]],'#395267')
 rect(-82,-43,162,105,paper);rect(-68,-29,133,19,ink);rect(-68,4,133,43,ink)
 for(let j=0;j<9;j++){
 let a=-61+j*14,h=12+19*(.5+.5*Math.sin(t*9+j*4))
 face([[a,44],[a+6,44-h],[a+13,44]],j%2?sun:orange,orange,1)}
 for(let j=0;j<3;j++){
 c.beginPath()
 for(let p=0;p<37;p++)c.lineTo(-23+j*37+7*Math.sin(t*5+p*.16+j),-84-p*1.35)
 c.lineWidth=3;c.strokeStyle=fog;c.stroke()}
 c.restore()
}
function result(u,t){
 rect(0,0,W,H,ink)
 label('THE SIXTH PEARL',42,210,132,paper)
 label('Saved in the Nether',48,274,48,acid,'Italic')
 for(let j=0;j<14;j++){
 let x=85+j*85
 if(j<6)pearl(x,370,28,t+j)
 else circle(x,370,26,'#436273',3)
 }
 const nums=['3 COOKED','1 EATEN','2 LEFT','6 PEARLS']
 for(let j=0;j<4;j++){
 let x=55+j*302
 label(nums[j],x,520,62,j===3?acid:paper)
 line(x,546,x+232*ease((u-j*.13)/.45),546,j===3?acid:sun,5)}
 label('20 HP     /     FOOD 20     /     0 DAMAGE     /     0 DEATHS',51,611,25,acid,'Mono')
}
function paint(t,[src]){
 const i=clips.findIndex(([a,b])=>t>=a&&t<b),[a,b,n,o]=clips[i],u=t-a
 let col=i<2||i===5?orange:i<5?sun:acid
 rect(0,0,W,H,ink)
 if(i===11)result(u,t)
 else{
 let [title,sub,id]=titles[i],six=i===10&&u>=3
 if(i===4&&u<2){title='REFILL';id='FROM SLOT 35'};if(six){title='SIX.';sub='One pearl picked up.';id='HUNT   /   6 OF 14'}
 c.imageSmoothingEnabled=false
 c.drawImage(src,420,104,816,459)
 rect(420,563,816,62,'#153343')
 label(n+'.mp4',440,604,20,paper,'Mono')
 label((o+u).toFixed(2)+' s    /    1×',1216,604,19,col,'Mono','right')
 c.save();c.translate(0,i===0?0:16*(1-ease(u/.39)))
 label(title,36,184,86,paper,'Tall','left',365)
 label(sub,38,235,32,col,'Italic','left',360);c.restore()
 if(i<5){
 let count=i<2?2:i===2?(u<2.8?0:u<3.6?1:2):i===3?2:Math.min(6,3+Math.floor(u*1.5))
 for(let j=0;j<6;j++){
 let x=62+j*55,y=389+12*j
 if(j<count)block(x,y,1.14,j>=2?acid:paper)
 else circle(x,y,15,orange,2,.81)}
 let k=i===4?ease((u-1.6)/2):0
 if(count){c.save();c.translate((count===1?62:114)+k*166,(count===1?383:393)+k*35);c.scale(.81,.81);robot(0,0,t,i===4&&u<2?1:0);c.restore()}else{label('START',44,340,45,sun)}
 label(count+' / 6 PAVED',40,532,22,fog,'Mono')
 }else if(i===5){
 for(let j=0;j<10;j++){c.save();c.translate(205,397);c.rotate(j*.08+t*.4);c.beginPath();c.ellipse(0,0,66+j*3,114,0,0,Math.PI*2);c.strokeStyle=j%3?'#ae8bfe':paper;c.lineWidth=2;c.stroke();c.restore()}
 }else if(i<8)furnace(187,426,t)
 else{
 for(let j=0;j<14;j++){
 let x=60+(j%7)*51,y=333+Math.floor(j/7)*57
 if(j<5||six&&j===5)pearl(x,y,18,t+j)
 else circle(x,y,18,'#496171')}
 if(i===10){
 c.drawImage(src,148,247,182,23,37,457,365,46)
 c.strokeStyle=sun;c.lineWidth=3;c.strokeRect(159,459,40,43)
 label('HOTBAR DETAIL',38,531,17,fog,'Mono')
 if(six&&u<3.8)circle(315,333,22+(u-3)*60,acid,2)
 }else label('PEARLS IN THE PACK',38,488,20,fog,'Mono')
 }
 label(id,36,605,51,col,'Tall','left',362)
 if(i&&u<.21)rect(420,104,816*(1-ease(u/.21)),521,col)
 }
 label('UNIONCLEF     /     FIELD NOTES    07',40,49,22,paper,'Mono')
 label(i<5?'01    /    FLAT TEST    /    LAVA GAP':'02    /    SURVIVAL    /    THE SIXTH PEARL',1238,49,20,col,'Mono','right')
 line(40,74,1240,74,'#466173');line(40,650,1240,650,'#466173');line(40,650,40+1200*t/D,650,col,4)
 let footer=i<4?'CONTROL AND CANDIDATE    /    SAME SIX-BLOCK GAP':i===4?'SERVER VERIFIED    /    6 CONTIGUOUS BLOCKS    /    NO LAVA ENTRY':i<=6?'SAME START    /    dec15-step-threeNearC    /    5 PEARLS':i===11?'dec15-step-campRaw    /    SURVIVAL IN PROGRESS':'SURVIVAL    /    DIFFERENT RUN LENGTHS    /    NO SPEED COMPARISON'
 label(footer,40,692,19,fog,'Mono');label('3NDETZ LABS',1240,692,19,paper,'Mono','right')
}
