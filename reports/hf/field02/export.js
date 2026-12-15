import * as B from './mediabunny.mjs'
let files={}
async function media(){
 for(let f of document.querySelector('#local').files)files[f.name.split('.')[0]]=f
 for(let k of ['Tall','Italic','Mono'])await document.fonts.load('40px '+k)
 for(let name of new Set(clips.map(x=>x[2]))){
 let input=new B.Input({source:new B.BlobSource(files[name]),formats:[B.MP4]})
 let tr=await input.getPrimaryVideoTrack()
 files[name]=new B.CanvasSink(tr,{poolSize:2})
 }
}
function score(){
 const rate=48000,ctx=new OfflineAudioContext(2,D*rate,rate)
 return (async()=>{
 for(let [name,a,b,inT] of [['factory',0,31.2,1.4],['orbit',30.91,D,62.76]]){
 let src=ctx.createBufferSource(),g=ctx.createGain()
 src.buffer=await ctx.decodeAudioData(await files[name].arrayBuffer())
 let peak=0
 for(let j=0;j<2;j++){let v=src.buffer.getChannelData(j);for(let i=0;i<v.length;i++)peak=Math.max(peak,Math.abs(v[i]))}
 let vol=.69/peak
 g.gain.setValueAtTime(0,a);g.gain.linearRampToValueAtTime(vol,a+.19);g.gain.setValueAtTime(vol,b-.41);g.gain.linearRampToValueAtTime(0,b)
 src.connect(g).connect(ctx.destination);src.start(a,inT,b-a)}
 for(let t of [0,5.5,8,10.5,13.5,22.5,22.65,22.8,27.5,31,36,42,42.15,46,48,50,52,54,56]){
 let osc=ctx.createOscillator(),g=ctx.createGain()
 osc.frequency.setValueAtTime(195,t);osc.frequency.exponentialRampToValueAtTime(42,t+.18)
 g.gain.setValueAtTime(.17,t);g.gain.exponentialRampToValueAtTime(.0001,t+.28)
 osc.connect(g).connect(ctx.destination);osc.start(t);osc.stop(t+.32)}
 return ctx.startRendering()})()
}
window.prep=media
window.preview=async times=>{
 for(let t of times){
 let imgs=[]
 for(let [a,b,n,origin,v] of clips)if(a<=t&&t<b){
 let fr=await files[n].getCanvas(origin+(t-a)*v)
 imgs.push(n==='roofC'?correct(fr.canvas):fr.canvas)}
 paint(t,imgs)
 return true}
}
window.render=async()=>{
 await media()
 const out=new B.Output({target:new B.BufferTarget(),format:new B.Mp4OutputFormat({fastStart:'in-memory'})})
 let vid=new B.CanvasSource(c.canvas,{codec:'avc',bitrate:2500000,hardwareAcceleration:'prefer-software',keyFrameInterval:1,latencyMode:'realtime'})
 let aud=new B.AudioBufferSource({codec:'aac',bitrate:160000})
 out.addVideoTrack(vid,{frameRate:R});out.addAudioTrack(aud)
 await out.start();await aud.add(await score());aud.close()
 for(let scene of clips){
 let [a,b]=scene,shots=clips.filter(z=>z[0]===a)
 if(shots[0]!==scene)continue
 let iter=shots.map(([a,b,n,o,v])=>{
 let step=Math.round(4/v),ts=Array.from({length:Math.ceil((b-a)*R/step)},(_,i)=>o+v*i*step/R)
 return {step,n,stream:files[n].canvasesAtTimestamps(ts)}})
 for(let j=0;j<(b-a)*R;j++){
 for(let z of iter)if(j%z.step===0){
 let f=(await z.stream.next()).value
 if(!f)throw Error('Missing frame '+z.n+' '+j)
 z.current=z.n==='roofC'?correct(f.canvas):f.canvas}
 let t=(a*R+j)/R
 gs.time(t);paint(clock.s,iter.map(x=>x.current))
 await vid.add(t,1/R)}
 for(let z of iter)await z.stream.return()
 console.log('complete',b)}
 vid.close();await out.finalize()
 let href=URL.createObjectURL(new Blob([out.target.buffer],{type:'video/mp4'}))
 let link=document.createElement('a');link.href=href;link.download='Field-Notes-02.mp4';link.click()
}
