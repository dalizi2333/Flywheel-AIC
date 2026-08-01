# Visual接口体系

<cite>
**本文引用的文件**
- [Visual.java](file://common/src/api/java/dev/engine_room/flywheel/api/visual/Visual.java)
- [DynamicVisual.java](file://common/src/api/java/dev/engine_room/flywheel/api/visual/DynamicVisual.java)
- [TickableVisual.java](file://common/src/api/java/dev/engine_room/flywheel/api/visual/TickableVisual.java)
- [LightUpdatedVisual.java](file://common/src/api/java/dev/engine_room/flywheel/api/visual/LightUpdatedVisual.java)
- [ShaderLightVisual.java](file://common/src/api/java/dev/engine_room/flywheel/api/visual/ShaderLightVisual.java)
- [SectionTrackedVisual.java](file://common/src/api/java/dev/engine_room/flywheel/api/visual/SectionTrackedVisual.java)
- [DistanceUpdateLimiter.java](file://common/src/api/java/dev/engine_room/flywheel/api/visual/DistanceUpdateLimiter.java)
- [EffectVisual.java](file://common/src/api/java/dev/engine_room/flywheel/api/visual/EffectVisual.java)
- [EntityVisual.java](file://common/src/api/java/dev/engine_room/flywheel/api/visual/EntityVisual.java)
- [BlockEntityVisual.java](file://common/src/api/java/dev/engine_room/flywheel/api/visual/BlockEntityVisual.java)
- [DynamicVisualContextImpl.java](file://common/src/main/java/dev/engine_room/flywheel/impl/visual/DynamicVisualContextImpl.java)
- [TickableVisualContextImpl.java](file://common/src/main/java/dev/engine_room/flywheel/impl/visual/TickableVisualContextImpl.java)
- [AbstractVisual.java](file://common/src/lib/java/dev/engine_room/flywheel/lib/visual/AbstractVisual.java)
- [SimpleDynamicVisual.java](file://common/src/lib/java/dev/engine_room/flywheel/lib/visual/SimpleDynamicVisual.java)
- [SimpleTickableVisual.java](file://common/src/lib/java/dev/engine_room/flywheel/lib/visual/SimpleTickableVisual.java)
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
本文件系统化阐述 Flywheel 可视化系统的 Visual 接口体系，聚焦以下目标：
- 解释基础接口 Visual 的 update() 与 delete() 的职责、调用时机与生命周期。
- 详解 DynamicVisual、TickableVisual、LightUpdatedVisual、ShaderLightVisual 等扩展接口的用途、适用场景与实现要求。
- 梳理接口间的继承与组合关系，说明如何通过组合实现复杂可视化需求。
- 提供实现示例的路径指引（以源码路径代替代码片段），并给出生命周期管理与资源清理的最佳实践。

## 项目结构
Flywheel 将 Visual 相关能力集中在 API 层，并通过 lib 层的抽象基类与简化接口降低实现成本，同时由 impl 层提供上下文实现。

```mermaid
graph TB
subgraph "API层"
V["Visual"]
DV["DynamicVisual"]
TV["TickableVisual"]
LU["LightUpdatedVisual"]
SL["ShaderLightVisual"]
ST["SectionTrackedVisual"]
DUL["DistanceUpdateLimiter"]
EV["EffectVisual<T>"]
ETV["EntityVisual<T>"]
BEV["BlockEntityVisual<T>"]
end
subgraph "Lib层"
AV["AbstractVisual"]
SDV["SimpleDynamicVisual"]
STV["SimpleTickableVisual"]
end
subgraph "Impl层"
DVC["DynamicVisualContextImpl"]
TVC["TickableVisualContextImpl"]
end
V --> DV
V --> TV
V --> ST
ST --> LU
ST --> SL
DV --> DUL
SDV --> DV
STV --> TV
AV --> V
DVC --> DV
TVC --> TV
```

图表来源
- [Visual.java:1-26](file://common/src/api/java/dev/engine_room/flywheel/api/visual/Visual.java#L1-L26)
- [DynamicVisual.java:1-44](file://common/src/api/java/dev/engine_room/flywheel/api/visual/DynamicVisual.java#L1-L44)
- [TickableVisual.java:1-34](file://common/src/api/java/dev/engine_room/flywheel/api/visual/TickableVisual.java#L1-L34)
- [LightUpdatedVisual.java:1-23](file://common/src/api/java/dev/engine_room/flywheel/api/visual/LightUpdatedVisual.java#L1-L23)
- [ShaderLightVisual.java:1-15](file://common/src/api/java/dev/engine_room/flywheel/api/visual/ShaderLightVisual.java#L1-L15)
- [SectionTrackedVisual.java:1-27](file://common/src/api/java/dev/engine_room/flywheel/api/visual/SectionTrackedVisual.java#L1-L27)
- [DistanceUpdateLimiter.java:1-18](file://common/src/api/java/dev/engine_room/flywheel/api/visual/DistanceUpdateLimiter.java#L1-L18)
- [EffectVisual.java:1-5](file://common/src/api/java/dev/engine_room/flywheel/api/visual/EffectVisual.java#L1-L5)
- [EntityVisual.java:1-7](file://common/src/api/java/dev/engine_room/flywheel/api/visual/EntityVisual.java#L1-L7)
- [BlockEntityVisual.java:1-32](file://common/src/api/java/dev/engine_room/flywheel/api/visual/BlockEntityVisual.java#L1-L32)
- [AbstractVisual.java:1-49](file://common/src/lib/java/dev/engine_room/flywheel/lib/visual/AbstractVisual.java#L1-L49)
- [SimpleDynamicVisual.java:1-27](file://common/src/lib/java/dev/engine_room/flywheel/lib/visual/SimpleDynamicVisual.java#L1-L27)
- [SimpleTickableVisual.java:1-28](file://common/src/lib/java/dev/engine_room/flywheel/lib/visual/SimpleTickableVisual.java#L1-L28)
- [DynamicVisualContextImpl.java:1-12](file://common/src/main/java/dev/engine_room/flywheel/impl/visual/DynamicVisualContextImpl.java#L1-L12)
- [TickableVisualContextImpl.java:1-8](file://common/src/main/java/dev/engine_room/flywheel/implement/visual/TickableVisualContextImpl.java#L1-L8)

章节来源
- [Visual.java:1-26](file://common/src/api/java/dev/engine_room/flywheel/api/visual/Visual.java#L1-L26)
- [SectionTrackedVisual.java:1-27](file://common/src/api/java/dev/engine_room/flywheel/api/visual/SectionTrackedVisual.java#L1-L27)
- [AbstractVisual.java:1-49](file://common/src/lib/java/dev/engine_room/flywheel/lib/visual/AbstractVisual.java#L1-L49)

## 核心组件
- Visual：所有可视化的根接口，定义每帧更新入口 update(partialTick) 与资源释放入口 delete()。
- DynamicVisual：为每帧提供 planFrame() 回调，适合 GPU 参数化动画之外的复杂 CPU 驱动动画或实例管理。
- TickableVisual：为每 tick 提供 planTick() 回调，适合逻辑更新、状态机推进等。
- SectionTrackedVisual：声明式区域追踪能力，允许在构造时设置 SectionCollector，用于按区块收集与跟踪。
- LightUpdatedVisual：监听区块光照变化，在构造后及区块光照更新时触发 updateLight(partialTick)。
- ShaderLightVisual：标记型接口，请求后端将指定区块的光照数据上传至 GPU，供着色器查询。
- DistanceUpdateLimiter：基于距离的更新限流器，配合 DynamicVisual.Context 使用，减少远端对象的更新频率。
- EffectVisual、EntityVisual、BlockEntityVisual：面向特定实体类型的视觉绑定接口，便于与引擎对象生命周期关联。

章节来源
- [Visual.java:1-26](file://common/src/api/java/dev/engine_room/flywheel/api/visual/Visual.java#L1-L26)
- [DynamicVisual.java:1-44](file://common/src/api/java/dev/engine_room/flywheel/api/visual/DynamicVisual.java#L1-L44)
- [TickableVisual.java:1-34](file://common/src/api/java/dev/engine_room/flywheel/api/visual/TickableVisual.java#L1-L34)
- [SectionTrackedVisual.java:1-27](file://common/src/api/java/dev/engine_room/flywheel/api/visual/SectionTrackedVisual.java#L1-L27)
- [LightUpdatedVisual.java:1-23](file://common/src/api/java/dev/engine_room/flywheel/api/visual/LightUpdatedVisual.java#L1-L23)
- [ShaderLightVisual.java:1-15](file://common/src/api/java/dev/engine_room/flywheel/api/visual/ShaderLightVisual.java#L1-L15)
- [DistanceUpdateLimiter.java:1-18](file://common/src/api/java/dev/engine_room/flywheel/api/visual/DistanceUpdateLimiter.java#L1-L18)
- [EffectVisual.java:1-5](file://common/src/api/java/dev/engine_room/flywheel/api/visual/EffectVisual.java#L1-L5)
- [EntityVisual.java:1-7](file://common/src/api/java/dev/engine_room/flywheel/api/visual/EntityVisual.java#L1-L7)
- [BlockEntityVisual.java:1-32](file://common/src/api/java/dev/engine_room/flywheel/api/visual/BlockEntityVisual.java#L1-L32)

## 架构总览
下图展示 Visual 接口族的核心关系与扩展点，以及 Lib 层提供的简化实现与 Impl 层上下文实现。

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
class DistanceUpdateLimiter {
+shouldUpdate(distanceSquared) boolean
}
class EffectVisual_T_
class EntityVisual_T_
class BlockEntityVisual_T_
class AbstractVisual {
-visualizationContext
-level
-deleted
+update(partialTick) void
+delete() void
#_delete() void
}
class SimpleDynamicVisual {
+beginFrame(ctx) void
}
class SimpleTickableVisual {
+tick(context) void
}
class DynamicVisualContextImpl {
+camera()
+frustum()
+partialTick()
+limiter()
}
class TickableVisualContextImpl
Visual <|-- DynamicVisual
Visual <|-- TickableVisual
Visual <|-- SectionTrackedVisual
SectionTrackedVisual <|-- LightUpdatedVisual
SectionTrackedVisual <|-- ShaderLightVisual
Visual <|-- EffectVisual_T_
Visual <|-- EntityVisual_T_
Visual <|-- BlockEntityVisual_T_
DynamicVisual ..|> DistanceUpdateLimiter : "通过 Context 使用"
AbstractVisual ..|> Visual
SimpleDynamicVisual ..|> DynamicVisual
SimpleTickableVisual ..|> TickableVisual
DynamicVisualContextImpl ..|> DynamicVisual.Context
TickableVisualContextImpl ..|> TickableVisual.Context
```

图表来源
- [Visual.java:1-26](file://common/src/api/java/dev/engine_room/flywheel/api/visual/Visual.java#L1-L26)
- [DynamicVisual.java:1-44](file://common/src/api/java/dev/engine_room/flywheel/api/visual/DynamicVisual.java#L1-L44)
- [TickableVisual.java:1-34](file://common/src/api/java/dev/engine_room/flywheel/api/visual/TickableVisual.java#L1-L34)
- [SectionTrackedVisual.java:1-27](file://common/src/api/java/dev/engine_room/flywheel/api/visual/SectionTrackedVisual.java#L1-L27)
- [LightUpdatedVisual.java:1-23](file://common/src/api/java/dev/engine_room/flywheel/api/visual/LightUpdatedVisual.java#L1-L23)
- [ShaderLightVisual.java:1-15](file://common/src/api/java/dev/engine_room/flywheel/api/visual/ShaderLightVisual.java#L1-L15)
- [DistanceUpdateLimiter.java:1-18](file://common/src/api/java/dev/engine_room/flywheel/api/visual/DistanceUpdateLimiter.java#L1-L18)
- [EffectVisual.java:1-5](file://common/src/api/java/dev/engine_room/flywheel/api/visual/EffectVisual.java#L1-L5)
- [EntityVisual.java:1-7](file://common/src/api/java/dev/engine_room/flywheel/api/visual/EntityVisual.java#L1-L7)
- [BlockEntityVisual.java:1-32](file://common/src/api/java/dev/engine_room/flywheel/api/visual/BlockEntityVisual.java#L1-L32)
- [AbstractVisual.java:1-49](file://common/src/lib/java/dev/engine_room/flywheel/lib/visual/AbstractVisual.java#L1-L49)
- [SimpleDynamicVisual.java:1-27](file://common/src/lib/java/dev/engine_room/flywheel/lib/visual/SimpleDynamicVisual.java#L1-L27)
- [SimpleTickableVisual.java:1-28](file://common/src/api/java/dev/engine_room/flywheel/lib/visual/SimpleTickableVisual.java#L1-L28)
- [DynamicVisualContextImpl.java:1-12](file://common/src/main/java/dev/engine_room/flywheel/impl/visual/DynamicVisualContextImpl.java#L1-L12)
- [TickableVisualContextImpl.java:1-8](file://common/src/main/java/dev/engine_room/flywheel/impl/visual/TickableVisualContextImpl.java#L1-L8)

## 详细组件分析

### 基础接口 Visual：update() 与 delete()
- update(float partialTick)
  - 作用：每帧被调用的轻量更新钩子，适用于“实例不常变化且动画主要靠 GPU 参数化”的场景。
  - 调用时机：渲染管线每帧对已注册的 Visual 执行一次。
  - 复杂度建议：保持 O(1) 或极低开销，避免重计算与锁竞争。
- delete()
  - 作用：释放该 Visual 持有的所有资源（如缓冲区、纹理、句柄）。
  - 调用时机：当 Visual 不再需要时（例如关联实体销毁、区块卸载）由框架调用。
  - 最佳实践：幂等实现，确保多次调用不会重复释放；子类应覆盖 _delete() 并在 delete() 中统一保护。

章节来源
- [Visual.java:1-26](file://common/src/api/java/dev/engine_room/flywheel/api/visual/Visual.java#L1-L26)
- [AbstractVisual.java:1-49](file://common/src/lib/java/dev/engine_room/flywheel/lib/visual/AbstractVisual.java#L1-L49)

### DynamicVisual：每帧计划任务
- planFrame()
  - 作用：返回一个 Plan<Context>，框架会在每帧调度执行。
  - 并发特性：实现可自由并行化；与 TickableVisual.planTick() 不会同时执行。
  - 安全操作：在此处创建/获取 Instancer/Instance 是安全的。
- Context
  - camera()/frustum()/partialTick()：相机、视锥体、插值时间。
  - limiter(): DistanceUpdateLimiter：根据距离决定是否更新，减少远端对象开销。
- 适用场景：CPU 驱动的复杂动画、动态实例集合管理、可见性裁剪后的增量更新。

章节来源
- [DynamicVisual.java:1-44](file://common/src/api/java/dev/engine_room/flywheel/api/visual/DynamicVisual.java#L1-L44)
- [DistanceUpdateLimiter.java:1-18](file://common/src/api/java/dev/engine_room/flywheel/api/visual/DistanceUpdateLimiter.java#L1-L18)
- [DynamicVisualContextImpl.java:1-12](file://common/src/main/java/dev/engine_room/flywheel/impl/visual/DynamicVisualContextImpl.java#L1-L12)

### TickableVisual：每 tick 计划任务
- planTick()
  - 作用：返回一个 Plan<Context>，框架在每个游戏 tick 结束时调度执行。
  - 并发特性：可与 DynamicVisual.planFrame() 并行化，但两者不会同时执行。
  - 安全操作：同样支持 Instancer/Instance 的创建/获取。
- Context
  - 当前为空接口，预留未来扩展。
- 适用场景：状态机推进、AI 决策、批量数据准备、非实时动画关键帧生成。

章节来源
- [TickableVisual.java:1-34](file://common/src/api/java/dev/engine_room/flywheel/api/visual/TickableVisual.java#L1-L34)
- [TickableVisualContextImpl.java:1-8](file://common/src/main/java/dev/engine_room/flywheel/impl/visual/TickableVisualContextImpl.java#L1-L8)

### SectionTrackedVisual：区块追踪
- setSectionCollector(SectionCollector)
  - 作用：在 Visual 构造时设置一次，用于声明要追踪的区块集合。
  - 行为：若在方法内立即调用 sections(...)，则立刻开始追踪对应区块。
- SectionCollector.sections(LongSet)
  - 作用：提交要追踪的区块 ID 集合。
- 适用场景：需要响应区块级事件（如光照更新、区块加载/卸载）的可视化。

章节来源
- [SectionTrackedVisual.java:1-27](file://common/src/api/java/dev/engine_room/flywheel/api/visual/SectionTrackedVisual.java#L1-L27)

### LightUpdatedVisual：光照更新监听
- updateLight(float partialTick)
  - 作用：在 Visual 构造后，以及其所在区块发生光照更新时被调用（同一批次多个区块更新仅调用一次）。
  - 并发特性：可与 DynamicVisual.planFrame() 并行执行；内部可安全读写光照数据，但对外部共享状态的修改需自行同步。
- 适用场景：材质/着色器依赖区块光照数据的可视化对象。

章节来源
- [LightUpdatedVisual.java:1-23](file://common/src/api/java/dev/engine_room/flywheel/api/visual/LightUpdatedVisual.java#L1-L23)

### ShaderLightVisual：GPU 光照数据请求
- 标记型接口，无额外方法。
- 作用：声明该 Visual 需要区块光照数据在 GPU 上可用；后端会将请求区块的光照数据上传，供着色器中的 flw_light* 函数查询。
- 注意：光照数据在所有 Visual 间共享，只要任一 Visual 请求某区块，该区块光照即可被查询。

章节来源
- [ShaderLightVisual.java:1-15](file://common/src/api/java/dev/engine_room/flywheel/api/visual/ShaderLightVisual.java#L1-L15)

### 类型绑定接口：EffectVisual、EntityVisual、BlockEntityVisual
- EffectVisual<T extends Effect>：将 Visual 与效果对象关联。
- EntityVisual<T extends Entity>：将 Visual 与实体关联。
- BlockEntityVisual<T extends BlockEntity>：将 Visual 与方块实体关联，并提供 collectCrumblingInstances(...) 以参与破坏动画。
- 这些接口主要用于注册与生命周期绑定，具体更新逻辑仍由 Visual 的其他扩展接口承担。

章节来源
- [EffectVisual.java:1-5](file://common/src/api/java/dev/engine_room/flywheel/api/visual/EffectVisual.java#L1-L5)
- [EntityVisual.java:1-7](file://common/src/api/java/dev/engine_room/flywheel/api/visual/EntityVisual.java#L1-L7)
- [BlockEntityVisual.java:1-32](file://common/src/api/java/dev/engine_room/flywheel/api/visual/BlockEntityVisual.java#L1-L32)

### Lib 层简化实现：AbstractVisual、SimpleDynamicVisual、SimpleTickableVisual
- AbstractVisual
  - 提供统一的 delete() 幂等保护与 _delete() 抽象，便于子类专注资源释放。
  - 暴露 visualizationContext、level、instancerProvider()、renderOrigin() 等便捷访问。
- SimpleDynamicVisual / SimpleTickableVisual
  - 将 beginFrame()/tick() 方法与 Plan 封装解耦，默认通过 RunnablePlan.of(...) 桥接。
  - 简化实现者只需关注业务逻辑，无需处理 Plan 细节。

章节来源
- [AbstractVisual.java:1-49](file://common/src/lib/java/dev/engine_room/flywheel/lib/visual/AbstractVisual.java#L1-L49)
- [SimpleDynamicVisual.java:1-27](file://common/src/lib/java/dev/engine_room/flywheel/lib/visual/SimpleDynamicVisual.java#L1-L27)
- [SimpleTickableVisual.java:1-28](file://common/src/lib/java/dev/engine_room/flywheel/lib/visual/SimpleTickableVisual.java#L1-L28)

## 依赖关系分析
- 耦合度
  - Visual 作为根接口，低耦合高内聚；各扩展接口职责单一，便于组合。
  - SectionTrackedVisual 引入区块追踪能力，LightUpdatedVisual/ShaderLightVisual 在此基础上分别增强光照相关能力。
- 外部依赖
  - DynamicVisual.Context 依赖 Camera/FrustumIntersection/DistanceUpdateLimiter，体现与渲染上下文的松耦合。
  - Lib 层依赖 API 层，Impl 层提供 Context 的具体实现。
- 循环依赖
  - 接口之间无循环依赖；实现类与上下文分离，避免环状引用。

```mermaid
graph LR
V["Visual"] --> DV["DynamicVisual"]
V --> TV["TickableVisual"]
V --> ST["SectionTrackedVisual"]
ST --> LU["LightUpdatedVisual"]
ST --> SL["ShaderLightVisual"]
DV --> DUL["DistanceUpdateLimiter"]
AV["AbstractVisual"] --> V
SDV["SimpleDynamicVisual"] --> DV
STV["SimpleTickableVisual"] --> TV
DVC["DynamicVisualContextImpl"] --> DV
TVC["TickableVisualContextImpl"] --> TV
```

图表来源
- [Visual.java:1-26](file://common/src/api/java/dev/engine_room/flywheel/api/visual/Visual.java#L1-L26)
- [DynamicVisual.java:1-44](file://common/src/api/java/dev/engine_room/flywheel/api/visual/DynamicVisual.java#L1-L44)
- [TickableVisual.java:1-34](file://common/src/api/java/dev/engine_room/flywheel/api/visual/TickableVisual.java#L1-L34)
- [SectionTrackedVisual.java:1-27](file://common/src/api/java/dev/engine_room/flywheel/api/visual/SectionTrackedVisual.java#L1-L27)
- [LightUpdatedVisual.java:1-23](file://common/src/api/java/dev/engine_room/flywheel/api/visual/LightUpdatedVisual.java#L1-L23)
- [ShaderLightVisual.java:1-15](file://common/src/api/java/dev/engine_room/flywheel/api/visual/ShaderLightVisual.java#L1-L15)
- [DistanceUpdateLimiter.java:1-18](file://common/src/api/java/dev/engine_room/flywheel/api/visual/DistanceUpdateLimiter.java#L1-L18)
- [AbstractVisual.java:1-49](file://common/src/lib/java/dev/engine_room/flywheel/lib/visual/AbstractVisual.java#L1-L49)
- [SimpleDynamicVisual.java:1-27](file://common/src/lib/java/dev/engine_room/flywheel/lib/visual/SimpleDynamicVisual.java#L1-L27)
- [SimpleTickableVisual.java:1-28](file://common/src/lib/java/dev/engine_room/flywheel/lib/visual/SimpleTickableVisual.java#L1-L28)
- [DynamicVisualContextImpl.java:1-12](file://common/src/main/java/dev/engine_room/flywheel/impl/visual/DynamicVisualContextImpl.java#L1-L12)
- [TickableVisualContextImpl.java:1-8](file://common/src/main/java/dev/engine_room/flywheel/impl/visual/TickableVisualContextImpl.java#L1-L8)

## 性能考量
- 更新频率控制
  - 优先使用 DistanceUpdateLimiter.shouldUpdate(distanceSquared) 进行距离阈值过滤，减少远端对象的 CPU/GPU 压力。
- 任务拆分与并行
  - DynamicVisual.planFrame() 与 TickableVisual.planTick() 可各自并行化，但二者互斥执行，避免竞态。
- 实例管理
  - 在 planFrame()/planTick() 中创建/获取 Instancer/Instance 是安全的，建议复用与池化以减少分配。
- 光照数据
  - ShaderLightVisual 会共享区块光照数据，合理选择请求范围，避免不必要的全局光照上传。
- 资源释放
  - 遵循 AbstractVisual.delete() 的幂等模式，确保多次释放安全；在 _delete() 中集中释放资源。

[本节为通用指导，不直接分析具体文件]

## 故障排查指南
- 常见问题
  - 未实现 delete() 导致资源泄漏：检查是否覆盖 _delete() 并确保 delete() 被调用。
  - 多线程写入冲突：在 planFrame()/planTick()/updateLight() 中对共享状态加锁或使用线程本地存储。
  - 区块追踪未生效：确认 setSectionCollector(...) 已在构造阶段调用，并正确提交区块集合。
  - 光照数据不可用：若使用 ShaderLightVisual，确保至少有一个 Visual 请求了相应区块。
- 定位手段
  - 打印 partialTick 与距离判断结果，验证更新限流是否生效。
  - 在 delete() 前后记录日志，确认生命周期边界。

章节来源
- [AbstractVisual.java:1-49](file://common/src/lib/java/dev/engine_room/flywheel/lib/visual/AbstractVisual.java#L1-L49)
- [DynamicVisual.java:1-44](file://common/src/api/java/dev/engine_room/flywheel/api/visual/DynamicVisual.java#L1-L44)
- [TickableVisual.java:1-34](file://common/src/api/java/dev/engine_room/flywheel/api/visual/TickableVisual.java#L1-L34)
- [LightUpdatedVisual.java:1-23](file://common/src/api/java/dev/engine_room/flywheel/api/visual/LightUpdatedVisual.java#L1-L23)
- [SectionTrackedVisual.java:1-27](file://common/src/api/java/dev/engine_room/flywheel/api/visual/SectionTrackedVisual.java#L1-L27)

## 结论
Flywheel 的 Visual 接口体系以最小核心接口为基础，通过可扩展的接口组合满足多样化可视化需求：
- 基础更新与释放：Visual.update()/delete() 提供统一生命周期。
- 帧级与 Tick 级任务：DynamicVisual/TickableVisual 提供计划任务机制，兼顾性能与灵活性。
- 区块与光照：SectionTrackedVisual/LightUpdatedVisual/ShaderLightVisual 提供声明式区块追踪与光照能力。
- 简化实现：AbstractVisual/SimpleDynamicVisual/SimpleTickableVisual 降低实现门槛，提升一致性。
建议在实际开发中优先组合接口以满足需求，并通过 DistanceUpdateLimiter 与合理的任务拆分优化性能。

[本节为总结性内容，不直接分析具体文件]

## 附录

### 实现示例路径指引
- 实现每帧更新的动态可视化
  - 参考路径：[SimpleDynamicVisual.beginFrame:1-27](file://common/src/lib/java/dev/engine_room/flywheel/lib/visual/SimpleDynamicVisual.java#L1-L27)
  - 结合上下文：[DynamicVisual.Context:30-43](file://common/src/api/java/dev/engine_room/flywheel/api/visual/DynamicVisual.java#L30-L43)、[DynamicVisualContextImpl:1-12](file://common/src/main/java/dev/engine_room/flywheel/impl/visual/DynamicVisualContextImpl.java#L1-L12)
- 实现每 tick 的逻辑更新
  - 参考路径：[SimpleTickableVisual.tick:1-28](file://common/src/lib/java/dev/engine_room/flywheel/lib/visual/SimpleTickableVisual.java#L1-L28)
  - 结合上下文：[TickableVisual.Context:26-33](file://common/src/api/java/dev/engine_room/flywheel/api/visual/TickableVisual.java#L26-L33)、[TickableVisualContextImpl:1-8](file://common/src/main/java/dev/engine_room/flywheel/impl/visual/TickableVisualContextImpl.java#L1-L8)
- 实现区块追踪与光照更新
  - 参考路径：[SectionTrackedVisual.setSectionCollector:17-17](file://common/src/api/java/dev/engine_room/flywheel/api/visual/SectionTrackedVisual.java#L17-L17)、[LightUpdatedVisual.updateLight:21-21](file://common/src/api/java/dev/engine_room/flywheel/api/visual/LightUpdatedVisual.java#L21-L21)
- 资源释放与生命周期
  - 参考路径：[AbstractVisual._delete/delete:29-47](file://common/src/lib/java/dev/engine_room/flywheel/lib/visual/AbstractVisual.java#L29-L47)

### 生命周期与资源清理最佳实践
- 构造阶段
  - 如需区块追踪，立即在 setSectionCollector(...) 中提交区块集合。
- 运行期
  - 使用 DistanceUpdateLimiter 限制远端对象更新频率。
  - 在 planFrame()/planTick() 中进行实例管理与数据准备，避免在 update() 中做重计算。
- 销毁阶段
  - 覆盖 _delete() 释放资源，确保 delete() 幂等。
  - 对于 BlockEntityVisual，按需实现 collectCrumblingInstances(...) 以参与破坏动画。

章节来源
- [SectionTrackedVisual.java:1-27](file://common/src/api/java/dev/engine_room/flywheel/api/visual/SectionTrackedVisual.java#L1-L27)
- [LightUpdatedVisual.java:1-23](file://common/src/api/java/dev/engine_room/flywheel/api/visual/LightUpdatedVisual.java#L1-L23)
- [AbstractVisual.java:1-49](file://common/src/lib/java/dev/engine_room/flywheel/lib/visual/AbstractVisual.java#L1-L49)
- [BlockEntityVisual.java:1-32](file://common/src/api/java/dev/engine_room/flywheel/api/visual/BlockEntityVisual.java#L1-L32)

### 关键流程时序图（帧更新）
```mermaid
sequenceDiagram
participant Engine as "渲染引擎"
participant Visual as "DynamicVisual"
participant Plan as "Plan<Context>"
participant Ctx as "DynamicVisual.Context"
participant Limiter as "DistanceUpdateLimiter"
Engine->>Visual : "planFrame()"
Visual-->>Engine : "Plan<Context>"
Engine->>Plan : "执行"
Plan->>Ctx : "获取 camera/frustum/partialTick"
Plan->>Limiter : "shouldUpdate(distanceSquared)"
Limiter-->>Plan : "true/false"
Plan-->>Engine : "完成"
```

图表来源
- [DynamicVisual.java:1-44](file://common/src/api/java/dev/engine_room/flywheel/api/visual/DynamicVisual.java#L1-44)
- [DynamicVisualContextImpl.java:1-12](file://common/src/main/java/dev/engine_room/flywheel/impl/visual/DynamicVisualContextImpl.java#L1-L12)
- [DistanceUpdateLimiter.java:1-18](file://common/src/api/java/dev/engine_room/flywheel/api/visual/DistanceUpdateLimiter.java#L1-L18)

### 关键流程时序图（光照更新）
```mermaid
sequenceDiagram
participant Engine as "引擎"
participant LU as "LightUpdatedVisual"
participant Sec as "SectionTrackedVisual"
Engine->>LU : "构造后首次调用"
Engine->>Sec : "setSectionCollector(...)"
Engine->>LU : "区块光照更新时调用 updateLight(partialTick)"
LU-->>Engine : "读取/更新光照相关状态"
```

图表来源
- [LightUpdatedVisual.java:1-23](file://common/src/api/java/dev/engine_room/flywheel/api/visual/LightUpdatedVisual.java#L1-L23)
- [SectionTrackedVisual.java:1-27](file://common/src/api/java/dev/engine_room/flywheel/api/visual/SectionTrackedVisual.java#L1-L27)