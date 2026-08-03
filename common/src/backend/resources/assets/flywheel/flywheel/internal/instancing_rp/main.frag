// 26.1.2 C 组: RenderPipeline 委托路径的 instancing 片元主程序。
// 材质参数从 _FlwMaterialUniforms 块读取（块只声明 packedMaterial 即可，
// 布局与顶点侧块兼容：前 16B 一致）。
#moj_import <flywheel:internal/common.frag>
#moj_import <flywheel:internal/instancing/light.glsl>
#moj_import <flywheel:internal/flw_material_block.glsl>

void main() {
    _flw_unpackUint2x16(_flw_packedMaterial.x, _flw_uberFogIndex, _flw_uberCutoutIndex);
    _flw_unpackMaterialProperties(_flw_packedMaterial.y, flw_material);

    _flw_main();
}
