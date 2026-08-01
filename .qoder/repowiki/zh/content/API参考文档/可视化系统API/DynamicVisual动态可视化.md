# DynamicVisual动态可视化

<cite>
**本文引用的文件**   
- [DynamicVisual.java](file://common/src/api/java/dev/engine_room/flywheel/api/visual/DynamicVisual.java)
- [Visual.java](file://common/src/api/java/dev/engine_room/flywheel/api/visual/Visual.java)
- [TickableVisual.java](file://common/src/api/java/dev/engine_room/flywheel/api/visual/TickableVisual.java)
- [DistanceUpdateLimiter.java](file://common/src/api/java/dev/engine_room/flywheel/api/visual/DistanceUpdateLimiter.java)
- [DynamicVisualContextImpl.java](file://common/src/main/java/dev/engine_room/flywheel/impl/visual/DynamicVisualContextImpl.java)
- [VisualizationManagerImpl.java](file://common/src/main/java/dev/engine_room/flywheel/impl/visualization/VisualizationManagerImpl.java)
- [Plan.java](file://common/src/api/java/dev/engine_room/flywheel/api/task/Plan.java)
- [Instance.java](file://common/src/api/java/dev/engine_room/flywheel/api/instance/Instance.java)
- [Instancer.java](file://common/src/api/java/dev/engine_room/flywheel/api/instance/Instancer.java)
- [Storage.java](file://common/src/main/java/dev/engine_room/flywheel/impl/visualization/storage/Storage.java)
- [BandedPrimeLimiter.java](file://common/src/main/java/dev/engine_room/flywheel/impl/visual/BandedPrimeLimiter.java)
- [NonLimiter.java](file://common/src/main/java/dev/engine_room/flywheel/impl/visual/NonLimiter.java)
- [SimpleDynamicVisual.java](file://common/src/lib/java/dev/engine_room/flywheel/lib/visual/SimpleDynamicVisual.java)
- [SimpleTickableVisual.java](file://common/src/lib/java/dev/engine_room/flywheel/lib/visual/SimpleTickableVisual.java)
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
10. [附录：实现示例与最佳实践](#附录实现示例与最佳实践)

## 简介
本文件面向需要在每帧进行频繁数据变更的可视化场景，系统性阐述 DynamicVisual 动态可视化的设计目的、使用方式与性能优化策略。DynamicVisual 为 Visual 提供“每帧回调”的能力，通过 Plan 机制将更新逻辑解耦并支持并行执行，适用于复杂或 CPU 驱动的动画与高频状态同步。文档同时对比 Visual 基类与其他类型（如 TickableVisual），解释何时选择 DynamicVisual，并给出增量/批量更新模式、数据缓存、变更检测、内存管理与避免频繁 GC 的实践建议。

## 项目结构
围绕 DynamicVisual 的关键代码分布在 API 层、实现层与库辅助层：
- API 层定义接口契约：DynamicVisual、Visual、TickableVisual、DistanceUpdateLimiter、Plan、Instance、Instancer
- 实现层负责调度与上下文构造：VisualizationManagerImpl、DynamicVisualContextImpl、距离限制器实现
- 库辅助层提供简化实现：SimpleDynamicVisual、SimpleTickableVisual

```mermaid
graph TB
subgraph "API 层"
A["Visual"]
B["DynamicVisual"]
C["TickableVisual"]
D["DistanceUpdateLimiter"]
E["Plan<C>"]
F["Instance"]
G["Instancer<I>"]
end
subgraph "实现层"
H["VisualizationManagerImpl"]
I["DynamicVisualContextImpl"]
J["BandedPrimeLimiter"]
K["NonLimiter"]
end
subgraph "库辅助层"
L["SimpleDynamicVisual"]
M["SimpleTickableVisual"]
end
A --> B
A --> C
B --> E
C --> E
B --> D
H --> B
H --> C
H --> E
H --> I
H --> J
H --> K
L --> B
M --> C
F --> G
```

图表来源
- [DynamicVisual.java:1-44](file://common/src/api/java/dev/engine_room/flywheel/api/visual/DynamicVisual.java#L1-L44)
- [Visual.java:1-26](file://common/src/api/java/dev/engine_room/flywheel/api/visual/Visual.java#L1-L26)
- [TickableVisual.java:1-34](file://common/src/api/java/dev/engine_room/flywheel/api/visual/TickableVisual.java#L1-L34)
- [DistanceUpdateLimiter.java:1-18](file://common/src/api/java/dev/engine_room/flywheel/api/visual/DistanceUpdateLimiter.java#L1-L18)
- [Plan.java:1-42](file://common/src/api/java/dev/engine_room/flywheel/api/task/Plan.java#L1-L42)
- [Instance.java:1-20](file://common/src/api/java/dev/engine_room/flywheel/api/instance/Instance.java#L1-L20)
- [Instancer.java:1-58](file://common/src/api/java/dev/engine_room/flywheel/api/instance/Instancer.java#L1-L58)
- [VisualizationManagerImpl.java:1-385](file://common/src/main/java/dev/engine_room/flywheel/impl/visualization/VisualizationManagerImpl.java#L1-L385)
- [DynamicVisualContextImpl.java:1-12](file://common/src/main/java/dev/engine_room/flywheel/impl/visual/DynamicVisualContextImpl.java#L1-L12)
- [BandedPrimeLimiter.java:1-29](file://common/src/main/java/dev/engine_room/flywheel/impl/visual/BandedPrimeLimiter.java#L1-L29)
- [NonLimiter.java:1-13](file://common/src/main/java/dev/engine_room/flywheel/impl/visual/NonLimiter.java#L1-L13)
- [SimpleDynamicVisual.java:1-26](file://common/src/lib/java/dev/engine_room/flywheel/lib/visual/SimpleDynamicVisual.java#L1-L26)
- [SimpleTickableVisual.java:1-27](file://common/src/lib/java/dev/engine_room/flywheel/lib/visual/SimpleTickableVisual.java#L1-L27)

章节来源
- [VisualizationManagerImpl.java:1-385](file://common/src/main/java/dev/engine_room/flywheel/impl/visualization/VisualizationManagerImpl.java#L1-L385)

## 核心组件
- Visual：基础可视化接口，提供 update/delete 生命周期方法，适合实例变化不频繁且以 GPU 为主的动画。
- DynamicVisual：在 Visual 基础上增加 planFrame()，用于每帧开始时的动态更新；返回 Plan<Context>，由框架调度执行，支持并行化。
- TickableVisual：在 tick 结束时触发 planTick()，适合与游戏逻辑同步的周期性更新。
- DistanceUpdateLimiter：基于对象到相机距离的更新限流器，减少远距离对象的无谓更新。
- Plan：任务计划抽象，支持顺序组合 then、并行组合 and，以及异步执行 execute。
- Instance/Instancer：实例与实例工厂，Instance 支持 setChanged/delete/setVisible 等标记，Instancer 负责创建与复用实例。

章节来源
- [Visual.java:1-26](file://common/src/api/java/dev/engine_room/flywheel/api/visual/Visual.java#L1-L26)
- [DynamicVisual.java:1-44](file://common/src/api/java/dev/engine_room/flywheel/api/visual/DynamicVisual.java#L1-L44)
- [TickableVisual.java:1-34](file://common/src/api/java/dev/engine_room/flywheel/api/visual/TickableVisual.java#L1-L34)
- [DistanceUpdateLimiter.java:1-18](file://common/src/api/java/dev/engine_room/flywheel/api/visual/DistanceUpdateLimiter.java#L1-L18)
- [Plan.java:1-42](file://common/src/api/java/dev/engine_room/flywheel/api/task/Plan.java#L1-L42)
- [Instance.java:1-20](file://common/src/api/java/dev/engine_room/flywheel/api/instance/Instance.java#L1-L20)
- [Instancer.java:1-58](file://common/src/api/java/dev/engine_room/flywheel/api/instance/Instancer.java#L1-L58)

## 架构总览
DynamicVisual 的调用链由 VisualizationManagerImpl 驱动：
- beginFrame 中构建 DynamicVisual.Context（包含相机、视锥、partialTick、距离限制器）
- 根据渲染原点是否变化决定重建或更新流程
- 通过 MapContextPlan 将 Context 映射到各存储的 framePlan，最终生成引擎帧计划
- tick 阶段执行 TickableVisual 的 tickPlan，确保与 frame 互斥执行

```mermaid
sequenceDiagram
participant MC as "主循环"
participant VM as "VisualizationManagerImpl"
participant PL as "Plan 组合"
participant DV as "DynamicVisual"
participant DL as "DistanceUpdateLimiter"
participant INST as "Instancer/Instance"
MC->>VM : beginFrame(RenderContext)
VM->>VM : createVisualFrameContext()
VM->>PL : 执行 framePlan(含 map 上下文)
PL->>DV : planFrame() 返回 Plan<Context>
DV-->>PL : Plan<Context>
PL->>DV : Plan.execute(context)
DV->>DL : shouldUpdate(distanceSquared)?
alt 需要更新
DV->>INST : 获取/创建实例并修改
DV->>INST : instance.setChanged()
else 跳过更新
DV-->>PL : 直接完成
end
PL-->>VM : 完成帧计划
VM->>MC : 进入渲染阶段
```

图表来源
- [VisualizationManagerImpl.java:115-146](file://common/src/main/java/dev/engine_room/flywheel/impl/visualization/VisualizationManagerImpl.java#L115-L146)
- [DynamicVisual.java:17-43](file://common/src/api/java/dev/engine_room/flywheel/api/visual/DynamicVisual.java#L17-L43)
- [DistanceUpdateLimiter.java:9-17](file://common/src/api/java/dev/engine_room/flywheel/api/visual/DistanceUpdateLimiter.java#L9-L17)
- [Instance.java:8-18](file://common/src/api/java/dev/engine_room/flywheel/api/instance/Instance.java#L8-L18)

章节来源
- [VisualizationManagerImpl.java:245-277](file://common/src/main/java/dev/engine_room/flywheel/impl/visualization/VisualizationManagerImpl.java#L245-L277)

## 详细组件分析

### DynamicVisual 接口与上下文
- planFrame() 每帧调用，返回 Plan<Context>，允许框架并行化执行；与 TickableVisual.planTick() 互斥执行。
- Context 提供 camera、frustum、partialTick、limiter，便于裁剪与距离限流。
- 推荐在 planFrame 内安全地创建/获取 Instancer/Instance，并进行增量更新。

```mermaid
classDiagram
class Visual {
+update(partialTick) void
+delete() void
}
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
+shouldUpdate(distanceSquared) boolean
}
class DynamicVisualContextImpl {
+camera
+frustum
+partialTick
+limiter
}
DynamicVisual --|> Visual
DynamicVisual --> Context : "planFrame 参数"
Context --> DistanceUpdateLimiter : "使用"
DynamicVisualContextImpl ..|> Context
```

图表来源
- [DynamicVisual.java:17-43](file://common/src/api/java/dev/engine_room/flywheel/api/visual/DynamicVisual.java#L17-L43)
- [DistanceUpdateLimiter.java:9-17](file://common/src/api/java/dev/engine_room/flywheel/api/visual/DistanceUpdateLimiter.java#L9-L17)
- [DynamicVisualContextImpl.java:9-11](file://common/src/main/java/dev/engine_room/flywheel/impl/visual/DynamicVisualContextImpl.java#L9-L11)

章节来源
- [DynamicVisual.java:17-43](file://common/src/api/java/dev/engine_room/flywheel/api/visual/DynamicVisual.java#L17-L43)
- [DynamicVisualContextImpl.java:1-12](file://common/src/main/java/dev/engine_room/flywheel/impl/visual/DynamicVisualContextImpl.java#L1-L12)

### SimpleDynamicVisual 简化实现
- 提供 beginFrame(Context) 钩子，默认 planFrame() 包装为 RunnablePlan，降低实现复杂度。
- 与 SimpleTickableVisual.tick() 互斥执行，保证线程安全。

```mermaid
classDiagram
class SimpleDynamicVisual {
+beginFrame(ctx) void
+planFrame() Plan~Context~
}
class DynamicVisual
class Plan
SimpleDynamicVisual ..|> DynamicVisual
SimpleDynamicVisual --> Plan : "返回"
```

图表来源
- [SimpleDynamicVisual.java:9-26](file://common/src/lib/java/dev/engine_room/flywheel/lib/visual/SimpleDynamicVisual.java#L9-L26)

章节来源
- [SimpleDynamicVisual.java:1-26](file://common/src/lib/java/dev/engine_room/flywheel/lib/visual/SimpleDynamicVisual.java#L1-L26)

### 距离限流与更新策略
- DistanceUpdateLimiter 根据距离平方决定是否更新，减少远端对象开销。
- BandedPrimeLimiter 按距离分段使用不同步长（质数序列）控制更新频率。
- NonLimiter 始终允许更新，用于关闭限流的调试或特殊场景。

```mermaid
flowchart TD
Start(["开始 shouldUpdate"]) --> ReadDist["读取 distanceSquared"]
ReadDist --> CheckLimit{"配置启用限流?"}
CheckLimit --> |否| AlwaysAllow["返回 true (NonLimiter)"]
CheckLimit --> |是| CalcDivisor["计算更新步长<br/>按距离分段选择质数除数"]
CalcDivisor --> ModCheck{"tickCount % divisor == 0 ?"}
ModCheck --> |是| Allow["返回 true"]
ModCheck --> |否| Deny["返回 false"]
AlwaysAllow --> End(["结束"])
Allow --> End
Deny --> End
```

图表来源
- [DistanceUpdateLimiter.java:9-17](file://common/src/api/java/dev/engine_room/flywheel/api/visual/DistanceUpdateLimiter.java#L9-L17)
- [BandedPrimeLimiter.java:11-27](file://common/src/main/java/dev/engine_room/flywheel/impl/visual/BandedPrimeLimiter.java#L11-L27)
- [NonLimiter.java:4-11](file://common/src/main/java/dev/engine_room/flywheel/impl/visual/NonLimiter.java#L4-L11)

章节来源
- [BandedPrimeLimiter.java:1-29](file://common/src/main/java/dev/engine_room/flywheel/impl/visual/BandedPrimeLimiter.java#L1-L29)
- [NonLimiter.java:1-13](file://common/src/main/java/dev/engine_room/flywheel/impl/visual/NonLimiter.java#L1-L13)

### 实例与变更管理
- Instance 提供 setChanged()/delete()/setVisible() 等标记方法，配合 Instancer 高效提交变更。
- Storage 在 add/remove 时维护各类 Visual 的集合，并在 remove 时调用 delete() 释放资源。

```mermaid
classDiagram
class Instancer~I~ {
+createInstance() I
+createInstances(arr) void
+stealInstance(instance) void
}
class Instance {
+type() InstanceType
+handle() InstanceHandle
+setChanged() void
+delete() void
+setVisible(visible) void
}
class Storage {
+add(ctx, obj, partialTick) void
+remove(obj) void
}
Instancer --> Instance : "创建/管理"
Storage --> Instance : "间接持有"
```

图表来源
- [Instancer.java:26-57](file://common/src/api/java/dev/engine_room/flywheel/api/instance/Instancer.java#L26-L57)
- [Instance.java:3-19](file://common/src/api/java/dev/engine_room/flywheel/api/instance/Instance.java#L3-L19)
- [Storage.java:68-110](file://common/src/main/java/dev/engine_room/flywheel/impl/visualization/storage/Storage.java#L68-L110)

章节来源
- [Instancer.java:1-58](file://common/src/api/java/dev/engine_room/flywheel/api/instance/Instancer.java#L1-L58)
- [Instance.java:1-20](file://common/src/api/java/dev/engine_room/flywheel/api/instance/Instance.java#L1-L20)
- [Storage.java:68-110](file://common/src/main/java/dev/engine_room/flywheel/impl/visualization/storage/Storage.java#L68-L110)

### 帧计划与调度
- VisualizationManagerImpl 在 LateInit 中构建 framePlan/tickPlan，并通过 IfElsePlan/NestedPlan/MapContextPlan 组合。
- beginFrame 中先同步 tickFlag，再执行 framePlan；tick 中先同步 frameFlag，再执行 tickPlan，确保互斥。

```mermaid
sequenceDiagram
participant VM as "VisualizationManagerImpl"
participant FE as "framePlan"
participant TE as "TaskExecutor"
participant DV as "DynamicVisual"
VM->>FE : execute(taskExecutor, context)
FE->>TE : 提交任务
TE-->>FE : 完成回调
FE->>DV : planFrame().execute(context)
DV-->>FE : 完成
FE-->>VM : 设置 frameFlag.raise()
```

图表来源
- [VisualizationManagerImpl.java:115-133](file://common/src/main/java/dev/engine_room/flywheel/impl/visualization/VisualizationManagerImpl.java#L115-L133)
- [Plan.java:13-24](file://common/src/api/java/dev/engine_room/flywheel/api/task/Plan.java#L13-L24)

章节来源
- [VisualizationManagerImpl.java:245-277](file://common/src/main/java/dev/engine_room/flywheel/impl/visualization/VisualizationManagerImpl.java#L245-L277)

## 依赖关系分析
- DynamicVisual 依赖 Plan、Context（Camera/Frustum/PartialTick/Limiter）
- VisualizationManagerImpl 依赖 Plan 组合、DistanceUpdateLimiter 实现、Engine 与 RenderContext
- Storage 依赖各类 Visual 接口，统一管理生命周期
- Instance/Instancer 构成实例化与变更提交流程的核心

```mermaid
graph LR
DV["DynamicVisual"] --> P["Plan"]
DV --> Ctx["Context"]
Ctx --> Lim["DistanceUpdateLimiter"]
VM["VisualizationManagerImpl"] --> DV
VM --> P
VM --> Lim
ST["Storage"] --> DV
ST --> TV["TickableVisual"]
INST["Instancer"] --> INS["Instance"]
```

图表来源
- [DynamicVisual.java:17-43](file://common/src/api/java/dev/engine_room/flywheel/api/visual/DynamicVisual.java#L17-L43)
- [Plan.java:1-42](file://common/src/api/java/dev/engine_room/flywheel/api/task/Plan.java#L1-L42)
- [DistanceUpdateLimiter.java:9-17](file://common/src/api/java/dev/engine_room/flywheel/api/visual/DistanceUpdateLimiter.java#L9-L17)
- [VisualizationManagerImpl.java:115-146](file://common/src/main/java/dev/engine_room/flywheel/impl/visualization/VisualizationManagerImpl.java#L115-L146)
- [Storage.java:68-110](file://common/src/main/java/dev/engine_room/flywheel/impl/visualization/storage/Storage.java#L68-L110)
- [Instancer.java:26-57](file://common/src/api/java/dev/engine_room/flywheel/api/instance/Instancer.java#L26-L57)
- [Instance.java:3-19](file://common/src/api/java/dev/engine_room/flywheel/api/instance/Instance.java#L3-L19)

章节来源
- [VisualizationManagerImpl.java:115-146](file://common/src/main/java/dev/engine_room/flywheel/impl/visualization/VisualizationManagerImpl.java#L115-L146)

## 性能考量
- 增量更新优先：仅在必要时调用 instance.setChanged()，避免全量刷新。
- 批量更新：在单帧内累积多次变更后再统一提交，减少同步点。
- 距离限流：开启 BandedPrimeLimiter 以降低远端对象更新频率。
- 视图裁剪：利用 Context.frustum() 进行可见性判断，跳过不可见对象的更新。
- 并行化：Plan 支持并行执行，合理拆分独立更新任务以提升吞吐。
- 避免分配热点：复用数组/对象池，减少每帧临时对象分配，降低 GC 压力。
- 资源释放：在 Visual.delete() 中释放所有句柄与缓冲，防止泄漏。

[本节为通用指导，无需具体文件引用]

## 故障排查指南
- 更新未生效：检查是否在 planFrame 中正确调用 instance.setChanged()，并确保 Instancer 未被意外替换。
- 卡顿或掉帧：确认是否启用了距离限流；检查是否存在大量每帧分配的对象；评估并行度是否合理。
- 线程安全问题：确保跨对象状态的修改在 planFrame/tick 中加锁或使用线程局部变量。
- 资源泄漏：确保 Visual.delete() 被调用；Storage.remove() 会触发 delete()，但需保证移除时机正确。

章节来源
- [Instance.java:8-18](file://common/src/api/java/dev/engine_room/flywheel/api/instance/Instance.java#L8-L18)
- [Storage.java:81-110](file://common/src/main/java/dev/engine_room/flywheel/impl/visualization/storage/Storage.java#L81-L110)
- [VisualizationManagerImpl.java:245-277](file://common/src/main/java/dev/engine_room/flywheel/impl/visualization/VisualizationManagerImpl.java#L245-L277)

## 结论
DynamicVisual 为高频动态更新提供了清晰的扩展点与强大的调度能力。通过 Plan 组合、距离限流、视图裁剪与实例化机制，可以在保持高帧率的同时实现复杂的实时动画与数据同步。选择合适的更新策略（增量/批量）、合理的限流与裁剪、严格的资源管理，是获得稳定高性能的关键。

[本节为总结，无需具体文件引用]

## 附录：实现示例与最佳实践
- 何时选择 DynamicVisual
  - 动画复杂、CPU 驱动、每帧都需要重新计算位置/姿态/材质属性
  - 需要结合相机与视锥进行裁剪与距离限流
  - 与 TickableVisual 互补：TickableVisual 用于与游戏逻辑同步的周期性任务，DynamicVisual 用于渲染相关的高频更新

- 数据缓存与变更检测
  - 缓存每帧所需的状态（如矩阵、颜色、纹理索引），仅当值发生变化时标记 instance.setChanged()
  - 使用位图或版本号记录变更，避免逐字段比较带来的开销

- 增量更新与批量更新
  - 增量：只更新变化的实例，减少 GPU 上传带宽
  - 批量：在同一帧内收集多个变更，一次性提交，降低同步点

- 内存管理与避免 GC
  - 复用数组与对象池，避免每帧 new
  - 及时删除不再使用的实例，确保 Visual.delete() 释放底层资源
  - 谨慎使用字符串与日志，避免在热路径上产生分配

- 参考实现路径
  - 简单实现：继承 SimpleDynamicVisual，重写 beginFrame(Context)
  - 自定义 Plan：实现 planFrame() 返回自定义 Plan，组合 then/and 提升灵活性
  - 距离限流：使用 DistanceUpdateLimiter.shouldUpdate(distanceSquared) 控制更新频率

章节来源
- [SimpleDynamicVisual.java:9-26](file://common/src/lib/java/dev/engine_room/flywheel/lib/visual/SimpleDynamicVisual.java#L9-L26)
- [DynamicVisual.java:17-43](file://common/src/api/java/dev/engine_room/flywheel/api/visual/DynamicVisual.java#L17-L43)
- [Plan.java:13-41](file://common/src/api/java/dev/engine_room/flywheel/api/task/Plan.java#L13-L41)
- [DistanceUpdateLimiter.java:9-17](file://common/src/api/java/dev/engine_room/flywheel/api/visual/DistanceUpdateLimiter.java#L9-L17)
- [Instance.java:8-18](file://common/src/api/java/dev/engine_room/flywheel/api/instance/Instance.java#L8-L18)
- [Instancer.java:26-57](file://common/src/api/java/dev/engine_room/flywheel/api/instance/Instancer.java#L26-L58)