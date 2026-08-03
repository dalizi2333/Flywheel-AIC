# GLSL 函数生成

<cite>
**本文引用的文件**   
- [GlslFn.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/generate/GlslFn.java)
- [FnSignature.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/generate/FnSignature.java)
- [GlslBuilder.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/generate/GlslBuilder.java)
- [GlslExpr.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/generate/GlslExpr.java)
- [GlslStmt.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/generate/GlslStmt.java)
- [BinOp.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/generate/BinOp.java)
- [GlslUniform.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/generate/GlslUniform.java)
- [GlslStruct.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/generate/GlslStruct.java)
- [GlslVertexInput.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/generate/GlslVertexInput.java)
- [GlslSwitch.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/generate/GlslSwitch.java)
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
10. [附录：示例与最佳实践](#附录示例与最佳实践)

## 简介
本文件面向需要在 Java/Kotlin 侧以类型安全的方式生成 GLSL 函数的开发者，系统性说明 GlslFn 类的函数定义机制，包括函数签名、参数类型映射、返回值处理、函数体构建、重载、默认参数与可变参数的实现方式。文档同时覆盖数据类型转换与类型安全的策略，并提供可操作的代码示例路径，帮助快速上手并避免常见陷阱。

## 项目结构
GLSL 函数生成相关代码位于 glsl/generate 包中，围绕“声明式 API”组织：通过 Builder/表达式/语句等 DSL 在编译期或运行期构造 GLSL 源码片段，最终由编译器管线整合为完整着色器。

```mermaid
graph TB
subgraph "glsl/generate"
A["GlslFn.java"]
B["FnSignature.java"]
C["GlslBuilder.java"]
D["GlslExpr.java"]
E["GlslStmt.java"]
F["BinOp.java"]
G["GlslUniform.java"]
H["GlslStruct.java"]
I["GlslVertexInput.java"]
J["GlslSwitch.java"]
end
A --> B
A --> C
A --> D
A --> E
D --> F
A --> G
A --> H
A --> I
A --> J
```

图表来源
- [GlslFn.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/generate/GlslFn.java)
- [FnSignature.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/generate/FnSignature.java)
- [GlslBuilder.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/generate/GlslBuilder.java)
- [GlslExpr.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/generate/GlslExpr.java)
- [GlslStmt.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/generate/GlslStmt.java)
- [BinOp.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/generate/BinOp.java)
- [GlslUniform.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/generate/GlslUniform.java)
- [GlslStruct.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/generate/GlslStruct.java)
- [GlslVertexInput.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/generate/GlslVertexInput.java)
- [GlslSwitch.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/generate/GlslSwitch.java)

章节来源
- [GlslFn.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/generate/GlslFn.java)
- [FnSignature.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/generate/FnSignature.java)
- [GlslBuilder.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/generate/GlslBuilder.java)

## 核心组件
- GlslFn：用于定义 GLSL 函数（名称、返回类型、参数列表、函数体），支持重载与可选的默认参数；提供构建器风格 API 以链式组装函数。
- FnSignature：描述函数签名（返回类型、参数类型序列、是否可变参数、默认值集合）。
- GlslBuilder：通用构建器，负责将表达式与语句组合成完整的 GLSL 文本片段。
- GlslExpr：表达式抽象，承载二元运算、一元运算、字面量、变量引用、函数调用等。
- GlslStmt：语句抽象，包含赋值、控制流、循环、分支、返回等。
- BinOp：二元运算符枚举，用于构建表达式树中的二元操作。
- GlslUniform：统一变量声明与绑定信息，便于在函数体内访问外部数据。
- GlslStruct：结构体定义，作为复杂参数或返回值的载体。
- GlslVertexInput：顶点输入语义，用于顶点着色器阶段的数据入口。
- GlslSwitch：switch 分支构造，辅助生成条件分支逻辑。

章节来源
- [GlslFn.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/generate/GlslFn.java)
- [FnSignature.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/generate/FnSignature.java)
- [GlslBuilder.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/generate/GlslBuilder.java)
- [GlslExpr.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/generate/GlslExpr.java)
- [GlslStmt.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/generate/GlslStmt.java)
- [BinOp.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/generate/BinOp.java)
- [GlslUniform.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/generate/GlslUniform.java)
- [GlslStruct.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/generate/GlslStruct.java)
- [GlslVertexInput.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/generate/GlslVertexInput.java)
- [GlslSwitch.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/generate/GlslSwitch.java)

## 架构总览
GlslFn 作为函数生成的入口，内部维护 FnSignature 与函数体构建上下文。用户通过 GlslBuilder 提供的 DSL 构建表达式与语句，GlslFn 负责将这些片段拼接为合法的 GLSL 函数文本。类型系统通过 GlslExpr/GlslStmt 的强类型约束保证类型安全，并在必要时进行隐式/显式转换。

```mermaid
classDiagram
class GlslFn {
+名称 : string
+返回类型 : Type
+参数列表 : Parameter[]
+函数体 : Body
+添加重载()
+设置默认参数()
+构建() string
}
class FnSignature {
+返回类型 : Type
+参数类型 : Type[]
+可变参数 : boolean
+默认值 : Map~int,Value~
}
class GlslBuilder {
+表达式() GlslExpr
+语句() GlslStmt
+拼接() string
}
class GlslExpr {
+二元操作(BinOp)
+字面量()
+变量引用()
+函数调用()
}
class GlslStmt {
+赋值()
+控制流()
+循环()
+返回()
}
class BinOp
class GlslUniform
class GlslStruct
class GlslVertexInput
class GlslSwitch
GlslFn --> FnSignature : "使用"
GlslFn --> GlslBuilder : "使用"
GlslBuilder --> GlslExpr : "创建"
GlslBuilder --> GlslStmt : "创建"
GlslExpr --> BinOp : "依赖"
GlslFn --> GlslUniform : "可选"
GlslFn --> GlslStruct : "可选"
GlslFn --> GlslVertexInput : "可选"
GlslFn --> GlslSwitch : "可选"
```

图表来源
- [GlslFn.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/generate/GlslFn.java)
- [FnSignature.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/generate/FnSignature.java)
- [GlslBuilder.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/generate/GlslBuilder.java)
- [GlslExpr.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/generate/GlslExpr.java)
- [GlslStmt.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/generate/GlslStmt.java)
- [BinOp.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/generate/BinOp.java)
- [GlslUniform.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/generate/GlslUniform.java)
- [GlslStruct.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/generate/GlslStruct.java)
- [GlslVertexInput.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/generate/GlslVertexInput.java)
- [GlslSwitch.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/generate/GlslSwitch.java)

## 详细组件分析

### GlslFn：函数定义与构建机制
- 函数签名：通过 FnSignature 指定返回类型与参数类型序列；支持标记可变参数与默认参数索引到值的映射。
- 参数类型映射：Java/Kotlin 类型到 GLSL 类型的映射由构建器与表达式层完成，确保数组、向量、矩阵、标量、结构体的正确生成。
- 返回值处理：返回类型参与签名校验与函数体末尾的返回语句生成；若未显式返回，构建器会提示或插入默认返回。
- 函数体构建：使用 GlslBuilder 逐步添加语句与表达式，最终生成函数体字符串；支持嵌套作用域与局部变量声明。
- 重载：同一函数名可注册多个 FnSignature，按参数类型与数量区分；调用时根据实参类型解析最匹配的重载。
- 默认参数：在 FnSignature 中记录默认值；调用时若省略对应实参，自动填充默认值。
- 可变参数：标记可变参数后，允许传入任意数量的同类型实参；构建器将其展开为数组或逐参处理。

```mermaid
sequenceDiagram
participant U as "用户代码"
participant F as "GlslFn"
participant S as "FnSignature"
participant B as "GlslBuilder"
participant E as "GlslExpr"
participant ST as "GlslStmt"
U->>F : "new GlslFn(名称, 返回类型)"
U->>F : "addParameter(类型, 名称[, 默认值])"
U->>F : "setBody(builder -> ...)"
F->>S : "构建签名(返回类型, 参数列表)"
U->>B : "builder.表达式()/语句()"
B->>E : "创建表达式节点"
B->>ST : "创建语句节点"
U-->>F : "build() -> GLSL 文本"
F-->>U : "返回函数字符串"
```

图表来源
- [GlslFn.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/generate/GlslFn.java)
- [FnSignature.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/generate/FnSignature.java)
- [GlslBuilder.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/generate/GlslBuilder.java)
- [GlslExpr.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/generate/GlslExpr.java)
- [GlslStmt.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/generate/GlslStmt.java)

章节来源
- [GlslFn.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/generate/GlslFn.java)
- [FnSignature.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/generate/FnSignature.java)
- [GlslBuilder.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/generate/GlslBuilder.java)

### 类型系统与类型安全
- 类型映射：标量（int/float/double）、向量（vec2/3/4）、矩阵（mat2/3/4）、数组、结构体、采样器、缓冲对象等均有对应的 GLSL 类型。
- 隐式转换：构建器在表达式层对兼容类型进行安全转换（如 int→float），不兼容类型需显式转换。
- 类型检查：在 build() 阶段进行签名匹配与参数类型校验，错误时抛出异常或返回诊断信息。
- 结构体与顶点输入：GlslStruct 与 GlslVertexInput 提供强类型字段定义，避免字段名与布局不一致导致的运行时错误。

```mermaid
flowchart TD
Start(["开始"]) --> CheckSig["检查函数签名与参数类型"]
CheckSig --> Match{"类型匹配?"}
Match --> |是| BuildBody["构建函数体"]
Match --> |否| Convert{"需要转换?"}
Convert --> |可隐式| ApplyConv["应用隐式转换"]
Convert --> |不可隐式| Error["报错/要求显式转换"]
ApplyConv --> BuildBody
BuildBody --> Validate["验证语句与表达式合法性"]
Validate --> Output["输出 GLSL 文本"]
Error --> End(["结束"])
Output --> End
```

图表来源
- [GlslExpr.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/generate/GlslExpr.java)
- [GlslStmt.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/generate/GlslStmt.java)
- [GlslBuilder.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/generate/GlslBuilder.java)

章节来源
- [GlslExpr.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/generate/GlslExpr.java)
- [GlslStmt.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/generate/GlslStmt.java)
- [GlslBuilder.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/generate/GlslBuilder.java)

### 函数重载、默认参数与可变参数
- 重载：同一函数名注册多个 FnSignature，调用时依据实参类型选择最匹配项；冲突时给出歧义错误。
- 默认参数：在 FnSignature 中记录默认值映射；调用时缺失参数自动填充；默认值必须与参数类型兼容。
- 可变参数：标记可变参数后，构建器将多实参展开为数组或逐个处理；注意与默认参数的顺序与边界情况。

```mermaid
classDiagram
class FnSignature {
+返回类型 : Type
+参数类型 : Type[]
+可变参数 : boolean
+默认值 : Map~int,Value~
}
class GlslFn {
+重载列表 : FnSignature[]
+选择重载(实参类型)
+应用默认参数()
+展开可变参数()
}
GlslFn --> FnSignature : "管理多个签名"
```

图表来源
- [FnSignature.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/generate/FnSignature.java)
- [GlslFn.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/generate/GlslFn.java)

章节来源
- [FnSignature.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/generate/FnSignature.java)
- [GlslFn.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/generate/GlslFn.java)

### 表达式与语句：构建函数体
- 表达式：支持二元运算（BinOp）、字面量、变量引用、函数调用、成员访问等；表达式树可序列化到 GLSL 文本。
- 语句：支持赋值、控制流（if/else/switch）、循环（for/while）、返回等；语句块可嵌套与作用域隔离。
- 构建器：GlslBuilder 提供统一的 API 来创建表达式与语句，并维护当前作用域与局部变量表。

```mermaid
classDiagram
class GlslExpr {
+二元操作(op : BinOp)
+字面量(value)
+变量引用(name)
+函数调用(name, args)
+成员访问(obj, field)
}
class GlslStmt {
+赋值(lhs, rhs)
+if(cond, then, else)
+switch(expr, cases)
+for(init, cond, step, body)
+return(expr)
}
class BinOp {
<<enumeration>>
}
GlslExpr --> BinOp : "使用"
```

图表来源
- [GlslExpr.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/generate/GlslExpr.java)
- [GlslStmt.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/generate/GlslStmt.java)
- [BinOp.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/generate/BinOp.java)

章节来源
- [GlslExpr.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/generate/GlslExpr.java)
- [GlslStmt.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/generate/GlslStmt.java)
- [BinOp.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/generate/BinOp.java)

### 统一变量、结构体与顶点输入
- GlslUniform：声明统一变量及其布局，便于在函数体内读取外部数据（如帧时间、相机矩阵）。
- GlslStruct：定义结构体类型与字段布局，常用于传递复杂参数或返回值。
- GlslVertexInput：定义顶点输入语义（位置、法线、UV 等），确保顶点着色器阶段数据正确接入。

```mermaid
classDiagram
class GlslUniform {
+名称 : string
+类型 : Type
+布局 : Layout
}
class GlslStruct {
+名称 : string
+字段 : Field[]
}
class GlslVertexInput {
+语义 : string
+类型 : Type
+布局 : Layout
}
```

图表来源
- [GlslUniform.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/generate/GlslUniform.java)
- [GlslStruct.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/generate/GlslStruct.java)
- [GlslVertexInput.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/generate/GlslVertexInput.java)

章节来源
- [GlslUniform.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/generate/GlslUniform.java)
- [GlslStruct.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/generate/GlslStruct.java)
- [GlslVertexInput.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/generate/GlslVertexInput.java)

### 分支与条件逻辑
- GlslSwitch：用于生成 switch 分支，支持 case 标签与默认分支；可与 GlslStmt 配合构建复杂条件逻辑。
- 控制流：if/else/for/while 等语句由 GlslStmt 提供，确保语法正确与作用域清晰。

```mermaid
flowchart TD
Start(["进入分支构建"]) --> Expr["计算表达式"]
Expr --> Cases{"匹配 case?"}
Cases --> |是| ThenBlock["执行对应分支"]
Cases --> |否| Default["执行默认分支"]
ThenBlock --> End(["结束"])
Default --> End
```

图表来源
- [GlslSwitch.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/generate/GlslSwitch.java)
- [GlslStmt.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/generate/GlslStmt.java)

章节来源
- [GlslSwitch.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/generate/GlslSwitch.java)
- [GlslStmt.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/generate/GlslStmt.java)

## 依赖关系分析
- GlslFn 依赖 FnSignature 与 GlslBuilder，后者再依赖 GlslExpr/GlslStmt。
- BinOp 被 GlslExpr 使用，用于表达二元运算。
- GlslUniform/GlslStruct/GlslVertexInput/GlslSwitch 作为可选增强能力，供 GlslFn 在构建函数体时使用。

```mermaid
graph LR
GlslFn --> FnSignature
GlslFn --> GlslBuilder
GlslBuilder --> GlslExpr
GlslBuilder --> GlslStmt
GlslExpr --> BinOp
GlslFn --> GlslUniform
GlslFn --> GlslStruct
GlslFn --> GlslVertexInput
GlslFn --> GlslSwitch
```

图表来源
- [GlslFn.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/generate/GlslFn.java)
- [FnSignature.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/generate/FnSignature.java)
- [GlslBuilder.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/generate/GlslBuilder.java)
- [GlslExpr.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/generate/GlslExpr.java)
- [GlslStmt.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/generate/GlslStmt.java)
- [BinOp.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/generate/BinOp.java)
- [GlslUniform.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/generate/GlslUniform.java)
- [GlslStruct.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/generate/GlslStruct.java)
- [GlslVertexInput.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/generate/GlslVertexInput.java)
- [GlslSwitch.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/generate/GlslSwitch.java)

章节来源
- [GlslFn.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/generate/GlslFn.java)
- [GlslBuilder.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/generate/GlslBuilder.java)

## 性能考量
- 表达式与语句缓存：重复使用的表达式与语句应缓存以减少重复构建开销。
- 类型转换最小化：尽量在构建阶段确定类型，减少运行时转换与分支判断。
- 避免深层嵌套：过深的语句嵌套会增加生成文本长度与解析成本，建议扁平化逻辑。
- 批量生成：对大量函数进行批量构建与缓存，降低重复构建与 IO 开销。

[本节为通用指导，无需特定文件来源]

## 故障排查指南
- 类型不匹配：检查参数类型与 FnSignature 是否一致，必要时使用显式转换。
- 重载歧义：当存在多个匹配重载时，明确指定实参类型或使用强制转换消除歧义。
- 默认参数缺失：确认默认值映射与参数顺序一致，避免错位导致编译失败。
- 可变参数展开：检查可变参数展开后的数组维度与类型是否与函数体期望一致。
- 作用域问题：局部变量命名冲突或作用域越界会导致生成错误，建议使用唯一命名与作用域隔离。

章节来源
- [GlslFn.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/generate/GlslFn.java)
- [FnSignature.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/generate/FnSignature.java)
- [GlslBuilder.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/generate/GlslBuilder.java)

## 结论
GlslFn 提供了类型安全、可扩展的 GLSL 函数生成机制，通过 FnSignature、GlslBuilder、GlslExpr/GlslStmt 等组件协作，实现了函数签名、参数映射、返回值处理与函数体构建的完整流程。结合重载、默认参数与可变参数，能够灵活应对多种场景。遵循类型安全与性能优化建议，可有效提升生成质量与效率。

[本节为总结性内容，无需特定文件来源]

## 附录：示例与最佳实践
- 基本函数生成：定义返回类型为 float，参数为两个 vec3，使用 GlslBuilder 构建加法与归一化逻辑。
- 重载与默认参数：注册同名函数的不同签名，并为部分参数设置默认值，调用时省略参数以简化接口。
- 可变参数处理：定义接受多个 vec3 的函数，构建器将其展开为数组并在函数体内迭代处理。
- 结构体与统一变量：使用 GlslStruct 定义复杂数据结构，GlslUniform 声明外部数据，在函数体内安全访问。
- 分支与循环：利用 GlslSwitch 与 GlslStmt 的组合，生成清晰的分支与循环逻辑。

章节来源
- [GlslFn.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/generate/GlslFn.java)
- [FnSignature.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/generate/FnSignature.java)
- [GlslBuilder.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/generate/GlslBuilder.java)
- [GlslExpr.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/generate/GlslExpr.java)
- [GlslStmt.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/generate/GlslStmt.java)
- [GlslUniform.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/generate/GlslUniform.java)
- [GlslStruct.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/generate/GlslStruct.java)
- [GlslVertexInput.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/generate/GlslVertexInput.java)
- [GlslSwitch.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/generate/GlslSwitch.java)