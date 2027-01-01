// Four affine columns carry the local sphere in their w lanes.
// The remaining columns hold the exact normal transform and a per-part light override.
struct _FlwActorPart {
    vec4 x;
    vec4 y;
    vec4 z;
    vec4 t;
    vec4 nx;
    vec4 ny;
    vec4 nz;
};

layout(std430, binding = 15) readonly buffer FlwActorPalette {
    _FlwActorPart _flw_actorParts[];
};
