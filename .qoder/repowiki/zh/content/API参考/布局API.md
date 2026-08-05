# 布局API

<cite>
**本文档引用的文件**   
- [Layout.java](file://common/src/api/java/dev/engine_room/flywheel/api/layout/Layout.java)
- [LayoutBuilder.java](file://common/src/api/java/dev/engine_room/flywheel/api/layout/LayoutBuilder.java)
- [ElementType.java](file://common/src/api/java/dev/engine_room/flywheel/api/layout/ElementType.java)
- [ArrayElementType.java](file://common/src/api/java/dev/engine_room/flywheel/api/layout/ArrayElementType.java)
- [MatrixElementType.java](file://common/src/api/java/dev/engine_room/flywheel/api/layout/MatrixElementType.java)
- [ScalarElementType.java](file://common/src/api/java/dev/engine_room/flywheel/api/layout/ScalarElementType.java)
- [VectorElementType.java](file://common/src/api/java/dev/engine_room/flywheel/api/layout/VectorElementType.java)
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
- [LayoutAttributes.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/LayoutAttributes.java)
- [GlNumericType.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/gl/GlNumericType.java)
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
本参考文档聚焦于 Flywheel 的布局系统 API，涵盖顶点数据的组织方式、数据类型定义与内存布局规则。重点说明 Layout、LayoutBuilder 以及各类 ElementType 接口的使用方法，并解释浮点数表示、整数表示、矩阵元素等高级特性。同时提供性能优化建议与内存对齐注意事项，帮助开发者构建高效且正确的顶点缓冲与着色器输入布局。

## 项目结构
布局相关代码分为三层：
- API 层（common/src/api）：对外暴露的接口与枚举，如 Layout、LayoutBuilder、ElementType、各种 Repr 类型。
- 实现层（common/src/main）：具体实现类，如 LayoutImpl、LayoutBuilderImpl、各 ElementType 的实现。
- 后端绑定层（common/src/backend）：将布局映射到图形后端的具体数值类型与属性描述，如 GlNumericType、LayoutAttributes。

```mermaid
graph TB
subgraph "API 层"
A["Layout"]
B["LayoutBuilder"]
C["ElementType"]
D["ArrayElementType"]
E["MatrixElementType"]
F["ScalarElementType"]
G["VectorElementType"]
H["FloatRepr / IntegerRepr / UnsignedIntegerRepr / ValueRepr"]
end
subgraph "实现层"
I["LayoutImpl"]
J["LayoutBuilderImpl"]
K["ScalarElementTypeImpl"]
L["VectorElementTypeImpl"]
M["MatrixElementTypeImpl"]
N["ArrayElementTypeImpl"]
end
subgraph "后端绑定层"
O["LayoutAttributes"]
P["GlNumericType"]
end
A --> I
B --> J
C --> K
C --> L
C --> M
C --> N
I --> O
O --> P
```

图表来源
- [Layout.java:1-200](file://common/src/api/java/dev/engine_room/flywheel/api/layout/Layout.java#L1-L200)
- [LayoutBuilder.java:1-200](file://common/src/api/java/dev/engine_room/flywheel/api/layout/LayoutBuilder.java#L1-L200)
- [ElementType.java:1-200](file://common/src/api/java/dev/engine_room/flywheel/api/layout/ElementType.java#L1-L200)
- [LayoutImpl.java:1-200](file://common/src/main/java/dev/engine_room/flywheel/impl/layout/LayoutImpl.java#L1-L200)
- [LayoutBuilderImpl.java:1-200](file://common/src/main/java/dev/engine_room/flywheel/impl/layout/LayoutBuilderImpl.java#L1-L200)
- [ScalarElementTypeImpl.java:1-200](file://common/src/main/java/dev/engine_room/flywheel/impl/layout/ScalarElementTypeImpl.java#L1-L200)
- [VectorElementTypeImpl.java:1-200](file://common/src/main/java/dev/engine_room/flywheel/impl/layout/VectorElementTypeImpl.java#L1-L200)
- [MatrixElementTypeImpl.java:1-200](file://common/src/main/java/dev/engine_room/flywheel/impl/layout/MatrixElementTypeImpl.java#L1-L200)
- [ArrayElementTypeImpl.java:1-200](file://common/src/main/java/dev/engine_room/flywheel/impl/layout/ArrayElementTypeImpl.java#L1-L200)
- [LayoutAttributes.java:1-200](file://common/src/backend/java/dev/engine_room/flywheel/backend/LayoutAttributes.java#L1-L200)
- [GlNumericType.java:1-200](file://common/src/backend/java/dev/engine_room/flywheel/backend/gl/GlNumericType.java#L1-L200)

章节来源
- [Layout.java:1-200](file://common/src/api/java/dev/engine_room/flywheel/api/layout/Layout.java#L1-L200)
- [LayoutBuilder.java:1-200](file://common/src/api/java/dev/engine_room/flywheel/api/layout/LayoutBuilder.java#L1-L200)
- [ElementType.java:1-200](file://common/src/api/java/dev/engine_room/flywheel/api/layout/ElementType.java#L1-L200)
- [LayoutImpl.java:1-200](file://common/src/main/java/dev/engine_room/flywheel/impl/layout/LayoutImpl.java#L1-L200)
- [LayoutBuilderImpl.java:1-200](file://common/src/main/java/dev/engine_room/flywheel/impl/layout/LayoutBuilderImpl.java#L1-L200)
- [ScalarElementTypeImpl.java:1-200](file://common/src/main/java/dev/engine_room/flywheel/impl/layout/ScalarElementTypeImpl.java#L1-L200)
- [VectorElementTypeImpl.java:1-200](file://common/src/main/java/dev/engine_room/flywheel/impl/layout/VectorElementTypeImpl.java#L1-L200)
- [MatrixElementTypeImpl.java:1-200](file://common/src/main/java/dev/engine_room/flywheel/impl/layout/MatrixElementTypeImpl.java#L1-L200)
- [ArrayElementTypeImpl.java:1-200](file://common/src/main/java/dev/engine_room/flywheel/impl/layout/ArrayElementTypeImpl.java#L1-L200)
- [LayoutAttributes.java:1-200](file://common/src/backend/java/dev/engine_room/flywheel/backend/LayoutAttributes.java#L1-L200)
- [GlNumericType.java:1-200](file://common/src/backend/java/dev/engine_room/flywheel/backend/gl/GlNumericType.java#L1-L200)

## 核心组件
- Layout：描述一个完整的顶点布局，包含多个属性的元数据（名称、偏移、步长、类型等），用于生成 GPU 可识别的顶点属性描述。
- LayoutBuilder：用于逐步构建 Layout 的构造器，支持添加标量、向量、矩阵、数组等属性，并在结束时生成不可变的 Layout。
- ElementType：抽象数据类型接口，统一描述标量、向量、矩阵、数组等元素的类型信息（基类型、维度、大小、字节数）。
- FloatRepr / IntegerRepr / UnsignedIntegerRepr / ValueRepr：值表示枚举，定义浮点精度、整型宽度及无符号整型等底层数值格式。
- 后端绑定：LayoutAttributes 与 GlNumericType 将布局语义映射到 OpenGL/GLSL 的数值类型与属性描述。

章节来源
- [Layout.java:1-200](file://common/src/api/java/dev/engine_room/flywheel/api/layout/Layout.java#L1-L200)
- [LayoutBuilder.java:1-200](file://common/src/api/java/dev/engine_room/flywheel/api/layout/LayoutBuilder.java#L1-L200)
- [ElementType.java:1-200](file://common/src/api/java/dev/engine_room/flywheel/api/layout/ElementType.java#L1-L200)
- [FloatRepr.java:1-200](file://common/src/api/java/dev/engine_room/flywheel/api/layout/FloatRepr.java#L1-L200)
- [IntegerRepr.java:1-200](file://common/src/api/java/dev/engine_room/flywheel/api/layout/IntegerRepr.java#L1-L200)
- [UnsignedIntegerRepr.java:1-200](file://common/src/api/java/dev/engine_room/flywheel/api/layout/UnsignedIntegerRepr.java#L1-L200)
- [ValueRepr.java:1-200](file://common/src/api/java/dev/engine_room/flywheel/api/layout/ValueRepr.java#L1-L200)
- [LayoutAttributes.java:1-200](file://common/src/backend/java/dev/engine_room/flywheel/backend/LayoutAttributes.java#L1-L200)
- [GlNumericType.java:1-200](file://common/src/backend/java/dev/engine_room/flywheel/backend/gl/GlNumericType.java#L1-L200)

## 架构总览
布局系统的构建与使用流程如下：
- 通过 LayoutBuilder 依次添加属性（标量、向量、矩阵、数组），每个属性指定名称、类型与可选的 stride/padding。
- 构建完成后生成 Layout，内部维护属性列表、总步长、偏移表等元数据。
- 在渲染阶段，Layout 被转换为后端可用的 LayoutAttributes，并与 GlNumericType 对应，最终绑定到 VAO/VBO。

```mermaid
sequenceDiagram
participant Dev as "开发者代码"
participant Builder as "LayoutBuilder"
participant Layout as "Layout"
participant Attrs as "LayoutAttributes"
participant GL as "GlNumericType"
Dev->>Builder : "创建布局构造器"
Dev->>Builder : "添加属性(名称, 类型)"
Dev->>Builder : "设置步长/填充(可选)"
Builder-->>Dev : "完成构建"
Dev->>Builder : "build() -> Layout"
Layout-->>Attrs : "导出属性描述"
Attrs-->>GL : "映射为数值类型"
GL-->>Dev : "可用于VAO/VBO绑定"
```

图表来源
- [LayoutBuilder.java:1-200](file://common/src/api/java/dev/engine_room/flywheel/api/layout/LayoutBuilder.java#L1-L200)
- [LayoutImpl.java:1-200](file://common/src/main/java/dev/engine_room/flywheel/impl/layout/LayoutImpl.java#L1-L200)
- [LayoutAttributes.java:1-200](file://common/src/backend/java/dev/engine_room/flywheel/backend/LayoutAttributes.java#L1-L200)
- [GlNumericType.java:1-200](file://common/src/backend/java/dev/engine_room/flywheel/backend/gl/GlNumericType.java#L1-L200)

## 详细组件分析

### Layout 与 LayoutBuilder
- Layout：封装顶点属性的集合，提供访问属性数量、步长、偏移等信息的方法；通常由 LayoutBuilder 构建后作为只读对象使用。
- LayoutBuilder：提供链式 API 以添加属性，支持设置每顶点的步长与填充，确保内存对齐；构建时进行校验（如重复名称、非法尺寸）。

```mermaid
classDiagram
class Layout {
+属性数量() int
+获取属性(i) Attribute
+总步长() int
+偏移表() Map~String,int~
}
class LayoutBuilder {
+添加属性(name, type) LayoutBuilder
+设置步长(stride) LayoutBuilder
+设置填充(padding) LayoutBuilder
+build() Layout
}
LayoutBuilder --> Layout : "构建"
```

图表来源
- [Layout.java:1-200](file://common/src/api/java/dev/engine_room/flywheel/api/layout/Layout.java#L1-L200)
- [LayoutBuilder.java:1-200](file://common/src/api/java/dev/engine_room/flywheel/api/layout/LayoutBuilder.java#L1-L200)
- [LayoutImpl.java:1-200](file://common/src/main/java/dev/engine_room/flywheel/impl/layout/LayoutImpl.java#L1-L200)
- [LayoutBuilderImpl.java:1-200](file://common/src/main/java/dev/engine_room/flywheel/impl/layout/LayoutBuilderImpl.java#L1-L200)

章节来源
- [Layout.java:1-200](file://common/src/api/java/dev/engine_room/flywheel/api/layout/Layout.java#L1-L200)
- [LayoutBuilder.java:1-200](file://common/src/api/java/dev/engine_room/flywheel/api/layout/LayoutBuilder.java#L1-L200)
- [LayoutImpl.java:1-200](file://common/src/main/java/dev/engine_room/flywheel/impl/layout/LayoutImpl.java#L1-L200)
- [LayoutBuilderImpl.java:1-200](file://common/src/main/java/dev/engine_room/flywheel/impl/layout/LayoutBuilderImpl.java#L1-L200)

### ElementType 家族
- ScalarElementType：标量类型（如单分量浮点或整型），定义基类型与字节大小。
- VectorElementType：向量类型（如二维、三维、四维向量），基于标量类型扩展维度。
- MatrixElementType：矩阵类型（如二维、三维、四维方阵），按列主序或行主序存储，需明确元素排列与对齐。
- ArrayElementType：数组类型，指定元素类型与长度，常用于纹理坐标数组、法线数组等。

```mermaid
classDiagram
class ElementType {
<<interface>>
+字节大小() int
+维度() int
+基类型() ValueRepr
}
class ScalarElementType
class VectorElementType
class MatrixElementType
class ArrayElementType
ScalarElementType --|> ElementType
VectorElementType --|> ElementType
MatrixElementType --|> ElementType
ArrayElementType --|> ElementType
```

图表来源
- [ElementType.java:1-200](file://common/src/api/java/dev/engine_room/flywheel/api/layout/ElementType.java#L1-L200)
- [ScalarElementTypeImpl.java:1-200](file://common/src/main/java/dev/engine_room/flywheel/impl/layout/ScalarElementTypeImpl.java#L1-L200)
- [VectorElementTypeImpl.java:1-200](file://common/src/main/java/dev/engine_room/flywheel/impl/layout/VectorElementTypeImpl.java#L1-L200)
- [MatrixElementTypeImpl.java:1-200](file://common/src/main/java/dev/engine_room/flywheel/impl/layout/MatrixElementTypeImpl.java#L1-L200)
- [ArrayElementTypeImpl.java:1-200](file://common/src/main/java/dev/engine_room/flywheel/impl/layout/ArrayElementTypeImpl.java#L1-L200)

章节来源
- [ElementType.java:1-200](file://common/src/api/java/dev/engine_room/flywheel/api/layout/ElementType.java#L1-L200)
- [ScalarElementTypeImpl.java:1-200](file://common/src/main/java/dev/engine_room/flywheel/impl/layout/ScalarElementTypeImpl.java#L1-L200)
- [VectorElementTypeImpl.java:1-200](file://common/src/main/java/dev/engine_room/flywheel/impl/layout/VectorElementTypeImpl.java#L1-L200)
- [MatrixElementTypeImpl.java:1-200](file://common/src/main/java/dev/engine_room/flywheel/impl/layout/MatrixElementTypeImpl.java#L1-L200)
- [ArrayElementTypeImpl.java:1-200](file://common/src/main/java/dev/engine_room/flywheel/impl/layout/ArrayElementTypeImpl.java#L1-L200)

### 值表示与数值类型
- FloatRepr：定义浮点精度（如半精度、单精度），影响字节大小与着色器中的变量类型。
- IntegerRepr：定义有符号整型宽度（如 8/16/32 位），影响取值范围与存储。
- UnsignedIntegerRepr：定义无符号整型宽度，适用于颜色、索引等不需要负值的场景。
- ValueRepr：统一的值表示接口，供 ElementType 查询基类型信息。

```mermaid
classDiagram
class FloatRepr {
<<enum>>
+字节大小() int
+glsl类型() string
}
class IntegerRepr {
<<enum>>
+字节大小() int
+glsl类型() string
}
class UnsignedIntegerRepr {
<<enum>>
+字节大小() int
+glsl类型() string
}
class ValueRepr {
<<interface>>
+isSigned() bool
+字节大小() int
}
FloatRepr ..> ValueRepr : "实现"
IntegerRepr ..> ValueRepr : "实现"
UnsignedIntegerRepr ..> ValueRepr : "实现"
```

图表来源
- [FloatRepr.java:1-200](file://common/src/api/java/dev/engine_room/flywheel/api/layout/FloatRepr.java#L1-L200)
- [IntegerRepr.java:1-200](file://common/src/api/java/dev/engine_room/flywheel/api/layout/IntegerRepr.java#L1-L200)
- [UnsignedIntegerRepr.java:1-200](file://common/src/api/java/dev/engine_room/flywheel/api/layout/UnsignedIntegerRepr.java#L1-L200)
- [ValueRepr.java:1-200](file://common/src/api/java/dev/engine_room/flywheel/api/layout/ValueRepr.java#L1-L200)

章节来源
- [FloatRepr.java:1-200](file://common/src/api/java/dev/engine_room/flywheel/api/layout/FloatRepr.java#L1-L200)
- [IntegerRepr.java:1-200](file://common/src/api/java/dev/engine_room/flywheel/api/layout/IntegerRepr.java#L1-L200)
- [UnsignedIntegerRepr.java:1-200](file://common/src/api/java/dev/engine_room/flywheel/api/layout/UnsignedIntegerRepr.java#L1-L200)
- [ValueRepr.java:1-200](file://common/src/api/java/dev/engine_room/flywheel/api/layout/ValueRepr.java#L1-L200)

### 复杂顶点布局示例（概念性流程图）
以下流程图展示如何组合多种元素类型构建复杂顶点布局（例如位置、法线、UV、实例矩阵等）：

```mermaid
flowchart TD
Start(["开始"]) --> AddPos["添加位置(向量3x浮点)"]
AddPos --> AddNorm["添加法线(向量3x浮点)"]
AddNorm --> AddUV["添加UV(向量2x浮点)"]
AddUV --> AddColor["添加颜色(向量4x无符号整型)"]
AddColor --> AddMat["添加实例矩阵(矩阵4x4x浮点)"]
AddMat --> SetStride["设置每顶点步长"]
SetStride --> Build["构建Layout"]
Build --> Export["导出LayoutAttributes"]
Export --> End(["结束"])
```

[此图为概念性流程图，不直接映射具体源码文件]

## 依赖关系分析
布局系统在 API 层与实现层之间解耦，并通过后端绑定层与图形驱动交互。关键依赖如下：
- LayoutBuilderImpl 依赖各 ElementType 实现以计算字节大小与维度。
- LayoutImpl 依赖 LayoutAttributes 生成属性描述，并最终映射到 GlNumericType。
- GlNumericType 提供 OpenGL/GLSL 兼容的数值类型映射。

```mermaid
graph LR
LB["LayoutBuilderImpl"] --> ETI["Scalar/Vector/Matrix/Array ElementTypeImpl"]
LI["LayoutImpl"] --> LA["LayoutAttributes"]
LA --> GT["GlNumericType"]
```

图表来源
- [LayoutBuilderImpl.java:1-200](file://common/src/main/java/dev/engine_room/flywheel/impl/layout/LayoutBuilderImpl.java#L1-L200)
- [ScalarElementTypeImpl.java:1-200](file://common/src/main/java/dev/engine_room/flywheel/impl/layout/ScalarElementTypeImpl.java#L1-L200)
- [VectorElementTypeImpl.java:1-200](file://common/src/main/java/dev/engine_room/flywheel/impl/layout/VectorElementTypeImpl.java#L1-L200)
- [MatrixElementTypeImpl.java:1-200](file://common/src/main/java/dev/engine_room/flywheel/impl/layout/MatrixElementTypeImpl.java#L1-L200)
- [ArrayElementTypeImpl.java:1-200](file://common/src/main/java/dev/engine_room/flywheel/impl/layout/ArrayElementTypeImpl.java#L1-L200)
- [LayoutImpl.java:1-200](file://common/src/main/java/dev/engine_room/flywheel/impl/layout/LayoutImpl.java#L1-L200)
- [LayoutAttributes.java:1-200](file://common/src/backend/java/dev/engine_room/flywheel/backend/LayoutAttributes.java#L1-L200)
- [GlNumericType.java:1-200](file://common/src/backend/java/dev/engine_room/flywheel/backend/gl/GlNumericType.java#L1-L200)

章节来源
- [LayoutBuilderImpl.java:1-200](file://common/src/main/java/dev/engine_room/flywheel/impl/layout/LayoutBuilderImpl.java#L1-L200)
- [LayoutImpl.java:1-200](file://common/src/main/java/dev/engine_room/flywheel/impl/layout/LayoutImpl.java#L1-L200)
- [LayoutAttributes.java:1-200](file://common/src/backend/java/dev/engine_room/flywheel/backend/LayoutAttributes.java#L1-L200)
- [GlNumericType.java:1-200](file://common/src/backend/java/dev/engine_room/flywheel/backend/gl/GlNumericType.java#L1-L200)

## 性能考虑
- 合理选择数值类型：优先使用较小的整型（如 8/16 位）存储颜色或索引，减少带宽占用。
- 控制 stride 与 padding：避免不必要的对齐开销，但需满足后端对齐要求（如 16 字节对齐）。
- 矩阵布局：确认列主序/行主序与着色器一致，避免运行时转换带来的额外开销。
- 复用布局：对相同布局的 Mesh/Visual 共享 Layout 实例，减少重复构建成本。
- 批量更新：尽量合并顶点数据写入，降低 CPU-GPU 同步次数。

[本节为通用指导，不直接分析具体文件]

## 故障排查指南
- 顶点属性错位：检查 LayoutBuilder 中属性添加顺序与 stride/padding 设置是否与期望一致。
- 着色器崩溃：确认 ElementType 的基类型与维度与着色器声明一致（如 vec3 vs vec4）。
- 内存越界：验证数组长度与矩阵维度是否超出缓冲区容量。
- 对齐错误：确保整体步长为后端要求的倍数（常见为 16 字节）。

章节来源
- [LayoutBuilderImpl.java:1-200](file://common/src/main/java/dev/engine_room/flywheel/impl/layout/LayoutBuilderImpl.java#L1-L200)
- [LayoutImpl.java:1-200](file://common/src/main/java/dev/engine_room/flywheel/impl/layout/LayoutImpl.java#L1-L200)
- [LayoutAttributes.java:1-200](file://common/src/backend/java/dev/engine_room/flywheel/backend/LayoutAttributes.java#L1-L200)

## 结论
Flywheel 的布局系统通过清晰的 API 与实现分离，提供了灵活且高效的顶点数据组织方式。借助 LayoutBuilder 与 ElementType 家族，开发者可以精确控制内存布局与数值类型，从而在保证正确性的同时优化渲染性能。遵循对齐与类型匹配的最佳实践，可显著减少调试成本并提升整体吞吐。

## 附录
- 常用属性组合示例（概念性）：
  - 基础网格：位置(vec3)、法线(vec3)、UV(vec2)
  - 带颜色：在上述基础上增加颜色(vec4 无符号整型)
  - 实例化：增加实例矩阵(mat4x4)
- 数值类型对照：
  - 浮点：半精/单精
  - 整型：8/16/32 位有符号/无符号

[本节为补充信息，不直接分析具体文件]