from pathlib import Path
import json,re
root=Path('../../../deploy/runner/artifacts/survival-20261215')
def evidence():
 out=[]
 for k,name in enumerate(['reserveGravel','gravelPair']):
  log=(root/(name+'.log')).read_text(encoding='utf16')
  path=Path(log.splitlines()[1].split('artifacts: ')[1])
  for supported,case in enumerate(['nav_gravel_floor','nav_gravel_supported']):
   assert log.count('refreshing clients: '+case+' invalidated')==1-k
   verdict='PASS' if k or supported else 'FAIL'
   assert log.count('=> '+case+': '+verdict)==2
   for f in sorted(path.glob(case+'*/gravel-ticks-*.jsonl')):
    rows=[r for r in map(json.loads,f.read_text().splitlines()) if r['event']=='end-client-tick']
    pos=[[round(x,3) for x in r['pos']] for r in rows]
    low=min(p[1] for p in pos)
    hp=min(r['hp'] for r in rows)
    lava=sum(r['lava'] for r in rows)
    out.append([verdict,hp,lava,low,pos])
 client=(root/'gravelPair-client.log').read_text(encoding='utf8',errors='replace')
 for x in [9,10,11]:assert client.count(f'mining 2 block(s) at {x}, -52, 2')==2
 assert client.count('mining 3 block(s) at 10, -52, 0')==2
 assert log.count('gravel=True wall=True side=True')==2
 assert log.count('gravel=True wall=False side=None')==2
 assert len(out)==8
 assert [r[1:4] for r in out]==[[2,1,-60],[2,2,-60]]+[[20,0,-54]]*6
 assert all(r[4][0]==[9.466,-53,.5] for r in out)
 assert all(r[4][-1][1]==-56 for r in out[:2])
 assert all(16<=r[4][-1][0]<17 for r in out[2:])
 return out
if __name__=='__main__':
 result=evidence()
 print([r[:4] for r in result])
 assert 'const data='+json.dumps(result) in Path('film.js').read_text(encoding='utf-8-sig')
