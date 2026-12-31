// CIME original source native entity cube page ABI1/2. Immutable original model
// parts/geometry, original texture, source pose+scalar SSA. Raw source entity
// state only; no source frame mesh or intermediate pose. Render publication
// remains fail-closed until actual original source native light recipe supplied.
struct CimNativeEntityPage {uint abi,epoch,parts,quads,rest,directory,quad,pose,poseCount,poseFNV,scalar,scalarCount,scalarFNV,scalarResult,textureOff,width,height,end,bank,envMode;uvec4 life;};
bool cimNativeEntityWord(sampler2D raw,uint offset,out uint w){return cimOpticalWord(raw,ivec2(0),offset,5u,w);}
bool cimNativeEntityPageHeader(sampler2D raw,out CimNativeEntityPage h){
 uint w[32],fnv=0x811c9dc5u;if(textureSize(raw,0)!=ivec2(128))return false;
 for(uint i=0u;i<32u;i++){if(!cimNativeEntityWord(raw,i*5u,w[i]))return false;if(i<31u)fnv=(fnv^w[i])*0x01000193u;}
 if(w[0]!=0x43494d45u||(w[1]!=1u&&w[1]!=2u)||w[2]==0u||w[3]!=1u||w[4]==0u||w[4]>16u||w[5]==0u||w[5]>128u||w[6]!=160u||w[7]!=81u||w[8]!=2048u||w[9]!=2048u||w[10]!=(w[1]==2u?w[30]+w[4]*45u:w[9]+w[4]*45u)||w[11]!=w[10]+w[5]*120u||w[12]==0u||w[12]>128u||w[14]!=w[11]+w[12]*20u||w[15]==0u||w[15]>128u||w[17]>=w[15]||w[18]!=w[14]+w[15]*20u||w[19]==0u||w[19]>256u||w[20]==0u||w[20]>256u||w[21]<=w[18]||w[21]>15872u||w[22]==0u||w[27]==0u||w[28]==0u||w[29]>1u||(w[1]==1u?w[30]!=0u:w[30]!=w[9]+w[4]*45u)||w[31]!=fnv)return false;
 h=CimNativeEntityPage(w[1],w[2],w[4],w[5],w[9],w[30],w[10],w[11],w[12],w[13],w[14],w[15],w[16],w[17],w[18],w[19],w[20],w[21],w[22],w[29],uvec4(w[23],w[24],w[25],w[26]));return any(notEqual(h.life,uvec4(0)));
}
bool cimNativeEntityReadOps(sampler2D raw,uint off,uint n,out uvec4 ops[128]){
 if(n==0u||n>128u)return false;for(int i=0;i<128;i++)ops[i]=uvec4(0);
 for(uint i=0u;i<n;i++)for(uint k=0u;k<4u;k++)if(!cimNativeEntityWord(raw,off+(i*4u+k)*5u,ops[int(i)][int(k)]))return false;
 return true;
}
bool cimNativeEntityRawState(sampler2D raw,CimNativeEntityPage h,out uint w[81]){
 uint fnv=0x811c9dc5u;for(uint i=0u;i<81u;i++){if(!cimNativeEntityWord(raw,160u+i*5u,w[i]))return false;if(i<80u)fnv=(fnv^w[i])*0x01000193u;}
 if(w[0]>0x7fffffffu||w[1]==0u||w[2]==0u||w[4]>7u||(w[4]&4u)==0u||w[5]>2u||w[6]>0x00f000f0u||(w[6]&0xff0fff0fu)!=0u||w[7]!=655360u||w[8]!=0xffffffffu||all(equal(uvec4(w[9],w[10],w[11],w[12]),uvec4(0)))||any(notEqual(uvec4(w[13],w[14],w[15],w[16]),h.life))||w[38]==0u||w[38]>32u||w[80]!=fnv)return false;
 if((w[4]&1u)==0u&&w[5]==0u)return false;
 if((w[4]&1u)!=0u&&w[5]!=0u)return false;
 for(uint i=39u+w[38];i<75u;i++)if(w[i]!=0u)return false;
 if(w[5]!=2u&&any(notEqual(uvec3(w[75],w[76],w[77]),uvec3(0))))return false;
 if(w[79]>1u||!cimSourceEntityFinite(uintBitsToFloat(w[78])))return false;
 return true;
}
bool cimNativeEntityOriginalMaterial(sampler2D raw,CimNativeEntityPage h,out CimCompressedMaterial t){
 if(!cimCompressedMaterialHeader(raw,ivec2(0),h.textureOff,t)||t.width!=h.width||t.height!=h.height||t.end!=h.end-h.textureOff)return false;return true;
}
bool cimNativeEntityQuad(sampler2D raw,CimNativeEntityPage h,uint index,out uint part,out vec3 n,out vec3 p[4],out vec2 uv[4]){
 if(index>=h.quads)return false;uint w[24];for(uint k=0u;k<24u;k++)if(!cimNativeEntityWord(raw,h.quad+index*120u+k*5u,w[k]))return false;
 part=w[0];if(part>=h.parts)return false;n=uintBitsToFloat(uvec3(w[1],w[2],w[3]));if(any(isnan(n))||any(isinf(n))||abs(length(n)-1.)>.0001)return false;
 for(uint i=0u;i<4u;i++){uint a=4u+i*5u;p[int(i)]=uintBitsToFloat(uvec3(w[a],w[a+1u],w[a+2u]))*.0625;uv[int(i)]=uintBitsToFloat(uvec2(w[a+3u],w[a+4u]));if(any(isnan(p[int(i)]))||any(isinf(p[int(i)]))||any(greaterThan(abs(p[int(i)]),vec3(16)))||any(isnan(uv[int(i)]))||any(isinf(uv[int(i)]))||any(lessThan(uv[int(i)],vec2(0)))||any(greaterThan(uv[int(i)],vec2(1))))return false;}
 return true;
}
// Diagnostic original source geometry computation only. The caller must not
// publish visible original lighting until native same-frame recipe qualifies.
bool cimNativeEntityEvaluateRawPose(uint z,sampler2D raw,CimNativeEntityPage h,ivec3 cameraI,vec3 cameraF,
 out uint pose[144],out vec3 position,out float bodyYaw,out float sourceScale,out uint packedLight,out bool baby){
 uint w[81];if(!cimNativeEntityRawState(raw,h,w))return false;packedLight=w[6];for(int i=0;i<144;i++)pose[i]=0u;
 for(uint i=0u;i<h.parts*9u;i++)if(!cimNativeEntityWord(raw,h.rest+i*5u,pose[int(i)]))return false;
 uvec4 ops[128];if(!cimNativeEntityReadOps(raw,h.scalar,h.scalarCount,ops))return false;
 uint scalarRaw[32];for(int i=0;i<32;i++)scalarRaw[i]=(uint(i)<w[38])?w[39+i]:0u;
 float bob;if(!cimEvaluateNativeEntityScalar(z,ops,h.scalarCount,h.scalarFNV,scalarRaw,w[38],h.scalarResult,bob))return false;
 uint args[5];bool riding=(w[4]&1u)!=0u;baby=(w[4]&2u)!=0u;
 if(!cimLivingNativeSetupInputs(z,uintBitsToFloat(w[3]),uintBitsToFloat(uvec2(w[29],w[30])),uintBitsToFloat(uvec2(w[31],w[32])),uintBitsToFloat(uvec2(w[33],w[34])),uintBitsToFloat(uvec3(w[75],w[76],w[77])),bob,true,riding,false,vec2(0),baby,false,args,bodyYaw))return false;
 // Source current legacy actual native getters are explicitly dev only. For
 // known actual source nonliving riders (mode0) these two args computed locally.
 if(w[5]==1u){float wp=uintBitsToFloat(w[36]),ws=uintBitsToFloat(w[37]);args[0]=floatBitsToUint(baby?cimSourceRoundStock(z,wp*3.):wp);args[1]=floatBitsToUint(min(ws,1.));}
 if(!cimNativeEntityReadOps(raw,h.pose,h.poseCount,ops)||!cimEvaluateNativeEntityAnimation(z,ops,h.poseCount,h.poseFNV,h.parts*9u,args,5u,pose))return false;
 ivec3 pi=ivec3(w[17],w[18],w[19])-cameraI,ci=ivec3(w[23],w[24],w[25])-cameraI;
 vec3 pf=uintBitsToFloat(uvec3(w[20],w[21],w[22])),cf=uintBitsToFloat(uvec3(w[26],w[27],w[28]));
 if(any(greaterThan(abs(pi),ivec3(32768)))||any(greaterThan(abs(ci),ivec3(32768)))||any(isnan(pf))||any(isnan(cf))||any(lessThan(pf,vec3(0)))||any(greaterThanEqual(pf,vec3(1)))||any(lessThan(cf,vec3(0)))||any(greaterThanEqual(cf,vec3(1))))return false;
 position=mix(vec3(pi)+pf+cameraF,vec3(ci)+cf+cameraF,uintBitsToFloat(w[3]));sourceScale=uintBitsToFloat(w[35]);return true;
}
bool cimNativeEntityEvaluateGeometry(uint z,sampler2D raw,CimNativeEntityPage h,ivec3 cameraI,vec3 cameraF,
 out mat4 parts[16],out mat3 normals[16],out uint packedLight){
 uint pose[144];vec3 position;float bodyYaw,sourceScale;bool baby;
 if(!cimNativeEntityEvaluateRawPose(z,raw,h,cameraI,cameraF,pose,position,bodyYaw,sourceScale,packedLight,baby))return false;
 mat4 root;mat3 rootNormal;if(!cimEntityNativeWrapperPose(z,position,bodyYaw,sourceScale,!baby,root,rootNormal))return false;
 for(uint i=0u;i<h.parts;i++){uint a=i*9u;mat4 m;mat3 n;
  if(!cimEntityNativeLocalTransform(z,uintBitsToFloat(uvec3(pose[int(a)],pose[int(a+1u)],pose[int(a+2u)])),uintBitsToFloat(uvec3(pose[int(a+3u)],pose[int(a+4u)],pose[int(a+5u)])),uintBitsToFloat(uvec3(pose[int(a+6u)],pose[int(a+7u)],pose[int(a+8u)])),m,n)||!cimEntityNativeConcatPart(z,root,rootNormal,m,n,parts[int(i)],normals[int(i)]))return false;
 }
 return true;
}
bool cimNativeEntitySourceGeometryEnvironmentCandidate(sampler2D raw,CimNativeEntityPage h){
 uint w[81];return h.envMode==1u&&cimNativeEntityRawState(raw,h,w)&&w[5]!=1u;
} // actual coherent source lighting and device renderer qualification remain separate
