#include "flywheel:instance/skin_buffer.glsl"

// Each visible transform encloses a copy of the unposed mesh bound. Conservative
// under nonuniform scale, mirroring, and rigs whose root is not at the origin.
void flw_transformBoundingSphere(in FlwInstance i, inout vec3 center, inout float radius) {
    vec3 lo = vec3(3.402823e38);
    vec3 hi = -lo;
    for (uint slot = 0u; slot < i.partCount; ++slot) {
        _FlwSkinBone bone = _flw_skinBones[i.firstPart + slot];
        if (bone.info.z == 0u) continue;
        mat4 model = i.pose * bone.model;
        mat3 rows = transpose(mat3(model));
        vec3 extent = vec3(length(rows[0]), length(rows[1]), length(rows[2])) * radius;
        vec3 p = (model * vec4(center, 1.0)).xyz;
        lo = min(lo, p - extent);
        hi = max(hi, p + extent);
    }
    if (hi.x < lo.x) {
        center = i.pose[3].xyz;
        radius = 0.0;
    } else {
        center = 0.5 * (lo + hi);
        radius = length(hi - lo) * 0.5;
    }
}
