// Source-native weighted/multipart exact layer-aware dispatch. Each leaf in
// the admitted source generation has one layer, fixed or raw state fallback.
// The sideband carries immutable per-leaf policy only, not selected leaf.
// Requires native_wrapper_dispatch.glsl + native_wrapper_tile_profile.glsl.
bool cimWrapperLocalWeighted(sampler2D raw,ivec2 origin,uint base,CimWrapperTile h,uint i,inout uvec3 rng,out uint localLeaf){
 uint at,n,total,ticket;if(i==0u||i>h.weights||!cimWrapperWord(raw,origin,base,h.words,h.weightOff+i-1u,at)||at<h.dataOff||at>=h.words||!cimWrapperWord(raw,origin,base,h.words,at,n)||!cimWrapperWord(raw,origin,base,h.words,at+1u,total)||n==0u||n>256u||at+2u>h.words||n>(h.words-at-2u)/2u||!cimNativeWeightedTicket(rng,total,ticket))return false;
 localLeaf=0u;uint sum=0u;for(uint j=0u;j<n;j++){uint c,w;if(!cimWrapperWord(raw,origin,base,h.words,at+2u+2u*j,c)||!cimWrapperWord(raw,origin,base,h.words,at+3u+2u*j,w)||c==0u||c>h.leaves||w>total||sum>total-w)return false;sum+=w;if(localLeaf==0u&&cimNativeWeightedConsume(ticket,w))localLeaf=c;}
 return sum==total&&localLeaf!=0u;
}
bool cimWrapperChildLocal(sampler2D raw,ivec2 origin,uint base,CimWrapperTile h,uint child,inout uvec3 rng,out uint leaf){
 if((child&0x800000u)!=0u)return cimWrapperLocalWeighted(raw,origin,base,h,child&0x7fffffu,rng,leaf);
 leaf=child;return leaf>0u&&leaf<=h.leaves;
}
bool cimWrapperLeafLayer(sampler2D raw,ivec2 origin,uint policyBase,uint leafCount,uint localLeaf,uint rawDefaultMask,out uint mask){
 if(localLeaf==0u||localLeaf>leafCount||policyBase>=16384u||leafCount>16384u-policyBase||!cimOpticalWord(raw,origin,policyBase+localLeaf-1u,1u,mask)||mask>15u)return false;
 if(mask==0u)mask=rawDefaultMask;return mask!=0u&&(mask&(mask-1u))==0u&&mask<=15u;
}
bool cimWrapperResolveLayerCore(sampler2D raw,ivec2 origin,uint base,CimWrapperTile h,uvec3 row,uint policyBase,uint defaultMask,uvec2 sourceSeed,uint layerBit,out uint localLeaves[16],out uint count,out uint rootLayerMask){
 count=0u;rootLayerMask=0u;if(h.leaves>255u||layerBit==0u||layerBit>8u||(layerBit&(layerBit-1u))!=0u)return false;
 uvec3 rootRng=cimNativeLegacySeed(sourceSeed),queueRng=rootRng;
 if((row.x&0x800000u)!=0u){uint leaf;if(row.z!=0u||!cimWrapperLocalWeighted(raw,origin,base,h,row.x&0x7fffffu,rootRng,leaf)||!cimWrapperLeafLayer(raw,origin,policyBase,h.leaves,leaf,defaultMask,rootLayerMask))return false;if((rootLayerMask&layerBit)!=0u){localLeaves[0]=leaf;count=1u;}return true;}
 uint at,n;if(row.x>h.multiparts||!cimWrapperWord(raw,origin,base,h.words,h.multipartOff+row.x-1u,at)||at<h.dataOff||at>=h.words||!cimWrapperWord(raw,origin,base,h.words,at,n)||n==0u||n>256u||at+1u>h.words||n>h.words-at-1u||row.z>(n+23u)/24u)return false;
 uvec2 sharedSeed=cimNativeMultipartSharedSeed(queueRng);uint bits=0u;
 for(uint j=0u;j<n;j++){if(j%24u==0u){bits=0u;if(j/24u<row.z&&!cimWrapperWord(raw,origin,base,h.words,row.y+j/24u,bits))return false;}
 if((bits&(1u<<(j%24u)))==0u)continue;uint child,rootLeaf,queueGateLeaf,rootMask,gateMask;if(!cimWrapperWord(raw,origin,base,h.words,at+1u+j,child)||child==0u||!cimWrapperChildLocal(raw,origin,base,h,child,rootRng,rootLeaf)||!cimWrapperLeafLayer(raw,origin,policyBase,h.leaves,rootLeaf,defaultMask,rootMask)||!cimWrapperChildLocal(raw,origin,base,h,child,queueRng,queueGateLeaf)||!cimWrapperLeafLayer(raw,origin,policyBase,h.leaves,queueGateLeaf,defaultMask,gateMask))return false;
 rootLayerMask|=rootMask;
 if((gateMask&layerBit)!=0u){uvec3 childRng=cimNativeLegacySeed(sharedSeed);if(count>=16u||!cimWrapperChildLocal(raw,origin,base,h,child,childRng,localLeaves[int(count)]))return false;count++;}}
 if(n%24u!=0u&&row.z==(n+23u)/24u&&(bits>>(n%24u))!=0u)return false;
 if((rootLayerMask&layerBit)==0u)count=0u;return true;
}

