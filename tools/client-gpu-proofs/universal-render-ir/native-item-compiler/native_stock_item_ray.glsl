// Generic native original entity_cutout geometry ray path, no final server frame mesh.
// First private qualification uses actual source texture alpha/depth and target-native lightmap,
// NOT a certified original source material/light/fog parity claim. Original source light
// directions and exact source-era item shader receipt separate.
struct CimItemRayHit {float t;vec4 rgba;uint light;uint alias;uint layer;};
bool cimItemSlab(vec3 lo,vec3 hi,vec3 ro,vec3 rd,float cap){float a0=.00001,a1=cap;lo-=vec3(.000001);hi+=vec3(.000001);for(int k=0;k<3;k++){if(abs(rd[k])<1.e-12){if(ro[k]<lo[k]||ro[k]>hi[k])return false;}else{float a=(lo[k]-ro[k])/rd[k],b=(hi[k]-ro[k])/rd[k];a0=max(a0,min(a,b));a1=min(a1,max(a,b));if(a1<a0)return false;}}return true;}
bool cimItemTriangle(vec3 ro,vec3 rd,vec3 a,vec3 b,vec3 c,float cap,out vec3 tuv){vec3 e1=b-a,e2=c-a,p=cross(rd,e2);float det=dot(e1,p);if(det<=1.e-12)return false;float inv=1./det;vec3 s=ro-a;float u=dot(s,p)*inv;if(u<0.||u>1.)return false;vec3 q=cross(s,e1);float v=dot(rd,q)*inv;if(v<0.||u+v>1.)return false;float t=dot(e2,q)*inv;if(t<.00001||t>cap)return false;tuv=vec3(t,u,v);return true;}
vec3 cimItemLightDir0,cimItemLightDir1;float cimItemSourceGray;
int cimItemSignedByte(uint v){return int((v&255u)<<24u)>>24;}
vec4 cimItemLitVertex(CimItemVertex v,vec3 basis,uint layer){
 vec3 raw=vec3(cimItemSignedByte(v.normal),cimItemSignedByte(v.normal>>8u),cimItemSignedByte(v.normal>>16u))/127.;
 vec3 n=vec3(ivec3(clamp(cimStockItemApplyBasis(raw,basis),vec3(-1),vec3(1))*127.))/127.;
 float l0=max(0.,dot(cimItemLightDir0,n)),l1=max(0.,dot(cimItemLightDir1,n)),lit=min(1.,(l0+l1)*.6+.4);
 vec4 rgba=cimItemColorBits(v.color);vec4 baked=vec4(rgba.rgb*lit,rgba.a);return baked;
}
bool cimItemOriginalVertexLight(CimItemVertex v,out vec3 rgb){
 uint bl=v.normal>>24u;if(bl==0u){rgb=vec3(cimItemSourceGray);return true;}
 uvec4 l;if(!cimSourceLightmapTexel(ivec2(int(bl),15),cimItemRawLightRecipe,l))return false;
 rgb=vec3(l.rgb)/255.;return true;
}
bool cimItemRayCandidate(sampler2D raw,CimItemPage h,CimItemVertex v[4],uvec3 ids,vec3 tuv,uint light,uint alias,uint layer,vec3 basis,inout CimItemRayHit best){
 if(v[int(ids.x)].sprite!=v[int(ids.y)].sprite||v[int(ids.x)].sprite!=v[int(ids.z)].sprite)return false;vec3 w=vec3(1.-tuv.y-tuv.z,tuv.y,tuv.z);vec2 uv=v[int(ids.x)].uv*w.x+v[int(ids.y)].uv*w.y+v[int(ids.z)].uv*w.z;vec4 b0=cimItemLitVertex(v[int(ids.x)],basis,layer),b1=cimItemLitVertex(v[int(ids.y)],basis,layer),b2=cimItemLitVertex(v[int(ids.z)],basis,layer);vec3 l0,l1,l2;if(!cimItemOriginalVertexLight(v[int(ids.x)],l0)||!cimItemOriginalVertexLight(v[int(ids.y)],l1)||!cimItemOriginalVertexLight(v[int(ids.z)],l2))return false;if(layer==2u){b0.rgb*=l0;b1.rgb*=l1;b2.rgb*=l2;}vec4 baked=b0*w.x+b1*w.y+b2*w.z;
 CimItemTexture src;vec4 tex;if(!cimItemReadTexture(raw,h,v[int(ids.x)].sprite,src)||!cimItemSampleTexture(raw,src,uv,tex))return false;if(layer==2u&&((src.flags&4u)==0u||(v[int(ids.x)].color>>24u)!=255u||(v[int(ids.y)].color>>24u)!=255u||(v[int(ids.z)].color>>24u)!=255u||(tex.a!=0.&&tex.a!=1.)))return false;vec4 rgba=tex*baked;if(layer==1u)rgba.rgb*=l0*w.x+l1*w.y+l2*w.z;if(rgba.a<.1)return true;best=CimItemRayHit(tuv.x,rgba,light,alias,layer);return true;
}
bool cimItemRayEntity(sampler2D raw,CimItemPage h,CimItemEntity e,CimItemProgram p,CimItemCopy c,vec4 pose,vec3 basis,vec3 ro,vec3 rd,inout CimItemRayHit best){
 if(c.count!=e.copies)return false;vec3 localRo=cimStockItemInverseBasis(ro-pose.xyz,basis),localRd=cimStockItemInverseBasis(rd,basis);
 for(uint cp=0u;cp<c.count;cp++){vec3 offset;if(!cimItemCopyOffset(raw,c,cp,offset))return false;vec3 r=localRo-offset;if(!cimItemSlab(p.lo,p.hi,r,localRd,best.t))continue;
  for(uint q=0u;q<p.count;q+=4u){CimItemVertex v[4];for(uint k=0u;k<4u;k++)if(!cimItemReadVertex(raw,h,p,q+k,v[int(k)]))return false;
   vec3 tuv;float cap=best.t;if(cimItemTriangle(r,localRd,v[0].pos,v[1].pos,v[2].pos,cap,tuv)&&!cimItemRayCandidate(raw,h,v,uvec3(0,1,2),tuv,e.light,e.alias,p.layer,basis,best))return false;
   cap=best.t;if(cimItemTriangle(r,localRd,v[2].pos,v[3].pos,v[0].pos,cap,tuv)&&!cimItemRayCandidate(raw,h,v,uvec3(2,3,0),tuv,e.light,e.alias,p.layer,basis,best))return false;
  }
 }
 return true;
}
// NDC screen bounds encoded as 16bit normalized endpoints, expanded conservatively.
uvec2 cimItemPackScreen(vec4 r){if(any(greaterThan(r.xy,r.zw)))return uvec2(0xffffffffu);uvec2 lo=uvec2(clamp(floor((r.xy*.5+.5)*65535.)-1.,vec2(0),vec2(65535))),hi=uvec2(clamp(ceil((r.zw*.5+.5)*65535.)+1.,vec2(0),vec2(65535)));return uvec2(lo.x|(lo.y<<16u),hi.x|(hi.y<<16u));}
bool cimItemInScreen(vec2 ndc,uvec2 packedRect){if(all(equal(packedRect,uvec2(0xffffffffu))))return false;vec2 p=(ndc*.5+.5)*65535.;uvec2 lo=uvec2(packedRect.x&65535u,packedRect.x>>16u),hi=uvec2(packedRect.y&65535u,packedRect.y>>16u);return all(greaterThanEqual(p,vec2(lo)))&&all(lessThanEqual(p,vec2(hi)));}
