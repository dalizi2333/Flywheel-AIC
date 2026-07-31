# GLSL 代码生成

<cite>
**本文引用的文件**   
- [GlslBuilder.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/generate/GlslBuilder.java)
- [GlslExpr.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/generate/GlslExpr.java)
- [FnSignature.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/generate/FnSignature.java)
- [GlslFn.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/generate/GlslFn.java)
- [GlslBlock.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/generate/GlslBlock.java)
- [GlslStmt.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/generate/GlslStmt.java)
- [GlslSwitch.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/generate/GlslSwitch.java)
- [BinOp.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/generate/BinOp.java)
- [UberShaderComponent.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/compile/component/UberShaderComponent.java)
- [StringSubstitutionComponent.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/compile/component/StringSubstitutionComponent.java)
- [SourceComponent.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/SourceComponent.java)
- [ShaderSources.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/ShaderSources.java)
- [SourceFile.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/SourceFile.java)
- [IndirectPrograms.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/compile/IndirectPrograms.java)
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
本文件系统性梳理 Flywheel 后端中的 GLSL 代码生成子系统，重点围绕以下主题展开：
- GlslBuilder 的构建器模式：如何以声明式方式组合语句、表达式与函数。
- GlslExpr 表达式树：二元运算、函数调用、变量访问、成员访问与 swizzle 等。
- FnSignature 函数签名：参数类型、返回值与重载支持。
- 模板机制：条件编译、宏替换与版本适配（含扩展名选择）。
- 着色器组件模块化：UberShaderComponent 的动态拼接与字符串替换。
- 代码生成示例、调试技巧与性能优化建议。

## 项目结构
GLSL 代码生成位于 backend/glsl/generate 包内，配合 compile/component 下的 SourceComponent 体系完成着色器源码的组装与替换；ShaderSources/SourceFile 负责资源加载与 include 处理；IndirectPrograms 提供基于版本的扩展启用策略。

```mermaid
graph TB
subgraph "代码生成"
GB["GlslBuilder"] --> GFN["GlslFn"]
GB --> GBLK["GlslBlock"]
GBLK --> GSTMT["GlslStmt"]
GBLK --> GSW["GlslSwitch"]
GE["GlslExpr"] --> BINOP["BinOp"]
end
subgraph "组件系统"
SC["SourceComponent"]
SSC["StringSubstitutionComponent"]
USC["UberShaderComponent"]
end
subgraph "资源与加载"
SS["ShaderSources"]
SF["SourceFile"]
end
GB --> GFN
GFN --> GBLK
GBLK --> GSTMT
GBLK --> GSW
GE --> BINOP
USC --> SSC
USC --> GB
SSC --> SC
SS --> SF
```

