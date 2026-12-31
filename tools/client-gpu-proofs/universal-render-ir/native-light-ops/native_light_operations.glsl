// Generic ordinary source terrain lighting. Color/UV2 at SOURCE vertices,
// not sampled from framebuffer. Tables are original native runtime enum metadata.
// Consumers must provide authenticated exact scene-local optical facts; false
// means unavailable/unknown. Actual source model/quad flags and tint required.
#ifndef CIM_NATIVE_LIGHT_OPERATIONS
#define CIM_NATIVE_LIGHT_OPERATIONS
struct CimNativeLightFact {
    float shadeBrightness;
    uint uv2;        // effective original packed light from raw source facts
    uint flags;      // bit0 solid, bit1 view-blocking, bit2 full collision
    uint lightBlock;
};
bool cimReadNativeLightFact(ivec3 cell, out CimNativeLightFact fact);
// Native flat getLightColor(centerState, samplePosition) can use context-dependent
// CENTER-state emissive/emission at the actual sample position, not sampled state.
bool cimReadNativeFlatLight(ivec3 centerStateCell, ivec3 sampleCell, out uint uv2);
const ivec3 CIM_LIGHT_DIRECTIONS[6]=ivec3[6](ivec3(0,-1,0),ivec3(0,1,0),ivec3(0,0,-1),ivec3(0,0,1),ivec3(-1,0,0),ivec3(1,0,0));
const ivec4 CIM_LIGHT_ADJ[6]=ivec4[6](
    ivec4(4,5,2,3),
    ivec4(5,4,2,3),
    ivec4(1,0,5,4),
    ivec4(4,5,0,1),
    ivec4(1,0,2,3),
    ivec4(0,1,2,3)
);
const ivec4 CIM_LIGHT_REMAP[6]=ivec4[6](
    ivec4(0,1,2,3),
    ivec4(2,3,0,1),
    ivec4(3,0,1,2),
    ivec4(0,1,2,3),
    ivec4(3,0,1,2),
    ivec4(1,2,3,0)
);
const uvec4 CIM_LIGHT_WEIGHT_FIELDS[24]=uvec4[24](
    uvec4(58u,154u,148u,52u),
    uvec4(42u,138u,132u,36u),
    uvec4(43u,139u,133u,37u),
    uvec4(59u,155u,149u,53u),
    uvec4(53u,149u,155u,59u),
    uvec4(37u,133u,139u,43u),
    uvec4(36u,132u,138u,42u),
    uvec4(52u,148u,154u,58u),
    uvec4(161u,65u,71u,167u),
    uvec4(177u,81u,87u,183u),
    uvec4(176u,80u,86u,182u),
    uvec4(160u,64u,70u,166u),
    uvec4(161u,167u,71u,65u),
    uvec4(160u,166u,70u,64u),
    uvec4(176u,182u,86u,80u),
    uvec4(177u,183u,87u,81u),
    uvec4(49u,145u,151u,55u),
    uvec4(33u,129u,135u,39u),
    uvec4(32u,128u,134u,38u),
    uvec4(48u,144u,150u,54u),
    uvec4(54u,150u,144u,48u),
    uvec4(38u,134u,128u,32u),
    uvec4(39u,135u,129u,33u),
    uvec4(55u,151u,145u,49u)
);

