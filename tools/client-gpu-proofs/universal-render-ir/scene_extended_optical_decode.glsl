// Extended source-native context facts for ordinary terrain AO.
 // Requires scene_optical_decode.glsl (native perfect palette decoder).
// No inferred property flags, no fake brightness, unknown refuses. Scene
// lifecycle/registry/context revision and current source receipt bind externally.
const uint CIM_EXT_CONTEXT=0x43494d58u,CIM_EXT_DICT=1u,CIM_EXT_DIRECT=2u;
const uint CIM_EXT_DIRECT_CAPACITY=1354u; // floor((16384-128)/12)
struct CimExtendedHeader {uint identity;uvec3 dimensions;uint cellStart;uint cellCount;uint mode;uint dictionaryCount;uint dataOffset;};
struct CimExtendedOptical {uint sourceStatePlusOne;uint sky;uint block;float shadeBrightness;uint lightBlock;uint emission;uint flags;bool known;};
bool cimExtendedPage(sampler2D raw,ivec2 origin,uint identity,out CimExtendedHeader h){
    if(any(lessThan(origin,ivec2(0)))||any(greaterThan(origin+ivec2(128),textureSize(raw,0))))return false;
    uint w[15];uint fnv=0x811c9dc5u;
    for(uint i=0u;i<15u;i++){
      if(!cimOpticalWord(raw,origin,5u*i,5u,w[i]))return false;
      if(i<14u)fnv=(fnv^w[i])*0x01000193u;
    }
    if(w[0]!=CIM_EXT_CONTEXT||w[1]!=1u||w[2]!=identity||w[4]==0u||w[3]>=w[4]||w[14]!=fnv)return false;
    h.identity=w[2];h.dimensions=uvec3(w[5],w[6],w[7]);h.cellStart=w[9];h.cellCount=w[10];h.mode=w[11];h.dictionaryCount=w[12];h.dataOffset=w[13];
    if(any(equal(h.dimensions,uvec3(0)))||any(greaterThan(h.dimensions,uvec3(18))))return false;
    uint total=h.dimensions.x*h.dimensions.y*h.dimensions.z;
    if(total!=w[8]||h.cellStart>=total||h.cellCount==0u||h.cellCount>total-h.cellStart)return false;
    if(h.mode==CIM_EXT_DICT){
      if(w[3]!=0u||w[4]!=1u||h.cellStart!=0u||h.cellCount!=total||h.dictionaryCount==0u||h.dictionaryCount>192u||h.dataOffset!=2560u)return false;
    }else if(h.mode==CIM_EXT_DIRECT){
      if(h.dictionaryCount!=0u||h.dataOffset!=128u||h.cellCount>CIM_EXT_DIRECT_CAPACITY||h.cellStart!=w[3]*CIM_EXT_DIRECT_CAPACITY||
         w[4]!=(total+CIM_EXT_DIRECT_CAPACITY-1u)/CIM_EXT_DIRECT_CAPACITY||h.cellCount!=min(total-h.cellStart,CIM_EXT_DIRECT_CAPACITY))return false;
    }else return false;
    return true;
}
bool cimExtendedCell(sampler2D raw,ivec2 origin,CimExtendedHeader h,uint index,out CimExtendedOptical c){
    if(index<h.cellStart||index-h.cellStart>=h.cellCount)return false;
    uint i=index-h.cellStart;uint off=0u;
    if(h.mode==CIM_EXT_DICT){
        uint v;if(!cimOpticalSymbol(raw,origin,h.dataOffset+i,v)||v>=h.dictionaryCount)return false;
        off=128u+v*12u;
    }else if(h.mode==CIM_EXT_DIRECT)off=h.dataOffset+i*12u;
    else return false;
    uint a,b,d;
    if(!cimOpticalWord(raw,origin,off,4u,a)||!cimOpticalWord(raw,origin,off+4u,3u,b)||!cimOpticalWord(raw,origin,off+7u,5u,d)||a>=0x2000000u||b>=65536u)return false;
    c.sourceStatePlusOne=a&0x1ffffu;c.sky=(a>>17u)&15u;c.block=(a>>21u)&15u;c.lightBlock=b&15u;c.emission=(b>>4u)&15u;c.flags=b>>8u;c.shadeBrightness=uintBitsToFloat(d);
    c.known=c.sourceStatePlusOne!=0u;
    if(!c.known)return a==0u&&b==0u&&d==0u;
    return c.sourceStatePlusOne<=77600u&&!isnan(c.shadeBrightness)&&!isinf(c.shadeBrightness);
}
// Actual source LevelRenderer light-color rule: emissiveRendering fullbright;
// else raw block light clamped upward to actual context emission. Keep raw facts.
uint cimEffectiveSourcePackedLight(CimExtendedOptical c){
    if(!c.known)return 0xffffffffu;
    if((c.flags&8u)!=0u)return 0x00f000f0u;
    return (c.sky<<20u)|(max(c.block,c.emission)<<4u);
}
bool cimNativeDiagonalOpen(CimExtendedOptical c){return c.known&&(((c.flags&2u)==0u)||c.lightBlock==0u);}
bool cimNativeSolid(CimExtendedOptical c){return c.known&&(c.flags&1u)!=0u;}
