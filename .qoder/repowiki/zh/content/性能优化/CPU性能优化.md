# CPU性能优化

<cite>
**本文引用的文件**   
- [FlwTaskExecutor.java](file://common/src/main/java/dev/engine_room/flywheel/impl/task/FlwTaskExecutor.java)
- [ParallelTaskExecutor.java](file://common/src/main/java/dev/engine_room/flywheel/impl/task/ParallelTaskExecutor.java)
- [SerialTaskExecutor.java](file://common/src/main/java/dev/engine_room/flywheel/impl/task/SerialTaskExecutor.java)
- [TaskExecutorImpl.java](file://common/src/main/java/dev/engine_room/flywheel/impl/task/TaskExecutorImpl.java)
- [ThreadGroupNotifier.java](file://common/src/main/java/dev/engine_room/flywheel/impl/task/ThreadGroupNotifier.java)
- [WaitGroup.java](file://common/src/main/java/dev/engine_room/flywheel/impl/task/WaitGroup.java)
- [Flag.java](file://common/src/main/java/dev/engine_room/flywheel/impl/task/Flag.java)
- [BandedPrimeLimiter.java](file://common/src/main/java/dev/engine_room/flywheel/impl/visual/BandedPrimeLimiter.java)
- [Plan.java](file://common/src/api/java/dev/engine_room/flywheel/api/task/Plan.java)
- [TaskExecutor.java](file://common/src/api/java/dev/engine_room/flywheel/api/task/TaskExecutor.java)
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
本文件聚焦Flywheel在CPU侧的性能优化，围绕任务执行器的并行化策略、线程池配置与调度优化展开，并深入解析帧率限制算法（BandedPrimeLimiter）与CPU时间片管理。文档同时提供多线程编程最佳实践、锁优化建议、缓存友好的数据结构设计思路，以及使用主流CPU性能分析工具定位热点与调优的实践方法。最后给出可复用的性能测试案例模板与“优化前后对比”的评估框架，帮助读者在实际工程中落地优化。

## 项目结构
与CPU性能相关的代码主要分布在以下模块：
- API层：定义任务计划与执行器接口（Plan、TaskExecutor）。
- 实现层：串行/并行任务执行器、等待组、通知器、标志位等并发原语。
- 视觉层：帧率限制器（BandedPrimeLimiter），用于控制渲染循环的时间片分配。

```mermaid
graph TB
subgraph "API"
Plan["Plan"]
TaskExecutor["TaskExecutor"]
end
subgraph "实现"
FlwTaskExecutor["FlwTaskExecutor"]
ParallelTaskExecutor["ParallelTaskExecutor"]
SerialTaskExecutor["SerialTaskExecutor"]
TaskExecutorImpl["TaskExecutorImpl"]
WaitGroup["WaitGroup"]
ThreadGroupNotifier["ThreadGroupNotifier"]
Flag["Flag"]
end
subgraph "视觉"
BandedPrimeLimiter["BandedPrimeLimiter"]
end
Plan --> TaskExecutor
TaskExecutor --> FlwTaskExecutor
FlwTaskExecutor --> ParallelTaskExecutor
FlwTaskExecutor --> SerialTaskExecutor
ParallelTaskExecutor --> WaitGroup
ParallelTaskExecutor --> ThreadGroupNotifier
ParallelTaskExecutor --> Flag
SerialTaskExecutor --> WaitGroup
SerialTaskExecutor --> Flag
BandedPrimeLimiter --> |"帧率/时间片"| 主循环
```

**图表来源** 
- [Plan.java](file://common/src/api/java/dev/engine_room/flywheel/api/task/Plan.java)
- [TaskExecutor.java](file://common/src/api/java/dev/engine_room/flywheel/api/task/TaskExecutor.java)
- [FlwTaskExecutor.java](file://common/src/main/java/dev/engine_room/flywheel/impl/task/FlwTaskExecutor.java)
- [ParallelTaskExecutor.java](file://common/src/main/java/dev/engine_room/flywheel/impl/task/ParallelTaskExecutor.java)
- [SerialTaskExecutor.java](file://common/src/main/java/dev/engine_room/flywheel/impl/task/SerialTaskExecutor.java)
- [TaskExecutorImpl.java](file://common/src/main/java/dev/engine_room/flywheel/impl/task/TaskExecutorImpl.java)
- [WaitGroup.java](file://common/src/main/java/dev/engine_room/flywheel/impl/task/WaitGroup.java)
- [ThreadGroupNotifier.java](file://common/src/main/java/dev/engine_room/flywheel/impl/task/ThreadGroupNotifier.java)
- [Flag.java](file://common/src/main/java/dev/engine_room/flywheel/impl/task/Flag.java)
- [BandedPrimeLimiter.java](file://common/src/main/java/dev/engine_room/flywheel/impl/visual/BandedPrimeLimiter.java)

**章节来源**
- [Plan.java](file://common/src/api/java/dev/engine_room/flywheel/api/task/Plan.java)
- [TaskExecutor.java](file://common/src/api/java/dev/engine_room/flywheel/api/task/TaskExecutor.java)
- [FlwTaskExecutor.java](file://common/src/main/java/dev/engine_room/flywheel/impl/task/FlwTaskExecutor.java)
- [ParallelTaskExecutor.java](file://common/src/main/java/dev/engine_room/flywheel/impl/task/ParallelTaskExecutor.java)
- [SerialTaskExecutor.java](file://common/src/main/java/dev/engine_room/flywheel/impl/task/SerialTaskExecutor.java)
- [TaskExecutorImpl.java](file://common/src/main/java/dev/engine_room/flywheel/impl/task/TaskExecutorImpl.java)
- [WaitGroup.java](file://common/src/main/java/dev/engine_room/flywheel/impl/task/WaitGroup.java)
- [ThreadGroupNotifier.java](file://common/src/main/java/dev/engine_room/flywheel/impl/task/ThreadGroupNotifier.java)
- [Flag.java](file://common/src/main/java/dev/engine_room/flywheel/impl/task/Flag.java)
- [BandedPrimeLimiter.java](file://common/src/main/java/dev/engine_room/flywheel/impl/visual/BandedPrimeLimiter.java)

## 核心组件
- 任务计划与执行器接口
  - Plan：描述任务的有向无环图（DAG）结构与依赖关系，便于按阶段拆分与调度。
  - TaskExecutor：统一的任务提交与执行入口，屏蔽串行/并行差异。
- 执行器实现
  - SerialTaskExecutor：单线程顺序执行，适合强依赖或不可并行的任务。
  - ParallelTaskExecutor：基于线程池的并行执行，支持阶段内并行、阶段间同步。
  - FlwTaskExecutor / TaskExecutorImpl：组合与适配层，负责生命周期管理与默认策略选择。
- 并发原语
  - WaitGroup：跨线程的阶段同步计数。
  - ThreadGroupNotifier：线程间事件通知，减少忙等。
  - Flag：轻量级布尔标志，用于快速路径短路或状态标记。
- 帧率限制
  - BandedPrimeLimiter：通过质数带与自适应休眠/让步策略，平滑目标帧率并降低抖动。

**章节来源**
- [Plan.java](file://common/src/api/java/dev/engine_room/flywheel/api/task/Plan.java)
- [TaskExecutor.java](file://common/src/api/java/dev/engine_room/flywheel/api/task/TaskExecutor.java)
- [SerialTaskExecutor.java](file://common/src/main/java/dev/engine_room/flywheel/impl/task/SerialTaskExecutor.java)
- [ParallelTaskExecutor.java](file://common/src/main/java/dev/engine_room/flywheel/impl/task/ParallelTaskExecutor.java)
- [FlwTaskExecutor.java](file://common/src/main/java/dev/engine_room/flywheel/impl/task/FlwTaskExecutor.java)
- [TaskExecutorImpl.java](file://common/src/main/java/dev/engine_room/flywheel/impl/task/TaskExecutorImpl.java)
- [WaitGroup.java](file://common/src/main/java/dev/engine_room/flywheel/impl/task/WaitGroup.java)
- [ThreadGroupNotifier.java](file://common/src/main/java/dev/engine_room/flywheel/impl/task/ThreadGroupNotifier.java)
- [Flag.java](file://common/src/main/java/dev/engine_room/flywheel/impl/task/Flag.java)
- [BandedPrimeLimiter.java](file://common/src/main/java/dev/engine_room/flywheel/impl/visual/BandedPrimeLimiter.java)

## 架构总览
下图展示了从任务计划到执行、再到帧率限制的端到端流程。

```mermaid
sequenceDiagram
participant App as "应用/渲染循环"
participant Plan as "Plan"
participant Exec as "TaskExecutor(串行/并行)"
participant Pool as "线程池"
participant WG as "WaitGroup"
participant Notifier as "ThreadGroupNotifier"
participant Limiter as "BandedPrimeLimiter"
App->>Plan : "构建任务DAG"
App->>Exec : "提交计划"
alt 串行模式
Exec-->>App : "顺序执行各阶段"
else 并行模式
Exec->>Pool : "按阶段分发任务"
loop 阶段内并行
Pool-->>Exec : "任务完成回调"
Exec->>WG : "计数递减"
end
Exec->>WG : "等待阶段结束"
Exec->>Notifier : "通知下一阶段"
end
App->>Limiter : "计算帧间隔/休眠"
Limiter-->>App : "返回下一帧开始时间"
```

**图表来源** 
- [Plan.java](file://common/src/api/java/dev/engine_room/flywheel/api/task/Plan.java)
- [TaskExecutor.java](file://common/src/api/java/dev/engine_room/flywheel/api/task/TaskExecutor.java)
- [ParallelTaskExecutor.java](file://common/src/main/java/dev/engine_room/flywheel/impl/task/ParallelTaskExecutor.java)
- [SerialTaskExecutor.java](file://common/src/main/java/dev/engine_room/flywheel/impl/task/SerialTaskExecutor.java)
- [WaitGroup.java](file://common/src/main/java/dev/engine_room/flywheel/impl/task/WaitGroup.java)
- [ThreadGroupNotifier.java](file://common/src/main/java/dev/engine_room/flywheel/impl/task/ThreadGroupNotifier.java)
- [BandedPrimeLimiter.java](file://common/src/main/java/dev/engine_room/flywheel/impl/visual/BandedPrimeLimiter.java)

## 详细组件分析

### 任务执行器与并行化策略
- 串行执行器（SerialTaskExecutor）
  - 适用场景：存在严格先后依赖、不可重入或共享可变状态的任务。
  - 特点：零线程切换开销，避免锁竞争；但无法利用多核。
- 并行执行器（ParallelTaskExecutor）
  - 适用场景：阶段内任务相互独立、计算密集且可分割的工作负载。
  - 关键机制：
    - 阶段划分：将DAG切分为若干阶段，阶段内并行，阶段间同步。
    - 线程池：根据CPU核心数与工作负载特征动态调整大小。
    - 同步原语：WaitGroup统计阶段任务完成数，ThreadGroupNotifier触发下一阶段。
    - 快速路径：Flag用于短路检查，减少不必要的等待。
- 执行器适配（FlwTaskExecutor / TaskExecutorImpl）
  - 职责：封装创建、生命周期管理、默认策略选择（如自动选择串行/并行）。
  - 扩展点：允许注入自定义线程池或调度策略。

```mermaid
classDiagram
class TaskExecutor {
+submit(plan) void
+execute() void
}
class SerialTaskExecutor {
+execute() void
}
class ParallelTaskExecutor {
-threadPool
-waitGroup
-notifier
-flags
+execute() void
-dispatchStage(stage) void
-waitForStage() void
}
class FlwTaskExecutor {
+createExecutor(mode) TaskExecutor
}
class TaskExecutorImpl {
+run() void
}
class WaitGroup {
+add(n) void
+done() void
+wait() void
}
class ThreadGroupNotifier {
+notify() void
+await() void
}
class Flag {
+set() void
+isSet() boolean
}
TaskExecutor <|.. SerialTaskExecutor
TaskExecutor <|.. ParallelTaskExecutor
FlwTaskExecutor --> TaskExecutor : "创建/选择"
ParallelTaskExecutor --> WaitGroup : "使用"
ParallelTaskExecutor --> ThreadGroupNotifier : "使用"
ParallelTaskExecutor --> Flag : "使用"
```

**图表来源** 
- [TaskExecutor.java](file://common/src/api/java/dev/engine_room/flywheel/api/task/TaskExecutor.java)
- [SerialTaskExecutor.java](file://common/src/main/java/dev/engine_room/flywheel/impl/task/SerialTaskExecutor.java)
- [ParallelTaskExecutor.java](file://common/src/main/java/dev/engine_room/flywheel/impl/task/ParallelTaskExecutor.java)
- [FlwTaskExecutor.java](file://common/src/main/java/dev/engine_room/flywheel/impl/task/FlwTaskExecutor.java)
- [TaskExecutorImpl.java](file://common/src/main/java/dev/engine_room/flywheel/impl/task/TaskExecutorImpl.java)
- [WaitGroup.java](file://common/src/main/java/dev/engine_room/flywheel/impl/task/WaitGroup.java)
- [ThreadGroupNotifier.java](file://common/src/main/java/dev/engine_room/flywheel/impl/task/ThreadGroupNotifier.java)
- [Flag.java](file://common/src/main/java/dev/engine_room/flywheel/impl/task/Flag.java)

**章节来源**
- [SerialTaskExecutor.java](file://common/src/main/java/dev/engine_room/flywheel/impl/task/SerialTaskExecutor.java)
- [ParallelTaskExecutor.java](file://common/src/main/java/dev/engine_room/flywheel/impl/task/ParallelTaskExecutor.java)
- [FlwTaskExecutor.java](file://common/src/main/java/dev/engine_room/flywheel/impl/task/FlwTaskExecutor.java)
- [TaskExecutorImpl.java](file://common/src/main/java/dev/engine_room/flywheel/impl/task/TaskExecutorImpl.java)
- [WaitGroup.java](file://common/src/main/java/dev/engine_room/flywheel/impl/task/WaitGroup.java)
- [ThreadGroupNotifier.java](file://common/src/main/java/dev/engine_room/flywheel/impl/task/ThreadGroupNotifier.java)
- [Flag.java](file://common/src/main/java/dev/engine_room/flywheel/impl/task/Flag.java)

### 帧率限制算法与CPU时间片管理（BandedPrimeLimiter）
- 设计目标
  - 稳定目标帧率，抑制抖动，避免过度占用CPU。
  - 在不同硬件上自适应休眠/让步策略，平衡功耗与流畅度。
- 核心思想
  - 质数带：以一组质数为周期采样，结合历史帧耗时估计，动态调整休眠时长。
  - 自适应：当实际帧时延偏离目标时，逐步修正休眠时间，避免过冲。
  - 让步优先：在低负载或系统繁忙时，优先yield而非长时间休眠，提升响应性。
- 典型流程
  - 记录当前帧耗时与目标帧间隔。
  - 计算误差（目标-实际），结合质数带权重更新休眠时长。
  - 若误差为正且超过阈值则休眠，否则让步或直接继续下一帧。

```mermaid
flowchart TD
Start(["进入帧"]) --> Measure["测量上一帧耗时"]
Measure --> ComputeTarget["计算目标帧间隔"]
ComputeTarget --> ErrorCalc["计算误差 = 目标 - 实际"]
ErrorCalc --> BandUpdate["按质数带更新休眠权重"]
BandUpdate --> Decision{"误差 > 阈值?"}
Decision --> |是| Sleep["休眠指定时长"]
Decision --> |否| YieldOrContinue{"系统繁忙?"}
YieldOrContinue --> |是| Yield["线程让步"]
YieldOrContinue --> |否| Continue["直接进入下一帧"]
Sleep --> Next["下一帧"]
Yield --> Next
Continue --> Next
```

**图表来源** 
- [BandedPrimeLimiter.java](file://common/src/main/java/dev/engine_room/flywheel/impl/visual/BandedPrimeLimiter.java)

**章节来源**
- [BandedPrimeLimiter.java](file://common/src/main/java/dev/engine_room/flywheel/impl/visual/BandedPrimeLimiter.java)

### 任务调度优化要点
- 阶段粒度
  - 将DAG划分为合适的阶段，使阶段内任务尽量独立且负载均衡。
- 线程池规模
  - 计算密集型：接近物理核心数。
  - I/O或阻塞型：适当放大，避免线程饥饿。
- 同步与通知
  - 使用WaitGroup进行阶段计数，避免轮询。
  - 使用ThreadGroupNotifier进行阶段间事件驱动，减少忙等。
- 快速路径
  - 用Flag短路常见分支，减少锁与条件判断开销。

**章节来源**
- [ParallelTaskExecutor.java](file://common/src/main/java/dev/engine_room/flywheel/impl/task/ParallelTaskExecutor.java)
- [WaitGroup.java](file://common/src/main/java/dev/engine_room/flywheel/impl/task/WaitGroup.java)
- [ThreadGroupNotifier.java](file://common/src/main/java/dev/engine_room/flywheel/impl/task/ThreadGroupNotifier.java)
- [Flag.java](file://common/src/main/java/dev/engine_room/flywheel/impl/task/Flag.java)

## 依赖关系分析
- 耦合与内聚
  - TaskExecutor为抽象入口，具体实现隔离了串行/并行细节，提高内聚性。
  - ParallelTaskExecutor依赖WaitGroup、ThreadGroupNotifier、Flag等轻量原语，降低外部耦合。
- 潜在循环依赖
  - 通过接口解耦（Plan、TaskExecutor）避免循环引用。
- 外部依赖
  - 线程池由平台或上层注入，便于替换与测试。

```mermaid
graph LR
Plan["Plan"] --> TaskExecutor["TaskExecutor"]
TaskExecutor --> SerialTaskExecutor["SerialTaskExecutor"]
TaskExecutor --> ParallelTaskExecutor["ParallelTaskExecutor"]
ParallelTaskExecutor --> WaitGroup["WaitGroup"]
ParallelTaskExecutor --> ThreadGroupNotifier["ThreadGroupNotifier"]
ParallelTaskExecutor --> Flag["Flag"]
```

**图表来源** 
- [Plan.java](file://common/src/api/java/dev/engine_room/flywheel/api/task/Plan.java)
- [TaskExecutor.java](file://common/src/api/java/dev/engine_room/flywheel/api/task/TaskExecutor.java)
- [SerialTaskExecutor.java](file://common/src/main/java/dev/engine_room/flywheel/impl/task/SerialTaskExecutor.java)
- [ParallelTaskExecutor.java](file://common/src/main/java/dev/engine_room/flywheel/impl/task/ParallelTaskExecutor.java)
- [WaitGroup.java](file://common/src/main/java/dev/engine_room/flywheel/impl/task/WaitGroup.java)
- [ThreadGroupNotifier.java](file://common/src/main/java/dev/engine_room/flywheel/impl/task/ThreadGroupNotifier.java)
- [Flag.java](file://common/src/main/java/dev/engine_room/flywheel/impl/task/Flag.java)

**章节来源**
- [Plan.java](file://common/src/api/java/dev/engine_room/flywheel/api/task/Plan.java)
- [TaskExecutor.java](file://common/src/api/java/dev/engine_room/flywheel/api/task/TaskExecutor.java)
- [ParallelTaskExecutor.java](file://common/src/main/java/dev/engine_room/flywheel/impl/task/ParallelTaskExecutor.java)
- [SerialTaskExecutor.java](file://common/src/main/java/dev/engine_room/flywheel/impl/task/SerialTaskExecutor.java)
- [WaitGroup.java](file://common/src/main/java/dev/engine_room/flywheel/impl/task/WaitGroup.java)
- [ThreadGroupNotifier.java](file://common/src/main/java/dev/engine_room/flywheel/impl/task/ThreadGroupNotifier.java)
- [Flag.java](file://common/src/main/java/dev/engine_room/flywheel/impl/task/Flag.java)

## 性能考量
- 多线程编程最佳实践
  - 明确任务边界与数据所有权，避免共享可变状态。
  - 使用无锁或细粒度锁，优先原子操作与区间分段处理。
  - 避免在热路径上进行对象分配与GC压力大的操作。
- 锁优化
  - 合并小锁为大段临界区以减少上下文切换。
  - 使用读写分离、分段锁或并发容器降低竞争。
- 缓存友好数据结构
  - 使用连续内存布局（数组、紧凑结构体），减少缓存未命中。
  - 按访问模式组织数据（如SoA vs AoS），提升预取效率。
- 线程池配置
  - 计算密集型：线程数≈CPU核心数。
  - I/O密集型：线程数≈核心数×(1+平均等待时间/平均服务时间)。
  - 监控队列长度与线程利用率，动态扩缩容。
- 帧率与时间片
  - 合理设置目标帧率，避免过高导致CPU飙升。
  - 混合使用休眠与让步，兼顾功耗与响应性。

[本节为通用指导，不直接分析具体文件]

## 故障排查指南
- 常见问题
  - 阶段死锁：WaitGroup计数不一致或未正确done。
  - 线程饥饿：线程池过小或任务阻塞过长。
  - 帧率抖动：休眠参数不稳定或系统时钟精度不足。
- 诊断步骤
  - 启用任务执行日志，记录阶段开始/结束时间与线程ID。
  - 使用线程转储分析阻塞点与锁竞争。
  - 采集CPU热点（见下节工具），定位热点函数与调用栈。
- 修复建议
  - 确保每个任务完成后调用done，异常路径也要保证计数一致。
  - 对阻塞任务使用超时与取消机制。
  - 调整BandedPrimeLimiter参数，增加平滑窗口或降低增益。

**章节来源**
- [WaitGroup.java](file://common/src/main/java/dev/engine_room/flywheel/impl/task/WaitGroup.java)
- [ParallelTaskExecutor.java](file://common/src/main/java/dev/engine_room/flywheel/impl/task/ParallelTaskExecutor.java)
- [BandedPrimeLimiter.java](file://common/src/main/java/dev/engine_room/flywheel/impl/visual/BandedPrimeLimiter.java)

## 结论
Flywheel的CPU性能优化围绕“清晰的任务分层、合理的并行策略、高效的同步原语与稳定的帧率控制”展开。通过串行/并行执行器的灵活切换、WaitGroup与ThreadGroupNotifier的低开销同步、以及BandedPrimeLimiter的自适应帧率控制，可在不同硬件与工作负载下取得稳定而高效的性能表现。配合科学的性能分析与持续调优，可进一步释放多核潜力并降低能耗。

[本节为总结性内容，不直接分析具体文件]

## 附录

### 性能分析工具与使用方法
- Linux
  - perf top/record：采集CPU热点与火焰图。
  - ftrace：跟踪内核调度与延迟。
  - eBPF/bpftrace：细粒度探针与统计。
- Windows
  - VTune Profiler：深度CPU热点与线程分析。
  - Visual Studio Profiler：集成式性能剖析。
  - xperf/WPA：事件追踪与分析。
- macOS
  - Instruments：Time Profiler、Core Animation等。
- Java专用
  - JFR/JMC：事件驱动的运行时剖析。
  - async-profiler：低开销火焰图生成。
  - GC日志与堆转储：识别分配热点与GC停顿。

[本节为通用指导，不直接分析具体文件]

### 热点代码识别与优化技巧
- 识别热点
  - 使用火焰图定位Top函数与调用链。
  - 关注锁获取次数、上下文切换、缓存未命中率。
- 优化技巧
  - 减少锁范围与持有时间，避免长临界区。
  - 批量处理与流水线化，提升吞吐。
  - 使用对象池与内存池降低分配与GC压力。
  - 数据局部性优化：结构体对齐、分块遍历。

[本节为通用指导，不直接分析具体文件]

### 性能测试案例与对比评估框架
- 测试用例设计
  - 基准负载：固定数量的独立任务，覆盖CPU密集与I/O混合场景。
  - 变参测试：改变线程池大小、阶段粒度、休眠策略。
- 指标采集
  - 吞吐量（任务/秒）、延迟分布（P50/P95/P99）、CPU利用率、上下文切换次数。
- 对比方法
  - 基线：串行执行器或默认线程池配置。
  - 优化后：并行执行器+调优后的线程池与帧率参数。
  - 统计显著性：多次运行取均值与方差，绘制折线图/箱线图。

[本节为通用指导，不直接分析具体文件]