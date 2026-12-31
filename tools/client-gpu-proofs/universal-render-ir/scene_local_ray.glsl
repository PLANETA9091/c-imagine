// Generic moving-scene inverse ray transforms. Needs scene_transform.glsl and
// native_quad_ray.glsl. World ray is in camera-relative native space, scene
// pivot and local coordinates rebased to the SAME scene-owned origin.
vec3 cimSceneInversePoint(CimScenePose p,vec3 worldRelative){
    vec4 inverseQ=vec4(-p.rotation.xyz,p.rotation.w);
    return cimSceneRotate(inverseQ,worldRelative-p.translation)/p.scale+p.pivot;
}
vec3 cimSceneInverseDirection(CimScenePose p,vec3 worldDirection){
    vec4 inverseQ=vec4(-p.rotation.xyz,p.rotation.w);
    return cimSceneRotate(inverseQ,worldDirection)/p.scale;
}
vec3 cimSceneRawInverseDirection(CimScenePoseInput p,vec3 worldDirection){
    vec4 inverseQ=vec4(-p.rotation.xyz,p.rotation.w);float normSq=dot(p.rotation,p.rotation);
    return cimSceneRawMatrixBasis(inverseQ,worldDirection)/(p.scale*(normSq*normSq));
}
// A ray parameter is preserved under the scene affine inverse. Do not normalize
// local direction: native world depth uses the same parameter, and nonuniform
// scale otherwise corrupts the nearest comparison.
bool cimSceneOriginalModelRay(sampler2D geometry,ivec2 gOrigin,sampler2D bvh,ivec2 bOrigin,
    CimScenePose pose,vec3 localCellOrigin,uint model,uint visibleFaces,vec3 worldRelativeOrigin,vec3 worldDir,
    float nearT,float farT,out CimOriginalRayHit hit){
    vec3 localOrigin=cimSceneInversePoint(pose,worldRelativeOrigin)-localCellOrigin;
    vec3 localDir=cimSceneInverseDirection(pose,worldDir);
    return cimNearestOriginalGeometry(geometry,gOrigin,bvh,bOrigin,model,visibleFaces,localOrigin,localDir,nearT,farT,hit);
}
