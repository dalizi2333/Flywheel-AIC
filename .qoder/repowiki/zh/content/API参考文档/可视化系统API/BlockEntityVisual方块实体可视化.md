# BlockEntityVisual方块实体可视化

<cite>
**本文引用的文件**   
- [BlockEntityVisual.java](file://common/src/api/java/dev/engine_room/flywheel/api/visual/BlockEntityVisual.java)
- [BlockEntityVisualizer.java](file://common/src/api/java/dev/engine_room/flywheel/api/visualization/BlockEntityVisualizer.java)
- [VisualizationContext.java](file://common/src/api/java/dev/engine_room/flywheel/api/visualization/VisualizationContext.java)
- [VisualizationManager.java](file://common/src/api/java/dev/engine_room/flywheel/api/visualization/VisualizationManager.java)
- [VisualManager.java](file://common/src/api/java/dev/engine_room/flywheel/api/visualization/VisualManager.java)
- [Visual.java](file://common/src/api/java/dev/engine_room/flywheel/api/visual/Visual.java)
- [DynamicVisual.java](file://common/src/api/java/dev/engine_room/flywheel/api/visual/DynamicVisual.java)
- [TickableVisual.java](file://common/src/api/java/dev/engine_room/flywheel/api/visual/TickableVisual.java)
- [BlockEntityStorage.java](file://common/src/main/java/dev/engine_room/flywheel/impl/visualization/storage/BlockEntityStorage.java)
- [VisualManagerImpl.java](file://common/src/main/java/dev/engine_room/flywheel/impl/visualization/VisualManagerImpl.java)
- [VisualizationManagerImpl.java](file://common/src/main/java/dev/engine_room/flywheel/impl/visualization/VisualizationManagerImpl.java)
- [BlockEntityMixin.java](file://common/src/main/java/dev/engine_room/flywheel/impl/mixin/visualmanage/BlockEntityMixin.java)
- [BlockEntityTypeExtension.java](file://common/src/main/java/dev/engine_room/flywheel/impl/extension/BlockEntityTypeExtension.java)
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
本文件围绕 Flywheel 的 BlockEntityVisual 接口与相关可视化体系，系统化阐述 Minecraft 方块实体的可视化抽象、生命周期管理、坐标转换与视锥剔除优化、渲染管道集成方式，以及批处理与 LOD 等性能技巧。文档面向希望为自定义方块实体提供高性能可视化的开发者，既包含高层概念，也给出代码级路径以便快速定位实现细节。

## 项目结构
Flywheel 将“可视化”能力分为 API 层与实现层：
- API 层定义通用接口：Visual、BlockEntityVisual、BlockEntityVisualizer、VisualizationContext、VisualizationManager、VisualManager 等。
- 实现层负责调度、存储、帧计划、任务执行、视锥剔除、光照更新、破坏动画等。

```mermaid
graph TB
subgraph "API层"
A["Visual"]
B["BlockEntityVisual"]
C["BlockEntityVisualizer"]
D["VisualizationContext"]
E["VisualizationManager"]
F["VisualManager<T>"]
G["DynamicVisual"]
H["TickableVisual"]
end
subgraph "实现层"
I["VisualizationManagerImpl"]
J["VisualManagerImpl"]
K["BlockEntityStorage"]
L["BlockEntityMixin"]
M["BlockEntityTypeExtension"]
end
A --> B
C --> B
D --> C
E --> F
I --> J
J --> K
L --> I
M --> C
```

图表来源
- [BlockEntityVisual.java:1-32](file://common/src/api/java/dev/engine_room/flywheel/api/visual/BlockEntityVisual.java#L1-L32)
- [BlockEntityVisualizer.java:1-28](file://common/src/api/java/dev/engine_room/flywheel/api/visualization/BlockEntityVisualizer.java#L1-L28)
- [VisualizationContext.java:1-40](file://common/src/api/java/dev/engine_room/flywheel/api/visualization/VisualizationContext.java#L1-L40)
- [VisualizationManager.java:1-78](file://common/src/api/java/dev/engine_room/flywheel/api/visualization/VisualizationManager.java#L1-L78)
- [VisualManager.java:1-20](file://common/src/api/java/dev/engine_room/flywheel/api/visualization/VisualManager.java#L1-L20)
- [Visual.java:1-26](file://common/src/api/java/dev/engine_room/flywheel/api/visual/Visual.java#L1-L26)
- [DynamicVisual.java:1-44](file://common/src/api/java/dev/engine_room/flywheel/api/visual/DynamicVisual.java#L1-L44)
- [TickableVisual.java:1-34](file://common/src/api/java/dev/engine_room/flywheel/api/visual/TickableVisual.java#L1-L34)
- [VisualizationManagerImpl.java:1-385](file://common/src/main/java/dev/engine_room/flywheel/impl/visualization/VisualizationManagerImpl.java#L1-L385)
- [VisualManagerImpl.java:1-99](file://common/src/main/java/dev/engine_room/flywheel/impl/visualization/VisualManagerImpl.java#L1-L99)
- [BlockEntityStorage.java:1-82](file://common/src/main/java/dev/engine_room/flywheel/impl/visualization/storage/BlockEntityStorage.java#L1-L82)
- [BlockEntityMixin.java:1-30](file://common/src/main/java/dev/engine_room/flywheel/impl/mixin/visualmanage/BlockEntityMixin.java#L1-L30)
- [BlockEntityTypeExtension.java:1-14](file://common/src/main/java/dev/engine_room/flywheel/impl/extension/BlockEntityTypeExtension.java#L1-L14)

章节来源
- [BlockEntityVisual.java:1-32](file://common/src/api/java/dev/engine_room/flywheel/api/visual/BlockEntityVisual.java#L1-L32)
- [VisualizationManagerImpl.java:1-385](file://common/src/main/java/dev/engine_room/flywheel/impl/visualization/VisualizationManagerImpl.java#L1-L385)

## 核心组件
- BlockEntityVisual：与特定方块实体绑定的可视化抽象，声明了收集“破坏时叠加实例”的方法，用于破碎动画。
- BlockEntityVisualizer：按方块实体类型注册可视化器，负责创建具体可视化对象并决定是否跳过原版渲染。
- VisualizationContext：创建可视化时的上下文，提供 InstancerProvider、renderOrigin（渲染原点）和嵌入组合能力。
- VisualizationManager：层级可视化管理器，暴露块实体/实体/特效三类 VisualManager，并提供渲染调度器。
- VisualManager<T>：对某一类游戏对象的增删改队列化管理与统计。
- Visual / DynamicVisual / TickableVisual：基础更新与生命周期钩子，支持每帧与每刻的任务计划。

章节来源
- [BlockEntityVisual.java:1-32](file://common/src/api/java/dev/engine_room/flywheel/api/visual/BlockEntityVisual.java#L1-L32)
- [BlockEntityVisualizer.java:1-28](file://common/src/api/java/dev/engine_room/flywheel/api/visualization/BlockEntityVisualizer.java#L1-L28)
- [VisualizationContext.java:1-40](file://common/src/api/java/dev/engine_room/flywheel/api/visualization/VisualizationContext.java#L1-L40)
- [VisualizationManager.java:1-78](file://common/src/api/java/dev/engine_room/flywheel/api/visualization/VisualizationManager.java#L1-L78)
- [VisualManager.java:1-20](file://common/src/api/java/dev/engine_room/flywheel/api/visualization/VisualManager.java#L1-L20)
- [Visual.java:1-26](file://common/src/api/java/dev/engine_room/flywheel/api/visual/Visual.java#L1-L26)
- [DynamicVisual.java:1-44](file://common/src/api/java/dev/engine_room/flywheel/api/visual/DynamicVisual.java#L1-L44)
- [TickableVisual.java:1-34](file://common/src/api/java/dev/engine_room/flywheel/api/visual/TickableVisual.java#L1-L34)

## 架构总览
下图展示了从方块实体生命周期事件到可视化创建、更新与渲染的整体流程，包括视锥剔除、坐标转换与破坏动画。

```mermaid
sequenceDiagram
participant BE as "方块实体(BlockEntity)"
participant Mixin as "BlockEntityMixin"
participant VM as "VisualizationManagerImpl"
participant VMI as "VisualManagerImpl<BlockEntity>"
participant Storage as "BlockEntityStorage"
participant VizCtx as "VisualizationContext"
participant Engine as "后端引擎(Engine)"
BE->>Mixin : setRemoved()
Mixin->>VM : blockEntities().queueRemove(this)
Note over VM,VMI : 帧/刻计划中消费队列
VMI->>Storage : remove(obj)
Storage-->>VMI : 清理位置映射与资源
VM->>VM : onStartLevelRender(ctx)
VM->>VMI : framePlan(ctx) 执行
VMI->>Storage : recreateAll/update
Storage->>VizCtx : createVisual(...)
Storage-->>VMI : 返回可视化实例
VMI-->>VM : 完成帧计划
VM->>Engine : render(ctx)
VM->>VM : beforeCrumbling(ctx, destructionProgress)
VM->>Storage : visualAtPos(pos)
Storage-->>VM : 对应可视化
VM->>BE : collectCrumblingInstances(consumer)
VM-->>Engine : 提交破坏叠加实例
```

图表来源
- [BlockEntityMixin.java:1-30](file://common/src/main/java/dev/engine_room/flywheel/impl/mixin/visualmanage/BlockEntityMixin.java#L1-L30)
- [VisualizationManagerImpl.java:1-385](file://common/src/main/java/dev/engine_room/flywheel/impl/visualization/VisualizationManagerImpl.java#L1-L385)
- [VisualManagerImpl.java:1-99](file://common/src/main/java/dev/engine_room/flywheel/impl/visualization/VisualManagerImpl.java#L1-L99)
- [BlockEntityStorage.java:1-82](file://common/src/main/java/dev/engine_room/flywheel/impl/visualization/storage/BlockEntityStorage.java#L1-L82)
- [VisualizationContext.java:1-40](file://common/src/api/java/dev/engine_room/flywheel/api/visualization/VisualizationContext.java#L1-L40)

## 详细组件分析

### BlockEntityVisual 接口与生命周期
- 生命周期绑定：与方块实体同生共灭；当方块状态变化但实体未移除时，视觉会被销毁并重建，因此可假定其生命周期内方块状态不变。
- 破坏动画：通过 collectCrumblingInstances 回调收集需要叠加破碎效果的实例。
- 生命周期事件注入：通过 BlockEntityMixin 在 setRemoved 尾部拦截，向 VisualizationManager 排队删除。

```mermaid
classDiagram
class BlockEntityVisual {
+collectCrumblingInstances(consumer) void
}
class Visual {
+update(partialTick) void
+delete() void
}
class BlockEntityVisualizer {
+createVisual(ctx, blockEntity, partialTick) BlockEntityVisual
+skipVanillaRender(blockEntity) boolean
}
class VisualizationContext {
+instancerProvider() InstancerProvider
+renderOrigin() Vec3i
+createEmbedding(renderOrigin) VisualEmbedding
}
BlockEntityVisual <|-- DynamicVisual
BlockEntityVisual <|-- TickableVisual
BlockEntityVisualizer --> BlockEntityVisual : "创建"
BlockEntityVisualizer --> VisualizationContext : "使用"
```

图表来源
- [BlockEntityVisual.java:1-32](file://common/src/api/java/dev/engine_room/flywheel/api/visual/BlockEntityVisual.java#L1-L32)
- [BlockEntityVisualizer.java:1-28](file://common/src/api/java/dev/engine_room/flywheel/api/visualization/BlockEntityVisualizer.java#L1-L28)
- [VisualizationContext.java:1-40](file://common/src/api/java/dev/engine_room/flywheel/api/visualization/VisualizationContext.java#L1-L40)
- [Visual.java:1-26](file://common/src/api/java/dev/engine_room/flywheel/api/visual/Visual.java#L1-L26)
- [DynamicVisual.java:1-44](file://common/src/api/java/dev/engine_room/flywheel/api/visual/DynamicVisual.java#L1-L44)
- [TickableVisual.java:1-34](file://common/src/api/java/dev/engine_room/flywheel/api/visual/TickableVisual.java#L1-L34)

章节来源
- [BlockEntityVisual.java:1-32](file://common/src/api/java/dev/engine_room/flywheel/api/visual/BlockEntityVisual.java#L1-L32)
- [BlockEntityMixin.java:1-30](file://common/src/main/java/dev/engine_room/flywheel/impl/mixin/visualmanage/BlockEntityMixin.java#L1-L30)

### 坐标转换与视锥剔除
- 渲染原点：VisualizationContext.renderOrigin 提供世界原点的偏移，所有模型以该点为 (0,0,0) 渲染，实际世界坐标需减去 renderOrigin，避免远距浮点精度问题。
- 视锥剔除：DynamicVisual.Context.frustum 提供裁剪体，结合 DistanceUpdateLimiter 控制更新频率，减少不必要的 CPU 计算。
- 距离限制：VisualizationManagerImpl 根据配置选择限流策略（分带质数或无限制），降低频繁更新开销。

```mermaid
flowchart TD
Start(["进入帧计划"]) --> GetOrigin["获取渲染原点<br/>ctx.camera().position()"]
GetOrigin --> BuildVP["构建视图投影矩阵并平移至原点"]
BuildVP --> Frustum["构造FrustumIntersection"]
Frustum --> UpdateLoop{"是否超出距离阈值?"}
UpdateLoop --> |是| Skip["跳过更新/剔除"]
UpdateLoop --> |否| Apply["应用实例更新/动画"]
Apply --> End(["结束"])
Skip --> End
```

图表来源
- [VisualizationContext.java:1-40](file://common/src/api/java/dev/engine_room/flywheel/api/visualization/VisualizationContext.java#L1-L40)
- [DynamicVisual.java:1-44](file://common/src/api/java/dev/engine_room/flywheel/api/visual/DynamicVisual.java#L1-L44)
- [VisualizationManagerImpl.java:156-163](file://common/src/main/java/dev/engine_room/flywheel/impl/visualization/VisualizationManagerImpl.java#L156-L163)
- [VisualizationManagerImpl.java:135-145](file://common/src/main/java/dev/engine_room/flywheel/impl/visualization/VisualizationManagerImpl.java#L135-L145)

章节来源
- [VisualizationContext.java:1-40](file://common/src/api/java/dev/engine_room/flywheel/api/visualization/VisualizationContext.java#L1-L40)
- [VisualizationManagerImpl.java:135-145](file://common/src/main/java/dev/engine_room/flywheel/impl/visualization/VisualizationManagerImpl.java#L135-L145)
- [VisualizationManagerImpl.java:156-163](file://common/src/main/java/dev/engine_room/flywheel/impl/visualization/VisualizationManagerImpl.java#L156-L163)

### 方块实体到世界坐标转换机制
- 在创建可视化时，VisualizationContext.renderOrigin 作为基准原点，所有模型坐标应基于“方块坐标 - renderOrigin”进行绘制。
- 若需要组合多个可视化，可使用 VisualizationContext.createEmbedding(renderOrigin) 生成嵌入对象，便于统一变换与批量绘制。

章节来源
- [VisualizationContext.java:1-40](file://common/src/api/java/dev/engine_room/flywheel/api/visualization/VisualizationContext.java#L1-L40)

### 区块加载、卸载与实体销毁处理
- 区块加载：VisualizationManagerImpl 初始化时会扫描已加载实体并加入队列，确保可见性。
- 区块卸载：当区块被卸载时，对应的可视化由存储层与 VisualManagerImpl 的队列机制在帧/刻计划中安全移除。
- 实体销毁：BlockEntityMixin 在 setRemoved 尾部调用 VisualizationManager.blockEntities().queueRemove，延迟到主线程计划中执行，避免跨线程风险。

```mermaid
sequenceDiagram
participant Chunk as "区块"
participant VM as "VisualizationManagerImpl"
participant VMI as "VisualManagerImpl"
participant Storage as "BlockEntityStorage"
Chunk->>VM : 初始化/加载
VM->>VMI : queueAdd(已有实体)
VMI->>Storage : add(ctx, obj, partialTick)
Storage-->>VMI : 建立位置映射与可视化实例
Chunk->>VM : 卸载
VM->>VMI : 队列移除/重建
VMI->>Storage : remove(obj)/recreateAll()
Storage-->>VMI : 清理映射与资源
```

图表来源
- [VisualizationManagerImpl.java:89-93](file://common/src/main/java/dev/engine_room/flywheel/impl/visualization/VisualizationManagerImpl.java#L89-L93)
- [BlockEntityMixin.java:20-28](file://common/src/main/java/dev/engine_room/flywheel/impl/mixin/visualmanage/BlockEntityMixin.java#L20-L28)
- [VisualManagerImpl.java:35-68](file://common/src/main/java/dev/engine_room/flywheel/impl/visualization/VisualManagerImpl.java#L35-L68)
- [BlockEntityStorage.java:64-68](file://common/src/main/java/dev/engine_room/flywheel/impl/visualization/storage/BlockEntityStorage.java#L64-L68)

章节来源
- [VisualizationManagerImpl.java:89-93](file://common/src/main/java/dev/engine_room/flywheel/impl/visualization/VisualizationManagerImpl.java#L89-L93)
- [BlockEntityMixin.java:20-28](file://common/src/main/java/dev/engine_room/flywheel/impl/mixin/visualmanage/BlockEntityMixin.java#L20-L28)
- [VisualManagerImpl.java:35-68](file://common/src/main/java/dev/engine_room/flywheel/impl/visualization/VisualManagerImpl.java#L35-L68)
- [BlockEntityStorage.java:64-68](file://common/src/main/java/dev/engine_room/flywheel/impl/visualization/storage/BlockEntityStorage.java#L64-L68)

### 与渲染管道的集成
- 渲染入口：VisualizationManager.RenderDispatcher.onStartLevelRender/afterEntities/beforeCrumbling 分别对应开始帧、实体后渲染、破坏前阶段。
- 帧计划：VisualizationManagerImpl 构建 framePlan，先根据相机与渲染原点重建或更新可视化，再调用 Engine.render。
- 破坏动画：beforeCrumbling 阶段收集各位置的可视化实例，提交给 Engine.renderCrumbling。

```mermaid
sequenceDiagram
participant MC as "Minecraft渲染管线"
participant RD as "RenderDispatcher"
participant VM as "VisualizationManagerImpl"
participant Engine as "Engine"
MC->>RD : onStartLevelRender(ctx)
RD->>VM : beginFrame(ctx)
VM->>VM : framePlan.execute(ctx)
VM->>Engine : render(ctx)
MC->>RD : afterEntities(ctx)
RD->>VM : render(ctx)
MC->>RD : beforeCrumbling(ctx, progress)
RD->>VM : renderCrumbling(ctx, progress)
VM->>Engine : renderCrumbling(ctx, blocks)
```

图表来源
- [VisualizationManager.java:48-76](file://common/src/api/java/dev/engine_room/flywheel/api/visualization/VisualizationManager.java#L48-L76)
- [VisualizationManagerImpl.java:364-379](file://common/src/main/java/dev/engine_room/flywheel/impl/visualization/VisualizationManagerImpl.java#L364-L379)
- [VisualizationManagerImpl.java:259-277](file://common/src/main/java/dev/engine_room/flywheel/impl/visualization/VisualizationManagerImpl.java#L259-L277)
- [VisualizationManagerImpl.java:279-322](file://common/src/main/java/dev/engine_room/flywheel/impl/visualization/VisualizationManagerImpl.java#L279-L322)

章节来源
- [VisualizationManager.java:48-76](file://common/src/api/java/dev/engine_room/flywheel/api/visualization/VisualizationManager.java#L48-L76)
- [VisualizationManagerImpl.java:259-277](file://common/src/main/java/dev/engine_room/flywheel/impl/visualization/VisualizationManagerImpl.java#L259-L277)
- [VisualizationManagerImpl.java:279-322](file://common/src/main/java/dev/engine_room/flywheel/impl/visualization/VisualizationManagerImpl.java#L279-L322)

### 完整示例：如何实现方块实体可视化
以下为实现一个方块实体可视化的步骤与要点（以路径引用代替代码片段）：
- 注册可视化器：通过 BlockEntityVisualizer 为方块实体类型提供 createVisual 与 skipVanillaRender。
  - 参考：[BlockEntityVisualizer.java:11-27](file://common/src/api/java/dev/engine_room/flywheel/api/visualization/BlockEntityVisualizer.java#L11-L27)
- 创建可视化：在 createVisual 中使用 VisualizationContext.instancerProvider() 获取 InstancerProvider，读取方块实体数据（如 NBT）并绑定模型与材质。
  - 参考：[VisualizationContext.java:11-15](file://common/src/api/java/dev/engine_room/flywheel/api/visualization/VisualizationContext.java#L11-L15)
- 坐标与变换：所有模型以 VisualizationContext.renderOrigin() 为原点绘制，实际世界坐标 = 方块坐标 - renderOrigin。
  - 参考：[VisualizationContext.java:18-29](file://common/src/api/java/dev/engine_room/flywheel/api/visualization/VisualizationContext.java#L18-L29)
- 动态更新：如需每帧更新，实现 DynamicVisual.planFrame()，利用 Context.frustum() 与 limiter() 做视锥剔除与距离限流。
  - 参考：[DynamicVisual.java:17-43](file://common/src/api/java/dev/engine_room/flywheel/api/visual/DynamicVisual.java#L17-L43)
- 每刻更新：如需每刻更新，实现 TickableVisual.planTick()。
  - 参考：[TickableVisual.java:13-33](file://common/src/api/java/dev/engine_room/flywheel/api/visual/TickableVisual.java#L13-L33)
- 破坏动画：实现 BlockEntityVisual.collectCrumblingInstances(consumer)，收集需要叠加破碎效果的 Instance。
  - 参考：[BlockEntityVisual.java:22-31](file://common/src/api/java/dev/engine_room/flywheel/api/visual/BlockEntityVisual.java#L22-L31)
- 跳过原版渲染：在 skipVanillaRender 中返回 true，交由 Flywheel 接管渲染。
  - 参考：[BlockEntityVisualizer.java:21-27](file://common/src/api/java/dev/engine_room/flywheel/api/visualization/BlockEntityVisualizer.java#L21-L27)

章节来源
- [BlockEntityVisualizer.java:11-27](file://common/src/api/java/dev/engine_room/flywheel/api/visualization/BlockEntityVisualizer.java#L11-L27)
- [VisualizationContext.java:11-29](file://common/src/api/java/dev/engine_room/flywheel/api/visualization/VisualizationContext.java#L11-L29)
- [DynamicVisual.java:17-43](file://common/src/api/java/dev/engine_room/flywheel/api/visual/DynamicVisual.java#L17-L43)
- [TickableVisual.java:13-33](file://common/src/api/java/dev/engine_room/flywheel/api/visual/TickableVisual.java#L13-L33)
- [BlockEntityVisual.java:22-31](file://common/src/api/java/dev/engine_room/flywheel/api/visual/BlockEntityVisual.java#L22-L31)

## 依赖关系分析
- BlockEntityStorage 维护方块实体到可视化的位置映射，并在 willAccept 中检查实体有效性、区块存在性等条件。
- VisualManagerImpl 通过队列缓冲增删改操作，在帧/刻计划中批量处理，保证线程安全与一致性。
- VisualizationManagerImpl 协调三类可视化（块实体、实体、特效）的生命周期与渲染计划，并处理光照更新与破坏动画。

```mermaid
graph LR
VM["VisualizationManagerImpl"] --> VMI_BE["VisualManagerImpl<BlockEntity>"]
VM --> VMI_ENT["VisualManagerImpl<Entity>"]
VM --> VMI_EFF["VisualManagerImpl<Effect>"]
VMI_BE --> BE_STORAGE["BlockEntityStorage"]
VMI_ENT --> ENT_STORAGE["EntityStorage"]
VMI_EFF --> EFF_STORAGE["EffectStorage"]
BE_MIXIN["BlockEntityMixin"] --> VM
TYPE_EXT["BlockEntityTypeExtension"] --> VISUALIZER["BlockEntityVisualizer"]
```

图表来源
- [VisualizationManagerImpl.java:73-93](file://common/src/main/java/dev/engine_room/flywheel/impl/visualization/VisualizationManagerImpl.java#L73-L93)
- [VisualManagerImpl.java:16-23](file://common/src/main/java/dev/engine_room/flywheel/impl/visualization/VisualManagerImpl.java#L16-L23)
- [BlockEntityStorage.java:15-45](file://common/src/main/java/dev/engine_room/flywheel/impl/visualization/storage/BlockEntityStorage.java#L15-L45)
- [BlockEntityMixin.java:20-28](file://common/src/main/java/dev/engine_room/flywheel/impl/mixin/visualmanage/BlockEntityMixin.java#L20-L28)
- [BlockEntityTypeExtension.java:8-13](file://common/src/main/java/dev/engine_room/flywheel/impl/extension/BlockEntityTypeExtension.java#L8-L13)

章节来源
- [VisualizationManagerImpl.java:73-93](file://common/src/main/java/dev/engine_room/flywheel/impl/visualization/VisualizationManagerImpl.java#L73-L93)
- [VisualManagerImpl.java:16-23](file://common/src/main/java/dev/engine_room/flywheel/impl/visualization/VisualManagerImpl.java#L16-L23)
- [BlockEntityStorage.java:15-45](file://common/src/main/java/dev/engine_room/flywheel/impl/visualization/storage/BlockEntityStorage.java#L15-L45)
- [BlockEntityMixin.java:20-28](file://common/src/main/java/dev/engine_room/flywheel/impl/mixin/visualmanage/BlockEntityMixin.java#L20-L28)
- [BlockEntityTypeExtension.java:8-13](file://common/src/main/java/dev/engine_room/flywheel/impl/extension/BlockEntityTypeExtension.java#L8-L13)

## 性能考量
- 批处理与实例化：通过 InstancerProvider 获取 Instancer，批量写入 Instance，减少绘制调用。
- 视锥剔除与距离限流：DynamicVisual.Context.frustum 与 DistanceUpdateLimiter 共同作用，避免对不可见或过远对象进行更新。
- 光照更新优化：仅标记受影响的 GPU 光照区块，按需刷新，减少全局重算。
- 任务并行：VisualizationManagerImpl 使用 FlwTaskExecutor 与 Plan 组合，将 tick 与 frame 计划解耦，提升吞吐。
- LOD 建议：在 DynamicVisual.planFrame 中根据距离选择不同复杂度模型或简化顶点，配合 frustum 剔除进一步降载。

章节来源
- [VisualizationManagerImpl.java:135-145](file://common/src/main/java/dev/engine_room/flywheel/impl/visualization/VisualizationManagerImpl.java#L135-L145)
- [VisualizationManagerImpl.java:156-163](file://common/src/main/java/dev/engine_room/flywheel/impl/visualization/VisualizationManagerImpl.java#L156-L163)
- [VisualizationManagerImpl.java:324-330](file://common/src/main/java/dev/engine_room/flywheel/impl/visualization/VisualizationManagerImpl.java#L324-L330)
- [DynamicVisual.java:17-43](file://common/src/api/java/dev/engine_room/flywheel/api/visual/DynamicVisual.java#L17-L43)

## 故障排查指南
- 可视化未出现：
  - 检查 willAccept 条件（实体是否已移除、是否在空块上、区块是否存在）。
  - 确认 skipVanillaRender 是否正确返回，避免与原版渲染冲突。
  - 参考：[BlockEntityStorage.java:24-45](file://common/src/main/java/dev/engine_room/flywheel/impl/visualization/storage/BlockEntityStorage.java#L24-L45)
- 坐标错位：
  - 确认模型坐标是否以 VisualizationContext.renderOrigin() 为基准进行偏移。
  - 参考：[VisualizationContext.java:18-29](file://common/src/api/java/dev/engine_room/flywheel/api/visualization/VisualizationContext.java#L18-L29)
- 破坏动画无效：
  - 确保实现了 collectCrumblingInstances 并正确添加 Instance。
  - 参考：[BlockEntityVisual.java:22-31](file://common/src/api/java/dev/engine_room/flywheel/api/visual/BlockEntityVisual.java#L22-L31)
- 性能抖动：
  - 启用距离限流与视锥剔除，避免每帧全量更新。
  - 参考：[VisualizationManagerImpl.java:156-163](file://common/src/main/java/dev/engine_room/flywheel/impl/visualization/VisualizationManagerImpl.java#L156-L163)

章节来源
- [BlockEntityStorage.java:24-45](file://common/src/main/java/dev/engine_room/flywheel/impl/visualization/storage/BlockEntityStorage.java#L24-L45)
- [VisualizationContext.java:18-29](file://common/src/api/java/dev/engine_room/flywheel/api/visualization/VisualizationContext.java#L18-L29)
- [BlockEntityVisual.java:22-31](file://common/src/api/java/dev/engine_room/flywheel/api/visual/BlockEntityVisual.java#L22-L31)
- [VisualizationManagerImpl.java:156-163](file://common/src/main/java/dev/engine_room/flywheel/impl/visualization/VisualizationManagerImpl.java#L156-L163)

## 结论
BlockEntityVisual 为方块实体提供了统一的可视化抽象，结合 VisualizationContext、VisualizationManager 与 VisualManager 的协作，实现了高效的生命周期管理、坐标转换、视锥剔除与渲染管道集成。通过合理的批处理、距离限流与 LOD 策略，可在复杂场景下保持高帧率与低内存占用。开发者只需实现可视化器与可视化对象，即可无缝接入 Flywheel 的高性能渲染体系。

## 附录
- 关键接口与实现路径汇总：
  - 接口：BlockEntityVisual、BlockEntityVisualizer、VisualizationContext、VisualizationManager、VisualManager、Visual、DynamicVisual、TickableVisual
  - 实现：VisualizationManagerImpl、VisualManagerImpl、BlockEntityStorage、BlockEntityMixin、BlockEntityTypeExtension
- 常用优化清单：
  - 使用 InstancerProvider 批量写入 Instance
  - 利用 frustum 与 DistanceUpdateLimiter 做剔除与限流
  - 仅在必要时重建可视化，避免频繁分配
  - 合理拆分动态与静态部分，减少每帧更新量