# 可视化系统API

<cite>
**本文引用的文件**
- [Visual.java](file://common/src/api/java/dev/engine_room/flywheel/api/visual/Visual.java)
- [DynamicVisual.java](file://common/src/api/java/dev/engine_room/flywheel/api/visual/DynamicVisual.java)
- [TickableVisual.java](file://common/src/api/java/dev/engine_room/flywheel/api/visual/TickableVisual.java)
- [BlockEntityVisual.java](file://common/src/api/java/dev/engine_room/flywheel/api/visual/BlockEntityVisual.java)
- [EntityVisual.java](file://common/src/api/java/dev/engine_room/flywheel/api/visual/EntityVisual.java)
- [EffectVisual.java](file://common/src/api/java/dev/engine_room/flywheel/api/visual/EffectVisual.java)
- [Effect.java](file://common/src/api/java/dev/engine_room/flywheel/api/visual/Effect.java)
- [LightUpdatedVisual.java](file://common/src/api/java/dev/engine_room/flywheel/api/visual/LightUpdatedVisual.java)
- [ShaderLightVisual.java](file://common/src/api/java/dev/engine_room/flywheel/api/visual/ShaderLightVisual.java)
- [SectionTrackedVisual.java](file://common/src/api/java/dev/engine_room/flywheel/api/visual/SectionTrackedVisual.java)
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
10. [附录：使用示例与最佳实践](#附录使用示例与最佳实践)

## 简介
本文件系统化梳理 Flywheel 可视化系统 API，重点围绕 Visual 基类接口及其扩展点展开。文档涵盖以下主题：
- DynamicVisual 的动态更新机制（数据变更通知、增量更新策略）
- TickableVisual 的定时更新功能（tick 回调与帧率控制）
- BlockEntityVisual 方块实体可视化的特殊处理（区块加载/卸载管理）
- EntityVisual 实体可视化的实现方式（状态同步与动画支持）
- EffectVisual 特效可视化的生命周期管理
- 完整代码示例路径与性能优化技巧

## 项目结构
Flywheel 的可视化 API 位于 common/src/api/java/dev/engine_room/flywheel/api/visual 包中，采用“基础接口 + 特性接口”的分层设计：
- 基础接口：Visual
- 动态更新：DynamicVisual
- 定时更新：TickableVisual
- 区块跟踪与光照：SectionTrackedVisual、LightUpdatedVisual、ShaderLightVisual
- 对象绑定：BlockEntityVisual、EntityVisual、EffectVisual（配合 Effect）

```mermaid
graph TB
subgraph "可视化API"
V["Visual"]
DV["DynamicVisual"]
TV["TickableVisual"]
STV["SectionTrackedVisual"]
LU["LightUpdatedVisual"]
SL["ShaderLightVisual"]
BEV["BlockEntityVisual<T>"]
EV["EntityVisual<T>"]
Efv["EffectVisual<T extends Effect>"]
Ef["Effect"]
end
V --> DV
V --> TV
V --> STV
STV --> LU
STV --> SL
V --> BEV
V --> EV
V --> Efv
Efv --> Ef
```

图表来源
- [Visual.java:1-26](file://common/src/api/java/dev/engine_room/flywheel/api/visual/Visual.java#L1-L26)
- [DynamicVisual.java:1-44](file://common/src/api/java/dev/engine_room/flywheel/api/visual/DynamicVisual.java#L1-L44)
- [TickableVisual.java:1-34](file://common/src/api/java/dev/engine_room/flywheel/api/visual/TickableVisual.java#L1-L34)
- [SectionTrackedVisual.java:1-27](file://common/src/api/java/dev/engine_room/flywheel/api/visual/SectionTrackedVisual.java#L1-L27)
- [LightUpdatedVisual.java:1-23](file://common/src/api/java/dev/engine_room/flywheel/api/visual/LightUpdatedVisual.java#L1-L23)
- [ShaderLightVisual.java:1-15](file://common/src/api/java/dev/engine_room/flywheel/api/visual/ShaderLightVisual.java#L1-L15)
- [BlockEntityVisual.java:1-32](file://common/src/api/java/dev/engine_room/flywheel/api/visual/BlockEntityVisual.java#L1-L32)
- [EntityVisual.java:1-7](file://common/src/api/java/dev/engine_room/flywheel/api/visual/EntityVisual.java#L1-L7)
- [EffectVisual.java:1-5](file://common/src/api/java/dev/engine_room/flywheel/api/visual/EffectVisual.java#L1-L5)
- [Effect.java:1-22](file://common/src/api/java/dev/engine_room/flywheel/api/visual/Effect.java#L1-L22)

章节来源
- [Visual.java:1-26](file://common/src/api/java/dev/engine_room/flywheel/api/visual/Visual.java#L1-L26)
- [DynamicVisual.java:1-44](file://common/src/api/java/dev/engine_room/flywheel/api/visual/DynamicVisual.java#L1-L44)
- [TickableVisual.java:1-34](file://common/src/api/java/dev/engine_room/flywheel/api/visual/TickableVisual.java#L1-L34)
- [SectionTrackedVisual.java:1-27](file://common/src/api/java/dev/engine_room/flywheel/api/visual/SectionTrackedVisual.java#L1-L27)
- [LightUpdatedVisual.java:1-23](file://common/src/api/java/dev/engine_room/flywheel/api/visual/LightUpdatedVisual.java#L1-L23)
- [ShaderLightVisual.java:1-15](file://common/src/api/java/dev/engine_room/flywheel/api/visual/ShaderLightVisual.java#L1-L15)
- [BlockEntityVisual.java:1-32](file://common/src/api/java/dev/engine_room/flywheel/api/visual/BlockEntityVisual.java#L1-L32)
- [EntityVisual.java:1-7](file://common/src/api/java/dev/engine_room/flywheel/api/visual/EntityVisual.java#L1-L7)
- [EffectVisual.java:1-5](file://common/src/api/java/dev/engine_room/flywheel/api/visual/EffectVisual.java#L1-L5)
- [Effect.java:1-22](file://common/src/api/java/dev/engine_room/flywheel/api/visual/Effect.java#L1-L22)

## 核心组件
- Visual：所有可视化的根接口，定义 update(partialTick) 与 delete()。适合实例变化不频繁且动画由 GPU 驱动的场景。
- DynamicVisual：每帧调用 planFrame()，返回 Plan<Context>，用于 CPU 驱动的复杂动画或需要逐帧修改实例数据的场景。上下文提供 Camera、FrustumIntersection、partialTick 与 DistanceUpdateLimiter。
- TickableVisual：每 tick 调用 planTick()，返回 Plan<Context>，适合在逻辑 tick 周期内执行更新。
- SectionTrackedVisual：声明式地通过 setSectionCollector(SectionCollector) 注册要跟踪的区块集合；LightUpdatedVisual 和 ShaderLightVisual 均基于此能力。
- LightUpdatedVisual：当所在区块收到光照更新时触发 updateLight(partialTick)，可安全查询/更新光照。
- ShaderLightVisual：标记型接口，请求后端将指定区块的光照数据上传至 GPU，供着色器查询。
- BlockEntityVisual<T>：与特定方块实体绑定的可视化，生命周期与方块实体一致；支持收集破碎覆盖所需的实例。
- EntityVisual<T>：与实体绑定的可视化标记接口，通常由上层管理器负责状态同步与动画。
- EffectVisual<T extends Effect>：与 Effect 绑定的可视化，Effect 提供 level() 与 visualize(ctx, partialTick) 以创建视觉对象。

章节来源
- [Visual.java:1-26](file://common/src/api/java/dev/engine_room/flywheel/api/visual/Visual.java#L1-L26)
- [DynamicVisual.java:1-44](file://common/src/api/java/dev/engine_room/flywheel/api/visual/DynamicVisual.java#L1-L44)
- [TickableVisual.java:1-34](file://common/src/api/java/dev/engine_room/flywheel/api/visual/TickableVisual.java#L1-L34)
- [SectionTrackedVisual.java:1-27](file://common/src/api/java/dev/engine_room/flywheel/api/visual/SectionTrackedVisual.java#L1-L27)
- [LightUpdatedVisual.java:1-23](file://common/src/api/java/dev/engine_room/flywheel/api/visual/LightUpdatedVisual.java#L1-L23)
- [ShaderLightVisual.java:1-15](file://common/src/api/java/dev/engine_room/flywheel/api/visual/ShaderLightVisual.java#L1-L15)
- [BlockEntityVisual.java:1-32](file://common/src/api/java/dev/engine_room/flywheel/api/visual/BlockEntityVisual.java#L1-L32)
- [EntityVisual.java:1-7](file://common/src/api/java/dev/engine_room/flywheel/api/visual/EntityVisual.java#L1-L7)
- [EffectVisual.java:1-5](file://common/src/api/java/dev/engine_room/flywheel/api/visual/EffectVisual.java#L1-L5)
- [Effect.java:1-22](file://common/src/api/java/dev/engine_room/flywheel/api/visual/Effect.java#L1-L22)

## 架构总览
下图展示了可视化接口的继承关系与职责划分，便于理解扩展点与组合方式。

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
class SectionTrackedVisual {
+setSectionCollector(collector) void
}
class LightUpdatedVisual {
+updateLight(partialTick) void
}
class ShaderLightVisual
class BlockEntityVisual_T_ {
+collectCrumblingInstances(consumer) void
}
class EntityVisual_T_
class EffectVisual_T_
class Effect {
+level() LevelAccessor
+visualize(ctx, partialTick) EffectVisual
}
Visual <|-- DynamicVisual
Visual <|-- TickableVisual
Visual <|-- SectionTrackedVisual
SectionTrackedVisual <|-- LightUpdatedVisual
SectionTrackedVisual <|-- ShaderLightVisual
Visual <|-- BlockEntityVisual_T_
Visual <|-- EntityVisual_T_
Visual <|-- EffectVisual_T_
EffectVisual_T_ --> Effect : "关联"
```

图表来源
- [Visual.java:1-26](file://common/src/api/java/dev/engine_room/flywheel/api/visual/Visual.java#L1-L26)
- [DynamicVisual.java:1-44](file://common/src/api/java/dev/engine_room/flywheel/api/visual/DynamicVisual.java#L1-L44)
- [TickableVisual.java:1-34](file://common/src/api/java/dev/engine_room/flywheel/api/visual/TickableVisual.java#L1-L34)
- [SectionTrackedVisual.java:1-27](file://common/src/api/java/dev/engine_room/flywheel/api/visual/SectionTrackedVisual.java#L1-L27)
- [LightUpdatedVisual.java:1-23](file://common/src/api/java/dev/engine_room/flywheel/api/visual/LightUpdatedVisual.java#L1-L23)
- [ShaderLightVisual.java:1-15](file://common/src/api/java/dev/engine_room/flywheel/api/visual/ShaderLightVisual.java#L1-L15)
- [BlockEntityVisual.java:1-32](file://common/src/api/java/dev/engine_room/flywheel/api/visual/BlockEntityVisual.java#L1-L32)
- [EntityVisual.java:1-7](file://common/src/api/java/dev/engine_room/flywheel/api/visual/EntityVisual.java#L1-L7)
- [EffectVisual.java:1-5](file://common/src/api/java/dev/engine_room/flywheel/api/visual/EffectVisual.java#L1-L5)
- [Effect.java:1-22](file://common/src/api/java/dev/engine_room/flywheel/api/visual/Effect.java#L1-L22)

## 详细组件分析

### Visual 基类接口与扩展点
- 职责：统一的生命周期入口（update/delete），以及为简单动画提供每帧更新钩子。
- 扩展点：通过实现 DynamicVisual、TickableVisual、SectionTrackedVisual 等接口获得更丰富的行为。
- 适用场景：实例变化频率低、动画主要由 GPU 参数化驱动的对象。

章节来源
- [Visual.java:1-26](file://common/src/api/java/dev/engine_room/flywheel/api/visual/Visual.java#L1-L26)

### DynamicVisual 动态更新机制
- 关键方法：planFrame() 返回 Plan<Context>，框架保证该计划可与其它计划并行执行，但不会与 TickableVisual 的 tick 计划同时运行。
- Context 能力：
  - camera()/frustum()：用于视锥剔除与相机相关计算。
  - partialTick()：插值时间，用于平滑动画。
  - limiter()：距离更新限制器，可用于按需更新近处实例，减少远端开销。
- 数据变更与增量更新策略：
  - 在 planFrame 中安全地创建/获取 Instancer/Instance，并进行最小化写入。
  - 结合 DistanceUpdateLimiter 进行距离阈值判断，仅对必要实例执行更新。
  - 若需跨对象共享状态，需在计划内部自行保证同步。

```mermaid
sequenceDiagram
participant Frame as "渲染帧"
participant DV as "DynamicVisual"
participant Plan as "Plan<Context>"
participant Ctx as "Context"
participant Lim as "DistanceUpdateLimiter"
Frame->>DV : "planFrame()"
DV-->>Frame : "Plan<Context>"
Frame->>Plan : "执行计划"
Plan->>Ctx : "获取 camera/frustum/partialTick"
Plan->>Lim : "检查距离阈值"
Lim-->>Plan : "是否允许更新"
Plan-->>Frame : "完成实例增量更新"
```

图表来源
- [DynamicVisual.java:1-44](file://common/src/api/java/dev/engine_room/flywheel/api/visual/DynamicVisual.java#L1-L44)

章节来源
- [DynamicVisual.java:1-44](file://common/src/api/java/dev/engine_room/flywheel/api/visual/DynamicVisual.java#L1-L44)

### TickableVisual 定时更新功能
- 关键方法：planTick() 返回 Plan<Context>，在每 tick 结束时调用。
- 并发与互斥：与 DynamicVisual 的计划不会同时执行，避免竞争条件。
- 帧率控制：TickableVisual 基于游戏 tick 节奏，适合逻辑驱动的状态机、计时器与批量调度。

```mermaid
flowchart TD
Start(["进入 Tick"]) --> PlanTick["调用 planTick()"]
PlanTick --> ExecPlan["执行 Plan<Context>"]
ExecPlan --> UpdateState["更新可视化状态"]
UpdateState --> End(["结束 Tick"])
```

图表来源
- [TickableVisual.java:1-34](file://common/src/api/java/dev/engine_room/flywheel/api/visual/TickableVisual.java#L1-L34)

章节来源
- [TickableVisual.java:1-34](file://common/src/api/java/dev/engine_room/flywheel/api/visual/TickableVisual.java#L1-L34)

### BlockEntityVisual 方块实体可视化
- 生命周期：与方块实体同生共灭；若位置方块状态改变（未移除方块实体），可视化将被删除并重建，因此可视化的生命周期内方块状态视为常量。
- 破碎覆盖：通过 collectCrumblingInstances(Consumer<@Nullable Instance>) 向框架提供参与破碎动画的实例集合。
- 区块管理：如需区块级联动，可结合 SectionTrackedVisual 的能力进行区块跟踪。

```mermaid
sequenceDiagram
participant BE as "BlockEntity"
participant BEV as "BlockEntityVisual"
participant SC as "SectionCollector"
participant Upd as "update/delete"
BE->>BEV : "创建/关联"
BEV->>SC : "可选：注册区块跟踪"
Note over BE,BEV : "方块状态不变则可视化保持"
BE->>Upd : "状态变化/销毁"
Upd-->>BEV : "删除并重建如需要"
BEV-->>Upd : "collectCrumblingInstances"
```

图表来源
- [BlockEntityVisual.java:1-32](file://common/src/api/java/dev/engine_room/flywheel/api/visual/BlockEntityVisual.java#L1-L32)
- [SectionTrackedVisual.java:1-27](file://common/src/api/java/dev/engine_room/flywheel/api/visual/SectionTrackedVisual.java#L1-L27)

章节来源
- [BlockEntityVisual.java:1-32](file://common/src/api/java/dev/engine_room/flywheel/api/visual/BlockEntityVisual.java#L1-L32)

### EntityVisual 实体可视化
- 角色：作为与实体绑定的可视化标记接口，具体状态同步与动画由上层管理器或实现类负责。
- 建议：对于移动实体，优先使用 TickableVisual/DynamicVisual 并在其中轮询光照与位置，必要时调用 SectionCollector.sections 切换跟踪区块。

章节来源
- [EntityVisual.java:1-7](file://common/src/api/java/dev/engine_room/flywheel/api/visual/EntityVisual.java#L1-L7)
- [LightUpdatedVisual.java:1-23](file://common/src/api/java/dev/engine_room/flywheel/api/visual/LightUpdatedVisual.java#L1-L23)

### EffectVisual 特效可视化生命周期
- 绑定关系：EffectVisual<T extends Effect> 与 Effect 一一对应，Effect 提供 level() 与 visualize(ctx, partialTick) 来创建可视化。
- 生命周期：由 Effect 的创建/销毁驱动 EffectVisual 的创建/释放，适合无网络支持的粒子式效果。

```mermaid
sequenceDiagram
participant App as "应用"
participant Eff as "Effect"
participant Ctx as "VisualizationContext"
participant EV as "EffectVisual"
App->>Eff : "创建 Effect"
Eff->>Ctx : "visualize(ctx, partialTick)"
Ctx-->>EV : "返回 EffectVisual"
App->>Eff : "销毁 Effect"
Eff-->>EV : "释放资源(delete)"
```

图表来源
- [Effect.java:1-22](file://common/src/api/java/dev/engine_room/flywheel/api/visual/Effect.java#L1-L22)
- [EffectVisual.java:1-5](file://common/src/api/java/dev/engine_room/flywheel/api/visual/EffectVisual.java#L1-L5)

章节来源
- [Effect.java:1-22](file://common/src/api/java/dev/engine_room/flywheel/api/visual/Effect.java#L1-L22)
- [EffectVisual.java:1-5](file://common/src/api/java/dev/engine_room/flywheel/api/visual/EffectVisual.java#L1-L5)

### SectionTrackedVisual、LightUpdatedVisual、ShaderLightVisual
- SectionTrackedVisual：通过 setSectionCollector(SectionCollector) 一次性设置区块收集器，随后用 sections(LongSet) 声明要跟踪的区块集合。
- LightUpdatedVisual：在区块光照更新时触发 updateLight(partialTick)，可安全查询/更新光照；可与 DynamicVisual 并行执行，但对外部状态的写操作需自行同步。
- ShaderLightVisual：标记型接口，请求后端将区块光照数据上传至 GPU，供着色器中的 flw_light* 函数查询；光照数据在所有可视化间共享。

```mermaid
flowchart TD
A["创建 SectionTrackedVisual"] --> B["setSectionCollector(collector)"]
B --> C{"是否需要光照更新?"}
C --> |是| D["实现 LightUpdatedVisual<br/>updateLight(partialTick)"]
C --> |否| E["仅跟踪区块"]
D --> F{"是否需要GPU光照?"}
F --> |是| G["实现 ShaderLightVisual"]
F --> |否| H["结束"]
```

图表来源
- [SectionTrackedVisual.java:1-27](file://common/src/api/java/dev/engine_room/flywheel/api/visual/SectionTrackedVisual.java#L1-L27)
- [LightUpdatedVisual.java:1-23](file://common/src/api/java/dev/engine_room/flywheel/api/visual/LightUpdatedVisual.java#L1-L23)
- [ShaderLightVisual.java:1-15](file://common/src/api/java/dev/engine_room/flywheel/api/visual/ShaderLightVisual.java#L1-L15)

章节来源
- [SectionTrackedVisual.java:1-27](file://common/src/api/java/dev/engine_room/flywheel/api/visual/SectionTrackedVisual.java#L1-L27)
- [LightUpdatedVisual.java:1-23](file://common/src/api/java/dev/engine_room/flywheel/api/visual/LightUpdatedVisual.java#L1-L23)
- [ShaderLightVisual.java:1-15](file://common/src/api/java/dev/engine_room/flywheel/api/visual/ShaderLightVisual.java#L1-L15)

## 依赖关系分析
- 耦合度：各可视化接口职责清晰，耦合度低；SectionTrackedVisual 作为区块跟踪能力的抽象被 LightUpdatedVisual 与 ShaderLightVisual 复用。
- 外部依赖：DynamicVisual 的 Context 依赖 Camera、FrustumIntersection 与 DistanceUpdateLimiter；Effect 依赖 LevelAccessor。
- 并发模型：DynamicVisual 与 TickableVisual 的计划互斥执行，LightUpdatedVisual 可与 DynamicVisual 并行执行，但需自行保证外部状态同步。

```mermaid
graph LR
DV["DynamicVisual"] --> Ctx["Context(camera, frustum, partialTick, limiter)"]
TV["TickableVisual"] --> TxCtx["Context(预留)"]
STV["SectionTrackedVisual"] --> SC["SectionCollector.sections(LongSet)"]
LU["LightUpdatedVisual"] --> STV
SL["ShaderLightVisual"] --> STV
BEV["BlockEntityVisual"] --> V["Visual"]
EV["EntityVisual"] --> V
Efv["EffectVisual"] --> Ef["Effect(level, visualize)"]
```

图表来源
- [DynamicVisual.java:1-44](file://common/src/api/java/dev/engine_room/flywheel/api/visual/DynamicVisual.java#L1-L44)
- [TickableVisual.java:1-34](file://common/src/api/java/dev/engine_room/flywheel/api/visual/TickableVisual.java#L1-L34)
- [SectionTrackedVisual.java:1-27](file://common/src/api/java/dev/engine_room/flywheel/api/visual/SectionTrackedVisual.java#L1-L27)
- [LightUpdatedVisual.java:1-23](file://common/src/api/java/dev/engine_room/flywheel/api/visual/LightUpdatedVisual.java#L1-L23)
- [ShaderLightVisual.java:1-15](file://common/src/api/java/dev/engine_room/flywheel/api/visual/ShaderLightVisual.java#L1-L15)
- [BlockEntityVisual.java:1-32](file://common/src/api/java/dev/engine_room/flywheel/api/visual/BlockEntityVisual.java#L1-L32)
- [EntityVisual.java:1-7](file://common/src/api/java/dev/engine_room/flywheel/api/visual/EntityVisual.java#L1-L7)
- [EffectVisual.java:1-5](file://common/src/api/java/dev/engine_room/flywheel/api/visual/EffectVisual.java#L1-L5)
- [Effect.java:1-22](file://common/src/api/java/dev/engine_room/flywheel/api/visual/Effect.java#L1-L22)

章节来源
- [DynamicVisual.java:1-44](file://common/src/api/java/dev/engine_room/flywheel/api/visual/DynamicVisual.java#L1-L44)
- [TickableVisual.java:1-34](file://common/src/api/java/dev/engine_room/flywheel/api/visual/TickableVisual.java#L1-L34)
- [SectionTrackedVisual.java:1-27](file://common/src/api/java/dev/engine_room/flywheel/api/visual/SectionTrackedVisual.java#L1-L27)
- [LightUpdatedVisual.java:1-23](file://common/src/api/java/dev/engine_room/flywheel/api/visual/LightUpdatedVisual.java#L1-L23)
- [ShaderLightVisual.java:1-15](file://common/src/api/java/dev/engine_room/flywheel/api/visual/ShaderLightVisual.java#L1-L15)
- [BlockEntityVisual.java:1-32](file://common/src/api/java/dev/engine_room/flywheel/api/visual/BlockEntityVisual.java#L1-L32)
- [EntityVisual.java:1-7](file://common/src/api/java/dev/engine_room/flywheel/api/visual/EntityVisual.java#L1-L7)
- [EffectVisual.java:1-5](file://common/src/api/java/dev/engine_room/flywheel/api/visual/EffectVisual.java#L1-L5)
- [Effect.java:1-22](file://common/src/api/java/dev/engine_room/flywheel/api/visual/Effect.java#L1-L22)

## 性能考虑
- 选择合适接口：
  - 实例变化少、动画由 GPU 驱动：优先使用 Visual.update。
  - 复杂 CPU 动画或逐帧实例修改：使用 DynamicVisual.planFrame。
  - 逻辑驱动的状态机与计时：使用 TickableVisual.planTick。
- 增量更新：
  - 利用 DynamicVisual.Context.limiter() 进行距离阈值过滤，仅更新近处实例。
  - 在 planFrame/planTick 中进行最小化写入，避免全量刷新。
- 区块与光照：
  - 使用 SectionTrackedVisual 精确声明跟踪区块，减少无关区块的数据传输。
  - 需要 GPU 光照查询时使用 ShaderLightVisual；否则仅在 LightUpdatedVisual 中 CPU 侧更新。
- 并发与同步：
  - DynamicVisual 与 TickableVisual 的计划互斥执行；LightUpdatedVisual 可与 DynamicVisual 并行，但对外部共享状态需自行加锁或原子化。

[本节为通用指导，不直接分析具体文件]

## 故障排查指南
- 常见问题
  - 忘记调用 delete()：导致资源泄漏，确保在对象销毁路径上调用 delete()。
  - 并发写冲突：在 LightUpdatedVisual.updateLight 与 DynamicVisual.planFrame 之间访问共享状态时未同步，引发数据竞争。
  - 区块跟踪缺失：移动对象未调用 SectionCollector.sections 切换区块，导致光照或可见性异常。
  - 过度更新：未在 planFrame 中使用 limiter 或距离阈值，造成大量远端实例更新。
- 定位建议
  - 在 planFrame/planTick 中打印关键变量（位置、距离、区块ID）。
  - 确认 Effect 的 visualize 返回值是否正确持有引用，避免提前回收。
  - 检查 BlockEntityVisual.collectCrumblingInstances 是否遗漏必要实例。

[本节为通用指导，不直接分析具体文件]

## 结论
Flywheel 的可视化 API 通过清晰的接口分层与可扩展的设计，为不同场景提供了合适的更新机制与生命周期管理。合理选择接口、遵循并发约定、利用区块与光照能力，并结合距离限制与增量更新，可在保证视觉效果的同时获得优异的性能表现。

[本节为总结性内容，不直接分析具体文件]

## 附录：使用示例与最佳实践
- 创建 DynamicVisual
  - 在 planFrame 中获取 Context，使用 limiter 进行距离筛选，按需更新实例。
  - 参考路径：[DynamicVisual.java:1-44](file://common/src/api/java/dev/engine_room/flywheel/api/visual/DynamicVisual.java#L1-L44)
- 创建 TickableVisual
  - 在 planTick 中执行逻辑更新，例如计时器、状态机推进。
  - 参考路径：[TickableVisual.java:1-34](file://common/src/api/java/dev/engine_room/flywheel/api/visual/TickableVisual.java#L1-L34)
- 创建 BlockEntityVisual
  - 在构造时记录方块实体位置，必要时实现 SectionTrackedVisual 以跟踪区块；实现 collectCrumblingInstances 以支持破碎动画。
  - 参考路径：[BlockEntityVisual.java:1-32](file://common/src/api/java/dev/engine_room/flywheel/api/visual/BlockEntityVisual.java#L1-L32)
- 创建 EntityVisual
  - 作为标记接口，由上层管理器负责状态同步与动画；移动实体建议在 TickableVisual/DynamicVisual 中轮询光照并切换区块。
  - 参考路径：[EntityVisual.java:1-7](file://common/src/api/java/dev/engine_room/flywheel/api/visual/EntityVisual.java#L1-L7)
- 创建 EffectVisual
  - 实现 Effect.visualize(ctx, partialTick) 返回 EffectVisual；在 Effect 销毁时释放对应可视化。
  - 参考路径：[Effect.java:1-22](file://common/src/api/java/dev/engine_room/flywheel/api/visual/Effect.java#L1-L22), [EffectVisual.java:1-5](file://common/src/api/java/dev/engine_room/flywheel/api/visual/EffectVisual.java#L1-L5)
- 性能优化技巧
  - 使用 DistanceUpdateLimiter 进行距离阈值过滤。
  - 仅在 planFrame/planTick 中进行最小化写入。
  - 合理使用 SectionTrackedVisual 与 ShaderLightVisual，避免不必要的区块与光照数据传输。

[本节为示例与最佳实践，不直接分析具体文件]