#ifndef CIM_NATIVE_POST_DEPTH_V1
#define CIM_NATIVE_POST_DEPTH_V1
/* A stock 26.3 TargetInput use_depth_buffer=true binds this sampled window
 * depth. It is not the original mod's depth space, and is never writable here.
 * No assumed near/far, FOV, clip range, camera transform, or source geometry. */
bool cimNativePostDepthValid(float d) {
    return d >= 0.0 && d <= 1.0; // also rejects NaN and infinity
}
vec4 cimNativePackDepth(float sampledDepth) {
    uint b = floatBitsToUint(sampledDepth);
    return vec4(uvec4(b & 255u, (b >> 8u) & 255u,
        (b >> 16u) & 255u, b >> 24u)) / 255.0;
}
uint cimNativeUnpackWord(vec4 normalizedRGBA8) {
    uvec4 b = uvec4(round(clamp(normalizedRGBA8, 0.0, 1.0) * 255.0));
    return b.x | (b.y << 8u) | (b.z << 16u) | (b.w << 24u);
}
bool cimNativeReadDepth(sampler2D depthTex, ivec2 pixel, out float d) {
    d = 0.0;
    ivec2 extent = textureSize(depthTex, 0);
    if (any(lessThan(pixel, ivec2(0))) || any(greaterThanEqual(pixel, extent))) return false;
    d = texelFetch(depthTex, pixel, 0).r;
    return cimNativePostDepthValid(d);
}
/* Optional adapter only when a caller has an exact, same-frame camera/projection
 * binding AND the corresponding source ray and depth layer have been qualified.
 * A normalized clear depth is a valid framebuffer sample, not proof of surface
 * geometry. Raw depth alone cannot distinguish a valid far-plane hit. ndcXY
 * belongs to a certified pixel center; caller owns the viewport convention. */
bool cimNativeReprojectDepth(bool sameFrameProjectionBound,
    bool sameNativeViewRayAndSceneLayerBound, bool targetSurfaceDepthQualified,
    float targetWindowDepth, vec2 targetNdcXY,
    mat4 inverseTargetProjection, bool targetZeroToOne,
    mat4 sourceViewFromTargetView, mat4 sourceProjection,
    bool sourceZeroToOne, out float sourceWindowDepth) {
    sourceWindowDepth = 0.0;
    if (!sameFrameProjectionBound || !sameNativeViewRayAndSceneLayerBound ||
        !targetSurfaceDepthQualified || !cimNativePostDepthValid(targetWindowDepth) ||
        any(isnan(targetNdcXY)) || any(isinf(targetNdcXY)) ||
        any(greaterThan(abs(targetNdcXY), vec2(1.0)))) return false;
    float z = targetZeroToOne ? targetWindowDepth : targetWindowDepth * 2.0 - 1.0;
    vec4 targetH = inverseTargetProjection * vec4(targetNdcXY,z,1.0);
    if (any(isnan(targetH)) || any(isinf(targetH)) || targetH.w == 0.0) return false;
    vec4 sourceH = sourceProjection * (sourceViewFromTargetView * (targetH / targetH.w));
    if (any(isnan(sourceH)) || any(isinf(sourceH)) || sourceH.w <= 0.0) return false;
    float sourceNdc = sourceH.z / sourceH.w;
    sourceWindowDepth = sourceZeroToOne ? sourceNdc : sourceNdc * 0.5 + 0.5;
    return cimNativePostDepthValid(sourceWindowDepth);
}
/* Only use an original source clear value when an independent same-frame
 * visibility witness certifies that neither source nor target ray has a hit. */
bool cimNativeMapKnownClearDepth(bool boundBothRaysEmpty, float originalClearDepth,
    out float sourceWindowDepth) {
    sourceWindowDepth = 0.0;
    if (!boundBothRaysEmpty || !cimNativePostDepthValid(originalClearDepth)) return false;
    sourceWindowDepth = originalClearDepth;
    return true;
}
#endif
