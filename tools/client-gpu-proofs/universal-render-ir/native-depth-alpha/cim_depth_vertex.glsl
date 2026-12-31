// CIMZ typed raw depth-only geometry. No actor/mod dispatch or source pixels.
// Vertex prepass reads 8 original local vertices once per native carrier vertex.
// Reuse common varying slots in ordinary text; small independent OIT path.
#if !defined(IS_GUI) && !defined(IS_SEE_THROUGH) && !defined(IS_GRAYSCALE)
#include <minecraft:globals.glsl>
@CIM_DEPTH_VARYINGS@
const uint CIM_DEPTH_MARKER = 0xfffffff0u;
@CIM_DEPTH_DIGITS@
bool cimDepthWord(uint word,out uint v){
    if(word>=48u)return false;v=0u;
    for(uint i=0u;i<8u;i++){
        uint p=word*8u+i;
        uvec3 b=uvec3(round(texelFetch(Sampler0,ivec2(int(p&127u),int(p>>7u)),0).rgb*255.));
        uint digit;if(!cimDepthDigit((b.x<<16u)|(b.y<<8u)|b.z,digit))return false;
        v=(v<<4u)|digit;
    }
    return true;
}
void cimDepthSet(uint i,uvec4 v) {
    if(i==0u){cimClusterMeta0=v;return;}if(i==1u){cimClusterMeta1=v;return;}
    if(i==2u){cimClusterMeta3=v;return;}if(i==3u){cimClusterMeta4=v;return;}
    if(i==4u){cimClusterMeta5=v;return;}if(i==5u){cimClusterRect0=v;return;}
    if(i==6u){cimClusterRect1=v;return;}cimClusterRect2=v;
}
bool cimDepthVertex(){
    @CIM_DEPTH_INIT@
    if(any(notEqual(textureSize(Sampler0,0),ivec2(128))))return false;
    uint mark;if(!cimDepthWord(0u,mark)||mark!=0x43494d5au)return false;
    cimClusterMeta2=uvec4(0u,0u,0u,CIM_DEPTH_MARKER);
    vertexColor=vec4(1);texCoord0=UV0;sphericalVertexDistance=0.;cylindricalVertexDistance=0.;
    cimClusterNdc=vec2(2.);gl_Position=vec4(2.,2.,2.,1.);
#if defined(OIT_TRANSMITTANCE) || defined(OIT_ACCUMULATE)
    // Depth-only does not submit color, coverage, or transmittance in these passes.
    return true;
#else
    uint w[48];uint hash=2166136261u;
    for(uint i=0u;i<48u;i++){
        if(!cimDepthWord(i,w[i]))return true;
        if(i<46u)hash=(hash^w[i])*16777619u;
    }
    // flags=active|native-cull|earlier-opaque-phase-authorized. Outer
    // source authority must prove earlier color was written BEFORE publishing.
    if(w[0]!=0x43494d5au||w[1]!=1u||w[2]!=7u||w[3]<3u||w[3]>8u||w[4]<1u||w[4]>6u||w[5]==0u||w[6]==0u||w[7]==0u||w[15]!=0u||w[46]!=hash||w[47]!=0x5a4d4943u)return true;
    ivec3 block=ivec3(w[8],w[9],w[10]);
    if(any(greaterThan(abs(vec3(block)),vec3(3.0e7))))return true;
    vec3 frac=uintBitsToFloat(uvec3(w[11],w[12],w[13]));
    float yaw=uintBitsToFloat(w[14]);
    if(any(isnan(frac))||any(isinf(frac))||any(lessThan(frac,vec3(0)))||any(greaterThanEqual(frac,vec3(1)))||isnan(yaw)||isinf(yaw)||abs(yaw)>360.)return true;
    vec3 world=vec3(block-CameraBlockPos)+(frac+CameraOffset);
    float rad=-yaw*(3.14159265358979323846/180.),co=cos(rad),si=sin(rad);
    vec2 lo=vec2(1e20),hi=vec2(-1e20);bool crosses=false,front=false;
    for(uint i=0u;i<8u;i++){
        vec3 local=uintBitsToFloat(uvec3(w[16u+3u*i],w[17u+3u*i],w[18u+3u*i]));
        uint code=i<6u?w[40u+i]:0u;
        if(i>=w[3]){if(any(notEqual(floatBitsToUint(local),uvec3(0))))return true;local=vec3(0);}
        if(any(isnan(local))||any(isinf(local))||any(greaterThan(abs(local),vec3(64.))))return true;
        if(i<w[4]){
            if((code&0xffff0000u)!=0u)return true;
            uvec4 idx=(uvec4(code)>>uvec4(0,4,8,12))&15u;
            if(any(greaterThanEqual(idx,uvec4(w[3])))||idx.x==idx.y||idx.x==idx.z||idx.x==idx.w||idx.y==idx.z||idx.y==idx.w||idx.z==idx.w)return true;
        }else if(code!=0u)return true;
        vec3 rotated=vec3(co*local.x+si*local.z,local.y,-si*local.x+co*local.z);
        vec3 vp=(ModelViewMat*vec4(world+rotated,1.)).xyz;
        cimDepthSet(i,uvec4(floatBitsToUint(vp),code));
        if(i>=w[3])continue;
        vec4 cp=ProjMat*vec4(vp,1.);
        if(cp.w<=1e-5){crosses=true;continue;}front=true;
        vec2 nd=cp.xy/cp.w;lo=min(lo,nd);hi=max(hi,nd);
    }
    if(!front)return true;
    if(crosses){lo=vec2(-1);hi=vec2(1);}else{
        vec2 margin=max(vec2(.001),2./max(ScreenSize,vec2(1.)));
        lo=max(lo-margin,vec2(-1));hi=min(hi+margin,vec2(1));
    }
    if(any(greaterThan(lo,hi)))return true;
    cimClusterMeta2=uvec4(w[4],w[3],w[7],CIM_DEPTH_MARKER);
    cimClusterNdc=mix(lo,hi,vec2(UV0.x,1.-UV0.y));
    gl_Position=vec4(cimClusterNdc,0.,1.);return true;
#endif
}
#endif
