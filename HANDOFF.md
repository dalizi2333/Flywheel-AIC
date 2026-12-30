# Flywheel UI 交接 · 路线 D

专用工作树 `26.1.2/flywheel-ui` 从 `26.1.2/dev-aic` 的 `2271179` 分出。Git 对象与其他工作树共享。保留原仓库的 .git 目录，迁移时使用 `git worktree move`。原始探针和里程碑验收定义保留在 `git show 6796597:HANDOFF.md`。

## 从这里开始

从本工作树根目录、Windows x64、JDK 25 和有效图形桌面运行。只使用桌面演示时不需要构建 NeoForge 或安装 Stage 的模型库。

~~~powershell
Set-Location standalone/webui
.\gradlew.bat desktopDemo
~~~

打开 [WebUI 使用说明](standalone/webui/README.md) 查看自定义 HTML、离线打包、GL 宿主契约、支持范围与测试命令。示例在 [demo.html](standalone/webui/src/web/resources/dev/flywheelui/web/demo.html)，故事界面在 [stage.html](standalone/webui/src/web/resources/dev/flywheelui/web/stage.html)。

## 里程碑和证据

| 目标 | 已验证路径 | 入口 |
| --- | --- | --- |
| M1 图形 | 4.3 和 3.3 core 实例化矩形、超椭圆、半透明叠放、抗锯齿、尺寸变化、宿主状态恢复 | [renderProbe](standalone/webui/src/probe/java/RenderProbe.java) |
| M2 交互 | Vue 模板与响应式更新、点击命中、键盘、文字和矢量图标、桌面与外部 2× FBO 像素 | [pageProbe](standalone/webui/src/probe/java/PageProbe.java) |
| M3 样式与布局 | LinkeDOM 持有唯一 DOM，Taffy Wasm 处理几何，Java 回调测量字体。独立验证 Blitz DOM、CSS、文字与 AnyRender 指令 | [布局验证报告](standalone/webui/layout/README.md) |
| M4 Stage | 用 `-Daic.ui=flywheel` 切换，保留默认 CEF、原生回退、存档、滤镜与输入映射 | [Stage 运行与复测](standalone/stage/README.md) |
| M5 NeoForge | 用 `-PflywheelWebUi` 启用开发客户端，原生及 Sodium + Iris 实际窗口验证读回、点击、重开与缩放 | [NeoForge 运行与复测](neoforge/src/webUi/README.md) |

## 本机验收

Windows x64，GeForce RTX 3060 Laptop，NVIDIA 621.47。独立工程使用 GraalVM Community 25 完成离线全量构建。普通 JDK 25 也通过了桌面及 Stage 压缩包解压后的启动测试。

| 范围 | 结果 |
| --- | --- |
| 图形 | 4.3 core、3.3 core 和屏蔽部分扩展的 3.3 均通过。两个叠放矩形一次绘制上传 56 字节，4,097 个矩形两次绘制上传 114,716 字节。空帧无绘制和上传。 |
| 页面 | 4.3 和 3.3 各通过 15 张页面测试图。首绘 Shape Studio 用一次绘制上传 23,262 字节，图集复用后为 1,716 字节。写满一张 2048 × 2048 RGBA 图集后，第二张图块在新的批次显示。 |
| Stage | 77 项通过，1 项因 Windows 符号链接权限跳过。V9 剧情在 CEF 和 Flywheel 下均通过读档、视口、选择与滤镜检查。标题页首次提交占用 GLFW 线程约 21.7 毫秒，完整启动耗时另计。 |
| NeoForge | 两种客户端通过页面交互和原有 mixin 审计，116 项 common 单元测试通过。API 检查保留原来的 14 项版本差异，没有新增。正式 JAR 共 778 个条目，未含测试客户端或 WebUI 依赖。 |

独立桌面 `interactionBench` 在同一个 JVM 打开两次 Shape Studio，每次预热 20 次点击，再统计 80 次。初始化分别为 4.39 秒和 0.79 秒，首次同步布局与绘制分别为 1.76 秒和 0.59 秒。点击到 CPU 提交的中位数为 16.05 和 13.01 毫秒，p95 为 25.80 和 22.24 毫秒。这里不包含交换缓冲、GPU 完成和显示器延迟。游戏端采用异步路径，单独记录输入到稳定帧的时间。

