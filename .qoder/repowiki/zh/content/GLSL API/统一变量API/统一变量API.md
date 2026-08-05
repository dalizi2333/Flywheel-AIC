# 统一变量API

<cite>
**本文引用的文件**   
- [Uniforms.java](file://common/src/main/java/dev/engine_room/flywheel/backend/engine/uniform/Uniforms.java)
- [FrameUniforms.java](file://common/src/main/java/dev/engine_room/flywheel/backend/engine/uniform/FrameUniforms.java)
- [LevelUniforms.java](file://common/src/main/java/dev/engine_room/flywheel/backend/engine/uniform/LevelUniforms.java)
- [PlayerUniforms.java](file://common/src/main/java/dev/engine_room/flywheel/backend/engine/uniform/PlayerUniforms.java)
- [FogUniforms.java](file://common/src/main/java/dev/engine_room/flywheel/backend/engine/uniform/FogUniforms.java)
- [OptionsUniforms.java](file://common/src/main/java/dev/engine_room/flywheel/backend/engine/uniform/OptionsUniforms.java)
- [MaterialBlock.java](file://common/src/main/java/dev/engine_room/flywheel/backend/engine/uniform/MaterialBlock.java)
- [UniformBuffer.java](file://common/src/main/java/dev/engine_room/flywheel/backend/engine/uniform/UniformBuffer.java)
- [UniformWriter.java](file://common/src/main/java/dev/engine_room/flywheel/backend/engine/uniform/UniformWriter.java)
- [Std140UniformWriterCursor.java](file://common/src/main/java/dev/engine_room/flywheel/backend/engine/uniform/Std140UniformWriterCursor.java)
- [RawUniformWriterCursor.java](file://common/src/main/java/dev/engine_room/flywheel/backend/engine/uniform/RawUniformWriterCursor.java)
- [Layout.java](file://common/src/api/java/dev/engine_room/flywheel/api/layout/Layout.java)
- [LayoutBuilder.java](file://common/src/api/java/dev/engine_room/flywheel/api/layout/LayoutBuilder.java)
- [ElementType.java](file://common/src/api/java/dev/engine_room/flywheel/api/layout/ElementType.java)
- [ArrayElementType.java](file://common/src/api/java/dev/engine_room/flywheel/api/layout/ArrayElementType.java)
- [VectorElementType.java](file://common/src/api/java/dev/engine_room/flywheel/api/layout/VectorElementType.java)
- [MatrixElementType.java](file://common/src/api/java/dev/engine_room/flywheel/api/layout/MatrixElementType.java)
- [ScalarElementType.java](file://common/src/api/java/dev/engine_room/flywheel/api/layout/ScalarElementType.java)
- [FloatRepr.java](file://common/src/api/java/dev/engine_room/flywheel/api/layout/FloatRepr.java)
- [IntegerRepr.java](file://common/src/api/java/dev/engine_room/flywheel/api/layout/IntegerRepr.java)
- [UnsignedIntegerRepr.java](file://common/src/api/java/dev/engine_room/flywheel/api/layout/UnsignedIntegerRepr.java)
- [ValueRepr.java](file://common/src/api/java/dev/engine_room/flywheel/api/layout/ValueRepr.java)
- [LayoutImpl.java](file://common/src/main/java/dev/engine_room/flywheel/impl/layout/LayoutImpl.java)
- [LayoutBuilderImpl.java](file://common/src/main/java/dev/engine_room/flywheel/impl/layout/LayoutBuilderImpl.java)
- [LayoutInterpreter.java](file://common/src/main/java/dev/engine_room/flywheel/backend/compile/LayoutInterpreter.java)
- [FlwPrograms.java](file://common/src/main/java/dev/engine_room/flywheel/backend/compile/FlwPrograms.java)
- [Pipelines.java](file://common/src/main/java/dev/engine_room/flywheel/backend/compile/Pipelines.java)
- [PipelineCompiler.java](file://common/src/main/java/dev/engine_room/flywheel/backend/compile/PipelineCompiler.java)
- [EngineImpl.java](file://common/src/main/java/dev/engine_room/flywheel/backend/engine/EngineImpl.java)
- [DrawManager.java](file://common/src/main/java/dev/engine_room/flywheel/backend/engine/DrawManager.java)
- [InstancedDrawManager.java](file://common/src/main/java/dev/engine_room/flywheel/backend/engine/instancing/InstancedDrawManager.java)
- [uniforms.glsl](file://common/src/main/resources/assets/flywheel/backend/resources/assets/flywheel/internal/uniforms/uniforms.glsl)
- [frame.glsl](file://common/src/main/resources/assets/flywheel/backend/resources/assets/flywheel/internal/uniforms/frame.glsl)
- [level.glsl](file://common/src/main/resources/assets/flywheel/backend/resources/assets/flywheel/internal/uniforms/level.glsl)
- [player.glsl](file://common/src/main/resources/assets/flywheel/backend/resources/assets/flywheel/internal/uniforms/player.glsl)
- [fog.glsl](file://common/src/main/resources/assets/flywheel/backend/resources/assets/flywheel/internal/uniforms/fog.glsl)
- [options.glsl](file://common/src/main/resources/assets/flywheel/backend/resources/assets/flywheel/internal/uniforms/options.glsl)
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
本文件为 Flywheel 统一变量系统的完整 API 参考，聚焦于“统一变量”（Uniform）的类型、布局与更新机制。文档涵盖帧数据、层级信息、玩家状态、雾效和选项等统一变量的使用方法，并解释内存布局、更新流程与性能要点，帮助开发者高效地将数据传递到 GPU。

## 项目结构
Flywheel 的统一变量系统由三部分组成：
- API 层：定义布局描述类型（如 Layout、ElementType、ValueRepr 等），用于声明统一变量的结构与表示方式。
- 后端实现：提供布局解释器、写入器（UniformWriter）、标准 140 游标（Std140UniformWriterCursor）以及具体 Uniform 块封装（Frame/Level/Player/Fog/Options 等）。
- 资源侧 GLSL：定义 Shader 中对应的 uniform 结构体与布局，确保 CPU 与 GPU 布局一致。

```mermaid
graph TB
subgraph "API 层"
L["Layout / LayoutBuilder"]
ET["ElementType / ValueRepr"]
end
subgraph "后端实现"
LI["LayoutInterpreter"]
UW["UniformWriter / Std140UniformWriterCursor"]
UB["UniformBuffer"]
UBlocks["Frame/Level/Player/Fog/Options/MaterialBlock"]
end
subgraph "GLSL 资源"
UGLSL["uniforms.glsl"]
FGLSL["frame.glsl"]
LGLSL["level.glsl"]
PGLSL["player.glsl"]
GGLSL["fog.glsl"]
OGLSL["options.glsl"]
end
L --> LI
ET --> LI
LI --> UW
UW --> UB
UBlocks --> UW
UGLSL --> LI
FGLSL --> LI
LGLSL --> LI
PGLSL --> LI
GGLSL --> LI
OGLSL --> LI
```

**图示来源**
- [Layout.java](file://common/src/api/java/dev/engine_room/flywheel/api/layout/Layout.java)
- [LayoutBuilder.java](file://common/src/api/java/dev/engine_room/flywheel/api/layout/LayoutBuilder.java)
- [ElementType.java](file://common/src/api/java/dev/engine_room/flywheel/api/layout/ElementType.java)
- [ValueRepr.java](file://common/src/api/java/dev/engine_room/flywheel/api/layout/ValueRepr.java)
- [LayoutInterpreter.java](file://common/src/main/java/dev/engine_room/flywheel/backend/compile/LayoutInterpreter.java)
- [UniformWriter.java](file://common/src/main/java/dev/engine_room/flywheel/backend/engine/uniform/UniformWriter.java)
- [Std140UniformWriterCursor.java](file://common/src/main/java/dev/engine_room/flywheel/backend/engine/uniform/Std140UniformWriterCursor.java)
- [UniformBuffer.java](file://common/src/main/java/dev/engine_room/flywheel/backend/engine/uniform/UniformBuffer.java)
- [uniforms.glsl](file://common/src/main/resources/assets/flywheel/backend/resources/assets/flywheel/internal/uniforms/uniforms.glsl)
- [frame.glsl](file://common/src/main/resources/assets/flywheel/backend/resources/assets/flywheel/internal/uniforms/frame.glsl)
- [level.glsl](file://common/src/main/resources/assets/flywheel/backend/resources/assets/flywheel/internal/uniforms/level.glsl)
- [player.glsl](file://common/src/main/resources/assets/flywheel/backend/resources/assets/flywheel/internal/uniforms/player.glsl)
- [fog.glsl](file://common/src/main/resources/assets/flywheel/backend/resources/assets/flywheel/internal/uniforms/fog.glsl)
- [options.glsl](file://common/src/main/resources/assets/flywheel/backend/resources/assets/flywheel/internal/uniforms/options.glsl)

**章节来源**
- [Layout.java](file://common/src/api/java/dev/engine_room/flywheel/api/layout/Layout.java)
- [LayoutBuilder.java](file://common/src/api/java/dev/engine_room/flywheel/api/layout/LayoutBuilder.java)
- [ElementType.java](file://common/src/api/java/dev/engine_room/flywheel/api/layout/ElementType.java)
- [ValueRepr.java](file://common/src/api/java/dev/engine_room/flywheel/api/layout/ValueRepr.java)
- [LayoutInterpreter.java](file://common/src/main/java/dev/engine_room/flywheel/backend/compile/LayoutInterpreter.java)
- [UniformWriter.java](file://common/src/main/java/dev/engine_room/flywheel/backend/engine/uniform/UniformWriter.java)
- [Std140UniformWriterCursor.java](file://common/src/main/java/dev/engine_room/flywheel/backend/engine/uniform/Std140UniformWriterCursor.java)
- [UniformBuffer.java](file://common/src/main/java/dev/engine_room/flywheel/backend/engine/uniform/UniformBuffer.java)
- [uniforms.glsl](file://common/src/main/resources/assets/flywheel/backend/resources/assets/flywheel/internal/uniforms/uniforms.glsl)
- [frame.glsl](file://common/src/main/resources/assets/flywheel/backend/resources/assets/flywheel/internal/uniforms/frame.glsl)
- [level.glsl](file://common/src/main/resources/assets/flywheel/backend/resources/assets/flywheel/internal/uniforms/level.glsl)
- [player.glsl](file://common/src/main/resources/assets/flywheel/backend/resources/assets/flywheel/internal/uniforms/player.glsl)
- [fog.glsl](file://common/src/main/resources/assets/flywheel/backend/resources/assets/flywheel/internal/uniforms/fog.glsl)
- [options.glsl](file://common/src/main/resources/assets/flywheel/backend/resources/assets/flywheel/internal/uniforms/options.glsl)

## 核心组件
- 布局描述（API）
  - Layout：描述一个 uniform 块的字段顺序、对齐与大小，供解释器生成偏移表。
  - LayoutBuilder：构建 Layout 的便捷接口，支持添加标量、向量、矩阵、数组等元素。
  - ElementType/ValueRepr：定义数据类型与数值表示（浮点、整型、无符号整型等）。
- 布局解释器（后端）
  - LayoutInterpreter：根据 Layout 与 GLSL 源解析结果，计算每个字段的字节偏移与步长，保证 CPU/GPU 布局一致。
- 写入器与缓冲（后端）
  - UniformWriter：统一的写入接口，屏蔽底层格式差异。
  - Std140UniformWriterCursor：基于 std140 规则的写入游标，处理对齐与打包。
  - RawUniformWriterCursor：原始写入游标，适用于非 std140 或自定义布局。
  - UniformBuffer：管理 GPU 缓冲对象与上传数据。
- 统一变量块封装（后端）
  - FrameUniforms：帧时间、帧计数等每帧变化的全局数据。
  - LevelUniforms：世界坐标、区块范围、光照采样器等与层级相关的数据。
  - PlayerUniforms：摄像机位置、视角方向、视锥体参数等玩家/相机状态。
  - FogUniforms：雾的颜色、密度、模式等渲染效果参数。
  - OptionsUniforms：画质选项、后处理开关等用户设置。
  - MaterialBlock：材质相关的统一变量集合（颜色、纹理索引、混合模式等）。

**章节来源**
- [Layout.java](file://common/src/api/java/dev/engine_room/flywheel/api/layout/Layout.java)
- [LayoutBuilder.java](file://common/src/api/java/dev/engine_room/flywheel/api/layout/LayoutBuilder.java)
- [ElementType.java](file://common/src/api/java/dev/engine_room/flywheel/api/layout/ElementType.java)
- [ValueRepr.java](file://common/src/api/java/dev/engine_room/flywheel/api/layout/ValueRepr.java)
- [LayoutInterpreter.java](file://common/src/main/java/dev/engine_room/flywheel/backend/compile/LayoutInterpreter.java)
- [UniformWriter.java](file://common/src/main/java/dev/engine_room/flywheel/backend/engine/uniform/UniformWriter.java)
- [Std140UniformWriterCursor.java](file://common/src/main/java/dev/engine_room/flywheel/backend/engine/uniform/Std140UniformWriterCursor.java)
- [RawUniformWriterCursor.java](file://common/src/main/java/dev/engine_room/flywheel/backend/engine/uniform/RawUniformWriterCursor.java)
- [UniformBuffer.java](file://common/src/main/java/dev/engine_room/flywheel/backend/engine/uniform/UniformBuffer.java)
- [FrameUniforms.java](file://common/src/main/java/dev/engine_room/flywheel/backend/engine/uniform/FrameUniforms.java)
- [LevelUniforms.java](file://common/src/main/java/dev/engine_room/flywheel/backend/engine/uniform/LevelUniforms.java)
- [PlayerUniforms.java](file://common/src/main/java/dev/engine_room/flywheel/backend/engine/uniform/PlayerUniforms.java)
- [FogUniforms.java](file://common/src/main/java/dev/engine_room/flywheel/backend/engine/uniform/FogUniforms.java)
- [OptionsUniforms.java](file://common/src/main/java/dev/engine_room/flywheel/backend/engine/uniform/OptionsUniforms.java)
- [MaterialBlock.java](file://common/src/main/java/dev/engine_room/flywheel/backend/engine/uniform/MaterialBlock.java)

## 架构总览
下图展示了从 Java 端布局定义到 GPU 缓冲更新的完整调用链，包括布局解释、写入与绑定过程。

```mermaid
sequenceDiagram
participant App as "应用代码"
participant Builder as "LayoutBuilder"
participant Interpreter as "LayoutInterpreter"
participant Writer as "UniformWriter"
participant Buffer as "UniformBuffer"
participant Driver as "驱动/管线"
App->>Builder : "构建 Layout字段/类型/对齐"
Builder-->>App : "Layout 实例"
App->>Interpreter : "解析 Layout + GLSL 源"
Interpreter-->>App : "偏移表/步长"
App->>Writer : "按偏移写入数据"
Writer->>Buffer : "提交到 GPU 缓冲"
App->>Driver : "绑定 Uniform 缓冲到着色器"
Driver-->>App : "完成绘制"
```

**图示来源**
- [LayoutBuilder.java](file://common/src/api/java/dev/engine_room/flywheel/api/layout/LayoutBuilder.java)
- [LayoutInterpreter.java](file://common/src/main/java/dev/engine_room/flywheel/backend/compile/LayoutInterpreter.java)
- [UniformWriter.java](file://common/src/main/java/dev/engine_room/flywheel/backend/engine/uniform/UniformWriter.java)
- [UniformBuffer.java](file://common/src/main/java/dev/engine_room/flywheel/backend/engine/uniform/UniformBuffer.java)
- [FlwPrograms.java](file://common/src/main/java/dev/engine_room/flywheel/backend/compile/FlwPrograms.java)
- [Pipelines.java](file://common/src/main/java/dev/engine_room/flywheel/backend/compile/Pipelines.java)
- [PipelineCompiler.java](file://common/src/main/java/dev/engine_room/flywheel/backend/compile/PipelineCompiler.java)

## 详细组件分析

### 布局与类型系统（API）
- Layout：描述 uniform 块的结构，包含字段名、类型、数组维度、对齐要求等。
- LayoutBuilder：提供流畅 API 以声明字段，内部累积为 Layout。
- ElementType：基础类型（标量、向量、矩阵、数组）的抽象。
- ValueRepr：数值表示（浮点、整型、无符号整型），影响写入时的编码与对齐。

```mermaid
classDiagram
class Layout {
+字段列表
+对齐规则
+大小计算()
}
class LayoutBuilder {
+添加标量()
+添加向量()
+添加矩阵()
+添加数组()
+构建()
}
class ElementType {
<<interface>>
}
class ScalarElementType
class VectorElementType
class MatrixElementType
class ArrayElementType
class ValueRepr {
<<interface>>
}
class FloatRepr
class IntegerRepr
class UnsignedIntegerRepr
LayoutBuilder --> Layout : "创建"
ElementType <|-- ScalarElementType
ElementType <|-- VectorElementType
ElementType <|-- MatrixElementType
ElementType <|-- ArrayElementType
ValueRepr <|-- FloatRepr
ValueRepr <|-- IntegerRepr
ValueRepr <|-- UnsignedIntegerRepr
```

**图示来源**
- [Layout.java](file://common/src/api/java/dev/engine_room/flywheel/api/layout/Layout.java)
- [LayoutBuilder.java](file://common/src/api/java/dev/engine_room/flywheel/api/layout/LayoutBuilder.java)
- [ElementType.java](file://common/src/api/java/dev/engine_room/flywheel/api/layout/ElementType.java)
- [ScalarElementType.java](file://common/src/api/java/dev/engine_room/flywheel/api/layout/ScalarElementType.java)
- [VectorElementType.java](file://common/src/api/java/dev/engine_room/flywheel/api/layout/VectorElementType.java)
- [MatrixElementType.java](file://common/src/api/java/dev/engine_room/flywheel/api/layout/MatrixElementType.java)
- [ArrayElementType.java](file://common/src/api/java/dev/engine_room/flywheel/api/layout/ArrayElementType.java)
- [ValueRepr.java](file://common/src/api/java/dev/engine_room/flywheel/api/layout/ValueRepr.java)
- [FloatRepr.java](file://common/src/api/java/dev/engine_room/flywheel/api/layout/FloatRepr.java)
- [IntegerRepr.java](file://common/src/api/java/dev/engine_room/flywheel/api/layout/IntegerRepr.java)
- [UnsignedIntegerRepr.java](file://common/src/api/java/dev/engine_room/flywheel/api/layout/UnsignedIntegerRepr.java)

**章节来源**
- [Layout.java](file://common/src/api/java/dev/engine_room/flywheel/api/layout/Layout.java)
- [LayoutBuilder.java](file://common/src/api/java/dev/engine_room/flywheel/api/layout/LayoutBuilder.java)
- [ElementType.java](file://common/src/api/java/dev/engine_room/flywheel/api/layout/ElementType.java)
- [ValueRepr.java](file://common/src/api/java/dev/engine_room/flywheel/api/layout/ValueRepr.java)

### 布局解释器与写入器（后端）
- LayoutInterpreter：结合 GLSL 源与 Layout 解析，生成偏移表，确保 CPU/GPU 布局一致。
- UniformWriter：统一写入接口，屏蔽 std140/raw 差异。
- Std140UniformWriterCursor：遵循 std140 的对齐与打包规则，适合大多数 OpenGL 场景。
- RawUniformWriterCursor：直接写入原始字节，适用于特殊需求。

```mermaid
flowchart TD
Start(["开始"]) --> Parse["解析 GLSL 源与 Layout"]
Parse --> Offsets["计算字段偏移与步长"]
Offsets --> ChooseWriter{"选择写入器"}
ChooseWriter --> |std140| Std140["Std140UniformWriterCursor"]
ChooseWriter --> |raw| Raw["RawUniformWriterCursor"]
Std140 --> Write["按偏移写入数据"]
Raw --> Write
Write --> Upload["提交到 UniformBuffer"]
Upload --> End(["结束"])
```

**图示来源**
- [LayoutInterpreter.java](file://common/src/main/java/dev/engine_room/flywheel/backend/compile/LayoutInterpreter.java)
- [UniformWriter.java](file://common/src/main/java/dev/engine_room/flywheel/backend/engine/uniform/UniformWriter.java)
- [Std140UniformWriterCursor.java](file://common/src/main/java/dev/engine_room/flywheel/backend/engine/uniform/Std140UniformWriterCursor.java)
- [RawUniformWriterCursor.java](file://common/src/main/java/dev/engine_room/flywheel/backend/engine/uniform/RawUniformWriterCursor.java)
- [UniformBuffer.java](file://common/src/main/java/dev/engine_room/flywheel/backend/engine/uniform/UniformBuffer.java)

**章节来源**
- [LayoutInterpreter.java](file://common/src/main/java/dev/engine_room/flywheel/backend/compile/LayoutInterpreter.java)
- [UniformWriter.java](file://common/src/main/java/dev/engine_room/flywheel/backend/engine/uniform/UniformWriter.java)
- [Std140UniformWriterCursor.java](file://common/src/main/java/dev/engine_room/flywheel/backend/engine/uniform/Std140UniformWriterCursor.java)
- [RawUniformWriterCursor.java](file://common/src/main/java/dev/engine_room/flywheel/backend/engine/uniform/RawUniformWriterCursor.java)
- [UniformBuffer.java](file://common/src/main/java/dev/engine_room/flywheel/backend/engine/uniform/UniformBuffer.java)

### 统一变量块封装（Frame/Level/Player/Fog/Options/MaterialBlock）
这些类封装了具体的统一变量数据，并提供便捷的写入方法。它们通常对应 GLSL 中的 uniform 块结构，确保字段顺序与对齐一致。

```mermaid
classDiagram
class FrameUniforms {
+更新时间()
+写入(writer)
}
class LevelUniforms {
+更新层级数据()
+写入(writer)
}
class PlayerUniforms {
+更新相机状态()
+写入(writer)
}
class FogUniforms {
+更新雾参数()
+写入(writer)
}
class OptionsUniforms {
+更新选项()
+写入(writer)
}
class MaterialBlock {
+更新材质数据()
+写入(writer)
}
class UniformWriter {
<<interface>>
+写入标量()
+写入向量()
+写入矩阵()
+写入数组()
}
FrameUniforms --> UniformWriter : "使用"
LevelUniforms --> UniformWriter : "使用"
PlayerUniforms --> UniformWriter : "使用"
FogUniforms --> UniformWriter : "使用"
OptionsUniforms --> UniformWriter : "使用"
MaterialBlock --> UniformWriter : "使用"
```

**图示来源**
- [FrameUniforms.java](file://common/src/main/java/dev/engine_room/flywheel/backend/engine/uniform/FrameUniforms.java)
- [LevelUniforms.java](file://common/src/main/java/dev/engine_room/flywheel/backend/engine/uniform/LevelUniforms.java)
- [PlayerUniforms.java](file://common/src/main/java/dev/engine_room/flywheel/backend/engine/uniform/PlayerUniforms.java)
- [FogUniforms.java](file://common/src/main/java/dev/engine_room/flywheel/backend/engine/uniform/FogUniforms.java)
- [OptionsUniforms.java](file://common/src/main/java/dev/engine_room/flywheel/backend/engine/uniform/OptionsUniforms.java)
- [MaterialBlock.java](file://common/src/main/java/dev/engine_room/flywheel/backend/engine/uniform/MaterialBlock.java)
- [UniformWriter.java](file://common/src/main/java/dev/engine_room/flywheel/backend/engine/uniform/UniformWriter.java)

**章节来源**
- [FrameUniforms.java](file://common/src/main/java/dev/engine_room/flywheel/backend/engine/uniform/FrameUniforms.java)
- [LevelUniforms.java](file://common/src/main/java/dev/engine_room/flywheel/backend/engine/uniform/LevelUniforms.java)
- [PlayerUniforms.java](file://common/src/main/java/dev/engine_room/flywheel/backend/engine/uniform/PlayerUniforms.java)
- [FogUniforms.java](file://common/src/main/java/dev/engine_room/flywheel/backend/engine/uniform/FogUniforms.java)
- [OptionsUniforms.java](file://common/src/main/java/dev/engine_room/flywheel/backend/engine/uniform/OptionsUniforms.java)
- [MaterialBlock.java](file://common/src/main/java/dev/engine_room/flywheel/backend/engine/uniform/MaterialBlock.java)
- [UniformWriter.java](file://common/src/main/java/dev/engine_room/flywheel/backend/engine/uniform/UniformWriter.java)

### GLSL 资源与一致性
GLSL 资源定义了 Shader 端的 uniform 结构体，必须与 Java 端的 Layout 完全一致，否则会导致数据错位或渲染异常。关键文件包括 uniforms.glsl 与各模块的 glsl 文件（frame/level/player/fog/options）。

**章节来源**
- [uniforms.glsl](file://common/src/main/resources/assets/flywheel/backend/resources/assets/flywheel/internal/uniforms/uniforms.glsl)
- [frame.glsl](file://common/src/main/resources/assets/flywheel/backend/resources/assets/flywheel/internal/uniforms/frame.glsl)
- [level.glsl](file://common/src/main/resources/assets/flywheel/backend/resources/assets/flywheel/internal/uniforms/level.glsl)
- [player.glsl](file://common/src/main/resources/assets/flywheel/backend/resources/assets/flywheel/internal/uniforms/player.glsl)
- [fog.glsl](file://common/src/main/resources/assets/flywheel/backend/resources/assets/flywheel/internal/uniforms/fog.glsl)
- [options.glsl](file://common/src/main/resources/assets/flywheel/backend/resources/assets/flywheel/internal/uniforms/options.glsl)

## 依赖关系分析
- 布局解释器依赖 GLSL 源与 Layout，生成偏移表。
- 写入器依赖布局偏移表，按规则写入数据。
- 统一变量块封装依赖写入器，提供高层 API。
- 引擎与绘制管理器在渲染循环中更新统一变量并绑定到管线。

```mermaid
graph LR
GLSL["GLSL 源"] --> LI["LayoutInterpreter"]
Layout["Layout"] --> LI
LI --> Offsets["偏移表"]
Offsets --> UW["UniformWriter"]
UW --> UB["UniformBuffer"]
UBlocks["统一变量块"] --> UW
Engine["EngineImpl"] --> UBlocks
DrawMgr["DrawManager"] --> UB
```

**图示来源**
- [LayoutInterpreter.java](file://common/src/main/java/dev/engine_room/flywheel/backend/compile/LayoutInterpreter.java)
- [UniformWriter.java](file://common/src/main/java/dev/engine_room/flywheel/backend/engine/uniform/UniformWriter.java)
- [UniformBuffer.java](file://common/src/main/java/dev/engine_room/flywheel/backend/engine/uniform/UniformBuffer.java)
- [EngineImpl.java](file://common/src/main/java/dev/engine_room/flywheel/backend/engine/EngineImpl.java)
- [DrawManager.java](file://common/src/main/java/dev/engine_room/flywheel/backend/engine/DrawManager.java)

**章节来源**
- [LayoutInterpreter.java](file://common/src/main/java/dev/engine_room/flywheel/backend/compile/LayoutInterpreter.java)
- [UniformWriter.java](file://common/src/main/java/dev/engine_room/flywheel/backend/engine/uniform/UniformWriter.java)
- [UniformBuffer.java](file://common/src/main/java/dev/engine_room/flywheel/backend/engine/uniform/UniformBuffer.java)
- [EngineImpl.java](file://common/src/main/java/dev/engine_room/flywheel/backend/engine/EngineImpl.java)
- [DrawManager.java](file://common/src/main/java/dev/engine_room/flywheel/backend/engine/DrawManager.java)

## 性能考虑
- 最小化更新频率：仅对变化数据执行写入，避免每帧全量更新。
- 批量写入：合并多个统一变量块的写入操作，减少缓冲上传次数。
- 选择合适的写入器：std140 更通用且对齐规则明确；raw 仅在必要时使用。
- 避免频繁重建布局：布局应在初始化时构建并缓存。
- 合理组织数据：将高频更新数据与低频数据分离，降低带宽压力。

[本节为通用指导，不直接分析具体文件]

## 故障排查指南
- 数据错位：检查 GLSL 与 Java Layout 是否一致，确认字段顺序与对齐。
- 渲染异常：验证 UniformBuffer 是否正确绑定到着色器程序。
- 性能下降：检查是否每帧全量更新，优化写入策略。
- 平台差异：确认 std140 对齐在不同驱动上的行为一致。

**章节来源**
- [LayoutInterpreter.java](file://common/src/main/java/dev/engine_room/flywheel/backend/compile/LayoutInterpreter.java)
- [UniformBuffer.java](file://common/src/main/java/dev/engine_room/flywheel/backend/engine/uniform/UniformBuffer.java)
- [FlwPrograms.java](file://common/src/main/java/dev/engine_room/flywheel/backend/compile/FlwPrograms.java)
- [Pipelines.java](file://common/src/main/java/dev/engine_room/flywheel/backend/compile/Pipelines.java)

## 结论
Flywheel 的统一变量系统通过清晰的 API 与后端实现，提供了高效、一致的 GPU 数据传递机制。开发者应重点关注布局一致性、更新策略与性能优化，以确保渲染质量与效率。

[本节为总结性内容，不直接分析具体文件]

## 附录
- 最佳实践
  - 使用 LayoutBuilder 构建布局，避免手动计算偏移。
  - 优先使用 std140 写入器，确保跨平台兼容性。
  - 将统一变量块按更新频率分组，减少不必要的上传。
  - 在调试阶段启用日志输出，验证布局与数据一致性。

[本节为补充建议，不直接分析具体文件]