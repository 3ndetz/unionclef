from pathlib import Path
import ast,json
root=Path('../../../deploy/runner/artifacts/survival-20261215')
def evidence():
 out=[]
 for k,name in enumerate(['batchGrid','stowGrid']):
  log=(root/(name+'.log')).read_text(encoding='utf16')
  path=Path(log.splitlines()[1].split('artifacts: ')[1])
  for i,f in enumerate(sorted(path.glob('gamer_packed_table*/packed-table-ticks-*.jsonl'))):
   entry=log.split('--- gamer_packed_table (')[i+1].split('=> gamer_packed_table: ')
   assert entry[1].startswith(['FAIL','PASS'][k])
   line=next(l for l in entry[0].splitlines() if 'room at the loose table' in l)
   scores=ast.literal_eval(line.split('scores=')[1])
   got=[scores[n] for n in ('ucTableGot','ucTableMade','ucSandOut','ucStoneOut')]
   assert got==[k,0,1,0]
   rows=list(map(json.loads,f.read_text().splitlines()))
   n=sum(r['event']=='end-client-tick' and 'EnsureFreeInventorySlotTask' in r.get('tasks',[]) for r in rows)
   if k: assert n==6
   out.append(got+[n])
 assert len(out)==4
 return out
if __name__=='__main__':
 results=evidence()
 print(results)
 assert 'const data='+json.dumps(results) in Path('film.js').read_text(encoding='utf-8-sig')
