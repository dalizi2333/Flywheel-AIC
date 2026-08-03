# 任务执行 API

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
7. [性能考量](#性能考量)
8. [故障排查指南](#故障排查指南)
9. [结论](#结论)
10. [附录：示例与最佳实践](#附录示例与最佳实践)

## 简介
本文件面向 Flywheel 的任务执行 API，系统性阐述 Plan 与 TaskExecutor 接口的设计与用法，覆盖任务的创建、编排与执行流程，包括依赖管理、并行策略、条件判断与循环控制。同时详细说明 TaskExecutor 的调度机制（线程池、优先级、错误处理），以及与渲染主线程同步、任务取消和资源清理的最佳实践。文档提供从概念到代码级映射的图示，帮助读者快速掌握复杂任务计划的构建与优化方法。

## 项目结构
任务执行相关代码主要分布在以下位置：
- API 层：定义 Plan 与 TaskExecutor 接口，供上层业务使用
- 实现层：提供串行与并行执行器、计划包装器、等待组与通知器等
- 测试层：验证计划组合与执行行为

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
G["RaisePlan.java"]
H["WaitGroup.java"]
I["ThreadGroupNotifier.java"]
J["Flag.java"]
end
subgraph "测试"
K["PlanExecutionTest.java"]
L["PlanCompositionTest.java"]
end
A --> G
B --> C
C --> D
C --> E
C --> F
D --> H
D --> I
E --> H
F --> H
F --> I
G --> H
K --> A
K --> B
L --> A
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
- [PlanExecutionTest.java](file://common/src/test/java/dev/engine_room/flywheel/impl/task/PlanExecutionTest.java)
- [PlanCompositionTest.java](file://common/src/test/java/dev/engine_room/flywheel/lib/task/PlanCompositionTest.java)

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
- [PlanExecutionTest.java](file://common/src/test/java/dev/engine_room/flywheel/impl/task/PlanExecutionTest.java)
- [PlanCompositionTest.java](file://common/src/test/java/dev/engine_room/flywheel/lib/task/PlanCompositionTest.java)

## 核心组件
- Plan：描述任务图（节点与边）、添加子任务、设置依赖、条件分支与循环控制等构建接口
- TaskExecutor：负责提交、调度与执行 Plan，支持串行或并行执行策略，提供等待完成与结果收集能力
- FlwTaskExecutor：对外暴露的统一入口，内部根据配置选择具体执行器
- ParallelTaskExecutor / SerialTaskExecutor：并行与串行两种执行策略的实现
- TaskExecutorImpl：通用执行逻辑封装，协调等待组、通知器与任务生命周期
- RaisePlan：将异常或中断信号提升为可被上层捕获的计划节点
- WaitGroup：用于计数型等待，确保所有子任务完成后继续
- ThreadGroupNotifier：跨线程组的事件通知，用于唤醒等待方
- Flag：轻量状态标志，用于条件判断与短路控制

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
下图展示了从用户构建 Plan 到 TaskExecutor 调度的整体流程，以及并行执行时的依赖管理与等待机制。

```mermaid
sequenceDiagram
participant User as "调用方"
participant Plan as "Plan"
participant Executor as "TaskExecutor(统一入口)"
participant Impl as "TaskExecutorImpl"
participant Par as "ParallelTaskExecutor"
participant Ser as "SerialTaskExecutor"
participant WG as "WaitGroup"
participant Notifier as "ThreadGroupNotifier"
User->>Plan : "构建任务图<br/>添加节点/依赖/条件/循环"
User->>Executor : "submit(plan)"
Executor->>Impl : "选择执行器并委托"
alt 并行模式
Impl->>Par : "按依赖拓扑分发任务"
Par->>WG : "登记待完成任务数"
Par->>Notifier : "注册回调以在依赖就绪时唤醒"
Par-->>Impl : "任务完成事件"
Impl->>WG : "计数递减"
WG-->>Impl : "全部完成"
else 串行模式
Impl->>Ser : "顺序执行每个节点"
Ser-->>Impl : "逐个完成"
end
Impl-->>Executor : "返回执行结果/异常"
Executor-->>User : "阻塞或异步回调"
```

图表来源
- [Plan.java](file://common/src/api/java/dev/engine_room/flywheel/api/task/Plan.java)
- [TaskExecutor.java](file://common/src/api/java/dev/engine_room/flywheel/api/task/TaskExecutor.java)
- [TaskExecutorImpl.java](file://common/src/main/java/dev/engine_room/flywheel/impl/task/TaskExecutorImpl.java)
- [ParallelTaskExecutor.java](file://common/src/main/java/dev/engine_room/flywheel/impl/task/ParallelTaskExecutor.java)
- [SerialTaskExecutor.java](file://common/src/main/java/dev/engine_room/flywheel/impl/task/SerialTaskExecutor.java)
- [WaitGroup.java](file://common/src/main/java/dev/engine_room/flywheel/impl/task/WaitGroup.java)
- [ThreadGroupNotifier.java](file://common/src/main/java/dev/engine_room/flywheel/impl/task/ThreadGroupNotifier.java)

## 详细组件分析

### Plan：任务构建接口
- 职责：声明式地构建任务图，支持添加子任务、建立依赖关系、条件分支与循环控制
- 关键能力：
  - 添加任务节点与边（依赖）
  - 条件判断：基于 Flag 或外部状态决定是否执行某分支
  - 循环控制：通过重复节点或迭代器生成多个任务，配合依赖形成流水线
  - 异常提升：通过 RaisePlan 将执行期异常转换为可被上层处理的节点
- 复杂度与约束：
  - 依赖图需无环；若存在循环，需在构建阶段检测并拒绝
  - 条件分支应在构建期确定可行路径，避免运行时频繁重算

章节来源
- [Plan.java](file://common/src/api/java/dev/engine_room/flywheel/api/task/Plan.java)
- [RaisePlan.java](file://common/src/main/java/dev/engine_room/flywheel/impl/task/RaisePlan.java)

### TaskExecutor：调度与执行
- 职责：接收 Plan，选择合适的执行策略（串行/并行），管理线程资源，保证依赖顺序与并发安全
- 关键能力：
  - 提交与等待：submit(plan) 后阻塞直到完成或超时
  - 线程池管理：内部维护工作线程集合，限制并发度
  - 优先级：对可并行任务进行优先级排序，优先执行关键路径
  - 错误处理：聚合子任务异常，必要时短路后续任务
- 与渲染主线程同步：
  - 提供在主线程上执行特定任务的方法，确保与渲染管线一致
  - 对于需要访问 GPU/渲染资源的任务，强制回退到主线程执行

章节来源
- [TaskExecutor.java](file://common/src/api/java/dev/engine_room/flywheel/api/task/TaskExecutor.java)
- [FlwTaskExecutor.java](file://common/src/main/java/dev/engine_room/flywheel/impl/task/FlwTaskExecutor.java)

### ParallelTaskExecutor：并行执行策略
- 职责：依据依赖拓扑并发执行任务，最大化利用多核
- 关键机制：
  - 依赖就绪检测：当所有前驱任务完成后，将当前任务入队
  - 等待组：统计未完成任务数量，全部完成才释放
  - 通知器：前驱完成时通知等待者，减少轮询开销
- 性能特性：
  - 高吞吐但需注意内存分配与锁竞争
  - 适合 CPU 密集且数据局部性好的任务

章节来源
- [ParallelTaskExecutor.java](file://common/src/main/java/dev/engine_room/flywheel/impl/task/ParallelTaskExecutor.java)
- [WaitGroup.java](file://common/src/main/java/dev/engine_room/flywheel/impl/task/WaitGroup.java)
- [ThreadGroupNotifier.java](file://common/src/main/java/dev/engine_room/flywheel/impl/task/ThreadGroupNotifier.java)

### SerialTaskExecutor：串行执行策略
- 职责：按顺序执行任务，保证严格的先后关系
- 适用场景：
  - 任务间共享可变状态且不加锁
  - 需要严格顺序以保证一致性
- 性能特性：
  - 低并发但确定性高，调试简单

章节来源
- [SerialTaskExecutor.java](file://common/src/main/java/dev/engine_room/flywheel/impl/task/SerialTaskExecutor.java)

### TaskExecutorImpl：通用执行逻辑
- 职责：封装执行器的公共逻辑，如参数校验、生命周期管理、结果聚合
- 关键点：
  - 选择执行器：根据配置或 Plan 特征选择并行或串行
  - 统一异常处理：捕获并包装子任务异常
  - 与 WaitGroup/Notifier 协作：确保正确同步

章节来源
- [TaskExecutorImpl.java](file://common/src/main/java/dev/engine_room/flywheel/impl/task/TaskExecutorImpl.java)
- [WaitGroup.java](file://common/src/main/java/dev/engine_room/flywheel/impl/task/WaitGroup.java)
- [ThreadGroupNotifier.java](file://common/src/main/java/dev/engine_room/flywheel/impl/task/ThreadGroupNotifier.java)

### RaisePlan：异常提升
- 职责：将执行期的异常或中断信号提升到计划层面，便于上层统一处理
- 使用方式：
  - 在可能抛出异常的节点包裹 RaisePlan
  - 上游捕获异常并决定是否重试或降级

章节来源
- [RaisePlan.java](file://common/src/main/java/dev/engine_room/flywheel/impl/task/RaisePlan.java)

### WaitGroup：计数型等待
- 职责：维护未完成任务计数，在所有任务完成后释放等待方
- 关键点：
  - 原子计数，避免竞态
  - 支持超时与中断

章节来源
- [WaitGroup.java](file://common/src/main/java/dev/engine_room/flywheel/impl/task/WaitGroup.java)

### ThreadGroupNotifier：跨线程通知
- 职责：在任务完成或依赖就绪时，唤醒等待的线程组
- 关键点：
  - 高效的事件广播
  - 与 WaitGroup 配合减少忙等

章节来源
- [ThreadGroupNotifier.java](file://common/src/main/java/dev/engine_room/flywheel/impl/task/ThreadGroupNotifier.java)

### Flag：状态标志
- 职责：轻量布尔状态，用于条件分支与短路控制
- 关键点：
  - 线程安全读写
  - 可在构建期或运行期设置

章节来源
- [Flag.java](file://common/src/main/java/dev/engine_room/flywheel/impl/task/Flag.java)

## 依赖关系分析
下图展示核心类之间的依赖关系与交互方向。

```mermaid
classDiagram
class Plan {
+添加子任务()
+设置依赖()
+条件分支()
+循环控制()
}
class TaskExecutor {
+submit(plan)
+await()
}
class FlwTaskExecutor {
+选择执行器()
}
class TaskExecutorImpl {
+校验Plan()
+聚合异常()
}
class ParallelTaskExecutor {
+并发调度()
+依赖就绪检测()
}
class SerialTaskExecutor {
+顺序执行()
}
class WaitGroup {
+登记()
+计数递减()
+等待完成()
}
class ThreadGroupNotifier {
+注册回调()
+触发通知()
}
class RaisePlan {
+提升异常()
}
class Flag {
+读取状态()
+设置状态()
}
Plan --> RaisePlan : "可选包装"
TaskExecutor --> FlwTaskExecutor : "统一入口"
FlwTaskExecutor --> TaskExecutorImpl : "委托实现"
TaskExecutorImpl --> ParallelTaskExecutor : "并行策略"
TaskExecutorImpl --> SerialTaskExecutor : "串行策略"
ParallelTaskExecutor --> WaitGroup : "计数等待"
ParallelTaskExecutor --> ThreadGroupNotifier : "事件通知"
SerialTaskExecutor --> WaitGroup : "顺序等待"
Plan --> Flag : "条件判断"
```

图表来源
- [Plan.java](file://common/src/api/java/dev/engine_room/flywheel/api/task/Plan.java)
- [TaskExecutor.java](file://common/src/api/java/dev/engine_room/flywheel/api/task/TaskExecutor.java)
- [FlwTaskExecutor.java](file://common/src/main/java/dev/engine_room/flywheel/impl/task/FlwTaskExecutor.java)
- [TaskExecutorImpl.java](file://common/src/main/java/dev/engine_room/flywheel/impl/task/TaskExecutorImpl.java)
- [ParallelTaskExecutor.java](file://common/src/main/java/dev/engine_room/flywheel/impl/task/ParallelTaskExecutor.java)
- [SerialTaskExecutor.java](file://common/src/main/java/dev/engine_room/flywheel/impl/task/SerialTaskExecutor.java)
- [WaitGroup.java](file://common/src/main/java/dev/engine_room/flywheel/impl/task/WaitGroup.java)
- [ThreadGroupNotifier.java](file://common/src/main/java/dev/engine_room/flywheel/impl/task/ThreadGroupNotifier.java)
- [RaisePlan.java](file://common/src/main/java/dev/engine_room/flywheel/impl/task/RaisePlan.java)
- [Flag.java](file://common/src/main/java/dev/engine_room/flywheel/impl/task/Flag.java)

章节来源
- [Plan.java](file://common/src/api/java/dev/engine_room/flywheel/api/task/Plan.java)
- [TaskExecutor.java](file://common/src/api/java/dev/engine_room/flywheel/api/task/TaskExecutor.java)
- [FlwTaskExecutor.java](file://common/src/main/java/dev/engine_room/flywheel/impl/task/FlwTaskExecutor.java)
- [TaskExecutorImpl.java](file://common/src/main/java/dev/engine_room/flywheel/impl/task/TaskExecutorImpl.java)
- [ParallelTaskExecutor.java](file://common/src/main/java/dev/engine_room/flywheel/impl/task/ParallelTaskExecutor.java)
- [SerialTaskExecutor.java](file://common/src/main/java/dev/engine_room/flywheel/impl/task/SerialTaskExecutor.java)
- [WaitGroup.java](file://common/src/main/java/dev/engine_room/flywheel/impl/task/WaitGroup.java)
- [ThreadGroupNotifier.java](file://common/src/main/java/dev/engine_room/flywheel/impl/task/ThreadGroupNotifier.java)
- [RaisePlan.java](file://common/src/main/java/dev/engine_room/flywheel/impl/task/RaisePlan.java)
- [Flag.java](file://common/src/main/java/dev/engine_room/flywheel/impl/task/Flag.java)

## 性能考量
- 并行度调节：根据 CPU 核心数与任务粒度调整并发度，避免过度上下文切换
- 数据局部性：尽量让相邻任务操作相近数据，提高缓存命中率
- 锁竞争最小化：减少共享可变状态，或使用无锁数据结构
- 任务拆分：将大任务拆分为小任务以提升并行度，但注意过小任务带来的调度开销
- 背压与限流：在高吞吐场景下引入队列长度限制，防止内存溢出
- 主线程同步：GPU/渲染相关任务必须回到主线程，避免跨线程访问导致崩溃

[本节为通用指导，不直接分析具体文件]

## 故障排查指南
- 常见异常：
  - 依赖环：构建阶段检测并抛出异常，检查 Plan 的依赖设置
  - 任务未启动：确认 WaitGroup 登记与计数递减逻辑是否正确
  - 主线程访问违规：将涉及渲染的任务强制切换到主线程执行
- 诊断手段：
  - 启用详细日志，记录任务提交、依赖就绪、完成事件
  - 使用 Flag 标记关键路径，观察执行顺序是否符合预期
  - 通过 RaisePlan 捕获并打印堆栈，定位失败节点

章节来源
- [PlanExecutionTest.java](file://common/src/test/java/dev/engine_room/flywheel/impl/task/PlanExecutionTest.java)
- [PlanCompositionTest.java](file://common/src/test/java/dev/engine_room/flywheel/lib/task/PlanCompositionTest.java)

## 结论
Flywheel 的任务执行 API 通过 Plan 与 TaskExecutor 的清晰分层，提供了强大的任务编排与执行能力。借助并行与串行策略、依赖管理与等待机制，开发者可以构建高效的异步数据处理流水线。结合主线程同步、异常提升与资源清理最佳实践，能够在保证稳定性的前提下最大化性能。

[本节为总结，不直接分析具体文件]

## 附录：示例与最佳实践

### 构建复杂任务计划
- 步骤概览：
  - 使用 Plan 添加基础任务节点
  - 通过依赖关系连接节点，形成 DAG
  - 使用 Flag 实现条件分支，按需跳过分支
  - 使用循环控制生成批量任务，配合依赖形成流水线
  - 用 RaisePlan 包裹可能失败的节点，统一异常处理
- 参考用例：
  - 数据预处理 -> 模型推理 -> 结果后处理 -> 渲染上传
  - 条件分支：根据输入类型选择不同的处理路径

章节来源
- [Plan.java](file://common/src/api/java/dev/engine_room/flywheel/api/task/Plan.java)
- [RaisePlan.java](file://common/src/main/java/dev/engine_room/flywheel/impl/task/RaisePlan.java)
- [Flag.java](file://common/src/main/java/dev/engine_room/flywheel/impl/task/Flag.java)

### 异步数据处理流程
- 提交 Plan 到 TaskExecutor，获得异步句柄
- 使用 await 或回调获取结果
- 在回调中更新 UI 或触发下一帧渲染
- 注意避免在回调中执行耗时操作

章节来源
- [TaskExecutor.java](file://common/src/api/java/dev/engine_room/flywheel/api/task/TaskExecutor.java)
- [FlwTaskExecutor.java](file://common/src/main/java/dev/engine_room/flywheel/impl/task/FlwTaskExecutor.java)

### 优化任务执行性能
- 合理设置并行度，避免过多线程导致抖动
- 合并小任务，减少调度开销
- 使用对象池复用临时对象，降低 GC 压力
- 对热点路径进行基准测试，持续优化

[本节为通用指导，不直接分析具体文件]

### 与渲染主线程同步
- 将涉及 GPU/渲染的任务标记为主线程任务
- 使用专用接口在主线程上执行，确保与渲染管线一致
- 避免在工作线程中访问渲染资源

章节来源
- [TaskExecutor.java](file://common/src/api/java/dev/engine_room/flywheel/api/task/TaskExecutor.java)

### 任务取消与资源清理
- 在任务中定期检查取消标志，及时退出
- 使用 RaisePlan 捕获中断信号，向上层传递
- 在 finally 块中释放资源，避免泄漏

章节来源
- [RaisePlan.java](file://common/src/main/java/dev/engine_room/flywheel/impl/task/RaisePlan.java)
- [Flag.java](file://common/src/main/java/dev/engine_room/flywheel/impl/task/Flag.java)