# Flywheel UI 交接 · 路线 D

专用工作树 `26.1.2/flywheel-ui` 从 `26.1.2/dev-aic` 的 `2271179` 分出。Git 对象与其他工作树共享。保留原仓库的 .git 目录，迁移时使用 `git worktree move`。原始探针和里程碑验收定义保留在 `git show 6796597:HANDOFF.md`。

## 主线接入

本分支向正式 NeoForge 模组提供 [BundledPage](common/src/api/java/dev/engine_room/flywheel/api/gui/BundledPage.java)。使用现有 Flywheel-AIC 依赖即可编译。客户端部署一次匹配版本的 [GUI 运行库](standalone/webui/sdk/README.md)，用 JVM 参数 `-Dflywheel.webui.bundle=<解压目录>/lib` 指定可信路径。运行库和模组一起更新。普通渲染不启动 GUI，也不注册测试用 F8 界面。每个下游自行决定采用哪些页面，业务状态、权限和操作仍由各自宿主管理。

- 独立包在 `standalone/webui` 执行 `./gradlew guiSdkSmoke` 生成。使用 `-PguiHostJar=<NeoForge 正式 JAR 绝对路径>` 可让消费示例直接引用正式公共 API。输出为 `build/distributions/Flywheel-AIC-GUI.zip`，请勿将其放进 mods。
- Stage 默认用同一运行时，移除 CEF 模块、浏览器安装、缓存和旧离屏帧通道。[旧项目](standalone/stage/README.md)保留原 ui.html，迁移后提供 flywheel.html。没有适配页时运行内置 Vue 页面。
- [兼容性与复测入口](standalone/webui/COMPATIBILITY.md)覆盖 Taffy Grid、渐变、外阴影、内联图片、Canvas 2D 和原有页面回归。下方历史计时只对应各自所列版本。
- Git 工作树共享对象。合入前确认主线工作树状态并重新核对祖先关系。主线仍为 `2271179` 时可在主线目录执行 `git merge --ff-only 26.1.2/flywheel-ui`。本任务范围不涉及改动其他 Fork。

### 合入前复核

- 运行 `:common:test :common:japicmpApi :neoforge:jar`，116 项单测通过，原有 14 处 API 差异不变。使用正式 JAR 的 SDK 示例通过。早期一次 GraalVM 测试在退出后打印 JNIExceptionWrapperEntryPoints 内部错误。后续正式包复测未复现，原因未确定。
- `:neoforge:runTest :neoforge:runTestCompat` 以及 [四项 GUI 客户端测试](neoforge/src/webUi/README.md) 均通过。背景命中修复后，原生和兼容端的 Motion Lab 分别绘制 48 和 49 次，最大曲线误差分别为 0.168 和 0.120 逻辑像素。四个测试进程均确认 worker 退出、类加载器关闭。
- 最终版热态点击首个变化合成帧 p95 为 39.20 和 32.77 ms。冷态或重开后的早期交互仍可能超过 50 ms。原始数据和统计口径见[兼容性报告](standalone/webui/COMPATIBILITY.md)及随包 evidence 目录。
- Stage 发行验证命令和旧页迁移见[Stage README](standalone/stage/README.md)。82 项通过，一项符号链接测试因 Windows 权限跳过。最终 ZIP 与完整窗口联调时的 ZIP 仅 CSS 命中规则文件不同。

## 上一轮交付（5775391）

这是独立 WebUI 后端的开发与验收分支。生产模组保持原有依赖边界。运行时可以嵌入桌面、Stage 和 NeoForge 开发客户端。在 `e31ae16` 基础上增加了按节点失效、异步输入唤醒、可选预热、CSS 层叠与动态值、布局查询、观察器、输入、二维动画与宿主时钟。

