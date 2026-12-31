// CFM3 exact original native JVM face-relation table, local per-scene shape
// dictionary; immutable source state and actual live shape/resource/skip/hide
// qualification required externally. Reuses generic source pair rule VM from
// CFM2 (cimNativeFaceMaskSkipV2), not per-mod or per-pixel source logic.
bool cimNativeFaceRelationVisibilityV3(CimCluster h,ivec3 cell,int sourceDirection,uint payloadBase,uint payloadWords,out bool visible){
 visible=false;if(sourceDirection<0||sourceDirection>=6)return false;
 uint magic,version,len,n,stride,dirOff,keysOff,rowOff,shapeWords,ruleOff,ruleCount,factWords,axisOff,relOff,relWords;
 if(!cimCtxDagGet(h,payloadBase,payloadWords,0u,magic)||magic!=4408909u
 ||!cimCtxDagGet(h,payloadBase,payloadWords,1u,version)||version!=3u
 ||!cimCtxDagGet(h,payloadBase,payloadWords,2u,len)||len!=payloadWords
 ||!cimCtxDagGet(h,payloadBase,payloadWords,3u,n)||n==0u||n>4096u
 ||!cimCtxDagGet(h,payloadBase,payloadWords,4u,stride)
 ||!cimCtxDagGet(h,payloadBase,payloadWords,5u,dirOff)||dirOff>=len||18u>len-dirOff
 ||!cimCtxDagGet(h,payloadBase,payloadWords,6u,keysOff)||keysOff>=len||n>len-keysOff
 ||!cimCtxDagGet(h,payloadBase,payloadWords,7u,rowOff)||rowOff>=len
 ||!cimCtxDagGet(h,payloadBase,payloadWords,8u,shapeWords)||shapeWords!=3u
 ||!cimCtxDagGet(h,payloadBase,payloadWords,9u,ruleOff)||ruleOff>=len
 ||!cimCtxDagGet(h,payloadBase,payloadWords,10u,ruleCount)||ruleCount==0u||ruleCount>256u
 ||!cimCtxDagGet(h,payloadBase,payloadWords,11u,factWords)||factWords==0u||factWords>32u
 ||!cimCtxDagGet(h,payloadBase,payloadWords,12u,axisOff)||axisOff>=len||6u>len-axisOff
 ||!cimCtxDagGet(h,payloadBase,payloadWords,13u,relOff)||relOff>=len
 ||!cimCtxDagGet(h,payloadBase,payloadWords,14u,relWords)||relWords==0u||relWords!=len-relOff
 ||stride!=shapeWords+1u+factWords||n*stride>len-rowOff||ruleCount*7u>len-ruleOff)return false;
 uint direction,axis,empty;uint dir=dirOff+uint(sourceDirection)*3u;
 if(!cimCtxDagGet(h,payloadBase,payloadWords,dir,direction)||direction>=512u
 ||!cimCtxDagGet(h,payloadBase,payloadWords,dir+1u,axis)||axis>=3u
 ||!cimCtxDagGet(h,payloadBase,payloadWords,dir+2u,empty))return false;
 uint dx=direction&3u,dy=(direction>>2u)&3u,dz=(direction>>4u)&3u,opp=(direction>>6u)&7u;
 if(dx>=3u||dy>=3u||dz>=3u||opp>=6u)return false;
 ivec3 of=ivec3(int(dx)-1,int(dy)-1,int(dz)-1);
 if(abs(of.x)+abs(of.y)+abs(of.z)!=1||of[int(axis)]==0)return false;
 uint oppAxis,oppEmpty,oppWord;
 if(!cimCtxDagGet(h,payloadBase,payloadWords,dirOff+opp*3u,oppWord)||oppWord>=512u
 ||((oppWord>>6u)&7u)!=uint(sourceDirection)
 ||!cimCtxDagGet(h,payloadBase,payloadWords,dirOff+opp*3u+1u,oppAxis)||oppAxis!=axis
 ||!cimCtxDagGet(h,payloadBase,payloadWords,dirOff+opp*3u+2u,oppEmpty)||oppEmpty!=empty)return false;
 if((oppWord&3u)+dx!=2u||((oppWord>>2u)&3u)+dy!=2u||((oppWord>>4u)&3u)+dz!=2u)return false;
 CimCtxVal a=cimCtxDagStateRow(h,payloadBase,payloadWords,keysOff,n,cell);
 CimCtxVal b=cimCtxDagStateRow(h,payloadBase,payloadWords,keysOff,n,cell+of);
 if(!a.known||!b.known||a.value<0||b.value<0||uint(a.value)>=n||uint(b.value)>=n)return false;
 uint A=rowOff+uint(a.value)*stride,B=rowOff+uint(b.value)*stride,af,bf;
 if(!cimCtxDagGet(h,payloadBase,payloadWords,A,af)||(af&2u)==0u||(af>>4u)>=ruleCount
 ||!cimCtxDagGet(h,payloadBase,payloadWords,B,bf)||(bf>>4u)>=ruleCount)return false;
 bool skip;
 if(!cimNativeFaceMaskSkipV2(h,payloadBase,payloadWords,A,B,shapeWords,factWords,ruleOff,ruleCount,af>>4u,uint(sourceDirection),skip))return false;
 if(skip){visible=false;return true;}
 if((bf&4u)==0u)return false;
 if((bf&8u)==0u){visible=true;return true;}
 if((af&1u)==0u||(bf&1u)==0u)return false;
 uint nn,bitStart,wa,wb;
 if(!cimCtxDagGet(h,payloadBase,payloadWords,axisOff+axis*2u,nn)||nn==0u||nn>4096u||empty>=nn
 ||!cimCtxDagGet(h,payloadBase,payloadWords,axisOff+axis*2u+1u,bitStart)||bitStart>=relWords*24u||nn*nn>relWords*24u-bitStart
 ||!cimCtxDagGet(h,payloadBase,payloadWords,A+1u+uint(sourceDirection)/2u,wa)
 ||!cimCtxDagGet(h,payloadBase,payloadWords,B+1u+opp/2u,wb))return false;
 uint aa=(wa>>(12u*(uint(sourceDirection)&1u)))&4095u,bb=(wb>>(12u*(opp&1u)))&4095u;
 if(aa>=nn||bb>=nn)return false;if(aa==empty){visible=true;return true;}
 uint bit=bitStart+aa*nn+bb,v;
 if(!cimCtxDagGet(h,payloadBase,payloadWords,relOff+bit/24u,v))return false;
 visible=(v&(1u<<(bit%24u)))!=0u;return true;
}
