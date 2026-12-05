#version 330
#extension GL_ARB_separate_shader_objects : require

#include <minecraft:light.glsl>
#include <minecraft:fog.glsl>
#include <minecraft:dynamictransforms.glsl>
#include <minecraft:projection.glsl>
#include <minecraft:sample_lightmap.glsl>

layout(location = 0) in vec3 Position;
layout(location = 1) in vec4 Color;
layout(location = 2) in vec2 UV0;
layout(location = 3) in ivec2 UV1;
layout(location = 4) in ivec2 UV2;
#ifdef GLINT_SPECIAL
layout(location = 5) in vec2 UV3;
#endif
layout(location = 6) in vec3 Normal;

#ifndef OIT_ALPHA_ONLY
uniform sampler2D Sampler1;
uniform sampler2D Sampler2;

layout(location = 0) out float sphericalVertexDistance;
layout(location = 1) out float cylindricalVertexDistance;
#endif
layout(location = 2) out vec4 vertexColor;
#ifndef OIT_ALPHA_ONLY
layout(location = 3) out vec4 lightMapColor;
layout(location = 4) out vec4 overlayColor;
#endif

layout(location = 5) out vec2 texCoord0;
#ifdef GLINT
layout(location = 6) out vec2 texCoordGlint;
#endif

#ifndef OIT_ALPHA_ONLY
layout(location = 7) flat out int cimPortSlot;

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
#endif

void main() {
#ifndef OIT_ALPHA_ONLY
    cimPortSlot = 0;
    {
        int cimPortMR = int(Color.r * 255.0 + 0.5);
        int cimPortMG = int(Color.g * 255.0 + 0.5);
        if (cimPortMR == 0xE8 && (cimPortMG & 15) == 5) {
            if ((cimPortMG >> 4) == 1) { cimPortSlot = 1; cimPort_vs_1(); return; }
        }
    }
#endif
    gl_Position = ProjMat * ModelViewMat * vec4(Position, 1.0);

    #ifndef OIT_ALPHA_ONLY
    sphericalVertexDistance = fog_spherical_distance(Position);
    cylindricalVertexDistance = fog_cylindrical_distance(Position);
    #endif
    vertexColor = minecraft_mix_light(Light0_Direction, Light1_Direction, Normal, Color);
    #ifndef OIT_ALPHA_ONLY
    lightMapColor = sample_lightmap(Sampler2, UV2);
    overlayColor = texelFetch(Sampler1, UV1, 0);
    #endif

    texCoord0 = UV0;
    #ifdef GLINT
    #ifdef GLINT_SPECIAL
    texCoordGlint = (TextureMat * vec4(UV3, 0.0, 1.0)).xy;
    #else
    texCoordGlint = (TextureMat * vec4(UV0, 0.0, 1.0)).xy;
    #endif
    #endif
}
