# BlockEntityVisual方块接口

<cite>
**本文引用的文件**   
- [BlockEntityVisual.java](file://common/src/api/java/dev/engine_room/flywheel/api/visual/BlockEntityVisual.java)
- [AbstractBlockEntityVisual.java](file://common/src/lib/java/dev/engine_room/flywheel/lib/visual/AbstractBlockEntityVisual.java)
- [BlockEntityVisualizer.java](file://common/src/api/java/dev/engine_room/flywheel/api/visualization/BlockEntityVisualizer.java)
- [SimpleBlockEntityVisualizer.java](file://common/src/lib/java/dev/engine_room/flywheel/lib/visualization/SimpleBlockEntityVisualizer.java)
- [VisualizationContext.java](file://common/src/api/java/dev/engine_room/flywheel/api/visualization/VisualizationContext.java)
- [BlockEntityStorage.java](file://common/src/main/java/dev/engine_room/flywheel/impl/visualization/storage/BlockEntityStorage.java)
- [Storage.java](file://common/src/main/java/dev/engine_room/flywheel/impl/visualization/storage/Storage.java)
- [VisualizationManagerImpl.java](file://common/src/main/java/dev/engine_room/flywheel/impl/visualization/VisualizationManagerImpl.java)
- [VisualizationEventHandler.java](file://common/src/main/java/dev/engine_room/flywheel/impl/visualization/VisualizationEventHandler.java)
- [DynamicVisual.java](file://common/src/api/java/dev/engine_room/flywheel/api/visual/DynamicVisual.java)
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
10. [附录：完整实现示例与最佳实践](#附录完整实现示例与最佳实践)

## 简介
本文件围绕 Flywheel 的 BlockEntityVisual 接口，系统阐述方块实体可视化的设计、数据获取、区块坐标与位置绑定、事件响应（含延迟加载与卸载优化）、以及与 Minecraft 渲染系统的兼容策略。文档面向不同技术背景的读者，提供从概念到代码级实现的渐进式说明，并给出可视化容器、机器、装饰方块的实现思路与性能优化建议。

## 项目结构
Flywheel 将“可视化”抽象为 Visual 体系，并通过 Visualizer 将具体方块实体类型映射到可视化实例。关键路径包括：
- API 层：定义 BlockEntityVisual、BlockEntityVisualizer、VisualizationContext 等接口
- 库层：提供 AbstractBlockEntityVisual 基类与 SimpleBlockEntityVisualizer 构建器
- 实现层：Storage/BlockEntityStorage 负责生命周期管理、按位置索引、重建与清理；VisualizationManagerImpl 组织帧计划与更新；VisualizationEventHandler 处理客户端事件

```mermaid
graph TB
subgraph "API"
A["BlockEntityVisual"]
B["BlockEntityVisualizer"]
C["VisualizationContext"]
D["DynamicVisual"]
end
subgraph "库"
E["AbstractBlockEntityVisual"]
F["SimpleBlockEntityVisualizer"]
end
subgraph "实现"
G["BlockEntityStorage"]
H["Storage"]
I["VisualizationManagerImpl"]
J["VisualizationEventHandler"]
end
A --> E
B --> F
C --> E
D --> E
F --> G
G --> H
I --> G
J --> I
```

图表来源
- [BlockEntityVisual.java:1-32](file://common/src/api/java/dev/engine_room/flywheel/api/visual/BlockEntityVisual.java#L1-L32)
- [BlockEntityVisualizer.java:1-28](file://common/src/api/java/dev/engine_room/flywheel/api/visualization/BlockEntityVisualizer.java#L1-L28)
- [VisualizationContext.java:1-40](file://common/src/api/java/dev/engine_room/flywheel/api/visualization/VisualizationContext.java#L1-L40)
- [DynamicVisual.java:1-44](file://common/src/api/java/dev/engine_room/flywheel/api/visual/DynamicVisual.java#L1-L44)
- [AbstractBlockEntityVisual.java:1-130](file://common/src/lib/java/dev/engine_room/flywheel/lib/visual/AbstractBlockEntityVisual.java#L1-L130)
- [SimpleBlockEntityVisualizer.java:1-116](file://common/src/lib/java/dev/engine_room/flywheel/lib/visualization/SimpleBlockEntityVisualizer.java#L1-L116)
- [BlockEntityStorage.java:1-82](file://common/src/main/java/dev/engine_room/flywheel/impl/visualization/storage/BlockEntityStorage.java#L1-L82)
- [Storage.java:27-191](file://common/src/main/java/dev/engine_room/flywheel/impl/visualization/storage/Storage.java#L27-L191)
- [VisualizationManagerImpl.java:80-113](file://common/src/main/java/dev/engine_room/flywheel/impl/visualization/VisualizationManagerImpl.java#L80-L113)
- [VisualizationEventHandler.java:1-44](file://common/src/main/java/dev/engine_room/flywheel/impl/visualization/VisualizationEventHandler.java#L1-L44)

章节来源
- [BlockEntityVisual.java:1-32](file://common/src/api/java/dev/engine_room/flywheel/api/visual/BlockEntityVisual.java#L1-L32)
- [BlockEntityVisualizer.java:1-28](file://common/src/api/java/dev/engine_room/flywheel/api/visualization/BlockEntityVisualizer.java#L1-L28)
- [VisualizationContext.java:1-40](file://common/src/api/java/dev/engine_room/flywheel/api/visualization/VisualizationContext.java#L1-L40)
- [AbstractBlockEntityVisual.java:1-130](file://common/src/lib/java/dev/engine_room/flywheel/lib/visual/AbstractBlockEntityVisual.java#L1-L130)
- [SimpleBlockEntityVisualizer.java:1-116](file://common/src/lib/java/dev/engine_room/flywheel/lib/visualization/SimpleBlockEntityVisualizer.java#L1-L116)
- [BlockEntityStorage.java:1-82](file://common/src/main/java/dev/engine_room/flywheel/impl/visualization/storage/BlockEntityStorage.java#L1-L82)
- [Storage.java:27-191](file://common/src/main/java/dev/engine_room/flywheel/impl/visualization/storage/Storage.java#L27-L191)
- [VisualizationManagerImpl.java:80-113](file://common/src/main/java/dev/engine_room/flywheel/impl/visualization/VisualizationManagerImpl.java#L80-L113)
- [VisualizationEventHandler.java:1-44](file://common/src/main/java/dev/engine_room/flywheel/impl/visualization/VisualizationEventHandler.java#L1-L44)

## 核心组件
- BlockEntityVisual：与特定方块实体绑定的可视化接口，声明了破碎时的实例收集能力，用于与方块破坏动画集成。
- AbstractBlockEntityVisual：默认实现，封装了方块位置、视觉坐标、视锥裁剪、距离限频更新、光照计算与重算等通用逻辑。
- BlockEntityVisualizer：将方块实体类型映射到可视化实例的工厂，支持跳过原版渲染。
- SimpleBlockEntityVisualizer：便捷构建器，注册可视化器并提供 skipVanillaRender 控制。
- VisualizationContext：创建可视化时的上下文，提供 InstancerProvider、renderOrigin（用于高精度渲染偏移）和嵌入组合能力。
- BlockEntityStorage：按位置索引方块实体可视化，负责接受条件判断、创建、移除、重建与失效。
- Storage：可视化对象的生命周期与计划编排（动态更新、刻更新、光照更新）。
- VisualizationManagerImpl：组合各存储，创建帧计划与刻计划，驱动整体可视化管线。
- VisualizationEventHandler：客户端 tick 与实体进出层级事件，触发管理器更新。

章节来源
- [BlockEntityVisual.java:1-32](file://common/src/api/java/dev/engine_room/flywheel/api/visual/BlockEntityVisual.java#L1-L32)
- [AbstractBlockEntityVisual.java:1-130](file://common/src/lib/java/dev/engine_room/flywheel/lib/visual/AbstractBlockEntityVisual.java#L1-L130)
- [BlockEntityVisualizer.java:1-28](file://common/src/api/java/dev/engine_room/flywheel/api/visualization/BlockEntityVisualizer.java#L1-L28)
- [SimpleBlockEntityVisualizer.java:1-116](file://common/src/lib/java/dev/engine_room/flywheel/lib/visualization/SimpleBlockEntityVisualizer.java#L1-L116)
- [VisualizationContext.java:1-40](file://common/src/api/java/dev/engine_room/flywheel/api/visualization/VisualizationContext.java#L1-L40)
- [BlockEntityStorage.java:1-82](file://common/src/main/java/dev/engine_room/flywheel/impl/visualization/storage/BlockEntityStorage.java#L1-L82)
- [Storage.java:27-191](file://common/src/main/java/dev/engine_room/flywheel/impl/visualization/storage/Storage.java#L27-L191)
- [VisualizationManagerImpl.java:80-113](file://common/src/main/java/dev/engine_room/flywheel/impl/visualization/VisualizationManagerImpl.java#L80-L113)
- [VisualizationEventHandler.java:1-44](file://common/src/main/java/dev/engine_room/flywheel/impl/visualization/VisualizationEventHandler.java#L1-L44)

## 架构总览
下图展示了从事件到可视化的端到端流程：客户端 tick 触发管理器 tick，管理器通过存储层根据 willAccept 条件决定是否创建/更新可视化，随后进入帧计划执行更新与绘制。

```mermaid
sequenceDiagram
participant MC as "Minecraft 客户端"
participant EVT as "VisualizationEventHandler"
participant MGR as "VisualizationManagerImpl"
participant ST as "BlockEntityStorage"
participant VIS as "BlockEntityVisual"
MC->>EVT : onClientTick(level)
EVT->>MGR : tick()
MGR->>ST : framePlan(visualizationContext)
ST->>ST : willAccept(blockEntity)?
alt 接受
ST->>VIS : createRaw(ctx, blockEntity, partialTick)
ST->>VIS : setup(生命周期/计划注册)
else 拒绝
ST-->>MGR : 跳过
end
MGR-->>MC : 完成一帧更新
```

图表来源
- [VisualizationEventHandler.java:12-24](file://common/src/main/java/dev/engine_room/flywheel/impl/visualization/VisualizationEventHandler.java#L12-L24)
- [VisualizationManagerImpl.java:80-113](file://common/src/main/java/dev/engine_room/flywheel/impl/visualization/VisualizationManagerImpl.java#L80-L113)
- [BlockEntityStorage.java:24-61](file://common/src/main/java/dev/engine_room/flywheel/impl/visualization/storage/BlockEntityStorage.java#L24-L61)
- [Storage.java:122-141](file://common/src/main/java/dev/engine_room/flywheel/impl/visualization/storage/Storage.java#L122-L141)

## 详细组件分析

### BlockEntityVisual 与 AbstractBlockEntityVisual
- BlockEntityVisual 扩展 Visual，提供 collectCrumblingInstances 以在方块被破坏时收集需要叠加破碎效果的实例。
- AbstractBlockEntityVisual 提供：
  - 位置绑定：保存原始方块位置 pos、块状态 blockState，以及基于 renderOrigin 的视觉坐标 visualPos，确保高坐标精度。
  - 可见性：默认使用包围球进行视锥测试。
  - 距离限频：基于 DistanceUpdateLimiter 减少远端对象的每帧更新。
  - 光照：computePackedLight 与 relight 重载，批量对 FlatLit 实例重新计算光照。
  - SectionCollector：在 setSectionCollector 中登记所在区块，配合光照更新。

```mermaid
classDiagram
class BlockEntityVisual {
+collectCrumblingInstances(consumer)
}
class AbstractBlockEntityVisual {
-blockEntity
-pos
-visualPos
-blockState
-lightSections
+getVisualPosition()
+isVisible(frustum)
+doDistanceLimitThisFrame(context)
#computePackedLight()
#relight(...)
+setSectionCollector(collector)
}
BlockEntityVisual <|.. AbstractBlockEntityVisual : "实现"
```

图表来源
- [BlockEntityVisual.java:21-31](file://common/src/api/java/dev/engine_room/flywheel/api/visual/BlockEntityVisual.java#L21-L31)
- [AbstractBlockEntityVisual.java:42-129](file://common/src/lib/java/dev/engine_room/flywheel/lib/visual/AbstractBlockEntityVisual.java#L42-L129)

章节来源
- [BlockEntityVisual.java:1-32](file://common/src/api/java/dev/engine_room/flywheel/api/visual/BlockEntityVisual.java#L1-L32)
- [AbstractBlockEntityVisual.java:1-130](file://common/src/lib/java/dev/engine_room/flywheel/lib/visual/AbstractBlockEntityVisual.java#L1-L130)

### BlockEntityVisualizer 与 SimpleBlockEntityVisualizer
- BlockEntityVisualizer 定义 createVisual 与 skipVanillaRender，决定是否为该方块实体创建自定义可视化，并可选择跳过原版渲染。
- SimpleBlockEntityVisualizer 提供 Builder 模式配置 Factory 与 skip 策略，并在 apply 时注册到 VisualizerRegistry。

```mermaid
classDiagram
class BlockEntityVisualizer {
+createVisual(ctx, blockEntity, partialTick)
+skipVanillaRender(blockEntity) bool
}
class SimpleBlockEntityVisualizer {
-visualFactory
-skipVanillaRender
+createVisual(...)
+skipVanillaRender(...)
+builder(type)
}
BlockEntityVisualizer <|.. SimpleBlockEntityVisualizer : "实现"
```

图表来源
- [BlockEntityVisualizer.java:11-27](file://common/src/api/java/dev/engine_room/flywheel/api/visualization/BlockEntityVisualizer.java#L11-L27)
- [SimpleBlockEntityVisualizer.java:16-116](file://common/src/lib/java/dev/engine_room/flywheel/lib/visualization/SimpleBlockEntityVisualizer.java#L16-L116)

章节来源
- [BlockEntityVisualizer.java:1-28](file://common/src/api/java/dev/engine_room/flywheel/api/visualization/BlockEntityVisualizer.java#L1-L28)
- [SimpleBlockEntityVisualizer.java:1-116](file://common/src/lib/java/dev/engine_room/flywheel/lib/visualization/SimpleBlockEntityVisualizer.java#L1-L116)

### VisualizationContext 与坐标系统
- renderOrigin：所有模型以该点作为 (0,0,0) 渲染，实际世界位置需减去 renderOrigin，避免大坐标浮点误差。
- instancerProvider：提供实例化器以高效渲染模型。
- createEmbedding：用于组合多个可视化。

```mermaid
flowchart TD
Start(["创建可视化"]) --> GetCtx["获取 VisualizationContext"]
GetCtx --> ComputePos["计算视觉坐标<br/>visualPos = pos - renderOrigin"]
ComputePos --> Render["使用 instancerProvider 渲染"]
Render --> End(["完成"])
```

图表来源
- [VisualizationContext.java:11-39](file://common/src/api/java/dev/engine_room/flywheel/api/visualization/VisualizationContext.java#L11-L39)
- [AbstractBlockEntityVisual.java:50-56](file://common/src/lib/java/dev/engine_room/flywheel/lib/visual/AbstractBlockEntityVisual.java#L50-L56)

章节来源
- [VisualizationContext.java:1-40](file://common/src/api/java/dev/engine_room/flywheel/api/visualization/VisualizationContext.java#L1-L40)
- [AbstractBlockEntityVisual.java:1-130](file://common/src/lib/java/dev/engine_room/flywheel/lib/visual/AbstractBlockEntityVisual.java#L1-L130)

### BlockEntityStorage 与生命周期管理
- willAccept：过滤已移除、不可可视化、无层级或空块位置的方块实体，并确保对应区块已加载。
- createRaw：通过 VisualizationHelper.getVisualizer 获取可视化器并创建可视化，同时维护位置索引。
- remove/recreateAll/invalidate：清理索引与资源，保证一致性。

```mermaid
flowchart TD
S(["willAccept(obj)"]) --> CheckRemoved{"是否已移除?"}
CheckRemoved --> |是| Reject["拒绝"]
CheckRemoved --> |否| CheckCanVis{"canVisualize?"}
CheckCanVis --> |否| Reject
CheckCanVis --> |是| CheckLevel{"有层级?"}
CheckLevel --> |否| Reject
CheckLevel --> |是| CheckEmpty{"位置为空块?"}
CheckEmpty --> |是| Reject
CheckEmpty --> |否| CheckChunk{"区块已加载?"}
CheckChunk --> |否| Reject
CheckChunk --> |是| Accept["接受"]
```

图表来源
- [BlockEntityStorage.java:24-45](file://common/src/main/java/dev/engine_room/flywheel/impl/visualization/storage/BlockEntityStorage.java#L24-L45)

章节来源
- [BlockEntityStorage.java:1-82](file://common/src/main/java/dev/engine_room/flywheel/impl/visualization/storage/BlockEntityStorage.java#L1-L82)

### Storage 计划编排与更新
- framePlan/tickPlan：分别编排动态更新与刻更新，支持条件执行与嵌套计划。
- setup：根据可视化类型注册到相应计划集合，处理 SectionTrackedVisual/LightUpdatedVisual/ShaderLightVisual 的光照相关逻辑。
- recreateAll：统一销毁旧实例并重建，清空各类计划集合。

```mermaid
sequenceDiagram
participant Store as "Storage"
participant Vis as "Visual"
Store->>Store : add(ctx, obj, partialTick)
Store->>Store : createRaw(ctx, obj, partialTick)
Store->>Store : setup(visual, partialTick)
Store->>Store : framePlan()/tickPlan()
Note over Store,Vis : 根据接口类型注册到不同计划
```

图表来源
- [Storage.java:68-141](file://common/src/main/java/dev/engine_room/flywheel/impl/visualization/storage/Storage.java#L68-L141)

章节来源
- [Storage.java:27-191](file://common/src/main/java/dev/engine_room/flywheel/impl/visualization/storage/Storage.java#L27-L191)

### 事件响应与延迟加载
- VisualizationEventHandler.onClientTick：确保存在玩家后调用 VisualizationManagerImpl.tick。
- VisualizationManagerImpl：构造 LateInit，创建引擎与可视化上下文，生成 recreate 与 frame 计划，驱动 blockEntities/entities/effects 的更新。
- 延迟加载：willAccept 要求区块已加载，未加载则不创建可视化，从而降低内存与 CPU 开销。

```mermaid
sequenceDiagram
participant Tick as "客户端Tick"
participant Handler as "VisualizationEventHandler"
participant Manager as "VisualizationManagerImpl"
participant BE as "BlockEntityStorage"
Tick->>Handler : onClientTick(level)
Handler->>Manager : tick()
Manager->>BE : framePlan(ctx)
BE-->>Manager : 返回计划
Manager-->>Tick : 完成帧更新
```

图表来源
- [VisualizationEventHandler.java:12-24](file://common/src/main/java/dev/engine_room/flywheel/impl/visualization/VisualizationEventHandler.java#L12-L24)
- [VisualizationManagerImpl.java:80-113](file://common/src/main/java/dev/engine_room/flywheel/impl/visualization/VisualizationManagerImpl.java#L80-L113)
- [BlockEntityStorage.java:24-45](file://common/src/main/java/dev/engine_room/flywheel/impl/visualization/storage/BlockEntityStorage.java#L24-L45)

章节来源
- [VisualizationEventHandler.java:1-44](file://common/src/main/java/dev/engine_room/flywheel/impl/visualization/VisualizationEventHandler.java#L1-L44)
- [VisualizationManagerImpl.java:80-113](file://common/src/main/java/dev/engine_room/flywheel/impl/visualization/VisualizationManagerImpl.java#L80-L113)

### 动态更新与距离限频
- DynamicVisual：提供 planFrame 回调，适合 GPU 动画或复杂 CPU 驱动的更新。
- AbstractBlockEntityVisual.doDistanceLimitThisFrame：结合 DistanceUpdateLimiter 依据相机距离决定是否跳过更新，提升远距离对象性能。

```mermaid
flowchart TD
Start(["每帧入口"]) --> CheckDist["计算相机距离"]
CheckDist --> Limiter{"limiter.shouldUpdate?"}
Limiter --> |否| Skip["跳过更新"]
Limiter --> |是| Update["执行 planFrame / update"]
Update --> End(["结束"])
Skip --> End
```

图表来源
- [DynamicVisual.java:17-43](file://common/src/api/java/dev/engine_room/flywheel/api/visual/DynamicVisual.java#L17-L43)
- [AbstractBlockEntityVisual.java:97-100](file://common/src/lib/java/dev/engine_room/flywheel/lib/visual/AbstractBlockEntityVisual.java#L97-L100)

章节来源
- [DynamicVisual.java:1-44](file://common/src/api/java/dev/engine_room/flywheel/api/visual/DynamicVisual.java#L1-L44)
- [AbstractBlockEntityVisual.java:1-130](file://common/src/lib/java/dev/engine_room/flywheel/lib/visual/AbstractBlockEntityVisual.java#L1-L130)

## 依赖关系分析
- BlockEntityVisual 依赖 Instance（破碎效果实例收集），由上层渲染管线消费。
- AbstractBlockEntityVisual 依赖 LevelRenderer（光照坐标）、SectionPos（区块坐标）、FrustumIntersection（视锥裁剪）。
- BlockEntityStorage 依赖 FastUtil Long2ObjectMap 进行位置索引，依赖 VisualizationHelper 获取可视化器。
- Storage 依赖 Plan 系统（Conditional/Nested/ForEach）编排更新。
- VisualizationManagerImpl 依赖 BackendManager 创建引擎与可视化上下文。

```mermaid
graph LR
BEV["BlockEntityVisual"] --> Inst["Instance"]
ABEV["AbstractBlockEntityVisual"] --> LR["LevelRenderer"]
ABEV --> SP["SectionPos"]
ABEV --> FI["FrustumIntersection"]
BES["BlockEntityStorage"] --> VH["VisualizationHelper"]
ST["Storage"] --> PLAN["Plan 系统"]
VMI["VisualizationManagerImpl"] --> BM["BackendManager"]
```

图表来源
- [BlockEntityVisual.java:21-31](file://common/src/api/java/dev/engine_room/flywheel/api/visual/BlockEntityVisual.java#L21-L31)
- [AbstractBlockEntityVisual.java:102-129](file://common/src/lib/java/dev/engine_room/flywheel/lib/visual/AbstractBlockEntityVisual.java#L102-L129)
- [BlockEntityStorage.java:47-61](file://common/src/main/java/dev/engine_room/flywheel/impl/visualization/storage/BlockEntityStorage.java#L47-L61)
- [Storage.java:40-51](file://common/src/main/java/dev/engine_room/flywheel/impl/visualization/storage/Storage.java#L40-L51)
- [VisualizationManagerImpl.java:80-113](file://common/src/main/java/dev/engine_room/flywheel/impl/visualization/VisualizationManagerImpl.java#L80-L113)

章节来源
- [BlockEntityVisual.java:1-32](file://common/src/api/java/dev/engine_room/flywheel/api/visual/BlockEntityVisual.java#L1-L32)
- [AbstractBlockEntityVisual.java:1-130](file://common/src/lib/java/dev/engine_room/flywheel/lib/visual/AbstractBlockEntityVisual.java#L1-L130)
- [BlockEntityStorage.java:1-82](file://common/src/main/java/dev/engine_room/flywheel/impl/visualization/storage/BlockEntityStorage.java#L1-L82)
- [Storage.java:27-191](file://common/src/main/java/dev/engine_room/flywheel/impl/visualization/storage/Storage.java#L27-L191)
- [VisualizationManagerImpl.java:80-113](file://common/src/main/java/dev/engine_room/flywheel/impl/visualization/VisualizationManagerImpl.java#L80-L113)

## 性能考量
- 区块加载限制：仅当区块已加载才创建可视化，避免无效对象占用资源。
- 距离限频：利用 DistanceUpdateLimiter 减少远端对象的每帧更新频率。
- 视锥裁剪：默认包围球测试，可覆盖以实现更精确的剔除。
- 批量光照：提供多种 relight 重载，支持数组、迭代器、可遍历集合，减少重复计算。
- 计划编排：通过 Plan 系统并行化与条件执行，避免不必要的更新。
- 资源释放：remove/recreateAll/invalidate 确保及时释放与重建，防止内存泄漏。

[本节为通用指导，无需引用具体文件]

## 故障排查指南
- 可视化未出现：检查 willAccept 条件（是否已移除、不可可视化、无层级、空块、区块未加载）。
- 位置错误：确认 renderOrigin 的使用，确保 visualPos = pos - renderOrigin。
- 更新卡顿：检查 doDistanceLimitThisFrame 是否启用，评估 planFrame 复杂度。
- 光照异常：确认 LightUpdatedVisual/ShaderLightVisual 是否正确注册，调用 relight 传入正确位置与实例集合。
- 资源泄漏：确保在 remove/recreateAll/invalidate 中清理所有计划与实例。

章节来源
- [BlockEntityStorage.java:24-45](file://common/src/main/java/dev/engine_room/flywheel/impl/visualization/storage/BlockEntityStorage.java#L24-L45)
- [AbstractBlockEntityVisual.java:97-100](file://common/src/lib/java/dev/engine_room/flywheel/lib/visual/AbstractBlockEntityVisual.java#L97-L100)
- [Storage.java:122-141](file://common/src/main/java/dev/engine_room/flywheel/impl/visualization/storage/Storage.java#L122-L141)

## 结论
BlockEntityVisual 体系通过清晰的接口与分层实现，将方块实体可视化与 Minecraft 渲染系统解耦。借助 VisualizationContext 的高精度坐标、Storage 的生命周期管理、以及 Plan 系统的更新编排，实现了高性能、可扩展的可视化方案。合理运用距离限频、视锥裁剪与光照批处理，可在复杂场景中保持流畅体验。

[本节为总结，无需引用具体文件]

## 附录：完整实现示例与最佳实践
- 容器方块（如箱子）：
  - 使用 SimpleBlockEntityVisualizer.Builder 注册可视化器，skipVanillaRender 返回 true 以跳过原版渲染。
  - 在可视化中读取 NBT 标签（门开合角度、内容物数量等），通过 InstancerProvider 更新实例属性。
  - 若涉及动画，实现 DynamicVisual 并使用 planFrame 更新顶点或矩阵。
- 机器方块（如熔炉、发电机）：
  - 使用 LightUpdatedVisual/ShaderLightVisual 接入光照更新，确保动态光源变化时正确重算。
  - 使用 relight 批量更新实例光照，避免逐实例调用。
  - 针对高频状态变化，采用 TickableVisual 或 SimpleTickableVisual 在刻级别更新。
- 装饰方块（如旗帜、雕像）：
  - 使用 BlockEntityVisual.collectCrumblingInstances 收集破碎实例，与方块破坏动画无缝衔接。
  - 使用 isVisible 覆盖更精确的碰撞体或边界盒以提升剔除效率。
- 兼容性策略：
  - 始终基于 VisualizationContext.renderOrigin 计算视觉坐标，避免大坐标精度问题。
  - 通过 skipVanillaRender 控制何时回退到原版渲染，便于逐步迁移与调试。
- 性能优化清单：
  - 启用距离限频与视锥裁剪。
  - 合并多次 relight 调用，减少重复光照查询。
  - 使用 Plan 系统并行化更新，避免主线程阻塞。
  - 在区块卸载时确保 remove 与 invalidate 清理资源。

[本节为概念性指导，无需引用具体文件]