// Vertex proof of every input that could make the ordinary raw source-light
// fragment fail. This keeps native alpha-only stages exactly depth/coverage
// only, without invoking original terrain AO or LightTexture color recipe.
// Stricter than hit-local light: missing raw cells/geometry refuse whole page.
bool cimGklNativeAttr(CimIndexedMesh h,uint id,uint a,out uint w){
    uint d;
    return id<h.vertices&&a<9u&&
      cimGklWord(h.attrs+(9u*id+a)*h.vertexWidth,h.vertexWidth,d)&&d<h.vertexWords&&
      cimGklWord(h.dict+5u*d,5u,w);
}
bool cimGklRawFactKnown(CimGkl g,uint i){
    uint raw,pr,s;
    if(i==0u||i>=g.count||!cimGklWord(g.dict+12u*i,4u,raw)||
       !cimGklWord(g.dict+12u*i+4u,3u,pr)||!cimGklWord(g.dict+12u*i+7u,5u,s))return false;
    float shade=uintBitsToFloat(s);
    return raw<33554432u&&pr<=65535u&&(raw&131071u)>0u&&(raw&131071u)<=77600u&&shade>=0.&&shade<=1.;
}
bool cimGklAllCoverageKnown(CimGkl g,CimIndexedMesh h){
    for(uint i=1u;i<g.count;i++)if(!cimGklRawFactKnown(g,i))return false;
    for(uint i=0u;i<125u;i++){
        uint d;if(!cimGklWord(g.cell+i,1u,d)||d==0u||d>=g.count)return false;
    }
    for(uint i=0u;i<7u;i++){
        uint b;if(!cimGklWord(g.shade+5u*i,5u,b))return false;
        float v=uintBitsToFloat(b);if(!(v>=0.&&v<=1.))return false;
    }
    CimSourceLightmapInput e;float fogStart;
    if(!cimGklEnv(g.env,e,fogStart))return false;
    // The source recipe may refuse a vision normalization singularity.
    // In the known domain positive base tint guarantees max(rgb)>0:
    // default path +.04*.75, force-bright path +.25*positive, nonzero
    // darkening multiplier. Raw environment validation excludes NaN/Inf.
    uint center,sky,bl,pr;float shade;
    if(!cimGklCell(g,ivec3(0),center,sky,bl,pr,shade))return false;
    for(uint q=0u;q<h.triangles/2u;q++){
        uint face,bits;
        if(!cimGklWord(g.meta+q*15u,5u,face)||face>5u||!cimGklQuadFlags(g.meta,2u*q,bits))return false;
        uint ix[6];
        for(uint i=0u;i<6u;i++)if(!cimGklWord(h.indices+(q*6u+i)*h.indexWidth,h.indexWidth,ix[i])||ix[i]>=h.vertices)return false;
        if(ix[3]!=ix[2]||ix[5]!=ix[0])return false;
        uint ids[4]=uint[4](ix[0],ix[1],ix[2],ix[4]);
        vec3 mn=vec3(1.),mx=vec3(0.);
        for(uint k=0u;k<4u;k++){
            uvec3 p;uint rgba,packedUV;
            for(uint j=0u;j<3u;j++)if(!cimGklNativeAttr(h,ids[k],j,p[j]))return false;
            vec3 v=uintBitsToFloat(p);
            if(!all(greaterThanEqual(v,vec3(0.)))||!all(lessThanEqual(v,vec3(1.)))||
               !cimGklNativeAttr(h,ids[k],3u,rgba)||(rgba>>24u)!=255u||
               !cimGklNativeAttr(h,ids[k],7u,packedUV)||(packedUV&65535u)>240u||
               (packedUV>>16u)>240u)return false;
            mn=min(mn,v);mx=max(mx,v);
        }
        // Native ordinary AO non-cubic weights are products of independent
        // unit coordinate/complement components; for valid rectangular input
        // sums are bounded because each axis corner coordinate is selected
        // consistently, max source UV2 240 never rounds to 241.
        // Exact conservative shape gate below: each native corner currently
        // lives on one planar axis-aligned quad, no degenerate slanted case.
        int axis=face<2u?1:face<4u?2:0;
        if(mn[axis]!=mx[axis])return false;
        bool ao=(bits&8u)!=0u&&((bits&4u)!=0u||((bits&256u)!=0u&&((pr>>4u)&15u)==0u));
        if(!ao||(bits&2u)==0u){
            bool offset=(pr&1024u)!=0u||((face&1u)!=0u?mx[axis]>.9999:mn[axis]<.0001);
            uint bucket=(bits>>4u)&7u;
            if((bits&128u)==0u&&(offset||(!ao&&bucket<6u)))return false;
        }
    }
    return true;
}
