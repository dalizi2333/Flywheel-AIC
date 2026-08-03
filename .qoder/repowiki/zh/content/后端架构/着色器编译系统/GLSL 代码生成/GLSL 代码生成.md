# GLSL 代码生成

<cite>
**本文引用的文件**   
- [GlslBuilder.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/generate/GlslBuilder.java)
- [GlslFn.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/generate/GlslFn.java)
- [GlslStruct.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/generate/GlslStruct.java)
- [GlslUniform.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/generate/GlslUniform.java)
- [GlslUniformBlock.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/generate/GlslUniformBlock.java)
- [GlslVertexInput.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/generate/GlslVertexInput.java)
- [GlslExpr.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/generate/GlslExpr.java)
- [GlslStmt.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/generate/GlslStmt.java)
- [GlslBlock.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/generate/GlslBlock.java)
- [BinOp.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/generate/BinOp.java)
- [FnSignature.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/generate/FnSignature.java)
- [GlslSwitch.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/generate/GlslSwitch.java)
- [ShaderSources.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/ShaderSources.java)
- [SourceComponent.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/SourceComponent.java)
- [LayoutInterpreter.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/compile/LayoutInterpreter.java)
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
本文件面向 Flywheel 后端中的 GLSL 代码生成子系统，系统性阐述基于 Java 的 DSL 如何构建 GLSL 源码。重点覆盖：
- GlslBuilder 的代码构建器模式与流式 API、链式调用设计
- GlslFn 函数生成机制（参数处理、返回值声明、函数体构建）
- GlslStruct 结构体定义系统（字段类型、内存对齐与布局控制）
- GlslUniform 统一变量管理（类型映射、绑定位置、更新策略）
- 代码生成的最佳实践与性能优化技巧

该子系统通过类型安全的 DSL 在编译期构造 GLSL 片段，再由 ShaderSources/SourceComponent 管线组合为最终着色器源码，供后续编译与链接阶段使用。

## 项目结构
GLSL 代码生成相关代码集中在 backend/glsl/generate 包中，围绕“表达式-语句-块-函数-结构体-统一变量”等抽象建模 GLSL 语法树，并通过 Builder 风格 API 进行组装。

```mermaid
graph TB
subgraph "GLSL 生成层"
A["GlslBuilder<br/>构建器/流式API"]
B["GlslExpr<br/>表达式抽象"]
C["GlslStmt<br/>语句抽象"]
D["GlslBlock<br/>代码块"]
E["GlslFn<br/>函数定义"]
F["GlslStruct<br/>结构体定义"]
G["GlslUniform<br/>统一变量"]
H["GlslUniformBlock<br/>统一块"]
I["GlslVertexInput<br/>顶点输入描述"]
J["BinOp/FnSignature/GlslSwitch<br/>辅助模型"]
end
subgraph "资源与装配"
K["ShaderSources<br/>源码集合/装配"]
L["SourceComponent<br/>源码片段接口"]
end
A --> B
A --> C
A --> D
A --> E
A --> F
A --> G
A --> H
A --> I
A --> J
E --> D
F --> D
G --> H
I --> D
K --> L
A --> K
```

图表来源
- [GlslBuilder.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/generate/GlslBuilder.java)
- [GlslExpr.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/generate/GlslExpr.java)
- [GlslStmt.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/generate/GlslStmt.java)
- [GlslBlock.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/generate/GlslBlock.java)
- [GlslFn.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/generate/GlslFn.java)
- [GlslStruct.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/generate/GlslStruct.java)
- [GlslUniform.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/generate/GlslUniform.java)
- [GlslUniformBlock.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/generate/GlslUniformBlock.java)
- [GlslVertexInput.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/generate/GlslVertexInput.java)
- [BinOp.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/generate/BinOp.java)
- [FnSignature.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/generate/FnSignature.java)
- [GlslSwitch.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/generate/GlslSwitch.java)
- [ShaderSources.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/ShaderSources.java)
- [SourceComponent.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/SourceComponent.java)

章节来源
- [GlslBuilder.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/generate/GlslBuilder.java)
- [GlslFn.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/generate/GlslFn.java)
- [GlslStruct.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/generate/GlslStruct.java)
- [GlslUniform.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/generate/GlslUniform.java)
- [GlslUniformBlock.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/generate/GlslUniformBlock.java)
- [GlslVertexInput.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/generate/GlslVertexInput.java)
- [GlslExpr.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/generate/GlslExpr.java)
- [GlslStmt.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/generate/GlslStmt.java)
- [GlslBlock.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/generate/GlslBlock.java)
- [BinOp.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/generate/BinOp.java)
- [FnSignature.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/generate/FnSignature.java)
- [GlslSwitch.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/generate/GlslSwitch.java)
- [ShaderSources.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/ShaderSources.java)
- [SourceComponent.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/SourceComponent.java)

