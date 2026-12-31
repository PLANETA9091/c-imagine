// Source-compatible native periodic math resource and raw entity pose evaluator.
// This helper is independent of model, material, and item identity. An exact
// source-authorized quarter LUT is a static immutable resource; the source
// native axis seam is a resource word, not a per-frame animation result.
// Outer renderer must bind the integer LUT and authoritative local clock.
float cimSourceNativeSin(usampler2D lut,uint axisSeam,uint index){
 index&=65535u;
 if(index==32768u)return uintBitsToFloat(axisSeam);
 uint quadrant=index>>14u,local=index&16383u;
 uint sampleIndex=(quadrant&1u)==0u?local:16384u-local;
 uint raw=texelFetch(lut,ivec2(int(sampleIndex&255u),int(sampleIndex>>8u)),0).r;
 return uintBitsToFloat(raw^((quadrant&2u)!=0u?0x80000000u:0u));
}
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
// Runtime zero is source LUT entry zero: integer bitwise dependency prevents
// driver fusion across source native Java float operations, GLSL 330 portable.
float cimSourceRound(usampler2D lut,float v){return uintBitsToFloat(floatBitsToUint(v)^texelFetch(lut,ivec2(0),0).r);}
struct CimRawItemPose { vec3 worldPosition;float y;float spin; };
// Native client age is a local lifetime clock, not the source server age.
// Partial is the current client interpolation fraction, not a network frame.
bool cimEvaluateRawItemPose(usampler2D lut,uint axisSeam,int age,float partial,float bobPhase,bool shouldBob,float originalGroundScaleY,vec3 previousPosition,vec3 currentPosition,out CimRawItemPose p){
 if(age<0||partial<0.||partial>1.||isnan(partial)||isnan(bobPhase)||isinf(bobPhase)||isnan(originalGroundScaleY)||isinf(originalGroundScaleY))return false;
 float ticks=float(age)+partial;
 float div10=cimSourceClockDiv10(ticks);
 float cycle=div10+bobPhase;
 if(abs(cycle)>200000.)return false; // exact source int conversion domain
 float bob=shouldBob?cimSourceRound(lut,cimSourceNativeSin(lut,axisSeam,uint(int(cycle*10430.378)))*.1)+.1:0.;
 p=CimRawItemPose(mix(previousPosition,currentPosition,partial),bob+cimSourceRound(lut,.25*originalGroundScaleY),div10*.5+bobPhase);
 return true;
}
// Native local ground model/static copy offset is immutable; only transform
// and source raw light vary. GLSL trig rotation is visual candidate (not yet
// native JOML float-equivalence or actual framebuffer certified).
vec3 cimRawItemWorldVertex(CimRawItemPose pose,vec3 groundPosition,vec3 copyOffset){
 float s=sin(pose.spin),c=cos(pose.spin);vec3 v=groundPosition+copyOffset;
 return pose.worldPosition+vec3(c*v.x+s*v.z,v.y+pose.y,-s*v.x+c*v.z);
}
