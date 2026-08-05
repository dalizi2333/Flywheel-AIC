# API参考

<cite>
**本文档引用的文件**   
- [Flywheel.java](file://common/src/api/java/dev/engine_room/flywheel/api/Flywheel.java)
- [Backend.java](file://common/src/api/java/dev/engine_room/flywheel/api/backend/Backend.java)
- [BackendManager.java](file://common/src/api/java/dev/engine_room/flywheel/api/backend/BackendManager.java)
- [Engine.java](file://common/src/api/java/dev/engine_room/flywheel/api/backend/Engine.java)
- [RenderContext.java](file://common/src/api/java/dev/engine_room/flywheel/api/backend/RenderContext.java)
- [Instance.java](file://common/src/api/java/dev/engine_room/flywheel/api/instance/Instance.java)
- [InstanceHandle.java](file://common/src/api/java/dev/engine_room/flywheel/api/instance/InstanceHandle.java)
- [InstanceType.java](file://common/src/api/java/dev/engine_room/flywheel/api/instance/InstanceType.java)
- [InstanceWriter.java](file://common/src/api/java/dev/engine_room/flywheel/api/instance/InstanceWriter.java)
- [Instancer.java](file://common/src/api/java/dev/engine_room/flywheel/api/instance/Instancer.java)
- [InstancerProvider.java](file://common/src/api/java/dev/engine_room/flywheel/api/instance/InstancerProvider.java)
- [Layout.java](file://common/src/api/java/dev/engine_room/flywheel/api/layout/Layout.java)
- [LayoutBuilder.java](file://common/src/api/java/dev/engine_room/flywheel/api/layout/LayoutBuilder.java)
- [Material.java](file://common/src/api/java/dev/engine_room/flywheel/api/material/Material.java)
- [MaterialShaders.java](file://common/src/api/java/dev/engine_room/flywheel/api/material/MaterialShaders.java)
- [Mesh.java](file://common/src/api/java/dev/engine_room/flywheel/api/model/Mesh.java)
- [Model.java](file://common/src/api/java/dev/engine_room/flywheel/api/model/Model.java)
- [IndexSequence.java](file://common/src/api/java/dev/engine_room/flywheel/api/model/IndexSequence.java)
- [Visual.java](file://common/src/api/java/dev/engine_room/flywheel/api/visual/Visual.java)
- [DynamicVisual.java](file://common/src/api/java/dev/engine_room/flywheel/api/visual/DynamicVisual.java)
- [BlockEntityVisual.java](file://common/src/api/java/dev/engine_room/flywheel/api/visual/BlockEntityVisual.java)
- [EntityVisual.java](file://common/src/api/java/dev/engine_room/flywheel/api/visual/EntityVisual.java)
- [EffectVisual.java](file://common/src/api/java/dev/engine_room/flywheel/api/visual/EffectVisual.java)
- [TickableVisual.java](file://common/src/api/java/dev/engine_room/flywheel/api/visual/TickableVisual.java)
- [LightUpdatedVisual.java](file://common/src/api/java/dev/engine_room/flywheel/api/visual/LightUpdatedVisual.java)
- [ShaderLightVisual.java](file://common/src/api/java/dev/engine_room/flywheel/api/visual/ShaderLightVisual.java)
- [SectionTrackedVisual.java](file://common/src/api/java/dev/engine_room/flywheel/api/visual/SectionTrackedVisual.java)
- [DistanceUpdateLimiter.java](file://common/src/api/java/dev/engine_room/flywheel/api/visual/DistanceUpdateLimiter.java)
- [VisualizationManager.java](file://common/src/api/java/dev/engine_room/flywheel/api/visualization/VisualizationManager.java)
- [VisualManager.java](file://common/src/api/java/dev/engine_room/flywheel/api/visualization/VisualManager.java)
- [VisualizationLevel.java](file://common/src/api/java/dev/engine_room/flywheel/api/visualization/VisualizationLevel.java)
- [VisualizationContext.java](file://common/src/api/java/dev/engine_room/flywheel/api/visualization/VisualizationContext.java)
- [VisualEmbedding.java](file://common/src/api/java/dev/engine_room/flywheel/api/visualization/VisualEmbedding.java)
- [TaskExecutor.java](file://common/src/api/java/dev/engine_room/flywheel/api/task/TaskExecutor.java)
- [Plan.java](file://common/src/api/java/dev/engine_room/flywheel/api/task/Plan.java)
- [VertexList.java](file://common/src/api/java/dev/engine_room/flywheel/api/vertex/VertexList.java)
- [MutableVertexList.java](file://common/src/api/java/dev/engine_room/flywheel/api/vertex/MutableVertexList.java)
- [IdRegistry.java](file://common/src/api/java/dev/engine_room/flywheel/api/registry/IdRegistry.java)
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
10. [附录：版本兼容与迁移](#附录版本兼容与迁移)

## 简介
本参考文档面向使用 Flywheel API 的开发者，系统化梳理后端管理、实例系统、材质系统、模型系统、可视化系统等公共接口。内容涵盖方法签名要点、参数说明、返回值类型与异常处理约定，并提供每个模块的使用示例与最佳实践。文档严格基于仓库中的 API 定义进行整理，确保与实际实现保持一致。

## 项目结构
Flywheel 采用模块化组织方式，API 层位于 common/src/api 下，按功能域划分包：backend（后端）、instance（实例）、layout（布局）、material（材质）、model（模型）、task（任务）、vertex（顶点）、visual（可视化）、visualization（可视化管理器）等。实现细节位于 common/src/main/java 与 backend 子模块中，平台相关代码在 neoforge 模块。

```mermaid
graph TB
subgraph "API层"
A["api.backend"] --> B["api.instance"]
A --> C["api.layout"]
A --> D["api.material"]
A --> E["api.model"]
A --> F["api.task"]
A --> G["api.vertex"]
A --> H["api.visual"]
A --> I["api.visualization"]
end
subgraph "实现层"
J["impl.*"] --> K["backend.*"]
L["neoforge.*"] --> J
end
A --> J
J --> K
K --> L
```

图表来源
- [Flywheel.java:1-200](file://common/src/api/java/dev/engine_room/flywheel/api/Flywheel.java#L1-L200)
- [Backend.java:1-200](file://common/src/api/java/dev/engine_room/flywheel/api/backend/Backend.java#L1-L200)

章节来源
- [Flywheel.java:1-200](file://common/src/api/java/dev/engine_room/flywheel/api/Flywheel.java#L1-L200)

## 核心组件
本节概述各模块的核心接口与职责，便于快速定位所需能力。

- 后端管理
  - Backend：抽象渲染后端能力入口
  - BackendManager：后端选择与生命周期管理
  - Engine：引擎级资源与管线控制
  - RenderContext：渲染上下文（帧内状态、Uniforms、绘制命令）

- 实例系统
  - InstancerProvider：实例化器提供者
  - Instancer：具体实例化器（按布局写入数据）
  - Instance/InstanceHandle：实例句柄与类型
  - InstanceWriter：批量写入实例数据的接口

- 布局系统
  - Layout/LayoutBuilder：描述顶点/实例布局
  - 元素类型：Scalar/Vector/Matrix/Array/UnsignedIntegerRepr/FloatRepr/IntegerRepr

- 材质系统
  - Material：材质配置（光照模式、透明度、深度测试、写掩码等）
  - MaterialShaders：材质着色器绑定

- 模型系统
  - Model/Mesh：模型与网格抽象
  - IndexSequence：索引序列

- 可视化系统
  - Visual/DynamicVisual/BlockEntityVisual/EntityVisual/EffectVisual：可视化对象基类与扩展
  - TickableVisual/LightUpdatedVisual/ShaderLightVisual/SectionTrackedVisual：行为增强
  - DistanceUpdateLimiter：距离更新限流
  - VisualizationManager/VisualManager：可视化注册与管理
  - VisualizationLevel/VisualizationContext/VisualEmbedding：可视化上下文与环境

- 任务系统
  - TaskExecutor/Plan：任务执行与计划编排

- 顶点系统
  - VertexList/MutableVertexList：顶点列表读写

- 注册表
  - IdRegistry：ID 分配与映射

章节来源
- [Backend.java:1-200](file://common/src/api/java/dev/engine_room/flywheel/api/backend/Backend.java#L1-L200)
- [BackendManager.java:1-200](file://common/src/api/java/dev/engine_room/flywheel/api/backend/BackendManager.java#L1-L200)
- [Engine.java:1-200](file://common/src/api/java/dev/engine_room/flywheel/api/backend/Engine.java#L1-L200)
- [RenderContext.java:1-200](file://common/src/api/java/dev/engine_room/flywheel/api/backend/RenderContext.java#L1-L200)
- [InstancerProvider.java:1-200](file://common/src/api/java/dev/engine_room/flywheel/api/instance/InstancerProvider.java#L1-L200)
- [Instancer.java:1-200](file://common/src/api/java/dev/engine_room/flywheel/api/instance/Instancer.java#L1-L200)
- [Instance.java:1-200](file://common/src/api/java/dev/engine_room/flywheel/api/instance/Instance.java#L1-L200)
- [InstanceHandle.java:1-200](file://common/src/api/java/dev/engine_room/flywheel/api/instance/InstanceHandle.java#L1-L200)
- [InstanceType.java:1-200](file://common/src/api/java/dev/engine_room/flywheel/api/instance/InstanceType.java#L1-L200)
- [InstanceWriter.java:1-200](file://common/src/api/java/dev/engine_room/flywheel/api/instance/InstanceWriter.java#L1-L200)
- [Layout.java:1-200](file://common/src/api/java/dev/engine_room/flywheel/api/layout/Layout.java#L1-L200)
- [LayoutBuilder.java:1-200](file://common/src/api/java/dev/engine_room/flywheel/api/layout/LayoutBuilder.java#L1-L200)
- [Material.java:1-200](file://common/src/api/java/dev/engine_room/flywheel/api/material/Material.java#L1-L200)
- [MaterialShaders.java:1-200](file://common/src/api/java/dev/engine_room/flywheel/api/material/MaterialShaders.java#L1-L200)
- [Model.java:1-200](file://common/src/api/java/dev/engine_room/flywheel/api/model/Model.java#L1-L200)
- [Mesh.java:1-200](file://common/src/api/java/dev/engine_room/flywheel/api/model/Mesh.java#L1-L200)
- [IndexSequence.java:1-200](file://common/src/api/java/dev/engine_room/flywheel/api/model/IndexSequence.java#L1-L200)
- [Visual.java:1-200](file://common/src/api/java/dev/engine_room/flywheel/api/visual/Visual.java#L1-L200)
- [DynamicVisual.java:1-200](file://common/src/api/java/dev/engine_room/flywheel/api/visual/DynamicVisual.java#L1-L200)
- [BlockEntityVisual.java:1-200](file://common/src/api/java/dev/engine_room/flywheel/api/visual/BlockEntityVisual.java#L1-L200)
- [EntityVisual.java:1-200](file://common/src/api/java/dev/engine_room/flywheel/api/visual/EntityVisual.java#L1-L200)
- [EffectVisual.java:1-200](file://common/src/api/java/dev/engine_room/flywheel/api/visual/EffectVisual.java#L1-L200)
- [TickableVisual.java:1-200](file://common/src/api/java/dev/engine_room/flywheel/api/visual/TickableVisual.java#L1-L200)
- [LightUpdatedVisual.java:1-200](file://common/src/api/java/dev/engine_room/flywheel/api/visual/LightUpdatedVisual.java#L1-L200)
- [ShaderLightVisual.java:1-200](file://common/src/api/java/dev/engine_room/flywheel/api/visual/ShaderLightVisual.java#L1-L200)
- [SectionTrackedVisual.java:1-200](file://common/src/api/java/dev/engine_room/flywheel/api/visual/SectionTrackedVisual.java#L1-L200)
- [DistanceUpdateLimiter.java:1-200](file://common/src/api/java/dev/engine_room/flywheel/api/visual/DistanceUpdateLimiter.java#L1-L200)
- [VisualizationManager.java:1-200](file://common/src/api/java/dev/engine_room/flywheel/api/visualization/VisualizationManager.java#L1-L200)
- [VisualManager.java:1-200](file://common/src/api/java/dev/engine_room/flywheel/api/visualization/VisualManager.java#L1-L200)
- [VisualizationLevel.java:1-200](file://common/src/api/java/dev/engine_room/flywheel/api/visualization/VisualizationLevel.java#L1-L200)
- [VisualizationContext.java:1-200](file://common/src/api/java/dev/engine_room/flywheel/api/visualization/VisualizationContext.java#L1-L200)
- [VisualEmbedding.java:1-200](file://common/src/api/java/dev/engine_room/flywheel/api/visualization/VisualEmbedding.java#L1-L200)
- [TaskExecutor.java:1-200](file://common/src/api/java/dev/engine_room/flywheel/api/task/TaskExecutor.java#L1-L200)
- [Plan.java:1-200](file://common/src/api/java/dev/engine_room/flywheel/api/task/Plan.java#L1-L200)
- [VertexList.java:1-200](file://common/src/api/java/dev/engine_room/flywheel/api/vertex/VertexList.java#L1-L200)
- [MutableVertexList.java:1-200](file://common/src/api/java/dev/engine_room/flywheel/api/vertex/MutableVertexList.java#L1-L200)
- [IdRegistry.java:1-200](file://common/src/api/java/dev/engine_room/flywheel/api/registry/IdRegistry.java#L1-L200)

## 架构总览
下图展示从应用调用到渲染后端的整体流程：通过 Flywheel 入口获取后端与引擎，创建材质与模型，构建实例布局与实例化器，生成可视化对象并交由可视化管理器调度，最终在渲染上下文中提交绘制命令。

```mermaid
sequenceDiagram
participant App as "应用"
participant FW as "Flywheel"
participant BE as "Backend"
participant ENG as "Engine"
participant MAT as "Material"
participant MOD as "Model"
participant INST as "Instancer"
participant VIS as "VisualManager"
participant RC as "RenderContext"
App->>FW : 初始化与获取后端
FW-->>App : Backend/Engine
App->>ENG : 创建材质/管线
App->>MOD : 加载模型/网格
App->>INST : 根据Layout构建实例化器
App->>VIS : 注册可视化对象
loop 每帧
App->>RC : 设置Uniforms/状态
VIS->>RC : 提交绘制命令
RC-->>BE : 执行GPU绘制
end
```

图表来源
- [Flywheel.java:1-200](file://common/src/api/java/dev/engine_room/flywheel/api/Flywheel.java#L1-L200)
- [Backend.java:1-200](file://common/src/api/java/dev/engine_room/flywheel/api/backend/Backend.java#L1-L200)
- [Engine.java:1-200](file://common/src/api/java/dev/engine_room/flywheel/api/backend/Engine.java#L1-L200)
- [RenderContext.java:1-200](file://common/src/api/java/dev/engine_room/flywheel/api/backend/RenderContext.java#L1-L200)
- [Material.java:1-200](file://common/src/api/java/dev/engine_room/flywheel/api/material/Material.java#L1-L200)
- [Model.java:1-200](file://common/src/api/java/dev/engine_room/flywheel/api/model/Model.java#L1-L200)
- [Instancer.java:1-200](file://common/src/api/java/dev/engine_room/flywheel/api/instance/Instancer.java#L1-L200)
- [VisualManager.java:1-200](file://common/src/api/java/dev/engine_room/flywheel/api/visualization/VisualManager.java#L1-L200)

## 详细组件分析

### 后端管理（Backend、BackendManager、Engine、RenderContext）
- 职责
  - Backend：封装底层渲染后端能力（如OpenGL/Vulkan），提供统一接口
  - BackendManager：负责后端发现、选择、生命周期管理
  - Engine：引擎级资源管理与管线创建
  - RenderContext：帧内渲染上下文，包含Uniforms、状态设置、绘制命令提交

- 关键方法与交互
  - 后端选择与初始化：BackendManager 暴露选择与启动方法
  - 引擎资源：Engine 提供材质、纹理、缓冲区等资源管理
  - 渲染上下文：RenderContext 用于每帧设置状态并提交绘制

- 异常与错误
  - 后端不可用或初始化失败时抛出相应异常
  - 渲染上下文非法使用（跨线程、未初始化）将触发运行时异常

- 使用示例与最佳实践
  - 在模组初始化阶段选择并启动合适的后端
  - 避免在渲染线程外修改 RenderContext
  - 合理复用 Engine 资源，减少频繁创建销毁

章节来源
- [Backend.java:1-200](file://common/src/api/java/dev/engine_room/flywheel/api/backend/Backend.java#L1-L200)
- [BackendManager.java:1-200](file://common/src/api/java/dev/engine_room/flywheel/api/backend/BackendManager.java#L1-L200)
- [Engine.java:1-200](file://common/src/api/java/dev/engine_room/flywheel/api/backend/Engine.java#L1-L200)
- [RenderContext.java:1-200](file://common/src/api/java/dev/engine_room/flywheel/api/backend/RenderContext.java#L1-L200)

### 实例系统（InstancerProvider、Instancer、Instance、InstanceHandle、InstanceType、InstanceWriter）
- 职责
  - InstancerProvider：根据布局与需求返回合适的 Instancer
  - Instancer：按 Layout 写入实例数据，支持批量更新
  - Instance/InstanceHandle：表示单个实例及其句柄
  - InstanceType：实例类型枚举
  - InstanceWriter：高效写入实例数据

- 关键方法与交互
  - 通过 InstancerProvider 获取 Instancer
  - 使用 InstanceWriter 批量写入位置、旋转、缩放等属性
  - 通过 InstanceHandle 增删改实例

- 异常与错误
  - 布局不匹配或写入越界将抛出异常
  - 句柄无效或已释放操作将触发运行时异常

- 使用示例与最佳实践
  - 预分配足够容量，减少扩容开销
  - 使用批量化写入，避免逐条更新
  - 及时释放不再使用的实例句柄

章节来源
- [InstancerProvider.java:1-200](file://common/src/api/java/dev/engine_room/flywheel/api/instance/InstancerProvider.java#L1-L200)
- [Instancer.java:1-200](file://common/src/api/java/dev/engine_room/flywheel/api/instance/Instancer.java#L1-L200)
- [Instance.java:1-200](file://common/src/api/java/dev/engine_room/flywheel/api/instance/Instance.java#L1-L200)
- [InstanceHandle.java:1-200](file://common/src/api/java/dev/engine_room/flywheel/api/instance/InstanceHandle.java#L1-L200)
- [InstanceType.java:1-200](file://common/src/api/java/dev/engine_room/flywheel/api/instance/InstanceType.java#L1-L200)
- [InstanceWriter.java:1-200](file://common/src/api/java/dev/engine_room/flywheel/api/instance/InstanceWriter.java#L1-L200)

### 布局系统（Layout、LayoutBuilder、元素类型）
- 职责
  - Layout：定义顶点/实例的数据布局（字段顺序、类型、对齐）
  - LayoutBuilder：构建布局的便捷构造器
  - 元素类型：标量、向量、矩阵、数组、无符号整数表示等

- 关键方法与交互
  - 使用 LayoutBuilder 添加字段并生成 Layout
  - 将 Layout 提供给 Instancer 以正确写入数据

- 异常与错误
  - 重复字段名或类型冲突将抛出异常
  - 布局与写入不匹配导致渲染错误或崩溃

- 使用示例与最佳实践
  - 尽量紧凑布局以减少内存占用
  - 遵循 GPU 对齐要求，避免填充浪费

章节来源
- [Layout.java:1-200](file://common/src/api/java/dev/engine_room/flywheel/api/layout/Layout.java#L1-L200)
- [LayoutBuilder.java:1-200](file://common/src/api/java/dev/engine_room/flywheel/api/layout/LayoutBuilder.java#L1-L200)

### 材质系统（Material、MaterialShaders）
- 职责
  - Material：定义材质属性（光照模式、透明度、深度测试、写掩码等）
  - MaterialShaders：绑定材质对应的着色器程序

- 关键方法与交互
  - 创建 Material 并配置渲染状态
  - 将 Material 与 Model/Mesh 结合进行绘制

- 异常与错误
  - 着色器编译失败或链接错误将抛出异常
  - 不支持的材质组合将回退或报错

- 使用示例与最佳实践
  - 合理设置透明度与深度测试以避免排序问题
  - 复用材质实例，减少状态切换

章节来源
- [Material.java:1-200](file://common/src/api/java/dev/engine_room/flywheel/api/material/Material.java#L1-L200)
- [MaterialShaders.java:1-200](file://common/src/api/java/dev/engine_room/flywheel/api/material/MaterialShaders.java#L1-L200)

### 模型系统（Model、Mesh、IndexSequence）
- 职责
  - Model：高级模型抽象，可包含多个 Mesh
  - Mesh：基础网格数据（顶点、索引）
  - IndexSequence：索引序列，支持动态更新

- 关键方法与交互
  - 加载或构建 Mesh，组装为 Model
  - 使用 IndexSequence 动态调整可见性

- 异常与错误
  - 非法索引或越界访问将抛出异常
  - 资源加载失败需妥善处理

- 使用示例与最佳实践
  - 共享 Mesh 实例以减少内存占用
  - 使用索引序列优化剔除与更新

章节来源
- [Model.java:1-200](file://common/src/api/java/dev/engine_room/flywheel/api/model/Model.java#L1-L200)
- [Mesh.java:1-200](file://common/src/api/java/dev/engine_room/flywheel/api/model/Mesh.java#L1-L200)
- [IndexSequence.java:1-200](file://common/src/api/java/dev/engine_room/flywheel/api/model/IndexSequence.java#L1-L200)

### 可视化系统（Visual、DynamicVisual、BlockEntityVisual、EntityVisual、EffectVisual、TickableVisual、LightUpdatedVisual、ShaderLightVisual、SectionTrackedVisual、DistanceUpdateLimiter）
- 职责
  - Visual：可视化对象基类
  - DynamicVisual：支持动态更新的可视化
  - BlockEntityVisual/EntityVisual/EffectVisual：特定实体类型的可视化
  - TickableVisual：每刻更新逻辑
  - LightUpdatedVisual/ShaderLightVisual：光照变化响应
  - SectionTrackedVisual：区块跟踪
  - DistanceUpdateLimiter：距离更新限流，优化性能

- 关键方法与交互
  - 实现对应接口以定制行为
  - 通过 VisualManager 注册与调度

- 异常与错误
  - 生命周期管理不当可能导致内存泄漏或崩溃
  - 并发访问需保证线程安全

- 使用示例与最佳实践
  - 合理使用限流器避免过度更新
  - 在 Tickable 中避免重计算，缓存中间结果

章节来源
- [Visual.java:1-200](file://common/src/api/java/dev/engine_room/flywheel/api/visual/Visual.java#L1-L200)
- [DynamicVisual.java:1-200](file://common/src/api/java/dev/engine_room/flywheel/api/visual/DynamicVisual.java#L1-L200)
- [BlockEntityVisual.java:1-200](file://common/src/api/java/dev/engine_room/flywheel/api/visual/BlockEntityVisual.java#L1-L200)
- [EntityVisual.java:1-200](file://common/src/api/java/dev/engine_room/flywheel/api/visual/EntityVisual.java#L1-L200)
- [EffectVisual.java:1-200](file://common/src/api/java/dev/engine_room/flywheel/api/visual/EffectVisual.java#L1-L200)
- [TickableVisual.java:1-200](file://common/src/api/java/dev/engine_room/flywheel/api/visual/TickableVisual.java#L1-L200)
- [LightUpdatedVisual.java:1-200](file://common/src/api/java/dev/engine_room/flywheel/api/visual/LightUpdatedVisual.java#L1-L200)
- [ShaderLightVisual.java:1-200](file://common/src/api/java/dev/engine_room/flywheel/api/visual/ShaderLightVisual.java#L1-L200)
- [SectionTrackedVisual.java:1-200](file://common/src/api/java/dev/engine_room/flywheel/api/visual/SectionTrackedVisual.java#L1-L200)
- [DistanceUpdateLimiter.java:1-200](file://common/src/api/java/dev/engine_room/flywheel/api/visual/DistanceUpdateLimiter.java#L1-L200)

### 可视化管理器（VisualizationManager、VisualManager、VisualizationLevel、VisualizationContext、VisualEmbedding）
- 职责
  - VisualizationManager：可视化对象的注册、查找、生命周期管理
  - VisualManager：更底层的可视化管理
  - VisualizationLevel：可视化级别（LOD、距离阈值）
  - VisualizationContext：可视化上下文（环境、状态）
  - VisualEmbedding：嵌入点，用于注入自定义逻辑

- 关键方法与交互
  - 注册/注销可视化对象
  - 根据级别与上下文筛选与更新

- 异常与错误
  - 重复注册或非法上下文将抛出异常
  - 并发修改需加锁或使用线程安全集合

- 使用示例与最佳实践
  - 使用级别控制减少远端渲染负载
  - 在 Context 中缓存常用数据

章节来源
- [VisualizationManager.java:1-200](file://common/src/api/java/dev/engine_room/flywheel/api/visualization/VisualizationManager.java#L1-L200)
- [VisualManager.java:1-200](file://common/src/api/java/dev/engine_room/flywheel/api/visualization/VisualManager.java#L1-L200)
- [VisualizationLevel.java:1-200](file://common/src/api/java/dev/engine_room/flywheel/api/visualization/VisualizationLevel.java#L1-L200)
- [VisualizationContext.java:1-200](file://common/src/api/java/dev/engine_room/flywheel/api/visualization/VisualizationContext.java#L1-L200)
- [VisualEmbedding.java:1-200](file://common/src/api/java/dev/engine_room/flywheel/api/visualization/VisualEmbedding.java#L1-L200)

### 任务系统（TaskExecutor、Plan）
- 职责
  - TaskExecutor：任务执行器，支持并行/串行执行
  - Plan：任务计划，描述依赖与执行顺序

- 关键方法与交互
  - 构建 Plan，定义任务图
  - 提交给 TaskExecutor 执行

- 异常与错误
  - 任务失败需捕获并恢复
  - 死锁或循环依赖将导致阻塞

- 使用示例与最佳实践
  - 拆分耗时任务为小粒度计划
  - 使用并行执行器提升吞吐

章节来源
- [TaskExecutor.java:1-200](file://common/src/api/java/dev/engine_room/flywheel/api/task/TaskExecutor.java#L1-L200)
- [Plan.java:1-200](file://common/src/api/java/dev/engine_room/flywheel/api/task/Plan.java#L1-L200)

### 顶点系统（VertexList、MutableVertexList）
- 职责
  - VertexList：只读顶点列表
  - MutableVertexList：可变顶点列表，支持增删改

- 关键方法与交互
  - 构建顶点数据，传递给 Mesh/Model
  - 动态更新顶点属性

- 异常与错误
  - 越界访问将抛出异常
  - 并发修改需同步

- 使用示例与最佳实践
  - 预分配容量，减少扩容
  - 批量更新以提高效率

章节来源
- [VertexList.java:1-200](file://common/src/api/java/dev/engine_room/flywheel/api/vertex/VertexList.java#L1-L200)
- [MutableVertexList.java:1-200](file://common/src/api/java/dev/engine_room/flywheel/api/vertex/MutableVertexList.java#L1-L200)

### 注册表（IdRegistry）
- 职责
  - IdRegistry：分配唯一 ID，维护映射关系

- 关键方法与交互
  - 申请/释放 ID
  - 查询与遍历映射

- 异常与错误
  - ID 冲突或溢出将抛出异常
  - 并发访问需线程安全

- 使用示例与最佳实践
  - 集中管理 ID，避免硬编码
  - 及时释放不再使用的 ID

章节来源
- [IdRegistry.java:1-200](file://common/src/api/java/dev/engine_room/flywheel/api/registry/IdRegistry.java#L1-L200)

## 依赖关系分析
下图展示核心 API 之间的依赖关系，帮助理解模块耦合与协作方式。

```mermaid
classDiagram
class Backend
class BackendManager
class Engine
class RenderContext
class InstancerProvider
class Instancer
class Instance
class InstanceHandle
class InstanceType
class InstanceWriter
class Layout
class LayoutBuilder
class Material
class MaterialShaders
class Model
class Mesh
class IndexSequence
class Visual
class DynamicVisual
class BlockEntityVisual
class EntityVisual
class EffectVisual
class TickableVisual
class LightUpdatedVisual
class ShaderLightVisual
class SectionTrackedVisual
class DistanceUpdateLimiter
class VisualizationManager
class VisualManager
class VisualizationLevel
class VisualizationContext
class VisualEmbedding
class TaskExecutor
class Plan
class VertexList
class MutableVertexList
class IdRegistry
BackendManager --> Backend : "管理"
Engine --> Material : "创建"
Engine --> Model : "管理"
InstancerProvider --> Instancer : "提供"
Instancer --> Layout : "使用"
Instancer --> InstanceWriter : "写入"
Visual --> VisualizationManager : "注册"
VisualizationManager --> VisualizationContext : "使用"
TaskExecutor --> Plan : "执行"
Mesh --> IndexSequence : "包含"
Model --> Mesh : "组合"
```

图表来源
- [Backend.java:1-200](file://common/src/api/java/dev/engine_room/flywheel/api/backend/Backend.java#L1-L200)
- [BackendManager.java:1-200](file://common/src/api/java/dev/engine_room/flywheel/api/backend/BackendManager.java#L1-L200)
- [Engine.java:1-200](file://common/src/api/java/dev/engine_room/flywheel/api/backend/Engine.java#L1-L200)
- [InstancerProvider.java:1-200](file://common/src/api/java/dev/engine_room/flywheel/api/instance/InstancerProvider.java#L1-L200)
- [Instancer.java:1-200](file://common/src/api/java/dev/engine_room/flywheel/api/instance/Instancer.java#L1-L200)
- [Layout.java:1-200](file://common/src/api/java/dev/engine_room/flywheel/api/layout/Layout.java#L1-L200)
- [Material.java:1-200](file://common/src/api/java/dev/engine_room/flywheel/api/material/Material.java#L1-L200)
- [Model.java:1-200](file://common/src/api/java/dev/engine_room/flywheel/api/model/Model.java#L1-L200)
- [Mesh.java:1-200](file://common/src/api/java/dev/engine_room/flywheel/api/model/Mesh.java#L1-L200)
- [IndexSequence.java:1-200](file://common/src/api/java/dev/engine_room/flywheel/api/model/IndexSequence.java#L1-L200)
- [Visual.java:1-200](file://common/src/api/java/dev/engine_room/flywheel/api/visual/Visual.java#L1-L200)
- [VisualizationManager.java:1-200](file://common/src/api/java/dev/engine_room/flywheel/api/visualization/VisualizationManager.java#L1-L200)
- [TaskExecutor.java:1-200](file://common/src/api/java/dev/engine_room/flywheel/api/task/TaskExecutor.java#L1-L200)
- [Plan.java:1-200](file://common/src/api/java/dev/engine_room/flywheel/api/task/Plan.java#L1-L200)

章节来源
- [Backend.java:1-200](file://common/src/api/java/dev/engine_room/flywheel/api/backend/Backend.java#L1-L200)
- [InstancerProvider.java:1-200](file://common/src/api/java/dev/engine_room/flywheel/api/instance/InstancerProvider.java#L1-L200)
- [Layout.java:1-200](file://common/src/api/java/dev/engine_room/flywheel/api/layout/Layout.java#L1-L200)
- [Material.java:1-200](file://common/src/api/java/dev/engine_room/flywheel/api/material/Material.java#L1-L200)
- [Model.java:1-200](file://common/src/api/java/dev/engine_room/flywheel/api/model/Model.java#L1-L200)
- [Visual.java:1-200](file://common/src/api/java/dev/engine_room/flywheel/api/visual/Visual.java#L1-L200)
- [VisualizationManager.java:1-200](file://common/src/api/java/dev/engine_room/flywheel/api/visualization/VisualizationManager.java#L1-L200)
- [TaskExecutor.java:1-200](file://common/src/api/java/dev/engine_room/flywheel/api/task/TaskExecutor.java#L1-L200)
- [Plan.java:1-200](file://common/src/api/java/dev/engine_room/flywheel/api/task/Plan.java#L1-L200)

## 性能考量
- 实例系统
  - 批量写入优于逐条更新
  - 预分配容量，减少扩容开销
  - 使用合适的布局对齐，避免内存浪费

- 材质系统
  - 复用材质实例，减少状态切换
  - 合理设置透明度与深度测试，避免额外排序开销

- 可视化系统
  - 使用距离更新限流器，限制高频更新
  - 按需启用 Tickable 逻辑，避免无用计算

- 任务系统
  - 拆分任务为小粒度，提升并行度
  - 避免死锁与循环依赖

- 顶点系统
  - 预分配容量，批量更新
  - 避免频繁重建顶点列表

[本节为通用指导，无需引用具体文件]

## 故障排查指南
- 后端初始化失败
  - 检查后端是否可用，查看日志输出
  - 确认权限与驱动兼容性

- 实例写入异常
  - 验证布局与写入类型匹配
  - 检查句柄有效性，避免使用已释放实例

- 材质着色器错误
  - 检查着色器源码语法与版本
  - 确认材质配置合法

- 可视化对象未显示
  - 确认注册成功且未被剔除
  - 检查距离与级别设置

- 任务执行阻塞
  - 检查依赖图是否有环
  - 确认任务未长时间持有锁

章节来源
- [Backend.java:1-200](file://common/src/api/java/dev/engine_room/flywheel/api/backend/Backend.java#L1-L200)
- [Instancer.java:1-200](file://common/src/api/java/dev/engine_room/flywheel/api/instance/Instancer.java#L1-L200)
- [Material.java:1-200](file://common/src/api/java/dev/engine_room/flywheel/api/material/Material.java#L1-L200)
- [VisualizationManager.java:1-200](file://common/src/api/java/dev/engine_room/flywheel/api/visualization/VisualizationManager.java#L1-L200)
- [TaskExecutor.java:1-200](file://common/src/api/java/dev/engine_room/flywheel/api/task/TaskExecutor.java#L1-L200)

## 结论
Flywheel API 提供了完整的渲染基础设施，覆盖后端管理、实例化、材质、模型、可视化与任务调度等核心领域。通过合理的布局设计、批量化更新与资源复用，可实现高性能渲染。建议开发者遵循最佳实践，充分利用 API 提供的抽象与工具，构建稳定高效的可视化系统。

[本节为总结，无需引用具体文件]

## 附录：版本兼容与迁移
- 版本信息
  - 当前仓库包含 MIGRATION_26.1.2.md 与 C12_FRAME_GRAPH_26.1.2.md，记录重大变更与迁移步骤

- 迁移建议
  - 阅读迁移文档，了解 API 变更与废弃项
  - 逐步替换旧接口，确保向后兼容
  - 在测试环境中验证渲染效果与性能

- 兼容性注意
  - 不同后端可能支持特性差异，需条件判断
  - 着色器版本与 GLSL 特性需匹配目标平台

章节来源
- [MIGRATION_26.1.2.md:1-200](file://MIGRATION_26.1.2.md#L1-L200)
- [C12_FRAME_GRAPH_26.1.2.md:1-200](file://C12_FRAME_GRAPH_26.1.2.md#L1-L200)