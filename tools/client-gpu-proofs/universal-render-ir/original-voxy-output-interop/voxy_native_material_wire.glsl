// Generic read-only adapter for original source Voxy model records and native
// atlas mip texels. No synthetic source resources, geometry or LOD generation.
// Callback must bind the current authenticated source material/colour page.
bool cimVoxyMaterialReadSymbol(uint index,out uint value);
bool cimVoxyMaterialNumber(uint p,uint n,out uint v){
 v=0u;for(uint i=0u;i<n;i++){uint d;if(!cimVoxyMaterialReadSymbol(p+i,d)||d>=192u||v>(0xffffffffu-d)/192u)return false;v=v*192u+d;}return true;
}
bool cimVoxyMaterialMagic(bool colour){
 uint m[8]=colour?uint[8](119u,27u,84u,55u,170u,11u,190u,75u):uint[8](19u,177u,49u,117u,6u,102u,181u,54u);
 for(uint i=0u;i<8u;i++){uint d;if(!cimVoxyMaterialNumber(i,1u,d)||d!=m[i])return false;}
 uint ver;return cimVoxyMaterialNumber(8u,1u,ver)&&ver==1u;
}
struct CimVoxyMaterialPage {uint model;uint palette;uint radixGroup;uint radixDigits;uint nativeWords;};
bool cimVoxyMaterialHeader(uint bodySize,uint expectedModel,out CimVoxyMaterialPage h){
 uint reserved;
 if(bodySize<112u||bodySize>16128u||!cimVoxyMaterialMagic(false)||!cimVoxyMaterialNumber(9u,3u,h.model)||h.model!=expectedModel||h.model>=65536u||!cimVoxyMaterialNumber(12u,3u,h.palette)||h.palette==0u||h.palette>2040u||!cimVoxyMaterialNumber(15u,1u,h.radixGroup)||h.radixGroup==0u||h.radixGroup>31u||!cimVoxyMaterialNumber(16u,1u,h.radixDigits)||h.radixDigits>4u||!cimVoxyMaterialNumber(17u,3u,h.nativeWords)||h.nativeWords!=2040u)return false;
 for(uint i=20u;i<32u;i++){if(!cimVoxyMaterialNumber(i,1u,reserved)||reserved!=0u)return false;}
 if(h.palette==1u?(h.radixGroup!=1u||h.radixDigits!=0u):h.radixDigits==0u)return false;
 uint cap=1u;for(uint i=0u;i<h.radixDigits;i++)cap*=192u;
 uint pow=1u;for(uint i=0u;i<h.radixGroup;i++){if(pow>cap/h.palette)return false;pow*=h.palette;}
 return 112u+5u*h.palette+((h.nativeWords+h.radixGroup-1u)/h.radixGroup)*h.radixDigits==bodySize;
}
bool cimVoxyMaterialRawWord(CimVoxyMaterialPage h,uint index,out uint word){return index<16u&&cimVoxyMaterialNumber(32u+5u*index,5u,word);}
bool cimVoxyMaterialPixel(CimVoxyMaterialPage h,uint mip,ivec2 position,out uvec4 rgba){
 if(mip>3u)return false;
 ivec2 size=ivec2(48,32)>>int(mip);if(any(lessThan(position,ivec2(0)))||any(greaterThanEqual(position,size)))return false;
 uint bases[4]=uint[4](0u,1536u,1920u,2016u);
 uint pi=bases[mip]+uint(position.x+size.x*position.y),ix=0u;
 if(h.palette>1u){
  uint group;if(!cimVoxyMaterialNumber(112u+5u*h.palette+(pi/h.radixGroup)*h.radixDigits,h.radixDigits,group))return false;
  uint pos=pi%h.radixGroup;
  for(uint j=pos+1u;j<h.radixGroup;j++)group/=h.palette;
  ix=group%h.palette;
  for(uint j=0u;j<=pos;j++)group/=h.palette;
  if(group!=0u)return false;
 }
 uint w;if(!cimVoxyMaterialNumber(112u+5u*ix,5u,w))return false;
 rgba=uvec4(w,w>>8u,w>>16u,w>>24u)&255u;return true;
}
// Original source atlas uses six face cells in its 3-by-2 model tile.
// Integer texel identity only: filtering at tile/atlas edges requires adjacent
// original source model texels and exact source sampler state, not clamping.
bool cimVoxyMaterialFacePixel(CimVoxyMaterialPage h,uint mip,uint face,ivec2 xy,out uvec4 rgba){
 if(mip>3u||face>5u)return false;int n=16>>int(mip);
 if(any(lessThan(xy,ivec2(0)))||any(greaterThanEqual(xy,ivec2(n))))return false;
 return cimVoxyMaterialPixel(h,mip,ivec2(int(face>>1u),int(face&1u))*n+xy,rgba);
}
bool cimVoxyColourHeader(uint bodySize,out uint count){
 uint reserved;
 return bodySize>=16u&&bodySize<=16128u&&cimVoxyMaterialMagic(true)&&cimVoxyMaterialNumber(9u,3u,count)&&count<=(16128u-16u)/8u&&cimVoxyMaterialNumber(12u,4u,reserved)&&reserved==0u&&16u+count*8u==bodySize;
}
bool cimVoxyColourRawEntry(uint count,uint sourceIndex,out uint word){
 if(sourceIndex>=65536u)return false;
 uint lo=0u,hi=count;
 for(uint k=0u;k<16u&&lo<hi;k++){uint mid=(lo+hi)>>1u,d;if(!cimVoxyMaterialNumber(16u+8u*mid,3u,d))return false;if(d<sourceIndex)lo=mid+1u;else hi=mid;}
 uint key;if(lo>=count||!cimVoxyMaterialNumber(16u+8u*lo,3u,key)||key!=sourceIndex)return false;
 return cimVoxyMaterialNumber(19u+8u*lo,5u,word);
}
