// Vertex-only original native item geometry pose bounds. Source bounds are
// exact from every original vertex, no max-of-minima or invented full cube.
bool cimItemProjectBounds(sampler2D raw,CimItemPage h,CimItemProgram p,CimItemCopy c,CimRawItemPose pose,vec3 basis,mat4 mvp,out vec4 bounds){
 vec2 lo=vec2(1.e20),hi=vec2(-1.e20);bool nearCross=false;
 for(uint cp=0u;cp<c.count;cp++){vec3 offset;if(!cimItemCopyOffset(raw,c,cp,offset))return false;for(int k=0;k<8;k++){vec3 gp=vec3((k&1)==0?p.lo.x:p.hi.x,(k&2)==0?p.lo.y:p.hi.y,(k&4)==0?p.lo.z:p.hi.z);vec4 clip=mvp*vec4(pose.worldPosition+vec3(0,pose.y,0)+cimStockItemApplyBasis(gp+offset,basis),1);if(clip.w<=.01){nearCross=true;continue;}vec2 q=clip.xy/clip.w;lo=min(lo,q);hi=max(hi,q);}}
 if(nearCross){bounds=vec4(-1.,-1.,1.,1.);return true;}if(hi.x< -1.||hi.y< -1.||lo.x>1.||lo.y>1.){bounds=vec4(2.,2.,-2.,-2.);return true;}bounds=vec4(clamp(lo-vec2(.0001),vec2(-1),vec2(1)),clamp(hi+vec2(.0001),vec2(-1),vec2(1)));return true;
}
