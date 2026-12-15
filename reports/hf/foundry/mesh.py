"""Flatten bevels and decals but retain pivots for the 60 Hz product animation."""
from pathlib import Path
exec(Path('shell.py').read_text(encoding='utf-8-sig'))
import numpy as np,json
b.context.view_layer.update()
deps=b.context.evaluated_depsgraph_get()
bones=[body,head,eye,core,rotor,cover]+arms+legs+wings
names=['body','head','eye','chip','rotor','lid','armL','armR','legL','legR','wingL','wingR']
parts=[]
for n,o in zip(names,bones):
 parts.append([n,bones.index(o.parent) if o.parent else -1,list(o.location)])
verts=[];ids=[m.name for m in [white,dark,glass,grey,teal,blue,silver,light,orange,copper]]
for i,o in enumerate(S.objects):
 if o.type not in ['MESH','CURVE','FONT']:continue
 p=o.parent
 if p not in bones:continue
 ev=o.evaluated_get(deps)
 geo=ev.to_mesh();geo.calc_loop_triangles()
 geo.transform(p.matrix_world.inverted() @ o.matrix_world);geo.update()
 if not len(geo.loop_triangles):continue
 pos=np.empty(len(geo.vertices)*3,dtype='f');geo.vertices.foreach_get('co',pos)
 normals=np.array([x.vector[:] for x in geo.corner_normals],dtype='f')
 tri=np.array([t.loops[:] for t in geo.loop_triangles],dtype='i').flatten()
 idx=np.array([x.vertex_index for x in geo.loops],dtype='i')[tri]
 mat=geo.materials[0].name
 if mat==fire.name:mat=blue.name
 if mat not in ids:ids.append(mat)
 data=np.column_stack([pos.reshape(-1,3)[idx],normals[tri],np.tile([bones.index(p),ids.index(mat),i+1],(len(idx),1))])
 verts.append(data.astype('f'))
 ev.to_mesh_clear()
data=np.vstack(verts)
np.save('work/mesh.npy',data)
Path('work/rig.json').write_text(json.dumps([parts,ids]))
print(data.shape,ids)
