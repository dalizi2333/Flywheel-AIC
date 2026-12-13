#version 330

#moj_import <minecraft:light.glsl>
#moj_import <minecraft:dynamictransforms.glsl>

uniform sampler2D Sampler0;
uniform sampler2D NormalAtlas;
uniform sampler2D SpecularAtlas;

in vec3 itemPosition;
in vec3 itemNormal;
in vec4 itemColor;
in vec2 texCoord0;
out vec4 fragColor;

vec3 surfaceNormal(vec3 normal, vec2 encodedNormal) {
    vec3 px = dFdx(itemPosition);
    vec3 py = dFdy(itemPosition);
    vec2 ux = dFdx(texCoord0);
    vec2 uy = dFdy(texCoord0);
    vec3 tangent = cross(py, normal) * ux.x + cross(normal, px) * uy.x;
    vec3 bitangent = cross(py, normal) * ux.y + cross(normal, px) * uy.y;
    float lengthSquared = max(dot(tangent, tangent), dot(bitangent, bitangent));
    if (lengthSquared < 1e-12) return normal;
    float scale = inversesqrt(lengthSquared);
    vec2 xy = encodedNormal * 2.0 - 1.0;
    vec3 mapped = vec3(xy, sqrt(max(1.0 - dot(xy, xy), 0.0)));
    return normalize(mat3(tangent * scale, bitangent * scale, normal) * mapped);
}

void main() {
    vec4 base = texture(Sampler0, texCoord0);
    vec3 encodedNormal = texture(NormalAtlas, texCoord0).rgb;
    vec3 normal = surfaceNormal(normalize(itemNormal), encodedNormal.rg);
    vec4 material = texture(SpecularAtlas, texCoord0);
    float roughness = max(pow(1.0 - material.r, 2.0), 0.06);
    float highlightPower = mix(256.0, 4.0, roughness);
    bool metal = material.g >= 229.5 / 255.0;
    vec3 reflectance = metal ? base.rgb : vec3(material.g * (255.0 / 229.0));
    vec3 viewDirection = normalize(-itemPosition);
    vec3 lightDirection = normalize(Light0_Direction);
    float highlight = pow(max(dot(normal, normalize(viewDirection + lightDirection)), 0.0), highlightPower);
    float fresnel = pow(1.0 - max(dot(viewDirection, normal), 0.0), 5.0);
    vec3 lit = base.rgb * minecraft_mix_light(Light0_Direction, Light1_Direction, normal, itemColor).rgb;
    // Approximate the sky and ground contribution in view space for the independent hand layer.
    vec3 reflected = reflect(-viewDirection, normal);
    float sky = smoothstep(-0.5, 0.75, reflected.y);
    float environment = mix(0.08, 0.32, sky) * (1.0 - 0.55 * roughness);
    lit += reflectance * (highlight + environment * mix(1.0, 1.8, fresnel)) * itemColor.rgb;
    float alpha = base.a * itemColor.a;
#if defined(FLW_REVEALAGE)
    if (alpha <= 0.0) discard;
    fragColor = vec4(alpha);
#elif defined(FLW_ACCUMULATION)
    if (alpha <= 0.0) discard;
    // Keep the weighted sum in range for a shallow stack of hand geometry on RGBA8.
    float weight = mix(0.1, 0.25, pow(1.0 - gl_FragCoord.z, 3.0));
    fragColor = vec4(lit * alpha, alpha) * weight;
#else
    if (alpha < 0.1) discard;
    if (ModelOffset.z == 1.0) lit = encodedNormal;
    if (ModelOffset.z == 2.0) lit = material.rgb;
    fragColor = vec4(lit, alpha);
#endif
}
