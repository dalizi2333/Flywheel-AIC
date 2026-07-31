# 材质系统 API

<cite>
**本文引用的文件**   
- [Material.java](file://common/src/api/java/dev/engine_room/flywheel/api/material/Material.java)
- [MaterialShaders.java](file://common/src/api/java/dev/engine_room/flywheel/api/material/MaterialShaders.java)
- [LightShader.java](file://common/src/api/java/dev/engine_room/flywheel/api/material/LightShader.java)
- [CutoutShader.java](file://common/src/api/java/dev/engine_room/flywheel/api/material/CutoutShader.java)
- [FogShader.java](file://common/src/api/java/dev/engine_room/flywheel/api/material/FogShader.java)
- [DepthTest.java](file://common/src/api/java/dev/engine_room/flywheel/api/material/DepthTest.java)
- [Transparency.java](file://common/src/api/java/dev/engine_room/flywheel/api/material/Transparency.java)
- [WriteMask.java](file://common/src/api/java/dev/engine_room/flywheel/api/material/WriteMask.java)
- [CardinalLightingMode.java](file://common/src/api/java/dev/engine_room/flywheel/api/material/CardinalLightingMode.java)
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
10. [附录：自定义材质创建与配置示例](#附录自定义材质创建与配置示例)

## 简介
本参考文档聚焦 Flywheel 材质系统 API，系统性说明 Material 接口的材质定义与配置选项，阐述 MaterialShaders 的着色器组合机制以及 LightShader、CutoutShader、FogShader 等接口职责。同时覆盖透明度、深度测试、写入掩码等渲染属性的含义与使用建议，并提供完整的代码示例路径，帮助开发者快速创建和配置自定义材质。

## 项目结构
材质系统 API 位于 common/src/api/java/dev/engine_room/flywheel/api/material 包下，采用“接口 + 枚举”的清晰分层：
- 材质主体：Material 接口聚合所有材质属性与着色器引用
- 着色器组合：MaterialShaders 提供顶点/片段着色器资源定位
- 功能着色器：LightShader、CutoutShader、FogShader 分别控制光照、裁剪与雾效
- 渲染状态：DepthTest、Transparency、WriteMask、CardinalLightingMode 等枚举描述渲染行为

```mermaid
graph TB
subgraph "材质API"
M["Material"]
MS["MaterialShaders"]
LS["LightShader"]
CS["CutoutShader"]
FS["FogShader"]
DT["DepthTest"]
TR["Transparency"]
WM["WriteMask"]
CLM["CardinalLightingMode"]
end
M --> MS
M --> LS
M --> CS
M --> FS
M --> DT
M --> TR
M --> WM
M --> CLM
```

**图表来源** 
- [Material.java:1-103](file://common/src/api/java/dev/engine_room/flywheel/api/material/Material.java#L1-L103)
- [MaterialShaders.java:1-19](file://common/src/api/java/dev/engine_room/flywheel/api/material/MaterialShaders.java#L1-L19)
- [LightShader.java:1-14](file://common/src/api/java/dev/engine_room/flywheel/api/material/LightShader.java#L1-L14)
- [CutoutShader.java:1-14](file://common/src/api/java/dev/engine_room/flywheel/api/material/CutoutShader.java#L1-L14)
- [FogShader.java:1-14](file://common/src/api/java/dev/engine_room/flywheel/api/material/FogShader.java#L1-L14)
- [DepthTest.java:1-14](file://common/src/api/java/dev/engine_room/flywheel/api/material/DepthTest.java#L1-L14)
- [Transparency.java:1-82](file://common/src/api/java/dev/engine_room/flywheel/api/material/Transparency.java#L1-L82)
- [WriteMask.java:1-26](file://common/src/api/java/dev/engine_room/flywheel/api/material/WriteMask.java#L1-L26)
- [CardinalLightingMode.java:1-25](file://common/src/api/java/dev/engine_room/flywheel/api/material/CardinalLightingMode.java#L1-L25)

**章节来源**
- [Material.java:1-103](file://common/src/api/java/dev/engine_room/flywheel/api/material/Material.java#L1-L103)
- [MaterialShaders.java:1-19](file://common/src/api/java/dev/engine_room/flywheel/api/material/MaterialShaders.java#L1-L19)
- [LightShader.java:1-14](file://common/src/api/java/dev/engine_room/flywheel/api/material/LightShader.java#L1-L14)
- [CutoutShader.java:1-14](file://common/src/api/java/dev/engine_room/flywheel/api/material/CutoutShader.java#L1-L14)
- [FogShader.java:1-14](file://common/src/api/java/dev/engine_room/flywheel/api/material/FogShader.java#L1-L14)
- [DepthTest.java:1-14](file://common/src/api/java/dev/engine_room/flywheel/api/material/DepthTest.java#L1-L14)
- [Transparency.java:1-82](file://common/src/api/java/dev/engine_room/flywheel/api/material/Transparency.java#L1-L82)
- [WriteMask.java:1-26](file://common/src/api/java/dev/engine_room/flywheel/api/material/WriteMask.java#L1-L26)
- [CardinalLightingMode.java:1-25](file://common/src/api/java/dev/engine_room/flywheel/api/material/CardinalLightingMode.java#L1-L25)

## 核心组件
- Material：材质定义的核心接口，聚合纹理、着色器、混合与深度、裁剪、光照等全部渲染相关配置，并提供字段级相等性比较。
- MaterialShaders：顶点与片段着色器的资源定位对，用于将 GLSL 源码绑定到材质。
- LightShader：控制 GPU 光照效果的着色器资源。
- CutoutShader：决定片段丢弃逻辑（如透明贴图 alpha 阈值裁剪）的着色器资源。
- FogShader：控制雾效计算的着色器资源。
- DepthTest：深度测试模式枚举，控制片段是否通过深度测试。
- Transparency：透明度混合模式枚举，支持不透明、加法、闪电、闪烁、碎裂、半透明及顺序无关半透明等。
- WriteMask：颜色与深度缓冲写入掩码，控制片段输出目标。
- CardinalLightingMode：基础光照方向模式，匹配区块或实体外观。

**章节来源**
- [Material.java:1-103](file://common/src/api/java/dev/engine_room/flywheel/api/material/Material.java#L1-L103)
- [MaterialShaders.java:1-19](file://common/src/api/java/dev/engine_room/flywheel/api/material/MaterialShaders.java#L1-L19)
- [LightShader.java:1-14](file://common/src/api/java/dev/engine_room/flywheel/api/material/LightShader.java#L1-L14)
- [CutoutShader.java:1-14](file://common/src/api/java/dev/engine_room/flywheel/api/material/CutoutShader.java#L1-L14)
- [FogShader.java:1-14](file://common/src/api/java/dev/engine_room/flywheel/api/material/FogShader.java#L1-L14)
- [DepthTest.java:1-14](file://common/src/api/java/dev/engine_room/flywheel/api/material/DepthTest.java#L1-L14)
- [Transparency.java:1-82](file://common/src/api/java/dev/engine_room/flywheel/api/material/Transparency.java#L1-L82)
- [WriteMask.java:1-26](file://common/src/api/java/dev/engine_room/flywheel/api/material/WriteMask.java#L1-L26)
- [CardinalLightingMode.java:1-25](file://common/src/api/java/dev/engine_room/flywheel/api/material/CardinalLightingMode.java#L1-L25)

## 架构总览
Material 作为材质配置的聚合点，通过 MaterialShaders 注入顶点/片段着色器，并通过 LightShader、CutoutShader、FogShader 注入功能着色器；同时以枚举类型精确控制深度测试、透明度混合、写入掩码与基础光照模式。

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
+equals(other) boolean
}
class MaterialShaders {
+vertexSource() ResourceLocation
+fragmentSource() ResourceLocation
}
class LightShader {
+source() ResourceLocation
}
class CutoutShader {
+source() ResourceLocation
}
class FogShader {
+source() ResourceLocation
}
class DepthTest
class Transparency
class WriteMask
class CardinalLightingMode
Material --> MaterialShaders : "包含"
Material --> LightShader : "包含"
Material --> CutoutShader : "包含"
Material --> FogShader : "包含"
Material --> DepthTest : "使用"
Material --> Transparency : "使用"
Material --> WriteMask : "使用"
Material --> CardinalLightingMode : "使用"
```

**图表来源** 
- [Material.java:1-103](file://common/src/api/java/dev/engine_room/flywheel/api/material/Material.java#L1-L103)
- [MaterialShaders.java:1-19](file://common/src/api/java/dev/engine_room/flywheel/api/material/MaterialShaders.java#L1-L19)
- [LightShader.java:1-14](file://common/src/api/java/dev/engine_room/flywheel/api/material/LightShader.java#L1-L14)
- [CutoutShader.java:1-14](file://common/src/api/java/dev/engine_room/flywheel/api/material/CutoutShader.java#L1-L14)
- [FogShader.java:1-14](file://common/src/api/java/dev/engine_room/flywheel/api/material/FogShader.java#L1-L14)
- [DepthTest.java:1-14](file://common/src/api/java/dev/engine_room/flywheel/api/material/DepthTest.java#L1-L14)
- [Transparency.java:1-82](file://common/src/api/java/dev/engine_room/flywheel/api/material/Transparency.java#L1-L82)
- [WriteMask.java:1-26](file://common/src/api/java/dev/engine_room/flywheel/api/material/WriteMask.java#L1-L26)
- [CardinalLightingMode.java:1-25](file://common/src/api/java/dev/engine_room/flywheel/api/material/CardinalLightingMode.java#L1-L25)

## 详细组件分析

### Material 接口详解
- 着色器与纹理
  - shaders(): 返回 MaterialShaders，指定顶点与片段着色器资源位置
  - texture(): 返回材质主纹理的资源位置
- 采样与过滤
  - blur(): 是否启用线性滤波（模糊效果）
  - mipmap(): 是否启用多级渐远纹理
- 几何与裁剪
  - backfaceCulling(): 是否启用背面剔除
  - polygonOffset(): 是否启用多边形偏移（避免 z-fighting）
- 深度与写入
  - depthTest(): 深度测试模式（OFF/NEVER/LESS/EQUAL/LEQUAL/GREATER/NOTEQUAL/GEQUAL/ALWAYS）
  - writeMask(): 写入掩码（COLOR_DEPTH/COLOR/DEPTH）
- 透明度与混合
  - transparency(): 透明度模式（OPAQUE/ADDITIVE/LIGHTNING/GLINT/CRUMBLING/TRANSLUCENT/ORDER_INDEPENDENT）
- 光照与 AO
  - useLight(): 是否启用块/天空光照
  - cardinalLightingMode(): 基础光照模式（OFF/CHUNK/ENTITY）
  - ambientOcclusion(): 是否接收邻近区块几何的环境光遮蔽（默认 true）
- 其他
  - useOverlay(): 是否使用叠加层
  - equals(other): 字段级相等性比较，用于材质去重与缓存键生成

**章节来源**
- [Material.java:1-103](file://common/src/api/java/dev/engine_room/flywheel/api/material/Material.java#L1-L103)

### MaterialShaders：着色器组合机制
- vertexSource()/fragmentSource(): 返回顶点/片段着色器的资源位置，路径前会自动添加 flywheel/ 前缀
- 作用：将 GLSL 源码与材质绑定，形成可编译链接的程序管线

**章节来源**
- [MaterialShaders.java:1-19](file://common/src/api/java/dev/engine_room/flywheel/api/material/MaterialShaders.java#L1-L19)

### LightShader：GPU 光照着色器
- source(): 返回控制 GPU 光照的着色器资源位置（自动添加 flywheel/ 前缀）
- 用途：为材质提供可编程的光照计算能力

**章节来源**
- [LightShader.java:1-14](file://common/src/api/java/dev/engine_room/flywheel/api/material/LightShader.java#L1-L14)

### CutoutShader：片段裁剪着色器
- source(): 返回决定片段丢弃逻辑的着色器资源位置（自动添加 flywheel/ 前缀）
- 用途：实现基于 alpha 阈值的裁剪（如树叶、栅栏等）

**章节来源**
- [CutoutShader.java:1-14](file://common/src/api/java/dev/engine_room/flywheel/api/material/CutoutShader.java#L1-L14)

### FogShader：雾效着色器
- source(): 返回控制雾效计算的着色器资源位置（自动添加 flywheel/ 前缀）
- 用途：为材质添加距离雾、指数雾等效果

**章节来源**
- [FogShader.java:1-14](file://common/src/api/java/dev/engine_room/flywheel/api/material/FogShader.java#L1-L14)

### 渲染属性枚举详解
- DepthTest：深度测试模式，控制片段是否通过深度比较
- Transparency：透明度混合模式，涵盖不透明、加法、闪电、闪烁、碎裂、半透明与顺序无关半透明
- WriteMask：颜色与深度缓冲写入掩码，控制片段输出目标
- CardinalLightingMode：基础光照方向模式，匹配区块或实体外观

**章节来源**
- [DepthTest.java:1-14](file://common/src/api/java/dev/engine_room/flywheel/api/material/DepthTest.java#L1-L14)
- [Transparency.java:1-82](file://common/src/api/java/dev/engine_room/flywheel/api/material/Transparency.java#L1-L82)
- [WriteMask.java:1-26](file://common/src/api/java/dev/engine_room/flywheel/api/material/WriteMask.java#L1-L26)
- [CardinalLightingMode.java:1-25](file://common/src/api/java/dev/engine_room/flywheel/api/material/CardinalLightingMode.java#L1-L25)

## 依赖关系分析
- Material 强依赖 MaterialShaders、LightShader、CutoutShader、FogShader 等资源定位接口
- Material 通过枚举类型（DepthTest、Transparency、WriteMask、CardinalLightingMode）表达渲染状态
- 资源位置统一由 ResourceLocation 表示，且着色器资源路径自动添加 flywheel/ 前缀

```mermaid
graph LR
Material --> MaterialShaders
Material --> LightShader
Material --> CutoutShader
Material --> FogShader
Material --> DepthTest
Material --> Transparency
Material --> WriteMask
Material --> CardinalLightingMode
```

**图表来源** 
- [Material.java:1-103](file://common/src/api/java/dev/engine_room/flywheel/api/material/Material.java#L1-L103)
- [MaterialShaders.java:1-19](file://common/src/api/java/dev/engine_room/flywheel/api/material/MaterialShaders.java#L1-L19)
- [LightShader.java:1-14](file://common/src/api/java/dev/engine_room/flywheel/api/material/LightShader.java#L1-L14)
- [CutoutShader.java:1-14](file://common/src/api/java/dev/engine_room/flywheel/api/material/CutoutShader.java#L1-L14)
- [FogShader.java:1-14](file://common/src/api/java/dev/engine_room/flywheel/api/material/FogShader.java#L1-L14)
- [DepthTest.java:1-14](file://common/src/api/java/dev/engine_room/flywheel/api/material/DepthTest.java#L1-L14)
- [Transparency.java:1-82](file://common/src/api/java/dev/engine_room/flywheel/api/material/Transparency.java#L1-L82)
- [WriteMask.java:1-26](file://common/src/api/java/dev/engine_room/flywheel/api/material/WriteMask.java#L1-L26)
- [CardinalLightingMode.java:1-25](file://common/src/api/java/dev/engine_room/flywheel/api/material/CardinalLightingMode.java#L1-L25)

**章节来源**
- [Material.java:1-103](file://common/src/api/java/dev/engine_room/flywheel/api/material/Material.java#L1-L103)

## 性能考虑
- 透明度模式选择
  - OPAQUE/ADDITIVE/LIGHTNING/GLINT/CRUMBLING：通常顺序相关，适合简单场景
  - TRANSLUCENT：通用半透明，需按绘制顺序处理
  - ORDER_INDEPENDENT：若后端支持 OIT，可获得更准确的半透明效果，但开销更高
- 深度测试与写入掩码
  - 仅写颜色或深度可减少带宽占用
  - 合理设置深度测试可降低过度绘制
- 采样与过滤
  - blur/mipmap 开启会提升视觉质量但增加采样成本
- 背面剔除与多边形偏移
  - 合理启用可减少不必要的片元处理并缓解 z-fighting

[本节为通用指导，不直接分析具体文件]

## 故障排查指南
- 着色器资源路径错误
  - 确认 vertexSource/fragmentSource/source() 返回的资源位置正确，且符合 flywheel/ 前缀约定
- 透明度异常
  - 检查 transparency() 是否与材质预期一致（如需要裁剪应使用 CutoutShader 并配合合适的透明度模式）
- 深度冲突
  - 调整 depthTest() 与 writeMask()，必要时启用 polygonOffset()
- 光照不正确
  - 确认 useLight() 与 cardinalLightingMode() 设置与期望一致，并确保 LightShader 正确加载

[本节为通用指导，不直接分析具体文件]

## 结论
Flywheel 材质系统 API 通过 Material 接口集中管理材质配置，结合 MaterialShaders 与各功能着色器接口，提供了灵活而强大的渲染控制能力。借助 DepthTest、Transparency、WriteMask、CardinalLightingMode 等枚举，开发者可以精确控制材质的深度、透明度、写入与光照行为，从而在不同场景下取得最佳视觉效果与性能平衡。

[本节为总结性内容，不直接分析具体文件]

## 附录：自定义材质创建与配置示例
以下示例展示如何创建一个自定义材质，包括顶点/片段着色器、光照/裁剪/雾效着色器、纹理与渲染属性的完整配置流程。请根据实际项目替换资源位置与参数。

- 步骤概览
  1) 准备着色器资源
     - 顶点着色器：flywheel/your_material.vert
     - 片段着色器：flywheel/your_material.frag
     - 光照着色器：flywheel/your_light.glsl
     - 裁剪着色器：flywheel/your_cutout.glsl
     - 雾效着色器：flywheel/your_fog.glsl
  2) 实现 MaterialShaders
     - 返回顶点与片段着色器的 ResourceLocation
  3) 实现 LightShader/CutoutShader/FogShader
     - 返回对应着色器的 ResourceLocation
  4) 实现 Material
     - 返回上述着色器对象与纹理 ResourceLocation
     - 配置 blur()/mipmap()/backfaceCulling()/polygonOffset()
     - 设置 depthTest()/transparency()/writeMask()
     - 设置 useOverlay()/useLight()/cardinalLightingMode()/ambientOcclusion()
  5) 在渲染管线中使用该 Material

- 关键 API 参考路径
  - 材质接口与属性：[Material.java:1-103](file://common/src/api/java/dev/engine_room/flywheel/api/material/Material.java#L1-L103)
  - 着色器组合：[MaterialShaders.java:1-19](file://common/src/api/java/dev/engine_room/flywheel/api/material/MaterialShaders.java#L1-L19)
  - 光照着色器：[LightShader.java:1-14](file://common/src/api/java/dev/engine_room/flywheel/api/material/LightShader.java#L1-L14)
  - 裁剪着色器：[CutoutShader.java:1-14](file://common/src/api/java/dev/engine_room/flywheel/api/material/CutoutShader.java#L1-L14)
  - 雾效着色器：[FogShader.java:1-14](file://common/src/api/java/dev/engine_room/flywheel/api/material/FogShader.java#L1-L14)
  - 深度测试：[DepthTest.java:1-14](file://common/src/api/java/dev/engine_room/flywheel/api/material/DepthTest.java#L1-L14)
  - 透明度模式：[Transparency.java:1-82](file://common/src/api/java/dev/engine_room/flywheel/api/material/Transparency.java#L1-L82)
  - 写入掩码：[WriteMask.java:1-26](file://common/src/api/java/dev/engine_room/flywheel/api/material/WriteMask.java#L1-L26)
  - 基础光照模式：[CardinalLightingMode.java:1-25](file://common/src/api/java/dev/engine_room/flywheel/api/material/CardinalLightingMode.java#L1-L25)

- 示例流程图（概念性）
```mermaid
flowchart TD
Start(["开始"]) --> PrepareShaders["准备着色器资源<br/>顶点/片段/光照/裁剪/雾效"]
PrepareShaders --> BuildMS["构建 MaterialShaders<br/>返回顶点/片段资源位置"]
BuildMS --> BuildFS["构建功能着色器<br/>Light/Cutout/Fog"]
BuildFS --> BuildMat["构建 Material<br/>设置纹理与渲染属性"]
BuildMat --> UseInRender["在渲染管线中应用材质"]
UseInRender --> End(["结束"])
```

[本图为概念性流程图，不映射具体代码文件]

**章节来源**
- [Material.java:1-103](file://common/src/api/java/dev/engine_room/flywheel/api/material/Material.java#L1-L103)
- [MaterialShaders.java:1-19](file://common/src/api/java/dev/engine_room/flywheel/api/material/MaterialShaders.java#L1-L19)
- [LightShader.java:1-14](file://common/src/api/java/dev/engine_room/flywheel/api/material/LightShader.java#L1-L14)
- [CutoutShader.java:1-14](file://common/src/api/java/dev/engine_room/flywheel/api/material/CutoutShader.java#L1-L14)
- [FogShader.java:1-14](file://common/src/api/java/dev/engine_room/flywheel/api/material/FogShader.java#L1-L14)
- [DepthTest.java:1-14](file://common/src/api/java/dev/engine_room/flywheel/api/material/DepthTest.java#L1-L14)
- [Transparency.java:1-82](file://common/src/api/java/dev/engine_room/flywheel/api/material/Transparency.java#L1-L82)
- [WriteMask.java:1-26](file://common/src/api/java/dev/engine_room/flywheel/api/material/WriteMask.java#L1-L26)
- [CardinalLightingMode.java:1-25](file://common/src/api/java/dev/engine_room/flywheel/api/material/CardinalLightingMode.java#L1-L25)