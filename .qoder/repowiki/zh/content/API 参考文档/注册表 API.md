# 注册表 API

<cite>
**本文引用的文件**   
- [IdRegistry.java](file://common/src/api/java/dev/engine_room/flywheel/api/registry/IdRegistry.java)
- [IdRegistryImpl.java](file://common/src/main/java/dev/engine_room/flywheel/impl/registry/IdRegistryImpl.java)
- [Backend.java](file://common/src/api/java/dev/engine_room/flywheel/api/backend/Backend.java)
- [FlwApiLink.java](file://common/src/api/java/dev/engine_room/flywheel/api/internal/FlwApiLink.java)
- [FlwApiLinkImpl.java](file://common/src/main/java/dev/engine_room/flywheel/impl/FlwApiLinkImpl.java)
- [SimpleBackend.java](file://common/src/lib/java/dev/engine_room/flywheel/lib/backend/SimpleBackend.java)
- [FlwImpl.java](file://common/src/main/java/dev/engine_room/flywheel/impl/FlwImpl.java)
</cite>

## 目录
1. [简介](#简介)
2. [项目结构](#项目结构)
3. [核心组件](#核心组件)
4. [架构总览](#架构总览)
5. [详细组件分析](#详细组件分析)
6. [依赖关系分析](#依赖关系分析)
7. [性能与线程安全](#性能与线程安全)
8. [故障排查指南](#故障排查指南)
9. [结论](#结论)
10. [附录：自定义注册表示例与最佳实践](#附录自定义注册表示例与最佳实践)

## 简介
本参考文档聚焦 Flywheel 的注册表 API，围绕 IdRegistry 接口及其实现 IdRegistryImpl，系统阐述 ID 的注册、查询、冲突检测与冻结（版本化）机制。文档同时说明线程安全性、性能特征，并提供完整的代码示例路径，帮助开发者快速实现和使用自定义注册表。

## 项目结构
与注册表 API 相关的核心文件分布如下：
- API 层定义：IdRegistry 接口位于 common/src/api/.../registry
- 默认实现：IdRegistryImpl 位于 common/src/main/.../impl/registry
- 使用示例：Backend.REGISTRY 在 Backend 中声明，并在 SimpleBackend 中演示注册流程
- 工厂与生命周期：FlwApiLink.createIdRegistry 提供实例创建；FlwImpl.freezeRegistries 触发全局冻结

```mermaid
graph TB
A["API: IdRegistry<T>"] --> B["实现: IdRegistryImpl<T>"]
C["API: FlwApiLink"] --> D["实现: FlwApiLinkImpl"]
E["API: Backend"] --> F["使用: SimpleBackend.register(...)"]
G["初始化: FlwImpl.freezeRegistries()"] --> H["静态方法: IdRegistryImpl.freezeAll()"]
D --> B
F --> A
G --> H
```

图表来源
- [IdRegistry.java:1-36](file://common/src/api/java/dev/engine_room/flywheel/api/registry/IdRegistry.java#L1-L36)
- [IdRegistryImpl.java:1-121](file://common/src/main/java/dev/engine_room/flywheel/impl/registry/IdRegistryImpl.java#L1-L121)
- [FlwApiLink.java:1-49](file://common/src/api/java/dev/engine_room/flywheel/api/internal/FlwApiLink.java#L1-L49)
- [FlwApiLinkImpl.java:1-91](file://common/src/main/java/dev/engine_room/flywheel/impl/FlwApiLinkImpl.java#L1-L91)
- [Backend.java:1-32](file://common/src/api/java/dev/engine_room/flywheel/api/backend/Backend.java#L1-L32)
- [SimpleBackend.java:70-79](file://common/src/lib/java/dev/engine_room/flywheel/lib/backend/SimpleBackend.java#L70-L79)
- [FlwImpl.java:20-29](file://common/src/main/java/dev/engine_room/flywheel/impl/FlwImpl.java#L20-L29)

章节来源
- [IdRegistry.java:1-36](file://common/src/api/java/dev/engine_room/flywheel/api/registry/IdRegistry.java#L1-L36)
- [IdRegistryImpl.java:1-121](file://common/src/main/java/dev/engine_room/flywheel/impl/registry/IdRegistryImpl.java#L1-L121)
- [Backend.java:1-32](file://common/src/api/java/dev/engine_room/flywheel/api/backend/Backend.java#L1-L32)
- [FlwApiLink.java:1-49](file://common/src/api/java/dev/engine_room/flywheel/api/internal/FlwApiLink.java#L1-L49)
- [FlwApiLinkImpl.java:1-91](file://common/src/main/java/dev/engine_room/flywheel/impl/FlwApiLinkImpl.java#L1-L91)
- [SimpleBackend.java:70-79](file://common/src/lib/java/dev/engine_room/flywheel/lib/backend/SimpleBackend.java#L70-L79)
- [FlwImpl.java:20-29](file://common/src/main/java/dev/engine_room/flywheel/impl/FlwImpl.java#L20-L29)

## 核心组件
- IdRegistry<T>：通用 ID 注册表接口，支持按 ResourceLocation 注册对象、反向查找 ID、获取全部条目以及冻结状态检查。
- IdRegistryImpl<T>：线程安全的默认实现，维护正向映射（ID→对象）和反向映射（对象→ID），提供不可变视图用于遍历。
- FlwApiLink / FlwApiLinkImpl：通过 createIdRegistry() 创建 IdRegistry 实例，解耦 API 与实现。
- Backend.REGISTRY：一个具体的 IdRegistry<Backend> 实例，作为后端注册的统一入口。
- SimpleBackend：展示如何使用 REGISTRY.registerAndGet(...) 完成注册并返回已注册实例。
- FlwImpl.freezeRegistries：调用 IdRegistryImpl.freezeAll() 冻结所有注册表，进入只读阶段。

章节来源
- [IdRegistry.java:1-36](file://common/src/api/java/dev/engine_room/flywheel/api/registry/IdRegistry.java#L1-L36)
- [IdRegistryImpl.java:1-121](file://common/src/main/java/dev/engine_room/flywheel/impl/registry/IdRegistryImpl.java#L1-L121)
- [FlwApiLink.java:1-49](file://common/src/api/java/dev/engine_room/flywheel/api/internal/FlwApiLink.java#L1-L49)
- [FlwApiLinkImpl.java:1-91](file://common/src/main/java/dev/engine_room/flywheel/impl/FlwApiLinkImpl.java#L1-L91)
- [Backend.java:1-32](file://common/src/api/java/dev/engine_room/flywheel/api/backend/Backend.java#L1-L32)
- [SimpleBackend.java:70-79](file://common/src/lib/java/dev/engine_room/flywheel/lib/backend/SimpleBackend.java#L70-L79)
- [FlwImpl.java:20-29](file://common/src/main/java/dev/engine_room/flywheel/impl/FlwImpl.java#L20-L29)

## 架构总览
注册表的生命周期分为“可写阶段”和“冻结阶段”。在可写阶段，模块可以注册新的 ID 与对象；冻结后，注册表变为只读，任何写入尝试都会抛出异常。

```mermaid
sequenceDiagram
participant Mod as "模组/模块"
participant Link as "FlwApiLinkImpl"
participant Reg as "IdRegistryImpl"
participant Freeze as "FlwImpl.freezeRegistries()"
Mod->>Link : createIdRegistry()
Link-->>Mod : IdRegistry 实例
Mod->>Reg : register(id, object)
Note over Mod,Reg : 可写阶段允许注册
Mod->>Reg : registerAndGet(id, object)
Note over Mod,Reg : 便捷注册并返回对象
Freeze->>Reg : freezeAll()
Note over Reg : 进入冻结阶段，禁止后续写入
```

图表来源
- [FlwApiLinkImpl.java:22-26](file://common/src/main/java/dev/engine_room/flywheel/impl/FlwApiLinkImpl.java#L22-L26)
- [IdRegistryImpl.java:38-57](file://common/src/main/java/dev/engine_room/flywheel/impl/registry/IdRegistryImpl.java#L38-L57)
- [FlwImpl.java:25-27](file://common/src/main/java/dev/engine_room/flywheel/impl/FlwImpl.java#L25-L27)

## 详细组件分析

### IdRegistry 接口
- 功能要点
  - register(id, object)：注册 ID 到对象，重复 ID 或对象会触发冲突检测并抛异常。
  - registerAndGet(id, object)：注册并返回对象，便于链式调用。
  - get(id)、getId(object)：正向与反向查找，可能返回空。
  - getOrThrow(id)、getIdOrThrow(object)：找不到时抛异常，适合强一致性场景。
  - getAllIds()、getAll()：返回不可变视图，避免外部修改内部集合。
  - isFrozen()：判断是否处于冻结状态。
- 设计约束
  - @ApiStatus.NonExtendable：接口不可被扩展，确保行为一致。
  - 返回值注解：@Nullable/@UnmodifiableView 明确空值与不可变性语义。

章节来源
- [IdRegistry.java:1-36](file://common/src/api/java/dev/engine_room/flywheel/api/registry/IdRegistry.java#L1-L36)

### IdRegistryImpl 实现
- 数据结构
  - 正向映射：Object2ReferenceMap<ResourceLocation, T>
  - 反向映射：Reference2ObjectMap<T, ResourceLocation>
  - 不可变视图：keysView、valuesView
- 线程安全
  - 两个 Map 均通过 synchronize(...) 包装为线程安全视图。
  - 冻结标志 frozen 由静态方法 freezeAll() 统一设置。
- 冲突检测
  - 重复 ID：put 返回旧值非空则抛异常。
  - 对象重复绑定不同 ID：反向 put 返回旧 ID 非空则抛异常。
- 生命周期
  - 构造时加入 ALL 列表，freezeAll() 遍历冻结所有注册表。
  - iterator() 基于 getAll() 的迭代器，保证遍历一致性。

```mermaid
classDiagram
class IdRegistry~T~ {
+register(id, object) void
+registerAndGet(id, object) S
+get(id) T?
+getId(object) ResourceLocation?
+getOrThrow(id) T
+getIdOrThrow(object) ResourceLocation
+getAllIds() Set~ResourceLocation~
+getAll() Collection~T~
+isFrozen() boolean
}
class IdRegistryImpl~T~ {
-map : Object2ReferenceMap~ResourceLocation,T~
-reverseMap : Reference2ObjectMap~T,ResourceLocation~
-keysView : Set~ResourceLocation~
-valuesView : Collection~T~
-frozen : boolean
+register(id, object) void
+registerAndGet(id, object) S
+get(id) T?
+getId(object) ResourceLocation?
+getOrThrow(id) T
+getIdOrThrow(object) ResourceLocation
+getAllIds() Set~ResourceLocation~
+getAll() Collection~T~
+isFrozen() boolean
+iterator() Iterator~T~
-freeze() void
<<implements>>
}
IdRegistryImpl~T~ ..|> IdRegistry~T~
```

图表来源
- [IdRegistry.java:1-36](file://common/src/api/java/dev/engine_room/flywheel/api/registry/IdRegistry.java#L1-L36)
- [IdRegistryImpl.java:25-121](file://common/src/main/java/dev/engine_room/flywheel/impl/registry/IdRegistryImpl.java#L25-L121)

章节来源
- [IdRegistryImpl.java:1-121](file://common/src/main/java/dev/engine_room/flywheel/impl/registry/IdRegistryImpl.java#L1-L121)

### 注册流程时序（以 Backend 为例）
```mermaid
sequenceDiagram
participant Mod as "模组"
participant Backend as "Backend.REGISTRY"
participant Impl as "IdRegistryImpl"
Mod->>Backend : registerAndGet(id, new SimpleBackend(...))
Backend->>Impl : register(id, object)
Impl-->>Backend : 成功或抛异常
Backend-->>Mod : 返回已注册对象
```

图表来源
- [Backend.java:9](file://common/src/api/java/dev/engine_room/flywheel/api/backend/Backend.java#L9)
- [SimpleBackend.java:70-79](file://common/src/lib/java/dev/engine_room/flywheel/lib/backend/SimpleBackend.java#L70-L79)
- [IdRegistryImpl.java:38-57](file://common/src/main/java/dev/engine_room/flywheel/impl/registry/IdRegistryImpl.java#L38-L57)

章节来源
- [Backend.java:1-32](file://common/src/api/java/dev/engine_room/flywheel/api/backend/Backend.java#L1-L32)
- [SimpleBackend.java:70-79](file://common/src/lib/java/dev/engine_room/flywheel/lib/backend/SimpleBackend.java#L70-L79)
- [IdRegistryImpl.java:38-57](file://common/src/main/java/dev/engine_room/flywheel/impl/registry/IdRegistryImpl.java#L38-L57)

### 冻结与版本管理
- 冻结时机：FlwImpl.freezeRegistries() 调用 IdRegistryImpl.freezeAll()，将所有注册表标记为 frozen=true。
- 冻结后行为：任何 register/getOrThrow 等写入操作将抛出非法状态或参数异常，确保运行时稳定性。
- 版本管理建议：在加载阶段完成后统一冻结，避免运行期变更导致不一致。

```mermaid
flowchart TD
Start(["开始"]) --> CheckFrozen{"是否已冻结?"}
CheckFrozen --> |是| ThrowErr["抛出非法状态异常"]
CheckFrozen --> |否| PutMap["写入正向映射"]
PutMap --> CheckDupId{"ID 是否重复?"}
CheckDupId --> |是| ThrowDupId["抛出参数异常(重复ID)"]
CheckDupId --> |否| PutReverse["写入反向映射"]
PutReverse --> CheckDupObj{"对象是否已绑定其他ID?"}
CheckDupObj --> |是| ThrowDupObj["抛出参数异常(对象重复绑定)"]
CheckDupObj --> |否| Done(["注册成功"])
```

图表来源
- [IdRegistryImpl.java:38-51](file://common/src/main/java/dev/engine_room/flywheel/impl/registry/IdRegistryImpl.java#L38-L51)
- [FlwImpl.java:25-27](file://common/src/main/java/dev/engine_room/flywheel/impl/FlwImpl.java#L25-L27)

章节来源
- [IdRegistryImpl.java:38-51](file://common/src/main/java/dev/engine_room/flywheel/impl/registry/IdRegistryImpl.java#L38-L51)
- [FlwImpl.java:25-27](file://common/src/main/java/dev/engine_room/flywheel/impl/FlwImpl.java#L25-L27)

## 依赖关系分析
- FlwApiLinkImpl 负责创建 IdRegistryImpl 实例，解耦 API 与实现。
- Backend 持有静态 IdRegistry<Backend> 字段，供各后端实现统一注册。
- SimpleBackend 通过 REGISTRY.registerAndGet(...) 完成注册并返回实例。
- FlwImpl 在初始化后期调用 freezeRegistries()，确保所有注册表冻结。

```mermaid
graph LR
FL["FlwApiLinkImpl"] --> IR["IdRegistryImpl"]
BE["Backend.REGISTRY"] --> IR
SB["SimpleBackend.register(...)"] --> BE
FI["FlwImpl.freezeRegistries()"] --> FR["IdRegistryImpl.freezeAll()"]
```

图表来源
- [FlwApiLinkImpl.java:22-26](file://common/src/main/java/dev/engine_room/flywheel/impl/FlwApiLinkImpl.java#L22-L26)
- [Backend.java:9](file://common/src/api/java/dev/engine_room/flywheel/api/backend/Backend.java#L9)
- [SimpleBackend.java:70-79](file://common/src/lib/java/dev/engine_room/flywheel/lib/backend/SimpleBackend.java#L70-L79)
- [FlwImpl.java:25-27](file://common/src/main/java/dev/engine_room/flywheel/impl/FlwImpl.java#L25-L27)

章节来源
- [FlwApiLinkImpl.java:1-91](file://common/src/main/java/dev/engine_room/flywheel/impl/FlwApiLinkImpl.java#L1-L91)
- [Backend.java:1-32](file://common/src/api/java/dev/engine_room/flywheel/api/backend/Backend.java#L1-L32)
- [SimpleBackend.java:70-79](file://common/src/lib/java/dev/engine_room/flywheel/lib/backend/SimpleBackend.java#L70-L79)
- [FlwImpl.java:20-29](file://common/src/main/java/dev/engine_room/flywheel/impl/FlwImpl.java#L20-L29)

## 性能与线程安全
- 线程安全
  - 正向与反向映射均通过 synchronize(...) 包装，保证并发读写安全。
  - 冻结标志由静态方法集中设置，避免竞态条件。
- 性能特点
  - 查找与插入均为 O(1) 平均复杂度（基于哈希映射）。
  - 不可变视图 getAllIds()/getAll() 避免复制数据，仅暴露只读视图。
  - 冻结后写入失败快速返回，减少无效开销。
- 注意事项
  - 在高并发注册场景下，建议在启动阶段批量注册后再冻结，降低锁竞争。
  - 遍历集合时使用 getAll()/getAllIds() 返回的不可变视图，避免并发修改异常。

章节来源
- [IdRegistryImpl.java:28-32](file://common/src/main/java/dev/engine_room/flywheel/impl/registry/IdRegistryImpl.java#L28-L32)
- [IdRegistryImpl.java:90-109](file://common/src/main/java/dev/engine_room/flywheel/impl/registry/IdRegistryImpl.java#L90-L109)
- [IdRegistryImpl.java:111-119](file://common/src/main/java/dev/engine_room/flywheel/impl/registry/IdRegistryImpl.java#L111-L119)

## 故障排查指南
- 常见异常
  - 非法状态异常：在冻结状态下尝试注册。
  - 参数异常：重复 ID 或对象已被其他 ID 绑定。
  - 未找到异常：getOrThrow/getIdOrThrow 找不到对应项。
- 排查步骤
  - 确认是否在冻结前完成所有注册。
  - 检查 ResourceLocation 的唯一性与对象绑定的唯一性。
  - 使用 getAll()/getAllIds() 检查当前注册表内容。
  - 查看日志输出中的异常信息定位具体 ID 或对象。

章节来源
- [IdRegistryImpl.java:38-51](file://common/src/main/java/dev/engine_room/flywheel/impl/registry/IdRegistryImpl.java#L38-L51)
- [IdRegistryImpl.java:71-87](file://common/src/main/java/dev/engine_room/flywheel/impl/registry/IdRegistryImpl.java#L71-L87)

## 结论
IdRegistry 提供了简洁而强大的 ID 注册与管理能力，配合 IdRegistryImpl 的线程安全与冲突检测机制，能够支撑复杂系统的资源管理需求。通过统一的冻结策略，确保运行期的稳定性与一致性。开发者可基于该 API 快速构建可扩展的注册体系，并通过示例路径参考实际用法。

## 附录：自定义注册表示例与最佳实践
- 自定义实现思路
  - 实现 IdRegistry<T> 接口，按需选择数据结构（如数组、树、位图等）。
  - 若需线程安全，可使用同步块或并发容器（如 ConcurrentHashMap）。
  - 提供冻结逻辑，冻结后拒绝写入。
- 使用方式
  - 通过 FlwApiLink.INSTANCE.createIdRegistry() 获取实例。
  - 在模块加载阶段完成注册，随后调用 FlwImpl.freezeRegistries() 冻结。
  - 使用 registerAndGet(...) 简化注册与返回。
- 示例路径
  - 注册示例：[SimpleBackend.java:70-79](file://common/src/lib/java/dev/engine_room/flywheel/lib/backend/SimpleBackend.java#L70-L79)
  - 创建实例：[FlwApiLinkImpl.java:22-26](file://common/src/main/java/dev/engine_room/flywheel/impl/FlwApiLinkImpl.java#L22-L26)
  - 冻结入口：[FlwImpl.java:25-27](file://common/src/main/java/dev/engine_room/flywheel/impl/FlwImpl.java#L25-L27)

章节来源
- [SimpleBackend.java:70-79](file://common/src/lib/java/dev/engine_room/flywheel/lib/backend/SimpleBackend.java#L70-L79)
- [FlwApiLinkImpl.java:22-26](file://common/src/main/java/dev/engine_room/flywheel/impl/FlwApiLinkImpl.java#L22-L26)
- [FlwImpl.java:25-27](file://common/src/main/java/dev/engine_room/flywheel/impl/FlwImpl.java#L25-L27)