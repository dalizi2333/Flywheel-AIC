// One job per mesh. The schedule is sorted by depth, including empty pivot nodes.
// The final record matches actor_buffer.glsl. Parent matrices remain in the same SSBO.
layout(local_size_x = 64) in;
layout(location = 0) uniform int jobs;
layout(std430, binding = 14) readonly buffer FlwLocalChannels {
    float src[];
};
struct Part {
    vec4 x, y, z, t, nx, ny, nz;
};
layout(std430, binding = 15) coherent buffer FlwWorldParts {
    Part parts[];
};

vec3 read3(int i) {
    return vec3(src[i], src[i + 1], src[i + 2]);
}

mat3 rotateZYX(vec3 angles) {
    vec3 s = sin(angles);
    vec3 c = cos(angles);
    return mat3(c.z*c.y, s.z*c.y, -s.y,
                c.z*s.y*s.x - s.z*c.x, s.z*s.y*s.x + c.z*c.x, c.y*s.x,
                c.z*s.y*c.x + s.z*s.x, s.z*s.y*c.x - c.z*s.x, c.y*c.x);
}

void solveNode(int node, int channels, int first) {
    int slot = int(src[node]);
    int parent = int(src[node + 1]);
    vec3 pivot = read3(node + 2);
    int data = channels + 25 + slot * 10;
    vec3 scale = read3(data + 6);
    mat3 rotation = rotateZYX(read3(data + 3));
    mat3 local = mat3(rotation[0] * scale.x, rotation[1] * scale.y, rotation[2] * scale.z);
    vec3 position = read3(data) + pivot - local * pivot;
    // Match PoseStack.scale for positive uniform, mirrored and anisotropic axes.
    vec3 magnitude = abs(scale);
    bool uniformScale = magnitude.x == magnitude.y && magnitude.y == magnitude.z;
    bool singular = !uniformScale && any(equal(magnitude, vec3(0.0)));
    vec3 factor = uniformScale
        ? (magnitude.x == 0.0 ? vec3(1.0) : sign(scale))
        : sign(scale) / max(magnitude, vec3(1e-20));
    mat3 normal = mat3(rotation[0] * factor.x, rotation[1] * factor.y, rotation[2] * factor.z);
    if (parent >= 0) {
        Part p = parts[first + parent];
        mat3 basis = mat3(p.x.xyz, p.y.xyz, p.z.xyz);
        position = basis * position + p.t.xyz;
        local = basis * local;
        normal = mat3(p.nx.xyz, p.ny.xyz, p.nz.xyz) * normal;
        singular = singular || p.nz.w != 0.0;
    } else {
        mat3 root = mat3(read3(channels), read3(channels + 4), read3(channels + 8));
        position = root * position + read3(channels + 12);
        local = root * local;
        normal = mat3(read3(channels + 16), read3(channels + 19), read3(channels + 22)) * normal;
    }
    if (singular) {
        normal = mat3(cross(local[1], local[2]), cross(local[2], local[0]), cross(local[0], local[1]));
    }
    float radius = src[data + 9] > 0.0 ? src[node + 8] : -1.0;
    parts[first + slot] = Part(vec4(local[0], src[node + 5]), vec4(local[1], src[node + 6]),
        vec4(local[2], src[node + 7]), vec4(position, radius),
        vec4(normal[0], -1.0), vec4(normal[1], src[data + 9]), vec4(normal[2], singular ? 1.0 : 0.0));
}

void main() {
    int job = jobs + int(gl_WorkGroupID.x) * 3;
    int rig = int(src[job]);
    int channels = int(src[job + 1]);
    int first = int(src[job + 2]);
    int levels = int(src[rig]);
    int nodes = rig + 1 + levels;
    int begin = 0;
    for (int level = 0; level < levels; ++level) {
        int end = int(src[rig + 1 + level]);
        for (int i = begin + int(gl_LocalInvocationID.x); i < end; i += 64) {
            solveNode(nodes + i * 9, channels, first);
        }
        memoryBarrierBuffer();
        barrier();
        begin = end;
    }
}
