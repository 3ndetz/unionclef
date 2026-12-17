const c=document.querySelector('canvas').getContext('2d',{alpha:false}),W=1280,H=720,R=60,D=32
const paper='#fff6df',acid='#81f3d9',orange='#ff875f',fog='#bed2da',sun='#ffdd83',ink='#091d2b'
const sat=x=>Math.min(1,Math.max(0,x)),ease=x=>1-(1-sat(x))**4
const B='gravelWindow-play',C='gravelInput-play'
const HLD='reserveStockRest-play'
const clips=[[0,4,C,28,0],[4,8,HLD,292.5,1],[8,11,B,30.5,1],[11,15,C,28,0],[15,20,C,27,1],[20,23,C,30.75,0],[23,27,C,72.5,1],[27,32,C,119,0]]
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
const data=[["FAIL", [["stick", 4, 80, 80, true]]], ["FAIL", [["stick", 4, 80, 80, true]]], ["FAIL", [["stick", 4, 80, 81, false]]], ["FAIL", [["stick", 4, 80, 81, false]]], ["PASS", [["stick", 4, 81, 81, true], ["crafting_table", 1, 92, 92, true]]], ["PASS", [["stick", 4, 81, 81, true], ["crafting_table", 1, 92, 92, true]]], ["PASS", [["stick", 4, 81, 81, true], ["crafting_table", 1, 92, 92, true]]]]
function bench(x,y,s,t){
 c.save();c.translate(x,y);c.scale(s,s);c.rotate(.06*Math.sin(t*4))
 face([[-86,-50],[0,-94],[86,-50],[0,-5]],'#efac64',ink,5)
 face([[-86,-50],[0,-5],[0,85],[-86,40]],'#a45131',ink,5)
 face([[86,-50],[0,-5],[0,85],[86,40]],'#703325',ink,5)
 for(let j=1;j<=3;j++){
 let a=j/4
 for(let d of [-1,1]){
 line(d*86*a,-94+44*a,d*86*(a-1),-50+45*a,'#582c21',4)
 line(d*86*a,-5-45*a,d*86*a,85-45*a,'#522b26',4)}}
 for(let d of [-1,1]){
 line(4*d,14,81*d,-26,sun,6);line(42*d,9,42*d,42,paper,8);line(30*d,14,55*d,1,paper,9)}
 c.restore()
}
function cursor(x,y,s){
 c.save();c.translate(x,y);c.scale(s,s)
 face([[0,0],[6,63],[22,49],[35,76],[46,70],[33,43],[54,41]],paper,ink,4)
 c.restore()
}
function paint(t,[src]){
 const i=clips.findIndex(([a,b])=>t>=a&&t<b),[a,b,n,o,v]=clips[i],u=t-a,col=i===1||i===2?orange:acid
 rect(0,0,W,H,ink);c.imageSmoothingEnabled=false
 label('UNIONCLEF     /     FIELD NOTES    39',40,49,22,paper,'Mono')
 label('ISSUE #32    /    STAGED INPUT TEST',1240,49,21,col,'Mono','right')
 line(40,74,1240,74,'#466173');line(40,650,40+1200*t/D,650,col,4)
 let footer=i===5?'gravelInput-play.mp4    /    30.75 s    /    HOLD':'gamer_window_craft    /    automated input    /    isolated X display'
 label(v?n+'.mp4    /    '+(o+u).toFixed(2)+' s    /    1x':footer,40,692,19,fog,'Mono')
 label('3NDETZ LABS',1240,692,19,paper,'Mono','right')
 if(i===0||i===3){
 let intro=i===0
 label(intro?'TWO':'WAIT FOR',40,225,122,paper,'Tall','left',639)
 label(intro?'CLICKS':'THE CURSOR',40,355,128,col,'Tall','left',638)
 label(intro?'One inventory window.':'Inventory handling changed.',43,461,30,paper,'Mono')
 label(intro?'Sticks first. Then the table.':'So did the timing of the clicks.',43,522,34,sun,'Italic')
 let p=(u+.25)%2,x=948,y=289
 circle(x,y,148,'#284358',2);circle(x,y,171,acid,4,ease(p))
 if(intro){

 c.drawImage(src,382,237,19,20,x-86,y-90,172,181)
 if(u>=2){rect(x-94,y-95,188,190,ink);bench(x,y,1,t)}
 }else{
 rect(x-75,y-75,150,150,'#183b4e')
 if(p<.9)block(x,y-18,2,sun)
 else label('EMPTY',x,y+10,29,acid,'Mono','center')
 }
 cursor(x+128-85*ease(p),y+138-97*ease(p),1.25)
 label(intro?'E    /    SHIFT + LEFT CLICK':'xdotool    /    cursor check',950,557,24,paper,'Mono','center')
 }else if(v){
 let [k,h,l,m,q]=({1:['SERIES A    0/2','WINDOW','CLOSED','Sticks taken.','No second click.'],2:['SERIES B    0/2','BOT','CLICKED','Worker count','80 to 81'],4:['SERIES C    RUN 1','FIRST','PASS','Watch the grid','and the hotbar.'],6:['SERIES C    RUN 2','SAME','RESULT','Both outputs','cleared again.']})[i]
 label(k,40,153,25,col,'Mono')
 label(h,40,269,87,paper,'Tall','left',309);label(l,40,360,87,col,'Tall','left',309)
 label(m,40,482,26,paper,'Mono','left',310);label(q,40,526,26,sun,'Mono','left',310)
 let narrow=i===1
 rect(371,98,874,494,col)
 if(narrow&&u<1.8)c.drawImage(src,165,76,315,177,374,101,868,488)
 else if(narrow||i===4&&u>3.55||i===6&&u>3.16||i===2&&u>=1.0)c.drawImage(src,374,101,868,488)
 else c.drawImage(src,165,90,310,175,374,101,868,488)
 label(i===1?'Driver error    /    no screen':i===2?'Another click during the first input.':'Driver sends Shift + left click twice.',375,626,26,sun,'Italic')
 }else if(i===5){
 label('BOTH IN THE HOTBAR',42,186,87)
 c.drawImage(src,230,336,180,24,55,220,1170,156)
 c.strokeStyle=acid;c.lineWidth=5;c.strokeRect(963,222,259,153)
 label('BOT CLICK COUNTER DURING EACH INPUT',54,448,27,fog,'Mono')
 for(let j=0;j<2;j++){
 let [item,n,a,b]=data[4][1][j]
 label(j?'TABLE':'STICKS',54+610*j,547,50,paper)
 label(a+' to '+b,258+610*j,547,39,acid,'Mono')}
 }else{
 label('THREE CLEAN RUNS',40,178,92)
 label('3 / 3',1234,178,92,acid,'Tall','right')
 for(let [j,h] of ['STICKS','TABLE','WOODEN PICK','STONE MINED'].entries()){
 let x=43+j*301;line(x,245,x+261,245,'#3b5f70')
 label([4,1,1,2][j],x,373,110,acid)
 label(h,x,422,28,paper,'Mono')}
 label('Server counts per run. Same birch kit.',43,521,34,sun,'Italic')
 label('Both the bot and the test driver changed.',43,592,27,fog,'Mono')
 }
}
