# 基础Visual接口

<cite>
**本文引用的文件**   
- [Visual.java](file://common/src/api/java/dev/engine_room/flywheel/api/visual/Visual.java)
- [DynamicVisual.java](file://common/src/api/java/dev/engine_room/flywheel/api/visual/DynamicVisual.java)
- [TickableVisual.java](file://common/src/api/java/dev/engine_room/flywheel/api/visual/TickableVisual.java)
- [SectionTrackedVisual.java](file://common/src/api/java/dev/engine_room/flywheel/api/visual/SectionTrackedVisual.java)
- [LightUpdatedVisual.java](file://common/src/api/java/dev/engine_room/flywheel/api/visual/LightUpdatedVisual.java)
- [ShaderLightVisual.java](file://common/src/api/java/dev/engine_room/flywheel/api/visual/ShaderLightVisual.java)
- [BlockEntityVisual.java](file://common/src/api/java/dev/engine_room/flywheel/api/visual/BlockEntityVisual.java)
- [EntityVisual.java](file://common/src/api/java/dev/engine_room/flywheel/api/visual/EntityVisual.java)
- [EffectVisual.java](file://common/src/api/java/dev/engine_room/flywheel/api/visual/EffectVisual.java)
- [DistanceUpdateLimiter.java](file://common/src/api/java/dev/engine_room/flywheel/api/visual/DistanceUpdateLimiter.java)
- [AbstractVisual.java](file://common/src/lib/java/dev/engine_room/flywheel/lib/visual/AbstractVisual.java)
- [SimpleDynamicVisual.java](file://common/src/lib/java/dev/engine_room/flywheel/lib/visual/SimpleDynamicVisual.java)
- [SimpleTickableVisual.java](file://common/src/lib/java/dev/engine_room/flywheel/lib/visual/SimpleTickableVisual.java)
- [Storage.java](file://common/src/main/java/dev/engine_room/flywheel/impl/visualization/storage/Storage.java)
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
本文件围绕 Flywheel API 中的基础可视对象抽象 Visual 接口展开，系统阐述其职责、生命周期与资源管理策略，重点解释 update 方法与 delete 方法的核心语义，以及 partialTick 参数在帧级动画与精度控制中的作用。同时给出与其他可视对象接口的继承关系图、典型使用场景选择建议，并提供完整的实现示例路径与最佳实践，帮助读者快速构建稳定高效的可视化渲染对象。

## 项目结构
Flywheel 将可视对象抽象集中在 api/visual 包中，并通过 lib/visual 提供通用基类与简化接口，main 层负责存储与调度（Storage）等运行时基础设施。下图展示了与 Visual 相关的关键文件及其角色：

```mermaid
graph TB
subgraph "API: 可视对象接口"
V["Visual"]
DV["DynamicVisual"]
TV["TickableVisual"]
STV["SectionTrackedVisual"]
LU["LightUpdatedVisual"]
SLV["ShaderLightVisual"]
BEV["BlockEntityVisual"]
EV["EntityVisual"]
EFV["EffectVisual"]
DUL["DistanceUpdateLimiter"]
end
subgraph "Lib: 基类与简化接口"
AV["AbstractVisual"]
SDV["SimpleDynamicVisual"]
STV2["SimpleTickableVisual"]
end
subgraph "Main: 运行时存储与调度"
S["Storage"]
end
V --> DV
V --> TV
DV --> DUL
STV --> LU
STV --> SLV
BEV --> V
EV --> V
EFV --> V
AV --> V
SDV --> DV
STV2 --> TV
S --> V
S --> DV
S --> TV
S --> STV
S --> LU
S --> SLV
```

图表来源 
- [Visual.java:1-26](file://common/src/api/java/dev/engine_room/flywheel/api/visual/Visual.java#L1-L26)
- [DynamicVisual.java:1-44](file://common/src/api/java/dev/engine_room/flywheel/api/visual/DynamicVisual.java#L1-L44)
- [TickableVisual.java:1-34](file://common/src/api/java/dev/engine_room/flywheel/api/visual/TickableVisual.java#L1-L34)
- [SectionTrackedVisual.java:1-26](file://common/src/api/java/dev/engine_room/flywheel/api/visual/SectionTrackedVisual.java#L1-L26)
- [LightUpdatedVisual.java:1-23](file://common/src/api/java/dev/engine_room/flywheel/api/visual/LightUpdatedVisual.java#L1-L23)
- [ShaderLightVisual.java:1-15](file://common/src/api/java/dev/engine_room/flywheel/api/visual/ShaderLightVisual.java#L1-L15)
- [BlockEntityVisual.java:1-31](file://common/src/api/java/dev/engine_room/flywheel/api/visual/BlockEntityVisual.java#L1-L31)
- [EntityVisual.java:1-6](file://common/src/api/java/dev/engine_room/flywheel/api/visual/EntityVisual.java#L1-L6)
- [EffectVisual.java:1-4](file://common/src/api/java/dev/engine_room/flywheel/api/visual/EffectVisual.java#L1-L4)
- [DistanceUpdateLimiter.java:1-18](file://common/src/api/java/dev/engine_room/flywheel/api/visual/DistanceUpdateLimiter.java#L1-L18)
- [AbstractVisual.java:1-49](file://common/src/lib/java/dev/engine_room/flywheel/lib/visual/AbstractVisual.java#L1-L49)
- [SimpleDynamicVisual.java:1-26](file://common/src/lib/java/dev/engine_room/flywheel/lib/visual/SimpleDynamicVisual.java#L1-L26)
- [SimpleTickableVisual.java:1-27](file://common/src/lib/java/dev/engine_room/flywheel/lib/visual/SimpleTickableVisual.java#L1-L27)
- [Storage.java:68-178](file://common/src/main/java/dev/engine_room/flywheel/impl/visualization/storage/Storage.java#L68-L178)

章节来源
- [Visual.java:1-26](file://common/src/api/java/dev/engine_room/flywheel/api/visual/Visual.java#L1-L26)
- [Storage.java:68-178](file://common/src/main/java/dev/engine_room/flywheel/impl/visualization/storage/Storage.java#L68-L178)

## 核心组件
- Visual：所有可视对象的根接口，定义两个关键生命周期方法：
  - update(partialTick)：用于更新实例数据，适合实例变化不频繁且动画主要在 GPU 端处理的场景。
  - delete()：释放该可视对象持有的全部资源，确保无内存泄漏。
- DynamicVisual：每帧回调的扩展接口，通过 planFrame() 返回一个 Plan，允许并行执行；Context 提供 camera、frustum、partialTick、limiter 等上下文信息。
- TickableVisual：每 tick 回调的扩展接口，通过 planTick() 返回一个 Plan；与 DynamicVisual 的 Plan 不会并发执行。
- SectionTrackedVisual / LightUpdatedVisual / ShaderLightVisual：区块追踪与光照相关的扩展接口，支持按区块收集与光照更新回调。
- BlockEntityVisual / EntityVisual / EffectVisual：针对特定实体的标记型扩展接口，便于分类管理与注册。
- DistanceUpdateLimiter：基于距离的更新限流器，配合 DynamicVisual.Context.limiter() 使用，减少远端对象的更新频率。
- AbstractVisual：通用基类，封装了 delete() 的单次调用保护与 _delete() 抽象钩子，并暴露 instancerProvider()、renderOrigin() 等便捷方法。
- SimpleDynamicVisual / SimpleTickableVisual：简化版接口，以 beginFrame()/tick() 替代 Plan 构造，默认实现自动包装为 RunnablePlan。

章节来源
- [Visual.java:11-25](file://common/src/api/java/dev/engine_room/flywheel/api/visual/Visual.java#L11-L25)
- [DynamicVisual.java:17-43](file://common/src/api/java/dev/engine_room/flywheel/api/visual/DynamicVisual.java#L17-L43)
- [TickableVisual.java:13-33](file://common/src/api/java/dev/engine_room/flywheel/api/visual/TickableVisual.java#L13-L33)
- [SectionTrackedVisual.java:7-26](file://common/src/api/java/dev/engine_room/flywheel/api/visual/SectionTrackedVisual.java#L7-L26)
- [LightUpdatedVisual.java:10-22](file://common/src/api/java/dev/engine_room/flywheel/api/visual/LightUpdatedVisual.java#L10-L22)
- [ShaderLightVisual.java:12-14](file://common/src/api/java/dev/engine_room/flywheel/api/visual/ShaderLightVisual.java#L12-L14)
- [BlockEntityVisual.java:21-31](file://common/src/api/java/dev/engine_room/flywheel/api/visual/BlockEntityVisual.java#L21-L31)
- [EntityVisual.java:5-6](file://common/src/api/java/dev/engine_room/flywheel/api/visual/EntityVisual.java#L5-L6)
- [EffectVisual.java:3-4](file://common/src/api/java/dev/engine_room/flywheel/api/visual/EffectVisual.java#L3-L4)
- [DistanceUpdateLimiter.java:9-17](file://common/src/api/java/dev/engine_room/flywheel/api/visual/DistanceUpdateLimiter.java#L9-L17)
- [AbstractVisual.java:9-48](file://common/src/lib/java/dev/engine_room/flywheel/lib/visual/AbstractVisual.java#L9-L48)
- [SimpleDynamicVisual.java:9-26](file://common/src/lib/java/dev/engine_room/flywheel/lib/visual/SimpleDynamicVisual.java#L9-L26)
- [SimpleTickableVisual.java:9-27](file://common/src/lib/java/dev/engine_room/flywheel/lib/visual/SimpleTickableVisual.java#L9-L27)

## 架构总览
Visual 作为统一抽象，被 Storage 统一管理生命周期与调度。Storage 在创建时根据实现的类型（DynamicVisual、TickableVisual、SectionTrackedVisual 等）进行归类与计划绑定；在每帧或每 tick 时分别执行对应 Plan；当对象移除时，调用 delete() 完成资源释放。

```mermaid
sequenceDiagram
participant Client as "客户端/上层逻辑"
participant Storage as "Storage"
participant Visual as "Visual(或其子类)"
participant Dyn as "DynamicVisual"
participant Tick as "TickableVisual"
Client->>Storage : add(ctx, obj, partialTick)
Storage->>Storage : createRaw(ctx, obj, partialTick)
Storage-->>Client : Visual
Storage->>Storage : setup(visual, partialTick)
alt visual 是 DynamicVisual
Storage->>Dyn : planFrame()
Dyn-->>Storage : Plan<Context>
end
alt visual 是 TickableVisual
Storage->>Tick : planTick()
Tick-->>Storage : Plan<Context>
end
Client->>Storage : update(obj, partialTick)
Storage->>Visual : update(partialTick)
Client->>Storage : remove(obj)
Storage->>Visual : delete()
```

图表来源 
- [Storage.java:68-178](file://common/src/main/java/dev/engine_room/flywheel/impl/visualization/storage/Storage.java#L68-L178)
- [Visual.java:11-25](file://common/src/api/java/dev/engine_room/flywheel/api/visual/Visual.java#L11-L25)
- [DynamicVisual.java:17-43](file://common/src/api/java/dev/engine_room/flywheel/api/visual/DynamicVisual.java#L17-L43)
- [TickableVisual.java:13-33](file://common/src/api/java/dev/engine_room/flywheel/api/visual/TickableVisual.java#L13-L33)

## 详细组件分析

### Visual 接口详解
- update(float partialTick)
  - 作用：在每帧或需要更新时调用，适合“实例变化不频繁”的场景，复杂 CPU 驱动动画建议使用 DynamicVisual 或 TickableVisual。
  - partialTick：表示当前帧的时间进度（0.0~1.0），可用于插值计算，保证动画平滑与时间一致性。
- delete()
  - 作用：释放所有由该可视对象持有的资源（如缓冲区、纹理、句柄等）。必须幂等，避免重复释放导致崩溃。
  - 推荐模式：在基类中用布尔标志保护单次执行，子类仅实现 _delete() 钩子。

章节来源
- [Visual.java:11-25](file://common/src/api/java/dev/engine_room/flywheel/api/visual/Visual.java#L11-L25)
- [AbstractVisual.java:25-48](file://common/src/lib/java/dev/engine_room/flywheel/lib/visual/AbstractVisual.java#L25-L48)

### partialTick 的作用与精度控制机制
- 帧间插值：partialTick 用于在上一帧与当前帧之间进行线性插值，使动画连续平滑。
- 同步约束：DynamicVisual 的 planFrame 与 TickableVisual 的 planTick 不会并发执行，保证对共享状态访问的一致性。
- 距离限流：结合 DistanceUpdateLimiter.shouldUpdate(distanceSquared) 可限制远端对象的更新频率，降低开销。
- 上下文获取：DynamicVisual.Context.partialTick() 提供帧级 partialTick，LightUpdatedVisual.updateLight(partialTick) 也接收该参数。

章节来源
- [DynamicVisual.java:33-42](file://common/src/api/java/dev/engine_room/flywheel/api/visual/DynamicVisual.java#L33-L42)
- [LightUpdatedVisual.java:10-22](file://common/src/api/java/dev/engine_room/flywheel/api/visual/LightUpdatedVisual.java#L10-L22)
- [DistanceUpdateLimiter.java:9-17](file://common/src/api/java/dev/engine_room/flywheel/api/visual/DistanceUpdateLimiter.java#L9-L17)

### 资源释放与内存管理最佳实践
- 幂等释放：delete() 必须保证多次调用安全，推荐使用布尔标志位防止重复释放。
- 集中清理：在 _delete() 中统一释放所有资源（如 Instancer、Instance、Buffer、Texture 等）。
- 生命周期对齐：Storage.remove(obj) 会调用 visual.delete()，确保对象从世界移除时及时释放资源。
- 线程安全：若跨线程持有引用，需在 delete() 前后加锁或使用原子操作。

章节来源
- [AbstractVisual.java:39-48](file://common/src/lib/java/dev/engine_room/flywheel/lib/visual/AbstractVisual.java#L39-L48)
- [Storage.java:81-110](file://common/src/main/java/dev/engine_room/flywheel/impl/visualization/storage/Storage.java#L81-L110)

### 完整实现示例与资源清理模式
- 简单静态渲染（仅实现 Visual）
  - 适用：实例几乎不变，动画由着色器属性参数化驱动。
  - 关键点：update() 中做轻量更新；delete() 中释放资源。
  - 参考路径：[Visual.java:11-25](file://common/src/api/java/dev/engine_room/flywheel/api/visual/Visual.java#L11-L25)
- 动态更新（实现 DynamicVisual）
  - 适用：每帧需要更新实例或复杂 CPU 动画。
  - 关键点：planFrame() 返回 Plan；利用 Context.camera/frustum/partialTick/limiter。
  - 参考路径：[DynamicVisual.java:17-43](file://common/src/api/java/dev/engine_room/flywheel/api/visual/DynamicVisual.java#L17-L43)
- Tick 驱动（实现 TickableVisual）
  - 适用：逻辑更新与渲染分离，每 tick 做一次批量更新。
  - 关键点：planTick() 返回 Plan；与 planFrame 不并发。
  - 参考路径：[TickableVisual.java:13-33](file://common/src/api/java/dev/engine_room/flywheel/api/visual/TickableVisual.java#L13-L33)
- 简化接口（SimpleDynamicVisual / SimpleTickableVisual）
  - 适用：快速实现 beginFrame()/tick()，默认包装为 RunnablePlan。
  - 参考路径：[SimpleDynamicVisual.java:9-26](file://common/src/lib/java/dev/engine_room/flywheel/lib/visual/SimpleDynamicVisual.java#L9-L26), [SimpleTickableVisual.java:9-27](file://common/src/lib/java/dev/engine_room/flywheel/lib/visual/SimpleTickableVisual.java#L9-L27)
- 资源清理模式（AbstractVisual）
  - 适用：统一 delete() 行为，子类仅实现 _delete()。
  - 参考路径：[AbstractVisual.java:25-48](file://common/src/lib/java/dev/engine_room/flywheel/lib/visual/AbstractVisual.java#L25-L48)

```mermaid
flowchart TD
Start(["开始"]) --> Create["创建 Visual 实例<br/>传入 VisualizationContext 与 partialTick"]
Create --> UpdateLoop{"是否需要更新?"}
UpdateLoop --> |否| Render["直接渲染着色器驱动"]
UpdateLoop --> |是| Choose{"选择更新方式"}
Choose --> |GPU/轻量| VisualUpdate["Visual.update(partialTick)"]
Choose --> |CPU/复杂| DynamicPlan["DynamicVisual.planFrame() -> Plan"]
Choose --> |Tick驱动| TickPlan["TickableVisual.planTick() -> Plan"]
DynamicPlan --> ExecutePlan["执行 Plan帧级"]
TickPlan --> ExecuteTick["执行 Plantick级"]
ExecutePlan --> Render
ExecuteTick --> Render
Render --> Remove{"对象是否移除?"}
Remove --> |否| UpdateLoop
Remove --> |是| Delete["Visual.delete() 释放资源"]
Delete --> End(["结束"])
```

图表来源 
- [Visual.java:11-25](file://common/src/api/java/dev/engine_room/flywheel/api/visual/Visual.java#L11-L25)
- [DynamicVisual.java:17-43](file://common/src/api/java/dev/engine_room/flywheel/api/visual/DynamicVisual.java#L17-L43)
- [TickableVisual.java:13-33](file://common/src/api/java/dev/engine_room/flywheel/api/visual/TickableVisual.java#L13-L33)
- [AbstractVisual.java:39-48](file://common/src/lib/java/dev/engine_room/flywheel/lib/visual/AbstractVisual.java#L39-L48)

### 与其他可视对象接口的继承关系与使用场景
- 实体/方块/特效专用接口（EntityVisual、BlockEntityVisual、EffectVisual）
  - 用途：标记型扩展，便于注册与分类管理。
  - 参考路径：[EntityVisual.java:5-6](file://common/src/api/java/dev/engine_room/flywheel/api/visual/EntityVisual.java#L5-L6), [BlockEntityVisual.java:21-31](file://common/src/api/java/dev/engine_room/flywheel/api/visual/BlockEntityVisual.java#L21-L31), [EffectVisual.java:3-4](file://common/src/api/java/dev/engine_room/flywheel/api/visual/EffectVisual.java#L3-L4)
- 区块追踪与光照（SectionTrackedVisual、LightUpdatedVisual、ShaderLightVisual）
  - 用途：按区块收集与响应光照更新；ShaderLightVisual 可将区块光照数据提供给着色器查询。
  - 参考路径：[SectionTrackedVisual.java:7-26](file://common/src/api/java/dev/engine_room/flywheel/api/visual/SectionTrackedVisual.java#L7-L26), [LightUpdatedVisual.java:10-22](file://common/src/api/java/dev/engine_room/flywheel/api/visual/LightUpdatedVisual.java#L10-L22), [ShaderLightVisual.java:12-14](file://common/src/api/java/dev/engine_room/flywheel/api/visual/ShaderLightVisual.java#L12-L14)
- 距离限流（DistanceUpdateLimiter）
  - 用途：根据相机距离决定是否更新，优化远距离对象性能。
  - 参考路径：[DistanceUpdateLimiter.java:9-17](file://common/src/api/java/dev/engine_room/flywheel/api/visual/DistanceUpdateLimiter.java#L9-L17)

```mermaid
classDiagram
class Visual {
+update(partialTick) void
+delete() void
}
class DynamicVisual {
+planFrame() Plan~Context~
<<interface>>
}
class TickableVisual {
+planTick() Plan~Context~
<<interface>>
}
class SectionTrackedVisual {
+setSectionCollector(collector) void
<<sealed interface>>
}
class LightUpdatedVisual {
+updateLight(partialTick) void
<<non-sealed interface>>
}
class ShaderLightVisual {
<<non-sealed interface>>
}
class BlockEntityVisual {
+collectCrumblingInstances(consumer) void
<<interface>>
}
class EntityVisual {
<<interface>>
}
class EffectVisual {
<<interface>>
}
class DistanceUpdateLimiter {
+shouldUpdate(distanceSquared) boolean
<<non-extendable>>
}
class AbstractVisual {
-deleted boolean
+update(partialTick) void
+delete() void
#_delete() void
}
class SimpleDynamicVisual {
+beginFrame(ctx) void
}
class SimpleTickableVisual {
+tick(context) void
}
Visual <|-- DynamicVisual
Visual <|-- TickableVisual
Visual <|-- BlockEntityVisual
Visual <|-- EntityVisual
Visual <|-- EffectVisual
SectionTrackedVisual <|-- LightUpdatedVisual
SectionTrackedVisual <|-- ShaderLightVisual
DynamicVisual <|-- SimpleDynamicVisual
TickableVisual <|-- SimpleTickableVisual
Visual <|.. AbstractVisual
```

图表来源 
- [Visual.java:11-25](file://common/src/api/java/dev/engine_room/flywheel/api/visual/Visual.java#L11-L25)
- [DynamicVisual.java:17-43](file://common/src/api/java/dev/engine_room/flywheel/api/visual/DynamicVisual.java#L17-L43)
- [TickableVisual.java:13-33](file://common/src/api/java/dev/engine_room/flywheel/api/visual/TickableVisual.java#L13-L33)
- [SectionTrackedVisual.java:7-26](file://common/src/api/java/dev/engine_room/flywheel/api/visual/SectionTrackedVisual.java#L7-L26)
- [LightUpdatedVisual.java:10-22](file://common/src/api/java/dev/engine_room/flywheel/api/visual/LightUpdatedVisual.java#L10-L22)
- [ShaderLightVisual.java:12-14](file://common/src/api/java/dev/engine_room/flywheel/api/visual/ShaderLightVisual.java#L12-L14)
- [BlockEntityVisual.java:21-31](file://common/src/api/java/dev/engine_room/flywheel/api/visual/BlockEntityVisual.java#L21-L31)
- [EntityVisual.java:5-6](file://common/src/api/java/dev/engine_room/flywheel/api/visual/EntityVisual.java#L5-L6)
- [EffectVisual.java:3-4](file://common/src/api/java/dev/engine_room/flywheel/api/visual/EffectVisual.java#L3-L4)
- [DistanceUpdateLimiter.java:9-17](file://common/src/api/java/dev/engine_room/flywheel/api/visual/DistanceUpdateLimiter.java#L9-L17)
- [AbstractVisual.java:9-48](file://common/src/lib/java/dev/engine_room/flywheel/lib/visual/AbstractVisual.java#L9-L48)
- [SimpleDynamicVisual.java:9-26](file://common/src/lib/java/dev/engine_room/flywheel/lib/visual/SimpleDynamicVisual.java#L9-L26)
- [SimpleTickableVisual.java:9-27](file://common/src/lib/java/dev/engine_room/flywheel/lib/visual/SimpleTickableVisual.java#L9-L27)

## 依赖关系分析
- Storage 对 Visual 及其扩展类型的依赖：
  - 创建阶段：createRaw -> setup，依据类型注册到不同集合（dynamic/tickable/light/shader-light）。
  - 更新阶段：update -> visual.update(partialTick)。
  - 移除阶段：remove -> visual.delete()。
- 并发与顺序：
  - planFrame 与 planTick 不会并发执行，避免竞争条件。
  - LightUpdatedVisual.updateLight 可与 planFrame 并行，但需自行保证外部状态同步。

```mermaid
graph LR
Storage["Storage"] --> |"add/createRaw/setup"| Visual["Visual"]
Storage --> |"update"| Visual
Storage --> |"remove/delete"| Visual
Visual --> |"可选实现"| DynamicVisual
Visual --> |"可选实现"| TickableVisual
Visual --> |"可选实现"| SectionTrackedVisual
SectionTrackedVisual --> LightUpdatedVisual
SectionTrackedVisual --> ShaderLightVisual
```

图表来源 
- [Storage.java:68-178](file://common/src/main/java/dev/engine_room/flywheel/impl/visualization/storage/Storage.java#L68-L178)
- [Visual.java:11-25](file://common/src/api/java/dev/engine_room/flywheel/api/visual/Visual.java#L11-L25)
- [DynamicVisual.java:17-43](file://common/src/api/java/dev/engine_room/flywheel/api/visual/DynamicVisual.java#L17-L43)
- [TickableVisual.java:13-33](file://common/src/api/java/dev/engine_room/flywheel/api/visual/TickableVisual.java#L13-L33)
- [SectionTrackedVisual.java:7-26](file://common/src/api/java/dev/engine_room/flywheel/api/visual/SectionTrackedVisual.java#L7-L26)
- [LightUpdatedVisual.java:10-22](file://common/src/api/java/dev/engine_room/flywheel/api/visual/LightUpdatedVisual.java#L10-L22)
- [ShaderLightVisual.java:12-14](file://common/src/api/java/dev/engine_room/flywheel/api/visual/ShaderLightVisual.java#L12-L14)

章节来源
- [Storage.java:68-178](file://common/src/main/java/dev/engine_room/flywheel/impl/visualization/storage/Storage.java#L68-L178)

## 性能考量
- 优先使用着色器驱动的动画：Visual.update 适合实例变化少的场景，减少 CPU 开销。
- 合理使用 DynamicVisual/TickableVisual：复杂 CPU 动画或批量更新放在 Plan 中执行，可利用并行性。
- 距离限流：通过 DistanceUpdateLimiter 限制远端对象更新，显著降低无用计算。
- 资源复用：尽量复用 Instancer/Instance，避免频繁分配与销毁。
- 避免跨线程共享可变状态：如需共享，务必加锁或采用不可变数据结构。

## 故障排查指南
- 重复释放导致的崩溃
  - 现象：多次调用 delete() 后出现异常。
  - 解决：确保 delete() 幂等，参考 AbstractVisual 的 deleted 标志保护。
- 动画卡顿或不连贯
  - 现象：动画跳跃或帧率波动大。
  - 解决：检查 partialTick 是否正确用于插值；确认未阻塞主循环；合理拆分 Plan。
- 光照不正确
  - 现象：光照突变或延迟。
  - 解决：确认实现了 LightUpdatedVisual 或 ShaderLightVisual，并在 setSectionCollector 中正确设置区块集合。
- 内存泄漏
  - 现象：长时间运行后内存持续增长。
  - 解决：检查 delete() 是否释放所有资源；确保 Storage.remove(obj) 被正确调用。

章节来源
- [AbstractVisual.java:39-48](file://common/src/lib/java/dev/engine_room/flywheel/lib/visual/AbstractVisual.java#L39-L48)
- [Storage.java:81-110](file://common/src/main/java/dev/engine_room/flywheel/impl/visualization/storage/Storage.java#L81-L110)

## 结论
Visual 接口为 Flywheel 可视对象提供了统一而简洁的生命周期抽象。通过 update 与 delete 两个核心方法，配合 DynamicVisual/TickableVisual 的 Plan 模型与 DistanceUpdateLimiter 的距离限流，开发者可以高效地构建高性能、易维护的可视化渲染对象。遵循资源释放的最佳实践与并发约束，能够显著提升稳定性与性能。

## 附录
- 常见实现路径参考
  - 简单静态渲染：[Visual.java:11-25](file://common/src/api/java/dev/engine_room/flywheel/api/visual/Visual.java#L11-L25)
  - 动态更新：[DynamicVisual.java:17-43](file://common/src/api/java/dev/engine_room/flywheel/api/visual/DynamicVisual.java#L17-L43)
  - Tick 驱动：[TickableVisual.java:13-33](file://common/src/api/java/dev/engine_room/flywheel/api/visual/TickableVisual.java#L13-L33)
  - 简化接口：[SimpleDynamicVisual.java:9-26](file://common/src/lib/java/dev/engine_room/flywheel/lib/visual/SimpleDynamicVisual.java#L9-L26), [SimpleTickableVisual.java:9-27](file://common/src/lib/java/dev/engine_room/flywheel/lib/visual/SimpleTickableVisual.java#L9-L27)
  - 资源清理基类：[AbstractVisual.java:25-48](file://common/src/lib/java/dev/engine_room/flywheel/lib/visual/AbstractVisual.java#L25-L48)
  - 运行时调度：[Storage.java:68-178](file://common/src/main/java/dev/engine_room/flywheel/impl/visualization/storage/Storage.java#L68-L178)