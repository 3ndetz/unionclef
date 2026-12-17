from pathlib import Path
import json,nbtlib
base=Path('../../../deploy/runner')
root=base/'artifacts/survival-20261215'
uid='cb8367e9-7b5a-367c-a805-35160ec93aba'
def snap(name):
 cp=base/'checkpoints'/name
 w=cp/'world'
 s=json.loads((w/'stats'/(uid+'.json')).read_text())['stats']
 p=nbtlib.load(w/'playerdata'/(uid+'.dat'))
 m=json.loads((cp/'meta.json').read_text())['exploration']['NETHER']
 items=[sum(int(i['count']) for i in p['Inventory'] if i['id']=='minecraft:'+key) for key in ('ender_pearl','blaze_rod','stone_pickaxe')]
 stats=[s['minecraft:'+a].get('minecraft:'+b,0) for a,b in [('mined','netherrack'),('crafted','stone_pickaxe'),('broken','stone_pickaxe'),('used','stone_pickaxe')]]
 return set(map(tuple,m)),items,stats,[round(float(x),2) for x in p['Pos']],round(float(p['Health']),2)
def evidence():
 a,b,c,d=map(snap,('dec15-step-stepA','dec15-step-reserveB','cp1217-1429-t715','cp1217-1429-t794'))
 def delta(m,n):return [y-x for x,y in zip(m[2],n[2])]
 rows=[r for r in map(json.loads,(root/'reserveB-ticks.jsonl').read_text().splitlines()) if r['event']=='end-client-tick']
 assert a[0]<b[0] and (len(a[0]),len(b[0]))==(405,832)
 assert a[1]==[14,0,1] and b[1]==[14,0,3]
 assert b[3]==[230.16,14,-286.5] and (a[4],b[4])==(19.69,20)
 assert delta(a,b)==[712,6,4,734] and delta(c,d)==[86,2,2,86]
 assert len(rows)==18138 and min(r['hp'] for r in rows)==19 and not any(r['lava'] for r in rows)
 log=(root/'reserveB.log').read_text(encoding='utf16')
 assert all(t in log for t in ('405/405','distinct positions: 34','GAMER_SMOKE: FAIL'))
 route=[[round(r['pos'][k]/16,3) for k in (0,2)] for r in rows[::20]+[rows[-1]]]
 return sorted(a[0]),sorted(b[0]-a[0]),route
if __name__=='__main__':
 result=evidence()
 print([len(a) for a in result],result[2][0],result[2][-1])
 assert 'const data='+json.dumps(result) in Path('film.js').read_text(encoding='utf-8-sig')
