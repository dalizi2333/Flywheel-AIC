# Visual 接口基础

<cite>
**本文引用的文件**
- [Visual.java](file://common/src/api/java/dev/engine_room/flywheel/api/visual/Visual.java)
- [DynamicVisual.java](file://common/src/api/java/dev/engine_room/flywheel/api/visual/DynamicVisual.java)
- [TickableVisual.java](file://common/src/api/java/dev/engine_room/flywheel/api/visual/TickableVisual.java)
- [LightUpdatedVisual.java](file://common/src/api/java/dev/engine_room/flywheel/api/visual/LightUpdatedVisual.java)
- [SectionTrackedVisual.java](file://common/src/api/java/dev/engine_room/flywheel/api/visual/SectionTrackedVisual.java)
- [ShaderLightVisual.java](file://common/src/api/java/dev/engine_room/flywheel/api/visual/ShaderLightVisual.java)
- [BlockEntityVisual.java](file://common/src/api/java/dev/engine_room/flywheel/api/visual/BlockEntityVisual.java)
- [EntityVisual.java](file://common/src/api/java/dev/engine_room/flywheel/api/visual/EntityVisual.java)
- [EffectVisual.java](file://common/src/api/java/dev/engine_room/flywheel/api/visual/EffectVisual.java)
- [DistanceUpdateLimiter.java](file://common/src/api/java/dev/engine_room/flywheel/api/visual/DistanceUpdateLimiter.java)
- [Instance.java](file://common/src/api/java/dev/engine_room/flywheel/api/instance/Instance.java)
- [DynamicVisualContextImpl.java](file://common/src/main/java/dev/engine_room/flywheel/impl/visual/DynamicVisualContextImpl.java)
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
本文件围绕 Flywheel 的 Visual 接口及其扩展体系，系统阐述其作为所有可视化对象的基础抽象。重点包括：
- update() 与 delete() 的设计原理、调用时机与使用场景
- partialTick 参数的作用与精度控制
- 资源管理与清理的最佳实践（内存泄漏防护）
- 与实例系统的集成方式（Instance/Instancer）
- 如何基于现有接口构建基础的自定义可视化对象

## 项目结构
Flywheel 将可视化相关的 API 集中在 api/visual 包中，并通过不同的子接口表达不同更新策略与生命周期语义：
- 基础接口：Visual
- 帧级动态更新：DynamicVisual
- 每刻更新：TickableVisual
- 光照相关：LightUpdatedVisual、SectionTrackedVisual、ShaderLightVisual
- 领域绑定：BlockEntityVisual、EntityVisual、EffectVisual
- 距离限流：DistanceUpdateLimiter
- 实例系统：Instance（用于创建/标记/删除实例）

```mermaid
graph TB
subgraph "可视化接口族"
V["Visual"]
DV["DynamicVisual"]
TV["TickableVisual"]
LU["LightUpdatedVisual"]
ST["SectionTrackedVisual"]
SL["ShaderLightVisual"]
BEV["BlockEntityVisual"]
EV["EntityVisual"]
EFV["EffectVisual"]
DUL["DistanceUpdateLimiter"]
end
subgraph "实例系统"
I["Instance"]
end
V --> DV
V --> TV
V --> LU
LU --> ST
ST --> SL
V --> BEV
V --> EV
V --> EFV
DV --> DUL
DV --> I
TV --> I
```

图表来源
- [Visual.java:1-26](file://common/src/api/java/dev/engine_room/flywheel/api/visual/Visual.java#L1-L26)
- [DynamicVisual.java:1-44](file://common/src/api/java/dev/engine_room/flywheel/api/visual/DynamicVisual.java#L1-L44)
- [TickableVisual.java:1-34](file://common/src/api/java/dev/engine_room/flywheel/api/visual/TickableVisual.java#L1-L34)
- [LightUpdatedVisual.java:1-23](file://common/src/api/java/dev/engine_room/flywheel/api/visual/LightUpdatedVisual.java#L1-L23)
- [SectionTrackedVisual.java:1-27](file://common/src/api/java/dev/engine_room/flywheel/api/visual/SectionTrackedVisual.java#L1-L27)
- [ShaderLightVisual.java:1-15](file://common/src/api/java/dev/engine_room/flywheel/api/visual/ShaderLightVisual.java#L1-L15)
- [BlockEntityVisual.java:1-32](file://common/src/api/java/dev/engine_room/flywheel/api/visual/BlockEntityVisual.java#L1-L32)
- [EntityVisual.java:1-7](file://common/src/api/java/dev/engine_room/flywheel/api/visual/EntityVisual.java#L1-L7)
- [EffectVisual.java:1-5](file://common/src/api/java/dev/engine_room/flywheel/api/visual/EffectVisual.java#L1-L5)
- [DistanceUpdateLimiter.java:1-18](file://common/src/api/java/dev/engine/job_room/flywheel/api/visual/DistanceUpdateLimiter.java#L1-L18)
- [Instance.java:1-20](file://common/src/api/java/dev/engine_room/flywheel/api/instance/Instance.java#L1-L20)

章节来源
- [Visual.java:1-26](file://common/src/api/java/dev/engine_room/flywheel/api/visual/Visual.java#L1-L26)
- [DynamicVisual.java:1-44](file://common/src/api/java/dev/engine_room/flywheel/api/visual/DynamicVisual.java#L1-L44)
- [TickableVisual.java:1-34](file://common/src/api/java/dev/engine_room/flywheel/api/visual/TickableVisual.java#L1-L34)

## 核心组件
- Visual：所有可视化的根接口，定义 update(partialTick) 与 delete()。update 适合“实例不频繁变化且动画由 GPU 驱动”的场景；delete 负责释放资源。
- DynamicVisual：在每帧开始时提供 planFrame() 回调，适合复杂或 CPU 驱动的动画；上下文包含相机、视锥体、partialTick 和距离限流器。
- TickableVisual：在每刻结束时提供 planTick() 回调，适合需要按 tick 推进的状态机或逻辑。
- LightUpdatedVisual/SectionTrackedVisual/ShaderLightVisual：面向光照数据请求与分块跟踪，支持在 GPU 端查询光照。
- BlockEntityVisual/EntityVisual/EffectVisual：与具体实体类型绑定的视觉标记接口。
- DistanceUpdateLimiter：根据与相机距离限制更新频率，提升性能。
- Instance：实例句柄，支持 setChanged()/setVisible()/delete() 等生命周期操作。

章节来源
- [Visual.java:1-26](file://common/src/api/java/dev/engine_room/flywheel/api/visual/Visual.java#L1-L26)
- [DynamicVisual.java:1-44](file://common/src/api/java/dev/engine_room/flywheel/api/visual/DynamicVisual.java#L1-L44)
- [TickableVisual.java:1-34](file://common/src/api/java/dev/engine_room/flywheel/api/visual/TickableVisual.java#L1-L34)
- [LightUpdatedVisual.java:1-23](file://common/src/api/java/dev/engine_room/flywheel/api/visual/LightUpdatedVisual.java#L1-L23)
- [SectionTrackedVisual.java:1-27](file://common/src/api/java/dev/engine_room/flywheel/api/visual/SectionTrackedVisual.java#L1-L27)
- [ShaderLightVisual.java:1-15](file://common/src/api/java/dev/engine_room/flywheel/api/visual/ShaderLightVisual.java#L1-L15)
- [BlockEntityVisual.java:1-32](file://common/src/api/java/dev/engine_room/flywheel/api/visual/BlockEntityVisual.java#L1-L32)
- [EntityVisual.java:1-7](file://common/src/api/java/dev/engine_room/flywheel/api/visual/EntityVisual.java#L1-L7)
- [EffectVisual.java:1-5](file://common/src/api/java/dev/engine_room/flywheel/api/visual/EffectVisual.java#L1-L5)
- [DistanceUpdateLimiter.java:1-18](file://common/src/api/java/dev/engine_room/flywheel/api/visual/DistanceUpdateLimiter.java#L1-L18)
- [Instance.java:1-20](file://common/src/api/java/dev/engine_room/flywheel/api/instance/Instance.java#L1-L20)

## 架构总览
下图展示了 Visual 接口族与实例系统、上下文实现的交互关系。DynamicVisual 的 Context 由引擎提供，包含 partialTick 等关键信息；Instance 用于管理渲染实例的生命周期。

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
class BlockEntityVisual
class EntityVisual
class EffectVisual
class DistanceUpdateLimiter {
+shouldUpdate(distanceSquared) boolean
}
class Instance {
+type()
+handle()
+setChanged() void
+delete() void
+setVisible(visible) void
}
class DynamicVisualContextImpl {
+camera()
+frustum()
+partialTick() float
+limiter() DistanceUpdateLimiter
}
Visual <|-- DynamicVisual
Visual <|-- TickableVisual
Visual <|-- LightUpdatedVisual
LightUpdatedVisual <|-- SectionTrackedVisual
SectionTrackedVisual <|-- ShaderLightVisual
Visual <|-- BlockEntityVisual
Visual <|-- EntityVisual
Visual <|-- EffectVisual
DynamicVisual --> DistanceUpdateLimiter : "使用"
DynamicVisual --> Instance : "创建/更新"
DynamicVisual --> DynamicVisualContextImpl : "上下文"
```

图表来源
- [Visual.java:1-26](file://common/src/api/java/dev/engine_room/flywheel/api/visual/Visual.java#L1-L26)
- [DynamicVisual.java:1-44](file://common/src/api/java/dev/engine_room/flywheel/api/visual/DynamicVisual.java#L1-L44)
- [TickableVisual.java:1-34](file://common/src/api/java/dev/engine_room/flywheel/api/visual/TickableVisual.java#L1-L34)
- [LightUpdatedVisual.java:1-23](file://common/src/api/java/dev/engine_room/flywheel/api/visual/LightUpdatedVisual.java#L1-L23)
- [SectionTrackedVisual.java:1-27](file://common/src/api/java/dev/engine_room/flywheel/api/visual/SectionTrackedVisual.java#L1-L27)
- [ShaderLightVisual.java:1-15](file://common/src/api/java/dev/engine_room/flywheel/api/visual/ShaderLightVisual.java#L1-L15)
- [BlockEntityVisual.java:1-32](file://common/src/api/java/dev/engine_room/flywheel/api/visual/BlockEntityVisual.java#L1-L32)
- [EntityVisual.java:1-7](file://common/src/api/java/dev/engine_room/flywheel/api/visual/EntityVisual.java#L1-L7)
- [EffectVisual.java:1-5](file://common/src/api/java/dev/engine_room/flywheel/api/visual/EffectVisual.java#L1-L5)
- [DistanceUpdateLimiter.java:1-18](file://common/src/api/java/dev/engine_room/flywheel/api/visual/DistanceUpdateLimiter.java#L1-L18)
- [Instance.java:1-20](file://common/src/api/java/dev/engine_room/flywheel/api/instance/Instance.java#L1-L20)
- [DynamicVisualContextImpl.java:1-12](file://common/src/main/java/dev/engine_room/flywheel/impl/visual/DynamicVisualContextImpl.java#L1-L12)

## 详细组件分析

### Visual 接口设计
- update(float partialTick)
  - 用途：在渲染管线合适时机更新实例状态。适合“实例变化不频繁、动画由着色器参数驱动”的场景。
  - partialTick：当前帧内的小数时间增量，用于平滑插值与连续动画。
- delete()
  - 用途：释放该可视化对象持有的所有资源（如缓冲区、纹理、实例句柄等），避免内存泄漏。

章节来源
- [Visual.java:1-26](file://common/src/api/java/dev/engine_room/flywheel/api/visual/Visual.java#L1-L26)

### DynamicVisual：帧级动态更新
- planFrame()：返回一个计划任务，在每帧开始时执行。适合复杂 CPU 动画、逐帧计算顶点/矩阵等。
- Context：包含 camera、frustum、partialTick、limiter（距离限流）。
- 并发说明：planFrame 与 TickableVisual.planTick 不会同时执行；但实现可并行化自身任务，需自行保证外部可变状态的同步。

章节来源
- [DynamicVisual.java:1-44](file://common/src/api/java/dev/engine_room/flywheel/api/visual/DynamicVisual.java#L1-L44)
- [DynamicVisualContextImpl.java:1-12](file://common/src/main/java/dev/engine_room/flywheel/impl/visual/DynamicVisualContextImpl.java#L1-L12)

### TickableVisual：每刻更新
- planTick()：返回一个计划任务，在每刻结束时执行。适合状态机推进、逻辑更新等。
- 并发说明：与 DynamicVisual.planFrame 互斥；内部可并行化，外部可变状态需自行同步。

章节来源
- [TickableVisual.java:1-34](file://common/src/api/java/dev/engine_room/flywheel/api/visual/TickableVisual.java#L1-L34)

### 光照与分块跟踪
- LightUpdatedVisual.updateLight(partialTick)：当所在分块收到光照更新时调用，可在安全时机查询/更新光照数据。
- SectionTrackedVisual.setSectionCollector(SectionCollector)：在构造时设置一次，用于声明要跟踪的分块集合。
- ShaderLightVisual：标记接口，允许后端将指定分块的光照数据提供给着色器查询。

章节来源
- [LightUpdatedVisual.java:1-23](file://common/src/api/java/dev/engine_room/flywheel/api/visual/LightUpdatedVisual.java#L1-L23)
- [SectionTrackedVisual.java:1-27](file://common/src/api/java/dev/engine_room/flywheel/api/visual/SectionTrackedVisual.java#L1-L27)
- [ShaderLightVisual.java:1-15](file://common/src/api/java/dev/engine_room/flywheel/api/visual/ShaderLightVisual.java#L1-L15)

### 领域绑定接口
- BlockEntityVisual：与方块实体关联，生命周期不超过对应方块实体存在期；若方块状态改变但未移除方块实体，视觉会被删除并重建。
- EntityVisual：与实体关联。
- EffectVisual：与效果关联。

章节来源
- [BlockEntityVisual.java:1-32](file://common/src/api/java/dev/engine_room/flywheel/api/visual/BlockEntityVisual.java#L1-L32)
- [EntityVisual.java:1-7](file://common/src/api/java/dev/engine_room/flywheel/api/visual/EntityVisual.java#L1-L7)
- [EffectVisual.java:1-5](file://common/src/api/java/dev/engine_room/flywheel/api/visual/EffectVisual.java#L1-L5)

### 距离更新限流
- DistanceUpdateLimiter.shouldUpdate(distanceSquared)：根据到相机的距离平方决定是否应更新，减少远端对象的更新开销。

章节来源
- [DistanceUpdateLimiter.java:1-18](file://common/src/api/java/dev/engine_room/flywheel/api/visual/DistanceUpdateLimiter.java#L1-L18)

### 实例系统集成
- Instance：提供 setChanged()/setVisible()/delete() 等方法，用于标记变更、可见性与销毁。
- 在 Visual 的实现中，通常通过 Instancer 创建/获取 Instance，并在 update/planFrame/planTick 中按需修改属性后标记 setChanged()。

章节来源
- [Instance.java:1-20](file://common/src/api/java/dev/engine_room/flywheel/api/instance/Instance.java#L1-L20)

## 依赖关系分析
- Visual 是所有可视化的根，其他接口均直接或间接继承自它。
- DynamicVisual 与 TickableVisual 分别提供帧级与刻级更新钩子，二者互斥执行。
- LightUpdatedVisual 依赖 SectionTrackedVisual 进行分块跟踪；ShaderLightVisual 进一步启用 GPU 端光照查询。
- DynamicVisual.Context 由引擎实现类提供，封装 partialTick、相机、视锥体与距离限流器。
- Instance 是渲染数据载体，Visual 实现通过它完成实例的创建、更新与销毁。

```mermaid
graph LR
V["Visual"] --> DV["DynamicVisual"]
V --> TV["TickableVisual"]
V --> LU["LightUpdatedVisual"]
LU --> ST["SectionTrackedVisual"]
ST --> SL["ShaderLightVisual"]
DV --> Ctx["DynamicVisualContextImpl"]
DV --> I["Instance"]
TV --> I
```

图表来源
- [Visual.java:1-26](file://common/src/api/java/dev/engine_room/flywheel/api/visual/Visual.java#L1-L26)
- [DynamicVisual.java:1-44](file://common/src/api/java/dev/engine_room/flywheel/api/visual/DynamicVisual.java#L1-L44)
- [TickableVisual.java:1-34](file://common/src/api/java/dev/engine_room/flywheel/api/visual/TickableVisual.java#L1-L34)
- [LightUpdatedVisual.java:1-23](file://common/src/api/java/dev/engine_room/flywheel/api/visual/LightUpdatedVisual.java#L1-L23)
- [SectionTrackedVisual.java:1-27](file://common/src/api/java/dev/engine_room/flywheel/api/visual/SectionTrackedVisual.java#L1-L27)
- [ShaderLightVisual.java:1-15](file://common/src/api/java/dev/engine_room/flywheel/api/visual/ShaderLightVisual.java#L1-L15)
- [DynamicVisualContextImpl.java:1-12](file://common/src/main/java/dev/engine_room/flywheel/impl/visual/DynamicVisualContextImpl.java#L1-L12)
- [Instance.java:1-20](file://common/src/api/java/dev/engine_room/flywheel/api/instance/Instance.java#L1-L20)

## 性能考量
- 优先使用 update(partialTick) 进行 GPU 驱动的轻量动画；复杂 CPU 动画使用 DynamicVisual.planFrame。
- 使用 DistanceUpdateLimiter 对远距离对象降频更新，降低 CPU/GPU 压力。
- 合理拆分 planFrame 与 planTick，避免在同一帧内进行大量分配与锁竞争。
- 及时调用 delete() 释放资源，避免内存泄漏；对 Instance 使用 setChanged() 仅在必要时触发上传。

[本节为通用指导，不直接分析具体文件]

## 故障排查指南
- 资源未释放导致内存增长
  - 检查是否在所有路径上调用 delete()，尤其是异常分支与对象销毁流程。
- 动画卡顿或不连贯
  - 确认 partialTick 是否正确传入；复杂动画是否在 planFrame 中进行而非阻塞主线程。
- 光照不正确
  - 对于移动物体，确保使用 TickableVisual/DynamicVisual 主动轮询光照，并在跨分块时调用 SectionCollector.sections。
- 实例未更新
  - 确认修改 Instance 后调用了 setChanged()；避免重复无意义标记。

章节来源
- [Visual.java:1-26](file://common/src/api/java/dev/engine_room/flywheel/api/visual/Visual.java#L1-L26)
- [DynamicVisual.java:1-44](file://common/src/api/java/dev/engine_room/flywheel/api/visual/DynamicVisual.java#L1-L44)
- [TickableVisual.java:1-34](file://common/src/api/java/dev/engine_room/flywheel/api/visual/TickableVisual.java#L1-L34)
- [LightUpdatedVisual.java:1-23](file://common/src/api/java/dev/engine_room/flywheel/api/visual/LightUpdatedVisual.java#L1-L23)
- [Instance.java:1-20](file://common/src/api/java/dev/engine_room/flywheel/api/instance/Instance.java#L1-L20)

## 结论
Visual 接口族为 Flywheel 的可视化提供了统一而灵活的抽象。通过选择合适的接口（Visual/DynamicVisual/TickableVisual/LightUpdatedVisual 等），开发者可以在不同粒度上控制更新与资源管理。配合 Instance 系统与 DistanceUpdateLimiter，可实现高性能、低延迟的渲染管线。遵循本文的资源管理最佳实践与并发注意事项，可有效避免内存泄漏与性能瓶颈。

[本节为总结性内容，不直接分析具体文件]

## 附录：实现示例与最佳实践

### 基础自定义可视化对象（思路示例）
- 选择接口
  - 简单静态/缓变对象：实现 Visual，在 update(partialTick) 中更新少量属性。
  - 复杂 CPU 动画：实现 DynamicVisual，在 planFrame() 中计算模型变换或顶点数据。
  - 每刻逻辑推进：实现 TickableVisual，在 planTick() 中推进状态机。
- 实例管理
  - 通过 Instancer 创建 Instance，在 update/planFrame/planTick 中修改属性后调用 setChanged()。
  - 不再使用时调用 Instance.delete() 或 Visual.delete() 释放资源。
- 光照与分块
  - 若需要 GPU 端光照，实现 ShaderLightVisual 并在 setSectionCollector 中声明所需分块。
  - 若对象移动，结合 LightUpdatedVisual 与 TickableVisual/DynamicVisual 主动轮询光照。

章节来源
- [Visual.java:1-26](file://common/src/api/java/dev/engine_room/flywheel/api/visual/Visual.java#L1-L26)
- [DynamicVisual.java:1-44](file://common/src/api/java/dev/engine_room/flywheel/api/visual/DynamicVisual.java#L1-L44)
- [TickableVisual.java:1-34](file://common/src/api/java/dev/engine_room/flywheel/api/visual/TickableVisual.java#L1-L34)
- [LightUpdatedVisual.java:1-23](file://common/src/api/java/dev/engine_room/flywheel/api/visual/LightUpdatedVisual.java#L1-L23)
- [SectionTrackedVisual.java:1-27](file://common/src/api/java/dev/engine_room/flywheel/api/visual/SectionTrackedVisual.java#L1-L27)
- [ShaderLightVisual.java:1-15](file://common/src/api/java/dev/engine_room/flywheel/api/visual/ShaderLightVisual.java#L1-L15)
- [Instance.java:1-20](file://common/src/api/java/dev/engine_room/flywheel/api/instance/Instance.java#L1-L20)

### partialTick 的作用与精度控制
- partialTick 表示当前帧内的进度（0.0~1.0），用于平滑插值与连续动画。
- 在 update(partialTick)、DynamicVisual.Context.partialTick()、LightUpdatedVisual.updateLight(partialTick) 中均应使用该值以保证帧间一致性。
- 精度建议：使用浮点累加或插值函数，避免整数步进导致的抖动。

章节来源
- [Visual.java:1-26](file://common/src/api/java/dev/engine_room/flywheel/api/visual/Visual.java#L1-L26)
- [DynamicVisual.java:1-44](file://common/src/api/java/dev/engine_room/flywheel/api/visual/DynamicVisual.java#L1-L44)
- [LightUpdatedVisual.java:1-23](file://common/src/api/java/dev/engine_room/flywheel/api/visual/LightUpdatedVisual.java#L1-L23)

### 资源管理与清理时机
- 创建阶段：在构造或首次初始化时创建 Instance、缓冲等资源。
- 更新阶段：在 update/planFrame/planTick 中仅做必要的数据准备与 setChanged()。
- 销毁阶段：在 delete() 中释放所有资源，确保无悬挂引用；对 Instance 调用 delete() 以通知后端回收。
- 常见陷阱：忘记在异常路径释放资源；重复创建实例；未在 delete() 中清理全部资源。

章节来源
- [Visual.java:1-26](file://common/src/api/java/dev/engine_room/flywheel/api/visual/Visual.java#L1-L26)
- [Instance.java:1-20](file://common/src/api/java/dev/engine_room/flywheel/api/instance/Instance.java#L1-L20)

### 与实例系统的集成流程图
```mermaid
sequenceDiagram
participant Engine as "引擎"
participant Visual as "Visual实现"
participant Instancer as "Instancer"
participant Instance as "Instance"
Engine->>Visual : "update(partialTick)"
Visual->>Instancer : "获取/创建 Instance"
Instancer-->>Visual : "返回 Instance"
Visual->>Instance : "设置属性(位置/旋转/颜色...)"
Visual->>Instance : "setChanged()"
Note over Visual,Instance : "仅在属性变化时标记"
Engine->>Visual : "delete()"
Visual->>Instance : "delete()"
Note over Visual,Instance : "释放所有资源，避免泄漏"
```

图表来源
- [Visual.java:1-26](file://common/src/api/java/dev/engine_room/flywheel/api/visual/Visual.java#L1-L26)
- [Instance.java:1-20](file://common/src/api/java/dev/engine_room/flywheel/api/instance/Instance.java#L1-L20)

### 距离限流决策流程
```mermaid
flowchart TD
Start(["开始"]) --> GetDist["计算到相机距离平方"]
GetDist --> Check{"shouldUpdate(距离平方)?"}
Check --> |否| Skip["跳过更新"]
Check --> |是| Update["执行更新逻辑"]
Update --> End(["结束"])
Skip --> End
```

图表来源
- [DistanceUpdateLimiter.java:1-18](file://common/src/api/java/dev/engine_room/flywheel/api/visual/DistanceUpdateLimiter.java#L1-L18)