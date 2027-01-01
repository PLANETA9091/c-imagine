// Generic source CT/crop terrain optical page (native map symbols in reserved
// region); no pre-lit vertices, per-block shading, or selected render outputs.
// Mode 4/8 both share the registered original native CT quad face/bucket ABI.
bool cimTerrainContextLight(CimIndexedMesh h,CimIndexedHit hit,inout vec4 color){
    const uint START=14500u;
    uint magic,flags,dc,faceCode;
    if(!cimGklWord(START,5u,magic))return false;
    if(magic==0u)return true; // explicitly legacy unlit pages, not source-lit proof
    if(magic!=0x43494c54u||
       !cimGklWord(START+5u,5u,flags)||flags>=8u||
       !cimGklWord(START+10u,5u,dc)||dc<2u||dc>75u||
       !cimGklWord(h.end+80u+(hit.triangle/2u)*6u,1u,faceCode))return false;
    uint face=faceCode&7u,bucket=faceCode>>3u;
    if(face>5u||bucket>6u)return false;
    uint dict=START+15u,cell=dict+dc*12u,sh=cell+125u;
    cimGklCurrent=CimGkl(dc,dict,cell,0u,sh,0u);
    uint s,sky,bl,pr;float shade;
    if(!cimGklCell(cimGklCurrent,ivec3(0),s,sky,bl,pr,shade))return false;
    bool ao=(flags&4u)!=0u&&((pr>>4u)&15u)==0u;
    if(!ao)return false; // no inferred flat contextual center-state semantics
    cimGklFlatInvariant=false;
    uint q=hit.triangle/2u,iv[6];
    for(uint i=0u;i<6u;i++)if(!cimGklWord(h.indices+(q*6u+i)*h.indexWidth,h.indexWidth,iv[i])||iv[i]>=h.vertices)return false;
    if(iv[3]!=iv[2]||iv[5]!=iv[0])return false;
    vec3 pos[4];uint ids[4]=uint[4](iv[0],iv[1],iv[2],iv[4]);
    for(int k=0;k<4;k++)if(!cimIndexedPosition(Sampler0,ivec2(0),h,ids[k],pos[k]))return false;
    uint dirShade;
    if(!cimGklWord(sh+5u*((flags&1u)!=0u?face:6u),5u,dirShade))return false;
    vec4 shades;uvec4 lights;
    if(!cimNativeTerrainQuadLight(ivec3(0),int(face),pos,uintBitsToFloat(dirShade),ao,(flags&2u)!=0u,bucket<6u,int(bucket),shades,lights))return false;
    vec4 lit=vec4(0.);bool odd=(hit.triangle&1u)!=0u;
    for(uint j=0u;j<3u;j++){
        uint k=odd?(j+2u)%4u:j;
        if(ids[k]!=hit.ids[j])return false;
        uint rgba,baked;
        if(!cimIndexedAttribute(Sampler0,ivec2(0),h,ids[k],3u,rgba)||
           !cimIndexedAttribute(Sampler0,ivec2(0),h,ids[k],7u,baked)||rgba>>24u!=255u)return false;
        uvec4 channels=uvec4(rgba&255u,(rgba>>8u)&255u,(rgba>>16u)&255u,rgba>>24u);
        uvec4 vc=cimNativeSourceRGBA(channels,shades[k],uvec3(255u),1.);
        uint uv2=cimNativeBakedUV2(lights[k],baked);
        ivec2 uv=ivec2(uv2&65535u,uv2>>16u);
        if(any(greaterThan(uv,ivec2(240))))return false;
        // Exact *target native* lightmap sampling. Source-era LightTexture
        // recipe absent for this cohort, do not claim final RGB parity.
        vec4 lm=texture(Sampler2,clamp(vec2(uv)/256.+.5/16.,vec2(.5/16.),vec2(15.5/16.)));
        lit+=(vec4(vc)/255.)*lm*hit.bary[j];
    }
    color.rgb*=lit.rgb;return true;
}
