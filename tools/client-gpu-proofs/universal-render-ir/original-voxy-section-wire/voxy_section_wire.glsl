// Authored lossless native raw Voxy WorldSection word accessor. A caller binds
// the actual native map palette decoder cVoxySymbol(int); no LOD computation
// or source visual mesh is implemented here. Low/high u32 preserve all bits.
const uint CVX_BODY=16128u, CVX_HEADER=55u, CVX_COUNT=32768u;
struct CvxTile {uint start,count,level,uniqueCount,group,digits;ivec3 position;uvec2 key;bool valid;};
bool cVoxyDigits(uint at,uint n,out uint v){
 v=0u;if(n>5u||at>CVX_BODY||n>CVX_BODY-at)return false;
 for(uint j=0u;j<5u;j++){
  if(j>=n)break;int d=cVoxySymbol(int(at+j));
  if(d<0||d>=192||v>(0xffffffffu-uint(d))/192u)return false;
  v=v*192u+uint(d);
 }return true;
}
bool cVoxyWord(uint at,out uvec2 v){v=uvec2(0);return cVoxyDigits(at,5u,v.x)&&cVoxyDigits(at+5u,5u,v.y);}
CvxTile cVoxyTile(){
 CvxTile t;t.valid=false;t.start=0u;t.count=0u;t.level=0u;t.uniqueCount=0u;t.group=0u;t.digits=0u;t.position=ivec3(0);t.key=uvec2(0);
 if(cVoxySymbol(0)!=181||cVoxySymbol(1)!=73||cVoxySymbol(2)!=20||cVoxySymbol(3)!=119||
    cVoxySymbol(4)!=38||cVoxySymbol(5)!=172||cVoxySymbol(6)!=54||cVoxySymbol(7)!=93)return t;
 uint x,y,z;
 if(!cVoxyDigits(8u,5u,t.start)||!cVoxyDigits(13u,5u,t.count)||!cVoxyDigits(18u,5u,t.level)||
    !cVoxyDigits(23u,5u,x)||!cVoxyDigits(28u,5u,y)||!cVoxyDigits(33u,5u,z)||
    !cVoxyWord(38u,t.key)||!cVoxyDigits(48u,5u,t.uniqueCount))return t;
 int g=cVoxySymbol(53),d=cVoxySymbol(54);t.position=ivec3(uvec3(x,y,z));
 if(t.start>=CVX_COUNT||t.count==0u||t.count>CVX_COUNT-t.start||t.level>255u||
    t.uniqueCount==0u||t.uniqueCount>t.count||t.uniqueCount>(CVX_BODY-CVX_HEADER)/10u||
    g<=0||g>31||d<0||d>4||(t.uniqueCount==1u)!=(d==0)|| (d==0&&g!=1))return t;
 t.group=uint(g);t.digits=uint(d);uint at=CVX_HEADER+10u*t.uniqueCount;
 uint groups=(t.count+t.group-1u)/t.group;
 if(t.digits>0u&&groups>(CVX_BODY-at)/t.digits)return t;
 t.valid=true;return t;
}
bool cVoxyRaw(CvxTile t,uint originalNativeIndex,out uvec2 raw){
 raw=uvec2(0);if(!t.valid||originalNativeIndex<t.start||originalNativeIndex-t.start>=t.count)return false;
 uint i=originalNativeIndex-t.start,p=0u;
 if(t.uniqueCount>1u){
  uint group=i/t.group,within=i%t.group,code;
  uint at=CVX_HEADER+10u*t.uniqueCount+group*t.digits;
  if(!cVoxyDigits(at,t.digits,code))return false;
  for(uint j=0u;j<31u;j++){if(j>=t.group-1u-within)break;code/=t.uniqueCount;}
  p=code%t.uniqueCount;
 }
 return cVoxyWord(CVX_HEADER+10u*p,raw);
}
// Field extraction ABI verified from the locally installed original Voxy
// Mapper getBlockId/getBiomeId/getLightId signatures and actual bit shifts.
uint cVoxyBlock(uvec2 raw){return ((raw.x>>27u)|(raw.y<<5u))&0xfffffu;}
uint cVoxyBiome(uvec2 raw){return (raw.y>>15u)&511u;}
uint cVoxyLight(uvec2 raw){return (raw.y>>24u)&255u;}
