# FrameUniforms帧统一变量

<cite>
**本文引用的文件**
- [FrameUniforms.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/uniform/FrameUniforms.java)
- [frame.glsl](file://common/src/backend/resources/assets/flywheel/backend/glsl/uniforms/frame.glsl)
- [uniforms.glsl](file://common/src/backend/resources/assets/flywheel/backend/glsl/uniforms/uniforms.glsl)
- [matrices.glsl](file://common/src/backend/resources/assets/flywheel/backend/glsl/instancing/matrices.glsl)
- [main.vert](file://common/src/backend/resources/assets/flywheel/backend/glsl/instancing/main.vert)
- [EngineImpl.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/EngineImpl.java)
- [DrawManager.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/DrawManager.java)
- [UniformBuffer.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/uniform/UniformBuffer.java)
- [Std140UniformWriterCursor.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/uniform/Std140UniformWriterCursor.java)
- [ProjectionMatrixCapture.java](file://common/src/main/java/dev/engine_room/flywheel/impl/ProjectionMatrixCapture.java)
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
本技术文档聚焦于Flywheel的FrameUniforms帧统一变量系统，系统性阐述帧时间、帧计数、投影矩阵、视图矩阵等核心字段的用途与更新机制；解释矩阵变换的数学原理及其在着色器中的使用方法；说明帧同步机制、时间精度控制与多帧渲染策略；并提供矩阵操作的实用示例与性能优化建议。读者无需深厚的图形学背景即可理解并正确使用该子系统。

## 项目结构
FrameUniforms位于后端引擎的统一变量模块中，负责将每帧变化的全局状态（如时间、计数、相机矩阵）写入GPU统一缓冲区，供顶点/片段着色器读取。其GLSL定义与Java实现一一对应，并通过标准布局（std140）进行内存对齐与绑定。

```mermaid
graph TB
subgraph "Java后端"
EU["EngineImpl"] --> DM["DrawManager"]
DM --> UB["UniformBuffer"]
UB --> SWC["Std140UniformWriterCursor"]
DM --> FU["FrameUniforms"]
end
subgraph "GLSL资源"
FG["frame.glsl"] --> UG["uniforms.glsl"]
MG["matrices.glsl"] --> MV["main.vert"]
end
FU --> UB
UG --> MV
UG --> FG
MG --> MV
```

图表来源
- [EngineImpl.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/EngineImpl.java)
- [DrawManager.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/DrawManager.java)
- [UniformBuffer.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/uniform/UniformBuffer.java)
- [Std140UniformWriterCursor.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/uniform/Std140UniformWriterCursor.java)
- [FrameUniforms.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/uniform/FrameUniforms.java)
- [frame.glsl](file://common/src/backend/resources/assets/flywheel/backend/glsl/uniforms/frame.glsl)
- [uniforms.glsl](file://common/src/backend/resources/assets/flywheel/backend/glsl/uniforms/uniforms.glsl)
- [matrices.glsl](file://common/src/backend/resources/assets/flywheel/backend/glsl/instancing/matrices.glsl)
- [main.vert](file://common/src/backend/resources/assets/flywheel/backend/glsl/instancing/main.vert)

章节来源
- [FrameUniforms.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/uniform/FrameUniforms.java)
- [frame.glsl](file://common/src/backend/resources/assets/flywheel/backend/glsl/uniforms/frame.glsl)
- [uniforms.glsl](file://common/src/backend/resources/assets/flywheel/backend/glsl/uniforms/uniforms.glsl)
- [matrices.glsl](file://common/src/backend/resources/assets/flywheel/backend/glsl/instancing/matrices.glsl)
- [main.vert](file://common/src/backend/resources/assets/flywheel/backend/glsl/instancing/main.vert)
- [EngineImpl.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/EngineImpl.java)
- [DrawManager.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/DrawManager.java)
- [UniformBuffer.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/uniform/UniformBuffer.java)
- [Std140UniformWriterCursor.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/uniform/Std140UniformWriterCursor.java)

## 核心组件
- FrameUniforms：封装每帧统一变量的数据结构与写入逻辑，包含帧时间、帧计数、投影矩阵、视图矩阵等字段。
- frame.glsl：GLSL侧的uniform块定义，声明与Java端一致的字段名与布局。
- uniforms.glsl：统一变量入口与绑定辅助，提供命名空间与访问接口。
- matrices.glsl：矩阵工具函数与常用变换（如视图/投影组合）。
- main.vert：顶点着色器主入口，使用帧统一变量完成顶点坐标变换。
- EngineImpl / DrawManager：引擎驱动层，负责每帧计算并推送FrameUniforms到GPU。
- UniformBuffer / Std140UniformWriterCursor：底层缓冲与std140写入游标，确保内存对齐与高效传输。

章节来源
- [FrameUniforms.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/uniform/FrameUniforms.java)
- [frame.glsl](file://common/src/backend/resources/assets/flywheel/backend/glsl/uniforms/frame.glsl)
- [uniforms.glsl](file://common/src/backend/resources/assets/flywheel/backend/glsl/uniforms/uniforms.glsl)
- [matrices.glsl](file://common/src/backend/resources/assets/flywheel/backend/glsl/instancing/matrices.glsl)
- [main.vert](file://common/src/backend/resources/assets/flywheel/backend/glsl/instancing/main.vert)
- [EngineImpl.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/EngineImpl.java)
- [DrawManager.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/DrawManager.java)
- [UniformBuffer.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/uniform/UniformBuffer.java)
- [Std140UniformWriterCursor.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/uniform/Std140UniformWriterCursor.java)

## 架构总览
FrameUniforms的工作流贯穿“引擎驱动 → 统一变量写入 → GPU着色器读取”的全链路。每帧由引擎计算时间与相机矩阵，通过DrawManager组织绘制前更新UniformBuffer，最终在着色器中参与顶点变换与光照计算。

```mermaid
sequenceDiagram
participant App as "应用/引擎"
participant Engine as "EngineImpl"
participant DM as "DrawManager"
participant UB as "UniformBuffer"
participant FS as "FrameUniforms(Java)"
participant GLSL as "frame.glsl/uniforms.glsl"
participant VS as "main.vert"
App->>Engine : "开始新帧"
Engine->>DM : "准备绘制上下文"
DM->>FS : "计算帧时间/计数/矩阵"
FS-->>DM : "返回统一变量数据"
DM->>UB : "写入std140缓冲"
UB-->>DM : "提交至GPU"
DM->>VS : "绑定uniform并绘制"
VS->>GLSL : "读取帧统一变量"
VS-->>App : "输出像素"
```

图表来源
- [EngineImpl.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/EngineImpl.java)
- [DrawManager.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/DrawManager.java)
- [UniformBuffer.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/uniform/UniformBuffer.java)
- [FrameUniforms.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/uniform/FrameUniforms.java)
- [frame.glsl](file://common/src/backend/resources/assets/flywheel/backend/glsl/uniforms/frame.glsl)
- [uniforms.glsl](file://common/src/backend/resources/assets/flywheel/backend/glsl/uniforms/uniforms.glsl)
- [main.vert](file://common/src/backend/resources/assets/flywheel/backend/glsl/instancing/main.vert)

## 详细组件分析

### FrameUniforms数据结构与更新机制
- 字段职责
  - 帧时间：用于动画、粒子、雾效等随时间变化的效果，通常以秒为单位，支持高精度浮点。
  - 帧计数：用于基于帧的随机或步进逻辑，避免与时间耦合导致的抖动。
  - 投影矩阵：描述从世界空间到裁剪空间的线性变换，影响透视与视锥体。
  - 视图矩阵：描述从世界空间到相机空间的变换，决定观察位置与朝向。
- 更新时机
  - 每帧开始时由引擎计算最新值，并在绘制前推送到UniformBuffer。
  - 若存在多帧渲染（如延迟着色、多重Pass），同一帧内共享相同的FrameUniforms。
- 写入路径
  - Java端构造数据后，通过Std140UniformWriterCursor按std140规则写入UniformBuffer，保证与GLSL布局一致。

```mermaid
flowchart TD
Start(["开始更新"]) --> CalcTime["计算帧时间<br/>高精度计时"]
CalcTime --> IncCount["递增帧计数"]
IncCount --> ComputeMatrices["计算视图/投影矩阵"]
ComputeMatrices --> PackData["打包为std140布局"]
PackData --> WriteUB["写入UniformBuffer"]
WriteUB --> BindUB["绑定到着色器程序"]
BindUB --> End(["结束"])
```

图表来源
- [FrameUniforms.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/uniform/FrameUniforms.java)
- [Std140UniformWriterCursor.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/uniform/Std140UniformWriterCursor.java)
- [UniformBuffer.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/uniform/UniformBuffer.java)

章节来源
- [FrameUniforms.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/uniform/FrameUniforms.java)
- [Std140UniformWriterCursor.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/uniform/Std140UniformWriterCursor.java)
- [UniformBuffer.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/uniform/UniformBuffer.java)

### GLSL侧定义与着色器使用
- frame.glsl声明了帧统一变量块，包含时间、计数与矩阵字段，命名与Java端严格对应。
- uniforms.glsl提供统一变量命名空间与访问方式，便于在不同着色器中复用。
- matrices.glsl提供矩阵工具函数，例如视图/投影组合、归一化设备坐标转换等。
- main.vert在顶点阶段读取帧统一变量，将模型顶点经视图与投影变换到裁剪空间。

```mermaid
classDiagram
class FrameUniforms_Java {
+float frameTime
+int frameCount
+mat4 projectionMatrix
+mat4 viewMatrix
+update()
+writeTo(buffer)
}
class FrameUniforms_GLSL {
<<uniform block>>
+float frameTime
+int frameCount
+mat4 projectionMatrix
+mat4 viewMatrix
}
class Matrices_GLSL {
+vec4 applyProjection(vec4 pos)
+vec4 applyView(vec4 pos)
+mat4 combine(mat4 view, mat4 proj)
}
FrameUniforms_Java --> FrameUniforms_GLSL : "std140布局映射"
FrameUniforms_GLSL --> Matrices_GLSL : "调用矩阵工具"
```

图表来源
- [FrameUniforms.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/uniform/FrameUniforms.java)
- [frame.glsl](file://common/src/backend/resources/assets/flywheel/backend/glsl/uniforms/frame.glsl)
- [uniforms.glsl](file://common/src/backend/resources/assets/flywheel/backend/glsl/uniforms/uniforms.glsl)
- [matrices.glsl](file://common/src/backend/resources/assets/flywheel/backend/glsl/instancing/matrices.glsl)
- [main.vert](file://common/src/backend/resources/assets/flywheel/backend/glsl/instancing/main.vert)

章节来源
- [frame.glsl](file://common/src/backend/resources/assets/flywheel/backend/glsl/uniforms/frame.glsl)
- [uniforms.glsl](file://common/src/backend/resources/assets/flywheel/backend/glsl/uniforms/uniforms.glsl)
- [matrices.glsl](file://common/src/backend/resources/assets/flywheel/backend/glsl/instancing/matrices.glsl)
- [main.vert](file://common/src/backend/resources/assets/flywheel/backend/glsl/instancing/main.vert)

### 矩阵变换数学原理与着色器用法
- 视图矩阵：将世界坐标变换到相机坐标系，通常由相机位置与朝向构建（如lookAt）。
- 投影矩阵：将相机坐标变换到裁剪空间，透视投影引入深度非线性压缩。
- 组合顺序：顶点坐标先乘以视图矩阵，再乘以投影矩阵，得到裁剪空间坐标。
- 着色器中使用：在main.vert中读取帧统一变量提供的矩阵，对每个顶点执行变换；片段着色器可进一步使用投影信息做深度相关处理。

```mermaid
flowchart TD
VIn["输入顶点 v_world"] --> VMul["v_view = View * v_world"]
VMul --> PMul["v_clip = Projection * v_view"]
PMul --> NDC["v_ndc = v_clip.xyz / v_clip.w"]
NDC --> Raster["光栅化与片段着色"]
```

图表来源
- [matrices.glsl](file://common/src/backend/resources/assets/flywheel/backend/glsl/instancing/matrices.glsl)
- [main.vert](file://common/src/backend/resources/assets/flywheel/backend/glsl/instancing/main.vert)

章节来源
- [matrices.glsl](file://common/src/backend/resources/assets/flywheel/backend/glsl/instancing/matrices.glsl)
- [main.vert](file://common/src/backend/resources/assets/flywheel/backend/glsl/instancing/main.vert)

### 帧同步机制、时间精度与多帧渲染
- 帧同步
  - 引擎在每帧开始时锁定时间基准，确保所有绘制Pass共享相同的帧时间。
  - DrawManager在提交绘制前统一更新UniformBuffer，避免跨Pass不一致。
- 时间精度
  - 使用高精度计时源（如纳秒级时钟）累积为秒，减少累积误差。
  - 必要时对帧时间进行平滑滤波，避免突变导致视觉抖动。
- 多帧渲染
  - 对于延迟管线或多Pass场景，同一帧内的多个Pass复用相同的FrameUniforms。
  - 若需要跨帧插值（如动画过渡），可在上层存储上一帧值并进行线性插值。

章节来源
- [EngineImpl.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/EngineImpl.java)
- [DrawManager.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/DrawManager.java)
- [UniformBuffer.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/uniform/UniformBuffer.java)

### 实用示例与最佳实践
- 示例1：在顶点着色器中将模型顶点变换到裁剪空间
  - 参考路径：[main.vert](file://common/src/backend/resources/assets/flywheel/backend/glsl/instancing/main.vert)
- 示例2：使用帧时间驱动粒子大小或透明度
  - 参考路径：[frame.glsl](file://common/src/backend/resources/assets/flywheel/backend/glsl/uniforms/frame.glsl)
- 示例3：组合视图与投影矩阵生成MVP
  - 参考路径：[matrices.glsl](file://common/src/backend/resources/assets/flywheel/backend/glsl/instancing/matrices.glsl)
- 最佳实践
  - 保持Java与GLSL字段顺序与类型一致，避免std140错位。
  - 每帧只更新必要字段，减少带宽占用。
  - 对频繁更新的矩阵使用缓存，避免重复计算。

章节来源
- [frame.glsl](file://common/src/backend/resources/assets/flywheel/backend/glsl/uniforms/frame.glsl)
- [matrices.glsl](file://common/src/backend/resources/assets/flywheel/backend/glsl/instancing/matrices.glsl)
- [main.vert](file://common/src/backend/resources/assets/flywheel/backend/glsl/instancing/main.vert)

## 依赖关系分析
FrameUniforms依赖引擎驱动层提供时间与相机状态，依赖底层UniformBuffer进行数据传输，依赖GLSL资源进行GPU侧访问。

```mermaid
graph LR
Engine["EngineImpl"] --> DM["DrawManager"]
DM --> FU["FrameUniforms"]
FU --> UB["UniformBuffer"]
UB --> GLSL["frame.glsl / uniforms.glsl"]
GLSL --> VS["main.vert"]
```

图表来源
- [EngineImpl.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/EngineImpl.java)
- [DrawManager.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/DrawManager.java)
- [FrameUniforms.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/uniform/FrameUniforms.java)
- [UniformBuffer.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/uniform/UniformBuffer.java)
- [frame.glsl](file://common/src/backend/resources/assets/flywheel/backend/glsl/uniforms/frame.glsl)
- [uniforms.glsl](file://common/src/backend/resources/assets/flywheel/backend/glsl/uniforms/uniforms.glsl)
- [main.vert](file://common/src/backend/resources/assets/flywheel/backend/glsl/instancing/main.vert)

章节来源
- [EngineImpl.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/EngineImpl.java)
- [DrawManager.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/DrawManager.java)
- [FrameUniforms.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/uniform/FrameUniforms.java)
- [UniformBuffer.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/uniform/UniformBuffer.java)
- [frame.glsl](file://common/src/backend/resources/assets/flywheel/backend/glsl/uniforms/frame.glsl)
- [uniforms.glsl](file://common/src/backend/resources/assets/flywheel/backend/glsl/uniforms/uniforms.glsl)
- [main.vert](file://common/src/backend/resources/assets/flywheel/backend/glsl/instancing/main.vert)

## 性能考虑
- 减少更新频率：仅当相机或时间变化时更新相应字段。
- 合并写入：将多个统一变量合并到单个UniformBuffer，降低绑定开销。
- 避免重复计算：缓存视图/投影矩阵结果，跨Pass复用。
- 使用std140对齐：确保Java与GLSL布局一致，避免运行时重排带来的额外成本。
- 批处理绘制：结合实例化渲染，减少CPU-GPU同步点。

## 故障排查指南
- 现象：画面拉伸或透视异常
  - 检查投影矩阵是否正确设置，确认宽高比与近远裁剪面。
  - 参考路径：[matrices.glsl](file://common/src/backend/resources/assets/flywheel/backend/glsl/instancing/matrices.glsl)
- 现象：动画卡顿或跳变
  - 检查帧时间是否连续，避免时钟回拨或大间隔采样。
  - 参考路径：[frame.glsl](file://common/src/backend/resources/assets/flywheel/backend/glsl/uniforms/frame.glsl)
- 现象：着色器崩溃或无效值
  - 核对Java与GLSL字段顺序、类型与对齐，确保std140一致。
  - 参考路径：[UniformBuffer.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/uniform/UniformBuffer.java)、[Std140UniformWriterCursor.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/uniform/Std140UniformWriterCursor.java)
- 现象：多Pass不一致
  - 确保同一帧内所有Pass使用相同的FrameUniforms快照。
  - 参考路径：[DrawManager.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/DrawManager.java)

章节来源
- [matrices.glsl](file://common/src/backend/resources/assets/flywheel/backend/glsl/instancing/matrices.glsl)
- [frame.glsl](file://common/src/backend/resources/assets/flywheel/backend/glsl/uniforms/frame.glsl)
- [UniformBuffer.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/uniform/UniformBuffer.java)
- [Std140UniformWriterCursor.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/uniform/Std140UniformWriterCursor.java)
- [DrawManager.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/DrawManager.java)

## 结论
FrameUniforms是Flywheel渲染管线中连接CPU与GPU的关键纽带，通过严格的std140布局与高效的更新流程，确保每帧的时间与矩阵状态准确传递到着色器。遵循本文的更新策略、数学原理与实践建议，可实现稳定、高性能且易于维护的帧统一变量系统。

## 附录
- 相关API与资源路径
  - Java实现：[FrameUniforms.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/uniform/FrameUniforms.java)
  - GLSL定义：[frame.glsl](file://common/src/backend/resources/assets/flywheel/backend/glsl/uniforms/frame.glsl)、[uniforms.glsl](file://common/src/backend/resources/assets/flywheel/backend/glsl/uniforms/uniforms.glsl)、[matrices.glsl](file://common/src/backend/resources/assets/flywheel/backend/glsl/instancing/matrices.glsl)
  - 着色器入口：[main.vert](file://common/src/backend/resources/assets/flywheel/backend/glsl/instancing/main.vert)
  - 引擎驱动：[EngineImpl.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/EngineImpl.java)、[DrawManager.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/DrawManager.java)
  - 底层缓冲：[UniformBuffer.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/uniform/UniformBuffer.java)、[Std140UniformWriterCursor.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/uniform/Std140UniformWriterCursor.java)
  - 投影捕获：[ProjectionMatrixCapture.java](file://common/src/main/java/dev/engine_room/flywheel/impl/ProjectionMatrixCapture.java)