# CPU优化

<cite>
**本文引用的文件**   
- [Plan.java](file://common/src/api/java/dev/engine_room/flywheel/api/task/Plan.java)
- [TaskExecutorImpl.java](file://common/src/main/java/dev/engine_room/flywheel/impl/task/TaskExecutorImpl.java)
- [ParallelTaskExecutor.java](file://common/src/main/java/dev/engine_room/flywheel/impl/task/ParallelTaskExecutor.java)
- [SerialTaskExecutor.java](file://common/src/main/java/dev/engine_room/flywheel/impl/task/SerialTaskExecutor.java)
- [WaitGroup.java](file://common/src/main/java/dev/engine_room/flywheel/impl/task/WaitGroup.java)
- [ThreadGroupNotifier.java](file://common/src/main/java/dev/engine_room/flywheel/impl/task/ThreadGroupNotifier.java)
- [Flag.java](file://common/src/main/java/dev/engine_room/flywheel/impl/task/Flag.java)
- [RaisePlan.java](file://common/src/main/java/dev/engine_room/flywheel/impl/task/RaisePlan.java)
- [FlwDebugInfo.java](file://common/src/main/java/dev/engine_room/flywheel/impl/FlwDebugInfo.java)
- [FlwMemoryTracker.java](file://common/src/lib/java/dev/engine_room/flywheel/lib/memory/FlwMemoryTracker.java)
- [VertexView.java](file://common/src/lib/java/dev/engine_room/flywheel/lib/vertex/VertexView.java)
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
7. [性能考量与优化策略](#性能考量与优化策略)
8. [故障排查指南](#故障排查指南)
9. [结论](#结论)
10. [附录](#附录)

## 简介
本指南面向计算密集型任务的CPU优化，围绕任务计划、并行执行器、同步原语与内存访问模式展开。文档基于仓库中的任务执行子系统（Plan、TaskExecutor、WaitGroup、Flag等）与调试/内存跟踪工具，提供：
- 算法复杂度优化思路
- 并行计算与SIMD利用建议
- 多线程负载均衡、调度与线程池配置
- 异步任务执行最佳实践（Plan任务计划、WaitGroup协调、错误处理）
- 性能分析方法与瓶颈识别技巧
- 多线程安全考虑与调试方法

## 项目结构
与CPU优化密切相关的代码集中在以下模块：
- API层：Plan接口定义任务计划组合与执行契约
- 实现层：串行/并行执行器、等待组、通知器、标志位
- 辅助层：内存追踪、顶点视图的零拷贝批量复制
- 测试层：验证计划编排、同步与并发行为

```mermaid
graph TB
subgraph "API"
P["Plan 接口"]
end
subgraph "实现"
TEI["TaskExecutorImpl 接口扩展"]
STE["SerialTaskExecutor"]
PTE["ParallelTaskExecutor"]
WG["WaitGroup"]
TGN["ThreadGroupNotifier"]
F["Flag"]
RP["RaisePlan"]
end
subgraph "辅助"
MTR["FlwMemoryTracker"]
VV["VertexView"]
end
subgraph "测试"
PET["PlanExecutionTest"]
WGT["WaitGroupTest"]
end
P --> TEI
TEI --> STE
TEI --> PTE
PTE --> WG
PTE --> TGN
RP --> F
PET --> PTE
PET --> P
WGT --> WG
MTR -.-> PET
VV -.-> PET
```

图表来源
- [Plan.java:1-42](file://common/src/api/java/dev/engine_room/flywheel/api/task/Plan.java#L1-L42)
- [TaskExecutorImpl.java:1-42](file://common/src/main/java/dev/engine_room/flywheel/impl/task/TaskExecutorImpl.java#L1-L42)
- [ParallelTaskExecutor.java:1-247](file://common/src/main/java/dev/engine_room/flywheel/impl/task/ParallelTaskExecutor.java#L1-L247)
- [SerialTaskExecutor.java:1-35](file://common/src/main/java/dev/engine_room/flywheel/impl/task/SerialTaskExecutor.java#L1-L35)
- [WaitGroup.java:1-51](file://common/src/main/java/dev/engine_room/flywheel/impl/task/WaitGroup.java#L1-L51)
- [ThreadGroupNotifier.java:1-19](file://common/src/main/java/dev/engine_room/flywheel/impl/task/ThreadGroupNotifier.java#L1-L19)
- [Flag.java:1-71](file://common/src/main/java/dev/engine_room/flywheel/impl/task/Flag.java#L1-L71)
- [RaisePlan.java:1-17](file://common/src/main/java/dev/engine_room/flywheel/impl/task/RaisePlan.java#L1-L17)
- [PlanExecutionTest.java:1-299](file://common/src/test/java/dev/engine_room/flywheel/impl/task/PlanExecutionTest.java#L1-L299)
- [WaitGroupTest.java:1-22](file://common/src/test/java/dev/engine_room/flywheel/impl/task/WaitGroupTest.java#L1-L22)

章节来源
- [Plan.java:1-42](file://common/src/api/java/dev/engine_room/flywheel/api/task/Plan.java#L1-L42)
- [TaskExecutorImpl.java:1-42](file://common/src/main/java/dev/engine_room/flywheel/impl/task/TaskExecutorImpl.java#L1-L42)
- [ParallelTaskExecutor.java:1-247](file://common/src/main/java/dev/engine_room/flywheel/impl/task/ParallelTaskExecutor.java#L1-L247)
- [SerialTaskExecutor.java:1-35](file://common/src/main/java/dev/engine_room/flywheel/impl/task/SerialTaskExecutor.java#L1-L35)
- [WaitGroup.java:1-51](file://common/src/main/java/dev/engine_room/flywheel/impl/task/WaitGroup.java#L1-L51)
- [ThreadGroupNotifier.java:1-19](file://common/src/main/java/dev/engine_room/flywheel/impl/task/ThreadGroupNotifier.java#L1-L19)
- [Flag.java:1-71](file://common/src/main/java/dev/engine_room/flywheel/impl/task/Flag.java#L1-L71)
- [RaisePlan.java:1-17](file://common/src/main/java/dev/engine_room/flywheel/impl/task/RaisePlan.java#L1-L17)
- [PlanExecutionTest.java:1-299](file://common/src/test/java/dev/engine_room/flywheel/impl/task/PlanExecutionTest.java#L1-L299)
- [WaitGroupTest.java:1-22](file://common/src/test/java/dev/engine_room/flywheel/impl/task/WaitGroupTest.java#L1-L22)

## 核心组件
- Plan：描述可执行的计划单元，支持顺序then与并行and组合，统一execute接口并约定onCompletion回调
- TaskExecutorImpl：扩展了条件同步能力（syncUntil/syncWhile）和全量同步点（syncPoint）
- ParallelTaskExecutor：工作窃取式线程池，内部维护任务队列、等待组与线程通知器，具备错误限流日志
- SerialTaskExecutor：单线程执行器，用于无并发场景或测试
- WaitGroup：轻量计数器，支持自旋等待与超时返回
- ThreadGroupNotifier：基于对象监视器的线程唤醒机制
- Flag：原子布尔标志，配合RaisePlan进行事件驱动同步
- RaisePlan：将Flag置位的简单计划，便于在流水线中插入同步点

章节来源
- [Plan.java:1-42](file://common/src/api/java/dev/engine_room/flywheel/api/task/Plan.java#L1-L42)
- [TaskExecutorImpl.java:1-42](file://common/src/main/java/dev/engine_room/flywheel/impl/task/TaskExecutorImpl.java#L1-L42)
- [ParallelTaskExecutor.java:1-247](file://common/src/main/java/dev/engine_room/flywheel/impl/task/ParallelTaskExecutor.java#L1-L247)
- [SerialTaskExecutor.java:1-35](file://common/src/main/java/dev/engine_room/flywheel/impl/task/SerialTaskExecutor.java#L1-L35)
- [WaitGroup.java:1-51](file://common/src/main/java/dev/engine_room/flywheel/impl/task/WaitGroup.java#L1-L51)
- [ThreadGroupNotifier.java:1-19](file://common/src/main/java/dev/engine_room/flywheel/impl/task/ThreadGroupNotifier.java#L1-L19)
- [Flag.java:1-71](file://common/src/main/java/dev/engine_room/flywheel/impl/task/Flag.java#L1-L71)
- [RaisePlan.java:1-17](file://common/src/main/java/dev/engine_room/flywheel/impl/task/RaisePlan.java#L1-L17)

## 架构总览
下图展示了Plan到执行器的调用链以及关键同步点：

```mermaid
sequenceDiagram
participant Caller as "调用方"
participant Plan as "Plan"
participant Exec as "TaskExecutor(Parallel/Serial)"
participant Q as "任务队列"
participant WT as "WorkerThread"
participant WG as "WaitGroup"
participant Notifier as "ThreadGroupNotifier"
Caller->>Plan : execute(executor, context, onCompletion)
Plan->>Exec : execute(task)
Exec->>Q : add(task)
Exec->>WG : add()
Exec->>Notifier : postNotification()
Note over Q,WT : Worker从队列取任务执行
WT->>WT : task.run()
WT->>WG : done()
alt 主线程需要等待
Caller->>Exec : syncUntil/syncWhile/syncPoint
Exec->>Q : pollLast()
alt 有任务
Exec->>Exec : processTask()
else 无任务
Exec->>WG : await(timeout)
end
end
```

图表来源
- [Plan.java:1-42](file://common/src/api/java/dev/engine_room/flywheel/api/task/Plan.java#L1-L42)
- [ParallelTaskExecutor.java:1-247](file://common/src/main/java/dev/engine_room/flywheel/impl/task/ParallelTaskExecutor.java#L1-L247)
- [TaskExecutorImpl.java:1-42](file://common/src/main/java/dev/engine_room/flywheel/impl/task/TaskExecutorImpl.java#L1-L42)
- [WaitGroup.java:1-51](file://common/src/main/java/dev/engine_room/flywheel/impl/task/WaitGroup.java#L1-L51)
- [ThreadGroupNotifier.java:1-19](file://common/src/main/java/dev/engine_room/flywheel/impl/task/ThreadGroupNotifier.java#L1-L19)

## 详细组件分析

### 并行执行器 ParallelTaskExecutor
- 设计要点
  - 工作窃取：Worker从队首取任务，主线程从队尾消费以减小竞争
  - 低优先级线程：降低对主循环的干扰
  - 短自旋+等待：减少延迟，避免频繁阻塞
  - 错误限流：防止异常风暴导致日志洪泛
- 同步机制
  - WaitGroup计数活跃任务数，await带超时自旋
  - ThreadGroupNotifier用于唤醒等待的Worker
- 性能影响
  - 队列操作为O(1)，整体吞吐受限于任务粒度与CPU核心数
  - 自旋窗口极短，适合高频率小任务

```mermaid
classDiagram
class ParallelTaskExecutor {
+threadCount() int
+execute(task) void
+syncUntil(cond) boolean
+syncWhile(cond) boolean
+syncPoint() void
-startWorkers() void
-stopWorkers() void
-syncOneTask() boolean
-processTask(task) void
}
class WorkerThread {
+run() void
-processTask(task) void
-spinThenWait() void
}
class WaitGroup {
+add(i) void
+done() void
+await(nsTimeout) boolean
-_reset() void
}
class ThreadGroupNotifier {
+postNotification() void
+awaitNotification() void
}
ParallelTaskExecutor --> WorkerThread : "管理"
ParallelTaskExecutor --> WaitGroup : "计数/等待"
ParallelTaskExecutor --> ThreadGroupNotifier : "唤醒"
```

图表来源
- [ParallelTaskExecutor.java:1-247](file://common/src/main/java/dev/engine_room/flywheel/impl/task/ParallelTaskExecutor.java#L1-L247)
- [WaitGroup.java:1-51](file://common/src/main/java/dev/engine_room/flywheel/impl/task/WaitGroup.java#L1-L51)
- [ThreadGroupNotifier.java:1-19](file://common/src/main/java/dev/engine_room/flywheel/impl/task/ThreadGroupNotifier.java#L1-L19)

章节来源
- [ParallelTaskExecutor.java:1-247](file://common/src/main/java/dev/engine_room/flywheel/impl/task/ParallelTaskExecutor.java#L1-L247)

### 串行执行器 SerialTaskExecutor
- 用途：无并发需求或测试环境；execute直接运行任务
- 同步：syncUntil/syncWhile直接返回条件结果，syncPoint为空操作

章节来源
- [SerialTaskExecutor.java:1-35](file://common/src/main/java/dev/engine_room/flywheel/impl/task/SerialTaskExecutor.java#L1-L35)

### 等待组 WaitGroup
- 功能：原子计数器，支持批量add与done，await带自旋超时
- 安全性：负计数抛出异常，防止重复done

```mermaid
flowchart TD
Start(["进入 await"]) --> Check["检查 counter > 0 ?"]
Check --> |否| ReturnTrue["返回 true"]
Check --> |是| Timeout{"是否超过 nsTimeout ?"}
Timeout --> |是| ReturnFalse["返回 false"]
Timeout --> |否| Spin["Thread.onSpinWait()"]
Spin --> Check
```

图表来源
- [WaitGroup.java:1-51](file://common/src/main/java/dev/engine_room/flywheel/impl/task/WaitGroup.java#L1-L51)

章节来源
- [WaitGroup.java:1-51](file://common/src/main/java/dev/engine_room/flywheel/impl/task/WaitGroup.java#L1-L51)
- [WaitGroupTest.java:1-22](file://common/src/test/java/dev/engine_room/flywheel/impl/task/WaitGroupTest.java#L1-L22)

### 标志位与提升计划 Flag 与 RaisePlan
- Flag：线程安全的布尔状态，支持raise/lower/isRaised/isLowered
- RaisePlan：将Flag置位并在onCompletion中触发后续流程

章节来源
- [Flag.java:1-71](file://common/src/main/java/dev/engine_room/flywheel/impl/task/Flag.java#L1-L71)
- [RaisePlan.java:1-17](file://common/src/main/java/dev/engine_room/flywheel/impl/task/RaisePlan.java#L1-L17)

### 任务计划 Plan 与组合
- Plan.execute：提交到TaskExecutor，必须调用onCompletion完成回调
- then/and：顺序与并行组合，形成有向无环的执行图

章节来源
- [Plan.java:1-42](file://common/src/api/java/dev/engine_room/flywheel/api/task/Plan.java#L1-L42)

### 同步与协调示例（来自测试）
- 使用Synchronizer与Flag构造屏障与事件驱动
- 通过syncUntil/syncWhile在主线程推进直到条件满足

章节来源
- [PlanExecutionTest.java:1-299](file://common/src/test/java/dev/engine_room/flywheel/impl/task/PlanExecutionTest.java#L1-L299)

## 依赖关系分析
- Plan仅依赖TaskExecutor接口，解耦具体执行器
- ParallelTaskExecutor依赖WaitGroup与ThreadGroupNotifier，不直接依赖外部库
- FlwDebugInfo聚合系统、后端与可视化信息，间接引用内存追踪
- VertexView通过原生内存拷贝优化数据移动

```mermaid
graph LR
Plan["Plan"] --> TaskExecutorImpl["TaskExecutorImpl"]
TaskExecutorImpl --> SerialTaskExecutor
TaskExecutorImpl --> ParallelTaskExecutor
ParallelTaskExecutor --> WaitGroup
ParallelTaskExecutor --> ThreadGroupNotifier
FlwDebugInfo --> FlwMemoryTracker
VertexView --> MemoryUtil["原生内存拷贝"]
```

图表来源
- [Plan.java:1-42](file://common/src/api/java/dev/engine_room/flywheel/api/task/Plan.java#L1-L42)
- [TaskExecutorImpl.java:1-42](file://common/src/main/java/dev/engine_room/flywheel/impl/task/TaskExecutorImpl.java#L1-L42)
- [ParallelTaskExecutor.java:1-247](file://common/src/main/java/dev/engine_room/flywheel/impl/task/ParallelTaskExecutor.java#L1-L247)
- [WaitGroup.java:1-51](file://common/src/main/java/dev/engine_room/flywheel/impl/task/WaitGroup.java#L1-L51)
- [ThreadGroupNotifier.java:1-19](file://common/src/main/java/dev/engine_room/flywheel/impl/task/ThreadGroupNotifier.java#L1-L19)
- [FlwDebugInfo.java:1-272](file://common/src/main/java/dev/engine_room/flywheel/impl/FlwDebugInfo.java#L1-L272)
- [FlwMemoryTracker.java:1-67](file://common/src/lib/java/dev/engine_room/flywheel/lib/memory/FlwMemoryTracker.java#L1-L67)
- [VertexView.java:37-74](file://common/src/lib/java/dev/engine_room/flywheel/lib/vertex/VertexView.java#L37-L74)

章节来源
- [FlwDebugInfo.java:1-272](file://common/src/main/java/dev/engine_room/flywheel/impl/FlwDebugInfo.java#L1-L272)
- [FlwMemoryTracker.java:1-67](file://common/src/lib/java/dev/engine_room/flywheel/lib/memory/FlwMemoryTracker.java#L1-L67)
- [VertexView.java:37-74](file://common/src/lib/java/dev/engine_room/flywheel/lib/vertex/VertexView.java#L37-L74)

## 性能考量与优化策略

### 算法复杂度优化
- 将O(n^2)的数据比较/匹配替换为哈希或排序后线性扫描
- 使用增量更新替代全量重建（例如只更新变化的区块）
- 合并相邻的小任务以减少调度开销

### 并行计算与SIMD利用
- 将独立子任务切分为固定大小的块，按CPU核心数分配
- 优先使用向量化友好的数据结构（连续内存、对齐布局）
- 在Java侧尽量使用数组与基本类型，减少对象创建与装箱
- 对于数值密集路径，考虑JNI调用SIMD指令集（AVX2/AVX-512），或使用已优化的第三方库

### 多线程负载均衡与调度
- 采用工作窃取队列（如现有实现）以降低热点竞争
- 根据任务特征选择执行器：
  - 短任务多：ParallelTaskExecutor，线程数≈CPU核心数
  - 长任务少：SerialTaskExecutor或较小线程池
- 避免在任务内做阻塞IO；必要时使用专用IO线程池

### 线程池配置建议
- 线程数：等于CPU逻辑核心数；若存在大量阻塞操作，适当增加
- 优先级：后台任务降权，避免抢占渲染/主循环
- 队列容量：无界队列可能引发内存增长，需结合背压策略

### 同步机制优化
- 使用WaitGroup替代全局锁，减少临界区
- 用Flag+syncUntil构建细粒度同步点，避免长时间持有锁
- 避免忙等过长；合理设置自旋阈值与超时

### 内存与数据访问优化
- 使用VertexView的批量memCopy减少逐元素拷贝
- 控制对象生命周期，避免GC抖动；复用缓冲区
- 监控CPU/GPU内存占用（FlwMemoryTracker）

### 错误处理与健壮性
- 捕获并限制异常日志输出，防止日志风暴
- 区分可恢复与不可恢复错误，提供重试与降级策略

## 故障排查指南
- 常见问题定位
  - 任务未执行：检查执行器是否启动、队列是否为空、线程是否被停止
  - 死锁/饥饿：确认同步点顺序，避免循环依赖；检查syncUntil条件是否可达
  - 内存泄漏：关注未释放的原生指针与对象引用
- 诊断工具
  - 使用FlwDebugInfo获取系统、后端、OpenGL与内存使用情况
  - 通过FlwMemoryTracker统计CPU/GPU内存变化
  - 观察日志限流开关，确认异常是否被抑制
- 调试步骤
  - 启用最小化复现用例（参考PlanExecutionTest）
  - 逐步缩小任务范围，定位热点函数
  - 使用JFR/Profiler采集CPU热点与锁竞争

章节来源
- [FlwDebugInfo.java:1-272](file://common/src/main/java/dev/engine_room/flywheel/impl/FlwDebugInfo.java#L1-L272)
- [FlwMemoryTracker.java:1-67](file://common/src/lib/java/dev/engine_room/flywheel/lib/memory/FlwMemoryTracker.java#L1-L67)
- [ParallelTaskExecutor.java:1-247](file://common/src/main/java/dev/engine_room/flywheel/impl/task/ParallelTaskExecutor.java#L1-L247)
- [PlanExecutionTest.java:1-299](file://common/src/test/java/dev/engine_room/flywheel/impl/task/PlanExecutionTest.java#L1-L299)

## 结论
本指南基于仓库的任务执行与同步基础设施，提供了从算法、并行、SIMD到内存与调试的全栈CPU优化建议。通过合理的任务划分、执行器选择与同步策略，可在保证正确性的前提下显著提升吞吐与时延表现。

## 附录
- 常用API路径
  - 任务计划：[Plan.java:1-42](file://common/src/api/java/dev/engine_room/flywheel/api/task/Plan.java#L1-L42)
  - 执行器接口扩展：[TaskExecutorImpl.java:1-42](file://common/src/main/java/dev/engine_room/flywheel/impl/task/TaskExecutorImpl.java#L1-L42)
  - 并行执行器：[ParallelTaskExecutor.java:1-247](file://common/src/main/java/dev/engine_room/flywheel/impl/task/ParallelTaskExecutor.java#L1-L247)
  - 串行执行器：[SerialTaskExecutor.java:1-35](file://common/src/main/java/dev/engine_room/flywheel/impl/task/SerialTaskExecutor.java#L1-L35)
  - 等待组：[WaitGroup.java:1-51](file://common/src/main/java/dev/engine_room/flywheel/impl/task/WaitGroup.java#L1-L51)
  - 线程通知器：[ThreadGroupNotifier.java:1-19](file://common/src/main/java/dev/engine_room/flywheel/impl/task/ThreadGroupNotifier.java#L1-L19)
  - 标志位：[Flag.java:1-71](file://common/src/main/java/dev/engine_room/flywheel/impl/task/Flag.java#L1-L71)
  - 提升计划：[RaisePlan.java:1-17](file://common/src/main/java/dev/engine_room/flywheel/impl/task/RaisePlan.java#L1-L17)
  - 调试信息：[FlwDebugInfo.java:1-272](file://common/src/main/java/dev/engine_room/flywheel/impl/FlwDebugInfo.java#L1-L272)
  - 内存追踪：[FlwMemoryTracker.java:1-67](file://common/src/lib/java/dev/engine_room/flywheel/lib/memory/FlwMemoryTracker.java#L1-L67)
  - 顶点视图优化：[VertexView.java:37-74](file://common/src/lib/java/dev/engine_room/flywheel/lib/vertex/VertexView.java#L37-L74)
  - 测试用例：[PlanExecutionTest.java:1-299](file://common/src/test/java/dev/engine_room/flywheel/impl/task/PlanExecutionTest.java#L1-L299), [WaitGroupTest.java:1-22](file://common/src/test/java/dev/engine_room/flywheel/impl/task/WaitGroupTest.java#L1-L22)