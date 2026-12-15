#version 430
uniform sampler2D ink;
uniform sampler2D info;
uniform sampler2D z;
uniform vec2 res;
uniform vec3 field;
uniform float dots;
in vec2 uv;
out vec4 color;
float noise(vec2 p){return fract(sin(dot(p,vec2(12.9898,78.233)))*43758.5453);}
void main(){
 vec4 a=texture(info,uv);vec4 surface=texture(ink,uv);vec3 c=surface.rgb;float zz=texture(z,uv).r;
 float shadow=0.,edge=0.,ao=0.;
 bool filled=a.w>0.;
 for(int i=0;i<8;i++){
   vec2 dir=vec2(cos(.785398*i),sin(.785398*i));
   vec2 v=uv+dir*1.52/res;
   vec4 b=texture(info,v);
   if(filled||b.a>0.){
    float dd=abs(zz-texture(z,v).r);
    edge=max(edge,max(.85*smoothstep(.00057,.0017,dd),.82*smoothstep(.37,.95,1.-dot(b.xyz,a.xyz))));
    if(b.w!=a.w&&a.w>0.&&b.w>0.)edge=max(edge,.54);
   }
   if(!filled)shadow+=float(texture(info,uv+dir*3.1/res).a<0.)*.125;
   else{
    float dz=zz-texture(z,uv+dir*11./res).r;
    ao+=smoothstep(.00025,.002,dz)*(1.-smoothstep(.003,.011,dz))*.125;
   }
 }
 if(!filled){
  c=field+(.055-.099*length(uv-.52))*vec3(1,1,1.05);
  c=mix(c,c*vec3(.79,.8,.83),.54*float(a.w<0.)+.46*shadow);
 }else{
  c*=1.-.30*ao;
  if(dots>.1){vec2 d=gl_FragCoord.xy*.98;c*=1.-dots*.065*step(1.35,sin(d.x+d.y*.5)+cos(d.y-d.x*.5));}
 }
 vec3 stroke=field.r<.3&&!filled?vec3(.66,.7,.74):vec3(.041,.045,.064);
 c=mix(c,stroke,edge);
 if(a.w<0. && field.b>.8 && field.r<.51)c=vec3(.212,.349,.156);
 if(a.w<0. && field.b>.8 && field.r>.51 && field.r<.61)c=vec3(.55,.65,.71);
 if(filled){
   float far=surface.a;
   c=mix(c,field.r<.3?vec3(.05,.12,.17):vec3(.65,.73,.74),far*.42);
 }
 c+=.019*(noise(gl_FragCoord.xy)-.5);
 color=vec4(c,1);
}
