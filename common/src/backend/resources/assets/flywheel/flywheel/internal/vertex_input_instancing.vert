// 26.1.2 C 组: ivec2 变体。MC 的 VertexArrayCache 对非归一化整数元素强制
// glVertexAttribIPointer，overlay/light 在 shader 侧必须声明为 ivec2。
// 数据位模式与 float 绑定版本一致（overlay 位模式直读；light 经 float 中转
// 会丢失高位符号位，故直接除 256 保留原始位模式语义）。
in vec3 _flw_aPos;
in vec4 _flw_aColor;
in vec2 _flw_aTexCoord;
in ivec2 _flw_aOverlay;
in ivec2 _flw_aLight;
in vec3 _flw_aNormal;

void _flw_layoutVertex() {
    flw_vertexPos = vec4(_flw_aPos, 1.0);
    flw_vertexColor = _flw_aColor;
    flw_vertexTexCoord = _flw_aTexCoord;
    flw_vertexOverlay = _flw_aOverlay;
    flw_vertexLight = vec2(_flw_aLight) / 256.0;
    flw_vertexNormal = _flw_aNormal;
}
