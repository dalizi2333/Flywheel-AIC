#version 430 core
// Golden Hour — a single pass on the stage, before dialogue & controls.
in vec2 uv;
layout(binding = 0) uniform sampler2D sceneColor;
layout(binding = 1) uniform sampler2D sceneDepth;
uniform vec2 resolution;
uniform float seconds;
layout(location = 0) out vec4 color;

float actor(vec2 p) {
    // The background leaves depth at 1.0. No perspective conversion is needed.
    return 1.0 - step(0.99999, texture(sceneDepth, p).r);
}

void main() {
    vec4 pixel = texture(sceneColor, uv);
    vec2 texel = 1.0 / resolution;
    vec2 sun = (vec2(0.754, 0.67) - uv) * vec2(1.778, 1.0);
    float light = exp(-3.5 * dot(sun, sun));
    float foreground = actor(uv);

    // Peach highlights and plum shadows. Leave the character's pixel art sharp.
    float luma = dot(pixel.rgb, vec3(0.2126, 0.7152, 0.0722));
    vec3 grade = mix(vec3(0.039, 0.014, 0.063), vec3(1.0, 0.967, 0.911), luma);
    vec3 rgb = grade + (pixel.rgb - luma) * mix(1.035, 0.985, foreground);
    float sky = (1.0 - foreground) * smoothstep(0.49, 1.0, uv.y);
    rgb += vec3(-0.065, -0.128, 0.031) * sky;
    rgb += (1.0 - rgb) * vec3(0.68, 0.30, 0.085) * light * mix(1.0, 0.28, foreground);

    // A thin ink line on the outside; on the inside only the sun-facing rim lights up.
    vec4 mask = vec4(actor(uv + vec2(texel.x, 0)), actor(uv - vec2(texel.x, 0)),
                     actor(uv + vec2(0, texel.y)), actor(uv - vec2(0, texel.y)));
    float edge = min(1.0, dot(mask, vec4(0.82))) * (1.0 - foreground);
    rgb = mix(rgb, vec3(0.29, 0.115, 0.132), edge * (0.60 - 0.24 * light));
    vec2 normal = mask.yw - mask.xz;
    float rim = clamp(dot(normal, sun / max(length(sun), 0.12)), 0.0, 1.0);
    rgb = mix(rgb, vec3(1.0, 0.81, 0.46), foreground * rim * (0.24 + 0.30 * light));

    // A slow variation in the sun's halo, held still when the story clock pauses.
    float halo = exp(-30.0 * dot(sun, sun)) * (0.38 + 0.028 * sin(1.1 * seconds));
    rgb += (1.0 - rgb) * vec3(1.0, 0.89, 0.54) * halo * (1.0 - foreground);
    vec2 offset = uv - 0.5;
    rgb *= 1.0 - 0.125 * smoothstep(0.115, 0.52, dot(offset, offset));
    color = vec4(rgb, pixel.a);
}
