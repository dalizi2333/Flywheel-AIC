// PLAN_IRIS_EMBEDDING.md S4: 嵌入点片元胶水（拼接在 pack 的 patched clrwl fsh 之前）。
// 提供 pack 契约函数：clrwl_computeFragment / clrwl_computeDiscard / clrwl_getDebugColor，
// 内部经 Flywheel 材质/光照管线（flw_materialFragment/flw_shaderLight）。
// 注意：不 import diffuse/depth/colorizer——pack 展开源自带同名函数（mellow 的
// lib），重复定义冲突；diffuse 实现内联并加 clrwl_ 前缀避让。

vec4 clrwl_overlayColor = vec4(0.0);

// 嵌入点扩展顶点数据（vsh 传入的全局变量，pack 的 clrwl fsh 消费）
vec2 clrwl_vertexEntity;
// 与 vsh 侧契约一致：midTexCoord 为 vec4（对齐 Colorwheel 可变维度语义）
vec4 clrwl_vertexMidTexCoord;
vec4 clrwl_vertexTangent;
vec4 clrwl_vertexMidMesh;

// pack 的 main 经 patcher 改名；前向声明供 _clrwl_main 调用（定义拼接在后方）
void _clrwl_shader_main();

// OIT_EMBED_FIX_PLAN F3：OIT 后置钩子（对齐 Colorwheel `_clrwl_post_shader`）。
// 定义由编译链在 main 之后按 OIT 模式注入：DEPTH_RANGE 写 _flw_depthRange_out、
// GENERATE_COEFFICIENTS 收集系数、EVALUATE 原地改写 pack 输出；非 OIT 变体注入 no-op。
void _clrwl_post_shader();

void _clrwl_main()
{
    _clrwl_shader_main();
    _clrwl_post_shader();
}

// 材质雾过滤：AIC 用 UberShaderComponent 按材质生成 switch（flw_fogFilter）；
// 嵌入点首发恒等（pack 自带雾处理，材质雾过滤列入后续迭代）
vec4 flw_fogFilter(vec4 color) {
    return color;
}

// 内联 diffuse（AIC diffuse.glsl 同款实现，clrwl_ 前缀防与 pack 同名函数冲突）
float clrwl_diffuse(vec3 normal) {
    vec3 n2 = normal * normal * vec3(.6, .25, .8);
    return min(n2.x + n2.y * (3. + normal.y) + n2.z, 1.);
}

float clrwl_diffuseNether(vec3 normal) {
    vec3 n2 = normal * normal * vec3(.6, .9, .8);
    return min(n2.x + n2.y + n2.z, 1.);
}

float clrwl_diffuseFromLightDirections(vec3 normal) {
    float light0 = max(0.0, dot(flw_light0Direction, normal));
    float light1 = max(0.0, dot(flw_light1Direction, normal));
    return min(1.0, (light0 + light1) * 0.6 + 0.4);
}

void clrwl_computeDiscard(vec4 color)
{
    #ifdef _FLW_USE_DISCARD
    if (flw_discardPredicate(color))
    {
        discard;
    }
    #endif
}

float _clrwl_diffuseFactor()
{
    if (flw_material.cardinalLightingMode == 2u)
    {
        return clrwl_diffuseFromLightDirections(flw_vertexNormal);
    }
    else if (flw_material.cardinalLightingMode == 1u)
    {
        if (flw_constantAmbientLight == 1u)
        {
            return clrwl_diffuseNether(flw_vertexNormal);
        }
        else
        {
            return clrwl_diffuse(flw_vertexNormal);
        }
    }
    else
    {
        return 1.;
    }
}

void _clrwl_materialFragment_hook()
{
    flw_materialFragment();

    if (flw_material.useOverlay)
    {
        clrwl_overlayColor = texelFetch(flw_overlayTex, flw_fragOverlay, 0);
        clrwl_overlayColor.a = 1.0 - clrwl_overlayColor.a;
    }
}

void _clrwl_shaderLight_hook()
{
    flw_shaderLight();

    #ifdef CLRWL_OLD_LIGHTING
    flw_fragColor.rgb *= _clrwl_diffuseFactor();
    #endif
}

void clrwl_getDebugColor(inout vec4 color)
{
    #ifdef _FLW_DEBUG
    switch (_flw_debugMode)
    {
        case 1u:
            color = vec4(flw_vertexNormal * .5 + .5, 1.);
            break;
        case 2u:
            color = vec4(clrwl_vertexTangent.xyz * .5 + .5, 1.);
            break;
        case 5u:
            color = vec4(sign(flw_vertexTexCoord.x - clrwl_vertexMidTexCoord.x), sign(flw_vertexTexCoord.y - clrwl_vertexMidTexCoord.y), 0.0, 1.);
            break;
        case 6u:
            color = vec4(clrwl_vertexMidMesh.xyz / 64.0 * .5 + .5, 1.);
            break;
        case 9u:
            color = vec4(vec2((flw_fragLight * 15.0 + 0.5) / 16.), 0., 1.);
            break;
        case 11u:
            color = vec4(vec3(_clrwl_diffuseFactor()), 1.);
            break;
    }
    #endif
}

void clrwl_computeFragment(vec4 sampleColor, out vec4 fragColor, out vec2 fragLight, out float ao, out vec4 fragOverlay)
{
    flw_sampleColor = sampleColor;
    flw_fragColor = flw_sampleColor * flw_vertexColor;
    flw_fragLight = flw_vertexLight;
    flw_fragOverlay = flw_vertexOverlay;

    _clrwl_materialFragment_hook();

    vec4 fragColorBfLight = flw_fragColor;

    _clrwl_shaderLight_hook();

    if (flw_material.ambientOcclusion)
    {
        vec3 fragColorLightRatio = flw_fragColor.rgb / fragColorBfLight.rgb;
        ao = clamp(max(max(fragColorLightRatio.r, fragColorLightRatio.g), fragColorLightRatio.b), 0.0, 1.0);
    }
    else
    {
        ao = 1.0;
    }

    clrwl_computeDiscard(flw_fragColor);
    clrwl_getDebugColor(flw_fragColor);

    fragColor = flw_fragColor;
    fragLight = flw_fragLight + 1.0 / 32.0;
    fragOverlay = clrwl_overlayColor;
}
