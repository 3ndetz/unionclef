from pathlib import Path
import json
root=Path('../../../deploy/runner/artifacts/survival-20261215')
def evidence():
 out=[]
 pathX=[]
 for k,name in enumerate(['sillReturn','stowReturn']):
  log=(root/(name+'.log')).read_text(encoding='utf16')
  path=Path(log.splitlines()[1].split('artifacts: ')[1])
  for i,f in enumerate(sorted(path.glob('mob_endermen_return*/roof-return-ticks-*.jsonl'))):
   rows=[r for r in map(json.loads,f.read_text().splitlines()) if r['event']=='end-client-tick']
   j=next(j for j,r in enumerate(rows) if all(abs(a-b)<.0001 for a,b in zip(r['pos'],[-.08,-60,.5])))
   rows=rows[j:]
   entry=log.split('--- mob_endermen_return (')[i+1].split('=> mob_endermen_return: ')
   assert entry[1].startswith('PASS') and 'remaining=0 kills=2' in entry[0] and 'dmgTaken=0.0 ' in entry[0]
   def centre(r):
    x,y,z=r['pos']
    return r['ground'] and 0<=x<1 and 0<=z<1
   def moving(r):return r['keys'][:4]!='....'
   def delay(pred):return next(r['age']-rows[0]['age'] for r in rows if pred(r))
   key=delay(moving)
   back=delay(lambda r:centre(r) and r['tasks'][-1:] == ['EndermanShelterTask'])
   quiet=next(r['age']-rows[0]['age'] for h,r in enumerate(rows[:-19]) if all(centre(q) and not moving(q) and q['age']==r['age']+l for l,q in enumerate(rows[h:h+20])))
   peak=round(max(r['pos'][0] for r in rows if r['age']<=rows[0]['age']+quiet+19),3)
   if k and i==0:
    pathX=[[r['age']-rows[0]['age'],round(r['pos'][0],4)] for r in rows[:23]]
   out.append([key,back,quiet,peak])
 return out,pathX
if __name__=='__main__':
 results=evidence()
 print(results[0])
 assert 'const data='+json.dumps(results) in Path('film.js').read_text(encoding='utf-8-sig')
