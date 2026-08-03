# GLSL 结构体定义

<cite>
**本文引用的文件**   
- [GlslStruct.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/generate/GlslStruct.java)
- [GlslBuilder.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/generate/GlslBuilder.java)
- [GlslExpr.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/generate/GlslExpr.java)
- [GlslUniformBlock.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/generate/GlslUniformBlock.java)
- [Layout.java](file://common/src/api/java/dev/engine_room/flywheel/api/layout/Layout.java)
- [LayoutBuilder.java](file://common/src/api/java/dev/engine_room/flywheel/api/layout/LayoutBuilder.java)
- [ElementType.java](file://common/src/api/java/dev/engine_room/flywheel/api/layout/ElementType.java)
- [ArrayElementType.java](file://common/src/api/java/dev/engine_room/flywheel/api/layout/ArrayElementType.java)
- [MatrixElementType.java](file://common/src/api/java/dev/engine_room/flywheel/api/layout/MatrixElementType.java)
- [ScalarElementType.java](file://common/src/api/java/dev/engine_room/flywheel/api/layout/ScalarElementType.java)
- [VectorElementType.java](file://common/src/api/java/dev/engine_room/flywheel/api/layout/VectorElementType.java)
- [ValueRepr.java](file://common/src/api/java/dev/engine_room/flywheel/api/layout/ValueRepr.java)
- [FloatRepr.java](file://common/src/api/java/dev/engine_room/flywheel/api/layout/FloatRepr.java)
- [IntegerRepr.java](file://common/src/api/java/dev/engine_room/flywheel/api/layout/IntegerRepr.java)
- [UnsignedIntegerRepr.java](file://common/src/api/java/dev/engine_room/flywheel/api/layout/UnsignedIntegerRepr.java)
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
本文件聚焦于 Flywheel 项目中 GLSL 结构体定义的生成机制，围绕 GlslStruct 的字段声明、类型映射、内存对齐与布局控制进行深入说明。文档同时覆盖嵌套结构体、数组字段与复杂数据类型的处理策略，并给出实例化方法与访问模式的实践建议，帮助读者生成高效且可移植的 GLSL 结构体定义。

## 项目结构
与 GLSL 结构体相关的代码主要分布在以下两个层次：
- API 层（layout）：定义数据类型、元素类型、值表示与布局构建器，用于描述 CPU 侧的数据布局与语义。
- 后端生成层（glsl.generate）：将 API 层的布局描述转换为 GLSL 源码，包括结构体、统一块、顶点输入等。

```mermaid
graph TB
subgraph "API 层"
L["Layout / LayoutBuilder"]
ET["ElementType<br/>Scalar/Vector/Matrix/Array"]
VR["ValueRepr<br/>Float/Integer/UnsignedInteger"]
end
subgraph "GLSL 生成层"
GS["GlslStruct"]
GB["GlslBuilder"]
GE["GlslExpr"]
GUB["GlslUniformBlock"]
end
L --> GS
ET --> GS
VR --> GS
GB --> GS
GE --> GS
GS --> GUB
```

图表来源
- [Layout.java](file://common/src/api/java/dev/engine_room/flywheel/api/layout/Layout.java)
- [LayoutBuilder.java](file://common/src/api/java/dev/engine_room/flywheel/api/layout/LayoutBuilder.java)
- [ElementType.java](file://common/src/api/java/dev/engine_room/flywheel/api/layout/ElementType.java)
- [ScalarElementType.java](file://common/src/api/java/dev/engine_room/flywheel/api/layout/ScalarElementType.java)
- [VectorElementType.java](file://common/src/api/java/dev/engine_room/flywheel/api/layout/VectorElementType.java)
- [MatrixElementType.java](file://common/src/api/java/dev/engine_room/flywheel/api/layout/MatrixElementType.java)
- [ArrayElementType.java](file://common/src/api/java/dev/engine_room/flywheel/api/layout/ArrayElementType.java)
- [ValueRepr.java](file://common/src/api/java/dev/engine_room/flywheel/api/layout/ValueRepr.java)
- [FloatRepr.java](file://common/src/api/java/dev/engine_room/flywheel/api/layout/FloatRepr.java)
- [IntegerRepr.java](file://common/src/api/java/dev/engine_room/flywheel/api/layout/IntegerRepr.java)
- [UnsignedIntegerRepr.java](file://common/src/api/java/dev/engine_room/flywheel/api/layout/UnsignedIntegerRepr.java)
- [GlslStruct.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/generate/GlslStruct.java)
- [GlslBuilder.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/generate/GlslBuilder.java)
- [GlslExpr.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/generate/GlslExpr.java)
- [GlslUniformBlock.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/generate/GlslUniformBlock.java)

章节来源
- [Layout.java](file://common/src/api/java/dev/engine_room/flywheel/api/layout/Layout.java)
- [GlslStruct.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/generate/GlslStruct.java)

## 核心组件
- GlslStruct：负责将一组字段描述转换为 GLSL struct 文本，管理字段顺序、命名与必要的布局修饰。
- GlslBuilder：提供统一的 GLSL 源码构建能力，GlslStruct 在其上下文中生成结构体片段。
- GlslExpr：表达式抽象，用于在结构体初始化或访问时构造成员访问表达式。
- GlslUniformBlock：与结构体配合使用，将结构体作为 uniform block 或 buffer 内容输出。
- Layout/ElementType/ValueRepr：CPU 侧的布局与类型描述，驱动 GLSL 侧的类型映射与布局计算。

章节来源
- [GlslStruct.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/generate/GlslStruct.java)
- [GlslBuilder.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/generate/GlslBuilder.java)
- [GlslExpr.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/generate/GlslExpr.java)
- [GlslUniformBlock.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/generate/GlslUniformBlock.java)
- [Layout.java](file://common/src/api/java/dev/engine_room/flywheel/api/layout/Layout.java)
- [ElementType.java](file://common/src/api/java/dev/engine_room/flywheel/api/layout/ElementType.java)
- [ValueRepr.java](file://common/src/api/java/dev/engine_room/flywheel/api/layout/ValueRepr.java)

## 架构总览
下图展示了从 CPU 侧布局到 GLSL 结构体生成的关键流程：

```mermaid
sequenceDiagram
participant App as "应用/渲染管线"
participant LB as "LayoutBuilder"
participant LI as "LayoutInterpreter"
participant GS as "GlslStruct"
participant GB as "GlslBuilder"
participant GUB as "GlslUniformBlock"
App->>LB : "构建布局字段、类型、数组维度"
LB-->>App : "返回 Layout"
App->>LI : "解释布局对齐、偏移、布局规则"
LI-->>App : "布局元信息"
App->>GS : "传入字段描述与布局元信息"
GS->>GB : "生成结构体声明与初始化片段"
GS-->>GUB : "可选：绑定为 uniform/block 结构"
GUB-->>App : "输出 GLSL 源码片段"
```

图表来源
- [LayoutBuilder.java](file://common/src/api/java/dev/engine_room/flywheel/api/layout/LayoutBuilder.java)
- [LayoutInterpreter.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/compile/LayoutInterpreter.java)
- [GlslStruct.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/generate/GlslStruct.java)
- [GlslBuilder.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/generate/GlslBuilder.java)
- [GlslUniformBlock.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/generate/GlslUniformBlock.java)

## 详细组件分析

### GlslStruct：结构体生成机制
- 字段声明
  - 通过字段名与元素类型组合生成 GLSL 字段行，支持标量、向量、矩阵与数组。
  - 字段顺序由布局决定，确保与 CPU 侧一致。
- 类型映射
  - 标量与向量映射到 GLSL 基本类型族；矩阵按列主序展开；数组以方括号形式声明。
  - 浮点、整型与无符号整型根据 ValueRepr 选择对应 GLSL 基元。
- 内存对齐与布局控制
  - 依据布局解释器的结果插入必要的位置/偏移信息，保证跨平台一致性。
  - 对数组与嵌套结构体采用递归计算，维持整体对齐边界。
- 嵌套结构体与复杂类型
  - 嵌套结构体通过递归调用自身生成内联声明，保持层级可读性。
  - 数组字段支持多维与变长（由布局约束），生成时携带维度常量。
- 实例化与访问模式
  - 提供表达式构造方法，生成成员访问链（如 a.b.c[i]）。
  - 支持批量初始化表达式，便于在着色器中快速赋值。

```mermaid
classDiagram
class GlslStruct {
+声明结构体()
+添加字段(名称, 类型)
+生成初始化表达式()
+生成成员访问表达式()
+处理嵌套结构体()
+处理数组字段()
+对齐与布局控制()
}
class GlslBuilder {
+append(片段)
+indent()
+dedent()
}
class GlslExpr {
+成员访问(对象, 成员)
+索引访问(表达式, 索引)
+构造函数调用(类型, 参数)
}
class GlslUniformBlock {
+绑定结构体()
+输出块声明()
}
GlslStruct --> GlslBuilder : "使用"
GlslStruct --> GlslExpr : "生成表达式"
GlslStruct --> GlslUniformBlock : "可选绑定"
```

图表来源
- [GlslStruct.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/generate/GlslStruct.java)
- [GlslBuilder.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/generate/GlslBuilder.java)
- [GlslExpr.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/generate/GlslExpr.java)
- [GlslUniformBlock.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/generate/GlslUniformBlock.java)

章节来源
- [GlslStruct.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/generate/GlslStruct.java)
- [GlslBuilder.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/generate/GlslBuilder.java)
- [GlslExpr.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/generate/GlslExpr.java)
- [GlslUniformBlock.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/generate/GlslUniformBlock.java)

### 类型系统与布局：ElementType 与 ValueRepr
- ElementType
  - ScalarElementType：标量类型（int、float、uint 等）。
  - VectorElementType：向量类型（vec2/3/4、ivec2/3/4、uvec2/3/4）。
  - MatrixElementType：矩阵类型（mat2/3/4）。
  - ArrayElementType：数组类型，包含元素类型与长度。
- ValueRepr
  - FloatRepr：浮点表示（单精度/双精度选择）。
  - IntegerRepr：有符号整型表示。
  - UnsignedIntegerRepr：无符号整型表示。
- 布局解释
  - LayoutInterpreter 根据上述类型与排列规则计算偏移、对齐与步长，确保 CPU/GPU 一致。

```mermaid
classDiagram
class ElementType {
<<interface>>
}
class ScalarElementType {
+toGlslType()
+size()
}
class VectorElementType {
+dimensions()
+toGlslType()
}
class MatrixElementType {
+rows()
+cols()
+toGlslType()
}
class ArrayElementType {
+elementType()
+length()
}
class ValueRepr {
<<interface>>
}
class FloatRepr {
+precision()
}
class IntegerRepr {
+bitWidth()
}
class UnsignedIntegerRepr {
+bitWidth()
}
class LayoutInterpreter {
+computeOffset(field)
+computeAlignment(type)
+validateLayout(layout)
}
ElementType <|.. ScalarElementType
ElementType <|.. VectorElementType
ElementType <|.. MatrixElementType
ElementType <|.. ArrayElementType
ValueRepr <|.. FloatRepr
ValueRepr <|.. IntegerRepr
ValueRepr <|.. UnsignedIntegerRepr
LayoutInterpreter --> ElementType : "解释"
LayoutInterpreter --> ValueRepr : "解析"
```

图表来源
- [ElementType.java](file://common/src/api/java/dev/engine_room/flywheel/api/layout/ElementType.java)
- [ScalarElementType.java](file://common/src/api/java/dev/engine_room/flywheel/api/layout/ScalarElementType.java)
- [VectorElementType.java](file://common/src/api/java/dev/engine_room/flywheel/api/layout/VectorElementType.java)
- [MatrixElementType.java](file://common/src/api/java/dev/engine_room/flywheel/api/layout/MatrixElementType.java)
- [ArrayElementType.java](file://common/src/api/java/dev/engine_room/flywheel/api/layout/ArrayElementType.java)
- [ValueRepr.java](file://common/src/api/java/dev/engine_room/flywheel/api/layout/ValueRepr.java)
- [FloatRepr.java](file://common/src/api/java/dev/engine_room/flywheel/api/layout/FloatRepr.java)
- [IntegerRepr.java](file://common/src/api/java/dev/engine_room/flywheel/api/layout/IntegerRepr.java)
- [UnsignedIntegerRepr.java](file://common/src/api/java/dev/engine_room/flywheel/api/layout/UnsignedIntegerRepr.java)
- [LayoutInterpreter.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/compile/LayoutInterpreter.java)

章节来源
- [ElementType.java](file://common/src/api/java/dev/engine_room/flywheel/api/layout/ElementType.java)
- [ValueRepr.java](file://common/src/api/java/dev/engine_room/flywheel/api/layout/ValueRepr.java)
- [LayoutInterpreter.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/compile/LayoutInterpreter.java)

### 结构体生成流程图
```mermaid
flowchart TD
Start(["开始"]) --> BuildLayout["构建布局字段、类型、数组"]
BuildLayout --> Interpret["解释布局对齐、偏移"]
Interpret --> Validate{"布局有效？"}
Validate --> |否| Error["抛出布局错误"]
Validate --> |是| GenStruct["生成结构体声明"]
GenStruct --> GenInit["生成初始化表达式"]
GenInit --> GenAccess["生成成员访问表达式"]
GenAccess --> BindUB["可选：绑定为 uniform/block"]
BindUB --> Output["输出 GLSL 片段"]
Output --> End(["结束"])
Error --> End
```

图表来源
- [LayoutBuilder.java](file://common/src/api/java/dev/engine_room/flywheel/api/layout/LayoutBuilder.java)
- [LayoutInterpreter.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/compile/LayoutInterpreter.java)
- [GlslStruct.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/generate/GlslStruct.java)
- [GlslBuilder.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/generate/GlslBuilder.java)
- [GlslUniformBlock.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/generate/GlslUniformBlock.java)

## 依赖关系分析
- GlslStruct 依赖 GlslBuilder 进行源码拼接，依赖 GlslExpr 构造访问与初始化表达式。
- GlslStruct 与 GlslUniformBlock 协作，将结构体作为统一块或缓冲体输出。
- 类型系统（ElementType/ValueRepr）与布局解释器（LayoutInterpreter）共同决定 GLSL 侧的类型与布局。

```mermaid
graph LR
GS["GlslStruct"] --> GB["GlslBuilder"]
GS --> GE["GlslExpr"]
GS --> GUB["GlslUniformBlock"]
GS --> ET["ElementType"]
GS --> VR["ValueRepr"]
GS --> LI["LayoutInterpreter"]
```

图表来源
- [GlslStruct.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/generate/GlslStruct.java)
- [GlslBuilder.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/generate/GlslBuilder.java)
- [GlslExpr.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/generate/GlslExpr.java)
- [GlslUniformBlock.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/generate/GlslUniformBlock.java)
- [ElementType.java](file://common/src/api/java/dev/engine_room/flywheel/api/layout/ElementType.java)
- [ValueRepr.java](file://common/src/api/java/dev/engine_room/flywheel/api/layout/ValueRepr.java)
- [LayoutInterpreter.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/compile/LayoutInterpreter.java)

章节来源
- [GlslStruct.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/generate/GlslStruct.java)
- [LayoutInterpreter.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/compile/LayoutInterpreter.java)

## 性能考量
- 避免不必要的嵌套层级：过深的嵌套会增加访问开销与编译复杂度，建议在合理范围内扁平化结构体。
- 数组维度优化：尽量使用固定长度数组，减少运行时动态索引带来的分支与缓存不命中。
- 类型选择：优先使用 vec3/vec4 而非多个标量，利用 GPU 向量化优势；矩阵按列主序组织以减少重排。
- 布局对齐：遵循平台默认对齐规则，避免手动填充导致的额外内存占用。

[本节为通用指导，不直接分析具体文件]

## 故障排查指南
- 布局不一致
  - 现象：CPU/GPU 数据错位或着色器读取异常。
  - 排查：检查 LayoutInterpreter 的输出与 GlslStruct 的字段顺序是否一致；确认数组长度与维度正确。
- 类型映射错误
  - 现象：GLSL 编译错误或运行时数据截断。
  - 排查：核对 ValueRepr 与 ElementType 的选择是否符合预期；确认浮点精度与整型位宽设置。
- 访问表达式错误
  - 现象：着色器中对结构体成员的访问失败。
  - 排查：检查 GlslExpr 生成的成员访问链是否正确；确认索引表达式类型与范围合法。

章节来源
- [LayoutInterpreter.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/compile/LayoutInterpreter.java)
- [GlslExpr.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/generate/GlslExpr.java)
- [GlslStruct.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/generate/GlslStruct.java)

## 结论
GlslStruct 在 Flywheel 中承担了将 CPU 侧布局描述转化为高效 GLSL 结构体的关键职责。通过与类型系统、布局解释器以及源码构建器的协同工作，它确保了字段声明、类型映射、内存对齐与布局控制的准确性与可移植性。合理使用嵌套结构体、数组字段与复杂数据类型，并结合实例化与访问模式的最佳实践，可以生成既高效又易维护的 GLSL 结构体定义。

[本节为总结性内容，不直接分析具体文件]

## 附录
- 最佳实践清单
  - 明确字段顺序与布局约束，避免隐式填充。
  - 优先使用向量与矩阵类型以提升并行度。
  - 固定数组长度，减少运行时不确定性。
  - 在必要时使用 uniform/block 封装结构体，简化绑定与管理。
- 参考路径
  - 布局构建：[LayoutBuilder.java](file://common/src/api/java/dev/engine_room/flywheel/api/layout/LayoutBuilder.java)
  - 布局解释：[LayoutInterpreter.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/compile/LayoutInterpreter.java)
  - 结构体生成：[GlslStruct.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/generate/GlslStruct.java)
  - 表达式构造：[GlslExpr.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/generate/GlslExpr.java)
  - 统一块绑定：[GlslUniformBlock.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/glsl/generate/GlslUniformBlock.java)

[本节为补充信息，不直接分析具体文件]