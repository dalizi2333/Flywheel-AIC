// The illustrated sun is high on the actor's left. Stage mirrors the model X axis.
vec3 sunsetLight(vec3 lit, vec3 pigment, vec3 n) {
    vec3 sun = normalize(vec3(-0.85, 0.5, -0.24));
    float facing = max(dot(sun, n), 0.0);
    float side = smoothstep(0.29, 0.82, facing);
    float glint = smoothstep(0.78, 0.93, facing) * (1.0 - abs(n.z));
    vec3 warm = vec3(1.0, 0.67, 0.32);
    // Colored bounce on fabric and a narrow glint on light-facing edges.
    lit += (1.0 - lit) * warm * (pigment * side * 0.43 + glint * 0.10);
    return clamp(lit, 0.0, 1.0);
}
