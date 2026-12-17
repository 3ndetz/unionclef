from pathlib import Path
import io,json,nbtlib,zlib,math
base=Path('../../../deploy/runner')
root=base/'artifacts/survival-20261215'
def column(world):
 path=world/'DIM-1/region/r.0.0.mca'
 with path.open('rb') as f:
  f.seek(4*(24+32*8))
  f.seek(int.from_bytes(f.read(3),'big')*4096)
  n=int.from_bytes(f.read(4),'big')
  assert f.read(1)==b'\x02'
  chunk=nbtlib.File.parse(io.BytesIO(zlib.decompress(f.read(n-1))))
 assert (chunk['xPos'],chunk['zPos'])==(24,8)
 def block(x,y):
  state=next(s for s in chunk['sections'] if s['Y']==y//16)['block_states']
  pal=state['palette']
  bits=max(4,(len(pal)-1).bit_length())
  index,offset=divmod(256*(y%16)+16*4+x%16,64//bits)
  num=(int(state['data'][index])>>(offset*bits))&((1<<bits)-1) if len(pal)>1 else 0
  return str(pal[num]['Name']).split(':')[1]
 return [[block(x,y) for y in range(31,40)] for x in (392,393)]
def evidence():
 out=[]
 for label in ('stepA','reserveA'):
  world=base/'checkpoints'/('dec15-step-'+label)/'world'
  player=nbtlib.load(world/'playerdata/cb8367e9-7b5a-367c-a805-35160ec93aba.dat')
  items=[sum(int(i['count']) for i in player['Inventory'] if i['id']=='minecraft:'+key) for key in ('ender_pearl','blaze_rod')]
  out.append([column(world),items])
 rows={r['seq']:r for r in map(json.loads,(root/'reserveA-ticks.jsonl').read_text().splitlines())}
 assert out[0][0][0][:7]==['lava']+['air']*4+['gravel']*2
 assert out[1][0][0]==['lava']+['air']*8
 assert [x[1] for x in out]==[[14,0],[0,0]]
 assert rows[3489]['ground'] and not rows[3490]['ground']
 assert all(rows[j]['keys']=='.......' for j in range(3489,3496))
 assert min(j for j,r in rows.items() if r['lava'])==3504
 assert sum(r['lava'] and r['event']=='end-client-tick' for r in rows.values())==53
 assert rows[3555]['hp']==0 and rows[3554]['hp']>0
 log=(root/'reserveA.log').read_text(encoding='utf16')
 client=(root/'reserveA-client.log').read_text(encoding='utf8',errors='replace')
 assert all(s in log for s in ['restored 405/405','456 known chunks','tried to swim in lava'])
 assert 'mining 3 block(s) at 393, 39, 132' in client and 'feet=392, 38, 132 wp=393, 37, 132' in client
 trace=[[j,*[round(x,3) for x in r['pos']],r['keys']] for j,r in rows.items() if 3489<=j<=3504 and r['event']=='end-client-tick']
 return out,trace
if __name__=='__main__':
 result=evidence()
 print(result[1])
 assert 'const data='+json.dumps(result) in Path('film.js').read_text(encoding='utf-8-sig')