// Exact native resident kind4 payload: graph words (4 optical symbols each),
// then local leaf layer policy (one symbol each), then state fallback layer
// policy in sorted raw state row order (one symbol each). No per-event queue.
bool cimWrapperResolveResidentLayer(sampler2D raw,ivec2 origin,uint payloadBase,uint payloadSymbols,uint sourceRawState,uvec2 sourceSeed,uint layerBit,out uint localLeaves[16],out uint count,out uint rootLayerMask){
 count=0u;rootLayerMask=0u;uint words;
 if(payloadBase>=16384u||payloadSymbols>16384u-payloadBase||payloadSymbols<50u||!cimOpticalWord(raw,origin,payloadBase+44u,4u,words)||words<12u||words>payloadSymbols/4u)return false;
 CimWrapperTile h;if(!cimWrapperHeader(raw,origin,payloadBase,words,h)||h.leaves>255u||payloadSymbols!=4u*words+h.leaves+h.states)return false;
 uint lo=0u,hi=h.states;for(int j=0;j<12&&lo<hi;j++){uint mid=(lo+hi)>>1u,k;if(!cimWrapperWord(raw,origin,payloadBase,h.words,h.stateOff+4u*mid,k))return false;if(k<sourceRawState)lo=mid+1u;else hi=mid;}
 if(lo!=hi||lo>=h.states)return false;uint at=h.stateOff+4u*lo,k;uvec3 row;if(!cimWrapperWord(raw,origin,payloadBase,h.words,at,k)||k!=sourceRawState)return false;
 for(uint i=0u;i<3u;i++)if(!cimWrapperWord(raw,origin,payloadBase,h.words,at+1u+i,row[int(i)]))return false;
 if(row.x==0u||row.y<h.dataOff||row.y>h.words||row.z>11u||row.z>h.words-row.y)return false;
 uint policyBase=payloadBase+4u*words,defaultMask;if(!cimOpticalWord(raw,origin,policyBase+h.leaves+lo,1u,defaultMask)||defaultMask==0u||defaultMask>8u||(defaultMask&(defaultMask-1u))!=0u)return false;
 return cimWrapperResolveLayerCore(raw,origin,payloadBase,h,row,policyBase,defaultMask,sourceSeed,layerBit,localLeaves,count,rootLayerMask);
}
bool cimWrapperResolveLayer(sampler2D raw,ivec2 origin,uint base,uint len,uint policyBase,uint sourceRawState,uint defaultMask,uvec2 sourceSeed,uint layerBit,out uint localLeaves[16],out uint count,out uint rootLayerMask){
 count=0u;rootLayerMask=0u;CimWrapperTile h;uvec3 row;if(!cimWrapperHeader(raw,origin,base,len,h)||!cimWrapperState(raw,origin,base,h,sourceRawState,row))return false;
 return cimWrapperResolveLayerCore(raw,origin,base,h,row,policyBase,defaultMask,sourceSeed,layerBit,localLeaves,count,rootLayerMask);
}
