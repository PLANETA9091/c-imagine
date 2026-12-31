// Generic actual original item ground-model page ABI1, held source raw clocks.
// Requires actual native palette decoder + native_stock_item_pose.glsl.
const uint CIM_ITEM_PAGE_MAGIC=0x43494d49u,CIM_ITEM_PAGE_CAP=16384u,CIM_ITEM_HEADER_WORDS=25u,CIM_ITEM_ROW_WORDS=40u,CIM_ITEM_MAX_ROWS=8u;
struct CimItemPage {uint epoch,count,rowOff,progOff,progCount,texOff,texCount,copyOff,copyCount,end;uvec4 life;uint bank;};
struct CimItemProgram {uint id,count,off,flags,layer;float scaleY;vec3 lo,hi;};
struct CimItemEntity {uint alias,program,copyProfile,count,copies,light,sourceTick,renderTick,seed;int age;float partial,bobPhase;bool shouldBob,shouldSpread;uvec4 identity;ivec3 prevI,currI;vec3 prevF,currF;uint runtimeZero;};
struct CimItemTexture {uint width,height,pixelOff,flags;};
struct CimItemCopy {uint count,off;};
struct CimItemVertex {uint sprite,color,normal;vec3 pos;vec2 uv;};
bool cimItemFinite(vec3 p){return !any(isnan(p))&&!any(isinf(p));}
bool cimItemWord(sampler2D raw,uint off,out uint value){return cimOpticalWord(raw,ivec2(0),off,5u,value);}
bool cimItemPageMarker(sampler2D raw){uint v;if(textureSize(raw,0)!=ivec2(128))return false;if(!cimItemWord(raw,0u,v))return false;return v==CIM_ITEM_PAGE_MAGIC;}
bool cimItemHeader(sampler2D raw,out CimItemPage h){
 uint w[25];uint fnv=0x811c9dc5u;for(uint i=0u;i<25u;i++){if(!cimItemWord(raw,i*5u,w[i]))return false;if(i<24u)fnv=(fnv^w[i])*0x01000193u;}
 if(w[0]!=CIM_ITEM_PAGE_MAGIC||w[1]!=1u||w[2]==0u||w[3]==0u||w[3]>8u||w[4]!=128u||w[5]!=40u||w[6]!=2048u||w[7]!=w[6]||w[8]==0u||w[8]>64u||w[9]!=18u||w[10]!=w[7]+w[8]*90u||w[11]==0u||w[11]>64u||w[12]!=8u||w[13]!=w[10]+w[11]*40u||w[14]==0u||w[14]>64u||w[15]!=6u||w[16]<w[13]+w[14]*30u||w[16]>CIM_ITEM_PAGE_CAP||w[17]==0u||w[22]==0u||w[23]!=0u||w[24]!=fnv)return false;
 if(w[4]+w[3]*200u>w[6])return false;
 h=CimItemPage(w[2],w[3],w[4],w[7],w[8],w[10],w[11],w[13],w[14],w[16],uvec4(w[18],w[19],w[20],w[21]),w[17]);return any(notEqual(h.life,uvec4(0)));
}
bool cimItemReadProgram(sampler2D raw,CimItemPage h,uint index,out CimItemProgram p){
 if(index>=h.progCount)return false;uint w[18];uint fnv=0x811c9dc5u;for(uint i=0u;i<18u;i++){if(!cimItemWord(raw,h.progOff+index*90u+i*5u,w[i]))return false;if(i<17u)fnv=(fnv^w[i])*0x01000193u;}
 if(w[0]!=index||w[1]==0u||w[1]>512u||(w[1]&3u)!=0u||w[2]<h.copyOff+h.copyCount*30u||w[2]+w[1]*40u>h.end||w[4]>3u||(w[5]!=1u&&w[5]!=2u)||w[6]==0u||w[7]==0u||w[8]==0u||w[9]!=8u||w[10]!=0u||w[17]!=fnv)return false;
 vec3 lo=uintBitsToFloat(uvec3(w[11],w[12],w[13])),hi=uintBitsToFloat(uvec3(w[14],w[15],w[16]));float sy=uintBitsToFloat(w[3]);if(!cimItemFinite(lo)||!cimItemFinite(hi)||any(greaterThan(lo,hi))||any(greaterThan(abs(lo),vec3(16)))||any(greaterThan(abs(hi),vec3(16)))||isnan(sy)||isinf(sy)||sy<=0.||sy>16.)return false;
 p=CimItemProgram(index,w[1],w[2],w[4],w[5],sy,lo,hi);return true;
}
bool cimItemReadTexture(sampler2D raw,CimItemPage h,uint index,out CimItemTexture t){
 if(index>=h.texCount)return false;uint w[8];uint fnv=0x811c9dc5u;for(uint i=0u;i<8u;i++){if(!cimItemWord(raw,h.texOff+index*40u+i*5u,w[i]))return false;if(i<7u)fnv=(fnv^w[i])*0x01000193u;}
 if(w[0]!=index||w[1]==0u||w[2]==0u||w[1]>256u||w[2]>256u||w[3]<h.copyOff+h.copyCount*30u||w[3]>=h.end||w[4]>7u||w[5]==0u||w[6]==0u||w[7]!=fnv)return false;
 if((w[4]&2u)!=0u){CimCompressedMaterial m;if(!cimCompressedMaterialHeader(raw,ivec2(0),w[3],m)||m.width!=w[1]||m.height!=w[2]||m.end>h.end-w[3])return false;}
 else if(w[3]+w[1]*w[2]*5u>h.end)return false;
 t=CimItemTexture(w[1],w[2],w[3],w[4]);return true;
}
bool cimItemReadCopy(sampler2D raw,CimItemPage h,uint index,out CimItemCopy c){
 if(index>=h.copyCount)return false;uint w[6];uint fnv=0x811c9dc5u;for(uint i=0u;i<6u;i++){if(!cimItemWord(raw,h.copyOff+index*30u+i*5u,w[i]))return false;if(i<5u)fnv=(fnv^w[i])*0x01000193u;}
 if(w[0]!=index||w[1]==0u||w[1]>5u||w[2]<h.copyOff+h.copyCount*30u||w[2]+w[1]*15u>h.end||w[3]==0u||w[4]!=0u||w[5]!=fnv)return false;c=CimItemCopy(w[1],w[2]);return true;
}
bool cimItemCopyOffset(sampler2D raw,CimItemCopy c,uint index,out vec3 v){
 if(index>=c.count)return false;uvec3 w;for(uint i=0u;i<3u;i++)if(!cimItemWord(raw,c.off+index*15u+i*5u,w[int(i)]))return false;v=uintBitsToFloat(w);return cimItemFinite(v)&&all(lessThanEqual(abs(v),vec3(16)));
}
bool cimItemReadVertex(sampler2D raw,CimItemPage h,CimItemProgram p,uint index,out CimItemVertex v){
 if(index>=p.count)return false;uint w[8];for(uint i=0u;i<8u;i++)if(!cimItemWord(raw,p.off+index*40u+i*5u,w[i]))return false;
 vec3 xyz=uintBitsToFloat(uvec3(w[1],w[2],w[3]));vec2 uv=uintBitsToFloat(uvec2(w[5],w[6]));if(w[0]>=h.texCount||!cimItemFinite(xyz)||any(lessThan(xyz,p.lo))||any(greaterThan(xyz,p.hi))||any(isnan(uv))||any(isinf(uv))||any(lessThan(uv,vec2(0)))||any(greaterThan(uv,vec2(1)))||(w[7]>>24u)>15u)return false;
 v=CimItemVertex(w[0],w[4],w[7],xyz,uv);return true;
}
bool cimItemReadEntity(sampler2D raw,CimItemPage h,uint index,out CimItemEntity e){
 if(index>=h.count)return false;uint w[40];uint fnv=0x811c9dc5u;for(uint i=0u;i<40u;i++){if(!cimItemWord(raw,h.rowOff+index*200u+i*5u,w[i]))return false;if(i<39u)fnv=(fnv^w[i])*0x01000193u;}
 if(w[0]==0u||w[1]>=h.progCount||w[2]>=h.copyCount||w[3]==0u||w[3]>99u||w[4]==0u||w[4]>5u||w[5]>3u||w[6]>0x7fffffffu||w[9]>0x00f000f0u||(w[9]&0xff0fff0fu)!=0u||w[10]==0u||w[11]==0u||w[12]==0u||w[39]!=fnv||any(notEqual(uvec4(w[17],w[18],w[19],w[20]),h.life)))return false;
 for(uint i=33u;i<39u;i++)if(w[i]!=0u)return false; // held mode only: no inferred target lifetime clock
 float partial=uintBitsToFloat(w[7]),bob=uintBitsToFloat(w[8]);ivec3 pi=ivec3(w[21],w[22],w[23]),ci=ivec3(w[27],w[28],w[29]);vec3 pf=uintBitsToFloat(uvec3(w[24],w[25],w[26])),cf=uintBitsToFloat(uvec3(w[30],w[31],w[32]));
 if(isnan(partial)||isinf(partial)||partial<0.||partial>1.||isnan(bob)||isinf(bob)||!cimItemFinite(pf)||!cimItemFinite(cf)||any(lessThan(pf,vec3(0)))||any(greaterThanEqual(pf,vec3(1)))||any(lessThan(cf,vec3(0)))||any(greaterThanEqual(cf,vec3(1)))||any(greaterThan(abs(pi),ivec3(30000000)))||any(greaterThan(abs(ci),ivec3(30000000))))return false;
 uvec4 identity=uvec4(w[13],w[14],w[15],w[16]);if(all(equal(identity,uvec4(0))))return false;
 e=CimItemEntity(w[0],w[1],w[2],w[3],w[4],w[9],w[10],w[11],w[12],int(w[6]),partial,bob,(w[5]&1u)!=0u,(w[5]&2u)!=0u,identity,pi,ci,pf,cf,w[33]);return true;
}
vec4 cimItemColorBits(uint w){return vec4(uvec4(w,w>>8u,w>>16u,w>>24u)&255u)/255.;}
bool cimItemSampleTexture(sampler2D raw,CimItemTexture t,vec2 uv,out vec4 color){uvec2 xy=uvec2(clamp(floor(uv*vec2(t.width,t.height)),vec2(0),vec2(t.width-1u,t.height-1u)));uint w;if((t.flags&2u)!=0u){CimCompressedMaterial m;if(!cimCompressedMaterialHeader(raw,ivec2(0),t.pixelOff,m)||!cimCompressedMaterialPixel(raw,ivec2(0),m,xy,w))return false;}
 else if(!cimItemWord(raw,t.pixelOff+5u*(xy.y*t.width+xy.x),w))return false;color=cimItemColorBits(w);return true;}
bool cimItemHeldPose(CimItemEntity e,CimItemProgram p,ivec3 cameraI,vec3 cameraF,out CimRawItemPose pose){
 ivec3 pd=e.prevI-cameraI,cd=e.currI-cameraI;if(any(greaterThan(abs(pd),ivec3(32768)))||any(greaterThan(abs(cd),ivec3(32768))))return false;
 vec3 prev=vec3(pd)+e.prevF+cameraF,curr=vec3(cd)+e.currF+cameraF;
 return cimEvaluateRawItemPoseStock(e.runtimeZero,e.age,e.partial,e.bobPhase,e.shouldBob,p.scaleY,prev,curr,pose);
}
