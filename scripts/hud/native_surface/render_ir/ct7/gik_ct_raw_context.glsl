// Derived from our independently qualified CT7 raw source operations, not native shader source.
// Compact shared GIK adapter: raw 5^3 source state halo only, exact original
// source facts, vertex-computed face token. No dependency on previous ray renderer.
struct CimGikCTWorld{ivec3 cellOrigin;uint haloBase;};
// Generic original finite CT type decoder; source type ordinal and raw eight context bits only.
const uint CIM_NATIVE_CT_TYPE_COUNT=8u;
const uvec4 CIM_NATIVE_CT_TYPE_DESC[8]=uvec4[8](uvec4(12u,0u,4u,2u),uvec4(12u,4u,4u,2u),uvec4(3u,8u,4u,2u),uvec4(255u,12u,256u,8u),uvec4(255u,268u,256u,4u),uvec4(15u,524u,16u,4u),uvec4(15u,540u,16u,4u),uvec4(15u,556u,16u,4u));
const uint CIM_NATIVE_CT_TABLE_WORDS[143]=uint[143](0x3010200u,0x1020300u,0x3020100u,0x3020100u,0xb0a0908u,0x13121110u,0x1b1a1918u,0x3020100u,0x210a0c08u,0x13121110u,0x1d1a3018u,0x3020100u,0xb0a0908u,0x29121410u,0x1c1a3118u,0x3020100u,0x210a0c08u,0x29121410u,0x1e1a3218u,0x3020100u,0x200d0908u,0x13121110u,0x23381918u,0x3020100u,0x220d0c08u,0x13121110u,0x25383018u,0x3020100u,0x200d0908u,0x29121410u,0x24383118u,0x3020100u,0x220d0c08u,0x29121410u,0x26383218u,0x3020100u,0xb0a0908u,0x28151110u,0x2b391918u,0x3020100u,0x210a0c08u,0x28151110u,0x2d393018u,0x3020100u,0xb0a0908u,0x2a151410u,0x2c393118u,0x3020100u,0x210a0c08u,0x2a151410u,0x2e393218u,0x3020100u,0x200d0908u,0x28151110u,0x333a1918u,0x3020100u,0x220d0c08u,0x28151110u,0x353a3018u,0x3020100u,0x200d0908u,0x2a151410u,0x343a3118u,0x3020100u,0x220d0c08u,0x2a151410u,0x363a3218u,0x5050505u,0x6050505u,0x4050505u,0x5010905u,0x5050505u,0x6050a05u,0x4050505u,0x5010905u,0x5050505u,0x6050505u,0x4050805u,0x5010905u,0x5050505u,0x6050a05u,0x4050805u,0x5010905u,0x5050505u,0x6020505u,0x4050505u,0x5010905u,0x5050505u,0x6020a05u,0x4050505u,0x5010905u,0x5050505u,0x6020505u,0x4050805u,0x7010905u,0x5050505u,0x6020a05u,0x4050805u,0xc010905u,0x5050505u,0x6050505u,0x4000505u,0x5010905u,0x5050505u,0x6050a05u,0x4000505u,0xb010905u,0x5050505u,0x6050505u,0x4000805u,0x5010905u,0x5050505u,0x6050a05u,0x4000805u,0xd010905u,0x5050505u,0x6020505u,0x4000505u,0x5010905u,0x5050505u,0x6020a05u,0x4000505u,0xe010905u,0x5050505u,0x6020505u,0x4000805u,0xf010905u,0x5050505u,0x6020a05u,0x4000805u,0x5010905u,0xa060201u,0x40809u,0x50c050eu,0x50f050du,0x3020100u,0x7060504u,0xb0a0908u,0xf0e0d0cu,0x400080cu,0x7030b0fu,0x501090du,0x6020a0eu);
bool cimNativeCTTextureIndex(uint type,uint rawMask,out uint index,out uint sheetSize){index=0u;sheetSize=0u;if(type>=CIM_NATIVE_CT_TYPE_COUNT||rawMask>255u)return false;uvec4 d=CIM_NATIVE_CT_TYPE_DESC[int(type)];uint k=0u,b=0u;for(uint j=0u;j<8u;j++){if((d.x&(1u<<j))!=0u){k|=((rawMask>>j)&1u)<<b;b++;}}if(k>=d.z)return false;uint at=d.y+k;index=(CIM_NATIVE_CT_TABLE_WORDS[int(at>>2u)]>>((at&3u)*8u))&255u;sheetSize=d.w;return index<sheetSize*sheetSize;}

