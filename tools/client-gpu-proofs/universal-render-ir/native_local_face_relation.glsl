// Actual original native ONLY_FIRST static source face relation. Caller must
// separately qualify original current raw state shapes and source actual
// skipRendering/hideNeighborFace/canOcclude. No selected visibility uploaded.
bool cimFaceRelWord(sampler2D raw,ivec2 o,uint base,uint len,uint i,out uint v){if(base>=16384u||i>=len||len>(16384u-base)/4u)return false;return cimOpticalWord(raw,o,base+4u*i,4u,v)&&v<0x1000000u;}
bool cimFaceRelState(sampler2D raw,ivec2 o,uint base,uint len,uint stateStart,uint count,uint key,out uint slot){uint lo=0u,hi=count;for(int z=0;z<9&&lo<hi;z++){uint m=(lo+hi)>>1u,k;if(!cimFaceRelWord(raw,o,base,len,stateStart+m,k))return false;if(k<key)lo=m+1u;else hi=m;}uint k;if(lo!=hi||lo>=count||!cimFaceRelWord(raw,o,base,len,stateStart+lo,k)||k!=key)return false;slot=lo;return true;}
bool cimNativeSourceFaceOnlyFirst(sampler2D raw,ivec2 o,uint base,uint len,uint sourceCenter,uint sourceNeighbor,uint sourceDirection,out bool onlyFirst){
 uint h[7];for(uint i=0u;i<7u;i++)if(!cimFaceRelWord(raw,o,base,len,i,h[i]))return false;
 if(h[0]!=0x434652u||h[1]!=1u||h[2]!=len||h[3]==0u||h[3]>256u||h[6]!=13u||h[4]!=19u||h[5]!=19u+h[3]||h[5]+3u*h[3]>len||sourceDirection>=6u)return false;
 uint a,b,d;if(!cimFaceRelState(raw,o,base,len,h[4],h[3],sourceCenter,a)||!cimFaceRelState(raw,o,base,len,h[4],h[3],sourceNeighbor,b)||!cimFaceRelWord(raw,o,base,len,7u+sourceDirection,d)||d>=6u)return false;
 uint axis=d>>1u,sign=d&1u,x,y,n,at;
 if(!cimFaceRelWord(raw,o,base,len,h[5]+3u*a+axis,x)||!cimFaceRelWord(raw,o,base,len,h[5]+3u*b+axis,y)||x>=0x40000u||y>=0x40000u||!cimFaceRelWord(raw,o,base,len,h[6]+2u*axis,n)||!cimFaceRelWord(raw,o,base,len,h[6]+2u*axis+1u,at))return false;
 x=(x>>(9u*sign))&511u;y=(y>>(9u*(sign^1u)))&511u;if(n==0u||n>511u||x>=n||y>=n||at<h[5]+3u*h[3]||at>=len||((n*n+23u)/24u)>len-at)return false;
 uint q=x*n+y,v;if(!cimFaceRelWord(raw,o,base,len,at+q/24u,v))return false;onlyFirst=((v>>(q%24u))&1u)!=0u;return true;
}
