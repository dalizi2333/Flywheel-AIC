// PLAN_IRIS_EMBEDDING.md S4: 嵌入点顶点胶水（拼接在 pack 的 patched clrwl vsh 之前）。
// flw_textureMatrix0/1 是 patcher 对 gl_TextureMatrix 的替换目标（默认单位阵）。
// clrwl_overlayColor 在 vsh 侧仅供 pack 的 entityColor 赋值使用；实际 overlay 在
// fragment 侧重算（_clrwl_materialFragment_hook）。
uniform mat4 flw_textureMatrix0 = mat4(1.0);
uniform mat4 flw_textureMatrix1 = mat4(1.0);

vec4 clrwl_overlayColor = vec4(0.0);

// pack 的 gl_NormalMatrix 替换目标：world→view normal matrix（transpose(inverse(view))，
// 与 Colorwheel 的 clrwl_normal 同款）。由 instancing_main.vert 的 main 赋值——
// mellow 等 pack 的 lighting 用它把世界空间法线变换到 view space 计算 shadow bias；
// 若为单位阵，法线停在世界空间，高角度顺光俯视时顶面 shadow bias 坐标系错误导致全黑。
mat3 flw_normalMatrix;

// pack 的 main 经 patcher 改名；前向声明供 _clrwl_main 调用（定义拼接在后方）
void _clrwl_shader_main();

vec4 ftransform()
{
    return flw_viewProjection * flw_vertexPos;
}
