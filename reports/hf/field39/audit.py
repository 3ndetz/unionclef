from pathlib import Path
import ast,json
root=Path('../../../deploy/runner/artifacts/survival-20261215')
def evidence():
 out=[]
 for k,name in enumerate(['reserveStock','gravelWindow','gravelInput']):
  log=(root/(name+'.log')).read_text(encoding='utf16')
  runs=log.split('--- gamer_window_craft (')[1:]
  assert len(runs)==[2,2,3][k]
  for part in runs:
   section,tail=part.split('=> gamer_window_craft: ',1)
   rec=ast.literal_eval(section.split('two inventory window clicks with no worker click  ')[1].splitlines()[0])
   clicks=rec['clicks']
   assert rec['position']==[394,132]
   checks=[[c['item'].split(':')[1],c['count'],c['before'],c['after'],c['cleared']] for c in clicks]
   assert checks[0][:2]==['stick',4]
   assert tail.startswith('PASS' if k==2 else 'FAIL')
   if k==0:assert len(checks)==1 and rec['error']=='no screen' and checks[0][2:]==[80,80,True]
   if k==1:assert len(checks)==1 and checks[0][2:4]==[80,81]
   if k==2:
    assert checks==[['stick',4,81,81,True],['crafting_table',1,92,92,True]]
    assert ast.literal_eval(section.split('scores=')[1].split(' deaths=')[0])==dict(ucBirchTable=1,ucBirchSticks=4,ucBirchPick=1,ucBirchStone=2)
   out.append([tail[:4],checks])
 return out
if __name__=='__main__':
 results=evidence()
 print([r[0] for r in results])
 assert 'const data='+json.dumps(results) in Path('film.js').read_text(encoding='utf-8-sig')
