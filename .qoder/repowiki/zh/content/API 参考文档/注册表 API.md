# 注册表 API

<cite>
**本文引用的文件**   
- [IdRegistry.java](file://common/src/api/java/dev/engine_room/flywheel/api/registry/IdRegistry.java)
- [IdRegistryImpl.java](file://common/src/main/java/dev/engine_room/flywheel/impl/registry/IdRegistryImpl.java)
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
10. [附录](#附录)

## 简介
本文件面向 Flywheel 的注册表 API，重点围绕 IdRegistry 接口与实现展开，系统性说明标识符管理机制、资源的注册/查找/生命周期管理、ID 分配策略与冲突检测、线程安全与并发访问模型、以及与资源管理系统（自动加载/卸载）的集成方式。同时提供创建自定义资源注册表的实践建议、版本管理与兼容性检查方法，以及查询性能优化要点，并阐述其在 Flywheel 架构中的作用与跨系统交互模式。

## 项目结构
与注册表 API 直接相关的代码位于 common 模块：
- API 层：common/src/api/java/dev/engine_room/flywheel/api/registry/IdRegistry.java
- 实现层：common/src/main/java/dev/engine_room/flywheel/impl/registry/IdRegistryImpl.java

```mermaid
graph TB
subgraph "API 层"
A["IdRegistry.java"]
end
subgraph "实现层"
B["IdRegistryImpl.java"]
end
A --> B
```

图表来源
- [IdRegistry.java](file://common/src/api/java/dev/engine_room/flywheel/api/registry/IdRegistry.java)
- [IdRegistryImpl.java](file://common/src/main/java/dev/engine_room/flywheel/impl/registry/IdRegistryImpl.java)

章节来源
- [IdRegistry.java](file://common/src/api/java/dev/engine_room/flywheel/api/registry/IdRegistry.java)
- [IdRegistryImpl.java](file://common/src/main/java/dev/engine_room/flywheel/impl/registry/IdRegistryImpl.java)

## 核心组件
- IdRegistry（接口）：定义资源标识符的注册、查找、释放等能力，是上层模块与具体注册表实现的契约。
- IdRegistryImpl（实现）：提供具体的 ID 分配策略、冲突检测、查找与释放逻辑，并负责线程安全与并发访问控制。

章节来源
- [IdRegistry.java](file://common/src/api/java/dev/engine_room/flywheel/api/registry/IdRegistry.java)
- [IdRegistryImpl.java](file://common/src/main/java/dev/engine_room/flywheel/impl/registry/IdRegistryImpl.java)

## 架构总览
注册表在 Flywheel 中承担“资源到稳定标识符”的双向映射职责，典型流程包括：
- 资源创建时申请唯一 ID
- 将 ID 与资源实例关联，供渲染管线或调度器使用
- 资源销毁时释放 ID，避免泄漏与悬挂引用
- 并发场景下保证一致性（线程安全）

```mermaid
sequenceDiagram
participant Client as "调用方"
participant Registry as "IdRegistry"
participant Impl as "IdRegistryImpl"
participant Store as "内部存储"
Client->>Registry : "注册资源(获取ID)"
Registry->>Impl : "委托实现"
Impl->>Store : "分配ID并记录映射"
Store-->>Impl : "返回ID"
Impl-->>Registry : "返回ID"
Registry-->>Client : "返回ID"
Client->>Registry : "按ID查找资源"
Registry->>Impl : "委托实现"
Impl->>Store : "按ID检索"
Store-->>Impl : "返回资源或空"
Impl-->>Registry : "返回结果"
Registry-->>Client : "返回结果"
Client->>Registry : "释放资源(回收ID)"
Registry->>Impl : "委托实现"
Impl->>Store : "删除映射并回收ID"
Impl-->>Registry : "完成"
Registry-->>Client : "完成"
```

图表来源
- [IdRegistry.java](file://common/src/api/java/dev/engine_room/flywheel/api/registry/IdRegistry.java)
- [IdRegistryImpl.java](file://common/src/main/java/dev/engine_room/flywheel/impl/registry/IdRegistryImpl.java)

## 详细组件分析

### IdRegistry 接口分析
- 职责边界
  - 注册：为资源分配唯一标识符并建立映射
  - 查找：通过标识符获取资源实例或状态
  - 释放：解除映射并回收标识符
  - 可选：批量操作、统计信息、校验与断言
- 设计要点
  - 抽象化：屏蔽底层存储与并发细节
  - 稳定性：对外暴露稳定的 API 语义（如失败时的异常或空值约定）
  - 可扩展性：便于替换实现或扩展功能（如审计、监控）

章节来源
- [IdRegistry.java](file://common/src/api/java/dev/engine_room/flywheel/api/registry/IdRegistry.java)

### IdRegistryImpl 实现分析
- 关键机制
  - ID 分配策略：单调递增、位图/池化复用、回绕保护
  - 冲突检测：插入前检查是否已存在，拒绝重复注册
  - 查找路径：O(1) 数组/哈希表 + 版本号或状态标记
  - 释放与回收：延迟回收、碎片整理、并发安全
- 并发模型
  - 读写分离或细粒度锁：读多写少场景优先
  - 无锁数据结构：CAS 与原子更新用于热点路径
  - 可见性与内存屏障：确保多线程一致视图
- 错误处理
  - 非法参数校验（空引用、越界）
  - 重复注册冲突抛出明确异常
  - 释放未注册 ID 的防御性处理

章节来源
- [IdRegistryImpl.java](file://common/src/main/java/dev/engine_room/flywheel/impl/registry/IdRegistryImpl.java)

#### 类关系图（概念映射）
```mermaid
classDiagram
class IdRegistry {
<<interface>>
+注册(资源) 返回ID
+查找(ID) 返回资源或空
+释放(ID) 返回成功与否
}
class IdRegistryImpl {
+注册(资源) 返回ID
+查找(ID) 返回资源或空
+释放(ID) 返回成功与否
-分配ID() 返回ID
-冲突检测(ID) 布尔
-回收ID(ID) void
}
IdRegistry <|.. IdRegistryImpl : "实现"
```

图表来源
- [IdRegistry.java](file://common/src/api/java/dev/engine_room/flywheel/api/registry/IdRegistry.java)
- [IdRegistryImpl.java](file://common/src/main/java/dev/engine_room/flywheel/impl/registry/IdRegistryImpl.java)

#### 注册流程时序图
```mermaid
sequenceDiagram
participant C as "调用方"
participant R as "IdRegistry"
participant I as "IdRegistryImpl"
participant S as "存储"
C->>R : "注册(资源)"
R->>I : "委托实现"
I->>I : "分配ID()"
I->>S : "写入映射(ID->资源)"
S-->>I : "确认写入"
I-->>R : "返回ID"
R-->>C : "返回ID"
```

图表来源
- [IdRegistry.java](file://common/src/api/java/dev/engine_room/flywheel/api/registry/IdRegistry.java)
- [IdRegistryImpl.java](file://common/src/main/java/dev/engine_room/flywheel/impl/registry/IdRegistryImpl.java)

#### 查找流程流程图
```mermaid
flowchart TD
Start(["开始"]) --> CheckArg["校验ID合法性"]
CheckArg --> Valid{"ID有效?"}
Valid --> |否| ReturnNull["返回空/无效"]
Valid --> |是| Lookup["按ID查找映射"]
Lookup --> Found{"找到资源?"}
Found --> |否| ReturnNull
Found --> |是| ReturnRes["返回资源"]
ReturnNull --> End(["结束"])
ReturnRes --> End
```

图表来源
- [IdRegistryImpl.java](file://common/src/main/java/dev/engine_room/flywheel/impl/registry/IdRegistryImpl.java)

## 依赖关系分析
- 模块内依赖
  - IdRegistryImpl 依赖内部存储结构与并发原语（如原子变量、锁、位图等）
  - 对外仅暴露 IdRegistry 接口，降低耦合度
- 外部依赖
  - 若与资源管理器集成，可能依赖资源生命周期事件或回调
  - 与任务执行器/渲染管线通过 ID 进行间接耦合

```mermaid
graph LR
A["IdRegistry(接口)"] --> B["IdRegistryImpl(实现)"]
B --> C["内部存储/并发原语"]
B --> D["资源管理器(可选)"]
```

图表来源
- [IdRegistry.java](file://common/src/api/java/dev/engine_room/flywheel/api/registry/IdRegistry.java)
- [IdRegistryImpl.java](file://common/src/main/java/dev/engine_room/flywheel/impl/registry/IdRegistryImpl.java)

章节来源
- [IdRegistry.java](file://common/src/api/java/dev/engine_room/flywheel/api/registry/IdRegistry.java)
- [IdRegistryImpl.java](file://common/src/main/java/dev/engine_room/flywheel/impl/registry/IdRegistryImpl.java)

## 性能考虑
- 分配策略
  - 单调递增+池化：减少分配开销，避免频繁扩容
  - 位图/空闲列表：O(1) 分配与回收，适合高吞吐
- 查找优化
  - 数组索引直访优于哈希计算
  - 缓存局部性：热 ID 连续存放提升命中率
- 并发优化
  - 读写分离：读路径无锁或只读快照
  - 分段锁/分片：降低锁竞争
- 内存与垃圾回收
  - 对象池复用资源句柄
  - 避免频繁装箱/拆箱与临时对象

[本节为通用指导，不直接分析具体文件]

## 故障排查指南
- 常见问题
  - 重复注册冲突：检查注册入口是否被多次调用
  - 查找为空：确认 ID 未被提前释放或作用域越界
  - 释放未注册 ID：增加防御性校验与日志
- 调试建议
  - 启用注册/释放审计日志
  - 对热点路径添加耗时统计
  - 使用单元测试覆盖并发场景

章节来源
- [IdRegistryImpl.java](file://common/src/main/java/dev/engine_room/flywheel/impl/registry/IdRegistryImpl.java)

## 结论
IdRegistry 作为 Flywheel 的核心基础设施，提供了稳定、高效且线程安全的标识符管理能力。通过清晰的接口设计与可靠的实现策略，能够支撑大规模资源的高并发注册与查找。结合合理的分配策略、冲突检测与并发控制，可在复杂渲染管线中保持低延迟与高吞吐。

[本节为总结性内容，不直接分析具体文件]

## 附录

### 创建自定义资源注册表的实践建议
- 选择合适的数据结构：数组/哈希表/位图组合
- 设计幂等的注册/释放语义，避免副作用
- 提供批量操作接口以提升吞吐
- 引入版本字段以支持增量更新与回滚

[本节为通用指导，不直接分析具体文件]

### 版本管理与兼容性检查
- 在映射中附加版本元数据，比较新旧版本差异
- 迁移策略：渐进式升级与降级回退
- 兼容性矩阵：记录支持的版本范围与弃用项

[本节为通用指导，不直接分析具体文件]

### 优化注册表查询性能
- 预分配容量以减少扩容
- 使用紧凑布局提高缓存命中
- 热点 ID 单独分区或缓存
- 异步刷新与批量提交

[本节为通用指导，不直接分析具体文件]

### 在 Flywheel 架构中的作用与交互
- 与渲染管线：通过 ID 绑定顶点/纹理/材质等资源
- 与任务执行器：基于 ID 的任务编排与依赖解析
- 与资源管理器：事件驱动的自动加载/卸载

[本节为通用指导，不直接分析具体文件]