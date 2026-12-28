#version 330
#extension GL_ARB_separate_shader_objects : require

// Scope: private CIM tutorial depth band only. No replacement world/core shader.
uniform sampler2D InSampler;
uniform sampler2D DepthSampler;

layout(std140) uniform SamplerInfo {
    vec2 OutSize;
    vec2 InSize;
    vec2 DepthSize;
};
layout(std140) uniform PonderBlurConfig {
    vec2 Axis;
    float DepthLow;
    float DepthHigh;
};
layout(location = 0) in vec2 texCoord;
layout(location = 0) out vec4 fragColor;

bool board(float z) {
    return z >= DepthLow && z <= DepthHigh;
}

void main() {
    ivec2 size = textureSize(InSampler, 0);
    ivec2 p = clamp(ivec2(texCoord * vec2(size)), ivec2(0), size - 1);
    // Seven symmetric taps, sampled on the original depth mask. A virtual
    // foreground pixel never pollutes the world blur at a silhouette edge.
    const float w[7] = float[7](0.047,0.091,0.158,0.208,0.158,0.091,0.047);
    vec4 sum = vec4(0.0);
    float weight = 0.0;
    for (int i = -3; i <= 3; ++i) {
        ivec2 q = clamp(p + ivec2(Axis * float(i * 2)), ivec2(0), size - 1);
        float z = texelFetch(DepthSampler, q, 0).r;
        if (!board(z)) {
            sum += texelFetch(InSampler, q, 0) * w[i + 3];
            weight += w[i + 3];
        }
    }
    fragColor = weight > 0.0 ? sum / weight : texelFetch(InSampler, p, 0);
}
