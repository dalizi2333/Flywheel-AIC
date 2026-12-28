// One record per local bone. The ordinary solver has no extra buffer or shared arrays.
struct Seam {
    int neighbor;
    float lower;
    float upper;
    float strength;
};
struct Constraint {
    vec4 hingeRadius;
    vec4 material;       // translation follow, body contacts, mass, friction
    Seam left;
    Seam right;
    vec4 swingIn;        // rest normal xyz, inward angle
    vec4 swingOut;       // outward, side, collider half-height, reserved
    vec4 boxCenter;
    vec4 halfSize;
    vec4 orientation;
    vec4 volume;         // attached capsule center xyz and radius
};
layout(std430, binding = 4) readonly buffer Constraints { Constraint rules[]; };
layout(location = 3) uniform int bodyContacts;
shared vec4 capsuleA[128];
shared vec3 capsuleB[128];
shared vec3 tips[128];

void initContacts(int id, vec3 pivot) {
    Constraint c = rules[id];
    vec3 p = (poses[id] * vec4(pivot + c.volume.xyz, 1)).xyz;
    vec3 h = poses[id][1].xyz * c.swingOut.z;
    capsuleA[id] = vec4(p - h, c.volume.w);
    capsuleB[id] = p + h;
    tips[id] = (poses[id] * vec4(pivot + bones[id].tipCone.xyz, 1)).xyz;
}

mat3 skew(vec3 v) {
    return mat3(0,v.z,-v.y, -v.z,0,v.x, v.y,-v.x,0);
}

// Project onto the allowed one-axis rotation or the elliptical swing cone.
// Rotating about the authored hinge also preserves twist when the lever is off-centre.
mat3 orient(int id, mat3 basis, vec3 axis, vec3 candidate) {
    Constraint c = rules[id];
    float angle = bones[id].tipCone.w;
    if (dot(candidate, candidate) < 1e-14) return mat3(1);
    vec3 dir = normalize(candidate);
    vec3 hinge = basis * c.hingeRadius.xyz;
    if (dot(hinge, hinge) > 1e-12) {
        hinge = normalize(hinge);
        vec3 u = axis - dot(axis, hinge) * hinge;
        vec3 v = dir - dot(dir, hinge) * hinge;
        if (min(dot(u,u), dot(v,v)) < 1e-14) return mat3(1);
        float a = clamp(atan(dot(hinge, cross(u,v)), dot(u,v)), -angle, angle);
        mat3 k = skew(hinge);
        return mat3(1) + sin(a) * k + (1.0 - cos(a)) * k * k;
    }
    vec3 outward = basis * c.swingIn.xyz;
    outward -= axis * dot(axis, outward);
    if (dot(outward,outward) > 1e-12) {
        outward = normalize(outward);
        vec3 side = cross(axis, outward);
        vec2 slope = vec2(dot(dir,outward), dot(dir,side)) / max(1e-5, dot(dir,axis));
        vec2 bounds = tan(vec2(slope.x < 0.0 ? c.swingIn.w : c.swingOut.x, c.swingOut.y));
        vec2 q = slope / max(bounds, vec2(1e-6));
        slope = bounds * q / max(1.0, length(q));
        dir = normalize(axis + slope.x * outward + slope.y * side);
    } else {
        dir = constrainTip(dir, axis, vec2(cos(angle),sin(angle)));
    }
    mat3 k = skew(cross(axis,dir));
    return mat3(1) + k + k * k / max(1e-6, 1.0 + dot(axis,dir));
}

vec3 seamCorrection(Seam seam, vec3 point, float mass) {
    int other = seam.neighbor;
    if (other < 0 || other >= config.x || seam.strength == 0.0) return vec3(0);
    vec3 delta = tips[other] - point;
    float d = length(delta);
    if (d < 1e-7) return vec3(0);
    float neighborMass = rules[other].material.z;
    float weight = neighborMass / max(1e-7, mass + neighborMass);
    return delta * ((d - clamp(d, seam.lower, seam.upper)) / d * weight * min(seam.strength,1.0));
}

