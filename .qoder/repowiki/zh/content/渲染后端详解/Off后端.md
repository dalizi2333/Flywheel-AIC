# Off后端

<cite>
**本文引用的文件**
- [Backend.java](file://common/src/api/java/dev/engine_room/flywheel/api/backend/Backend.java)
- [BackendManager.java](file://common/src/api/java/dev/engine_room/flywheel/api/backend/BackendManager.java)
- [SimpleBackend.java](file://common/src/lib/java/dev/engine_room/flywheel/lib/backend/SimpleBackend.java)
- [Backends.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/Backends.java)
- [BackendManagerImpl.java](file://common/src/main/java/dev/engine_room/flywheel/impl/BackendManagerImpl.java)
- [FlwConfig.java](file://common/src/main/java/dev/engine_room/flywheel/impl/FlwConfig.java)
- [BackendConfig.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/BackendConfig.java)
- [BackendArgument.java](file://common/src/main/java/dev/engine_room/flywheel/impl/BackendArgument.java)
</cite>

## 目录
1. [简介](#简介)
2. [项目结构](#项目结构)
3. [核心组件](#核心组件)
4. [架构总览](#架构总览)
5. [详细组件分析](#详细组件分析)
6. [依赖关系分析](#依赖关系分析)
7. [性能考量](#性能考量)
8. [故障排除指南](#故障排除指南)
9. [结论](#结论)
10. [附录](#附录)

## 简介
Off后端是Flywheel渲染后端的“禁用模式”实现。它不创建任何引擎实例，用于测试环境、兼容性问题时的回退机制，以及需要完全关闭Flywheel渲染管线时的兜底方案。通过统一的Backend抽象与优先级选择机制，系统可以在其他后端不可用时自动回退到Off后端，保证程序稳定运行。

## 项目结构
本仓库采用分层组织：API层定义后端抽象与管理接口；lib层提供通用构建器（SimpleBackend）；backend层注册具体后端（如instancing、indirect）；impl层负责运行时管理与配置读取。Off后端由impl层构造并注册为默认兜底后端。

```mermaid
graph TB
subgraph "API层"
A["Backend 接口"]
B["BackendManager 管理接口"]
end
subgraph "Lib层"
C["SimpleBackend 构建器"]
end
subgraph "Backend层"
D["Backends 注册高性能后端"]
end
subgraph "Impl层"
E["BackendManagerImpl 选择与切换"]
F["FlwConfig 配置入口"]
end
A --> C
C --> D
C --> E
B --> E
F --> E
D --> E
```

图表来源
- [Backend.java:1-32](file://common/src/api/java/dev/engine_room/flywheel/api/backend/Backend.java#L1-L32)
- [BackendManager.java:1-28](file://common/src/api/java/dev/engine_room/flywheel/api/backend/BackendManager.java#L1-L28)
- [SimpleBackend.java:1-79](file://common/src/lib/java/dev/engine_room/flywheel/lib/backend/SimpleBackend.java#L1-L79)
- [Backends.java:1-49](file://common/src/backend/java/dev/engine_room/flywheel/backend/Backends.java#L1-L49)
- [BackendManagerImpl.java:1-102](file://common/src/main/java/dev/engine_room/flywheel/impl/BackendManagerImpl.java#L1-L102)
- [FlwConfig.java:1-19](file://common/src/main/java/dev/engine_room/flywheel/impl/FlwConfig.java#L1-L19)

章节来源
- [Backend.java:1-32](file://common/src/api/java/dev/engine_room/flywheel/api/backend/Backend.java#L1-L32)
- [BackendManager.java:1-28](file://common/src/api/java/dev/engine_room/flywheel/api/backend/BackendManager.java#L1-L28)
- [SimpleBackend.java:1-79](file://common/src/lib/java/dev/engine_room/flywheel/lib/backend/SimpleBackend.java#L1-L79)
- [Backends.java:1-49](file://common/src/backend/java/dev/engine_room/flywheel/backend/Backends.java#L1-L49)
- [BackendManagerImpl.java:1-102](file://common/src/main/java/dev/engine_room/flywheel/impl/BackendManagerImpl.java#L1-L102)
- [FlwConfig.java:1-19](file://common/src/main/java/dev/engine_room/flywheel/impl/FlwConfig.java#L1-L19)

## 核心组件
- Backend接口：定义后端统一能力（创建引擎、优先级、支持性检查）。
- SimpleBackend：基于构建器的轻量后端实现，封装engineFactory、priority、isSupported。
- Backends：注册高性能后端（instancing、indirect），设置优先级与支持条件。
- BackendManagerImpl：维护当前后端、默认后端、选择与回退逻辑，并提供OFF_BACKEND常量。
- FlwConfig：暴露当前选择的Backend与后端配置。

章节来源
- [Backend.java:1-32](file://common/src/api/java/dev/engine_room/flywheel/api/backend/Backend.java#L1-L32)
- [SimpleBackend.java:1-79](file://common/src/lib/java/dev/engine_room/flywheel/lib/backend/SimpleBackend.java#L1-L79)
- [Backends.java:1-49](file://common/src/backend/java/dev/engine_room/flywheel/backend/Backends.java#L1-L49)
- [BackendManagerImpl.java:1-102](file://common/src/main/java/dev/engine_room/flywheel/impl/BackendManagerImpl.java#L1-L102)
- [FlwConfig.java:1-19](file://common/src/main/java/dev/engine_room/flywheel/impl/FlwConfig.java#L1-L19)

## 架构总览
Off后端作为兜底后端参与优先级排序与自动选择流程。当首选后端不可用或加载失败时，系统按优先级从高到低查找下一个可用后端；若均不可用，则回退至Off后端，确保应用继续运行。

```mermaid
sequenceDiagram
participant App as "应用"
participant Config as "FlwConfig"
participant Manager as "BackendManagerImpl"
participant Registry as "Backend.REGISTRY"
participant Off as "OFF_BACKEND"
App->>Config : 获取配置的Backend
Config-->>Manager : 返回首选Backend
Manager->>Registry : 获取所有已注册后端(含Off)
Manager->>Manager : 按优先级降序排序
Manager->>Manager : 尝试首选Backend.isSupported()
alt 首选可用
Manager-->>App : 使用首选Backend
else 首选不可用
Manager->>Manager : 遍历次优候选
alt 找到可用候选
Manager-->>App : 切换到候选Backend
else 无可用候选
Manager-->>App : 回退到Off后端
end
end
```

图表来源
- [BackendManagerImpl.java:33-75](file://common/src/main/java/dev/engine_room/flywheel/impl/BackendManagerImpl.java#L33-L75)
- [Backend.java:17-30](file://common/src/api/java/dev/engine_room/flywheel/api/backend/Backend.java#L17-L30)

## 详细组件分析

### Off后端（禁用模式）
- 作用：不提供实际渲染能力，createEngine直接抛出异常，表示无法创建引擎。
- 启用条件：当首选后端不可用且无其他可用后端时，自动回退；或在配置中显式指定off。
- 优先级：作为兜底后端，通常优先级最低，仅在必要时被选中。
- 使用场景：
  - 测试环境快速验证功能而不依赖GPU特性。
  - 兼容性问题（如着色器包冲突、驱动缺陷）时的临时回退。
  - 调试与问题定位时隔离渲染路径。

章节来源
- [BackendManagerImpl.java:12-18](file://common/src/main/java/dev/engine_room/flywheel/impl/BackendManagerImpl.java#L12-L18)
- [BackendManagerImpl.java:29-31](file://common/src/main/java/dev/engine_room/flywheel/impl/BackendManagerImpl.java#L29-L31)
- [BackendManagerImpl.java:64-75](file://common/src/main/java/dev/engine_room/flywheel/impl/BackendManagerImpl.java#L64-L75)
- [BackendArgument.java:23](file://common/src/main/java/dev/engine_room/flywheel/impl/BackendArgument.java#L23)

### SimpleBackend（基础实现与构建器）
- 设计模式：构建器模式，通过Builder链式配置engineFactory、priority、supported，最后register完成注册。
- 复杂度：O(1)的优先级查询与可用性检查；创建引擎委托给engineFactory。
- 依赖关系：依赖Backend接口与Identifier注册机制。

```mermaid
classDiagram
class Backend {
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
}
class Builder {
-engineFactory : Function~LevelAccessor, Engine~
-priority : IntSupplier
-isSupported : BooleanSupplier
+engineFactory(factory) Builder
+priority(priority) Builder
+supported(supported) Builder
+register(id) Backend
}
Backend <|.. SimpleBackend
SimpleBackend --> Builder : "使用"
```

图表来源
- [Backend.java:8-31](file://common/src/api/java/dev/engine_room/flywheel/api/backend/Backend.java#L8-L31)
- [SimpleBackend.java:15-78](file://common/src/lib/java/dev/engine_room/flywheel/lib/backend/SimpleBackend.java#L15-L78)

章节来源
- [SimpleBackend.java:15-78](file://common/src/lib/java/dev/engine_room/flywheel/lib/backend/SimpleBackend.java#L15-L78)

### 后端优先级与切换机制
- 优先级排序：按Backend.priority()降序排列，优先选择高优先级后端。
- 支持性检查：调用isSupported()判断是否可用（如驱动能力、着色器加载状态）。
- 回退策略：从首选开始向下遍历，找到第一个可用的后端；若无可用，则回退到Off后端。
- 资源重载与关卡重绘：在客户端资源重载与关卡渲染器重建时重新选择后端并重置可视化管理器。

```mermaid
flowchart TD
Start(["开始"]) --> GetPreferred["获取配置的Backend"]
GetPreferred --> CheckSupported{"首选Backend可用?"}
CheckSupported --> |是| UsePreferred["使用首选Backend"]
CheckSupported --> |否| SortBackends["按优先级降序排序所有Backend"]
SortBackends --> Iterate["从首选索引+1开始遍历候选"]
Iterate --> CandidateCheck{"候选Backend可用?"}
CandidateCheck --> |是| SwitchToCandidate["切换到候选Backend"]
CandidateCheck --> |否| NextCandidate{"还有候选?"}
NextCandidate --> |是| Iterate
NextCandidate --> |否| FallbackOff["回退到Off后端"]
UsePreferred --> End(["结束"])
SwitchToCandidate --> End
FallbackOff --> End
```

图表来源
- [BackendManagerImpl.java:33-75](file://common/src/main/java/dev/engine_room/flywheel/impl/BackendManagerImpl.java#L33-L75)
- [Backend.java:17-30](file://common/src/api/java/dev/engine_room/flywheel/api/backend/Backend.java#L17-L30)

章节来源
- [BackendManagerImpl.java:33-75](file://common/src/main/java/dev/engine_room/flywheel/impl/BackendManagerImpl.java#L33-L75)

### Off后端的配置方法与启用条件
- 配置入口：通过FlwConfig.backend()获取当前选择的Backend；可通过命令行参数或配置文件指定后端ID（如off、flywheel:off）。
- 启用条件：
  - 显式配置为off。
  - 首选后端不可用且无其他可用后端时自动回退。
- 自动选择逻辑：在资源重载与关卡重绘时触发chooseBackend()，根据优先级与支持性重新评估。

章节来源
- [FlwConfig.java:6-18](file://common/src/main/java/dev/engine_room/flywheel/impl/FlwConfig.java#L6-L18)
- [BackendManagerImpl.java:85-100](file://common/src/main/java/dev/engine_room/flywheel/impl/BackendManagerImpl.java#L85-L100)
- [BackendArgument.java:23](file://common/src/main/java/dev/engine_room/flywheel/impl/BackendArgument.java#L23)

### 与其他后端的优先级关系
- instancing后端：优先级较高，适用于GPU实例化渲染，需满足驱动支持与着色器加载条件。
- indirect后端：优先级动态计算（Intel驱动较低），适用于计算着色器剔除，同样需要驱动与着色器支持。
- off后端：兜底优先级，仅在无其他可用后端时被选择。

章节来源
- [Backends.java:19-41](file://common/src/backend/java/dev/engine_room/flywheel/backend/Backends.java#L19-L41)
- [BackendManagerImpl.java:33-51](file://common/src/main/java/dev/engine_room/flywheel/impl/BackendManagerImpl.java#L33-L51)

## 依赖关系分析
- Backend接口是所有后端的契约，SimpleBackend实现该接口。
- Backends注册高性能后端，依赖驱动兼容性检测与着色器加载状态。
- BackendManagerImpl依赖Backend.REGISTRY进行枚举与排序，依赖FlwConfig获取用户配置。
- Off后端通过SimpleBackend.builder()构造，并在BackendManagerImpl中作为常量存在。

```mermaid
graph LR
Backend["Backend接口"] --> SimpleBackend["SimpleBackend实现"]
SimpleBackend --> Backends["Backends注册"]
Backends --> BackendManagerImpl["BackendManagerImpl选择"]
BackendManagerImpl --> FlwConfig["FlwConfig配置"]
BackendManagerImpl --> OFF_BACKEND["OFF_BACKEND常量"]
```

图表来源
- [Backend.java:8-31](file://common/src/api/java/dev/engine_room/flywheel/api/backend/Backend.java#L8-L31)
- [SimpleBackend.java:15-78](file://common/src/lib/java/dev/engine_room/flywheel/lib/backend/SimpleBackend.java#L15-L78)
- [Backends.java:19-41](file://common/src/backend/java/dev/engine_room/flywheel/backend/Backends.java#L19-L41)
- [BackendManagerImpl.java:12-75](file://common/src/main/java/dev/engine_room/flywheel/impl/BackendManagerImpl.java#L12-L75)
- [FlwConfig.java:6-18](file://common/src/main/java/dev/engine_room/flywheel/impl/FlwConfig.java#L6-L18)

章节来源
- [Backend.java:8-31](file://common/src/api/java/dev/engine_room/flywheel/api/backend/Backend.java#L8-L31)
- [SimpleBackend.java:15-78](file://common/src/lib/java/dev/engine_room/flywheel/lib/backend/SimpleBackend.java#L15-L78)
- [Backends.java:19-41](file://common/src/backend/java/dev/engine_room/flywheel/backend/Backends.java#L19-L41)
- [BackendManagerImpl.java:12-75](file://common/src/main/java/dev/engine_room/flywheel/impl/BackendManagerImpl.java#L12-L75)
- [FlwConfig.java:6-18](file://common/src/main/java/dev/engine_room/flywheel/impl/FlwConfig.java#L6-L18)

## 性能考量
- Off后端不执行任何渲染操作，因此对CPU/GPU无负载，适合最小化开销的测试与调试。
- 在高优先级后端不可用时，系统会回退到Off后端，避免崩溃但失去渲染能力。
- 建议在生产环境中确保至少一个高性能后端可用，以保障用户体验。

## 故障排除指南
- 现象：启动后提示回退到off后端。
  - 原因：首选后端不支持或着色器加载失败。
  - 处理：检查驱动兼容性、着色器包冲突，或显式配置为off以确认问题范围。
- 现象：调用createEngine抛出异常。
  - 原因：当前后端为Off后端，禁止创建引擎。
  - 处理：切换到其他可用后端，或修复环境问题。
- 现象：资源重载后后端切换。
  - 原因：资源重载触发了chooseBackend()重新评估。
  - 处理：检查资源加载日志，确认后端选择是否符合预期。

章节来源
- [BackendManagerImpl.java:64-75](file://common/src/main/java/dev/engine_room/flywheel/impl/BackendManagerImpl.java#L64-L75)
- [BackendManagerImpl.java:85-100](file://common/src/main/java/dev/engine_room/flywheel/impl/BackendManagerImpl.java#L85-L100)
- [BackendArgument.java:23](file://common/src/main/java/dev/engine_room/flywheel/impl/BackendArgument.java#L23)

## 结论
Off后端作为Flywheel的禁用模式，提供了稳定的回退机制，确保在其他后端不可用时系统仍能正常运行。通过SimpleBackend的构建器模式与BackendManagerImpl的选择逻辑，用户可以灵活配置与切换后端，适应不同环境与需求。建议在开发阶段充分利用Off后端进行快速验证，在生产环境中确保高性能后端可用以获得最佳体验。

## 附录
- 配置示例：
  - 显式启用Off后端：在命令行参数或配置文件中指定后端ID为off或flywheel:off。
  - 查看当前后端：通过BackendManager.currentBackend()或FlwConfig.backend()获取。
- 常见问题：
  - 着色器包冲突导致高性能后端不可用：暂时禁用着色器包或切换到Off后端。
  - 驱动不支持所需特性：升级驱动或回退到Off后端。

章节来源
- [BackendManager.java:12-26](file://common/src/api/java/dev/engine_room/flywheel/api/backend/BackendManager.java#L12-L26)
- [BackendArgument.java:23](file://common/src/main/java/dev/engine_room/flywheel/impl/BackendArgument.java#L23)
- [FlwConfig.java:6-18](file://common/src/main/java/dev/engine_room/flywheel/impl/FlwConfig.java#L6-L18)