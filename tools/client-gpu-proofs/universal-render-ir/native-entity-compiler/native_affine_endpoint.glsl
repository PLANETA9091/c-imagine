// Source binary64 point endpoint compact arithmetic. No source renderer role
// implied; admit only source-certified same-frame actual affine render pose.
// Basis columns are source-origin rebased; world integer and fraction separate.
struct CimNativeAffineEndpoint { ivec3 originInt; vec3 originFrac; mat3 basis; };
bool cimNativeAffineFinite(float x){return !(isnan(x)||isinf(x));}
bool cimNativeAffineDecode(ivec3 oi,vec3 of,mat3 b,out CimNativeAffineEndpoint a){
 if(any(isnan(of))||any(isinf(of))||any(lessThan(of,vec3(0)))||any(greaterThanEqual(of,vec3(1))))return false;
 if(any(lessThan(oi,ivec3(-1073741824)))||any(greaterThanEqual(oi,ivec3(1073741824))))return false;
 for(int i=0;i<3;i++){if(any(isnan(b[i]))||any(isinf(b[i]))||any(greaterThan(abs(b[i]),vec3(256))))return false;}
 float d=determinant(b);if(!cimNativeAffineFinite(d)||d<=1.e-8||d>=1.e8)return false;
 a=CimNativeAffineEndpoint(oi,of,b);return true;
}
bool cimNativeAffineCameraRelative(CimNativeAffineEndpoint a,ivec3 ci,vec3 cf,out vec3 t){
 if(any(lessThan(ci,ivec3(-1073741824)))||any(greaterThanEqual(ci,ivec3(1073741824)))||
 any(isnan(cf))||any(isinf(cf))||any(lessThan(cf,vec3(0)))||any(greaterThanEqual(cf,vec3(1))))return false;
 ivec3 di=a.originInt-ci;
 if(any(greaterThan(abs(di),ivec3(32768))))return false;
 t=vec3(di)+(a.originFrac-cf);return true;
}
vec3 cimNativeAffineWorldPoint(CimNativeAffineEndpoint a,vec3 relativeOrigin,vec3 v){return relativeOrigin+a.basis*v;}
vec3 cimNativeAffineWorldNormal(CimNativeAffineEndpoint a,vec3 n){return normalize(transpose(inverse(a.basis))*n);}
void cimNativeAffineLocalRay(CimNativeAffineEndpoint a,vec3 relativeOrigin,vec3 ro,vec3 rd,out vec3 localO,out vec3 localD){
 mat3 inv=inverse(a.basis);localO=inv*(ro-relativeOrigin);localD=inv*rd;
 // Preserve ray parameter; do not normalize transformed direction.
}
// Source-native root LERP + identity local model program, only when source
// exact bytecode compiler admitted the receiver. Source native source renderer
// position anchors come from xOld/current, NOT simulation toGlobalVector.
bool cimNativeAffineRootIdentityLerp(ivec3 pi,vec3 pf,ivec3 ni,vec3 nf,
 ivec3 cameraI,vec3 cameraF,float nativePartial,float maxDelta,out vec3 relativeOrigin){
 if(!cimNativeAffineFinite(nativePartial)||nativePartial<0.||nativePartial>1.||
    !cimNativeAffineFinite(maxDelta)||maxDelta<=0.||maxDelta>64.)return false;
 CimNativeAffineEndpoint a,b; if(!cimNativeAffineDecode(pi,pf,mat3(1),a)||!cimNativeAffineDecode(ni,nf,mat3(1),b))return false;
 vec3 t;if(!cimNativeAffineCameraRelative(a,cameraI,cameraF,t))return false;
 ivec3 di=ni-pi; if(any(greaterThan(abs(di),ivec3(65))))return false;
 vec3 delta=vec3(di)+(nf-pf);if(any(greaterThan(abs(delta),vec3(maxDelta))))return false;
 relativeOrigin=t+nativePartial*delta;return true;
}
// Original pure native Translate.nudge(int) source method. JVM long multiplies
// and adds are modulo 2^64; only bits16..26 are observed, so uint modulo2^32
// exactly retains them. Source renderer object runtime ID is authoritative.
vec3 cimNativeAffineSourceNudge(uint sourceRuntimeID){
 uint m=sourceRuntimeID*31u*493286711u;
 m=m*m*97199825u+m*98761u;
 vec3 v=vec3((m>>16u)&7u,(m>>20u)&7u,(m>>24u)&7u);
 return ((v+vec3(.5))/8.-vec3(.5))*.004;
}
