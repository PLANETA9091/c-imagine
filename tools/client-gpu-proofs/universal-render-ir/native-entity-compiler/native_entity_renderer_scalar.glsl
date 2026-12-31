// Same source-derived native f32 operation vocabulary as ModelPart pose SSA.
// Dynamic primitive raw words from authenticated original source entity, not
// precomputed renderer method result; e.g. original native getBob virtual method.
bool cimEvaluateNativeEntityScalar(uint z,uvec4 ops[128],uint count,uint checksum,uint raw[32],uint rawCount,uint resultIndex,out float result){
 if(z!=0u||count==0u||count>128u||rawCount==0u||rawCount>32u||resultIndex>=count||cimSourceEntityOpsChecksum(ops,count)!=checksum)return false;
 float values[128];
 for(uint i=0u;i<count;i++){
  uvec4 q=ops[int(i)];float f=0.;
  if(q.x==1u){if(q.y>=rawCount)return false;f=uintBitsToFloat(raw[int(q.y)]);}
  else if(q.x==2u)f=uintBitsToFloat(q.y);
  else if(q.x==12u){if(q.y>=rawCount)return false;f=float(int(raw[int(q.y)]));}
  else{
   if(q.y>=i)return false;float x=values[int(q.y)];
   if(q.x==13u)f=x; // original i2f, raw typed integer read has already converted
   else if(q.x==9u)f=-x;
   else if(q.x==10u||q.x==11u){
    float p=cimSourceRoundStock(z,x*10430.378);
    if(q.x==11u)p=cimSourceRoundStock(z,p+16384.);
    if(!cimSourceEntityFinite(p)||p<-2147483520.||p>2147483520.)return false;
    f=uintBitsToFloat(cimStockItemSineBits(uint(int(p))&65535u));
   }else{
    if(q.z>=i)return false;float y=values[int(q.z)];
    if(q.x==5u)f=x+y;else if(q.x==6u)f=x-y;else if(q.x==7u)f=x*y;else if(q.x==8u&&y!=0.)f=x/y;else return false;
   }
  }
  if(!cimSourceEntityFinite(f))return false;values[int(i)]=cimSourceRoundStock(z,f);
 }
 result=values[int(resultIndex)];return true;
}
