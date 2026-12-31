// Vertex-authenticated local raw lighting context. This bounded fragment
// operation is used only after a source triangle hit. No guessed unsupported
// tint/flat emission/lightmap/fog modes, no source output palette upload.
CimGkl cimGklCurrent;
bool cimGklFlatInvariant;
bool cimReadNativeLightFact(ivec3 cell,out CimNativeLightFact f){
    uint s,sky,bl,pr;float shade;
    if(!cimGklCell(cimGklCurrent,cell,s,sky,bl,pr,shade))return false;
    f=CimNativeLightFact(shade,cimNativeEffectiveUV2(sky,bl,(pr>>4u)&15u,(pr&2048u)!=0u),pr>>8u,pr&15u);
    return true;
}
bool cimReadNativeFlatLight(ivec3 center,ivec3 sampleCell,out uint uv2){
    if(!cimGklFlatInvariant&&any(notEqual(center,sampleCell)))return false;
    uint s,sky,bl,pr;float shade;
    uint cs,cy,cb,cp;
    if(!cimGklCell(cimGklCurrent,sampleCell,s,sky,bl,pr,shade)||
       !cimGklCell(cimGklCurrent,center,cs,cy,cb,cp,shade))return false;
    uv2=cimNativeEffectiveUV2(sky,bl,(cp>>4u)&15u,(cp&2048u)!=0u);
    return true;
}
bool cimGklEnv(uint at,out CimSourceLightmapInput e,out float fogStart){
    uint w[17];
    for(uint i=0u;i<17u;i++)if(!cimGklWord(at+5u*i,5u,w[i]))return false;
    if(w[1]>2147483647u||w[3]>1u||w[8]>1u||w[11]>1u||w[14]>1u||w[15]>1u)return false;
    e=CimSourceLightmapInput(uintBitsToFloat(w[0]),int(w[1]),uintBitsToFloat(w[2]),w[3]!=0u,
       uintBitsToFloat(w[4]),uintBitsToFloat(w[5]),uintBitsToFloat(w[6]),uintBitsToFloat(w[7]),w[8]!=0u,
       uintBitsToFloat(w[9]),uintBitsToFloat(w[10]),w[11]!=0u,uintBitsToFloat(w[12]),uintBitsToFloat(w[13]),w[14]!=0u,w[15]!=0u);
    fogStart=uintBitsToFloat(w[16]);return cimSourceLightmapInputKnown(e)&&fogStart>=0.&&!isinf(fogStart);
}
bool cimGklSample(CimSourceLightmapInput e,uint uv2,out vec4 lm){
    ivec2 uv=ivec2(uv2&65535u,uv2>>16u);
    if(any(greaterThan(uv,ivec2(240))))return false;
    vec2 p=cimSourceEraLightmapUV(uv)*16.-.5;
    ivec2 lo=ivec2(floor(p)),hi=min(lo+1,ivec2(15));vec2 f=fract(p);
    uvec4 a,b,c,d;
    if(!cimSourceLightmapTexel(lo,e,a))return false;
    b=a;c=a;d=a;
    if(f.x>0.&&hi.x!=lo.x&& !cimSourceLightmapTexel(ivec2(hi.x,lo.y),e,b))return false;
    if(f.y>0.&&hi.y!=lo.y){
        if(!cimSourceLightmapTexel(ivec2(lo.x,hi.y),e,c))return false;
        d=c;
        if(f.x>0.&&hi.x!=lo.x&& !cimSourceLightmapTexel(hi,e,d))return false;
    }else d=b;
    // Source original native GL_LINEAR UNORM8 byte quantization (two-axis
    // interpolation needs actual equivalent device proof, not only GLSL link).
    lm=vec4(floor(mix(mix(vec3(a.rgb),vec3(b.rgb),f.x),mix(vec3(c.rgb),vec3(d.rgb),f.x),f.y)+.5)/255.,1.);
    return true;
}
bool cimGklIlluminate(CimIndexedMesh h,CimIndexedHit hit,vec3 worldHit,out vec4 color){
    CimGkl g=CimGkl((gk6.w>>8u)&255u,gkLow(gk7.w),gkHigh(gk7.w),gkLow(gk8.w),gkHigh(gk8.w),gkHigh(gk8.w)+35u);
    cimGklCurrent=g;
    uint q=hit.triangle/2u,face,bits,tint;
    if(!cimGklWord(g.meta+q*15u,5u,face)||face>5u||!cimGklQuadFlags(g.meta,hit.triangle,bits)||
       !cimGklWord(g.meta+q*15u+10u,5u,tint)||tint!=0xffffffu)return false;
    uint bucket=(bits>>4u)&7u;
    uint s,sky,bl,pr;float shade;
    if(!cimGklCell(g,ivec3(0),s,sky,bl,pr,shade))return false;
    // Four original source quad vertices, verify canonical native triangle
    // pairing. No guessing missing fourth vertex for arbitrary indexed mesh.
    uint iv[6];
    for(uint i=0u;i<6u;i++)if(!cimGklWord(h.indices+(q*6u+i)*h.indexWidth,h.indexWidth,iv[i])||iv[i]>=h.vertices)return false;
    if(iv[3]!=iv[2]||iv[5]!=iv[0])return false;
    vec3 pos[4];
    uint ids[4]=uint[4](iv[0],iv[1],iv[2],iv[4]);
    for(int k=0;k<4;k++)if(!cimIndexedPosition(Sampler0,ivec2(0),h,ids[k],pos[k]))return false;
    uint dirShade;
    if(!cimGklWord(g.shade+5u*((bits&1u)!=0u?face:6u),5u,dirShade))return false;
    bool ao=(bits&8u)!=0u&&((bits&4u)!=0u||((bits&256u)!=0u&&((pr>>4u)&15u)==0u));
    cimGklFlatInvariant=(bits&128u)!=0u;
    vec4 shades;uvec4 lights;
    if(!cimNativeTerrainQuadLight(ivec3(0),int(face),pos,uintBitsToFloat(dirShade),ao,(bits&2u)!=0u,bucket<6u,int(bucket),shades,lights))return false;
    CimSourceLightmapInput e;float fogStart;
    if(!cimGklEnv(g.env,e,fogStart)||length((ModelViewMat*vec4(worldHit,1.)).xyz)>fogStart)return false;
    vec4 c=vec4(0.);bool odd=(hit.triangle&1u)!=0u;
    for(uint j=0u;j<3u;j++){
        uint k=odd?(j+2u)%4u:j;
        if(ids[k]!=hit.ids[j])return false;
        uint rgba,baked;
        if(!cimIndexedAttribute(Sampler0,ivec2(0),h,ids[k],3u,rgba)||
           !cimIndexedAttribute(Sampler0,ivec2(0),h,ids[k],7u,baked)||rgba>>24u!=255u)return false;
        uvec4 channels=uvec4(rgba&255u,(rgba>>8u)&255u,(rgba>>16u)&255u,rgba>>24u);
        uvec4 vc=cimNativeSourceRGBA(channels,shades[k],uvec3(255u),1.);
        vec4 lm;if(!cimGklSample(e,cimNativeBakedUV2(lights[k],baked),lm))return false;
        c+=(vec4(vc)/255.)*lm*hit.bary[j];
    }
    color=vec4(hit.rgba.rgb*c.rgb,hit.rgba.a);return true;
}
