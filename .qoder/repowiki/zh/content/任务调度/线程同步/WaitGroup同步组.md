# WaitGroup同步组

<cite>
**本文引用的文件**   
- [WaitGroup.java](file://common/src/main/java/dev/engine_room/flywheel/impl/task/WaitGroup.java)
- [ThreadGroupNotifier.java](file://common/src/main/java/dev/engine_room/flywheel/impl/task/ThreadGroupNotifier.java)
- [ParallelTaskExecutor.java](file://common/src/main/java/dev/engine_room/flywheel/impl/task/ParallelTaskExecutor.java)
- [SerialTaskExecutor.java](file://common/src/main/java/dev/engine_room/flywheel/impl/task/SerialTaskExecutor.java)
- [FlwTaskExecutor.java](file://common/src/main/java/dev/engine_room/flywheel/impl/task/FlwTaskExecutor.java)
- [TaskExecutorImpl.java](file://common/src/main/java/dev/engine_room/flywheel/impl/task/TaskExecutorImpl.java)
- [PlanExecutionTest.java](file://common/src/test/java/dev/engine_room/flywheel/impl/task/PlanExecutionTest.java)
- [WaitGroupTest.java](file://common/src/test/java/dev/engine_room/flywheel/impl/task/WaitGroupTest.java)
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
10. [附录：API参考与示例](#附录api参考与示例)

## 简介
本技术文档聚焦于Flywheel中的WaitGroup同步组件，系统性阐述其实现原理与使用方式。内容涵盖任务计数管理、线程等待机制、状态同步策略，以及在多线程渲染管线中协调并发任务的实践模式。文档提供完整的API参考（countUp、countDown、await等），并给出在复杂渲染管线中使用WaitGroup进行任务同步的实际示例与最佳实践。

## 项目结构
WaitGroup位于任务执行子系统内，与任务执行器、线程通知器等组件协同工作，用于在多任务并行执行时保证“所有子任务完成后再继续”的语义。关键文件分布如下：
- 同步原语：WaitGroup
- 线程通知：ThreadGroupNotifier
- 任务执行器：ParallelTaskExecutor、SerialTaskExecutor、FlwTaskExecutor、TaskExecutorImpl
- 测试用例：WaitGroupTest、PlanExecutionTest

```mermaid
graph TB
subgraph "任务执行子系统"
WG["WaitGroup"]
TGN["ThreadGroupNotifier"]
PTE["ParallelTaskExecutor"]
STE["SerialTaskExecutor"]
FTE["FlwTaskExecutor"]
TEI["TaskExecutorImpl"]
end
WG --> TGN
PTE --> WG
STE --> WG
FTE --> PTE
FTE --> STE
TEI --> FTE
```

图表来源
- [WaitGroup.java](file://common/src/main/java/dev/engine_room/flywheel/impl/task/WaitGroup.java)
- [ThreadGroupNotifier.java](file://common/src/main/java/dev/engine_room/flywheel/impl/task/ThreadGroupNotifier.java)
- [ParallelTaskExecutor.java](file://common/src/main/java/dev/engine_room/flywheel/impl/task/ParallelTaskExecutor.java)
- [SerialTaskExecutor.java](file://common/src/main/java/dev/engine_room/flywheel/impl/task/SerialTaskExecutor.java)
- [FlwTaskExecutor.java](file://common/src/main/java/dev/engine_room/flywheel/impl/task/FlwTaskExecutor.java)
- [TaskExecutorImpl.java](file://common/src/main/java/dev/engine_room/flywheel/impl/task/TaskExecutorImpl.java)

章节来源
- [WaitGroup.java](file://common/src/main/java/dev/engine_room/flywheel/impl/task/WaitGroup.java)
- [ThreadGroupNotifier.java](file://common/src/main/java/dev/engine_room/flywheel/impl/task/ThreadGroupNotifier.java)
- [ParallelTaskExecutor.java](file://common/src/main/java/dev/engine_room/flywheel/impl/task/ParallelTaskExecutor.java)
- [SerialTaskExecutor.java](file://common/src/main/java/dev/engine_room/flywheel/impl/task/SerialTaskExecutor.java)
- [FlwTaskExecutor.java](file://common/src/main/java/dev/engine_room/flywheel/impl/task/FlwTaskExecutor.java)
- [TaskExecutorImpl.java](file://common/src/main/java/dev/engine_room/flywheel/impl/task/TaskExecutorImpl.java)

## 核心组件
- WaitGroup：维护任务计数与等待队列，提供countUp、countDown、await等接口，确保“计数归零后唤醒等待者”。
- ThreadGroupNotifier：负责线程间通知与唤醒，配合WaitGroup实现高效的等待/通知机制。
- ParallelTaskExecutor：并行任务执行器，将任务分发到多个工作线程，并在必要时与WaitGroup协作以同步阶段边界。
- SerialTaskExecutor：串行任务执行器，按顺序执行任务，可与WaitGroup组合形成更复杂的调度图。
- FlwTaskExecutor与TaskExecutorImpl：高层任务执行入口，封装底层执行器选择与生命周期管理。

章节来源
- [WaitGroup.java](file://common/src/main/java/dev/engine_room/flywheel/impl/task/WaitGroup.java)
- [ThreadGroupNotifier.java](file://common/src/main/java/dev/engine_room/flywheel/impl/task/ThreadGroupNotifier.java)
- [ParallelTaskExecutor.java](file://common/src/main/java/dev/engine_room/flywheel/impl/task/ParallelTaskExecutor.java)
- [SerialTaskExecutor.java](file://common/src/main/java/dev/engine_room/flywheel/impl/task/SerialTaskExecutor.java)
- [FlwTaskExecutor.java](file://common/src/main/java/dev/engine_room/flywheel/impl/task/FlwTaskExecutor.java)
- [TaskExecutorImpl.java](file://common/src/main/java/dev/engine_room/flywheel/impl/task/TaskExecutorImpl.java)

## 架构总览
WaitGroup作为同步屏障，嵌入到任务执行器的生命周期中。典型流程如下：
- 启动阶段：执行器创建或复用WaitGroup实例，准备接收子任务计数。
- 提交阶段：每个子任务开始前调用countUp增加待完成任务数。
- 执行阶段：子任务在工作线程中执行，完成后调用countDown减少计数。
- 同步阶段：主线程或调度线程调用await阻塞，直到计数归零并被唤醒。
- 清理阶段：WaitGroup重置或释放内部资源，供下一帧或下一阶段复用。

```mermaid
sequenceDiagram
participant Main as "主线程/调度器"
participant Exec as "任务执行器"
participant WG as "WaitGroup"
participant Worker as "工作线程"
Main->>Exec : "提交一批子任务"
loop 对每个子任务
Exec->>WG : "countUp()"
Exec->>Worker : "派发任务"
end
Main->>WG : "await()"
Worker-->>WG : "任务完成 countDown()"
WG-->>Main : "计数归零，唤醒await"
Main-->>Exec : "进入下一阶段"
```

图表来源
- [WaitGroup.java](file://common/src/main/java/dev/engine_room/flywheel/impl/task/WaitGroup.java)
- [ParallelTaskExecutor.java](file://common/src/main/java/dev/engine_room/flywheel/impl/task/ParallelTaskExecutor.java)
- [SerialTaskExecutor.java](file://common/src/main/java/dev/engine_room/flywheel/impl/task/SerialTaskExecutor.java)

## 详细组件分析

### WaitGroup类分析
WaitGroup的核心职责是维护一个原子化的任务计数，并提供等待/通知能力。典型行为包括：
- 计数管理：通过原子变量维护当前未完成的任务数量，避免竞态条件。
- 等待机制：调用await的线程进入等待状态，直到计数归零。
- 状态同步：countDown触发计数递减，当计数从1变为0时，唤醒所有等待者。
- 可重用性：支持在一次await结束后重置计数，以便复用同一实例。

```mermaid
classDiagram
class WaitGroup {
+countUp() void
+countDown() void
+await() void
-counter : int
-notifier : ThreadGroupNotifier
+reset() void
}
class ThreadGroupNotifier {
+notifyAll() void
+waitUntil(condition) void
}
WaitGroup --> ThreadGroupNotifier : "使用"
```

图表来源
- [WaitGroup.java](file://common/src/main/java/dev/engine_room/flywheel/impl/task/WaitGroup.java)
- [ThreadGroupNotifier.java](file://common/src/main/java/dev/engine_room/flywheel/impl/task/ThreadGroupNotifier.java)

章节来源
- [WaitGroup.java](file://common/src/main/java/dev/engine_room/flywheel/impl/task/WaitGroup.java)
- [ThreadGroupNotifier.java](file://common/src/main/java/dev/engine_room/flywheel/impl/task/ThreadGroupNotifier.java)

### 任务执行器与WaitGroup的协作
- ParallelTaskExecutor：在并行模式下，为每个子任务提交前调用countUp，任务完成后由工作线程调用countDown；主线程在提交全部任务后调用await等待所有子任务完成。
- SerialTaskExecutor：在串行模式下，通常不需要显式使用WaitGroup，但在需要跨阶段同步时也可结合使用。

```mermaid
flowchart TD
Start(["开始"]) --> Submit["提交子任务"]
Submit --> CountUp["countUp() 增加计数"]
CountUp --> Dispatch["派发到工作线程"]
Dispatch --> Execute["执行子任务"]
Execute --> CountDown["countDown() 减少计数"]
CountDown --> CheckZero{"计数是否归零?"}
CheckZero --> |否| Wait["等待其他任务完成"]
CheckZero --> |是| Wake["唤醒await的线程"]
Wake --> NextStage["进入下一阶段"]
NextStage --> End(["结束"])
```

图表来源
- [ParallelTaskExecutor.java](file://common/src/main/java/dev/engine_room/flywheel/impl/task/ParallelTaskExecutor.java)
- [WaitGroup.java](file://common/src/main/java/dev/engine_room/flywheel/impl/task/WaitGroup.java)

章节来源
- [ParallelTaskExecutor.java](file://common/src/main/java/dev/engine_room/flywheel/impl/task/ParallelTaskExecutor.java)
- [SerialTaskExecutor.java](file://common/src/main/java/dev/engine_room/flywheel/impl/task/SerialTaskExecutor.java)

### 测试与验证
- WaitGroupTest：覆盖基本场景，如单次countUp/countDown、多次并发countDown、await的正确唤醒等。
- PlanExecutionTest：验证在计划执行过程中，WaitGroup与其他执行器的协作是否正确。

章节来源
- [WaitGroupTest.java](file://common/src/test/java/dev/engine_room/flywheel/impl/task/WaitGroupTest.java)
- [PlanExecutionTest.java](file://common/src/test/java/dev/engine_room/flywheel/impl/task/PlanExecutionTest.java)

## 依赖关系分析
WaitGroup依赖ThreadGroupNotifier实现线程间通知；任务执行器依赖WaitGroup实现阶段同步。整体依赖关系如下：

```mermaid
graph LR
WG["WaitGroup"] --> TGN["ThreadGroupNotifier"]
PTE["ParallelTaskExecutor"] --> WG
STE["SerialTaskExecutor"] --> WG
FTE["FlwTaskExecutor"] --> PTE
FTE --> STE
TEI["TaskExecutorImpl"] --> FTE
```

图表来源
- [WaitGroup.java](file://common/src/main/java/dev/engine_room/flywheel/impl/task/WaitGroup.java)
- [ThreadGroupNotifier.java](file://common/src/main/java/dev/engine_room/flywheel/impl/task/ThreadGroupNotifier.java)
- [ParallelTaskExecutor.java](file://common/src/main/java/dev/engine_room/flywheel/impl/task/ParallelTaskExecutor.java)
- [SerialTaskExecutor.java](file://common/src/main/java/dev/engine_room/flywheel/impl/task/SerialTaskExecutor.java)
- [FlwTaskExecutor.java](file://common/src/main/java/dev/engine_room/flywheel/impl/task/FlwTaskExecutor.java)
- [TaskExecutorImpl.java](file://common/src/main/java/dev/engine_room/flywheel/impl/task/TaskExecutorImpl.java)

章节来源
- [WaitGroup.java](file://common/src/main/java/dev/engine_room/flywheel/impl/task/WaitGroup.java)
- [ThreadGroupNotifier.java](file://common/src/main/java/dev/engine_room/flywheel/impl/task/ThreadGroupNotifier.java)
- [ParallelTaskExecutor.java](file://common/src/main/java/dev/engine_room/flywheel/impl/task/ParallelTaskExecutor.java)
- [SerialTaskExecutor.java](file://common/src/main/java/dev/engine_room/flywheel/impl/task/SerialTaskExecutor.java)
- [FlwTaskExecutor.java](file://common/src/main/java/dev/engine_room/flywheel/impl/task/FlwTaskExecutor.java)
- [TaskExecutorImpl.java](file://common/src/main/java/dev/engine_room/flywheel/impl/task/TaskExecutorImpl.java)

## 性能考量
- 原子计数开销：countUp/countDown应尽量避免频繁调用，建议批量提交任务以减少同步点。
- 等待唤醒成本：await的唤醒应在计数真正归零时触发，避免虚假唤醒导致不必要的上下文切换。
- 线程池大小：ParallelTaskExecutor的工作线程数应与CPU核心数匹配，避免过多线程导致竞争加剧。
- 内存可见性：确保countDown后的数据对其他线程可见，必要时使用合适的内存屏障或不可变数据结构。

[本节为通用指导，不直接分析具体文件]

## 故障排查指南
常见问题与定位方法：
- 死锁或永久等待：检查是否存在未调用的countDown，或countUp与countDown数量不匹配。
- 过早唤醒：确认await仅在计数从1变为0时被唤醒，避免在中间状态唤醒。
- 线程泄漏：确保WaitGroup在使用后正确重置或释放，避免引用持有导致无法回收。
- 性能退化：监控线程池利用率与等待时间，调整任务粒度与线程规模。

章节来源
- [WaitGroupTest.java](file://common/src/test/java/dev/engine_room/flywheel/impl/task/WaitGroupTest.java)
- [PlanExecutionTest.java](file://common/src/test/java/dev/engine_room/flywheel/impl/task/PlanExecutionTest.java)

## 结论
WaitGroup为Flywheel的多线程渲染管线提供了可靠的同步原语，通过原子计数与线程通知机制，确保“所有子任务完成后继续”的一致性语义。结合任务执行器，可在复杂渲染流程中实现高效、安全的并发控制。遵循本文的最佳实践与故障排查建议，可有效提升系统的稳定性与性能。

[本节为总结，不直接分析具体文件]

## 附录：API参考与示例

### API参考
- countUp()
  - 作用：增加未完成任务计数。
  - 适用场景：每个子任务开始前调用一次。
  - 注意事项：必须与countDown成对出现，避免计数泄漏。
- countDown()
  - 作用：减少未完成任务计数；当计数归零时唤醒等待者。
  - 适用场景：每个子任务完成后调用一次。
  - 注意事项：确保线程安全，避免重复调用。
- await()
  - 作用：阻塞当前线程，直到计数归零。
  - 适用场景：主线程或调度线程在提交所有子任务后调用。
  - 注意事项：避免在单线程上下文中调用导致自死锁。
- reset()
  - 作用：重置WaitGroup内部状态，便于复用。
  - 适用场景：一帧或一个阶段结束后调用。

章节来源
- [WaitGroup.java](file://common/src/main/java/dev/engine_room/flywheel/impl/task/WaitGroup.java)

### 使用示例（概念性）
以下示例展示如何在渲染管线中使用WaitGroup协调多个并发任务：
- 步骤1：创建或获取WaitGroup实例。
- 步骤2：为每个渲染子任务调用countUp。
- 步骤3：将子任务提交到并行执行器。
- 步骤4：在所有子任务提交后调用await等待完成。
- 步骤5：子任务完成后调用countDown。
- 步骤6：await返回后进入下一阶段，并可重置WaitGroup。

注意：以上为概念性流程说明，实际代码请参考测试用例与执行器实现。

章节来源
- [ParallelTaskExecutor.java](file://common/src/main/java/dev/engine_room/flywheel/impl/task/ParallelTaskExecutor.java)
- [WaitGroupTest.java](file://common/src/test/java/dev/engine_room/flywheel/impl/task/WaitGroupTest.java)

### 常见模式与最佳实践
- 模式1：批处理同步
  - 将多个相关子任务分组，统一countUp与await，减少同步点。
- 模式2：分层同步
  - 在不同渲染阶段使用独立的WaitGroup实例，避免跨阶段干扰。
- 模式3：错误恢复
  - 在子任务异常路径中也调用countDown，确保计数一致性。
- 最佳实践
  - 明确任务边界，避免在await之后仍提交新任务。
  - 合理设置线程池大小，避免过度竞争。
  - 使用不可变数据结构传递结果，减少锁竞争。

[本节为通用指导，不直接分析具体文件]