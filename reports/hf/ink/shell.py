"""UC-02. Lenticular porcelain shells over a machined aluminium endoskeleton."""
from pathlib import Path
src=Path('../multiverse/robot.py').read_text(encoding='utf8')
exec(src[:src.index('body=joint')])
from mathutils import Matrix
def ball(p,x,r,m,rot=(0,0,0),seg=28):
 key=('egg',r,m.name,seg)
 if key in proto:
  o=proto[key].copy();o.data=proto[key].data
 else:
  b.ops.mesh.primitive_uv_sphere_add(segments=seg,ring_count=seg//2,radius=1)
  o=b.context.object;o.data.transform(Matrix.Diagonal((*r,1)))
  for f in o.data.polygons:f.use_smooth=True
  o.data.materials.append(m);proto[key]=o
 o.name=m.name+' shell';o.rotation_euler=rot;return link(o,p,x)
def rod(p,x,y,r,m,end=None):
 x=Vector(x);y=Vector(y);d=(y-x)
 b.ops.mesh.primitive_cone_add(vertices=18,radius1=r,radius2=r if end is None else end,depth=d.length)
 o=b.context.object;o.name='Spindle';o.rotation_euler=d.to_track_quat('Z','Y').to_euler()
 for f in o.data.polygons:f.use_smooth=len(f.vertices)==4
 o.data.materials.append(m);return link(o,p,(x+y)*.5)
def shell(p,loc,dims,lo,hi,m,rot=(0,0,0),u0=0,u1=2*pi):
 # Spherical gore with a rolled edge. Longitudes leave a real seam between plates.
 vs=[];fs=[];nx=40;ny=15
 for j in range(ny+1):
  lat=lo+(hi-lo)*j/ny
  for i in range(nx+1):
   u=u0+(u1-u0)*i/nx
   vs.append((dims[0]*sin(u)*cos(lat),-dims[1]*cos(u)*cos(lat),dims[2]*sin(lat)))
   k=len(vs)-1
   if i*j:fs.append((k-nx-2,k-nx-1,k,k-1))
 data=b.data.meshes.new('Porcelain gore');data.from_pydata(vs,[],fs);data.materials.append(m)
 for f in data.polygons:f.use_smooth=True
 o=link(b.data.objects.new('Fairing',data),p,loc);o.rotation_euler=rot
 o.modifiers.new('Rim','SOLIDIFY').thickness=.027
 return o
def screw(p,x,r=.031):
 disk(p,x,r,.024,grey);rod(p,(x[0]-.61*r,x[1]-.015,x[2]),(x[0]+.61*r,x[1]-.015,x[2]),.005,glass)
body=joint('UC-02',None,(0,0,0));head=joint('Optics',body,(0,0,3.8))
# Finned, tilting optical carriage. The hood is open at the front.
ball(head,(0,.032,0),(.901,.711,.704),dark,seg=48)
shell(head,(0,0,0),(.943,.749,.756),.074,1.569,white)
shell(head,(0,0,0),(.936,.746,.748),-1.566,-.106,white)
shell(head,(0,0,0),(.919,.724,.729),-.071,.024,grey)
for side in [-1,1]:
 for j,(r,m) in enumerate([(.332,glass),(.288,silver),(.263,orange),(.209,white),(.109,dark),(.063,silver)]):
  disk(head,(side*(.889+.023*j),.045,.0),r,.044,m,'x',.006)
 for j in range(3):
  u=.896+j*.09
  rod(head,(side*.938*sin(u),-.75*cos(u),-.085),(side*.938*sin(u),-.75*cos(u),.043),.02,dark)
rod(head,(.53,.237,.536),(.674,.342,1.107),.031,dark,.013)
ball(head,(.675,.343,1.108),(.062,.062,.062),fire,seg=16)
ball(head,(.536,.238,.547),(.105,.103,.08),grey)
# Circular, concentric rangefinder on a movable yoke.
eye=joint('Gimbal',head,(0,-.619,.022))
for j,(r,m) in enumerate([(.594,dark),(.55,silver),(.521,glass),(.467,grey),(.45,dark),(.389,glass),(.34,grey),(.313,glass)]):
 disk(eye,(0,-.043*j,0),r,.076,m,w=.012)
ring(eye,(0,-.191,0),.447,.02,orange)
ball(eye,(0,-.313,0),(.313,.113,.313),glass,seg=40)
ring(eye,(0,-.407,0),.186,.019,fire)
ball(eye,(0,-.422,0),(.134,.052,.134),fire)
ball(eye,(-.054,-.469,.05),(.043,.013,.043),light,seg=16)
ball(eye,(-.158,-.404,.141),(.04,.018,.024),white,seg=16)
for j in range(6):
 u=j*pi/3;screw(eye,(.495*sin(u),-.133,.495*cos(u)),.02)
for j in range(4):disk(body,(0,0,3.002+.058*j),.272-.011*j,.052,grey if j%2 else dark,'z')
# Two longitudinal carapace halves, exposed spine, annular processor bay.
ball(body,(0,.036,2.38),(.815,.57,.824),dark,seg=36)
for side in [-1,1]:
 shell(body,(side*.045,.028,2.399),(.815,.626,.847),-1.39,1.28,white,u0=.71 if side>0 else -3.09,u1=3.09 if side>0 else -.71)
 for j in range(3):
  cable(body,[(side*.43,-.322,2.76),(side*(.587+j*.072),-.391,2.477),(side*(.562+j*.064),-.342,2.076),(side*.246,-.32,1.69)],orange if j==1 else dark,.028)
 disk(body,(side*.821,0,2.739),.245,.294,grey,'x')
 for j in range(3):disk(body,(side*(.828+j*.064),0,2.739),.247-j*.016,.037,orange if j==0 else dark,'x')
ring(body,(0,-.416,2.414),.59,.046,silver)
core=joint('Route controller',body,(0,-.199,2.414))
cover=joint('Hull',body,(0,-.60,2.408))
for j,(r,m) in enumerate([(.536,dark),(.516,silver),(.492,teal),(.438,grey),(.394,glass),(.32,copper),(.26,glass)]):
 disk(core,(0,-j*.059,0),r,.093,m,w=.009)
for i in range(12):
 u=pi*i/6
 rod(core,(.425*sin(u),-.125,.425*cos(u)),(.425*sin(u),-.264,.425*cos(u)),.044,copper)
 screw(core,(.425*sin(u),-.269,.425*cos(u)),.024)
rotor=joint('Search rotor',core,(0,-.409,0))
for i in range(12):
 u=i*pi/6
 ball(rotor,(.216*sin(u),0,.216*cos(u)),(.022,.032,.069),silver if i%2 else fire,(0,u+.37,0),12)
ring(rotor,(0,-.041,0),.15,.016,orange);ball(rotor,(0,-.066,0),(.109,.065,.109),fire)
for j,(r,m) in enumerate([(.609,dark),(.576,orange),(.548,white)]):disk(cover,(0,-j*.052,0),r,.129,m,w=.026)
ball(cover,(0,-.126,0),(.536,.106,.536),white,seg=40)
label(cover,(0,-.24,.043),'UC',.392,dark)
label(cover,(0,-.236,-.17),'0  2',.096,dark)
for j in range(3):
 u=2*pi*j/3;screw(cover,(.45*sin(u),-.192,.45*cos(u)))
arms=[];legs=[];wings=[]
for side in [-1,1]:
 a=joint('Arm',body,(side*1.085,0,2.74));arms.append(a)
 ball(a,(0,0,0),(.281,.306,.284),dark)
 shell(a,(side*.054,0,.0),(.318,.36,.334),-.37,1.555,white,(0,side*.73,0))
 disk(a,(side*.297,0,.024),.153,.086,orange,'x')
 disk(a,(side*.337,0,.024),.103,.04,grey,'x')
 rod(a,(0,0,-.09),(side*.127,0,-.791),.149,grey,.088)
 rod(a,(side*.031,0,-.25),(side*.073,0,-.534),.158,silver,.142)
 rod(a,(-side*.087,-.144,-.219),(side*.02,-.126,-.766),.039,copper)
 rod(a,(side*.119,.106,-.175),(side*.203,.121,-.74),.036,dark)
 cable(a,[(0,.176,-.068),(side*.13,.296,-.326),(side*.149,.154,-.747),(side*.103,.175,-1.192)],orange,.023)
 for j,(r,m) in enumerate([(.198,dark),(.149,silver),(.092,glass)]):disk(a,(side*(.117+j*.087),0,-.761),r,.178-j*.043,m,'x')
 ball(a,(side*.08,-.053,-1.115),(.219,.244,.377),white,(.24,side*.108,0))
 ring(a,(side*.075,-.091,-1.243),.205,.038,orange)
 rod(a,(side*.054,-.09,-1.27),(side*.046,-.131,-1.521),.136,grey,.092)
 ball(a,(side*.056,-.135,-1.532),(.178,.174,.144),dark)
 for i in range(3):
  u=i*2*pi/3
  cable(a,[(side*.056+.113*sin(u),-.135+.112*cos(u),-1.541),(side*.056+.21*sin(u),-.135+.19*cos(u),-1.689),(side*.053+.135*sin(u),-.137+.117*cos(u),-1.875)],grey,.048)
  ball(a,(side*.053+.135*sin(u),-.137+.117*cos(u),-1.875),(.06,.055,.079),dark,seg=12)
 leg=joint('Leg',body,(side*.417,0,1.673));legs.append(leg)
 ball(leg,(0,0,-.048),(.233,.276,.24),dark)
 rod(leg,(0,0,-.112),(side*.097,-.093,-.695),.171,silver,.102)
 for i in [-1,1]:rod(leg,(i*.136,0,-.203),(side*.09+i*.136,-.092,-.696),.036,grey)
 ball(leg,(side*.087,-.102,-.653),(.235,.192,.208),dark)
 for j,m in enumerate([silver,orange,grey]):disk(leg,(side*(.299+j*.023),-.09,-.639),.139-.038*j,.054,m,'x')
 rod(leg,(side*.088,-.061,-.679),(side*.085,.121,-1.427),.118,grey,.093)
 ball(leg,(side*.079,-.04,-.988),(.213,.231,.34),white,(-.206,0,0))
 cable(leg,[(0,.061,-.589),(side*.061,.236,-.82),(side*.054,.201,-1.294)],dark,.028)
 ball(leg,(side*.086,.107,-1.344),(.139,.17,.148),grey)
 ball(leg,(side*.079,-.128,-1.529),(.336,.561,.139),dark)
 ball(leg,(side*.081,-.171,-1.459),(.329,.492,.166),white)
 wing=joint('Wing',body,(side*.544,.508,2.77));wings.append(wing)
 for j in range(5):
  ang=side*(.31*j-.39)
  length=1.48-.101*j
  ball(wing,(-length*sin(ang),0,-length*cos(ang)),(.221,.077,length+.12),white if j<4 else orange,(0,ang,0))
  rod(wing,(0,-.07,0),(-1.6*length*sin(ang),-.07,-1.6*length*cos(ang)),.034,grey,.012)
 ball(wing,(0,0,0),(.212,.153,.211),orange)
ball(body,(0,0,1.683),(.613,.368,.197),dark)
disk(body,(0,-.375,1.693),.105,.056,orange)
