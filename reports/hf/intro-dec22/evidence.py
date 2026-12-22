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

for n in ["dec15-step-reserveB","dec15-step-gravelA","dec15-brick-blaze","dec15-step-brickA","dec15-step-brickB","dec15-step-brickC"]: print(n,snap(n)[:2])