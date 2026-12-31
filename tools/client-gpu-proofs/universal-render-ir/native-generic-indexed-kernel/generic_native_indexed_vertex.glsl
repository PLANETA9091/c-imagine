// Generic CIJ1 immutable native geometry + GIK1 raw source object binding.
// Shared geometry ABI regardless of source domain. Data-only bindings cannot
// render; raw material diagnostic requires an independently admitted source
// transform and nearest-level-zero sampling. No production lighting claims.
bool cimGenericReadBinding(out uint w[40]){
    uint hash=0x811c9dc5u;
    for(uint i=0u;i<40u;i++){
        if(!cimOpticalWord(Sampler0,ivec2(0),15600u+5u*i,5u,w[i]))return false;
        if(i<39u)hash=(hash^w[i])*0x01000193u;
    }
    return w[0]==0x4349474bu&&w[1]==1u&&w[39]==hash&&w[38]==0u;
}
uint cimGenericPair(uint a,uint b){return a|(b<<16u);}
bool cimGenericFinite3(vec3 p){return !any(isnan(p))&&!any(isinf(p));}
void cimGenericIndexedVertex(){
    // Recognized source data must never show a raw carrier or invented source shading.
    gk2.w=0u;gl_Position=vec4(2.,2.,2.,1.);vertexColor=vec4(1.);
    texCoord0=UV0;sphericalVertexDistance=0.;cylindricalVertexDistance=0.;
    uint w[40];if(!cimGenericReadBinding(w))return;
    if(w[33]!=1u||w[34]!=1u||w[35]==0u||w[36]==0u||w[37]==0u||
        w[6]==0u||all(equal(uvec4(w[7],w[8],w[9],w[10]),uvec4(0u))))return;
    // Source policy raw data interpreted by one generic geometric kernel.
    // 1 opaque, 2 cutout, 3 translucent, with exact admitted source cutoff.
    if(w[29]>1u||w[31]>1u||w[32]<1u||w[32]>3u)return;
    float cutoff=uintBitsToFloat(w[30]);if(isnan(cutoff)||cutoff<0.||cutoff>1.)return;
    CimIndexedMesh h;
    if(!cimIndexedReadHeader(Sampler0,ivec2(0),w[2],w[3],h)||h.end>15600u)return;
    uint mesh,index;
    if(!cimOpticalWord(Sampler0,ivec2(0),120u,5u,mesh)||
       !cimOpticalWord(Sampler0,ivec2(0),125u,5u,index)||mesh!=w[4]||index!=w[5])return;
    // A nearest-only ray cannot represent overlapping translucent surfaces.
    // Only one independently admitted primitive is eligible in this QA lane.
    if(w[32]==3u&&h.triangles!=1u)return;
    ivec3 cell=ivec3(w[11],w[12],w[13])-CameraBlockPos;
    vec3 sub=uintBitsToFloat(uvec3(w[14],w[15],w[16]));
    if(any(greaterThan(abs(cell),ivec3(32768)))||!cimGenericFinite3(sub)||
        any(lessThan(sub,vec3(0.)))||any(greaterThanEqual(sub,vec3(1.))))return;
    mat3 m=mat3(uintBitsToFloat(uvec3(w[17],w[18],w[19])),
        uintBitsToFloat(uvec3(w[20],w[21],w[22])),
        uintBitsToFloat(uvec3(w[23],w[24],w[25])));
    vec3 translation=uintBitsToFloat(uvec3(w[26],w[27],w[28]));
    if(!cimGenericFinite3(m[0])||!cimGenericFinite3(m[1])||
       !cimGenericFinite3(m[2])||!cimGenericFinite3(translation)||
       abs(determinant(m))<1.e-10)return;
    vec3 origin=vec3(cell)+sub+CameraOffset+translation;
    vec2 lo=vec2(1.e20),hi=vec2(-1.e20);bool near=false;
    for(int k=0;k<8;k++){
        vec3 p=origin+m*vec3((k&1)==0?h.lo.x:h.hi.x,
          (k&2)==0?h.lo.y:h.hi.y,(k&4)==0?h.lo.z:h.hi.z);
        vec4 v=ProjMat*ModelViewMat*vec4(p,1.);
        if(v.w<=.01){near=true;continue;}
        vec2 q=v.xy/v.w;lo=min(lo,q);hi=max(hi,q);
    }
    if(near){lo=vec2(-1.);hi=vec2(1.);}
    else if(hi.x< -1.||hi.y< -1.||lo.x>1.||lo.y>1.)return;
    else{lo=clamp(lo-vec2(.0001),-1.,1.);hi=clamp(hi+vec2(.0001),-1.,1.);}
    // Exact vertex-validated directory handoff: no repeated header/FNV per pixel.
    // All field widths independently bounded by CIJ1 header validation.
    gk0=uvec4(cimGenericPair(h.vertices,h.triangles),cimGenericPair(h.materials,h.vertexWords),
      cimGenericPair(h.vertexWidth,h.indexWidth),cimGenericPair(h.materialWidth,h.pixelWidth));
    gk1=uvec4(cimGenericPair(h.colorCount-1u,h.nodeCount),cimGenericPair(h.ordinalCount,h.dict),
      cimGenericPair(h.attrs,h.indices),cimGenericPair(h.triMats,h.matTable));
    gk2=uvec4(cimGenericPair(h.colors,h.pixels),cimGenericPair(h.nodes,h.ordinals),h.end,1u);
    gk3=uvec4(floatBitsToUint(h.lo),w[32]);gk4=uvec4(floatBitsToUint(h.hi),w[30]);
    gk5=uvec4(floatBitsToUint(origin),w[29]|(w[31]<<1u));
    gk6=uvec4(floatBitsToUint(m[0]),0u);gk7=uvec4(floatBitsToUint(m[1]),0u);
    gk8=uvec4(floatBitsToUint(m[2]),0u);
    gkNdc=mix(lo,hi,vec2(UV0.x,1.-UV0.y));gl_Position=vec4(gkNdc,0.,1.);
}