- [兼容性报告](standalone/webui/COMPATIBILITY.md) 按实际页面说明哪些能力已验证、部分支持或未实现。CSS、Web API 和动画分别有 74、119、97 项本地断言，运行时另有 114 项。选取的上游测试包含 509 项脚本用例及 29 份视觉文档的 54 个目标区域。
- [Motion Lab](standalone/webui/components/README.md) 使用 Vue SFC、TypeScript、Vite、Tailwind、Headless UI 和 Floating UI。同一份 HTML 用于三个宿主。另有 [React 与 Svelte 独立测试](standalone/webui/frameworks/README.md)。
- [最终测量](standalone/webui/bench/FINAL.md)、[首轮对照](standalone/webui/bench/RESULTS.md) 和 [复测说明](standalone/webui/bench/README.md) 分开列出输入、Vue 与微任务、样式、布局、文字与图标、快照、CPU 提交和游戏合成。自动测量不包含显示器扫描时间。

### 最终复测

桌面和游戏运行时的 SHA-256 以 `544F89BFE07BEC7B` 开头，Motion Lab 页面以 `29EA5C624070C0DF` 开头。Stage 从相同 JS 构建。三宿主都通过了现有组件场景。菜单预先测量，关闭时排除指针与键盘命中。连续点击之间无需插入一帧，也能正确处理按下后几何变化的情况。

| 场景 | 最终结果 |
| --- | --- |
| 桌面 CPU | 五种配置各五个新 JVM。普通入口就绪 5.55 秒，首击 134.14 ms，重开首击 40.56 ms。快速入口就绪 3.59 秒，首击 51.74 ms，重开第一击 17.91 ms。两种未预热入口的首开热态点击 p50 为 9.86 和 7.15 ms，悬停 p50 为 0.70 和 0.52 ms |
| 可选预热 | 快速入口加 256 次预热，总就绪 5.80 秒，首击 17.73 ms，重开第一击 14.89 ms，热态点击 p50 为 5.98 和 5.04 ms。首开五轮中的三轮仍超过 6 ms。预热线程累计分配 402.7 MiB，不代表常驻占用 |
| 组件 | 16 个进程在同一版运行时对照新旧 Vue 单文件组件。普通入口第一次展开时长菜单从 847.04 降至 87.79 ms，快速入口从 338.34 降至 50.98 ms。提前定位增加开页成本。两种入口的开页加第一击合计分别增加约 153 和 393 ms |
| 桌面 GL | 快速入口未预热，第一批热态点击 n = 360，p50 / p95 / p99 为 7.51 / 14.07 / 17.62 ms。真实组件连续动画为 4.76 / 7.06 / 8.44 ms。另有长序列、独立组件开页及异步快照测试。只计到 CPU 提交 |
| 游戏 | 原生与 Sodium + Iris 三轮，默认首击首次合成中位数为 42.86 和 44.17 ms，稳定帧为 143.24 和 145.65 ms。重开首击为 69.57 和 54.25 ms，默认仍超出 50 ms。预热 256 次后，两端首击首次合成为 27.79 和 28.30 ms，重开为 35.47 和 38.25 ms |
| Stage | 30 Hz 同页重绘 n = 152，CPU 重绘 p50 / p95 / p99 为 1.92 / 4.86 / 7.02 ms，每次上传 468 B。静止 6,144 帧无页面重绘和上传。V9 固定剧情截图与基线一致。80 项通过，1 项因 Windows 符号链接权限跳过 |

- 34 个离线任务全部重新执行，本地四组共 404 项检查。GL 3.3 与 4.3 的 15 对基础页面、14 对组件图逐字节一致。基础页面相对 `e31ae16` 的 30 张图中 26 张相同，另 4 张各新增 21 个光标像素。
- 桌面与 Stage 分发包在带空格的路径分别校验 30 和 44 个文件。普通 JDK 25 的桌面自检、GraalVM 快速入口的无预热与预热自检通过。React 与 Svelte 的 CPU 和 GL 计数器探针通过。
- 最终数据覆盖 61 个桌面计时进程、18 个 Shape Studio 游戏客户端和两个 Motion Lab 游戏客户端。游戏使用原生与 Sodium + Iris 两种环境，未指定光影包。首击计时从发送输入前开始。桌面开页和预热列在各自的启动字段中，游戏另报首次变化与动作稳定时的客户端 Post。
- 源码内[每轮数据](standalone/webui/bench/results/)的最新文件以 `final-` 开头。独立交付在工作树 `out` 下。解压 `Flywheel-UI-final-evidence.zip` 后执行 `node bench/verify-evidence.mjs .` 即可核对清单与原始记录，复算摘要和阶段表。早期证据按版本单独保留。

