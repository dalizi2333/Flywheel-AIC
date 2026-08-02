// 26.1.2 C 组: 每 draw 的材质/实例参数 std140 块（RenderPipeline UNIFORM_BUFFER 委托）。
// CPU 侧布局（FlwPipelines.MATERIAL_BLOCK_SIZE = 128B）：
//   uvec2 _flw_packedMaterial   @0  (8B)
//   int   _flw_baseInstance     @8  (4B)
//   uint  _flw_baseVertex       @12 (4B)
//   mat4  _flw_modelMatrixUniform   @16 (64B, 仅 FLW_EMBEDDED)
//   mat3  _flw_normalMatrixUniform  @80 (48B, 仅 FLW_EMBEDDED)
// 成员名与旧普通 uniform 同名，使用处无需改动。
layout(std140) uniform _FlwMaterialUniforms {
    uvec2 _flw_packedMaterial;
    int _flw_baseInstance;
    uint _flw_baseVertex;
#ifdef FLW_EMBEDDED
    mat4 _flw_modelMatrixUniform;
    mat3 _flw_normalMatrixUniform;
#endif
};
