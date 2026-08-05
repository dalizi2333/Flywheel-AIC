# GLSL API

<cite>
**本文档引用的文件**   
- [glsl-api.md](file://docs/flywheel/api/glsl-api.md)
- [concepts.md](file://docs/flywheel/api/concepts.md)
- [common.glsl](file://docs/flywheel/api/stage/common.glsl)
- [vertex.glsl](file://docs/flywheel/api/stage/vertex.glsl)
- [fragment.glsl](file://docs/flywheel/api/stage/fragment.glsl)
- [material.glsl](file://docs/flywheel/api/stage/material.glsl)
- [frame.glsl](file://docs/flywheel/api/uniforms/frame.glsl)
- [fog.glsl](file://docs/flywheel/api/uniforms/fog.glsl)
- [level.glsl](file://docs/flywheel/api/uniforms/level.glsl)
- [options.glsl](file://docs/flywheel/api/uniforms/options.glsl)
- [player.glsl](file://docs/flywheel/api/uniforms/player.glsl)
- [common.vert](file://common/src/main/resources/assets/flywheel/flywheel/internal/common.vert)
- [common.frag](file://common/src/main/resources/assets/flywheel/flywheel/internal/common.frag)
- [flw_material_block.glsl](file://common/src/main/resources/assets/flywheel/flywheel/internal/flw_material_block.glsl)
- [vertex_input.vert](file://common/src/main/resources/assets/flywheel/flywheel/internal/vertex_input.vert)
- [vertex_input_instancing.vert](file://common/src/main/resources/assets/flywheel/flywheel/internal/vertex_input_instancing.vert)
- [uniforms.glsl](file://common/src/main/resources/assets/flywheel/flywheel/internal/uniforms/uniforms.glsl)
- [matrices.glsl](file://common/src/main/resources/assets/flywheel/flywheel/internal/matrices.glsl)
- [light_lut.glsl](file://common/src/main/resources/assets/flywheel/flywheel/internal/light_lut.glsl)
- [depth.glsl](file://common/src/main/resources/assets/flywheel/flywheel/internal/depth.glsl)
- [diffuse.glsl](file://common/src/main/resources/assets/flywheel/flywheel/internal/diffuse.glsl)
- [fog_distance.glsl](file://common/src/main/resources/assets/flywheel/flywheel/internal/fog_distance.glsl)
- [wavelet.glsl](file://common/src/main/resources/assets/flywheel/flywheel/internal/wavelet.glsl)
- [api_impl.vert](file://common/src/main/resources/assets/flywheel/flywheel/internal/api_impl.vert)
- [api_impl.frag](file://common/src/main/resources/assets/flywheel/flywheel/internal/api_impl.frag)
- [api_impl.glsl](file://common/src/main/resources/assets/flywheel/flywheel/internal/api_impl.glsl)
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
本参考文档面向使用 Flywheel 的着色器开发者，系统化梳理 GLSL API、着色器阶段、统一变量与顶点输入定义规范，以及内置函数与最佳实践。内容覆盖从基础着色器编程到高级图形技术（如实例化、间接渲染、OIT）的实现要点，并提供调试技巧与性能优化建议。

## 项目结构
Flywheel 将 GLSL 资源与文档分离组织：
- docs/flywheel/api：官方 GLSL API 文档与示例片段，包含阶段接口与统一变量说明
- common/src/main/resources/assets/flywheel/flywheel/internal：运行时实际使用的 GLSL 源码与管线片段
- 其他子模块中的 GLSL 片段用于特定功能（间接渲染、实例化、OIT 等）

```mermaid
graph TB
A["API 文档<br/>docs/flywheel/api"] --> B["阶段接口<br/>stage/*.glsl"]
A --> C["统一变量<br/>uniforms/*.glsl"]
D["内部实现<br/>assets/flywheel/flywheel/internal"] --> E["通用片段<br/>common.*"]
D --> F["材质块与矩阵<br/>flw_material_block.glsl, matrices.glsl"]
D --> G["光照与雾效<br/>light_lut.glsl, fog_distance.glsl"]
D --> H["管线片段<br/>depth.glsl, diffuse.glsl, wavelet.glsl"]
D --> I["API 实现片段<br/>api_impl.*"]
```

**图表来源** 
- [glsl-api.md](file://docs/flywheel/api/glsl-api.md)
- [concepts.md](file://docs/flywheel/api/concepts.md)
- [common.vert](file://common/src/main/resources/assets/flywheel/flywheel/internal/common.vert)
- [common.frag](file://common/src/main/resources/assets/flywheel/flywheel/internal/common.frag)
- [flw_material_block.glsl](file://common/src/main/resources/assets/flywheel/flywheel/internal/flw_material_block.glsl)
- [matrices.glsl](file://common/src/main/resources/assets/flywheel/flywheel/internal/matrices.glsl)
- [light_lut.glsl](file://common/src/main/resources/assets/flywheel/flywheel/internal/light_lut.glsl)
- [fog_distance.glsl](file://common/src/main/resources/assets/flywheel/flywheel/internal/fog_distance.glsl)
- [depth.glsl](file://common/src/main/resources/assets/flywheel/flywheel/internal/depth.glsl)
- [diffuse.glsl](file://common/src/main/resources/assets/flywheel/flywheel/internal/diffuse.glsl)
- [wavelet.glsl](file://common/src/main/resources/assets/flywheel/flywheel/internal/wavelet.glsl)
- [api_impl.vert](file://common/src/main/resources/assets/flywheel/flywheel/internal/api_impl.vert)
- [api_impl.frag](file://common/src/main/resources/assets/flywheel/flywheel/internal/api_impl.frag)
- [api_impl.glsl](file://common/src/main/resources/assets/flywheel/flywheel/internal/api_impl.glsl)

**章节来源**
- [glsl-api.md](file://docs/flywheel/api/glsl-api.md)
- [concepts.md](file://docs/flywheel/api/concepts.md)

## 核心组件
- 着色器阶段接口
  - 顶点阶段：提供顶点输入布局、变换与属性插值
  - 片段阶段：材质采样、光照计算、雾效与输出
  - 通用片段：跨阶段复用的数学与工具函数
- 统一变量
  - 帧级参数：投影矩阵、视图矩阵、时间等
  - 层级与环境：世界坐标、区块信息、天空光
  - 玩家与选项：摄像机位置、渲染选项开关
  - 雾效：雾密度、颜色、距离曲线
- 材质块与矩阵
  - 材质常量块：PBR/风格化材质参数
  - 矩阵库：模型/视图/投影矩阵操作
- 光照与雾效
  - 光照 LUT：预计算光照查找表
  - 雾效距离：基于深度或屏幕空间的雾混合
- 管线片段
  - 深度写入、漫反射、波函数等专用片段

**章节来源**
- [vertex.glsl](file://docs/flywheel/api/stage/vertex.glsl)
- [fragment.glsl](file://docs/flywheel/api/stage/fragment.glsl)
- [common.glsl](file://docs/flywheel/api/stage/common.glsl)
- [material.glsl](file://docs/flywheel/api/stage/material.glsl)
- [frame.glsl](file://docs/flywheel/api/uniforms/frame.glsl)
- [level.glsl](file://docs/flywheel/api/uniforms/level.glsl)
- [options.glsl](file://docs/flywheel/api/uniforms/options.glsl)
- [player.glsl](file://docs/flywheel/api/uniforms/player.glsl)
- [fog.glsl](file://docs/flywheel/api/uniforms/fog.glsl)
- [flw_material_block.glsl](file://common/src/main/resources/assets/flywheel/flywheel/internal/flw_material_block.glsl)
- [matrices.glsl](file://common/src/main/resources/assets/flywheel/flywheel/internal/matrices.glsl)
- [light_lut.glsl](file://common/src/main/resources/assets/flywheel/flywheel/internal/light_lut.glsl)
- [fog_distance.glsl](file://common/src/main/resources/assets/flywheel/flywheel/internal/fog_distance.glsl)
- [depth.glsl](file://common/src/main/resources/assets/flywheel/flywheel/internal/depth.glsl)
- [diffuse.glsl](file://common/src/main/resources/assets/flywheel/flywheel/internal/diffuse.glsl)
- [wavelet.glsl](file://common/src/main/resources/assets/flywheel/flywheel/internal/wavelet.glsl)

## 架构总览
下图展示着色器阶段与统一变量的交互关系，以及常见片段的组合方式。

```mermaid
graph TB
subgraph "顶点阶段"
VIn["顶点输入<br/>vertex_input.vert"]
VStage["顶点处理<br/>vertex.glsl"]
VOut["顶点输出<br/>common.vert"]
end
subgraph "片段阶段"
FStage["片段处理<br/>fragment.glsl"]
Mat["材质块<br/>flw_material_block.glsl"]
ComFrag["通用片段<br/>common.frag"]
end
subgraph "统一变量"
UFrame["帧级<br/>frame.glsl"]
ULevel["层级<br/>level.glsl"]
UPlayer["玩家<br/>player.glsl"]
UOptions["选项<br/>options.glsl"]
UFog["雾效<br/>fog.glsl"]
end
subgraph "管线片段"
Depth["深度<br/>depth.glsl"]
Diffuse["漫反射<br/>diffuse.glsl"]
FogDist["雾距离<br/>fog_distance.glsl"]
LightLUT["光照LUT<br/>light_lut.glsl"]
Wavelet["波函数<br/>wavelet.glsl"]
end
VIn --> VStage --> VOut
VOut --> FStage
FStage --> Mat
FStage --> ComFrag
FStage --> Depth
FStage --> Diffuse
FStage --> FogDist
FStage --> LightLUT
FStage --> Wavelet
UFrame --> VStage
UFrame --> FStage
ULevel --> FStage
UPlayer --> FStage
UOptions --> FStage
UFog --> FStage
```

**图表来源** 
- [vertex_input.vert](file://common/src/main/resources/assets/flywheel/flywheel/internal/vertex_input.vert)
- [vertex.glsl](file://docs/flywheel/api/stage/vertex.glsl)
- [common.vert](file://common/src/main/resources/assets/flywheel/flywheel/internal/common.vert)
- [fragment.glsl](file://docs/flywheel/api/stage/fragment.glsl)
- [flw_material_block.glsl](file://common/src/main/resources/assets/flywheel/flywheel/internal/flw_material_block.glsl)
- [common.frag](file://common/src/main/resources/assets/flywheel/flywheel/internal/common.frag)
- [frame.glsl](file://docs/flywheel/api/uniforms/frame.glsl)
- [level.glsl](file://docs/flywheel/api/uniforms/level.glsl)
- [player.glsl](file://docs/flywheel/api/uniforms/player.glsl)
- [options.glsl](file://docs/flywheel/api/uniforms/options.glsl)
- [fog.glsl](file://docs/flywheel/api/uniforms/fog.glsl)
- [depth.glsl](file://common/src/main/resources/assets/flywheel/flywheel/internal/depth.glsl)
- [diffuse.glsl](file://common/src/main/resources/assets/flywheel/flywheel/internal/diffuse.glsl)
- [fog_distance.glsl](file://common/src/main/resources/assets/flywheel/flywheel/internal/fog_distance.glsl)
- [light_lut.glsl](file://common/src/main/resources/assets/flywheel/flywheel/internal/light_lut.glsl)
- [wavelet.glsl](file://common/src/main/resources/assets/flywheel/flywheel/internal/wavelet.glsl)

## 详细组件分析

### 顶点阶段与顶点输入
- 顶点输入布局
  - 位置、法线、切线、UV、实例ID等属性通过顶点输入片段声明
  - 支持普通与实例化两种输入模式
- 顶点处理
  - 应用模型/视图/投影矩阵，计算裁剪空间坐标
  - 传递 UV、法线、实例数据至片段阶段
- 输出
  - 标准化设备坐标与插值属性

```mermaid
flowchart TD
Start(["进入顶点阶段"]) --> LoadInput["加载顶点输入<br/>vertex_input.vert"]
LoadInput --> Transform["应用矩阵变换<br/>matrices.glsl"]
Transform --> ComputePos["计算裁剪空间坐标"]
ComputePos --> PassAttrs["传递属性至片段阶段"]
PassAttrs --> End(["退出顶点阶段"])
```

**图表来源** 
- [vertex_input.vert](file://common/src/main/resources/assets/flywheel/flywheel/internal/vertex_input.vert)
- [vertex_input_instancing.vert](file://common/src/main/resources/assets/flywheel/flywheel/internal/vertex_input_instancing.vert)
- [vertex.glsl](file://docs/flywheel/api/stage/vertex.glsl)
- [matrices.glsl](file://common/src/main/resources/assets/flywheel/flywheel/internal/matrices.glsl)

**章节来源**
- [vertex.glsl](file://docs/flywheel/api/stage/vertex.glsl)
- [vertex_input.vert](file://common/src/main/resources/assets/flywheel/flywheel/internal/vertex_input.vert)
- [vertex_input_instancing.vert](file://common/src/main/resources/assets/flywheel/flywheel/internal/vertex_input_instancing.vert)

### 片段阶段与材质系统
- 片段处理
  - 读取材质块参数，进行纹理采样与光照计算
  - 根据选项与平台特性启用不同效果路径
- 材质块
  - 封装 PBR/风格化材质参数，便于统一管理与更新
- 通用片段
  - 提供常用数学函数、噪声、插值工具

```mermaid
classDiagram
class 材质块 {
+纹理采样
+光照参数
+透明度控制
+材质变体选择
}
class 片段处理 {
+读取材质块
+计算光照
+雾效混合
+输出颜色
}
class 通用片段 {
+数学工具
+噪声函数
+插值辅助
}
片段处理 --> 材质块 : "使用"
片段处理 --> 通用片段 : "调用"
```

**图表来源** 
- [fragment.glsl](file://docs/flywheel/api/stage/fragment.glsl)
- [flw_material_block.glsl](file://common/src/main/resources/assets/flywheel/flywheel/internal/flw_material_block.glsl)
- [common.frag](file://common/src/main/resources/assets/flywheel/flywheel/internal/common.frag)

**章节来源**
- [fragment.glsl](file://docs/flywheel/api/stage/fragment.glsl)
- [material.glsl](file://docs/flywheel/api/stage/material.glsl)
- [flw_material_block.glsl](file://common/src/main/resources/assets/flywheel/flywheel/internal/flw_material_block.glsl)
- [common.frag](file://common/src/main/resources/assets/flywheel/flywheel/internal/common.frag)

### 统一变量与常量
- 帧级统一变量
  - 投影矩阵、视图矩阵、时间戳、分辨率等
- 层级与环境统一变量
  - 世界坐标偏移、区块索引、天空光强度
- 玩家统一变量
  - 摄像机位置、视角方向、玩家状态
- 选项统一变量
  - 渲染质量、特效开关、后处理参数
- 雾效统一变量
  - 雾密度、颜色、距离曲线参数

```mermaid
graph LR
UFrame["帧级统一变量<br/>frame.glsl"] --> VS["顶点阶段"]
UFrame --> FS["片段阶段"]
ULevel["层级统一变量<br/>level.glsl"] --> FS
UPlayer["玩家统一变量<br/>player.glsl"] --> FS
UOptions["选项统一变量<br/>options.glsl"] --> FS
UFog["雾效统一变量<br/>fog.glsl"] --> FS
```

**图表来源** 
- [frame.glsl](file://docs/flywheel/api/uniforms/frame.glsl)
- [level.glsl](file://docs/flywheel/api/uniforms/level.glsl)
- [player.glsl](file://docs/flywheel/api/uniforms/player.glsl)
- [options.glsl](file://docs/flywheel/api/uniforms/options.glsl)
- [fog.glsl](file://docs/flywheel/api/uniforms/fog.glsl)

**章节来源**
- [frame.glsl](file://docs/flywheel/api/uniforms/frame.glsl)
- [level.glsl](file://docs/flywheel/api/uniforms/level.glsl)
- [player.glsl](file://docs/flywheel/api/uniforms/player.glsl)
- [options.glsl](file://docs/flywheel/api/uniforms/options.glsl)
- [fog.glsl](file://docs/flywheel/api/uniforms/fog.glsl)

### 内置函数与工具
- 数学与几何
  - 向量运算、矩阵乘法、插值、归一化
- 噪声与纹理
  - 简单噪声、柏林噪声、纹理采样与过滤
- 光照与材质
  - 菲涅尔、粗糙度、金属度、环境光遮蔽近似
- 管线工具
  - 深度计算、雾混合、色调映射

**章节来源**
- [common.glsl](file://docs/flywheel/api/stage/common.glsl)
- [common.frag](file://common/src/main/resources/assets/flywheel/flywheel/internal/common.frag)
- [light_lut.glsl](file://common/src/main/resources/assets/flywheel/flywheel/internal/light_lut.glsl)
- [fog_distance.glsl](file://common/src/main/resources/assets/flywheel/flywheel/internal/fog_distance.glsl)
- [wavelet.glsl](file://common/src/main/resources/assets/flywheel/flywheel/internal/wavelet.glsl)

### 管线片段与渲染效果
- 深度写入
  - 确保正确的遮挡关系与 Z 缓冲
- 漫反射
  - 基于材质的漫反射计算与纹理采样
- 雾效距离
  - 基于深度或屏幕空间的雾混合
- 波函数
  - 特殊效果（如水波、粒子）的波形计算

```mermaid
sequenceDiagram
participant VS as "顶点阶段"
participant FS as "片段阶段"
participant Depth as "深度片段"
participant Diffuse as "漫反射片段"
participant Fog as "雾效片段"
VS->>FS : 传递插值属性
FS->>Depth : 写入深度
FS->>Diffuse : 计算漫反射
FS->>Fog : 混合雾效
Fog-->>FS : 最终颜色
FS-->>VS : 输出帧缓冲
```

**图表来源** 
- [depth.glsl](file://common/src/main/resources/assets/flywheel/flywheel/internal/depth.glsl)
- [diffuse.glsl](file://common/src/main/resources/assets/flywheel/flywheel/internal/diffuse.glsl)
- [fog_distance.glsl](file://common/src/main/resources/assets/flywheel/flywheel/internal/fog_distance.glsl)

**章节来源**
- [depth.glsl](file://common/src/main/resources/assets/flywheel/flywheel/internal/depth.glsl)
- [diffuse.glsl](file://common/src/main/resources/assets/flywheel/flywheel/internal/diffuse.glsl)
- [fog_distance.glsl](file://common/src/main/resources/assets/flywheel/flywheel/internal/fog_distance.glsl)

### API 实现片段
- API 实现
  - 提供与引擎对接的入口点与数据结构
  - 统一的着色器接口与绑定逻辑

**章节来源**
- [api_impl.vert](file://common/src/main/resources/assets/flywheel/flywheel/internal/api_impl.vert)
- [api_impl.frag](file://common/src/main/resources/assets/flywheel/flywheel/internal/api_impl.frag)
- [api_impl.glsl](file://common/src/main/resources/assets/flywheel/flywheel/internal/api_impl.glsl)

## 依赖关系分析
- 阶段依赖
  - 顶点阶段依赖矩阵库与帧级统一变量
  - 片段阶段依赖材质块、光照 LUT、雾效与选项
- 统一变量依赖
  - 帧级为全局基础，层级与玩家为场景上下文，选项为渲染配置
- 片段依赖
  - 深度与漫反射为基础渲染路径，雾效与波函数为增强效果

```mermaid
graph TB
VS["顶点阶段"] --> Matrices["矩阵库"]
VS --> Frame["帧级统一变量"]
FS["片段阶段"] --> Material["材质块"]
FS --> LightLUT["光照LUT"]
FS --> Fog["雾效统一变量"]
FS --> Options["选项统一变量"]
FS --> Depth["深度片段"]
FS --> Diffuse["漫反射片段"]
FS --> FogDist["雾距离片段"]
FS --> Wavelet["波函数片段"]
```

**图表来源** 
- [vertex.glsl](file://docs/flywheel/api/stage/vertex.glsl)
- [fragment.glsl](file://docs/flywheel/api/stage/fragment.glsl)
- [matrices.glsl](file://common/src/main/resources/assets/flywheel/flywheel/internal/matrices.glsl)
- [flw_material_block.glsl](file://common/src/main/resources/assets/flywheel/flywheel/internal/flw_material_block.glsl)
- [light_lut.glsl](file://common/src/main/resources/assets/flywheel/flywheel/internal/light_lut.glsl)
- [fog.glsl](file://docs/flywheel/api/uniforms/fog.glsl)
- [options.glsl](file://docs/flywheel/api/uniforms/options.glsl)
- [depth.glsl](file://common/src/main/resources/assets/flywheel/flywheel/internal/depth.glsl)
- [diffuse.glsl](file://common/src/main/resources/assets/flywheel/flywheel/internal/diffuse.glsl)
- [fog_distance.glsl](file://common/src/main/resources/assets/flywheel/flywheel/internal/fog_distance.glsl)
- [wavelet.glsl](file://common/src/main/resources/assets/flywheel/flywheel/internal/wavelet.glsl)

**章节来源**
- [vertex.glsl](file://docs/flywheel/api/stage/vertex.glsl)
- [fragment.glsl](file://docs/flywheel/api/stage/fragment.glsl)
- [uniforms.glsl](file://common/src/main/resources/assets/flywheel/flywheel/internal/uniforms/uniforms.glsl)

## 性能考虑
- 减少分支与条件判断，尽量使用向量化运算
- 合理组织统一变量，避免频繁更新
- 使用纹理图集与 LOD 降低采样开销
- 在片段阶段避免重复计算，利用插值属性
- 针对移动端与低端 GPU 关闭高成本效果

[本节为通用指导，不直接分析具体文件]

## 故障排查指南
- 编译错误
  - 检查 GLSL 版本与扩展支持
  - 确认统一变量与顶点输入名称一致
- 渲染异常
  - 验证矩阵顺序与坐标系约定
  - 检查纹理采样与材质参数范围
- 性能问题
  - 使用 GPU 分析工具定位热点
  - 简化复杂表达式与循环

**章节来源**
- [glsl-api.md](file://docs/flywheel/api/glsl-api.md)
- [concepts.md](file://docs/flywheel/api/concepts.md)

## 结论
Flywheel 的 GLSL API 提供了清晰的阶段接口、丰富的统一变量与材质系统，支持从基础渲染到高级效果的完整开发需求。遵循最佳实践与性能建议，可构建高效且稳定的着色器代码。

[本节为总结性内容，不直接分析具体文件]

## 附录
- 着色器编写最佳实践
  - 模块化组织代码，复用通用片段
  - 明确命名规范，便于维护与调试
  - 使用条件编译适配不同平台
- 调试技巧
  - 输出中间变量至颜色通道进行可视化
  - 逐步禁用效果以定位问题
  - 使用日志与断点辅助排查

[本节为补充内容，不直接分析具体文件]