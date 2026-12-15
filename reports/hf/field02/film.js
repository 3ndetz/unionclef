const c=document.querySelector('canvas').getContext('2d',{alpha:false}),W=1280,H=720,R=60,D=61
const white='#fff8e6',mint='#55efce',red='#ff8759',dark='#0a1c24',muted='#c2d4d7'
const ease=x=>1-(1-Math.max(0,Math.min(1,x)))**4
function label(text,x,y,size,color=white,font='Tall',align='left',max=1170){
 c.font=size+'px '+font;c.textAlign=align;c.fillStyle=color;c.fillText(text,x,y,max)}
function rect(x,y,w,h,col){c.fillStyle=col;c.fillRect(x,y,w,h)}
function fade(y,h,top=false){
 let g=c.createLinearGradient(0,y,0,y+h)
 g.addColorStop(top?0:1,'#05141cff');g.addColorStop(top?.3:.7,'#05141cd9');g.addColorStop(top?1:0,'#05141c00')
 rect(0,y,W,h,g)}
function ring(x,y,r,u,color=mint){
 if(u<0)return
 c.save();c.strokeStyle=color;c.lineWidth=4;c.beginPath();c.arc(x,y,r+3*Math.sin(u*6),-.5,-.5+6.283*ease(u*3));c.stroke();c.restore()}
const clips=[
 [0,5.5,'roofC',16.9,1],
 [5.5,8,'netherD',86.6,1.5],[8,10.5,'netherD',103.3,1.5],[10.5,13.5,'netherD',117.27,1.5],
 [13.5,22.5,'roofA',10.4,1.5],[13.5,22.5,'roofC',9,1.5],
 [22.5,27.5,'roofC',21.6,1],[27.5,31,'roofC',23.2,1],
 [31,36,'porkA',31,4],[31,36,'porkB',14.9,2],
 [36,42,'porkA',81.3,4],[36,42,'porkB',26.5,2],
 [42,46,'porkB',35,1],
 [46,48,'foodD',142,4],[48,50,'foodD',184,4],[50,52,'foodD',252,4],
 [52,54,'foodD',265,4],[54,56,'foodD',297,4],[56,61,'foodD',270,1]]
const clock={s:0},gs=gsap.timeline({paused:true}).to(clock,{s:D,duration:D,ease:'none'})
window.__timelines={film:gs}
const lut=Uint8Array.from({length:256},(_,i)=>Math.round(255*Math.pow(i/255,.53)))
const bright=document.createElement('canvas');bright.width=854;bright.height=480
const cc=bright.getContext('2d',{willReadFrequently:true})
function correct(src){
 cc.drawImage(src,0,0);let im=cc.getImageData(0,0,854,480),p=im.data
 for(let i=0;i<p.length;i+=4){p[i]=lut[p[i]];p[i+1]=lut[p[i+1]];p[i+2]=lut[p[i+2]]}
 cc.putImageData(im,0,0);return bright}
function picture(src,z=1,x=427,y=240,l=0,t=0,w=W,h=H){
 let sw=Math.min(854,480*w/h)/z,sh=sw*h/w
 c.drawImage(src,Math.max(0,Math.min(854-sw,x-sw/2)),Math.max(0,Math.min(480-sh,y-sh/2)),sw,sh,l,t,w,h)}
function headerLine(s,rate){
 fade(0,170,true);rect(0,0,W,74,'#0619219c')
 label('UC   /   FIELD NOTES     02',44,51,21,mint,'Mono')
 label(s,641,51,21,white,'Mono','center')
 label(rate,1234,51,20,white,'Mono','right')}
function low(u,a,b){
 fade(414,306)
 label(a,51+55*(1-ease(u*3)),592,76)
 label(b,53,654,32,white,'Italic')}
