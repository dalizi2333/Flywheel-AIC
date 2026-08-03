# GLSL 着色器系统

<cite>
**本文引用的文件**   
- [README.md](file://README.md)
- [common/src/backend/glsl/ShaderSources.java](file://common/src/backend/glsl/ShaderSources.java)
- [common/src/backend/glsl/SourceComponent.java](file://common/src/backend/glsl/SourceComponent.java)
- [common/src/backend/glsl/Import.java](file://common/src/backend/glsl/Import.java)
- [common/src/backend/glsl/generate/GlslBuilder.java](file://common/src/backend/glsl/generate/GlslBuilder.java)
- [common/src/backend/glsl/generate/GlslUniformBlock.java](file://common/src/backend/glsl/generate/GlslUniformBlock.java)
- [common/src/backend/glsl/generate/GlslUniform.java](file://common/src/backend/glsl/generate/GlslUniform.java)
- [common/src/backend/glsl/generate/GlslVertexInput.java](file://common/src/backend/glsl/generate/GlslVertexInput.java)
- [common/src/backend/glsl/span/Span.java](file://common/src/backend/glsl/span/Span.java)
- [common/src/backend/glsl/span/ErrorSpan.java](file://common/src/backend/glsl/span/ErrorSpan.java)
- [common/src/backend/glsl/error/ErrorBuilder.java](file://common/src/backend/glsl/error/ErrorBuilder.java)
- [common/src/backend/glsl/error/ErrorLevel.java](file://common/src/backend/glsl/error/ErrorLevel.java)
- [common/src/backend/glsl/LoadResult.java](file://common/src/backend/glsl/LoadResult.java)
- [common/src/backend/glsl/LoadError.java](file://common/src/backend/glsl/LoadError.java)
- [common/src/backend/compile/core/Compilation.java](file://common/src/backend/compile/core/Compilation.java)
- [common/src/backend/compile/core/CompilationHarness.java](file://common/src/backend/compile/core/CompilationHarness.java)
- [common/src/backend/compile/core/ProgramLinker.java](file://common/src/backend/compile/core/ProgramLinker.java)
- [common/src/backend/compile/core/ShaderCache.java](file://common/src/backend/compile/core/ShaderCache.java)
- [common/src/backend/compile/core/FailedCompilation.java](file://common/src/backend/compile/core/FailedCompilation.java)
- [common/src/backend/compile/core/ShaderResult.java](file://common/src/backend/compile/core/ShaderResult.java)
- [common/src/backend/compile/PipelineCompiler.java](file://common/src/backend/compile/PipelineCompiler.java)
- [common/src/backend/glsl/GLSLVersion.java](file://common/src/backend/glsl/GLSLVersion.java)
- [common/src/backend/resources/assets/flywheel/internal/common.vert](file://common/src/backend/resources/assets/flywheel/internal/common.vert)
- [common/src/backend/resources/assets/flywheel/internal/common.frag](file://common/src/backend/resources/assets/flywheel/internal/common.frag)
- [common/src/backend/resources/assets/flywheel/internal/fullscreen.vert](file://common/src/backend/resources/assets/flywheel/internal/fullscreen.vert)
- [common/src/backend/resources/assets/flywheel/internal/api_impl.vert](file://common/src/backend/resources/assets/flywheel/internal/api_impl.vert)
- [common/src/backend/resources/assets/flywheel/internal/api_impl.frag](file://common/src/backend/resources/assets/flywheel/internal/api_impl.frag)
- [common/src/backend/resources/assets/flywheel/internal/uniforms/frame.glsl](file://common/src/backend/resources/assets/flywheel/internal/uniforms/frame.glsl)
- [common/src/backend/resources/assets/flywheel/internal/uniforms/options.glsl](file://common/src/backend/resources/assets/flywheel/internal/uniforms/options.glsl)
- [common/src/backend/resources/assets/flywheel/internal/uniforms/fog.glsl](file://common/src/backend/resources/assets/flywheel/internal/uniforms/fog.glsl)
- [common/src/backend/resources/assets/flywheel/internal/uniforms/level.glsl](file://common/src/backend/resources/assets/flywheel/internal/uniforms/level.glsl)
- [common/src/backend/resources/assets/flywheel/internal/uniforms/player.glsl](file://common/src/backend/resources/assets/flywheel/internal/uniforms/player.glsl)
- [common/src/backend/resources/assets/flywheel/internal/uniforms/uniforms.glsl](file://common/src/backend/resources/assets/flywheel/internal/uniforms/uniforms.glsl)
- [common/src/backend/resources/assets/flywheel/internal/material.glsl](file://common/src/backend/resources/assets/flywheel/internal/material.glsl)
- [common/src/backend/resources/assets/flywheel/internal/packed_material.glsl](file://common/src/backend/resources/assets/flywheel/internal/packed_material.glsl)
- [common/src/backend/resources/assets/flywheel/internal/diffuse.glsl](file://common/src/backend/resources/assets/flywheel/internal/diffuse.glsl)
- [common/src/backend/resources/assets/flywheel/internal/light_lut.glsl](file://common/src/backend/resources/assets/flywheel/internal/light_lut.glsl)
- [common/src/backend/resources/assets/flywheel/internal/oit_depth.frag](file://common/src/backend/resources/assets/flywheel/internal/oit_depth.frag)
- [common/src/backend/resources/assets/flywheel/internal/oit_composite.frag](file://common/src/backend/resources/assets/flywheel/internal/oit_composite.frag)
- [common/src/backend/resources/assets/flywheel/internal/depth.glsl](file://common/src/backend/resources/assets/flywheel/internal/depth.glsl)
- [common/src/backend/resources/assets/flywheel/internal/wavelet.glsl](file://common/src/backend/resources/assets/flywheel/internal/wavelet.glsl)
- [common/src/backend/resources/assets/flywheel/internal/colorizer.glsl](file://common/src/backend/resources/assets/flywheel/internal/colorizer.glsl)
- [common/src/backend/resources/assets/flywheel/internal/fog_distance.glsl](file://common/src/backend/resources/assets/flywheel/internal/fog_distance.glsl)
- [common/src/backend/resources/assets/flywheel/internal/components_header.frag](file://common/src/backend/resources/assets/flywheel/internal/components_header.frag)
- [common/src/backend/resources/assets/flywheel/internal/vertex_input.vert](file://common/src/backend/resources/assets/flywheel/internal/vertex_input.vert)
- [common/src/backend/resources/assets/flywheel/internal/indirect/main.vert](file://common/src/backend/resources/assets/flywheel/internal/indirect/main.vert)
- [common/src/backend/resources/assets/flywheel/internal/indirect/main.frag](file://common/src/backend/resources/assets/flywheel/internal/indirect/main.frag)
- [common/src/backend/resources/assets/flywheel/internal/instancing/main.vert](file://common/src/backend/resources/assets/flywheel/internal/instancing/main.vert)
- [common/src/backend/resources/assets/flywheel/internal/instancing/main.frag](file://common/src/backend/resources/assets/flywheel/internal/instancing/main.frag)
- [common/src/backend/resources/assets/flywheel/internal/indirect/buffer_bindings.glsl](file://common/src/backend/resources/assets/flywheel/internal/indirect/buffer_bindings.glsl)
- [common/src/backend/resources/assets/flywheel/internal/indirect/matrices.glsl](file://common/src/backend/resources/assets/flywheel/internal/indirect/matrices.glsl)
- [common/src/backend/resources/assets/flywheel/internal/indirect/model_descriptor.glsl](file://common/src/backend/resources/assets/flywheel/internal/indirect/model_descriptor.glsl)
- [common/src/backend/resources/assets/flywheel/internal/indirect/light.glsl](file://common/src/backend/resources/assets/flywheel/internal/indirect/light.glsl)
- [common/src/backend/resources/assets/flywheel/internal/indirect/cull.glsl](file://common/src/backend/resources/assets/flywheel/internal/indirect/cull.glsl)
- [common/src/backend/resources/assets/flywheel/internal/indirect/cull_api_impl.glsl](file://common/src/backend/resources/assets/flywheel/internal/indirect/cull_api_impl.glsl)
- [common/src/backend/resources/assets/flywheel/internal/indirect/draw_command.glsl](file://common/src/backend/resources/assets/flywheel/internal/indirect/draw_command.glsl)
- [common/src/backend/resources/assets/flywheel/internal/indirect/scatter.glsl](file://common/src/backend/resources/assets/flywheel/internal/indirect/scatter.glsl)
- [common/src/backend/resources/assets/flywheel/internal/indirect/downsample_first.glsl](file://common/src/backend/resources/assets/flywheel/internal/indirect/downsample_first.glsl)
- [common/src/backend/resources/assets/flywheel/internal/indirect/downsample_second.glsl](file://common/src/backend/resources/assets/flywheel/internal/indirect/downsample_second.glsl)
- [common/src/backend/resources/assets/flywheel/internal/indirect/apply.glsl](file://common/src/backend/resources/assets/flywheel/internal/indirect/apply.glsl)
- [common/src/backend/resources/assets/flywheel/internal/indirect/downsample.glsl](file://common/src/backend/resources/assets/flywheel/internal/indirect/downsample.glsl)
- [common/src/backend/engine/uniform/UniformBuffer.java](file://common/src/backend/engine/uniform/UniformBuffer.java)
- [common/src/backend/engine/uniform/UniformWriter.java](file://common/src/backend/engine/uniform/UniformWriter.java)
- [common/src/backend/engine/uniform/Uniforms.java](file://common/src/backend/engine/uniform/Uniforms.java)
- [common/src/backend/engine/uniform/FogUniforms.java](file://common/src/backend/engine/uniform/FogUniforms.java)
- [common/src/backend/engine/uniform/FrameUniforms.java](file://common/src/backend/engine/uniform/FrameUniforms.java)
- [common/src/backend/engine/uniform/OptionsUniforms.java](file://common/src/backend/engine/uniform/OptionsUniforms.java)
- [common/src/backend/engine/uniform/LevelUniforms.java](file://common/src/backend/engine/uniform/LevelUniforms.java)
- [common/src/backend/engine/uniform/PlayerUniforms.java](file://common/src/backend/engine/uniform/PlayerUniforms.java)
- [common/src/backend/glsl/generate/GlslFn.java](file://common/src/backend/glsl/generate/GlslFn.java)
- [common/src/backend/glsl/generate/GlslExpr.java](file://common/src/backend/glsl/generate/GlslExpr.java)
- [common/src/backend/glsl/generate/GlslStmt.java](file://common/src/backend/glsl/generate/GlslStmt.java)
- [common/src/backend/glsl/generate/GlslStruct.java](file://common/src/backend/glsl/generate/GlslStruct.java)
- [common/src/backend/glsl/generate/BinOp.java](file://common/src/backend/glsl/generate/BinOp.java)
- [common/src/backend/glsl/generate/FnSignature.java](file://common/src/backend/glsl/generate/FnSignature.java)
- [common/src/backend/glsl/generate/GlslBlock.java](file://common/src/backend/glsl/generate/GlslBlock.java)
- [common/src/backend/glsl/generate/GlslSwitch.java](file://common/src/backend/glsl/generate/GlslSwitch.java)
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
本文件系统性梳理 Flywheel 的 GLSL 着色器子系统，覆盖源码组织、编译与链接流程、生命周期管理、内置阶段（顶点/片段/几何/计算）使用方法、统一变量系统（uniform 块定义、绑定与更新）、依赖管理与宏/条件编译、错误诊断、常用模式示例（光照、材质、后处理、粒子）、缓存与热重载、调试工具以及性能优化与常见问题排查。文档面向不同技术背景的读者，提供从高层概览到代码级细节的分层说明，并辅以可视化图示帮助理解。

## 项目结构
着色器系统围绕“源码加载与预处理”“构建与生成”“编译与链接”“运行时绑定与更新”四大层次展开：
- 源码与资源
  - 内置 GLSL 片段与着色器位于 resources 下，按功能模块划分（如 internal、internal/indirect、internal/instancing、internal/uniforms）。
  - 公共接口与工具类位于 backend/glsl 与 backend/compile 等包中。
- 构建与生成
  - GlslBuilder 及其相关生成器负责将结构化描述转换为 GLSL 文本，支持 uniform、顶点输入、函数与表达式等。
- 编译与链接
  - Compilation/CompilationHarness/ProgramLinker 负责将源码组装为可执行程序对象，并与 GPU 驱动交互完成编译与链接。
- 运行时
  - UniformBuffer/UniformWriter/Uniforms 负责 CPU 侧数据准备与 GPU 统一变量的绑定与更新。

```mermaid
graph TB
subgraph "源码与资源"
R1["resources/internal/*.vert/.frag"]
R2["resources/internal/uniforms/*.glsl"]
R3["resources/internal/indirect/*"]
R4["resources/internal/instancing/*"]
end
subgraph "加载与预处理"
L1["ShaderSources"]
L2["SourceComponent"]
L3["Import"]
end
subgraph "构建与生成"
G1["GlslBuilder"]
G2["GlslUniformBlock"]
G3["GlslUniform"]
G4["GlslVertexInput"]
end
subgraph "编译与链接"
C1["Compilation"]
C2["CompilationHarness"]
C3["ProgramLinker"]
C4["ShaderCache"]
end
subgraph "运行时"
U1["UniformBuffer"]
U2["UniformWriter"]
U3["Uniforms"]
end
R1 --> L1
R2 --> L1
R3 --> L1
R4 --> L1
L1 --> L2
L2 --> L3
L3 --> G1
G1 --> G2
G1 --> G3
G1 --> G4
G1 --> C1
C1 --> C2
C2 --> C3
C3 --> C4
C3 --> U1
U1 --> U2
U2 --> U3
```

图表来源
- [common/src/backend/glsl/ShaderSources.java](file://common/src/backend/glsl/ShaderSources.java)
- [common/src/backend/glsl/SourceComponent.java](file://common/src/backend/glsl/SourceComponent.java)
- [common/src/backend/glsl/Import.java](file://common/src/backend/glsl/Import.java)
- [common/src/backend/glsl/generate/GlslBuilder.java](file://common/src/backend/glsl/generate/GlslBuilder.java)
- [common/src/backend/glsl/generate/GlslUniformBlock.java](file://common/src/backend/glsl/generate/GlslUniformBlock.java)
- [common/src/backend/glsl/generate/GlslUniform.java](file://common/src/backend/glsl/generate/GlslUniform.java)
- [common/src/backend/glsl/generate/GlslVertexInput.java](file://common/src/backend/glsl/generate/GlslVertexInput.java)
- [common/src/backend/compile/core/Compilation.java](file://common/src/backend/compile/core/Compilation.java)
- [common/src/backend/compile/core/CompilationHarness.java](file://common/src/backend/compile/core/CompilationHarness.java)
- [common/src/backend/compile/core/ProgramLinker.java](file://common/src/backend/compile/core/ProgramLinker.java)
- [common/src/backend/compile/core/ShaderCache.java](file://common/src/backend/compile/core/ShaderCache.java)
- [common/src/backend/engine/uniform/UniformBuffer.java](file://common/src/backend/engine/uniform/UniformBuffer.java)
- [common/src/backend/engine/uniform/UniformWriter.java](file://common/src/backend/engine/uniform/UniformWriter.java)
- [common/src/backend/engine/uniform/Uniforms.java](file://common/src/backend/engine/uniform/Uniforms.java)

章节来源
- [common/src/backend/glsl/ShaderSources.java](file://common/src/backend/glsl/ShaderSources.java)
- [common/src/backend/glsl/SourceComponent.java](file://common/src/backend/glsl/SourceComponent.java)
- [common/src/backend/glsl/Import.java](file://common/src/backend/glsl/Import.java)
- [common/src/backend/glsl/generate/GlslBuilder.java](file://common/src/backend/glsl/generate/GlslBuilder.java)
- [common/src/backend/compile/core/Compilation.java](file://common/src/backend/compile/core/Compilation.java)
- [common/src/backend/compile/core/CompilationHarness.java](file://common/src/backend/compile/core/CompilationHarness.java)
- [common/src/backend/compile/core/ProgramLinker.java](file://common/src/backend/compile/core/ProgramLinker.java)
- [common/src/backend/compile/core/ShaderCache.java](file://common/src/backend/compile/core/ShaderCache.java)
- [common/src/backend/engine/uniform/UniformBuffer.java](file://common/src/backend/engine/uniform/UniformBuffer.java)
- [common/src/backend/engine/uniform/UniformWriter.java](file://common/src/backend/engine/uniform/UniformWriter.java)
- [common/src/backend/engine/uniform/Uniforms.java](file://common/src/backend/engine/uniform/Uniforms.java)

## 核心组件
- 源码加载与依赖解析
  - ShaderSources：集中管理着色器源码的加载与访问。
  - SourceComponent：对源码进行分段与组合，支持模块化拼装。
  - Import：实现 include/依赖解析，使多文件协作成为可能。
- 构建与代码生成
  - GlslBuilder：统一的 GLSL 文本构建入口，协调各种构件。
  - GlslUniformBlock/GlslUniform：描述统一变量块与变量，便于自动生成布局与绑定信息。
  - GlslVertexInput：描述顶点属性布局，确保与 GPU 期望一致。
- 编译与链接
  - Compilation/CompilationHarness：封装编译上下文与生命周期。
  - ProgramLinker：将多个着色器阶段链接为完整程序。
  - ShaderCache：缓存已编译结果，加速重加载与启动。
- 运行时统一变量
  - UniformBuffer/UniformWriter/Uniforms：CPU 侧缓冲与写入器，配合 GPU 端 uniform 块完成数据同步。

章节来源
- [common/src/backend/glsl/ShaderSources.java](file://common/src/backend/glsl/ShaderSources.java)
- [common/src/backend/glsl/SourceComponent.java](file://common/src/backend/glsl/SourceComponent.java)
- [common/src/backend/glsl/Import.java](file://common/src/backend/glsl/Import.java)
- [common/src/backend/glsl/generate/GlslBuilder.java](file://common/src/backend/glsl/generate/GlslBuilder.java)
- [common/src/backend/glsl/generate/GlslUniformBlock.java](file://common/src/backend/glsl/generate/GlslUniformBlock.java)
- [common/src/backend/glsl/generate/GlslUniform.java](file://common/src/backend/glsl/generate/GlslUniform.java)
- [common/src/backend/glsl/generate/GlslVertexInput.java](file://common/src/backend/glsl/generate/GlslVertexInput.java)
- [common/src/backend/compile/core/Compilation.java](file://common/src/backend/compile/core/Compilation.java)
- [common/src/backend/compile/core/CompilationHarness.java](file://common/src/backend/compile/core/CompilationHarness.java)
- [common/src/backend/compile/core/ProgramLinker.java](file://common/src/backend/compile/core/ProgramLinker.java)
- [common/src/backend/compile/core/ShaderCache.java](file://common/src/backend/compile/core/ShaderCache.java)
- [common/src/backend/engine/uniform/UniformBuffer.java](file://common/src/backend/engine/uniform/UniformBuffer.java)
- [common/src/backend/engine/uniform/UniformWriter.java](file://common/src/backend/engine/uniform/UniformWriter.java)
- [common/src/backend/engine/uniform/Uniforms.java](file://common/src/backend/engine/uniform/Uniforms.java)

## 架构总览
下图展示从源码到 GPU 程序的端到端流程，包括依赖解析、构建、编译、链接、缓存与运行时更新。

```mermaid
sequenceDiagram
participant Dev as "开发者/资源"
participant Sources as "ShaderSources"
participant Loader as "SourceComponent/Import"
participant Builder as "GlslBuilder"
participant Compile as "Compilation/CompilationHarness"
participant Link as "ProgramLinker"
participant Cache as "ShaderCache"
participant Runtime as "UniformBuffer/UniformWriter"
Dev->>Sources : 请求着色器源码
Sources-->>Loader : 返回原始片段
Loader->>Loader : 解析 include/依赖
Loader-->>Builder : 合并后的源码
Builder-->>Compile : 生成最终 GLSL
Compile->>Compile : 创建编译上下文
Compile->>Link : 提交各阶段源码
Link-->>Cache : 查询/写入缓存
Link-->>Runtime : 生成可绑定程序对象
Runtime->>Runtime : 每帧更新 uniform
```

图表来源
- [common/src/backend/glsl/ShaderSources.java](file://common/src/backend/glsl/ShaderSources.java)
- [common/src/backend/glsl/SourceComponent.java](file://common/src/backend/glsl/SourceComponent.java)
- [common/src/backend/glsl/Import.java](file://common/src/backend/glsl/Import.java)
- [common/src/backend/glsl/generate/GlslBuilder.java](file://common/src/backend/glsl/generate/GlslBuilder.java)
- [common/src/backend/compile/core/Compilation.java](file://common/src/backend/compile/core/Compilation.java)
- [common/src/backend/compile/core/CompilationHarness.java](file://common/src/backend/compile/core/CompilationHarness.java)
- [common/src/backend/compile/core/ProgramLinker.java](file://common/src/backend/compile/core/ProgramLinker.java)
- [common/src/backend/compile/core/ShaderCache.java](file://common/src/backend/compile/core/ShaderCache.java)
- [common/src/backend/engine/uniform/UniformBuffer.java](file://common/src/backend/engine/uniform/UniformBuffer.java)
- [common/src/backend/engine/uniform/UniformWriter.java](file://common/src/backend/engine/uniform/UniformWriter.java)

## 详细组件分析

### 源码加载与依赖管理
- ShaderSources：作为统一入口，负责定位与读取资源路径下的着色器片段，提供按名称或类型获取的能力。
- SourceComponent：将大型着色器拆分为可复用的片段，支持按需组合，提升可读性与复用性。
- Import：实现 include 机制，允许跨文件引用，自动处理相对路径与循环依赖检测。

```mermaid
flowchart TD
Start(["开始"]) --> Load["加载主着色器"]
Load --> ParseInclude{"包含指令?"}
ParseInclude --> |是| Resolve["解析 include 路径"]
Resolve --> CheckCycle{"是否循环依赖?"}
CheckCycle --> |是| Error["抛出依赖错误"]
CheckCycle --> |否| Merge["合并源码片段"]
ParseInclude --> |否| Output["输出最终源码"]
Merge --> Output
Error --> End(["结束"])
Output --> End
```

图表来源
- [common/src/backend/glsl/ShaderSources.java](file://common/src/backend/glsl/ShaderSources.java)
- [common/src/backend/glsl/SourceComponent.java](file://common/src/backend/glsl/SourceComponent.java)
- [common/src/backend/glsl/Import.java](file://common/src/backend/glsl/Import.java)

章节来源
- [common/src/backend/glsl/ShaderSources.java](file://common/src/backend/glsl/ShaderSources.java)
- [common/src/backend/glsl/SourceComponent.java](file://common/src/backend/glsl/SourceComponent.java)
- [common/src/backend/glsl/Import.java](file://common/src/backend/glsl/Import.java)

### 构建与代码生成
- GlslBuilder：提供链式 API，用于构造 GLSL 结构体、函数、语句与表达式，降低手写错误率。
- GlslUniformBlock/GlslUniform：声明 uniform 块与变量，自动生成布局偏移与绑定点，减少手工维护成本。
- GlslVertexInput：描述顶点属性布局，确保与渲染管线一致。

```mermaid
classDiagram
class GlslBuilder {
+buildUniformBlock()
+buildFunction()
+buildStatement()
+buildExpression()
}
class GlslUniformBlock {
+name
+members
+getLayout()
}
class GlslUniform {
+type
+name
+bindingPoint
}
class GlslVertexInput {
+attributes
+layoutBinding()
}
GlslBuilder --> GlslUniformBlock : "生成"
GlslBuilder --> GlslUniform : "生成"
GlslBuilder --> GlslVertexInput : "生成"
```

图表来源
- [common/src/backend/glsl/generate/GlslBuilder.java](file://common/src/backend/glsl/generate/GlslBuilder.java)
- [common/src/backend/glsl/generate/GlslUniformBlock.java](file://common/src/backend/glsl/generate/GlslUniformBlock.java)
- [common/src/backend/glsl/generate/GlslUniform.java](file://common/src/backend/glsl/generate/GlslUniform.java)
- [common/src/backend/glsl/generate/GlslVertexInput.java](file://common/src/backend/glsl/generate/GlslVertexInput.java)

章节来源
- [common/src/backend/glsl/generate/GlslBuilder.java](file://common/src/backend/glsl/generate/GlslBuilder.java)
- [common/src/backend/glsl/generate/GlslUniformBlock.java](file://common/src/backend/glsl/generate/GlslUniformBlock.java)
- [common/src/backend/glsl/generate/GlslUniform.java](file://common/src/backend/glsl/generate/GlslUniform.java)
- [common/src/backend/glsl/generate/GlslVertexInput.java](file://common/src/backend/glsl/generate/GlslVertexInput.java)

### 编译与链接流程
- Compilation/CompilationHarness：封装编译上下文，管理着色器生命周期（创建、销毁、状态跟踪）。
- ProgramLinker：将顶点、片段、几何、计算等阶段源码链接为完整程序对象，处理阶段间接口一致性。
- ShaderCache：基于源码哈希与平台特性生成缓存键，避免重复编译，提升启动与热重载速度。

```mermaid
sequenceDiagram
participant App as "应用"
participant Harness as "CompilationHarness"
participant Compiler as "Compilation"
participant Linker as "ProgramLinker"
participant Cache as "ShaderCache"
App->>Harness : 请求编译
Harness->>Cache : 查询缓存
alt 命中缓存
Cache-->>Harness : 返回已编译程序
else 未命中
Harness->>Compiler : 创建编译上下文
Compiler->>Linker : 提交各阶段源码
Linker-->>Cache : 写入缓存
Linker-->>Harness : 返回程序对象
end
Harness-->>App : 返回可执行程序
```

图表来源
- [common/src/backend/compile/core/Compilation.java](file://common/src/backend/compile/core/Compilation.java)
- [common/src/backend/compile/core/CompilationHarness.java](file://common/src/backend/compile/core/CompilationHarness.java)
- [common/src/backend/compile/core/ProgramLinker.java](file://common/src/backend/compile/core/ProgramLinker.java)
- [common/src/backend/compile/core/ShaderCache.java](file://common/src/backend/compile/core/ShaderCache.java)

章节来源
- [common/src/backend/compile/core/Compilation.java](file://common/src/backend/compile/core/Compilation.java)
- [common/src/backend/compile/core/CompilationHarness.java](file://common/src/backend/compile/core/CompilationHarness.java)
- [common/src/backend/compile/core/ProgramLinker.java](file://common/src/backend/compile/core/ProgramLinker.java)
- [common/src/backend/compile/core/ShaderCache.java](file://common/src/backend/compile/core/ShaderCache.java)

### 统一变量系统（Uniform）
- 定义与布局
  - 通过 GlslUniformBlock/GlslUniform 声明 uniform 块与变量，自动生成布局信息与绑定点。
  - 资源中的 uniforms.glsl 汇总了全局 uniform 定义，便于跨阶段共享。
- 绑定与更新
  - UniformBuffer 在 CPU 侧分配内存，UniformWriter 提供类型安全的写入接口。
  - Uniforms 提供便捷访问器，按帧/场景/选项等维度组织数据。
- 典型分组
  - frame.glsl：帧级别参数（时间、分辨率等）。
  - options.glsl：渲染选项（质量、特效开关）。
  - fog.glsl：雾效参数。
  - level.glsl：关卡/世界相关数据。
  - player.glsl：玩家视角与相机参数。

```mermaid
classDiagram
class UniformBuffer {
+allocate(size)
+bind()
+update(data)
}
class UniformWriter {
+writeFloat(value)
+writeVec3(v)
+writeMat4(m)
}
class Uniforms {
+frame
+options
+fog
+level
+player
}
class FrameUniforms
class OptionsUniforms
class FogUniforms
class LevelUniforms
class PlayerUniforms
Uniforms --> FrameUniforms : "包含"
Uniforms --> OptionsUniforms : "包含"
Uniforms --> FogUniforms : "包含"
Uniforms --> LevelUniforms : "包含"
Uniforms --> PlayerUniforms : "包含"
UniformBuffer --> UniformWriter : "使用"
```

图表来源
- [common/src/backend/engine/uniform/UniformBuffer.java](file://common/src/backend/engine/uniform/UniformBuffer.java)
- [common/src/backend/engine/uniform/UniformWriter.java](file://common/src/backend/engine/uniform/UniformWriter.java)
- [common/src/backend/engine/uniform/Uniforms.java](file://common/src/backend/engine/uniform/Uniforms.java)
- [common/src/backend/engine/uniform/FrameUniforms.java](file://common/src/backend/engine/uniform/FrameUniforms.java)
- [common/src/backend/engine/uniform/OptionsUniforms.java](file://common/src/backend/engine/uniform/OptionsUniforms.java)
- [common/src/backend/engine/uniform/FogUniforms.java](file://common/src/backend/engine/uniform/FogUniforms.java)
- [common/src/backend/engine/uniform/LevelUniforms.java](file://common/src/backend/engine/uniform/LevelUniforms.java)
- [common/src/backend/engine/uniform/PlayerUniforms.java](file://common/src/backend/engine/uniform/PlayerUniforms.java)
- [common/src/backend/resources/assets/flywheel/internal/uniforms/uniforms.glsl](file://common/src/backend/resources/assets/flywheel/internal/uniforms/uniforms.glsl)

章节来源
- [common/src/backend/engine/uniform/UniformBuffer.java](file://common/src/backend/engine/uniform/UniformBuffer.java)
- [common/src/backend/engine/uniform/UniformWriter.java](file://common/src/backend/engine/uniform/UniformWriter.java)
- [common/src/backend/engine/uniform/Uniforms.java](file://common/src/backend/engine/uniform/Uniforms.java)
- [common/src/backend/resources/assets/flywheel/internal/uniforms/frame.glsl](file://common/src/backend/resources/assets/flywheel/internal/uniforms/frame.glsl)
- [common/src/backend/resources/assets/flywheel/internal/uniforms/options.glsl](file://common/src/backend/resources/assets/flywheel/internal/uniforms/options.glsl)
- [common/src/backend/resources/assets/flywheel/internal/uniforms/fog.glsl](file://common/src/backend/resources/assets/flywheel/internal/uniforms/fog.glsl)
- [common/src/backend/resources/assets/flywheel/internal/uniforms/level.glsl](file://common/src/backend/resources/assets/flywheel/internal/uniforms/level.glsl)
- [common/src/backend/resources/assets/flywheel/internal/uniforms/player.glsl](file://common/src/backend/resources/assets/flywheel/internal/uniforms/player.glsl)
- [common/src/backend/resources/assets/flywheel/internal/uniforms/uniforms.glsl](file://common/src/backend/resources/assets/flywheel/internal/uniforms/uniforms.glsl)

### 内置着色器阶段与用法
- 顶点着色器（Vertex）
  - common.vert、fullscreen.vert、api_impl.vert、vertex_input.vert、indirect/main.vert、instancing/main.vert 等提供通用顶点处理模板。
  - 通常负责坐标变换、法线变换、纹理坐标传递与实例化属性读取。
- 片段着色器（Fragment）
  - common.frag、api_impl.frag、oit_depth.frag、oit_composite.frag 等提供通用片段逻辑。
  - 常用于颜色计算、透明度混合、深度写入与后处理合成。
- 几何着色器（Geometry）
  - 若需扩展图元或生成新几何，可在对应阶段添加 .geom 文件并通过 ProgramLinker 注册。
- 计算着色器（Compute）
  - 对于粒子系统、体积光或离线预计算，可使用 .comp 文件并通过 PipelineCompiler 配置 compute pipeline。

章节来源
- [common/src/backend/resources/assets/flywheel/internal/common.vert](file://common/src/backend/resources/assets/flywheel/internal/common.vert)
- [common/src/backend/resources/assets/flywheel/internal/common.frag](file://common/src/backend/resources/assets/flywheel/internal/common.frag)
- [common/src/backend/resources/assets/flywheel/internal/fullscreen.vert](file://common/src/backend/resources/assets/flywheel/internal/fullscreen.vert)
- [common/src/backend/resources/assets/flywheel/internal/api_impl.vert](file://common/src/backend/resources/assets/flywheel/internal/api_impl.vert)
- [common/src/backend/resources/assets/flywheel/internal/api_impl.frag](file://common/src/backend/resources/assets/flywheel/internal/api_impl.frag)
- [common/src/backend/resources/assets/flywheel/internal/vertex_input.vert](file://common/src/backend/resources/assets/flywheel/internal/vertex_input.vert)
- [common/src/backend/resources/assets/flywheel/internal/indirect/main.vert](file://common/src/backend/resources/assets/flywheel/internal/indirect/main.vert)
- [common/src/backend/resources/assets/flywheel/internal/indirect/main.frag](file://common/src/backend/resources/assets/flywheel/internal/indirect/main.frag)
- [common/src/backend/resources/assets/flywheel/internal/instancing/main.vert](file://common/src/backend/resources/assets/flywheel/internal/instancing/main.vert)
- [common/src/backend/resources/assets/flywheel/internal/instancing/main.frag](file://common/src/backend/resources/assets/flywheel/internal/instancing/main.frag)
- [common/src/backend/compile/PipelineCompiler.java](file://common/src/backend/compile/PipelineCompiler.java)

### 宏定义、条件编译与版本控制
- 版本控制
  - GLSLVersion 提供版本枚举与兼容性检查，确保生成的 #version 指令与目标平台匹配。
- 宏与条件编译
  - 通过 GlslBuilder 注入宏定义，或使用资源中的条件片段（如 oit_depth.frag vs oit_composite.frag）实现功能开关。
  - 常见宏包括启用 OIT、体积雾、阴影、后处理通道等。

章节来源
- [common/src/backend/glsl/GLSLVersion.java](file://common/src/backend/glsl/GLSLVersion.java)
- [common/src/backend/glsl/generate/GlslBuilder.java](file://common/src/backend/glsl/generate/GlslBuilder.java)
- [common/src/backend/resources/assets/flywheel/internal/oit_depth.frag](file://common/src/backend/resources/assets/flywheel/internal/oit_depth.frag)
- [common/src/backend/resources/assets/flywheel/internal/oit_composite.frag](file://common/src/backend/resources/assets/flywheel/internal/oit_composite.frag)

### 错误诊断与调试
- 错误模型
  - Span/ErrorSpan 提供源码位置信息，ErrorBuilder/ErrorLevel 构建结构化错误消息。
  - LoadError/LoadResult 封装加载阶段的错误与成功结果。
- 调试工具
  - 结合控制台输出与错误行号定位问题，建议在开发期开启详细日志。
  - 针对编译失败，优先检查 include 路径、宏定义与版本兼容性。

```mermaid
flowchart TD
A["执行操作"] --> B{"是否发生错误?"}
B --> |否| C["正常返回"]
B --> |是| D["收集错误位置(Span)"]
D --> E["构建错误消息(ErrorBuilder)"]
E --> F["记录错误级别(ErrorLevel)"]
F --> G["返回 LoadError/LoadResult"]
```

图表来源
- [common/src/backend/glsl/span/Span.java](file://common/src/backend/glsl/span/Span.java)
- [common/src/backend/glsl/span/ErrorSpan.java](file://common/src/backend/glsl/span/ErrorSpan.java)
- [common/src/backend/glsl/error/ErrorBuilder.java](file://common/src/backend/glsl/error/ErrorBuilder.java)
- [common/src/backend/glsl/error/ErrorLevel.java](file://common/src/backend/glsl/error/ErrorLevel.java)
- [common/src/backend/glsl/LoadError.java](file://common/src/backend/glsl/LoadError.java)
- [common/src/backend/glsl/LoadResult.java](file://common/src/backend/glsl/LoadResult.java)

章节来源
- [common/src/backend/glsl/span/Span.java](file://common/src/backend/glsl/span/Span.java)
- [common/src/backend/glsl/span/ErrorSpan.java](file://common/src/backend/glsl/span/ErrorSpan.java)
- [common/src/backend/glsl/error/ErrorBuilder.java](file://common/src/backend/glsl/error/ErrorBuilder.java)
- [common/src/backend/glsl/error/ErrorLevel.java](file://common/src/backend/glsl/error/ErrorLevel.java)
- [common/src/backend/glsl/LoadError.java](file://common/src/backend/glsl/LoadError.java)
- [common/src/backend/glsl/LoadResult.java](file://common/src/backend/glsl/LoadResult.java)

### 常用着色器模式示例
- 光照计算
  - 参考 diffuse.glsl、light_lut.glsl，结合 uniforms 中的光照与材质参数，实现漫反射与高光。
- 材质渲染
  - material.glsl、packed_material.glsl 提供材质打包与采样逻辑，支持多纹理与混合。
- 后处理效果
  - colorizer.glsl、wavelet.glsl、fog_distance.glsl 用于色调映射、频域滤波与距离雾。
- 粒子系统
  - 可通过 compute shader（.comp）实现粒子更新，顶点着色器负责实例化绘制；参考 instancing 管线组织方式。

章节来源
- [common/src/backend/resources/assets/flywheel/internal/diffuse.glsl](file://common/src/backend/resources/assets/flywheel/internal/diffuse.glsl)
- [common/src/backend/resources/assets/flywheel/internal/light_lut.glsl](file://common/src/backend/resources/assets/flywheel/internal/light_lut.glsl)
- [common/src/backend/resources/assets/flywheel/internal/material.glsl](file://common/src/backend/resources/assets/flywheel/internal/material.glsl)
- [common/src/backend/resources/assets/flywheel/internal/packed_material.glsl](file://common/src/backend/resources/assets/flywheel/internal/packed_material.glsl)
- [common/src/backend/resources/assets/flywheel/internal/colorizer.glsl](file://common/src/backend/resources/assets/flywheel/internal/colorizer.glsl)
- [common/src/backend/resources/assets/flywheel/internal/wavelet.glsl](file://common/src/backend/resources/assets/flywheel/internal/wavelet.glsl)
- [common/src/backend/resources/assets/flywheel/internal/fog_distance.glsl](file://common/src/backend/resources/assets/flywheel/internal/fog_distance.glsl)
- [common/src/backend/resources/assets/flywheel/internal/instancing/main.vert](file://common/src/backend/resources/assets/flywheel/internal/instancing/main.vert)

### 着色器缓存与热重载
- 缓存机制
  - ShaderCache 基于源码内容、宏定义与平台特性生成唯一键，命中则直接返回已编译程序。
- 热重载
  - 当资源重新加载时，触发编译流水线重建；建议增量更新以减少停顿。
  - 结合 FailedCompilation 与 ShaderResult 区分成功与失败路径，便于回滚与提示。

章节来源
- [common/src/backend/compile/core/ShaderCache.java](file://common/src/backend/compile/core/ShaderCache.java)
- [common/src/backend/compile/core/FailedCompilation.java](file://common/src/backend/compile/core/FailedCompilation.java)
- [common/src/backend/compile/core/ShaderResult.java](file://common/src/backend/compile/core/ShaderResult.java)

### 调试工具使用方法
- 启用详细日志：在编译与链接阶段输出关键步骤与错误位置。
- 使用 Span 定位：结合错误行号与源码片段快速定位问题。
- 分阶段验证：先验证顶点阶段，再逐步加入片段/几何/计算阶段，缩小问题范围。

章节来源
- [common/src/backend/glsl/span/Span.java](file://common/src/backend/glsl/span/Span.java)
- [common/src/backend/glsl/error/ErrorBuilder.java](file://common/src/backend/glsl/error/ErrorBuilder.java)

## 依赖关系分析
- 组件耦合
  - ShaderSources 与 SourceComponent/Import 强耦合，负责源码装配。
  - GlslBuilder 与 GlslUniformBlock/GlslUniform/GlslVertexInput 协作生成 GLSL。
  - Compilation/CompilationHarness/ProgramLinker/ShaderCache 构成编译链路。
  - UniformBuffer/UniformWriter/Uniforms 在运行时与 ProgramLinker 产出的程序对象交互。
- 外部依赖
  - OpenGL 驱动（通过底层后端抽象），平台差异由后端适配。
  - 资源系统（assets 路径）提供着色器与常量片段。

```mermaid
graph LR
S["ShaderSources"] --> SC["SourceComponent"]
SC --> I["Import"]
I --> GB["GlslBuilder"]
GB --> GU["GlslUniformBlock"]
GB --> GUn["GlslUniform"]
GB --> GVI["GlslVertexInput"]
GB --> C["Compilation"]
C --> CH["CompilationHarness"]
CH --> PL["ProgramLinker"]
PL --> SHC["ShaderCache"]
PL --> UB["UniformBuffer"]
UB --> UW["UniformWriter"]
UW --> U["Uniforms"]
```

图表来源
- [common/src/backend/glsl/ShaderSources.java](file://common/src/backend/glsl/ShaderSources.java)
- [common/src/backend/glsl/SourceComponent.java](file://common/src/backend/glsl/SourceComponent.java)
- [common/src/backend/glsl/Import.java](file://common/src/backend/glsl/Import.java)
- [common/src/backend/glsl/generate/GlslBuilder.java](file://common/src/backend/glsl/generate/GlslBuilder.java)
- [common/src/backend/glsl/generate/GlslUniformBlock.java](file://common/src/backend/glsl/generate/GlslUniformBlock.java)
- [common/src/backend/glsl/generate/GlslUniform.java](file://common/src/backend/glsl/generate/GlslUniform.java)
- [common/src/backend/glsl/generate/GlslVertexInput.java](file://common/src/backend/glsl/generate/GlslVertexInput.java)
- [common/src/backend/compile/core/Compilation.java](file://common/src/backend/compile/core/Compilation.java)
- [common/src/backend/compile/core/CompilationHarness.java](file://common/src/backend/compile/core/CompilationHarness.java)
- [common/src/backend/compile/core/ProgramLinker.java](file://common/src/backend/compile/core/ProgramLinker.java)
- [common/src/backend/compile/core/ShaderCache.java](file://common/src/backend/compile/core/ShaderCache.java)
- [common/src/backend/engine/uniform/UniformBuffer.java](file://common/src/backend/engine/uniform/UniformBuffer.java)
- [common/src/backend/engine/uniform/UniformWriter.java](file://common/src/backend/engine/uniform/UniformWriter.java)
- [common/src/backend/engine/uniform/Uniforms.java](file://common/src/backend/engine/uniform/Uniforms.java)

章节来源
- [common/src/backend/glsl/ShaderSources.java](file://common/src/backend/glsl/ShaderSources.java)
- [common/src/backend/glsl/SourceComponent.java](file://common/src/backend/glsl/SourceComponent.java)
- [common/src/backend/glsl/Import.java](file://common/src/backend/glsl/Import.java)
- [common/src/backend/glsl/generate/GlslBuilder.java](file://common/src/backend/glsl/generate/GlslBuilder.java)
- [common/src/backend/compile/core/Compilation.java](file://common/src/backend/compile/core/Compilation.java)
- [common/src/backend/compile/core/CompilationHarness.java](file://common/src/backend/compile/core/CompilationHarness.java)
- [common/src/backend/compile/core/ProgramLinker.java](file://common/src/backend/compile/core/ProgramLinker.java)
- [common/src/backend/compile/core/ShaderCache.java](file://common/src/backend/compile/core/ShaderCache.java)
- [common/src/backend/engine/uniform/UniformBuffer.java](file://common/src/backend/engine/uniform/UniformBuffer.java)
- [common/src/backend/engine/uniform/UniformWriter.java](file://common/src/backend/engine/uniform/UniformWriter.java)
- [common/src/backend/engine/uniform/Uniforms.java](file://common/src/backend/engine/uniform/Uniforms.java)

## 性能考量
- 减少重复编译
  - 充分利用 ShaderCache，避免频繁重建程序对象。
- 合理组织 uniform 更新
  - 批量写入 UniformWriter，减少 CPU-GPU 同步开销。
- 控制着色器复杂度
  - 避免过度分支与复杂数学运算，尽量使用 LUT 与近似函数。
- 管线拆分与复用
  - 将通用逻辑放入公共片段（如 material.glsl、diffuse.glsl），减少冗余。
- 实例化与间接绘制
  - 使用 instancing 与 indirect 管线降低 draw call 数量。

[本节为通用指导，不直接分析具体文件]

## 故障排查指南
- 常见问题
  - include 路径错误或循环依赖：检查 Import 解析与 SourceComponent 组合顺序。
  - uniform 布局不一致：确认 GlslUniformBlock 与资源中的 uniform 块定义一致。
  - 版本不兼容：核对 GLSLVersion 与目标平台支持的 #version。
  - 编译失败：查看 ErrorBuilder 输出的错误级别与位置信息。
- 排查步骤
  - 最小化复现：剥离非必要片段，逐步引入问题源。
  - 启用详细日志：记录编译与链接的关键步骤。
  - 分阶段验证：先顶点后片段，再几何/计算。

章节来源
- [common/src/backend/glsl/error/ErrorBuilder.java](file://common/src/backend/glsl/error/ErrorBuilder.java)
- [common/src/backend/glsl/error/ErrorLevel.java](file://common/src/backend/glsl/error/ErrorLevel.java)
- [common/src/backend/glsl/LoadError.java](file://common/src/backend/glsl/LoadError.java)
- [common/src/backend/glsl/LoadResult.java](file://common/src/backend/glsl/LoadResult.java)
- [common/src/backend/glsl/GLSLVersion.java](file://common/src/backend/glsl/GLSLVersion.java)

## 结论
GLSL 着色器系统在源码组织、构建生成、编译链接与运行时统一变量方面提供了完整的工具链与最佳实践。通过模块化源码、结构化生成器、稳健的错误诊断与缓存机制，开发者可以高效地实现复杂渲染效果。建议遵循本文档的组织规范与性能建议，以获得稳定且高效的渲染体验。

[本节为总结性内容，不直接分析具体文件]

## 附录
- 常用资源文件索引
  - 通用片段与顶点：common.vert、common.frag、fullscreen.vert、api_impl.vert、api_impl.frag、vertex_input.vert
  - 材质与光照：material.glsl、packed_material.glsl、diffuse.glsl、light_lut.glsl
  - 后处理：colorizer.glsl、wavelet.glsl、fog_distance.glsl、oit_depth.frag、oit_composite.frag
  - 间接与实例化：indirect/main.vert/.frag、instancing/main.vert/.frag
  - 统一变量：frame.glsl、options.glsl、fog.glsl、level.glsl、player.glsl、uniforms.glsl

章节来源
- [common/src/backend/resources/assets/flywheel/internal/common.vert](file://common/src/backend/resources/assets/flywheel/internal/common.vert)
- [common/src/backend/resources/assets/flywheel/internal/common.frag](file://common/src/backend/resources/assets/flywheel/internal/common.frag)
- [common/src/backend/resources/assets/flywheel/internal/fullscreen.vert](file://common/src/backend/resources/assets/flywheel/internal/fullscreen.vert)
- [common/src/backend/resources/assets/flywheel/internal/api_impl.vert](file://common/src/backend/resources/assets/flywheel/internal/api_impl.vert)
- [common/src/backend/resources/assets/flywheel/internal/api_impl.frag](file://common/src/backend/resources/assets/flywheel/internal/api_impl.frag)
- [common/src/backend/resources/assets/flywheel/internal/vertex_input.vert](file://common/src/backend/resources/assets/flywheel/internal/vertex_input.vert)
- [common/src/backend/resources/assets/flywheel/internal/material.glsl](file://common/src/backend/resources/assets/flywheel/internal/material.glsl)
- [common/src/backend/resources/assets/flywheel/internal/packed_material.glsl](file://common/src/backend/resources/assets/flywheel/internal/packed_material.glsl)
- [common/src/backend/resources/assets/flywheel/internal/diffuse.glsl](file://common/src/backend/resources/assets/flywheel/internal/diffuse.glsl)
- [common/src/backend/resources/assets/flywheel/internal/light_lut.glsl](file://common/src/backend/resources/assets/flywheel/internal/light_lut.glsl)
- [common/src/backend/resources/assets/flywheel/internal/colorizer.glsl](file://common/src/backend/resources/assets/flywheel/internal/colorizer.glsl)
- [common/src/backend/resources/assets/flywheel/internal/wavelet.glsl](file://common/src/backend/resources/assets/flywheel/internal/wavelet.glsl)
- [common/src/backend/resources/assets/flywheel/internal/fog_distance.glsl](file://common/src/backend/resources/assets/flywheel/internal/fog_distance.glsl)
- [common/src/backend/resources/assets/flywheel/internal/oit_depth.frag](file://common/src/backend/resources/assets/flywheel/internal/oit_depth.frag)
- [common/src/backend/resources/assets/flywheel/internal/oit_composite.frag](file://common/src/backend/resources/assets/flywheel/internal/oit_composite.frag)
- [common/src/backend/resources/assets/flywheel/internal/indirect/main.vert](file://common/src/backend/resources/assets/flywheel/internal/indirect/main.vert)
- [common/src/backend/resources/assets/flywheel/internal/indirect/main.frag](file://common/src/backend/resources/assets/flywheel/internal/indirect/main.frag)
- [common/src/backend/resources/assets/flywheel/internal/instancing/main.vert](file://common/src/backend/resources/assets/flywheel/internal/instancing/main.vert)
- [common/src/backend/resources/assets/flywheel/internal/instancing/main.frag](file://common/src/backend/resources/assets/flywheel/internal/instancing/main.frag)
- [common/src/backend/resources/assets/flywheel/internal/uniforms/frame.glsl](file://common/src/backend/resources/assets/flywheel/internal/uniforms/frame.glsl)
- [common/src/backend/resources/assets/flywheel/internal/uniforms/options.glsl](file://common/src/backend/resources/assets/flywheel/internal/uniforms/options.glsl)
- [common/src/backend/resources/assets/flywheel/internal/uniforms/fog.glsl](file://common/src/backend/resources/assets/flywheel/internal/uniforms/fog.glsl)
- [common/src/backend/resources/assets/flywheel/internal/uniforms/level.glsl](file://common/src/backend/resources/assets/flywheel/internal/uniforms/level.glsl)
- [common/src/backend/resources/assets/flywheel/internal/uniforms/player.glsl](file://common/src/backend/resources/assets/flywheel/internal/uniforms/player.glsl)
- [common/src/backend/resources/assets/flywheel/internal/uniforms/uniforms.glsl](file://common/src/backend/resources/assets/flywheel/internal/uniforms/uniforms.glsl)