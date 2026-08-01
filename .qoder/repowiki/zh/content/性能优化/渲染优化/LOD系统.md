# LOD系统

<cite>
**本文引用的文件**
- [DistanceUpdateLimiter.java](file://common/src/api/java/dev/engine_room/flywheel/api/visual/DistanceUpdateLimiter.java)
- [DynamicVisual.java](file://common/src/api/java/dev/engine_room/flywheel/api/visual/DynamicVisual.java)
- [BandedPrimeLimiter.java](file://common/src/main/java/dev/engine_room/flywheel/impl/visual/BandedPrimeLimiter.java)
- [DistanceUpdateLimiterImpl.java](file://common/src/main/java/dev/engine_room/flywheel/impl/visual/DistanceUpdateLimiterImpl.java)
- [NonLimiter.java](file://common/src/main/java/dev/engine_room/flywheel/impl/visual/NonLimiter.java)
- [VisualizationManagerImpl.java](file://common/src/main/java/dev/engine_room/flywheel/impl/visualization/VisualizationManagerImpl.java)
- [FlwConfig.java](file://common/src/main/java/dev/engine_room/flywheel/impl/FlwConfig.java)
- [FlwCommands.java](file://neoforge/src/main/java/dev/engine_room/flywheel/impl/FlwCommands.java)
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
本文件系统性阐述 Flywheel 中的 LOD（细节层次）与距离驱动的更新限流机制。重点包括：
- DistanceUpdateLimiter 接口的设计思想：以相机到对象的距离平方为输入，决定是否进行更新，从而在不同距离范围内动态调整更新频率。
- BandedPrimeLimiter 的分段更新策略：基于质数序列的除数表，按距离分段选择更新周期，实现“近处高频、远处低频”的平滑降频效果。
- 可视化管线如何集成该限流器：在帧计划中通过上下文提供 limiter，供 Visual 实现按需更新几何体与纹理资源。
- 配置与调优：通过开关控制是否启用限流，结合过渡平滑性、内存占用与渲染性能的平衡策略。

## 项目结构
LOD与更新限流相关代码主要分布在 API 层与实现层：
- API 层定义 DistanceUpdateLimiter 接口，并在 DynamicVisual.Context 中暴露给具体 Visual 使用。
- 实现层提供两种策略：BandedPrimeLimiter（默认启用的分段质数限流）与 NonLimiter（禁用限流）。
- 可视化管理器负责根据配置创建并注入限流器实例，贯穿帧计划执行流程。

```mermaid
graph TB
subgraph "API层"
A["DistanceUpdateLimiter<br/>接口"]
B["DynamicVisual.Context<br/>包含limiter()"]
end
subgraph "实现层"
C["DistanceUpdateLimiterImpl<br/>内部扩展接口"]
D["BandedPrimeLimiter<br/>分段质数限流"]
E["NonLimiter<br/>无限制"]
end
subgraph "管理层"
F["VisualizationManagerImpl<br/>创建限流器实例"]
G["FlwConfig<br/>limitUpdates开关"]
H["FlwCommands<br/>运行时切换开关"]
end
A --> C
C --> D
C --> E
B --> A
F --> G
F --> D
F --> E
H --> G
```

图表来源
- [DistanceUpdateLimiter.java:1-18](file://common/src/api/java/dev/engine_room/flywheel/api/visual/DistanceUpdateLimiter.java#L1-L18)
- [DynamicVisual.java:1-44](file://common/src/api/java/dev/engine_room/flywheel/api/visual/DynamicVisual.java#L1-L44)
- [DistanceUpdateLimiterImpl.java:1-11](file://common/src/main/java/dev/engine_room/flywheel/impl/visual/DistanceUpdateLimiterImpl.java#L1-L11)
- [BandedPrimeLimiter.java:1-29](file://common/src/main/java/dev/engine_room/flywheel/impl/visual/BandedPrimeLimiter.java#L1-L29)
- [NonLimiter.java:1-13](file://common/src/main/java/dev/engine_room/flywheel/impl/visual/NonLimiter.java#L1-L13)
- [VisualizationManagerImpl.java:144-201](file://common/src/main/java/dev/engine_room/flywheel/impl/visualization/VisualizationManagerImpl.java#L144-L201)
- [FlwConfig.java:1-19](file://common/src/main/java/dev/engine_room/flywheel/impl/FlwConfig.java#L1-L19)
- [FlwCommands.java:75-105](file://neoforge/src/main/java/dev/engine_room/flywheel/impl/FlwCommands.java#L75-L105)

章节来源
- [DistanceUpdateLimiter.java:1-18](file://common/src/api/java/dev/engine_room/flywheel/api/visual/DistanceUpdateLimiter.java#L1-L18)
- [DynamicVisual.java:1-44](file://common/src/api/java/dev/engine_room/flywheel/api/visual/DynamicVisual.java#L1-L44)
- [BandedPrimeLimiter.java:1-29](file://common/src/main/java/dev/engine_room/flywheel/impl/visual/BandedPrimeLimiter.java#L1-L29)
- [DistanceUpdateLimiterImpl.java:1-11](file://common/src/main/java/dev/engine_room/flywheel/impl/visual/DistanceUpdateLimiterImpl.java#L1-L11)
- [NonLimiter.java:1-13](file://common/src/main/java/dev/engine_room/flywheel/impl/visual/NonLimiter.java#L1-L13)
- [VisualizationManagerImpl.java:144-201](file://common/src/main/java/dev/engine_room/flywheel/impl/visualization/VisualizationManagerImpl.java#L144-L201)
- [FlwConfig.java:1-19](file://common/src/main/java/dev/engine_room/flywheel/impl/FlwConfig.java#L1-L19)
- [FlwCommands.java:75-105](file://neoforge/src/main/java/dev/engine_room/flywheel/impl/FlwCommands.java#L75-L105)

## 核心组件
- DistanceUpdateLimiter：定义 shouldUpdate(distanceSquared) 方法，用于依据距离平方决定是否需要更新。
- DistanceUpdateLimiterImpl：内部扩展接口，增加 tick() 生命周期钩子，供每帧/每刻调用以维护状态（如计数）。
- BandedPrimeLimiter：基于质数序列的分段更新策略，随距离增大逐步提高更新周期，降低远端对象更新频率。
- NonLimiter：禁用限流，始终返回 true，适用于调试或特殊场景。
- VisualizationManagerImpl：根据 FlwConfig.limitUpdates() 选择 BandedPrimeLimiter 或 NonLimiter，并注入到 DynamicVisual.Context.limiter()。
- DynamicVisual.Context：在 planFrame() 的执行上下文中提供 limiter，供 Visual 实现按需更新。

章节来源
- [DistanceUpdateLimiter.java:1-18](file://common/src/api/java/dev/engine_room/flywheel/api/visual/DistanceUpdateLimiter.java#L1-L18)
- [DistanceUpdateLimiterImpl.java:1-11](file://common/src/main/java/dev/engine_room/flywheel/impl/visual/DistanceUpdateLimiterImpl.java#L1-L11)
- [BandedPrimeLimiter.java:1-29](file://common/src/main/java/dev/engine_room/flywheel/impl/visual/BandedPrimeLimiter.java#L1-L29)
- [NonLimiter.java:1-13](file://common/src/main/java/dev/engine_room/flywheel/impl/visual/NonLimiter.java#L1-L13)
- [VisualizationManagerImpl.java:144-201](file://common/src/main/java/dev/engine_room/flywheel/impl/visualization/VisualizationManagerImpl.java#L144-L201)
- [DynamicVisual.java:1-44](file://common/src/api/java/dev/engine_room/flywheel/api/visual/DynamicVisual.java#L1-L44)

## 架构总览
下图展示从配置到限流器创建、再到帧计划执行的完整链路，体现距离驱动更新的决策点与数据流向。

```mermaid
sequenceDiagram
participant Config as "FlwConfig"
participant Manager as "VisualizationManagerImpl"
participant Limiter as "DistanceUpdateLimiterImpl"
participant Frame as "DynamicVisual.Context"
participant Visual as "Visual实现"
Config-->>Manager : limitUpdates()
alt 启用限流
Manager->>Manager : createUpdateLimiter()
Manager-->>Limiter : new BandedPrimeLimiter()
else 禁用限流
Manager->>Manager : createUpdateLimiter()
Manager-->>Limiter : new NonLimiter()
end
Manager-->>Frame : 构造Context(limiter)
loop 每帧
Frame->>Limiter : tick()
Visual->>Limiter : shouldUpdate(distanceSquared)
alt 允许更新
Visual->>Visual : 更新几何/纹理/状态
else 跳过更新
Visual->>Visual : 保持上一帧状态
end
end
```

图表来源
- [VisualizationManagerImpl.java:144-201](file://common/src/main/java/dev/engine_room/flywheel/impl/visualization/VisualizationManagerImpl.java#L144-L201)
- [DynamicVisual.java:1-44](file://common/src/api/java/dev/engine_room/flywheel/api/visual/DynamicVisual.java#L1-L44)
- [BandedPrimeLimiter.java:1-29](file://common/src/main/java/dev/engine_room/flywheel/impl/visual/BandedPrimeLimiter.java#L1-L29)
- [NonLimiter.java:1-13](file://common/src/main/java/dev/engine_room/flywheel/impl/visual/NonLimiter.java#L1-L13)
- [FlwConfig.java:1-19](file://common/src/main/java/dev/engine_room/flywheel/impl/FlwConfig.java#L1-L19)

## 详细组件分析

### DistanceUpdateLimiter 接口设计
- 目标：以相机到对象的距离平方作为唯一输入，输出是否应更新布尔值。
- 优点：解耦具体更新逻辑，便于不同策略替换；避免在 Visual 内重复计算距离判断。
- 使用位置：DynamicVisual.Context.limiter() 暴露给 Visual 的 planFrame() 调用。

章节来源
- [DistanceUpdateLimiter.java:1-18](file://common/src/api/java/dev/engine_room/flywheel/api/visual/DistanceUpdateLimiter.java#L1-L18)
- [DynamicVisual.java:1-44](file://common/src/api/java/dev/engine_room/flywheel/api/visual/DynamicVisual.java#L1-L44)

### DistanceUpdateLimiterImpl 内部扩展
- 新增 tick() 生命周期钩子，确保每个更新周期前可维护内部状态（例如计数器）。
- 与 shouldUpdate() 配合，形成“先tick后判断”的稳定时序。

章节来源
- [DistanceUpdateLimiterImpl.java:1-11](file://common/src/main/java/dev/engine_room/flywheel/impl/visual/DistanceUpdateLimiterImpl.java#L1-L11)

### BandedPrimeLimiter 分段质数更新策略
- 核心思想：将距离平方划分为若干区间（分带），每个区间对应一个更新除数（周期）。除数取自质数序列，保证更新间隔相对均匀且互质，减少周期性抖动。
- 关键参数：
  - DIVISOR_SEQUENCE：质数序列，含1及多个质数，用于映射不同距离区间的更新周期。
  - 分带步长：distanceSquared / 2048 确定当前区间索引，随后钳制到序列长度范围。
- 行为特性：
  - 近距离：除数小，更新频繁。
  - 远距离：除数大，更新稀疏。
  - 平滑过渡：由于分带与质数序列，切换时不会剧烈跳变。

```mermaid
flowchart TD
Start(["进入shouldUpdate"]) --> Calc["计算dSq = ceil(distanceSquared)"]
Calc --> Index["i = dSq / 2048"]
Index --> Clamp["i = clamp(i, 0, 序列长度-1)"]
Clamp --> Divisor["取DIVISOR_SEQUENCE[i]作为除数"]
Divisor --> Check["tickCount % Divisor == 0 ?"]
Check --> |是| Allow["返回true允许更新"]
Check --> |否| Skip["返回false跳过更新"]
Allow --> End(["结束"])
Skip --> End
```

图表来源
- [BandedPrimeLimiter.java:1-29](file://common/src/main/java/dev/engine_room/flywheel/impl/visual/BandedPrimeLimiter.java#L1-L29)

章节来源
- [BandedPrimeLimiter.java:1-29](file://common/src/main/java/dev/engine_room/flywheel/impl/visual/BandedPrimeLimiter.java#L1-L29)

### NonLimiter 无限制策略
- 行为：shouldUpdate() 恒返回 true，不改变任何状态。
- 用途：调试、基准测试或需要全量更新的场景。

章节来源
- [NonLimiter.java:1-13](file://common/src/main/java/dev/engine_room/flywheel/impl/visual/NonLimiter.java#L1-L13)

### 可视化管理器与上下文注入
- VisualizationManagerImpl.createUpdateLimiter() 根据 FlwConfig.limitUpdates() 决定使用 BandedPrimeLimiter 或 NonLimiter。
- DynamicVisual.ContextImpl 在构造时注入 limiter，供 planFrame() 使用。

章节来源
- [VisualizationManagerImpl.java:144-201](file://common/src/main/java/dev/engine_room/flywheel/impl/visualization/VisualizationManagerImpl.java#L144-L201)
- [DynamicVisual.java:1-44](file://common/src/api/java/dev/engine_room/flywheel/api/visual/DynamicVisual.java#L1-L44)

### 配置与运行时切换
- FlwConfig.limitUpdates()：全局开关，控制是否启用距离限流。
- FlwCommands：提供命令式开关，支持 on/off 切换，并触发重绘以确保生效。

章节来源
- [FlwConfig.java:1-19](file://common/src/main/java/dev/engine_room/flywheel/impl/FlwConfig.java#L1-L19)
- [FlwCommands.java:75-105](file://neoforge/src/main/java/dev/engine_room/flywheel/impl/FlwCommands.java#L75-L105)

## 依赖关系分析
- DistanceUpdateLimiter 被 DynamicVisual.Context 依赖，作为更新决策入口。
- DistanceUpdateLimiterImpl 扩展接口，约束实现类必须提供 tick()。
- BandedPrimeLimiter 与 NonLimiter 均实现 DistanceUpdateLimiterImpl，由 VisualizationManagerImpl 统一创建。
- FlwConfig 影响 VisualizationManagerImpl 的策略选择，FlwCommands 修改配置并触发重绘。

```mermaid
classDiagram
class DistanceUpdateLimiter {
+shouldUpdate(distanceSquared) bool
}
class DistanceUpdateLimiterImpl {
+tick() void
}
class BandedPrimeLimiter {
-tickCount int
+tick() void
+shouldUpdate(distanceSquared) bool
#getUpdateDivisor(distanceSquared) int
}
class NonLimiter {
+tick() void
+shouldUpdate(distanceSquared) bool
}
class DynamicVisual_Context {
+limiter() DistanceUpdateLimiter
}
class VisualizationManagerImpl {
+createUpdateLimiter() DistanceUpdateLimiterImpl
}
class FlwConfig {
+limitUpdates() bool
}
DistanceUpdateLimiter <|-- DistanceUpdateLimiterImpl
DistanceUpdateLimiterImpl <|-- BandedPrimeLimiter
DistanceUpdateLimiterImpl <|-- NonLimiter
DynamicVisual_Context --> DistanceUpdateLimiter : "使用"
VisualizationManagerImpl --> DistanceUpdateLimiterImpl : "创建"
VisualizationManagerImpl --> FlwConfig : "读取配置"
```

图表来源
- [DistanceUpdateLimiter.java:1-18](file://common/src/api/java/dev/engine_room/flywheel/api/visual/DistanceUpdateLimiter.java#L1-L18)
- [DistanceUpdateLimiterImpl.java:1-11](file://common/src/main/java/dev/engine_room/flywheel/impl/visual/DistanceUpdateLimiterImpl.java#L1-L11)
- [BandedPrimeLimiter.java:1-29](file://common/src/main/java/dev/engine_room/flywheel/impl/visual/BandedPrimeLimiter.java#L1-L29)
- [NonLimiter.java:1-13](file://common/src/main/java/dev/engine_room/flywheel/impl/visual/NonLimiter.java#L1-L13)
- [DynamicVisual.java:1-44](file://common/src/api/java/dev/engine_room/flywheel/api/visual/DynamicVisual.java#L1-L44)
- [VisualizationManagerImpl.java:144-201](file://common/src/main/java/dev/engine_room/flywheel/impl/visualization/VisualizationManagerImpl.java#L144-L201)
- [FlwConfig.java:1-19](file://common/src/main/java/dev/engine_room/flywheel/impl/FlwConfig.java#L1-L19)

## 性能考量
- 更新频率与距离的关系：
  - 近距离对象高频更新，保证视觉质量与响应性。
  - 远距离对象低频更新，显著降低 CPU/GPU 压力。
- 分带与质数序列的优势：
  - 分带避免逐帧线性变化带来的抖动。
  - 质数序列提升更新周期的非对齐性，减少批量同步开销。
- 内存与资源管理建议：
  - 对高复杂度几何体与高分辨率纹理，优先在远距离降级（减少顶点数、分辨率）。
  - 利用 limiter 的更新窗口，仅在必要时重建或上传资源，避免每帧分配。
- 渲染性能平衡：
  - 合理设置分带步长（如 2048）与质数序列长度，权衡远近区域的更新密度。
  - 在大规模场景中开启限流，关闭不必要的动画或物理更新。

[本节为通用指导，不直接分析具体文件]

## 故障排查指南
- 现象：远距离对象仍频繁更新
  - 检查 FlwConfig.limitUpdates() 是否为 true。
  - 确认 VisualizationManagerImpl 已创建 BandedPrimeLimiter。
  - 验证 DynamicVisual.Context.limiter() 是否正确注入。
- 现象：近距离对象更新卡顿
  - 评估 BandedPrimeLimiter 的除数序列与分带步长是否过小导致更新过密。
  - 考虑在 Visual 实现中对复杂操作进行节流或异步化。
- 现象：切换开关无效
  - 使用 FlwCommands 的 on/off 后，确保触发了重绘（allChanged）。
  - 确认配置持久化与加载顺序正确。

章节来源
- [FlwConfig.java:1-19](file://common/src/main/java/dev/engine_room/flywheel/impl/FlwConfig.java#L1-L19)
- [VisualizationManagerImpl.java:144-201](file://common/src/main/java/dev/engine_room/flywheel/impl/visualization/VisualizationManagerImpl.java#L144-L201)
- [FlwCommands.java:75-105](file://neoforge/src/main/java/dev/engine_room/flywheel/impl/FlwCommands.java#L75-L105)

## 结论
Flywheel 的距离驱动 LOD 更新机制通过 DistanceUpdateLimiter 抽象与 BandedPrimeLimiter 的具体实现，实现了高效、平滑的更新频率控制。结合可视化管线的上下文注入与配置开关，开发者可在不同距离范围内灵活管理几何体与纹理资源的精度，达到内存与渲染性能的平衡。推荐在生产环境中启用限流，并根据场景规模与硬件能力调优分带与质数序列参数。

[本节为总结，不直接分析具体文件]

## 附录
- 使用示例（概念性说明）：
  - 在 Visual 的 planFrame() 中获取 limiter，计算 distanceSquared，调用 shouldUpdate() 决定是否更新模型或纹理。
  - 对于高成本操作（如重新构建网格、上传纹理），仅在 shouldUpdate() 返回 true 时执行。
  - 结合 FrustumIntersection 进行视锥剔除，进一步减少不必要更新。

[本节为概念性内容，不直接分析具体文件]