## 核心组件
- GlslBuilder：提供流式 API 与链式调用，用于便捷地创建表达式、语句、块、函数、结构体、统一变量等，并支持将结果注册到 ShaderSources。
- GlslExpr：表达式抽象，承载二元运算、字面量、成员访问、函数调用等语义节点。
- GlslStmt：语句抽象，包含赋值、分支、循环、返回等控制流。
- GlslBlock：代码块，聚合多条语句，作为函数体或作用域容器。
- GlslFn：函数定义，封装签名、参数、返回值与函数体，支持重载与模板化扩展点。
- GlslStruct：结构体定义，描述字段类型、布局与对齐，便于生成 uniform 块或顶点属性。
- GlslUniform：统一变量，负责类型映射、绑定位置与更新策略，配合 UniformBuffer/UniformWriter 完成运行时数据上传。
- GlslUniformBlock：统一块，聚合多个 GlslUniform，生成 layout(binding=...) 的 uniform block。
- GlslVertexInput：顶点输入描述，用于生成 attribute 与布局说明。
- BinOp/FnSignature/GlslSwitch：辅助模型，分别表示二元运算符、函数签名与 switch 语句。

章节来源
- [GlslBuilder.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/generate/GlslBuilder.java)
- [GlslExpr.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/generate/GlslExpr.java)
- [GlslStmt.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/generate/GlslStmt.java)
- [GlslBlock.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/generate/GlslBlock.java)
- [GlslFn.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/generate/GlslFn.java)
- [GlslStruct.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/generate/GlslStruct.java)
- [GlslUniform.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/generate/GlslUniform.java)
- [GlslUniformBlock.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/generate/GlslUniformBlock.java)
- [GlslVertexInput.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/generate/GlslVertexInput.java)
- [BinOp.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/generate/BinOp.java)
- [FnSignature.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/generate/FnSignature.java)
- [GlslSwitch.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/generate/GlslSwitch.java)

## 架构总览
下图展示了从 DSL 构建到源码输出的关键路径：GlslBuilder 驱动各 AST 节点构建，最终由 ShaderSources/SourceComponent 收集并输出 GLSL 文本。

```mermaid
sequenceDiagram
participant Dev as "开发者代码"
participant Builder as "GlslBuilder"
participant AST as "AST节点(Expr/Stmt/Block/Fn/Struct)"
participant Sources as "ShaderSources/SourceComponent"
participant Output as "GLSL源码"
Dev->>Builder : 调用流式API构建节点
Builder->>AST : 创建并配置节点
AST-->>Builder : 返回可组合的节点对象
Builder->>Sources : 注册/追加片段
Sources-->>Output : 拼接/排序/去重后输出GLSL
```

图表来源
- [GlslBuilder.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/generate/GlslBuilder.java)
- [GlslExpr.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/generate/GlslExpr.java)
- [GlslStmt.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/generate/GlslStmt.java)
- [GlslBlock.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/generate/GlslBlock.java)
- [GlslFn.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/generate/GlslFn.java)
- [GlslStruct.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/generate/GlslStruct.java)
- [ShaderSources.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/ShaderSources.java)
- [SourceComponent.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/SourceComponent.java)

## 详细组件分析

### GlslBuilder：构建器模式与流式 API
- 设计要点
  - 以 Builder 模式暴露 fluent API，所有构建方法返回自身或子构建器，形成链式调用。
  - 内部维护 AST 节点工厂与注册表，支持按名称引用与复用片段。
  - 提供便捷方法快速创建常用表达式与语句，降低样板代码。
- 典型用法
  - 创建表达式：字面量、变量、成员访问、函数调用、二元运算等。
  - 构建语句：赋值、if/else、for/while、return、break/continue。
  - 组合块：将语句组织为代码块，作为函数体或局部作用域。
  - 注册片段：将构建好的片段加入 ShaderSources，参与最终源码生成。
- 链式调用优势
  - 可读性高，逻辑紧凑，减少临时变量。
  - 错误定位清晰，构建失败时能回溯到具体调用链。

章节来源
- [GlslBuilder.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/generate/GlslBuilder.java)

### GlslFn：函数生成机制
- 参数处理
  - 通过 FnSignature 描述参数名、类型与限定符（如 const/in/out）。
  - 支持默认值与可变参数扩展点。
- 返回值声明
  - 支持标量、向量、矩阵、结构体与 void 返回。
  - 可在签名中指定精度与布局修饰。
- 函数体构建
  - 使用 GlslBlock 组织语句，支持嵌套作用域。
  - 内置常见控制流与表达式，保证类型安全。
