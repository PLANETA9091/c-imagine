// Generic CFM2: exact native source state-pair rule execution and source
// native face union masks. All raw scalar/type columns are original source
// resource facts, while source current world cell identity comes from the
// raw optical pages. No selected original source world visibility payload.
// Generation/resource freshness must be certified by the outer scene binding.
bool cimNativeFaceMaskBitsV2(CimCluster h,uint base,uint len,uint row,uint words,uint bitOff,uint count,out uint v){
 v=0u;
 if(count==0u||count>24u||words==0u||words>1024u||bitOff>=words*24u||count>words*24u-bitOff)return false;
 uint ix=bitOff/24u,shift=bitOff%24u,a,b=0u;
 if(!cimCtxDagGet(h,base,len,row+1u+ix,a))return false;
 if(count>24u-shift){if(ix+1u>=words||!cimCtxDagGet(h,base,len,row+2u+ix,b))return false;}
 uint mask=(1u<<count)-1u;
 v=((a>>shift)|(shift==0u?0u:(b<<(24u-shift))))&mask;
 return true;
}
bool cimNativeFaceMaskSkipV2(CimCluster h,uint base,uint len,uint A,uint B,uint shapeWords,uint factWords,uint ruleOff,uint ruleCount,uint ruleSlot,uint direction,out bool skip){
 skip=false;
 if(ruleCount==0u||ruleCount>256u||ruleSlot>=ruleCount||direction>=6u||ruleOff>=len||ruleCount*7u>len-ruleOff)return false;
 uint off=ruleOff+ruleSlot*7u,n,rm,ternary,per,di,truth,nt;
 if(!cimCtxDagGet(h,base,len,off,n)||n>7u
 ||!cimCtxDagGet(h,base,len,off+1u,rm)||rm>=len||n>len-rm
 ||!cimCtxDagGet(h,base,len,off+2u,ternary)
 ||!cimCtxDagGet(h,base,len,off+3u,per)
 ||!cimCtxDagGet(h,base,len,off+4u,di)||di>=len||6u>len-di
 ||!cimCtxDagGet(h,base,len,off+5u,truth)||truth>=len
 ||!cimCtxDagGet(h,base,len,off+6u,nt)||nt==0u||nt>6u)return false;
 uint index=0u,weight=1u;
 for(uint i=0u;i<n;i++){
   uint map,v;
   if(!cimCtxDagGet(h,base,len,rm+i,map))return false;
   uint col=map>>1u,row=(map&1u)!=0u?B:A;
   if(col>=factWords*12u||!cimCtxDagGet(h,base,len,row+1u+shapeWords+col/12u,v))return false;
   uint trit=(v>>((col%12u)*2u))&3u;
   if(trit>2u)return false;
   index+=trit*weight;weight*=3u;
 }
 if(ternary!=weight||index>=ternary||per!=(ternary+11u)/12u||nt*per>len-truth)return false;
 uint table,v;
 if(!cimCtxDagGet(h,base,len,di+direction,table)||table>=nt
 ||!cimCtxDagGet(h,base,len,truth+table*per+index/12u,v))return false;
 uint outValue=(v>>((index%12u)*2u))&3u;
 if(outValue>1u)return false; // unknown/all-completion disagreement
 skip=outValue==1u;
 return true;
}
bool cimNativeFaceMaskVisibilityV2(CimCluster h,ivec3 cell,int sourceDirection,uint payloadBase,uint payloadWords,out bool visible){
 visible=false;
 if(sourceDirection<0||sourceDirection>=6)return false;
 uint magic,version,len,n,stride,dirOff,keysOff,rowOff,words,ruleOff,ruleCount,factWords;
 if(!cimCtxDagGet(h,payloadBase,payloadWords,0u,magic)||magic!=4408909u
 ||!cimCtxDagGet(h,payloadBase,payloadWords,1u,version)||version!=2u
 ||!cimCtxDagGet(h,payloadBase,payloadWords,2u,len)||len!=payloadWords
 ||!cimCtxDagGet(h,payloadBase,payloadWords,3u,n)||n==0u||n>4096u
 ||!cimCtxDagGet(h,payloadBase,payloadWords,4u,stride)
 ||!cimCtxDagGet(h,payloadBase,payloadWords,5u,dirOff)||dirOff>=len||18u>len-dirOff
 ||!cimCtxDagGet(h,payloadBase,payloadWords,6u,keysOff)||keysOff>=len||n>len-keysOff
 ||!cimCtxDagGet(h,payloadBase,payloadWords,7u,rowOff)||rowOff>=len
 ||!cimCtxDagGet(h,payloadBase,payloadWords,8u,words)||words==0u||words>1024u
 ||!cimCtxDagGet(h,payloadBase,payloadWords,9u,ruleOff)||ruleOff>=len
 ||!cimCtxDagGet(h,payloadBase,payloadWords,10u,ruleCount)||ruleCount==0u||ruleCount>256u
 ||!cimCtxDagGet(h,payloadBase,payloadWords,11u,factWords)||factWords==0u||factWords>32u
 ||stride!=words+1u+factWords||n*stride>len-rowOff||ruleCount*7u>len-ruleOff)return false;
 uint direction,bitOff,count;uint dir=dirOff+uint(sourceDirection)*3u;
 if(!cimCtxDagGet(h,payloadBase,payloadWords,dir,direction)||direction>=512u
 ||!cimCtxDagGet(h,payloadBase,payloadWords,dir+1u,bitOff)
 ||!cimCtxDagGet(h,payloadBase,payloadWords,dir+2u,count)||count==0u||count>4096u||bitOff>=words*24u||count>words*24u-bitOff)return false;
 uint dx=direction&3u,dy=(direction>>2u)&3u,dz=(direction>>4u)&3u,opp=(direction>>6u)&7u;
 if(dx>=3u||dy>=3u||dz>=3u||opp>=6u)return false;
 ivec3 of=ivec3(int(dx)-1,int(dy)-1,int(dz)-1);
 if(abs(of.x)+abs(of.y)+abs(of.z)!=1)return false;
 uint bitB,countB,oppWord;
 if(!cimCtxDagGet(h,payloadBase,payloadWords,dirOff+opp*3u,oppWord)||oppWord>=512u
 ||((oppWord>>6u)&7u)!=uint(sourceDirection)
 ||!cimCtxDagGet(h,payloadBase,payloadWords,dirOff+opp*3u+1u,bitB)
 ||!cimCtxDagGet(h,payloadBase,payloadWords,dirOff+opp*3u+2u,countB)||countB!=count||bitB>=words*24u||countB>words*24u-bitB)return false;
 if((oppWord&3u)+dx!=2u||((oppWord>>2u)&3u)+dy!=2u||((oppWord>>4u)&3u)+dz!=2u)return false;
 CimCtxVal a=cimCtxDagStateRow(h,payloadBase,payloadWords,keysOff,n,cell);
 CimCtxVal b=cimCtxDagStateRow(h,payloadBase,payloadWords,keysOff,n,cell+of);
 if(!a.known||!b.known||a.value<0||b.value<0||uint(a.value)>=n||uint(b.value)>=n)return false;
 uint A=rowOff+uint(a.value)*stride,B=rowOff+uint(b.value)*stride,af,bf;
 if(!cimCtxDagGet(h,payloadBase,payloadWords,A,af)||(af&2u)==0u||(af>>4u)>=ruleCount
 ||!cimCtxDagGet(h,payloadBase,payloadWords,B,bf)||(bf>>4u)>=ruleCount)return false;
 bool skip;
 if(!cimNativeFaceMaskSkipV2(h,payloadBase,payloadWords,A,B,words,factWords,ruleOff,ruleCount,af>>4u,uint(sourceDirection),skip))return false;
 if(skip){visible=false;return true;}
 if((bf&4u)==0u)return false;
 if((bf&8u)==0u){visible=true;return true;}
 if((af&1u)==0u||(bf&1u)==0u)return false;
 bool selfNonEmpty=false,onlyFirst=false;
 for(uint i=0u;i<count;i+=24u){
   uint nbits=min(24u,count-i),x,y;
   if(!cimNativeFaceMaskBitsV2(h,payloadBase,payloadWords,A,words,bitOff+i,nbits,x)
   ||!cimNativeFaceMaskBitsV2(h,payloadBase,payloadWords,B,words,bitB+i,nbits,y))return false;
   selfNonEmpty=selfNonEmpty||x!=0u;onlyFirst=onlyFirst||(x&~y)!=0u;
 }
 visible=!selfNonEmpty||onlyFirst;return true;
}
