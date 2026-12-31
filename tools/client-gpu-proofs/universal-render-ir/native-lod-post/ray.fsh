#version 330
#extension GL_ARB_separate_shader_objects : require
uniform sampler2D L0Sampler;
uniform sampler2D L1Sampler;
uniform sampler2D L2Sampler;
uniform sampler2D L3Sampler;
uniform sampler2D L4Sampler;
layout(location=0) in vec2 texCoord;
layout(location=0) out vec4 fragColor;
// Exact proof camera. Production needs native world camera relay and true scene-depth integration.
const vec3 ORIGIN=vec3(24.,22.,32.);
const vec3 TARGET=vec3(8.,4.,8.);
const float NEAR=.1, FAR=128., TAN_HALF_FOV=.41421356;
uvec4 node(int l,ivec3 cell){int n=16>>l;ivec3 p=cell>>l;int i=(p.y*n+p.z)*n+p.x;
 if(l==4)return uvec4(round(texelFetch(L4Sampler,ivec2(0),0)*255.));
 if(l==3)return uvec4(round(texelFetch(L3Sampler,ivec2(i%4,i/4),0)*255.));
 if(l==2)return uvec4(round(texelFetch(L2Sampler,ivec2(i%8,i/8),0)*255.));
 if(l==1)return uvec4(round(texelFetch(L1Sampler,ivec2(i%32,i/32),0)*255.));
 return uvec4(round(texelFetch(L0Sampler,ivec2(i%64,i/64),0)*255.));
}
vec2 box(vec3 o,vec3 inv,vec3 mn,vec3 mx){vec3 a=(mn-o)*inv,b=(mx-o)*inv;vec3 lo=min(a,b),hi=max(a,b);return vec2(max(max(lo.x,lo.y),lo.z),min(min(hi.x,hi.y),hi.z));}
// Exact post-boundary cell from ray/plane parameter, not a fixed epsilon
// along the ray (which can skip genuine narrow occupied interval).
ivec3 cellAt(vec3 o,vec3 d,vec3 inv,float t){
 vec3 p=o+d*t;ivec3 c=ivec3(floor(p));
 for(int k=0;k<3;k++){
  if(abs(d[k])<1.e-12)continue;
  float lo=(float(c[k])-o[k])*inv[k],hi=(float(c[k]+1)-o[k])*inv[k];
  if(d[k]>0.){if(t<lo)c[k]--;else if(t>=hi)c[k]++;}
  else{if(t>=lo)c[k]--;else if(t<hi)c[k]++;}
 }
 return c;
}
void main(){
 vec3 f=normalize(TARGET-ORIGIN),right=normalize(cross(f,vec3(0,1,0))),up=cross(right,f);vec2 ndc=texCoord*2.-1.;vec3 dir=normalize(f+TAN_HALF_FOV*(right*ndc.x+up*ndc.y));vec3 inv=1./dir;vec2 root=box(ORIGIN,inv,vec3(0),vec3(16));uint status=0u,key=65535u,reads=0u;float hit=FAR;bool finished=false;
 if(root.y>=max(root.x,0.)){
  float t=max(root.x,0.);int maxLevel=4;
  for(int step=0;step<96;step++){
   if(t>root.y+.00001){finished=true;break;}
   ivec3 cell=cellAt(ORIGIN,dir,inv,t);if(any(lessThan(cell,ivec3(0)))||any(greaterThanEqual(cell,ivec3(16)))){finished=true;break;}
   bool moved=false;
   for(int l=maxLevel;l>=0;l--){
    uvec4 v=node(l,cell);reads++;uint coverage=v.b&7u;
    if(coverage==1u){int size=1<<l;vec3 lower=vec3((cell>>l)<<l);vec2 b=box(ORIGIN,inv,lower,lower+vec3(size));if(b.y<=t){status=3u;finished=true;break;}t=b.y;ivec3 nextCell=cellAt(ORIGIN,dir,inv,t);ivec3 xorCell=cell^nextCell;int change=xorCell.x|xorCell.y|xorCell.z;maxLevel=0;for(int k=1;k<=4;k++)if((change>>k)!=0)maxLevel=k;moved=true;break;}
    if(coverage==2u&&(v.b&8u)!=0u){key=v.r|(v.g<<8u);status=1u;hit=t;finished=true;break;}
    if(l==0){status=coverage==4u?2u:3u;key=v.r|(v.g<<8u);hit=t;finished=true;break;}
   }
   if(finished)break;if(!moved){status=3u;finished=true;break;}
  }
  if(!finished)status=3u;
 }
 // Encoded hit diagnostic, not final material illustration. Alpha = actual GPU node lookups, saturation explicitly bounded.
 fragColor=vec4(float(key&255u),float(key>>8u),float(status),float(min(reads,255u)))/255.;
 float vz=dot(dir*hit,f);gl_FragDepth=status==1u?clamp(.5*((FAR+NEAR)/(FAR-NEAR)-2.*FAR*NEAR/((FAR-NEAR)*vz))+.5,0.,1.):1.;
}
