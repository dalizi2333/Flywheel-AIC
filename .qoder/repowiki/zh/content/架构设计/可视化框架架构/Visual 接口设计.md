# Visual 接口设计

<cite>
**本文引用的文件**   
- [Visual.java](file://common/src/api/java/dev/engine_room/flywheel/api/visual/Visual.java)
- [DynamicVisual.java](file://common/src/api/java/dev/engine_room/flywheel/api/visual/DynamicVisual.java)
- [TickableVisual.java](file://common/src/api/java/dev/engine_room/flywheel/api/visual/TickableVisual.java)
- [LightUpdatedVisual.java](file://common/src/api/java/dev/engine_room/flywheel/api/visual/LightUpdatedVisual.java)
- [SectionTrackedVisual.java](file://common/src/api/java/dev/engine_room/flywheel/api/visual/SectionTrackedVisual.java)
- [ShaderLightVisual.java](file://common/src/api/java/dev/engine_room/flywheel/api/visual/ShaderLightVisual.java)
- [EffectVisual.java](file://common/src/api/java/dev/engine_room/flywheel/api/visual/EffectVisual.java)
- [EntityVisual.java](file://common/src/api/java/dev/engine_room/flywheel/api/visual/EntityVisual.java)
- [BlockEntityVisual.java](file://common/src/api/java/dev/engine_room/flywheel/api/visual/BlockEntityVisual.java)
- [DistanceUpdateLimiter.java](file://common/src/api/java/dev/engine_room/flywheel/api/visual/DistanceUpdateLimiter.java)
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
7. [性能考虑](#性能考虑)
8. [故障排查指南](#故障排查指南)
9. [结论](#结论)
10. [附录](#附录)

## 简介
本文件系统化梳理 Flywheel 的 Visual 接口族设计，重点解释：
- Visual 的核心职责与生命周期方法 update()、delete() 的作用与调用时机
- DynamicVisual、TickableVisual、LightUpdatedVisual 等扩展接口的差异与适用场景
- 不同可视化类型的生命周期管理、更新策略与资源释放机制
- 接口继承关系图、关键方法的调用时序图
- 如何选择合适类型以及性能优化要点

## 项目结构
Visual 相关接口集中于 API 层，实现细节位于 impl 包。本节聚焦接口定义与上下文实现类，帮助理解框架如何为开发者提供统一的可视化抽象。

```mermaid
graph TB
subgraph "API 层"
V["Visual"]
DV["DynamicVisual"]
TV["TickableVisual"]
LU["LightUpdatedVisual"]
STV["SectionTrackedVisual"]
SLV["ShaderLightVisual"]
EV["EffectVisual<T>"]
ETV["EntityVisual<T>"]
BEV["BlockEntityVisual<T>"]
DUL["DistanceUpdateLimiter"]
end
subgraph "实现层"
DVC["DynamicVisualContextImpl"]
TVC["TickableVisualContextImpl"]
end
V --> DV
V --> TV
V --> LU
LU --> STV
STV --> SLV
DV --> DVC
TV --> TVC
DV --> DUL
```

图表来源
- [Visual.java:1-26](file://common/src/api/java/dev/engine_room/flywheel/api/visual/Visual.java#L1-L26)
- [DynamicVisual.java:1-44](file://common/src/api/java/dev/engine_room/flywheel/api/visual/DynamicVisual.java#L1-L44)
- [TickableVisual.java:1-34](file://common/src/api/java/dev/engine_room/flywheel/api/visual/TickableVisual.java#L1-L34)
- [LightUpdatedVisual.java:1-23](file://common/src/api/java/dev/engine_room/flywheel/api/visual/LightUpdatedVisual.java#L1-L23)
- [SectionTrackedVisual.java:1-27](file://common/src/api/java/dev/engine_room/flywheel/api/visual/SectionTrackedVisual.java#L1-L27)
- [ShaderLightVisual.java:1-15](file://common/src/api/java/dev/engine_room/flywheel/api/visual/ShaderLightVisual.java#L1-L15)
- [EffectVisual.java:1-5](file://common/src/api/java/dev/engine_room/flywheel/api/visual/EffectVisual.java#L1-L5)
- [EntityVisual.java:1-7](file://common/src/api/java/dev/engine_room/flywheel/api/visual/EntityVisual.java#L1-L7)
- [BlockEntityVisual.java:1-32](file://common/src/api/java/dev/engine_room/flywheel/api/visual/BlockEntityVisual.java#L1-L32)
- [DistanceUpdateLimiter.java:1-18](file://common/src/api/java/dev/engine_room/flywheel/api/visual/DistanceUpdateLimiter.java#L1-L18)
- [DynamicVisualContextImpl.java:1-12](file://common/src/main/java/dev/engine_room/flywheel/impl/visual/DynamicVisualContextImpl.java#L1-L12)
- [TickableVisualContextImpl.java:1-8](file://common/src/main/java/dev/engine_room/flywheel/impl/visual/TickableVisualContextImpl.java#L1-L8)

章节来源
- [Visual.java:1-26](file://common/src/api/java/dev/engine_room/flywheel/api/visual/Visual.java#L1-L26)
- [DynamicVisual.java:1-44](file://common/src/api/java/dev/engine_room/flywheel/api/visual/DynamicVisual.java#L1-L44)
- [TickableVisual.java:1-34](file://common/src/api/java/dev/engine_room/flywheel/api/visual/TickableVisual.java#L1-L34)
- [LightUpdatedVisual.java:1-23](file://common/src/api/java/dev/engine_room/flywheel/api/visual/LightUpdatedVisual.java#L1-L23)
- [SectionTrackedVisual.java:1-27](file://common/src/api/java/dev/engine_room/flywheel/api/visual/SectionTrackedVisual.java#L1-L27)
- [ShaderLightVisual.java:1-15](file://common/src/api/java/dev/engine_room/flywheel/api/visual/ShaderLightVisual.java#L1-L15)
- [EffectVisual.java:1-5](file://common/src/api/java/dev/engine_room/flywheel/api/visual/EffectVisual.java#L1-L5)
- [EntityVisual.java:1-7](file://common/src/api/java/dev/engine_room/flywheel/api/visual/EntityVisual.java#L1-L7)
- [BlockEntityVisual.java:1-32](file://common/src/api/java/dev/engine_room/flywheel/api/visual/BlockEntityVisual.java#L1-L32)
- [DistanceUpdateLimiter.java:1-18](file://common/src/api/java/dev/engine_room/flywheel/api/visual/DistanceUpdateLimiter.java#L1-L18)
- [DynamicVisualContextImpl.java:1-12](file://common/src/main/java/dev/engine_room/flywheel/impl/visual/DynamicVisualContextImpl.java#L1-L12)
- [TickableVisualContextImpl.java:1-8](file://common/src/main/java/dev/engine_room/flywheel/impl/visual/TickableVisualContextImpl.java#L1-L8)

## 核心组件
- Visual：所有可视化的基础接口，定义每帧更新的入口 update(partialTick) 与资源释放 delete()。适用于实例变化不频繁、动画由 GPU 驱动的渲染路径。
- DynamicVisual：在每帧开始时提供 planFrame() 回调，适合复杂或 CPU 驱动动画；返回 Plan<Context>，可在计划中安全创建/获取 Instancer/Instance。
- TickableVisual：在每 tick 结束时提供 planTick() 回调，适合按逻辑 tick 推进的状态更新。
- LightUpdatedVisual：监听区块光照更新，配合 SectionTrackedVisual 进行区块级追踪；updateLight(partialTick) 在构造后及区块光照更新时调用。
- SectionTrackedVisual：通过 setSectionCollector(SectionCollector) 声明需要追踪的区块集合（LongSet），用于光照数据分发与可见性管理。
- ShaderLightVisual：标记型接口，表示该可视化请求 GPU 端区块光照数据，供着色器查询。
- EffectVisual、EntityVisual、BlockEntityVisual：面向特定对象或效果的标记接口，分别对应 Effect、Entity、BlockEntity 的生命周期绑定。

章节来源
- [Visual.java:1-26](file://common/src/api/java/dev/engine_room/flywheel/api/visual/Visual.java#L1-L26)
- [DynamicVisual.java:1-44](file://common/src/api/java/dev/engine_room/flywheel/api/visual/DynamicVisual.java#L1-L44)
- [TickableVisual.java:1-34](file://common/src/api/java/dev/engine_room/flywheel/api/visual/TickableVisual.java#L1-L34)
- [LightUpdatedVisual.java:1-23](file://common/src/api/java/dev/engine_room/flywheel/api/visual/LightUpdatedVisual.java#L1-L23)
- [SectionTrackedVisual.java:1-27](file://common/src/api/java/dev/engine_room/flywheel/api/visual/SectionTrackedVisual.java#L1-L27)
- [ShaderLightVisual.java:1-15](file://common/src/api/java/dev/engine_room/flywheel/api/visual/ShaderLightVisual.java#L1-L15)
- [EffectVisual.java:1-5](file://common/src/api/java/dev/engine_room/flywheel/api/visual/EffectVisual.java#L1-L5)
- [EntityVisual.java:1-7](file://common/src/api/java/dev/engine_room/flywheel/api/visual/EntityVisual.java#L1-L7)
- [BlockEntityVisual.java:1-32](file://common/src/api/java/dev/engine_room/flywheel/api/visual/BlockEntityVisual.java#L1-L32)

## 架构总览
下图展示 Visual 接口族及其上下文实现的继承与协作关系，强调“每帧计划”和“每 tick 计划”的解耦，以及光照追踪与着色器光数据的关联。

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
class LightUpdatedVisual {
+updateLight(partialTick) void
}
class SectionTrackedVisual {
+setSectionCollector(collector) void
}
class ShaderLightVisual
class EffectVisual_T_ {
}
class EntityVisual_T_ {
}
class BlockEntityVisual_T_ {
+collectCrumblingInstances(consumer) void
}
class DistanceUpdateLimiter {
+shouldUpdate(distanceSquared) boolean
}
class DynamicVisualContextImpl {
+camera() Camera
+frustum() FrustumIntersection
+partialTick() float
+limiter() DistanceUpdateLimiter
}
class TickableVisualContextImpl
Visual <|-- DynamicVisual
Visual <|-- TickableVisual
Visual <|-- LightUpdatedVisual
LightUpdatedVisual --|> SectionTrackedVisual
SectionTrackedVisual <|-- ShaderLightVisual
Visual <|-- EffectVisual_T_
Visual <|-- EntityVisual_T_
Visual <|-- BlockEntityVisual_T_
DynamicVisual ..> DistanceUpdateLimiter : "使用"
DynamicVisual ..> DynamicVisualContextImpl : "上下文"
TickableVisual ..> TickableVisualContextImpl : "上下文"
```

图表来源
- [Visual.java:1-26](file://common/src/api/java/dev/engine_room/flywheel/api/visual/Visual.java#L1-L26)
- [DynamicVisual.java:1-44](file://common/src/api/java/dev/engine_room/flywheel/api/visual/DynamicVisual.java#L1-L44)
- [TickableVisual.java:1-34](file://common/src/api/java/dev/engine_room/flywheel/api/visual/TickableVisual.java#L1-L34)
- [LightUpdatedVisual.java:1-23](file://common/src/api/java/dev/engine_room/flywheel/api/visual/LightUpdatedVisual.java#L1-L23)
- [SectionTrackedVisual.java:1-27](file://common/src/api/java/dev/engine_room/flywheel/api/visual/SectionTrackedVisual.java#L1-L27)
- [ShaderLightVisual.java:1-15](file://common/src/api/java/dev/engine_room/flywheel/api/visual/ShaderLightVisual.java#L1-L15)
- [EffectVisual.java:1-5](file://common/src/api/java/dev/engine_room/flywheel/api/visual/EffectVisual.java#L1-L5)
- [EntityVisual.java:1-7](file://common/src/api/java/dev/engine_room/flywheel/api/visual/EntityVisual.java#L1-L7)
- [BlockEntityVisual.java:1-32](file://common/src/api/java/dev/engine_room/flywheel/api/visual/BlockEntityVisual.java#L1-L32)
- [DistanceUpdateLimiter.java:1-18](file://common/src/api/java/dev/engine_room/flywheel/api/visual/DistanceUpdateLimiter.java#L1-L18)
- [DynamicVisualContextImpl.java:1-12](file://common/src/main/java/dev/engine_room/flywheel/impl/visual/DynamicVisualContextImpl.java#L1-L12)
- [TickableVisualContextImpl.java:1-8](file://common/src/main/java/dev/engine_room/flywheel/impl/visual/TickableVisualContextImpl.java#L1-L8)

## 详细组件分析

### Visual 基础接口
- update(float partialTick)：每帧调用，适合轻量更新或仅修改 GPU 可参数化的属性。
- delete()：释放资源，确保无内存泄漏与未释放的 GPU 资源。

章节来源
- [Visual.java:1-26](file://common/src/api/java/dev/engine_room/flywheel/api/visual/Visual.java#L1-L26)

### DynamicVisual 动态更新
- planFrame()：每帧开始执行，返回一个 Plan<Context>，允许并行化执行；可与 TickableVisual 的计划互斥执行，避免并发冲突。
- Context：包含 camera、frustum、partialTick、DistanceUpdateLimiter，便于视锥剔除与距离限频。
- 适用场景：复杂动画、CPU 密集计算、需要逐帧重建实例或矩阵的场景。

章节来源
- [DynamicVisual.java:1-44](file://common/src/api/java/dev/engine_room/flywheel/api/visual/DynamicVisual.java#L1-L44)
- [DynamicVisualContextImpl.java:1-12](file://common/src/main/java/dev/engine_room/flywheel/impl/visual/DynamicVisualContextImpl.java#L1-L12)
- [DistanceUpdateLimiter.java:1-18](file://common/src/api/java/dev/engine_room/flywheel/api/visual/DistanceUpdateLimiter.java#L1-L18)

### TickableVisual 逻辑 tick 更新
- planTick()：每 tick 结束执行，返回 Plan<Context>，适合状态机推进、AI 决策、物理步进等。
- 与 DynamicVisual 的计划不会同时执行，保证线程安全。

章节来源
- [TickableVisual.java:1-34](file://common/src/api/java/dev/engine_room/flywheel/api/visual/TickableVisual.java#L1-L34)
- [TickableVisualContextImpl.java:1-8](file://common/src/main/java/dev/engine_room/flywheel/impl/visual/TickableVisualContextImpl.java#L1-L8)

### LightUpdatedVisual 与 SectionTrackedVisual
- LightUpdatedVisual.updateLight(float partialTick)：在构造后与所在区块光照更新时调用，允许多区块同时更新但只触发一次回调。
- SectionTrackedVisual.setSectionCollector(SectionCollector)：在创建时设置一次，通过 sections(LongSet) 声明要追踪的区块集合。
- ShaderLightVisual：标记接口，启用 GPU 端区块光照数据供着色器查询。

章节来源
- [LightUpdatedVisual.java:1-23](file://common/src/api/java/dev/engine_room/flywheel/api/visual/LightUpdatedVisual.java#L1-L23)
- [SectionTrackedVisual.java:1-27](file://common/src/api/java/dev/engine_room/flywheel/api/visual/SectionTrackedVisual.java#L1-L27)
- [ShaderLightVisual.java:1-15](file://common/src/api/java/dev/engine_room/flywheel/api/visual/ShaderLightVisual.java#L1-L15)

### 其他标记接口
- EffectVisual<T extends Effect>：与 Effect 绑定的可视化，独立于游戏实体。
- EntityVisual<T extends Entity>：与实体绑定的可视化。
- BlockEntityVisual<T extends BlockEntity>：与方块实体绑定的可视化，支持收集破碎时的实例以显示破碎特效。

章节来源
- [EffectVisual.java:1-5](file://common/src/api/java/dev/engine_room/flywheel/api/visual/EffectVisual.java#L1-L5)
- [EntityVisual.java:1-7](file://common/src/api/java/dev/engine_room/flywheel/api/visual/EntityVisual.java#L1-L7)
- [BlockEntityVisual.java:1-32](file://common/src/api/java/dev/engine_room/flywheel/api/visual/BlockEntityVisual.java#L1-L32)

### 方法调用时序图（每帧与每 tick）
```mermaid
sequenceDiagram
participant Engine as "引擎"
participant DV as "DynamicVisual"
participant TV as "TickableVisual"
participant LU as "LightUpdatedVisual"
participant Plan as "Plan"
participant Ctx as "Context"
Engine->>DV : "planFrame()"
DV-->>Engine : "Plan<Context>"
Engine->>Plan : "执行计划"
Plan->>Ctx : "访问 camera/frustum/partialTick/limiter"
Note over DV,Plan : "可与 TickableVisual 的计划互斥执行"
Engine->>TV : "planTick()"
TV-->>Engine : "Plan<Context>"
Engine->>Plan : "执行计划"
Note over TV,Plan : "与 DynamicVisual 的计划不会同时执行"
Engine->>LU : "updateLight(partialTick)"
Note over LU : "构造后与区块光照更新时调用"
```

图表来源
- [DynamicVisual.java:1-44](file://common/src/api/java/dev/engine_room/flywheel/api/visual/DynamicVisual.java#L1-L44)
- [TickableVisual.java:1-34](file://common/src/api/java/dev/engine_room/flywheel/api/visual/TickableVisual.java#L1-L34)
- [LightUpdatedVisual.java:1-23](file://common/src/api/java/dev/engine_room/flywheel/api/visual/LightUpdatedVisual.java#L1-L23)
- [DynamicVisualContextImpl.java:1-12](file://common/src/main/java/dev/engine_room/flywheel/impl/visual/DynamicVisualContextImpl.java#L1-L12)

### 算法流程图（基于距离的更新限频）
```mermaid
flowchart TD
Start(["进入 shouldUpdate"]) --> GetDist["获取距离平方 distanceSquared"]
GetDist --> Check{"是否超过阈值?"}
Check --> |否| ReturnFalse["返回 false<br/>跳过更新"]
Check --> |是| ReturnTrue["返回 true<br/>允许更新"]
ReturnFalse --> End(["结束"])
ReturnTrue --> End
```

图表来源
- [DistanceUpdateLimiter.java:1-18](file://common/src/api/java/dev/engine_room/flywheel/api/visual/DistanceUpdateLimiter.java#L1-L18)

## 依赖关系分析
- DynamicVisual 依赖 Context（含相机、视锥、部分刻度、距离限频），用于每帧计算与剔除。
- TickableVisual 依赖轻量 Context（当前为空，预留扩展）。
- LightUpdatedVisual 依赖 SectionTrackedVisual 的区块追踪能力，进一步可由 ShaderLightVisual 启用 GPU 光照数据。
- 各标记接口（Effect/Entity/BlockEntity）与 Visual 组合，形成对象生命周期绑定的可视化。

```mermaid
graph LR
DV["DynamicVisual"] --> Ctx["Context(camera, frustum, partialTick, limiter)"]
TV["TickableVisual"] --> TCtx["Context(预留)"]
LU["LightUpdatedVisual"] --> STV["SectionTrackedVisual"]
STV --> SLV["ShaderLightVisual"]
V["Visual"] --> EV["EffectVisual"]
V --> ETV["EntityVisual"]
V --> BEV["BlockEntityVisual"]
```

图表来源
- [DynamicVisual.java:1-44](file://common/src/api/java/dev/engine_room/flywheel/api/visual/DynamicVisual.java#L1-L44)
- [TickableVisual.java:1-34](file://common/src/api/java/dev/engine_room/flywheel/api/visual/TickableVisual.java#L1-L34)
- [LightUpdatedVisual.java:1-23](file://common/src/api/java/dev/engine_room/flywheel/api/visual/LightUpdatedVisual.java#L1-L23)
- [SectionTrackedVisual.java:1-27](file://common/src/api/java/dev/engine_room/flywheel/api/visual/SectionTrackedVisual.java#L1-L27)
- [ShaderLightVisual.java:1-15](file://common/src/api/java/dev/engine_room/flywheel/api/visual/ShaderLightVisual.java#L1-L15)
- [EffectVisual.java:1-5](file://common/src/api/java/dev/engine_room/flywheel/api/visual/EffectVisual.java#L1-L5)
- [EntityVisual.java:1-7](file://common/src/api/java/dev/engine_room/flywheel/api/visual/EntityVisual.java#L1-L7)
- [BlockEntityVisual.java:1-32](file://common/src/api/java/dev/engine_room/flywheel/api/visual/BlockEntityVisual.java#L1-L32)

章节来源
- [DynamicVisual.java:1-44](file://common/src/api/java/dev/engine_room/flywheel/api/visual/DynamicVisual.java#L1-L44)
- [TickableVisual.java:1-34](file://common/src/api/java/dev/engine_room/flywheel/api/visual/TickableVisual.java#L1-L34)
- [LightUpdatedVisual.java:1-23](file://common/src/api/java/dev/engine_room/flywheel/api/visual/LightUpdatedVisual.java#L1-L23)
- [SectionTrackedVisual.java:1-27](file://common/src/api/java/dev/engine_room/flywheel/api/visual/SectionTrackedVisual.java#L1-L27)
- [ShaderLightVisual.java:1-15](file://common/src/api/java/dev/engine_room/flywheel/api/visual/ShaderLightVisual.java#L1-L15)
- [EffectVisual.java:1-5](file://common/src/api/java/dev/engine_room/flywheel/api/visual/EffectVisual.java#L1-L5)
- [EntityVisual.java:1-7](file://common/src/api/java/dev/engine_room/flywheel/api/visual/EntityVisual.java#L1-L7)
- [BlockEntityVisual.java:1-32](file://common/src/api/java/dev/engine_room/flywheel/api/visual/BlockEntityVisual.java#L1-L32)

## 性能考虑
- 选择更新策略
  - 若动画简单且可由着色器参数化，优先使用 Visual.update()，减少 CPU 开销。
  - 若动画复杂或需 CPU 计算，使用 DynamicVisual.planFrame()，并在计划内批量更新实例。
  - 若状态随逻辑 tick 推进，使用 TickableVisual.planTick()，避免每帧重复计算。
- 距离限频
  - 利用 DistanceUpdateLimiter.shouldUpdate() 对远距离对象跳过更新，降低 CPU/GPU 压力。
- 光照更新
  - 使用 LightUpdatedVisual 仅在区块光照变化时处理，避免每帧查询。
  - 如需在着色器中查询光照，实现 ShaderLightVisual 并正确声明区块集合。
- 并发与同步
  - planFrame 与 planTick 不会同时执行，但仍需对跨视觉共享状态做适当同步。
- 资源释放
  - 在 delete() 中释放所有分配的资源，防止内存与 GPU 资源泄漏。

[本节为通用指导，无需引用具体文件]

## 故障排查指南
- 常见问题
  - 未在 delete() 释放资源导致内存泄漏或 GPU 资源未释放。
  - 在 planFrame/planTick 中直接修改外部共享状态而未加同步，引发竞态条件。
  - 未正确声明区块集合（SectionCollector.sections），导致光照数据不可用或更新不及时。
  - 误用更新接口：将应放在 planTick 的逻辑放入 update()，造成每帧重复计算。
- 定位建议
  - 检查 DistanceUpdateLimiter 的阈值设置是否合理，避免过近仍被限频或过远仍更新。
  - 确认 LightUpdatedVisual.updateLight() 的调用时机是否符合预期（构造后与区块光照更新）。
  - 验证 ShaderLightVisual 的区块集合是否正确覆盖移动范围。

章节来源
- [Visual.java:1-26](file://common/src/api/java/dev/engine_room/flywheel/api/visual/Visual.java#L1-L26)
- [DynamicVisual.java:1-44](file://common/src/api/java/dev/engine_room/flywheel/api/visual/DynamicVisual.java#L1-L44)
- [TickableVisual.java:1-34](file://common/src/api/java/dev/engine_room/flywheel/api/visual/TickableVisual.java#L1-L34)
- [LightUpdatedVisual.java:1-23](file://common/src/api/java/dev/engine_room/flywheel/api/visual/LightUpdatedVisual.java#L1-L23)
- [SectionTrackedVisual.java:1-27](file://common/src/api/java/dev/engine_room/flywheel/api/visual/SectionTrackedVisual.java#L1-L27)
- [ShaderLightVisual.java:1-15](file://common/src/api/java/dev/engine_room/flywheel/api/visual/ShaderLightVisual.java#L1-L15)
- [DistanceUpdateLimiter.java:1-18](file://common/src/api/java/dev/engine_room/flywheel/api/visual/DistanceUpdateLimiter.java#L1-L18)

## 结论
Visual 接口族提供了清晰的分层与职责划分：
- Visual 作为统一基类，规范生命周期与更新入口
- DynamicVisual 与 TickableVisual 分别针对每帧与每 tick 的更新需求
- LightUpdatedVisual 与 SectionTrackedVisual 提供区块级光照追踪与着色器光数据支持
- 标记接口（Effect/Entity/BlockEntity）将可视化与对象生命周期绑定
选择合适的接口与更新策略，结合距离限频与正确的资源释放，可获得稳定高效的渲染表现。

[本节为总结性内容，无需引用具体文件]

## 附录
- 最佳实践示例（概念性说明）
  - 对于静态或缓变模型：实现 Visual，在 update() 中仅更新必要的 GPU 参数。
  - 对于复杂动画：实现 DynamicVisual，在 planFrame() 中构建或更新实例，并使用 Context 中的视锥与距离限频。
  - 对于逻辑驱动对象：实现 TickableVisual，在 planTick() 中推进状态，必要时再在 planFrame() 中应用结果。
  - 对于光照敏感对象：实现 LightUpdatedVisual，并在 setSectionCollector 中声明所需区块；如需着色器查询，额外实现 ShaderLightVisual。
  - 对于效果或实体：实现 EffectVisual/EntityVisual，并在 delete() 中清理资源。
  - 对于方块实体：实现 BlockEntityVisual，按需收集破碎实例以显示破碎特效。

[本节为概念性指导，无需引用具体文件]