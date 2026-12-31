// Common direct CT and source crop/material root. One original source
// relation interpreter site and one geometry bank; raw material determines
// ordinary binary cutout versus original opaque CT material on the client.
bool cimGikCTBind(uint w[40],CimIndexedMesh h,out uvec2 tokens,out uint staticMeta,out uvec2 visibleQ,out uint drawMode){
 tokens=uvec2(0u);staticMeta=0u;visibleQ=uvec2(0u);drawMode=4u;bool crop=w[1]==8u&&w[33]==8u;
 if((!crop&&(w[1]!=4u||w[33]!=4u||w[32]!=1u))||(crop&&w[32]!=2u)||w[29]!=1u||w[38]<h.end+80u||w[38]>15500u||h.triangles%2u!=0u)return false;
 uint a[20],fnv=0x811c9dc5u;for(uint i=0u;i<20u;i++){if(!cimOpticalWord(Sampler0,ivec2(0),w[38]+5u*i,5u,a[i]))return false;if(i<19u)fnv=(fnv^a[i])*0x01000193u;}
 uint rootState=crop?a[5]:w[36],rootBase=crop?a[8]:a[10],factBase=crop?a[10]:a[11],factSymbols=crop?a[11]:a[12],halo=crop?a[12]:a[13],faceRelation=crop?a[13]:a[14],end=crop?a[14]:a[15],lut=crop?a[17]:a[18];
 if(a[2]!=h.end||a[3]!=w[38]||a[4]!=w[36]||a[19]!=fnv||factSymbols<40u||factSymbols>4000u||halo!=factBase+factSymbols||faceRelation!=halo+125u||end>15600u||faceRelation>=lut||lut>=end)return false;
 if(crop){if(a[0]!=0x43525034u||a[1]!=1u||a[5]==0u||a[6]==0u||a[5]==a[6]||a[7]==0u||a[8]!=w[38]+100u||a[9]!=48u||a[10]!=a[8]+48u||a[15]!=w[37]||a[16]!=w[6]||(a[18]&255u)==0u||(a[18]&255u)>2u)return false;}
 else if(a[0]!=0x43475434u||a[1]!=3u||a[5]==0u||a[5]>16u||a[6]!=1u||a[8]!=w[38]+100u||a[9]<19u||a[9]>64u||a[10]!=a[8]+a[9]||a[11]!=a[10]+48u||a[16]!=w[37]||a[17]!=w[6])return false;
 uint b[16];fnv=0x811c9dc5u;for(uint i=0u;i<16u;i++){if(!cimOpticalWord(Sampler0,ivec2(0),h.end+5u*i,5u,b[i]))return false;if(i<15u)fnv=(fnv^b[i])*0x01000193u;}
 if(b[0]!=0x43495443u||b[1]!=2u||b[2]==0u||b[5]*2u!=h.triangles||b[6]!=h.end+80u||b[7]!=b[6]+6u*b[5]||b[8]>=192u||b[9]!=w[38]||b[7]+25u*b[8]>b[9]||b[10]!=w[3]||b[11]==0u||b[12]!=0u||b[13]!=0u||b[14]!=0u||b[15]!=fnv)return false;
 ivec3 center=ivec3(w[11],w[12],w[13]);CimCtl ctx;CimCtlFact rawCenter,material;
 if(!cimCtlOpen(Sampler0,ivec2(0),factBase,factSymbols,halo,lut,end,center,rootState,ctx)||!cimCtlAt(Sampler0,ivec2(0),ctx,center,rawCenter)||rawCenter.state!=w[36])return false;
 material=rawCenter;bool shifted=true;uint materialIndex=0u,airIndex=0u;
 if(crop){
  if(!cimCtlMaterialIndex(Sampler0,ivec2(0),ctx,center,materialIndex)||!cimCtlFactIndex(Sampler0,ivec2(0),ctx,materialIndex,material))return false;
  if(material.state!=a[5]&&material.state!=a[6])return false;shifted=material.state==a[5];drawMode=shifted?4u:8u;
  if((rawCenter.copycat&3u)!=(a[18]&255u)||((rawCenter.copycat>>2u)&7u)>5u)return false;
  airIndex=a[18]>>8u;CimCtlFact air;if(!cimCtlFactIndex(Sampler0,ivec2(0),ctx,airIndex,air)||air.state!=a[7])return false;
 }else{
  uvec2 seed;bool chosen;uint ordinal;if(!cimGikCTPositionSeedAdjusted(center,a[7],seed)||!cimGikCTSourceCandidate(Sampler0,ivec2(0),a[8],a[9],w[36],a[5],a[6],seed,chosen,ordinal)||!chosen)return false;
 }
 // Original source immutable raw state face relation, actual world raw cells.
 uint n;if(!cimOpticalWord(Sampler0,ivec2(0),faceRelation,5u,n)||n==0u||n>125u||lut!=faceRelation+5u+10u*n)return false;uint visible=0u;
 for(uint d=0u;d<6u;d++){
  CimCtlFact cell;uint s,flags=0u;bool found=false;if(!cimCtlAt(Sampler0,ivec2(0),ctx,center+cimCtlDir(d),cell))return false;s=cell.state;
  for(uint j=0u;j<n;j++){uint k;if(!cimOpticalWord(Sampler0,ivec2(0),faceRelation+5u+10u*j,5u,k))return false;if(k==s){if(!cimOpticalWord(Sampler0,ivec2(0),faceRelation+10u+10u*j,5u,flags)||flags>=4096u)return false;found=true;break;}}
  if(!found||(flags&(1u<<(d+6u)))==0u)return false;visible|=flags&(1u<<d);
 }
 if(crop){uint f=(rawCenter.copycat>>2u)&7u,mode=rawCenter.copycat&3u,cropHalf=(rawCenter.copycat>>5u)&1u;for(uint d=0u;d<6u;d++){bool always=mode==2u?d==f:(d<2u?((d==1u)!=(cropHalf==0u)):d==(f^1u));if(always)visible|=1u<<d;}ctx.cropFilter=uvec4(rawCenter.copycat,rawCenter.blockType,materialIndex,airIndex);}
 if(shifted){if(!cimCtlFaceTokens(Sampler0,ivec2(0),ctx,rootBase,center,material,rootState,visible,tokens))return false;}
 else for(uint d=0u;d<6u;d++)if((visible&(1u<<d))==0u)tokens[int(d>>2u)]|=64u<<((d&3u)*8u);
 if(b[5]>64u)return false;
 for(uint q=0u;q<b[5];q++){
  uint v,opaque,at=b[6]+6u*q;if(!cimOpticalWord(Sampler0,ivec2(0),at,3u,v))return false;
  uint face=v/36864u,kind=(v/192u)%192u,slot=v%192u,bucket=face>>3u,nominal=face&7u;if(bucket>6u||nominal>5u||kind>1u)return false;
  uint bt=(tokens[int(bucket<6u?bucket>>2u:0u)]>>((bucket&3u)*8u))&255u;if(bucket<6u&&(bt&64u)!=0u)continue;
  uint tok=(tokens[int(nominal>>2u)]>>((nominal&3u)*8u))&255u;
  if(shifted){if(kind==0u||(tok&128u)==0u){if(!cimOpticalWord(Sampler0,ivec2(0),at+5u,1u,opaque)||opaque!=1u)return false;}else{if(slot==0u||slot>b[8])return false;uint tile=tok&63u,bits;if(!cimOpticalWord(Sampler0,ivec2(0),b[7]+25u*(slot-1u)+15u+5u*(tile>>5u),5u,bits)||(bits&(1u<<(tile&31u)))==0u)return false;}}
  visibleQ[int(q>>5u)]|=1u<<(q&31u);
 }
 staticMeta=(b[9]<<16u)|b[8];return true;
}
