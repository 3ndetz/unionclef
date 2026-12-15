from pathlib import Path
import sys,base64,json,re
sys.path.insert(0,'../../pitch')
import tts
P=Path('voice');P.mkdir(exist_ok=True)
lines={
 'open':'<|emotion:determination|>Gentlemen!<|prosody:pause|> Put down the poetry.',
 'lab':'<|emotion:determination|>En-detz Labs! The original Aperture Science.',
 'world':'<|emotion:contemplation|>In your universe, Valve put us in a video game.',
 'him':'<|emotion:determination|>In ours, we put the video game in HIM!',
 'apart':"<|style:shouting|>Take him apart!",
 'union':'<|emotion:determination|>Union Clef!<|prosody:pause|> Comes fully assembled.',
 'void':"<|style:whispering|>There goes the warranty.",
 'brains':"<|emotion:determination|>Your agent does the thinking. We do the arms and legs!",
 'engine':"<|emotion:determination|>Inside, Tungsten! Breadth first search for the chase. A star for the road.",
 'gap':"<|emotion:anger|>What road? There's a hole in the road!",
 'physics':"<|emotion:determination|>So we simulate the jump. Different inputs. Different futures. Tick by tick!",
 'branch':"<|emotion:contemplation|>In this universe, he lands. In that one?",
 'promotion':"<|emotion:determination|>We're hiring.",
 'again':"<|style:shouting|>Run it again!",
 'walk':"<|emotion:anger|>Why in the hell is he still walking?",
 'wings':"<|style:shouting|>Give the man wings!",
 'flight':"<|emotion:determination|>One command. Three rockets. Five hundred blocks!",
 'arrival':"<|emotion:determination|>Right on the money!",
 'sonnet':"<|emotion:contemplation|>Now he can write you a sonnet.",
 'wood':"<|emotion:determination|>On paper.<|prosody:pause|> From the tree.",
 'contract':"<|style:shouting|>That he punched!",
 'last':"<|emotion:determination|>Union Clef. Put your intelligence to work!",
 'deny':"<|emotion:anger|>Request for a parachute?<|prosody:pause|> Denied!",
 'tests':"<|emotion:anger|>I asked for nineteen. They said there are only eighteen!",
 'more':"<|style:shouting|>So build more courses!",
}
if __name__=='__main__':
 for n in sys.argv[1:] or lines:
  k=n.split('-')[0];line=lines[k]
  f=P/(n+'.wav')
  try:
   if not f.exists():
    ref='data:audio/wav;base64,'+base64.b64encode(Path(tts.REF).read_bytes()).decode()
    data=tts.post('/tts',dict(text=line,ref_audio=ref,ref_text=tts.REF_TEXT,seed=2178+list(lines).index(k)+int(n.split('-')[-1] if '-' in n else 0)*191,temperature=.86,top_p=.94))
    f.write_bytes(base64.b64decode(data['audio'].split('base64,')[-1]))
   txt=f.with_suffix('.txt')
   if not txt.exists():txt.write_text(tts.stt(f),encoding='utf8')
   print(n,txt.read_text(encoding='utf8')[:150],flush=True)
  except Exception as e:print(n,type(e).__name__,getattr(e,'code',None),flush=True)
