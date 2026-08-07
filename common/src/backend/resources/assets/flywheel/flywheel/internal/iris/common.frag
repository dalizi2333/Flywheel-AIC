#moj_import <flywheel:internal/packed_material.glsl>

// PLAN_IRIS_EMBEDDING.md: 嵌入点版 common.frag（AIC 原版改造）。
// 差异：去掉 diffuse/colorizer/wavelet/depth import——pack 展开源自带同名函数
// （mellow 的 lib），重复定义冲突；diffuse 用 iris_compat.frag 内联的 clrwl_ 前缀版。
// _FLW_OIT 段：linear_depth/tented_blue_noise/小波函数由编译链注入的
// iris/wavelet.glsl 提供（OIT 变体才注入）；系数收集/评估由 IrisOitCollectComponent/
// IrisOitEvaluateComponent 按 pack 配置生成（P3 扩展路径：ranks/drawBuffers 参数化）。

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

#ifdef _FLW_OIT

#ifdef _FLW_DEPTH_RANGE

out vec2 _flw_depthRange_out;

#endif

#else

out vec4 _flw_outputColor;

#endif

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

void _flw_main() {
    flw_sampleColor = texture(flw_diffuseTex, flw_vertexTexCoord);
    flw_fragColor = flw_vertexColor * flw_sampleColor;
    flw_fragOverlay = flw_vertexOverlay;
    flw_fragLight = flw_vertexLight;

    flw_materialFragment();

    #ifdef _FLW_CRUMBLING
    vec4 crumblingSampleColor = texture(_flw_crumblingTex, _flw_crumblingTexCoord);

    // Make the crumbling overlay transparent when the fragment color after the material shader is transparent.
    flw_fragColor.rgb = crumblingSampleColor.rgb;
    flw_fragColor.a *= crumblingSampleColor.a;
    #endif

    flw_shaderLight();

    vec4 color = flw_fragColor;

    #ifdef _FLW_USE_DISCARD
    if (flw_discardPredicate(color)) {
        discard;
    }
    #endif

    float diffuseFactor = _flw_diffuseFactor();
    color.rgb *= diffuseFactor;

    if (flw_material.useOverlay) {
        vec4 overlayColor = texelFetch(flw_overlayTex, flw_fragOverlay, 0);
        color.rgb = mix(overlayColor.rgb, color.rgb, overlayColor.a);
    }

    vec4 lightColor = vec4(1.);
    if (flw_material.useLight) {
        lightColor = texture(flw_lightTex, clamp(flw_fragLight, 0.5 / 16.0, 15.5 / 16.0));
        color *= lightColor;
    }

    #ifdef _FLW_DEBUG
    switch (_flw_debugMode) {
        case 1u:
        color = vec4(flw_vertexNormal * .5 + .5, 1.);
        break;
        case 2u:
        color = vec4(flw_vertexTexCoord, 0., 1.);
        break;
        case 3u:
        color = vec4(vec2((flw_fragLight * 15.0 + 0.5) / 16.), 0., 1.);
        break;
        case 4u:
        color = lightColor;
        break;
        case 5u:
        color = vec4(flw_fragOverlay / 16., 0., 1.);
        break;
        case 6u:
        color = vec4(vec3(diffuseFactor), 1.);
        break;
    }
    #endif

    color = flw_fogFilter(color);

    #ifdef _FLW_OIT

    float linearDepth = linear_depth();
    #ifdef _FLW_DEPTH_RANGE

    // Pad the depth by some unbalanced epsilons because minecraft has a lot of single-quad tranparency.
    // The unbalance means our fragment will be considered closer to the screen in the normalization,
    // which helps prevent unnecessary noise as it'll be closer to the edge of our tent function.
    _flw_depthRange_out = vec2(-linearDepth + 1e-5, linearDepth + 1e-2);
    #endif

    #ifdef _FLW_COLLECT_COEFFS

    _flw_oit_collect(color);

    #endif

    #ifdef _FLW_EVALUATE

    _flw_oit_evaluate(color);

    #endif

    #else

    _flw_outputColor = color;

    #endif
}
