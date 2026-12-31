// Same actual native map page referenced by multiple actual ItemFrames.
// Native map quad corner position/UV reconstructs the physical carrier cell;
// no server-fed per-part matrix or duplicated raw animation state.
bool cimGikForestSelect(uint foot[40],inout CimIndexedMesh h,out uint selectedPart,out uvec4 tree){
    selectedPart=0xffffffffu;tree=uvec4(0u);
    uint dir[9];for(uint i=0u;i<9u;i++)if(!cimOpticalWord(Sampler0,ivec2(0),h.end+5u*i,5u,dir[i]))return false;
    if(dir[0]!=0x43494744u||dir[1]!=1u||dir[2]==0u||dir[2]>8u||dir[3]!=h.nodeCount||dir[4]!=h.ordinalCount||dir[5]!=foot[4]||dir[6]!=foot[3]||
       dir[7]!=h.end+45u+75u*dir[2]||dir[7]>10000u)return false;
    uint carrier[10],ch=0x811c9dc5u;
    for(uint i=0u;i<10u;i++){if(!cimOpticalWord(Sampler0,ivec2(0),15000u+5u*i,5u,carrier[i]))return false;ch=(ch^carrier[i])*0x01000193u;}
    if(carrier[0]!=0x43494750u||carrier[1]!=1u||carrier[2]!=dir[2]||carrier[3]!=foot[4]||carrier[4]!=foot[36]||carrier[9]!=15055u+15u*dir[2]||carrier[9]>15600u)return false;
    for(uint i=0u;i<4u;i++){uint v;if(!cimOpticalWord(Sampler0,ivec2(0),10100u+5u*i,5u,v)||v!=carrier[5u+i])return false;}
    vec3 anchor=Position-CameraOffset-vec3(UV0.x-.5,.5-UV0.y,0.);
    if(any(isnan(anchor))||any(isinf(anchor))||any(greaterThan(abs(anchor),vec3(32768.))))return false;
    ivec3 cell=ivec3(floor(anchor))+CameraBlockPos;uint matches=0u;
    for(uint row=0u;row<dir[2];row++){
      uvec3 pos;for(uint k=0u;k<3u;k++){uint v;if(!cimOpticalWord(Sampler0,ivec2(0),15050u+15u*row+5u*k,5u,v))return false;pos[int(k)]=v;ch=(ch^v)*0x01000193u;}
      if(all(equal(ivec3(pos),cell))){selectedPart=row;matches++;}
    }
    uint want;if(!cimOpticalWord(Sampler0,ivec2(0),carrier[9]-5u,5u,want)||ch!=want||matches!=1u)return false;
    uint hash=0x811c9dc5u;for(uint i=0u;i<8u;i++)hash=(hash^dir[i])*0x01000193u;
    uint nextNode=0u,nextOrd=0u;
    for(uint row=0u;row<dir[2];row++){
      uint d[15];for(uint k=0u;k<15u;k++){if(!cimOpticalWord(Sampler0,ivec2(0),h.end+45u+75u*row+5u*k,5u,d[k]))return false;hash=(hash^d[k])*0x01000193u;}
      if(d[0]!=row||d[1]!=nextNode||d[2]==0u||d[1]>=h.nodeCount||d[2]>h.nodeCount-d[1]||d[3]>=h.triangles||d[4]==0u||d[4]>h.triangles-d[3]||
         d[5]>=h.vertices||d[6]==0u||d[6]>h.vertices-d[5]||d[7]!=nextOrd||d[8]==0u||d[7]>=h.ordinalCount||d[8]>h.ordinalCount-d[7]||d[8]!=d[4])return false;
      nextNode+=d[2];nextOrd+=d[8];
      vec3 lo=uintBitsToFloat(uvec3(d[9],d[10],d[11])),hi=uintBitsToFloat(uvec3(d[12],d[13],d[14]));
      if(any(isnan(lo))||any(isnan(hi))||any(isinf(lo))||any(isinf(hi))||any(greaterThan(lo,hi)))return false;
      if(row==selectedPart){tree=uvec4(d[1],d[2],d[7],d[8]);h.lo=lo;h.hi=hi;}
    }
    return hash==dir[8]&&nextNode==h.nodeCount&&nextOrd==h.ordinalCount&&tree.y>0u&&tree.w>0u;
}
