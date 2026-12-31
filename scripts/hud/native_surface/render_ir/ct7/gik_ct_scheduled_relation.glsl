// Data-driven native original CT rule operation kernel.
// Immutable relation rows describe all raw state pairs in the registry palette,
// not the actual world-selected neighbor or face output. Only client reads halo.
struct CimCtl {
 uint rawBase,rawWords,count,matOff,mats,beOff,bes,halo,relation,rowBase,rowCount,typeBase,end,mode,blockerMask,faceCount;
 ivec3 cellOrigin;
};
struct CimCtlFact {uint index,row,state,blockType,flags,outline,copycat,custom,roofPhysical;};
struct CimCtlBE {uint kind,flags;ivec3 offset;};
bool cimCtlWord(sampler2D t,ivec2 o,uint base,uint end,uint off,uint w,out uint v){
 v=0u;return base<=end&&off<=end-base&&w<=end-base-off&&cimOpticalWord(t,o,base+off,w,v);
}
bool cimCtlOpen(sampler2D t,ivec2 o,uint facts,uint factSymbols,uint halo,uint relation,uint end,ivec3 center,uint expected,out CimCtl p){
 p=CimCtl(facts,factSymbols,0u,0u,0u,0u,0u,halo,relation,0u,0u,0u,end,0u,0u,0u,center-ivec3(2));
 uint h[8],r[12];if(factSymbols<40u||facts+factSymbols!=halo||halo+125u>relation||relation>end||end>15600u)return false;
 for(uint i=0u;i<8u;i++)if(!cimCtlWord(t,o,facts,halo,5u*i,5u,h[i]))return false;
 if(h[0]!=0x434643u||h[1]!=1u||h[2]==0u||h[2]>=191u||h[5]!=40u+12u*h[2]||h[6]!=h[5]+4u*h[3]||h[7]!=h[6]+18u*h[4]||h[7]!=factSymbols)return false;
 for(uint i=0u;i<12u;i++)if(!cimCtlWord(t,o,relation,end,4u*i,4u,r[i]))return false;
 if(r[0]!=0x434c54u||r[1]!=1u||r[2]!=expected||r[3]==0u||r[3]>13u||r[4]!=h[2]||r[5]==0u||r[5]>=192u||r[6]!=48u||r[7]!=48u+r[4]||r[8]!=r[7]+73u*r[5]||r[9]!=end-relation||r[8]+40u>r[9]||r[10]>63u||r[11]==0u||r[11]>6u)return false;
 p.count=h[2];p.matOff=h[5];p.mats=h[3];p.beOff=h[6];p.bes=h[4];p.rowBase=relation+r[7];p.rowCount=r[5];p.typeBase=relation+r[8];p.mode=r[3];p.blockerMask=r[10];p.faceCount=r[11];return true;
}
bool cimCtlFactIndex(sampler2D t,ivec2 o,CimCtl p,uint i,out CimCtlFact f){
 f=CimCtlFact(0u,0u,0u,0u,0u,0u,0u,0u,0u);if(i>=p.count)return false;
 uint w[3];for(uint k=0u;k<3u;k++)if(!cimCtlWord(t,o,p.rawBase,p.halo,40u+12u*i+5u*k,k==2u?2u:5u,w[k]))return false;
 uint state=w[0]&131071u,block=w[1]&65535u,row=w[2]&255u;if(state==0u||block==0u||row>=p.rowCount||w[2]>>8u>15u)return false;
 f=CimCtlFact(i,p.rowBase+73u*row,state,block,(w[0]>>17u)&3u,(w[0]>>19u)&63u,(w[0]>>25u)&63u,w[1]>>16u,w[2]>>8u);return true;
}
bool cimCtlAt(sampler2D t,ivec2 o,CimCtl p,ivec3 cell,out CimCtlFact f){
 f=CimCtlFact(0u,0u,0u,0u,0u,0u,0u,0u,0u);ivec3 q=cell-p.cellOrigin;uint i;
 if(any(lessThan(q,ivec3(0)))||any(greaterThan(q,ivec3(4)))||
 !cimOpticalWord(t,o,p.halo+uint(q.x+5*q.z+25*q.y),1u,i)||i==191u)return false;
 return cimCtlFactIndex(t,o,p,i,f);
}
ivec3 cimCtlDir(uint d){if(d==0u)return ivec3(0,-1,0);if(d==1u)return ivec3(0,1,0);if(d==2u)return ivec3(0,0,-1);if(d==3u)return ivec3(0,0,1);if(d==4u)return ivec3(-1,0,0);return ivec3(1,0,0);}
uint cimCtlKey(CimCtl p,ivec3 cell){ivec3 v=cell-p.cellOrigin+ivec3(32);if(any(lessThan(v,ivec3(0)))||any(greaterThan(v,ivec3(63))))return 0xffffffffu;return (uint(v.x)<<12u)|(uint(v.y)<<6u)|uint(v.z);}
bool cimCtlAppearanceGate(ivec3 pos,CimCtlFact a,ivec3 otherPos,CimCtlFact other,uint face,out bool material){
 material=false;if((a.flags&1u)!=0u)return true;
 uint mode=a.copycat&3u,af=(a.copycat>>2u)&7u,bf=(other.copycat>>2u)&7u,ah=(a.copycat>>5u)&1u,bh=(other.copycat>>5u)&1u;
 if(mode==0u||mode>2u||af>5u||face>5u)return false;
 bool same=a.blockType==other.blockType,ignore=true;ivec3 delta=pos-otherPos;
 if(mode==1u&&!same)ignore=true;
 else if(mode==2u&&!same)ignore=af!=(face^1u);
 else{if(bf>5u)return false;int ax=af<2u?1:af<4u?2:0;int x=delta[ax],sign0=(af&1u)!=0u?1:-1;bool opposed=af==(bf^1u);
  ignore=mode==1u?(ah!=bh?delta.y==0:opposed&&(x==0||x==sign0)):opposed&&x!=sign0;
 }material=!ignore;return true;
}
bool cimCtlMaterialIndex(sampler2D t,ivec2 o,CimCtl p,ivec3 pos,out uint index){
 index=0u;uint key=cimCtlKey(p,pos);
 for(uint j=0u;j<p.mats;j++){uint v;if(!cimCtlWord(t,o,p.rawBase,p.halo,p.matOff+4u*j,4u,v))return false;if(v/192u==key){index=v%192u;return index<p.count;}}
 return false;
}
bool cimCtlBE(sampler2D t,ivec2 o,CimCtl p,ivec3 pos,uint index,out CimCtlBE b){
 b=CimCtlBE(0u,0u,ivec3(0));uint key=cimCtlKey(p,pos);
 for(uint j=0u;j<p.bes;j++){uint at=p.beOff+18u*j,k;if(!cimCtlWord(t,o,p.rawBase,p.halo,at,4u,k))return false;if(k/192u!=key)continue;
  if(k%192u!=index)return false;uint w[4];for(uint i=0u;i<4u;i++)if(!cimCtlWord(t,o,p.rawBase,p.halo,at+(i==0u?4u:6u+4u*(i-1u)),i==0u?2u:4u,w[i]))return false;
  if(w[0]>1023u)return false;b=CimCtlBE(w[0]>>8u,w[0]&255u,ivec3(w[1],w[2],w[3])-ivec3(0x800000));return true;
 }return false;
}
// Generic pair scheduler. One actual compact fact load site, one material
// reference site, one raw row-symbol read site. All original source action
// families are data; world-dependent continuations only schedule raw queries.
bool cimCtlPair(sampler2D t,ivec2 o,CimCtl p,ivec3 center,CimCtlFact a,ivec3 pos,uint face,uint ordinal,uint sh,uint sv,out bool connected){
 connected=false;
 uint phase=0u,op=0u,roofTry=0u,matIndex=0u,rowValue=0u,rowAddr=0u,rowWidth=1u;
 bool fetch=true,directIndex=false,readRow=false,readMaterial=false,readBE=false,material=false;
 ivec3 requested=pos,materialPos=pos,bePos=center,frontPos=pos+cimCtlDir(face),centerFront=center+cimCtlDir(face),roofBase=pos;
 uint beIndex=a.index;CimCtlFact b,appearance,front,other,q;CimCtlBE ba,bb,beValue;
 // Dynamic bound prevents native shader compiler expanding every source family.
 uint limit=12u+p.faceCount*4u;
 for(uint tick=0u;tick<limit;tick++){
  if(fetch){
   uint i=matIndex;
   if(!directIndex){ivec3 c=requested-p.cellOrigin;if(any(lessThan(c,ivec3(0)))||any(greaterThan(c,ivec3(4)))||!cimOpticalWord(t,o,p.halo+uint(c.x+5*c.z+25*c.y),1u,i)||i==191u)return false;}
   if(!cimCtlFactIndex(t,o,p,i,q))return false;fetch=false;
  }
  if(readRow){if(!cimOpticalWord(t,o,rowAddr,rowWidth,rowValue))return false;readRow=false;}
  if(readMaterial){if(!cimCtlMaterialIndex(t,o,p,materialPos,matIndex))return false;readMaterial=false;directIndex=true;fetch=true;continue;}
  if(readBE){if(!cimCtlBE(t,o,p,bePos,beIndex,beValue))return false;readBE=false;}
  if(phase==0u){
   b=q;if(!cimCtlAppearanceGate(pos,b,center,a,face,material))return false;
   if(material){materialPos=pos;readMaterial=true;phase=1u;continue;}appearance=b;phase=2u;
  }else if(phase==1u){appearance=q;phase=2u;}
  if(phase==2u){uint idx=2u*(face*8u+ordinal)+uint((b.copycat&3u)!=0u);rowAddr=appearance.row+2u*(idx/3u);rowWidth=2u;readRow=true;phase=3u;continue;}
  if(phase==3u){
   uint idx=2u*(face*8u+ordinal)+uint((b.copycat&3u)!=0u);op=(rowValue>>((2u-idx%3u)*4u))&15u;
   if(op<3u){connected=op==2u;return op!=0u;}
   if(op<12u){
    if((p.blockerMask&(1u<<face))==0u){uint v=(op-3u)%3u;connected=v==2u;return v!=0u;}
    requested=frontPos;directIndex=false;fetch=true;phase=4u;continue;
   }
   if(op==12u){roofTry=0u;roofBase=pos;if((a.roofPhysical&3u)==1u){rowAddr=appearance.row+70u;rowWidth=1u;readRow=true;phase=9u;continue;}requested=roofBase+ivec3(0,1,0);directIndex=false;fetch=true;phase=8u;continue;}
   if(op==13u){requested=frontPos;directIndex=false;fetch=true;phase=12u;continue;}
   if(op==15u&&pos.y!=center.y)return true;
   bePos=center;beIndex=a.index;readBE=true;phase=14u;continue;
  }
  if(phase==4u){
   front=q;if((front.flags&2u)==0u)return false;
   if((front.outline&(1u<<(face^1u)))==0u){uint v=(op-3u)%3u;connected=v==2u;return v!=0u;}
   requested=centerFront;directIndex=false;fetch=true;phase=5u;continue;
  }
  if(phase==5u){
   other=q;if(!cimCtlAppearanceGate(frontPos,front,centerFront,other,face^1u,material))return false;
   if(material){materialPos=frontPos;readMaterial=true;phase=6u;continue;}q=front;phase=6u;
  }
  if(phase==6u){rowAddr=q.row+64u+face;rowWidth=1u;readRow=true;phase=7u;continue;}
  if(phase==7u){if(rowValue==0u||rowValue>2u)return false;uint v=rowValue==2u?(op-3u)/3u:(op-3u)%3u;connected=v==2u;return v!=0u;}
  if(phase==8u){rowAddr=q.row+((a.roofPhysical&3u)==1u?70u:71u);rowWidth=1u;readRow=true;phase=9u;continue;}
  if(phase==9u){
   if(rowValue==0u||rowValue>2u)return false;if(rowValue==2u){connected=true;return true;}
   if(sh<6u&&sv<6u)return true;uint d=sh<6u?sh:sv;if(d<2u||d>5u||roofTry>=2u)return true;
   ivec3 u=cimCtlDir(d),cw=ivec3(-u.z,0,u.x);roofTry++;roofBase=center+(roofTry==1u?cw:-cw);
   requested=roofBase+((a.roofPhysical&3u)==1u?ivec3(0):ivec3(0,1,0));directIndex=false;fetch=true;phase=8u;continue;
  }
  if(phase==12u){rowAddr=q.row+72u;rowWidth=1u;readRow=true;phase=13u;continue;}
  if(phase==13u){connected=rowValue==2u;return rowValue==1u||rowValue==2u;}
  if(phase==14u){
   ba=beValue;if(op==15u){if(ba.kind==0u)return true;if(ba.kind!=3u)return false;connected=(ba.flags&(pos.z>center.z?1u:2u))!=0u;return true;}
   bePos=pos;beIndex=b.index;readBE=true;phase=15u;continue;
  }
  if(phase==15u){
   bb=beValue;uint kind=p.mode==11u?1u:2u;if(ba.kind==0u||bb.kind==0u)return true;if(ba.kind!=kind||bb.kind!=kind)return false;
   if(kind==1u&&((ba.flags&1u)==0u||(bb.flags&1u)==0u))return true;
   connected=all(equal(center+((ba.flags&1u)!=0u?ba.offset:ivec3(0)),pos+((bb.flags&1u)!=0u?bb.offset:ivec3(0))));return true;
  }
 }
 return false;
}
bool cimCtlTile(sampler2D t,ivec2 o,CimCtl p,uint type,uint req,uint mask,out uint tile){
 tile=0u;if(type>=8u)return false;uint at=p.typeBase+5u*type,r,g,off;
 if(!cimCtlWord(t,o,at,p.end,0u,2u,r)||r!=req||!cimCtlWord(t,o,at,p.end,2u,1u,g)||g==0u||g>8u||!cimCtlWord(t,o,at,p.end,3u,2u,off))return false;
 uint k=0u,bit=0u;
 for(uint j=0u;j<8u;j++){if((req&(1u<<j))!=0u){k|=((mask>>j)&1u)<<bit;bit++;}}
 return cimCtlWord(t,o,p.typeBase+40u,p.end,off+k,1u,tile)&&tile<g*g;
}
bool cimCtlFaceTokens(sampler2D t,ivec2 o,CimCtl p,uint rootBase,ivec3 center,uint state,uint visibility,out uvec2 tokens){
 tokens=uvec2(0u);uint r[6];for(uint i=0u;i<6u;i++)if(!cimOpticalWord(t,o,rootBase+4u*i,4u,r[i]))return false;
 if(r[0]!=0x435437u||r[1]!=4u||r[2]!=state||r[3]!=p.mode)return false;
 CimCtlFact a;if(!cimCtlAt(t,o,p,center,a)||a.state!=state)return false;
 bool enabled=true;if(p.mode==13u){CimCtlBE b;if(!cimCtlBE(t,o,p,center,a.index,b))return false;enabled=false;if(b.kind!=0u){if(b.kind!=3u||(a.custom>>8u)!=13u)return false;uint fl=b.flags>>2u;enabled=(fl!=0u)&&((b.flags&3u)!=0u);uint ax=(a.custom>>1u)&3u;
  for(uint d=0u;d<p.faceCount;d++)if((fl&(1u<<d))!=0u&&(d<2u?1u:d<4u?2u:0u)!=ax)enabled=true;}}
 uint face=0u,j=0u,word=0u,mask=0u,req=0u,type=0u;bool visible=false,valid=false;
 // Dynamic source data bound. One pair interpreter call site, no expanded
 // per-family source branch tree or per-face static GLSL loop unrolling.
 uint work=0u;
 while(face<p.faceCount&&work<p.faceCount*10u){work++;
  if(j==0u){
   if(!cimOpticalWord(t,o,rootBase+4u*(6u+face),4u,word)||word>=0x100000u)return false;
   visible=(visibility&(1u<<face))!=0u;type=word&15u;req=(word>>4u)&255u;mask=0u;
   valid=enabled&&type!=0u&&(visible||p.mode==2u||p.mode==4u||p.mode==7u||p.mode==8u);
   if(type>8u)return false;
   if(!valid){j=9u;continue;}
   if(p.mode==4u){uint f=r[4]&3u,s=r[4]>>2u;if(type!=6u||s>4u)return false;if(s==1u||s==3u)f=(f+3u)&3u;uint sc=s==0u?0u:s<=2u?1u:2u;mask=uint(sc>=2u)|((f&1u)<<1u)|((f>>1u)<<2u)|((sc&1u)<<3u);j=9u;continue;}
  }
  if(j<8u){
   uint bit=1u<<j,gate=j<4u?0u:j==4u?5u:j==5u?9u:j==6u?6u:10u;
   if((req&bit)!=0u&&(mask&gate)==gate){
    uint up=(word>>12u)&7u,right=(word>>15u)&7u;if(up>5u||right>5u)return false;
    if((face&1u)!=0u)right^=1u;if(face==0u){right^=1u;up^=1u;}if((word&0x40000u)!=0u)right^=1u;if((word&0x80000u)!=0u)up^=1u;
    int x=j==0u||j==1u?0:(j==2u||j==4u||j==6u?-1:1);
    int y=j==2u||j==3u?0:(j==1u||j>=6u?-1:1);
    uint sh=x==0?6u:right^uint(x<0),sv=y==0?6u:up^uint(y<0);
    ivec3 off=(sh==6u?ivec3(0):cimCtlDir(sh))+(sv==6u?ivec3(0):cimCtlDir(sv));bool c;
    if(!cimCtlPair(t,o,p,center,a,center+off,face,j,sh,sv,c))return false;
    if(c)mask|=bit;
   }
   j++;continue;
  }
  uint tile=0u;if(valid&&!cimCtlTile(t,o,p,type-1u,req,mask,tile))return false;
  uint token=tile|(visible?0u:64u)|(valid?128u:0u);tokens[int(face>>2u)]|=token<<((face&3u)*8u);face++;j=0u;
 }
 return face==p.faceCount;
}
