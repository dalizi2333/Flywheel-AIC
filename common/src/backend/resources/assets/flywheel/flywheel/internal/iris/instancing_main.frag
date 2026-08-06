// PLAN_IRIS_EMBEDDING.md S4: 嵌入点片元主程序（定义 main，调 _clrwl_main() → pack 的
// _clrwl_shader_main()）。
#moj_import <flywheel:internal/common.frag>
#moj_import <flywheel:internal/instancing/light.glsl>

uniform uvec2 _clrwl_packedMaterial;

void main() {
    _flw_unpackUint2x16(_clrwl_packedMaterial.x, _flw_uberFogIndex, _flw_uberCutoutIndex);
    _flw_unpackMaterialProperties(_clrwl_packedMaterial.y, flw_material);

    _clrwl_main();
}
