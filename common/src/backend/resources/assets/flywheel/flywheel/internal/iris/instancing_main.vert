// PLAN_IRIS_EMBEDDING.md S4: 嵌入点顶点主程序（定义 main，调 _clrwl_main → pack 的
// _clrwl_shader_main）。材质块编码与 AIC 原生 instancing 一致（uvec2：x 高 32 位
// fog/cutout 索引，y 材质属性）。
#moj_import <flywheel:internal/iris/common.vert>
#moj_import <flywheel:internal/packed_material.glsl>
#moj_import <flywheel:internal/instancing/light.glsl>

uniform uvec2 _clrwl_packedMaterial;
uniform int _flw_baseInstance = 0;
uniform uint _flw_baseVertex;
uniform vec4 _clrwl_meshCenterUniform;

void main() {
    _flw_unpackUint2x16(_clrwl_packedMaterial.x, _flw_uberFogIndex, _flw_uberCutoutIndex);
    _flw_unpackMaterialProperties(_clrwl_packedMaterial.y, flw_material);

    FlwInstance instance = _flw_unpackInstance(_flw_baseInstance + gl_InstanceID);

    _clrwl_meshCenter = _clrwl_meshCenterUniform;

    _clrwl_main(instance, gl_InstanceID, _flw_baseVertex);
}
