#version 430
layout(location=0) in vec3 position;
layout(location=1) in vec3 normal;
layout(location=2) in vec3 id;
uniform mat4 vp;
uniform mat4 bones[12];
uniform float shadow;
uniform float style;
out vec3 N;
out vec3 P;
flat out int kind;
flat out float part;
flat out float paint;
void main(){
 mat4 m=bones[int(id.x)];
 vec4 p=m*vec4(position,1);
 N=normalize(mat3(m)*normal);P=p.xyz;
 kind=int(id.y); part=id.z; paint=style;
 if(shadow>.5){
   p.x-=p.z*.53;p.y+=p.z*.38;p.z=.014;
 }
 gl_Position=vp*p;
}
