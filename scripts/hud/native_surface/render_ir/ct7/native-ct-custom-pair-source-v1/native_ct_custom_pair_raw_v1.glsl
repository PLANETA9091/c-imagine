// Source-proven raw finite custom pair callbacks; source state properties are
// authoritative raw simulation properties, never selected visual output.
uint cimCTDirectionAxis(uint d){return d<2u?1u:d<4u?2u:0u;}
bool cimCTPillarProperty(uint p,uint d){uint a=(p>>1u)&3u;if(d>5u||a==cimCTDirectionAxis(d))return false;
 uint k=0u;if(a==0u){k=d==1u?0u:d==2u?1u:d==3u?2u:3u;}else if(a==1u){k=d==5u?0u:d==2u?1u:d==3u?2u:3u;}else if(a==2u){k=d==1u?3u:d==0u?0u:d==5u?1u:2u;}else return false;
 return (p&(1u<<(3u+k)))!=0u;
}
bool cimCTPillarPair(uint center,uint neighbor,bool sameBlock,bool centerCopycat,bool neighborCopycat,bool originalBlocker,uint h,uint v,out bool connected){
 connected=false;if((center&1u)==0u||(neighbor&1u)==0u||((center>>1u)&3u)>2u||((neighbor>>1u)&3u)>2u||h>6u||v>6u)return false;if(!sameBlock||((center>>1u)&3u)!=((neighbor>>1u)&3u)||originalBlocker)return true;
 if(centerCopycat||neighborCopycat){connected=true;return true;}uint axis=(center>>1u)&3u;
 if(h<6u&&cimCTDirectionAxis(h)!=axis&&!cimCTPillarProperty(center,h))return true;
 if(v<6u&&cimCTDirectionAxis(v)!=axis&&(!cimCTPillarProperty(center,v)||!cimCTPillarProperty(neighbor,v^1u)))return true;
 connected=true;return true;
}
bool cimCTTrapdoorPair(uint a,uint b,uint h,uint v,bool sameBlock,out bool connected){
 connected=false;if((a&1u)==0u||(b&1u)==0u||h>6u||v>6u)return false;if(!sameBlock)return true;
 uint d=h<6u?h:v,f=(a>>3u)&7u,z=(b>>3u)&7u;
 if(d>5u||f<2u||f>5u||z<2u||z>5u)return false;bool open=(a&2u)!=0u,other=(b&2u)!=0u,sameHalf=(a&4u)==(b&4u);
 if(open!=other)return true;uint axis=cimCTDirectionAxis(d),fa=cimCTDirectionAxis(f);
 if(!open){connected=sameHalf?axis!=1u:axis==1u;return true;}
 connected=(f==(z^1u)&&axis==fa)||(f==z&&axis!=fa);return true;
}
bool cimCTScaffoldingPair(uint a,uint b,bool sameBlock,bool blocked,out bool connected){
 connected=false;if((a&1u)==0u||(b&1u)==0u)return false;connected=sameBlock&&!blocked&&(a&2u)!=0u&&(b&2u)!=0u;return true;
}
