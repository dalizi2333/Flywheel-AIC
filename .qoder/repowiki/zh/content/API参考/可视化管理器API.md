# 可视化管理器API

<cite>
**本文引用的文件**   
- [VisualizationManager.java](file://common/src/api/java/dev/engine_room/flywheel/api/visualization/VisualizationManager.java)
- [VisualizerRegistry.java](file://common/src/api/java/dev/engine_room/flywheel/api/visualization/VisualizerRegistry.java)
- [VisualizationContext.java](file://common/src/api/java/dev/engine_room/flywheel/api/visualization/VisualizationContext.java)
- [VisualizationLevel.java](file://common/src/api/java/dev/engine_room/flywheel/api/visualization/VisualizationLevel.java)
- [VisualEmbedding.java](file://common/src/api/java/dev/engine_room/flywheel/api/visualization/VisualEmbedding.java)
- [BlockEntityVisualizer.java](file://common/src/api/java/dev/engine_room/flywheel/api/visualization/BlockEntityVisualizer.java)
- [EntityVisualizer.java](file://common/src/api/java/dev/engine_room/flywheel/api/visualization/EntityVisualizer.java)
- [VisualManagerImpl.java](file://common/src/main/java/dev/engine_room/flywheel/impl/visualization/VisualManagerImpl.java)
- [VisualizationManagerImpl.java](file://common/src/main/java/dev/engine_room/flywheel/impl/visualization/VisualizationManagerImpl.java)
- [VisualizerRegistryImpl.java](file://common/src/main/java/dev/engine_room/flywheel/impl/visualization/VisualizerRegistryImpl.java)
- [VisualizationEventHandler.java](file://common/src/main/java/dev/engine_room/flywheel/impl/visualization/VisualizationEventHandler.java)
- [BlockEntityMixin.java](file://common/src/main/java/dev/engine_room/flywheel/impl/mixin/visualmanage/BlockEntityMixin.java)
- [LevelRendererMixin.java](file://common/src/main/java/dev/engine_room/flywheel/impl/mixin/LevelRendererMixin.java)
- [LevelRendererDuck.java](file://common/src/main/java/dev/engine_room/flywheel/impl/LevelRendererDuck.java)
- [FlwApiLinkImpl.java](file://common/src/main/java/dev/engine_room/flywheel/impl/FlwApiLinkImpl.java)
- [BackendManagerImpl.java](file://common/src/main/java/dev/engine_room/flywheel/impl/BackendManagerImpl.java)
- [Engine.java](file://common/src/api/java/dev/engine_room/flywheel/api/backend/Engine.java)
- [RenderContext.java](file://common/src/api/java/dev/engine_room/flywheel/api/backend/RenderContext.java)
- [TaskExecutor.java](file://common/src/api/java/dev/engine_room/flywheel/api/task/TaskExecutor.java)
- [Plan.java](file://common/src/api/java/dev/engine_room/flywheel/api/task/Plan.java)
- [TestModelVisual.java](file://neoforge/src/testMod/java/dev/engine_room/flywheel/testmodel/TestModelVisual.java)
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
本参考文档面向Flywheel的可视化管理器API，聚焦于可视化器的注册、查找与调用流程，以及可视化级别控制、嵌入机制与事件处理。文档同时给出扩展可视化系统的实践路径，并解释与Minecraft游戏引擎的集成方式（通过Mixin注入渲染管线），并提供调试工具与性能监控方法建议。

## 项目结构
与可视化管理器API相关的代码主要分布在以下模块：
- API层：定义接口与类型，如 VisualizationManager、VisualizerRegistry、VisualizationContext、VisualizationLevel、VisualEmbedding 及各类 Visualizer。
- 实现层：提供具体实现与事件处理器，如 VisualizationManagerImpl、VisualizerRegistryImpl、VisualManagerImpl、VisualizationEventHandler。
- 引擎集成层：通过Mixin将Flywheel接入Minecraft渲染管线，如 LevelRendererMixin、BlockEntityMixin、LevelRendererDuck。
- 任务与后端：任务执行与后端抽象，用于调度与渲染上下文。

```mermaid
graph TB
subgraph "API"
VM["VisualizationManager"]
VR["VisualizerRegistry"]
VC["VisualizationContext"]
VL["VisualizationLevel"]
VE["VisualEmbedding"]
BEV["BlockEntityVisualizer"]
EV["EntityVisualizer"]
end
subgraph "实现"
VMI["VisualizationManagerImpl"]
VRI["VisualizerRegistryImpl"]
VMIgr["VisualManagerImpl"]
VEH["VisualizationEventHandler"]
end
subgraph "引擎集成"
LRM["LevelRendererMixin"]
BEM["BlockEntityMixin"]
LRD["LevelRendererDuck"]
end
subgraph "任务与后端"
TE["TaskExecutor"]
P["Plan"]
ENG["Engine"]
RC["RenderContext"]
end
VM --> VMI
VR --> VRI
VC --> VMIgr
VL --> VMIgr
VE --> VMIgr
BEV --> VRI
EV --> VRI
VEH --> LRM
VEH --> BEM
VMIgr --> TE
VMIgr --> ENG
VMIgr --> RC
```

图表来源
- [VisualizationManager.java](file://common/src/api/java/dev/engine_room/flywheel/api/visualization/VisualizationManager.java)
- [VisualizerRegistry.java](file://common/src/api/java/dev/engine_room/flywheel/api/visualization/VisualizerRegistry.java)
- [VisualizationContext.java](file://common/src/api/java/dev/engine_room/flywheel/api/visualization/VisualizationContext.java)
- [VisualizationLevel.java](file://common/src/api/java/dev/engine_room/flywheel/api/visualization/VisualizationLevel.java)
- [VisualEmbedding.java](file://common/src/api/java/dev/engine_room/flywheel/api/visualization/VisualEmbedding.java)
- [BlockEntityVisualizer.java](file://common/src/api/java/dev/engine_room/flywheel/api/visualization/BlockEntityVisualizer.java)
- [EntityVisualizer.java](file://common/src/api/java/dev/engine_room/flywheel/api/visualization/EntityVisualizer.java)
- [VisualizationManagerImpl.java](file://common/src/main/java/dev/engine_room/flywheel/impl/visualization/VisualizationManagerImpl.java)
- [VisualizerRegistryImpl.java](file://common/src/main/java/dev/engine_room/flywheel/impl/visualization/VisualizerRegistryImpl.java)
- [VisualManagerImpl.java](file://common/src/main/java/dev/engine_room/flywheel/impl/visualization/VisualManagerImpl.java)
- [VisualizationEventHandler.java](file://common/src/main/java/dev/engine_room/flywheel/impl/visualization/VisualizationEventHandler.java)
- [LevelRendererMixin.java](file://common/src/main/java/dev/engine_room/flywheel/impl/mixin/LevelRendererMixin.java)
- [BlockEntityMixin.java](file://common/src/main/java/dev/engine_room/flywheel/impl/mixin/visualmanage/BlockEntityMixin.java)
- [LevelRendererDuck.java](file://common/src/main/java/dev/engine_room/flywheel/impl/LevelRendererDuck.java)
- [TaskExecutor.java](file://common/src/api/java/dev/engine_room/flywheel/api/task/TaskExecutor.java)
- [Plan.java](file://common/src/api/java/dev/engine_room/flywheel/api/task/Plan.java)
- [Engine.java](file://common/src/api/java/dev/engine_room/flywheel/api/backend/Engine.java)
- [RenderContext.java](file://common/src/api/java/dev/engine_room/flywheel/api/backend/RenderContext.java)

章节来源
- [VisualizationManager.java](file://common/src/api/java/dev/engine_room/flywheel/api/visualization/VisualizationManager.java)
- [VisualizerRegistry.java](file://common/src/api/java/dev/engine_room/flywheel/api/visualization/VisualizerRegistry.java)
- [VisualizationContext.java](file://common/src/api/java/dev/engine_room/flywheel/api/visualization/VisualizationContext.java)
- [VisualizationLevel.java](file://common/src/api/java/dev/engine_room/flywheel/api/visualization/VisualizationLevel.java)
- [VisualEmbedding.java](file://common/src/api/java/dev/engine_room/flywheel/api/visualization/VisualEmbedding.java)
- [BlockEntityVisualizer.java](file://common/src/api/java/dev/engine_room/flywheel/api/visualization/BlockEntityVisualizer.java)
- [EntityVisualizer.java](file://common/src/api/java/dev/engine_room/flywheel/api/visualization/EntityVisualizer.java)
- [VisualizationManagerImpl.java](file://common/src/main/java/dev/engine_room/flywheel/impl/visualization/VisualizationManagerImpl.java)
- [VisualizerRegistryImpl.java](file://common/src/main/java/dev/engine_room/flywheel/impl/visualization/VisualizerRegistryImpl.java)
- [VisualManagerImpl.java](file://common/src/main/java/dev/engine_room/flywheel/impl/visualization/VisualManagerImpl.java)
- [VisualizationEventHandler.java](file://common/src/main/java/dev/engine_room/flywheel/impl/visualization/VisualizationEventHandler.java)
- [LevelRendererMixin.java](file://common/src/main/java/dev/engine_room/flywheel/impl/mixin/LevelRendererMixin.java)
- [BlockEntityMixin.java](file://common/src/main/java/dev/engine_room/flywheel/impl/mixin/visualmanage/BlockEntityMixin.java)
- [LevelRendererDuck.java](file://common/src/main/java/dev/engine_room/flywheel/impl/LevelRendererDuck.java)
- [TaskExecutor.java](file://common/src/api/java/dev/engine_room/flywheel/api/task/TaskExecutor.java)
- [Plan.java](file://common/src/api/java/dev/engine_room/flywheel/api/task/Plan.java)
- [Engine.java](file://common/src/api/java/dev/engine_room/flywheel/api/backend/Engine.java)
- [RenderContext.java](file://common/src/api/java/dev/engine_room/flywheel/api/backend/RenderContext.java)

## 核心组件
- VisualizationManager：管理可视化生命周期与调度，负责在合适的时机触发可视化器的更新与绘制。
- VisualizerRegistry：维护可视化器实例的注册表，支持按实体或方块实体类型查找对应的可视化器。
- VisualizationContext：为可视化器提供渲染上下文，包括帧信息、材质、着色器绑定、矩阵栈等。
- VisualizationLevel：控制可视化级别（例如距离、细节等级），影响可见性与更新频率。
- VisualEmbedding：描述可视化器如何嵌入到渲染管线中（如作为子绘制命令或独立通道）。
- BlockEntityVisualizer / EntityVisualizer：针对方块实体与实体的可视化器接口，定义更新与绘制钩子。

章节来源
- [VisualizationManager.java](file://common/src/api/java/dev/engine_room/flywheel/api/visualization/VisualizationManager.java)
- [VisualizerRegistry.java](file://common/src/api/java/dev/engine_room/flywheel/api/visualization/VisualizerRegistry.java)
- [VisualizationContext.java](file://common/src/api/java/dev/engine_room/flywheel/api/visualization/VisualizationContext.java)
- [VisualizationLevel.java](file://common/src/api/java/dev/engine_room/flywheel/api/visualization/VisualizationLevel.java)
- [VisualEmbedding.java](file://common/src/api/java/dev/engine_room/flywheel/api/visualization/VisualEmbedding.java)
- [BlockEntityVisualizer.java](file://common/src/api/java/dev/engine_room/flywheel/api/visualization/BlockEntityVisualizer.java)
- [EntityVisualizer.java](file://common/src/api/java/dev/engine_room/flywheel/api/visualization/EntityVisualizer.java)

## 架构总览
可视化系统采用“接口+实现”的分层设计：
- API层定义稳定契约，便于扩展与测试。
- 实现层对接Minecraft渲染管线，通过Mixin注入关键渲染点。
- 事件处理器在区块加载、实体变化、光照更新等时机触发可视化器更新。
- 任务执行器与后端抽象负责并行化与资源管理。

```mermaid
sequenceDiagram
participant MC as "Minecraft渲染管线"
participant Mixin as "LevelRendererMixin"
participant Handler as "VisualizationEventHandler"
participant Manager as "VisualizationManagerImpl"
participant Registry as "VisualizerRegistryImpl"
participant Context as "VisualizationContext"
participant Viz as "BlockEntityVisualizer/EntityVisualizer"
MC->>Mixin : 渲染帧开始
Mixin->>Handler : 分发事件(区块/实体/光照)
Handler->>Manager : 请求更新可视化对象
Manager->>Registry : 查找对应可视化器
Registry-->>Manager : 返回可视化器实例
Manager->>Context : 构建渲染上下文
Manager->>Viz : 调用更新/绘制钩子
Viz-->>Manager : 提交绘制命令
Manager-->>MC : 完成帧绘制
```

图表来源
- [LevelRendererMixin.java](file://common/src/main/java/dev/engine_room/flywheel/impl/mixin/LevelRendererMixin.java)
- [VisualizationEventHandler.java](file://common/src/main/java/dev/engine_room/flywheel/impl/visualization/VisualizationEventHandler.java)
- [VisualizationManagerImpl.java](file://common/src/main/java/dev/engine_room/flywheel/impl/visualization/VisualizationManagerImpl.java)
- [VisualizerRegistryImpl.java](file://common/src/main/java/dev/engine_room/flywheel/impl/visualization/VisualizerRegistryImpl.java)
- [VisualizationContext.java](file://common/src/api/java/dev/engine_room/flywheel/api/visualization/VisualizationContext.java)
- [BlockEntityVisualizer.java](file://common/src/api/java/dev/engine_room/flywheel/api/visualization/BlockEntityVisualizer.java)
- [EntityVisualizer.java](file://common/src/api/java/dev/engine_room/flywheel/api/visualization/EntityVisualizer.java)

## 详细组件分析

### 可视化管理器（VisualizationManager）
- 职责：协调可视化器的生命周期，决定何时更新与绘制；根据可视化级别过滤不可见对象；组织渲染上下文。
- 关键点：
  - 与任务执行器协作，将更新与绘制任务拆分到合适线程。
  - 使用后端引擎接口获取渲染上下文与资源。
  - 与可视化注册表交互以定位具体可视化器。

```mermaid
classDiagram
class VisualizationManager {
+update(context, level)
+draw(context, embedding)
+getRegistry()
+getEngine()
}
class VisualizationManagerImpl {
-taskExecutor TaskExecutor
-engine Engine
-registry VisualizerRegistry
+update(context, level)
+draw(context, embedding)
}
VisualizationManager <|.. VisualizationManagerImpl
```

图表来源
- [VisualizationManager.java](file://common/src/api/java/dev/engine_room/flywheel/api/visualization/VisualizationManager.java)
- [VisualizationManagerImpl.java](file://common/src/main/java/dev/engine_room/flywheel/impl/visualization/VisualizationManagerImpl.java)
- [TaskExecutor.java](file://common/src/api/java/dev/engine_room/flywheel/api/task/TaskExecutor.java)
- [Engine.java](file://common/src/api/java/dev/engine_room/flywheel/api/backend/Engine.java)
- [VisualizerRegistry.java](file://common/src/api/java/dev/engine_room/flywheel/api/visualization/VisualizerRegistry.java)

章节来源
- [VisualizationManager.java](file://common/src/api/java/dev/engine_room/flywheel/api/visualization/VisualizationManager.java)
- [VisualizationManagerImpl.java](file://common/src/main/java/dev/engine_room/flywheel/impl/visualization/VisualizationManagerImpl.java)

### 可视化器注册表（VisualizerRegistry）
- 职责：维护可视化器映射，支持按类型快速查找；提供注册与注销能力。
- 关键点：
  - 注册时绑定类型标识与可视化器工厂或实例。
  - 查找时需考虑继承与兼容性。
  - 与可视化管理器配合，确保在渲染前可用。

```mermaid
classDiagram
class VisualizerRegistry {
+register(type, visualizer)
+find(type) Visualizer
+unregister(type)
}
class VisualizerRegistryImpl {
-map typeToVisualizer
+register(type, visualizer)
+find(type) Visualizer
+unregister(type)
}
VisualizerRegistry <|.. VisualizerRegistryImpl
```

图表来源
- [VisualizerRegistry.java](file://common/src/api/java/dev/engine_room/flywheel/api/visualization/VisualizerRegistry.java)
- [VisualizerRegistryImpl.java](file://common/src/main/java/dev/engine_room/flywheel/impl/visualization/VisualizerRegistryImpl.java)

章节来源
- [VisualizerRegistry.java](file://common/src/api/java/dev/engine_room/flywheel/api/visualization/VisualizerRegistry.java)
- [VisualizerRegistryImpl.java](file://common/src/main/java/dev/engine_room/flywheel/impl/visualization/VisualizerRegistryImpl.java)

### 可视化上下文（VisualizationContext）
- 职责：封装渲染所需的状态与数据，如帧时间、相机矩阵、材质、着色器、Uniform缓冲区等。
- 关键点：
  - 提供只读视图，避免污染全局状态。
  - 与后端渲染上下文桥接，确保跨平台一致性。
  - 支持嵌入模式切换（如叠加、深度测试、透明混合）。

```mermaid
classDiagram
class VisualizationContext {
+frameTime() float
+cameraMatrix() Matrix
+bindMaterial(material)
+setUniform(name, value)
+pushEmbedding(embedding)
+popEmbedding()
}
```

图表来源
- [VisualizationContext.java](file://common/src/api/java/dev/engine_room/flywheel/api/visualization/VisualizationContext.java)
- [VisualEmbedding.java](file://common/src/api/java/dev/engine_room/flywheel/api/visualization/VisualEmbedding.java)
- [RenderContext.java](file://common/src/api/java/dev/engine_room/flywheel/api/backend/RenderContext.java)

章节来源
- [VisualizationContext.java](file://common/src/api/java/dev/engine_room/flywheel/api/visualization/VisualizationContext.java)
- [VisualEmbedding.java](file://common/src/api/java/dev/engine_room/flywheel/api/visualization/VisualEmbedding.java)
- [RenderContext.java](file://common/src/api/java/dev/engine_room/flywheel/api/backend/RenderContext.java)

### 可视化级别（VisualizationLevel）
- 职责：控制可视化的细节与范围，如距离阈值、LOD、可见性掩码。
- 关键点：
  - 与渲染视锥体裁剪结合，减少不必要的更新。
  - 可动态调整以适配不同硬件与帧率目标。

章节来源
- [VisualizationLevel.java](file://common/src/api/java/dev/engine_room/flywheel/api/visualization/VisualizationLevel.java)

### 嵌入机制（VisualEmbedding）
- 职责：描述可视化器在渲染管线中的嵌入方式，如是否参与深度测试、透明度混合、批处理策略。
- 关键点：
  - 支持多种嵌入模式以适应不同材质与效果。
  - 与上下文栈配合，保证状态正确入栈出栈。

章节来源
- [VisualEmbedding.java](file://common/src/api/java/dev/engine_room/flywheel/api/visualization/VisualEmbedding.java)
- [VisualizationContext.java](file://common/src/api/java/dev/engine_room/flywheel/api/visualization/VisualizationContext.java)

### 可视化器接口（BlockEntityVisualizer / EntityVisualizer）
- 职责：定义更新与绘制钩子，供可视化管理器调用。
- 关键点：
  - 更新阶段读取源数据（方块实体/实体状态）。
  - 绘制阶段提交几何与材质信息。
  - 可结合任务执行器进行异步计算。

章节来源
- [BlockEntityVisualizer.java](file://common/src/api/java/dev/engine_room/flywheel/api/visualization/BlockEntityVisualizer.java)
- [EntityVisualizer.java](file://common/src/api/java/dev/engine_room/flywheel/api/visualization/EntityVisualizer.java)

### 事件处理（VisualizationEventHandler）
- 职责：监听Minecraft事件（区块加载、实体变化、光照更新），驱动可视化器更新。
- 关键点：
  - 与Mixin注入点协作，捕获渲染相关事件。
  - 将事件转换为可视化更新任务，交由管理器调度。

章节来源
- [VisualizationEventHandler.java](file://common/src/main/java/dev/engine_room/flywheel/impl/visualization/VisualizationEventHandler.java)
- [LevelRendererMixin.java](file://common/src/main/java/dev/engine_room/flywheel/impl/mixin/LevelRendererMixin.java)
- [BlockEntityMixin.java](file://common/src/main/java/dev/engine_room/flywheel/impl/mixin/visualmanage/BlockEntityMixin.java)

### 与Minecraft引擎的集成
- 通过Mixin在LevelRenderer与BlockEntity的关键方法处注入逻辑，使Flywheel能够接管或增强渲染流程。
- LevelRendererDuck提供对渲染管线的访问点，便于查询当前帧信息与状态。

章节来源
- [LevelRendererMixin.java](file://common/src/main/java/dev/engine_room/flywheel/impl/mixin/LevelRendererMixin.java)
- [BlockEntityMixin.java](file://common/src/main/java/dev/engine_room/flywheel/impl/mixin/visualmanage/BlockEntityMixin.java)
- [LevelRendererDuck.java](file://common/src/main/java/dev/engine_room/flywheel/impl/LevelRendererDuck.java)

### 扩展可视化系统（示例路径）
- 自定义可视化器：实现BlockEntityVisualizer或EntityVisualizer，并在注册表中注册。
- 示例参考：[TestModelVisual.java](file://neoforge/src/testMod/java/dev/engine_room/flywheel/testmodel/TestModelVisual.java)
- 注册入口：通过VisualizerRegistryImpl提供的注册方法进行绑定。

章节来源
- [BlockEntityVisualizer.java](file://common/src/api/java/dev/engine_room/flywheel/api/visualization/BlockEntityVisualizer.java)
- [EntityVisualizer.java](file://common/src/api/java/dev/engine_room/flywheel/api/visualization/EntityVisualizer.java)
- [VisualizerRegistryImpl.java](file://common/src/main/java/dev/engine_room/flywheel/impl/visualization/VisualizerRegistryImpl.java)
- [TestModelVisual.java](file://neoforge/src/testMod/java/dev/engine_room/flywheel/testmodel/TestModelVisual.java)

## 依赖关系分析
可视化管理器依赖任务执行器与后端引擎，注册表依赖类型映射，上下文依赖渲染上下文抽象。

```mermaid
graph TB
VM["VisualizationManager"] --> TE["TaskExecutor"]
VM --> ENG["Engine"]
VM --> VR["VisualizerRegistry"]
VR --> MAP["类型映射"]
VC["VisualizationContext"] --> RC["RenderContext"]
VEH["VisualizationEventHandler"] --> LRM["LevelRendererMixin"]
VEH --> BEM["BlockEntityMixin"]
```

图表来源
- [VisualizationManager.java](file://common/src/api/java/dev/engine_room/flywheel/api/visualization/VisualizationManager.java)
- [TaskExecutor.java](file://common/src/api/java/dev/engine_room/flywheel/api/task/TaskExecutor.java)
- [Engine.java](file://common/src/api/java/dev/engine_room/flywheel/api/backend/Engine.java)
- [VisualizerRegistry.java](file://common/src/api/java/dev/engine_room/flywheel/api/visualization/VisualizerRegistry.java)
- [VisualizationContext.java](file://common/src/api/java/dev/engine_room/flywheel/api/visualization/VisualizationContext.java)
- [RenderContext.java](file://common/src/api/java/dev/engine_room/flywheel/api/backend/RenderContext.java)
- [VisualizationEventHandler.java](file://common/src/main/java/dev/engine_room/flywheel/impl/visualization/VisualizationEventHandler.java)
- [LevelRendererMixin.java](file://common/src/main/java/dev/engine_room/flywheel/impl/mixin/LevelRendererMixin.java)
- [BlockEntityMixin.java](file://common/src/main/java/dev/engine_room/flywheel/impl/mixin/visualmanage/BlockEntityMixin.java)

章节来源
- [BackendManagerImpl.java](file://common/src/main/java/dev/engine_room/flywheel/impl/BackendManagerImpl.java)
- [FlwApiLinkImpl.java](file://common/src/main/java/dev/engine_room/flywheel/impl/FlwApiLinkImpl.java)

## 性能考虑
- 使用VisualizationLevel进行距离与LOD裁剪，减少无效更新。
- 借助TaskExecutor将更新与绘制任务并行化，避免阻塞主线程。
- 合理设置VisualEmbedding，减少状态切换与过度绘制。
- 复用VisualizationContext，避免频繁分配与销毁。
- 在事件处理中合并批量更新，降低事件风暴带来的开销。

## 故障排查指南
- 常见问题：
  - 可视化器未找到：检查注册表是否正确注册，类型匹配是否一致。
  - 渲染异常：确认VisualizationContext状态是否正确设置，嵌入模式是否符合预期。
  - 性能下降：检查事件处理是否过于频繁，任务执行是否阻塞。
- 调试建议：
  - 在VisualizationEventHandler中添加日志输出，追踪事件流。
  - 使用LevelRendererDuck查询当前帧信息，验证上下文状态。
  - 通过后端引擎接口启用调试标志，观察渲染管线行为。

章节来源
- [VisualizationEventHandler.java](file://common/src/main/java/dev/engine_room/flywheel/impl/visualization/VisualizationEventHandler.java)
- [LevelRendererDuck.java](file://common/src/main/java/dev/engine_room/flywheel/impl/LevelRendererDuck.java)
- [BackendManagerImpl.java](file://common/src/main/java/dev/engine_room/flywheel/impl/BackendManagerImpl.java)

## 结论
Flywheel可视化管理器API通过清晰的接口设计与稳健的实现，提供了强大的可视化扩展能力。开发者可通过注册可视化器、利用上下文与嵌入机制、结合事件处理与任务调度，实现对Minecraft渲染管线的高效增强。遵循本文档的实践建议，可获得更好的性能与可维护性。

## 附录
- 常用接口速查：
  - VisualizationManager：生命周期与调度
  - VisualizerRegistry：注册与查找
  - VisualizationContext：渲染上下文
  - VisualizationLevel：级别控制
  - VisualEmbedding：嵌入机制
  - BlockEntityVisualizer / EntityVisualizer：可视化器接口
- 示例参考：
  - TestModelVisual：可视化器实现样例