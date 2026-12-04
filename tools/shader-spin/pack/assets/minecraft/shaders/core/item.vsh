#version 330
#extension GL_ARB_separate_shader_objects : require

#include <minecraft:light.glsl>
#include <minecraft:fog.glsl>
#include <minecraft:dynamictransforms.glsl>
#include <minecraft:projection.glsl>
#include <minecraft:sample_lightmap.glsl>
#include <minecraft:globals.glsl>

// cimtest (universal-render stage 3): test override of the 26.3 vanilla core/item.vsh.
// Vertices whose raw colour equals the marker RGB (254,1,2) are rotated about the
// vertical axis through CIM_SPIN_CENTER by angle = radians(7200 * CIM_SPIN_RPM * GameTime).
// GameTime is world ticks / 24000 plus partialTick, so the angle is 6 * RPM degrees per
// second. All other vertices take the unchanged vanilla path.
//
// LIVE CHECK RESULT (2026-12-04, 26.3 client): this does NOT spin the shaft in place.
// With the pivot CIM_SPIN_CENTER + ModelOffset (CIM_SPIN_CENTER = 0.5) the marked box was
// displaced across the screen while an unmarked control stayed still in the same frames.
// Other pivots (0.5 alone, 8.0, 0.0) also displaced the marked box; the control was not
// checked in those frames. See the "Stage 3 live check" section of the design doc.
const vec3 CIM_SPIN_MARKER = vec3(254.0, 1.0, 2.0) / 255.0;
const float CIM_SPIN_RPM = 32.0;
const vec3 CIM_SPIN_CENTER = vec3(0.5);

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

void main() {
    vec3 spinPos = Position;
    vec3 spinNormal = Normal;
    if (distance(Color.rgb, CIM_SPIN_MARKER) < 0.5 / 255.0) {
        float cimAngle = radians(7200.0 * CIM_SPIN_RPM * GameTime);
        float cimC = cos(cimAngle);
        float cimS = sin(cimAngle);
        vec3 pivot = CIM_SPIN_CENTER + ModelOffset;
        vec3 p = Position - pivot;
        spinPos = vec3(cimC * p.x + cimS * p.z, p.y, -cimS * p.x + cimC * p.z) + pivot;
        vec3 n = Normal;
        spinNormal = vec3(cimC * n.x + cimS * n.z, n.y, -cimS * n.x + cimC * n.z);
    }

    gl_Position = ProjMat * ModelViewMat * vec4(spinPos, 1.0);

    #ifndef OIT_ALPHA_ONLY
    sphericalVertexDistance = fog_spherical_distance(spinPos);
    cylindricalVertexDistance = fog_cylindrical_distance(spinPos);
    #endif
    vertexColor = minecraft_mix_light(Light0_Direction, Light1_Direction, spinNormal, Color);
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
