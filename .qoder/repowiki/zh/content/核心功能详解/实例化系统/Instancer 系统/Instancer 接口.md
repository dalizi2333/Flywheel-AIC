# Instancer 接口

<cite>
**本文引用的文件**   
- [Instancer.java](file://common/src/api/java/dev/engine_room/flywheel/api/instance/Instancer.java)
- [Instance.java](file://common/src/api/java/dev/engine_room/flywheel/api/instance/Instance.java)
- [InstanceHandle.java](file://common/src/api/java/dev/engine_room/flywheel/api/instance/InstanceHandle.java)
- [InstancerProvider.java](file://common/src/api/java/dev/engine_room/flywheel/api/instance/InstancerProvider.java)
- [InstanceType.java](file://common/src/api/java/dev/engine_room/flywheel/api/instance/InstanceType.java)
- [InstanceWriter.java](file://common/src/api/java/dev/engine_room/flywheel/api/instance/InstanceWriter.java)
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
10. [附录：使用示例与最佳实践](#附录使用示例与最佳实践)

## 简介
本文件围绕 Instancer 接口进行系统化文档化，重点解释其设计理念、核心方法（createInstance、createInstances、stealInstance）以及泛型参数 I 的作用与约束。同时阐述 Instance 对象的生命周期管理（自动持久化、跨帧状态保持）、与底层 GPU 缓冲的更新机制，并提供使用建议、性能优化策略与常见陷阱规避。

## 项目结构
Instancer 属于 Flywheel API 的实例系统，位于 common/src/api/.../instance 包；具体实现位于 backend 模块中，负责将 Java 侧的实例数据高效写入 GPU 缓冲并参与渲染管线。

```mermaid
graph TB
subgraph "API 层"
A["Instancer<I>"]
B["Instance"]
C["InstanceHandle"]
D["InstancerProvider"]
E["InstanceType<I>"]
F["InstanceWriter<I>"]
end
subgraph "后端实现"
G["AbstractInstancer<I>"]
H["BaseInstancer<I>"]
I["InstanceHandleImpl<I>"]
J["InstancedInstancer<I>"]
end
A --> B
A --> C
D --> A
E --> F
G --> A
H --> G
I --> C
J --> H
```

图表来源
- [Instancer.java:1-58](file://common/src/api/java/dev/engine_room/flywheel/api/instance/Instancer.java#L1-L58)
- [Instance.java:1-20](file://common/src/api/java/dev/engine_room/flywheel/api/instance/Instance.java#L1-L20)
- [InstanceHandle.java:1-15](file://common/src/api/java/dev/engine_room/flywheel/api/instance/InstanceHandle.java#L1-L15)
- [InstancerProvider.java:1-49](file://common/src/api/java/dev/engine_room/flywheel/api/instance/InstancerProvider.java#L1-L49)
- [InstanceType.java:1-63](file://common/src/api/java/dev/engine_room/flywheel/api/instance/InstanceType.java#L1-L63)
- [InstanceWriter.java:1-12](file://common/src/api/java/dev/engine_room/flywheel/api/instance/InstanceWriter.java#L1-L12)
- [AbstractInstancer.java:1-40](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/AbstractInstancer.java#L1-L40)
- [BaseInstancer.java:1-176](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/BaseInstancer.java#L1-L176)
- [InstanceHandleImpl.java:1-96](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/InstanceHandleImpl.java#L1-L96)
- [InstancedInstancer.java:1-190](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/instancing/InstancedInstancer.java#L1-L190)

章节来源
- [Instancer.java:1-58](file://common/src/api/java/dev/engine_room/flywheel/api/instance/Instancer.java#L1-L58)
- [InstancerProvider.java:1-49](file://common/src/api/java/dev/engine_room/flywheel/api/instance/InstancerProvider.java#L1-L49)

## 核心组件
- Instancer<I>：实例创建与管理入口，提供 createInstance()、createInstances(I[])、stealInstance(I) 三个关键方法。
- Instance：表示一个可被实例化的模型副本，暴露类型、句柄及 setChanged/delete/setVisible 等生命周期操作。
- InstanceHandle：对实例状态的细粒度控制（变更标记、删除、可见性）。
- InstanceType<I>：描述实例类型的元数据（布局、写入器、着色器），用于将 Java 对象序列化为 GPU 内存。
- InstanceWriter<I>：将实例对象按布局写入连续内存。
- AbstractInstancer/I BaseInstancer/I：抽象基类与通用实现，维护实例集合、变更位集、删除位集，处理 stealInstance 等逻辑。
- InstanceHandleImpl<I>：句柄的状态机（活跃/隐藏/已删除），驱动可见性与重创建流程。
- InstancedInstancer<I>：基于顶点数组缓冲的动态更新实现，支持增量更新与批量绘制。

章节来源
- [Instancer.java:1-58](file://common/src/api/java/dev/engine_room/flywheel/api/instance/Instancer.java#L1-L58)
- [Instance.java:1-20](file://common/src/api/java/dev/engine_room/flywheel/api/instance/Instance.java#L1-L20)
- [InstanceHandle.java:1-15](file://common/src/api/java/dev/engine_room/flywheel/api/instance/InstanceHandle.java#L1-L15)
- [InstanceType.java:1-63](file://common/src/api/java/dev/engine_room/flywheel/api/instance/InstanceType.java#L1-L63)
- [InstanceWriter.java:1-12](file://common/src/api/java/dev/engine_room/flywheel/api/instance/InstanceWriter.java#L1-L12)
- [AbstractInstancer.java:1-40](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/AbstractInstancer.java#L1-L40)
- [BaseInstancer.java:1-176](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/BaseInstancer.java#L1-L176)
- [InstanceHandleImpl.java:1-96](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/InstanceHandleImpl.java#L1-L96)
- [InstancedInstancer.java:1-190](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/instancing/InstancedInstancer.java#L1-L190)

## 架构总览
Instancer 通过 InstancerProvider 获取，配合 InstanceType 定义的数据布局与写入器，将 Java 实例高效写入 GPU 缓冲。BaseInstancer 维护实例列表与位图（变更/删除），InstancedInstancer 负责将变更增量上传至 VBO，并在每帧生成绘制命令。

```mermaid
classDiagram
class Instancer~I extends Instance~ {
+createInstance() I
+createInstances(arr) void
+stealInstance(instance) void
}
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
class InstancerProvider {
+instancer(type, model, bias) Instancer
}
class InstanceType~I extends Instance~ {
+create(handle) I
+layout() Layout
+writer() InstanceWriter
+vertexShader() ResourceLocation
+cullShader() ResourceLocation
}
class InstanceWriter~I extends Instance~ {
+write(ptr, instance) void
}
class AbstractInstancer~I extends Instance~ {
+revealInstance(handle, instance) State
+instanceCount() int
+parallelUpdate() void
+delete() void
+clear() void
}
class BaseInstancer~I extends Instance~ {
-lock
-instances
-handles
-changed
-deleted
+createInstance() I
+stealInstance(instance) void
+notifyDirty(index) void
+notifyRemoval(index) void
+clear() void
}
class InstanceHandleImpl~I extends InstanceHandle~ {
+state
+index
+setChanged() void
+setDeleted() void
+setVisible(visible) void
+isVisible() boolean
}
class InstancedInstancer~I extends Instance~ {
-instanceStride
-writer
-vbo
-draws
+updateBuffer() void
+parallelUpdate() void
+delete() void
+bind(buffer) void
}
Instancer <|.. AbstractInstancer
AbstractInstancer <|-- BaseInstancer
BaseInstancer <|-- InstancedInstancer
InstancerProvider --> Instancer
InstanceType --> InstanceWriter
BaseInstancer --> InstanceHandleImpl
InstancedInstancer --> InstanceWriter
```

图表来源
- [Instancer.java:1-58](file://common/src/api/java/dev/engine_room/flywheel/api/instance/Instancer.java#L1-L58)
- [Instance.java:1-20](file://common/src/api/java/dev/engine_room/flywheel/api/instance/Instance.java#L1-L20)
- [InstanceHandle.java:1-15](file://common/src/api/java/dev/engine_room/flywheel/api/instance/InstanceHandle.java#L1-L15)
- [InstancerProvider.java:1-49](file://common/src/api/java/dev/engine_room/flywheel/api/instance/InstancerProvider.java#L1-L49)
- [InstanceType.java:1-63](file://common/src/api/java/dev/engine_room/flywheel/api/instance/InstanceType.java#L1-L63)
- [InstanceWriter.java:1-12](file://common/src/api/java/dev/engine_room/flywheel/api/instance/InstanceWriter.java#L1-L12)
- [AbstractInstancer.java:1-40](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/AbstractInstancer.java#L1-L40)
- [BaseInstancer.java:1-176](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/BaseInstancer.java#L1-L176)
- [InstanceHandleImpl.java:1-96](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/InstanceHandleImpl.java#L1-L96)
- [InstancedInstancer.java:1-190](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/instancing/InstancedInstancer.java#L1-L190)

## 详细组件分析

### Instancer 接口设计要点
- 设计理念：以“实例”为中心，将大量相同模型的副本视为一组可批量绘制的对象，强调低开销创建、自动持久化与跨帧状态保持。
- 泛型参数 I：限定为 Instance 的子类型，确保每个实例具备统一的类型、句柄与生命周期能力。
- 方法职责：
  - createInstance()：返回一个新实例，内部由 InstanceType.create 构造，并通过句柄绑定到当前 Instancer。
  - createInstances(I[])：批量填充数组，默认实现循环调用 createInstance，便于减少重复分配与调用开销。
  - stealInstance(I)：在不同 Instancer 之间转移实例所有权，避免复制，提升性能；对已归属本 Instancer 或为 null 的实例无操作，对由不同后端创建的实例行为未定义（undefined）。

章节来源
- [Instancer.java:1-58](file://common/src/api/java/dev/engine_room/flywheel/api/instance/Instancer.java#L1-L58)
- [Instance.java:1-20](file://common/src/api/java/dev/engine_room/flywheel/api/instance/Instance.java#L1-L20)

### Instance 与 InstanceHandle 生命周期
- Instance：持有 type() 与 handle()，并提供便捷方法 setChanged()/delete()/setVisible()，实际委托给句柄。
- InstanceHandle：封装状态机（活跃/隐藏/已删除），支持：
  - setChanged：通知底层变更，触发增量更新。
  - setDeleted：标记删除，句柄进入 Deleted 状态并清理索引。
  - setVisible：切换可见性，隐藏时转为 Hidden 状态，再次可见时通过 recreate 恢复。
- 跨帧持久化：实例属性在创建后持久存在，除非显式 delete 或 setVisible(false)。频繁修改位置等属性会持续标记变更，但不会重建实例本身。

```mermaid
stateDiagram-v2
[*] --> 活跃
活跃 --> 隐藏 : "setVisible(false)"
隐藏 --> 活跃 : "setVisible(true) 且 recreate"
活跃 --> 已删除 : "setDeleted()"
隐藏 --> 已删除 : "setDeleted()"
已删除 --> [*]
```

图表来源
- [InstanceHandleImpl.java:1-96](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/InstanceHandleImpl.java#L1-L96)
- [Instance.java:1-20](file://common/src/api/java/dev/engine_room/flywheel/api/instance/Instance.java#L1-L20)

章节来源
- [Instance.java:1-20](file://common/src/api/java/dev/engine_room/flywheel/api/instance/Instance.java#L1-L20)
- [InstanceHandle.java:1-15](file://common/src/api/java/dev/engine_room/flywheel/api/instance/InstanceHandle.java#L1-L15)
- [InstanceHandleImpl.java:1-96](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/InstanceHandleImpl.java#L1-L96)

### BaseInstancer 与 stealInstance 机制
- 维护实例集合 instances、句柄 handles 与两个位集 changed/deleted，保证并发安全（锁保护关键路径）。
- stealInstance 的核心逻辑：
  - 忽略 null 与已删除实例。
  - 若实例已归本 Instancer，直接返回。
  - 若来自其他 BaseInstancer，从旧实例管理器移除并加入本管理器。
  - 若来自 Hidden 状态，则重建为新的 Hidden 记录以便后续可见性恢复。
- 变更与删除通知：setChanged/notifyDirty 设置 changed 位；setDeleted/notifyRemoval 设置 deleted 位。

```mermaid
flowchart TD
Start(["stealInstance(entry)"]) --> CheckNull{"instance == null?"}
CheckNull --> |是| End(["返回"])
CheckNull --> |否| GetHandle["获取 instance.handle()"]
GetHandle --> CheckType{"handle 是否为本后端实现?"}
CheckType --> |否| End
CheckType --> |是| CheckState{"handle.state 类型"}
CheckState --> |已归属本 Instancer| End
CheckState --> |已删除| End
CheckState --> |Hidden| UpdateHidden["更新 Hidden.recreate 指向本 Instancer"]
CheckState --> |其他 BaseInstancer| RemoveOld["从旧 Instancer 移除"]
RemoveOld --> AddNew["加入本 Instancer 并更新 index"]
UpdateHidden --> End
AddNew --> End
```

图表来源
- [BaseInstancer.java:1-176](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/BaseInstancer.java#L1-L176)
- [InstanceHandleImpl.java:1-96](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/InstanceHandleImpl.java#L1-L96)

章节来源
- [BaseInstancer.java:1-176](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/BaseInstancer.java#L1-L176)

### InstancedInstancer 的缓冲更新与绘制
- 初始化：按需创建 VBO（动态绘制）。
- updateBuffer：
  - 若无变更或未初始化，直接返回。
  - 容量不足时扩容并重写全部数据；否则仅增量上传变更区间。
  - 使用 InstanceWriter 按 layout.stride 写入连续内存。
- parallelUpdate：
  - 处理删除位集，压缩实例数组，移动存活元素并更新句柄索引。
  - 清空 deleted 位集，裁剪尾部无效范围。
- 绘制：收集 InstancedDraw 并在渲染阶段绑定 VBO。

```mermaid
sequenceDiagram
participant App as "应用代码"
participant Inst as "InstancedInstancer"
participant Writer as "InstanceWriter"
participant GPU as "GPU VBO"
App->>Inst : createInstance()
Inst-->>App : I instance
App->>Inst : 修改 instance 属性
App->>Inst : instance.setChanged()
Inst->>Inst : changed.set(index)
App->>Inst : updateBuffer()
alt 需要扩容
Inst->>Inst : writeAll(temp)
Inst->>GPU : upload(temp)
else 增量更新
Inst->>Writer : write(ptr, instance) 多次
Inst->>GPU : uploadSpan(start, temp)
end
Inst->>Inst : changed.clear()
```

图表来源
- [InstancedInstancer.java:1-190](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/instancing/InstancedInstancer.java#L1-L190)
- [InstanceWriter.java:1-12](file://common/src/api/java/dev/engine_room/flywheel/api/instance/InstanceWriter.java#L1-L12)

章节来源
- [InstancedInstancer.java:1-190](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/instancing/InstancedInstancer.java#L1-L190)

### InstancerProvider 与渲染顺序
- 通过 instancer(type, model, bias) 获取特定类型的 Instancer，同一帧内相同参数返回同一实例。
- 不建议跨帧缓存 Instancer；每次需要时应重新获取。
- 渲染顺序：
  - Mesh 顺序：Model 中的 Mesh 按声明顺序渲染。
  - Bias 顺序：不同 Instancer 间按 bias 升序渲染，可用于叠加效果或遮罩。

章节来源
- [InstancerProvider.java:1-49](file://common/src/api/java/dev/engine_room/flywheel/api/instance/InstancerProvider.java#L1-L49)

## 依赖关系分析
- Instancer 依赖 Instance 与 InstanceHandle，用于统一实例生命周期。
- BaseInstancer 依赖 AbstractInstancer 提供的公共字段与抽象方法，并实现 stealInstance、通知机制等。
- InstancedInstancer 依赖 InstanceWriter 与 GPU 缓冲，负责数据序列化与上传。
- InstanceType 提供布局与写入器，决定 GPU 内存结构与着色器输入。

```mermaid
graph LR
Instancer --> Instance
Instancer --> InstanceHandle
BaseInstancer --> AbstractInstancer
InstancedInstancer --> BaseInstancer
InstancedInstancer --> InstanceWriter
InstanceType --> InstanceWriter
```

图表来源
- [Instancer.java:1-58](file://common/src/api/java/dev/engine_room/flywheel/api/instance/Instancer.java#L1-L58)
- [Instance.java:1-20](file://common/src/api/java/dev/engine_room/flywheel/api/instance/Instance.java#L1-L20)
- [InstanceHandle.java:1-15](file://common/src/api/java/dev/engine_room/flywheel/api/instance/InstanceHandle.java#L1-L15)
- [AbstractInstancer.java:1-40](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/AbstractInstancer.java#L1-L40)
- [BaseInstancer.java:1-176](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/BaseInstancer.java#L1-L176)
- [InstancedInstancer.java:1-190](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/instancing/InstancedInstancer.java#L1-L190)
- [InstanceType.java:1-63](file://common/src/api/java/dev/engine_room/flywheel/api/instance/InstanceType.java#L1-L63)
- [InstanceWriter.java:1-12](file://common/src/api/java/dev/engine_room/flywheel/api/instance/InstanceWriter.java#L1-L12)

章节来源
- [Instancer.java:1-58](file://common/src/api/java/dev/engine_room/flywheel/api/instance/Instancer.java#L1-L58)
- [BaseInstancer.java:1-176](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/BaseInstancer.java#L1-L176)
- [InstancedInstancer.java:1-190](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/instancing/InstancedInstancer.java#L1-L190)

## 性能考量
- 批量创建：优先使用 createInstances(I[]) 以减少循环与分配开销。
- 增量更新：仅在必要时调用 setChanged()，利用 changed 位集进行最小化上传。
- 删除合并：集中调用 setDeleted()，随后在 parallelUpdate() 中一次性压缩数组，避免频繁重排。
- 可见性切换：setVisible(false) 可将实例隐藏而不销毁，适合复用场景；setVisible(true) 通过 recreate 恢复，避免重建成本。
- 缓冲扩容：InstancedInstancer 采用指数增长策略，减少频繁扩容带来的拷贝开销。
- 渲染顺序：合理设置 bias，减少不必要的覆盖与混合计算。

[本节为通用指导，不直接分析具体文件]

## 故障排查指南
- 现象：实例未显示或闪烁
  - 检查是否调用了 setChanged() 或 updateBuffer()，确认 changed 位集已清除。
  - 确认 setVisible(true) 能正确触发 recreate，且 recreate 指向正确的 Instancer。
- 现象：内存泄漏或资源未释放
  - 确保 delete() 被调用，VBO 与相关资源被释放。
  - clear() 仅清理本 Instancer 拥有的句柄，避免误删被 steal 的实例。
- 现象：stealInstance 无效
  - 确认传入实例非 null、非已删除，且来自同一后端实现。
  - 若来自 Hidden 状态，需确保 recreate 配置正确。

章节来源
- [BaseInstancer.java:1-176](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/BaseInstancer.java#L1-L176)
- [InstanceHandleImpl.java:1-96](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/InstanceHandleImpl.java#L1-L96)
- [InstancedInstancer.java:1-190](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/instancing/InstancedInstancer.java#L1-L190)

## 结论
Instancer 接口以简洁的 API 提供了高性能的实例管理能力，结合 InstanceType 与 InstanceWriter 实现了高效的 GPU 数据传输。BaseInstancer 与 InstancedInstancer 共同构建了稳定、可扩展的实例生命周期与渲染管线。合理使用 createInstances、setChanged、stealInstance 等方法，可在大规模实例场景中取得显著性能收益。

[本节为总结，不直接分析具体文件]

## 附录：使用示例与最佳实践
- 获取 Instancer：通过 InstancerProvider.instancer(type, model, bias) 获取。
- 创建实例：调用 createInstance() 或 createInstances(arr) 批量创建。
- 更新实例：修改属性后调用 setChanged()，并在每帧调用 updateBuffer()。
- 删除实例：调用 setDeleted()，并在 parallelUpdate() 中清理。
- 可见性控制：setVisible(false) 隐藏，setVisible(true) 恢复。
- 实例转移：使用 stealInstance(otherInstance) 在不同 Instancer 间转移。
- 避免陷阱：
  - 不要跨帧缓存 Instancer。
  - 不要在 stealInstance 中使用 null 或已删除实例。
  - 确保 InstanceType.layout 与 writer 一致，避免越界写入。

章节来源
- [InstancerProvider.java:1-49](file://common/src/api/java/dev/engine_room/flywheel/api/instance/InstancerProvider.java#L1-L49)
- [Instancer.java:1-58](file://common/src/api/java/dev/engine_room/flywheel/api/instance/Instancer.java#L1-L58)
- [InstanceType.java:1-63](file://common/src/api/java/dev/engine_room/flywheel/api/instance/InstanceType.java#L1-L63)
- [InstanceWriter.java:1-12](file://common/src/api/java/dev/engine_room/flywheel/api/instance/InstanceWriter.java#L1-L12)
- [InstancedInstancer.java:1-190](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/instancing/InstancedInstancer.java#L1-L190)