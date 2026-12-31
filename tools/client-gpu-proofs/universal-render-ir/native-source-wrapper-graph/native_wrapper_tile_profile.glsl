// Generic static source native wrapper profile (WTP/1), uses existing native
// u24 source page transport adapter. Native source RNG helper supplied by
// native_wrapper_dispatch.glsl. No server-selected model output.
struct CimWrapperTile {uint states;uint leaves;uint weights;uint multiparts;uint stateOff;uint leafOff;uint weightOff;uint multipartOff;uint dataOff;uint words;};
bool cimWrapperWord(sampler2D raw,ivec2 origin,uint base,uint len,uint i,out uint x){if(i>=len||base>=16384u||len>(16384u-base)/4u)return false;if(!cimOpticalWord(raw,origin,base+4u*i,4u,x)||x>=0x1000000u)return false;return true;}
bool cimWrapperHeader(sampler2D raw,ivec2 origin,uint base,uint len,out CimWrapperTile h){
 uint x[12];for(uint i=0u;i<12u;i++)if(!cimWrapperWord(raw,origin,base,len,i,x[int(i)]))return false;
 if(x[0]!=0x575450u||x[1]!=1u||x[2]==0u||x[2]>2048u||x[3]==0u||x[3]>65535u||x[4]>65535u||x[5]>65535u||x[6]!=12u||x[7]!=12u+4u*x[2]||x[8]!=x[7]+x[3]||x[9]!=x[8]+x[4]||x[10]!=x[9]+x[5]||x[10]>len||x[11]!=len)return false;
 h=CimWrapperTile(x[2],x[3],x[4],x[5],x[6],x[7],x[8],x[9],x[10],len);return true;
}
bool cimWrapperState(sampler2D raw,ivec2 origin,uint base,CimWrapperTile h,uint sourceRawState,out uvec3 row){uint lo=0u,hi=h.states;
 for(int j=0;j<12&&lo<hi;j++){uint mid=(lo+hi)>>1u,k;if(!cimWrapperWord(raw,origin,base,h.words,h.stateOff+4u*mid,k))return false;if(k<sourceRawState)lo=mid+1u;else hi=mid;}
 if(lo!=hi||lo>=h.states)return false;uint at=h.stateOff+4u*lo,k;if(!cimWrapperWord(raw,origin,base,h.words,at,k)||k!=sourceRawState)return false;
 for(uint i=0u;i<3u;i++)if(!cimWrapperWord(raw,origin,base,h.words,at+1u+i,row[int(i)]))return false;
 return row.x!=0u&&row.y>=h.dataOff&&row.y<=h.words&&row.z<=11u&&row.z<=h.words-row.y;
}
bool cimWrapperLeaf(sampler2D raw,ivec2 origin,uint base,CimWrapperTile h,uint i,out uint sourceLeaf){return i>0u&&i<=h.leaves&&cimWrapperWord(raw,origin,base,h.words,h.leafOff+i-1u,sourceLeaf)&&sourceLeaf!=0u;}
bool cimWrapperWeighted(sampler2D raw,ivec2 origin,uint base,CimWrapperTile h,uint i,inout uvec3 rng,out uint sourceLeaf){uint at,n,total,ticket;if(i==0u||i>h.weights||!cimWrapperWord(raw,origin,base,h.words,h.weightOff+i-1u,at)||at<h.dataOff||at>=h.words||!cimWrapperWord(raw,origin,base,h.words,at,n)||!cimWrapperWord(raw,origin,base,h.words,at+1u,total)||n==0u||n>256u||at+2u>h.words||n>(h.words-at-2u)/2u||!cimNativeWeightedTicket(rng,total,ticket))return false;
 sourceLeaf=0u;uint sum=0u;for(uint j=0u;j<n;j++){uint c,w;if(!cimWrapperWord(raw,origin,base,h.words,at+2u+2u*j,c)||!cimWrapperWord(raw,origin,base,h.words,at+3u+2u*j,w)||c==0u||c>h.leaves||w>total||sum>total-w)return false;sum+=w;
 if(sourceLeaf==0u&&cimNativeWeightedConsume(ticket,w)&&!cimWrapperLeaf(raw,origin,base,h,c,sourceLeaf))return false;}
 return sum==total&&sourceLeaf!=0u;
}
// Current actual source proof has at most 9 selected leaves, graph depth3.
// This helper returns source leaf identity queue only. Actual source layer,
// child ModelData, static source leaf geometry admission are separate.
bool cimWrapperResolve(sampler2D raw,ivec2 origin,uint base,uint len,uint sourceRawState,uvec2 sourceSeed,out uint sourceLeaves[16],out uint count){count=0u;CimWrapperTile h;uvec3 row;if(!cimWrapperHeader(raw,origin,base,len,h)||!cimWrapperState(raw,origin,base,h,sourceRawState,row))return false;uvec3 rng=cimNativeLegacySeed(sourceSeed);
 if((row.x&0x800000u)!=0u){if(row.z!=0u||!cimWrapperWeighted(raw,origin,base,h,row.x&0x7fffffu,rng,sourceLeaves[0]))return false;count=1u;return true;}
 uint at,n;if(row.x>h.multiparts||!cimWrapperWord(raw,origin,base,h.words,h.multipartOff+row.x-1u,at)||at<h.dataOff||at>=h.words||!cimWrapperWord(raw,origin,base,h.words,at,n)||n==0u||n>256u||at+1u>h.words||n>h.words-at-1u||row.z>(n+23u)/24u)return false;
 // Read one native source state mask word at a time; original static source
 // cached predicate bits are source generation-bound, not server draw output.
 uvec2 sharedSeed=cimNativeMultipartSharedSeed(rng);uint bits=0u;
 for(uint j=0u;j<n;j++){if(j%24u==0u){bits=0u;if(j/24u<row.z&&!cimWrapperWord(raw,origin,base,h.words,row.y+j/24u,bits))return false;}
 if((bits&(1u<<(j%24u)))==0u)continue;uint child;if(count>=16u||!cimWrapperWord(raw,origin,base,h.words,at+1u+j,child)||child==0u)return false;
 if((child&0x800000u)!=0u){uvec3 childRng=cimNativeLegacySeed(sharedSeed);if(!cimWrapperWeighted(raw,origin,base,h,child&0x7fffffu,childRng,sourceLeaves[int(count)]))return false;}
 else if(!cimWrapperLeaf(raw,origin,base,h,child,sourceLeaves[int(count)]))return false;count++;}
 if(n%24u!=0u&&row.z==(n+23u)/24u&&(bits>> (n%24u))!=0u)return false;return true;
}
