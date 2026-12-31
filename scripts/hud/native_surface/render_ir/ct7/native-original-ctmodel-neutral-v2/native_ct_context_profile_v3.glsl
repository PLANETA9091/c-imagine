// Generic raw source CT root/neighbor resource decoder. No selected tile.
// Requires original finite type table, native context and raw appearance helpers.
struct CimCTRawFacts{uint raw;uint blockType;uint flags;uint outline;uint casing;uint sides;uint copycat;uint custom;uint roofHeight;uint roofPhysical;};
struct CimCTRawProfile{uint base;uint words;uint facts;uint mats;uint factOff;uint matOff;};
bool cimCTRawWord(sampler2D raw,ivec2 origin,CimCTRawProfile p,uint word,out uint v){v=0u;return word<p.words&&cimOpticalWord(raw,origin,p.base+4u*word,4u,v);}
bool cimCTRawProfile(sampler2D raw,ivec2 origin,uint base,uint words,out CimCTRawProfile p){
 p=CimCTRawProfile(base,words,0u,0u,0u,0u);uint h[8];if(base>=16384u||words<8u||words>(16384u-base)/4u)return false;
 for(uint i=0u;i<8u;i++)if(!cimCTRawWord(raw,origin,p,i,h[i]))return false;
 if(h[0]!=0x434354u||h[1]!=3u||h[4]!=8u||h[2]>(words-8u)/10u||h[5]!=8u+10u*h[2]||h[3]>(words-h[5])/2u||h[6]!=h[5]+2u*h[3]||h[6]!=words||h[7]!=0u)return false;
 p.facts=h[2];p.mats=h[3];p.factOff=h[4];p.matOff=h[5];return true;
}
bool cimCTRawFind(sampler2D raw,ivec2 origin,CimCTRawProfile p,uint rawId,out CimCTRawFacts f){
 f=CimCTRawFacts(0u,0u,0u,0u,0u,0u,0u,0u,0u,0u);if(rawId==0u)return false;uint lo=0u,hi=p.facts;
 for(uint j=0u;j<12u&&lo<hi;j++){uint mid=(lo+hi)>>1u,k;if(!cimCTRawWord(raw,origin,p,p.factOff+10u*mid,k))return false;if(k<rawId)lo=mid+1u;else hi=mid;}
 if(lo!=hi||lo>=p.facts)return false;uint at=p.factOff+10u*lo;uint w[10];for(uint k=0u;k<10u;k++)if(!cimCTRawWord(raw,origin,p,at+k,w[k]))return false;
 if(w[0]!=rawId||w[1]==0u||w[2]>3u||w[3]>63u||w[5]>63u||w[6]>63u)return false;f=CimCTRawFacts(w[0],w[1],w[2],w[3],w[4],w[5],w[6],w[7],w[8],w[9]);return true;
}
bool cimCTRawAt(sampler2D raw,ivec2 origin,CimCluster h,CimCTRawProfile p,ivec3 cell,out CimCTRawFacts f){
 CimExtendedOptical c;if(!cimClusterCell(raw,origin,h,cell,c)||!c.known){f=CimCTRawFacts(0u,0u,0u,0u,0u,0u,0u,0u,0u,0u);return false;}return cimCTRawFind(raw,origin,p,c.sourceStatePlusOne,f);
}
bool cimCTMaterialAt(sampler2D raw,ivec2 origin,CimCluster h,CimCTRawProfile p,ivec3 cell,out uint material){
 material=0u;ivec3 a=cell-h.cellOrigin+ivec3(32);if(any(lessThan(a,ivec3(0)))||any(greaterThan(a,ivec3(63))))return false;uint key=(uint(a.x)<<12u)|(uint(a.y)<<6u)|uint(a.z);
 for(uint j=0u;j<p.mats;j++){uint k;if(!cimCTRawWord(raw,origin,p,p.matOff+2u*j,k))return false;if(k==key)return cimCTRawWord(raw,origin,p,p.matOff+2u*j+1u,material)&&material!=0u;}return false;
}
bool cimCTRawAppearance(sampler2D raw,ivec2 origin,CimCluster h,CimCTRawProfile p,ivec3 pos,CimCTRawFacts self,ivec3 otherPos,CimCTRawFacts other,uint face,out CimCTRawFacts result){
 result=self;if((self.flags&1u)!=0u)return true;uint mode=self.copycat&3u;if(mode==0u)return false;uint material=0u,appearance;
 bool known=cimCTMaterialAt(raw,origin,h,p,pos,material);
 if(!cimNativeAppearanceSourceState(mode,self.raw,material,known,self.blockType,other.blockType,true,(self.copycat>>2u)&7u,(other.copycat>>2u)&7u,(self.copycat>>5u)&1u,(other.copycat>>5u)&1u,face,pos-otherPos,true,appearance))return false;
 return cimCTRawFind(raw,origin,p,appearance,result);
}
bool cimCTBasicPair(uint mode,CimCTRawFacts a,CimCTRawFacts b,uint face){
 if(mode==3u)return a.casing!=0u&&a.casing==b.casing&&(a.sides&(1u<<face))!=0u&&(b.sides&(1u<<face))!=0u;
 return a.blockType==b.blockType;
}
uint cimCTDirFromOffset(ivec3 off){
 for(uint d=0u;d<6u;d++)if(all(equal(off,cimNativeCTDir(d))))return d;return 6u;
}
bool cimCTOriginalBlocker(sampler2D raw,ivec2 origin,CimCluster h,CimCTRawProfile p,uint mode,ivec3 center,CimCTRawFacts a,ivec3 pos,uint face,out bool blocked){
 blocked=false;
 if(mode==2u||mode==6u)return true;
 if(mode==5u&&((a.custom>>1u)&3u)!=cimCTDirectionAxis(face))return true;
 if(mode==7u&&face>=2u)return true;
 ivec3 front=pos+cimNativeCTDir(face);CimCTRawFacts f;if(!cimCTRawAt(raw,origin,h,p,front,f)||(f.flags&2u)==0u)return false;
 if((f.outline&(1u<<(face^1u)))==0u)return true;
 CimCTRawFacts ca,fa;ivec3 centerFront=center+cimNativeCTDir(face);
 if(!cimCTRawAt(raw,origin,h,p,centerFront,ca)||!cimCTRawAppearance(raw,origin,h,p,front,f,centerFront,ca,face^1u,fa))return false;
 // Original pillar overload is eight-arg only; recursively dispatched
 // six-arg base compares native source block type. Scaffolding overrides 6arg.
 if(mode==7u){
  if(a.blockType!=fa.blockType)return true;
  return cimCTScaffoldingPair(a.custom&255u,fa.custom&255u,true,false,blocked);
 }
 blocked=cimCTBasicPair(mode,a,fa,face);return true;
}
// Source-native RoofBlockCTBehaviour direct/high original source methods.
// Binary-exact known collision max y represented in 1/65536 step (biased);
// unlike an arbitrary rounding, this is strictly coarser than source epsilon.
// Empty source collision max=-infinity uses 1, unknown uses 0.
bool cimCTRoofDirect(CimCTRawFacts a,CimCTRawFacts b,out bool connects){
 connects=false;if(a.roofHeight==0u)return false;uint sound=b.roofPhysical>>2u;if(sound==0u||sound>2u)return false;
 uint hb=sound==2u?b.roofHeight:0x100000u;if(hb==0u)return false;
 connects=a.roofHeight!=1u&&hb!=1u&&a.roofHeight==hb;return true;
}
bool cimCTRoofHigh(sampler2D raw,ivec2 origin,CimCluster h,CimCTRawProfile p,CimCTRawFacts a,CimCTRawFacts b,ivec3 above,out bool connects){
 connects=false;uint aslab=a.roofPhysical&3u,bslab=b.roofPhysical&3u;
 if(aslab==1u){if(bslab==2u||bslab==3u){connects=true;return true;}if(a.roofHeight==0u||b.roofHeight==0u)return false;connects=b.roofHeight>a.roofHeight;return true;}
 CimCTRawFacts z;if(!cimCTRawAt(raw,origin,h,p,above,z)||z.roofHeight==0u)return false;connects=z.roofHeight>0x100000u;return true;
}
bool cimCTRoofPair(sampler2D raw,ivec2 origin,CimCluster h,CimCTRawProfile p,ivec3 center,CimCTRawFacts a,ivec3 pos,CimCTRawFacts b,uint sideH,uint sideV,out bool connects){
 connects=false;bool c=false;
 if(!cimCTRoofDirect(a,b,c))return false;if(c){connects=true;return true;}
 if(!cimCTRoofHigh(raw,origin,h,p,a,b,pos+ivec3(0,1,0),c))return false;if(c){connects=true;return true;}
 if(sideH<6u&&sideV<6u)return true;
 uint d=sideH<6u?sideH:sideV;if(d>5u||d<2u)return true;
 ivec3 unit=cimNativeCTDir(d),cw=ivec3(-unit.z,0,unit.x);
 for(uint j=0u;j<2u;j++){ivec3 at=center+(j==0u?cw:-cw);CimCTRawFacts n;
  if(!cimCTRawAt(raw,origin,h,p,at,n)||!cimCTRoofHigh(raw,origin,h,p,a,n,at+ivec3(0,1,0),c))return false;
  if(c){connects=true;return true;}
 }
 return true;
}
bool cimCTPair(sampler2D raw,ivec2 origin,CimCluster h,CimCTRawProfile p,uint mode,ivec3 center,CimCTRawFacts a,ivec3 pos,uint face,uint sideH,uint sideV,out bool connected){
 connected=false;CimCTRawFacts b,ap;if(!cimCTRawAt(raw,origin,h,p,pos,b)||!cimCTRawAppearance(raw,origin,h,p,pos,b,center,a,face,ap))return false;
 if(mode==8u)return cimCTRoofPair(raw,origin,h,p,center,a,pos,ap,sideH,sideV,connected);
 bool same=a.blockType==ap.blockType;
 if(mode==6u){if(!same)return true;if((a.custom>>8u)!=6u||(ap.custom>>8u)!=6u)return false;return cimCTTrapdoorPair(a.custom&255u,ap.custom&255u,sideH,sideV,true,connected);}
 if(mode==5u){
  if(!same)return true;if((a.custom>>8u)!=5u||(ap.custom>>8u)!=5u)return false;bool blocked;
  if(!cimCTOriginalBlocker(raw,origin,h,p,mode,center,a,pos,face,blocked))return false;
  return cimCTPillarPair(a.custom&255u,ap.custom&255u,true,(a.copycat&3u)!=0u,(b.copycat&3u)!=0u,blocked,sideH,sideV,connected);
 }
 if(mode==7u){
  if(!same)return true;if((a.custom>>8u)!=7u||(ap.custom>>8u)!=7u)return false;bool blocked;
  if(!cimCTOriginalBlocker(raw,origin,h,p,mode,center,a,pos,face,blocked))return false;
  return cimCTScaffoldingPair(a.custom&255u,ap.custom&255u,true,blocked,connected);
 }
 if(!cimCTBasicPair(mode,a,ap,face))return true;bool blocked;
 if(!cimCTOriginalBlocker(raw,origin,h,p,mode,center,a,pos,face,blocked))return false;connected=!blocked;return true;
}
// Raw stair orientation and shape (not preselected image/mask), based on
// original source RoofBlockCTBehaviour.getStairMapping native operation proof.
bool cimCTRoofNativeMask(uint props,out uint mask){
 mask=0u;uint f=props&3u,s=props>>2u;if(s>4u)return false;if(s==1u||s==3u)f=(f+3u)&3u;
 uint sc=s==0u?0u:s<=2u?1u:2u;
 mask=((sc>=2u?1u:0u))|((f&1u)<<1u)|((f>>1u)<<2u)|((sc&1u)<<3u);return true;
}
bool cimCTGenericFace(sampler2D raw,ivec2 origin,CimCluster h,CimCTRawProfile p,uint mode,uint props,uint faceWord,ivec3 center,uint expectedRaw,uint face,out uint tile,out bool valid){
 tile=0u;valid=false;if(mode==0u||mode>8u||face>5u||faceWord>=0x100000u)return false;
 uint type=faceWord&15u;if(type==0u)return true;if(type>8u)return false;type--;
 uint req=(faceWord>>4u)&255u,up=(faceWord>>12u)&7u,right=(faceWord>>15u)&7u,mask;bool mh=(faceWord&0x40000u)!=0u,mv=(faceWord&0x80000u)!=0u;
 if(req!=CIM_NATIVE_CT_TYPE_DESC[int(type)].x)return false;
 if(mode==4u){if(type!=5u||!cimCTRoofNativeMask(props,mask))return false;}
 else{
  CimCTRawFacts a;if(!cimCTRawAt(raw,origin,h,p,center,a)||a.raw!=expectedRaw)return false;
  uint known=0u,connections=0u;
  for(uint j=0u;j<8u;j++){uint bit=1u<<j;if((req&bit)==0u)continue;
   if(j>=4u&&(connections&CIM_CT_DIAGONAL_REQ[int(j-4u)])!=CIM_CT_DIAGONAL_REQ[int(j-4u)])continue;
   ivec3 delta;bool c;if(!cimNativeCTNeighborOffset(face,right,up,mh,mv,j,delta))return false;
   uint sideH=6u,sideV=6u;ivec2 offset=CIM_CT_OFFSETS[int(j)];ivec3 side;
   if(offset.x!=0){if(!cimNativeCTNeighborOffset(face,right,up,mh,mv,offset.x<0?2u:3u,side))return false;sideH=cimCTDirFromOffset(side);}
   if(offset.y!=0){if(!cimNativeCTNeighborOffset(face,right,up,mh,mv,offset.y<0?1u:0u,side))return false;sideV=cimCTDirFromOffset(side);}
   if(cimCTPair(raw,origin,h,p,mode,center,a,center+delta,face,sideH,sideV,c)){known|=bit;if(c)connections|=bit;}
  }
  if(!cimNativeCTContextMask(req,known,connections,mask))return false;
 }
 uint grid;if(!cimNativeCTTextureIndex(type,mask,tile,grid))return false;valid=true;return true;
}
bool cimCTGenericRoot(sampler2D raw,ivec2 origin,CimCluster h,uint rootBase,uint factBase,uint factWords,ivec3 center,uint expectedRaw,uint visibilityMask,out uvec2 cimPackedCTFaces){
 cimPackedCTFaces=uvec2(0u);if(rootBase>16384u-48u||visibilityMask>63u)return false;uint w[12];for(uint i=0u;i<12u;i++)if(!cimOpticalWord(raw,origin,rootBase+4u*i,4u,w[i]))return false;
 if(w[0]!=0x435437u||w[1]!=3u||w[2]!=expectedRaw||w[3]==0u||w[3]>8u||w[5]==0u)return false;
 CimCTRawProfile p;if(!cimCTRawProfile(raw,origin,factBase,factWords,p))return false;
 for(uint f=0u;f<6u;f++){
  bool visible=(visibilityMask&(1u<<f))!=0u;uint tile=0u;bool valid=false;
  // Native occluded context is built for pane and original stair callbacks;
  // base/casing callbacks only build context when original face visible.
  if((visible||w[3]==2u||w[3]==4u||w[3]==7u||w[3]==8u)&&!cimCTGenericFace(raw,origin,h,p,w[3],w[4],w[6u+f],center,expectedRaw,f,tile,valid))return false;
  uint token=tile|(visible?0u:64u)|(valid?128u:0u);cimPackedCTFaces[int(f>>2u)]|=token<<((f&3u)*8u);
 }
 return true;
}
