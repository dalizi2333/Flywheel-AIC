#moj_import <flywheel:internal/fog_distance.glsl>

// PLAN_IRIS_EMBEDDING.md S5: 嵌入点版 common.vert。
// _clrwl_main 与 AIC 原生 _flw_main 的差异：
// 1) 先经 mesh center/法线/中 UV 构造"虚拟顶点"跑一次 instance/material 变换，
//    得到变换后的 mesh center 与 tangent（pack 的 clrwl vsh 消费）；
// 2) 恢复真实顶点后再次变换，更新 clrwl_vertexMidMesh（相对 mesh center 的偏移）；
// 3) 最后调用 pack 的 _clrwl_shader_main（patcher 改名的 main，负责 gl_Position）。
// 光照/overlay 由 fragment 侧管线处理（flw_shaderLight / _clrwl_materialFragment_hook）。

#ifdef _FLW_CRUMBLING
out vec2 _flw_crumblingTexCoord;

const int DOWN = 0;
const int UP = 1;
const int NORTH = 2;
const int SOUTH = 3;
const int WEST = 4;
const int EAST = 5;

// based on net.minecraftforge.client.ForgeHooksClient.getNearestStable
int getNearestFacing(vec3 normal) {
    float maxAlignment = -2;
    int face = 2;

    // Calculate the alignment of the normal vector with each axis.
    // Note that `-dot(normal, axis) == dot(normal, -axis)`.
    vec3 alignment = vec3(
    dot(normal, vec3(1., 0., 0.)),
    dot(normal, vec3(0., 1., 0.)),
    dot(normal, vec3(0., 0., 1.))
    );

    if (-alignment.y > maxAlignment) {
        maxAlignment = -alignment.y;
        face = DOWN;
    }
    if (alignment.y > maxAlignment) {
        maxAlignment = alignment.y;
        face = UP;
    }
    if (-alignment.z > maxAlignment) {
        maxAlignment = -alignment.z;
        face = NORTH;
    }
    if (alignment.z > maxAlignment) {
        maxAlignment = alignment.z;
        face = SOUTH;
    }
    if (-alignment.x > maxAlignment) {
        maxAlignment = -alignment.x;
        face = WEST;
    }
    if (alignment.x > maxAlignment) {
        maxAlignment = alignment.x;
        face = EAST;
    }

    return face;
}

vec2 getCrumblingTexCoord() {
    switch (getNearestFacing(flw_vertexNormal)) {
        case DOWN: return vec2(flw_vertexPos.x, -flw_vertexPos.z);
        case UP: return vec2(flw_vertexPos.x, flw_vertexPos.z);
        case NORTH: return vec2(-flw_vertexPos.x, -flw_vertexPos.y);
        case SOUTH: return vec2(flw_vertexPos.x, -flw_vertexPos.y);
        case WEST: return vec2(-flw_vertexPos.z, -flw_vertexPos.y);
        case EAST: return vec2(flw_vertexPos.z, -flw_vertexPos.y);
    }

    // default to north
    return vec2(-flw_vertexPos.x, -flw_vertexPos.y);
}
#endif

#ifdef FLW_EMBEDDED
mat4 _flw_modelMatrix;
mat3 _flw_normalMatrix;
#endif

// 实例化实例的包围盒中心（DrawManager 上传；pack vsh 经 clrwl_vertexMidMesh 消费）
vec4 _clrwl_meshCenter;

void _clrwl_main(in FlwInstance instance, in uint stableInstanceID, in uint baseVertex) {
    flw_vertexId = gl_VertexID - baseVertex;

    _clrwl_layoutVertex();

    // --- Compute mesh center, vertex tangent and midtexcoord
    // 用虚拟顶点（mesh center + tangent + midUV）跑一次 instance/material 变换，
    // 得到变换后的 mesh center/tangent 供 pack 使用
    vec4 flw_vertexPos_bkp = flw_vertexPos;
    vec4 flw_vertexColor_bkp = flw_vertexColor;
    vec2 flw_vertexTexCoord_bkp = flw_vertexTexCoord;
    ivec2 flw_vertexOverlay_bkp = flw_vertexOverlay;
    vec2 flw_vertexLight_bkp = flw_vertexLight;
    vec3 flw_vertexNormal_bkp = flw_vertexNormal;

    vec3 midMesh = clrwl_vertexMidMesh.w == -1
        ? _clrwl_meshCenter.xyz
        : flw_vertexPos.xyz + clrwl_vertexMidMesh.xyz / 64.0;

    flw_vertexPos = vec4(midMesh.xyz, 1.0);
    flw_vertexNormal = clrwl_vertexTangent.xyz;
    // midTexCoord 契约为 vec4（对齐 Colorwheel 可变维度语义），此处仅取 .xy
    flw_vertexTexCoord = clrwl_vertexMidTexCoord.xy;

    flw_instanceVertex(instance);
    flw_materialVertex();

    vec4 transformedMeshCenter = flw_vertexPos;
    clrwl_vertexTangent.xyz = flw_vertexNormal;
    clrwl_vertexMidTexCoord = vec4(flw_vertexTexCoord, 0.0, 1.0);

    flw_vertexPos = flw_vertexPos_bkp;
    flw_vertexColor = flw_vertexColor_bkp;
    flw_vertexTexCoord = flw_vertexTexCoord_bkp;
    flw_vertexOverlay = flw_vertexOverlay_bkp;
    flw_vertexLight = flw_vertexLight_bkp;
    flw_vertexNormal = flw_vertexNormal_bkp;

    // ---

    flw_instanceVertex(instance);
    flw_materialVertex();

    #ifdef _FLW_CRUMBLING
    _flw_crumblingTexCoord = getCrumblingTexCoord();
    #endif

    #ifdef FLW_EMBEDDED
    flw_vertexPos = _flw_modelMatrix * flw_vertexPos;
    transformedMeshCenter = _flw_modelMatrix * transformedMeshCenter;
    flw_vertexNormal = _flw_normalMatrix * flw_vertexNormal;
    clrwl_vertexTangent.xyz = _flw_normalMatrix * clrwl_vertexTangent.xyz;
    #endif

    clrwl_vertexMidMesh = vec4((transformedMeshCenter.xyz - flw_vertexPos.xyz) * 64.0,
                               clrwl_vertexMidMesh.w == -1 ? _clrwl_meshCenter.w : clrwl_vertexMidMesh.w);

    flw_vertexNormal = normalize(flw_vertexNormal);

    // 26.1.2: MC fog 无 FogShape，同时输出球形/圆柱距离（与 AIC 原生 _flw_main 一致）
    vec3 _flw_relPos = flw_vertexPos.xyz - flw_cameraPos;
    flw_fogDistances = vec2(sphericalDistance(_flw_relPos), cylindricalDistance(_flw_relPos));
    flw_distance = flw_fogDistances.y;

    _clrwl_shader_main();

    #ifdef _FLW_DEBUG
    _flw_ids = uvec2(stableInstanceID, baseVertex);
    #endif
}
