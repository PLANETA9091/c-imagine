// Data-driven native original CT rule operation kernel.
// Immutable relation rows describe all raw state pairs in the registry palette,
// not the actual world-selected neighbor or face output. Only client reads halo.
struct CimCtl {
 uint rawBase,rawWords,count,matOff,mats,beOff,bes,halo,relation,rowBase,rowCount,typeBase,end,mode,blockerMask,faceCount;
 ivec3 cellOrigin;
};
struct CimCtlFact {uint row,state,blockType,flags,outline,copycat,custom,roofPhysical;};
struct CimCtlBE {uint kind,flags;ivec3 offset;};
bool cimCtlWord(sampler2D t,ivec2 o,uint base,uint end,uint off,uint w,out uint v){
 v=0u;return base<=end&&off<=end-base&&w<=end-base-off&&cimOpticalWord(t,o,base+off,w,v);
}
bool cimCtlOpen(sampler2D t,ivec2 o,uint facts,uint factWords,uint halo,uint relation,uint end,ivec3 center,uint expected,out CimCtl p){
 p=CimCtl(facts,factWords,0u,0u,0u,0u,0u,halo,relation,0u,0u,0u,end,0u,0u,0u,center-ivec3(2));
 uint h[10],r[12];if(factWords<10u||factWords>1000u||facts+4u*factWords!=halo||halo+125u>relation||relation>end||end>15600u)return false;
 for(uint i=0u;i<10u;i++)if(!cimCtlWord(t,o,facts,halo,4u*i,4u,h[i]))return false;
 if(h[0]!=0x434354u||h[1]!=4u||h[2]==0u||h[2]>=192u||h[5]!=10u||h[6]!=10u+11u*h[2]||h[7]!=h[6]+2u*h[3]||h[8]!=h[7]+7u*h[4]||h[8]!=factWords||h[9]!=0u)return false;
 for(uint i=0u;i<12u;i++)if(!cimCtlWord(t,o,relation,end,4u*i,4u,r[i]))return false;
 if(r[0]!=0x434c54u||r[1]!=1u||r[2]!=expected||r[3]==0u||r[3]>13u||r[4]!=h[2]||r[5]==0u||r[5]>=192u||r[6]!=48u||r[7]!=48u+r[4]||r[8]!=r[7]+73u*r[5]||r[9]!=end-relation||r[8]+40u>r[9]||r[10]>63u||r[11]==0u||r[11]>6u)return false;
 p.count=h[2];p.matOff=h[6];p.mats=h[3];p.beOff=h[7];p.bes=h[4];p.rowBase=relation+r[7];p.rowCount=r[5];p.typeBase=relation+r[8];p.mode=r[3];p.blockerMask=r[10];p.faceCount=r[11];return true;
}
bool cimCtlFactIndex(sampler2D t,ivec2 o,CimCtl p,uint i,out CimCtlFact f){
 f=CimCtlFact(0u,0u,0u,0u,0u,0u,0u,0u);
 if(i>=p.count)return false;uint at=10u+11u*i,s,b,flags,outline,copycat,custom,roof,row;
 if(!cimCtlWord(t,o,p.rawBase,p.halo,4u*at,4u,s)||!cimCtlWord(t,o,p.rawBase,p.halo,4u*(at+1u),4u,b)||
 !cimCtlWord(t,o,p.rawBase,p.halo,4u*(at+2u),4u,flags)||!cimCtlWord(t,o,p.rawBase,p.halo,4u*(at+3u),4u,outline)||
 !cimCtlWord(t,o,p.rawBase,p.halo,4u*(at+6u),4u,copycat)||!cimCtlWord(t,o,p.rawBase,p.halo,4u*(at+7u),4u,custom)||
 !cimCtlWord(t,o,p.rawBase,p.halo,4u*(at+9u),4u,roof)||
 !cimCtlWord(t,o,p.relation,p.rowBase,48u+i,1u,row)||row>=p.rowCount||s==0u||b==0u||flags>3u||outline>63u||copycat>63u)return false;
 f=CimCtlFact(p.rowBase+73u*row,s,b,flags,outline,copycat,custom,roof);return true;
}
bool cimCtlAt(sampler2D t,ivec2 o,CimCtl p,ivec3 cell,out CimCtlFact f){
 f=CimCtlFact(0u,0u,0u,0u,0u,0u,0u,0u);ivec3 q=cell-p.cellOrigin;uint i;
 if(any(lessThan(q,ivec3(0)))||any(greaterThan(q,ivec3(4)))||
 !cimOpticalWord(t,o,p.halo+uint(q.x+5*q.z+25*q.y),1u,i)||i==191u)return false;
 return cimCtlFactIndex(t,o,p,i,f);
}
bool cimCtlFind(sampler2D t,ivec2 o,CimCtl p,uint state,out CimCtlFact f){
 f=CimCtlFact(0u,0u,0u,0u,0u,0u,0u,0u);uint lo=0u,hi=p.count;
 while(lo<hi){uint mid=(lo+hi)>>1u,k;if(!cimCtlWord(t,o,p.rawBase,p.halo,4u*(10u+11u*mid),4u,k))return false;if(k<state)lo=mid+1u;else hi=mid;}
 return lo<p.count&&cimCtlFactIndex(t,o,p,lo,f)&&f.state==state;
}
ivec3 cimCtlDir(uint d){if(d==0u)return ivec3(0,-1,0);if(d==1u)return ivec3(0,1,0);if(d==2u)return ivec3(0,0,-1);if(d==3u)return ivec3(0,0,1);if(d==4u)return ivec3(-1,0,0);return ivec3(1,0,0);}
uint cimCtlKey(CimCtl p,ivec3 cell){ivec3 v=cell-p.cellOrigin+ivec3(32);if(any(lessThan(v,ivec3(0)))||any(greaterThan(v,ivec3(63))))return 0xffffffffu;return (uint(v.x)<<12u)|(uint(v.y)<<6u)|uint(v.z);}
bool cimCtlAppearance(sampler2D t,ivec2 o,CimCtl p,ivec3 pos,CimCtlFact a,ivec3 otherPos,CimCtlFact other,uint face,out CimCtlFact q){
 q=a;if((a.flags&1u)!=0u)return true;
 uint mode=a.copycat&3u,af=(a.copycat>>2u)&7u,bf=(other.copycat>>2u)&7u,ah=(a.copycat>>5u)&1u,bh=(other.copycat>>5u)&1u;
 if(mode==0u||mode>2u||af>5u||face>5u)return false;
 bool same=a.blockType==other.blockType,ignore=true;
 ivec3 delta=pos-otherPos;
 if(mode==1u&&!same)ignore=true;
 else if(mode==2u&&!same)ignore=af!=(face^1u);
 else{if(bf>5u)return false;int ax=af<2u?1:af<4u?2:0;int x=delta[ax],sign0=(af&1u)!=0u?1:-1;bool opposed=af==(bf^1u);
  ignore=mode==1u?(ah!=bh?delta.y==0:opposed&&(x==0||x==sign0)):opposed&&x!=sign0;
 }
 if(ignore)return true;uint key=cimCtlKey(p,pos);
 for(uint j=0u;j<p.mats;j++){uint k,v;if(!cimCtlWord(t,o,p.rawBase,p.halo,4u*(p.matOff+2u*j),4u,k))return false;if(k==key)return cimCtlWord(t,o,p.rawBase,p.halo,4u*(p.matOff+2u*j+1u),4u,v)&&cimCtlFind(t,o,p,v,q);}
 return false;
}
bool cimCtlBE(sampler2D t,ivec2 o,CimCtl p,ivec3 pos,uint state,out CimCtlBE b){
 b=CimCtlBE(0u,0u,ivec3(0));uint key=cimCtlKey(p,pos);
 for(uint j=0u;j<p.bes;j++){uint at=p.beOff+7u*j,k;if(!cimCtlWord(t,o,p.rawBase,p.halo,4u*at,4u,k))return false;if(k!=key)continue;
  uint w[6];for(uint i=0u;i<6u;i++)if(!cimCtlWord(t,o,p.rawBase,p.halo,4u*(at+1u+i),4u,w[i]))return false;
  if(w[0]!=state||w[1]>3u||w[2]>255u)return false;b=CimCtlBE(w[1],w[2],ivec3(w[3],w[4],w[5])-ivec3(0x800000));return true;
 }return false;
}
bool cimCtlTri(sampler2D t,ivec2 o,uint at,out bool v){uint q;v=false;if(!cimOpticalWord(t,o,at,1u,q)||q==0u||q>2u)return false;v=q==2u;return true;}
bool cimCtlBlocker(sampler2D t,ivec2 o,CimCtl p,ivec3 center,ivec3 pos,uint face,out bool blocked){
 blocked=false;if((p.blockerMask&(1u<<face))==0u)return true;
 ivec3 front=pos+cimCtlDir(face),centerFront=center+cimCtlDir(face);CimCtlFact f,c,ap;
 if(!cimCtlAt(t,o,p,front,f)||(f.flags&2u)==0u)return false;
 if((f.outline&(1u<<(face^1u)))==0u)return true;
 return cimCtlAt(t,o,p,centerFront,c)&&cimCtlAppearance(t,o,p,front,f,centerFront,c,face^1u,ap)&&cimCtlTri(t,o,ap.row+64u+face,blocked);
}
bool cimCtlRoofHigh(sampler2D t,ivec2 o,CimCtl p,CimCtlFact a,CimCtlFact b,ivec3 above,out bool yes){
 if((a.roofPhysical&3u)==1u)return cimCtlTri(t,o,b.row+70u,yes);
 CimCtlFact f;return cimCtlAt(t,o,p,above,f)&&cimCtlTri(t,o,f.row+71u,yes);
}
bool cimCtlPair(sampler2D t,ivec2 o,CimCtl p,ivec3 center,CimCtlFact a,ivec3 pos,uint face,uint ordinal,uint sh,uint sv,out bool connected){
 connected=false;CimCtlFact b,ap;if(!cimCtlAt(t,o,p,pos,b)||!cimCtlAppearance(t,o,p,pos,b,center,a,face,ap))return false;
 uint idx=2u*(face*8u+ordinal)+uint((b.copycat&3u)!=0u),packedRule;
 if(!cimOpticalWord(t,o,ap.row+2u*(idx/3u),2u,packedRule))return false;
 uint op=(packedRule>>((2u-idx%3u)*4u))&15u;
 if(op<3u){connected=op==2u;return op!=0u;}
 if(op<12u){bool blocked;if(!cimCtlBlocker(t,o,p,center,pos,face,blocked))return false;uint tri=blocked?(op-3u)/3u:(op-3u)%3u;connected=tri==2u;return tri!=0u;}
 if(op==12u){
  bool yes;if(!cimCtlRoofHigh(t,o,p,a,ap,pos+ivec3(0,1,0),yes))return false;if(yes){connected=true;return true;}
  if(sh<6u&&sv<6u)return true;uint d=sh<6u?sh:sv;if(d<2u||d>5u)return true;
  ivec3 u=cimCtlDir(d),cw=ivec3(-u.z,0,u.x);CimCtlFact q;
  ivec3 at=center+cw;if(!cimCtlAt(t,o,p,at,q)||!cimCtlRoofHigh(t,o,p,a,q,at+ivec3(0,1,0),yes))return false;if(yes){connected=true;return true;}
  at=center-cw;return cimCtlAt(t,o,p,at,q)&&cimCtlRoofHigh(t,o,p,a,q,at+ivec3(0,1,0),connected);
 }
 if(op==13u){CimCtlFact q;return cimCtlAt(t,o,p,pos+cimCtlDir(face),q)&&cimCtlTri(t,o,q.row+72u,connected);}
 CimCtlBE ba,bb;
 if(op==15u){if(pos.y!=center.y)return true;if(!cimCtlBE(t,o,p,center,a.state,ba))return false;if(ba.kind==0u)return true;if(ba.kind!=3u)return false;connected=(ba.flags&(pos.z>center.z?1u:2u))!=0u;return true;}
 if(!cimCtlBE(t,o,p,center,a.state,ba)||!cimCtlBE(t,o,p,pos,b.state,bb))return false;
 uint kind=p.mode==11u?1u:2u;if(ba.kind==0u||bb.kind==0u)return true;if(ba.kind!=kind||bb.kind!=kind)return false;
 if(kind==1u&&((ba.flags&1u)==0u||(bb.flags&1u)==0u))return true;
 connected=all(equal(center+((ba.flags&1u)!=0u?ba.offset:ivec3(0)),pos+((bb.flags&1u)!=0u?bb.offset:ivec3(0))));return true;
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
 bool enabled=true;if(p.mode==13u){CimCtlBE b;if(!cimCtlBE(t,o,p,center,state,b))return false;enabled=false;if(b.kind!=0u){if(b.kind!=3u||(a.custom>>8u)!=13u)return false;uint fl=b.flags>>2u;enabled=(fl!=0u)&&((b.flags&3u)!=0u);uint ax=(a.custom>>1u)&3u;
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
