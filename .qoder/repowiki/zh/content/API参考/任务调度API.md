# 任务调度API

<cite>
**本文引用的文件**   
- [Plan.java](file://common/src/api/java/dev/engine_room/flywheel/api/task/Plan.java)
- [TaskExecutor.java](file://common/src/api/java/dev/engine_room/flywheel/api/task/TaskExecutor.java)
- [FlwTaskExecutor.java](file://common/src/main/java/dev/engine_room/flywheel/impl/task/FlwTaskExecutor.java)
- [ParallelTaskExecutor.java](file://common/src/main/java/dev/engine_room/flywheel/impl/task/ParallelTaskExecutor.java)
- [SerialTaskExecutor.java](file://common/src/main/java/dev/engine_room/flywheel/impl/task/SerialTaskExecutor.java)
- [TaskExecutorImpl.java](file://common/src/main/java/dev/engine_room/flywheel/impl/task/TaskExecutorImpl.java)
- [RaisePlan.java](file://common/src/main/java/dev/engine_room/flywheel/impl/task/RaisePlan.java)
- [WaitGroup.java](file://common/src/main/java/dev/engine_room/flywheel/impl/task/WaitGroup.java)
- [ThreadGroupNotifier.java](file://common/src/main/java/dev/engine_room/flywheel/impl/task/ThreadGroupNotifier.java)
- [Flag.java](file://common/src/main/java/dev/engine_room/flywheel/impl/task/Flag.java)
- [PlanExecutionTest.java](file://common/src/test/java/dev/engine_room/flywheel/impl/task/PlanExecutionTest.java)
- [PlanCompositionTest.java](file://common/src/test/java/dev/engine_room/flywheel/lib/task/PlanCompositionTest.java)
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
本参考文档面向Flywheel任务调度系统API，聚焦于Plan与TaskExecutor接口及其实现，系统性说明任务的创建、编排与执行流程。内容覆盖并行任务、串行任务、条件执行等调度策略，并提供构建复杂任务计划的实践要点。同时涵盖线程安全、异常处理、资源管理以及监控与性能分析的常用方法。

## 项目结构
任务调度相关代码主要分布在以下包：
- API定义：common/src/api/java/dev/engine_room/flywheel/api/task
- 实现与运行时：common/src/main/java/dev/engine_room/flywheel/impl/task
- 测试用例：common/src/test/java/dev/engine_room/flywheel/impl/task 与 common/src/test/java/dev/engine_room/flywheel/lib/task

```mermaid
graph TB
subgraph "API层"
Plan["Plan"]
TaskExecutor["TaskExecutor"]
end
subgraph "实现层"
FlwTaskExecutor["FlwTaskExecutor"]
ParallelTaskExecutor["ParallelTaskExecutor"]
SerialTaskExecutor["SerialTaskExecutor"]
TaskExecutorImpl["TaskExecutorImpl"]
RaisePlan["RaisePlan"]
WaitGroup["WaitGroup"]
ThreadGroupNotifier["ThreadGroupNotifier"]
Flag["Flag"]
end
Plan --> |被调用| TaskExecutor
TaskExecutor --> |由...实现| FlwTaskExecutor
FlwTaskExecutor --> |组合| ParallelTaskExecutor
FlwTaskExecutor --> |组合| SerialTaskExecutor
FlwTaskExecutor --> |使用| TaskExecutorImpl
Plan --> |构造/编排| RaisePlan
ParallelTaskExecutor --> |协调| WaitGroup
ParallelTaskExecutor --> |通知| ThreadGroupNotifier
SerialTaskExecutor --> |顺序控制| Flag
```

图表来源
- [Plan.java](file://common/src/api/java/dev/engine_room/flywheel/api/task/Plan.java)
- [TaskExecutor.java](file://common/src/api/java/dev/engine_room/flywheel/api/task/TaskExecutor.java)
- [FlwTaskExecutor.java](file://common/src/main/java/dev/engine_room/flywheel/impl/task/FlwTaskExecutor.java)
- [ParallelTaskExecutor.java](file://common/src/main/java/dev/engine_room/flywheel/impl/task/ParallelTaskExecutor.java)
- [SerialTaskExecutor.java](file://common/src/main/java/dev/engine_room/flywheel/impl/task/SerialTaskExecutor.java)
- [TaskExecutorImpl.java](file://common/src/main/java/dev/engine_room/flywheel/impl/task/TaskExecutorImpl.java)
- [RaisePlan.java](file://common/src/main/java/dev/engine_room/flywheel/impl/task/RaisePlan.java)
- [WaitGroup.java](file://common/src/main/java/dev/engine_room/flywheel/impl/task/WaitGroup.java)
- [ThreadGroupNotifier.java](file://common/src/main/java/dev/engine_room/flywheel/impl/task/ThreadGroupNotifier.java)
- [Flag.java](file://common/src/main/java/dev/engine_room/flywheel/impl/task/Flag.java)

章节来源
- [Plan.java](file://common/src/api/java/dev/engine_room/flywheel/api/task/Plan.java)
- [TaskExecutor.java](file://common/src/api/java/dev/engine_room/flywheel/api/task/TaskExecutor.java)
- [FlwTaskExecutor.java](file://common/src/main/java/dev/engine_room/flywheel/impl/task/FlwTaskExecutor.java)
- [ParallelTaskExecutor.java](file://common/src/main/java/dev/engine_room/flywheel/impl/task/ParallelTaskExecutor.java)
- [SerialTaskExecutor.java](file://common/src/main/java/dev/engine_room/flywheel/impl/task/SerialTaskExecutor.java)
- [TaskExecutorImpl.java](file://common/src/main/java/dev/engine_room/flywheel/impl/task/TaskExecutorImpl.java)
- [RaisePlan.java](file://common/src/main/java/dev/engine_room/flywheel/impl/task/RaisePlan.java)
- [WaitGroup.java](file://common/src/main/java/dev/engine_room/flywheel/impl/task/WaitGroup.java)
- [ThreadGroupNotifier.java](file://common/src/main/java/dev/engine_room/flywheel/impl/task/ThreadGroupNotifier.java)
- [Flag.java](file://common/src/main/java/dev/engine_room/flywheel/impl/task/Flag.java)

## 核心组件
- Plan：描述一个可执行的计划单元，通常包含子计划或任务节点，支持组合与条件分支。
- TaskExecutor：任务执行器接口，负责提交、编排与执行Plan，提供并发控制与生命周期管理。
- FlwTaskExecutor：具体执行器入口，封装调度策略（并行/串行）、等待组与通知机制。
- ParallelTaskExecutor：并行执行器，基于等待组协调多个子任务，保证全部完成或失败回滚。
- SerialTaskExecutor：串行执行器，按顺序执行子任务，支持条件跳过与短路。
- TaskExecutorImpl：底层实现细节，包括任务提交、线程池管理与错误聚合。
- RaisePlan：用于在计划中抛出异常或中断执行流，便于错误传播与快速失败。
- WaitGroup：计数型同步原语，跟踪活跃任务数并在归零时释放等待者。
- ThreadGroupNotifier：线程组内事件通知，用于唤醒等待的线程或广播状态变更。
- Flag：轻量级布尔标志，常用于串行执行中的条件判断与短路控制。

章节来源
- [Plan.java](file://common/src/api/java/dev/engine_room/flywheel/api/task/Plan.java)
- [TaskExecutor.java](file://common/src/api/java/dev/engine_room/flywheel/api/task/TaskExecutor.java)
- [FlwTaskExecutor.java](file://common/src/main/java/dev/engine_room/flywheel/impl/task/FlwTaskExecutor.java)
- [ParallelTaskExecutor.java](file://common/src/main/java/dev/engine_room/flywheel/impl/task/ParallelTaskExecutor.java)
- [SerialTaskExecutor.java](file://common/src/main/java/dev/engine_room/flywheel/impl/task/SerialTaskExecutor.java)
- [TaskExecutorImpl.java](file://common/src/main/java/dev/engine_room/flywheel/impl/task/TaskExecutorImpl.java)
- [RaisePlan.java](file://common/src/main/java/dev/engine_room/flywheel/impl/task/RaisePlan.java)
- [WaitGroup.java](file://common/src/main/java/dev/engine_room/flywheel/impl/task/WaitGroup.java)
- [ThreadGroupNotifier.java](file://common/src/main/java/dev/engine_room/flywheel/impl/task/ThreadGroupNotifier.java)
- [Flag.java](file://common/src/main/java/dev/engine_room/flywheel/impl/task/Flag.java)

## 架构总览
下图展示了从API到实现的调用链与协作关系。用户通过TaskExecutor提交Plan，FlwTaskExecutor根据策略选择并行或串行执行器；并行执行器借助WaitGroup进行计数与同步，ThreadGroupNotifier用于线程间通知；串行执行器通过Flag控制条件执行与短路。

```mermaid
sequenceDiagram
participant User as "用户代码"
participant TE as "TaskExecutor"
participant FTE as "FlwTaskExecutor"
participant PTE as "ParallelTaskExecutor"
participant STE as "SerialTaskExecutor"
participant WG as "WaitGroup"
participant TGN as "ThreadGroupNotifier"
participant FLG as "Flag"
User->>TE : "提交Plan"
TE->>FTE : "转发执行请求"
alt "并行策略"
FTE->>PTE : "创建并行执行器"
PTE->>WG : "增加等待计数"
loop "每个子任务"
PTE->>TGN : "注册回调/通知"
PTE->>WG : "任务完成后减少计数"
end
WG-->>PTE : "所有任务完成"
PTE-->>FTE : "返回结果或异常"
else "串行策略"
FTE->>STE : "创建串行执行器"
loop "每个子任务"
STE->>FLG : "检查条件/短路"
STE->>STE : "顺序执行并处理异常"
end
STE-->>FTE : "返回结果或异常"
end
FTE-->>User : "执行完成"
```

图表来源
- [TaskExecutor.java](file://common/src/api/java/dev/engine_room/flywheel/api/task/TaskExecutor.java)
- [FlwTaskExecutor.java](file://common/src/main/java/dev/engine_room/flywheel/impl/task/FlwTaskExecutor.java)
- [ParallelTaskExecutor.java](file://common/src/main/java/dev/engine_room/flywheel/impl/task/ParallelTaskExecutor.java)
- [SerialTaskExecutor.java](file://common/src/main/java/dev/engine_room/flywheel/impl/task/SerialTaskExecutor.java)
- [WaitGroup.java](file://common/src/main/java/dev/engine_room/flywheel/impl/task/WaitGroup.java)
- [ThreadGroupNotifier.java](file://common/src/main/java/dev/engine_room/flywheel/impl/task/ThreadGroupNotifier.java)
- [Flag.java](file://common/src/main/java/dev/engine_room/flywheel/impl/task/Flag.java)

## 详细组件分析

### Plan与TaskExecutor接口
- Plan：作为可组合的执行单元，支持嵌套与条件分支，便于构建复杂的任务图。
- TaskExecutor：统一的任务提交与执行入口，屏蔽并行/串行的实现差异，提供一致的API。

章节来源
- [Plan.java](file://common/src/api/java/dev/engine_room/flywheel/api/task/Plan.java)
- [TaskExecutor.java](file://common/src/api/java/dev/engine_room/flywheel/api/task/TaskExecutor.java)

### FlwTaskExecutor与TaskExecutorImpl
- FlwTaskExecutor：高层调度器，负责选择执行策略、组装执行上下文、管理生命周期。
- TaskExecutorImpl：底层实现，包含任务提交、线程池管理、错误聚合与资源清理。

章节来源
- [FlwTaskExecutor.java](file://common/src/main/java/dev/engine_room/flywheel/impl/task/FlwTaskExecutor.java)
- [TaskExecutorImpl.java](file://common/src/main/java/dev/engine_room/flywheel/impl/task/TaskExecutorImpl.java)

### 并行执行器ParallelTaskExecutor
- 使用WaitGroup维护活跃任务计数，确保所有子任务完成后再返回。
- 通过ThreadGroupNotifier进行线程间通知，避免忙轮询，提高吞吐。
- 支持部分失败与整体失败策略，可根据需求配置异常聚合行为。

```mermaid
flowchart TD
Start(["开始并行执行"]) --> InitWG["初始化等待组<br/>设置子任务数量"]
InitWG --> SubmitTasks["提交所有子任务"]
SubmitTasks --> WaitAll{"等待组计数归零?"}
WaitAll --> |否| Notify["线程组通知等待者"]
Notify --> WaitAll
WaitAll --> |是| Aggregate["聚合结果/异常"]
Aggregate --> End(["结束并行执行"])
```

图表来源
- [ParallelTaskExecutor.java](file://common/src/main/java/dev/engine_room/flywheel/impl/task/ParallelTaskExecutor.java)
- [WaitGroup.java](file://common/src/main/java/dev/engine_room/flywheel/impl/task/WaitGroup.java)
- [ThreadGroupNotifier.java](file://common/src/main/java/dev/engine_room/flywheel/impl/task/ThreadGroupNotifier.java)

章节来源
- [ParallelTaskExecutor.java](file://common/src/main/java/dev/engine_room/flywheel/impl/task/ParallelTaskExecutor.java)
- [WaitGroup.java](file://common/src/main/java/dev/engine_room/flywheel/impl/task/WaitGroup.java)
- [ThreadGroupNotifier.java](file://common/src/main/java/dev/engine_room/flywheel/impl/task/ThreadGroupNotifier.java)

### 串行执行器SerialTaskExecutor
- 按顺序执行子任务，支持条件跳过与短路逻辑。
- 使用Flag标记执行状态，遇到异常或条件不满足时提前终止后续任务。

```mermaid
flowchart TD
Start(["开始串行执行"]) --> CheckFlag{"Flag是否允许继续?"}
CheckFlag --> |否| ShortCircuit["短路并返回"]
CheckFlag --> |是| ExecuteNext["执行下一个子任务"]
ExecuteNext --> HandleError{"是否发生异常?"}
HandleError --> |是| Propagate["传播异常并终止"]
HandleError --> |否| NextCheck{"是否还有任务?"}
NextCheck --> |是| CheckFlag
NextCheck --> |否| Done(["完成"])
```

图表来源
- [SerialTaskExecutor.java](file://common/src/main/java/dev/engine_room/flywheel/impl/task/SerialTaskExecutor.java)
- [Flag.java](file://common/src/main/java/dev/engine_room/flywheel/impl/task/Flag.java)

章节来源
- [SerialTaskExecutor.java](file://common/src/main/java/dev/engine_room/flywheel/impl/task/SerialTaskExecutor.java)
- [Flag.java](file://common/src/main/java/dev/engine_room/flywheel/impl/task/Flag.java)

### RaisePlan与条件执行
- RaisePlan用于在计划中显式抛出异常或中断执行流，便于快速失败与错误传播。
- 结合Flag可实现条件执行，例如仅在特定状态下执行某段计划。

章节来源
- [RaisePlan.java](file://common/src/main/java/dev/engine_room/flywheel/impl/task/RaisePlan.java)
- [Flag.java](file://common/src/main/java/dev/engine_room/flywheel/impl/task/Flag.java)

### 同步原语WaitGroup与ThreadGroupNotifier
- WaitGroup：计数型同步工具，适合“等待所有任务完成”的场景。
- ThreadGroupNotifier：线程组内的事件通知机制，降低锁竞争与CPU占用。

章节来源
- [WaitGroup.java](file://common/src/main/java/dev/engine_room/flywheel/impl/task/WaitGroup.java)
- [ThreadGroupNotifier.java](file://common/src/main/java/dev/engine_room/flywheel/impl/task/ThreadGroupNotifier.java)

### 测试与示例
- PlanExecutionTest：验证计划执行的正确性、异常传播与资源清理。
- PlanCompositionTest：展示如何组合多个Plan以构建复杂任务图。

章节来源
- [PlanExecutionTest.java](file://common/src/test/java/dev/engine_room/flywheel/impl/task/PlanExecutionTest.java)
- [PlanCompositionTest.java](file://common/src/test/java/dev/engine_room/flywheel/lib/task/PlanCompositionTest.java)

## 依赖关系分析
- API与实现解耦：Plan与TaskExecutor为抽象接口，具体执行策略由FlwTaskExecutor与并行/串行执行器提供。
- 同步与通知：ParallelTaskExecutor依赖WaitGroup与ThreadGroupNotifier，SerialTaskExecutor依赖Flag。
- 错误传播：RaisePlan与TaskExecutorImpl共同保障异常在计划树中的正确传播。

```mermaid
classDiagram
class Plan
class TaskExecutor
class FlwTaskExecutor
class ParallelTaskExecutor
class SerialTaskExecutor
class TaskExecutorImpl
class RaisePlan
class WaitGroup
class ThreadGroupNotifier
class Flag
Plan <.. TaskExecutor : "被执行"
TaskExecutor <|.. FlwTaskExecutor : "实现"
FlwTaskExecutor --> ParallelTaskExecutor : "组合"
FlwTaskExecutor --> SerialTaskExecutor : "组合"
FlwTaskExecutor --> TaskExecutorImpl : "委托"
Plan <.. RaisePlan : "可能抛出"
ParallelTaskExecutor --> WaitGroup : "使用"
ParallelTaskExecutor --> ThreadGroupNotifier : "使用"
SerialTaskExecutor --> Flag : "使用"
```

图表来源
- [Plan.java](file://common/src/api/java/dev/engine_room/flywheel/api/task/Plan.java)
- [TaskExecutor.java](file://common/src/api/java/dev/engine_room/flywheel/api/task/TaskExecutor.java)
- [FlwTaskExecutor.java](file://common/src/main/java/dev/engine_room/flywheel/impl/task/FlwTaskExecutor.java)
- [ParallelTaskExecutor.java](file://common/src/main/java/dev/engine_room/flywheel/impl/task/ParallelTaskExecutor.java)
- [SerialTaskExecutor.java](file://common/src/main/java/dev/engine_room/flywheel/impl/task/SerialTaskExecutor.java)
- [TaskExecutorImpl.java](file://common/src/main/java/dev/engine_room/flywheel/impl/task/TaskExecutorImpl.java)
- [RaisePlan.java](file://common/src/main/java/dev/engine_room/flywheel/impl/task/RaisePlan.java)
- [WaitGroup.java](file://common/src/main/java/dev/engine_room/flywheel/impl/task/WaitGroup.java)
- [ThreadGroupNotifier.java](file://common/src/main/java/dev/engine_room/flywheel/impl/task/ThreadGroupNotifier.java)
- [Flag.java](file://common/src/main/java/dev/engine_room/flywheel/impl/task/Flag.java)

章节来源
- [Plan.java](file://common/src/api/java/dev/engine_room/flywheel/api/task/Plan.java)
- [TaskExecutor.java](file://common/src/api/java/dev/engine_room/flywheel/api/task/TaskExecutor.java)
- [FlwTaskExecutor.java](file://common/src/main/java/dev/engine_room/flywheel/impl/task/FlwTaskExecutor.java)
- [ParallelTaskExecutor.java](file://common/src/main/java/dev/engine_room/flywheel/impl/task/ParallelTaskExecutor.java)
- [SerialTaskExecutor.java](file://common/src/main/java/dev/engine_room/flywheel/impl/task/SerialTaskExecutor.java)
- [TaskExecutorImpl.java](file://common/src/main/java/dev/engine_room/flywheel/impl/task/TaskExecutorImpl.java)
- [RaisePlan.java](file://common/src/main/java/dev/engine_room/flywheel/impl/task/RaisePlan.java)
- [WaitGroup.java](file://common/src/main/java/dev/engine_room/flywheel/impl/task/WaitGroup.java)
- [ThreadGroupNotifier.java](file://common/src/main/java/dev/engine_room/flywheel/impl/task/ThreadGroupNotifier.java)
- [Flag.java](file://common/src/main/java/dev/engine_room/flywheel/impl/task/Flag.java)

## 性能考虑
- 并行度调优：根据CPU核数与I/O特性调整并行任务数量，避免过度争用。
- 同步开销：优先使用WaitGroup与ThreadGroupNotifier，减少锁竞争与忙轮询。
- 异常聚合：批量收集异常而非立即失败，有助于整体吞吐提升。
- 资源管理：确保任务内部及时释放临时对象与句柄，避免内存泄漏。
- 监控指标：统计任务提交量、完成时间、失败率与队列长度，定位瓶颈。

[本节为通用指导，不直接分析具体文件]

## 故障排查指南
- 常见异常：
  - 任务未正确加入等待组导致提前返回或死锁。
  - 条件标志未更新造成串行短路误判。
  - 异常未在RaisePlan中正确传播导致静默失败。
- 调试建议：
  - 启用详细日志，记录任务提交、完成与异常信息。
  - 使用测试用例（PlanExecutionTest、PlanCompositionTest）复现问题。
  - 检查线程组通知是否正确触发，避免遗漏唤醒。

章节来源
- [PlanExecutionTest.java](file://common/src/test/java/dev/engine_room/flywheel/impl/task/PlanExecutionTest.java)
- [PlanCompositionTest.java](file://common/src/test/java/dev/engine_room/flywheel/lib/task/PlanCompositionTest.java)

## 结论
Flywheel任务调度API通过Plan与TaskExecutor抽象出统一的执行模型，配合FlwTaskExecutor与并行/串行执行器，提供了灵活且高效的调度能力。借助WaitGroup、ThreadGroupNotifier与Flag等同步原语，系统在保证线程安全的同时实现了良好的性能与可观测性。遵循本文档的最佳实践，可构建稳定可靠的复杂任务计划。

[本节为总结性内容，不直接分析具体文件]

## 附录
- 构建复杂任务计划的实践要点：
  - 将独立计算拆分为并行子任务，利用WaitGroup汇总结果。
  - 对存在依赖关系的任务采用串行执行器，并通过Flag控制条件分支。
  - 使用RaisePlan在关键路径上快速失败，避免无效计算。
- 监控与性能分析：
  - 采集任务生命周期指标，绘制延迟分布与吞吐量曲线。
  - 针对热点路径优化同步与I/O操作，减少阻塞。

[本节为补充信息，不直接分析具体文件]