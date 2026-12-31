# AGENTS.md

先读 [README](README.md) 和 [Minecraft 开发计划](log/26.1.2-gpu-item-vertices-plan.md)。桌面模块另见 [MODULES](standalone/MODULES.md)。

## 项目身份与边界

- 主线 `26.1.2/dev-aic` 以官方 Flywheel 1.0.7 和 AIC GPU 宿主为基础，Minecraft 26.1.2 使用 Java 25、NeoForge 26.1.2.126。版本以 gradle/libs.versions.toml 和 gradle.properties 为准。
- 包前缀 `dev.engine_room.flywheel`。common 的 api、lib、backend、main 按层依赖，禁止反向依赖。generatedPackageInfos 为生成目录，勿手改。
- 后端注册见 Backends.java，IndirectDrawManager 使用 GPU 裁剪和间接绘制。Sodium + Iris 必须兼容。Iris 下的世界实例化、角色蒙皮和物品独立网格分别验收。
- 游戏和桌面共用 standalone/api、standalone/core，保持 Java 21 兼容，勿引入 Minecraft 类。Stage 直接编译 WebUI 源码。WebUI 依赖更新见 [许可核查](standalone/webui/licenses/README.md)。
- 游戏宿主只发布一个同时声明 flywheel 和 flywheel_aic 的模组 JAR。客户端可选的 GUI 运行库独立打包。勿提交本机模型、受保护资源、会话数据或连接凭据。

## 常用命令

| 命令 | 用途 |
| --- | --- |
| `./gradlew :flywheel-neoforge:jar :flywheel-neoforge:test` | 模组和单元测试 |
| `./gradlew :flywheel-neoforge:runTest :flywheel-neoforge:runTestCompat` | 原生和兼容环境 Mixin 审计 |
| `./gradlew -p standalone desktopLibraries :stage:check` | 桌面库和 Stage，需要配套 YSM model |
| `./gradlew -p standalone/webui check guiSdkSmoke desktopSmoke` | SDK 和桌面示例，需要图形环境 |

## 代码与文档规范

- Java 缩进用 **tab**（`.editorconfig`：其余文件 4 空格，yml/json 2 空格）；LF 行尾、UTF-8、末行换行
- 导入顺序 `$* \| java.** \| javax.** \| org.** \| com.** \| *`；禁止通配符导入
- 公开 API（`common/api`、`neoforge/api`）变更需考虑 AIC 侧依赖，避免破坏兼容
- 文档描述必须与代码事实一致：禁止"可能/尚未实现/待实现"等推测措辞；平台描述只写 NeoForge；兼容性清单只含 Sodium/Iris

## 工作流规则

- **每个改动项开独立分支**（命名 `26.1.2/<简称>`，如 `26.1.2/c7-glsl-preprocessor`），在分支上开发、验证，**不直接改主分支**；涉及性能/兼容性不确定的改动，先做模拟/插桩测基线再决定是否合并
- **合并需用户明确同意**：验收（测试/双审计通过）后向用户汇报，经用户确认后才 `git merge` 回主分支（`26.1.2/dev-aic`）
- **推送/同步远程由用户自行执行**：agent 不主动 `git push`，合并后告知用户即可
- 迁移/改动按模块分批，**每步独立提交**（避免"一炸全炸"）
- 提交信息用中文，说明改动内容 + 验证结果（参考 git log 现有风格）
- 改动渲染路径或 mixin 后**必须**跑 `:flywheel-neoforge:runTest` + `:flywheel-neoforge:runTestCompat` 双审计
- 26.1.2 相关问题先查 log/26.1.2-gpu-item-vertices-plan.md，再查代码
- 若某子目录的约定超出本文档范围，优先在该目录补局部 AGENTS.md，不要把本文档写臃肿
