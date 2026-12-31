// Original common native CT traversal. Input is raw neighbor relation result
// plus validity bits, not a selected source tile. Original behavior-specific
// raw pair predicates produce these eight inputs in source traversal order.
const ivec2 CIM_CT_OFFSETS[8]=ivec2[8](ivec2(0,1),ivec2(0,-1),ivec2(-1,0),ivec2(1,0),ivec2(-1,1),ivec2(1,1),ivec2(-1,-1),ivec2(1,-1));
const uint CIM_CT_DIAGONAL_REQ[4]=uint[4](5u,9u,6u,10u);
ivec3 cimNativeCTDir(uint d){if(d==0u)return ivec3(0,-1,0);if(d==1u)return ivec3(0,1,0);if(d==2u)return ivec3(0,0,-1);if(d==3u)return ivec3(0,0,1);if(d==4u)return ivec3(-1,0,0);return ivec3(1,0,0);}
bool cimNativeCTNeighborOffset(uint face,uint rawRight,uint rawUp,bool mirrorH,bool mirrorV,uint ordinal,out ivec3 offset){
 offset=ivec3(0);if(face>5u||rawRight>5u||rawUp>5u||ordinal>7u)return false;
 ivec3 f=cimNativeCTDir(face),r=cimNativeCTDir(rawRight),u=cimNativeCTDir(rawUp);
 if(dot(vec3(f),vec3(r))!=0.||dot(vec3(f),vec3(u))!=0.||dot(vec3(r),vec3(u))!=0.)return false;
 if((face&1u)!=0u)r=-r;if(face==0u){r=-r;u=-u;}
 ivec2 a=CIM_CT_OFFSETS[int(ordinal)];offset=r*a.x*(mirrorH?-1:1)+u*a.y*(mirrorV?-1:1);return true;
}
bool cimNativeCTContextMask(uint requirement,uint known,uint connections,out uint mask){
 mask=0u;if(requirement>255u||known>255u||connections>255u)return false;
 uint cardinal=requirement&15u;if((known&cardinal)!=cardinal)return false;mask=connections&cardinal;
 for(uint i=0u;i<4u;i++){uint outBit=1u<<(i+4u),gate=CIM_CT_DIAGONAL_REQ[int(i)];if((requirement&outBit)!=0u&&(mask&gate)==gate){if((known&outBit)==0u)return false;mask|=connections&outBit;}}
 return true;
}
