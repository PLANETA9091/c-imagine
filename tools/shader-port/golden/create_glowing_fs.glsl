
#include <minecraft:fog.glsl>

















vec4 cimPort_fs_1() {
    vec4 cimFragOut;
        vec4 color = texture(Sampler0, texCoord0) * vertexColor * ColorModulator;
    color *= lightMapColor;
    cimFragOut = apply_fog((color), sphericalVertexDistance, cylindricalVertexDistance, FogEnvironmentalStart, FogEnvironmentalEnd, FogRenderDistanceStart, FogRenderDistanceEnd, FogColor);
    return cimFragOut;
}
