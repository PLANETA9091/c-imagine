// Lossless source AO/flat fact collection convergence. The consumer already
// read the exact source center to select original model tri-state. Reuse
// that native fact and read actual other cells at one dynamic source fact
// callsite, avoiding repeated source map dictionary inlining.
bool cimGklNativeLocalQuadLight(int face,vec3 positions[4],float directionShade,
    bool effectiveModelAO,bool quadHasAO,bool flatFromCullBucket,int cullBucketFace,
    CimNativeLightFact centerFact,uint centerEmission,bool centerEmissive,
    out vec4 cornerShade,out uvec4 cornerUV2){
    if(face<0||face>5||!(-.0001<=directionShade&&directionShade<=1.0001))return false;
    float shape[12];bool offset,partial;
    cimNativeShape(positions,face,(centerFact.flags&4u)!=0u,shape,offset,partial);
    ivec3 ahead=CIM_LIGHT_DIRECTIONS[face];
    if(!effectiveModelAO||!quadHasAO){
        ivec3 sampleCell=offset?ahead:ivec3(0);
        if(!effectiveModelAO&&flatFromCullBucket){
            if(cullBucketFace<0||cullBucketFace>5)return false;
            sampleCell=CIM_LIGHT_DIRECTIONS[cullBucketFace];
        }
        uint l=centerFact.uv2;
        if(any(notEqual(sampleCell,ivec3(0)))){
            if(!cimGklFlatInvariant)return false;
            uint s,sky,bl,pr;float shade;
            if(!cimGklCell(cimGklCurrent,sampleCell,s,sky,bl,pr,shade))return false;
            l=cimNativeEffectiveUV2(sky,bl,centerEmission,centerEmissive);
        }
        cornerShade=vec4(directionShade);cornerUV2=uvec4(l);return true;
    }
    ivec3 origin=offset?ahead:ivec3(0),d[4];
    ivec4 sideIds=CIM_LIGHT_ADJ[face];for(int i=0;i<4;i++)d[i]=CIM_LIGHT_DIRECTIONS[sideIds[i]];
    CimNativeLightFact facts[9];
    int diagOrder[4];uint count=5u;
    for(uint i=0u;i<count;i++){
        ivec3 sampleCell;uint dest=i;
        if(i==0u)sampleCell=ahead;
        else if(i<5u)sampleCell=origin+d[i-1u];
        else{
            int corner=diagOrder[i-5u];int ai=corner<2?0:1,bi=corner==0||corner==3?3:2;
            sampleCell=origin+d[ai]+d[bi];dest=uint(5+corner);
        }
        if(!cimReadNativeLightFact(sampleCell,facts[dest]))return false;
        if(i==4u){
            uint n=0u;
            for(int corner=0;corner<4;corner++){
                int ai=corner<2?0:1,bi=corner==0||corner==3?3:2;
                if(cimNativeLightOpen(facts[1+ai])||cimNativeLightOpen(facts[1+bi]))diagOrder[n++]=corner;
                else facts[5+corner]=facts[1+ai];
            }
            // Exact source count is 5 plus the native open-diagonal count.
            // One dynamic raw source lookup site, no fixed large unrolled table.
            count=5u+n;
        }
    }
    CimNativeLightFact front=facts[0];
    float baseAO=offset?front.shadeBrightness:centerFact.shadeBrightness;
    uint baseLight=(offset||(front.flags&1u)==0u)?front.uv2:centerFact.uv2;
    vec4 rawShade;uvec4 rawLight;
    for(int i=0;i<4;i++){
        int ai=i<2?0:1,bi=i==0||i==3?3:2;CimNativeLightFact diag=facts[5+i];
        rawShade[i]=cimNativeAvg4(facts[1+bi].shadeBrightness,facts[1+ai].shadeBrightness,diag.shadeBrightness,baseAO);
        rawLight[i]=cimNativeBlendLight(facts[1+bi].uv2,facts[1+ai].uv2,diag.uv2,baseLight);
    }
    ivec4 remap=CIM_LIGHT_REMAP[face];
    for(int i=0;i<4;i++){
        vec4 weights=partial?cimNativeQuadWeights(face,i,shape):vec4(0.);
        cornerShade[remap[i]]=(partial?cimNativeWeighted4(rawShade,weights):rawShade[i])*directionShade;
        cornerUV2[remap[i]]=partial?cimNativeWeightedLight(rawLight,weights):rawLight[i];
    }
    return true;
}
