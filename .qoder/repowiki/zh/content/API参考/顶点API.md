# 顶点API

<cite>
**本文档引用的文件**   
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
- [LayoutImpl.java](file://common/src/main/java/dev/engine_room/flywheel/impl/layout/LayoutImpl.java)
- [LayoutBuilderImpl.java](file://common/src/main/java/dev/engine_room/flywheel/impl/layout/LayoutBuilderImpl.java)
- [GlVertexArray.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/gl/array/GlVertexArray.java)
- [Buffer.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/gl/buffer/Buffer.java)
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
本参考文档聚焦于Flywheel的顶点系统API，重点覆盖以下主题：
- VertexList与MutableVertexList接口的使用方式与职责边界
- 顶点数据的创建、修改与提交流程
- 顶点缓冲区管理与批量操作策略
- 内存优化与泄漏防护实践
- 与布局系统的集成方式（Layout、ElementType、ValueRepr等）
- 高效构建与更新顶点数据的具体示例路径与最佳实践

## 项目结构
顶点系统API位于common模块的api层，实现位于impl层，底层GPU资源绑定在backend/gl层。关键目录与职责如下：
- api/vertex：顶点列表接口定义（只读与可变）
- api/layout：顶点布局描述（元素类型、值表示、矩阵/向量/标量/数组等）
- impl/layout：布局构建器与实现的默认实现
- backend/gl/array：OpenGL顶点数组对象封装
- backend/gl/buffer：通用缓冲抽象

```mermaid
graph TB
subgraph "API层"
VList["VertexList<br/>只读顶点视图"]
MVList["MutableVertexList<br/>可写顶点视图"]
Layout["Layout<br/>顶点布局描述"]
LBuilder["LayoutBuilder<br/>布局构建器"]
EType["ElementType<br/>元素类型集合"]
VRep["ValueRepr<br/>值表示"]
end
subgraph "实现层"
LImpl["LayoutImpl<br/>布局实现"]
LBImpl["LayoutBuilderImpl<br/>构建器实现"]
end
subgraph "后端层"
VA["GlVertexArray<br/>VAO封装"]
Buf["Buffer<br/>缓冲抽象"]
end
VList --> Layout
MVList --> Layout
LBuilder --> Layout
LImpl --> Layout
LBImpl --> LBuilder
Layout --> VA
VA --> Buf
```

**图表来源** 
- [VertexList.java](file://common/src/api/java/dev/engine_room/flywheel/api/vertex/VertexList.java)
- [MutableVertexList.java](file://common/src/api/java/dev/engine_room/flywheel/api/vertex/MutableVertexList.java)
- [Layout.java](file://common/src/api/java/dev/engine_room/flywheel/api/layout/Layout.java)
- [LayoutBuilder.java](file://common/src/api/java/dev/engine_room/flywheel/api/layout/LayoutBuilder.java)
- [ElementType.java](file://common/src/api/java/dev/engine_room/flywheel/api/layout/ElementType.java)
- [ValueRepr.java](file://common/src/api/java/dev/engine_room/flywheel/api/layout/ValueRepr.java)
- [LayoutImpl.java](file://common/src/main/java/dev/engine_room/flywheel/impl/layout/LayoutImpl.java)
- [LayoutBuilderImpl.java](file://common/src/main/java/dev/engine_room/flywheel/impl/layout/LayoutBuilderImpl.java)
- [GlVertexArray.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/gl/array/GlVertexArray.java)
- [Buffer.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/gl/buffer/Buffer.java)

**章节来源**
- [VertexList.java](file://common/src/api/java/dev/engine_room/flywheel/api/vertex/VertexList.java)
- [MutableVertexList.java](file://common/src/api/java/dev/engine_room/flywheel/api/vertex/MutableVertexList.java)
- [Layout.java](file://common/src/api/java/dev/engine_room/flywheel/api/layout/Layout.java)
- [LayoutBuilder.java](file://common/src/api/java/dev/engine_room/flywheel/api/layout/LayoutBuilder.java)
- [GlVertexArray.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/gl/array/GlVertexArray.java)
- [Buffer.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/gl/buffer/Buffer.java)

## 核心组件
- VertexList：提供对顶点数据的只读访问，常用于渲染阶段读取已提交的顶点数据。
- MutableVertexList：提供对顶点数据的写入能力，用于构建或更新顶点缓冲区内容。
- Layout：描述顶点属性的布局（偏移、步长、数据类型），是CPU到GPU数据映射的关键契约。
- LayoutBuilder：以流式API构建Layout，支持标量、向量、矩阵、数组等元素类型。
- ElementType/ValueRepr：定义顶点元素的类型与数值表示（如浮点、整数、无符号整数）。
- GlVertexArray：封装OpenGL顶点数组对象，负责属性绑定与绘制调用。
- Buffer：底层缓冲抽象，承载顶点数据在GPU侧的存储。

**章节来源**
- [VertexList.java](file://common/src/api/java/dev/engine_room/flywheel/api/vertex/VertexList.java)
- [MutableVertexList.java](file://common/src/api/java/dev/engine_room/flywheel/api/vertex/MutableVertexList.java)
- [Layout.java](file://common/src/api/java/dev/engine_room/flywheel/api/layout/Layout.java)
- [LayoutBuilder.java](file://common/src/api/java/dev/engine_room/flywheel/api/layout/LayoutBuilder.java)
- [ElementType.java](file://common/src/api/java/dev/engine_room/flywheel/api/layout/ElementType.java)
- [ValueRepr.java](file://common/src/api/java/dev/engine_room/flywheel/api/layout/ValueRepr.java)
- [GlVertexArray.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/gl/array/GlVertexArray.java)
- [Buffer.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/gl/buffer/Buffer.java)

## 架构总览
顶点系统采用“布局驱动”的设计：先通过LayoutBuilder定义顶点布局，再基于该布局向MutableVertexList写入数据，最后由后端将布局与缓冲绑定到GlVertexArray进行绘制。

```mermaid
sequenceDiagram
participant App as "应用代码"
participant Builder as "LayoutBuilder"
participant Layout as "Layout"
participant MVL as "MutableVertexList"
participant VAO as "GlVertexArray"
participant Buf as "Buffer"
App->>Builder : "定义顶点属性(标量/向量/矩阵/数组)"
Builder-->>App : "返回Layout"
App->>MVL : "根据Layout写入顶点数据"
MVL->>Buf : "提交数据到缓冲"
App->>VAO : "绑定Layout与缓冲"
VAO-->>App : "准备绘制"
```

**图表来源** 
- [LayoutBuilder.java](file://common/src/api/java/dev/engine_room/flywheel/api/layout/LayoutBuilder.java)
- [Layout.java](file://common/src/api/java/dev/engine_room/flywheel/api/layout/Layout.java)
- [MutableVertexList.java](file://common/src/api/java/dev/engine_room/flywheel/api/vertex/MutableVertexList.java)
- [GlVertexArray.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/gl/array/GlVertexArray.java)
- [Buffer.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/gl/buffer/Buffer.java)

## 详细组件分析

### 顶点列表接口：VertexList与MutableVertexList
- 职责划分
  - VertexList：只读访问，适合渲染时遍历或采样顶点数据。
  - MutableVertexList：写入接口，适合帧内增量更新或批量构建。
- 典型用法
  - 创建：通过引擎提供的工厂方法获取实例（具体工厂类不在本文范围）。
  - 写入：按Layout定义的属性顺序与步长写入数据。
  - 提交：将写入的数据同步到底层Buffer，并更新有效范围。
  - 只读：在渲染阶段使用VertexList避免意外修改。

```mermaid
classDiagram
class VertexList {
+size() int
+get(index, out) void
+forEach(callback) void
}
class MutableVertexList {
+size() int
+set(index, data) void
+append(data) void
+clear() void
+submit() void
}
VertexList <|-- MutableVertexList : "扩展写入能力"
```

**图表来源** 
- [VertexList.java](file://common/src/api/java/dev/engine_room/flywheel/api/vertex/VertexList.java)
- [MutableVertexList.java](file://common/src/api/java/dev/engine_room/flywheel/api/vertex/MutableVertexList.java)

**章节来源**
- [VertexList.java](file://common/src/api/java/dev/engine_room/flywheel/api/vertex/VertexList.java)
- [MutableVertexList.java](file://common/src/api/java/dev/engine_room/flywheel/api/vertex/MutableVertexList.java)

### 布局系统：Layout与LayoutBuilder
- 设计要点
  - Layout精确描述每个属性的类型、大小、对齐与偏移，确保CPU与GPU一致。
  - LayoutBuilder提供链式API，支持标量、向量、矩阵、数组等复杂类型。
  - ValueRepr与ElementType组合表达数值类型（如float、int、uint）。
- 构建流程
  - 使用LayoutBuilder声明属性序列。
  - 生成不可变的Layout供后续写入与绑定。
  - 绑定到GlVertexArray后，GPU可按相同布局解析顶点数据。

```mermaid
flowchart TD
Start(["开始"]) --> Define["定义属性序列<br/>标量/向量/矩阵/数组"]
Define --> Build["构建Layout"]
Build --> Validate{"布局校验通过?"}
Validate --> |否| Fix["修正属性类型/对齐/偏移"]
Fix --> Build
Validate --> |是| Bind["绑定到VAO与Buffer"]
Bind --> End(["完成"])
```

**图表来源** 
- [LayoutBuilder.java](file://common/src/api/java/dev/engine_room/flywheel/api/layout/LayoutBuilder.java)
- [Layout.java](file://common/src/api/java/dev/engine_room/flywheel/api/layout/Layout.java)
- [ElementType.java](file://common/src/api/java/dev/engine_room/flywheel/api/layout/ElementType.java)
- [ValueRepr.java](file://common/src/api/java/dev/engine_room/flywheel/api/layout/ValueRepr.java)
- [FloatRepr.java](file://common/src/api/java/dev/engine_room/flywheel/api/layout/FloatRepr.java)
- [IntegerRepr.java](file://common/src/api/java/dev/engine_room/flywheel/api/layout/IntegerRepr.java)
- [UnsignedIntegerRepr.java](file://common/src/api/java/dev/engine_room/flywheel/api/layout/UnsignedIntegerRepr.java)
- [ArrayElementType.java](file://common/src/api/java/dev/engine_room/flywheel/api/layout/ArrayElementType.java)
- [VectorElementType.java](file://common/src/api/java/dev/engine_room/flywheel/api/layout/VectorElementType.java)
- [ScalarElementType.java](file://common/src/api/java/dev/engine_room/flywheel/api/layout/ScalarElementType.java)
- [MatrixElementType.java](file://common/src/api/java/dev/engine_room/flywheel/api/layout/MatrixElementType.java)

**章节来源**
- [LayoutBuilder.java](file://common/src/api/java/dev/engine_room/flywheel/api/layout/LayoutBuilder.java)
- [Layout.java](file://common/src/api/java/dev/engine_room/flywheel/api/layout/Layout.java)
- [ElementType.java](file://common/src/api/java/dev/engine_room/flywheel/api/layout/ElementType.java)
- [ValueRepr.java](file://common/src/api/java/dev/engine_room/flywheel/api/layout/ValueRepr.java)
- [FloatRepr.java](file://common/src/api/java/dev/engine_room/flywheel/api/layout/FloatRepr.java)
- [IntegerRepr.java](file://common/src/api/java/dev/engine_room/flywheel/api/layout/IntegerRepr.java)
- [UnsignedIntegerRepr.java](file://common/src/api/java/dev/engine_room/flywheel/api/layout/UnsignedIntegerRepr.java)
- [ArrayElementType.java](file://common/src/api/java/dev/engine_room/flywheel/api/layout/ArrayElementType.java)
- [VectorElementType.java](file://common/src/api/java/dev/engine_room/flywheel/api/layout/VectorElementType.java)
- [ScalarElementType.java](file://common/src/api/java/dev/engine_room/flywheel/api/layout/ScalarElementType.java)
- [MatrixElementType.java](file://common/src/api/java/dev/engine_room/flywheel/api/layout/MatrixElementType.java)

### 后端绑定：GlVertexArray与Buffer
- GlVertexArray负责将Layout描述的属性绑定到具体的Buffer，并维护绘制所需的状态。
- Buffer抽象了底层存储，支持上传数据、更新子区域、释放资源等操作。
- 典型流程：创建Buffer -> 写入数据 -> 绑定到VAO -> 设置属性指针 -> 绘制。

```mermaid
sequenceDiagram
participant CPU as "CPU端"
participant MVL as "MutableVertexList"
participant Buf as "Buffer"
participant VAO as "GlVertexArray"
CPU->>MVL : "写入顶点数据"
MVL->>Buf : "提交数据(更新/追加)"
CPU->>VAO : "绑定Buffer与Layout"
VAO-->>CPU : "属性指针就绪"
CPU->>VAO : "执行绘制调用"
```

**图表来源** 
- [GlVertexArray.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/gl/array/GlVertexArray.java)
- [Buffer.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/gl/buffer/Buffer.java)
- [MutableVertexList.java](file://common/src/api/java/dev/engine_room/flywheel/api/vertex/MutableVertexList.java)

**章节来源**
- [GlVertexArray.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/gl/array/GlVertexArray.java)
- [Buffer.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/gl/buffer/Buffer.java)

### 实现细节：LayoutImpl与LayoutBuilderImpl
- LayoutImpl：提供布局的运行时查询（属性数量、偏移、步长、类型信息），供VAO绑定使用。
- LayoutBuilderImpl：实现链式构建逻辑，校验类型兼容性，生成不可变Layout。

```mermaid
classDiagram
class LayoutImpl {
+attributeCount() int
+offset(attrIndex) int
+stride() int
+type(attrIndex) ElementType
}
class LayoutBuilderImpl {
+addScalar(name, type, repr) self
+addVector(name, dims, type, repr) self
+addMatrix(name, rows, cols, type, repr) self
+build() Layout
}
LayoutImpl ..|> Layout : "实现"
LayoutBuilderImpl ..|> LayoutBuilder : "实现"
```

**图表来源** 
- [LayoutImpl.java](file://common/src/main/java/dev/engine_room/flywheel/impl/layout/LayoutImpl.java)
- [LayoutBuilderImpl.java](file://common/src/main/java/dev/engine_room/flywheel/impl/layout/LayoutBuilderImpl.java)
- [Layout.java](file://common/src/api/java/dev/engine_room/flywheel/api/layout/Layout.java)
- [LayoutBuilder.java](file://common/src/api/java/dev/engine_room/flywheel/api/layout/LayoutBuilder.java)

**章节来源**
- [LayoutImpl.java](file://common/src/main/java/dev/engine_room/flywheel/impl/layout/LayoutImpl.java)
- [LayoutBuilderImpl.java](file://common/src/main/java/dev/engine_room/flywheel/impl/layout/LayoutBuilderImpl.java)

## 依赖关系分析
- 耦合关系
  - MutableVertexList依赖Layout以确定写入格式；Layout依赖ElementType与ValueRepr定义类型语义。
  - GlVertexArray依赖Layout与Buffer完成属性绑定与绘制。
- 外部依赖
  - OpenGL API通过GlVertexArray暴露给上层；Buffer抽象屏蔽平台差异。
- 循环依赖检查
  - 当前分层清晰，未见循环依赖；API层不依赖实现层与后端层。

```mermaid
graph LR
MVList["MutableVertexList"] --> Layout["Layout"]
Layout --> EType["ElementType"]
Layout --> VRep["ValueRepr"]
Layout --> Impl["LayoutImpl"]
VAO["GlVertexArray"] --> Layout
VAO --> Buf["Buffer"]
```

**图表来源** 
- [MutableVertexList.java](file://common/src/api/java/dev/engine_room/flywheel/api/vertex/MutableVertexList.java)
- [Layout.java](file://common/src/api/java/dev/engine_room/flywheel/api/layout/Layout.java)
- [ElementType.java](file://common/src/api/java/dev/engine_room/flywheel/api/layout/ElementType.java)
- [ValueRepr.java](file://common/src/api/java/dev/engine_room/flywheel/api/layout/ValueRepr.java)
- [LayoutImpl.java](file://common/src/main/java/dev/engine_room/flywheel/impl/layout/LayoutImpl.java)
- [GlVertexArray.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/gl/array/GlVertexArray.java)
- [Buffer.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/gl/buffer/Buffer.java)

**章节来源**
- [MutableVertexList.java](file://common/src/api/java/dev/engine_room/flywheel/api/vertex/MutableVertexList.java)
- [Layout.java](file://common/src/api/java/dev/engine_room/flywheel/api/layout/Layout.java)
- [GlVertexArray.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/gl/array/GlVertexArray.java)
- [Buffer.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/gl/buffer/Buffer.java)

## 性能考虑
- 批量操作
  - 优先使用一次性提交（submit）而非逐条更新，减少GPU/CPU同步开销。
  - 对于频繁更新的顶点，采用环形缓冲或双缓冲策略，避免每帧重新分配。
- 内存优化
  - 合理选择ValueRepr（如用半精度或整数量化降低带宽）。
  - 使用紧凑布局（最小化填充与对齐浪费），提高缓存命中率。
  - 复用Layout实例，避免重复构建带来的CPU开销。
- 绘制效率
  - 合并相近材质的绘制批次，减少状态切换。
  - 使用索引缓冲减少重复顶点传输。
- 线程安全
  - 在渲染线程外写入顶点数据，提交前确保可见性。
  - 避免多线程同时写入同一MutableVertexList。

[本节为通用指导，不直接分析具体文件]

## 故障排查指南
- 常见问题
  - 布局不一致：CPU写入与GPU期望的Layout不匹配导致显示异常。
  - 越界写入：index超出size或未正确提交导致未定义行为。
  - 资源泄漏：未释放Buffer或VAO导致内存增长。
- 诊断步骤
  - 校验Layout属性顺序、类型与对齐是否与写入一致。
  - 打印size与提交范围，确认数据有效性。
  - 使用调试工具捕获VAO绑定状态与Buffer内容。
- 修复建议
  - 统一使用LayoutBuilder构建Layout，避免手写偏移错误。
  - 在提交前后记录日志，定位失败点。
  - 确保生命周期管理：创建即绑定，销毁即释放。

**章节来源**
- [LayoutBuilder.java](file://common/src/api/java/dev/engine_room/flywheel/api/layout/LayoutBuilder.java)
- [Layout.java](file://common/src/api/java/dev/engine_room/flywheel/api/layout/Layout.java)
- [GlVertexArray.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/gl/array/GlVertexArray.java)
- [Buffer.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/gl/buffer/Buffer.java)

## 结论
Flywheel顶点系统通过清晰的接口分层与布局驱动的绑定机制，提供了高效、可控的顶点数据处理能力。遵循本文档的最佳实践，可以在保证性能的同时，降低内存泄漏风险，提升渲染稳定性。

[本节为总结，不直接分析具体文件]

## 附录
- 高效构建与更新顶点数据的示例路径
  - 使用LayoutBuilder定义布局：参见[LayoutBuilder.java](file://common/src/api/java/dev/engine_room/flywheel/api/layout/LayoutBuilder.java)
  - 写入顶点数据：参见[MutableVertexList.java](file://common/src/api/java/dev/engine_room/flywheel/api/vertex/MutableVertexList.java)
  - 提交与绑定：参见[GlVertexArray.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/gl/array/GlVertexArray.java)、[Buffer.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/gl/buffer/Buffer.java)
- 与布局系统的集成
  - 类型与表示：参见[ElementType.java](file://common/src/api/java/dev/engine_room/flywheel/api/layout/ElementType.java)、[ValueRepr.java](file://common/src/api/java/dev/engine_room/flywheel/api/layout/ValueRepr.java)
  - 具体类型：参见[FloatRepr.java](file://common/src/api/java/dev/engine_room/flywheel/api/layout/FloatRepr.java)、[IntegerRepr.java](file://common/src/api/java/dev/engine_room/flywheel/api/layout/IntegerRepr.java)、[UnsignedIntegerRepr.java](file://common/src/api/java/dev/engine_room/flywheel/api/layout/UnsignedIntegerRepr.java)
  - 复合类型：参见[VectorElementType.java](file://common/src/api/java/dev/engine_room/flywheel/api/layout/VectorElementType.java)、[MatrixElementType.java](file://common/src/api/java/dev/engine_room/flywheel/api/layout/MatrixElementType.java)、[ArrayElementType.java](file://common/src/api/java/dev/engine_room/flywheel/api/layout/ArrayElementType.java)、[ScalarElementType.java](file://common/src/api/java/dev/engine_room/flywheel/api/layout/ScalarElementType.java)
- 实现参考
  - 布局实现：参见[LayoutImpl.java](file://common/src/main/java/dev/engine_room/flywheel/impl/layout/LayoutImpl.java)
  - 构建器实现：参见[LayoutBuilderImpl.java](file://common/src/main/java/dev/engine_room/flywheel/impl/layout/LayoutBuilderImpl.java)