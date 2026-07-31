# BaseInstancer 基类

<cite>
**本文引用的文件**   
- [BaseInstancer.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/BaseInstancer.java)
- [AbstractInstancer.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/AbstractInstancer.java)
- [Instancer.java](file://common/src/api/java/dev/engine_room/flywheel/api/instance/Instancer.java)
- [InstanceHandleImpl.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/InstanceHandleImpl.java)
- [InstancedInstancer.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/instancing/InstancedInstancer.java)
- [IndirectInstancer.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/indirect/IndirectInstancer.java)
- [AtomicBitSet.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/util/AtomicBitSet.java)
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
10. [附录：扩展与最佳实践](#附录扩展与最佳实践)

## 简介
本文件围绕 Flywheel 渲染引擎中的实例化系统，聚焦 BaseInstancer 抽象基类的设计模式与通用实现。内容涵盖：
- 实例生命周期管理（创建、隐藏、删除、窃取）
- 内存分配策略与缓冲更新机制
- 垃圾回收优化与并发安全
- AbstractInstancer 的抽象方法与具体实现差异
- 继承 BaseInstancer 的最佳实践与扩展示例路径

## 项目结构
Flywheel 的实例化体系由 API 层接口与后端实现组成：
- API 层定义 Instancer 接口，描述如何创建、批量创建和跨实例器“窃取”实例
- 后端提供两种主要实现：
  - InstancedInstancer：基于 VBO 的直接实例化绘制
  - IndirectInstancer：基于间接绘制的分页存储与合并优化
- BaseInstancer 为基于数组管理的通用基类，封装了实例集合、变更标记、可见性状态等公共逻辑
- InstanceHandleImpl 通过 State 模式驱动实例的状态机（可见、隐藏、已删除）

```mermaid
graph TB
subgraph "API"
I["Instancer<I>"]
end
subgraph "后端抽象"
AI["AbstractInstancer<I>"]
BI["BaseInstancer<I>"]
end
subgraph "后端实现"
II["InstancedInstancer<I>"]
III["IndirectInstancer<I>"]
end
H["InstanceHandleImpl<I>"]
AB["AtomicBitSet"]
I --> AI
AI --> BI
BI --> II
AI --> III
H --> BI
H --> III
BI --> AB
```

图表来源
- [Instancer.java:1-58](file://common/src/api/java/dev/engine_room/flywheel/api/instance/Instancer.java#L1-L58)
- [AbstractInstancer.java:1-40](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/AbstractInstancer.java#L1-L40)
- [BaseInstancer.java:1-176](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/BaseInstancer.java#L1-L176)
- [InstancedInstancer.java:1-190](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/instancing/InstancedInstancer.java#L1-L190)
- [IndirectInstancer.java:1-564](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/indirect/IndirectInstancer.java#L1-L564)
- [InstanceHandleImpl.java:1-96](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/InstanceHandleImpl.java#L1-L96)
- [AtomicBitSet.java:1-647](file://common/src/backend/java/dev/engine_room/flywheel/backend/util/AtomicBitSet.java#L1-L647)

章节来源
- [Instancer.java:1-58](file://common/src/api/java/dev/engine_room/flywheel/api/instance/Instancer.java#L1-L58)
- [AbstractInstancer.java:1-40](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/AbstractInstancer.java#L1-L40)
- [BaseInstancer.java:1-176](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/BaseInstancer.java#L1-L176)

## 核心组件
- Instancer<I>：对外暴露 createInstance、createInstances、stealInstance 等方法，是用户与实例系统的交互入口
- AbstractInstancer<I>：抽象基类，持有类型信息、环境与重建策略，声明 revealInstance、instanceCount、parallelUpdate、delete、clear 等抽象方法
- BaseInstancer<I>：基于 ArrayList 的通用实现，维护实例数组与句柄数组，使用 AtomicBitSet 记录变更与删除位图，提供线程安全的生命周期操作
- InstanceHandleImpl<I>：实例句柄，内部以 State 模式表示当前状态（BaseInstancer、Hidden、Deleted），驱动 setChanged/setDeleted/setVisible 等行为
- InstancedInstancer<I>：基于 VBO 的实例化绘制，增量写入变更区间，支持动态扩容
- IndirectInstancer<I>：基于页式存储的间接绘制，支持页面合并、有效性映射与批量上传

章节来源
- [Instancer.java:1-58](file://common/src/api/java/dev/engine_room/flywheel/api/instance/Instancer.java#L1-L58)
- [AbstractInstancer.java:1-40](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/AbstractInstancer.java#L1-L40)
- [BaseInstancer.java:1-176](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/BaseInstancer.java#L1-L176)
- [InstanceHandleImpl.java:1-96](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/InstanceHandleImpl.java#L1-L96)
- [InstancedInstancer.java:1-190](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/instancing/InstancedInstancer.java#L1-L190)
- [IndirectInstancer.java:1-564](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/indirect/IndirectInstancer.java#L1-L564)

## 架构总览
下图展示实例从创建到渲染的关键调用链，以及 BaseInstancer 在其中的职责。

```mermaid
sequenceDiagram
participant App as "应用代码"
participant Inst as "Instancer<I>"
participant Impl as "BaseInstancer/I 实现"
participant Handle as "InstanceHandleImpl<I>"
participant GPU as "GPU/VBO/SSBO"
App->>Inst : createInstance()
Inst->>Impl : createInstance()
Impl->>Handle : new InstanceHandleImpl(this)
Impl->>Impl : addLocked(instance, handle)
Impl-->>App : I instance
App->>Handle : setChanged()/setDeleted()/setVisible(visible)
Handle->>Impl : state.setChanged/setDeleted/setVisible(...)
Impl->>Impl : changed.set(index)/deleted.set(index)
Impl-->>Handle : 返回新状态(如 Hidden/Deleted)
App->>Impl : parallelUpdate()
Impl->>Impl : 清理 deleted / 压缩数组
Impl->>GPU : updateBuffer()/uploadInstances()
```

图表来源
- [BaseInstancer.java:54-71](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/BaseInstancer.java#L54-L71)
- [InstanceHandleImpl.java:17-37](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/InstanceHandleImpl.java#L17-L37)
- [InstancedInstancer.java:47-67](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/instancing/InstancedInstancer.java#L47-L67)
- [IndirectInstancer.java:326-375](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/indirect/IndirectInstancer.java#L326-L375)

## 详细组件分析

### BaseInstancer 设计与实现
- 数据结构
  - instances/handles：ArrayList 保存实例与对应句柄，保证 O(1) 索引访问
  - changed/deleted：AtomicBitSet 记录变更与删除位图，支持高效区间遍历与批量操作
  - lock：用于保护可能并发修改的数组操作
- 生命周期
  - createInstance：创建句柄并加入数组，设置 index
  - revealInstance：将隐藏实例重新加入
  - stealInstance：从其他实例器或隐藏状态转移所有权
  - clear：清空所有实例与位图，重置句柄状态
- 状态机
  - setChanged：标记 changed 位图
  - setDeleted：标记 deleted 位图，并返回 Deleted 状态
  - setVisible：隐藏时转为 Hidden 状态，显示时触发 recreate 流程
- 并发与一致性
  - 对数组增删改加锁，避免 resize 竞态
  - 位图操作无锁且高效，适合高频标记

```mermaid
classDiagram
class BaseInstancer~I~ {
+Object lock
+ArrayList~I~ instances
+ArrayList~InstanceHandleImpl~ handles
+AtomicBitSet changed
+AtomicBitSet deleted
+createInstance() I
+revealInstance(handle, instance) State
+stealInstance(instance) void
+notifyDirty(index) void
+notifyRemoval(index) void
+clear() void
}
class InstanceHandleImpl~I~ {
+State~I~ state
+int index
+setChanged() void
+setDeleted() void
+setVisible(visible) void
+isVisible() boolean
}
class State~I~ {
<<interface>>
+setChanged(index) State
+setDeleted(index) State
+setVisible(handle, index, visible) State
}
class Hidden~I~ {
+recreate
+instance
}
class Deleted~I~ {
+instance()
}
BaseInstancer ..> InstanceHandleImpl : "持有"
InstanceHandleImpl --> State : "状态"
State <|-- Hidden
State <|-- Deleted
```

图表来源
- [BaseInstancer.java:10-176](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/BaseInstancer.java#L10-L176)
- [InstanceHandleImpl.java:8-96](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/InstanceHandleImpl.java#L8-L96)

章节来源
- [BaseInstancer.java:10-176](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/BaseInstancer.java#L10-L176)
- [InstanceHandleImpl.java:8-96](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/InstanceHandleImpl.java#L8-L96)

### InstancedInstancer：VBO 直接实例化
- 缓冲区策略
  - 按布局对齐计算 instanceStride，使用 GlBuffer(DYNAMIC_DRAW) 作为顶点数据源
  - 需要增长时扩容容量（线性+比例增长），否则仅上传变更区间
- 增量更新
  - writeChanged：遍历 changed 位图的连续区间，逐实例写入临时内存后 uploadSpan
  - writeAll：全量写入（扩容时使用）
- 删除处理
  - parallelUpdate：根据 deleted 位图压缩数组，移动存活实例，更新 handle.index，清除尾部
- 渲染绑定
  - bind：将 VBO 绑定到 TextureBuffer

```mermaid
flowchart TD
Start(["updateBuffer"]) --> CheckEmpty{"changed.isEmpty() || vbo==null?"}
CheckEmpty --> |是| End(["返回"])
CheckEmpty --> |否| CalcSize["计算 byteSize = stride * size"]
CalcSize --> NeedGrow{"needsToGrow(byteSize)?"}
NeedGrow --> |是| Grow["扩容并 writeAll -> upload"]
NeedGrow --> |否| WriteChanged["writeChanged -> uploadSpan"]
WriteChanged --> ClearBits["changed.clear()"]
Grow --> ClearBits
ClearBits --> End
```

图表来源
- [InstancedInstancer.java:47-98](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/instancing/InstancedInstancer.java#L47-L98)
- [InstancedInstancer.java:112-164](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/instancing/InstancedInstancer.java#L112-L164)

章节来源
- [InstancedInstancer.java:1-190](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/instancing/InstancedInstancer.java#L1-L190)

### IndirectInstancer：页式间接绘制
- 页式存储
  - 每个页包含固定大小实例数组与句柄数组，使用 AtomicInteger.valid 位图标识有效位置
  - 父级维护 pages、fullPages、mergeablePages、contentsChanged、validityChanged 等多组位图
- 并发添加
  - addInner：CAS 循环查找空页或扩容页数组；页内 CAS 竞争获取槽位
- 页面合并
  - takeFrom：将小页实例迁移至目标页，减少碎片，提高批处理效率
- 上传与映射
  - uploadInstances：按 contentsChanged 位图遍历页，优先直写 staging buffer，否则回退到 scratch + enqueueCopy
  - update：根据 validityChanged 更新 ObjectStorage.Mapping，必要时全量刷新

```mermaid
sequenceDiagram
participant App as "应用"
participant II as "IndirectInstancer"
participant Page as "InstancePage"
participant Map as "ObjectStorage.Mapping"
participant SB as "StagingBuffer"
App->>II : createInstance()
II->>II : addInner(instance, handle)
II->>Page : add(instance, handle)
Page-->>II : true/false (成功/失败)
II->>Map : updatePage(pageNo, modelIndex, valid)
App->>II : uploadInstances(SB, instanceVbo)
II->>SB : reserveForCopy(size, vbo, baseByte)
alt 直写成功
SB-->>II : 指针
II->>II : writer.write(ptr, instance)
else 回退
II->>SB : getScratch(size)
II->>SB : enqueueCopy(scratch, size, vbo, baseByte)
end
```

图表来源
- [IndirectInstancer.java:497-547](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/indirect/IndirectInstancer.java#L497-L547)
- [IndirectInstancer.java:326-375](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/indirect/IndirectInstancer.java#L326-L375)
- [IndirectInstancer.java:287-314](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/indirect/IndirectInstancer.java#L287-L314)

章节来源
- [IndirectInstancer.java:1-564](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/indirect/IndirectInstancer.java#L1-L564)

### InstanceHandleImpl 状态机
- State 接口定义了 setChanged/setDeleted/setVisible 三种状态转换
- BaseInstancer.State：直接标记 changed/deleted，隐藏时返回 Hidden
- Hidden：不可见状态，显示时通过 recreate 重建实例器并 revealInstance
- Deleted：已删除状态，后续操作无效

```mermaid
stateDiagram-v2
[*] --> Visible
Visible --> Hidden : "setVisible(false)"
Hidden --> Visible : "setVisible(true) -> recreate().revealInstance()"
Visible --> Deleted : "setDeleted()"
Hidden --> Deleted : "setDeleted()"
Deleted --> [*]
```

图表来源
- [InstanceHandleImpl.java:43-96](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/InstanceHandleImpl.java#L43-L96)
- [BaseInstancer.java:24-51](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/BaseInstancer.java#L24-L51)

章节来源
- [InstanceHandleImpl.java:1-96](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/InstanceHandleImpl.java#L1-L96)
- [BaseInstancer.java:24-51](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/BaseInstancer.java#L24-L51)

## 依赖关系分析
- BaseInstancer 依赖 AtomicBitSet 进行高效的位图标记与区间遍历
- InstancedInstancer 依赖 GlBuffer 与 MemoryBlock 进行 GPU 内存上传
- IndirectInstancer 依赖 ObjectStorage.Mapping、StagingBuffer 与原子引用进行并发页管理
- InstanceHandleImpl 通过 State 模式解耦不同实例器的行为

```mermaid
graph LR
BI["BaseInstancer"] --> ABS["AtomicBitSet"]
II["InstancedInstancer"] --> GL["GlBuffer"]
II --> MB["MemoryBlock"]
III["IndirectInstancer"] --> MAP["ObjectStorage.Mapping"]
III --> SB["StagingBuffer"]
H["InstanceHandleImpl"] --> BI
H --> III
```

图表来源
- [BaseInstancer.java:1-176](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/BaseInstancer.java#L1-L176)
- [InstancedInstancer.java:1-190](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/instancing/InstancedInstancer.java#L1-L190)
- [IndirectInstancer.java:1-564](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/indirect/IndirectInstancer.java#L1-L564)
- [InstanceHandleImpl.java:1-96](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/InstanceHandleImpl.java#L1-L96)
- [AtomicBitSet.java:1-647](file://common/src/backend/java/dev/engine_room/flywheel/backend/util/AtomicBitSet.java#L1-L647)

章节来源
- [AtomicBitSet.java:1-647](file://common/src/backend/java/dev/engine_room/flywheel/backend/util/AtomicBitSet.java#L1-L647)

## 性能考量
- 位图标记与区间遍历
  - AtomicBitSet 提供 forEachSetSpan 与 nextSetBit/nextClearBit，避免全量扫描
  - BaseInstancer.changed 与 deleted 位图确保只处理必要范围
- 增量上传与扩容策略
  - InstancedInstancer 仅在 changed 非空时上传，且按连续区间批量 uploadSpan
  - 扩容采用 capacity*1.6 与固定增量结合，降低频繁重分配
- 页式合并与直写优化
  - IndirectInstancer 通过 mergeablePages 合并小页，减少碎片
  - StagingBuffer 直写路径避免额外分配，显著降低上传开销
- 并发安全
  - BaseInstancer 使用对象锁保护数组操作
  - IndirectInstancer 使用 CAS 与原子引用实现无锁页增长与槽位竞争

[本节为通用性能讨论，不直接分析具体文件]

## 故障排查指南
- 常见问题
  - 实例未更新：检查 changed 位图是否被正确设置，确认 updateBuffer/parallelUpdate 是否调用
  - 实例泄漏：clear 时仅清理属于当前实例器的句柄，避免误清被窃取的实例
  - 可见性异常：setVisible(false) 会进入 Hidden 状态，需确保 setVisible(true) 能触发 recreate 与 revealInstance
- 调试建议
  - 打印 changed/deleted 位图 cardinality 与 currentCapacity
  - 检查 VBO/Mapping 的 size 与 baseByte 是否正确
  - 验证 stealInstance 前后 handle.state 与 index 的一致性

章节来源
- [BaseInstancer.java:158-174](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/BaseInstancer.java#L158-L174)
- [InstancedInstancer.java:47-67](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/instancing/InstancedInstancer.java#L47-L67)
- [IndirectInstancer.java:326-375](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/indirect/IndirectInstancer.java#L326-L375)

## 结论
BaseInstancer 通过简洁的数据结构与位图标记，提供了稳定高效的实例生命周期管理与并发安全基础。其子类 InstancedInstancer 与 IndirectInstancer 分别面向直接绘制与间接绘制场景，实现了不同的内存与上传优化策略。理解 BaseInstancer 的设计有助于在扩展自定义 Instancer 时保持高性能与可维护性。

[本节为总结性内容，不直接分析具体文件]

## 附录：扩展与最佳实践
- 继承 BaseInstancer 的步骤
  - 实现 revealInstance、instanceCount、parallelUpdate、delete、clear 等抽象方法
  - 在 createInstance 中复用 BaseInstancer 的 addLocked 与句柄管理
  - 在 setChanged/setDeleted/setVisible 中正确标记位图与状态转换
- 高效更新与批量操作
  - 尽量批量设置 changed 位图，利用 forEachSetSpan 进行区间写入
  - 合理设计 instanceStride 与布局，减少对齐浪费
  - 对于高删除率场景，及时调用 parallelUpdate 压缩数组
- 内存管理与 GC 优化
  - 避免频繁创建临时对象，复用 MemoryBlock/Scratch 缓冲
  - 控制实例器规模，定期 clear 不再使用的实例
  - 使用 IndirectInstancer 的页式合并减少碎片与提升批处理效率
- 扩展示例路径
  - 参考 InstancedInstancer 的 updateBuffer/writeChanged 实现增量上传
  - 参考 IndirectInstancer 的 addInner/uploadInstances 实现并发页管理与直写优化
  - 参考 InstanceHandleImpl 的 State 模式实现自定义状态转换

章节来源
- [InstancedInstancer.java:47-98](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/instancing/InstancedInstancer.java#L47-L98)
- [IndirectInstancer.java:497-547](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/indirect/IndirectInstancer.java#L497-L547)
- [InstanceHandleImpl.java:43-96](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/InstanceHandleImpl.java#L43-L96)