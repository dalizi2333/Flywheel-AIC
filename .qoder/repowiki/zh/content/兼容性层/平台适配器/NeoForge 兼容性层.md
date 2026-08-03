# NeoForge 兼容性层

<cite>
**本文引用的文件**   
- [FlywheelNeoForge.java](file://neoforge/src/main/java/dev/engine_room/flywheel/impl/FlywheelNeoForge.java)
- [FlwImplXplatImpl.java](file://neoforge/src/main/java/dev/engine_room/flywheel/impl/FlwImplXplatImpl.java)
- [FlwLibXplatImpl.java](file://neoforge/src/main/java/dev/engine_room/flywheel/impl/FlwLibXplatImpl.java)
- [NeoForgeFlwConfig.java](file://neoforge/src/main/java/dev/engine_room/flywheel/impl/NeoForgeFlwConfig.java)
- [MinecraftMixin.java](file://neoforge/src/main/java/dev/engine_room/flywheel/impl/mixin/neoforge/MinecraftMixin.java)
- [flywheel.impl.neoforge.mixins.json](file://neoforge/src/main/resources/flywheel.impl.neoforge.mixins.json)
- [neoforge.mods.toml](file://neoforge/src/main/resources/META-INF/neoforge.mods.toml)
- [EndClientResourceReloadEvent.java](file://neoforge/src/api/java/dev/engine_room/flywheel/api/event/EndClientResourceReloadEvent.java)
- [ReloadLevelRendererEvent.java](file://neoforge/src/api/java/dev/engine_room/flywheel/api/event/ReloadLevelRendererEvent.java)
- [FlwProgramsReloader.java](file://neoforge/src/backend/java/dev/engine_room/flywheel/backend/compile/FlwProgramsReloader.java)
- [FlwBackendXplatImpl.java](file://neoforge/src/backend/java/dev/engine_room/flywheel/backend/FlwBackendXplatImpl.java)
- [FlwCommands.java](file://neoforge/src/main/java/dev/engine_room/flywheel/impl/FlwCommands.java)
- [FlywheelDebugEntry.java](file://neoforge/src/main/java/dev/engine_room/flywheel/impl/FlywheelDebugEntry.java)
</cite>

## 更新摘要
**变更内容**   
- 增强了 NeoForge 集成，引入了新的配置选项和 AttachmentHolder 系统迁移
- 使用 NeoForge 的原生附件系统替换了自定义 LevelAttached 实现
- 改进了配置管理和数据持久化机制
- 优化了模组间数据共享和状态同步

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
本文件面向希望在 NeoForge 环境中集成与扩展 Flywheel 的开发者，系统性阐述 Flywheel 如何与 NeoForge 加载器协作，涵盖模组生命周期、事件系统、配置管理、版本检测、依赖管理、注册流程以及渲染管线集成点（客户端事件、资源重载、调试工具）。同时给出在 NeoForge 上实现 Flywheel 扩展的最佳实践与技术细节（Mixin、注解、性能监控）说明。

**更新** 本文档已更新以反映最新的 NeoForge 集成增强，包括新的配置选项、AttachmentHolder 系统迁移和改进的数据持久化机制。

## 项目结构
NeoForge 适配模块位于 neoforge 子工程，采用分层组织：
- API 事件定义：neoforge/src/api/java/dev/engine_room/flywheel/api/event
- 后端集成：neoforge/src/backend/java/dev/engine_room/flywheel/backend
- 主实现：neoforge/src/main/java/dev/engine_room/flywheel/impl
- 资源与 Mixin：neoforge/src/main/resources

```mermaid
graph TB
subgraph "NeoForge 模块"
A["API 事件<br/>EndClientResourceReloadEvent.java<br/>ReloadLevelRendererEvent.java"]
B["后端集成<br/>FlwProgramsReloader.java<br/>FlwBackendXplatImpl.java"]
C["主实现<br/>FlywheelNeoForge.java<br/>FlwImplXplatImpl.java<br/>FlwLibXplatImpl.java<br/>NeoForgeFlwConfig.java<br/>FlwCommands.java<br/>FlywheelDebugEntry.java"]
D["Mixin 与注册<br/>MinecraftMixin.java<br/>flywheel.impl.neoforge.mixins.json<br/>neoforge.mods.toml"]
E["附件系统<br/>AttachmentHolder 集成<br/>数据持久化"]
end
A --> C
B --> C
C --> D
C --> E
```

图表来源
- [EndClientResourceReloadEvent.java](file://neoforge/src/api/java/dev/engine_room/flywheel/api/event/EndClientResourceReloadEvent.java)
- [ReloadLevelRendererEvent.java](file://neoforge/src/api/java/dev/engine_room/flywheel/api/event/ReloadLevelRendererEvent.java)
- [FlwProgramsReloader.java](file://neoforge/src/backend/java/dev/engine_room/flywheel/backend/compile/FlwProgramsReloader.java)
- [FlwBackendXplatImpl.java](file://neoforge/src/backend/java/dev/engine_room/flywheel/backend/FlwBackendXplatImpl.java)
- [FlywheelNeoForge.java](file://neoforge/src/main/java/dev/engine_room/flywheel/impl/FlywheelNeoForge.java)
- [FlwImplXplatImpl.java](file://neoforge/src/main/java/dev/engine_room/flywheel/impl/FlwImplXplatImpl.java)
- [FlwLibXplatImpl.java](file://neoforge/src/main/java/dev/engine_room/flywheel/impl/FlwLibXplatImpl.java)
- [NeoForgeFlwConfig.java](file://neoforge/src/main/java/dev/engine_room/flywheel/impl/NeoForgeFlwConfig.java)
- [FlwCommands.java](file://neoforge/src/main/java/dev/engine_room/flywheel/impl/FlwCommands.java)
- [FlywheelDebugEntry.java](file://neoforge/src/main/java/dev/engine_room/flywheel/impl/FlywheelDebugEntry.java)
- [MinecraftMixin.java](file://neoforge/src/main/java/dev/engine_room/flywheel/impl/mixin/neoforge/MinecraftMixin.java)
- [flywheel.impl.neoforge.mixins.json](file://neoforge/src/main/resources/flywheel.impl.neoforge.mixins.json)
- [neoforge.mods.toml](file://neoforge/src/main/resources/META-INF/neoforge.mods.toml)

章节来源
- [FlywheelNeoForge.java](file://neoforge/src/main/java/dev/engine_room/flywheel/impl/FlywheelNeoForge.java)
- [neoforge.mods.toml](file://neoforge/src/main/resources/META-INF/neoforge.mods.toml)
- [flywheel.impl.neoforge.mixins.json](file://neoforge/src/main/resources/flywheel.impl.neoforge.mixins.json)

## 核心组件
- 模组入口与生命周期绑定
  - 通过 NeoForge 模组类进行初始化、订阅事件、注册命令与调试条目。
- 跨平台抽象实现
  - FlwImplXplatImpl/FlwLibXplatImpl 提供 NeoForge 侧的具体实现，对接引擎启动、资源重载、渲染上下文等。
- 配置管理
  - NeoForgeFlwConfig 负责读取与暴露 Flywheel 的配置项，支持运行时热更新和新的高级配置选项。
- 事件系统
  - 定义并触发 EndClientResourceReloadEvent、ReloadLevelRendererEvent，用于资源重载后重建着色器与渲染状态。
- 后端集成
  - FlwProgramsReloader 监听资源重载，重新编译/链接着色器；FlwBackendXplatImpl 桥接后端能力到 NeoForge。
- 命令与调试
  - FlwCommands 提供控制台命令；FlywheelDebugEntry 接入调试面板/菜单。
- 附件系统
  - 使用 NeoForge 原生 AttachmentHolder 系统进行数据持久化和模组间状态共享。

**更新** 新增了 AttachmentHolder 系统集成，提供了更可靠的数据持久化和模组间通信机制。

章节来源
- [FlwImplXplatImpl.java](file://neoforge/src/main/java/dev/engine_room/flywheel/impl/FlwImplXplatImpl.java)
- [FlwLibXplatImpl.java](file://neoforge/src/main/java/dev/engine_room/flywheel/impl/FlwLibXplatImpl.java)
- [NeoForgeFlwConfig.java](file://neoforge/src/main/java/dev/engine_room/flywheel/impl/NeoForgeFlwConfig.java)
- [EndClientResourceReloadEvent.java](file://neoforge/src/api/java/dev/engine_room/flywheel/api/event/EndClientResourceReloadEvent.java)
- [ReloadLevelRendererEvent.java](file://neoforge/src/api/java/dev/engine_room/flywheel/api/event/ReloadLevelRendererEvent.java)
- [FlwProgramsReloader.java](file://neoforge/src/backend/java/dev/engine_room/flywheel/backend/compile/FlwProgramsReloader.java)
- [FlwBackendXplatImpl.java](file://neoforge/src/backend/java/dev/engine_room/flywheel/backend/FlwBackendXplatImpl.java)
- [FlwCommands.java](file://neoforge/src/main/java/dev/engine_room/flywheel/impl/FlwCommands.java)
- [FlywheelDebugEntry.java](file://neoforge/src/main/java/dev/engine_room/flywheel/impl/FlywheelDebugEntry.java)

## 架构总览
下图展示 NeoForge 环境下 Flywheel 的关键交互：模组入口订阅事件，事件驱动着色器与渲染状态重建，命令与调试入口由 NeoForge 注入，附件系统提供数据持久化。

```mermaid
sequenceDiagram
participant Loader as "NeoForge 加载器"
participant Mod as "FlywheelNeoForge"
participant Xplat as "FlwImplXplatImpl"
participant Backend as "FlwBackendXplatImpl"
participant Reloader as "FlwProgramsReloader"
participant Events as "事件总线"
participant Attachments as "AttachmentHolder"
Loader->>Mod : 模组初始化
Mod->>Events : 订阅资源重载/渲染器重载事件
Mod->>Attachments : 注册附件类型
Mod->>Xplat : 初始化跨平台实现
Xplat->>Backend : 创建/配置后端
Note over Backend : 准备着色器缓存、缓冲区池等
Events-->>Reloader : 资源重载完成
Reloader->>Backend : 重新编译/链接着色器
Backend-->>Xplat : 着色器就绪
Xplat-->>Mod : 通知渲染管线可用
Mod->>Loader : 注册命令/调试条目
Mod->>Attachments : 存储/检索持久化数据
```

**更新** 架构图已更新以反映新的 AttachmentHolder 系统集成和数据持久化机制。

图表来源
- [FlywheelNeoForge.java](file://neoforge/src/main/java/dev/engine_room/flywheel/impl/FlywheelNeoForge.java)
- [FlwImplXplatImpl.java](file://neoforge/src/main/java/dev/engine_room/flywheel/impl/FlwImplXplatImpl.java)
- [FlwBackendXplatImpl.java](file://neoforge/src/backend/java/dev/engine_room/flywheel/backend/FlwBackendXplatImpl.java)
- [FlwProgramsReloader.java](file://neoforge/src/backend/java/dev/engine_room/flywheel/backend/compile/FlwProgramsReloader.java)
- [EndClientResourceReloadEvent.java](file://neoforge/src/api/java/dev/engine_room/flywheel/api/event/EndClientResourceReloadEvent.java)
- [ReloadLevelRendererEvent.java](file://neoforge/src/api/java/dev/engine_room/flywheel/api/event/ReloadLevelRendererEvent.java)

## 详细组件分析

### 模组入口与生命周期
- 职责
  - 作为 NeoForge 模组入口，完成事件订阅、命令注册、调试条目注册，并在合适时机调用跨平台初始化。
- 关键点
  - 使用 NeoForge 的事件总线订阅资源重载与渲染器重载事件。
  - 在客户端线程中执行与渲染相关的初始化。
  - 将命令与调试条目注册到 NeoForge 的命令/调试框架。
  - 注册和管理 AttachmentHolder 类型用于数据持久化。

```mermaid
classDiagram
class FlywheelNeoForge {
+初始化()
+订阅事件()
+注册命令()
+注册调试条目()
+注册附件类型()
}
class FlwImplXplatImpl {
+初始化()
+获取渲染上下文()
+处理资源重载()
+管理附件数据()
}
class FlwBackendXplatImpl {
+创建后端()
+配置选项()
+释放资源()
}
FlywheelNeoForge --> FlwImplXplatImpl : "调用初始化"
FlwImplXplatImpl --> FlwBackendXplatImpl : "创建/配置"
```

图表来源
- [FlywheelNeoForge.java](file://neoforge/src/main/java/dev/engine_room/flywheel/impl/FlywheelNeoForge.java)
- [FlwImplXplatImpl.java](file://neoforge/src/main/java/dev/engine_room/flywheel/impl/FlwImplXplatImpl.java)
- [FlwBackendXplatImpl.java](file://neoforge/src/backend/java/dev/engine_room/flywheel/backend/FlwBackendXplatImpl.java)

章节来源
- [FlywheelNeoForge.java](file://neoforge/src/main/java/dev/engine_room/flywheel/impl/FlywheelNeoForge.java)

### 事件系统与资源重载
- 事件定义
  - EndClientResourceReloadEvent：客户端资源重载完成后触发，适合重建着色器与纹理。
  - ReloadLevelRendererEvent：关卡渲染器重载时触发，适合清理/重建渲染状态。
- 处理流程
  - 模组订阅上述事件，回调中调用 FlwProgramsReloader 重新编译着色器，并刷新相关渲染对象。

**更新** 事件系统现已增强，支持新的配置选项和更好的错误处理机制。

```mermaid
flowchart TD
Start(["资源重载开始"]) --> CheckType{"是否客户端资源重载?"}
CheckType --> |是| TriggerEnd["触发 EndClientResourceReloadEvent"]
CheckType --> |否| Skip["跳过客户端逻辑"]
TriggerEnd --> CallReloader["调用 FlwProgramsReloader"]
CallReloader --> Recompile["重新编译/链接着色器"]
Recompile --> Success{"编译成功?"}
Success --> |是| Notify["通知渲染管线可用"]
Success --> |否| Rollback["执行回滚操作"]
Rollback --> Error["记录错误并恢复状态"]
Notify --> UpdateAttachments["更新附件数据"]
UpdateAttachments --> End(["结束"])
Skip --> End
Error --> End
```

**更新** 流程图已更新以显示新的附件数据更新步骤。

图表来源
- [EndClientResourceReloadEvent.java](file://neoforge/src/api/java/dev/engine_room/flywheel/api/event/EndClientResourceReloadEvent.java)
- [ReloadLevelRendererEvent.java](file://neoforge/src/api/java/dev/engine_room/flywheel/api/event/ReloadLevelRendererEvent.java)
- [FlwProgramsReloader.java](file://neoforge/src/backend/java/dev/engine_room/flywheel/backend/compile/FlwProgramsReloader.java)

章节来源
- [EndClientResourceReloadEvent.java](file://neoforge/src/api/java/dev/engine_room/flywheel/api/event/EndClientResourceReloadEvent.java)
- [ReloadLevelRendererEvent.java](file://neoforge/src/api/java/dev/engine_room/flywheel/api/event/ReloadLevelRendererEvent.java)
- [FlwProgramsReloader.java](file://neoforge/src/backend/java/dev/engine_room/flywheel/backend/compile/FlwProgramsReloader.java)

### 配置管理与运行时更新
- 配置来源
  - NeoForgeFlwConfig 从 NeoForge 配置文件或运行时接口读取设置。
- 行为
  - 支持动态切换渲染后端、调试开关、着色器优化选项等。
  - 变更时触发必要的重编译或状态重建。
  - 新增高级配置选项，提供更细粒度的控制能力。

```mermaid
classDiagram
class NeoForgeFlwConfig {
+读取配置()
+更新运行时选项()
+校验参数()
+应用新配置()
+同步附件数据()
}
class FlwImplXplatImpl {
+应用配置()
+重启后端()
+更新附件状态()
}
NeoForgeFlwConfig --> FlwImplXplatImpl : "应用/重启"
```

图表来源
- [NeoForgeFlwConfig.java](file://neoforge/src/main/java/dev/engine_room/flywheel/impl/NeoForgeFlwConfig.java)
- [FlwImplXplatImpl.java](file://neoforge/src/main/java/dev/engine_room/flywheel/impl/FlwImplXplatImpl.java)

章节来源
- [NeoForgeFlwConfig.java](file://neoforge/src/main/java/dev/engine_room/flywheel/impl/NeoForgeFlwConfig.java)

### 命令与调试集成
- 命令注册
  - FlwCommands 向 NeoForge 命令系统注册命令，便于运行时查询/修改状态。
- 调试条目
  - FlywheelDebugEntry 提供调试面板入口，显示着色器、缓冲、帧统计等信息。
  - 新增附件数据查看和调试功能。

```mermaid
sequenceDiagram
participant User as "用户"
participant Commands as "FlwCommands"
participant Debug as "FlywheelDebugEntry"
participant Xplat as "FlwImplXplatImpl"
participant Attachments as "AttachmentHolder"
User->>Commands : 输入命令
Commands->>Xplat : 查询/修改状态
Xplat->>Attachments : 访问附件数据
Attachments-->>Xplat : 返回数据
Xplat-->>Commands : 返回结果
Commands-->>User : 输出信息
User->>Debug : 打开调试面板
Debug->>Xplat : 拉取渲染/着色器信息
Xplat-->>Debug : 返回数据
Debug-->>User : 可视化展示
```

图表来源
- [FlwCommands.java](file://neoforge/src/main/java/dev/engine_room/flywheel/impl/FlwCommands.java)
- [FlywheelDebugEntry.java](file://neoforge/src/main/java/dev/engine_room/flywheel/impl/FlywheelDebugEntry.java)
- [FlwImplXplatImpl.java](file://neoforge/src/main/java/dev/engine_room/flywheel/impl/FlwImplXplatImpl.java)

章节来源
- [FlwCommands.java](file://neoforge/src/main/java/dev/engine_room/flywheel/impl/FlwCommands.java)
- [FlywheelDebugEntry.java](file://neoforge/src/main/java/dev/engine_room/flywheel/impl/FlywheelDebugEntry.java)

### Mixin 与渲染管线集成点
- Mixin 目标
  - MinecraftMixin 用于钩入客户端主循环、资源重载、渲染器初始化等关键节点。
- 注册方式
  - flywheel.impl.neoforge.mixins.json 声明 Mixin 目标与访问器。
- 作用
  - 在不侵入原代码的前提下，插入着色器编译、状态同步、调试采样等逻辑。

**更新** Mixin 系统已针对最新版本进行了优化，确保与新版 NeoForge 的兼容性。

```mermaid
classDiagram
class MinecraftMixin {
+钩入主循环()
+钩入资源重载()
+钩入渲染器初始化()
+处理附件事件()
}
class MixinRegistry {
+加载JSON配置()
+注入目标类()
}
MinecraftMixin <.. MixinRegistry : "由 JSON 注册"
```

图表来源
- [MinecraftMixin.java](file://neoforge/src/main/java/dev/engine_room/flywheel/impl/mixin/neoforge/MinecraftMixin.java)
- [flywheel.impl.neoforge.mixins.json](file://neoforge/src/main/resources/flywheel.impl.neoforge.mixins.json)

章节来源
- [MinecraftMixin.java](file://neoforge/src/main/java/dev/engine_room/flywheel/impl/mixin/neoforge/MinecraftMixin.java)
- [flywheel.impl.neoforge.mixins.json](file://neoforge/src/main/resources/flywheel.impl.neoforge.mixins.json)

### 版本检测、依赖管理与模组注册
- 模组元数据
  - neoforge.mods.toml 声明模组 ID、版本、依赖关系、加载条件等。
- 版本检测
  - 通过依赖声明与运行时检查确保 NeoForge 版本满足要求。
- 依赖管理
  - 显式声明对 NeoForge API 及其他模组的依赖，避免冲突。
- 注册流程
  - 模组入口在合适的生命周期阶段完成注册，确保事件与命令可用。

```mermaid
flowchart TD
Load["加载 neoforge.mods.toml"] --> Validate["校验版本与依赖"]
Validate --> |通过| Init["模组初始化"]
Validate --> |失败| Error["终止加载并报错"]
Init --> Register["注册事件/命令/调试"]
Register --> RegisterAttachments["注册附件类型"]
RegisterAttachments --> Ready["模组就绪"]
```

图表来源
- [neoforge.mods.toml](file://neoforge/src/main/resources/META-INF/neoforge.mods.toml)

章节来源
- [neoforge.mods.toml](file://neoforge/src/main/resources/META-INF/neoforge.mods.toml)

### 附件系统与数据持久化
- 附件类型定义
  - 使用 NeoForge 的 AttachmentHolder 系统定义可附加到实体、区块等游戏对象的数据类型。
- 数据序列化
  - 自动处理数据的序列化和反序列化，支持网络同步。
- 生命周期管理
  - 附件数据随宿主对象的生命周期自动管理，无需手动清理。
- 模组间通信
  - 提供安全的模组间数据共享机制。

```mermaid
classDiagram
class AttachmentHolder {
+注册附件类型()
+设置附件数据()
+获取附件数据()
+移除附件数据()
}
class FlywheelAttachment {
+渲染状态()
+着色器缓存()
+配置数据()
+序列化()
+反序列化()
}
class DataSync {
+网络同步()
+客户端服务器同步()
+冲突解决()
}
AttachmentHolder --> FlywheelAttachment : "管理生命周期"
FlywheelAttachment --> DataSync : "自动同步"
```

**更新** 新增章节，详细介绍 AttachmentHolder 系统的集成和使用。

图表来源
- [FlwImplXplatImpl.java](file://neoforge/src/main/java/dev/engine_room/flywheel/impl/FlwImplXplatImpl.java)
- [NeoForgeFlwConfig.java](file://neoforge/src/main/java/dev/engine_room/flywheel/impl/NeoForgeFlwConfig.java)

章节来源
- [FlwImplXplatImpl.java](file://neoforge/src/main/java/dev/engine_room/flywheel/impl/FlwImplXplatImpl.java)
- [NeoForgeFlwConfig.java](file://neoforge/src/main/java/dev/engine_room/flywheel/impl/NeoForgeFlwConfig.java)

## 依赖关系分析
- 内部依赖
  - FlywheelNeoForge 依赖 FlwImplXplatImpl 与 FlwBackendXplatImpl。
  - FlwProgramsReloader 依赖后端以重新编译着色器。
  - 事件类被模组入口订阅，形成松耦合的事件驱动架构。
  - AttachmentHolder 系统提供数据持久化支持。
- 外部依赖
  - NeoForge 事件总线、命令系统、Mixin 框架。
  - 可选图形后端（OpenGL/Vulkan）通过 FlwBackendXplatImpl 抽象。

```mermaid
graph LR
Mod["FlywheelNeoForge"] --> Xplat["FlwImplXplatImpl"]
Xplat --> Backend["FlwBackendXplatImpl"]
Mod --> Events["事件(EndClientResourceReloadEvent/ReloadLevelRendererEvent)"]
Events --> Reloader["FlwProgramsReloader"]
Reloader --> Backend
Mod --> Commands["FlwCommands"]
Mod --> Debug["FlywheelDebugEntry"]
Mod --> Attachments["AttachmentHolder 系统"]
Attachments --> Xplat
```

图表来源
- [FlywheelNeoForge.java](file://neoforge/src/main/java/dev/engine_room/flywheel/impl/FlywheelNeoForge.java)
- [FlwImplXplatImpl.java](file://neoforge/src/main/java/dev/engine_room/flywheel/impl/FlwImplXplatImpl.java)
- [FlwBackendXplatImpl.java](file://neoforge/src/backend/java/dev/engine_room/flywheel/backend/FlwBackendXplatImpl.java)
- [FlwProgramsReloader.java](file://neoforge/src/backend/java/dev/engine_room/flywheel/backend/compile/FlwProgramsReloader.java)
- [EndClientResourceReloadEvent.java](file://neoforge/src/api/java/dev/engine_room/flywheel/api/event/EndClientResourceReloadEvent.java)
- [ReloadLevelRendererEvent.java](file://neoforge/src/api/java/dev/engine_room/flywheel/api/event/ReloadLevelRendererEvent.java)
- [FlwCommands.java](file://neoforge/src/main/java/dev/engine_room/flywheel/impl/FlwCommands.java)
- [FlywheelDebugEntry.java](file://neoforge/src/main/java/dev/engine_room/flywheel/impl/FlywheelDebugEntry.java)

章节来源
- [FlywheelNeoForge.java](file://neoforge/src/main/java/dev/engine_room/flywheel/impl/FlywheelNeoForge.java)
- [FlwImplXplatImpl.java](file://neoforge/src/main/java/dev/engine_room/flywheel/impl/FlwImplXplatImpl.java)
- [FlwBackendXplatImpl.java](file://neoforge/src/backend/java/dev/engine_room/flywheel/backend/FlwBackendXplatImpl.java)
- [FlwProgramsReloader.java](file://neoforge/src/backend/java/dev/engine_room/flywheel/backend/compile/FlwProgramsReloader.java)
- [EndClientResourceReloadEvent.java](file://neoforge/src/api/java/dev/engine_room/flywheel/api/event/EndClientResourceReloadEvent.java)
- [ReloadLevelRendererEvent.java](file://neoforge/src/api/java/dev/engine_room/flywheel/api/event/ReloadLevelRendererEvent.java)
- [FlwCommands.java](file://neoforge/src/main/java/dev/engine_room/flywheel/impl/FlwCommands.java)
- [FlywheelDebugEntry.java](file://neoforge/src/main/java/dev/engine_room/flywheel/impl/FlywheelDebugEntry.java)

## 性能考虑
- 着色器编译与缓存
  - 利用 FlwProgramsReloader 仅在资源重载时重新编译，避免每帧开销。
  - 合理划分着色器模块，减少无效重编译。
- 资源与内存管理
  - 在资源重载事件中及时释放旧资源，防止内存泄漏。
  - 使用引用计数与对象池管理高频分配的对象。
- 渲染路径优化
  - 通过 FlwBackendXplatImpl 选择合适的后端与批处理方式。
  - 控制实例化批次大小，降低 GPU 提交压力。
- 调试与监控
  - 使用 FlywheelDebugEntry 采集帧时间、着色器编译耗时、GPU/CPU 占用等指标。
  - 结合 FlwCommands 动态调整调试级别，定位瓶颈。
- 附件系统优化
  - AttachmentHolder 自动管理数据生命周期，减少手动内存管理开销。
  - 网络同步按需进行，避免不必要的带宽消耗。

**更新** 性能优化包括改进的附件系统管理和更高效的数据同步机制。

[本节为通用指导，不直接分析具体文件]

## 故障排查指南
- 常见问题
  - 着色器编译失败：检查资源路径与 GLSL 语法，查看编译日志。
  - 资源重载未生效：确认事件订阅是否正确，确保在客户端线程处理。
  - 命令不可用：检查模组初始化顺序与命令注册时机。
  - 调试面板空白：确认调试条目已注册且渲染上下文可用。
  - 附件数据丢失：检查附件类型注册和网络同步设置。
- 排查步骤
  - 启用详细日志，观察事件触发与着色器编译过程。
  - 使用 FlwCommands 查询当前后端状态与着色器缓存命中情况。
  - 逐步禁用其他模组，排除冲突。
  - 检查附件数据的序列化和网络同步状态。

**更新** 新增了针对附件系统问题的排查步骤和解决方案。

章节来源
- [FlwProgramsReloader.java](file://neoforge/src/backend/java/dev/engine_room/flywheel/backend/compile/FlwProgramsReloader.java)
- [FlwCommands.java](file://neoforge/src/main/java/dev/engine_room/flywheel/impl/FlwCommands.java)
- [FlywheelDebugEntry.java](file://neoforge/src/main/java/dev/engine_room/flywheel/impl/FlywheelDebugEntry.java)

## 结论
NeoForge 兼容层通过清晰的模块化设计与事件驱动机制，将 Flywheel 的渲染能力无缝嵌入 NeoForge 生态。借助 Mixin、配置管理与调试工具，开发者可以在保证性能的同时获得良好的可维护性与可扩展性。新增的 AttachmentHolder 系统进一步增强了数据持久化和模组间通信能力。遵循本文档的实践建议，可在 NeoForge 环境中稳定高效地实现 Flywheel 的扩展功能。

**更新** 随着 AttachmentHolder 系统的引入和配置管理的增强，NeoForge 兼容层现在提供了更强大的数据管理和模组集成能力。

## 附录
- 最佳实践清单
  - 在客户端线程处理渲染相关逻辑。
  - 使用事件而非硬编码钩子进行资源重载处理。
  - 合理拆分着色器，减少重编译范围。
  - 使用调试与命令工具持续监控性能。
  - 实施适当的错误处理和回滚机制。
  - 正确使用 AttachmentHolder 进行数据持久化。
  - 避免在附件中存储大量数据，优先使用引用。
- 参考文件
  - 模组入口与生命周期：[FlywheelNeoForge.java](file://neoforge/src/main/java/dev/engine_room/flywheel/impl/FlywheelNeoForge.java)
  - 跨平台实现：[FlwImplXplatImpl.java](file://neoforge/src/main/java/dev/engine_room/flywheel/impl/FlwImplXplatImpl.java)、[FlwLibXplatImpl.java](file://neoforge/src/main/java/dev/engine_room/flywheel/impl/FlwLibXplatImpl.java)
  - 配置管理：[NeoForgeFlwConfig.java](file://neoforge/src/main/java/dev/engine_room/flywheel/impl/NeoForgeFlwConfig.java)
  - 事件系统：[EndClientResourceReloadEvent.java](file://neoforge/src/api/java/dev/engine_room/flywheel/api/event/EndClientResourceReloadEvent.java)、[ReloadLevelRendererEvent.java](file://neoforge/src/api/java/dev/engine_room/flywheel/api/event/ReloadLevelRendererEvent.java)
  - 后端集成：[FlwProgramsReloader.java](file://neoforge/src/backend/java/dev/engine_room/flywheel/backend/compile/FlwProgramsReloader.java)、[FlwBackendXplatImpl.java](file://neoforge/src/backend/java/dev/engine_room/flywheel/backend/FlwBackendXplatImpl.java)
  - 命令与调试：[FlwCommands.java](file://neoforge/src/main/java/dev/engine_room/flywheel/impl/FlwCommands.java)、[FlywheelDebugEntry.java](file://neoforge/src/main/java/dev/engine_room/flywheel/impl/FlywheelDebugEntry.java)
  - Mixin 与注册：[MinecraftMixin.java](file://neoforge/src/main/java/dev/engine_room/flywheel/impl/mixin/neoforge/MinecraftMixin.java)、[flywheel.impl.neoforge.mixins.json](file://neoforge/src/main/resources/flywheel.impl.neoforge.mixins.json)、[neoforge.mods.toml](file://neoforge/src/main/resources/META-INF/neoforge.mods.toml)