// Generic scene pose map row decoder. Requires native-map-palette-hash.glsl
// and scene_transform.glsl. Decode exact native RGB; never nearest-match colors.
// Row is 128x2 native map patch with 8-symbol guards, 48 u32 words, checksum.
// World/session/complete source receipt and target clock validation are separate
// authoritative admission gates. Per-scene decoding belongs in a prepass,
// not a full row decoder repeated for each world fragment.
const uint CIM_SCENE_ROW_MAGIC=0x43494d53u,CIM_SCENE_ROW_ABI=1u;
const uint CIM_SCENE_ROW_GUARD[8]=uint[8](191u,42u,157u,83u,3u,179u,62u,7u);
bool cimSceneMapSymbol(sampler2D raw,ivec2 origin,uint index,out uint s){
    ivec2 q=origin+ivec2(int(index&127u),int(index>>7u));
    uvec3 b=uvec3(round(texelFetch(raw,q,0).rgb*255.0));
    return cimNativeMapSymbol((b.x<<16u)|(b.y<<8u)|b.z,s);
}
bool cimSceneMapWord(sampler2D raw,ivec2 origin,uint wordIndex,out uint v){
    if(wordIndex>=48u)return false;v=0u;
    for(uint k=0u;k<5u;k++){
        uint s;if(!cimSceneMapSymbol(raw,origin,8u+wordIndex*5u+k,s)||s>=192u||v>(0xffffffffu-s)/192u)return false;
        v=v*192u+s;
    }
    return true;
}
bool cimSceneMapRow(sampler2D raw,ivec2 origin,uint generationPrefix,uint bindingPrefix,bool live,out uint words[48]){
    if(any(lessThan(origin,ivec2(0)))||any(greaterThan(origin+ivec2(128,2),textureSize(raw,0))))return false;
    for(uint i=0u;i<8u;i++){
        uint a,b;
        if(!cimSceneMapSymbol(raw,origin,i,a)||!cimSceneMapSymbol(raw,origin,248u+i,b)||a!=CIM_SCENE_ROW_GUARD[i]||b!=CIM_SCENE_ROW_GUARD[7u-i])return false;
    }
    uint h=0x811c9dc5u;
    for(uint i=0u;i<48u;i++){
        if(!cimSceneMapWord(raw,origin,i,words[i]))return false;
        if(i<47u)h=(h^words[i])*0x01000193u;
    }
    if(words[0]!=CIM_SCENE_ROW_MAGIC||words[1]!=CIM_SCENE_ROW_ABI||words[11]!=generationPrefix||words[46]!=bindingPrefix||words[47]!=h)return false;
    if(live&&words[10]==0xffffffffu)return false;
    return true;
}
CimScenePoseInput cimSceneMapPose(uint w[48],uint off){
    return CimScenePoseInput(ivec3(int(w[off]),int(w[off+1u]),int(w[off+2u])),
        uintBitsToFloat(uvec3(w[off+3u],w[off+4u],w[off+5u])),
        uintBitsToFloat(uvec4(w[off+6u],w[off+7u],w[off+8u],w[off+9u])),
        uintBitsToFloat(uvec3(w[off+10u],w[off+11u],w[off+12u])),
        uintBitsToFloat(uvec3(w[off+13u],w[off+14u],w[off+15u])));
}
// RGBA8 data target handoff helper. No filtering/conversion may occur between
// exact prepass write/read; actual stock framebuffer path must be proven.
vec4 cimSceneWordRGBA(uint x){return vec4(float(x&255u),float((x>>8u)&255u),float((x>>16u)&255u),float(x>>24u))/255.0;}
uint cimSceneRGBAWord(vec4 c){uvec4 b=uvec4(round(c*255.0));return b.x|(b.y<<8u)|(b.z<<16u)|(b.w<<24u);}
