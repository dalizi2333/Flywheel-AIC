# Forge 兼容性层

<cite>
**本文引用的文件**   
- [FlywheelNeoForge.java](file://neoforge/src/main/java/dev/engine_room/flywheel/impl/FlywheelNeoForge.java)
- [FlwImplXplatImpl.java](file://neoforge/src/main/java/dev/engine_room/flywheel/impl/FlwImplXplatImpl.java)
- [FlwLibXplatImpl.java](file://neoforge/src/main/java/dev/engine_room/flywheel/impl/FlwLibXplatImpl.java)
- [NeoForgeFlwConfig.java](file://neoforge/src/main/java/dev/engine_room/flywheel/impl/NeoForgeFlwConfig.java)
- [MinecraftMixin.java](file://neoforge/src/main/java/dev/engine_room/flywheel/impl/mixin/neoforge/MinecraftMixin.java)
- [FlwBackendXplatImpl.java](file://neoforge/src/backend/java/dev/engine_room/flywheel/backend/FlwBackendXplatImpl.java)
- [FlwProgramsReloader.java](file://neoforge/src/backend/java/dev/engine_room/flywheel/backend/compile/FlwProgramsReloader.java)
- [EndClientResourceReloadEvent.java](file://neoforge/src/api/java/dev/engine_room/flywheel/api/event/EndClientResource重载事件.java)
- [ReloadLevelRendererEvent.java](file://neoforge/src/api/java/dev/engine_room/flywheel/api/event/ReloadLevelRendererEvent.java)
- [META-INF/neoforge.mods.toml](file://neoforge/src/main/resources/META-INF/neoforge.mods.toml)
- [flywheel.impl.neoforge.mixins.json](file://neoforge/src/main/resources/flywheel.impl.neoforge.mixins.json)
- [pack.mcmeta](file://neoforge/src/main/resources/pack.mcmeta)
- [FlwImpl.java](file://common/src/main/java/dev/engine_room/flywheel/impl/FlwImpl.java)
- [FlwApiLinkImpl.java](file://common/src/main/java/dev/engine_room/flywheel/impl/FlwApiLinkImpl.java)
- [BackendManagerImpl.java](file://common/src/main/java/dev/engine_room/flywheel/impl/BackendManagerImpl.java)
- [VisualizationEventHandler.java](file://common/src/main/java/dev/engine_room/flywheel/impl/visualization/VisualizationEventHandler.java)
- [LevelRendererMixin.java](file://common/src/main/java/dev/engine_room/flywheel/impl/mixin/LevelRendererMixin.java)
- [BlockEntityMixin.java](file://common/src/main/java/dev/engine_room/flywheel/impl/mixin/visualmanage/BlockEntityMixin.java)
- [LevelChunkMixin.java](file://common/src/main/java/dev/engine_room/flywheel/impl/mixin/visualmanage/LevelChunkMixin.java)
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
本文件系统性梳理 Flywheel 在 NeoForge（Forge 生态）环境中的兼容性层设计与实现，涵盖：
- Forge 特定的初始化流程、事件系统适配与配置管理
- Forge 版本检测机制、依赖注入方式与模组生命周期管理
- Forge 特有的渲染管线集成点（世界渲染事件、区块加载事件、实体渲染钩子）
- 在 Forge 环境中正确注册和使用 Flywheel API 的实践要点
- 兼容性的限制、已知问题与解决方案/变通方法

## 项目结构
Flywheel 采用多模块组织，其中 neoforge 模块提供 Forge/NeoForge 平台适配。关键目录与职责：
- neoforge/src/main/java/dev/engine_room/flywheel/impl：平台入口、跨平台接口实现、配置与命令
- neoforge/src/backend/java/dev/engine_room/flywheel/backend：后端相关平台适配（如资源重载）
- neoforge/src/api/java/dev/engine_room/flywheel/api/event：面向 Forge 的事件定义
- neoforge/src/main/resources/META-INF/neoforge.mods.toml：模组清单与依赖声明
- neoforge/src/main/resources/flywheel.impl.neoforge.mixins.json：Mixin 映射配置
- common 模块：通用 API、实现与 Mixin，包含可视化事件处理与渲染混入

```mermaid
graph TB
subgraph "neoforge 模块"
A["FlywheelNeoForge.java<br/>模组入口"]
B["FlwImplXplatImpl.java<br/>跨平台实现"]
C["FlwLibXplatImpl.java<br/>库级跨平台实现"]
D["NeoForgeFlwConfig.java<br/>配置绑定"]
E["MinecraftMixin.java<br/>客户端主循环混入"]
F["FlwBackendXplatImpl.java<br/>后端跨平台实现"]
G["FlwProgramsReloader.java<br/>着色器程序重载"]
H["EndClientResourceReloadEvent.java<br/>资源重载结束事件"]
I["ReloadLevelRendererEvent.java<br/>关卡渲染器重载事件"]
J["neoforge.mods.toml<br/>模组清单"]
K["flywheel.impl.neoforge.mixins.json<br/>Mixin 配置"]
end
subgraph "common 模块"
L["FlwImpl.java<br/>核心实现"]
M["FlwApiLinkImpl.java<br/>API 链接"]
N["BackendManagerImpl.java<br/>后端管理器"]
O["VisualizationEventHandler.java<br/>可视化事件处理"]
P["LevelRendererMixin.java<br/>世界渲染混入"]
Q["BlockEntityMixin.java<br/>方块实体混入"]
R["LevelChunkMixin.java<br/>区块混入"]
end
A --> B
A --> D
A --> E
B --> F
B --> L
B --> M
B --> N
F --> G
E --> O
O --> P
O --> Q
O --> R
```

图表来源
- [FlywheelNeoForge.java](file://neoforge/src/main/java/dev/engine_room/flywheel/impl/FlywheelNeoForge.java)
- [FlwImplXplatImpl.java](file://neoforge/src/main/java/dev/engine_room/flywheel/impl/FlwImplXplatImpl.java)
- [FlwLibXplatImpl.java](file://neoforge/src/main/java/dev/engine_room/flywheel/impl/FlwLibXplatImpl.java)
- [NeoForgeFlwConfig.java](file://neoforge/src/main/java/dev/engine_room/flywheel/impl/NeoForgeFlwConfig.java)
- [MinecraftMixin.java](file://neoforge/src/main/java/dev/engine_room/flywheel/impl/mixin/neoforge/MinecraftMixin.java)
- [FlwBackendXplatImpl.java](file://neoforge/src/backend/java/dev/engine_room/flywheel/backend/FlwBackendXplatImpl.java)
- [FlwProgramsReloader.java](file://neoforge/src/backend/java/dev/engine_room/flywheel/backend/compile/FlwProgramsReloader.java)
- [EndClientResourceReloadEvent.java](file://neoforge/src/api/java/dev/engine_room/flywheel/api/event/EndClientResource重载事件.java)
- [ReloadLevelRendererEvent.java](file://neoforge/src/api/java/dev/engine_room/flywheel/api/event/ReloadLevelRendererEvent.java)
- [neoforge.mods.toml](file://neoforge/src/main/resources/META-INF/neoforge.mods.toml)
- [flywheel.impl.neoforge.mixins.json](file://neoforge/src/main/resources/flywheel.impl.neoforge.mixins.json)
- [FlwImpl.java](file://common/src/main/java/dev/engine_room/flywheel/impl/FlwImpl.java)
- [FlwApiLinkImpl.java](file://common/src/main/java/dev/engine_room/flywheel/impl/FlwApiLinkImpl.java)
- [BackendManagerImpl.java](file://common/src/main/java/dev/engine_room/flywheel/impl/BackendManagerImpl.java)
- [VisualizationEventHandler.java](file://common/src/main/java/dev/engine_room/flywheel/impl/visualization/VisualizationEventHandler.java)
- [LevelRendererMixin.java](file://common/src/main/java/dev/engine_room/flywheel/impl/mixin/LevelRendererMixin.java)
- [BlockEntityMixin.java](file://common/src/main/java/dev/engine_room/flywheel/impl/mixin/visualmanage/BlockEntityMixin.java)
- [LevelChunkMixin.java](file://common/src/main/java/dev/engine_room/flywheel/impl/mixin/visualmanage/LevelChunkMixin.java)

章节来源
- [FlywheelNeoForge.java](file://neoforge/src/main/java/dev/engine_room/flywheel/impl/FlywheelNeoForge.java)
- [neoforge.mods.toml](file://neoforge/src/main/resources/META-INF/neoforge.mods.toml)
- [flywheel.impl.neoforge.mixins.json](file://neoforge/src/main/resources/flywheel.impl.neoforge.mixins.json)

## 核心组件
- 模组入口与生命周期
  - FlywheelNeoForge：作为 NeoForge 模组入口，负责订阅 Forge 生命周期事件、启动 Flywheel 初始化、注册命令与调试入口。
  - FlwImplXplatImpl / FlwLibXplatImpl：封装跨平台初始化与销毁逻辑，屏蔽 Forge 差异。
- 配置管理
  - NeoForgeFlwConfig：将 Flywheel 配置项绑定到 Forge 配置文件，支持运行时读取与热重载。
- 事件系统与渲染集成
  - MinecraftMixin：注入客户端主循环，触发 Flywheel 的帧更新与渲染同步。
  - VisualizationEventHandler：统一处理可视化相关事件（区块加载、实体渲染等），驱动 Flywheel 的可视化管理。
  - LevelRendererMixin / BlockEntityMixin / LevelChunkMixin：在常见渲染路径上插入 Flywheel 的绘制与状态更新。
- 后端与资源重载
  - FlwBackendXplatImpl：后端跨平台实现，对接 Forge 的资源重载流程。
  - FlwProgramsReloader：监听资源重载事件，重建着色器程序与管线缓存。

章节来源
- [FlwImplXplatImpl.java](file://neoforge/src/main/java/dev/engine_room/flywheel/impl/FlwImplXplatImpl.java)
- [FlwLibXplatImpl.java](file://neoforge/src/main/java/dev/engine_room/flywheel/impl/FlwLibXplatImpl.java)
- [NeoForgeFlwConfig.java](file://neoforge/src/main/java/dev/engine_room/flywheel/impl/NeoForgeFlwConfig.java)
- [MinecraftMixin.java](file://neoforge/src/main/java/dev/engine_room/flywheel/impl/mixin/neoforge/MinecraftMixin.java)
- [VisualizationEventHandler.java](file://common/src/main/java/dev/engine_room/flywheel/impl/visualization/VisualizationEventHandler.java)
- [LevelRendererMixin.java](file://common/src/main/java/dev/engine_room/flywheel/impl/mixin/LevelRendererMixin.java)
- [BlockEntityMixin.java](file://common/src/main/java/dev/engine_room/flywheel/impl/mixin/visualmanage/BlockEntityMixin.java)
- [LevelChunkMixin.java](file://common/src/main/java/dev/engine_room/flywheel/impl/mixin/visualmanage/LevelChunkMixin.java)
- [FlwBackendXplatImpl.java](file://neoforge/src/backend/java/dev/engine_room/flywheel/backend/FlwBackendXplatImpl.java)
- [FlwProgramsReloader.java](file://neoforge/src/backend/java/dev/engine_room/flywheel/backend/compile/FlwProgramsReloader.java)

## 架构总览
下图展示 Forge 环境下 Flywheel 的整体交互：模组入口订阅生命周期事件，初始化跨平台实现；渲染阶段通过 Mixin 注入客户端主循环与渲染管线；资源重载时重建着色器与管线；配置由 Forge 配置系统统一管理。

```mermaid
sequenceDiagram
participant Forge as "Forge 加载器"
participant Mod as "FlywheelNeoForge"
participant Xplat as "FlwImplXplatImpl"
participant Backend as "FlwBackendXplatImpl"
participant Reload as "FlwProgramsReloader"
participant Render as "LevelRendererMixin"
participant Visual as "VisualizationEventHandler"
Forge->>Mod : "模组构造与初始化"
Mod->>Xplat : "初始化 Flywheel 引擎"
Xplat->>Backend : "创建并配置后端"
Forge-->>Mod : "客户端就绪"
Mod->>Render : "注册渲染混入"
Mod->>Visual : "注册可视化事件处理器"
Forge-->>Reload : "资源重载开始/结束"
Reload->>Backend : "重建着色器与管线"
Render-->>Visual : "帧渲染中触发可视化更新"
```

图表来源
- [FlywheelNeoForge.java](file://neoforge/src/main/java/dev/engine_room/flywheel/impl/FlywheelNeoForge.java)
- [FlwImplXplatImpl.java](file://neoforge/src/main/java/dev/engine_room/flywheel/impl/FlwImplXplatImpl.java)
- [FlwBackendXplatImpl.java](file://neoforge/src/backend/java/dev/engine_room/flywheel/backend/FlwBackendXplatImpl.java)
- [FlwProgramsReloader.java](file://neoforge/src/backend/java/dev/engine_room/flywheel/backend/compile/FlwProgramsReloader.java)
- [LevelRendererMixin.java](file://common/src/main/java/dev/engine_room/flywheel/impl/mixin/LevelRendererMixin.java)
- [VisualizationEventHandler.java](file://common/src/main/java/dev/engine_room/flywheel/impl/visualization/VisualizationEventHandler.java)

## 详细组件分析

### 模组入口与生命周期管理
- 职责
  - 订阅 Forge 生命周期事件（构造、初始化、客户端就绪、资源重载）
  - 调用跨平台实现完成引擎初始化与销毁
  - 注册命令行与调试入口
- 关键点
  - 使用 Forge 事件总线进行解耦
  - 确保在客户端线程执行渲染相关操作
  - 按顺序执行：先初始化后端，再注册渲染混入与事件处理器

```mermaid
classDiagram
class FlywheelNeoForge {
+构造函数()
+onInitialize()
+onClientSetup()
+onResourceReload()
+registerCommands()
}
class FlwImplXplatImpl {
+initialize()
+shutdown()
}
class NeoForgeFlwConfig {
+load()
+save()
+reload()
}
FlywheelNeoForge --> FlwImplXplatImpl : "初始化/销毁"
FlywheelNeoForge --> NeoForgeFlwConfig : "读取/保存配置"
```

图表来源
- [FlywheelNeoForge.java](file://neoforge/src/main/java/dev/engine_room/flywheel/impl/FlywheelNeoForge.java)
- [FlwImplXplatImpl.java](file://neoforge/src/main/java/dev/engine_room/flywheel/impl/FlwImplXplatImpl.java)
- [NeoForgeFlwConfig.java](file://neoforge/src/main/java/dev/engine_room/flywheel/impl/NeoForgeFlwConfig.java)

章节来源
- [FlywheelNeoForge.java](file://neoforge/src/main/java/dev/engine_room/flywheel/impl/FlywheelNeoForge.java)
- [NeoForgeFlwConfig.java](file://neoforge/src/main/java/dev/engine_room/flywheel/impl/NeoForgeFlwConfig.java)

### 事件系统适配与渲染管线集成
- 客户端主循环注入
  - MinecraftMixin：在每帧渲染前后触发 Flywheel 的帧更新与同步，保证与客户端渲染线程一致。
- 可视化事件处理
  - VisualizationEventHandler：统一处理区块加载、实体渲染、光照更新等事件，驱动 Flywheel 的可视化管理器。
- 渲染混入
  - LevelRendererMixin：在世界渲染阶段插入 Flywheel 的绘制调用与状态设置。
  - BlockEntityMixin / LevelChunkMixin：在方块实体与区块渲染路径上插入必要的更新与提交。

```mermaid
flowchart TD
Start(["帧开始"]) --> CheckReload{"是否资源重载?"}
CheckReload --> |是| Rebuild["重建着色器与管线"]
CheckReload --> |否| Update["更新可视化状态"]
Update --> Draw["执行 Flywheel 绘制"]
Rebuild --> Update
Draw --> End(["帧结束"])
```

图表来源
- [MinecraftMixin.java](file://neoforge/src/main/java/dev/engine_room/flywheel/impl/mixin/neoforge/MinecraftMixin.java)
- [VisualizationEventHandler.java](file://common/src/main/java/dev/engine_room/flywheel/impl/visualization/VisualizationEventHandler.java)
- [LevelRendererMixin.java](file://common/src/main/java/dev/engine_room/flywheel/impl/mixin/LevelRendererMixin.java)
- [BlockEntityMixin.java](file://common/src/main/java/dev/engine_room/flywheel/impl/mixin/visualmanage/BlockEntityMixin.java)
- [LevelChunkMixin.java](file://common/src/main/java/dev/engine_room/flywheel/impl/mixin/visualmanage/LevelChunkMixin.java)

章节来源
- [MinecraftMixin.java](file://neoforge/src/main/java/dev/engine_room/flywheel/impl/mixin/neoforge/MinecraftMixin.java)
- [VisualizationEventHandler.java](file://common/src/main/java/dev/engine_room/flywheel/impl/visualization/VisualizationEventHandler.java)
- [LevelRendererMixin.java](file://common/src/main/java/dev/engine_room/flywheel/impl/mixin/LevelRendererMixin.java)
- [BlockEntityMixin.java](file://common/src/main/java/dev/engine_room/flywheel/impl/mixin/visualmanage/BlockEntityMixin.java)
- [LevelChunkMixin.java](file://common/src/main/java/dev/engine_room/flywheel/impl/mixin/visualmanage/LevelChunkMixin.java)

### 资源重载与着色器重建
- 事件监听
  - EndClientResourceReloadEvent / ReloadLevelRendererEvent：在资源重载结束时触发重建流程。
- 重建流程
  - FlwProgramsReloader：清理旧管线与着色器缓存，重新编译与链接，确保与新的资源一致。
  - FlwBackendXplatImpl：协调后端资源的重建与同步。

```mermaid
sequenceDiagram
participant Forge as "Forge 资源重载"
participant Reloader as "FlwProgramsReloader"
participant Backend as "FlwBackendXplatImpl"
participant Cache as "着色器/管线缓存"
Forge-->>Reloader : "资源重载结束事件"
Reloader->>Cache : "清理旧缓存"
Reloader->>Backend : "请求重建管线"
Backend-->>Reloader : "返回新管线句柄"
Reloader->>Cache : "写入新缓存"
Reloader-->>Forge : "完成重建"
```

图表来源
- [FlwProgramsReloader.java](file://neoforge/src/backend/java/dev/engine_room/flywheel/backend/compile/FlwProgramsReloader.java)
- [FlwBackendXplatImpl.java](file://neoforge/src/backend/java/dev/engine_room/flywheel/backend/FlwBackendXplatImpl.java)
- [EndClientResourceReloadEvent.java](file://neoforge/src/api/java/dev/engine_room/flywheel/api/event/EndClientResource重载事件.java)
- [ReloadLevelRendererEvent.java](file://neoforge/src/api/java/dev/engine_room/flywheel/api/event/ReloadLevelRendererEvent.java)

章节来源
- [FlwProgramsReloader.java](file://neoforge/src/backend/java/dev/engine_room/flywheel/backend/compile/FlwProgramsReloader.java)
- [FlwBackendXplatImpl.java](file://neoforge/src/backend/java/dev/engine_room/flywheel/backend/FlwBackendXplatImpl.java)

### 配置管理与 Forge 版本检测
- 配置绑定
  - NeoForgeFlwConfig：将 Flywheel 的配置项映射到 Forge 配置文件，支持加载、保存与热重载。
- 版本检测与依赖
  - neoforge.mods.toml：声明模组元数据、依赖与版本约束，确保运行环境与 Forge/NeoForge 版本匹配。
- 依赖注入
  - 通过 Forge 的事件总线与注解机制进行解耦注入，避免硬编码耦合。

```mermaid
classDiagram
class NeoForgeFlwConfig {
+load()
+save()
+reload()
}
class ModsToml {
+modId
+version
+dependencies
}
NeoForgeFlwConfig --> ModsToml : "读取版本与依赖"
```

图表来源
- [NeoForgeFlwConfig.java](file://neoforge/src/main/java/dev/engine_room/flywheel/impl/NeoForgeFlwConfig.java)
- [neoforge.mods.toml](file://neoforge/src/main/resources/META-INF/neoforge.mods.toml)

章节来源
- [NeoForgeFlwConfig.java](file://neoforge/src/main/java/dev/engine_room/flywheel/impl/NeoForgeFlwConfig.java)
- [neoforge.mods.toml](file://neoforge/src/main/resources/META-INF/neoforge.mods.toml)

### Forge 特有渲染管线集成点
- 世界渲染事件
  - LevelRendererMixin：在世界渲染阶段插入 Flywheel 的绘制调用，确保与原版渲染顺序一致。
- 区块加载事件
  - LevelChunkMixin：在区块加载/卸载时更新 Flywheel 的可视化管理，避免无效绘制。
- 实体渲染钩子
  - BlockEntityMixin：在方块实体渲染路径上插入必要的状态更新与提交。

章节来源
- [LevelRendererMixin.java](file://common/src/main/java/dev/engine_room/flywheel/impl/mixin/LevelRendererMixin.java)
- [LevelChunkMixin.java](file://common/src/main/java/dev/engine_room/flywheel/impl/mixin/visualmanage/LevelChunkMixin.java)
- [BlockEntityMixin.java](file://common/src/main/java/dev/engine_room/flywheel/impl/mixin/visualmanage/BlockEntityMixin.java)

### 在 Forge 环境中注册与使用 Flywheel API 的实践
- 初始化顺序
  - 在模组构造后尽早初始化 Flywheel，确保后续渲染与事件可用。
- 事件订阅
  - 使用 Forge 事件总线订阅资源重载与渲染相关事件，触发 Flywheel 的重建与更新。
- 配置读写
  - 通过 NeoForgeFlwConfig 读取与保存配置，支持运行时调整。
- 渲染调用
  - 在合适的渲染阶段（如世界渲染）调用 Flywheel 的绘制接口，避免在主线程之外执行。

章节来源
- [FlwImplXplatImpl.java](file://neoforge/src/main/java/dev/engine_room/flywheel/impl/FlwImplXplatImpl.java)
- [FlwApiLinkImpl.java](file://common/src/main/java/dev/engine_room/flywheel/impl/FlwApiLinkImpl.java)
- [BackendManagerImpl.java](file://common/src/main/java/dev/engine_room/flywheel/impl/BackendManagerImpl.java)

## 依赖关系分析
- 模组清单与版本约束
  - neoforge.mods.toml：声明模组 ID、版本、依赖与版本范围，确保与 Forge/NeoForge 兼容。
- Mixin 映射
  - flywheel.impl.neoforge.mixins.json：定义 Mixin 目标类与方法，确保注入点有效。
- 内部依赖
  - common 模块提供核心实现与 Mixin，neoforge 模块仅做平台适配与事件绑定。

```mermaid
graph TB
Toml["neoforge.mods.toml"] --> Mod["FlywheelNeoForge"]
Mixins["flywheel.impl.neoforge.mixins.json"] --> Inject["Mixin 注入点"]
Common["common 模块"] --> Impl["FlwImplXplatImpl / FlwApiLinkImpl"]
Impl --> Backend["FlwBackendXplatImpl"]
```

图表来源
- [neoforge.mods.toml](file://neoforge/src/main/resources/META-INF/neoforge.mods.toml)
- [flywheel.impl.neoforge.mixins.json](file://neoforge/src/main/resources/flywheel.impl.neoforge.mixins.json)
- [FlwImplXplatImpl.java](file://neoforge/src/main/java/dev/engine_room/flywheel/impl/FlwImplXplatImpl.java)
- [FlwApiLinkImpl.java](file://common/src/main/java/dev/engine_room/flywheel/impl/FlwApiLinkImpl.java)
- [FlwBackendXplatImpl.java](file://neoforge/src/backend/java/dev/engine_room/flywheel/backend/FlwBackendXplatImpl.java)

章节来源
- [neoforge.mods.toml](file://neoforge/src/main/resources/META-INF/neoforge.mods.toml)
- [flywheel.impl.neoforge.mixins.json](file://neoforge/src/main/resources/flywheel.impl.neoforge.mixins.json)

## 性能考量
- 资源重载开销
  - 着色器与管线重建可能带来卡顿，建议在资源重载结束后批量处理，避免频繁重建。
- 渲染同步
  - 确保所有渲染调用在客户端线程执行，避免并发访问导致的性能下降或崩溃。
- 可视化管理
  - 合理使用区块与实体跟踪，减少不必要的更新与绘制。

[本节为通用指导，不直接分析具体文件]

## 故障排查指南
- 常见问题
  - 资源重载后着色器失效：检查 FlwProgramsReloader 是否正确监听资源重载事件并完成重建。
  - 渲染错乱或崩溃：确认 Mixin 注入点是否与当前 Minecraft/Forge 版本匹配。
  - 配置未生效：验证 NeoForgeFlwConfig 的加载与保存路径是否正确。
- 诊断步骤
  - 查看 Forge 日志，定位异常堆栈
  - 逐步禁用其他模组，排除冲突
  - 使用 Flywheel 调试命令输出状态信息

章节来源
- [FlwProgramsReloader.java](file://neoforge/src/backend/java/dev/engine_room/flywheel/backend/compile/FlwProgramsReloader.java)
- [NeoForgeFlwConfig.java](file://neoforge/src/main/java/dev/engine_room/flywheel/impl/NeoForgeFlwConfig.java)

## 结论
Flywheel 在 Forge/NeoForge 环境中的兼容性层通过清晰的模块化设计、事件驱动的初始化与渲染集成、以及完善的资源重载与配置管理，实现了稳定高效的渲染扩展。遵循本文档的实践要点与注意事项，可在 Forge 环境中正确集成并使用 Flywheel API，同时规避常见兼容性问题。

[本节为总结性内容，不直接分析具体文件]

## 附录
- 参考文件
  - [pack.mcmeta](file://neoforge/src/main/resources/pack.mcmeta)：资源包元数据，确保资源路径与命名规范。

[本节为补充信息，不直接分析具体文件]