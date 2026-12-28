#version 330
#extension GL_ARB_separate_shader_objects : require

uniform sampler2D RawSampler;
uniform sampler2D BlurredSampler;
uniform sampler2D DepthSampler;

layout(std140) uniform SamplerInfo {
    vec2 OutSize;
    vec2 RawSize;
    vec2 BlurredSize;
    vec2 DepthSize;
};
layout(std140) uniform PonderComposeConfig {
    float DepthLow;
    float DepthHigh;
    float BackgroundGain;
    float Diagnostic;
    float BackgroundBias;
};
layout(location = 0) in vec2 texCoord;
layout(location = 0) out vec4 fragColor;

void main() {
    ivec2 size = textureSize(RawSampler, 0);
    ivec2 p = clamp(ivec2(texCoord * vec2(size)), ivec2(0), size - 1);
    vec4 raw = texelFetch(RawSampler, p, 0);
    float z = texelFetch(DepthSampler, p, 0).r;
    bool board = z >= DepthLow && z <= DepthHigh;
    if (Diagnostic > 0.5) {
        // Explicit validation view only; never the production UI.
        fragColor = board ? vec4(1,0,1,1) : vec4(vec3(clamp(z,0.0,1.0)),1);
    } else {
        vec4 back = texelFetch(BlurredSampler, p, 0);
        fragColor = board ? raw : vec4(back.rgb * BackgroundGain + vec3(BackgroundBias), back.a);
    }
}
