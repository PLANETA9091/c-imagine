// Generic stable CID1 source-context interpreter (GLSL 330).
// Source-derived operations and immutable resource facts are map payload DATA;
// no per-mod shader code, no captured selected geometry/material result.
// Intended vertex/prepass evaluation, never forced into a per-ray fragment loop.
struct CimCtxVal { int value; bool known; };
// Adapters supplied once by resident raw cluster compiler.
CimCtxVal cimCtxReadState(CimCluster h, ivec3 absoluteSourceCell);
bool cimCtxDagReadSymbol(CimCluster h, uint absoluteSymbol, out uint word);

CimCtxVal cimCtxUnknown(){return CimCtxVal(0,false);}
bool cimCtxDagGet(CimCluster h,uint base,uint len,uint off,out uint v){
 v=0u;
 if(len==0u||len>16384u||base>=16384u||len>16384u-base||off>=len)return false;
 return cimCtxDagReadSymbol(h,base+off,v)&&v<16777216u;
}
CimCtxVal cimCtxDagStateRow(CimCluster h,uint base,uint len,uint stateOffset,uint stateCount,ivec3 cell){
 CimCtxVal state=cimCtxReadState(h,cell);
 if(!state.known||state.value<=0||stateCount==0u||stateCount>4096u||stateOffset>=len||stateCount>len-stateOffset)return cimCtxUnknown();
 uint lo=0u,hi=stateCount,key=uint(state.value),steps=0u;
 while(lo<hi&&steps<13u){
   ++steps;uint mid=(lo+hi)>>1u,v;
   if(!cimCtxDagGet(h,base,len,stateOffset+mid,v))return cimCtxUnknown();
   if(v<key)lo=mid+1u;else if(v>key)hi=mid;else return CimCtxVal(int(mid),true);
 }
 return cimCtxUnknown();
}
CimCtxVal cimCtxDagTable(CimCluster h,uint base,uint len,uint tableOffset,uint tableCount,uint stateCount,uint tableSlot,CimCtxVal row){
 if(!row.known||row.value<0||uint(row.value)>=stateCount||tableSlot>=tableCount)return cimCtxUnknown();
 uint off=tableOffset+tableSlot*stateCount+uint(row.value),v;
 if(!cimCtxDagGet(h,base,len,off,v)||(v&8388608u)==0u)return cimCtxUnknown();
 return CimCtxVal(int((v&8388607u)^4194304u)-4194304,true);
}
CimCtxVal cimCtxDagBinary(uint op,CimCtxVal a,CimCtxVal b){
 if(op==2u){if((a.known&&a.value==0)||(b.known&&b.value==0))return CimCtxVal(0,true);if(a.known&&b.known)return CimCtxVal((a.value!=0&&b.value!=0)?1:0,true);return cimCtxUnknown();}
 if(op==3u){if((a.known&&a.value!=0)||(b.known&&b.value!=0))return CimCtxVal(1,true);if(a.known&&b.known)return CimCtxVal(0,true);return cimCtxUnknown();}
 if(!a.known||!b.known)return cimCtxUnknown();
 switch(op){
 case 7u:return CimCtxVal(a.value==b.value?1:0,true);
 case 8u:return CimCtxVal(a.value<b.value?1:0,true);
 case 9u:return CimCtxVal(a.value<=b.value?1:0,true);
 case 10u:return CimCtxVal(int(uint(a.value)+uint(b.value)),true);
 case 11u:return CimCtxVal(int(uint(a.value)-uint(b.value)),true);
 case 12u:return CimCtxVal(int(uint(a.value)*uint(b.value)),true);
 case 13u:return CimCtxVal(a.value&b.value,true);
 case 14u:return CimCtxVal(a.value|b.value,true);
 case 15u:return CimCtxVal(a.value^b.value,true);
 }
 return cimCtxUnknown();
}
bool cimContextDagFaceIndex(CimCluster h,ivec3 cell,int sourceDirection,uint payloadBase,uint payloadWords,out uint sourceIndex){
 sourceIndex=0u;
 uint magic,version,wireWords,center,dirCount,stateCount,tableCount,ruleCount,dirOff,stateOff,tableOff,ruleOff,res0,res1;
 if(!cimCtxDagGet(h,payloadBase,payloadWords,0u,magic)||magic!=4409668u
 ||!cimCtxDagGet(h,payloadBase,payloadWords,1u,version)||(version!=1u&&version!=2u&&version!=3u)
 ||!cimCtxDagGet(h,payloadBase,payloadWords,2u,wireWords)||wireWords!=payloadWords
 ||!cimCtxDagGet(h,payloadBase,payloadWords,3u,center)
 ||!cimCtxDagGet(h,payloadBase,payloadWords,4u,dirCount)||dirCount==0u||dirCount>6u
 ||!cimCtxDagGet(h,payloadBase,payloadWords,5u,stateCount)||stateCount==0u||stateCount>4096u
 ||!cimCtxDagGet(h,payloadBase,payloadWords,6u,tableCount)||tableCount==0u||tableCount>256u
 ||!cimCtxDagGet(h,payloadBase,payloadWords,7u,ruleCount)||ruleCount==0u||ruleCount>256u
 ||!cimCtxDagGet(h,payloadBase,payloadWords,8u,dirOff)
 ||!cimCtxDagGet(h,payloadBase,payloadWords,9u,stateOff)
 ||!cimCtxDagGet(h,payloadBase,payloadWords,10u,tableOff)
 ||!cimCtxDagGet(h,payloadBase,payloadWords,11u,ruleOff)
 ||!cimCtxDagGet(h,payloadBase,payloadWords,12u,res0)
 ||!cimCtxDagGet(h,payloadBase,payloadWords,13u,res1))return false;
 if((version==1u&&(res0!=0u||res1!=0u))||((version==2u||version==3u)&&(res0>=payloadWords||res1!=8u+stateCount||res1>payloadWords-res0)))return false;
 // Every array physically within same source cohort payload.
 if(dirOff<14u||dirOff>=payloadWords||dirCount*6u>payloadWords-dirOff||stateOff>=payloadWords||stateCount>payloadWords-stateOff
 ||tableOff>=payloadWords||tableCount*stateCount>payloadWords-tableOff||ruleOff>=payloadWords||ruleCount*6u>payloadWords-ruleOff)return false;
 CimCtxVal centerFact=cimCtxReadState(h,cell);
 if(!centerFact.known||centerFact.value<=0||uint(centerFact.value)!=center||sourceDirection<0||sourceDirection>=6)return false;
 uint chosen=dirCount,coordinateCode=136u; // identity: 0 | 1<<3 | 2<<6
 for(uint d=0u;d<dirCount;d++){
   uint sourceFace;
   if(!cimCtxDagGet(h,payloadBase,payloadWords,dirOff+d*6u,sourceFace))return false;
   uint o=sourceFace,transformCode=136u;
   if(version==3u){o=sourceFace&7u;transformCode=sourceFace>>3u;if(transformCode>=512u)return false;}
   if(o>=6u)return false;
   // Validate signed axis permutation before executing any program.
   uvec3 axis=uvec3(transformCode&3u,(transformCode>>3u)&3u,(transformCode>>6u)&3u);
   if(any(greaterThan(axis,uvec3(2u)))||axis.x==axis.y||axis.x==axis.z||axis.y==axis.z)return false;
   if(o==uint(sourceDirection)){if(chosen!=dirCount)return false;chosen=d;coordinateCode=transformCode;}
 }
 if(chosen==dirCount)return false;
 ivec3 coordAxis=ivec3(int(coordinateCode&3u),int((coordinateCode>>3u)&3u),int((coordinateCode>>6u)&3u));
 ivec3 coordSign=ivec3((coordinateCode&4u)!=0u?-1:1,(coordinateCode&32u)!=0u?-1:1,(coordinateCode&256u)!=0u?-1:1);
 uint codeOff,n,rootOff,rootCount,rule;
 uint a0=dirOff+chosen*6u;
 if(!cimCtxDagGet(h,payloadBase,payloadWords,a0+1u,codeOff)
 ||!cimCtxDagGet(h,payloadBase,payloadWords,a0+2u,n)||n==0u||n>256u
 ||!cimCtxDagGet(h,payloadBase,payloadWords,a0+3u,rootOff)
 ||!cimCtxDagGet(h,payloadBase,payloadWords,a0+4u,rootCount)||rootCount==0u||rootCount>12u
 ||!cimCtxDagGet(h,payloadBase,payloadWords,a0+5u,rule)||rule>=ruleCount
 ||codeOff>=payloadWords||n>payloadWords-codeOff||rootOff>=payloadWords||rootCount>payloadWords-rootOff)return false;
 // Dynamic source program bounds, no source-method inlining or mod-specific
 // branch tree in this shader. Registers reused across one face invocation.
 CimCtxVal reg[256];
 for(uint pc=0u;pc<n;pc++){
    uint word;
    if(!cimCtxDagGet(h,payloadBase,payloadWords,codeOff+pc,word))return false;
    uint op=word&31u,ia=(word>>5u)&255u,ib=(word>>13u)&255u;
    CimCtxVal v=cimCtxUnknown();
    if(op==0u){
      uint q=word>>5u;if(q>=262144u)return false;
      ivec3 off=ivec3(int(q&63u)-32,int((q>>6u)&63u)-32,int((q>>12u)&63u)-32);
      ivec3 sourceOff=ivec3(off[coordAxis.x],off[coordAxis.y],off[coordAxis.z])*coordSign;
      v=cimCtxDagStateRow(h,payloadBase,payloadWords,stateOff,stateCount,cell+sourceOff);
    }else if(op==1u){
      if(ia>=pc||ib>=tableCount)return false;
      v=cimCtxDagTable(h,payloadBase,payloadWords,tableOff,tableCount,stateCount,ib,reg[ia]);
    }else if(op==5u){
      if(word!=5u)return false;
    }else if(op==6u){
      uint q=word>>5u;v=CimCtxVal(int(q^262144u)-262144,true);
    }else if(op==17u){
      uint q=word>>5u,axis=q&3u;if(axis>=3u||coordinateCode!=136u)return false;
      int delta=int(q>>2u)-65536;v=CimCtxVal(int(uint(cell[axis])+uint(delta)),true);
    }else if(op==4u||op==16u){
      if(ia>=pc||ib!=0u)return false;
      CimCtxVal a=reg[ia];
      if(a.known)v=CimCtxVal(op==4u?(a.value==0?1:0):int(0u-uint(a.value)),true);
    }else{
      if(!(op==2u||op==3u||(op>=7u&&op<=15u))||ia>=pc||ib>=pc)return false;
      v=cimCtxDagBinary(op,reg[ia],reg[ib]);
    }
    reg[pc]=v;
 }
 uint k=0u,m=0u;
 for(uint j=0u;j<rootCount;j++){
   uint regIdx;if(!cimCtxDagGet(h,payloadBase,payloadWords,rootOff+j,regIdx)||regIdx>=n)return false;
   CimCtxVal v=reg[regIdx];
   if(v.known){if(v.value!=0&&v.value!=1)return false;k|=1u<<j;if(v.value!=0)m|=1u<<j;}
 }
 uint bits,remap,valueCount,values,width,per;
 a0=ruleOff+rule*6u;
 if(!cimCtxDagGet(h,payloadBase,payloadWords,a0,bits)||bits==0u||bits>12u
 ||!cimCtxDagGet(h,payloadBase,payloadWords,a0+1u,remap)
 ||!cimCtxDagGet(h,payloadBase,payloadWords,a0+2u,valueCount)||valueCount!=(1u<<bits)
 ||!cimCtxDagGet(h,payloadBase,payloadWords,a0+3u,values)
 ||!cimCtxDagGet(h,payloadBase,payloadWords,a0+4u,width)||width==0u||width>12u
 ||!cimCtxDagGet(h,payloadBase,payloadWords,a0+5u,per)||per!=24u/width
 ||remap>=payloadWords||bits>payloadWords-remap||values>=payloadWords||(valueCount+per-1u)/per>payloadWords-values)return false;
 uint mask=0u;
 for(uint j=0u;j<bits;j++){
   uint field;if(!cimCtxDagGet(h,payloadBase,payloadWords,remap+j,field)||field>=rootCount)return false;
   if((k&(1u<<field))==0u)return false;
   if((m&(1u<<field))!=0u)mask|=1u<<j;
 }
 uint word;if(!cimCtxDagGet(h,payloadBase,payloadWords,values+mask/per,word))return false;
 sourceIndex=(word>>((mask%per)*width))&((1u<<width)-1u);
 return true;
}

