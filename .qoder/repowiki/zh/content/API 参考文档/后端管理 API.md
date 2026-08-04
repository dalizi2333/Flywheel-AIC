# 后端管理 API

<cite>
**本文档引用的文件**   
- [Backend.java](file://common/src/api/java/dev/engine_room/flywheel/api/backend/Backend.java)
- [Engine.java](file://common/src/api/java/dev/engine_room/flywheel/api/backend/Engine.java)
- [BackendManager.java](file://common/src/api/java/dev/engine_room/flywheel/api/backend/BackendManager.java)
- [RenderContext.java](file://common/src/api/java/dev/engine_room/flywheel/api/backend/RenderContext.java)
- [BackendImplemented.java](file://common/src/api/java/dev/engine_room/flywheel/api/backend/BackendImplemented.java)
- [FlwApiLink.java](file://common/src/api/java/dev/engine_room/flywheel/api/internal/FlwApiLink.java)
- [DependencyInjection.java](file://common/src/api/java/dev/engine_room/flywheel/api/internal/DependencyInjection.java)
- [Flywheel.java](file://common/src/api/java/dev/engine_room/flywheel/api/Flywheel.java)
- [BackendConfig.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/BackendConfig.java)
- [Backends.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/Backends.java)
- [FlwBackendXplat.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/FlwBackendXplat.java)
- [EngineImpl.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/EngineImpl.java)
- [BackendManagerImpl.java](file://common/src/main/java/dev/engine_room/flywheel/impl/BackendManagerImpl.java)
- [RenderContextImpl.java](file://common/src/main/java/dev/engine_room/flywheel/impl/event/RenderContextImpl.java)
</cite>

## 更新摘要
**所做更改**   
- 在 BackendConfig 部分新增了 UploadTiming 枚举的详细说明
- 更新了纹理上传时机配置的相关章节
- 添加了新的配置选项使用示例和最佳实践建议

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
本文件面向 Flywheel 的后端管理 API，重点围绕 Backend、Engine、BackendManager 与 RenderContext 四个核心接口展开。文档将说明如何获取与管理渲染后端（初始化、配置与生命周期），阐述 RenderContext 提供的渲染上下文能力（矩阵操作、状态管理与渲染调用），并给出完整的示例流程：初始化 Flywheel 引擎、获取渲染上下文、执行基本渲染操作。同时总结不同后端类型的特性与选择建议，以及错误处理与异常情况的处理方式。

## 项目结构
Flywheel 采用分层与模块化组织方式：
- API 层（common/src/api）：对外暴露的接口定义，包括 Backend、Engine、BackendManager、RenderContext 等。
- 后端实现（common/src/backend）：平台无关的后端实现细节，如编译管线、资源管理、通用引擎逻辑等。
- 具体实现（common/src/main）：针对运行时的具体实现类，例如 EngineImpl、BackendManagerImpl、RenderContextImpl 等。
- 平台适配（neoforge/vanillin*）：针对不同平台的集成与扩展点。

```mermaid
graph TB
subgraph "API 层"
A["Backend"]
B["Engine"]
C["BackendManager"]
D["RenderContext"]
end
subgraph "后端实现"
E["EngineImpl"]
F["BackendManagerImpl"]
G["RenderContextImpl"]
H["Backends"]
I["BackendConfig"]
end
subgraph "入口与链接"
J["Flywheel"]
K["FlwApiLink"]
L["DependencyInjection"]
end
J --> K
K --> C
C --> E
C --> H
E --> G
E --> I
C --> I
D --> G
```

图表来源
- [Backend.java:1-200](file://common/src/api/java/dev/engine_room/flywheel/api/backend/Backend.java#L1-L200)
- [Engine.java:1-200](file://common/src/api/java/dev/engine_room/flywheel/api/backend/Engine.java#L1-L200)
- [BackendManager.java:1-200](file://common/src/api/java/dev/engine_room/flywheel/api/backend/BackendManager.java#L1-L200)
- [RenderContext.java:1-200](file://common/src/api/java/dev/engine_room/flywheel/api/backend/RenderContext.java#L1-L200)
- [EngineImpl.java:1-200](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/EngineImpl.java#L1-L200)
- [BackendManagerImpl.java:1-200](file://common/src/main/java/dev/engine_room/flywheel/impl/BackendManagerImpl.java#L1-L200)
- [RenderContextImpl.java:1-200](file://common/src/main/java/dev/engine_room/flywheel/impl/event/RenderContextImpl.java#L1-L200)
- [Backends.java:1-200](file://common/src/backend/java/dev/engine_room/flywheel/backend/Backends.java#L1-L200)
- [BackendConfig.java:1-200](file://common/src/backend/java/dev/engine_room/flywheel/backend/BackendConfig.java#L1-L200)
- [Flywheel.java:1-200](file://common/src/api/java/dev/engine_room/flywheel/api/Flywheel.java#L1-L200)
- [FlwApiLink.java:1-200](file://common/src/api/java/dev/engine_room/flywheel/api/internal/FlwApiLink.java#L1-L200)
- [DependencyInjection.java:1-200](file://common/src/api/java/dev/engine_room/flywheel/api/internal/DependencyInjection.java#L1-L200)

章节来源
- [Backend.java:1-200](file://common/src/api/java/dev/engine_room/flywheel/api/backend/Backend.java#L1-L200)
- [Engine.java:1-200](file://common/src/api/java/dev/engine_room/flywheel/api/backend/Engine.java#L1-L200)
- [BackendManager.java:1-200](file://common/src/api/java/dev/engine_room/flywheel/api/backend/BackendManager.java#L1-L200)
- [RenderContext.java:1-200](file://common/src/api/java/dev/engine_room/flywheel/api/backend/RenderContext.java#L1-L200)
- [EngineImpl.java:1-200](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/EngineImpl.java#L1-L200)
- [BackendManagerImpl.java:1-200](file://common/src/main/java/dev/engine_room/flywheel/impl/BackendManagerImpl.java#L1-L200)
- [RenderContextImpl.java:1-200](file://common/src/main/java/dev/engine_room/flywheel/impl/event/RenderContextImpl.java#L1-L200)
- [Backends.java:1-200](file://common/src/backend/java/dev/engine_room/flywheel/backend/Backends.java#L1-L200)
- [BackendConfig.java:1-200](file://common/src/backend/java/dev/engine_room/flywheel/backend/BackendConfig.java#L1-L200)
- [Flywheel.java:1-200](file://common/src/api/java/dev/engine_room/flywheel/api/Flywheel.java#L1-L200)
- [FlwApiLink.java:1-200](file://common/src/api/java/dev/engine_room/flywheel/api/internal/FlwApiLink.java#L1-L200)
- [DependencyInjection.java:1-200](file://common/src/api/java/dev/engine_room/flywheel/api/internal/DependencyInjection.java#L1-L200)

## 核心组件
本节对四个关键接口进行概览性说明，帮助读者快速建立整体认知：
- Backend：表示一个渲染后端抽象，提供后端能力探测、初始化、销毁等生命周期方法，以及与底层图形驱动交互的统一视图。
- Engine：引擎接口，负责创建和管理渲染资源、管线、实例化系统、材质与着色器相关的高层能力；通常由 BackendManager 根据配置选择并构造。
- BackendManager：后端管理器，负责后端的发现、选择、初始化与销毁；对外暴露获取当前后端与引擎的方法。
- RenderContext：渲染上下文，封装每帧或每次渲染调用的状态（如矩阵栈、Uniforms、状态切换），并提供绘制调用入口。

章节来源
- [Backend.java:1-200](file://common/src/api/java/dev/engine_room/flywheel/api/backend/Backend.java#L1-L200)
- [Engine.java:1-200](file://common/src/api/java/dev/engine_room/flywheel/api/backend/Engine.java#L1-L200)
- [BackendManager.java:1-200](file://common/src/api/java/dev/engine_room/flywheel/api/backend/BackendManager.java#L1-L200)
- [RenderContext.java:1-200](file://common/src/api/java/dev/engine_room/flywheel/api/backend/RenderContext.java#L1-L200)

## 架构总览
下图展示了从应用入口到渲染上下文的典型调用链，以及后端管理器在其中的协调作用。

```mermaid
sequenceDiagram
participant App as "应用"
participant Fly as "Flywheel"
participant Link as "FlwApiLink"
participant BM as "BackendManager"
participant BE as "Backend"
participant EN as "Engine"
participant RC as "RenderContext"
App->>Fly : "启动/初始化"
Fly->>Link : "获取 API 链接"
Link-->>App : "返回 FlwApiLink"
App->>BM : "通过 FlwApiLink 获取 BackendManager"
BM->>BE : "选择并初始化后端"
BM->>EN : "创建引擎实例"
App->>RC : "获取渲染上下文"
RC-->>App : "返回可绘制的上下文"
App->>RC : "设置矩阵/状态/绘制"
RC-->>App : "完成一次渲染调用"
```

图表来源
- [Flywheel.java:1-200](file://common/src/api/java/dev/engine_room/flywheel/api/Flywheel.java#L1-L200)
- [FlwApiLink.java:1-200](file://common/src/api/java/dev/engine_room/flywheel/api/internal/FlwApiLink.java#L1-L200)
- [BackendManager.java:1-200](file://common/src/api/java/dev/engine_room/flywheel/api/backend/BackendManager.java#L1-L200)
- [Backend.java:1-200](file://common/src/api/java/dev/engine_room/flywheel/api/backend/Backend.java#L1-L200)
- [Engine.java:1-200](file://common/src/api/java/dev/engine_room/flywheel/api/backend/Engine.java#L1-L200)
- [RenderContext.java:1-200](file://common/src/api/java/dev/engine_room/flywheel/api/backend/RenderContext.java#L1-L200)

## 详细组件分析

### Backend 接口分析
- 职责：抽象渲染后端的能力边界，包含能力探测、初始化、销毁、资源清理等生命周期方法；可能提供设备信息、版本特性、限制参数等。
- 设计要点：
  - 生命周期清晰：init()、shutdown()、reset() 等方法确保资源正确分配与释放。
  - 能力探测：isSupported()、getCapabilities() 等用于运行时选择合适后端。
  - 错误处理：抛出明确异常或返回失败结果，便于上层统一处理。
- 常见实现：OpenGL 后端、Vulkan 后端等（由 Backends 工厂类提供）。

```mermaid
classDiagram
class Backend {
+isSupported() bool
+init(config) void
+shutdown() void
+reset() void
+getCapabilities() Capabilities
}
class BackendImplemented {
<<interface>>
+implement(backend) Backend
}
BackendImplemented ..|> Backend : "实现"
```

图表来源
- [Backend.java:1-200](file://common/src/api/java/dev/engine_room/flywheel/api/backend/Backend.java#L1-L200)
- [BackendImplemented.java:1-200](file://common/src/api/java/dev/engine_room/flywheel/api/backend/BackendImplemented.java#L1-L200)

章节来源
- [Backend.java:1-200](file://common/src/api/java/dev/engine_room/flywheel/api/backend/Backend.java#L1-L200)
- [BackendImplemented.java:1-200](file://common/src/api/java/dev/engine_room/flywheel/api/backend/BackendImplemented.java#L1-L200)

### Engine 接口分析
- 职责：提供渲染引擎的高级功能，如管线构建、实例化系统、材质与着色器管理、资源池等。
- 设计要点：
  - 资源管理：创建/销毁缓冲、纹理、程序对象等。
  - 管线与着色器：编译、链接、缓存与复用。
  - 实例化：批量绘制优化，减少 CPU-GPU 同步开销。
- 与 Backend 的关系：Engine 通常由 Backend 初始化时创建，共享后端能力与限制。

```mermaid
classDiagram
class Engine {
+createPipeline(...)
+createInstanceSystem(...)
+createMaterial(...)
+dispose()
}
class EngineImpl {
+createPipeline(...)
+createInstanceSystem(...)
+createMaterial(...)
+dispose()
}
Engine <|.. EngineImpl : "实现"
```

图表来源
- [Engine.java:1-200](file://common/src/api/java/dev/engine_room/flywheel/api/backend/Engine.java#L1-L200)
- [EngineImpl.java:1-200](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/EngineImpl.java#L1-L200)

章节来源
- [Engine.java:1-200](file://common/src/api/java/dev/engine_room/flywheel/api/backend/Engine.java#L1-L200)
- [EngineImpl.java:1-200](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/EngineImpl.java#L1-L200)

### BackendManager 接口分析
- 职责：后端管理器，负责后端的选择、初始化、销毁；提供获取当前后端与引擎的方法；支持多后端切换与热重载。
- 设计要点：
  - 选择策略：基于能力探测与配置决定使用哪个后端。
  - 生命周期：统一管理后端与引擎的 init/shutdown。
  - 配置注入：读取 BackendConfig 并应用到后端。
- 与 FlwApiLink 的关系：通过 API 链接暴露给应用层。

```mermaid
classDiagram
class BackendManager {
+selectAndInit(config) Backend
+getCurrentBackend() Backend
+getEngine() Engine
+shutdown() void
}
class BackendManagerImpl {
+selectAndInit(config) Backend
+getCurrentBackend() Backend
+getEngine() Engine
+shutdown() void
}
BackendManager <|.. BackendManagerImpl : "实现"
```

图表来源
- [BackendManager.java:1-200](file://common/src/api/java/dev/engine_room/flywheel/api/backend/BackendManager.java#L1-L200)
- [BackendManagerImpl.java:1-200](file://common/src/main/java/dev/engine_room/flywheel/impl/BackendManagerImpl.java#L1-L200)

章节来源
- [BackendManager.java:1-200](file://common/src/api/java/dev/engine_room/flywheel/api/backend/BackendManager.java#L1-L200)
- [BackendManagerImpl.java:1-200](file://common/src/main/java/dev/engine_room/flywheel/impl/BackendManagerImpl.java#L1-L200)

### RenderContext 接口分析
- 职责：渲染上下文，封装每帧的状态与绘制调用，包括矩阵操作、Uniforms 设置、状态切换与绘制命令。
- 设计要点：
  - 矩阵操作：push/pop、setModelView、setProjection 等。
  - 状态管理：深度测试、混合模式、采样器等。
  - 渲染调用：drawMesh、drawInstances、bindShader 等。
- 与 Engine 的关系：Engine 提供资源与管线，RenderContext 负责在帧内按顺序提交绘制。

```mermaid
classDiagram
class RenderContext {
+pushMatrix()
+popMatrix()
+setModelView(matrix)
+setProjection(matrix)
+enableState(flag)
+disableState(flag)
+draw(mesh, material)
+drawInstances(handle, count)
}
class RenderContextImpl {
+pushMatrix()
+popMatrix()
+setModelView(matrix)
+setProjection(matrix)
+enableState(flag)
+disableState(flag)
+draw(mesh, material)
+drawInstances(handle, count)
}
RenderContext <|.. RenderContextImpl : "实现"
```

图表来源
- [RenderContext.java:1-200](file://common/src/api/java/dev/engine_room/flywheel/api/backend/RenderContext.java#L1-L200)
- [RenderContextImpl.java:1-200](file://common/src/main/java/dev/engine_room/flywheel/impl/event/RenderContextImpl.java#L1-L200)

章节来源
- [RenderContext.java:1-200](file://common/src/api/java/dev/engine_room/flywheel/api/backend/RenderContext.java#L1-L200)
- [RenderContextImpl.java:1-200](file://common/src/main/java/dev/engine_room/flywheel/impl/event/RenderContextImpl.java#L1-L200)

### BackendConfig 配置详解
- 职责：后端配置类，控制渲染后端的行为和性能参数。
- **新增功能**：UploadTiming 枚举用于控制纹理上传时机，包含两种模式：
  - AFTER_OPAQUE（默认）：在不透明渲染完成后进行纹理上传，适合大多数场景
  - FRAME_START：在帧开始时进行纹理上传，适合需要预加载纹理的场景
- 设计要点：
  - 纹理上传优化：通过合理的上传时机选择提升渲染性能
  - 内存管理：避免频繁的纹理上传导致的内存抖动
  - 兼容性：确保不同后端对纹理上传的支持

```mermaid
classDiagram
class BackendConfig {
+uploadTiming : UploadTiming
+debugMode : boolean
+qualityLevel : int
+memoryLimit : long
}
class UploadTiming {
<<enumeration>>
+AFTER_OPAQUE
+FRAME_START
}
BackendConfig --> UploadTiming : "使用"
```

图表来源
- [BackendConfig.java:1-200](file://common/src/backend/java/dev/engine_room/flywheel/backend/BackendConfig.java#L1-L200)

章节来源
- [BackendConfig.java:1-200](file://common/src/backend/java/dev/engine_room/flywheel/backend/BackendConfig.java#L1-L200)

### 完整初始化与渲染流程（示例）
以下序列图展示从应用启动到执行一次渲染调用的标准流程，涵盖后端选择、引擎创建、上下文获取与绘制。

```mermaid
sequenceDiagram
participant App as "应用"
participant Fly as "Flywheel"
participant Link as "FlwApiLink"
participant BM as "BackendManager"
participant BE as "Backend"
participant EN as "Engine"
participant RC as "RenderContext"
App->>Fly : 初始化
Fly->>Link : 获取 API 链接
Link-->>App : 返回 FlwApiLink
App->>BM : 通过 FlwApiLink 获取 BackendManager
BM->>BE : selectAndInit(BackendConfig)
BM->>EN : getEngine()
App->>RC : 获取渲染上下文
RC->>RC : pushMatrix()/setModelView()/setProjection()
RC->>RC : enableState()/disableState()
RC->>RC : draw()/drawInstances()
RC-->>App : 完成一次渲染
```

图表来源
- [Flywheel.java:1-200](file://common/src/api/java/dev/engine_room/flywheel/api/Flywheel.java#L1-L200)
- [FlwApiLink.java:1-200](file://common/src/api/java/dev/engine_room/flywheel/api/internal/FlwApiLink.java#L1-L200)
- [BackendManager.java:1-200](file://common/src/api/java/dev/engine_room/flywheel/api/backend/BackendManager.java#L1-L200)
- [Backend.java:1-200](file://common/src/api/java/dev/engine_room/flywheel/api/backend/Backend.java#L1-L200)
- [Engine.java:1-200](file://common/src/api/java/dev/engine_room/flywheel/api/backend/Engine.java#L1-L200)
- [RenderContext.java:1-200](file://common/src/api/java/dev/engine_room/flywheel/api/backend/RenderContext.java#L1-L200)

章节来源
- [BackendConfig.java:1-200](file://common/src/backend/java/dev/engine_room/flywheel/backend/BackendConfig.java#L1-L200)
- [Backends.java:1-200](file://common/src/backend/java/dev/engine_room/flywheel/backend/Backends.java#L1-L200)
- [FlwBackendXplat.java:1-200](file://common/src/backend/java/dev/engine_room/flywheel/backend/FlwBackendXplat.java#L1-L200)

## 依赖关系分析
- BackendManager 依赖 Backend 与 Engine：负责选择与生命周期管理。
- Engine 依赖后端能力与配置：根据 BackendConfig 调整行为。
- RenderContext 依赖 Engine 提供的资源与管线：在帧内提交绘制。
- FlwApiLink 与 DependencyInjection 作为入口与依赖注入桥梁，连接应用与后端管理器。

```mermaid
graph TB
BM["BackendManager"] --> BE["Backend"]
BM --> EN["Engine"]
EN --> CFG["BackendConfig"]
RC["RenderContext"] --> EN
APP["应用"] --> LINK["FlwApiLink"]
LINK --> BM
DI["DependencyInjection"] --> LINK
```

图表来源
- [BackendManager.java:1-200](file://common/src/api/java/dev/engine_room/flywheel/api/backend/BackendManager.java#L1-L200)
- [Backend.java:1-200](file://common/src/api/java/dev/engine_room/flywheel/api/backend/Backend.java#L1-L200)
- [Engine.java:1-200](file://common/src/api/java/dev/engine_room/flywheel/api/backend/Engine.java#L1-L200)
- [BackendConfig.java:1-200](file://common/src/backend/java/dev/engine_room/flywheel/backend/BackendConfig.java#L1-L200)
- [RenderContext.java:1-200](file://common/src/api/java/dev/engine_room/flywheel/api/backend/RenderContext.java#L1-L200)
- [FlwApiLink.java:1-200](file://common/src/api/java/dev/engine_room/flywheel/api/internal/FlwApiLink.java#L1-L200)
- [DependencyInjection.java:1-200](file://common/src/api/java/dev/engine_room/flywheel/api/internal/DependencyInjection.java#L1-L200)

章节来源
- [BackendManager.java:1-200](file://common/src/api/java/dev/engine_room/flywheel/api/backend/BackendManager.java#L1-L200)
- [Backend.java:1-200](file://common/src/api/java/dev/engine_room/flywheel/api/backend/Backend.java#L1-L200)
- [Engine.java:1-200](file://common/src/api/java/dev/engine_room/flywheel/api/backend/Engine.java#L1-L200)
- [BackendConfig.java:1-200](file://common/src/backend/java/dev/engine_room/flywheel/backend/BackendConfig.java#L1-L200)
- [RenderContext.java:1-200](file://common/src/api/java/dev/engine_room/flywheel/api/backend/RenderContext.java#L1-L200)
- [FlwApiLink.java:1-200](file://common/src/api/java/dev/engine_room/flywheel/api/internal/FlwApiLink.java#L1-L200)
- [DependencyInjection.java:1-200](file://common/src/api/java/dev/engine_room/flywheel/api/internal/DependencyInjection.java#L1-L200)

## 性能考虑
- 后端选择：优先选择能力更强且稳定的后端（如 OpenGL 高级特性或 Vulkan），避免低端设备回退导致的性能下降。
- 资源复用：尽量复用缓冲区、纹理与程序对象，减少频繁创建/销毁带来的开销。
- 批处理与实例化：使用实例化绘制减少 CPU-GPU 同步，提高吞吐。
- 状态切换最小化：合并状态设置，减少启用/禁用状态的次数。
- 异步与并行：利用任务执行器（TaskExecutor）将非关键路径工作卸载到后台线程。
- **纹理上传优化**：合理使用 UploadTiming 配置，选择合适的纹理上传时机以避免渲染卡顿。

[本节为通用指导，不直接分析具体文件]

## 故障排查指南
- 后端初始化失败：检查设备能力是否满足要求，确认 BackendConfig 配置是否正确；查看后端日志与异常堆栈。
- 渲染上下文为空：确认是否在正确的渲染线程获取上下文；确保 Engine 已成功初始化。
- 绘制无输出：检查矩阵设置是否正确（模型/投影）、状态是否被意外关闭（深度测试/混合）、着色器是否成功编译与链接。
- 资源泄漏：确保在引擎销毁时调用 dispose()，并在后端 shutdown() 前释放所有资源。
- 多线程访问：避免跨线程访问 RenderContext；必要时使用锁或队列串行化绘制命令。
- **纹理上传问题**：如果纹理显示异常或延迟，检查 UploadTiming 配置是否适合当前场景需求。

章节来源
- [Backend.java:1-200](file://common/src/api/java/dev/engine_room/flywheel/api/backend/Backend.java#L1-L200)
- [Engine.java:1-200](file://common/src/api/java/dev/engine_room/flywheel/api/backend/Engine.java#L1-L200)
- [BackendManager.java:1-200](file://common/src/api/java/dev/engine_room/flywheel/api/backend/BackendManager.java#L1-L200)
- [RenderContext.java:1-200](file://common/src/api/java/dev/engine_room/flywheel/api/backend/RenderContext.java#L1-L200)

## 结论
通过 Backend、Engine、BackendManager 与 RenderContext 四个核心接口，Flywheel 提供了清晰的后端管理与渲染上下文机制。遵循本文档的流程与最佳实践，开发者可以稳定地初始化引擎、选择合适的后端、高效地执行渲染操作，并在遇到问题时快速定位与修复。新增的 UploadTiming 配置为纹理上传提供了更精细的控制选项，有助于进一步优化渲染性能。

[本节为总结性内容，不直接分析具体文件]

## 附录
- 后端类型与选择建议：
  - OpenGL 后端：兼容性好，适合大多数桌面与移动端设备；在高版本上可利用更丰富的特性。
  - Vulkan 后端：高性能与低开销，适合高端设备与复杂场景；需要更强的驱动支持与调试工具。
  - 选择依据：设备能力、目标平台、性能需求与稳定性评估。
- 配置项参考：
  - BackendConfig：控制后端行为（如调试开关、质量等级、内存限制等）。
  - UploadTiming：控制纹理上传时机（AFTER_OPAQUE 默认，FRAME_START 用于预加载场景）。
  - Backends：提供后端工厂与能力探测方法。
- 常用流程图（算法与状态机）：
  - 后端选择流程：探测能力 -> 匹配配置 -> 初始化 -> 验证 -> 就绪。
  - 渲染上下文状态机：空闲 -> 设置矩阵/状态 -> 绘制 -> 提交 -> 结束。
  - 纹理上传流程：根据 UploadTiming 配置选择上传时机 -> 执行纹理上传 -> 完成渲染。

章节来源
- [BackendConfig.java:1-200](file://common/src/backend/java/dev/engine_room/flywheel/backend/BackendConfig.java#L1-L200)
- [Backends.java:1-200](file://common/src/backend/java/dev/engine_room/flywheel/backend/Backends.java#L1-L200)
- [FlwBackendXplat.java:1-200](file://common/src/backend/java/dev/engine_room/flywheel/backend/FlwBackendXplat.java#L1-L200)