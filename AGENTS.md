# AGENTS.md

Flywheel 是 Minecraft NeoForge 渲染引擎 mod（GPU instancing 渲染 API）。本文件是 AI agent 的工程入口文档：**动手前先读本文件**，再读 [MIGRATION_26.1.2.md](MIGRATION_26.1.2.md)（26.1.2 迁移权威依据）。

## 项目身份与边界

- 包前缀 `dev.engine_room.flywheel`（注意是下划线）
- 当前分支 `26.1.2/dev-aic`：**临时分支**，AIC 项目经本地 Maven（`publishToMavenLocal`）依赖本分支产物；官方完成 26.1.2 迁移后本分支使命结束
- 技术栈：MC 26.1.2 / NeoForge 26.1.2.53-beta / Java 25 / Gradle 9.4.1 / ModDevGradle 2.0.141（见 gradle.properties）
- 边界（**不做什么**）：
  - 仅 NeoForge：fabric 目录无源码，不做 Fabric 兼容
  - Vanillin 不保留；Embeddium 不兼容
  - Sodium + Iris **必须兼容**（编译期 API + 运行时验证）
  - 本分支的早期迁移实现保留 `flywheel:indirect` 兼容别名，实际使用 INSTANCING。官方 26.1.2/dev（0c70236）与 26.1.2/aic-gui-hosts 已有完整的 IndirectDrawManager，判定时核对当前分支的 Backends.java。

## 模块结构

- `common/`：核心代码，5 个 sourceSet，依赖方向 `api → lib → backend → main`（`stubs` 独立）。各 sourceSet 含 `java/` 与生成的 `generatedPackageInfos/`（包注解，**勿手改**）：
  - `api`（62 文件）：公开 API，mod 开发者可见
  - `lib`（119 文件）：内部实现
  - `backend`（162 文件）：渲染后端（着色器编译 `compile/`、`InstancingEngine`、Arena 内存）
  - `main`（65 文件）：装配
  - `test`：JUnit 5 单元测试
- `neoforge/`（16 文件）：平台集成
  - `main`：mixin（`impl/mixin/`，含 `MinecraftMixin`）
  - `testMod`：mixin 注入审计 mod（首个 client tick 审计后自动退出）
  - `compatMain`：无源码，仅携带 Sodium/Iris 运行时依赖
- **分层规则**：禁止反向依赖（`lib` 不得依赖 `backend` 等）

## 常用命令

| 命令 | 用途 |
| --- | --- |
| `./gradlew build publish --no-daemon` | 完整构建 + 发布校验（CI 同款） |
| `./gradlew :common:test` | 单元测试 |
| `./gradlew :neoforge:runClient` | 交互调试运行（加载 Sodium/Iris，可正常游玩检查渲染） |
| `./gradlew :neoforge:runServer` | 服务端启动 |
| `./gradlew :neoforge:runTest` | mixin 审计（无其他 mod） |
| `./gradlew :neoforge:runTestCompat` | mixin 审计 + Sodium/Iris 加载（改渲染/mixin 后必跑） |
| `./gradlew publishToMavenLocal` | 本地 Maven 发布（AIC 依赖） |

- 无头环境运行 client 需加 `xvfb-run -a`
- gradle.properties 已设 `org.gradle.daemon=false`、`-Xmx3G`；CI 中 Java 版本从 gradle.properties 读取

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
- 改动渲染路径或 mixin 后**必须**跑 `:neoforge:runTest` + `:neoforge:runTestCompat` 双审计
- 26.1.2 迁移相关问题先查 MIGRATION_26.1.2.md，再查代码
- 若某子目录的约定超出本文档范围，优先在该目录补局部 AGENTS.md，不要把本文档写臃肿

## API 兼容性检查（基线过滤 + 进度棘轮）

- api sourceSet 相对基线（gradle.properties 的 `api_baseline_*` = 1.21.1 正式版 1.0.6-42）存在 14 处已知二进制不兼容：MC 26.1.2 将 `ResourceLocation` 重命名为 `Identifier`，波及 InstanceType/Material/MaterialShaders/IdRegistry 等方法签名
- `:common:japicmpApi` 生成完整 XML 报告后在 `doLast` 中做双向比对：
  - 报告中的不兼容全部在基线内 → 通过，输出进度（`📊 x/14 已修复`）
  - 出现基线外的新增不兼容 → **构建失败**
  - 基线中有已修复条目 → 通过 + 警告（提示清理）
- 基线清单在 `common/build.gradle.kts` 的 `knownApiBreakages`
- **进度更新规则**：修复一个 API 后，从 `knownApiBreakages` 删除对应行，构建会自动报告进度
- **防退化棘轮**：已删除的条目**禁止重新加回**，除非在 PR 中说明退化原因并经用户确认；构建会拦截任何不在基线内的不兼容
- 修复方向见 MIGRATION_26.1.2.md 第七章"全量落地路径清单"（B1 等）

## 26.1.2 已知陷阱

- `MinecraftMixin` lambda 注入序号已变（`lambda$new$8`→`$4`、`lambda$reloadResourcePacks$21`→`$0`），修改注入点前核对字节码；`defaultRequire=1` 下序号失效即启动崩溃
- QuadInstance 光照默认全亮，类缓冲路径须显式设置光照并保留 BlockPos 平移（`BakedModelBufferer.bufferModel` 已修复，见 PLAN_FIXES_26.1.2.md 第 10 节；新增 quad 输出路径仍需警惕）
- fogShape 无数据源，保持 SPHERE；constantAmbientLight 需按维度恢复 End 语义
- 实体跳过渲染在 `extractVisibleEntities` 阶段拦截（`renderEntity` 已删）
- **不要重复实现 MC 26.1.2 已内置**：PoseStack Pose 复用、LightCoordsUtil、samplerCache、DynamicUniforms、GraphicsResourceAllocator

## 构建/运行噪声（无害，勿当 bug 排查）

以下警告/报错均为预期噪声，不影响构建与运行，首次遇到勿当作回归排查：

- **rubygrapefruit restricted method**：`System::load` FFM 警告，来自 Gradle 客户端 JVM（native-platform 库），非项目代码；`org.gradle.jvmargs` 管不到客户端进程，无需处理
- **Mixin reference map 读不到**（`flywheel.refmap.json`）：dev 环境预期，官方提示可忽略
- **GLSL 4.60 is not supported**：CI 无头环境为 llvmpipe（GL 4.5/GLSL 4.50 上限）；shader 编译失败走 fallback，不影响 mixin 审计
- **minecraft Commands ambiguity**（teleport/time 等）：原版命令注册警告，每次启动都有
- **libflite.so 无法打开**：Linux 无 TTS 库时 GameNarrator 初始化失败，打印 stack trace 但游戏正常
- **Sodium MemorySegment::reinterpret restricted**：Sodium 自身的 FFM 警告，第三方 mod 噪音
- **Iris Update Check Failed（连接超时）**：无外网环境下的更新检查失败，无害
- **`shader program does not use utb _flw_lightLut/_flw_lightSections`**：Flywheel 管线声明了当前材质路径未使用的 TEXEL_BUFFER uniform（声明冗余，功能正常；后续可清理 `FlwPipelines.compile` 的 uniform 声明）