### 首轮实测 · 219ca31

本节数据、文件数和页面指纹属于首轮归档。此后更新了连续输入逻辑、菜单和桌面启动器。

| 路径 | 结果 |
| --- | --- |
| 桌面准备 | 三轮、每模式新开一个 JVM。首开首击中位数 320.81 → 164.88 ms，重开首击 117.41 → 75.36 ms。两种开页序列热态点击 11.17 / 6.98 ms，悬停 0.81 / 0.38 ms，每格各 360 次。首开点击 p99 从 37.53 升至 39.81 ms |
| 可选预热 | 独立样例后台运行 32 次后，首个业务点击与重开第一击中位数为 48.18 / 32.04 ms。预热额外耗时 7.50–8.67 秒。另一组独立对照中，256 次预热耗时 7.89–8.22 秒，累计分配 402–407 MiB，首击 47.02 / 32.63 ms，热态点击 5.22 / 5.25 ms。默认冷首击、重开首击和热态点击仍高于 100 / 50 / 6 ms 目标 |
| 游戏 | 原生与 Sodium + Iris 分别在首击 42.81 / 29.98 ms 看到首次合成，稳定合成 161.83 / 131.61 ms。默认重开首次合成为 58.05 / 54.91 ms。预热 256 次后首击首次合成 29.10 / 28.60 ms，稳定合成 78.57 / 81.32 ms。每项各 1 次。热态首次合成 p50 为 16.65 / 16.66 ms，p95 为 18.15 / 17.89 ms，每端各 120 次 |
| Stage | 30 Hz 同页色块首轮重绘 n = 185，Flywheel 宿主重绘 p50 / p95 / p99 为 2.35 / 6.16 / 9.04 ms，每次上传 468 B。静止同页无重绘和上传。80 项通过，1 项因 Windows 符号链接权限跳过 |

- 标准离线构建重新执行了 34 个任务。OpenGL 3.3 与 4.3 的 15 对基础页面、14 对 Motion Lab 图像逐字节一致。相较旧版的 30 张基础页面，26 张一致，4 张各新增 21 个文本光标像素。
- Motion Lab 使用同一个 HTML 构建产物，SHA-256 以 `505AD492` 开头。Stage 在加载时追加测试消息适配。两个游戏客户端都验证了浮层、开关、播放、终点和释放，四组静态视口像素一致。兼容端没有启用特定光影包。
- `:common:test` 的 116 项通过，API 基线仍为 14 处旧版名称差异，没有新增。两组 mixin 审计通过。正式模组 JAR 共 778 个条目，未携带 WebUI、测试代码或嵌套依赖。
- 本机的桌面与 Stage 离线 ZIP 都从含空格的目录启动，分别核对了 29 与 44 个文件。普通 JDK 25 可启动桌面包。性能数据使用 GraalVM Community 25。原始记录与截图整理在 `standalone/webui/build/distributions/Flywheel-UI-evidence.zip`，逐轮摘要保存在 [bench/results](standalone/webui/bench/results/)。

## 从这里开始

从本工作树根目录、Windows x64、JDK 25 和有效图形桌面运行。只使用桌面演示时不需要构建 NeoForge 或安装 Stage 的模型库。

~~~powershell
Set-Location standalone/webui
.\gradlew.bat desktopDemo
.\gradlew.bat desktopDemo --args="--responsive src/desktop/MotionLab.html"
.\gradlew.bat --offline --max-workers=2 build webUiCheck runtimeBundle desktopZip
.\build\desktop\MotionLab.cmd
# GraalVM Community 25 的可选快速入口
.\build\desktop\Flywheel-UI-Quick.cmd --responsive .\build\desktop\MotionLab.html
# 内置 Shape Studio，可选预热后开窗
.\build\desktop\Flywheel-UI.cmd --preheat=256
# 需要本地 WPT 缓存，首次准备方式见兼容性报告
.\gradlew.bat --offline --max-workers=2 wptCheck
~~~

