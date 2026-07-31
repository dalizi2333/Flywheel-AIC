// 26.1.2: 与 MC FogRenderer 的 Fog UBO 布局一致（vec4 FogColor + 6 floats，40 字节，无 FogShape）。
// 数据由 MC FogRenderer 写入环形缓冲，Flywheel 每帧将 RenderSystem.getShaderFog() 绑定到 FOG_INDEX。
layout(std140) uniform Fog {
    vec4 FogColor;
    float FogEnvironmentalStart;
    float FogEnvironmentalEnd;
    float FogRenderDistanceStart;
    float FogRenderDistanceEnd;
    float FogSkyEnd;
    float FogCloudsEnd;
};

float flw_linearFogValue(float vertexDistance, float fogStart, float fogEnd) {
    if (vertexDistance <= fogStart) {
        return 0.0;
    } else if (vertexDistance >= fogEnd) {
        return 1.0;
    }
    return (vertexDistance - fogStart) / (fogEnd - fogStart);
}

float flw_totalFogValue(float sphericalDistance, float cylindricalDistance) {
    return max(
        flw_linearFogValue(sphericalDistance, FogEnvironmentalStart, FogEnvironmentalEnd),
        flw_linearFogValue(cylindricalDistance, FogRenderDistanceStart, FogRenderDistanceEnd)
    );
}
