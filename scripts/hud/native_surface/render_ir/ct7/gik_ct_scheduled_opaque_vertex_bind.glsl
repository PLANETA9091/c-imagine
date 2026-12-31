// Generic GIK4 raw state/selector/context binding, evaluated once per vertex.
// Current target diagnostic scope is exact original solid static materials,
// no claim source lighting or original translucent sorting is represented here.
bool cimGikCTBind(uint w[40],CimIndexedMesh h,out uvec2 tokens,out uint staticMeta,out uvec2 visibleQ){
 tokens=uvec2(0u);staticMeta=0u;visibleQ=uvec2(0u);
 if(w[1]!=4u||w[33]!=4u||w[32]!=1u||w[29]!=1u||w[38]<h.end+80u||w[38]>15500u||h.triangles%2u!=0u)return false;
 uint a[20],fnv=0x811c9dc5u;for(uint i=0u;i<20u;i++){if(!cimOpticalWord(Sampler0,ivec2(0),w[38]+5u*i,5u,a[i]))return false;if(i<19u)fnv=(fnv^a[i])*0x01000193u;}
 if(a[0]!=0x43475434u||a[1]!=3u||a[2]!=h.end||a[3]!=w[38]||a[4]!=w[36]||a[5]==0u||a[5]>16u||a[6]!=1u||
 a[8]!=w[38]+100u||a[9]<19u||a[9]>64u||a[10]!=a[8]+a[9]||a[11]!=a[10]+48u||
 a[12]<40u||a[12]>4000u||a[13]!=a[11]+a[12]||a[14]!=a[13]+125u||a[15]>15600u||a[14]>=a[15]||
 a[16]!=w[37]||a[17]!=w[6]||a[18]<=a[14]||a[18]>=a[15]||a[19]!=fnv)return false;
 uint b[16];fnv=0x811c9dc5u;for(uint i=0u;i<16u;i++){if(!cimOpticalWord(Sampler0,ivec2(0),h.end+5u*i,5u,b[i]))return false;if(i<15u)fnv=(fnv^b[i])*0x01000193u;}
 if(b[0]!=0x43495443u||b[1]!=2u||b[2]==0u||b[5]*2u!=h.triangles||b[6]!=h.end+80u||b[7]!=b[6]+6u*b[5]||b[8]>=192u||
 b[9]!=w[38]||b[7]+25u*b[8]>b[9]||b[10]!=w[3]||b[11]==0u||b[12]!=0u||b[13]!=0u||b[14]!=0u||b[15]!=fnv)return false;
 ivec3 center=ivec3(w[11],w[12],w[13]);CimCtl ctx;CimCtlFact rawCenter;
 if(!cimCtlOpen(Sampler0,ivec2(0),a[11],a[12],a[13],a[18],a[15],center,w[36],ctx)||
 !cimCtlAt(Sampler0,ivec2(0),ctx,center,rawCenter)||rawCenter.state!=w[36])return false;
 uvec2 seed;bool chosen;uint ordinal;
 if(!cimGikCTPositionSeedAdjusted(center,a[7],seed)||
 !cimGikCTSourceCandidate(Sampler0,ivec2(0),a[8],a[9],w[36],a[5],a[6],seed,chosen,ordinal)||!chosen)return false;
 // Exact original source immutable raw relation, looked up using current raw
 // neighbor state. No current source face mask is supplied to the shader.
 uint n;if(!cimOpticalWord(Sampler0,ivec2(0),a[14],5u,n)||n==0u||n>125u||a[18]!=a[14]+5u+10u*n)return false;
 uint visible=0u;
 for(uint d=0u;d<6u;d++){
  CimCtlFact cell;uint s,flags=0u;bool found=false;
  if(!cimCtlAt(Sampler0,ivec2(0),ctx,center+cimCtlDir(d),cell))return false;s=cell.state;
  for(uint j=0u;j<n;j++){uint k;if(!cimOpticalWord(Sampler0,ivec2(0),a[14]+5u+10u*j,5u,k))return false;
   if(k==s){if(!cimOpticalWord(Sampler0,ivec2(0),a[14]+10u+10u*j,5u,flags)||flags>=4096u)return false;found=true;break;}
  }
  if(!found||(flags&(1u<<(d+6u)))==0u)return false;visible|=flags&(1u<<d);
 }
 if(!cimCtlFaceTokens(Sampler0,ivec2(0),ctx,a[10],center,w[36],visible,tokens))return false;
 // Fast source path admits only currently selected source material tiles
 // whose entire original immutable sampled texel set is alpha255. No screen
 // approximation, source selected alpha mask, or cutout/translucent shortcut.
 if(b[5]>64u)return false;
 for(uint q=0u;q<b[5];q++){
  uint v,opaque,at=b[6]+6u*q;
  if(!cimOpticalWord(Sampler0,ivec2(0),at,3u,v))return false;
  uint face=v/36864u,kind=(v/192u)%192u,slot=v%192u,bucket=face>>3u,nominal=face&7u;
  if(bucket>6u||nominal>5u||kind>1u)return false;
  uint bt=(tokens[int(bucket<6u?bucket>>2u:0u)]>>((bucket&3u)*8u))&255u;
  if(bucket<6u&&(bt&64u)!=0u)continue;
  uint tok=(tokens[int(nominal>>2u)]>>((nominal&3u)*8u))&255u;
  if(kind==0u||(tok&128u)==0u){
   if(!cimOpticalWord(Sampler0,ivec2(0),at+5u,1u,opaque)||opaque!=1u)return false;
  }else{
   if(slot==0u||slot>b[8])return false;uint tile=tok&63u,bits;
   if(!cimOpticalWord(Sampler0,ivec2(0),b[7]+25u*(slot-1u)+15u+5u*(tile>>5u),5u,bits)||(bits&(1u<<(tile&31u)))==0u)return false;
  }
  visibleQ[int(q>>5u)]|=1u<<(q&31u);
 }
 staticMeta=(b[9]<<16u)|b[8];return true;
}
