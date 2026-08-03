// 26.1.2 C 组: RenderPipeline 委托路径的 instancing 顶点主程序。
// 普通 uniform（材质参数/实例索引/顶点偏移/embedded 矩阵）已合并进
// _FlwMaterialUniforms 块（见 flw_material_block.glsl）。
#moj_import <flywheel:internal/common.vert>
#moj_import <flywheel:internal/packed_material.glsl>
#moj_import <flywheel:internal/instancing/light.glsl>
#moj_import <flywheel:internal/flw_material_block.glsl>

void main() {
    _flw_unpackMaterialProperties(_flw_packedMaterial.y, flw_material);

    FlwInstance instance = _flw_unpackInstance(_flw_baseInstance + gl_InstanceID);

    #ifdef FLW_EMBEDDED
    _flw_modelMatrix = _flw_modelMatrixUniform;
    _flw_normalMatrix = _flw_normalMatrixUniform;
    #endif

    _flw_main(instance, uint(gl_InstanceID), _flw_baseVertex);
}
