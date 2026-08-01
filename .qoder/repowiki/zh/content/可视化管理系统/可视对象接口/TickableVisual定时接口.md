# TickableVisual定时接口

<cite>
**本文引用的文件**
- [TickableVisual.java](file://common/src/api/java/dev/engine_room/flywheel/api/visual/TickableVisual.java)
- [DynamicVisual.java](file://common/src/api/java/dev/engine_room/flywheel/api/visual/DynamicVisual.java)
- [Visual.java](file://common/src/api/java/dev/engine_room/flywheel/api/visual/Visual.java)
- [Plan.java](file://common/src/api/java/dev/engine_room/flywheel/api/task/Plan.java)
- [TaskExecutorImpl.java](file://common/src/main/java/dev/engine_room/flywheel/impl/task/TaskExecutorImpl.java)
- [VisualizationManagerImpl.java](file://common/src/main/java/dev/engine_room/flywheel/impl/visualization/VisualizationManagerImpl.java)
- [VisualizationEventHandler.java](file://common/src/main/java/dev/engine_room/flywheel/impl/visualization/VisualizationEventHandler.java)
- [TickableVisualContextImpl.java](file://common/src/main/java/dev/engine_room/flywheel/impl/visual/TickableVisualContextImpl.java)
- [DynamicVisualContextImpl.java](file://common/src/main/java/dev/engine_room/flywheel/impl/visual/DynamicVisualContextImpl.java)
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
本文件围绕 Flywheel 的 TickableVisual 定时可视接口，系统性阐述其设计目标、与游戏循环的集成方式、tick 频率控制与帧率无关动画计算、状态管理要求、多线程安全与并发访问最佳实践，并提供可落地的实现示例（机械装置、红石电路、生物行为模拟）。文档同时给出架构图、时序图与流程图，帮助读者快速理解并正确实现基于 TickableVisual 的可视化逻辑。

## 项目结构
Flywheel 将“可视化”抽象为多种 Visual 类型：基础 Visual、动态更新 DynamicVisual、以及定时更新 TickableVisual。TickableVisual 通过 planTick 返回一个 Plan，交由任务执行器在每 tick 结束时异步执行，从而与渲染帧解耦，保证稳定的逻辑推进。

```mermaid
graph TB
subgraph "API层"
V["Visual"]
DV["DynamicVisual"]
TV["TickableVisual"]
P["Plan<C>"]
end
subgraph "实现层"
VM["VisualizationManagerImpl"]
TE["TaskExecutorImpl"]
TVCtx["TickableVisualContextImpl"]
DVCtx["DynamicVisualContextImpl"]
EVH["VisualizationEventHandler"]
end
TV --> V
DV --> V
TV --> P
DV --> P
VM --> TE
VM --> TVCtx
VM --> DVCtx
EVH --> VM
```

图表来源
- [VisualizationManagerImpl.java:59-146](file://common/src/main/java/dev/engine_room/flywheel/impl/visualization/VisualizationManagerImpl.java#L59-L146)
- [VisualizationEventHandler.java:12-24](file://common/src/main/java/dev/engine_room/flywheel/impl/visualization/VisualizationEventHandler.java#L12-L24)
- [TickableVisual.java:13-33](file://common/src/api/java/dev/engine_room/flywheel/api/visual/TickableVisual.java#L13-L33)
- [DynamicVisual.java:17-43](file://common/src/api/java/dev/engine_room/flywheel/api/visual/DynamicVisual.java#L17-L43)
- [Plan.java:3-41](file://common/src/api/java/dev/engine_room/flywheel/api/task/Plan.java#L3-L41)

章节来源
- [VisualizationManagerImpl.java:59-146](file://common/src/main/java/dev/engine_room/flywheel/impl/visualization/VisualizationManagerImpl.java#L59-L146)
- [VisualizationEventHandler.java:12-24](file://common/src/main/java/dev/engine_room/flywheel/impl/visualization/VisualizationEventHandler.java#L12-L24)

## 核心组件
- TickableVisual：提供 planTick() 钩子，用于每 tick 生成一个 Plan 以执行逻辑更新。上下文 Context 当前为空占位，便于未来扩展。
- DynamicVisual：提供 planFrame() 钩子，用于每帧生成 Plan 进行 GPU/CPU 混合动画或裁剪优化等。
- Plan：描述一段可执行的计划，支持顺序组合 then、并行组合 and，并通过 TaskExecutor 提交执行。
- VisualizationManagerImpl：负责构建 framePlan 与 tickPlan，协调任务执行器、引擎生命周期、光照更新与渲染调度。
- VisualizationEventHandler：监听客户端 tick 与实体加入/离开事件，驱动 manager.tick() 与实体队列操作。
- TickableVisualContextImpl / DynamicVisualContextImpl：分别为 tick 与 frame 提供的上下文对象。

章节来源
- [TickableVisual.java:13-33](file://common/src/api/java/dev/engine_room/flywheel/api/visual/TickableVisual.java#L13-L33)
- [DynamicVisual.java:17-43](file://common/src/api/java/dev/engine_room/flywheel/api/visual/DynamicVisual.java#L17-L43)
- [Plan.java:3-41](file://common/src/api/java/dev/engine_room/flywheel/api/task/Plan.java#L3-L41)
- [VisualizationManagerImpl.java:95-146](file://common/src/main/java/dev/engine_room/flywheel/impl/visualization/VisualizationManagerImpl.java#L95-L146)
- [VisualizationEventHandler.java:12-42](file://common/src/main/java/dev/engine_room/flywheel/impl/visualization/VisualizationEventHandler.java#L12-L42)
- [TickableVisualContextImpl.java:5-7](file://common/src/main/java/dev/engine_room/flywheel/impl/visual/TickableVisualContextImpl.java#L5-L7)
- [DynamicVisualContextImpl.java:9-11](file://common/src/main/java/dev/engine_room/flywheel/impl/visual/DynamicVisualContextImpl.java#L9-L11)

## 架构总览
TickableVisual 的工作流由 VisualizationManagerImpl 统一编排：
- 每 tick：调用 manager.tick()，等待上一帧与上一 tick 完成，再执行 tickPlan。
- 每帧：beginFrame 中先同步到 tick 完成，再执行 framePlan，最后进入渲染阶段。
- 光照更新：onLightUpdate 通知各存储与引擎刷新相关区块。

```mermaid
sequenceDiagram
participant Game as "游戏主循环"
participant EVH as "VisualizationEventHandler"
participant VM as "VisualizationManagerImpl"
participant TE as "TaskExecutorImpl"
participant TV as "TickableVisual"
participant Plan as "Plan<TickableVisual.Context>"
Game->>EVH : onClientTick(level)
EVH->>VM : manager.tick()
VM->>TE : syncUntil(frameFlag)
VM->>TE : syncUntil(tickFlag)
VM->>TE : execute(tickPlan, TickableVisualContextImpl.INSTANCE)
TE-->>VM : 所有任务完成
Note over VM,TV : 每个 TickableVisual.planTick() 生成的 Plan 在此阶段执行
```

图表来源
- [VisualizationEventHandler.java:12-24](file://common/src/main/java/dev/engine_room/flywheel/impl/visualization/VisualizationEventHandler.java#L12-L24)
- [VisualizationManagerImpl.java:245-254](file://common/src/main/java/dev/engine_room/flywheel/impl/visualization/VisualizationManagerImpl.java#L245-L254)
- [Plan.java:13-24](file://common/src/api/java/dev/engine_room/flywheel/api/task/Plan.java#L13-L24)

章节来源
- [VisualizationManagerImpl.java:245-277](file://common/src/main/java/dev/engine_room/flywheel/impl/visualization/VisualizationManagerImpl.java#L245-L277)
- [VisualizationEventHandler.java:12-24](file://common/src/main/java/dev/engine_room/flywheel/impl/visualization/VisualizationEventHandler.java#L12-L24)

## 详细组件分析

### TickableVisual 接口与上下文
- planTick() 返回 Plan<Context>，允许在每 tick 末尾执行任意逻辑更新。
- Context 目前为空接口，预留扩展点；实现需确保对共享状态的修改具备线程安全。
- 与 DynamicVisual.planFrame() 的 Plan 不会同时执行，避免竞争条件。

```mermaid
classDiagram
class TickableVisual {
+planTick() Plan~Context~
}
class Context {
}
class TickableVisualContextImpl {
<<enum>>
INSTANCE
}
TickableVisual ..> Context : "传递上下文"
TickableVisualContextImpl ..|> Context
```

图表来源
- [TickableVisual.java:13-33](file://common/src/api/java/dev/engine_room/flywheel/api/visual/TickableVisual.java#L13-L33)
- [TickableVisualContextImpl.java:5-7](file://common/src/main/java/dev/engine_room/flywheel/impl/visual/TickableVisualContextImpl.java#L5-L7)

章节来源
- [TickableVisual.java:13-33](file://common/src/api/java/dev/engine_room/flywheel/api/visual/TickableVisual.java#L13-L33)
- [TickableVisualContextImpl.java:5-7](file://common/src/main/java/dev/engine_room/flywheel/impl/visual/TickableVisualContextImpl.java#L5-L7)

### 与 DynamicVisual 的关系与差异
- DynamicVisual 提供 planFrame()，适合帧级动画、视锥裁剪、距离限制等。
- TickableVisual 提供 planTick()，适合逻辑推进、状态机、跨帧累积计算。
- 两者均返回 Plan，且与对方 Plan 互斥执行，保证一致性。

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
DynamicVisual --|> Visual
TickableVisual --|> Visual
```

图表来源
- [Visual.java:11-25](file://common/src/api/java/dev/engine_room/flywheel/api/visual/Visual.java#L11-L25)
- [DynamicVisual.java:17-43](file://common/src/api/java/dev/engine_room/flywheel/api/visual/DynamicVisual.java#L17-L43)
- [TickableVisual.java:13-33](file://common/src/api/java/dev/engine_room/flywheel/api/visual/TickableVisual.java#L13-L33)

章节来源
- [Visual.java:11-25](file://common/src/api/java/dev/engine_room/flywheel/api/visual/Visual.java#L11-L25)
- [DynamicVisual.java:17-43](file://common/src/api/java/dev/engine_room/flywheel/api/visual/DynamicVisual.java#L17-L43)
- [TickableVisual.java:13-33](file://common/src/api/java/dev/engine_room/flywheel/api/visual/TickableVisual.java#L13-L33)

### 任务执行与帧/tick 同步机制
- VisualizationManagerImpl 使用 Flag 标记 frameFlag 与 tickFlag，确保 tick 与 frame 的顺序与互斥。
- beginFrame 会同步到 tick 完成，tick() 会同步到上一帧与上一 tick 完成，避免竞态。
- Plan 通过 TaskExecutor 提交执行，支持 then/and 组合，便于复杂流水线。

```mermaid
flowchart TD
Start(["开始"]) --> SyncFrame["等待上一帧完成<br/>syncUntil(frameFlag)"]
SyncFrame --> LowerFrame["降低frameFlag"]
LowerFrame --> SyncTick["等待上一tick完成<br/>syncUntil(tickFlag)"]
SyncTick --> LowerTick["降低tickFlag"]
LowerTick --> ExecTickPlan["执行tickPlan<br/>execute(taskExecutor, context)"]
ExecTickPlan --> End(["结束"])
```

图表来源
- [VisualizationManagerImpl.java:245-254](file://common/src/main/java/dev/engine_room/flywheel/impl/visualization/VisualizationManagerImpl.java#L245-L254)
- [VisualizationManagerImpl.java:259-269](file://common/src/main/java/dev/engine_room/flywheel/impl/visualization/VisualizationManagerImpl.java#L259-L269)
- [Plan.java:13-24](file://common/src/api/java/dev/engine_room/flywheel/api/task/Plan.java#L13-L24)

章节来源
- [VisualizationManagerImpl.java:245-269](file://common/src/main/java/dev/engine_room/flywheel/impl/visualization/VisualizationManagerImpl.java#L245-L269)
- [Plan.java:13-24](file://common/src/api/java/dev/engine_room/flywheel/api/task/Plan.java#L13-L24)

### 与 Minecraft 游戏循环的集成
- VisualizationEventHandler.onClientTick 在客户端 tick 事件中触发 VisualizationManagerImpl.tick()。
- 实体加入/离开事件通过 queueAdd/queueRemove 入队，由 VisualManager 统一管理生命周期。
- 光照更新 onLightUpdate 通知引擎与各存储刷新对应区块。

```mermaid
sequenceDiagram
participant MC as "Minecraft"
participant EVH as "VisualizationEventHandler"
participant VM as "VisualizationManagerImpl"
participant Store as "BlockEntity/Entity/Effect Storage"
participant Engine as "Engine"
MC->>EVH : onClientTick(level)
EVH->>VM : tick()
MC->>EVH : onEntityJoinLevel(level, entity)
EVH->>VM : entities().queueAdd(entity)
MC->>EVH : onEntityLeaveLevel(level, entity)
EVH->>VM : entities().queueRemove(entity)
MC->>VM : onLightUpdate(sectionPos, layer)
VM->>Store : onLightUpdate(longPos)
VM->>Engine : onLightUpdate(sectionPos, layer)
```

图表来源
- [VisualizationEventHandler.java:12-42](file://common/src/main/java/dev/engine_room/flywheel/impl/visualization/VisualizationEventHandler.java#L12-L42)
- [VisualizationManagerImpl.java:324-330](file://common/src/main/java/dev/engine_room/flywheel/impl/visualization/VisualizationManagerImpl.java#L324-L330)

章节来源
- [VisualizationEventHandler.java:12-42](file://common/src/main/java/dev/engine_room/flywheel/impl/visualization/VisualizationEventHandler.java#L12-L42)
- [VisualizationManagerImpl.java:324-330](file://common/src/main/java/dev/engine_room/flywheel/impl/visualization/VisualizationManagerImpl.java#L324-L330)

### tick 方法的实现要求与最佳实践
- 状态管理
  - 使用局部变量保存必要状态，避免跨 tick 共享可变状态；如需共享，使用线程安全的容器或原子变量。
  - 将耗时计算拆分到多个 Plan 中，利用 then/and 组合，避免阻塞。
- 帧率无关动画
  - 在 planTick 中使用累计时间或步进量，而非直接依赖帧率；若需要帧信息，可在 DynamicVisual.planFrame 中处理。
  - 使用 partialTick 仅在帧级动画时使用，tick 逻辑应独立于 partialTick。
- Instancer/Instance 创建
  - 在 planTick 中创建或获取实例是安全的，但应避免频繁分配；建议复用池化对象。
- 并发安全
  - 不要与 DynamicVisual.planFrame 的 Plan 同时执行；如需跨 Plan 共享数据，使用不可变数据结构或并发安全容器。
  - 对外部非线程安全对象的修改必须加锁或使用线程本地存储。

章节来源
- [TickableVisual.java:13-33](file://common/src/api/java/dev/engine_room/flywheel/api/visual/TickableVisual.java#L13-L33)
- [DynamicVisual.java:17-43](file://common/src/api/java/dev/engine_room/flywheel/api/visual/DynamicVisual.java#L17-L43)
- [Plan.java:13-41](file://common/src/api/java/dev/engine_room/flywheel/api/task/Plan.java#L13-L41)

### 完整实现示例（概念性）
以下示例展示如何在 TickableVisual 中实现三类常见场景。注意：此处为概念说明，不直接粘贴代码，仅提供路径指引以便对照实现。

- 机械装置（旋转门/传送带）
  - 在 planTick 中维护角度或进度，按固定步长更新位置/朝向。
  - 使用 Instance 批量更新矩阵，避免每 tick 重新创建。
  - 参考路径：[TickableVisual.java:13-33](file://common/src/api/java/dev/engine_room/flywheel/api/visual/TickableVisual.java#L13-L33)、[Plan.java:13-41](file://common/src/api/java/dev/engine_room/flywheel/api/task/Plan.java#L13-L41)

- 红石电路（信号传播/延迟）
  - 在 planTick 中维护信号状态机，按 tick 推进传播。
  - 使用 DistanceUpdateLimiter 或自定义限流策略减少不必要的更新。
  - 参考路径：[VisualizationManagerImpl.java:156-163](file://common/src/main/java/dev/engine_room/flywheel/impl/visualization/VisualizationManagerImpl.java#L156-L163)、[DynamicVisualContextImpl.java:9-11](file://common/src/main/java/dev/engine_room/flywheel/impl/visual/DynamicVisualContextImpl.java#L9-L11)

- 生物行为模拟（AI 状态机）
  - 在 planTick 中根据环境输入更新 AI 状态，计算移动目标。
  - 将路径规划与渲染分离：tick 仅更新目标，frame 中插值动画。
  - 参考路径：[VisualizationManagerImpl.java:245-254](file://common/src/main/java/dev/engine_room/flywheel/impl/visualization/VisualizationManagerImpl.java#L245-L254)、[DynamicVisual.java:17-43](file://common/src/api/java/dev/engine_room/flywheel/api/visual/DynamicVisual.java#L17-L43)

章节来源
- [TickableVisual.java:13-33](file://common/src/api/java/dev/engine_room/flywheel/api/visual/TickableVisual.java#L13-L33)
- [Plan.java:13-41](file://common/src/api/java/dev/engine_room/flywheel/api/task/Plan.java#L13-L41)
- [VisualizationManagerImpl.java:156-163](file://common/src/main/java/dev/engine_room/flywheel/impl/visualization/VisualizationManagerImpl.java#L156-L163)
- [DynamicVisualContextImpl.java:9-11](file://common/src/main/java/dev/engine_room/flywheel/impl/visual/DynamicVisualContextImpl.java#L9-L11)
- [VisualizationManagerImpl.java:245-254](file://common/src/main/java/dev/engine_room/flywheel/impl/visualization/VisualizationManagerImpl.java#L245-L254)
- [DynamicVisual.java:17-43](file://common/src/api/java/dev/engine_room/flywheel/api/visual/DynamicVisual.java#L17-L43)

## 依赖关系分析
TickableVisual 的实现依赖以下关键组件：
- Plan 与 TaskExecutor：用于异步执行与组合计划。
- VisualizationManagerImpl：编排 tick/frame 流程与资源管理。
- VisualizationEventHandler：桥接游戏事件与管理器。
- DynamicVisual 与 Visual：作为同层级接口，共同构成可视化体系。

```mermaid
graph TB
TV["TickableVisual"] --> P["Plan"]
TV --> Ctx["TickableVisual.Context"]
VM["VisualizationManagerImpl"] --> TE["TaskExecutorImpl"]
VM --> TV
VM --> DV["DynamicVisual"]
EVH["VisualizationEventHandler"] --> VM
```

图表来源
- [TickableVisual.java:13-33](file://common/src/api/java/dev/engine_room/flywheel/api/visual/TickableVisual.java#L13-L33)
- [Plan.java:3-41](file://common/src/api/java/dev/engine_room/flywheel/api/task/Plan.java#L3-L41)
- [VisualizationManagerImpl.java:59-146](file://common/src/main/java/dev/engine_room/flywheel/impl/visualization/VisualizationManagerImpl.java#L59-L146)
- [VisualizationEventHandler.java:12-24](file://common/src/main/java/dev/engine_room/flywheel/impl/visualization/VisualizationEventHandler.java#L12-L24)
- [DynamicVisual.java:17-43](file://common/src/api/java/dev/engine_room/flywheel/api/visual/DynamicVisual.java#L17-L43)

章节来源
- [VisualizationManagerImpl.java:59-146](file://common/src/main/java/dev/engine_room/flywheel/impl/visualization/VisualizationManagerImpl.java#L59-L146)
- [VisualizationEventHandler.java:12-24](file://common/src/main/java/dev/engine_room/flywheel/impl/visualization/VisualizationEventHandler.java#L12-L24)

## 性能考量
- 批量化更新：尽量合并多次 Instance 更新，减少 CPU-GPU 同步开销。
- 限流策略：使用 DistanceUpdateLimiter 或 BandedPrimeLimiter 控制更新频率，避免高频抖动。
- 任务拆分：将重计算拆分为多个小 Plan，利用并行 with and，提升吞吐。
- 避免频繁分配：复用对象池，减少 GC 压力。
- 帧级与 tick 级职责分离：tick 做逻辑推进，frame 做插值与裁剪，降低单帧负担。

[本节为通用指导，无需特定文件引用]

## 故障排查指南
- 现象：tick 未执行或卡顿
  - 检查 VisualizationEventHandler.onClientTick 是否被调用。
  - 确认 VisualizationManagerImpl.tick() 中的同步标志未被错误设置。
- 现象：与帧动画冲突导致闪烁
  - 确保 TickableVisual.planTick 与 DynamicVisual.planFrame 的 Plan 不共享可变状态。
  - 使用不可变数据或并发安全容器。
- 现象：内存泄漏或资源未释放
  - 确保 Visual.delete() 被正确调用，清理 Instance 与缓冲。
- 现象：光照更新异常
  - 检查 onLightUpdate 是否正确转发至引擎与各存储。

章节来源
- [VisualizationEventHandler.java:12-24](file://common/src/main/java/dev/engine_room/flywheel/impl/visualization/VisualizationEventHandler.java#L12-L24)
- [VisualizationManagerImpl.java:245-277](file://common/src/main/java/dev/engine_room/flywheel/impl/visualization/VisualizationManagerImpl.java#L245-L277)
- [VisualizationManagerImpl.java:324-330](file://common/src/main/java/dev/engine_room/flywheel/impl/visualization/VisualizationManagerImpl.java#L324-L330)
- [Visual.java:11-25](file://common/src/api/java/dev/engine_room/flywheel/api/visual/Visual.java#L11-L25)

## 结论
TickableVisual 为 Flywheel 提供了稳定、可并行、与渲染解耦的定时更新能力。通过与 VisualizationManagerImpl 的任务编排、Plan 的组合与 TaskExecutor 的执行模型，开发者可以高效实现复杂的可视化逻辑，包括机械、红石与生物行为模拟。遵循状态管理与并发安全最佳实践，结合帧级与 tick 级职责分离，可获得高性能、低抖动的视觉效果。

[本节为总结，无需特定文件引用]

## 附录
- 常用接口与类速查
  - TickableVisual：planTick() 定义与上下文
  - DynamicVisual：planFrame() 与上下文
  - Plan：execute、then、and
  - VisualizationManagerImpl：tick、beginFrame、render、onLightUpdate
  - VisualizationEventHandler：客户端 tick 与实体事件
  - TaskExecutorImpl：syncUntil、syncWhile、syncPoint

章节来源
- [TickableVisual.java:13-33](file://common/src/api/java/dev/engine_room/flywheel/api/visual/TickableVisual.java#L13-L33)
- [DynamicVisual.java:17-43](file://common/src/api/java/dev/engine_room/flywheel/api/visual/DynamicVisual.java#L17-L43)
- [Plan.java:3-41](file://common/src/api/java/dev/engine_room/flywheel/api/task/Plan.java#L3-L41)
- [VisualizationManagerImpl.java:245-330](file://common/src/main/java/dev/engine_room/flywheel/impl/visualization/VisualizationManagerImpl.java#L245-L330)
- [VisualizationEventHandler.java:12-42](file://common/src/main/java/dev/engine_room/flywheel/impl/visualization/VisualizationEventHandler.java#L12-L42)
- [TaskExecutorImpl.java:7-41](file://common/src/main/java/dev/engine_room/flywheel/impl/task/TaskExecutorImpl.java#L7-L41)