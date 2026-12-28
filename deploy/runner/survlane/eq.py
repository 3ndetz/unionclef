# inv.py CHECKPOINT... : player inventory, position and health in a save
import gzip,struct,glob,sys
def rd(b):
    i=0
    def u(f):
        nonlocal i
        n=struct.calcsize(f);v=struct.unpack_from(f,b,i)[0];i+=n;return v
    def s():
        nonlocal i
        n=u('>H');v=b[i:i+n].decode('utf8','replace');i+=n;return v
    def p(t):
        nonlocal i
        if t in (1,2,3,4,5,6):return u('>'+'bhiqfd'[t-1])
        if t==8:return s()
        if t in (7,11,12):n=u('>i');i+={7:1,11:4,12:8}[t]*n;return None
        if t==9:
            k=u('>b');n=u('>i');return [p(k) for _ in range(n)]
        d={}
        while True:
            k=u('>b')
            if k==0:return d
            nm=s();d[nm]=p(k)
    t=u('>b');s();return p(t)
R='C:/Users/jayra/AppData/Local/Temp/wt-surv/deploy/runner/checkpoints/'
for n in sys.argv[1:]:
    for f in glob.glob(R+n+'/world/**/playerdata/*.dat',recursive=True):
        d=rd(gzip.open(f).read()); print(n,d.get("Health"),[(k,v.get("id")[10:],(v.get("components") or {}).get("minecraft:damage")) for k,v in (d.get("equipment") or {}).items()], [(x["id"][10:],(x.get("components") or {}).get("minecraft:damage")) for x in d["Inventory"] if any(q in x["id"] for q in ("sword","axe","shield"))])