在 `standalone/webui` 执行 `.\gradlew.bat desktopZip` 得到 `build/distributions/Flywheel-UI-windows-x64.zip`。Stage 在启用模型工程后使用 `:stage:distZip` 构建，解压后把项目的 `game.json` 拖到 `stage/bin/stage-flywheel.cmd`。从仓库根目录执行 `.\gradlew.bat -PflywheelWebUi :neoforge:runWebUi` 进入游戏测试界面。各路径的完整参数与复测方式见上表链接。

## 保持的边界

- API 不引入 Graal、LWJGL、Minecraft。页面运行时使用受版本控制的 Wasm 及校验过的 Vue、LinkeDOM 包。升级 LinkeDOM 时同时验证内嵌 css-select 的编译入口、CSS 声明写入和 MutationObserver。
- CPU 可以预先生成页面、绘制列表和文字图块。WebPage 在初次绘制后由渲染线程独占。游戏宿主使用 AsyncPage，后台串行处理脚本和布局，渲染线程通过不可变快照绘制。页面不初始化 GLFW，不负责宿主清屏或交换。输入坐标均换算为左上角逻辑像素。
- 支持自包含的 GUI 页面。现有依赖 WebGL Canvas 或浏览器完整布局能力的页面使用 CEF。新后端的故事徽章使用 SVG，未复制 CEF 的 WebGL 光照材质。输入支持已提交文本，未接入输入法预编辑窗口。
- 正式 Flywheel 模组不打入 WebUI、GraalJS、Wasm 或测试客户端。实测范围限于独立界面和游戏 GUI 合成，不覆盖世界内 HUD 或指定光影包。
- [同页比较脚本](standalone/stage/src/smoke/bench-ui.ps1) 使用一致的剧情时间、选择和 HTML。比较每次重绘的上传量时应同时报告 CPU 和 GPU 时间。CEF 的宿主上传时间不包含其浏览器进程的布局与栅格化。

## Stage 入口与版本差异

最初对照的本机参考快照位于 %USERPROFILE%\Documents\Flywheel-AIC-Stage。根 README 说明 V9 源码与 V10 运行包有区别。它没有 Git 历史，本次未修改。在初始提交 6796597 对照的 9 个文件中，Stage、StageWindow、Screen、UiFrames、UiShader、WebLayer、Renderer、GpuPose 与快照匹配。快照 ActorMesh 的顶点着色器多出 restPoint、restNormal 两项输出及赋值，共 4 行。没有移植这些差异。不要假定其他资产、分支或发行包完全相同。

| 本 worktree 的入口 | 关注点 |
|---|---|
| [Stage.java](standalone/stage/src/main/java/dev/engine_room/flywheel/stage/Stage.java) | 主循环、present、pollAction、上传、UI 合成与 fallback |
| [StageWindow.java](standalone/stage/src/main/java/dev/engine_room/flywheel/stage/StageWindow.java) | 按视口映射输入、窗口及分辨率变化 |
| [Screen.java](standalone/stage/src/main/java/dev/engine_room/flywheel/stage/Screen.java) | BGRA 局部上传、预乘混合、drawUi 的滤镜路径 |
| [UiFrames.java](standalone/stage/src/main/java/dev/engine_room/flywheel/stage/UiFrames.java) | CEF 像素帧邮箱，可参考单消费者所有权 |
| [WebLayer.java](standalone/cef/src/main/java/dev/engine_room/flywheel/cef/WebLayer.java) | 页面切换、lighting、tick、输入、可交互状态 |
| [ui.html](standalone/stage/src/main/resources/stage/ui.html) | 基础对话页面，保留 window.aicRender 和 window.aicSend |
| [ActorMesh.java](standalone/core/src/main/java/dev/engine_room/flywheel/render/gl/ActorMesh.java) | 现有 3D 资源与 shader 管线 |
| [standalone/settings.gradle](standalone/settings.gradle) | 上层 Stage 构建按同级外部工程是否存在决定模块，不能假设当前 worktree 自动包含模型依赖 |

现在的 Flywheel 路径使用透明 FBO，Shader 在读取该纹理时处理 Y 方向。CEF 和原生回退仍按 BGRA 像素上传。两条页面路径仍可使用相同的 Stage UI 滤镜。

旁边的 ModernWebUI 目录保留先前 ModernUI/Arc3D 桌面与 NeoForge 原型。可参考 shared/main/java/webui/CornerMesh.java 及桌面窗口测试。该原型和本工程独立，前者的 JS 计数器基于精简 DOM，不能据此推断已支持完整 Vue 页面。
