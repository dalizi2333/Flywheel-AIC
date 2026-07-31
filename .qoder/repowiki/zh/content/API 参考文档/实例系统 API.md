# 实例系统 API

<cite>
**本文引用的文件**   
- [Instance.java](file://common/src/api/java/dev/engine_room/flywheel/api/instance/Instance.java)
- [Instancer.java](file://common/src/api/java/dev/engine_room/flywheel/api/instance/Instancer.java)
- [InstancerProvider.java](file://common/src/api/java/dev/engine_room/flywheel/api/instance/InstancerProvider.java)
- [InstanceHandle.java](file://common/src/api/java/dev/engine_room/flywheel/api/instance/InstanceHandle.java)
- [InstanceWriter.java](file://common/src/api/java/dev/engine_room/flywheel/api/instance/InstanceWriter.java)
- [InstanceType.java](file://common/src/api/java/dev/engine_room/flywheel/api/instance/InstanceType.java)
- [InstancerProviderImpl.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/InstancerProviderImpl.java)
- [InstanceHandleImpl.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/InstanceHandleImpl.java)
- [BaseInstancer.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/BaseInstancer.java)
- [AbstractInstancer.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/AbstractInstancer.java)
- [InstancedInstancer.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/instancing/InstancedInstancer.java)
- [IndirectInstancer.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/indirect/IndirectInstancer.java)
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
10. [附录：常见用法示例与最佳实践](#附录常见用法示例与最佳实践)

## 简介
本参考文档面向 Flywheel 的实例系统 API，系统性说明 Instance、Instancer、InstancerProvider、InstanceHandle、InstanceWriter 以及 InstanceType 的职责与协作方式。重点覆盖：
- 实例数据更新与生命周期管理（变更标记、删除、可见性）
- GPU 缓冲区操作（通过 InstanceWriter 将 Java 对象写入连续原生内存）
- Instancer 的批量创建、更新与销毁机制
- InstancerProvider 的工厂模式实现与获取方式
- InstanceHandle 的生命周期管理与资源引用语义

## 项目结构
实例系统 API 位于 common/api/.../instance 包中，后端实现位于 common/src/backend/.../engine 及其子包。关键文件包括接口定义与后端实现类，二者共同构成“API + 实现”的分层结构。

```mermaid
graph TB
subgraph "API"
A["Instance"]
B["Instancer"]
C["InstancerProvider"]
D["InstanceHandle"]
E["InstanceWriter"]
F["InstanceType"]
end
subgraph "后端实现"
G["InstancerProviderImpl"]
H["InstanceHandleImpl"]
I["AbstractInstancer"]
J["BaseInstancer"]
K["InstancedInstancer"]
L["IndirectInstancer"]
end
C --> G
B --> I
I --> J
J --> K
J --> L
A --> D
F --> E
```

图表来源
- [InstancerProvider.java](file://common/src/api/java/dev/engine_room/flywheel/api/instance/InstancerProvider.java)
- [InstancerProviderImpl.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/InstancerProviderImpl.java)
- [Instancer.java](file://common/src/api/java/dev/engine_room/flywheel/api/instance/Instancer.java)
- [AbstractInstancer.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/AbstractInstancer.java)
- [BaseInstancer.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/BaseInstancer.java)
- [InstancedInstancer.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/instancing/InstancedInstancer.java)
- [IndirectInstancer.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/indirect/IndirectInstancer.java)
- [Instance.java](file://common/src/api/java/dev/engine_room/flywheel/api/instance/Instance.java)
- [InstanceHandle.java](file://common/src/api/java/dev/engine_room/flywheel/api/instance/InstanceHandle.java)
- [InstanceWriter.java](file://common/src/api/java/dev/engine_room/flywheel/api/instance/InstanceWriter.java)
- [InstanceType.java](file://common/src/api/java/dev/engine_room/flywheel/api/instance/InstanceType.java)

章节来源
- [InstancerProvider.java:1-49](file://common/src/api/java/dev/engine_room/flywheel/api/instance/InstancerProvider.java#L1-L49)
- [InstancerProviderImpl.java:1-16](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/InstancerProviderImpl.java#L1-L16)
- [Instancer.java:1-58](file://common/src/api/java/dev/engine_room/flywheel/api/instance/Instancer.java#L1-L58)
- [AbstractInstancer.java:1-40](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/AbstractInstancer.java#L1-L40)
- [BaseInstancer.java:1-176](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/BaseInstancer.java#L1-L176)
- [InstancedInstancer.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/instancing/InstancedInstancer.java)
- [IndirectInstancer.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/indirect/IndirectInstancer.java)
- [Instance.java:1-20](file://common/src/api/java/dev/engine_room/flywheel/api/instance/Instance.java#L1-L20)
- [InstanceHandle.java:1-15](file://common/src/api/java/dev/engine_room/flywheel/api/instance/InstanceHandle.java#L1-L15)
- [InstanceWriter.java:1-12](file://common/src/api/java/dev/engine_room/flywheel/api/instance/InstanceWriter.java#L1-L12)
- [InstanceType.java:1-63](file://common/src/api/java/dev/engine_room/flywheel/api/instance/InstanceType.java#L1-L63)

## 核心组件
- Instance：表示一个实例对象的轻量句柄，提供 setChanged、delete、setVisible 等便捷方法，内部委托给 handle 执行。
- InstanceHandle：实例句柄，负责变更标记、删除、可见性控制与查询。
- Instancer：实例化器，负责创建、批量创建、窃取（跨实例器迁移）实例。
- InstancerProvider：工厂提供者，按类型、模型和优先级返回 Instancer；同一帧相同参数返回同一实例。
- InstanceType：描述实例类型的元数据，包含布局、写入器、顶点着色器与剔除着色器。
- InstanceWriter：将 Java 实例对象写入到指定指针处的连续原生内存，遵循 InstanceType.layout 定义的布局。

章节来源
- [Instance.java:1-20](file://common/src/api/java/dev/engine_room/flywheel/api/instance/Instance.java#L1-L20)
- [InstanceHandle.java:1-15](file://common/src/api/java/dev/engine_room/flywheel/api/instance/InstanceHandle.java#L1-L15)
- [Instancer.java:1-58](file://common/src/api/java/dev/engine_room/flywheel/api/instance/Instancer.java#L1-L58)
- [InstancerProvider.java:1-49](file://common/src/api/java/dev/engine_room/flywheel/api/instance/InstancerProvider.java#L1-L49)
- [InstanceType.java:1-63](file://common/src/api/java/dev/engine_room/flywheel/api/instance/InstanceType.java#L1-L63)
- [InstanceWriter.java:1-12](file://common/src/api/java/dev/engine_room/flywheel/api/instance/InstanceWriter.java#L1-L12)

## 架构总览
下图展示了从 API 到后端实现的调用链路与职责分工：用户通过 InstancerProvider 获取 Instancer，再创建/管理 Instance；InstanceHandle 驱动状态机；BaseInstancer 维护实例集合与变更位图；具体 Instancer 实现负责 GPU 缓冲区的读写与绘制。

```mermaid
classDiagram
class InstancerProvider {
+instancer(type, model, bias) Instancer
}
class InstancerProviderImpl {
+instancer(type, model, bias) Instancer
}
class Instancer~I extends Instance~ {
+createInstance() I
+createInstances(arr)
+stealInstance(instance)
}
class AbstractInstancer~I extends Instance~ {
+type : InstanceType
+environment : Environment
+recreate : Recreate
+revealInstance(handle, instance) State
+instanceCount() int
+parallelUpdate() void
+delete() void
+clear() void
}
class BaseInstancer~I extends Instance~ {
-instances : ArrayList
-handles : ArrayList
-changed : AtomicBitSet
-deleted : AtomicBitSet
+createInstance() I
+stealInstance(instance)
+notifyDirty(index)
+notifyRemoval(index)
+clear()
}
class InstancedInstancer~I extends Instance~
class IndirectInstancer~I extends Instance~
class Instance {
+type() InstanceType
+handle() InstanceHandle
+setChanged()
+delete()
+setVisible(visible)
}
class InstanceHandle {
+setChanged()
+setDeleted()
+setVisible(visible)
+isVisible() boolean
}
class InstanceType~I extends Instance~ {
+create(handle) I
+layout() Layout
+writer() InstanceWriter
+vertexShader() ResourceLocation
+cullShader() ResourceLocation
}
class InstanceWriter~I extends Instance~ {
+write(ptr, instance)
}
InstancerProvider <|.. InstancerProviderImpl
Instancer <|.. AbstractInstancer
AbstractInstancer <|-- BaseInstancer
BaseInstancer <|-- InstancedInstancer
BaseInstancer <|-- IndirectInstancer
InstanceHandle <|.. InstanceHandleImpl
BaseInstancer ..> InstanceHandleImpl : "State"
AbstractInstancer --> InstanceType : "持有"
InstanceType --> InstanceWriter : "使用"
Instance --> InstanceHandle : "委托"
```

图表来源
- [InstancerProvider.java:1-49](file://common/src/api/java/dev/engine_room/flywheel/api/instance/InstancerProvider.java#L1-L49)
- [InstancerProviderImpl.java:1-16](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/InstancerProviderImpl.java#L1-L16)
- [Instancer.java:1-58](file://common/src/api/java/dev/engine_room/flywheel/api/instance/Instancer.java#L1-L58)
- [AbstractInstancer.java:1-40](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/AbstractInstancer.java#L1-L40)
- [BaseInstancer.java:1-176](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/BaseInstancer.java#L1-L176)
- [InstancedInstancer.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/instancing/InstancedInstancer.java)
- [IndirectInstancer.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/indirect/IndirectInstancer.java)
- [Instance.java:1-20](file://common/src/api/java/dev/engine_room/flywheel/api/instance/Instance.java#L1-L20)
- [InstanceHandle.java:1-15](file://common/src/api/java/dev/engine_room/flywheel/api/instance/InstanceHandle.java#L1-L15)
- [InstanceType.java:1-63](file://common/src/api/java/dev/engine_room/flywheel/api/instance/InstanceType.java#L1-L63)
- [InstanceWriter.java:1-12](file://common/src/api/java/dev/engine_room/flywheel/api/instance/InstanceWriter.java#L1-L12)

## 详细组件分析

### Instance 接口与生命周期
- 提供 type() 与 handle() 访问实例类型与句柄。
- setChanged()/delete()/setVisible() 默认实现均委托至 handle，确保统一的状态管理。
- 典型用途：在每帧或按需修改实例属性后调用 setChanged() 以触发后续更新。

章节来源
- [Instance.java:1-20](file://common/src/api/java/dev/engine_room/flywheel/api/instance/Instance.java#L1-L20)

### InstanceHandle 状态机与资源引用
- setChanged()：标记实例已变更，通知底层进行增量更新。
- setDeleted()：标记删除并清空自身索引，防止悬空引用。
- setVisible(visible)：隐藏时进入 Hidden 状态，显示时通过 recreate 重新揭示。
- isVisible()：判断当前是否处于可见状态。
- 内部状态机：Hidden、Deleted、Active（由 BaseInstancer 作为 State 实现）。

```mermaid
stateDiagram-v2
[*] --> Active
Active --> Hidden : "setVisible(false)"
Hidden --> Active : "setVisible(true)"
Active --> Deleted : "setDeleted()"
Hidden --> Deleted : "setDeleted()"
Deleted --> [*]
```

图表来源
- [InstanceHandleImpl.java:1-96](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/InstanceHandleImpl.java#L1-L96)
- [BaseInstancer.java:1-176](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/BaseInstancer.java#L1-L176)

章节来源
- [InstanceHandle.java:1-15](file://common/src/api/java/dev/engine_room/flywheel/api/instance/InstanceHandle.java#L1-L15)
- [InstanceHandleImpl.java:1-96](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/InstanceHandleImpl.java#L1-L96)

### Instancer 实例化机制与批量操作
- createInstance()：创建新实例并返回可操作的 Instance。
- createInstances(I[])：批量填充数组，减少循环开销。
- stealInstance(instance)：将其他 Instancer 的实例“窃取”到当前实例器，实现跨实例器的迁移与复用。

```mermaid
sequenceDiagram
participant App as "应用代码"
participant Provider as "InstancerProvider"
participant Impl as "InstancerProviderImpl"
participant Engine as "EngineImpl"
participant DM as "DrawManager"
participant Inst as "Instancer<I>"
participant Handle as "InstanceHandle"
App->>Provider : instancer(type, model, bias)
Provider->>Impl : instancer(...)
Impl->>Engine : engine.instancer(GlobalEnvironment, type, model, bias)
Engine->>DM : getInstancer(key)
DM-->>Engine : Instancer
Engine-->>Impl : Instancer
Impl-->>Provider : Instancer
Provider-->>App : Instancer
App->>Inst : createInstance()
Inst-->>App : Instance
App->>Handle : setChanged()/setVisible()/setDeleted()
```

图表来源
- [InstancerProvider.java:1-49](file://common/src/api/java/dev/engine_room/flywheel/api/instance/InstancerProvider.java#L1-L49)
- [InstancerProviderImpl.java:1-16](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/InstancerProviderImpl.java#L1-L16)
- [Instancer.java:1-58](file://common/src/api/java/dev/engine_room/flywheel/api/instance/Instancer.java#L1-L58)

章节来源
- [Instancer.java:1-58](file://common/src/api/java/dev/engine_room/flywheel/api/instance/Instancer.java#L1-L58)

### InstancerProvider 工厂模式与渲染顺序
- 同一帧相同参数返回同一 Instancer，避免重复创建。
- 不建议跨帧缓存 Instancer，每次需要时应重新获取。
- bias 参数控制不同 Instancer 之间的绘制顺序（升序），可用于叠加效果或遮挡控制。

章节来源
- [InstancerProvider.java:1-49](file://common/src/api/java/dev/engine_room/flywheel/api/instance/InstancerProvider.java#L1-L49)
- [InstancerProviderImpl.java:1-16](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/InstancerProviderImpl.java#L1-L16)

### InstanceType 与 InstanceWriter 的数据布局与 GPU 写入
- InstanceType.layout()：定义实例在 GPU 中的内存布局，决定着色器字段与排列。
- InstanceType.writer()：返回 InstanceWriter，负责将 Java 对象序列化到 ptr 指向的连续内存区域。
- 写入边界：必须在 [ptr, ptr + layout().byteSize()) 范围内写入，越界为未定义行为。
- vertexShader()/cullShader()：分别用于顶点变换与剔除计算。

```mermaid
flowchart TD
Start(["开始"]) --> GetLayout["获取 InstanceType.layout()"]
GetLayout --> Allocate["分配连续内存<br/>[ptr, ptr+size)"]
Allocate --> WriteData["InstanceWriter.write(ptr, instance)"]
WriteData --> Validate{"写入范围有效?"}
Validate --> |否| Error["未定义行为/错误"]
Validate --> |是| Upload["上传至 GPU 缓冲"]
Upload --> End(["结束"])
```

图表来源
- [InstanceType.java:1-63](file://common/src/api/java/dev/engine_room/flywheel/api/instance/InstanceType.java#L1-L63)
- [InstanceWriter.java:1-12](file://common/src/api/java/dev/engine_room/flywheel/api/instance/InstanceWriter.java#L1-L12)

章节来源
- [InstanceType.java:1-63](file://common/src/api/java/dev/engine_room/flywheel/api/instance/InstanceType.java#L1-L63)
- [InstanceWriter.java:1-12](file://common/src/api/java/dev/engine_room/flywheel/api/instance/InstanceWriter.java#L1-L12)

### BaseInstancer 与 AbstractInstancer 的实现要点
- AbstractInstancer：持有 InstanceType、环境上下文与 Recreate 回调，定义 revealInstance、instanceCount、parallelUpdate、delete、clear 等抽象方法。
- BaseInstancer：维护实例列表、句柄列表、变更位集与删除位集；实现 setChanged/setDeleted/setVisible 的状态转换；提供 stealInstance 的迁移逻辑；clear 安全清理并防止泄漏。
- 并发安全：对实例集合的增删操作加锁，保证多线程场景下的稳定性。

```mermaid
classDiagram
class AbstractInstancer~I~ {
+type : InstanceType
+environment : Environment
+recreate : Recreate
+revealInstance(handle, instance) State
+instanceCount() int
+parallelUpdate() void
+delete() void
+clear() void
}
class BaseInstancer~I~ {
-lock : Object
-instances : ArrayList
-handles : ArrayList
-changed : AtomicBitSet
-deleted : AtomicBitSet
+createInstance() I
+stealInstance(instance)
+notifyDirty(index)
+notifyRemoval(index)
+clear()
}
AbstractInstancer <|-- BaseInstancer
```

图表来源
- [AbstractInstancer.java:1-40](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/AbstractInstancer.java#L1-L40)
- [BaseInstancer.java:1-176](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/BaseInstancer.java#L1-L176)

章节来源
- [AbstractInstancer.java:1-40](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/AbstractInstancer.java#L1-L40)
- [BaseInstancer.java:1-176](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/BaseInstancer.java#L1-L176)

### InstancedInstancer 与 IndirectInstancer
- InstancedInstancer：基于传统实例化绘制的实现，适合大量静态或半静态实例的高效绘制。
- IndirectInstancer：基于间接绘制的实现，支持更复杂的动态更新与批处理策略。
- 两者均继承自 BaseInstancer，共享实例管理与状态机能力。

章节来源
- [InstancedInstancer.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/instancing/InstancedInstancer.java)
- [IndirectInstancer.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/indirect/IndirectInstancer.java)

## 依赖关系分析
- InstancerProvider 与 InstancerProviderImpl：前者定义工厂接口，后者委托 EngineImpl 获取具体 Instancer。
- Instancer 与 AbstractInstancer/BaseInstancer：接口与抽象基类分离，BaseInstancer 提供通用实现，具体 Instancer 扩展 GPU 相关逻辑。
- Instance 与 InstanceHandle：Instance 仅暴露高层操作，实际状态由 InstanceHandle 管理。
- InstanceType 与 InstanceWriter：类型元数据与写入器解耦，便于自定义布局与序列化。

```mermaid
graph LR
Provider["InstancerProvider"] --> ProviderImpl["InstancerProviderImpl"]
ProviderImpl --> Engine["EngineImpl"]
Engine --> DM["DrawManager"]
DM --> Instancer["Instancer<I>"]
Instancer --> Abstract["AbstractInstancer<I>"]
Abstract --> Base["BaseInstancer<I>"]
Base --> ImplA["InstancedInstancer<I>"]
Base --> ImplB["IndirectInstancer<I>"]
Instance["Instance"] --> Handle["InstanceHandle"]
Type["InstanceType<I>"] --> Writer["InstanceWriter<I>"]
```

图表来源
- [InstancerProvider.java:1-49](file://common/src/api/java/dev/engine_room/flywheel/api/instance/InstancerProvider.java#L1-L49)
- [InstancerProviderImpl.java:1-16](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/InstancerProviderImpl.java#L1-L16)
- [Instancer.java:1-58](file://common/src/api/java/dev/engine_room/flywheel/api/instance/Instancer.java#L1-L58)
- [AbstractInstancer.java:1-40](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/AbstractInstancer.java#L1-L40)
- [BaseInstancer.java:1-176](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/BaseInstancer.java#L1-L176)
- [InstancedInstancer.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/instancing/InstancedInstancer.java)
- [IndirectInstancer.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/indirect/IndirectInstancer.java)
- [Instance.java:1-20](file://common/src/api/java/dev/engine_room/flywheel/api/instance/Instance.java#L1-L20)
- [InstanceHandle.java:1-15](file://common/src/api/java/dev/engine_room/flywheel/api/instance/InstanceHandle.java#L1-L15)
- [InstanceType.java:1-63](file://common/src/api/java/dev/engine_room/flywheel/api/instance/InstanceType.java#L1-L63)
- [InstanceWriter.java:1-12](file://common/src/api/java/dev/engine_room/flywheel/api/instance/InstanceWriter.java#L1-L12)

章节来源
- [InstancerProvider.java:1-49](file://common/src/api/java/dev/engine_room/flywheel/api/instance/InstancerProvider.java#L1-L49)
- [InstancerProviderImpl.java:1-16](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/InstancerProviderImpl.java#L1-L16)
- [Instancer.java:1-58](file://common/src/api/java/dev/engine_room/flywheel/api/instance/Instancer.java#L1-L58)
- [AbstractInstancer.java:1-40](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/AbstractInstancer.java#L1-L40)
- [BaseInstancer.java:1-176](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/BaseInstancer.java#L1-L176)
- [Instance.java:1-20](file://common/src/api/java/dev/engine_room/flywheel/api/instance/Instance.java#L1-L20)
- [InstanceHandle.java:1-15](file://common/src/api/java/dev/engine_room/flywheel/api/instance/InstanceHandle.java#L1-L15)
- [InstanceType.java:1-63](file://common/src/api/java/dev/engine_room/flywheel/api/instance/InstanceType.java#L1-L63)
- [InstanceWriter.java:1-12](file://common/src/api/java/dev/engine_room/flywheel/api/instance/InstanceWriter.java#L1-L12)

## 性能考量
- 批量创建：优先使用 createInstances(I[]) 以减少循环与对象分配开销。
- 变更标记：仅在必要时调用 setChanged()，避免频繁刷新导致带宽浪费。
- 可见性控制：通过 setVisible(false) 隐藏实例，可减少绘制与剔除计算。
- 渲染顺序：合理设置 bias，减少不必要的重绘与覆盖。
- 内存布局：InstanceType.layout 应紧凑对齐，减少 GPU 内存占用与传输成本。
- 并行更新：利用 parallelUpdate() 在后台线程进行数据准备，降低主线程压力。

## 故障排查指南
- 实例未被更新：确认调用了 setChanged()，且 index 有效；检查 changed 位集是否被正确设置。
- 实例消失或崩溃：检查 setDeleted() 是否过早调用；确认 stealInstance() 未对已删除实例进行操作。
- 可见性异常：setVisible(false) 会进入 Hidden 状态，需再次 setVisible(true) 才能恢复。
- 越界写入：InstanceWriter.write 必须严格遵循 layout 定义的字节范围，否则会导致未定义行为。
- 渲染顺序问题：调整 bias 值，确保期望的绘制顺序。

章节来源
- [InstanceHandleImpl.java:1-96](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/InstanceHandleImpl.java#L1-L96)
- [BaseInstancer.java:1-176](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/BaseInstancer.java#L1-L176)
- [InstanceType.java:1-63](file://common/src/api/java/dev/engine_room/flywheel/api/instance/InstanceType.java#L1-L63)
- [InstanceWriter.java:1-12](file://common/src/api/java/dev/engine_room/flywheel/api/instance/InstanceWriter.java#L1-L12)

## 结论
Flywheel 的实例系统通过清晰的 API 分层与稳健的后端实现，提供了高效的实例化管理能力。InstanceHandle 的状态机确保了生命周期的一致性；Instancer 的批量操作与窃取机制提升了灵活性；InstanceType 与 InstanceWriter 解耦了数据布局与序列化，便于高性能 GPU 传输。合理使用这些接口与实现，可在大规模实例场景中取得优异的渲染性能与可维护性。

## 附录：常见用法示例与最佳实践
- 获取 Instancer：通过 InstancerProvider.instancer(type, model, bias) 获取，并在每帧重新获取以保证一致性。
- 创建实例：调用 Instancer.createInstance() 或批量 createInstances(arr)。
- 更新实例：修改实例数据后调用 setChanged()；如需隐藏则 setVisible(false)，需要时再 setVisible(true)。
- 销毁实例：调用 setDeleted() 释放引用；避免对已删除实例进行操作。
- 跨实例器迁移：使用 stealInstance(instance) 将实例从一个 Instancer 迁移到另一个，注意目标与源的类型兼容性。
- 数据写入：实现 InstanceType.writer() 将 Java 对象写入到 ptr 指向的连续内存，严格遵守 layout 字节范围。
- 渲染顺序：根据需求设置 bias，确保正确的绘制次序。

章节来源
- [InstancerProvider.java:1-49](file://common/src/api/java/dev/engine_room/flywheel/api/instance/InstancerProvider.java#L1-L49)
- [Instancer.java:1-58](file://common/src/api/java/dev/engine_room/flywheel/api/instance/Instancer.java#L1-L58)
- [Instance.java:1-20](file://common/src/api/java/dev/engine_room/flywheel/api/instance/Instance.java#L1-L20)
- [InstanceHandle.java:1-15](file://common/src/api/java/dev/engine_room/flywheel/api/instance/InstanceHandle.java#L1-L15)
- [InstanceType.java:1-63](file://common/src/api/java/dev/engine_room/flywheel/api/instance/InstanceType.java#L1-L63)
- [InstanceWriter.java:1-12](file://common/src/api/java/dev/engine_room/flywheel/api/instance/InstanceWriter.java#L1-L12)