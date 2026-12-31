uint gkLow(uint w){return w&65535u;}uint gkHigh(uint w){return w>>16u;}
CimIndexedMesh cimGenericHeader(){
    return CimIndexedMesh(gkLow(gk0.x),gkHigh(gk0.x),gkLow(gk0.y),gkHigh(gk0.y),
       gkLow(gk0.z),gkHigh(gk0.z),gkLow(gk0.w),gkHigh(gk0.w),
       gkLow(gk1.x)+1u,gkHigh(gk1.x),gkLow(gk1.y),gkHigh(gk1.y),
       gkLow(gk1.z),gkHigh(gk1.z),gkLow(gk1.w),gkHigh(gk1.w),
       gkLow(gk2.x),gkHigh(gk2.x),gkLow(gk2.y),gkHigh(gk2.y),gk2.z,
       uintBitsToFloat(gk3.xyz),uintBitsToFloat(gk4.xyz));
}
// One source shape/UV/material/alpha/depth operation for all target phases.
// QA raw material output ONLY: no native source world AO/light/fog parity claim.
bool cimGenericFragment(out vec4 color,out float sourceDepth){
    color=vec4(0.);sourceDepth=0.;
    if(gk2.w!=1u)return false;
    vec3 origin=uintBitsToFloat(gk5.xyz);
    mat3 m=mat3(uintBitsToFloat(gk6.xyz),uintBitsToFloat(gk7.xyz),uintBitsToFloat(gk8.xyz));
    if(abs(determinant(m))<1.e-10)return false;
    mat3 im=inverse(m);mat4 iv=inverse(ModelViewMat),ip=inverse(ProjMat);
    vec3 ro=(iv*vec4(0,0,0,1)).xyz;
    vec4 fp=ip*vec4(gkNdc,0,1);
    vec3 rd=normalize((iv*vec4(fp.xyz,0)).xyz);
    vec3 o=im*(ro-origin),d=im*rd;
    CimIndexedMesh h=cimGenericHeader();CimIndexedHit hit;
    float cutoff=uintBitsToFloat(gk4.w);uint layer=gk3.w;
    if(!cimIndexedNearest(Sampler0,ivec2(0),h,o,d,0.,32768.,
        (gk5.w&1u)!=0u,cutoff,(gk5.w&2u)!=0u,hit))return false;
    color=hit.rgba;
    if(layer==1u&&color.a!=1.)return false; // no inferred opaque class
    if(layer==3u&&(h.triangles!=1u||color.a<.01))return false;
    vec4 clip=ProjMat*ModelViewMat*vec4(ro+hit.distance*rd,1.);
    if(clip.w<=0.)return false;
#ifdef RENDERPEARL_DEPTH_IS_ZERO_TO_ONE
    sourceDepth=clip.z/clip.w;
#else
    sourceDepth=.5*clip.z/clip.w+.5;
#endif
    return sourceDepth>=0.&&sourceDepth<=1.;
}
void cimGenericOutput(){
    vec4 color;float sourceDepth;
    if(!cimGenericFragment(color,sourceDepth))discard;
    gl_FragDepth=sourceDepth;
#ifdef OIT_ALPHA_ONLY
 #ifdef OIT_DEPTH_BOUNDS
    calculateDepthBounds(sourceDepth,color.a);
 #elif defined(OIT_ADDITIVE)
    discard;
 #elif defined(OIT_TRANSMITTANCE)
    cimNativeAddTransmittanceAtDepth(1.-color.a,sourceDepth);
 #else
    // Native alpha-only declaration without qualified active stage.
    discard;
 #endif
#elif defined(OIT_ACCUMULATE)
    fragColor=cimNativeSampleColorAtDepth(color,sourceDepth);
#else
    // Source multi-layer transparent path unavailable in ordinary text.
    if(gk3.w==3u)discard;
    fragColor=color;
#endif
}
