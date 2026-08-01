# Fabric集成

<cite>
**本文引用的文件**   
- [README.md](file://README.md)
- [build.gradle.kts](file://build.gradle.kts)
- [gradle.properties](file://gradle.properties)
- [build.yml](file://.github/workflows/build.yml)
- [FlwImpl.java](file://common/src/main/java/dev/engine_room/flywheel/impl/FlwImpl.java)
- [FlwImplXplat.java](file://common/src/main/java/dev/engine_room/flywheel/impl/FlwImplXplat.java)
- [CompatMod.java](file://common/src/main/java/dev/engine_room/flywheel/impl/compat/CompatMod.java)
- [SodiumCompat.java](file://common/src/main/java/dev/engine_room/flywheel/impl/compat/SodiumCompat.java)
- [IrisCompat.java](file://common/src/main/java/dev/engine_room/flywheel/impl/compat/IrisCompat.java)
- [neoforge.mods.toml](file://neoforge/src/main/resources/META-INF/neoforge.mods.toml)
</cite>

## 目录
1. [简介](#简介)
2. [项目结构](#项目结构)
3. [核心组件](#核心组件)
4. [架构总览](#架构总览)
5. [详细组件分析](#详细组件分析)
6. [依赖分析](#依赖分析)
7. [性能考量](#性能考量)
8. [故障排查指南](#故障排查指南)
9. [结论](#结论)
10. [附录](#附录)

## 简介
本文件面向希望在Fabric平台集成Flywheel的开发者，系统阐述Flywheel在Fabric平台的集成架构、适配层设计、与Sodium/Iris等性能优化模组的兼容性实现（条件加载与特性检测）、事件系统与生命周期管理要点，并提供Fabric模组开发示例（mod.json配置、依赖管理与版本兼容性）以及Fabric特定的调试方法与性能分析工具使用指南。文档内容基于仓库现有代码与构建配置进行归纳总结，确保与实际实现一致。

## 项目结构
Flywheel采用“通用API + 后端实现 + 平台适配”的分层组织方式：
- common模块提供跨平台的API与核心实现，包含渲染后端、可视化、任务执行、布局与材质等。
- neoforge模块提供NeoForge平台的入口、Mixin配置与依赖声明。
- fabric目录当前为空，表明Fabric平台的具体实现尚未在该分支中落地或位于其他位置。
- 构建脚本与CI流程定义了多平台测试矩阵，包含Fabric环境。

```mermaid
graph TB
subgraph "通用层(common)"
API["API与核心实现<br/>backend/visual/task/layout/material"]
IMPL["平台无关实现<br/>FlwImpl, FlwImplXplat接口"]
COMPAT["兼容层<br/>Sodium/Iris/Optifine"]
end
subgraph "平台适配"
NEOFORGE["NeoForge实现<br/>入口类、Mixin、mods.toml"]
FABRIC["Fabric实现<br/>待补充(当前目录为空)"]
end
API --> IMPL
IMPL --> COMPAT
IMPL --> NEOFORGE
IMPL --> FABRIC
```

图表来源
- [FlwImpl.java:1-29](file://common/src/main/java/dev/engine_room/flywheel/impl/FlwImpl.java#L1-L29)
- [FlwImplXplat.java:1-17](file://common/src/main/java/dev/engine_room/flywheel/impl/FlwImplXplat.java#L1-L17)
- [neoforge.mods.toml:1-40](file://neoforge/src/main/resources/META-INF/neoforge.mods.toml#L1-L40)

章节来源
- [README.md:1-65](file://README.md#L1-L65)
- [build.gradle.kts:1-15](file://build.gradle.kts#L1-L15)
- [gradle.properties:1-42](file://gradle.properties#L1-L42)

## 核心组件
- 初始化与日志
  - FlwImpl负责统一初始化后端与注册表冻结，暴露日志器供各模块使用。
- 平台抽象接口
  - FlwImplXplat定义跨平台能力：模组加载检测、重载事件分发、版本字符串获取、配置读取。
- 兼容层
  - CompatMod枚举通过FlwImplXplat.isModLoaded进行条件加载检测。
  - SodiumCompat与IrisCompat分别封装对Sodium与Iris的条件调用与状态查询。

章节来源
- [FlwImpl.java:1-29](file://common/src/main/java/dev/engine_room/flywheel/impl/FlwImpl.java#L1-L29)
- [FlwImplXplat.java:1-17](file://common/src/main/java/dev/engine_room/flywheel/impl/FlwImplXplat.java#L1-L17)
- [CompatMod.java:1-17](file://common/src/main/java/dev/engine_room/flywheel/impl/compat/CompatMod.java#L1-L17)
- [SodiumCompat.java:1-61](file://common/src/main/java/dev/engine_room/flywheel/impl/compat/SodiumCompat.java#L1-L61)
- [IrisCompat.java:1-46](file://common/src/main/java/dev/engine_room/flywheel/impl/compat/IrisCompat.java#L1-L46)

## 架构总览
Flywheel在Fabric平台的集成遵循“API-实现-平台适配”的清晰分层：
- API层：对外暴露统一的渲染与可视化接口。
- 实现层：通用后端、资源编译、实例化、可视化管理等。
- 平台适配层：通过FlwImplXplat接口注入具体平台能力（如Fabric下的模组检测、事件分发）。
- 兼容层：针对Sodium/Iris等第三方渲染优化模组进行条件加载与特性检测，避免冲突并提升性能。

```mermaid
classDiagram
class FlwImpl {
+LOGGER
+CONFIG_LOGGER
+init()
+freezeRegistries()
}
class FlwImplXplat {
<<interface>>
+isModLoaded(modId) boolean
+dispatchReloadLevelRendererEvent(level) void
+getVersionStr() String
+getConfig() FlwConfig
}
class CompatMod {
+id String
+isLoaded boolean
}
class SodiumCompat {
+ACTIVE boolean
+onSetBlockEntityVisualizer(...) Object
}
class IrisCompat {
+ACTIVE boolean
+isShaderPackInUse() boolean
+isRenderingShadowPass() boolean
}
FlwImplXplat <|.. FlwImpl : "由平台实现注入"
SodiumCompat --> CompatMod : "检测是否加载"
IrisCompat --> CompatMod : "检测是否加载"
```

图表来源
- [FlwImpl.java:1-29](file://common/src/main/java/dev/engine_room/flywheel/impl/FlwImpl.java#L1-L29)
- [FlwImplXplat.java:1-17](file://common/src/main/java/dev/engine_room/flywheel/impl/FlwImplXplat.java#L1-L17)
- [CompatMod.java:1-17](file://common/src/main/java/dev/engine_room/flywheel/impl/compat/CompatMod.java#L1-L17)
- [SodiumCompat.java:1-61](file://common/src/main/java/dev/engine_room/flywheel/impl/compat/SodiumCompat.java#L1-L61)
- [IrisCompat.java:1-46](file://common/src/main/java/dev/engine_room/flywheel/impl/compat/IrisCompat.java#L1-L46)

## 详细组件分析

### 初始化与生命周期
- FlwImpl.init()负责启动后端与配置初始化；freezeRegistries()用于冻结注册表，保证渲染期稳定性。
- FlwImplXplat作为平台抽象，由具体平台（Fabric/NeoForge）提供实现并通过依赖注入加载。

```mermaid
sequenceDiagram
participant MC as "Minecraft客户端"
participant FLW as "FlwImpl"
participant XPLAT as "FlwImplXplat"
participant BACKEND as "后端初始化"
MC->>FLW : 调用 init()
FLW->>BACKEND : 初始化后端(BackendManagerImpl.init())
FLW->>BACKEND : 设置后端配置(FlwConfig.backendConfig())
FLW->>FLW : freezeRegistries()
Note over FLW,BACKEND : 完成初始化，准备渲染管线
```

图表来源
- [FlwImpl.java:17-27](file://common/src/main/java/dev/engine_room/flywheel/impl/FlwImpl.java#L17-L27)

章节来源
- [FlwImpl.java:1-29](file://common/src/main/java/dev/engine_room/flywheel/impl/FlwImpl.java#L1-L29)
- [FlwImplXplat.java:1-17](file://common/src/main/java/dev/engine_room/flywheel/impl/FlwImplXplat.java#L1-L17)

### 兼容层：Sodium与Iris
- 条件加载：CompatMod通过FlwImplXplat.isModLoaded检测模组是否已加载，从而决定后续功能是否启用。
- Sodium集成：SodiumCompat在设置方块实体可视化器时，根据旧/新可视化器状态添加或移除Sodium的渲染谓词，避免重复绘制。
- Iris集成：IrisCompat提供着色器包使用状态与阴影通道渲染状态的查询，便于在特定渲染阶段调整行为。

```mermaid
flowchart TD
Start(["进入 onSetBlockEntityVisualizer"]) --> CheckActive{"Sodium已加载?"}
CheckActive --> |否| ReturnNull["返回 null"]
CheckActive --> |是| CompareOldNew{"old == null && new != null ?"}
CompareOldNew --> |是| AddPredicate["添加渲染谓词"]
CompareOldNew --> |否| CompareOldNotNull{"old != null && new == null ?"}
CompareOldNotNull --> |是| RemovePredicate["移除渲染谓词"]
CompareOldNotNull --> |否| KeepPredicate["保持原谓词"]
AddPredicate --> End(["结束"])
RemovePredicate --> End
KeepPredicate --> End
ReturnNull --> End
```

图表来源
- [SodiumCompat.java:26-47](file://common/src/main/java/dev/engine_room/flywheel/impl/compat/SodiumCompat.java#L26-L47)

章节来源
- [CompatMod.java:1-17](file://common/src/main/java/dev/engine_room/flywheel/impl/compat/CompatMod.java#L1-L17)
- [SodiumCompat.java:1-61](file://common/src/main/java/dev/engine_room/flywheel/impl/compat/SodiumCompat.java#L1-L61)
- [IrisCompat.java:1-46](file://common/src/main/java/dev/engine_room/flywheel/impl/compat/IrisCompat.java#L1-L46)

### 事件系统与生命周期管理
- 平台抽象：FlwImplXplat.dispatchReloadLevelRendererEvent用于分发“重载关卡渲染器”事件，具体实现由各平台提供。
- 生命周期：在客户端初始化阶段，FlwImpl完成后端与配置初始化；在需要时冻结注册表以确保一致性。

```mermaid
sequenceDiagram
participant Client as "客户端"
participant Xplat as "FlwImplXplat"
participant Level as "ClientLevel"
Client->>Xplat : dispatchReloadLevelRendererEvent(Level)
Xplat-->>Client : 事件分发完成
```

图表来源
- [FlwImplXplat.java:11-11](file://common/src/main/java/dev/engine_room/flywheel/impl/FlwImplXplat.java#L11-L11)

章节来源
- [FlwImplXplat.java:1-17](file://common/src/main/java/dev/engine_room/flywheel/impl/FlwImplXplat.java#L1-L17)

### Fabric模组基本结构与入口点
- 当前fabric目录为空，说明该分支未包含Fabric入口类与mod.json配置。
- 参考NeoForge的mods.toml结构，可在Fabric下创建对应的mod.json以声明模组元数据、依赖与Mixin配置。
- 建议在Fabric入口类中调用FlwImpl.init()完成初始化，并在适当时机触发重载事件。

章节来源
- [neoforge.mods.toml:1-40](file://neoforge/src/main/resources/META-INF/neoforge.mods.toml#L1-L40)

## 依赖分析
- 构建与版本
  - gradle.properties集中管理Minecraft、NeoForge、Sodium、Iris等依赖版本范围。
  - CI工作流(build.yml)定义了Fabric与NeoForge双平台测试矩阵，支持Fabric API版本参数传递。
- 运行时依赖
  - 兼容层通过FlwImplXplat.isModLoaded进行条件加载，避免强依赖导致崩溃。
  - 可选依赖（如Embeddium）在NeoForge mods.toml中标记为optional。

```mermaid
graph LR
GRADLE["gradle.properties<br/>版本范围与依赖声明"] --> BUILD["构建产物"]
CI[".github/workflows/build.yml<br/>Fabric/NeoForge测试矩阵"] --> RUNTIME["运行环境"]
COMPAT["兼容层<br/>Sodium/Iris"] --> RUNTIME
MODMETA["mods.toml/mod.json<br/>模组元数据与依赖"] --> RUNTIME
```

图表来源
- [gradle.properties:1-42](file://gradle.properties#L1-L42)
- [build.yml:47-84](file://.github/workflows/build.yml#L47-L84)
- [neoforge.mods.toml:1-40](file://neoforge/src/main/resources/META-INF/neoforge.mods.toml#L1-L40)

章节来源
- [gradle.properties:1-42](file://gradle.properties#L1-L42)
- [build.yml:47-84](file://.github/workflows/build.yml#L47-L84)
- [neoforge.mods.toml:1-40](file://neoforge/src/main/resources/META-INF/neoforge.mods.toml#L1-L40)

## 性能考量
- 条件加载与特性检测：通过CompatMod与SodiumCompat/IrisCompat仅在目标模组存在时启用相关逻辑，减少不必要的开销。
- 渲染阶段控制：IrisCompat提供着色器包与阴影通道状态查询，有助于在关键渲染路径中进行优化。
- 注册表冻结：在初始化后冻结注册表，避免运行时变更导致的额外同步与校验成本。

[本节为通用指导，不直接分析具体文件]

## 故障排查指南
- 日志定位
  - FlwImpl.LOGGER与CONFIG_LOGGER可用于输出关键初始化与配置信息，便于定位问题。
- 兼容性问题
  - 若Sodium/Iris未正确加载，检查FlwImplXplat.isModLoaded的实现是否正确返回目标模组ID。
  - 确认SodiumCompat谓词添加/移除逻辑未被误用（新旧可视化器状态需匹配）。
- 构建与CI
  - 验证gradle.properties中的版本范围与CI矩阵参数是否正确，确保Fabric API版本传入无误。

章节来源
- [FlwImpl.java:11-12](file://common/src/main/java/dev/engine_room/flywheel/impl/FlwImpl.java#L11-L12)
- [SodiumCompat.java:26-47](file://common/src/main/java/dev/engine_room/flywheel/impl/compat/SodiumCompat.java#L26-L47)
- [build.yml:47-84](file://.github/workflows/build.yml#L47-L84)

## 结论
Flywheel在Fabric平台的集成遵循清晰的API-实现-平台适配分层，通过FlwImplXplat抽象平台能力，借助兼容层实现与Sodium/Iris的条件加载与特性检测。尽管当前fabric目录为空，但已有足够的抽象与接口支撑Fabric实现的快速落地。建议按此架构完善Fabric入口、mod.json与事件分发，确保与性能优化模组的良好兼容。

[本节为总结性内容，不直接分析具体文件]

## 附录
- Fabric模组开发示例要点
  - mod.json：声明模组ID、名称、版本、描述、作者、依赖（minecraft、fabric-api等），并配置Mixin。
  - 入口类：在Fabric初始化阶段调用FlwImpl.init()，必要时触发重载事件。
  - 依赖管理：在Gradle中引入flywheel-fabric-api与flywheel-fabric依赖，版本范围与Minecraft版本对齐。
  - 版本兼容性：通过flwImplXplat.isModLoaded检测可选依赖（Sodium/Iris），避免强耦合。
- Fabric调试与性能分析
  - 使用SLF4J日志器输出关键路径信息。
  - 结合Fabric API提供的调试工具与Profiler，定位渲染瓶颈。
  - 在CI中复用build.yml的Fabric测试矩阵，确保多版本兼容性。

[本节为概念性指导，不直接分析具体文件]