function split(t,images,roof){
 let u=t-(roof?13.5:31)
 rect(0,0,W,H,dark)
 label(roof?'Two Endermen. One low roof.':'The protected smoker',44,85,68)
 label(roof?'MATCHED GEAR   /   FLAT WORLD':'MATCHED INVENTORY   /   FLAT WORLD',1235,75,21,mint,'Mono','right')
 for(let j=0;j<2;j++){
  const x=40+j*610,k=j?mint:red
  let zoom=roof?1.03+.04*u/9:j&&t<40?1.72:1.04
  picture(images[j],zoom,427,roof?203:235,x,161,591,367)
  rect(x,149,591,5,k)
  label((j?'AFTER':'BEFORE')+'    /    '+(roof?'1.5×':j?'2×':'4×'),x,134,22,k,'Mono')
  label(roof?j?'Stays under cover':'Leaves the roof':j?'Builds a new smoker':'Searches for the old one',x,593,46,k)
  label(roof?j?'Both targets reach the edge.':'The bot runs out after them.':j?'The furnace goes into the recipe.':'The furnace stays in the inventory.',x,643,27,white,'Italic','left',585)}
 if(!roof&&t>40.7)ring(965,364,79,t-40.7)
 if(roof&&u>4.3&&u<5.55)ring(275,376,80,u-4.3,red)
}
function result(u,img,roof){
 picture(img,1.06+.024*u);rect(0,0,W,H,'#061921ed')
 label(roof?'Damage taken':'Cooked porkchops', 60,147,95)
 label(roof?'LOW ROOF   /   TWO TARGETS':'PROTECTED SMOKER   /   120 s LIMIT',62,202,25,mint,'Mono')
 const data=roof?[['Before',7.6,1],['Before, retry',3.8,.5],['After, roofC',0,0]]:[['Before',0,0],['After',3,1]]
 for(let [i,[name,v,n]] of data.entries()){
  let y=303+i*95,cl=i===data.length-1?mint:red
  label(name,62,y,36,white,'Italic')
  rect(342,y-32,680,27,'#38505a')
  let k=ease((u-i*.15)*1.3)
  rect(342,y-32,Math.max(5,680*n*k),27,cl)
  label(''+v,1130,y+3,58,cl,'Tall','right')
 }
 label(roof?'Both versions cleared the room. Only roofC finished under cover.':'The distant smoker survived both trials.',62,579,35)
 label(roof?'11 and 13 FPS. One corrected run shown. Repeatability is still under test.':'15.8 and 12.7 FPS. Compare the inventory only.',62,632,28,muted,'Italic')}
function paint(t,images){
 let item=clips.find(([a,b])=>t>=a&&t<b),u=t-item[0]
 if(t<5.5){
  picture(images[0],1.02+.016*t);headerLine('LOW ROOF   /   AFTER','1×')
  low(t,'Two targets. Zero damage.','The bot stayed under the roof for both.')}
 else if(t<13.5){
  picture(images[0],1.05+.035*u);headerLine('SURVIVAL   /   NETHER','1.5×')
  low(t-5.5,t<8?'An Enderman in the tunnel':t<10.5?'More under the ceiling':'The bot dies in the Nether',t<10.5?'Restored checkpoint   /   dec15-step-foodD':'Server death count rose from 9 to 10.')}
 else if(t<22.5)split(t,images,true)
 else if(t<27.5)result(u,images[0],true)
 else if(t<31){
  picture(images[0],1.2,427,259);headerLine('FLAT WORLD   /   AFTER','1×')
  rect(0,118,1280,602,'#061921ef')
  label('20 HP',60,279,128,mint);label('No deaths. Both targets cleared.',62,362,49)
  label('FINAL POSITION',1198,230,25,muted,'Mono','right')
  label('0.5, −60, 0.5',1198,313,58,white,'Mono','right')
  c.drawImage(images[0],330,429,191,51,258,467,764,204)
  ring(441,532,123,u-.1)}
 else if(t<42)split(t,images,false)
 else if(t<46)result(u,images[0],false)
 else if(t<56){
  picture(images[0],t>=48&&t<50?1.69:1.06+.03*u)
  headerLine('SURVIVAL   /   ASSISTED RESTORE','4×')
  let j=Math.floor((t-46)/2)
  low(t-46,['Back up the shaft','Cooking underground','Through the portal','Back in the Nether','Above the lava'][j],j<2?'The bench restored health and cleared nearby mobs.':'The Nether save held 9 cooked porkchops and 20 HP.')}
 else {
  picture(images[0],1.04+.026*u)
  rect(0,0,W,H,'#061921dc')
  label('UNIONCLEF   /   FIELD NOTES  02',61,110,25,mint,'Mono')
  label('The save survived.',60,276,105)
  label('The server didn’t.',60,386,105,red)
  label('The server failed while saving. The run is invalid.',63,493,38,white,'Italic')
  label('2 FPS median   /   No speed comparison   /   Survival still open',63,596,25,muted,'Mono')}
 rect(0,716,1280*t/D,4,mint)
}
