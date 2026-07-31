# API 参考文档

<cite>
**本文引用的文件**   
- [Flywheel.java](file://common/src/api/java/dev/engine_room/flywheel/api/Flywheel.java)
- [Backend.java](file://common/src/api/java/dev/engine_room/flywheel/api/backend/Backend.java)
- [Engine.java](file://common/src/api/java/dev/engine_room/flywheel/api/backend/Engine.java)
- [RenderContext.java](file://common/src/api/java/dev/engine_room/flywheel/api/backend/RenderContext.java)
- [Instance.java](file://common/src/api/java/dev/engine_room/flywheel/api/instance/Instance.java)
- [Instancer.java](file://common/src/api/java/dev/engine_room/flywheel/api/instance/Instancer.java)
- [InstancerProvider.java](file://common/src/api/java/dev/engine_room/flywheel/api/instance/InstancerProvider.java)
- [InstanceHandle.java](file://common/src/api/java/dev/engine_room/flywheel/api/instance/InstanceHandle.java)
- [Visual.java](file://common/src/api/java/dev/engine_room/flywheel/api/visual/Visual.java)
- [DynamicVisual.java](file://common/src/api/java/dev/engine_room/flywheel/api/visual/DynamicVisual.java)
- [TickableVisual.java](file://common/src/api/java/dev/engine_room/flywheel/api/visual/TickableVisual.java)
- [Effect.java](file://common/src/api/java/dev/engine_room/flywheel/api/visual/Effect.java)
- [Material.java](file://common/src/api/java/dev/engine_room/flywheel/api/material/Material.java)
- [Layout.java](file://common/src/api/java/dev/engine_room/flywheel/api/layout/Layout.java)
- [LayoutBuilder.java](file://common/src/api/java/dev/engine_room/flywheel/api/layout/LayoutBuilder.java)
- [VisualizationContext.java](file://common/src/api/java/dev/engine_room/flywheel/api/visualization/VisualizationContext.java)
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
10. [附录：常见用法与示例路径](#附录常见用法与示例路径)

## 简介
本参考文档面向 Flywheel API 的使用者与集成者，系统化梳理后端接口、引擎生命周期、实例系统、可视化（Visual）体系、材质（Material）系统与布局（Layout）系统的公共 API。文档提供方法签名说明、参数与返回值含义、调用时序、错误处理策略、性能注意事项以及最佳实践，帮助读者以正确且高效的方式使用 Flywheel 进行渲染扩展。

## 项目结构
Flywheel 的 API 位于 common/src/api 下，按功能域划分为 backend、instance、visual、material、layout、visualization 等包。每个包暴露一组稳定的接口供上层模组或工具链使用。

```mermaid
graph TB
subgraph "API 根"
FW["Flywheel"]
end
subgraph "后端与引擎"
BE["Backend"]
ENG["Engine"]
RC["RenderContext"]
end
subgraph "实例系统"
INST["Instance"]
IH["InstanceHandle"]
INSTC["Instancer"]
INSP["InstancerProvider"]
end
subgraph "可视化"
VIS["Visual"]
DYN["DynamicVisual"]
TICK["TickableVisual"]
EFF["Effect"]
VCTX["VisualizationContext"]
end
subgraph "材质与布局"
MAT["Material"]
LYT["Layout"]
LYTB["LayoutBuilder"]
end
FW --> BE
BE --> ENG
ENG --> RC
ENG --> INSP
INSP --> INSTC
INSTC --> INST
INST --> IH
VCTX --> INSP
VIS --> DYN
VIS --> TICK
VIS --> EFF
ENG --> MAT
INSTC --> LYT
LYTB --> LYT
```

图表来源
- [Flywheel.java:1-12](file://common/src/api/java/dev/engine_room/flywheel/api/Flywheel.java#L1-L12)
- [Backend.java:1-32](file://common/src/api/java/dev/engine_room/flywheel/api/backend/Backend.java#L1-L32)
- [Engine.java:1-112](file://common/src/api/java/dev/engine_room/flywheel/api/backend/Engine.java#L1-L112)
- [RenderContext.java:1-27](file://common/src/api/java/dev/engine_room/flywheel/api/backend/RenderContext.java#L1-L27)
- [Instance.java:1-20](file://common/src/api/java/dev/engine_room/flywheel/api/instance/Instance.java#L1-L20)
- [InstanceHandle.java:1-15](file://common/src/api/java/dev/engine_room/flywheel/api/instance/InstanceHandle.java#L1-L15)
- [Instancer.java:1-58](file://common/src/api/java/dev/engine_room/flywheel/api/instance/Instancer.java#L1-L58)
- [InstancerProvider.java:1-49](file://common/src/api/java/dev/engine_room/flywheel/api/instance/InstancerProvider.java#L1-L49)
- [Visual.java:1-26](file://common/src/api/java/dev/engine_room/flywheel/api/visual/Visual.java#L1-L26)
- [DynamicVisual.java:1-44](file://common/src/api/java/dev/engine_room/flywheel/api/visual/DynamicVisual.java#L1-L44)
- [TickableVisual.java:1-34](file://common/src/api/java/dev/engine_room/flywheel/api/visual/TickableVisual.java#L1-L34)
- [Effect.java:1-22](file://common/src/api/java/dev/engine_room/flywheel/api/visual/Effect.java#L1-L22)
- [Material.java:1-103](file://common/src/api/java/dev/engine_room/flywheel/api/material/Material.java#L1-L103)
- [Layout.java:1-35](file://common/src/api/java/dev/engine_room/flywheel/api/layout/Layout.java#L1-L35)
- [LayoutBuilder.java:1-32](file://common/src/api/java/dev/engine_room/flywheel/api/layout/LayoutBuilder.java#L1-L32)
- [VisualizationContext.java:1-40](file://common/src/api/java/dev/engine_room/flywheel/api/visualization/VisualizationContext.java#L1-L40)

章节来源
- [Flywheel.java:1-12](file://common/src/api/java/dev/engine_room/flywheel/api/Flywheel.java#L1-L12)

## 核心组件
本节概述 Backend、Engine、RenderContext、Instance 系统、Visual 体系、Material 与 Layout 的核心职责与交互方式。

- Backend：后端抽象，负责创建 Engine 实例、声明优先级与可用性。
- Engine：渲染引擎，负责帧计划、渲染入口、碎块覆盖渲染、资源释放等。
- RenderContext：渲染上下文，提供渲染器、层级、缓冲、矩阵与相机信息。
- Instance 系统：通过 InstancerProvider 获取 Instancer，创建并管理多个 Instance 副本；InstanceHandle 用于变更标记、删除与可见性控制。
- Visual 体系：基础 Visual 定义更新与销毁；DynamicVisual 提供每帧并行计划；TickableVisual 提供每 tick 计划；Effect 为无实体效果。
- Material：描述着色器、纹理、混合、深度测试、光照等材质属性。
- Layout：描述顶点/实例布局元素集合，配合 LayoutBuilder 构建。

章节来源
- [Backend.java:1-32](file://common/src/api/java/dev/engine_room/flywheel/api/backend/Backend.java#L1-L32)
- [Engine.java:1-112](file://common/src/api/java/dev/engine_room/flywheel/api/backend/Engine.java#L1-L112)
- [RenderContext.java:1-27](file://common/src/api/java/dev/engine_room/flywheel/api/backend/RenderContext.java#L1-L27)
- [Instance.java:1-20](file://common/src/api/java/dev/engine_room/flywheel/api/instance/Instance.java#L1-L20)
- [Instancer.java:1-58](file://common/src/api/java/dev/engine_room/flywheel/api/instance/Instancer.java#L1-L58)
- [InstancerProvider.java:1-49](file://common/src/api/java/dev/engine_room/flywheel/api/instance/InstancerProvider.java#L1-L49)
- [InstanceHandle.java:1-15](file://common/src/api/java/dev/engine_room/flywheel/api/instance/InstanceHandle.java#L1-L15)
- [Visual.java:1-26](file://common/src/api/java/dev/engine_room/flywheel/api/visual/Visual.java#L1-L26)
- [DynamicVisual.java:1-44](file://common/src/api/java/dev/engine_room/flywheel/api/visual/DynamicVisual.java#L1-L44)
- [TickableVisual.java:1-34](file://common/src/api/java/dev/engine_room/flywheel/api/visual/TickableVisual.java#L1-L34)
- [Effect.java:1-22](file://common/src/api/java/dev/engine_room/flywheel/api/visual/Effect.java#L1-L22)
- [Material.java:1-103](file://common/src/api/java/dev/engine_room/flywheel/api/material/Material.java#L1-L103)
- [Layout.java:1-35](file://common/src/api/java/dev/engine_room/flywheel/api/layout/Layout.java#L1-L35)
- [LayoutBuilder.java:1-32](file://common/src/api/java/dev/engine_room/flywheel/api/layout/LayoutBuilder.java#L1-L32)

## 架构总览
下图展示从后端到引擎、再到实例与可视化的关键调用路径。

```mermaid
sequenceDiagram
participant App as "应用/模组"
participant BE as "Backend"
participant ENG as "Engine"
participant RC as "RenderContext"
participant INSP as "InstancerProvider"
participant INSTC as "Instancer"
participant INST as "Instance"
participant VIS as "Visual"
App->>BE : "选择并初始化后端"
BE-->>App : "createEngine(level)"
App->>ENG : "createFramePlan()"
ENG-->>App : "Plan<RenderContext>"
App->>ENG : "render(context)"
ENG->>RC : "访问渲染上下文"
App->>INSP : "instancer(type, model, bias)"
INSP-->>App : "Instancer<I>"
App->>INSTC : "createInstance()"
INSTC-->>App : "Instance"
App->>VIS : "update(partialTick)"
Note over VIS,ENG : "Visual 在帧内按需更新实例状态"
```

图表来源
- [Backend.java:1-32](file://common/src/api/java/dev/engine_room/flywheel/api/backend/Backend.java#L1-L32)
- [Engine.java:1-112](file://common/src/api/java/dev/engine_room/flywheel/api/backend/Engine.java#L1-L112)
- [RenderContext.java:1-27](file://common/src/api/java/dev/engine_room/flywheel/api/backend/RenderContext.java#L1-L27)
- [InstancerProvider.java:1-49](file://common/src/api/java/dev/engine_room/flywheel/api/instance/InstancerProvider.java#L1-L49)
- [Instancer.java:1-58](file://common/src/api/java/dev/engine_room/flywheel/api/instance/Instancer.java#L1-L58)
- [Instance.java:1-20](file://common/src/api/java/dev/engine_room/flywheel/api/instance/Instance.java#L1-L20)
- [Visual.java:1-26](file://common/src/api/java/dev/engine_room/flywheel/api/visual/Visual.java#L1-L26)

## 详细组件分析

### Backend 接口
- 职责：声明后端能力、优先级与可用性，并提供 Engine 工厂方法。
- 关键方法
  - createEngine(LevelAccessor level)：创建引擎实例。
  - priority()：返回后端优先级，启动时选择最高优先且可用的后端作为默认。
  - isSupported()：检测当前环境是否支持该后端。
- 设计要点
  - REGISTRY：后端注册表，由内部链接创建。
  - 优先级机制确保回退到次优后端。

章节来源
- [Backend.java:1-32](file://common/src/api/java/dev/engine_room/flywheel/api/backend/Backend.java#L1-L32)

### Engine 接口
- 职责：帧计划、渲染入口、碎块覆盖渲染、资源清理、光照区块管理等。
- 关键方法
  - createVisualizationContext()：创建可视化上下文。
  - createFramePlan()：创建帧计划，在关卡渲染开始后、render 前执行。
  - renderOrigin()/updateRenderOrigin(camera)：维护渲染原点，避免高精度坐标问题。
  - lightSections(sections)/onLightUpdate(sectionPos, layer)：GPU 光照请求与更新回调。
  - render(RenderContext context)：渲染所有实例的主入口。
  - renderCrumbling(RenderContext context, List<CrumblingBlock>)：碎块覆盖渲染。
  - delete()：释放资源。
- CrumblingBlock 子接口
  - pos()/progress()/instances()：碎块位置、动画进度与关联实例列表。

章节来源
- [Engine.java:1-112](file://common/src/api/java/dev/engine_room/flywheel/api/backend/Engine.java#L1-L112)

### RenderContext 接口
- 职责：提供渲染期所需的基础数据。
- 关键方法
  - renderer()/level()/buffers()：渲染器、层级、缓冲对象。
  - modelView()/projection()/viewProjection()：矩阵。
  - camera()/partialTick()：相机与插值时间。

章节来源
- [RenderContext.java:1-27](file://common/src/api/java/dev/engine_room/flywheel/api/backend/RenderContext.java#L1-L27)

### Instance 系统
- Instance
  - type()/handle()：实例类型与句柄。
  - setChanged()/delete()/setVisible(visible)：变更标记、删除、可见性（默认委托给 handle）。
- InstanceHandle
  - setChanged()/setDeleted()/setVisible(visible)/isVisible()：底层句柄操作。
- Instancer<I extends Instance>
  - createInstance()/createInstances(arr)/stealInstance(instance)：创建实例、批量填充、跨 instancer 转移。
- InstancerProvider
  - instancer(type, model, bias)/instancer(type, model)：按类型与模型获取 Instancer，支持渲染顺序偏置。
  - 注意：同一帧相同参数返回相同实例；不可跨帧缓存。

```mermaid
classDiagram
class Instance {
+type()
+handle()
+setChanged()
+delete()
+setVisible(visible)
}
class InstanceHandle {
+setChanged()
+setDeleted()
+setVisible(visible)
+isVisible()
}
class Instancer_I_ {
+createInstance() I
+createInstances(arr)
+stealInstance(instance)
}
class InstancerProvider {
+instancer(type, model, bias) Instancer
+instancer(type, model) Instancer
}
Instance --> InstanceHandle : "持有"
Instancer_I_ --> Instance : "创建"
InstancerProvider --> Instancer_I_ : "提供"
```

图表来源
- [Instance.java:1-20](file://common/src/api/java/dev/engine_room/flywheel/api/instance/Instance.java#L1-L20)
- [InstanceHandle.java:1-15](file://common/src/api/java/dev/engine_room/flywheel/api/instance/InstanceHandle.java#L1-L15)
- [Instancer.java:1-58](file://common/src/api/java/dev/engine_room/flywheel/api/instance/Instancer.java#L1-L58)
- [InstancerProvider.java:1-49](file://common/src/api/java/dev/engine_room/flywheel/api/instance/InstancerProvider.java#L1-L49)

章节来源
- [Instance.java:1-20](file://common/src/api/java/dev/engine_room/flywheel/api/instance/Instance.java#L1-L20)
- [InstanceHandle.java:1-15](file://common/src/api/java/dev/engine_room/flywheel/api/instance/InstanceHandle.java#L1-L15)
- [Instancer.java:1-58](file://common/src/api/java/dev/engine_room/flywheel/api/instance/Instancer.java#L1-L58)
- [InstancerProvider.java:1-49](file://common/src/api/java/dev/engine_room/flywheel/api/instance/InstancerProvider.java#L1-L49)

### Visual 体系
- Visual：通用可视化基类，提供 update(partialTick) 与 delete。
- DynamicVisual：每帧计划 planFrame(Context)，适合 GPU 动画或复杂 CPU 驱动逻辑；Context 包含相机、视锥、partialTick 与距离更新限制器。
- TickableVisual：每 tick 计划 planTick(Context)，适合逐 tick 的状态更新。
- Effect：非实体效果，提供 visualize(ctx, partialTick) 生成 EffectVisual。

```mermaid
classDiagram
class Visual {
+update(partialTick)
+delete()
}
class DynamicVisual {
+planFrame() Plan~Context~
}
class TickableVisual {
+planTick() Plan~Context~
}
class Effect {
+level() LevelAccessor
+visualize(ctx, partialTick) EffectVisual
}
Visual <|-- DynamicVisual
Visual <|-- TickableVisual
Effect ..> VisualizationContext : "使用"
```

图表来源
- [Visual.java:1-26](file://common/src/api/java/dev/engine_room/flywheel/api/visual/Visual.java#L1-L26)
- [DynamicVisual.java:1-44](file://common/src/api/java/dev/engine_room/flywheel/api/visual/DynamicVisual.java#L1-L44)
- [TickableVisual.java:1-34](file://common/src/api/java/dev/engine_room/flywheel/api/visual/TickableVisual.java#L1-L34)
- [Effect.java:1-22](file://common/src/api/java/dev/engine_room/flywheel/api/visual/Effect.java#L1-L22)

章节来源
- [Visual.java:1-26](file://common/src/api/java/dev/engine_room/flywheel/api/visual/Visual.java#L1-L26)
- [DynamicVisual.java:1-44](file://common/src/api/java/dev/engine_room/flywheel/api/visual/DynamicVisual.java#L1-L44)
- [TickableVisual.java:1-34](file://common/src/api/java/dev/engine_room/flywheel/api/visual/TickableVisual.java#L1-L34)
- [Effect.java:1-22](file://common/src/api/java/dev/engine_room/flywheel/api/visual/Effect.java#L1-L22)

### Material 系统
- Material：描述材质属性，包括着色器、纹理、模糊、mipmap、背面剔除、多边形偏移、深度测试、透明度、写入掩码、叠加层、光照与法线光照模式、环境光遮蔽等。
- 重要方法
  - shaders()/fog()/cutout()/light()：着色器与片段/遮罩/光照源。
  - texture()/blur()/mipmap()/backfaceCulling()/polygonOffset()：纹理与采样设置。
  - depthTest()/transparency()/writeMask()/useOverlay()/useLight()/cardinalLightingMode()/ambientOcclusion()：渲染状态。
  - equals(other)：字段级相等比较。

章节来源
- [Material.java:1-103](file://common/src/api/java/dev/engine_room/flywheel/api/material/Material.java#L1-L103)

### 布局系统（Layout）
- Layout：描述元素集合与字节布局，包含元素列表、映射、字节大小与对齐。
- Element：元素名称、类型、偏移、填充大小等。
- LayoutBuilder：构建布局，支持标量、向量、矩阵及其数组，最终 build() 产出 Layout。

```mermaid
flowchart TD
Start(["开始"]) --> AddScalar["添加标量元素"]
AddScalar --> AddVector["添加向量元素"]
AddVector --> AddMatrix["添加矩阵元素"]
AddMatrix --> AddArrays["添加数组变体"]
AddArrays --> Build["build() 构建 Layout"]
Build --> End(["结束"])
```

图表来源
- [Layout.java:1-35](file://common/src/api/java/dev/engine_room/flywheel/api/layout/Layout.java#L1-L35)
- [LayoutBuilder.java:1-32](file://common/src/api/java/dev/engine_room/flywheel/api/layout/LayoutBuilder.java#L1-L32)

章节来源
- [Layout.java:1-35](file://common/src/api/java/dev/engine_room/flywheel/api/layout/Layout.java#L1-L35)
- [LayoutBuilder.java:1-32](file://common/src/api/java/dev/engine_room/flywheel/api/layout/LayoutBuilder.java#L1-L32)

### 可视化上下文（VisualizationContext）
- 职责：为 Visual 创建提供 InstancerProvider、渲染原点与嵌入组合能力。
- 关键方法
  - instancerProvider()：获取实例提供者。
  - renderOrigin()：世界渲染原点，用于校正视觉位置。
  - createEmbedding(renderOrigin)：创建可组合的嵌入对象。

章节来源
- [VisualizationContext.java:1-40](file://common/src/api/java/dev/engine_room/flywheel/api/visualization/VisualizationContext.java#L1-L40)

## 依赖关系分析
- Backend 依赖 IdRegistry（通过内部链接创建），Engine 依赖 RenderContext、Plan、VisualizationContext 等。
- InstancerProvider 依赖 Model 与 InstanceType，返回 Instancer。
- Visual 体系通过 Plan 与 Context 解耦更新逻辑，避免直接耦合渲染线程。
- Material 与 Layout 为渲染管线提供数据与状态配置。

```mermaid
graph LR
BE["Backend"] --> REG["IdRegistry"]
BE --> ENG["Engine"]
ENG --> RC["RenderContext"]
ENG --> PLAN["Plan<RenderContext>"]
ENG --> VC["VisualizationContext"]
VC --> INSP["InstancerProvider"]
INSP --> INSTC["Instancer"]
INSTC --> INST["Instance"]
INST --> IH["InstanceHandle"]
ENG --> MAT["Material"]
INSTC --> LYT["Layout"]
```

图表来源
- [Backend.java:1-32](file://common/src/api/java/dev/engine_room/flywheel/api/backend/Backend.java#L1-L32)
- [Engine.java:1-112](file://common/src/api/java/dev/engine_room/flywheel/api/backend/Engine.java#L1-L112)
- [InstancerProvider.java:1-49](file://common/src/api/java/dev/engine_room/flywheel/api/instance/InstancerProvider.java#L1-L49)
- [Instancer.java:1-58](file://common/src/api/java/dev/engine_room/flywheel/api/instance/Instancer.java#L1-L58)
- [Instance.java:1-20](file://common/src/api/java/dev/engine_room/flywheel/api/instance/Instance.java#L1-L20)
- [InstanceHandle.java:1-15](file://common/src/api/java/dev/engine_room/flywheel/api/instance/InstanceHandle.java#L1-L15)
- [Material.java:1-103](file://common/src/api/java/dev/engine_room/flywheel/api/material/Material.java#L1-L103)
- [Layout.java:1-35](file://common/src/api/java/dev/engine_room/flywheel/api/layout/Layout.java#L1-L35)

章节来源
- [Backend.java:1-32](file://common/src/api/java/dev/engine_room/flywheel/api/backend/Backend.java#L1-L32)
- [Engine.java:1-112](file://common/src/api/java/dev/engine_room/flywheel/api/backend/Engine.java#L1-L112)
- [InstancerProvider.java:1-49](file://common/src/api/java/dev/engine_room/flywheel/api/instance/InstancerProvider.java#L1-L49)
- [Instancer.java:1-58](file://common/src/api/java/dev/engine_room/flywheel/api/instance/Instancer.java#L1-L58)
- [Instance.java:1-20](file://common/src/api/java/dev/engine_room/flywheel/api/instance/Instance.java#L1-L20)
- [InstanceHandle.java:1-15](file://common/src/api/java/dev/engine_room/flywheel/api/instance/InstanceHandle.java#L1-L15)
- [Material.java:1-103](file://common/src/api/java/dev/engine_room/flywheel/api/material/Material.java#L1-L103)
- [Layout.java:1-35](file://common/src/api/java/dev/engine_room/flywheel/api/layout/Layout.java#L1-L35)

## 性能考虑
- 帧计划与并行更新
  - 使用 Engine.createFramePlan() 将准备逻辑放入计划中，避免阻塞渲染主线程。
  - DynamicVisual.planFrame() 允许并行化，需自行保证外部可变状态的同步。
- 实例批渲染
  - 同一 Instancer 内的实例通常在一个绘制调用中完成，合理组织 Instancer 可减少 draw call。
  - 使用 bias 控制不同 Instancer 之间的渲染顺序，实现叠加或遮挡效果。
- 渲染原点
  - 通过 Engine.updateRenderOrigin(camera) 保持渲染原点在相机附近，避免浮点精度问题。
- 材质与布局
  - 复用 Material 与 Layout，减少重复创建开销；利用 equals 判断等价性以避免冗余。
- 可见性与变更标记
  - 仅在必要时调用 setChanged()，避免频繁刷新；合理使用 setVisible(false) 隐藏不需要的实例。

[本节为通用指导，无需特定文件引用]

## 故障排查指南
- 后端不可用
  - 检查 Backend.isSupported()；若失败，系统将回退至较低优先级后端。
- 渲染异常或崩溃
  - 确认 RenderContext 仅在渲染线程访问；确保矩阵与缓冲对象有效。
- 实例未更新或未显示
  - 检查 Instance.setChanged() 是否被调用；确认 InstanceHandle.isVisible() 状态。
- 光照更新无效
  - 确保 Engine.lightSections() 与 onLightUpdate() 被正确调用。
- 资源泄漏
  - 在 Visual.delete() 与 Engine.delete() 中释放所有分配的资源。

章节来源
- [Backend.java:1-32](file://common/src/api/java/dev/engine_room/flywheel/api/backend/Backend.java#L1-L32)
- [Engine.java:1-112](file://common/src/api/java/dev/engine_room/flywheel/api/backend/Engine.java#L1-L112)
- [RenderContext.java:1-27](file://common/src/api/java/dev/engine_room/flywheel/api/backend/RenderContext.java#L1-L27)
- [Instance.java:1-20](file://common/src/api/java/dev/engine_room/flywheel/api/instance/Instance.java#L1-L20)
- [InstanceHandle.java:1-15](file://common/src/api/java/dev/engine_room/flywheel/api/instance/InstanceHandle.java#L1-L15)
- [Visual.java:1-26](file://common/src/api/java/dev/engine_room/flywheel/api/visual/Visual.java#L1-L26)

## 结论
Flywheel API 通过清晰的接口分层与解耦设计，提供了高性能、可扩展的渲染基础设施。正确使用 Backend/Engine、Instance 系统与 Visual 体系，结合 Material 与 Layout 的配置，可实现稳定高效的自定义渲染流程。遵循性能与错误处理最佳实践，有助于获得更佳的运行体验与可维护性。

[本节为总结性内容，无需特定文件引用]

## 附录：常见用法与示例路径
- 创建后端与引擎
  - 参考：[Backend.java:1-32](file://common/src/api/java/dev/engine_room/flywheel/api/backend/Backend.java#L1-L32)、[Engine.java:1-112](file://common/src/api/java/dev/engine_room/flywheel/api/backend/Engine.java#L1-L112)
- 帧计划与渲染
  - 参考：[Engine.java:1-112](file://common/src/api/java/dev/engine_room/flywheel/api/backend/Engine.java#L1-L112)、[RenderContext.java:1-27](file://common/src/api/java/dev/engine_room/flywheel/api/backend/RenderContext.java#L1-L27)
- 实例创建与管理
  - 参考：[InstancerProvider.java:1-49](file://common/src/api/java/dev/engine_room/flywheel/api/instance/InstancerProvider.java#L1-L49)、[Instancer.java:1-58](file://common/src/api/java/dev/engine_room/flywheel/api/instance/Instancer.java#L1-L58)、[Instance.java:1-20](file://common/src/api/java/dev/engine_room/flywheel/api/instance/Instance.java#L1-L20)、[InstanceHandle.java:1-15](file://common/src/api/java/dev/engine_room/flywheel/api/instance/InstanceHandle.java#L1-L15)
- 动态与定时更新
  - 参考：[DynamicVisual.java:1-44](file://common/src/api/java/dev/engine_room/flywheel/api/visual/DynamicVisual.java#L1-L44)、[TickableVisual.java:1-34](file://common/src/api/java/dev/engine_room/flywheel/api/visual/TickableVisual.java#L1-L34)
- 材质与布局构建
  - 参考：[Material.java:1-103](file://common/src/api/java/dev/engine_room/flywheel/api/material/Material.java#L1-L103)、[LayoutBuilder.java:1-32](file://common/src/api/java/dev/engine_room/flywheel/api/layout/LayoutBuilder.java#L1-L32)、[Layout.java:1-35](file://common/src/api/java/dev/engine_room/flywheel/api/layout/Layout.java#L1-L35)
- 可视化上下文与嵌入
  - 参考：[VisualizationContext.java:1-40](file://common/src/api/java/dev/engine_room/flywheel/api/visualization/VisualizationContext.java#L1-L40)

[本节为示例路径汇总，无需额外代码内容]