#include "flywheel:internal/material.glsl"
#include "flywheel:internal/api_impl.glsl"
#include "flywheel:internal/uniforms/uniforms.glsl"

out vec4 flw_vertexPos;
out vec4 flw_vertexColor;
out vec2 flw_vertexTexCoord;
flat out ivec2 flw_vertexOverlay;
out vec2 flw_vertexLight;
out vec3 flw_vertexNormal;

out float flw_distance;
// 26.1.2: MC 双距离雾（x=球形/environmental，y=圆柱/render distance）
out vec2 flw_fogDistances;

FlwMaterial flw_material;

uint flw_vertexId;
