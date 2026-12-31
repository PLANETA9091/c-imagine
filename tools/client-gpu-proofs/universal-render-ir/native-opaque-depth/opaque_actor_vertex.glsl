// CIMQ generic original immutable fixed-branch opaque draw. No source type dispatch.
// Native physical ItemDisplay quad writes opaque depth before CIMZ mask.
bool cimOpaqueActor=false;vec3 cimOpaqueActorLight=vec3(1.0);float cimOpaqueActorFogStart=0.;
if(!cimDirect && directInBounds && directP.x+28<directExtent.x &&
   all(equal(directMagic,uvec3(249,57,207))) && all(equal(cimReadData(directP+ivec2(28,0)),uvec3(62,184,23)))) {
    cimDirect=true;cimSurface=true;cimNativeAxis=true;cimDirectCutout=259;cimOpaqueActor=true;
    ivec2 p=directP;int corner=int(cimDirectByte(p,76));
    vec3 local=vec3(cimDirectFloat(p,0),cimDirectFloat(p,1),cimDirectFloat(p,2));
    vec2 originalUv=vec2(cimDirectFloat(p,3),cimDirectFloat(p,4));
    vec3 normal=vec3(cimDirectFloat(p,5),cimDirectFloat(p,6),cimDirectFloat(p,7));
    vec3 ld0=vec3(cimDirectFloat(p,8),cimDirectFloat(p,9),cimDirectFloat(p,10)),ld1=vec3(cimDirectFloat(p,11),cimDirectFloat(p,12),cimDirectFloat(p,13));
    float sky=cimDirectFloat(p,14),gamma=cimDirectFloat(p,15),ambient=cimDirectFloat(p,16);cimOpaqueActorFogStart=cimDirectFloat(p,17);
    bool good=mark.r==177 && corner>=0 && corner<4 && cimDirectByte(p,77)==1u && cimDirectByte(p,78)==0u && cimDirectByte(p,79)==0u
        && sky==1.0 && gamma==.5 && ambient==0.0 && cimOpaqueActorFogStart>0.
        && cimDirectByte(p,72)==0u && cimDirectByte(p,73)==0u && cimDirectByte(p,74)==240u && cimDirectByte(p,75)==0u
        && all(lessThanEqual(abs(local),vec3(64.))) && abs(length(ld0)-1.)<.0001 && abs(length(ld1)-1.)<.0001;
#ifdef OIT
    good=false;
#endif
    // Actual source root yaw is carried as exact representable 16-bit phase;
    // input adapter refuses any original f32 yaw not round-trippable.
    if(good){
        int raw=(mark.g<<8)|mark.b;float yaw=float(raw)*(360./65536.);if(raw>=32768)yaw-=360.;
        float halfAngle=(180.-yaw)*.017453292*.5;float qsin=sin(halfAngle),qcos=cos(halfAngle);
        float c=qcos*qcos-qsin*qsin,s=2.*(qsin*qcos);
        vec3 carrier=vec3(corner>=2?0.5:-0.5,(corner==0||corner==3)?0.5:-0.5,0.5);
        vec3 pos=vec3(c*local.x+s*local.z,local.y+.375,-s*local.x+c*local.z);
        vec3 n=vec3(c*normal.x+s*normal.z,normal.y,-s*normal.x+c*normal.z);
        vec3 nativeN=vec3(ivec3(clamp(n,vec3(-1.),vec3(1.))*127.))/127.;
        float diffuse=min(1.,(max(0.,dot(ld0,nativeN))+max(0.,dot(ld1,nativeN)))*.6+.4);
        // Original raw native LightTexture recipe specialization: block level0,
        // dimension ambient0 -> block flicker multiplies exact0. Sky level15,
        // skyDarken1, no darkness/vision/world effect, gamma=.5, native JOML unfused.
        // This is a calculation from source raw state, NOT uploaded RGB.
        float rgb=(sky*.95+.05);rgb=rgb+(.75-rgb)*.04;
        float rr=1.-rgb;float pw=rr*rr;pw=pw*rr;pw=pw*rr;
        rgb=rgb+((1.-pw)-rgb)*gamma;rgb=rgb+(.75-rgb)*.04;
        uint light=uint(clamp(rgb,0.,1.)*255.);
        cimOpaqueActorLight=vec3(float(light)/255.);
        cimColor=vec4(vec3(diffuse),1.);cimPosition+=pos-carrier;cimNormal=n;
        cimUv=(vec2(p)+originalUv)/vec2(directExtent);cimLight=ivec2(0,240);
    }else{
        // Fail closed on unknown source state or a misclassified transparent item.
        cimPosition-=vec3(corner>=2?0.5:-0.5,(corner==0||corner==3)?0.5:-0.5,0.5);
        cimColor=vec4(0.);cimUv=vec2(0);
    }
}
