// Shared native source CT sheet format ABI2: exact RGBA8 palette + packed
// tile-row dictionaries. Material selection is an independent raw vertex operation.
// Current sampling is nearest level-zero only, as admitted by GIK.
bool cimGikCTPackedRead(sampler2D raw,ivec2 origin,uint base,uint end,uint table,uint radix,uint count,uint symbols,uint index,out uint value){
 value=0u;if(radix<1u||count<1u||count>8u||symbols<1u||symbols>4u||table>end)return false;
 radix=max(2u,radix);uint at=table+(index/count)*symbols,v;
 if(at>end||symbols>end-at||!cimOpticalWord(raw,origin,base+at,symbols,v))return false;
 uint shift=count-1u-index%count;
 for(uint i=0u;i<shift;i++)v/=radix;
 value=v%radix;return true;
}
bool cimGikCTSampleSheet(sampler2D raw,ivec2 origin,uint base,uint span,uint tile,vec2 sourceTileUV,out vec4 rgba){
 rgba=vec4(0.);if(base>15600u||span>15600u-base||span<64u)return false;
 uint h[16];for(uint i=0u;i<16u;i++)if(!cimOpticalWord(raw,origin,base+4u*i,4u,h[i]))return false;
 uint grid=h[2],tw=h[3],th=h[4],nc=h[5],nr=h[6],cg=h[7],cw=h[8],rg=h[9],rw=h[10],stride=h[11],rb=h[12],refb=h[13],end=h[14];
 if(h[0]!=0x435453u||h[1]!=2u||h[15]!=0u||grid==0u||grid>8u||tw==0u||tw>128u||th==0u||th>128u||
 tile>=grid*grid||nc==0u||nr==0u||cg==0u||cg>8u||cw==0u||cw>4u||rg==0u||rg>8u||rw==0u||rw>4u||
 end!=span||nc>(end-64u)/5u||rb!=64u+nc*5u||stride!=((tw+cg-1u)/cg)*cw||
 nr>(end-rb)/stride||refb!=rb+nr*stride||end!=refb+((grid*grid*th+rg-1u)/rg)*rw||
 any(isnan(sourceTileUV))||any(isinf(sourceTileUV))||
 any(lessThan(sourceTileUV,vec2(0.)))||any(greaterThan(sourceTileUV,vec2(1.))))return false;
 uvec2 xy=min(uvec2(sourceTileUV*vec2(tw,th)),uvec2(tw-1u,th-1u));
 uint row,color,word;
 if(!cimGikCTPackedRead(raw,origin,base,end,refb,nr,rg,rw,tile*th+xy.y,row)||row>=nr||
 !cimGikCTPackedRead(raw,origin,base,end,rb+row*stride,nc,cg,cw,xy.x,color)||color>=nc||
 !cimOpticalWord(raw,origin,base+64u+color*5u,5u,word))return false;
 rgba=vec4(uvec4(word&255u,(word>>8u)&255u,(word>>16u)&255u,word>>24u))/255.;return true;
}