// Closest points of two finite axes. A zero-length body axis is a sphere.
vec3 separateCapsule(vec3 anchor, vec3 lever, vec3 p, vec3 q, float radius) {
    vec3 v = q - p, r = anchor - p;
    float aa = dot(lever,lever), bb = dot(lever,v), cc = dot(v,v);
    float d = dot(lever,r), e = dot(v,r);
    float det = aa * cc - bb * bb;
    float s = det > 1e-12 ? clamp((bb * e - cc * d) / det, 0.0, 1.0) : 0.0;
    float t = clamp((bb * s + e) / max(cc,1e-12), 0.0, 1.0);
    s = clamp((bb * t - d) / max(aa,1e-12), 0.0, 1.0);
    vec3 diff = r + s * lever - t * v;
    float distance = length(diff);
    if (distance >= radius || distance < 1e-7 || s < 1e-4) return vec3(0);
    return diff * ((radius - distance + 0.0001) / (distance * max(s,0.1)));
}

// Minimize squared segment-to-box distance in the oriented box's frame.
vec3 separateBox(Constraint c, mat3 frame, vec3 anchor, vec3 p, vec3 q, float radius) {
    vec3 center = anchor + frame * c.boxCenter.xyz;
    mat3 k = skew(c.orientation.xyz);
    mat3 axes = frame * (mat3(1) + 2.0 * (c.orientation.w * k + k * k));
    vec3 size = c.halfSize.xyz;
    vec3 a = transpose(axes) * (p - center);
    vec3 v = transpose(axes) * (q - p);
    float lo = 0.0, hi = 1.0;
    for (int step = 0; step < 9; ++step) {
        float mid = 0.5 * (lo + hi);
        vec3 pt = a + mid * v;
        if (dot(pt - clamp(pt, -size, size), v) >= 0.0) hi = mid;
        else lo = mid;
    }
    vec3 pt = a + (0.5 * (lo + hi)) * v;
    vec3 diff = clamp(pt, -size, size) - pt;
    float d = length(diff);
    if (d >= radius) return vec3(0);
    if (d < 1e-6) {
        vec3 gap = size - abs(pt);
        int i = (gap.x < gap.y ? 0 : 1);
        if (gap.z < gap[i]) i = 2;
        return axes[i] * ((pt[i] > 0.0 ? -1.0 : 1.0) * (radius + gap[i]));
    }
    return axes * diff * ((radius - d) / d);
}

mat4 projectConstraints(int id, mat4 pose, vec3 pivot, float dt, out vec3 next) {
    Constraint c = rules[id];
    vec3 anchor = (pose * vec4(pivot, 1)).xyz;
    vec3 rest = mat3(pose) * bones[id].tipCone.xyz;
    if (dot(rest,rest) < 1e-14) { next = anchor; return pose; }
    vec3 axis = normalize(rest);
    vec3 goal = tips[id];
    if (dt > 0.0) {
        goal += seamCorrection(c.left, tips[id], c.material.z) + seamCorrection(c.right, tips[id], c.material.z);
    }
    mat3 rot = orient(id, mat3(pose), axis, goal - anchor);
    vec3 lever = rot * rest;
    bool contact = false;
    if (dt > 0.0 && bodyContacts != 0 && c.material.y > 0.0) {
        for (int i = 0; i < config.x; ++i) {
            float radius = capsuleA[i].w;
            if (radius <= 0.0 || i == id) continue;
            vec3 p = capsuleA[i].xyz, q = capsuleB[i];
            vec3 push;
            if (c.boxCenter.w != 0.0) push = separateBox(c, rot * mat3(pose), anchor, p, q, radius);
            else push = separateCapsule(anchor, lever, p, q, radius + c.hingeRadius.w);
            if (dot(push,push) <= 1e-14) continue;
            contact = true;
            rot = orient(id, mat3(pose), axis, lever + push);
            lever = rot * rest;
        }
    }
    next = anchor + lever;
    if (dt > 0.0) {
        vec3 velocity = history[id].velocity.xyz;
        vec3 diff = next - history[id].tip.xyz;
        float d2 = dot(diff,diff);
        if (d2 > 1e-12) velocity -= diff * (min(0.0, dot(velocity,diff)) / d2);
        if (contact) velocity *= 1.0 - clamp(c.material.w,0.0,1.0);
        history[id].velocity.xyz = velocity;
        history[id].tip.xyz = next;
    }
    mat3 basis = rot * mat3(pose);
    mat4 result = mat4(basis);
    result[3] = vec4(anchor - basis * pivot, 1);
    return result;
}
