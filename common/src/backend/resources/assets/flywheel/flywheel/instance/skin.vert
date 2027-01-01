#include "flywheel:instance/skin_buffer.glsl"

void flw_instanceVertex(in FlwInstance i) {
    uint slot = uint(flw_vertexOverlay.x) & 65535u;
    _FlwSkinBone bone = _flw_skinBones[i.firstPart + slot];
    if (bone.info.z == 0u) {
        flw_vertexPos = i.pose[3];
    } else {
        flw_vertexPos = i.pose * (bone.model * flw_vertexPos);
        vec3 n = i.normal * (bone.normal * flw_vertexNormal);
        float n2 = dot(n, n);
        flw_vertexNormal = n2 > 1.e-14 ? n * inversesqrt(n2) : vec3(0, 1, 0);
    }
    vec4 tint = unpackUnorm4x8(bone.info.x);
    if (flw_vertexOverlay.y < 2) tint.a = 1.0;
    flw_vertexColor *= i.color * tint;
    flw_vertexOverlay = i.overlay;
    vec2 light = bone.info.y == 0xffffffffu ? vec2(i.light) : vec2(bone.info.y & 65535u, bone.info.y >> 16u);
    flw_vertexLight = light / 256.0;
}
