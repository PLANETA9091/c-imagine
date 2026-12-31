    if(cimVoxyCommonMarker()){
        vertexColor=vec4(1);texCoord0=UV0;sphericalVertexDistance=0.;cylindricalVertexDistance=0.;
        gl_Position=vec4(2,2,2,1);cimClusterMeta2.w=CIM_VOXY_MODE;
        CimVoxyCommonPage h;if(!cimVoxyCommonHeader(h))return;
        CimVoxySectionKey key=cimDecodeOriginalVoxySectionKey(h.key);if(!key.known)return;
        ivec3 cell=cimOriginalVoxySectionBlockOrigin(key);
        if(any(greaterThan(abs(cell),ivec3(30001024,65536,30001024))))return;
        float scale=float(1u<<key.level);vec3 origin=vec3(cell-CameraBlockPos)+CameraOffset,lo,hi;uint meta;
        if(!cimVoxyCommonNode(h,0u,lo,hi,meta))return;
        vec4 bounds=cimVisClusterScreenBounds(origin,lo*scale,hi*scale);
        if(any(greaterThan(bounds.xy,bounds.zw)))return;
        cimClusterMeta0=uvec4(h.key,h.quadCount,h.group);
        cimClusterMeta1=uvec4(h.palette,h.radixGroup,h.radixDigits,h.bvhOff);
        cimClusterMeta2=uvec4(h.nodes,h.ordOff,h.matCount,CIM_VOXY_MODE);
        cimClusterMeta3=uvec4(h.colorOff,h.colorSize,h.bankEnd,h.modelWidth);
        cimClusterNdc=mix(bounds.xy,bounds.zw,vec2(UV0.x,1.-UV0.y));gl_Position=vec4(cimClusterNdc,0.,1.);return;
    }
