// Oversized source animated sheets: immutable disjoint source-phase pages.
// All stable carriers receive same source raw phase anchor; only active page
// renders. No source-selected frame, no per-tick pack or entity replacement.
struct CimAnimationPhasePartition {uint startTick;uint endTick;uint cycle;uint frameCount;uvec2 frameSize;uint directory;uint scheduleBase;uint scheduleWords;uint mathBase;uint mathEnd;uint end;};
bool cimAnimationPhasePartitionHeader(sampler2D raw,ivec2 origin,out CimAnimationPhasePartition p){
 uint h[17],hash=0x811c9dc5u;for(uint i=0u;i<17u;i++){if(!cimOpticalWord(raw,origin,5u*i,5u,h[i]))return false;if(i<16u)hash=(hash^h[i])*0x01000193u;}
 if(h[0]!=0x43494150u||h[1]!=1u||h[16]!=hash||h[4]>=h[5]||h[5]>h[6]||h[6]==0u||h[7]==0u||h[7]>32u||h[8]==0u||h[9]==0u||h[10]!=128u||h[11]!=128u+10u*h[7]||h[12]==0u||h[13]!=h[11]+4u*h[12]||h[14]<h[13]||h[15]<h[14]||h[15]>16384u)return false;
 p=CimAnimationPhasePartition(h[4],h[5],h[6],h[7],uvec2(h[8],h[9]),h[10],h[11],h[12],h[13],h[14],h[15]);return true;
}
bool cimAnimationPhaseOwns(CimAnimationPhasePartition p,uint sourcePhase){uint t=sourcePhase%p.cycle;return t>=p.startTick&&t<p.endTick;}
bool cimAnimationPhaseFrameMaterial(sampler2D raw,ivec2 origin,CimAnimationPhasePartition p,uint frame,out CimCompressedMaterial m){
 uint lo=0u,hi=p.frameCount;
 for(int j=0;j<6&&lo<hi;j++){uint mid=(lo+hi)>>1u,k;if(!cimOpticalWord(raw,origin,p.directory+10u*mid,5u,k)||k>=32u)return false;if(k<frame)lo=mid+1u;else hi=mid;}
 if(lo!=hi||lo>=p.frameCount)return false;uint k,base;if(!cimOpticalWord(raw,origin,p.directory+10u*lo,5u,k)||!cimOpticalWord(raw,origin,p.directory+10u*lo+5u,5u,base)||k!=frame||base<p.mathEnd||base>=p.end)return false;
 if(!cimCompressedMaterialHeader(raw,origin,base,m)||m.end>p.end-base||m.width!=p.frameSize.x||m.height!=p.frameSize.y)return false;return true;
}
bool cimAnimationPhasePixel(sampler2D raw,ivec2 origin,CimAnimationPhasePartition p,uint sourcePhase,uvec2 localPixel,out uint rgba){
 if(!cimAnimationPhaseOwns(p,sourcePhase)||any(greaterThanEqual(localPixel,p.frameSize)))return false;
 CimNativeAnimationFrame f;if(!cimNativeAnimationAt(raw,origin,p.scheduleBase,p.scheduleWords,1u,sourcePhase,f))return false;
 CimCompressedMaterial a;uint av;if(!cimAnimationPhaseFrameMaterial(raw,origin,p,f.current,a)||!cimCompressedMaterialPixel(raw,origin,a,localPixel,av))return false;
 if(!f.interpolate||f.elapsed==0u||f.current==f.next){rgba=av;return true;}
 CimCompressedMaterial b;uint bv;uvec2 q;if(!cimAnimationPhaseFrameMaterial(raw,origin,p,f.next,b)||!cimCompressedMaterialPixel(raw,origin,b,localPixel,bv)||!cimNativeInterpolationWeight(raw,origin,p.mathBase,p.mathEnd,f.duration,f.elapsed,q))return false;
 rgba=cimAnimatedPackRGBA(cimNativeMixOriginalTexture(cimAnimatedUnpackRGBA(av),cimAnimatedUnpackRGBA(bv),f.elapsed,f.duration,q));return true;
}
