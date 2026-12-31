// Original source random CT ordered q stream, once in the client vertex stage.
// All actual current weathered roots use native TRANSLUCENT. This module is
// independent of fragment blending/submission and must not be activated in
// the existing solid CT7 path. Source geometry/material q candidate refs
// remain static. No source-selected random result transported.
bool cimCTRandomChoiceWords(CimCluster h,uint graphBase,uint graphSymbols,uint sourceState,uvec2 sourceSeed,uint leafBase,uint leaves[16],uint n,uvec2 faceBytes,out uvec2 choices,out uint firstQuad){
 choices=uvec2(0u);firstQuad=0u;if(n==0u||n>9u||leafBase>=h.instanceCount)return false;
 uint words;if(graphSymbols<50u||graphBase>=16384u||graphSymbols>16384u-graphBase||!cimOpticalWord(Sampler0,ivec2(0),graphBase+44u,4u,words))return false;
 CimWrapperTile w;uvec3 row;if(!cimWrapperHeader(Sampler0,ivec2(0),graphBase,words,w)||!cimWrapperState(Sampler0,ivec2(0),graphBase,w,sourceState,row))return false;
 CimClusterInstance first;if(!cimClusterInstance(Sampler0,ivec2(0),h,leafBase,first)||first.quadStart%48u!=0u)return false;firstQuad=first.quadStart/48u;
 uvec3 post=cimNativeLegacySeed(sourceSeed);
 // Native weighted does one nextLong. Native multipart does nextLong then
 // reseeds before each selected static child, which consumes no random.
 if((row.x&0x800000u)!=0u){uvec2 ignored=cimNativeMultipartSharedSeed(post);}
 else if((row.x&0x600000u)==0u){uvec2 seedShared=cimNativeMultipartSharedSeed(post);post=cimNativeLegacySeed(seedShared);}
 // Root direct/named pure static children consume no random. Only actual
 // source-qualified graph operators/child resources admitted by compiler.
 for(uint bucket=0u;bucket<7u;bucket++){
  uvec3 rng=post;
  for(uint j=0u;j<n;j++){
   uint leaf=leaves[int(j)];if(leaf==0u||leaf>h.instanceCount-leafBase)return false;
   CimClusterInstance m;if(!cimClusterInstance(Sampler0,ivec2(0),h,leafBase+leaf-1u,m)||m.quadStart%48u!=0u||m.quadStart/48u<firstQuad)return false;
   uint start=m.quadStart/48u-firstQuad;if(start>=32u||m.quadCount>32u-start)return false;
   for(uint q=0u;q<m.quadCount;q++){
    uint flags,face;if(!cimClusterQuadWord(Sampler0,ivec2(0),h,m,q,3u,flags)||!cimClusterQuadWord(Sampler0,ivec2(0),h,m,q,1u,face)||face>5u)return false;
    uint b=(flags&4u)!=0u?flags>>8u:0u;if(b>6u)return false;if(b!=bucket||face<2u)continue;
    uint token=(faceBytes[int(face>>2u)]>>((face&3u)*8u))&255u;if((token&128u)==0u)continue;
    // Original nextInt(4) returns the two high bits of the next native state.
    // Even a nonmatching original sprite consumes this draw.
    uint draw=cimNativeLegacyNext32(rng)>>30u,at=start+q;choices[int(at>>4u)]|=draw<<((at&15u)*2u);
   }
  }
 }
 return true;
}
bool cimCTRandomMaterialLocal(uint candidateBase,uint fallback,uint firstQuad,uint absoluteQuad,uvec2 choices,out uint local){
 local=fallback;if(candidateBase==fallback)return true;if(absoluteQuad<firstQuad||absoluteQuad-firstQuad>=32u)return false;uint at=absoluteQuad-firstQuad;local=candidateBase+((choices[int(at>>4u)]>>((at&15u)*2u))&3u);return true;
}
