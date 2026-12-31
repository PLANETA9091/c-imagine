#if !defined(IS_GUI) && !defined(IS_SEE_THROUGH) && !defined(IS_GRAYSCALE)
#include <minecraft:projection.glsl>
@CIM_DEPTH_VARYINGS@
const uint CIM_DEPTH_MARKER=0xfffffff0u;
uvec4 cimDepthGet(uint i){
    if(i==0u)return cimClusterMeta0;if(i==1u)return cimClusterMeta1;
    if(i==2u)return cimClusterMeta3;if(i==3u)return cimClusterMeta4;
    if(i==4u)return cimClusterMeta5;if(i==5u)return cimClusterRect0;
    if(i==6u)return cimClusterRect1;return cimClusterRect2;
}
void cimDepthTriangle(vec3 rd,vec3 a,vec3 b,vec3 c,inout float nearest){
    vec3 e1=b-a,e2=c-a,p=cross(rd,e2);float det=dot(e1,p);
    // Exact original source oriented triangle, backface cull.
    if(det<=1e-9)return;
    vec3 s=-a;float u=dot(s,p)/det;
    if(u<0.||u>1.)return;
    vec3 q=cross(s,e1);float v=dot(rd,q)/det;
    if(v<0.||u+v>1.)return;
    float t=dot(e2,q)/det;if(t>0.&&t<nearest)nearest=t;
}
void cimDepthOnlyFragment(){
#if defined(OIT_TRANSMITTANCE) || defined(OIT_ACCUMULATE)
    discard;
#else
    if(cimClusterMeta2.x==0u||cimClusterMeta2.x>6u||cimClusterMeta2.y<3u||cimClusterMeta2.y>8u||cimClusterMeta2.z==0u)discard;
    vec3 rd=normalize((inverse(ProjMat)*vec4(cimClusterNdc,0.,1.)).xyz);
    float nearest=1e30;
    for(uint i=0u;i<6u;i++){
        if(i>=cimClusterMeta2.x)break;
        uint code=cimDepthGet(i).w;uvec4 idx=(uvec4(code)>>uvec4(0,4,8,12))&15u;
        vec3 a=uintBitsToFloat(cimDepthGet(idx.x).xyz),b=uintBitsToFloat(cimDepthGet(idx.y).xyz),c=uintBitsToFloat(cimDepthGet(idx.z).xyz),d=uintBitsToFloat(cimDepthGet(idx.w).xyz);
        cimDepthTriangle(rd,a,b,c,nearest);cimDepthTriangle(rd,c,d,a,nearest);
    }
    if(nearest==1e30)discard;
    vec4 clip=ProjMat*vec4(rd*nearest,1.);
    if(clip.w<=0.)discard;
#ifdef RENDERPEARL_DEPTH_IS_ZERO_TO_ONE
    float depth=clip.z/clip.w;
#else
    float depth=.5*clip.z/clip.w+.5;
#endif
    if(depth<0.||depth>1.||isnan(depth)||isinf(depth))discard;
    gl_FragDepth=depth;
#ifdef OIT_DEPTH_BOUNDS
    // EXACT native OIT depth-bounds clear/MAX identity for RGB.
    // Only the native nearest opaque device-depth lane (w) is touched.
    // Native LevelRenderer.executeDepthBoundsCull writes w into MAIN depth.
    fragColor=vec4(uintBitsToFloat(0xff7fffffu),0.,0.,depth);
#else
    // Stock text normal blend leaves destination RGB AND alpha unchanged.
    fragColor=vec4(0.);
#endif
#endif
}
#endif