- 重载与模板
  - 通过不同签名实现重载；可扩展模板化生成逻辑。

```mermaid
classDiagram
class GlslFn {
+签名 : FnSignature
+参数列表 : Parameter[]
+返回值类型 : Type
+函数体 : GlslBlock
+build() String
+register(Sources) void
}
class FnSignature {
+名称 : string
+参数 : Parameter[]
+返回类型 : Type
+精度 : Precision
}
class GlslBlock {
+语句 : Stmt[]
+append(Stmt) GlslBlock
+toString() String
}
GlslFn --> FnSignature : "使用"
GlslFn --> GlslBlock : "包含"
```

图表来源
- [GlslFn.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/generate/GlslFn.java)
- [FnSignature.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/generate/FnSignature.java)
- [GlslBlock.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/generate/GlslBlock.java)

章节来源
- [GlslFn.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/generate/GlslFn.java)
- [FnSignature.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/generate/FnSignature.java)
- [GlslBlock.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/generate/GlslBlock.java)

### GlslStruct：结构体定义系统
- 字段类型
  - 支持标量、向量、矩阵、数组与自定义结构体嵌套。
  - 可通过类型包装器表达精度与布局修饰。
- 内存对齐与布局控制
  - 提供显式布局规则（如 row-major/column-major、shared/std140/std430）。
  - 自动计算偏移与填充，确保与 GPU 期望一致。
- 生成目标
  - 生成 struct 定义，并可导出为 uniform block 或 vertex attribute 描述。

```mermaid
flowchart TD
Start(["开始"]) --> DefineFields["定义字段与类型"]
DefineFields --> LayoutRule{"选择布局规则"}
LayoutRule --> |std140| ComputeStd140["计算std140偏移/填充"]
LayoutRule --> |std430| ComputeStd430["计算std430偏移/填充"]
LayoutRule --> |row_major| ComputeRowMajor["行主序布局"]
ComputeStd140 --> Validate["校验对齐与大小"]
ComputeStd430 --> Validate
ComputeRowMajor --> Validate
Validate --> Generate["生成struct/GLSL片段"]
Generate --> End(["结束"])
```

图表来源
- [GlslStruct.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/generate/GlslStruct.java)
- [LayoutInterpreter.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/compile/LayoutInterpreter.java)

章节来源
- [GlslStruct.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/generate/GlslStruct.java)
- [LayoutInterpreter.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/compile/LayoutInterpreter.java)

### GlslUniform：统一变量管理
- 类型映射
  - Java 类型到 GLSL 类型的映射（float/int/bool/vector/matrix/struct）。
  - 支持精度修饰与布局限定。
- 绑定位置
  - 通过 GlslUniformBlock 统一管理 binding 索引，避免冲突。
  - 支持按组划分与命名空间隔离。
- 更新策略
  - 结合 UniformBuffer/UniformWriter 进行批量写入。
  - 支持增量更新与脏标记优化，减少不必要的上传。

```mermaid
classDiagram
class GlslUniform {
+名称 : string
+类型 : Type
+布局 : Layout
+绑定 : BindingInfo
+writeTo(Buffer) void
}
class GlslUniformBlock {
+名称 : string
+绑定 : int
+统一变量 : GlslUniform[]
+generate() String
}
GlslUniformBlock --> GlslUniform : "聚合"
```

图表来源
- [GlslUniform.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/generate/GlslUniform.java)
- [GlslUniformBlock.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/generate/GlslUniformBlock.java)

章节来源
- [GlslUniform.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/generate/GlslUniform.java)
- [GlslUniformBlock.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/generate/GlslUniformBlock.java)

### GlslVertexInput：顶点输入描述
- 描述顶点属性（位置、法线、颜色、UV 等）的类型、布局与语义。
- 生成 attribute 声明与布局信息，配合 VAO/VBO 使用。

章节来源
- [GlslVertexInput.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/generate/GlslVertexInput.java)

### 表达式与语句：GlslExpr 与 GlslStmt
- GlslExpr：封装二元运算（BinOp）、字面量、成员访问、函数调用等，支持类型推导与精度传播。
- GlslStmt：封装赋值、分支、循环、返回等控制流，保证语句顺序与作用域正确。

章节来源
- [GlslExpr.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/generate/GlslExpr.java)
- [GlslStmt.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/generate/GlslStmt.java)
- [BinOp.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/generate/BinOp.java)

### 代码块与控制流：GlslBlock 与 GlslSwitch
- GlslBlock：聚合语句，支持嵌套与作用域隔离。
- GlslSwitch：生成 switch-case 语句，支持默认分支与 fall-through 控制。

