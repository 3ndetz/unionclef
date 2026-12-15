"""Optional English sidecar, timed to the approved takes. No burn-in over the diagrams."""
from pathlib import Path
import json
D=json.loads(Path('work/cut.json').read_text())
cues=[
 ('lab',0,'Welcome to 3ndetz Labs.'),
 ('lab',1.81,'The original Aperture Science.'),
 ('world',0,'In your universe, Valve put us in a video game.'),
 ('him',0,'In ours, we put the video game in him.'),
 ('poem',0,'Your artificial intelligence can write a sonnet,'),
 ('poem',2.03,'pass the bar exam,'),
 ('poem',3.31,'and explain your own divorce to you.'),
 ('poem',5.49,'Put it in Minecraft,\nand it cannot punch a tree!'),
 ('poem',8.01,'Embarrassing. For everybody.'),
 ('body',0,'So we built it a body.'),
 ('union',0,'Unionclef. Comes fully assembled.'),
 ('apart',0,'Take him apart!'),
 ('brains',0,'Right up here, your artificial intelligence\nsets the goal.'),
 ('brains',2.85,'Get over there.'),
 ('core',0,'Down here, Tungsten figures out how.'),
 ('engine',0,'In a chase, he uses breadth-first search.'),
 ('engine',2.48,'On a road trip, A-star.'),
 ('engine',4.38,'No road? He digs one.'),
 ('gap',0,"What road? There’s a hole in the road!"),
 ('physics',0,'Our physics simulator tries the jump\nwith different inputs.'),
 ('physics',3.23,'Tick by tick.'),
 ('branch',0,'In this universe, he lands.'),
 ('branch',2.12,"In that one, he doesn’t."),
 ('hired',0,"We’re hiring!"),
 ('test',0,'The lab boys built eighteen obstacle courses.'),
 ('test',2.4,'It passes eighteen out of eighteen.'),
 ('test',4.45,'I asked for nineteen.'),
 ('test',5.59,'They said there are only eighteen.'),
 ('test',7.23,'So build more courses!'),
 ('chart',0,'Now, the numbers. Investors love numbers.'),
 ('chart',2.16,'For four months, this lab produced almost nothing.'),
 ('chart',4.26,'Then in July we put an AI agent\non the job of building the AI.'),
 ('chart',7.84,'Look at that line.'),
 ('numbers',0,'Three thousand seven hundred commits.'),
 ('numbers',2.16,'A hundred and thirty-one releases.'),
 ('numbers',5.19,'Nobody in this building has slept since July.'),
 ('numbers',8.03,'Nobody needs to.'),
 ('numbers',9.15,"The machine doesn’t sleep,\nand neither does my accountant."),
 ('walk',0,'Why in the hell is he still walking?'),
 ('wings',0,'Give the man wings!'),
 ('fly',0,'One command. Three rockets.'),
 ('fly',2.24,'Five hundred blocks.'),
 ('land',0,'Right on the money!'),
 ('poem2',0,'Somewhere, in a parallel universe,'),
 ('poem2',2.15,'that man is still walking.'),
 ('send',0,'Send him a brochure.'),
 ('paper',0,'On paper. From the tree.'),
 ('punch',0,'That he punched!'),
 ('logo',0,'Unionclef. Put your intelligence to work!'),
 ('out',-1.22,'')]
def stamp(t):
 ms=round(t*1000)
 return f'{ms//3600000:02}:{ms//60000%60:02}:{ms//1000%60:02},{ms%1000:03}'
lines=[]
for i,((k,j,text),(nextkey,offset,_)) in enumerate(zip(cues,cues[1:]),1):
 a=D[k]+j;b=D[nextkey]+offset-.018
 assert b-a>.72 and '  ' not in text
 lines.append(f'{i}\n{stamp(a)} --> {stamp(b)}\n{text}\n')
Path('out/The-Brochure.en.srt').write_text('\n'.join(lines),encoding='utf-8')
