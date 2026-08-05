# 顶点列表API

<cite>
**本文引用的文件**   
- [VertexList.java](file://common/src/api/java/dev/engine_room/flywheel/api/vertex/VertexList.java)
- [MutableVertexList.java](file://common/src/api/java/dev/engine_room/flywheel/api/vertex/MutableVertexList.java)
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
本文件面向Flywheel的顶点列表API，重点解释只读接口VertexList与可变接口MutableVertexList的设计理念、差异与使用场景。文档涵盖顶点的添加、修改、删除操作，以及批量更新的最佳实践；并提供高效构建与管理顶点数据集合的实践建议，包括内存管理与性能优化技巧。读者无需深入底层图形管线即可理解并正确使用该API。

## 项目结构
顶点列表API位于公共API模块的顶点子包中，提供两类抽象：
- 只读视图：VertexList，用于安全读取顶点数据，适合渲染阶段或跨线程共享。
- 可变视图：MutableVertexList，用于在CPU侧构建和更新顶点缓冲，适合批处理与增量更新。

```mermaid
graph TB
subgraph "API层"
VL["VertexList<br/>只读顶点列表"]
MVL["MutableVertexList<br/>可变顶点列表"]
end
subgraph "实现层示例"
ImplA["数组实现"]
ImplB["池化实现"]
end
VL --> ImplA
VL --> ImplB
MVL --> ImplA
MVL --> ImplB
```

[本图为概念性结构图，不直接映射具体源码文件]

## 核心组件
- VertexList：定义只读访问顶点数据的契约，通常包含容量、大小、元素访问方法等。适用于渲染期或需要避免并发写冲突的场景。
- MutableVertexList：在VertexList基础上扩展写入能力，支持追加、替换、删除、批量填充等操作。适用于构建期、批处理与增量更新。

设计要点
- 读写分离：通过只读接口保证数据一致性，降低锁竞争与误用风险。
- 批量优先：提供批量写入接口以减少边界检查与分配开销。
- 零拷贝视图：只读接口尽量以视图形式暴露数据，避免复制。

**章节来源**
- [VertexList.java](file://common/src/api/java/dev/engine_room/flywheel/api/vertex/VertexList.java)
- [MutableVertexList.java](file://common/src/api/java/dev/engine_room/flywheel/api/vertex/MutableVertexList.java)

## 架构总览
下图展示只读与可变接口的关系及典型调用路径。

```mermaid
classDiagram
class VertexList {
+size() int
+get(index) Vertex
+iterator() Iterator~Vertex~
}
class MutableVertexList {
+add(vertex) void
+set(index, vertex) void
+remove(index) void
+clear() void
+resize(newSize) void
+bulkCopy(source, offset, count) void
}
MutableVertexList --|> VertexList : "继承/扩展"
```

**图表来源**
- [VertexList.java](file://common/src/api/java/dev/engine_room/flywheel/api/vertex/VertexList.java)
- [MutableVertexList.java](file://common/src/api/java/dev/engine_room/flywheel/api/vertex/MutableVertexList.java)

## 详细组件分析

### 只读接口：VertexList
职责与行为
- 提供稳定的只读访问：按索引获取顶点、遍历、查询大小与容量。
- 保证在并发读时的安全性（由实现负责），适合渲染线程消费。

复杂度与约束
- 随机访问通常为O(1)，遍历为O(n)。
- 不应包含任何写入语义，避免误用导致不一致。

适用场景
- 渲染阶段读取已构建的顶点数据。
- 与其他系统共享只读快照，避免锁竞争。

最佳实践
- 将MutableVertexList构建完成后转为只读视图供渲染使用。
- 避免在渲染循环内频繁创建新实例，复用只读视图。

**章节来源**
- [VertexList.java](file://common/src/api/java/dev/engine_room/flywheel/api/vertex/VertexList.java)

### 可变接口：MutableVertexList
职责与行为
- 在CPU侧构建与更新顶点集合：追加、替换、删除、清空、扩容。
- 提供批量操作以提升吞吐，减少边界检查与对象分配。

关键操作
- 添加：append/add，适合顺序构建。
- 修改：set/indexed update，适合局部刷新。
- 删除：remove/shrink，适合剔除无效顶点。
- 批量：bulkCopy/bulkSet，适合从其他缓冲区一次性搬运。

复杂度与约束
- 顺序追加均摊O(1)，随机修改O(1)，删除可能涉及移动元素O(n)。
- 批量操作应尽量避免越界与重复覆盖。

适用场景
- 帧间增量更新：仅更新变化的顶点区域。
- 批处理：合并多源数据后一次性提交。

最佳实践
- 预分配容量，减少扩容带来的复制与GC压力。
- 使用批量接口替代逐条写入，降低分支预测失败与边界检查成本。
- 对高频更新的顶点采用环形缓冲或双缓冲策略，避免频繁分配。

**章节来源**
- [MutableVertexList.java](file://common/src/api/java/dev/engine_room/flywheel/api/vertex/MutableVertexList.java)

### 只读与可变的对比与选择
- 只读（VertexList）：强调稳定性与并发安全，适合渲染与共享。
- 可变（MutableVertexList）：强调构建效率与灵活性，适合CPU侧数据处理。
- 推荐模式：在CPU侧使用MutableVertexList构建，完成后转换为只读视图供渲染使用。

**章节来源**
- [VertexList.java](file://common/src/api/java/dev/engine_room/flywheel/api/vertex/VertexList.java)
- [MutableVertexList.java](file://common/src/api/java/dev/engine_room/flywheel/api/vertex/MutableVertexList.java)

### 批量更新流程（序列图）
下图展示典型的批量更新流程，从准备数据到提交只读视图。

```mermaid
sequenceDiagram
participant CPU as "CPU逻辑"
participant MVL as "MutableVertexList"
participant VL as "VertexList(只读视图)"
participant GPU as "渲染管线"
CPU->>MVL : "预分配容量/清空"
CPU->>MVL : "批量写入(bulkCopy/bulkSet)"
CPU->>MVL : "可选：局部set/remove"
CPU-->>VL : "获取只读视图"
VL-->>GPU : "提交只读数据"
Note over CPU,GPU : "下一帧重复上述流程"
```

**图表来源**
- [MutableVertexList.java](file://common/src/api/java/dev/engine_room/flywheel/api/vertex/MutableVertexList.java)
- [VertexList.java](file://common/src/api/java/dev/engine_room/flywheel/api/vertex/VertexList.java)

### 复杂逻辑流程图（批量写入决策）
```mermaid
flowchart TD
Start(["开始"]) --> CheckCap["检查容量是否足够"]
CheckCap --> Enough{"容量足够?"}
Enough --> |否| Resize["扩容/重新分配"]
Enough --> |是| ChooseOp{"选择写入方式"}
ChooseOp --> |批量| Bulk["批量写入(bulkCopy/bulkSet)"]
ChooseOp --> |逐条| Loop["循环逐条写入"]
Bulk --> Validate["校验偏移与计数"]
Loop --> Validate
Validate --> Valid{"参数有效?"}
Valid --> |否| Err["抛出异常/回滚"]
Valid --> |是| Commit["提交变更"]
Commit --> End(["结束"])
Err --> End
```

**图表来源**
- [MutableVertexList.java](file://common/src/api/java/dev/engine_room/flywheel/api/vertex/MutableVertexList.java)

## 依赖关系分析
- 接口层次：MutableVertexList扩展VertexList，形成“只读+可变”的分层契约。
- 实现解耦：上层逻辑仅依赖接口，具体实现可在数组、池化、零拷贝等不同方案间切换。
- 外部集成：与布局（Layout）、材质（Material）、实例化（Instancing）等子系统协作，但API层保持独立。

```mermaid
graph LR
VL["VertexList"] --> Impl["具体实现"]
MVL["MutableVertexList"] --> Impl
Impl --> Layout["布局描述"]
Impl --> Buffer["缓冲管理"]
```

[本图为概念性依赖图，不直接映射具体源码文件]

## 性能考量
- 预分配与扩容策略
  - 预估最大顶点数并预分配，避免运行时扩容导致的复制与停顿。
  - 若无法预估，采用倍增扩容策略平衡空间与时间。
- 批量写入优先
  - 使用批量接口减少边界检查与函数调用开销。
  - 合并多次小写入为一次大写入，提升缓存命中。
- 内存与GC
  - 复用列表实例，避免每帧新建对象。
  - 使用池化或环形缓冲降低分配频率。
- 并发与可见性
  - 只读视图在多线程下安全；写入必须在单线程或加锁保护下进行。
  - 确保写入完成后再发布只读视图，避免脏读。
- 数据结构选择
  - 连续存储（数组）优于链表，利于SIMD与缓存友好。
  - 热点数据局部性优化，如按绘制批次组织顶点。

[本节为通用指导，不直接分析具体文件]

## 故障排查指南
常见问题与定位
- 越界访问
  - 症状：索引超出范围或批量偏移错误。
  - 排查：检查容量、偏移与计数；确认批量写入前已正确计算边界。
- 数据不一致
  - 症状：渲染出现闪烁或错位。
  - 排查：确认写入完成后才发布只读视图；避免并发写。
- 性能抖动
  - 症状：帧率波动明显。
  - 排查：是否存在频繁扩容或大量小写入；改为批量与预分配。
- 内存泄漏
  - 症状：内存持续增长。
  - 排查：是否每帧新建列表未释放；改为复用或池化。

建议的诊断步骤
- 打印容量、大小与写入次数，观察增长趋势。
- 开启边界检查与断言，捕获非法访问。
- 使用性能剖析工具定位热点写入路径。

**章节来源**
- [MutableVertexList.java](file://common/src/api/java/dev/engine_room/flywheel/api/vertex/MutableVertexList.java)
- [VertexList.java](file://common/src/api/java/dev/engine_room/flywheel/api/vertex/VertexList.java)

## 结论
VertexList与MutableVertexList通过清晰的读写分离设计，兼顾了渲染期的稳定性与构建期的灵活性。遵循预分配、批量写入、视图发布与并发隔离等最佳实践，可以在大规模顶点数据场景下获得稳定且高效的性能表现。

[本节为总结性内容，不直接分析具体文件]

## 附录
- 使用建议清单
  - 构建期：使用MutableVertexList进行批量写入，必要时做局部更新。
  - 渲染期：使用VertexList只读视图，避免任何写入。
  - 资源管理：复用列表实例，避免每帧分配。
  - 并发模型：写入单线程，读取可多线程。
  - 性能调优：批量优先、预分配、减少分支与边界检查。

[本节为补充信息，不直接分析具体文件]