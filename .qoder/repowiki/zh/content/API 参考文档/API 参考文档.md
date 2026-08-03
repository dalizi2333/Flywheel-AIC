# API 参考文档

<cite>
**本文引用的文件**   
- [Backend.java](file://common/src/api/java/dev/engine_room/flywheel/api/backend/Backend.java)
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
- [ElementType.java](file://common/src/api/java/dev/engine_room/flywheel/api/layout/ElementType.java)
- [ArrayElementType.java](file://common/src/api/java/dev/engine_room/flywheel/api/layout/ArrayElementType.java)
- [MatrixElementType.java](file://common/src/api/java/dev/engine_room/flywheel/api/layout/MatrixElementType.java)
- [ScalarElementType.java](file://common/src/api/java/dev/engine_room/flywheel/api/layout/ScalarElementType.java)
- [VectorElementType.java](file://common/src/api/java/dev/engine_room/flywheel/api/layout/VectorElementType.java)
- [FloatRepr.java](file://common/src/api/java/dev/engine_room/flywheel/api/layout/FloatRepr.java)
- [IntegerRepr.java](file://common/src/api/java/dev/engine_room/flywheel/api/layout/IntegerRepr.java)
- [ValueRepr.java](file://common/src/api/java/dev/engine_room/flywheel/api/layout/ValueRepr.java)
- [UnsignedIntegerRepr.java](file://common/src/api/java/dev/engine_room/flywheel/api/layout/UnsignedIntegerRepr.java)
- [Material.java](file://common/src/api/java/dev/engine_room/flywheel/api/material/Material.java)
- [MaterialShaders.java](file://common/src/api/java/dev/engine_room/flywheel/api/material/MaterialShaders.java)
- [CardinalLightingMode.java](file://common/src/api/java/dev/engine_room/flywheel/api/material/CardinalLightingMode.java)
- [CutoutShader.java](file://common/src/api/java/dev/engine_room/flywheel/api/material/CutoutShader.java)
- [DepthTest.java](file://common/src/api/java/dev/engine_room/flywheel/api/material/DepthTest.java)
- [FogShader.java](file://common/src/api/java/dev/engine_room/flywheel/api/material/FogShader.java)
- [LightShader.java](file://common/src/api/java/dev/engine_room/flywheel/api/material/LightShader.java)
- [Transparency.java](file://common/src/api/java/dev/engine_room/flywheel/api/material/Transparency.java)
- [WriteMask.java](file://common/src/api/java/dev/engine_room/flywheel/api/material/WriteMask.java)
- [Model.java](file://common/src/api/java/dev/engine_room/flywheel/api/model/Model.java)
- [Mesh.java](file://common/src/api/java/dev/engine_room/flywheel/api/model/Mesh.java)
- [IndexSequence.java](file://common/src/api/java/dev/engine_room/flywheel/api/model/IndexSequence.java)
- [Visual.java](file://common/src/api/java/dev/engine_room/flywheel/api/visual/Visual.java)
- [BlockEntityVisual.java](file://common/src/api/java/dev/engine_room/flywheel/api/visual/BlockEntityVisual.java)
- [EntityVisual.java](file://common/src/api/java/dev/engine_room/flywheel/api/visual/EntityVisual.java)
- [DynamicVisual.java](file://common/src/api/java/dev/engine_room/flywheel/api/visual/DynamicVisual.java)
- [EffectVisual.java](file://common/src/api/java/dev/engine_room/flywheel/api/visual/EffectVisual.java)
- [SectionTrackedVisual.java](file://common/src/api/java/dev/engine_room/flywheel/api/visual/SectionTrackedVisual.java)
- [TickableVisual.java](file://common/src/api/java/dev/engine_room/flywheel/api/visual/TickableVisual.java)
- [LightUpdatedVisual.java](file://common/src/api/java/dev/engine_room/flywheel/api/visual/LightUpdatedVisual.java)
- [ShaderLightVisual.java](file://common/src/api/java/dev/engine_room/flywheel/api/visual/ShaderLightVisual.java)
- [Effect.java](file://common/src/api/java/dev/engine_room/flywheel/api/visual/Effect.java)
- [DistanceUpdateLimiter.java](file://common/src/api/java/dev/engine_room/flywheel/api/visual/DistanceUpdateLimiter.java)
- [Flywheel.java](file://common/src/api/java/dev/engine_room/flywheel/api/Flywheel.java)
- [BackendManager.java](file://common/src/api/java/dev/engine_room/flywheel/api/backend/BackendManager.java)
- [BackendImplemented.java](file://common/src/api/java/dev/engine_room/flywheel/api/backend/BackendImplemented.java)
- [IdRegistry.java](file://common/src/api/java/dev/engine_room/flywheel/api/registry/IdRegistry.java)
- [Plan.java](file://common/src/api/java/dev/engine_room/flywheel/api/task/Plan.java)
- [TaskExecutor.java](file://common/src/api/java/dev/engine_room/flywheel/api/task/TaskExecutor.java)
- [VertexList.java](file://common/src/api/java/dev/engine_room/flywheel/api/vertex/VertexList.java)
- [MutableVertexList.java](file://common/src/api/java/dev/engine_room/flywheel/api/vertex/MutableVertexList.java)
- [Backends.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/Backends.java)
</cite>

## 更新摘要
**所做更改**
- 移除了对 RecyclingPoseStack 类和 FlwLibLink.getPoseStack() 方法的引用，这些在 Minecraft 26.1.2 迁移中不再需要
- 加强了 Backends.init() 中的后端初始化逻辑，防止未注册后端场景
- 更新了相关章节以反映这些架构变更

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
本参考文档面向使用 Flywheel API 的开发者，系统性梳理后端、引擎、实例化渲染、材质、模型与视觉系统等核心能力。重点包括：
- Backend、Engine、RenderContext 等后端与上下文接口
- Instancer、InstanceWriter、InstanceHandle、Instance 等实例化渲染工作流
- Material、Layout、Model、Mesh 等图形资源定义与构建
- Visual 体系（BlockEntityVisual、EntityVisual、DynamicVisual 等）的使用模式
- 类型定义、枚举值、异常处理与最佳实践
- 错误处理、性能优化与资源管理建议

**已更新** 根据 Minecraft 26.1.2 迁移要求，移除了对 RecyclingPoseStack 类和 FlwLibLink.getPoseStack() 方法的引用，简化了姿态栈管理机制。

## 项目结构
Flywheel API 以 common/src/api 为核心，按功能域划分包：
- backend：后端抽象与引擎入口
- instance：实例化渲染相关接口
- layout：顶点布局与元素类型
- material：材质与着色器配置
- model：模型与网格数据
- visual：可视化对象与生命周期
- task：任务执行与计划
- registry：ID 注册表
- vertex：顶点列表操作

```mermaid
graph TB
subgraph "API 层"
A["Backend / Engine"]
B["Instance 系统"]
C["Layout / Material"]
D["Model / Mesh"]
E["Visual 体系"]
F["Task / Registry"]
end
A --> B
A --> C
A --> D
A --> E
B --> C
D --> C
E --> B
E --> D
F --> A
```

**图表来源**
- [Backend.java:1-200](file://common/src/api/java/dev/engine_room/flywheel/api/backend/Backend.java#L1-L200)
- [Engine.java:1-200](file://common/src/api/java/dev/engine_room/flywheel/api/backend/Engine.java#L1-L200)
- [Instancer.java:1-200](file://common/src/api/java/dev/engine_room/flywheel/api/instance/Instancer.java#L1-L200)
- [Material.java:1-200](file://common/src/api/java/dev/engine_room/flywheel/api/material/Material.java#L1-L200)
- [Model.java:1-200](file://common/src/api/java/dev/engine_room/flywheel/api/model/Model.java#L1-L200)
- [Visual.java:1-200](file://common/src/api/java/dev/engine_room/flywheel/api/visual/Visual.java#L1-L200)

## 核心组件
本节概述关键 API 的职责与协作方式，帮助快速建立整体认知。

- Backend 与 Engine
  - Backend：提供底层渲染后端能力（如 GPU 资源、管线、状态），通常由框架初始化并持有全局单例。
  - Engine：对外暴露统一入口，用于创建 Instancer、访问 RenderContext、管理资源生命周期。
  - RenderContext：渲染帧上下文，包含当前帧可用的矩阵、光照、雾效等统一参数绑定。

- Instance 系统
  - Instancer：根据 Layout 和 Model 生成可批量绘制的实例数据，负责缓冲更新与提交。
  - InstanceWriter：在每帧或按需写入实例数据（位置、法线、颜色、变换等）。
  - InstanceHandle：对单个实例的句柄，支持增删改查与可见性控制。
  - Instance：实例数据的抽象，承载顶点属性与索引序列。

- Layout 与 Material
  - Layout：描述顶点缓冲区布局（字段顺序、类型、步长），由 LayoutBuilder 构建。
  - Material：材质与着色器组合，包含深度测试、透明度、光照模式、雾效开关等。

- Model 与 Mesh
  - Model：高级模型封装，内部包含一个或多个 Mesh。
  - Mesh：几何体数据（顶点、索引），可与不同材质组合复用。

- Visual 体系
  - Visual：可视化对象的基类，定义生命周期与绘制回调。
  - BlockEntityVisual：方块实体可视化适配。
  - EntityVisual：实体可视化适配。
  - DynamicVisual：动态更新型可视化，适合频繁变化的数据。
  - SectionTrackedVisual：区块追踪型可视化，随区块加载/卸载自动管理。
  - TickableVisual：每刻更新型可视化。
  - LightUpdatedVisual / ShaderLightVisual：光照变化驱动的可视化。
  - Effect / EffectVisual：特效与效果可视化。

**章节来源**
- [Backend.java:1-200](file://common/src/api/java/dev/engine_room/flywheel/api/backend/Backend.java#L1-L200)
- [Engine.java:1-200](file://common/src/api/java/dev/engine_room/flywheel/api/backend/Engine.java#L1-L200)
- [RenderContext.java:1-200](file://common/src/api/java/dev/engine_room/flywheel/api/backend/RenderContext.java#L1-L200)
- [Instancer.java:1-200](file://common/src/api/java/dev/engine_room/flywheel/api/instance/Instancer.java#L1-L200)
- [InstanceWriter.java:1-200](file://common/src/api/java/dev/engine_room/flywheel/api/instance/InstanceWriter.java#L1-L200)
- [InstanceHandle.java:1-200](file://common/src/api/java/dev/engine_room/flywheel/api/instance/InstanceHandle.java#L1-L200)
- [Layout.java:1-200](file://common/src/api/java/dev/engine_room/flywheel/api/layout/Layout.java#L1-L200)
- [Material.java:1-200](file://common/src/api/java/dev/engine_room/flywheel/api/material/Material.java#L1-L200)
- [Model.java:1-200](file://common/src/api/java/dev/engine_room/flywheel/api/model/Model.java#L1-L200)
- [Visual.java:1-200](file://common/src/api/java/dev/engine_room/flywheel/api/visual/Visual.java#L1-L200)

## 架构总览
下图展示从应用调用到渲染提交的典型流程，涵盖 Engine、Instancer、InstanceWriter、InstanceHandle、Material、Model、Visual 的交互。

```mermaid
sequenceDiagram
participant App as "应用代码"
participant Engine as "Engine"
participant Instancer as "Instancer"
participant Writer as "InstanceWriter"
participant Handle as "InstanceHandle"
participant Model as "Model/Mesh"
participant Mat as "Material"
participant RC as "RenderContext"
App->>Engine : 获取 Instancer(基于 Layout, Model, Material)
Engine-->>App : Instancer
App->>Instancer : 创建实例 (返回 InstanceHandle)
Instancer-->>App : InstanceHandle
loop 每帧或按需
App->>Writer : 写入实例数据(位置/法线/颜色等)
Writer-->>App : 完成写入
App->>Handle : 设置可见性/变换/属性
Handle-->>App : 确认更新
App->>RC : 绑定统一变量(矩阵/光照/雾效)
RC-->>App : 上下文就绪
App->>Instancer : 提交绘制
Instancer-->>App : 提交完成
end
```

**图表来源**
- [Engine.java:1-200](file://common/src/api/java/dev/engine_room/flywheel/api/backend/Engine.java#L1-L200)
- [Instancer.java:1-200](file://common/src/api/java/dev/engine_room/flywheel/api/instance/Instancer.java#L1-L200)
- [InstanceWriter.java:1-200](file://common/src/api/java/dev/engine_room/flywheel/api/instance/InstanceWriter.java#L1-L200)
- [InstanceHandle.java:1-200](file://common/src/api/java/dev/engine_room/flywheel/api/instance/InstanceHandle.java#L1-L200)
- [Model.java:1-200](file://common/src/api/java/dev/engine_room/flywheel/api/model/Model.java#L1-L200)
- [Material.java:1-200](file://common/src/api/java/dev/engine_room/flywheel/api/material/Material.java#L1-L200)
- [RenderContext.java:1-200](file://common/src/api/java/dev/engine_room/flywheel/api/backend/RenderContext.java#L1-L200)

## 详细组件分析

### 后端与引擎：Backend、Engine、RenderContext
- Backend：封装底层渲染能力，提供管线、缓冲、纹理等资源管理。
- Engine：统一入口，负责创建 Instancer、访问 RenderContext、协调资源生命周期。
- RenderContext：每帧上下文，提供矩阵、光照、雾效等统一参数的绑定与读取。

**已更新** 后端初始化逻辑在 Backends.init() 中得到加强，现在会严格验证后端注册状态，防止未注册后端场景导致的不稳定行为。

```mermaid
classDiagram
class Backend {
+初始化()
+销毁()
+获取上下文()
}
class Engine {
+创建Instancer(layout,model,material)
+获取RenderContext()
+资源管理()
}
class RenderContext {
+绑定统一变量()
+获取帧信息()
+设置光照参数()
}
Engine --> Backend : "依赖"
Engine --> RenderContext : "使用"
```

**图表来源**
- [Backend.java:1-200](file://common/src/api/java/dev/engine_room/flywheel/api/backend/Backend.java#L1-L200)
- [Engine.java:1-200](file://common/src/api/java/dev/engine_room/flywheel/api/backend/Engine.java#L1-L200)
- [RenderContext.java:1-200](file://common/src/api/java/dev/engine_room/flywheel/api/backend/RenderContext.java#L1-L200)

**章节来源**
- [Backend.java:1-200](file://common/src/api/java/dev/engine_room/flywheel/api/backend/Backend.java#L1-L200)
- [Engine.java:1-200](file://common/src/api/java/dev/engine_room/flywheel/api/backend/Engine.java#L1-L200)
- [RenderContext.java:1-200](file://common/src/api/java/dev/engine_room/flywheel/api/backend/RenderContext.java#L1-L200)
- [Backends.java:1-200](file://common/src/backend/java/dev/engine_room/flywheel/backend/Backends.java#L1-L200)

### 实例化渲染：Instancer、InstanceWriter、InstanceHandle、Instance
- Instancer：根据 Layout 与 Model 生成可批量绘制的实例数据，负责缓冲管理与提交。
- InstanceWriter：逐帧写入实例数据，避免不必要的分配与拷贝。
- InstanceHandle：实例句柄，支持增删改查、可见性与属性更新。
- Instance：实例数据抽象，承载顶点属性与索引序列。

```mermaid
flowchart TD
Start(["开始"]) --> CreateInstancer["通过 Engine 创建 Instancer"]
CreateInstancer --> DefineLayout["定义 Layout(LayoutBuilder)"]
DefineLayout --> BuildModel["准备 Model/Mesh"]
BuildModel --> SetMaterial["配置 Material"]
SetMaterial --> CreateInstances["创建多个 InstanceHandle"]
CreateInstances --> WriteData["InstanceWriter 写入数据"]
WriteData --> UpdateHandles["更新 InstanceHandle 属性"]
UpdateHandles --> SubmitDraw["Instancer 提交绘制"]
SubmitDraw --> End(["结束"])
```

**图表来源**
- [Instancer.java:1-200](file://common/src/api/java/dev/engine_room/flywheel/api/instance/Instancer.java#L1-L200)
- [InstanceWriter.java:1-200](file://common/src/api/java/dev/engine_room/flywheel/api/instance/InstanceWriter.java#L1-L200)
- [InstanceHandle.java:1-200](file://common/src/api/java/dev/engine_room/flywheel/api/instance/InstanceHandle.java#L1-L200)
- [Instance.java:1-200](file://common/src/api/java/dev/engine_room/flywheel/api/instance/Instance.java#L1-L200)

**章节来源**
- [Instancer.java:1-200](file://common/src/api/java/dev/engine_room/flywheel/api/instance/Instancer.java#L1-L200)
- [InstanceWriter.java:1-200](file://common/src/api/java/dev/engine_room/flywheel/api/instance/InstanceWriter.java#L1-L200)
- [InstanceHandle.java:1-200](file://common/src/api/java/dev/engine_room/flywheel/api/instance/InstanceHandle.java#L1-L200)
- [Instance.java:1-200](file://common/src/api/java/dev/engine_room/flywheel/api/instance/Instance.java#L1-L200)

### 布局与数据类型：Layout、ElementType、ValueRepr
- Layout：描述顶点缓冲区布局，由 LayoutBuilder 逐步添加字段。
- ElementType：字段类型（标量、向量、矩阵、数组等）。
- ValueRepr：数值表示（浮点、整数、无符号整数等）。

```mermaid
classDiagram
class Layout {
+添加字段()
+计算步长()
+验证布局()
}
class LayoutBuilder {
+添加标量()
+添加向量()
+添加矩阵()
+添加数组()
+构建()
}
class ScalarElementType
class VectorElementType
class MatrixElementType
class ArrayElementType
class FloatRepr
class IntegerRepr
class UnsignedIntegerRepr
class ValueRepr
LayoutBuilder --> Layout : "构建"
Layout --> ScalarElementType : "包含"
Layout --> VectorElementType : "包含"
Layout --> MatrixElementType : "包含"
Layout --> ArrayElementType : "包含"
ScalarElementType --> ValueRepr : "使用"
VectorElementType --> ValueRepr : "使用"
MatrixElementType --> ValueRepr : "使用"
```

**图表来源**
- [Layout.java:1-200](file://common/src/api/java/dev/engine_room/flywheel/api/layout/Layout.java#L1-L200)
- [LayoutBuilder.java:1-200](file://common/src/api/java/dev/engine_room/flywheel/api/layout/LayoutBuilder.java#L1-L200)
- [ScalarElementType.java:1-200](file://common/src/api/java/dev/engine_room/flywheel/api/layout/ScalarElementType.java#L1-L200)
- [VectorElementType.java:1-200](file://common/src/api/java/dev/engine_room/flywheel/api/layout/VectorElementType.java#L1-L200)
- [MatrixElementType.java:1-200](file://common/src/api/java/dev/engine_room/flywheel/api/layout/MatrixElementType.java#L1-L200)
- [ArrayElementType.java:1-200](file://common/src/api/java/dev/engine_room/flywheel/api/layout/ArrayElementType.java#L1-L200)
- [FloatRepr.java:1-200](file://common/src/api/java/dev/engine_room/flywheel/api/layout/FloatRepr.java#L1-L200)
- [IntegerRepr.java:1-200](file://common/src/api/java/dev/engine_room/flywheel/api/layout/IntegerRepr.java#L1-L200)
- [UnsignedIntegerRepr.java:1-200](file://common/src/api/java/dev/engine_room/flywheel/api/layout/UnsignedIntegerRepr.java#L1-L200)
- [ValueRepr.java:1-200](file://common/src/api/java/dev/engine_room/flywheel/api/layout/ValueRepr.java#L1-L200)

**章节来源**
- [Layout.java:1-200](file://common/src/api/java/dev/engine_room/flywheel/api/layout/Layout.java#L1-L200)
- [LayoutBuilder.java:1-200](file://common/src/api/java/dev/engine_room/flywheel/api/layout/LayoutBuilder.java#L1-L200)
- [ElementType.java:1-200](file://common/src/api/java/dev/engine_room/flywheel/api/layout/ElementType.java#L1-L200)
- [ValueRepr.java:1-200](file://common/src/api/java/dev/engine_room/flywheel/api/layout/ValueRepr.java#L1-L200)

### 材质系统：Material、MaterialShaders、枚举
- Material：材质与着色器组合，包含深度测试、透明度、光照模式、雾效开关等。
- MaterialShaders：预置着色器集合，便于快速配置常见材质。
- CardinalLightingMode：基础光照模式。
- CutoutShader：镂空着色器。
- FogShader：雾效着色器。
- LightShader：光照着色器。
- Transparency：透明度模式。
- DepthTest：深度测试模式。
- WriteMask：写入掩码（颜色/深度/模板）。

```mermaid
classDiagram
class Material {
+设置深度测试()
+设置透明度()
+设置光照模式()
+启用雾效()
+设置写入掩码()
}
class MaterialShaders {
+标准材质()
+镂空材质()
+光照材质()
+雾效材质()
}
class CardinalLightingMode
class CutoutShader
class FogShader
class LightShader
class Transparency
class DepthTest
class WriteMask
Material --> CardinalLightingMode : "使用"
Material --> CutoutShader : "可选"
Material --> FogShader : "可选"
Material --> LightShader : "可选"
Material --> Transparency : "使用"
Material --> DepthTest : "使用"
Material --> WriteMask : "使用"
MaterialShaders --> Material : "提供预设"
```

**图表来源**
- [Material.java:1-200](file://common/src/api/java/dev/engine_room/flywheel/api/material/Material.java#L1-L200)
- [MaterialShaders.java:1-200](file://common/src/api/java/dev/engine_room/flywheel/api/material/MaterialShaders.java#L1-L200)
- [CardinalLightingMode.java:1-200](file://common/src/api/java/dev/engine_room/flywheel/api/material/CardinalLightingMode.java#L1-L200)
- [CutoutShader.java:1-200](file://common/src/api/java/dev/engine_room/flywheel/api/material/CutoutShader.java#L1-L200)
- [FogShader.java:1-200](file://common/src/api/java/dev/engine_room/flywheel/api/material/FogShader.java#L1-L200)
- [LightShader.java:1-200](file://common/src/api/java/dev/engine_room/flywheel/api/material/LightShader.java#L1-L200)
- [Transparency.java:1-200](file://common/src/api/java/dev/engine_room/flywheel/api/material/Transparency.java#L1-L200)
- [DepthTest.java:1-200](file://common/src/api/java/dev/engine_room/flywheel/api/material/DepthTest.java#L1-L200)
- [WriteMask.java:1-200](file://common/src/api/java/dev/engine_room/flywheel/api/material/WriteMask.java#L1-L200)

**章节来源**
- [Material.java:1-200](file://common/src/api/java/dev/engine_room/flywheel/api/material/Material.java#L1-L200)
- [MaterialShaders.java:1-200](file://common/src/api/java/dev/engine_room/flywheel/api/material/MaterialShaders.java#L1-L200)
- [CardinalLightingMode.java:1-200](file://common/src/api/java/dev/engine_room/flywheel/api/material/CardinalLightingMode.java#L1-L200)
- [CutoutShader.java:1-200](file://common/src/api/java/dev/engine_room/flywheel/api/material/CutoutShader.java#L1-L200)
- [FogShader.java:1-200](file://common/src/api/java/dev/engine_room/flywheel/api/material/FogShader.java#L1-L200)
- [LightShader.java:1-200](file://common/src/api/java/dev/engine_room/flywheel/api/material/LightShader.java#L1-L200)
- [Transparency.java:1-200](file://common/src/api/java/dev/engine_room/flywheel/api/material/Transparency.java#L1-L200)
- [DepthTest.java:1-200](file://common/src/api/java/dev/engine_room/flywheel/api/material/DepthTest.java#L1-L200)
- [WriteMask.java:1-200](file://common/src/api/java/dev/engine_room/flywheel/api/material/WriteMask.java#L1-L200)

### 模型与网格：Model、Mesh、IndexSequence
- Model：高级模型封装，内部包含一个或多个 Mesh。
- Mesh：几何体数据（顶点、索引），可与不同材质组合复用。
- IndexSequence：索引序列，支持高效索引访问。

```mermaid
classDiagram
class Model {
+添加Mesh()
+获取Mesh()
+更新索引()
}
class Mesh {
+设置顶点数据()
+设置索引数据()
+绑定布局()
}
class IndexSequence {
+添加索引()
+获取长度()
+访问索引()
}
Model --> Mesh : "包含"
Mesh --> IndexSequence : "使用"
```

**图表来源**
- [Model.java:1-200](file://common/src/api/java/dev/engine_room/flywheel/api/model/Model.java#L1-L200)
- [Mesh.java:1-200](file://common/src/api/java/dev/engine_room/flywheel/api/model/Mesh.java#L1-L200)
- [IndexSequence.java:1-200](file://common/src/api/java/dev/engine_room/flywheel/api/model/IndexSequence.java#L1-L200)

**章节来源**
- [Model.java:1-200](file://common/src/api/java/dev/engine_room/flywheel/api/model/Model.java#L1-L200)
- [Mesh.java:1-200](file://common/src/api/java/dev/engine_room/flywheel/api/model/Mesh.java#L1-L200)
- [IndexSequence.java:1-200](file://common/src/api/java/dev/engine_room/flywheel/api/model/IndexSequence.java#L1-L200)

### 视觉系统：Visual、BlockEntityVisual、EntityVisual、DynamicVisual
- Visual：可视化对象基类，定义生命周期与绘制回调。
- BlockEntityVisual：方块实体可视化适配。
- EntityVisual：实体可视化适配。
- DynamicVisual：动态更新型可视化，适合频繁变化的数据。
- SectionTrackedVisual：区块追踪型可视化，随区块加载/卸载自动管理。
- TickableVisual：每刻更新型可视化。
- LightUpdatedVisual / ShaderLightVisual：光照变化驱动的可视化。
- Effect / EffectVisual：特效与效果可视化。

```mermaid
classDiagram
class Visual {
+初始化()
+更新()
+绘制()
+销毁()
}
class BlockEntityVisual
class EntityVisual
class DynamicVisual
class SectionTrackedVisual
class TickableVisual
class LightUpdatedVisual
class ShaderLightVisual
class Effect
class EffectVisual
BlockEntityVisual --|> Visual
EntityVisual --|> Visual
DynamicVisual --|> Visual
SectionTrackedVisual --|> Visual
TickableVisual --|> Visual
LightUpdatedVisual --|> Visual
ShaderLightVisual --|> Visual
EffectVisual --|> Visual
Effect ..> Visual : "驱动"
```

**图表来源**
- [Visual.java:1-200](file://common/src/api/java/dev/engine_room/flywheel/api/visual/Visual.java#L1-L200)
- [BlockEntityVisual.java:1-200](file://common/src/api/java/dev/engine_room/flywheel/api/visual/BlockEntityVisual.java#L1-L200)
- [EntityVisual.java:1-200](file://common/src/api/java/dev/engine_room/flywheel/api/visual/EntityVisual.java#L1-L200)
- [DynamicVisual.java:1-200](file://common/src/api/java/dev/engine_room/flywheel/api/visual/DynamicVisual.java#L1-L200)
- [SectionTrackedVisual.java:1-200](file://common/src/api/java/dev/engine_room/flywheel/api/visual/SectionTrackedVisual.java#L1-L200)
- [TickableVisual.java:1-200](file://common/src/api/java/dev/engine_room/flywheel/api/visual/TickableVisual.java#L1-L200)
- [LightUpdatedVisual.java:1-200](file://common/src/api/java/dev/engine_room/flywheel/api/visual/LightUpdatedVisual.java#L1-L200)
- [ShaderLightVisual.java:1-200](file://common/src/api/java/dev/engine_room/flywheel/api/visual/ShaderLightVisual.java#L1-L200)
- [Effect.java:1-200](file://common/src/api/java/dev/engine_room/flywheel/api/visual/Effect.java#L1-L200)
- [EffectVisual.java:1-200](file://common/src/api/java/dev/engine_room/flywheel/api/visual/EffectVisual.java#L1-L200)

**章节来源**
- [Visual.java:1-200](file://common/src/api/java/dev/engine_room/flywheel/api/visual/Visual.java#L1-L200)
- [BlockEntityVisual.java:1-200](file://common/src/api/java/dev/engine_room/flywheel/api/visual/BlockEntityVisual.java#L1-L200)
- [EntityVisual.java:1-200](file://common/src/api/java/dev/engine_room/flywheel/api/visual/EntityVisual.java#L1-L200)
- [DynamicVisual.java:1-200](file://common/src/api/java/dev/engine_room/flywheel/api/visual/DynamicVisual.java#L1-L200)
- [SectionTrackedVisual.java:1-200](file://common/src/api/java/dev/engine_room/flywheel/api/visual/SectionTrackedVisual.java#L1-L200)
- [TickableVisual.java:1-200](file://common/src/api/java/dev/engine_room/flywheel/api/visual/TickableVisual.java#L1-L200)
- [LightUpdatedVisual.java:1-200](file://common/src/api/java/dev/engine_room/flywheel/api/visual/LightUpdatedVisual.java#L1-L200)
- [ShaderLightVisual.java:1-200](file://common/src/api/java/dev/engine_room/flywheel/api/visual/ShaderLightVisual.java#L1-L200)
- [Effect.java:1-200](file://common/src/api/java/dev/engine_room/flywheel/api/visual/Effect.java#L1-L200)
- [EffectVisual.java:1-200](file://common/src/api/java/dev/engine_room/flywheel/api/visual/EffectVisual.java#L1-L200)

### 任务与注册表：TaskExecutor、Plan、IdRegistry
- TaskExecutor：任务执行器，支持并行与串行执行。
- Plan：任务计划，描述执行步骤与依赖。
- IdRegistry：ID 注册表，用于资源标识与管理。

**章节来源**
- [TaskExecutor.java:1-200](file://common/src/api/java/dev/engine_room/flywheel/api/task/TaskExecutor.java#L1-L200)
- [Plan.java:1-200](file://common/src/api/java/dev/engine_room/flywheel/api/task/Plan.java#L1-L200)
- [IdRegistry.java:1-200](file://common/src/api/java/dev/engine_room/flywheel/api/registry/IdRegistry.java#L1-L200)

### 顶点列表：VertexList、MutableVertexList
- VertexList：只读顶点列表接口。
- MutableVertexList：可变顶点列表，支持动态添加与修改。

**章节来源**
- [VertexList.java:1-200](file://common/src/api/java/dev/engine_room/flywheel/api/vertex/VertexList.java#L1-L200)
- [MutableVertexList.java:1-200](file://common/src/api/java/dev/engine_room/flywheel/api/vertex/MutableVertexList.java#L1-L200)

## 依赖关系分析
Flywheel API 各模块之间耦合度较低，职责清晰：
- Engine 依赖 Backend 与 RenderContext，作为统一入口。
- Instancer 依赖 Layout、Model、Material，负责实例化渲染。
- Visual 体系依赖 Instance 系统与 Model，实现可视化逻辑。
- TaskExecutor 与 IdRegistry 为通用基础设施。

```mermaid
graph TB
Engine["Engine"] --> Backend["Backend"]
Engine --> RenderContext["RenderContext"]
Instancer["Instancer"] --> Layout["Layout"]
Instancer --> Model["Model"]
Instancer --> Material["Material"]
Visual["Visual"] --> Instancer
Visual --> Model
TaskExecutor["TaskExecutor"] --> Engine
IdRegistry["IdRegistry"] --> Engine
```

**图表来源**
- [Engine.java:1-200](file://common/src/api/java/dev/engine_room/flywheel/api/backend/Engine.java#L1-L200)
- [Backend.java:1-200](file://common/src/api/java/dev/engine_room/flywheel/api/backend/Backend.java#L1-L200)
- [RenderContext.java:1-200](file://common/src/api/java/dev/engine_room/flywheel/api/backend/RenderContext.java#L1-L200)
- [Instancer.java:1-200](file://common/src/api/java/dev/engine_room/flywheel/api/instance/Instancer.java#L1-L200)
- [Layout.java:1-200](file://common/src/api/java/dev/engine_room/flywheel/api/layout/Layout.java#L1-L200)
- [Model.java:1-200](file://common/src/api/java/dev/engine_room/flywheel/api/model/Model.java#L1-L200)
- [Material.java:1-200](file://common/src/api/java/dev/engine_room/flywheel/api/material/Material.java#L1-L200)
- [Visual.java:1-200](file://common/src/api/java/dev/engine_room/flywheel/api/visual/Visual.java#L1-L200)
- [TaskExecutor.java:1-200](file://common/src/api/java/dev/engine_room/flywheel/api/task/TaskExecutor.java#L1-L200)
- [IdRegistry.java:1-200](file://common/src/api/java/dev/engine_room/flywheel/api/registry/IdRegistry.java#L1-L200)

**章节来源**
- [Engine.java:1-200](file://common/src/api/java/dev/engine_room/flywheel/api/backend/Engine.java#L1-L200)
- [Backend.java:1-200](file://common/src/api/java/dev/engine_room/flywheel/api/backend/Backend.java#L1-L200)
- [RenderContext.java:1-200](file://common/src/api/java/dev/engine_room/flywheel/api/backend/RenderContext.java#L1-L200)
- [Instancer.java:1-200](file://common/src/api/java/dev/engine_room/flywheel/api/instance/Instancer.java#L1-L200)
- [Layout.java:1-200](file://common/src/api/java/dev/engine_room/flywheel/api/layout/Layout.java#L1-L200)
- [Model.java:1-200](file://common/src/api/java/dev/engine_room/flywheel/api/model/Model.java#L1-L200)
- [Material.java:1-200](file://c ommon/src/api/java/dev/engine_room/flywheel/api/material/Material.java#L1-L200)
- [Visual.java:1-200](file://common/src/api/java/dev/engine_room/flywheel/api/visual/Visual.java#L1-L200)
- [TaskExecutor.java:1-200](file://common/src/api/java/dev/engine_room/flywheel/api/task/TaskExecutor.java#L1-L200)
- [IdRegistry.java:1-200](file://common/src/api/java/dev/engine_room/flywheel/api/registry/IdRegistry.java#L1-L200)

## 性能考虑
- 实例化渲染
  - 使用 Instancer 批量提交绘制，减少 CPU-GPU 同步开销。
  - 合理设计 Layout，避免对齐浪费，提高缓存命中率。
  - 使用 InstanceWriter 增量更新，避免全量重建。
- 材质与着色器
  - 选择合适的 Material 预设，减少状态切换。
  - 启用必要的深度测试与写入掩码，减少过度绘制。
- 模型与网格
  - 复用 Mesh 与 IndexSequence，减少内存占用。
  - 使用合适的索引格式（无符号整数表示）平衡精度与带宽。
- 视觉系统
  - 使用 SectionTrackedVisual 自动管理区块级可视对象。
  - 使用 DynamicVisual 处理高频更新场景，避免每帧分配。
- 任务与注册表
  - 使用 TaskExecutor 并行执行独立任务，提升吞吐。
  - 使用 IdRegistry 统一管理资源 ID，避免重复创建。

## 故障排查指南
- 实例化渲染问题
  - 检查 Layout 是否与顶点数据匹配，步长与偏移是否正确。
  - 确认 InstanceWriter 写入的数据范围未越界。
  - 验证 InstanceHandle 的可见性与属性更新是否生效。
- 材质与着色器问题
  - 检查 Material 配置（深度测试、透明度、光照模式）是否符合预期。
  - 确认着色器编译与链接成功，查看错误日志。
- 模型与网格问题
  - 验证 Mesh 的顶点与索引数据完整性。
  - 检查 IndexSequence 的索引是否有效。
- 视觉系统问题
  - 确认 Visual 的生命周期方法（初始化、更新、绘制、销毁）正确实现。
  - 对于区块追踪型可视化，检查区块加载/卸载事件处理。
- 任务与注册表问题
  - 检查 TaskExecutor 的任务依赖与执行顺序。
  - 确认 IdRegistry 的 ID 唯一性与生命周期管理。
- **新增** 后端初始化问题
  - 确保所有后端在使用前已正确注册。
  - 检查 Backends.init() 的调用时机和参数配置。
  - 验证后端实现类的注册状态和可用性。

**章节来源**
- [Instancer.java:1-200](file://common/src/api/java/dev/engine_room/flywheel/api/instance/Instancer.java#L1-L200)
- [InstanceWriter.java:1-200](file://common/src/api/java/dev/engine_room/flywheel/api/instance/InstanceWriter.java#L1-L200)
- [InstanceHandle.java:1-200](file://common/src/api/java/dev/engine_room/flywheel/api/instance/InstanceHandle.java#L1-L200)
- [Material.java:1-200](file://common/src/api/java/dev/engine_room/flywheel/api/material/Material.java#L1-L200)
- [Model.java:1-200](file://common/src/api/java/dev/engine_room/flywheel/api/model/Model.java#L1-L200)
- [Visual.java:1-200](file://common/src/api/java/dev/engine_room/flywheel/api/visual/Visual.java#L1-L200)
- [TaskExecutor.java:1-200](file://common/src/api/java/dev/engine_room/flywheel/api/task/TaskExecutor.java#L1-L200)
- [IdRegistry.java:1-200](file://common/src/api/java/dev/engine_room/flywheel/api/registry/IdRegistry.java#L1-L200)
- [Backends.java:1-200](file://common/src/backend/java/dev/engine_room/flywheel/backend/Backends.java#L1-L200)

## 结论
Flywheel API 提供了完整的实例化渲染与可视化框架，涵盖后端抽象、引擎入口、布局与材质定义、模型与网格管理、以及丰富的可视化类型。通过合理使用 Instancer、InstanceWriter、InstanceHandle 与 Visual 体系，开发者可以高效构建高性能的渲染管线。遵循本文档的最佳实践与故障排查建议，可有效提升稳定性与性能。

**已更新** 随着 Minecraft 26.1.2 迁移的完成，API 更加简洁稳定，移除了对 RecyclingPoseStack 和 FlwLibLink.getPoseStack() 的依赖，同时增强了后端初始化的健壮性。

## 附录
- 常用枚举与类型
  - CardinalLightingMode：基础光照模式
  - Transparency：透明度模式
  - DepthTest：深度测试模式
  - WriteMask：写入掩码
  - FloatRepr、IntegerRepr、UnsignedIntegerRepr：数值表示
- 最佳实践
  - 优先使用 MaterialShaders 预设，减少配置复杂度。
  - 使用 LayoutBuilder 构建紧凑的顶点布局，避免对齐浪费。
  - 使用 SectionTrackedVisual 与 DynamicVisual 优化大规模场景。
  - 利用 TaskExecutor 并行执行独立任务，提升吞吐。
  - **新增** 确保后端在使用前正确注册，避免未注册后端导致的运行时错误。
  - **新增** 简化姿态栈管理，直接使用标准的 PoseStack 而非自定义实现。