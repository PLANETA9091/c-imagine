// One shared triangle/material operator, no additional geometry intersection.
// The vertex stage authenticated static and dynamic source page boundaries.
uint cimGikCTFaceToken(uint f){return ((f<4u?gk6.w:gk7.w)>>((f&3u)*8u))&255u;}
bool cimGikCTTriangleVisible(sampler2D raw,ivec2 o,CimIndexedMesh h,uint t){
 uint packedFace;if(t>=h.triangles||!cimOpticalWord(raw,o,h.end+80u+(t/2u)*6u,1u,packedFace)||packedFace>=56u)return false;
 uint bucket=packedFace>>3u;return bucket==6u||(cimGikCTFaceToken(bucket)&64u)==0u;
}
bool cimGikCTTriangleMaterial(sampler2D raw,ivec2 o,CimIndexedMesh h,uint triangle,uint slot,vec2 atlasUV,out vec4 rgba){
 rgba=vec4(0.);uint f,kind,mat;
 uint at=h.end+80u+(triangle/2u)*6u;
 if(triangle>=h.triangles||!cimOpticalWord(raw,o,at,1u,f)||(f&7u)>5u||
 !cimOpticalWord(raw,o,at+1u,1u,kind)||kind>1u||
 !cimOpticalWord(raw,o,at+2u,1u,mat))return false;
 uint token=cimGikCTFaceToken(f&7u);
 if(kind==0u){if(mat!=0u)return false;return cimIndexedMaterial(raw,o,h,slot,atlasUV,rgba);}
 if((token&128u)==0u)return cimIndexedMaterial(raw,o,h,slot,atlasUV,rgba);
 uint end=gk8.w>>16u,count=gk8.w&255u,dir=h.end+80u+(h.triangles/2u)*6u;
 if(slot>=h.materials||mat==0u||mat>count||dir+15u*count>end)return false;
 uint b,span,j=dir+15u*(mat-1u);
 if(!cimOpticalWord(raw,o,j+5u,5u,b)||!cimOpticalWord(raw,o,j+10u,5u,span)||b<dir+15u*count||b>end||span>end-b)return false;
 uint bounds[4];for(uint k=0u;k<4u;k++)if(!cimOpticalWord(raw,o,h.matTable+40u*slot+15u+5u*k,5u,bounds[k]))return false;
 vec2 lo=uintBitsToFloat(uvec2(bounds[0],bounds[1])),hi=uintBitsToFloat(uvec2(bounds[2],bounds[3]));
 if(any(isnan(lo))||any(isnan(hi))||any(isinf(lo))||any(isinf(hi))||any(lessThanEqual(hi,lo))||
 any(lessThan(atlasUV,lo-vec2(1.e-7)))||any(greaterThan(atlasUV,hi+vec2(1.e-7))))return false;
 return cimGikCTSampleSheet(raw,o,b,span,token&63u,clamp((atlasUV-lo)/(hi-lo),0.,1.),rgba);
}
