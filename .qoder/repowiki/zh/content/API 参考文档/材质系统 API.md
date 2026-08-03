# 材质系统 API

<cite>
**本文引用的文件**   
- [Material.java](file://common/src/api/java/dev/engine_room/flywheel/api/material/Material.java)
- [CutoutShader.java](file://common/src/api/java/dev/engine_room/flywheel/api/material/CutoutShader.java)
- [FogShader.java](file://common/src/api/java/dev/engine_room/flywheel/api/material/FogShader.java)
- [LightShader.java](file://common/src/api/java/dev/engine_room/flywheel/api/material/LightShader.java)
- [CardinalLightingMode.java](file://common/src/api/java/dev/engine_room/flywheel/api/material/CardinalLightingMode.java)
- [Transparency.java](file://common/src/api/java/dev/engine_room/flywheel/api/material/Transparency.java)
- [DepthTest.java](file://common/src/api/java/dev/engine_room/flywheel/api/material/DepthTest.java)
- [WriteMask.java](file://common/src/api/java/dev/engine_room/flywheel/api/material/WriteMask.java)
- [MaterialShaders.java](file://common/src/api/java/dev/engine_room/flywheel/api/material/MaterialShaders.java)
- [MaterialEncoder.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/MaterialEncoder.java)
- [MaterialRenderState.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/MaterialRenderState.java)
- [material.glsl](file://common/src/backend/resources/assets/flywheel/backend/material.glsl)
- [packed_material.glsl](file://common/src/backend/resources/assets/flywheel/backend/packed_material.glsl)
</cite>

## 目录
1. [简介](#简介)
2. [项目结构](#项目结构)
3. [核心组件](#核心组件)
4. [架构总览](#架构总览)
5. [详细组件分析](#详细组件分析)
6. [依赖关系分析](#依赖关系分析)
7. [性能考虑](#性能考虑)
8. [故障排查指南](#故障排查指南)
9. [结论](#结论)
10. [附录](#附录)

## 简介
本文件系统性梳理 Flywheel 材质系统 API，重点覆盖 Material 接口及其相关着色器接口的使用方法。内容涵盖材质的创建、配置与绑定流程，基础材质属性、光照模型与透明度设置；详细说明 CutoutShader、FogShader、LightShader 等接口实现要求与参数定义；阐述透明度、深度测试与写入掩码的配置选项；解释 CardinalLightingMode 的光照模式选择与效果差异；并提供完整的代码示例路径以展示如何创建自定义材质、实现不同视觉效果以及优化材质性能的方法。最后说明材质与着色器的关系，以及在运行时动态修改材质属性的方式。

## 项目结构
材质系统 API 位于 common 模块的 api 包下，围绕 material 子包组织：
- Material 接口作为材质描述的核心抽象
- CutoutShader、FogShader、LightShader 为可选的着色器能力扩展
- Transparency、DepthTest、WriteMask 控制渲染状态
- CardinalLightingMode 指定光照计算模式
- MaterialShaders 提供着色器组合工具
- 后端通过 MaterialEncoder 将材质编码为 GPU 可消费的数据，并由 MaterialRenderState 驱动渲染管线

```mermaid
graph TB
subgraph "API: material"
M["Material"]
CS["CutoutShader"]
FS["FogShader"]
LS["LightShader"]
TR["Transparency"]
DT["DepthTest"]
WM["WriteMask"]
CLM["CardinalLightingMode"]
MS["MaterialShaders"]
end
subgraph "Backend: engine"
ME["MaterialEncoder"]
MRS["MaterialRenderState"]
end
subgraph "GLSL"
MG["material.glsl"]
PMG["packed_material.glsl"]
end
M --> CS
M --> FS
M --> LS
M --> TR
M --> DT
M --> WM
M --> CLM
M --> MS
MS --> ME
ME --> MRS
MRS --> MG
MRS --> PMG
```

图表来源
- [Material.java](file://common/src/api/java/dev/engine_room/flywheel/api/material/Material.java)
- [CutoutShader.java](file://common/src/api/java/dev/engine_room/flywheel/api/material/CutoutShader.java)
- [FogShader.java](file://common/src/api/java/dev/engine_room/flywheel/api/material/FogShader.java)
- [LightShader.java](file://common/src/api/java/dev/engine_room/flywheel/api/material/LightShader.java)
- [Transparency.java](file://common/src/api/java/dev/engine_room/flywheel/api/material/Transparency.java)
- [DepthTest.java](file://common/src/api/java/dev/engine_room/flywheel/api/material/DepthTest.java)
- [WriteMask.java](file://common/src/api/java/dev/engine_room/flywheel/api/material/WriteMask.java)
- [CardinalLightingMode.java](file://common/src/api/java/dev/engine_room/flywheel/api/material/CardinalLightingMode.java)
- [MaterialShaders.java](file://common/src/api/java/dev/engine_room/flywheel/api/material/MaterialShaders.java)
- [MaterialEncoder.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/MaterialEncoder.java)
- [MaterialRenderState.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/MaterialRenderState.java)
- [material.glsl](file://common/src/backend/resources/assets/flywheel/backend/material.glsl)
- [packed_material.glsl](file://common/src/backend/resources/assets/flywheel/backend/packed_material.glsl)

章节来源
- [Material.java](file://common/src/api/java/dev/engine_room/flywheel/api/material/Material.java)
- [MaterialEncoder.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/MaterialEncoder.java)
- [MaterialRenderState.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/MaterialRenderState.java)

## 核心组件
- Material：材质描述接口，聚合基础属性（颜色、纹理采样、法线、粗糙度等）、光照模型、透明度、深度测试与写入掩码，并可选择性启用 CutoutShader、FogShader、LightShader。
- CutoutShader：裁剪通道着色器接口，用于实现剪影/镂空效果（如树叶、栅栏）。
- FogShader：雾效着色器接口，支持距离雾或指数雾等混合。
- LightShader：光照着色器接口，负责逐像素光照计算（含高光、阴影、环境光遮蔽等）。
- CardinalLightingMode：光照模式枚举，决定光照计算的精度与风格（如低精度快速模式 vs 高精度物理近似）。
- Transparency：透明度模式，控制混合与排序策略（不透明、半透明、Alpha-to-Coverage 等）。
- DepthTest：深度测试函数，控制片段是否通过深度比较。
- WriteMask：颜色/深度/模板写入掩码，控制帧缓冲写入通道。
- MaterialShaders：着色器组合工具，帮助构建包含多种能力的材质。

章节来源
- [Material.java](file://common/src/api/java/dev/engine_room/flywheel/api/material/Material.java)
- [CutoutShader.java](file://common/src/api/java/dev/engine_room/flywheel/api/material/CutoutShader.java)
- [FogShader.java](file://common/src/api/java/dev/engine_room/flywheel/api/material/FogShader.java)
- [LightShader.java](file://common/src/api/java/dev/engine_room/flywheel/api/material/LightShader.java)
- [CardinalLightingMode.java](file://common/src/api/java/dev/engine_room/flywheel/api/material/CardinalLightingMode.java)
- [Transparency.java](file://common/src/api/java/dev/engine_room/flywheel/api/material/Transparency.java)
- [DepthTest.java](file://common/src/api/java/dev/engine_room/flywheel/api/material/DepthTest.java)
- [WriteMask.java](file://common/src/api/java/dev/engine_room/flywheel/api/material/WriteMask.java)
- [MaterialShaders.java](file://common/src/api/java/dev/engine_room/flywheel/api/material/MaterialShaders.java)

## 架构总览
材质从 API 层到渲染后端的典型流程如下：
- 使用 Material 接口描述材质属性与着色器能力
- 通过 MaterialShaders 组合所需着色器
- 由 MaterialEncoder 将材质编码为紧凑的二进制布局
- 渲染阶段由 MaterialRenderState 绑定至管线，并调用 GLSL 资源进行绘制

```mermaid
sequenceDiagram
participant App as "应用代码"
participant Mat as "Material"
participant Shad as "MaterialShaders"
participant Enc as "MaterialEncoder"
participant State as "MaterialRenderState"
participant GLSL as "GLSL 资源"
App->>Mat : "创建材质实例"
App->>Shad : "组合 Cutout/Fog/Light 着色器"
Shad-->>App : "返回带能力的材质描述"
App->>Enc : "编码材质数据"
Enc-->>App : "生成 GPU 可读缓冲区"
App->>State : "绑定材质到渲染状态"
State->>GLSL : "加载 material.glsl / packed_material.glsl"
State-->>App : "完成绘制准备"
```

图表来源
- [Material.java](file://common/src/api/java/dev/engine_room/flywheel/api/material/Material.java)
- [MaterialShaders.java](file://common/src/api/java/dev/engine_room/flywheel/api/material/MaterialShaders.java)
- [MaterialEncoder.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/MaterialEncoder.java)
- [MaterialRenderState.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/MaterialRenderState.java)
- [material.glsl](file://common/src/backend/resources/assets/flywheel/backend/material.glsl)
- [packed_material.glsl](file://common/src/backend/resources/assets/flywheel/backend/packed_material.glsl)

## 详细组件分析

### Material 接口与着色器能力
- 材质属性：颜色、纹理采样、法线贴图、粗糙度、金属度、自发光等
- 光照模型：通过 CardinalLightingMode 选择模式，影响光照计算精度与开销
- 透明度：通过 Transparency 控制混合模式与排序策略
- 深度测试与写入掩码：DepthTest 与 WriteMask 控制片段写入行为
- 着色器能力：可选启用 CutoutShader、FogShader、LightShader

```mermaid
classDiagram
class Material {
+设置颜色()
+设置纹理()
+设置法线贴图()
+设置粗糙度()
+设置金属度()
+设置自发光()
+设置光照模式()
+设置透明度()
+设置深度测试()
+设置写入掩码()
+启用裁剪着色器()
+启用雾效着色器()
+启用光照着色器()
}
class CutoutShader
class FogShader
class LightShader
class CardinalLightingMode
class Transparency
class DepthTest
class WriteMask
Material --> CutoutShader : "可选启用"
Material --> FogShader : "可选启用"
Material --> LightShader : "可选启用"
Material --> CardinalLightingMode : "选择"
Material --> Transparency : "配置"
Material --> DepthTest : "配置"
Material --> WriteMask : "配置"
```

图表来源
- [Material.java](file://common/src/api/java/dev/engine_room/flywheel/api/material/Material.java)
- [CutoutShader.java](file://common/src/api/java/dev/engine_room/flywheel/api/material/CutoutShader.java)
- [FogShader.java](file://common/src/api/java/dev/engine_room/flywheel/api/material/FogShader.java)
- [LightShader.java](file://common/src/api/java/dev/engine_room/flywheel/api/material/LightShader.java)
- [CardinalLightingMode.java](file://common/src/api/java/dev/engine_room/flywheel/api/material/CardinalLightingMode.java)
- [Transparency.java](file://common/src/api/java/dev/engine_room/flywheel/api/material/Transparency.java)
- [DepthTest.java](file://common/src/api/java/dev/engine_room/flywheel/api/material/DepthTest.java)
- [WriteMask.java](file://common/src/api/java/dev/engine_room/flywheel/api/material/WriteMask.java)

章节来源
- [Material.java](file://common/src/api/java/dev/engine_room/flywheel/api/material/Material.java)

### CutoutShader 接口
- 用途：实现裁剪通道（Alpha Cutout），常用于植被、栅栏等需要镂空效果的材质
- 关键参数：阈值（alpha cutoff）、裁剪源（纹理 alpha 或顶点颜色）
- 实现要求：在片段着色器中根据阈值丢弃片段，确保正确排序与混合

```mermaid
flowchart TD
Start(["进入裁剪着色器"]) --> Sample["采样纹理 Alpha"]
Sample --> Compare{"Alpha > 阈值?"}
Compare --> |否| Discard["丢弃片段"]
Compare --> |是| Pass["通过深度测试并输出颜色"]
Discard --> End(["结束"])
Pass --> End
```

图表来源
- [CutoutShader.java](file://common/src/api/java/dev/engine_room/flywheel/api/material/CutoutShader.java)
- [material.glsl](file://common/src/backend/resources/assets/flywheel/backend/material.glsl)

章节来源
- [CutoutShader.java](file://common/src/api/java/dev/engine_room/flywheel/api/material/CutoutShader.java)

### FogShader 接口
- 用途：为材质添加雾效，提升场景深度感与遮挡
- 关键参数：雾颜色、密度、起始距离、指数衰减系数
- 实现要求：在片段着色器中将表面颜色与雾颜色按距离混合

```mermaid
flowchart TD
Start(["进入雾效着色器"]) --> Dist["计算片段到相机距离"]
Dist --> Mix["按距离混合雾颜色"]
Mix --> Output["输出最终颜色"]
Output --> End(["结束"])
```

图表来源
- [FogShader.java](file://common/src/api/java/dev/engine_room/flywheel/api/material/FogShader.java)
- [material.glsl](file://common/src/backend/resources/assets/flywheel/backend/material.glsl)

章节来源
- [FogShader.java](file://common/src/api/java/dev/engine_room/flywheel/api/material/FogShader.java)

### LightShader 接口
- 用途：实现逐像素光照，包括漫反射、高光、阴影与环境光遮蔽
- 关键参数：光源数量、光源类型、材质粗糙度/金属度、法线贴图强度
- 实现要求：读取光照数据（Uniform 或 SSBO），计算光照方程并输出颜色

```mermaid
sequenceDiagram
participant App as "应用代码"
participant LS as "LightShader"
participant Enc as "MaterialEncoder"
participant State as "MaterialRenderState"
participant GLSL as "GLSL 资源"
App->>LS : "配置光照参数"
LS->>Enc : "编码光照数据"
Enc-->>State : "上传至 GPU"
State->>GLSL : "绑定光照 Uniform/SSBO"
GLSL-->>State : "计算片段颜色"
State-->>App : "输出到帧缓冲"
```

图表来源
- [LightShader.java](file://common/src/api/java/dev/engine_room/flywheel/api/material/LightShader.java)
- [MaterialEncoder.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/MaterialEncoder.java)
- [MaterialRenderState.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/MaterialRenderState.java)
- [material.glsl](file://common/src/backend/resources/assets/flywheel/backend/material.glsl)

章节来源
- [LightShader.java](file://common/src/api/java/dev/engine_room/flywheel/api/material/LightShader.java)

### CardinalLightingMode 光照模式
- 作用：选择光照计算的精度与风格，影响性能与视觉质量
- 常见模式：低精度快速模式（适合大量对象）、高精度物理近似（适合重要物体）
- 选择建议：根据对象重要性、距离与设备性能动态切换

章节来源
- [CardinalLightingMode.java](file://common/src/api/java/dev/engine_room/flywheel/api/material/CardinalLightingMode.java)

### 透明度、深度测试与写入掩码
- Transparency：控制混合模式（不透明、半透明、Alpha-to-Coverage）与排序策略
- DepthTest：设置深度比较函数（LESS、LEQUAL、EQUAL、GEQUAL、GREATER、NEQUAL、ALWAYS、NEVER）
- WriteMask：控制颜色/深度/模板通道的写入开关

```mermaid
flowchart TD
Start(["片段着色器输出"]) --> DT["执行深度测试"]
DT --> DTResult{"通过深度测试?"}
DTResult --> |否| Drop["丢弃片段"]
DTResult --> |是| WM["检查写入掩码"]
WM --> WMResult{"允许写入?"}
WMResult --> |否| End1(["结束"])
WMResult --> |是| Blend["按透明度混合"]
Blend --> End2(["写入帧缓冲"])
```

图表来源
- [Transparency.java](file://common/src/api/java/dev/engine_room/flywheel/api/material/Transparency.java)
- [DepthTest.java](file://common/src/api/java/dev/engine_room/flywheel/api/material/DepthTest.java)
- [WriteMask.java](file://common/src/api/java/dev/engine_room/flywheel/api/material/WriteMask.java)
- [material.glsl](file://common/src/backend/resources/assets/flywheel/backend/material.glsl)

章节来源
- [Transparency.java](file://common/src/api/java/dev/engine_room/flywheel/api/material/Transparency.java)
- [DepthTest.java](file://common/src/api/java/dev/engine_room/flywheel/api/material/DepthTest.java)
- [WriteMask.java](file://common/src/api/java/dev/engine_room/flywheel/api/material/WriteMask.java)

### 材质与着色器的关系
- Material 作为描述载体，聚合属性与着色器能力
- MaterialShaders 提供组合工具，简化多能力材质构建
- MaterialEncoder 将材质与着色器能力编码为 GPU 可消费的布局
- MaterialRenderState 在渲染时绑定材质与着色器，驱动管线

```mermaid
graph TB
M["Material"] --> MS["MaterialShaders"]
MS --> ME["MaterialEncoder"]
ME --> MRS["MaterialRenderState"]
MRS --> GLSL["GLSL 资源"]
```

图表来源
- [Material.java](file://common/src/api/java/dev/engine_room/flywheel/api/material/Material.java)
- [MaterialShaders.java](file://common/src/api/java/dev/engine_room/flywheel/api/material/MaterialShaders.java)
- [MaterialEncoder.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/MaterialEncoder.java)
- [MaterialRenderState.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/MaterialRenderState.java)
- [material.glsl](file://common/src/backend/resources/assets/flywheel/backend/material.glsl)

章节来源
- [Material.java](file://common/src/api/java/dev/engine_room/flywheel/api/material/Material.java)
- [MaterialShaders.java](file://common/src/api/java/dev/engine_room/flywheel/api/material/MaterialShaders.java)
- [MaterialEncoder.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/MaterialEncoder.java)
- [MaterialRenderState.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/MaterialRenderState.java)

## 依赖关系分析
- API 层依赖：Material 与着色器接口相互独立，通过组合形成完整材质描述
- 后端依赖：MaterialEncoder 依赖 Material 与着色器能力，生成 GPU 布局；MaterialRenderState 依赖编码器输出与 GLSL 资源
- GLSL 资源：material.glsl 与 packed_material.glsl 提供材质与打包数据的处理逻辑

```mermaid
graph TB
API_M["Material (API)"] --> API_CS["CutoutShader (API)"]
API_M --> API_FS["FogShader (API)"]
API_M --> API_LS["LightShader (API)"]
API_M --> API_MS["MaterialShaders (API)"]
API_MS --> BE_ME["MaterialEncoder (Backend)"]
BE_ME --> BE_MRS["MaterialRenderState (Backend)"]
BE_MRS --> GLSL_M["material.glsl"]
BE_MRS --> GLSL_PM["packed_material.glsl"]
```

图表来源
- [Material.java](file://common/src/api/java/dev/engine_room/flywheel/api/material/Material.java)
- [CutoutShader.java](file://common/src/api/java/dev/engine_room/flywheel/api/material/CutoutShader.java)
- [FogShader.java](file://common/src/api/java/dev/engine_room/flywheel/api/material/FogShader.java)
- [LightShader.java](file://common/src/api/java/dev/engine_room/flywheel/api/material/LightShader.java)
- [MaterialShaders.java](file://common/src/api/java/dev/engine_room/flywheel/api/material/MaterialShaders.java)
- [MaterialEncoder.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/MaterialEncoder.java)
- [MaterialRenderState.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/MaterialRenderState.java)
- [material.glsl](file://common/src/backend/resources/assets/flywheel/backend/material.glsl)
- [packed_material.glsl](file://common/src/backend/resources/assets/flywheel/backend/packed_material.glsl)

章节来源
- [Material.java](file://common/src/api/java/dev/engine_room/flywheel/api/material/Material.java)
- [MaterialEncoder.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/MaterialEncoder.java)
- [MaterialRenderState.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/MaterialRenderState.java)

## 性能考虑
- 合理选择 CardinalLightingMode：对大量次要对象使用低精度模式，对重要物体使用高精度模式
- 控制透明度与混合：避免不必要的 Alpha-to-Coverage，优先使用不透明渲染以减少排序开销
- 减少着色器切换：通过 MaterialShaders 组合常用能力，降低状态切换频率
- 优化纹理采样：使用合适的纹理格式与压缩，减少带宽压力
- 批量绘制：合并相同材质的绘制调用，提高 GPU 利用率

[本节为通用指导，无需特定文件引用]

## 故障排查指南
- 材质未生效：检查 Material 是否正确编码并绑定到 MaterialRenderState
- 裁剪异常：确认 CutoutShader 阈值设置与纹理 Alpha 通道有效性
- 雾效不正确：验证雾参数与距离计算是否符合预期
- 光照错误：检查 LightShader 参数与光源数据上传是否成功
- 透明度问题：确认 Transparency 模式与混合方程设置正确

章节来源
- [MaterialEncoder.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/MaterialEncoder.java)
- [MaterialRenderState.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/MaterialRenderState.java)
- [material.glsl](file://common/src/backend/resources/assets/flywheel/backend/material.glsl)

## 结论
Flywheel 材质系统通过 Material 接口与着色器接口实现了灵活且高效的材质描述与渲染能力。借助 MaterialShaders、MaterialEncoder 与 MaterialRenderState，开发者可以便捷地创建、配置与绑定材质，并在运行时动态调整属性。合理选择光照模式、透明度与深度测试配置，能够显著提升渲染性能与视觉效果。

[本节为总结性内容，无需特定文件引用]

## 附录
- 创建自定义材质示例路径：参考 Material 与 MaterialShaders 的使用方式
- 实现不同视觉效果：结合 CutoutShader、FogShader、LightShader 的不同参数组合
- 优化材质性能：遵循性能考虑中的建议，动态调整材质配置

[本节为补充信息，无需特定文件引用]