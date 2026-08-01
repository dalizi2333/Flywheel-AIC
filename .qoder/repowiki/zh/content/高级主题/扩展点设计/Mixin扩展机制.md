# Mixin扩展机制

<cite>
**本文引用的文件**   
- [BlockEntityTypeExtension.java](file://common/src/main/java/dev/engine_room/flywheel/impl/extension/BlockEntityTypeExtension.java)
- [EntityTypeExtension.java](file://common/src/main/java/dev/engine_room/flywheel/impl/extension/EntityTypeExtension.java)
- [LevelExtension.java](file://common/src/main/java/dev/engine_room/flywheel/impl/extension/LevelExtension.java)
- [PoseStackExtension.java](file://common/src/main/java/dev/engine_room/flywheel/impl/extension/PoseStackExtension.java)
- [BlockEntityTypeMixin.java](file://common/src/main/java/dev/engine_room/flywheel/impl/mixin/BlockEntityTypeMixin.java)
- [EntityTypeMixin.java](file://common/src/main/java/dev/engine_room/flywheel/impl/mixin/EntityTypeMixin.java)
- [LevelMixin.java](file://common/src/main/java/dev/engine_room/flywheel/impl/mixin/LevelMixin.java)
- [PoseStackMixin.java](file://common/src/main/java/dev/engine_room/flywheel/impl/mixin/PoseStackMixin.java)
- [PoseStackAccessor.java](file://common/src/main/java/dev/engine_room/flywheel/impl/mixin/PoseStackAccessor.java)
- [PoseTransformStack.java](file://common/src/lib/java/dev/engine_room/flywheel/lib/transform/PoseTransformStack.java)
- [flywheel.impl.mixins.json](file://common/src/main/resources/flywheel.impl.mixins.json)
- [flywheel.impl.neoforge.mixins.json](file://neoforge/src/main/resources/flywheel.impl.neoforge.mixins.json)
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
本文件系统性阐述 Flywheel 中基于 Minecraft Mixin 的扩展机制，重点围绕以下扩展接口与实现：
- BlockEntityTypeExtension：为方块实体类型注入可视化器
- EntityTypeExtension：为实体类型注入可视化器
- LevelExtension：提供获取层级内所有实体的统一入口
- PoseStackExtension：为变换栈提供统一的 TransformStack 包装

文档将解释如何通过 Mixin 对 Minecraft 核心类进行字段注入、方法重写与事件拦截，并给出配置文件编写、依赖管理与版本兼容性处理要点。同时涵盖扩展生命周期、错误处理与调试技巧，帮助读者在保持兼容性的前提下安全扩展渲染管线。

## 项目结构
Flywheel 将扩展接口与 Mixin 实现分置于 common 模块的 impl/extension 与 impl/mixin 包下，并通过资源中的 mixins 配置文件声明注入目标与范围。NeoForge 平台通过独立配置进行平台相关扩展。

```mermaid
graph TB
subgraph "Common(通用)"
EXT["扩展接口<br/>impl/extension/*"]
MIXIN["Mixin实现<br/>impl/mixin/*"]
RES["Mixin配置<br/>resources/*.mixins.json"]
end
subgraph "NeoForge(平台)"
NRES["NeoForge配置<br/>resources/*.mixins.json"]
end
EXT --> MIXIN
MIXIN --> RES
MIXIN --> NRES
```

图表来源
- [flywheel.impl.mixins.json:1-27](file://common/src/main/resources/flywheel.impl.mixins.json#L1-L27)
- [flywheel.impl.neoforge.mixins.json:1-13](file://neoforge/src/main/resources/flywheel.impl.neoforge.mixins.json#L1-L13)

章节来源
- [flywheel.impl.mixins.json:1-27](file://common/src/main/resources/flywheel.impl.mixins.json#L1-L27)
- [flywheel.impl.neoforge.mixins.json:1-13](file://neoforge/src/main/resources/flywheel.impl.neoforge.mixins.json#L1-L13)

## 核心组件
本节聚焦四个扩展接口的职责与使用方式，以及对应的 Mixin 注入点。

- BlockEntityTypeExtension<T extends BlockEntity>
  - 目的：为每个方块实体类型绑定一个可视化器（BlockEntityVisualizer）
  - 关键方法：get/set 可视化器
  - 注入点：BlockEntityTypeMixin 通过 @Unique 字段注入存储可视化器，并在 set 时联动第三方兼容层（如 Sodium）

- EntityTypeExtension<T extends Entity>
  - 目的：为每个实体类型绑定一个可视化器（EntityVisualizer）
  - 关键方法：get/set 可视化器
  - 注入点：EntityTypeMixin 通过 @Unique 字段注入存储可视化器

- LevelExtension
  - 目的：提供获取层级内所有已加载实体的统一迭代器，绕过某些渲染路径的过滤
  - 关键方法：getAllLoadedEntities()，并提供静态便捷方法
  - 注入点：LevelMixin 通过 Shadow 访问内部实体获取器并返回全部实体

- PoseStackExtension
  - 目的：为 PoseStack 提供懒加载的 PoseTransformStack 包装，统一变换操作
  - 关键方法：transformStack() 返回缓存的包装实例
  - 注入点：PoseStackMixin 维护唯一包装引用，线程安全地懒创建；PoseStackAccessor 暴露底层堆栈用于高级场景

章节来源
- [BlockEntityTypeExtension.java:1-14](file://common/src/main/java/dev/engine_room/flywheel/impl/extension/BlockEntityTypeExtension.java#L1-L14)
- [EntityTypeExtension.java:1-14](file://common/src/main/java/dev/engine_room/flywheel/impl/extension/EntityTypeExtension.java#L1-L14)
- [LevelExtension.java:1-23](file://common/src/main/java/dev/engine_room/flywheel/impl/extension/LevelExtension.java#L1-L23)
- [PoseStackExtension.java:1-18](file://common/src/main/java/dev/engine_room/flywheel/impl/extension/PoseStackExtension.java#L1-L18)
- [BlockEntityTypeMixin.java:1-38](file://common/src/main/java/dev/engine_room/flywheel/impl/mixin/BlockEntityTypeMixin.java#L1-L38)
- [EntityTypeMixin.java:1-29](file://common/src/main/java/dev/engine_room/flywheel/impl/mixin/EntityTypeMixin.java#L1-L29)
- [LevelMixin.java:1-21](file://common/src/main/java/dev/engine_room/flywheel/impl/mixin/LevelMixin.java#L1-L21)
- [PoseStackMixin.java:1-26](file://common/src/main/java/dev/engine_room/flywheel/impl/mixin/PoseStackMixin.java#L1-L26)
- [PoseStackAccessor.java:1-15](file://common/src/main/java/dev/engine_room/flywheel/impl/mixin/PoseStackAccessor.java#L1-L15)

## 架构总览
下图展示了扩展接口与其 Mixin 实现的映射关系，以及与外部库（如 JOML、Sodium）的交互边界。

```mermaid
classDiagram
class BlockEntityTypeExtension {
+flywheel$getVisualizer() BlockEntityVisualizer
+flywheel$setVisualizer(visualizer) void
}
class EntityTypeExtension {
+flywheel$getVisualizer() EntityVisualizer
+flywheel$setVisualizer(visualizer) void
}
class LevelExtension {
+flywheel$getAllLoadedEntities() Iterable~Entity~
+getAllLoadedEntities(level) Iterable~Entity~
}
class PoseStackExtension {
+flywheel$transformStack() PoseTransformStack
}
class BlockEntityTypeMixin {
-flywheel$visualizer : BlockEntityVisualizer
-flywheel$sodiumPredicate : Object
+flywheel$getVisualizer() BlockEntityVisualizer
+flywheel$setVisualizer(visualizer) void
}
class EntityTypeMixin {
-flywheel$visualizer : EntityVisualizer
+flywheel$getVisualizer() EntityVisualizer
+flywheel$setVisualizer(visualizer) void
}
class LevelMixin {
+flywheel$getAllLoadedEntities() Iterable~Entity~
}
class PoseStackMixin {
-flywheel$wrapper : PoseTransformStack
+flywheel$transformStack() PoseTransformStack
}
class PoseTransformStack {
+pushPose() PoseTransformStack
+popPose() PoseTransformStack
+mulPose(pose) PoseTransformStack
+mulNormal(normal) PoseTransformStack
+rotateAround(quaternion,x,y,z) PoseTransformStack
+translate(x,y,z) PoseTransformStack
+rotate(quaternion) PoseTransformStack
+scale(x,y,z) PoseTransformStack
+unwrap() PoseStack
}
BlockEntityTypeMixin ..|> BlockEntityTypeExtension
EntityTypeMixin ..|> EntityTypeExtension
LevelMixin ..|> LevelExtension
PoseStackMixin ..|> PoseStackExtension
PoseStackMixin --> PoseTransformStack : "懒创建/缓存"
```

图表来源
- [BlockEntityTypeExtension.java:1-14](file://common/src/main/java/dev/engine_room/flywheel/impl/extension/BlockEntityTypeExtension.java#L1-L14)
- [EntityTypeExtension.java:1-14](file://common/src/main/java/dev/engine_room/flywheel/impl/extension/EntityTypeExtension.java#L1-L14)
- [LevelExtension.java:1-23](file://common/src/main/java/dev/engine_room/flywheel/impl/extension/LevelExtension.java#L1-L23)
- [PoseStackExtension.java:1-18](file://common/src/main/java/dev/engine_room/flywheel/impl/extension/PoseStackExtension.java#L1-L18)
- [BlockEntityTypeMixin.java:1-38](file://common/src/main/java/dev/engine_room/flywheel/impl/mixin/BlockEntityTypeMixin.java#L1-L38)
- [EntityTypeMixin.java:1-29](file://common/src/main/java/dev/engine_room/flywheel/impl/mixin/EntityTypeMixin.java#L1-L29)
- [LevelMixin.java:1-21](file://common/src/main/java/dev/engine_room/flywheel/impl/mixin/LevelMixin.java#L1-L21)
- [PoseStackMixin.java:1-26](file://common/src/main/java/dev/engine_room/flywheel/impl/mixin/PoseStackMixin.java#L1-L26)
- [PoseTransformStack.java:1-86](file://common/src/lib/java/dev/engine_room/flywheel/lib/transform/PoseTransformStack.java#L1-L86)

## 详细组件分析

### BlockEntityTypeExtension 与 BlockEntityTypeMixin
- 设计要点
  - 通过 @Unique 字段注入可视化器引用，避免污染原类字段命名空间
  - set 方法在启用 Sodium 时触发兼容层回调，确保第三方渲染优化与 Flywheel 的可视化器同步
- 使用流程
  - 注册阶段调用 set 设置可视化器
  - 渲染阶段通过 get 获取对应可视化器执行绘制
- 注意事项
  - 多线程环境下仅读取/写入引用是安全的，但需保证初始化顺序正确
  - 若禁用 Sodium，则跳过兼容回调

```mermaid
sequenceDiagram
participant Mod as "模组代码"
participant BEType as "BlockEntityType"
participant Mixin as "BlockEntityTypeMixin"
participant Sodium as "SodiumCompat"
Mod->>BEType : flywheel$setVisualizer(visualizer)
BEType->>Mixin : 转发到 setVisualizer
alt Sodium 已启用
Mixin->>Sodium : onSetBlockEntityVisualizer(...)
Sodium-->>Mixin : predicate 引用
end
Mixin-->>Mod : 完成设置
```

图表来源
- [BlockEntityTypeMixin.java:1-38](file://common/src/main/java/dev/engine_room/flywheel/impl/mixin/BlockEntityTypeMixin.java#L1-L38)

章节来源
- [BlockEntityTypeExtension.java:1-14](file://common/src/main/java/dev/engine_room/flywheel/impl/extension/BlockEntityTypeExtension.java#L1-L14)
- [BlockEntityTypeMixin.java:1-38](file://common/src/main/java/dev/engine_room/flywheel/impl/mixin/BlockEntityTypeMixin.java#L1-L38)

### EntityTypeExtension 与 EntityTypeMixin
- 设计要点
  - 简单字段注入，无第三方依赖耦合
- 使用流程
  - 在实体类型注册后设置可视化器
  - 渲染时按实体类型查询可视化器

章节来源
- [EntityTypeExtension.java:1-14](file://common/src/main/java/dev/engine_room/flywheel/impl/extension/EntityTypeExtension.java#L1-L14)
- [EntityTypeMixin.java:1-29](file://common/src/main/java/dev/engine_room/flywheel/impl/mixin/EntityTypeMixin.java#L1-L29)

### LevelExtension 与 LevelMixin
- 设计要点
  - 通过 Shadow 访问受保护方法以获取完整实体集合
- 使用流程
  - 遍历所有已加载实体，用于统计、调试或自定义渲染逻辑

章节来源
- [LevelExtension.java:1-23](file://common/src/main/java/dev/engine_room/flywheel/impl/extension/LevelExtension.java#L1-L23)
- [LevelMixin.java:1-21](file://common/src/main/java/dev/engine_room/flywheel/impl/mixin/LevelMixin.java#L1-L21)

### PoseStackExtension、PoseStackMixin 与 PoseTransformStack
- 设计要点
  - 懒创建包装对象，避免每次调用都分配新实例
  - 包装类封装 JOML 矩阵/四元数操作，统一变换语义
- 使用流程
  - 通过 transformStack() 获取包装，链式调用 push/pop/mul/rotate/translate/scale
- 线程安全说明
  - 包装对象本身无状态，重复创建可接受，最终只有一个引用被保留

```mermaid
flowchart TD
Start(["调用 flywheel$transformStack()"]) --> CheckCache{"是否已有包装?"}
CheckCache --> |否| Create["创建 PoseTransformStack(this)"]
Create --> Cache["缓存引用"]
CheckCache --> |是| Return["直接返回缓存"]
Cache --> Return
Return --> End(["返回包装实例"])
```

图表来源
- [PoseStackMixin.java:1-26](file://common/src/main/java/dev/engine_room/flywheel/impl/mixin/PoseStackMixin.java#L1-L26)
- [PoseTransformStack.java:1-86](file://common/src/lib/java/dev/engine_room/flywheel/lib/transform/PoseTransformStack.java#L1-L86)

章节来源
- [PoseStackExtension.java:1-18](file://common/src/main/java/dev/engine_room/flywheel/impl/extension/PoseStackExtension.java#L1-L18)
- [PoseStackMixin.java:1-26](file://common/src/main/java/dev/engine_room/flywheel/impl/mixin/PoseStackMixin.java#L1-L26)
- [PoseTransformStack.java:1-86](file://common/src/lib/java/dev/engine_room/flywheel/lib/transform/PoseTransformStack.java#L1-L86)

## 依赖关系分析
- 扩展接口与 Mixin 实现一一对应，形成清晰的“接口-实现”解耦
- LevelMixin 通过 Shadow 访问 Minecraft 内部 API，降低侵入性
- PoseStackMixin 与 PoseTransformStack 组合，提供跨版本的变换抽象
- BlockEntityTypeMixin 与 SodiumCompat 存在可选依赖，运行时检测开关

```mermaid
graph LR
EXT_BE["BlockEntityTypeExtension"] --> MIXIN_BE["BlockEntityTypeMixin"]
EXT_ENT["EntityTypeExtension"] --> MIXIN_ENT["EntityTypeMixin"]
EXT_LVL["LevelExtension"] --> MIXIN_LVL["LevelMixin"]
EXT_POSE["PoseStackExtension"] --> MIXIN_POSE["PoseStackMixin"]
MIXIN_POSE --> TRANS["PoseTransformStack"]
MIXIN_BE --> COMPAT["SodiumCompat(可选)"]
```

图表来源
- [BlockEntityTypeExtension.java:1-14](file://common/src/main/java/dev/engine_room/flywheel/impl/extension/BlockEntityTypeExtension.java#L1-L14)
- [EntityTypeExtension.java:1-14](file://common/src/main/java/dev/engine_room/flywheel/impl/extension/EntityTypeExtension.java#L1-L14)
- [LevelExtension.java:1-23](file://common/src/main/java/dev/engine_room/flywheel/impl/extension/LevelExtension.java#L1-L23)
- [PoseStackExtension.java:1-18](file://common/src/main/java/dev/engine_room/flywheel/impl/extension/PoseStackExtension.java#L1-L18)
- [BlockEntityTypeMixin.java:1-38](file://common/src/main/java/dev/engine_room/flywheel/impl/mixin/BlockEntityTypeMixin.java#L1-L38)
- [EntityTypeMixin.java:1-29](file://common/src/main/java/dev/engine_room/flywheel/impl/mixin/EntityTypeMixin.java#L1-L29)
- [LevelMixin.java:1-21](file://common/src/main/java/dev/engine_room/flywheel/impl/mixin/LevelMixin.java#L1-L21)
- [PoseStackMixin.java:1-26](file://common/src/main/java/dev/engine_room/flywheel/impl/mixin/PoseStackMixin.java#L1-L26)
- [PoseTransformStack.java:1-86](file://common/src/lib/java/dev/engine_room/flywheel/lib/transform/PoseTransformStack.java#L1-L86)

章节来源
- [flywheel.impl.mixins.json:1-27](file://common/src/main/resources/flywheel.impl.mixins.json#L1-L27)

## 性能考量
- 懒加载与缓存
  - PoseStackExtension 的包装对象仅在首次调用时创建，后续复用，减少 GC 压力
- 最小化额外分配
  - Mixin 注入字段为引用类型，避免频繁构造复杂对象
- 条件分支开销
  - BlockEntityTypeMixin 在 set 时检查 Sodium 是否启用，属于低频初始化路径，影响可控
- 遍历成本
  - LevelExtension.getAllLoadedEntities 返回全部实体，应在必要时使用，避免每帧全量遍历

[本节为通用指导，不直接分析具体文件]

## 故障排查指南
- 常见问题
  - Mixin 未生效：检查 mixins 配置文件是否正确声明包名与类名，确认 client 作用域
  - 可视化器未生效：确认在合适的生命周期（注册阶段）调用 set 方法，并确保 get 调用路径一致
  - 变换栈异常：检查是否在正确的渲染上下文中调用 transformStack()，避免跨线程共享可变状态
- 调试技巧
  - 使用 @Unique 字段打印日志，观察注入时机
  - 借助 PoseStackAccessor 获取底层堆栈，验证变换序列是否符合预期
  - 在 NeoForge 环境核对平台专用 mixins 配置是否加载

章节来源
- [flywheel.impl.mixins.json:1-27](file://common/src/main/resources/flywheel.impl.mixins.json#L1-L27)
- [flywheel.impl.neoforge.mixins.json:1-13](file://neoforge/src/main/resources/flywheel.impl.neoforge.mixins.json#L1-L13)
- [PoseStackAccessor.java:1-15](file://common/src/main/java/dev/engine_room/flywheel/impl/mixin/PoseStackAccessor.java#L1-L15)

## 结论
Flywheel 通过 Mixin 机制以极小侵入的方式扩展了 Minecraft 核心类型，提供了统一的可视化器绑定、层级实体遍历与变换栈抽象。借助接口-实现分离、懒加载缓存与可选依赖管理，既保证了性能又提升了兼容性。遵循本文的最佳实践与排查建议，可在不同平台与渲染后端上稳定扩展渲染行为。

[本节为总结，不直接分析具体文件]

## 附录

### Mixin 配置文件要点
- 包名与类名必须与实际路径一致
- 指定 compatibilityLevel 与 minVersion 确保运行环境匹配
- refmap 用于生成重映射信息，便于调试与冲突定位
- client 列表控制客户端侧注入，服务端无需加载

章节来源
- [flywheel.impl.mixins.json:1-27](file://common/src/main/resources/flywheel.impl.mixins.json#L1-L27)
- [flywheel.impl.neoforge.mixins.json:1-13](file://neoforge/src/main/resources/flywheel.impl.neoforge.mixins.json#L1-L13)

### 使用示例指引
- 扩展方块实体类型
  - 在注册阶段调用 BlockEntityTypeExtension 的 set 方法绑定可视化器
  - 渲染时通过 get 方法获取可视化器执行绘制
- 扩展实体类型
  - 类似方块实体类型，在合适时机设置并获取可视化器
- 获取层级内所有实体
  - 使用 LevelExtension.getAllLoadedEntities(level) 遍历实体
- 变换栈操作
  - 通过 PoseStackExtension.transformStack() 获取包装，链式调用变换方法

章节来源
- [BlockEntityTypeExtension.java:1-14](file://common/src/main/java/dev/engine_room/flywheel/impl/extension/BlockEntityTypeExtension.java#L1-L14)
- [EntityTypeExtension.java:1-14](file://common/src/main/java/dev/engine_room/flywheel/impl/extension/EntityTypeExtension.java#L1-L14)
- [LevelExtension.java:1-23](file://common/src/main/java/dev/engine_room/flywheel/impl/extension/LevelExtension.java#L1-L23)
- [PoseStackExtension.java:1-18](file://common/src/main/java/dev/engine_room/flywheel/impl/extension/PoseStackExtension.java#L1-L18)