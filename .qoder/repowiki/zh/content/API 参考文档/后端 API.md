# 后端 API

<cite>
**本文引用的文件**   
- [Backend.java](file://common/src/api/java/dev/engine_room/flywheel/api/backend/Backend.java)
- [Engine.java](file://common/src/api/java/dev/engine_room/flywheel/api/backend/Engine.java)
- [RenderContext.java](file://common/src/api/java/dev/engine_room/flywheel/api/backend/RenderContext.java)
- [BackendManager.java](file://common/src/api/java/dev/engine_room/flywheel/api/backend/BackendManager.java)
- [BackendImplemented.java](file://common/src/api/java/dev/engine_room/flywheel/api/backend/BackendImplemented.java)
- [Backends.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/Backends.java)
- [BackendConfig.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/BackendConfig.java)
- [FlwBackend.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/FlwBackend.java)
- [EngineImpl.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/EngineImpl.java)
- [BackendManagerImpl.java](file://common/src/main/java/dev/engine_room/flywheel/impl/BackendManagerImpl.java)
- [RenderContextImpl.java](file://common/src/main/java/dev/engine_room/flywheel/impl/event/RenderContextImpl.java)
- [Flywheel.java](file://common/src/api/java/dev/engine_room/flywheel/api/Flywheel.java)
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
本参考文档面向 Flywheel 后端 API，系统性记录 Backend、Engine、RenderContext 与 BackendManager 的接口定义、实现要求与使用方式。内容涵盖：
- 渲染后端的抽象定义与优先级选择机制
- Engine 生命周期管理、帧计划创建、渲染上下文创建与配置选项
- RenderContext 的渲染状态与环境信息访问
- BackendManager 的注册与管理流程
- 错误处理策略与性能优化建议

## 项目结构
后端 API 位于 common 模块的 api 包中，具体实现位于 backend 与 main 子模块。关键路径如下：
- API 接口：common/src/api/java/dev/engine_room/flywheel/api/backend
- 后端实现与初始化：common/src/backend/java/dev/engine_room/flywheel/backend
- 运行时管理与事件：common/src/main/java/dev/engine_room/flywheel/impl

```mermaid
graph TB
subgraph "API"
A["Backend"]
B["Engine"]
C["RenderContext"]
D["BackendManager"]
end
subgraph "实现"
E["EngineImpl"]
F["BackendManagerImpl"]
G["Backends(INSTANCING, INDIRECT)"]
H["RenderContextImpl"]
end
A --> B
B --> C
D --> A
G --> A
E --> B
F --> D
H --> C
```

图表来源
- [Backend.java:1-32](file://common/src/api/java/dev/engine_room/flywheel/api/backend/Backend.java#L1-L32)
- [Engine.java:1-112](file://common/src/api/java/dev/engine_room/flywheel/api/backend/Engine.java#L1-L112)
- [RenderContext.java:1-27](file://common/src/api/java/dev/engine_room/flywheel/api/backend/RenderContext.java#L1-L27)
- [BackendManager.java:1-28](file://common/src/api/java/dev/engine_room/flywheel/api/backend/BackendManager.java#L1-L28)
- [Backends.java:1-49](file://common/src/backend/java/dev/engine_room/flywheel/backend/Backends.java#L1-L49)
- [EngineImpl.java:1-162](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/EngineImpl.java#L1-L162)
- [BackendManagerImpl.java:1-102](file://common/src/main/java/dev/engine_room/flywheel/impl/BackendManagerImpl.java#L1-L102)
- [RenderContextImpl.java:1-22](file://common/src/main/java/dev/engine_room/flywheel/impl/event/RenderContextImpl.java#L1-L22)

章节来源
- [Backend.java:1-32](file://common/src/api/java/dev/engine_room/flywheel/api/backend/Backend.java#L1-L32)
- [Engine.java:1-112](file://common/src/api/java/dev/engine_room/flywheel/api/backend/Engine.java#L1-L112)
- [RenderContext.java:1-27](file://common/src/api/java/dev/engine_room/flywheel/api/backend/RenderContext.java#L1-L27)
- [BackendManager.java:1-28](file://common/src/api/java/dev/engine_room/flywheel/api/backend/BackendManager.java#L1-L28)
- [Backends.java:1-49](file://common/src/backend/java/dev/engine_room/flywheel/backend/Backends.java#L1-L49)
- [EngineImpl.java:1-162](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/EngineImpl.java#L1-L162)
- [BackendManagerImpl.java:1-102](file://common/src/main/java/dev/engine_room/flywheel/impl/BackendManagerImpl.java#L1-L102)
- [RenderContextImpl.java:1-22](file://common/src/main/java/dev/engine_room/flywheel/impl/event/RenderContextImpl.java#L1-L22)

## 核心组件
本节概述 Backend、Engine、RenderContext、BackendManager 的职责与关键方法。

- Backend（后端）
  - 职责：提供引擎实例、声明优先级与可用性检查
  - 关键方法：createEngine(level)、priority()、isSupported()
  - 注册：通过 ID 注册表进行发现与选择

- Engine（引擎）
  - 职责：帧计划创建、渲染上下文创建、渲染与资源清理
  - 关键方法：createVisualizationContext()、createFramePlan()、render(context)、renderCrumbling(context, blocks)、delete()
  - 辅助：lightSections(sections)、onLightUpdate(sectionPos, layer)、updateRenderOrigin(camera)

- RenderContext（渲染上下文）
  - 职责：暴露当前渲染所需的渲染器、层级、缓冲、矩阵与相机信息
  - 关键属性：renderer()、level()、buffers()、modelView()、projection()、viewProjection()、camera()、partialTick()

- BackendManager（后端管理器）
  - 职责：获取当前后端、默认后端、关闭后端与开关状态
  - 关键方法：currentBackend()、defaultBackend()、offBackend()、isBackendOn()

章节来源
- [Backend.java:1-32](file://common/src/api/java/dev/engine_room/flywheel/api/backend/Backend.java#L1-L32)
- [Engine.java:1-112](file://common/src/api/java/dev/engine_room/flywheel/api/backend/Engine.java#L1-L112)
- [RenderContext.java:1-27](file://common/src/api/java/dev/engine_room/flywheel/api/backend/RenderContext.java#L1-L27)
- [BackendManager.java:1-28](file://common/src/api/java/dev/engine_room/flywheel/api/backend/BackendManager.java#L1-L28)

## 架构总览
下图展示了后端选择、引擎创建与渲染调用的整体流程。

```mermaid
sequenceDiagram
participant App as "应用"
participant BM as "BackendManager"
participant Impl as "BackendManagerImpl"
participant Reg as "Backend.REGISTRY"
participant BE as "Backend(具体实现)"
participant EN as "Engine(EngineImpl)"
participant DM as "DrawManager"
participant RC as "RenderContext"
App->>BM : currentBackend()
BM->>Impl : currentBackend()
Impl->>Reg : getAll()
Impl->>Impl : 按 priority 排序
Impl-->>BM : 返回当前后端
App->>BE : createEngine(level)
BE-->>App : 返回 EngineImpl
App->>EN : createFramePlan()
EN-->>App : Plan<RenderContext>
App->>EN : render(RC)
EN->>DM : render(lightStorage, environmentStorage)
EN-->>App : 完成渲染
```

图表来源
- [BackendManager.java:1-28](file://common/src/api/java/dev/engine_room/flywheel/api/backend/BackendManager.java#L1-L28)
- [BackendManagerImpl.java:1-102](file://common/src/main/java/dev/engine_room/flywheel/impl/BackendManagerImpl.java#L1-L102)
- [Backend.java:1-32](file://common/src/api/java/dev/engine_room/flywheel/api/backend/Backend.java#L1-L32)
- [EngineImpl.java:1-162](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/EngineImpl.java#L1-L162)

## 详细组件分析

### Backend 接口与实现要求
- 设计要点
  - 通过 REGISTRY 进行统一注册与发现
  - priority() 决定启动时默认后端的选择顺序
  - isSupported() 用于环境能力检测（如 GL 特性、着色器加载情况）
- 实现约束
  - 被 @BackendImplemented 注解标记的接口不得由外部扩展或实现
  - 仅允许后端内部实现类扩展或实现

```mermaid
classDiagram
class Backend {
+REGISTRY
+createEngine(level)
+priority() int
+isSupported() bool
}
class Backends {
+INSTANCING
+INDIRECT
+init()
}
class FlwBackend {
+config()
+init(config)
}
Backend <.. Backends : "注册实例"
FlwBackend --> Backends : "初始化"
```

图表来源
- [Backend.java:1-32](file://common/src/api/java/dev/engine_room/flywheel/api/backend/Backend.java#L1-L32)
- [Backends.java:1-49](file://common/src/backend/java/dev/engine_room/flywheel/backend/Backends.java#L1-L49)
- [FlwBackend.java:1-26](file://common/src/backend/java/dev/engine_room/flywheel/backend/FlwBackend.java#L1-L26)

章节来源
- [Backend.java:1-32](file://common/src/api/java/dev/engine_room/flywheel/api/backend/Backend.java#L1-L32)
- [BackendImplemented.java:1-23](file://common/src/api/java/dev/engine_room/flywheel/api/backend/BackendImplemented.java#L1-L23)
- [Backends.java:1-49](file://common/src/backend/java/dev/engine_room/flywheel/backend/Backends.java#L1-L49)
- [FlwBackend.java:1-26](file://common/src/backend/java/dev/engine_room/flywheel/backend/FlwBackend.java#L1-L26)

### Engine 接口与生命周期
- 生命周期阶段
  - 创建：Backend.createEngine(level)
  - 帧计划：Engine.createFramePlan() 在关卡渲染开始前执行
  - 渲染：Engine.render(context) 与 Engine.renderCrumbling(context, blocks)
  - 销毁：Engine.delete() 释放所有资源
- 渲染原点更新：Engine.updateRenderOrigin(camera) 防止高坐标精度问题
- 光照更新：Engine.lightSections(sections)、Engine.onLightUpdate(sectionPos, layer)

```mermaid
flowchart TD
Start(["Engine 生命周期"]) --> Create["Backend.createEngine(level)"]
Create --> FramePlan["Engine.createFramePlan()"]
FramePlan --> Render["Engine.render(context)"]
Render --> Crumbling["Engine.renderCrumbling(context, blocks)"]
Crumbling --> Delete["Engine.delete()"]
UpdateOrigin["Engine.updateRenderOrigin(camera)"] --> |必要时| Reset["通知 DrawManager 重置"]
LightUpdate["Engine.lightSections / onLightUpdate"] --> Render
```

图表来源
- [Engine.java:1-112](file://common/src/api/java/dev/engine_room/flywheel/api/backend/Engine.java#L1-L112)
- [EngineImpl.java:1-162](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/EngineImpl.java#L1-L162)

章节来源
- [Engine.java:1-112](file://common/src/api/java/dev/engine_room/flywheel/api/backend/Engine.java#L1-L112)
- [EngineImpl.java:1-162](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/EngineImpl.java#L1-L162)

### RenderContext 接口与使用
- 作用：为渲染阶段提供必要的渲染器、层级、缓冲、矩阵与相机信息
- 常用属性
  - renderer()：LevelRenderer
  - level()：ClientLevel
  - buffers()：RenderBuffers
  - modelView()、projection()、viewProjection()：JOML 矩阵
  - camera()：Camera
  - partialTick()：浮点时间步长

```mermaid
classDiagram
class RenderContext {
+renderer() LevelRenderer
+level() ClientLevel
+buffers() RenderBuffers
+modelView() Matrix4fc
+projection() Matrix4fc
+viewProjection() Matrix4fc
+camera() Camera
+partialTick() float
}
class RenderContextImpl {
+create(renderer, level, buffers, modelView, projection, camera, partialTick)
}
RenderContext <|.. RenderContextImpl
```

图表来源
- [RenderContext.java:1-27](file://common/src/api/java/dev/engine_room/flywheel/api/backend/RenderContext.java#L1-L27)
- [RenderContextImpl.java:1-22](file://common/src/main/java/dev/engine_room/flywheel/impl/event/RenderContextImpl.java#L1-L22)

章节来源
- [RenderContext.java:1-27](file://common/src/api/java/dev/engine_room/flywheel/api/backend/RenderContext.java#L1-L27)
- [RenderContextImpl.java:1-22](file://common/src/main/java/dev/engine_room/flywheel/impl/event/RenderContextImpl.java#L1-L22)

### BackendManager 注册与管理机制
- 功能
  - 获取当前后端、默认后端、关闭后端与开关状态
  - 根据配置与优先级自动选择可用后端
- 选择逻辑
  - 优先使用配置指定的后端
  - 若不可用，则按优先级从高到低选择下一个支持的后端
  - 若无任何后端可用，回退到“关闭”后端

```mermaid
sequenceDiagram
participant App as "应用"
participant BM as "BackendManager"
participant Impl as "BackendManagerImpl"
participant Reg as "Backend.REGISTRY"
participant Conf as "FlwConfig"
App->>BM : defaultBackend()
BM->>Impl : defaultBackend()
Impl->>Reg : getAll()
Impl->>Impl : 按 priority 降序排序
Impl-->>BM : 返回最高优先级后端
App->>BM : currentBackend()
BM->>Impl : currentBackend()
Impl->>Conf : 读取配置后端
alt 配置后端可用
Impl-->>BM : 返回配置后端
else 配置后端不可用
Impl->>Impl : 从配置后端索引+1开始查找
Impl-->>BM : 返回首个支持的后端
end
```

图表来源
- [BackendManager.java:1-28](file://common/src/api/java/dev/engine_room/flywheel/api/backend/BackendManager.java#L1-L28)
- [BackendManagerImpl.java:1-102](file://common/src/main/java/dev/engine_room/flywheel/impl/BackendManagerImpl.java#L1-L102)
- [Backend.java:1-32](file://common/src/api/java/dev/engine_room/flywheel/api/backend/Backend.java#L1-L32)

章节来源
- [BackendManager.java:1-28](file://common/src/api/java/dev/engine_room/flywheel/api/backend/BackendManager.java#L1-L28)
- [BackendManagerImpl.java:1-102](file://common/src/main/java/dev/engine_room/flywheel/impl/BackendManagerImpl.java#L1-L102)

### 内置后端与配置
- 内置后端
  - INSTANCING：基于 GPU 实例化渲染
  - INDIRECT：基于计算着色器剔除实例
- 配置项
  - BackendConfig.lightSmoothness()：控制光照平滑度
  - FlwBackend.init(config)：初始化后端并触发 Backends.init()

```mermaid
classDiagram
class Backends {
+INSTANCING
+INDIRECT
+init()
}
class BackendConfig {
+INSTANCE
+lightSmoothness()
}
class FlwBackend {
+config()
+init(config)
}
FlwBackend --> BackendConfig : "持有"
FlwBackend --> Backends : "初始化"
```

图表来源
- [Backends.java:1-49](file://common/src/backend/java/dev/engine_room/flywheel/backend/Backends.java#L1-L49)
- [BackendConfig.java:1-15](file://common/src/backend/java/dev/engine_room/flywheel/backend/BackendConfig.java#L1-L15)
- [FlwBackend.java:1-26](file://common/src/backend/java/dev/engine_room/flywheel/backend/FlwBackend.java#L1-L26)

章节来源
- [Backends.java:1-49](file://common/src/backend/java/dev/engine_room/flywheel/backend/Backends.java#L1-L49)
- [BackendConfig.java:1-15](file://common/src/backend/java/dev/engine_room/flywheel/backend/BackendConfig.java#L1-L15)
- [FlwBackend.java:1-26](file://common/src/backend/java/dev/engine_room/flywheel/backend/FlwBackend.java#L1-L26)

### 渲染调用序列（EngineImpl）
```mermaid
sequenceDiagram
participant App as "应用"
participant EN as "EngineImpl"
participant DM as "DrawManager"
participant LS as "LightStorage"
participant ES as "EnvironmentStorage"
participant RC as "RenderContext"
App->>EN : render(RC)
EN->>RC : 读取矩阵与相机
EN->>ES : flush()
EN->>DM : render(LS, ES)
EN-->>App : 完成
App->>EN : renderCrumbling(RC, blocks)
EN->>DM : renderCrumbling(blocks)
EN-->>App : 完成
```

图表来源
- [EngineImpl.java:1-162](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/EngineImpl.java#L1-L162)

章节来源
- [EngineImpl.java:1-162](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/EngineImpl.java#L1-L162)

## 依赖关系分析
- Backend 与 Backends：Backends 注册具体的 Backend 实例（INSTANCING、INDIRECT），并通过 FlwBackend.init() 完成初始化
- Engine 与 EngineImpl：EngineImpl 是 Engine 的具体实现，封装了 DrawManager、LightStorage、EnvironmentStorage
- BackendManager 与 BackendManagerImpl：对外暴露静态方法，内部通过 Backend.REGISTRY 与优先级选择算法确定当前后端
- RenderContext 与 RenderContextImpl：RenderContextImpl 提供矩阵计算与上下文构造

```mermaid
graph TB
A["Backend"] --> B["Backends(INSTANCING, INDIRECT)"]
C["Engine"] --> D["EngineImpl"]
E["BackendManager"] --> F["BackendManagerImpl"]
G["RenderContext"] --> H["RenderContextImpl"]
I["FlwBackend"] --> J["BackendConfig"]
I --> B
```

图表来源
- [Backend.java:1-32](file://common/src/api/java/dev/engine_room/flywheel/api/backend/Backend.java#L1-L32)
- [Backends.java:1-49](file://common/src/backend/java/dev/engine_room/flywheel/backend/Backends.java#L1-L49)
- [Engine.java:1-112](file://common/src/api/java/dev/engine_room/flywheel/api/backend/Engine.java#L1-L112)
- [EngineImpl.java:1-162](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/EngineImpl.java#L1-L162)
- [BackendManager.java:1-28](file://common/src/api/java/dev/engine_room/flywheel/api/backend/BackendManager.java#L1-L28)
- [BackendManagerImpl.java:1-102](file://common/src/main/java/dev/engine_room/flywheel/impl/BackendManagerImpl.java#L1-L102)
- [RenderContext.java:1-27](file://common/src/api/java/dev/engine_room/flywheel/api/backend/RenderContext.java#L1-L27)
- [RenderContextImpl.java:1-22](file://common/src/main/java/dev/engine_room/flywheel/impl/event/RenderContextImpl.java#L1-L22)
- [FlwBackend.java:1-26](file://common/src/backend/java/dev/engine_room/flywheel/backend/FlwBackend.java#L1-L26)
- [BackendConfig.java:1-15](file://common/src/backend/java/dev/engine_room/flywheel/backend/BackendConfig.java#L1-L15)

章节来源
- [Backend.java:1-32](file://common/src/api/java/dev/engine_room/flywheel/api/backend/Backend.java#L1-L32)
- [Backends.java:1-49](file://common/src/backend/java/dev/engine_room/flywheel/backend/Backends.java#L1-L49)
- [Engine.java:1-112](file://common/src/api/java/dev/engine_room/flywheel/api/backend/Engine.java#L1-L112)
- [EngineImpl.java:1-162](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/EngineImpl.java#L1-L162)
- [BackendManager.java:1-28](file://common/src/api/java/dev/engine_room/flywheel/api/backend/BackendManager.java#L1-L28)
- [BackendManagerImpl.java:1-102](file://common/src/main/java/dev/engine_room/flywheel/impl/BackendManagerImpl.java#L1-L102)
- [RenderContext.java:1-27](file://common/src/api/java/dev/engine_room/flywheel/api/backend/RenderContext.java#L1-L27)
- [RenderContextImpl.java:1-22](file://common/src/main/java/dev/engine_room/flywheel/impl/event/RenderContextImpl.java#L1-L22)
- [FlwBackend.java:1-26](file://common/src/backend/java/dev/engine_room/flywheel/backend/FlwBackend.java#L1-L26)
- [BackendConfig.java:1-15](file://common/src/backend/java/dev/engine_room/flywheel/backend/BackendConfig.java#L1-L15)

## 性能考虑
- 后端选择
  - INSTANCING 适合通用场景；INDIRECT 在支持间接渲染且非 Intel 驱动时具有更高优先级
- 渲染原点
  - updateRenderOrigin(camera) 避免高坐标精度问题，减少浮点误差
- 资源管理
  - delete() 必须释放 DrawManager、LightStorage、EnvironmentStorage 等资源
- 错误回退
  - 渲染异常触发 fallback，确保稳定性

[本节为通用指导，不直接分析具体文件]

## 故障排查指南
- 常见问题
  - 后端不可用：检查 isSupported() 条件（GL 特性、着色器加载、着色器包冲突）
  - 渲染异常：查看日志中的回退提示，确认是否触发了 fallback
  - 资源泄漏：确保在引擎销毁时调用 delete()
- 定位步骤
  - 使用 BackendManager.currentBackend() 确认当前后端
  - 检查 Backend.REGISTRY 中已注册的后端列表
  - 查看 FlwBackend.LOGGER 输出以定位错误

章节来源
- [BackendManagerImpl.java:1-102](file://common/src/main/java/dev/engine_room/flywheel/impl/BackendManagerImpl.java#L1-L102)
- [EngineImpl.java:1-162](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/EngineImpl.java#L1-L162)
- [FlwBackend.java:1-26](file://common/src/backend/java/dev/engine_room/flywheel/backend/FlwBackend.java#L1-L26)

## 结论
Flywheel 后端 API 通过清晰的接口分层与严格的实现约束，提供了可扩展、可回退、高性能的渲染后端体系。Backend 负责发现与选择，Engine 管理渲染生命周期，RenderContext 提供渲染所需的环境信息，BackendManager 统一管理后端状态。遵循本文档的方法签名、参数说明与使用示例，可实现稳定高效的渲染集成。

[本节为总结性内容，不直接分析具体文件]

## 附录
- 接口方法签名与返回值类型
  - Backend
    - createEngine(LevelAccessor level) → Engine
    - priority() → int
    - isSupported() → boolean
  - Engine
    - createVisualizationContext() → VisualizationContext
    - createFramePlan() → Plan<RenderContext>
    - renderOrigin() → Vec3i
    - updateRenderOrigin(Camera camera) → boolean
    - lightSections(LongSet sections) → void
    - onLightUpdate(SectionPos sectionPos, LightLayer layer) → void
    - render(RenderContext context) → void
    - renderCrumbling(RenderContext context, List<CrumblingBlock> crumblingBlocks) → void
    - delete() → void
  - RenderContext
    - renderer() → LevelRenderer
    - level() → ClientLevel
    - buffers() → RenderBuffers
    - modelView() → Matrix4fc
    - projection() → Matrix4fc
    - viewProjection() → Matrix4fc
    - camera() → Camera
    - partialTick() → float
  - BackendManager
    - currentBackend() → Backend
    - isBackendOn() → boolean
    - offBackend() → Backend
    - defaultBackend() → Backend

章节来源
- [Backend.java:1-32](file://common/src/api/java/dev/engine_room/flywheel/api/backend/Backend.java#L1-L32)
- [Engine.java:1-112](file://common/src/api/java/dev/engine_room/flywheel/api/backend/Engine.java#L1-L112)
- [RenderContext.java:1-27](file://common/src/api/java/dev/engine_room/flywheel/api/backend/RenderContext.java#L1-L27)
- [BackendManager.java:1-28](file://common/src/api/java/dev/engine_room/flywheel/api/backend/BackendManager.java#L1-L28)