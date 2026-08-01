# API参考文档

<cite>
**本文引用的文件**   
- [Flywheel.java](file://common/src/api/java/dev/engine_room/flywheel/api/Flywheel.java)
- [BackendManager.java](file://common/src/api/java/dev/engine_room/flywheel/api/backend/BackendManager.java)
- [Backend.java](file://common/src/api/java/dev/engine_room/flywheel/api/backend/Backend.java)
- [Engine.java](file://common/src/api/java/dev/engine_room/flywheel/api/backend/Engine.java)
- [RenderContext.java](file://common/src/api/java/dev/engine_room/flywheel/api/backend/RenderContext.java)
- [Instancer.java](file://common/src/api/java/dev/engine_room/flywheel/api/instance/Instancer.java)
- [Instance.java](file://common/src/api/java/dev/engine_room/flywheel/api/instance/Instance.java)
- [InstanceHandle.java](file://common/src/api/java/dev/engine_room/flywheel/api/instance/InstanceHandle.java)
- [InstanceType.java](file://common/src/api/java/dev/engine_room/flywheel/api/instance/InstanceType.java)
- [InstanceWriter.java](file://common/src/api/java/dev/engine_room/flywheel/api/instance/InstanceWriter.java)
- [InstancerProvider.java](file://common/src/api/java/dev/engine_room/flywheel/api/instance/InstancerProvider.java)
- [Layout.java](file://common/src/api/java/dev/engine_room/flywheel/api/layout/Layout.java)
- [LayoutBuilder.java](file://common/src/api/java/dev/engine_room/flywheel/api/layout/LayoutBuilder.java)
- [ArrayElementType.java](file://common/src/api/java/dev/engine_room/flywheel/api/layout/ArrayElementType.java)
- [ElementType.java](file://common/src/api/java/dev/engine_room/flywheel/api/layout/ElementType.java)
- [FloatRepr.java](file://common/src/api/java/dev/engine_room/flywheel/api/layout/FloatRepr.java)
- [IntegerRepr.java](file://common/src/api/java/dev/engine_room/flywheel/api/layout/IntegerRepr.java)
- [MatrixElementType.java](file://common/src/api/java/dev/engine_room/flywheel/api/layout/MatrixElementType.java)
- [ScalarElementType.java](file://common/src/api/java/dev/engine_room/flywheel/api/layout/ScalarElementType.java)
- [UnsignedIntegerRepr.java](file://common/src/api/java/dev/engine_room/flywheel/api/layout/UnsignedIntegerRepr.java)
- [ValueRepr.java](file://common/src/api/java/dev/engine_room/flywheel/api/layout/ValueRepr.java)
- [VectorElementType.java](file://common/src/api/java/dev/engine_room/flywheel/api/layout/VectorElementType.java)
- [Material.java](file://common/src/api/java/dev/engine_room/flywheel/api/material/Material.java)
- [MaterialShaders.java](file://common/src/api/java/dev/engine_room/flywheel/api/material/MaterialShaders.java)
- [CardinalLightingMode.java](file://common/src/api/java/dev/engine_room/flywheel/api/material/CardinalLightingMode.java)
- [CutoutShader.java](file://common/src/api/java/dev/engine_room/flywheel/api/material/CutoutShader.java)
- [DepthTest.java](file://common/src/api/java/dev/engine_room/flywheel/api/material/DepthTest.java)
- [FogShader.java](file://common/src/api/java/dev/engine_room/flywheel/api/material/FogShader.java)
- [LightShader.java](file://common/src/api/java/dev/engine_room/flywheel/api/material/LightShader.java)
- [Transparency.java](file://common/src/api/java/dev/engine_room/flywheel/api/material/Transparency.java)
- [WriteMask.java](file://common/src/api/java/dev/engine_room/flywheel/api/material/WriteMask.java)
- [Visual.java](file://common/src/api/java/dev/engine_room/flywheel/api/visual/Visual.java)
- [DynamicVisual.java](file://common/src/api/java/dev/engine_room/flywheel/api/visual/DynamicVisual.java)
- [TickableVisual.java](file://common/src/api/java/dev/engine_room/flywheel/api/visual/TickableVisual.java)
- [Effect.java](file://common/src/api/java/dev/engine_room/flywheel/api/visual/Effect.java)
- [EffectVisual.java](file://common/src/api/java/dev/engine_room/flywheel/api/visual/EffectVisual.java)
- [EntityVisual.java](file://common/src/api/java/dev/engine_room/flywheel/api/visual/EntityVisual.java)
- [BlockEntityVisual.java](file://common/src/api/java/dev/engine_room/flywheel/api/visual/BlockEntityVisual.java)
- [SectionTrackedVisual.java](file://common/src/api/java/dev/engine_room/flywheel/api/visual/SectionTrackedVisual.java)
- [LightUpdatedVisual.java](file://common/src/api/java/dev/engine_room/flywheel/api/visual/LightUpdatedVisual.java)
- [ShaderLightVisual.java](file://common/src/api/java/dev/engine_room/flywheel/api/visual/ShaderLightVisual.java)
- [DistanceUpdateLimiter.java](file://common/src/api/java/dev/engine_room/flywheel/api/visual/DistanceUpdateLimiter.java)
- [FlwApiLink.java](file://common/src/api/java/dev/engine_room/flywheel/api/internal/FlwApiLink.java)
- [DependencyInjection.java](file://common/src/api/java/dev/engine_room/flywheel/api/internal/DependencyInjection.java)
- [Model.java](file://common/src/api/java/dev/engine_room/flywheel/api/model/Model.java)
- [Mesh.java](file://common/src/api/java/dev/engine_room/flywheel/api/model/Mesh.java)
- [IndexSequence.java](file://common/src/api/java/dev/engine_room/flywheel/api/model/IndexSequence.java)
- [Plan.java](file://common/src/api/java/dev/engine_room/flywheel/api/task/Plan.java)
- [TaskExecutor.java](file://common/src/api/java/dev/engine_room/flywheel/api/task/TaskExecutor.java)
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
10. [附录](#附录)

## 简介
本参考文档面向使用 Flywheel API 的开发者，系统化梳理后端管理、实例化、可视化、材质系统与布局定义等公共接口。文档涵盖：
- 每个API的参数说明、返回值描述、调用顺序与错误处理模式
- 继承关系与方法调用时序
- 常见用法示例（以“代码片段路径”形式引用）
- 与其他组件的集成方式
- 版本兼容性与弃用提示（基于注解与注释）

## 项目结构
Flywheel API 采用分层与按功能域组织的方式：
- backend：后端抽象与引擎生命周期
- instance：实例化与批量绘制
- visual：可视化对象与更新管线
- material：材质与着色器配置
- layout：顶点布局定义与构建器
- model：模型与网格数据
- task：任务计划执行
- vertex：顶点列表操作
- registry：ID注册表
- internal：内部链接与依赖注入

```mermaid
graph TB
subgraph "后端与引擎"
Backend["Backend"]
Engine["Engine"]
RenderContext["RenderContext"]
BackendManager["BackendManager"]
end
subgraph "实例化系统"
Instancer["Instancer<I>"]
Instance["Instance"]
InstancerProvider["InstancerProvider"]
InstanceType["InstanceType<I>"]
InstanceHandle["InstanceHandle"]
InstanceWriter["InstanceWriter"]
end
subgraph "可视化系统"
Visual["Visual"]
DynamicVisual["DynamicVisual"]
TickableVisual["TickableVisual"]
EffectVisual["EffectVisual"]
EntityVisual["EntityVisual"]
BlockEntityVisual["BlockEntityVisual"]
SectionTrackedVisual["SectionTrackedVisual"]
LightUpdatedVisual["LightUpdatedVisual"]
ShaderLightVisual["ShaderLightVisual"]
DistanceUpdateLimiter["DistanceUpdateLimiter"]
end
subgraph "材质系统"
Material["Material"]
MaterialShaders["MaterialShaders"]
DepthTest["DepthTest"]
Transparency["Transparency"]
WriteMask["WriteMask"]
CardinalLightingMode["CardinalLightingMode"]
CutoutShader["CutoutShader"]
FogShader["FogShader"]
LightShader["LightShader"]
end
subgraph "布局定义"
Layout["Layout"]
LayoutBuilder["LayoutBuilder"]
ElementType["ElementType"]
ValueRepr["ValueRepr"]
FloatRepr["FloatRepr"]
IntegerRepr["IntegerRepr"]
UnsignedIntegerRepr["UnsignedIntegerRepr"]
ScalarElementType["ScalarElementType"]
VectorElementType["VectorElementType"]
MatrixElementType["MatrixElementType"]
ArrayElementType["ArrayElementType"]
end
subgraph "模型与任务"
Model["Model"]
Mesh["Mesh"]
IndexSequence["IndexSequence"]
Plan["Plan<T>"]
TaskExecutor["TaskExecutor"]
end
subgraph "顶点与注册表"
VertexList["VertexList"]
MutableVertexList["MutableVertexList"]
IdRegistry["IdRegistry<T>"]
end
Backend --> Engine
BackendManager --> Backend
InstancerProvider --> Instancer
Instancer --> Instance
Visual --> DynamicVisual
Visual --> TickableVisual
Material --> MaterialShaders
LayoutBuilder --> Layout
Model --> Mesh
Plan --> TaskExecutor
VertexList --> MutableVertexList
IdRegistry --> Backend
```

图表来源
- [Backend.java:1-32](file://common/src/api/java/dev/engine_room/flywheel/api/backend/Backend.java#L1-L32)
- [Engine.java:1-112](file://common/src/api/java/dev/engine_room/flywheel/api/backend/Engine.java#L1-L112)
- [BackendManager.java:1-28](file://common/src/api/java/dev/engine_room/flywheel/api/backend/BackendManager.java#L1-L28)
- [Instancer.java:1-58](file://common/src/api/java/dev/engine_room/flywheel/api/instance/Instancer.java#L1-L58)
- [Instance.java:1-20](file://common/src/api/java/dev/engine_room/flywheel/api/instance/Instance.java#L1-L20)
- [InstancerProvider.java:1-49](file://common/src/api/java/dev/engine_room/flywheel/api/instance/InstancerProvider.java#L1-L49)
- [Visual.java:1-26](file://common/src/api/java/dev/engine_room/flywheel/api/visual/Visual.java#L1-L26)
- [DynamicVisual.java:1-44](file://common/src/api/java/dev/engine_room/flywheel/api/visual/DynamicVisual.java#L1-L44)
- [TickableVisual.java:1-34](file://common/src/api/java/dev/engine_room/flywheel/api/visual/TickableVisual.java#L1-L34)
- [Material.java:1-103](file://common/src/api/java/dev/engine_room/flywheel/api/material/Material.java#L1-L103)
- [MaterialShaders.java:1-19](file://common/src/api/java/dev/engine_room/flywheel/api/material/MaterialShaders.java#L1-L19)
- [Layout.java:1-35](file://common/src/api/java/dev/engine_room/flywheel/api/layout/Layout.java#L1-L35)
- [LayoutBuilder.java:1-32](file://common/src/api/java/dev/engine_room/flywheel/api/layout/LayoutBuilder.java#L1-L32)
- [Model.java:1-200](file://common/src/api/java/dev/engine_room/flywheel/api/model/Model.java)
- [Mesh.java:1-200](file://common/src/api/java/dev/engine_room/flywheel/api/model/Mesh.java)
- [Plan.java:1-200](file://common/src/api/java/dev/engine_room/flywheel/api/task/Plan.java)
- [TaskExecutor.java:1-200](file://common/src/api/java/dev/engine_room/flywheel/api/task/TaskExecutor.java)
- [VertexList.java:1-200](file://common/src/api/java/dev/engine_room/flywheel/api/vertex/VertexList.java)
- [MutableVertexList.java:1-200](file://common/src/api/java/dev/engine_room/flywheel/api/vertex/MutableVertexList.java)
- [IdRegistry.java:1-200](file://common/src/api/java/dev/engine_room/flywheel/api/registry/IdRegistry.java)

章节来源
- [Flywheel.java:1-12](file://common/src/api/java/dev/engine_room/flywheel/api/Flywheel.java#L1-L12)

## 核心组件
本节概述各模块的核心职责与关键方法，便于快速定位API。

- 后端管理（BackendManager）
  - 获取当前后端、默认后端、关闭状态后端
  - 判断后端是否启用
- 后端抽象（Backend）
  - 创建引擎实例、优先级、支持性检查
- 引擎（Engine）
  - 创建帧计划、渲染上下文、更新渲染原点、光照区块、渲染与清理
- 实例化（Instancer/InstancerProvider）
  - 按类型与模型创建实例、批量创建、实例窃取
- 可视化（Visual家族）
  - 每帧/每tick更新、计划任务、距离限制器
- 材质（Material/MaterialShaders）
  - 纹理、深度测试、透明度、写掩码、光照模式、AO、着色器源标识
- 布局（Layout/LayoutBuilder）
  - 标量/向量/矩阵及其数组的定义与字节对齐

章节来源
- [BackendManager.java:1-28](file://common/src/api/java/dev/engine_room/flywheel/api/backend/BackendManager.java#L1-L28)
- [Backend.java:1-32](file://common/src/api/java/dev/engine_room/flywheel/api/backend/Backend.java#L1-L32)
- [Engine.java:1-112](file://common/src/api/java/dev/engine_room/flywheel/api/backend/Engine.java#L1-L112)
- [Instancer.java:1-58](file://common/src/api/java/dev/engine_room/flywheel/api/instance/Instancer.java#L1-L58)
- [InstancerProvider.java:1-49](file://common/src/api/java/dev/engine_room/flywheel/api/instance/InstancerProvider.java#L1-L49)
- [Visual.java:1-26](file://common/src/api/java/dev/engine_room/flywheel/api/visual/Visual.java#L1-L26)
- [DynamicVisual.java:1-44](file://common/src/api/java/dev/engine_room/flywheel/api/visual/DynamicVisual.java#L1-L44)
- [TickableVisual.java:1-34](file://common/src/api/java/dev/engine_room/flywheel/api/visual/TickableVisual.java#L1-L34)
- [Material.java:1-103](file://common/src/api/java/dev/engine_room/flywheel/api/material/Material.java#L1-L103)
- [MaterialShaders.java:1-19](file://common/src/api/java/dev/engine_room/flywheel/api/material/MaterialShaders.java#L1-L19)
- [Layout.java:1-35](file://common/src/api/java/dev/engine_room/flywheel/api/layout/Layout.java#L1-L35)
- [LayoutBuilder.java:1-32](file://common/src/api/java/dev/engine_room/flywheel/api/layout/LayoutBuilder.java#L1-L32)

## 架构总览
下图展示从后端选择到渲染的关键流程，以及可视化与实例化的交互。

```mermaid
sequenceDiagram
participant App as "应用"
participant BM as "BackendManager"
participant B as "Backend"
participant E as "Engine"
participant VC as "VisualizationContext"
participant V as "Visual(实现)"
participant IP as "InstancerProvider"
participant I as "Instancer<I>"
participant IN as "Instance"
App->>BM : currentBackend() / isBackendOn()
BM-->>App : Backend
App->>B : createEngine(level)
B-->>App : Engine
App->>E : createFramePlan()
App->>E : createVisualizationContext()
E-->>VC : VisualizationContext
VC-->>V : 初始化/注册
loop 每帧
App->>E : updateRenderOrigin(camera)
App->>V : planFrame()/planTick()
V->>IP : instancer(type, model, bias)
IP-->>V : Instancer<I>
V->>I : createInstance()/createInstances(arr)
V->>IN : setChanged()/setVisible()/delete()
App->>E : render(context)
App->>E : lightSections(sections)
App->>E : onLightUpdate(sectionPos, layer)
App->>E : renderCrumbling(context, list)
end
App->>E : delete()
```

图表来源
- [BackendManager.java:1-28](file://common/src/api/java/dev/engine_room/flywheel/api/backend/BackendManager.java#L1-L28)
- [Backend.java:1-32](file://common/src/api/java/dev/engine_room/flywheel/api/backend/Backend.java#L1-L32)
- [Engine.java:1-112](file://common/src/api/java/dev/engine_room/flywheel/api/backend/Engine.java#L1-L112)
- [InstancerProvider.java:1-49](file://common/src/api/java/dev/engine_room/flywheel/api/instance/InstancerProvider.java#L1-L49)
- [Instancer.java:1-58](file://common/src/api/java/dev/engine_room/flywheel/api/instance/Instancer.java#L1-L58)
- [Instance.java:1-20](file://common/src/api/java/dev/engine_room/flywheel/api/instance/Instance.java#L1-L20)
- [DynamicVisual.java:1-44](file://common/src/api/java/dev/engine_room/flywheel/api/visual/DynamicVisual.java#L1-L44)
- [TickableVisual.java:1-34](file://common/src/api/java/dev/engine_room/flywheel/api/visual/TickableVisual.java#L1-L34)

## 详细组件分析

### 后端管理（BackendManager）
- 作用：提供对当前后端、默认后端与关闭后端的访问；查询后端是否启用。
- 关键方法
  - currentBackend(): 返回当前生效的后端
  - isBackendOn(): 后端是否处于开启状态
  - offBackend(): 获取关闭状态后端
  - defaultBackend(): 获取默认后端
- 最佳实践
  - 启动时通过 defaultBackend() 确定首选后端，并在不可用时回退
  - 在渲染前校验 isBackendOn()，避免在无后端环境下执行渲染

章节来源
- [BackendManager.java:1-28](file://common/src/api/java/dev/engine_room/flywheel/api/backend/BackendManager.java#L1-L28)

### 后端抽象（Backend）
- 作用：定义后端能力与生命周期入口
- 关键方法
  - createEngine(LevelAccessor): 创建引擎实例
  - priority(): 后端优先级（越高越优先）
  - isSupported(): 环境支持性检查
- 兼容性
  - 使用 @BackendImplemented 标记实现类
  - 通过 FlwApiLink 进行ID注册与管理

章节来源
- [Backend.java:1-32](file://common/src/api/java/dev/engine_room/flywheel/api/backend/Backend.java#L1-L32)
- [FlwApiLink.java:1-49](file://common/src/api/java/dev/engine_room/flywheel/api/internal/FlwApiLink.java#L1-L49)

### 引擎（Engine）
- 作用：帧计划、渲染上下文、渲染原点控制、光照区块、渲染与资源释放
- 关键方法
  - createVisualizationContext(): 创建可视化上下文
  - createFramePlan(): 创建帧计划（在渲染开始前执行）
  - renderOrigin()/updateRenderOrigin(camera): 控制渲染原点，避免浮点精度问题
  - lightSections(LongSet)/onLightUpdate(...): 设置GPU光照请求与更新回调
  - render(RenderContext)/renderCrumbling(...): 主渲染与破碎覆盖渲染
  - delete(): 释放资源
- 调用顺序
  - 先创建帧计划并执行
  - 再调用 render，最后可选 renderCrumbling
- 线程保证
  - render/renderCrumbling/delete 保证在渲染线程执行

章节来源
- [Engine.java:1-112](file://common/src/api/java/dev/engine_room/flywheel/api/backend/Engine.java#L1-L112)

### 实例化系统（Instancer/InstancerProvider/Instance）
- 作用：高效批量实例化与绘制同一模型的多个副本
- 关键接口
  - InstancerProvider.instancer(type, model, bias): 获取实例化器（同帧相同参数返回同一实例）
  - Instancer.createInstance()/createInstances(arr): 创建单个或批量实例
  - Instancer.stealInstance(instance): 跨实例化器转移实例所有权（同后端安全）
  - Instance.type()/handle()/setChanged()/delete()/setVisible(visible)
- 渲染顺序
  - 同一 Instancer 内实例通常单次绘制调用
  - 通过 bias 控制不同 Instancer 间的绘制顺序（升序）
- 注意事项
  - 不要跨帧缓存 Instancer 引用
  - stealInstance 在不同后端间行为未定义

章节来源
- [InstancerProvider.java:1-49](file://common/src/api/java/dev/engine_room/flywheel/api/instance/InstancerProvider.java#L1-L49)
- [Instancer.java:1-58](file://common/src/api/java/dev/engine_room/flywheel/api/instance/Instancer.java#L1-L58)
- [Instance.java:1-20](file://common/src/api/java/dev/engine_room/flywheel/api/instance/Instance.java#L1-L20)

#### 类图：实例化相关
```mermaid
classDiagram
class InstancerProvider {
+instancer(type, model, bias) Instancer
}
class Instancer~I extends Instance~ {
+createInstance() I
+createInstances(arr) void
+stealInstance(instance) void
}
class Instance {
+type() InstanceType
+handle() InstanceHandle
+setChanged() void
+delete() void
+setVisible(visible) void
}
InstancerProvider --> Instancer : "创建"
Instancer --> Instance : "生成/管理"
```

图表来源
- [InstancerProvider.java:1-49](file://common/src/api/java/dev/engine_room/flywheel/api/instance/InstancerProvider.java#L1-L49)
- [Instancer.java:1-58](file://common/src/api/java/dev/engine_room/flywheel/api/instance/Instancer.java#L1-L58)
- [Instance.java:1-20](file://common/src/api/java/dev/engine_room/flywheel/api/instance/Instance.java#L1-L20)

### 可视化系统（Visual家族）
- 作用：为不同类型的可视对象提供更新钩子与计划任务
- 基接口
  - Visual.update(partialTick)/delete()
- 扩展接口
  - DynamicVisual.planFrame(): 每帧计划（可并行），提供 Camera、视锥体、partialTick、距离限制器
  - TickableVisual.planTick(): 每tick计划（可并行）
  - 其他专用类型：EffectVisual、EntityVisual、BlockEntityVisual、SectionTrackedVisual、LightUpdatedVisual、ShaderLightVisual
- 使用建议
  - 复杂CPU动画使用 DynamicVisual/TickableVisual
  - GPU动画优先在 shader 中参数化，减少CPU开销
  - 使用 DistanceUpdateLimiter 控制远距离更新频率

章节来源
- [Visual.java:1-26](file://common/src/api/java/dev/engine_room/flywheel/api/visual/Visual.java#L1-L26)
- [DynamicVisual.java:1-44](file://common/src/api/java/dev/engine_room/flywheel/api/visual/DynamicVisual.java#L1-L44)
- [TickableVisual.java:1-34](file://common/src/api/java/dev/engine_room/flywheel/api/visual/TickableVisual.java#L1-L34)

#### 序列图：可视化更新流程
```mermaid
sequenceDiagram
participant E as "Engine"
participant VC as "VisualizationContext"
participant DV as "DynamicVisual"
participant TV as "TickableVisual"
participant IP as "InstancerProvider"
participant I as "Instancer<I>"
participant IN as "Instance"
E->>VC : createVisualizationContext()
VC-->>DV : 初始化
loop 每帧
E->>DV : planFrame()
DV->>IP : instancer(type, model, bias)
IP-->>DV : Instancer<I>
DV->>I : createInstance()/createInstances()
DV->>IN : setChanged()/setVisible()
end
loop 每tick
E->>TV : planTick()
TV->>IP : instancer(...)
TV->>I : 更新实例
end
```

图表来源
- [Engine.java:1-112](file://common/src/api/java/dev/engine_room/flywheel/api/backend/Engine.java#L1-L112)
- [DynamicVisual.java:1-44](file://common/src/api/java/dev/engine_room/flywheel/api/visual/DynamicVisual.java#L1-L44)
- [TickableVisual.java:1-34](file://common/src/api/java/dev/engine_room/flywheel/api/visual/TickableVisual.java#L1-L34)
- [InstancerProvider.java:1-49](file://common/src/api/java/dev/engine_room/flywheel/api/instance/InstancerProvider.java#L1-L49)
- [Instancer.java:1-58](file://common/src/api/java/dev/engine_room/flywheel/api/instance/Instancer.java#L1-L58)
- [Instance.java:1-20](file://common/src/api/java/dev/engine_room/flywheel/api/instance/Instance.java#L1-L20)

### 材质系统（Material/MaterialShaders）
- 作用：定义渲染外观与状态（纹理、深度测试、透明度、写掩码、光照、AO、着色器源）
- 关键属性
  - shaders()/fog()/cutout()/light(): 着色器源标识
  - texture(): 纹理标识
  - blur()/mipmap()/backfaceCulling()/polygonOffset(): 采样与剔除
  - depthTest()/transparency()/writeMask(): 渲染状态
  - useOverlay()/useLight()/cardinalLightingMode()/ambientOcclusion(): 光照与混合
  - equals(other): 字段级相等比较
- 最佳实践
  - 合理设置 backfaceCulling 与 polygonOffset 避免Z-fighting
  - 使用 transparency 与 writeMask 控制半透明与通道写入
  - 使用 cardinalLightingMode 控制面片光照方向

章节来源
- [Material.java:1-103](file://common/src/api/java/dev/engine_room/flywheel/api/material/Material.java#L1-L103)
- [MaterialShaders.java:1-19](file://common/src/api/java/dev/engine_room/flywheel/api/material/MaterialShaders.java#L1-L19)

### 布局定义（Layout/LayoutBuilder）
- 作用：定义顶点缓冲布局（元素类型、大小、对齐、偏移）
- 关键接口
  - Layout.elements()/asMap()/byteSize()/byteAlignment()
  - Layout.Element.name()/type()/byteOffset()/paddedByteSize()/paddingByteSize()
  - LayoutBuilder.scalar/vector/matrix/.../build()
- 数据类型
  - ValueRepr/FloatRepr/IntegerRepr/UnsignedIntegerRepr
  - ScalarElementType/VectorElementType/MatrixElementType/ArrayElementType
- 使用建议
  - 尽量紧凑布局以减少带宽
  - 注意 padding 与 alignment 对GPU读取的影响

章节来源
- [Layout.java:1-35](file://common/src/api/java/dev/engine_room/flywheel/api/layout/Layout.java#L1-L35)
- [LayoutBuilder.java:1-32](file://common/src/api/java/dev/engine_room/flywheel/api/layout/LayoutBuilder.java#L1-L32)
- [ValueRepr.java:1-200](file://common/src/api/java/dev/engine_room/flywheel/api/layout/ValueRepr.java)
- [FloatRepr.java:1-200](file://common/src/api/java/dev/engine_room/flywheel/api/layout/FloatRepr.java)
- [IntegerRepr.java:1-200](file://common/src/api/java/dev/engine_room/flywheel/api/layout/IntegerRepr.java)
- [UnsignedIntegerRepr.java:1-200](file://common/src/api/java/dev/engine_room/flywheel/api/layout/UnsignedIntegerRepr.java)
- [ScalarElementType.java:1-200](file://common/src/api/java/dev/engine_room/flywheel/api/layout/ScalarElementType.java)
- [VectorElementType.java:1-200](file://common/src/api/java/dev/engine_room/flywheel/api/layout/VectorElementType.java)
- [MatrixElementType.java:1-200](file://common/src/api/java/dev/engine_room/flywheel/api/layout/MatrixElementType.java)
- [ArrayElementType.java:1-200](file://common/src/api/java/dev/engine_room/flywheel/api/layout/ArrayElementType.java)

#### 流程图：布局构建
```mermaid
flowchart TD
Start(["开始"]) --> Create["创建 LayoutBuilder"]
Create --> AddScalar["添加标量元素"]
Create --> AddVector["添加向量元素"]
Create --> AddMatrix["添加矩阵元素"]
Create --> AddArrays["添加数组元素"]
AddScalar --> Build["调用 build()"]
AddVector --> Build
AddMatrix --> Build
AddArrays --> Build
Build --> Result["得到 Layout<br/>包含元素列表与字节信息"]
Result --> End(["结束"])
```

图表来源
- [LayoutBuilder.java:1-32](file://common/src/api/java/dev/engine_room/flywheel/api/layout/LayoutBuilder.java#L1-L32)
- [Layout.java:1-35](file://common/src/api/java/dev/engine_room/flywheel/api/layout/Layout.java#L1-L35)

### 模型与顶点（Model/Mesh/VertexList）
- 作用：定义几何数据与索引序列，配合布局与实例化进行渲染
- 关键点
  - Model/Mesh 承载顶点与索引数据
  - IndexSequence 描述索引顺序
  - VertexList/MutableVertexList 用于构建与修改顶点数据

章节来源
- [Model.java:1-200](file://common/src/api/java/dev/engine_room/flywheel/api/model/Model.java)
- [Mesh.java:1-200](file://common/src/api/java/dev/engine_room/flywheel/api/model/Mesh.java)
- [IndexSequence.java:1-200](file://common/src/api/java/dev/engine_room/flywheel/api/model/IndexSequence.java)
- [VertexList.java:1-200](file://common/src/api/java/dev/engine_room/flywheel/api/vertex/VertexList.java)
- [MutableVertexList.java:1-200](file://common/src/api/java/dev/engine_room/flywheel/api/vertex/MutableVertexList.java)

### 任务计划（Plan/TaskExecutor）
- 作用：将可视化更新逻辑封装为可执行的计划，支持并行执行
- 关键点
  - Plan<T> 表示一个带上下文的计算任务
  - TaskExecutor 负责调度与执行

章节来源
- [Plan.java:1-200](file://common/src/api/java/dev/engine_room/flywheel/api/task/Plan.java)
- [TaskExecutor.java:1-200](file://common/src/api/java/dev/engine_room/flywheel/api/task/TaskExecutor.java)

### ID注册表（IdRegistry）
- 作用：为后端等可注册对象提供ID管理与查找
- 关键点
  - Backend.REGISTRY 由 FlwApiLink 创建
  - 支持按ID查找与注册

章节来源
- [IdRegistry.java:1-200](file://common/src/api/java/dev/engine_room/flywheel/api/registry/IdRegistry.java)
- [Backend.java:1-32](file://common/src/api/java/dev/engine_room/flywheel/api/backend/Backend.java#L1-L32)
- [FlwApiLink.java:1-49](file://common/src/api/java/dev/engine_room/flywheel/api/internal/FlwApiLink.java#L1-L49)

## 依赖关系分析
- 后端与引擎
  - BackendManager 通过 FlwApiLink 获取后端实例
  - Backend 负责创建 Engine，Engine 负责渲染生命周期
- 实例化与可视化
  - Visual 在 planFrame/planTick 中通过 InstancerProvider 获取 Instancer，进而创建/更新 Instance
- 材质与布局
  - Material 指定着色器与渲染状态；Layout 定义顶点布局，二者共同决定GPU输入格式
- 任务与执行
  - Plan 作为可视化更新的单位，由 TaskExecutor 调度执行

```mermaid
graph LR
BM["BackendManager"] --> FL["FlwApiLink"]
FL --> B["Backend"]
B --> E["Engine"]
E --> VC["VisualizationContext"]
VC --> V["Visual"]
V --> IP["InstancerProvider"]
IP --> I["Instancer"]
I --> IN["Instance"]
V --> M["Material"]
V --> L["Layout"]
V --> P["Plan"]
P --> TE["TaskExecutor"]
```

图表来源
- [BackendManager.java:1-28](file://common/src/api/java/dev/engine_room/flywheel/api/backend/BackendManager.java#L1-L28)
- [FlwApiLink.java:1-49](file://common/src/api/java/dev/engine_room/flywheel/api/internal/FlwApiLink.java#L1-L49)
- [Backend.java:1-32](file://common/src/api/java/dev/engine_room/flywheel/api/backend/Backend.java#L1-L32)
- [Engine.java:1-112](file://common/src/api/java/dev/engine_room/flywheel/api/backend/Engine.java#L1-L112)
- [InstancerProvider.java:1-49](file://common/src/api/java/dev/engine_room/flywheel/api/instance/InstancerProvider.java#L1-L49)
- [Instancer.java:1-58](file://common/src/api/java/dev/engine_room/flywheel/api/instance/Instancer.java#L1-L58)
- [Instance.java:1-20](file://common/src/api/java/dev/engine_room/flywheel/api/instance/Instance.java#L1-L20)
- [Material.java:1-103](file://common/src/api/java/dev/engine_room/flywheel/api/material/Material.java#L1-L103)
- [Layout.java:1-35](file://common/src/api/java/dev/engine_room/flywheel/api/layout/Layout.java#L1-L35)
- [Plan.java:1-200](file://common/src/api/java/dev/engine_room/flywheel/api/task/Plan.java)
- [TaskExecutor.java:1-200](file://common/src/api/java/dev/engine_room/flywheel/api/task/TaskExecutor.java)

## 性能考量
- 实例化
  - 使用 InstancerProvider 的同帧缓存特性，避免重复创建
  - 批量 createInstances 减少分配开销
  - 合理使用 bias 控制绘制顺序，减少状态切换
- 可视化
  - 复杂动画尽量在shader中参数化，降低CPU更新频率
  - 使用 DistanceUpdateLimiter 限制远距离对象的更新
- 材质与布局
  - 精简布局，减少padding与冗余字段
  - 合理设置 backfaceCulling 与 polygonOffset，避免过度绘制
- 任务执行
  - Plan 可并行执行，注意外部共享数据的同步

## 故障排查指南
- 后端不可用
  - 检查 isBackendOn() 与 Backend.isSupported()
  - 通过 defaultBackend() 与优先级策略回退
- 渲染异常
  - 确认 Engine.render 前已执行 createFramePlan 并完成任务
  - 检查 Material 的 depthTest/transparency/writeMask 配置
- 实例化问题
  - 确保 Instancer 不跨帧缓存
  - stealInstance 仅在同后端间使用
- 布局错误
  - 核对 byteAlignment 与 paddedByteSize
  - 验证元素名称与类型匹配

章节来源
- [BackendManager.java:1-28](file://common/src/api/java/dev/engine_room/flywheel/api/backend/BackendManager.java#L1-L28)
- [Backend.java:1-32](file://common/src/api/java/dev/engine_room/flywheel/api/backend/Backend.java#L1-L32)
- [Engine.java:1-112](file://common/src/api/java/dev/engine_room/flywheel/api/backend/Engine.java#L1-L112)
- [InstancerProvider.java:1-49](file://common/src/api/java/dev/engine_room/flywheel/api/instance/InstancerProvider.java#L1-L49)
- [Instancer.java:1-58](file://common/src/api/java/dev/engine_room/flywheel/api/instance/Instancer.java#L1-L58)
- [Material.java:1-103](file://common/src/api/java/dev/engine_room/flywheel/api/material/Material.java#L1-L103)
- [Layout.java:1-35](file://common/src/api/java/dev/engine_room/flywheel/api/layout/Layout.java#L1-L35)

## 结论
Flywheel API 提供了清晰的后端抽象、高效的实例化机制、灵活的可视化更新管线与完善的材质/布局定义。遵循本文档的调用顺序与最佳实践，可实现高性能、可扩展的自定义渲染内容。建议在开发过程中严格遵循线程与生命周期约束，并通过计划任务与距离限制优化性能。

## 附录
- 常用API组合示例（以“代码片段路径”形式）
  - 后端选择与引擎创建：[BackendManager.java:1-28](file://common/src/api/java/dev/engine_room/flywheel/api/backend/BackendManager.java#L1-L28), [Backend.java:1-32](file://common/src/api/java/dev/engine_room/flywheel/api/backend/Backend.java#L1-L32), [Engine.java:1-112](file://common/src/api/java/dev/engine_room/flywheel/api/backend/Engine.java#L1-L112)
  - 实例化与更新：[InstancerProvider.java:1-49](file://common/src/api/java/dev/engine_room/flywheel/api/instance/InstancerProvider.java#L1-L49), [Instancer.java:1-58](file://common/src/api/java/dev/engine_room/flywheel/api/instance/Instancer.java#L1-L58), [Instance.java:1-20](file://common/src/api/java/dev/engine_room/flywheel/api/instance/Instance.java#L1-L20)
  - 可视化更新：[DynamicVisual.java:1-44](file://common/src/api/java/dev/engine_room/flywheel/api/visual/DynamicVisual.java#L1-L44), [TickableVisual.java:1-34](file://common/src/api/java/dev/engine_room/flywheel/api/visual/TickableVisual.java#L1-L34)
  - 材质配置：[Material.java:1-103](file://common/src/api/java/dev/engine_room/flywheel/api/material/Material.java#L1-L103), [MaterialShaders.java:1-19](file://common/src/api/java/dev/engine_room/flywheel/api/material/MaterialShaders.java#L1-L19)
  - 布局构建：[LayoutBuilder.java:1-32](file://common/src/api/java/dev/engine_room/flywheel/api/layout/LayoutBuilder.java#L1-L32), [Layout.java:1-35](file://common/src/api/java/dev/engine_room/flywheel/api/layout/Layout.java#L1-L35)