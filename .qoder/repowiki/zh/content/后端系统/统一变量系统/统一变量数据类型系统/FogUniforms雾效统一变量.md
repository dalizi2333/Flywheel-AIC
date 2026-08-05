# FogUniforms雾效统一变量

<cite>
**本文引用的文件**   
- [FogUniforms.java](file://common/src/main/java/dev/engine_room/flywheel/backend/engine/uniform/FogUniforms.java)
- [fog.glsl](file://common/src/main/resources/assets/flywheel/backend/internal/uniforms/fog.glsl)
- [fog_distance.glsl](file://common/src/main/resources/assets/flywheel/backend/internal/fog_distance.glsl)
- [MaterialShaderIndices.java](file://common/src/main/java/dev/engine_room/flywheel/backend/MaterialShaderIndices.java)
- [FlwPrograms.java](file://common/src/main/java/dev/engine_room/flywheel/backend/compile/FlwPrograms.java)
- [Pipelines.java](file://common/src/main/java/dev/engine_room/flywheel/backend/compile/Pipelines.java)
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
本技术文档聚焦于 Flywheel 的雾效统一变量系统（FogUniforms），系统性阐述以下方面：
- 支持的雾效类型与数学实现：线性、指数、平方指数
- 关键字段含义与配置方法：颜色、密度、起始距离、结束距离等
- 与光照系统的交互方式及深度缓冲处理要点
- 性能影响分析与优化建议
- 不同雾效效果的示例与调试技巧

## 项目结构
围绕雾效的统一变量，主要涉及 Java 侧的 Uniform 定义与绑定、GLSL 侧的常量声明与计算函数，以及管线与程序加载时的索引映射。

```mermaid
graph TB
A["Java: FogUniforms<br/>统一变量定义"] --> B["GLSL: uniforms/fog.glsl<br/>uniform 声明"]
A --> C["GLSL: fog_distance.glsl<br/>距离计算与混合"]
D["MaterialShaderIndices.java<br/>材质着色器索引"] --> E["FlwPrograms.java<br/>程序编译/链接"]
E --> F["Pipelines.java<br/>渲染管线装配"]
C --> G["片段着色器<br/>最终颜色混合"]
```

图表来源
- [FogUniforms.java](file://common/src/main/java/dev/engine_room/flywheel/backend/engine/uniform/FogUniforms.java)
- [fog.glsl](file://common/src/main/resources/assets/flywheel/backend/internal/uniforms/fog.glsl)
- [fog_distance.glsl](file://common/src/main/resources/assets/flywheel/backend/internal/fog_distance.glsl)
- [MaterialShaderIndices.java](file://common/src/main/java/dev/engine_room/flywheel/backend/MaterialShaderIndices.java)
- [FlwPrograms.java](file://common/src/main/java/dev/engine_room/flywheel/backend/compile/FlwPrograms.java)
- [Pipelines.java](file://common/src/main/java/dev/engine_room/flywheel/backend/compile/Pipelines.java)

章节来源
- [FogUniforms.java](file://common/src/main/java/dev/engine_room/flywheel/backend/engine/uniform/FogUniforms.java)
- [fog.glsl](file://common/src/main/resources/assets/flywheel/backend/internal/uniforms/fog.glsl)
- [fog_distance.glsl](file://common/src/main/resources/assets/flywheel/backend/internal/fog_distance.glsl)
- [MaterialShaderIndices.java](file://common/src/main/java/dev/engine_room/flywheel/backend/MaterialShaderIndices.java)
- [FlwPrograms.java](file://common/src/main/java/dev/engine_room/flywheel/backend/compile/FlwPrograms.java)
- [Pipelines.java](file://common/src/main/java/dev/engine_room/flywheel/backend/compile/Pipelines.java)

## 核心组件
- FogUniforms（Java）
  - 负责在 CPU 端维护雾效参数（颜色、密度、起止距离、类型选择等），并在渲染前写入统一缓冲区或绑定到着色器阶段。
  - 典型职责包括：参数校验、单位一致性（如距离单位）、按帧更新策略、与相机/视锥体相关的裁剪优化。
- GLSL 统一变量与函数
  - uniforms/fog.glsl：声明雾效相关 uniform 变量（颜色、密度、起止距离、类型标志等）。
  - fog_distance.glsl：提供基于视图距离的雾效强度计算与颜色混合函数，支持多种雾效模型。
- 材质与管线集成
  - MaterialShaderIndices：将材质所需的着色器槽位与统一变量进行索引映射。
  - FlwPrograms / Pipelines：在程序编译与管线构建时，确保雾效 uniform 正确绑定到顶点/片段阶段。

章节来源
- [FogUniforms.java](file://common/src/main/java/dev/engine_room/flywheel/backend/engine/uniform/FogUniforms.java)
- [fog.glsl](file://common/src/main/resources/assets/flywheel/backend/internal/uniforms/fog.glsl)
- [fog_distance.glsl](file://common/src/main/resources/assets/flywheel/backend/internal/fog_distance.glsl)
- [MaterialShaderIndices.java](file://common/src/main/java/dev/engine_room/flywheel/backend/MaterialShaderIndices.java)
- [FlwPrograms.java](file://common/src/main/java/dev/engine_room/flywheel/backend/compile/FlwPrograms.java)
- [Pipelines.java](file://common/src/main/java/dev/engine_room/flywheel/backend/compile/Pipelines.java)

## 架构总览
下图展示了从 Java 层设置雾效参数到 GLSL 着色器计算的端到端流程。

```mermaid
sequenceDiagram
participant App as "应用/引擎"
participant FU as "FogUniforms(Java)"
participant UB as "统一缓冲区/Uniform绑定"
participant VS as "顶点着色器"
participant FS as "片段着色器"
participant FD as "fog_distance.glsl"
participant FB as "帧缓冲"
App->>FU : 设置雾效参数(颜色/密度/起止距离/类型)
FU->>UB : 写入统一变量
VS-->>FS : 传递顶点属性(位置/法线/UV等)
FS->>FD : 计算视图距离与雾强度
FD-->>FS : 返回雾混合系数
FS->>FB : 输出最终像素颜色(材质色与雾色混合)
```

图表来源
- [FogUniforms.java](file://common/src/main/java/dev/engine_room/flywheel/backend/engine/uniform/FogUniforms.java)
- [fog.glsl](file://common/src/main/resources/assets/flywheel/backend/internal/uniforms/fog.glsl)
- [fog_distance.glsl](file://common/src/main/resources/assets/flywheel/backend/internal/fog_distance.glsl)

## 详细组件分析

### 雾效类型与数学公式
- 线性雾（Linear）
  - 强度随距离线性增长，常用于近景清晰、远景渐隐的效果。
  - 典型形式：f(d) = clamp((d - near) / (far - near), 0, 1)
  - 适用场景：需要可控的近远过渡范围，避免远处过曝或过暗。
- 指数雾（Exponential）
  - 强度随距离呈指数增长，适合营造自然的大气感。
  - 典型形式：f(d) = 1 - exp(-density * d)
  - 适用场景：强调远处快速衰减，营造朦胧氛围。
- 平方指数雾（Exponential Squared）
  - 强度随距离的平方指数增长，衰减更快，适合浓雾或体积感强的效果。
  - 典型形式：f(d) = 1 - exp(-(density * d)^2)
  - 适用场景：强雾化、远距离快速融合背景。

注意：实际实现中，距离 d 通常取视图空间下的 Z 值或欧氏距离；具体以 fog_distance.glsl 中的实现为准。

章节来源
- [fog.glsl](file://common/src/main/resources/assets/flywheel/backend/internal/uniforms/fog.glsl)
- [fog_distance.glsl](file://common/src/main/resources/assets/flywheel/backend/internal/fog_distance.glsl)

### 字段说明与配置方法
- 颜色（Color）
  - 用于与材质颜色进行混合的背景色，常见为天空色或环境色。
  - 建议在 Java 层通过 FogUniforms 设置，并确保与光照/环境一致。
- 密度（Density）
  - 控制雾的浓度，数值越大雾越浓。
  - 指数类雾效对密度更敏感，需合理调参避免过早饱和。
- 起始距离（Near）与结束距离（Far）
  - 线性雾的关键参数，决定雾开始和完全覆盖的距离区间。
  - 建议根据场景尺度与相机 FOV 调整，避免过短导致突兀过渡。
- 类型选择（Type Flag）
  - 切换线性/指数/平方指数模式，通常在运行时根据需求动态切换。

章节来源
- [FogUniforms.java](file://common/src/main/java/dev/engine_room/flywheel/backend/engine/uniform/FogUniforms.java)
- [fog.glsl](file://common/src/main/resources/assets/flywheel/backend/internal/uniforms/fog.glsl)

### 与光照系统的交互
- 雾效通常在片段着色器中对材质颜色进行后处理混合，不影响光照计算本身。
- 若使用阴影或间接光照，需确保雾效不破坏深度一致性；必要时在深度 pass 中禁用雾效。
- 对于透明物体，雾效混合顺序应与透明度排序一致，避免视觉错位。

章节来源
- [fog.glsl](file://common/src/main/resources/assets/flywheel/backend/internal/uniforms/fog.glsl)
- [fog_distance.glsl](file://common/src/main/resources/assets/flywheel/backend/internal/fog_distance.glsl)

### 深度缓冲处理
- 深度缓冲应在几何绘制阶段写入，雾效不参与深度计算，以避免深度错误。
- 若启用 OIT（Order Independent Transparency），需在 OIT 通道中保持深度一致性，并谨慎处理雾效混合。
- 建议在不同渲染 pass 中分别管理深度写入与雾效混合，保证结果稳定。

章节来源
- [fog.glsl](file://common/src/main/resources/assets/flywheel/backend/internal/uniforms/fog.glsl)
- [fog_distance.glsl](file://common/src/main/resources/assets/flywheel/backend/internal/fog_distance.glsl)

### 代码级流程图（雾强度计算）
```mermaid
flowchart TD
Start(["进入片段着色器"]) --> GetDepth["获取视图深度/距离"]
GetDepth --> ChooseModel{"选择雾模型"}
ChooseModel --> |线性| LinearCalc["计算线性强度 f(d)"]
ChooseModel --> |指数| ExpCalc["计算指数强度 f(d)"]
ChooseModel --> |平方指数| ExpSqCalc["计算平方指数强度 f(d)"]
LinearCalc --> MixColor["材质色与雾色混合"]
ExpCalc --> MixColor
ExpSqCalc --> MixColor
MixColor --> Output["输出最终颜色"]
```

图表来源
- [fog.glsl](file://common/src/main/resources/assets/flywheel/backend/internal/uniforms/fog.glsl)
- [fog_distance.glsl](file://common/src/main/resources/assets/flywheel/backend/internal/fog_distance.glsl)

## 依赖关系分析
- Java 层
  - FogUniforms 依赖统一缓冲区写入接口，确保每帧更新参数。
  - 与材质索引（MaterialShaderIndices）协作，确保着色器槽位一致。
- GLSL 层
  - uniforms/fog.glsl 声明 uniform，供片段着色器读取。
  - fog_distance.glsl 提供通用计算函数，被多个着色器复用。
- 管线与程序
  - FlwPrograms 负责编译/链接着色器程序，确保 uniform 绑定正确。
  - Pipelines 组装渲染状态，包含雾效混合与深度测试设置。

```mermaid
classDiagram
class FogUniforms {
+设置颜色()
+设置密度()
+设置起止距离()
+设置类型()
+写入统一缓冲区()
}
class Uniforms {
+绑定()
+更新()
}
class MaterialShaderIndices {
+获取槽位()
}
class FlwPrograms {
+编译()
+链接()
}
class Pipelines {
+装配()
+设置混合()
}
FogUniforms --> Uniforms : "写入"
MaterialShaderIndices --> FlwPrograms : "索引映射"
FlwPrograms --> Pipelines : "程序到管线"
```

图表来源
- [FogUniforms.java](file://common/src/main/java/dev/engine_room/flywheel/backend/engine/uniform/FogUniforms.java)
- [MaterialShaderIndices.java](file://common/src/main/java/dev/engine_room/flywheel/backend/MaterialShaderIndices.java)
- [FlwPrograms.java](file://common/src/main/java/dev/engine_room/flywheel/backend/compile/FlwPrograms.java)
- [Pipelines.java](file://common/src/main/java/dev/engine_room/flywheel/backend/compile/Pipelines.java)

章节来源
- [FogUniforms.java](file://common/src/main/java/dev/engine_room/flywheel/backend/engine/uniform/FogUniforms.java)
- [MaterialShaderIndices.java](file://common/src/main/java/dev/engine_room/flywheel/backend/MaterialShaderIndices.java)
- [FlwPrograms.java](file://common/src/main/java/dev/engine_room/flywheel/backend/compile/FlwPrograms.java)
- [Pipelines.java](file://common/src/main/java/dev/engine_room/flywheel/backend/compile/Pipelines.java)

## 性能考量
- 计算复杂度
  - 线性雾：常数时间，开销最小。
  - 指数雾：含指数运算，开销中等。
  - 平方指数雾：含平方与指数，开销相对更高。
- 批处理与缓存
  - 尽量批量更新 FogUniforms，减少每帧多次写入。
  - 对静态场景可缓存雾参数，仅在变化时更新。
- 深度与混合
  - 避免在深度 pass 中进行雾效混合，减少不必要的片元计算。
  - 透明物体排序与混合顺序会影响性能与质量，需权衡。
- GPU 资源
  - 合理设置雾效密度与起止距离，避免过度采样或过早裁剪导致的带宽浪费。

[本节为通用指导，无需特定文件引用]

## 故障排查指南
- 现象：雾效未生效或颜色异常
  - 检查 FogUniforms 是否正确写入统一缓冲区。
  - 确认 uniforms/fog.glsl 中 uniform 名称与绑定一致。
- 现象：雾效过渡突兀
  - 调整起始/结束距离，确保与场景尺度匹配。
  - 验证视图深度计算是否正确（如投影矩阵、相机位置）。
- 现象：透明物体雾效错乱
  - 检查透明度排序与混合顺序。
  - 确认 OIT 通道中雾效混合逻辑与深度一致性。
- 现象：性能下降
  - 评估雾模型选择（优先线性雾）。
  - 减少每帧参数更新频率，使用增量更新。

章节来源
- [fog.glsl](file://common/src/main/resources/assets/flywheel/backend/internal/uniforms/fog.glsl)
- [fog_distance.glsl](file://common/src/main/resources/assets/flywheel/backend/internal/fog_distance.glsl)
- [FogUniforms.java](file://common/src/main/java/dev/engine_room/flywheel/backend/engine/uniform/FogUniforms.java)

## 结论
Flywheel 的 FogUniforms 系统通过清晰的 Java/GLSL 分层设计，提供了灵活且高效的雾效实现。开发者可根据场景需求选择合适的雾模型，并结合深度缓冲与光照系统进行合理配置。遵循本文档的配置与优化建议，可获得稳定且高质量的雾效表现。

[本节为总结性内容，无需特定文件引用]

## 附录
- 常用调试技巧
  - 打印视图深度与雾强度，验证计算链路。
  - 临时关闭雾效，定位问题是否由混合或深度引起。
  - 使用不同雾模型对比效果，快速定位参数问题。
- 参考路径
  - Java 层：FogUniforms.java
  - GLSL 统一变量：fog.glsl
  - 雾效计算：fog_distance.glsl
  - 材质索引：MaterialShaderIndices.java
  - 程序与管线：FlwPrograms.java、Pipelines.java

章节来源
- [FogUniforms.java](file://common/src/main/java/dev/engine_room/flywheel/backend/engine/uniform/FogUniforms.java)
- [fog.glsl](file://common/src/main/resources/assets/flywheel/backend/internal/uniforms/fog.glsl)
- [fog_distance.glsl](file://common/src/main/resources/assets/flywheel/backend/internal/fog_distance.glsl)
- [MaterialShaderIndices.java](file://common/src/main/java/dev/engine_room/flywheel/backend/MaterialShaderIndices.java)
- [FlwPrograms.java](file://common/src/main/java/dev/engine_room/flywheel/backend/compile/FlwPrograms.java)
- [Pipelines.java](file://common/src/main/java/dev/engine_room/flywheel/backend/compile/Pipelines.java)