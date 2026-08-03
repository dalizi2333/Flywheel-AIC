# GlslBuilder 构建器

<cite>
**本文引用的文件**   
- [GlslBuilder.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/generate/GlslBuilder.java)
- [GlslStmt.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/generate/GlslStmt.java)
- [GlslExpr.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/generate/GlslExpr.java)
- [GlslBlock.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/generate/GlslBlock.java)
- [GlslFn.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/generate/GlslFn.java)
- [GlslStruct.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/generate/GlslStruct.java)
- [GlslUniform.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/generate/GlslUniform.java)
- [GlslUniformBlock.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/generate/GlslUniformBlock.java)
- [GlslVertexInput.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/generate/GlslVertexInput.java)
- [GlslSwitch.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/generate/GlslSwitch.java)
- [BinOp.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/generate/BinOp.java)
- [FnSignature.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/generate/FnSignature.java)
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
本文件面向使用 Flywheel 后端 GLSL 代码生成能力的开发者，系统性阐述 GlslBuilder 的流式 API 设计与链式调用机制。文档覆盖如何以声明式方式组合语句、表达式、控制流与资源声明，从而构建复杂的 GLSL 片段；并提供最佳实践与常见用法模式，帮助读者高效、安全地生成可维护的着色器代码。

## 项目结构
GlslBuilder 位于 glsl/generate 包中，围绕“语句/表达式/块/函数/结构体/统一变量/顶点输入”等抽象类型组织，形成一套类型安全的 DSL。其设计目标：
- 通过流式 API 降低手写字符串拼接的错误率
- 以对象模型表达 GLSL 语义，便于校验与优化
- 支持链式调用，提升可读性与组合性

```mermaid
graph TB
subgraph "GLSL 生成层"
B["GlslBuilder"] --> S["GlslStmt"]
B --> E["GlslExpr"]
B --> K["GlslBlock"]
B --> F["GlslFn"]
B --> U["GlslUniform"]
B --> UB["GlslUniformBlock"]
B --> VI["GlslVertexInput"]
B --> ST["GlslStruct"]
B --> SW["GlslSwitch"]
B --> BO["BinOp"]
B --> FS["FnSignature"]
end
```

图表来源
- [GlslBuilder.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/generate/GlslBuilder.java)
- [GlslStmt.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/generate/GlslStmt.java)
- [GlslExpr.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/generate/GlslExpr.java)
- [GlslBlock.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/generate/GlslBlock.java)
- [GlslFn.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/generate/GlslFn.java)
- [GlslStruct.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/generate/GlslStruct.java)
- [GlslUniform.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/generate/GlslUniform.java)
- [GlslUniformBlock.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/generate/GlslUniformBlock.java)
- [GlslVertexInput.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/generate/GlslVertexInput.java)
- [GlslSwitch.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/generate/GlslSwitch.java)
- [BinOp.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/generate/BinOp.java)
- [FnSignature.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/generate/FnSignature.java)

章节来源
- [GlslBuilder.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/generate/GlslBuilder.java)
- [GlslStmt.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/generate/GlslStmt.java)
- [GlslExpr.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/generate/GlslExpr.java)
- [GlslBlock.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/generate/GlslBlock.java)
- [GlslFn.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/generate/GlslFn.java)
- [GlslStruct.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/generate/GlslStruct.java)
- [GlslUniform.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/generate/GlslUniform.java)
- [GlslUniformBlock.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/generate/GlslUniformBlock.java)
- [GlslVertexInput.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/generate/GlslVertexInput.java)
- [GlslSwitch.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/generate/GlslSwitch.java)
- [BinOp.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/generate/BinOp.java)
- [FnSignature.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/generate/FnSignature.java)

