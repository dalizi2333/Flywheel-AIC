# 实例化系统API

<cite>
**本文引用的文件**
- [Instancer.java](file://common/src/api/java/dev/engine_room/flywheel/api/instance/Instancer.java)
- [InstanceHandle.java](file://common/src/api/java/dev/engine_room/flywheel/api/instance/InstanceHandle.java)
- [InstanceType.java](file://common/src/api/java/dev/engine_room/flywheel/api/instance/InstanceType.java)
- [InstanceWriter.java](file://common/src/api/java/dev/engine_room/flywheel/api/instance/InstanceWriter.java)
- [Instance.java](file://common/src/api/java/dev/engine_room/flywheel/api/instance/Instance.java)
- [InstancerProvider.java](file://common/src/api/java/dev/engine_room/flywheel/api/instance/InstancerProvider.java)
- [Layout.java](file://common/src/api/java/dev/engine_room/flywheel/api/layout/Layout.java)
- [LayoutBuilder.java](file://common/src/api/java/dev/engine_room/flywheel/api/layout/LayoutBuilder.java)
- [AbstractInstancer.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/AbstractInstancer.java)
- [BaseInstancer.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/BaseInstancer.java)
- [InstanceHandleImpl.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/InstanceHandleImpl.java)
- [InstancedInstancer.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/instancing/InstancedInstancer.java)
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
10. [附录：示例与最佳实践](#附录示例与最佳实践)

## 简介
本文件系统化梳理 Flywheel 的实例化渲染 API，围绕 Instancer、InstanceHandle、InstanceType、InstanceWriter 与 Instance 五大核心接口展开，解释实例创建、更新与销毁流程，说明引用与生命周期管理机制，并给出与布局系统的集成方式及高性能实践。文档同时提供架构图、类图、时序图与流程图，帮助读者从概念到实现全面掌握。

## 项目结构
- API 层（common/src/api）定义实例化系统的稳定契约：
  - instance：Instancer、Instance、InstanceHandle、InstanceType、InstanceWriter、InstancerProvider
  - layout：Layout、LayoutBuilder 等描述原生内存布局
- 后端实现（common/src/backend）提供具体引擎逻辑：
  - engine：AbstractInstancer、BaseInstancer、InstanceHandleImpl
  - instancing：InstancedInstancer（基于 GPU 实例化的缓冲更新与绘制）

```mermaid
graph TB
subgraph "API"
A["Instancer"]
B["Instance"]
C["InstanceHandle"]
D["InstanceType"]
E["InstanceWriter"]
F["InstancerProvider"]
G["Layout / LayoutBuilder"]
end
subgraph "后端实现"
H["AbstractInstancer"]
I["BaseInstancer"]
J["InstanceHandleImpl"]
K["InstancedInstancer"]
end
F --> A
A --> B
B --> C
D --> E
D --> G
H --> A
I --> H
J --> C
K --> I
```

图表来源
- [Instancer.java:1-58](file://common/src/api/java/dev/engine_room/flywheel/api/instance/Instancer.java#L1-L58)
- [Instance.java:1-20](file://common/src/api/java/dev/engine_room/flywheel/api/instance/Instance.java#L1-L20)
- [InstanceHandle.java:1-15](file://common/src/api/java/dev/engine_room/flywheel/api/instance/InstanceHandle.java#L1-L15)
- [InstanceType.java:1-63](file://common/src/api/java/dev/engine_room/flywheel/api/instance/InstanceType.java#L1-L63)
- [InstanceWriter.java:1-12](file://common/src/api/java/dev/engine_room/flywheel/api/instance/InstanceWriter.java#L1-L12)
- [InstancerProvider.java:1-49](file://common/src/api/java/dev/engine_room/flywheel/api/instance/InstancerProvider.java#L1-L49)
- [Layout.java:1-35](file://common/src/api/java/dev/engine_room/flywheel/api/layout/Layout.java#L1-L35)
- [LayoutBuilder.java:1-32](file://common/src/api/java/dev/engine_room/flywheel/api/layout/LayoutBuilder.java#L1-L32)
- [AbstractInstancer.java:1-40](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/AbstractInstancer.java#L1-L40)
- [BaseInstancer.java:1-176](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/BaseInstancer.java#L1-L176)
- [InstanceHandleImpl.java:1-96](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/InstanceHandleImpl.java#L1-L96)
- [InstancedInstancer.java:1-190](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/instancing/InstancedInstancer.java#L1-L190)

章节来源
- [Instancer.java:1-58](file://common/src/api/java/dev/engine_room/flywheel/api/instance/Instancer.java#L1-L58)
- [InstancerProvider.java:1-49](file://common/src/api/java/dev/engine_room/flywheel/api/instance/InstancerProvider.java#L1-L49)
- [Layout.java:1-35](file://common/src/api/java/dev/engine_room/flywheel/api/layout/Layout.java#L1-L35)
- [LayoutBuilder.java:1-32](file://common/src/api/java/dev/engine_room/flywheel/api/layout/LayoutBuilder.java#L1-L32)
- [AbstractInstancer.java:1-40](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/AbstractInstancer.java#L1-L40)
- [BaseInstancer.java:1-176](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/BaseInstancer.java#L1-L176)
- [InstanceHandleImpl.java:1-96](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/InstanceHandleImpl.java#L1-L96)
- [InstancedInstancer.java:1-190](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/instancing/InstancedInstancer.java#L1-L190)

## 核心组件
- Instancer：实例化器，负责创建、批量创建与“窃取”实例，驱动同一模型的多份副本渲染。
- Instance：实例数据对象，暴露类型与句柄，并提供便捷的状态变更方法。
- InstanceHandle：实例句柄，管理可见性、脏标记与删除状态，支持延迟重显与回收。
- InstanceType：实例类型元数据，包含原生布局、写入器、顶点着色器与剔除着色器。
- InstanceWriter：将 Java 实例对象按布局写入连续原生内存，用于批量更新。
- InstancerProvider：获取特定模型与类型的 Instancer，控制渲染顺序（bias）。

章节来源
- [Instancer.java:1-58](file://common/src/api/java/dev/engine_room/flywheel/api/instance/Instancer.java#L1-L58)
- [Instance.java:1-20](file://common/src/api/java/dev/engine_room/flywheel/api/instance/Instance.java#L1-L20)
- [InstanceHandle.java:1-15](file://common/src/api/java/dev/engine_room/flywheel/api/instance/InstanceHandle.java#L1-L15)
- [InstanceType.java:1-63](file://common/src/api/java/dev/engine_room/flywheel/api/instance/InstanceType.java#L1-L63)
- [InstanceWriter.java:1-12](file://common/src/api/java/dev/engine_room/flywheel/api/instance/InstanceWriter.java#L1-L12)
- [InstancerProvider.java:1-49](file://common/src/api/java/dev/engine_room/flywheel/api/instance/InstancerProvider.java#L1-L49)

## 架构总览
下图展示从 API 到后端实现的调用链与职责划分：用户通过 InstancerProvider 获取 Instancer，创建 Instance；Instance 通过 InstanceHandle 触发状态变更；后端 BaseInstancer 维护实例集合与变更位集；InstancedInstancer 将变更写入 GPU 缓冲并生成绘制命令。

```mermaid
sequenceDiagram
participant App as "应用代码"
participant Provider as "InstancerProvider"
participant Instancer as "Instancer"
participant Type as "InstanceType"
participant Handle as "InstanceHandle"
participant Impl as "BaseInstancer/InstancedInstancer"
participant Writer as "InstanceWriter"
participant GPU as "GPU缓冲"
App->>Provider : 请求实例化器(type, model, bias)
Provider-->>App : 返回Instancer
App->>Instancer : createInstance()
Instancer->>Type : create(handle)
Type-->>App : 返回Instance
App->>Handle : setChanged()/setVisible()/setDeleted()
Handle->>Impl : 状态转换(变更/隐藏/删除)
Impl->>Impl : 记录changed/deleted位集
Impl->>Writer : write(ptr, instance)
Writer-->>Impl : 写入连续内存
Impl->>GPU : upload/绑定VBO
Impl-->>App : 下一帧可绘制
```

图表来源
- [InstancerProvider.java:1-49](file://common/src/api/java/dev/engine_room/flywheel/api/instance/InstancerProvider.java#L1-L49)
- [Instancer.java:1-58](file://common/src/api/java/dev/engine_room/flywheel/api/instance/Instancer.java#L1-L58)
- [InstanceType.java:1-63](file://common/src/api/java/dev/engine_room/flywheel/api/instance/InstanceType.java#L1-L63)
- [InstanceHandle.java:1-15](file://common/src/api/java/dev/engine_room/flywheel/api/instance/InstanceHandle.java#L1-L15)
- [BaseInstancer.java:1-176](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/BaseInstancer.java#L1-L176)
- [InstancedInstancer.java:1-190](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/instancing/InstancedInstancer.java#L1-L190)
- [InstanceWriter.java:1-12](file://common/src/api/java/dev/engine_room/flywheel/api/instance/InstanceWriter.java#L1-L12)

## 详细组件分析

### Instancer 接口与实例生命周期
- createInstance：创建新实例，内部由 InstanceType.create 分配零初始化对象，并关联句柄。
- createInstances：批量创建，减少循环开销。
- stealInstance：跨实例化器转移实例所有权，避免重复创建与资源泄漏。
- 生命周期：创建→可见→可选隐藏→删除→清理。

```mermaid
flowchart TD
Start(["开始"]) --> Create["createInstance()"]
Create --> NewObj["type.create(handle) 生成实例"]
NewObj --> Add["加入实例列表与句柄表"]
Add --> Visible{"是否可见?"}
Visible --> |是| Active["活跃状态"]
Visible --> |否| Hidden["隐藏状态(延迟重显)"]
Active --> Changed{"setChanged()?"}
Changed --> |是| Dirty["标记changed位集"]
Changed --> |否| Active
Hidden --> Reveal{"setVisible(true)?"}
Reveal --> |是| Active
Reveal --> |否| Hidden
Active --> Deleted{"setDeleted()?"}
Deleted --> |是| MarkDel["标记deleted位集"]
MarkDel --> Cleanup["parallelUpdate() 收缩数组并清理"]
Cleanup --> End(["结束"])
```

图表来源
- [Instancer.java:1-58](file://common/src/api/java/dev/engine_room/flywheel/api/instance/Instancer.java#L1-L58)
- [BaseInstancer.java:1-176](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/BaseInstancer.java#L1-L176)
- [InstanceHandleImpl.java:1-96](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/InstanceHandleImpl.java#L1-L96)

章节来源
- [Instancer.java:1-58](file://common/src/api/java/dev/engine_room/flywheel/api/instance/Instancer.java#L1-L58)
- [BaseInstancer.java:1-176](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/BaseInstancer.java#L1-L176)

### InstanceHandle 的生命周期与引用机制
- 状态机：活跃(BaseInstancer)、隐藏(Hidden)、已删除(Deleted)。
- setChanged：标记为脏，后续 updateBuffer 会增量写入。
- setVisible：隐藏时转为 Hidden 状态，再次可见时通过 Recreate 恢复至原 Instancer。
- setDeleted：标记删除，句柄失效，后续清理阶段移除。

```mermaid
classDiagram
class InstanceHandle {
+setChanged() void
+setDeleted() void
+setVisible(visible : boolean) void
+isVisible() boolean
}
class State {
<<interface>>
+setChanged(index) State
+setDeleted(index) State
+setVisible(handle, index, visible) State
}
class BaseInstancer_State {
+setChanged(index) State
+setDeleted(index) State
+setVisible(handle, index, visible) State
}
class Hidden {
+recreate : Recreate
+instance : Instance
+setVisible(handle, index, visible) State
}
class Deleted {
+instance() : Deleted
}
InstanceHandle --> State : "委托状态"
State <|-- BaseInstancer_State
State <|-- Hidden
State <|-- Deleted
```

图表来源
- [InstanceHandle.java:1-15](file://common/src/api/java/dev/engine_room/flywheel/api/instance/InstanceHandle.java#L1-L15)
- [InstanceHandleImpl.java:1-96](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/InstanceHandleImpl.java#L1-L96)
- [BaseInstancer.java:1-176](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/BaseInstancer.java#L1-L176)

章节来源
- [InstanceHandle.java:1-15](file://common/src/api/java/dev/engine_room/flywheel/api/instance/InstanceHandle.java#L1-L15)
- [InstanceHandleImpl.java:1-96](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/InstanceHandleImpl.java#L1-L96)

### InstanceType：实例类型与布局
- create：根据句柄创建零初始化实例对象。
- layout：定义原生内存布局（字段名、类型、偏移、对齐），决定着色器可用字段与内存排布。
- writer：将 Java 实例写入连续内存，必须严格遵循布局范围。
- vertexShader/cullShader：指定顶点变换与剔除计算着色器标识符。

```mermaid
classDiagram
class InstanceType {
+create(handle) Instance
+layout() Layout
+writer() InstanceWriter
+vertexShader() Identifier
+cullShader() Identifier
}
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
InstanceType --> Layout : "描述内存布局"
Layout --> Element : "包含元素"
```

图表来源
- [InstanceType.java:1-63](file://common/src/api/java/dev/engine_room/flywheel/api/instance/InstanceType.java#L1-L63)
- [Layout.java:1-35](file://common/src/api/java/dev/engine_room/flywheel/api/layout/Layout.java#L1-L35)

章节来源
- [InstanceType.java:1-63](file://common/src/api/java/dev/engine_room/flywheel/api/instance/InstanceType.java#L1-L63)
- [Layout.java:1-35](file://common/src/api/java/dev/engine_room/flywheel/api/layout/Layout.java#L1-L35)

### InstanceWriter：批量写入与内存优化
- write(ptr, instance)：按布局将单个实例写入指针起始位置。
- 批量更新策略：
  - 使用 changed 位集合并区间，按跨度一次性上传，减少 GPU 调用次数。
  - 扩容时使用倍增策略与固定增量，降低频繁 re-alloc 成本。
  - 仅对变化区间进行写回，避免全量刷新。

```mermaid
flowchart TD
UStart(["updateBuffer入口"]) --> CheckDirty{"changed是否为空?"}
CheckDirty --> |是| UEnd(["退出"])
CheckDirty --> |否| CalcSize["计算所需字节数"]
CalcSize --> NeedGrow{"是否需要扩容?"}
NeedGrow --> |是| Alloc["分配更大内存块"]
Alloc --> WriteAll["writeAll(ptr) 全量写入"]
WriteAll --> Upload["vbo.upload(temp)"]
Upload --> ClearChanged["changed.clear()"]
NeedGrow --> |否| WriteChanged["writeChanged() 增量写入"]
WriteChanged --> UploadSpan["uploadSpan(offset, temp)"]
UploadSpan --> ClearChanged
ClearChanged --> UEnd
```

图表来源
- [InstancedInstancer.java:1-190](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/instancing/InstancedInstancer.java#L1-L190)
- [InstanceWriter.java:1-12](file://common/src/api/java/dev/engine_room/flywheel/api/instance/InstanceWriter.java#L1-L12)

章节来源
- [InstancedInstancer.java:1-190](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/instancing/InstancedInstancer.java#L1-L190)
- [InstanceWriter.java:1-12](file://common/src/api/java/dev/engine_room/flywheel/api/instance/InstanceWriter.java#L1-L12)

### InstancerProvider：获取实例化器与渲染顺序
- instancer(type, model, bias)：按类型与模型获取 Instancer，同帧相同参数返回同一实例。
- bias：控制不同 Instancer 之间的绘制顺序（升序），可用于叠加或遮罩效果。
- 注意：不应跨帧缓存 Instancer，每帧需重新获取。

章节来源
- [InstancerProvider.java:1-49](file://common/src/api/java/dev/engine_room/flywheel/api/instance/InstancerProvider.java#L1-L49)

## 依赖关系分析
- API 层解耦后端实现，通过 @BackendImplemented 标注约定。
- AbstractInstancer 持有 InstanceType、Environment 与 Recreate 引用，提供抽象能力。
- BaseInstancer 维护实例集合、句柄表与 changed/deleted 位集，实现通用生命周期。
- InstancedInstancer 扩展 BaseInstancer，增加 VBO 与并行删除处理。
- InstanceHandleImpl 通过 State 模式封装状态转换，支持隐藏与删除语义。

```mermaid
graph LR
Provider["InstancerProvider"] --> Instancer["Instancer"]
Instancer --> Type["InstanceType"]
Type --> Layout["Layout"]
Type --> Writer["InstanceWriter"]
Instancer --> Instance["Instance"]
Instance --> Handle["InstanceHandle"]
ImplA["AbstractInstancer"] --> Instancer
ImplB["BaseInstancer"] --> ImplA
ImplC["InstancedInstancer"] --> ImplB
HandleImpl["InstanceHandleImpl"] --> Handle
```

图表来源
- [InstancerProvider.java:1-49](file://common/src/api/java/dev/engine_room/flywheel/api/instance/InstancerProvider.java#L1-L49)
- [Instancer.java:1-58](file://common/src/api/java/dev/engine_room/flywheel/api/instance/Instancer.java#L1-L58)
- [InstanceType.java:1-63](file://common/src/api/java/dev/engine_room/flywheel/api/instance/InstanceType.java#L1-L63)
- [Layout.java:1-35](file://common/src/api/java/dev/engine_room/flywheel/api/layout/Layout.java#L1-L35)
- [InstanceWriter.java:1-12](file://common/src/api/java/dev/engine_room/flywheel/api/instance/InstanceWriter.java#L1-L12)
- [Instance.java:1-20](file://common/src/api/java/dev/engine_room/flywheel/api/instance/Instance.java#L1-L20)
- [InstanceHandle.java:1-15](file://common/src/api/java/dev/engine_room/flywheel/api/instance/InstanceHandle.java#L1-L15)
- [AbstractInstancer.java:1-40](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/AbstractInstancer.java#L1-L40)
- [BaseInstancer.java:1-176](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/BaseInstancer.java#L1-L176)
- [InstancedInstancer.java:1-190](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/instancing/InstancedInstancer.java#L1-L190)
- [InstanceHandleImpl.java:1-96](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/InstanceHandleImpl.java#L1-L96)

章节来源
- [AbstractInstancer.java:1-40](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/AbstractInstancer.java#L1-L40)
- [BaseInstancer.java:1-176](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/BaseInstancer.java#L1-L176)
- [InstancedInstancer.java:1-190](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/instancing/InstancedInstancer.java#L1-L190)
- [InstanceHandleImpl.java:1-96](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/InstanceHandleImpl.java#L1-L96)

## 性能考量
- 批量写入：优先使用 createInstances 批量创建，减少对象分配与循环开销。
- 增量更新：利用 changed 位集的区间扫描，仅上传变化部分，降低带宽占用。
- 内存扩容：采用倍增策略与固定增量，避免频繁 re-alloc 与拷贝。
- 并行删除：在 parallelUpdate 中集中处理删除，压缩数组并保持句柄索引一致性。
- 布局对齐：按纹理缓冲区对齐（如 16 字节），确保 GPU 读取效率。
- 渲染顺序：通过 bias 控制不同 Instancer 的绘制顺序，减少状态切换与覆盖问题。

[本节为通用指导，不直接分析具体文件]

## 故障排查指南
- 句柄无效：setDeleted 后句柄 index 被清空，再次访问会失败。需在删除前保存必要数据或重建实例。
- 越界写入：InstanceWriter 必须在 layout.byteSize() 范围内写入，否则未定义行为。
- 可见性异常：Hidden 状态需通过 setVisible(true) 才能恢复，且需要正确的 recreate 回调。
- 并发安全：BaseInstancer 使用锁保护实例列表增删，避免多线程下数组扩容导致的竞争。
- 资源泄漏：delete 时需释放 VBO 与相关绘制对象，防止 GPU 内存泄漏。

章节来源
- [InstanceHandleImpl.java:1-96](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/InstanceHandleImpl.java#L1-L96)
- [BaseInstancer.java:1-176](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/BaseInstancer.java#L1-L176)
- [InstancedInstancer.java:1-190](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/instancing/InstancedInstancer.java#L1-L190)

## 结论
Flywheel 的实例化系统以清晰的 API 边界与高效的后端实现相结合，提供灵活的实例生命周期管理与高性能的数据更新路径。通过 InstanceType 与 Layout 的强约束，确保 CPU/GPU 数据一致性与着色器可用性；借助 InstanceWriter 与位集驱动的增量更新，显著降低带宽与同步开销。合理运用 bias 与批量操作，可在大规模实例场景中获得稳定帧率。

[本节为总结，不直接分析具体文件]

## 附录：示例与最佳实践
- 创建高性能实例化渲染步骤
  - 通过 InstancerProvider.instancer(type, model, bias) 获取 Instancer。
  - 使用 createInstances(arr) 批量创建实例，减少分配与循环。
  - 每帧按需调用 setChanged() 标记脏数据，避免无谓更新。
  - 在渲染前调用 updateBuffer()，让后端完成增量上传。
  - 使用 setVisible(false) 隐藏实例，必要时再 setVisible(true) 恢复。
  - 不再需要的实例调用 setDeleted()，并在 parallelUpdate() 中清理。
- 数据绑定与布局
  - 使用 LayoutBuilder 定义字段类型与顺序，确保与着色器一致。
  - InstanceWriter.write 严格按布局偏移写入，避免越界。
- 内存管理
  - 预估最大实例数量，减少扩容频率。
  - 及时 delete 释放 GPU 资源，避免泄漏。
- 与布局系统集成
  - Layout.byteSize() 与 byteAlignment() 决定 stride 与对齐。
  - 矩阵与向量类型选择需匹配着色器期望（如 FloatRepr.FLOAT）。
- 常见陷阱
  - 跨帧缓存 Instancer 导致状态不一致。
  - 忘记调用 updateBuffer() 导致渲染陈旧数据。
  - 在删除后仍访问句柄引发异常。

[本节为通用指导，不直接分析具体文件]