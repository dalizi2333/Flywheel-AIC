# InstancerProvider 工厂

<cite>
**本文引用的文件**   
- [InstancerProvider.java](file://common/src/api/java/dev/engine_room/flywheel/api/instance/InstancerProvider.java)
- [InstancerProviderImpl.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/InstancerProviderImpl.java)
- [EngineImpl.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/EngineImpl.java)
- [DrawManager.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/DrawManager.java)
- [InstancedDrawManager.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/instancing/InstancedDrawManager.java)
- [IndirectDrawManager.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/indirect/IndirectDrawManager.java)
- [InstancedInstancer.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/instancing/InstancedInstancer.java)
- [IndirectInstancer.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/indirect/IndirectInstancer.java)
- [BaseInstancer.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/BaseInstancer.java)
- [InstanceType.java](file://common/src/api/java/dev/engine_room/flywheel/api/instance/InstanceType.java)
- [BackendManagerImpl.java](file://common/src/main/java/dev/engine_room/flywheel/impl/BackendManagerImpl.java)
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
本文件围绕 Flywheel 中的 InstancerProvider 工厂模式进行系统化说明，重点解释：
- InstancerProvider 接口的设计目的与工作原理
- 如何根据布局信息（InstanceType、Model）和渲染偏置（bias）创建合适的 Instancer 实例
- 工厂模式在 Flywheel 中的作用：后端抽象与实例化策略选择机制
- 不同后端（Instancing 与 Indirect）的 Instancer 创建逻辑与选择标准
- 使用示例与自定义实例化策略的建议
- 错误处理与异常情况的处理建议

## 项目结构
与 InstancerProvider 相关的代码主要分布在 API 层与后端实现层：
- API 层定义 InstancerProvider 接口以及 InstanceType、Instancer 等核心类型
- 后端实现层通过 DrawManager 抽象出两种具体后端：InstancedDrawManager 与 IndirectDrawManager
- EngineImpl 提供统一的引擎入口，并通过内部类为可视化上下文暴露 InstancerProvider
- InstancerProviderImpl 将调用委派给 EngineImpl，最终由 DrawManager 完成实例化与缓存

```mermaid
graph TB
A["API: InstancerProvider"] --> B["实现: InstancerProviderImpl"]
B --> C["引擎: EngineImpl"]
C --> D["抽象: DrawManager"]
D --> E["后端A: InstancedDrawManager"]
D --> F["后端B: IndirectDrawManager"]
E --> G["实例: InstancedInstancer"]
F --> H["实例: IndirectInstancer"]
```

图表来源
- [InstancerProvider.java:1-49](file://common/src/api/java/dev/engine_room/flywheel/api/instance/InstancerProvider.java#L1-L49)
- [InstancerProviderImpl.java:1-16](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/InstancerProviderImpl.java#L1-L16)
- [EngineImpl.java:121-123](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/EngineImpl.java#L121-L123)
- [DrawManager.java:30-59](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/DrawManager.java#L30-L59)
- [InstancedDrawManager.java:35-70](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/instancing/InstancedDrawManager.java#L35-L70)
- [IndirectDrawManager.java:41-71](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/indirect/IndirectDrawManager.java#L41-L71)

章节来源
- [InstancerProvider.java:1-49](file://common/src/api/java/dev/engine_room/flywheel/api/instance/InstancerProvider.java#L1-L49)
- [InstancerProviderImpl.java:1-16](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/InstancerProviderImpl.java#L1-L16)
- [EngineImpl.java:121-123](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/EngineImpl.java#L121-L123)
- [DrawManager.java:30-59](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/DrawManager.java#L30-L59)

## 核心组件
- InstancerProvider：对外暴露获取 Instancer 的统一入口，支持按 InstanceType、Model 与 bias 参数化。同一帧内相同参数返回相同实例，跨帧不可复用。
- InstancerProviderImpl：轻量适配器，将请求转发到 EngineImpl。
- EngineImpl：维护 DrawManager，并提供 instancer(environment, type, model, bias) 方法。
- DrawManager：抽象绘制管理器，负责 Instancer 的创建、延迟初始化、生命周期管理与渲染流程。
- InstancedDrawManager / IndirectDrawManager：两种后端的具体实现，分别创建 InstancedInstancer 与 IndirectInstancer。
- InstancedInstancer / IndirectInstancer：两种 Instancer 的具体实现，分别基于顶点缓冲与间接绘制。

章节来源
- [InstancerProvider.java:1-49](file://common/src/api/java/dev/engine_room/flywheel/api/instance/InstancerProvider.java#L1-L49)
- [InstancerProviderImpl.java:1-16](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/InstancerProviderImpl.java#L1-L16)
- [EngineImpl.java:121-123](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/EngineImpl.java#L121-L123)
- [DrawManager.java:30-59](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/DrawManager.java#L30-L59)
- [InstancedDrawManager.java:221-242](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/instancing/InstancedDrawManager.java#L221-L242)
- [IndirectDrawManager.java:74-83](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/indirect/IndirectDrawManager.java#L74-L83)

## 架构总览
下图展示了从 InstancerProvider 到具体 Instancer 的完整调用链与后端选择路径。

```mermaid
sequenceDiagram
participant Client as "客户端"
participant Provider as "InstancerProvider"
participant Impl as "InstancerProviderImpl"
participant Engine as "EngineImpl"
participant DM as "DrawManager"
participant Backend as "具体后端(DrawManager)"
participant I as "Instancer(Instanced/Indirect)"
Client->>Provider : instancer(type, model, bias)
Provider-->>Client : 委托给 Impl
Impl->>Engine : instancer(environment, type, model, bias)
Engine->>DM : getInstancer(key)
DM->>DM : computeIfAbsent(key)
DM->>Backend : create(key)
Backend-->>DM : 返回新 Instancer
DM-->>Engine : 返回 Instancer
Engine-->>Impl : 返回 Instancer
Impl-->>Client : 返回 Instancer
```

图表来源
- [InstancerProvider.java:36-47](file://common/src/api/java/dev/engine_room/flywheel/api/instance/InstancerProvider.java#L36-L47)
- [InstancerProviderImpl.java:10-15](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/InstancerProviderImpl.java#L10-L15)
- [EngineImpl.java:121-123](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/EngineImpl.java#L121-L123)
- [DrawManager.java:52-59](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/DrawManager.java#L52-L59)
- [InstancedDrawManager.java:221-242](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/instancing/InstancedDrawManager.java#L221-L242)
- [IndirectDrawManager.java:74-83](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/indirect/IndirectDrawManager.java#L74-L83)

## 详细组件分析

### InstancerProvider 接口设计
- 设计目标：以统一方式根据 InstanceType、Model 与 bias 获取 Instancer；保证同帧同参返回同一实例，避免重复创建；不跨帧复用。
- 渲染顺序控制：通过 bias 控制不同 Instancer 之间的绘制顺序；模型内 Mesh 保持声明顺序。
- 默认重载：无 bias 时默认为 0。

章节来源
- [InstancerProvider.java:1-49](file://common/src/api/java/dev/engine_room/flywheel/api/instance/InstancerProvider.java#L1-L49)

### InstancerProviderImpl 适配器
- 作用：将 API 调用转发到 EngineImpl，并注入 Environment（当前环境）。
- 线程安全：由上层 DrawManager 与缓存机制保障。

章节来源
- [InstancerProviderImpl.java:1-16](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/InstancerProviderImpl.java#L1-L16)
- [EngineImpl.java:121-123](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/EngineImpl.java#L121-L123)

### EngineImpl 引擎入口
- 职责：持有 DrawManager，提供 instancer(environment, type, model, bias) 方法；统一管理渲染与资源。
- 可视化上下文：内部类 VisualizationContextImpl 暴露 InstancerProvider 实例。

章节来源
- [EngineImpl.java:121-123](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/EngineImpl.java#L121-L123)
- [EngineImpl.java:137-148](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/EngineImpl.java#L137-L148)

### DrawManager 抽象与缓存
- 关键职责：
  - 通过 InstancerKey（包含 environment、type、model、bias）作为键，缓存 Instancer
  - 首次请求时创建并延迟初始化（仅当有可渲染内容时）
  - 每帧并行更新与清理
- 选择策略：create(key) 由具体后端实现决定返回何种 Instancer。

章节来源
- [DrawManager.java:30-59](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/DrawManager.java#L30-L59)
- [DrawManager.java:91-102](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/DrawManager.java#L91-L102)
- [DrawManager.java:104-142](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/DrawManager.java#L104-L142)

### 后端 A：InstancedDrawManager 与 InstancedInstancer
- 创建逻辑：create(key) 返回 InstancedInstancer，initialize(key, instancer) 为每个 Model.Mesh 生成 InstancedDraw 并加入排序列表。
- 数据流：实例数据写入 VBO，按材质与 bias 排序后提交绘制。
- OIT 支持：对透明材质走独立管线。

章节来源
- [InstancedDrawManager.java:221-242](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/instancing/InstancedDrawManager.java#L221-L242)
- [InstancedInstancer.java:27-33](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/instancing/InstancedInstancer.java#L27-L33)
- [InstancedInstancer.java:47-67](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/instancing/InstancedInstancer.java#L47-L67)

### 后端 B：IndirectDrawManager 与 IndirectInstancer
- 创建逻辑：create(key) 返回 IndirectInstancer，initialize(key, instancer) 将其注册到 IndirectCullingGroup。
- 数据流：使用 StagingBuffer 与 GPU 侧合并/剔除，减少 CPU-GPU 同步开销。
- OIT 支持：按需启用 OIT 管线。

章节来源
- [IndirectDrawManager.java:74-83](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/indirect/IndirectDrawManager.java#L74-L83)
- [IndirectInstancer.java:57-63](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/indirect/IndirectInstancer.java#L57-L63)
- [IndirectInstancer.java:326-375](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/indirect/IndirectInstancer.java#L326-L375)

### BaseInstancer 与实例管理
- BaseInstancer：通用实例容器，维护 instances/handles、变更位图、可见性/删除状态、窃取实例等。
- IndirectInstancer：基于页式存储与原子位图的高并发实例管理。

章节来源
- [BaseInstancer.java:1-176](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/BaseInstancer.java#L1-L176)
- [IndirectInstancer.java:88-152](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/indirect/IndirectInstancer.java#L88-L152)

### InstanceType 与布局
- InstanceType 描述实例的内存布局、写入器、顶点着色器与剔除着色器。
- Instancer 创建时依据 layout() 计算 stride、writer() 用于批量写入。

章节来源
- [InstanceType.java:1-63](file://common/src/api/java/dev/engine_room/flywheel/api/instance/InstanceType.java#L1-L63)
- [InstancedInstancer.java:27-33](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/instancing/InstancedInstancer.java#L27-L33)
- [IndirectInstancer.java:57-63](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/indirect/IndirectInstancer.java#L57-L63)

### 后端选择机制
- 选择入口：BackendManagerImpl 根据配置与可用性选择后端（如 Instancing 或 Indirect）。
- 运行时回退：若编译失败或驱动问题，触发 triggerFallback 回退到关闭或其他可用后端。

章节来源
- [BackendManagerImpl.java:42-75](file://common/src/main/java/dev/engine_room/flywheel/impl/BackendManagerImpl.java#L42-L75)
- [InstancedDrawManager.java:302-305](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/instancing/InstancedDrawManager.java#L302-L305)
- [IndirectDrawManager.java:287-290](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/indirect/IndirectDrawManager.java#L287-L290)

## 依赖关系分析
```mermaid
classDiagram
class InstancerProvider {
+instancer(type, model, bias) Instancer
}
class InstancerProviderImpl {
-engine : EngineImpl
+instancer(type, model, bias) Instancer
}
class EngineImpl {
-drawManager : DrawManager
+instancer(environment, type, model, bias) Instancer
}
class DrawManager {
<<abstract>>
+getInstancer(key) AbstractInstancer
#create(key) N
#initialize(key, instancer) void
}
class InstancedDrawManager {
+create(key) InstancedInstancer
+initialize(key, instancer) void
}
class IndirectDrawManager {
+create(key) IndirectInstancer
+initialize(key, instancer) void
}
class InstancedInstancer
class IndirectInstancer
InstancerProvider <|.. InstancerProviderImpl
InstancerProviderImpl --> EngineImpl : "委托"
EngineImpl --> DrawManager : "持有"
DrawManager <|-- InstancedDrawManager
DrawManager <|-- IndirectDrawManager
InstancedDrawManager --> InstancedInstancer : "创建"
IndirectDrawManager --> IndirectInstancer : "创建"
```

图表来源
- [InstancerProvider.java:1-49](file://common/src/api/java/dev/engine_room/flywheel/api/instance/InstancerProvider.java#L1-L49)
- [InstancerProviderImpl.java:1-16](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/InstancerProviderImpl.java#L1-L16)
- [EngineImpl.java:121-123](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/EngineImpl.java#L121-L123)
- [DrawManager.java:30-59](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/DrawManager.java#L30-L59)
- [InstancedDrawManager.java:221-242](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/instancing/InstancedDrawManager.java#L221-L242)
- [IndirectDrawManager.java:74-83](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/indirect/IndirectDrawManager.java#L74-L83)

## 性能考量
- 同帧缓存：DrawManager 通过 InstancerKey 缓存 Instancer，避免重复创建与资源分配。
- 延迟初始化：仅在实例数量大于 0 时初始化，减少无用开销。
- 增量更新：BaseInstancer 使用位图标记变更，IndirectInstancer 使用页级位图与 StagingBuffer 批量上传。
- 排序优化：InstancedDrawManager 按 bias、Mesh 索引与材质排序，减少状态切换。
- OIT 条件执行：仅在存在透明材质时启用 OIT 管线。

章节来源
- [DrawManager.java:91-102](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/DrawManager.java#L91-L102)
- [InstancedInstancer.java:47-67](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/instancing/InstancedInstancer.java#L47-L67)
- [IndirectInstancer.java:326-375](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/indirect/IndirectInstancer.java#L326-L375)
- [InstancedDrawManager.java:90-106](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/instancing/InstancedDrawManager.java#L90-L106)

## 故障排查指南
- 空模型警告：当 Model 无 Mesh 或材质组件为空时，DrawManager 会记录警告并跳过初始化。
- 驱动/编译错误：后端在 render/renderCrumbling 中捕获异常并触发 fallback，必要时重置渲染器。
- 实例窃取边界：stealInstance 对 null、已删除、跨后端实例进行保护，避免未定义行为。
- 线程安全：BaseInstancer 使用锁与位图，IndirectInstancer 使用原子操作与 CAS 扩容，确保并发安全。

章节来源
- [DrawManager.java:104-142](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/DrawManager.java#L104-L142)
- [EngineImpl.java:89-98](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/EngineImpl.java#L89-L98)
- [BaseInstancer.java:74-122](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/BaseInstancer.java#L74-L122)
- [IndirectInstancer.java:451-495](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/indirect/IndirectInstancer.java#L451-L495)

## 结论
InstancerProvider 是 Flywheel 中面向用户的统一工厂入口，结合 EngineImpl 与 DrawManager 抽象，实现了灵活的后端选择与高效的实例化管理。通过 InstanceType 提供的布局与写入器，系统能够以最小开销将 Java 对象转换为 GPU 所需的数据格式。Instanced 与 Indirect 两种后端分别适用于不同的场景与硬件能力，且具备完善的错误回退与性能优化策略。

## 附录

### 使用示例（步骤说明）
- 获取 InstancerProvider：通过可视化上下文或引擎提供的接口获得 InstancerProvider 实例。
- 调用 instancer(type, model, bias)：传入 InstanceType、Model 与可选 bias，得到对应 Instancer。
- 创建与管理实例：使用 Instancer.createInstance() 创建实例，修改属性后自动持久化。
- 自定义策略：如需自定义后端选择或实例化策略，可扩展 DrawManager 的 create/initialize 方法，或在后端注册阶段调整优先级。

章节来源
- [InstancerProvider.java:36-47](file://common/src/api/java/dev/engine_room/flywheel/api/instance/InstancerProvider.java#L36-L47)
- [EngineImpl.java:137-148](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/EngineImpl.java#L137-L148)
- [DrawManager.java:52-59](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/DrawManager.java#L52-L59)

### 流程图：Instancer 创建与初始化
```mermaid
flowchart TD
Start(["开始"]) --> GetProvider["获取 InstancerProvider"]
GetProvider --> CallInstancer["调用 instancer(type, model, bias)"]
CallInstancer --> KeyGen["生成 InstancerKey"]
KeyGen --> CacheCheck{"缓存命中?"}
CacheCheck --> |是| ReturnInstancer["返回已有 Instancer"]
CacheCheck --> |否| Create["后端 create(key)"]
Create --> DeferInit["延迟初始化队列"]
DeferInit --> RenderLoop{"进入渲染循环"}
RenderLoop --> InitCheck{"实例数 > 0 ?"}
InitCheck --> |是| Initialize["initialize(key, instancer)"]
InitCheck --> |否| Remove["移除空实例"]
Initialize --> End(["结束"])
Remove --> End
ReturnInstancer --> End
```

图表来源
- [DrawManager.java:52-59](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/DrawManager.java#L52-L59)
- [DrawManager.java:91-102](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/DrawManager.java#L91-L102)
- [InstancedDrawManager.java:221-242](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/instancing/InstancedDrawManager.java#L221-L242)
- [IndirectDrawManager.java:74-83](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/indirect/IndirectDrawManager.java#L74-L83)