## 核心组件
- GlslBuilder：流式构建入口，提供添加语句、声明变量、构造表达式、组织块与函数的方法，返回自身以支持链式调用。
- GlslStmt：语句抽象（如赋值、分支、循环、返回等），用于描述执行序列。
- GlslExpr：表达式抽象（如字面量、成员访问、函数调用、二元运算等），用于描述值计算。
- GlslBlock：语句块容器，管理作用域与缩进。
- GlslFn：函数定义，包含签名与主体块。
- GlslStruct：结构体定义，用于 uniform/SSBO/顶点属性等数据布局。
- GlslUniform / GlslUniformBlock：uniform 与 uniform block 声明。
- GlslVertexInput：顶点输入声明，用于着色器输入布局。
- GlslSwitch：switch 控制流节点。
- BinOp：二元运算符封装，辅助构建表达式树。
- FnSignature：函数签名封装，含返回类型、名称与参数列表。

章节来源
- [GlslBuilder.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/generate/GlslBuilder.java)
- [GlslStmt.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/generate/GlslStmt.java)
- [GlslExpr.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/generate/GlslExpr.java)
- [GlslBlock.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/generate/GlslBlock.java)
- [GlslFn.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/generate/GlslFn.java)
- [GlslStruct.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/generate/GlslStruct.java)
- [GlslUniform.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/generate/GlslUniform.java)
- [GlslUniformBlock.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/generate/GlslUniformBlock.java)
- [GlslVertexInput.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/generate/GlslVertexInput.java)
- [GlslSwitch.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/generate/GlslSwitch.java)
- [BinOp.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/generate/BinOp.java)
- [FnSignature.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/generate/FnSignature.java)

## 架构总览
GlslBuilder 作为 DSL 的编排中心，将用户意图转化为 AST 节点（语句、表达式、块、函数等），最终由渲染管线编译阶段消费并输出 GLSL 源码。其关键交互如下：

```mermaid
sequenceDiagram
participant Dev as "开发者"
participant Builder as "GlslBuilder"
participant Block as "GlslBlock"
participant Stmt as "GlslStmt"
participant Expr as "GlslExpr"
participant Fn as "GlslFn"
Dev->>Builder : 创建构建器实例
Dev->>Builder : 链式调用添加语句/声明
Builder->>Block : 进入或创建作用域块
Builder->>Stmt : 构建具体语句(赋值/分支/循环)
Builder->>Expr : 构建表达式(字面量/调用/运算)
Builder->>Fn : 组装函数签名与主体
Builder-->>Dev : 返回构建结果(可继续链式调用)
Note over Builder,Fn : 最终由编译器消费AST并生成GLSL
```

图表来源
- [GlslBuilder.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/generate/GlslBuilder.java)
- [GlslBlock.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/generate/GlslBlock.java)
- [GlslStmt.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/generate/GlslStmt.java)
- [GlslExpr.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/generate/GlslExpr.java)
- [GlslFn.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/generate/GlslFn.java)

## 详细组件分析

### 流式 API 与链式调用机制
- 设计要点
  - 所有修改状态的方法均返回构建器实例，便于连续调用
  - 通过闭合作用域（块）管理变量生命周期与作用域
  - 表达式与语句分离，避免混用导致语法错误
- 典型流程
  - 初始化构建器
  - 声明变量/统一变量/结构体
  - 构建函数主体（语句序列）
  - 组合表达式完成计算
  - 输出为可编译的 GLSL 片段

章节来源
- [GlslBuilder.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/generate/GlslBuilder.java)
- [GlslBlock.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/generate/GlslBlock.java)

### 语句与表达式建模
- 语句（GlslStmt）
  - 覆盖赋值、条件分支、循环、返回等常见控制流
  - 支持嵌套块，保证作用域隔离
- 表达式（GlslExpr）
  - 字面量、标识符、成员访问、函数调用、二元运算（BinOp）
  - 表达式可嵌入语句中，形成完整的计算逻辑

```mermaid
classDiagram
class GlslStmt {
+接受(Visitor) void
}
class GlslExpr {
+接受(Visitor) void
}
class GlslBlock {
+添加(语句) void
+获取语句() GlslStmt[]
}
class GlslFn {
+签名() FnSignature
+主体() GlslBlock
}
class BinOp {
+左操作数() GlslExpr
+右操作数() GlslExpr
+运算符() 枚举
}
GlslBlock --> GlslStmt : "包含"
GlslFn --> GlslBlock : "拥有"
GlslExpr <|-- BinOp : "继承/组合"
```

