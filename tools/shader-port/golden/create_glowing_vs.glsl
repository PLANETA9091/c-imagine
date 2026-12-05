
#include <minecraft:fog.glsl>























void cimPort_vs_1() {
    vec4 cimIn_Color = vec4(1.0);
    vec2 cimIn_UV1 = vec2(UV1);
    float cimOut_vertexDistance;
    vec4 cimOut_vertexColor;
    vec4 cimOut_lightMapColor;
    vec2 cimOut_texCoord0;
    vec2 cimOut_texCoord1;
    vec4 cimOut_normal;
    sphericalVertexDistance = fog_spherical_distance(Position);
    cylindricalVertexDistance = fog_cylindrical_distance(Position);
        gl_Position = ProjMat * ModelViewMat * vec4(Position, 1.0);

    cimOut_vertexDistance = fog_spherical_distance(Position);
    cimOut_vertexColor = cimIn_Color;
    cimOut_lightMapColor = texelFetch(Sampler2, UV2 / 16, 0);
    cimOut_texCoord0 = UV0;
    cimOut_texCoord1 = cimIn_UV1;
    cimOut_normal = ProjMat * ModelViewMat * vec4(Normal, 0.0);
    sphericalVertexDistance = cimOut_vertexDistance;
    vertexColor = cimOut_vertexColor;
    lightMapColor = cimOut_lightMapColor;
    texCoord0 = cimOut_texCoord0;
    overlayColor = vec4(0.0);
}
