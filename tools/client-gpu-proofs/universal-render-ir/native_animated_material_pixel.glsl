// Shared animated original source material evaluator: same exact source sheet
// codec as static blocks and particles, same original native frame schedule,
// exact original interpolation integer math. No per-frame material payload.
// Pixel address is original level-zero nearest local frame coordinate; native
// mip/filtering and source live clock generation must be separately admitted.
uvec4 cimAnimatedUnpackRGBA(uint x){return uvec4(x&255u,(x>>8u)&255u,(x>>16u)&255u,x>>24u);}
uint cimAnimatedPackRGBA(uvec4 v){return v.r|(v.g<<8u)|(v.b<<16u)|(v.a<<24u);}
bool cimNativeAnimatedMaterialPixel(sampler2D raw,ivec2 rawOrigin,CimCompressedMaterial material,uvec2 frameSize,uint scheduleBase,uint scheduleWords,uint scheduleId,uint weightBase,uint weightEnd,uint sourcePhaseTick,uvec2 localPixel,out uint rgba){
 if(any(equal(frameSize,uvec2(0)))||any(greaterThan(localPixel+uvec2(1),frameSize))||material.width%frameSize.x!=0u||material.height%frameSize.y!=0u)return false;
 uvec2 counts=uvec2(material.width,material.height)/frameSize;uint n=counts.x*counts.y;CimNativeAnimationFrame f;
 if(!cimNativeAnimationAt(raw,rawOrigin,scheduleBase,scheduleWords,scheduleId,sourcePhaseTick,f)||f.current>=n||f.next>=n)return false;
 uvec2 current=uvec2(f.current%counts.x,f.current/counts.x)*frameSize+localPixel;
 uint a;if(!cimCompressedMaterialPixel(raw,rawOrigin,material,current,a))return false;
 if(!f.interpolate||f.elapsed==0u||f.current==f.next){rgba=a;return true;}
 uvec2 next=uvec2(f.next%counts.x,f.next/counts.x)*frameSize+localPixel;
 uint b;uvec2 q;if(!cimCompressedMaterialPixel(raw,rawOrigin,material,next,b)||!cimNativeInterpolationWeight(raw,rawOrigin,weightBase,weightEnd,f.duration,f.elapsed,q))return false;
 rgba=cimAnimatedPackRGBA(cimNativeMixOriginalTexture(cimAnimatedUnpackRGBA(a),cimAnimatedUnpackRGBA(b),f.elapsed,f.duration,q));return true;
}
