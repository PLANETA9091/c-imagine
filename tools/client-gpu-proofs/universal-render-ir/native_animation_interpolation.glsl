// Actual original native SpriteContents interpolation: Java double products,
// double sum, truncation per RGB channel; alpha retained from original frame.
// A source-derived immutable 2^-53 weight resource avoids needing fp64 GPU.
// Fast rational integer result is exact unless result is an integer boundary;
// only boundary path emulates original double rounding (no FMA approximation).
uvec2 cimNativeU64Add(uvec2 a,uvec2 b){uint lo=a.x+b.x;return uvec2(lo,a.y+b.y+uint(lo<a.x));}
uvec2 cimNativeU64Sub(uvec2 a,uvec2 b){return uvec2(a.x-b.x,a.y-b.y-uint(a.x<b.x));}
uvec2 cimNativeU64MulByte(uvec2 a,uint b){
 uint p0=(a.x&65535u)*b,p1=(a.x>>16u)*b,lo=p0+(p1<<16u);
 return uvec2(lo,a.y*b+(p1>>16u)+uint(lo<p0));
}
// All products/sums have <=61 bits; emulate IEEE double nearest-even to53.
uvec2 cimNativeRound53(uvec2 v){
 uint shift=0u;
 for(uint i=1u;i<=8u;i++)if(v.y>=(1u<<(20u+i)))shift=i;
 if(shift==0u)return v;uint mask=(1u<<shift)-1u,rem=v.x&mask,halfway=1u<<(shift-1u);
 bool up=rem>halfway||(rem==halfway&&((v.x>>shift)&1u)!=0u);
 v.x&=~mask;
 if(up)v=cimNativeU64Add(v,uvec2(1u<<shift,0u));return v;
}
uint cimNativeInterpolatedChannel(uint a,uint b,uint elapsed,uint duration,uvec2 q){
 uint n=a*(duration-elapsed)+b*elapsed,base=n/duration;
 if(n%duration!=0u)return base;
 uvec2 one=uvec2(0u,2097152u); // 2^53
 uvec2 r=cimNativeU64Sub(one,q);
 uvec2 v=cimNativeRound53(cimNativeU64Add(cimNativeRound53(cimNativeU64MulByte(q,a)),cimNativeRound53(cimNativeU64MulByte(r,b))));
 return v.y>>21u;
}
// Resource uses base192 5-symbol words directly, Q low/high, table raw source
// schema. Header checked by outer vertex stage; again bounded local access.
bool cimNativeInterpolationWeight(sampler2D raw,ivec2 origin,uint base,uint end,uint duration,uint elapsed,out uvec2 q){
 if(base>=end||end>16384u||end-base<20u||duration==0u||duration>511u||elapsed>=duration)return false;
 uvec4 h;for(uint i=0u;i<4u;i++)if(!cimOpticalWord(raw,origin,base+5u*i,5u,h[int(i)]))return false;
 if(h.x!=0x43494d42u||h.y!=1u||h.z==0u||h.z>64u||h.w>16384u||20u+10u*h.z>end-base||h.w>(end-base-20u-10u*h.z)/10u)return false;
 uint lo=0u,hi=h.z;
 for(int j=0;j<7&&lo<hi;j++){uint mid=(lo+hi)>>1u,d;if(!cimOpticalWord(raw,origin,base+20u+10u*mid,5u,d))return false;if(d<duration)lo=mid+1u;else hi=mid;}
 if(lo!=hi||lo>=h.z)return false;uint d,off;
 if(!cimOpticalWord(raw,origin,base+20u+10u*lo,5u,d)||!cimOpticalWord(raw,origin,base+25u+10u*lo,5u,off)||d!=duration||off>=h.w||elapsed>=h.w-off)return false;
 uint at=base+20u+10u*h.z+10u*(off+elapsed);
 if(!cimOpticalWord(raw,origin,at,5u,q.x)||!cimOpticalWord(raw,origin,at+5u,5u,q.y)||q.y>2097152u||(q.y==2097152u&&q.x!=0u))return false;
 return true;
}
uvec4 cimNativeMixOriginalTexture(uvec4 a,uvec4 b,uint elapsed,uint duration,uvec2 q){return uvec4(cimNativeInterpolatedChannel(a.r,b.r,elapsed,duration,q),cimNativeInterpolatedChannel(a.g,b.g,elapsed,duration,q),cimNativeInterpolatedChannel(a.b,b.b,elapsed,duration,q),a.a);}