// Generic source-certified full-center native caller visibility lane. Source
// original external hide and center skip predicates, native state occlusion
// shape-resource proof and source direction data are in CID2 payload.
// Unknown/dynamic/custom partial-center paths refuse, not force hidden/visible.
bool cimContextDagVisibleFace(CimCluster h,ivec3 cell,int sourceDirection,uint payloadBase,uint payloadWords,out bool visible,out uint sourceIndex){
 visible=false;sourceIndex=0u;
 uint magic,version,len,center,stateCount,stateOff,visOff,visLen,flags,centerMask,dirWord;
 if(sourceDirection<0||sourceDirection>=6
 ||!cimCtxDagGet(h,payloadBase,payloadWords,0u,magic)||magic!=4409668u
 ||!cimCtxDagGet(h,payloadBase,payloadWords,1u,version)||(version!=2u&&version!=3u)
 ||!cimCtxDagGet(h,payloadBase,payloadWords,2u,len)||len!=payloadWords
 ||!cimCtxDagGet(h,payloadBase,payloadWords,3u,center)
 ||!cimCtxDagGet(h,payloadBase,payloadWords,5u,stateCount)||stateCount==0u||stateCount>4096u
 ||!cimCtxDagGet(h,payloadBase,payloadWords,9u,stateOff)
 ||!cimCtxDagGet(h,payloadBase,payloadWords,12u,visOff)||visOff>=payloadWords
 ||!cimCtxDagGet(h,payloadBase,payloadWords,13u,visLen)||visLen!=8u+stateCount||visLen>payloadWords-visOff
 ||!cimCtxDagGet(h,payloadBase,payloadWords,visOff,flags)||flags!=1u
 ||!cimCtxDagGet(h,payloadBase,payloadWords,visOff+1u,centerMask)||centerMask!=63u
 ||!cimCtxDagGet(h,payloadBase,payloadWords,visOff+2u+uint(sourceDirection),dirWord))return false;
 CimCtxVal self=cimCtxReadState(h,cell);if(!self.known||self.value<=0||uint(self.value)!=center)return false;
 uint dx=dirWord&3u,dy=(dirWord>>2u)&3u,dz=(dirWord>>4u)&3u,opp=(dirWord>>6u)&7u;
 if(dx>=3u||dy>=3u||dz>=3u||opp>=6u||dirWord>=512u)return false;
 ivec3 off=ivec3(int(dx)-1,int(dy)-1,int(dz)-1);
 if(abs(off.x)+abs(off.y)+abs(off.z)!=1)return false;
 CimCtxVal row=cimCtxDagStateRow(h,payloadBase,payloadWords,stateOff,stateCount,cell+off);
 if(!row.known||row.value<0||uint(row.value)>=stateCount)return false;
 uint profile;if(!cimCtxDagGet(h,payloadBase,payloadWords,visOff+8u+uint(row.value),profile)
 ||(profile&1u)==0u||(profile&2u)==0u||profile>=1024u)return false;
 // Original native full-center face is visible when adjacent cannot occlude,
 // else native adjacent opposite full face must be absent. Unknown shape
 // profile cannot be silently assumed full or empty.
 if((profile&4u)!=0u){
   if((profile&8u)==0u)return false;
   if(((profile>>4u)&(1u<<opp))!=0u){visible=false;return true;}
 }
 visible=true;
 return cimContextDagFaceIndex(h,cell,sourceDirection,payloadBase,payloadWords,sourceIndex);
}
