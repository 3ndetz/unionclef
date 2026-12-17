from pathlib import Path
import hashlib,json,nbtlib
base=Path('../../../deploy/runner')
root=base/'artifacts/survival-20261215'
uid='cb8367e9-7b5a-367c-a805-35160ec93aba'
def snap(name):
 cp=base/'checkpoints'/name
 w=cp/'world'
 s=json.loads((w/'stats'/(uid+'.json')).read_text())['stats']
 f=w/'playerdata'/(uid+'.dat')
 p=nbtlib.load(f)
 a=json.loads((w/'advancements'/(uid+'.json')).read_text()).get('minecraft:nether/find_fortress',{}).get('done',False)
 items=[sum(int(i['count']) for i in p['Inventory'] if i['id']=='minecraft:'+key) for key in ('ender_pearl','blaze_rod')]
 stats=[s.get('minecraft:'+a,{}).get('minecraft:'+b,0) for a,b in [('killed','blaze'),('picked_up','blaze_rod'),('custom','deaths'),('custom','damage_taken')]]
 return items,stats,[round(float(x),2) for x in p['Pos']],round(float(p['Health']),2),a,hashlib.sha256(f.read_bytes()).hexdigest()[:16]
def evidence():
 a,b,c=map(snap,('dec15-step-reserveB','dec15-step-gravelA','dec15-brick-blaze'))
 assert a[0]==c[0]==[14,0] and b[0]==[0,0]
 assert c[3]==20 and not a[4] and not c[4] and b[4]
 assert a[1][0]==a[1][1]==0 and [y-x for x,y in zip(a[1],b[1])]==[1,0,1,260]
 def read(n):
  raw=(root/n).read_bytes()
  return raw.decode('utf16' if raw.startswith(b'\xff\xfe') else 'utf-8-sig')
 log=read('gravelA.log')
 assert 'post-restore: RAW' in log and 'GAMER_SMOKE: FAIL' in log
 events=read('gravelA-events.log')
 assert '[13:05:05]' in events and 'A Terrible Fortress' in events
 assert '[13:05:23]' in events and 'tried to swim in lava to escape Wither Skeleton' in events
 rows=[r for r in map(json.loads,(root/'gravelA-ticks.jsonl').read_text().splitlines()) if r['event']=='end-client-tick']
 end=next(i for i,r in enumerate(rows) if r['hp']==0)
 route=[[round(x,2) for x in r['pos']] for r in rows[:end:16]+[rows[end]]]
 return [a,b,c,route]
if __name__=='__main__':
 result=evidence()
 print(result[:3],len(result[-1]))
 assert 'const data='+json.dumps(result) in Path('film.js').read_text(encoding='utf-8-sig')
