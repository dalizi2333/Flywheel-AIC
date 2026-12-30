#version 330

#moj_import <minecraft:projection.glsl>
#moj_import <minecraft:dynamictransforms.glsl>
#moj_import <minecraft:light.glsl>
#moj_import <minecraft:fog.glsl>
#moj_import <minecraft:sample_lightmap.glsl>

// The mesh never changes when an actor changes clothes, color, damage or light.
struct FlwJoint {
    mat4 pose;
    mat3x4 normal; // xyz = normal column; first two w lanes = optional block/sky light
};
layout(std140) uniform FlwActor {
    vec4 tint;
    ivec4 packedCoords;
    FlwJoint palette[FLW_PAGE];
};

in vec3 Position;
in vec3 Normal;
in vec2 UV0;
in ivec2 UV1;
in vec4 Color;

out vec2 texCoord0;
out float sphericalVertexDistance;
out float cylindricalVertexDistance;
#ifdef PER_FACE_LIGHTING
out vec4 vertexPerFaceColorFront;
out vec4 vertexPerFaceColorBack;
#else
out vec4 vertexColor;
#endif
#ifndef EMISSIVE
uniform sampler2D Sampler2;
out vec4 lightMapColor;
#endif
#ifndef NO_OVERLAY
uniform sampler2D Sampler1;
out vec4 overlayColor;
#endif

void main() {
    int slot = UV1.x;
    mat4 joint = palette[slot].pose;
    if (joint[3].w == 0.0) {
        // All four vertices in this primitive belong to the same part.
        gl_Position = vec4(0.0, 0.0, 2.0, 1.0);
        return;
    }

    vec3 world = (joint * vec4(Position, 1.0)).xyz;
    gl_Position = ProjMat * (ModelViewMat * vec4(world, 1.0));
    sphericalVertexDistance = fog_spherical_distance(world);
    cylindricalVertexDistance = fog_cylindrical_distance(world);
    texCoord0 = (TextureMat * vec4(UV0, 0.0, 1.0)).xy;

    vec4 surface = tint * Color;
#ifdef PER_FACE_LIGHTING
    vec3 direction = mat3(palette[slot].normal) * Normal;
    direction *= inversesqrt(max(1e-20, dot(direction, direction)));
    vec2 incident = minecraft_compute_light(Light0_Direction, Light1_Direction, direction);
    vertexPerFaceColorFront = minecraft_mix_light_separate(incident, surface);
    vertexPerFaceColorBack = minecraft_mix_light_separate(-incident, surface);
#elif defined(NO_CARDINAL_LIGHTING)
    vertexColor = surface;
#else
    vec3 direction = mat3(palette[slot].normal) * Normal;
    direction *= inversesqrt(max(1e-20, dot(direction, direction)));
    vertexColor = minecraft_mix_light(Light0_Direction, Light1_Direction, direction, surface);
#endif
#ifndef NO_OVERLAY
    overlayColor = texelFetch(Sampler1, packedCoords.xy, 0);
#endif
#ifndef EMISSIVE
    vec2 partLight = vec2(palette[slot].normal[0].w, palette[slot].normal[1].w);
    lightMapColor = sample_lightmap(Sampler2, partLight.x < 0.0 ? packedCoords.zw : ivec2(partLight));
#endif
}
