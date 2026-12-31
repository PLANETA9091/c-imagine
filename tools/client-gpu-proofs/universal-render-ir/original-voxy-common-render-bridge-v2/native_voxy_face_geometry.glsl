// Typed original packed-face geometry consumer. Coordinates are derived from
// Voxy's already-produced native quad and model face record: no world mesher.
// Expose geometry/repetition only; original sampler/tint/light pipeline remains
// a separate exact source compatibility obligation.
struct CimVoxyFaceGeometry {vec3 localOrigin;vec2 tangentExtent;vec2 sourceRepeatOrigin;uint axis;uint tintMode;bool alphaCutout;bool shaded;bool translucent;bool biomeTint;uint sourceColorTint;uint sourceCustomId;};
vec3 cimVoxyFaceAxes(uint axis,vec2 tangent,float normal){
 if(axis==0u)return vec3(tangent.x,normal,tangent.y);
 if(axis==1u)return vec3(tangent,normal);
 return vec3(normal,tangent);
}
bool cimVoxyDecodeFaceGeometry(CimVoxyPackedQuad q,uint fd,uint flags,uint color,uint custom,out CimVoxyFaceGeometry g){
 if(!q.known||fd==0xffffffffu)return false;
 uvec2 low=uvec2(fd&15u,(fd>>8u)&15u),high=uvec2(1u+((fd>>4u)&15u),1u+((fd>>12u)&15u));
 if(any(lessThanEqual(high,low)))return false;
 vec2 start=vec2(low)*(1.0/16.0)-vec2(0.00005),end=vec2(high)*(1.0/16.0);
 uint rawDepth=(fd>>16u)&63u;float d=float(rawDepth==63u?64u:rawDepth)/64.0;
 g.axis=q.face>>1u;
 g.localOrigin=vec3(q.position)+cimVoxyFaceAxes(g.axis,start,(q.face&1u)==0u?d:1.0-d);
 g.tangentExtent=vec2(q.span)-vec2(1.0)+(end-start);
 g.sourceRepeatOrigin=start;
 g.tintMode=(fd>>24u)&3u;
 g.alphaCutout=((fd&(1u<<22u))!=0u)||((fd&(1u<<23u))!=0u&&any(greaterThan(q.span,uvec2(1u))));
 g.shaded=(flags&8u)!=0u;g.translucent=(flags&4u)!=0u;g.biomeTint=(flags&2u)!=0u;g.sourceColorTint=color;g.sourceCustomId=custom;
 return true;
}
bool cimVoxyMaterialFaceGeometry(CimVoxyMaterialPage h,CimVoxyPackedQuad q,out CimVoxyFaceGeometry g){
 uint fd,flags,col,cu;
 return q.model==h.model&&q.face<6u&&cimVoxyMaterialRawWord(h,q.face,fd)&&cimVoxyMaterialRawWord(h,6u,flags)&&cimVoxyMaterialRawWord(h,7u,col)&&cimVoxyMaterialRawWord(h,8u,cu)&&cimVoxyDecodeFaceGeometry(q,fd,flags,col,cu,g);
}
vec3 cimVoxyFaceCornerRelative(CimVoxySectionKey key,CimVoxyFaceGeometry g,ivec3 cameraInteger,vec3 cameraFraction,uint nativeCorner){
 vec2 selector=vec2((nativeCorner>>1u)&1u,nativeCorner&1u);
 float scale=float(1u<<key.level);
 return vec3(cimOriginalVoxySectionBlockOrigin(key)-cameraInteger)+(g.localOrigin+cimVoxyFaceAxes(g.axis,g.tangentExtent*selector,0.0))*scale-cameraFraction;
}
vec2 cimVoxyFaceRepeatUV(CimVoxyFaceGeometry g,uint nativeCorner){
 return g.sourceRepeatOrigin+g.tangentExtent*vec2((nativeCorner>>1u)&1u,nativeCorner&1u);
}
uint cimVoxyOriginalTintAddress(CimVoxyFaceGeometry g,CimVoxyPackedQuad q){return g.sourceColorTint+q.biome;}
