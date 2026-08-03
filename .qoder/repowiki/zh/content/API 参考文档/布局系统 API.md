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
- [LayoutAttributes.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/LayoutAttributes.java)
- [LayoutInterpreter.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/compile/LayoutInterpreter.java)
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
本文件面向 Flywheel 的布局系统 API，系统性说明如何使用 Layout 与 LayoutBuilder 定义顶点布局，涵盖标量、向量、矩阵与数组元素类型（ScalarElementType、VectorElementType、MatrixElementType、ArrayElementType）的特性与使用场景。文档还解释布局的内存对齐、数据打包与 GPU 缓冲区映射机制，给出复杂顶点布局的构建流程、性能优化建议、复用与共享策略，以及与实例系统和材质系统的集成方式，并总结布局验证与错误处理机制。

## 项目结构
布局系统由 API 层与实现层组成：
- API 层位于 common/src/api/.../layout，提供对外接口与枚举类型。
- 实现层位于 common/src/main/.../impl/layout，提供具体实现类。
- 后端编译期将布局解释为 GLSL 输入描述，位于 backend/compile/LayoutInterpreter 与 backend/LayoutAttributes。

```mermaid
graph TB
subgraph "API 层"
A["Layout"]
B["LayoutBuilder"]
C["ElementType"]
D["ScalarElementType"]
E["VectorElementType"]
F["MatrixElementType"]
G["ArrayElementType"]
H["ValueRepr / FloatRepr / IntegerRepr / UnsignedIntegerRepr"]
end
subgraph "实现层"
I["LayoutImpl"]
J["LayoutBuilderImpl"]
K["ScalarElementTypeImpl"]
L["VectorElementTypeImpl"]
M["MatrixElementTypeImpl"]
N["ArrayElementTypeImpl"]
end
subgraph "后端"
O["LayoutInterpreter"]
P["LayoutAttributes"]
end
A --> I
B --> J
C --> D
C --> E
C --> F
C --> G
H --> D
H --> E
H --> F
H --> G
I --> O
J --> I
K --> O
L --> O
M --> O
N --> O
O --> P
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
- [LayoutImpl.java](file://common/src/main/java/dev/engine_room/flywheel/impl/layout/LayoutImpl.java)
- [LayoutBuilderImpl.java](file://common/src/main/java/dev/engine_room/flywheel/impl/layout/LayoutBuilderImpl.java)
- [ScalarElementTypeImpl.java](file://common/src/main/java/dev/engine_room/flywheel/impl/layout/ScalarElementTypeImpl.java)
- [VectorElementTypeImpl.java](file://common/src/main/java/dev/engine_room/flywheel/impl/layout/VectorElementTypeImpl.java)
- [MatrixElementTypeImpl.java](file://common/src/main/java/dev/engine_room/flywheel/impl/layout/MatrixElementTypeImpl.java)
- [ArrayElementTypeImpl.java](file://common/src/main/java/dev/engine_room/flywheel/impl/layout/ArrayElementTypeImpl.java)
- [LayoutInterpreter.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/compile/LayoutInterpreter.java)
- [LayoutAttributes.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/LayoutAttributes.java)

章节来源
- [Layout.java](file://common/src/api/java/dev/engine_room/flywheel/api/layout/Layout.java)
- [LayoutBuilder.java](file://common/src/api/java/dev/engine_room/flywheel/api/layout/LayoutBuilder.java)
- [ElementType.java](file://common/src/api/java/dev/engine_room/flywheel/api/layout/ElementType.java)
- [LayoutImpl.java](file://common/src/main/java/dev/engine_room/flywheel/impl/layout/LayoutImpl.java)
- [LayoutBuilderImpl.java](file://common/src/main/java/dev/engine_room/flywheel/impl/layout/LayoutBuilderImpl.java)
- [LayoutInterpreter.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/compile/LayoutInterpreter.java)
- [LayoutAttributes.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/LayoutAttributes.java)

## 核心组件
- Layout：描述一组顶点属性的有序集合，包含每个元素的名称、偏移、步长、数据类型与维度信息，用于生成 VAO/VBO 绑定与着色器输入声明。
- LayoutBuilder：流式构建布局的构造器，支持按字段顺序添加标量、向量、矩阵与数组元素，并在构建完成后生成不可变的 Layout。
- ElementType：元素类型的抽象基类，统一了标量、向量、矩阵与数组的类型描述。
- ScalarElementType：标量类型（如 float、int、uint），指定数值表示（ValueRepr）。
- VectorElementType：向量类型（如 vec2/vec3/vec4），指定分量数与 ValueRepr。
- MatrixElementType：矩阵类型（如 mat2/mat3/mat4），指定行列数与 ValueRepr，列主序存储。
- ArrayElementType：数组类型，指定元素类型与长度，支持多维数组的组合。
- ValueRepr 家族：FloatRepr、IntegerRepr、UnsignedIntegerRepr 等，描述底层数值精度与符号性。

章节来源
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

## 架构总览
布局系统在运行时通过 LayoutBuilder 构建 Layout，随后由后端编译器（LayoutInterpreter）解析为 GLSL 顶点输入描述（LayoutAttributes），最终映射到 GPU 的顶点属性与缓冲区布局。

```mermaid
sequenceDiagram
participant App as "应用代码"
participant Builder as "LayoutBuilder"
participant Layout as "Layout"
participant Interpreter as "LayoutInterpreter"
participant Attrs as "LayoutAttributes"
App->>Builder : "开始构建布局"
Builder->>Builder : "添加字段(标量/向量/矩阵/数组)"
Builder-->>App : "返回不可变 Layout"
App->>Interpreter : "解析 Layout"
Interpreter->>Interpreter : "计算偏移/步长/对齐"
Interpreter-->>Attrs : "生成顶点属性描述"
Attrs-->>App : "可用于生成着色器输入与VAO绑定"
```

图表来源
- [LayoutBuilder.java](file://common/src/api/java/dev/engine_room/flywheel/api/layout/LayoutBuilder.java)
- [Layout.java](file://common/src/api/java/dev/engine_room/flywheel/api/layout/Layout.java)
- [LayoutInterpreter.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/compile/LayoutInterpreter.java)
- [LayoutAttributes.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/LayoutAttributes.java)

章节来源
- [LayoutBuilder.java](file://common/src/api/java/dev/engine_room/flywheel/api/layout/LayoutBuilder.java)
- [Layout.java](file://common/src/api/java/dev/engine_room/flywheel/api/layout/Layout.java)
- [LayoutInterpreter.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/compile/LayoutInterpreter.java)
- [LayoutAttributes.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/LayoutAttributes.java)

## 详细组件分析

### 布局构建流程（LayoutBuilder → Layout）
- 使用 LayoutBuilder 依次添加字段，自动维护字段名唯一性与顺序。
- 对于向量与矩阵，内部会展开为连续的分量或列块；数组则按元素类型重复排列。
- 构建完成后生成不可变 Layout，包含每个字段的偏移、步长、类型与维度。

```mermaid
flowchart TD
Start(["开始"]) --> NewBuilder["创建 LayoutBuilder"]
NewBuilder --> AddFields["循环添加字段<br/>标量/向量/矩阵/数组"]
AddFields --> Validate{"字段名是否重复?"}
Validate --> |是| Error["抛出重复字段名异常"]
Validate --> |否| NextField{"还有字段?"}
NextField --> |是| AddFields
NextField --> |否| Build["生成不可变 Layout"]
Build --> End(["结束"])
Error --> End
```

图表来源
- [LayoutBuilder.java](file://common/src/api/java/dev/engine_room/flywheel/api/layout/LayoutBuilder.java)
- [LayoutBuilderImpl.java](file://common/src/main/java/dev/engine_room/flywheel/impl/layout/LayoutBuilderImpl.java)
- [Layout.java](file://common/src/api/java/dev/engine_room/flywheel/api/layout/Layout.java)
- [LayoutImpl.java](file://common/src/main/java/dev/engine_room/flywheel/impl/layout/LayoutImpl.java)

章节来源
- [LayoutBuilder.java](file://common/src/api/java/dev/engine_room/flywheel/api/layout/LayoutBuilder.java)
- [LayoutBuilderImpl.java](file://common/src/main/java/dev/engine_room/flywheel/impl/layout/LayoutBuilderImpl.java)
- [Layout.java](file://common/src/api/java/dev/engine_room/flywheel/api/layout/Layout.java)
- [LayoutImpl.java](file://common/src/main/java/dev/engine_room/flywheel/impl/layout/LayoutImpl.java)

### 元素类型体系（ElementType 及其子类型）
- ScalarElementType：单值类型，指定 ValueRepr（如 FloatRepr、IntegerRepr、UnsignedIntegerRepr）。
- VectorElementType：N 维向量，指定分量数与 ValueRepr。
- MatrixElementType：M×N 矩阵，列主序存储，指定行列数与 ValueRepr。
- ArrayElementType：数组，指定元素类型与长度，可嵌套组合形成多维数组。

```mermaid
classDiagram
class ElementType {
+name : string
+size : int
+stride : int
+offset : int
+dimensions() : int[]
}
class ScalarElementType {
+repr : ValueRepr
}
class VectorElementType {
+components : int
+repr : ValueRepr
}
class MatrixElementType {
+rows : int
+cols : int
+repr : ValueRepr
}
class ArrayElementType {
+elementType : ElementType
+length : int
}
class ValueRepr
class FloatRepr
class IntegerRepr
class UnsignedIntegerRepr
ElementType <|-- ScalarElementType
ElementType <|-- VectorElementType
ElementType <|-- MatrixElementType
ElementType <|-- ArrayElementType
ValueRepr <|-- FloatRepr
ValueRepr <|-- IntegerRepr
ValueRepr <|-- UnsignedIntegerRepr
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

