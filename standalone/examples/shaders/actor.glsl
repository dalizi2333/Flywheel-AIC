// Golden Hour | Local material for the actor and held props.
#include "light/sunset.glsl"
#include "light/labpbr.glsl"

vec3 shadeActor(vec3 albedo, vec3 normal, float shade, vec2 uv) {
    if (pbrEnabled && hasMaterialMaps) return litMarigold(albedo, uv);
    // Broad, soft-edged cel bands keep the painted texels crisp as a bone turns.
    float middle = smoothstep(0.73, 0.78, shade);
    float bright = smoothstep(0.84, 0.96, shade);
    float key = 0.735 + 0.135 * middle + 0.13 * bright;
    vec3 lit = albedo * mix(key, shade, 0.35);
    lit *= mix(vec3(0.97, 0.91, 1.035), vec3(1.0), bright);
    lit += vec3(0.016, 0.009, 0.021) * (1.0 - middle);
    return sunsetLight(lit, albedo, normal);
}
