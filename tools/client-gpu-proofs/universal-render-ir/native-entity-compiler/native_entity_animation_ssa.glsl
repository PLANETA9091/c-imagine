// Generic source-derived original native ModelPart pose-operation interpreter.
// Source class program immutable; source method arguments live raw f32 only.
// Native map/runtime must bind source entity lifetime, model resource, schema,
// method ordering and authoritative source float inputs. No source output poses.
const uint CIM_ENTITY_SSA_MAX_OPS=128u;
const uint CIM_ENTITY_SSA_MAX_POSE_WORDS=144u;
// Existing source-derived native 65536-sample Mth sine resource and bit barrier
// supplied by target integration (same source Mth as native dropped-item ABI).
uint cimSourceEntityOpsChecksum(uvec4 ops[128],uint count){
 uint h=0x811c9dc5u;for(uint i=0u;i<count;i++)for(int j=0;j<4;j++)h=(h^ops[int(i)][j])*0x01000193u;return h;
}
bool cimSourceEntityFinite(float f){return !isnan(f)&&!isinf(f);}
bool cimEvaluateNativeEntityAnimation(uint runtimeZero, uvec4 op[128], uint count,uint expectedChecksum, uint poseWords,
 uint args[5],uint argCount, inout uint pose[144]){
 if(runtimeZero!=0u||count>128u||poseWords==0u||poseWords>144u||poseWords%9u!=0u||argCount>5u||cimSourceEntityOpsChecksum(op,count)!=expectedChecksum)return false;
 float values[128];
 for(uint i=0u;i<count;i++){
  uvec4 q=op[int(i)];float f=0.;
  if(q.x==1u){if(q.y>=argCount)return false;f=uintBitsToFloat(args[int(q.y)]);}
  else if(q.x==2u)f=uintBitsToFloat(q.y);
  else if(q.x==3u){if(q.y>=poseWords)return false;f=uintBitsToFloat(pose[int(q.y)]);}
  else if(q.x==4u){if(q.y>=poseWords||q.z>=i)return false;pose[int(q.y)]=floatBitsToUint(values[int(q.z)]);}
  else {
   if(q.y>=i)return false;float x=values[int(q.y)];
   if(q.x==9u)f=-x;
   else if(q.x==10u||q.x==11u){
    float p=cimSourceRoundStock(runtimeZero,x*10430.378);
    if(q.x==11u)p=cimSourceRoundStock(runtimeZero,p+16384.);
    if(!cimSourceEntityFinite(p)||p<-2147483520.||p>2147483520.)return false;
    f=uintBitsToFloat(cimStockItemSineBits(uint(int(p))&65535u));
   }else{
    if(q.z>=i)return false;float y=values[int(q.z)];
    if(q.x==5u)f=x+y;else if(q.x==6u)f=x-y;else if(q.x==7u)f=x*y;else if(q.x==8u&&y!=0.)f=x/y;else return false;
   }
  }
  if(!cimSourceEntityFinite(f))return false;
  values[int(i)]=cimSourceRoundStock(runtimeZero,f);
 }
 return true;
}
