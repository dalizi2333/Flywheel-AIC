// PLAN_IRIS_EMBEDDING.md S3: 嵌入点顶点布局输入（Iris terrain 扩展格式）。
// in 声明顺序 = GL attribute location（0-9），与 IrisVertex LAYOUT 声明顺序一致。
// clrwl_vertex* 全局变量名是嵌入点契约（shaderpack 的 clrwl vsh 读取），不得改名。
in vec3 _flw_aPos;
in vec4 _flw_aColor;
in vec2 _flw_aTexCoord;
in vec2 _flw_aLight;
in vec4 _flw_aNormal;
in vec2 _clrwl_aEntity;
in vec2 _clrwl_aMidTexCoord;
in vec4 _clrwl_aTangent;
in vec4 _clrwl_aMidBlock;
in vec2 _flw_aOverlay;

// 嵌入点扩展顶点数据（本函数赋值；pack 的 clrwl vsh 消费）——声明必须在赋值前
vec2 clrwl_vertexEntity;
// 契约语义对齐 Colorwheel：mc_midTexCoord 按原版为 vec4（Colorwheel 用 AST 做
// 可变维度变换，Bliss 等 pack 按 vec4 写法 matrix*midTexCoord）；mellow 的
// .xy/.t 用法在 vec4 下同样成立
vec4 clrwl_vertexMidTexCoord;
vec4 clrwl_vertexTangent;
vec4 clrwl_vertexMidMesh;

void _clrwl_layoutVertex() {
    flw_vertexPos = vec4(_flw_aPos, 1.0);
    flw_vertexColor = _flw_aColor;
    flw_vertexTexCoord = _flw_aTexCoord;
    // Integer vertex attributes explode on some drivers for some draw calls, so get the driver
    // to cast the int to a float so we can cast it back to an int and reliably get a sane value.
    flw_vertexOverlay = ivec2(_flw_aOverlay);
    flw_vertexLight = _flw_aLight / 256.0;
    flw_vertexNormal = _flw_aNormal.xyz; // w is garbage
    clrwl_vertexEntity = _clrwl_aEntity;
    clrwl_vertexMidTexCoord = vec4(_clrwl_aMidTexCoord, 0.0, 1.0);
    clrwl_vertexTangent = _clrwl_aTangent;
    clrwl_vertexMidMesh = _clrwl_aMidBlock;
}
