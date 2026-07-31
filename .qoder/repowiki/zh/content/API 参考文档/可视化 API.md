# 可视化 API

<cite>
**本文引用的文件**   
- [Visual.java](file://common/src/api/java/dev/engine_room/flywheel/api/visual/Visual.java)
- [DynamicVisual.java](file://common/src/api/java/dev/engine_room/flywheel/api/visual/DynamicVisual.java)
- [TickableVisual.java](file://common/src/api/java/dev/engine_room/flywheel/api/visual/TickableVisual.java)
- [EntityVisual.java](file://common/src/api/java/dev/engine_room/flywheel/api/visual/EntityVisual.java)
- [BlockEntityVisual.java](file://common/src/api/java/dev/engine_room/flywheel/api/visual/BlockEntityVisual.java)
- [EffectVisual.java](file://common/src/api/java/dev/engine_room/flywheel/api/visual/EffectVisual.java)
- [Effect.java](file://common/src/api/java/dev/engine_room/flywheel/api/visual/Effect.java)
- [LightUpdatedVisual.java](file://common/src/api/java/dev/engine_room/flywheel/api/visual/LightUpdatedVisual.java)
- [ShaderLightVisual.java](file://common/src/api/java/dev/engine_room/flywheel/api/visual/ShaderLightVisual.java)
- [SectionTrackedVisual.java](file://common/src/api/java/dev/engine_room/flywheel/api/visual/SectionTrackedVisual.java)
- [DistanceUpdateLimiter.java](file://common/src/api/java/dev/engine_room/flywheel/api/visual/DistanceUpdateLimiter.java)
- [VisualManager.java](file://common/src/api/java/dev/engine_room/flywheel/api/visualization/VisualManager.java)
- [VisualizationContext.java](file://common/src/api/java/dev/engine_room/flywheel/api/visualization/VisualizationContext.java)
- [EntityVisualizer.java](file://common/src/api/java/dev/engine_room/flywheel/api/visualization/EntityVisualizer.java)
- [BlockEntityVisualizer.java](file://common/src/api/java/dev/engine_room/flywheel/api/visualization/BlockEntityVisualizer.java)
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
本参考文档面向 Flywheel 的可视化 API，系统性梳理 Visual 基础接口的设计模式与生命周期方法，详解 DynamicVisual 的动态更新机制、TickableVisual 的定时更新接口，以及 EntityVisual、BlockEntityVisual 的游戏对象可视化实现。同时说明 EffectVisual 的效果可视化系统，并提供创建、配置与集成各类 Visual 的方法与最佳实践，帮助开发者快速构建高性能、可扩展的自定义可视化。

## 项目结构
Flywheel 的可视化 API 位于 common/src/api/java/dev/engine_room/flywheel/api/visual 与 visualization 两个包中：
- visual：定义所有可视化的抽象接口（Visual、DynamicVisual、TickableVisual、EntityVisual、BlockEntityVisual、EffectVisual、Effect、LightUpdatedVisual、ShaderLightVisual、SectionTrackedVisual、DistanceUpdateLimiter）。
- visualization：提供可视化上下文、管理器与注册器（VisualizationContext、VisualManager、EntityVisualizer、BlockEntityVisualizer）。

```mermaid
graph TB
subgraph "可视化接口"
V["Visual"]
DV["DynamicVisual"]
TV["TickableVisual"]
EV["EntityVisual"]
BEV["BlockEntityVisual"]
EFXV["EffectVisual"]
LUV["LightUpdatedVisual"]
SLV["ShaderLightVisual"]
STV["SectionTrackedVisual"]
DUL["DistanceUpdateLimiter"]
end
subgraph "可视化上下文与管理"
VC["VisualizationContext"]
VM["VisualManager"]
EVZ["EntityVisualizer"]
BEVZ["BlockEntityVisualizer"]
end
V --> DV
V --> TV
V --> EV
V --> BEV
V --> EFXV
STV --> LUV
STV --> SLV
DV --> DUL
EVZ --> EV
BEVZ --> BEV
VC --> EVZ
VC --> BEVZ
```

图表来源
- [Visual.java:1-26](file://common/src/api/java/dev/engine_room/flywheel/api/visual/Visual.java#L1-L26)
- [DynamicVisual.java:1-44](file://common/src/api/java/dev/engine_room/flywheel/api/visual/DynamicVisual.java#L1-L44)
- [TickableVisual.java:1-34](file://common/src/api/java/dev/engine_room/flywheel/api/visual/TickableVisual.java#L1-L34)
- [EntityVisual.java:1-7](file://common/src/api/java/dev/engine_room/flywheel/api/visual/EntityVisual.java#L1-L7)
- [BlockEntityVisual.java:1-32](file://common/src/api/java/dev/engine_room/flywheel/api/visual/BlockEntityVisual.java#L1-L32)
- [EffectVisual.java:1-5](file://common/src/api/java/dev/engine_room/flywheel/api/visual/EffectVisual.java#L1-L5)
- [LightUpdatedVisual.java:1-23](file://common/src/api/java/dev/engine_room/flywheel/api/visual/LightUpdatedVisual.java#L1-L23)
- [ShaderLightVisual.java:1-15](file://common/src/api/java/dev/engine_room/flywheel/api/visual/ShaderLightVisual.java#L1-L15)
- [SectionTrackedVisual.java:1-27](file://common/src/api/java/dev/engine_room/flywheel/api/visual/SectionTrackedVisual.java#L1-L27)
- [DistanceUpdateLimiter.java:1-18](file://common/src/api/java/dev/engine_room/flywheel/api/visual/DistanceUpdateLimiter.java#L1-L18)
- [VisualizationContext.java:1-40](file://common/src/api/java/dev/engine_room/flywheel/api/visualization/VisualizationContext.java#L1-L40)
- [VisualManager.java:1-20](file://common/src/api/java/dev/engine_room/flywheel/api/visualization/VisualManager.java#L1-L20)
- [EntityVisualizer.java:1-28](file://common/src/api/java/dev/engine_room/flywheel/api/visualization/EntityVisualizer.java#L1-L28)
- [BlockEntityVisualizer.java:1-28](file://common/src/api/java/dev/engine_room/flywheel/api/visualization/BlockEntityVisualizer.java#L1-L28)

章节来源
- [Visual.java:1-26](file://common/src/api/java/dev/engine_room/flywheel/api/visual/Visual.java#L1-L26)
- [VisualizationContext.java:1-40](file://common/src/api/java/dev/engine_room/flywheel/api/visualization/VisualizationContext.java#L1-L40)

## 核心组件
- Visual：所有可视化的根接口，定义 update(partialTick) 与 delete() 生命周期方法。适用于实例变化不频繁、动画由 GPU 属性参数化驱动的场景。
- DynamicVisual：每帧回调入口，通过 planFrame() 返回一个 Plan<Context>，在计划内可安全创建或获取 Instancer/Instance，并可使用 DistanceUpdateLimiter 进行距离限频更新。
- TickableVisual：每 tick 回调入口，通过 planTick() 返回一个 Plan<Context>，适合 CPU 驱动的复杂动画或状态更新。
- EntityVisual / BlockEntityVisual：分别绑定到实体与方块实体，用于游戏对象的可视化；BlockEntityVisual 还提供 collectCrumblingInstances 以支持破坏时的破碎覆盖渲染。
- EffectVisual / Effect：效果可视化系统，Effect 不绑定具体游戏对象，但可通过 visualize(ctx, partialTick) 生成对应的 EffectVisual。
- LightUpdatedVisual / ShaderLightVisual / SectionTrackedVisual：区块追踪与光照相关能力。SectionTrackedVisual 允许视觉对象声明要追踪的区块集合；LightUpdatedVisual 在区块光照更新时回调；ShaderLightVisual 请求后端将区块光照数据上传至 GPU，供着色器查询。
- DistanceUpdateLimiter：基于相机距离的更新频率限制器，避免远距离对象频繁更新。
- VisualizationContext：创建可视化时的上下文，提供 InstancerProvider、renderOrigin 与 createEmbedding 等能力。
- VisualManager：对某类游戏对象的可视化队列管理（计数、入队添加/移除/更新）。
- EntityVisualizer / BlockEntityVisualizer：根据实体或方块实体类型创建对应 Visual 的工厂接口，并可决定是否跳过原版渲染。

章节来源
- [Visual.java:1-26](file://common/src/api/java/dev/engine_room/flywheel/api/visual/Visual.java#L1-L26)
- [DynamicVisual.java:1-44](file://common/src/api/java/dev/engine_room/flywheel/api/visual/DynamicVisual.java#L1-L44)
- [TickableVisual.java:1-34](file://common/src/api/java/dev/engine_room/flywheel/api/visual/TickableVisual.java#L1-L34)
- [EntityVisual.java:1-7](file://common/src/api/java/dev/engine_room/flywheel/api/visual/EntityVisual.java#L1-L7)
- [BlockEntityVisual.java:1-32](file://common/src/api/java/dev/engine_room/flywheel/api/visual/BlockEntityVisual.java#L1-L32)
- [EffectVisual.java:1-5](file://common/src/api/java/dev/engine_room/flywheel/api/visual/EffectVisual.java#L1-L5)
- [Effect.java:1-22](file://common/src/api/java/dev/engine_room/flywheel/api/visual/Effect.java#L1-L22)
- [LightUpdatedVisual.java:1-23](file://common/src/api/java/dev/engine_room/flywheel/api/visual/LightUpdatedVisual.java#L1-L23)
- [ShaderLightVisual.java:1-15](file://common/src/api/java/dev/engine_room/flywheel/api/visual/ShaderLightVisual.java#L1-L15)
- [SectionTrackedVisual.java:1-27](file://common/src/api/java/dev/engine_room/flywheel/api/visual/SectionTrackedVisual.java#L1-L27)
- [DistanceUpdateLimiter.java:1-18](file://common/src/api/java/dev/engine_room/flywheel/api/visual/DistanceUpdateLimiter.java#L1-L18)
- [VisualizationContext.java:1-40](file://common/src/api/java/dev/engine_room/flywheel/api/visualization/VisualizationContext.java#L1-L40)
- [VisualManager.java:1-20](file://common/src/api/java/dev/engine_room/flywheel/api/visualization/VisualManager.java#L1-L20)
- [EntityVisualizer.java:1-28](file://common/src/api/java/dev/engine_room/flywheel/api/visualization/EntityVisualizer.java#L1-L28)
- [BlockEntityVisualizer.java:1-28](file://common/src/api/java/dev/engine_room/flywheel/api/visualization/BlockEntityVisualizer.java#L1-L28)

## 架构总览
下图展示了可视化系统的整体交互：引擎在每帧与每 tick 调用相应接口，Visual 通过 Context 与 InstancerProvider 创建/更新实例，区块追踪与光照接口协同工作，最终交由后端渲染。

```mermaid
sequenceDiagram
participant Engine as "渲染引擎"
participant Dyn as "DynamicVisual"
participant Tick as "TickableVisual"
participant Ctx as "VisualizationContext"
participant IP as "InstancerProvider"
participant Sec as "SectionCollector"
participant Backend as "后端渲染"
Engine->>Dyn : "planFrame()"
Dyn-->>Engine : "Plan<Context>"
Engine->>Ctx : "camera()/frustum()/partialTick()/limiter()"
Engine->>IP : "获取 Instancer/Instance"
Engine->>Backend : "提交绘制命令"
Engine->>Tick : "planTick()"
Tick-->>Engine : "Plan<Context>"
Engine->>Backend : "提交绘制命令"
Note over Dyn,Tick : "planFrame 与 planTick 不会并发执行"
```

图表来源
- [DynamicVisual.java:1-44](file://common/src/api/java/dev/engine_room/flywheel/api/visual/DynamicVisual.java#L1-L44)
- [TickableVisual.java:1-34](file://common/src/api/java/dev/engine_room/flywheel/api/visual/TickableVisual.java#L1-L34)
- [VisualizationContext.java:1-40](file://common/src/api/java/dev/engine_room/flywheel/api/visualization/VisualizationContext.java#L1-L40)

## 详细组件分析

### Visual 基础接口与生命周期
- update(partialTick)：每帧调用，适合轻量更新与 GPU 动画。
- delete()：释放资源，确保无内存泄漏。

```mermaid
classDiagram
class Visual {
+update(partialTick : float) void
+delete() void
}
```

图表来源
- [Visual.java:1-26](file://common/src/api/java/dev/engine_room/flywheel/api/visual/Visual.java#L1-L26)

章节来源
- [Visual.java:1-26](file://common/src/api/java/dev/engine_room/flywheel/api/visual/Visual.java#L1-L26)

### DynamicVisual 动态更新机制
- planFrame()：返回 Plan<Context>，在计划内可安全创建/获取 Instancer/Instance。
- Context：提供 camera、frustum、partialTick 与 limiter（DistanceUpdateLimiter）。
- 并发保证：planFrame 与 planTick 不会同时执行，可在计划内部并行化。

```mermaid
classDiagram
class DynamicVisual {
+planFrame() Plan~Context~
}
class Context {
+camera() Camera
+frustum() FrustumIntersection
+partialTick() float
+limiter() DistanceUpdateLimiter
}
class DistanceUpdateLimiter {
+shouldUpdate(distanceSquared : double) boolean
}
DynamicVisual --> Context : "使用"
Context --> DistanceUpdateLimiter : "使用"
```

图表来源
- [DynamicVisual.java:1-44](file://common/src/api/java/dev/engine_room/flywheel/api/visual/DynamicVisual.java#L1-L44)
- [DistanceUpdateLimiter.java:1-18](file://common/src/api/java/dev/engine_room/flywheel/api/visual/DistanceUpdateLimiter.java#L1-L18)

章节来源
- [DynamicVisual.java:1-44](file://common/src/api/java/dev/engine_room/flywheel/api/visual/DynamicVisual.java#L1-L44)
- [DistanceUpdateLimiter.java:1-18](file://common/src/api/java/dev/engine_room/flywheel/api/visual/DistanceUpdateLimiter.java#L1-L18)

### TickableVisual 定时更新接口
- planTick()：每 tick 调用，返回 Plan<Context>，适合 CPU 驱动的复杂逻辑。
- 并发保证：与 planFrame 互斥执行，避免竞态。

```mermaid
classDiagram
class TickableVisual {
+planTick() Plan~Context~
}
```

图表来源
- [TickableVisual.java:1-34](file://common/src/api/java/dev/engine_room/flywheel/api/visual/TickableVisual.java#L1-L34)

章节来源
- [TickableVisual.java:1-34](file://common/src/api/java/dev/engine_room/flywheel/api/visual/TickableVisual.java#L1-L34)

### EntityVisual 与 BlockEntityVisual 游戏对象可视化
- EntityVisual<T extends Entity>：绑定实体类型的可视化接口。
- BlockEntityVisual<T extends BlockEntity>：绑定方块实体的可视化接口，支持 collectCrumblingInstances 以参与破坏动画。

```mermaid
classDiagram
class EntityVisual {
}
class BlockEntityVisual {
+collectCrumblingInstances(consumer) void
}
EntityVisual <|-- EntityVisualImpl : "示例实现"
BlockEntityVisual <|-- BlockEntityVisualImpl : "示例实现"
```

图表来源
- [EntityVisual.java:1-7](file://common/src/api/java/dev/engine_room/flywheel/api/visual/EntityVisual.java#L1-L7)
- [BlockEntityVisual.java:1-32](file://common/src/api/java/dev/engine_room/flywheel/api/visual/BlockEntityVisual.java#L1-L32)

章节来源
- [EntityVisual.java:1-7](file://common/src/api/java/dev/engine_room/flywheel/api/visual/EntityVisual.java#L1-L7)
- [BlockEntityVisual.java:1-32](file://common/src/api/java/dev/engine_room/flywheel/api/visual/BlockEntityVisual.java#L1-L32)

### EffectVisual 效果可视化系统
- Effect：不绑定具体游戏对象，提供 level 与 visualize(ctx, partialTick) 生成 EffectVisual。
- EffectVisual<T extends Effect>：效果可视化接口，由 Effect 创建。

```mermaid
classDiagram
class Effect {
+level() LevelAccessor
+visualize(ctx : VisualizationContext, partialTick : float) EffectVisual
}
class EffectVisual {
}
Effect --> EffectVisual : "创建"
```

图表来源
- [Effect.java:1-22](file://common/src/api/java/dev/engine_room/flywheel/api/visual/Effect.java#L1-L22)
- [EffectVisual.java:1-5](file://common/src/api/java/dev/engine_room/flywheel/api/visual/EffectVisual.java#L1-L5)

章节来源
- [Effect.java:1-22](file://common/src/api/java/dev/engine_room/flywheel/api/visual/Effect.java#L1-L22)
- [EffectVisual.java:1-5](file://common/src/api/java/dev/engine_room/flywheel/api/visual/EffectVisual.java#L1-L5)

### 区块追踪与光照接口
- SectionTrackedVisual：设置 SectionCollector，声明要追踪的区块集合。
- LightUpdatedVisual：区块光照更新时回调 updateLight(partialTick)。
- ShaderLightVisual：请求后端将区块光照数据上传至 GPU，供着色器查询。

```mermaid
classDiagram
class SectionTrackedVisual {
+setSectionCollector(collector : SectionCollector) void
}
class SectionCollector {
+sections(sections : LongSet) void
}
class LightUpdatedVisual {
+updateLight(partialTick : float) void
}
class ShaderLightVisual {
}
SectionTrackedVisual <|-- LightUpdatedVisual
SectionTrackedVisual <|-- ShaderLightVisual
SectionTrackedVisual --> SectionCollector : "使用"
```

图表来源
- [SectionTrackedVisual.java:1-27](file://common/src/api/java/dev/engine_room/flywheel/api/visual/SectionTrackedVisual.java#L1-L27)
- [LightUpdatedVisual.java:1-23](file://common/src/api/java/dev/engine_room/flywheel/api/visual/LightUpdatedVisual.java#L1-L23)
- [ShaderLightVisual.java:1-15](file://common/src/api/java/dev/engine_room/flywheel/api/visual/ShaderLightVisual.java#L1-L15)

章节来源
- [SectionTrackedVisual.java:1-27](file://common/src/api/java/dev/engine_room/flywheel/api/visual/SectionTrackedVisual.java#L1-L27)
- [LightUpdatedVisual.java:1-23](file://common/src/api/java/dev/engine_room/flywheel/api/visual/LightUpdatedVisual.java#L1-L23)
- [ShaderLightVisual.java:1-15](file://common/src/api/java/dev/engine_room/flywheel/api/visual/ShaderLightVisual.java#L1-L15)

### 可视化上下文与管理器
- VisualizationContext：提供 InstancerProvider、renderOrigin 与 createEmbedding。
- VisualManager：维护某类对象的可视化数量与队列操作（add/remove/update）。
- EntityVisualizer / BlockEntityVisualizer：根据实体/方块实体类型创建 Visual，并可跳过原版渲染。

```mermaid
classDiagram
class VisualizationContext {
+instancerProvider() InstancerProvider
+renderOrigin() Vec3i
+createEmbedding(renderOrigin : Vec3i) VisualEmbedding
}
class VisualManager {
+visualCount() int
+queueAdd(obj) void
+queueRemove(obj) void
+queueUpdate(obj) void
}
class EntityVisualizer {
+createVisual(ctx : VisualizationContext, entity : T, partialTick : float) EntityVisual
+skipVanillaRender(entity : T) boolean
}
class BlockEntityVisualizer {
+createVisual(ctx : VisualizationContext, blockEntity : T, partialTick : float) BlockEntityVisual
+skipVanillaRender(blockEntity : T) boolean
}
```

图表来源
- [VisualizationContext.java:1-40](file://common/src/api/java/dev/engine_room/flywheel/api/visualization/VisualizationContext.java#L1-L40)
- [VisualManager.java:1-20](file://common/src/api/java/dev/engine_room/flywheel/api/visualization/VisualManager.java#L1-L20)
- [EntityVisualizer.java:1-28](file://common/src/api/java/dev/engine_room/flywheel/api/visualization/EntityVisualizer.java#L1-L28)
- [BlockEntityVisualizer.java:1-28](file://common/src/api/java/dev/engine_room/flywheel/api/visualization/BlockEntityVisualizer.java#L1-L28)

章节来源
- [VisualizationContext.java:1-40](file://common/src/api/java/dev/engine_room/flywheel/api/visualization/VisualizationContext.java#L1-L40)
- [VisualManager.java:1-20](file://common/src/api/java/dev/engine_room/flywheel/api/visualization/VisualManager.java#L1-L20)
- [EntityVisualizer.java:1-28](file://common/src/api/java/dev/engine_room/flywheel/api/visualization/EntityVisualizer.java#L1-L28)
- [BlockEntityVisualizer.java:1-28](file://common/src/api/java/dev/engine_room/flywheel/api/visualization/BlockEntityVisualizer.java#L1-L28)

### 自定义可视化实现步骤与最佳实践
- 选择合适接口：
  - 简单、GPU 动画优先：实现 Visual.update。
  - 每帧复杂逻辑：实现 DynamicVisual.planFrame，并在计划内更新实例。
  - 每 tick 逻辑：实现 TickableVisual.planTick。
  - 游戏对象：实现 EntityVisual 或 BlockEntityVisual。
  - 效果：实现 Effect.visualize 并返回 EffectVisual。
- 使用上下文：
  - 通过 VisualizationContext.instancerProvider 获取 Instancer/Instance。
  - 使用 renderOrigin 计算世界坐标偏移，避免浮点精度问题。
  - 使用 createEmbedding 组合多个可视化。
- 区块与光照：
  - 需要区块信息时实现 SectionTrackedVisual，并在 setSectionCollector 中声明区块集合。
  - 需要响应光照变化时实现 LightUpdatedVisual.updateLight。
  - 需要在着色器中查询光照时实现 ShaderLightVisual。
- 性能优化：
  - 使用 DistanceUpdateLimiter.shouldUpdate 限制远距离对象的更新频率。
  - 在 planFrame/planTick 的计划内并行化任务，注意外部状态同步。
  - 合理拆分更新逻辑，减少每帧/每 tick 的 CPU 开销。
- 资源管理：
  - 在 delete() 中释放所有资源，避免内存泄漏。
  - 对于 BlockEntityVisual，注意块状态变化会触发重建，确保状态一致性。

章节来源
- [DynamicVisual.java:1-44](file://common/src/api/java/dev/engine_room/flywheel/api/visual/DynamicVisual.java#L1-L44)
- [TickableVisual.java:1-34](file://common/src/api/java/dev/engine_room/flywheel/api/visual/TickableVisual.java#L1-L34)
- [VisualizationContext.java:1-40](file://common/src/api/java/dev/engine_room/flywheel/api/visualization/VisualizationContext.java#L1-L40)
- [SectionTrackedVisual.java:1-27](file://common/src/api/java/dev/engine_room/flywheel/api/visual/SectionTrackedVisual.java#L1-L27)
- [LightUpdatedVisual.java:1-23](file://common/src/api/java/dev/engine_room/flywheel/api/visual/LightUpdatedVisual.java#L1-L23)
- [ShaderLightVisual.java:1-15](file://common/src/api/java/dev/engine_room/flywheel/api/visual/ShaderLightVisual.java#L1-L15)
- [DistanceUpdateLimiter.java:1-18](file://common/src/api/java/dev/engine_room/flywheel/api/visual/DistanceUpdateLimiter.java#L1-L18)
- [BlockEntityVisual.java:1-32](file://common/src/api/java/dev/engine_room/flywheel/api/visual/BlockEntityVisual.java#L1-L32)

## 依赖关系分析
- Visual 是所有可视化的根接口，其他接口均直接或间接继承自它。
- DynamicVisual 与 TickableVisual 提供不同时间粒度的更新钩子，二者互斥执行。
- SectionTrackedVisual 是区块追踪的基础，派生出 LightUpdatedVisual 与 ShaderLightVisual。
- VisualizationContext 为创建 Visual 提供必要上下文，包括 InstancerProvider、坐标原点与嵌入组合能力。
- EntityVisualizer / BlockEntityVisualizer 作为工厂，负责根据游戏对象类型创建对应 Visual。

```mermaid
graph TB
V["Visual"] --> DV["DynamicVisual"]
V --> TV["TickableVisual"]
V --> EV["EntityVisual"]
V --> BEV["BlockEntityVisual"]
V --> EFXV["EffectVisual"]
STV["SectionTrackedVisual"] --> LUV["LightUpdatedVisual"]
STV --> SLV["ShaderLightVisual"]
DV --> DUL["DistanceUpdateLimiter"]
VC["VisualizationContext"] --> EVZ["EntityVisualizer"]
VC --> BEVZ["BlockEntityVisualizer"]
```

图表来源
- [Visual.java:1-26](file://common/src/api/java/dev/engine_room/flywheel/api/visual/Visual.java#L1-L26)
- [DynamicVisual.java:1-44](file://common/src/api/java/dev/engine_room/flywheel/api/visual/DynamicVisual.java#L1-L44)
- [TickableVisual.java:1-34](file://common/src/api/java/dev/engine_room/flywheel/api/visual/TickableVisual.java#L1-L34)
- [SectionTrackedVisual.java:1-27](file://common/src/api/java/dev/engine_room/flywheel/api/visual/SectionTrackedVisual.java#L1-L27)
- [LightUpdatedVisual.java:1-23](file://common/src/api/java/dev/engine_room/flywheel/api/visual/LightUpdatedVisual.java#L1-L23)
- [ShaderLightVisual.java:1-15](file://common/src/api/java/dev/engine_room/flywheel/api/visual/ShaderLightVisual.java#L1-L15)
- [DistanceUpdateLimiter.java:1-18](file://common/src/api/java/dev/engine_room/flywheel/api/visual/DistanceUpdateLimiter.java#L1-L18)
- [VisualizationContext.java:1-40](file://common/src/api/java/dev/engine_room/flywheel/api/visualization/VisualizationContext.java#L1-L40)
- [EntityVisualizer.java:1-28](file://common/src/api/java/dev/engine_room/flywheel/api/visualization/EntityVisualizer.java#L1-L28)
- [BlockEntityVisualizer.java:1-28](file://common/src/api/java/dev/engine_room/flywheel/api/visualization/BlockEntityVisualizer.java#L1-L28)

章节来源
- [Visual.java:1-26](file://common/src/api/java/dev/engine_room/flywheel/api/visual/Visual.java#L1-L26)
- [SectionTrackedVisual.java:1-27](file://common/src/api/java/dev/engine_room/flywheel/api/visual/SectionTrackedVisual.java#L1-L27)
- [VisualizationContext.java:1-40](file://common/src/api/java/dev/engine_room/flywheel/api/visualization/VisualizationContext.java#L1-L40)

## 性能考量
- 更新粒度选择：
  - 简单动画优先使用 Visual.update，减少 CPU 开销。
  - 复杂逻辑使用 DynamicVisual.planFrame 或 TickableVisual.planTick，并在计划内并行化。
- 距离限频：
  - 使用 DistanceUpdateLimiter.shouldUpdate 限制远距离对象的更新频率，降低不必要的计算。
- 区块与光照：
  - 仅在必要时声明区块追踪，避免过多区块导致额外开销。
  - ShaderLightVisual 的光照数据全局共享，合理利用可减少重复上传。
- 资源管理：
  - 及时在 delete() 中释放资源，避免内存泄漏。
  - BlockEntityVisual 的生命周期与块状态一致，注意重建成本。

[本节为通用指导，无需特定文件引用]

## 故障排查指南
- 更新未生效：
  - 检查是否实现了正确的接口（DynamicVisual/TickableVisual），并确保在计划内更新实例。
  - 确认 DistanceUpdateLimiter.shouldUpdate 返回值是否符合预期。
- 光照异常：
  - 若需着色器查询光照，请实现 ShaderLightVisual 并正确声明区块集合。
  - 若需响应光照变化，实现 LightUpdatedVisual.updateLight 并在其中更新状态。
- 位置偏移错误：
  - 使用 VisualizationContext.renderOrigin 计算世界坐标偏移，避免浮点精度问题。
- 资源泄漏：
  - 确保在 delete() 中释放所有资源，特别是 Instancer/Instance。
- 原版渲染冲突：
  - 在 EntityVisualizer / BlockEntityVisualizer 中正确实现 skipVanillaRender，避免重复渲染。

章节来源
- [DynamicVisual.java:1-44](file://common/src/api/java/dev/engine_room/flywheel/api/visual/DynamicVisual.java#L1-L44)
- [TickableVisual.java:1-34](file://common/src/api/java/dev/engine_room/flywheel/api/visual/TickableVisual.java#L1-L34)
- [SectionTrackedVisual.java:1-27](file://common/src/api/java/dev/engine_room/flywheel/api/visual/SectionTrackedVisual.java#L1-L27)
- [LightUpdatedVisual.java:1-23](file://common/src/api/java/dev/engine_room/flywheel/api/visual/LightUpdatedVisual.java#L1-L23)
- [ShaderLightVisual.java:1-15](file://common/src/api/java/dev/engine_room/flywheel/api/visual/ShaderLightVisual.java#L1-L15)
- [VisualizationContext.java:1-40](file://common/src/api/java/dev/engine_room/flywheel/api/visualization/VisualizationContext.java#L1-L40)
- [EntityVisualizer.java:1-28](file://common/src/api/java/dev/engine_room/flywheel/api/visualization/EntityVisualizer.java#L1-L28)
- [BlockEntityVisualizer.java:1-28](file://common/src/api/java/dev/engine_room/flywheel/api/visualization/BlockEntityVisualizer.java#L1-L28)

## 结论
Flywheel 的可视化 API 提供了清晰、可扩展的接口体系，支持从简单 GPU 动画到复杂 CPU 驱动动画的全场景需求。通过 DynamicVisual、TickableVisual、EntityVisual、BlockEntityVisual、EffectVisual 等接口，开发者可以灵活构建高性能的可视化系统。结合区块追踪与光照接口，可实现更丰富的视觉效果。遵循本文档的最佳实践，可有效提升性能与稳定性。

[本节为总结性内容，无需特定文件引用]

## 附录
- 常用接口速查：
  - Visual.update/delete：基础生命周期。
  - DynamicVisual.planFrame：每帧更新。
  - TickableVisual.planTick：每 tick 更新。
  - EntityVisual/BlockEntityVisual：游戏对象可视化。
  - Effect.visualize/EffectVisual：效果可视化。
  - SectionTrackedVisual/LightUpdatedVisual/ShaderLightVisual：区块与光照。
  - DistanceUpdateLimiter：距离限频。
  - VisualizationContext：创建上下文。
  - VisualManager：可视化队列管理。
  - EntityVisualizer/BlockEntityVisualizer：工厂接口。

[本节为补充信息，无需特定文件引用]