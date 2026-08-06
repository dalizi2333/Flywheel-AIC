// PLAN_IRIS_EMBEDDING.md S4: 嵌入点顶点主程序（定义 main，调 _clrwl_main → pack 的
// _clrwl_shader_main）。材质块编码与 AIC 原生 instancing 一致（uvec2：x 高 32 位
// fog/cutout 索引，y 材质属性）。
// 注意：import 由 IrisProgramCompiler 显式前置（保证本文件是拼接单元最后一个
// SourceFile——main 的 #line 文件号最大，Iris 编译器按文件号解析符号）。

uniform uvec2 _clrwl_packedMaterial;
uniform int _flw_baseInstance = 0;
uniform uint _flw_baseVertex;
uniform vec4 _clrwl_meshCenterUniform;

void main() {
    // P2 修复：world→view normal matrix（Colorwheel 的 clrwl_normal 同款，CPU 侧为
    // transpose(inverse(modelView))）。pack 的 lighting（gl_NormalMatrix → flw_normalMatrix）
    // 用它把世界空间法线变换到 view space 计算 shadow bias；缺失时高角度顶面阴影全黑。
    // 在 _clrwl_main（→ pack main 的 init_generic）之前赋值。
    flw_normalMatrix = mat3(transpose(inverse(flw_view)));

    _flw_unpackMaterialProperties(_clrwl_packedMaterial.y, flw_material);

    FlwInstance instance = _flw_unpackInstance(_flw_baseInstance + gl_InstanceID);

    _clrwl_meshCenter = _clrwl_meshCenterUniform;

    _clrwl_main(instance, gl_InstanceID, _flw_baseVertex);
}
