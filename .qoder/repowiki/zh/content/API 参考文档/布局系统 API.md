# 布局系统 API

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
10. [附录：自定义顶点布局示例](#附录自定义顶点布局示例)

## 简介
本参考文档聚焦 Flywheel 的布局系统 API，围绕 Layout 接口与 LayoutBuilder 构建器模式，系统性说明顶点布局定义、内存布局控制（字节大小、对齐、填充）、元素类型体系（标量、向量、矩阵、数组）以及数值表示配置（浮点、有符号整数、无符号整数）。文档同时提供完整的代码示例路径，帮助读者快速上手自定义顶点布局的定义与配置。

## 项目结构
布局系统 API 位于 common 模块的 api/layout 包中，实现位于 impl/layout 包中。API 层通过 sealed interface 约束类型体系，实现层负责具体的内存布局计算与校验。

```mermaid
graph TB
subgraph "API 层"
A["Layout 接口"]
B["LayoutBuilder 接口"]
C["ElementType 体系<br/>Scalar/Vector/Matrix/Array"]
D["ValueRepr 体系<br/>FloatRepr / IntegerRepr / UnsignedIntegerRepr"]
end
subgraph "实现层"
E["LayoutImpl"]
F["LayoutBuilderImpl"]
G["ScalarElementTypeImpl"]
H["VectorElementTypeImpl"]
I["MatrixElementTypeImpl"]
J["ArrayElementTypeImpl"]
end
A --> E
B --> F
C --> G
C --> H
C --> I
C --> J
D --> G
D --> H
D --> I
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
- Layout：描述顶点布局的只读视图，包含元素列表、按名称映射、整体字节大小与对齐。
- LayoutBuilder：构建器，用于顺序添加元素并自动处理对齐与填充，最终生成不可变 Layout。
- ElementType 体系：标量、向量、矩阵、数组四种元素类型，统一提供字节大小与对齐信息。
- ValueRepr 体系：数值表示枚举，涵盖浮点、有符号整数、无符号整数三种表示。

章节来源
- [Layout.java:1-35](file://common/src/api/java/dev/engine_room/flywheel/api/layout/Layout.java#L1-L35)
- [LayoutBuilder.java:1-32](file://common/src/api/java/dev/engine_room/flywheel/api/layout/LayoutBuilder.java#L1-L32)
- [ElementType.java:1-8](file://common/src/api/java/dev/engine_room/flywheel/api/layout/ElementType.java#L1-L8)
- [ValueRepr.java:1-6](file://common/src/api/java/dev/engine_room/flywheel/api/layout/ValueRepr.java#L1-L6)

## 架构总览
下图展示 API 与实现的交互关系，以及布局构建过程中的关键步骤。

```mermaid
classDiagram
class Layout {
+elements() Element[]
+asMap() Map~String, Element~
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
class LayoutBuilder {
+scalar(name, repr) LayoutBuilder
+vector(name, repr, size) LayoutBuilder
+matrix(name, repr, rows, cols) LayoutBuilder
+matrix(name, repr, size) LayoutBuilder
+scalarArray(name, repr, length) LayoutBuilder
+vectorArray(name, repr, size, length) LayoutBuilder
+matrixArray(name, repr, rows, cols, length) LayoutBuilder
+matrixArray(name, repr, size, length) LayoutBuilder
+build() Layout
}
class ElementType
class ScalarElementType
class VectorElementType
class MatrixElementType
class ArrayElementType
class FloatRepr
class IntegerRepr
class UnsignedIntegerRepr
class LayoutImpl
class LayoutBuilderImpl
class ScalarElementTypeImpl
class VectorElementTypeImpl
class MatrixElementTypeImpl
class ArrayElementTypeImpl
Layout <|.. LayoutImpl
LayoutBuilder <|.. LayoutBuilderImpl
ElementType <|-- ScalarElementType
ElementType <|-- VectorElementType
ElementType <|-- MatrixElementType
ElementType <|-- ArrayElementType
ScalarElementType <|.. ScalarElementTypeImpl
VectorElementType <|.. VectorElementTypeImpl
MatrixElementType <|.. MatrixElementTypeImpl
ArrayElementType <|.. ArrayElementTypeImpl
ValueRepr <|.. FloatRepr
ValueRepr <|.. IntegerRepr
ValueRepr <|.. UnsignedIntegerRepr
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

## 详细组件分析

### Layout 接口与 Element
- elements()：返回不可变的元素列表，保持声明顺序。
- asMap()：以元素名称为键的不可变映射，便于按名查找。
- byteSize()/byteAlignment()：整个布局的字节大小与最大对齐要求。
- Element：每个字段包含名称、类型、偏移、填充后大小与填充大小。

章节来源
- [Layout.java:1-35](file://common/src/api/java/dev/engine_room/flywheel/api/layout/Layout.java#L1-L35)
- [LayoutImpl.java:1-83](file://common/src/main/java/dev/engine_room/flywheel/impl/layout/LayoutImpl.java#L1-L83)

### LayoutBuilder 构建器模式
- 元素添加方法：
  - scalar/vector/matrix：添加标量、向量、矩阵元素。
  - scalarArray/vectorArray/matrixArray：添加对应类型的数组。
- 顺序控制：按调用顺序依次添加，内部维护 lastElement 与 maxByteAlignment。
- 内存对齐：
  - 在添加新元素前对上一个元素进行对齐填充。
  - build() 时根据全局最大对齐完成尾部填充。
- 名称校验：
  - 禁止 GLSL/Vulkan 关键字。
  - 首字符必须为字母，后续仅允许字母、数字、下划线。
  - 禁止以 gl_ 或 flw_ 开头（不区分大小写）。
  - 长度限制为 MAX_ELEMENT_NAME_LENGTH。
  - 禁止重复名称。

```mermaid
sequenceDiagram
participant U as "用户代码"
participant B as "LayoutBuilderImpl"
participant T as "ElementType 实现"
participant L as "LayoutImpl"
U->>B : scalar/vector/matrix(...)
B->>T : 创建具体元素类型
B->>B : 计算对齐与填充
U->>B : build()
B->>B : 最终对齐与名称校验
B-->>U : 返回不可变 Layout
```

图表来源
- [LayoutBuilder.java:1-32](file://common/src/api/java/dev/engine_room/flywheel/api/layout/LayoutBuilder.java#L1-L32)
- [LayoutBuilderImpl.java:1-247](file://common/src/main/java/dev/engine_room/flywheel/impl/layout/LayoutBuilderImpl.java#L1-L247)
- [LayoutImpl.java:1-83](file://common/src/main/java/dev/engine_room/flywheel/impl/layout/LayoutImpl.java#L1-L83)

章节来源
- [LayoutBuilder.java:1-32](file://common/src/api/java/dev/engine_room/flywheel/api/layout/LayoutBuilder.java#L1-L32)
- [LayoutBuilderImpl.java:1-247](file://common/src/main/java/dev/engine_room/flywheel/impl/layout/LayoutBuilderImpl.java#L1-L247)

### ElementType 体系与实现
- ScalarElementType：标量元素，持有 ValueRepr 表示。
- VectorElementType：向量元素，持有 ValueRepr 与维度（2-4）。
- MatrixElementType：矩阵元素，持有 FloatRepr 与行列数（2-4）。
- ArrayElementType：数组元素，持有内层 ElementType 与长度（1-256）。

```mermaid
classDiagram
class ElementType {
+byteSize() int
+byteAlignment() int
}
class ScalarElementType {
+repr() ValueRepr
}
class VectorElementType {
+repr() ValueRepr
+size() int
}
class MatrixElementType {
+repr() FloatRepr
+rows() int
+columns() int
}
class ArrayElementType {
+innerType() ElementType
+length() int
}
class ScalarElementTypeImpl
class VectorElementTypeImpl
class MatrixElementTypeImpl
class ArrayElementTypeImpl
ElementType <|-- ScalarElementType
ElementType <|-- VectorElementType
ElementType <|-- MatrixElementType
ElementType <|-- ArrayElementType
ScalarElementType <|.. ScalarElementTypeImpl
VectorElementType <|.. VectorElementTypeImpl
MatrixElementType <|.. MatrixElementTypeImpl
ArrayElementType <|.. ArrayElementTypeImpl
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
- [ScalarElementTypeImpl.java:1-11](file://common/src/main/java/dev/engine_room/flywheel/impl/layout/ScalarElementTypeImpl.java#L1-L11)
- [VectorElementTypeImpl.java:1-18](file://common/src/main/java/dev/engine_room/flywheel/impl/layout/VectorElementTypeImpl.java#L1-L18)
- [MatrixElementTypeImpl.java:1-21](file://common/src/main/java/dev/engine_room/flywheel/impl/layout/MatrixElementTypeImpl.java#L1-L21)
- [ArrayElementTypeImpl.java:1-17](file://common/src/main/java/dev/engine_room/flywheel/impl/layout/ArrayElementTypeImpl.java#L1-L17)

### 数值表示配置（ValueRepr 体系）
- FloatRepr：浮点相关表示，支持字节/短整型/整型的归一化与无符号变体，以及标准 float。
- IntegerRepr：有符号整数表示，支持 byte/short/int。
- UnsignedIntegerRepr：无符号整数表示，支持 unsigned byte/short/int。
- ValueRepr：统一抽象，提供 byteSize()。

章节来源
- [FloatRepr.java:1-29](file://common/src/api/java/dev/engine_room/flywheel/api/layout/FloatRepr.java#L1-L29)
- [IntegerRepr.java:1-19](file://common/src/api/java/dev/engine_room/flywheel/api/layout/IntegerRepr.java#L1-L19)
- [UnsignedIntegerRepr.java:1-19](file://common/src/api/java/dev/engine_room/flywheel/api/layout/UnsignedIntegerRepr.java#L1-L19)
- [ValueRepr.java:1-6](file://common/src/api/java/dev/engine_room/flywheel/api/layout/ValueRepr.java#L1-L6)

### 内存布局与对齐算法
- 元素对齐：使用下一个元素的类型对齐值对当前元素末尾进行对齐填充。
- 布局对齐：最终布局大小按所有元素中的最大对齐值进行尾部填充。
- 填充大小：每个 Element 提供 paddedByteSize 与 paddingByteSize，便于调试与验证。

```mermaid
flowchart TD
Start(["开始"]) --> AddElem["添加元素"]
AddElem --> AlignPrev["按新元素的对齐要求对齐上一元素"]
AlignPrev --> UpdateMax["更新全局最大对齐"]
UpdateMax --> Next{"是否还有元素?"}
Next --> |是| AddElem
Next --> |否| FinalPad["按最大对齐进行尾部填充"]
FinalPad --> Build["生成不可变 Layout"]
Build --> End(["结束"])
```

图表来源
- [LayoutBuilderImpl.java:1-247](file://common/src/main/java/dev/engine_room/flywheel/impl/layout/LayoutBuilderImpl.java#L1-L247)

章节来源
- [LayoutBuilderImpl.java:1-247](file://common/src/main/java/dev/engine_room/flywheel/impl/layout/LayoutBuilderImpl.java#L1-L247)

## 依赖关系分析
- API 层与实现层解耦：API 通过接口暴露能力，实现类负责具体逻辑。
- 类型体系封闭：ElementType 与 ValueRepr 使用 sealed interface 限定扩展范围，保证安全与可预测性。
- 构建过程依赖数学工具：对齐计算依赖 MoreMath.alignPot。

```mermaid
graph LR
API_L["Layout 接口"] --> Impl_L["LayoutImpl"]
API_B["LayoutBuilder 接口"] --> Impl_B["LayoutBuilderImpl"]
Impl_B --> Types["ElementType/ValueRepr 实现"]
Impl_B --> Math["MoreMath.alignPot"]
```

图表来源
- [Layout.java:1-35](file://common/src/api/java/dev/engine_room/flywheel/api/layout/Layout.java#L1-L35)
- [LayoutBuilder.java:1-32](file://common/src/api/java/dev/engine_room/flywheel/api/layout/LayoutBuilder.java#L1-L32)
- [LayoutImpl.java:1-83](file://common/src/main/java/dev/engine_room/flywheel/impl/layout/LayoutImpl.java#L1-L83)
- [LayoutBuilderImpl.java:1-247](file://common/src/main/java/dev/engine_room/flywheel/impl/layout/LayoutBuilderImpl.java#L1-L247)

章节来源
- [LayoutBuilderImpl.java:1-247](file://common/src/main/java/dev/engine_room/flywheel/impl/layout/LayoutBuilderImpl.java#L1-L247)

## 性能考量
- 构建阶段一次性计算：布局大小与对齐在 build() 时确定，避免运行时开销。
- 不可变对象：Layout 与 Element 均为不可变，适合缓存与共享。
- 名称校验成本：仅在构建时执行，避免频繁字符串操作。
- 数组长度上限：限制在 1-256，防止过大布局导致内存压力。

[本节为通用指导，不直接分析具体文件]

## 故障排查指南
常见异常与原因：
- 非法元素名称：
  - 使用 GLSL/Vulkan 关键字。
  - 不以字母开头或包含非法字符。
  - 以 gl_/flw_ 开头（不区分大小写）。
  - 超过最大长度限制。
  - 重复名称。
- 参数越界：
  - 向量维度不在 [2,4]。
  - 矩阵行列不在 [2,4]。
  - 数组长度不在 [1,256]。

定位建议：
- 检查元素名称是否符合规则。
- 确认 vector/matrix/array 的参数范围。
- 查看构建时的异常堆栈，定位到具体索引与名称。

章节来源
- [LayoutBuilderImpl.java:1-247](file://common/src/main/java/dev/engine_room/flywheel/impl/layout/LayoutBuilderImpl.java#L1-L247)
- [VectorElementTypeImpl.java:1-18](file://common/src/main/java/dev/engine_room/flywheel/impl/layout/VectorElementTypeImpl.java#L1-L18)
- [MatrixElementTypeImpl.java:1-21](file://common/src/main/java/dev/engine_room/flywheel/impl/layout/MatrixElementTypeImpl.java#L1-L21)
- [ArrayElementTypeImpl.java:1-17](file://common/src/main/java/dev/engine_room/flywheel/impl/layout/ArrayElementTypeImpl.java#L1-L17)

## 结论
Flywheel 布局系统 API 通过清晰的接口设计与严格的类型约束，提供了高效、安全的顶点布局定义与内存布局控制能力。借助 LayoutBuilder 的构建器模式，开发者可以直观地声明元素顺序与类型，系统自动处理对齐与填充，确保生成的布局符合底层渲染管线需求。

[本节为总结，不直接分析具体文件]

## 附录：自定义顶点布局示例
以下示例展示如何定义一个包含位置、法线、颜色、纹理坐标与矩阵属性的顶点布局。请根据实际语义调整元素名称与类型。

- 示例步骤概览：
  - 使用 LayoutBuilder.create() 获取构建器。
  - 依次添加标量、向量、矩阵元素，必要时使用数组。
  - 调用 build() 生成不可变 Layout。
  - 通过 elements()/asMap() 访问布局信息与元素详情。

- 示例代码路径（不含具体代码内容）：
  - [自定义顶点布局定义示例:1-32](file://common/src/api/java/dev/engine_room/flywheel/api/layout/LayoutBuilder.java#L1-L32)
  - [布局构建与内存对齐实现:1-247](file://common/src/main/java/dev/engine_room/flywheel/impl/layout/LayoutBuilderImpl.java#L1-L247)
  - [布局结果访问接口:1-35](file://common/src/api/java/dev/engine_room/flywheel/api/layout/Layout.java#L1-L35)

- 典型元素类型选择：
  - 位置：vector(ValueRepr, 3)
  - 法线：vector(ValueRepr, 3)
  - 颜色：vector(UnsignedIntegerRepr, 4)
  - 纹理坐标：vector(FloatRepr, 2)
  - 变换矩阵：matrix(FloatRepr, 4, 4)

[本节为概念性示例，不直接分析具体文件]