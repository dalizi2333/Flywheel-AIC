# 任务执行 API

<cite>
**本文引用的文件**   
- [Plan.java](file://common/src/api/java/dev/engine_room/flywheel/api/task/Plan.java)
- [TaskExecutor.java](file://common/src/api/java/dev/engine_room/flywheel/api/task/TaskExecutor.java)
- [TaskExecutorImpl.java](file://common/src/main/java/dev/engine_room/flywheel/impl/task/TaskExecutorImpl.java)
- [FlwTaskExecutor.java](file://common/src/main/java/dev/engine_room/flywheel/impl/task/FlwTaskExecutor.java)
- [ParallelTaskExecutor.java](file://common/src/main/java/dev/engine_room/flywheel/impl/task/ParallelTaskExecutor.java)
- [SerialTaskExecutor.java](file://common/src/main/java/dev/engine_room/flywheel/impl/task/SerialTaskExecutor.java)
- [WaitGroup.java](file://common/src/main/java/dev/engine_room/flywheel/impl/task/WaitGroup.java)
- [Flag.java](file://common/src/main/java/dev/engine_room/flywheel/impl/task/Flag.java)
- [RaisePlan.java](file://common/src/main/java/dev/engine_room/flywheel/impl/task/RaisePlan.java)
- [Synchronizer.java](file://common/src/lib/java/dev/engine_room/flywheel/lib/task/Synchronizer.java)
- [SimplePlan.java](file://common/src/lib/java/dev/engine_room/flywheel/lib/task/SimplePlan.java)
- [NestedPlan.java](file://common/src/lib/java/dev/engine_room/flywheel/lib/task/NestedPlan.java)
- [DynamicNestedPlan.java](file://common/src/lib/java/dev/engine_room/flywheel/lib/task/DynamicNestedPlan.java)
- [PlanExecutionTest.java](file://common/src/test/java/dev/engine_room/flywheel/impl/task/PlanExecutionTest.java)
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
10. [附录：自定义任务示例与最佳实践](#附录自定义任务示例与最佳实践)

## 简介
本参考文档围绕 Flywheel 的任务执行 API，系统性阐述 Plan 接口的任务计划定义与执行流程、TaskExecutor 的任务执行器接口（并行执行、串行执行与同步等待），以及任务的依赖管理与执行状态监控。文档同时提供基于测试用例的完整使用示例路径，帮助读者快速上手自定义任务的创建与执行。

## 项目结构
任务执行相关代码主要分布在以下包中：
- API 层：api/task 下的 Plan 与 TaskExecutor
- 实现层：impl/task 下的 FlwTaskExecutor、ParallelTaskExecutor、SerialTaskExecutor、WaitGroup、Flag、RaisePlan
- 库层：lib/task 下的 SimplePlan、NestedPlan、DynamicNestedPlan、Synchronizer
- 测试层：impl/task 与 lib/task 下的测试类，用于验证执行顺序、组合与同步行为

```mermaid
graph TB
subgraph "API"
A["Plan.java"]
B["TaskExecutor.java"]
end
subgraph "实现"
C["FlwTaskExecutor.java"]
D["ParallelTaskExecutor.java"]
E["SerialTaskExecutor.java"]
F["TaskExecutorImpl.java"]
G["WaitGroup.java"]
H["Flag.java"]
I["RaisePlan.java"]
end
subgraph "库"
J["SimplePlan.java"]
K["NestedPlan.java"]
L["DynamicNestedPlan.java"]
M["Synchronizer.java"]
end
subgraph "测试"
N["PlanExecutionTest.java"]
end
A --> C
B --> F
C --> D
C --> E
D --> G
I --> H
J --> A
K --> A
L --> A
N --> A
N --> D
```

**图表来源** 
- [Plan.java:1-42](file://common/src/api/java/dev/engine_room/flywheel/api/task/Plan.java#L1-L42)
- [TaskExecutor.java:1-18](file://common/src/api/java/dev/engine_room/flywheel/api/task/TaskExecutor.java#L1-L18)
- [FlwTaskExecutor.java:1-72](file://common/src/main/java/dev/engine_room/flywheel/impl/task/FlwTaskExecutor.java#L1-L72)
- [ParallelTaskExecutor.java:1-247](file://common/src/main/java/dev/engine_room/flywheel/impl/task/ParallelTaskExecutor.java#L1-L247)
- [SerialTaskExecutor.java:1-35](file://common/src/main/java/dev/engine_room/flywheel/impl/task/SerialTaskExecutor.java#L1-L35)
- [TaskExecutorImpl.java:1-42](file://common/src/main/java/dev/engine_room/flywheel/impl/task/TaskExecutorImpl.java#L1-L42)
- [WaitGroup.java:1-51](file://common/src/main/java/dev/engine_room/flywheel/impl/task/WaitGroup.java#L1-L51)
- [Flag.java:1-71](file://common/src/main/java/dev/engine_room/flywheel/impl/task/Flag.java#L1-L71)
- [RaisePlan.java:1-17](file://common/src/main/java/dev/engine_room/flywheel/impl/task/RaisePlan.java#L1-L17)
- [SimplePlan.java](file://common/src/lib/java/dev/engine_room/flywheel/lib/task/SimplePlan.java)
- [NestedPlan.java](file://common/src/lib/java/dev/engine_room/flywheel/lib/task/NestedPlan.java)
- [DynamicNestedPlan.java](file://common/src/lib/java/dev/engine_room/flywheel/lib/task/DynamicNestedPlan.java)
- [PlanExecutionTest.java:1-299](file://common/src/test/java/dev/engine_room/flywheel/impl/task/PlanExecutionTest.java#L1-L299)

**章节来源**
- [Plan.java:1-42](file://common/src/api/java/dev/engine_room/flywheel/api/task/Plan.java#L1-L42)
- [TaskExecutor.java:1-18](file://common/src/api/java/dev/engine_room/flywheel/api/task/TaskExecutor.java#L1-L18)
- [FlwTaskExecutor.java:1-72](file://common/src/main/java/dev/engine_room/flywheel/impl/task/FlwTaskExecutor.java#L1-L72)
- [ParallelTaskExecutor.java:1-247](file://common/src/main/java/dev/engine_room/flywheel/impl/task/ParallelTaskExecutor.java#L1-L247)
- [SerialTaskExecutor.java:1-35](file://common/src/main/java/dev/engine_room/flywheel/impl/task/SerialTaskExecutor.java#L1-L35)
- [TaskExecutorImpl.java:1-42](file://common/src/main/java/dev/engine_room/flywheel/impl/task/TaskExecutorImpl.java#L1-L42)
- [WaitGroup.java:1-51](file://common/src/main/java/dev/engine_room/flywheel/impl/task/WaitGroup.java#L1-L51)
- [Flag.java:1-71](file://common/src/main/java/dev/engine_room/flywheel/impl/task/Flag.java#L1-L71)
- [RaisePlan.java:1-17](file://common/src/main/java/dev/engine_room/flywheel/impl/task/RaisePlan.java#L1-L17)
- [PlanExecutionTest.java:1-299](file://common/src/test/java/dev/engine_room/flywheel/impl/task/PlanExecutionTest.java#L1-L299)

## 核心组件
- Plan<C>：任务计划抽象，支持顺序组合 then、并行组合 and，并提供 execute 提交执行与可选完成回调 onCompletion。
- TaskExecutor：线程池执行器接口，暴露 threadCount 以辅助任务分片。
- TaskExecutorImpl：扩展同步能力，包括 syncUntil、syncWhile、syncPoint，用于条件等待与全量同步点。
- FlwTaskExecutor：全局获取 TaskExecutor 的工厂，根据配置选择 SerialTaskExecutor 或 ParallelTaskExecutor。
- ParallelTaskExecutor：工作窃取式并行执行器，内部维护任务队列、WorkerThread、WaitGroup 与通知机制。
- SerialTaskExecutor：单线程串行执行器，适合调试或无并发场景。
- WaitGroup：轻量级计数器，用于统计待完成任务数量并支持自旋等待。
- Flag：线程安全的布尔标志位，配合 RaisePlan 进行事件信号传递。
- RaisePlan：通过 raise 触发 Flag，并在 onCompletion 回调中推进后续计划。
- SimplePlan/NestedPlan/DynamicNestedPlan：常用计划构造器，支持简单任务、嵌套组合与动态子计划列表。
- Synchronizer：倒计时门闩，用于协调多个异步任务完成后触发回调。

**章节来源**
- [Plan.java:1-42](file://common/src/api/java/dev/engine_room/flywheel/api/task/Plan.java#L1-L42)
- [TaskExecutor.java:1-18](file://common/src/api/java/dev/engine_room/flywheel/api/task/TaskExecutor.java#L1-L18)
- [TaskExecutorImpl.java:1-42](file://common/src/main/java/dev/engine_room/flywheel/impl/task/TaskExecutorImpl.java#L1-L42)
- [FlwTaskExecutor.java:1-72](file://common/src/main/java/dev/engine_room/flywheel/impl/task/FlwTaskExecutor.java#L1-L72)
- [ParallelTaskExecutor.java:1-247](file://common/src/main/java/dev/engine_room/flywheel/impl/task/ParallelTaskExecutor.java#L1-L247)
- [SerialTaskExecutor.java:1-35](file://common/src/main/java/dev/engine_room/flywheel/impl/task/SerialTaskExecutor.java#L1-L35)
- [WaitGroup.java:1-51](file://common/src/main/java/dev/engine_room/flywheel/impl/task/WaitGroup.java#L1-L51)
- [Flag.java:1-71](file://common/src/main/java/dev/engine_room/flywheel/impl/task/Flag.java#L1-L71)
- [RaisePlan.java:1-17](file://common/src/main/java/dev/engine_room/flywheel/impl/task/RaisePlan.java#L1-L17)
- [SimplePlan.java](file://common/src/lib/java/dev/engine_room/flywheel/lib/task/SimplePlan.java)
- [NestedPlan.java](file://common/src/lib/java/dev/engine_room/flywheel/lib/task/NestedPlan.java)
- [DynamicNestedPlan.java](file://common/src/lib/java/dev/engine_room/flywheel/lib/task/DynamicNestedPlan.java)
- [Synchronizer.java](file://common/src/lib/java/dev/engine_room/flywheel/lib/task/Synchronizer.java)

## 架构总览
下图展示了从 API 到实现的调用链与关键交互：Plan 通过 TaskExecutor 提交任务；FlwTaskExecutor 负责选择具体执行器；ParallelTaskExecutor 使用 WorkerThread 与 WaitGroup 管理并发与同步；Flag 与 RaisePlan 提供事件驱动的信号机制；Synchronizer 作为门闩协调多任务完成。

```mermaid
sequenceDiagram
participant Caller as "调用方"
participant Plan as "Plan<C>"
participant Executor as "TaskExecutor/Impl"
participant Pool as "ParallelTaskExecutor"
participant WG as "WaitGroup"
participant Flag as "Flag"
participant Sync as "Synchronizer"
Caller->>Plan : "execute(executor, context, onCompletion)"
Plan->>Executor : "execute(task)"
alt 并行执行器
Executor->>Pool : "execute(Runnable)"
Pool->>WG : "add()"
Pool-->>Caller : "立即返回"
Note over Pool : "WorkerThread 从队列取任务执行"
Pool->>WG : "done() 在 finally 中"
else 串行执行器
Executor->>Executor : "直接运行任务"
end
Plan->>onCompletion : "任务完成后回调"
Note over Plan,Flag : "RaisePlan 可 raise Flag"
Note over Plan,Sync : "Synchronizer 计数归零后触发回调"
```

**图表来源** 
- [Plan.java:1-42](file://common/src/api/java/dev/engine_room/flywheel/api/task/Plan.java#L1-L42)
- [TaskExecutor.java:1-18](file://common/src/api/java/dev/engine_room/flywheel/api/task/TaskExecutor.java#L1-L18)
- [TaskExecutorImpl.java:1-42](file://common/src/main/java/dev/engine_room/flywheel/impl/task/TaskExecutorImpl.java#L1-L42)
- [FlwTaskExecutor.java:1-72](file://common/src/main/java/dev/engine_room/flywheel/impl/task/FlwTaskExecutor.java#L1-L72)
- [ParallelTaskExecutor.java:1-247](file://common/src/main/java/dev/engine_room/flywheel/impl/task/ParallelTaskExecutor.java#L1-L247)
- [WaitGroup.java:1-51](file://common/src/main/java/dev/engine_room/flywheel/impl/task/WaitGroup.java#L1-L51)
- [Flag.java:1-71](file://common/src/main/java/dev/engine_room/flywheel/impl/task/Flag.java#L1-L71)
- [RaisePlan.java:1-17](file://common/src/main/java/dev/engine_room/flywheel/impl/task/RaisePlan.java#L1-L17)
- [Synchronizer.java](file://common/src/lib/java/dev/engine_room/flywheel/lib/task/Synchronizer.java)

## 详细组件分析

### Plan 接口与组合策略
- 执行入口：execute(TaskExecutor, C, Runnable) 必须保证 onCompletion 被调用，用于链式计划衔接。
- 默认无回调版本：execute(TaskExecutor, C) 提供空回调。
- 组合操作：then(Plan) 顺序执行；and(Plan) 并行执行。
- 典型用法：SimplePlan.of(...)、NestedPlan.of(...)、DynamicNestedPlan.of(...) 等。

```mermaid
classDiagram
class Plan~C~ {
+execute(taskExecutor, context, onCompletion) void
+execute(taskExecutor, context) void
+then(plan) Plan~C~
+and(plan) Plan~C~
}
class SimplePlan {
+of(...) Plan~C~
}
class NestedPlan {
+of(plans...) Plan~C~
}
class DynamicNestedPlan {
+of(supplier) Plan~C~
}
class RaisePlan~C~ {
+raise(flag) Plan~C~
}
Plan <|.. SimplePlan
Plan <|.. NestedPlan
Plan <|.. DynamicNestedPlan
Plan <|.. RaisePlan
```

**图表来源** 
- [Plan.java:1-42](file://common/src/api/java/dev/engine_room/flywheel/api/task/Plan.java#L1-L42)
- [SimplePlan.java](file://common/src/lib/java/dev/engine_room/flywheel/lib/task/SimplePlan.java)
- [NestedPlan.java](file://common/src/lib/java/dev/engine_room/flywheel/lib/task/NestedPlan.java)
- [DynamicNestedPlan.java](file://common/src/lib/java/dev/engine_room/flywheel/lib/task/DynamicNestedPlan.java)
- [RaisePlan.java:1-17](file://common/src/main/java/dev/engine_room/flywheel/impl/task/RaisePlan.java#L1-L17)

**章节来源**
- [Plan.java:1-42](file://common/src/api/java/dev/engine_room/flywheel/api/task/Plan.java#L1-L42)
- [PlanExecutionTest.java:1-299](file://common/src/test/java/dev/engine_room/flywheel/impl/task/PlanExecutionTest.java#L1-L299)

### TaskExecutor 与 TaskExecutorImpl
- TaskExecutor：继承 Executor，暴露 threadCount() 用于任务分片决策。
- TaskExecutorImpl：新增同步方法
  - syncUntil(cond)：直到条件为真才返回，期间会尝试处理队列中的任务。
  - syncWhile(cond)：只要条件为真就继续处理任务。
  - syncPoint()：阻塞直到所有任务完成（核选项）。

```mermaid
flowchart TD
Start(["进入 syncUntil"]) --> CheckCond["检查条件是否为真"]
CheckCond --> |是| ReturnTrue["返回 true"]
CheckCond --> |否| TryTask["尝试从队列取出一个任务执行"]
TryTask --> HasTask{"有任务?"}
HasTask --> |是| ExecTask["执行任务并 done()"]
ExecTask --> Loop["回到循环"]
HasTask --> |否| WaitWG["等待 WaitGroup 超时"]
WaitWG --> Loop
```

**图表来源** 
- [TaskExecutorImpl.java:1-42](file://common/src/main/java/dev/engine_room/flywheel/impl/task/TaskExecutorImpl.java#L1-L42)
- [ParallelTaskExecutor.java:1-247](file://common/src/main/java/dev/engine_room/flywheel/impl/task/ParallelTaskExecutor.java#L1-L247)
- [WaitGroup.java:1-51](file://common/src/main/java/dev/engine_room/flywheel/impl/task/WaitGroup.java#L1-L51)

**章节来源**
- [TaskExecutor.java:1-18](file://common/src/api/java/dev/engine_room/flywheel/api/task/TaskExecutor.java#L1-L18)
- [TaskExecutorImpl.java:1-42](file://common/src/main/java/dev/engine_room/flywheel/impl/task/TaskExecutorImpl.java#L1-L42)
- [ParallelTaskExecutor.java:1-247](file://common/src/main/java/dev/engine_room/flywheel/impl/task/ParallelTaskExecutor.java#L1-L247)

### 并行执行器 ParallelTaskExecutor
- 启动与停止：startWorkers()/stopWorkers() 控制 WorkerThread 生命周期。
- 任务队列：ConcurrentLinkedDeque，WorkerThread 从队首取任务，主线程从队尾取任务（减少竞争）。
- 错误处理：每个线程限制最大错误日志数，避免刷屏。
- 同步机制：WaitGroup 统计任务数，spinThenWait 降低延迟。
- 同步方法：syncUntil/syncWhile/syncPoint 在主线程推进任务队列直至满足条件或全部完成。

```mermaid
classDiagram
class ParallelTaskExecutor {
-String name
-int threadCount
-AtomicBoolean running
-WorkerThread[] threads
-Deque~Runnable~ taskQueue
-ThreadGroupNotifier taskNotifier
-WaitGroup waitGroup
+threadCount() int
+startWorkers() void
+stopWorkers() void
+execute(task) void
+syncUntil(cond) boolean
+syncWhile(cond) boolean
+syncPoint() void
}
class WorkerThread {
-int errorLogLatch
+run() void
-processTask(task) void
-spinThenWait() void
}
class WaitGroup {
+add() void
+done() void
+await(nsTimeout) boolean
}
ParallelTaskExecutor --> WorkerThread : "管理"
ParallelTaskExecutor --> WaitGroup : "使用"
```

**图表来源** 
- [ParallelTaskExecutor.java:1-247](file://common/src/main/java/dev/engine_room/flywheel/impl/task/ParallelTaskExecutor.java#L1-L247)
- [WaitGroup.java:1-51](file://common/src/main/java/dev/engine_room/flywheel/impl/task/WaitGroup.java#L1-L51)

**章节来源**
- [ParallelTaskExecutor.java:1-247](file://common/src/main/java/dev/engine_room/flywheel/impl/task/ParallelTaskExecutor.java#L1-L247)

### 串行执行器 SerialTaskExecutor
- 单线程执行：execute 直接运行任务，threadCount=1。
- 同步方法：syncUntil/syncWhile/syncPoint 简化为条件判断或空操作。
- 适用场景：调试、禁用并发或不需要并行时。

**章节来源**
- [SerialTaskExecutor.java:1-35](file://common/src/main/java/dev/engine_room/flywheel/impl/task/SerialTaskExecutor.java#L1-L35)

### 全局执行器工厂 FlwTaskExecutor
- 获取方式：get() 返回 TaskExecutorImpl。
- 线程数策略：
  - 配置 workerThreads=0：返回 SerialTaskExecutor.INSTANCE。
  - 配置 workerThreads<0：按 CPU 计算最优线程数。
  - 其他值：限制在 [1, 可用处理器数]。
- 初始化：创建 ParallelTaskExecutor 并启动工作线程。

**章节来源**
- [FlwTaskExecutor.java:1-72](file://common/src/main/java/dev/engine_room/flywheel/impl/task/FlwTaskExecutor.java#L1-L72)

### 依赖关系与状态监控
- 依赖管理：
  - then：顺序依赖，前一个计划完成后执行下一个。
  - and：并行依赖，两个计划同时执行，整体在完成时回调。
  - NestedPlan/DynamicNestedPlan：嵌套与动态子计划集合。
- 状态监控：
  - Flag：线程安全布尔标志，配合 RaisePlan 发出信号。
  - Synchronizer：倒计时门闩，计数归零触发回调。
  - syncUntil/syncWhile：基于条件的同步等待，便于轮询外部状态。

```mermaid
sequenceDiagram
participant Test as "测试用例"
participant Plan as "Plan<Unit>"
participant Exec as "ParallelTaskExecutor"
participant Flag as "Flag"
participant Sync as "Synchronizer"
Test->>Plan : "execute(Exec, Unit, callback)"
Plan->>Exec : "execute(task)"
Exec-->>Test : "立即返回"
Test->>Exec : "syncUntil(Flag : : isRaised)"
Note over Exec : "主线程推进队列，直到 Flag 被 RaisePlan.raise"
Plan->>Flag : "raise()"
Plan->>callback : "onCompletion 触发"
Test->>Sync : "decrementAndEventuallyRun()"
Sync-->>Test : "计数归零后回调"
```

**图表来源** 
- [PlanExecutionTest.java:1-299](file://common/src/test/java/dev/engine_room/flywheel/impl/task/PlanExecutionTest.java#L1-L299)
- [RaisePlan.java:1-17](file://common/src/main/java/dev/engine_room/flywheel/impl/task/RaisePlan.java#L1-L17)
- [Flag.java:1-71](file://common/src/main/java/dev/engine_room/flywheel/impl/task/Flag.java#L1-L71)
- [Synchronizer.java](file://common/src/lib/java/dev/engine_room/flywheel/lib/task/Synchronizer.java)
- [ParallelTaskExecutor.java:1-247](file://common/src/main/java/dev/engine_room/flywheel/impl/task/ParallelTaskExecutor.java#L1-L247)

**章节来源**
- [PlanExecutionTest.java:1-299](file://common/src/test/java/dev/engine_room/flywheel/impl/task/PlanExecutionTest.java#L1-L299)

## 依赖关系分析
- API 与实现解耦：Plan 与 TaskExecutor 为稳定接口，ParallelTaskExecutor/SerialTaskExecutor 为具体实现。
- 工厂模式：FlwTaskExecutor 统一获取执行器，屏蔽实现细节。
- 组合模式：Plan 的 then/and 形成树形依赖图，NestedPlan/DynamicNestedPlan 支持复杂调度。
- 同步原语：WaitGroup、Flag、Synchronizer 提供轻量级同步与事件信号。

```mermaid
graph LR
API_Plan["Plan.java"] --> Impl_Factory["FlwTaskExecutor.java"]
API_Executor["TaskExecutor.java"] --> Impl_Interface["TaskExecutorImpl.java"]
Impl_Factory --> Impl_Parallel["ParallelTaskExecutor.java"]
Impl_Factory --> Impl_Serial["SerialTaskExecutor.java"]
Impl_Parallel --> Util_WG["WaitGroup.java"]
Impl_Raise["RaisePlan.java"] --> Util_Flag["Flag.java"]
Lib_Plans["SimplePlan/NestedPlan/DynamicNestedPlan"] --> API_Plan
Tests["PlanExecutionTest.java"] --> API_Plan
Tests --> Impl_Parallel
```

**图表来源** 
- [Plan.java:1-42](file://common/src/api/java/dev/engine_room/flywheel/api/task/Plan.java#L1-L42)
- [TaskExecutor.java:1-18](file://common/src/api/java/dev/engine_room/flywheel/api/task/TaskExecutor.java#L1-L18)
- [FlwTaskExecutor.java:1-72](file://common/src/main/java/dev/engine_room/flywheel/impl/task/FlwTaskExecutor.java#L1-L72)
- [TaskExecutorImpl.java:1-42](file://common/src/main/java/dev/engine_room/flywheel/impl/task/TaskExecutorImpl.java#L1-L42)
- [ParallelTaskExecutor.java:1-247](file://common/src/main/java/dev/engine_room/flywheel/impl/task/ParallelTaskExecutor.java#L1-L247)
- [SerialTaskExecutor.java:1-35](file://common/src/main/java/dev/engine_room/flywheel/impl/task/SerialTaskExecutor.java#L1-L35)
- [WaitGroup.java:1-51](file://common/src/main/java/dev/engine_room/flywheel/impl/task/WaitGroup.java#L1-L51)
- [RaisePlan.java:1-17](file://common/src/main/java/dev/engine_room/flywheel/impl/task/RaisePlan.java#L1-L17)
- [Flag.java:1-71](file://common/src/main/java/dev/engine_room/flywheel/impl/task/Flag.java#L1-L71)
- [SimplePlan.java](file://common/src/lib/java/dev/engine_room/flywheel/lib/task/SimplePlan.java)
- [NestedPlan.java](file://common/src/lib/java/dev/engine_room/flywheel/lib/task/NestedPlan.java)
- [DynamicNestedPlan.java](file://common/src/lib/java/dev/engine_room/flywheel/lib/task/DynamicNestedPlan.java)
- [PlanExecutionTest.java:1-299](file://common/src/test/java/dev/engine_room/flywheel/impl/task/PlanExecutionTest.java#L1-L299)

**章节来源**
- [PlanExecutionTest.java:1-299](file://common/src/test/java/dev/engine_room/flywheel/impl/task/PlanExecutionTest.java#L1-L299)

## 性能考量
- 线程数选择：FlwTaskExecutor 根据配置与 CPU 核心数计算最优线程数，避免过多线程导致上下文切换开销。
- 任务队列设计：ConcurrentLinkedDeque 双端访问减少竞争，主线程从尾部取任务提高局部性。
- 自旋等待：WaitGroup.await 采用短自旋降低唤醒延迟，适用于短时等待。
- 错误限流：每个线程限制错误日志输出，防止日志风暴影响性能。
- 同步策略：优先使用 syncUntil/syncWhile 条件等待，避免频繁的全量同步点 syncPoint。

[本节为通用指导，不直接分析具体文件]

## 故障排查指南
- 执行器未启动：ParallelTaskExecutor.execute 在未 startWorkers 时会抛出非法状态异常。确保先启动再提交任务。
- 任务未完成：syncUntil 返回 false 表示队列耗尽且条件未满足，需检查任务是否被正确加入队列或条件是否可达。
- 死锁风险：避免在任务中再次提交需要同步点的任务，尽量使用 then/and 组合表达依赖。
- 日志过多：若出现大量错误日志，检查任务逻辑异常并确认错误限流是否生效。
- 资源泄漏：stopWorkers 后不应再提交新任务；确保在应用关闭时正确释放执行器。

**章节来源**
- [ParallelTaskExecutor.java:1-247](file://common/src/main/java/dev/engine_room/flywheel/impl/task/ParallelTaskExecutor.java#L1-L247)
- [PlanExecutionTest.java:1-299](file://common/src/test/java/dev/engine_room/flywheel/impl/task/PlanExecutionTest.java#L1-L299)

## 结论
Flywheel 的任务执行 API 通过 Plan 抽象与 TaskExecutor 接口实现了高内聚、低耦合的任务编排与执行模型。结合 ParallelTaskExecutor 的高效并发、WaitGroup/Flag/Synchronizer 的轻量同步机制，以及 then/and 的组合能力，能够灵活构建复杂的任务依赖与执行流程。测试用例覆盖了顺序、并行、嵌套、动态组合与同步等待等关键场景，可作为实际使用的权威参考。

[本节为总结，不直接分析具体文件]

## 附录：自定义任务示例与最佳实践
- 创建简单任务：使用 SimplePlan.of(...) 包装 Runnable 或带上下文的函数。
- 顺序与并行组合：使用 plan.then(nextPlan) 与 plan.and(parallelPlan) 构建依赖图。
- 嵌套与动态计划：NestedPlan.of(...) 与 DynamicNestedPlan.of(supplier) 支持复杂结构与运行时扩展。
- 事件信号：RaisePlan.raise(flag) 与 Flag.isRaised() 配合 syncUntil 实现条件等待。
- 门闩协调：Synchronizer(count, callback) 在多任务完成后统一触发回调。
- 同步等待：优先使用 syncUntil/syncWhile，必要时使用 syncPoint。

示例参考路径（不包含代码内容）：
- 顺序与并行组合：[PlanExecutionTest.java:63-99](file://common/src/test/java/dev/engine_room/flywheel/impl/task/PlanExecutionTest.java#L63-L99)
- 嵌套计划与计数验证：[PlanExecutionTest.java:110-122](file://common/src/test/java/dev/engine_room/flywheel/impl/task/PlanExecutionTest.java#L110-L122)
- 动态嵌套计划：[PlanExecutionTest.java:165-191](file://common/src/test/java/dev/engine_room/flywheel/impl/task/PlanExecutionTest.java#L165-L191)
- 标志位与同步等待：[PlanExecutionTest.java:194-250](file://common/src/test/java/dev/engine_room/flywheel/impl/task/PlanExecutionTest.java#L194-L250)
- 长等待与链式计划：[PlanExecutionTest.java:213-235](file://common/src/test/java/dev/engine_room/flywheel/impl/task/PlanExecutionTest.java#L213-L235)

**章节来源**
- [PlanExecutionTest.java:1-299](file://common/src/test/java/dev/engine_room/flywheel/impl/task/PlanExecutionTest.java#L1-L299)
- [SimplePlan.java](file://common/src/lib/java/dev/engine_room/flywheel/lib/task/SimplePlan.java)
- [NestedPlan.java](file://common/src/lib/java/dev/engine_room/flywheel/lib/task/NestedPlan.java)
- [DynamicNestedPlan.java](file://common/src/lib/java/dev/engine_room/flywheel/lib/task/DynamicNestedPlan.java)
- [Synchronizer.java](file://common/src/lib/java/dev/engine_room/flywheel/lib/task/Synchronizer.java)
- [Flag.java:1-71](file://common/src/main/java/dev/engine_room/flywheel/impl/task/Flag.java#L1-L71)
- [RaisePlan.java:1-17](file://common/src/main/java/dev/engine_room/flywheel/impl/task/RaisePlan.java#L1-L17)