// Original common native CT traversal. Input is raw neighbor relation result
// plus validity bits, not a selected source tile. Original behavior-specific
// raw pair predicates produce these eight inputs in source traversal order.
const ivec2 CIM_CT_OFFSETS[8]=ivec2[8](ivec2(0,1),ivec2(0,-1),ivec2(-1,0),ivec2(1,0),ivec2(-1,1),ivec2(1,1),ivec2(-1,-1),ivec2(1,-1));
const uint CIM_CT_DIAGONAL_REQ[4]=uint[4](5u,9u,6u,10u);
ivec3 cimNativeCTDir(uint d){if(d==0u)return ivec3(0,-1,0);if(d==1u)return ivec3(0,1,0);if(d==2u)return ivec3(0,0,-1);if(d==3u)return ivec3(0,0,1);if(d==4u)return ivec3(-1,0,0);return ivec3(1,0,0);}
bool cimNativeCTNeighborOffset(uint face,uint rawRight,uint rawUp,bool mirrorH,bool mirrorV,uint ordinal,out ivec3 offset){
 offset=ivec3(0);if(face>5u||rawRight>5u||rawUp>5u||ordinal>7u)return false;
 ivec3 f=cimNativeCTDir(face),r=cimNativeCTDir(rawRight),u=cimNativeCTDir(rawUp);
 if(dot(vec3(f),vec3(r))!=0.||dot(vec3(f),vec3(u))!=0.||dot(vec3(r),vec3(u))!=0.)return false;
 if((face&1u)!=0u)r=-r;if(face==0u){r=-r;u=-u;}
 ivec2 a=CIM_CT_OFFSETS[int(ordinal)];offset=r*a.x*(mirrorH?-1:1)+u*a.y*(mirrorV?-1:1);return true;
}
bool cimNativeCTContextMask(uint requirement,uint known,uint connections,out uint mask){
 mask=0u;if(requirement>255u||known>255u||connections>255u)return false;
 uint cardinal=requirement&15u;if((known&cardinal)!=cardinal)return false;mask=connections&cardinal;
 for(uint i=0u;i<4u;i++){uint outBit=1u<<(i+4u),gate=CIM_CT_DIAGONAL_REQ[int(i)];if((requirement&outBit)!=0u&&(mask&gate)==gate){if((known&outBit)==0u)return false;mask|=connections&outBit;}}
 return true;
}

