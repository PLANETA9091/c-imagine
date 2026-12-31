#version 330
#extension GL_ARB_separate_shader_objects : require
uniform sampler2D InSampler;
layout(location=0) in vec2 texCoord;
layout(location=0) out vec4 fragColor;
uvec4 bytesAt(ivec2 p){return uvec4(round(texelFetch(InSampler,p,0)*255.));}
uvec4 child(ivec3 p){int k=(p.y*16+p.z)*16+p.x;return bytesAt(ivec2(k%64,k/64));}
void main(){int i=int(gl_FragCoord.y)*32+int(gl_FragCoord.x);ivec3 p=2*ivec3(i%8,i/(8*8),(i/8)%8);uvec4 first=child(p);uint coverage=0u;bool same=true;for(int y=0;y<2;y++)for(int z=0;z<2;z++)for(int x=0;x<2;x++){uvec4 c=child(p+ivec3(x,y,z));coverage|=c.b&7u;same=same&&((c.b&8u)!=0u)&&all(equal(c.rg,first.rg));}uvec2 key=same?first.rg:uvec2(255);fragColor=vec4(key,coverage|(same?8u:0u),0u)/255.;}