打开 [WebUI 使用说明](standalone/webui/README.md) 查看自定义 HTML、离线打包、GL 宿主契约、支持范围与测试命令。示例在 [demo.html](standalone/webui/src/web/resources/dev/flywheelui/web/demo.html)，故事界面在 [stage.html](standalone/webui/src/web/resources/dev/flywheelui/web/stage.html)。

## 里程碑和证据

| 目标 | 已验证路径 | 入口 |
| --- | --- | --- |
| M1 图形 | 4.3 和 3.3 core 实例化矩形、超椭圆、半透明叠放、抗锯齿、尺寸变化、宿主状态恢复 | [renderProbe](standalone/webui/src/probe/java/RenderProbe.java) |
| M2 交互 | Vue 模板与响应式更新、点击命中、键盘、文字和矢量图标、桌面与外部 2× FBO 像素 | [pageProbe](standalone/webui/src/probe/java/PageProbe.java) |
| M3 样式与布局 | LinkeDOM 持有唯一 DOM，Taffy Wasm 处理几何，Java 回调测量字体。独立验证 Blitz DOM、CSS、文字与 AnyRender 指令 | [布局验证报告](standalone/webui/layout/README.md) |
| M4 Stage | 内置页面、原生回退、存档、滤镜与输入映射 | [Stage 运行与复测](standalone/stage/README.md) |
| M5 NeoForge | 用 `-PflywheelWebUi` 启用开发客户端，原生及 Sodium + Iris 实际窗口验证读回、点击、重开与缩放 | [NeoForge 运行与复测](neoforge/src/webUi/README.md) |

## 初版验收基线（e31ae16）

Windows x64，GeForce RTX 3060 Laptop，NVIDIA 621.47。独立工程使用 GraalVM Community 25 完成离线全量构建。普通 JDK 25 也通过了桌面及 Stage 压缩包解压后的启动测试。

| 范围 | 结果 |
| --- | --- |
| 图形 | 4.3 core、3.3 core 和屏蔽部分扩展的 3.3 均通过。两个叠放矩形一次绘制上传 56 字节，4,097 个矩形两次绘制上传 114,716 字节。空帧无绘制和上传。 |
| 页面 | 4.3 和 3.3 各通过 15 张页面测试图。首绘 Shape Studio 用一次绘制上传 23,262 字节，图集复用后为 1,716 字节。写满一张 2048 × 2048 RGBA 图集后，第二张图块在新的批次显示。 |
| Stage | 77 项通过，1 项因 Windows 符号链接权限跳过。V9 剧情在 CEF 和 Flywheel 下均通过读档、视口、选择与滤镜检查。标题页首次提交占用 GLFW 线程约 21.7 毫秒，完整启动耗时另计。 |
| NeoForge | 两种客户端通过页面交互和原有 mixin 审计，116 项 common 单元测试通过。API 检查保留原来的 14 项版本差异，没有新增。正式 JAR 共 778 个条目，未含测试客户端或 WebUI 依赖。 |

独立桌面 `interactionBench` 在同一个 JVM 打开两次 Shape Studio，每次预热 20 次点击，再统计 80 次。初始化分别为 4.39 秒和 0.79 秒，首次同步布局与绘制分别为 1.76 秒和 0.59 秒。点击到 CPU 提交的中位数为 16.05 和 13.01 毫秒，p95 为 25.80 和 22.24 毫秒。这里不包含交换缓冲、GPU 完成和显示器延迟。游戏端采用异步路径，单独记录输入到稳定帧的时间。

## 发行包与宿主

在 `standalone/webui` 执行 `.\gradlew.bat desktopZip` 得到 `build/distributions/Flywheel-UI-windows-x64.zip`。Stage 在启用模型工程后使用 `:stage:distZip` 构建，解压后把项目的 `game.json` 拖到 `stage/bin/stage-flywheel.cmd`。从仓库根目录执行 `.\gradlew.bat -PflywheelWebUi :neoforge:runWebUi` 进入游戏测试界面。各路径的完整参数与复测方式见上表链接。

