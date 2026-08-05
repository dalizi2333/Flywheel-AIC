# 材质系统GLSL

<cite>
**本文引用的文件**   
- [material.glsl](file://common/src/main/resources/assets/flywheel/backend/lib/resources/assets/flywheel/glsl/material.glsl)
- [flw_material_block.glsl](file://common/src/main/resources/assets/flywheel/backend/lib/resources/assets/flywheel/glsl/flw_material_block.glsl)
- [packed_material.glsl](file://common/src/main/resources/assets/flywheel/backend/lib/resources/assets/flywheel/glsl/packed_material.glsl)
- [vertex_input.vert](file://common/src/main/resources/assets/flywheel/backend/lib/resources/assets/flywheel/glsl/vertex_input.vert)
- [vertex_input_instancing.vert](file://common/src/main/resources/assets/flywheel/backend/lib/resources/assets/flywheel/glsl/vertex_input_instancing.vert)
- [uniforms.glsl](file://common/src/main/resources/assets/flywheel/backend/lib/resources/assets/flywheel/glsl/uniforms.glsl)
- [fog.glsl](file://common/src/main/resources/assets/flywheel/backend/lib/resources/assets/flywheel/glsl/fog.glsl)
- [frame.glsl](file://common/src/main/resources/assets/flywheel/backend/lib/resources/assets/flywheel/glsl/frame.glsl)
- [level.glsl](file://common/src/main/resources/assets/flywheel/backend/lib/resources/assets/flywheel/glsl/level.glsl)
- [options.glsl](file://common/src/main/resources/assets/flywheel/backend/lib/resources/assets/flywheel/glsl/options.glsl)
- [player.glsl](file://common/src/main/resources/assets/flywheel/backend/lib/resources/assets/flywheel/glsl/player.glsl)
- [diffuse.glsl](file://common/src/main/resources/assets/flywheel/backend/lib/resources/assets/flywheel/glsl/diffuse.glsl)
- [light_lut.glsl](file://common/src/main/resources/assets/flywheel/backend/lib/resources/assets/flywheel/glsl/light_lut.glsl)
- [common.frag](file://common/src/main/resources/assets/flywheel/backend/lib/resources/assets/flywheel/glsl/common.frag)
- [api_impl.glsl](file://common/src/main/resources/assets/flywheel/backend/lib/resources/assets/flywheel/glsl/api_impl.glsl)
- [MaterialEncoder.java](file://common/src/main/java/dev/engine_room/flywheel/backend/engine/MaterialEncoder.java)
- [MaterialRenderState.java](file://common/src/main/java/dev/engine_room/flywheel/backend/engine/MaterialRenderState.java)
- [MaterialShaderIndices.java](file://common/src/main/java/dev/engine_room/flywheel/backend/MaterialShaderIndices.java)
- [FlwPrograms.java](file://common/src/main/java/dev/engine_room/flywheel/backend/compile/FlwPrograms.java)
- [Pipelines.java](file://common/src/main/java/dev/engine_room/flywheel/backend/compile/Pipelines.java)
- [PipelineCompiler.java](file://common/src/main/java/dev/engine_room/flywheel/backend/compile/PipelineCompiler.java)
- [InstancingPrograms.java](file://common/src/main/java/dev/engine_room/flywheel/backend/compile/InstancingPrograms.java)
- [OitPrograms.java](file://common/src/main/java/dev/engine_room/flywheel/backend/compile/OitPrograms.java)
- [TextureBinder.java](file://common/src/main/java/dev/engine_room/flywheel/backend/engine/TextureBinder.java)
- [UniformBuffer.java](file://common/src/main/java/dev/engine_room/flywheel/backend/engine/uniform/UniformBuffer.java)
- [UniformWriter.java](file://common/src/main/java/dev/engine_room/flywheel/backend/engine/uniform/UniformWriter.java)
- [Std140UniformWriterCursor.java](file://common/src/main/java/dev/engine_room/flywheel/backend/engine/uniform/Std140UniformWriterCursor.java)
- [RawUniformWriterCursor.java](file://common/src/main/java/dev/engine_room/flywheel/backend/engine/uniform/RawUniformWriterCursor.java)
- [MaterialBlock.java](file://common/src/main/java/dev/engine_room/flywheel/backend/engine/uniform/MaterialBlock.java)
- [OptionsUniforms.java](file://common/src/main/java/dev/engine_room/flywheel/backend/engine/uniform/OptionsUniforms.java)
- [FogUniforms.java](file://common/src/main/java/dev/engine_room/flywheel/backend/engine/uniform/FogUniforms.java)
- [FrameUniforms.java](file://common/src/main/java/dev/engine_room/flywheel/backend/engine/uniform/FrameUniforms.java)
- [LevelUniforms.java](file://common/src/main/java/dev/engine_room/flywheel/backend/engine/uniform/LevelUniforms.java)
- [PlayerUniforms.java](file://common/src/main/java/dev/engine_room/flywheel/backend/engine/uniform/PlayerUniforms.java)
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
本技术文档聚焦于Flywheel材质系统的GLSL实现，系统性阐述材质属性的定义、着色器中的材质处理逻辑与渲染状态管理。内容涵盖PBR材质模型、法线贴图、粗糙度映射等高级特性，并详细说明材质参数的传递机制、着色器变体生成与优化策略。同时提供材质开发的工作流程与调试技巧，帮助开发者创建高质量的自定义材质效果。

## 项目结构
Flywheel的材质系统由Java后端（材质编码、管线编译、资源绑定）与GLSL着色器（顶点输入、材质块、光照与雾效、通用片段工具）共同组成。关键资源位于assets/flywheel/glsl目录下，Java端负责将材质属性编码为GPU可消费的缓冲区与统一变量，并在渲染时进行状态管理与绘制调用。

```mermaid
graph TB
subgraph "Java后端"
ME["MaterialEncoder"]
MRS["MaterialRenderState"]
MSI["MaterialShaderIndices"]
FP["FlwPrograms"]
PL["Pipelines"]
PC["PipelineCompiler"]
IP["InstancingPrograms"]
OP["OitPrograms"]
TB["TextureBinder"]
UB["UniformBuffer"]
UW["UniformWriter / Std140Cursor / RawCursor"]
MB["MaterialBlock"]
OU["OptionsUniforms"]
FU["FogUniforms"]
FRU["FrameUniforms"]
LU["LevelUniforms"]
PU["PlayerUniforms"]
end
subgraph "GLSL资源"
VI["vertex_input.vert"]
VII["vertex_input_instancing.vert"]
FMB["flw_material_block.glsl"]
PM["packed_material.glsl"]
MAT["material.glsl"]
UG["uniforms.glsl"]
FO["fog.glsl"]
FR["frame.glsl"]
LV["level.glsl"]
OPN["options.glsl"]
PLR["player.glsl"]
DF["diffuse.glsl"]
LUT["light_lut.glsl"]
CF["common.frag"]
API["api_impl.glsl"]
end
ME --> UB
ME --> UW
MRS --> UB
MRS --> TB
FP --> PC
PL --> PC
IP --> PC
OP --> PC
UB --> UG
UB --> FO
UB --> FR
UB --> LV
UB --> OPN
UB --> PLR
VI --> MAT
VII --> MAT
FMB --> MAT
PM --> MAT
DF --> MAT
LUT --> MAT
CF --> MAT
API --> MAT
```

**图表来源** 
- [MaterialEncoder.java](file://common/src/main/java/dev/engine_room/flywheel/backend/engine/MaterialEncoder.java)
- [MaterialRenderState.java](file://common/src/main/java/dev/engine_room/flywheel/backend/engine/MaterialRenderState.java)
- [MaterialShaderIndices.java](file://common/src/main/java/dev/engine_room/flywheel/backend/MaterialShaderIndices.java)
- [FlwPrograms.java](file://common/src/main/java/dev/engine_room/flywheel/backend/compile/FlwPrograms.java)
- [Pipelines.java](file://common/src/main/java/dev/engine_room/flywheel/backend/compile/Pipelines.java)
- [PipelineCompiler.java](file://common/src/main/java/dev/engine_room/flywheel/backend/compile/PipelineCompiler.java)
- [InstancingPrograms.java](file://common/src/main/java/dev/engine_room/flywheel/backend/compile/InstancingPrograms.java)
- [OitPrograms.java](file://common/src/main/java/dev/engine_room/flywheel/backend/compile/OitPrograms.java)
- [TextureBinder.java](file://common/src/main/java/dev/engine_room/flywheel/backend/engine/TextureBinder.java)
- [UniformBuffer.java](file://common/src/main/java/dev/engine_room/flywheel/backend/engine/uniform/UniformBuffer.java)
- [UniformWriter.java](file://common/src/main/java/dev/engine_room/flywheel/backend/engine/uniform/UniformWriter.java)
- [Std140UniformWriterCursor.java](file://common/src/main/java/dev/engine_room/flywheel/backend/engine/uniform/Std140UniformWriterCursor.java)
- [RawUniformWriterCursor.java](file://common/src/main/java/dev/engine_room/flywheel/backend/engine/uniform/RawUniformWriterCursor.java)
- [MaterialBlock.java](file://common/src/main/java/dev/engine_room/flywheel/backend/engine/uniform/MaterialBlock.java)
- [OptionsUniforms.java](file://common/src/main/java/dev/engine_room/flywheel/backend/engine/uniform/OptionsUniforms.java)
- [FogUniforms.java](file://common/src/main/java/dev/engine_room/flywheel/backend/engine/uniform/FogUniforms.java)
- [FrameUniforms.java](file://common/src/main/java/dev/engine_room/flywheel/backend/engine/uniform/FrameUniforms.java)
- [LevelUniforms.java](file://common/src/main/java/dev/engine_room/flywheel/backend/engine/uniform/LevelUniforms.java)
- [PlayerUniforms.java](file://common/src/main/java/dev/engine_room/flywheel/backend/engine/uniform/PlayerUniforms.java)
- [vertex_input.vert](file://common/src/main/resources/assets/flywheel/backend/lib/resources/assets/flywheel/glsl/vertex_input.vert)
- [vertex_input_instancing.vert](file://common/src/main/resources/assets/flywheel/backend/lib/resources/assets/flywheel/glsl/vertex_input_instancing.vert)
- [flw_material_block.glsl](file://common/src/main/resources/assets/flywheel/backend/lib/resources/assets/flywheel/glsl/flw_material_block.glsl)
- [packed_material.glsl](file://common/src/main/resources/assets/flywheel/backend/lib/resources/assets/flywheel/glsl/packed_material.glsl)
- [material.glsl](file://common/src/main/resources/assets/flywheel/backend/lib/resources/assets/flywheel/glsl/material.glsl)
- [uniforms.glsl](file://common/src/main/resources/assets/flywheel/backend/lib/resources/assets/flywheel/glsl/uniforms.glsl)
- [fog.glsl](file://common/src/main/resources/assets/flywheel/backend/lib/resources/assets/flywheel/glsl/fog.glsl)
- [frame.glsl](file://common/src/main/resources/assets/flywheel/backend/lib/resources/assets/flywheel/glsl/frame.glsl)
- [level.glsl](file://common/src/main/resources/assets/flywheel/backend/lib/resources/assets/flywheel/glsl/level.glsl)
- [options.glsl](file://common/src/main/resources/assets/flywheel/backend/lib/resources/assets/flywheel/glsl/options.glsl)
- [player.glsl](file://common/src/main/resources/assets/flywheel/backend/lib/resources/assets/flywheel/glsl/player.glsl)
- [diffuse.glsl](file://common/src/main/resources/assets/flywheel/backend/lib/resources/assets/flywheel/glsl/diffuse.glsl)
- [light_lut.glsl](file://common/src/main/resources/assets/flywheel/backend/lib/resources/assets/flywheel/glsl/light_lut.glsl)
- [common.frag](file://common/src/main/resources/assets/flywheel/backend/lib/resources/assets/flywheel/glsl/common.frag)
- [api_impl.glsl](file://common/src/main/resources/assets/flywheel/backend/lib/resources/assets/flywheel/glsl/api_impl.glsl)

**章节来源**
- [FlwPrograms.java](file://common/src/main/java/dev/engine_room/flywheel/backend/compile/FlwPrograms.java)
- [Pipelines.java](file://common/src/main/java/dev/engine_room/flywheel/backend/compile/Pipelines.java)
- [PipelineCompiler.java](file://common/src/main/java/dev/engine_room/flywheel/backend/compile/PipelineCompiler.java)
- [InstancingPrograms.java](file://common/src/main/java/dev/engine_room/flywheel/backend/compile/InstancingPrograms.java)
- [OitPrograms.java](file://common/src/main/java/dev/engine_room/flywheel/backend/compile/OitPrograms.java)
- [MaterialEncoder.java](file://common/src/main/java/dev/engine_room/flywheel/backend/engine/MaterialEncoder.java)
- [MaterialRenderState.java](file://common/src/main/java/dev/engine_room/flywheel/backend/engine/MaterialRenderState.java)
- [TextureBinder.java](file://common/src/main/java/dev/engine_room/flywheel/backend/engine/TextureBinder.java)
- [UniformBuffer.java](file://common/src/main/java/dev/engine_room/flywheel/backend/engine/uniform/UniformBuffer.java)
- [UniformWriter.java](file://common/src/main/java/dev/engine_room/flywheel/backend/engine/uniform/UniformWriter.java)
- [Std140UniformWriterCursor.java](file://common/src/main/java/dev/engine_room/flywheel/backend/engine/uniform/Std140UniformWriterCursor.java)
- [RawUniformWriterCursor.java](file://common/src/main/java/dev/engine_room/flywheel/backend/engine/uniform/RawUniformWriterCursor.java)
- [MaterialBlock.java](file://common/src/main/java/dev/engine_room/flywheel/backend/engine/uniform/MaterialBlock.java)
- [OptionsUniforms.java](file://common/src/main/java/dev/engine_room/flywheel/backend/engine/uniform/OptionsUniforms.java)
- [FogUniforms.java](file://common/src/main/java/dev/engine_room/flywheel/backend/engine/uniform/FogUniforms.java)
- [FrameUniforms.java](file://common/src/main/java/dev/engine_room/flywheel/backend/engine/uniform/FrameUniforms.java)
- [LevelUniforms.java](file://common/src/main/java/dev/engine_room/flywheel/backend/engine/uniform/LevelUniforms.java)
- [PlayerUniforms.java](file://common/src/main/java/dev/engine_room/flywheel/backend/engine/uniform/PlayerUniforms.java)
- [vertex_input.vert](file://common/src/main/resources/assets/flywheel/backend/lib/resources/assets/flywheel/glsl/vertex_input.vert)
- [vertex_input_instancing.vert](file://common/src/main/resources/assets/flywheel/backend/lib/resources/assets/flywheel/glsl/vertex_input_instancing.vert)
- [flw_material_block.glsl](file://common/src/main/resources/assets/flywheel/backend/lib/resources/assets/flywheel/glsl/flw_material_block.glsl)
- [packed_material.glsl](file://common/src/main/resources/assets/flywheel/backend/lib/resources/assets/flywheel/glsl/packed_material.glsl)
- [material.glsl](file://common/src/main/resources/assets/flywheel/backend/lib/resources/assets/flywheel/glsl/material.glsl)
- [uniforms.glsl](file://common/src/main/resources/assets/flywheel/backend/lib/resources/assets/flywheel/glsl/uniforms.glsl)
- [fog.glsl](file://common/src/main/resources/assets/flywheel/backend/lib/resources/assets/flywheel/glsl/fog.glsl)
- [frame.glsl](file://common/src/main/resources/assets/flywheel/backend/lib/resources/assets/flywheel/glsl/frame.glsl)
- [level.glsl](file://common/src/main/resources/assets/flywheel/backend/lib/resources/assets/flywheel/glsl/level.glsl)
- [options.glsl](file://common/src/main/resources/assets/flywheel/backend/lib/resources/assets/flywheel/glsl/options.glsl)
- [player.glsl](file://common/src/main/resources/assets/flywheel/backend/lib/resources/assets/flywheel/glsl/player.glsl)
- [diffuse.glsl](file://common/src/main/resources/assets/flywheel/backend/lib/resources/assets/flywheel/glsl/diffuse.glsl)
- [light_lut.glsl](file://common/src/main/resources/assets/flywheel/backend/lib/resources/assets/flywheel/glsl/light_lut.glsl)
- [common.frag](file://common/src/main/resources/assets/flywheel/backend/lib/resources/assets/flywheel/glsl/common.frag)
- [api_impl.glsl](file://common/src/main/resources/assets/flywheel/backend/lib/resources/assets/flywheel/glsl/api_impl.glsl)

## 核心组件
- 材质编码器：将材质属性与渲染状态编码为Uniform与纹理绑定，确保GPU侧一致布局。
- 渲染状态管理：维护深度测试、混合模式、写掩码等状态，驱动不同材质变体的绘制路径。
- 管线与程序：按材质特性组合顶点/片段着色器，生成变体以支持可选功能（如法线贴图、PBR、雾效）。
- 统一变量块：框架级数据（帧、层级、选项、玩家）与材质块通过标准布局写入，供着色器读取。
- 纹理绑定：材质相关纹理（漫反射、法线、粗糙度、金属度、环境贴图）在绘制前绑定到合适的单元。

**章节来源**
- [MaterialEncoder.java](file://common/src/main/java/dev/engine_room/flywheel/backend/engine/MaterialEncoder.java)
- [MaterialRenderState.java](file://common/src/main/java/dev/engine_room/flywheel/backend/engine/MaterialRenderState.java)
- [FlwPrograms.java](file://common/src/main/java/dev/engine_room/flywheel/backend/compile/FlwPrograms.java)
- [Pipelines.java](file://common/src/main/java/dev/engine_room/flywheel/backend/compile/Pipelines.java)
- [PipelineCompiler.java](file://common/src/main/java/dev/engine_room/flywheel/backend/compile/PipelineCompiler.java)
- [InstancingPrograms.java](file://common/src/main/java/dev/engine_room/flywheel/backend/compile/InstancingPrograms.java)
- [OitPrograms.java](file://common/src/main/java/dev/engine_room/flywheel/backend/compile/OitPrograms.java)
- [UniformBuffer.java](file://common/src/main/java/dev/engine_room/flywheel/backend/engine/uniform/UniformBuffer.java)
- [UniformWriter.java](file://common/src/main/java/dev/engine_room/flywheel/backend/engine/uniform/UniformWriter.java)
- [Std140UniformWriterCursor.java](file://common/src/main/java/dev/engine_room/flywheel/backend/engine/uniform/Std140UniformWriterCursor.java)
- [RawUniformWriterCursor.java](file://common/src/main/java/dev/engine_room/flywheel/backend/engine/uniform/RawUniformWriterCursor.java)
- [MaterialBlock.java](file://common/src/main/java/dev/engine_room/flywheel/backend/engine/uniform/MaterialBlock.java)
- [OptionsUniforms.java](file://common/src/main/java/dev/engine_room/flywheel/backend/engine/uniform/OptionsUniforms.java)
- [FogUniforms.java](file://common/src/main/java/dev/engine_room/flywheel/backend/engine/uniform/FogUniforms.java)
- [FrameUniforms.java](file://common/src/main/java/dev/engine_room/flywheel/backend/engine/uniform/FrameUniforms.java)
- [LevelUniforms.java](file://common/src/main/java/dev/engine_room/flywheel/backend/engine/uniform/LevelUniforms.java)
- [PlayerUniforms.java](file://common/src/main/java/dev/engine_room/flywheel/backend/engine/uniform/PlayerUniforms.java)
- [TextureBinder.java](file://common/src/main/java/dev/engine_room/flywheel/backend/engine/TextureBinder.java)

## 架构总览
下图展示了从Java后端到GLSL着色器的完整数据流：材质属性经编码器写入统一缓冲，纹理绑定器准备材质纹理；管线编译器根据材质标志选择着色器变体；顶点着色器完成坐标变换与UV传输；片段着色器执行材质计算（含PBR、法线贴图、粗糙度映射），最终输出颜色并进行雾效混合。

```mermaid
sequenceDiagram
participant App as "应用层"
participant Enc as "材质编码器"
participant UB as "统一缓冲"
participant TB as "纹理绑定器"
participant PC as "管线编译器"
participant VS as "顶点着色器"
participant FS as "片段着色器"
participant GPU as "GPU"
App->>Enc : "设置材质属性与渲染状态"
Enc->>UB : "写入材质块与全局统一变量"
App->>TB : "绑定材质纹理(漫反射/法线/粗糙度/金属度)"
App->>PC : "请求或复用着色器变体"
PC-->>VS : "链接顶点着色器(含实例化/非实例化)"
PC-->>FS : "链接片段着色器(含PBR/法线/雾效开关)"
App->>GPU : "提交绘制命令"
VS->>GPU : "逐顶点变换与插值"
FS->>GPU : "逐像素材质计算与输出"
GPU-->>App : "帧缓冲更新"
```

**图表来源** 
- [MaterialEncoder.java](file://common/src/main/java/dev/engine_room/flywheel/backend/engine/MaterialEncoder.java)
- [UniformBuffer.java](file://common/src/main/java/dev/engine_room/flywheel/backend/engine/uniform/UniformBuffer.java)
- [TextureBinder.java](file://common/src/main/java/dev/engine_room/flywheel/backend/engine/TextureBinder.java)
- [PipelineCompiler.java](file://common/src/main/java/dev/engine_room/flywheel/backend/compile/PipelineCompiler.java)
- [vertex_input.vert](file://common/src/main/resources/assets/flywheel/backend/lib/resources/assets/flywheel/glsl/vertex_input.vert)
- [vertex_input_instancing.vert](file://common/src/main/resources/assets/flywheel/backend/lib/resources/assets/flywheel/glsl/vertex_input_instancing.vert)
- [material.glsl](file://common/src/main/resources/assets/flywheel/backend/lib/resources/assets/flywheel/glsl/material.glsl)
- [fog.glsl](file://common/src/main/resources/assets/flywheel/backend/lib/resources/assets/flywheel/glsl/fog.glsl)

## 详细组件分析

### 材质属性与数据结构
- 材质块定义：集中声明材质相关统一变量（如基础色、粗糙度、金属度、法线强度、透明度阈值等），并通过标准布局保证CPU/GPU一致性。
- 打包材质：将多个标量压缩为向量或整数位域，减少带宽占用与采样分支。
- 顶点输入：定义位置、法线、切线、UV等属性，支持实例化与非实例化两种路径。

```mermaid
classDiagram
class MaterialBlock {
+基础色
+粗糙度
+金属度
+法线强度
+透明度阈值
+材质ID
}
class PackedMaterial {
+压缩材质字段
+解包方法
}
class VertexInput {
+位置
+法线
+切线
+UV
}
MaterialBlock <.. PackedMaterial : "压缩/解包"
VertexInput --> MaterialBlock : "参与材质计算"
```

**图表来源** 
- [flw_material_block.glsl](file://common/src/main/resources/assets/flywheel/backend/lib/resources/assets/flywheel/glsl/flw_material_block.glsl)
- [packed_material.glsl](file://common/src/main/resources/assets/flywheel/backend/lib/resources/assets/flywheel/glsl/packed_material.glsl)
- [vertex_input.vert](file://common/src/main/resources/assets/flywheel/backend/lib/resources/assets/flywheel/glsl/vertex_input.vert)
- [vertex_input_instancing.vert](file://common/src/main/resources/assets/flywheel/backend/lib/resources/assets/flywheel/glsl/vertex_input_instancing.vert)

**章节来源**
- [flw_material_block.glsl](file://common/src/main/resources/assets/flywheel/backend/lib/resources/assets/flywheel/glsl/flw_material_block.glsl)
- [packed_material.glsl](file://common/src/main/resources/assets/flywheel/backend/lib/resources/assets/flywheel/glsl/packed_material.glsl)
- [vertex_input.vert](file://common/src/main/resources/assets/flywheel/backend/lib/resources/assets/flywheel/glsl/vertex_input.vert)
- [vertex_input_instancing.vert](file://common/src/main/resources/assets/flywheel/backend/lib/resources/assets/flywheel/glsl/vertex_input_instancing.vert)

### PBR材质模型与高级特性
- PBR计算：基于物理的反射模型，结合漫反射、镜面反射与环境光遮蔽，使用粗糙度与金属度控制表面响应。
- 法线贴图：通过切线空间法线扰动微表面法线，增强细节表现。
- 粗糙度映射：使用纹理或参数控制微表面分布，影响高光扩散范围。
- 透明与裁剪：依据透明度阈值或Alpha混合实现半透明效果。

```mermaid
flowchart TD
Start(["开始"]) --> ReadTex["读取材质纹理<br/>漫反射/法线/粗糙度/金属度"]
ReadTex --> ComputeNormal["计算法线<br/>切线空间变换"]
ComputeNormal --> BRDF["PBR BRDF计算<br/>漫反射+镜面反射"]
BRDF --> RoughnessMap{"是否启用粗糙度映射?"}
RoughnessMap --> |是| SampleRough["采样粗糙度纹理"]
RoughnessMap --> |否| UseParam["使用参数粗糙度"]
SampleRough --> ApplyEnv["环境映射/IBL"]
UseParam --> ApplyEnv
ApplyEnv --> Transparency{"是否透明/裁剪?"}
Transparency --> |是| AlphaBlend["Alpha混合/裁剪"]
Transparency --> |否| OutputColor["输出颜色"]
AlphaBlend --> OutputColor
OutputColor --> End(["结束"])
```

**图表来源** 
- [material.glsl](file://common/src/main/resources/assets/flywheel/backend/lib/resources/assets/flywheel/glsl/material.glsl)
- [diffuse.glsl](file://common/src/main/resources/assets/flywheel/backend/lib/resources/assets/flywheel/glsl/diffuse.glsl)
- [light_lut.glsl](file://common/src/main/resources/assets/flywheel/backend/lib/resources/assets/flywheel/glsl/light_lut.glsl)

**章节来源**
- [material.glsl](file://common/src/main/resources/assets/flywheel/backend/lib/resources/assets/flywheel/glsl/material.glsl)
- [diffuse.glsl](file://common/src/main/resources/assets/flywheel/backend/lib/resources/assets/flywheel/glsl/diffuse.glsl)
- [light_lut.glsl](file://common/src/main/resources/assets/flywheel/backend/lib/resources/assets/flywheel/glsl/light_lut.glsl)

### 材质参数传递机制
- 统一变量写入：通过UniformWriter与Std140游标将材质块与全局统一变量写入UniformBuffer，确保对齐与顺序正确。
- 纹理绑定：TextureBinder将材质纹理绑定至指定纹理单元，避免状态切换开销。
- 变体选择：根据材质标志（如是否启用法线贴图、PBR、雾效）选择对应着色器变体，减少运行时分支。

```mermaid
sequenceDiagram
participant Java as "Java后端"
participant UW as "UniformWriter"
participant UB as "UniformBuffer"
participant TB as "TextureBinder"
participant Shader as "着色器程序"
Java->>UW : "构建材质块与全局统一变量"
UW->>UB : "写入标准布局数据"
Java->>TB : "绑定材质纹理到纹理单元"
Java->>Shader : "激活着色器变体"
Shader-->>Java : "渲染完成"
```

**图表来源** 
- [UniformWriter.java](file://common/src/main/java/dev/engine_room/flywheel/backend/engine/uniform/UniformWriter.java)
- [Std140UniformWriterCursor.java](file://common/src/main/java/dev/engine_room/flywheel/backend/engine/uniform/Std140UniformWriterCursor.java)
- [UniformBuffer.java](file://common/src/main/java/dev/engine_room/flywheel/backend/engine/uniform/UniformBuffer.java)
- [TextureBinder.java](file://common/src/main/java/dev/engine_room/flywheel/backend/engine/TextureBinder.java)
- [MaterialBlock.java](file://common/src/main/java/dev/engine_room/flywheel/backend/engine/uniform/MaterialBlock.java)

**章节来源**
- [UniformWriter.java](file://common/src/main/java/dev/engine_room/flywheel/backend/engine/uniform/UniformWriter.java)
- [Std140UniformWriterCursor.java](file://common/src/main/java/dev/engine_room/flywheel/backend/engine/uniform/Std140UniformWriterCursor.java)
- [UniformBuffer.java](file://common/src/main/java/dev/engine_room/flywheel/backend/engine/uniform/UniformBuffer.java)
- [TextureBinder.java](file://common/src/main/java/dev/engine_room/flywheel/backend/engine/TextureBinder.java)
- [MaterialBlock.java](file://common/src/main/java/dev/engine_room/flywheel/backend/engine/uniform/MaterialBlock.java)

### 渲染状态管理
- 深度测试与混合：根据材质类型（不透明、半透明、裁剪）配置深度测试与混合模式。
- 写掩码：控制颜色与深度通道的写入，优化多通道渲染。
- OIT支持：对复杂透明场景采用排序无关透明（OIT）管线，提升视觉质量。

```mermaid
stateDiagram-v2
[*] --> 不透明
不透明 --> 半透明 : "透明度>阈值"
不透明 --> 裁剪 : "Alpha<阈值"
半透明 --> 不透明 : "关闭混合"
裁剪 --> 不透明 : "关闭裁剪"
半透明 --> OIT : "复杂透明场景"
OIT --> 半透明 : "简化场景"
```

**图表来源** 
- [MaterialRenderState.java](file://common/src/main/java/dev/engine_room/flywheel/backend/engine/MaterialRenderState.java)
- [OitPrograms.java](file://common/src/main/java/dev/engine_room/flywheel/backend/compile/OitPrograms.java)

**章节来源**
- [MaterialRenderState.java](file://common/src/main/java/dev/engine_room/flywheel/backend/engine/MaterialRenderState.java)
- [OitPrograms.java](file://common/src/main/java/dev/engine_room/flywheel/backend/compile/OitPrograms.java)

### 着色器变体生成与优化策略
- 变体标志：通过编译期宏控制功能开关（如法线贴图、PBR、雾效、实例化），减少运行时分支。
- 管线缓存：复用已编译的着色器程序，降低启动开销。
- 资源合并：将多个小纹理合并为大图集，减少采样次数与状态切换。

```mermaid
flowchart TD
Flags["材质标志集合"] --> SelectVS["选择顶点着色器变体"]
Flags --> SelectFS["选择片段着色器变体"]
SelectVS --> Link["链接程序"]
SelectFS --> Link
Link --> Cache["缓存程序对象"]
Cache --> Draw["绘制调用"]
```

**图表来源** 
- [PipelineCompiler.java](file://common/src/main/java/dev/engine_room/flywheel/backend/compile/PipelineCompiler.java)
- [FlwPrograms.java](file://common/src/main/java/dev/engine_room/flywheel/backend/compile/FlwPrograms.java)
- [InstancingPrograms.java](file://common/src/main/java/dev/engine_room/flywheel/backend/compile/InstancingPrograms.java)
- [OitPrograms.java](file://common/src/main/java/dev/engine_room/flywheel/backend/compile/OitPrograms.java)

**章节来源**
- [PipelineCompiler.java](file://common/src/main/java/dev/engine_room/flywheel/backend/compile/PipelineCompiler.java)
- [FlwPrograms.java](file://common/src/main/java/dev/engine_room/flywheel/backend/compile/FlwPrograms.java)
- [InstancingPrograms.java](file://common/src/main/java/dev/engine_room/flywheel/backend/compile/InstancingPrograms.java)
- [OitPrograms.java](file://common/src/main/java/dev/engine_room/flywheel/backend/compile/OitPrograms.java)

### 材质开发工作流程
- 定义材质属性：在材质块中声明所需字段，确保与Java端编码一致。
- 编写着色器逻辑：在material.glsl中实现材质计算，按需引入diffuse.glsl与light_lut.glsl。
- 配置渲染状态：根据材质特性设置深度测试、混合模式与写掩码。
- 绑定资源：在绘制前绑定纹理与统一变量，确保纹理单元与布局正确。
- 调试与优化：使用调试工具检查着色器错误，评估性能瓶颈，必要时启用变体或合并资源。

**章节来源**
- [flw_material_block.glsl](file://common/src/main/resources/assets/flywheel/backend/lib/resources/assets/flywheel/glsl/flw_material_block.glsl)
- [material.glsl](file://common/src/main/resources/assets/flywheel/backend/lib/resources/assets/flywheel/glsl/material.glsl)
- [diffuse.glsl](file://common/src/main/resources/assets/flywheel/backend/lib/resources/assets/flywheel/glsl/diffuse.glsl)
- [light_lut.glsl](file://common/src/main/resources/assets/flywheel/backend/lib/resources/assets/flywheel/glsl/light_lut.glsl)
- [MaterialRenderState.java](file://common/src/main/java/dev/engine_room/flywheel/backend/engine/MaterialRenderState.java)
- [TextureBinder.java](file://common/src/main/java/dev/engine_room/flywheel/backend/engine/TextureBinder.java)

## 依赖关系分析
材质系统各组件之间的依赖关系如下：Java后端负责材质编码与状态管理，GLSL资源提供着色器实现，两者通过统一变量与纹理接口交互。

```mermaid
graph LR
ME["MaterialEncoder"] --> UB["UniformBuffer"]
ME --> UW["UniformWriter"]
MRS["MaterialRenderState"] --> UB
MRS --> TB["TextureBinder"]
FP["FlwPrograms"] --> PC["PipelineCompiler"]
PL["Pipelines"] --> PC
IP["InstancingPrograms"] --> PC
OP["OitPrograms"] --> PC
UB --> UG["uniforms.glsl"]
UB --> FO["fog.glsl"]
UB --> FR["frame.glsl"]
UB --> LV["level.glsl"]
UB --> OPN["options.glsl"]
UB --> PLR["player.glsl"]
VS["vertex_input*.vert"] --> MAT["material.glsl"]
FS["common.frag"] --> MAT
MAT --> DF["diffuse.glsl"]
MAT --> LUT["light_lut.glsl"]
```

**图表来源** 
- [MaterialEncoder.java](file://common/src/main/java/dev/engine_room/flywheel/backend/engine/MaterialEncoder.java)
- [MaterialRenderState.java](file://common/src/main/java/dev/engine_room/flywheel/backend/engine/MaterialRenderState.java)
- [UniformBuffer.java](file://common/src/main/java/dev/engine_room/flywheel/backend/engine/uniform/UniformBuffer.java)
- [UniformWriter.java](file://common/src/main/java/dev/engine_room/flywheel/backend/engine/uniform/UniformWriter.java)
- [TextureBinder.java](file://common/src/main/java/dev/engine_room/flywheel/backend/engine/TextureBinder.java)
- [FlwPrograms.java](file://common/src/main/java/dev/engine_room/flywheel/backend/compile/FlwPrograms.java)
- [Pipelines.java](file://common/src/main/java/dev/engine_room/flywheel/backend/compile/Pipelines.java)
- [PipelineCompiler.java](file://common/src/main/java/dev/engine_room/flywheel/backend/compile/PipelineCompiler.java)
- [InstancingPrograms.java](file://common/src/main/java/dev/engine_room/flywheel/backend/compile/InstancingPrograms.java)
- [OitPrograms.java](file://common/src/main/java/dev/engine_room/flywheel/backend/compile/OitPrograms.java)
- [uniforms.glsl](file://common/src/main/resources/assets/flywheel/backend/lib/resources/assets/flywheel/glsl/uniforms.glsl)
- [fog.glsl](file://common/src/main/resources/assets/flywheel/backend/lib/resources/assets/flywheel/glsl/fog.glsl)
- [frame.glsl](file://common/src/main/resources/assets/flywheel/backend/lib/resources/assets/flywheel/glsl/frame.glsl)
- [level.glsl](file://common/src/main/resources/assets/flywheel/backend/lib/resources/assets/flywheel/glsl/level.glsl)
- [options.glsl](file://common/src/main/resources/assets/flywheel/backend/lib/resources/assets/flywheel/glsl/options.glsl)
- [player.glsl](file://common/src/main/resources/assets/flywheel/backend/lib/resources/assets/flywheel/glsl/player.glsl)
- [vertex_input.vert](file://common/src/main/resources/assets/flywheel/backend/lib/resources/assets/flywheel/glsl/vertex_input.vert)
- [vertex_input_instancing.vert](file://common/src/main/resources/assets/flywheel/backend/lib/resources/assets/flywheel/glsl/vertex_input_instancing.vert)
- [material.glsl](file://common/src/main/resources/assets/flywheel/backend/lib/resources/assets/flywheel/glsl/material.glsl)
- [common.frag](file://common/src/main/resources/assets/flywheel/backend/lib/resources/assets/flywheel/glsl/common.frag)
- [diffuse.glsl](file://common/src/main/resources/assets/flywheel/backend/lib/resources/assets/flywheel/glsl/diffuse.glsl)
- [light_lut.glsl](file://common/src/main/resources/assets/flywheel/backend/lib/resources/assets/flywheel/glsl/light_lut.glsl)

**章节来源**
- [MaterialEncoder.java](file://common/src/main/java/dev/engine_room/flywheel/backend/engine/MaterialEncoder.java)
- [MaterialRenderState.java](file://common/src/main/java/dev/engine_room/flywheel/backend/engine/MaterialRenderState.java)
- [UniformBuffer.java](file://common/src/main/java/dev/engine_room/flywheel/backend/engine/uniform/UniformBuffer.java)
- [UniformWriter.java](file://common/src/main/java/dev/engine_room/flywheel/backend/engine/uniform/UniformWriter.java)
- [TextureBinder.java](file://common/src/main/java/dev/engine_room/flywheel/backend/engine/TextureBinder.java)
- [FlwPrograms.java](file://common/src/main/java/dev/engine_room/flywheel/backend/compile/FlwPrograms.java)
- [Pipelines.java](file://common/src/main/java/dev/engine_room/flywheel/backend/compile/Pipelines.java)
- [PipelineCompiler.java](file://common/src/main/java/dev/engine_room/flywheel/backend/compile/PipelineCompiler.java)
- [InstancingPrograms.java](file://common/src/main/java/dev/engine_room/flywheel/backend/compile/InstancingPrograms.java)
- [OitPrograms.java](file://common/src/main/java/dev/engine_room/flywheel/backend/compile/OitPrograms.java)
- [uniforms.glsl](file://common/src/main/resources/assets/flywheel/backend/lib/resources/assets/flywheel/glsl/uniforms.glsl)
- [fog.glsl](file://common/src/main/resources/assets/flywheel/backend/lib/resources/assets/flywheel/glsl/fog.glsl)
- [frame.glsl](file://common/src/main/resources/assets/flywheel/backend/lib/resources/assets/flywheel/glsl/frame.glsl)
- [level.glsl](file://common/src/main/resources/assets/flywheel/backend/lib/resources/assets/flywheel/glsl/level.glsl)
- [options.glsl](file://common/src/main/resources/assets/flywheel/backend/lib/resources/assets/flywheel/glsl/options.glsl)
- [player.glsl](file://common/src/main/resources/assets/flywheel/backend/lib/resources/assets/flywheel/glsl/player.glsl)
- [vertex_input.vert](file://common/src/main/resources/assets/flywheel/backend/lib/resources/assets/flywheel/glsl/vertex_input.vert)
- [vertex_input_instancing.vert](file://common/src/main/resources/assets/flywheel/backend/lib/resources/assets/flywheel/glsl/vertex_input_instancing.vert)
- [material.glsl](file://common/src/main/resources/assets/flywheel/backend/lib/resources/assets/flywheel/glsl/material.glsl)
- [common.frag](file://common/src/main/resources/assets/flywheel/backend/lib/resources/assets/flywheel/glsl/common.frag)
- [diffuse.glsl](file://common/src/main/resources/assets/flywheel/backend/lib/resources/assets/flywheel/glsl/diffuse.glsl)
- [light_lut.glsl](file://common/src/main/resources/assets/flywheel/backend/lib/resources/assets/flywheel/glsl/light_lut.glsl)

## 性能考量
- 减少状态切换：批量绑定纹理与统一变量，避免频繁切换。
- 使用变体而非分支：通过编译期宏选择功能，降低运行时分支开销。
- 纹理图集：合并小纹理为大图集，提高缓存命中率。
- 合理精度：在移动端或低端设备上使用较低精度类型以减少带宽。
- OIT慎用：仅在必要场景启用排序无关透明，避免额外Pass开销。

[本节为通用指导，无需特定文件引用]

## 故障排查指南
- 着色器编译错误：检查GLSL语法与宏定义，确认资源路径与版本兼容。
- 材质显示异常：验证材质块字段与Java端编码一致，检查纹理绑定单元与采样器状态。
- 性能问题：使用性能分析工具定位热点，考虑简化材质计算或启用更优变体。
- 透明渲染问题：调整混合模式与深度测试，必要时启用OIT。

**章节来源**
- [api_impl.glsl](file://common/src/main/resources/assets/flywheel/backend/lib/resources/assets/flywheel/glsl/api_impl.glsl)
- [common.frag](file://common/src/main/resources/assets/flywheel/backend/lib/resources/assets/flywheel/glsl/common.frag)
- [MaterialRenderState.java](file://common/src/main/java/dev/engine_room/flywheel/backend/engine/MaterialRenderState.java)

## 结论
Flywheel材质系统通过Java后端与GLSL着色器的紧密协作，实现了高效、可扩展的材质渲染框架。开发者可通过定义材质属性、编写着色器逻辑与配置渲染状态，快速实现高质量材质效果。遵循本文档提供的流程与最佳实践，可有效提升材质开发效率与渲染性能。

[本节为总结性内容，无需特定文件引用]

## 附录
- 常用GLSL资源说明：
  - uniforms.glsl：框架级统一变量声明
  - fog.glsl：雾效计算函数
  - frame.glsl：帧相关数据（时间、分辨率等）
  - level.glsl：层级相关数据（光照、天空等）
  - options.glsl：渲染选项（质量、特效开关）
  - player.glsl：玩家相关数据（视角、相机矩阵）
  - diffuse.glsl：漫反射与光照辅助函数
  - light_lut.glsl：光照查找表与预积分
  - common.frag：通用片段工具函数
  - api_impl.glsl：API实现与调试接口

**章节来源**
- [uniforms.glsl](file://common/src/main/resources/assets/flywheel/backend/lib/resources/assets/flywheel/glsl/uniforms.glsl)
- [fog.glsl](file://common/src/main/resources/assets/flywheel/backend/lib/resources/assets/flywheel/glsl/fog.glsl)
- [frame.glsl](file://common/src/main/resources/assets/flywheel/backend/lib/resources/assets/flywheel/glsl/frame.glsl)
- [level.glsl](file://common/src/main/resources/assets/flywheel/backend/lib/resources/assets/flywheel/glsl/level.glsl)
- [options.glsl](file://common/src/main/resources/assets/flywheel/backend/lib/resources/assets/flywheel/glsl/options.glsl)
- [player.glsl](file://common/src/main/resources/assets/flywheel/backend/lib/resources/assets/flywheel/glsl/player.glsl)
- [diffuse.glsl](file://common/src/main/resources/assets/flywheel/backend/lib/resources/assets/flywheel/glsl/diffuse.glsl)
- [light_lut.glsl](file://common/src/main/resources/assets/flywheel/backend/lib/resources/assets/flywheel/glsl/light_lut.glsl)
- [common.frag](file://common/src/main/resources/assets/flywheel/backend/lib/resources/assets/flywheel/glsl/common.frag)
- [api_impl.glsl](file://common/src/main/resources/assets/flywheel/backend/lib/resources/assets/flywheel/glsl/api_impl.glsl)