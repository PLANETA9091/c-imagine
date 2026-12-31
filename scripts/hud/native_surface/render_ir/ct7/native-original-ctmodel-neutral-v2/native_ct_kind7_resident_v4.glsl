// CIW7: immutable native graph + CT source profile + raw facts + CFM3.
// Main branch supports one source root per page, solid source layer, original
// parent AO, non-emissive, static original shift resources only. Other scopes refuse.
uvec2 cimNativeCT7FaceWords=uvec2(0u);bool cimNativeCT7Active=false;
bool cimCT7Span(uint base,uint len,CimResident r){return len>0u&&base>=r.witnessIndexOff&&base<r.end&&len<=r.end-base;}
bool cimCT7ResidentChoose(CimCluster h,CimResident r,uint i,out ivec3 pos,out uint base,out uvec3 queue){
 uint first,count;base=65535u;queue=uvec3(0u);cimNativeCT7FaceWords=uvec2(0u);cimNativeCT7Active=false;
 if(r.count!=1u||i!=0u||!cimResidentPosition(r.instanceOff,i,pos,first,count)||count==0u||first>=r.variants||count>r.variants-first)return false;
 CimExtendedOptical center;if(!cimClusterCell(Sampler0,ivec2(0),h,pos,center)||!center.known||center.emission!=0u)return true;
 for(uint j=0u;j<count;j++){
  uint a[5];for(uint k=0u;k<5u;k++)if(!cimOpticalWord(Sampler0,ivec2(0),r.variantOff+25u*(first+j)+5u*k,5u,a[k]))return false;
  if(a[2]!=7u||a[1]!=center.sourceStatePlusOne)continue;
  if(a[0]>=h.instanceCount||a[4]!=100u||!cimCT7Span(a[3],a[4],r))return false;
  uint w[20],fnv=0x811c9dc5u;for(uint k=0u;k<20u;k++){if(!cimOpticalWord(Sampler0,ivec2(0),a[3]+5u*k,5u,w[k]))return false;if(k<19u)fnv=(fnv^w[k])*0x01000193u;}
  // w6/7 WTP base/symbols; w8 CCT root base (48 symbols);
  // w9/10 raw facts base/word count; w11/12 CFM3 base/word count;
  // w13 registry, w14 source graph generation, w15 source material bank,
  // w16 source raw fact generation,w17 flags,w18 seed-policy reserved.
  if(w[0]!=0x43495737u||w[1]!=1u||w[2]==0u||w[3]!=a[1]||w[4]!=1u||w[5]==0u||w[5]>255u||w[5]>h.instanceCount-a[0]||
     w[13]!=0xa1b1eddcu||w[14]!=0x12a0987eu||w[15]==0u||w[16]==0u||w[17]!=3u||w[18]!=0u||w[19]!=fnv||w[10]>4096u||w[12]>4096u)return false;
  uint x[5]=uint[5](a[3],w[6],w[8],w[9],w[11]);uint z[5]=uint[5](100u,w[7],48u,4u*w[10],4u*w[12]);
  for(uint k=0u;k<5u;k++){if(!cimCT7Span(x[k],z[k],r))return false;for(uint l=0u;l<k;l++)if(!cimWrapperDisjoint(x[k],z[k],x[l],z[l]))return false;}
  uint graphLeaf;if(!cimOpticalWord(Sampler0,ivec2(0),w[6]+12u,4u,graphLeaf)||graphLeaf!=w[5])return false;
  uint leaves[16],n,rootMask;if(!cimWrapperResolveResidentLayer(Sampler0,ivec2(0),w[6],w[7],a[1],cimNativePositionSeed(pos),w[4],leaves,n,rootMask))return false;
  if(n==0u||n>9u||(rootMask&1u)==0u)return true;
  cimCtxPhysicalBase=w[11];cimCtxPhysicalWords=w[12];uvec2 cull=uvec2(0xc0000000u,0u);uint visibleMask=0u;
  for(uint f=0u;f<6u;f++){bool vis;if(!cimNativeFaceRelationVisibilityV3(h,pos,int(f),0u,w[12],vis))return true;if(vis)visibleMask|=1u<<f;else cull[int(f>>2u)]|=64u<<((f&3u)*7u);}
  uvec2 face;if(!cimCTGenericRoot(Sampler0,ivec2(0),h,w[8],w[9],w[10],pos,a[1],visibleMask,face))return true;
  uvec3 q;if(!cimWrapperPackQueueWithCull(leaves,n,cull,w[4],true,q))return false;
  if(base!=65535u)return false;base=a[0];queue=q;cimNativeCT7FaceWords=face;cimNativeCT7Active=true;
 }
 return true;
}