bool cimNativeLightOpen(CimNativeLightFact f) {
    return (f.flags&2u)==0u || f.lightBlock==0u;
}
uint cimNativeEffectiveUV2(uint sky,uint blockLight,uint emission,bool emissive) {
    return emissive ? 0xf000f0u : (sky<<20u)|(max(blockLight,emission)<<4u);
}
uint cimNativeBlendLight(uint a,uint b,uint c,uint d) {
    return (((a==0u?d:a)+(b==0u?d:b)+(c==0u?d:c)+d)>>2u)&0xff00ffu;
}
float cimNativeWeighted4(vec4 x,vec4 w) {
    float v=x.x*w.x;
    v=v+x.y*w.y;
    v=v+x.z*w.z;
    v=v+x.w*w.w;
    return v;
}
uint cimNativeWeightedLight(uvec4 u,vec4 w) {
    uint sky=uint(int(cimNativeWeighted4(vec4((u>>16u)&uvec4(255u)),w)))&255u;
    uint blockLight=uint(int(cimNativeWeighted4(vec4(u&uvec4(255u)),w)))&255u;
    return sky<<16u|blockLight;
}
float cimNativeAvg4(float a,float b,float c,float d) {
    float v=a+b;
    v=v+c;
    v=v+d;
    return v*.25;
}
uint cimNativeBakedUV2(uint nativeLight,uint bakedLight) {
    return max(nativeLight&65535u,bakedLight&65535u) | (max(nativeLight>>16u,bakedLight>>16u)<<16u);
}
uvec4 cimNativeSourceRGBA(uvec4 baked,float brightness,uvec3 tint,float alpha) {
    vec3 c=vec3(baked.rgb)*brightness;
    c=c*(vec3(tint)/255.0);
    float a=alpha*float(baked.a);
    a=a/255.0;
    a=a*255.0;
    // Native source FastColor ARGB32 ORs shifted truncated ints, no clamp.
    ivec3 rgb=ivec3(c);
    uint packedColor=(uint(int(a))<<24u)|(uint(rgb.r)<<16u)|(uint(rgb.g)<<8u)|uint(rgb.b);
    return uvec4((packedColor>>16u)&255u,(packedColor>>8u)&255u,packedColor&255u,(packedColor>>24u)&255u);
}
void cimNativeShape(vec3 pos[4],int face,bool fullCollision,out float shape[12],out bool offset,out bool partial) {
    vec3 mn=min(min(pos[0],pos[1]),min(pos[2],pos[3]));
    vec3 mx=max(max(pos[0],pos[1]),max(pos[2],pos[3]));
    int axis=face<2?1:face<4?2:0;
    offset=mn[axis]==mx[axis] && (fullCollision || (face%2==1 ? mx[axis]>.9999 : mn[axis]<.0001));
    partial=false;
    for(int i=0;i<3;i++) if(i!=axis) partial=partial || mn[i]>=.0001 || mx[i]<=.9999;
    shape[0]=mn.y;shape[1]=mx.y;shape[2]=mn.z;shape[3]=mx.z;shape[4]=mn.x;shape[5]=mx.x;
    for(int i=0;i<6;i++) shape[i+6]=1.0-shape[i];
}
vec4 cimNativeQuadWeights(int face,int nativeCorner,float shape[12]) {
    uvec4 w=CIM_LIGHT_WEIGHT_FIELDS[face*4+nativeCorner];
    return vec4(shape[int(w.x&15u)]*shape[int(w.x>>4u)],shape[int(w.y&15u)]*shape[int(w.y>>4u)],shape[int(w.z&15u)]*shape[int(w.z>>4u)],shape[int(w.w&15u)]*shape[int(w.w>>4u)]);
}
// Face-group shared operation: evaluate sides/forward once, four corners and
// native vertex remap. A full face bypasses non-cubic weighted interpolation.
// flatFromCullBucket must denote actual native model-flat directional path;
// per-quad NeoForge AO bypass instead uses source quad shape offset.
bool cimNativeTerrainQuadLight(ivec3 center,int face,vec3 positions[4],float directionShade,
    bool effectiveModelAO,bool quadHasAO,bool flatFromCullBucket,int cullBucketFace,
    out vec4 cornerShade,out uvec4 cornerUV2) {
    if(face<0||face>5||!(-.0001<=directionShade && directionShade<=1.0001))return false;
    CimNativeLightFact centerFact;
    if(!cimReadNativeLightFact(center,centerFact))return false;
    float shape[12];bool offset,partial;
    cimNativeShape(positions,face,(centerFact.flags&4u)!=0u,shape,offset,partial);
    ivec3 n=CIM_LIGHT_DIRECTIONS[face], ahead=center+n;
    if(!effectiveModelAO || !quadHasAO) {
        ivec3 flatSample=(offset?ahead:center);
        if(!effectiveModelAO && flatFromCullBucket) {
            if(cullBucketFace<0||cullBucketFace>5)return false;
            flatSample=center+CIM_LIGHT_DIRECTIONS[cullBucketFace];
        }
        uint l;if(!cimReadNativeFlatLight(center,flatSample,l))return false;
        cornerShade=vec4(directionShade);cornerUV2=uvec4(l);return true;
    }
    ivec3 q=offset?ahead:center;
    CimNativeLightFact front;
    if(!cimReadNativeLightFact(ahead,front))return false;
    float baseAO=offset?front.shadeBrightness:centerFact.shadeBrightness;
    uint baseLight=(offset||(front.flags&1u)==0u)?front.uv2:centerFact.uv2;
    CimNativeLightFact sides[4];bool openSide[4];ivec3 d[4];
    ivec4 ids=CIM_LIGHT_ADJ[face];
    for(int i=0;i<4;i++) {
        d[i]=CIM_LIGHT_DIRECTIONS[ids[i]];
        // This installed source version tests openness of the same side cell,
        // not an additional outward cell. Do not mix with other source versions.
        if(!cimReadNativeLightFact(q+d[i],sides[i]))return false;
        openSide[i]=cimNativeLightOpen(sides[i]);
    }
    vec4 rawShade;uvec4 rawLight;
    for(int i=0;i<4;i++) {
        int ai=i<2?0:1,bi=i==0||i==3?3:2;
        CimNativeLightFact diag=sides[ai];
        if(openSide[ai]||openSide[bi]) {
            if(!cimReadNativeLightFact(q+d[ai]+d[bi],diag))return false;
        }
        rawShade[i]=cimNativeAvg4(sides[bi].shadeBrightness,sides[ai].shadeBrightness,diag.shadeBrightness,baseAO);
        rawLight[i]=cimNativeBlendLight(sides[bi].uv2,sides[ai].uv2,diag.uv2,baseLight);
    }
    ivec4 remap=CIM_LIGHT_REMAP[face];
    for(int i=0;i<4;i++) {
        vec4 w=partial?cimNativeQuadWeights(face,i,shape):vec4(0.0);
        cornerShade[remap[i]]=(partial?cimNativeWeighted4(rawShade,w):rawShade[i])*directionShade;
        cornerUV2[remap[i]]=partial?cimNativeWeightedLight(rawLight,w):rawLight[i];
    }
    return true;
}
#endif
