#include "flywheel:instance/actor_buffer.glsl"

// Once per instance. Use exact row norms so non-uniform scale, mirroring and
// shearing cannot produce a sphere smaller than the animated geometry.
void flw_transformBoundingSphere(in FlwInstance i, inout vec3 center, inout float radius) {
    vec3 lo = vec3(3.402823e38);
    vec3 hi = -lo;
    for (uint slot = 0u; slot < i.partCount; ++slot) {
        _FlwActorPart part = _flw_actorParts[i.firstPart + slot];
        if (!_flw_actorVisible(part, i.layerMask)) continue;
        mat3 basis = mat3(i.pose) * mat3(part.x.xyz, part.y.xyz, part.z.xyz);
        vec3 p = basis * vec3(part.x.w, part.y.w, part.z.w) + (i.pose * vec4(part.t.xyz, 1.0)).xyz;
        mat3 rows = transpose(basis);
        vec3 halfExtent = vec3(length(rows[0]), length(rows[1]), length(rows[2])) * part.t.w;
        lo = min(lo, p - halfExtent);
        hi = max(hi, p + halfExtent);
    }
    if (hi.x < lo.x) {
        center = i.pose[3].xyz;
        radius = 0.0;
    } else {
        center = 0.5 * (lo + hi);
        radius = length(hi - lo) * 0.5;
    }
}
