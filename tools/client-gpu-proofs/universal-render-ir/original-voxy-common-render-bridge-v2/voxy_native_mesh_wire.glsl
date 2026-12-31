// Lossless map-body reader for ORIGINAL native Voxy-produced packed meshes.
// Outer code supplies a validated, body-local optical symbol callback.
// Original raw quad fields, no new LoD construction.
bool cimVoxyMeshReadSymbol(uint index, out uint value);
bool cimVoxyMeshDigit(uint p,out uint d){return cimVoxyMeshReadSymbol(p,d)&&d<192u;}
bool cimVoxyMeshRead32(uint p,uint n,out uint v){
 v=0u;for(uint i=0u;i<n;i++){uint d;if(!cimVoxyMeshDigit(p+i,d)||v>(0xffffffffu-d)/192u)return false;v=v*192u+d;}return true;
}
bool cimVoxyMeshRead38(uint p,out uvec2 v){
 v=uvec2(0u);for(uint i=0u;i<6u;i++){uint d;if(!cimVoxyMeshDigit(p+i,d))return false;
 uint a=(v.x&65535u)*192u+d,b=(v.x>>16u)*192u+(a>>16u);
 v=uvec2((a&65535u)|(b<<16u),v.y*192u+(b>>16u));}return v.y<64u;
}
struct CimVoxyMeshPage {uvec2 key; uint aabb;uint children;uint total;uint start;uint count;uint groupCount[8];uint digestPrefix;uint modelWidth;uint level;uint palette;uint radixGroup;uint radixDigits;uint bodySize;};
bool cimVoxyMeshHeader(uint length,out CimVoxyMeshPage h){
 uint magic[8]=uint[8](181u,73u,20u,119u,38u,172u,54u,94u);
 if(length<80u||length>16128u)return false;h.bodySize=length;
 for(uint i=0u;i<8u;i++){uint d;if(!cimVoxyMeshDigit(i,d)||d!=magic[i])return false;}
 uint ver,check;
 if(!cimVoxyMeshDigit(8u,ver)||ver!=1u||!cimVoxyMeshDigit(9u,h.modelWidth)||(h.modelWidth!=16u&&h.modelWidth!=20u)||!cimVoxyMeshDigit(10u,h.level)||h.level>4u)return false;
 if(!cimVoxyMeshRead32(11u,5u,h.key.x)||!cimVoxyMeshRead32(16u,5u,h.key.y)||h.level!=(h.key.y>>28u)||(h.key.x&15u)!=0u||!cimVoxyMeshRead32(21u,5u,h.aabb)||!cimVoxyMeshRead32(26u,2u,h.children)||h.children>256u)return false;
 if(!cimVoxyMeshRead32(28u,5u,h.total)||h.total==0u||h.total>65535u||!cimVoxyMeshRead32(33u,5u,h.start)||h.start>=h.total||!cimVoxyMeshRead32(38u,5u,h.count)||h.count==0u||h.count>h.total-h.start)return false;
 uint sum=0u;for(uint i=0u;i<8u;i++){if(!cimVoxyMeshRead32(43u+3u*i,3u,h.groupCount[i])||h.groupCount[i]>65535u)return false;sum+=h.groupCount[i];}if(sum!=h.total)return false;
 if(!cimVoxyMeshRead32(67u,5u,h.digestPrefix)||!cimVoxyMeshRead32(72u,3u,h.palette)||h.palette==0u||h.palette>h.count||!cimVoxyMeshDigit(75u,h.radixGroup)||!cimVoxyMeshDigit(76u,h.radixDigits)||!cimVoxyMeshRead32(77u,3u,check)||check!=0u)return false;
 if(h.radixGroup==0u||h.radixGroup>31u||h.radixDigits>4u||(h.palette==1u?(h.radixGroup!=1u||h.radixDigits!=0u):h.radixDigits==0u))return false;
 uint cap=1u;for(uint i=0u;i<h.radixDigits;i++)cap*=192u;
 uint pow=1u;for(uint i=0u;i<h.radixGroup;i++){if(pow>cap/h.palette)return false;pow*=h.palette;}
 return 80u+6u*h.palette+4u*h.count+((h.count+h.radixGroup-1u)/h.radixGroup)*h.radixDigits==length;
}
bool cimVoxyMeshRawQuad(CimVoxyMeshPage h,uint local,out uvec2 raw){
 if(local>=h.count)return false;
 uint low,start=80u+6u*h.palette,ix=0u;
 if(!cimVoxyMeshRead32(start+4u*local,4u,low)||low>=67108864u)return false;
 if(h.palette>1u){
  uint group;if(!cimVoxyMeshRead32(start+4u*h.count+(local/h.radixGroup)*h.radixDigits,h.radixDigits,group))return false;
  uint pos=local%h.radixGroup;
  for(uint j=pos+1u;j<h.radixGroup;j++)group/=h.palette;
  ix=group%h.palette;
  for(uint j=0u;j<=pos;j++)group/=h.palette;
  if(group!=0u)return false;
 }
 uvec2 upper;if(!cimVoxyMeshRead38(80u+6u*ix,upper))return false;
 raw=uvec2(low|(upper.x<<26u),(upper.x>>6u)|(upper.y<<26u));
 return any(notEqual(raw,uvec2(0u)))&&(raw.x&7u)<6u;
}
