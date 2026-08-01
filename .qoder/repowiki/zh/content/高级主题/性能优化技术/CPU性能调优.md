# CPU性能调优

<cite>
**本文引用的文件**   
- [LightDataCollector.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/LightDataCollector.java)
- [BandedPrimeLimiter.java](file://common/src/main/java/dev/engine_room/flywheel/impl/visual/BandedPrimeLimiter.java)
- [IndexPool.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/IndexPool.java)
- [ParallelTaskExecutor.java](file://common/src/main/java/dev/engine_room/flywheel/impl/task/ParallelTaskExecutor.java)
- [SerialTaskExecutor.java](file://common/src/main/java/dev/engine_room/flywheel/impl/task/SerialTaskExecutor.java)
- [DrawManager.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/DrawManager.java)
- [MemoryBuffer.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/util/MemoryBuffer.java)
- [FlwMemoryTracker.java](file://common/src/lib/java/dev/engine_room/flywheel/lib/memory/FlwMemoryTracker.java)
- [cull.glsl](file://common/src/backend/resources/assets/flywheel/flywheel/internal/indirect/cull.glsl)
- [light_lut.glsl](file://common/src/backend/resources/assets/flywheel/flywheel/internal/light_lut.glsl)
- [scatter.glsl](file://common/src/backend/resources/assets/flywheel/flywheel/internal/indirect/scatter.glsl)
- [README.md](file://README.md)
</cite>

## 目录
1. [简介](#简介)
2. [项目结构](#项目结构)
3. [核心组件](#核心组件)
4. [架构总览](#架构总览)
5. [详细组件分析](#详细组件分析)
6. [依赖关系分析](#依赖关系分析)
7. [性能考量与优化建议](#性能考量与优化建议)
8. [故障排查指南](#故障排查指南)
9. [结论](#结论)
10. [附录](#附录)

## 简介
本文件面向CPU性能调优，聚焦计算密集型任务优化。结合仓库中的渲染管线与数据收集模块，系统阐述以下主题：
- 光照数据收集算法（LightDataCollector）的批处理策略与内存访问模式
- 更新限制器（BandedPrimeLimiter）的批量调度策略
- 索引池复用（IndexPool）、数据预取与缓存友好的数据结构设计
- 算法复杂度优化：距离计算、视锥剔除与LOD思路
- JVM性能调优要点：GC参数、堆大小、线程池规模
- 性能分析方法：热点识别、CPU使用率分析与瓶颈定位技巧
- 实战案例：渲染循环优化、数据更新频率控制、计算负载平衡

## 项目结构
本项目采用分层组织：API层定义接口，backend层实现GPU/CPU交互与资源管理，impl层提供具体实现与任务执行框架，lib层包含通用工具与内存追踪。关键路径如下：
- common/src/backend/java/...：后端引擎核心（光照收集、绘制管理、索引池等）
- common/src/main/java/...：任务执行器、可视化更新限制器等
- common/src/backend/resources/assets/...：GLSL着色器（视锥剔除、光照查找表、数据散射）
- common/src/lib/java/...：内存追踪、原子工具等

```mermaid
graph TB
subgraph "API"
API["API 接口"]
end
subgraph "Backend"
LDC["LightDataCollector<br/>光照数据收集"]
DM["DrawManager<br/>绘制管理"]
IP["IndexPool<br/>索引池"]
MB["MemoryBuffer<br/>内存缓冲"]
end
subgraph "Impl"
BPL["BandedPrimeLimiter<br/>更新限制器"]
PTE["ParallelTaskExecutor<br/>并行任务执行器"]
STE["SerialTaskExecutor<br/>串行任务执行器"]
end
subgraph "Lib"
FMT["FlwMemoryTracker<br/>内存追踪"]
end
subgraph "Shaders"
CULL["cull.glsl<br/>视锥剔除"]
LUT["light_lut.glsl<br/>光照查找表"]
SCAT["scatter.glsl<br/>数据散射"]
end
API --> DM
DM --> LDC
DM --> IP
LDC --> MB
PTE --> DM
STE --> DM
FMT --> MB
LDC --> LUT
DM --> CULL
DM --> SCAT
```

**图示来源** 
- [LightDataCollector.java:1-335](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/LightDataCollector.java#L1-L335)
- [DrawManager.java:1-197](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/DrawManager.java#L1-L197)
- [IndexPool.java:1-89](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/IndexPool.java#L1-L89)
- [MemoryBuffer.java:1-51](file://common/src/backend/java/dev/engine_room/flywheel/backend/util/MemoryBuffer.java#L1-L51)
- [BandedPrimeLimiter.java:1-29](file://common/src/main/java/dev/engine_room/flywheel/impl/visual/BandedPrimeLimiter.java#L1-L29)
- [ParallelTaskExecutor.java:1-247](file://common/src/main/java/dev/engine_room/flywheel/impl/task/ParallelTaskExecutor.java#L1-L247)
- [SerialTaskExecutor.java:1-35](file://common/src/main/java/dev/engine_room/flywheel/impl/task/SerialTaskExecutor.java#L1-L35)
- [FlwMemoryTracker.java:1-67](file://common/src/lib/java/dev/engine_room/flywheel/lib/memory/FlwMemoryTracker.java#L1-L67)
- [cull.glsl:30-60](file://common/src/backend/resources/assets/flywheel/flywheel/internal/indirect/cull.glsl#L30-L60)
- [light_lut.glsl:152-185](file://common/src/backend/resources/assets/flywheel/flywheel/internal/light_lut.glsl#L152-L185)
- [scatter.glsl:1-50](file://common/src/backend/resources/assets/flywheel/flywheel/internal/indirect/scatter.glsl#L1-L50)

**章节来源**
- [README.md:1-65](file://README.md#L1-L65)

## 核心组件
- LightDataCollector：按区块批量采集光照与遮挡信息，区分Fast/Slow路径，优先走Direct DataLayer访问以减少调用开销；写入紧凑打包字节到GPU可见缓冲区。
- BandedPrimeLimiter：基于质数除数的分带更新限制器，随距离平方增大更新频率降低，减少高频更新带来的CPU压力。
- IndexPool：聚合多个IndexSequence的索引序列，批量填充至连续内存并一次性上传EBO，避免频繁小写操作。
- ParallelTaskExecutor/SerialTaskExecutor：工作窃取式并行执行器与串行执行器，支持同步点与条件等待，用于将计算任务分摊到多核。
- DrawManager：实例化与初始化队列管理，帧计划创建与渲染阶段协调，配合Instancer进行大规模实例更新。
- MemoryBuffer：按需扩容的线性内存缓冲，stride对齐，减少realloc次数。
- FlwMemoryTracker：对CPU/GPU内存分配进行原子计数，便于监控与诊断。

**章节来源**
- [LightDataCollector.java:1-335](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/LightDataCollector.java#L1-L335)
- [BandedPrimeLimiter.java:1-29](file://common/src/main/java/dev/engine_room/flywheel/impl/visual/BandedPrimeLimiter.java#L1-L29)
- [IndexPool.java:1-89](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/IndexPool.java#L1-L89)
- [ParallelTaskExecutor.java:1-247](file://common/src/main/java/dev/engine_room/flywheel/impl/task/ParallelTaskExecutor.java#L1-L247)
- [SerialTaskExecutor.java:1-35](file://common/src/main/java/dev/engine_room/flywheel/impl/task/SerialTaskExecutor.java#L1-L35)
- [DrawManager.java:1-197](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/DrawManager.java#L1-L197)
- [MemoryBuffer.java:1-51](file://common/src/backend/java/dev/engine_room/flywheel/backend/util/MemoryBuffer.java#L1-L51)
- [FlwMemoryTracker.java:1-67](file://common/src/lib/java/dev/engine_room/flywheel/lib/memory/FlwMemoryTracker.java#L1-L67)

## 架构总览
下图展示从任务提交到渲染的关键流程，包括并行任务执行、光照数据收集、索引合并与GPU上传、以及视锥剔除与着色器阶段。

```mermaid
sequenceDiagram
participant App as "应用/主循环"
participant TaskExec as "ParallelTaskExecutor"
participant DrawMgr as "DrawManager"
participant LDC as "LightDataCollector"
participant IPool as "IndexPool"
participant GPU as "GPU驱动"
participant Shader as "cull.glsl/light_lut.glsl"
App->>TaskExec : "提交计算任务"
TaskExec-->>App : "返回句柄/同步点"
App->>DrawMgr : "创建帧计划/更新实例"
DrawMgr->>LDC : "collectSection(ptr, section)"
LDC->>LDC : "Fast路径直接读取DataLayer"
LDC-->>DrawMgr : "写入打包光照数据"
DrawMgr->>IPool : "updateCount()/flush()"
IPool->>GPU : "upload EBO"
DrawMgr->>Shader : "视锥剔除/光照采样"
Shader-->>GPU : "输出裁剪结果"
GPU-->>App : "完成一帧"
```

**图示来源** 
- [ParallelTaskExecutor.java:1-247](file://common/src/main/java/dev/engine_room/flywheel/impl/task/ParallelTaskExecutor.java#L1-L247)
- [DrawManager.java:1-197](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/DrawManager.java#L1-L197)
- [LightDataCollector.java:1-335](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/LightDataCollector.java#L1-L335)
- [IndexPool.java:1-89](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/IndexPool.java#L1-L89)
- [cull.glsl:30-60](file://common/src/backend/resources/assets/flywheel/flywheel/internal/indirect/cull.glsl#L30-L60)
- [light_lut.glsl:152-185](file://common/src/backend/resources/assets/flywheel/flywheel/internal/light_lut.glsl#L152-L185)

## 详细组件分析

### 光照数据收集（LightDataCollector）
- 设计要点
  - Fast路径通过Direct DataLayer访问块光与天光，避免逐块查询开销；Slow路径回退到通用监听器。
  - 中心区域、面片、条带、角落分段采集，保证边界一致性并减少重复计算。
  - 写入时使用紧凑打包（block|sky各4位），提高缓存命中率与带宽利用率。
- 复杂度与内存
  - 每个区块约(18^3)次采样，但Fast路径以平面/条带批量访问，提升顺序读特性。
  - BitSet记录遮挡，转long数组后顺序写入，利于SIMD与预取。
- 优化建议
  - 保持stride对齐与连续内存布局，减少跨页访问。
  - 在多线程环境下，尽量分区无共享的数据段以降低竞争。

```mermaid
flowchart TD
Start(["开始"]) --> Detect["检测可用数据层"]
Detect --> |Fast| FastPath["Fast路径：直接DataLayer"]
Detect --> |Slow| SlowPath["Slow路径：通用监听器"]
FastPath --> Center["采集中心区域"]
FastPath --> Planes["采集XZ/YZ/XY面片"]
FastPath --> Strips["采集X/Y/Z条带"]
FastPath --> Corners["采集角落"]
SlowPath --> Loop["三重循环采样"]
Center --> Write["打包写入内存"]
Planes --> Write
Strips --> Write
Corners --> Write
Loop --> Write
Write --> End(["结束"])
```

**图示来源** 
- [LightDataCollector.java:1-335](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/LightDataCollector.java#L1-L335)

**章节来源**
- [LightDataCollector.java:1-335](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/LightDataCollector.java#L1-L335)

### 更新限制器（BandedPrimeLimiter）
- 设计要点
  - 基于tick计数与距离平方的分带除数，距离越远更新间隔越长，显著降低高频更新。
  - 质数序列作为除数，避免周期性同步导致的抖动。
- 适用场景
  - 动态实体或区块边缘对象的状态更新，如动画、粒子、AI状态。
- 优化建议
  - 根据硬件与场景密度调整DIVISOR_SEQUENCE，权衡视觉质量与CPU占用。

```mermaid
flowchart TD
S(["shouldUpdate(distanceSquared)"]) --> T["tickCount++"]
T --> D["dSq = ceil(distanceSquared)"]
D --> I["i = dSq / 2048"]
I --> Clamp["clamp(i, 0..N)"]
Clamp --> Div["取除数 DIVISOR_SEQUENCE[i]"]
Div --> Check{"tickCount % Div == 0 ?"}
Check --> |是| Allow["允许更新"]
Check --> |否| Deny["跳过更新"]
```

**图示来源** 
- [BandedPrimeLimiter.java:1-29](file://common/src/main/java/dev/engine_room/flywheel/impl/visual/BandedPrimeLimiter.java#L1-L29)

**章节来源**
- [BandedPrimeLimiter.java:1-29](file://common/src/main/java/dev/engine_room/flywheel/impl/visual/BandedPrimeLimiter.java#L1-L29)

### 索引池复用（IndexPool）
- 设计要点
  - 维护IndexSequence到计数与起始偏移的映射，批量填充连续内存后一次上传EBO。
  - 使用脏标记减少不必要的flush。
- 复杂度与内存
  - flush时O(N)遍历计数并拼接索引，内存分配一次，减少碎片与驱动调用。
- 优化建议
  - 合理预估最大索引数量，避免频繁扩容；对热路径使用固定容量缓冲。

```mermaid
classDiagram
class IndexPool {
+firstIndex(sequence) int
+updateCount(sequence, count) void
+flush() void
+bind(vertexArray) void
-indexCounts : Reference2IntMap
-firstIndices : Reference2IntMap
-dirty : boolean
-ebo : GlBuffer
}
```

**图示来源** 
- [IndexPool.java:1-89](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/IndexPool.java#L1-L89)

**章节来源**
- [IndexPool.java:1-89](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/IndexPool.java#L1-L89)

### 任务执行器（ParallelTaskExecutor/SerialTaskExecutor）
- 设计要点
  - 并行执行器采用工作窃取队列与自旋+等待混合策略，降低延迟。
  - 支持syncUntil/syncWhile/syncPoint，便于与渲染主循环协作。
- 复杂度与并发
  - 任务入队O(1)，出队O(1)；错误日志限流避免刷屏。
- 优化建议
  - 根据CPU核心数与任务粒度设置threadCount；短任务可合并为批次。

```mermaid
sequenceDiagram
participant Main as "主线程"
participant Exec as "ParallelTaskExecutor"
participant W1 as "WorkerThread #1"
participant Wn as "WorkerThread #n"
Main->>Exec : "execute(task)"
Exec->>Exec : "taskQueue.add(task)"
Exec->>W1 : "通知唤醒"
W1->>W1 : "pollFirst()/pollLast()"
W1->>W1 : "processTask(task)"
W1-->>Exec : "waitGroup.done()"
Main->>Exec : "syncPoint()/syncUntil(cond)"
Exec-->>Main : "返回完成/条件满足"
```

**图示来源** 
- [ParallelTaskExecutor.java:1-247](file://common/src/main/java/dev/engine_room/flywheel/impl/task/ParallelTaskExecutor.java#L1-L247)
- [SerialTaskExecutor.java:1-35](file://common/src/main/java/dev/engine_room/flywheel/impl/task/SerialTaskExecutor.java#L1-L35)

**章节来源**
- [ParallelTaskExecutor.java:1-247](file://common/src/main/java/dev/engine_room/flywheel/impl/task/ParallelTaskExecutor.java#L1-L247)
- [SerialTaskExecutor.java:1-35](file://common/src/main/java/dev/engine_room/flywheel/impl/task/SerialTaskExecutor.java#L1-L35)

### 绘制管理（DrawManager）
- 设计要点
  - 延迟初始化Instancer，仅在render阶段统一初始化，避免帧内抖动。
  - 创建ForEachPlan并行更新所有Instancer，充分利用多核。
- 优化建议
  - 将无关模型过滤，减少无效初始化；对热点Instancer做增量更新。

```mermaid
flowchart TD
A["getInstancer(key)"] --> B{"是否存在?"}
B --> |否| C["createAndDeferInit(key)"]
C --> D["加入initializationQueue"]
B --> |是| E["返回现有实例"]
D --> F["render(): 批量初始化"]
F --> G["parallelUpdate() 并行更新"]
```

**图示来源** 
- [DrawManager.java:1-197](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/DrawManager.java#L1-L197)

**章节来源**
- [DrawManager.java:1-197](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/DrawManager.java#L1-L197)

### 内存缓冲与追踪（MemoryBuffer/FlwMemoryTracker）
- 设计要点
  - MemoryBuffer按stride增长，减少realloc；FlwMemoryTracker原子计数CPU/GPU内存。
- 优化建议
  - 预估峰值容量，避免频繁扩容；在关键路径前后记录内存变化，辅助定位泄漏。

**章节来源**
- [MemoryBuffer.java:1-51](file://common/src/backend/java/dev/engine_room/flywheel/backend/util/MemoryBuffer.java#L1-L51)
- [FlwMemoryTracker.java:1-67](file://common/src/lib/java/dev/engine_room/flywheel/lib/memory/FlwMemoryTracker.java#L1-L67)

### 着色器与GPU侧优化（cull.glsl/light_lut.glsl/scatter.glsl）
- cull.glsl：向量化球体视锥相交测试，仅用少量FMA与布尔运算，减少ALU压力。
- light_lut.glsl：预取3x3x3光照数据，打包uint节省内存与后续ALU。
- scatter.glsl：工作组级拷贝，利用staging buffer与局部变量重排指令顺序，减少 stalls。

**章节来源**
- [cull.glsl:30-60](file://common/src/backend/resources/assets/flywheel/flywheel/internal/indirect/cull.glsl#L30-L60)
- [light_lut.glsl:152-185](file://common/src/backend/resources/assets/flywheel/flywheel/internal/light_lut.glsl#L152-L185)
- [scatter.glsl:1-50](file://common/src/backend/resources/assets/flywheel/flywheel/internal/indirect/scatter.glsl#L1-L50)

## 依赖关系分析
- 组件耦合
  - DrawManager依赖IndexPool与LightDataCollector，负责编排帧内更新与资源上传。
  - ParallelTaskExecutor与DrawManager解耦，通过Plan抽象任务。
  - LightDataCollector依赖底层LevelAccessor与LightEngine，Fast路径通过扩展接口加速。
- 外部依赖
  - GLSL着色器与OpenGL驱动交互，使用std430缓冲与本地工作组。
  - Fastutil集合用于高效映射与整数映射。

```mermaid
graph LR
DM["DrawManager"] --> IP["IndexPool"]
DM --> LDC["LightDataCollector"]
LDC --> LA["LevelAccessor/LightEngine"]
DM --> SH["cull.glsl/light_lut.glsl"]
DM --> SC["scatter.glsl"]
PTE["ParallelTaskExecutor"] --> DM
```

**图示来源** 
- [DrawManager.java:1-197](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/DrawManager.java#L1-L197)
- [LightDataCollector.java:1-335](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/LightDataCollector.java#L1-L335)
- [IndexPool.java:1-89](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/IndexPool.java#L1-L89)
- [ParallelTaskExecutor.java:1-247](file://common/src/main/java/dev/engine_room/flywheel/impl/task/ParallelTaskExecutor.java#L1-L247)
- [cull.glsl:30-60](file://common/src/backend/resources/assets/flywheel/flywheel/internal/indirect/cull.glsl#L30-L60)
- [light_lut.glsl:152-185](file://common/src/backend/resources/assets/flywheel/flywheel/internal/light_lut.glsl#L152-L185)
- [scatter.glsl:1-50](file://common/src/backend/resources/assets/flywheel/flywheel/internal/indirect/scatter.glsl#L1-L50)

**章节来源**
- [DrawManager.java:1-197](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/DrawManager.java#L1-L197)
- [LightDataCollector.java:1-335](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/LightDataCollector.java#L1-L335)
- [IndexPool.java:1-89](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/IndexPool.java#L1-L89)
- [ParallelTaskExecutor.java:1-247](file://common/src/main/java/dev/engine_room/flywheel/impl/task/ParallelTaskExecutor.java#L1-L247)

## 性能考量与优化建议
- 批处理优化
  - 使用IndexPool批量合并索引，减少驱动调用与内存碎片。
  - LightDataCollector按面片/条带顺序访问，提升缓存命中与预取效率。
- 数据预取与缓存友好
  - 保持stride对齐与连续内存布局，避免随机访问。
  - 在GLSL中使用预取数组与打包类型，减少带宽与ALU。
- 算法复杂度优化
  - 距离计算：使用平方距离比较，避免sqrt；在视锥剔除中采用向量化测试。
  - 视锥剔除：cull.glsl中向量化球体测试，减少分支与函数调用。
  - LOD系统：结合BandedPrimeLimiter的分带思想，按距离选择不同精度与更新频率。
- JVM性能调优
  - GC参数：针对低延迟需求，优先G1GC或ZGC，设置合理的堆大小与暂停目标。
  - 堆内存：根据场景规模设置-Xms/-Xmx，避免频繁Full GC。
  - 线程池：根据CPU核心数与任务粒度配置ParallelTaskExecutor线程数，避免过度并行导致上下文切换。
- 性能分析方法
  - 热点代码识别：使用JFR/Async Profiler定位CPU热点与锁竞争。
  - CPU使用率分析：观察用户态/内核态占比，判断I/O或锁阻塞。
  - 瓶颈定位：结合内存追踪与GPU指标，区分CPU与GPU瓶颈。

[本节为通用指导，不直接分析具体文件]

## 故障排查指南
- 常见问题
  - 光照数据异常：检查Fast/Slow路径选择与DataLayer可用性。
  - 索引错位：确认IndexPool.flush顺序与firstIndex映射正确性。
  - 任务卡死：检查ParallelTaskExecutor的syncPoint与WaitGroup状态。
  - 内存泄漏：通过FlwMemoryTracker对比分配与释放差值。
- 调试步骤
  - 启用模型警告标志，排查空网格或材质为空的情况。
  - 在关键路径前后打印内存与任务队列长度，定位堆积点。
  - 使用着色器调试工具验证cull.glsl与light_lut.glsl输出。

**章节来源**
- [DrawManager.java:104-142](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/DrawManager.java#L104-L142)
- [FlwMemoryTracker.java:44-67](file://common/src/lib/java/dev/engine_room/flywheel/lib/memory/FlwMemoryTracker.java#L44-L67)

## 结论
通过对LightDataCollector、BandedPrimeLimiter、IndexPool与任务执行器的协同优化，项目在CPU与GPU两侧均实现了高吞吐与低延迟。结合JVM调优与性能分析方法，可在复杂场景中稳定维持帧率与响应性。建议持续监控热点与内存趋势，迭代优化批处理与并行度。

[本节为总结，不直接分析具体文件]

## 附录
- 术语说明
  - 视锥剔除：剔除不在相机视野内的几何体，减少绘制调用。
  - LOD：细节层次，按距离选择不同精度模型。
  - Staging Buffer：CPU/GPU间临时传输缓冲。
- 参考链接
  - 项目README与API文档，了解集成方式与扩展点。

[本节为概念性内容，不直接分析具体文件]