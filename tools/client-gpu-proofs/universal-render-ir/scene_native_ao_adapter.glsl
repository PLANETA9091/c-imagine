// Bridge shared exact source AO operation callbacks to scene-owned raw
// extended optical map data. Requires scene_extended_optical_decode.glsl,
// native_light_operations.glsl declarations; actual scene cohort authority and
// source program/quad flags must be certified before calling.
//
// Texture binding supplied by concrete native post/raw map pipeline.
// Dictionary or dense 5-page region. No per-block lighting implementation.
uniform sampler2D CimContextRaw;
CimExtendedHeader cimContextHeader[5];
ivec2 cimContextMapOrigin[5];
ivec3 cimContextLocalOrigin;
uvec3 cimContextDimensions;
uint cimContextPageCount;
bool cimContextValid;
bool cimFlatInvariant;
bool cimFlatWitnessValid;
ivec3 cimFlatWitnessCenter,cimFlatWitnessSample;
uint cimFlatWitnessEmission;
bool cimFlatWitnessEmissive;

bool cimBindSceneOpticalContext(uint sceneIdentity,ivec3 sceneLocalOrigin,ivec2 mapOrigins[5],uint pageCount){
    cimContextValid=false;cimFlatInvariant=false;cimFlatWitnessValid=false;
    if(pageCount<1u||pageCount>5u)return false;
    uint next=0u;uvec3 dimensions=uvec3(0);
    for(uint i=0u;i<pageCount;i++){
        CimExtendedHeader h;
        if(!cimExtendedPage(CimContextRaw,mapOrigins[i],sceneIdentity,h))return false;
        if(i==0u){dimensions=h.dimensions;if(h.mode==CIM_EXT_DICT&&pageCount!=1u)return false;}
        if(any(notEqual(h.dimensions,dimensions))||h.cellStart!=next)return false;
        for(uint j=0u;j<i;j++)if(all(equal(mapOrigins[i],mapOrigins[j])))return false;
        next+=h.cellCount;cimContextHeader[i]=h;cimContextMapOrigin[i]=mapOrigins[i];
    }
    if(next!=dimensions.x*dimensions.y*dimensions.z)return false;
    cimContextDimensions=dimensions;cimContextLocalOrigin=sceneLocalOrigin;cimContextPageCount=pageCount;cimContextValid=true;
    return true;
}
bool cimSceneOpticalCellAt(ivec3 cell,out CimExtendedOptical f){
    if(!cimContextValid)return false;
    ivec3 a=cell-cimContextLocalOrigin;
    if(any(lessThan(a,ivec3(0)))||any(greaterThanEqual(a,ivec3(cimContextDimensions))))return false;
    uvec3 p=uvec3(a);uint i=(p.y*cimContextDimensions.z+p.z)*cimContextDimensions.x+p.x;
    for(uint page=0u;page<cimContextPageCount;page++){
        CimExtendedHeader h=cimContextHeader[page];
        if(i>=h.cellStart&&i-h.cellStart<h.cellCount)
          return cimExtendedCell(CimContextRaw,cimContextMapOrigin[page],h,i,f)&&f.known;
    }
    return false;
}
bool cimReadNativeLightFact(ivec3 cell,out CimNativeLightFact fact){
    CimExtendedOptical c;if(!cimSceneOpticalCellAt(cell,c))return false;
    fact.shadeBrightness=c.shadeBrightness;fact.uv2=cimEffectiveSourcePackedLight(c);
    fact.flags=c.flags;fact.lightBlock=c.lightBlock;return true;
}
// Call only with explicit source certification that center-state emission and
// emissiveRendering are invariant across sampled positions, never infer from ID.
void cimSetFlatEmissionInvariant(bool certified){cimFlatInvariant=certified;cimFlatWitnessValid=false;}
bool cimSetFlatSourceWitness(ivec3 center,ivec3 sample,uint emission,bool emissive){
    cimFlatInvariant=false;cimFlatWitnessValid=false;
    if(emission>15u)return false;
    cimFlatWitnessCenter=center;cimFlatWitnessSample=sample;cimFlatWitnessEmission=emission;cimFlatWitnessEmissive=emissive;
    cimFlatWitnessValid=true;return true;
}
bool cimReadNativeFlatLight(ivec3 centerStateCell,ivec3 sampleCell,out uint uv2){
    CimExtendedOptical sampled;if(!cimSceneOpticalCellAt(sampleCell,sampled))return false;
    uint emission;bool emissive;
    if(all(equal(centerStateCell,sampleCell))||cimFlatInvariant){
        CimExtendedOptical center;if(!cimSceneOpticalCellAt(centerStateCell,center))return false;
        emission=center.emission;emissive=(center.flags&8u)!=0u;
    }else{
        if(!cimFlatWitnessValid||any(notEqual(centerStateCell,cimFlatWitnessCenter))||any(notEqual(sampleCell,cimFlatWitnessSample)))return false;
        emission=cimFlatWitnessEmission;emissive=cimFlatWitnessEmissive;
    }
    uv2=emissive?0xf000f0u:(sampled.sky<<20u)|(max(sampled.block,emission)<<4u);
    return true;
}
