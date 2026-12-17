from pathlib import Path
import json
root=Path('../../../deploy/runner/artifacts/survival-20261215')
def evidence():
 out=[]
 for name in ['batchShaftDiag','stowShaft']:
  log=(root/(name+'.log')).read_text(encoding='utf16')
  path=Path(log.splitlines()[1].split('artifacts: ')[1])
  for f in sorted(path.glob('pickup_shaft_lip*/shaft-ticks-*.jsonl')):
   rows=list(map(json.loads,f.read_text().splitlines()))
   start=next(r for r in rows if 'GetToDropTask' in str(r))
   start=next(r for r in rows if r['seq']>=start['seq'] and r['event']=='end-client-tick')
   top=next((r for r in rows if r['seq']>=start['seq'] and r['event']=='end-client-tick' and r['ground'] and r['pos'][1]>=-58),None)
   verdict='PASS' if top else 'FAIL'
   ticks=(top or rows[-1])['age']-start['age']
   assert not any(r['lava'] or r['hp']<20 for r in rows)
   entry=log.split('--- pickup_shaft_lip (')[len(out)%2+1].split('=> pickup_shaft_lip: ')[0]
   assert f"start={start['age']} " in entry
   if top: assert f"top={top['age']} " in entry
   count=47 if top else 48
   assert f"'minecraft:netherrack': {count}" in entry and "'minecraft:ender_pearl': 14" in entry
   assert f"pickups={int(bool(top))}" in entry
   if top: assert "'minecraft:warped_stem': 1" in entry
   assert f'=> pickup_shaft_lip: {verdict}' in log
   out.append(ticks)
   if len(out)==3:
    trace=[r['pos'][:2] for r in rows if r['event']=='end-client-tick'][:62]
 assert out==[688,681,45,26]
 return out,[[round(x,3),round(y,3)] for x,y in trace]
if __name__=='__main__':
 ticks,trace=evidence()
 print(ticks,trace[::6])
 assert 'const data='+json.dumps([ticks,trace]) in Path('film.js').read_text(encoding='utf-8-sig')