图表来源
- [GlslStmt.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/generate/GlslStmt.java)
- [GlslExpr.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/generate/GlslExpr.java)
- [GlslBlock.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/generate/GlslBlock.java)
- [GlslFn.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/generate/GlslFn.java)
- [BinOp.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/generate/BinOp.java)

章节来源
- [GlslStmt.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/generate/GlslStmt.java)
- [GlslExpr.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/generate/GlslExpr.java)
- [BinOp.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/generate/BinOp.java)

### 控制流与复杂片段构建
- 条件分支与开关
  - 使用条件语句与 switch 节点组织多路分支
- 循环
  - 通过循环语句节点构建迭代逻辑
- 作用域
  - 使用块节点管理局部变量与作用域边界

```mermaid
flowchart TD
Start(["开始"]) --> Decl["声明变量/统一变量"]
Decl --> Branch{"是否条件分支?"}
Branch --> |是| IfStmt["构建 if/else 语句"]
Branch --> |否| Loop["构建循环语句"]
IfStmt --> Calc["构建表达式计算"]
Loop --> Calc
Calc --> Return["返回结果语句"]
Return --> End(["结束"])
```

图表来源
- [GlslBuilder.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/generate/GlslBuilder.java)
- [GlslStmt.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/generate/GlslStmt.java)
- [GlslExpr.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/generate/GlslExpr.java)

章节来源
- [GlslBuilder.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/generate/GlslBuilder.java)
- [GlslStmt.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/generate/GlslStmt.java)

### 函数与结构体
- 函数（GlslFn）
  - 通过 FnSignature 定义返回类型、名称与参数
  - 主体为 GlslBlock，内部包含语句序列
- 结构体（GlslStruct）
  - 用于定义 uniform/SSBO/顶点输入的数据布局
  - 可与 GlslUniformBlock、GlslVertexInput 配合使用

```mermaid
classDiagram
class GlslFn {
+签名() FnSignature
+主体() GlslBlock
}
class FnSignature {
+返回类型() 类型
+名称() 字符串
+参数() 列表~参数~
}
class GlslStruct {
+字段() 列表~字段~
}
class GlslUniformBlock {
+绑定点() 整数
+内容() GlslStruct
}
class GlslVertexInput {
+位置() 整数
+格式() 枚举
}
GlslFn --> FnSignature : "使用"
GlslFn --> GlslBlock : "包含"
GlslUniformBlock --> GlslStruct : "包含"
GlslVertexInput --> GlslStruct : "引用布局"
```

图表来源
- [GlslFn.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/generate/GlslFn.java)
- [FnSignature.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/generate/FnSignature.java)
- [GlslStruct.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/generate/GlslStruct.java)
- [GlslUniformBlock.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/generate/GlslUniformBlock.java)
- [GlslVertexInput.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/generate/GlslVertexInput.java)

章节来源
- [GlslFn.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/generate/GlslFn.java)
- [FnSignature.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/generate/FnSignature.java)
- [GlslStruct.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/generate/GlslStruct.java)
- [GlslUniformBlock.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/generate/GlslUniformBlock.java)
- [GlslVertexInput.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/generate/GlslVertexInput.java)

### 统一变量与顶点输入
- 统一变量（GlslUniform）
  - 声明全局只读数据，供着色器读取
- 统一块（GlslUniformBlock）
  - 将多个统一变量组织为块，便于批量绑定与管理
- 顶点输入（GlslVertexInput）
  - 声明顶点属性布局，确保与顶点缓冲一致

章节来源
- [GlslUniform.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/generate/GlslUniform.java)
- [GlslUniformBlock.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/generate/GlslUniformBlock.java)
- [GlslVertexInput.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/generate/GlslVertexInput.java)

## 依赖关系分析
- 内聚性
  - GlslBuilder 聚焦于编排与装配，低耦合地组合语句、表达式与块
