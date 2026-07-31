# GLSL API 参考

<cite>
**本文引用的文件**   
- [common.vert](file://common/src/backend/resources/assets/flywheel/flywheel/internal/common.vert)
- [common.frag](file://common/src/backend/resources/assets/flywheel/flywheel/internal/common.frag)
- [material.glsl](file://docs/flywheel/api/stage/material.glsl)
- [frame.glsl](file://docs/flywheel/api/uniforms/frame.glsl)
- [level.glsl](file://docs/flywheel/api/uniforms/level.glsl)
- [player.glsl](file://docs/flywheel/api/uniforms/player.glsl)
- [fog.glsl](file://docs/flywheel/api/uniforms/fog.glsl)
- [glsl-api.md](file://docs/flywheel/api/glsl-api.md)
</cite>

## 目录
1. [简介](#简介)
2. [项目结构](#项目结构)
3. [核心组件](#核心组件)
4. [架构总览](#架构总览)
5. [详细组件分析](#详细组件分析)
6. [依赖关系分析](#依赖关系分析)
7. [性能注意事项](#性能注意事项)
8. [故障排查指南](#故障排查指南)
9. [结论](#结论)
10. [附录](#附录)

## 简介
本参考文档面向使用 Flywheel 后端编写自定义着色器的开发者，系统化说明 GLSL API 的内置变量、材质数据结构、统一变量（帧信息、关卡信息、玩家信息等）、以及常用函数库与处理流程。文档基于仓库中的内部资源与文档定义进行整理，确保与实际实现一致。

## 项目结构
Flywheel 的 GLSL API 由“阶段预置”和“全局统一变量”两部分组成：
- 阶段预置：顶点阶段、片段阶段、材质阶段等公共头文件，提供顶点输入、材质常量、基础工具函数。
- 全局统一变量：帧信息、关卡信息、玩家信息、雾效参数等，所有阶段均可访问。

```mermaid
graph TB
subgraph "阶段预置"
V["顶点阶段<br/>common.vert"]
F["片段阶段<br/>common.frag"]
M["材质阶段<br/>material.glsl"]
end
subgraph "全局统一变量"
U1["帧信息<br/>frame.glsl"]
U2["关卡信息<br/>level.glsl"]
U3["玩家信息<br/>player.glsl"]
U4["雾效参数<br/>fog.glsl"]
end
V --> F
M --> F
U1 --> V
U1 --> F
U2 --> F
U3 --> F
U4 --> F
```

**图示来源** 
- [common.vert:1-104](file://common/src/backend/resources/assets/flywheel/flywheel/internal/common.vert#L1-L104)
- [common.frag:1-211](file://common/src/backend/resources/assets/flywheel/flywheel/internal/common.frag#L1-L211)
- [material.glsl:1-38](file://docs/flywheel/api/stage/material.glsl#L1-L38)
- [frame.glsl:1-55](file://docs/flywheel/api/uniforms/frame.glsl#L1-L55)
- [level.glsl:1-36](file://docs/flywheel/api/uniforms/level.glsl#L1-L36)
- [player.glsl:1-32](file://docs/flywheel/api/uniforms/player.glsl#L1-L32)
- [fog.glsl:1-4](file://docs/flywheel/api/uniforms/fog.glsl#L1-L4)

**章节来源**
- [glsl-api.md:1-36](file://docs/flywheel/api/glsl-api.md#L1-L36)

## 核心组件
- 顶点阶段入口与布局：顶点阶段通过统一的入口函数完成顶点布局、实例化变换、法线归一化、距离计算与裁剪空间坐标输出。
- 片段阶段管线：片段阶段负责纹理采样、材质处理、光照叠加、覆盖层混合、雾效过滤与 OIT（顺序无关透明）分支。
- 材质结构与常量：材质结构体包含深度测试、透明度模式、写入掩码、覆盖层与光照开关、基数光照模式等。
- 全局统一变量：帧信息（视图/投影矩阵、相机状态、时间）、关卡信息（天空颜色、光照方向、昼夜、天气、维度）、玩家信息（眼位置、队伍颜色、亮度、手持光源、姿态）、雾效参数（颜色、范围、形状）。

**章节来源**
- [common.vert:78-103](file://common/src/backend/resources/assets/flywheel/flywheel/internal/common.vert#L78-L103)
- [common.frag:87-211](file://common/src/backend/resources/assets/flywheel/flywheel/internal/common.frag#L87-L211)
- [material.glsl:26-37](file://docs/flywheel/api/stage/material.glsl#L26-L37)
- [frame.glsl:14-42](file://docs/flywheel/api/uniforms/frame.glsl#L14-L42)
- [level.glsl:1-36](file://docs/flywheel/api/uniforms/level.glsl#L1-L36)
- [player.glsl:1-32](file://docs/flywheel/api/uniforms/player.glsl#L1-L32)
- [fog.glsl:1-4](file://docs/flywheel/api/uniforms/fog.glsl#L1-L4)

## 架构总览
下图展示顶点阶段到片段阶段的调用链路与数据流，包括内置变量与材质处理的交互。

```mermaid
sequenceDiagram
participant VS as "顶点阶段(common.vert)"
participant FS as "片段阶段(common.frag)"
participant MAT as "材质阶段(material.glsl)"
participant UNIF as "统一变量(frame/level/player/fog)"
VS->>VS : "_flw_main(instance, stableInstanceID, baseVertex)"
VS->>VS : "_flw_layoutVertex()"
VS->>VS : "flw_instanceVertex(instance)"
VS->>VS : "flw_materialVertex()"
VS->>VS : "normalize(flw_vertexNormal)"
VS->>UNIF : "读取帧/关卡/玩家/雾统一变量"
VS-->>FS : "输出顶点属性(位置、法线、UV、颜色、光照等)"
FS->>FS : "texture(flw_diffuseTex, flw_vertexTexCoord)"
FS->>MAT : "flw_materialFragment()"
FS->>FS : "flw_shaderLight() 叠加光照"
FS->>FS : "可选 OIT 分支(深度范围/系数收集/评估)"
FS-->>FS : "输出最终颜色(_flw_outputColor 或 OIT out)"
```

**图示来源** 
- [common.vert:78-103](file://common/src/backend/resources/assets/flywheel/flywheel/internal/common.vert#L78-L103)
- [common.frag:87-211](file://common/src/backend/resources/assets/flywheel/flywheel/internal/common.frag#L87-L211)
- [material.glsl:26-37](file://docs/flywheel/api/stage/material.glsl#L26-L37)
- [frame.glsl:14-42](file://docs/flywheel/api/uniforms/frame.glsl#L14-L42)
- [level.glsl:1-36](file://docs/flywheel/api/uniforms/level.glsl#L1-L36)
- [player.glsl:1-32](file://docs/flywheel/api/uniforms/player.glsl#L1-L32)
- [fog.glsl:1-4](file://docs/flywheel/api/uniforms/fog.glsl#L1-L4)

## 详细组件分析

### 顶点阶段（common.vert）
- 入口函数：_flw_main 接收实例、稳定实例 ID 与基顶点索引，执行布局、实例化、材质顶点处理。
- 内置顶点属性：
  - flw_vertexPos：世界空间顶点位置
  - flw_vertexNormal：世界空间法线（随后归一化）
  - flw_vertexTexCoord：纹理坐标
  - flw_vertexColor：顶点颜色
  - flw_vertexOverlay：覆盖层索引
  - flw_vertexLight：光照采样索引
  - flw_vertexId：当前顶点 ID（相对基顶点）
- 距离与裁剪：
  - flw_distance：基于雾距离计算的标量
  - gl_Position：裁剪空间坐标（由视图投影矩阵乘以世界位置）
- 调试与嵌入：
  - _FLW_DEBUG：输出实例与顶点 ID
  - FLW_EMBEDDED：应用模型矩阵与法线矩阵

```mermaid
flowchart TD
Start(["进入 _flw_main"]) --> Layout["_flw_layoutVertex()"]
Layout --> Instance["flw_instanceVertex(instance)"]
Instance --> MaterialV["flw_materialVertex()"]
MaterialV --> Normalize["归一化 flw_vertexNormal"]
Normalize --> Dist["计算 flw_distance (雾距离)"]
Dist --> Clip["计算 gl_Position = flw_viewProjection * flw_vertexPos"]
Clip --> Debug{"是否启用调试?"}
Debug --> |是| OutIds["输出 _flw_ids"]
Debug --> |否| End(["结束"])
OutIds --> End
```

**图示来源** 
- [common.vert:78-103](file://common/src/backend/resources/assets/flywheel/flywheel/internal/common.vert#L78-L103)

**章节来源**
- [common.vert:78-103](file://common/src/backend/resources/assets/flywheel/flywheel/internal/common.vert#L78-L103)

### 片段阶段（common.frag）
- 纹理采样：从漫反射纹理采样得到 flw_sampleColor，并与顶点颜色混合为 flw_fragColor。
- 材质处理：调用 flw_materialFragment() 根据材质结构体调整渲染行为。
- 覆盖层与光照：
  - 若启用覆盖层，按索引从覆盖纹理采样并混合。
  - 若启用光照，从光照纹理采样并按 flw_fragLight 索引获取颜色。
- 丢弃与雾效：
  - 可选 discard 优化（保守深度扩展）。
  - 应用雾效过滤器 flw_fogFilter()。
- OIT（顺序无关透明）：
  - 线性深度计算、噪声抖动、透射率计算、系数收集与评估分支。

```mermaid
flowchart TD
S(["进入 _flw_main"]) --> Sample["采样漫反射纹理 -> flw_sampleColor"]
Sample --> MixColor["flw_fragColor = flw_vertexColor * flw_sampleColor"]
MixColor --> MatFrag["flw_materialFragment()"]
MatFrag --> Overlay{"useOverlay ?"}
Overlay --> |是| FetchOverlay["按 flw_fragOverlay 采样覆盖层并混合"]
Overlay --> |否| LightCheck{"useLight ?"}
FetchOverlay --> LightCheck
LightCheck --> |是| FetchLight["按 flw_fragLight 采样光照纹理并混合"]
LightCheck --> |否| Discard{"_FLW_USE_DISCARD ?"}
FetchLight --> Discard
Discard --> |是| CheckDiscard["flw_discardPredicate(color) 可能丢弃"]
Discard --> |否| Diffuse["_flw_diffuseFactor() 漫反射因子"]
CheckDiscard --> Diffuse
Diffuse --> Fog["应用雾效 flw_fogFilter()"]
Fog --> OIT{"_FLW_OIT ?"}
OIT --> |是| OITBranch["OIT 分支：线性深度/噪声/透射率/系数收集或评估"]
OIT --> |否| Output["_flw_outputColor = color"]
OITBranch --> End(["结束"])
Output --> End
```

**图示来源** 
- [common.frag:87-211](file://common/src/backend/resources/assets/flywheel/flywheel/internal/common.frag#L87-L211)

**章节来源**
- [common.frag:87-211](file://common/src/backend/resources/assets/flywheel/flywheel/internal/common.frag#L87-L211)

### 材质结构与常量（material.glsl）
- FlwMaterial 结构体字段：
  - blur：模糊开关
  - mipmap：mipmap 开关
  - backfaceCulling：背面剔除开关
  - polygonOffset：多边形偏移开关
  - depthTest：深度测试模式（枚举常量）
  - transparency：透明度模式（枚举常量）
  - writeMask：写入掩码（颜色/深度组合）
  - useOverlay：是否启用覆盖层
  - useLight：是否启用光照纹理
  - cardinalLightingMode：基数光照模式（关闭/区块/实体）
- 常量定义：
  - 深度测试常量：FLW_MAT_DEPTH_TEST_*
  - 透明度常量：FLW_MAT_TRANSPARENCY_*
  - 写入掩码常量：FLW_MAT_WRITE_MASK_*
  - 基数光照模式常量：FLW_MAT_CARDINAL_LIGHTING_MODE_*

```mermaid
classDiagram
class FlwMaterial {
+bool blur
+bool mipmap
+bool backfaceCulling
+bool polygonOffset
+uint depthTest
+uint transparency
+uint writeMask
+bool useOverlay
+bool useLight
+uint cardinalLightingMode
}
```

**图示来源** 
- [material.glsl:26-37](file://docs/flywheel/api/stage/material.glsl#L26-L37)

**章节来源**
- [material.glsl:1-38](file://docs/flywheel/api/stage/material.glsl#L1-L38)

### 统一变量（frame/level/player/fog）
- 帧信息（frame.glsl）：
  - 视锥体平面、视图/投影矩阵及其逆与前值
  - 渲染原点、相机位置/朝向/旋转（当前与前值）
  - 视口尺寸、纵横比、默认线宽、视距
  - 时间相关：ticks、partialTick、renderTicks、renderSeconds、systemSeconds、systemMillis
  - 相机环境：流体/方块内检测（常量）
- 关卡信息（level.glsl）：
  - 天空与云颜色
  - 主/次光源方向
  - 天数、日内时间、天光存在标志
  - 太阳角度、月亮亮度与相位
  - 天气：下雨/雷暴等级
  - 天空变暗、恒定环境光
  - 维度标识（常量）
- 玩家信息（player.glsl）：
  - 眼睛位置、队伍颜色（含团队色标志）
  - 眼睛处亮度、手持光源亮度
  - 眼睛所处流体/方块（常量）
  - 玩家姿态：蹲伏、睡眠、游泳、滑翔
  - 按键状态（Shift）、游戏模式（生存/创造/冒险/旁观）
- 雾效参数（fog.glsl）：
  - 雾颜色、范围、形状（用于距离计算）

**章节来源**
- [frame.glsl:14-42](file://docs/flywheel/api/uniforms/frame.glsl#L14-L42)
- [level.glsl:1-36](file://docs/flywheel/api/uniforms/level.glsl#L1-L36)
- [player.glsl:1-32](file://docs/flywheel/api/uniforms/player.glsl#L1-L32)
- [fog.glsl:1-4](file://docs/flywheel/api/uniforms/fog.glsl#L1-L4)

### 通用函数（common.glsl）
- 光照查询：
  - flw_light(worldPos, normal, out light)：在世界位置与法线处查询光照，支持平滑插值。
  - flw_lightFetch(blockPos, out light)：按块坐标直接获取光照值，不可用返回 false。

**章节来源**
- [common.glsl:1-13](file://docs/flywheel/api/stage/common.glsl#L1-L13)

## 依赖关系分析
- 顶点阶段依赖统一变量（帧/关卡/玩家/雾）以计算裁剪空间坐标与距离。
- 片段阶段依赖材质结构体与统一变量进行纹理采样、覆盖层混合、光照叠加与雾效过滤。
- OIT 分支依赖额外的纹理与缓冲区（深度范围、系数、蓝噪声），在 common.frag 中通过条件编译启用。

```mermaid
graph LR
VS["common.vert"] --> UNIF["统一变量(frame/level/player/fog)"]
VS --> FS["common.frag"]
FS --> MAT["material.glsl(FlwMaterial)"]
FS --> UNIF
FS --> OIT["OIT 纹理/缓冲(条件编译)"]
```

**图示来源** 
- [common.vert:78-103](file://common/src/backend/resources/assets/flywheel/flywheel/internal/common.vert#L78-L103)
- [common.frag:87-211](file://common/src/backend/resources/assets/flywheel/flywheel/internal/common.frag#L87-L211)
- [material.glsl:26-37](file://docs/flywheel/api/stage/material.glsl#L26-L37)
- [frame.glsl:14-42](file://docs/flywheel/api/uniforms/frame.glsl#L14-L42)
- [level.glsl:1-36](file://docs/flywheel/api/uniforms/level.glsl#L1-L36)
- [player.glsl:1-32](file://docs/flywheel/api/uniforms/player.glsl#L1-L32)
- [fog.glsl:1-4](file://docs/flywheel/api/uniforms/fog.glsl#L1-L4)

**章节来源**
- [common.vert:78-103](file://common/src/backend/resources/assets/flywheel/flywheel/internal/common.vert#L78-L103)
- [common.frag:87-211](file://common/src/backend/resources/assets/flywheel/flywheel/internal/common.frag#L87-L211)

## 性能注意事项
- 合理使用 discard：在启用保守深度扩展时，使用 flw_discardPredicate 提前丢弃不需要的片段可减少后续计算。
- OIT 开销：OIT 分支涉及多次纹理采样与噪声抖动，仅在需要顺序无关透明时启用。
- 光照与覆盖层：按需启用 useLight 与 useOverlay，避免不必要的纹理采样。
- 法线归一化：顶点阶段已对法线进行归一化，避免重复计算。
- 统一变量访问：尽量批量读取帧/关卡/玩家/雾统一变量，减少重复加载。

[本节为通用指导，不直接分析具体文件]

## 故障排查指南
- 顶点阶段问题：
  - 检查 gl_Position 是否正确计算（视图投影矩阵与位置相乘）。
  - 确认 flw_vertexNormal 已归一化。
  - 调试模式下验证 _flw_ids 输出是否符合预期。
- 片段阶段问题：
  - 漫反射纹理采样失败时，检查 flw_diffuseTex 绑定与 UV 有效性。
  - 覆盖层/光照纹理未生效时，确认 useOverlay/useLight 与索引范围。
  - OIT 异常时，检查深度范围与噪声纹理可用性。
- 统一变量问题：
  - 帧信息矩阵不一致可能导致几何错位。
  - 关卡/玩家信息缺失会导致光照与亮度异常。
  - 雾效参数错误会影响距离与颜色混合。

**章节来源**
- [common.vert:78-103](file://common/src/backend/resources/assets/flywheel/flywheel/internal/common.vert#L78-L103)
- [common.frag:87-211](file://common/src/backend/resources/assets/flywheel/flywheel/internal/common.frag#L87-L211)

## 结论
Flywheel 的 GLSL API 通过统一的顶点/片段阶段入口、材质结构体与丰富的统一变量，提供了可扩展且高效的渲染管线。开发者可依据材质与光照需求灵活组合内置函数与纹理采样，同时借助 OIT 与雾效机制实现高质量的视觉效果。遵循本文档的结构与最佳实践，有助于提升着色器代码的可维护性与性能。

[本节为总结性内容，不直接分析具体文件]

## 附录
- 类型系统与精度修饰符：
  - 向量与矩阵：vec2/3/4、mat2/3/4，建议使用 highp 精度以保证跨平台一致性。
  - 整数与无符号整数：int、uint，用于枚举与索引。
  - 布尔：bool，用于开关控制。
- 精度修饰符使用指南：
  - 位置与法线：highp vec3
  - 纹理坐标与颜色：mediump 或 highp（取决于目标设备）
  - 时间与帧信息：mediump float 通常足够
  - 索引与枚举：uint
- 使用示例与注意事项：
  - 顶点阶段：确保在 _flw_main 中调用布局与实例化函数，并在最后输出 gl_Position。
  - 片段阶段：先采样漫反射纹理，再应用材质与光照，最后进行雾效过滤。
  - 材质结构体：合理设置 depthTest、transparency、writeMask 以匹配渲染需求。
  - 统一变量：读取帧/关卡/玩家/雾信息时注意常量定义（如维度、流体、方块类型）。

[本节为补充说明，不直接分析具体文件]