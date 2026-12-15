"""Bake the robot demonstration into an editable, standalone Blender scene."""
from pathlib import Path
src=Path('robot.py').read_text(encoding='utf8')
exec(src[:src.index("if 'cpu' not in args:")].replace("S.frame_set(round(t*24)+1)", "pass"))
S.frame_start=1;S.frame_end=240
for i in range(240):
 S.frame_set(i+1)
 pose(i/24)
 for o in [cam,head,eye,cover,core,rotor]+arms+legs+wings:
  for path in ['location','rotation_euler','scale']:o.keyframe_insert(data_path=path,frame=i+1)
 cam.data.keyframe_insert(data_path='ortho_scale',frame=i+1)
for name,j in [('Optics',1),('Chassis',49),('Disassembly',67),('Exploded view',97),('Route processor',141),('Reassembly',153),('Elytra',197)]:S.timeline_markers.new(name,frame=j)
S.frame_set(97)
for screen in b.data.screens:
 for area in screen.areas:
  if area.type=='VIEW_3D':
   v=area.spaces.active;v.region_3d.view_perspective='CAMERA';v.overlay.show_overlays=False;v.shading.color_type='MATERIAL'
S.render.filepath='//render/UC-'
b.ops.wm.save_as_mainfile(filepath=str(Path('out/UC-01.blend').resolve()),compress=True)
b.ops.wm.open_mainfile(filepath=str(Path('out/UC-01.blend').resolve()))
s=b.context.scene
for frame in (1,49,97,141,240):
 s.frame_set(frame)
 print(frame,round(s.camera.data.ortho_scale,2),round(s.objects['Optics'].location.z,2))
s.frame_set(97)
assert s.objects['Optics'].location.z>4.5 and s.camera.data.ortho_scale>11
assert len(s.timeline_markers)==7 and s.objects['Optics'].animation_data
