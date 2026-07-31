# Iris 兼容性

<cite>
**本文引用的文件**
- [IrisCompat.java](file://common/src/main/java/dev/engine_room/flywheel/impl/compat/IrisCompat.java)
- [FlwLibLinkImpl.java](file://common/src/main/java/dev/engine_room/flywheel/impl/FlwLibLinkImpl.java)
- [ShadersModHelper.java](file://common/src/lib/java/dev/engine_room/flywheel/lib/util/ShadersModHelper.java)
- [Compile.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/compile/core/Compile.java)
- [PipelineCompiler.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/compile/PipelineCompiler.java)
- [InstancingPrograms.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/compile/InstancingPrograms.java)
- [IndirectPrograms.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/compile/IndirectPrograms.java)
- [FlwPrograms.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/compile/FlwPrograms.java)
- [FlwProgramsReloader.java](file://neoforge/src/backend/java/dev/engine_room/flywheel/backend/compile/FlwProgramsReloader.java)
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
10. [附录：着色器开发指南与调试方法](#附录着色器开发指南与调试方法)

## 简介
本文件面向 Flywheel 与 Iris 光影模组的集成，系统性说明以下方面：
- Flywheel 如何检测 Iris 是否加载、当前是否在使用光影包、以及是否在渲染阴影通道。
- 着色器编译管线与资源重载流程，确保在 Iris 环境下正确加载与切换资源。
- 自定义着色器与 Iris 的协作方式（通过宏定义、扩展开关、Uber Shader 组件）。
- 光影切换时的状态管理与资源清理机制。
- 在 Iris 环境下的着色器开发与调试建议。

## 项目结构
与 Iris 兼容相关的代码主要分布在以下位置：
- 兼容层：common/src/main/java/dev/engine_room/flywheel/impl/compat/IrisCompat.java
- 库链接桥接：common/src/main/java/dev/engine_room/flywheel/impl/FlwLibLinkImpl.java
- 通用工具：common/src/lib/java/dev/engine_room/flywheel/lib/util/ShadersModHelper.java
- 着色器编译与管线：common/src/backend/java/dev/engine_room/flywheel/backend/compile/*
- 资源重载入口：neoforge/src/backend/java/dev/engine_room/flywheel/backend/compile/FlwProgramsReloader.java

```mermaid
graph TB
subgraph "兼容层"
A["IrisCompat"]
B["FlwLibLinkImpl"]
C["ShadersModHelper"]
end
subgraph "着色器编译"
D["Compile"]
E["PipelineCompiler"]
F["InstancingPrograms"]
G["IndirectPrograms"]
H["FlwPrograms"]
end
subgraph "资源重载"
I["FlwProgramsReloader"]
end
C --> B
B --> A
H --> F
H --> G
F --> E
G --> E
E --> D
I --> H
```

图表来源
- [IrisCompat.java:1-46](file://common/src/main/java/dev/engine_room/flywheel/impl/compat/IrisCompat.java#L1-L46)
- [FlwLibLinkImpl.java:1-78](file://common/src/main/java/dev/engine_room/flywheel/impl/FlwLibLinkImpl.java#L1-L78)
- [ShadersModHelper.java:1-20](file://common/src/lib/java/dev/engine_room/flywheel/lib/util/ShadersModHelper.java#L1-L20)
- [Compile.java:1-198](file://common/src/backend/java/dev/engine_room/flywheel/backend/compile/core/Compile.java#L1-L198)
- [PipelineCompiler.java:1-262](file://common/src/backend/java/dev/engine_room/flywheel/backend/compile/PipelineCompiler.java#L1-L262)
- [InstancingPrograms.java:41-89](file://common/src/backend/java/dev/engine_room/flywheel/backend/compile/InstancingPrograms.java#L41-L89)
- [IndirectPrograms.java:48-88](file://common/src/backend/java/dev/engine_room/flywheel/backend/compile/IndirectPrograms.java#L48-L88)
- [FlwPrograms.java:1-42](file://common/src/backend/java/dev/engine_room/flywheel/backend/compile/FlwPrograms.java#L1-L42)
- [FlwProgramsReloader.java:1-18](file://neoforge/src/backend/java/dev/engine_room/flywheel/backend/compile/FlwProgramsReloader.java#L1-L18)

章节来源
- [IrisCompat.java:1-46](file://common/src/main/java/dev/engine_room/flywheel/impl/compat/IrisCompat.java#L1-L46)
- [FlwLibLinkImpl.java:1-78](file://common/src/main/java/dev/engine_room/flywheel/impl/FlwLibLinkImpl.java#L1-L78)
- [ShadersModHelper.java:1-20](file://common/src/lib/java/dev/engine_room/flywheel/lib/util/ShadersModHelper.java#L1-L20)

## 核心组件
- Iris 检测与状态查询
  - IrisCompat：封装对 Iris API 的调用，提供“是否使用光影包”和“是否渲染阴影通道”的判断。
  - FlwLibLinkImpl：统一对外暴露 isShaderPackInUse() 与 isRenderingShadowPass()，优先走 Iris 路径，回退到 Optifine。
  - ShadersModHelper：为上层模块提供便捷布尔常量与方法，屏蔽底层差异。

- 着色器编译与管线
  - Compile：着色器编译构建器，支持宏定义、扩展启用、组件拼接、名称映射等。
  - PipelineCompiler：按实例类型、上下文着色器、材质、光照、雾效、裁剪、OIT 模式生成程序键并编译链接。
  - InstancingPrograms / IndirectPrograms：分别管理实例化与间接绘制管线，支持重载与释放。
  - FlwPrograms：集中资源重载入口，重建 ShaderSources 并触发各管线重载。

- 资源重载
  - FlwProgramsReloader：注册为资源管理器重载监听器，触发 FlwPrograms.reload 与噪声纹理重载。

章节来源
- [IrisCompat.java:1-46](file://common/src/main/java/dev/engine_room/flywheel/impl/compat/IrisCompat.java#L1-L46)
- [FlwLibLinkImpl.java:1-78](file://common/src/main/java/dev/engine_room/flywheel/impl/FlwLibLinkImpl.java#L1-L78)
- [ShadersModHelper.java:1-20](file://common/src/lib/java/dev/engine_room/flywheel/lib/util/ShadersModHelper.java#L1-L20)
- [Compile.java:1-198](file://common/src/backend/java/dev/engine_room/flywheel/backend/compile/core/Compile.java#L1-L198)
- [PipelineCompiler.java:1-262](file://common/src/backend/java/dev/engine_room/flywheel/backend/compile/PipelineCompiler.java#L1-L262)
- [InstancingPrograms.java:41-89](file://common/src/backend/java/dev/engine_room/flywheel/backend/compile/InstancingPrograms.java#L41-L89)
- [IndirectPrograms.java:48-88](file://common/src/backend/java/dev/engine_room/flywheel/backend/compile/IndirectPrograms.java#L48-L88)
- [FlwPrograms.java:1-42](file://common/src/backend/java/dev/engine_room/flywheel/backend/compile/FlwPrograms.java#L1-L42)
- [FlwProgramsReloader.java:1-18](file://neoforge/src/backend/java/dev/engine_room/flywheel/backend/compile/FlwProgramsReloader.java#L1-L18)

## 架构总览
下图展示了 Flywheel 在 Iris 环境下的关键交互：上层通过 ShadersModHelper 获取状态；内部通过 FlwLibLinkImpl 路由到 IrisCompat；着色器编译由 Compile/PipelineCompiler 驱动；资源重载由 FlwProgramsReloader 触发 FlwPrograms.reload，重建管线。

```mermaid
sequenceDiagram
participant App as "应用/上层模块"
participant Helper as "ShadersModHelper"
participant Link as "FlwLibLinkImpl"
participant Iris as "IrisCompat"
participant IRIS_API as "IrisApi"
participant Reload as "FlwProgramsReloader"
participant Programs as "FlwPrograms"
participant Inst as "InstancingPrograms"
participant Ind as "IndirectPrograms"
participant Pipe as "PipelineCompiler"
participant Comp as "Compile"
App->>Helper : isShaderPackInUse()
Helper->>Link : isShaderPackInUse()
Link->>Iris : isShaderPackInUse()
Iris->>IRIS_API : isShaderPackInUse()
IRIS_API-->>Iris : boolean
Iris-->>Link : boolean
Link-->>Helper : boolean
Helper-->>App : boolean
Reload->>Programs : reload(ResourceManager)
Programs->>Inst : reload(sources, ...)
Programs->>Ind : reload(sources, ...)
Inst->>Pipe : create(...)
Pipe->>Comp : shader(...).withResource(...).onCompile(...)
Comp-->>Pipe : GlShader
Pipe-->>Inst : GlProgram
Ind-->>Programs : 完成重载
```

图表来源
- [ShadersModHelper.java:1-20](file://common/src/lib/java/dev/engine_room/flywheel/lib/util/ShadersModHelper.java#L1-L20)
- [FlwLibLinkImpl.java:1-78](file://common/src/main/java/dev/engine_room/flywheel/impl/FlwLibLinkImpl.java#L1-L78)
- [IrisCompat.java:1-46](file://common/src/main/java/dev/engine_room/flywheel/impl/compat/IrisCompat.java#L1-L46)
- [FlwProgramsReloader.java:1-18](file://neoforge/src/backend/java/dev/engine_room/flywheel/backend/compile/FlwProgramsReloader.java#L1-L18)
- [FlwPrograms.java:1-42](file://common/src/backend/java/dev/engine_room/flywheel/backend/compile/FlwPrograms.java#L1-L42)
- [InstancingPrograms.java:41-89](file://common/src/backend/java/dev/engine_room/flywheel/backend/compile/InstancingPrograms.java#L41-L89)
- [IndirectPrograms.java:48-88](file://common/src/backend/java/dev/engine_room/flywheel/backend/compile/IndirectPrograms.java#L48-L88)
- [PipelineCompiler.java:1-262](file://common/src/backend/java/dev/engine_room/flywheel/backend/compile/PipelineCompiler.java#L1-L262)
- [Compile.java:1-198](file://common/src/backend/java/dev/engine_room/flywheel/backend/compile/core/Compile.java#L1-L198)

## 详细组件分析

### Iris 兼容层
- IrisCompat
  - 提供 ACTIVE 标志位，仅在 Iris 已加载时启用。
  - 通过 IrisApi 判断是否使用光影包、是否处于阴影通道渲染。
- FlwLibLinkImpl
  - 统一对外接口，优先走 Iris 分支，其次 Optifine，否则返回 false。
- ShadersModHelper
  - 暴露 IS_IRIS_LOADED 与 isShaderPackInUse()/isRenderingShadowPass() 便捷方法。

```mermaid
classDiagram
class IrisCompat {
+boolean ACTIVE
+isShaderPackInUse() boolean
+isRenderingShadowPass() boolean
}
class FlwLibLinkImpl {
+isIrisLoaded() boolean
+isOptifineInstalled() boolean
+isShaderPackInUse() boolean
+isRenderingShadowPass() boolean
}
class ShadersModHelper {
+IS_IRIS_LOADED : boolean
+isShaderPackInUse() boolean
+isRenderingShadowPass() boolean
}
ShadersModHelper --> FlwLibLinkImpl : "调用"
FlwLibLinkImpl --> IrisCompat : "优先使用"
```

图表来源
- [IrisCompat.java:1-46](file://common/src/main/java/dev/engine_room/flywheel/impl/compat/IrisCompat.java#L1-L46)
- [FlwLibLinkImpl.java:1-78](file://common/src/main/java/dev/engine_room/flywheel/impl/FlwLibLinkImpl.java#L1-L78)
- [ShadersModHelper.java:1-20](file://common/src/lib/java/dev/engine_room/flywheel/lib/util/ShadersModHelper.java#L1-L20)

章节来源
- [IrisCompat.java:1-46](file://common/src/main/java/dev/engine_room/flywheel/impl/compat/IrisCompat.java#L1-L46)
- [FlwLibLinkImpl.java:1-78](file://common/src/main/java/dev/engine_room/flywheel/impl/FlwLibLinkImpl.java#L1-L78)
- [ShadersModHelper.java:1-20](file://common/src/lib/java/dev/engine_room/flywheel/lib/util/ShadersModHelper.java#L1-L20)

### 着色器编译与管线
- Compile
  - 提供 ShaderCompiler 与 ProgramStitcher，支持 withResource、define、enableExtension、requireExtensions、onCompile 钩子。
- PipelineCompiler
  - 根据实例类型、上下文着色器、材质、光照、雾效、裁剪、OIT 模式生成唯一键，组装顶点/片段源，设置预/后链接回调，绑定属性与采样器。
  - 动态注入 Uber Shader 组件（如雾效、裁剪），通过索引变量选择具体实现。
- InstancingPrograms / IndirectPrograms
  - 负责创建/替换/释放管线实例，保证重载安全。

```mermaid
flowchart TD
Start(["开始"]) --> Build["构建 ShaderCompiler<br/>配置资源、宏、扩展、回调"]
Build --> Assemble["ProgramStitcher 组装多阶段着色器"]
Assemble --> Link["ProgramLinker 链接为 GlProgram"]
Link --> Post["postLink 绑定 UniformBlock/采样器/自定义逻辑"]
Post --> Cache["缓存管线实例"]
Cache --> End(["结束"])
```

图表来源
- [Compile.java:1-198](file://common/src/backend/java/dev/engine_room/flywheel/backend/compile/core/Compile.java#L1-L198)
- [PipelineCompiler.java:1-262](file://common/src/backend/java/dev/engine_room/flywheel/backend/compile/PipelineCompiler.java#L1-L262)
- [InstancingPrograms.java:41-89](file://common/src/backend/java/dev/engine_room/flywheel/backend/compile/InstancingPrograms.java#L41-L89)
- [IndirectPrograms.java:48-88](file://common/src/backend/java/dev/engine_room/flywheel/backend/compile/IndirectPrograms.java#L48-L88)

章节来源
- [Compile.java:1-198](file://common/src/backend/java/dev/engine_room/flywheel/backend/compile/core/Compile.java#L1-L198)
- [PipelineCompiler.java:1-262](file://common/src/backend/java/dev/engine_room/flywheel/backend/compile/PipelineCompiler.java#L1-L262)
- [InstancingPrograms.java:41-89](file://common/src/backend/java/dev/engine_room/flywheel/backend/compile/InstancingPrograms.java#L41-L89)
- [IndirectPrograms.java:48-88](file://common/src/backend/java/dev/engine_room/flywheel/backend/compile/IndirectPrograms.java#L48-L88)

### 资源重载与清理
- FlwProgramsReloader
  - 监听资源管理器重载事件，调用 FlwPrograms.reload 与噪声纹理重载。
- FlwPrograms
  - 重置 InstancingPrograms/IndirectPrograms 实例，重建 ShaderSources，并触发各管线重载。
- InstancingPrograms / IndirectPrograms
  - setInstance 在替换前释放旧实例，新实例 acquire，保证线程安全与资源不泄漏。

```mermaid
sequenceDiagram
participant RM as "ResourceManager"
participant R as "FlwProgramsReloader"
participant P as "FlwPrograms"
participant I as "InstancingPrograms"
participant D as "IndirectPrograms"
RM-->>R : onResourceManagerReload()
R->>P : reload(manager)
P->>I : setInstance(null) / release()
P->>D : setInstance(null) / release()
P->>I : reload(sources, ...)
P->>D : reload(sources, ...)
I-->>P : 新管线就绪
D-->>P : 新管线就绪
```

图表来源
- [FlwProgramsReloader.java:1-18](file://neoforge/src/backend/java/dev/engine_room/flywheel/backend/compile/FlwProgramsReloader.java#L1-L18)
- [FlwPrograms.java:1-42](file://common/src/backend/java/dev/engine_room/flywheel/backend/compile/FlwPrograms.java#L1-L42)
- [InstancingPrograms.java:41-89](file://common/src/backend/java/dev/engine_room/flywheel/backend/compile/InstancingPrograms.java#L41-L89)
- [IndirectPrograms.java:48-88](file://common/src/backend/java/dev/engine_room/flywheel/backend/compile/IndirectPrograms.java#L48-L88)

章节来源
- [FlwProgramsReloader.java:1-18](file://neoforge/src/backend/java/dev/engine_room/flywheel/backend/compile/FlwProgramsReloader.java#L1-L18)
- [FlwPrograms.java:1-42](file://common/src/backend/java/dev/engine_room/flywheel/backend/compile/FlwPrograms.java#L1-L42)
- [InstancingPrograms.java:41-89](file://common/src/backend/java/dev/engine_room/flywheel/backend/compile/InstancingPrograms.java#L41-L89)
- [IndirectPrograms.java:48-88](file://common/src/backend/java/dev/engine_room/flywheel/backend/compile/IndirectPrograms.java#L48-L88)

## 依赖关系分析
- 兼容层依赖 Iris API（仅当 Iris 加载时调用），并通过 FlwLibLinkImpl 抽象出跨光影的统一接口。
- 编译层依赖 GLSL 版本与扩展能力，依据平台能力决定启用哪些扩展与宏。
- 资源重载依赖 Minecraft 的资源管理器事件，确保在资源切换时重建所有管线。

```mermaid
graph LR
SH["ShadersModHelper"] --> FL["FlwLibLinkImpl"]
FL --> IC["IrisCompat"]
FL --> OC["OptifineCompat"]
FP["FlwPrograms"] --> IP["InstancingPrograms"]
FP --> DP["IndirectPrograms"]
IP --> PC["PipelineCompiler"]
DP --> PC
PC --> CL["Compile"]
```

图表来源
- [ShadersModHelper.java:1-20](file://common/src/lib/java/dev/engine_room/flywheel/lib/util/ShadersModHelper.java#L1-L20)
- [FlwLibLinkImpl.java:1-78](file://common/src/main/java/dev/engine_room/flywheel/impl/FlwLibLinkImpl.java#L1-L78)
- [FlwPrograms.java:1-42](file://common/src/backend/java/dev/engine_room/flywheel/backend/compile/FlwPrograms.java#L1-L42)
- [InstancingPrograms.java:41-89](file://common/src/backend/java/dev/engine_room/flywheel/backend/compile/InstancingPrograms.java#L41-L89)
- [IndirectPrograms.java:48-88](file://common/src/backend/java/dev/engine_room/flywheel/backend/compile/IndirectPrograms.java#L48-L88)
- [PipelineCompiler.java:1-262](file://common/src/backend/java/dev/engine_room/flywheel/backend/compile/PipelineCompiler.java#L1-L262)
- [Compile.java:1-198](file://common/src/backend/java/dev/engine_room/flywheel/backend/compile/core/Compile.java#L1-L198)

章节来源
- [ShadersModHelper.java:1-20](file://common/src/lib/java/dev/engine_room/flywheel/lib/util/ShadersModHelper.java#L1-L20)
- [FlwLibLinkImpl.java:1-78](file://common/src/main/java/dev/engine_room/flywheel/impl/FlwLibLinkImpl.java#L1-L78)
- [FlwPrograms.java:1-42](file://common/src/backend/java/dev/engine_room/flywheel/backend/compile/FlwPrograms.java#L1-L42)
- [InstancingPrograms.java:41-89](file://common/src/backend/java/dev/engine_room/flywheel/backend/compile/InstancingPrograms.java#L41-L89)
- [IndirectPrograms.java:48-88](file://common/src/backend/java/dev/engine_room/flywheel/backend/compile/IndirectPrograms.java#L48-L88)
- [PipelineCompiler.java:1-262](file://common/src/backend/java/dev/engine_room/flywheel/backend/compile/PipelineCompiler.java#L1-L262)
- [Compile.java:1-198](file://common/src/backend/java/dev/engine_room/flywheel/backend/compile/core/Compile.java#L1-L198)

## 性能考量
- 管线复用与键设计：PipelineCompiler 基于实例类型、上下文着色器、材质、光照、裁剪、OIT、调试标志生成唯一键，避免重复编译。
- 扩展按需启用：Compile 与 IndirectPrograms 中根据 GLSL 版本条件启用必要扩展，减少不必要的开销。
- 重载原子性：setInstance 先释放旧实例再 acquire 新实例，避免并发访问导致的资源竞争。
- 日志与计时：Compile 记录编译耗时，便于定位瓶颈。

[本节为通用指导，无需特定文件引用]

## 故障排查指南
- 无法检测到 Iris
  - 检查 IrisCompat.ACTIVE 是否为 true，确认 Iris 已加载。
  - 通过 ShadersModHelper.IS_IRIS_LOADED 验证。
- 光影状态判断异常
  - 确认 FlwLibLinkImpl.isShaderPackInUse() 与 isRenderingShadowPass() 的路径是否正确（优先 Iris，其次 Optifine）。
- 资源重载后着色器失效
  - 确认 FlwProgramsReloader 被注册且 onResourceManagerReload 被调用。
  - 检查 FlwPrograms.reload 是否成功重建 ShaderSources 并触发 InstancingPrograms/IndirectPrograms 重载。
- 着色器编译失败
  - 查看 Compile 中的 onCompile 回调与 define/extension 配置是否符合目标 GLSL 版本。
  - 关注 PipelineCompiler 的 preLink/postLink 中属性与采样器绑定是否一致。

章节来源
- [IrisCompat.java:1-46](file://common/src/main/java/dev/engine_room/flywheel/impl/compat/IrisCompat.java#L1-L46)
- [FlwLibLinkImpl.java:1-78](file://common/src/main/java/dev/engine_room/flywheel/impl/FlwLibLinkImpl.java#L1-L78)
- [ShadersModHelper.java:1-20](file://common/src/lib/java/dev/engine_room/flywheel/lib/util/ShadersModHelper.java#L1-L20)
- [FlwProgramsReloader.java:1-18](file://neoforge/src/backend/java/dev/engine_room/flywheel/backend/compile/FlwProgramsReloader.java#L1-L18)
- [FlwPrograms.java:1-42](file://common/src/backend/java/dev/engine_room/flywheel/backend/compile/FlwPrograms.java#L1-L42)
- [Compile.java:1-198](file://common/src/backend/java/dev/engine_room/flywheel/backend/compile/core/Compile.java#L1-L198)
- [PipelineCompiler.java:1-262](file://common/src/backend/java/dev/engine_room/flywheel/backend/compile/PipelineCompiler.java#L1-L262)

## 结论
Flywheel 通过清晰的兼容层与统一的库链接接口，实现对 Iris 光影的无缝集成。着色器编译采用模块化与可扩展的设计，结合资源重载事件，确保在光影切换时稳定重建管线。开发者可在 Iris 环境下通过宏与扩展控制着色器行为，并利用内置日志与计时进行调试优化。

[本节为总结，无需特定文件引用]

## 附录：着色器开发指南与调试方法
- 在 Iris 环境下的协作要点
  - 使用 Compile.define 与 enableExtension/requireExtensions 控制宏与扩展，确保与目标 GLSL 版本兼容。
  - 利用 PipelineCompiler 的 onCompile 钩子注入上下文着色器所需的定义与适配逻辑。
  - 通过 Uber Shader 组件（如雾效、裁剪）以索引变量选择实现，避免大量分支。
- 资源加载与切换
  - 使用 withResource 指定着色器资源位置，确保资源重载后能重新加载。
  - 在 postLink 中绑定 UniformBlock 与采样器，保证运行时一致性。
- 调试建议
  - 开启调试标志（_FLW_DEBUG）输出额外信息，辅助定位问题。
  - 关注 Compile 的编译耗时日志，识别热点着色器。
  - 在资源重载前后对比管线状态，确保新旧实例正确替换。

[本节为概念性指导，无需特定文件引用]