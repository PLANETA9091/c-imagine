// Generic original dispatcher shadow draw operation: receiver facts only.
// The calling layer must hold actual original source ordered blend and
// color-only depth-test authority. Ordinary map text / wavelet OIT are NOT
// eligible. No source output geometry, final radius or final alpha in the wire.
// Source raw page scalars are base192 logical words; caller owns exact decoder.
const uint CIM_SHADOW_RAW_MAGIC=0x43495348u;
const uint CIM_SHADOW_MAX_RECEIVERS=284u;
struct CimShadowRawCaster {
 uint radiusProgram;float baseRadius,scale,strength,ambient,partial;bool baby;
 ivec3 previousBlock,currentBlock;vec3 previousFraction,currentFraction;uint receiverCount;
};
struct CimShadowNativePass {
 bool exactColorOnlyOrderedBlend,exactOriginalProjection,sourceDepthKnown;
 bool receiverFactsComplete,boundedPositionSplit,searchMembershipKnown;
 mat4 sourceShadowProjectionModelView;
 float actualSourceDepth,fogStart,fogEnd;uint fogShape;vec4 fogColor,colorModulator;
};
// Externally supplied raw reader, the same native map base192 decoder as GIK.
// Host authenticates source lifetime/resource generation and raw page FNV.
bool cimShadowRawWord(uint offset,out uint w);
bool cimShadowReadCaster(out CimShadowRawCaster c){
 uint w[25];uint hash=0x811c9dc5u;
 for(uint i=0u;i<25u;i++){if(!cimShadowRawWord(i,w[i]))return false;if(i<24u)hash=(hash^w[i])*0x01000193u;}
 if(w[0]!=CIM_SHADOW_RAW_MAGIC||w[1]!=1u||w[2]>2u||w[5]>1u||w[9]==0u||w[9]>CIM_SHADOW_MAX_RECEIVERS||
    w[22]==0u||w[23]==0u||w[24]!=hash)return false;
 c=CimShadowRawCaster(w[2],uintBitsToFloat(w[3]),uintBitsToFloat(w[4]),uintBitsToFloat(w[6]),uintBitsToFloat(w[7]),uintBitsToFloat(w[8]),w[5]!=0u,
   ivec3(w[10],w[11],w[12]),ivec3(w[16],w[17],w[18]),uintBitsToFloat(uvec3(w[13],w[14],w[15])),uintBitsToFloat(uvec3(w[19],w[20],w[21])),w[9]);
 if(isnan(c.partial)||isinf(c.partial)||c.partial<0.||c.partial>1.||
    any(isnan(c.previousFraction))||any(isinf(c.previousFraction))||any(isnan(c.currentFraction))||any(isinf(c.currentFraction))||
    any(lessThan(c.previousFraction,vec3(0)))||any(greaterThanEqual(c.previousFraction,vec3(1)))||
    any(lessThan(c.currentFraction,vec3(0)))||any(greaterThanEqual(c.currentFraction,vec3(1))))return false;
 return true;
}
bool cimShadowReadReceiver(CimShadowRawCaster c,uint i,ivec3 anchor,out CimNativeEntityShadowReceiver r){
 if(i>=c.receiverCount)return false;
 uint n[11];uint base=25u+11u*i;uint hash=0x811c9dc5u;
 for(uint k=0u;k<11u;k++){if(!cimShadowRawWord(base+k,n[k]))return false;if(k<10u)hash=(hash^n[k])*0x01000193u;}
 if(n[10]!=hash||(n[9]>>15u)!=0u)return false;
 ivec3 p=ivec3(n[0],n[1],n[2])-anchor;if(any(greaterThan(abs(p),ivec3(66))))return false;
 uint f=n[9];r=CimNativeEntityShadowReceiver(p,uintBitsToFloat(uvec3(n[3],n[4],n[5])),uintBitsToFloat(uvec3(n[6],n[7],n[8])),
 f&15u,(f>>4u)&15u,(f>>8u)&15u,(f&4096u)!=0u,(f&8192u)!=0u,(f&16384u)!=0u);
 if(any(isnan(r.shapeLo))||any(isinf(r.shapeLo))||any(isnan(r.shapeHi))||any(isinf(r.shapeHi)))return false;
 return true;
}
bool cimShadowEvaluateSourceReceiver(uint receiver,CimShadowRawCaster c,CimShadowNativePass p,
    ivec3 cameraAnchor,vec3 cameraFraction,vec3 rayOriginAnchor,vec3 rayDirection,out vec4 sourceShadow){
 sourceShadow=vec4(0);
 if(!p.exactColorOnlyOrderedBlend||!p.exactOriginalProjection||!p.sourceDepthKnown||
    !p.receiverFactsComplete||!p.boundedPositionSplit||p.fogShape>1u||rayDirection.y>=0.)return false;
 vec3 previous=vec3(c.previousBlock-cameraAnchor)+c.previousFraction,current=vec3(c.currentBlock-cameraAnchor)+c.currentFraction;
 if(any(greaterThan(abs(previous),vec3(33)))||any(greaterThan(abs(current),vec3(33))))return false;
 // Source current camera-relative point is independent of interpolation.
 // Rebased interpolation is admitted only by the original bounded split proof.
 vec3 interp=vec3(cimLivingSourceLerp(0u,c.partial,previous.x,current.x),
   cimLivingSourceLerp(0u,c.partial,previous.y,current.y),cimLivingSourceLerp(0u,c.partial,previous.z,current.z));
 float radius;if(!cimEntityNativeShadowRadiusProgram(0u,c.radiusProgram,c.baseRadius,c.scale,c.baby,radius))return false;
 CimNativeEntityShadowReceiver r;if(!cimShadowReadReceiver(c,receiver,cameraAnchor,r))return false;
 float hitT;vec2 uv,receiverUV;uint alphaByte;
 if(!cimEntityNativeShadowReceiverLocal(0u,current-cameraFraction,interp,cameraFraction,radius,c.strength,c.ambient,r,
   true,p.boundedPositionSplit,p.searchMembershipKnown,rayOriginAnchor,rayDirection,hitT,uv,alphaByte,receiverUV))return false;
 vec3 hit=rayOriginAnchor+hitT*rayDirection;
 vec3 lo=vec3(r.cell)+r.shapeLo-cameraFraction,hi=vec3(r.cell)+r.shapeHi-cameraFraction;
 vec4 cornerFog=vec4(cimEntityNativeShadowVertexDistance(lo,p.fogShape),
   cimEntityNativeShadowVertexDistance(vec3(lo.x,lo.y,hi.z),p.fogShape),
   cimEntityNativeShadowVertexDistance(vec3(hi.x,lo.y,hi.z),p.fogShape),
   cimEntityNativeShadowVertexDistance(vec3(hi.x,lo.y,lo.z),p.fogShape));
 bool visible;if(!cimEntityNativeShadowSourceDepth(p.sourceShadowProjectionModelView*vec4(hit-cameraFraction,1),p.actualSourceDepth,p.exactOriginalProjection,visible)||!visible)return false;
 float a;if(!cimNativeSourceShadowAlpha(uv,a))return false;
 return cimEntityNativeShadowSourceFragment(alphaByte,a,cimEntityNativeShadowQuadDistance(receiverUV,cornerFog),
   p.fogStart,p.fogEnd,p.fogColor,p.colorModulator,sourceShadow);
}
// Deliberately caller-owned: use actual original source order and independently
// observed destination depth. Never emit this as normal map text or OIT color.
vec4 cimShadowApplyColorOnly(vec4 destination,vec4 sourceShadow){
 return cimEntityNativeShadowColorOnlyBlend(destination,sourceShadow);
}
