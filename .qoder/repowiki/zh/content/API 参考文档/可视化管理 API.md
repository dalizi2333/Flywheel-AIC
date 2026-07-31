# 可视化管理 API

<cite>
**本文引用的文件**   
- [VisualizationContext.java](file://common/src/api/java/dev/engine_room/flywheel/api/visualization/VisualizationContext.java)
- [VisualEmbedding.java](file://common/src/api/java/dev/engine_room/flywheel/api/visualization/VisualEmbedding.java)
- [VisualizationManager.java](file://common/src/api/java/dev/engine_room/flywheel/api/visualization/VisualizationManager.java)
- [VisualManager.java](file://common/src/api/java/dev/engine_room/flywheel/api/visualization/VisualManager.java)
- [VisualizerRegistry.java](file://common/src/api/java/dev/engine_room/flywheel/api/visualization/VisualizerRegistry.java)
- [BlockEntityVisualizer.java](file://common/src/api/java/dev/engine_room/flywheel/api/visualization/BlockEntityVisualizer.java)
- [EntityVisualizer.java](file://common/src/api/java/dev/engine_room/flywheel/api/visualization/EntityVisualizer.java)
- [InstancerProvider.java](file://common/src/api/java/dev/engine_room/flywheel/api/instance/InstancerProvider.java)
- [VisualizationManagerImpl.java](file://common/src/main/java/dev/engine_room/flywheel/impl/visualization/VisualizationManagerImpl.java)
- [VisualManagerImpl.java](file://common/src/main/java/dev/engine_room/flywheel/impl/visualization/VisualManagerImpl.java)
- [VisualizerRegistryImpl.java](file://common/src/main/java/dev/engine_room/flywheel/impl/visualization/VisualizerRegistryImpl.java)
- [Storage.java](file://common/src/main/java/dev/engine_room/flywheel/impl/visualization/storage/Storage.java)
- [DynamicVisual.java](file://common/src/api/java/dev/engine_room/flywheel/api/visual/DynamicVisual.java)
- [TickableVisual.java](file://common/src/api/java/dev/engine_room/flywheel/api/visual/TickableVisual.java)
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
10. [附录：使用示例与最佳实践](#附录使用示例与最佳实践)

## 简介
本参考文档面向 Flywheel 的可视化管理 API，聚焦以下目标：
- 解释 VisualizationContext 的上下文管理能力（实例化器提供、渲染环境访问、嵌入组合）。
- 说明 VisualizationManager 的可视化管理接口（获取管理器、渲染调度、三类可视对象管理）。
- 阐述 VisualManager 的管理器模式与批量操作（队列式增删改、帧/刻计划编排）。
- 详解 VisualizerRegistry 的注册表机制与扩展点（为方块实体与实体类型绑定自定义可视化器）。
- 提供完整的初始化与使用流程示例路径，帮助快速上手。

## 项目结构
Flywheel 将可视化管理分为“API 层”和“实现层”：
- API 层定义稳定接口：VisualizationContext、VisualizationManager、VisualManager、VisualizerRegistry、各类 Visualizer 等。
- 实现层提供具体逻辑：VisualizationManagerImpl、VisualManagerImpl、VisualizerRegistryImpl、Storage 抽象及具体存储等。

```mermaid
graph TB
subgraph "API 层"
A["VisualizationContext"]
B["VisualEmbedding"]
C["VisualizationManager"]
D["VisualManager<T>"]
E["VisualizerRegistry"]
F["BlockEntityVisualizer"]
G["EntityVisualizer"]
H["InstancerProvider"]
end
subgraph "实现层"
I["VisualizationManagerImpl"]
J["VisualManagerImpl"]
K["VisualizerRegistryImpl"]
L["Storage<T>"]
end
A --> H
B --> A
C --> D
E --> F
E --> G
I --> J
I --> L
K --> F
K --> G
```

图表来源
- [VisualizationContext.java:1-40](file://common/src/api/java/dev/engine_room/flywheel/api/visualization/VisualizationContext.java#L1-L40)
- [VisualEmbedding.java:1-36](file://common/src/api/java/dev/engine_room/flywheel/api/visualization/VisualEmbedding.java#L1-L36)
- [VisualizationManager.java:1-78](file://common/src/api/java/dev/engine_room/flywheel/api/visualization/VisualizationManager.java#L1-L78)
- [VisualManager.java:1-20](file://common/src/api/java/dev/engine_room/flywheel/api/visualization/VisualManager.java#L1-L20)
- [VisualizerRegistry.java:1-60](file://common/src/api/java/dev/engine_room/flywheel/api/visualization/VisualizerRegistry.java#L1-L60)
- [BlockEntityVisualizer.java:1-28](file://common/src/api/java/dev/engine_room/flywheel/api/visualization/BlockEntityVisualizer.java#L1-L28)
- [EntityVisualizer.java:1-28](file://common/src/api/java/dev/engine_room/flywheel/api/visualization/EntityVisualizer.java#L1-L28)
- [InstancerProvider.java:1-49](file://common/src/api/java/dev/engine_room/flywheel/api/instance/InstancerProvider.java#L1-L49)
- [VisualizationManagerImpl.java:1-385](file://common/src/main/java/dev/engine_room/flywheel/impl/visualization/VisualizationManagerImpl.java#L1-L385)
- [VisualManagerImpl.java:1-99](file://common/src/main/java/dev/engine_room/flywheel/impl/visualization/VisualManagerImpl.java#L1-L99)
- [VisualizerRegistryImpl.java:1-37](file://common/src/main/java/dev/engine_room/flywheel/impl/visualization/VisualizerRegistryImpl.java#L1-L37)
- [Storage.java:1-192](file://common/src/main/java/dev/engine_room/flywheel/impl/visualization/storage/Storage.java#L1-L192)

章节来源
- [VisualizationContext.java:1-40](file://common/src/api/java/dev/engine_room/flywheel/api/visualization/VisualizationContext.java#L1-L40)
- [VisualizationManager.java:1-78](file://common/src/api/java/dev/engine_room/flywheel/api/visualization/VisualizationManager.java#L1-L78)
- [VisualManager.java:1-20](file://common/src/api/java/dev/engine_room/flywheel/api/visualization/VisualManager.java#L1-L20)
- [VisualizerRegistry.java:1-60](file://common/src/api/java/dev/engine_room/flywheel/api/visualization/VisualizerRegistry.java#L1-L60)
- [VisualizationManagerImpl.java:1-385](file://common/src/main/java/dev/engine_room/flywheel/impl/visualization/VisualizationManagerImpl.java#L1-L385)
- [VisualManagerImpl.java:1-99](file://common/src/main/java/dev/engine_room/flywheel/impl/visualization/VisualManagerImpl.java#L1-L99)
- [VisualizerRegistryImpl.java:1-37](file://common/src/main/java/dev/engine_room/flywheel/impl/visualization/VisualizerRegistryImpl.java#L1-L37)
- [Storage.java:1-192](file://common/src/main/java/dev/engine_room/flywheel/impl/visualization/storage/Storage.java#L1-L192)

## 核心组件
- VisualizationContext：创建可视化时的上下文，提供 InstancerProvider、renderOrigin、以及创建 VisualEmbedding 的能力。用于在正确的世界坐标下生成实例，避免远端浮点精度问题。
- VisualEmbedding：可应用变换的可视化上下文，支持将多个子可视化组合为“子视觉”，并负责其生命周期管理。
- VisualizationManager：按关卡维度管理的入口，提供 supportsVisualization/get/getOrThrow、renderOrigin、blockEntities()/entities()/effects() 三类可视对象管理器，以及 RenderDispatcher 渲染调度。
- VisualManager<T>：通用可视对象管理器，提供 visualCount、queueAdd/queueRemove/queueUpdate 批量操作，内部通过事务队列与 Storage 协作。
- VisualizerRegistry：注册表，提供 get/set 方法为 BlockEntityType/EntityType 绑定或查询对应的 BlockEntityVisualizer/EntityVisualizer。
- Storage<T>：抽象存储，维护对象到 Visual 的映射，处理 add/remove/update/recreateAll/invalidate，并按 Visual 的类型分发 frame/tick/light 更新计划。

章节来源
- [VisualizationContext.java:1-40](file://common/src/api/java/dev/engine_room/flywheel/api/visualization/VisualizationContext.java#L1-L40)
- [VisualEmbedding.java:1-36](file://common/src/api/java/dev/engine_room/flywheel/api/visualization/VisualEmbedding.java#L1-L36)
- [VisualizationManager.java:1-78](file://common/src/api/java/dev/engine_room/flywheel/api/visualization/VisualizationManager.java#L1-L78)
- [VisualManager.java:1-20](file://common/src/api/java/dev/engine_room/flywheel/api/visualization/VisualManager.java#L1-L20)
- [VisualizerRegistry.java:1-60](file://common/src/api/java/dev/engine_room/flywheel/api/visualization/VisualizerRegistry.java#L1-L60)
- [Storage.java:1-192](file://common/src/main/java/dev/engine_room/flywheel/impl/visualization/storage/Storage.java#L1-L192)

## 架构总览
下图展示了从高层 API 到底层实现的调用关系与数据流。

```mermaid
classDiagram
class VisualizationContext {
+instancerProvider() InstancerProvider
+renderOrigin() Vec3i
+createEmbedding(renderOrigin) VisualEmbedding
}
class VisualEmbedding {
+transforms(pose, normal) void
+delete() void
}
class VisualizationManager {
+supportsVisualization(level) boolean
+get(level) VisualizationManager
+getOrThrow(level) VisualizationManager
+renderOrigin() Vec3i
+blockEntities() VisualManager<BlockEntity>
+entities() VisualManager<Entity>
+effects() VisualManager<Effect>
+renderDispatcher() RenderDispatcher
}
class VisualManager_T_ {
+visualCount() int
+queueAdd(obj) void
+queueRemove(obj) void
+queueUpdate(obj) void
}
class VisualizerRegistry {
+getVisualizer(BlockEntityType) BlockEntityVisualizer
+getVisualizer(EntityType) EntityVisualizer
+setVisualizer(BlockEntityType, visualizer) void
+setVisualizer(EntityType, visualizer) void
}
class VisualizationManagerImpl {
-taskExecutor
-frameLimiter
-renderDispatcher
-level
-lateInit
-blockEntities
-entities
-effects
+tick() void
+beginFrame(ctx) void
+render(ctx) void
+renderCrumbling(ctx, destructionProgress) void
}
class VisualManagerImpl_T_S_ {
-queue
-storage
+processQueue(ctx, partialTick) void
+framePlan(ctx) Plan
+tickPlan(ctx) Plan
+onLightUpdate(section) void
+invalidate() void
}
class Storage_T_ {
-visuals
-dynamicVisuals
-tickableVisuals
-simpleDynamicVisuals
-simpleTickableVisuals
-lightUpdatedVisuals
-shaderLightVisuals
+add(ctx, obj, partialTick) void
+remove(obj) void
+update(obj, partialTick) void
+recreateAll(ctx, partialTick) void
+invalidate() void
}
class InstancerProvider {
+instancer(type, model, bias) Instancer
}
VisualizationManagerImpl --> VisualManagerImpl : "管理三类对象"
VisualManagerImpl_T_S_ --> Storage_T_ : "委托存储"
VisualizationContext --> InstancerProvider : "提供实例化器"
VisualEmbedding ..|> VisualizationContext : "扩展"
VisualizationManager <|.. VisualizationManagerImpl : "实现"
VisualManager_T_ <|.. VisualManagerImpl_T_S_ : "实现"
VisualizerRegistry <|.. VisualizerRegistryImpl : "实现"
```

图表来源
- [VisualizationContext.java:1-40](file://common/src/api/java/dev/engine_room/flywheel/api/visualization/VisualizationContext.java#L1-L40)
- [VisualEmbedding.java:1-36](file://common/src/api/java/dev/engine_room/flywheel/api/visualization/VisualEmbedding.java#L1-L36)
- [VisualizationManager.java:1-78](file://common/src/api/java/dev/engine_room/flywheel/api/visualization/VisualizationManager.java#L1-L78)
- [VisualManager.java:1-20](file://common/src/api/java/dev/engine_room/flywheel/api/visualization/VisualManager.java#L1-L20)
- [VisualizerRegistry.java:1-60](file://common/src/api/java/dev/engine_room/flywheel/api/visualization/VisualizerRegistry.java#L1-L60)
- [VisualizationManagerImpl.java:1-385](file://common/src/main/java/dev/engine_room/flywheel/impl/visualization/VisualizationManagerImpl.java#L1-L385)
- [VisualManagerImpl.java:1-99](file://common/src/main/java/dev/engine_room/flywheel/impl/visualization/VisualManagerImpl.java#L1-L99)
- [Storage.java:1-192](file://common/src/main/java/dev/engine_room/flywheel/impl/visualization/storage/Storage.java#L1-L192)
- [InstancerProvider.java:1-49](file://common/src/api/java/dev/engine_room/flywheel/api/instance/InstancerProvider.java#L1-L49)

## 详细组件分析

### VisualizationContext 与 VisualEmbedding
- 职责
  - 提供 InstancerProvider，供可视化器按需获取 Instancer 以渲染模型。
  - 提供 renderOrigin，确保在世界坐标中正确定位，避免远距离浮点误差。
  - 创建 VisualEmbedding，用于组合大型复合可视化（子视觉），并可设置变换矩阵。
- 关键点
  - 所有模型以 (0,0,0) 渲染，实际位置需减去 renderOrigin。
  - VisualEmbedding 支持 delete，释放资源后仍可继续运行直至子实例全部删除。

```mermaid
flowchart TD
Start(["进入可视化创建"]) --> GetCtx["获取 VisualizationContext"]
GetCtx --> UseProvider["通过 instancerProvider 获取 Instancer"]
UseProvider --> CreateInstances["创建/更新实例"]
GetCtx --> Compose["可选：createEmbedding 创建子视觉"]
Compose --> SetTransform["设置变换矩阵 transforms"]
SetTransform --> ManageLifecycle["管理子视觉生命周期"]
CreateInstances --> End(["完成"])
ManageLifecycle --> End
```

章节来源
- [VisualizationContext.java:1-40](file://common/src/api/java/dev/engine_room/flywheel/api/visualization/VisualizationContext.java#L1-L40)
- [VisualEmbedding.java:1-36](file://common/src/api/java/dev/engine_room/flywheel/api/visualization/VisualEmbedding.java#L1-L36)
- [InstancerProvider.java:1-49](file://common/src/api/java/dev/engine_room/flywheel/api/instance/InstancerProvider.java#L1-L49)

### VisualizationManager 与 RenderDispatcher
- 职责
  - 按关卡维度提供可视化能力开关与实例获取。
  - 暴露 blockEntities()/entities()/effects() 三类 VisualManager。
  - 提供 RenderDispatcher 以在合适的渲染阶段触发准备与绘制。
- 渲染阶段
  - onStartLevelRender：准备可视化（更新渲染原点、构建帧计划）。
  - afterEntities：执行渲染。
  - beforeCrumbling：处理破碎方块实体。

```mermaid
sequenceDiagram
participant App as "应用/客户端"
participant VM as "VisualizationManager"
participant Impl as "VisualizationManagerImpl"
participant VMI as "VisualManagerImpl(三类)"
participant Eng as "Engine"
App->>VM : getOrThrow(level)
VM-->>App : VisualizationManager
App->>VM : renderDispatcher()
VM-->>App : RenderDispatcher
App->>Impl : onStartLevelRender(ctx)
Impl->>Impl : beginFrame(ctx)
Impl->>VMI : 执行 tick/frame 计划
App->>Impl : afterEntities(ctx)
Impl->>Eng : render(ctx)
App->>Impl : beforeCrumbling(ctx, map)
Impl->>Impl : renderCrumbling(ctx, map)
```

图表来源
- [VisualizationManager.java:1-78](file://common/src/api/java/dev/engine_room/flywheel/api/visualization/VisualizationManager.java#L1-L78)
- [VisualizationManagerImpl.java:1-385](file://common/src/main/java/dev/engine_room/flywheel/impl/visualization/VisualizationManagerImpl.java#L1-L385)

章节来源
- [VisualizationManager.java:1-78](file://common/src/api/java/dev/engine_room/flywheel/api/visualization/VisualizationManager.java#L1-L78)
- [VisualizationManagerImpl.java:1-385](file://common/src/main/java/dev/engine_room/flywheel/impl/visualization/VisualizationManagerImpl.java#L1-L385)

### VisualManager<T> 与 VisualManagerImpl<T,S>
- 职责
  - 提供批量操作接口：queueAdd/queueRemove/queueUpdate。
  - 内部维护并发队列，按帧/刻周期消费队列并调用 Storage 的 add/remove/update。
  - 提供 framePlan/tickPlan，将队列处理与存储的计划组合执行。
- 设计要点
  - 非阻塞入队，延迟至帧/刻计划执行时统一处理，提升吞吐。
  - 与 Storage 解耦，便于针对不同类型对象定制存储策略。

```mermaid
flowchart TD
QStart(["入队请求"]) --> EnqAdd{"queueAdd?"}
EnqAdd --> |是| AddQ["加入 ADD 事务"]
EnqAdd --> |否| CheckUpdate{"queueUpdate?"}
CheckUpdate --> |是| UpdateQ["加入 UPDATE 事务"]
CheckUpdate --> |否| RemoveQ{"queueRemove?"}
RemoveQ --> |是| RemoveQ2["加入 REMOVE 事务"]
RemoveQ --> |否| EndQ(["结束"])
AddQ --> FrameTick["帧/刻计划执行"]
UpdateQ --> FrameTick
RemoveQ2 --> FrameTick
FrameTick --> Process["遍历队列并调用 Storage.add/remove/update"]
Process --> End(["完成"])
```

图表来源
- [VisualManager.java:1-20](file://common/src/api/java/dev/engine_room/flywheel/api/visualization/VisualManager.java#L1-L20)
- [VisualManagerImpl.java:1-99](file://common/src/main/java/dev/engine_room/flywheel/impl/visualization/VisualManagerImpl.java#L1-L99)
- [Storage.java:1-192](file://common/src/main/java/dev/engine_room/flywheel/impl/visualization/storage/Storage.java#L1-L192)

章节来源
- [VisualManager.java:1-20](file://common/src/api/java/dev/engine_room/flywheel/api/visualization/VisualManager.java#L1-L20)
- [VisualManagerImpl.java:1-99](file://common/src/main/java/dev/engine_room/flywheel/impl/visualization/VisualManagerImpl.java#L1-L99)

### VisualizerRegistry 与扩展点
- 职责
  - 为 BlockEntityType/EntityType 注册或查询对应的 BlockEntityVisualizer/EntityVisualizer。
  - 通过 FlwApiLink 桥接实现，最终由 VisualizerRegistryImpl 调用扩展点注入。
- 扩展方式
  - 在模组初始化阶段调用 setVisualizer 为特定类型绑定自定义可视化器。
  - 通过 skipVanillaRender 控制是否跳过原版渲染。

```mermaid
classDiagram
class VisualizerRegistry {
+getVisualizer(BlockEntityType) BlockEntityVisualizer
+getVisualizer(EntityType) EntityVisualizer
+setVisualizer(BlockEntityType, visualizer) void
+setVisualizer(EntityType, visualizer) void
}
class VisualizerRegistryImpl {
+getVisualizer(BlockEntityType) BlockEntityVisualizer
+getVisualizer(EntityType) EntityVisualizer
+setVisualizer(BlockEntityType, visualizer) void
+setVisualizer(EntityType, visualizer) void
}
class BlockEntityVisualizer {
+createVisual(ctx, be, partialTick) BlockEntityVisual
+skipVanillaRender(be) boolean
}
class EntityVisualizer {
+createVisual(ctx, entity, partialTick) EntityVisual
+skipVanillaRender(entity) boolean
}
VisualizerRegistry <|.. VisualizerRegistryImpl : "实现"
VisualizerRegistry --> BlockEntityVisualizer : "注册/查询"
VisualizerRegistry --> EntityVisualizer : "注册/查询"
```

图表来源
- [VisualizerRegistry.java:1-60](file://common/src/api/java/dev/engine_room/flywheel/api/visualization/VisualizerRegistry.java#L1-L60)
- [VisualizerRegistryImpl.java:1-37](file://common/src/main/java/dev/engine_room/flywheel/impl/visualization/VisualizerRegistryImpl.java#L1-L37)
- [BlockEntityVisualizer.java:1-28](file://common/src/api/java/dev/engine_room/flywheel/api/visualization/BlockEntityVisualizer.java#L1-L28)
- [EntityVisualizer.java:1-28](file://common/src/api/java/dev/engine_room/flywheel/api/visualization/EntityVisualizer.java#L1-L28)

章节来源
- [VisualizerRegistry.java:1-60](file://common/src/api/java/dev/engine_room/flywheel/api/visualization/VisualizerRegistry.java#L1-L60)
- [VisualizerRegistryImpl.java:1-37](file://common/src/main/java/dev/engine_room/flywheel/impl/visualization/VisualizerRegistryImpl.java#L1-L37)
- [BlockEntityVisualizer.java:1-28](file://common/src/api/java/dev/engine_room/flywheel/api/visualization/BlockEntityVisualizer.java#L1-L28)
- [EntityVisualizer.java:1-28](file://common/src/api/java/dev/engine_room/flywheel/api/visualization/EntityVisualizer.java#L1-L28)

### Storage 抽象与可视对象生命周期
- 职责
  - 维护对象到 Visual 的映射，处理 add/remove/update/recreateAll/invalidate。
  - 根据 Visual 类型（Dynamic/Tickable/LightUpdated/ShaderLight）分派对应计划。
- 关键流程
  - add：若不存在则 createRaw -> setup -> 记录；否则忽略。
  - remove：从映射移除并清理相关计划集合，调用 delete。
  - update：对已存在 Visual 调用 update。
  - recreateAll：重建所有 Visual（如渲染原点变化）。
  - invalidate：彻底清理所有资源。

```mermaid
flowchart TD
SStart(["Storage.add/remove/update"]) --> Decide{"动作类型"}
Decide --> |ADD| AddPath["查找是否存在 -> 不存在则 createRaw/setup -> 记录"]
Decide --> |REMOVE| RemovePath["移除映射 -> 清理计划集合 -> delete"]
Decide --> |UPDATE| UpdatePath["查找 Visual -> 调用 update"]
AddPath --> SEnd(["完成"])
RemovePath --> SEnd
UpdatePath --> SEnd
```

图表来源
- [Storage.java:1-192](file://common/src/main/java/dev/engine_room/flywheel/impl/visualization/storage/Storage.java#L1-L192)

章节来源
- [Storage.java:1-192](file://common/src/main/java/dev/engine_room/flywheel/impl/visualization/storage/Storage.java#L1-L192)

### 动态与可刻更新的 Visual
- DynamicVisual：每帧回调 planFrame，适合 GPU 动画或复杂 CPU 驱动更新。
- TickableVisual：每刻回调 planTick，适合低频状态更新。
- Storage 会根据 Visual 类型自动注册相应计划并在帧/刻阶段执行。

章节来源
- [DynamicVisual.java:1-44](file://common/src/api/java/dev/engine_room/flywheel/api/visual/DynamicVisual.java#L1-L44)
- [TickableVisual.java:1-34](file://common/src/api/java/dev/engine_room/flywheel/api/visual/TickableVisual.java#L1-L34)
- [Storage.java:1-192](file://common/src/main/java/dev/engine_room/flywheel/impl/visualization/storage/Storage.java#L1-L192)

## 依赖关系分析
- VisualizationManagerImpl 依赖 TaskExecutor、Engine、DistanceUpdateLimiter，协调三类 VisualManagerImpl 与 Storage。
- VisualManagerImpl 依赖 Storage，并通过并发队列缓冲变更。
- VisualizerRegistryImpl 通过扩展点注入 BlockEntityType/EntityType 的可视化器。
- Storage 依赖多种 Visual 接口，按类型组织计划执行。

```mermaid
graph LR
VMImpl["VisualizationManagerImpl"] --> VMI_BE["VisualManagerImpl<BlockEntity>"]
VMImpl --> VMI_ENT["VisualManagerImpl<Entity>"]
VMImpl --> VMI_EFF["VisualManagerImpl<Effect>"]
VMI_BE --> ST_BE["Storage<BlockEntity>"]
VMI_ENT --> ST_ENT["Storage<Entity>"]
VMI_EFF --> ST_EFF["Storage<Effect>"]
REG["VisualizerRegistryImpl"] --> BE_VIS["BlockEntityVisualizer"]
REG --> ENT_VIS["EntityVisualizer"]
```

图表来源
- [VisualizationManagerImpl.java:1-385](file://common/src/main/java/dev/engine_room/flywheel/impl/visualization/VisualizationManagerImpl.java#L1-L385)
- [VisualManagerImpl.java:1-99](file://common/src/main/java/dev/engine_room/flywheel/impl/visualization/VisualManagerImpl.java#L1-L99)
- [VisualizerRegistryImpl.java:1-37](file://common/src/main/java/dev/engine_room/flywheel/impl/visualization/VisualizerRegistryImpl.java#L1-L37)
- [Storage.java:1-192](file://common/src/main/java/dev/engine_room/flywheel/impl/visualization/storage/Storage.java#L1-L192)

章节来源
- [VisualizationManagerImpl.java:1-385](file://common/src/main/java/dev/engine_room/flywheel/impl/visualization/VisualizationManagerImpl.java#L1-L385)
- [VisualManagerImpl.java:1-99](file://common/src/main/java/dev/engine_room/flywheel/impl/visualization/VisualManagerImpl.java#L1-L99)
- [VisualizerRegistryImpl.java:1-37](file://common/src/main/java/dev/engine_room/flywheel/impl/visualization/VisualizerRegistryImpl.java#L1-L37)
- [Storage.java:1-192](file://common/src/main/java/dev/engine_room/flywheel/impl/visualization/storage/Storage.java#L1-L192)

## 性能考量
- 批量化与延迟处理
  - VisualManagerImpl 使用并发队列缓冲增删改，避免频繁同步开销。
  - Storage 将不同 Visual 类型的计划分离，减少不必要的计算。
- 距离与更新限制
  - DistanceUpdateLimiter 可限制更新频率，降低高频场景压力。
- 渲染顺序控制
  - InstancerProvider 支持 bias 参数控制绘制顺序，便于叠加效果。
- 光区更新优化
  - Storage 维护 LightUpdatedVisual 与 ShaderLightVisual 的分区跟踪，仅更新受影响区块。

[本节为通用性能建议，不直接分析具体文件]

## 故障排查指南
- 无法获取 VisualizationManager
  - 检查 supportsVisualization 条件：后端是否启用、是否为客户端世界、是否为目标主世界或实现了 VisualizationLevel。
  - 使用 getOrThrow 可在不支持时抛出异常以便快速定位。
- 可视化未生效
  - 确认已通过 queueAdd/queueUpdate 入队，且帧/刻计划已执行。
  - 检查 VisualizerRegistry 是否正确注册了可视化器。
- 资源泄漏
  - 确保 Visual.delete 被调用；Storage.invalidate 会清理所有 Visual。
  - VisualEmbedding.delete 后不再允许创建新实例，注意生命周期。
- 渲染顺序异常
  - 调整 InstancerProvider.instancer 的 bias 参数以控制绘制顺序。

章节来源
- [VisualizationManagerImpl.java:1-385](file://common/src/main/java/dev/engine_room/flywheel/impl/visualization/VisualizationManagerImpl.java#L1-L385)
- [VisualizerRegistryImpl.java:1-37](file://common/src/main/java/dev/engine_room/flywheel/impl/visualization/VisualizerRegistryImpl.java#L1-L37)
- [Storage.java:1-192](file://common/src/main/java/dev/engine_room/flywheel/impl/visualization/storage/Storage.java#L1-L192)

## 结论
Flywheel 的可视化管理 API 通过清晰的层次划分与模块化设计，提供了高性能、可扩展的可视化管线：
- VisualizationContext/VisualEmbedding 提供灵活的渲染上下文与组合能力。
- VisualizationManager/VisualManager 提供统一的可视对象管理与批量操作。
- VisualizerRegistry 提供类型化的扩展点，便于模组集成自定义可视化。
- Storage 抽象封装了可视对象的生命周期与计划编排，简化上层逻辑。

[本节为总结性内容，不直接分析具体文件]

## 附录：使用示例与最佳实践
- 初始化与获取管理器
  - 使用 VisualizationManager.getOrThrow(level) 获取管理器，或在 supportsVisualization 为真时使用 get。
  - 参考路径：[VisualizationManager.java:1-78](file://common/src/api/java/dev/engine_room/flywheel/api/visualization/VisualizationManager.java#L1-L78)、[VisualizationManagerImpl.java:1-385](file://common/src/main/java/dev/engine_room/flywheel/impl/visualization/VisualizationManagerImpl.java#L1-L385)
- 注册自定义可视化器
  - 在模组初始化阶段调用 VisualizerRegistry.setVisualizer(BlockEntityType, visualizer) 或 setVisualizer(EntityType, visualizer)。
  - 参考路径：[VisualizerRegistry.java:1-60](file://common/src/api/java/dev/engine_room/flywheel/api/visualization/VisualizerRegistry.java#L1-L60)、[VisualizerRegistryImpl.java:1-37](file://common/src/main/java/dev/engine_room/flywheel/impl/visualization/VisualizerRegistryImpl.java#L1-L37)
- 创建与更新可视对象
  - 通过 VisualizationManager.blockEntities()/entities()/effects() 获取 VisualManager，然后调用 queueAdd/queueUpdate/queueRemove。
  - 参考路径：[VisualizationManager.java:1-78](file://common/src/api/java/dev/engine_room/flywheel/api/visualization/VisualizationManager.java#L1-L78)、[VisualManager.java:1-20](file://common/src/api/java/dev/engine_room/flywheel/api/visualization/VisualManager.java#L1-L20)、[VisualManagerImpl.java:1-99](file://common/src/main/java/dev/engine_room/flywheel/impl/visualization/VisualManagerImpl.java#L1-L99)
- 渲染调度
  - 在合适时机调用 RenderDispatcher.onStartLevelRender/afterEntities/beforeCrumbling。
  - 参考路径：[VisualizationManager.java:1-78](file://common/src/api/java/dev/engine_room/flywheel/api/visualization/VisualizationManager.java#L1-L78)、[VisualizationManagerImpl.java:1-385](file://common/src/main/java/dev/engine_room/flywheel/impl/visualization/VisualizationManagerImpl.java#L1-L385)
- 使用上下文与嵌入
  - 在可视化器中使用 VisualizationContext.instancerProvider() 获取 InstancerProvider，必要时 createEmbedding 进行组合。
  - 参考路径：[VisualizationContext.java:1-40](file://common/src/api/java/dev/engine_room/flywheel/api/visualization/VisualizationContext.java#L1-L40)、[VisualEmbedding.java:1-36](file://common/src/api/java/dev/engine_room/flywheel/api/visualization/VisualEmbedding.java#L1-L36)、[InstancerProvider.java:1-49](file://common/src/api/java/dev/engine_room/flywheel/api/instance/InstancerProvider.java#L1-L49)

[本节为使用指导，不直接分析具体文件]