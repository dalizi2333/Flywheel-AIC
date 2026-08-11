#moj_import <flywheel:internal/packed_material.glsl>

// PLAN_IRIS_EMBEDDING.md: 嵌入点版 common.frag（AIC 原版改造）。
// 差异：去掉 diffuse/colorizer/wavelet/depth import——pack 展开源自带同名函数
// （mellow 的 lib），重复定义冲突；diffuse 用 iris_compat.frag 内联的 clrwl_ 前缀版。
// _FLW_OIT 段（OIT_EMBED_FIX_PLAN F3）：linear_depth/tented_blue_noise/小波函数由编译链
// 注入的 iris/wavelet.glsl 提供（OIT 变体才注入）；OIT 各阶段输出由编译链在 main 之后
// 注入的 _clrwl_post_shader 组件承载（depth_range 写 _flw_depthRange_out、collect 写
// _flw_coeffs{i}{d}、evaluate 原地改写 pack out）——本文件不再承载 OIT 输出/_flw_main。

// optimize discard usage
#if defined(GL_ARB_conservative_depth) && defined(_FLW_USE_DISCARD)
layout (depth_greater) out float gl_FragDepth;
#endif

#ifdef _FLW_CRUMBLING
uniform sampler2D _flw_crumblingTex;

in vec2 _flw_crumblingTexCoord;
#endif

#ifdef _FLW_DEBUG
flat in uvec2 _flw_ids;
#endif

// OIT_EMBED_FIX_PLAN F3：OIT 输出不再由本文件的 _flw_main 承载（嵌入路径从不调用
// _flw_main——运行期入口为 instancing_main.frag main → _clrwl_main）。OIT 各阶段输出
// 改由编译链注入的 _clrwl_post_shader 组件声明/写入（depth_range 的 _flw_depthRange_out、
// collect 的 _flw_coeffs{i}{d}、evaluate 直接改写 pack out）。原 _flw_main 及其 OIT 段
// 为死代码，已移除。

float _flw_diffuseFactor() {
    if (flw_material.cardinalLightingMode == 2u) {
        return clrwl_diffuseFromLightDirections(flw_vertexNormal);
    } else if (flw_material.cardinalLightingMode == 1u) {
        if (flw_constantAmbientLight == 1u) {
            return clrwl_diffuseNether(flw_vertexNormal);
        } else {
            return clrwl_diffuse(flw_vertexNormal);
        }
    } else {
        return 1.;
    }
}
