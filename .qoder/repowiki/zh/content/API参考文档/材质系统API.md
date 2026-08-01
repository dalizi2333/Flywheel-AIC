# 材质系统API

<cite>
**本文引用的文件**   
- [Material.java](file://common/src/api/java/dev/engine_room/flywheel/api/material/Material.java)
- [MaterialShaders.java](file://common/src/api/java/dev/engine_room/flywheel/api/material/MaterialShaders.java)
- [FogShader.java](file://common/src/api/java/dev/engine_room/flywheel/api/material/FogShader.java)
- [CutoutShader.java](file://common/src/api/java/dev/engine_room/flywheel/api/material/CutoutShader.java)
- [LightShader.java](file://common/src/api/java/dev/engine_room/flywheel/api/material/LightShader.java)
- [CardinalLightingMode.java](file://common/src/api/java/dev/engine_room/flywheel/api/material/CardinalLightingMode.java)
- [Transparency.java](file://common/src/api/java/dev/engine_room/flywheel/api/material/Transparency.java)
- [DepthTest.java](file://common/src/api/java/dev/engine_room/flywheel/api/material/DepthTest.java)
- [WriteMask.java](file://common/src/api/java/dev/engine_room/flywheel/api/material/WriteMask.java)
- [SimpleMaterial.java](file://common/src/lib/java/dev/engine_room/flywheel/lib/material/SimpleMaterial.java)
- [Materials.java](file://common/src/lib/java/dev/engine_room/flywheel/lib/material/Materials.java)
- [MaterialEncoder.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/MaterialEncoder.java)
- [MaterialRenderState.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/MaterialRenderState.java)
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
10. [附录：自定义材质创建示例与最佳实践](#附录自定义材质创建示例与最佳实践)

## 简介
本文件系统性梳理 Flywheel 材质系统 API，围绕 Material 接口的材质定义能力展开，涵盖着色器绑定、纹理管理与渲染状态设置。重点说明：
- MaterialShaders 的顶点/片元着色器组合机制
- CardinalLightingMode 的方向光照模式配置
- Transparency 透明度混合选项与效果
- DepthTest 深度测试的比较函数
- WriteMask 颜色通道写入控制
并提供完整的代码级示例路径，展示如何创建自定义材质（含着色器集成、纹理绑定与渲染状态配置），以及材质的继承与组合模式和性能优化建议。

## 项目结构
材质系统由三层构成：
- API 层：定义材质接口与枚举类型，供上层调用
- 库实现层：提供默认材质与构建器，便于快速创建与复用
- 后端引擎层：将材质属性编码为紧凑位域并驱动 GPU 渲染状态

```mermaid
graph TB
subgraph "API 层"
A["Material 接口"]
B["MaterialShaders"]
C["FogShader / CutoutShader / LightShader"]
D["Transparency / DepthTest / WriteMask / CardinalLightingMode"]
end
subgraph "库实现层"
E["SimpleMaterial + Builder"]
F["Materials 预置材质"]
end
subgraph "后端引擎层"
G["MaterialEncoder 打包属性"]
H["MaterialRenderState 设置GPU状态"]
end
A --> B
A --> C
A --> D
E --> A
F --> E
G --> A
H --> A
```

图表来源 
- [Material.java:1-103](file://common/src/api/java/dev/engine_room/flywheel/api/material/Material.java#L1-L103)
- [MaterialShaders.java:1-19](file://common/src/api/java/dev/engine_room/flywheel/api/material/MaterialShaders.java#L1-L19)
- [FogShader.java:1-14](file://common/src/api/java/dev/engine_room/flywheel/api/material/FogShader.java#L1-L14)
- [CutoutShader.java:1-14](file://common/src/api/java/dev/engine_room/flywheel/api/material/CutoutShader.java#L1-L14)
- [LightShader.java:1-14](file://common/src/api/java/dev/engine_room/flywheel/api/material/LightShader.java#L1-L14)
- [Transparency.java:1-82](file://common/src/api/java/dev/engine_room/flywheel/api/material/Transparency.java#L1-L82)
- [DepthTest.java:1-14](file://common/src/api/java/dev/engine_room/flywheel/api/material/DepthTest.java#L1-L14)
- [WriteMask.java:1-26](file://common/src/api/java/dev/engine_room/flywheel/api/material/WriteMask.java#L1-L26)
- [SimpleMaterial.java:1-382](file://common/src/lib/java/dev/engine_room/flywheel/lib/material/SimpleMaterial.java#L1-L382)
- [Materials.java:1-71](file://common/src/lib/java/dev/engine_room/flywheel/lib/material/Materials.java#L1-L71)
- [MaterialEncoder.java:1-86](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/MaterialEncoder.java#L1-L86)
- [MaterialRenderState.java:1-306](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/MaterialRenderState.java#L1-L306)

章节来源
- [Material.java:1-103](file://common/src/api/java/dev/engine_room/flywheel/api/material/Material.java#L1-L103)
- [SimpleMaterial.java:1-382](file://common/src/lib/java/dev/engine_room/flywheel/lib/material/SimpleMaterial.java#L1-L382)
- [MaterialEncoder.java:1-86](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/MaterialEncoder.java#L1-L86)
- [MaterialRenderState.java:1-306](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/MaterialRenderState.java#L1-L306)

## 核心组件
- Material 接口：聚合材质所有渲染相关配置，包括着色器、纹理、过滤与mipmap、背面剔除、多边形偏移、深度测试、透明度、写掩码、叠加渲染、光照开关、方向光照模式与环境光遮蔽等。
- MaterialShaders：顶点/片元着色器对，标识符路径前自动添加 flywheel/ 命名空间。
- FogShader/CutoutShader/LightShader：分别控制雾效、裁剪丢弃与GPU光照片段逻辑。
- Transparency：多种混合模式，覆盖不透明、加性、闪电、魔咒闪烁、碎裂、半透明及顺序无关半透明（OIT）。
- DepthTest：标准深度比较函数集合。
- WriteMask：控制颜色与深度缓冲的写入权限。
- SimpleMaterial：基于 Builder 的可变构造器模式实现，支持从已有材质复制扩展。
- Materials：内置常用材质常量，如实体块、镂空块、半透明、魔咒闪烁等。
- MaterialEncoder：将材质属性打包为紧凑整型位域，用于Uber Shader选择与批处理。
- MaterialRenderState：根据材质配置设置OpenGL状态（纹理、剔除、多边形偏移、深度测试、混合、写掩码）并提供排序与相等性判断。

章节来源
- [Material.java:1-103](file://common/src/api/java/dev/engine_room/flywheel/api/material/Material.java#L1-L103)
- [MaterialShaders.java:1-19](file://common/src/api/java/dev/engine_room/flywheel/api/material/MaterialShaders.java#L1-L19)
- [FogShader.java:1-14](file://common/src/api/java/dev/engine_room/flywheel/api/material/FogShader.java#L1-L14)
- [CutoutShader.java:1-14](file://common/src/api/java/dev/engine_room/flywheel/api/material/CutoutShader.java#L1-L14)
- [LightShader.java:1-14](file://common/src/api/java/dev/engine_room/flywheel/api/material/LightShader.java#L1-L14)
- [Transparency.java:1-82](file://common/src/api/java/dev/engine_room/flywheel/api/material/Transparency.java#L1-L82)
- [DepthTest.java:1-14](file://common/src/api/java/dev/engine_room/flywheel/api/material/DepthTest.java#L1-L14)
- [WriteMask.java:1-26](file://common/src/api/java/dev/engine_room/flywheel/api/material/WriteMask.java#L1-L26)
- [SimpleMaterial.java:1-382](file://common/src/lib/java/dev/engine_room/flywheel/lib/material/SimpleMaterial.java#L1-L382)
- [Materials.java:1-71](file://common/src/lib/java/dev/engine_room/flywheel/lib/material/Materials.java#L1-L71)
- [MaterialEncoder.java:1-86](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/MaterialEncoder.java#L1-L86)
- [MaterialRenderState.java:1-306](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/MaterialRenderState.java#L1-L306)

## 架构总览
材质系统在渲染管线中的关键流程如下：
- 应用层通过 Material 接口描述材质
- 库层使用 SimpleMaterial.Builder 构建具体材质实例
- 后端将材质属性编码为位域，选择 Uber Shader 片段
- 渲染阶段按材质排序并设置 OpenGL 状态

```mermaid
sequenceDiagram
participant App as "应用层"
participant Builder as "SimpleMaterial.Builder"
participant Mat as "Material"
participant Enc as "MaterialEncoder"
participant Rnd as "MaterialRenderState"
participant GL as "OpenGL"
App->>Builder : 配置材质属性
Builder-->>App : 构建 Material
App->>Enc : packProperties(material)
Enc-->>App : 打包位域
App->>Rnd : setup(material)
Rnd->>GL : 绑定纹理/设置混合/深度/写掩码
Rnd-->>App : 完成渲染状态设置
```

图表来源 
- [SimpleMaterial.java:156-382](file://common/src/lib/java/dev/engine_room/flywheel/lib/material/SimpleMaterial.java#L156-L382)
- [MaterialEncoder.java:59-85](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/MaterialEncoder.java#L59-L85)
- [MaterialRenderState.java:27-149](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/MaterialRenderState.java#L27-L149)

## 详细组件分析

### Material 接口与着色器绑定
- 着色器绑定：shaders() 返回顶点/片元着色器对；fog()/cutout()/light() 分别返回雾、裁剪、光照片段着色器标识符
- 纹理管理：texture() 指定纹理资源；blur()/mipmap() 控制采样滤波与多级渐远纹理
- 渲染状态：backfaceCulling()/polygonOffset()/depthTest()/transparency()/writeMask()/useOverlay()/useLight()/cardinalLightingMode()/ambientOcclusion()
- 相等性：equals(other) 逐字段比较以判定材质等价

```mermaid
classDiagram
class Material {
+shaders() MaterialShaders
+fog() FogShader
+cutout() CutoutShader
+light() LightShader
+texture() Identifier
+blur() boolean
+mipmap() boolean
+backfaceCulling() boolean
+polygonOffset() boolean
+depthTest() DepthTest
+transparency() Transparency
+writeMask() WriteMask
+useOverlay() boolean
+useLight() boolean
+cardinalLightingMode() CardinalLightingMode
+ambientOcclusion() boolean
+equals(other) boolean
}
class MaterialShaders {
+vertexSource() Identifier
+fragmentSource() Identifier
}
class FogShader { +source() Identifier }
class CutoutShader { +source() Identifier }
class LightShader { +source() Identifier }
class DepthTest
class Transparency
class WriteMask
class CardinalLightingMode
Material --> MaterialShaders : "包含"
Material --> FogShader : "包含"
Material --> CutoutShader : "包含"
Material --> LightShader : "包含"
Material --> DepthTest : "使用"
Material --> Transparency : "使用"
Material --> WriteMask : "使用"
Material --> CardinalLightingMode : "使用"
```

图表来源 
- [Material.java:1-103](file://common/src/api/java/dev/engine_room/flywheel/api/material/Material.java#L1-L103)
- [MaterialShaders.java:1-19](file://common/src/api/java/dev/engine_room/flywheel/api/material/MaterialShaders.java#L1-L19)
- [FogShader.java:1-14](file://common/src/api/java/dev/engine_room/flywheel/api/material/FogShader.java#L1-L14)
- [CutoutShader.java:1-14](file://common/src/api/java/dev/engine_room/flywheel/api/material/CutoutShader.java#L1-L14)
- [LightShader.java:1-14](file://common/src/api/java/dev/engine_room/flywheel/api/material/LightShader.java#L1-L14)
- [DepthTest.java:1-14](file://common/src/api/java/dev/engine_room/flywheel/api/material/DepthTest.java#L1-L14)
- [Transparency.java:1-82](file://common/src/api/java/dev/engine_room/flywheel/api/material/Transparency.java#L1-L82)
- [WriteMask.java:1-26](file://common/src/api/java/dev/engine_room/flywheel/api/material/WriteMask.java#L1-L26)
- [CardinalLightingMode.java:1-25](file://common/src/api/java/dev/engine_room/flywheel/api/material/CardinalLightingMode.java#L1-L25)

章节来源
- [Material.java:1-103](file://common/src/api/java/dev/engine_room/flywheel/api/material/Material.java#L1-L103)

### MaterialShaders 的材质着色器组合机制
- vertexSource()/fragmentSource() 返回着色器资源标识符，路径前自动添加 flywheel/ 命名空间
- 与 Material 结合后，可灵活替换顶点/片元着色器以实现不同渲染风格

章节来源
- [MaterialShaders.java:1-19](file://common/src/api/java/dev/engine_room/flywheel/api/material/MaterialShaders.java#L1-L19)

### CardinalLightingMode 的方向光照模式配置
- OFF：不进行法线相关的暗化
- CHUNK：世界空间法线暗化，匹配区块几何外观
- ENTITY：依据 RenderSystem 设置的“光照方向”进行暗化，匹配实体外观

章节来源
- [CardinalLightingMode.java:1-25](file://common/src/api/java/dev/engine_room/flywheel/api/material/CardinalLightingMode.java#L1-L25)

### Transparency 透明度混合的设置选项和效果
- OPAQUE：无混合，适用于实心与镂空几何
- ADDITIVE：加法混合 out = src + dst
- LIGHTNING：闪电混合 out = src * alpha_src + dst
- GLINT：魔咒闪烁混合 color_out = color_src^2 + color_dst, alpha_out = alpha_dst
- CRUMBLING：碎裂混合 color_out = 2 * color_src * color_dst, alpha_out = alpha_src
- TRANSLUCENT：半透明混合 color_out = color_src * alpha_src + color_dst * (1 - alpha_src), alpha_out = alpha_src + alpha_dst * (1 - alpha_src)
- ORDER_INDEPENDENT：若后端支持则使用 OIT 近似 TRANSLUCENT；否则退化为 TRANSLUCENT

章节来源
- [Transparency.java:1-82](file://common/src/api/java/dev/engine_room/flywheel/api/material/Transparency.java#L1-L82)

### DepthTest 深度测试的配置和比较函数
- OFF/NEVER/LESS/EQUAL/LEQUAL/GREATER/NOTEQUAL/GEQUAL/ALWAYS
- 对应 OpenGL 深度函数，控制片段是否通过深度测试

章节来源
- [DepthTest.java:1-14](file://common/src/api/java/dev/engine_room/flywheel/api/material/DepthTest.java#L1-L14)

### WriteMask 颜色通道的写入控制
- COLOR_DEPTH：同时写入颜色与深度缓冲
- COLOR：仅写入颜色缓冲
- DEPTH：仅写入深度缓冲
- 提供 color()/depth() 便捷方法判断写入目标

章节来源
- [WriteMask.java:1-26](file://common/src/api/java/dev/engine_room/flywheel/api/material/WriteMask.java#L1-L26)

### SimpleMaterial 与材质继承/组合模式
- 通过 Builder 模式逐步配置材质属性
- builderOf(existingMaterial) 支持从已有材质复制并修改，形成继承式组合
- 默认值集中定义在 Builder 构造函数中，便于统一维护

```mermaid
flowchart TD
Start(["开始"]) --> NewB["新建 Builder"]
NewB --> CopyFrom{"是否从现有材质复制?"}
CopyFrom --> |是| Copy["copyFrom(existingMaterial)"]
CopyFrom --> |否| Defaults["使用默认值初始化"]
Copy --> Configure["逐项配置属性"]
Defaults --> Configure
Configure --> Build["build() 生成不可变 Material"]
Build --> End(["结束"])
```

图表来源 
- [SimpleMaterial.java:166-207](file://common/src/lib/java/dev/engine_room/flywheel/lib/material/SimpleMaterial.java#L166-L207)
- [SimpleMaterial.java:377-382](file://common/src/lib/java/dev/engine_room/flywheel/lib/material/SimpleMaterial.java#L377-L382)

章节来源
- [SimpleMaterial.java:1-382](file://common/src/lib/java/dev/engine_room/flywheel/lib/material/SimpleMaterial.java#L1-L382)

### 材质属性到GPU状态的映射
- MaterialRenderState.setup(material) 依次设置纹理、背面剔除、多边形偏移、深度测试、透明度混合、写掩码
- MaterialRenderState.setupOit(material) 针对 OIT 路径调整颜色写入掩码
- 提供 reset() 恢复默认状态，确保渲染状态一致性

```mermaid
flowchart TD
S(["setup(material)"]) --> T["setupTexture(material)"]
T --> C["setupBackfaceCulling(backfaceCulling)"]
C --> P["setupPolygonOffset(polygonOffset)"]
P --> D["setupDepthTest(depthTest)"]
D --> B["setupTransparency(transparency)"]
B --> W["setupWriteMask(writeMask)"]
W --> E(["完成"])
```

图表来源 
- [MaterialRenderState.java:27-149](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/MaterialRenderState.java#L27-L149)

章节来源
- [MaterialRenderState.java:27-149](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/MaterialRenderState.java#L27-L149)

### 材质属性打包与Uber Shader选择
- MaterialEncoder.packProperties(material) 将材质属性压缩为整型位域，减少传输与比较开销
- MaterialEncoder.packUberShader(material) 打包雾与裁剪着色器索引，用于选择 Uber Shader 分支

```mermaid
flowchart TD
In(["输入 Material"]) --> PackP["packProperties(material)"]
In --> PackU["packUberShader(material)"]
PackP --> Bits["位域整数"]
PackU --> Indices["着色器索引"]
Bits --> Out(["输出"])
Indices --> Out
```

图表来源 
- [MaterialEncoder.java:59-85](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/MaterialEncoder.java#L59-L85)

章节来源
- [MaterialEncoder.java:1-86](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/MaterialEncoder.java#L1-L86)

## 依赖关系分析
- API 层被库实现层与后端引擎层共同依赖
- SimpleMaterial 依赖所有 API 枚举与着色器接口
- MaterialEncoder 依赖 Material 与枚举类型，负责位域打包
- MaterialRenderState 依赖 Material 与 OpenGL 状态管理，负责渲染状态设置

```mermaid
graph LR
API["API 层<br/>Material/Enums/Shaders"] --> Lib["库实现层<br/>SimpleMaterial/Materials"]
API --> Eng["后端引擎层<br/>MaterialEncoder/MaterialRenderState"]
Lib --> Eng
```

图表来源 
- [Material.java:1-103](file://common/src/api/java/dev/engine_room/flywheel/api/material/Material.java#L1-L103)
- [SimpleMaterial.java:1-382](file://common/src/lib/java/dev/engine_room/flywheel/lib/material/SimpleMaterial.java#L1-L382)
- [MaterialEncoder.java:1-86](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/MaterialEncoder.java#L1-L86)
- [MaterialRenderState.java:1-306](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/MaterialRenderState.java#L1-L306)

章节来源
- [Material.java:1-103](file://common/src/api/java/dev/engine_room/flywheel/api/material/Material.java#L1-L103)
- [SimpleMaterial.java:1-382](file://common/src/lib/java/dev/engine_room/flywheel/lib/material/SimpleMaterial.java#L1-L382)
- [MaterialEncoder.java:1-86](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/MaterialEncoder.java#L1-L86)
- [MaterialRenderState.java:1-306](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/MaterialRenderState.java#L1-L306)

## 性能考虑
- 使用 Order Independent 透明度时优先选择 ORDER_INDEPENDENT，以获得更优的半透明渲染质量与性能（若后端支持 OIT）
- 合理设置 mipmap 与 blur，避免不必要的滤波开销
- 使用 Materials 提供的预置材质以减少重复构建成本
- 利用 MaterialRenderState.compare 排序材质，减少状态切换
- 使用 MaterialEncoder.packProperties 将材质属性打包为位域，降低比较与传输成本

[本节为通用指导，无需特定文件引用]

## 故障排查指南
- 纹理未生效或模糊异常：检查 blur()/mipmap() 设置与纹理资源标识符是否正确
- 深度冲突或遮挡错误：确认 depthTest() 与 writeMask() 配置是否符合预期
- 混合效果不符合预期：核对 transparency() 对应的混合方程与 Alpha 源
- 光照模式异常：检查 cardinalLightingMode() 与 useLight() 开关
- 材质相等性判断失败：确保 Material.equals() 涉及的字段一致，尤其是着色器源与纹理标识符

章节来源
- [MaterialRenderState.java:189-231](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/MaterialRenderState.java#L189-L231)
- [Material.java:73-101](file://common/src/api/java/dev/engine_room/flywheel/api/material/Material.java#L73-L101)

## 结论
Flywheel 材质系统通过清晰的 API 分层与高效的位域打包，实现了灵活的材质定义与高性能渲染。开发者可通过 SimpleMaterial.Builder 快速构建材质，借助预置材质与排序策略优化渲染状态切换，并结合后端编码器与渲染状态管理器获得稳定一致的视觉效果。

[本节为总结性内容，无需特定文件引用]

## 附录：自定义材质创建示例与最佳实践
- 创建基础材质：使用 SimpleMaterial.builder() 配置纹理、着色器、透明度、深度测试与写掩码，然后 build()
- 继承与组合：使用 SimpleMaterial.builderOf(existingMaterial) 复制已有材质并修改部分属性
- 着色器集成：通过 shaders()/fog()/cutout()/light() 指定顶点/片元着色器与片段逻辑
- 纹理绑定：texture() 指定纹理资源；blur()/mipmap() 控制采样行为
- 渲染状态配置：depthTest()/transparency()/writeMask()/backfaceCulling()/polygonOffset() 精确控制 GPU 状态
- 性能优化：优先使用预置材质、ORDER_INDEPENDENT 透明度、合理的 mipmap/blur 设置，并利用 compare 排序减少状态切换

示例路径参考（不包含具体代码内容）：
- 基础材质构建与继承：[SimpleMaterial.java:166-207](file://common/src/lib/java/dev/engine_room/flywheel/lib/material/SimpleMaterial.java#L166-L207)、[SimpleMaterial.java:377-382](file://common/src/lib/java/dev/engine_room/flywheel/lib/material/SimpleMaterial.java#L377-L382)
- 预置材质示例：[Materials.java:11-66](file://common/src/lib/java/dev/engine_room/flywheel/lib/material/Materials.java#L11-L66)
- 着色器与纹理配置：[Material.java:8-16](file://common/src/api/java/dev/engine_room/flywheel/api/material/Material.java#L8-L16)
- 透明度与深度测试：[Transparency.java:1-82](file://common/src/api/java/dev/engine_room/flywheel/api/material/Transparency.java#L1-L82)、[DepthTest.java:1-14](file://common/src/api/java/dev/engine_room/flywheel/api/material/DepthTest.java#L1-L14)
- 写掩码控制：[WriteMask.java:1-26](file://common/src/api/java/dev/engine_room/flywheel/api/material/WriteMask.java#L1-L26)
- 方向光照模式：[CardinalLightingMode.java:1-25](file://common/src/api/java/dev/engine_room/flywheel/api/material/CardinalLightingMode.java#L1-L25)
- 属性打包与状态设置：[MaterialEncoder.java:59-85](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/MaterialEncoder.java#L59-L85)、[MaterialRenderState.java:27-149](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/MaterialRenderState.java#L27-L149)

[本节为示例指引，无需额外文件引用]