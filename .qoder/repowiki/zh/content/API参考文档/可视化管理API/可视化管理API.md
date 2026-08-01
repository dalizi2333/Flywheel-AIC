# 可视化管理API

<cite>
**本文引用的文件**   
- [VisualizationManager.java](file://common/src/api/java/dev/engine_room/flywheel/api/visualization/VisualizationManager.java)
- [VisualManager.java](file://common/src/api/java/dev/engine_room/flywheel/api/visualization/VisualManager.java)
- [VisualizerRegistry.java](file://common/src/api/java/dev/engine_room/flywheel/api/visualization/VisualizerRegistry.java)
- [BlockEntityVisualizer.java](file://common/src/api/java/dev/engine_room/flywheel/api/visualization/BlockEntityVisualizer.java)
- [EntityVisualizer.java](file://common/src/api/java/dev/engine_room/flywheel/api/visualization/EntityVisualizer.java)
- [VisualizationContext.java](file://common/src/api/java/dev/engine_room/flywheel/api/visualization/VisualizationContext.java)
- [Visual.java](file://common/src/api/java/dev/engine_room/flywheel/api/visual/Visual.java)
- [DynamicVisual.java](file://common/src/api/java/dev/engine_room/flywheel/api/visual/DynamicVisual.java)
- [TickableVisual.java](file://common/src/api/java/dev/engine_room/flywheel/api/visual/TickableVisual.java)
- [BlockEntityVisual.java](file://common/src/api/java/dev/engine_room/flywheel/api/visual/BlockEntityVisual.java)
- [VisualizationManagerImpl.java](file://common/src/main/java/dev/engine_room/flywheel/impl/visualization/VisualizationManagerImpl.java)
- [VisualManagerImpl.java](file://common/src/main/java/dev/engine_room/flywheel/impl/visualization/VisualManagerImpl.java)
- [VisualizerRegistryImpl.java](file://common/src/main/java/dev/engine_room/flywheel/impl/visualization/VisualizerRegistryImpl.java)
- [BlockEntityStorage.java](file://common/src/main/java/dev/engine_room/flywheel/impl/visualization/storage/BlockEntityStorage.java)
- [EntityStorage.java](file://common/src/main/java/dev/engine_room/flywheel/impl/visualization/storage/EntityStorage.java)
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
10. [附录：完整示例与最佳实践](#附录完整示例与最佳实践)

## 简介
本文件系统性梳理 Flywheel 的可视化管理 API，重点围绕 VisualizationManager 接口的可视对象注册、更新与渲染协调；详细说明 VisualManager 的管理接口与生命周期控制；解释 VisualizerRegistry 的可视化工具注册机制；记录 BlockEntityVisualizer 与 EntityVisualizer 的实现与使用方法。文档同时提供完整的代码示例路径与流程图，帮助开发者构建复杂可视化系统，涵盖自定义可视化工具开发、事件监听与性能优化策略。

## 项目结构
Flywheel 将可视化相关能力分为 API 层与实现层：
- API 层位于 common/src/api/java/.../visualization 与 visual 包，定义接口与上下文。
- 实现层位于 common/src/main/java/.../impl/visualization 与 storage 子包，负责调度、存储与渲染管线集成。

```mermaid
graph TB
subgraph "API层"
A["VisualizationManager"]
B["VisualManager<T>"]
C["VisualizerRegistry"]
D["BlockEntityVisualizer<T>"]
E["EntityVisualizer<T>"]
F["VisualizationContext"]
G["Visual / DynamicVisual / TickableVisual"]
end
subgraph "实现层"
H["VisualizationManagerImpl"]
I["VisualManagerImpl<T,S>"]
J["VisualizerRegistryImpl"]
K["BlockEntityStorage"]
L["EntityStorage"]
end
A --> H
B --> I
C --> J
D --> K
E --> L
F --> H
G --> I
```

图表来源
- [VisualizationManager.java:19-77](file://common/src/api/java/dev/engine_room/flywheel/api/visualization/VisualizationManager.java#L19-L77)
- [VisualManager.java:6-19](file://common/src/api/java/dev/engine_room/flywheel/api/visualization/VisualManager.java#L6-L19)
- [VisualizerRegistry.java:14-59](file://common/src/api/java/dev/engine_room/flywheel/api/visualization/VisualizerRegistry.java#L14-L59)
- [BlockEntityVisualizer.java:11-27](file://common/src/api/java/dev/engine_room/flywheel/api/visualization/BlockEntityVisualizer.java#L11-L27)
- [EntityVisualizer.java:11-27](file://common/src/api/java/dev/engine_room/flywheel/api/visualization/EntityVisualizer.java#L11-L27)
- [VisualizationContext.java:11-39](file://common/src/api/java/dev/engine_room/flywheel/api/visualization/VisualizationContext.java#L11-L39)
- [Visual.java:11-25](file://common/src/api/java/dev/engine_room/flywheel/api/visual/Visual.java#L11-L25)
- [DynamicVisual.java:17-43](file://common/src/api/java/dev/engine_room/flywheel/api/visual/DynamicVisual.java#L17-L43)
- [TickableVisual.java:13-33](file://common/src/api/java/dev/engine_room/flywheel/api/visual/TickableVisual.java#L13-L33)
- [VisualizationManagerImpl.java:59-240](file://common/src/main/java/dev/engine_room/flywheel/impl/visualization/VisualizationManagerImpl.java#L59-L240)
- [VisualManagerImpl.java:16-98](file://common/src/main/java/dev/engine_room/flywheel/impl/visualization/VisualManagerImpl.java#L16-L98)
- [VisualizerRegistryImpl.java:15-36](file://common/src/main/java/dev/engine_room/flywheel/impl/visualization/VisualizerRegistryImpl.java#L15-L36)
- [BlockEntityStorage.java:15-81](file://common/src/main/java/dev/engine_room/flywheel/impl/visualization/storage/BlockEntityStorage.java#L15-L81)
- [EntityStorage.java:9-33](file://common/src/main/java/dev/engine_room/flywheel/impl/visualization/storage/EntityStorage.java#L9-L33)

章节来源
- [VisualizationManager.java:19-77](file://common/src/api/java/dev/engine_room/flywheel/api/visualization/VisualizationManager.java#L19-L77)
- [VisualManager.java:6-19](file://common/src/api/java/dev/engine_room/flywheel/api/visualization/VisualManager.java#L6-L19)
- [VisualizerRegistry.java:14-59](file://common/src/api/java/dev/engine_room/flywheel/api/visualization/VisualizerRegistry.java#L14-L59)
- [VisualizationManagerImpl.java:59-240](file://common/src/main/java/dev/engine_room/flywheel/impl/visualization/VisualizationManagerImpl.java#L59-L240)
- [VisualManagerImpl.java:16-98](file://common/src/main/java/dev/engine_room/flywheel/impl/visualization/VisualManagerImpl.java#L16-L98)
- [VisualizerRegistryImpl.java:15-36](file://common/src/main/java/dev/engine_room/flywheel/impl/visualization/VisualizerRegistryImpl.java#L15-L36)
- [BlockEntityStorage.java:15-81](file://common/src/main/java/dev/engine_room/flywheel/impl/visualization/storage/BlockEntityStorage.java#L15-L81)
- [EntityStorage.java:9-33](file://common/src/main/java/dev/engine_room/flywheel/impl/visualization/storage/EntityStorage.java#L9-L33)

## 核心组件
- VisualizationManager：按层级获取可视化管理器，提供 blockEntities()/entities()/effects() 三类对象的 VisualManager，以及 RenderDispatcher 用于在渲染关键阶段触发准备与绘制。
- VisualManager<T>：对某类游戏对象进行增删改队列化操作（queueAdd/queueRemove/queueUpdate），并提供当前可视数量统计。
- VisualizerRegistry：为方块实体类型与实体类型设置或查询对应的可视化工具（BlockEntityVisualizer/EntityVisualizer）。
- BlockEntityVisualizer/EntityVisualizer：根据上下文与实例创建对应 Visual，并决定是否跳过原版渲染。
- VisualizationContext：为可视化工具提供 InstancerProvider、渲染原点与嵌入组合能力。
- Visual/DynamicVisual/TickableVisual：定义可视对象的生命周期回调与帧/刻计划。

章节来源
- [VisualizationManager.java:19-77](file://common/src/api/java/dev/engine_room/flywheel/api/visualization/VisualizationManager.java#L19-L77)
- [VisualManager.java:6-19](file://common/src/api/java/dev/engine_room/flywheel/api/visualization/VisualManager.java#L6-L19)
- [VisualizerRegistry.java:14-59](file://common/src/api/java/dev/engine_room/flywheel/api/visualization/VisualizerRegistry.java#L14-L59)
- [BlockEntityVisualizer.java:11-27](file://common/src/api/java/dev/engine_room/flywheel/api/visualization/BlockEntityVisualizer.java#L11-L27)
- [EntityVisualizer.java:11-27](file://common/src/api/java/dev/engine_room/flywheel/api/visualization/EntityVisualizer.java#L11-L27)
- [VisualizationContext.java:11-39](file://common/src/api/java/dev/engine_room/flywheel/api/visualization/VisualizationContext.java#L11-L39)
- [Visual.java:11-25](file://common/src/api/java/dev/engine_room/flywheel/api/visual/Visual.java#L11-L25)
- [DynamicVisual.java:17-43](file://common/src/api/java/dev/engine_room/flywheel/api/visual/DynamicVisual.java#L17-L43)
- [TickableVisual.java:13-33](file://common/src/api/java/dev/engine_room/flywheel/api/visual/TickableVisual.java#L13-L33)

## 架构总览
可视化系统以“管理器-存储-可视化工具”三层解耦：
- VisualizationManagerImpl 负责生命周期、线程同步、帧/刻计划编排与引擎调用。
- VisualManagerImpl 维护事务队列，驱动 Storage 执行 add/remove/update。
- Storage（如 BlockEntityStorage/EntityStorage）负责具体对象的可见性判断、可视化工具查找与 Visual 创建。
- VisualizerRegistryImpl 通过扩展点将可视化工具绑定到类型。

```mermaid
sequenceDiagram
participant Client as "客户端/模组"
participant VM as "VisualizationManagerImpl"
participant VMI as "VisualManagerImpl"
participant Store as "Storage(如BlockEntityStorage)"
participant Reg as "VisualizerRegistryImpl"
participant Eng as "Engine"
Client->>VM : renderDispatcher().onStartLevelRender(ctx)
VM->>VM : beginFrame(ctx)
VM->>VMI : framePlan.execute(ctx)
VMI->>Store : processQueue(ctx, partialTick)
Store->>Reg : getVisualizer(obj)
Reg-->>Store : visualizer
Store-->>VMI : createVisual(...)
VMI-->>VM : framePlan完成
VM->>Eng : render(ctx)
Client->>VM : renderDispatcher().beforeCrumbling(ctx, map)
VM->>VM : renderCrumbling(ctx, map)
```

图表来源
- [VisualizationManagerImpl.java:364-379](file://common/src/main/java/dev/engine_room/flywheel/impl/visualization/VisualizationManagerImpl.java#L364-L379)
- [VisualManagerImpl.java:70-78](file://common/src/main/java/dev/engine_room/flywheel/impl/visualization/VisualManagerImpl.java#L70-L78)
- [BlockEntityStorage.java:49-61](file://common/src/main/java/dev/engine_room/flywheel/impl/visualization/storage/BlockEntityStorage.java#L49-L61)
- [EntityStorage.java:11-18](file://common/src/main/java/dev/engine_room/flywheel/impl/visualization/storage/EntityStorage.java#L11-L18)
- [VisualizerRegistryImpl.java:17-32](file://common/src/main/java/dev/engine_room/flywheel/impl/visualization/VisualizerRegistryImpl.java#L17-L32)

## 详细组件分析

### VisualizationManager 与 VisualizationManagerImpl
- 职责：提供 Level 维度的可视化管理器；暴露 blockEntities()/entities()/effects() 三类 VisualManager；提供 RenderDispatcher 在渲染关键阶段触发准备与绘制；管理渲染原点与光更新传播。
- 生命周期：构造时初始化任务执行器、距离更新限制器与各类型管理器；LateInit 延迟初始化 Engine 与 Plan；tick()/beginFrame()/render() 协调线程同步与计划执行；delete() 清理资源。
- 渲染流程：onStartLevelRender -> beginFrame -> framePlan -> engine.render -> beforeCrumbling -> renderCrumbling。

```mermaid
classDiagram
class VisualizationManager {
+supportsVisualization(level) bool
+get(level) VisualizationManager
+getOrThrow(level) VisualizationManager
+renderOrigin() Vec3i
+blockEntities() VisualManager<BlockEntity>
+entities() VisualManager<Entity>
+effects() VisualManager<Effect>
+renderDispatcher() RenderDispatcher
}
class VisualizationManagerImpl {
-taskExecutor
-frameLimiter
-level
-lateInit
-blockEntities
-entities
-effects
+tick()
+beginFrame(ctx)
+render(ctx)
+renderCrumbling(ctx,map)
+onLightUpdate(sectionPos,layer)
+delete()
}
VisualizationManager <|.. VisualizationManagerImpl
```

图表来源
- [VisualizationManager.java:19-77](file://common/src/api/java/dev/engine_room/flywheel/api/visualization/VisualizationManager.java#L19-L77)
- [VisualizationManagerImpl.java:59-240](file://common/src/main/java/dev/engine_room/flywheel/impl/visualization/VisualizationManagerImpl.java#L59-L240)

章节来源
- [VisualizationManager.java:19-77](file://common/src/api/java/dev/engine_room/flywheel/api/visualization/VisualizationManager.java#L19-L77)
- [VisualizationManagerImpl.java:59-240](file://common/src/main/java/dev/engine_room/flywheel/impl/visualization/VisualizationManagerImpl.java#L59-L240)

### VisualManager 与 VisualManagerImpl
- 职责：对 T 类型的对象进行 queueAdd/queueRemove/queueUpdate；processQueue 消费事务并委托 Storage；framePlan/tickPlan 分别驱动帧与刻阶段的处理。
- 数据流：队列是并发安全的；processQueue 按 action 分发到 Storage.add/remove/update；lightUpdatedVisuals/shaderLightVisuals 支持光照更新传播。

```mermaid
flowchart TD
Start(["进入processQueue"]) --> Poll["从队列取出Transaction"]
Poll --> Check{"有事务?"}
Check --> |否| End(["结束"])
Check --> |是| Action{"action类型"}
Action --> |ADD| Add["storage.add(ctx,obj,partialTick)"]
Action --> |REMOVE| Remove["storage.remove(obj)"]
Action --> |UPDATE| Update["storage.update(obj,partialTick)"]
Add --> Poll
Remove --> Poll
Update --> Poll
```

图表来源
- [VisualManagerImpl.java:58-68](file://common/src/main/java/dev/engine_room/flywheel/impl/visualization/VisualManagerImpl.java#L58-L68)

章节来源
- [VisualManager.java:6-19](file://common/src/api/java/dev/engine_room/flywheel/api/visualization/VisualManager.java#L6-L19)
- [VisualManagerImpl.java:16-98](file://common/src/main/java/dev/engine_room/flywheel/impl/visualization/VisualManagerImpl.java#L16-L98)

### VisualizerRegistry 与 VisualizerRegistryImpl
- 职责：为 BlockEntityType/EntityType 设置或获取对应的可视化工具；内部通过扩展点访问类型上的可视化绑定。
- 使用方式：在模组初始化阶段为自定义类型注册 BlockEntityVisualizer/EntityVisualizer；运行时通过 Registry 查询。

```mermaid
classDiagram
class VisualizerRegistry {
+getVisualizer(BlockEntityType) BlockEntityVisualizer
+getVisualizer(EntityType) EntityVisualizer
+setVisualizer(BlockEntityType, visualizer) void
+setVisualizer(EntityType, visualizer) void
}
class VisualizerRegistryImpl {
+getVisualizer(type) ...
+setVisualizer(type, visualizer) ...
}
VisualizerRegistry <|.. VisualizerRegistryImpl
```

图表来源
- [VisualizerRegistry.java:14-59](file://common/src/api/java/dev/engine_room/flywheel/api/visualization/VisualizerRegistry.java#L14-L59)
- [VisualizerRegistryImpl.java:15-36](file://common/src/main/java/dev/engine_room/flywheel/impl/visualization/VisualizerRegistryImpl.java#L15-L36)

章节来源
- [VisualizerRegistry.java:14-59](file://common/src/api/java/dev/engine_room/flywheel/api/visualization/VisualizerRegistry.java#L14-L59)
- [VisualizerRegistryImpl.java:15-36](file://common/src/main/java/dev/engine_room/flywheel/impl/visualization/VisualizerRegistryImpl.java#L15-L36)

### BlockEntityVisualizer 与 BlockEntityStorage
- BlockEntityVisualizer：根据上下文与方块实体创建 BlockEntityVisual，并可跳过原版渲染。
- BlockEntityStorage：过滤无效方块实体（已移除/不可视/无区块等），维护位置到可视的映射，支持重建与失效清理。

```mermaid
classDiagram
class BlockEntityVisualizer~T extends BlockEntity~ {
+createVisual(ctx, obj, partialTick) BlockEntityVisual
+skipVanillaRender(obj) bool
}
class BlockEntityStorage {
+willAccept(obj) bool
+createRaw(ctx,obj,partialTick) BlockEntityVisual
+remove(obj) void
+recreateAll(ctx,partialTick) void
+invalidate() void
+visualAtPos(pos) BlockEntityVisual
}
BlockEntityStorage --> BlockEntityVisualizer : "查找并使用"
```

图表来源
- [BlockEntityVisualizer.java:11-27](file://common/src/api/java/dev/engine_room/flywheel/api/visualization/BlockEntityVisualizer.java#L11-L27)
- [BlockEntityStorage.java:15-81](file://common/src/main/java/dev/engine_room/flywheel/impl/visualization/storage/BlockEntityStorage.java#L15-L81)

章节来源
- [BlockEntityVisualizer.java:11-27](file://common/src/api/java/dev/engine_room/flywheel/api/visualization/BlockEntityVisualizer.java#L11-L27)
- [BlockEntityStorage.java:15-81](file://common/src/main/java/dev/engine_room/flywheel/impl/visualization/storage/BlockEntityStorage.java#L15-L81)

### EntityVisualizer 与 EntityStorage
- EntityVisualizer：根据上下文与实体创建 EntityVisual，并可跳过原版渲染。
- EntityStorage：过滤无效实体（死亡/不可视/无世界），通过可视化工具创建可视。

```mermaid
classDiagram
class EntityVisualizer~T extends Entity~ {
+createVisual(ctx, obj, partialTick) EntityVisual
+skipVanillaRender(obj) bool
}
class EntityStorage {
+willAccept(obj) bool
+createRaw(ctx,obj,partialTick) EntityVisual
}
EntityStorage --> EntityVisualizer : "查找并使用"
```

图表来源
- [EntityVisualizer.java:11-27](file://common/src/api/java/dev/engine_room/flywheel/api/visualization/EntityVisualizer.java#L11-L27)
- [EntityStorage.java:9-33](file://common/src/main/java/dev/engine_room/flywheel/impl/visualization/storage/EntityStorage.java#L9-L33)

章节来源
- [EntityVisualizer.java:11-27](file://common/src/api/java/dev/engine_room/flywheel/api/visualization/EntityVisualizer.java#L11-L27)
- [EntityStorage.java:9-33](file://common/src/main/java/dev/engine_room/flywheel/impl/visualization/storage/EntityStorage.java#L9-L33)

### 可视对象接口：Visual / DynamicVisual / TickableVisual / BlockEntityVisual
- Visual：基础接口，提供 update/delete。
- DynamicVisual：每帧回调 planFrame，适合 GPU 动画或需要每帧更新的场景。
- TickableVisual：每刻回调 planTick，适合 CPU 驱动的动画或状态更新。
- BlockEntityVisual：继承 Visual，额外支持收集破坏时的覆盖实例。

```mermaid
classDiagram
class Visual {
+update(partialTick) void
+delete() void
}
class DynamicVisual {
+planFrame() Plan~Context~
}
class TickableVisual {
+planTick() Plan~Context~
}
class BlockEntityVisual {
+collectCrumblingInstances(consumer) void
}
DynamicVisual --|> Visual
TickableVisual --|> Visual
BlockEntityVisual --|> Visual
```

图表来源
- [Visual.java:11-25](file://common/src/api/java/dev/engine_room/flywheel/api/visual/Visual.java#L11-L25)
- [DynamicVisual.java:17-43](file://common/src/api/java/dev/engine_room/flywheel/api/visual/DynamicVisual.java#L17-L43)
- [TickableVisual.java:13-33](file://common/src/api/java/dev/engine_room/flywheel/api/visual/TickableVisual.java#L13-L33)
- [BlockEntityVisual.java:21-31](file://common/src/api/java/dev/engine_room/flywheel/api/visual/BlockEntityVisual.java#L21-L31)

章节来源
- [Visual.java:11-25](file://common/src/api/java/dev/engine_room/flywheel/api/visual/Visual.java#L11-L25)
- [DynamicVisual.java:17-43](file://common/src/api/java/dev/engine_room/flywheel/api/visual/DynamicVisual.java#L17-L43)
- [TickableVisual.java:13-33](file://common/src/api/java/dev/engine_room/flywheel/api/visual/TickableVisual.java#L13-L33)
- [BlockEntityVisual.java:21-31](file://common/src/api/java/dev/engine_room/flywheel/api/visual/BlockEntityVisual.java#L21-L31)

## 依赖关系分析
- VisualizationManagerImpl 依赖 TaskExecutor、DistanceUpdateLimiter、Engine 与各类型 Storage。
- VisualManagerImpl 依赖 Storage 与 Transaction，提供线程安全的事务队列。
- Storage 依赖 VisualizationHelper 与类型扩展点进行可视化工具解析。
- VisualizerRegistryImpl 依赖 BlockEntityTypeExtension/EntityTypeExtension 存取可视化工具。

```mermaid
graph LR
VMImpl["VisualizationManagerImpl"] --> VMI["VisualManagerImpl"]
VMImpl --> Eng["Engine"]
VMImpl --> Lim["DistanceUpdateLimiter"]
VMI --> StoreBE["BlockEntityStorage"]
VMI --> StoreEnt["EntityStorage"]
StoreBE --> Helper["VisualizationHelper"]
StoreEnt --> Helper
RegImpl["VisualizerRegistryImpl"] --> ExtBE["BlockEntityTypeExtension"]
RegImpl --> ExtEnt["EntityTypeExtension"]
```

图表来源
- [VisualizationManagerImpl.java:59-240](file://common/src/main/java/dev/engine_room/flywheel/impl/visualization/VisualizationManagerImpl.java#L59-L240)
- [VisualManagerImpl.java:16-98](file://common/src/main/java/dev/engine_room/flywheel/impl/visualization/VisualManagerImpl.java#L16-L98)
- [BlockEntityStorage.java:15-81](file://common/src/main/java/dev/engine_room/flywheel/impl/visualization/storage/BlockEntityStorage.java#L15-L81)
- [EntityStorage.java:9-33](file://common/src/main/java/dev/engine_room/flywheel/impl/visualization/storage/EntityStorage.java#L9-L33)
- [VisualizerRegistryImpl.java:15-36](file://common/src/main/java/dev/engine_room/flywheel/impl/visualization/VisualizerRegistryImpl.java#L15-L36)

章节来源
- [VisualizationManagerImpl.java:59-240](file://common/src/main/java/dev/engine_room/flywheel/impl/visualization/VisualizationManagerImpl.java#L59-L240)
- [VisualManagerImpl.java:16-98](file://common/src/main/java/dev/engine_room/flywheel/impl/visualization/VisualManagerImpl.java#L16-L98)
- [BlockEntityStorage.java:15-81](file://common/src/main/java/dev/engine_room/flywheel/impl/visualization/storage/BlockEntityStorage.java#L15-L81)
- [EntityStorage.java:9-33](file://common/src/main/java/dev/engine_room/flywheel/impl/visualization/storage/EntityStorage.java#L9-L33)
- [VisualizerRegistryImpl.java:15-36](file://common/src/main/java/dev/engine_room/flywheel/impl/visualization/VisualizerRegistryImpl.java#L15-L36)

## 性能考量
- 距离更新限制：VisualizationManagerImpl 使用 DistanceUpdateLimiter（可配置为分带质数限制或非限制）减少频繁更新开销。
- 帧/刻计划分离：DynamicVisual 与 TickableVisual 的 planFrame/planTick 分离，避免竞争，便于并行化。
- 光更新批处理：各 Storage 聚合 GPU 光区块脏标记，批量通知 Engine 更新，降低调用次数。
- 渲染原点偏移：VisualizationContext.renderOrigin 防止远相机浮点精度问题，提升数值稳定性。
- 队列化变更：VisualManagerImpl 使用 ConcurrentLinkedQueue 缓冲变更，批量处理减少锁竞争。

[本节为通用性能建议，不直接分析具体文件]

## 故障排查指南
- 无法获取 VisualizationManager：检查 supportsVisualization(level) 条件（后端是否开启、是否客户端、是否为当前世界或实现了 VisualizationLevel）。
- 可视对象未渲染：确认 willAccept 返回 true（实体存活/方块实体有效/区块存在），并确保已正确注册可视化工具。
- 破坏动画缺失：确保 BlockEntityVisual 实现 collectCrumblingInstances 并返回有效 Instance。
- 光更新异常：检查 onLightUpdate 是否正确传播至各 Storage，并确认 shaderLightVisuals 的脏标记与 sections 集合。
- 资源泄漏：确保 Visual.delete() 被调用，并在 Manager delete() 中清理 Engine 与 Storage。

章节来源
- [VisualizationManagerImpl.java:166-211](file://common/src/main/java/dev/engine_room/flywheel/impl/visualization/VisualizationManagerImpl.java#L166-L211)
- [BlockEntityStorage.java:23-45](file://common/src/main/java/dev/engine_room/flywheel/impl/visualization/storage/BlockEntityStorage.java#L23-L45)
- [EntityStorage.java:20-32](file://common/src/main/java/dev/engine_room/flywheel/impl/visualization/storage/EntityStorage.java#L20-L32)
- [BlockEntityVisual.java:21-31](file://common/src/api/java/dev/engine_room/flywheel/api/visual/BlockEntityVisual.java#L21-L31)
- [VisualManagerImpl.java:80-93](file://common/src/main/java/dev/engine_room/flywheel/impl/visualization/VisualManagerImpl.java#L80-L93)

## 结论
Flywheel 的可视化管理 API 通过清晰的接口分层与实现解耦，提供了高性能、可扩展的可视化渲染框架。借助 VisualizationManager、VisualManager、VisualizerRegistry 与各类 Visualizer/Storage，开发者可以灵活地注册、更新与渲染方块实体与实体，并通过 DynamicVisual/TickableVisual 实现复杂的动画与状态管理。配合合理的性能策略与错误排查方法，能够构建稳定高效的可视化系统。

[本节为总结，不直接分析具体文件]

## 附录：完整示例与最佳实践
以下示例展示如何创建与管理一个完整的可视化系统，包括注册可视化工具、监听事件与优化策略。所有代码片段均给出路径引用，便于查阅实现细节。

- 注册可视化工具
  - 为自定义方块实体类型注册 BlockEntityVisualizer：[VisualizerRegistry.setVisualizer:46-48](file://common/src/api/java/dev/engine_room/flywheel/api/visualization/VisualizerRegistry.java#L46-L48)
  - 为自定义实体类型注册 EntityVisualizer：[VisualizerRegistry.setVisualizer:56-58](file://common/src/api/java/dev/engine_room/flywheel/api/visualization/VisualizerRegistry.java#L56-L58)

- 获取可视化管理器并接入渲染
  - 获取 VisualizationManager：[VisualizationManager.get/getOrThrow:24-31](file://common/src/api/java/dev/engine_room/flywheel/api/visualization/VisualizationManager.java#L24-L31)
  - 使用 RenderDispatcher 接入渲染阶段：[VisualizationManager.RenderDispatcher:48-76](file://common/src/api/java/dev/engine_room/flywheel/api/visualization/VisualizationManager.java#L48-L76)
  - 实际调用流程：[VisualizationManagerImpl.RenderDispatcherImpl:364-379](file://common/src/main/java/dev/engine_room/flywheel/impl/visualization/VisualizationManagerImpl.java#L364-L379)

- 管理可视对象生命周期
  - 入队添加/移除/更新：[VisualManager.queueAdd/queueRemove/queueUpdate:14-18](file://common/src/api/java/dev/engine_room/flywheel/api/visualization/VisualManager.java#L14-L18)
  - 帧/刻计划执行：[VisualManagerImpl.framePlan/tickPlan:70-78](file://common/src/main/java/dev/engine_room/flywheel/impl/visualization/VisualManagerImpl.java#L70-L78)

- 实现可视对象
  - 基础更新与释放：[Visual.update/delete:18-24](file://common/src/api/java/dev/engine_room/flywheel/api/visual/Visual.java#L18-L24)
  - 每帧更新：[DynamicVisual.planFrame:27-28](file://common/src/api/java/dev/engine_room/flywheel/api/visual/DynamicVisual.java#L27-L28)
  - 每刻更新：[TickableVisual.planTick:23-24](file://common/src/api/java/dev/engine_room/flywheel/api/visual/TickableVisual.java#L23-L24)
  - 破坏覆盖实例收集：[BlockEntityVisual.collectCrumblingInstances:29-30](file://common/src/api/java/dev/engine_room/flywheel/api/visual/BlockEntityVisual.java#L29-L30)

- 事件监听与光更新
  - 光更新传播：[VisualizationManagerImpl.onLightUpdate:324-330](file://common/src/main/java/dev/engine_room/flywheel/impl/visualization/VisualizationManagerImpl.java#L324-L330)
  - 存储层光更新处理：[VisualManagerImpl.onLightUpdate:80-83](file://common/src/main/java/dev/engine_room/flywheel/impl/visualization/VisualManagerImpl.java#L80-L83)

- 性能优化策略
  - 距离更新限制器选择：[VisualizationManagerImpl.createUpdateLimiter:156-163](file://common/src/main/java/dev/engine_room/flywheel/impl/visualization/VisualizationManagerImpl.java#L156-L163)
  - 渲染原点与视锥剔除：[VisualizationManagerImpl.LateInit.createVisualFrameContext:135-145](file://common/src/main/java/dev/engine_room/flywheel/impl/visualization/VisualizationManagerImpl.java#L135-L145)
  - 批量光区块更新：[VisualizationManagerImpl.beginFrame 中的光区块聚合:115-128](file://common/src/main/java/dev/engine_room/flywheel/impl/visualization/VisualizationManagerImpl.java#L115-L128)

章节来源
- [VisualizerRegistry.java:46-58](file://common/src/api/java/dev/engine_room/flywheel/api/visualization/VisualizerRegistry.java#L46-L58)
- [VisualizationManager.java:24-76](file://common/src/api/java/dev/engine_room/flywheel/api/visualization/VisualizationManager.java#L24-L76)
- [VisualizationManagerImpl.java:364-379](file://common/src/main/java/dev/engine_room/flywheel/impl/visualization/VisualizationManagerImpl.java#L364-L379)
- [VisualManager.java:14-18](file://common/src/api/java/dev/engine_room/flywheel/api/visualization/VisualManager.java#L14-L18)
- [VisualManagerImpl.java:70-78](file://common/src/main/java/dev/engine_room/flywheel/impl/visualization/VisualManagerImpl.java#L70-L78)
- [Visual.java:18-24](file://common/src/api/java/dev/engine_room/flywheel/api/visual/Visual.java#L18-L24)
- [DynamicVisual.java:27-28](file://common/src/api/java/dev/engine_room/flywheel/api/visual/DynamicVisual.java#L27-L28)
- [TickableVisual.java:23-24](file://common/src/api/java/dev/engine_room/flywheel/api/visual/TickableVisual.java#L23-L24)
- [BlockEntityVisual.java:29-30](file://common/src/api/java/dev/engine_room/flywheel/api/visual/BlockEntityVisual.java#L29-L30)
- [VisualizationManagerImpl.java:324-330](file://common/src/main/java/dev/engine_room/flywheel/impl/visualization/VisualizationManagerImpl.java#L324-L330)
- [VisualManagerImpl.java:80-83](file://common/src/main/java/dev/engine_room/flywheel/impl/visualization/VisualManagerImpl.java#L80-L83)
- [VisualizationManagerImpl.java:156-163](file://common/src/main/java/dev/engine_room/flywheel/impl/visualization/VisualizationManagerImpl.java#L156-L163)
- [VisualizationManagerImpl.java:135-145](file://common/src/main/java/dev/engine_room/flywheel/impl/visualization/VisualizationManagerImpl.java#L135-L145)
- [VisualizationManagerImpl.java:115-128](file://common/src/main/java/dev/engine_room/flywheel/impl/visualization/VisualizationManagerImpl.java#L115-L128)