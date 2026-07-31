# CutoutShader 接口

<cite>
**本文引用的文件**   
- [CutoutShader.java](file://common/src/api/java/dev/engine_room/flywheel/api/material/CutoutShader.java)
- [Material.java](file://common/src/api/java/dev/engine_room/flywheel/api/material/Material.java)
- [Transparency.java](file://common/src/api/java/dev/engine_room/flywheel/api/material/Transparency.java)
- [DepthTest.java](file://common/src/api/java/dev/engine_room/flywheel/api/material/DepthTest.java)
- [WriteMask.java](file://common/src/api/java/dev/engine_room/flywheel/api/material/WriteMask.java)
- [MaterialShaders.java](file://common/src/api/java/dev/engine_room/flywheel/api/material/MaterialShaders.java)
- [CutoutShaders.java](file://common/src/lib/java/dev/engine_room/flywheel/lib/material/CutoutShaders.java)
- [SimpleCutoutShader.java](file://common/src/lib/java/dev/engine_room/flywheel/lib/material/SimpleCutoutShader.java)
- [off.glsl](file://common/src/lib/resources/assets/flywheel/flywheel/cutout/off.glsl)
- [epsilon.glsl](file://common/src/lib/resources/assets/flywheel/flywheel/cutout/epsilon.glsl)
- [one_tenth.glsl](file://common/src/lib/resources/assets/flywheel/flywheel/cutout/one_tenth.glsl)
- [half.glsl](file://common/src/lib/resources/assets/flywheel/flywheel/cutout/half.glsl)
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
10. [附录：透明材质实现示例](#附录透明材质实现示例)

## 简介
本文件围绕 Flywheel API 中的 CutoutShader 接口，系统阐述其在透明度处理与裁剪测试（alpha cutout）中的作用机制。内容涵盖：
- 裁剪测试的工作原理与在片段着色器中的丢弃逻辑
- 与 Material、Transparency、DepthTest、WriteMask 的协作方式
- 如何配置以实现不同透明度的材质效果（如树叶、栅栏等需要裁剪测试的对象）
- 性能优化技巧与常见问题排查

## 项目结构
与 CutoutShader 相关的代码与资源分布如下：
- API 层定义裁剪着色器接口及材料相关枚举
- 库层提供默认裁剪着色器实现与预设
- 资源层包含实际的 GLSL 片段着色器脚本，用于 alpha 阈值判断与丢弃

```mermaid
graph TB
A["API: CutoutShader 接口"] --> B["库: SimpleCutoutShader 记录类"]
B --> C["库: CutoutShaders 预设集合"]
C --> D["资源: off.glsl"]
C --> E["资源: epsilon.glsl"]
C --> F["资源: one_tenth.glsl"]
C --> G["资源: half.glsl"]
A --> H["API: Material 接口<br/>包含 cutout() 方法"]
H --> I["API: Transparency 枚举"]
H --> J["API: DepthTest 枚举"]
H --> K["API: WriteMask 枚举"]
H --> L["API: MaterialShaders 接口"]
```

**图表来源** 
- [CutoutShader.java:1-14](file://common/src/api/java/dev/engine_room/flywheel/api/material/CutoutShader.java#L1-L14)
- [SimpleCutoutShader.java:1-8](file://common/src/lib/java/dev/engine_room/flywheel/lib/material/SimpleCutoutShader.java#L1-L8)
- [CutoutShaders.java:1-26](file://common/src/lib/java/dev/engine_room/flywheel/lib/material/CutoutShaders.java#L1-L26)
- [Material.java:1-103](file://common/src/api/java/dev/engine_room/flywheel/api/material/Material.java#L1-L103)
- [Transparency.java:1-82](file://common/src/api/java/dev/engine_room/flywheel/api/material/Transparency.java#L1-L82)
- [DepthTest.java:1-14](file://common/src/api/java/dev/engine_room/flywheel/api/material/DepthTest.java#L1-L14)
- [WriteMask.java:1-26](file://common/src/api/java/dev/engine_room/flywheel/api/material/WriteMask.java#L1-L26)
- [MaterialShaders.java:1-19](file://common/src/api/java/dev/engine_room/flywheel/api/material/MaterialShaders.java#L1-L19)

**章节来源**
- [CutoutShader.java:1-14](file://common/src/api/java/dev/engine_room/flywheel/api/material/CutoutShader.java#L1-L14)
- [Material.java:1-103](file://common/src/api/java/dev/engine_room/flywheel/api/material/Material.java#L1-L103)
- [Transparency.java:1-82](file://common/src/api/java/dev/engine_room/flywheel/api/material/Transparency.java#L1-L82)
- [DepthTest.java:1-14](file://common/src/api/java/dev/engine_room/flywheel/api/material/DepthTest.java#L1-L14)
- [WriteMask.java:1-26](file://common/src/api/java/dev/engine_room/flywheel/api/material/WriteMask.java#L1-L26)
- [MaterialShaders.java:1-19](file://common/src/api/java/dev/engine_room/flywheel/api/material/MaterialShaders.java#L1-L19)
- [CutoutShaders.java:1-26](file://common/src/lib/java/dev/engine_room/flywheel/lib/material/CutoutShaders.java#L1-L26)
- [SimpleCutoutShader.java:1-8](file://common/src/lib/java/dev/engine_room/flywheel/lib/material/SimpleCutoutShader.java#L1-L8)

## 核心组件
- CutoutShader 接口：定义裁剪着色器的资源定位入口，返回一个 ResourceLocation，路径前会自动添加 flywheel/ 前缀。该接口用于在片段着色器阶段根据 alpha 值决定是否丢弃片段，从而实现“裁剪测试”的效果。
- SimpleCutoutShader：对 CutoutShader 的简单实现，以记录类型承载 ResourceLocation。
- CutoutShaders：提供一组常用裁剪策略的预设，包括关闭裁剪、基于极小阈值丢弃、按固定阈值（如 0.1、0.5）丢弃等。
- Material：材料接口，暴露 cutout() 方法以关联裁剪着色器；同时通过 transparency()、depthTest()、writeMask() 控制混合模式、深度测试与写入掩码，配合裁剪测试实现完整的透明渲染管线。
- Transparency：定义多种混合模式（不透明、加法、闪电、闪烁、碎裂、半透明、顺序无关），影响最终颜色与 alpha 的合成方式。
- DepthTest：定义深度测试条件（如 OFF、LESS、EQUAL 等），控制片段是否通过深度测试。
- WriteMask：控制颜色缓冲与深度缓冲的写入权限（COLOR_DEPTH、COLOR、DEPTH）。
- MaterialShaders：顶点与片段着色器源的资源定位接口，通常与裁剪着色器配合使用。

**章节来源**
- [CutoutShader.java:1-14](file://common/src/api/java/dev/engine_room/flywheel/api/material/CutoutShader.java#L1-L14)
- [SimpleCutoutShader.java:1-8](file://common/src/lib/java/dev/engine_room/flywheel/lib/material/SimpleCutoutShader.java#L1-L8)
- [CutoutShaders.java:1-26](file://common/src/lib/java/dev/engine_room/flywheel/lib/material/CutoutShaders.java#L1-L26)
- [Material.java:1-103](file://common/src/api/java/dev/engine_room/flywheel/api/material/Material.java#L1-L103)
- [Transparency.java:1-82](file://common/src/api/java/dev/engine_room/flywheel/api/material/Transparency.java#L1-L82)
- [DepthTest.java:1-14](file://common/src/api/java/dev/engine_room/flywheel/api/material/DepthTest.java#L1-L14)
- [WriteMask.java:1-26](file://common/src/api/java/dev/engine_room/flywheel/api/material/WriteMask.java#L1-L26)
- [MaterialShaders.java:1-19](file://common/src/api/java/dev/engine_room/flywheel/api/material/MaterialShaders.java#L1-L19)

## 架构总览
CutoutShader 在渲染流程中扮演“片段级裁剪决策”的角色。其工作流如下：
- 材料（Material）通过 cutout() 指定裁剪着色器资源位置
- 构建管线时，引擎加载对应的 GLSL 片段着色器（位于 flywheel/cutout/*.glsl）
- 片段着色器依据 alpha 值执行丢弃逻辑（discard），未通过的片段不会写入颜色或深度缓冲
- 结合 Transparency 的混合模式与 DepthTest/WriteMask 的控制，实现不同透明效果的渲染

```mermaid
sequenceDiagram
participant App as "应用"
participant Mat as "Material"
participant CS as "CutoutShader"
participant Res as "GLSL 资源"
participant GPU as "GPU 片段着色器"
App->>Mat : 创建/配置材料
Mat-->>App : 返回 cutout() 资源位置
App->>CS : 获取裁剪着色器
CS-->>Res : 解析 flywheel/cutout/*.glsl
App->>GPU : 绑定着色器并绘制
GPU->>GPU : 计算片段 alpha
GPU->>GPU : 执行裁剪丢弃逻辑
GPU-->>App : 输出颜色/深度受 WriteMask 控制
```

**图表来源** 
- [Material.java:1-103](file://common/src/api/java/dev/engine_room/flywheel/api/material/Material.java#L1-L103)
- [CutoutShader.java:1-14](file://common/src/api/java/dev/engine_room/flywheel/api/material/CutoutShader.java#L1-L14)
- [CutoutShaders.java:1-26](file://common/src/lib/java/dev/engine_room/flywheel/lib/material/CutoutShaders.java#L1-L26)
- [off.glsl](file://common/src/lib/resources/assets/flywheel/flywheel/cutout/off.glsl)
- [epsilon.glsl](file://common/src/lib/resources/assets/flywheel/flywheel/cutout/epsilon.glsl)
- [one_tenth.glsl](file://common/src/lib/resources/assets/flywheel/flywheel/cutout/one_tenth.glsl)
- [half.glsl](file://common/src/lib/resources/assets/flywheel/flywheel/cutout/half.glsl)

## 详细组件分析

### CutoutShader 接口与实现
- 接口职责：返回裁剪着色器的资源定位，路径自动添加 flywheel/ 前缀，便于统一资源管理。
- 实现方式：SimpleCutoutShader 以记录类型承载 ResourceLocation，简洁且不可变。
- 预设策略：CutoutShaders 提供 OFF、EPSILON、ONE_TENTH、HALF 四种常见裁剪策略，分别对应不同的 alpha 阈值与丢弃行为。

```mermaid
classDiagram
class CutoutShader {
+source() ResourceLocation
}
class SimpleCutoutShader {
+source() ResourceLocation
}
class CutoutShaders {
+OFF : CutoutShader
+EPSILON : CutoutShader
+ONE_TENTH : CutoutShader
+HALF : CutoutShader
}
CutoutShader <|.. SimpleCutoutShader
CutoutShaders --> CutoutShader : "提供预设"
```

**图表来源** 
- [CutoutShader.java:1-14](file://common/src/api/java/dev/engine_room/flywheel/api/material/CutoutShader.java#L1-L14)
- [SimpleCutoutShader.java:1-8](file://common/src/lib/java/dev/engine_room/flywheel/lib/material/SimpleCutoutShader.java#L1-L8)
- [CutoutShaders.java:1-26](file://common/src/lib/java/dev/engine_room/flywheel/lib/material/CutoutShaders.java#L1-L26)

**章节来源**
- [CutoutShader.java:1-14](file://common/src/api/java/dev/engine_room/flywheel/api/material/CutoutShader.java#L1-L14)
- [SimpleCutoutShader.java:1-8](file://common/src/lib/java/dev/engine_room/flywheel/lib/material/SimpleCutoutShader.java#L1-L8)
- [CutoutShaders.java:1-26](file://common/src/lib/java/dev/engine_room/flywheel/lib/material/CutoutShaders.java#L1-L26)

### 裁剪测试工作原理
- 片段着色器读取片段的 alpha 值，并与阈值比较。若低于阈值则调用 discard 丢弃片段，避免写入颜色与深度缓冲。
- 不同预设对应不同阈值：
  - OFF：不进行裁剪，所有片段正常输出
  - EPSILON：仅丢弃接近零的 alpha（适合纹理边缘轻微透明）
  - ONE_TENTH：alpha < 0.1 丢弃（适合稀疏纹理）
  - HALF：alpha < 0.5 丢弃（适合强裁剪需求）
- 资源文件位于 flywheel/cutout/*.glsl，由引擎在构建管线时加载。

```mermaid
flowchart TD
Start(["片段着色器入口"]) --> ReadAlpha["读取片段 alpha"]
ReadAlpha --> Compare{"alpha < 阈值?"}
Compare --> |是| Discard["调用 discard 丢弃片段"]
Compare --> |否| Pass["通过裁剪测试"]
Discard --> End(["结束"])
Pass --> Blend["进入混合阶段受 Transparency 控制"]
Blend --> WriteMask{"WriteMask 允许写入?"}
WriteMask --> |颜色| ColorWrite["写入颜色缓冲"]
WriteMask --> |深度| DepthWrite["写入深度缓冲"]
ColorWrite --> End
DepthWrite --> End
```

**图表来源** 
- [off.glsl](file://common/src/lib/resources/assets/flywheel/flywheel/cutout/off.glsl)
- [epsilon.glsl](file://common/src/lib/resources/assets/flywheel/flywheel/cutout/epsilon.glsl)
- [one_tenth.glsl](file://common/src/lib/resources/assets/flywheel/flywheel/cutout/one_tenth.glsl)
- [half.glsl](file://common/src/lib/resources/assets/flywheel/flywheel/cutout/half.glsl)
- [Transparency.java:1-82](file://common/src/api/java/dev/engine_room/flywheel/api/material/Transparency.java#L1-L82)
- [WriteMask.java:1-26](file://common/src/api/java/dev/engine_room/flywheel/api/material/WriteMask.java#L1-L26)

**章节来源**
- [CutoutShaders.java:1-26](file://common/src/lib/java/dev/engine_room/flywheel/lib/material/CutoutShaders.java#L1-L26)
- [Transparency.java:1-82](file://common/src/api/java/dev/engine_room/flywheel/api/material/Transparency.java#L1-L82)
- [WriteMask.java:1-26](file://common/src/api/java/dev/engine_room/flywheel/api/material/WriteMask.java#L1-L26)

### 与 Material 的协作
- Material.cutout() 返回 CutoutShader，决定裁剪策略
- Material.transparency() 决定混合模式（如 OPAQUE、TRANSLUCENT、ORDER_INDEPENDENT 等）
- Material.depthTest() 控制深度测试条件（如 LESS、ALWAYS、OFF 等）
- Material.writeMask() 控制颜色与深度缓冲的写入权限
- 这些设置共同决定最终的透明渲染效果

```mermaid
classDiagram
class Material {
+shaders() MaterialShaders
+fog() FogShader
+cutout() CutoutShader
+light() LightShader
+texture() ResourceLocation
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
}
class CutoutShader {
+source() ResourceLocation
}
class Transparency {
<<enum>>
}
class DepthTest {
<<enum>>
}
class WriteMask {
<<enum>>
}
Material --> CutoutShader : "cutout()"
Material --> Transparency : "transparency()"
Material --> DepthTest : "depthTest()"
Material --> WriteMask : "writeMask()"
```

**图表来源** 
- [Material.java:1-103](file://common/src/api/java/dev/engine_room/flywheel/api/material/Material.java#L1-L103)
- [CutoutShader.java:1-14](file://common/src/api/java/dev/engine_room/flywheel/api/material/CutoutShader.java#L1-L14)
- [Transparency.java:1-82](file://common/src/api/java/dev/engine_room/flywheel/api/material/Transparency.java#L1-L82)
- [DepthTest.java:1-14](file://common/src/api/java/dev/engine_room/flywheel/api/material/DepthTest.java#L1-L14)
- [WriteMask.java:1-26](file://common/src/api/java/dev/engine_room/flywheel/api/material/WriteMask.java#L1-L26)

**章节来源**
- [Material.java:1-103](file://common/src/api/java/dev/engine_room/flywheel/api/material/Material.java#L1-L103)

## 依赖关系分析
- CutoutShader 作为轻量接口，依赖 ResourceLocation 指向 GLSL 资源
- SimpleCutoutShader 是对 CutoutShader 的直接实现，无额外依赖
- CutoutShaders 聚合多个预设 CutoutShader，依赖资源文件
- Material 组合 CutoutShader、Transparency、DepthTest、WriteMask，形成完整的渲染状态描述

```mermaid
graph LR
CutoutShader["CutoutShader 接口"] --> SimpleCutoutShader["SimpleCutoutShader 实现"]
CutoutShaders["CutoutShaders 预设"] --> CutoutShader
Material["Material 接口"] --> CutoutShader
Material --> Transparency
Material --> DepthTest
Material --> WriteMask
CutoutShaders --> GLSL["GLSL 资源 (*.glsl)"]
```

**图表来源** 
- [CutoutShader.java:1-14](file://common/src/api/java/dev/engine_room/flywheel/api/material/CutoutShader.java#L1-L14)
- [SimpleCutoutShader.java:1-8](file://common/src/lib/java/dev/engine_room/flywheel/lib/material/SimpleCutoutShader.java#L1-L8)
- [CutoutShaders.java:1-26](file://common/src/lib/java/dev/engine_room/flywheel/lib/material/CutoutShaders.java#L1-L26)
- [Material.java:1-103](file://common/src/api/java/dev/engine_room/flywheel/api/material/Material.java#L1-L103)
- [Transparency.java:1-82](file://common/src/api/java/dev/engine_room/flywheel/api/material/Transparency.java#L1-L82)
- [DepthTest.java:1-14](file://common/src/api/java/dev/engine_room/flywheel/api/material/DepthTest.java#L1-L14)
- [WriteMask.java:1-26](file://common/src/api/java/dev/engine_room/flywheel/api/material/WriteMask.java#L1-L26)

**章节来源**
- [CutoutShader.java:1-14](file://common/src/api/java/dev/engine_room/flywheel/api/material/CutoutShader.java#L1-L14)
- [SimpleCutoutShader.java:1-8](file://common/src/lib/java/dev/engine_room/flywheel/lib/material/SimpleCutoutShader.java#L1-L8)
- [CutoutShaders.java:1-26](file://common/src/lib/java/dev/engine_room/flywheel/lib/material/CutoutShaders.java#L1-L26)
- [Material.java:1-103](file://common/src/api/java/dev/engine_room/flywheel/api/material/Material.java#L1-L103)

## 性能考虑
- 选择合适的裁剪阈值：过低的阈值可能导致过多片段被丢弃，增加填充压力；过高的阈值可能丢失细节。建议根据纹理特性选择 EPSILON、ONE_TENTH 或 HALF。
- 避免不必要的混合：对于不需要透明的对象，使用 OPAQUE 混合模式可减少混合开销。
- 合理设置深度测试与写入掩码：仅在必要时写入深度缓冲，减少写放大。
- 使用顺序无关透明（ORDER_INDEPENDENT）：当后端支持时，可近似 TRANSLUCENT 效果，减少排序开销。
- 批量绘制与实例化：将相同裁剪策略的材质合并绘制，减少状态切换。

[本节为通用指导，无需特定文件引用]

## 故障排查指南
- 裁剪无效：检查 CutoutShader 是否正确关联到 Material.cutout()，确认资源路径正确且已加载。
- 透明效果异常：核对 Transparency 混合模式是否与预期一致，确保 WriteMask 允许写入颜色缓冲。
- 深度问题：调整 DepthTest 条件，确保片段能通过深度测试；必要时禁用深度写入以避免伪影。
- 性能下降：降低裁剪复杂度，减少不必要的混合与深度写入，考虑使用 ORDER_INDEPENDENT。

**章节来源**
- [Material.java:1-103](file://common/src/api/java/dev/engine_room/flywheel/api/material/Material.java#L1-L103)
- [Transparency.java:1-82](file://common/src/api/java/dev/engine_room/flywheel/api/material/Transparency.java#L1-L82)
- [DepthTest.java:1-14](file://common/src/api/java/dev/engine_room/flywheel/api/material/DepthTest.java#L1-L14)
- [WriteMask.java:1-26](file://common/src/api/java/dev/engine_room/flywheel/api/material/WriteMask.java#L1-L26)

## 结论
CutoutShader 提供了灵活而高效的片段级裁剪能力，通过与 Material 的混合模式、深度测试与写入掩码协同，可实现从简单裁剪到复杂透明效果的广泛渲染需求。合理使用预设裁剪策略与性能优化技巧，可在保证视觉效果的同时提升渲染效率。

[本节为总结性内容，无需特定文件引用]

## 附录：透明材质实现示例
以下为不同透明材质的实现思路与配置要点（不直接展示代码内容，仅提供路径参考）：
- 树叶材质：建议使用 ONE_TENTH 或 HALF 裁剪策略，搭配 TRANSLUCENT 混合模式，以获得自然的半透明效果
- 栅栏材质：可使用 EPSILON 裁剪策略，结合 OPAQUE 混合模式，避免不必要的混合开销
- 装饰物材质：根据纹理透明度选择合适阈值，必要时启用 ORDER_INDEPENDENT 以获得更好的视觉一致性

参考路径：
- [CutoutShaders.java:1-26](file://common/src/lib/java/dev/engine_room/flywheel/lib/material/CutoutShaders.java#L1-L26)
- [Material.java:1-103](file://common/src/api/java/dev/engine_room/flywheel/api/material/Material.java#L1-L103)
- [Transparency.java:1-82](file://common/src/api/java/dev/engine_room/flywheel/api/material/Transparency.java#L1-L82)

**章节来源**
- [CutoutShaders.java:1-26](file://common/src/lib/java/dev/engine_room/flywheel/lib/material/CutoutShaders.java#L1-L26)
- [Material.java:1-103](file://common/src/api/java/dev/engine_room/flywheel/api/material/Material.java#L1-L103)
- [Transparency.java:1-82](file://common/src/api/java/dev/engine_room/flywheel/api/material/Transparency.java#L1-L82)