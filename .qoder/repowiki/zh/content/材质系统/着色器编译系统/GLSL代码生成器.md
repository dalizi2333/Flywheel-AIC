# GLSL代码生成器

<cite>
**本文引用的文件**   
- [GlslBuilder.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/generate/GlslBuilder.java)
- [GlslExpr.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/generate/GlslExpr.java)
- [GlslStmt.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/generate/GlslStmt.java)
- [GlslBlock.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/generate/GlslBlock.java)
- [GlslFn.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/generate/GlslFn.java)
- [GlslUniform.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/generate/GlslUniform.java)
- [GlslUniformBlock.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/generate/GlslUniformBlock.java)
- [GlslVertexInput.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/generate/GlslVertexInput.java)
- [GlslStruct.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/generate/GlslStruct.java)
- [GlslSwitch.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/generate/GlslSwitch.java)
- [BinOp.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/generate/BinOp.java)
- [FnSignature.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/generate/FnSignature.java)
- [LayoutInterpreter.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/compile/LayoutInterpreter.java)
- [ElementType.java](file://common/src/api/java/dev/engine_room/flywheel/api/layout/ElementType.java)
- [Layout.java](file://common/src/api/java/dev/engine_room/flywheel/api/layout/Layout.java)
- [LayoutBuilder.java](file://common/src/api/java/dev/engine_room/flywheel/api/layout/LayoutBuilder.java)
- [ScalarElementType.java](file://common/src/api/java/dev/engine_room/flywheel/api/layout/ScalarElementType.java)
- [VectorElementType.java](file://common/src/api/java/dev/engine_room/flywheel/api/layout/VectorElementType.java)
- [MatrixElementType.java](file://common/src/api/java/dev/engine_room/flywheel/api/layout/MatrixElementType.java)
- [FloatRepr.java](file://common/src/api/java/dev/engine_room/flywheel/api/layout/FloatRepr.java)
- [IntegerRepr.java](file://common/src/api/java/dev/engine_room/flywheel/api/layout/IntegerRepr.java)
- [UnsignedIntegerRepr.java](file://common/src/api/java/dev/engine_room/flywheel/api/layout/UnsignedIntegerRepr.java)
- [ValueRepr.java](file://common/src/api/java/dev/engine_room/flywheel/api/layout/ValueRepr.java)
- [ArrayElementType.java](file://common/src/api/java/dev/engine_room/flywheel/api/layout/ArrayElementType.java)
- [ShaderSources.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/ShaderSources.java)
- [SourceComponent.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/SourceComponent.java)
- [SourceFile.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/SourceFile.java)
- [SourceLines.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/SourceLines.java)
- [FlywheelGlslPreprocessor.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/FlywheelGlslPreprocessor.java)
- [GlslVersion.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/GlslVersion.java)
- [LoadResult.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/LoadResult.java)
- [LoadError.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/LoadError.java)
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
本技术文档围绕 Flywheel 的 GLSL 代码生成子系统展开，重点解析声明式 GLSL 代码生成器的设计理念与实现机制。文档深入讲解 GlslBuilder、GlslExpr、GlslStmt 等核心类如何协作构建 GLSL 源码，并详细说明 LayoutInterpreter 的工作原理，包括顶点布局解析、属性映射与数据类型转换。此外，文档涵盖代码生成优化策略、模板系统与代码质量检查，提供自定义代码生成器的开发指南与扩展点说明，并通过实际示例与最佳实践帮助读者快速上手与高效使用。

## 项目结构
GLSL 代码生成相关代码主要位于 backend/glsl/generate 与 backend/compile 两个子包中：
- generate 子包提供声明式的 DSL（领域特定语言）用于构造表达式、语句、函数、统一变量、顶点输入等，最终输出为可编译的 GLSL 文本。
- compile 子包中的 LayoutInterpreter 负责将 API 层定义的顶点布局转换为 GLSL 语义，驱动着色器对顶点属性的读取与类型转换。

```mermaid
graph TB
subgraph "GLSL 生成(DSL)"
A["GlslBuilder"] --> B["GlslExpr"]
A --> C["GlslStmt"]
A --> D["GlslBlock"]
A --> E["GlslFn"]
A --> F["GlslUniform"]
A --> G["GlslUniformBlock"]
A --> H["GlslVertexInput"]
A --> I["GlslStruct"]
A --> J["GlslSwitch"]
A --> K["BinOp"]
A --> L["FnSignature"]
end
subgraph "布局解释"
M["LayoutInterpreter"] --> N["ElementType / ValueRepr"]
M --> O["Layout / LayoutBuilder"]
end
subgraph "源码组织"
P["ShaderSources"] --> Q["SourceComponent"]
P --> R["SourceFile"]
P --> S["SourceLines"]
T["FlywheelGlslPreprocessor"] --> P
U["GlslVersion"] --> P
V["LoadResult / LoadError"] --> P
end
A --> P
M --> P
```

图表来源
- [GlslBuilder.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/generate/GlslBuilder.java)
- [GlslExpr.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/generate/GlslExpr.java)
- [GlslStmt.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/generate/GlslStmt.java)
- [GlslBlock.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/generate/GlslBlock.java)
- [GlslFn.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/generate/GlslFn.java)
- [GlslUniform.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/generate/GlslUniform.java)
- [GlslUniformBlock.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/generate/GlslUniformBlock.java)
- [GlslVertexInput.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/generate/GlslVertexInput.java)
- [GlslStruct.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/generate/GlslStruct.java)
- [GlslSwitch.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/generate/GlslSwitch.java)
- [BinOp.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/generate/BinOp.java)
- [FnSignature.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/glenerate/FnSignature.java)
- [LayoutInterpreter.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/compile/LayoutInterpreter.java)
- [ElementType.java](file://common/src/api/java/dev/engine_room/flywheel/api/layout/ElementType.java)
- [Layout.java](file://common/src/api/java/dev/engine_room/flywheel/api/layout/Layout.java)
- [LayoutBuilder.java](file://common/src/api/java/dev/engine_room/flywheel/api/layout/LayoutBuilder.java)
- [ShaderSources.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/ShaderSources.java)
- [SourceComponent.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/SourceComponent.java)
- [SourceFile.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/SourceFile.java)
- [SourceLines.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/SourceLines.java)
- [FlywheelGlslPreprocessor.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/FlywheelGlslPreprocessor.java)
- [GlslVersion.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/GlslVersion.java)
- [LoadResult.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/LoadResult.java)
- [LoadError.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/LoadError.java)

章节来源
- [GlslBuilder.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/generate/GlslBuilder.java)
- [LayoutInterpreter.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/compile/LayoutInterpreter.java)
- [ShaderSources.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/ShaderSources.java)

## 核心组件
本节聚焦于声明式 GLSL 代码生成的核心抽象与构建器模式。

- GlslBuilder：DSL 入口，提供面向对象的 API 来组合表达式、语句、块、函数、统一变量、顶点输入等，内部维护命名空间、作用域与依赖收集，最终产出结构化源码片段。
- GlslExpr：表达式抽象，封装标量、向量、矩阵、数组访问、二元运算、函数调用等，支持类型推导与隐式转换提示。
- GlslStmt：语句抽象，包含赋值、分支、循环、返回、断言等控制流，以及调试输出与性能探针。
- GlslBlock：语句块容器，管理局部变量与作用域，支持嵌套与缩进格式化。
- GlslFn：函数定义，封装签名、参数、返回值、主体语句与内联策略。
- GlslUniform / GlslUniformBlock：统一变量与统一块声明，支持布局修饰符与打包策略。
- GlslVertexInput：顶点输入描述，绑定布局位置、名称与类型，供渲染管线装配。
- GlslStruct：结构体定义，用于复杂数据组织与内存对齐。
- GlslSwitch：多分支选择结构，便于生成条件分支代码。
- BinOp / FnSignature：二元运算符与函数签名的轻量表示，提升 DSL 可读性与类型安全。

这些组件共同构成“声明式”的代码生成体系：开发者通过高层 API 描述“要什么”，而非“怎么写”，从而降低错误率并提高复用性。

章节来源
- [GlslBuilder.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/generate/GlslBuilder.java)
- [GlslExpr.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/generate/GlslExpr.java)
- [GlslStmt.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/generate/GlslStmt.java)
- [GlslBlock.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/generate/GlslBlock.java)
- [GlslFn.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/generate/GlslFn.java)
- [GlslUniform.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/generate/GlslUniform.java)
- [GlslUniformBlock.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/generate/GlslUniformBlock.java)
- [GlslVertexInput.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/generate/GlslVertexInput.java)
- [GlslStruct.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/generate/GlslStruct.java)
- [GlslSwitch.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/generate/GlslSwitch.java)
- [BinOp.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/generate/BinOp.java)
- [FnSignature.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/generate/FnSignature.java)

## 架构总览
下图展示了从 DSL 构建到源码输出的整体流程，以及布局解释器如何将 API 层布局描述映射到 GLSL 语义。

```mermaid
sequenceDiagram
participant Dev as "开发者"
participant Builder as "GlslBuilder"
participant Expr as "GlslExpr"
participant Stmt as "GlslStmt"
participant Block as "GlslBlock"
participant Sources as "ShaderSources"
participant Preproc as "FlywheelGlslPreprocessor"
participant Version as "GlslVersion"
participant Loader as "LoadResult/LoadError"
Dev->>Builder : 构建表达式/语句/块/函数
Builder->>Expr : 创建表达式节点
Builder->>Stmt : 创建语句节点
Builder->>Block : 组装语句块与作用域
Builder->>Sources : 注册源码片段与依赖
Sources->>Preproc : 预处理(宏/版本/包含)
Preproc-->>Sources : 预处理后的源码
Sources-->>Dev : 可编译的GLSL文本
Note over Preproc,Loader : 版本与加载结果由GlslVersion与LoadResult/LoadError管理
```

图表来源
- [GlslBuilder.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/generate/GlslBuilder.java)
- [GlslExpr.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/generate/GlslExpr.java)
- [GlslStmt.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/generate/GlslStmt.java)
- [GlslBlock.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/generate/GlslBlock.java)
- [ShaderSources.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/ShaderSources.java)
- [FlywheelGlslPreprocessor.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/FlywheelGlslPreprocessor.java)
- [GlslVersion.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/GlslVersion.java)
- [LoadResult.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/LoadResult.java)
- [LoadError.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/LoadError.java)

## 详细组件分析

### GlslBuilder、GlslExpr、GlslStmt 的设计与协作
- 设计目标：以面向对象的方式表达 GLSL 代码结构，避免字符串拼接带来的易错性与不可读性。
- 关键职责：
  - GlslBuilder：协调表达式与语句的创建，维护命名空间与作用域，收集依赖，生成最终源码片段。
  - GlslExpr：封装数值、向量、矩阵、数组访问、二元运算、函数调用等，支持类型推断与转换提示。
  - GlslStmt：封装赋值、分支、循环、返回、断言等控制流，支持调试输出与性能探针。
- 协作方式：
  - 通过 Builder 创建 Expr/Stmt，并将其加入 Block；
  - Block 管理局部变量与作用域，确保变量名不冲突；
  - 最终由 ShaderSources 聚合所有片段，经预处理器处理后输出。

```mermaid
classDiagram
class GlslBuilder {
+createExpr()
+createStmt()
+addBlock(block)
+registerDependency(name)
+generate()
}
class GlslExpr {
+getType()
+toCode(builder)
+implicitCast(targetType)
}
class GlslStmt {
+toCode(builder)
+isControlFlow() bool
}
class GlslBlock {
+add(stmt)
+getLocalVars()
+toCode(builder)
}
GlslBuilder --> GlslExpr : "创建"
GlslBuilder --> GlslStmt : "创建"
GlslBuilder --> GlslBlock : "管理"
GlslBlock --> GlslStmt : "包含"
```

图表来源
- [GlslBuilder.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/generate/GlslBuilder.java)
- [GlslExpr.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/generate/GlslExpr.java)
- [GlslStmt.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/generate/GlslStmt.java)
- [GlslBlock.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/generate/GlslBlock.java)

章节来源
- [GlslBuilder.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/generate/GlslBuilder.java)
- [GlslExpr.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/generate/GlslExpr.java)
- [GlslStmt.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/generate/GlslStmt.java)
- [GlslBlock.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/generate/GlslBlock.java)

### 布局解释器 LayoutInterpreter 工作原理
LayoutInterpreter 负责将 API 层定义的顶点布局（ElementType、ValueRepr、Layout、LayoutBuilder）转换为 GLSL 语义，驱动着色器正确读取与转换顶点属性。

- 顶点布局解析：
  - 遍历 Layout 描述的属性集合，识别标量、向量、矩阵与数组元素类型；
  - 根据 FloatRepr、IntegerRepr、UnsignedIntegerRepr 确定精度与符号；
  - 处理 ArrayElementType 的维度与步长。
- 属性映射：
  - 为每个属性分配布局位置与名称；
  - 生成对应的 in/out 变量声明与布局修饰符；
  - 建立 Java 侧布局与 GLSL 侧类型的映射表。
- 数据类型转换：
  - 在读取顶点数据后，进行必要的类型转换（如整数到浮点、无符号到有符号）；
  - 保证与 GPU 驱动期望的布局一致，避免未定义行为。

```mermaid
flowchart TD
Start(["开始"]) --> ReadLayout["读取API布局(Layout)"]
ReadLayout --> IterateAttrs["遍历属性(ElementType)"]
IterateAttrs --> IdentifyType{"识别类型"}
IdentifyType --> |标量| Scalar["标量类型(FloatRepr/IntegerRepr)"]
IdentifyType --> |向量| Vector["向量类型(VectorElementType)"]
IdentifyType --> |矩阵| Matrix["矩阵类型(MatrixElementType)"]
IdentifyType --> |数组| Array["数组类型(ArrayElementType)"]
Scalar --> MapAttr["映射属性(位置/名称/布局)"]
Vector --> MapAttr
Matrix --> MapAttr
Array --> MapAttr
MapAttr --> ConvertTypes["类型转换(符号/精度/维度)"]
ConvertTypes --> EmitDecl["生成GLSL声明(in/out/布局)"]
EmitDecl --> End(["结束"])
```

图表来源
- [LayoutInterpreter.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/compile/LayoutInterpreter.java)
- [ElementType.java](file://common/src/api/java/dev/engine_room/flywheel/api/layout/ElementType.java)
- [Layout.java](file://common/src/api/java/dev/engine_room/flywheel/api/layout/Layout.java)
- [LayoutBuilder.java](file://common/src/api/java/dev/engine_room/flywheel/api/layout/LayoutBuilder.java)
- [ScalarElementType.java](file://common/src/api/java/dev/engine_room/flywheel/api/layout/ScalarElementType.java)
- [VectorElementType.java](file://common/src/api/java/dev/engine_room/flywheel/api/layout/VectorElementType.java)
- [MatrixElementType.java](file://common/src/api/java/dev/engine_room/flywheel/api/layout/MatrixElementType.java)
- [FloatRepr.java](file://common/src/api/java/dev/engine_room/flywheel/api/layout/FloatRepr.java)
- [IntegerRepr.java](file://common/src/api/java/dev/engine_room/flywheel/api/layout/IntegerRepr.java)
- [UnsignedIntegerRepr.java](file://common/src/api/java/dev/engine_room/flywheel/api/layout/UnsignedIntegerRepr.java)
- [ValueRepr.java](file://common/src/api/java/dev/engine_room/flywheel/api/layout/ValueRepr.java)
- [ArrayElementType.java](file://common/src/api/java/dev/engine_room/flywheel/api/layout/ArrayElementType.java)

章节来源
- [LayoutInterpreter.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/compile/LayoutInterpreter.java)
- [ElementType.java](file://common/src/api/java/dev/engine_room/flywheel/api/layout/ElementType.java)
- [Layout.java](file://common/src/api/java/dev/engine_room/flywheel/api/layout/Layout.java)
- [LayoutBuilder.java](file://common/src/api/java/dev/engine_room/flywheel/api/layout/LayoutBuilder.java)
- [ScalarElementType.java](file://common/src/api/java/dev/engine_room/flywheel/api/layout/ScalarElementType.java)
- [VectorElementType.java](file://common/src/api/java/dev/engine_room/flywheel/api/layout/VectorElementType.java)
- [MatrixElementType.java](file://common/src/api/java/dev/engine_room/flywheel/api/layout/MatrixElementType.java)
- [FloatRepr.java](file://common/src/api/java/dev/engine_room/flywheel/api/layout/FloatRepr.java)
- [IntegerRepr.java](file://common/src/api/java/dev/engine_room/flywheel/api/layout/IntegerRepr.java)
- [UnsignedIntegerRepr.java](file://common/src/api/java/dev/engine_room/flywheel/api/layout/UnsignedIntegerRepr.java)
- [ValueRepr.java](file://common/src/api/java/dev/engine_room/flywheel/api/layout/ValueRepr.java)
- [ArrayElementType.java](file://common/src/api/java/dev/engine_room/flywheel/api/layout/ArrayElementType.java)

### 源码组织与模板系统
- ShaderSources：聚合多个 SourceComponent，管理源码片段的注册、合并与输出顺序。
- SourceComponent：抽象的源码片段接口，允许不同来源（文件、字符串、动态生成）统一接入。
- SourceFile / SourceLines：文件与行级源码封装，便于定位错误与调试。
- FlywheelGlslPreprocessor：预处理阶段，处理宏、版本指令、包含文件等。
- GlslVersion：管理 GLSL 版本与特性开关。
- LoadResult / LoadError：加载结果与错误信息，便于诊断与反馈。

```mermaid
classDiagram
class ShaderSources {
+register(component)
+merge()
+output()
}
class SourceComponent {
+getName()
+getContent()
}
class SourceFile {
+getPath()
+read()
}
class SourceLines {
+getLine(index)
+span()
}
class FlywheelGlslPreprocessor {
+process(source)
+handleIncludes()
+applyVersion(version)
}
class GlslVersion {
+getDirective()
+isSupported()
}
class LoadResult {
+isOk()
+getSource()
}
class LoadError {
+getMessage()
+getSpan()
}
ShaderSources --> SourceComponent : "聚合"
SourceComponent <|-- SourceFile
SourceComponent <|-- SourceLines
ShaderSources --> FlywheelGlslPreprocessor : "预处理"
FlywheelGlslPreprocessor --> GlslVersion : "版本控制"
ShaderSources --> LoadResult : "输出"
ShaderSources --> LoadError : "错误"
```

图表来源
- [ShaderSources.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/ShaderSources.java)
- [SourceComponent.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/SourceComponent.java)
- [SourceFile.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/SourceFile.java)
- [SourceLines.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/SourceLines.java)
- [FlywheelGlslPreprocessor.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/FlywheelGlslPreprocessor.java)
- [GlslVersion.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/GlslVersion.java)
- [LoadResult.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/LoadResult.java)
- [LoadError.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/LoadError.java)

章节来源
- [ShaderSources.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/ShaderSources.java)
- [SourceComponent.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/SourceComponent.java)
- [SourceFile.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/SourceFile.java)
- [SourceLines.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/SourceLines.java)
- [FlywheelGlslPreprocessor.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/FlywheelGlslPreprocessor.java)
- [GlslVersion.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/GlslVersion.java)
- [LoadResult.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/LoadResult.java)
- [LoadError.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/LoadError.java)

### 代码生成优化策略
- 表达式折叠与常量传播：在构建阶段尽可能计算常量表达式，减少运行时开销。
- 死代码消除：移除未被使用的变量与语句，减小源码体积。
- 内联策略：对小函数进行内联，避免调用开销。
- 布局优化：合理排列统一变量与顶点属性，减少填充与对齐开销。
- 缓存与复用：重用已生成的源码片段与中间结果，避免重复计算。

### 代码质量检查
- 语法校验：在生成阶段检查语法合法性，提前发现错误。
- 类型检查：确保表达式与语句的类型一致性，避免隐式转换导致的未定义行为。
- 命名规范：强制命名约定，提升可读性与可维护性。
- 性能探针：插入调试输出与性能统计，便于分析与优化。

### 自定义代码生成器开发指南与扩展点
- 扩展点：
  - 自定义 SourceComponent：实现新的源码片段来源（如外部工具生成）。
  - 自定义 GlslExpr 子类：添加新的表达式类型（如自定义数学函数）。
  - 自定义 GlslStmt 子类：添加新的语句类型（如特定硬件指令）。
  - 自定义 LayoutInterpreter：扩展布局解析逻辑，支持新数据类型或布局规则。
- 开发步骤：
  - 定义新的 DSL 节点（Expr/Stmt/Block）；
  - 在 GlslBuilder 中添加工厂方法；
  - 实现 toCode 方法，输出正确的 GLSL 文本；
  - 集成到 ShaderSources，参与预处理与输出流程；
  - 编写测试用例，验证生成结果的正确性与性能。

### 实际代码生成示例与最佳实践
- 示例：生成顶点着色器的顶点输入与变换
  - 使用 GlslVertexInput 描述顶点属性；
  - 通过 GlslBuilder 创建表达式与语句，完成坐标变换；
  - 输出 GLSL 源码，交由 ShaderSources 聚合与预处理。
- 最佳实践：
  - 优先使用 DSL 而非字符串拼接；
  - 合理划分模块，复用公共片段；
  - 使用 GlslVersion 管理版本兼容性；
  - 利用 LoadResult/LoadError 进行错误诊断；
  - 定期审查生成代码，确保性能与可读性。

章节来源
- [GlslBuilder.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/generate/GlslBuilder.java)
- [GlslExpr.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/generate/GlslExpr.java)
- [GlslStmt.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/generate/GlslStmt.java)
- [GlslVertexInput.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/generate/GlslVertexInput.java)
- [ShaderSources.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/ShaderSources.java)
- [FlywheelGlslPreprocessor.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/FlywheelGlslPreprocessor.java)
- [GlslVersion.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/GlslVersion.java)
- [LoadResult.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/LoadResult.java)
- [LoadError.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/LoadError.java)

## 依赖关系分析
DSL 组件与源码组织之间的依赖关系如下：

```mermaid
graph LR
Builder["GlslBuilder"] --> Expr["GlslExpr"]
Builder --> Stmt["GlslStmt"]
Builder --> Block["GlslBlock"]
Builder --> Sources["ShaderSources"]
Sources --> Component["SourceComponent"]
Component --> File["SourceFile"]
Component --> Lines["SourceLines"]
Sources --> Preproc["FlywheelGlslPreprocessor"]
Preproc --> Version["GlslVersion"]
Sources --> Result["LoadResult"]
Sources --> Error["LoadError"]
```

图表来源
- [GlslBuilder.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/generate/GlslBuilder.java)
- [GlslExpr.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/generate/GlslExpr.java)
- [GlslStmt.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/generate/GlslStmt.java)
- [GlslBlock.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/generate/GlslBlock.java)
- [ShaderSources.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/ShaderSources.java)
- [SourceComponent.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/SourceComponent.java)
- [SourceFile.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/SourceFile.java)
- [SourceLines.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/SourceLines.java)
- [FlywheelGlslPreprocessor.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/FlywheelGlslPreprocessor.java)
- [GlslVersion.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/GlslVersion.java)
- [LoadResult.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/LoadResult.java)
- [LoadError.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/LoadError.java)

章节来源
- [GlslBuilder.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/generate/GlslBuilder.java)
- [ShaderSources.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/ShaderSources.java)

## 性能考量
- 生成阶段优化：减少不必要的对象创建与字符串操作，使用缓冲区复用。
- 源码体积控制：通过死代码消除与内联策略，降低最终源码大小。
- 布局对齐优化：合理排列顶点属性与统一变量，减少填充与跨边界访问。
- 预处理效率：缓存预处理结果，避免重复计算。
- 运行时性能：生成的 GLSL 应避免冗余计算与分支，充分利用 GPU 并行能力。

## 故障排查指南
- 常见问题：
  - 布局不一致：检查 ElementType 与 ValueRepr 的定义是否与 GPU 期望一致；
  - 类型转换错误：确认 FloatRepr、IntegerRepr、UnsignedIntegerRepr 的使用场景；
  - 预处理失败：检查 GlslVersion 与宏定义是否正确；
  - 源码缺失：确认 SourceComponent 是否已正确注册。
- 诊断工具：
  - 使用 LoadError 获取错误信息与源码位置；
  - 启用调试输出，查看生成过程的关键步骤；
  - 对比预期与实际的 GLSL 源码，定位差异。

章节来源
- [LoadError.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/LoadError.java)
- [LoadResult.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/LoadResult.java)
- [FlywheelGlslPreprocessor.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/FlywheelGlslPreprocessor.java)
- [GlslVersion.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/GlslVersion.java)

## 结论
Flywheel 的 GLSL 代码生成器通过声明式 DSL 与布局解释器，实现了高效、可靠且可扩展的 GLSL 源码生成。其核心优势在于：
- 声明式设计降低错误率，提升可读性与可维护性；
- 布局解释器确保顶点属性与数据类型的一致性；
- 模块化架构支持灵活扩展与定制；
- 丰富的优化策略与质量检查保障生成代码的性能与质量。

建议在实际项目中：
- 优先使用 DSL 构建 GLSL 代码；
- 合理划分模块，复用公共片段；
- 利用布局解释器确保数据一致性；
- 定期审查与优化生成代码，确保性能与可读性。

## 附录
- 术语表：
  - DSL：领域特定语言，用于描述 GLSL 代码结构；
  - 布局：顶点属性与统一变量的内存布局描述；
  - 预处理：在编译前对源码进行处理，如宏替换与版本控制；
  - 源码片段：可复用的 GLSL 代码单元。
- 参考文件：
  - 详见“本文引用的文件”列表。