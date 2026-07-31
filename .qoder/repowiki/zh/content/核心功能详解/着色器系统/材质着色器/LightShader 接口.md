# LightShader 接口

<cite>
**本文引用的文件**   
- [LightShader.java](file://common/src/api/java/dev/engine_room/flywheel/api/material/LightShader.java)
- [SimpleLightShader.java](file://common/src/lib/java/dev/engine_room/flywheel/lib/material/SimpleLightShader.java)
- [LightShaders.java](file://common/src/lib/java/dev/engine_room/flywheel/lib/material/LightShaders.java)
- [Material.java](file://common/src/api/java/dev/engine_room/flywheel/api/material/Material.java)
- [MaterialShaders.java](file://common/src/api/java/dev/engine_room/flywheel/api/material/MaterialShaders.java)
- [smooth.glsl](file://common/src/lib/resources/assets/flywheel/flywheel/light/smooth.glsl)
- [flat.glsl](file://common/src/lib/resources/assets/flywheel/flywheel/light/flat.glsl)
- [smooth_when_embedded.glsl](file://common/src/lib/resources/assets/flywheel/flywheel/light/smooth_when_embedded.glsl)
- [light.glsl（间接）](file://common/src/backend/resources/assets/flywheel/flywheel/internal/indirect/light.glsl)
- [light.glsl（实例化）](file://common/src/backend/resources/assets/flywheel/flywheel/internal/instancing/light.glsl)
- [common.frag](file://common/src/backend/resources/assets/flywheel/flywheel/internal/common.frag)
</cite>

## 目录
1. [简介](#简介)
2. [项目结构](#项目结构)
3. [核心组件](#核心组件)
4. [架构总览](#架构总览)
5. [详细组件分析](#详细组件分析)
6. [依赖关系分析](#依赖关系分析)
7. [性能考量](#性能考量)
8. [故障排查指南](#故障排查指南)
9. [结论](#结论)
10. [附录](#附录)

## 简介
本文件围绕 Flywheel 的 LightShader 接口，系统化阐述基于 GPU 的光照着色器开发模式。内容涵盖：
- 光照模型的集成方式与参数传递机制
- 如何实现自定义光照效果（漫反射、镜面反射、环境光等）
- 内置变量与函数在光照管线中的角色
- 与 Flywheel 光照系统的交互流程
- 具体示例路径，便于快速定位实现细节

## 项目结构
LightShader 位于 API 层，作为材质系统的一部分，通过 Material 暴露给渲染管线；其实现由库层提供默认资源路径，GLSL 片段着色器则定义具体的光照计算逻辑。

```mermaid
graph TB
A["API: LightShader 接口"] --> B["库: SimpleLightShader 记录类型"]
B --> C["库: LightShaders 预置项"]
C --> D["资源: smooth.glsl / flat.glsl / smooth_when_embedded.glsl"]
A --> E["API: Material 接口"]
E --> F["API: MaterialShaders 接口"]
D --> G["内部: common.frag调用 flw_shaderLight"]
D --> H["内部: light.glsl间接/实例化"]
```

图表来源
- [LightShader.java:1-14](file://common/src/api/java/dev/engine_room/flywheel/api/material/LightShader.java#L1-L14)
- [SimpleLightShader.java:1-8](file://common/src/lib/java/dev/engine_room/flywheel/lib/material/SimpleLightShader.java#L1-L8)
- [LightShaders.java:1-13](file://common/src/lib/java/dev/engine_room/flywheel/lib/material/LightShaders.java#L1-L13)
- [Material.java:1-103](file://common/src/api/java/dev/engine_room/flywheel/api/material/Material.java#L1-L103)
- [MaterialShaders.java:1-19](file://common/src/api/java/dev/engine_room/flywheel/api/material/MaterialShaders.java#L1-L19)
- [smooth.glsl:1-11](file://common/src/lib/resources/assets/flywheel/flywheel/light/smooth.glsl#L1-L11)
- [flat.glsl:1-7](file://common/src/lib/resources/assets/flywheel/flywheel/light/flat.glsl#L1-L7)
- [smooth_when_embedded.glsl:1-13](file://common/src/lib/resources/assets/flywheel/flywheel/light/smooth_when_embedded.glsl#L1-L13)
- [light.glsl（间接）:1-18](file://common/src/backend/resources/assets/flywheel/flywheel/internal/indirect/light.glsl#L1-L18)
- [light.glsl（实例化）:1-13](file://common/src/backend/resources/assets/flywheel/flywheel/internal/instancing/light.glsl#L1-L13)
- [common.frag:59-114](file://common/src/backend/resources/assets/flywheel/flywheel/internal/common.frag#L59-L114)

章节来源
- [LightShader.java:1-14](file://common/src/api/java/dev/engine_room/flywheel/api/material/LightShader.java#L1-L14)
- [Material.java:1-103](file://common/src/api/java/dev/engine_room/flywheel/api/material/Material.java#L1-L103)

## 核心组件
- LightShader 接口：用于指定控制材质上 GPU 光照的着色器资源位置。路径前缀 flywheel/ 会被隐式添加。
- SimpleLightShader：轻量实现，以 ResourceLocation 形式返回着色器源路径。
- LightShaders：提供常用光照着色器预设（平滑、平面、嵌入时平滑）。
- Material：材质接口，包含 useLight、cardinalLightingMode、ambientOcclusion 等开关，决定光照参与方式。
- MaterialShaders：顶点/片段着色器对，与 LightShader 共同构成完整渲染配置。

章节来源
- [LightShader.java:1-14](file://common/src/api/java/dev/engine_room/flywheel/api/material/LightShader.java#L1-L14)
- [SimpleLightShader.java:1-8](file://common/src/lib/java/dev/engine_room/flywheel/lib/material/SimpleLightShader.java#L1-L8)
- [LightShaders.java:1-13](file://common/src/lib/java/dev/engine_room/flywheel/lib/material/LightShaders.java#L1-L13)
- [Material.java:1-103](file://common/src/api/java/dev/engine_room/flywheel/api/material/Material.java#L1-L103)
- [MaterialShaders.java:1-19](file://common/src/api/java/dev/engine_room/flywheel/api/material/MaterialShaders.java#L1-L19)

## 架构总览
LightShader 通过 Material 接入渲染管线，最终在通用片段着色器中调用 flw_shaderLight() 钩子执行光照计算。不同 GLSL 文件实现不同的光照模型，并读取统一的光照数据缓冲区。

```mermaid
sequenceDiagram
participant Mat as "材质(Material)"
participant LS as "LightShader"
participant GLSL as "flw_shaderLight(GLSL)"
participant Core as "common.frag"
participant LUT as "light.glsl(间接/实例化)"
Mat->>LS : source()
LS-->>Mat : ResourceLocation("flywheel/light/*.glsl")
Core->>GLSL : 调用 flw_shaderLight()
GLSL->>LUT : 查询光照 LUT/区块索引
LUT-->>GLSL : 返回光照数据
GLSL-->>Core : 更新 flw_fragLight / flw_fragColor
```

图表来源
- [Material.java:1-103](file://common/src/api/java/dev/engine_room/flywheel/api/material/Material.java#L1-L103)
- [LightShader.java:1-14](file://common/src/api/java/dev/engine_room/flywheel/api/material/LightShader.java#L1-L14)
- [smooth.glsl:1-11](file://common/src/lib/resources/assets/flywheel/flywheel/light/smooth.glsl#L1-L11)
- [flat.glsl:1-7](file://common/src/lib/resources/assets/flywheel/flywheel/light/flat.glsl#L1-L7)
- [light.glsl（间接）:1-18](file://common/src/backend/resources/assets/flywheel/flywheel/internal/indirect/light.glsl#L1-L18)
- [light.glsl（实例化）:1-13](file://common/src/backend/resources/assets/flywheel/flywheel/internal/instancing/light.glsl#L1-L13)
- [common.frag:59-114](file://common/src/backend/resources/assets/flywheel/flywheel/internal/common.frag#L59-L114)

## 详细组件分析

### LightShader 接口与实现
- 职责：声明光照着色器的资源位置，供渲染阶段加载与编译。
- 约定：ResourceLocation 的路径前缀 flywheel/ 自动注入，开发者无需手动添加。
- 默认实现：SimpleLightShader 以记录类型承载路径；LightShaders 提供常用预设。

```mermaid
classDiagram
class LightShader {
+source() ResourceLocation
}
class SimpleLightShader {
+source() ResourceLocation
}
class LightShaders {
+SMOOTH_WHEN_EMBEDDED : LightShader
+SMOOTH : LightShader
+FLAT : LightShader
}
LightShader <|.. SimpleLightShader
LightShaders --> LightShader : "提供预设"
```

图表来源
- [LightShader.java:1-14](file://common/src/api/java/dev/engine_room/flywheel/api/material/LightShader.java#L1-L14)
- [SimpleLightShader.java:1-8](file://common/src/lib/java/dev/engine_room/flywheel/lib/material/SimpleLightShader.java#L1-L8)
- [LightShaders.java:1-13](file://common/src/lib/java/dev/engine_room/flywheel/lib/material/LightShaders.java#L1-L13)

章节来源
- [LightShader.java:1-14](file://common/src/api/java/dev/engine_room/flywheel/api/material/LightShader.java#L1-L14)
- [SimpleLightShader.java:1-8](file://common/src/lib/java/dev/engine_room/flywheel/lib/material/SimpleLightShader.java#L1-L8)
- [LightShaders.java:1-13](file://common/src/lib/java/dev/engine_room/flywheel/lib/material/LightShaders.java#L1-L13)

### 材质与光照开关
- Material.useLight：是否启用块/天空光照。
- Material.cardinalLightingMode：主方向光照模式（影响漫反射因子计算）。
- Material.ambientOcclusion：是否应用近邻几何的环境光遮蔽。
- Material.shaders().fragmentSource()/vertexSource()：与 LightShader 配合完成片段/顶点着色。

章节来源
- [Material.java:1-103](file://common/src/api/java/dev/engine_room/flywheel/api/material/Material.java#L1-L103)
- [MaterialShaders.java:1-19](file://common/src/api/java/dev/engine_room/flywheel/api/material/MaterialShaders.java#L1-L19)

### 内置 GLSL 变量与函数（光照相关）
- 输入与状态
  - flw_vertexPos.xyz：世界空间顶点位置
  - flw_vertexNormal：法线
  - flw_material.*：材质属性（如 ambientOcclusion、cardinalLightingMode）
  - flw_renderOrigin：渲染原点（用于方块级光照采样）
- 输出与中间值
  - flw_fragLight：累积光照强度
  - flw_fragColor：当前片段颜色
- 关键函数
  - flw_light(pos, normal, out)：综合光照计算（含漫反射/环境等），结果写入 FlwLightAo
  - flw_lightFetch(blockPos, out)：按块坐标获取嵌入式光照
  - diffuse()/diffuseNether()/diffuseFromLightDirections()：主方向光照漫反射因子
  - _flw_diffuseFactor()：根据 cardinalLightingMode 选择漫反射策略

章节来源
- [smooth.glsl:1-11](file://common/src/lib/resources/assets/flywheel/flywheel/light/smooth.glsl#L1-L11)
- [flat.glsl:1-7](file://common/src/lib/resources/assets/flywheel/flywheel/light/flat.glsl#L1-L7)
- [smooth_when_embedded.glsl:1-13](file://common/src/lib/resources/assets/flywheel/flywheel/light/smooth_when_embedded.glsl#L1-L13)
- [common.frag:59-114](file://common/src/backend/resources/assets/flywheel/flywheel/internal/common.frag#L59-L114)

### 光照数据访问（间接与实例化）
- 间接路径使用 std430 buffer 绑定，提供 _flw_indexLut 与 _flw_indexLight 辅助函数。
- 实例化路径使用 usamplerBuffer 纹理缓冲，同样提供同名辅助函数。
- 两者均包含 light_lut.glsl 的 include，确保 LUT 结构一致。

章节来源
- [light.glsl（间接）:1-18](file://common/src/backend/resources/assets/flywheel/flywheel/internal/indirect/light.glsl#L1-L18)
- [light.glsl（实例化）:1-13](file://common/src/backend/resources/assets/flywheel/flywheel/internal/instancing/light.glsl#L1-L13)

### 常见光照效果实现示例（路径指引）
- 平滑光照（含 AO）：参考 smooth.glsl，使用 flw_light 计算并依据 flw_material.ambientOcclusion 衰减颜色。
- 平面光照（块级采样）：参考 flat.glsl，使用 flw_lightFetch 按块坐标取色并叠加到 flw_fragLight。
- 嵌入时平滑光照：参考 smooth_when_embedded.glsl，仅在 FLW_EMBEDDED 宏下启用 flw_light 计算。

章节来源
- [smooth.glsl:1-11](file://common/src/lib/resources/assets/flywheel/flywheel/light/smooth.glsl#L1-L11)
- [flat.glsl:1-7](file://common/src/lib/resources/assets/flywheel/flywheel/light/flat.glsl#L1-L7)
- [smooth_when_embedded.glsl:1-13](file://common/src/lib/resources/assets/flywheel/flywheel/light/smooth_when_embedded.glsl#L1-L13)

### 自定义光照开发模式
- 步骤
  1) 创建 GLSL 片段函数 flw_shaderLight()，在其中调用 flw_light 或 flw_lightFetch 进行光照计算。
  2) 根据需要读写 flw_fragLight、flw_fragColor，结合 flw_material.ambientOcclusion 控制 AO。
  3) 将 GLSL 放入 flywheel/light/ 命名空间，并通过 LightShader.source() 返回 ResourceLocation。
  4) 在 Material 中设置 useLight=true，并根据需求配置 cardinalLightingMode 与 ambientOcclusion。
- 关键点
  - 所有内置光照函数与变量均在 common.frag 与 light_lut.glsl 中定义，需保持命名一致。
  - 间接/实例化两种后端对 LUT 的访问方式不同，但接口一致，避免直接耦合底层实现。

章节来源
- [common.frag:59-114](file://common/src/backend/resources/assets/flywheel/flywheel/internal/common.frag#L59-L114)
- [light.glsl（间接）:1-18](file://common/src/backend/resources/assets/flywheel/flywheel/internal/indirect/light.glsl#L1-L18)
- [light.glsl（实例化）:1-13](file://common/src/backend/resources/assets/flywheel/flywheel/internal/instancing/light.glsl#L1-L13)

### 光照计算流程图（算法视角）
```mermaid
flowchart TD
Start(["进入 flw_shaderLight"]) --> Choose["选择光照模式<br/>平滑/平面/嵌入时平滑"]
Choose --> Smooth{"平滑模式?"}
Smooth --> |是| CalcSmooth["调用 flw_light(pos, normal, out)<br/>更新 flw_fragLight"]
Smooth --> |否| Flat{"平面模式?"}
Flat --> |是| FetchBlock["调用 flw_lightFetch(blockPos, out)<br/>更新 flw_fragLight"]
Flat --> |否| Embedded{"嵌入模式?"}
Embedded --> |是| CheckMacro["检查 FLW_EMBEDDED 宏"]
CheckMacro --> |开启| CalcSmooth
CheckMacro --> |关闭| End(["退出"])
CalcSmooth --> AO{"启用 AO?"}
AO --> |是| ApplyAO["flw_fragColor.rgb *= light.ao"]
AO --> |否| End
FetchBlock --> End
```

图表来源
- [smooth.glsl:1-11](file://common/src/lib/resources/assets/flywheel/flywheel/light/smooth.glsl#L1-L11)
- [flat.glsl:1-7](file://common/src/lib/resources/assets/flywheel/flywheel/light/flat.glsl#L1-L7)
- [smooth_when_embedded.glsl:1-13](file://common/src/lib/resources/assets/flywheel/flywheel/light/smooth_when_embedded.glsl#L1-L13)

## 依赖关系分析
- API 层仅暴露 LightShader 与 Material 等抽象，不依赖具体 GLSL。
- 库层提供 SimpleLightShader 与 LightShaders 预设，指向 flywheel/light/*.glsl。
- 运行时由 common.frag 调用 flw_shaderLight()，再由各 GLSL 文件访问 light_lut.glsl 提供的 LUT 与辅助函数。

```mermaid
graph LR
API_LS["LightShader 接口"] --> LIB_IMPL["SimpleLightShader"]
LIB_IMPL --> PRESET["LightShaders 预设"]
PRESET --> RES_GLSL["flywheel/light/*.glsl"]
API_MAT["Material 接口"] --> PIPELINE["common.frag 管线"]
RES_GLSL --> PIPELINE
PIPELINE --> LUT["light_lut.glsl"]
```

图表来源
- [LightShader.java:1-14](file://common/src/api/java/dev/engine_room/flywheel/api/material/LightShader.java#L1-L14)
- [SimpleLightShader.java:1-8](file://common/src/lib/java/dev/engine_room/flywheel/lib/material/SimpleLightShader.java#L1-L8)
- [LightShaders.java:1-13](file://common/src/lib/java/dev/engine_room/flywheel/lib/material/LightShaders.java#L1-L13)
- [Material.java:1-103](file://common/src/api/java/dev/engine_room/flywheel/api/material/Material.java#L1-L103)
- [common.frag:59-114](file://common/src/backend/resources/assets/flywheel/flywheel/internal/common.frag#L59-L114)

章节来源
- [LightShader.java:1-14](file://common/src/api/java/dev/engine_room/flywheel/api/material/LightShader.java#L1-L14)
- [Material.java:1-103](file://common/src/api/java/dev/engine_room/flywheel/api/material/Material.java#L1-L103)

## 性能考量
- 优先使用内置 flw_light/flw_lightFetch，避免重复实现复杂光照计算。
- 合理设置 cardinalLightingMode，减少不必要的分支与采样。
- 在不需要 AO 时关闭 ambientOcclusion，降低逐像素乘法开销。
- 选择合适的后端（间接/实例化）以减少 LUT 访问成本。

[本节为通用指导，不涉及具体文件分析]

## 故障排查指南
- 光照未生效
  - 检查 Material.useLight 是否为 true。
  - 确认 LightShader.source() 指向正确的 flywheel/light/*.glsl。
  - 验证 common.frag 是否调用了 flw_shaderLight()。
- 光照异常或闪烁
  - 核对 flw_vertexPos 与 flw_vertexNormal 是否正确传入。
  - 检查 flw_renderOrigin 与块坐标转换是否一致。
  - 确认 light_lut.glsl 的 LUT 绑定与索引函数未被覆盖。
- 嵌入模式下无光照
  - 确认 FLW_EMBEDDED 宏已正确定义。

章节来源
- [Material.java:1-103](file://common/src/api/java/dev/engine_room/flywheel/api/material/Material.java#L1-L103)
- [common.frag:59-114](file://common/src/backend/resources/assets/flywheel/flywheel/internal/common.frag#L59-L114)
- [light.glsl（间接）:1-18](file://common/src/backend/resources/assets/flywheel/flywheel/internal/indirect/light.glsl#L1-L18)
- [light.glsl（实例化）:1-13](file://common/src/backend/resources/assets/flywheel/flywheel/internal/instancing/light.glsl#L1-L13)

## 结论
LightShader 为 Flywheel 材质系统提供了灵活且可扩展的光照接入点。通过统一的 flw_shaderLight 钩子与内置函数，开发者可以便捷地实现多种光照效果，并与 Flywheel 的光照数据系统无缝协作。遵循本文的模式与最佳实践，可高效构建高质量、高性能的自定义光照着色器。

[本节为总结性内容，不涉及具体文件分析]

## 附录
- 常用预设
  - SMOOTH：平滑光照（含 AO）
  - FLAT：平面光照（块级采样）
  - SMOOTH_WHEN_EMBEDDED：嵌入时平滑光照
- 关键变量与函数路径
  - flw_light / flw_lightFetch：见 smooth.glsl、flat.glsl
  - _flw_diffuseFactor / diffuse*：见 common.frag
  - LUT 访问：见 light.glsl（间接/实例化）

章节来源
- [LightShaders.java:1-13](file://common/src/lib/java/dev/engine_room/flywheel/lib/material/LightShaders.java#L1-L13)
- [smooth.glsl:1-11](file://common/src/lib/resources/assets/flywheel/flywheel/light/smooth.glsl#L1-L11)
- [flat.glsl:1-7](file://common/src/lib/resources/assets/flywheel/flywheel/light/flat.glsl#L1-L7)
- [common.frag:59-114](file://common/src/backend/resources/assets/flywheel/flywheel/internal/common.frag#L59-L114)
- [light.glsl（间接）:1-18](file://common/src/backend/resources/assets/flywheel/flywheel/internal/indirect/light.glsl#L1-L18)
- [light.glsl（实例化）:1-13](file://common/src/backend/resources/assets/flywheel/flywheel/internal/instancing/light.glsl#L1-L13)