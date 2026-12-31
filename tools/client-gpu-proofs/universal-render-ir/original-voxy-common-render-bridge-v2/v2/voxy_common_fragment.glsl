// Bounded client-side acceleration over original native source geometry.
// Lighting uses the target stock lightmap as an explicitly diagnostic
// compatibility route; original source Voxy sky/fog/sampler and translucent
// composite remain separate admission gates. No final source pixels.
bool cimVoxyCommonSlab(vec3 lo,vec3 hi,vec3 ro,vec3 rd,float cap){
 float lower=0.00001,upper=cap;lo-=vec3(.000001);hi+=vec3(.000001);
 for(int i=0;i<3;i++){if(abs(rd[i])<1.e-12){if(ro[i]<lo[i]||ro[i]>hi[i])return false;}else{float a=(lo[i]-ro[i])/rd[i],b=(hi[i]-ro[i])/rd[i];lower=max(lower,min(a,b));upper=min(upper,max(a,b));if(lower>upper)return false;}}return true;
}
bool cimVoxyFindOriginalMaterial(CimVoxyCommonPage h,uint model,uint face,out CimVoxyFaceMaterial m){
 uint wanted=model*6u+face,lo=0u,hi=h.matCount;
 for(uint i=0u;i<8u&&lo<hi;i++){uint mid=(lo+hi)>>1u,k;if(!cimVoxyCommonWord(CIM_VOXY_COMMON_BANK+10u*mid,3u,k))return false;if(k<wanted)lo=mid+1u;else hi=mid;}
 uint k,at,size;uint p=CIM_VOXY_COMMON_BANK+10u*lo;
 if(lo>=h.matCount||!cimVoxyCommonWord(p,3u,k)||k!=wanted||!cimVoxyCommonWord(p+3u,4u,at)||!cimVoxyCommonWord(p+7u,3u,size)||at<CIM_VOXY_COMMON_BANK+10u*h.matCount||at>=h.colorOff||size>h.colorOff-at)return false;
 cimVoxyLocalMaterialBase=at;return cimVoxyFaceMaterialHeader(size,model,face,m);
}
struct CimVoxyCommonHit{float t;uint slot;vec4 rgba;uint light;uint face;bool shaded;};
bool cimVoxyCommonRayFace(CimVoxyCommonPage h,uint slot,vec3 ro,vec3 rd,vec3 rx,vec3 ry,inout bool found,inout CimVoxyCommonHit best){
 CimVoxyMeshPage m;m.count=h.quadCount;m.palette=h.palette;m.radixGroup=h.radixGroup;m.radixDigits=h.radixDigits;
 uvec2 raw;if(!cimVoxyMeshRawQuad(m,slot,raw))return false;CimVoxyPackedQuad q=cimDecodeOriginalVoxyQuad(raw,h.modelWidth==20u);
 if(!q.known||(h.group>=2u&&q.face!=h.group-2u))return false;
 uint axis=q.face>>1u;int normal=axis==0u?1:(axis==1u?2:0);
 if(abs(rd[normal])<1.e-12)return true;
 if(h.group>=2u&&((q.face&1u)==0u?rd[normal]<=0.:rd[normal]>=0.))return true;
 // Fast conservative local-cell/span bound BEFORE original material lookup.
 vec3 p=vec3(q.position),ext=cimVoxyFaceAxes(axis,vec2(q.span),1.);
 if(!cimVoxyCommonSlab(p-vec3(.000051),p+ext,ro,rd,best.t))return true;
 CimVoxyFaceMaterial mat;CimVoxyFaceGeometry g;
 if(!cimVoxyFindOriginalMaterial(h,q.model,q.face,mat)||!cimVoxyFaceBankGeometry(mat,q,g))return false;
 float t=(g.localOrigin[normal]-ro[normal])/rd[normal];
 if(t<.00001||t>best.t||(found&&t==best.t&&slot<best.slot))return true;
 vec3 rel=ro+rd*t-g.localOrigin;vec2 uv=axis==0u?rel.xz:(axis==1u?rel.xy:rel.yz);
 if(any(lessThan(uv,vec2(0)))||any(greaterThan(uv,g.tangentExtent)))return true;
 vec2 rep=g.sourceRepeatOrigin+uv,tile=trunc(rep);
 if(any(lessThan(tile,vec2(0)))||any(greaterThan(tile,vec2(q.span)-1.)))return true;
 vec2 fractUV=rep-tile;
 // Native source sampler is NEAREST_MIPMAP_LINEAR; calculate the same
 // repeat UV gradient from neighboring camera rays on this native face.
 // No per-mesh final image or source-generated shader approximation.
 if(abs(rx[normal])<1.e-12||abs(ry[normal])<1.e-12)return false;
 vec3 px=ro+rx*((g.localOrigin[normal]-ro[normal])/rx[normal])-g.localOrigin;
 vec3 py=ro+ry*((g.localOrigin[normal]-ro[normal])/ry[normal])-g.localOrigin;
 vec2 ux=axis==0u?px.xz:(axis==1u?px.xy:px.yz);
 vec2 uy=axis==0u?py.xz:(axis==1u?py.xy:py.yz);
 float rho=max(length((ux-uv)*16.),length((uy-uv)*16.));
 float lod=log2(max(rho,1.));vec4 rgba,base;
 if(!cimVoxyFaceBankTexel(mat,0u,ivec2(floor(fractUV*16.)),base))return false;
 if(g.alphaCutout&&base.a<=.1)return true;
 if(lod==0.)rgba=base;else if(!cimVoxyFaceBankSample(mat,fractUV,lod,rgba))return false;
 vec3 col=rgba.rgb;
 bool tint=g.tintMode==2u||(g.tintMode==1u&&abs(base.r-base.g)<.02&&abs(base.g-base.b)<.02);
 if(tint){
  uint c=g.sourceColorTint;
  if(g.biomeTint){
   cimVoxyLocalMaterialBase=h.colorOff;uint count;
   if(!cimVoxyColourHeader(h.colorSize,count)||!cimVoxyColourRawEntry(count,cimVoxyOriginalTintAddress(g,q),c))return false;
  }
  if(c==0xffffffffu)c=0u;
  col*=vec3((c>>16u)&255u,(c>>8u)&255u,c&255u)/255.;
 }
 best=CimVoxyCommonHit(t,slot,vec4(col,1.),q.light,q.face,g.shaded);found=true;return true;
}
bool cimVoxyCommonNearest(CimVoxyCommonPage h,vec3 ro,vec3 rd,vec3 rx,vec3 ry,out CimVoxyCommonHit hit){
 if(h.nodes==0u||h.nodes>63u||h.quadCount==0u||h.quadCount>128u||h.matCount==0u||h.matCount>h.quadCount||h.group==0u||h.group>7u)return false;
 uint stack[16];int n=1,visits=0;stack[0]=0u;bool found=false;hit=CimVoxyCommonHit(1.e20,0u,vec4(0),0u,0u,false);
 while(n>0){
  if(++visits>63)return false;uint i=stack[--n],meta;vec3 lo,hi;
  if(!cimVoxyCommonNode(h,i,lo,hi,meta))return false;
  if(!cimVoxyCommonSlab(lo,hi,ro,rd,hit.t))continue;
  if((meta&65536u)!=0u){uint first=meta&255u,count=1u+((meta>>8u)&3u);
   if(first>=h.quadCount||count>h.quadCount-first)return false;
   for(uint j=0u;j<count;j++){uint slot;if(!cimVoxyCommonWord(h.ordOff+first+j,1u,slot)||slot>=h.quadCount||!cimVoxyCommonRayFace(h,slot,ro,rd,rx,ry,found,hit))return false;}
  }else{uint l=meta&255u,r=(meta>>8u)&255u;if(l<=i||r<=i||l>=h.nodes||r>=h.nodes||n>14)return false;stack[n++]=r;stack[n++]=l;}
 }
 return found;
}
