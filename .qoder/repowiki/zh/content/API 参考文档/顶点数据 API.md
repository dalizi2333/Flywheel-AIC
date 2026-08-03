# 顶点数据 API

<cite>
**本文引用的文件**   
- [VertexList.java](file://common/src/api/java/dev/engine_room/flywheel/api/vertex/VertexList.java)
- [MutableVertexList.java](file://common/src/api/java/dev/engine_room/flywheel/api/vertex/MutableVertexList.java)
- [Layout.java](file://common/src/api/java/dev/engine_room/flywheel/api/layout/Layout.java)
- [LayoutBuilder.java](file://common/src/api/java/dev/engine_room/flywheel/api/layout/LayoutBuilder.java)
- [ElementType.java](file://common/src/api/java/dev/engine_room/flywheel/api/layout/ElementType.java)
- [ArrayElementType.java](file://common/src/api/java/dev/engine_room/flywheel/api/layout/ArrayElementType.java)
- [VectorElementType.java](file://common/src/api/java/dev/engine_room/flywheel/api/layout/VectorElementType.java)
- [ScalarElementType.java](file://common/src/api/java/dev/engine_room/flywheel/api/layout/ScalarElementType.java)
- [MatrixElementType.java](file://common/src/api/java/dev/engine_room/flywheel/api/layout/MatrixElementType.java)
- [FloatRepr.java](file://common/src/api/java/dev/engine_room/flywheel/api/layout/FloatRepr.java)
- [IntegerRepr.java](file://common/src/api/java/dev/engine_room/flywheel/api/layout/IntegerRepr.java)
- [UnsignedIntegerRepr.java](file://common/src/api/java/dev/engine_room/flywheel/api/layout/UnsignedIntegerRepr.java)
- [ValueRepr.java](file://common/src/api/java/dev/engine_room/flywheel/api/layout/ValueRepr.java)
- [Mesh.java](file://common/src/api/java/dev/engine_room/flywheel/api/model/Mesh.java)
- [Model.java](file://common/src/api/java/dev/engine_room/flywheel/api/model/Model.java)
- [IndexSequence.java](file://common/src/api/java/dev/engine_room/flywheel/api/model/IndexSequence.java)
- [Instancer.java](file://common/src/api/java/dev/engine_room/flywheel/api/instance/Instancer.java)
- [InstanceWriter.java](file://common/src/api/java/dev/engine_room/flywheel/api/instance/InstanceWriter.java)
- [Instance.java](file://common/src/api/java/dev/engine_room/flywheel/api/instance/Instance.java)
- [Backend.java](file://common/src/api/java/dev/engine_room/flywheel/api/backend/Backend.java)
- [RenderContext.java](file://common/src/api/java/dev/engine_room/flywheel/api/backend/RenderContext.java)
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
本文件面向使用 Flywheel 的开发者，系统性说明顶点数据 API 的设计与用法，重点覆盖 VertexList 与 MutableVertexList 接口、布局系统（Layout）集成、内存管理与优化策略、格式转换与验证机制，以及与模型系统和实例系统的协作方式。文档提供从概念到实践的渐进式讲解，并给出可操作的实践建议与排错要点。

## 项目结构
顶点数据 API 位于 common/api 模块中，围绕 vertex、layout、model、instance、backend 等子包组织：
- vertex：定义顶点列表抽象接口（只读与可变）。
- layout：定义顶点属性布局与元素类型，用于描述 GPU 顶点缓冲的数据布局。
- model：定义 Mesh、Model、IndexSequence 等几何与索引相关抽象。
- instance：定义实例化渲染所需的 Instancer、InstanceWriter、Instance 等。
- backend：定义后端能力与渲染上下文，作为顶点数据最终提交到 GPU 的桥梁。

```mermaid
graph TB
subgraph "API: 顶点与布局"
VL["VertexList"]
MVL["MutableVertexList"]
L["Layout"]
LB["LayoutBuilder"]
ET["ElementType*"]
end
subgraph "API: 模型与索引"
MESH["Mesh"]
MODEL["Model"]
IDX["IndexSequence"]
end
subgraph "API: 实例化"
INST["Instancer"]
IW["InstanceWriter"]
I["Instance"]
end
subgraph "API: 后端"
BE["Backend"]
RC["RenderContext"]
end
VL --> L
MVL --> L
L --> ET
MESH --> L
MESH --> IDX
MODEL --> MESH
INST --> IW
IW --> I
VL --> BE
MVL --> BE
MESH --> BE
INST --> BE
RC --> BE
```

图表来源 
- [VertexList.java](file://common/src/api/java/dev/engine_room/flywheel/api/vertex/VertexList.java)
- [MutableVertexList.java](file://common/src/api/java/dev/engine_room/flywheel/api/vertex/MutableVertexList.java)
- [Layout.java](file://common/src/api/java/dev/engine_room/flywheel/api/layout/Layout.java)
- [LayoutBuilder.java](file://common/src/api/java/dev/engine_room/flywheel/api/layout/LayoutBuilder.java)
- [ElementType.java](file://common/src/api/java/dev/engine_room/flywheel/api/layout/ElementType.java)
- [Mesh.java](file://common/src/api/java/dev/engine_room/flywheel/api/model/Mesh.java)
- [Model.java](file://common/src/api/java/dev/engine_room/flywheel/api/model/Model.java)
- [IndexSequence.java](file://common/src/api/java/dev/engine_room/flywheel/api/model/IndexSequence.java)
- [Instancer.java](file://common/src/api/java/dev/engine_room/flywheel/api/instance/Instancer.java)
- [InstanceWriter.java](file://common/src/api/java/dev/engine_room/flywheel/api/instance/InstanceWriter.java)
- [Instance.java](file://common/src/api/java/dev/engine_room/flywheel/api/instance/Instance.java)
- [Backend.java](file://common/src/api/java/dev/engine_room/flywheel/api/backend/Backend.java)
- [RenderContext.java](file://common/src/api/java/dev/engine_room/flywheel/api/backend/RenderContext.java)

章节来源
- [VertexList.java](file://common/src/api/java/dev/engine_room/flywheel/api/vertex/VertexList.java)
- [MutableVertexList.java](file://common/src/api/java/dev/engine_room/flywheel/api/vertex/MutableVertexList.java)
- [Layout.java](file://common/src/api/java/dev/engine_room/flywheel/api/layout/Layout.java)
- [LayoutBuilder.java](file://common/src/api/java/dev/engine_room/flywheel/api/layout/LayoutBuilder.java)
- [ElementType.java](file://common/src/api/java/dev/engine_room/flywheel/api/layout/ElementType.java)

## 核心组件
- VertexList：只读顶点视图，提供遍历与访问能力，通常由后端或构建器创建，供渲染阶段读取。
- MutableVertexList：可变顶点写入视图，提供高效追加与批量写入方法，适合在帧内动态更新顶点数据。
- Layout：描述顶点属性的布局（字段顺序、类型、步长），是连接 CPU 数据与 GPU 顶点输入的关键契约。
- ElementType*：定义标量、向量、矩阵、数组等元素类型及其表示（浮点、整数、无符号整数）。
- Mesh/Model/IndexSequence：将顶点布局与索引序列组合为可渲染的几何体。
- Instancer/InstanceWriter/Instance：管理实例化渲染所需的数据与写入通道。
- Backend/RenderContext：暴露后端能力与渲染上下文，顶点数据最终通过其提交至 GPU。

章节来源
- [VertexList.java](file://common/src/api/java/dev/engine_room/flywheel/api/vertex/VertexList.java)
- [MutableVertexList.java](file://common/src/api/java/dev/engine_room/flywheel/api/vertex/MutableVertexList.java)
- [Layout.java](file://common/src/api/java/dev/engine_room/flywheel/api/layout/Layout.java)
- [ElementType.java](file://common/src/api/java/dev/engine_room/flywheel/api/layout/ElementType.java)
- [Mesh.java](file://common/src/api/java/dev/engine_room/flywheel/api/model/Mesh.java)
- [Model.java](file://common/src/api/java/dev/engine_room/flywheel/api/model/Model.java)
- [IndexSequence.java](file://common/src/api/java/dev/engine_room/flywheel/api/model/IndexSequence.java)
- [Instancer.java](file://common/src/api/java/dev/engine_room/flywheel/api/instance/Instancer.java)
- [InstanceWriter.java](file://common/src/api/java/dev/engine_room/flywheel/api/instance/InstanceWriter.java)
- [Instance.java](file://common/src/api/java/dev/engine_room/flywheel/api/instance/Instance.java)
- [Backend.java](file://common/src/api/java/dev/engine_room/flywheel/api/backend/Backend.java)
- [RenderContext.java](file://common/src/api/java/dev/engine_room/flywheel/api/backend/RenderContext.java)

## 架构总览
顶点数据从 CPU 侧通过 MutableVertexList 写入，经 Layout 约束后，被后端封装为 GPU 可用的缓冲区；渲染时通过 VertexList 只读访问。实例化数据通过 InstanceWriter 独立写入，与顶点数据解耦。

```mermaid
sequenceDiagram
participant App as "应用代码"
participant MVL as "MutableVertexList"
participant L as "Layout"
participant BE as "Backend"
participant RC as "RenderContext"
participant VL as "VertexList"
App->>MVL : "创建/获取可变顶点列表"
App->>MVL : "按 Layout 填充顶点数据"
MVL->>L : "校验布局与数据类型"
MVL->>BE : "提交/刷新顶点缓冲区"
BE-->>RC : "绑定资源并准备绘制"
RC->>VL : "获取只读顶点视图"
VL-->>App : "遍历/采样顶点属性"
```

图表来源 
- [MutableVertexList.java](file://common/src/api/java/dev/engine_room/flywheel/api/vertex/MutableVertexList.java)
- [Layout.java](file://common/src/api/java/dev/engine_room/flywheel/api/layout/Layout.java)
- [Backend.java](file://common/src/api/java/dev/engine_room/flywheel/api/backend/Backend.java)
- [RenderContext.java](file://common/src/api/java/dev/engine_room/flywheel/api/backend/RenderContext.java)
- [VertexList.java](file://common/src/api/java/dev/engine_room/flywheel/api/vertex/VertexList.java)

## 详细组件分析

### 顶点列表接口族
- VertexList：提供只读访问能力，如按索引访问属性、迭代遍历、查询大小等。适用于渲染阶段的稳定读取。
- MutableVertexList：提供高效写入能力，如追加顶点、批量设置属性、清空与重置容量等。适用于每帧或批次的动态更新。

```mermaid
classDiagram
class VertexList {
+size() int
+get(index, attribute) value
+iterate(callback) void
}
class MutableVertexList {
+append(...) void
+set(index, attribute, value) void
+clear() void
+ensureCapacity(n) void
}
VertexList <|-- MutableVertexList : "扩展写入能力"
```

图表来源 
- [VertexList.java](file://common/src/api/java/dev/engine_room/flywheel/api/vertex/VertexList.java)
- [MutableVertexList.java](file://common/src/api/java/dev/engine_room/flywheel/api/vertex/MutableVertexList.java)

章节来源
- [VertexList.java](file://common/src/api/java/dev/engine_room/flywheel/api/vertex/VertexList.java)
- [MutableVertexList.java](file://common/src/api/java/dev/engine_room/flywheel/api/vertex/MutableVertexList.java)

### 布局系统与元素类型
- Layout：定义顶点属性的顺序、类型、对齐与步长，确保 CPU 数据与 GPU 输入一致。
- LayoutBuilder：以流式 API 构建 Layout，支持添加标量、向量、矩阵、数组等元素。
- ElementType*：包括 Scalar、Vector、Matrix、Array 等类型，配合 FloatRepr、IntegerRepr、UnsignedIntegerRepr 指定数值表示。
- ValueRepr：通用值表示接口，便于在不同数值类型间进行统一处理。

```mermaid
flowchart TD
Start(["开始构建布局"]) --> AddScalar["添加标量元素<br/>Float/Integer/UnsignedInteger"]
AddScalar --> AddVector["添加向量元素<br/>vec2/vec3/vec4"]
AddVector --> AddMatrix["添加矩阵元素<br/>mat2/mat3/mat4"]
AddMatrix --> AddArray["添加数组元素<br/>固定长度数组"]
AddArray --> Validate["校验元素类型与表示"]
Validate --> Build["生成 Layout"]
Build --> End(["完成"])
```

图表来源 
- [LayoutBuilder.java](file://common/src/api/java/dev/engine_room/flywheel/api/layout/LayoutBuilder.java)
- [ScalarElementType.java](file://common/src/api/java/dev/engine_room/flywheel/api/layout/ScalarElementType.java)
- [VectorElementType.java](file://common/src/api/java/dev/engine_room/flywheel/api/layout/VectorElementType.java)
- [MatrixElementType.java](file://common/src/api/java/dev/engine_room/flywheel/api/layout/MatrixElementType.java)
- [ArrayElementType.java](file://common/src/api/java/dev/engine_room/flywheel/api/layout/ArrayElementType.java)
- [FloatRepr.java](file://common/src/api/java/dev/engine_room/flywheel/api/layout/FloatRepr.java)
- [IntegerRepr.java](file://common/src/api/java/dev/engine_room/flywheel/api/layout/IntegerRepr.java)
- [UnsignedIntegerRepr.java](file://common/src/api/java/dev/engine_room/flywheel/api/layout/UnsignedIntegerRepr.java)
- [ValueRepr.java](file://common/src/api/java/dev/engine_room/flywheel/api/layout/ValueRepr.java)

章节来源
- [Layout.java](file://common/src/api/java/dev/engine_room/flywheel/api/layout/Layout.java)
- [LayoutBuilder.java](file://common/src/api/java/dev/engine_room/flywheel/api/layout/LayoutBuilder.java)
- [ElementType.java](file://common/src/api/java/dev/engine_room/flywheel/api/layout/ElementType.java)
- [ArrayElementType.java](file://common/src/api/java/dev/engine_room/flywheel/api/layout/ArrayElementType.java)
- [VectorElementType.java](file://common/src/api/java/dev/engine_room/flywheel/api/layout/VectorElementType.java)
- [ScalarElementType.java](file://common/src/api/java/dev/engine_room/flywheel/api/layout/ScalarElementType.java)
- [MatrixElementType.java](file://common/src/api/java/dev/engine_room/flywheel/api/layout/MatrixElementType.java)
- [FloatRepr.java](file://common/src/api/java/dev/engine_room/flywheel/api/layout/FloatRepr.java)
- [IntegerRepr.java](file://common/src/api/java/dev/engine_room/flywheel/api/layout/IntegerRepr.java)
- [UnsignedIntegerRepr.java](file://common/src/api/java/dev/engine_room/flywheel/api/layout/UnsignedIntegerRepr.java)
- [ValueRepr.java](file://common/src/api/java/dev/engine_room/flywheel/api/layout/ValueRepr.java)

### 模型与索引集成
- Mesh：将 Layout 与 IndexSequence 组合，形成可绘制的网格。
- Model：聚合多个 Mesh，提供高层几何抽象。
- IndexSequence：描述索引顺序，支持紧凑存储与高效遍历。

```mermaid
classDiagram
class Layout {
+attributes() list
+stride() int
}
class IndexSequence {
+size() int
+get(i) int
+iterate(callback) void
}
class Mesh {
+layout() Layout
+indices() IndexSequence
+vertexCount() int
}
class Model {
+meshes() Mesh[]
+build() void
}
Mesh --> Layout : "使用"
Mesh --> IndexSequence : "引用"
Model --> Mesh : "包含"
```

图表来源 
- [Layout.java](file://common/src/api/java/dev/engine_room/flywheel/api/layout/Layout.java)
- [IndexSequence.java](file://common/src/api/java/dev/engine_room/flywheel/api/model/IndexSequence.java)
- [Mesh.java](file://common/src/api/java/dev/engine_room/flywheel/api/model/Mesh.java)
- [Model.java](file://common/src/api/java/dev/engine_room/flywheel/api/model/Model.java)

章节来源
- [Mesh.java](file://common/src/api/java/dev/engine_room/flywheel/api/model/Mesh.java)
- [Model.java](file://common/src/api/java/dev/engine_room/flywheel/api/model/Model.java)
- [IndexSequence.java](file://common/src/api/java/dev/engine_room/flywheel/api/model/IndexSequence.java)

### 实例化与写入通道
- Instancer：管理实例化数据的生命周期与提交。
- InstanceWriter：提供逐条写入实例属性的通道，避免频繁分配。
- Instance：描述单个实例的属性集合。

```mermaid
sequenceDiagram
participant App as "应用代码"
participant IW as "InstanceWriter"
participant INST as "Instancer"
participant BE as "Backend"
App->>IW : "beginWrite()"
loop 每个实例
App->>IW : "write(instance)"
end
IW->>INST : "flush()"
INST->>BE : "提交实例缓冲区"
BE-->>App : "准备绘制"
```

图表来源 
- [Instancer.java](file://common/src/api/java/dev/engine_room/flywheel/api/instance/Instancer.java)
- [InstanceWriter.java](file://common/src/api/java/dev/engine_room/flywheel/api/instance/InstanceWriter.java)
- [Instance.java](file://common/src/api/java/dev/engine_room/flywheel/api/instance/Instance.java)
- [Backend.java](file://common/src/api/java/dev/engine_room/flywheel/api/backend/Backend.java)

章节来源
- [Instancer.java](file://common/src/api/java/dev/engine_room/flywheel/api/instance/Instancer.java)
- [InstanceWriter.java](file://common/src/api/java/dev/engine_room/flywheel/api/instance/InstanceWriter.java)
- [Instance.java](file://common/src/api/java/dev/engine_room/flywheel/api/instance/Instance.java)

### 后端与渲染上下文
- Backend：抽象底层图形后端能力，负责缓冲区、着色器管线与绘制命令。
- RenderContext：提供当前渲染上下文的访问，如视口、状态、资源绑定等。

```mermaid
classDiagram
class Backend {
+createBuffer(size) Buffer
+upload(data) void
+bind(layout) void
+draw(mesh) void
}
class RenderContext {
+viewport() Viewport
+state() State
+bindResources() void
}
Backend <.. RenderContext : "被上下文使用"
```

图表来源 
- [Backend.java](file://common/src/api/java/dev/engine_room/flywheel/api/backend/Backend.java)
- [RenderContext.java](file://common/src/api/java/dev/engine_room/flywheel/api/backend/RenderContext.java)

章节来源
- [Backend.java](file://common/src/api/java/dev/engine_room/flywheel/api/backend/Backend.java)
- [RenderContext.java](file://common/src/api/java/dev/engine_room/flywheel/api/backend/RenderContext.java)

## 依赖关系分析
顶点数据 API 的依赖关系清晰分层：
- vertex 依赖 layout 以约束数据布局。
- model 依赖 layout 与 index 以描述几何。
- instance 独立于 vertex，但共享后端能力。
- backend 是所有资源的最终承载者。

```mermaid
graph LR
VL["VertexList"] --> L["Layout"]
MVL["MutableVertexList"] --> L
MESH["Mesh"] --> L
MESH --> IDX["IndexSequence"]
MODEL["Model"] --> MESH
INST["Instancer"] --> IW["InstanceWriter"]
IW --> I["Instance"]
VL --> BE["Backend"]
MVL --> BE
MESH --> BE
INST --> BE
RC["RenderContext"] --> BE
```

图表来源 
- [VertexList.java](file://common/src/api/java/dev/engine_room/flywheel/api/vertex/VertexList.java)
- [MutableVertexList.java](file://common/src/api/java/dev/engine_room/flywheel/api/vertex/MutableVertexList.java)
- [Layout.java](file://common/src/api/java/dev/engine_room/flywheel/api/layout/Layout.java)
- [Mesh.java](file://common/src/api/java/dev/engine_room/flywheel/api/model/Mesh.java)
- [IndexSequence.java](file://common/src/api/java/dev/engine_room/flywheel/api/model/IndexSequence.java)
- [Model.java](file://common/src/api/java/dev/engine_room/flywheel/api/model/Model.java)
- [Instancer.java](file://common/src/api/java/dev/engine_room/flywheel/api/instance/Instancer.java)
- [InstanceWriter.java](file://common/src/api/java/dev/engine_room/flywheel/api/instance/InstanceWriter.java)
- [Instance.java](file://common/src/api/java/dev/engine_room/flywheel/api/instance/Instance.java)
- [Backend.java](file://common/src/api/java/dev/engine_room/flywheel/api/backend/Backend.java)
- [RenderContext.java](file://common/src/api/java/dev/engine_room/flywheel/api/backend/RenderContext.java)

章节来源
- [VertexList.java](file://common/src/api/java/dev/engine_room/flywheel/api/vertex/VertexList.java)
- [MutableVertexList.java](file://common/src/api/java/dev/engine_room/flywheel/api/vertex/MutableVertexList.java)
- [Layout.java](file://common/src/api/java/dev/engine_room/flywheel/api/layout/Layout.java)
- [Mesh.java](file://common/src/api/java/dev/engine_room/flywheel/api/model/Mesh.java)
- [Model.java](file://common/src/api/java/dev/engine_room/flywheel/api/model/Model.java)
- [IndexSequence.java](file://common/src/api/java/dev/engine_room/flywheel/api/model/IndexSequence.java)
- [Instancer.java](file://common/src/api/java/dev/engine_room/flywheel/api/instance/Instancer.java)
- [InstanceWriter.java](file://common/src/api/java/dev/engine_room/flywheel/api/instance/InstanceWriter.java)
- [Instance.java](file://common/src/api/java/dev/engine_room/flywheel/api/instance/Instance.java)
- [Backend.java](file://common/src/api/java/dev/engine_room/flywheel/api/backend/Backend.java)
- [RenderContext.java](file://common/src/api/java/dev/engine_room/flywheel/api/backend/RenderContext.java)

## 性能考量
- 批量写入优先：使用 MutableVertexList 的批量追加方法减少调用开销。
- 预分配容量：在已知规模下提前 ensureCapacity，避免频繁扩容拷贝。
- 复用对象：重用 LayoutBuilder 与 InstanceWriter，降低 GC 压力。
- 最小化布局变更：尽量复用相同 Layout，避免重建顶点输入描述。
- 合并绘制：将相同材质与布局的顶点合并批次，减少状态切换。
- 异步提交：在后端允许的范围内，将上传与绘制解耦，利用双缓冲或队列。

[本节为通用指导，不直接分析具体文件]

## 故障排查指南
- 布局不一致：CPU 数据字段顺序或类型与 Layout 不符会导致渲染异常或崩溃。请核对 LayoutBuilder 的添加顺序与 ValueType。
- 越界访问：VertexList 访问索引超出 size 会引发错误。确保遍历范围与写入数量一致。
- 未提交数据：仅写入 MutableVertexList 而未提交至 Backend，GPU 无法读取。需在绘制前完成 upload/flush。
- 实例写入未 flush：InstanceWriter 需显式 flush 才能生效。
- 资源泄漏：后端缓冲区与纹理应遵循生命周期管理，避免重复创建与忘记释放。

章节来源
- [LayoutBuilder.java](file://common/src/api/java/dev/engine_room/flywheel/api/layout/LayoutBuilder.java)
- [VertexList.java](file://common/src/api/java/dev/engine_room/flywheel/api/vertex/VertexList.java)
- [MutableVertexList.java](file://common/src/api/java/dev/engine_room/flywheel/api/vertex/MutableVertexList.java)
- [InstanceWriter.java](file://common/src/api/java/dev/engine_room/flywheel/api/instance/InstanceWriter.java)
- [Backend.java](file://common/src/api/java/dev/engine_room/flywheel/api/backend/Backend.java)

## 结论
顶点数据 API 通过清晰的接口分层与严格的布局约束，实现了高效、安全的顶点数据构建与渲染流程。合理使用 MutableVertexList 进行批量写入、结合 Layout 保证数据一致性，并通过 Instancer 与 Backend 协同完成实例化与提交，可在保证性能的同时避免常见陷阱。建议在实践中遵循批量写入、预分配、复用对象与最小化状态切换等最佳实践。

[本节为总结性内容，不直接分析具体文件]

## 附录
- 高效构建顶点数据示例步骤（路径参考）
  - 使用 LayoutBuilder 构建 Layout，定义属性顺序与类型。
  - 获取 MutableVertexList，按需 ensureCapacity。
  - 循环 append/set 填充顶点属性。
  - 提交至 Backend，并在 RenderContext 中绑定资源。
  - 使用 VertexList 进行只读访问或交由渲染管线消费。
- 动态更新顶点数据示例步骤（路径参考）
  - 复用现有 MutableVertexList，clear 或覆盖写入。
  - 保持 Layout 不变，避免重建布局。
  - 提交增量或全量更新，尽量减少 GPU 传输。
- 优化渲染性能示例步骤（路径参考）
  - 合并相同布局与材质的批次。
  - 使用索引绘制减少重复顶点。
  - 合理划分实例批次，避免过大导致内存抖动。

章节来源
- [LayoutBuilder.java](file://common/src/api/java/dev/engine_room/flywheel/api/layout/LayoutBuilder.java)
- [MutableVertexList.java](file://common/src/api/java/dev/engine_room/flywheel/api/vertex/MutableVertexList.java)
- [VertexList.java](file://common/src/api/java/dev/engine_room/flywheel/api/vertex/VertexList.java)
- [Backend.java](file://common/src/api/java/dev/engine_room/flywheel/api/backend/Backend.java)
- [RenderContext.java](file://common/src/api/java/dev/engine_room/flywheel/api/backend/RenderContext.java)