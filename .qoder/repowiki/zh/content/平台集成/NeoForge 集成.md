# NeoForge 集成

<cite>
**本文引用的文件**   
- [FlywheelNeoForge.java](file://neoforge/src/main/java/dev/engine_room/flywheel/impl/FlywheelNeoForge.java)
- [NeoForgeFlwConfig.java](file://neoforge/src/main/java/dev/engine_room/flywheel/impl/NeoForgeFlwConfig.java)
- [FlwCommands.java](file://neoforge/src/main/java/dev/engine_room/flywheel/impl/FlwCommands.java)
- [BackendArgument.java](file://common/src/main/java/dev/engine_room/flywheel/impl/BackendArgument.java)
- [DebugModeArgument.java](file://common/src/main/java/dev/engine_room/flywheel/impl/DebugModeArgument.java)
- [LightSmoothnessArgument.java](file://common/src/main/java/dev/engine_room/flywheel/impl/LightSmoothnessArgument.java)
- [EndClientResourceReloadEvent.java](file://neoforge/src/api/java/dev/engine_room/flywheel/api/event/EndClientResourceReloadEvent.java)
- [ReloadLevelRendererEvent.java](file://neoforge/src/api/java/dev/engine_room/flywheel/api/event/ReloadLevelRendererEvent.java)
- [FlwProgramsReloader.java](file://neoforge/src/backend/java/dev/engine_room/flywheel/backend/compile/FlwProgramsReloader.java)
- [FlwImplXplatImpl.java](file://neoforge/src/main/java/dev/engine_room/flywheel/impl/FlwImplXplatImpl.java)
- [FlwImpl.java](file://common/src/main/java/dev/engine_room/flywheel/impl/FlwImpl.java)
- [FlwConfig.java](file://common/src/main/java/dev/engine_room/flywheel/impl/FlwConfig.java)
- [FlwDebugInfo.java](file://common/src/main/java/dev/engine_room/flywheel/impl/FlwDebugInfo.java)
- [neoforge.mods.toml](file://neoforge/src/main/resources/META-INF/neoforge.mods.toml)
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
本文件面向在 NeoForge 平台上集成 Flywheel 的开发者，系统性说明模组注册机制、生命周期管理、事件处理系统、配置管理、命令参数注册、崩溃报告集成与调试信息显示等关键主题。文档以代码级事实为依据，辅以可视化图示，帮助读者快速理解并正确集成。

## 项目结构
NeoForge 平台相关代码主要位于 neoforge 模块中，包含：
- 模组入口与事件总线绑定（客户端侧）
- 配置系统与后端配置项
- 命令注册与自定义参数类型
- 资源重载监听器
- 跨平台实现桥接

```mermaid
graph TB
subgraph "NeoForge 模块"
A["FlywheelNeoForge.java<br/>模组入口与事件绑定"]
B["NeoForgeFlwConfig.java<br/>配置注册与读取"]
C["FlwCommands.java<br/>命令注册"]
D["FlwProgramsReloader.java<br/>资源重载监听器"]
E["FlwImplXplatImpl.java<br/>跨平台实现"]
end
subgraph "通用实现"
F["FlwImpl.java<br/>初始化与日志"]
G["FlwConfig.java<br/>配置接口"]
H["FlwDebugInfo.java<br/>调试信息"]
I["BackendArgument.java<br/>命令参数"]
J["DebugModeArgument.java<br/>命令参数"]
K["LightSmoothnessArgument.java<br/>命令参数"]
end
A --> B
A --> C
A --> D
A --> E
E --> F
F --> G
C --> I
C --> J
C --> K
A --> H
```

**图表来源** 
- [FlywheelNeoForge.java:33-113](file://neoforge/src/main/java/dev/engine_room/flywheel/impl/FlywheelNeoForge.java#L33-L113)
- [NeoForgeFlwConfig.java:16-119](file://neoforge/src/main/java/dev/engine_room/flywheel/impl/NeoForgeFlwConfig.java#L16-L119)
- [FlwCommands.java:25-117](file://neoforge/src/main/java/dev/engine_room/flywheel/impl/FlwCommands.java#L25-L117)
- [FlwProgramsReloader.java:7-18](file://neoforge/src/backend/java/dev/engine_room/flywheel/backend/compile/FlwProgramsReloader.java#L7-L18)
- [FlwImplXplatImpl.java:8-28](file://neoforge/src/main/java/dev/engine_room/flywheel/impl/FlwImplXplatImpl.java#L8-L28)
- [FlwImpl.java:10-28](file://common/src/main/java/dev/engine_room/flywheel/impl/FlwImpl.java#L10-L28)
- [FlwConfig.java:6-18](file://common/src/main/java/dev/engine_room/flywheel/impl/FlwConfig.java#L6-L18)
- [FlwDebugInfo.java:25-77](file://common/src/main/java/dev/engine_room/flywheel/impl/FlwDebugInfo.java#L25-L77)
- [BackendArgument.java:23-61](file://common/src/main/java/dev/engine_room/flywheel/impl/BackendArgument.java#L23-L61)
- [DebugModeArgument.java:7-14](file://common/src/main/java/dev/engine_room/flywheel/impl/DebugModeArgument.java#L7-L14)
- [LightSmoothnessArgument.java:7-14](file://common/src/main/java/dev/engine_room/flywheel/impl/LightSmoothnessArgument.java#L7-L14)

**章节来源**
- [FlywheelNeoForge.java:33-113](file://neoforge/src/main/java/dev/engine_room/flywheel/impl/FlywheelNeoForge.java#L33-L113)
- [neoforge.mods.toml:1-47](file://neoforge/src/main/resources/META-INF/neoforge.mods.toml#L1-L47)

## 核心组件
- 模组入口与生命周期：FlywheelNeoForge 负责注册配置、事件监听、后端初始化与兼容层启动。
- 配置系统：NeoForgeFlwConfig 提供客户端配置项（后端选择、更新限制、工作线程数、光照平滑度），并通过 ModConfigSpec 注册。
- 事件系统：统一通过 NeoForge 事件总线分发客户端资源重载、等级渲染器重载、实体加入/离开等级、客户端 Tick 等事件。
- 命令系统：FlwCommands 注册 /flywheel 命令族，使用 BackendArgument、DebugModeArgument、LightSmoothnessArgument 作为参数类型。
- 资源重载：FlwProgramsReloader 作为 ResourceManagerReloadListener 参与资源重载流程。
- 跨平台桥接：FlwImplXplatImpl 暴露版本字符串、配置获取、事件派发等能力。

**章节来源**
- [FlywheelNeoForge.java:38-108](file://neoforge/src/main/java/dev/engine_room/flywheel/impl/FlywheelNeoForge.java#L38-L108)
- [NeoForgeFlwConfig.java:16-119](file://neoforge/src/main/java/dev/engine_room/flywheel/impl/NeoForgeFlwConfig.java#L16-L119)
- [FlwCommands.java:29-117](file://neoforge/src/main/java/dev/engine_room/flywheel/impl/FlwCommands.java#L29-L117)
- [FlwProgramsReloader.java:7-18](file://neoforge/src/backend/java/dev/engine_room/flywheel/backend/compile/FlwProgramsReloader.java#L7-L18)
- [FlwImplXplatImpl.java:8-28](file://neoforge/src/main/java/dev/engine_room/flywheel/impl/FlwImplXplatImpl.java#L8-L28)

## 架构总览
下图展示 NeoForge 平台集成的整体交互：模组入口在构造阶段完成配置与事件绑定；游戏事件总线驱动渲染与可视化逻辑；资源重载监听器确保着色器与噪声纹理同步；命令系统提供运行时调试与配置切换。

```mermaid
sequenceDiagram
participant MC as "Minecraft"
participant NEF as "NeoForge 事件总线"
participant MOD as "FlywheelNeoForge"
participant CFG as "NeoForgeFlwConfig"
participant CMD as "FlwCommands"
participant RLR as "FlwProgramsReloader"
participant XPL as "FlwImplXplatImpl"
MC->>MOD : 构造模组实例
MOD->>CFG : registerSpecs(注册配置)
MOD->>NEF : 注册事件监听器
MOD->>XPL : init() 初始化后端
MOD->>MC : 注册崩溃报告回调
Note over NEF,RLR : 资源重载流程
MC->>NEF : RegisterClientReloadListenersEvent
NEF->>RLR : registerReloadListener(...)
MC->>RLR : onResourceManagerReload(...)
Note over NEF,CMD : 命令注册流程
NEF->>CMD : RegisterClientCommandsEvent
CMD->>NEF : 注册 /flywheel 命令族
```

**图表来源** 
- [FlywheelNeoForge.java:38-108](file://neoforge/src/main/java/dev/engine_room/flywheel/impl/FlywheelNeoForge.java#L38-L108)
- [FlwProgramsReloader.java:7-18](file://neoforge/src/backend/java/dev/engine_room/flywheel/backend/compile/FlwProgramsReloader.java#L7-L18)
- [FlwCommands.java:29-117](file://neoforge/src/main/java/dev/engine_room/flywheel/impl/FlwCommands.java#L29-L117)
- [FlwImplXplatImpl.java:8-28](file://neoforge/src/main/java/dev/engine_room/flywheel/impl/FlwImplXplatImpl.java#L8-L28)

## 详细组件分析

### 模组注册与生命周期：FlywheelNeoForge
- 职责
  - 读取模组版本信息
  - 注册 NeoForgeFlwConfig 配置规范
  - 注册实现层、库层与后端层的事件监听器
  - 注册崩溃报告回调，便于定位后端问题
  - 调用 FlwImpl.init() 完成后端初始化
- 关键点
  - 所有事件均绑定到 NeoForge 事件总线或模组事件总线
  - 客户端 Tick、实体加入/离开等级、GUI 调试文本等均由事件驱动
  - 命令参数类型在 FMLCommonSetupEvent 中注册，避免与同步注册表冲突

```mermaid
flowchart TD
Start(["模组构造"]) --> ReadVer["读取模组版本"]
ReadVer --> RegCfg["注册配置规范"]
RegCfg --> RegEvents["注册事件监听器"]
RegEvents --> CrashReg["注册崩溃报告回调"]
CrashReg --> InitBackend["初始化后端(FlwImpl.init)"]
InitBackend --> CompatInit["初始化兼容层"]
CompatInit --> End(["就绪"])
```

**图表来源** 
- [FlywheelNeoForge.java:38-55](file://neoforge/src/main/java/dev/engine_room/flywheel/impl/FlywheelNeoForge.java#L38-L55)

**章节来源**
- [FlywheelNeoForge.java:38-108](file://neoforge/src/main/java/dev/engine_room/flywheel/impl/FlywheelNeoForge.java#L38-L108)

### 事件处理系统
- 客户端资源重载
  - 通过 EndClientResourceReloadEvent 通知后端、渲染缓存与资源持有者进行清理与重建
  - 同时注册 FlwProgramsReloader 作为资源重载监听器，用于重新编译程序与噪声纹理
- 等级渲染器重载
  - ReloadLevelRendererEvent 触发后端 Uniforms 重置与渲染器重载
- 实体加入/离开等级
  - EntityJoinLevelEvent / EntityLeaveLevelEvent 驱动可视化管理器对实体视觉进行增删
- 客户端 Tick
  - LevelTickEvent.Post 驱动可视化系统的客户端 Tick

```mermaid
sequenceDiagram
participant Bus as "NeoForge 事件总线"
participant FLW as "FlywheelNeoForge"
participant BE as "BackendManagerImpl"
participant UNIF as "Uniforms"
participant VIS as "VisualizationEventHandler"
participant RLR as "FlwProgramsReloader"
Bus-->>FLW : EndClientResourceReloadEvent
FLW-->>BE : onEndClientResourceReload(error?)
Bus-->>FLW : RegisterClientReloadListenersEvent
FLW-->>RLR : registerReloadListener(...)
Bus-->>FLW : ReloadLevelRendererEvent
FLW-->>UNIF : onReloadLevelRenderer()
Bus-->>FLW : LevelTickEvent.Post
FLW-->>VIS : onClientTick(MC, level)
Bus-->>FLW : EntityJoinLevelEvent / EntityLeaveLevelEvent
FLW-->>VIS : onEntityJoinLevel / onEntityLeaveLevel
```

**图表来源** 
- [FlywheelNeoForge.java:57-108](file://neoforge/src/main/java/dev/engine_room/flywheel/impl/FlywheelNeoForge.java#L57-L108)
- [FlwProgramsReloader.java:7-18](file://neoforge/src/backend/java/dev/engine_room/flywheel/backend/compile/FlwProgramsReloader.java#L7-L18)

**章节来源**
- [EndClientResourceReloadEvent.java:10-42](file://neoforge/src/api/java/dev/engine_room/flywheel/api/event/EndClientResourceReloadEvent.java#L10-L42)
- [ReloadLevelRendererEvent.java:9-19](file://neoforge/src/api/java/dev/engine_room/flywheel/api/event/ReloadLevelRendererEvent.java#L9-L19)
- [FlywheelNeoForge.java:57-108](file://neoforge/src/main/java/dev/engine_room/flywheel/impl/FlywheelNeoForge.java#L57-L108)

### 配置管理系统：NeoForgeFlwConfig
- 配置项
  - backend：选择后端，支持“DEFAULT”与具体 ResourceLocation
  - limitUpdates：是否启用基于距离的实例更新限制
  - workerThreads：工作线程数量（-1 自动，0 禁用并行）
  - flw_backends.lightSmoothness：着色器光照平滑度（影响性能）
- 行为
  - parseBackend 校验并解析后端 ID，失败时回退默认后端并记录警告
  - registerSpecs 将配置规范注册为客户端配置
  - 通过 FlwConfig.INSTANCE.backend() 等接口对外暴露

```mermaid
classDiagram
class NeoForgeFlwConfig {
+ClientConfig client
+backend() Backend
+limitUpdates() boolean
+workerThreads() int
+backendConfig() BackendConfig
+registerSpecs(context) void
}
class ClientConfig {
+backend : String
+limitUpdates : boolean
+workerThreads : int
+backendConfig : NeoForgeBackendConfig
}
class NeoForgeBackendConfig {
+lightSmoothness : LightSmoothness
+lightSmoothness() LightSmoothness
}
NeoForgeFlwConfig --> ClientConfig : "包含"
ClientConfig --> NeoForgeBackendConfig : "包含"
```

**图表来源** 
- [NeoForgeFlwConfig.java:16-119](file://neoforge/src/main/java/dev/engine_room/flywheel/impl/NeoForgeFlwConfig.java#L16-L119)

**章节来源**
- [NeoForgeFlwConfig.java:16-119](file://neoforge/src/main/java/dev/engine_room/flywheel/impl/NeoForgeFlwConfig.java#L16-L119)
- [FlwConfig.java:6-18](file://common/src/main/java/dev/engine_room/flywheel/impl/FlwConfig.java#L6-L18)

### 命令参数注册与使用
- 参数类型
  - BackendArgument：解析后端 ID，提供补全与示例
  - DebugModeArgument：基于枚举的调试模式参数
  - LightSmoothnessArgument：基于枚举的光照平滑度参数
- 注册时机
  - 在 FMLCommonSetupEvent 中通过 ArgumentTypeInfos.registerByClass 注册，避免与同步注册表冲突
- 使用方式
  - /flywheel backend DEFAULT|<id>：设置后端并刷新渲染器
  - /flywheel limitUpdates on|off：切换更新限制
  - /flywheel lightSmoothness <mode>：切换光照平滑度并清理管线缓存
  - /flywheel debug shader <mode>：设置调试模式
  - /flywheel debug info：输出完整调试信息

```mermaid
sequenceDiagram
participant Player as "玩家"
participant Cmd as "FlwCommands"
participant Arg as "BackendArgument/DebugModeArgument/LightSmoothnessArgument"
participant CFG as "NeoForgeFlwConfig"
participant RL as "LevelRenderer"
Player->>Cmd : /flywheel backend <id>
Cmd->>Arg : parse(id)
Arg-->>Cmd : Backend
Cmd->>CFG : backend.set(id)
Cmd->>RL : allChanged()
Cmd-->>Player : 成功/不可用提示
Player->>Cmd : /flywheel lightSmoothness <mode>
Cmd->>Arg : parse(mode)
Cmd->>CFG : lightSmoothness.set(mode)
Cmd-->>Player : 成功
```

**图表来源** 
- [FlwCommands.java:29-117](file://neoforge/src/main/java/dev/engine_room/flywheel/impl/FlwCommands.java#L29-L117)
- [BackendArgument.java:23-61](file://common/src/main/java/dev/engine_room/flywheel/impl/BackendArgument.java#L23-L61)
- [DebugModeArgument.java:7-14](file://common/src/main/java/dev/engine_room/flywheel/impl/DebugModeArgument.java#L7-L14)
- [LightSmoothnessArgument.java:7-14](file://common/src/main/java/dev/engine_room/flywheel/impl/LightSmoothnessArgument.java#L7-L14)

**章节来源**
- [FlwCommands.java:29-117](file://neoforge/src/main/java/dev/engine_room/flywheel/impl/FlwCommands.java#L29-L117)
- [BackendArgument.java:23-61](file://common/src/main/java/dev/engine_room/flywheel/impl/BackendArgument.java#L23-L61)
- [DebugModeArgument.java:7-14](file://common/src/main/java/dev/engine_room/flywheel/impl/DebugModeArgument.java#L7-L14)
- [LightSmoothnessArgument.java:7-14](file://common/src/main/java/dev/engine_room/flywheel/impl/LightSmoothnessArgument.java#L7-L14)

### 崩溃报告集成与调试信息显示
- 崩溃报告
  - 注册名为“Flywheel Backend”的崩溃可调用项，返回当前后端描述，便于崩溃堆栈定位
- 调试信息
  - CustomizeGuiOverlayEvent.DebugText 中追加 Flywheel 版本、后端、更新限制、可视化统计与内存占用
  - /flywheel debug info 生成结构化 Markdown 风格信息，支持一键复制与跳转 GitHub Issues

```mermaid
flowchart TD
A["CrashReportCallables.registerCrashCallable"] --> B["BackendManagerImpl.getBackendString()"]
C["CustomizeGuiOverlayEvent.DebugText"] --> D["FlwDebugInfo.addDebugInfo(...)"]
E["/flywheel debug info"] --> F["FlwDebugInfo.getDebugCommandInfo()"]
```

**图表来源** 
- [FlywheelNeoForge.java:51-52](file://neoforge/src/main/java/dev/engine_room/flywheel/impl/FlywheelNeoForge.java#L51-L52)
- [FlwDebugInfo.java:25-77](file://common/src/main/java/dev/engine_room/flywheel/impl/FlwDebugInfo.java#L25-L77)

**章节来源**
- [FlywheelNeoForge.java:51-52](file://neoforge/src/main/java/dev/engine_room/flywheel/impl/FlywheelNeoForge.java#L51-L52)
- [FlwDebugInfo.java:25-77](file://common/src/main/java/dev/engine_room/flywheel/impl/FlwDebugInfo.java#L25-L77)

### 资源重载监听器：FlwProgramsReloader
- 作用
  - 在资源重载时重新编译着色器程序与噪声纹理，保证渲染一致性
- 注册
  - 通过 RegisterClientReloadListenersEvent 注册为 ResourceManagerReloadListener

**章节来源**
- [FlwProgramsReloader.java:7-18](file://neoforge/src/backend/java/dev/engine_room/flywheel/backend/compile/FlwProgramsReloader.java#L7-L18)
- [FlywheelNeoForge.java:102-108](file://neoforge/src/main/java/dev/engine_room/flywheel/impl/FlywheelNeoForge.java#L102-L108)

### 跨平台桥接：FlwImplXplatImpl
- 功能
  - isModLoaded：检测模组加载状态
  - dispatchReloadLevelRendererEvent：派发等级渲染器重载事件
  - getVersionStr：获取模组版本字符串
  - getConfig：返回 NeoForgeFlwConfig 实例

**章节来源**
- [FlwImplXplatImpl.java:8-28](file://neoforge/src/main/java/dev/engine_room/flywheel/impl/FlwImplXplatImpl.java#L8-L28)

## 依赖关系分析
- 模组清单
  - 声明 Minecraft 与 NeoForge 依赖，以及可选的 Sodium/Iris 兼容
  - 引入多份 Mixin 配置文件
- 运行时依赖
  - 事件总线驱动各子系统协作
  - 配置系统贯穿后端选择与渲染行为
  - 命令系统依赖参数类型与配置项

```mermaid
graph TB
MOD["neoforge.mods.toml"] --> MC["minecraft"]
MOD --> NEOF["neoforge"]
MOD --> EMB["embeddium (可选)"]
MOD --> SOD["sodium (可选)"]
NEOF --> BUS["NeoForge 事件总线"]
BUS --> FLW["FlywheelNeoForge"]
FLW --> CFG["NeoForgeFlwConfig"]
FLW --> CMD["FlwCommands"]
FLW --> RLR["FlwProgramsReloader"]
```

**图表来源** 
- [neoforge.mods.toml:1-47](file://neoforge/src/main/resources/META-INF/neoforge.mods.toml#L1-L47)
- [FlywheelNeoForge.java:38-108](file://neoforge/src/main/java/dev/engine_room/flywheel/impl/FlywheelNeoForge.java#L38-L108)

**章节来源**
- [neoforge.mods.toml:1-47](file://neoforge/src/main/resources/META-INF/neoforge.mods.toml#L1-L47)

## 性能考虑
- 光照平滑度
  - 高平滑度可能带来显著性能开销，建议根据硬件情况调整
- 更新限制
  - 开启 limitUpdates 可减少远距离实例更新，提升帧率
- 工作线程
  - workerThreads=-1 由框架决定，0 禁用并行，按需求调优
- 管线缓存
  - 更改光照平滑度会清空管线缓存，避免不一致但可能引起短暂卡顿

[本节为通用指导，不直接分析具体文件]

## 故障排查指南
- 常见问题
  - 后端 ID 无效：检查配置中的 backend 值是否为合法 ResourceLocation 或“DEFAULT”
  - 后端不可用：命令会提示实际生效的后端与请求不一致
  - 资源重载后渲染异常：确认 FlwProgramsReloader 已注册并被调用
- 诊断工具
  - /flywheel debug info：收集后端、可视化统计、OpenGL 信息与内存占用
  - CustomizeGuiOverlayEvent.DebugText：实时查看 Flywheel 运行状态
- 崩溃定位
  - 崩溃报告中“Flywheel Backend”条目可直接反映当前后端状态

**章节来源**
- [FlwCommands.java:29-117](file://neoforge/src/main/java/dev/engine_room/flywheel/impl/FlwCommands.java#L29-L117)
- [FlwDebugInfo.java:25-77](file://common/src/main/java/dev/engine_room/flywheel/impl/FlwDebugInfo.java#L25-L77)
- [NeoForgeFlwConfig.java:28-60](file://neoforge/src/main/java/dev/engine_room/flywheel/impl/NeoForgeFlwConfig.java#L28-L60)

## 结论
NeoForge 平台集成通过清晰的事件总线与模块化设计，实现了稳定的生命周期管理、灵活的资源重载、完善的配置系统与强大的调试能力。遵循本文档的实践建议，可在不同硬件与兼容环境下获得稳定高效的渲染体验。

[本节为总结性内容，不直接分析具体文件]

## 附录
- 最佳实践
  - 在 FMLCommonSetupEvent 中注册命令参数类型，避免同步冲突
  - 使用 EndClientResourceReloadEvent 清理与重建资源，确保一致性
  - 合理配置光照平滑度与更新限制，平衡画质与性能
  - 利用 /flywheel debug info 与崩溃报告快速定位问题
- 参考路径
  - 模组入口与事件绑定：[FlywheelNeoForge.java](file://neoforge/src/main/java/dev/engine_room/flywheel/impl/FlywheelNeoForge.java)
  - 配置系统：[NeoForgeFlwConfig.java](file://neoforge/src/main/java/dev/engine_room/flywheel/impl/NeoForgeFlwConfig.java)
  - 命令与参数：[FlwCommands.java](file://neoforge/src/main/java/dev/engine_room/flywheel/impl/FlwCommands.java)、[BackendArgument.java](file://common/src/main/java/dev/engine_room/flywheel/impl/BackendArgument.java)、[DebugModeArgument.java](file://common/src/main/java/dev/engine_room/flywheel/impl/DebugModeArgument.java)、[LightSmoothnessArgument.java](file://common/src/main/java/dev/engine_room/flywheel/impl/LightSmoothnessArgument.java)
  - 资源重载：[FlwProgramsReloader.java](file://neoforge/src/backend/java/dev/engine_room/flywheel/backend/compile/FlwProgramsReloader.java)
  - 跨平台桥接：[FlwImplXplatImpl.java](file://neoforge/src/main/java/dev/engine_room/flywheel/impl/FlwImplXplatImpl.java)
  - 初始化与日志：[FlwImpl.java](file://common/src/main/java/dev/engine_room/flywheel/impl/FlwImpl.java)
  - 配置接口：[FlwConfig.java](file://common/src/main/java/dev/engine_room/flywheel/impl/FlwConfig.java)
  - 调试信息：[FlwDebugInfo.java](file://common/src/main/java/dev/engine_room/flywheel/impl/FlwDebugInfo.java)
  - 模组清单：[neoforge.mods.toml](file://neoforge/src/main/resources/META-INF/neoforge.mods.toml)