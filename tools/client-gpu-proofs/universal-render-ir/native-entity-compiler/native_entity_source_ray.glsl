// Original native entity_cutout_no_cull cube program, actual raw same-frame
// source LightTexture and native diffuse shader directions. No source pixels.
// Current source ABI qualifies opaque/cutout native layer, near original fog
// identity, default original overlay, unit-scale ordinary source wrapper.
struct CimNativeEntityHit{float t;vec4 rgba;uint quad;};
bool cimNativeEntitySourceLight(sampler2D raw,CimNativeEntityPage h,uint packed,out vec3 ld0,out vec3 ld1,out vec3 rgb){
 if(h.envMode!=1u)return false;uint w[15],fnv=0x811c9dc5u;for(uint i=0u;i<15u;i++){if(!cimNativeEntityWord(raw,15872u+i*5u,w[i]))return false;if(i<14u)fnv=(fnv^w[i])*0x01000193u;}
 if(w[0]!=0x43494c44u||w[1]!=1u||any(notEqual(uvec4(w[2],w[3],w[4],w[5]),h.life))||w[12]==0u||w[13]==0u||w[14]!=fnv)return false;
 ld0=uintBitsToFloat(uvec3(w[6],w[7],w[8]));ld1=uintBitsToFloat(uvec3(w[9],w[10],w[11]));
 if(any(isnan(ld0))||any(isnan(ld1))||abs(length(ld0)-1.)>.0001||abs(length(ld1)-1.)>.0001)return false;
 uint e[22];fnv=0x811c9dc5u;for(uint i=0u;i<22u;i++){if(!cimNativeEntityWord(raw,16000u+i*5u,e[i]))return false;if(i<21u)fnv=(fnv^e[i])*0x01000193u;}
 if(e[0]!=0x43494c4du||e[1]!=1u||e[2]!=1u||e[21]!=fnv||e[4]>2147483647u||e[6]>1u||e[11]>1u||e[14]>1u||e[17]>1u||e[18]>1u||e[19]==0u||e[20]==0u||w[13]!=e[19])return false;
 CimSourceLightmapInput x=CimSourceLightmapInput(uintBitsToFloat(e[3]),int(e[4]),uintBitsToFloat(e[5]),e[6]!=0u,uintBitsToFloat(e[7]),uintBitsToFloat(e[8]),uintBitsToFloat(e[9]),uintBitsToFloat(e[10]),e[11]!=0u,uintBitsToFloat(e[12]),uintBitsToFloat(e[13]),e[14]!=0u,uintBitsToFloat(e[15]),uintBitsToFloat(e[16]),e[17]!=0u,e[18]!=0u);
 uvec4 value;if(!cimSourceLightmapTexel(ivec2(int((packed>>4u)&15u),int((packed>>20u)&15u)),x,value)||value.a!=255u)return false;
 rgb=vec3(value.rgb)/255.;return true;
}
bool cimNativeEntityRayTriangle(vec3 ro,vec3 rd,vec3 a,vec3 b,vec3 c,float cap,out vec3 hit){
 vec3 e1=b-a,e2=c-a,p=cross(rd,e2);float det=dot(e1,p);if(abs(det)<=1.e-12)return false;float inv=1./det;vec3 s=ro-a;
 float u=dot(s,p)*inv;if(u<0.||u>1.)return false;vec3 q=cross(s,e1);float v=dot(rd,q)*inv;if(v<0.||u+v>1.)return false;
 float t=dot(e2,q)*inv;if(t<.00001||t>cap)return false;hit=vec3(t,u,v);return true;
}
bool cimNativeEntityRayTriangleColor(sampler2D raw,CimCompressedMaterial tex,vec2 uv[4],ivec3 corners,vec3 hit,vec3 normal,float sourceDiffuse,vec3 sourceLight,float fogDistances[4],float fogStart,uint quad,inout CimNativeEntityHit best){
 vec3 b=vec3(1.-hit.y-hit.z,hit.y,hit.z);vec2 uv0=uv[corners.x]*b.x+uv[corners.y]*b.y+uv[corners.z]*b.z;
 uvec2 pixel=uvec2(clamp(floor(uv0*vec2(tex.width,tex.height)),vec2(0),vec2(tex.width-1u,tex.height-1u)));
 uint rgba;if(!cimCompressedMaterialPixel(raw,ivec2(0),tex,pixel,rgba))return false;
 vec4 color=cimCompressedRGBA(rgba);if(color.a<.1)return true;if(dot(vec3(fogDistances[corners.x],fogDistances[corners.y],fogDistances[corners.z]),b)>fogStart)return false;
 // Native source entity_cutout_no_cull: vertex diffuse (white source vertex
 // color) and default NO_OVERLAY, then original source LightTexture sample.
 color.rgb*=sourceDiffuse;color.rgb*=sourceLight;best=CimNativeEntityHit(hit.x,color,quad+1u);return true;
}
bool cimNativeEntityOriginalRay(sampler2D raw,CimNativeEntityPage h,mat4 poses[16],mat3 normals[16],uint light,vec3 ro,vec3 rd,out CimNativeEntityHit best){
 if(!cimNativeEntitySourceGeometryEnvironmentCandidate(raw,h))return false;vec3 ld0,ld1,sourceLight;
 if(!cimNativeEntitySourceLight(raw,h,light,ld0,ld1,sourceLight))return false;
 CimCompressedMaterial tex;if(!cimNativeEntityOriginalMaterial(raw,h,tex))return false;
 uint rawState[81];if(!cimNativeEntityRawState(raw,h,rawState))return false;float fogStart=uintBitsToFloat(rawState[78]);
 best=CimNativeEntityHit(1.e20,vec4(0),0u);
 for(uint i=0u;i<h.quads;i++){
  uint part;vec3 rawNormal,p[4];vec2 uv[4];if(!cimNativeEntityQuad(raw,h,i,part,rawNormal,p,uv))return false;
  vec3 n=normals[int(part)]*rawNormal;vec3 nativeNormal=vec3(ivec3(clamp(n,vec3(-1.),vec3(1.))*127.))/127.;
  float diffuse=min(1.,(max(0.,dot(ld0,nativeNormal))+max(0.,dot(ld1,nativeNormal)))*.6+.4);
  float fogDistances[4];for(int j=0;j<4;j++){p[j]=(poses[int(part)]*vec4(p[j],1.)).xyz;fogDistances[j]=rawState[79]==1u?max(length(p[j].xz),abs(p[j].y)):length(p[j]);}
  vec3 hit;if(cimNativeEntityRayTriangle(ro,rd,p[0],p[1],p[2],best.t,hit)&&!cimNativeEntityRayTriangleColor(raw,tex,uv,ivec3(0,1,2),hit,nativeNormal,diffuse,sourceLight,fogDistances,fogStart,i,best))return false;
  if(cimNativeEntityRayTriangle(ro,rd,p[2],p[3],p[0],best.t,hit)&&!cimNativeEntityRayTriangleColor(raw,tex,uv,ivec3(2,3,0),hit,nativeNormal,diffuse,sourceLight,fogDistances,fogStart,i,best))return false;
 }
 if(best.quad==0u)return false;
 return true; // source per-vertex native fog-distance interpolation qualified near identity
}
