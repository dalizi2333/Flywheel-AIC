# Instancer 系统

<cite>
**本文引用的文件**
- [Instancer.java](file://common/src/api/java/dev/engine_room/flywheel/api/instance/Instancer.java)
- [InstancerProvider.java](file://common/src/api/java/dev/engine_room/flywheel/api/instance/InstancerProvider.java)
- [Instance.java](file://common/src/api/java/dev/engine_room/flywheel/api/instance/Instance.java)
- [InstanceType.java](file://common/src/api/java/dev/engine_room/flywheel/api/instance/InstanceType.java)
- [AbstractInstancer.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/AbstractInstancer.java)
- [BaseInstancer.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/BaseInstancer.java)
- [InstanceHandleImpl.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/InstanceHandleImpl.java)
- [InstancerKey.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/InstancerKey.java)
- [InstancerProviderImpl.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/InstancerProviderImpl.java)
- [CpuArena.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/CpuArena.java)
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
10. [附录：自定义 Instancer 实现示例](#附录自定义-instancer-实现示例)

## 简介
本文件系统性阐述 Flywheel 中的 Instancer 子系统，涵盖实例的创建、更新与销毁流程；解释 InstancerProvider 的工厂模式与实例化策略；解析 BaseInstancer 抽象基类的通用能力；并深入说明 CpuArena 的内存管理机制（缓冲区分配、扩容与释放）。文档同时提供实现自定义 Instancer 的步骤与最佳实践，帮助开发者高效管理大量实例的内存使用。

## 项目结构
Instancer 系统由 API 层与后端引擎层共同组成：
- API 层定义接口契约：Instancer、InstancerProvider、Instance、InstanceType。
- 后端引擎层提供具体实现：AbstractInstancer、BaseInstancer、InstanceHandleImpl、InstancerKey、InstancerProviderImpl，以及内存管理 CpuArena。

```mermaid
graph TB
subgraph "API 层"
A["Instancer 接口"]
B["InstancerProvider 接口"]
C["Instance 接口"]
D["InstanceType 接口"]
end
subgraph "后端引擎层"
E["AbstractInstancer 抽象类"]
F["BaseInstancer 抽象类"]
G["InstanceHandleImpl 句柄实现"]
H["InstancerKey 键记录"]
I["InstancerProviderImpl 提供者实现"]
J["CpuArena CPU 内存池"]
end
A --> E
B --> I
C --> G
D --> E
E --> F
F --> G
I --> H
F --> J
```

图表来源
- [Instancer.java:1-58](file://common/src/api/java/dev/engine_room/flywheel/api/instance/Instancer.java#L1-L58)
- [InstancerProvider.java:1-49](file://common/src/api/java/dev/engine_room/flywheel/api/instance/InstancerProvider.java#L1-L49)
- [Instance.java:1-20](file://common/src/api/java/dev/engine_room/flywheel/api/instance/Instance.java#L1-L20)
- [InstanceType.java:1-63](file://common/src/api/java/dev/engine_room/flywheel/api/instance/InstanceType.java#L1-L63)
- [AbstractInstancer.java:1-40](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/AbstractInstancer.java#L1-L40)
- [BaseInstancer.java:1-176](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/BaseInstancer.java#L1-L176)
- [InstanceHandleImpl.java:1-96](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/InstanceHandleImpl.java#L1-L96)
- [InstancerKey.java:1-10](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/InstancerKey.java#L1-L10)
- [InstancerProviderImpl.java:1-16](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/InstancerProviderImpl.java#L1-L16)
- [CpuArena.java:1-31](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/CpuArena.java#L1-L31)

章节来源
- [Instancer.java:1-58](file://common/src/api/java/dev/engine_room/flywheel/api/instance/Instancer.java#L1-L58)
- [InstancerProvider.java:1-49](file://common/src/api/java/dev/engine_room/flywheel/api/instance/InstancerProvider.java#L1-L49)
- [AbstractInstancer.java:1-40](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/AbstractInstancer.java#L1-L40)
- [BaseInstancer.java:1-176](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/BaseInstancer.java#L1-L176)
- [InstanceHandleImpl.java:1-96](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/InstanceHandleImpl.java#L1-L96)
- [InstancerKey.java:1-10](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/InstancerKey.java#L1-L10)
- [InstancerProviderImpl.java:1-16](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/InstancerProviderImpl.java#L1-L16)
- [CpuArena.java:1-31](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/CpuArena.java#L1-L31)

## 核心组件
- Instancer：定义实例生命周期操作（创建、批量创建、跨实例器“窃取”以复用对象），是用户与实例模型交互的核心入口。
- InstancerProvider：工厂接口，按 InstanceType、Model 和渲染偏置 bias 获取 Instancer；同一帧相同参数返回同一实例，跨帧需重新获取。
- Instance：实例数据对象的统一接口，提供 setChanged/delete/setVisible 等便捷方法，内部委托给句柄。
- InstanceType：描述实例类型的元数据（布局 Layout、写入器 Writer、顶点着色器、剔除着色器），决定 GPU 可见字段与内存排布。
- AbstractInstancer：抽象基类，持有类型信息、环境、重建策略，并声明子类必须实现的 revealInstance、instanceCount、parallelUpdate、delete、clear 等方法。
- BaseInstancer：通用实现，维护实例数组与句柄列表，处理变更标记、删除标记、可见性切换、实例“窃取”与清理。
- InstanceHandleImpl：实例句柄，封装状态机（活跃/隐藏/已删除），将 setChanged/setDeleted/setVisible 转发到当前 State。
- InstancerKey：用于唯一标识一个 Instancer（包含 Environment、InstanceType、Model、bias）。
- InstancerProviderImpl：将请求委派给 EngineImpl，结合全局环境获取具体 Instancer。
- CpuArena：CPU 侧连续内存块管理器，支持按元素大小分配、指针计算、扩容与释放。

章节来源
- [Instancer.java:1-58](file://common/src/api/java/dev/engine_room/flywheel/api/instance/Instancer.java#L1-L58)
- [InstancerProvider.java:1-49](file://common/src/api/java/dev/engine_room/flywheel/api/instance/InstancerProvider.java#L1-L49)
- [Instance.java:1-20](file://common/src/api/java/dev/engine_room/flywheel/api/instance/Instance.java#L1-L20)
- [InstanceType.java:1-63](file://common/src/api/java/dev/engine_room/flywheel/api/instance/InstanceType.java#L1-L63)
- [AbstractInstancer.java:1-40](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/AbstractInstancer.java#L1-L40)
- [BaseInstancer.java:1-176](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/BaseInstancer.java#L1-L176)
- [InstanceHandleImpl.java:1-96](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/InstanceHandleImpl.java#L1-L96)
- [InstancerKey.java:1-10](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/InstancerKey.java#L1-L10)
- [InstancerProviderImpl.java:1-16](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/InstancerProviderImpl.java#L1-L16)
- [CpuArena.java:1-31](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/CpuArena.java#L1-L31)

## 架构总览
下图展示从调用 InstancerProvider 到创建/更新/销毁实例的关键路径，以及句柄状态流转与内存分配的关系。

```mermaid
sequenceDiagram
participant App as "应用代码"
participant Provider as "InstancerProvider"
participant Impl as "InstancerProviderImpl"
participant Engine as "EngineImpl(外部)"
participant Instancer as "AbstractInstancer/BaseInstancer"
participant Handle as "InstanceHandleImpl"
participant Arena as "CpuArena(内存)"
App->>Provider : instancer(type, model, bias)
Provider->>Impl : instancer(...)
Impl->>Engine : instancer(GlobalEnvironment, type, model, bias)
Engine-->>Impl : Instancer
Impl-->>App : Instancer
App->>Instancer : createInstance()
Instancer->>Handle : new InstanceHandleImpl(state=this)
Instancer->>Instancer : type.create(handle)
Instancer->>Instancer : addLocked(instance, handle)
Instancer-->>App : Instance
App->>Handle : setChanged()/setDeleted()/setVisible(visible)
Handle->>Handle : state.setChanged/setDeleted/setVisible(index,...)
alt visible=true
Handle->>Instancer : revealInstance(handle, instance)
Instancer->>Instancer : addLocked(...)
else visible=false
Instancer->>Instancer : notifyRemoval(index)
end
App->>Instancer : stealInstance(otherInstance)
Instancer->>Instancer : 校验所有权/删除状态/隐藏重建
Instancer->>Instancer : 移除旧实例器索引/加入新实例器
Instancer-->>App : 完成转移
Note over Arena : 实例数据写入时通过 InstanceType.writer 写入连续内存<br/>底层可基于 CpuArena 进行缓冲与扩容
```

图表来源
- [InstancerProvider.java:1-49](file://common/src/api/java/dev/engine_room/flywheel/api/instance/InstancerProvider.java#L1-L49)
- [InstancerProviderImpl.java:1-16](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/InstancerProviderImpl.java#L1-L16)
- [AbstractInstancer.java:1-40](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/AbstractInstancer.java#L1-L40)
- [BaseInstancer.java:1-176](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/BaseInstancer.java#L1-L176)
- [InstanceHandleImpl.java:1-96](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/InstanceHandleImpl.java#L1-L96)
- [InstanceType.java:1-63](file://common/src/api/java/dev/engine_room/flywheel/api/instance/InstanceType.java#L1-L63)
- [CpuArena.java:1-31](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/CpuArena.java#L1-L31)

## 详细组件分析

### Instancer 接口与实例生命周期
- 创建：createInstance 返回一个可操作的实例对象；createInstances 批量填充数组。
- 更新：通过 Instance 的 setChanged 或句柄的 setChanged 标记脏位，驱动后续写入与上传。
- 销毁：通过 delete 或 setVisible(false) 进入隐藏/删除状态，避免每帧重算。
- 窃取：stealInstance 允许在不同 Instancer 间迁移实例，减少重复创建与内存分配。

```mermaid
flowchart TD
Start(["调用 createInstance"]) --> NewHandle["创建句柄并绑定状态"]
NewHandle --> CreateData["type.create(handle) 生成实例数据"]
CreateData --> AddList["addLocked 加入实例与句柄列表"]
AddList --> MarkIndex["setIndexChanged 标记变更"]
MarkIndex --> Return(["返回实例"])
UpdatePath["setChanged / setVisible / delete"] --> HandleState["句柄状态机处理"]
HandleState --> |visible=true| Reveal["revealInstance 恢复可见"]
HandleState --> |visible=false| Hide["notifyRemoval 标记删除"]
Hide --> End(["结束"])
Reveal --> End
```

图表来源
- [Instancer.java:1-58](file://common/src/api/java/dev/engine_room/flywheel/api/instance/Instancer.java#L1-L58)
- [Instance.java:1-20](file://common/src/api/java/dev/engine_room/flywheel/api/instance/Instance.java#L1-L20)
- [InstanceHandleImpl.java:1-96](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/InstanceHandleImpl.java#L1-L96)
- [BaseInstancer.java:1-176](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/BaseInstancer.java#L1-L176)

章节来源
- [Instancer.java:1-58](file://common/src/api/java/dev/engine_room/flywheel/api/instance/Instancer.java#L1-L58)
- [Instance.java:1-20](file://common/src/api/java/dev/engine_room/flywheel/api/instance/Instance.java#L1-L20)
- [InstanceHandleImpl.java:1-96](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/InstanceHandleImpl.java#L1-L96)
- [BaseInstancer.java:1-176](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/BaseInstancer.java#L1-L176)

### InstancerProvider 工厂模式与实例化策略
- 工厂职责：根据 InstanceType、Model、bias 返回 Instancer；同帧相同参数返回同一实例，避免重复构建。
- 渲染顺序：同一 Instancer 内实例通常一次绘制；不同 Instancer 之间按 bias 升序渲染，便于叠加效果。
- 线程安全：跨帧不可缓存 Instancer 引用，每次需要时应重新获取。

```mermaid
classDiagram
class InstancerProvider {
+instancer(type, model, bias) Instancer
+instancer(type, model) Instancer
}
class InstancerProviderImpl {
-engine : EngineImpl
+instancer(type, model, bias) Instancer
}
class Instancer {
+createInstance() Instance
+createInstances(arr) void
+stealInstance(instance) void
}
InstancerProvider <|.. InstancerProviderImpl : "实现"
InstancerProvider ..> Instancer : "返回"
```

图表来源
- [InstancerProvider.java:1-49](file://common/src/api/java/dev/engine_room/flywheel/api/instance/InstancerProvider.java#L1-L49)
- [InstancerProviderImpl.java:1-16](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/InstancerProviderImpl.java#L1-L16)
- [Instancer.java:1-58](file://common/src/api/java/dev/engine_room/flywheel/api/instance/Instancer.java#L1-L58)

章节来源
- [InstancerProvider.java:1-49](file://common/src/api/java/dev/engine_room/flywheel/api/instance/InstancerProvider.java#L1-L49)
- [InstancerProviderImpl.java:1-16](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/InstancerProviderImpl.java#L1-L16)

### BaseInstancer 抽象基类与通用功能
- 数据结构：维护 instances、handles、changed、deleted 位集，保证并发安全（锁保护关键区）。
- 状态管理：setChanged/setDeleted/setVisible 委托给句柄状态机；notifyDirty/notifyRemoval 设置变更/删除标记。
- 实例窃取：支持从其他 Instancer 或 Hidden 状态迁移实例，避免重复创建与资源泄漏。
- 清理：clear 仅清空属于自身的句柄与实例，防止误清被窃取的实例。

```mermaid
classDiagram
class AbstractInstancer {
+type : InstanceType
+environment : Environment
+recreate : Recreate
+revealInstance(handle, instance) State
+instanceCount() int
+parallelUpdate() void
+delete() void
+clear() void
}
class BaseInstancer {
-lock : Object
-instances : ArrayList
-handles : ArrayList
-changed : AtomicBitSet
-deleted : AtomicBitSet
+createInstance() Instance
+stealInstance(instance) void
+clear() void
+notifyDirty(index) void
+notifyRemoval(index) void
}
class InstanceHandleImpl {
+state : State
+index : int
+setChanged() void
+setDeleted() void
+setVisible(visible) void
+isVisible() boolean
}
AbstractInstancer <|-- BaseInstancer
BaseInstancer --> InstanceHandleImpl : "管理"
```

图表来源
- [AbstractInstancer.java:1-40](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/AbstractInstancer.java#L1-L40)
- [BaseInstancer.java:1-176](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/BaseInstancer.java#L1-L176)
- [InstanceHandleImpl.java:1-96](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/InstanceHandleImpl.java#L1-L96)

章节来源
- [AbstractInstancer.java:1-40](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/AbstractInstancer.java#L1-L40)
- [BaseInstancer.java:1-176](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/BaseInstancer.java#L1-L176)
- [InstanceHandleImpl.java:1-96](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/InstanceHandleImpl.java#L1-L96)

### InstanceHandleImpl 句柄状态机
- 三种状态：活跃（BaseInstancer）、隐藏（Hidden）、已删除（Deleted）。
- 行为：setChanged 在隐藏/已删除状态下无副作用；setVisible(true) 触发重建并交由对应 Instancer 恢复可见。
- 可见性判断：isVisible 仅当状态为活跃时为真。

```mermaid
stateDiagram-v2
[*] --> 活跃
活跃 --> 隐藏 : setVisible(false)
隐藏 --> 活跃 : setVisible(true) 且重建
活跃 --> 已删除 : setDeleted()
隐藏 --> 已删除 : setDeleted()
已删除 --> 已删除 : setChanged()/setVisible()
```

图表来源
- [InstanceHandleImpl.java:1-96](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/InstanceHandleImpl.java#L1-L96)
- [BaseInstancer.java:1-176](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/BaseInstancer.java#L1-L176)

章节来源
- [InstanceHandleImpl.java:1-96](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/InstanceHandleImpl.java#L1-L96)

### CpuArena 内存管理机制
- 设计目标：为 CPU 侧连续内存提供高效分配、指针计算与按需扩容。
- 关键能力：
  - 构造时按 elementSizeBytes * initialCapacity 分配初始内存块。
  - indexToPointer(i) 快速计算第 i 个元素的起始指针。
  - grow() 将内存块容量翻倍，降低频繁 realloc 开销。
  - delete() 释放底层内存。
- 适用场景：作为 InstanceType.writer 的目标缓冲区，批量写入实例数据，减少 GC 压力与 JNI 调用次数。

```mermaid
flowchart TD
Start(["初始化 CpuArena"]) --> Alloc["分配初始内存块"]
Alloc --> Ready["就绪"]
Ready --> Write["写入元素 i -> indexToPointer(i)"]
Write --> NeedGrow{"容量不足?"}
NeedGrow --> |否| Continue["继续写入"]
NeedGrow --> |是| Grow["grow() 容量翻倍"]
Grow --> Continue
Continue --> End(["释放 delete()"])
```

图表来源
- [CpuArena.java:1-31](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/CpuArena.java#L1-L31)

章节来源
- [CpuArena.java:1-31](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/CpuArena.java#L1-L31)

## 依赖关系分析
- API 与实现解耦：Instancer/InstancerProvider/Instance/InstanceType 定义稳定契约；AbstractInstancer/BaseInstancer/InstanceHandleImpl 提供具体实现。
- 工厂与键：InstancerProviderImpl 通过 InstancerKey 组合 Environment、InstanceType、Model、bias 定位唯一 Instancer。
- 句柄与状态：InstanceHandleImpl 的状态机与 BaseInstancer 的变更/删除标记协同，确保渲染与更新一致性。
- 内存与写入：InstanceType.writer 负责将 Java 实例写入连续内存，可基于 CpuArena 管理底层缓冲。

```mermaid
graph LR
API_I["Instancer 接口"] --> Impl_A["AbstractInstancer"]
API_P["InstancerProvider 接口"] --> Impl_P["InstancerProviderImpl"]
API_In["Instance 接口"] --> Impl_H["InstanceHandleImpl"]
API_T["InstanceType 接口"] --> Impl_A
Impl_P --> Key["InstancerKey"]
Impl_A --> Impl_B["BaseInstancer"]
Impl_B --> Mem["CpuArena"]
```

图表来源
- [Instancer.java:1-58](file://common/src/api/java/dev/engine_room/flywheel/api/instance/Instancer.java#L1-L58)
- [InstancerProvider.java:1-49](file://common/src/api/java/dev/engine_room/flywheel/api/instance/InstancerProvider.java#L1-L49)
- [Instance.java:1-20](file://common/src/api/java/dev/engine_room/flywheel/api/instance/Instance.java#L1-L20)
- [InstanceType.java:1-63](file://common/src/api/java/dev/engine_room/flywheel/api/instance/InstanceType.java#L1-L63)
- [AbstractInstancer.java:1-40](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/AbstractInstancer.java#L1-L40)
- [BaseInstancer.java:1-176](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/BaseInstancer.java#L1-L176)
- [InstanceHandleImpl.java:1-96](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/InstanceHandleImpl.java#L1-L96)
- [InstancerKey.java:1-10](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/InstancerKey.java#L1-L10)
- [InstancerProviderImpl.java:1-16](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/InstancerProviderImpl.java#L1-L16)
- [CpuArena.java:1-31](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/CpuArena.java#L1-L31)

章节来源
- [Instancer.java:1-58](file://common/src/api/java/dev/engine_room/flywheel/api/instance/Instancer.java#L1-L58)
- [InstancerProvider.java:1-49](file://common/src/api/java/dev/engine_room/flywheel/api/instance/InstancerProvider.java#L1-L49)
- [Instance.java:1-20](file://common/src/api/java/dev/engine_room/flywheel/api/instance/Instance.java#L1-L20)
- [InstanceType.java:1-63](file://common/src/api/java/dev/engine_room/flywheel/api/instance/InstanceType.java#L1-L63)
- [AbstractInstancer.java:1-40](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/AbstractInstancer.java#L1-L40)
- [BaseInstancer.java:1-176](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/BaseInstancer.java#L1-L176)
- [InstanceHandleImpl.java:1-96](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/InstanceHandleImpl.java#L1-L96)
- [InstancerKey.java:1-10](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/InstancerKey.java#L1-L10)
- [InstancerProviderImpl.java:1-16](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/InstancerProviderImpl.java#L1-L16)
- [CpuArena.java:1-31](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/CpuArena.java#L1-L31)

## 性能考量
- 批量化创建：优先使用 createInstances 批量填充数组，减少循环与对象分配。
- 变更最小化：仅在必要时调用 setChanged；利用 setVisible(false) 隐藏实例，避免每帧重算。
- 实例复用：通过 stealInstance 在不同 Instancer 间迁移实例，降低创建/销毁成本。
- 内存连续性：InstanceType.writer 应写入连续内存（如 CpuArena），减少 JNI 调用与拷贝。
- 合理 bias：通过 bias 控制渲染顺序，减少不必要的覆盖与重绘。
- 扩容策略：CpuArena 采用倍增扩容，降低频繁 realloc 带来的抖动；预估容量以减少扩容次数。

[本节为通用指导，不直接分析具体文件]

## 故障排查指南
- 句柄无效：若 isVisible 为 false，检查是否调用了 setVisible(false) 或 setDeleted；必要时通过 setVisible(true) 恢复。
- 窃取失败：确认实例未被删除，且来自同一后端；否则行为未定义。
- 清理异常：BaseInstancer.clear 仅清理自身拥有的句柄，避免误清被窃取的实例导致视觉错乱。
- 内存泄漏：确保在不再使用时调用 delete（底层内存释放）；对 CpuArena 调用 delete 释放内存块。
- 渲染顺序问题：调整 bias 值以控制不同 Instancer 之间的绘制顺序。

章节来源
- [InstanceHandleImpl.java:1-96](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/InstanceHandleImpl.java#L1-L96)
- [BaseInstancer.java:1-176](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/BaseInstancer.java#L1-L176)
- [CpuArena.java:1-31](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/CpuArena.java#L1-L31)

## 结论
Instancer 系统通过清晰的 API 与稳健的后端实现，提供了高效的实例化管理能力。BaseInstancer 统一管理实例生命周期与状态，InstanceHandleImpl 以状态机形式简化变更与可见性控制，CpuArena 提供低开销的连续内存管理。借助 InstancerProvider 的工厂模式与 bias 机制，开发者可以灵活地组织渲染顺序与资源复用，从而在高并发与大规模实例场景中保持良好性能。

[本节为总结，不直接分析具体文件]

## 附录：自定义 Instancer 实现示例
以下步骤展示如何实现一个自定义 Instancer，并结合 CpuArena 高效管理内存：

- 定义 InstanceType
  - 实现 layout：定义实例在 GPU 上的字段布局。
  - 实现 writer：将 Java 实例数据写入连续内存（建议使用 CpuArena 作为目标缓冲）。
  - 提供 vertexShader 与 cullShader：定义顶点变换与剔除逻辑。

- 实现 AbstractInstancer
  - 继承 AbstractInstancer，实现 revealInstance、instanceCount、parallelUpdate、delete、clear。
  - 在 revealInstance 中将隐藏实例恢复到活跃状态并加入实例列表。

- 使用 BaseInstancer 或自行实现
  - 若无需特殊逻辑，可直接扩展 BaseInstancer 获得通用的创建/更新/销毁与窃取能力。
  - 如需自定义同步策略或数据结构，可在 AbstractInstancer 基础上实现。

- 内存管理
  - 使用 CpuArena 管理实例数据的连续内存；在 writer 中按 layout 写入。
  - 在不再使用时调用 CpuArena.delete 释放内存。

- 工厂集成
  - 在 InstancerProviderImpl 或上层 EngineImpl 中，根据 InstancerKey 返回对应的 Instancer 实例。
  - 注意同一帧相同参数返回同一实例，跨帧需重新获取。

- 使用建议
  - 批量创建：优先使用 createInstances。
  - 变更优化：仅在必要时标记 setChanged；隐藏时使用 setVisible(false)。
  - 实例复用：通过 stealInstance 迁移实例，减少分配与销毁。

章节来源
- [InstanceType.java:1-63](file://common/src/api/java/dev/engine_room/flywheel/api/instance/InstanceType.java#L1-L63)
- [AbstractInstancer.java:1-40](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/AbstractInstancer.java#L1-L40)
- [BaseInstancer.java:1-176](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/BaseInstancer.java#L1-L176)
- [InstancerProviderImpl.java:1-16](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/InstancerProviderImpl.java#L1-L16)
- [CpuArena.java:1-31](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/CpuArena.java#L1-L31)