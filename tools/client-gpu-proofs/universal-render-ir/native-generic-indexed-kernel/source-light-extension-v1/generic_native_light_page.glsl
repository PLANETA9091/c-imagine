// GKL1 local raw source optical context. No source-selected corner colors,
// UV2, face mask or final palette is transported. Immutable pair relation
// is specialized against source center's native state, not scene contents.
// Only the exact original NeoForge terrain shader/callback contract.
struct CimGkl {
    uint count,dict,cell,meta,shade,env;
};
bool cimGklWord(uint at,uint digits,out uint w){
    return cimOpticalWord(Sampler0,ivec2(0),at,digits,w);
}
bool cimGklCell(CimGkl g,ivec3 cell,out uint state,out uint sky,out uint blockLight,out uint properties,out float shade){
    ivec3 p=cell+ivec3(2);
    if(any(lessThan(p,ivec3(0)))||any(greaterThanEqual(p,ivec3(5))))return false;
    uint at=uint((p.y*5+p.z)*5+p.x),index,raw;
    if(!cimGklWord(g.cell+at,1u,index)||index==0u||index>=g.count)return false;
    at=g.dict+12u*index;
    uint shadeBits;
    if(!cimGklWord(at,4u,raw)||!cimGklWord(at+4u,3u,properties)||
       !cimGklWord(at+7u,5u,shadeBits)||raw>=33554432u||properties>65535u)return false;
    state=raw&131071u;sky=(raw>>17u)&15u;blockLight=(raw>>21u)&15u;
    shade=uintBitsToFloat(shadeBits);
    return state>0u&&state<=77600u&&shade>=0.&&shade<=1.;
}
bool cimGklReadAt(CimGkl g,ivec3 cell,out uint state){
    uint a,b,c;float s;return cimGklCell(g,cell,state,a,b,c,s);
}
bool cimGklQuadFlags(uint meta,uint triangle,out uint bits){
    return cimGklWord(meta+(triangle/2u)*15u+5u,5u,bits)&&bits<512u&&
       ((bits>>4u)&7u)<=6u&&((bits&4u)==0u||(bits&256u)==0u);
}
bool cimGklTriangleVisible(uint meta,uint mask,uint triangle){
    if(meta==0u)return true;
    uint bits;if(!cimGklQuadFlags(meta,triangle,bits))return false;
    uint bucket=(bits>>4u)&7u;
    return bucket==6u||(mask&(1u<<bucket))!=0u;
}
