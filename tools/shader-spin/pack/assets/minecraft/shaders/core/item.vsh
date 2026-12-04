#version 330
#extension GL_ARB_separate_shader_objects : require

#include <minecraft:light.glsl>
#include <minecraft:fog.glsl>
#include <minecraft:dynamictransforms.glsl>
#include <minecraft:projection.glsl>
#include <minecraft:sample_lightmap.glsl>
#include <minecraft:globals.glsl>

// cimtest (universal-render stage 3): test override of the 26.3 vanilla core/item.vsh.
//
// Stage 3 live check 2. Facts this shader relies on (javap of the 26.3 client jar):
// - Position is CPU-posed: VertexConsumer.putBakedQuad runs pose.pose().transformPosition on
//   each quad vertex, so Position is in the display's pose space, not item-local.
// - ModelViewMat is RenderSystem.getModelViewMatrixCopy() (global camera view, no per-item
//   pose). ModelOffset is NO_OFFSET = (0,0,0) for item draws (DynamicGpuData.writeTransform).
//   So no per-draw uniform gives the item's pivot.
// - DisplayRenderer.ItemDisplayRenderer.submitInner rotates the pose by PI about Y before the
//   item is submitted, so baked offsets are the model offsets with X and Z negated. The
//   vertex Normal is posed the same way.
// - Vertex order per face is FaceInfo.fromFacing (vanilla table), so for stream corner k the
//   model corner signs (sx, sz) are known from the face direction alone. gl_VertexID & 3 is
//   taken as k (quads are consecutive, four vertices each). The 26.3 renderer compiles GLSL to
//   SPIR-V with Vulkan semantics (renderpearl GlslCompiler), so the builtin is gl_VertexIndex,
//   not gl_VertexID (the first live run failed with "gl_VertexID undeclared").
//
// LIVE CHECK 2 (26.3 client, 2026-12-04): the marked shaft turns in place. Over 5.45 s the
// marked bounding-box centre moved by sd 1.6 px (x) and 1.4 px (y), the unmarked control
// did not move, and the silhouette width fit gives |omega| 192 deg/s. No GLSL errors in the
// log. See the design doc section "Stage 3 live check 2".
//
// Marked vertices (colour equal to the marker RGB (254,1,2)) are rotated about the vertical
// axis through the box centre by angle = radians(7200 * CIM_SPIN_RPM * GameTime), i.e. 6 * RPM
// degrees per second. The box centre is (0.5, *, 0.5) in model units, half extents
// CIM_HALF_X = 6/16 and CIM_HALF_Z = 2/16 (the shaft element is x 2..14, z 6..10 of 16).
// Each vertex moves by (R - I) * offset, with offset = its baked offset from the pivot, so the
// result is a rigid spin about the shaft's own axis. All other vertices take the vanilla path.
const vec3 CIM_SPIN_MARKER = vec3(254.0, 1.0, 2.0) / 255.0;
const float CIM_SPIN_RPM = 32.0;
const float CIM_HALF_X = 6.0 / 16.0;
const float CIM_HALF_Z = 2.0 / 16.0;

// Model-space corner signs (sx, sz) for vanilla FaceInfo faces (0 down, 1 up, 2 north,
// 3 south, 4 west, 5 east) and stream corner k (0..3), indexed face * 4 + k.
const vec2 CIM_CORNER_SIGNS[24] = vec2[24](
    vec2(-1.0,  1.0), vec2(-1.0, -1.0), vec2( 1.0, -1.0), vec2( 1.0,  1.0),
    vec2(-1.0, -1.0), vec2(-1.0,  1.0), vec2( 1.0,  1.0), vec2( 1.0, -1.0),
    vec2( 1.0, -1.0), vec2( 1.0, -1.0), vec2(-1.0, -1.0), vec2(-1.0, -1.0),
    vec2(-1.0,  1.0), vec2(-1.0,  1.0), vec2( 1.0,  1.0), vec2( 1.0,  1.0),
    vec2(-1.0, -1.0), vec2(-1.0, -1.0), vec2(-1.0,  1.0), vec2(-1.0,  1.0),
    vec2( 1.0,  1.0), vec2( 1.0,  1.0), vec2( 1.0, -1.0), vec2( 1.0, -1.0)
);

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
        // Model-space face direction from the baked normal (X and Z negated by the PI flip).
        vec3 nModel = vec3(-Normal.x, Normal.y, -Normal.z);
        int face;
        if (abs(nModel.y) > 0.5) {
            face = nModel.y < 0.0 ? 0 : 1;
        } else if (abs(nModel.z) > 0.5) {
            face = nModel.z < 0.0 ? 2 : 3;
        } else {
            face = nModel.x < 0.0 ? 4 : 5;
        }
        int cimCorner = gl_VertexIndex & 3;
        vec2 cimSigns = CIM_CORNER_SIGNS[face * 4 + cimCorner];
        // Baked offset from the pivot: model offset (sx * hx, 0, sz * hz) with X and Z negated.
        vec3 cimOffset = vec3(-cimSigns.x * CIM_HALF_X, 0.0, -cimSigns.y * CIM_HALF_Z);
        float cimAngle = radians(7200.0 * CIM_SPIN_RPM * GameTime);
        float cimC = cos(cimAngle);
        float cimS = sin(cimAngle);
        vec3 cimRotated = vec3(cimC * cimOffset.x + cimS * cimOffset.z, 0.0, -cimS * cimOffset.x + cimC * cimOffset.z);
        spinPos = Position + (cimRotated - cimOffset);
        spinNormal = vec3(cimC * Normal.x + cimS * Normal.z, Normal.y, -cimS * Normal.x + cimC * Normal.z);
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
