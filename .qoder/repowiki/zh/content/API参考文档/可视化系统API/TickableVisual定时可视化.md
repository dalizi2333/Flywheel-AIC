# TickableVisual定时可视化

<cite>
**本文引用的文件**   
- [TickableVisual.java](file://common/src/api/java/dev/engine_room/flywheel/api/visual/TickableVisual.java)
- [DynamicVisual.java](file://common/src/api/java/dev/engine_room/flywheel/api/visual/DynamicVisual.java)
- [Visual.java](file://common/src/api/java/dev/engine_room/flywheel/api/visual/Visual.java)
- [Plan.java](file://common/src/api/java/dev/engine_room/flywheel/api/task/Plan.java)
- [TaskExecutor.java](file://common/src/api/java/dev/engine_room/flywheel/api/task/TaskExecutor.java)
- [ParallelTaskExecutor.java](file://common/src/main/java/dev/engine_room/flywheel/impl/task/ParallelTaskExecutor.java)
- [SimpleTickableVisual.java](file://common/src/lib/java/dev/engine_room/flywheel/lib/visual/SimpleTickableVisual.java)
- [DistanceUpdateLimiter.java](file://common/src/api/java/dev/engine_room/flywheel/api/visual/DistanceUpdateLimiter.java)
- [NonLimiter.java](file://common/src/main/java/dev/engine_room/flywheel/impl/visual/NonLimiter.java)
- [AbstractBlockEntityVisual.java](file://common/src/lib/java/dev/engine_room/flywheel/lib/visual/AbstractBlockEntityVisual.java)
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
本文件围绕 Flywheel 中的 TickableVisual 定时可视化机制进行系统化说明。TickableVisual 为需要“每 tick 执行一次”的可视化对象提供统一扩展点，适用于动画、状态变化等 CPU 侧更新场景。文档将解释 planTick 回调机制、与帧计划 planFrame 的执行时序、线程安全约定、与任务执行器的集成方式，以及如何在游戏主循环中避免阻塞并实现稳定的帧率控制与距离限频优化。

## 项目结构
与 TickableVisual 相关的代码主要分布在以下模块：
- API 层：定义 Visual、TickableVisual、DynamicVisual、Plan、TaskExecutor、DistanceUpdateLimiter 等接口
- 实现层：并行任务执行器 ParallelTaskExecutor、非限制器 NonLimiter
- 库层：简化实现 SimpleTickableVisual 及通用基类（如 AbstractBlockEntityVisual）

```mermaid
graph TB
subgraph "API"
V["Visual"]
TV["TickableVisual"]
DV["DynamicVisual"]
P["Plan<C>"]
TE["TaskExecutor"]
DUL["DistanceUpdateLimiter"]
end
subgraph "实现"
PTE["ParallelTaskExecutor"]
NL["NonLimiter"]
end
subgraph "库"
STV["SimpleTickableVisual"]
ABV["AbstractBlockEntityVisual"]
end
V --> TV
V --> DV
TV --> P
DV --> P
P --> TE
DV --> DUL
ABV --> DUL
PTE --> TE
```

图表来源
- [TickableVisual.java:1-34](file://common/src/api/java/dev/engine_room/flywheel/api/visual/TickableVisual.java#L1-L34)
- [DynamicVisual.java:1-44](file://common/src/api/java/dev/engine_room/flywheel/api/visual/DynamicVisual.java#L1-L44)
- [Visual.java:1-26](file://common/src/api/java/dev/engine_room/flywheel/api/visual/Visual.java#L1-L26)
- [Plan.java:1-42](file://common/src/api/java/dev/engine_room/flywheel/api/task/Plan.java#L1-L42)
- [TaskExecutor.java:1-18](file://common/src/api/java/dev/engine_room/flywheel/api/task/TaskExecutor.java#L1-L18)
- [DistanceUpdateLimiter.java:1-18](file://common/src/api/java/dev/engine_room/flywheel/api/visual/DistanceUpdateLimiter.java#L1-L18)
- [ParallelTaskExecutor.java:1-247](file://common/src/main/java/dev/engine_room/flywheel/impl/task/ParallelTaskExecutor.java#L1-L247)
- [NonLimiter.java:1-12](file://common/src/main/java/dev/engine_room/flywheel/impl/visual/NonLimiter.java#L1-L12)
- [SimpleTickableVisual.java:1-28](file://common/src/lib/java/dev/engine_room/flywheel/lib/visual/SimpleTickableVisual.java#L1-L28)
- [AbstractBlockEntityVisual.java:89-129](file://common/src/lib/java/dev/engine_room/flywheel/lib/visual/AbstractBlockEntityVisual.java#L89-L129)

章节来源
- [TickableVisual.java:1-34](file://common/src/api/java/dev/engine_room/flywheel/api/visual/TickableVisual.java#L1-L34)
- [DynamicVisual.java:1-44](file://common/src/api/java/dev/engine_room/flywheel/api/visual/DynamicVisual.java#L1-L44)
- [Visual.java:1-26](file://common/src/api/java/dev/engine_room/flywheel/api/visual/Visual.java#L1-L26)
- [Plan.java:1-42](file://common/src/api/java/dev/engine_room/flywheel/api/task/Plan.java#L1-L42)
- [TaskExecutor.java:1-18](file://common/src/api/java/dev/engine_room/flywheel/api/task/TaskExecutor.java#L1-L18)
- [DistanceUpdateLimiter.java:1-18](file://common/src/api/java/dev/engine_room/flywheel/api/visual/DistanceUpdateLimiter.java#L1-L18)
- [ParallelTaskExecutor.java:1-247](file://common/src/main/java/dev/engine_room/flywheel/impl/task/ParallelTaskExecutor.java#L1-L247)
- [NonLimiter.java:1-12](file://common/src/main/java/dev/engine_room/flywheel/impl/visual/NonLimiter.java#L1-L12)
- [SimpleTickableVisual.java:1-28](file://common/src/lib/java/dev/engine_room/flywheel/lib/visual/SimpleTickableVisual.java#L1-L28)
- [AbstractBlockEntityVisual.java:89-129](file://common/src/lib/java/dev/engine_room/flywheel/lib/visual/AbstractBlockEntityVisual.java#L89-L129)

## 核心组件
- Visual：所有可视化的基础接口，包含 update(partialTick) 和 delete()。适合实例不常变、动画由 GPU 驱动的场景。
- TickableVisual：在每 tick 结束时提供 hook，通过 planTick() 返回一个 Plan<Context>，用于提交到任务执行器异步执行。
- DynamicVisual：在每帧开始时提供 hook，通过 planFrame() 返回 Plan<Context>，上下文包含相机、视锥、partialTick、距离限频器等。
- Plan<C>：可执行的计划单元，execute(taskExecutor, context, onCompletion) 必须调用 onCompletion 以完成链式或同步等待。
- TaskExecutor：任务执行器抽象，提供 threadCount() 获取线程数，支持并发执行与同步点。
- DistanceUpdateLimiter：基于距离的更新限频器，减少远端对象的频繁更新。

章节来源
- [Visual.java:1-26](file://common/src/api/java/dev/engine_room/flywheel/api/visual/Visual.java#L1-L26)
- [TickableVisual.java:1-34](file://common/src/api/java/dev/engine_room/flywheel/api/visual/TickableVisual.java#L1-L34)
- [DynamicVisual.java:1-44](file://common/src/api/java/dev/engine_room/flywheel/api/visual/DynamicVisual.java#L1-L44)
- [Plan.java:1-42](file://common/src/api/java/dev/engine_room/flywheel/api/task/Plan.java#L1-L42)
- [TaskExecutor.java:1-18](file://common/src/api/java/dev/engine_room/flywheel/api/task/TaskExecutor.java#L1-L18)
- [DistanceUpdateLimiter.java:1-18](file://common/src/api/java/dev/engine_room/flywheel/api/visual/DistanceUpdateLimiter.java#L1-L18)

## 架构总览
TickableVisual 与 DynamicVisual 分别对应“每 tick”和“每帧”两个关键生命周期钩子。两者都通过 Plan 提交任务至 TaskExecutor，确保不会阻塞主线程；同时框架保证 planTick 与 planFrame 不会同时执行，从而避免竞争条件。

```mermaid
sequenceDiagram
participant Game as "游戏主循环"
participant TV as "TickableVisual"
participant DV as "DynamicVisual"
participant PlanT as "Plan<TickableVisual.Context>"
participant PlanF as "Plan<DynamicVisual.Context>"
participant Exec as "TaskExecutor"
Game->>TV : "planTick()"
TV-->>Game : "返回 PlanT"
Game->>PlanT : "execute(Exec, Context, onCompletion)"
Note over PlanT,Exec : "异步执行，不阻塞主线程"
Game->>DV : "planFrame()"
DV-->>Game : "返回 PlanF"
Game->>PlanF : "execute(Exec, Context, onCompletion)"
Note over PlanF,Exec : "异步执行，不阻塞主线程"
Note over TV,DV : "planTick 与 planFrame 不会同时执行"
```

图表来源
- [TickableVisual.java:1-34](file://common/src/api/java/dev/engine_room/flywheel/api/visual/TickableVisual.java#L1-L34)
- [DynamicVisual.java:1-44](file://common/src/api/java/dev/engine_room/flywheel/api/visual/DynamicVisual.java#L1-L44)
- [Plan.java:1-42](file://common/src/api/java/dev/engine_room/flywheel/api/task/Plan.java#L1-L42)
- [TaskExecutor.java:1-18](file://common/src/api/java/dev/engine_room/flywheel/api/task/TaskExecutor.java#L1-L18)

## 详细组件分析

### TickableVisual 接口与上下文
- planTick()：每 tick 被调用，返回 Plan<Context>。实现可自由并行化该计划的执行，但需自行保证对外部状态的同步。
- Context：当前为空接口，预留未来扩展。
- 线程安全约定：创建/获取 Instancer/Instance 是安全的；跨对象外部状态变更需自行加锁。

```mermaid
classDiagram
class TickableVisual {
+planTick() Plan~Context~
<<interface>>
}
class Context {
<<interface>>
}
TickableVisual --> Context : "传递上下文"
```

图表来源
- [TickableVisual.java:1-34](file://common/src/api/java/dev/engine_room/flywheel/api/visual/TickableVisual.java#L1-L34)

章节来源
- [TickableVisual.java:1-34](file://common/src/api/java/dev/engine_room/flywheel/api/visual/TickableVisual.java#L1-L34)

### SimpleTickableVisual 简化实现
- 提供 tick(Context) 方法作为每 tick 的回调入口。
- 默认 planTick() 将 tick 包装为 RunnablePlan 并提交执行，简化用户实现。

```mermaid
classDiagram
class SimpleTickableVisual {
+tick(context) void
+planTick() Plan~Context~
<<interface>>
}
class TickableVisual
SimpleTickableVisual --|> TickableVisual
```

图表来源
- [SimpleTickableVisual.java:1-28](file://common/src/lib/java/dev/engine_room/flywheel/lib/visual/SimpleTickableVisual.java#L1-L28)
- [TickableVisual.java:1-34](file://common/src/api/java/dev/engine_room/flywheel/api/visual/TickableVisual.java#L1-L34)

章节来源
- [SimpleTickableVisual.java:1-28](file://common/src/lib/java/dev/engine_room/flywheel/lib/visual/SimpleTickableVisual.java#L1-L28)

### 任务执行与并发模型
- Plan.execute(taskExecutor, context, onCompletion)：必须在任务完成后调用 onCompletion，以便串联或同步等待。
- ParallelTaskExecutor：工作窃取线程池，支持 execute、syncUntil、syncWhile、syncPoint 等同步原语，避免主线程阻塞。
- 错误处理：线程内异常会被记录并在阈值后静默，防止日志风暴。

```mermaid
flowchart TD
Start(["开始"]) --> Submit["提交 Plan 到 TaskExecutor"]
Submit --> Queue["加入任务队列"]
Queue --> Worker{"有可用工作线程?"}
Worker --> |是| Run["工作线程执行任务"]
Worker --> |否| Wait["自旋等待/通知等待"]
Run --> OnComplete["调用 onCompletion"]
OnComplete --> End(["结束"])
Wait --> Queue
```

图表来源
- [Plan.java:1-42](file://common/src/api/java/dev/engine_room/flywheel/api/task/Plan.java#L1-L42)
- [ParallelTaskExecutor.java:1-247](file://common/src/main/java/dev/engine_room/flywheel/impl/task/ParallelTaskExecutor.java#L1-L247)

章节来源
- [Plan.java:1-42](file://common/src/api/java/dev/engine_room/flywheel/api/task/Plan.java#L1-L42)
- [ParallelTaskExecutor.java:1-247](file://common/src/main/java/dev/engine_room/flywheel/impl/task/ParallelTaskExecutor.java#L1-L247)

### 帧计划与距离限频
- DynamicVisual.planFrame()：每帧开始时调用，返回 Plan<Context>，上下文包含相机、视锥、partialTick、距离限频器。
- DistanceUpdateLimiter.shouldUpdate(distanceSquared)：根据距离决定是否更新，减少远端对象开销。
- AbstractBlockEntityVisual.doDistanceLimitThisFrame(context)：便捷方法，结合 limiter 与相机位置判断是否跳过更新。

```mermaid
flowchart TD
FrameStart["帧开始"] --> GetPlan["获取 Plan<DynamicVisual.Context>"]
GetPlan --> Execute["执行 Plan"]
Execute --> CheckDist["检查距离限频器"]
CheckDist --> ShouldUpdate{"shouldUpdate(distanceSquared) ?"}
ShouldUpdate --> |否| Skip["跳过更新"]
ShouldUpdate --> |是| Update["执行更新逻辑"]
Skip --> End(["帧结束"])
Update --> End
```

图表来源
- [DynamicVisual.java:1-44](file://common/src/api/java/dev/engine_room/flywheel/api/visual/DynamicVisual.java#L1-L44)
- [DistanceUpdateLimiter.java:1-18](file://common/src/api/java/dev/engine_room/flywheel/api/visual/DistanceUpdateLimiter.java#L1-L18)
- [AbstractBlockEntityVisual.java:89-129](file://common/src/lib/java/dev/engine_room/flywheel/lib/visual/AbstractBlockEntityVisual.java#L89-L129)

章节来源
- [DynamicVisual.java:1-44](file://common/src/api/java/dev/engine_room/flywheel/api/visual/DynamicVisual.java#L1-L44)
- [DistanceUpdateLimiter.java:1-18](file://common/src/api/java/dev/engine_room/flywheel/api/visual/DistanceUpdateLimiter.java#L1-L18)
- [AbstractBlockEntityVisual.java:89-129](file://common/src/lib/java/dev/engine_room/flywheel/lib/visual/AbstractBlockEntityVisual.java#L89-L129)

### 与 Visual.update 的关系
- Visual.update(partialTick)：适合实例变化不频繁、动画由 GPU 驱动的轻量更新。
- TickableVisual/DynamicVisual：适合复杂 CPU 动画或状态机，通过 Plan 异步执行，避免阻塞渲染线程。

章节来源
- [Visual.java:1-26](file://common/src/api/java/dev/engine_room/flywheel/api/visual/Visual.java#L1-L26)

## 依赖关系分析
- TickableVisual 依赖 Plan 与 TaskExecutor 进行异步执行。
- DynamicVisual 依赖 Plan、TaskExecutor 与 DistanceUpdateLimiter。
- SimpleTickableVisual 依赖 RunnablePlan（由库层提供）封装 tick 回调。
- ParallelTaskExecutor 提供线程池与同步原语，支撑 Plan 的并发执行。

```mermaid
graph LR
TV["TickableVisual"] --> P["Plan"]
P --> TE["TaskExecutor"]
DV["DynamicVisual"] --> P
DV --> DUL["DistanceUpdateLimiter"]
STV["SimpleTickableVisual"] --> TV
PTE["ParallelTaskExecutor"] --> TE
```

图表来源
- [TickableVisual.java:1-34](file://common/src/api/java/dev/engine_room/flywheel/api/visual/TickableVisual.java#L1-L34)
- [DynamicVisual.java:1-44](file://common/src/api/java/dev/engine_room/flywheel/api/visual/DynamicVisual.java#L1-L44)
- [Plan.java:1-42](file://common/src/api/java/dev/engine_room/flywheel/api/task/Plan.java#L1-L42)
- [TaskExecutor.java:1-18](file://common/src/api/java/dev/engine_room/flywheel/api/task/TaskExecutor.java#L1-L18)
- [DistanceUpdateLimiter.java:1-18](file://common/src/api/java/dev/engine_room/flywheel/api/visual/DistanceUpdateLimiter.java#L1-L18)
- [SimpleTickableVisual.java:1-28](file://common/src/lib/java/dev/engine_room/flywheel/lib/visual/SimpleTickableVisual.java#L1-L28)
- [ParallelTaskExecutor.java:1-247](file://common/src/main/java/dev/engine_room/flywheel/impl/task/ParallelTaskExecutor.java#L1-L247)

章节来源
- [TickableVisual.java:1-34](file://common/src/api/java/dev/engine_room/flywheel/api/visual/TickableVisual.java#L1-L34)
- [DynamicVisual.java:1-44](file://common/src/api/java/dev/engine_room/flywheel/api/visual/DynamicVisual.java#L1-L44)
- [Plan.java:1-42](file://common/src/api/java/dev/engine_room/flywheel/api/task/Plan.java#L1-L42)
- [TaskExecutor.java:1-18](file://common/src/api/java/dev/engine_room/flywheel/api/task/TaskExecutor.java#L1-L18)
- [DistanceUpdateLimiter.java:1-18](file://common/src/api/java/dev/engine_room/flywheel/api/visual/DistanceUpdateLimiter.java#L1-L18)
- [SimpleTickableVisual.java:1-28](file://common/src/lib/java/dev/engine_room/flywheel/lib/visual/SimpleTickableVisual.java#L1-L28)
- [ParallelTaskExecutor.java:1-247](file://common/src/main/java/dev/engine_room/flywheel/impl/task/ParallelTaskExecutor.java#L1-L247)

## 性能考量
- 使用 Plan 异步执行：避免在主线程阻塞，提升帧率稳定性。
- 距离限频：通过 DistanceUpdateLimiter 减少远端对象的更新频率，降低 CPU/GPU 压力。
- 线程池规模：通过 TaskExecutor.threadCount() 合理划分任务粒度，避免过度并行导致上下文切换开销。
- 错误抑制：ParallelTaskExecutor 对异常进行限流记录，防止日志风暴影响性能。
- 帧间一致性：planTick 与 planFrame 互斥执行，避免竞态导致的抖动或重复计算。

[本节为通用指导，无需具体文件引用]

## 故障排查指南
- 未调用 onCompletion：可能导致任务链无法推进或同步点永远等待。请确保 Plan.execute 的 onCompletion 在任务完成后调用。
- 线程安全问题：若跨对象修改共享状态，需自行加锁或使用不可变数据结构。
- 主线程阻塞：不要在 Plan 中执行耗时 IO 或同步等待，应拆分任务并通过 syncPoint/syncUntil/syncWhile 协调。
- 距离限频失效：确认 limiter.shouldUpdate 返回值与相机距离计算正确，必要时使用 NonLimiter 调试。

章节来源
- [Plan.java:1-42](file://common/src/api/java/dev/engine_room/flywheel/api/task/Plan.java#L1-L42)
- [ParallelTaskExecutor.java:1-247](file://common/src/main/java/dev/engine_room/flywheel/impl/task/ParallelTaskExecutor.java#L1-L247)
- [NonLimiter.java:1-12](file://common/src/main/java/dev/engine_room/flywheel/impl/visual/NonLimiter.java#L1-L12)

## 结论
TickableVisual 为 Flywheel 提供了稳定、可扩展的定时更新机制。通过 Plan 与 TaskExecutor 的解耦设计，既保证了主线程流畅性，又允许复杂的 CPU 动画与状态管理。配合 DynamicVisual 的距离限频与帧计划，可实现高性能、低延迟的可视化系统。建议优先采用 SimpleTickableVisual 快速上手，并根据需求引入距离限频与任务并行策略。

[本节为总结，无需具体文件引用]

## 附录
- 常见用法要点
  - 实现 TickableVisual 或继承 SimpleTickableVisual，重写 tick(context)。
  - 在 tick 中仅做轻量计算，耗时操作拆分为多个小 Plan 提交执行。
  - 使用 DistanceUpdateLimiter 进行远端对象更新节流。
  - 通过 TaskExecutor.threadCount() 评估任务并行度。
  - 始终确保 Plan.onCompletion 被调用，避免死锁或悬挂任务。

[本节为补充信息，无需具体文件引用]