# Instance 接口详解

<cite>
**本文引用的文件**   
- [Instance.java](file://common/src/api/java/dev/engine_room/flywheel/api/instance/Instance.java)
- [InstanceHandle.java](file://common/src/api/java/dev/engine_room/flywheel/api/instance/InstanceHandle.java)
- [InstanceType.java](file://common/src/api/java/dev/engine_room/flywheel/api/instance/InstanceType.java)
- [InstanceWriter.java](file://common/src/api/java/dev/engine_room/flywheel/api/instance/InstanceWriter.java)
- [Instancer.java](file://common/src/api/java/dev/engine_room/flywheel/api/instance/Instancer.java)
- [AbstractInstance.java](file://common/src/lib/java/dev/engine_room/flywheel/lib/instance/AbstractInstance.java)
- [InstanceHandleImpl.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/InstanceHandleImpl.java)
- [BaseInstancer.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/BaseInstancer.java)
- [AbstractInstancer.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/AbstractInstancer.java)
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
10. [附录：使用示例与最佳实践](#附录使用示例与最佳实践)

## 简介
本文件围绕 Flywheel 的实例化子系统，系统化阐述 Instance 接口及其相关类型的设计目标、方法语义、生命周期管理与内存布局一致性保障。重点覆盖：
- Instance 接口的理念与核心方法：type()、handle()、setChanged()、delete()、setVisible()
- InstanceHandle 的生命周期管理：修改标记、删除标记、可见性控制
- InstanceType 的类型系统：如何确保类型安全与 GPU 内存布局一致
- 常见用法模式与最佳实践：创建、更新、隐藏/显示、销毁、跨 Instancer 转移等

## 项目结构
与 Instance 相关的 API 位于 common/src/api/.../instance，后端实现位于 common/src/backend/.../engine，通用基类位于 common/src/lib/.../instance。整体组织遵循“API 抽象 + 后端实现 + 公共基类”的分层模式。

```mermaid
graph TB
subgraph "API 层"
A["Instance.java"]
B["InstanceHandle.java"]
C["InstanceType.java"]
D["InstanceWriter.java"]
E["Instancer.java"]
end
subgraph "公共基类"
F["AbstractInstance.java"]
end
subgraph "后端实现"
G["InstanceHandleImpl.java"]
H["BaseInstancer.java"]
I["AbstractInstancer.java"]
end
A --> B
A --> C
C --> D
E --> A
F --> A
G --> B
H --> G
H --> I
```

图表来源
- [Instance.java:1-20](file://common/src/api/java/dev/engine_room/flywheel/api/instance/Instance.java#L1-L20)
- [InstanceHandle.java:1-15](file://common/src/api/java/dev/engine_room/flywheel/api/instance/InstanceHandle.java#L1-L15)
- [InstanceType.java:1-63](file://common/src/api/java/dev/engine_room/flywheel/api/instance/InstanceType.java#L1-L63)
- [InstanceWriter.java:1-12](file://common/src/api/java/dev/engine_room/flywheel/api/instance/InstanceWriter.java#L1-L12)
- [Instancer.java:1-58](file://common/src/api/java/dev/engine_room/flywheel/api/instance/Instancer.java#L1-L58)
- [AbstractInstance.java:1-44](file://common/src/lib/java/dev/engine_room/flywheel/lib/instance/AbstractInstance.java#L1-L44)
- [InstanceHandleImpl.java:1-96](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/InstanceHandleImpl.java#L1-L96)
- [BaseInstancer.java:1-176](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/BaseInstancer.java#L1-L176)
- [AbstractInstancer.java:1-40](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/AbstractInstancer.java#L1-L40)

章节来源
- [Instance.java:1-20](file://common/src/api/java/dev/engine_room/flywheel/api/instance/Instance.java#L1-L20)
- [InstanceHandle.java:1-15](file://common/src/api/java/dev/engine_room/flywheel/api/instance/InstanceHandle.java#L1-L15)
- [InstanceType.java:1-63](file://common/src/api/java/dev/engine_room/flywheel/api/instance/InstanceType.java#L1-L63)
- [InstanceWriter.java:1-12](file://common/src/api/java/dev/engine_room/flywheel/api/instance/InstanceWriter.java#L1-L12)
- [Instancer.java:1-58](file://common/src/api/java/dev/engine_room/flywheel/api/instance/Instancer.java#L1-L58)
- [AbstractInstance.java:1-44](file://common/src/lib/java/dev/engine_room/flywheel/lib/instance/AbstractInstance.java#L1-L44)
- [InstanceHandleImpl.java:1-96](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/InstanceHandleImpl.java#L1-L96)
- [BaseInstancer.java:1-176](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/BaseInstancer.java#L1-L176)
- [AbstractInstancer.java:1-40](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/AbstractInstancer.java#L1-L40)

## 核心组件
- Instance：实例对象的最小能力集，提供类型查询、句柄访问以及变更、删除、可见性操作的便捷入口。
- InstanceHandle：对实例生命周期的细粒度控制，包括 setChanged、setDeleted、setVisible、isVisible。
- InstanceType：描述一个实例类型的元数据（布局、写入器、着色器），保证 Java 对象到 GPU 缓冲区的映射一致性与类型安全。
- InstanceWriter：将 Java 实例快速序列化到连续原生内存，按 Layout 字节范围写入。
- Instancer：负责创建和管理一组同类型实例，支持批量创建与实例窃取。
- AbstractInstance：默认实现 Instance 的 type/handle/setChanged/delete/setVisible，简化用户自定义实例的编写。
- InstanceHandleImpl：句柄的状态机实现，维护 index 与 State（活跃/隐藏/已删除）。
- BaseInstancer：具体 Instancer 的基础实现，维护实例集合、changed/deleted 位图，并处理可见性切换与窃取逻辑。
- AbstractInstancer：Instancer 抽象基类，封装类型与环境信息，定义 revealInstance、instanceCount、parallelUpdate、delete、clear 等抽象行为。

章节来源
- [Instance.java:1-20](file://common/src/api/java/dev/engine_room/flywheel/api/instance/Instance.java#L1-L20)
- [InstanceHandle.java:1-15](file://common/src/api/java/dev/engine_room/flywheel/api/instance/InstanceHandle.java#L1-L15)
- [InstanceType.java:1-63](file://common/src/api/java/dev/engine_room/flywheel/api/instance/InstanceType.java#L1-L63)
- [InstanceWriter.java:1-12](file://common/src/api/java/dev/engine_room/flywheel/api/instance/InstanceWriter.java#L1-L12)
- [Instancer.java:1-58](file://common/src/api/java/dev/engine_room/flywheel/api/instance/Instancer.java#L1-L58)
- [AbstractInstance.java:1-44](file://common/src/lib/java/dev/engine_room/flywheel/lib/instance/AbstractInstance.java#L1-L44)
- [InstanceHandleImpl.java:1-96](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/InstanceHandleImpl.java#L1-L96)
- [BaseInstancer.java:1-176](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/BaseInstancer.java#L1-L176)
- [AbstractInstancer.java:1-40](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/AbstractInstancer.java#L1-L40)

## 架构总览
下图展示了从 API 到后端的关键交互路径：用户通过 Instancer 创建 Instance，Instance 通过 handle 触发状态变更；后端基于 InstanceType 的 layout 与 writer 将数据写入 GPU 缓冲，并根据 changed/deleted/visible 位图进行增量更新与剔除。

```mermaid
sequenceDiagram
participant U as "用户代码"
participant INST as "Instancer<I>"
participant OBJ as "Instance(I)"
participant H as "InstanceHandle"
participant IMPL as "InstanceHandleImpl.State"
participant BASE as "BaseInstancer<I>"
U->>INST : createInstance()
INST-->>U : 返回 Instance(I)
U->>OBJ : 设置属性(位置/颜色等)
U->>OBJ : setChanged()
OBJ->>H : setChanged()
H->>IMPL : setChanged(index)
IMPL->>BASE : notifyDirty(index)
Note over BASE : 标记 changed 位图
U->>OBJ : setVisible(false)
OBJ->>H : setVisible(false)
H->>IMPL : setVisible(handle,index,false)
IMPL->>BASE : notifyRemoval(index)
BASE-->>H : 返回 Hidden 状态
Note over BASE,IMPL : 实例进入隐藏状态，等待重新显示时重建
U->>OBJ : delete()
OBJ->>H : setDeleted()
H->>IMPL : setDeleted(index)
IMPL->>BASE : notifyRemoval(index)
BASE-->>H : 返回 Deleted 状态
Note over BASE,IMPL : 句柄失效，后续操作被忽略
```

图表来源
- [Instancer.java:1-58](file://common/src/api/java/dev/engine_room/flywheel/api/instance/Instancer.java#L1-L58)
- [Instance.java:1-20](file://common/src/api/java/dev/engine_room/flywheel/api/instance/Instance.java#L1-L20)
- [InstanceHandle.java:1-15](file://common/src/api/java/dev/engine_room/flywheel/api/instance/InstanceHandle.java#L1-L15)
- [InstanceHandleImpl.java:1-96](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/InstanceHandleImpl.java#L1-L96)
- [BaseInstancer.java:1-176](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/BaseInstancer.java#L1-L176)

## 详细组件分析

### Instance 接口设计
- type()：返回该实例所属的 InstanceType，用于渲染管线选择正确的布局与着色器。
- handle()：返回 InstanceHandle，用于精确控制实例的变更、删除与可见性。
- setChanged()/delete()/setVisible()：默认实现直接委托给 handle，保持 API 简洁且统一。

设计要点
- 将“数据对象”与“生命周期控制”解耦：Instance 仅暴露必要操作，复杂状态由 handle 管理。
- 默认方法降低样板代码，用户只需关注业务字段。

章节来源
- [Instance.java:1-20](file://common/src/api/java/dev/engine_room/flywheel/api/instance/Instance.java#L1-L20)
- [AbstractInstance.java:1-44](file://common/src/lib/java/dev/engine_room/flywheel/lib/instance/AbstractInstance.java#L1-L44)

### InstanceHandle 生命周期管理
- setChanged()：标记实例在下一帧需要更新，避免重复提交未变化数据。
- setDeleted()：标记实例将被移除，句柄随后失效（index 置为 -1）。
- setVisible(visible)：隐藏实例时将其转入 Hidden 状态；再次显示时通过 recreate 恢复至活跃状态。
- isVisible()：当句柄处于非隐藏/非删除状态时为真。

状态机
- 活跃态：正常参与更新与绘制。
- 隐藏态：不再参与绘制，但保留 Java 对象，等待 re-show 时重建。
- 已删除态：句柄无效，任何后续操作均被忽略。

```mermaid
stateDiagram-v2
[*] --> 活跃
活跃 --> 隐藏 : "setVisible(false)"
活跃 --> 已删除 : "setDeleted()"
隐藏 --> 活跃 : "setVisible(true) 并通过 recreate 恢复"
已删除 --> [*] : "句柄失效，不可恢复"
```

图表来源
- [InstanceHandleImpl.java:1-96](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/InstanceHandleImpl.java#L1-L96)
- [BaseInstancer.java:1-176](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/BaseInstancer.java#L1-L176)

章节来源
- [InstanceHandle.java:1-15](file://common/src/api/java/dev/engine_room/flywheel/api/instance/InstanceHandle.java#L1-L15)
- [InstanceHandleImpl.java:1-96](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/InstanceHandleImpl.java#L1-L96)
- [BaseInstancer.java:1-176](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/BaseInstancer.java#L1-L176)

### InstanceType 类型系统与内存布局一致性
- create(handle)：由后端根据 handle 创建零初始化的 Java 实例，保证句柄与实例绑定。
- layout()：声明实例在 GPU 缓冲中的内存布局，决定顶点/实例数据的字段排列与大小。
- writer()：将 Java 实例序列化为连续内存，严格遵循 layout.byteSize() 边界。
- vertexShader()/cullShader()：指定实例变换与裁剪所需的着色器资源定位。

类型安全与一致性
- 泛型约束 I extends Instance 确保类型匹配。
- layout 与 writer 成对出现，避免运行时布局不匹配导致的 UB。
- ResourceLocation 的路径约定（自动前缀 flywheel/）保证资源加载一致性。

章节来源
- [InstanceType.java:1-63](file://common/src/api/java/dev/engine_room/flywheel/api/instance/InstanceType.java#L1-L63)
- [InstanceWriter.java:1-12](file://common/src/api/java/dev/engine_room/flywheel/api/instance/InstanceWriter.java#L1-L12)

### Instancer 与 BaseInstancer 的管理机制
- Instancer.createInstance()：创建新实例并返回，更改自动持久化。
- Instancer.stealInstance(instance)：在不同 Instancer 间转移实例所有权，避免重复创建。
- BaseInstancer 内部维护：
  - instances/handles 列表，索引稳定便于位图标记。
  - changed/deleted 原子位图，高效记录增量更新与删除。
  - setVisible 时将实例转入 Hidden，并在 re-show 时通过 recreate 恢复。

```mermaid
flowchart TD
Start(["调用 setVisible(visible)"]) --> CheckVisible{"visible == true ?"}
CheckVisible --> |是| ReturnActive["返回当前活跃状态"]
CheckVisible --> |否| NotifyRemove["notifyRemoval(index)"]
NotifyRemove --> CreateHidden["构造 Hidden(recreate, instance)"]
CreateHidden --> ReturnHidden["返回 Hidden 状态"]
ReturnActive --> End(["结束"])
ReturnHidden --> End
```

图表来源
- [BaseInstancer.java:1-176](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/BaseInstancer.java#L1-L176)

章节来源
- [Instancer.java:1-58](file://common/src/api/java/dev/engine_room/flywheel/api/instance/Instancer.java#L1-L58)
- [BaseInstancer.java:1-176](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/BaseInstancer.java#L1-L176)
- [AbstractInstancer.java:1-40](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/AbstractInstancer.java#L1-L40)

## 依赖关系分析
- Instance 依赖 InstanceType 与 InstanceHandle。
- AbstractInstance 作为默认实现，持有 type 与 handle。
- InstanceHandleImpl 依赖 State 接口，State 由 BaseInstancer 或 Hidden/Deleted 记录实现。
- BaseInstancer 依赖 AtomicBitSet 以高效维护 changed/deleted 标记。
- InstanceType 依赖 Layout 与 ResourceLocation，确保内存布局与着色器资源一致性。

```mermaid
classDiagram
class Instance {
+type() InstanceType
+handle() InstanceHandle
+setChanged() void
+delete() void
+setVisible(visible) void
}
class InstanceHandle {
+setChanged() void
+setDeleted() void
+setVisible(visible) void
+isVisible() boolean
}
class InstanceType {
+create(handle) I
+layout() Layout
+writer() InstanceWriter
+vertexShader() ResourceLocation
+cullShader() ResourceLocation
}
class InstanceWriter {
+write(ptr, instance) void
}
class Instancer {
+createInstance() I
+createInstances(arr) void
+stealInstance(instance) void
}
class AbstractInstance {
-type : InstanceType
-handle : InstanceHandle
}
class InstanceHandleImpl {
+state : State
+index : int
+setChanged() void
+setDeleted() void
+setVisible(visible) void
+isVisible() boolean
+clear() void
}
class BaseInstancer {
-instances : ArrayList
-handles : ArrayList
-changed : AtomicBitSet
-deleted : AtomicBitSet
+setChanged(index) State
+setDeleted(index) State
+setVisible(handle,index,visible) State
+revealInstance(handle,instance) State
+stealInstance(instance) void
}
class AbstractInstancer {
+type : InstanceType
+environment : Environment
+recreate : Recreate
+revealInstance(...)
+instanceCount()
+parallelUpdate()
+delete()
+clear()
}
Instance <|.. AbstractInstance
InstanceHandle <|.. InstanceHandleImpl
Instancer <|-- AbstractInstancer
AbstractInstancer <|-- BaseInstancer
InstanceHandleImpl ..> BaseInstancer : "State 接口"
Instance --> InstanceType
Instance --> InstanceHandle
InstanceType --> InstanceWriter
```

图表来源
- [Instance.java:1-20](file://common/src/api/java/dev/engine_room/flywheel/api/instance/Instance.java#L1-L20)
- [InstanceHandle.java:1-15](file://common/src/api/java/dev/engine_room/flywheel/api/instance/InstanceHandle.java#L1-L15)
- [InstanceType.java:1-63](file://common/src/api/java/dev/engine_room/flywheel/api/instance/InstanceType.java#L1-L63)
- [InstanceWriter.java:1-12](file://common/src/api/java/dev/engine_room/flywheel/api/instance/InstanceWriter.java#L1-L12)
- [Instancer.java:1-58](file://common/src/api/java/dev/engine_room/flywheel/api/instance/Instancer.java#L1-L58)
- [AbstractInstance.java:1-44](file://common/src/lib/java/dev/engine_room/flywheel/lib/instance/AbstractInstance.java#L1-L44)
- [InstanceHandleImpl.java:1-96](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/InstanceHandleImpl.java#L1-L96)
- [BaseInstancer.java:1-176](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/BaseInstancer.java#L1-L176)
- [AbstractInstancer.java:1-40](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/AbstractInstancer.java#L1-L40)

## 性能考量
- 增量更新：通过 changed 位图仅在必要时提交数据，减少 CPU-GPU 带宽压力。
- 删除优化：deleted 位图配合隐藏/删除状态，避免每帧遍历全量实例。
- 可见性控制：隐藏实例不参与绘制，降低批次与剔除开销。
- 批量创建：Instancer.createInstances 适合预分配数组，减少频繁分配。
- 内存布局：Layout 与 Writer 严格对齐，避免不必要的拷贝与重排。

[本节为通用指导，无需特定文件引用]

## 故障排查指南
常见问题与定位建议
- 实例无更新：确认是否调用了 setChanged()；检查 BaseInstancer.notifyDirty 是否命中有效索引。
- 实例未消失：检查 setDeleted() 后句柄是否仍被使用；Deleted 状态下任何操作应被忽略。
- 隐藏后无法显示：确保 setVisible(true) 时存在有效的 recreate；Hidden 状态需通过 recreate.revealInstance 恢复。
- 内存越界：InstanceWriter.write 必须严格遵循 layout.byteSize() 范围，否则会导致 UB。
- 线程安全：BaseInstancer 使用 lock 保护实例集合增删；跨线程操作需遵循其同步约定。

章节来源
- [InstanceHandleImpl.java:1-96](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/InstanceHandleImpl.java#L1-L96)
- [BaseInstancer.java:1-176](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/BaseInstancer.java#L1-L176)
- [InstanceType.java:1-63](file://common/src/api/java/dev/engine_room/flywheel/api/instance/InstanceType.java#L1-L63)
- [InstanceWriter.java:1-12](file://common/src/api/java/dev/engine_room/flywheel/api/instance/InstanceWriter.java#L1-L12)

## 结论
Instance 接口以最小能力集暴露实例操作，结合 InstanceHandle 的精细生命周期管理与 InstanceType 的强类型布局约束，实现了高性能、可预测的实例化渲染管线。通过 BaseInstancer 的位图标记与状态机，系统在大量实例场景下仍能保持低开销与高吞吐。遵循本文的使用模式与最佳实践，可显著提升稳定性与性能。

[本节为总结性内容，无需特定文件引用]

## 附录：使用示例与最佳实践
- 创建实例
  - 通过 Instancer.createInstance() 获取 Instance，并设置业务字段。
  - 首次设置后如需立即生效，调用 setChanged()。
- 逐帧更新
  - 若每帧改变属性，务必调用 setChanged()；若不变则不调用以减少开销。
- 隐藏与显示
  - setVisible(false) 将实例隐藏，节省绘制资源；setVisible(true) 会尝试通过 recreate 恢复。
- 删除实例
  - delete() 标记删除，句柄随后失效；避免再使用该句柄。
- 跨 Instancer 转移
  - 使用 stealInstance() 将实例从一个 Instancer 转移到另一个，避免重复创建。
- 类型与布局
  - 确保 InstanceType.layout() 与 InstanceWriter.write() 严格一致，避免 UB。
- 批量创建
  - 使用 Instancer.createInstances(arr) 预分配数组，减少 GC 压力。

章节来源
- [Instancer.java:1-58](file://common/src/api/java/dev/engine_room/flywheel/api/instance/Instancer.java#L1-L58)
- [Instance.java:1-20](file://common/src/api/java/dev/engine_room/flywheel/api/instance/Instance.java#L1-L20)
- [InstanceHandle.java:1-15](file://common/src/api/java/dev/engine_room/flywheel/api/instance/InstanceHandle.java#L1-L15)
- [InstanceType.java:1-63](file://common/src/api/java/dev/engine_room/flywheel/api/instance/InstanceType.java#L1-L63)
- [InstanceWriter.java:1-12](file://common/src/api/java/dev/engine_room/flywheel/api/instance/InstanceWriter.java#L1-L12)
- [BaseInstancer.java:1-176](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/BaseInstancer.java#L1-L176)
- [InstanceHandleImpl.java:1-96](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/InstanceHandleImpl.java#L1-L96)