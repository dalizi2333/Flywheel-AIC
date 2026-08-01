# DynamicVisual动态接口

<cite>
**本文引用的文件**   
- [DynamicVisual.java](file://common/src/api/java/dev/engine_room/flywheel/api/visual/DynamicVisual.java)
- [Visual.java](file://common/src/api/java/dev/engine_room/flywheel/api/visual/Visual.java)
- [TickableVisual.java](file://common/src/api/java/dev/engine_room/flywheel/api/visual/TickableVisual.java)
- [Plan.java](file://common/src/api/java/dev/engine_room/flywheel/api/task/Plan.java)
- [Instance.java](file://common/src/api/java/dev/engine_room/flywheel/api/instance/Instance.java)
- [Instancer.java](file://common/src/api/java/dev/engine_room/flywheel/api/instance/Instancer.java)
- [Engine.java](file://common/src/api/java/dev/engine_room/flywheel/api/backend/Engine.java)
- [DynamicVisualContextImpl.java](file://common/src/main/java/dev/engine_room/flywheel/impl/visual/DynamicVisualContextImpl.java)
- [DistanceUpdateLimiterImpl.java](file://common/src/main/java/dev/engine_room/flywheel/impl/visual/DistanceUpdateLimiterImpl.java)
- [NonLimiter.java](file://common/src/main/java/dev/engine_room/flywheel/impl/visual/NonLimiter.java)
- [SimpleDynamicVisual.java](file://common/src/lib/java/dev/engine_room/flywheel/lib/visual/SimpleDynamicVisual.java)
- [ComponentEntityVisual.java](file://common/src/lib/java/dev/engine_room/flywheel/lib/visual/ComponentEntityVisual.java)
- [LightStorage.DebugVisual.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/LightStorage.java)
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
本文件围绕 Flywheel 的 DynamicVisual 动态可视接口，系统阐述其设计原理与使用方式，重点解释：
- 何时选择 DynamicVisual 而非基础 Visual.update
- planFrame 的调用时机、并发模型与线程约束
- 上下文 Context 提供的相机、视锥、部分刻度和距离更新限制器
- 与 GPU 实例化系统的集成路径与优化技巧
- 复杂动画（粒子、流体、实时数据可视化）的实现范式与注意事项

## 项目结构
DynamicVisual 位于 API 层，配合任务计划 Plan、实例化 Instancer/Instance、以及后端渲染引擎 Engine 形成完整的“每帧更新—提交计划—批量绘制”管线。实现侧提供 SimpleDynamicVisual 简化模板，以及若干示例与调试可视化。

```mermaid
graph TB
subgraph "API层"
A["Visual"]
B["DynamicVisual"]
C["TickableVisual"]
D["Plan<C>"]
E["Instancer<I>"]
F["Instance"]
end
subgraph "实现层"
G["DynamicVisualContextImpl"]
H["SimpleDynamicVisual"]
I["ComponentEntityVisual"]
J["DistanceUpdateLimiterImpl / NonLimiter"]
end
subgraph "后端"
K["Engine.render(...)"]
L["IndirectCullingGroup(批处理/剔除)"]
end
A --> B
A --> C
B --> D
C --> D
E --> F
B --> E
B --> F
H --> B
I --> H
G --> B
J --> B
K --> L
```

图表来源
- [DynamicVisual.java:17-28](file://common/src/api/java/dev/engine_room/flywheel/api/visual/DynamicVisual.java#L17-L28)
- [Visual.java:11-19](file://common/src/api/java/dev/engine_room/flywheel/api/visual/Visual.java#L11-L19)
- [TickableVisual.java:13-24](file://common/src/api/java/dev/engine_room/flywheel/api/visual/TickableVisual.java#L13-L24)
- [Plan.java:3-13](file://common/src/api/java/dev/engine_room/flywheel/api/task/Plan.java#L3-L13)
- [Instancer.java:25-30](file://common/src/api/java/dev/engine_room/flywheel/api/instance/Instancer.java#L25-L30)
- [Instance.java:3-18](file://common/src/api/java/dev/engine_room/flywheel/api/instance/Instance.java#L3-L18)
- [DynamicVisualContextImpl.java:9-11](file://common/src/main/java/dev/engine_room/flywheel/impl/visual/DynamicVisualContextImpl.java#L9-L11)
- [SimpleDynamicVisual.java:9-25](file://common/src/lib/java/dev/engine_room/flywheel/lib/visual/SimpleDynamicVisual.java#L9-L25)
- [ComponentEntityVisual.java:10-26](file://common/src/lib/java/dev/engine_room/flywheel/lib/visual/ComponentEntityVisual.java#L10-L26)
- [DistanceUpdateLimiterImpl.java:5-9](file://common/src/main/java/dev/engine_room/flywheel/impl/visual/DistanceUpdateLimiterImpl.java#L5-L9)
- [NonLimiter.java:3-11](file://common/src/main/java/dev/engine_room/flywheel/impl/visual/NonLimiter.java#L3-L11)
- [Engine.java:62-68](file://common/src/api/java/dev/engine_room/flywheel/api/backend/Engine.java#L62-L68)

章节来源
- [DynamicVisual.java:17-28](file://common/src/api/java/dev/engine_room/flywheel/api/visual/DynamicVisual.java#L17-L28)
- [Visual.java:11-19](file://common/src/api/java/dev/engine_room/flywheel/api/visual/Visual.java#L11-L19)
- [TickableVisual.java:13-24](file://common/src/api/java/dev/engine_room/flywheel/api/visual/TickableVisual.java#L13-L24)
- [Plan.java:3-13](file://common/src/api/java/dev/engine_room/flywheel/api/task/Plan.java#L3-L13)
- [Instancer.java:25-30](file://common/src/api/java/dev/engine_room/flywheel/api/instance/Instancer.java#L25-L30)
- [Instance.java:3-18](file://common/src/api/java/dev/engine_room/flywheel/api/instance/Instance.java#L3-L18)
- [DynamicVisualContextImpl.java:9-11](file://common/src/main/java/dev/engine_room/flywheel/impl/visual/DynamicVisualContextImpl.java#L9-L11)
- [SimpleDynamicVisual.java:9-25](file://common/src/lib/java/dev/engine_room/flywheel/lib/visual/SimpleDynamicVisual.java#L9-L25)
- [ComponentEntityVisual.java:10-26](file://common/src/lib/java/dev/engine_room/flywheel/lib/visual/ComponentEntityVisual.java#L10-L26)
- [DistanceUpdateLimiterImpl.java:5-9](file://common/src/main/java/dev/engine_room/flywheel/impl/visual/DistanceUpdateLimiterImpl.java#L5-L9)
- [NonLimiter.java:3-11](file://common/src/main/java/dev/engine_room/flywheel/impl/visual/NonLimiter.java#L3-L11)
- [Engine.java:62-68](file://common/src/api/java/dev/engine_room/flywheel/api/backend/Engine.java#L62-L68)

## 核心组件
- Visual：基础视觉接口，适合实例变化不频繁、以 GPU 驱动的动画；通过 update(partialTick) 更新实例。
- DynamicVisual：在每帧开始时提供回调，返回一个 Plan<Context>，用于 CPU 密集型或复杂逻辑驱动的动态更新。
- TickableVisual：在每 tick 结束时回调，适合非帧级但需要周期性更新的场景。
- Plan：可执行的任务单元，支持顺序组合 then 与并行组合 and，execute 时必须调用完成回调。
- Instancer/Instance：GPU 实例化 API，创建并复用实例，支持 setChanged 标记增量更新。
- Engine：后端渲染入口，保证 render 在渲染线程调用，且位于帧计划执行之后。

章节来源
- [Visual.java:11-19](file://common/src/api/java/dev/engine_room/flywheel/api/visual/Visual.java#L11-L19)
- [DynamicVisual.java:17-28](file://common/src/api/java/dev/engine_room/flywheel/api/visual/DynamicVisual.java#L17-L28)
- [TickableVisual.java:13-24](file://common/src/api/java/dev/engine_room/flywheel/api/visual/TickableVisual.java#L13-L24)
- [Plan.java:3-13](file://common/src/api/java/dev/engine_room/flywheel/api/task/Plan.java#L3-L13)
- [Instancer.java:25-30](file://common/src/api/java/dev/engine_room/flywheel/api/instance/Instancer.java#L25-L30)
- [Instance.java:3-18](file://common/src/api/java/dev/engine_room/flywheel/api/instance/Instance.java#L3-L18)
- [Engine.java:62-68](file://common/src/api/java/dev/engine_room/flywheel/api/backend/Engine.java#L62-L68)

## 架构总览
DynamicVisual 的工作流：每帧开始由框架调用 planFrame，返回 Plan<Context>；该计划被提交到任务执行器，执行 beginFrame/自定义逻辑，期间可安全地创建/获取 Instancer/Instance，并通过 Instance.setChanged 标记增量更新；随后进入渲染阶段，由 Engine.render 统一绘制。

```mermaid
sequenceDiagram
participant Frame as "帧循环"
participant DV as "DynamicVisual"
participant Plan as "Plan<Context>"
participant Exec as "任务执行器"
participant Eng as "Engine"
Frame->>DV : "planFrame()"
DV-->>Frame : "返回 Plan<Context>"
Frame->>Exec : "execute(plan, context)"
Exec->>Plan : "execute(..., onCompletion)"
Note over Plan : "内部可调用 beginFrame/自定义逻辑<br/>可创建/获取 Instancer/Instance"
Plan-->>Exec : "onCompletion() 调用"
Exec-->>Frame : "计划完成"
Frame->>Eng : "render(context)"
Eng-->>Frame : "完成绘制"
```

图表来源
- [DynamicVisual.java:17-28](file://common/src/api/java/dev/engine_room/flywheel/api/visual/DynamicVisual.java#L17-L28)
- [Plan.java:3-13](file://common/src/api/java/dev/engine_room/flywheel/api/task/Plan.java#L3-L13)
- [Engine.java:62-68](file://common/src/api/java/dev/engine_room/flywheel/api/backend/Engine.java#L62-L68)

## 详细组件分析

### DynamicVisual 与 Context
- planFrame：每帧调用，允许并行执行；与 TickableVisual.planTick 不会同时执行；可在其中安全地进行 Instancer/Instance 的创建与获取。
- Context：提供 camera、frustum、partialTick、limiter（距离更新限制器），便于基于相机和视锥进行裁剪与调度。

```mermaid
classDiagram
class DynamicVisual {
+planFrame() Plan~Context~
}
class Context {
+camera() Camera
+frustum() FrustumIntersection
+partialTick() float
+limiter() DistanceUpdateLimiter
}
class DynamicVisualContextImpl {
+camera
+frustum
+partialTick
+limiter
}
DynamicVisual <|.. DynamicVisualContextImpl : "实现"
DynamicVisual --> Context : "传递"
```

图表来源
- [DynamicVisual.java:17-42](file://common/src/api/java/dev/engine_room/flywheel/api/visual/DynamicVisual.java#L17-L42)
- [DynamicVisualContextImpl.java:9-11](file://common/src/main/java/dev/engine_room/flywheel/impl/visual/DynamicVisualContextImpl.java#L9-L11)

章节来源
- [DynamicVisual.java:17-42](file://common/src/api/java/dev/engine_room/flywheel/api/visual/DynamicVisual.java#L17-L42)
- [DynamicVisualContextImpl.java:9-11](file://common/src/main/java/dev/engine_room/flywheel/impl/visual/DynamicVisualContextImpl.java#L9-L11)

### SimpleDynamicVisual 简化模板
- 将 beginFrame(Context) 作为每帧回调，默认 planFrame 委托给 RunnablePlan 包装，降低实现复杂度。
- 与 SimpleTickableVisual.tick 不会同时调用，确保线程安全边界。

```mermaid
classDiagram
class SimpleDynamicVisual {
+beginFrame(ctx) void
+planFrame() Plan~Context~
}
class ComponentEntityVisual {
+components : List<EntityComponent>
+beginFrame(ctx) void
+_delete() void
}
SimpleDynamicVisual <|-- ComponentEntityVisual : "实现"
```

图表来源
- [SimpleDynamicVisual.java:9-25](file://common/src/lib/java/dev/engine_room/flywheel/lib/visual/SimpleDynamicVisual.java#L9-L25)
- [ComponentEntityVisual.java:10-26](file://common/src/lib/java/dev/engine_room/flywheel/lib/visual/ComponentEntityVisual.java#L10-L26)

章节来源
- [SimpleDynamicVisual.java:9-25](file://common/src/lib/java/dev/engine_room/flywheel/lib/visual/SimpleDynamicVisual.java#L9-L25)
- [ComponentEntityVisual.java:10-26](file://common/src/lib/java/dev/engine_room/flywheel/lib/visual/ComponentEntityVisual.java#L10-L26)

### 与 GPU 实例化系统集成
- Instancer.createInstance：创建实例句柄，后续修改持久化，避免每帧重复计算。
- Instance.setChanged：标记实例变更，触发增量上传与绘制。
- 在 DynamicVisual.beginFrame 中集中更新实例属性（位置、旋转、缩放、颜色、光照等），减少 CPU 开销。

```mermaid
flowchart TD
Start(["beginFrame 入口"]) --> GetInst["获取/创建 Instancer"]
GetInst --> CreateInst["createInstance() 或复用实例"]
CreateInst --> UpdateProps["设置变换与属性<br/>translate/scale/rotate/color/light"]
UpdateProps --> MarkChanged["setChanged() 标记增量更新"]
MarkChanged --> End(["结束本帧更新"])
```

图表来源
- [Instancer.java:25-30](file://common/src/api/java/dev/engine_room/flywheel/api/instance/Instancer.java#L25-L30)
- [Instance.java:8-18](file://common/src/api/java/dev/engine_room/flywheel/api/instance/Instance.java#L8-L18)
- [SimpleDynamicVisual.java:20-25](file://common/src/lib/java/dev/engine_room/flywheel/lib/visual/SimpleDynamicVisual.java#L20-L25)

章节来源
- [Instancer.java:25-30](file://common/src/api/java/dev/engine_room/flywheel/api/instance/Instancer.java#L25-L30)
- [Instance.java:8-18](file://common/src/api/java/dev/engine_room/flywheel/api/instance/Instance.java#L8-L18)
- [SimpleDynamicVisual.java:20-25](file://common/src/lib/java/dev/engine_room/flywheel/lib/visual/SimpleDynamicVisual.java#L20-L25)

### 调试可视化示例：LightStorage.DebugVisual
- 演示如何在 beginFrame 中重置实例池、按区块与 LUT 范围生成调试方块，并设置变换与颜色。
- 展示如何结合 renderOrigin 进行坐标偏移，以及如何批量设置实例属性。

章节来源
- [LightStorage.DebugVisual.java:258-392](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/LightStorage.java#L258-L392)

### 复杂动画实现范式
- 粒子效果：在 beginFrame 中根据速度/重力/噪声更新每个粒子的位置与生命周期，使用 Instance.setChanged 标记；利用 partialTick 做平滑插值。
- 流体模拟：在 CPU 端计算网格高度场或速度场，逐格生成/更新实例；结合视锥裁剪与距离限制器减少远端更新。
- 实时数据可视化：将数据源映射为实例属性（如颜色、尺度、透明度），每帧按需更新可见区域的数据点。

说明：上述范式遵循 DynamicVisual 的并发与线程约束，避免跨对象共享状态未同步问题；必要时使用 Plan.then/and 组合子任务。

[本节为概念性说明，不直接分析具体文件]

## 依赖关系分析
- DynamicVisual 依赖 Plan、Instancer、Instance 与 Context（Camera/Frustum/PartialTick/Limiter）。
- 实现层提供 SimpleDynamicVisual 与 ComponentEntityVisual 作为模板与组合式实体可视化。
- 后端 Engine 保证渲染阶段在渲染线程执行，且在帧计划完成后调用。

```mermaid
graph LR
DV["DynamicVisual"] --> P["Plan"]
DV --> ISt["Instancer"]
DV --> Ins["Instance"]
DV --> Ctx["Context(camera, frustum, partialTick, limiter)"]
SDV["SimpleDynamicVisual"] --> DV
CEV["ComponentEntityVisual"] --> SDV
ENG["Engine.render"] --> |渲染阶段| DV
```

图表来源
- [DynamicVisual.java:17-42](file://common/src/api/java/dev/engine_room/flywheel/api/visual/DynamicVisual.java#L17-L42)
- [Plan.java:3-13](file://common/src/api/java/dev/engine_room/flywheel/api/task/Plan.java#L3-L13)
- [Instancer.java:25-30](file://common/src/api/java/dev/engine_room/flywheel/api/instance/Instancer.java#L25-L30)
- [Instance.java:3-18](file://common/src/api/java/dev/engine_room/flywheel/api/instance/Instance.java#L3-L18)
- [SimpleDynamicVisual.java:9-25](file://common/src/lib/java/dev/engine_room/flywheel/lib/visual/SimpleDynamicVisual.java#L9-L25)
- [ComponentEntityVisual.java:10-26](file://common/src/lib/java/dev/engine_room/flywheel/lib/visual/ComponentEntityVisual.java#L10-L26)
- [Engine.java:62-68](file://common/src/api/java/dev/engine_room/flywheel/api/backend/Engine.java#L62-L68)

章节来源
- [DynamicVisual.java:17-42](file://common/src/api/java/dev/engine_room/flywheel/api/visual/DynamicVisual.java#L17-L42)
- [Plan.java:3-13](file://common/src/api/java/dev/engine_room/flywheel/api/task/Plan.java#L3-L13)
- [Instancer.java:25-30](file://common/src/api/java/dev/engine_room/flywheel/api/instance/Instancer.java#L25-L30)
- [Instance.java:3-18](file://common/src/api/java/dev/engine_room/flywheel/api/instance/Instance.java#L3-L18)
- [SimpleDynamicVisual.java:9-25](file://common/src/lib/java/dev/engine_room/flywheel/lib/visual/SimpleDynamicVisual.java#L9-L25)
- [ComponentEntityVisual.java:10-26](file://common/src/lib/java/dev/engine_room/flywheel/lib/visual/ComponentEntityVisual.java#L10-L26)
- [Engine.java:62-68](file://common/src/api/java/dev/engine_room/flywheel/api/backend/Engine.java#L62-L68)

## 性能考量
- 何时使用 DynamicVisual：当动画复杂、CPU 密集或需要每帧大量逻辑计算时，优先使用 DynamicVisual；若实例变化少且动画可由着色器参数驱动，则使用基础 Visual.update。
- 并发与线程：planFrame 与 planTick 不会同时执行；实现内可自由并行化任务，但对外部状态的修改需自行同步。
- 实例化优化：
  - 复用 Instancer/Instance，避免每帧 new/delete。
  - 仅对发生变化的实例调用 setChanged，减少上传带宽。
  - 使用视锥与距离限制器（limiter）裁剪与节流更新。
- 渲染阶段：Engine.render 在渲染线程执行，确保绘制稳定；间接绘制与剔除在后台优化批处理。

章节来源
- [Visual.java:11-19](file://common/src/api/java/dev/engine_room/flywheel/api/visual/Visual.java#L11-L19)
- [DynamicVisual.java:17-28](file://common/src/api/java/dev/engine_room/flywheel/api/visual/DynamicVisual.java#L17-L28)
- [Plan.java:3-13](file://common/src/api/java/dev/engine_room/flywheel/api/task/Plan.java#L3-L13)
- [Instancer.java:25-30](file://common/src/api/java/dev/engine_room/flywheel/api/instance/Instancer.java#L25-L30)
- [Instance.java:8-18](file://common/src/api/java/dev/engine_room/flywheel/api/instance/Instance.java#L8-L18)
- [Engine.java:62-68](file://common/src/api/java/dev/engine_room/flywheel/api/backend/Engine.java#L62-L68)

## 故障排查指南
- 常见问题
  - 忘记调用 onCompletion：导致计划链无法推进，需确保 execute 的完成回调被调用。
  - 跨对象状态不同步：planFrame 可并行执行，外部共享变量需加锁或使用无共享设计。
  - 过度更新：未使用 setChanged 或未利用 limiter，造成不必要的上传与计算。
  - 线程错误：在渲染线程外访问渲染资源，应仅在 Engine.render 阶段进行绘制相关操作。
- 定位建议
  - 使用 SimpleDynamicVisual 的 beginFrame 作为断点入口。
  - 检查 Instance 的生命周期与 setChanged 调用点。
  - 观察 limiter.shouldUpdate 的行为，确认距离阈值是否合理。

章节来源
- [Plan.java:3-13](file://common/src/api/java/dev/engine_room/flywheel/api/task/Plan.java#L3-L13)
- [SimpleDynamicVisual.java:20-25](file://common/src/lib/java/dev/engine_room/flywheel/lib/visual/SimpleDynamicVisual.java#L20-L25)
- [Instance.java:8-18](file://common/src/api/java/dev/engine_room/flywheel/api/instance/Instance.java#L8-L18)
- [DistanceUpdateLimiterImpl.java:5-9](file://common/src/main/java/dev/engine_room/flywheel/impl/visual/DistanceUpdateLimiterImpl.java#L5-L9)
- [NonLimiter.java:3-11](file://common/src/main/java/dev/engine_room/flywheel/impl/visual/NonLimiter.java#L3-L11)

## 结论
DynamicVisual 为复杂、CPU 密集型的动态可视化提供了清晰的回调与计划模型，结合 GPU 实例化系统与上下文信息，可实现高性能的粒子、流体与实时数据可视化。正确理解调用时机、并发约束与实例化优化策略，是获得稳定帧率与低 CPU 占用的关键。

[本节为总结性内容，不直接分析具体文件]

## 附录
- 最佳实践清单
  - 优先复用 Instancer/Instance，避免频繁分配。
  - 仅标记 setChanged 的实例，减少上传。
  - 使用 limiter 与 frustum 裁剪远端与不可见对象。
  - 将复杂计算拆分为多个 Plan，并用 then/and 组合。
  - 在 beginFrame 中集中更新，保持渲染阶段只读。
- 参考实现
  - SimpleDynamicVisual：最小化样板代码。
  - ComponentEntityVisual：组合多个组件的 beginFrame。
  - LightStorage.DebugVisual：调试可视化与批量实例设置。

章节来源
- [SimpleDynamicVisual.java:9-25](file://common/src/lib/java/dev/engine_room/flywheel/lib/visual/SimpleDynamicVisual.java#L9-L25)
- [ComponentEntityVisual.java:10-26](file://common/src/lib/java/dev/engine_room/flywheel/lib/visual/ComponentEntityVisual.java#L10-L26)
- [LightStorage.DebugVisual.java:258-392](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/LightStorage.java#L258-L392)