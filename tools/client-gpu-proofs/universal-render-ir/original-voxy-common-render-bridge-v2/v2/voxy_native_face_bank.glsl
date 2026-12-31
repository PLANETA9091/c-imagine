// Exact original source atlas mip face and available left/top gutters.
// Unknown original atlas-neighbor texels are index zero, never fake colors.
struct CimVoxyFaceMaterial {uint model;uint face;uint palette;uint radixGroup;uint radixDigits;};
bool cimVoxyFaceMaterialHeader(uint bodySize,uint model,uint face,out CimVoxyFaceMaterial h){
 uint magic[8]=uint[8](137u,42u,183u,63u,14u,109u,91u,157u),v;
 for(uint i=0u;i<8u;i++){if(!cimVoxyMaterialNumber(i,1u,v)||v!=magic[i])return false;}
 if(!cimVoxyMaterialNumber(8u,1u,v)||v!=1u||!cimVoxyMaterialNumber(9u,3u,h.model)||h.model!=model||!cimVoxyMaterialNumber(12u,1u,h.face)||h.face!=face||h.face>5u||!cimVoxyMaterialNumber(13u,3u,h.palette)||h.palette<2u||h.palette>405u||!cimVoxyMaterialNumber(16u,1u,h.radixGroup)||h.radixGroup==0u||h.radixGroup>31u||!cimVoxyMaterialNumber(17u,1u,h.radixDigits)||h.radixDigits==0u||h.radixDigits>4u||!cimVoxyMaterialNumber(18u,3u,v)||v!=404u)return false;
 for(uint i=21u;i<32u;i++){if(!cimVoxyMaterialNumber(i,1u,v)||v!=0u)return false;}
 uint cap=1u;for(uint i=0u;i<h.radixDigits;i++)cap*=192u;
 uint pow=1u;for(uint i=0u;i<h.radixGroup;i++){if(pow>cap/h.palette)return false;pow*=h.palette;}
 return 112u+5u*(h.palette-1u)+((404u+h.radixGroup-1u)/h.radixGroup)*h.radixDigits==bodySize;
}
bool cimVoxyFaceBankGeometry(CimVoxyFaceMaterial h,CimVoxyPackedQuad q,out CimVoxyFaceGeometry g){
 uint fd,flags,col,cu;
 return q.model==h.model&&q.face==h.face&&cimVoxyMaterialNumber(32u+5u*q.face,5u,fd)&&cimVoxyMaterialNumber(62u,5u,flags)&&cimVoxyMaterialNumber(67u,5u,col)&&cimVoxyMaterialNumber(72u,5u,cu)&&cimVoxyDecodeFaceGeometry(q,fd,flags,col,cu,g);
}
bool cimVoxyFaceBankTexel(CimVoxyFaceMaterial h,uint mip,ivec2 xy,out vec4 rgba){
 if(mip>3u)return false;int n=16>>int(mip);
 if(any(lessThan(xy,ivec2(-1)))||any(greaterThanEqual(xy,ivec2(n))))return false;
 uint offsets[4]=uint[4](0u,289u,370u,395u);
 uint pi=offsets[mip]+uint(xy.x+1+(xy.y+1)*(n+1)),group;
 uint end=112u+5u*(h.palette-1u);
 if(!cimVoxyMaterialNumber(end+(pi/h.radixGroup)*h.radixDigits,h.radixDigits,group))return false;
 uint pos=pi%h.radixGroup;for(uint j=pos+1u;j<h.radixGroup;j++)group/=h.palette;
 uint ix=group%h.palette;for(uint j=0u;j<=pos;j++)group/=h.palette;
 if(group!=0u||ix==0u)return false;
 uint w;if(!cimVoxyMaterialNumber(112u+5u*(ix-1u),5u,w))return false;
 rgba=vec4(uvec4(w,w>>8u,w>>16u,w>>24u)&255u)/255.;return true;
}
// Original actual ModelStore sampler contract: nearest texel in each mip,
// linear blend between mips, max visible source atlas mip 3. Source native
// hardware textureGrad derivative precision remains a target visual gate.
bool cimVoxyFaceBankSample(CimVoxyFaceMaterial m,vec2 uv,float lod,out vec4 c){
 float level=clamp(lod,0.,3.);uint a=uint(floor(level)),b=min(3u,a+1u);
 if(!cimVoxyFaceBankTexel(m,a,ivec2(floor(uv*float(16u>>a))),c))return false;
 float alpha=level-float(a);if(alpha==0.||a==b)return true;
 vec4 next;if(!cimVoxyFaceBankTexel(m,b,ivec2(floor(uv*float(16u>>b))),next))return false;
 c=mix(c,next,alpha);return true;
}
