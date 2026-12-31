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
// Source exact typed axis local stack operator: translate native nudge;
// optional +0.5 translation, original positive-axis quaternion rotation,
// -0.5 translation. Original JVM PoseTransformStack/JOML matrix sequence
// 600150/600150 checked. Device sin rounding/readback not qualified.
float cimAffineNativeJomlCos(uint z,float s,float angle){
 float c=sqrt(cimAffineRound(z,1.-cimAffineRound(z,s*s)));
 float a=cimAffineRound(z,angle+1.5707964);
 float d=cimAffineRound(z,a/6.2831855),t=cimAffineRound(z,float(int(d))*6.2831855);
 float b=cimAffineRound(z,a-t);if(b<0.)b=cimAffineRound(z,6.2831855+b);
 return b>=3.1415927?-c:c;
}
mat3 cimNativeAffineQuaternionMatrix(uint z,vec4 q){
 float ww=cimAffineRound(z,q.w*q.w),xx=cimAffineRound(z,q.x*q.x);
 float yy=cimAffineRound(z,q.y*q.y),zz=cimAffineRound(z,q.z*q.z);
 float xy=cimAffineRound(z,q.x*q.y),xz=cimAffineRound(z,q.x*q.z),yz=cimAffineRound(z,q.y*q.z);
 float xw=cimAffineRound(z,q.x*q.w),yw=cimAffineRound(z,q.y*q.w),zw=cimAffineRound(z,q.z*q.w);
 float m00=cimAffineRound(z,cimAffineRound(z,cimAffineRound(z,ww+xx)-yy)-zz);
 float m11=cimAffineRound(z,cimAffineRound(z,cimAffineRound(z,ww-xx)+yy)-zz);
 float m22=cimAffineRound(z,cimAffineRound(z,cimAffineRound(z,ww-xx)-yy)+zz);
 return mat3(m00,2.*cimAffineRound(z,xy+zw),2.*cimAffineRound(z,xz-yw),
             2.*cimAffineRound(z,xy-zw),m11,2.*cimAffineRound(z,yz+xw),
             2.*cimAffineRound(z,xz+yw),2.*cimAffineRound(z,yz-xw),m22);
}
float cimNativeAffineNativeTranslateUncenter(uint z,mat3 m,vec3 t,int i){
 float c=cimAffineRound(z,cimAffineRound(z,m[2][i]*(-.5))+t[i]);
 c=cimAffineRound(z,cimAffineRound(z,m[1][i]*(-.5))+c);
 return cimAffineRound(z,cimAffineRound(z,m[0][i]*(-.5))+c);
}
bool cimNativeAffineAxisLocalPose(uint z,uint sourceRuntimeID,uint axis,float nativePrevious,float nativeCurrent,float nativePartial,out mat4 localPose,out mat3 localNormal){
 if(z!=0u||axis>3u)return false;
 vec3 t=cimNativeAffineSourceNudge(sourceRuntimeID);localNormal=mat3(1.);
 if(axis!=0u){
  float a;if(!cimNativeAffineSourceAngleLerpQuantized(z,nativePartial,nativePrevious,nativeCurrent,a))return false;
  float radians=cimAffineRound(z,.017453292*a);t=vec3(cimAffineRound(z,t.x+.5),cimAffineRound(z,t.y+.5),cimAffineRound(z,t.z+.5));
  if(radians!=0.){
   float h=cimAffineRound(z,radians*.5),sn=sin(h);
   float cs=cimAffineNativeJomlCos(z,sn,h);
   vec3 q=vec3(axis==1u?1.:0.,axis==2u?1.:0.,axis==3u?1.:0.)*sn;
   localNormal=cimNativeAffineQuaternionMatrix(z,vec4(q,cs));
  }
  t=vec3(cimNativeAffineNativeTranslateUncenter(z,localNormal,t,0),cimNativeAffineNativeTranslateUncenter(z,localNormal,t,1),cimNativeAffineNativeTranslateUncenter(z,localNormal,t,2));
 }
 localPose=mat4(vec4(localNormal[0],0),vec4(localNormal[1],0),vec4(localNormal[2],0),vec4(t,1));return true;
}
// Fixed 26-u32 compact raw event projection (104 bytes) from CIAF authenticated
// original source render admission. Full lifetime/provenance and independent
// clock receipt checked OUTSIDE shader by actual native relay. No final matrix,
// no source mesh or computed angle in event. This draws exactly one held source
// partial; continuous source clock acceptance must use bounded clock program.
bool cimAffineU64Less(uvec2 a,uvec2 b){return a.y<b.y||(a.y==b.y&&a.x<b.x);}
bool cimNativeAffineCompactHeld(uint z,uint w[26],uvec2 actualTrackingTick,ivec3 cameraI,vec3 cameraF,
 out mat4 pose,out mat3 normal){
 if(z!=0u||w[0]!=0x46474943u||(w[1]&255u)!=1u)return false;
 uint program=(w[1]>>8u)&255u,axis=w[1]>>16u;
 if(program<1u||program>2u||axis>3u||(program==1u&&axis!=0u))return false;
 uvec2 begin=uvec2(w[20],w[21]),end=uvec2(w[22],w[23]);
 if(cimAffineU64Less(actualTrackingTick,begin)||cimAffineU64Less(end,actualTrackingTick))return false;
 // Bounded lease difference with carry; no wrap acceptance from low bits.
 uint span=end.x-begin.x,borrow=end.x<begin.x?1u:0u;
 if(end.y-begin.y-borrow!=0u||span>6000u)return false;
 ivec3 pi=ivec3(w[4],w[5],w[6]),ni=ivec3(w[10],w[11],w[12]);
 vec3 pf=uintBitsToFloat(uvec3(w[7],w[8],w[9])),nf=uintBitsToFloat(uvec3(w[13],w[14],w[15]));
 float p=uintBitsToFloat(w[3]);vec3 root;
 if(!cimNativeAffineRootIdentityLerp(pi,pf,ni,nf,cameraI,cameraF,p,64.,root))return false;
 if(program==1u){normal=mat3(1);pose=mat4(vec4(1,0,0,0),vec4(0,1,0,0),vec4(0,0,1,0),vec4(root,1));return true;}
 if(!cimNativeAffineAxisLocalPose(z,w[2],axis,uintBitsToFloat(w[16]),uintBitsToFloat(w[17]),p,pose,normal))return false;
 pose[3].xyz+=root;return true;
}
// Source-native ordered non-rider transform program candidate. Explicitly
// gated on original raw vehicle absence and original SynchedEntityData
// direction enum. Runtime ride/reposition branches require their own source
// program and actual parent/vehicle linkage; never silently use this branch.
float cimAffineNativeDotMul(uint z,vec3 a,vec3 b){
 return cimAffineRound(z,cimAffineRound(z,a.x*b.x)+cimAffineRound(z,cimAffineRound(z,a.y*b.y)+cimAffineRound(z,a.z*b.z)));
}
vec3 cimAffineNativeMulVec(uint z,mat3 a,vec3 b){
 return vec3(cimAffineNativeDotMul(z,vec3(a[0].x,a[1].x,a[2].x),b),
             cimAffineNativeDotMul(z,vec3(a[0].y,a[1].y,a[2].y),b),
             cimAffineNativeDotMul(z,vec3(a[0].z,a[1].z,a[2].z),b));
}
mat3 cimAffineNativeOrderedRotate(uint z,mat3 old,uint axis,float degrees){
 float rad=cimAffineRound(z,.017453292*degrees);
 if(rad==0.)return old;
 float h=cimAffineRound(z,rad*.5),sn=sin(h),cs=cimAffineNativeJomlCos(z,sn,h);
 // Original Axis.YP/ZP .rotation dispatches native JOML rotationY/rotationZ.
 vec4 q=axis==2u?vec4(0.,sn,0.,cs):vec4(0.,0.,sn,cs);
 mat3 b=cimNativeAffineQuaternionMatrix(z,q);
 return mat3(cimAffineNativeMulVec(z,old,b[0]),cimAffineNativeMulVec(z,old,b[1]),cimAffineNativeMulVec(z,old,b[2]));
}
bool cimNativeAffineOrderedNoRiderPose(uint z,uint runtimeID,bool sourceVehiclePresent,uint nativeDirectionCode,
 float prevYaw,float yaw,float prevPitch,float pitch,float partial,out mat4 localPose,out mat3 localNormal){
 if(z!=0u||sourceVehiclePresent||nativeDirectionCode>5u)return false;
 float a,b;if(!cimNativeAffineSourceAngleLerpQuantized(z,partial,prevYaw,yaw,a)||!cimNativeAffineSourceAngleLerpQuantized(z,partial,prevPitch,pitch,b))return false;
 // Code = source native 2D steps SOUTH0/WEST1/NORTH2/EAST3;
 // native UP/DOWN4/5 map to default SOUTH by original source getter.
 float initial=nativeDirectionCode<4u?float(nativeDirectionCode)*90.:0.;
 vec3 t=vec3(-.5,0.,-.5),n=cimNativeAffineSourceNudge(runtimeID);
 t=vec3(cimAffineRound(z,t.x+n.x),cimAffineRound(z,t.y+n.y),cimAffineRound(z,t.z+n.z));
 t=vec3(cimAffineRound(z,t.x+.5),cimAffineRound(z,t.y+.5),cimAffineRound(z,t.z+.5));
 localNormal=mat3(1.);
 localNormal=cimAffineNativeOrderedRotate(z,localNormal,2u,-a);
 localNormal=cimAffineNativeOrderedRotate(z,localNormal,3u,b);
 localNormal=cimAffineNativeOrderedRotate(z,localNormal,2u,initial);
 t=vec3(cimNativeAffineNativeTranslateUncenter(z,localNormal,t,0),cimNativeAffineNativeTranslateUncenter(z,localNormal,t,1),cimNativeAffineNativeTranslateUncenter(z,localNormal,t,2));
 localPose=mat4(vec4(localNormal[0],0),vec4(localNormal[1],0),vec4(localNormal[2],0),vec4(t,1));return true;
}
// Extended raw source event for explicit non-rider ordered program. Raw source
// synched direction accessor ID retained as provenance metadata; shader checks
// code only. No fallback if native rider state present.
bool cimNativeAffineCompactHeldV2(uint z,uint w[32],uvec2 actualTrackingTick,ivec3 cameraI,vec3 cameraF,
 out mat4 pose,out mat3 normal){
 if(z!=0u||w[0]!=0x46474943u||w[1]!=0x302u||w[29]!=0u||w[30]>=255u||w[31]!=0u)return false;
 uvec2 begin=uvec2(w[20],w[21]),end=uvec2(w[22],w[23]);
 if(cimAffineU64Less(actualTrackingTick,begin)||cimAffineU64Less(end,actualTrackingTick))return false;
 uint span=end.x-begin.x,borrow=end.x<begin.x?1u:0u;
 if(end.y-begin.y-borrow!=0u||span>6000u)return false;
 ivec3 pi=ivec3(w[4],w[5],w[6]),ni=ivec3(w[10],w[11],w[12]);
 vec3 pf=uintBitsToFloat(uvec3(w[7],w[8],w[9])),nf=uintBitsToFloat(uvec3(w[13],w[14],w[15]));
 float p=uintBitsToFloat(w[3]);vec3 root;
 if(!cimNativeAffineRootIdentityLerp(pi,pf,ni,nf,cameraI,cameraF,p,64.,root))return false;
 if(!cimNativeAffineOrderedNoRiderPose(z,w[2],false,w[28],uintBitsToFloat(w[16]),uintBitsToFloat(w[17]),uintBitsToFloat(w[26]),uintBitsToFloat(w[27]),p,pose,normal))return false;
 pose[3].xyz+=root;return true;
}
