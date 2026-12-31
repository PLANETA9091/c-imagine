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

// Source native exact getter program selected by original loaded renderer
// hierarchy. Base radius is static source renderer field, not computed shadow.
bool cimEntityNativeShadowRadiusProgram(uint z,uint program,float base,float sourceScale,bool sourceBaby,out float radius){
 if(z!=0u||program>2u||!cimSourceEntityFinite(base)||base<0.||base>32.||!cimSourceEntityFinite(sourceScale)||sourceScale<=0.||sourceScale>32.)return false;
 radius=base;
 if(program>=1u)radius=cimSourceRoundStock(z,radius*sourceScale);
 if(program==2u)radius=cimSourceRoundStock(z,radius*(sourceBaby?.5:1.));
 radius=min(radius,32.);return radius>0.;
}
// Output near-source shadow layer for ordinary source world receiver candidate.
// Coordinates rebased at integer camera origin (no large absolute floats).
// Source original d64 -> GPU f32 relative arithmetic is admitted for UNORM8
// alpha only when conservative interval does not cross a quantization boundary.
// Source renderer digest/receiver shapes/source depth/source batch order remain
// independently required; this helper does not enable a post effect.
bool cimEntityNativeShadowReceiverLocal(uint z,vec3 casterCurrentCamera,vec3 casterInterpolatedAnchor,vec3 cameraFrac,
 float radius,float rendererStrength,float ambient,CimNativeEntityShadowReceiver r,
 bool sourceExactNativeShapeBounds,bool sourceBoundedRawPositionSplit,bool sourceExactNativeSearchMembership,
 vec3 rayOriginAnchor,vec3 rayDirection,out float hitT,out vec2 shadowUV,out uint alphaByte,out vec2 receiverUV){
 if(z!=0u||!cimSourceEntityFinite(radius)||radius<=0.||radius>32.||
 !cimSourceEntityFinite(rendererStrength)||rendererStrength<=0.||rendererStrength>1.||
 !cimSourceEntityFinite(ambient)||ambient<0.||ambient>1.||
 any(isnan(casterCurrentCamera))||any(isinf(casterCurrentCamera))||any(greaterThan(abs(casterCurrentCamera),vec3(16.)))||
 any(isnan(casterInterpolatedAnchor))||any(isinf(casterInterpolatedAnchor))||any(greaterThan(abs(casterInterpolatedAnchor),vec3(33.)))||
 any(isnan(cameraFrac))||any(isinf(cameraFrac))||any(lessThan(cameraFrac,vec3(0)))||any(greaterThanEqual(cameraFrac,vec3(1)))||
 !sourceExactNativeShapeBounds||!sourceBoundedRawPositionSplit||!r.sourceRenderVisible||!r.sourceCollisionFull||!r.sourceShapeKnown||r.rawSky>15u||r.rawBlock>15u||r.sourceSkyDarken>15u||
 any(lessThan(r.shapeLo,vec3(0)))||any(greaterThan(r.shapeHi,vec3(1)))||
 any(greaterThanEqual(r.shapeLo.xz,r.shapeHi.xz))||r.shapeLo.y>r.shapeHi.y||abs(rayDirection.y)<1.e-12)return false;
 uint sky=r.rawSky>r.sourceSkyDarken?r.rawSky-r.sourceSkyDarken:0u,brightness=max(sky,r.rawBlock);if(brightness<=3u)return false;
 float strength=cimSourceRoundStock(z,cimSourceRoundStock(z,1.-dot(casterCurrentCamera,casterCurrentCamera)/256.)*rendererStrength);
 if(strength<=0.00004)return false;
 float vr=min(strength/.5,radius);vec3 fLo=casterInterpolatedAnchor-vec3(radius,vr,radius),fHi=casterInterpolatedAnchor+vec3(radius,0.,radius);
 ivec3 cell=r.cell;ivec3 lo=ivec3(floor(fLo)),hi=ivec3(floor(fHi));
 if(any(lessThan(cell,lo))||any(greaterThan(cell,hi)))return false;
 // At exact native search-boundary values the raw integer cell inclusion can
 // change under f32 uncertainty; reject unless external exact source interval
 // confirms source membership. Here only admit non-ambiguous interior cells.
 for(int i=0;i<3;i++){
  if(!sourceExactNativeSearchMembership&&cell[i]==lo[i]&&abs(fLo[i]-round(fLo[i]))<.00004)return false;
  if(!sourceExactNativeSearchMembership&&cell[i]==hi[i]&&abs(fHi[i]-round(fHi[i]))<.00004)return false;
 }
 float rawAlpha=cimSourceRoundStock(z,strength-cimSourceRoundStock(z,(casterInterpolatedAnchor.y-float(cell.y))*.5));
 rawAlpha=cimSourceRoundStock(z,cimSourceRoundStock(z,rawAlpha*.5)*cimEntityNativeShadowBrightness(z,brightness,ambient));
 float scaled=rawAlpha*255.;
 // Conservative 0.01-byte interval for bounded native source split/raw
 // f32 arithmetic, excludes all source quantization ambiguities.
 if(scaled<=.01||scaled>=254.99||abs(scaled-round(scaled))<=.01)return false;
 alphaByte=uint(floor(scaled));
 float plane=float(cell.y)+r.shapeLo.y;hitT=(plane-rayOriginAnchor.y)/rayDirection.y;if(hitT<=0.)return false;
 vec3 hit=rayOriginAnchor+rayDirection*hitT;vec2 local=hit.xz-vec2(cell.xz);
 if(any(lessThan(local,r.shapeLo.xz))||any(greaterThan(local,r.shapeHi.xz)))return false;
 receiverUV=(local-r.shapeLo.xz)/(r.shapeHi.xz-r.shapeLo.xz);
 shadowUV=clamp(vec2(.5)-(hit.xz-casterInterpolatedAnchor.xz)/(2.*radius),vec2(0),vec2(1));return true;
}
float cimEntityNativeShadowVertexDistance(vec3 p,uint fogShape){return fogShape==0u?length(p):max(length(p.xz),abs(p.y));}
float cimEntityNativeShadowQuadDistance(vec2 uv,vec4 cornerFogDistance){
 // Original source native receiver quad 0=minX/minZ, 1=minX/maxZ,
 // 2=maxX/maxZ, 3=maxX/minZ; original native indexed diagonal 0--2.
 if(uv.x<=uv.y)return dot(vec3(1.-uv.y,uv.y-uv.x,uv.x),cornerFogDistance.xyz);
 return dot(vec3(1.-uv.x,uv.y,uv.x-uv.y),cornerFogDistance.xzw);
}
bool cimEntityNativeShadowSourceFragment(uint alphaByte,float originalAlpha,float vertexDistance,float fogStart,float fogEnd,vec4 fogColor,vec4 colorModulator,out vec4 shadow){
 if(alphaByte>255u||!cimSourceEntityFinite(originalAlpha)||originalAlpha<0.||originalAlpha>1.||!cimSourceEntityFinite(vertexDistance)||!cimSourceEntityFinite(fogStart)||!cimSourceEntityFinite(fogEnd)||fogEnd<=fogStart||any(isnan(fogColor))||any(isinf(fogColor))||any(isnan(colorModulator))||any(isinf(colorModulator)))return false;
 shadow=vec4(0.,0.,0.,float(alphaByte)/255.*originalAlpha*colorModulator.a);
 if(vertexDistance>fogStart){float fog=vertexDistance<fogEnd?smoothstep(fogStart,fogEnd,vertexDistance):1.;shadow.rgb=mix(shadow.rgb,fogColor.rgb,fog*fogColor.a);}
 return true;
}
bool cimEntityNativeShadowSourceDepth(vec4 sourceShadowClip,float actualSourceDepth,bool sourceProjectionVerified,out bool visible){
 // Original source native LEQUAL, source forward depth, actual post
 // VIEW_OFFSET_Z_LAYERING model-view (not guessed target reverse-Z).
 if(!sourceProjectionVerified||any(isnan(sourceShadowClip))||any(isinf(sourceShadowClip))||sourceShadowClip.w<=0.||!cimSourceEntityFinite(actualSourceDepth)||actualSourceDepth<0.||actualSourceDepth>1.)return false;
 float d=sourceShadowClip.z/sourceShadowClip.w*.5+.5;if(d<0.||d>1.)return false;
 visible=d<=actualSourceDepth;return true;
}
vec4 cimEntityNativeShadowColorOnlyBlend(vec4 destination,vec4 sourceShadow){
 // Native source RGB SRC_ALPHA/ONE_MINUS_SRC_ALPHA, alpha
 // ONE/ONE_MINUS_SRC_ALPHA. No depth write. Caller preserves exact original
 // ordering/attachment format; overlay is not unconditionally applied.
 return sourceShadow*vec4(vec3(sourceShadow.a),1.)+destination*(1.-sourceShadow.a);
}
