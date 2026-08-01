# Gradle构建配置

<cite>
**本文引用的文件**   
- [settings.gradle.kts](file://settings.gradle.kts)
- [build.gradle.kts](file://build.gradle.kts)
- [gradle.properties](file://gradle.properties)
- [buildSrc/build.gradle.kts](file://buildSrc/build.gradle.kts)
- [common/build.gradle.kts](file://common/build.gradle.kts)
- [neoforge/build.gradle.kts](file://neoforge/build.gradle.kts)
- [neoforge/gradle.properties](file://neoforge/gradle.properties)
- [SubprojectPlugin.kt](file://buildSrc/src/main/kotlin/dev/engine_room/gradle/subproject/SubprojectPlugin.kt)
- [PlatformPlugin.kt](file://buildSrc/src/main/kotlin/dev/engine_room/gradle/platform/PlatformPlugin.kt)
- [SubprojectExtension.kt](file://buildSrc/src/main/kotlin/dev/engine_room/gradle/subproject/SubprojectExtension.kt)
- [JarSetExtension.kt](file://buildSrc/src/main/kotlin/dev/engine_room/gradle/jarset/JarSetExtension.kt)
- [JarTaskSet.kt](file://buildSrc/src/main/kotlin/dev/engine_room/gradle/jarset/JarTaskSet.kt)
- [TransitiveSourceSetsExtension.kt](file://buildSrc/src/main/kotlin/dev/engine_room/gradle/transitive/TransitiveSourceSetsExtension.kt)
- [TransitiveSourceSetConfigurator.kt](file://buildSrc/src/main/kotlin/dev/engine_room/gradle/transitive/TransitiveSourceSetConfigurator.kt)
- [PackageInfosExtension.kt](file://buildSrc/src/main/kotlin/dev/engine_room/gradle/nullability/PackageInfosExtension.kt)
</cite>

## 目录
1. [简介](#简介)
2. [项目结构](#项目结构)
3. [核心组件](#核心组件)
4. [架构总览](#架构总览)
5. [详细组件分析](#详细组件分析)
6. [依赖关系分析](#依赖关系分析)
7. [性能与优化](#性能与优化)
8. [故障排查指南](#故障排查指南)
9. [结论](#结论)
10. [附录](#附录)

## 简介
本文件面向Flywheel项目的Gradle构建系统，系统性梳理根项目与子模块的构建脚本、自定义插件与任务、属性与版本管理、以及多模块（common核心与neoforge平台）的构建策略。文档同时提供可视化架构图、调用序列图与流程图，帮助读者快速理解并高效使用构建系统。

## 项目结构
- 根级设置与仓库：通过settings.gradle.kts集中声明插件仓库、工具链解析约定及包含的子模块。
- 根级构建脚本：启用IDE集成与基础Java插件，打印运行环境信息。
- buildSrc：以Kotlin DSL实现自定义插件与扩展，统一子模块初始化、源集编排、打包发布等逻辑。
- common：核心库模块，定义API、lib、backend、stubs等多源集，并通过自定义插件进行依赖与产物管理。
- neoforge：NeoForge平台特定模块，复用common产物，生成平台包与运行配置。

```mermaid
graph TB
A["settings.gradle.kts<br/>仓库与模块声明"] --> B["build.gradle.kts<br/>根构建与IDE设置"]
A --> C["buildSrc/build.gradle.kts<br/>自定义插件注册"]
A --> D["common/build.gradle.kts<br/>核心模块构建"]
A --> E["neoforge/build.gradle.kts<br/>平台模块构建"]
C --> F["SubprojectExtension.kt<br/>子模块初始化"]
C --> G["JarSetExtension.kt / JarTaskSet.kt<br/>打包与发布"]
C --> H["TransitiveSourceSetsExtension.kt<br/>跨源集依赖编排"]
C --> I["PackageInfosExtension.kt<br/>注解元数据生成"]
D --> J["gradle.properties<br/>全局属性与版本"]
E --> K["neoforge/gradle.properties<br/>平台标识"]
```

**图表来源** 
- [settings.gradle.kts:1-21](file://settings.gradle.kts#L1-L21)
- [build.gradle.kts:1-15](file://build.gradle.kts#L1-L15)
- [buildSrc/build.gradle.kts:1-39](file://buildSrc/build.gradle.kts#L1-L39)
- [common/build.gradle.kts:1-76](file://common/build.gradle.kts#L1-L76)
- [neoforge/build.gradle.kts:1-137](file://neoforge/build.gradle.kts#L1-L137)
- [gradle.properties:1-42](file://gradle.properties#L1-L42)
- [neoforge/gradle.properties:1-2](file://neoforge/gradle.properties#L1-L2)

**章节来源**
- [settings.gradle.kts:1-21](file://settings.gradle.kts#L1-L21)
- [build.gradle.kts:1-15](file://build.gradle.kts#L1-L15)
- [buildSrc/build.gradle.kts:1-39](file://buildSrc/build.gradle.kts#L1-L39)

## 核心组件
- 根项目构建脚本：启用idea与java插件，配置IDE下载源码与javadoc，输出JVM与OS信息便于诊断。
- settings仓库与工具链：集中声明maven本地、Neoforged ForgeCDN、Mojang元数据、阿里云镜像、Gradle Plugin Portal与Maven Central；引入toolchains解析器以自动获取JDK。
- gradle.properties：统一管理Mod元数据、版本范围、Minecraft与NeoForge版本、构建依赖版本、发布坐标等关键参数。
- buildSrc自定义插件：
  - SubprojectExtension：统一初始化组名、版本号、归档名、Java版本、仓库、依赖、任务、发布与密钥加载。
  - JarSetExtension/JarTaskSet：封装jar/souces/javadoc任务，支持发布与外部可见配置。
  - TransitiveSourceSetsExtension：抽象跨源集编译/运行时类路径与资源聚合，暴露forXxx配置供其他模块消费。
  - PackageInfosExtension：为指定源集生成package-info文件，增强IDE与文档体验。
- common模块：定义api/lib/backend/stubs/main五个源集，通过transitiveSourceSets编排依赖与资源，使用jarSets产出API与主包，配置测试与第三方compileOnly依赖。
- neoforge模块：复用common产物，按sourceSet维度注入common代码与资源，生成平台包与运行配置（client/server），替换mods.toml与pack.mcmeta中的占位符。

**章节来源**
- [build.gradle.kts:1-15](file://build.gradle.kts#L1-L15)
- [settings.gradle.kts:1-21](file://settings.gradle.kts#L1-L21)
- [gradle.properties:1-42](file://gradle.properties#L1-L42)
- [buildSrc/build.gradle.kts:1-39](file://buildSrc/build.gradle.kts#L1-L39)
- [SubprojectExtension.kt:1-186](file://buildSrc/src/main/kotlin/dev/engine_room/gradle/subproject/SubprojectExtension.kt#L1-L186)
- [JarSetExtension.kt:1-22](file://buildSrc/src/main/kotlin/dev/engine_room/gradle/jarset/JarSetExtension.kt#L1-L22)
- [JarTaskSet.kt:1-167](file://buildSrc/src/main/kotlin/dev/engine_room/gradle/jarset/JarTaskSet.kt#L1-L167)
- [TransitiveSourceSetsExtension.kt:1-62](file://buildSrc/src/main/kotlin/dev/engine_room/gradle/transitive/TransitiveSourceSetsExtension.kt#L1-L62)
- [TransitiveSourceSetConfigurator.kt:1-162](file://buildSrc/src/main/kotlin/dev/engine_room/gradle/transitive/TransitiveSourceSetConfigurator.kt#L1-L162)
- [PackageInfosExtension.kt:1-44](file://buildSrc/src/main/kotlin/dev/engine_room/gradle/nullability/PackageInfosExtension.kt#L1-L44)
- [common/build.gradle.kts:1-76](file://common/build.gradle.kts#L1-L76)
- [neoforge/build.gradle.kts:1-137](file://neoforge/build.gradle.kts#L1-L137)

## 架构总览
下图展示根设置、buildSrc插件与两个核心子模块之间的交互关系，以及资源与类路径的流转方向。

```mermaid
graph TB
subgraph "根工程"
S["settings.gradle.kts"]
R["build.gradle.kts"]
P["gradle.properties"]
end
subgraph "buildSrc"
SP["SubprojectExtension.kt"]
JS["JarSetExtension.kt / JarTaskSet.kt"]
TS["TransitiveSourceSetsExtension.kt"]
PI["PackageInfosExtension.kt"]
end
subgraph "common"
CM["common/build.gradle.kts"]
end
subgraph "neoforge"
NF["neoforge/build.gradle.kts"]
NP["neoforge/gradle.properties"]
end
S --> R
S --> CM
S --> NF
P --> CM
P --> NF
R --> SP
R --> JS
R --> TS
R --> PI
CM --> SP
CM --> JS
CM --> TS
NF --> SP
NF --> JS
NF --> TS
NF --> NP
```

**图表来源** 
- [settings.gradle.kts:1-21](file://settings.gradle.kts#L1-L21)
- [build.gradle.kts:1-15](file://build.gradle.kts#L1-L15)
- [gradle.properties:1-42](file://gradle.properties#L1-L42)
- [buildSrc/build.gradle.kts:1-39](file://buildSrc/build.gradle.kts#L1-L39)
- [common/build.gradle.kts:1-76](file://common/build.gradle.kts#L1-L76)
- [neoforge/build.gradle.kts:1-137](file://neoforge/build.gradle.kts#L1-L137)
- [neoforge/gradle.properties:1-2](file://neoforge/gradle.properties#L1-L2)

## 详细组件分析

### 根项目与设置
- settings.gradle.kts：集中声明插件与依赖仓库，启用toolchains解析器，定义根项目名称与include的模块列表。
- build.gradle.kts：启用idea与java插件，配置IDE下载源码与javadoc，打印JVM与OS信息用于构建诊断。
- gradle.properties：集中管理所有版本与元数据，包括mod元数据、Minecraft/NeoForge版本范围、构建依赖版本、发布坐标等。

**章节来源**
- [settings.gradle.kts:1-21](file://settings.gradle.kts#L1-L21)
- [build.gradle.kts:1-15](file://build.gradle.kts#L1-L15)
- [gradle.properties:1-42](file://gradle.properties#L1-L42)

### buildSrc自定义插件与扩展
- SubprojectExtension.init：统一设置group/version/archivesName、Java版本与工具链、仓库、依赖、任务、发布与密钥加载。
- JarSetExtension/JarTaskSet：封装main与自定义jar集合，支持publishWithRawSources、outgoing配置、addToAssemble等便捷方法。
- TransitiveSourceSetsExtension：为每个sourceSet创建forXxx可消费配置，桥接compileClasspath与runtimeClasspath，支持from/bundleFrom/bundleOutput等跨源集操作。
- PackageInfosExtension：为指定源集生成package-info文件，并在IDE同步时执行清理任务。

```mermaid
classDiagram
class SubprojectExtension {
+init(archiveBase, group, version)
-setBaseProperties(...)
-setupJava()
-addRepositories()
-configureTasks()
-setupPublishing()
-loadSecrets()
}
class JarSetExtension {
+create(name, sourceSets)
+mainSet
}
class JarTaskSet {
+publishWithRawSources(action)
+publishWithRemappedSources(action)
+outgoing(name)
+addToAssemble()
+configureJar(action)
}
class TransitiveSourceSetsExtension {
+compileClasspath
+runtimeClasspath
+sourceSet(sourceSet)
+createCompileConfigurations()
+createRuntimeConfigurations()
}
class TransitiveSourceSetConfigurator {
+rootCompile()
+rootRuntime()
+compileClasspath(...)
+runtimeClasspath(...)
+from(otherProject, names)
+bundleFrom(otherProject, names)
+bundleOutput(...)
+outgoingClasses()
+outgoingResources()
}
class PackageInfosExtension {
+sources(vararg sourceSets)
}
SubprojectExtension --> JarSetExtension : "使用"
SubprojectExtension --> TransitiveSourceSetsExtension : "使用"
SubprojectExtension --> PackageInfosExtension : "使用"
JarSetExtension --> JarTaskSet : "创建"
TransitiveSourceSetsExtension --> TransitiveSourceSetConfigurator : "管理"
```

**图表来源** 
- [SubprojectExtension.kt:1-186](file://buildSrc/src/main/kotlin/dev/engine_room/gradle/subproject/SubprojectExtension.kt#L1-L186)
- [JarSetExtension.kt:1-22](file://buildSrc/src/main/kotlin/dev/engine_room/gradle/jarset/JarSetExtension.kt#L1-L22)
- [JarTaskSet.kt:1-167](file://buildSrc/src/main/kotlin/dev/engine_room/gradle/jarset/JarTaskSet.kt#L1-L167)
- [TransitiveSourceSetsExtension.kt:1-62](file://buildSrc/src/main/kotlin/dev/engine_room/gradle/transitive/TransitiveSourceSetsExtension.kt#L1-L62)
- [TransitiveSourceSetConfigurator.kt:1-162](file://buildSrc/src/main/kotlin/dev/engine_room/gradle/transitive/TransitiveSourceSetConfigurator.kt#L1-L162)
- [PackageInfosExtension.kt:1-44](file://buildSrc/src/main/kotlin/dev/engine_room/gradle/nullability/PackageInfosExtension.kt#L1-L44)

**章节来源**
- [buildSrc/build.gradle.kts:1-39](file://buildSrc/build.gradle.kts#L1-L39)
- [SubprojectPlugin.kt:1-17](file://buildSrc/src/main/kotlin/dev/engine_room/gradle/subproject/SubprojectPlugin.kt#L1-L17)
- [PlatformPlugin.kt:1-11](file://buildSrc/src/main/kotlin/dev/engine_room/gradle/platform/PlatformPlugin.kt#L1-L11)
- [SubprojectExtension.kt:1-186](file://buildSrc/src/main/kotlin/dev/engine_room/gradle/subproject/SubprojectExtension.kt#L1-L186)
- [JarSetExtension.kt:1-22](file://buildSrc/src/main/kotlin/dev/engine_room/gradle/jarset/JarSetExtension.kt#L1-L22)
- [JarTaskSet.kt:1-167](file://buildSrc/src/main/kotlin/dev/engine_room/gradle/jarset/JarTaskSet.kt#L1-L167)
- [TransitiveSourceSetsExtension.kt:1-62](file://buildSrc/src/main/kotlin/dev/engine_room/gradle/transitive/TransitiveSourceSetsExtension.kt#L1-L62)
- [TransitiveSourceSetConfigurator.kt:1-162](file://buildSrc/src/main/kotlin/dev/engine_room/gradle/transitive/TransitiveSourceSetConfigurator.kt#L1-L162)
- [PackageInfosExtension.kt:1-44](file://buildSrc/src/main/kotlin/dev/engine_room/gradle/nullability/PackageInfosExtension.kt#L1-L44)

### common核心模块构建
- 源集划分：api、lib、backend、stubs、main，分别承担接口、通用库、后端实现、桩代码与主实现。
- 依赖编排：通过transitiveSourceSets将各源集的编译与运行时类路径串联，并为test配置依赖。
- 产物管理：使用jarSets定义api与main产物，支持发布原始源码与javadoc，artifactId含Minecraft版本后缀。
- 依赖声明：仅compileOnly引入Sodium与Iris完整包，测试使用JUnit Jupiter。

**章节来源**
- [common/build.gradle.kts:1-76](file://common/build.gradle.kts#L1-L76)

### neoforge平台模块构建
- 源集复用：通过transitiveSourceSets.from(commonProject)将common的各源集纳入编译与资源处理，并使用bundleFrom/bundleOutput将common产物打包进最终包。
- 资源替换：ProcessResources阶段对pack.mcmeta与neoforge.mods.toml进行占位符替换，版本号动态拼接BUILD_NUMBER。
- 运行配置：neoForge.runs定义client与server运行项，传入必要参数。
- 依赖声明：仅compileOnly引入Sodium与Iris，通过forApi/forLib/forBackend/forStubs/forMain等配置消费common产物。

**章节来源**
- [neoforge/build.gradle.kts:1-137](file://neoforge/build.gradle.kts#L1-L137)
- [neoforge/gradle.properties:1-2](file://neoforge/gradle.properties#L1-L2)

### 构建流程时序（资源替换与产物生成）
```mermaid
sequenceDiagram
participant Dev as "开发者"
participant Gradle as "Gradle"
participant Tasks as "ProcessResources/Jar"
participant Common as "common模块"
participant Neo as "neoforge模块"
Dev->>Gradle : 执行构建命令
Gradle->>Common : 编译api/lib/backend/stubs/main
Gradle->>Neo : 编译并合并common源集
Neo->>Tasks : ProcessResources展开占位符
Tasks-->>Neo : 生成pack.mcmeta与mods.toml
Neo->>Tasks : 打包mainJar/sourcesJar/javadocJar
Common-->>Neo : 提供forXxx配置与资源
Neo-->>Gradle : 输出最终制品
```

**图表来源** 
- [neoforge/build.gradle.kts:59-78](file://neoforge/build.gradle.kts#L59-L78)
- [neoforge/build.gradle.kts:80-92](file://neoforge/build.gradle.kts#L80-L92)
- [common/build.gradle.kts:55-62](file://common/build.gradle.kts#L55-L62)

### 跨源集依赖与打包流程图
```mermaid
flowchart TD
Start(["开始"]) --> DefineSS["定义源集 api/lib/backend/stubs/main"]
DefineSS --> ConfigureTS["transitiveSourceSets 配置类路径与资源"]
ConfigureTS --> FromCommon{"是否从common引入?"}
FromCommon --> |是| BundleFrom["bundleFrom(common) 合并源代码与资源"]
FromCommon --> |否| SkipBundle["跳过合并"]
BundleFrom --> BundleOutput["bundleOutput(api, lib, backend) 打包到主JAR"]
SkipBundle --> BundleOutput
BundleOutput --> CreateConfigs["createCompileConfigurations() 暴露forXxx配置"]
CreateConfigs --> Publish["jarSets.publishWithRawSources 发布制品"]
Publish --> End(["结束"])
```

**图表来源** 
- [TransitiveSourceSetsExtension.kt:26-42](file://buildSrc/src/main/kotlin/dev/engine_room/gradle/transitive/TransitiveSourceSetsExtension.kt#L26-L42)
- [TransitiveSourceSetConfigurator.kt:82-106](file://buildSrc/src/main/kotlin/dev/engine_room/gradle/transitive/TransitiveSourceSetConfigurator.kt#L82-L106)
- [JarTaskSet.kt:29-48](file://buildSrc/src/main/kotlin/dev/engine_room/gradle/jarset/JarTaskSet.kt#L29-L48)

## 依赖关系分析
- 仓库与版本：settings与buildSrc中集中声明仓库，gradle.properties集中管理版本范围与具体版本，确保一致性与可维护性。
- 模块间依赖：neoforge通过forXxx配置消费common产物，避免重复编译与资源冲突。
- 第三方依赖：Sodium与Iris以compileOnly方式引入，仅在需要时参与编译期检查。

```mermaid
graph LR
GP["gradle.properties<br/>版本与仓库"] --> CM["common/build.gradle.kts"]
GP --> NF["neoforge/build.gradle.kts"]
CM --> NF
CM --> |forXxx配置| NF
NF --> |bundleFrom/common| CM
```

**图表来源** 
- [gradle.properties:1-42](file://gradle.properties#L1-L42)
- [common/build.gradle.kts:64-71](file://common/build.gradle.kts#L64-L71)
- [neoforge/build.gradle.kts:122-136](file://neoforge/build.gradle.kts#L122-L136)

**章节来源**
- [gradle.properties:1-42](file://gradle.properties#L1-L42)
- [common/build.gradle.kts:64-71](file://common/build.gradle.kts#L64-L71)
- [neoforge/build.gradle.kts:122-136](file://neoforge/build.gradle.kts#L122-L136)

## 性能与优化
- 并行构建：在CI或本地可通过Gradle命令行参数开启并行与守护进程（当前gradle.properties中daemon=false，可按需调整）。
- 增量编译：JavaCompile任务已启用UTF-8编码与release选项，配合Gradle增量编译机制提升速度。
- 缓存配置：建议启用Gradle构建缓存与远程缓存（如CI环境），减少重复计算。
- 依赖解析优化：buildSrc中clear掉moddev默认仓库后统一使用镜像与官方仓库，减少解析失败与重试。
- 制品去重：JarTaskSet对package-info.java进行去重策略，避免重复打包导致的体积膨胀与冲突。

[本节为通用指导，不直接分析具体文件]

## 故障排查指南
- 构建内存不足：调整org.gradle.jvmargs（当前设置为-Xmx3G），根据机器性能适当增大。
- 版本范围冲突：检查gradle.properties中的minecraft_maven_version_range与neoforge_version_range是否与目标环境匹配。
- 资源替换失败：确认ProcessResources的inputs.properties与filesMatching覆盖正确，确保占位符键值存在。
- 依赖解析失败：核对settings与buildSrc中的仓库地址与镜像可用性，必要时切换网络或代理。
- 源集冲突：当common与平台模块存在同名包时，确保JarTaskSet的去重策略生效，避免重复类导致打包失败。
- 发布失败：检查mavendir、mavenUsername/mavenPassword/mavenURL等密钥是否正确加载，确认目标仓库权限。

**章节来源**
- [gradle.properties:1-42](file://gradle.properties#L1-L42)
- [neoforge/build.gradle.kts:59-78](file://neoforge/build.gradle.kts#L59-L78)
- [SubprojectExtension.kt:131-153](file://buildSrc/src/main/kotlin/dev/engine_room/gradle/subproject/SubprojectExtension.kt#L131-L153)
- [JarTaskSet.kt:86-97](file://buildSrc/src/main/kotlin/dev/engine_room/gradle/jarset/JarTaskSet.kt#L86-L97)

## 结论
该构建系统通过settings集中管理仓库与模块、buildSrc封装通用构建逻辑、gradle.properties统一管理版本与元数据，实现了common核心与neoforge平台的清晰解耦与高效复用。借助自定义插件与扩展，项目在源集编排、制品打包、资源替换与发布方面具备高度可维护性与可扩展性。建议在CI环境中启用构建缓存与并行构建，进一步提升构建效率与稳定性。

[本节为总结，不直接分析具体文件]

## 附录
- 常用命令参考：
  - 清理与重新构建：./gradlew clean build
  - 运行客户端/服务器：./gradlew neoforge:runClient / neoforge:runServer
  - 发布制品：./gradlew publish（需配置maven仓库与凭据）
- 关键属性说明：
  - org.gradle.jvmargs：JVM堆大小
  - mod_*：Mod元数据（许可证、源码、问题、主页）
  - flywheel_*：项目元数据与版本
  - minecraft_*与neoforge_*：Minecraft与NeoForge版本范围
  - java_version：Java版本与工具链
  - artifact_minecraft_version：制品Minecraft版本后缀

[本节为补充信息，不直接分析具体文件]