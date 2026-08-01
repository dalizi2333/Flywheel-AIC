# EntityVisual实体可视化

<cite>
**本文引用的文件**
- [EntityVisual.java](file://common/src/api/java/dev/engine_room/flywheel/api/visual/EntityVisual.java)
- [Visual.java](file://common/src/api/java/dev/engine_room/flywheel/api/visual/Visual.java)
- [DynamicVisual.java](file://common/src/api/java/dev/engine_room/flywheel/api/visual/DynamicVisual.java)
- [TickableVisual.java](file://common/src/api/java/dev/engine_room/flywheel/api/visual/TickableVisual.java)
- [DistanceUpdateLimiter.java](file://common/src/api/java/dev/engine_room/flywheel/api/visual/DistanceUpdateLimiter.java)
- [EntityVisualizer.java](file://common/src/api/java/dev/engine_room/flywheel/api/visualization/EntityVisualizer.java)
- [VisualizationContext.java](file://common/src/api/java/dev/engine_room/flywheel/api/visualization/VisualizationContext.java)
- [VisualManager.java](file://common/src/api/java/dev/engine_room/flywheel/api/visualization/VisualManager.java)
- [VisualizationManagerImpl.java](file://common/src/main/java/dev/engine_room/flywheel/impl/visualization/VisualizationManagerImpl.java)
- [VisualManagerImpl.java](file://common/src/main/java/dev/engine_room/flywheel/impl/visualization/VisualManagerImpl.java)
- [EntityStorage.java](file://common/src/main/java/dev/engine_room/flywheel/impl/visualization/storage/EntityStorage.java)
- [DynamicVisualContextImpl.java](file://common/src/main/java/dev/engine_room/flywheel/impl/visual/DynamicVisualContextImpl.java)
- [DistanceUpdateLimiterImpl.java](file://common/src/main/java/dev/engine_room/flywheel/impl/visual/DistanceUpdateLimiterImpl.java)
- [VisualizerRegistryImpl.java](file://common/src/main/java/dev/engine_room/flywheel/impl/visualization/VisualizerRegistryImpl.java)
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
10. [附录：实现示例与最佳实践](#附录实现示例与最佳实践)

## 简介
本文件围绕 Flywheel 的 EntityVisual 实体可视化体系，系统性说明如何通过 EntityVisual 接口为 Minecraft 实体提供高性能渲染。内容涵盖：
- 实体可视化的接口设计与职责划分
- 实体状态同步机制（位置、旋转、缩放、动画）的更新路径
- 实体生命周期管理（创建、更新、销毁）的流程
- 与可视化注册表、管理器、存储层及引擎帧/刻计划的集成方式
- 不同实体类型的特殊渲染需求处理策略
- 完整实现示例指引（模型绑定、纹理管理、特效渲染）

## 项目结构
Flywheel 将“可视化”抽象为 Visual 系列接口，并通过 VisualizationContext、EntityVisualizer、VisualManager 等组件完成从实体到 GPU 实例的映射与调度。关键目录与职责：
- api/visual：定义通用可视化接口（Visual、DynamicVisual、TickableVisual、EntityVisual、DistanceUpdateLimiter）
- api/visualization：定义上下文、注册表、管理器接口（VisualizationContext、EntityVisualizer、VisualManager）
- impl/visualization：具体管理器实现（VisualizationManagerImpl、VisualManagerImpl）、存储（EntityStorage）
- impl/visual：运行时上下文与限制器实现（DynamicVisualContextImpl、DistanceUpdateLimiterImpl）

```mermaid
graph TB
subgraph "API层"
A["Visual<br/>基础接口"]
B["DynamicVisual<br/>每帧计划"]
C["TickableVisual<br/>每刻计划"]
D["EntityVisual<T><br/>实体可视化"]
E["DistanceUpdateLimiter<br/>距离限频"]
F["EntityVisualizer<T><br/>实体可视化器"]
G["VisualizationContext<br/>创建上下文"]
H["VisualManager<T><br/>增删改队列"]
end
subgraph "实现层"
I["VisualizationManagerImpl<br/>帧/刻计划编排"]
J["VisualManagerImpl<T,S><br/>事务队列与存储调用"]
K["EntityStorage<br/>实体存储与创建"]
L["DynamicVisualContextImpl<br/>帧上下文"]
M["DistanceUpdateLimiterImpl<br/>距离限频实现"]
N["VisualizerRegistryImpl<br/>注册表实现"]
end
D --> A
B --> A
C --> A
F --> D
F --> G
H --> J
I --> J
J --> K
I --> L
I --> M
N --> F
```

图表来源
- [EntityVisual.java:1-6](file://common/src/api/java/dev/engine_room/flywheel/api/visual/EntityVisual.java#L1-L6)
- [Visual.java:1-26](file://common/src/api/java/dev/engine_room/flywheel/api/visual/Visual.java#L1-L26)
- [DynamicVisual.java:1-44](file://common/src/api/java/dev/engine_room/flywheel/api/visual/DynamicVisual.java#L1-L44)
- [TickableVisual.java:1-34](file://common/src/api/java/dev/engine_room/flywheel/api/visual/TickableVisual.java#L1-L34)
- [DistanceUpdateLimiter.java:1-18](file://common/src/api/java/dev/engine_room/flywheel/api/visual/DistanceUpdateLimiter.java#L1-L18)
- [EntityVisualizer.java:1-28](file://common/src/api/java/dev/engine_room/flywheel/api/visualization/EntityVisualizer.java#L1-L28)
- [VisualizationContext.java:1-40](file://common/src/api/java/dev/engine_room/flywheel/api/visualization/VisualizationContext.java#L1-L40)
- [VisualManager.java:1-20](file://common/src/api/java/dev/engine_room/flywheel/api/visualization/VisualManager.java#L1-L20)
- [VisualizationManagerImpl.java:1-385](file://common/src/main/java/dev/engine_room/flywheel/impl/visualization/VisualizationManagerImpl.java#L1-L385)
- [VisualManagerImpl.java:1-99](file://common/src/main/java/dev/engine_room/flywheel/impl/visualization/VisualManagerImpl.java#L1-L99)
- [EntityStorage.java:1-34](file://common/src/main/java/dev/engine_room/flywheel/impl/visualization/storage/EntityStorage.java#L1-L34)
- [DynamicVisualContextImpl.java:1-12](file://common/src/main/java/dev/engine_room/flywheel/impl/visual/DynamicVisualContextImpl.java#L1-L12)
- [DistanceUpdateLimiterImpl.java:1-11](file://common/src/main/java/dev/engine_room/flywheel/impl/visual/DistanceUpdateLimiterImpl.java#L1-L11)
- [VisualizerRegistryImpl.java:1-36](file://common/src/main/java/dev/engine_room/flywheel/impl/visualization/VisualizerRegistryImpl.java#L1-L36)

章节来源
- [EntityVisual.java:1-6](file://common/src/api/java/dev/engine_room/flywheel/api/visual/EntityVisual.java#L1-L6)
- [EntityVisualizer.java:1-28](file://common/src/api/java/dev/engine_room/flywheel/api/visualization/EntityVisualizer.java#L1-L28)
- [VisualizationContext.java:1-40](file://common/src/api/java/dev/engine_room/flywheel/api/visualization/VisualizationContext.java#L1-L40)
- [VisualManager.java:1-20](file://common/src/api/java/dev/engine_room/flywheel/api/visualization/VisualManager.java#L1-L20)
- [VisualizationManagerImpl.java:1-385](file://common/src/main/java/dev/engine_room/flywheel/impl/visualization/VisualizationManagerImpl.java#L1-L385)
- [VisualManagerImpl.java:1-99](file://common/src/main/java/dev/engine_room/flywheel/impl/visualization/VisualManagerImpl.java#L1-L99)
- [EntityStorage.java:1-34](file://common/src/main/java/dev/engine_room/flywheel/impl/visualization/storage/EntityStorage.java#L1-L34)
- [DynamicVisualContextImpl.java:1-12](file://common/src/main/java/dev/engine_room/flywheel/impl/visual/DynamicVisualContextImpl.java#L1-L12)
- [DistanceUpdateLimiterImpl.java:1-11](file://common/src/main/java/dev/engine_room/flywheel/impl/visual/DistanceUpdateLimiterImpl.java#L1-L11)
- [VisualizerRegistryImpl.java:1-36](file://common/src/main/java/dev/engine_room/flywheel/impl/visualization/VisualizerRegistryImpl.java#L1-L36)

## 核心组件
- EntityVisual<T extends Entity>：实体可视化接口，继承自 Visual，用于承载实体的渲染数据与更新逻辑。
- Visual：所有可视化的基础接口，定义 update(partialTick) 与 delete() 生命周期方法。
- DynamicVisual：每帧回调接口，通过 planFrame() 返回 Plan<Context>，在帧开始时执行，适合复杂 CPU 驱动动画或实例化操作。
- TickableVisual：每刻回调接口，通过 planTick() 返回 Plan<Context>，在 tick 末尾执行，适合低频状态更新。
- DistanceUpdateLimiter：基于相机距离的更新限频接口，减少远端对象的频繁计算。
- EntityVisualizer<T>：按实体类型注册的可视化器，负责根据实体与上下文创建 EntityVisual，并决定是否跳过原版渲染。
- VisualizationContext：创建可视化时的上下文，提供 InstancerProvider、renderOrigin、createEmbedding 等能力。
- VisualManager<T>：对某类游戏对象（如实体）的可视化进行增删改队列化管理。

章节来源
- [EntityVisual.java:1-6](file://common/src/api/java/dev/engine_room/flywheel/api/visual/EntityVisual.java#L1-L6)
- [Visual.java:1-26](file://common/src/api/java/dev/engine_room/flywheel/api/visual/Visual.java#L1-L26)
- [DynamicVisual.java:1-44](file://common/src/api/java/dev/engine_room/flywheel/api/visual/DynamicVisual.java#L1-L44)
- [TickableVisual.java:1-34](file://common/src/api/java/dev/engine_room/flywheel/api/visual/TickableVisual.java#L1-L34)
- [DistanceUpdateLimiter.java:1-18](file://common/src/api/java/dev/engine_room/flywheel/api/visual/DistanceUpdateLimiter.java#L1-L18)
- [EntityVisualizer.java:1-28](file://common/src/api/java/dev/engine_room/flywheel/api/visualization/EntityVisualizer.java#L1-L28)
- [VisualizationContext.java:1-40](file://common/src/api/java/dev/engine_room/flywheel/api/visualization/VisualizationContext.java#L1-L40)
- [VisualManager.java:1-20](file://common/src/api/java/dev/engine_room/flywheel/api/visualization/VisualManager.java#L1-L20)

## 架构总览
下图展示从实体到可视化的整体流程：注册表查找可视化器 -> 存储层创建 EntityVisual -> 管理器编排帧/刻计划 -> 引擎渲染。

```mermaid
sequenceDiagram
participant MC as "Minecraft客户端"
participant VM as "VisualizationManagerImpl"
participant VMI as "VisualManagerImpl<Entity>"
participant ES as "EntityStorage"
participant EV as "EntityVisualizer"
participant ENG as "Engine(后端)"
MC->>VM : "tick()"
VM->>VMI : "tickPlan().execute()"
VMI->>ES : "processQueue(partialTick=1)"
ES-->>EV : "getVisualizer(entity).createVisual(ctx, entity, partialTick)"
EV-->>ES : "返回 EntityVisual"
ES-->>VMI : "add/update/remove 完成"
VMI-->>VM : "tickPlan 完成"
MC->>VM : "beginFrame(RenderContext)"
VM->>VMI : "framePlan().execute()"
VMI->>ES : "processQueue(partialTick)"
ES-->>VMI : "framePlan() 完成"
VMI-->>VM : "framePlan 完成"
VM->>ENG : "engine.render(context)"
ENG-->>MC : "绘制结果"
```

图表来源
- [VisualizationManagerImpl.java:245-277](file://common/src/main/java/dev/engine_room/flywheel/impl/visualization/VisualizationManagerImpl.java#L245-L277)
- [VisualManagerImpl.java:70-78](file://common/src/main/java/dev/engine_room/flywheel/impl/visualization/VisualManagerImpl.java#L70-L78)
- [EntityStorage.java:11-18](file://common/src/main/java/dev/engine_room/flywheel/impl/visualization/storage/EntityStorage.java#L11-L18)
- [EntityVisualizer.java:19-19](file://common/src/api/java/dev/engine_room/flywheel/api/visualization/EntityVisualizer.java#L19-L19)

章节来源
- [VisualizationManagerImpl.java:1-385](file://common/src/main/java/dev/engine_room/flywheel/impl/visualization/VisualizationManagerImpl.java#L1-L385)
- [VisualManagerImpl.java:1-99](file://common/src/main/java/dev/engine_room/flywheel/impl/visualization/VisualManagerImpl.java#L1-L99)
- [EntityStorage.java:1-34](file://common/src/main/java/dev/engine_room/flywheel/impl/visualization/storage/EntityStorage.java#L1-L34)
- [EntityVisualizer.java:1-28](file://common/src/api/java/dev/engine_room/flywheel/api/visualization/EntityVisualizer.java#L1-L28)

## 详细组件分析

### EntityVisual 与 Visual 接口族
- EntityVisual<T>：针对实体的可视化标记接口，配合 EntityVisualizer 使用。
- Visual：统一的生命周期入口 update(partialTick)、delete()。
- DynamicVisual：每帧计划 planFrame()，返回 Plan<Context>，Context 包含 Camera、FrustumIntersection、partialTick、DistanceUpdateLimiter。
- TickableVisual：每刻计划 planTick()，返回 Plan<Context>，用于低频更新。
- DistanceUpdateLimiter：shouldUpdate(distanceSquared) 控制是否更新，结合配置启用分带质数限频或禁用。

```mermaid
classDiagram
class Visual {
+update(partialTick) void
+delete() void
}
class DynamicVisual {
+planFrame() Plan~Context~
}
class TickableVisual {
+planTick() Plan~Context~
}
class EntityVisual_T_ {
}
class DistanceUpdateLimiter {
+shouldUpdate(distanceSquared) bool
}
class DynamicVisual_Context {
+camera() Camera
+frustum() FrustumIntersection
+partialTick() float
+limiter() DistanceUpdateLimiter
}
DynamicVisual --|> Visual
TickableVisual --|> Visual
EntityVisual_T_ --|> Visual
DynamicVisual_Context ..> DistanceUpdateLimiter : "使用"
```

图表来源
- [Visual.java:11-25](file://common/src/api/java/dev/engine_room/flywheel/api/visual/Visual.java#L11-L25)
- [DynamicVisual.java:17-43](file://common/src/api/java/dev/engine_room/flywheel/api/visual/DynamicVisual.java#L17-L43)
- [TickableVisual.java:13-33](file://common/src/api/java/dev/engine_room/flywheel/api/visual/TickableVisual.java#L13-L33)
- [EntityVisual.java:5-6](file://common/src/api/java/dev/engine_room/flywheel/api/visual/EntityVisual.java#L5-L6)
- [DistanceUpdateLimiter.java:9-17](file://common/src/api/java/dev/engine_room/flywheel/api/visual/DistanceUpdateLimiter.java#L9-L17)

章节来源
- [Visual.java:1-26](file://common/src/api/java/dev/engine_room/flywheel/api/visual/Visual.java#L1-L26)
- [DynamicVisual.java:1-44](file://common/src/api/java/dev/engine_room/flywheel/api/visual/DynamicVisual.java#L1-L44)
- [TickableVisual.java:1-34](file://common/src/api/java/dev/engine_room/flywheel/api/visual/TickableVisual.java#L1-L34)
- [EntityVisual.java:1-6](file://common/src/api/java/dev/engine_room/flywheel/api/visual/EntityVisual.java#L1-L6)
- [DistanceUpdateLimiter.java:1-18](file://common/src/api/java/dev/engine_room/flywheel/api/visual/DistanceUpdateLimiter.java#L1-L18)

### 实体可视化器与上下文
- EntityVisualizer<T>：按实体类型注册，提供 createVisual(ctx, entity, partialTick) 与 skipVanillaRender(entity)。
- VisualizationContext：提供 InstancerProvider、renderOrigin、createEmbedding(renderOrigin)，确保高精度渲染坐标与组合可视化。

```mermaid
classDiagram
class EntityVisualizer_T_ {
+createVisual(ctx, entity, partialTick) EntityVisual
+skipVanillaRender(entity) bool
}
class VisualizationContext {
+instancerProvider() InstancerProvider
+renderOrigin() Vec3i
+createEmbedding(renderOrigin) VisualEmbedding
}
class EntityVisual_T_ {
}
EntityVisualizer_T_ --> VisualizationContext : "使用"
EntityVisualizer_T_ --> EntityVisual_T_ : "创建"
```

图表来源
- [EntityVisualizer.java:11-27](file://common/src/api/java/dev/engine_room/flywheel/api/visualization/EntityVisualizer.java#L11-L27)
- [VisualizationContext.java:11-39](file://common/src/api/java/dev/engine_room/flywheel/api/visualization/VisualizationContext.java#L11-L39)
- [EntityVisual.java:5-6](file://common/src/api/java/dev/engine_room/flywheel/api/visual/EntityVisual.java#L5-L6)

章节来源
- [EntityVisualizer.java:1-28](file://common/src/api/java/dev/engine_room/flywheel/api/visualization/EntityVisualizer.java#L1-L28)
- [VisualizationContext.java:1-40](file://common/src/api/java/dev/engine_room/flywheel/api/visualization/VisualizationContext.java#L1-L40)

### 管理器与存储：生命周期与状态同步
- VisualManagerImpl<T,S>：维护事务队列（ADD/REMOVE/UPDATE），在 frame/tick 时调用 Storage 的对应方法。
- EntityStorage：判断 willAccept(entity)（存活、可可视化、有层级），并通过 VisualizationHelper.getVisualizer(entity).createVisual(...) 创建 EntityVisual。
- VisualizationManagerImpl：编排 LateInit 中的帧/刻计划，构建 DynamicVisual.Context（含视锥体与距离限频），并在帧末调用 engine.render。

```mermaid
flowchart TD
Start(["开始"]) --> CheckAccept["willAccept(entity)?"]
CheckAccept --> |否| Skip["跳过该实体"]
CheckAccept --> |是| CreateVisual["visualizer.createVisual(ctx, entity, partialTick)"]
CreateVisual --> Store["storage.add/update/remove"]
Store --> FrameTick{"帧/刻阶段?"}
FrameTick --> |帧| FramePlan["processQueue(partialTick) + storage.framePlan()"]
FrameTick --> |刻| TickPlan["processQueue(1) + storage.tickPlan()"]
FramePlan --> Render["engine.render(context)"]
TickPlan --> End(["结束"])
Render --> End
Skip --> End
```

图表来源
- [VisualManagerImpl.java:58-78](file://common/src/main/java/dev/engine_room/flywheel/impl/visualization/VisualManagerImpl.java#L58-L78)
- [EntityStorage.java:11-32](file://common/src/main/java/dev/engine_room/flywheel/impl/visualization/storage/EntityStorage.java#L11-L32)
- [VisualizationManagerImpl.java:112-133](file://common/src/main/java/dev/engine_room/flywheel/impl/visualization/VisualizationManagerImpl.java#L112-L133)

章节来源
- [VisualManagerImpl.java:1-99](file://common/src/main/java/dev/engine_room/flywheel/impl/visualization/VisualManagerImpl.java#L1-L99)
- [EntityStorage.java:1-34](file://common/src/main/java/dev/engine_room/flywheel/impl/visualization/storage/EntityStorage.java#L1-L34)
- [VisualizationManagerImpl.java:1-385](file://common/src/main/java/dev/engine_room/flywheel/impl/visualization/VisualizationManagerImpl.java#L1-L385)

### 帧上下文与距离限频
- DynamicVisualContextImpl：封装 camera、frustum、partialTick、limiter，供 DynamicVisual.planFrame 使用。
- DistanceUpdateLimiterImpl：扩展 shouldUpdate 并提供 tick() 以推进限频状态；默认由配置决定使用 BandedPrimeLimiter 或 NonLimiter。

```mermaid
classDiagram
class DynamicVisualContextImpl {
+camera() Camera
+frustum() FrustumIntersection
+partialTick() float
+limiter() DistanceUpdateLimiter
}
class DistanceUpdateLimiterImpl {
+shouldUpdate(distanceSquared) bool
+tick() void
}
class DistanceUpdateLimiter {
+shouldUpdate(distanceSquared) bool
}
DynamicVisualContextImpl --> DistanceUpdateLimiter : "引用"
DistanceUpdateLimiterImpl ..|> DistanceUpdateLimiter
```

图表来源
- [DynamicVisualContextImpl.java:9-11](file://common/src/main/java/dev/engine_room/flywheel/impl/visual/DynamicVisualContextImpl.java#L9-L11)
- [DistanceUpdateLimiterImpl.java:5-10](file://common/src/main/java/dev/engine_room/flywheel/impl/visual/DistanceUpdateLimiterImpl.java#L5-L10)
- [DistanceUpdateLimiter.java:9-17](file://common/src/api/java/dev/engine_room/flywheel/api/visual/DistanceUpdateLimiter.java#L9-L17)

章节来源
- [DynamicVisualContextImpl.java:1-12](file://common/src/main/java/dev/engine_room/flywheel/impl/visual/DynamicVisualContextImpl.java#L1-L12)
- [DistanceUpdateLimiterImpl.java:1-11](file://common/src/main/java/dev/engine_room/flywheel/impl/visual/DistanceUpdateLimiterImpl.java#L1-L11)
- [DistanceUpdateLimiter.java:1-18](file://common/src/api/java/dev/engine_room/flywheel/api/visual/DistanceUpdateLimiter.java#L1-L18)

### 注册表与实体类型扩展
- VisualizerRegistryImpl：通过扩展点获取/设置 EntityType 对应的 EntityVisualizer，支持按实体类型定制可视化。

```mermaid
sequenceDiagram
participant App as "应用代码"
participant Reg as "VisualizerRegistryImpl"
participant Ext as "EntityTypeExtension"
participant Viz as "EntityVisualizer"
App->>Reg : "getVisualizer(EntityType)"
Reg->>Ext : "flywheel$getVisualizer()"
Ext-->>Reg : "返回 EntityVisualizer"
Reg-->>App : "返回 EntityVisualizer"
```

图表来源
- [VisualizerRegistryImpl.java:22-24](file://common/src/main/java/dev/engine_room/flywheel/impl/visualization/VisualizerRegistryImpl.java#L22-L24)

章节来源
- [VisualizerRegistryImpl.java:1-36](file://common/src/main/java/dev/engine_room/flywheel/impl/visualization/VisualizerRegistryImpl.java#L1-L36)

## 依赖关系分析
- API 层与实现层解耦：EntityVisual、EntityVisualizer、VisualizationContext、VisualManager 等接口位于 api 包，具体实现位于 impl 包。
- 管理器依赖存储：VisualizationManagerImpl 持有多个 VisualManagerImpl（BlockEntity/Entity/Effect），每个 VisualManagerImpl 持有对应 Storage。
- 帧/刻计划编排：VisualizationManagerImpl 通过 Plan 组合块，先处理队列再调用 storage 的 framePlan/tickPlan，最后交由 Engine 渲染。
- 距离限频与视锥剔除：DynamicVisual.Context 提供 limiter 与 frustum，供可视化实现按需优化。

```mermaid
graph LR
VM["VisualizationManagerImpl"] --> VME["VisualManagerImpl<Entity>"]
VME --> ES["EntityStorage"]
VM --> ENG["Engine"]
VME --> Q["事务队列"]
VM --> CTX["DynamicVisualContextImpl"]
VM --> LIM["DistanceUpdateLimiterImpl"]
```

图表来源
- [VisualizationManagerImpl.java:73-93](file://common/src/main/java/dev/engine_room/flywheel/impl/visualization/VisualizationManagerImpl.java#L73-L93)
- [VisualManagerImpl.java:16-23](file://common/src/main/java/dev/engine_room/flywheel/impl/visualization/VisualManagerImpl.java#L16-L23)
- [EntityStorage.java:9-18](file://common/src/main/java/dev/engine_room/flywheel/impl/visualization/storage/EntityStorage.java#L9-L18)
- [DynamicVisualContextImpl.java:9-11](file://common/src/main/java/dev/engine_room/flywheel/impl/visual/DynamicVisualContextImpl.java#L9-L11)
- [DistanceUpdateLimiterImpl.java:5-10](file://common/src/main/java/dev/engine_room/flywheel/impl/visual/DistanceUpdateLimiterImpl.java#L5-L10)

章节来源
- [VisualizationManagerImpl.java:1-385](file://common/src/main/java/dev/engine_room/flywheel/impl/visualization/VisualizationManagerImpl.java#L1-L385)
- [VisualManagerImpl.java:1-99](file://common/src/main/java/dev/engine_room/flywheel/impl/visualization/VisualManagerImpl.java#L1-L99)
- [EntityStorage.java:1-34](file://common/src/main/java/dev/engine_room/flywheel/impl/visualization/storage/EntityStorage.java#L1-L34)

## 性能考量
- 距离限频：通过 DistanceUpdateLimiter.shouldUpdate(distanceSquared) 避免远距离实体的频繁更新，默认可由配置启用分带质数限频。
- 视锥剔除：DynamicVisual.Context.frustum() 可用于快速剔除不可见实例，减少不必要的计算与上传。
- 计划并行：DynamicVisual.planFrame 与 TickableVisual.planTick 的 Plan 可在任务执行器中并行化，注意外部状态同步。
- 队列批处理：VisualManagerImpl 使用并发队列批量处理 ADD/REMOVE/UPDATE，降低锁竞争与开销。
- 渲染原点：VisualizationContext.renderOrigin 用于缓解大坐标浮点精度问题，确保远距离渲染稳定性。

[本节为通用指导，不直接分析具体文件]

## 故障排查指南
- 实体未渲染：检查 EntityStorage.willAccept(entity) 是否返回 false（实体死亡、不可可视化、无层级）。
- 跳过原版渲染：确认 EntityVisualizer.skipVanillaRender(entity) 返回值是否符合预期。
- 更新频率异常：查看 DistanceUpdateLimiterImpl.tick() 是否被正确调用，以及配置 limitUpdates 是否开启。
- 帧/刻顺序问题：VisualizationManagerImpl 通过 Flag 同步帧与刻的执行顺序，确保 tick 完成后才进入 beginFrame。
- 资源释放：确保 EntityVisual.delete() 在生命周期结束时被调用，避免内存泄漏。

章节来源
- [EntityStorage.java:21-32](file://common/src/main/java/dev/engine_room/flywheel/impl/visualization/storage/EntityStorage.java#L21-L32)
- [EntityVisualizer.java:22-27](file://common/src/api/java/dev/engine_room/flywheel/api/visualization/EntityVisualizer.java#L22-L27)
- [DistanceUpdateLimiterImpl.java:5-10](file://common/src/main/java/dev/engine_room/flywheel/impl/visual/DistanceUpdateLimiterImpl.java#L5-L10)
- [VisualizationManagerImpl.java:245-277](file://common/src/main/java/dev/engine_room/flywheel/impl/visualization/VisualizationManagerImpl.java#L245-L277)
- [Visual.java:22-25](file://common/src/api/java/dev/engine_room/flywheel/api/visual/Visual.java#L22-L25)

## 结论
EntityVisual 体系通过清晰的接口分层与计划编排，实现了高效、可扩展的实体可视化方案。借助 EntityVisualizer、VisualizationContext、VisualManager 与 Storage 的组合，开发者可以灵活地为不同实体类型定制渲染行为，同时利用距离限频与视锥剔除提升性能。遵循生命周期管理与线程安全约定，可实现稳定可靠的可视化效果。

[本节为总结性内容，不直接分析具体文件]

## 附录：实现示例与最佳实践
以下为实现 EntityVisual 的参考步骤与要点（不包含具体代码片段，仅给出路径指引）：
- 注册实体可视化器
  - 通过 VisualizerRegistryImpl.setVisualizer(EntityType, EntityVisualizer) 为特定实体类型绑定可视化器。
  - 在 EntityVisualizer.createVisual(ctx, entity, partialTick) 中使用 ctx.instancerProvider() 获取 Instancer 并绑定模型与材质。
  - 若需跳过原版渲染，实现 skipVanillaRender(entity) 返回 true。
- 构建 EntityVisual
  - 实现 update(partialTick) 用于 GPU 驱动的简单动画或属性更新。
  - 如需复杂 CPU 动画或实例化操作，实现 DynamicVisual.planFrame()，在 Context.limiter.shouldUpdate() 下按需更新。
  - 对于低频状态（如 AI 目标变化），实现 TickableVisual.planTick() 更新。
- 位置、旋转、缩放与动画同步
  - 在帧计划中读取实体位置/旋转/缩放，通过 Instancer/Instance 写入矩阵或顶点属性。
  - 使用 VisualizationContext.renderOrigin 校正世界坐标，避免浮点误差。
  - 使用 Context.frustum() 进行可见性裁剪，减少无效更新。
- 纹理与材质管理
  - 通过 InstancerProvider 获取合适的 Instancer，绑定纹理与材质（Material）。
  - 对动态纹理，考虑在帧计划中更新缓冲，避免阻塞主线程。
- 特效渲染
  - 使用 Effect 相关接口与存储（EffectStorage）管理粒子或特效。
  - 在 LightUpdatedVisual/ShaderLightVisual 场景下，响应光照更新，刷新着色器所需数据。
- 生命周期管理
  - 在 EntityStorage.willAccept(entity) 为真时创建 EntityVisual。
  - 当实体死亡或不再可可视化时，调用 queueRemove(obj) 触发删除。
  - 在 EntityVisual.delete() 中释放所有资源（缓冲、纹理、句柄）。

章节来源
- [EntityVisualizer.java:11-27](file://common/src/api/java/dev/engine_room/flywheel/api/visualization/EntityVisualizer.java#L11-L27)
- [EntityStorage.java:11-32](file://common/src/main/java/dev/engine_room/flywheel/impl/visualization/storage/EntityStorage.java#L11-L32)
- [VisualizationContext.java:11-39](file://common/src/api/java/dev/engine_room/flywheel/api/visualization/VisualizationContext.java#L11-L39)
- [DynamicVisual.java:17-43](file://common/src/api/java/dev/engine_room/flywheel/api/visual/DynamicVisual.java#L17-L43)
- [TickableVisual.java:13-33](file://common/src/api/java/dev/engine_room/flywheel/api/visual/TickableVisual.java#L13-L33)
- [Visual.java:11-25](file://common/src/api/java/dev/engine_room/flywheel/api/visual/Visual.java#L11-L25)