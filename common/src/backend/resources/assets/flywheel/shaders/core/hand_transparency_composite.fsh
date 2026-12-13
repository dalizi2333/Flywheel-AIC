#version 330

uniform sampler2D Accumulation;
uniform sampler2D Revealage;
out vec4 fragColor;

void main() {
    ivec2 pixel = ivec2(gl_FragCoord.xy);
    vec4 accumulation = texelFetch(Accumulation, pixel, 0);
    float alpha = 1.0 - texelFetch(Revealage, pixel, 0).r;
    vec3 color = accumulation.rgb / max(accumulation.a, 1.0 / 255.0);
    fragColor = vec4(color * alpha, alpha);
}
