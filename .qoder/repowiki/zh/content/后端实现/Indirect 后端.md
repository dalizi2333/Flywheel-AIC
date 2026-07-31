# Indirect 后端

<cite>
**本文引用的文件**   
- [IndirectPrograms.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/compile/IndirectPrograms.java)
- [IndirectDrawManager.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/indirect/IndirectDrawManager.java)
- [IndirectInstancer.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/indirect/IndirectInstancer.java)
- [ObjectStorage.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/indirect/ObjectStorage.java)
- [IndirectCullingGroup.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/indirect/IndirectCullingGroup.java)
- [DepthPyramid.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/indirect/DepthPyramid.java)
- [IndirectBuffers.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/indirect/IndirectBuffers.java)
- [GlCompat.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/gl/GlCompat.java)
</cite>

## 目录
1. [简介](#简介)
2. [项目结构](#项目结构)
3. [核心组件](#核心组件)
4. [架构总览](#架构总览)
5. [详细组件分析](#详细组件分析)
6. [依赖关系分析](#依赖关系分析)
7. [性能考量与调优](#性能考量与调优)
8. [故障排除指南](#故障排除指南)
9. [结论](#结论)
10. [附录：GLSL 着色器与剔除算法说明](#附录glsl-着色器与剔除算法说明)

## 简介
本文件系统性阐述 Flywheel 的 Indirect 后端，围绕“基于间接绘制的渲染管线”展开，重点覆盖：
- 计算着色器管道（IndirectPrograms）
- GPU 端剔除与深度金字塔生成（DepthPyramid + cull 着色器）
- 动态绘制命令生成与提交（IndirectCullingGroup + IndirectDraw）
- 对象存储管理（ObjectStorage + IndirectInstancer）
- 绘制调度机制（IndirectDrawManager）
- 兼容性策略（驱动差异、GLSL 版本与扩展要求）
- 性能优化与常见问题排查

## 项目结构
Indirect 后端由 Java 层组织与调度、GLSL 着色器实现 GPU 侧逻辑共同构成。关键目录与职责：
- compile/IndirectPrograms：编译并缓存间接绘制所需的各类程序（剔除、应用、下采样等），管理扩展与 GLSL 版本
- engine/indirect/*：运行时数据与调度
  - IndirectDrawManager：帧级渲染流程编排
  - IndirectCullingGroup：按实例类型分组，负责上传、排序、提交多段间接绘制
  - IndirectInstancer：页式对象存储与实例写入
  - ObjectStorage：GPU 侧对象缓冲与页描述符映射
  - DepthPyramid：深度金字塔纹理生成，用于遮挡剔除
  - IndirectBuffers：SSBO 多绑定块与缓冲区容量管理
- gl/GlCompat：OpenGL 能力检测、驱动适配、MDI 兼容调用封装

```mermaid
graph TB
subgraph "编译期"
IP["IndirectPrograms<br/>程序编译与缓存"]
end
subgraph "运行期"
IDM["IndirectDrawManager<br/>帧级调度"]
ICG["IndirectCullingGroup<br/>分组/排序/提交"]
II["IndirectInstancer<br/>页式实例管理"]
OS["ObjectStorage<br/>对象缓冲+页描述符"]
IB["IndirectBuffers<br/>SSBO多绑定"]
DP["DepthPyramid<br/>深度金字塔"]
end
subgraph "GPU"
CULL["cull.glsl<br/>计算剔除"]
APPLY["apply.glsl<br/>应用结果"]
DS1["downsample_first.glsl"]
DS2["downsample_second.glsl"]
end
IDM --> ICG
ICG --> II
II --> OS
ICG --> IB
IDM --> DP
IDM --> IP
ICG --> IP
DP --> IP
CULL --> |"读取深度金字塔"| DP
```

图表来源
- [IndirectPrograms.java:26-98](file://common/src/backend/java/dev/engine_room/flywheel/backend/compile/IndirectPrograms.java#L26-L98)
- [IndirectDrawManager.java:86-194](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/indirect/IndirectDrawManager.java#L86-L194)
- [IndirectCullingGroup.java:113-124](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/indirect/IndirectCullingGroup.java#L113-L124)
- [DepthPyramid.java:25-65](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/indirect/DepthPyramid.java#L25-L65)

章节来源
- [IndirectPrograms.java:26-98](file://common/src/backend/java/dev/engine_room/flywheel/backend/compile/IndirectPrograms.java#L26-L98)
- [IndirectDrawManager.java:86-194](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/indirect/IndirectDrawManager.java#L86-L194)

## 核心组件
- IndirectPrograms：集中管理间接绘制相关的所有程序（剔除、应用、散射、两级下采样），根据 GLSL 版本与驱动扩展动态启用所需特性；提供按需获取程序接口
- IndirectDrawManager：帧渲染入口，协调矩阵/光照缓冲上传、深度金字塔生成、剔除计算、应用阶段、透明 OIT 链路与最终绘制
- IndirectCullingGroup：维护一组 Instancer 与 Draw 列表，执行上传、排序、分组（MultiDraw/OIT）、提交；负责计算着色器 dispatch 与内存屏障
- IndirectInstancer：以页为单位管理实例数据，支持并发添加/删除/合并，增量更新页描述符与实例缓冲
- ObjectStorage：GPU 侧对象缓冲与每页描述符（模型索引+有效位掩码）的双缓冲映射，支持按需扩容与批量上传
- DepthPyramid：从主深度缓冲构建多级降采样纹理，供遮挡剔除使用
- IndirectBuffers：将多个 SSBO 句柄、偏移与大小打包为连续内存块，通过多绑定一次性绑定到着色器

章节来源
- [IndirectPrograms.java:26-189](file://common/src/backend/java/dev/engine_room/flywheel/backend/compile/IndirectPrograms.java#L26-L189)
- [IndirectDrawManager.java:41-194](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/indirect/IndirectDrawManager.java#L41-L194)
- [IndirectCullingGroup.java:29-124](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/indirect/IndirectCullingGroup.java#L29-L124)
- [IndirectInstancer.java:21-112](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/indirect/IndirectInstancer.java#L21-L112)
- [ObjectStorage.java:11-102](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/indirect/ObjectStorage.java#L11-L102)
- [DepthPyramid.java:13-65](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/indirect/DepthPyramid.java#L13-L65)
- [IndirectBuffers.java:12-97](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/indirect/IndirectBuffers.java#L12-L97)

## 架构总览
下图展示 Indirect 后端的整体数据流与控制流：CPU 准备数据 → GPU 计算剔除 → 应用阶段生成绘制命令 → 多段间接绘制 → 可选 OIT 透明链路。

```mermaid
sequenceDiagram
participant CPU as "CPU(IndirectDrawManager)"
participant Stage as "StagingBuffer"
participant Group as "IndirectCullingGroup"
participant Prog as "IndirectPrograms"
participant GPU as "GPU(Compute/DRAW)"
CPU->>Stage : 上传矩阵/光照/实例/模型/绘制命令
CPU->>GPU : 生成深度金字塔(DepthPyramid)
CPU->>GPU : 调用剔除计算着色器(cull.glsl)
GPU-->>CPU : 输出可见实例与计数
CPU->>GPU : 调用应用着色器(apply.glsl)生成绘制命令
CPU->>GPU : 多段间接绘制(MDI/INDIRECT)
alt 存在透明绘制
CPU->>GPU : OIT 深度范围/系数生成/评估/合成
end
```

图表来源
- [IndirectDrawManager.java:107-190](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/indirect/IndirectDrawManager.java#L107-L190)
- [IndirectCullingGroup.java:113-124](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/indirect/IndirectCullingGroup.java#L113-L124)
- [DepthPyramid.java:25-65](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/indirect/DepthPyramid.java#L25-L65)

## 详细组件分析

### IndirectPrograms：计算着色器与程序管理
- 功能要点
  - 根据 GLSL 版本与驱动扩展选择所需特性集（如 compute shader、SSBO、image load/store、draw parameters 等）
  - 编译三类程序：剔除（按 InstanceType 参数化）、通用工具（apply/scatter/downsample）、OIT 全屏程序
  - 统一资源加载与命名映射，便于调试与错误定位
- 关键点
  - 扩展集合：依据 MAX_GLSL_VERSION 动态决定是否需要 GL_ARB_* 系列扩展
  - 子组大小：通过 _FLW_SUBGROUP_SIZE 宏注入，影响 dispatch 粒度
  - 资源路径：剔除 API、剔除主程序、应用、散射、两级下采样等

```mermaid
classDiagram
class IndirectPrograms {
-PipelineCompiler pipeline
-CompilationHarness~InstanceType~ culling
-CompilationHarness~ResourceLocation~ utils
-OitPrograms oitPrograms
+getIndirectProgram(...)
+getCullingProgram(...)
+getApplyProgram()
+getScatterProgram()
+getDownsampleFirstProgram()
+getDownsampleSecondProgram()
}
```

图表来源
- [IndirectPrograms.java:26-98](file://common/src/backend/java/dev/engine_room/flywheel/backend/compile/IndirectPrograms.java#L26-L98)
- [IndirectPrograms.java:103-129](file://common/src/backend/java/dev/engine_room/flywheel/backend/compile/IndirectPrograms.java#L103-L129)

章节来源
- [IndirectPrograms.java:26-189](file://common/src/backend/java/dev/engine_room/flywheel/backend/compile/IndirectPrograms.java#L26-L189)

### IndirectDrawManager：绘制调度与 OIT 链路
- 功能要点
  - 帧开始：清理空组、刷新 MeshPool、回收 StagingBuffer
  - 数据上传：Light/Matrix/Instancer/CullingGroup 的缓冲更新
  - 深度金字塔：生成用于遮挡剔除的多级纹理
  - 剔除与应用：dispatch 计算着色器，生成绘制命令
  - 绘制阶段：绑定 VAO/Uniforms/Textures，提交不透明与透明绘制
  - OIT 链路：depth range → generate coefficients → evaluate → composite
- 关键点
  - 使用 glMemoryBarrier 确保 SSBO/图像访问一致性
  - 针对 Intel 驱动采用逐条 DI 而非 MDI，避免驱动缺陷
  - 透明绘制仅在存在 OIT 材质时启用，减少开销

```mermaid
flowchart TD
Start(["帧开始"]) --> Flush["清理空组/刷新MeshPool/回收Staging"]
Flush --> Upload["上传光照/矩阵/实例/模型/绘制命令"]
Upload --> GenDP["生成深度金字塔"]
GenDP --> Cull["dispatch 剔除计算着色器"]
Cull --> Apply["dispatch 应用着色器生成绘制命令"]
Apply --> DrawSolid["提交不透明绘制(MDI/INDIRECT)"]
DrawSolid --> CheckOIT{"是否存在OIT绘制?"}
CheckOIT --> |否| End(["帧结束"])
CheckOIT --> |是| OIT["OIT: depth range → gen coeffs → eval → composite"]
OIT --> End
```

图表来源
- [IndirectDrawManager.java:86-194](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/indirect/IndirectDrawManager.java#L86-L194)

章节来源
- [IndirectDrawManager.java:86-194](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/indirect/IndirectDrawManager.java#L86-L194)

### IndirectCullingGroup：分组、排序与提交
- 功能要点
  - flushInstancers：统计实例数、更新 Instancer 映射、移除空组
  - upload：更新计数、上传实例/模型/绘制命令，必要时重排绘制
  - dispatchCull/dispatchApply：绑定程序与缓冲，触发计算着色器
  - submitSolid/submitTransparent：按材质/嵌入状态分组，调用 MultiDraw
- 关键点
  - 绘制排序：按是否嵌入、偏置、网格索引、材质比较器排序，减少状态切换
  - 多段绘制：相同材质/状态的连续绘制合并为一次 MDI
  - 内存屏障：在首次绘制前插入命令屏障，保证命令缓冲区一致性

```mermaid
classDiagram
class IndirectCullingGroup {
-IndirectInstancer[] instancers
-IndirectDraw[] indirectDraws
-MultiDraw[] multiDraws
-MultiDraw[] oitDraws
+flushInstancers()
+upload(staging)
+dispatchCull()
+dispatchApply()
+submitSolid()
+submitTransparent(oit)
}
```

图表来源
- [IndirectCullingGroup.java:29-124](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/indirect/IndirectCullingGroup.java#L29-L124)

章节来源
- [IndirectCullingGroup.java:113-124](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/indirect/IndirectCullingGroup.java#L113-L124)
- [IndirectCullingGroup.java:130-147](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/indirect/IndirectCullingGroup.java#L130-L147)

### IndirectInstancer：对象存储管理与页合并
- 功能要点
  - 页式分配：每个页固定容量（PAGE_SIZE=32），使用原子位图跟踪有效实例
  - 并发安全：CAS 更新有效位，避免竞争；支持跨线程 steal/reveal
  - 增量上传：仅对 contentsChanged/validityChanged 标记的页进行上传
  - 页合并：mergeablePages 记录可合并页，降低碎片与提升带宽利用率
- 关键点
  - 直接写入 StagingBuffer 以减少拷贝与分配
  - writeModel 写入模型描述（实例计数占位、baseInstance、矩阵索引、包围球）
  - parallelUpdate：后台合并小页，减少后续上传压力

```mermaid
classDiagram
class IndirectInstancer {
-InstancePage[] pages
-AtomicBitSet validityChanged
-AtomicBitSet contentsChanged
-AtomicBitSet fullPages
-AtomicBitSet mergeablePages
+addDraw(draw)
+update(modelIndex, baseInstance)
+writeModel(ptr)
+uploadInstances(staging, vbo)
+parallelUpdate()
}
class InstancePage {
-int valid
+add(instance, handle) bool
+setDeleted(index)
+setVisible(handle, index, visible)
-takeFrom(other)
}
IndirectInstancer --> InstancePage : "管理"
```

图表来源
- [IndirectInstancer.java:21-112](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/indirect/IndirectInstancer.java#L21-L112)
- [IndirectInstancer.java:114-152](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/indirect/IndirectInstancer.java#L114-L152)
- [IndirectInstancer.java:214-276](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/indirect/IndirectInstancer.java#L214-L276)

章节来源
- [IndirectInstancer.java:21-112](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/indirect/IndirectInstancer.java#L21-L112)
- [IndirectInstancer.java:326-375](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/indirect/IndirectInstancer.java#L326-L375)
- [IndirectInstancer.java:378-400](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/indirect/IndirectInstancer.java#L378-L400)

### ObjectStorage：GPU 对象缓冲与页描述符
- 功能要点
  - 双缓冲：objectBuffer（对象数据）+ frameDescriptorBuffer（每页描述符：modelIndex + validBits）
  - Mapping：虚拟页表，支持 holePunch/unHolePunch/grow/shrink，维持稳定映射长度
  - 批量上传：changedFrames 位图驱动增量上传描述符
- 关键点
  - PAGE_SIZE=32，便于 GPU 端使用 32 位位图高效表示有效性
  - 增长因子：对象/描述符缓冲按倍数扩容，减少频繁 rebind

```mermaid
classDiagram
class ObjectStorage {
+ResizableStorageBuffer objectBuffer
+ResizableStorageBuffer frameDescriptorBuffer
+Mapping createMapping()
+uploadDescriptors(staging)
+free(i)
}
class Mapping {
-int[] pages
+updatePage(index, modelIndex, validBits)
+holePunch(index)
+unHolePunch(index) int
+updateCount(newLength)
+page2ByteOffset(index) long
+objectIndex2GlobalIndex(objectIndex) int
}
ObjectStorage --> Mapping : "创建/管理"
```

图表来源
- [ObjectStorage.java:11-102](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/indirect/ObjectStorage.java#L11-L102)
- [ObjectStorage.java:119-208](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/indirect/ObjectStorage.java#L119-L208)

章节来源
- [ObjectStorage.java:11-102](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/indirect/ObjectStorage.java#L11-L102)
- [ObjectStorage.java:119-208](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/indirect/ObjectStorage.java#L119-L208)

### DepthPyramid：深度金字塔生成
- 功能要点
  - 根据主渲染目标尺寸计算 mip 层级，创建 R32F 纹理
  - 第一级下采样：从主深度缓冲读取，写入 mip0
  - 第二级下采样：循环处理多 mip 级别，生成降采样金字塔
  - 绑定为只读纹理供剔除着色器采样
- 关键点
  - 使用 glMemoryBarrier 确保帧缓冲/图像访问一致性
  - 纹理参数：NEAREST 过滤、CLAMP_TO_EDGE 包裹，避免边界伪影

```mermaid
flowchart TD
A["获取主渲染目标尺寸"] --> B["计算mip层级/创建纹理"]
B --> C["绑定主深度缓冲到T0"]
C --> D["dispatch downsample_first"]
D --> E["循环设置base_mip_level/mip绑定"]
E --> F["dispatch downsample_second"]
F --> G["绑定金字塔纹理供剔除使用"]
```

图表来源
- [DepthPyramid.java:25-65](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/indirect/DepthPyramid.java#L25-L65)

章节来源
- [DepthPyramid.java:25-65](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/indirect/DepthPyramid.java#L25-L65)

### IndirectBuffers：SSBO 多绑定与容量管理
- 功能要点
  - 将多个 SSBO 句柄、偏移、大小打包为连续内存块，通过 nglBindBuffersRange 一次性绑定
  - updateCounts：根据当前帧需求确保 drawInstanceIndex/model/draw 容量
  - bindForCull/boundForApply/boundForDraw/boundForCrumbling：不同阶段绑定不同子集
- 关键点
  - MODEL_STRIDE=28，DRAW_COMMAND_STRIDE=36，INT_SIZE/PTR_SIZE 对齐
  - 增长因子：INSTANCE 1.25x，MODEL/DRAW 2x，平衡内存与重新分配频率

```mermaid
classDiagram
class IndirectBuffers {
+ObjectStorage objectStorage
+ResizableStorageArray drawInstanceIndex
+ResizableStorageArray model
+ResizableStorageArray draw
+updateCounts(instanceCount, modelCount, drawCount)
+bindForCull()
+bindForApply()
+bindForDraw()
+bindForCrumbling()
}
```

图表来源
- [IndirectBuffers.java:12-97](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/indirect/IndirectBuffers.java#L12-L97)

章节来源
- [IndirectBuffers.java:12-97](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/indirect/IndirectBuffers.java#L12-L97)

## 依赖关系分析
- 组件耦合
  - IndirectDrawManager 依赖 IndirectPrograms、IndirectCullingGroup、DepthPyramid、StagingBuffer、MeshPool、Uniforms、TextureBinder
  - IndirectCullingGroup 依赖 IndirectPrograms、IndirectInstancer、IndirectBuffers
  - IndirectInstancer 依赖 ObjectStorage、StagingBuffer、InstanceWriter
  - DepthPyramid 依赖 IndirectPrograms、Minecraft 渲染目标
- 外部依赖
  - OpenGL 能力与扩展：compute shader、SSBO、image load/store、multi-draw-indirect、direct state access、subgroup size
  - 驱动差异：Intel 驱动回退到逐条 DI，避免 MDI 渲染异常

```mermaid
graph LR
IDM["IndirectDrawManager"] --> IP["IndirectPrograms"]
IDM --> ICG["IndirectCullingGroup"]
IDM --> DP["DepthPyramid"]
ICG --> II["IndirectInstancer"]
ICG --> IB["IndirectBuffers"]
II --> OS["ObjectStorage"]
IDM --> GL["GlCompat"]
```

图表来源
- [IndirectDrawManager.java:41-71](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/indirect/IndirectDrawManager.java#L41-L71)
- [IndirectCullingGroup.java:43-58](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/indirect/IndirectCullingGroup.java#L43-L58)
- [IndirectInstancer.java:21-63](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/indirect/IndirectInstancer.java#L21-L63)
- [DepthPyramid.java:13-23](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/indirect/DepthPyramid.java#L13-L23)
- [GlCompat.java:151-166](file://common/src/backend/java/dev/engine_room/flywheel/backend/gl/GlCompat.java#L151-L166)

章节来源
- [GlCompat.java:151-166](file://common/src/backend/java/dev/engine_room/flywheel/backend/gl/GlCompat.java#L151-L166)

## 性能考量与调优
- 计算着色器粒度
  - 使用 GlCompat.SUBGROUP_SIZE 作为 dispatch 粒度，提高并行效率
  - 合理设置 _FLW_SUBGROUP_SIZE，避免线程束分裂
- 数据传输优化
  - 优先直接写入 StagingBuffer，减少中间拷贝与分配
  - 使用 changedFrames/contentsChanged/validityChanged 位图增量上传，避免全量刷新
- 绘制批量化
  - 绘制排序与 MultiDraw 合并，减少状态切换与驱动调用
  - 透明绘制仅在需要时启用 OIT 链路，避免不必要的 pass
- 内存管理
  - ObjectStorage 页大小 32，适合 GPU 位图操作；增长因子平衡内存与分配频率
  - IndirectBuffers 的增长因子差异化，避免频繁 rebind
- 驱动兼容性
  - Intel 驱动使用逐条 DI 替代 MDI，规避渲染异常
  - 检测 MAX_GLSL_VERSION 与扩展，确保着色器可编译

[本节为通用指导，不直接分析具体文件]

## 故障排除指南
- 常见症状
  - 剔除无效或黑屏：检查深度金字塔生成与绑定、剔除计算着色器是否成功 dispatch
  - 绘制命令未生效：确认 apply 阶段已生成绘制命令且 DRAW_INDIRECT_BUFFER 正确绑定
  - 透明渲染异常：验证 OIT 各 pass 顺序与 uniform 设置（如蓝噪声因子）
  - 驱动崩溃/乱码：Intel 驱动需回退到逐条 DI；检查扩展是否缺失
- 排查步骤
  - 确认 SUPPORTS_INDIRECT 与必要扩展可用
  - 打印/断点观察 StagingBuffer 上传内容与 GPU 缓冲内容
  - 逐步禁用 OIT 链路，定位问题 pass
  - 检查 glMemoryBarrier 调用位置是否正确
- 参考实现
  - 剔除与应用阶段的 barrier 与 dispatch
  - MDI 兼容封装 safeMultiDrawElementsIndirect

章节来源
- [IndirectDrawManager.java:122-141](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/indirect/IndirectDrawManager.java#L122-L141)
- [IndirectCullingGroup.java:242-249](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/indirect/IndirectCullingGroup.java#L242-L249)
- [GlCompat.java:89-104](file://common/src/backend/java/dev/engine_room/flywheel/backend/gl/GlCompat.java#L89-L104)

## 结论
Indirect 后端通过计算着色器驱动的 GPU 端剔除与动态绘制命令生成，结合页式对象存储与多段间接绘制，实现了高吞吐、低 CPU 开销的大规模实例渲染。其设计在兼容性、可扩展性与性能之间取得良好平衡，适用于复杂场景下的实时渲染需求。

[本节为总结性内容，不直接分析具体文件]

## 附录：GLSL 着色器与剔除算法说明
- 剔除算法概述
  - 视锥剔除：在 cull.glsl 中根据相机视锥体裁剪实例
  - 遮挡剔除：利用 DepthPyramid 生成的多级深度纹理进行采样判断
  - 距离裁剪：根据包围球半径与相机距离快速丢弃远距实例
- 着色器模块
  - cull.glsl：主剔除逻辑，读取实例/模型/深度金字塔，输出可见实例与计数
  - cull_api_impl.glsl：剔除 API 实现，提供统一接口
  - apply.glsl：将剔除结果转换为绘制命令（索引、数量、基实例等）
  - scatter.glsl：散列/重排辅助
  - downsample_first.glsl / downsample_second.glsl：深度金字塔两级下采样
- 兼容性
  - GLSL 版本：根据 MAX_GLSL_VERSION 选择最高可用版本
  - 扩展：compute shader、SSBO、image load/store、draw parameters、multi-bind 等
  - 驱动：Intel 驱动特殊处理，AMD/NVIDIA/Mesa 默认行为

[本节为概念性说明，不直接分析具体文件]