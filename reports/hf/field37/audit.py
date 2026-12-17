from pathlib import Path
import math,json,statistics,re
root=Path('../../../deploy/runner/artifacts/survival-20261215')
def evidence():
 out=[]
 for k,name in enumerate(['stowTerrain','reserveTerrain']):
  log=(root/(name+'.log')).read_text(encoding='utf16')
  path=Path(log.splitlines()[1].split('artifacts: ')[1])
  for i,f in enumerate(sorted(path.glob('nav_follow_lava*/follow-ticks-*.jsonl'))):
   entry=log.split('--- nav_follow_lava (')[i+1].split('=> nav_follow_lava: ')
   rows=list(map(json.loads,f.read_text().splitlines()))
   active=[r for r in rows if r.get('followPos')]
   late=[math.dist(r['pos'],r['followPos']) for r in active if 50<=r['followPos'][0]<=60]
   cross=next(r for r in active if r['pos'][0]>=27)
   delay=next(r['epochMs'] for r in rows if r['keys'][:4]!='....')-next(r['epochMs'] for r in rows if r['event']=='follow-loaded-start')
   gap=round(statistics.mean(late),2)
   assert f'last={gap:.2f}' in entry[0] and f'ms={delay} ' in entry[0]
   assert min(r['hp'] for r in rows)==20 and not any(r['lava'] for r in rows)
   assert 'caught the stand and released movement after removal' in entry[0]
   if k:
    measured=[r for r in active if 9<=r['followPos'][0]<=60]
    assert all(len(set(r[key] for r in measured))==1 for key in ['followBlockSearches','followPhysicsSearches'])
   route=[[round(r['pos'][0],3),round(r['pos'][2],3),round(r['followPos'][0],3)] for r in active]
   out.append([gap,delay,entry[1][:4],route])
 assert [r[0] for r in out]==[29.78,30.08,2.79,2.81]
 assert [r[2] for r in out]==['FAIL','FAIL','FAIL','PASS']
 assert [r[1] for r in out[2:]]==[44,2]
 return out
if __name__=='__main__':
 results=evidence()
 print([r[:3] for r in results])
 assert 'const data='+json.dumps(results) in Path('film.js').read_text(encoding='utf-8-sig')
