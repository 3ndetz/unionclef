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
 for(let [name,a,b,inT] of [['factory',7,D,0]]){
 let src=ctx.createBufferSource(),g=ctx.createGain()
 src.buffer=await ctx.decodeAudioData(await files[name].arrayBuffer())
 let peak=0
 for(let j=0;j<2;j++){let v=src.buffer.getChannelData(j);for(let i=0;i<v.length;i++)peak=Math.max(peak,Math.abs(v[i]))}
 let vol=.69/peak
 g.gain.setValueAtTime(0,a);g.gain.linearRampToValueAtTime(vol,a+.19);g.gain.setValueAtTime(vol,b-.41);g.gain.linearRampToValueAtTime(0,b)
 src.connect(g).connect(ctx.destination);src.start(a,inT,b-a)}
 for(let t of [0,1.5,3,4.5,5,5.75,6.5,9,12,12.67,13.33,14,17,23,26,32,36,40,43,46]){
 let osc=ctx.createOscillator(),g=ctx.createGain()
 osc.frequency.setValueAtTime(195,t);osc.frequency.exponentialRampToValueAtTime(42,t+.18)
 g.gain.setValueAtTime(.17,t);g.gain.exponentialRampToValueAtTime(.0001,t+.28)
 osc.connect(g).connect(ctx.destination);osc.start(t);osc.stop(t+.32)}
 for(let [j,f] of [147,220,294,220,147,220,131,196,131,196,262,330,392,494].entries()){
 let t=j*.5,osc=ctx.createOscillator(),g=ctx.createGain()
 osc.type='triangle';osc.frequency.value=f
 g.gain.setValueAtTime(0,t);g.gain.linearRampToValueAtTime(.18,t+.01);g.gain.exponentialRampToValueAtTime(.0001,t+.48)
 osc.connect(g).connect(ctx.destination);osc.start(t);osc.stop(t+.5)}
 return ctx.startRendering()})()
}
window.prep=media
window.preview=async times=>{
 for(let t of times){
 let imgs=[]
 for(let [a,b,n,origin,v] of clips)if(a<=t&&t<b){
 let fr=await files[n].getCanvas(origin+(t-a)*v)
 imgs.push(fr.canvas)}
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
 let step=R/(n==='packRaw-play'?24:n==='campRaw-play'?60:6)/v,ts=Array.from({length:Math.ceil((b-a)*R/step)},(_,i)=>o+v*i*step/R)
 return {step,n,stream:files[n].canvasesAtTimestamps(ts)}})
 for(let j=0;j<(b-a)*R;j++){
 for(let z of iter)if(Math.floor(j/z.step)!==Math.floor((j-1)/z.step)){
 let f=(await z.stream.next()).value
 if(!f)throw Error('Missing frame '+z.n+' '+j)
 z.current=f.canvas}
 let t=(a*R+j)/R
 gs.time(t);paint(clock.s,iter.map(x=>x.current))
 await vid.add(t,1/R)}
 for(let z of iter)await z.stream.return()
 console.log('complete',b)}
 vid.close();await out.finalize()
 let href=URL.createObjectURL(new Blob([out.target.buffer],{type:'video/mp4'}))
 let link=document.createElement('a');link.href=href;link.download='Field-Notes-07.mp4';link.click()
}
