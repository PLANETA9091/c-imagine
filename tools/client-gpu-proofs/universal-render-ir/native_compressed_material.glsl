// Generic exact source original native RGBA random access. Requires shared
// cimOpticalWord/cimOpticalSymbol actual native palette decoder. Header
// validated once per material/cluster vertex prepass when possible; this
// helper is shared by all material programs, not a CT-specific texture.
struct CimCompressedMaterial {
 uint base;uint width;uint height;uint codec;uint colors;uint colorWidth;
 uint paletteOff;uint blockW;uint blockH;uint blockCount;uint blockRefWidth;
 uint dictOff;uint indexOff;uint end;
};
bool cimCompressedMaterialHeader(sampler2D raw,ivec2 origin,uint base,out CimCompressedMaterial m){
 if(base>16384u-80u)return false;
 uint v[16],hash=0x811c9dc5u;
 for(uint i=0u;i<16u;i++){
  if(!cimOpticalWord(raw,origin,base+5u*i,5u,v[i]))return false;
  if(i<15u)hash=(hash^v[i])*0x01000193u;
 }
 if(v[0]!=0x43494d54u||v[1]!=1u||v[15]!=hash||v[2]==0u||v[3]==0u||v[2]>2048u||v[3]>2048u||v[4]>2u||v[14]>16384u-base||v[14]<80u)return false;
 m=CimCompressedMaterial(base,v[2],v[3],v[4],v[5],v[6],v[7],v[8],v[9],v[10],v[11],v[12],v[13],v[14]);
 if(m.codec==0u)return m.indexOff==80u&&m.width*m.height<=(m.end-m.indexOff)/5u&&80u+5u*m.width*m.height==m.end;
 if(m.colors==0u||m.colorWidth<1u||m.colorWidth>3u||m.paletteOff!=80u||m.colors>(m.end-m.paletteOff)/5u||m.indexOff>m.end)return false;
 uint colorCapacity=m.colorWidth==1u?192u:(m.colorWidth==2u?36864u:7077888u);
 if(m.colors>colorCapacity)return false;
 uint pEnd=m.paletteOff+5u*m.colors;
 if(m.codec==1u)return m.indexOff==pEnd&&m.width*m.height<=(m.end-m.indexOff)/m.colorWidth&&m.indexOff+m.colorWidth*m.width*m.height==m.end;
 if(m.blockW==0u||m.blockH==0u||m.blockW>32u||m.blockH>32u||m.blockCount==0u||m.blockRefWidth<1u||m.blockRefWidth>3u||m.dictOff!=pEnd||m.indexOff<m.dictOff)return false;
 uint refCapacity=m.blockRefWidth==1u?192u:(m.blockRefWidth==2u?36864u:7077888u);
 if(m.blockCount>refCapacity)return false;
 uint blockSize=m.blockW*m.blockH;
 if(m.blockCount>(m.indexOff-m.dictOff)/(blockSize*m.colorWidth)||m.indexOff!=m.dictOff+blockSize*m.blockCount*m.colorWidth)return false;
 uint gw=(m.width+m.blockW-1u)/m.blockW,gh=(m.height+m.blockH-1u)/m.blockH;
 return gw*gh<=(m.end-m.indexOff)/m.blockRefWidth&&m.indexOff+gw*gh*m.blockRefWidth==m.end;
}
bool cimCompressedMaterialPixel(sampler2D raw,ivec2 origin,CimCompressedMaterial m,uvec2 uv,out uint rgba){
 if(uv.x>=m.width||uv.y>=m.height)return false;
 if(m.codec==0u)return cimOpticalWord(raw,origin,m.base+m.indexOff+5u*(uv.y*m.width+uv.x),5u,rgba);
 uint color;
 if(m.codec==1u){
  if(!cimOpticalWord(raw,origin,m.base+m.indexOff+m.colorWidth*(uv.y*m.width+uv.x),m.colorWidth,color))return false;
 }else if(m.codec==2u){
  uint gw=(m.width+m.blockW-1u)/m.blockW,ix=(uv.y/m.blockH)*gw+uv.x/m.blockW,ref;
  if(!cimOpticalWord(raw,origin,m.base+m.indexOff+ix*m.blockRefWidth,m.blockRefWidth,ref)||ref>=m.blockCount)return false;
  uint pi=ref*m.blockW*m.blockH+(uv.y%m.blockH)*m.blockW+uv.x%m.blockW;
  if(!cimOpticalWord(raw,origin,m.base+m.dictOff+m.colorWidth*pi,m.colorWidth,color))return false;
 }else return false;
 if(color>=m.colors)return false;
 return cimOpticalWord(raw,origin,m.base+m.paletteOff+5u*color,5u,rgba);
}
vec4 cimCompressedRGBA(uint v){return vec4(float(v&255u),float((v>>8u)&255u),float((v>>16u)&255u),float(v>>24u))/255.;}
