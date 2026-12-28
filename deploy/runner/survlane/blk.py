# blk.py: read blocks of a saved dimension. W(name, dim).get(x,y,z)
import zlib,struct,glob,sys,math
class N:
    def __init__(s,b): s.b=b; s.i=0
    def u(s,f):
        n=struct.calcsize(f); v=struct.unpack_from(f,s.b,s.i)[0]; s.i+=n; return v
    def st(s):
        n=s.u('>H'); v=s.b[s.i:s.i+n].decode('utf8','replace'); s.i+=n; return v
    def p(s,t):
        if t in (1,2,3,4,5,6): return s.u('>'+'bhiqfd'[t-1])
        if t==8: return s.st()
        if t in (7,11,12):
            n=s.u('>i'); f={7:'b',11:'i',12:'Q'}[t]; v=struct.unpack_from('>%d%s'%(n,f),s.b,s.i); s.i+=struct.calcsize('>%d%s'%(n,f)); return v
        if t==9:
            k=s.u('>b'); n=s.u('>i'); return [s.p(k) for _ in range(n)]
        d={}
        while True:
            k=s.u('>b')
            if k==0: return d
            nm=s.st(); d[nm]=s.p(k)
class W:
    def __init__(s,save,dim='DIM-1'):
        g=glob.glob('C:/Users/jayra/AppData/Local/Temp/wt-surv/deploy/runner/checkpoints/'+save+('/world/region' if dim=='OW' else '/world/**/'+dim+'/region'),recursive=True)
        s.r=g[0]; s.c={}
    def chunk(s,cx,cz):
        if (cx,cz) in s.c: return s.c[cx,cz]
        o={}
        try:
            b=open('%s/r.%d.%d.mca'%(s.r,cx>>5,cz>>5),'rb').read()
            e=struct.unpack_from('>I',b,4*((cx&31)+(cz&31)*32))[0]
            if e:
                q=(e>>8)*4096; n,k=struct.unpack_from('>IB',b,q); x=N(zlib.decompress(b[q+5:q+4+n])); x.u('>b'); x.st(); d=x.p(10)
                for t in d['sections']:
                    bs=t.get('block_states')
                    if bs: o[t['Y']]=([z['Name'][10:] for z in bs['palette']],bs.get('data'))
        except FileNotFoundError: pass
        s.c[cx,cz]=o; return o
    def get(s,x,y,z):
        t=s.chunk(x>>4,z>>4).get(y>>4)
        if not t: return '?'
        p,d=t
        if not d: return p[0]
        w=max(4,(len(p)-1).bit_length()); per=64//w; i=((y&15)*16+(z&15))*16+(x&15)
        return p[(d[i//per]>>((i%per)*w))&((1<<w)-1)]