## 保持的边界

- API 不引入 Graal、LWJGL、Minecraft。页面运行时使用受版本控制的 Wasm 及校验过的 Vue、LinkeDOM 包。升级 LinkeDOM 时同时验证内嵌 css-select 的编译入口、CSS 声明写入和 MutationObserver。
- 页面 Context 相互独立，固定脚本与 Engine 在类加载器内共享。关闭最后一个宿主时调用 `WebPage.shutdown()`。启动预热默认关闭，开发客户端通过 `-PflywheelWebUiPreheat=32` 选择开启。
- CPU 可以预先生成页面、绘制列表和文字图块。WebPage 在初次绘制后由渲染线程独占。游戏宿主使用 AsyncPage，后台串行处理脚本和布局，渲染线程通过不可变快照绘制。页面不初始化 GLFW，不负责宿主清屏或交换。输入坐标均换算为左上角逻辑像素。
- 支持自包含的 GUI 页面。依赖 WebGL Canvas 或浏览器完整布局能力的页面需移植。新后端的故事徽章使用 SVG，未复制 CEF 的 WebGL 光照材质。输入提供选区与组合事件接口，GLFW 传入已提交的文本，未接入操作系统候选窗口定位。
- 正式 Flywheel 模组提供按需加载桥，未打入 WebUI 运行库、GraalJS、Wasm 或测试客户端。实测范围限于独立界面和游戏 GUI 合成，不覆盖世界内 HUD 或指定光影包。
- [重绘基准](standalone/stage/src/smoke/bench-ui.ps1) 分开记录截图和计时。旧 CEF 进程数据只用于历史对照。

## Stage 入口与版本差异

最初对照的本机参考快照位于 %USERPROFILE%\Documents\Flywheel-AIC-Stage。根 README 说明 V9 源码与 V10 运行包有区别。它没有 Git 历史，本次未修改。在初始提交 6796597 对照的 9 个文件中，Stage、StageWindow、Screen、UiFrames、UiShader、WebLayer、Renderer、GpuPose 与快照匹配。快照 ActorMesh 的顶点着色器多出 restPoint、restNormal 两项输出及赋值，共 4 行。没有移植这些差异。不要假定其他资产、分支或发行包完全相同。

| 本 worktree 的入口 | 关注点 |
|---|---|
| [Stage.java](standalone/stage/src/main/java/dev/engine_room/flywheel/stage/Stage.java) | 主循环、present、pollAction、上传、UI 合成与 fallback |
| [StageWindow.java](standalone/stage/src/main/java/dev/engine_room/flywheel/stage/StageWindow.java) | 按视口映射输入、窗口及分辨率变化 |
| [Screen.java](standalone/stage/src/main/java/dev/engine_room/flywheel/stage/Screen.java) | BGRA 局部上传、预乘混合、drawUi 的滤镜路径 |
| [StageUi.java](standalone/stage/src/main/java/dev/engine_room/flywheel/stage/StageUi.java) | 页面切换、lighting、tick、输入、可交互状态 |
| [stage.html](standalone/webui/src/web/resources/dev/flywheelui/web/stage.html) | 内置 Vue 对话和菜单，保留 window.aicRender 和 window.aicSend |
| [ActorMesh.java](standalone/core/src/main/java/dev/engine_room/flywheel/render/gl/ActorMesh.java) | 现有 3D 资源与 shader 管线 |
| [standalone/settings.gradle](standalone/settings.gradle) | 上层 Stage 构建按同级外部工程是否存在决定模块，不能假设当前 worktree 自动包含模型依赖 |

现在的 Flywheel 路径使用透明 FBO，Shader 在读取该纹理时处理 Y 方向。原生回退按 BGRA 像素上传，不套用页面滤镜。

旁边的 ModernWebUI 目录保留先前 ModernUI/Arc3D 桌面与 NeoForge 原型。可参考 shared/main/java/webui/CornerMesh.java 及桌面窗口测试。该原型和本工程独立，前者的 JS 计数器基于精简 DOM，不能据此推断已支持完整 Vue 页面。
