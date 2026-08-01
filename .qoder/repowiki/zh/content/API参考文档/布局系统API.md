# 布局系统API

<cite>
**本文引用的文件**
- [Layout.java](file://common/src/api/java/dev/engine_room/flywheel/api/layout/Layout.java)
- [LayoutBuilder.java](file://common/src/api/java/dev/engine_room/flywheel/api/layout/LayoutBuilder.java)
- [ElementType.java](file://common/src/api/java/dev/engine_room/flywheel/api/layout/ElementType.java)
- [ScalarElementType.java](file://common/src/api/java/dev/engine_room/flywheel/api/layout/ScalarElementType.java)
- [VectorElementType.java](file://common/src/api/java/dev/engine_room/flywheel/api/layout/VectorElementType.java)
- [MatrixElementType.java](file://common/src/api/java/dev/engine_room/flywheel/api/layout/MatrixElementType.java)
- [ArrayElementType.java](file://common/src/api/java/dev/engine_room/flywheel/api/layout/ArrayElementType.java)
- [FloatRepr.java](file://common/src/api/java/dev/engine_room/flywheel/api/layout/FloatRepr.java)
- [IntegerRepr.java](file://common/src/api/java/dev/engine_room/flywheel/api/layout/IntegerRepr.java)
- [UnsignedIntegerRepr.java](file://common/src/api/java/dev/engine_room/flywheel/api/layout/UnsignedIntegerRepr.java)
- [ValueRepr.java](file://common/src/api/java/dev/engine_room/flywheel/api/layout/ValueRepr.java)
- [LayoutImpl.java](file://common/src/main/java/dev/engine_room/flywheel/impl/layout/LayoutImpl.java)
- [LayoutBuilderImpl.java](file://common/src/main/java/dev/engine_room/flywheel/impl/layout/LayoutBuilderImpl.java)
- [ScalarElementTypeImpl.java](file://common/src/main/java/dev/engine_room/flywheel/impl/layout/ScalarElementTypeImpl.java)
- [VectorElementTypeImpl.java](file://common/src/main/java/dev/engine_room/flywheel/impl/layout/VectorElementTypeImpl.java)
- [MatrixElementTypeImpl.java](file://common/src/main/java/dev/engine_room/flywheel/impl/layout/MatrixElementTypeImpl.java)
- [ArrayElementTypeImpl.java](file://common/src/main/java/dev/engine_room/flywheel/impl/layout/ArrayElementTypeImpl.java)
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
本文件为 Flywheel 布局系统 API 的详细文档，聚焦于顶点布局定义能力：字段排列、内存对齐与填充、构建器模式的使用方式，以及数值表示（浮点、整数、无符号整数）的配置选项。同时解释抽象类型 ElementType 及其具体实现 ScalarElementType、VectorElementType、MatrixElementType、ArrayElementType 的区别与用法，并给出复杂顶点布局的完整示例路径说明，帮助读者理解布局与着色器的对应关系及编译时验证机制。

## 项目结构
布局系统由 API 层与实现层组成：
- API 层位于 common/src/api/.../layout，提供面向用户的接口与枚举。
- 实现层位于 common/src/main/.../impl/layout，提供具体的布局计算、校验与对象构造。

```mermaid
graph TB
subgraph "API"
L["Layout"]
LB["LayoutBuilder"]
ET["ElementType"]
SET["ScalarElementType"]
VET["VectorElementType"]
MET["MatrixElementType"]
AET["ArrayElementType"]
VR["ValueRepr"]
FR["FloatRepr"]
IR["IntegerRepr"]
UIR["UnsignedIntegerRepr"]
end
subgraph "实现"
LI["LayoutImpl"]
LBI["LayoutBuilderImpl"]
SETI["ScalarElementTypeImpl"]
VETI["VectorElementTypeImpl"]
METI["MatrixElementTypeImpl"]
AETI["ArrayElementTypeImpl"]
end
L --> LI
LB --> LBI
ET --> SET
ET --> VET
ET --> MET
ET --> AET
VR --> FR
VR --> IR
VR --> UIR
LBI --> LI
LBI --> SETI
LBI --> VETI
LBI --> METI
LBI --> AETI
```

图表来源
- [Layout.java:1-35](file://common/src/api/java/dev/engine_room/flywheel/api/layout/Layout.java#L1-L35)
- [LayoutBuilder.java:1-32](file://common/src/api/java/dev/engine_room/flywheel/api/layout/LayoutBuilder.java#L1-L32)
- [ElementType.java:1-8](file://common/src/api/java/dev/engine_room/flywheel/api/layout/ElementType.java#L1-L8)
- [ScalarElementType.java:1-9](file://common/src/api/java/dev/engine_room/flywheel/api/layout/ScalarElementType.java#L1-L9)
- [VectorElementType.java:1-13](file://common/src/api/java/dev/engine_room/flywheel/api/layout/VectorElementType.java#L1-L13)
- [MatrixElementType.java:1-16](file://common/src/api/java/dev/engine_room/flywheel/api/layout/MatrixElementType.java#L1-L16)
- [ArrayElementType.java:1-13](file://common/src/api/java/dev/engine_room/flywheel/api/layout/ArrayElementType.java#L1-L13)
- [FloatRepr.java:1-29](file://common/src/api/java/dev/engine_room/flywheel/api/layout/FloatRepr.java#L1-L29)
- [IntegerRepr.java:1-19](file://common/src/api/java/dev/engine_room/flywheel/api/layout/IntegerRepr.java#L1-L19)
- [UnsignedIntegerRepr.java:1-19](file://common/src/api/java/dev/engine_room/flywheel/api/layout/UnsignedIntegerRepr.java#L1-L19)
- [LayoutImpl.java:1-83](file://common/src/main/java/dev/engine_room/flywheel/impl/layout/LayoutImpl.java#L1-L83)
- [LayoutBuilderImpl.java:1-247](file://common/src/main/java/dev/engine_room/flywheel/impl/layout/LayoutBuilderImpl.java#L1-L247)
- [ScalarElementTypeImpl.java:1-11](file://common/src/main/java/dev/engine_room/flywheel/impl/layout/ScalarElementTypeImpl.java#L1-L11)
- [VectorElementTypeImpl.java:1-18](file://common/src/main/java/dev/engine_room/flywheel/impl/layout/VectorElementTypeImpl.java#L1-L18)
- [MatrixElementTypeImpl.java:1-21](file://common/src/main/java/dev/engine_room/flywheel/impl/layout/MatrixElementTypeImpl.java#L1-L21)
- [ArrayElementTypeImpl.java:1-17](file://common/src/main/java/dev/engine_room/flywheel/impl/layout/ArrayElementTypeImpl.java#L1-L17)

章节来源
- [Layout.java:1-35](file://common/src/api/java/dev/engine_room/flywheel/api/layout/Layout.java#L1-L35)
- [LayoutBuilder.java:1-32](file://common/src/api/java/dev/engine_room/flywheel/api/layout/LayoutBuilder.java#L1-L32)

## 核心组件
- Layout：描述顶点缓冲中各字段的布局信息，包含元素列表、按名称映射、整体字节大小与对齐要求。
- LayoutBuilder：构建器接口，用于以链式方式声明标量、向量、矩阵及其数组，最终生成不可变的 Layout。
- ElementType 体系：抽象数据类型，包括标量、向量、矩阵、数组四类，统一提供字节大小与对齐信息。
- ValueRepr 体系：数值表示枚举，包括 FloatRepr、IntegerRepr、UnsignedIntegerRepr，用于指定底层存储宽度与语义。

章节来源
- [Layout.java:1-35](file://common/src/api/java/dev/engine_room/flywheel/api/layout/Layout.java#L1-L35)
- [LayoutBuilder.java:1-32](file://common/src/api/java/dev/engine_room/flywheel/api/layout/LayoutBuilder.java#L1-L32)
- [ElementType.java:1-8](file://common/src/api/java/dev/engine_room/flywheel/api/layout/ElementType.java#L1-L8)
- [ValueRepr.java:1-6](file://common/src/api/java/dev/engine_room/flywheel/api/layout/ValueRepr.java#L1-L6)

## 架构总览
布局系统的核心流程是“声明—校验—构建”：
- 通过 LayoutBuilder 链式声明字段与类型；
- 在 build() 阶段进行命名合法性、关键字冲突、重复名等编译期校验；
- 生成不可变 Layout，内含每个元素的偏移、填充、整体大小与对齐。

```mermaid
sequenceDiagram
participant U as "用户代码"
participant B as "LayoutBuilder"
participant BI as "LayoutBuilderImpl"
participant E as "ElementType*"
participant L as "Layout"
participant LI as "LayoutImpl"
U->>B : scalar/vector/matrix/array(...)
B->>BI : 调用对应方法
BI->>E : 创建具体元素类型实例
BI->>BI : 累积元素并计算偏移/填充
U->>B : build()
B->>BI : 执行命名校验与去重
BI->>LI : 构造不可变 Layout
BI-->>U : 返回 Layout
```

图表来源
- [LayoutBuilder.java:1-32](file://common/src/api/java/dev/engine_room/flywheel/api/layout/LayoutBuilder.java#L1-L32)
- [LayoutBuilderImpl.java:1-247](file://common/src/main/java/dev/engine_room/flywheel/impl/layout/LayoutBuilderImpl.java#L1-L247)
- [LayoutImpl.java:1-83](file://common/src/main/java/dev/engine_room/flywheel/impl/layout/LayoutImpl.java#L1-L83)

## 详细组件分析

### Layout 与 Element
- Layout 提供 elements() 与 asMap() 访问所有字段及其类型；byteSize() 与 byteAlignment() 提供整体布局约束。
- Element 暴露 name、type、byteOffset、paddedByteSize、paddingByteSize，便于精确描述每个字段的内存布局。

```mermaid
classDiagram
class Layout {
+elements() Element[]
+asMap() Map~String,Element~
+byteSize() int
+byteAlignment() int
}
class Element {
+name() String
+type() ElementType
+byteOffset() int
+paddedByteSize() int
+paddingByteSize() int
}
class LayoutImpl {
-elements : Element[]
-map : Map~String,Element~
-byteSize : int
-byteAlignment : int
}
class ElementImpl {
+name : String
+type : ElementType
+byteOffset : int
+paddedByteSize : int
+paddingByteSize : int
}
Layout <|.. LayoutImpl
Element <|.. ElementImpl
```

图表来源
- [Layout.java:1-35](file://common/src/api/java/dev/engine_room/flywheel/api/layout/Layout.java#L1-L35)
- [LayoutImpl.java:1-83](file://common/src/main/java/dev/engine_room/flywheel/impl/layout/LayoutImpl.java#L1-L83)

章节来源
- [Layout.java:1-35](file://common/src/api/java/dev/engine_room/flywheel/api/layout/Layout.java#L1-L35)
- [LayoutImpl.java:1-83](file://common/src/main/java/dev/engine_room/flywheel/impl/layout/LayoutImpl.java#L1-L83)

### LayoutBuilder 构建器模式
- 支持标量、向量、矩阵及其数组的链式声明；build() 生成不可变 Layout。
- 内部维护未填充元素与最大对齐，逐元素计算偏移与填充，确保跨平台一致的布局。

```mermaid
flowchart TD
Start(["开始"]) --> AddElem["添加元素<br/>scalar/vector/matrix/array"]
AddElem --> PadLast{"是否有上一个元素?"}
PadLast --> |是| Align["按当前元素对齐要求<br/>计算填充与偏移"]
PadLast --> |否| InitOff["初始偏移=0"]
Align --> Append["追加已填充元素"]
InitOff --> Append
Append --> Next{"继续添加?"}
Next --> |是| AddElem
Next --> |否| Build["build(): 校验名称/关键字/重复名"]
Build --> CreateLayout["构造 LayoutImpl"]
CreateLayout --> End(["结束"])
```

图表来源
- [LayoutBuilderImpl.java:1-247](file://common/src/main/java/dev/engine_room/flywheel/impl/layout/LayoutBuilderImpl.java#L1-L247)

章节来源
- [LayoutBuilder.java:1-32](file://common/src/api/java/dev/engine_room/flywheel/api/layout/LayoutBuilder.java#L1-L32)
- [LayoutBuilderImpl.java:1-247](file://common/src/main/java/dev/engine_room/flywheel/impl/layout/LayoutBuilderImpl.java#L1-L247)

### ElementType 抽象与具体类型
- ElementType：统一提供 byteSize() 与 byteAlignment()。
- ScalarElementType：基于 ValueRepr 的单值类型。
- VectorElementType：基于 ValueRepr 的向量，维度 2–4。
- MatrixElementType：基于 FloatRepr 的矩阵，行列 2–4。
- ArrayElementType：嵌套任意 ElementType，长度 1–256。

```mermaid
classDiagram
class ElementType {
<<interface>>
+byteSize() int
+byteAlignment() int
}
class ScalarElementType {
<<interface>>
+repr() ValueRepr
}
class VectorElementType {
<<interface>>
+repr() ValueRepr
+size() int
}
class MatrixElementType {
<<interface>>
+repr() FloatRepr
+rows() int
+columns() int
}
class ArrayElementType {
<<interface>>
+innerType() ElementType
+length() int
}
class ScalarElementTypeImpl {
+repr : ValueRepr
+byteSize : int
+byteAlignment : int
}
class VectorElementTypeImpl {
+repr : ValueRepr
+size : int
+byteSize : int
+byteAlignment : int
}
class MatrixElementTypeImpl {
+repr : FloatRepr
+rows : int
+columns : int
+byteSize : int
+byteAlignment : int
}
class ArrayElementTypeImpl {
+innerType : ElementType
+length : int
+byteSize : int
+byteAlignment : int
}
ElementType <|-- ScalarElementType
ElementType <|-- VectorElementType
ElementType <|-- MatrixElementType
ElementType <|-- ArrayElementType
ScalarElementType <|-- ScalarElementTypeImpl
VectorElementType <|-- VectorElementTypeImpl
MatrixElementType <|-- MatrixElementTypeImpl
ArrayElementType <|-- ArrayElementTypeImpl
```

图表来源
- [ElementType.java:1-8](file://common/src/api/java/dev/engine_room/flywheel/api/layout/ElementType.java#L1-L8)
- [ScalarElementType.java:1-9](file://common/src/api/java/dev/engine_room/flywheel/api/layout/ScalarElementType.java#L1-L9)
- [VectorElementType.java:1-13](file://common/src/api/java/dev/engine_room/flywheel/api/layout/VectorElementType.java#L1-L13)
- [MatrixElementType.java:1-16](file://common/src/api/java/dev/engine_room/flywheel/api/layout/MatrixElementType.java#L1-L16)
- [ArrayElementType.java:1-13](file://common/src/api/java/dev/engine_room/flywheel/api/layout/ArrayElementType.java#L1-L13)
- [ScalarElementTypeImpl.java:1-11](file://common/src/main/java/dev/engine_room/flywheel/impl/layout/ScalarElementTypeImpl.java#L1-L11)
- [VectorElementTypeImpl.java:1-18](file://common/src/main/java/dev/engine_room/flywheel/impl/layout/VectorElementTypeImpl.java#L1-L18)
- [MatrixElementTypeImpl.java:1-21](file://common/src/main/java/dev/engine_room/flywheel/impl/layout/MatrixElementTypeImpl.java#L1-L21)
- [ArrayElementTypeImpl.java:1-17](file://common/src/main/java/dev/engine_room/flywheel/impl/layout/ArrayElementTypeImpl.java#L1-L17)

章节来源
- [ElementType.java:1-8](file://common/src/api/java/dev/engine_room/flywheel/api/layout/ElementType.java#L1-L8)
- [ScalarElementType.java:1-9](file://common/src/api/java/dev/engine_room/flywheel/api/layout/ScalarElementType.java#L1-L9)
- [VectorElementType.java:1-13](file://common/src/api/java/dev/engine_room/flywheel/api/layout/VectorElementType.java#L1-L13)
- [MatrixElementType.java:1-16](file://common/src/api/java/dev/engine_room/flywheel/api/layout/MatrixElementType.java#L1-L16)
- [ArrayElementType.java:1-13](file://common/src/api/java/dev/engine_room/flywheel/api/layout/ArrayElementType.java#L1-L13)
- [ScalarElementTypeImpl.java:1-11](file://common/src/main/java/dev/engine_room/flywheel/impl/layout/ScalarElementTypeImpl.java#L1-L11)
- [VectorElementTypeImpl.java:1-18](file://common/src/main/java/dev/engine_room/flywheel/impl/layout/VectorElementTypeImpl.java#L1-L18)
- [MatrixElementTypeImpl.java:1-21](file://common/src/main/java/dev/engine_room/flywheel/impl/layout/MatrixElementTypeImpl.java#L1-L21)
- [ArrayElementTypeImpl.java:1-17](file://common/src/main/java/dev/engine_room/flywheel/impl/layout/ArrayElementTypeImpl.java#L1-L17)

### 数值表示：FloatRepr、IntegerRepr、UnsignedIntegerRepr
- ValueRepr：统一的数值表示接口，提供 byteSize()。
- FloatRepr：涵盖多种整型与浮点表示，包括归一化与无符号变体，常用于顶点属性。
- IntegerRepr：有符号整型（byte/short/int）。
- UnsignedIntegerRepr：无符号整型（unsigned byte/short/int），用于需要无符号语义的属性。

```mermaid
classDiagram
class ValueRepr {
<<interface>>
+byteSize() int
}
class FloatRepr {
+BYTE
+NORMALIZED_BYTE
+UNSIGNED_BYTE
+NORMALIZED_UNSIGNED_BYTE
+SHORT
+NORMALIZED_SHORT
+UNSIGNED_SHORT
+NORMALIZED_UNSIGNED_SHORT
+INT
+NORMALIZED_INT
+UNSIGNED_INT
+NORMALIZED_UNSIGNED_INT
+FLOAT
+byteSize() int
}
class IntegerRepr {
+BYTE
+SHORT
+INT
+byteSize() int
}
class UnsignedIntegerRepr {
+UNSIGNED_BYTE
+UNSIGNED_SHORT
+UNSIGNED_INT
+byteSize() int
}
ValueRepr <|.. FloatRepr
ValueRepr <|.. IntegerRepr
ValueRepr <|.. UnsignedIntegerRepr
```

图表来源
- [ValueRepr.java:1-6](file://common/src/api/java/dev/engine_room/flywheel/api/layout/ValueRepr.java#L1-L6)
- [FloatRepr.java:1-29](file://common/src/api/java/dev/engine_room/flywheel/api/layout/FloatRepr.java#L1-L29)
- [IntegerRepr.java:1-19](file://common/src/api/java/dev/engine_room/flywheel/api/layout/IntegerRepr.java#L1-L19)
- [UnsignedIntegerRepr.java:1-19](file://common/src/api/java/dev/engine_room/flywheel/api/layout/UnsignedIntegerRepr.java#L1-L19)

章节来源
- [ValueRepr.java:1-6](file://common/src/api/java/dev/engine_room/flywheel/api/layout/ValueRepr.java#L1-L6)
- [FloatRepr.java:1-29](file://common/src/api/java/dev/engine_room/flywheel/api/layout/FloatRepr.java#L1-L29)
- [IntegerRepr.java:1-19](file://common/src/api/java/dev/engine_room/flywheel/api/layout/IntegerRepr.java#L1-L19)
- [UnsignedIntegerRepr.java:1-19](file://common/src/api/java/dev/engine_room/flywheel/api/layout/UnsignedIntegerRepr.java#L1-L19)

### 布局与着色器的对应关系与编译时验证
- 名称合法性：禁止 GLSL/Vulkan 关键字、保留字；必须以字母开头，仅含字母、数字、下划线；禁止以 gl_ 或 flw_ 前缀（不区分大小写）；长度限制。
- 唯一性：同一布局内元素名必须唯一。
- 这些校验在 LayoutBuilderImpl.build() 中集中执行，确保生成的布局可直接映射到着色器输入而无需运行时修正。

章节来源
- [LayoutBuilderImpl.java:180-225](file://common/src/main/java/dev/engine_room/flywheel/impl/layout/LayoutBuilderImpl.java#L180-L225)
- [Layout.java:11](file://common/src/api/java/dev/engine_room/flywheel/api/layout/Layout.java#L11)

### 复杂顶点布局示例（多组件、嵌套结构与跨平台兼容）
以下示例展示如何组合标量、向量、矩阵与数组，形成复杂顶点布局，并确保跨平台一致的对齐与填充：
- 位置：vec3（float）
- 法线：vec3（float）
- 颜色：vec4（normalized unsigned byte）
- 纹理坐标：vec2（float）
- 骨骼权重数组：array<float, 4>
- 骨骼索引数组：array<unsigned int, 4>
- 变换矩阵：mat4（float）

使用步骤（以路径引用代替代码内容）：
- 使用 LayoutBuilder.create() 获取构建器
- 依次调用 vector/scalar/matrix/array 等方法声明字段与类型
- 调用 build() 生成 Layout
- 通过 Layout.elements()/asMap() 检查偏移与填充
- 将 Layout 与着色器中的 in 变量一一对应

参考路径
- [LayoutBuilder.java:1-32](file://common/src/api/java/dev/engine_room/flywheel/api/layout/LayoutBuilder.java#L1-L32)
- [LayoutImpl.java:1-83](file://common/src/main/java/dev/engine_room/flywheel/impl/layout/LayoutImpl.java#L1-L83)

章节来源
- [LayoutBuilder.java:1-32](file://common/src/api/java/dev/engine_room/flywheel/api/layout/LayoutBuilder.java#L1-L32)
- [LayoutImpl.java:1-83](file://common/src/main/java/dev/engine_room/flywheel/impl/layout/LayoutImpl.java#L1-L83)

## 依赖关系分析
- API 层与实现层解耦：API 只暴露接口与枚举，实现类负责布局计算与校验。
- 构建器依赖具体元素类型工厂方法，保证类型安全与范围校验。
- 布局对象不可变，提升线程安全性与可缓存性。

```mermaid
graph LR
LB["LayoutBuilder"] --> LBI["LayoutBuilderImpl"]
LBI --> SETI["ScalarElementTypeImpl"]
LBI --> VETI["VectorElementTypeImpl"]
LBI --> METI["MatrixElementTypeImpl"]
LBI --> AETI["ArrayElementTypeImpl"]
LBI --> LI["LayoutImpl"]
LI --> Elements["List<Element>"]
LI --> MapEl["Map<String,Element>"]
```

图表来源
- [LayoutBuilder.java:1-32](file://common/src/api/java/dev/engine_room/flywheel/api/layout/LayoutBuilder.java#L1-L32)
- [LayoutBuilderImpl.java:1-247](file://common/src/main/java/dev/engine_room/flywheel/impl/layout/LayoutBuilderImpl.java#L1-L247)
- [LayoutImpl.java:1-83](file://common/src/main/java/dev/engine_room/flywheel/impl/layout/LayoutImpl.java#L1-L83)

章节来源
- [LayoutBuilderImpl.java:1-247](file://common/src/main/java/dev/engine_room/flywheel/impl/layout/LayoutBuilderImpl.java#L1-L247)
- [LayoutImpl.java:1-83](file://common/src/main/java/dev/engine_room/flywheel/impl/layout/LayoutImpl.java#L1-L83)

## 性能考量
- 布局构建仅在初始化阶段执行，结果不可变且可复用。
- 使用 FastUtil 集合优化名称映射与查找，减少哈希开销。
- 合理的字段顺序可减少填充浪费，提高带宽利用率。
- 避免过长的元素名，降低字符串处理成本。

[本节为通用指导，不直接分析具体文件]

## 故障排查指南
常见错误与定位：
- 名称非法：包含 GLSL/Vulkan 关键字、非字母开头、包含非法字符、长度超限、以 gl_/flw_ 前缀。
- 名称重复：同一布局内出现同名元素。
- 类型参数越界：向量维度不在 [2,4]，矩阵行列不在 [2,4]，数组长度不在 [1,256]。
- 解决建议：
  - 检查元素命名是否符合规则；
  - 调整字段顺序以减少填充；
  - 确认类型参数在允许范围内。

章节来源
- [LayoutBuilderImpl.java:180-225](file://common/src/main/java/dev/engine_room/flywheel/impl/layout/LayoutBuilderImpl.java#L180-L225)
- [VectorElementTypeImpl.java:10-16](file://common/src/main/java/dev/engine_room/flywheel/impl/layout/VectorElementTypeImpl.java#L10-L16)
- [MatrixElementTypeImpl.java:10-19](file://common/src/main/java/dev/engine_room/flywheel/impl/layout/MatrixElementTypeImpl.java#L10-L19)
- [ArrayElementTypeImpl.java:9-15](file://common/src/main/java/dev/engine_room/flywheel/impl/layout/ArrayElementTypeImpl.java#L9-L15)

## 结论
布局系统通过清晰的 API 与严格的实现校验，提供了稳定、可移植的顶点布局定义能力。借助构建器模式与丰富的数值表示，开发者可以高效地描述复杂的顶点数据，并与着色器保持强一致性。建议在定义布局时关注字段顺序与类型选择，以获得更优的内存布局与渲染性能。

## 附录
- 术语对照：
  - 标量：单值类型（如 float、int）
  - 向量：多维同值类型（如 vec2/vec3/vec4）
  - 矩阵：二维同值类型（如 mat2/mat3/mat4）
  - 数组：同类型元素的线性序列
- 最佳实践：
  - 优先将大对齐类型放在前面，减少填充；
  - 使用 normalized 表示颜色等范围受限的数据；
  - 对骨骼权重与索引分别使用 float 与 unsigned int，兼顾精度与空间。

[本节为概念性补充，不直接分析具体文件]