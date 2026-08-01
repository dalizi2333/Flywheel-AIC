# API扩展点

<cite>
**本文档引用的文件**
- [Flywheel.java](file://common/src/api/java/dev/engine_room/flywheel/api/Flywheel.java)
- [InstancerProvider.java](file://common/src/api/java/dev/engine_room/flywheel/api/instance/InstancerProvider.java)
- [Instancer.java](file://common/src/api/java/dev/engine_room/flywheel/api/instance/Instancer.java)
- [InstanceType.java](file://common/src/api/java/dev/engine_room/flywheel/api/instance/InstanceType.java)
- [VisualizerRegistry.java](file://common/src/api/java/dev/engine_room/flywheel/api/visualization/VisualizerRegistry.java)
- [BlockEntityVisualizer.java](file://common/src/api/java/dev/engine_room/flywheel/api/visualization/BlockEntityVisualizer.java)
- [EntityVisualizer.java](file://common/src/api/java/dev/engine_room/flywheel/api/visualization/EntityVisualizer.java)
- [FlwApiLink.java](file://common/src/api/java/dev/engine_room/flywheel/api/internal/FlwApiLink.java)
- [Backend.java](file://common/src/api/java/dev/engine_room/flywheel/api/backend/Backend.java)
- [Material.java](file://common/src/api/java/dev/engine_room/flywheel/api/material/Material.java)
- [Mesh.java](file://common/src/api/java/dev/engine_room/flywheel/api/model/Mesh.java)
- [Layout.java](file://common/src/api/java/dev/engine_room/flywheel/api/layout/Layout.java)
- [DynamicVisual.java](file://common/src/api/java/dev/engine_room/flywheel/api/visual/DynamicVisual.java)
- [TickableVisual.java](file://common/src/api/java/dev/engine_room/flywheel/api/visual/TickableVisual.java)
- [Visual.java](file://common/src/api/java/dev/engine_room/flywheel/api/visual/Visual.java)
- [InstancerProviderImpl.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/InstancerProviderImpl.java)
- [VisualizerRegistryImpl.java](file://common/src/main/java/dev/engine_room/flywheel/impl/visualization/VisualizerRegistryImpl.java)
- [FlwApiLinkImpl.java](file://common/src/main/java/dev/engine_room/flywheel/impl/FlwApiLinkImpl.java)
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
本文件系统性梳理 Flywheel 的 API 扩展点，覆盖自定义数据类型注册、渲染管线钩子与渲染阶段扩展点。重点说明 InstancerProvider、VisualizerRegistry 等核心扩展接口，给出完整的扩展开发示例（自定义实例化器、可视化对象、着色器组件），并阐述版本兼容性管理、向后兼容策略与废弃 API 处理。文档同时涵盖扩展点的注册机制、生命周期管理与错误处理最佳实践，帮助开发者以最小成本构建高性能、可维护的扩展。

## 项目结构
Flywheel 将 API 与实现分离：API 层定义稳定接口，实现层提供具体后端与运行时行为。关键目录与职责如下：
- common/src/api: 对外暴露的稳定 API（实例化、可视化、材质、布局、后端抽象等）
- common/src/backend: 后端实现（编译、管线、GPU 资源、驱动封装等）
- common/src/main: 主模块实现（可视化注册、任务执行、混入点、平台适配等）
- docs: 文档与 GLSL API 参考

```mermaid
graph TB
subgraph "API层"
A["InstancerProvider"]
B["Instancer"]
C["InstanceType"]
D["VisualizerRegistry"]
E["BlockEntityVisualizer / EntityVisualizer"]
F["Material"]
G["Layout"]
H["Backend"]
I["Visual / DynamicVisual / TickableVisual"]
end
subgraph "实现层"
J["InstancerProviderImpl"]
K["VisualizerRegistryImpl"]
L["FlwApiLinkImpl"]
end
A --> J
D --> K
D --> L
H --> L
```

图表来源
- [InstancerProvider.java:1-49](file://common/src/api/java/dev/engine_room/flywheel/api/instance/InstancerProvider.java#L1-L49)
- [Instancer.java:1-58](file://common/src/api/java/dev/engine_room/flywheel/api/instance/Instancer.java#L1-L58)
- [InstanceType.java:1-63](file://common/src/api/java/dev/engine_room/flywheel/api/instance/InstanceType.java#L1-L63)
- [VisualizerRegistry.java:1-60](file://common/src/api/java/dev/engine_room/flywheel/api/visualization/VisualizerRegistry.java#L1-L60)
- [BlockEntityVisualizer.java:1-28](file://common/src/api/java/dev/engine_room/flywheel/api/visualization/BlockEntityVisualizer.java#L1-L28)
- [EntityVisualizer.java:1-28](file://common/src/api/java/dev/engine_room/flywheel/api/visualization/EntityVisualizer.java#L1-L28)
- [Material.java:1-103](file://common/src/api/java/dev/engine_room/flywheel/api/material/Material.java#L1-L103)
- [Layout.java:1-35](file://common/src/api/java/dev/engine_room/flywheel/api/layout/Layout.java#L1-L35)
- [Backend.java:1-32](file://common/src/api/java/dev/engine_room/flywheel/api/backend/Backend.java#L1-L32)
- [DynamicVisual.java:1-44](file://common/src/api/java/dev/engine_room/flywheel/api/visual/DynamicVisual.java#L1-L44)
- [TickableVisual.java:1-34](file://common/src/api/java/dev/engine_room/flywheel/api/visual/TickableVisual.java#L1-L34)
- [Visual.java:1-26](file://common/src/api/java/dev/engine_room/flywheel/api/visual/Visual.java#L1-L26)
- [InstancerProviderImpl.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/InstancerProviderImpl.java)
- [VisualizerRegistryImpl.java](file://common/src/main/java/dev/engine_room/flywheel/impl/visualization/VisualizerRegistryImpl.java)
- [FlwApiLinkImpl.java](file://common/src/main/java/dev/engine_room/flywheel/impl/FlwApiLinkImpl.java)

章节来源
- [InstancerProvider.java:1-49](file://common/src/api/java/dev/engine_room/flywheel/api/instance/InstancerProvider.java#L1-L49)
- [VisualizerRegistry.java:1-60](file://common/src/api/java/dev/engine_room/flywheel/api/visualization/VisualizerRegistry.java#L1-L60)
- [Backend.java:1-32](file://common/src/api/java/dev/engine_room/flywheel/api/backend/Backend.java#L1-L32)

## 核心组件
- InstancerProvider：按类型与模型获取 Instancer，支持渲染顺序偏置 bias；同一帧相同参数返回相同实例，跨帧不可缓存。
- Instancer：创建与管理实例句柄，支持批量创建与“窃取”实例以复用内存。
- InstanceType：描述自定义实例类型的元数据，包括原生布局 Layout、写入器 InstanceWriter、顶点/剔除着色器标识符。
- VisualizerRegistry：实体与方块实体的可视化器注册表，提供 get/set 方法通过 FlwApiLink 访问。
- BlockEntityVisualizer / EntityVisualizer：为特定类型生成 Visual，并可跳过原版渲染。
- Material：材质配置（着色器、雾、遮罩、深度测试、透明度、光照模式等）。
- Layout：实例数据的原生内存布局描述，包含元素列表、字节大小与对齐。
- Backend：后端抽象，负责创建 Engine、优先级与可用性检查。
- Visual / DynamicVisual / TickableVisual：可视化对象的生命周期与更新钩子，支持每帧与每刻的任务计划。

章节来源
- [InstancerProvider.java:1-49](file://common/src/api/java/dev/engine_room/flywheel/api/instance/InstancerProvider.java#L1-L49)
- [Instancer.java:1-58](file://common/src/api/java/dev/engine_room/flywheel/api/instance/Instancer.java#L1-L58)
- [InstanceType.java:1-63](file://common/src/api/java/dev/engine_room/flywheel/api/instance/InstanceType.java#L1-L63)
- [VisualizerRegistry.java:1-60](file://common/src/api/java/dev/engine_room/flywheel/api/visualization/VisualizerRegistry.java#L1-L60)
- [BlockEntityVisualizer.java:1-28](file://common/src/api/java/dev/engine_room/flywheel/api/visualization/BlockEntityVisualizer.java#L1-L28)
- [EntityVisualizer.java:1-28](file://common/src/api/java/dev/engine_room/flywheel/api/visualization/EntityVisualizer.java#L1-L28)
- [Material.java:1-103](file://common/src/api/java/dev/engine_room/flywheel/api/material/Material.java#L1-L103)
- [Layout.java:1-35](file://common/src/api/java/dev/engine_room/flywheel/api/layout/Layout.java#L1-L35)
- [Backend.java:1-32](file://common/src/api/java/dev/engine_room/flywheel/api/backend/Backend.java#L1-L32)
- [Visual.java:1-26](file://common/src/api/java/dev/engine_room/flywheel/api/visual/Visual.java#L1-L26)
- [DynamicVisual.java:1-44](file://common/src/api/java/dev/engine_room/flywheel/api/visual/DynamicVisual.java#L1-L44)
- [TickableVisual.java:1-34](file://common/src/api/java/dev/engine_room/flywheel/api/visual/TickableVisual.java#L1-L34)

## 架构总览
下图展示了扩展点的关键交互：应用通过 InstancerProvider 获取 Instancer，基于 InstanceType 定义的数据布局与着色器进行实例化；可视化器通过 VisualizerRegistry 注册到实体/方块实体类型，生成 Visual 并在每帧/每刻更新。

```mermaid
sequenceDiagram
participant App as "应用代码"
participant Provider as "InstancerProvider"
participant Impl as "InstancerProviderImpl"
participant Type as "InstanceType"
participant Inst as "Instancer"
participant Reg as "VisualizerRegistry"
participant Link as "FlwApiLink"
participant VReg as "VisualizerRegistryImpl"
App->>Provider : instancer(type, model, bias)
Provider->>Impl : 委托实现
Impl-->>App : 返回 Instancer
App->>Inst : createInstance()
Inst-->>App : 返回实例句柄
App->>Reg : setVisualizer(type, visualizer)
Reg->>Link : setVisualizer(...)
Link->>VReg : 注册可视化器
App->>Reg : getVisualizer(type)
Reg->>Link : getVisualizer(...)
Link-->>App : 返回可视化器
```

图表来源
- [InstancerProvider.java:1-49](file://common/src/api/java/dev/engine_room/flywheel/api/instance/InstancerProvider.java#L1-L49)
- [InstancerProviderImpl.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/InstancerProviderImpl.java)
- [Instancer.java:1-58](file://common/src/api/java/dev/engine_room/flywheel/api/instance/Instancer.java#L1-L58)
- [InstanceType.java:1-63](file://common/src/api/java/dev/engine_room/flywheel/api/instance/InstanceType.java#L1-L63)
- [VisualizerRegistry.java:1-60](file://common/src/api/java/dev/engine_room/flywheel/api/visualization/VisualizerRegistry.java#L1-L60)
- [FlwApiLink.java:1-49](file://common/src/api/java/dev/engine_room/flywheel/api/internal/FlwApiLink.java#L1-L49)
- [VisualizerRegistryImpl.java](file://common/src/main/java/dev/engine_room/flywheel/impl/visualization/VisualizerRegistryImpl.java)

## 详细组件分析

### InstancerProvider 与 Instancer 扩展点
- 设计要点
  - 按 InstanceType + Model + bias 获取 Instancer，同帧相同参数返回同一实例，避免重复创建。
  - 渲染顺序由 mesh 顺序与 bias 共同决定，bias 越小越早绘制。
  - Instancer 负责创建/窃取实例，确保内存与 GPU 资源高效复用。
- 使用建议
  - 不要在帧间缓存 Instancer，每次需要时调用 provider.instancer(...)。
  - 批量创建使用 createInstances(arr) 减少分配开销。
  - 合理设置 bias 控制叠加/遮挡顺序。

```mermaid
classDiagram
class InstancerProvider {
+instancer(type, model, bias) Instancer
+instancer(type, model) Instancer
}
class Instancer {
+createInstance() I
+createInstances(arr) void
+stealInstance(instance) void
}
class InstanceType {
+create(handle) I
+layout() Layout
+writer() InstanceWriter
+vertexShader() Identifier
+cullShader() Identifier
}
InstancerProvider --> Instancer : "创建"
Instancer ..> InstanceType : "参数化"
```

图表来源
- [InstancerProvider.java:1-49](file://common/src/api/java/dev/engine_room/flywheel/api/instance/InstancerProvider.java#L1-L49)
- [Instancer.java:1-58](file://common/src/api/java/dev/engine_room/flywheel/api/instance/Instancer.java#L1-L58)
- [InstanceType.java:1-63](file://common/src/api/java/dev/engine_room/flywheel/api/instance/InstanceType.java#L1-L63)

章节来源
- [InstancerProvider.java:1-49](file://common/src/api/java/dev/engine_room/flywheel/api/instance/InstancerProvider.java#L1-L49)
- [Instancer.java:1-58](file://common/src/api/java/dev/engine_room/flywheel/api/instance/Instancer.java#L1-L58)

### InstanceType 与自定义数据类型注册
- 设计要点
  - layout() 定义原生内存布局，writer() 负责将 Java 对象写入连续内存。
  - vertexShader()/cullShader() 指定实例空间变换与剔除所需的着色器标识符（路径前缀 flywheel/ 自动添加）。
- 实现要求
  - writer 必须严格遵循 layout 的偏移与填充，越界写入为未定义行为。
  - 布局需满足 byteAlignment 与 MAX_ELEMENT_NAME_LENGTH 约束。
- 最佳实践
  - 尽量合并字段以减少 padding，提升带宽利用率。
  - 对频繁更新的字段采用紧凑布局，降低写入成本。

```mermaid
flowchart TD
Start(["开始"]) --> DefineLayout["定义 Layout<br/>elements/byteSize/alignment"]
DefineLayout --> ImplementWriter["实现 InstanceWriter<br/>按布局写入内存"]
ImplementWriter --> ProvideShaders["提供顶点/剔除着色器标识符"]
ProvideShaders --> Register["注册到系统(通过后端/引擎)"]
Register --> UseInInstancer["在 Instancer 中使用该 InstanceType"]
UseInInstancer --> End(["结束"])
```

图表来源
- [InstanceType.java:1-63](file://common/src/api/java/dev/engine_room/flywheel/api/instance/InstanceType.java#L1-L63)
- [Layout.java:1-35](file://common/src/api/java/dev/engine_room/flywheel/api/layout/Layout.java#L1-L35)

章节来源
- [InstanceType.java:1-63](file://common/src/api/java/dev/engine_room/flywheel/api/instance/InstanceType.java#L1-L63)
- [Layout.java:1-35](file://common/src/api/java/dev/engine_room/flywheel/api/layout/Layout.java#L1-L35)

### VisualizerRegistry 与可视化器注册
- 设计要点
  - 通过静态方法 set/getVisualizer 绑定实体/方块实体类型与可视化器。
  - 内部通过 FlwApiLink 访问具体实现，解耦 API 与实现。
- 使用建议
  - 在游戏初始化阶段完成注册，避免运行时竞争条件。
  - skipVanillaRender 用于决定是否替换原版渲染。

```mermaid
sequenceDiagram
participant Mod as "模组代码"
participant Reg as "VisualizerRegistry"
participant Link as "FlwApiLink"
participant Impl as "VisualizerRegistryImpl"
Mod->>Reg : setVisualizer(BlockEntityType, visualizer)
Reg->>Link : setVisualizer(...)
Link->>Impl : 存储映射
Mod->>Reg : getVisualizer(BlockEntityType)
Reg->>Link : getVisualizer(...)
Link-->>Mod : 返回可视化器
```

图表来源
- [VisualizerRegistry.java:1-60](file://common/src/api/java/dev/engine_room/flywheel/api/visualization/VisualizerRegistry.java#L1-L60)
- [FlwApiLink.java:1-49](file://common/src/api/java/dev/engine_room/flywheel/api/internal/FlwApiLink.java#L1-L49)
- [VisualizerRegistryImpl.java](file://common/src/main/java/dev/engine_room/flywheel/impl/visualization/VisualizerRegistryImpl.java)

章节来源
- [VisualizerRegistry.java:1-60](file://common/src/api/java/dev/engine_room/flywheel/api/visualization/VisualizerRegistry.java#L1-L60)
- [FlwApiLink.java:1-49](file://common/src/api/java/dev/engine_room/flywheel/api/internal/FlwApiLink.java#L1-L49)

### 可视化对象与渲染阶段扩展点
- Visual：基础生命周期（update/delete），适合 GPU 动画或低频更新。
- DynamicVisual：每帧 planFrame，提供相机、视锥、部分刻度与距离更新限制器上下文，适合复杂 CPU 驱动的动画。
- TickableVisual：每刻 planTick，适合逻辑更新与实例状态变更。
- 并发与同步
  - planFrame 与 planTick 不会同时执行，但可在各自范围内并行化；跨对象共享状态需自行同步。

```mermaid
stateDiagram-v2
[*] --> Created
Created --> Updating : "planFrame/planTick"
Updating --> Updated : "完成更新"
Updated --> Deleting : "delete()"
Deleting --> [*]
```

图表来源
- [Visual.java:1-26](file://common/src/api/java/dev/engine_room/flywheel/api/visual/Visual.java#L1-L26)
- [DynamicVisual.java:1-44](file://common/src/api/java/dev/engine_room/flywheel/api/visual/DynamicVisual.java#L1-L44)
- [TickableVisual.java:1-34](file://common/src/api/java/dev/engine_room/flywheel/api/visual/TickableVisual.java#L1-L34)

章节来源
- [Visual.java:1-26](file://common/src/api/java/dev/engine_room/flywheel/api/visual/Visual.java#L1-L26)
- [DynamicVisual.java:1-44](file://common/src/api/java/dev/engine_room/flywheel/api/visual/DynamicVisual.java#L1-L44)
- [TickableVisual.java:1-34](file://common/src/api/java/dev/engine_room/flywheel/api/visual/TickableVisual.java#L1-L34)

### 材质与着色器组件
- Material：聚合着色器源、纹理、雾、遮罩、深度测试、透明度、光照模式等渲染状态。
- Mesh：顶点与索引数据持有者，提供边界球体用于剔除优化。
- 着色器组件
  - 顶点/片段着色器通过 Identifier 引用，路径前缀 flywheel/ 自动注入。
  - 剔除着色器用于将包围球从网格空间转换到世界空间。

```mermaid
classDiagram
class Material {
+shaders()
+fog()
+cutout()
+light()
+texture()
+blur()
+mipmap()
+backfaceCulling()
+polygonOffset()
+depthTest()
+transparency()
+writeMask()
+useOverlay()
+useLight()
+cardinalLightingMode()
+ambientOcclusion()
+equals(other) bool
}
class Mesh {
+vertexCount() int
+write(vertexList) void
+indexSequence()
+indexCount() int
+boundingSphere() Vector4fc
}
```

图表来源
- [Material.java:1-103](file://common/src/api/java/dev/engine_room/flywheel/api/material/Material.java#L1-L103)
- [Mesh.java:1-35](file://common/src/api/java/dev/engine_room/flywheel/api/model/Mesh.java#L1-L35)

章节来源
- [Material.java:1-103](file://common/src/api/java/dev/engine_room/flywheel/api/material/Material.java#L1-L103)
- [Mesh.java:1-35](file://common/src/api/java/dev/engine_room/flywheel/api/model/Mesh.java#L1-L35)

### 后端与引擎扩展点
- Backend：后端抽象，提供优先级、支持性检查与 Engine 创建。
- FlwApiLink：统一访问后端、布局构建器、可视化管理器与可视化器注册。
- 选择策略：启动时根据优先级选择默认后端，若不可用则降级至次优后端。

```mermaid
classDiagram
class Backend {
+REGISTRY
+createEngine(level) Engine
+priority() int
+isSupported() bool
}
class FlwApiLink {
+createIdRegistry()
+getCurrentBackend()
+isBackendOn()
+getOffBackend()
+getDefaultBackend()
+createLayoutBuilder()
+supportsVisualization(level)
+getVisualizationManager(level)
+getVisualizationManagerOrThrow(level)
+getVisualizer(...)
+setVisualizer(...)
}
Backend --> FlwApiLink : "通过链接访问"
```

图表来源
- [Backend.java:1-32](file://common/src/api/java/dev/engine_room/flywheel/api/backend/Backend.java#L1-L32)
- [FlwApiLink.java:1-49](file://common/src/api/java/dev/engine_room/flywheel/api/internal/FlwApiLink.java#L1-L49)

章节来源
- [Backend.java:1-32](file://common/src/api/java/dev/engine_room/flywheel/api/backend/Backend.java#L1-L32)
- [FlwApiLink.java:1-49](file://common/src/api/java/dev/engine_room/flywheel/api/internal/FlwApiLink.java#L1-L49)

## 依赖关系分析
- 耦合与内聚
  - InstancerProvider 与 Instancer 高内聚，专注于实例生命周期与渲染顺序。
  - VisualizerRegistry 通过 FlwApiLink 解耦 API 与实现，便于多后端与多平台适配。
- 外部依赖
  - 依赖 Minecraft 类型（Entity、BlockEntity、Identifier 等）。
  - 依赖 JOML 数学库（Vector4fc）。
- 潜在循环依赖
  - API 层不直接依赖实现层，通过 FlwApiLink 间接访问，避免循环。

```mermaid
graph LR
API_InstancerProvider["InstancerProvider"] --> Impl_InstancerProviderImpl["InstancerProviderImpl"]
API_VisualizerRegistry["VisualizerRegistry"] --> Impl_FlwApiLink["FlwApiLink"]
Impl_FlwApiLink --> Impl_VisualizerRegistryImpl["VisualizerRegistryImpl"]
API_Backend["Backend"] --> Impl_FlwApiLink
```

图表来源
- [InstancerProvider.java:1-49](file://common/src/api/java/dev/engine_room/flywheel/api/instance/InstancerProvider.java#L1-L49)
- [InstancerProviderImpl.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/InstancerProviderImpl.java)
- [VisualizerRegistry.java:1-60](file://common/src/api/java/dev/engine_room/flywheel/api/visualization/VisualizerRegistry.java#L1-L60)
- [FlwApiLink.java:1-49](file://common/src/api/java/dev/engine_room/flywheel/api/internal/FlwApiLink.java#L1-L49)
- [VisualizerRegistryImpl.java](file://common/src/main/java/dev/engine_room/flywheel/impl/visualization/VisualizerRegistryImpl.java)
- [Backend.java:1-32](file://common/src/api/java/dev/engine_room/flywheel/api/backend/Backend.java#L1-L32)

章节来源
- [InstancerProvider.java:1-49](file://common/src/api/java/dev/engine_room/flywheel/api/instance/InstancerProvider.java#L1-L49)
- [VisualizerRegistry.java:1-60](file://common/src/api/java/dev/engine_room/flywheel/api/visualization/VisualizerRegistry.java#L1-L60)
- [Backend.java:1-32](file://common/src/api/java/dev/engine_room/flywheel/api/backend/Backend.java#L1-L32)

## 性能考虑
- 实例化与内存
  - 使用批量 createInstances 减少分配与 GC 压力。
  - 合理布局 Layout，减少 padding，提高带宽利用率。
- 渲染顺序
  - 利用 bias 控制叠加顺序，避免不必要的重绘与混合。
- 更新频率
  - 高频动画优先使用 GPU 着色器参数化；CPU 驱动动画使用 DynamicVisual 的 planFrame。
  - 逻辑更新使用 TickableVisual 的 planTick，避免每帧昂贵计算。
- 资源管理
  - Visual.delete 释放资源，防止泄漏。
  - 避免在帧间缓存 Instancer，保证后端优化生效。

## 故障排查指南
- 常见问题
  - 着色器路径错误：确保 Identifier 路径正确，flywheel/ 前缀自动注入。
  - 布局越界：writer 写入超出 [ptr, ptr + layout.byteSize()) 范围会导致未定义行为。
  - 可视化器未生效：确认在初始化阶段完成 setVisualizer，且 skipVanillaRender 符合预期。
- 调试建议
  - 使用 FlwApiLink.isBackendOn 检查后端是否启用。
  - 通过 Backend.priority 与 isSupported 验证后端选择与可用性。
  - 打印 Material.equals 相关字段差异定位渲染状态不一致问题。

章节来源
- [FlwApiLink.java:1-49](file://common/src/api/java/dev/engine_room/flywheel/api/internal/FlwApiLink.java#L1-L49)
- [Backend.java:1-32](file://common/src/api/java/dev/engine_room/flywheel/api/backend/Backend.java#L1-L32)
- [Material.java:1-103](file://common/src/api/java/dev/engine_room/flywheel/api/material/Material.java#L1-L103)

## 结论
Flywheel 的扩展点围绕 InstancerProvider、InstanceType、VisualizerRegistry 三大核心展开，形成清晰的实例化、可视化与材质管线扩展体系。通过稳定的 API 与灵活的实现解耦，开发者可以安全地定制数据类型、渲染顺序与可视化行为。遵循布局与着色器规范、合理使用更新钩子与资源管理，可获得高性能与良好可维护性的扩展方案。

## 附录
- 版本兼容性与废弃 API
  - 使用 @ApiStatus 标注非扩展接口，避免第三方意外继承。
  - 新增可选字段与方法时保持向后兼容，避免破坏现有 Material 与 Layout 行为。
  - 废弃 API 应提供迁移指引与替代方案，逐步淘汰。
- 扩展开发清单
  - 定义 InstanceType：布局、写入器、顶点/剔除着色器。
  - 实现 Visualizer：为实体/方块实体生成 Visual，并决定是否跳过原版渲染。
  - 配置 Material：着色器源、纹理、雾、遮罩、深度测试、透明度、光照模式。
  - 注册与初始化：在合适时机完成 InstancerProvider 与 VisualizerRegistry 的使用与注册。
  - 性能与稳定性：批量创建、合理布局、资源释放、线程安全。