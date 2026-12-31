// Generic bounded source particle typed-program VM. Vertex/local-space candidate,
// no world state invented. Actual source clock and native source LUT providers
// must bind current lifetimes. Unadmitted collision/spawn/visibility refuses.
// Host implements actual palette/packet/table access and source LUT operations.
struct CimParticleValue{vec3 v;uint kind;}; // scalar=1, instance=2, vector=3, axis=4, empty level authority=5
CimParticleValue cimParticleScalar(float x){return CimParticleValue(vec3(x,0.,0.),1u);}
// Portable Java float remainder: subtract aligned binary mantissas exactly,
// unlike GLSL mod (floor semantics) or rounded a-trunc(a/b)*b.
bool cimParticleFrem(float a,float b,out float q){
 uint ab=floatBitsToUint(a),bb=floatBitsToUint(b),sign=ab&0x80000000u,ax=ab&0x7fffffffu,bx=bb&0x7fffffffu;
 if(ax>=0x7f800000u||bx==0u||bx>=0x7f800000u)return false;if(ax<bx){q=a;return true;}if(ax==bx){q=uintBitsToFloat(sign);return true;}
 int e=int(ax>>23u),f=int(bx>>23u);uint am=ax&0x7fffffu,bm=bx&0x7fffffu;
 if(e==0){e=1;for(int i=0;i<24&&am<0x800000u;i++){am<<=1u;e--;}}else am|=0x800000u;
 if(f==0){f=1;for(int i=0;i<24&&bm<0x800000u;i++){bm<<=1u;f--;}}else bm|=0x800000u;
 for(int i=0;i<300&&e>f;i++){if(am>=bm)am-=bm;if(am==0u){q=uintBitsToFloat(sign);return true;}am<<=1u;e--;}
 if(e!=f)return false;if(am>=bm)am-=bm;if(am==0u){q=uintBitsToFloat(sign);return true;}
 for(int i=0;i<24&&am<0x800000u;i++){am<<=1u;e--;}
 if(e>0)q=uintBitsToFloat(sign|(uint(e)<<23u)|(am&0x7fffffu));else{int shift=1-e;if(shift>23)return false;q=uintBitsToFloat(sign|(am>>uint(shift)));}return true;
}
// Runtime sampler/atlas helper must return original source Mth LUT sin and cos
// for the supplied radians; input here uses f32 local candidate conversion.
bool cimParticleAxisRotate(vec3 v,float degrees,uint axis,out vec3 q){
 if(axis>2u||isnan(degrees)||isinf(degrees))return false;if(degrees==0.){q=v;return true;}
 float radians=(degrees/180.)*3.141592653589793;float s,c;if(!cimParticleSourceSinCos(radians,s,c))return false;
 if(axis==0u)q=vec3(v.x,v.y*c-v.z*s,v.z*c+v.y*s);else if(axis==1u)q=vec3(v.x*c+v.z*s,v.y,v.z*c-v.x*s);else q=vec3(v.x*c-v.y*s,v.y*c+v.x*s,v.z);return true;
}
// Instruction loader reads source-authored program, not per-particle quads.
// Float direct clock is exactly representable only in admitted source domain.
bool cimParticleExecute(uint program,uint count,inout CimParticleValue fields[48],uint fieldCount,uint rawClock){
 if(count==0u||count>256u||fieldCount>48u||rawClock>=16777216u)return false;
 CimParticleValue local[64];bool valid[64];for(int j=0;j<64;j++)valid[j]=false;local[0]=CimParticleValue(vec3(0.),2u);valid[0]=true;
 CimParticleValue s[32];int sp=0;uint pc=0u;
 for(int steps=0;steps<512;steps++){
  if(pc>=count)return false;uvec2 i;if(!cimParticleProgramWord(program,pc++,i))return false;uint op=i.x,arg=i.y;
  if(op==1u){if(arg>=64u||!valid[int(arg)]||sp>=32)return false;s[sp++]=local[int(arg)];continue;}
  if(op==2u){if(arg>=64u||sp<1)return false;local[int(arg)]=s[--sp];valid[int(arg)]=true;continue;}
  if(op==3u){if(sp>=32)return false;float x=uintBitsToFloat(arg);if(isnan(x)||isinf(x))return false;s[sp++]=cimParticleScalar(x);continue;}
  if(op==4u){if(sp<1||arg>=fieldCount||s[sp-1].kind!=2u)return false;s[sp-1]=fields[int(arg)];continue;}
  if(op==5u){if(sp<2||arg>=fieldCount||s[sp-2].kind!=2u)return false;fields[int(arg)]=s[sp-1];sp-=2;continue;}
  if(op==7u){if(sp<1||s[sp-1].kind!=1u)return false;continue;}
  if(op>=8u&&op<=14u){if(sp<2||s[sp-2].kind!=1u||s[sp-1].kind!=1u)return false;float a=s[sp-2].v.x,b=s[sp-1].v.x,q=0.;if(op==8u)q=a+b;else if(op==9u)q=a-b;else if(op==10u)q=a*b;else if(op==11u){if(b==0.)return false;q=a/b;}else if(op==12u){if(!cimParticleFrem(a,b,q))return false;}else q=a>b?1.:(a<b?-1.:0.);if(isnan(q)||isinf(q))return false;s[sp-2]=cimParticleScalar(q);sp--;continue;}
  if(op>=15u&&op<=18u){if(sp<1||s[sp-1].kind!=1u||arg>=count)return false;float a=s[--sp].v.x;bool branch=op==15u?a==0.:(op==16u?a!=0.:(op==17u?a>=0.:a<0.));if(branch)pc=arg;continue;}
  if(op==19u){if(arg>=count)return false;pc=arg;continue;}
  if(op==20u){if(sp<1||s[sp-1].kind!=5u)return false;s[sp-1]=cimParticleScalar(float(rawClock));continue;}
  if(op==21u){if(sp<1||s[sp-1].kind!=4u)return false;s[sp-1]=cimParticleScalar(s[sp-1].v.x==1.?1.:0.);continue;}
  if(op==22u){if(sp<2||s[sp-2].kind!=3u||s[sp-1].kind!=1u)return false;s[sp-2].v*=s[sp-1].v.x;sp--;continue;}
  if(op==23u){if(sp<2||s[sp-2].kind!=3u||s[sp-1].kind!=3u)return false;s[sp-2].v+=s[sp-1].v;sp--;continue;}
  if(op==24u){if(sp<3||s[sp-3].kind!=3u||s[sp-2].kind!=1u||s[sp-1].kind!=4u)return false;vec3 q;if(!cimParticleAxisRotate(s[sp-3].v,s[sp-2].v.x,uint(s[sp-1].v.x),q))return false;s[sp-3].v=q;sp-=2;continue;}
  if(op==25u){if(sp<1||s[sp-1].kind!=3u||arg>=3u)return false;s[sp-1]=cimParticleScalar(s[sp-1].v[int(arg)]);continue;}
  if(op==27u)return sp==0;return false;
 }
 return false;
}
// Source base Particle tick, noPhysics and stoppedByCollision=false authority only.
// Local positions use f32; original CPU exact source doubles independently proved;
// source target world visual parity and collision resolution separate.
struct CimParticleBase{vec3 pos;vec3 prev;vec3 velocity;vec3 low;vec3 high;uint age;uint lifetime;float gravity;float friction;bool accelerateWhenYBlocked;bool removed;};
bool cimParticleBaseTick(inout CimParticleBase s,bool hasPhysics,bool stoppedByCollision){
 if(hasPhysics||stoppedByCollision||s.age>=0xffffffffu||s.lifetime==0u)return false;
 s.prev=s.pos;uint before=s.age++;if(before>=s.lifetime){s.removed=true;return true;}
 s.velocity.y-=0.04*s.gravity;if(any(notEqual(s.velocity,vec3(0.)))){s.low+=s.velocity;s.high+=s.velocity;s.pos=vec3((s.low.x+s.high.x)*.5,s.low.y,(s.low.z+s.high.z)*.5);}
 if(s.accelerateWhenYBlocked&&s.pos.y==s.prev.y)s.velocity.xz*=1.1;s.velocity*=s.friction;return true;
}
// Source native SimpleAnimatedParticle post-base tick and MutableSpriteSet
// admitted state-only ordered sprite selection. Source age is already advanced
// by the source tick program; removed sprites preserve previous selection.
bool cimParticleNativeFadeAndSprite(uint age,uint lifetime,bool removed,uint sourceSpriteCount,bool hasFade,vec3 fadeRgb,inout vec4 rgba,inout uint spriteIndex){
 if(lifetime==0u||lifetime>1000000u||age>1000001u||sourceSpriteCount==0u||sourceSpriteCount>256u)return false;
 if(!removed){if(age>lifetime)return false;spriteIndex=(age*(sourceSpriteCount-1u))/lifetime;}
 if(age>lifetime/2u){rgba.a=1.-(float(age)-float(lifetime/2u))/float(lifetime);if(hasFade)rgba.rgb+=(fadeRgb-rgba.rgb)*.2;}
 return true;
}
