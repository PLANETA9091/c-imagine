// Generic CFM1 source-native static shape resource visibility.
// Requires shared CimCtxVal, cimCtxReadState, cimCtxDagGet and
// cimCtxDagStateRow from context_dag_runtime_v2.glsl.
// Exact source-default skip/external-hide and source-native face shape
// certificates are resource payload facts, never inferred from cube size.
// No arbitrary override claim: unresolved returns false.
bool cimNativeFaceMaskBits(CimCluster h,uint base,uint len,uint row,uint words,uint bitOff,uint count,out uint v){
 v=0u;
 if(count==0u||count>24u||words==0u||words>1024u||bitOff>=words*24u||count>words*24u-bitOff)return false;
 uint ix=bitOff/24u,shift=bitOff%24u,a,b=0u;
 if(!cimCtxDagGet(h,base,len,row+1u+ix,a))return false;
 if(count>24u-shift){if(ix+1u>=words||!cimCtxDagGet(h,base,len,row+2u+ix,b))return false;}
 uint mask=(1u<<count)-1u;
 v=((a>>shift)|(shift==0u?0u:(b<<(24u-shift))))&mask;
 return true;
}
bool cimNativeFaceMaskVisibility(CimCluster h,ivec3 cell,int sourceDirection,uint payloadBase,uint payloadWords,out bool visible){
 visible=false;
 if(sourceDirection<0||sourceDirection>=6)return false;
 uint magic,version,len,n,stride,dirOff,keysOff,rowOff,words,res;
 if(!cimCtxDagGet(h,payloadBase,payloadWords,0u,magic)||magic!=4408909u
 ||!cimCtxDagGet(h,payloadBase,payloadWords,1u,version)||version!=1u
 ||!cimCtxDagGet(h,payloadBase,payloadWords,2u,len)||len!=payloadWords
 ||!cimCtxDagGet(h,payloadBase,payloadWords,3u,n)||n==0u||n>4096u
 ||!cimCtxDagGet(h,payloadBase,payloadWords,4u,stride)
 ||!cimCtxDagGet(h,payloadBase,payloadWords,5u,dirOff)||dirOff>=len||18u>len-dirOff
 ||!cimCtxDagGet(h,payloadBase,payloadWords,6u,keysOff)||keysOff>=len||n>len-keysOff
 ||!cimCtxDagGet(h,payloadBase,payloadWords,7u,rowOff)||rowOff>=len
 ||!cimCtxDagGet(h,payloadBase,payloadWords,8u,words)||words==0u||words>1024u||stride!=words+1u||n*stride>len-rowOff)return false;
 for(uint i=9u;i<12u;i++)if(!cimCtxDagGet(h,payloadBase,payloadWords,i,res)||res!=0u)return false;
 uint direction,bitOff,count;uint dir=dirOff+uint(sourceDirection)*3u;
 if(!cimCtxDagGet(h,payloadBase,payloadWords,dir,direction)||direction>=512u
 ||!cimCtxDagGet(h,payloadBase,payloadWords,dir+1u,bitOff)
 ||!cimCtxDagGet(h,payloadBase,payloadWords,dir+2u,count)||count==0u||count>4096u||bitOff>=words*24u||count>words*24u-bitOff)return false;
 uint dx=direction&3u,dy=(direction>>2u)&3u,dz=(direction>>4u)&3u,opp=(direction>>6u)&7u;
 if(dx>=3u||dy>=3u||dz>=3u||opp>=6u)return false;
 ivec3 off=ivec3(int(dx)-1,int(dy)-1,int(dz)-1);
 if(abs(off.x)+abs(off.y)+abs(off.z)!=1)return false;
 uint bitB,countB;
 if(!cimCtxDagGet(h,payloadBase,payloadWords,dirOff+opp*3u+1u,bitB)
 ||!cimCtxDagGet(h,payloadBase,payloadWords,dirOff+opp*3u+2u,countB)||countB!=count||bitB>=words*24u||countB>words*24u-bitB)return false;
 CimCtxVal a=cimCtxDagStateRow(h,payloadBase,payloadWords,keysOff,n,cell);
 CimCtxVal b=cimCtxDagStateRow(h,payloadBase,payloadWords,keysOff,n,cell+off);
 if(!a.known||!b.known||a.value<0||b.value<0||uint(a.value)>=n||uint(b.value)>=n)return false;
 uint A=rowOff+uint(a.value)*stride,B=rowOff+uint(b.value)*stride,af,bf;
 if(!cimCtxDagGet(h,payloadBase,payloadWords,A,af)||af>=16u||(af&3u)!=3u
 ||!cimCtxDagGet(h,payloadBase,payloadWords,B,bf)||bf>=16u||(bf&4u)==0u)return false;
 if((bf&8u)==0u){visible=true;return true;}
 if((bf&1u)==0u)return false;
 bool selfNonEmpty=false,onlyFirst=false;
 // Native source ONLY_FIRST(A,B): any source union-cell in A not B.
 // Source native empty center face is visible even adjacent opaque.
 for(uint i=0u;i<count;i+=24u){
   uint nbits=min(24u,count-i),x,y;
   if(!cimNativeFaceMaskBits(h,payloadBase,payloadWords,A,words,bitOff+i,nbits,x)
   ||!cimNativeFaceMaskBits(h,payloadBase,payloadWords,B,words,bitB+i,nbits,y))return false;
   selfNonEmpty=selfNonEmpty||x!=0u;onlyFirst=onlyFirst||(x&~y)!=0u;
 }
 visible=!selfNonEmpty||onlyFirst;return true;
}