章节来源
- [ElementType.java](file://common/src/api/java/dev/engine_room/flywheel/api/layout/ElementType.java)
- [ScalarElementType.java](file://common/src/api/java/dev/engine_room/flywheel/api/layout/ScalarElementType.java)
- [VectorElementType.java](file://common/src/api/java/dev/engine_room/flywheel/api/layout/VectorElementType.java)
- [MatrixElementType.java](file://common/src/api/java/dev/engine_room/flywheel/api/layout/MatrixElementType.java)
- [ArrayElementType.java](file://common/src/api/java/dev/engine_room/flywheel/api/layout/ArrayElementType.java)
- [ValueRepr.java](file://common/src/api/java/dev/engine_room/flywheel/api/layout/ValueRepr.java)
- [FloatRepr.java](file://common/src/api/java/dev/engine_room/flywheel/api/layout/FloatRepr.java)
- [IntegerRepr.java](file://common/src/api/java/dev/engine_room/flywheel/api/layout/IntegerRepr.java)
- [UnsignedIntegerRepr.java](file://common/src/api/java/dev/engine_room/flywheel/api/layout/UnsignedIntegerRepr.java)

### 内存对齐、数据打包与 GPU 缓冲区映射
- 对齐规则：每个字段根据类型与 ValueRepr 的对齐要求计算偏移；向量与矩阵按分量或列块连续存储；数组按元素类型重复排列。
- 步长（stride）：相邻顶点之间的字节距离，通常等于单个顶点所有字段大小之和（含填充）。
- 打包策略：优先使用紧凑布局以减少带宽；必要时插入填充以满足硬件对齐约束。
- GPU 映射：LayoutInterpreter 将布局转换为 GLSL 顶点输入描述（LayoutAttributes），用于生成着色器输入与 VAO 属性绑定。

```mermaid
flowchart TD
S(["开始"]) --> ComputeSize["计算各字段大小"]
ComputeSize --> Align["按类型对齐计算偏移"]
Align --> Pack["打包为紧凑布局"]
Pack --> Stride["计算顶点步长"]
Stride --> MapGPU["生成 GLSL 输入描述<br/>与 VAO 绑定信息"]
MapGPU --> E(["结束"])
```

图表来源
- [LayoutInterpreter.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/compile/LayoutInterpreter.java)
- [LayoutAttributes.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/LayoutAttributes.java)
- [LayoutImpl.java](file://common/src/main/java/dev/engine_room/flywheel/impl/layout/LayoutImpl.java)

章节来源
- [LayoutInterpreter.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/compile/LayoutInterpreter.java)
- [LayoutAttributes.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/LayoutAttributes.java)
- [LayoutImpl.java](file://common/src/main/java/dev/engine_room/flywheel/impl/layout/LayoutImpl.java)

### 复杂顶点布局示例（概念性）
- 典型顶点包含位置（vec3）、法线（vec3）、UV（vec2）、颜色（vec4）、实例索引（uint）与可选的纹理数组（array<float, N>）。
- 使用 LayoutBuilder 按顺序添加上述字段，确保字段名唯一且顺序与着色器一致。
- 生成 Layout 后，交由后端解释为 GLSL 输入，用于绑定 VAO 与着色器属性。

[本节为概念性说明，不直接分析具体文件]

### 布局复用与共享
- 将常用布局封装为常量或工厂方法，供多处复用，避免重复构建。
- 对相同语义的布局进行去重与缓存，减少对象创建与解释开销。
- 在跨模块共享时，保持字段顺序与命名一致，确保着色器兼容性。

[本节为概念性说明，不直接分析具体文件]

### 与实例系统与材质系统的集成
- 实例系统：顶点布局中的实例相关字段（如变换矩阵、颜色）可与实例缓冲结合，实现批量渲染。
- 材质系统：布局字段与材质参数（如纹理采样、光照参数）配合，在着色阶段完成材质效果。
- 集成要点：确保布局字段与材质/实例数据结构一致，避免运行时错位或类型不匹配。

[本节为概念性说明，不直接分析具体文件]

### 布局验证与错误处理
- 字段名重复检测：在构建过程中检查字段名唯一性，重复即抛出异常。
- 类型与维度校验：向量分量数、矩阵行列数、数组长度需符合预期范围。
- 对齐与步长校验：确保生成的布局满足 GPU 对齐要求，否则提示调整字段顺序或类型。
- 后端解释失败：若 LayoutInterpreter 无法生成有效的 GLSL 输入，应记录错误上下文以便调试。

章节来源
- [LayoutBuilderImpl.java](file://common/src/main/java/dev/engine_room/flywheel/impl/layout/LayoutBuilderImpl.java)
- [LayoutImpl.java](file://common/src/main/java/dev/engine_room/flywheel/impl/layout/LayoutImpl.java)
- [LayoutInterpreter.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/compile/LayoutInterpreter.java)

## 依赖关系分析
布局系统的关键依赖如下：
- API 层被实现层实现，实现层依赖后端解释器与属性描述。
- 元素类型与数值表示共同决定布局的内存布局。
- 后端解释器将布局转换为 GLSL 输入描述，供着色器与 VAO 绑定使用。

```mermaid
graph LR
API["API 层<br/>Layout/Builder/ElementTypes"] --> IMPL["实现层<br/>LayoutImpl/BuilderImpl/ElementImpls"]
IMPL --> BACKEND["后端<br/>LayoutInterpreter/LayoutAttributes"]
BACKEND --> SHADER["着色器输入描述"]
```

图表来源
- [Layout.java](file://common/src/api/java/dev/engine_room/flywheel/api/layout/Layout.java)
- [LayoutBuilder.java](file://common/src/api/java/dev/engine_room/flywheel/api/layout/LayoutBuilder.java)
- [ElementType.java](file://common/src/api/java/dev/engine_room/flywheel/api/layout/ElementType.java)
- [LayoutImpl.java](file://common/src/main/java/dev/engine_room/flywheel/impl/layout/LayoutImpl.java)
- [LayoutBuilderImpl.java](file://common/src/main/java/dev/engine_room/flywheel/impl/layout/LayoutBuilderImpl.java)
- [LayoutInterpreter.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/compile/LayoutInterpreter.java)
- [LayoutAttributes.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/LayoutAttributes.java)

章节来源
- [Layout.java](file://common/src/api/java/dev/engine_room/flywheel/api/layout/Layout.java)
- [LayoutBuilder.java](file://common/src/api/java/dev/engine_room/flywheel/api/layout/LayoutBuilder.java)
- [ElementType.java](file://common/src/api/java/dev/engine_room/flywheel/api/layout/ElementType.java)
- [LayoutImpl.java](file://common/src/main/java/dev/engine_room/flywheel/impl/layout/LayoutImpl.java)
- [LayoutBuilderImpl.java](file://common/src/main/java/dev/engine_room/flywheel/impl/layout/LayoutBuilderImpl.java)
- [LayoutInterpreter.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/compile/LayoutInterpreter.java)
- [LayoutAttributes.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/LayoutAttributes.java)

## 性能考虑
- 紧凑布局：尽量减少填充，提升带宽利用率。
- 合理字段顺序：将频繁访问的字段靠前，提高缓存命中。
- 类型选择：优先使用更小的数值类型（如半精度浮点、无符号整数）以降低内存占用。
- 复用布局：避免重复构建与解释，降低 CPU 开销。
- 批量化渲染：结合实例系统，减少绘制调用次数。

[本节为通用指导，不直接分析具体文件]

## 故障排查指南
- 字段名重复：检查 LayoutBuilder 添加顺序与命名，确保唯一性。
- 对齐错误：调整字段顺序或类型，使布局满足 GPU 对齐要求。
- 着色器不匹配：确认布局字段顺序、名称与着色器输入一致。
- 运行时崩溃：查看 LayoutInterpreter 的错误日志，定位布局解释失败的原因。

章节来源
- [LayoutBuilderImpl.java](file://common/src/main/java/dev/engine_room/flywheel/impl/layout/LayoutBuilderImpl.java)
- [LayoutInterpreter.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/compile/LayoutInterpreter.java)

## 结论
Flywheel 的布局系统通过清晰的 API 与稳健的实现，提供了灵活的顶点布局定义能力。借助 LayoutBuilder 与多种元素类型，开发者可以高效构建复杂的顶点结构，并通过后端解释器将其映射到 GPU 缓冲区与着色器输入。遵循对齐与紧凑布局原则，结合实例与材质系统，可实现高性能渲染。合理的复用与错误处理机制进一步提升了系统的可用性与稳定性。

## 附录
- 最佳实践清单：
  - 使用 LayoutBuilder 流式构建布局，确保字段顺序与着色器一致。
  - 选择合适的 ValueRepr，平衡精度与带宽。
  - 将常用布局封装为常量或工厂方法，便于复用。
  - 定期审查布局对齐与步长，避免不必要的填充。
  - 结合实例系统减少绘制调用，提升吞吐。

[本节为补充内容，不直接分析具体文件]