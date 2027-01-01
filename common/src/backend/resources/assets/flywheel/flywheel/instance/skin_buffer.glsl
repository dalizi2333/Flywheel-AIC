// Binary-compatible with the solved std140 palette supplied by the host.
struct _FlwSkinBone {
    mat4 model;
    mat3 normal;
    uvec4 info;
};
layout(std140, binding = 13) readonly buffer FlwSkinPalette {
    _FlwSkinBone _flw_skinBones[];
};
