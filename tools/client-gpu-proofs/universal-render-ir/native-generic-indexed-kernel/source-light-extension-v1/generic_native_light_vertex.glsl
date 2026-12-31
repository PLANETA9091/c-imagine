bool cimGklSourcePair(uint rel,uint n,uint state,uint face,out bool visible){
    uint lo=0u,hi=n;
    // Sorted immutable relation rows. Dynamic finite bound; unknown fails closed.
    while(lo<hi){
        uint mid=(lo+hi)>>1u,k;
        if(!cimGklWord(rel+mid*10u,5u,k))return false;
        if(k<state)lo=mid+1u;else hi=mid;
    }
    uint k,bits;
    if(lo>=n||!cimGklWord(rel+lo*10u,5u,k)||k!=state||
       !cimGklWord(rel+lo*10u+5u,5u,bits)||bits>=4096u||
       (bits&(1u<<(6u+face)))==0u)return false;
    visible=(bits&(1u<<face))!=0u;return true;
}
bool cimGklBind(uint source[40],CimIndexedMesh mesh,out CimGkl g,out uint mask){
    uint start=source[38],w[16],hash=0x811c9dc5u;
    if(start<mesh.end||start>15520u)return false;
    for(uint i=0u;i<16u;i++){
        if(!cimGklWord(start+5u*i,5u,w[i]))return false;
        if(i<15u)hash=(hash^w[i])*0x01000193u;
    }
    if(w[0]!=0x4349474cu||w[1]!=1u||w[2]!=source[2]||w[3]!=source[6]||
       w[4]!=source[37]||w[5]!=source[4]||w[6]<1u||w[6]>64u||w[6]*2u!=mesh.triangles||
       w[7]<2u||w[7]>192u||w[8]!=start+80u||w[9]!=w[8]+12u*w[7]||
       w[10]!=w[9]+125u||w[11]!=w[10]+15u*w[6]||w[12]!=w[11]+35u||
       w[13]>15600u||w[12]>w[13]||w[13]-w[12]<90u||w[14]!=3u||w[15]!=hash)return false;
    g=CimGkl(w[7],w[8],w[9],w[10],w[11],w[12]);mask=0u;
    uint center;if(!cimGklReadAt(g,ivec3(0),center)||center!=source[36])return false;
    uint used=0u;
    for(uint q=0u;q<w[6];q++){
        uint face,bits,tint;
        if(!cimGklWord(g.meta+q*15u,5u,face)||face>5u||
           !cimGklQuadFlags(g.meta,2u*q,bits)||
           !cimGklWord(g.meta+q*15u+10u,5u,tint)||tint!=0xffffffu)return false;
        uint bucket=(bits>>4u)&7u;
        if(bucket<6u)used|=1u<<bucket;
    }
    uint rel=g.env+85u,n;
    if(!cimGklWord(rel,5u,n)||n>192u||w[13]!=rel+5u+10u*n)return false;
    const ivec3 dirs[6]=ivec3[6](ivec3(0,-1,0),ivec3(0,1,0),ivec3(0,0,-1),ivec3(0,0,1),ivec3(-1,0,0),ivec3(1,0,0));
    for(uint face=0u;face<6u;face++){
        if((used&(1u<<face))==0u)continue;
        uint s;bool visible;
        if(!cimGklReadAt(g,dirs[face],s)||!cimGklSourcePair(rel+5u,n,s,face,visible))return false;
        if(visible)mask|=1u<<face;
    }
    return true;
}
