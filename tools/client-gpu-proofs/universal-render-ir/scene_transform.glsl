// Generic shared scene transform candidate (GLSL330).
// Inputs come from admitted source pose + authoritative clock, not a per-mod
// animation curve. Position integer anchors are subtracted before float
// conversion; local geometry and pivot must share explicit rebased origin.
// Source-native precision/interpolation/lighting/visibility qualification is
// independent. Do not silently run this on arbitrary custom pipelines.
const uint CIM_SCENE_SLERP=1u,CIM_SCENE_NLERP=2u,CIM_SCENE_HELD=3u;
struct CimScenePoseInput {
    ivec3 positionInteger;
    vec3 positionFraction;
    vec4 rotation; // xyz,w normalized
    vec3 scale;
    vec3 pivotRebased;
};
struct CimScenePose {vec3 translation;vec4 rotation;vec3 scale;vec3 pivot;};
bool cimFinite3(vec3 a){return !any(isnan(a))&&!any(isinf(a));}
bool cimFinite4(vec4 a){return !any(isnan(a))&&!any(isinf(a));}
vec4 cimSceneQuatInterpolation(vec4 a,vec4 b,float phase,uint rule) {
    if(rule==CIM_SCENE_HELD)return a;
    float d=dot(a,b);
    if(d<0.0){b=-b;d=-d;}
    if(rule==CIM_SCENE_NLERP||d>0.9995)return normalize(mix(a,b,phase));
    float theta=acos(clamp(d,-1.0,1.0));float den=sin(theta);
    return normalize((sin((1.0-phase)*theta)*a+sin(phase*theta)*b)/den);
}
bool cimSceneInputValid(CimScenePoseInput x){
    return cimFinite3(x.positionFraction)&&all(greaterThanEqual(x.positionFraction,vec3(0)))&&all(lessThanEqual(x.positionFraction,vec3(1)))&&
           cimFinite4(x.rotation)&&abs(dot(x.rotation,x.rotation)-1.0)<0.0001&&cimFinite3(x.scale)&&all(greaterThan(x.scale,vec3(0)))&&
           cimFinite3(x.pivotRebased)&&all(lessThanEqual(abs(x.pivotRebased),vec3(32768)));
}
bool cimScenePrepare(CimScenePoseInput a,CimScenePoseInput b,ivec3 parentOriginInteger,vec3 parentOriginFraction,float phase,uint rule,float maxPhase,out CimScenePose result){
    if(!cimSceneInputValid(a)||!cimSceneInputValid(b)||!cimFinite3(parentOriginFraction)||
       isnan(phase)||isnan(maxPhase)||isinf(maxPhase)||maxPhase<1.0||phase<0.0||phase>maxPhase||(phase>1.0&&rule!=CIM_SCENE_NLERP)||(rule!=CIM_SCENE_SLERP&&rule!=CIM_SCENE_NLERP&&rule!=CIM_SCENE_HELD))return false;
    // The calling manifest proves signed subtraction cannot overflow.
    ivec3 da=a.positionInteger-parentOriginInteger,db=b.positionInteger-parentOriginInteger;
    if(any(greaterThan(abs(da),ivec3(32768)))||any(greaterThan(abs(db),ivec3(32768))))return false;
    float t=rule==CIM_SCENE_HELD?0.0:phase;
    result.translation=mix(vec3(da)+a.positionFraction,vec3(db)+b.positionFraction,t)-parentOriginFraction;
    result.rotation=cimSceneQuatInterpolation(normalize(a.rotation),normalize(b.rotation),t,rule);
    result.scale=mix(a.scale,b.scale,t); result.pivot=mix(a.pivotRebased,b.pivotRebased,t);
    return cimFinite3(result.translation)&&cimFinite4(result.rotation)&&cimFinite3(result.pivot)&&cimFinite3(result.scale)&&all(greaterThan(result.scale,vec3(0)));
}
bool cimScenePrepare(CimScenePoseInput a,CimScenePoseInput b,ivec3 parentOriginInteger,vec3 parentOriginFraction,float phase,uint rule,out CimScenePose result){
    return cimScenePrepare(a,b,parentOriginInteger,parentOriginFraction,phase,rule,1.0,result);
}
vec3 cimSceneRotate(vec4 q,vec3 p){vec3 t=2.0*cross(q.xyz,p);return p+q.w*t+cross(q.xyz,t);}
vec3 cimScenePoint(CimScenePose p,vec3 localRebased){
    // Translation * rotation * scale * translation(-pivot).
    return p.translation+cimSceneRotate(p.rotation,(localRebased-p.pivot)*p.scale);
}
// Caller applies each admitted node child->parent, then normalizes at the root.
// Source light coordinates, exact normal shading, face culling remain separate.
vec3 cimSceneNormal(CimScenePose p,vec3 n){return cimSceneRotate(p.rotation,n/p.scale);}

// Explicit raw quaternion matrix operation. Some native source wire codecs
// widen f32 quaternion components to binary64 without renormalizing them;
// source baked matrix is not the same operation as normalized point rotation.
// Only a proven native raw-basis program may invoke these helpers.
vec3 cimSceneRawMatrixBasis(vec4 q,vec3 p){
    vec3 u=q.xyz;float w=q.w;
    return (w*w-dot(u,u))*p+2.0*u*dot(u,p)+2.0*w*cross(u,p);
}
bool cimSceneRawHeldPoint(CimScenePoseInput p,ivec3 parentOriginInteger,vec3 parentOriginFraction,vec3 localRebased,out vec3 result){
    if(!cimSceneInputValid(p)||abs(dot(p.rotation,p.rotation)-1.0)>0.0000002||!cimFinite3(parentOriginFraction))return false;
    ivec3 d=p.positionInteger-parentOriginInteger;
    if(any(greaterThan(abs(d),ivec3(32768))))return false;
    vec3 translation=vec3(d)+p.positionFraction-parentOriginFraction;
    result=translation+cimSceneRawMatrixBasis(p.rotation,(localRebased-p.pivotRebased)*p.scale);
    return cimFinite3(result);
}
vec3 cimSceneRawMatrixNormal(CimScenePoseInput p,vec3 n){
    float normSq=dot(p.rotation,p.rotation);
    return cimSceneRawMatrixBasis(p.rotation,n/p.scale)/(normSq*normSq);
}
