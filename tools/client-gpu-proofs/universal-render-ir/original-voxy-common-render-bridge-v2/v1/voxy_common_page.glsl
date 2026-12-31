// Common native text carrier for actual ORIGINAL Voxy opaque native draw ranges.
// No client-side LOD generator. The map contains source original raw packed
// quads, local immutable original GPU material bank, and a conservative index.
// Full source lifetime, digest, carrier, and draw ordering are externally bound.
const uint CIM_VOXY_COMMON_MAGIC=0x43495658u,CIM_VOXY_MODE=0xfffffff8u;
const uint CIM_VOXY_COMMON_HEAD=160u,CIM_VOXY_COMMON_BANK=4096u;
uint cimVoxyLocalMaterialBase=0u;
bool cimVoxyMeshReadSymbol(uint index,out uint value){return index<CIM_VOXY_COMMON_BANK-CIM_VOXY_COMMON_HEAD&&cimOpticalSymbol(Sampler0,ivec2(0),CIM_VOXY_COMMON_HEAD+index,value);}
bool cimVoxyMaterialReadSymbol(uint index,out uint value){return index<16128u-cimVoxyLocalMaterialBase&&cimOpticalSymbol(Sampler0,ivec2(0),cimVoxyLocalMaterialBase+index,value);}
bool cimVoxyCommonWord(uint pos,uint digits,out uint w){return cimOpticalWord(Sampler0,ivec2(0),pos,digits,w);}
bool cimVoxyCommonMarker(){uint magic;return textureSize(Sampler0,0)==ivec2(128)&&cimVoxyCommonWord(0u,5u,magic)&&magic==CIM_VOXY_COMMON_MAGIC;}
struct CimVoxyCommonPage {uvec2 key;uint group;uint quadCount;uint modelWidth;uint palette;uint radixGroup;uint radixDigits;uint bvhOff;uint nodes;uint ordOff;uint matCount;uint bankEnd;uint colorOff;uint colorSize;};
bool cimVoxyCommonNode(CimVoxyCommonPage h,uint index,out vec3 lo,out vec3 hi,out uint meta){
 if(index>=h.nodes)return false;uint at=h.bvhOff+16u*index;uvec3 a,b;
 for(uint i=0u;i<3u;i++){if(!cimVoxyCommonWord(at+2u*i,2u,a[i])||!cimVoxyCommonWord(at+6u+2u*i,2u,b[i]))return false;}
 if(any(greaterThan(a,b))||any(greaterThan(b,uvec3(769u)))||!cimVoxyCommonWord(at+12u,4u,meta)||meta>66559u)return false;
 lo=(vec3(a)-1.)/16.;hi=(vec3(b)-1.)/16.;return true;
}
bool cimVoxyCommonHeader(out CimVoxyCommonPage h){
 uint w[32],hash=0x811c9dc5u;
 for(uint i=0u;i<32u;i++){if(!cimVoxyCommonWord(5u*i,5u,w[i]))return false;if(i<31u)hash=(hash^w[i])*0x01000193u;}
 if(w[0]!=CIM_VOXY_COMMON_MAGIC||w[1]!=1u||w[2]==0u||w[31]!=hash||w[7]==0u||w[7]>128u||w[9]==0u||w[9]>7u||w[10]!=CIM_VOXY_COMMON_HEAD||w[11]<80u||w[11]>=CIM_VOXY_COMMON_BANK-CIM_VOXY_COMMON_HEAD||w[12]!=w[10]+w[11]||w[13]==0u||w[13]>63u||w[14]!=w[12]+16u*w[13]||w[14]+w[7]>CIM_VOXY_COMMON_BANK||w[15]!=CIM_VOXY_COMMON_BANK||w[16]==0u||w[16]>w[7]||w[17]>16128u||w[18]<CIM_VOXY_COMMON_BANK+10u*w[16]||w[19]<16u||w[18]+w[19]!=w[17]||w[21]!=0u||w[22]==0u||w[23]>4u||w[30]!=0u)return false;
 CimVoxyMeshPage m;
 if(!cimVoxyMeshHeader(w[11],m)||any(notEqual(m.key,uvec2(w[3],w[4])))||m.start!=w[6]||m.count!=w[7]||m.total!=w[8]||m.digestPrefix!=w[20]||m.level!=w[23])return false;
 uint first=0u;for(uint i=0u;i<w[9];i++)first+=m.groupCount[i];
 if(m.start<first||m.start>=first+m.groupCount[w[9]]||m.count>first+m.groupCount[w[9]]-m.start)return false;
 h=CimVoxyCommonPage(m.key,w[9],m.count,m.modelWidth,m.palette,m.radixGroup,m.radixDigits,w[12],w[13],w[14],w[16],w[17],w[18],w[19]);
 vec3 lo,hi;uint meta;if(!cimVoxyCommonNode(h,0u,lo,hi,meta))return false;
 return all(equal(lo,(vec3(w[24],w[25],w[26])-1.)/16.))&&all(equal(hi,(vec3(w[27],w[28],w[29])-1.)/16.));
}
