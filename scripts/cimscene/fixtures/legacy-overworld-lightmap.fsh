#version 330
#extension GL_ARB_separate_shader_objects : require

// Experimental classic Overworld light response. All inputs are real
// engine illumination levels, sky environment, and dynamic effect uniforms.
// Not a fitted model, camera correction, screenshot, or color table.
layout(std140) uniform LightmapInfo {
    float SkyFactor;
    float BlockFactor;
    float NightVisionFactor;
    float DarknessScale;
    float BossOverlayWorldDarkeningFactor;
    float BrightnessFactor;
    vec3 BlockLightTint;
    vec3 SkyLightColor;
    vec3 AmbientColor;
    vec3 NightVisionColor;
} lightmapInfo;

layout(location = 0) in vec2 texCoord;
layout(location = 0) out vec4 fragColor;

float brightness(float level) {
    return level / (4.0 - 3.0 * level);
}

void main() {
    float b = floor(texCoord.x * 16.0) / 15.0;
    float s = floor(texCoord.y * 16.0) / 15.0;
    float block = brightness(b) * (lightmapInfo.BlockFactor + 0.1);
    float green = block * ((block * 0.6 + 0.4) * 0.6 + 0.4);
    float blue = block * (block * block * 0.6 + 0.4);
    vec3 color = vec3(block,green,blue);
    color += lightmapInfo.SkyLightColor * (brightness(s) * lightmapInfo.SkyFactor);
    color = mix(color, vec3(0.75), 0.04);
    color = mix(color, color * vec3(0.7,0.6,0.6), lightmapInfo.BossOverlayWorldDarkeningFactor);
    float peak = max(max(color.r,color.g),color.b);
    if (peak > 0.0 && peak < 1.0) {
        color = mix(color,color / peak,lightmapInfo.NightVisionFactor);
    }
    color = clamp(color - vec3(lightmapInfo.DarknessScale),0.0,1.0);
    vec3 inverse = 1.0 - color;
    vec3 gamma = 1.0 - inverse*inverse*inverse*inverse;
    color = mix(color,gamma,lightmapInfo.BrightnessFactor);
    color = clamp(mix(color,vec3(0.75),0.04),0.0,1.0);
    // The old CPU-generated light texture truncates to 8-bit channels.
    fragColor = vec4(floor(color * 255.0) / 255.0, 1.0);
}
