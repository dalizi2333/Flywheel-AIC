#version 330

#moj_import <minecraft:light.glsl>
#moj_import <minecraft:fog.glsl>
#moj_import <minecraft:dynamictransforms.glsl>
#moj_import <minecraft:projection.glsl>
#moj_import <minecraft:sample_lightmap.glsl>

in vec3 Position;
in vec4 Color;
in vec2 UV0;
in vec3 Normal;

uniform sampler2D Sampler2;

out float sphericalVertexDistance;
out float cylindricalVertexDistance;
out vec4 vertexColor;
out vec2 texCoord0;
out vec3 itemPosition;
out vec3 itemNormal;
out vec4 itemColor;

void main() {
    vec4 position = ModelViewMat * vec4(Position, 1.0);
    gl_Position = ProjMat * position;
    sphericalVertexDistance = fog_spherical_distance(position.xyz);
    cylindricalVertexDistance = fog_cylindrical_distance(position.xyz);

    // The probe carries the pose normal matrix and packed light in unused item uniforms.
    vec3 normal = normalize(mat3(TextureMat) * Normal);
    vertexColor = minecraft_mix_light(Light0_Direction, Light1_Direction, normal, Color)
        * sample_lightmap(Sampler2, ivec2(ModelOffset.xy));
    texCoord0 = UV0;
    itemPosition = position.xyz;
    itemNormal = normal;
    itemColor = Color * sample_lightmap(Sampler2, ivec2(ModelOffset.xy));
}