- 耦合度
  - 各 AST 节点职责清晰，依赖方向单向（Builder -> Node）
- 外部依赖
  - 由编译阶段消费 AST，不直接依赖底层驱动

```mermaid
graph LR
Builder["GlslBuilder"] --> Stmt["GlslStmt"]
Builder --> Expr["GlslExpr"]
Builder --> Block["GlslBlock"]
Builder --> Fn["GlslFn"]
Builder --> Struct["GlslStruct"]
Builder --> Uniform["GlslUniform"]
Builder --> UBlock["GlslUniformBlock"]
Builder --> VIn["GlslVertexInput"]
Builder --> Switch["GlslSwitch"]
Builder --> Bin["BinOp"]
Builder --> Sig["FnSignature"]
```

图表来源
- [GlslBuilder.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/generate/GlslBuilder.java)
- [GlslStmt.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/generate/GlslStmt.java)
- [GlslExpr.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/generate/GlslExpr.java)
- [GlslBlock.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/generate/GlslBlock.java)
- [GlslFn.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/generate/GlslFn.java)
- [GlslStruct.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/generate/GlslStruct.java)
- [GlslUniform.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/generate/GlslUniform.java)
- [GlslUniformBlock.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/generate/GlslUniformBlock.java)
- [GlslVertexInput.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/generate/GlslVertexInput.java)
- [GlslSwitch.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/generate/GlslSwitch.java)
- [BinOp.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/generate/BinOp.java)
- [FnSignature.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/generate/FnSignature.java)

章节来源
- [GlslBuilder.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/generate/GlslBuilder.java)
- [GlslStmt.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/generate/GlslStmt.java)
- [GlslExpr.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/generate/GlslExpr.java)
- [GlslBlock.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/generate/GlslBlock.java)
- [GlslFn.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/generate/GlslFn.java)
- [GlslStruct.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/generate/GlslStruct.java)
- [GlslUniform.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/generate/GlslUniform.java)
- [GlslUniformBlock.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/generate/GlslUniformBlock.java)
- [GlslVertexInput.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/generate/GlslVertexInput.java)
- [GlslSwitch.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/generate/GlslSwitch.java)
- [BinOp.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/generate/BinOp.java)
- [FnSignature.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/generate/FnSignature.java)

## 性能考量
- 构建阶段
  - 合理复用表达式与语句节点，减少重复构建开销
  - 避免过深的嵌套块，保持 AST 扁平化以提升序列化效率
- 运行时影响
  - 生成的 GLSL 应保持简洁，避免冗余计算与过度分支
- 内存占用
  - 大段代码建议拆分为多个模块，按需组合

[本节为通用指导，不直接分析具体文件]

## 故障排查指南
- 常见问题
  - 作用域冲突：检查变量声明与作用域块的使用
  - 类型不匹配：确认表达式与语句的类型约束
  - 未闭合块：确保每个块都有对应的结束与返回
- 调试建议
  - 逐步构建并打印中间 AST 进行验证
  - 优先从简单表达式开始，再逐步组合复杂逻辑

[本节为通用指导，不直接分析具体文件]

## 结论
GlslBuilder 通过流式 API 与链式调用，将 GLSL 代码构建过程结构化、类型化与可组合化。借助语句、表达式、块、函数与资源声明等抽象，开发者可以以声明式方式构建复杂着色器片段，同时获得更好的可读性与可维护性。遵循本文的最佳实践，可在保证正确性的前提下提升开发效率与代码质量。

[本节为总结性内容，不直接分析具体文件]

## 附录
- 常用模式
  - 声明-计算-返回三段式：先声明变量，再进行计算，最后返回结果
  - 条件分支模式：if/else 与 switch 结合，处理不同路径
  - 循环模式：for/while 与表达式组合，实现迭代计算
- 扩展建议
  - 在 GlslExpr 上扩展新的表达式类型，增强 DSL 表达能力
  - 在 GlslStmt 上扩展新的控制流节点，完善语言特性

[本节为补充信息，不直接分析具体文件]