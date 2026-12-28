import sys; sys.path.insert(0,'C:/Repos/pet/unionclef/deploy/runner/artifacts/survexp-20261222/patch')
from blk import W
w=W(sys.argv[1]); x,z,y0,y1,r=map(int,sys.argv[2:7]); from collections import Counter
leg={'air':'.','netherrack':'n','lava':'L','crimson_stem':'S','warped_stem':'S','nether_wart_block':'w','warped_wart_block':'w','cobblestone':'c','soul_sand':'s','soul_soil':'s','blackstone':'b','basalt':'B','gravel':'g','nether_bricks':'#','crimson_nylium':'N','warped_nylium':'N','shroomlight':'*','bedrock':'X'}
for y in range(y1,y0-1,-1):
    print('y%3d'%y,'  '.join(''.join(leg.get(w.get(xx,y,zz),'?') for xx in range(x-r,x+r+1)) for zz in range(z-3,z+4)))
