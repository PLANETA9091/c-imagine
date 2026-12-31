// Generic source-native wrapper dispatch, GLSL 330; no original model geometry.
const uvec3 CIM_NATIVE_LCG_MULT = uvec3(58989u, 57068u, 5u);
const uint CIM_NATIVE_LCG_INC = 11u;
// State stored as three low-to-high 16-bit limbs. Seed long is low/high u32.
uvec3 cimNativeLegacySeed(uvec2 seed){return (uvec3(seed.x&65535u,seed.x>>16u,seed.y&65535u)^CIM_NATIVE_LCG_MULT);}
uint cimNativeLegacyNext32(inout uvec3 state){
 // The source unsigned low 48 multiply is implemented with bounded limb
 // carries. No 64-bit GLSL extension, float precision or signed overflow.
 uint p00=state.x*CIM_NATIVE_LCG_MULT.x+CIM_NATIVE_LCG_INC;
 uint p01=state.x*CIM_NATIVE_LCG_MULT.y,p10=state.y*CIM_NATIVE_LCG_MULT.x;
 uint lo1=(p01&65535u)+(p10&65535u)+(p00>>16u);
 uint p02=state.x*CIM_NATIVE_LCG_MULT.z,p11=state.y*CIM_NATIVE_LCG_MULT.y,p20=state.z*CIM_NATIVE_LCG_MULT.x;
 uint lo2=(p02&65535u)+(p11&65535u)+(p20&65535u)+(p01>>16u)+(p10>>16u)+(lo1>>16u);
 state=uvec3(p00&65535u,lo1&65535u,lo2&65535u);return (state.z<<16u)|state.y;
}
uvec2 cimNativeLegacyNextLong(inout uvec3 state){
 uint hi=cimNativeLegacyNext32(state),lo=cimNativeLegacyNext32(state);
 // Original source nextLong sign extends its second int before addition.
 hi-=lo>>31u;return uvec2(lo,hi);
}
bool cimNativeWeightedTicket(inout uvec3 state,uint totalWeight,out uint ticket){
 if(totalWeight==0u||totalWeight>0x7fffffffu)return false;
 uint lo=cimNativeLegacyNextLong(state).x;
 // Java Math.abs(Integer.MIN_VALUE) stays negative. Preserve source signed
 // remainder and use unsigned wrapping subtraction for the native loop.
 if(lo==0x80000000u)ticket=0u-(lo%totalWeight);
 else ticket=((lo&0x80000000u)!=0u?0u-lo:lo)%totalWeight;
 return true;
}
// Caller supplies generation-qualified ordered original source resource weights.
// First sign bit after subtraction is source selected child; remaining child
// callback receives same post-selection RNG state.
bool cimNativeWeightedConsume(inout uint ticket,uint sourceWeight){ticket-=sourceWeight;return (ticket&0x80000000u)!=0u;}
// Multipart source consumes one original parent random long then gives each
// admitted selected child a fresh independent state using this same seed.
uvec2 cimNativeMultipartSharedSeed(inout uvec3 parent){return cimNativeLegacyNextLong(parent);}
bool cimNativeSelectorTest(uvec4 mask[2],uint index){
 if(index>=256u)return false;return (mask[int(index>>7u)][int((index>>5u)&3u)]&(1u<<(index&31u)))!=0u;
}
