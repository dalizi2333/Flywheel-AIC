# EffectVisual特效可视化

<cite>
**本文引用的文件**   
- [EffectVisual.java](file://common/src/api/java/dev/engine_room/flywheel/api/visual/EffectVisual.java)
- [Effect.java](file://common/src/api/java/dev/engine_room/flywheel/api/visual/Effect.java)
- [Visual.java](file://common/src/api/java/dev/engine_room/flywheel/api/visual/Visual.java)
- [DynamicVisual.java](file://common/src/api/java/dev/engine_room/flywheel/api/visual/DynamicVisual.java)
- [TickableVisual.java](file://common/src/api/java/dev/engine_room/flywheel/api/visual/TickableVisual.java)
- [VisualizationContext.java](file://common/src/api/java/dev/engine_room/flywheel/api/visualization/VisualizationContext.java)
- [EffectStorage.java](file://common/src/main/java/dev/engine_room/flywheel/impl/visualization/storage/EffectStorage.java)
- [Storage.java](file://common/src/main/java/dev/engine_room/flywheel/impl/visualization/storage/Storage.java)
- [Material.java](file://common/src/api/java/dev/engine_room/flywheel/api/material/Material.java)
- [Transparency.java](file://common/src/api/java/dev/engine_room/flywheel/api/material/Transparency.java)
- [DepthTest.java](file://common/src/api/java/dev/engine_room/flywheel/api/material/DepthTest.java)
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
本文件围绕 Flywheel 的 EffectVisual 特效可视化体系，系统性说明如何基于 Effect 与 Visual 接口实现粒子、光影与视觉特效。文档涵盖：
- 特效生命周期管理（创建、更新、淡出、销毁）
- 透明度混合与深度排序机制
- 实例化渲染、批处理与 LOD 策略
- 与 Minecraft 内置特效系统的兼容性建议
- 完整示例路径指引（以源码位置引用代替代码片段）

## 项目结构
EffectVisual 位于 API 层的 visual 包中，作为通用 Visual 的特化；Effect 是“无实体”的特效数据对象，通过 VisualizationContext 生成对应的 EffectVisual。存储与调度由 Storage 及其特化 EffectStorage 负责。

```mermaid
graph TB
subgraph "API层"
A["Effect(特效数据)"]
B["EffectVisual(特效可视)"]
C["Visual(基础可视接口)"]
D["DynamicVisual(帧级动态)"]
E["TickableVisual(刻级可打点)"]
F["VisualizationContext(可视化上下文)"]
end
subgraph "实现层"
G["EffectStorage(特效存储)"]
H["Storage(通用存储基类)"]
end
A --> B
B --> C
D --> C
E --> C
F --> B
G --> H
G --> A
G --> B
```

图表来源 
- [EffectVisual.java:1-5](file://common/src/api/java/dev/engine_room/flywheel/api/visual/EffectVisual.java#L1-L5)
- [Effect.java:1-22](file://common/src/api/java/dev/engine_room/flywheel/api/visual/Effect.java#L1-L22)
- [Visual.java:1-26](file://common/src/api/java/dev/engine_room/flywheel/api/visual/Visual.java#L1-L26)
- [DynamicVisual.java:1-44](file://common/src/api/java/dev/engine_room/flywheel/api/visual/DynamicVisual.java#L1-L44)
- [TickableVisual.java:1-34](file://common/src/api/java/dev/engine_room/flywheel/api/visual/TickableVisual.java#L1-L34)
- [VisualizationContext.java:1-40](file://common/src/api/java/dev/engine_room/flywheel/api/visualization/VisualizationContext.java#L1-L40)
- [EffectStorage.java:1-18](file://common/src/main/java/dev/engine_room/flywheel/impl/visualization/storage/EffectStorage.java#L1-L18)
- [Storage.java:1-192](file://common/src/main/java/dev/engine_room/flywheel/impl/visualization/storage/Storage.java#L1-L192)

章节来源
- [EffectVisual.java:1-5](file://common/src/api/java/dev/engine_room/flywheel/api/visual/EffectVisual.java#L1-L5)
- [Effect.java:1-22](file://common/src/api/java/dev/engine_room/flywheel/api/visual/Effect.java#L1-L22)
- [EffectStorage.java:1-18](file://common/src/main/java/dev/engine_room/flywheel/impl/visualization/storage/EffectStorage.java#L1-L18)
- [Storage.java:1-192](file://common/src/main/java/dev/engine_room/flywheel/impl/visualization/storage/Storage.java#L1-L192)

## 核心组件
- Effect：不绑定具体游戏对象的特效数据，提供 level 访问与 visualize(ctx, partialTick) 方法用于生成对应 EffectVisual。
- EffectVisual<T extends Effect>：继承自 Visual，表示一个可渲染的特效实例。
- Visual：定义 update(partialTick) 与 delete() 两个基本生命周期钩子。
- DynamicVisual / TickableVisual：为 Visual 扩展帧级与刻级的计划式更新能力，便于 CPU/GPU 协同动画。
- VisualizationContext：创建 EffectVisual 时传入的上下文，包含 InstancerProvider、renderOrigin 与嵌入组合能力。
- EffectStorage / Storage：管理 Effect 到 EffectVisual 的映射、创建、更新、移除与批量重建。

章节来源
- [Effect.java:1-22](file://common/src/api/java/dev/engine_room/flywheel/api/visual/Effect.java#L1-L22)
- [EffectVisual.java:1-5](file://common/src/api/java/dev/engine_room/flywheel/api/visual/EffectVisual.java#L1-L5)
- [Visual.java:1-26](file://common/src/api/java/dev/engine_room/flywheel/api/visual/Visual.java#L1-L26)
- [DynamicVisual.java:1-44](file://common/src/api/java/dev/engine_room/flywheel/api/visual/DynamicVisual.java#L1-L44)
- [TickableVisual.java:1-34](file://common/src/api/java/dev/engine_room/flywheel/api/visual/TickableVisual.java#L1-L34)
- [VisualizationContext.java:1-40](file://common/src/api/java/dev/engine_room/flywheel/api/visualization/VisualizationContext.java#L1-L40)
- [EffectStorage.java:1-18](file://common/src/main/java/dev/engine_room/flywheel/impl/visualization/storage/EffectStorage.java#L1-L18)
- [Storage.java:1-192](file://common/src/main/java/dev/engine_room/flywheel/impl/visualization/storage/Storage.java#L1-L192)

## 架构总览
Effect 在每帧或需要时调用 visualize(ctx, partialTick) 生成 EffectVisual；EffectStorage 负责将 Effect 映射到 EffectVisual，并统一调度 update/delete。Visual 的具体行为可通过 DynamicVisual/TickableVisual 扩展，结合 Material 配置透明度与深度测试，完成正确的混合与排序。

```mermaid
sequenceDiagram
participant App as "应用/逻辑层"
participant Eff as "Effect"
participant Ctx as "VisualizationContext"
participant Store as "EffectStorage"
participant Vis as "EffectVisual"
participant Mat as "Material"
App->>Store : add(ctx, effect, partialTick)
Store->>Eff : visualize(ctx, partialTick)
Eff-->>Store : EffectVisual
Store->>Vis : setup(注册更新计划等)
App->>Store : update(effect, partialTick)
Store->>Vis : update(partialTick)
App->>Store : remove(effect)
Store->>Vis : delete()
Note over Vis,Mat : 渲染阶段使用 Material 配置透明度与深度测试
```

图表来源 
- [EffectStorage.java:1-18](file://common/src/main/java/dev/engine_room/flywheel/impl/visualization/storage/EffectStorage.java#L1-L18)
- [Effect.java:1-22](file://common/src/api/java/dev/engine_room/flywheel/api/visual/Effect.java#L1-L22)
- [Storage.java:1-192](file://common/src/main/java/dev/engine_room/flywheel/impl/visualization/storage/Storage.java#L1-L192)
- [Material.java:1-103](file://common/src/api/java/dev/engine_room/flywheel/api/material/Material.java#L1-L103)

## 详细组件分析

### 组件A：Effect 与 EffectVisual 的生命周期
- 创建：EffectStorage.add 调用 Effect.visualize，返回 EffectVisual，随后 Storage.setup 根据类型注册更新计划。
- 更新：Storage.update 调用 Visual.update；若实现 DynamicVisual/TickableVisual，则通过 planFrame/planTick 执行计划。
- 淡出：建议在 EffectVisual.update 中按时间衰减 alpha，并在达到阈值后标记待删除。
- 销毁：EffectStorage.remove 从映射中移除并调用 Visual.delete 释放资源。

```mermaid
flowchart TD
Start(["开始"]) --> Add["EffectStorage.add(ctx, effect, tick)"]
Add --> Create["Effect.visualize(ctx, tick) -> EffectVisual"]
Create --> Setup["Storage.setup(注册更新/光照等计划)"]
Setup --> UpdateLoop{"是否继续存在?"}
UpdateLoop --> |是| Update["Visual.update(tick)"]
Update --> Fade{"alpha<=0 ?"}
Fade --> |否| UpdateLoop
Fade --> |是| Remove["EffectStorage.remove(effect)"]
Remove --> Delete["Visual.delete()"]
Delete --> End(["结束"])
```

图表来源 
- [EffectStorage.java:1-18](file://common/src/main/java/dev/engine_room/flywheel/impl/visualization/storage/EffectStorage.java#L1-L18)
- [Storage.java:1-192](file://common/src/main/java/dev/engine_room/flywheel/impl/visualization/storage/Storage.java#L1-L192)
- [Effect.java:1-22](file://common/src/api/java/dev/engine_room/flywheel/api/visual/Effect.java#L1-L22)
- [Visual.java:1-26](file://common/src/api/java/dev/engine_room/flywheel/api/visual/Visual.java#L1-L26)

章节来源
- [EffectStorage.java:1-18](file://common/src/main/java/dev/engine_room/flywheel/impl/visualization/storage/EffectStorage.java#L1-L18)
- [Storage.java:1-192](file://common/src/main/java/dev/engine_room/flywheel/impl/visualization/storage/Storage.java#L1-L192)
- [Effect.java:1-22](file://common/src/api/java/dev/engine_room/flywheel/api/visual/Effect.java#L1-L22)
- [Visual.java:1-26](file://common/src/api/java/dev/engine_room/flywheel/api/visual/Visual.java#L1-L26)

### 组件B：透明度混合与深度排序
- 透明度模式：Material.transparency 支持 OPAQUE、ADDITIVE、LIGHTNING、GLINT、CRUMBLING、TRANSLUCENT、ORDER_INDEPENDENT。
- 深度测试：Material.depthTest 控制深度比较方式，影响遮挡与排序。
- 渲染顺序：对于半透明效果，建议使用 ORDER_INDEPENDENT（后端支持时）以获得更准确的叠加；否则需自行保证绘制顺序（如按距离排序）。

```mermaid
classDiagram
class Material {
+shaders()
+fog()
+cutout()
+light()
+texture()
+blur() bool
+mipmap() bool
+backfaceCulling() bool
+polygonOffset() bool
+depthTest() DepthTest
+transparency() Transparency
+writeMask()
+useOverlay() bool
+useLight() bool
+cardinalLightingMode()
+ambientOcclusion() bool
}
class Transparency {
<<enumeration>>
OPAQUE
ADDITIVE
LIGHTNING
GLINT
CRUMBLING
TRANSLUCENT
ORDER_INDEPENDENT
}
class DepthTest {
<<enumeration>>
OFF
NEVER
LESS
EQUAL
LEQUAL
GREATER
NOTEQUAL
GEQUAL
ALWAYS
}
Material --> Transparency : "配置"
Material --> DepthTest : "配置"
```

图表来源 
- [Material.java:1-103](file://common/src/api/java/dev/engine_room/flywheel/api/material/Material.java#L1-L103)
- [Transparency.java:1-82](file://common/src/api/java/dev/engine_room/flywheel/api/material/Transparency.java#L1-L82)
- [DepthTest.java:1-14](file://common/src/api/java/dev/engine_room/flywheel/api/material/DepthTest.java#L1-L14)

章节来源
- [Material.java:1-103](file://common/src/api/java/dev/engine_room/flywheel/api/material/Material.java#L1-L103)
- [Transparency.java:1-82](file://common/src/api/java/dev/engine_room/flywheel/api/material/Transparency.java#L1-L82)
- [DepthTest.java:1-14](file://common/src/api/java/dev/engine_room/flywheel/api/material/DepthTest.java#L1-L14)

### 组件C：实例化渲染与批处理
- 通过 VisualizationContext.instancerProvider() 获取 InstancerProvider，按需创建/复用 Instancer，批量写入 Instance 数据。
- 使用 PlanMap 与 ForEachPlan/NestedPlan 组织帧/刻更新，避免频繁分配与状态切换。
- 简单场景可使用 SimpleDynamicVisual/SimpleTickableVisual 快速接入。

```mermaid
sequenceDiagram
participant V as "EffectVisual"
participant Ctx as "VisualizationContext"
participant IP as "InstancerProvider"
participant I as "Instancer"
participant M as "Material"
V->>Ctx : instancerProvider()
Ctx-->>V : IP
V->>IP : getInstancer(modelKey, material)
IP-->>V : I
loop 每帧/每刻
V->>I : beginFrame()/tick()
V->>I : writeInstances(...)
V->>I : endFrame()/finish()
end
Note over V,M : 使用 Material 设置透明度与深度测试
```

图表来源 
- [VisualizationContext.java:1-40](file://common/src/api/java/dev/engine_room/flywheel/api/visualization/VisualizationContext.java#L1-L40)
- [Storage.java:1-192](file://common/src/main/java/dev/engine_room/flywheel/impl/visualization/storage/Storage.java#L1-L192)
- [Material.java:1-103](file://common/src/api/java/dev/engine_room/flywheel/api/material/Material.java#L1-L103)

章节来源
- [VisualizationContext.java:1-40](file://common/src/api/java/dev/engine_room/flywheel/api/visualization/VisualizationContext.java#L1-L40)
- [Storage.java:1-192](file://common/src/main/java/dev/engine_room/flywheel/impl/visualization/storage/Storage.java#L1-L192)

### 组件D：与 Minecraft 内置特效系统的兼容性
- Effect 明确“无网络支持”，适合客户端本地特效；如需跨客户端同步，应在上层进行自定义网络协议。
- 与内置粒子系统共存时，注意材质与透明度模式的差异，避免 Z-fighting 与混合异常。
- 使用 VisualizationContext.renderOrigin 确保世界坐标精度，减少远距离抖动。

章节来源
- [Effect.java:1-22](file://common/src/api/java/dev/engine_room/flywheel/api/visual/Effect.java#L1-L22)
- [VisualizationContext.java:1-40](file://common/src/api/java/dev/engine_room/flywheel/api/visualization/VisualizationContext.java#L1-L40)

## 依赖关系分析
- EffectVisual 依赖 Visual 的基础生命周期；可选实现 DynamicVisual/TickableVisual 获得计划式更新。
- EffectStorage 依赖 Storage 的通用管理能力，并通过 Effect.visualize 生成 EffectVisual。
- Material/Transparency/DepthTest 决定渲染时的混合与深度行为。

```mermaid
graph LR
Effect["Effect"] --> |visualize| EffectVisual["EffectVisual"]
EffectVisual --> |extends| Visual["Visual"]
EffectVisual --> |可选| DynamicVisual["DynamicVisual"]
EffectVisual --> |可选| TickableVisual["TickableVisual"]
EffectStorage --> |管理| Effect
EffectStorage --> |创建| EffectVisual
EffectVisual --> |使用| Material["Material"]
Material --> Transparency["Transparency"]
Material --> DepthTest["DepthTest"]
```

图表来源 
- [Effect.java:1-22](file://common/src/api/java/dev/engine_room/flywheel/api/visual/Effect.java#L1-L22)
- [EffectVisual.java:1-5](file://common/src/api/java/dev/engine_room/flywheel/api/visual/EffectVisual.java#L1-L5)
- [Visual.java:1-26](file://common/src/api/java/dev/engine_room/flywheel/api/visual/Visual.java#L1-L26)
- [DynamicVisual.java:1-44](file://common/src/api/java/dev/engine_room/flywheel/api/visual/DynamicVisual.java#L1-L44)
- [TickableVisual.java:1-34](file://common/src/api/java/dev/engine_room/flywheel/api/visual/TickableVisual.java#L1-34)
- [EffectStorage.java:1-18](file://common/src/main/java/dev/engine_room/flywheel/impl/visualization/storage/EffectStorage.java#L1-L18)
- [Storage.java:1-192](file://common/src/main/java/dev/engine_room/flywheel/impl/visualization/storage/Storage.java#L1-L192)
- [Material.java:1-103](file://common/src/api/java/dev/engine_room/flywheel/api/material/Material.java#L1-L103)
- [Transparency.java:1-82](file://common/src/api/java/dev/engine_room/flywheel/api/material/Transparency.java#L1-L82)
- [DepthTest.java:1-14](file://common/src/api/java/dev/engine_room/flywheel/api/material/DepthTest.java#L1-L14)

章节来源
- [Effect.java:1-22](file://common/src/api/java/dev/engine_room/flywheel/api/visual/Effect.java#L1-L22)
- [EffectVisual.java:1-5](file://common/src/api/java/dev/engine_room/flywheel/api/visual/EffectVisual.java#L1-L5)
- [EffectStorage.java:1-18](file://common/src/main/java/dev/engine_room/flywheel/impl/visualization/storage/EffectStorage.java#L1-L18)
- [Storage.java:1-192](file://common/src/main/java/dev/engine_room/flywheel/impl/visualization/storage/Storage.java#L1-L192)
- [Material.java:1-103](file://common/src/api/java/dev/engine_room/flywheel/api/material/Material.java#L1-L103)

## 性能考虑
- 实例化渲染：优先使用 Instancer 批量写入 Instance，减少 draw call。
- 批处理：将相同 Material 的特效合并批次，避免频繁切换状态。
- LOD 系统：根据相机距离与视锥剔除（DynamicVisual.Context.frustum）降低远端特效细节或数量。
- 计划式更新：利用 planFrame/planTick 将 CPU 工作拆分到并行任务，避免阻塞主线程。
- 透明度优化：尽量使用 ORDER_INDEPENDENT 以减少排序开销；必要时按距离降序绘制。

[本节为通用指导，不直接分析具体文件]

## 故障排查指南
- 特效未显示：检查 EffectStorage.add 是否被调用；确认 Effect.visualize 返回非空；验证 Material 的透明度与深度测试设置。
- 闪烁/Z-fighting：调整 polygonOffset 或 depthTest；对半透明特效采用 ORDER_INDEPENDENT。
- 性能下降：统计 Instancer 创建次数，复用实例；减少每帧 Instance 写入量；启用视锥剔除。
- 资源泄漏：确保 Visual.delete 在 remove 时被调用；避免在 update 中持有长生命周期对象。

章节来源
- [EffectStorage.java:1-18](file://common/src/main/java/dev/engine_room/flywheel/impl/visualization/storage/EffectStorage.java#L1-L18)
- [Storage.java:1-192](file://common/src/main/java/dev/engine_room/flywheel/impl/visualization/storage/Storage.java#L1-L192)
- [Material.java:1-103](file://common/src/api/java/dev/engine_room/flywheel/api/material/Material.java#L1-L103)

## 结论
EffectVisual 体系通过 Effect 与 Visual 解耦了“特效数据”和“渲染表现”，配合 Storage 的统一管理与 Material 的渲染配置，能够高效实现粒子、光影与复杂视觉特效。遵循实例化渲染、批处理与 LOD 策略，可在保证视觉效果的同时获得稳定性能。与 Minecraft 内置特效系统兼容的关键在于透明度与深度测试的正确选择，以及 renderOrigin 的使用以保证精度。

[本节为总结性内容，不直接分析具体文件]

## 附录
- 示例路径指引（以源码位置引用代替代码片段）
  - 粒子系统：参考 Effect 的 visualize 实现与 Instancer 的批量写入流程
    - [Effect.java:1-22](file://common/src/api/java/dev/engine_room/flywheel/api/visual/Effect.java#L1-L22)
    - [VisualizationContext.java:1-40](file://common/src/api/java/dev/engine_room/flywheel/api/visualization/VisualizationContext.java#L1-L40)
  - 爆炸效果：结合 ADDITIVE/LIGHTNING 透明度与深度测试 OFF/LESS，按距离排序绘制
    - [Transparency.java:1-82](file://common/src/api/java/dev/engine_room/flywheel/api/material/Transparency.java#L1-L82)
    - [DepthTest.java:1-14](file://common/src/api/java/dev/engine_room/flywheel/api/material/DepthTest.java#L1-L14)
  - 魔法特效：使用 ORDER_INDEPENDENT 与 polygonOffset 避免重叠伪影
    - [Material.java:1-103](file://common/src/api/java/dev/engine_room/flywheel/api/material/Material.java#L1-L103)
  - 生命周期管理：在 EffectVisual.update 中衰减 alpha，并在 EffectStorage.remove 中释放资源
    - [Storage.java:1-192](file://common/src/main/java/dev/engine_room/flywheel/impl/visualization/storage/Storage.java#L1-L192)
    - [EffectStorage.java:1-18](file://common/src/main/java/dev/engine_room/flywheel/impl/visualization/storage/EffectStorage.java#L1-L18)