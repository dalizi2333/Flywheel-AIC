#include "flywheel:instance/actor_buffer.glsl"

void flw_instanceVertex(in FlwInstance i) {
    uint slot = uint(flw_vertexOverlay.x);
    _FlwActorPart part = _flw_actorParts[i.firstPart + slot];
    // Every quad belongs to a single part. Collapse hidden primitives without
    // sending stale transforms to clip space or creating a division by zero.
    if (!_flw_actorVisible(part, i.layerMask)) {
        flw_vertexPos = i.pose[3];
    } else {
        vec3 p = mat3(part.x.xyz, part.y.xyz, part.z.xyz) * flw_vertexPos.xyz + part.t.xyz;
        flw_vertexPos = i.pose * vec4(p, 1.0);
        flw_vertexNormal = i.normal * (mat3(part.nx.xyz, part.ny.xyz, part.nz.xyz) * flw_vertexNormal);
    }
    flw_vertexColor *= i.color;
    flw_vertexOverlay = i.overlay;
    vec2 light = part.nx.w < 0.0 ? vec2(i.light) : vec2(part.nx.w, part.ny.w);
    flw_vertexLight = max(light / 256.0, flw_vertexLight);
}
