# 顶点数据 API

<cite>
**本文引用的文件**   
- [VertexList.java](file://common/src/api/java/dev/engine_room/flywheel/api/vertex/VertexList.java)
- [MutableVertexList.java](file://common/src/api/java/dev/engine_room/flywheel/api/vertex/MutableVertexList.java)
- [DefaultVertexList.java](file://common/src/lib/java/dev/engine_room/flywheel/lib/vertex/DefaultVertexList.java)
- [AbstractVertexView.java](file://common/src/lib/java/dev/engine_room/flywheel/lib/vertex/AbstractVertexView.java)
- [FullVertexView.java](file://common/src/lib/java/dev/engine_room/flywheel/lib/vertex/FullVertexView.java)
- [VertexView.java](file://common/src/lib/java/dev/engine_room/flywheel/lib/vertex/VertexView.java)
</cite>

## 目录
1. [简介](#简介)
2. [项目结构](#项目结构)
3. [核心组件](#核心组件)
4. [架构总览](#架构总览)
5. [详细组件分析](#详细组件分析)
6. [依赖关系分析](#依赖关系分析)
7. [性能与内存管理](#性能与内存管理)
8. [故障排查指南](#故障排查指南)
9. [结论](#结论)
10. [附录：使用示例与最佳实践](#附录使用示例与最佳实践)

## 简介
本参考文档聚焦 Flywheel 的顶点数据 API，围绕 VertexList 与 MutableVertexList 接口展开，系统说明顶点数据的只读访问、遍历方法，以及可变列表的添加、修改与删除操作。同时给出内存管理与性能优化策略，并提供完整的代码示例路径，帮助读者快速掌握顶点数据的创建、修改与提交流程。

## 项目结构
与顶点数据 API 相关的核心代码分布在两个层次：
- API 层（公共接口）：定义只读的 VertexList 与可变的 MutableVertexList，提供统一的顶点属性读写语义。
- 实现层（库内部）：通过 DefaultVertexList、AbstractVertexView、VertexView、FullVertexView 等类，提供面向原生内存的高效视图与批量拷贝优化。

```mermaid
graph TB
subgraph "API 层"
VL["VertexList<br/>只读顶点视图"]
MVL["MutableVertexList<br/>可变顶点视图"]
end
subgraph "实现层"
DVL["DefaultVertexList<br/>默认空实现"]
AV["AbstractVertexView<br/>抽象基类"]
VV["VertexView<br/>扩展为可变并绑定原生指针"]
FVV["FullVertexView<br/>完整布局视图"]
end
VL --> MVL
MVL --> DVL
MVL --> VV
VV --> AV
VV --> FVV
```

图表来源
- [VertexList.java:1-77](file://common/src/api/java/dev/engine_room/flywheel/api/vertex/VertexList.java#L1-L77)
- [MutableVertexList.java:1-32](file://common/src/api/java/dev/engine_room/flywheel/api/vertex/MutableVertexList.java#L1-L32)
- [DefaultVertexList.java:1-133](file://common/src/lib/java/dev/engine_room/flywheel/lib/vertex/DefaultVertexList.java#L1-L133)
- [AbstractVertexView.java:1-42](file://common/src/lib/java/dev/engine_room/flywheel/lib/vertex/AbstractVertexView.java#L1-L42)
- [VertexView.java:1-75](file://common/src/lib/java/dev/engine_room/flywheel/lib/vertex/VertexView.java#L1-L75)
- [FullVertexView.java:1-155](file://common/src/lib/java/dev/engine_room/flywheel/lib/vertex/FullVertexView.java#L1-L155)

章节来源
- [VertexList.java:1-77](file://common/src/api/java/dev/engine_room/flywheel/api/vertex/VertexList.java#L1-L77)
- [MutableVertexList.java:1-32](file://common/src/api/java/dev/engine_room/flywheel/api/vertex/MutableVertexList.java#L1-L32)

## 核心组件
- VertexList：只读顶点视图，提供按索引读取位置、颜色、纹理坐标、遮罩、光照、法线等属性的方法；内置批量写入默认实现，便于跨视图复制。
- MutableVertexList：在 VertexList 基础上增加对应字段的写入方法，支持对顶点数据进行修改。
- DefaultVertexList：为所有读写方法提供默认空实现或常量返回，适合不需要实际存储的场景或作为占位实现。
- AbstractVertexView：维护原生指针、顶点数量及原生内存所有者引用，用于生命周期管理。
- VertexView：将 MutableVertexList 与原生内存绑定，暴露 stride、ptr、load 等方法，并对同类型视图之间的写操作进行零拷贝优化。
- FullVertexView：基于固定步长（stride=36）的完整顶点布局视图，直接对原生内存进行读写，包含颜色与法线的压缩打包/解压逻辑。

章节来源
- [VertexList.java:1-77](file://common/src/api/java/dev/engine_room/flywheel/api/vertex/VertexList.java#L1-L77)
- [MutableVertexList.java:1-32](file://common/src/api/java/dev/engine_room/flywheel/api/vertex/MutableVertexList.java#L1-L32)
- [DefaultVertexList.java:1-133](file://common/src/lib/java/dev/engine_room/flywheel/lib/vertex/DefaultVertexList.java#L1-L133)
- [AbstractVertexView.java:1-42](file://common/src/lib/java/dev/engine_room/flywheel/lib/vertex/AbstractVertexView.java#L1-L42)
- [VertexView.java:1-75](file://common/src/lib/java/dev/engine_room/flywheel/lib/vertex/VertexView.java#L1-L75)
- [FullVertexView.java:1-155](file://common/src/lib/java/dev/engine_room/flywheel/lib/vertex/FullVertexView.java#L1-L155)

## 架构总览
下图展示了从 API 到实现的继承与组合关系，以及关键的数据流与优化点。

```mermaid
classDiagram
class VertexList {
+x(index) : float
+y(index) : float
+z(index) : float
+r(index) : float
+g(index) : float
+b(index) : float
+a(index) : float
+u(index) : float
+v(index) : float
+overlay(index) : int
+light(index) : int
+normalX(index) : float
+normalY(index) : float
+normalZ(index) : float
+write(dst, srcIndex, dstIndex) : void
+write(dst, srcStartIndex, dstStartIndex, vertexCount) : void
+writeAll(dst) : void
+vertexCount() : int
+isEmpty() : boolean
}
class MutableVertexList {
+x(index, value) : void
+y(index, value) : void
+z(index, value) : void
+r(index, value) : void
+g(index, value) : void
+b(index, value) : void
+a(index, value) : void
+u(index, value) : void
+v(index, value) : void
+overlay(index, value) : void
+light(index, value) : void
+normalX(index, value) : void
+normalY(index, value) : void
+normalZ(index, value) : void
}
class DefaultVertexList {
<<default implementations>>
}
class AbstractVertexView {
-ptr : long
-vertexCount : int
-nativeMemoryOwner : Object
+ptr() : long
+ptr(value) : void
+vertexCount() : int
+vertexCount(value) : void
+nativeMemoryOwner() : Object
+nativeMemoryOwner(owner) : void
}
class VertexView {
+stride() : long
+load(data) : void
+write(...) : void (optimized)
}
class FullVertexView {
+STRIDE : long = 36
+x(...), y(...), z(...)
+r(...), g(...), b(...), a(...)
+u(...), v(...)
+overlay(...), light(...)
+normalX(...), normalY(...), normalZ(...)
}
VertexList <|-- MutableVertexList
MutableVertexList <|-- DefaultVertexList
MutableVertexList <|-- VertexView
VertexView <|-- FullVertexView
AbstractVertexView <|-- FullVertexView
```

图表来源
- [VertexList.java:1-77](file://common/src/api/java/dev/engine_room/flywheel/api/vertex/VertexList.java#L1-L77)
- [MutableVertexList.java:1-32](file://common/src/api/java/dev/engine_room/flywheel/api/vertex/MutableVertexList.java#L1-L32)
- [DefaultVertexList.java:1-133](file://common/src/lib/java/dev/engine_room/flywheel/lib/vertex/DefaultVertexList.java#L1-L133)
- [AbstractVertexView.java:1-42](file://common/src/lib/java/dev/engine_room/flywheel/lib/vertex/AbstractVertexView.java#L1-L42)
- [VertexView.java:1-75](file://common/src/lib/java/dev/engine_room/flywheel/lib/vertex/VertexView.java#L1-L75)
- [FullVertexView.java:1-155](file://common/src/lib/java/dev/engine_room/flywheel/lib/vertex/FullVertexView.java#L1-L155)

## 详细组件分析

### VertexList：只读顶点视图与遍历
- 功能要点
  - 提供按索引读取位置(x,y,z)、颜色(r,g,b,a)、纹理(u,v)、遮罩(overlay)、光照(light)、法线(normalX/Y/Z)的方法。
  - 提供 write 系列方法，支持单顶点与批量复制，默认实现会逐个字段调用目标 MutableVertexList 的写入方法。
  - vertexCount() 与 isEmpty() 用于遍历控制。
- 遍历建议
  - 使用 for(i=0..vertexCount()-1) 顺序访问，避免越界。
  - 批量复制优先使用 write(dst, startSrc, startDst, count) 或 writeAll(dst)。

章节来源
- [VertexList.java:1-77](file://common/src/api/java/dev/engine_room/flywheel/api/vertex/VertexList.java#L1-L77)

### MutableVertexList：可变顶点列表操作
- 功能要点
  - 提供与 VertexList 对应的 setter 方法，支持对任意索引的顶点属性进行修改。
  - 结合 VertexList.write 系列方法，可实现“读取-转换-写入”的流水线。
- 典型操作
  - 添加：先确保底层缓冲有足够容量，再按索引写入新顶点。
  - 修改：直接调用对应 setter 更新字段。
  - 删除：通常通过缩小有效顶点数或标记无效区间实现，具体取决于后端实现。

章节来源
- [MutableVertexList.java:1-32](file://common/src/api/java/dev/engine_room/flywheel/api/vertex/MutableVertexList.java#L1-L32)

### DefaultVertexList：默认空实现
- 作用
  - 为所有 getter/setter 提供默认行为（如返回常量或空操作），适用于不需要真实存储的场景或作为占位实现。
- 适用场景
  - 模板化代码中需要满足接口约束但不关心实际数据时。

章节来源
- [DefaultVertexList.java:1-133](file://common/src/lib/java/dev/engine_room/flywheel/lib/vertex/DefaultVertexList.java#L1-L133)

### AbstractVertexView：抽象基类与内存所有者
- 职责
  - 维护原生指针 ptr、顶点数量 vertexCount、以及 nativeMemoryOwner 引用，用于保证被引用的原生内存不被提前释放。
- 关键点
  - 通过 nativeMemoryOwner(owner) 持有强引用，防止 GC 回收导致悬垂指针。

章节来源
- [AbstractVertexView.java:1-42](file://common/src/lib/java/dev/engine_room/flywheel/lib/vertex/AbstractVertexView.java#L1-L42)

### VertexView：绑定原生内存与批量优化
- 能力
  - 暴露 stride、ptr、load(MemoryBlock) 等方法，将视图与连续原生内存绑定。
  - 重写 write 系列方法：当源与目标为相同类型时，采用 MemoryUtil.memCopy 进行零拷贝批量传输，显著提升性能。
- 注意事项
  - load 时会校验字节数是否为 stride 的整数倍，否则抛出异常。

章节来源
- [VertexView.java:1-75](file://common/src/lib/java/dev/engine_room/flywheel/lib/vertex/VertexView.java#L1-L75)

### FullVertexView：完整布局视图与内存布局
- 布局
  - 固定 stride=36，按顺序存放位置(3×float)、颜色(4×byte 归一化)、纹理(2×float)、遮罩(int)、光照(int)、法线(3×byte 归一化)。
- 数据打包
  - 颜色与法线使用压缩格式（U8/I8 归一化），读写时需进行 pack/unpack。
- 性能
  - 直接通过 MemoryUtil 进行原生内存读写，避免对象分配与装箱开销。

章节来源
- [FullVertexView.java:1-155](file://common/src/lib/java/dev/engine_room/flywheel/lib/vertex/FullVertexView.java#L1-L155)

#### 序列图：同类型视图批量写入优化
```mermaid
sequenceDiagram
participant Src as "源视图(VertexView)"
participant Dst as "目标视图(VertexView)"
participant Mem as "内存工具(MemoryUtil)"
Src->>Src : "write(dst, startSrc, startDst, count)"
Src->>Src : "判断 src.getClass() == dst.getClass()"
alt 同类型视图
Src->>Dst : "获取目标指针 dst.ptr()"
Src->>Mem : "memCopy(srcPtr+startSrc*stride, dstPtr+startDst*stride, count*stride)"
Mem-->>Src : "完成拷贝"
else 不同类型视图
Src->>Dst : "逐字段调用 write(...)"
end
```

图表来源
- [VertexView.java:42-73](file://common/src/lib/java/dev/engine_room/flywheel/lib/vertex/VertexView.java#L42-L73)

#### 流程图：加载与校验
```mermaid
flowchart TD
Start(["开始"]) --> Load["调用 load(MemoryBlock data)"]
Load --> CheckSize["计算 bytes = data.size()"]
CheckSize --> Validate{"bytes % stride == 0 ?"}
Validate --> |否| Error["抛出非法参数异常"]
Validate --> |是| SetPtr["设置 ptr = data.ptr()"]
SetPtr --> SetCount["设置 vertexCount = bytes / stride"]
SetCount --> Owner["设置 nativeMemoryOwner = data"]
Owner --> End(["结束"])
```

图表来源
- [VertexView.java:29-40](file://common/src/lib/java/dev/engine_room/flywheel/lib/vertex/VertexView.java#L29-L40)

## 依赖关系分析
- API 层仅定义接口，不依赖具体实现，利于替换与测试。
- 实现层通过 AbstractVertexView 与 VertexView 建立统一的原生内存视图模型。
- FullVertexView 依赖 LWJGL 的 MemoryUtil 进行高效内存访问，并通过 DataPacker 处理压缩格式。

```mermaid
graph LR
VL["VertexList"] --> MVL["MutableVertexList"]
MVL --> DVL["DefaultVertexList"]
MVL --> VV["VertexView"]
VV --> AV["AbstractVertexView"]
VV --> FVV["FullVertexView"]
FVV --> MU["MemoryUtil(LWJGL)"]
FVV --> DP["DataPacker"]
```

图表来源
- [VertexList.java:1-77](file://common/src/api/java/dev/engine_room/flywheel/api/vertex/VertexList.java#L1-L77)
- [MutableVertexList.java:1-32](file://common/src/api/java/dev/engine_room/flywheel/api/vertex/MutableVertexList.java#L1-L32)
- [DefaultVertexList.java:1-133](file://common/src/lib/java/dev/engine_room/flywheel/lib/vertex/DefaultVertexList.java#L1-L133)
- [AbstractVertexView.java:1-42](file://common/src/lib/java/dev/engine_room/flywheel/lib/vertex/AbstractVertexView.java#L1-L42)
- [VertexView.java:1-75](file://common/src/lib/java/dev/engine_room/flywheel/lib/vertex/VertexView.java#L1-L75)
- [FullVertexView.java:1-155](file://common/src/lib/java/dev/engine_room/flywheel/lib/vertex/FullVertexView.java#L1-L155)

## 性能与内存管理
- 批量写入优化
  - 当源与目标为相同 VertexView 实现时，使用 memCopy 进行整块内存拷贝，避免逐字段赋值带来的开销。
- 内存布局与对齐
  - FullVertexView 使用固定 stride=36，确保 GPU 友好布局；颜色与法线采用压缩格式减少带宽占用。
- 生命周期管理
  - 通过 nativeMemoryOwner(owner) 持有原生内存的所有者引用，防止 GC 提前释放内存导致悬垂指针。
- 加载校验
  - load 时检查字节数为 stride 的整数倍，避免半顶点导致的越界访问。
- 遍历与访问模式
  - 顺序遍历与批量操作更友好；避免频繁的小规模随机写入，必要时合并为批量更新。

章节来源
- [VertexView.java:29-73](file://common/src/lib/java/dev/engine_room/flywheel/lib/vertex/VertexView.java#L29-L73)
- [FullVertexView.java:1-155](file://common/src/lib/java/dev/engine_room/flywheel/lib/vertex/FullVertexView.java#L1-L155)
- [AbstractVertexView.java:1-42](file://common/src/lib/java/dev/engine_room/flywheel/lib/vertex/AbstractVertexView.java#L1-L42)

## 故障排查指南
- 常见错误
  - 非法参数异常：load 时字节数不是 stride 的整数倍。
  - 越界访问：遍历或写入超出 vertexCount。
  - 悬垂指针：未正确设置 nativeMemoryOwner，导致内存被 GC 回收。
- 排查步骤
  - 确认 stride 与实际布局一致。
  - 检查 load 的 MemoryBlock 大小与 stride 匹配。
  - 确保在视图生命周期内保持 nativeMemoryOwner 引用。
  - 打印或断点检查 ptr、vertexCount、stride 的值。

章节来源
- [VertexView.java:29-40](file://common/src/lib/java/dev/engine_room/flywheel/lib/vertex/VertexView.java#L29-L40)
- [AbstractVertexView.java:31-40](file://common/src/lib/java/dev/engine_room/flywheel/lib/vertex/AbstractVertexView.java#L31-L40)

## 结论
Flywheel 的顶点数据 API 以清晰的接口分层与高效的实现为核心：VertexList 提供只读访问与通用写入模板，MutableVertexList 扩展可变操作，VertexView 与 FullVertexView 则通过原生内存与批量拷贝实现高性能渲染数据管理。遵循本文的内存管理与性能建议，可在保证安全性的前提下获得最优的吞吐表现。

## 附录：使用示例与最佳实践
以下示例展示如何创建、修改并提交顶点数据。请根据实际后端选择合适的视图与缓冲区管理方式。

- 创建只读视图并遍历
  - 使用 VertexList 的 x/y/z/r/g/b/a/u/v/overlay/light/normalX/normalY/normalZ 方法进行读取。
  - 使用 vertexCount() 控制循环边界。
  - 参考路径：[VertexList.java:1-77](file://common/src/api/java/dev/engine_room/flywheel/api/vertex/VertexList.java#L1-L77)

- 创建可变视图并写入
  - 选择 FullVertexView 或自定义 VertexView，设置 ptr 与 vertexCount。
  - 通过 setter 方法写入各字段，注意颜色与法线的归一化范围。
  - 参考路径：[MutableVertexList.java:1-32](file://common/src/api/java/dev/engine_room/flywheel/api/vertex/MutableVertexList.java#L1-L32)、[FullVertexView.java:1-155](file://common/src/lib/java/dev/engine_room/flywheel/lib/vertex/FullVertexView.java#L1-L155)

- 批量复制与提交
  - 若源与目标为相同类型，优先使用 write(dst, startSrc, startDst, count) 触发 memCopy 优化。
  - 使用 writeAll(dst) 进行全量拷贝。
  - 参考路径：[VertexView.java:42-73](file://common/src/lib/java/dev/engine_room/flywheel/lib/vertex/VertexView.java#L42-L73)

- 内存加载与生命周期
  - 使用 load(MemoryBlock) 绑定原生内存，并确保 nativeMemoryOwner 指向有效的所有者对象。
  - 参考路径：[VertexView.java:29-40](file://common/src/lib/java/dev/engine_room/flywheel/lib/vertex/VertexView.java#L29-L40)、[AbstractVertexView.java:31-40](file://common/src/lib/java/dev/engine_room/flywheel/lib/vertex/AbstractVertexView.java#L31-L40)

- 最佳实践清单
  - 始终验证 stride 与布局一致性。
  - 批量操作优先于逐元素写入。
  - 保持 nativeMemoryOwner 引用直至视图不再使用。
  - 避免在高频路径中进行装箱与对象分配。