// Generic original source appearance operand. Modes compiled from actual
// original source predicate class, no block-ID switch. Original raw material
// state comes from authoritative source Copycat data, never chosen pixels.
// face/directions: down/up/north/south/west/east; delta=selfPos-otherPos.
bool cimNativeAppearanceSourceState(uint mode,uint selfRaw,uint materialRaw,bool materialKnown,uint selfBlockType,uint otherBlockType,bool otherKnown,uint selfFacing,uint otherFacing,uint selfHalf,uint otherHalf,uint queryFace,ivec3 delta,bool positionsKnown,out uint appearanceRaw){
 appearanceRaw=0u;if(selfRaw==0u)return false;if(mode==0u){appearanceRaw=selfRaw;return true;}if(mode>2u||queryFace>5u||selfFacing>5u)return false;
 bool ignored=true;
 if(positionsKnown){if(!otherKnown||selfBlockType==0u||otherBlockType==0u)return false;bool same=selfBlockType==otherBlockType;
  if(mode==1u&&!same)ignored=true;
  else if(mode==2u&&!same)ignored=selfFacing!=(queryFace^1u);
  else{
   if(otherFacing>5u)return false;int axis=(selfFacing<2u)?1:(selfFacing<4u)?2:0;int x=delta[axis],sgn=((selfFacing&1u)!=0u)?1:-1;bool opposed=selfFacing==(otherFacing^1u);
   if(mode==1u){if(selfHalf>1u||otherHalf>1u)return false;ignored=selfHalf!=otherHalf?delta.y==0:opposed&&(x==0||x==sgn);}
   else ignored=opposed&&x!=sgn;
  }
 }
 if(ignored){appearanceRaw=selfRaw;return true;}if(!materialKnown||materialRaw==0u)return false;appearanceRaw=materialRaw;return true;
}
// Original ConnectedTextureBehaviour default pair and default blocker
// source rule. Inputs are raw block identities and original qualified outline
// full-face mask, not a preselected source connectivity result. Both original
// getAppearance operands must be correctly resolved by their source programs.
bool cimNativeCTDefaultBaseConnection(uint centerType,uint neighborAppearanceType,uint frontAppearanceType,uint frontOutlineFaceFull,bool frontOutlineKnown,bool frontAppearanceKnown,bool samePlane,uint sourceFace,out bool connected){
 connected=false;if(centerType==0u||neighborAppearanceType==0u||sourceFace>5u)return false;if(centerType!=neighborAppearanceType)return true;
 if(!samePlane){connected=true;return true;}if(!frontOutlineKnown)return false;if((frontOutlineFaceFull&(1u<<(sourceFace^1u)))==0u){connected=true;return true;}if(!frontAppearanceKnown||frontAppearanceType==0u)return false;connected=centerType!=frontAppearanceType;return true;
}

// Source-proven raw finite custom pair callbacks; source state properties are
// authoritative raw simulation properties, never selected visual output.
uint cimCTDirectionAxis(uint d){return d<2u?1u:d<4u?2u:0u;}
bool cimCTPillarProperty(uint p,uint d){uint a=(p>>1u)&3u;if(d>5u||a==cimCTDirectionAxis(d))return false;
 uint k=0u;if(a==0u){k=d==1u?0u:d==2u?1u:d==3u?2u:3u;}else if(a==1u){k=d==5u?0u:d==2u?1u:d==3u?2u:3u;}else if(a==2u){k=d==1u?3u:d==0u?0u:d==5u?1u:2u;}else return false;
 return (p&(1u<<(3u+k)))!=0u;
}
bool cimCTPillarPair(uint center,uint neighbor,bool sameBlock,bool centerCopycat,bool neighborCopycat,bool originalBlocker,uint h,uint v,out bool connected){
 connected=false;if((center&1u)==0u||(neighbor&1u)==0u||((center>>1u)&3u)>2u||((neighbor>>1u)&3u)>2u||h>6u||v>6u)return false;if(!sameBlock||((center>>1u)&3u)!=((neighbor>>1u)&3u)||originalBlocker)return true;
 if(centerCopycat||neighborCopycat){connected=true;return true;}uint axis=(center>>1u)&3u;
 if(h<6u&&cimCTDirectionAxis(h)!=axis&&!cimCTPillarProperty(center,h))return true;
 if(v<6u&&cimCTDirectionAxis(v)!=axis&&(!cimCTPillarProperty(center,v)||!cimCTPillarProperty(neighbor,v^1u)))return true;
 connected=true;return true;
}
bool cimCTTrapdoorPair(uint a,uint b,uint h,uint v,bool sameBlock,out bool connected){
 connected=false;if((a&1u)==0u||(b&1u)==0u||h>6u||v>6u)return false;if(!sameBlock)return true;
 uint d=h<6u?h:v,f=(a>>3u)&7u,z=(b>>3u)&7u;
 if(d>5u||f<2u||f>5u||z<2u||z>5u)return false;bool open=(a&2u)!=0u,other=(b&2u)!=0u,sameHalf=(a&4u)==(b&4u);
 if(open!=other)return true;uint axis=cimCTDirectionAxis(d),fa=cimCTDirectionAxis(f);
 if(!open){connected=sameHalf?axis!=1u:axis==1u;return true;}
 connected=(f==(z^1u)&&axis==fa)||(f==z&&axis!=fa);return true;
}
bool cimCTScaffoldingPair(uint a,uint b,bool sameBlock,bool blocked,out bool connected){
 connected=false;if((a&1u)==0u||(b&1u)==0u)return false;connected=sameBlock&&!blocked&&(a&2u)!=0u&&(b&2u)!=0u;return true;
}

