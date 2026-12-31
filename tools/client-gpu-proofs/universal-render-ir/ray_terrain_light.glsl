// Generic source terrain per-corner lighting consumer for original quad rays.
// Source final RGBA includes source shade/AO/tint exactly ONCE. Client evaluates
// source AO/UV2 from certified actual raw state/context, not per-edit pack.
// Lightmap must be actual supplied native illumination texture, never constant
// white/brightness. The native source 1.21.1 and target 26.3 UV conventions
// are intentionally distinct; choose only from explicit source/target contract.
const uint CIM_LIGHTMAP_SOURCE_1211=1u,CIM_LIGHTMAP_TARGET_263=2u;
struct CimRayCornerLight {vec4 sourceRGBA;ivec2 packedUV2;};
bool cimRayCornerLightDecode(uint rgb,uint packed,out CimRayCornerLight c){
    if(rgb>0xffffffu||packed>0xffffffu)return false;
    uint b=packed&255u,s=(packed>>8u)&255u,a=packed>>16u;
    if(b>240u||s>240u)return false; // unknown sentinel, never substitute black.
    c.sourceRGBA=vec4(float((rgb>>16u)&255u),float((rgb>>8u)&255u),float(rgb&255u),float(a))/255.0;
    c.packedUV2=ivec2(int(b),int(s));return true;
}
bool cimRaySampleNativeLightmap(sampler2D lm,ivec2 uv,uint mode,out vec4 light){
    if(any(notEqual(textureSize(lm,0),ivec2(16)))||any(lessThan(uv,ivec2(0)))||any(greaterThan(uv,ivec2(240))))return false;
    vec2 p=vec2(uv)/256.0;
    if(mode==CIM_LIGHTMAP_TARGET_263)p+=0.5/16.0;
    else if(mode!=CIM_LIGHTMAP_SOURCE_1211)return false;
    light=texture(lm,clamp(p,vec2(.5/16.),vec2(15.5/16.)));return true;
}
bool cimRayTerrainLight(sampler2D nativeLightmap,uint mode,CimOriginalRayHit hit,CimRayCornerLight corners[4],out vec4 shaded){
    uvec3 ids=hit.triangle==0u?uvec3(0,1,2):uvec3(2,3,0);
    if(hit.triangle>1u||any(lessThan(hit.barycentric,vec3(-0.00001)))||abs(dot(hit.barycentric,vec3(1))-1.0)>0.0001)return false;
    // Source pipeline multiplies source corner color and actual lightmap at
    // vertex then interpolates the product, not independently sampled UV2.
    vec4 values[3];
    for(uint i=0u;i<3u;i++){
      CimRayCornerLight c=corners[ids[i]];vec4 lm;
      if(!cimRaySampleNativeLightmap(nativeLightmap,c.packedUV2,mode,lm))return false;
      values[i]=c.sourceRGBA*lm;
    }
    shaded=values[0]*hit.barycentric.x+values[1]*hit.barycentric.y+values[2]*hit.barycentric.z;
    return true;
}
