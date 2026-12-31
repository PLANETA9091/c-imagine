// Generic raw source optical state decode. Requires native-map-palette-hash.
// Authoritative scene identity, registry, chunk/light revision and full cohort
// are verified outside the shader. Header/control checks fail closed.
// Minecraft AO/shape/visibility program uses these raw facts, not server colors.
const uint CIM_OPT_DICT=0x43494d4cu,CIM_OPT_DENSE=0x43494d44u;
struct CimOpticalHeader {uint mode;uint identity;uvec3 dimensions;uint cellStart;uint cellCount;uint dataOffset;uint dictionaryCount;uint dictOffset;};
struct CimRawOptical {uint sourceStatePlusOne;uint sky;uint block;bool known;};
bool cimOpticalSymbol(sampler2D raw,ivec2 origin,uint index,out uint s){
    if(index>=16384u)return false;
    uvec3 b=uvec3(round(texelFetch(raw,origin+ivec2(int(index&127u),int(index>>7u)),0).rgb*255.0));
    return cimNativeMapSymbol((b.x<<16u)|(b.y<<8u)|b.z,s);
}
bool cimOpticalWord(sampler2D raw,ivec2 origin,uint index,uint digits,out uint v){
    if(index>=16384u||digits>16384u-index||digits==0u||digits>5u)return false;
    v=0u;
    for(uint j=0u;j<digits;j++){
        uint s;if(!cimOpticalSymbol(raw,origin,index+j,s)||s>=192u||v>(0xffffffffu-s)/192u)return false;
        v=v*192u+s;
    }
    return true;
}
bool cimOpticalPage(sampler2D raw,ivec2 origin,uint expectedIdentity,out CimOpticalHeader h){
    if(any(lessThan(origin,ivec2(0)))||any(greaterThan(origin+ivec2(128),textureSize(raw,0))))return false;
    uint w[14];if(!cimOpticalWord(raw,origin,0u,5u,w[0]))return false;
    uint n=w[0]==CIM_OPT_DICT?12u:(w[0]==CIM_OPT_DENSE?14u:0u);if(n==0u)return false;
    uint checksum=0x811c9dc5u;checksum=(checksum^w[0])*0x01000193u;
    for(uint i=1u;i<n;i++){if(!cimOpticalWord(raw,origin,i*5u,5u,w[i]))return false;if(i<n-1u)checksum=(checksum^w[i])*0x01000193u;}
    if(w[1]!=1u||w[2]!=expectedIdentity||w[n-1u]!=checksum)return false;
    h.mode=w[0];h.identity=w[2];
    if(h.mode==CIM_OPT_DICT){
      h.dimensions=uvec3(w[4],w[5],w[6]);h.cellStart=0u;h.cellCount=w[10];h.dataOffset=w[7];h.dictionaryCount=w[3];h.dictOffset=w[8];
      if(w[9]!=1u||h.dictionaryCount==0u||h.dictionaryCount>192u||h.dictOffset!=128u||h.dataOffset!=1152u||h.dictOffset+h.dictionaryCount*5u>h.dataOffset)return false;
    }else{
      h.dimensions=uvec3(w[5],w[6],w[7]);h.cellStart=w[9];h.cellCount=w[10];h.dataOffset=w[11];h.dictionaryCount=0u;h.dictOffset=0u;
      if(w[3]>=w[4]||w[4]==0u||w[4]>2u||w[12]!=4u||h.dataOffset!=128u||h.cellCount>4064u||h.cellStart!=w[3]*4064u)return false;
    }
    if(any(equal(h.dimensions,uvec3(0)))||any(greaterThan(h.dimensions,uvec3(18))))return false;
    uint total=h.dimensions.x*h.dimensions.y*h.dimensions.z;
    if(h.cellCount==0u||h.cellStart>=total||h.cellCount>total-h.cellStart)return false;
    if(h.mode==CIM_OPT_DICT&&h.cellCount!=total)return false;
    if(h.mode==CIM_OPT_DENSE&&(w[8]!=total||h.cellCount!=min(4064u,total-h.cellStart)||w[4]!=(total+4063u)/4064u))return false;
    return true;
}
bool cimOpticalCell(sampler2D raw,ivec2 origin,CimOpticalHeader h,uint cellIndex,out CimRawOptical value){
    if(cellIndex<h.cellStart||cellIndex-h.cellStart>=h.cellCount)return false;
    uint i=cellIndex-h.cellStart;uint v;
    if(h.mode==CIM_OPT_DICT){
      uint idx;if(!cimOpticalSymbol(raw,origin,h.dataOffset+i,idx)||idx>=h.dictionaryCount)return false;
      if(!cimOpticalWord(raw,origin,h.dictOffset+5u*idx,5u,v))return false;
    }else if(h.mode==CIM_OPT_DENSE){
      if(!cimOpticalWord(raw,origin,h.dataOffset+4u*i,4u,v))return false;
    }else return false;
    if(v>=0x2000000u)return false;
    value.sourceStatePlusOne=v&0x1ffffu;value.sky=(v>>17u)&15u;value.block=(v>>21u)&15u;value.known=value.sourceStatePlusOne!=0u;
    if(!value.known)return v==0u;
    return value.sourceStatePlusOne<=77600u;
}
