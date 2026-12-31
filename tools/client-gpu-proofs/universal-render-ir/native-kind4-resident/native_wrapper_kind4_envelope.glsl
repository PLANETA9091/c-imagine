// Fixed authenticated CIW4 resident variant envelope (16 u32 × 5 symbols).
// Native variant row: leafProgramBase, owning source raw state+1, 4,
// envelope absolute symbol offset, envelope symbol length (80).
// Actual source identity prefixes compiled from source-bound private receipts;
// source page generation/full digest authentication remains outer protocol.
struct CimWrapperKind4Envelope {uint sourceRoot;uint sourceState;uint nativeLayerBit;uint leafCount;uint graphBase;uint graphSymbols;uint contextBase;uint contextWords;uint flags;};
bool cimWrapperDisjoint(uint a,uint an,uint b,uint bn){return a+an<=b||b+bn<=a;}
bool cimWrapperReadKind4Envelope(sampler2D raw,ivec2 origin,uint base,uint symbols,uint tailStart,uint end,uint sourceRawState,uint leafProgramBase,uint nativeProgramCount,uvec4 sourceIdentityExpected,out CimWrapperKind4Envelope e){
 if(end>16384u||tailStart>end||symbols!=80u||base<tailStart||base>=end||symbols>end-base)return false;
 uint w[16],fnv=0x811c9dc5u;for(uint j=0u;j<16u;j++){if(!cimOpticalWord(raw,origin,base+5u*j,5u,w[int(j)]))return false;if(j<15u)fnv=(fnv^w[int(j)])*0x01000193u;}
 if(w[0]!=0x43495734u||w[1]!=1u||w[15]!=fnv||w[2]==0u||w[2]>65535u||w[3]!=sourceRawState||w[3]==0u||w[3]>77600u||w[4]==0u||w[4]>8u||(w[4]&(w[4]-1u))!=0u||w[5]==0u||w[5]>255u||leafProgramBase>=nativeProgramCount||w[5]>nativeProgramCount-leafProgramBase||w[6]<tailStart||w[6]>=end||w[7]<50u||w[7]>end-w[6]||w[8]<tailStart||w[8]>=end||w[9]==0u||w[9]>(end-w[8])/4u||any(notEqual(uvec4(w[10],w[11],w[12],w[13]),sourceIdentityExpected))||(w[14]&1u)==0u||(w[14]&~3u)!=0u)return false;
 if(!cimWrapperDisjoint(base,symbols,w[6],w[7])||!cimWrapperDisjoint(base,symbols,w[8],w[9]*4u)||!cimWrapperDisjoint(w[6],w[7],w[8],w[9]*4u))return false;
 uint graphLeafCount;if(!cimOpticalWord(raw,origin,w[6]+12u,4u,graphLeafCount)||graphLeafCount!=w[5])return false;
 e=CimWrapperKind4Envelope(w[2],w[3],w[4],w[5],w[6],w[7],w[8],w[9],w[14]);return true;
}
// CFM3 is cull-only, each face field exactly 0 or64. Fold the six flags
// into the queue's unused high bits, preserving 3 flat words per instance.
bool cimWrapperPackQueueWithCull(uint localLeaf[16],uint count,uvec2 cfm3,uint sourceLayerBit,bool parentDefaultAO,out uvec3 words){
 if(!cimWrapperPackQueue(localLeaf,count,words)||(cfm3.x&0xf0000000u)!=0xc0000000u||(cfm3.y>>14u)!=0u||sourceLayerBit==0u||sourceLayerBit>8u||(sourceLayerBit&(sourceLayerBit-1u))!=0u)return false;
 uint hidden=0u;for(uint dir=0u;dir<6u;dir++){uint x=dir<4u?(cfm3.x>>(7u*dir))&127u:(cfm3.y>>(7u*(dir-4u)))&127u;if(x!=0u&&x!=64u)return false;if(x==64u)hidden|=1u<<dir;}
 uint layer=sourceLayerBit==1u?0u:(sourceLayerBit==2u?1u:(sourceLayerBit==4u?2u:3u));
 words.z|=(hidden<<16u)|0x00400000u|(layer<<23u)|(parentDefaultAO?0x02000000u:0u);return true;
}
bool cimWrapperUnpackQueueWithCull(uvec3 words,out uint count,out uvec2 cfm3,out uint sourceLayerBit,out bool parentDefaultAO){
 count=(words.z>>8u)&255u;cfm3=uvec2(0);sourceLayerBit=0u;parentDefaultAO=false;if(count>9u||(words.z&0x00400000u)==0u||(words.z>>26u)!=0u)return false;
 uint hidden=(words.z>>16u)&63u;cfm3.x=0xc0000000u;for(uint dir=0u;dir<6u;dir++){uint v=(hidden&(1u<<dir))!=0u?64u:0u;if(dir<4u)cfm3.x|=v<<(7u*dir);else cfm3.y|=v<<(7u*(dir-4u));}
 sourceLayerBit=1u<<((words.z>>23u)&3u);parentDefaultAO=(words.z&0x02000000u)!=0u;return true;
}
