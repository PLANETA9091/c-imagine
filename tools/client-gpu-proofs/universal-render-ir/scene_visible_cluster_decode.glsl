// Multi-instance original-source native scene page, ABI1. Requires
// scene_optical_decode.glsl and scene_extended_optical_decode.glsl.
// Header validation belongs once per visible tile/vertex, not per ray hit.
// All coordinates and primitive payloads remain original source data.
struct CimCluster {
    uint epoch;ivec3 cellOrigin;uvec3 dimensions;uint instanceCount;
    uint opticalWidth;uint opticalCount;uint geometryWidth;uint colorWidth;
    uint opticalDict;uint directory;uint geometryDict;uint quadIndices;
    uint materialRefs;uint materialTable;uint colorDict;uint pixelIndices;
    uint bvhWords;uint end;
};
struct CimClusterInstance {
    uint id;ivec3 sourcePosition;uint quadStart;uint quadCount;uint materialStart;uint materialCount;
    uint bvhStart;uint bvhCount;uint nativeState;uvec3 sourceHash;
};
bool cimClusterHeader(sampler2D raw,ivec2 origin,out CimCluster h){
    if(any(lessThan(origin,ivec2(0)))||any(greaterThan(origin+ivec2(128),textureSize(raw,0))))return false;
    uint w[25];uint fnv=0x811c9dc5u;
    for(uint i=0u;i<25u;i++){
      if(!cimOpticalWord(raw,origin,5u*i,5u,w[i]))return false;
      if(i<24u)fnv=(fnv^w[i])*0x01000193u;
    }
    if(w[0]!=0x43494d43u||w[1]!=1u||w[24]!=fnv||w[23]>16384u||w[23]<=w[22])return false;
    for(uint i=14u;i<23u;i++){if(w[i]<128u||w[i]>=w[i+1u])return false;}
    h=CimCluster(w[2],ivec3(int(w[3]),int(w[4]),int(w[5])),uvec3(w[6],w[7],w[8]),w[9],w[10],w[11],w[12],w[13],
      w[14],w[15],w[16],w[17],w[18],w[19],w[20],w[21],w[22],w[23]);
    if(any(equal(h.dimensions,uvec3(0)))||any(greaterThan(h.dimensions,uvec3(128))))return false;
    uint total=h.dimensions.x*h.dimensions.y*h.dimensions.z;
    if(h.opticalWidth<1u||h.opticalWidth>2u||h.geometryWidth<1u||h.geometryWidth>2u||h.colorWidth<1u||h.colorWidth>2u||
       h.opticalCount==0u||h.opticalCount>(h.directory-h.opticalDict)/12u||h.instanceCount==0u||h.instanceCount>(h.geometryDict-h.directory)/70u||
       total>(h.opticalDict-128u)/h.opticalWidth)return false;
    if((h.geometryDict-h.directory)!=70u*h.instanceCount||(h.quadIndices-h.geometryDict)%5u!=0u||
       (h.colorDict-h.materialTable)%30u!=0u||(h.pixelIndices-h.colorDict)%5u!=0u||(h.end-h.bvhWords)%5u!=0u)return false;
    return true;
}
bool cimClusterIndex(sampler2D raw,ivec2 origin,uint start,uint end,uint i,uint width,out uint v){
    if(width<1u||width>2u||start>end||i>=(end-start)/width)return false;
    return cimOpticalWord(raw,origin,start+i*width,width,v);
}
bool cimClusterCell(sampler2D raw,ivec2 origin,CimCluster h,ivec3 cell,out CimExtendedOptical c){
    // Calling scene admission bounds the chosen world coordinates to the native world.
    ivec3 p=cell-h.cellOrigin;
    if(any(lessThan(p,ivec3(0)))||any(greaterThanEqual(p,ivec3(h.dimensions))))return false;
    uint i=(uint(p.y)*h.dimensions.z+uint(p.z))*h.dimensions.x+uint(p.x),id;
    if(!cimClusterIndex(raw,origin,128u,h.opticalDict,i,h.opticalWidth,id)||id>=h.opticalCount)return false;
    uint off=h.opticalDict+12u*id,a,b,d;
    if(!cimOpticalWord(raw,origin,off,4u,a)||!cimOpticalWord(raw,origin,off+4u,3u,b)||!cimOpticalWord(raw,origin,off+7u,5u,d)||a>=0x2000000u||b>=65536u)return false;
    c.sourceStatePlusOne=a&0x1ffffu;c.sky=(a>>17u)&15u;c.block=(a>>21u)&15u;c.lightBlock=b&15u;c.emission=(b>>4u)&15u;c.flags=b>>8u;c.shadeBrightness=uintBitsToFloat(d);
    c.known=c.sourceStatePlusOne!=0u;
    if(!c.known)return a==0u&&b==0u&&d==0u;
    return c.sourceStatePlusOne<=77600u&&!isnan(c.shadeBrightness)&&!isinf(c.shadeBrightness);
}
bool cimClusterInstance(sampler2D raw,ivec2 origin,CimCluster h,uint i,out CimClusterInstance m){
    if(i>=h.instanceCount)return false;
    uint w[14];
    for(uint j=0u;j<14u;j++)if(!cimOpticalWord(raw,origin,h.directory+70u*i+5u*j,5u,w[j]))return false;
    m=CimClusterInstance(w[0],ivec3(int(w[1]),int(w[2]),int(w[3])),w[4],w[5],w[6],w[7],w[8],w[9],w[10],uvec3(w[11],w[12],w[13]));
    uint qcap=(h.materialRefs-h.quadIndices)/h.geometryWidth,mcap=h.materialTable-h.materialRefs,bcap=(h.end-h.bvhWords)/5u;
    if(m.quadCount==0u||m.quadStart>qcap||m.quadCount>(qcap-m.quadStart)/48u||
      m.materialCount==0u||m.materialStart>mcap||m.materialCount>mcap-m.materialStart||m.bvhStart>bcap||m.bvhCount>bcap-m.bvhStart)return false;
    return true;
}
bool cimClusterQuadWord(sampler2D raw,ivec2 origin,CimCluster h,CimClusterInstance m,uint q,uint field,out uint v){
    if(q>=m.quadCount||field>=48u)return false;
    uint id,i=m.quadStart+48u*q+field;
    if(!cimClusterIndex(raw,origin,h.quadIndices,h.materialRefs,i,h.geometryWidth,id)||id>=(h.quadIndices-h.geometryDict)/5u)return false;
    return cimOpticalWord(raw,origin,h.geometryDict+5u*id,5u,v);
}
bool cimClusterMaterialWord(sampler2D raw,ivec2 origin,CimCluster h,CimClusterInstance m,uint local,uint field,out uint v){
    if(local>=m.materialCount||field>=6u)return false;
    uint id;
    if(!cimClusterIndex(raw,origin,h.materialRefs,h.materialTable,m.materialStart+local,1u,id)||id>=(h.colorDict-h.materialTable)/30u)return false;
    return cimOpticalWord(raw,origin,h.materialTable+30u*id+5u*field,5u,v);
}
bool cimClusterMaterialTexel(sampler2D raw,ivec2 origin,CimCluster h,CimClusterInstance m,uint local,uvec2 uv,out uint rgba){
    uint w,hg,off;
    if(!cimClusterMaterialWord(raw,origin,h,m,local,1u,w)||!cimClusterMaterialWord(raw,origin,h,m,local,2u,hg)||!cimClusterMaterialWord(raw,origin,h,m,local,3u,off))return false;
    if(w==0u||hg==0u||w>16384u||hg>16384u||uv.x>=w||uv.y>=hg||off>16384u)return false;
    uint i=off+uv.y*w+uv.x,id;
    if(!cimClusterIndex(raw,origin,h.pixelIndices,h.bvhWords,i,h.colorWidth,id)||id>=(h.pixelIndices-h.colorDict)/5u)return false;
    return cimOpticalWord(raw,origin,h.colorDict+5u*id,5u,rgba);
}
bool cimClusterBVHWord(sampler2D raw,ivec2 origin,CimCluster h,CimClusterInstance m,uint field,out uint v){
    if(field>=m.bvhCount)return false;
    return cimOpticalWord(raw,origin,h.bvhWords+5u*(m.bvhStart+field),5u,v);
}
