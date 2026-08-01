# LOD系统优化

<cite>
**本文引用的文件**   
- [DynamicVisual.java](file://common/src/api/java/dev/engine_room/flywheel/api/visual/DynamicVisual.java)
- [TickableVisual.java](file://common/src/api/java/dev/engine_room/flywheel/api/visual/TickableVisual.java)
- [SimpleDynamicVisual.java](file://common/src/lib/java/dev/engine_room/flywheel/lib/visual/SimpleDynamicVisual.java)
- [SimpleTickableVisual.java](file://common/src/lib/java/dev/engine_room/flywheel/lib/visual/SimpleTickableVisual.java)
- [DistanceUpdateLimiter.java](file://common/src/api/java/dev/engine_room/flywheel/api/visual/DistanceUpdateLimiter.java)
- [DistanceUpdateLimiterImpl.java](file://common/src/main/java/dev/engine_room/flywheel/impl/visual/DistanceUpdateLimiterImpl.java)
- [NonLimiter.java](file://common/src/main/java/dev/engine_room/flywheel/impl/visual/NonLimiter.java)
- [BandedPrimeLimiter.java](file://common/src/main/java/dev/engine_room/flywheel/impl/visual/BandedPrimeLimiter.java)
- [Storage.java](file://common/src/main/java/dev/engine_room/flywheel/impl/visualization/storage/Storage.java)
- [LightUpdatedVisualStorage.java](file://common/src/main/java/dev/engine_room/flywheel/impl/visualization/storage/LightUpdatedVisualStorage.java)
- [VisualManagerImpl.java](file://common/src/main/java/dev/engine_room/flywheel/impl/visualization/VisualManagerImpl.java)
- [Model.java](file://common/src/api/java/dev/engine_room/flywheel/api/model/Model.java)
- [Mesh.java](file://common/src/api/java/dev/engine_room/flywheel/api/model/Mesh.java)
- [DepthPyramid.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/indirect/DepthPyramid.java)
- [downsample_first.glsl](file://common/src/backend/resources/assets/flywheel/flywheel/internal/indirect/downsample_first.glsl)
- [downsample_second.glsl](file://common/src/backend/resources/assets/flywheel/flywheel/internal/indirect/downsample_second.glsl)
- [cull.glsl](file://common/src/backend/resources/assets/flywheel/flywheel/internal/indirect/cull.glsl)
- [draw_command.glsl](file://common/src/backend/resources/assets/flywheel/flywheel/internal/indirect/draw_command.glsl)
- [IndirectDraw.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/indirect/IndirectDraw.java)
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
本文件面向Flywheel中的LOD（细节层次）系统，系统性阐述其设计模式与实现方式，重点围绕DynamicVisual与TickableVisual接口在LOD中的应用，解释不同LOD级别的切换策略、几何体简化算法与纹理降级技术。同时给出动态加载、内存管理与渲染优先级的优化技巧，并提供配置最佳实践、性能调优方法与调试技巧，帮助在实际项目中高效落地LOD。

## 项目结构
Flywheel将“可视化对象”抽象为Visual及其扩展接口，并通过计划（Plan）驱动每帧或每刻的更新。LOD相关的核心位于API层（接口定义）、实现层（调度与存储）、后端层（深度金字塔与剔除）。

```mermaid
graph TB
subgraph "API层"
A["DynamicVisual"]
B["TickableVisual"]
C["DistanceUpdateLimiter"]
D["Model / Mesh"]
end
subgraph "实现层"
E["Storage"]
F["LightUpdatedVisualStorage"]
G["VisualManagerImpl"]
H["BandedPrimeLimiter / NonLimiter"]
end
subgraph "后端层"
I["DepthPyramid"]
J["downsample_first.glsl / downsample_second.glsl"]
K["cull.glsl"]
L["draw_command.glsl"]
M["IndirectDraw"]
end
A --> E
B --> E
C --> H
D --> M
E --> G
F --> G
I --> J
I --> K
M --> L
```

图表来源 
- [DynamicVisual.java:17-43](file://common/src/api/java/dev/engine_room/flywheel/api/visual/DynamicVisual.java#L17-L43)
- [TickableVisual.java:13-33](file://common/src/api/java/dev/engine_room/flywheel/api/visual/TickableVisual.java#L13-L33)
- [DistanceUpdateLimiter.java:1-18](file://common/src/api/java/dev/engine_room/flywheel/api/visual/DistanceUpdateLimiter.java#L1-L18)
- [Model.java:1-35](file://common/src/api/java/dev/engine_room/flywheel/api/model/Model.java#L1-L35)
- [Mesh.java:1-35](file://common/src/api/java/dev/engine_room/flywheel/api/model/Mesh.java#L1-L35)
- [Storage.java:40-51](file://common/src/main/java/dev/engine_room/flywheel/impl/visualization/storage/Storage.java#L40-L51)
- [LightUpdatedVisualStorage.java:38-64](file://common/src/main/java/dev/engine_room/flywheel/impl/visualization/storage/LightUpdatedVisualStorage.java#L38-L64)
- [VisualManagerImpl.java:70-78](file://common/src/main/java/dev/engine_room/flywheel/impl/visualization/VisualManagerImpl.java#L70-L78)
- [DepthPyramid.java:80-115](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/indirect/DepthPyramid.java#L80-L115)
- [downsample_first.glsl:1-42](file://common/src/backend/resources/assets/flywheel/flywheel/internal/indirect/downsample_first.glsl#L1-L42)
- [downsample_second.glsl:1-33](file://common/src/backend/resources/assets/flywheel/flywheel/internal/indirect/downsample_second.glsl#L1-L33)
- [cull.glsl:97-138](file://common/src/backend/resources/assets/flywheel/flywheel/internal/indirect/cull.glsl#L97-L138)
- [draw_command.glsl:1-13](file://common/src/backend/resources/assets/flywheel/flywheel/internal/indirect/draw_command.glsl#L1-L13)
- [IndirectDraw.java:46-80](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/indirect/IndirectDraw.java#L46-L80)

章节来源
- [DynamicVisual.java:17-43](file://common/src/api/java/dev/engine_room/flywheel/api/visual/DynamicVisual.java#L17-L43)
- [TickableVisual.java:13-33](file://common/src/api/java/dev/engine_room/flywheel/api/visual/TickableVisual.java#L13-L33)
- [Storage.java:40-51](file://common/src/main/java/dev/engine_room/flywheel/impl/visualization/storage/Storage.java#L40-L51)
- [VisualManagerImpl.java:70-78](file://common/src/main/java/dev/engine_room/flywheel/impl/visualization/VisualManagerImpl.java#L70-L78)

## 核心组件
- DynamicVisual：每帧可并行执行的更新计划，提供相机、视锥、部分刻度与距离更新限制器上下文，适合GPU动画为主、CPU侧轻量更新的场景。
- TickableVisual：每刻执行一次更新计划，适合更重或CPU驱动的动画与状态变更。
- DistanceUpdateLimiter：基于对象到相机距离的更新频率限制器，支持按距离分带降频更新，是LOD中“更新级”的关键机制。
- Storage：集中管理各类Visual实例，组装framePlan与tickPlan，并处理光照更新等跨对象事件。
- VisualManagerImpl：对外暴露framePlan与tickPlan入口，串联队列处理与Storage的计划。
- DepthPyramid与GLSL下采样：构建深度金字塔用于快速遮挡剔除，间接影响可见性与LOD选择。
- Model/Mesh：模型与网格抽象，包含包围球信息，便于距离与裁剪计算。

章节来源
- [DynamicVisual.java:17-43](file://common/src/api/java/dev/engine_room/flywheel/api/visual/DynamicVisual.java#L17-L43)
- [TickableVisual.java:13-33](file://common/src/api/java/dev/engine_room/flywheel/api/visual/TickableVisual.java#L13-L33)
- [DistanceUpdateLimiter.java:1-18](file://common/src/api/java/dev/engine_room/flywheel/api/visual/DistanceUpdateLimiter.java#L1-L18)
- [Storage.java:40-51](file://common/src/main/java/dev/engine_room/flywheel/impl/visualization/storage/Storage.java#L40-L51)
- [VisualManagerImpl.java:70-78](file://common/src/main/java/dev/engine_room/flywheel/impl/visualization/VisualManagerImpl.java#L70-L78)
- [DepthPyramid.java:80-115](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/indirect/DepthPyramid.java#L80-L115)
- [Model.java:1-35](file://common/src/api/java/dev/engine_room/flywheel/api/model/Model.java#L1-L35)
- [Mesh.java:1-35](file://common/src/api/java/dev/engine_room/flywheel/api/model/Mesh.java#L1-L35)

## 架构总览
下图展示了从高层接口到底层渲染命令的调用链，以及LOD相关的数据流（距离限制、可见性、绘制命令生成）。

```mermaid
sequenceDiagram
participant VM as "VisualManagerImpl"
participant ST as "Storage"
participant LV as "LightUpdatedVisualStorage"
participant DL as "DistanceUpdateLimiter"
participant DP as "DepthPyramid"
participant GLSL as "GLSL(下采样/剔除)"
participant ID as "IndirectDraw"
VM->>VM : framePlan(ctx)
VM->>ST : storage.framePlan()
ST-->>VM : Plan<DynamicVisual.Context>
VM->>ST : tickPlan(ctx)
ST->>LV : plan()
LV-->>ST : 并行更新光照
ST->>DL : shouldUpdate(distanceSquared)
alt 需要更新
ST->>ST : 执行beginFrame/tick
ST->>DP : 构建/更新深度金字塔
DP->>GLSL : downsample_first/second
GLSL-->>DP : 深度金字塔数据
DP->>GLSL : cull.glsl 遮挡剔除
GLSL-->>ID : 生成绘制命令
ID-->>VM : 提交渲染
else 跳过更新
ST-->>VM : 直接返回
end
```

图表来源 
- [VisualManagerImpl.java:70-78](file://common/src/main/java/dev/engine_room/flywheel/impl/visualization/VisualManagerImpl.java#L70-L78)
- [Storage.java:40-51](file://common/src/main/java/dev/engine_room/flywheel/impl/visualization/storage/Storage.java#L40-L51)
- [LightUpdatedVisualStorage.java:38-64](file://common/src/main/java/dev/engine_room/flywheel/impl/visualization/storage/LightUpdatedVisualStorage.java#L38-L64)
- [DepthPyramid.java:80-115](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/indirect/DepthPyramid.java#L80-L115)
- [downsample_first.glsl:1-42](file://common/src/backend/resources/assets/flywheel/flywheel/internal/indirect/downsample_first.glsl#L1-L42)
- [downsample_second.glsl:1-33](file://common/src/backend/resources/assets/flywheel/flywheel/internal/indirect/downsample_second.glsl#L1-L33)
- [cull.glsl:97-138](file://common/src/backend/resources/assets/flywheel/flywheel/internal/indirect/cull.glsl#L97-L138)
- [IndirectDraw.java:46-80](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/indirect/IndirectDraw.java#L46-L80)

## 详细组件分析

### DynamicVisual与TickableVisual在LOD中的应用
- DynamicVisual.planFrame提供每帧上下文（相机、视锥、partialTick、距离限制器），可在其中根据距离阈值决定LOD级别、触发几何体替换或纹理降级。
- TickableVisual.planTick适合在逻辑刻上准备LOD切换所需的状态（如距离统计、缓存LOD资源、异步加载）。
- SimpleDynamicVisual与SimpleTickableVisual通过默认plan封装简化实现，降低样板代码。

```mermaid
classDiagram
class DynamicVisual {
+planFrame() Plan~Context~
+interface Context { camera(), frustum(), partialTick(), limiter() }
}
class TickableVisual {
+planTick() Plan~Context~
+interface Context {}
}
class SimpleDynamicVisual {
+beginFrame(ctx) void
+planFrame() Plan~Context~
}
class SimpleTickableVisual {
+tick(ctx) void
+planTick() Plan~Context~
}
class DistanceUpdateLimiter {
+shouldUpdate(distanceSquared) bool
}
class BandedPrimeLimiter {
-DIVISOR_SEQUENCE int[]
-tickCount int
+tick() void
+shouldUpdate(distanceSquared) bool
#getUpdateDivisor(distanceSquared) int
}
class NonLimiter {
+tick() void
+shouldUpdate(distanceSquared) bool
}
SimpleDynamicVisual --|> DynamicVisual
SimpleTickableVisual --|> TickableVisual
BandedPrimeLimiter ..|> DistanceUpdateLimiter
NonLimiter ..|> DistanceUpdateLimiter
```

图表来源 
- [DynamicVisual.java:17-43](file://common/src/api/java/dev/engine_room/flywheel/api/visual/DynamicVisual.java#L17-L43)
- [TickableVisual.java:13-33](file://common/src/api/java/dev/engine_room/flywheel/api/visual/TickableVisual.java#L13-L33)
- [SimpleDynamicVisual.java:9-26](file://common/src/lib/java/dev/engine_room/flywheel/lib/visual/SimpleDynamicVisual.java#L9-L26)
- [SimpleTickableVisual.java:9-27](file://common/src/lib/java/dev/engine_room/flywheel/lib/visual/SimpleTickableVisual.java#L9-L27)
- [DistanceUpdateLimiter.java:1-18](file://common/src/api/java/dev/engine_room/flywheel/api/visual/DistanceUpdateLimiter.java#L1-L18)
- [BandedPrimeLimiter.java:1-29](file://common/src/main/java/dev/engine_room/flywheel/impl/visual/BandedPrimeLimiter.java#L1-L29)
- [NonLimiter.java:1-12](file://common/src/main/java/dev/engine_room/flywheel/impl/visual/NonLimiter.java#L1-L12)

章节来源
- [DynamicVisual.java:17-43](file://common/src/api/java/dev/engine_room/flywheel/api/visual/DynamicVisual.java#L17-L43)
- [TickableVisual.java:13-33](file://common/src/api/java/dev/engine_room/flywheel/api/visual/TickableVisual.java#L13-L33)
- [SimpleDynamicVisual.java:9-26](file://common/src/lib/java/dev/engine_room/flywheel/lib/visual/SimpleDynamicVisual.java#L9-L26)
- [SimpleTickableVisual.java:9-27](file://common/src/lib/java/dev/engine_room/flywheel/lib/visual/SimpleTickableVisual.java#L9-L27)

### 距离更新限制器与LOD更新频率
- DistanceUpdateLimiter根据距离平方决定是否更新，避免远端对象频繁计算。
- BandedPrimeLimiter使用分段质数除数序列，随距离增加降低更新频率，减少CPU开销。
- NonLimiter始终允许更新，适用于近处关键对象。

```mermaid
flowchart TD
Start(["进入shouldUpdate"]) --> Calc["计算distanceSquared"]
Calc --> Band{"距离分带索引"}
Band --> |近| Div1["除数=1"]
Band --> |中| Div2["除数=质数序列中段"]
Band --> |远| DivN["除数=质数序列后段"]
Div1 --> Check["tickCount % 除数 == 0?"]
Div2 --> Check
DivN --> Check
Check --> |是| Allow["允许更新"]
Check --> |否| Skip["跳过更新"]
Allow --> End(["返回true"])
Skip --> End
```

图表来源 
- [BandedPrimeLimiter.java:1-29](file://common/src/main/java/dev/engine_room/flywheel/impl/visual/BandedPrimeLimiter.java#L1-L29)
- [NonLimiter.java:1-12](file://common/src/main/java/dev/engine_room/flywheel/impl/visual/NonLimiter.java#L1-L12)
- [DistanceUpdateLimiter.java:1-18](file://common/src/api/java/dev/engine_room/flywheel/api/visual/DistanceUpdateLimiter.java#L1-L18)

章节来源
- [BandedPrimeLimiter.java:1-29](file://common/src/main/java/dev/engine_room/flywheel/impl/visual/BandedPrimeLimiter.java#L1-L29)
- [NonLimiter.java:1-12](file://common/src/main/java/dev/engine_room/flywheel/impl/visual/NonLimiter.java#L1-L12)

### 可视化管理与计划编排
- Storage负责注册、移除Visual，并在framePlan与tickPlan中批量执行更新。
- LightUpdatedVisualStorage对区块更新进行同步与并行分发，确保光照变化及时传播。
- VisualManagerImpl统一入口，先处理队列再委托Storage执行具体计划。

```mermaid
sequenceDiagram
participant VM as "VisualManagerImpl"
participant ST as "Storage"
participant LV as "LightUpdatedVisualStorage"
VM->>VM : processQueue(ctx, partialTick)
VM->>ST : framePlan()/tickPlan()
ST->>ST : 遍历simpleDynamic/simpleTickable
ST->>LV : plan() 并行更新光照
LV-->>ST : 完成回调
ST-->>VM : 返回计划结果
```

图表来源 
- [VisualManagerImpl.java:70-78](file://common/src/main/java/dev/engine_room/flywheel/impl/visualization/VisualManagerImpl.java#L70-L78)
- [Storage.java:40-51](file://common/src/main/java/dev/engine_room/flywheel/impl/visualization/storage/Storage.java#L40-L51)
- [LightUpdatedVisualStorage.java:38-64](file://common/src/main/java/dev/engine_room/flywheel/impl/visualization/storage/LightUpdatedVisualStorage.java#L38-L64)

章节来源
- [Storage.java:40-51](file://common/src/main/java/dev/engine_room/flywheel/impl/visualization/storage/Storage.java#L40-L51)
- [LightUpdatedVisualStorage.java:38-64](file://common/src/main/java/dev/engine_room/flywheel/impl/visualization/storage/LightUpdatedVisualStorage.java#L38-L64)
- [VisualManagerImpl.java:70-78](file://common/src/main/java/dev/engine_room/flywheel/impl/visualization/VisualManagerImpl.java#L70-L78)

### 深度金字塔与遮挡剔除（影响LOD可见性）
- DepthPyramid创建多级深度纹理，GLSL两阶段下采样构建金字塔。
- cull.glsl利用金字塔进行保守遮挡判断，减少不可见对象的绘制与后续LOD计算。

```mermaid
flowchart TD
A["原始深度缓冲"] --> B["downsample_first.glsl<br/>Mip0构建"]
B --> C["downsample_second.glsl<br/>Mip1..MipN构建"]
C --> D["cull.glsl<br/>AABB投影+金字塔查询"]
D --> E["isVisible布尔值"]
```

图表来源 
- [DepthPyramid.java:80-115](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/indirect/DepthPyramid.java#L80-L115)
- [downsample_first.glsl:1-42](file://common/src/backend/resources/assets/flywheel/flywheel/internal/indirect/downsample_first.glsl#L1-L42)
- [downsample_second.glsl:1-33](file://common/src/backend/resources/assets/flywheel/flywheel/internal/indirect/downsample_second.glsl#L1-L33)
- [cull.glsl:97-138](file://common/src/backend/resources/assets/flywheel/flywheel/internal/indirect/cull.glsl#L97-L138)

章节来源
- [DepthPyramid.java:80-115](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/indirect/DepthPyramid.java#L80-L115)
- [downsample_first.glsl:1-42](file://common/src/backend/resources/assets/flywheel/flywheel/internal/indirect/downsample_first.glsl#L1-L42)
- [downsample_second.glsl:1-33](file://common/src/backend/resources/assets/flywheel/flywheel/internal/indirect/downsample_second.glsl#L1-L33)
- [cull.glsl:97-138](file://common/src/backend/resources/assets/flywheel/flywheel/internal/indirect/cull.glsl#L97-L138)

### 绘制命令与LOD选择
- IndirectWrite将网格索引计数、基顶点、实例偏移、模型索引、矩阵索引、材质属性打包为绘制命令。
- draw_command.glsl定义命令结构，供GPU侧批量处理。
- LOD可通过切换modelIndex/matrixIndex或mesh索引来改变几何体与变换。

```mermaid
classDiagram
class IndirectDraw {
+write(ptr) void
+writeWithOverrides(ptr, instanceIndex, material) void
+mesh() PooledMesh
+bias() int
+indexOfMeshInModel() int
}
class DrawCommand {
+indexCount uint
+instanceCount uint
+firstIndex uint
+vertexOffset uint
+baseInstance uint
+modelIndex uint
+matrixIndex uint
+packedFogAndCutout uint
+packedMaterialProperties uint
}
IndirectDraw --> DrawCommand : "写入字段"
```

图表来源 
- [IndirectDraw.java:46-80](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/indirect/IndirectDraw.java#L46-L80)
- [draw_command.glsl:1-13](file://common/src/backend/resources/assets/flywheel/flywheel/internal/indirect/draw_command.glsl#L1-L13)

章节来源
- [IndirectDraw.java:46-80](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/indirect/IndirectDraw.java#L46-L80)
- [draw_command.glsl:1-13](file://common/src/backend/resources/assets/flywheel/flywheel/internal/indirect/draw_command.glsl#L1-L13)

## 依赖关系分析
- API层接口松耦合，实现层通过Storage聚合多种Visual类型，避免强依赖。
- DistanceUpdateLimiter作为可选策略注入，便于在不同场景切换更新频率。
- 后端深度金字塔与GLSL管线独立于Java层，通过参数与缓冲区交互。

```mermaid
graph LR
API_DV["DynamicVisual"] --> IMPL_ST["Storage"]
API_TV["TickableVisual"] --> IMPL_ST
API_LIM["DistanceUpdateLimiter"] --> IMPL_BPL["BandedPrimeLimiter"]
IMPL_ST --> IMPL_VM["VisualManagerImpl"]
IMPL_VM --> BACK_DP["DepthPyramid"]
BACK_DP --> GLSL_DS["downsample_*.glsl"]
GLSL_DS --> GLSL_CULL["cull.glsl"]
IMPL_ID["IndirectDraw"] --> GLSL_CMD["draw_command.glsl"]
```

图表来源 
- [DynamicVisual.java:17-43](file://common/src/api/java/dev/engine_room/flywheel/api/visual/DynamicVisual.java#L17-L43)
- [TickableVisual.java:13-33](file://common/src/api/java/dev/engine_room/flywheel/api/visual/TickableVisual.java#L13-L33)
- [Storage.java:40-51](file://common/src/main/java/dev/engine_room/flywheel/impl/visualization/storage/Storage.java#L40-L51)
- [VisualManagerImpl.java:70-78](file://common/src/main/java/dev/engine_room/flywheel/impl/visualization/VisualManagerImpl.java#L70-L78)
- [DepthPyramid.java:80-115](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/indirect/DepthPyramid.java#L80-L115)
- [downsample_first.glsl:1-42](file://common/src/backend/resources/assets/flywheel/flywheel/internal/indirect/downsample_first.glsl#L1-L42)
- [downsample_second.glsl:1-33](file://common/src/backend/resources/assets/flywheel/flywheel/internal/indirect/downsample_second.glsl#L1-L33)
- [cull.glsl:97-138](file://common/src/backend/resources/assets/flywheel/flywheel/internal/indirect/cull.glsl#L97-L138)
- [IndirectDraw.java:46-80](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/indirect/IndirectDraw.java#L46-L80)
- [draw_command.glsl:1-13](file://common/src/backend/resources/assets/flywheel/flywheel/internal/indirect/draw_command.glsl#L1-L13)

章节来源
- [Storage.java:40-51](file://common/src/main/java/dev/engine_room/flywheel/impl/visualization/storage/Storage.java#L40-L51)
- [VisualManagerImpl.java:70-78](file://common/src/main/java/dev/engine_room/flywheel/impl/visualization/VisualManagerImpl.java#L70-L78)

## 性能考量
- 更新频率控制：使用BandedPrimeLimiter按距离分带降频，显著降低远端对象CPU负载；近处关键对象可用NonLimiter保证响应性。
- 可见性优化：深度金字塔与cull剔除减少无效绘制，从而降低LOD切换与渲染压力。
- 几何体简化：在DynamicVisual.planFrame中依据距离阈值切换Model/Mesh，或使用同一Model的不同ConfiguredMesh组合。
- 纹理降级：结合材质与纹理绑定，在LOD较低时切换到更低分辨率纹理或简化着色路径。
- 动态加载：在TickableVisual.planTick中预取下一LOD资源，避免帧内阻塞。
- 内存管理：及时remove Visual并释放资源，避免泄漏；复用Instancer与Instance以减少分配。
- 渲染优先级：通过排序与分组（如按材质/模型）减少状态切换，提升批处理效率。

[本节为通用指导，不直接分析具体文件]

## 故障排查指南
- 若LOD切换卡顿：检查是否在planFrame中进行昂贵操作；将耗时任务移至planTick或后台线程。
- 若远端对象抖动：调整BandedPrimeLimiter的分带阈值与除数序列，避免频繁跨越阈值。
- 若遮挡剔除异常：确认深度金字塔尺寸与mip层级设置正确，检查downsample流程是否完整。
- 若绘制命令错误：核对IndirectDraw写入字段顺序与大小，确保draw_command.glsl结构与C++/GL一致。
- 若光照更新延迟：查看LightUpdatedVisualStorage的同步与并发分发是否正确，确认区块更新标记清理。

章节来源
- [LightUpdatedVisualStorage.java:38-64](file://common/src/main/java/dev/engine_room/flywheel/impl/visualization/storage/LightUpdatedVisualStorage.java#L38-L64)
- [DepthPyramid.java:80-115](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/indirect/DepthPyramid.java#L80-L115)
- [IndirectDraw.java:46-80](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/indirect/IndirectDraw.java#L46-L80)

## 结论
Flywheel的LOD体系以DynamicVisual与TickableVisual为核心，配合DistanceUpdateLimiter实现按距离的更新频率控制，借助深度金字塔与GLSL剔除降低无效渲染。通过合理的几何体简化、纹理降级、动态加载与内存管理，可在大规模场景中保持高帧率与稳定体验。建议在实践中结合项目需求定制LOD阈值与更新策略，并利用调试工具定位瓶颈。

[本节为总结，不直接分析具体文件]

## 附录
- LOD配置最佳实践
  - 近距：高质量几何体+高分辨率纹理+高频更新（NonLimiter或较小除数）。
  - 中距：中等几何体+中等纹理+分带降频（BandedPrimeLimiter中段除数）。
  - 远距：低多边形+低分辨率纹理+低频更新（大除数或跳过更新）。
- 性能调优方法
  - 使用可视化工具观察深度金字塔与剔除结果。
  - 监控planFrame与planTick耗时，分离CPU与GPU工作。
  - 合并材质与模型批次，减少状态切换。
- 实际案例参考
  - 角色LOD：近距骨骼动画在planFrame更新，远距仅播放简单循环。
  - 建筑LOD：近距保留复杂材质与法线贴图，远距切换至简化UV与单色材质。
  - 植被LOD：近距全量实例化，远距合并为更少实例或使用 billboard。

[本节为概念性内容，不直接分析具体文件]