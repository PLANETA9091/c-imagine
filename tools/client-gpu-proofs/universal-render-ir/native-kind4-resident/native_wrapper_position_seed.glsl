// Exact original Mth.getSeed(int x,int y,int z) default source seed recipe.
// Admission requires original BlockBehaviour default getSeed dispatch or a
// separate certified source override. uvec2 low/high unsigned 32-bit limbs.
// No server-selected seed or leaf. Works in GLSL330 without int64.
uvec2 cimNativeMul32Wide(uint a,uint b){
 uint a0=a&65535u,a1=a>>16u,b0=b&65535u,b1=b>>16u;
 uint p00=a0*b0,p01=a0*b1,p10=a1*b0,p11=a1*b1;
 uint mid=(p00>>16u)+(p01&65535u)+(p10&65535u);
 return uvec2((p00&65535u)|(mid<<16u),p11+(p01>>16u)+(p10>>16u)+(mid>>16u));
}
uvec2 cimNativeMul64(uvec2 a,uvec2 b){uvec2 p=cimNativeMul32Wide(a.x,b.x);return uvec2(p.x,p.y+a.x*b.y+a.y*b.x);}
uvec2 cimNativeAdd64(uvec2 a,uvec2 b){uint lo=a.x+b.x;return uvec2(lo,a.y+b.y+uint(lo<a.x));}
uvec2 cimNativeSignExtend32(uint n){return uvec2(n,(n&0x80000000u)!=0u?0xffffffffu:0u);}
uvec2 cimNativePositionSeed(ivec3 pos){
 // Source x multiplication is Java int before sign-extension; z is Java
 // signed long multiplication. Both wrap exactly in original JVM semantics.
 uvec2 l=cimNativeSignExtend32(uint(pos.x)*3129871u)^cimNativeMul64(cimNativeSignExtend32(uint(pos.z)),uvec2(116129781u,0u))^cimNativeSignExtend32(uint(pos.y));
 uvec2 r=cimNativeAdd64(cimNativeMul64(cimNativeMul64(l,l),uvec2(42317861u,0u)),cimNativeMul64(l,uvec2(11u,0u)));
 return uvec2((r.x>>16u)|(r.y<<16u),(r.y>>16u)|((r.y&0x80000000u)!=0u?0xffff0000u:0u));
}