章节来源
- [GlslBlock.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/generate/GlslBlock.java)
- [GlslSwitch.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/generate/GlslSwitch.java)

## 依赖关系分析
- 生成层依赖
  - GlslBuilder 依赖各 AST 节点（Expr/Stmt/Block/Fn/Struct/Uniform），并提供统一的构建入口。
  - GlslFn/GlslStruct/GlslUniform 等节点依赖类型系统与布局解释器，确保生成代码符合 GLSL 规范。
- 资源装配
  - ShaderSources/SourceComponent 负责收集与排序片段，输出最终 GLSL 源码。
- 外部集成
  - 与后端编译管线（ProgramLinker/Compilation）协作，将生成的源码交由驱动编译与链接。

```mermaid
graph LR
Builder["GlslBuilder"] --> Expr["GlslExpr"]
Builder --> Stmt["GlslStmt"]
Builder --> Block["GlslBlock"]
Builder --> Fn["GlslFn"]
Builder --> Struct["GlslStruct"]
Builder --> Uniform["GlslUniform"]
Builder --> UBlock["GlslUniformBlock"]
Builder --> VertexIn["GlslVertexInput"]
Fn --> Block
Struct --> Block
Uniform --> UBlock
Builder --> Sources["ShaderSources"]
Sources --> Component["SourceComponent"]
```

图表来源
- [GlslBuilder.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/generate/GlslBuilder.java)
- [GlslExpr.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/generate/GlslExpr.java)
- [GlslStmt.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/generate/GlslStmt.java)
- [GlslBlock.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/generate/GlslBlock.java)
- [GlslFn.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/generate/GlslFn.java)
- [GlslStruct.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/generate/GlslStruct.java)
- [GlslUniform.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/generate/GlslUniform.java)
- [GlslUniformBlock.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/generate/GlslUniformBlock.java)
- [GlslVertexInput.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/generate/GlslVertexInput.java)
- [ShaderSources.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/ShaderSources.java)
- [SourceComponent.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/SourceComponent.java)

章节来源
- [GlslBuilder.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/generate/GlslBuilder.java)
- [ShaderSources.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/ShaderSources.java)
- [SourceComponent.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/SourceComponent.java)

## 性能考量
- 减少重复片段
  - 通过名称注册与复用机制，避免重复生成相同代码，降低源码体积与编译时间。
- 合理布局与对齐
  - 使用 std140/std430 等标准布局，减少填充与跨行开销，提升带宽利用率。
- 批量更新统一变量
  - 合并多次写入，减少 CPU-GPU 同步与上传次数；使用脏标记仅更新变化部分。
- 表达式与语句优化
  - 尽量内联简单表达式，避免过度嵌套；合理使用常量折叠与死代码消除。
- 缓存与增量编译
  - 对稳定片段进行缓存，仅在变更时重新生成；利用 SourceComponent 的增量装配能力。

[本节为通用指导，不直接分析具体文件]

## 故障排查指南
- 常见问题
  - 布局不一致：检查结构体布局规则与 GPU 端期望是否匹配，确认 std140/std430 设置。
  - 绑定冲突：确保 uniform block 的 binding 索引唯一且未越界。
  - 类型不匹配：核对 Java 类型到 GLSL 类型的映射，注意精度与符号位。
  - 控制流错误：检查语句顺序与作用域，避免未定义行为。
- 调试建议
  - 打印中间 AST 与生成的 GLSL 片段，定位问题源头。
  - 使用最小复现用例，逐步缩小范围。
  - 结合后端日志与驱动错误信息进行交叉验证。

[本节为通用指导，不直接分析具体文件]

## 结论
本系统通过类型安全的 DSL 与构建器模式，提供了高效、可维护的 GLSL 代码生成能力。GlslBuilder 的流式 API 简化了复杂片段的构建；GlslFn/GlslStruct/GlslUniform 等组件覆盖了函数、结构体与统一变量的核心需求。配合布局解释器与资源装配管线，可实现高质量、高性能的着色器源码生成。遵循最佳实践与性能优化建议，可进一步提升渲染管线效率与开发体验。

[本节为总结，不直接分析具体文件]

## 附录
- 术语表
  - AST：抽象语法树
  - DSL：领域特定语言
  - std140/std430：OpenGL 统一块布局标准
  - VAO/VBO：顶点数组对象/顶点缓冲对象
- 参考文件
  - 生成核心：GlslBuilder、GlslFn、GlslStruct、GlslUniform、GlslUniformBlock、GlslVertexInput
  - 辅助模型：GlslExpr、GlslStmt、GlslBlock、BinOp、FnSignature、GlslSwitch
  - 资源装配：ShaderSources、SourceComponent
  - 布局解释：LayoutInterpreter

[本节为附录，不直接分析具体文件]