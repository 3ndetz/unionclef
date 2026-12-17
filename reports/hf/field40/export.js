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
async function score(){
 const rate=48000,ctx=new OfflineAudioContext(2,D*rate,rate)
 const mix=ctx.createGain(),delay=ctx.createDelay(),echo=ctx.createGain()
 mix.connect(ctx.destination);delay.delayTime.value=.17;echo.gain.value=.105
 mix.connect(delay).connect(echo).connect(ctx.destination)
 function tone(t,m,len,amp,wave='sine',pan=0,slide=0){
  const osc=ctx.createOscillator(),g=ctx.createGain(),p=ctx.createStereoPanner()
  osc.type=wave;p.pan.value=pan
  let f=440*2**((m-69)/12)
  osc.frequency.setValueAtTime(f,t)
  if(slide)osc.frequency.exponentialRampToValueAtTime(f*2**(slide/12),t+len*.6)
  g.gain.setValueAtTime(.00001,t);g.gain.linearRampToValueAtTime(amp,t+.009)
  g.gain.exponentialRampToValueAtTime(.00001,t+len)
  osc.connect(g).connect(p).connect(mix);osc.start(t);osc.stop(t+len+.01)
 }
 let seed=814,noise=ctx.createBuffer(1,rate/2,rate),data=noise.getChannelData(0)
 for(let j=0;j<data.length;j++){seed=(Math.imul(seed,1664525)+1013904223)>>>0;data[j]=seed/2147483648-1}
 function brush(t,hz,len,v,pan){
  let s=ctx.createBufferSource(),bp=ctx.createBiquadFilter(),g=ctx.createGain(),p=ctx.createStereoPanner()
  s.buffer=noise;bp.type='bandpass';bp.frequency.value=hz;p.pan.value=pan
  g.gain.setValueAtTime(.0001,t);g.gain.linearRampToValueAtTime(v,t+.006);g.gain.exponentialRampToValueAtTime(.0001,t+len)
  s.connect(bp).connect(g).connect(p).connect(mix);s.start(t,.03,len)
 }

 // D minor, five-note signal and a descent into silence.
 function hit(t,m,w=.35){
 tone(t,m,w,.26,'triangle',-.12);tone(t+.018,m+12,w*.68,.065,'sawtooth',.16)
 tone(t,m+7,w*.9,.12,'sine',.36)}
 function boom(t){
 tone(t,48,.75,.45,'sine',0,-20);brush(t,390,.32,.27,-.23)}
 const roots=[38,34,38,33,33,38,41,38,36,34,33,38,34,31,33,33]
 for(let b=0;b<16;b++){
 let t=2*b,r=roots[b]
 tone(t,r,2.4,.29,'sine',0)
 if(b===5||b===6)continue
 for(let j=0;j<8;j++){
 let x=t+j*.25
 if(x>30.8)break
 tone(x,r+[12,19,24,19,12,24,19,12][j],.34,j%2?.052:.118,'triangle',j%2?.32:-.32)
 if(j===0||j===5)boom(x)
 if(j%4===2)brush(x,1550,.16,.14,.12)
 if(b>6)brush(x+.125,7400,.07,.07,-.15)}
 if([0,2,7,9,11,13].includes(b))for(let j=0;j<4;j++)hit(t+.375*j,[62,65,69,67][j],.46)}
 for(let j=0;j<5;j++)hit(10.47+j*.21,[62,69,74,77,81][j],j===4?2.45:.73)
 for(let m of [38,50,57,65,69])tone(11.3,m,2.95,.18,'triangle',.13)
 for(let t of [4.1,5.25,6.52,8.2,9.12,16.3,17.1,18.05,20.13,22.2,22.67,23.2,24,24.67,25.2,26.5,27.5,28.32,29.52,30.3]){
 brush(t,1080,.19,.28,.16);tone(t,66,.23,.17,'triangle',-.3,-21)}
 boom(20.3);boom(29.6);tone(30.58,76,1.63,.18,'triangle',0,-41)
 brush(31.52,690,.4,.36,-.1);boom(31.52)
 for(let j=0;j<5;j++)tone(33.2+j*.55,[74,69,65,62,57][j],1.6,.15,'sine',-.32+.15*j)
 for(let m of [38,50,57,65])tone(36.5,m,3.35,.17,'triangle',.05)
  let out=await ctx.startRendering(),peak=0
 for(let j=0;j<2;j++){let v=out.getChannelData(j);for(let i=0;i<v.length;i++)peak=Math.max(peak,Math.abs(v[i]))}
 for(let j=0;j<2;j++){let v=out.getChannelData(j);for(let i=0;i<v.length;i++)v[i]=.74*Math.tanh(1.35*v[i]/peak)/Math.tanh(1.35)}
 return out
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
 let step=v===0?(b-a)*R:R/6/v,ts=Array.from({length:Math.ceil((b-a)*R/step)},(_,i)=>o+v*i*step/R)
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
 let link=document.createElement('a');link.href=href;link.download='Field-Notes-40.mp4';link.click()
}
