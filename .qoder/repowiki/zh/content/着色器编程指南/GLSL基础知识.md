# GLSL基础知识

<cite>
**本文引用的文件**   
- [GlslVersion.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/GlslVersion.java)
- [ShaderSources.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/ShaderSources.java)
- [SourceComponent.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/SourceComponent.java)
- [SourceFile.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/SourceFile.java)
- [Import.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/Import.java)
- [LoadResult.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/LoadResult.java)
- [LoadError.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/LoadError.java)
- [Span.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/span/Span.java)
- [Compilation.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/compile/core/Compilation.java)
- [fullscreen.vert](file://common/src/backend/resources/assets/flywheel/flywheel/internal/fullscreen.vert)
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
本文件系统性梳理 Flywheel 中使用的 GLSL 基础与工程化实践，涵盖：
- GLSL 版本与扩展管理
- 着色器源文件的组织结构与 #include 机制
- 变量、函数与控制流等语法要点（结合内置类型与常用运算）
- 编译流程与错误处理
- 常见编程模式与最佳实践示例路径

## 项目结构
Flywheel 将 GLSL 源码以资源形式组织在 assets 目录下，并通过 Java 侧的加载与编译管线进行解析、合并与编译。关键目录与职责：
- 资源目录：assets/flywheel/flywheel/internal/* 存放 .glsl/.vert/.frag/.comp 等着色器与头文件
- 加载与解析：ShaderSources、SourceFile、Import、SourceComponent 负责发现、解析与合并
- 编译与链接：Compilation 负责拼接最终源码、注入版本/扩展/宏定义并调用 OpenGL 编译
- 错误与定位：LoadError、Span 提供结构化错误信息与代码片段定位

```mermaid
graph TB
subgraph "资源层"
A["assets/flywheel/flywheel/internal/*.glsl<br/>*.vert/*.frag/*.comp"]
end
subgraph "加载与解析"
B["ShaderSources"]
C["SourceFile"]
D["Import"]
E["SourceComponent"]
end
subgraph "编译与输出"
F["Compilation"]
G["OpenGL 着色器对象"]
end
A --> B --> C --> D
C --> E
E --> F --> G
```

图表来源
- [ShaderSources.java:23-41](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/ShaderSources.java#L23-L41)
- [SourceFile.java:28-92](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/SourceFile.java#L28-L92)
- [Import.java:10-31](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/Import.java#L10-L31)
- [Compilation.java:54-92](file://common/src/backend/java/dev/engine_room/flywheel/backend/compile/core/Compilation.java#L54-L92)

章节来源
- [ShaderSources.java:23-123](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/ShaderSources.java#L23-L123)
- [SourceFile.java:28-173](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/SourceFile.java#L28-L173)
- [Import.java:10-31](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/Import.java#L10-L31)
- [Compilation.java:38-96](file://common/src/backend/java/dev/engine_room/flywheel/backend/compile/core/Compilation.java#L38-L96)

## 核心组件
- GlslVersion：枚举所有支持的 GLSL 版本，用于生成 #version 指令
- ShaderSources：扫描资源目录，构建着色器源缓存，支持递归加载与去重
- SourceFile：表示单个着色器文件，解析 #include，生成最终合并后的源码
- Import：正则匹配 #include 指令，记录引用位置与目标文件
- SourceComponent：统一抽象，允许不同组件（如 SourceFile）被追加到最终源码
- LoadResult/LoadError：加载结果与错误类型封装，支持嵌套错误与堆栈追踪
- Span：源码片段定位，用于错误高亮与行号映射

章节来源
- [GlslVersion.java:3-25](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/GlslVersion.java#L3-L25)
- [ShaderSources.java:23-123](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/ShaderSources.java#L23-L123)
- [SourceFile.java:28-173](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/SourceFile.java#L28-L173)
- [Import.java:10-31](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/Import.java#L10-L31)
- [SourceComponent.java:5-11](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/SourceComponent.java#L5-L11)
- [LoadResult.java:5-22](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/LoadResult.java#L5-L22)
- [LoadError.java:15-82](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/LoadError.java#L15-L82)
- [Span.java:15-130](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/span/Span.java#L15-L130)

## 架构总览
下图展示从资源发现到最终 OpenGL 着色器对象的完整流程，包括 include 解析、循环依赖检测、错误聚合与编译输出。

```mermaid
sequenceDiagram
participant RM as "资源管理器"
participant SS as "ShaderSources"
participant SF as "SourceFile"
participant IM as "Import"
participant COMP as "Compilation"
participant GL as "OpenGL"
RM-->>SS : 列出 flywheel 下的着色器资源
SS->>SS : 根级加载与去重
SS->>SF : 解析每个源文件
SF->>IM : 解析 #include 指令
IM-->>SF : 返回导入列表
SF->>SF : 合并最终源码
SS-->>COMP : 提供 SourceComponent
COMP->>COMP : 写入 #version / #extension / #define
COMP->>GL : glShaderSource + glCompileShader
GL-->>COMP : 信息日志/失败原因
COMP-->>SS : 成功或失败结果
```

图表来源
- [ShaderSources.java:29-41](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/ShaderSources.java#L29-L41)
- [SourceFile.java:54-92](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/SourceFile.java#L54-L92)
- [Import.java:17-30](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/Import.java#L17-L30)
- [Compilation.java:54-92](file://common/src/backend/java/dev/engine_room/flywheel/backend/compile/core/Compilation.java#L54-L92)

## 详细组件分析

### 组件A：GLSL 版本与扩展管理
- 通过 GlslVersion 枚举选择目标 GLSL 版本，并在 Compilation 中生成 #version 指令
- 支持启用或要求扩展（#extension ... : enable|require），便于跨平台能力探测
- define 宏可用于条件编译与特性开关

```mermaid
flowchart TD
Start(["开始"]) --> ChooseVer["选择 GlslVersion"]
ChooseVer --> WriteVer["写入 #version 指令"]
WriteVer --> ExtCheck{"是否需要扩展?"}
ExtCheck --> |是| EnableExt["写入 #extension : enable/require"]
ExtCheck --> |否| SkipExt["跳过扩展"]
EnableExt --> DefineMacros["写入 #define 宏"]
SkipExt --> DefineMacros
DefineMacros --> End(["结束"])
```

图表来源
- [GlslVersion.java:3-25](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/GlslVersion.java#L3-L25)
- [Compilation.java:54-84](file://common/src/backend/java/dev/engine_room/flywheel/backend/compile/core/Compilation.java#L54-L84)

章节来源
- [GlslVersion.java:3-25](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/GlslVersion.java#L3-L25)
- [Compilation.java:54-84](file://common/src/backend/java/dev/engine_room/flywheel/backend/compile/core/Compilation.java#L54-L84)

### 组件B：着色器源文件组织与 #include
- ShaderSources 扫描 flywheel 命名空间下的着色器资源，建立缓存
- SourceFile.parse 解析 #include，收集导入列表，生成最终源码字符串
- Import 使用正则匹配 #include "..." 指令，记录 span 以便错误定位
- 支持递归加载与循环依赖检测，避免重复包含

```mermaid
classDiagram
class ShaderSources {
+find(location) LoadResult
+get(location) SourceFile
-isShader(loc) bool
}
class SourceFile {
+name Identifier
+source SourceLines
+imports ImmutableList~Import~
+included SourceFile[]
+finalSource String
+parse(sourceFinder, name, string) LoadResult
+source() String
}
class Import {
+self Span
+file Span
+parseImports(source) ImmutableList~Import~
}
class SourceComponent {
<<interface>>
+included() Collection~SourceComponent~
+source() String
+name() String
}
ShaderSources --> SourceFile : "解析/缓存"
SourceFile --> Import : "解析 #include"
SourceFile ..|> SourceComponent
```

图表来源
- [ShaderSources.java:23-123](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/ShaderSources.java#L23-L123)
- [SourceFile.java:28-173](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/SourceFile.java#L28-L173)
- [Import.java:10-31](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/Import.java#L10-L31)
- [SourceComponent.java:5-11](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/SourceComponent.java#L5-L11)

章节来源
- [ShaderSources.java:23-123](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/ShaderSources.java#L23-L123)
- [SourceFile.java:28-173](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/SourceFile.java#L28-L173)
- [Import.java:10-31](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/Import.java#L10-L31)

### 组件C：编译流程与错误处理
- Compilation 负责拼接最终源码，写入版本、扩展与宏，然后调用 OpenGL 编译
- 成功时返回着色器对象；失败时返回包含信息日志与源码的失败结果
- LoadError 提供多种错误类型（循环依赖、IO 错误、资源缺失、格式错误），并支持嵌套错误与行号定位

```mermaid
sequenceDiagram
participant C as "Compilation"
participant O as "OpenGL"
C->>O : glShaderSource(handle, source)
C->>O : glCompileShader(handle)
O-->>C : 信息日志
alt 编译成功
C-->>C : 返回成功结果
else 编译失败
C-->>C : 返回失败结果(含日志/源码)
end
```

图表来源
- [Compilation.java:38-52](file://common/src/backend/java/dev/engine_room/flywheel/backend/compile/core/Compilation.java#L38-L52)
- [LoadError.java:15-82](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/LoadError.java#L15-L82)

章节来源
- [Compilation.java:38-96](file://common/src/backend/java/dev/engine_room/flywheel/backend/compile/core/Compilation.java#L38-L96)
- [LoadError.java:15-82](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/LoadError.java#L15-L82)

### 组件D：GLSL 语法与内置函数（概念性说明）
- 数据类型：标量（int、float、bool）、向量（vec2/3/4、ivec2/3/4、bvec2/3/4）、矩阵（mat2/3/4）
- 变量声明：uniform、attribute（旧版）/vertex input（新版）、varying（旧版）/fragment input（新版）、const、in/out/inout
- 函数定义：返回值类型+函数名+参数列表，支持重载与内联优化
- 控制流：if/else、for、while、do/while、switch、break、continue、return
- 内置运算：向量点积/叉积、矩阵乘法、clamp、mix、smoothstep、纹理采样等
- 注意：具体可用内置函数取决于所选 GLSL 版本与启用的扩展

[本节为概念性说明，不直接分析具体文件]

### 组件E：着色器示例与最佳实践
- 全屏三角形顶点着色器示例路径：fullscreen.vert
- 建议实践：
  - 将通用数学与常量放入 .glsl 头文件，通过 #include 复用
  - 使用 uniform 块组织帧/场景/材质相关数据
  - 尽量使用 vec3/vec4 计算，避免逐像素分支
  - 利用 #define 做功能开关，减少运行时分支

章节来源
- [fullscreen.vert:1-4](file://common/src/backend/resources/assets/flywheel/flywheel/internal/fullscreen.vert#L1-L4)

## 依赖关系分析
- ShaderSources 依赖资源管理器与 SourceFile/Import 完成加载与解析
- SourceFile 依赖 Import 解析 include，依赖 Span 进行错误定位
- Compilation 依赖 GlslVersion 与 SourceComponent 生成最终源码并调用 OpenGL
- LoadError 与 Span 贯穿错误报告与调试体验

```mermaid
graph LR
SS["ShaderSources"] --> SF["SourceFile"]
SF --> IM["Import"]
SF --> SP["Span"]
SC["SourceComponent"] --> SF
CV["GlslVersion"] --> CP["Compilation"]
SC --> CP
CP --> GL["OpenGL"]
```

图表来源
- [ShaderSources.java:23-123](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/ShaderSources.java#L23-L123)
- [SourceFile.java:28-173](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/SourceFile.java#L28-L173)
- [Import.java:10-31](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/Import.java#L10-L31)
- [Span.java:15-130](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/span/Span.java#L15-L130)
- [GlslVersion.java:3-25](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/GlslVersion.java#L3-L25)
- [Compilation.java:54-92](file://common/src/backend/java/dev/engine_room/flywheel/backend/compile/core/Compilation.java#L54-L92)

章节来源
- [ShaderSources.java:23-123](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/ShaderSources.java#L23-L123)
- [SourceFile.java:28-173](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/SourceFile.java#L28-L173)
- [Import.java:10-31](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/Import.java#L10-L31)
- [Span.java:15-130](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/span/Span.java#L15-L130)
- [GlslVersion.java:3-25](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/GlslVersion.java#L3-L25)
- [Compilation.java:54-92](file://common/src/backend/java/dev/engine_room/flywheel/backend/compile/core/Compilation.java#L54-L92)

## 性能考虑
- 资源加载阶段一次性扫描与缓存，避免重复 IO
- Include 解析采用去重与循环检测，降低重复编译开销
- 使用统一 SourceComponent 接口，便于增量更新与组合
- 编译前预写 #version/#extension/#define，减少运行时分支与状态切换

[本节为通用指导，不直接分析具体文件]

## 故障排查指南
常见问题与定位方法：
- 循环依赖：LoadError.CircularDependency 会打印依赖链，检查 include 环
- 资源未找到：LoadError.ResourceError/IOError 提示缺失文件或 IO 异常
- 包含指令格式错误：LoadError.MalformedInclude 指出 #include 语法问题
- 编译失败：Compilation 返回失败结果，查看 infoLog 与生成的源码定位错误行

```mermaid
flowchart TD
A["加载/编译开始"] --> B{"是否遇到错误?"}
B --> |否| C["继续执行"]
B --> |是| D["根据错误类型分类"]
D --> E["CircularDependency -> 检查 include 环"]
D --> F["ResourceError/IOError -> 检查资源路径/权限"]
D --> G["MalformedInclude -> 修正 #include 语法"]
D --> H["编译失败 -> 查看 infoLog 与源码"]
E --> I["修复后重试"]
F --> I
G --> I
H --> I
```

图表来源
- [LoadError.java:15-82](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/LoadError.java#L15-L82)
- [Compilation.java:38-52](file://common/src/backend/java/dev/engine_room/flywheel/backend/compile/core/Compilation.java#L38-L52)

章节来源
- [LoadError.java:15-82](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/LoadError.java#L15-L82)
- [Compilation.java:38-52](file://common/src/backend/java/dev/engine_room/flywheel/backend/compile/core/Compilation.java#L38-L52)

## 结论
Flywheel 的 GLSL 体系以“资源化 + 解析合并 + 统一编译”为核心，借助 GlslVersion、Import、SourceFile、Compilation 等组件实现可维护、可扩展且易于调试的着色器工程化方案。遵循本文的结构与最佳实践，可在保证性能的同时提升开发效率与错误定位能力。

[本节为总结性内容，不直接分析具体文件]

## 附录
- 示例着色器路径参考：
  - fullscreen.vert：全屏三角形顶点着色器
- 常用头文件与模块（按用途归类）：
  - uniforms/*.glsl：统一变量定义
  - material.glsl：材质相关常量与函数
  - common.vert/common.frag：通用输入输出与工具函数
  - indirect/*：间接渲染相关着色器与工具

[本节为索引性内容，不直接分析具体文件]