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
// Source Catnip shortest-angle interpolation, *only* for native input angles
// already exactly on a 1/128-degree grid. No server approximation/rounding of
// source input. Binary64 native modulo and shortest diff are exact in this
// range as integers; source final float cast uses compensated product/sum.
// Source actual JVM CPU controls exact in this declared subset, but actual
// target shader driver and real native transform linkage not yet qualified.
float cimAffineRound(uint z,float x){return uintBitsToFloat(floatBitsToUint(x)^z);}
vec2 cimAffineTwoSum(uint z,float a,float b){
 float s=cimAffineRound(z,a+b),bv=cimAffineRound(z,s-a);
 return vec2(s,cimAffineRound(z,cimAffineRound(z,a-cimAffineRound(z,s-bv))+cimAffineRound(z,b-bv)));
}
vec2 cimAffineTwoAdd(uint z,vec2 a,float b){vec2 t=cimAffineTwoSum(z,a.x,b);return cimAffineTwoSum(z,t.x,cimAffineRound(z,t.y+a.y));}
vec2 cimAffineTwoProduct(uint z,float a,float b){
 float p=cimAffineRound(z,a*b);
 float t=cimAffineRound(z,4097.*a),ah=cimAffineRound(z,t-cimAffineRound(z,t-a)),al=cimAffineRound(z,a-ah);
 float u=cimAffineRound(z,4097.*b),bh=cimAffineRound(z,u-cimAffineRound(z,u-b)),bl=cimAffineRound(z,b-bh);
 float e=cimAffineRound(z,cimAffineRound(z,ah*bh)-p);
 e=cimAffineRound(z,e+cimAffineRound(z,ah*bl));e=cimAffineRound(z,e+cimAffineRound(z,al*bh));e=cimAffineRound(z,e+cimAffineRound(z,al*bl));
 return vec2(p,e);
}
int cimNativeAffineSignedRem360(int x){uint r=uint(abs(x))%46080u;return x<0?-int(r):int(r);}
bool cimNativeAffineSourceAngleLerpQuantized(uint z,float partial,float previous,float current,out float angle){
 if(z!=0u||!cimNativeAffineFinite(previous)||!cimNativeAffineFinite(current)||!cimNativeAffineFinite(partial)||
 abs(previous)>65536.||abs(current)>65536.||partial<0.||partial>1.||
 (partial!=0.&&partial<1./16777216.))return false;
 // Current exact original getAngle(partial==1) branch is independent of angle interpolation.
 if(partial==1.){angle=current;return true;}
 float a=previous*128.,b=current*128.;
 if(a!=trunc(a)||b!=trunc(b)||floatBitsToUint(previous)==0x80000000u||floatBitsToUint(current)==0x80000000u)return false;
 int ar=cimNativeAffineSignedRem360(int(a)),br=cimNativeAffineSignedRem360(int(b));
 // Original JVM drem truncates toward zero; GLSL negative % is not used.
 int d=int(uint(cimNativeAffineSignedRem360(br-ar)+69120)%46080u)-23040;
 float shortest=float(d)/128.;
 vec2 res=cimAffineTwoAdd(z,cimAffineTwoProduct(z,shortest,partial),previous);
 angle=cimAffineRound(z,res.x+res.y);return true;
}
