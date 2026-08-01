# Indirect后端

<cite>
**本文引用的文件**   
- [IndirectPrograms.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/compile/IndirectPrograms.java)
- [IndirectDrawManager.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/indirect/IndirectDrawManager.java)
- [IndirectCullingGroup.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/indirect/IndirectCullingGroup.java)
- [IndirectInstancer.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/indirect/IndirectInstancer.java)
- [IndirectBuffers.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/indirect/IndirectBuffers.java)
- [BufferBindings.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/indirect/BufferBindings.java)
- [DepthPyramid.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/indirect/DepthPyramid.java)
- [ObjectStorage.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/indirect/ObjectStorage.java)
- [GlCompat.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/gl/GlCompat.java)
- [cull.glsl](file://common/src/backend/resources/assets/flywheel/flywheel/internal/indirect/cull.glsl)
- [draw_command.glsl](file://common/src/backend/resources/assets/flywheel/flywheel/internal/indirect/draw_command.glsl)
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
10. [附录：配置、调试与最佳实践](#附录配置调试与最佳实践)

## 简介
本技术文档聚焦于Flywheel的Indirect后端，系统性阐述其间接渲染管线与GPU端剔除实现。内容涵盖计算着色器剔除算法、Draw Indirect命令生成、GPU视锥与深度金字塔剔除、IndirectDrawManager的工作流程（实例筛选、命令缓冲与渲染调度）、以及IndirectPrograms的计算着色器组织方式。同时给出Intel显卡的特殊处理策略、配置参数、调试工具与性能优化建议，并提供使用示例与最佳实践。

## 项目结构
Indirect后端由“程序编译期”和“运行时引擎期”两部分组成：
- 程序编译期：IndirectPrograms负责加载并编译各类计算着色器与绘制管线，包括剔除、应用、下采样等。
- 运行时引擎期：IndirectDrawManager协调各分组与缓冲区，执行剔除、命令生成与多批次绘制；IndirectCullingGroup按材质/可见性排序并批量提交；IndirectInstancer管理实例页式存储与合并；IndirectBuffers统一绑定SSBO；DepthPyramid构建深度金字塔用于GPU端深度剔除；ObjectStorage维护对象页与描述符。

```mermaid
graph TB
subgraph "编译期"
IP["IndirectPrograms"]
CULL["cull.glsl"]
UTIL["apply/scatter/downsample*.glsl"]
end
subgraph "运行期"
IDM["IndirectDrawManager"]
ICG["IndirectCullingGroup"]
II["IndirectInstancer"]
IB["IndirectBuffers"]
DP["DepthPyramid"]
OS["ObjectStorage"]
end
IP --> IDM
CULL --> ICG
UTIL --> IDM
IDM --> ICG
ICG --> II
ICG --> IB
IDM --> DP
II --> OS
```

图表来源
- [IndirectPrograms.java:85-98](file://common/src/backend/java/dev/engine_room/flywheel/backend/compile/IndirectPrograms.java#L85-L98)
- [IndirectDrawManager.java:86-194](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/indirect/IndirectDrawManager.java#L86-L194)
- [IndirectCullingGroup.java:113-124](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/indirect/IndirectCullingGroup.java#L113-L124)
- [DepthPyramid.java:26-66](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/indirect/DepthPyramid.java#L26-L66)
- [ObjectStorage.java:36-45](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/indirect/ObjectStorage.java#L36-L45)

章节来源
- [IndirectPrograms.java:85-98](file://common/src/backend/java/dev/engine_room/flywheel/backend/compile/IndirectPrograms.java#L85-L98)
- [IndirectDrawManager.java:86-194](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/indirect/IndirectDrawManager.java#L86-L194)

## 核心组件
- IndirectPrograms：集中管理剔除与应用着色器、OIT相关程序与通用工具着色器的编译与获取。
- IndirectDrawManager：渲染主循环编排，包含数据上传、深度金字塔生成、计算剔除、命令应用、透明OIT链与最终绘制。
- IndirectCullingGroup：按实例类型分组，负责实例/模型/命令上传、排序、调用计算着色器进行剔除与应用、提交绘制。
- IndirectInstancer：线程安全的页式实例存储，支持增量更新、页面合并、映射到GPU对象存储。
- IndirectBuffers：统一的多SSBO绑定块，提供不同阶段的绑定接口。
- DepthPyramid：基于主深度缓冲生成多级下采样的深度金字塔纹理，供GPU端快速遮挡剔除。
- ObjectStorage：对象页分配与描述符管理，将CPU侧页映射到GPU侧连续内存。

章节来源
- [IndirectPrograms.java:103-129](file://common/src/backend/java/dev/engine_room/flywheel/backend/compile/IndirectPrograms.java#L103-L129)
- [IndirectDrawManager.java:86-194](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/indirect/IndirectDrawManager.java#L86-L194)
- [IndirectCullingGroup.java:92-124](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/indirect/IndirectCullingGroup.java#L92-L124)
- [IndirectInstancer.java:287-324](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/indirect/IndirectInstancer.java#L287-L324)
- [IndirectBuffers.java:99-115](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/indirect/IndirectBuffers.java#L99-L115)
- [DepthPyramid.java:26-66](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/indirect/DepthPyramid.java#L26-L66)
- [ObjectStorage.java:84-96](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/indirect/ObjectStorage.java#L84-L96)

## 架构总览
Indirect后端的渲染流程分为四个阶段：
1. 数据准备：上传实例、模型与命令，更新对象存储描述符。
2. GPU剔除：通过计算着色器对每个实例执行视锥与深度金字塔剔除，输出可见实例索引序列。
3. 命令应用：根据可见实例数量回填Draw Indirect命令中的instanceCount，并生成MultiDraw区间。
4. 绘制：按材质与透明度分类，提交Solid与OIT透明链，最终合成。

```mermaid
sequenceDiagram
participant CPU as "CPU(IndirectDrawManager)"
participant Comp as "计算着色器(cull.glsl)"
participant Buff as "IndirectBuffers(SSBO)"
participant App as "应用着色器(apply.glsl)"
participant GL as "OpenGL驱动"
CPU->>Buff : 上传实例/模型/命令
CPU->>Comp : 绑定矩阵/深度金字塔, 分发计算
Comp-->>Buff : 写入可见实例索引
CPU->>App : 分发应用着色器
App-->>Buff : 回填instanceCount
CPU->>GL : glMultiDrawElementsIndirect / glDrawElementsIndirect
```

图表来源
- [IndirectDrawManager.java:117-152](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/indirect/IndirectDrawManager.java#L117-L152)
- [IndirectCullingGroup.java:113-124](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/indirect/IndirectCullingGroup.java#L113-L124)
- [cull.glsl:123-146](file://common/src/backend/resources/assets/flywheel/flywheel/internal/indirect/cull.glsl#L123-L146)

## 详细组件分析

### IndirectDrawManager工作流程
- 帧开始：清理空分组、刷新网格池、回收暂存缓冲。
- 数据上传：Light/Matrix/Instance/Model/Draw全部通过StagingBuffer异步上传。
- 深度金字塔：从主渲染目标深度缓冲生成多级下采样纹理。
- 计算剔除：为每个分组分发cull计算着色器，写入可见实例索引。
- 命令应用：分发apply着色器，回填instanceCount。
- 绘制：绑定VAO与Uniforms，按组提交Solid与OIT透明链。

```mermaid
flowchart TD
Start(["帧开始"]) --> Flush["清理空分组/刷新网格池"]
Flush --> Upload["上传Light/Matrix/Instance/Model/Draw"]
Upload --> GenDP["生成深度金字塔"]
GenDP --> Cull["分发cull计算着色器"]
Cull --> Apply["分发apply着色器"]
Apply --> DrawSolid["提交Solid绘制"]
DrawSolid --> CheckOIT{"是否有透明绘制?"}
CheckOIT --> |是| OIT["执行OIT三阶段+合成"]
CheckOIT --> |否| End(["帧结束"])
OIT --> End
```

图表来源
- [IndirectDrawManager.java:86-194](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/indirect/IndirectDrawManager.java#L86-L194)

章节来源
- [IndirectDrawManager.java:86-194](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/indirect/IndirectDrawManager.java#L86-L194)

### IndirectCullingGroup：实例筛选、命令缓冲与渲染调度
- 实例筛选：upload时更新实例计数与模型映射，按需排序Draw列表，生成MultiDraw区间。
- 命令缓冲：writeCommands写入MeshDrawCommand结构，包含索引计数、偏移、baseInstance、模型/矩阵索引与材质打包信息。
- 渲染调度：submitSolid按材质切换程序并提交MultiDraw；submitTransparent按OIT模式提交透明绘制。

```mermaid
classDiagram
class IndirectCullingGroup {
+flushInstancers() bool
+upload(staging) void
+dispatchCull() void
+dispatchApply() void
+submitSolid() void
+submitTransparent(oit) void
-sortDraws() void
-writeModels(ptr) void
-writeCommands(ptr) void
}
class IndirectInstancer {
+update(modelIndex, baseInstance) void
+writeModel(ptr) void
+uploadInstances(staging, vbo) void
}
class IndirectBuffers {
+bindForCull() void
+bindForApply() void
+bindForDraw() void
}
IndirectCullingGroup --> IndirectInstancer : "管理"
IndirectCullingGroup --> IndirectBuffers : "绑定SSBO"
```

图表来源
- [IndirectCullingGroup.java:92-124](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/indirect/IndirectCullingGroup.java#L92-L124)
- [IndirectCullingGroup.java:176-228](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/indirect/IndirectCullingGroup.java#L176-L228)
- [IndirectBuffers.java:99-115](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/indirect/IndirectBuffers.java#L99-L115)

章节来源
- [IndirectCullingGroup.java:92-124](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/indirect/IndirectCullingGroup.java#L92-L124)
- [IndirectCullingGroup.java:176-228](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/indirect/IndirectCullingGroup.java#L176-L228)

### IndirectInstancer：页式实例存储与合并
- 页式管理：每个Instancer维护多个InstancePage，每页固定容量，使用原子位图跟踪有效性。
- 并发安全：add/takeFrom使用CAS保证多线程插入与合并的正确性。
- 增量上传：contentsChanged与validityChanged分别标记内容变化与有效性变化，仅上传必要页。
- 模型写入：writeModel输出基础实例索引、矩阵索引与包围球，供GPU剔除使用。

```mermaid
flowchart TD
A["添加实例"] --> B{"页是否已满?"}
B --> |否| C["写入实例/句柄, 设置有效位"]
B --> |是| D["扩展页数组或尝试合并"]
C --> E["标记contentsChanged/validityChanged"]
D --> F["takeFrom合并空位"]
F --> G["更新位集与计数"]
E --> H["uploadInstances按需上传"]
G --> H
```

图表来源
- [IndirectInstancer.java:114-152](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/indirect/IndirectInstancer.java#L114-L152)
- [IndirectInstancer.java:214-276](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/indirect/IndirectInstancer.java#L214-L276)
- [IndirectInstancer.java:326-375](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/indirect/IndirectInstancer.java#L326-L375)

章节来源
- [IndirectInstancer.java:114-152](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/indirect/IndirectInstancer.java#L114-L152)
- [IndirectInstancer.java:214-276](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/indirect/IndirectInstancer.java#L214-L276)
- [IndirectInstancer.java:326-375](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/indirect/IndirectInstancer.java#L326-L375)

### IndirectBuffers与BufferBindings：SSBO多绑定
- 多绑定块：单块内存包含buffers/handles/offsets/sizes三段，按binding点批量绑定。
- 阶段绑定：bindForCull/bindForApply/bindForDraw分别暴露所需SSBO集合。
- 增长因子：draw/model/drawInstanceIndex采用不同增长因子减少重分配。

章节来源
- [IndirectBuffers.java:70-97](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/indirect/IndirectBuffers.java#L70-L97)
- [BufferBindings.java:4-12](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/indirect/BufferBindings.java#L4-L12)

### DepthPyramid：GPU端深度金字塔生成
- 生成流程：读取主渲染目标深度缓冲，创建多级R32F纹理，先一次下采样，再分块迭代生成更高mip级别。
- 屏障同步：在图像读写与纹理采样之间插入合适的内存屏障。
- 绑定接口：bindForCull将金字塔纹理绑定至T0供剔除着色器采样。

章节来源
- [DepthPyramid.java:26-66](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/indirect/DepthPyramid.java#L26-L66)
- [DepthPyramid.java:68-71](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/indirect/DepthPyramid.java#L68-L71)

### ObjectStorage：对象页与描述符
- 页大小：PAGE_SIZE=32，便于GPU端位图操作。
- 描述符：每页两个uint（modelIndex与validBits），CPU侧维护changedFrames以增量上传。
- 映射：Mapping将逻辑页索引映射到实际GPU页号，支持洞洞化与扩容/收缩。

章节来源
- [ObjectStorage.java:11-45](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/indirect/ObjectStorage.java#L11-L45)
- [ObjectStorage.java:84-96](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/indirect/ObjectStorage.java#L84-L96)
- [ObjectStorage.java:119-170](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/indirect/ObjectStorage.java#L119-L170)

### IndirectPrograms：计算着色器组织
- 剔除编译器：按InstanceType动态命名，注入子组大小宏，链接cull.glsl与API实现。
- 工具编译器：直接按资源位置编译apply/scatter/downsample等计算着色器。
- 管线编译器：为Indirect绘制管线生成顶点/片段程序，支持OIT模式。

章节来源
- [IndirectPrograms.java:103-129](file://common/src/backend/java/dev/engine_room/flywheel/backend/compile/IndirectPrograms.java#L103-L129)
- [IndirectPrograms.java:154-176](file://common/src/backend/java/dev/engine_room/flywheel/backend/compile/IndirectPrograms.java#L154-L176)

## 依赖关系分析
- IndirectDrawManager依赖IndirectPrograms、IndirectCullingGroup、DepthPyramid、Light/Matrix缓冲与OIT帧缓冲。
- IndirectCullingGroup依赖IndirectInstancer、IndirectBuffers与IndirectPrograms。
- IndirectInstancer依赖ObjectStorage与StagingBuffer。
- GlCompat提供驱动检测、MDI兼容与子组大小计算。

```mermaid
graph LR
IDM["IndirectDrawManager"] --> ICG["IndirectCullingGroup"]
IDM --> DP["DepthPyramid"]
IDM --> IP["IndirectPrograms"]
ICG --> II["IndirectInstancer"]
ICG --> IB["IndirectBuffers"]
II --> OS["ObjectStorage"]
IDM --> GC["GlCompat"]
```

图表来源
- [IndirectDrawManager.java:42-71](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/indirect/IndirectDrawManager.java#L42-L71)
- [IndirectCullingGroup.java:35-58](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/indirect/IndirectCullingGroup.java#L35-L58)
- [GlCompat.java:89-104](file://common/src/backend/java/dev/engine_room/flywheel/backend/gl/GlCompat.java#L89-L104)

章节来源
- [IndirectDrawManager.java:42-71](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/indirect/IndirectDrawManager.java#L42-L71)
- [IndirectCullingGroup.java:35-58](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/indirect/IndirectCullingGroup.java#L35-L58)
- [GlCompat.java:89-104](file://common/src/backend/java/dev/engine_room/flywheel/backend/gl/GlCompat.java#L89-L104)

## 性能考量
- 计算着色器剔除：利用向量化球体视锥测试与深度金字塔采样，显著降低CPU端剔除开销。
- 多批次绘制：按材质与透明度分组，减少状态切换；使用glMultiDrawElementsIndirect提升吞吐。
- 增量上传：仅上传变化的实例页与描述符，避免全量拷贝。
- 页面合并：将稀疏页合并以减少碎片与提升缓存局部性。
- Intel特殊处理：当检测到Intel驱动时，禁用MDI改用连续的glDrawElementsIndirect以避免渲染异常。

章节来源
- [cull.glsl:38-43](file://common/src/backend/resources/assets/flywheel/flywheel/internal/indirect/cull.glsl#L38-L43)
- [GlCompat.java:89-104](file://common/src/backend/java/dev/engine_room/flywheel/backend/gl/GlCompat.java#L89-L104)

## 故障排查指南
- 渲染垃圾/黑屏：检查Intel驱动路径是否误用MDI；确认glMemoryBarrier与图像屏障正确插入。
- 剔除失效：验证深度金字塔生成是否正确，确保绑定T0与纹理尺寸匹配；检查视锥平面与包围球变换。
- 命令未生效：确认apply着色器已回填instanceCount；检查Draw命令结构与Stride对齐。
- 内存泄漏：确保delete路径释放所有缓冲与纹理；检查ObjectStorage页释放与Mapping清理。

章节来源
- [GlCompat.java:89-104](file://common/src/backend/java/dev/engine_room/flywheel/backend/gl/GlCompat.java#L89-L104)
- [DepthPyramid.java:26-66](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/indirect/DepthPyramid.java#L26-L66)
- [IndirectDraw.java:58-86](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/indirect/IndirectDraw.java#L58-L86)

## 结论
Indirect后端通过GPU端计算着色器完成高效剔除与命令生成，结合深度金字塔与多批次绘制，显著降低CPU负担并提升渲染吞吐。其页式实例管理与增量上传机制在保证并发安全的同时最大化带宽利用率。针对Intel驱动的兼容性处理确保了跨硬件平台的稳定性。整体架构清晰、可扩展性强，适合大规模实例渲染场景。

## 附录：配置、调试与最佳实践
- 配置参数
  - 子组大小：_FLW_SUBGROUP_SIZE由GlCompat.SUBGROUP_SIZE注入，影响计算着色器工作组划分。
  - 扩展要求：根据GLSL版本动态启用compute/SSBO/图像存储等扩展。
  - OIT模式：OFF/DEPTH_RANGE/GENERATE_COEFFICIENTS/EVALUATE控制透明渲染阶段。
- 调试工具
  - 着色器名称映射：按InstanceType与资源名生成可读名称，便于错误定位。
  - 日志与回退：IndirectPrograms.kill触发重新编译与渲染器重建。
- 最佳实践
  - 合理分组：按材质与透明度分组以减少状态切换。
  - 控制实例粒度：避免过多小实例导致页合并收益低。
  - 监控深度金字塔：确保分辨率与层级数适配屏幕尺寸。
  - 谨慎使用MDI：在Intel平台上优先使用连续DI。

章节来源
- [IndirectPrograms.java:103-129](file://common/src/backend/java/dev/engine_room/flywheel/backend/compile/IndirectPrograms.java#L103-L129)
- [GlCompat.java:125-139](file://common/src/backend/java/dev/engine_room/flywheel/backend/gl/GlCompat.java#L125-L139)
- [IndirectDrawManager.java:287-290](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/indirect/IndirectDrawManager.java#L287-L290)