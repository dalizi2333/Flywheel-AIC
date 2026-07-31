vec4 linearFog(vec4 color, float distance, float fogStart, float fogEnd, vec4 fogColor) {
    if (distance <= fogStart) {
        return color;
    }

    float fogValue = distance < fogEnd ? smoothstep(fogStart, fogEnd, distance) : 1.0;
    return vec4(mix(color.rgb, fogColor.rgb, fogValue * fogColor.a), color.a);
}

vec4 flw_fogFilter(vec4 color) {
    // 26.1.2: MC 双距离雾（environmental 球形 + render distance 圆柱），字段来自 MC Fog UBO
    float fogValue = flw_totalFogValue(flw_fogDistances.x, flw_fogDistances.y);
    return vec4(mix(color.rgb, FogColor.rgb, fogValue * FogColor.a), color.a);
}
