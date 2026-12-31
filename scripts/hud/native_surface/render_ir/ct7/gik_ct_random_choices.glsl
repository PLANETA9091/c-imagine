// Original source random CT native q stream. Evaluate once per vertex before
// shared intersection. All candidate q facts are immutable original resources.
// Current native source random roots use true translucent; stock activation is
// separately refused until native ordered transparent lane is qualified.
bool cimGikCTRandomChoiceWords(sampler2D raw,ivec2 origin,uint selectorBase,uint selectorLen,uint scheduleBase,uint scheduleLen,uint nativeState,uvec2 sourceSeed,uvec2 faceTokens,uint candidate,uint firstQ,uint qCount,out uvec4 choices){
 choices=uvec4(0u);uint magic,abi,state,n,op,children;
 if(candidate==0u||candidate>16u||qCount==0u||qCount>64u||firstQ>64u-qCount||
 !cimGikCTRead(raw,origin,scheduleBase,scheduleLen,0u,4u,magic)||magic!=0x435253u||
 !cimGikCTRead(raw,origin,scheduleBase,scheduleLen,4u,1u,abi)||abi!=1u||
 !cimGikCTRead(raw,origin,scheduleBase,scheduleLen,5u,3u,state)||state!=nativeState||
 !cimGikCTRead(raw,origin,scheduleBase,scheduleLen,8u,1u,n)||n==0u||n>64u||scheduleLen!=9u+3u*n||
 !cimGikCTRead(raw,origin,selectorBase,selectorLen,5u,1u,op)||(op!=2u&&op!=3u)||
 !cimGikCTRead(raw,origin,selectorBase,selectorLen,6u,1u,children)||children==0u||children>16u)return false;
 uint admitted=0u;
 // Actual source local candidate index is dense; original native layer ordinal
 // is 3, not the target shader's alpha/cutout code.
 for(uint leaf=1u;leaf<=children;leaf++){
  bool selected;uint ordinal;
  if(!cimGikCTSourceCandidate(raw,origin,selectorBase,selectorLen,nativeState,leaf,8u,sourceSeed,selected,ordinal))return false;
  if(selected)admitted|=1u<<(leaf-1u);
 }
 if((admitted&(1u<<(candidate-1u)))==0u)return false;
 const uvec3 mult=uvec3(58989u,57068u,5u);
 uvec3 post=uvec3(sourceSeed.x&65535u,sourceSeed.x>>16u,sourceSeed.y&65535u)^mult;
 uint hi=cimGikCTNext32(post),lo=cimGikCTNext32(post);hi-=lo>>31u;
 // Original multipart resets each neutral selected child to the same shared
 // source nextLong; all admitted actual static child native getQuads consume no RNG.
 if(op==2u)post=uvec3(lo&65535u,lo>>16u,hi&65535u)^mult;
 for(uint bucket=0u;bucket<7u;bucket++){
  uvec3 rng=post;
  for(uint j=0u;j<n;j++){
   uint leaf,face,q;
   if(!cimGikCTRead(raw,origin,scheduleBase,scheduleLen,9u+3u*j,1u,leaf)||leaf==0u||leaf>children||
   !cimGikCTRead(raw,origin,scheduleBase,scheduleLen,10u+3u*j,1u,face)||face>=56u||(face&7u)>5u||
   !cimGikCTRead(raw,origin,scheduleBase,scheduleLen,11u+3u*j,1u,q)||q>=64u)return false;
   if((face>>3u)!=bucket||(admitted&(1u<<(leaf-1u)))==0u)continue;
   uint nominal=face&7u,token=(faceTokens[int(nominal>>2u)]>>((nominal&3u)*8u))&255u;
   if(nominal<2u||(token&128u)==0u)continue;
   uint draw=cimGikCTNext32(rng)>>30u;
   if(leaf==candidate&&q>=firstQ&&q-firstQ<qCount){uint at=q-firstQ;choices[int(at>>4u)]|=draw<<((at&15u)*2u);}
  }
 }
 return true;
}
