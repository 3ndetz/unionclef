import sys; sys.path.insert(0,'C:/Repos/pet/unionclef/deploy/runner/artifacts/survexp-20261222/patch')
from blk import W
w=W(sys.argv[1],'OW'); x0,x1,z0,z1,yt,yb=map(int,sys.argv[2:8])
print('top solid y per cell (last two digits), x%d..%d'%(x0,x1))
for z in range(z0,z1+1):
    r=[]
    for x in range(x0,x1+1):
        for y in range(yt,yb-1,-1):
            b=w.get(x,y,z)
            if b not in('air','cave_air','short_grass','tall_grass','fern','large_fern','leaf_litter','snow','bush','dead_bush','?'): r.append('%2d%s'%(y%100,{'water':'~'}.get(b,b[0]))); break
        else: r.append(' . ')
    print(z,' '.join(r))
