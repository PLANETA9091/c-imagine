// CIME ABI2 fragment path: client prepass evaluated source animation once
// per native map vertex, then fragment reconstructs only raw local part basis.
// Exact original source static part AABB avoids decoding/raycasting all cubes.
bool cimNativeEntityPartSlab(vec3 lo,vec3 hi,vec3 ro,vec3 rd,float cap){
 lo-=vec3(.000001);hi+=vec3(.000001);float a=.00001,b=cap;
 for(int k=0;k<3;k++){
  if(abs(rd[k])<1.e-12){if(ro[k]<lo[k]||ro[k]>hi[k])return false;}
  else{float x=(lo[k]-ro[k])/rd[k],y=(hi[k]-ro[k])/rd[k];a=max(a,min(x,y));b=min(b,max(x,y));if(b<a)return false;}
 }
 return true;
}
bool cimNativeEntityCompactRay(uint z,sampler2D raw,CimNativeEntityPage h,uvec4 actorRoot,uvec4 anglesPacked[6],uint sourcePackedLight,vec3 ro,vec3 rd,out CimNativeEntityHit best){
 if(h.abi!=2u||h.parts==0u||h.parts>8u||!cimNativeEntitySourceGeometryEnvironmentCandidate(raw,h))return false;
 uint state[81];if(!cimNativeEntityRawState(raw,h,state)||state[6]!=sourcePackedLight)return false;
 vec4 rootRaw=uintBitsToFloat(actorRoot);mat4 root;mat3 rootNormal;
 if(!cimEntityNativeWrapperPose(z,rootRaw.xyz,rootRaw.w,1.,true,root,rootNormal))return false;
 vec3 ld0,ld1,sourceLight;if(!cimNativeEntitySourceLight(raw,h,sourcePackedLight,ld0,ld1,sourceLight))return false;
 CimCompressedMaterial tex;if(!cimNativeEntityOriginalMaterial(raw,h,tex))return false;
 best=CimNativeEntityHit(1.e20,vec4(0),0u);float fogStart=uintBitsToFloat(state[78]);
 for(uint part=0u;part<h.parts;part++){
  CimNativeEntityPartDirectory d;if(!cimNativeEntityReadPartDirectory(raw,h,part,d))return false;
  if(d.count==0u)continue;
  mat4 pose;mat3 normal;if(!cimNativeEntityCompactPart(raw,h,z,part,cimNativeEntityCompactAngles(anglesPacked,part),root,rootNormal,pose,normal))return false;
  mat3 linear=mat3(pose);float det=determinant(linear);if(abs(det)<.001||isnan(det)||isinf(det))return false;
  mat3 inv=inverse(linear);vec3 localRo=inv*(ro-pose[3].xyz),localRd=inv*rd;
  if(!cimNativeEntityPartSlab(d.lo,d.hi,localRo,localRd,best.t))continue;
  for(uint j=0u;j<d.count;j++){
   uint i=d.first+j,actualPart;vec3 rawNormal,p[4];vec2 uv[4];if(!cimNativeEntityQuad(raw,h,i,actualPart,rawNormal,p,uv)||actualPart!=part)return false;
   vec3 hit0,hit1;bool a=cimNativeEntityRayTriangle(localRo,localRd,p[0],p[1],p[2],best.t,hit0),b=cimNativeEntityRayTriangle(localRo,localRd,p[2],p[3],p[0],best.t,hit1);
   if(a&&hit0.x==best.t&&i+1u<best.quad)a=false;if(b&&hit1.x==best.t&&i+1u<best.quad)b=false;if(!a&&!b)continue;
   vec3 n=normal*rawNormal;vec3 nativeNormal=vec3(ivec3(clamp(n,vec3(-1),vec3(1))*127.))/127.;
   float diffuse=min(1.,(max(0.,dot(ld0,nativeNormal))+max(0.,dot(ld1,nativeNormal)))*.6+.4);
   float fogDistances[4];for(int k=0;k<4;k++){vec3 world=(pose*vec4(p[k],1.)).xyz;fogDistances[k]=state[79]==1u?max(length(world.xz),abs(world.y)):length(world);}
   if(a&&!cimNativeEntityRayTriangleColor(raw,tex,uv,ivec3(0,1,2),hit0,nativeNormal,diffuse,sourceLight,fogDistances,fogStart,i,best))return false;
   if(b&&hit1.x<=best.t&&!cimNativeEntityRayTriangleColor(raw,tex,uv,ivec3(2,3,0),hit1,nativeNormal,diffuse,sourceLight,fogDistances,fogStart,i,best))return false;
  }
 }
 return best.quad!=0u;
}
