# Sodium 兼容性

<cite>
**本文引用的文件**
- [SodiumCompat.java](file://common/src/main/java/dev/engine_room/flywheel/impl/compat/SodiumCompat.java)
- [CompatMod.java](file://common/src/main/java/dev/engine_room/flywheel/impl/compat/CompatMod.java)
- [BlockEntityTypeMixin.java](file://common/src/main/java/dev/engine_room/flywheel/impl/mixin/BlockEntityTypeMixin.java)
- [VisualizationHelper.java](file://common/src/lib/java/dev/engine_room/flywheel/lib/visualization/VisualizationHelper.java)
- [VisualizerRegistryImpl.java](file://common/src/main/java/dev/engine_room/flywheel/impl/visualization/VisualizerRegistryImpl.java)
- [BlockEntityVisualizer.java](file://common/src/api/java/dev/engine_room/flywheel/api/visualization/BlockEntityVisualizer.java)
- [BlockEntityTypeExtension.java](file://common/src/main/java/dev/engine_room/flywheel/impl/extension/BlockEntityTypeExtension.java)
- [LevelRendererMixin.java](file://common/src/main/java/dev/engine_room/flywheel/impl/mixin/LevelRendererMixin.java)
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
本文件面向 Flywheel 与 Sodium 渲染优化模组的集成，重点说明：
- 块实体可视化器在 Sodium 环境下的注册与注销机制
- BlockEntityRenderPredicate 的使用方式与工作原理
- 渲染谓词的性能优化策略
- 兼容性检测与异常处理逻辑
- 在 Sodium 环境下的最佳实践与常见问题解决方案

## 项目结构
围绕 Sodium 兼容性的关键代码分布在以下位置：
- 兼容层：SodiumCompat、CompatMod
- 注入点（Minecraft 类型扩展）：BlockEntityTypeMixin、BlockEntityTypeExtension
- 可视化辅助与注册表：VisualizationHelper、VisualizerRegistryImpl
- API 定义：BlockEntityVisualizer
- 渲染上下文入口（用于理解整体渲染流程）：LevelRendererMixin

```mermaid
graph TB
subgraph "兼容层"
A["SodiumCompat"]
B["CompatMod"]
end
subgraph "注入与扩展"
C["BlockEntityTypeMixin"]
D["BlockEntityTypeExtension"]
end
subgraph "可视化系统"
E["VisualizationHelper"]
F["VisualizerRegistryImpl"]
G["BlockEntityVisualizer"]
end
subgraph "渲染入口"
H["LevelRendererMixin"]
end
B --> A
C --> A
C --> D
E --> F
F --> D
A --> E
H --> E
```

图表来源
- [SodiumCompat.java:1-61](file://common/src/main/java/dev/engine_room/flywheel/impl/compat/SodiumCompat.java#L1-L61)
- [CompatMod.java:1-18](file://common/src/main/java/dev/engine_room/flywheel/impl/compat/CompatMod.java#L1-L18)
- [BlockEntityTypeMixin.java:1-37](file://common/src/main/java/dev/engine_room/flywheel/impl/mixin/BlockEntityTypeMixin.java#L1-L37)
- [BlockEntityTypeExtension.java:1-14](file://common/src/main/java/dev/engine_room/flywheel/impl/extension/BlockEntityTypeExtension.java#L1-L14)
- [VisualizationHelper.java:1-156](file://common/src/lib/java/dev/engine_room/flywheel/lib/visualization/VisualizationHelper.java#L1-L156)
- [VisualizerRegistryImpl.java:1-37](file://common/src/main/java/dev/engine_room/flywheel/impl/visualization/VisualizerRegistryImpl.java#L1-L37)
- [BlockEntityVisualizer.java:1-28](file://common/src/api/java/dev/engine_room/flywheel/api/visualization/BlockEntityVisualizer.java#L1-L28)
- [LevelRendererMixin.java:21-57](file://common/src/main/java/dev/engine_room/flywheel/impl/mixin/LevelRendererMixin.java#L21-L57)

章节来源
- [SodiumCompat.java:1-61](file://common/src/main/java/dev/engine_room/flywheel/impl/compat/SodiumCompat.java#L1-L61)
- [CompatMod.java:1-18](file://common/src/main/java/dev/engine_room/flywheel/impl/compat/CompatMod.java#L1-L18)
- [BlockEntityTypeMixin.java:1-37](file://common/src/main/java/dev/engine_room/flywheel/impl/mixin/BlockEntityTypeMixin.java#L1-L37)
- [VisualizationHelper.java:1-156](file://common/src/lib/java/dev/engine_room/flywheel/lib/visualization/VisualizationHelper.java#L1-L156)
- [VisualizerRegistryImpl.java:1-37](file://common/src/main/java/dev/engine_room/flywheel/impl/visualization/VisualizerRegistryImpl.java#L1-L37)
- [BlockEntityVisualizer.java:1-28](file://common/src/api/java/dev/engine_room/flywheel/api/visualization/BlockEntityVisualizer.java#L1-L28)
- [BlockEntityTypeExtension.java:1-14](file://common/src/main/java/dev/engine_room/flywheel/impl/extension/BlockEntityTypeExtension.java#L1-L14)
- [LevelRendererMixin.java:21-57](file://common/src/main/java/dev/engine_room/flywheel/impl/mixin/LevelRendererMixin.java#L21-L57)

## 核心组件
- SodiumCompat：负责检测 Sodium 是否加载，并在设置块实体可视化器时，向 Sodium 的渲染谓词管理器添加或移除谓词。
- CompatMod：统一枚举各兼容模组 ID，并提供 isLoaded 标志位。
- BlockEntityTypeMixin：通过 Mixin 拦截 BlockEntityType 的可视化器设置，联动 Sodium 谓词生命周期。
- VisualizationHelper：提供 tryAddBlockEntity 等工具方法，将块实体加入 Flywheel 可视化队列，并决定是否跳过原版渲染。
- VisualizerRegistryImpl：基于扩展接口访问具体类型的可视化器实例。
- BlockEntityVisualizer：API 定义，包含创建可视化体与判断是否跳过原版渲染的方法。
- LevelRendererMixin：渲染上下文创建与可视化管理器接入点（帮助理解整体渲染时序）。

章节来源
- [SodiumCompat.java:1-61](file://common/src/main/java/dev/engine_room/flywheel/impl/compat/SodiumCompat.java#L1-L61)
- [CompatMod.java:1-18](file://common/src/main/java/dev/engine_room/flywheel/impl/compat/CompatMod.java#L1-L18)
- [BlockEntityTypeMixin.java:1-37](file://common/src/main/java/dev/engine_room/flywheel/impl/mixin/BlockEntityTypeMixin.java#L1-L37)
- [VisualizationHelper.java:1-156](file://common/src/lib/java/dev/engine_room/flywheel/lib/visualization/VisualizationHelper.java#L1-L156)
- [VisualizerRegistryImpl.java:1-37](file://common/src/main/java/dev/engine_room/flywheel/impl/visualization/VisualizerRegistryImpl.java#L1-L37)
- [BlockEntityVisualizer.java:1-28](file://common/src/api/java/dev/engine_room/flywheel/api/visualization/BlockEntityVisualizer.java#L1-L28)
- [LevelRendererMixin.java:21-57](file://common/src/main/java/dev/engine_room/flywheel/impl/mixin/LevelRendererMixin.java#L21-L57)

## 架构总览
下图展示了 Flywheel 与 Sodium 在块实体渲染路径上的协作关系：当为某类块实体设置可视化器时，若检测到 Sodium 已加载，则向 Sodium 注册一个渲染谓词；该谓词在渲染前对每个块实体进行判定，决定是否交由 Flywheel 接管渲染。

```mermaid
sequenceDiagram
participant Mod as "模组代码"
participant BEType as "BlockEntityType(被Mixin)"
participant Mixin as "BlockEntityTypeMixin"
participant Compat as "SodiumCompat"
participant Sodium as "Sodium(BlockEntityRenderHandler)"
participant Helper as "VisualizationHelper"
participant Reg as "VisualizerRegistryImpl"
Mod->>BEType : 设置可视化器(setVisualizer)
BEType->>Mixin : 拦截调用
Mixin->>Compat : onSetBlockEntityVisualizer(old, new, predicate)
alt 新增可视化器
Compat->>Sodium : addRenderPredicate(type, predicate)
Sodium-->>Compat : 返回谓词对象
Compat-->>Mixin : 保存谓词
else 移除可视化器
Compat->>Sodium : removeRenderPredicate(type, predicate)
Sodium-->>Compat : 完成移除
Compat-->>Mixin : 清空谓词
end
Note over Sodium,Helper : 渲染阶段
Sodium->>Helper : tryAddBlockEntity(blockEntity)
Helper->>Reg : getVisualizer(type)
Reg-->>Helper : 返回可视化器或null
Helper-->>Sodium : 返回是否跳过原版渲染
```

图表来源
- [BlockEntityTypeMixin.java:1-37](file://common/src/main/java/dev/engine_room/flywheel/impl/mixin/BlockEntityTypeMixin.java#L1-L37)
- [SodiumCompat.java:1-61](file://common/src/main/java/dev/engine_room/flywheel/impl/compat/SodiumCompat.java#L1-L61)
- [VisualizationHelper.java:140-156](file://common/src/lib/java/dev/engine_room/flywheel/lib/visualization/VisualizationHelper.java#L140-L156)
- [VisualizerRegistryImpl.java:16-32](file://common/src/main/java/dev/engine_room/flywheel/impl/visualization/VisualizerRegistryImpl.java#L16-L32)

## 详细组件分析

### 组件一：Sodium 兼容层（SodiumCompat）
- 功能要点
  - ACTIVE 标志由 CompatMod.SODIUM.isLoaded 决定，仅在 Sodium 存在时启用兼容逻辑。
  - onSetBlockEntityVisualizer 根据 old/new 可视化器的变化，决定添加或移除 Sodium 渲染谓词。
  - Internals.addPredicate 构造 BlockEntityRenderPredicate，内部委托 VisualizationHelper.tryAddBlockEntity 来决定是否接管渲染。
  - Internals.removePredicate 从 Sodium 中移除对应谓词。
- 错误处理
  - 当旧可视化器为空而新可视化器非空时，要求传入的 predicate 必须为 null，否则抛出非法参数异常。
  - 当旧可视化器非空而新可视化器为空时，要求传入的 predicate 不能为 null，否则抛出非法参数异常。
- 性能影响
  - 谓词仅做轻量判定，真正的工作交给 VisualizationHelper 的队列化操作，避免每帧重复构建。

```mermaid
flowchart TD
Start(["进入 onSetBlockEntityVisualizer"]) --> CheckActive{"Sodium 已激活?"}
CheckActive --> |否| ReturnNull["返回 null"]
CheckActive --> |是| Branch{"old == null && new != null ?"}
Branch --> |是| ValidateNew{"predicate 是否为 null?"}
ValidateNew --> |否| ThrowErr1["抛出非法参数异常"]
ValidateNew --> |是| AddPred["Internals.addPredicate(type)"]
AddPred --> ReturnPred["返回谓词对象"]
Branch --> |否| Branch2{"old != null && new == null ?"}
Branch2 --> |是| ValidateOld{"predicate 是否为 null?"}
ValidateOld --> |是| ThrowErr2["抛出非法参数异常"]
ValidateOld --> |否| RemovePred["Internals.removePredicate(type, predicate)"]
RemovePred --> ReturnNull2["返回 null"]
Branch2 --> |否| ReturnSame["返回原 predicate"]
```

图表来源
- [SodiumCompat.java:25-47](file://common/src/main/java/dev/engine_room/flywheel/impl/compat/SodiumCompat.java#L25-L47)

章节来源
- [SodiumCompat.java:1-61](file://common/src/main/java/dev/engine_room/flywheel/impl/compat/SodiumCompat.java#L1-L61)

### 组件二：可视化器注册与注销（BlockEntityTypeMixin + Extension）
- 功能要点
  - BlockEntityTypeMixin 持有 flywheel$visualizer 和 flywheel$sodiumPredicate 两个字段。
  - setVisualizer 调用 SodiumCompat.onSetBlockEntityVisualizer 以同步 Sodium 谓词状态。
  - Extension 接口暴露 flywheel$getVisualizer/setVisualizer，供注册表实现访问。
- 数据流
  - 外部设置可视化器 → Mixin 拦截 → 更新本地字段并同步 Sodium 谓词。

```mermaid
classDiagram
class BlockEntityTypeExtension {
+flywheel$getVisualizer() BlockEntityVisualizer
+flywheel$setVisualizer(visualizer) void
}
class BlockEntityTypeMixin {
-flywheel$visualizer : BlockEntityVisualizer
-flywheel$sodiumPredicate : Object
+flywheel$getVisualizer() BlockEntityVisualizer
+flywheel$setVisualizer(visualizer) void
}
class SodiumCompat {
+onSetBlockEntityVisualizer(...) Object
}
BlockEntityTypeMixin ..|> BlockEntityTypeExtension
BlockEntityTypeMixin --> SodiumCompat : "同步谓词"
```

图表来源
- [BlockEntityTypeExtension.java:8-13](file://common/src/main/java/dev/engine_room/flywheel/impl/extension/BlockEntityTypeExtension.java#L8-L13)
- [BlockEntityTypeMixin.java:14-36](file://common/src/main/java/dev/engine_room/flywheel/impl/mixin/BlockEntityTypeMixin.java#L14-L36)
- [SodiumCompat.java:25-47](file://common/src/main/java/dev/engine_room/flywheel/impl/compat/SodiumCompat.java#L25-L47)

章节来源
- [BlockEntityTypeMixin.java:1-37](file://common/src/main/java/dev/engine_room/flywheel/impl/mixin/BlockEntityTypeMixin.java#L1-L37)
- [BlockEntityTypeExtension.java:1-14](file://common/src/main/java/dev/engine_room/flywheel/impl/extension/BlockEntityTypeExtension.java#L1-L14)

### 组件三：渲染谓词的工作原理（VisualizationHelper + Registry）
- 功能要点
  - VisualizationHelper.tryAddBlockEntity 会查询当前块实体的可视化器，若存在则将块实体入队到可视化管理器，并根据可视化器的 skipVanillaRender 返回值决定是否跳过原版渲染。
  - VisualizerRegistryImpl 通过扩展接口获取具体类型的可视化器。
- 时序
  - Sodium 在每个块实体渲染前调用谓词 → 谓词内调用 tryAddBlockEntity → 根据结果决定是否跳过原版渲染。

```mermaid
sequenceDiagram
participant Sodium as "Sodium 渲染管线"
participant Predicate as "BlockEntityRenderPredicate"
participant Helper as "VisualizationHelper"
participant Reg as "VisualizerRegistryImpl"
Sodium->>Predicate : 对 blockEntity 执行谓词
Predicate->>Helper : tryAddBlockEntity(blockEntity)
Helper->>Reg : getVisualizer(type)
Reg-->>Helper : 返回可视化器或null
alt 有可视化器
Helper-->>Sodium : true应跳过原版渲染
else 无可视化器
Helper-->>Sodium : false使用原版渲染
end
```

图表来源
- [VisualizationHelper.java:140-156](file://common/src/lib/java/dev/engine_room/flywheel/lib/visualization/VisualizationHelper.java#L140-L156)
- [VisualizerRegistryImpl.java:16-32](file://common/src/main/java/dev/engine_room/flywheel/impl/visualization/VisualizerRegistryImpl.java#L16-L32)

章节来源
- [VisualizationHelper.java:82-156](file://common/src/lib/java/dev/engine_room/flywheel/lib/visualization/VisualizationHelper.java#L82-L156)
- [VisualizerRegistryImpl.java:1-37](file://common/src/main/java/dev/engine_room/flywheel/impl/visualization/VisualizerRegistryImpl.java#L1-L37)

### 组件四：API 与扩展（BlockEntityVisualizer）
- 功能要点
  - createVisual：根据上下文与块实体创建可视化体。
  - skipVanillaRender：指示是否跳过原版 BlockEntityRenderer。
- 使用建议
  - 对于需要完全自定义渲染的块实体，skipVanillaRender 应返回 true。
  - 对于仅需增量更新的块实体，可返回 false 以保留部分原版渲染逻辑。

章节来源
- [BlockEntityVisualizer.java:1-28](file://common/src/api/java/dev/engine_room/flywheel/api/visualization/BlockEntityVisualizer.java#L1-L28)

## 依赖关系分析
- 模块耦合
  - SodiumCompat 依赖 CompatMod 进行运行时检测，依赖 VisualizationHelper 进行实际入队逻辑。
  - BlockEntityTypeMixin 依赖 SodiumCompat 与 Extension 接口，桥接 Minecraft 类型与 Flywheel 可视化器。
  - VisualizerRegistryImpl 依赖 Extension 接口访问具体类型字段。
- 外部依赖
  - Sodium 的 BlockEntityRenderHandler 与 BlockEntityRenderPredicate 在运行时才可用，ACTIVE 标志确保不会在无 Sodium 环境下触发相关调用。

```mermaid
graph LR
CompatMod["CompatMod"] --> SodiumCompat["SodiumCompat"]
BlockEntityTypeMixin["BlockEntityTypeMixin"] --> SodiumCompat
BlockEntityTypeMixin --> BlockEntityTypeExtension["BlockEntityTypeExtension"]
SodiumCompat --> VisualizationHelper["VisualizationHelper"]
VisualizationHelper --> VisualizerRegistryImpl["VisualizerRegistryImpl"]
VisualizerRegistryImpl --> BlockEntityTypeExtension
```

图表来源
- [CompatMod.java:1-18](file://common/src/main/java/dev/engine_room/flywheel/impl/compat/CompatMod.java#L1-L18)
- [SodiumCompat.java:1-61](file://common/src/main/java/dev/engine_room/flywheel/impl/compat/SodiumCompat.java#L1-L61)
- [BlockEntityTypeMixin.java:1-37](file://common/src/main/java/dev/engine_room/flywheel/impl/mixin/BlockEntityTypeMixin.java#L1-L37)
- [BlockEntityTypeExtension.java:1-14](file://common/src/main/java/dev/engine_room/flywheel/impl/extension/BlockEntityTypeExtension.java#L1-L14)
- [VisualizationHelper.java:1-156](file://common/src/lib/java/dev/engine_room/flywheel/lib/visualization/VisualizationHelper.java#L1-L156)
- [VisualizerRegistryImpl.java:1-37](file://common/src/main/java/dev/engine_room/flywheel/impl/visualization/VisualizerRegistryImpl.java#L1-L37)

章节来源
- [CompatMod.java:1-18](file://common/src/main/java/dev/engine_room/flywheel/impl/compat/CompatMod.java#L1-L18)
- [SodiumCompat.java:1-61](file://common/src/main/java/dev/engine_room/flywheel/impl/compat/SodiumCompat.java#L1-L61)
- [BlockEntityTypeMixin.java:1-37](file://common/src/main/java/dev/engine_room/flywheel/impl/mixin/BlockEntityTypeMixin.java#L1-L37)
- [BlockEntityTypeExtension.java:1-14](file://common/src/main/java/dev/engine_room/flywheel/impl/extension/BlockEntityTypeExtension.java#L1-L14)
- [VisualizationHelper.java:1-156](file://common/src/lib/java/dev/engine_room/flywheel/lib/visualization/VisualizationHelper.java#L1-L156)
- [VisualizerRegistryImpl.java:1-37](file://common/src/main/java/dev/engine_room/flywheel/impl/visualization/VisualizerRegistryImpl.java#L1-L37)

## 性能考量
- 谓词轻量化：Sodium 谓词只做快速判定，不执行重计算；实际入队与更新由 VisualizationHelper 异步管理。
- 条件分支最小化：onSetBlockEntityVisualizer 仅在可视化器变更时添加/移除谓词，避免每帧重复操作。
- 跳过原版渲染：通过 skipVanillaRender 控制是否走原版渲染路径，减少不必要的渲染开销。
- 渲染上下文：LevelRendererMixin 在高优先级注入，确保 Flywheel 的渲染上下文与可视化管理器正确初始化，避免与 Sodium 冲突。

[本节为通用性能指导，不直接分析具体文件]

## 故障排查指南
- 常见异常
  - 非法参数异常：当设置可视化器时，谓词参数与新旧可视化器状态不一致（例如旧为空但谓词非空），会抛出非法参数异常。检查调用方是否正确维护谓词引用。
- 调试步骤
  - 确认 CompatMod.SODIUM.isLoaded 为 true，且 SodiumCompat.ACTIVE 生效。
  - 检查 BlockEntityTypeMixin 中的 flywheel$sodiumPredicate 是否正确保存与传递。
  - 验证 VisualizationHelper.tryAddBlockEntity 是否能找到对应的可视化器。
  - 观察 skipVanillaRender 的返回值是否符合预期。
- 回退策略
  - 若 Sodium 未加载，所有兼容逻辑将被跳过，不影响 vanilla 渲染路径。

章节来源
- [SodiumCompat.java:31-44](file://common/src/main/java/dev/engine_room/flywheel/impl/compat/SodiumCompat.java#L31-L44)
- [BlockEntityTypeMixin.java:30-36](file://common/src/main/java/dev/engine_room/flywheel/impl/mixin/BlockEntityTypeMixin.java#L30-L36)
- [VisualizationHelper.java:140-156](file://common/src/lib/java/dev/engine_room/flywheel/lib/visualization/VisualizationHelper.java#L140-L156)

## 结论
Flywheel 通过轻量级的 Sodium 兼容层，将块实体可视化器的生命周期与 Sodium 的渲染谓词机制无缝对接。借助 VisualizationHelper 的队列化入队与 skipVanillaRender 控制，既保证了性能，又维持了与原版渲染的良好兼容。遵循本文的最佳实践与排查步骤，可在 Sodium 环境下稳定高效地运行自定义块实体可视化。

[本节为总结性内容，不直接分析具体文件]

## 附录
- 最佳实践
  - 始终在设置可视化器时保持谓词参数的正确性，避免非法参数异常。
  - 合理实现 skipVanillaRender，确保只在必要时跳过原版渲染。
  - 利用 VisualizationHelper 的 queueUpdate/queueAdd/queueRemove 等方法进行增量更新，避免每帧重建。
- 常见问题
  - 谓词未生效：检查 Sodium 是否加载以及谓词是否正确注册/移除。
  - 渲染错乱：确认 skipVanillaRender 返回值与可视化器行为一致。
  - 性能下降：检查是否存在每帧重复入队或重型计算。

[本节为补充信息，不直接分析具体文件]