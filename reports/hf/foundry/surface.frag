#version 430
in vec3 N;
in vec3 P;
flat in int kind;
flat in float part;
flat in float paint;
uniform float shadow;
uniform vec3 eye;
layout(location=0) out vec4 paintCol;
layout(location=1) out vec4 plane;
const vec3 colors[20]=vec3[](
 vec3(.96,.967,1), vec3(.125,.124,.145),vec3(.047,.045,.057),
 vec3(.29,.30,.34),vec3(.034,.328,.333),vec3(.043,.854,1),
 vec3(.69,.701,.717),vec3(1),vec3(.98,.203,.046),vec3(.91,.656,.134),
 vec3(.54,.55,.57),vec3(.28,.306,.312),vec3(.72,.79,.78),
 vec3(.98,.403,.06),vec3(.698,.50,.29),vec3(.339,.584,.31),vec3(.99,.835,.269),vec3(.57,.74,.29),vec3(.24,.50,.61),vec3(.06,.68,.72)
);
void main(){
 vec3 n=normalize(N);
 if(shadow>.5){paintCol=vec4(.514,.535,.566,1);plane=vec4(0,0,0,-1);return;}
 vec3 col=colors[kind];
 if(kind==14||kind==15||kind==17){
   vec3 cell=floor(P*5.2);
   float tex=fract(sin(dot(cell,vec3(57.177,12.319,7.44)))*4114.);
   col*=.83+.31*tex;
 }
 if(kind==0){
   if(paint==1)col=vec3(1,.783,.09);
   if(paint==2)col=vec3(.99,.162,.065);
   if(paint==3)col=vec3(.44,.8,.972);
   if(paint==4)col=vec3(.155,.183,.22);
   if(paint==5)col=mix(vec3(.919,.903,.812),vec3(.145,.147,.152),step(.59,fract((P.y+P.x*.35+P.z)*2.1)));
 }
 vec3 l=normalize(vec3(.56,-.52,.83));
 float d=dot(n,l);
 float k=.79+.17*d+.041*smoothstep(-.13,-.08,d)+.04*smoothstep(.71,.74,d);
 vec3 tint=mix(vec3(.83,.851,.968),vec3(1.0,.994,.96),.5+.5*d);
 float spec=pow(max(0.,dot(n,normalize(l+eye))),34.);
 float rim=pow(1.-clamp(dot(n,eye),0.,1.),3.);
 vec3 rgb=col*k*tint+vec3(.093,.089,.104)*rim+.084*spec;
 if(kind==2||kind==3||kind==6||kind==9)rgb+=.13*step(.47,spec)+.09*pow(max(dot(n,normalize(vec3(-.2,-1,.71))),0.),14.);
 if(kind==5||kind==7||kind==13||kind==19)rgb=col;
 paintCol=vec4(rgb,smoothstep(2.2,8.0,P.y));plane=vec4(n,part);
}