图表来源 
- [GlslBuilder.java:1-98](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/generate/GlslBuilder.java#L1-L98)
- [GlslFn.java:1-34](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/generate/GlslFn.java#L1-L34)
- [GlslBlock.java:1-43](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/generate/GlslBlock.java#L1-L43)
- [GlslStmt.java:1-43](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/generate/GlslStmt.java#L1-L43)
- [GlslSwitch.java:1-68](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/generate/GlslSwitch.java#L1-L68)
- [GlslExpr.java:1-189](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/generate/GlslExpr.java#L1-L189)
- [BinOp.java:1-18](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/generate/BinOp.java#L1-L18)
- [UberShaderComponent.java:1-171](file://common/src/backend/java/dev/engine_room/flywheel/backend/compile/component/UberShaderComponent.java#L1-L171)
- [StringSubstitutionComponent.java:1-53](file://common/src/backend/java/dev/engine_room/flywheel/backend/compile/component/StringSubstitutionComponent.java#L1-L53)
- [SourceComponent.java:1-12](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/SourceComponent.java#L1-L12)
- [ShaderSources.java:1-123](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/ShaderSources.java#L1-L123)
- [SourceFile.java:1-173](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/SourceFile.java#L1-L173)

章节来源
- [GlslBuilder.java:1-98](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/generate/GlslBuilder.java#L1-L98)
- [GlslExpr.java:1-189](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/generate/GlslExpr.java#L1-L189)
- [FnSignature.java:1-83](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/generate/FnSignature.java#L1-L83)
- [UberShaderComponent.java:1-171](file://common/src/backend/java/dev/engine_room/flywheel/backend/compile/component/UberShaderComponent.java#L1-L171)
- [ShaderSources.java:1-123](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/ShaderSources.java#L1-L123)
- [SourceFile.java:1-173](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/SourceFile.java#L1-L173)

## 核心组件
- GlslBuilder：声明式构建 GLSL 源码，支持 define/undef、struct/uniform/uniformBlock/function、空白行与原始文本插入，最终通过 prettyPrint 串联输出。
- GlslExpr：表达式抽象，包含变量、字面量、函数调用、swizzle、成员访问、clamp 以及二元运算（借助 BinOp），并提供便捷工厂方法。
- FnSignature：函数签名记录，支持返回类型、名称、参数列表，可生成完整声明或仅签名字符串，并辅助生成参数表达式集合。
- GlslFn：函数声明体，绑定 FnSignature 与 GlslBlock 主体，统一缩进输出。
- GlslBlock/GlslStmt：语句块与语句抽象，支持 eval/ret/break/continue/raw 等常用语句。
- GlslSwitch：switch 控制流，支持 intCase/uintCase/defaultCase。
- UberShaderComponent：动态拼接“uber shader”适配器，按 switchArg 分支选择不同材料实现，并通过 StringSubstitutionComponent 重映射函数名。
- StringSubstitutionComponent：对源文本进行键值替换，用于将同名函数重命名为带索引后缀的版本。
- ShaderSources/SourceFile：资源发现、include 解析与最终源码生成，支持循环依赖检测与错误定位。
- IndirectPrograms：根据 GlslVersion 决定启用的扩展集，体现版本适配策略。

章节来源
- [GlslBuilder.java:1-98](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/generate/GlslBuilder.java#L1-L98)
- [GlslExpr.java:1-189](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/generate/GlslExpr.java#L1-L189)
- [FnSignature.java:1-83](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/generate/FnSignature.java#L1-L83)
- [GlslFn.java:1-34](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/generate/GlslFn.java#L1-L34)
- [GlslBlock.java:1-43](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/generate/GlslBlock.java#L1-L43)
- [GlslStmt.java:1-43](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/generate/GlslStmt.java#L1-L43)
- [GlslSwitch.java:1-68](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/generate/GlslSwitch.java#L1-L68)
- [UberShaderComponent.java:1-171](file://common/src/backend/java/dev/engine_room/flywheel/backend/compile/component/UberShaderComponent.java#L1-L171)
- [StringSubstitutionComponent.java:1-53](file://common/src/backend/java/dev/engine_room/flywheel/backend/compile/component/StringSubstitutionComponent.java#L1-L53)
- [ShaderSources.java:1-123](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/ShaderSources.java#L1-L123)
- [SourceFile.java:1-173](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/SourceFile.java#L1-L173)
- [IndirectPrograms.java:48-88](file://common/src/backend/java/dev/engine_room/flywheel/backend/compile/IndirectPrograms.java#L48-L88)

## 架构总览
下图展示从资源加载到 uber shader 生成的关键路径：ShaderSources 发现并解析 SourceFile，UberShaderComponent 基于 Switch 分支与字符串替换生成多材料适配层，最终由 GlslBuilder 输出完整 GLSL。

```mermaid
sequenceDiagram
participant Loader as "ShaderSources"
participant File as "SourceFile"
participant Uber as "UberShaderComponent"
participant Subst as "StringSubstitutionComponent"
participant Builder as "GlslBuilder"
Loader->>Loader : 扫描 flywheel 资源
Loader->>File : parse(imports, source)
File-->>Loader : 最终源码 + included
Uber->>Uber : 为每个适配函数生成 switch 分支
Uber->>Subst : 创建替换映射并重命名函数
Subst-->>Uber : 替换后的源码片段
Uber->>Builder : 添加 function/blankLine
Builder-->>Uber : build() 输出 GLSL
```

图表来源 
- [ShaderSources.java:23-123](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/ShaderSources.java#L23-L123)
- [SourceFile.java:54-92](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/SourceFile.java#L54-L92)
- [UberShaderComponent.java:52-103](file://common/src/backend/java/dev/engine_room/flywheel/backend/compile/component/UberShaderComponent.java#L52-L103)
- [StringSubstitutionComponent.java:33-41](file://common/src/backend/java/dev/engine_room/flywheel/backend/compile/component/StringSubstitutionComponent.java#L33-L41)
- [GlslBuilder.java:51-55](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/generate/GlslBuilder.java#L51-L55)

## 详细组件分析

### GlslBuilder 构建器模式
- 设计要点
  - 通过 add/define/undef/struct/uniform/uniformBlock/function 等方法逐步累积 Declaration。
  - build() 将所有 Declaration.prettyPrint() 用换行连接，形成最终 GLSL。
  - 提供 Raw/Separators/Define/Undef 等内置声明类型，便于灵活插入。
- 复杂度与性能
  - 追加操作 O(1)，build 时线性遍历并拼接，整体 O(N)。
- 使用建议
  - 优先使用 typed builder 方法而非 raw，保证一致性与可读性。
  - 需要精确控制格式时再使用 _raw。

章节来源
- [GlslBuilder.java:1-98](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/generate/GlslBuilder.java#L1-L98)

### GlslExpr 表达式树
- 设计要点
  - 接口统一 prettyPrint，内部以 record 表达变量、字面量、函数调用、swizzle、成员访问、clamp 与二元运算。
  - 提供便捷 API：variable/call/cast/swizzle/access/div/sub/rsh/and/xor/clamp 等。
  - Binary 使用 BinOp 枚举表示运算符，确保输出一致性。
- 复杂度与性能
  - prettyPrint 递归遍历表达式树，时间复杂度与节点数线性相关。
- 使用建议
  - 大量常量字面量建议使用 intLiteral/floatLiteral 等工厂方法，避免手动拼接。
  - 复杂表达式尽量保持链式调用清晰，必要时拆分为中间变量。

```mermaid
classDiagram
class GlslExpr {
<<interface>>
+prettyPrint() String
+callFunction(name) FunctionCall
+cast(name) FunctionCall
+swizzle(selection) Swizzle
+access(member) Access
+div(v) GlslExpr
+sub(v) GlslExpr
+rsh(by) GlslExpr
+and(mask) GlslExpr
+xor(mask) GlslExpr
+clamp(from,to) GlslExpr
}
class Variable
class FunctionCall
class FunctionCall0
class Swizzle
class Access
class Clamp
class Binary
class RawLiteral
class BinOp {
+op String
}
GlslExpr <|.. Variable
GlslExpr <|.. FunctionCall
GlslExpr <|.. FunctionCall0
GlslExpr <|.. Swizzle
GlslExpr <|.. Access
GlslExpr <|.. Clamp
GlslExpr <|.. Binary
Binary --> BinOp : "使用运算符"
```

图表来源 
- [GlslExpr.java:10-189](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/generate/GlslExpr.java#L10-L189)
- [BinOp.java:1-18](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/generate/BinOp.java#L1-L18)

章节来源
- [GlslExpr.java:1-189](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/generate/GlslExpr.java#L1-L189)
- [BinOp.java:1-18](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/generate/BinOp.java#L1-L18)

### FnSignature 函数签名
- 设计要点
  - 记录返回类型、函数名与参数列表（类型+名称），支持 isVoid/fullDeclaration/signatureDeclaration。
  - createArgExpressions 可将参数转换为 GlslExpr.variable，便于在 Uber 适配器中构造调用。
  - Builder 强制 returnType/name 必填，保障完整性。
- 使用建议
  - 重载场景可通过不同参数类型/数量区分；Uber 适配器通过重命名函数名实现多实现切换。

章节来源
- [FnSignature.java:1-83](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/generate/FnSignature.java#L1-L83)

### GlslFn/GlslBlock/GlslStmt/GlslSwitch
- GlslFn：绑定 FnSignature 与 GlslBlock，统一缩进输出函数体。
- GlslBlock：语句容器，提供 eval/ret/breakStmt/raw 等便捷方法。
- GlslStmt：语句抽象，内置 BREAK/CONTINUE/RETURN 及 eval/ret/raw 工厂。
- GlslSwitch：生成 switch(on){ case ...; default:... } 结构，支持 intCase/uintCase/defaultCase。

```mermaid
flowchart TD
Start(["开始"]) --> NewFn["创建 GlslFn<br/>设置 signature/body"]
NewFn --> BuildBody["构建 GlslBlock"]
BuildBody --> AddStmt["添加语句<br/>eval/ret/break/raw"]
AddStmt --> MaybeSwitch{"是否需要分支?"}
MaybeSwitch --> |是| CreateSwitch["创建 GlslSwitch<br/>on(expr)"]
CreateSwitch --> AddCases["添加 uintCase/intCase"]
AddCases --> DefaultCase{"是否默认分支?"}
DefaultCase --> |是| SetDefault["设置 defaultCase"]
DefaultCase --> |否| EndBody["结束 body"]
SetDefault --> EndBody
MaybeSwitch --> |否| EndBody
EndBody --> Print["prettyPrint 输出"]
Print --> End(["结束"])
```

图表来源 
- [GlslFn.java:1-34](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/generate/GlslFn.java#L1-L34)
- [GlslBlock.java:1-43](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/generate/GlslBlock.java#L1-L43)
- [GlslStmt.java:1-43](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/generate/GlslStmt.java#L1-L43)
- [GlslSwitch.java:1-68](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/generate/GlslSwitch.java#L1-L68)

章节来源
- [GlslFn.java:1-34](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/generate/GlslFn.java#L1-L34)
- [GlslBlock.java:1-43](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/generate/GlslBlock.java#L1-L43)
- [GlslStmt.java:1-43](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/generate/GlslStmt.java#L1-L43)
- [GlslSwitch.java:1-68](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/generate/GlslSwitch.java#L1-L68)

### UberShaderComponent 动态拼接
- 设计要点
  - 接收一组 materialSources（资源位置）与要适配的函数签名列表。
  - 为每个材料源创建 StringSubstitutionComponent，将同名函数重命名为带索引后缀的形式。
  - 生成一个统一的适配器函数，内部以 switch(switchArg) 分支调用对应材料的实现；void 函数执行后 break，非 void 函数直接 return。
  - 若为非 void 且未提供默认返回值，构建阶段抛出异常，确保安全性。
- 数据流
  - 输入：switchArg、AdaptedFn 列表、materialSources。
  - 处理：为每个材料生成替换映射 -> 生成 switch 分支 -> 生成适配器函数。
  - 输出：完整的 GLSL 函数片段。

```mermaid
sequenceDiagram
participant B as "UberShaderComponent.Builder"
participant S as "ShaderSources"
participant U as "UberShaderComponent"
participant C as "StringSubstitutionComponent"
participant G as "GlslBuilder"
B->>B : adapt(FnSignature) x N
B->>B : switchOn(expr)
B->>S : get(ResourceLocation)
S-->>B : SourceFile
B->>C : new(StringSubstitutionComponent, map)
C-->>B : remapFnName/replaces
B->>U : build()
U->>G : function().signature().body(...)
U->>U : generateAdapter(body, adaptedFunction)
U->>G : blankLine()
G-->>U : build()
U-->>B : 生成 GLSL 片段
```

图表来源 
- [UberShaderComponent.java:37-156](file://common/src/backend/java/dev/engine_room/flywheel/backend/compile/component/UberShaderComponent.java#L37-L156)
- [StringSubstitutionComponent.java:18-41](file://common/src/backend/java/dev/engine_room/flywheel/backend/compile/component/StringSubstitutionComponent.java#L18-L41)
- [GlslBuilder.java:51-55](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/generate/GlslBuilder.java#L51-L55)

章节来源
- [UberShaderComponent.java:1-171](file://common/src/backend/java/dev/engine_room/flywheel/backend/compile/component/UberShaderComponent.java#L1-L171)
- [StringSubstitutionComponent.java:1-53](file://common/src/backend/java/dev/engine_room/flywheel/backend/compile/component/StringSubstitutionComponent.java#L1-L53)

### 模板机制：条件编译、宏替换与版本适配
- 宏与条件编译
  - GlslBuilder 提供 define/undef，可在生成阶段注入 #define/#undef，驱动后续 GLSL 的条件分支。
- 字符串替换
  - StringSubstitutionComponent 对已加载的 SourceFile 源码进行键值替换，常用于函数名重命名与片段注入。
- 版本适配
  - IndirectPrograms 根据 GlslVersion 计算所需扩展集，体现运行时版本驱动的模板选择。

章节来源
- [GlslBuilder.java:10-16](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/generate/GlslBuilder.java#L10-L16)
- [StringSubstitutionComponent.java:33-41](file://common/src/backend/java/dev/engine_room/flywheel/backend/compile/component/StringSubstitutionComponent.java#L33-L41)
- [IndirectPrograms.java:55-83](file://common/src/backend/java/dev/engine_room/flywheel/backend/compile/IndirectPrograms.java#L55-L83)

### 着色器组件的模块化设计
- SourceComponent 作为统一抽象，定义 name/included/source 三要素。
- SourceFile 实现资源解析与 include 合并，提供 finalSource。
- StringSubstitutionComponent 包装任意 SourceComponent，进行文本级变换。
- UberShaderComponent 组合多个材料源与适配函数，生成运行时可分派的 uber 函数。

```mermaid
classDiagram
class SourceComponent {
<<interface>>
+included() Collection
+source() String
+name() String
}
class SourceFile {
+name ResourceLocation
+source SourceLines
+imports ImmutableList
+included List
+finalSource String
}
class StringSubstitutionComponent {
-source SourceComponent
-replacements Map
-sourceString String
+remapFnName(name) String
+replaces(name) Boolean
}
class UberShaderComponent {
-name ResourceLocation
-switchArg GlslExpr
-functionsToAdapt List
-adaptedComponents List
+builder(name) Builder
+source() String
}
SourceComponent <|.. SourceFile
SourceComponent <|.. StringSubstitutionComponent
SourceComponent <|.. UberShaderComponent
StringSubstitutionComponent --> SourceComponent : "包装"
UberShaderComponent --> StringSubstitutionComponent : "组合"
```

图表来源 
- [SourceComponent.java:1-12](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/SourceComponent.java#L1-L12)
- [SourceFile.java:28-107](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/SourceFile.java#L28-L107)
- [StringSubstitutionComponent.java:9-53](file://common/src/backend/java/dev/engine_room/flywheel/backend/compile/component/StringSubstitutionComponent.java#L9-L53)
- [UberShaderComponent.java:24-64](file://common/src/backend/java/dev/engine_room/flywheel/backend/compile/component/UberShaderComponent.java#L24-L64)

章节来源
- [SourceComponent.java:1-12](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/SourceComponent.java#L1-L12)
- [SourceFile.java:1-173](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/SourceFile.java#L1-L173)
- [StringSubstitutionComponent.java:1-53](file://common/src/backend/java/dev/engine_room/flywheel/backend/compile/component/StringSubstitutionComponent.java#L1-L53)
- [UberShaderComponent.java:1-171](file://common/src/backend/java/dev/engine_room/flywheel/backend/compile/component/UberShaderComponent.java#L1-L171)

## 依赖关系分析
- 代码生成层
  - GlslBuilder 依赖 GlslFn/GlslBlock/GlslStmt/GlslSwitch/GlslExpr/BinOp。
  - GlslFn 依赖 FnSignature/GlslBlock。
  - GlslSwitch 依赖 GlslExpr/GlslBlock。
- 组件层
  - UberShaderComponent 依赖 FnSignature/GlslExpr/GlslBlock/GlslSwitch/GlslBuilder 与 StringSubstitutionComponent。
  - StringSubstitutionComponent 依赖 SourceComponent。
- 资源层
  - ShaderSources 依赖 ResourceManager 与 SourceFile。
  - SourceFile 依赖 Import/SourceLines 与 LoadResult/LoadError。

```mermaid
graph LR
GB["GlslBuilder"] --> GFN["GlslFn"]
GB --> GBLK["GlslBlock"]
GBLK --> GSTMT["GlslStmt"]
GBLK --> GSW["GlslSwitch"]
GE["GlslExpr"] --> BINOP["BinOp"]
GFN --> FNSIG["FnSignature"]
USC["UberShaderComponent"] --> SSC["StringSubstitutionComponent"]
USC --> GB
SSC --> SC["SourceComponent"]
SS["ShaderSources"] --> SF["SourceFile"]
```

图表来源 
- [GlslBuilder.java:1-98](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/generate/GlslBuilder.java#L1-L98)
- [GlslFn.java:1-34](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/generate/GlslFn.java#L1-L34)
- [GlslBlock.java:1-43](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/generate/GlslBlock.java#L1-L43)
- [GlslStmt.java:1-43](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/generate/GlslStmt.java#L1-L43)
- [GlslSwitch.java:1-68](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/generate/GlslSwitch.java#L1-L68)
- [GlslExpr.java:1-189](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/generate/GlslExpr.java#L1-L189)
- [BinOp.java:1-18](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/generate/BinOp.java#L1-L18)
- [UberShaderComponent.java:1-171](file://common/src/backend/java/dev/engine_room/flywheel/backend/compile/component/UberShaderComponent.java#L1-L171)
- [StringSubstitutionComponent.java:1-53](file://common/src/backend/java/dev/engine_room/flywheel/backend/compile/component/StringSubstitutionComponent.java#L1-L53)
- [SourceComponent.java:1-12](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/SourceComponent.java#L1-L12)
- [ShaderSources.java:1-123](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/ShaderSources.java#L1-L123)
- [SourceFile.java:1-173](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/SourceFile.java#L1-L173)

章节来源
- [UberShaderComponent.java:1-171](file://common/src/backend/java/dev/engine_room/flywheel/backend/compile/component/UberShaderComponent.java#L1-L171)
- [StringSubstitutionComponent.java:1-53](file://common/src/backend/java/dev/engine_room/flywheel/backend/compile/component/StringSubstitutionComponent.java#L1-L53)
- [ShaderSources.java:1-123](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/ShaderSources.java#L1-L123)
- [SourceFile.java:1-173](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/SourceFile.java#L1-L173)

## 性能考虑
- 表达式树 prettyPrint 递归开销：对于大型表达式，建议拆分中间变量，减少嵌套深度。
- 字符串拼接：GlslBuilder.build 使用流式收集，适合中等规模；超大片段可考虑分段构建与缓存。
- 资源加载：ShaderSources 一次性扫描 flywheel 目录，注意重复 include 的去重逻辑，避免重复 IO。
- Uber 适配器：switch 分支数量与材料源数量线性相关，过多分支可能影响 GPU 分支预测，建议合理分组。
- 版本扩展：按需启用扩展，避免不必要的功能引入导致编译失败或运行期兼容问题。

[本节为通用指导，不直接分析具体文件]

## 故障排查指南
- 循环依赖
  - ShaderSources.SourceFinder 在递归加载时检测栈中包含同一 location 即判定循环依赖，并返回错误信息。
- 包含错误
  - SourceFile.parse 收集所有 include 错误，汇总为 IncludeError，便于定位具体行与原因。
- Uber 适配器缺失默认返回
  - 非 void 函数必须提供 defaultReturn，否则构建阶段抛出异常，提示缺少默认返回值。
- 资源不存在
  - ShaderSources.find 找不到资源时返回 Failure，需检查 ResourceLocation 前缀与命名空间。

章节来源
- [ShaderSources.java:81-95](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/ShaderSources.java#L81-L95)
- [SourceFile.java:86-92](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/SourceFile.java#L86-L92)
- [UberShaderComponent.java:93-100](file://common/src/backend/java/dev/engine_room/flywheel/backend/compile/component/UberShaderComponent.java#L93-L100)
- [ShaderSources.java:48-54](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/ShaderSources.java#L48-L54)

## 结论
该 GLSL 代码生成子系统以声明式构建器为核心，结合表达式树与函数签名，实现了高内聚、低耦合的代码生成流程。通过 SourceComponent 抽象与 UberShaderComponent 的动态拼接，能够灵活组合多材料实现，并以宏与字符串替换实现模板化。配合资源加载与错误诊断，整体具备良好可扩展性与可维护性。

[本节为总结性内容，不直接分析具体文件]

## 附录
- 代码生成示例（步骤说明）
  - 使用 GlslBuilder.function().signature(FnSignature.of(...)).body(...) 构建函数。
  - 在 body 中使用 GlslBlock.eval/ret/breakStmt 组织语句。
  - 复杂分支使用 GlslSwitch.on(expr).uintCase(i, block).defaultCase(block)。
  - 表达式使用 GlslExpr.variable/call/cast/swizzle/access 等工厂方法组合。
  - 通过 UberShaderComponent.builder(name).materialSources(...).adapt(...).switchOn(...).build(sources) 生成 uber 函数。
- 调试技巧
  - 打印 GlslBuilder.build() 结果，核对宏与 include 是否正确。
  - 检查 ShaderSources 日志，确认资源加载与 include 顺序。
  - 针对 Uber 适配器，验证 switchArg 取值与分支覆盖情况。
- 性能优化建议
  - 减少深层表达式嵌套，拆分中间变量。
  - 控制 Uber 分支数量，必要时合并材料组。
  - 复用已构建的 GlslBlock/GlslExpr，避免重复生成。

[本节为补充说明，不直接分析具体文件]