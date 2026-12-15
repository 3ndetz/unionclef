"""Standalone UC-01 turntable, strip-down and wing deployment at 60 fps."""
from pathlib import Path
exec(Path('shell.py').read_text(encoding='utf-8-sig'))
exec(src[src.index('# Continuous studio cove'):src.index('def pose')])
S.frame_start=1;S.frame_end=600;S.render.fps=60;S.render.fps_base=1
S.render.resolution_x=1920;S.render.resolution_y=1080;S.render.resolution_percentage=100
for i in range(600):
 t=i/60
 k=ease((t-1.6)*1.6)-ease((t-5.3)*1.35)
 u=ease((t-6.88)*1.7)
 angle=.1+.58*sin(.84*t)
 cam.location=(14*sin(angle),-14*cos(angle),5.5+.72*sin(1.7*t))
 aim(cam,(0,0,2.52+.46*k))
 cam.data.ortho_scale=10.6+2.7*k+4.4*u
 head.location.z=3.8+1.07*k
 head.rotation_euler.z=.22*sin(3*t)
 eye.rotation_euler.z=.15*cos(4*t)
 cover.location=(-1.87*k,-.6-1.1*k,2.408+.11*k)
 cover.rotation_euler.z=-.25*k
 core.location.y=-.434-1.61*k
 rotor.rotation_euler.y=t*3
 for j,side in enumerate([-1,1]):
  arms[j].location.x=side*(1.085+1.35*k)
  arms[j].rotation_euler.y=-side*(.097+.1*k+.22*u)
  wings[j].scale=(.0001+u,)*3
  wings[j].rotation_euler.y=-side*(1.17*u+.12*sin(t*9))
 for o in [cam,head,eye,cover,core,rotor]+arms+wings:
  for path in ['location','rotation_euler','scale']:o.keyframe_insert(data_path=path,frame=i+1)
 cam.data.keyframe_insert(data_path='ortho_scale',frame=i+1)
for name,j in [('UC-01',1),('Open',97),('Route controller',168),('Reassemble',319),('Elytra',414)]:S.timeline_markers.new(name,frame=j)
S.frame_set(183)
for screen in b.data.screens:
 for area in screen.areas:
  if area.type=='VIEW_3D':
   v=area.spaces.active;v.region_3d.view_perspective='CAMERA';v.overlay.show_overlays=False;v.shading.color_type='MATERIAL'
S.render.filepath='//render/UC-'
file=str(Path('out/UC-01.blend').resolve())
b.ops.wm.save_as_mainfile(filepath=file,compress=True)
b.ops.wm.open_mainfile(filepath=file)
s=b.context.scene
assert s.objects['Optics'].location.z>4.5 and s.camera.data.ortho_scale>11
assert len(s.timeline_markers)==5 and s.objects['Optics'].animation_data
s.frame_set(511)
assert s.objects['Wing'].scale.x>.99 and s.objects['Optics'].location.z<4
print('UC-01 verified',len(s.objects),s.render.fps,s.frame_end)
