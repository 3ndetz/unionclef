const c=document.querySelector('canvas').getContext('2d',{alpha:false}),W=1280,H=720,R=60,D=32
const paper='#fff6df',acid='#81f3d9',orange='#ff875f',fog='#bed2da',sun='#ffdd83',ink='#091d2b'
const sat=x=>Math.min(1,Math.max(0,x)),ease=x=>1-(1-sat(x))**4
const B='roomHigh-play',C='firmProof-play'
const clips=[[0,4,B,85,0],[4,9.5,B,82.5,1],[9.5,15.5,B,85,0],[15.5,20.5,C,44,1],[20.5,26,C,47,0],[26,32,C,47,0]]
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
function edge(x,y,t,k,ok,scale=1){
 c.save();c.translate(x,y);c.scale(scale,scale)
 const d=sat(k),fall=ok?0:sat((k-1.08)*1.6)
 for(let j=0;j<20;j++){
 let a=10*Math.sin(t*5+j*.7);rect(-276+j*23,133+a,23,52-a,j%3?'#dd4938':orange)
 rect(-276+j*23,133+a,23,6,sun)}
 for(let j=-3;j<0;j++)tile(j*92,0)
 if(ok&&k>.56)tile(0,100*(1-ease((k-.56)*3)))
 else{c.strokeStyle=sun;c.lineWidth=3;c.setLineDash([9,8]);c.strokeRect(1,1,89,80);c.setLineDash([])}
 function tile(X,Y){rect(X,Y,91,82,'#873942');rect(X,Y,91,10,orange)
 for(let j=0;j<6;j++)rect(X+7+(23*j)%66,Y+16+(17*j)%54,16,8,j%2?'#b1554e':'#622d3d')}
 let X=-164+193*d
 c.save();c.translate(X,fall*fall*140);c.rotate(.65*fall);robot(0,0,t,d>=1?0:1);c.restore()
 label('15',-45,112,22,paper,'Mono','center');label('16',46,112,22,sun,'Mono','center')
 c.restore()
}
function paint(t,[src]){
 const i=clips.findIndex(([a,b])=>t>=a&&t<b),[a,b,n,o,v]=clips[i],u=t-a,ok=i>=3,col=ok?acid:orange
 rect(0,0,W,H,ink);c.imageSmoothingEnabled=false
 let footer=''
 if(i===0){
 label('FINISHED?',38,257,174)
 label('Gravity has filed an appeal.',45,344,53,sun,'Italic')
 label('GOAL    /    X 16',45,461,35,paper,'Mono')
 label('(2.5, -52, 0.5)   /   64 blocks',46,542,26,fog,'Mono')
 edge(1020,370,t,u*.45,false,1.15)
 footer='SCHEMATIC    /    BUILD A BRIDGE OVER LAVA'
 }else if(i===1||i===3){
 c.drawImage(src,379,102,864,486)
 label(ok?'NEW TRIAL':'CONTROL 02',39,143,26,col,'Mono')
 label(u<2.5?'BRIDGING':ok?'STANDING':u<3?'FINISHED?':u<5?'BURNING':'RELOAD',38,240,81,paper,'Tall','left',312)
 edge(233,400,t,ok?u*.42:u*.39,ok,.67)
 label(u<2.5?'Backplacing.':ok?'50 blocks left.':'51 blocks left.',40,597,34,sun,'Italic')
 label(n+'.mp4',380,627,21,paper,'Mono')
 label((o+u).toFixed(2)+' s    /    1x',1240,627,21,fog,'Mono','right')
 footer=ok?'SERVER FLOOR CHECK    /    PRESENT':'SERVER FLOOR CHECK    /    MISSING'
 }else if(i===2){
 label('THE LAST STEP',40,193,108)
 label('The task stopped before placement.',44,259,40,orange,'Italic')
 ;['Unsafe to cancel at X 16.195','Drive stopped','Keys released','Falling'].forEach((s,j)=>{
 let Y=345+j*75,h=u>=j*1.1
 line(45,Y+20,728,Y+20,'#315269')
 label(String(222+j),46,Y,30,h?sun:fog,'Mono')
 label(s,157,Y,28,h?paper:'#73909e','Mono')})
 edge(1050,390,t,.94+sat((u-3.1)/1.2),false,1.06)
 footer='CLIENT TRACE    /    SEQUENCE 222 TO 225    /    CONTROL 02'
 }else if(i===4){
 label('WAIT FOR THE BLOCK',39,186,99)
 label('The task now waits for placement.',45,247,40,acid,'Italic')
 edge(1036,390,t,.4+.64*sat(u/2.1),true,1.03)
 ;[[14,0,345,'Last step held',sun],[39,2.1,490,'Keys up, still grounded',acid]].forEach(([N,delay,Y,str,color])=>{
 let count=Math.floor(N*sat((u-delay)/(delay?2.45:1.75)))
 label(str,45,Y,30,paper,'Mono');label(count+' / '+N,724,Y,30,color,'Mono','right')
 for(let j=0;j<N;j++)rect(45+j*680/N,Y+24,680/N-4,38,j<count?color:'#254053')})
 footer='CLIENT TICKS    /    EXPANDED TIMELINE    /    FINAL X 16.298'
 }else{
 label('SAME GOAL. ONE MORE BLOCK.',38,182,96,paper,'Tall','left',1195)
 ;[['METRIC','CONTROL 02','NEW TRIAL'],['Blocks left','51','50'],['Floor at goal','Missing','Present'],['Deaths','1','0'],['Result','FAIL','PASS']].forEach((r,j)=>{
 let Y=256+j*68;line(43,Y+17,1238,Y+17,'#355063')
 r.forEach((s,k)=>label(s,[46,616,973][k],Y,j?31:24,j?[paper,orange,acid][k]:fog,'Mono'))})
 label('One passing trial. No damage or lava entry.',46,611,36,sun,'Italic')
 footer='PREPARED COURSE    /    SURVIVAL CROSSING STILL UNVERIFIED'
 }
 label('UNIONCLEF     /     FIELD NOTES    24',40,49,22,paper,'Mono')
 label('STAGED TEST    /    nav_bridge_goal',1238,49,20,col,'Mono','right')
 line(40,74,1240,74,'#466173');line(40,650,1240,650,'#466173');line(40,650,40+1200*t/D,650,col,4)
 label(footer,40,692,19,fog,'Mono');label('3NDETZ LABS',1240,692,19,paper,'Mono','right')
}
