// Independently qualified original raw source position seed arithmetic.
uvec2 cimGikCTMul32Wide(uint a,uint b){
 uint a0=a&65535u,a1=a>>16u,b0=b&65535u,b1=b>>16u;
 uint p00=a0*b0,p01=a0*b1,p10=a1*b0,p11=a1*b1;
 uint mid=(p00>>16u)+(p01&65535u)+(p10&65535u);
 return uvec2((p00&65535u)|(mid<<16u),p11+(p01>>16u)+(p10>>16u)+(mid>>16u));
}
uvec2 cimGikCTMul64(uvec2 a,uvec2 b){uvec2 p=cimGikCTMul32Wide(a.x,b.x);return uvec2(p.x,p.y+a.x*b.y+a.y*b.x);}
uvec2 cimGikCTAdd64(uvec2 a,uvec2 b){uint lo=a.x+b.x;return uvec2(lo,a.y+b.y+uint(lo<a.x));}
uvec2 cimGikCTSignExtend32(uint n){return uvec2(n,(n&0x80000000u)!=0u?0xffffffffu:0u);}
uvec2 cimGikCTPositionSeed(ivec3 pos){
 // Source x multiplication is Java int before sign-extension; z is Java
 // signed long multiplication. Both wrap exactly in original JVM semantics.
 uvec2 l=cimGikCTSignExtend32(uint(pos.x)*3129871u)^cimGikCTMul64(cimGikCTSignExtend32(uint(pos.z)),uvec2(116129781u,0u))^cimGikCTSignExtend32(uint(pos.y));
 uvec2 r=cimGikCTAdd64(cimGikCTMul64(cimGikCTMul64(l,l),uvec2(42317861u,0u)),cimGikCTMul64(l,uvec2(11u,0u)));
 return uvec2((r.x>>16u)|(r.y<<16u),(r.y>>16u)|((r.y&0x80000000u)!=0u?0xffff0000u:0u));
}
// Source raw-state immutable offset code from exact virtual seed bytecode
// lowering (default/Mth, lower-half anchor, head-facing anchor).
// One base192 optical symbol per admitted raw state; no server seed field.
bool cimGikCTPositionSeedAdjusted(ivec3 pos,uint code,out uvec2 seed){
 seed=uvec2(0);if(code>=64u)return false;uvec3 u=uvec3(code&3u,(code>>2u)&3u,(code>>4u)&3u);if(any(greaterThan(u,uvec3(2u))))return false;ivec3 off=ivec3(u)-ivec3(1);if(abs(off.x)+abs(off.y)+abs(off.z)>1)return false;
 seed=cimGikCTPositionSeed(pos+off);return true;
}

