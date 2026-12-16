const c=document.querySelector('canvas').getContext('2d',{alpha:false}),W=1280,H=720,R=60,D=50
const paper='#fff6df',acid='#81f3d9',orange='#ff875f',fog='#bed2da',sun='#ffdd83',ink='#091d2b'
const sat=x=>Math.min(1,Math.max(0,x)),ease=x=>1-(1-sat(x))**4
const B='threeNearB-play',C='threeNearC-play',F='threeNearC-far'
const clips=[[0,5,B,15,1],[5,10,B,28.5,1],[10,16,C,6.67,1],[16,19,C,23,1],[19,24,C,63,1],[24,29,C,81,1],[29,34,C,91,1],[34,37,F,0,1],[37,42,F,10,1],[42,46,F,43,1],[46,50,F,143,1]]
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
const titles=[
 ['THE COST OF A STEP','Leaves the pillar.','SAME SAVE  /  20 HP','3 PEARLS'],
 ['DOWN TO ZERO','Slain by an Enderman.','FINAL INVENTORY','3 TO 0'],
 ['TAKE TWO','Fight from the pillar.','SAME SAVE  /  20 HP','3 PEARLS'],
 ['STILL UP HERE','Lunch with a view.','AT 30 SECONDS','20 HP'],
 ['OVER LAVA','The floor is optional.','BUILDING OUT','COBBLESTONE'],
 ['GOING UP','Build underfoot.','PILLAR LOG  /  Y = 50','11 BLOCKS'],
 ['COUNT AGAIN','Two more in the bag.','INVENTORY POLLS','3 TO 5'],
 ['FIVE PEARLS','There they are.','HOTBAR','SLOT 4'],
 ['THE WAY BACK','A bridge over lava.','RUN TOTAL','48.4 DAMAGE'],
 ['ON THE EDGE','No support underneath.','REPEATED ATTEMPTS','SAME CELL'],
 ['STILL HERE','Progress test failed.','FINAL SAVE  /  20 HP','5 PEARLS']
]
function block(x,y,s,k){
 c.save();c.translate(x,y);c.scale(s,s)
 face([[0,-12],[24,0],[0,12],[-24,0]],k,ink)
 face([[0,12],[24,0],[24,21],[0,33]],'#3a7982',ink)
 face([[0,12],[-24,0],[-24,21],[0,33]],'#175260',ink)
 c.restore()
}
function paint(t,[src]){
 const i=clips.findIndex(([a,b])=>t>=a&&t<b),[a,b,n,o]=clips[i],u=t-a
 const [title,sub,id,num]=titles[i],col=i<2||i>=9?orange:acid
 rect(0,0,W,H,ink)
 for(let j=0;j<28;j++)line(0,50+j*28,470,50+j*28,'#102937',1)
 label('UNIONCLEF     /     FIELD NOTES    05',39,49,22,paper,'Mono')
 label('SURVIVAL     /     '+(i<2?'B    BEFORE':'C    AFTER'),1236,49,22,col,'Mono','right')
 line(40,74,1240,74,fog,1)
 let y=110
 c.imageSmoothingEnabled=false
 c.drawImage(src,461,y,784,441)
 rect(461,y+441,784,63,'#153545')
 label(n+'.mp4',478,591,20,paper,'Mono')
 label((o+u).toFixed(1)+' s   /   1×',1228,591,20,col,'Mono','right')
 c.save();c.translate(0,i===0?0:20*(1-ease(u/.4)))
 label(title,37,194,88,paper,'Tall','left',397)
 label(sub,40,247,31,col,'Italic','left',398)
 c.restore()
 if(i===6){
 rect(461,y,784,504,'#122f40')
 label('ENDER PEARLS    /    RUN C',497,164,23,acid,'Mono')
 for(let j=0;j<3;j++){
 let x=[552,996,1107][j],dx=[0,444,111][j],py=414-j*75
 line(x,516,x,py,'#456578',2)
 if(j>0)line(x-dx,py+75,x-dx+dx*ease((u-j*.85)/.67),py+75-75*ease((u-j*.85)/.67),acid,4)
 let m=ease((u-j*.85)/.66)
 if(m>0){pearl(x,py,36*m,t);label(j+3,x,py-54,52,paper,'Tall','center')}
 label(['START','140 s','175 s'][j],x,565,24,fog,'Mono','center')
 }
 }else if(i===7){
 c.drawImage(src,145,246,190,24,461,476,784,99)
 c.strokeStyle=sun;c.lineWidth=4;c.strokeRect(728,478,85,94);rect(461,575,784,39,ink);label('HOTBAR DETAIL   /   '+u.toFixed(1)+' s',480,601,19,fog,'Mono')
 }
 if(i<4||i===6||i===7||i===10){
 let q=[3,0,3,3,0,0,5,5,0,0,5][i]
 for(let j=0;j<5;j++){
 let x=72+78*j
 circle(x,383,30,'#325364')
 if(j<q)pearl(x,383,23,t+j)
 else if(i===1&&j<3){line(x-13,370,x+13,396,col,3);line(x-13,396,x+13,370,col,3)}
 }
 }else if(i===5){
 for(let j=0;j<11;j++)if(u*3>j)block(222,473-j*17-24*(1-ease((u-j/3)*4)),.87,j===10?sun:acid)
 }else{
 for(let j=0;j<6;j++){
 let x=82+53*j,h=307+26.5*j
 if(i===9&&j===5){circle(x,h,24,orange,3,.72);label('?',x,h+12,32,sun,'Mono','center')}
 else block(x,h-50*(1-ease((u-j*.22)*2)),1.12,j===5?sun:acid)
 }}
 label(id,40,518,19,fog,'Mono')
 label(num,38,603,81,col,'Tall','left',395)
 let foot=i<2?'START    /    death341-1216-1630-t321':i<4?'C skips sealed pockets before provoking an Enderman.':i<6?'TUNGSTEN    /    BLOCK PLACEMENT':i<8?'Two more pearls in the same Nether run.':i===8?'48.4 damage taken over the run. Zero deaths.':i===9?'The bot keeps trying to place a block at the edge.':'dec15-step-threeNearC    /    0 DEATHS    /    STILL IN THE NETHER'
 label(foot,40,685,21,paper,'Mono','left',1090)
 label(''+Math.floor(t/10)+Math.floor(t%10)+' s',1236,685,20,fog,'Mono','right')
 line(40,644,1240,644,'#2c495b',3);line(40,644,40+t*24,644,col,4)
 if(i&&u<.25)rect(461+784*ease(u/.25),110,784*(1-ease(u/.25)),504,col)
}
