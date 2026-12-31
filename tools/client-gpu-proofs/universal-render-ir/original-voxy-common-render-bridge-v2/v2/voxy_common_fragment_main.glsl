    if(cimClusterMeta2.w==CIM_VOXY_MODE){
        CimVoxyCommonPage h=CimVoxyCommonPage(cimClusterMeta0.xy,cimClusterMeta0.w,cimClusterMeta0.z,cimClusterMeta3.w,cimClusterMeta1.x,cimClusterMeta1.y,cimClusterMeta1.z,cimClusterMeta1.w,cimClusterMeta2.x,cimClusterMeta2.y,cimClusterMeta2.z,cimClusterMeta3.z,cimClusterMeta3.x,cimClusterMeta3.y);
        CimVoxySectionKey key=cimDecodeOriginalVoxySectionKey(h.key);if(!key.known)discard;
        mat4 invView=inverse(ModelViewMat),invProj=inverse(ProjMat);vec3 ro=(invView*vec4(0,0,0,1)).xyz;
        vec4 farP=invProj*vec4(cimClusterNdc,0,1);vec3 rd=normalize((invView*vec4(farP.xyz,0)).xyz);
        vec3 origin=vec3(cimOriginalVoxySectionBlockOrigin(key)-CameraBlockPos)+CameraOffset;float scale=float(1u<<key.level);
        vec3 dx=dFdx(rd),dy=dFdy(rd);
        float sx=(int(floor(gl_FragCoord.x))&1)==0?1.:-1.,sy=(int(floor(gl_FragCoord.y))&1)==0?1.:-1.;
        CimVoxyCommonHit hit;if(!cimVoxyCommonNearest(h,(ro-origin)/scale,rd/scale,(rd+sx*dx)/scale,(rd+sy*dy)/scale,hit))discard;
        vec3 point=ro+rd*hit.t;vec4 clip=ProjMat*ModelViewMat*vec4(point,1.);if(clip.w<=0.)discard;
        #ifdef RENDERPEARL_DEPTH_IS_ZERO_TO_ONE
        float depth=clip.z/clip.w;
        #else
        float depth=.5*clip.z/clip.w+.5;
        #endif
        if(depth<0.||depth>1.)discard;gl_FragDepth=depth;
        // Exact original source raw light ID is decoded. Here the stock
        // target lightmap is used, not a purported original Voxy lightmap.
        vec2 lm=(vec2((hit.light>>4u)&15u,hit.light&15u)+.5)/16.;
        vec4 light=texture(Sampler2,lm);
        fragColor=apply_fog(vec4(hit.rgba.rgb*light.rgb,1.),fog_spherical_distance(point),fog_cylindrical_distance(point),FogEnvironmentalStart,FogEnvironmentalEnd,FogRenderDistanceStart,FogRenderDistanceEnd,FogColor);return;
    }
