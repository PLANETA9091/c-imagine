// Generic exact native original texture schedule, raw SOURCE local phase.
// Host provides a proven u24 source page reader; current/next sprite frame
// addresses and time fraction, not arbitrary preselected source frame output.
struct CimNativeAnimationFrame{uint current;uint next;uint elapsed;uint duration;bool interpolate;};
bool cimNativeAnimWord(sampler2D raw,ivec2 origin,uint base,uint len,uint i,out uint x){if(i>=len||base>=16384u||len>(16384u-base)/4u)return false;if(!cimOpticalWord(raw,origin,base+4u*i,4u,x)||x>=0x1000000u)return false;return true;}
bool cimNativeAnimationAt(sampler2D raw,ivec2 origin,uint base,uint len,uint schedule,uint sourcePhase,out CimNativeAnimationFrame f){
 f=CimNativeAnimationFrame(0u,0u,0u,1u,false);if(schedule==0u)return true;
 uvec4 h;for(uint i=0u;i<4u;i++)if(!cimNativeAnimWord(raw,origin,base,len,i,h[int(i)]))return false;
 if(h.x!=0x434149u||h.y!=1u||h.w!=len||h.z>256u||schedule>h.z||4u+3u*h.z>len)return false;
 uint d=4u+3u*(schedule-1u);uvec3 z;for(uint i=0u;i<3u;i++)if(!cimNativeAnimWord(raw,origin,base,len,d+i,z[int(i)]))return false;
 uint cycle=z.x&8191u;if(cycle==0u||z.x>=16384u||z.y==0u||z.y>256u||z.z<4u+3u*h.z||z.z>=len||z.y>len-z.z)return false;
 uint t=sourcePhase%cycle,lo=0u,hi=z.y;
 for(int step=0;step<9&&lo<hi;step++){uint mid=(lo+hi)>>1u,r;if(!cimNativeAnimWord(raw,origin,base,len,z.z+mid,r)||r>=0x800000u)return false;if(t<(r&8191u))hi=mid;else lo=mid+1u;}
 if(lo!=hi||lo>=z.y)return false;uint r,start=0u;if(!cimNativeAnimWord(raw,origin,base,len,z.z+lo,r)||r>=0x800000u)return false;
 if(lo>0u){uint prev;if(!cimNativeAnimWord(raw,origin,base,len,z.z+lo-1u,prev)||prev>=0x800000u)return false;start=prev&8191u;}
 uint end=r&8191u;if(end<=start||end>cycle||t<start||t>=end)return false;
 f=CimNativeAnimationFrame((r>>13u)&31u,(r>>18u)&31u,t-start,end-start,(z.x&8192u)!=0u);return true;
}
