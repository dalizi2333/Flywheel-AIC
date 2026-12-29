#version 330

#moj_import <minecraft:projection.glsl>
#moj_import <minecraft:dynamictransforms.glsl>
#moj_import <minecraft:sample_lightmap.glsl>
#moj_import <minecraft:fog.glsl>

layout(std140) uniform FlwPartTransforms {
    mat4 transforms[128];
};

in vec3 Position;
in ivec2 UV1;
in ivec2 UV2;
in vec4 Color;
in vec2 UV0;
uniform sampler2D Sampler2;

out vec4 vertexColor;
out vec4 lightMapColor;
out vec2 texCoord0;
out float cylindricalVertexDistance;
out float sphericalVertexDistance;

void main() {
    int part = UV1.x;
#ifdef FLW_PART_STRIDE
    part += gl_InstanceID * FLW_PART_STRIDE;
#endif
    vec4 posed = transforms[part] * vec4(Position, 1.0);
    gl_Position = ProjMat * (ModelViewMat * posed);
    texCoord0 = UV0;
    vertexColor = Color;
    lightMapColor = sample_lightmap(Sampler2, UV2);
    // Preserve the host entity pass's local-space fog distances.
    cylindricalVertexDistance = fog_cylindrical_distance(Position);
    sphericalVertexDistance = fog_spherical_distance(Position);
}
