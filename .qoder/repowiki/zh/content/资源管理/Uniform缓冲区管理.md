# Uniform缓冲区管理

<cite>
**本文引用的文件**   
- [UniformBuffer.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/uniform/UniformBuffer.java)
- [UniformWriter.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/uniform/UniformWriter.java)
- [FrameUniforms.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/uniform/FrameUniforms.java)
- [LevelUniforms.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/uniform/LevelUniforms.java)
- [PlayerUniforms.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/uniform/PlayerUniforms.java)
- [OptionsUniforms.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/uniform/OptionsUniforms.java)
- [FogUniforms.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/uniform/FogUniforms.java)
- [Uniforms.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/uniform/Uniforms.java)
- [frame.glsl](file://common/src/backend/resources/assets/flywheel/flywheel/internal/uniforms/frame.glsl)
- [level.glsl](file://common/src/backend/resources/assets/flywheel/flywheel/internal/uniforms/level.glsl)
- [player.glsl](file://common/src/backend/resources/assets/flywheel/flywheel/internal/uniforms/player.glsl)
- [options.glsl](file://common/src/backend/resources/assets/flywheel/flywheel/internal/uniforms/options.glsl)
- [fog.glsl](file://common/src/backend/resources/assets/flywheel/flywheel/internal/uniforms/fog.glsl)
</cite>

## 目录
1. [简介](#简介)
2. [项目结构](#项目结构)
3. [核心组件](#核心组件)
4. [架构总览](#架构总览)
5. [详细组件分析](#详细组件分析)
6. [依赖关系分析](#依赖关系分析)
7. [性能考虑](#性能考虑)
8. [故障排查指南](#故障排查指南)
9. [结论](#结论)
10. [附录](#附录)

## 简介
本技术文档聚焦于Flywheel引擎中的Uniform缓冲区管理机制，系统性阐述UniformBuffer的内存布局、映射与批量更新策略；UniformWriter的数据写入接口与优化手段；以及FrameUniforms、LevelUniforms、PlayerUniforms、OptionsUniforms、FogUniforms等具体Uniform类型的管理与使用方式。同时涵盖GLSL侧数据布局定义、序列化/反序列化约定与版本兼容性处理，并提供Uniform更新的最佳实践与性能优化技巧（如降低更新频率、共享数据、减少绑定次数等）。

## 项目结构
Uniform相关代码集中在backend引擎模块的uniform子包中，GLSL布局定义位于资源路径下的internal/uniforms目录。Java端负责CPU侧数据准备与GPU UBO上传，GLSL端提供std140布局与宏定义，二者通过统一的索引与块名进行绑定。

```mermaid
graph TB
subgraph "Java后端"
UB["UniformBuffer"]
UW["UniformWriter"]
FU["FrameUniforms"]
LU["LevelUniforms"]
PU["PlayerUniforms"]
OU["OptionsUniforms"]
FGU["FogUniforms"]
U["Uniforms(统一入口)"]
end
subgraph "GLSL布局"
FGL["frame.glsl"]
LGL["level.glsl"]
PGL["player.glsl"]
OGL["options.glsl"]
GGL["fog.glsl"]
end
FU --> UB
LU --> UB
PU --> UB
OU --> UB
U --> FU
U --> LU
U --> PU
U --> OU
U --> FGU
FU --> FGL
LU --> LGL
PU --> PGL
OU --> OGL
FGU --> GGL
```

图表来源
- [UniformBuffer.java:1-61](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/uniform/UniformBuffer.java#L1-L61)
- [UniformWriter.java:1-112](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/uniform/UniformWriter.java#L1-L112)
- [FrameUniforms.java:1-333](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/uniform/FrameUniforms.java#L1-L333)
- [LevelUniforms.java:1-83](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/uniform/LevelUniforms.java#L1-L83)
- [PlayerUniforms.java:1-116](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/uniform/PlayerUniforms.java#L1-L116)
- [OptionsUniforms.java:1-30](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/uniform/OptionsUniforms.java#L1-L30)
- [FogUniforms.java:1-39](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/uniform/FogUniforms.java#L1-L39)
- [Uniforms.java:1-57](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/uniform/Uniforms.java#L1-L57)
- [frame.glsl:1-81](file://common/src/backend/resources/assets/flywheel/flywheel/internal/uniforms/frame.glsl#L1-L81)
- [level.glsl:1-41](file://common/src/backend/resources/assets/flywheel/flywheel/internal/uniforms/level.glsl#L1-L41)
- [player.glsl:1-38](file://common/src/backend/resources/assets/flywheel/flywheel/internal/uniforms/player.glsl#L1-L38)
- [options.glsl:1-20](file://common/src/backend/resources/assets/flywheel/flywheel/internal/uniforms/options.glsl#L1-L20)
- [fog.glsl:1-28](file://common/src/backend/resources/assets/flywheel/flywheel/internal/uniforms/fog.glsl#L1-L28)

章节来源
- [UniformBuffer.java:1-61](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/uniform/UniformBuffer.java#L1-L61)
- [Uniforms.java:1-57](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/uniform/Uniforms.java#L1-L57)

## 核心组件
- UniformBuffer：封装客户端内存缓冲与GPU UBO的生命周期管理，支持延迟上传与按需绑定。
- UniformWriter：提供面向std140布局的高效内存写入API，确保对齐与填充正确。
- FrameUniforms/LevelUniforms/PlayerUniforms/OptionsUniforms：按帧或按状态更新的Uniform集合，各自维护固定大小的UBO并实现update方法。
- FogUniforms：复用Minecraft渲染管线提供的GpuBufferSlice，避免自建CPU缓冲。
- Uniforms：统一入口，负责所有UBO的更新、绑定与着色器程序绑定索引设置。

章节来源
- [UniformBuffer.java:1-61](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/uniform/UniformBuffer.java#L1-L61)
- [UniformWriter.java:1-112](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/uniform/UniformWriter.java#L1-L112)
- [FrameUniforms.java:1-333](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/uniform/FrameUniforms.java#L1-L333)
- [LevelUniforms.java:1-83](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/uniform/LevelUniforms.java#L1-L83)
- [PlayerUniforms.java:1-116](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/uniform/PlayerUniforms.java#L1-L116)
- [OptionsUniforms.java:1-30](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/uniform/OptionsUniforms.java#L1-L30)
- [FogUniforms.java:1-39](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/uniform/FogUniforms.java#L1-L39)
- [Uniforms.java:1-57](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/uniform/Uniforms.java#L1-L57)

## 架构总览
下图展示了从Java端到GLSL端的完整数据流：各Uniforms类在每帧调用update写入CPU侧MemoryBlock，UniformBuffer在bind时按需上传至GPU UBO；FogUniforms直接绑定MC的GpuBufferSlice；Uniforms统一管理UBO索引与着色器块名绑定。

```mermaid
sequenceDiagram
participant App as "应用/渲染循环"
participant U as "Uniforms"
participant FU as "FrameUniforms"
participant LU as "LevelUniforms"
participant PU as "PlayerUniforms"
participant OU as "OptionsUniforms"
participant FGU as "FogUniforms"
participant UB as "UniformBuffer"
participant GL as "OpenGL"
participant GLSL as "GLSL着色器"
App->>U : update(context)
U->>FU : update(context)
U->>PU : update(context)
U->>LU : update(context)
U->>OU : update(options)
App->>U : bindAll()
U->>UB : bind() (多次)
UB-->>GL : glBindBufferRange(GL_UNIFORM_BUFFER, index, handle, offset, size)
U->>FGU : update()
FGU-->>GL : glBindBufferRange(FOG_INDEX, slice.buffer, offset, length)
GL-->>GLSL : 读取对应UBO布局(std140)
```

图表来源
- [Uniforms.java:25-37](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/uniform/Uniforms.java#L25-L37)
- [UniformBuffer.java:40-52](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/uniform/UniformBuffer.java#L40-L52)
- [FogUniforms.java:29-37](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/uniform/FogUniforms.java#L29-L37)

## 详细组件分析

### UniformBuffer：内存映射与批量更新
- 设计要点
  - 客户端内存使用16字节对齐分配，避免驱动警告并确保std140对齐。
  - 首次bind时创建GPU UBO，并在标记dirty后执行一次upload，后续重复bind仅重新绑定范围。
  - 提供clear与markDirty以支持批量更新与重置。
- 关键流程
  - ptr()返回客户端缓冲指针供UniformWriter写入。
  - bind()内部判断needsUpload，必要时调用upload将客户端内存同步到GPU。
  - 最后通过glBindBufferRange将UBO绑定到指定索引。

```mermaid
flowchart TD
Start(["进入 bind()"]) --> CheckBuf{"GPU缓冲已存在?"}
CheckBuf --> |否| CreateBuf["创建 GlBuffer(DYNAMIC_DRAW)"]
CreateBuf --> MarkDirty["标记 needsUpload=true"]
CheckBuf --> |是| NeedUpload{"needsUpload ?"}
MarkDirty --> NeedUpload
NeedUpload --> |是| Upload["upload(clientBuffer)"]
Upload --> ClearFlag["needsUpload=false"]
NeedUpload --> |否| SkipUpload["跳过上传"]
ClearFlag --> BindRange["glBindBufferRange(..., index, handle, 0, size)"]
SkipUpload --> BindRange
BindRange --> End(["退出"])
```

图表来源
- [UniformBuffer.java:18-52](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/uniform/UniformBuffer.java#L18-L52)

章节来源
- [UniformBuffer.java:1-61](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/uniform/UniformBuffer.java#L1-L61)

### UniformWriter：数据写入接口与优化
- 能力概述
  - 提供int/float/vec2/vec3/vec4/ivec系列写入函数，自动推进指针并保证std140对齐（例如vec3写入后填充为16字节）。
  - 提供矩阵写入writeMat4，使用高效内存操作写入列主序矩阵。
  - 提供环境采样辅助writeInFluidAndBlock，根据位置查询流体与方块类型并编码为整型常量。
- 优化策略
  - 直接操作底层内存，避免对象分配与装箱开销。
  - 对vec3强制补齐为vec4大小，规避不同驱动对std140解释差异导致的偏移错误。
  - 矩阵写入采用批量内存拷贝，减少JNI调用次数。

```mermaid
classDiagram
class UniformWriter {
+writeInt(ptr, value) long
+writeFloat(ptr, value) long
+writeVec2(ptr, x, y) long
+writeVec3(ptr, x, y, z) long
+writeVec3(ptr, vec) long
+writeVec4(ptr, x, y, z, w) long
+writeIVec2(ptr, x, y) long
+writeIVec3(ptr, x, y, z) long
+writeIVec4(ptr, x, y, z, w) long
+writeMat4(ptr, mat) long
+writeInFluidAndBlock(ptr, level, blockPos, pos) long
}
```

图表来源
- [UniformWriter.java:17-111](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/uniform/UniformWriter.java#L17-L111)

章节来源
- [UniformWriter.java:1-112](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/uniform/UniformWriter.java#L1-L112)

### FrameUniforms：帧级Uniform与视锥体打包
- 数据内容
  - 视锥体平面打包为紧凑格式，便于GPU侧快速球体-视锥相交测试。
  - 裁剪数据包含zNear/zFar、投影矩阵对角项、深度金字塔尺寸与层级。
  - 视图/投影矩阵及其逆矩阵与前帧缓存，相机位置/朝向/旋转及前帧值。
  - 视口尺寸、宽高比、默认线宽、视距、时间信息、调试模式、OIT噪声因子等。
- 更新流程
  - 计算当前与前一帧的矩阵与相机状态，写入打包视锥体与裁剪数据。
  - 写入矩阵、渲染原点、相机、窗口参数、时间与调试标志。
  - 首帧初始化前帧状态，随后标记dirty触发上传。

```mermaid
sequenceDiagram
participant App as "渲染循环"
participant FU as "FrameUniforms.update"
participant UB as "UniformBuffer"
participant GL as "OpenGL"
App->>FU : update(context)
FU->>FU : setPrev()
FU->>FU : writePackedFrustumPlanes(...)
FU->>FU : writeCullData(...)
FU->>FU : writeMatrices(...)
FU->>FU : writeRenderOrigin(...)
FU->>FU : writeCamera(...)
FU->>FU : writeTime(...)
FU->>FU : writeCameraIn(...)
FU->>FU : markDirty()
FU-->>App : 完成
App->>UB : bind()
UB-->>GL : glBindBufferRange(FRAME_INDEX, ...)
```

图表来源
- [FrameUniforms.java:65-126](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/uniform/FrameUniforms.java#L65-L126)
- [UniformBuffer.java:40-52](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/uniform/UniformBuffer.java#L40-L52)

章节来源
- [FrameUniforms.java:1-333](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/uniform/FrameUniforms.java#L1-L333)
- [frame.glsl:1-81](file://common/src/backend/resources/assets/flywheel/flywheel/internal/uniforms/frame.glsl#L1-L81)

### LevelUniforms：关卡环境与光照
- 数据内容
  - 天空与云颜色、两束光方向、日数与时分、天光开关、太阳角度、月相亮度与阶段、雨雪雷强度、天空变暗系数、常量环境光开关、维度ID。
- 更新策略
  - 从EnvironmentAttributes探针获取插值后的环境属性，按std140顺序写入。
  - 维度ID使用预定义常量，未知维度以特殊值表示。

章节来源
- [LevelUniforms.java:1-83](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/uniform/LevelUniforms.java#L1-L83)
- [level.glsl:1-41](file://common/src/backend/resources/assets/flywheel/flywheel/internal/uniforms/level.glsl#L1-L41)

### PlayerUniforms：玩家状态
- 数据内容
  - 眼点位置、队伍颜色、眼点光照、手持光源亮度、眼点所在流体/方块、蹲伏/睡眠/游泳/滑翔、Shift键、游戏模式。
- 更新策略
  - 若玩家为空则清空缓冲；否则逐字段写入，流体/方块类型通过writeInFluidAndBlock编码。

章节来源
- [PlayerUniforms.java:1-116](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/uniform/PlayerUniforms.java#L1-L116)
- [player.glsl:1-38](file://common/src/backend/resources/assets/flywheel/flywheel/internal/uniforms/player.glsl#L1-L38)

### OptionsUniforms：选项设置
- 数据内容
  - 亮度、FOV、失真、闪烁速度与强度、生物群系混合、平滑光照、视角晃动、高对比度、文本背景透明度、聊天背景、黑暗脉动、伤害倾斜、隐藏闪电闪光等。
- 更新策略
  - 直接从Options对象读取当前设置并写入UBO。

章节来源
- [OptionsUniforms.java:1-30](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/uniform/OptionsUniforms.java#L1-L30)
- [options.glsl:1-20](file://common/src/backend/resources/assets/flywheel/flywheel/internal/uniforms/options.glsl#L1-L20)

### FogUniforms：雾效（复用MC缓冲）
- 设计要点
  - 不维护CPU缓冲，直接绑定MC FogRenderer管理的GpuBufferSlice。
  - 每帧根据传入的terrainFog参数更新绑定；若无有效slice则解绑以避免悬挂引用。
- 布局兼容
  - 与MC的Fog UBO布局一致（vec4 FogColor + 6个float），无FogShape。

章节来源
- [FogUniforms.java:1-39](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/uniform/FogUniforms.java#L1-L39)
- [fog.glsl:1-28](file://common/src/backend/resources/assets/flywheel/flywheel/internal/uniforms/fog.glsl#L1-L28)

### Uniforms：统一入口与绑定管理
- 职责
  - 维护所有UBO实例数组，提供update与bindAll方法。
  - 设置着色器程序中各uniform块的索引绑定。
  - 在重载级别渲染器时释放所有UBO。

章节来源
- [Uniforms.java:1-57](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/uniform/Uniforms.java#L1-L57)

## 依赖关系分析
- Java端耦合
  - FrameUniforms/LevelUniforms/PlayerUniforms/OptionsUniforms均依赖UniformWriter进行内存写入。
  - 所有自定义UBO依赖UniformBuffer进行生命周期与上传管理。
  - FogUniforms依赖Minecraft的GpuBufferSlice与GlBufferAccessor进行零拷贝绑定。
  - Uniforms聚合上述组件，作为渲染管线的统一入口。
- GLSL端契约
  - 所有uniform块使用std140布局，确保CPU/GPU内存布局一致。
  - 通过宏定义提供常量枚举（如维度、流体、方块类型），增强可读性与可移植性。

```mermaid
graph LR
UW["UniformWriter"] --> FU["FrameUniforms"]
UW --> LU["LevelUniforms"]
UW --> PU["PlayerUniforms"]
UW --> OU["OptionsUniforms"]
UB["UniformBuffer"] --> FU
UB --> LU
UB --> PU
UB --> OU
U["Uniforms"] --> FU
U --> LU
U --> PU
U --> OU
U --> FGU["FogUniforms"]
```

图表来源
- [UniformWriter.java:1-112](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/uniform/UniformWriter.java#L1-L112)
- [UniformBuffer.java:1-61](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/uniform/UniformBuffer.java#L1-L61)
- [Uniforms.java:1-57](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/uniform/Uniforms.java#L1-L57)

章节来源
- [UniformWriter.java:1-112](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/uniform/UniformWriter.java#L1-L112)
- [UniformBuffer.java:1-61](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/uniform/UniformBuffer.java#L1-L61)
- [Uniforms.java:1-57](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/uniform/Uniforms.java#L1-L57)

## 性能考虑
- 减少UBO上传频率
  - 仅在数据变化时调用markDirty，避免每帧不必要的upload。
  - 对于静态或低频变化的数据（如OptionsUniforms），可在设置变更时再更新。
- 合并更新与批处理
  - 使用Uniforms.update集中更新多个Uniform，减少调用开销。
  - 将频繁写入的小字段尽量放入同一UBO，降低绑定次数。
- 零拷贝与共享数据
  - FogUniforms直接绑定MC的GpuBufferSlice，避免CPU-GPU复制。
  - 共享中间向量/矩阵对象（如FrameUniforms中的VIEW/PROJECTION）以减少GC压力。
- 对齐与布局优化
  - 严格遵循std140对齐，避免驱动差异导致的偏移错误。
  - 使用紧凑布局（如视锥体打包）减少带宽占用。
- 绑定策略
  - 每帧只进行一次bindAll，避免重复绑定相同索引。
  - 合理划分UBO索引，减少跨程序切换时的重绑定成本。

[本节为通用指导，不直接分析具体文件]

## 故障排查指南
- 数据错位或乱码
  - 检查UniformWriter的vec3/vec4写入是否按std140补齐。
  - 核对GLSL结构与Java写入顺序完全一致。
- 未生效或黑屏
  - 确认Uniforms.setUniformBlockBinding是否正确设置块名与索引。
  - 检查UniformBuffer.bind是否被调用且needsUpload已清除。
- 雾效异常
  - 确认FogUniforms.update接收到的GpuBufferSlice非空。
  - 若slice为空，需解绑以避免悬挂引用。
- 版本兼容问题
  - 关注26.1.2相关注释（如相机look向量推导、环境属性探针、光照最大值等），确保Java端与GLSL端语义一致。

章节来源
- [UniformWriter.java:33-39](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/uniform/UniformWriter.java#L33-L39)
- [Uniforms.java:45-51](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/uniform/Uniforms.java#L45-L51)
- [FogUniforms.java:29-37](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/uniform/FogUniforms.java#L29-L37)
- [FrameUniforms.java:84-86](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/uniform/FrameUniforms.java#L84-L86)
- [LevelUniforms.java:43-54](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/uniform/LevelUniforms.java#L43-L54)
- [PlayerUniforms.java:84-85](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/uniform/PlayerUniforms.java#L84-L85)

## 结论
Flywheel的Uniform缓冲区管理通过UniformBuffer与UniformWriter实现了高效、安全的CPU-GPU数据传输与布局一致性保障。各类Uniforms按职责清晰拆分，结合GLSL std140布局与宏定义，形成稳定可靠的渲染数据通道。通过合理的更新策略、零拷贝技术与严格的对齐规范，系统在复杂渲染场景下仍能保持良好性能与稳定性。建议在实际使用中遵循本文最佳实践，持续优化更新频率与数据布局，以获得更优的渲染效率。

[本节为总结性内容，不直接分析具体文件]

## 附录
- 数据布局对照
  - frame.glsl：视锥体打包、裁剪数据、矩阵、相机、时间、调试与OIT噪声。
  - level.glsl：天空/云颜色、光照方向、时间与环境变量、天气、维度。
  - player.glsl：眼点、队伍颜色、光照、手持光源、眼点环境、玩家状态。
  - options.glsl：视频与无障碍设置。
  - fog.glsl：雾效布局与线性雾计算工具函数。
- 版本兼容性要点
  - 26.1.2中对相机look向量、环境属性探针、光照最大值、雾效数据来源等进行了调整，需在Java与GLSL两端保持一致。

章节来源
- [frame.glsl:1-81](file://common/src/backend/resources/assets/flywheel/flywheel/internal/uniforms/frame.glsl#L1-L81)
- [level.glsl:1-41](file://common/src/backend/resources/assets/flywheel/flywheel/internal/uniforms/level.glsl#L1-L41)
- [player.glsl:1-38](file://common/src/backend/resources/assets/flywheel/flywheel/internal/uniforms/player.glsl#L1-L38)
- [options.glsl:1-20](file://common/src/backend/resources/assets/flywheel/flywheel/internal/uniforms/options.glsl#L1-L20)
- [fog.glsl:1-28](file://common/src/backend/resources/assets/flywheel/flywheel/internal/uniforms/fog.glsl#L1-L28)