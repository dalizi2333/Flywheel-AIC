# 模型系统 API

<cite>
**本文引用的文件**
- [Model.java](file://common/src/api/java/dev/engine_room/flywheel/api/model/Model.java)
- [Mesh.java](file://common/src/api/java/dev/engine_room/flywheel/api/model/Mesh.java)
- [IndexSequence.java](file://common/src/api/java/dev/engine_room/flywheel/api/model/IndexSequence.java)
- [VertexList.java](file://common/src/api/java/dev/engine_room/flywheel/api/vertex/VertexList.java)
- [MutableVertexList.java](file://common/src/api/java/dev/engine_room/flywheel/api/vertex/MutableVertexList.java)
- [Material.java](file://common/src/api/java/dev/engine_room/flywheel/api/material/Material.java)
- [InstancerProvider.java](file://common/src/api/java/dev/engine_room/flywheel/api/instance/InstancerProvider.java)
- [InstanceType.java](file://common/src/api/java/dev/engine_room/flywheel/api/instance/InstanceType.java)
- [SingleMeshModel.java](file://common/src/lib/java/dev/engine_room/flywheel/lib/model/SingleMeshModel.java)
- [SimpleModel.java](file://common/src/lib/java/dev/engine_room/flywheel/lib/model/SimpleModel.java)
- [EmptyModel.java](file://common/src/lib/java/dev/engine_room/flywheel/lib/model/EmptyModel.java)
- [LineModelBuilder.java](file://common/src/lib/java/dev/engine_room/flywheel/lib/model/LineModelBuilder.java)
- [RetexturedMesh.java](file://common/src/lib/java/dev/engine_room/flywheel/lib/model/RetexturedMesh.java)
- [QuadIndexSequence.java](file://common/src/lib/java/dev/engine_room/flywheel/lib/model/QuadIndexSequence.java)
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
10. [附录：代码示例与最佳实践](#附录代码示例与最佳实践)

## 简介
本参考文档聚焦 Flywheel 模型系统的 API，围绕 Model、Mesh 与 IndexSequence 三大核心接口展开，说明 3D 模型的定义方式、网格数据结构与顶点索引管理，以及批量绘制支持。同时涵盖模型的加载、缓存与渲染优化机制，并提供完整的自定义模型创建与渲染流程示例路径，帮助开发者快速上手并高效扩展。

## 项目结构
Flywheel 的模型系统位于 common/src/api 下的 model、vertex、material、instance 等包中，lib 层提供常用实现与工具类。关键组织方式如下：
- api/model：模型抽象（Model、Mesh、IndexSequence）
- api/vertex：顶点数据读写（VertexList、MutableVertexList）
- api/material：材质配置（Material 及其着色器相关）
- api/instance：实例化与渲染管线入口（InstancerProvider、InstanceType）
- lib/model：常见模型与网格实现（SingleMeshModel、SimpleModel、EmptyModel、LineModelBuilder、RetexturedMesh、QuadIndexSequence）

```mermaid
graph TB
subgraph "API 层"
A["Model"]
B["Mesh"]
C["IndexSequence"]
D["VertexList / MutableVertexList"]
E["Material"]
F["InstancerProvider / InstanceType"]
end
subgraph "Lib 实现"
G["SingleMeshModel"]
H["SimpleModel"]
I["EmptyModel"]
J["LineModelBuilder"]
K["RetexturedMesh"]
L["QuadIndexSequence"]
end
A --> B
B --> C
B --> D
A --> E
F --> A
G --> A
H --> A
I --> A
J --> B
K --> B
L --> C
```

图表来源
- [Model.java:1-35](file://common/src/api/java/dev/engine_room/flywheel/api/model/Model.java#L1-L35)
- [Mesh.java:1-35](file://common/src/api/java/dev/engine_room/flywheel/api/model/Mesh.java#L1-L35)
- [IndexSequence.java:1-14](file://common/src/api/java/dev/engine_room/flywheel/api/model/IndexSequence.java#L1-L14)
- [VertexList.java:1-77](file://common/src/api/java/dev/engine_room/flywheel/api/vertex/VertexList.java#L1-L77)
- [MutableVertexList.java:1-32](file://common/src/api/java/dev/engine_room/flywheel/api/vertex/MutableVertexList.java#L1-L32)
- [Material.java:1-103](file://common/src/api/java/dev/engine_room/flywheel/api/material/Material.java#L1-L103)
- [InstancerProvider.java:1-49](file://common/src/api/java/dev/engine_room/flywheel/api/instance/InstancerProvider.java#L1-L49)
- [InstanceType.java:1-63](file://common/src/api/java/dev/engine_room/flywheel/api/instance/InstanceType.java#L1-L63)
- [SingleMeshModel.java:1-32](file://common/src/lib/java/dev/engine_room/flywheel/lib/model/SingleMeshModel.java#L1-L32)
- [SimpleModel.java:1-28](file://common/src/lib/java/dev/engine_room/flywheel/lib/model/SimpleModel.java#L1-L28)
- [EmptyModel.java:1-25](file://common/src/lib/java/dev/engine_room/flywheel/lib/model/EmptyModel.java#L1-L25)
- [LineModelBuilder.java:82-183](file://common/src/lib/java/dev/engine_room/flywheel/lib/model/LineModelBuilder.java#L82-L183)
- [RetexturedMesh.java:1-37](file://common/src/lib/java/dev/engine_room/flywheel/lib/model/RetexturedMesh.java#L1-L37)
- [QuadIndexSequence.java:1-31](file://common/src/lib/java/dev/engine_room/flywheel/lib/model/QuadIndexSequence.java#L1-L31)

章节来源
- [Model.java:1-35](file://common/src/api/java/dev/engine_room/flywheel/api/model/Model.java#L1-L35)
- [Mesh.java:1-35](file://common/src/api/java/dev/engine_room/flywheel/api/model/Mesh.java#L1-L35)
- [IndexSequence.java:1-14](file://common/src/api/java/dev/engine_room/flywheel/api/model/IndexSequence.java#L1-L14)
- [InstancerProvider.java:1-49](file://common/src/api/java/dev/engine_room/flywheel/api/instance/InstancerProvider.java#L1-L49)

## 核心组件
- Model：描述一个可渲染的 3D 模型，包含多个已配置 Mesh（材质+网格）列表与包围球信息。
- Mesh：承载任意顶点数据的容器，支持写入顶点列表、提供索引序列与索引数量、包围球。
- IndexSequence：表示无符号整数顶点索引序列，用于批量填充到内存区域以驱动 GPU 绘制。
- VertexList / MutableVertexList：只读与可写的顶点视图，定义位置、颜色、纹理坐标、光照、法线等字段访问与批量写入方法。
- Material：材质配置，包括着色器、雾效、裁剪、光照模式、深度测试、透明度、写掩码、覆盖层、AO 等。
- InstancerProvider / InstanceType：实例化提供者与类型元数据，负责将 Model 与实例布局、着色器绑定到渲染管线，控制渲染顺序与批处理。

章节来源
- [Model.java:1-35](file://common/src/api/java/dev/engine_room/flywheel/api/model/Model.java#L1-L35)
- [Mesh.java:1-35](file://common/src/api/java/dev/engine_room/flywheel/api/model/Mesh.java#L1-L35)
- [IndexSequence.java:1-14](file://common/src/api/java/dev/engine_room/flywheel/api/model/IndexSequence.java#L1-L14)
- [VertexList.java:1-77](file://common/src/api/java/dev/engine_room/flywheel/api/vertex/VertexList.java#L1-L77)
- [MutableVertexList.java:1-32](file://common/src/api/java/dev/engine_room/flywheel/api/vertex/MutableVertexList.java#L1-L32)
- [Material.java:1-103](file://common/src/api/java/dev/engine_room/flywheel/api/material/Material.java#L1-L103)
- [InstancerProvider.java:1-49](file://common/src/api/java/dev/engine_room/flywheel/api/instance/InstancerProvider.java#L1-L49)
- [InstanceType.java:1-63](file://common/src/api/java/dev/engine_room/flywheel/api/instance/InstanceType.java#L1-L63)

## 架构总览
下图展示了从 Model 到渲染的关键路径：通过 InstancerProvider 获取 Instancer，按 Model.meshes() 的顺序进行批次绘制；每个 Mesh 通过 write() 将顶点数据写入顶点缓冲，并通过 indexSequence() 生成索引序列，最终由后端执行批量绘制。

```mermaid
sequenceDiagram
participant App as "应用代码"
participant Provider as "InstancerProvider"
participant Model as "Model"
participant Mesh as "Mesh"
participant VList as "MutableVertexList"
participant IDX as "IndexSequence"
participant Backend as "渲染后端"
App->>Provider : instancer(type, model, bias)
Provider-->>App : Instancer
App->>Model : meshes()
Model-->>App : List<ConfiguredMesh>
loop 遍历每个 ConfiguredMesh
App->>Mesh : vertexCount(), boundingSphere()
App->>VList : write(mesh)
Mesh->>VList : 写入顶点数据
App->>IDX : fill(ptr, count)
IDX-->>Backend : 写入索引序列
Backend-->>Backend : 批量绘制(按 bias 排序)
end
```

图表来源
- [InstancerProvider.java:1-49](file://common/src/api/java/dev/engine_room/flywheel/api/instance/InstancerProvider.java#L1-L49)
- [Model.java:1-35](file://common/src/api/java/dev/engine_room/flywheel/api/model/Model.java#L1-L35)
- [Mesh.java:1-35](file://common/src/api/java/dev/engine_room/flywheel/api/model/Mesh.java#L1-L35)
- [IndexSequence.java:1-14](file://common/src/api/java/dev/engine_room/flywheel/api/model/IndexSequence.java#L1-L14)
- [VertexList.java:1-77](file://common/src/api/java/dev/engine_room/flywheel/api/vertex/VertexList.java#L1-L77)
- [MutableVertexList.java:1-32](file://common/src/api/java/dev/engine_room/flywheel/api/vertex/MutableVertexList.java#L1-L32)

## 详细组件分析

### Model 接口与实现
- 职责：暴露模型的所有已配置网格（材质+网格）及包围球，供渲染管线按序绘制。
- 关键点：
  - meshes() 返回不可变列表，保证渲染顺序稳定。
  - boundingSphere() 返回 (x,y,z,radius) 包围球，用于视锥剔除与 LOD。
- 常见实现：
  - SingleMeshModel：单网格模型包装。
  - SimpleModel：多网格模型聚合，自动计算包围球。
  - EmptyModel：空模型占位。

```mermaid
classDiagram
class Model {
+meshes() ConfiguredMesh[]
+boundingSphere() Vector4fc
}
class ConfiguredMesh {
+material Material
+mesh Mesh
}
class SingleMeshModel {
-mesh Mesh
-meshList ConfiguredMesh[]
+meshes() ConfiguredMesh[]
+boundingSphere() Vector4fc
}
class SimpleModel {
-meshes ConfiguredMesh[]
-boundingSphere Vector4fc
+meshes() ConfiguredMesh[]
+boundingSphere() Vector4fc
}
class EmptyModel {
+meshes() ConfiguredMesh[]
+boundingSphere() Vector4fc
}
Model <|.. SingleMeshModel
Model <|.. SimpleModel
Model <|.. EmptyModel
ConfiguredMesh --> Material : "关联"
ConfiguredMesh --> Mesh : "关联"
```

图表来源
- [Model.java:1-35](file://common/src/api/java/dev/engine_room/flywheel/api/model/Model.java#L1-L35)
- [SingleMeshModel.java:1-32](file://common/src/lib/java/dev/engine_room/flywheel/lib/model/SingleMeshModel.java#L1-L32)
- [SimpleModel.java:1-28](file://common/src/lib/java/dev/engine_room/flywheel/lib/model/SimpleModel.java#L1-L28)
- [EmptyModel.java:1-25](file://common/src/lib/java/dev/engine_room/flywheel/lib/model/EmptyModel.java#L1-L25)

章节来源
- [Model.java:1-35](file://common/src/api/java/dev/engine_room/flywheel/api/model/Model.java#L1-L35)
- [SingleMeshModel.java:1-32](file://common/src/lib/java/dev/engine_room/flywheel/lib/model/SingleMeshModel.java#L1-L32)
- [SimpleModel.java:1-28](file://common/src/lib/java/dev/engine_room/flywheel/lib/model/SimpleModel.java#L1-L28)
- [EmptyModel.java:1-25](file://common/src/lib/java/dev/engine_room/flywheel/lib/model/EmptyModel.java#L1-L25)

### Mesh 接口与顶点数据
- 职责：封装顶点数据与索引，支持写入顶点列表、提供索引序列与索引数量、包围球。
- 关键点：
  - vertexCount() 与 write(MutableVertexList) 配合完成顶点数据拷贝或转换。
  - indexSequence() 与 indexCount() 用于批量索引填充与绘制。
  - boundingSphere() 提供几何包围体。
- 典型用法：
  - 直接实现 Mesh 或使用 RetexturedMesh 对已有 Mesh 做纹理替换。

```mermaid
classDiagram
class Mesh {
+vertexCount() int
+write(vertexList) void
+indexSequence() IndexSequence
+indexCount() int
+boundingSphere() Vector4fc
}
class VertexList {
+x(i) float
+y(i) float
+z(i) float
+r(i) float
+g(i) float
+b(i) float
+a(i) float
+u(i) float
+v(i) float
+overlay(i) int
+light(i) int
+normalX(i) float
+normalY(i) float
+normalZ(i) float
+write(dst, srcIndex, dstIndex) void
+writeAll(dst) void
+vertexCount() int
}
class MutableVertexList {
+x(i,v) void
+y(i,v) void
+z(i,v) void
+r(i,v) void
+g(i,v) void
+b(i,v) void
+a(i,v) void
+u(i,v) void
+v(i,v) void
+overlay(i,v) void
+light(i,v) void
+normalX(i,v) void
+normalY(i,v) void
+normalZ(i,v) void
}
class RetexturedMesh {
-mesh Mesh
-sprite TextureAtlasSprite
+vertexCount() int
+write(vertexList) void
+indexSequence() IndexSequence
+indexCount() int
+boundingSphere() Vector4fc
}
Mesh <|-- RetexturedMesh
VertexList <|-- MutableVertexList
```

图表来源
- [Mesh.java:1-35](file://common/src/api/java/dev/engine_room/flywheel/api/model/Mesh.java#L1-L35)
- [VertexList.java:1-77](file://common/src/api/java/dev/engine_room/flywheel/api/vertex/VertexList.java#L1-L77)
- [MutableVertexList.java:1-32](file://common/src/api/java/dev/engine_room/flywheel/api/vertex/MutableVertexList.java#L1-L32)
- [RetexturedMesh.java:1-37](file://common/src/lib/java/dev/engine_room/flywheel/lib/model/RetexturedMesh.java#L1-L37)

章节来源
- [Mesh.java:1-35](file://common/src/api/java/dev/engine_room/flywheel/api/model/Mesh.java#L1-L35)
- [VertexList.java:1-77](file://common/src/api/java/dev/engine_room/flywheel/api/vertex/VertexList.java#L1-L77)
- [MutableVertexList.java:1-32](file://common/src/api/java/dev/engine_room/flywheel/api/vertex/MutableVertexList.java#L1-L32)
- [RetexturedMesh.java:1-37](file://common/src/lib/java/dev/engine_room/flywheel/lib/model/RetexturedMesh.java#L1-L37)

### IndexSequence 索引序列与批量绘制
- 职责：以零拷贝方式向指定内存指针填充索引数据，避免中间对象分配。
- 关键点：
  - fill(long ptr, int count) 必须在 [ptr, ptr + count*4] 范围内写入。
  - 常用于三角形条带、四边形等规则拓扑的快速生成。
- 典型实现：
  - QuadIndexSequence：为每 4 个顶点生成两个三角形的索引。
  - LineModelBuilder.LineMesh：为线段生成三角形索引。

```mermaid
flowchart TD
Start(["开始"]) --> CheckCount["检查 count 是否为 0"]
CheckCount --> |是| End(["结束"])
CheckCount --> |否| LoopInit["初始化 baseVertex=0, ptr=ptrStart"]
LoopInit --> LoopCheck{"baseVertex < numVertices?"}
LoopCheck --> |否| End
LoopCheck --> |是| WriteTriA["写入三角形 a 的三个索引"]
WriteTriA --> WriteTriB["写入三角形 b 的三个索引"]
WriteTriB --> Advance["baseVertex += stride; ptr += stride*3*4"]
Advance --> LoopCheck
```

图表来源
- [IndexSequence.java:1-14](file://common/src/api/java/dev/engine_room/flywheel/api/model/IndexSequence.java#L1-L14)
- [QuadIndexSequence.java:1-31](file://common/src/lib/java/dev/engine_room/flywheel/lib/model/QuadIndexSequence.java#L1-L31)
- [LineModelBuilder.java:131-181](file://common/src/lib/java/dev/engine_room/flywheel/lib/model/LineModelBuilder.java#L131-L181)

章节来源
- [IndexSequence.java:1-14](file://common/src/api/java/dev/engine_room/flywheel/api/model/IndexSequence.java#L1-L14)
- [QuadIndexSequence.java:1-31](file://common/src/lib/java/dev/engine_room/flywheel/lib/model/QuadIndexSequence.java#L1-L31)
- [LineModelBuilder.java:131-181](file://common/src/lib/java/dev/engine_room/flywheel/lib/model/LineModelBuilder.java#L131-L181)

### 材质 Material 与渲染状态
- 职责：描述材质的着色器、纹理、雾效、裁剪、深度测试、透明度、写掩码、覆盖层、光照模式、AO 等。
- 关键点：
  - shaders()/fog()/cutout()/light() 提供着色器资源。
  - texture() 指定纹理资源。
  - blur()/mipmap()/backfaceCulling()/polygonOffset()/depthTest()/transparency()/writeMask()/useOverlay()/useLight()/cardinalLightingMode()/ambientOcclusion() 控制渲染行为。
  - equals(Material) 用于材质等价性判断，影响缓存与复用。

章节来源
- [Material.java:1-103](file://common/src/api/java/dev/engine_room/flywheel/api/material/Material.java#L1-L103)

### 实例化与渲染管线 InstancerProvider / InstanceType
- 职责：根据 InstanceType 与 Model 获取 Instancer，控制渲染顺序（bias）、实例布局与着色器绑定。
- 关键点：
  - instancer(type, model, bias) 在同一帧内相同参数返回同一实例，跨帧需重新获取。
  - bias 控制不同 Instancer 之间的绘制顺序（升序）。
  - InstanceType 提供 layout()、writer()、vertexShader()、cullShader() 等元数据。

章节来源
- [InstancerProvider.java:1-49](file://common/src/api/java/dev/engine_room/flywheel/api/instance/InstancerProvider.java#L1-L49)
- [InstanceType.java:1-63](file://common/src/api/java/dev/engine_room/flywheel/api/instance/InstanceType.java#L1-L63)

## 依赖关系分析
- Model 依赖 Material 与 Mesh；Mesh 依赖 VertexList/MutableVertexList 与 IndexSequence。
- InstancerProvider 依赖 Model 与 InstanceType，作为渲染管线的入口。
- Lib 层实现（如 SingleMeshModel、SimpleModel、EmptyModel、LineModelBuilder、RetexturedMesh、QuadIndexSequence）基于 API 接口构建具体功能。

```mermaid
graph LR
Material --> Model
Mesh --> Model
VertexList --> Mesh
MutableVertexList --> Mesh
IndexSequence --> Mesh
Model --> InstancerProvider
InstanceType --> InstancerProvider
SingleMeshModel --> Model
SimpleModel --> Model
EmptyModel --> Model
LineModelBuilder --> Mesh
RetexturedMesh --> Mesh
QuadIndexSequence --> IndexSequence
```

图表来源
- [Model.java:1-35](file://common/src/api/java/dev/engine_room/flywheel/api/model/Model.java#L1-L35)
- [Mesh.java:1-35](file://common/src/api/java/dev/engine_room/flywheel/api/model/Mesh.java#L1-L35)
- [IndexSequence.java:1-14](file://common/src/api/java/dev/engine_room/flywheel/api/model/IndexSequence.java#L1-L14)
- [VertexList.java:1-77](file://common/src/api/java/dev/engine_room/flywheel/api/vertex/VertexList.java#L1-L77)
- [MutableVertexList.java:1-32](file://common/src/api/java/dev/engine_room/flywheel/api/vertex/MutableVertexList.java#L1-L32)
- [Material.java:1-103](file://common/src/api/java/dev/engine_room/flywheel/api/material/Material.java#L1-L103)
- [InstancerProvider.java:1-49](file://common/src/api/java/dev/engine_room/flywheel/api/instance/InstancerProvider.java#L1-L49)
- [InstanceType.java:1-63](file://common/src/api/java/dev/engine_room/flywheel/api/instance/InstanceType.java#L1-L63)
- [SingleMeshModel.java:1-32](file://common/src/lib/java/dev/engine_room/flywheel/lib/model/SingleMeshModel.java#L1-L32)
- [SimpleModel.java:1-28](file://common/src/lib/java/dev/engine_room/flywheel/lib/model/SimpleModel.java#L1-L28)
- [EmptyModel.java:1-25](file://common/src/lib/java/dev/engine_room/flywheel/lib/model/EmptyModel.java#L1-L25)
- [LineModelBuilder.java:82-183](file://common/src/lib/java/dev/engine_room/flywheel/lib/model/LineModelBuilder.java#L82-L183)
- [RetexturedMesh.java:1-37](file://common/src/lib/java/dev/engine_room/flywheel/lib/model/RetexturedMesh.java#L1-L37)
- [QuadIndexSequence.java:1-31](file://common/src/lib/java/dev/engine_room/flywheel/lib/model/QuadIndexSequence.java#L1-L31)

章节来源
- [InstancerProvider.java:1-49](file://common/src/api/java/dev/engine_room/flywheel/api/instance/InstancerProvider.java#L1-L49)
- [Model.java:1-35](file://common/src/api/java/dev/engine_room/flywheel/api/model/Model.java#L1-L35)
- [Mesh.java:1-35](file://common/src/api/java/dev/engine_room/flywheel/api/model/Mesh.java#L1-L35)

## 性能考虑
- 批量绘制：通过 InstancerProvider 将同类型实例合并为单次 draw call，减少状态切换开销。
- 零拷贝索引：IndexSequence.fill 直接写入 GPU 所需内存，避免额外分配与拷贝。
- 顶点写入优化：使用 MutableVertexList 的批量写入方法与默认 write(src,dst) 模板方法，减少循环开销。
- 包围球剔除：利用 Model/Mesh 的 boundingSphere 进行视锥剔除与距离更新限制。
- 材质等价性：Material.equals 用于材质缓存与复用，降低重复编译与状态设置。
- 渲染顺序：通过 bias 控制不同 Instancer 的绘制顺序，确保叠加效果正确。

[本节为通用指导，不直接分析具体文件]

## 故障排查指南
- 索引越界：确保 IndexSequence.fill 仅在 [ptr, ptr + count*4] 范围内写入，避免崩溃。
- 顶点范围错误：Mesh.write 仅读取 index < vertexCount() 的顶点，超出范围的索引不会被读取或修改。
- 材质不一致：若 Material.equals 判定不相等，可能导致无法复用材质，检查着色器源、纹理与渲染状态。
- 渲染顺序异常：调整 InstancerProvider.instancer 的 bias 参数，确保叠加与遮挡关系正确。
- 空模型：EmptyModel 可用于占位，但不会输出任何绘制命令，确认 meshes() 非空。

章节来源
- [IndexSequence.java:1-14](file://common/src/api/java/dev/engine_room/flywheel/api/model/IndexSequence.java#L1-L14)
- [Mesh.java:1-35](file://common/src/api/java/dev/engine_room/flywheel/api/model/Mesh.java#L1-L35)
- [Material.java:1-103](file://common/src/api/java/dev/engine_room/flywheel/api/material/Material.java#L1-L103)
- [InstancerProvider.java:1-49](file://common/src/api/java/dev/engine_room/flywheel/api/instance/InstancerProvider.java#L1-L49)
- [EmptyModel.java:1-25](file://common/src/lib/java/dev/engine_room/flywheel/lib/model/EmptyModel.java#L1-L25)

## 结论
Flywheel 模型系统通过清晰的 API 分层与高效的实现策略，提供了灵活的 3D 模型定义、网格数据管理与批量绘制能力。借助 Model、Mesh、IndexSequence、Material 与 InstancerProvider，开发者可以构建高性能的可扩展渲染管线，并在保持渲染顺序与状态优化的同时，轻松实现自定义模型与材质。

[本节为总结，不直接分析具体文件]

## 附录：代码示例与最佳实践
- 创建自定义 Mesh：
  - 实现 Mesh 接口，提供 vertexCount()、write(MutableVertexList)、indexSequence()、indexCount()、boundingSphere()。
  - 参考路径：[LineModelBuilder.LineMesh:131-181](file://common/src/lib/java/dev/engine_room/flywheel/lib/model/LineModelBuilder.java#L131-L181)
- 生成索引序列：
  - 实现 IndexSequence.fill，按规则写入三角形索引。
  - 参考路径：[QuadIndexSequence:1-31](file://common/src/lib/java/dev/engine_room/flywheel/lib/model/QuadIndexSequence.java#L1-L31)
- 组合模型：
  - 使用 SimpleModel 聚合多个 ConfiguredMesh，或 SingleMeshModel 包装单个 Mesh。
  - 参考路径：[SimpleModel:1-28](file://common/src/lib/java/dev/engine_room/flywheel/lib/model/SimpleModel.java#L1-L28)、[SingleMeshModel:1-32](file://common/src/lib/java/dev/engine_room/flywheel/lib/model/SingleMeshModel.java#L1-L32)
- 纹理替换：
  - 使用 RetexturedMesh 包裹现有 Mesh，动态替换纹理。
  - 参考路径：[RetexturedMesh:1-37](file://common/src/lib/java/dev/engine_room/flywheel/lib/model/RetexturedMesh.java#L1-L37)
- 获取实例化器并渲染：
  - 通过 InstancerProvider.instancer(type, model, bias) 获取 Instancer，按 Model.meshes() 顺序写入顶点与索引，提交绘制。
  - 参考路径：[InstancerProvider:1-49](file://common/src/api/java/dev/engine_room/flywheel/api/instance/InstancerProvider.java#L1-L49)

章节来源
- [LineModelBuilder.java:82-183](file://common/src/lib/java/dev/engine_room/flywheel/lib/model/LineModelBuilder.java#L82-L183)
- [QuadIndexSequence.java:1-31](file://common/src/lib/java/dev/engine_room/flywheel/lib/model/QuadIndexSequence.java#L1-L31)
- [SimpleModel.java:1-28](file://common/src/lib/java/dev/engine_room/flywheel/lib/model/SimpleModel.java#L1-L28)
- [SingleMeshModel.java:1-32](file://common/src/lib/java/dev/engine_room/flywheel/lib/model/SingleMeshModel.java#L1-L32)
- [RetexturedMesh.java:1-37](file://common/src/lib/java/dev/engine_room/flywheel/lib/model/RetexturedMesh.java#L1-L37)
- [InstancerProvider.java:1-49](file://common/src/api/java/dev/engine_room/flywheel/api/instance/InstancerProvider.java#L1-L49)