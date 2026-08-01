# Visual基类接口

<cite>
**本文引用的文件**
- [Visual.java](file://common/src/api/java/dev/engine_room/flywheel/api/visual/Visual.java)
- [DynamicVisual.java](file://common/src/api/java/dev/engine_room/flywheel/api/visual/DynamicVisual.java)
- [TickableVisual.java](file://common/src/api/java/dev/engine_room/flywheel/api/visual/TickableVisual.java)
- [LightUpdatedVisual.java](file://common/src/api/java/dev/engine_room/flywheel/api/visual/LightUpdatedVisual.java)
- [SectionTrackedVisual.java](file://common/src/api/java/dev/engine_room/flywheel/api/visual/SectionTrackedVisual.java)
- [AbstractVisual.java](file://common/src/lib/java/dev/engine_room/flywheel/lib/visual/AbstractVisual.java)
- [SimpleDynamicVisual.java](file://common/src/lib/java/dev/engine_room/flywheel/lib/visual/SimpleDynamicVisual.java)
- [SimpleTickableVisual.java](file://common/src/lib/java/dev/engine_room/flywheel/lib/visual/SimpleTickableVisual.java)
- [Storage.java](file://common/src/main/java/dev/engine_room/flywheel/impl/visualization/storage/Storage.java)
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
本文件系统性阐述 Flywheel 渲染系统中的 Visual 基类接口，作为所有可视化对象的抽象基础。重点解释 update(float partialTick) 与 delete() 的职责、partialTick 的含义与在平滑动画中的使用方式，以及资源清理机制的调用时机与最佳实践。同时给出实现 Visual 接口的完整示例路径与注意事项，并说明其在 Flywheel 可视化管线中的地位与作用。

## 项目结构
Visual 接口位于 API 层，提供统一的更新与销毁契约；其扩展接口（如 DynamicVisual、TickableVisual、LightUpdatedVisual）用于不同更新频率与场景；lib 层提供默认实现与便捷接口；impl 层的 Storage 负责生命周期管理与调度。

```mermaid
graph TB
subgraph "API层"
V["Visual"]
DV["DynamicVisual"]
TV["TickableVisual"]
LV["LightUpdatedVisual"]
STV["SectionTrackedVisual"]
end
subgraph "Lib层"
AV["AbstractVisual"]
SDV["SimpleDynamicVisual"]
STVv["SimpleTickableVisual"]
end
subgraph "Impl层"
S["Storage<T>"]
end
V --> DV
V --> TV
V --> LV
LV --> STV
AV --> V
SDV --> DV
STVv --> TV
S --> V
S --> DV
S --> TV
S --> LV
S --> STV
```

图表来源
- [Visual.java:11-25](file://common/src/api/java/dev/engine_room/flywheel/api/visual/Visual.java#L11-L25)
- [DynamicVisual.java:17-43](file://common/src/api/java/dev/engine_room/flywheel/api/visual/DynamicVisual.java#L17-L43)
- [TickableVisual.java:13-33](file://common/src/api/java/dev/engine_room/flywheel/api/visual/TickableVisual.java#L13-L33)
- [LightUpdatedVisual.java:10-22](file://common/src/api/java/dev/engine_room/flywheel/api/visual/LightUpdatedVisual.java#L10-L22)
- [SectionTrackedVisual.java:7-26](file://common/src/api/java/dev/engine_room/flywheel/api/visual/SectionTrackedVisual.java#L7-L26)
- [AbstractVisual.java:9-48](file://common/src/lib/java/dev/engine_room/flywheel/lib/visual/AbstractVisual.java#L9-L48)
- [SimpleDynamicVisual.java:9-26](file://common/src/lib/java/dev/engine_room/flywheel/lib/visual/SimpleDynamicVisual.java#L9-L26)
- [SimpleTickableVisual.java:9-27](file://common/src/lib/java/dev/engine_room/flywheel/lib/visual/SimpleTickableVisual.java#L9-L27)
- [Storage.java:68-178](file://common/src/main/java/dev/engine_room/flywheel/impl/visualization/storage/Storage.java#L68-L178)

章节来源
- [Visual.java:11-25](file://common/src/api/java/dev/engine_room/flywheel/api/visual/Visual.java#L11-L25)
- [Storage.java:68-178](file://common/src/main/java/dev/engine_room/flywheel/impl/visualization/storage/Storage.java#L68-L178)

## 核心组件
- Visual：所有可视化对象的根接口，定义 update(partialTick) 与 delete()。
- DynamicVisual：每帧回调，适合 GPU 驱动或轻量 CPU 驱动的动画。
- TickableVisual：每 tick 回调，适合较重的 CPU 计算或状态更新。
- LightUpdatedVisual：区块光照变化时回调，配合 SectionTrackedVisual 进行区块级跟踪。
- AbstractVisual：提供 delete() 防重入保护与上下文访问的抽象基类。
- SimpleDynamicVisual / SimpleTickableVisual：简化回调形式的快捷接口。
- Storage<T>：管理 Visual 的生命周期、注册、更新与销毁，并在合适时机调用 update/delete。

章节来源
- [Visual.java:11-25](file://common/src/api/java/dev/engine_room/flywheel/api/visual/Visual.java#L11-L25)
- [DynamicVisual.java:17-43](file://common/src/api/java/dev/engine_room/flywheel/api/visual/DynamicVisual.java#L17-L43)
- [TickableVisual.java:13-33](file://common/src/api/java/dev/engine_room/flywheel/api/visual/TickableVisual.java#L13-L33)
- [LightUpdatedVisual.java:10-22](file://common/src/api/java/dev/engine_room/flywheel/api/visual/LightUpdatedVisual.java#L10-L22)
- [SectionTrackedVisual.java:7-26](file://common/src/api/java/dev/engine_room/flywheel/api/visual/SectionTrackedVisual.java#L7-L26)
- [AbstractVisual.java:9-48](file://common/src/lib/java/dev/engine_room/flywheel/lib/visual/AbstractVisual.java#L9-L48)
- [SimpleDynamicVisual.java:9-26](file://common/src/lib/java/dev/engine_room/flywheel/lib/visual/SimpleDynamicVisual.java#L9-L26)
- [SimpleTickableVisual.java:9-27](file://common/src/lib/java/dev/engine_room/flywheel/lib/visual/SimpleTickableVisual.java#L9-L27)
- [Storage.java:68-178](file://common/src/main/java/dev/engine_room/flywheel/impl/visualization/storage/Storage.java#L68-L178)

## 架构总览
Visual 是 Flywheel 可视化对象的基础抽象，Storage 在其生命周期中扮演“编排者”角色：创建后通过 setup 分类注册到动态/定时/光照等处理链，每帧/每 tick 执行相应计划，移除或重建时统一调用 delete() 释放资源。

```mermaid
sequenceDiagram
participant App as "应用/引擎"
participant Store as "Storage<T>"
participant Vis as "Visual(实现)"
participant Dyn as "DynamicVisual"
participant Tick as "TickableVisual"
participant Light as "LightUpdatedVisual"
App->>Store : add(ctx, obj, partialTick)
Store->>Vis : createRaw(...)
Store->>Store : setup(visual, partialTick)
alt 实现DynamicVisual
Store->>Dyn : planFrame()
end
alt 实现TickableVisual
Store->>Tick : planTick()
end
alt 实现LightUpdatedVisual
Store->>Light : updateLight(partialTick)
end
App->>Store : framePlan()/tickPlan()
Store-->>Dyn : 执行帧计划
Store-->>Tick : 执行tick计划
App->>Store : remove(obj)
Store->>Vis : delete()
```

图表来源
- [Storage.java:68-178](file://common/src/main/java/dev/engine_room/flywheel/impl/visualization/storage/Storage.java#L68-L178)
- [DynamicVisual.java:17-43](file://common/src/api/java/dev/engine_room/flywheel/api/visual/DynamicVisual.java#L17-L43)
- [TickableVisual.java:13-33](file://common/src/api/java/dev/engine_room/flywheel/api/visual/TickableVisual.java#L13-L33)
- [LightUpdatedVisual.java:10-22](file://common/src/api/java/dev/engine_room/flywheel/api/visual/LightUpdatedVisual.java#L10-L22)

## 详细组件分析

### Visual 接口与 partialTick
- update(float partialTick)：用于实例更新，适合不频繁变化的实例与 GPU 动画。partialTick 表示当前帧内时间推进比例（0~1），可用于插值与平滑动画，避免跳变。
- delete()：释放该 Visual 持有的所有资源（GPU 缓冲、纹理、句柄等）。

章节来源
- [Visual.java:11-25](file://common/src/api/java/dev/engine_room/flywheel/api/visual/Visual.java#L11-L25)

### DynamicVisual 与 TickableVisual
- DynamicVisual.planFrame()：每帧执行，适合轻量 CPU 或 GPU 驱动的动画；Context 提供 camera、frustum、partialTick、limiter 等。
- TickableVisual.planTick()：每 tick 执行，适合较重 CPU 任务；与 planFrame 不会并发执行。

章节来源
- [DynamicVisual.java:17-43](file://common/src/api/java/dev/engine_room/flywheel/api/visual/DynamicVisual.java#L17-L43)
- [TickableVisual.java:13-33](file://common/src/api/java/dev/engine_room/flywheel/api/visual/TickableVisual.java#L13-L33)

### LightUpdatedVisual 与 SectionTrackedVisual
- SectionTrackedVisual.setSectionCollector：构造时设置区块收集器，允许 Visual 声明自身所在的区块集合。
- LightUpdatedVisual.updateLight：区块光照变化时回调，可安全查询/更新光照数据，注意跨线程同步。

章节来源
- [SectionTrackedVisual.java:7-26](file://common/src/api/java/dev/engine_room/flywheel/api/visual/SectionTrackedVisual.java#L7-L26)
- [LightUpdatedVisual.java:10-22](file://common/src/api/java/dev/engine_room/flywheel/api/visual/LightUpdatedVisual.java#L10-L22)

### AbstractVisual 与资源清理
- 提供 delete() 的防重入保护（deleted 标记），确保仅释放一次。
- 暴露 visualizationContext 与 level，便于派生类获取 InstancerProvider、渲染原点等。

章节来源
- [AbstractVisual.java:9-48](file://common/src/lib/java/dev/engine_room/flywheel/lib/visual/AbstractVisual.java#L9-L48)

### SimpleDynamicVisual / SimpleTickableVisual
- 以简单方法形式提供 beginFrame/tick 回调，内部自动包装为 Plan，降低实现复杂度。

章节来源
- [SimpleDynamicVisual.java:9-26](file://common/src/lib/java/dev/engine_room/flywheel/lib/visual/SimpleDynamicVisual.java#L9-L26)
- [SimpleTickableVisual.java:9-27](file://common/src/lib/java/dev/engine_room/flywheel/lib/visual/SimpleTickableVisual.java#L9-L27)

### Storage 对 Visual 生命周期的管理
- add：创建 Visual 后通过 setup 分类注册到各计划集合。
- update：逐对象调用 visual.update(partialTick)。
- remove：从各类集合移除后调用 visual.delete()。
- recreateAll：先 delete 旧实例，再重新创建与 setup。
- invalidate：清空所有计划并批量 delete。

章节来源
- [Storage.java:68-178](file://common/src/main/java/dev/engine_room/flywheel/impl/visualization/storage/Storage.java#L68-L178)

## 依赖关系分析
- Visual 是所有可视化对象的根接口，被 Storage 直接持有与调度。
- DynamicVisual/TickableVisual/LightUpdatedVisual 扩展了更新语义，Storage 根据类型分发到对应计划。
- AbstractVisual 提供通用删除保护与上下文访问，减少样板代码。
- Simple* 接口将回调封装为 Plan，便于并行与组合。

```mermaid
classDiagram
class Visual {
+update(partialTick)
+delete()
}
class DynamicVisual {
+planFrame()
}
class TickableVisual {
+planTick()
}
class LightUpdatedVisual {
+updateLight(partialTick)
}
class SectionTrackedVisual {
+setSectionCollector(collector)
}
class AbstractVisual {
-deleted : boolean
+update(partialTick)
+delete()
#_delete()
}
class SimpleDynamicVisual
class SimpleTickableVisual
class Storage_T_ {
+add(...)
+remove(...)
+update(...)
+recreateAll(...)
+invalidate()
}
Visual <|-- DynamicVisual
Visual <|-- TickableVisual
Visual <|-- LightUpdatedVisual
LightUpdatedVisual --|> SectionTrackedVisual
Visual <|-- AbstractVisual
DynamicVisual <|-- SimpleDynamicVisual
TickableVisual <|-- SimpleTickableVisual
Storage_T_ --> Visual : "持有并调度"
```

图表来源
- [Visual.java:11-25](file://common/src/api/java/dev/engine_room/flywheel/api/visual/Visual.java#L11-L25)
- [DynamicVisual.java:17-43](file://common/src/api/java/dev/engine_room/flywheel/api/visual/DynamicVisual.java#L17-L43)
- [TickableVisual.java:13-33](file://common/src/api/java/dev/engine_room/flywheel/api/visual/TickableVisual.java#L13-L33)
- [LightUpdatedVisual.java:10-22](file://common/src/api/java/dev/engine_room/flywheel/api/visual/LightUpdatedVisual.java#L10-L22)
- [SectionTrackedVisual.java:7-26](file://common/src/api/java/dev/engine_room/flywheel/api/visual/SectionTrackedVisual.java#L7-L26)
- [AbstractVisual.java:9-48](file://common/src/lib/java/dev/engine_room/flywheel/lib/visual/AbstractVisual.java#L9-L48)
- [SimpleDynamicVisual.java:9-26](file://common/src/lib/java/dev/engine_room/flywheel/lib/visual/SimpleDynamicVisual.java#L9-L26)
- [SimpleTickableVisual.java:9-27](file://common/src/lib/java/dev/engine_room/flywheel/lib/visual/SimpleTickableVisual.java#L9-L27)
- [Storage.java:68-178](file://common/src/main/java/dev/engine_room/flywheel/impl/visualization/storage/Storage.java#L68-L178)

## 性能考量
- partialTick 的使用：在 update 中使用 partialTick 做线性插值，避免位置/旋转/透明度等属性的阶跃变化，提升视觉平滑度。
- 更新频率选择：高频且轻量动画优先用 DynamicVisual；较重逻辑放在 TickableVisual 以降低每帧开销。
- 计划并行性：planFrame/planTick 返回的 Plan 可被并行执行，注意对外部共享状态的同步。
- 资源释放：delete() 必须幂等，避免重复释放导致崩溃；AbstractVisual 已提供 deleted 标记保护。
- 批量操作：Storage.recreateAll/invalidate 会批量删除与重建，适合资源重载或配置切换场景。

[本节为通用指导，不直接分析具体文件]

## 故障排查指南
- 未调用 delete 导致内存泄漏：确认 Storage.remove/recreateAll/invalidate 路径是否覆盖所有退出点。
- 重复释放异常：检查自定义 delete 是否实现幂等；若继承 AbstractVisual，确保 _delete 只执行一次。
- 动画卡顿或不平滑：检查是否在 update 中使用了 partialTick 进行插值；避免在 update 中进行重型计算。
- 光照不正确：实现 LightUpdatedVisual 时需正确响应 updateLight，并确保区块跟踪（SectionTrackedVisual）设置正确。
- 并发问题：planFrame/planTick 可能并行执行，对外部可变状态需加锁或使用线程安全结构。

章节来源
- [Storage.java:81-110](file://common/src/main/java/dev/engine_room/flywheel/impl/visualization/storage/Storage.java#L81-L110)
- [AbstractVisual.java:39-48](file://common/src/lib/java/dev/engine_room/flywheel/lib/visual/AbstractVisual.java#L39-L48)
- [LightUpdatedVisual.java:10-22](file://common/src/api/java/dev/engine_room/flywheel/api/visual/LightUpdatedVisual.java#L10-L22)

## 结论
Visual 接口为 Flywheel 可视化对象提供了统一的更新与销毁契约。通过 partialTick 支持平滑动画，通过 delete 保障资源安全释放。结合 DynamicVisual/TickableVisual/LightUpdatedVisual 的分工与 Storage 的生命周期管理，开发者可以构建高效、可扩展且易于维护的可视化系统。

[本节为总结性内容，不直接分析具体文件]

## 附录

### 实现 Visual 接口的完整示例要点
- 基本实现
  - 实现 update(partialTick)：使用 partialTick 进行插值，更新实例属性或提交 GPU 数据。
  - 实现 delete()：释放 GPU 资源（缓冲区、纹理、句柄等），保证幂等。
- 推荐做法
  - 继承 AbstractVisual：获得 deleted 保护与上下文访问能力。
  - 复杂动画：优先使用 DynamicVisual 或 SimpleDynamicVisual；CPU 密集逻辑使用 TickableVisual 或 SimpleTickableVisual。
  - 光照相关：实现 LightUpdatedVisual，并在构造时通过 SectionTrackedVisual 声明区块集合。
- 错误处理
  - 在 update 中捕获异常并记录日志，避免中断渲染循环。
  - 在 delete 中忽略已被释放的资源，防止重复释放。
- 参考路径
  - 接口定义：[Visual.java:11-25](file://common/src/api/java/dev/engine_room/flywheel/api/visual/Visual.java#L11-L25)
  - 基类实现：[AbstractVisual.java:9-48](file://common/src/lib/java/dev/engine_room/flywheel/lib/visual/AbstractVisual.java#L9-L48)
  - 简化接口：[SimpleDynamicVisual.java:9-26](file://common/src/lib/java/dev/engine_room/flywheel/lib/visual/SimpleDynamicVisual.java#L9-L26), [SimpleTickableVisual.java:9-27](file://common/src/lib/java/dev/engine_room/flywheel/lib/visual/SimpleTickableVisual.java#L9-L27)
  - 生命周期管理：[Storage.java:68-178](file://common/src/main/java/dev/engine_room/flywheel/impl/visualization/storage/Storage.java#L68-L178)

章节来源
- [Visual.java:11-25](file://common/src/api/java/dev/engine_room/flywheel/api/visual/Visual.java#L11-L25)
- [AbstractVisual.java:9-48](file://common/src/lib/java/dev/engine_room/flywheel/lib/visual/AbstractVisual.java#L9-L48)
- [SimpleDynamicVisual.java:9-26](file://common/src/lib/java/dev/engine_room/flywheel/lib/visual/SimpleDynamicVisual.java#L9-L26)
- [SimpleTickableVisual.java:9-27](file://common/src/lib/java/dev/engine_room/flywheel/lib/visual/SimpleTickableVisual.java#L9-L27)
- [Storage.java:68-178](file://common/src/main/java/dev/engine_room/flywheel/impl/visualization/storage/Storage.java#L68-L178)