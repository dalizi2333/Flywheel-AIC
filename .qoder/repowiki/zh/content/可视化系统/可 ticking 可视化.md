# 可 ticking 可视化

<cite>
**本文引用的文件**   
- [TickableVisual.java](file://common/src/api/java/dev/engine_room/flywheel/api/visual/TickableVisual.java)
- [VisualizationContext.java](file://common/src/api/java/dev/engine_room/flywheel/api/visualization/VisualizationContext.java)
- [TickableVisualContextImpl.java](file://common/src/main/java/dev/engine_room/flywheel/impl/visual/TickableVisualContextImpl.java)
- [DynamicVisualContextImpl.java](file://common/src/main/java/dev/engine_room/flywheel/impl/visual/DynamicVisualContextImpl.java)
- [DistanceUpdateLimiterImpl.java](file://common/src/main/java/dev/engine_room/flywheel/impl/visual/DistanceUpdateLimiterImpl.java)
- [NonLimiter.java](file://common/src/main/java/dev/engine_room/flywheel/impl/visual/NonLimiter.java)
- [BandedPrimeLimiter.java](file://common/src/main/java/dev/engine_room/flywheel/impl/visual/BandedPrimeLimiter.java)
- [VisualManagerImpl.java](file://common/src/main/java/dev/engine_room/flywheel/impl/visualization/VisualManagerImpl.java)
- [VisualizationManagerImpl.java](file://common/src/main/java/dev/engine_room/flywheel/impl/visualization/VisualizationManagerImpl.java)
- [VisualizationEventHandler.java](file://common/src/main/java/dev/engine_room/flywheel/impl/visualization/VisualizationEventHandler.java)
- [LevelRendererMixin.java](file://common/src/main/java/dev/engine_room/flywheel/impl/mixin/LevelRendererMixin.java)
- [BlockEntityMixin.java](file://common/src/main/java/dev/engine_room/flywheel/impl/mixin/visualmanage/BlockEntityMixin.java)
- [LevelChunkMixin.java](file://common/src/main/java/dev/engine_room/flywheel/impl/mixin/visualmanage/LevelChunkMixin.java)
- [SectionCompilerMixin.java](file://common/src/main/java/dev/engine_room/flywheel/impl/mixin/visualmanage/SectionCompilerMixin.java)
- [TaskExecutorImpl.java](file://common/src/main/java/dev/engine_room/flywheel/impl/task/TaskExecutorImpl.java)
- [FlwTaskExecutor.java](file://common/src/main/java/dev/engine_room/flywheel/impl/task/FlwTaskExecutor.java)
- [ParallelTaskExecutor.java](file://common/src/main/java/dev/engine_room/flywheel/impl/task/ParallelTaskExecutor.java)
- [SerialTaskExecutor.java](file://common/src/main/java/dev/engine_room/flywheel/impl/task/SerialTaskExecutor.java)
- [WaitGroup.java](file://common/src/main/java/dev/engine_room/flywheel/impl/task/WaitGroup.java)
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
本文件面向 Flywheel 的“可 ticking 可视化”子系统，系统性阐述 TickableVisual 接口的设计理念与使用方式，解释游戏刻驱动的更新机制与时间管理策略，并详细说明可 ticking 可视化上下文的实现：包括更新调度、线程安全与性能优化。文档还覆盖典型使用场景（动画效果、状态管理与逻辑更新），并提供完整示例路径以指导如何实现高效的可 ticking 可视化对象，包含更新频率控制与资源管理最佳实践。

## 项目结构
围绕可 ticking 可视化的代码主要分布在以下模块与包中：
- API 层：定义 TickableVisual 接口与 VisualizationContext 等抽象契约
- 实现层：提供 TickableVisualContextImpl、各类 Limiter、任务执行器与可视化管理器实现
- Mixin 层：将可视化系统接入渲染管线与区块编译流程
- 任务层：提供串行/并行任务执行与等待组，支撑并发更新

```mermaid
graph TB
subgraph "API"
TV["TickableVisual"]
VC["VisualizationContext"]
end
subgraph "实现"
TVCtx["TickableVisualContextImpl"]
DynCtx["DynamicVisualContextImpl"]
LimD["DistanceUpdateLimiterImpl"]
LimN["NonLimiter"]
LimP["BandedPrimeLimiter"]
VMgr["VisualManagerImpl"]
VMgrI["VisualizationManagerImpl"]
VEH["VisualizationEventHandler"]
end
subgraph "Mixins"
LRM["LevelRendererMixin"]
BEM["BlockEntityMixin"]
LCM["LevelChunkMixin"]
SCM["SectionCompilerMixin"]
end
subgraph "任务"
TExec["TaskExecutorImpl"]
FTE["FlwTaskExecutor"]
PTE["ParallelTaskExecutor"]
STE["SerialTaskExecutor"]
WG["WaitGroup"]
end
TV --> TVCtx
VC --> TVCtx
TVCtx --> LimD
TVCtx --> LimN
TVCtx --> LimP
VMgr --> TVCtx
VMgrI --> VMgr
VEH --> VMgr
LRM --> VEH
BEM --> VMgr
LCM --> VMgr
SCM --> VMgr
TVCtx --> TExec
TExec --> FTE
FTE --> PTE
FTE --> STE
PTE --> WG
```

图表来源
- [TickableVisual.java](file://common/src/api/java/dev/engine_room/flywheel/api/visual/TickableVisual.java)
- [VisualizationContext.java](file://common/src/api/java/dev/engine_room/flywheel/api/visualization/VisualizationContext.java)
- [TickableVisualContextImpl.java](file://common/src/main/java/dev/engine_room/flywheel/impl/visual/TickableVisualContextImpl.java)
- [DynamicVisualContextImpl.java](file://common/src/main/java/dev/engine_room/flywheel/impl/visual/DynamicVisualContextImpl.java)
- [DistanceUpdateLimiterImpl.java](file://common/src/main/java/dev/engine_room/flywheel/impl/visual/DistanceUpdateLimiterImpl.java)
- [NonLimiter.java](file://common/src/main/java/dev/engine_room/flywheel/impl/visual/NonLimiter.java)
- [BandedPrimeLimiter.java](file://common/src/main/java/dev/engine_room/flywheel/impl/visual/BandedPrimeLimiter.java)
- [VisualManagerImpl.java](file://common/src/main/java/dev/engine_room/flywheel/impl/visualization/VisualManagerImpl.java)
- [VisualizationManagerImpl.java](file://common/src/main/java/dev/engine_room/flywheel/impl/visualization/VisualizationManagerImpl.java)
- [VisualizationEventHandler.java](file://common/src/main/java/dev/engine_room/flywheel/impl/visualization/VisualizationEventHandler.java)
- [LevelRendererMixin.java](file://common/src/main/java/dev/engine_room/flywheel/impl/mixin/LevelRendererMixin.java)
- [BlockEntityMixin.java](file://common/src/main/java/dev/engine_room/flywheel/impl/mixin/visualmanage/BlockEntityMixin.java)
- [LevelChunkMixin.java](file://common/src/main/java/dev/engine_room/flywheel/impl/mixin/visualmanage/LevelChunkMixin.java)
- [SectionCompilerMixin.java](file://common/src/main/java/dev/engine_room/flywheel/impl/mixin/visualmanage/SectionCompilerMixin.java)
- [TaskExecutorImpl.java](file://common/src/main/java/dev/engine_room/flywheel/impl/task/TaskExecutorImpl.java)
- [FlwTaskExecutor.java](file://common/src/main/java/dev/engine_room/flywheel/impl/task/FlwTaskExecutor.java)
- [ParallelTaskExecutor.java](file://common/src/main/java/dev/engine_room/flywheel/impl/task/ParallelTaskExecutor.java)
- [SerialTaskExecutor.java](file://common/src/main/java/dev/engine_room/flywheel/impl/task/SerialTaskExecutor.java)
- [WaitGroup.java](file://common/src/main/java/dev/engine_room/flywheel/impl/task/WaitGroup.java)

章节来源
- [TickableVisual.java](file://common/src/api/java/dev/engine_room/flywheel/api/visual/TickableVisual.java)
- [VisualizationContext.java](file://common/src/api/java/dev/engine_room/flywheel/api/visualization/VisualizationContext.java)
- [TickableVisualContextImpl.java](file://common/src/main/java/dev/engine_room/flywheel/impl/visual/TickableVisualContextImpl.java)
- [VisualManagerImpl.java](file://common/src/main/java/dev/engine_room/flywheel/impl/visualization/VisualManagerImpl.java)
- [VisualizationManagerImpl.java](file://common/src/main/java/dev/engine_room/flywheel/impl/visualization/VisualizationManagerImpl.java)
- [VisualizationEventHandler.java](file://common/src/main/java/dev/engine_room/flywheel/impl/visualization/VisualizationEventHandler.java)
- [LevelRendererMixin.java](file://common/src/main/java/dev/engine_room/flywheel/impl/mixin/LevelRendererMixin.java)
- [BlockEntityMixin.java](file://common/src/main/java/dev/engine_room/flywheel/impl/mixin/visualmanage/BlockEntityMixin.java)
- [LevelChunkMixin.java](file://common/src/main/java/dev/engine_room/flywheel/impl/mixin/visualmanage/LevelChunkMixin.java)
- [SectionCompilerMixin.java](file://common/src/main/java/dev/engine_room/flywheel/impl/mixin/visualmanage/SectionCompilerMixin.java)
- [TaskExecutorImpl.java](file://common/src/main/java/dev/engine_room/flywheel/impl/task/TaskExecutorImpl.java)
- [FlwTaskExecutor.java](file://common/src/main/java/dev/engine_room/flywheel/impl/task/FlwTaskExecutor.java)
- [ParallelTaskExecutor.java](file://common/src/main/java/dev/engine_room/flywheel/impl/task/ParallelTaskExecutor.java)
- [SerialTaskExecutor.java](file://common/src/main/java/dev/engine_room/flywheel/impl/task/SerialTaskExecutor.java)
- [WaitGroup.java](file://common/src/main/java/dev/engine_room/flywheel/impl/task/WaitGroup.java)

## 核心组件
- TickableVisual：定义可 ticking 可视化的最小接口，用于在游戏刻驱动下执行增量更新（如动画帧推进、状态机步进）。
- VisualizationContext：可视化上下文抽象，提供时间、世界状态、渲染相关信息的访问能力。
- TickableVisualContextImpl：具体上下文实现，封装 tick 调度、时间累积、节流策略与线程边界约束。
- Limiter 系列：DistanceUpdateLimiterImpl、NonLimiter、BandedPrimeLimiter，用于按距离或周期限制更新频率，降低开销。
- VisualManagerImpl / VisualizationManagerImpl：可视化管理器，负责注册、生命周期、批量调度与事件分发。
- 任务执行器：TaskExecutorImpl、FlwTaskExecutor、ParallelTaskExecutor、SerialTaskExecutor、WaitGroup，提供并发更新与同步屏障。

章节来源
- [TickableVisual.java](file://common/src/api/java/dev/engine_room/flywheel/api/visual/TickableVisual.java)
- [VisualizationContext.java](file://common/src/api/java/dev/engine_room/flywheel/api/visualization/VisualizationContext.java)
- [TickableVisualContextImpl.java](file://common/src/main/java/dev/engine_room/flywheel/impl/visual/TickableVisualContextImpl.java)
- [DistanceUpdateLimiterImpl.java](file://common/src/main/java/dev/engine_room/flywheel/impl/visual/DistanceUpdateLimiterImpl.java)
- [NonLimiter.java](file://common/src/main/java/dev/engine_room/flywheel/impl/visual/NonLimiter.java)
- [BandedPrimeLimiter.java](file://common/src/main/java/dev/engine_room/flywheel/impl/visual/BandedPrimeLimiter.java)
- [VisualManagerImpl.java](file://common/src/main/java/dev/engine_room/flywheel/impl/visualization/VisualManagerImpl.java)
- [VisualizationManagerImpl.java](file://common/src/main/java/dev/engine_room/flywheel/impl/visualization/VisualizationManagerImpl.java)
- [TaskExecutorImpl.java](file://common/src/main/java/dev/engine_room/flywheel/impl/task/TaskExecutorImpl.java)
- [FlwTaskExecutor.java](file://common/src/main/java/dev/engine_room/flywheel/impl/task/FlwTaskExecutor.java)
- [ParallelTaskExecutor.java](file://common/src/main/java/dev/engine_room/flywheel/impl/task/ParallelTaskExecutor.java)
- [SerialTaskExecutor.java](file://common/src/main/java/dev/engine_room/flywheel/impl/task/SerialTaskExecutor.java)
- [WaitGroup.java](file://common/src/main/java/dev/engine_room/flywheel/impl/task/WaitGroup.java)

## 架构总览
可 ticking 可视化系统的整体调用链从渲染主循环注入，经 Mixin 拦截后交由可视化事件处理器，再由管理器分发给各可视对象的上下文实现，最终通过任务执行器在合适的线程上执行 tick 更新。

```mermaid
sequenceDiagram
participant MC as "主循环/渲染线程"
participant LRM as "LevelRendererMixin"
participant VEH as "VisualizationEventHandler"
participant VM as "VisualManagerImpl"
participant TVC as "TickableVisualContextImpl"
participant TE as "TaskExecutorImpl"
participant TV as "TickableVisual(用户实现)"
MC->>LRM : 每帧回调
LRM->>VEH : 触发可视化事件
VEH->>VM : 收集待更新的可视对象
VM->>TVC : 为每个对象创建/复用上下文
TVC->>TE : 提交tick任务(可能延迟/限频)
TE-->>TVC : 任务完成信号
TVC->>TV : 调用tick方法(动画/状态/逻辑)
TV-->>TVC : 返回更新结果
TVC-->>VM : 标记需要重绘/数据刷新
VM-->>VEH : 汇总变更
VEH-->>MC : 进入下一渲染阶段
```

图表来源
- [LevelRendererMixin.java](file://common/src/main/java/dev/engine_room/flywheel/impl/mixin/LevelRendererMixin.java)
- [VisualizationEventHandler.java](file://common/src/main/java/dev/engine_room/flywheel/impl/visualization/VisualizationEventHandler.java)
- [VisualManagerImpl.java](file://common/src/main/java/dev/engine_room/flywheel/impl/visualization/VisualManagerImpl.java)
- [TickableVisualContextImpl.java](file://common/src/main/java/dev/engine_room/flywheel/impl/visual/TickableVisualContextImpl.java)
- [TaskExecutorImpl.java](file://common/src/main/java/dev/engine_room/flywheel/impl/task/TaskExecutorImpl.java)
- [TickableVisual.java](file://common/src/api/java/dev/engine_room/flywheel/api/visual/TickableVisual.java)

## 详细组件分析

### TickableVisual 接口设计
- 设计理念：将“可见性”与“可更新性”解耦。TickableVisual 仅暴露 tick 入口，由上下文决定何时、以何种频率调用，避免在渲染线程直接执行耗时逻辑。
- 时间管理：上下文维护累计时间与步长，支持固定步长或自适应步长策略，确保动画平滑与确定性。
- 线程模型：tick 可在渲染线程或工作线程执行，取决于任务执行器配置；上下文需保证对共享状态的读写安全。

章节来源
- [TickableVisual.java](file://common/src/api/java/dev/engine_room/flywheel/api/visual/TickableVisual.java)
- [VisualizationContext.java](file://common/src/api/java/dev/engine_room/flywheel/api/visualization/VisualizationContext.java)
- [TickableVisualContextImpl.java](file://common/src/main/java/dev/engine_room/flywheel/impl/visual/TickableVisualContextImpl.java)

### 可 ticking 可视化上下文实现
- TickableVisualContextImpl：封装 tick 调度、时间累积、节流与重试逻辑；对外提供统一的 tick 入口与状态查询。
- DynamicVisualContextImpl：动态可视上下文，侧重实例化、批量更新与内存池交互，适合大量相似对象的批处理。
- Limiter 策略：
  - DistanceUpdateLimiterImpl：根据对象与相机距离动态调整更新频率，远距离降低 tick 频率。
  - NonLimiter：无限制模式，适用于关键对象或调试。
  - BandedPrimeLimiter：基于质数间隔的周期性限频，减少抖动与同步热点。

```mermaid
classDiagram
class TickableVisual {
+tick(context) void
}
class VisualizationContext {
+getTime() float
+getDelta() float
+isOnRenderThread() bool
}
class TickableVisualContextImpl {
-accumulator float
-limiter Limiter
-executor TaskExecutor
+tick() void
+scheduleTick() void
+shouldUpdate() bool
}
class DynamicVisualContextImpl {
+batchUpdate() void
+reclaimResources() void
}
class DistanceUpdateLimiterImpl {
+shouldTick(distance) bool
}
class NonLimiter {
+shouldTick() bool
}
class BandedPrimeLimiter {
+shouldTick(frameCount) bool
}
class TaskExecutorImpl {
+execute(task) void
+awaitAll() void
}
TickableVisualContextImpl --> TickableVisual : "调用"
TickableVisualContextImpl --> VisualizationContext : "读取时间/环境"
TickableVisualContextImpl --> DistanceUpdateLimiterImpl : "可选限频"
TickableVisualContextImpl --> NonLimiter : "可选限频"
TickableVisualContextImpl --> BandedPrimeLimiter : "可选限频"
TickableVisualContextImpl --> TaskExecutorImpl : "调度"
DynamicVisualContextImpl <|-- TickableVisualContextImpl : "扩展"
```

图表来源
- [TickableVisual.java](file://common/src/api/java/dev/engine_room/flywheel/api/visual/TickableVisual.java)
- [VisualizationContext.java](file://common/src/api/java/dev/engine_room/flywheel/api/visualization/VisualizationContext.java)
- [TickableVisualContextImpl.java](file://common/src/main/java/dev/engine_room/flywheel/impl/visual/TickableVisualContextImpl.java)
- [DynamicVisualContextImpl.java](file://common/src/main/java/dev/engine_room/flywheel/impl/visual/DynamicVisualContextImpl.java)
- [DistanceUpdateLimiterImpl.java](file://common/src/main/java/dev/engine_room/flywheel/impl/visual/DistanceUpdateLimiterImpl.java)
- [NonLimiter.java](file://common/src/main/java/dev/engine_room/flywheel/impl/visual/NonLimiter.java)
- [BandedPrimeLimiter.java](file://common/src/main/java/dev/engine_room/flywheel/impl/visual/BandedPrimeLimiter.java)
- [TaskExecutorImpl.java](file://common/src/main/java/dev/engine_room/flywheel/impl/task/TaskExecutorImpl.java)

章节来源
- [TickableVisualContextImpl.java](file://common/src/main/java/dev/engine_room/flywheel/impl/visual/TickableVisualContextImpl.java)
- [DynamicVisualContextImpl.java](file://common/src/main/java/dev/engine_room/flywheel/impl/visual/DynamicVisualContextImpl.java)
- [DistanceUpdateLimiterImpl.java](file://common/src/main/java/dev/engine_room/flywheel/impl/visual/DistanceUpdateLimiterImpl.java)
- [NonLimiter.java](file://common/src/main/java/dev/engine_room/flywheel/impl/visual/NonLimiter.java)
- [BandedPrimeLimiter.java](file://common/src/main/java/dev/engine_room/flywheel/impl/visual/BandedPrimeLimiter.java)
- [TaskExecutorImpl.java](file://common/src/main/java/dev/engine_room/flywheel/impl/task/TaskExecutorImpl.java)

### 更新调度与线程安全
- 调度入口：VisualizationEventHandler 接收来自渲染线程的事件，聚合需要 tick 的对象列表。
- 任务执行：TaskExecutorImpl 将 tick 任务派发至 FlwTaskExecutor，后者可选择 ParallelTaskExecutor（多线程）或 SerialTaskExecutor（单线程）。
- 同步屏障：WaitGroup 用于等待所有子任务完成，确保一致性后再进入渲染阶段。
- 线程安全：上下文内部使用原子变量或锁保护共享状态；避免在 tick 中分配大对象，尽量复用缓冲区。

```mermaid
flowchart TD
Start(["开始"]) --> Collect["收集待tick对象"]
Collect --> Schedule{"是否启用并行?"}
Schedule --> |是| Par["ParallelTaskExecutor 分发任务"]
Schedule --> |否| Ser["SerialTaskExecutor 顺序执行"]
Par --> Wait["WaitGroup 等待完成"]
Ser --> Wait
Wait --> Validate{"全部成功?"}
Validate --> |是| Render["进入渲染阶段"]
Validate --> |否| HandleErr["记录错误/回滚状态"]
HandleErr --> Render
Render --> End(["结束"])
```

图表来源
- [VisualizationEventHandler.java](file://common/src/main/java/dev/engine_room/flywheel/impl/visualization/VisualizationEventHandler.java)
- [TaskExecutorImpl.java](file://common/src/main/java/dev/engine_room/flywheel/impl/task/TaskExecutorImpl.java)
- [FlwTaskExecutor.java](file://common/src/main/java/dev/engine_room/flywheel/impl/task/FlwTaskExecutor.java)
- [ParallelTaskExecutor.java](file://common/src/main/java/dev/engine_room/flywheel/impl/task/ParallelTaskExecutor.java)
- [SerialTaskExecutor.java](file://common/src/main/java/dev/engine_room/flywheel/impl/task/SerialTaskExecutor.java)
- [WaitGroup.java](file://common/src/main/java/dev/engine_room/flywheel/impl/task/WaitGroup.java)

章节来源
- [VisualizationEventHandler.java](file://common/src/main/java/dev/engine_room/flywheel/impl/visualization/VisualizationEventHandler.java)
- [TaskExecutorImpl.java](file://common/src/main/java/dev/engine_room/flywheel/impl/task/TaskExecutorImpl.java)
- [FlwTaskExecutor.java](file://common/src/main/java/dev/engine_room/flywheel/impl/task/FlwTaskExecutor.java)
- [ParallelTaskExecutor.java](file://common/src/main/java/dev/engine_room/flywheel/impl/task/ParallelTaskExecutor.java)
- [SerialTaskExecutor.java](file://common/src/main/java/dev/engine_room/flywheel/impl/task/SerialTaskExecutor.java)
- [WaitGroup.java](file://common/src/main/java/dev/engine_room/flywheel/impl/task/WaitGroup.java)

### 与渲染管线的集成点
- LevelRendererMixin：在渲染主循环中触发可视化事件，确保 tick 与渲染帧对齐。
- BlockEntityMixin / LevelChunkMixin / SectionCompilerMixin：在区块加载、块实体更新与段编译时，通知可视化管理器进行增量更新或重建。

章节来源
- [LevelRendererMixin.java](file://common/src/main/java/dev/engine_room/flywheel/impl/mixin/LevelRendererMixin.java)
- [BlockEntityMixin.java](file://common/src/main/java/dev/engine_room/flywheel/impl/mixin/visualmanage/BlockEntityMixin.java)
- [LevelChunkMixin.java](file://common/src/main/java/dev/engine_room/flywheel/impl/mixin/visualmanage/LevelChunkMixin.java)
- [SectionCompilerMixin.java](file://common/src/main/java/dev/engine_room/flywheel/impl/mixin/visualmanage/SectionCompilerMixin.java)

### 使用场景与示例
- 动画效果：在 TickableVisual.tick 中推进动画帧，结合 VisualizationContext.getTime 计算插值参数。
- 状态管理：维护有限状态机，依据输入事件或外部条件切换状态，并在 tick 中执行状态逻辑。
- 逻辑更新：对粒子、特效、物理近似等进行轻量级步进，必要时通过 Limiter 降低频率。
- 高效实现要点：
  - 使用 Limiter 控制更新频率，避免每帧都执行昂贵操作。
  - 复用缓冲与对象，减少 GC 压力。
  - 将 I/O 或重型计算放入工作线程，通过上下文提供的异步接口提交任务。
  - 在 tick 中只更新必要状态，渲染所需数据通过批量写入统一缓冲区。

章节来源
- [TickableVisual.java](file://common/src/api/java/dev/engine_room/flywheel/api/visual/TickableVisual.java)
- [VisualizationContext.java](file://common/src/api/java/dev/engine_room/flywheel/api/visualization/VisualizationContext.java)
- [TickableVisualContextImpl.java](file://common/src/main/java/dev/engine_room/flywheel/impl/visual/TickableVisualContextImpl.java)
- [DistanceUpdateLimiterImpl.java](file://common/src/main/java/dev/engine_room/flywheel/impl/visual/DistanceUpdateLimiterImpl.java)
- [BandedPrimeLimiter.java](file://common/src/main/java/dev/engine_room/flywheel/impl/visual/BandedPrimeLimiter.java)

## 依赖关系分析
- 松耦合设计：TickableVisual 与上下文解耦，上下文与任务执行器解耦，便于替换实现与测试。
- 直接依赖：
  - TickableVisualContextImpl 依赖 Limiter 与 TaskExecutorImpl
  - VisualManagerImpl 依赖 VisualizationEventHandler 与各 Limiter
- 间接依赖：
  - Mixin 层依赖管理器与上下文，但不直接持有业务对象
  - 任务执行器依赖 WaitGroup 进行同步

```mermaid
graph LR
TV["TickableVisual"] --> TVC["TickableVisualContextImpl"]
TVC --> Lim["Limiter(多种实现)"]
TVC --> TE["TaskExecutorImpl"]
VM["VisualManagerImpl"] --> VEH["VisualizationEventHandler"]
VEH --> VM
LRM["LevelRendererMixin"] --> VEH
BEM["BlockEntityMixin"] --> VM
LCM["LevelChunkMixin"] --> VM
SCM["SectionCompilerMixin"] --> VM
TE --> FTE["FlwTaskExecutor"]
FTE --> PTE["ParallelTaskExecutor"]
FTE --> STE["SerialTaskExecutor"]
PTE --> WG["WaitGroup"]
```

图表来源
- [TickableVisual.java](file://common/src/api/java/dev/engine_room/flywheel/api/visual/TickableVisual.java)
- [TickableVisualContextImpl.java](file://common/src/main/java/dev/engine_room/flywheel/impl/visual/TickableVisualContextImpl.java)
- [DistanceUpdateLimiterImpl.java](file://common/src/main/java/dev/engine_room/flywheel/impl/visual/DistanceUpdateLimiterImpl.java)
- [NonLimiter.java](file://common/src/main/java/dev/engine_room/flywheel/impl/visual/NonLimiter.java)
- [BandedPrimeLimiter.java](file://common/src/main/java/dev/engine_room/flywheel/impl/visual/BandedPrimeLimiter.java)
- [TaskExecutorImpl.java](file://common/src/main/java/dev/engine_room/flywheel/impl/task/TaskExecutorImpl.java)
- [FlwTaskExecutor.java](file://common/src/main/java/dev/engine_room/flywheel/impl/task/FlwTaskExecutor.java)
- [ParallelTaskExecutor.java](file://common/src/main/java/dev/engine_room/flywheel/impl/task/ParallelTaskExecutor.java)
- [SerialTaskExecutor.java](file://common/src/main/java/dev/engine_room/flywheel/impl/task/SerialTaskExecutor.java)
- [WaitGroup.java](file://common/src/main/java/dev/engine_room/flywheel/impl/task/WaitGroup.java)
- [VisualManagerImpl.java](file://common/src/main/java/dev/engine_room/flywheel/impl/visualization/VisualManagerImpl.java)
- [VisualizationEventHandler.java](file://common/src/main/java/dev/engine_room/flywheel/impl/visualization/VisualizationEventHandler.java)
- [LevelRendererMixin.java](file://common/src/main/java/dev/engine_room/flywheel/impl/mixin/LevelRendererMixin.java)
- [BlockEntityMixin.java](file://common/src/main/java/dev/engine_room/flywheel/impl/mixin/visualmanage/BlockEntityMixin.java)
- [LevelChunkMixin.java](file://common/src/main/java/dev/engine_room/flywheel/impl/mixin/visualmanage/LevelChunkMixin.java)
- [SectionCompilerMixin.java](file://common/src/main/java/dev/engine_room/flywheel/impl/mixin/visualmanage/SectionCompilerMixin.java)

章节来源
- [VisualManagerImpl.java](file://common/src/main/java/dev/engine_room/flywheel/impl/visualization/VisualManagerImpl.java)
- [VisualizationManagerImpl.java](file://common/src/main/java/dev/engine_room/flywheel/impl/visualization/VisualizationManagerImpl.java)
- [VisualizationEventHandler.java](file://common/src/main/java/dev/engine_room/flywheel/impl/visualization/VisualizationEventHandler.java)
- [TickableVisualContextImpl.java](file://common/src/main/java/dev/engine_room/flywheel/impl/visual/TickableVisualContextImpl.java)
- [TaskExecutorImpl.java](file://common/src/main/java/dev/engine_room/flywheel/impl/task/TaskExecutorImpl.java)
- [FlwTaskExecutor.java](file://common/src/main/java/dev/engine_room/flywheel/impl/task/FlwTaskExecutor.java)
- [ParallelTaskExecutor.java](file://common/src/main/java/dev/engine_room/flywheel/impl/task/ParallelTaskExecutor.java)
- [SerialTaskExecutor.java](file://common/src/main/java/dev/engine_room/flywheel/impl/task/SerialTaskExecutor.java)
- [WaitGroup.java](file://common/src/main/java/dev/engine_room/flywheel/impl/task/WaitGroup.java)

## 性能考量
- 更新频率控制：优先使用 DistanceUpdateLimiterImpl 与 BandedPrimeLimiter 降低不必要的 tick 调用，避免 CPU 热点。
- 批处理与内存复用：DynamicVisualContextImpl 支持批量更新与对象回收，减少分配与同步开销。
- 并发与同步：合理选择 ParallelTaskExecutor 或 SerialTaskExecutor；使用 WaitGroup 确保一致性，避免过度竞争。
- 渲染线程隔离：避免在渲染线程执行阻塞操作；将重型计算卸载到工作线程并通过上下文接口回写结果。
- 资源管理：在 tick 中避免创建临时大对象，使用预分配缓冲与池化技术；及时释放不再使用的资源。

[本节为通用性能建议，不直接分析具体文件]

## 故障排查指南
- 常见问题
  - 动画卡顿：检查 Limiter 配置是否过严；确认 tick 中是否存在阻塞或频繁分配。
  - 线程安全问题：确保共享状态通过原子或锁保护；避免跨线程直接访问未同步的数据。
  - 更新不同步：确认 WaitGroup 正确等待所有任务完成；检查异常路径是否提前退出。
  - 性能退化：评估 Limiter 策略；考虑将复杂逻辑拆分到后台任务。
- 定位步骤
  - 启用调试日志，观察 VisualizationEventHandler 的收集与分发过程。
  - 检查 TaskExecutorImpl 的任务队列长度与执行耗时。
  - 验证 Limiter.shouldTick 的返回值是否符合预期。
  - 使用 Profiler 定位热点函数与 GC 压力。

章节来源
- [VisualizationEventHandler.java](file://common/src/main/java/dev/engine_room/flywheel/impl/visualization/VisualizationEventHandler.java)
- [TaskExecutorImpl.java](file://common/src/main/java/dev/engine_room/flywheel/impl/task/TaskExecutorImpl.java)
- [DistanceUpdateLimiterImpl.java](file://common/src/main/java/dev/engine_room/flywheel/impl/visual/DistanceUpdateLimiterImpl.java)
- [BandedPrimeLimiter.java](file://common/src/main/java/dev/engine_room/flywheel/impl/visual/BandedPrimeLimiter.java)
- [WaitGroup.java](file://common/src/main/java/dev/engine_room/flywheel/impl/task/WaitGroup.java)

## 结论
Flywheel 的可 ticking 可视化系统通过清晰的接口设计与灵活的上下文实现，将游戏刻驱动的更新与渲染解耦，提供了高效的调度、线程安全与性能优化手段。借助 Limiter 与任务执行器，开发者可以按需控制更新频率与并发度，在保证视觉效果的同时最大化性能。遵循本文的最佳实践与示例路径，可实现稳定、可扩展且高性能的可 ticking 可视化对象。

[本节为总结性内容，不直接分析具体文件]

## 附录
- 快速上手清单
  - 实现 TickableVisual 接口，仅在 tick 中执行轻量更新
  - 选择合适的 Limiter，避免每帧都执行昂贵逻辑
  - 使用 TaskExecutorImpl 提交后台任务，避免阻塞渲染线程
  - 在 DynamicVisualContextImpl 中进行批量更新与资源回收
  - 通过 VisualizationContext 获取时间与状态信息，确保确定性更新
- 参考文件路径
  - 接口与上下文：[TickableVisual.java](file://common/src/api/java/dev/engine_room/flywheel/api/visual/TickableVisual.java)、[VisualizationContext.java](file://common/src/api/java/dev/engine_room/flywheel/api/visualization/VisualizationContext.java)、[TickableVisualContextImpl.java](file://common/src/main/java/dev/engine_room/flywheel/impl/visual/TickableVisualContextImpl.java)
  - 限频策略：[DistanceUpdateLimiterImpl.java](file://common/src/main/java/dev/engine_room/flywheel/impl/visual/DistanceUpdateLimiterImpl.java)、[NonLimiter.java](file://common/src/main/java/dev/engine_room/flywheel/impl/visual/NonLimiter.java)、[BandedPrimeLimiter.java](file://common/src/main/java/dev/engine_room/flywheel/impl/visual/BandedPrimeLimiter.java)
  - 调度与同步：[TaskExecutorImpl.java](file://common/src/main/java/dev/engine_room/flywheel/impl/task/TaskExecutorImpl.java)、[FlwTaskExecutor.java](file://common/src/main/java/dev/engine_room/flywheel/impl/task/FlwTaskExecutor.java)、[ParallelTaskExecutor.java](file://common/src/main/java/dev/engine_room/flywheel/impl/task/ParallelTaskExecutor.java)、[SerialTaskExecutor.java](file://common/src/main/java/dev/engine_room/flywheel/impl/task/SerialTaskExecutor.java)、[WaitGroup.java](file://common/src/main/java/dev/engine_room/flywheel/impl/task/WaitGroup.java)
  - 管理器与事件：[VisualManagerImpl.java](file://common/src/main/java/dev/engine_room/flywheel/impl/visualization/VisualManagerImpl.java)、[VisualizationManagerImpl.java](file://common/src/main/java/dev/engine_room/flywheel/impl/visualization/VisualizationManagerImpl.java)、[VisualizationEventHandler.java](file://common/src/main/java/dev/engine_room/flywheel/impl/visualization/VisualizationEventHandler.java)
  - 集成点：[LevelRendererMixin.java](file://common/src/main/java/dev/engine_room/flywheel/impl/mixin/LevelRendererMixin.java)、[BlockEntityMixin.java](file://common/src/main/java/dev/engine_room/flywheel/impl/mixin/visualmanage/BlockEntityMixin.java)、[LevelChunkMixin.java](file://common/src/main/java/dev/engine_room/flywheel/impl/mixin/visualmanage/LevelChunkMixin.java)、[SectionCompilerMixin.java](file://common/src/main/java/dev/engine_room/flywheel/impl/mixin/visualmanage/SectionCompilerMixin.java)

[本节为附录与参考，不直接分析具体文件]