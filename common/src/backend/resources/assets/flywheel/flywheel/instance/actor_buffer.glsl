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

// Adjacent materials can reference one palette. Only layers without part-light
// overrides use ny.w for visibility, otherwise layerMask is zero.
bool _flw_actorVisible(_FlwActorPart part, uint layerMask) {
    return part.t.w >= 0.0 && (layerMask == 0u || (uint(part.ny.w) & layerMask) != 0u);
}
