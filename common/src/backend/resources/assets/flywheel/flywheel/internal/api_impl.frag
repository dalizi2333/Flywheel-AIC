#moj_import <flywheel:internal/material.glsl>
#moj_import <flywheel:internal/api_impl.glsl>
#moj_import <flywheel:internal/uniforms/uniforms.glsl>

in vec4 flw_vertexPos;
in vec4 flw_vertexColor;
in vec2 flw_vertexTexCoord;
flat in ivec2 flw_vertexOverlay;
in vec2 flw_vertexLight;
in vec3 flw_vertexNormal;

in float flw_distance;
// 26.1.2: MC 双距离雾（x=球形/environmental，y=圆柱/render distance）
in vec2 flw_fogDistances;

vec4 flw_sampleColor;

FlwMaterial flw_material;

bool flw_fragDiffuse;
vec4 flw_fragColor;
ivec2 flw_fragOverlay;
vec2 flw_fragLight;

uniform sampler2D flw_diffuseTex;
uniform sampler2D flw_overlayTex;
uniform sampler2D flw_lightTex;
