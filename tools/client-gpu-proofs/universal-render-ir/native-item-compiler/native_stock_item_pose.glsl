// Exact Java float division by10 for nonnegative normal lifetime ticks.
// Integer mantissa round-to-nearest-even avoids GLSL reciprocal substitution.
float cimSourceClockDiv10(float x){
 uint b=floatBitsToUint(x),e=(b>>23u)&255u;
 if(b==0u)return 0.;
 if(e<5u||e>=255u)return x/10.; // only subnormal/extreme out-of-domain
 uint m=(b&0x7fffffu)|0x800000u;bool upper=m>=10485760u;
 uint scaled=m*(upper?8u:16u),q=scaled/10u,r=scaled%10u;
 if(r>5u||(r==5u&&(q&1u)!=0u))q++;
 uint ex=e-(upper?3u:4u);if(q==0x1000000u){q>>=1u;ex++;}
 return uintBitsToFloat((ex<<23u)|(q&0x7fffffu));
}
// Runtime zero is validated raw source map word zero: integer bitwise dependency prevents
// driver fusion across source native Java float operations, GLSL 330 portable candidate.
// Actual stock driver must independently verify bit barrier (constant folding concern).
float cimSourceRoundStock(uint runtimeZero,float v){return uintBitsToFloat(floatBitsToUint(v)^runtimeZero);}
struct CimRawItemPose { vec3 worldPosition;float y;float spin; };
// Native client age is a local lifetime clock, not the source server age.
// Partial is the current client interpolation fraction, not a network frame.
bool cimEvaluateRawItemPoseStock(uint runtimeZero,int age,float partial,float bobPhase,bool shouldBob,float originalGroundScaleY,vec3 previousPosition,vec3 currentPosition,out CimRawItemPose p){
 if(runtimeZero!=0u||age<0||partial<0.||partial>1.||isnan(partial)||isnan(bobPhase)||isinf(bobPhase)||isnan(originalGroundScaleY)||isinf(originalGroundScaleY))return false;
 float ticks=float(age)+partial;
 float div10=cimSourceClockDiv10(ticks);
 float cycle=div10+bobPhase;
 if(abs(cycle)>200000.)return false; // exact source int conversion domain
 float bob=shouldBob?cimSourceRoundStock(runtimeZero,uintBitsToFloat(cimStockItemSineBits(uint(int(cycle*10430.378))))*.1)+.1:0.;
 p=CimRawItemPose(mix(previousPosition,currentPosition,partial),bob+cimSourceRoundStock(runtimeZero,.25*originalGroundScaleY),div10*.5+bobPhase);
 return true;
}
// Native local ground model/static copy offset is immutable; only transform
// and source raw light vary. GLSL trig rotation is visual candidate (not yet
// native JOML float-equivalence or actual framebuffer certified).
vec3 cimRawItemWorldVertex(CimRawItemPose pose,vec3 groundPosition,vec3 copyOffset){
 float s=sin(pose.spin),c=cos(pose.spin);vec3 v=groundPosition+copyOffset;
 return pose.worldPosition+vec3(c*v.x+s*v.z,v.y+pose.y,-s*v.x+c*v.z);
}

// Actual original JOML Quaternionf.rotationY float half-angle, cosFromSin
// sqrt/sign and raw quadratic matrix basis. CPU48/48 source quaternion and
// 4512/4512 source normalized signed-byte normals exact; actual GPU sin
// precision and runtime barrier remain separately qualified.
vec3 cimStockItemNativeBasis(float spin,uint z){
 float halfAngle=cimSourceRoundStock(z,spin*.5),sy=sin(halfAngle);
 float yy=cimSourceRoundStock(z,sy*sy),cw=sqrt(cimSourceRoundStock(z,1.-yy));
 float a=cimSourceRoundStock(z,halfAngle+1.5707964),q=cimSourceRoundStock(z,a/6.2831855),turn=cimSourceRoundStock(z,float(int(q))*6.2831855),r=cimSourceRoundStock(z,a-turn);
 if(r<0.)r=cimSourceRoundStock(z,6.2831855+r);if(r>=3.1415927)cw=-cw;
 float ww=cimSourceRoundStock(z,cw*cw),yw=cimSourceRoundStock(z,sy*cw);
 return vec3(cimSourceRoundStock(z,ww-yy),cimSourceRoundStock(z,yw+yw),cimSourceRoundStock(z,ww+yy));
}
vec3 cimStockItemApplyBasis(vec3 v,vec3 b){return vec3(b.x*v.x+b.y*v.z,b.z*v.y,-b.y*v.x+b.x*v.z);}
vec3 cimStockItemInverseBasis(vec3 v,vec3 b){float d=b.x*b.x+b.y*b.y;return vec3((b.x*v.x-b.y*v.z)/d,v.y/b.z,(b.y*v.x+b.x*v.z)/d);}
