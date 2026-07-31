// 26.1.2: fog 数据委托 MC FogRenderer 的 Fog UBO（vec4 FogColor + 6 floats，无 FogShape）。
// 布局与 net.minecraft.client.renderer.fog.FogRenderer 的 FOG_UBO_SIZE 一致（40 字节）。
layout(std140) uniform Fog {
    vec4 FogColor;
    float FogEnvironmentalStart;
    float FogEnvironmentalEnd;
    float FogRenderDistanceStart;
    float FogRenderDistanceEnd;
    float FogSkyEnd;
    float FogCloudsEnd;
};

// 顶点着色器输出的双距离（x=球形/environmental，y=圆柱/render distance）
// flw_fogDistances 由 Flywheel 填充，fragment 阶段可用
vec2 flw_fogDistances;
