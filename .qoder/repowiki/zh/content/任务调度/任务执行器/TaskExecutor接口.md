# TaskExecutor接口

<cite>
**本文引用的文件**   
- [TaskExecutor.java](file://common/src/api/java/dev/engine_room/flywheel/api/task/TaskExecutor.java)
- [Plan.java](file://common/src/api/java/dev/engine_room/flywheel/api/task/Plan.java)
- [FlwTaskExecutor.java](file://common/src/main/java/dev/engine_room/flywheel/impl/task/FlwTaskExecutor.java)
- [SerialTaskExecutor.java](file://common/src/main/java/dev/engine_room/flywheel/impl/task/SerialTaskExecutor.java)
- [ParallelTaskExecutor.java](file://common/src/main/java/dev/engine_room/flywheel/impl/task/ParallelTaskExecutor.java)
- [TaskExecutorImpl.java](file://common/src/main/java/dev/engine_room/flywheel/impl/task/TaskExecutorImpl.java)
- [WaitGroup.java](file://common/src/main/java/dev/engine_room/flywheel/impl/task/WaitGroup.java)
- [ThreadGroupNotifier.java](file://common/src/main/java/dev/engine_room/flywheel/impl/task/ThreadGroupNotifier.java)
- [Flag.java](file://common/src/main/java/dev/engine_room/flywheel/impl/task/Flag.java)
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
10. [附录：自定义实现示例与最佳实践](#附录自定义实现示例与最佳实践)

## 简介
本文件为 Flywheel 的 TaskExecutor 接口提供系统化 API 文档，聚焦任务提交、执行控制与生命周期管理。内容涵盖接口设计原则、扩展点、线程安全注意事项、错误处理机制、性能优化建议以及与可视化管线等其它组件的集成最佳实践。读者可据此快速理解并正确扩展任务执行能力，或构建自定义执行器以适配不同运行环境。

## 项目结构
与 TaskExecutor 相关的代码主要分布在以下位置：
- API 层：定义 TaskExecutor 接口与 Plan 抽象
- 实现层：提供串行、并行与通用实现，以及等待组与通知器等基础设施

```mermaid
graph TB
subgraph "API"
A["TaskExecutor.java"]
B["Plan.java"]
end
subgraph "实现"
C["FlwTaskExecutor.java"]
D["SerialTaskExecutor.java"]
E["ParallelTaskExecutor.java"]
F["TaskExecutorImpl.java"]
G["WaitGroup.java"]
H["ThreadGroupNotifier.java"]
I["Flag.java"]
end
A --> C
A --> D
A --> E
C --> F
D --> F
E --> F
F --> G
F --> H
F --> I
```

**图示来源** 
- [TaskExecutor.java](file://common/src/api/java/dev/engine_room/flywheel/api/task/TaskExecutor.java)
- [Plan.java](file://common/src/api/java/dev/engine_room/flywheel/api/task/Plan.java)
- [FlwTaskExecutor.java](file://common/src/main/java/dev/engine_room/flywheel/impl/task/FlwTaskExecutor.java)
- [SerialTaskExecutor.java](file://common/src/main/java/dev/engine_room/flywheel/impl/task/SerialTaskExecutor.java)
- [ParallelTaskExecutor.java](file://common/src/main/java/dev/engine_room/flywheel/impl/task/ParallelTaskExecutor.java)
- [TaskExecutorImpl.java](file://common/src/main/java/dev/engine_room/flywheel/impl/task/TaskExecutorImpl.java)
- [WaitGroup.java](file://common/src/main/java/dev/engine_room/flywheel/impl/task/WaitGroup.java)
- [ThreadGroupNotifier.java](file://common/src/main/java/dev/engine_room/flywheel/impl/task/ThreadGroupNotifier.java)
- [Flag.java](file://common/src/main/java/dev/engine_room/flywheel/impl/task/Flag.java)

**章节来源**
- [TaskExecutor.java](file://common/src/api/java/dev/engine_room/flywheel/api/task/TaskExecutor.java)
- [Plan.java](file://common/src/api/java/dev/engine_room/flywheel/api/task/Plan.java)
- [FlwTaskExecutor.java](file://common/src/main/java/dev/engine_room/flywheel/impl/task/FlwTaskExecutor.java)
- [SerialTaskExecutor.java](file://common/src/main/java/dev/engine_room/flywheel/impl/task/SerialTaskExecutor.java)
- [ParallelTaskExecutor.java](file://common/src/main/java/dev/engine_room/flywheel/impl/task/ParallelTaskExecutor.java)
- [TaskExecutorImpl.java](file://common/src/main/java/dev/engine_room/flywheel/impl/task/TaskExecutorImpl.java)
- [WaitGroup.java](file://common/src/main/java/dev/engine_room/flywheel/impl/task/WaitGroup.java)
- [ThreadGroupNotifier.java](file://common/src/main/java/dev/engine_room/flywheel/impl/task/ThreadGroupNotifier.java)
- [Flag.java](file://common/src/main/java/dev/engine_room/flywheel/impl/task/Flag.java)

## 核心组件
- TaskExecutor：任务执行器的统一入口，负责任务的提交、调度、同步与生命周期控制。
- Plan：任务计划抽象，描述要执行的逻辑单元及其依赖关系。
- FlwTaskExecutor：Flywheel 提供的默认执行器门面，用于获取具体实现（串行/并行）。
- SerialTaskExecutor：单线程顺序执行任务，保证严格的先后顺序。
- ParallelTaskExecutor：多线程并发执行任务，提高吞吐。
- TaskExecutorImpl：通用实现骨架，封装等待组、通知器与标志位等基础能力。
- WaitGroup：协调多个任务完成后再继续的同步原语。
- ThreadGroupNotifier：线程组级别的通知与唤醒机制。
- Flag：轻量级布尔标志，用于状态标记与取消信号。

**章节来源**
- [TaskExecutor.java](file://common/src/api/java/dev/engine_room/flywheel/api/task/TaskExecutor.java)
- [Plan.java](file://common/src/api/java/dev/engine_room/flywheel/api/task/Plan.java)
- [FlwTaskExecutor.java](file://common/src/main/java/dev/engine_room/flywheel/impl/task/FlwTaskExecutor.java)
- [SerialTaskExecutor.java](file://common/src/main/java/dev/engine_room/flywheel/impl/task/SerialTaskExecutor.java)
- [ParallelTaskExecutor.java](file://common/src/main/java/dev/engine_room/flywheel/impl/task/ParallelTaskExecutor.java)
- [TaskExecutorImpl.java](file://common/src/main/java/dev/engine_room/flywheel/impl/task/TaskExecutorImpl.java)
- [WaitGroup.java](file://common/src/main/java/dev/engine_room/flywheel/impl/task/WaitGroup.java)
- [ThreadGroupNotifier.java](file://common/src/main/java/dev/engine_room/flywheel/impl/task/ThreadGroupNotifier.java)
- [Flag.java](file://common/src/main/java/dev/engine_room/flywheel/impl/task/Flag.java)

## 架构总览
下图展示了 TaskExecutor 接口与其实现的类关系，以及关键协作组件。

```mermaid
classDiagram
class TaskExecutor {
+提交任务()
+执行控制()
+生命周期管理()
}
class Plan {
+描述任务逻辑()
+声明依赖()
}
class FlwTaskExecutor {
+获取执行器()
}
class SerialTaskExecutor {
+顺序执行()
}
class ParallelTaskExecutor {
+并发执行()
}
class TaskExecutorImpl {
+等待组WaitGroup
+通知器ThreadGroupNotifier
+标志Flag
}
class WaitGroup
class ThreadGroupNotifier
class Flag
TaskExecutor <|.. SerialTaskExecutor
TaskExecutor <|.. ParallelTaskExecutor
FlwTaskExecutor ..> TaskExecutor : "返回实现"
TaskExecutorImpl <|-- SerialTaskExecutor
TaskExecutorImpl <|-- ParallelTaskExecutor
TaskExecutorImpl --> WaitGroup : "使用"
TaskExecutorImpl --> ThreadGroupNotifier : "使用"
TaskExecutorImpl --> Flag : "使用"
Plan ..> TaskExecutor : "被提交"
```

**图示来源** 
- [TaskExecutor.java](file://common/src/api/java/dev/engine_room/flywheel/api/task/TaskExecutor.java)
- [Plan.java](file://common/src/api/java/dev/engine_room/flywheel/api/task/Plan.java)
- [FlwTaskExecutor.java](file://common/src/main/java/dev/engine_room/flywheel/impl/task/FlwTaskExecutor.java)
- [SerialTaskExecutor.java](file://common/src/main/java/dev/engine_room/flywheel/impl/task/SerialTaskExecutor.java)
- [ParallelTaskExecutor.java](file://common/src/main/java/dev/engine_room/flywheel/impl/task/ParallelTaskExecutor.java)
- [TaskExecutorImpl.java](file://common/src/main/java/dev/engine_room/flywheel/impl/task/TaskExecutorImpl.java)
- [WaitGroup.java](file://common/src/main/java/dev/engine_room/flywheel/impl/task/WaitGroup.java)
- [ThreadGroupNotifier.java](file://common/src/main/java/dev/engine_room/flywheel/impl/task/ThreadGroupNotifier.java)
- [Flag.java](file://common/src/main/java/dev/engine_room/flywheel/impl/task/Flag.java)

## 详细组件分析

### TaskExecutor 接口设计
- 任务提交：提供统一的提交方法，接受 Plan 或其他任务描述对象，将任务加入调度队列。
- 执行控制：支持启动、暂停、恢复、停止等操作，允许外部对执行生命周期进行干预。
- 生命周期管理：确保在引擎帧或渲染周期内正确推进任务，避免阻塞主循环。
- 线程安全：所有公共方法需具备线程安全性，支持跨线程提交与查询状态。
- 错误处理：明确异常传播策略，区分可恢复与不可恢复错误，并提供诊断信息。
- 扩展点：通过 Plan 抽象与回调钩子，允许自定义任务行为与依赖解析。

**章节来源**
- [TaskExecutor.java](file://common/src/api/java/dev/engine_room/flywheel/api/task/TaskExecutor.java)

### Plan 抽象
- 职责：描述一个可执行单元，包含执行逻辑、输入输出与依赖关系。
- 复杂度：通常 O(1) 的任务元数据访问；依赖解析可能引入额外开销，应尽量避免复杂图结构。
- 数据流：Plan 之间可通过共享数据结构传递结果，但需注意可见性与一致性。

**章节来源**
- [Plan.java](file://common/src/api/java/dev/engine_room/flywheel/api/task/Plan.java)

### FlwTaskExecutor 门面
- 作用：对外暴露获取具体执行器实例的方法，屏蔽内部实现差异。
- 选择策略：根据配置或运行时条件返回串行或并行实现。

**章节来源**
- [FlwTaskExecutor.java](file://common/src/main/java/dev/engine_room/flywheel/impl/task/FlwTaskExecutor.java)

### SerialTaskExecutor 串行执行器
- 特点：严格顺序执行，适合有强依赖或资源互斥的场景。
- 适用性：小规模任务或需要确定性执行顺序的阶段。

**章节来源**
- [SerialTaskExecutor.java](file://common/src/main/java/dev/engine_room/flywheel/impl/task/SerialTaskExecutor.java)

### ParallelTaskExecutor 并行执行器
- 特点：基于线程池并发执行，提升吞吐。
- 注意：需确保任务无副作用冲突，必要时使用锁或原子操作保护共享状态。

**章节来源**
- [ParallelTaskExecutor.java](file://common/src/main/java/dev/engine_room/flywheel/impl/task/ParallelTaskExecutor.java)

### TaskExecutorImpl 通用实现骨架
- 能力：封装 WaitGroup、ThreadGroupNotifier、Flag 等基础设施，提供统一的调度与同步逻辑。
- 扩展方式：子类只需实现具体的任务分发与执行策略。

**章节来源**
- [TaskExecutorImpl.java](file://common/src/main/java/dev/engine_room/flywheel/impl/task/TaskExecutorImpl.java)

### WaitGroup 等待组
- 用途：协调多个任务完成后继续后续流程，常用于阶段边界同步。
- 复杂度：计数与唤醒通常为 O(1)，但大量频繁创建/销毁会影响性能。

**章节来源**
- [WaitGroup.java](file://common/src/main/java/dev/engine_room/flywheel/impl/task/WaitGroup.java)

### ThreadGroupNotifier 线程组通知器
- 用途：在线程组范围内广播事件或唤醒等待者。
- 场景：任务完成通知、取消信号传播等。

**章节来源**
- [ThreadGroupNotifier.java](file://common/src/main/java/dev/engine_room/flywheel/impl/task/ThreadGroupNotifier.java)

### Flag 标志位
- 用途：轻量布尔状态，用于表示是否取消、是否就绪等。
- 线程安全：需保证原子读写，避免竞态条件。

**章节来源**
- [Flag.java](file://common/src/main/java/dev/engine_room/flywheel/impl/task/Flag.java)

## 依赖关系分析
TaskExecutor 的实现依赖 WaitGroup、ThreadGroupNotifier 与 Flag 等基础同步原语，形成清晰的层次结构：API 层仅依赖抽象，实现层依赖基础设施。

```mermaid
graph LR
TaskExecutor["TaskExecutor接口"] --> SerialTaskExecutor["SerialTaskExecutor"]
TaskExecutor --> ParallelTaskExecutor["ParallelTaskExecutor"]
SerialTaskExecutor --> TaskExecutorImpl["TaskExecutorImpl"]
ParallelTaskExecutor --> TaskExecutorImpl
TaskExecutorImpl --> WaitGroup["WaitGroup"]
TaskExecutorImpl --> ThreadGroupNotifier["ThreadGroupNotifier"]
TaskExecutorImpl --> Flag["Flag"]
```

**图示来源** 
- [TaskExecutor.java](file://common/src/api/java/dev/engine_room/flywheel/api/task/TaskExecutor.java)
- [SerialTaskExecutor.java](file://common/src/main/java/dev/engine_room/flywheel/impl/task/SerialTaskExecutor.java)
- [ParallelTaskExecutor.java](file://common/src/main/java/dev/engine_room/flywheel/impl/task/ParallelTaskExecutor.java)
- [TaskExecutorImpl.java](file://common/src/main/java/dev/engine_room/flywheel/impl/task/TaskExecutorImpl.java)
- [WaitGroup.java](file://common/src/main/java/dev/engine_room/flywheel/impl/task/WaitGroup.java)
- [ThreadGroupNotifier.java](file://common/src/main/java/dev/engine_room/flywheel/impl/task/ThreadGroupNotifier.java)
- [Flag.java](file://common/src/main/java/dev/engine_room/flywheel/impl/task/Flag.java)

**章节来源**
- [TaskExecutor.java](file://common/src/api/java/dev/engine_room/flywheel/api/task/TaskExecutor.java)
- [TaskExecutorImpl.java](file://common/src/main/java/dev/engine_room/flywheel/impl/task/TaskExecutorImpl.java)

## 性能考量
- 任务粒度：合理拆分任务，避免过大导致长尾延迟，也避免过小导致调度开销过高。
- 并发度：根据 CPU 核数与任务类型调整线程池大小，I/O 密集可适当增大。
- 内存分配：减少临时对象创建，复用缓冲区与数据结构，降低 GC 压力。
- 同步开销：尽量使用无锁或低竞争数据结构，避免热点锁。
- 批处理：合并小任务为批次执行，提高缓存命中与吞吐。
- 背压与限流：在高负载时限制提交速率，防止队列膨胀。

[本节为通用指导，不直接分析具体文件]

## 故障排查指南
- 常见症状
  - 任务不执行：检查提交路径是否正确、执行器是否已启动、是否存在死锁或等待组未释放。
  - 执行顺序错乱：确认是否误用并行执行器，或依赖声明不完整。
  - 线程泄漏：确保线程池关闭与资源释放，避免长时间持有引用。
  - 性能抖动：观察 GC 与锁竞争，评估任务粒度与并发度。
- 定位手段
  - 启用调试日志，记录任务提交、开始、结束与异常。
  - 使用线程转储分析阻塞点。
  - 监控 WaitGroup 计数与通知器状态。
- 修复建议
  - 完善依赖声明，避免隐式耦合。
  - 增加超时与取消机制，防止长期阻塞。
  - 分离热路径与冷路径，降低干扰。

**章节来源**
- [TaskExecutorImpl.java](file://common/src/main/java/dev/engine_room/flywheel/impl/task/TaskExecutorImpl.java)
- [WaitGroup.java](file://common/src/main/java/dev/engine_room/flywheel/impl/task/WaitGroup.java)
- [ThreadGroupNotifier.java](file://common/src/main/java/dev/engine_room/flywheel/impl/task/ThreadGroupNotifier.java)
- [Flag.java](file://common/src/main/java/dev/engine_room/flywheel/impl/task/Flag.java)

## 结论
TaskExecutor 接口为 Flywheel 提供了统一的任务执行抽象，结合 Plan 抽象与多种实现，能够灵活适配串行与并行场景。通过 WaitGroup、ThreadGroupNotifier 与 Flag 等基础设施，实现了可靠的同步与通知机制。遵循本文的性能与线程安全建议，可在保证稳定性的同时获得良好吞吐。

[本节为总结性内容，不直接分析具体文件]

## 附录：自定义实现示例与最佳实践

### 自定义执行器实现步骤
- 继承 TaskExecutorImpl 或实现 TaskExecutor 接口
- 实现任务提交与调度逻辑，确保线程安全
- 合理使用 WaitGroup 协调阶段边界
- 使用 ThreadGroupNotifier 进行组内通知
- 使用 Flag 表达取消与就绪状态
- 提供清晰的错误处理与诊断信息

```mermaid
sequenceDiagram
participant Client as "调用方"
participant Executor as "自定义执行器"
participant Impl as "TaskExecutorImpl"
participant WG as "WaitGroup"
participant Notifier as "ThreadGroupNotifier"
participant Flag as "Flag"
Client->>Executor : 提交任务(Plan)
Executor->>Impl : 入队与调度
Impl->>WG : 增加等待计数
Impl->>Impl : 分派到工作线程
Note over Impl,Flag : 设置Flag为进行中
Impl-->>Client : 返回提交结果
Impl->>WG : 任务完成减少计数
Impl->>Notifier : 发送完成通知
Impl->>Flag : 更新为完成或失败
WG-->>Impl : 等待组释放
Notifier-->>Client : 触发回调
```

**图示来源** 
- [TaskExecutorImpl.java](file://common/src/main/java/dev/engine_room/flywheel/impl/task/TaskExecutorImpl.java)
- [WaitGroup.java](file://common/src/main/java/dev/engine_room/flywheel/impl/task/WaitGroup.java)
- [ThreadGroupNotifier.java](file://common/src/main/java/dev/engine_room/flywheel/impl/task/ThreadGroupNotifier.java)
- [Flag.java](file://common/src/main/java/dev/engine_room/flywheel/impl/task/Flag.java)

### 与其他组件集成的最佳实践
- 与可视化管线集成：在渲染前提交视觉更新任务，利用等待组确保帧边界同步。
- 与资源加载集成：将资源解码与上传放入任务队列，避免阻塞主线程。
- 与事件系统集成：通过通知器将任务完成事件广播给订阅者。
- 与配置系统集成：根据配置动态切换串行/并行执行器。

[本节为概念性指导，不直接分析具体文件]

### 错误处理与回退策略
- 区分可恢复与不可恢复错误，前者重试，后者上报并终止相关任务。
- 提供上下文信息便于定位问题，如任务 ID、依赖链、线程名。
- 实现优雅降级：在部分任务失败时仍可继续其他任务。

**章节来源**
- [TaskExecutorImpl.java](file://common/src/main/java/dev/engine_room/flywheel/impl/task/TaskExecutorImpl.java)