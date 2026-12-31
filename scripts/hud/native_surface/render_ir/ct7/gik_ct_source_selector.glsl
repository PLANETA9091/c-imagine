// Generic immutable native original direct, flat multipart and ordered weighted source gate.
// Actual raw state and source-position-derived native seed supplied by vertex stage.
// No world-selected mesh/leaf is in the page.
uint cimGikCTNext32(inout uvec3 s){
 const uvec3 m=uvec3(58989u,57068u,5u);
 uint p=s.x*m.x+11u,q=s.x*m.y,r=s.y*m.x;
 uint b=(q&65535u)+(r&65535u)+(p>>16u);
 uint c=(s.x*m.z&65535u)+(s.y*m.y&65535u)+(s.z*m.x&65535u)+(q>>16u)+(r>>16u)+(b>>16u);
 s=uvec3(p&65535u,b&65535u,c&65535u);return (s.z<<16u)|s.y;
}
bool cimGikCTRead(sampler2D raw,ivec2 origin,uint base,uint len,uint off,uint width,out uint value){
 value=0u;return base<=16384u&&len<=16384u-base&&off<=len&&width<=len-off&&cimOpticalWord(raw,origin,base+off,width,value);
}
bool cimGikCTSourceCandidate(sampler2D raw,ivec2 origin,uint base,uint len,uint state,uint candidate,uint layer,uvec2 sourceSeed,out bool selected,out uint ordinal){
 selected=false;ordinal=0u;uint magic,abi,op,count,def,rawState,mask,total,res;
 if(len<19u||!cimGikCTRead(raw,origin,base,len,0u,4u,magic)||magic!=0x435247u||
 !cimGikCTRead(raw,origin,base,len,4u,1u,abi)||abi!=1u||
 !cimGikCTRead(raw,origin,base,len,5u,1u,op)||op<1u||op>3u||
 !cimGikCTRead(raw,origin,base,len,6u,1u,count)||count==0u||count>16u||len!=16u+count*3u||
 !cimGikCTRead(raw,origin,base,len,7u,1u,def)||def==0u||def>8u||(def&(def-1u))!=0u||
 !cimGikCTRead(raw,origin,base,len,8u,3u,rawState)||rawState!=state||
 !cimGikCTRead(raw,origin,base,len,11u,3u,mask)||(mask>>count)!=0u||
 !cimGikCTRead(raw,origin,base,len,14u,1u,total)||
 !cimGikCTRead(raw,origin,base,len,15u,1u,res)||res!=0u||
 candidate==0u||candidate>16u||layer==0u||layer>8u||(layer&(layer-1u))!=0u)return false;
 if(op==1u&&(count!=1u||mask!=0u||total!=0u))return false;
 if(op==2u&&total!=0u)return false;
 uint ticket=0u,weights=0u;bool picked=false;
 if(op==3u){
  if(mask!=0u||total==0u)return false;
  uvec3 rng=uvec3(sourceSeed.x&65535u,sourceSeed.x>>16u,sourceSeed.y&65535u)^uvec3(58989u,57068u,5u);
  uint ignored=cimGikCTNext32(rng),low=cimGikCTNext32(rng);
  ticket=low==0x80000000u?0u-(low%total):(((low&0x80000000u)!=0u?0u-low:low)%total);
 }
 uint order=0u,occ=0u;
 for(uint i=0u;i<count;i++){
  uint leaf,policy,weight;
  if(!cimGikCTRead(raw,origin,base,len,16u+3u*i,1u,leaf)||leaf==0u||leaf>16u||
  !cimGikCTRead(raw,origin,base,len,17u+3u*i,1u,policy)||policy>8u||
  !cimGikCTRead(raw,origin,base,len,18u+3u*i,1u,weight)||weight==0u)return false;
  if(policy==0u)policy=def;if((policy&(policy-1u))!=0u)return false;
  bool admitted=op==1u||(op==2u&&(mask&(1u<<i))!=0u);
  if(op==3u){if(weight>total||weights>total-weight)return false;weights+=weight;ticket-=weight;
    admitted=!picked&&(ticket&0x80000000u)!=0u;picked=picked||admitted;
  }else if(weight!=1u)return false;
  if(admitted&&(policy&layer)!=0u){if(leaf==candidate){selected=true;ordinal=order;occ++;}order++;}
 }
 // Source candidate bank must represent repeated ordered occurrences separately.
 return occ<=1u&&(op!=3u||(weights==total&&picked));
}