// Generic raw source CT root/neighbor resource decoder. No selected tile.
// Requires original finite type table, native context and raw appearance helpers.
struct CimCTRawFacts{uint raw;uint blockType;uint flags;uint outline;uint casing;uint sides;uint copycat;uint custom;uint roofHeight;uint roofPhysical;uint cog;};
struct CimCTRawProfile{uint base;uint words;uint facts;uint mats;uint factOff;uint matOff;uint bes;uint beOff;};
bool cimCTRawWord(sampler2D raw,ivec2 origin,CimCTRawProfile p,uint word,out uint v){v=0u;return word<p.words&&cimOpticalWord(raw,origin,p.base+4u*word,4u,v);}
bool cimCTRawProfile(sampler2D raw,ivec2 origin,uint base,uint words,out CimCTRawProfile p){
 p=CimCTRawProfile(base,words,0u,0u,0u,0u,0u,0u);uint h[10];if(base>=16384u||words<10u||words>(16384u-base)/4u)return false;
 for(uint i=0u;i<10u;i++)if(!cimCTRawWord(raw,origin,p,i,h[i]))return false;
 if(h[0]!=0x434354u||h[1]!=4u||h[5]!=10u||h[2]>(words-10u)/11u||h[6]!=10u+11u*h[2]||h[3]>(words-h[6])/2u||h[7]!=h[6]+2u*h[3]||h[4]>(words-h[7])/7u||h[8]!=h[7]+7u*h[4]||h[8]!=words||h[9]!=0u)return false;
 p.facts=h[2];p.mats=h[3];p.bes=h[4];p.factOff=h[5];p.matOff=h[6];p.beOff=h[7];return true;
}
bool cimCTRawFind(sampler2D raw,ivec2 origin,CimCTRawProfile p,uint rawId,out CimCTRawFacts f){
 f=CimCTRawFacts(0u,0u,0u,0u,0u,0u,0u,0u,0u,0u,0u);if(rawId==0u)return false;uint lo=0u,hi=p.facts;
 for(uint j=0u;j<12u&&lo<hi;j++){uint mid=(lo+hi)>>1u,k;if(!cimCTRawWord(raw,origin,p,p.factOff+11u*mid,k))return false;if(k<rawId)lo=mid+1u;else hi=mid;}
 if(lo!=hi||lo>=p.facts)return false;uint at=p.factOff+11u*lo;uint w[11];for(uint k=0u;k<11u;k++)if(!cimCTRawWord(raw,origin,p,at+k,w[k]))return false;
 if(w[0]!=rawId||w[1]==0u||w[2]>3u||w[3]>63u||w[5]>63u||w[6]>63u)return false;f=CimCTRawFacts(w[0],w[1],w[2],w[3],w[4],w[5],w[6],w[7],w[8],w[9],w[10]);return true;
}
bool cimCTRawAt(sampler2D raw,ivec2 origin,CimGikCTWorld h,CimCTRawProfile p,ivec3 cell,out CimCTRawFacts f){
 ivec3 c=cell-h.cellOrigin;uint rawState;if(any(lessThan(c,ivec3(0)))||any(greaterThan(c,ivec3(4)))||!cimOpticalWord(raw,origin,h.haloBase+3u*uint(c.x+5*c.z+25*c.y),3u,rawState)){f=CimCTRawFacts(0u,0u,0u,0u,0u,0u,0u,0u,0u,0u,0u);return false;}return cimCTRawFind(raw,origin,p,rawState,f);
}
bool cimCTMaterialAt(sampler2D raw,ivec2 origin,CimGikCTWorld h,CimCTRawProfile p,ivec3 cell,out uint material){
 material=0u;ivec3 a=cell-h.cellOrigin+ivec3(32);if(any(lessThan(a,ivec3(0)))||any(greaterThan(a,ivec3(63))))return false;uint key=(uint(a.x)<<12u)|(uint(a.y)<<6u)|uint(a.z);
 for(uint j=0u;j<p.mats;j++){uint k;if(!cimCTRawWord(raw,origin,p,p.matOff+2u*j,k))return false;if(k==key)return cimCTRawWord(raw,origin,p,p.matOff+2u*j+1u,material)&&material!=0u;}return false;
}
bool cimCTRawAppearance(sampler2D raw,ivec2 origin,CimGikCTWorld h,CimCTRawProfile p,ivec3 pos,CimCTRawFacts self,ivec3 otherPos,CimCTRawFacts other,uint face,out CimCTRawFacts result){
 result=self;if((self.flags&1u)!=0u)return true;uint mode=self.copycat&3u;if(mode==0u)return false;uint material=0u,appearance;
 bool known=cimCTMaterialAt(raw,origin,h,p,pos,material);
 if(!cimNativeAppearanceSourceState(mode,self.raw,material,known,self.blockType,other.blockType,true,(self.copycat>>2u)&7u,(other.copycat>>2u)&7u,(self.copycat>>5u)&1u,(other.copycat>>5u)&1u,face,pos-otherPos,true,appearance))return false;
 return cimCTRawFind(raw,origin,p,appearance,result);
}
struct CimCTRawBE {uint kind;uint flags;ivec3 offset;};
bool cimCTBEAt(sampler2D raw,ivec2 origin,CimGikCTWorld h,CimCTRawProfile p,ivec3 pos,uint state,out CimCTRawBE b){
 b=CimCTRawBE(0u,0u,ivec3(0));ivec3 a=pos-h.cellOrigin+ivec3(32);if(any(lessThan(a,ivec3(0)))||any(greaterThan(a,ivec3(63))))return false;uint key=(uint(a.x)<<12u)|(uint(a.y)<<6u)|uint(a.z);
 for(uint j=0u;j<p.bes;j++){uint at=p.beOff+7u*j,k;if(!cimCTRawWord(raw,origin,p,at,k))return false;if(k!=key)continue;
  uint w[6];for(uint i=0u;i<6u;i++)if(!cimCTRawWord(raw,origin,p,at+1u+i,w[i]))return false;
  if(w[0]!=state||w[1]>3u||w[2]>255u)return false;b=CimCTRawBE(w[1],w[2],ivec3(w[3],w[4],w[5])-ivec3(0x800000));return true;
 }
 return false;
}
bool cimCTTunnelDistribution(CimCTRawFacts a,CimCTRawBE b,out bool enabled){
 enabled=false;if(b.kind==0u)return true;if(b.kind!=3u||(a.custom>>8u)!=13u)return false;uint flap=b.flags>>2u;if(flap==0u)return true;if((b.flags&3u)!=0u){enabled=true;return true;}uint axis=(a.custom>>1u)&3u;
 for(uint d=0u;d<6u;d++)if((flap&(1u<<d))!=0u&&cimCTDirectionAxis(d)!=axis){enabled=true;return true;}return true;
}
bool cimCTBasicPair(uint mode,CimCTRawFacts a,CimCTRawFacts b,uint face){
 if(mode==3u||mode==9u)return a.casing!=0u&&a.casing==b.casing&&(a.sides&(1u<<face))!=0u&&(b.sides&(1u<<face))!=0u;
 return a.blockType==b.blockType&&(mode!=10u||((a.custom>>1u)&3u)==((b.custom>>1u)&3u));
}
uint cimCTDirFromOffset(ivec3 off){
 for(uint d=0u;d<6u;d++)if(all(equal(off,cimNativeCTDir(d))))return d;return 6u;
}
bool cimCTOriginalBlocker(sampler2D raw,ivec2 origin,CimGikCTWorld h,CimCTRawProfile p,uint mode,ivec3 center,CimCTRawFacts a,ivec3 pos,uint face,out bool blocked){
 blocked=false;
 if(mode==2u||mode==6u||mode==11u||mode==12u||mode==13u)return true;
 if(mode==10u&&((a.custom>>1u)&3u)!=cimCTDirectionAxis(face))return true;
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
bool cimCTRoofHigh(sampler2D raw,ivec2 origin,CimGikCTWorld h,CimCTRawProfile p,CimCTRawFacts a,CimCTRawFacts b,ivec3 above,out bool connects){
 connects=false;uint aslab=a.roofPhysical&3u,bslab=b.roofPhysical&3u;
 if(aslab==1u){if(bslab==2u||bslab==3u){connects=true;return true;}if(a.roofHeight==0u||b.roofHeight==0u)return false;connects=b.roofHeight>a.roofHeight;return true;}
 CimCTRawFacts z;if(!cimCTRawAt(raw,origin,h,p,above,z)||z.roofHeight==0u)return false;connects=z.roofHeight>0x100000u;return true;
}
bool cimCTRoofPair(sampler2D raw,ivec2 origin,CimGikCTWorld h,CimCTRawProfile p,ivec3 center,CimCTRawFacts a,ivec3 pos,CimCTRawFacts b,uint sideH,uint sideV,out bool connects){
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
bool cimCTPair(sampler2D raw,ivec2 origin,CimGikCTWorld h,CimCTRawProfile p,uint mode,ivec3 center,CimCTRawFacts a,ivec3 pos,uint face,uint sideH,uint sideV,out bool connected){
 connected=false;CimCTRawFacts b,ap;if(!cimCTRawAt(raw,origin,h,p,pos,b)||!cimCTRawAppearance(raw,origin,h,p,pos,b,center,a,face,ap))return false;
 if(mode==8u)return cimCTRoofPair(raw,origin,h,p,center,a,pos,ap,sideH,sideV,connected);
 bool same=a.blockType==ap.blockType;
 if(mode==9u){
  if((a.custom>>8u)!=9u)return false;uint axis=(a.custom>>1u)&3u;bool large=(a.custom&8u)!=0u;
  if(large||axis==cimCTDirectionAxis(face)){if(!cimCTBasicPair(mode,a,ap,face))return true;bool blocked;if(!cimCTOriginalBlocker(raw,origin,h,p,mode,center,a,pos,face,blocked))return false;connected=!blocked;return true;}
  if(same&&(ap.custom>>8u)==9u&&((ap.custom>>1u)&3u)==axis){connected=true;return true;}
  CimCTRawFacts front;if(!cimCTRawAt(raw,origin,h,p,pos+cimNativeCTDir(face),front)||(front.cog&1u)==0u)return false;
  connected=(front.cog&2u)!=0u&&((front.cog>>2u)&3u)==axis;return true;
 }
 if(mode==10u){
  if(!same)return true;if((a.custom>>8u)!=10u||(ap.custom>>8u)!=10u)return false;if(!cimCTBasicPair(mode,a,ap,face))return true;bool blocked;
  if(!cimCTOriginalBlocker(raw,origin,h,p,mode,center,a,pos,face,blocked))return false;connected=!blocked;return true;
 }
 if(mode==11u||mode==12u){
  if(mode==11u){if(!same)return true;if((a.custom>>8u)!=11u||(ap.custom>>8u)!=11u)return false;if(((a.custom>>1u)&7u)!=((ap.custom>>1u)&7u))return true;}
  else if(a.raw!=ap.raw)return true;
  CimCTRawBE ba,bb;if(!cimCTBEAt(raw,origin,h,p,center,a.raw,ba)||!cimCTBEAt(raw,origin,h,p,pos,b.raw,bb))return false;
  uint kind=mode==11u?1u:2u;if(ba.kind==0u||bb.kind==0u)return true;if(ba.kind!=kind||bb.kind!=kind)return false;
  if(mode==11u&&((ba.flags&1u)==0u||(bb.flags&1u)==0u))return true;
  ivec3 pa=center+((ba.flags&1u)!=0u?ba.offset:ivec3(0)),pb=pos+((bb.flags&1u)!=0u?bb.offset:ivec3(0));connected=all(equal(pa,pb));return true;
 }
 if(mode==13u){if(pos.y!=center.y)return true;CimCTRawBE be;if(!cimCTBEAt(raw,origin,h,p,center,a.raw,be))return false;if(be.kind==0u)return true;if(be.kind!=3u)return false;connected=(be.flags&(pos.z>center.z?1u:2u))!=0u;return true;}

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
bool cimCTGenericFace(sampler2D raw,ivec2 origin,CimGikCTWorld h,CimCTRawProfile p,uint mode,uint props,uint faceWord,ivec3 center,uint expectedRaw,uint face,out uint tile,out bool valid){
 tile=0u;valid=false;if(mode==0u||mode>13u||face>5u||faceWord>=0x100000u)return false;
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
bool cimCTGenericRoot(sampler2D raw,ivec2 origin,CimGikCTWorld h,uint rootBase,uint factBase,uint factWords,ivec3 center,uint expectedRaw,uint visibilityMask,out uvec2 cimPackedCTFaces){
 cimPackedCTFaces=uvec2(0u);if(rootBase>16384u-48u||visibilityMask>63u)return false;uint w[12];for(uint i=0u;i<12u;i++)if(!cimOpticalWord(raw,origin,rootBase+4u*i,4u,w[i]))return false;
 if(w[0]!=0x435437u||w[1]!=4u||w[2]!=expectedRaw||w[3]==0u||w[3]>13u)return false;
 CimCTRawProfile p;if(!cimCTRawProfile(raw,origin,factBase,factWords,p))return false;
 bool enabled=true;if(w[3]==13u){CimCTRawFacts a;CimCTRawBE b;if(!cimCTRawAt(raw,origin,h,p,center,a)||!cimCTBEAt(raw,origin,h,p,center,a.raw,b)||!cimCTTunnelDistribution(a,b,enabled))return false;}
 for(uint f=0u;f<6u;f++){
  bool visible=(visibilityMask&(1u<<f))!=0u;uint tile=0u;bool valid=false;
  // Native occluded context is built for pane and original stair callbacks;
  // base/casing callbacks only build context when original face visible.
  if(enabled&&(visible||w[3]==2u||w[3]==4u||w[3]==7u||w[3]==8u)&&!cimCTGenericFace(raw,origin,h,p,w[3],w[4],w[6u+f],center,expectedRaw,f,tile,valid))return false;
  uint token=tile|(visible?0u:64u)|(valid?128u:0u);cimPackedCTFaces[int(f>>2u)]|=token<<((f&3u)*8u);
 }
 return true;
}


bool cimGikCTFaceTokens(sampler2D raw,ivec2 origin,uint haloBase,uint rootBase,uint factBase,uint factWords,ivec3 center,uint expectedRaw,uint clientVisibilityMask,out uvec2 tokens){
 tokens=uvec2(0u);if(haloBase>15600u-375u||rootBase>15600u-48u||factBase>15600u||factWords>(15600u-factBase)/4u)return false;
 return cimCTGenericRoot(raw,origin,CimGikCTWorld(center-ivec3(2),haloBase),rootBase,factBase,factWords,center,expectedRaw,clientVisibilityMask,tokens);
}
