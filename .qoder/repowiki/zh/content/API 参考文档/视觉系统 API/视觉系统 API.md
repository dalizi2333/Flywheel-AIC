# 视觉系统 API

<cite>
**本文档引用的文件**   
- [Visual.java](file://common/src/api/java/dev/engine_room/flywheel/api/visual/Visual.java)
- [BlockEntityVisual.java](file://common/src/api/java/dev/engine_room/flywheel/api/visual/BlockEntityVisual.java)
- [EntityVisual.java](file://common/src/api/java/dev/engine_room/flywheel/api/visual/EntityVisual.java)
- [DynamicVisual.java](file://common/src/api/java/dev/engine_room/flywheel/api/visual/DynamicVisual.java)
- [TickableVisual.java](file://common/src/api/java/dev/engine_room/flywheel/api/visual/TickableVisual.java)
- [EffectVisual.java](file://common/src/api/java/dev/engine_room/flywheel/api/visual/EffectVisual.java)
- [SectionTrackedVisual.java](file://common/src/api/java/dev/engine_room/flywheel/api/visual/SectionTrackedVisual.java)
- [LightUpdatedVisual.java](file://common/src/api/java/dev/engine_room/flywheel/api/visual/LightUpdatedVisual.java)
- [ShaderLightVisual.java](file://common/src/api/java/dev/engine_room/flywheel/api/visual/ShaderLightVisual.java)
- [DistanceUpdateLimiter.java](file://common/src/api/java/dev/engine_room/flywheel/api/visual/DistanceUpdateLimiter.java)
- [VisualizationManager.java](file://common/src/api/java/dev/engine_room/flywheel/api/visualization/VisualizationManager.java)
- [VisualizationContext.java](file://common/src/api/java/dev/engine_room/flywheel/api/visualization/VisualizationContext.java)
- [VisualEmbedding.java](file://common/src/api/java/dev/engine_room/flywheel/api/visualization/VisualEmbedding.java)
- [VisualizerRegistry.java](file://common/src/api/java/dev/engine_room/flywheel/api/visualization/VisualizerRegistry.java)
- [BlockEntityVisualizer.java](file://common/src/api/java/dev/engine_room/flywheel/api/visualization/BlockEntityVisualizer.java)
- [EntityVisualizer.java](file://common/src/api/java/dev/engine_room/flywheel/api/visualization/EntityVisualizer.java)
- [VisualManagerImpl.java](file://common/src/main/java/dev/engine_room/flywheel/impl/visualization/VisualManagerImpl.java)
- [VisualizationEventHandler.java](file://common/src/main/java/dev/engine_room/flywheel/impl/visualization/VisualizationEventHandler.java)
- [BlockEntityStorage.java](file://common/src/main/java/dev/engine_room/flywheel/impl/visualization/storage/BlockEntityStorage.java)
- [EntityStorage.java](file://common/src/main/java/dev/engine_room/flywheel/impl/visualization/storage/EntityStorage.java)
- [EffectStorage.java](file://common/src/main/java/dev/engine_room/flywheel/impl/visualization/storage/EffectStorage.java)
- [SectionTracker.java](file://common/src/main/java/dev/engine_room/flywheel/impl/visualization/storage/SectionTracker.java)
- [LightUpdatedVisualStorage.java](file://common/src/main/java/dev/engine_room/flywheel/impl/visualization/storage/LightUpdatedVisualStorage.java)
- [ShaderLightVisualStorage.java](file://common/src/main/java/dev/engine_room/flywheel/impl/visualization/storage/ShaderLightVisualStorage.java)
- [TickableVisualContextImpl.java](file://common/src/main/java/dev/engine_room/flywheel/impl/visual/TickableVisualContextImpl.java)
- [DynamicVisualContextImpl.java](file://common/src/main/java/dev/engine_room/flywheel/impl/visual/DynamicVisualContextImpl.java)
- [DistanceUpdateLimiterImpl.java](file://common/src/main/java/dev/engine_room/flywheel/impl/visual/DistanceUpdateLimiterImpl.java)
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
本文件为 Flywheel 视觉系统 API 的全面文档，聚焦 Visual 接口及其多种实现类的使用与生命周期管理。内容涵盖 BlockEntityVisual、EntityVisual、DynamicVisual 的应用场景与实现模式；TickableVisual 的定时更新机制；EffectVisual 的效果渲染；SectionTrackedVisual 的区块跟踪；LightUpdatedVisual 与 ShaderLightVisual 的光照响应机制。同时提供完整的代码示例路径，说明如何创建方块实体可视化、实体渲染、动态效果与粒子系统等，并给出生命周期管理、性能优化与资源清理策略，以及视觉系统与渲染管道的集成方式和事件处理机制。

## 项目结构
视觉系统 API 位于 common/src/api/java/dev/engine_room/flywheel/api/visual 与 visualization 两个包中：
- api/visual：定义各类视觉抽象与实现（如 BlockEntityVisual、EntityVisual、DynamicVisual、TickableVisual、EffectVisual、SectionTrackedVisual、LightUpdatedVisual、ShaderLightVisual 等）。
- api/visualization：定义可视化管理器、上下文、嵌入与注册表等基础设施。
- impl/visualization 与 impl/visual：提供具体实现与存储、限流器、上下文实现等。

```mermaid
graph TB
subgraph "API: visual"
V["Visual"]
BEV["BlockEntityVisual"]
EV["EntityVisual"]
DV["DynamicVisual"]
TV["TickableVisual"]
EFX["EffectVisual"]
STV["SectionTrackedVisual"]
LUV["LightUpdatedVisual"]
SLV["ShaderLightVisual"]
end
subgraph "API: visualization"
VM["VisualizationManager"]
VC["VisualizationContext"]
VE["VisualEmbedding"]
VR["VisualizerRegistry"]
BEVi["BlockEntityVisualizer"]
EVi["EntityVisualizer"]
end
subgraph "Impl"
VMI["VisualManagerImpl"]
VEH["VisualizationEventHandler"]
BES["BlockEntityStorage"]
ES["EntityStorage"]
EFS["EffectStorage"]
STR["SectionTracker"]
LUS["LightUpdatedVisualStorage"]
SLS["ShaderLightVisualStorage"]
TVCI["TickableVisualContextImpl"]
DVCI["DynamicVisualContextImpl"]
DULI["DistanceUpdateLimiterImpl"]
end
V --> BEV
V --> EV
V --> DV
V --> TV
V --> EFX
V --> STV
V --> LUV
V --> SLV
VM --> V
VC --> VM
VE --> VM
VR --> VM
VMI --> VM
VEH --> VM
BES --> BEV
ES --> EV
EFS --> EFX
STR --> STV
LUS --> LUV
SLS --> SLV
TVCI --> TV
DVCI --> DV
DULI --> DV
```

图表来源
- [Visual.java](file://common/src/api/java/dev/engine_room/flywheel/api/visual/Visual.java)
- [BlockEntityVisual.java](file://common/src/api/java/dev/engine_room/flywheel/api/visual/BlockEntityVisual.java)
- [EntityVisual.java](file://common/src/api/java/dev/engine_room/flywheel/api/visual/EntityVisual.java)
- [DynamicVisual.java](file://common/src/api/java/dev/engine_room/flywheel/api/visual/DynamicVisual.java)
- [TickableVisual.java](file://common/src/api/java/dev/engine_room/flywheel/api/visual/TickableVisual.java)
- [EffectVisual.java](file://common/src/api/java/dev/engine_room/flywheel/api/visual/EffectVisual.java)
- [SectionTrackedVisual.java](file://common/src/api/java/dev/engine_room/flywheel/api/visual/SectionTrackedVisual.java)
- [LightUpdatedVisual.java](file://common/src/api/java/dev/engine_room/flywheel/api/visual/LightUpdatedVisual.java)
- [ShaderLightVisual.java](file://common/src/api/java/dev/engine_room/flywheel/api/visual/ShaderLightVisual.java)
- [VisualizationManager.java](file://common/src/api/java/dev/engine_room/flywheel/api/visualization/VisualizationManager.java)
- [VisualizationContext.java](file://common/src/api/java/dev/engine_room/flywheel/api/visualization/VisualizationContext.java)
- [VisualEmbedding.java](file://common/src/api/java/dev/engine_room/flywheel/api/visualization/VisualEmbedding.java)
- [VisualizerRegistry.java](file://common/src/api/java/dev/engine_room/flywheel/api/visualization/VisualizerRegistry.java)
- [BlockEntityVisualizer.java](file://common/src/api/java/dev/engine_room/flywheel/api/visualization/BlockEntityVisualizer.java)
- [EntityVisualizer.java](file://common/src/api/java/dev/engine_room/flywheel/api/visualization/EntityVisualizer.java)
- [VisualManagerImpl.java](file://common/src/main/java/dev/engine_room/flywheel/impl/visualization/VisualManagerImpl.java)
- [VisualizationEventHandler.java](file://common/src/main/java/dev/engine_room/flywheel/impl/visualization/VisualizationEventHandler.java)
- [BlockEntityStorage.java](file://common/src/main/java/dev/engine_room/flywheel/impl/visualization/storage/BlockEntityStorage.java)
- [EntityStorage.java](file://common/src/main/java/dev/engine_room/flywheel/impl/visualization/storage/EntityStorage.java)
- [EffectStorage.java](file://common/src/main/java/dev/engine_room/flywheel/impl/visualization/storage/EffectStorage.java)
- [SectionTracker.java](file://common/src/main/java/dev/engine_room/flywheel/impl/visualization/storage/SectionTracker.java)
- [LightUpdatedVisualStorage.java](file://common/src/main/java/dev/engine_room/flywheel/impl/visualization/storage/LightUpdatedVisualStorage.java)
- [ShaderLightVisualStorage.java](file://common/src/main/java/dev/engine_room/flywheel/impl/visualization/storage/ShaderLightVisualStorage.java)
- [TickableVisualContextImpl.java](file://common/src/main/java/dev/engine_room/flywheel/impl/visual/TickableVisualContextImpl.java)
- [DynamicVisualContextImpl.java](file://common/src/main/java/dev/engine_room/flywheel/impl/visual/DynamicVisualContextImpl.java)
- [DistanceUpdateLimiterImpl.java](file://common/src/main/java/dev/engine_room/flywheel/impl/visual/DistanceUpdateLimiterImpl.java)

章节来源
- [Visual.java](file://common/src/api/java/dev/engine_room/flywheel/api/visual/Visual.java)
- [VisualizationManager.java](file://common/src/api/java/dev/engine_room/flywheel/api/visualization/VisualizationManager.java)

## 核心组件
- Visual：所有视觉对象的统一抽象，定义了创建、更新、销毁等生命周期方法，以及与渲染上下文的交互点。
- BlockEntityVisual：用于方块实体的可视化，通常与方块实体位置、状态同步，支持按区块或距离进行可见性控制。
- EntityVisual：用于实体的可视化，绑定实体实例，随实体移动、旋转、缩放进行变换更新。
- DynamicVisual：通用动态视觉效果，适合粒子、特效、自定义动画等需要每帧更新的场景。
- TickableVisual：可定时的视觉对象，提供 tick 回调以周期性更新状态。
- EffectVisual：效果类视觉，常用于粒子、光晕、爆炸等一次性或持续效果。
- SectionTrackedVisual：区块跟踪视觉，基于区块加载/卸载自动启用/禁用更新与渲染。
- LightUpdatedVisual：光照变化时触发的视觉，用于对光照变化敏感的材质或着色器更新。
- ShaderLightVisual：着色器级光照视觉，将光照数据直接注入着色器以提升性能。

章节来源
- [BlockEntityVisual.java](file://common/src/api/java/dev/engine_room/flywheel/api/visual/BlockEntityVisual.java)
- [EntityVisual.java](file://common/src/api/java/dev/engine_room/flywheel/api/visual/EntityVisual.java)
- [DynamicVisual.java](file://common/src/api/java/dev/engine_room/flywheel/api/visual/DynamicVisual.java)
- [TickableVisual.java](file://common/src/api/java/dev/engine_room/flywheel/api/visual/TickableVisual.java)
- [EffectVisual.java](file://common/src/api/java/dev/engine_room/flywheel/api/visual/EffectVisual.java)
- [SectionTrackedVisual.java](file://common/src/api/java/dev/engine_room/flywheel/api/visual/SectionTrackedVisual.java)
- [LightUpdatedVisual.java](file://common/src/api/java/dev/engine_room/flywheel/api/visual/LightUpdatedVisual.java)
- [ShaderLightVisual.java](file://common/src/api/java/dev/engine_room/flywheel/api/visual/ShaderLightVisual.java)

## 架构总览
视觉系统通过 VisualizationManager 统一管理视觉对象的注册、更新与销毁。各类型 Visual 由对应的 Storage 或 Context 管理其生命周期与更新频率。事件处理器在区块加载、光照变化等时机触发相应逻辑。

```mermaid
sequenceDiagram
participant Client as "客户端调用方"
participant VM as "VisualizationManager"
participant REG as "VisualizerRegistry"
participant VIS as "Visual(具体实现)"
participant STORE as "Storage/Context"
participant RENDER as "渲染管道"
Client->>VM : "注册/创建 Visual"
VM->>REG : "查找对应 Visualizer"
REG-->>VM : "返回 Visualizer"
VM->>VIS : "初始化 Visual"
VM->>STORE : "加入存储/上下文"
Note over VM,STORE : "根据类型选择 BlockEntityStorage/EntityStorage/EffectStorage 等"
loop 每帧/定时
VM->>VIS : "更新(含距离限制/区块跟踪)"
VIS->>RENDER : "提交绘制命令"
end
Client->>VM : "销毁 Visual"
VM->>STORE : "移除存储/上下文"
VM->>VIS : "释放资源"
```

图表来源
- [VisualizationManager.java](file://common/src/api/java/dev/engine_room/flywheel/api/visualization/VisualizationManager.java)
- [VisualManagerImpl.java](file://common/src/main/java/dev/engine_room/flywheel/impl/visualization/VisualManagerImpl.java)
- [BlockEntityStorage.java](file://common/src/main/java/dev/engine_room/flywheel/impl/visualization/storage/BlockEntityStorage.java)
- [EntityStorage.java](file://common/src/main/java/dev/engine_room/flywheel/impl/visualization/storage/EntityStorage.java)
- [EffectStorage.java](file://common/src/main/java/dev/engine_room/flywheel/impl/visualization/storage/EffectStorage.java)

章节来源
- [VisualizationManager.java](file://common/src/api/java/dev/engine_room/flywheel/api/visualization/VisualizationManager.java)
- [VisualManagerImpl.java](file://common/src/main/java/dev/engine_room/flywheel/impl/visualization/VisualManagerImpl.java)

## 详细组件分析

### BlockEntityVisual 分析
- 应用场景：方块实体（如箱子、熔炉）的自定义渲染，需与方块实体坐标、方向、状态同步。
- 生命周期：创建时绑定方块实体，销毁时释放纹理/缓冲等资源；支持按区块加载状态启用/禁用更新。
- 更新机制：通常结合 DistanceUpdateLimiter 进行距离裁剪，减少远端方块实体的更新开销。
- 集成方式：通过 BlockEntityVisualizer 注册到 VisualizationManager，使用 VisualizationContext 获取渲染上下文。

```mermaid
classDiagram
class BlockEntityVisual {
+创建(方块实体)
+更新(帧时间)
+销毁()
-同步变换()
-提交绘制()
}
class BlockEntityStorage {
+添加(BlockEntityVisual)
+移除(BlockEntityVisual)
+更新(帧时间)
}
class DistanceUpdateLimiter {
+shouldUpdate(距离)
}
BlockEntityVisual --> BlockEntityStorage : "被存储"
BlockEntityVisual --> DistanceUpdateLimiter : "距离限制"
```

图表来源
- [BlockEntityVisual.java](file://common/src/api/java/dev/engine_room/flywheel/api/visual/BlockEntityVisual.java)
- [BlockEntityStorage.java](file://common/src/main/java/dev/engine_room/flywheel/impl/visualization/storage/BlockEntityStorage.java)
- [DistanceUpdateLimiter.java](file://common/src/api/java/dev/engine_room/flywheel/api/visual/DistanceUpdateLimiter.java)

章节来源
- [BlockEntityVisual.java](file://common/src/api/java/dev/engine_room/flywheel/api/visual/BlockEntityVisual.java)
- [BlockEntityStorage.java](file://common/src/main/java/dev/engine_room/flywheel/impl/visualization/storage/BlockEntityStorage.java)
- [DistanceUpdateLimiter.java](file://common/src/api/java/dev/engine_room/flywheel/api/visual/DistanceUpdateLimiter.java)

### EntityVisual 分析
- 应用场景：实体（生物、玩家、掉落物）的自定义渲染，需跟随实体的位移、旋转、缩放。
- 生命周期：创建时绑定实体 ID，销毁时解除绑定；支持按距离与视锥裁剪。
- 更新机制：每帧读取实体最新变换矩阵，必要时应用插值平滑。
- 集成方式：通过 EntityVisualizer 注册，使用 VisualizationContext 获取相机与投影信息。

```mermaid
sequenceDiagram
participant Client as "客户端"
participant VM as "VisualizationManager"
participant EV as "EntityVisual"
participant ES as "EntityStorage"
participant RENDER as "渲染管道"
Client->>VM : "创建 EntityVisual(实体ID)"
VM->>ES : "加入实体存储"
loop 每帧
ES->>EV : "更新(读取实体变换)"
EV->>RENDER : "提交绘制"
end
Client->>VM : "销毁 EntityVisual"
VM->>ES : "移除实体存储"
```

图表来源
- [EntityVisual.java](file://common/src/api/java/dev/engine_room/flywheel/api/visual/EntityVisual.java)
- [EntityStorage.java](file://common/src/main/java/dev/engine_room/flywheel/impl/visualization/storage/EntityStorage.java)
- [VisualizationManager.java](file://common/src/api/java/dev/engine_room/flywheel/api/visualization/VisualizationManager.java)

章节来源
- [EntityVisual.java](file://common/src/api/java/dev/engine_room/flywheel/api/visual/EntityVisual.java)
- [EntityStorage.java](file://common/src/main/java/dev/engine_room/flywheel/impl/visualization/storage/EntityStorage.java)

### DynamicVisual 分析
- 应用场景：粒子系统、特效、动态几何体等需要高频更新的视觉对象。
- 生命周期：创建时分配缓冲/纹理，销毁时释放；支持自定义更新频率与距离限制。
- 更新机制：每帧或按间隔更新顶点/颜色/透明度等属性，提交绘制。
- 集成方式：通过 VisualizationContext 获取渲染上下文，使用 Buffer/Texture 等后端资源。

```mermaid
flowchart TD
Start(["创建 DynamicVisual"]) --> Init["初始化资源(缓冲/纹理)"]
Init --> UpdateLoop{"是否达到更新间隔?"}
UpdateLoop --> |否| Wait["等待下一帧"]
UpdateLoop --> |是| Compute["计算新状态(位置/颜色/大小)"]
Compute --> Upload["上传至GPU缓冲"]
Upload --> Draw["提交绘制"]
Draw --> UpdateLoop
Wait --> UpdateLoop
Draw --> End(["销毁时释放资源"])
```

图表来源
- [DynamicVisual.java](file://common/src/api/java/dev/engine_room/flywheel/api/visual/DynamicVisual.java)
- [DynamicVisualContextImpl.java](file://common/src/main/java/dev/engine_room/flywheel/impl/visual/DynamicVisualContextImpl.java)
- [DistanceUpdateLimiterImpl.java](file://common/src/main/java/dev/engine_room/flywheel/impl/visual/DistanceUpdateLimiterImpl.java)

章节来源
- [DynamicVisual.java](file://common/src/api/java/dev/engine_room/flywheel/api/visual/DynamicVisual.java)
- [DynamicVisualContextImpl.java](file://common/src/main/java/dev/engine_room/flywheel/impl/visual/DynamicVisualContextImpl.java)
- [DistanceUpdateLimiterImpl.java](file://common/src/main/java/dev/engine_room/flywheel/impl/visual/DistanceUpdateLimiterImpl.java)

### TickableVisual 分析
- 应用场景：需要周期性更新的视觉对象（如计时器、动画循环）。
- 更新机制：提供 tick 回调，由 TickableVisualContextImpl 驱动；可按帧或固定时间步长更新。
- 生命周期：创建时注册到上下文，销毁时取消注册。

```mermaid
sequenceDiagram
participant TVC as "TickableVisualContextImpl"
participant TV as "TickableVisual"
participant RENDER as "渲染管道"
loop 每tick
TVC->>TV : "tick(deltaTime)"
TV->>RENDER : "按需提交绘制"
end
```

图表来源
- [TickableVisual.java](file://common/src/api/java/dev/engine_room/flywheel/api/visual/TickableVisual.java)
- [TickableVisualContextImpl.java](file://common/src/main/java/dev/engine_room/flywheel/impl/visual/TickableVisualContextImpl.java)

章节来源
- [TickableVisual.java](file://common/src/api/java/dev/engine_room/flywheel/api/visual/TickableVisual.java)
- [TickableVisualContextImpl.java](file://common/src/main/java/dev/engine_room/flywheel/impl/visual/TickableVisualContextImpl.java)

### EffectVisual 分析
- 应用场景：一次性或持续效果（爆炸、烟雾、光环），支持生命周期管理与淡入淡出。
- 更新机制：每帧更新效果进度、透明度、尺寸等属性，直至结束。
- 集成方式：EffectStorage 管理效果集合，按优先级与可见性排序提交绘制。

```mermaid
classDiagram
class EffectVisual {
+创建(效果参数)
+update(进度)
+isFinished()
+销毁()
}
class EffectStorage {
+add(EffectVisual)
+remove(EffectVisual)
+updateAll(帧时间)
+submitDraws()
}
EffectVisual --> EffectStorage : "被存储与管理"
```

图表来源
- [EffectVisual.java](file://common/src/api/java/dev/engine_room/flywheel/api/visual/EffectVisual.java)
- [EffectStorage.java](file://common/src/main/java/dev/engine_room/flywheel/impl/visualization/storage/EffectStorage.java)

章节来源
- [EffectVisual.java](file://common/src/api/java/dev/engine_room/flywheel/api/visual/EffectVisual.java)
- [EffectStorage.java](file://common/src/main/java/dev/engine_room/flywheel/impl/visualization/storage/EffectStorage.java)

### SectionTrackedVisual 分析
- 应用场景：区块级别的视觉对象，随区块加载/卸载自动启用/禁用更新与渲染。
- 更新机制：SectionTracker 监听区块事件，触发视觉对象的激活/停用。
- 生命周期：进入区块范围时创建或恢复，离开时暂停或销毁。

```mermaid
sequenceDiagram
participant STR as "SectionTracker"
participant STV as "SectionTrackedVisual"
participant VM as "VisualizationManager"
STR->>STV : "区块加载 -> 激活"
STV->>VM : "注册/恢复更新"
STR->>STV : "区块卸载 -> 停用"
STV->>VM : "暂停/销毁"
```

图表来源
- [SectionTrackedVisual.java](file://common/src/api/java/dev/engine_room/flywheel/api/visual/SectionTrackedVisual.java)
- [SectionTracker.java](file://common/src/main/java/dev/engine_room/flywheel/impl/visualization/storage/SectionTracker.java)

章节来源
- [SectionTrackedVisual.java](file://common/src/api/java/dev/engine_room/flywheel/api/visual/SectionTrackedVisual.java)
- [SectionTracker.java](file://common/src/main/java/dev/engine_room/flywheel/impl/visualization/storage/SectionTracker.java)

### LightUpdatedVisual 与 ShaderLightVisual 分析
- LightUpdatedVisual：光照变化时触发更新，适用于对光照敏感的材质或着色器。
- ShaderLightVisual：将光照数据直接注入着色器，减少 CPU-GPU 同步开销，提升性能。
- 集成方式：LightUpdatedVisualStorage 与 ShaderLightVisualStorage 分别管理两类视觉对象，并在光照事件发生时批量更新。

```mermaid
flowchart TD
A["光照变化事件"] --> B["LightUpdatedVisualStorage/ShaderLightVisualStorage 收集受影响视觉"]
B --> C["批量更新光照数据"]
C --> D["提交至着色器/材质"]
D --> E["渲染输出"]
```

图表来源
- [LightUpdatedVisual.java](file://common/src/api/java/dev/engine_room/flywheel/api/visual/LightUpdatedVisual.java)
- [ShaderLightVisual.java](file://common/src/api/java/dev/engine_room/flywheel/api/visual/ShaderLightVisual.java)
- [LightUpdatedVisualStorage.java](file://common/src/main/java/dev/engine_room/flywheel/impl/visualization/storage/LightUpdatedVisualStorage.java)
- [ShaderLightVisualStorage.java](file://common/src/main/java/dev/engine_room/flywheel/impl/visualization/storage/ShaderLightVisualStorage.java)

章节来源
- [LightUpdatedVisual.java](file://common/src/api/java/dev/engine_room/flywheel/api/visual/LightUpdatedVisual.java)
- [ShaderLightVisual.java](file://common/src/api/java/dev/engine_room/flywheel/api/visual/ShaderLightVisual.java)
- [LightUpdatedVisualStorage.java](file://common/src/main/java/dev/engine_room/flywheel/impl/visualization/storage/LightUpdatedVisualStorage.java)
- [ShaderLightVisualStorage.java](file://common/src/main/java/dev/engine_room/flywheel/impl/visualization/storage/ShaderLightVisualStorage.java)

### 概念总览
以下流程图展示视觉对象从创建到销毁的通用流程，不绑定具体文件：

```mermaid
flowchart TD
Create["创建 Visual"] --> Register["注册到 VisualizationManager"]
Register --> Update["每帧/定时更新"]
Update --> Render["提交绘制"]
Render --> Destroy["销毁并释放资源"]
```

[本图为概念流程，无需图表来源]

## 依赖关系分析
视觉系统依赖 VisualizationManager 作为中央协调者，各 Storage/Context 负责具体类型的生命周期管理。事件处理器在特定时机触发更新或状态变更。

```mermaid
graph TB
VM["VisualizationManager"] --> REG["VisualizerRegistry"]
VM --> VEH["VisualizationEventHandler"]
VM --> BES["BlockEntityStorage"]
VM --> ES["EntityStorage"]
VM --> EFS["EffectStorage"]
VM --> STR["SectionTracker"]
VM --> LUS["LightUpdatedVisualStorage"]
VM --> SLS["ShaderLightVisualStorage"]
VEH --> VM
BES --> VM
ES --> VM
EFS --> VM
STR --> VM
LUS --> VM
SLS --> VM
```

图表来源
- [VisualizationManager.java](file://common/src/api/java/dev/engine_room/flywheel/api/visualization/VisualizationManager.java)
- [VisualManagerImpl.java](file://common/src/main/java/dev/engine_room/flywheel/impl/visualization/VisualManagerImpl.java)
- [VisualizationEventHandler.java](file://common/src/main/java/dev/engine_room/flywheel/impl/visualization/VisualizationEventHandler.java)
- [BlockEntityStorage.java](file://common/src/main/java/dev/engine_room/flywheel/impl/visualization/storage/BlockEntityStorage.java)
- [EntityStorage.java](file://common/src/main/java/dev/engine_room/flywheel/impl/visualization/storage/EntityStorage.java)
- [EffectStorage.java](file://common/src/main/java/dev/engine_room/flywheel/impl/visualization/storage/EffectStorage.java)
- [SectionTracker.java](file://common/src/main/java/dev/engine_room/flywheel/impl/visualization/storage/SectionTracker.java)
- [LightUpdatedVisualStorage.java](file://common/src/main/java/dev/engine_room/flywheel/impl/visualization/storage/LightUpdatedVisualStorage.java)
- [ShaderLightVisualStorage.java](file://common/src/main/java/dev/engine_room/flywheel/impl/visualization/storage/ShaderLightVisualStorage.java)

章节来源
- [VisualizationManager.java](file://common/src/api/java/dev/engine_room/flywheel/api/visualization/VisualizationManager.java)
- [VisualManagerImpl.java](file://common/src/main/java/dev/engine_room/flywheel/impl/visualization/VisualManagerImpl.java)

## 性能考量
- 距离限制：使用 DistanceUpdateLimiter 对远端对象跳过更新，降低 CPU 负载。
- 区块跟踪：SectionTrackedVisual 仅在区块加载时更新，避免无效计算。
- 批量更新：LightUpdatedVisual 与 ShaderLightVisual 通过存储批量更新，减少 GPU-CPU 同步。
- 资源复用：DynamicVisual 应复用缓冲与纹理，避免频繁分配与释放。
- 更新频率：TickableVisual 可根据需求调整 tick 间隔，平衡精度与性能。

[本节为一般性指导，无需章节来源]

## 故障排查指南
- 常见问题：
  - 视觉对象未渲染：检查是否正确注册到 VisualizationManager，并确保未被距离限制或区块卸载禁用。
  - 更新异常：确认 TickableVisual 的 tick 回调是否被正确调用，DynamicVisual 的更新间隔是否合理。
  - 光照不生效：验证 LightUpdatedVisual 或 ShaderLightVisual 是否在光照事件中更新，着色器是否正确接收光照数据。
- 调试建议：
  - 使用 VisualizationContext 打印关键状态（位置、变换、可见性）。
  - 检查 Storage 中的对象列表，确保添加/移除逻辑正确。
  - 关注事件处理器日志，定位区块加载/卸载与光照变化事件。

章节来源
- [VisualizationEventHandler.java](file://common/src/main/java/dev/engine_room/flywheel/impl/visualization/VisualizationEventHandler.java)
- [BlockEntityStorage.java](file://common/src/main/java/dev/engine_room/flywheel/impl/visualization/storage/BlockEntityStorage.java)
- [EntityStorage.java](file://common/src/main/java/dev/engine_room/flywheel/impl/visualization/storage/EntityStorage.java)
- [EffectStorage.java](file://common/src/main/java/dev/engine_room/flywheel/impl/visualization/storage/EffectStorage.java)

## 结论
Flywheel 视觉系统通过统一的 Visual 抽象与灵活的实现类，提供了强大的可视化能力。借助 VisualizationManager、Storage/Context 与事件处理器，开发者可以高效地实现方块实体、实体、动态效果与粒子系统等复杂渲染需求。遵循生命周期管理、性能优化与资源清理策略，能够确保系统在大规模场景下的稳定与高性能。

[本节为总结，无需章节来源]

## 附录
- 完整代码示例路径（按类型分类）：
  - 方块实体可视化：参考 BlockEntityVisual 与 BlockEntityStorage 的实现路径。
  - 实体渲染：参考 EntityVisual 与 EntityStorage 的实现路径。
  - 动态效果与粒子系统：参考 DynamicVisual 与 DynamicVisualContextImpl 的实现路径。
  - 定时更新：参考 TickableVisual 与 TickableVisualContextImpl 的实现路径。
  - 效果渲染：参考 EffectVisual 与 EffectStorage 的实现路径。
  - 区块跟踪：参考 SectionTrackedVisual 与 SectionTracker 的实现路径。
  - 光照响应：参考 LightUpdatedVisual、ShaderLightVisual 与对应 Storage 的实现路径。

[本节为索引，无需章节来源]