// CIME ABI2 compact original source native actor vertex prepass.
// One native map per source actor program, up to 8 parts existing shared
// stock varying budget. Raw source primitive animation executes at vertex;
// fragment receives only client-computed part angles + actor root, no source output.
struct CimNativeEntityPartDirectory {uint first,count;vec3 lo,hi;};
bool cimNativeEntityReadPartDirectory(sampler2D raw,CimNativeEntityPage h,uint index,out CimNativeEntityPartDirectory d){
 if(h.abi!=2u||index>=h.parts)return false;uint w[9];for(uint k=0u;k<9u;k++)if(!cimNativeEntityWord(raw,h.directory+index*45u+k*5u,w[k]))return false;
 if(w[0]!=index||w[1]>h.quads||w[2]>h.quads-w[1])return false;
 vec3 lo=uintBitsToFloat(uvec3(w[3],w[4],w[5])),hi=uintBitsToFloat(uvec3(w[6],w[7],w[8]));
 if(any(isnan(lo))||any(isnan(hi))||any(isinf(lo))||any(isinf(hi))||any(greaterThan(lo,hi)))return false;
 d=CimNativeEntityPartDirectory(w[1],w[2],lo,hi);return true;
}
bool cimNativeEntityCompactPart(sampler2D raw,CimNativeEntityPage h,uint z,uint index,vec3 angles,mat4 root,mat3 rootNormal,out mat4 pose,out mat3 normal){
 if(index>=h.parts)return false;uint q[9];for(uint i=0u;i<9u;i++)if(!cimNativeEntityWord(raw,h.rest+index*45u+i*5u,q[i]))return false;
 mat4 m;mat3 n;if(!cimEntityNativeLocalTransform(z,uintBitsToFloat(uvec3(q[0],q[1],q[2])),angles,uintBitsToFloat(uvec3(q[6],q[7],q[8])),m,n))return false;
 return cimEntityNativeConcatPart(z,root,rootNormal,m,n,pose,normal);
}
bool cimNativeEntityCompactPrepass(uint z,sampler2D raw,CimNativeEntityPage h,ivec3 cameraI,vec3 cameraF,mat4 mvp,
 out uvec4 actorRoot,out uvec4 anglesPacked[6],out vec4 screen,out uint sourceLight){
 if(h.abi!=2u||h.parts==0u||h.parts>8u||!cimNativeEntitySourceGeometryEnvironmentCandidate(raw,h))return false;
 uint poseWords[144];vec3 position;float bodyYaw,scale;bool baby;
 if(!cimNativeEntityEvaluateRawPose(z,raw,h,cameraI,cameraF,poseWords,position,bodyYaw,scale,sourceLight,baby)||baby||scale!=1.)return false;
 mat4 root;mat3 rootNormal;if(!cimEntityNativeWrapperPose(z,position,bodyYaw,scale,true,root,rootNormal))return false;
 actorRoot=floatBitsToUint(vec4(position,bodyYaw));for(int i=0;i<6;i++)anglesPacked[i]=uvec4(0);
 vec2 lo=vec2(1.e20),hi=vec2(-1.e20);bool near=false;uint total=0u;
 // Verify directory exact raw geometry extrema, source part IDs, and that
 // the client-evaluated source opcode program did not alter pivot/scale state.
 for(uint i=0u;i<h.parts;i++){
  uint a=i*9u;for(uint k=0u;k<9u;k++)if(k<3u||k>=6u){uint w;if(!cimNativeEntityWord(raw,h.rest+(a+k)*5u,w)||w!=poseWords[int(a+k)])return false;}
  vec3 angles=uintBitsToFloat(uvec3(poseWords[int(a+3u)],poseWords[int(a+4u)],poseWords[int(a+5u)]));
  for(uint j=0u;j<3u;j++){uint k=i*3u+j;anglesPacked[int(k/4u)][int(k&3u)]=floatBitsToUint(angles[int(j)]);}
  CimNativeEntityPartDirectory d;if(!cimNativeEntityReadPartDirectory(raw,h,i,d))return false;
  if(d.count==0u)continue;total+=d.count;vec3 actualMin=vec3(1.e20),actualMax=vec3(-1.e20);
  for(uint j=0u;j<d.count;j++){uint part;vec3 n,p[4];vec2 uv[4];if(!cimNativeEntityQuad(raw,h,d.first+j,part,n,p,uv)||part!=i)return false;for(int k=0;k<4;k++){actualMin=min(actualMin,p[k]);actualMax=max(actualMax,p[k]);}}
  if(any(notEqual(actualMin,d.lo))||any(notEqual(actualMax,d.hi)))return false;
  mat4 m;mat3 n;if(!cimNativeEntityCompactPart(raw,h,z,i,angles,root,rootNormal,m,n))return false;
  for(int k=0;k<8;k++){vec3 p=vec3((k&1)==0?d.lo.x:d.hi.x,(k&2)==0?d.lo.y:d.hi.y,(k&4)==0?d.lo.z:d.hi.z);vec4 clip=mvp*m*vec4(p,1.);if(clip.w<=.01){near=true;continue;}vec2 q=clip.xy/clip.w;lo=min(lo,q);hi=max(hi,q);}
 }
 if(total!=h.quads)return false;
 if(near)screen=vec4(-1.,-1.,1.,1.);else if(any(greaterThan(lo,hi))||hi.x< -1.||hi.y< -1.||lo.x>1.||lo.y>1.)return false;
 else screen=vec4(clamp(lo-vec2(.0001),vec2(-1),vec2(1)),clamp(hi+vec2(.0001),vec2(-1),vec2(1)));
 return true;
}
vec3 cimNativeEntityCompactAngles(uvec4 packed[6],uint part){
 vec3 a;for(uint j=0u;j<3u;j++){uint k=part*3u+j;a[int(j)]=uintBitsToFloat(packed[int(k/4u)][int(k&3u)]);}return a;
}
