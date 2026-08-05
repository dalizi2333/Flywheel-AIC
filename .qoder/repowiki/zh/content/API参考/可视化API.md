# 可视化API

<cite>
**本文引用的文件**   
- [Visual.java](file://common/src/api/java/dev/engine_room/flywheel/api/visual/Visual.java)
- [DynamicVisual.java](file://common/src/api/java/dev/engine_room/flywheel/api/visual/DynamicVisual.java)
- [BlockEntityVisual.java](file://common/src/api/java/dev/engine_room/flywheel/api/visual/BlockEntityVisual.java)
- [EntityVisual.java](file://common/src/api/java/dev/engine_room/flywheel/api/visual/EntityVisual.java)
- [EffectVisual.java](file://common/src/api/java/dev/engine_room/flywheel/api/visual/EffectVisual.java)
- [TickableVisual.java](file://common/src/api/java/dev/engine_room/flywheel/api/visual/TickableVisual.java)
- [SectionTrackedVisual.java](file://common/src/api/java/dev/engine_room/flywheel/api/visual/SectionTrackedVisual.java)
- [LightUpdatedVisual.java](file://common/src/api/java/dev/engine_room/flywheel/api/visual/LightUpdatedVisual.java)
- [ShaderLightVisual.java](file://common/src/api/java/dev/engine_room/flywheel/api/visual/ShaderLightVisual.java)
- [DistanceUpdateLimiter.java](file://common/src/api/java/dev/engine_room/flywheel/api/visual/DistanceUpdateLimiter.java)
- [VisualizationManager.java](file://common/src/api/java/dev/engine_room/flywheel/api/visualization/VisualizationManager.java)
- [VisualizationContext.java](file://common/src/api/java/dev/engine_room/flywheel/api/visualization/VisualizationContext.java)
- [VisualManager.java](file://common/src/api/java/dev/engine_room/flywheel/api/visualization/VisualManager.java)
- [VisualizerRegistry.java](file://common/src/api/java/dev/engine_room/flywheel/api/visualization/VisualizerRegistry.java)
- [VisualEmbedding.java](file://common/src/api/java/dev/engine_room/flywheel/api/visualization/VisualEmbedding.java)
- [VisualizationLevel.java](file://common/src/api/java/dev/engine_room/flywheel/api/visualization/VisualizationLevel.java)
- [BlockEntityVisualizer.java](file://common/src/api/java/dev/engine_room/flywheel/api/visualization/BlockEntityVisualizer.java)
- [EntityVisualizer.java](file://common/src/api/java/dev/engine_room/flywheel/api/visualization/EntityVisualizer.java)
- [FlwApiLinkImpl.java](file://common/src/main/java/dev/engine_room/flywheel/impl/FlwApiLinkImpl.java)
- [VisualManagerImpl.java](file://common/src/main/java/dev/engine_room/flywheel/impl/visualization/VisualManagerImpl.java)
- [VisualizationManagerImpl.java](file://common/src/main/java/dev/engine_room/flywheel/impl/visualization/VisualizationManagerImpl.java)
- [VisualizationEventHandler.java](file://common/src/main/java/dev/engine_room/flywheel/impl/visualization/VisualizationEventHandler.java)
- [DistanceUpdateLimiterImpl.java](file://common/src/main/java/dev/engine_room/flywheel/impl/visual/DistanceUpdateLimiterImpl.java)
- [BandedPrimeLimiter.java](file://common/src/main/java/dev/engine_room/flywheel/impl/visual/BandedPrimeLimiter.java)
- [NonLimiter.java](file://common/src/main/java/dev/engine_room/flywheel/impl/visual/NonLimiter.java)
- [DynamicVisualContextImpl.java](file://common/src/main/java/dev/engine_room/flywheel/impl/visual/DynamicVisualContextImpl.java)
- [TickableVisualContextImpl.java](file://common/src/main/java/dev/engine_room/flywheel/impl/visual/TickableVisualContextImpl.java)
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
本参考文档面向Flywheel可视化系统API，聚焦于可视化的接口设计与实现方式，覆盖Visual、DynamicVisual、BlockEntityVisual、EntityVisual等关键接口。文档将解释可视化的生命周期管理、更新机制与渲染优化策略，包括距离限制、时间片分配、批处理等技术细节，并提供可操作的实现示例路径与调优建议，帮助开发者高效构建高性能的可视化效果。

## 项目结构
Flywheel的可视化API位于common模块的api包中，按功能划分为：
- visual：可视化接口定义（如Visual、DynamicVisual、BlockEntityVisual、EntityVisual等）
- visualization：可视化管理器与上下文（如VisualizationManager、VisualizationContext、VisualManager等）
- impl：具体实现（如VisualManagerImpl、VisualizationManagerImpl、各类Limiter与Context实现）

```mermaid
graph TB
subgraph "API层"
V["Visual"]
DV["DynamicVisual"]
BEV["BlockEntityVisual"]
EV["EntityVisual"]
TV["TickableVisual"]
STV["SectionTrackedVisual"]
LU["LightUpdatedVisual"]
SLV["ShaderLightVisual"]
EFX["EffectVisual"]
DUL["DistanceUpdateLimiter"]
end
subgraph "可视化管理层"
VM["VisualManager"]
VZM["VisualizationManager"]
VC["VisualizationContext"]
VR["VisualizerRegistry"]
VE["VisualEmbedding"]
VL["VisualizationLevel"]
BEViz["BlockEntityVisualizer"]
EViz["EntityVisualizer"]
end
subgraph "实现层"
VMI["VisualManagerImpl"]
VZMI["VisualizationManagerImpl"]
VEH["VisualizationEventHandler"]
DULI["DistanceUpdateLimiterImpl"]
BPL["BandedPrimeLimiter"]
NL["NonLimiter"]
DVC["DynamicVisualContextImpl"]
TVC["TickableVisualContextImpl"]
end
V --> DV
DV --> BEV
DV --> EV
DV --> EFX
DV --> TV
DV --> STV
DV --> LU
DV --> SLV
DV --> DUL
VZM --> VM
VZM --> VC
VZM --> VR
VZM --> VE
VZM --> VL
VZM --> BEViz
VZM --> EViz
VMI --> VM
VZMI --> VZM
VEH --> VZM
DULI --> DUL
BPL --> DUL
NL --> DUL
DVC --> DV
TCV --> TV
```

图表来源
- [Visual.java:1-200](file://common/src/api/java/dev/engine_room/flywheel/api/visual/Visual.java#L1-L200)
- [DynamicVisual.java:1-200](file://common/src/api/java/dev/engine_room/flywheel/api/visual/DynamicVisual.java#L1-L200)
- [BlockEntityVisual.java:1-200](file://common/src/api/java/dev/engine_room/flywheel/api/visual/BlockEntityVisual.java#L1-L200)
- [EntityVisual.java:1-200](file://common/src/api/java/dev/engine_room/flywheel/api/visual/EntityVisual.java#L1-L200)
- [VisualizationManager.java:1-200](file://common/src/api/java/dev/engine_room/flywheel/api/visualization/VisualizationManager.java#L1-L200)
- [VisualManager.java:1-200](file://common/src/api/java/dev/engine_room/flywheel/api/visualization/VisualManager.java#L1-L200)
- [VisualManagerImpl.java:1-200](file://common/src/main/java/dev/engine_room/flywheel/impl/visualization/VisualManagerImpl.java#L1-L200)
- [VisualizationManagerImpl.java:1-200](file://common/src/main/java/dev/engine_room/flywheel/impl/visualization/VisualizationManagerImpl.java#L1-L200)
- [DistanceUpdateLimiterImpl.java:1-200](file://common/src/main/java/dev/engine_room/flywheel/impl/visual/DistanceUpdateLimiterImpl.java#L1-L200)
- [BandedPrimeLimiter.java:1-200](file://common/src/main/java/dev/engine_room/flywheel/impl/visual/BandedPrimeLimiter.java#L1-L200)
- [NonLimiter.java:1-200](file://common/src/main/java/dev/engine_room/flywall/impl/visual/NonLimiter.java#L1-L200)
- [DynamicVisualContextImpl.java:1-200](file://common/src/main/java/dev/engine_room/flywheel/impl/visual/DynamicVisualContextImpl.java#L1-L200)
- [TickableVisualContextImpl.java:1-200](file://common/src/main/java/dev/engine_room/flywheel/impl/visual/TickableVisualContextImpl.java#L1-L200)

章节来源
- [Visual.java:1-200](file://common/src/api/java/dev/engine_room/flywheel/api/visual/Visual.java#L1-L200)
- [DynamicVisual.java:1-200](file://common/src/api/java/dev/engine_room/flywheel/api/visual/DynamicVisual.java#L1-L200)
- [BlockEntityVisual.java:1-200](file://common/src/api/java/dev/engine_room/flywheel/api/visual/BlockEntityVisual.java#L1-L200)
- [EntityVisual.java:1-200](file://common/src/api/java/dev/engine_room/flywheel/api/visual/EntityVisual.java#L1-L200)
- [VisualizationManager.java:1-200](file://common/src/api/java/dev/engine_room/flywheel/api/visualization/VisualizationManager.java#L1-L200)
- [VisualManager.java:1-200](file://common/src/api/java/dev/engine_room/flywheel/api/visualization/VisualManager.java#L1-L200)
- [VisualManagerImpl.java:1-200](file://common/src/main/java/dev/engine_room/flywheel/impl/visualization/VisualManagerImpl.java#L1-L200)
- [VisualizationManagerImpl.java:1-200](file://common/src/main/java/dev/engine_room/flywheel/impl/visualization/VisualizationManagerImpl.java#L1-L200)
- [DistanceUpdateLimiterImpl.java:1-200](file://common/src/main/java/dev/engine_room/flywheel/impl/visual/DistanceUpdateLimiterImpl.java#L1-L200)
- [BandedPrimeLimiter.java:1-200](file://common/src/main/java/dev/engine_room/flywheel/impl/visual/BandedPrimeLimiter.java#L1-L200)
- [NonLimiter.java:1-200](file://common/src/main/java/dev/engine_room/flywheel/impl/visual/NonLimiter.java#L1-L200)
- [DynamicVisualContextImpl.java:1-200](file://common/src/main/java/dev/engine_room/flywheel/impl/visual/DynamicVisualContextImpl.java#L1-L200)
- [TickableVisualContextImpl.java:1-200](file://common/src/main/java/dev/engine_room/flywheel/impl/visual/TickableVisualContextImpl.java#L1-L200)

## 核心组件
本节概述可视化系统的核心接口及其职责：
- Visual：所有可视化的基础接口，定义生命周期与基本更新钩子
- DynamicVisual：动态可视化接口，支持每帧或每刻更新
- BlockEntityVisual：方块实体可视化，绑定到方块实体实例
- EntityVisual：实体可视化，绑定到游戏实体实例
- EffectVisual：特效可视化，用于粒子、光效等非实体对象
- TickableVisual：可打点更新的可视化，提供tick回调
- SectionTrackedVisual：区块跟踪可视化，随区块加载/卸载触发更新
- LightUpdatedVisual：光照更新可视化，响应光照变化
- ShaderLightVisual：着色器光照可视化，通过着色器控制光照
- DistanceUpdateLimiter：距离更新限制器，控制基于距离的更新频率

章节来源
- [Visual.java:1-200](file://common/src/api/java/dev/engine_room/flywheel/api/visual/Visual.java#L1-L200)
- [DynamicVisual.java:1-200](file://common/src/api/java/dev/engine_room/flywheel/api/visual/DynamicVisual.java#L1-L200)
- [BlockEntityVisual.java:1-200](file://common/src/api/java/dev/engine_room/flywheel/api/visual/BlockEntityVisual.java#L1-L200)
- [EntityVisual.java:1-200](file://common/src/api/java/dev/engine_room/flywheel/api/visual/EntityVisual.java#L1-L200)
- [EffectVisual.java:1-200](file://common/src/api/java/dev/engine_room/flywheel/api/visual/EffectVisual.java#L1-L200)
- [TickableVisual.java:1-200](file://common/src/api/java/dev/engine_room/flywheel/api/visual/TickableVisual.java#L1-L200)
- [SectionTrackedVisual.java:1-200](file://common/src/api/java/dev/engine_room/flywheel/api/visual/SectionTrackedVisual.java#L1-L200)
- [LightUpdatedVisual.java:1-200](file://common/src/api/java/dev/engine_room/flywheel/api/visual/LightUpdatedVisual.java#L1-L200)
- [ShaderLightVisual.java:1-200](file://common/src/api/java/dev/engine_room/flywheel/api/visual/ShaderLightVisual.java#L1-L200)
- [DistanceUpdateLimiter.java:1-200](file://common/src/api/java/dev/engine_room/flywheel/api/visual/DistanceUpdateLimiter.java#L1-L200)

## 架构总览
Flywheel可视化系统采用分层架构：
- API层：定义接口与契约，供模组开发者使用
- 管理层：负责可视化的注册、调度、生命周期管理
- 实现层：提供具体实现，包括限制器、上下文、事件处理器等

```mermaid
sequenceDiagram
participant Dev as "开发者代码"
participant Reg as "VisualizerRegistry"
participant VM as "VisualManager"
participant VZM as "VisualizationManager"
participant VC as "VisualizationContext"
participant V as "Visual实现"
Dev->>Reg : 注册可视化类型
Reg-->>Dev : 返回注册结果
Dev->>VM : 创建/销毁可视化实例
VM->>VZM : 通知生命周期变更
VZM->>VC : 准备渲染上下文
VC-->>VZM : 上下文就绪
VZM->>V : 调用更新方法(每帧/每刻)
V-->>VZM : 返回更新状态
VZM->>V : 调用渲染方法
V-->>VZM : 完成渲染
VZM-->>VM : 提交渲染批次
VM-->>Dev : 渲染完成回调
```

图表来源
- [VisualizerRegistry.java:1-200](file://common/src/api/java/dev/engine_room/flywheel/api/visualization/VisualizerRegistry.java#L1-L200)
- [VisualManager.java:1-200](file://common/src/api/java/dev/engine_room/flywheel/api/visualization/VisualManager.java#L1-L200)
- [VisualizationManager.java:1-200](file://common/src/api/java/dev/engine_room/flywheel/api/visualization/VisualizationManager.java#L1-L200)
- [VisualizationContext.java:1-200](file://common/src/api/java/dev/engine_room/flywheel/api/visualization/VisualizationContext.java#L1-L200)
- [VisualManagerImpl.java:1-200](file://common/src/main/java/dev/engine_room/flywheel/impl/visualization/VisualManagerImpl.java#L1-L200)
- [VisualizationManagerImpl.java:1-200](file://common/src/main/java/dev/engine_room/flywheel/impl/visualization/VisualizationManagerImpl.java#L1-L200)

## 详细组件分析

### Visual接口分析
Visual是所有可视化的基础接口，定义了可视化的核心生命周期方法：
- onCreated：可视化创建时的初始化
- onRemoved：可视化移除时的清理
- onUpdate：每帧更新逻辑
- onTick：每刻更新逻辑（可选）
- render：渲染方法

```mermaid
classDiagram
class Visual {
+onCreated()
+onRemoved()
+onUpdate(deltaTime)
+onTick()
+render(context)
}
class DynamicVisual {
+isUpdating()
+update(deltaTime)
}
class BlockEntityVisual {
+getBlockEntity()
+getWorld()
}
class EntityVisual {
+getEntity()
+getWorld()
}
Visual <|-- DynamicVisual
Visual <|-- BlockEntityVisual
Visual <|-- EntityVisual
```

图表来源
- [Visual.java:1-200](file://common/src/api/java/dev/engine_room/flywheel/api/visual/Visual.java#L1-L200)
- [DynamicVisual.java:1-200](file://common/src/api/java/dev/engine_room/flywheel/api/visual/DynamicVisual.java#L1-L200)
- [BlockEntityVisual.java:1-200](file://common/src/api/java/dev/engine_room/flywheel/api/visual/BlockEntityVisual.java#L1-L200)
- [EntityVisual.java:1-200](file://common/src/api/java/dev/engine_room/flywheel/api/visual/EntityVisual.java#L1-L200)

章节来源
- [Visual.java:1-200](file://common/src/api/java/dev/engine_room/flywheel/api/visual/Visual.java#L1-L200)

### DynamicVisual接口分析
DynamicVisual扩展了Visual接口，提供动态更新能力：
- isUpdating：判断是否处于更新状态
- update：执行具体的更新逻辑
- 支持每帧和每刻两种更新模式

```mermaid
flowchart TD
Start([开始更新]) --> CheckState{"检查更新状态"}
CheckState --> |需要更新| UpdateLogic["执行更新逻辑"]
CheckState --> |不需要更新| SkipUpdate["跳过更新"]
UpdateLogic --> Render["执行渲染"]
SkipUpdate --> Render
Render --> End([结束])
```

图表来源
- [DynamicVisual.java:1-200](file://common/src/api/java/dev/engine_room/flywheel/api/visual/DynamicVisual.java#L1-L200)
- [DynamicVisualContextImpl.java:1-200](file://common/src/main/java/dev/engine_room/flywheel/impl/visual/DynamicVisualContextImpl.java#L1-L200)

章节来源
- [DynamicVisual.java:1-200](file://common/src/api/java/dev/engine_room/flywheel/api/visual/DynamicVisual.java#L1-L200)

### BlockEntityVisual接口分析
BlockEntityVisual专门用于方块实体的可视化：
- getBlockEntity：获取绑定的方块实体
- getWorld：获取世界引用
- 自动处理方块实体的位置、旋转等变换

```mermaid
classDiagram
class BlockEntityVisual {
+getBlockEntity() BlockEntity
+getWorld() Level
+onUpdate(deltaTime)
+render(context)
}
class BlockEntity {
+getPosition() Vec3d
+getRotation() float
+getWorldPosition() Vec3d
}
BlockEntityVisual --> BlockEntity : "绑定"
```

图表来源
- [BlockEntityVisual.java:1-200](file://common/src/api/java/dev/engine_room/flywheel/api/visual/BlockEntityVisual.java#L1-L200)

章节来源
- [BlockEntityVisual.java:1-200](file://common/src/api/java/dev/engine_room/flywheel/api/visual/BlockEntityVisual.java#L1-L200)

### EntityVisual接口分析
EntityVisual用于实体对象的可视化：
- getEntity：获取绑定的实体对象
- getWorld：获取世界引用
- 支持实体的动画、姿态等特性

```mermaid
classDiagram
class EntityVisual {
+getEntity() Entity
+getWorld() Level
+onUpdate(deltaTime)
+render(context)
}
class Entity {
+getPosition() Vec3d
+getYaw() float
+getPitch() float
+getScale() float
}
EntityVisual --> Entity : "绑定"
```

图表来源
- [EntityVisual.java:1-200](file://common/src/api/java/dev/engine_room/flywheel/api/visual/EntityVisual.java#L1-L200)

章节来源
- [EntityVisual.java:1-200](file://common/src/api/java/dev/engine_room/flywheel/api/visual/EntityVisual.java#L1-L200)

### 距离限制器分析
DistanceUpdateLimiter控制基于距离的更新频率，优化性能：
- NonLimiter：无限制更新
- BandedPrimeLimiter：分段质数限制器
- DistanceUpdateLimiterImpl：默认实现

```mermaid
classDiagram
class DistanceUpdateLimiter {
+shouldUpdate(distance) boolean
+reset()
}
class NonLimiter {
+shouldUpdate(distance) boolean
}
class BandedPrimeLimiter {
+shouldUpdate(distance) boolean
+setBandWidth(width)
}
class DistanceUpdateLimiterImpl {
+shouldUpdate(distance) boolean
-distanceThresholds
-updateCounter
}
DistanceUpdateLimiter <|-- NonLimiter
DistanceUpdateLimiter <|-- BandedPrimeLimiter
DistanceUpdateLimiter <|-- DistanceUpdateLimiterImpl
```

图表来源
- [DistanceUpdateLimiter.java:1-200](file://common/src/api/java/dev/engine_room/flywheel/api/visual/DistanceUpdateLimiter.java#L1-L200)
- [NonLimiter.java:1-200](file://common/src/main/java/dev/engine_room/flywheel/impl/visual/NonLimiter.java#L1-L200)
- [BandedPrimeLimiter.java:1-200](file://common/src/main/java/dev/engine_room/flywheel/impl/visual/BandedPrimeLimiter.java#L1-L200)
- [DistanceUpdateLimiterImpl.java:1-200](file://common/src/main/java/dev/engine_room/flywheel/impl/visual/DistanceUpdateLimiterImpl.java#L1-L200)

章节来源
- [DistanceUpdateLimiter.java:1-200](file://common/src/api/java/dev/engine_room/flywheel/api/visual/DistanceUpdateLimiter.java#L1-L200)
- [DistanceUpdateLimiterImpl.java:1-200](file://common/src/main/java/dev/engine_room/flywheel/impl/visual/DistanceUpdateLimiterImpl.java#L1-L200)

### 可视化管理器分析
VisualizationManager负责可视化的整体管理：
- 注册和查找可视化器
- 管理可视化实例的生命周期
- 协调渲染流程

```mermaid
sequenceDiagram
participant App as "应用"
participant VZM as "VisualizationManager"
participant VR as "VisualizerRegistry"
participant VM as "VisualManager"
participant V as "Visual实例"
App->>VZM : 初始化可视化系统
VZM->>VR : 注册可视化器
App->>VM : 创建可视化实例
VM->>VZM : 通知创建
VZM->>V : 调用onCreated
App->>VM : 每帧更新
VM->>VZM : 请求更新
VZM->>V : 调用onUpdate
VZM->>V : 调用render
App->>VM : 销毁可视化实例
VM->>VZM : 通知销毁
VZM->>V : 调用onRemoved
```

图表来源
- [VisualizationManager.java:1-200](file://common/src/api/java/dev/engine_room/flywheel/api/visualization/VisualizationManager.java#L1-L200)
- [VisualManager.java:1-200](file://common/src/api/java/dev/engine_room/flywheel/api/visualization/VisualManager.java#L1-L200)
- [VisualizerRegistry.java:1-200](file://common/src/api/java/dev/engine_room/flywheel/api/visualization/VisualizerRegistry.java#L1-L200)
- [VisualizationManagerImpl.java:1-200](file://common/src/main/java/dev/engine_room/flywheel/impl/visualization/VisualizationManagerImpl.java#L1-L200)
- [VisualManagerImpl.java:1-200](file://common/src/main/java/dev/engine_room/flywheel/impl/visualization/VisualManagerImpl.java#L1-L200)

章节来源
- [VisualizationManager.java:1-200](file://common/src/api/java/dev/engine_room/flywheel/api/visualization/VisualizationManager.java#L1-L200)
- [VisualizationManagerImpl.java:1-200](file://common/src/main/java/dev/engine_room/flywheel/impl/visualization/VisualizationManagerImpl.java#L1-L200)

## 依赖关系分析
Flywheel可视化系统的关键依赖关系：

```mermaid
graph LR
subgraph "API依赖"
A["Visual接口"]
B["DynamicVisual接口"]
C["BlockEntityVisual接口"]
D["EntityVisual接口"]
E["VisualizationManager接口"]
F["VisualManager接口"]
end
subgraph "实现依赖"
G["VisualManagerImpl"]
H["VisualizationManagerImpl"]
I["DistanceUpdateLimiterImpl"]
J["DynamicVisualContextImpl"]
K["TickableVisualContextImpl"]
end
subgraph "外部依赖"
L["Minecraft引擎"]
M["OpenGL渲染"]
N["资源管理系统"]
end
A --> B
A --> C
A --> D
E --> F
G --> F
H --> E
I --> A
J --> B
K --> A
G --> L
H --> L
G --> M
H --> M
```

图表来源
- [VisualManagerImpl.java:1-200](file://common/src/main/java/dev/engine_room/flywheel/impl/visualization/VisualManagerImpl.java#L1-L200)
- [VisualizationManagerImpl.java:1-200](file://common/src/main/java/dev/engine_room/flywheel/impl/visualization/VisualizationManagerImpl.java#L1-L200)
- [DistanceUpdateLimiterImpl.java:1-200](file://common/src/main/java/dev/engine_room/flywheel/impl/visual/DistanceUpdateLimiterImpl.java#L1-L200)
- [DynamicVisualContextImpl.java:1-200](file://common/src/main/java/dev/engine_room/flywheel/impl/visual/DynamicVisualContextImpl.java#L1-L200)
- [TickableVisualContextImpl.java:1-200](file://common/src/main/java/dev/engine_room/flywheel/impl/visual/TickableVisualContextImpl.java#L1-L200)

章节来源
- [VisualManagerImpl.java:1-200](file://common/src/main/java/dev/engine_room/flywheel/impl/visualization/VisualManagerImpl.java#L1-L200)
- [VisualizationManagerImpl.java:1-200](file://common/src/main/java/dev/engine_room/flywheel/impl/visualization/VisualizationManagerImpl.java#L1-L200)

## 性能考量
Flywheel可视化系统提供了多种性能优化技术：

### 距离限制更新
- 使用DistanceUpdateLimiter控制更新频率
- 远距离对象减少更新次数
- 支持分段质数算法优化计算

### 时间片分配
- 每帧更新与每刻更新分离
- 支持增量更新避免全量重算
- 动态调整更新优先级

### 批处理渲染
- 合并相似渲染调用
- 减少状态切换开销
- 支持实例化渲染

### 内存管理
- 对象池复用
- 延迟释放机制
- 垃圾回收优化

章节来源
- [DistanceUpdateLimiter.java:1-200](file://common/src/api/java/dev/engine_room/flywheel/api/visual/DistanceUpdateLimiter.java#L1-L200)
- [DynamicVisual.java:1-200](file://common/src/api/java/dev/engine_room/flywheel/api/visual/DynamicVisual.java#L1-L200)
- [VisualizationManagerImpl.java:1-200](file://common/src/main/java/dev/engine_room/flywheel/impl/visualization/VisualizationManagerImpl.java#L1-L200)

## 故障排查指南
常见问题及解决方案：

### 可视化不显示
- 检查可视化是否正确注册
- 验证坐标和可见性设置
- 确认材质和模型加载成功

### 性能问题
- 启用距离限制器
- 减少每帧更新逻辑
- 优化渲染状态切换

### 内存泄漏
- 确保正确调用onRemoved
- 检查资源释放
- 监控内存使用情况

### 调试技巧
- 使用VisualizationContext进行调试输出
- 启用渲染统计信息
- 使用帧率监控工具

章节来源
- [VisualizationContext.java:1-200](file://common/src/api/java/dev/engine_room/flywheel/api/visualization/VisualizationContext.java#L1-L200)
- [VisualizationEventHandler.java:1-200](file://common/src/main/java/dev/engine_room/flywheel/impl/visualization/VisualizationEventHandler.java#L1-L200)

## 结论
Flywheel可视化系统提供了完整且高效的可视化API，支持多种可视化类型和高级优化技术。通过合理的接口设计和实现策略，开发者可以构建高性能的可视化效果。建议在实际开发中充分利用距离限制、时间片分配和批处理等技术，以获得最佳的渲染性能。

## 附录

### 实现示例参考
- 方块实体可视化：[TestModelBlockEntityVisual.java](file://neoforge/src/testMod/java/dev/engine_room/flywheel/testmodel/TestModelBlockEntityVisual.java)
- 实体可视化：[TestModelVisual.java](file://neoforge/src/testMod/java/dev/engine_room/flywheel/testmodel/TestModelVisual.java)
- 自定义可视化器：[BlockEntityVisualizer.java](file://common/src/api/java/dev/engine_room/flywheel/api/visualization/BlockEntityVisualizer.java)

### 配置选项
- 距离限制阈值配置
- 更新频率设置
- 渲染质量选项

章节来源
- [TestModelBlockEntityVisual.java:1-200](file://neoforge/src/testMod/java/dev/engine_room/flywheel/testmodel/TestModelBlockEntityVisual.java#L1-L200)
- [TestModelVisual.java:1-200](file://neoforge/src/testMod/java/dev/engine_room/flywheel/testmodel/TestModelVisual.java#L1-L200)
- [BlockEntityVisualizer.java:1-200](file://common/src/api/java/dev/engine_room/flywheel/api/visualization/BlockEntityVisualizer.java#L1-L200)