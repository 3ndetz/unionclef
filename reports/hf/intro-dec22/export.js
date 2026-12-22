import * as B from './mediabunny.mjs'
let files={},images={},prev='',bitmap,reader,active=-1,frame
const clips=[
 [T.desk,T.inside,'gamer_pitch',.7,4.6,24],
 [T.wings,T.expense,'elytra-goto',.63,1.66,15],
 [T.expense,T.chart,'elytra-goto',15.78,1.36,15],
 [T.field,T.field+2.35,'reserveB-play',515.2,2.1,6],
 [T.field+2.35,T.brick,'gravelA-play',736,1.1,6],
 [T.brick,T.brick+.76,'gravelA-play',741.4,1,6],
 [T.brick+.76,T.brick+1.62,'gravelA-play',737,0,6],
 [T.brick+1.62,T.brick+2.99,'gravelA-play',737,.3,6],
 [T.brick+2.99,T.blaze,'gravelA-play',738.04,2.4,6],
 [T.blaze,T.rod,'gravelA-play',743.6,1.43,6],
 [T.rod,T.pause,'gravelA-play',748.58,.95,6],
 [T.pause,T.death,'gravelA-play',752,2.2,6],
 [T.death,T.ledger,'gravelA-play',757.42,1.04,6]]
async function img(url){
 let a=new Image();a.src=url;await a.decode();return a
}
window.prep=async()=>{
 for(let f of document.querySelector('#local').files)files[f.name.split('.')[0]]=f
 for(let k of ['Tall','Italic','Mono','Book','Sans'])await document.fonts.load('40px '+k)
 for(let n of ['lab','board','dragon'])images[n]=await img('../../../pitch/hf/assets/'+n+'.jpg')
 for(let n of new Set(clips.map(x=>x[2]))){
 let input=new B.Input({source:new B.BlobSource(files[n]),formats:[B.MP4]})
 files[n]=new B.CanvasSink(await input.getPrimaryVideoTrack(),{poolSize:2})}
}
async function robot(k,i){
 let url='../../multiverse/work/'+k+'/'+String(Math.round(i)).padStart(3,'0')+'.png'
 if(prev!=url){bitmap=await img(url);prev=url}
 return bitmap
}
async function pose(t){
 let f=(a,b,n,m)=>n+(m-n)*sat((t-a)/(b-a))
 if(t<T.answer+1.35)return null
 if(t<T.name)return robot('bot',f(T.reveal+.4,T.name,0,38))
 if(t>=T.inside&&t<T.brain)return robot('bot',f(T.inside,T.brain,39,98))
 if(t>=T.brain&&t<T.path)return robot('bot',f(T.brain,T.path,99,239))
 if(t>=T.jump+2&&t<T.punch)return robot('jump',f(T.jump+2,T.punch,0,85))
 if(t>=T.punch&&t<T.punch+2.47)return robot('fall',f(T.punch,T.punch+2.47,0,81))
 if(t>=T.punch+2.47&&t<T.wings)return robot('fleet',f(T.punch+2.47,T.wings,0,79))
 if(t>=T.end&&t<T.end+3.3)return robot('fleet',f(T.end,T.end+3.3,79,0))
 if(t>=T.call)return robot('ident',f(T.call,T.call+1.18,0,38))
}
async function draw(t,one=false){
 let i=clips.findIndex(([a,b])=>t>=a-1e-6&&t<b-1e-6)
 if(i>=0){
 let [a,b,n,o,v,r]=clips[i],sink=files[n],step=v?Math.max(1,Math.floor(60/(r*v))):9999,j=Math.floor(((t-a)*60+.001)/step)
 if(one)frame=(await sink.getCanvas(o+(t-a)*v)).canvas
 else{
 if(active!=i){
 if(reader)await reader.return()
 active=i;let ts=Array.from({length:Math.ceil((b-a)*60/step)},(_,l)=>o+l*step*v/60)
 reader=sink.canvasesAtTimestamps(ts);reader.j=-1}
 while(reader.j<j){let res=await reader.next();if(!res.value)throw Error('Missing frame '+t);frame=res.value.canvas;reader.j++}
 }}
 gs.time(t);paint(Math.round(clock.s*60)/60,images,await pose(t),i>=0?frame:null)
}
window.preview=t=>draw(t,true)
window.render=async()=>{
 await prep()
 const out=new B.Output({target:new B.BufferTarget(),format:new B.Mp4OutputFormat({fastStart:'in-memory'})})
 let vid=new B.CanvasSource(c.canvas,{codec:'avc',bitrate:6800000,hardwareAcceleration:'prefer-software',keyFrameInterval:1,latencyMode:'realtime'})
 let aud=new B.AudioBufferSource({codec:'aac',bitrate:192000})
 out.addVideoTrack(vid,{frameRate:60});out.addAudioTrack(aud)
 await out.start();let ctx=new OfflineAudioContext(2,D*48000,48000)
 await aud.add(await ctx.decodeAudioData(await files.mix.arrayBuffer()));aud.close()
 for(let j=0;j<D*60;j++){let t=j/60;await draw(t);await vid.add(t,1/60)
 if(j%300===0)console.log('complete',t)}
 if(reader)await reader.return()
 vid.close();await out.finalize()
 let a=document.createElement('a');a.href=URL.createObjectURL(new Blob([out.target.buffer],{type:'video/mp4'}));a.download='UnionclefIntro.mp4';a.click()
}