// One source LightTexture recipe callsite; evaluate each required original
// texel in the exact original order. Preserve UNORM8 interpolation sequence.
bool cimGklSample(CimSourceLightmapInput e,uint uv2,out vec4 lm){
    ivec2 uv=ivec2(uv2&65535u,uv2>>16u);
    if(any(greaterThan(uv,ivec2(240))))return false;
    vec2 p=cimSourceEraLightmapUV(uv)*16.-.5;
    ivec2 lo=ivec2(floor(p)),hi=min(lo+1,ivec2(15));vec2 f=fract(p);
    uint nx=f.x>0.&&hi.x!=lo.x?2u:1u,ny=f.y>0.&&hi.y!=lo.y?2u:1u;
    uvec4 samples[4];
    // Data-dependent finite bound makes one source recipe body instead of
    // four separately inlinable callsites. No unsupported driver pragma.
    for(uint i=0u;i<nx*ny;i++){
        uint x=i%nx,y=i/nx;
        ivec2 at=ivec2(x==0u?lo.x:hi.x,y==0u?lo.y:hi.y);
        if(!cimSourceLightmapTexel(at,e,samples[i]))return false;
    }
    uvec4 a=samples[0],b=samples[nx-1u],c=samples[(ny-1u)*nx],d=samples[nx*ny-1u];
    lm=vec4(floor(mix(mix(vec3(a.rgb),vec3(b.rgb),f.x),mix(vec3(c.rgb),vec3(d.rgb),f.x),f.y)+.5)/255.,1.);
    return true;
}
