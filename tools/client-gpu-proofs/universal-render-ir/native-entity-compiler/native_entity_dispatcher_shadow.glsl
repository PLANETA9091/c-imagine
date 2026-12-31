// Original native EntityRenderDispatcher.renderShadow / renderBlockShadow 1.21.1.
// Raw source entity position, native original shadow radius/strength program,
// source ground receiver original raw collision/render shape facts and raw
// sky/block light. Original source shadow material alpha, not a darkness hack.
// Target pass must preserve original depth test + color-only blend semantics.
// Current direct source residual proof 75/75 exact; full draw coverage unqualified.
struct CimNativeEntityShadowReceiver {
 ivec3 cell; // original shadow loop blockPos ABOVE receiver block
 vec3 shapeLo,shapeHi; // original source receiver getShape().bounds()
 uint rawSky,rawBlock,sourceSkyDarken;bool sourceRenderVisible,sourceCollisionFull,sourceShapeKnown;
};
float cimEntityNativeShadowBrightness(uint z,uint level,float ambient){
 float x=cimSourceRoundStock(z,float(level)/15.);
 float d=cimSourceRoundStock(z,x/cimSourceRoundStock(z,4.-cimSourceRoundStock(z,3.*x)));
 return cimSourceRoundStock(z,d+cimSourceRoundStock(z,ambient*cimSourceRoundStock(z,1.-d)));
}
bool cimEntityNativeShadowReceiverHit(uint z,vec3 casterCurrent,vec3 casterInterpolated,vec3 camera,float radius,float rendererStrength,float ambient,
 CimNativeEntityShadowReceiver r,vec3 rayOrigin,vec3 rayDirection,out float hitT,out vec2 shadowUV,out uint alphaByte){
 if(z!=0u||!cimSourceEntityFinite(radius)||radius<=0.||radius>32.||!cimSourceEntityFinite(rendererStrength)||rendererStrength<=0.||
    !cimSourceEntityFinite(ambient)||ambient<0.||ambient>1.||!r.sourceRenderVisible||!r.sourceCollisionFull||!r.sourceShapeKnown||
    r.rawSky>15u||r.rawBlock>15u||r.sourceSkyDarken>15u||any(greaterThan(r.shapeLo,r.shapeHi))||abs(rayDirection.y)<1.e-12)return false;
 uint sky=r.rawSky>r.sourceSkyDarken?r.rawSky-r.sourceSkyDarken:0u,brightness=max(sky,r.rawBlock);if(brightness<=3u)return false;
 // Original native source camera distance uses current entity position,
 // while actual shadow receiver geometry uses interpolated source position.
 vec3 d=casterCurrent-camera;float strength=cimSourceRoundStock(z,cimSourceRoundStock(z,1.-dot(d,d)/256.)*rendererStrength);if(strength<=0.)return false;
 float vertRange=min(strength/.5,radius);ivec3 cell=r.cell;
 ivec3 lo=ivec3(floor(casterInterpolated-vec3(radius,vertRange,radius))),hi=ivec3(floor(casterInterpolated+vec3(radius,0.,radius)));
 if(any(lessThan(cell,lo))||any(greaterThan(cell,hi)))return false;
 float rawAlpha=cimSourceRoundStock(z,strength-cimSourceRoundStock(z,(casterInterpolated.y-float(cell.y))*.5));
 rawAlpha=cimSourceRoundStock(z,cimSourceRoundStock(z,rawAlpha*.5)*cimEntityNativeShadowBrightness(z,brightness,ambient));if(rawAlpha<0.)return false;
 alphaByte=uint(floor(clamp(rawAlpha,0.,1.)*255.));
 float plane=float(cell.y)+r.shapeLo.y;hitT=(plane-rayOrigin.y)/rayDirection.y;if(hitT<=0.)return false;
 vec3 hit=rayOrigin+rayDirection*hitT;vec2 local=hit.xz-vec2(cell.xz);
 if(any(lessThan(local,r.shapeLo.xz))||any(greaterThan(local,r.shapeHi.xz)))return false;
 // Native dispatcher emits source UV ((-offset)/2/radius)+0.5,
 // texture shader clamps UV. Full color is original native texture black.
 vec2 off=hit.xz-casterInterpolated.xz;shadowUV=clamp(vec2(.5)-off/(2.*radius),vec2(0),vec2(1));return true;
}
float cimEntityNativeOriginalShadowAlpha(uint alphaByte,float originalSourceShadowTextureAlpha){return float(alphaByte)/255.*originalSourceShadowTextureAlpha;}
