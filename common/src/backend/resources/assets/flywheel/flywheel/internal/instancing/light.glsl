#include "flywheel:internal/light_lut.glsl"

// 26.1.2 C 组: 光照 texel buffer 统一 R8I（1 字节/texel），每个 uint32 由 4 个
// 8bit 分量位组装（掩码去符号位后移位拼接）。
uniform usamplerBuffer _flw_lightLut;
uniform usamplerBuffer _flw_lightSections;

uint _flw_texelToUint(int t) {
    int b0 = texelFetch(_flw_lightLut, t).r;
    int b1 = texelFetch(_flw_lightLut, t + 1).r;
    int b2 = texelFetch(_flw_lightLut, t + 2).r;
    int b3 = texelFetch(_flw_lightLut, t + 3).r;
    return uint(b0 & 0xFF) | (uint(b1 & 0xFF) << 8) | (uint(b2 & 0xFF) << 16) | (uint(b3 & 0xFF) << 24);
}

uint _flw_indexLut(uint index) {
    return _flw_texelToUint(int(index) * 4);
}

uint _flw_indexLight(uint index) {
    int t = int(index) * 4;
    int b0 = texelFetch(_flw_lightSections, t).r;
    int b1 = texelFetch(_flw_lightSections, t + 1).r;
    int b2 = texelFetch(_flw_lightSections, t + 2).r;
    int b3 = texelFetch(_flw_lightSections, t + 3).r;
    return uint(b0 & 0xFF) | (uint(b1 & 0xFF) << 8) | (uint(b2 & 0xFF) << 16) | (uint(b3 & 0xFF) << 24);
}
