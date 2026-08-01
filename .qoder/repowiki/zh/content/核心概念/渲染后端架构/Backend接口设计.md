# Backend接口设计

<cite>
**本文引用的文件**
- [Backend.java](file://common/src/api/java/dev/engine_room/flywheel/api/backend/Backend.java)
- [BackendImplemented.java](file://common/src/api/java/dev/engine_room/flywheel/api/backend/BackendImplemented.java)
- [BackendManager.java](file://common/src/api/java/dev/engine_room/flywheel/api/backend/BackendManager.java)
- [Engine.java](file://common/src/api/java/dev/engine_room/flywheel/api/backend/Engine.java)
- [IdRegistry.java](file://common/src/api/java/dev/engine_room/flywheel/api/registry/IdRegistry.java)
- [SimpleBackend.java](file://common/src/lib/java/dev/engine_room/flywheel/lib/backend/SimpleBackend.java)
- [Backends.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/Backends.java)
- [BackendManagerImpl.java](file://common/src/main/java/dev/engine_room/flywheel/impl/BackendManagerImpl.java)
- [IdRegistryImpl.java](file://common/src/main/java/dev/engine_room/flywheel/impl/registry/IdRegistryImpl.java)
- [FlwApiLinkImpl.java](file://common/src/main/java/dev/engine_room/flywheel/impl/FlwApiLinkImpl.java)
- [FlwImpl.java](file://common/src/main/java/dev/engine_room/flywheel/impl/FlwImpl.java)
- [FlwBackend.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/FlwBackend.java)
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
10. [附录：自定义后端实现示例](#附录自定义后端实现示例)

## 简介
本技术文档聚焦于 Flywheel 的 Backend 接口设计，系统阐述其抽象层次、优先级选择机制、支持性检查与注册表管理。重点解释 createEngine 方法的作用与参数含义、priority 优先级机制的工作原理、isSupported 支持性检查的实现逻辑，以及 @BackendImplemented 注解的约束语义。同时说明 IdRegistry 注册表如何管理后端实例，并通过流程图与时序图展示后端选择与引擎创建的生命周期流程。最后提供实现自定义后端的步骤与最佳实践，包括初始化、生命周期管理与错误处理策略。

## 项目结构
Backend 相关代码分布在 API、lib、backend 与 impl 四个层次：
- API 层定义抽象接口与注解（Backend、Engine、BackendImplemented、IdRegistry）
- lib 层提供通用构建器（SimpleBackend）用于快速构造后端
- backend 层提供内置后端（Backends）与运行时配置入口（FlwBackend）
- impl 层实现管理器与注册表（BackendManagerImpl、IdRegistryImpl），并桥接 API 与实现（FlwApiLinkImpl）

```mermaid
graph TB
subgraph "API"
A_Backend["Backend 接口"]
A_Engine["Engine 接口"]
A_ImplAnno["@BackendImplemented 注解"]
A_Registry["IdRegistry 接口"]
A_Manager["BackendManager 门面"]
end
subgraph "Lib"
L_Simple["SimpleBackend 构建器"]
end
subgraph "Backend"
B_Builtins["Backends 内置后端"]
B_Config["FlwBackend 配置入口"]
end
subgraph "Impl"
I_Manager["BackendManagerImpl 管理器"]
I_RegImpl["IdRegistryImpl 注册表实现"]
I_ApiLink["FlwApiLinkImpl API 桥接"]
I_Init["FlwImpl 初始化"]
end
A_Backend --> A_Registry
A_Manager --> I_Manager
L_Simple --> A_Backend
B_Builtins --> L_Simple
I_Manager --> A_Backend
I_RegImpl --> A_Registry
I_ApiLink --> I_Manager
I_Init --> B_Config
```

图表来源
- [Backend.java:1-32](file://common/src/api/java/dev/engine_room/flywheel/api/backend/Backend.java#L1-L32)
- [Engine.java:1-112](file://common/src/api/java/dev/engine_room/flywheel/api/backend/Engine.java#L1-L112)
- [BackendImplemented.java:1-23](file://common/src/api/java/dev/engine_room/flywheel/api/backend/BackendImplemented.java#L1-L23)
- [IdRegistry.java:1-36](file://common/src/api/java/dev/engine_room/flywheel/api/registry/IdRegistry.java#L1-L36)
- [BackendManager.java:1-28](file://common/src/api/java/dev/engine_room/flywheel/api/backend/BackendManager.java#L1-L28)
- [SimpleBackend.java:1-79](file://common/src/lib/java/dev/engine_room/flywheel/lib/backend/SimpleBackend.java#L1-L79)
- [Backends.java:1-49](file://common/src/backend/java/dev/engine_room/flywheel/backend/Backends.java#L1-L49)
- [BackendManagerImpl.java:1-102](file://common/src/main/java/dev/engine_room/flywheel/impl/BackendManagerImpl.java#L1-L102)
- [IdRegistryImpl.java:1-121](file://common/src/main/java/dev/engine_room/flywheel/impl/registry/IdRegistryImpl.java#L1-L121)
- [FlwApiLinkImpl.java:1-41](file://common/src/main/java/dev/engine_room/flywheel/impl/FlwApiLinkImpl.java#L1-L41)
- [FlwImpl.java:1-28](file://common/src/main/java/dev/engine_room/flywheel/impl/FlwImpl.java#L1-L28)
- [FlwBackend.java:1-26](file://common/src/backend/java/dev/engine_room/flywheel/backend/FlwBackend.java#L1-L26)

章节来源
- [Backend.java:1-32](file://common/src/api/java/dev/engine_room/flywheel/api/backend/Backend.java#L1-L32)
- [BackendManager.java:1-28](file://common/src/api/java/dev/engine_room/flywheel/api/backend/BackendManager.java#L1-L28)
- [SimpleBackend.java:1-79](file://common/src/lib/java/dev/engine_room/flywheel/lib/backend/SimpleBackend.java#L1-L79)
- [Backends.java:1-49](file://common/src/backend/java/dev/engine_room/flywheel/backend/Backends.java#L1-L49)
- [BackendManagerImpl.java:1-102](file://common/src/main/java/dev/engine_room/flywheel/impl/BackendManagerImpl.java#L1-L102)
- [IdRegistryImpl.java:1-121](file://common/src/main/java/dev/engine_room/flywheel/impl/registry/IdRegistryImpl.java#L1-L121)
- [FlwApiLinkImpl.java:1-41](file://common/src/main/java/dev/engine_room/flywheel/impl/FlwApiLinkImpl.java#L1-L41)
- [FlwImpl.java:1-28](file://common/src/main/java/dev/engine_room/flywheel/impl/FlwImpl.java#L1-L28)
- [FlwBackend.java:1-26](file://common/src/backend/java/dev/engine_room/flywheel/backend/FlwBackend.java#L1-L26)

## 核心组件
- Backend 接口：定义后端抽象，包含 createEngine、priority、isSupported 三个关键方法，并提供全局注册表 REGISTRY。
- Engine 接口：定义渲染引擎能力，如帧计划、可视化上下文、渲染与资源释放等。
- BackendImplemented 注解：限制 API 类/接口/方法不得被外部扩展或覆盖，仅允许后端实现使用，避免类型转换异常风险。
- IdRegistry：统一注册表接口，支持按标识符注册、查询、冻结与遍历。
- SimpleBackend：基于构建器的轻量后端实现，封装 engineFactory、priority、isSupported 的注入与注册。
- Backends：内置后端集合（如 instancing、indirect），通过 SimpleBackend 构建并注册。
- BackendManager / BackendManagerImpl：当前后端选择与默认后端获取，含优先级排序与回退逻辑。
- FlwApiLinkImpl：API 到实现的桥接，负责创建 IdRegistry 与获取当前后端。
- FlwImpl / FlwBackend：应用初始化与后端配置入口。

章节来源
- [Backend.java:1-32](file://common/src/api/java/dev/engine_room/flywheel/api/backend/Backend.java#L1-L32)
- [Engine.java:1-112](file://common/src/api/java/dev/engine_room/flywheel/api/backend/Engine.java#L1-L112)
- [BackendImplemented.java:1-23](file://common/src/api/java/dev/engine_room/flywheel/api/backend/BackendImplemented.java#L1-L23)
- [IdRegistry.java:1-36](file://common/src/api/java/dev/engine_room/flywheel/api/registry/IdRegistry.java#L1-L36)
- [SimpleBackend.java:1-79](file://common/src/lib/java/dev/engine_room/flywheel/lib/backend/SimpleBackend.java#L1-L79)
- [Backends.java:1-49](file://common/src/backend/java/dev/engine_room/flywheel/backend/Backends.java#L1-L49)
- [BackendManager.java:1-28](file://common/src/api/java/dev/engine_room/flywheel/api/backend/BackendManager.java#L1-L28)
- [BackendManagerImpl.java:1-102](file://common/src/main/java/dev/engine_room/flywheel/impl/BackendManagerImpl.java#L1-L102)
- [FlwApiLinkImpl.java:1-41](file://common/src/main/java/dev/engine_room/flywheel/impl/FlwApiLinkImpl.java#L1-L41)
- [FlwImpl.java:1-28](file://common/src/main/java/dev/engine_room/flywheel/impl/FlwImpl.java#L1-L28)
- [FlwBackend.java:1-26](file://common/src/backend/java/dev/engine_room/flywheel/backend/FlwBackend.java#L1-L26)

## 架构总览
Backend 体系采用“接口 + 构建器 + 注册表 + 管理器”的分层设计：
- API 层暴露稳定契约（Backend、Engine、BackendImplemented、IdRegistry）
- Lib 层提供可复用的后端构造工具（SimpleBackend）
- Backend 层提供具体后端实现（Backends）
- Impl 层负责运行时选择、注册表管理与 API 桥接

```mermaid
classDiagram
class Backend {
+createEngine(level) Engine
+priority() int
+isSupported() boolean
+REGISTRY : IdRegistry~Backend~
}
class Engine {
+createVisualizationContext() VisualizationContext
+createFramePlan() Plan~RenderContext~
+render(context) void
+delete() void
}
class SimpleBackend {
-engineFactory : Function~LevelAccessor,Engine~
-priority : IntSupplier
-isSupported : BooleanSupplier
+builder() Builder
+register(id) Backend
}
class Backends {
+INSTANCING : Backend
+INDIRECT : Backend
}
class BackendManagerImpl {
+currentBackend() Backend
+defaultBackend() Backend
+isBackendOn() boolean
-backendsByPriority() Backend[]
-chooseBackend() void
}
class IdRegistry {
+register(id, object) void
+getOrThrow(id) T
+getAllIds() Set~Identifier~
+getAll() Collection~T~
+isFrozen() boolean
}
class IdRegistryImpl {
-map : Map~Identifier,T~
-reverseMap : Map~T,Identifier~
+freezeAll() void
}
class FlwApiLinkImpl {
+createIdRegistry() IdRegistry
+getCurrentBackend() Backend
}
Backend <|.. SimpleBackend
Backends --> SimpleBackend : "构建并注册"
BackendManagerImpl --> Backend : "选择与管理"
Backend --> IdRegistry : "使用注册表"
IdRegistry <|.. IdRegistryImpl
FlwApiLinkImpl --> BackendManagerImpl : "桥接"
```

图表来源
- [Backend.java:1-32](file://common/src/api/java/dev/engine_room/flywheel/api/backend/Backend.java#L1-L32)
- [Engine.java:1-112](file://common/src/api/java/dev/engine_room/flywheel/api/backend/Engine.java#L1-L112)
- [SimpleBackend.java:1-79](file://common/src/lib/java/dev/engine_room/flywheel/lib/backend/SimpleBackend.java#L1-L79)
- [Backends.java:1-49](file://common/src/backend/java/dev/engine_room/flywheel/backend/Backends.java#L1-L49)
- [BackendManagerImpl.java:1-102](file://common/src/main/java/dev/engine_room/flywheel/impl/BackendManagerImpl.java#L1-L102)
- [IdRegistry.java:1-36](file://common/src/api/java/dev/engine_room/flywheel/api/registry/IdRegistry.java#L1-L36)
- [IdRegistryImpl.java:1-121](file://common/src/main/java/dev/engine_room/flywheel/impl/registry/IdRegistryImpl.java#L1-L121)
- [FlwApiLinkImpl.java:1-41](file://common/src/main/java/dev/engine_room/flywheel/impl/FlwApiLinkImpl.java#L1-L41)

## 详细组件分析

### Backend 接口与优先级机制
- createEngine(LevelAccessor level)：根据传入的关卡访问器创建新的引擎实例。该方法是后端的核心能力入口，返回的 Engine 负责后续渲染与资源管理。
- priority()：返回后端优先级。首次启动时选择最高优先级的后端作为默认；若首选后端不可用，则按优先级从高到低依次选择下一个支持的后端。
- isSupported()：检查当前环境是否支持该后端（例如驱动能力、着色器加载状态、外部依赖）。

优先级选择流程（由 BackendManagerImpl 实现）：
- 收集所有已注册后端并按 priority 降序排序
- 若配置的首选后端支持，则直接选用
- 否则从首选索引之后开始扫描，选择第一个支持的后端
- 若无任何可用后端，回退到 OFF_BACKEND

```mermaid
flowchart TD
Start(["开始"]) --> Collect["收集已注册后端<br/>按 priority 降序排序"]
Collect --> CheckPreferred{"首选后端是否支持？"}
CheckPreferred --> |是| UsePreferred["选择首选后端"]
CheckPreferred --> |否| ScanFromNext["从首选索引+1开始扫描"]
ScanFromNext --> Found{"找到支持的后端？"}
Found --> |是| UseCandidate["选择候选后端"]
Found --> |否| Fallback["回退到 OFF_BACKEND"]
UsePreferred --> End(["结束"])
UseCandidate --> End
Fallback --> End
```

图表来源
- [BackendManagerImpl.java:34-75](file://common/src/main/java/dev/engine_room/flywheel/impl/BackendManagerImpl.java#L34-L75)
- [Backend.java:14-30](file://common/src/api/java/dev/engine_room/flywheel/api/backend/Backend.java#L14-L30)

章节来源
- [Backend.java:14-30](file://common/src/api/java/dev/engine_room/flywheel/api/backend/Backend.java#L14-L30)
- [BackendManagerImpl.java:34-75](file://common/src/main/java/dev/engine_room/flywheel/impl/BackendManagerImpl.java#L34-L75)

### isSupported 支持性检查
- 支持性检查通常依赖底层驱动能力、着色器程序加载状态与外部依赖（如着色器包是否启用）。
- 在 Backends 中，INSTANCING 与 INDIRECT 分别通过 GlCompat 与着色器程序加载状态进行判断。
- SimpleBackend 将 isSupported 以函数式接口注入，便于灵活组合条件。

```mermaid
sequenceDiagram
participant Client as "调用方"
participant Manager as "BackendManagerImpl"
participant Registry as "Backend.REGISTRY"
participant Backend as "Backend(各实现)"
participant GL as "GlCompat/着色器检测"
Client->>Manager : defaultBackend()
Manager->>Registry : getAll()
Registry-->>Manager : 所有后端列表
loop 按优先级排序
Manager->>Backend : priority()
Backend-->>Manager : 优先级值
end
Manager->>Backend : isSupported()
Backend->>GL : 检查驱动/着色器
GL-->>Backend : 支持结果
Backend-->>Manager : 支持布尔
Manager-->>Client : 选定的后端
```

图表来源
- [BackendManagerImpl.java:42-75](file://common/src/main/java/dev/engine_room/flywheel/impl/BackendManagerImpl.java#L42-L75)
- [Backends.java:19-41](file://common/src/backend/java/dev/engine_room/flywheel/backend/Backends.java#L19-L41)
- [SimpleBackend.java:40-43](file://common/src/lib/java/dev/engine_room/flywheel/lib/backend/SimpleBackend.java#L40-L43)

章节来源
- [Backends.java:19-41](file://common/src/backend/java/dev/engine_room/flywheel/backend/Backends.java#L19-L41)
- [SimpleBackend.java:40-43](file://common/src/lib/java/dev/engine_room/flywheel/lib/backend/SimpleBackend.java#L40-L43)

### @BackendImplemented 注解的作用与使用
- 标注 API 类、接口或方法，表示这些元素不应被外部扩展或覆盖，仅允许后端实现使用。
- 防止客户端随意实现 API 导致内部类型转换失败（ClassCastException）。
- Backend 与 Engine 均使用该注解，确保只有受控的后端实现能参与运行期交互。

章节来源
- [BackendImplemented.java:1-23](file://common/src/api/java/dev/engine_room/flywheel/api/backend/BackendImplemented.java#L1-L23)
- [Backend.java:7-8](file://common/src/api/java/dev/engine_room/flywheel/api/backend/Backend.java#L7-L8)
- [Engine.java:18-19](file://common/src/api/java/dev/engine_room/flywheel/api/backend/Engine.java#L18-L19)

### IdRegistry 注册表机制
- Backend.REGISTRY 由 FlwApiLink.createIdRegistry() 创建，实际类型为 IdRegistryImpl。
- 注册表支持按 Identifier 注册对象、反向查找 ID、冻结后禁止再修改、遍历所有条目。
- 冻结时机：在应用初始化阶段通过 FlwImpl.freezeRegistries() 统一冻结，保证运行期稳定性。

```mermaid
classDiagram
class IdRegistry {
<<interface>>
+register(id, object) void
+registerAndGet(id, object) S
+get(id) T
+getId(object) Identifier
+getOrThrow(id) T
+getIdOrThrow(object) Identifier
+getAllIds() Set~Identifier~
+getAll() Collection~T~
+isFrozen() boolean
}
class IdRegistryImpl {
-map : Map~Identifier,T~
-reverseMap : Map~T,Identifier~
-frozen : boolean
+freezeAll() void
}
class FlwApiLinkImpl {
+createIdRegistry() IdRegistry
}
IdRegistry <|.. IdRegistryImpl
FlwApiLinkImpl --> IdRegistry : "创建实例"
```

图表来源
- [IdRegistry.java:1-36](file://common/src/api/java/dev/engine_room/flywheel/api/registry/IdRegistry.java#L1-L36)
- [IdRegistryImpl.java:25-121](file://common/src/main/java/dev/engine_room/flywheel/impl/registry/IdRegistryImpl.java#L25-L121)
- [FlwApiLinkImpl.java:23-26](file://common/src/main/java/dev/engine_room/flywheel/impl/FlwApiLinkImpl.java#L23-L26)
- [FlwImpl.java:25-27](file://common/src/main/java/dev/engine_room/flywheel/impl/FlwImpl.java#L25-L27)

章节来源
- [IdRegistry.java:1-36](file://common/src/api/java/dev/engine_room/flywheel/api/registry/IdRegistry.java#L1-L36)
- [IdRegistryImpl.java:25-121](file://common/src/main/java/dev/engine_room/flywheel/impl/registry/IdRegistryImpl.java#L25-L121)
- [FlwApiLinkImpl.java:23-26](file://common/src/main/java/dev/engine_room/flywheel/impl/FlwApiLinkImpl.java#L23-L26)
- [FlwImpl.java:25-27](file://common/src/main/java/dev/engine_room/flywheel/impl/FlwImpl.java#L25-L27)

### 后端选择与引擎创建时序
- 初始化阶段：FlwImpl.init() 调用 FlwBackend.init() 完成后端配置与内置后端注册。
- 选择阶段：BackendManagerImpl.chooseBackend() 依据配置与优先级选择当前后端。
- 创建阶段：调用 Backend.createEngine(level) 生成 Engine 实例，供渲染管线使用。

```mermaid
sequenceDiagram
participant App as "应用初始化"
participant FlwImpl as "FlwImpl"
participant FlwBackend as "FlwBackend"
participant Backends as "Backends"
participant Manager as "BackendManagerImpl"
participant Backend as "Backend(选定)"
participant Engine as "Engine"
App->>FlwImpl : init()
FlwImpl->>FlwBackend : init(config)
FlwBackend->>Backends : init()
App->>Manager : chooseBackend()
Manager-->>App : 选定 Backend
App->>Backend : createEngine(level)
Backend-->>App : 返回 Engine
App->>Engine : 使用渲染能力
```

图表来源
- [FlwImpl.java:17-23](file://common/src/main/java/dev/engine_room/flywheel/impl/FlwImpl.java#L17-L23)
- [FlwBackend.java:21-24](file://common/src/backend/java/dev/engine_room/flywheel/backend/FlwBackend.java#L21-L24)
- [Backends.java:46-48](file://common/src/backend/java/dev/engine_room/flywheel/backend/Backends.java#L46-L48)
- [BackendManagerImpl.java:53-75](file://common/src/main/java/dev/engine_room/flywheel/impl/BackendManagerImpl.java#L53-L75)
- [Backend.java:14](file://common/src/api/java/dev/engine_room/flywheel/api/backend/Backend.java#L14)

章节来源
- [FlwImpl.java:17-23](file://common/src/main/java/dev/engine_room/flywheel/impl/FlwImpl.java#L17-L23)
- [FlwBackend.java:21-24](file://common/src/backend/java/dev/engine_room/flywheel/backend/FlwBackend.java#L21-L24)
- [Backends.java:46-48](file://common/src/backend/java/dev/engine_room/flywheel/backend/Backends.java#L46-L48)
- [BackendManagerImpl.java:53-75](file://common/src/main/java/dev/engine_room/flywheel/impl/BackendManagerImpl.java#L53-L75)
- [Backend.java:14](file://common/src/api/java/dev/engine_room/flywheel/api/backend/Backend.java#L14)

## 依赖关系分析
- Backend 依赖 IdRegistry 进行注册与发现
- SimpleBackend 依赖 Function/IntSupplier/BooleanSupplier 注入行为
- Backends 依赖 SimpleBackend 构建具体后端实例
- BackendManagerImpl 依赖 Backend.REGISTRY 获取所有后端并进行优先级排序
- FlwApiLinkImpl 依赖 BackendManagerImpl 提供当前后端
- FlwImpl 依赖 FlwBackend 完成初始化与配置注入

```mermaid
graph LR
Backend["Backend"] --> IdRegistry["IdRegistry"]
SimpleBackend["SimpleBackend"] --> Backend
Backends["Backends"] --> SimpleBackend
BackendManagerImpl["BackendManagerImpl"] --> Backend
FlwApiLinkImpl["FlwApiLinkImpl"] --> BackendManagerImpl
FlwImpl["FlwImpl"] --> FlwBackend["FlwBackend"]
```

图表来源
- [Backend.java:9](file://common/src/api/java/dev/engine_room/flywheel/api/backend/Backend.java#L9)
- [SimpleBackend.java:15-24](file://common/src/lib/java/dev/engine_room/flywheel/lib/backend/SimpleBackend.java#L15-L24)
- [Backends.java:19-41](file://common/src/backend/java/dev/engine_room/flywheel/backend/Backends.java#L19-L41)
- [BackendManagerImpl.java:34-75](file://common/src/main/java/dev/engine_room/flywheel/impl/BackendManagerImpl.java#L34-L75)
- [FlwApiLinkImpl.java:29-31](file://common/src/main/java/dev/engine_room/flywheel/impl/FlwApiLinkImpl.java#L29-L31)
- [FlwImpl.java:17-23](file://common/src/main/java/dev/engine_room/flywheel/impl/FlwImpl.java#L17-L23)
- [FlwBackend.java:21-24](file://common/src/backend/java/dev/engine_room/flywheel/backend/FlwBackend.java#L21-L24)

章节来源
- [Backend.java:9](file://common/src/api/java/dev/engine_room/flywheel/api/backend/Backend.java#L9)
- [SimpleBackend.java:15-24](file://common/src/lib/java/dev/engine_room/flywheel/lib/backend/SimpleBackend.java#L15-L24)
- [Backends.java:19-41](file://common/src/backend/java/dev/engine_room/flywheel/backend/Backends.java#L19-L41)
- [BackendManagerImpl.java:34-75](file://common/src/main/java/dev/engine_room/flywheel/impl/BackendManagerImpl.java#L34-L75)
- [FlwApiLinkImpl.java:29-31](file://common/src/main/java/dev/engine_room/flywheel/impl/FlwApiLinkImpl.java#L29-L31)
- [FlwImpl.java:17-23](file://common/src/main/java/dev/engine_room/flywheel/impl/FlwImpl.java#L17-L23)
- [FlwBackend.java:21-24](file://common/src/backend/java/dev/engine_room/flywheel/backend/FlwBackend.java#L21-L24)

## 性能考量
- 优先级排序仅在需要选择后端时执行，避免频繁计算开销。
- isSupported 检查应尽可能轻量，避免阻塞初始化流程。
- 注册表冻结后禁止修改，减少运行期锁竞争与并发问题。
- 引擎创建应尽量延迟至真正需要时，降低冷启动成本。

[本节为通用指导，不直接分析具体文件]

## 故障排查指南
- 无后端可用：当没有后端注册或全部不支持时，系统将回退到 OFF_BACKEND，并记录警告日志。
- 首选后端不可用：选择器会从首选索引之后扫描下一个支持的后端，并记录回退信息。
- 重复注册或覆盖：IdRegistryImpl 在冻结后或重复注册时会抛出非法状态或参数异常。
- 着色器或驱动不支持：Backends 的支持性检查会返回 false，导致对应后端不被选中。

章节来源
- [BackendManagerImpl.java:44-75](file://common/src/main/java/dev/engine_room/flywheel/impl/BackendManagerImpl.java#L44-L75)
- [IdRegistryImpl.java:40-51](file://common/src/main/java/dev/engine_room/flywheel/impl/registry/IdRegistryImpl.java#L40-L51)
- [Backends.java:19-41](file://common/src/backend/java/dev/engine_room/flywheel/backend/Backends.java#L19-L41)

## 结论
Backend 接口设计通过清晰的抽象、严格的注解约束与统一的注册表机制，实现了高内聚、低耦合的后端管理体系。优先级与回退策略确保了在不同硬件与驱动环境下仍能稳定运行。借助 SimpleBackend 构建器与 Backends 内置实现，开发者可以快速扩展自定义后端，并通过 IdRegistry 与 BackendManagerImpl 无缝集成到系统中。

[本节为总结，不直接分析具体文件]

## 附录：自定义后端实现示例
以下为实现自定义后端的步骤与要点（以概念性说明为主，不直接粘贴代码）：

- 定义后端实现
  - 使用 SimpleBackend.builder() 构建后端实例
  - 设置 engineFactory：接收 LevelAccessor 并返回 Engine 实例
  - 设置 priority：整数优先级，数值越大越优先
  - 设置 supported：布尔条件，反映环境与依赖支持情况
  - 调用 register(Identifier) 完成注册

- 初始化流程
  - 在应用启动阶段调用 FlwBackend.init(config) 完成配置与后端注册
  - 确保 Backends 的内置后端已注册，以便回退机制生效

- 生命周期管理
  - Engine.delete() 必须释放所有 GPU/CPU 资源
  - 资源重载或层级渲染器重建时，BackendManagerImpl.onEndClientResourceReload/onReloadLevelRenderer 会触发后端重选与可视化管理器重置

- 错误处理策略
  - isSupported 返回 false 时，后端不会被选中
  - 注册阶段应避免重复注册与覆盖，必要时捕获异常并记录日志
  - 引擎创建失败时应向上抛出明确异常，便于上层回退或降级

章节来源
- [SimpleBackend.java:45-77](file://common/src/lib/java/dev/engine_room/flywheel/lib/backend/SimpleBackend.java#L45-L77)
- [Backends.java:19-41](file://common/src/backend/java/dev/engine_room/flywheel/backend/Backends.java#L19-L41)
- [BackendManagerImpl.java:88-100](file://common/src/main/java/dev/engine_room/flywheel/impl/BackendManagerImpl.java#L88-L100)
- [FlwBackend.java:21-24](file://common/src/backend/java/dev/engine_room/flywheel/backend/FlwBackend.java#L21-L24)