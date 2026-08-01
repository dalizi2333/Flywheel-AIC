# 后端管理API

<cite>
**本文引用的文件**
- [BackendManager.java](file://common/src/api/java/dev/engine_room/flywheel/api/backend/BackendManager.java)
- [Backend.java](file://common/src/api/java/dev/engine_room/flywheel/api/backend/Backend.java)
- [Engine.java](file://common/src/api/java/dev/engine_room/flywheel/api/backend/Engine.java)
- [RenderContext.java](file://common/src/api/java/dev/engine_room/flywheel/api/backend/RenderContext.java)
- [BackendManagerImpl.java](file://common/src/main/java/dev/engine_room/flywheel/impl/BackendManagerImpl.java)
- [FlwApiLinkImpl.java](file://common/src/main/java/dev/engine_room/flywheel/impl/FlwApiLinkImpl.java)
- [FlwApiLink.java](file://common/src/api/java/dev/engine_room/flywheel/api/internal/FlwApiLink.java)
- [Backends.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/Backends.java)
- [SimpleBackend.java](file://common/src/lib/java/dev/engine_room/flywheel/lib/backend/SimpleBackend.java)
- [EngineImpl.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/EngineImpl.java)
- [RenderContextImpl.java](file://common/src/main/java/dev/engine_room/flywheel/impl/event/RenderContextImpl.java)
- [LevelRendererMixin.java](file://common/src/main/java/dev/engine_room/flywheel/impl/mixin/LevelRendererMixin.java)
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
本文件面向Flywheel的后端管理API，系统性说明BackendManager、Backend、Engine与RenderContext的设计与用法。重点包括：
- BackendManager的接口方法：获取当前后端、判断是否启用、获取“关闭”后端、获取默认后端。
- Backend接口的设计模式与实现要求：优先级、支持性检测、引擎工厂。
- Engine接口的渲染引擎功能：帧计划、渲染上下文、生命周期（创建、渲染、删除）。
- RenderContext提供的渲染环境信息访问：渲染器、层级、缓冲、矩阵与相机等。
- 不同后端类型（Instancing与Indirect）的特性、适用场景与选择建议。
- 完整的代码示例路径，展示如何获取与管理渲染后端、处理初始化错误、正确使用渲染上下文。

## 项目结构
本项目采用分层与模块化组织：
- API层：定义对外暴露的接口（BackendManager、Backend、Engine、RenderContext）。
- 实现层：提供具体后端注册、选择逻辑与引擎实现（BackendManagerImpl、Backends、EngineImpl、RenderContextImpl）。
- 桥接层：通过FlwApiLink将API与实现解耦，便于在不同平台或模组环境中注入实现。

```mermaid
graph TB
subgraph "API层"
A["BackendManager"]
B["Backend"]
C["Engine"]
D["RenderContext"]
end
subgraph "实现层"
E["BackendManagerImpl"]
F["Backends"]
G["EngineImpl"]
H["RenderContextImpl"]
end
subgraph "桥接层"
I["FlwApiLink"]
J["FlwApiLinkImpl"]
end
A --> I
I --> J
J --> E
E --> F
F --> G
E --> H
C --> D
```

图表来源
- [BackendManager.java:1-28](file://common/src/api/java/dev/engine_room/flywheel/api/backend/BackendManager.java#L1-L28)
- [Backend.java:1-32](file://common/src/api/java/dev/engine_room/flywheel/api/backend/Backend.java#L1-L32)
- [Engine.java:1-112](file://common/src/api/java/dev/engine_room/flywheel/api/backend/Engine.java#L1-L112)
- [RenderContext.java:1-27](file://common/src/api/java/dev/engine_room/flywheel/api/backend/RenderContext.java#L1-L27)
- [BackendManagerImpl.java:1-102](file://common/src/main/java/dev/engine_room/flywheel/impl/BackendManagerImpl.java#L1-L102)
- [Backends.java:1-49](file://common/src/backend/java/dev/engine_room/flywheel/backend/Backends.java#L1-L49)
- [EngineImpl.java:1-162](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/EngineImpl.java#L1-L162)
- [RenderContextImpl.java:1-22](file://common/src/main/java/dev/engine_room/flywheel/impl/event/RenderContextImpl.java#L1-L22)
- [FlwApiLink.java:1-49](file://common/src/api/java/dev/engine_room/flywheel/api/internal/FlwApiLink.java#L1-L49)
- [FlwApiLinkImpl.java:1-91](file://common/src/main/java/dev/engine_room/flywheel/impl/FlwApiLinkImpl.java#L1-L91)

章节来源
- [BackendManager.java:1-28](file://common/src/api/java/dev/engine_room/flywheel/api/backend/BackendManager.java#L1-L28)
- [Backend.java:1-32](file://common/src/api/java/dev/engine_room/flywheel/api/backend/Backend.java#L1-L32)
- [Engine.java:1-112](file://common/src/api/java/dev/engine_room/flywheel/api/backend/Engine.java#L1-L112)
- [RenderContext.java:1-27](file://common/src/api/java/dev/engine_room/flywheel/api/backend/RenderContext.java#L1-L27)
- [BackendManagerImpl.java:1-102](file://common/src/main/java/dev/engine_room/flywheel/impl/BackendManagerImpl.java#L1-L102)
- [Backends.java:1-49](file://common/src/backend/java/dev/engine_room/flywheel/backend/Backends.java#L1-L49)
- [EngineImpl.java:1-162](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/EngineImpl.java#L1-L162)
- [RenderContextImpl.java:1-22](file://common/src/main/java/dev/engine_room/flywheel/impl/event/RenderContextImpl.java#L1-L22)
- [FlwApiLink.java:1-49](file://common/src/api/java/dev/engine_room/flywheel/api/internal/FlwApiLink.java#L1-L49)
- [FlwApiLinkImpl.java:1-91](file://common/src/main/java/dev/engine_room/flywheel/impl/FlwApiLinkImpl.java#L1-L91)

## 核心组件
- BackendManager：静态工具类，提供获取当前后端、判断后端是否开启、获取“关闭”后端与默认后端的便捷方法。所有调用均通过FlwApiLink委托到具体实现。
- Backend：后端抽象接口，定义创建引擎、优先级与支持性检测能力；通过IdRegistry进行统一注册与识别。
- Engine：渲染引擎接口，负责帧计划创建、渲染原点维护、光照区块管理、主渲染入口、碎块叠加渲染以及资源释放。
- RenderContext：渲染上下文接口，提供渲染器、层级、缓冲、模型视图/投影/视图投影矩阵、相机与部分刻度的访问。

章节来源
- [BackendManager.java:1-28](file://common/src/api/java/dev/engine_room/flywheel/api/backend/BackendManager.java#L1-L28)
- [Backend.java:1-32](file://common/src/api/java/dev/engine_room/flywheel/api/backend/Backend.java#L1-L32)
- [Engine.java:1-112](file://common/src/api/java/dev/engine_room/flywheel/api/backend/Engine.java#L1-L112)
- [RenderContext.java:1-27](file://common/src/api/java/dev/engine_room/flywheel/api/backend/RenderContext.java#L1-L27)

## 架构总览
后端管理流程由API层与实现层协作完成：
- 用户通过BackendManager查询当前/默认/关闭后端状态。
- FlwApiLink作为桥接，将API调用路由到FlwApiLinkImpl。
- FlwApiLinkImpl再委托给BackendManagerImpl，后者根据配置与优先级选择实际后端。
- Backends模块注册具体后端（如Instancing与Indirect），并声明支持条件与优先级。
- EngineImpl实现渲染引擎，封装DrawManager与环境/光照存储，提供渲染生命周期控制。
- RenderContextImpl在渲染开始时由Minecraft渲染管线注入，为引擎提供必要的渲染环境。

```mermaid
sequenceDiagram
participant App as "应用代码"
participant BM as "BackendManager"
participant Link as "FlwApiLink"
participant Impl as "FlwApiLinkImpl"
participant Mgr as "BackendManagerImpl"
participant Reg as "Backends"
participant Eng as "EngineImpl"
App->>BM : currentBackend()
BM->>Link : getCurrentBackend()
Link->>Impl : getCurrentBackend()
Impl->>Mgr : currentBackend()
Mgr-->>Impl : 返回当前Backend
Impl-->>Link : 返回Backend
Link-->>App : 返回Backend
App->>BM : defaultBackend()
BM->>Link : getDefaultBackend()
Link->>Impl : getDefaultBackend()
Impl->>Mgr : defaultBackend()
Mgr->>Reg : 读取已注册后端与优先级
Mgr-->>Impl : 返回最高优先且支持的Backend
Impl-->>App : 返回Backend
App->>Eng : createFramePlan()/render(context)/delete()
Eng-->>App : 执行渲染与资源管理
```

图表来源
- [BackendManager.java:1-28](file://common/src/api/java/dev/engine_room/flywheel/api/backend/BackendManager.java#L1-L28)
- [FlwApiLink.java:1-49](file://common/src/api/java/dev/engine_room/flywheel/api/internal/FlwApiLink.java#L1-L49)
- [FlwApiLinkImpl.java:1-91](file://common/src/main/java/dev/engine_room/flywheel/impl/FlwApiLinkImpl.java#L1-L91)
- [BackendManagerImpl.java:1-102](file://common/src/main/java/dev/engine_room/flywheel/impl/BackendManagerImpl.java#L1-L102)
- [Backends.java:1-49](file://common/src/backend/java/dev/engine_room/flywheel/backend/Backends.java#L1-L49)
- [EngineImpl.java:1-162](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/EngineImpl.java#L1-L162)

## 详细组件分析

### BackendManager与后端选择/切换
- 方法概览
  - currentBackend：获取当前生效的后端。
  - isBackendOn：判断当前后端是否为“关闭”后端。
  - offBackend：获取“关闭”后端实例。
  - defaultBackend：根据配置与优先级计算默认后端。
- 选择策略
  - 首先尝试配置中指定的后端，若支持则直接选用。
  - 否则按优先级从高到低遍历已注册后端，选择第一个支持的后端。
  - 若无可用后端，回退到“关闭”后端并记录警告日志。
- 切换时机
  - 客户端资源重载完成后重新选择后端。
  - 关卡渲染器重载时重新选择后端。

```mermaid
flowchart TD
Start(["开始"]) --> CheckConfig["检查配置后端是否支持"]
CheckConfig --> |是| UseConfig["使用配置后端"]
CheckConfig --> |否| SortBackends["按优先级排序已注册后端"]
SortBackends --> Iterate["从配置后端索引+1开始遍历"]
Iterate --> Found{"找到支持的后端?"}
Found --> |是| Select["选择该后端"]
Found --> |否| Fallback["回退到关闭后端"]
Select --> LogWarn["记录降级日志"]
Fallback --> End(["结束"])
LogWarn --> End
```

图表来源
- [BackendManagerImpl.java:34-75](file://common/src/main/java/dev/engine_room/flywheel/impl/BackendManagerImpl.java#L34-L75)
- [BackendManagerImpl.java:85-101](file://common/src/main/java/dev/engine_room/flywheel/impl/BackendManagerImpl.java#L85-L101)

章节来源
- [BackendManager.java:1-28](file://common/src/api/java/dev/engine_room/flywheel/api/backend/BackendManager.java#L1-L28)
- [BackendManagerImpl.java:1-102](file://common/src/main/java/dev/engine_room/flywheel/impl/BackendManagerImpl.java#L1-L102)
- [FlwApiLinkImpl.java:29-46](file://common/src/main/java/dev/engine_room/flywheel/impl/FlwApiLinkImpl.java#L29-L46)

### Backend接口设计与实现要求
- 设计要点
  - 通过IdRegistry进行唯一标识与注册。
  - priority：决定默认选择顺序，越高越优先。
  - isSupported：运行时检测硬件/驱动/着色器加载情况。
  - createEngine：根据LevelAccessor创建引擎实例。
- 典型实现
  - SimpleBackend：以Builder模式构造，传入引擎工厂、优先级提供者与支持性检测。
  - Backends：注册两种主要后端（Instancing与Indirect），分别基于GPU实例化与间接绘制。

```mermaid
classDiagram
class Backend {
+REGISTRY : IdRegistry~Backend~
+createEngine(level) Engine
+priority() int
+isSupported() boolean
}
class SimpleBackend {
-engineFactory : Function~LevelAccessor, Engine~
-priority : IntSupplier
-isSupported : BooleanSupplier
+createEngine(level) Engine
+priority() int
+isSupported() boolean
+register(id) Backend
}
class Backends {
+INSTANCING : Backend
+INDIRECT : Backend
+init() void
}
Backend <|.. SimpleBackend
Backends --> Backend : "注册"
```

图表来源
- [Backend.java:1-32](file://common/src/api/java/dev/engine_room/flywheel/api/backend/Backend.java#L1-L32)
- [SimpleBackend.java:1-79](file://common/src/lib/java/dev/engine_room/flywheel/lib/backend/SimpleBackend.java#L1-L79)
- [Backends.java:1-49](file://common/src/backend/java/dev/engine_room/flywheel/backend/Backends.java#L1-L49)

章节来源
- [Backend.java:1-32](file://common/src/api/java/dev/engine_room/flywheel/api/backend/Backend.java#L1-L32)
- [SimpleBackend.java:1-79](file://common/src/lib/java/dev/engine_room/flywheel/lib/backend/SimpleBackend.java#L1-L79)
- [Backends.java:1-49](file://common/src/backend/java/dev/engine_room/flywheel/backend/Backends.java#L1-L49)

### Engine接口与渲染生命周期
- 关键能力
  - createVisualizationContext：创建可视化上下文，用于构建特定类型的可视化对象。
  - createFramePlan：创建帧计划，在关卡渲染开始前执行，在render之前完成。
  - renderOrigin/updateRenderOrigin：维护渲染原点，避免高坐标浮点精度问题。
  - lightSections/onLightUpdate：分配GPU光照所需区块集合与增量更新。
  - render/renderCrumbling：主渲染与碎块叠加渲染，均在渲染线程保证调用。
  - delete：释放所有关联资源。
- 实现细节
  - EngineImpl封装DrawManager与环境/光照存储，统一管理渲染流程与异常回退。
  - 渲染过程中捕获异常触发回退机制，确保稳定性。

```mermaid
classDiagram
class Engine {
+createVisualizationContext() VisualizationContext
+createFramePlan() Plan~RenderContext~
+renderOrigin() Vec3i
+updateRenderOrigin(camera) boolean
+lightSections(sections) void
+onLightUpdate(sectionPos, layer) void
+render(context) void
+renderCrumbling(context, crumblingBlocks) void
+delete() void
}
class EngineImpl {
-drawManager : DrawManager
-environmentStorage : EnvironmentStorage
-lightStorage : LightStorage
-renderOrigin : BlockPos
+createVisualizationContext() VisualizationContext
+createFramePlan() Plan~RenderContext~
+renderOrigin() Vec3i
+updateRenderOrigin(camera) boolean
+lightSections(sections) void
+onLightUpdate(sectionPos, layer) void
+render(context) void
+renderCrumbling(context, crumblingBlocks) void
+delete() void
}
Engine <|.. EngineImpl
```

图表来源
- [Engine.java:1-112](file://common/src/api/java/dev/engine_room/flywheel/api/backend/Engine.java#L1-L112)
- [EngineImpl.java:1-162](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/EngineImpl.java#L1-L162)

章节来源
- [Engine.java:1-112](file://common/src/api/java/dev/engine_room/flywheel/api/backend/Engine.java#L1-L112)
- [EngineImpl.java:1-162](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/EngineImpl.java#L1-L162)

### RenderContext渲染上下文
- 提供信息
  - renderer：渲染器实例。
  - level：客户端层级。
  - buffers：渲染缓冲。
  - modelView/projection/viewProjection：模型视图、投影与视图投影矩阵。
  - camera：相机。
  - partialTick：部分刻度时间。
- 创建与注入
  - RenderContextImpl在关卡渲染开始时由LevelRendererMixin注入，包含矩阵乘法生成viewProjection。

```mermaid
sequenceDiagram
participant MC as "Minecraft渲染管线"
participant Mixin as "LevelRendererMixin"
participant RC as "RenderContextImpl"
participant VM as "VisualizationManager"
MC->>Mixin : renderLevel(...)
Mixin->>RC : create(renderer, level, buffers, modelView, projection, camera, partialTick)
Mixin->>VM : onStartLevelRender(renderContext)
Note over MC,VM : 渲染上下文在整个渲染周期内有效
MC->>Mixin : renderLevel RETURN
Mixin->>Mixin : 清理渲染上下文
```

图表来源
- [RenderContextImpl.java:1-22](file://common/src/main/java/dev/engine_room/flywheel/impl/event/RenderContextImpl.java#L1-L22)
- [LevelRendererMixin.java:52-74](file://common/src/main/java/dev/engine_room/flywheel/impl/mixin/LevelRendererMixin.java#L52-L74)

章节来源
- [RenderContext.java:1-27](file://common/src/api/java/dev/engine_room/flywheel/api/backend/RenderContext.java#L1-L27)
- [RenderContextImpl.java:1-22](file://common/src/main/java/dev/engine_room/flywheel/impl/event/RenderContextImpl.java#L1-L22)
- [LevelRendererMixin.java:52-74](file://common/src/main/java/dev/engine_room/flywheel/impl/mixin/LevelRendererMixin.java#L52-L74)

## 依赖关系分析
- API与实现的解耦
  - BackendManager仅依赖FlwApiLink，不直接感知实现细节。
  - FlwApiLinkImpl集中实现API到具体类的映射。
- 后端注册与选择
  - Backends注册具体后端，声明支持条件与优先级。
  - BackendManagerImpl依据配置与优先级动态选择后端。
- 渲染流程依赖
  - EngineImpl依赖DrawManager与环境/光照存储，统一渲染生命周期。
  - RenderContextImpl由渲染管线注入，为Engine提供必要上下文。

```mermaid
graph TB
BM["BackendManager"] --> FL["FlwApiLink"]
FL --> FLI["FlwApiLinkImpl"]
FLI --> BMI["BackendManagerImpl"]
BMI --> REG["Backends"]
REG --> ENG["EngineImpl"]
ENG --> RC["RenderContextImpl"]
```

图表来源
- [BackendManager.java:1-28](file://common/src/api/java/dev/engine_room/flywheel/api/backend/BackendManager.java#L1-L28)
- [FlwApiLink.java:1-49](file://common/src/api/java/dev/engine_room/flywheel/api/internal/FlwApiLink.java#L1-L49)
- [FlwApiLinkImpl.java:1-91](file://common/src/main/java/dev/engine_room/flywheel/impl/FlwApiLinkImpl.java#L1-L91)
- [BackendManagerImpl.java:1-102](file://common/src/main/java/dev/engine_room/flywheel/impl/BackendManagerImpl.java#L1-L102)
- [Backends.java:1-49](file://common/src/backend/java/dev/engine_room/flywheel/backend/Backends.java#L1-L49)
- [EngineImpl.java:1-162](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/EngineImpl.java#L1-L162)
- [RenderContextImpl.java:1-22](file://common/src/main/java/dev/engine_room/flywheel/impl/event/RenderContextImpl.java#L1-L22)

章节来源
- [BackendManager.java:1-28](file://common/src/api/java/dev/engine_room/flywheel/api/backend/BackendManager.java#L1-L28)
- [FlwApiLink.java:1-49](file://common/src/api/java/dev/engine_room/flywheel/api/internal/FlwApiLink.java#L1-L49)
- [FlwApiLinkImpl.java:1-91](file://common/src/main/java/dev/engine_room/flywheel/impl/FlwApiLinkImpl.java#L1-L91)
- [BackendManagerImpl.java:1-102](file://common/src/main/java/dev/engine_room/flywheel/impl/BackendManagerImpl.java#L1-L102)
- [Backends.java:1-49](file://common/src/backend/java/dev/engine_room/flywheel/backend/Backends.java#L1-L49)
- [EngineImpl.java:1-162](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/EngineImpl.java#L1-L162)
- [RenderContextImpl.java:1-22](file://common/src/main/java/dev/engine_room/flywheel/impl/event/RenderContextImpl.java#L1-L22)

## 性能考量
- 后端选择
  - Instancing后端：利用GPU实例化批量渲染，适合大量重复几何体，通常具备较高吞吐。
  - Indirect后端：使用Compute着色器进行剔除与间接绘制，适合复杂场景与大规模实例，但Intel驱动存在已知性能与图形缺陷，优先级较低。
- 渲染原点
  - 通过updateRenderOrigin维持渲染原点在相机附近，减少高坐标浮点误差，提升数值稳定性。
- 资源管理
  - Engine.delete需确保释放DrawManager、环境存储与光照存储，避免内存泄漏。
- 异常回退
  - 渲染阶段捕获异常触发回退，保障系统稳定，但可能影响帧率，应关注异常来源。

[本节为通用指导，不直接分析具体文件]

## 故障排查指南
- 后端不可用
  - 现象：defaultBackend回退到关闭后端并记录警告日志。
  - 排查：检查后端支持性检测条件（驱动、着色器加载、ShaderPack占用）。
- 渲染异常
  - 现象：Engine.render/renderCrumbling抛出异常并触发回退。
  - 排查：查看日志中的异常堆栈，定位DrawManager或Uniforms更新问题。
- 渲染上下文为空
  - 现象：在渲染回调中无法获取RenderContext。
  - 排查：确认是否在正确的渲染钩子中获取上下文，并确保LevelRendererMixin正确注入。

章节来源
- [BackendManagerImpl.java:42-75](file://common/src/main/java/dev/engine_room/flywheel/impl/BackendManagerImpl.java#L42-L75)
- [EngineImpl.java:89-108](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/EngineImpl.java#L89-L108)
- [LevelRendererMixin.java:52-74](file://common/src/main/java/dev/engine_room/flywheel/impl/mixin/LevelRendererMixin.java#L52-L74)

## 结论
Flywheel的后端管理API通过清晰的接口与实现分离，提供了灵活的后端选择与渲染引擎管理能力。BackendManager简化了后端查询与切换，Backend与Engine定义了可扩展的渲染抽象，RenderContext为渲染过程提供稳定的环境信息。选择合适的后端（Instancing或Indirect）可显著提升渲染性能与稳定性。

[本节为总结，不直接分析具体文件]

## 附录：使用示例与最佳实践
- 获取当前后端与默认后端
  - 参考路径：[BackendManager.currentBackend:12-14](file://common/src/api/java/dev/engine_room/flywheel/api/backend/BackendManager.java#L12-L14)、[BackendManager.defaultBackend:24-26](file://common/src/api/java/dev/engine_room/flywheel/api/backend/BackendManager.java#L24-L26)
- 判断后端是否启用
  - 参考路径：[BackendManager.isBackendOn:16-18](file://common/src/api/java/dev/engine_room/flywheel/api/backend/BackendManager.java#L16-L18)
- 创建并使用渲染引擎
  - 参考路径：[Backend.createEngine:14-14](file://common/src/api/java/dev/engine_room/flywheel/api/backend/Backend.java#L14-L14)、[EngineImpl.render:89-98](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/EngineImpl.java#L89-L98)
- 处理后端初始化错误
  - 参考路径：[EngineImpl.render异常回退:94-97](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/EngineImpl.java#L94-L97)、[BackendManagerImpl降级日志:74-75](file://common/src/main/java/dev/engine_room/flywheel/impl/BackendManagerImpl.java#L74-L75)
- 正确使用渲染上下文
  - 参考路径：[RenderContextImpl.create:15-20](file://common/src/main/java/dev/engine_room/flywheel/impl/event/RenderContextImpl.java#L15-L20)、[LevelRendererMixin注入:57-69](file://common/src/main/java/dev/engine_room/flywheel/impl/mixin/LevelRendererMixin.java#L57-L69)
- 后端类型特性与选择建议
  - Instancing：适合大量重复几何体，优先级较高，需满足GPU实例化与着色器加载条件。
  - Indirect：适合复杂场景与大规模实例，Intel驱动优先级较低，需满足间接绘制与着色器加载条件。
  - 参考路径：[Backends.INSTANCING:19-23](file://common/src/backend/java/dev/engine_room/flywheel/backend/Backends.java#L19-L23)、[Backends.INDIRECT:28-41](file://common/src/backend/java/dev/engine_room/flywheel/backend/Backends.java#L28-L41)

章节来源
- [BackendManager.java:12-26](file://common/src/api/java/dev/engine_room/flywheel/api/backend/BackendManager.java#L12-L26)
- [Backend.java:14-14](file://common/src/api/java/dev/engine_room/flywheel/api/backend/Backend.java#L14-L14)
- [EngineImpl.java:89-98](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/EngineImpl.java#L89-L98)
- [BackendManagerImpl.java:74-75](file://common/src/main/java/dev/engine_room/flywheel/impl/BackendManagerImpl.java#L74-L75)
- [RenderContextImpl.java:15-20](file://common/src/main/java/dev/engine_room/flywheel/impl/event/RenderContextImpl.java#L15-L20)
- [LevelRendererMixin.java:57-69](file://common/src/main/java/dev/engine_room/flywheel/impl/mixin/LevelRendererMixin.java#L57-L69)
- [Backends.java:19-23](file://common/src/backend/java/dev/engine_room/flywheel/backend/Backends.java#L19-L23)
- [Backends.java:28-41](file://common/src/backend/java/dev/engine_room/flywheel/backend/Backends.java#L28-L41)