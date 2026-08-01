# 任务执行API

<cite>
**本文引用的文件**   
- [TaskExecutor.java](file://common/src/api/java/dev/engine_room/flywheel/api/task/TaskExecutor.java)
- [Plan.java](file://common/src/api/java/dev/engine_room/flywheel/api/task/Plan.java)
- [FlwTaskExecutor.java](file://common/src/main/java/dev/engine_room/flywheel/impl/task/FlwTaskExecutor.java)
- [ParallelTaskExecutor.java](file://common/src/main/java/dev/engine_room/flywheel/impl/task/ParallelTaskExecutor.java)
- [SerialTaskExecutor.java](file://common/src/main/java/dev/engine_room/flywheel/impl/task/SerialTaskExecutor.java)
- [TaskExecutorImpl.java](file://common/src/main/java/dev/engine_room/flywheel/impl/task/TaskExecutorImpl.java)
- [WaitGroup.java](file://common/src/main/java/dev/engine_room/flywheel/impl/task/WaitGroup.java)
- [ThreadGroupNotifier.java](file://common/src/main/java/dev/engine_room/flywheel/impl/task/ThreadGroupNotifier.java)
- [Flag.java](file://common/src/main/java/dev/engine_room/flywheel/impl/task/Flag.java)
- [RaisePlan.java](file://common/src/main/java/dev/engine_room/flywheel/impl/task/RaisePlan.java)
- [FlwConfig.java](file://common/src/main/java/dev/engine_room/flywheel/impl/FlwConfig.java)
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
7. [性能考量](#性能考量)
8. [故障排查指南](#故障排查指南)
9. [结论](#结论)
10. [附录：使用示例与最佳实践](#附录使用示例与最佳实践)

## 简介
本文件面向Flywheel的任务执行API，重点说明TaskExecutor接口的异步任务调度能力（任务提交、执行控制、结果获取），以及Plan任务计划的构建与执行机制。文档还涵盖任务的优先级与依赖处理、并行与串行执行的差异与适用场景、复杂多线程任务的创建与错误处理、性能监控要点，以及线程池配置与管理策略。

## 项目结构
任务执行相关代码分布在API层与实现层：
- API层：定义TaskExecutor接口与Plan抽象，提供跨实现的统一契约。
- 实现层：提供串行与并行两种执行器，以及计划组合、同步原语、标志位等工具。
- 测试层：覆盖计划组合、同步、条件分支、动态嵌套等关键行为。

```mermaid
graph TB
subgraph "API层"
A["TaskExecutor<br/>接口"]
B["Plan<C><br/>接口"]
end
subgraph "实现层"
C["TaskExecutorImpl<br/>扩展接口"]
D["ParallelTaskExecutor<br/>并行执行器"]
E["SerialTaskExecutor<br/>串行执行器"]
F["FlwTaskExecutor<br/>全局工厂"]
G["WaitGroup<br/>计数等待"]
H["ThreadGroupNotifier<br/>线程通知"]
I["Flag<br/>原子标志"]
J["RaisePlan<br/>触发标志的计划"]
end
A --> C
B --> C
C --> D
C --> E
F --> D
F --> E
D --> G
D --> H
J --> I
```

图表来源 
- [TaskExecutor.java:1-18](file://common/src/api/java/dev/engine_room/flywheel/api/task/TaskExecutor.java#L1-L18)
- [Plan.java:1-42](file://common/src/api/java/dev/engine_room/flywheel/api/task/Plan.java#L1-L42)
- [TaskExecutorImpl.java:1-42](file://common/src/main/java/dev/engine_room/flywheel/impl/task/TaskExecutorImpl.java#L1-L42)
- [ParallelTaskExecutor.java:1-247](file://common/src/main/java/dev/engine_room/flywheel/impl/task/ParallelTaskExecutor.java#L1-L247)
- [SerialTaskExecutor.java:1-35](file://common/src/main/java/dev/engine_room/flywheel/impl/task/SerialTaskExecutor.java#L1-L35)
- [FlwTaskExecutor.java:1-72](file://common/src/main/java/dev/engine_room/flywheel/impl/task/FlwTaskExecutor.java#L1-L72)
- [WaitGroup.java:1-51](file://common/src/main/java/dev/engine_room/flywheel/impl/task/WaitGroup.java#L1-L51)
- [ThreadGroupNotifier.java:1-19](file://common/src/main/java/dev/engine_room/flywheel/impl/task/ThreadGroupNotifier.java#L1-L19)
- [Flag.java:1-71](file://common/src/main/java/dev/engine_room/flywheel/impl/task/Flag.java#L1-L71)
- [RaisePlan.java:1-17](file://common/src/main/java/dev/engine_room/flywheel/impl/task/RaisePlan.java#L1-L17)

章节来源
- [TaskExecutor.java:1-18](file://common/src/api/java/dev/engine_room/flywheel/api/task/TaskExecutor.java#L1-L18)
- [Plan.java:1-42](file://common/src/api/java/dev/engine_room/flywheel/api/task/Plan.java#L1-L42)
- [FlwTaskExecutor.java:1-72](file://common/src/main/java/dev/engine_room/flywheel/impl/task/FlwTaskExecutor.java#L1-L72)

## 核心组件
- TaskExecutor：继承自标准Executor，暴露threadCount()用于估算并行度。
- Plan<C>：描述可执行计划，支持顺序then与并行and组合，execute回调onCompletion保证完成时机。
- TaskExecutorImpl：扩展同步控制方法syncUntil/syncWhile/syncPoint，便于主线程推进或等待。
- ParallelTaskExecutor：工作窃取式线程池，内部维护任务队列、等待组与线程通知。
- SerialTaskExecutor：单线程直接执行，适合调试或禁用并发时回退。
- FlwTaskExecutor：全局访问点，依据配置选择串行或并行执行器并管理线程数。
- WaitGroup：轻量计数器，用于统计待完成任务数量并提供短超时自旋等待。
- ThreadGroupNotifier：基于对象监视器的线程唤醒封装。
- Flag：线程安全的布尔标志，配合RaisePlan进行事件驱动同步。
- RaisePlan：将Flag置位的简单计划，常用于阶段标记。

章节来源
- [TaskExecutor.java:1-18](file://common/src/api/java/dev/engine_room/flywheel/api/task/TaskExecutor.java#L1-L18)
- [Plan.java:1-42](file://common/src/api/java/dev/engine_room/flywheel/api/task/Plan.java#L1-L42)
- [TaskExecutorImpl.java:1-42](file://common/src/main/java/dev/engine_room/flywheel/impl/task/TaskExecutorImpl.java#L1-L42)
- [ParallelTaskExecutor.java:1-247](file://common/src/main/java/dev/engine_room/flywheel/impl/task/ParallelTaskExecutor.java#L1-L247)
- [SerialTaskExecutor.java:1-35](file://common/src/main/java/dev/engine_room/flywheel/impl/task/SerialTaskExecutor.java#L1-L35)
- [FlwTaskExecutor.java:1-72](file://common/src/main/java/dev/engine_room/flywheel/impl/task/FlwTaskExecutor.java#L1-L72)
- [WaitGroup.java:1-51](file://common/src/main/java/dev/engine_room/flywheel/impl/task/WaitGroup.java#L1-L51)
- [ThreadGroupNotifier.java:1-19](file://common/src/main/java/dev/engine_room/flywheel/impl/task/ThreadGroupNotifier.java#L1-L19)
- [Flag.java:1-71](file://common/src/main/java/dev/engine_room/flywheel/impl/task/Flag.java#L1-L71)
- [RaisePlan.java:1-17](file://common/src/main/java/dev/engine_room/flywheel/impl/task/RaisePlan.java#L1-L17)

## 架构总览
下图展示了从API到实现的调用路径，以及计划组合与同步控制的交互方式。

```mermaid
sequenceDiagram
participant Caller as "调用方"
participant Plan as "Plan<C>"
participant Exec as "TaskExecutorImpl"
participant PExec as "ParallelTaskExecutor"
participant SExec as "SerialTaskExecutor"
participant WG as "WaitGroup"
participant Notifier as "ThreadGroupNotifier"
Caller->>Plan : execute(executor, context, onCompletion)
alt 并行执行器
Plan->>PExec : execute(task)
PExec->>WG : add()
PExec->>Notifier : postNotification()
Note over PExec : 工作线程从队列取任务执行
PExec-->>Caller : onCompletion在任务完成后回调
else 串行执行器
Plan->>SExec : execute(task)
SExec-->>Caller : onCompletion立即回调
end
Caller->>Exec : syncUntil/syncWhile/syncPoint
Exec->>WG : await(超时自旋)
Exec-->>Caller : 返回条件满足或无任务
```

图表来源 
- [Plan.java:1-42](file://common/src/api/java/dev/engine_room/flywheel/api/task/Plan.java#L1-L42)
- [ParallelTaskExecutor.java:1-247](file://common/src/main/java/dev/engine_room/flywheel/impl/task/ParallelTaskExecutor.java#L1-L247)
- [SerialTaskExecutor.java:1-35](file://common/src/main/java/dev/engine_room/flywheel/impl/task/SerialTaskExecutor.java#L1-L35)
- [TaskExecutorImpl.java:1-42](file://common/src/main/java/dev/engine_room/flywheel/impl/task/TaskExecutorImpl.java#L1-L42)
- [WaitGroup.java:1-51](file://common/src/main/java/dev/engine_room/flywheel/impl/task/WaitGroup.java#L1-L51)
- [ThreadGroupNotifier.java:1-19](file://common/src/main/java/dev/engine_room/flywheel/impl/task/ThreadGroupNotifier.java#L1-L19)

## 详细组件分析

### TaskExecutor与TaskExecutorImpl
- TaskExecutor：最小化接口，仅扩展Executor并增加threadCount()，便于上层根据可用线程数切分任务。
- TaskExecutorImpl：在Executor基础上提供同步控制能力，使主线程能够以“条件驱动”的方式推进或阻塞，避免忙等。

```mermaid
classDiagram
class TaskExecutor {
+int threadCount()
+execute(Runnable)
}
class TaskExecutorImpl {
+boolean syncUntil(BooleanSupplier)
+boolean syncWhile(BooleanSupplier)
+void syncPoint()
}
TaskExecutor <|-- TaskExecutorImpl
```

图表来源 
- [TaskExecutor.java:1-18](file://common/src/api/java/dev/engine_room/flywheel/api/task/TaskExecutor.java#L1-L18)
- [TaskExecutorImpl.java:1-42](file://common/src/main/java/dev/engine_room/flywheel/impl/task/TaskExecutorImpl.java#L1-L42)

章节来源
- [TaskExecutor.java:1-18](file://common/src/api/java/dev/engine_room/flywheel/api/task/TaskExecutor.java#L1-L18)
- [TaskExecutorImpl.java:1-42](file://common/src/main/java/dev/engine_room/flywheel/impl/task/TaskExecutorImpl.java#L1-L42)

### ParallelTaskExecutor（并行执行器）
- 工作窃取模型：多个Worker线程从共享队列中拉取任务，降低热点竞争。
- 生命周期：startWorkers启动固定数量的工作线程；stopWorkers安全停止并清理状态。
- 同步控制：syncUntil/syncWhile通过轮询队列与WaitGroup协作，必要时自旋后等待通知；syncPoint等待所有任务完成。
- 错误处理：每个线程对异常进行限流日志记录，防止日志风暴。
- 资源管理：使用AtomicBoolean控制运行状态，结合WaitGroup统计未完成任务数。

```mermaid
flowchart TD
Start(["进入execute"]) --> CheckRunning{"executor是否运行?"}
CheckRunning --> |否| ThrowErr["抛出非法状态异常"]
CheckRunning --> |是| AddWG["waitGroup.add()"]
AddWG --> Enqueue["任务入队"]
Enqueue --> Notify["taskNotifier.postNotification()"]
Notify --> End(["返回"])
subgraph "Worker线程循环"
WStart["取出任务"] --> HasTask{"有任务?"}
HasTask --> |是| RunTask["执行任务"]
RunTask --> DoneWG["waitGroup.done()"]
DoneWG --> WStart
HasTask --> |否| SpinWait["短自旋后等待通知"]
SpinWait --> WStart
end
```

图表来源 
- [ParallelTaskExecutor.java:1-247](file://common/src/main/java/dev/engine_room/flywheel/impl/task/ParallelTaskExecutor.java#L1-L247)
- [WaitGroup.java:1-51](file://common/src/main/java/dev/engine_room/flywheel/impl/task/WaitGroup.java#L1-L51)
- [ThreadGroupNotifier.java:1-19](file://common/src/main/java/dev/engine_room/flywheel/impl/task/ThreadGroupNotifier.java#L1-L19)

章节来源
- [ParallelTaskExecutor.java:1-247](file://common/src/main/java/dev/engine_room/flywheel/impl/task/ParallelTaskExecutor.java#L1-L247)

### SerialTaskExecutor（串行执行器）
- 直接在当前线程执行任务，threadCount恒为1。
- 适用于调试、禁用并发或单线程环境。

章节来源
- [SerialTaskExecutor.java:1-35](file://common/src/main/java/dev/engine_room/flywheel/impl/task/SerialTaskExecutor.java#L1-L35)

### FlwTaskExecutor（全局工厂）
- 提供全局TaskExecutor实例，懒加载初始化。
- 线程数决策：
  - 配置workerThreads=0：回退到串行执行器。
  - workerThreads<0：按CPU核数计算“最优线程数”。
  - 其他值：限制在[1, CPU核数]范围内。
- 最终构造ParallelTaskExecutor并启动工作线程。

```mermaid
flowchart TD
Get(["get()"]) --> LazyCheck{"已初始化?"}
LazyCheck --> |是| Return["返回实例"]
LazyCheck --> |否| Init["initialize()"]
Init --> ReadCfg["读取FlwConfig.workerThreads()"]
ReadCfg --> Decide{"workerThreads值"}
Decide --> |0| UseSerial["使用SerialTaskExecutor"]
Decide --> |<0| CalcOpt["计算最优线程数"]
Decide --> |>=1| Clamp["限制到[1, CPU核数]"]
CalcOpt --> Build["构造ParallelTaskExecutor"]
Clamp --> Build
Build --> Start["startWorkers()"]
Start --> Return
```

图表来源 
- [FlwTaskExecutor.java:1-72](file://common/src/main/java/dev/engine_room/flywheel/impl/task/FlwTaskExecutor.java#L1-L72)
- [FlwConfig.java:1-19](file://common/src/main/java/dev/engine_room/flywheel/impl/FlwConfig.java#L1-L19)

章节来源
- [FlwTaskExecutor.java:1-72](file://common/src/main/java/dev/engine_room/flywheel/impl/task/FlwTaskExecutor.java#L1-L72)
- [FlwConfig.java:1-19](file://common/src/main/java/dev/engine_room/flywheel/impl/FlwConfig.java#L1-L19)

### Plan任务计划与组合
- Plan.execute：提交计划执行，必须在完成时调用onCompletion回调，便于链式编排。
- then：顺序组合，前一个计划完成后执行下一个。
- and：并行组合，两个计划同时执行。
- 测试覆盖了空计划不触发执行器、嵌套计划、条件分支、动态嵌套计划等。

```mermaid
classDiagram
class Plan~C~ {
+execute(TaskExecutor, C, Runnable)
+execute(TaskExecutor, C)
+then(Plan~C~) Plan~C~
+and(Plan~C~) Plan~C~
}
```

图表来源 
- [Plan.java:1-42](file://common/src/api/java/dev/engine_room/flywheel/api/task/Plan.java#L1-L42)

章节来源
- [Plan.java:1-42](file://common/src/api/java/dev/engine_room/flywheel/api/task/Plan.java#L1-L42)
- [PlanExecutionTest.java:1-299](file://common/src/test/java/dev/engine_room/flywheel/impl/task/PlanExecutionTest.java#L1-L299)
- [PlanCompositionTest.java:1-20](file://common/src/test/java/dev/engine_room/flywheel/lib/task/PlanCompositionTest.java#L1-L20)

### 同步与事件驱动：Flag与RaisePlan
- Flag：线程安全的布尔标志，支持raise/lower/isRaised/isLowered。
- RaisePlan：执行时将Flag置位，并立即调用onCompletion，常与syncUntil配合形成事件驱动同步。

```mermaid
sequenceDiagram
participant T as "测试线程"
participant P as "RaisePlan"
participant F as "Flag"
participant E as "TaskExecutorImpl"
T->>P : execute(executor, ctx, callback)
P->>F : raise()
P-->>T : onCompletion.run()
T->>E : syncUntil(F : : isRaised)
E-->>T : 返回true标志已置位
```

图表来源 
- [Flag.java:1-71](file://common/src/main/java/dev/engine_room/flywheel/impl/task/Flag.java#L1-L71)
- [RaisePlan.java:1-17](file://common/src/main/java/dev/engine_room/flywheel/impl/task/RaisePlan.java#L1-L17)
- [TaskExecutorImpl.java:1-42](file://common/src/main/java/dev/engine_room/flywheel/impl/task/TaskExecutorImpl.java#L1-L42)

章节来源
- [Flag.java:1-71](file://common/src/main/java/dev/engine_room/flywheel/impl/task/Flag.java#L1-L71)
- [RaisePlan.java:1-17](file://common/src/main/java/dev/engine_room/flywheel/impl/task/RaisePlan.java#L1-L17)
- [PlanExecutionTest.java:1-299](file://common/src/test/java/dev/engine_room/flywheel/impl/task/PlanExecutionTest.java#L1-L299)

## 依赖关系分析
- API与实现解耦：TaskExecutor与Plan定义契约，具体执行由TaskExecutorImpl及其子类实现。
- 执行器依赖：
  - ParallelTaskExecutor依赖WaitGroup与ThreadGroupNotifier进行任务计数与线程唤醒。
  - FlwTaskExecutor依赖FlwConfig决定线程数与执行器类型。
- 测试依赖：PlanExecutionTest验证计划组合、同步、条件分支与标志事件。

```mermaid
graph LR
API_T["TaskExecutor"] --> Impl["TaskExecutorImpl"]
Impl --> Par["ParallelTaskExecutor"]
Impl --> Ser["SerialTaskExecutor"]
Par --> WG["WaitGroup"]
Par --> Notif["ThreadGroupNotifier"]
Factory["FlwTaskExecutor"] --> Par
Factory --> Ser
Factory --> Cfg["FlwConfig"]
Test["PlanExecutionTest"] --> Par
Test --> Ser
```

图表来源 
- [TaskExecutor.java:1-18](file://common/src/api/java/dev/engine_room/flywheel/api/task/TaskExecutor.java#L1-L18)
- [TaskExecutorImpl.java:1-42](file://common/src/main/java/dev/engine_room/flywheel/impl/task/TaskExecutorImpl.java#L1-L42)
- [ParallelTaskExecutor.java:1-247](file://common/src/main/java/dev/engine_room/flywheel/impl/task/ParallelTaskExecutor.java#L1-L247)
- [SerialTaskExecutor.java:1-35](file://common/src/main/java/dev/engine_room/flywheel/impl/task/SerialTaskExecutor.java#L1-L35)
- [FlwTaskExecutor.java:1-72](file://common/src/main/java/dev/engine_room/flywheel/impl/task/FlwTaskExecutor.java#L1-L72)
- [FlwConfig.java:1-19](file://common/src/main/java/dev/engine_room/flywheel/impl/FlwConfig.java#L1-L19)
- [PlanExecutionTest.java:1-299](file://common/src/test/java/dev/engine_room/flywheel/impl/task/PlanExecutionTest.java#L1-L299)

章节来源
- [ParallelTaskExecutor.java:1-247](file://common/src/main/java/dev/engine_room/flywheel/impl/task/ParallelTaskExecutor.java#L1-L247)
- [FlwTaskExecutor.java:1-72](file://common/src/main/java/dev/engine_room/flywheel/impl/task/FlwTaskExecutor.java#L1-L72)
- [PlanExecutionTest.java:1-299](file://common/src/test/java/dev/engine_room/flywheel/impl/task/PlanExecutionTest.java#L1-L299)

## 性能考量
- 线程数选择：
  - 默认按CPU核数计算“最优线程数”，避免过多上下文切换。
  - 可通过FlwConfig.workerThreads强制指定或回退串行。
- 任务粒度：
  - 建议将大任务拆分为与threadCount相当的小任务，减少队列拥塞。
- 同步策略：
  - 优先使用syncUntil/syncWhile按需推进，避免无谓的忙等。
  - 使用syncPoint作为兜底，确保所有任务完成后再继续。
- 错误处理：
  - 每个线程对异常进行限流日志，避免日志风暴掩盖真实问题。
- 内存与锁：
  - WaitGroup采用原子计数与短自旋，减少睡眠开销。
  - ThreadGroupNotifier使用对象监视器，唤醒开销低。

## 故障排查指南
- 常见异常：
  - 在停止的执行器上提交任务会抛出非法状态异常。检查是否在stopWorkers之后仍提交任务。
- 任务未执行：
  - 确认执行器已startWorkers且running为true。
  - 检查任务是否被正确入队与通知。
- 死锁或卡住：
  - 避免在任务中再次提交需要同步的条件，优先使用Flag+syncUntil。
  - 谨慎使用syncPoint，仅在确需等待全部任务时使用。
- 日志风暴：
  - 若出现大量错误日志，系统会自动限流，先定位根因再调整任务逻辑。

章节来源
- [ParallelTaskExecutor.java:1-247](file://common/src/main/java/dev/engine_room/flywheel/impl/task/ParallelTaskExecutor.java#L1-L247)
- [PlanExecutionTest.java:1-299](file://common/src/test/java/dev/engine_room/flywheel/impl/task/PlanExecutionTest.java#L1-L299)

## 结论
Flywheel的任务执行API通过简洁的TaskExecutor与Plan抽象，提供了灵活的异步任务调度与组合能力。并行执行器采用工作窃取与轻量同步原语，兼顾吞吐与延迟；串行执行器提供稳定回退。借助Flag与RaisePlan可实现事件驱动的依赖编排。合理配置线程数、拆分任务粒度、选择合适的同步策略，可获得稳定高效的执行效果。

## 附录：使用示例与最佳实践
以下示例展示如何创建和执行复杂的多线程任务，包括任务分解、错误处理和性能监控。为避免泄露实现细节，示例仅给出步骤与参考路径，不包含具体代码内容。

- 创建与提交任务
  - 使用Plan.of或SimplePlan.of包装Runnable，并通过execute提交到TaskExecutor。
  - 参考路径：[Plan.java:1-42](file://common/src/api/java/dev/engine_room/flywheel/api/task/Plan.java#L1-L42)、[PlanExecutionTest.java:1-299](file://common/src/test/java/dev/engine_room/flywheel/impl/task/PlanExecutionTest.java#L1-L299)
- 顺序与并行组合
  - 使用then进行顺序执行，and进行并行执行。
  - 参考路径：[Plan.java:1-42](file://common/src/api/java/dev/engine_room/flywheel/api/task/Plan.java#L1-L42)、[PlanCompositionTest.java:1-20](file://common/src/test/java/dev/engine_room/flywheel/lib/task/PlanCompositionTest.java#L1-L20)
- 依赖与事件驱动
  - 使用Flag与RaisePlan标记阶段完成，配合syncUntil等待特定条件。
  - 参考路径：[Flag.java:1-71](file://common/src/main/java/dev/engine_room/flywheel/impl/task/Flag.java#L1-L71)、[RaisePlan.java:1-17](file://common/src/main/java/dev/engine_room/flywheel/impl/task/RaisePlan.java#L1-L17)、[PlanExecutionTest.java:1-299](file://common/src/test/java/dev/engine_room/flywheel/impl/task/PlanExecutionTest.java#L1-L299)
- 错误处理
  - 在任务内捕获异常并上报，避免影响其他任务；利用内置限流日志避免风暴。
  - 参考路径：[ParallelTaskExecutor.java:1-247](file://common/src/main/java/dev/engine_room/flywheel/impl/task/ParallelTaskExecutor.java#L1-L247)
- 性能监控
  - 使用threadCount估算任务切分粒度；通过syncUntil/syncWhile观察进度；必要时用syncPoint做全量等待。
  - 参考路径：[TaskExecutor.java:1-18](file://common/src/api/java/dev/engine_room/flywheel/api/task/TaskExecutor.java#L1-L18)、[TaskExecutorImpl.java:1-42](file://common/src/main/java/dev/engine_room/flywheel/impl/task/TaskExecutorImpl.java#L1-L42)
- 线程池配置
  - 通过FlwConfig.workerThreads设置线程数；0表示串行，负数表示自动最优，正数限制范围。
  - 参考路径：[FlwConfig.java:1-19](file://common/src/main/java/dev/engine_room/flywheel/impl/FlwConfig.java#L1-L19)、[FlwTaskExecutor.java:1-72](file://common/src/main/java/dev/engine_room/flywheel/impl/task/FlwTaskExecutor.java#L1-L72)