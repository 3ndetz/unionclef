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
 let chords=[[38,53,57,60,64],[43,53,59,62,64],[36,52,55,59,62],[41,52,57,60,64],[35,50,53,57,62],[40,50,56,60,64],[33,48,52,55,59],[45,55,61,64,70]]
 let order=[2,6,4,7,0,1,3,2,6,7,0,1,5,4,6,7,4,5,0,1,3,4,5,1,2,3,1,2]
 let riffs=[[4,2,1,3],[1,2,4,2],[3,1,4,3],[2,4,1,2]]
 for(let b=0;b<28;b++){
  let t=b*2,ch=chords[order[b]],soft=b===7||b===13||b===16||b===20,final=b===27
  let bass=ch[0]
  for(let j=0;j<(final?1:4);j++){
   let x=t+j*.5,root=bass+[0,7,12,b%2?7:5][j]
   if(!soft||j===0){
    tone(x,root,final?1.52:.6,.24,'sine',-.09);tone(x,root+12,.28,.064,'triangle',-.12)
    if(j%2===0)tone(x,48,.24,.14,'sine',0,-24)
    brush(x+.32,7400,.085,.075,.42);if(j%2)brush(x,1650,.18,.11,-.42)
   }
  }
  for(let off of final?[0]:soft?[.32]:[.25,.875,1.625]){
   for(let j=1;j<=4;j++)tone(t+off+.008*j,ch[j],final?1.7:.38,.054,'triangle',-.5+.18*j)
  }
  if(!soft&&!final){
   let riff=riffs[(b+(b>13?1:0))%4]
   for(let j=0;j<4;j++){
    let x=t+[0,.375,1.0,1.625][j],m=ch[riff[j]]+(b%4===3?0:12)
    if(b%4===1&&j===2)continue
    tone(x,m,.52,.113,'triangle',.28);tone(x,m+12,.18,.041,'sine',.36)
   }
  }
 }
 for(let t of [0,2.6,4.5,10,16,18.5,20.7,25,30,35,38,42,45,47.5,54]){
  tone(t,56,.32,.23,'sine',0,-26);brush(t,2400,.14,.12,-.1)
 }
 for(let t of [4.5,42,47.5]){
  for(let j=0;j<3;j++){tone(t+j*.087,[76,83,88][j],.92,.17,'sine',j*.38-.38)}
 }
 for(let x of [2.1,4.5,16,35,47.5]){
  tone(x-.12,57,.49,.126,'sine',-.35,21);brush(x,4900,.38,.16,.12)
 }
 for(let k=0;k<4;k++)tone(.1+.087*k,52+k*2,.24,.065,'sine',k/10-.6)
 tone(16.65,58,.71,.18,'triangle',0,-32)
 for(let t of [5.1,5.6,6.1,6.6,7.1,7.6,8.1,8.6,42.15,42.65,43.15,43.65,44.15,44.65,45.15,45.65,46.15])brush(t,3600,.16,.22,.21)
 for(let j=0;j<5;j++)tone(26.5+j*1.5,75,.09,.085,'sine',.25)
 for(let t of [18.7,19.4,20,38.25,39,39.75,40.5,41.25])for(let f of [73,80,89])tone(t,f,.19,.042,'sine',.18,-1)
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
 let link=document.createElement('a');link.href=href;link.download='Field-Notes-15.mp4';link.click()
}
