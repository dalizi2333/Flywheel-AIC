# Stage 的 WebUI 后端

Stage 默认使用 CEF。启动 JVM 时加 `-Daic.ui=flywheel` 可用 [Flywheel UI](../webui/README.md) 绘制同一份剧情状态。这个选项只影响界面，剧情脚本、存档、调试协议和场景材质仍由 Stage 管理。Flywheel 模式不启动 CEF 安装器或浏览器进程。

## 在 Windows 上运行

从仓库根目录执行。使用 JDK 25，设置 `JAVA_HOME`。Stage 编译目标是 Java 21。下面用 `$models` 表示包含 YesSteveModel 和 Colorwheel 项目的工作区，`$sample` 表示包含模型及剧情的完整 Stage V9 示例目录。仓库中的 [examples](../examples) 不包含模型和 CEF 原生运行包。

~~~powershell
$models = 'D:\MinecraftMods'
$sample = 'D:\Flywheel-AIC-Stage-V9'
$desktop = @('-p', 'standalone', '--max-workers=2', "-PysmModelDir=$models/YesSteveModel/model",
    "-PcolorwheelDesktopDir=$models/Colorwheel/desktop")
$env:AIC_STAGE_GL_TEST = '1'
.\gradlew.bat @desktop :stage:test :stage:installDist :stage:distZip
$lib = 'standalone/stage/build/install/stage/lib/*'
$main = 'dev.engine_room.flywheel.stage.Stage'
& "$env:JAVA_HOME/bin/java.exe" --enable-native-access=ALL-UNNAMED '-Daic.ui=flywheel' -cp $lib $main "$sample/game.json"
~~~

两个后端共用安装包。在本目录的 `build/distributions/stage.zip` 中解压 `stage` 目录。Windows 上可以把可信项目的 `game.json` 拖到 `stage/bin/stage-flywheel.cmd`，也可以在 `bin` 目录运行 `.\stage-flywheel.cmd "D:\项目\game.json" frame.png` 导出截图。`stage.bat` 保持原有默认行为。安装包不包含项目模型或剧情。

编译时需要 JCEF API JAR，有本地副本时可传 `-PjcefJar=<绝对路径>`，Gradle 会校验摘要。首次构建还需解析 [WebUI 前端依赖](../webui/webui-runtime.gradle)。缺少 Colorwheel 模块时 Stage 采用基础角色材质。下文完整的 V9 着色器联调需要 Colorwheel。

## 页面、输入与回退

- 打开 `game.json` 或剧情 JS 时，Flywheel 优先读取同目录下的 `flywheel.html`。缺省使用[内置 Vue 页面](../webui/src/web/resources/dev/flywheelui/web/stage.html)。CEF 继续使用原有 `ui.html`。单独打开模型或场景文件时，Flywheel 使用内置页面。
- 自定义页面使用内联 HTML、CSS 和 JS。限制与 [WebUI](../webui/README.md) 一致。实现 `window.aicRender(state)` 接收完整展示状态，可用 `window.aicLight(light)` 接收增量灯光。按钮调用 `window.aicSend("action:start")`、`window.aicSend("next")` 或 `window.aicSend("choice:0")`。剧情选项以 0 开始。Stage 仅执行当前页面允许的动作。
- 后台线程创建 JS 与 Wasm，再使用首份剧情和灯光 JSON 计算初始布局，并栅格化可见的文字和 SVG。GLFW 线程接管页面，绘制前同步最新状态，丢弃来自过期剧情的动作。GL 调用始终在 GLFW 线程执行。
- 窗口输入按 16∶9 画面映射，黑边不接收点击。Flywheel 始终使用 960 × 540 逻辑像素，独立的 UI 画布从 960 × 540 缩放至 3840 × 2160。键盘沿用 Stage 的剧情和调试快捷键。
- 页面发生变化或画布缩放时，Flywheel 向透明 RGBA8 帧缓冲绘制，静止时复用同一纹理。合成沿用 [UI 滤镜](../SHADERS.md)，保留预乘透明度与左上角 UV。着色器作者使用 `sampleUi()` 采样相邻像素。原生加载和回退界面直接合成。
- 自定义页面初始化、事件或绘制失败时，Stage 报告诊断并切回原生界面。按 R 重试当前文档，编辑文件后按 F5 重新读取。调试状态的 `view` 区分 `loading`、`cef`、`flywheel` 和 `native`。`windowStatus.uiWidth` 与 `uiHeight` 记录 UI 画布的物理像素尺寸。

## 复测

`AIC_STAGE_GL_TEST=1` 启用离屏图形断言，检查透明叠放、滤镜上下方向、缓存、缩放、取消按压、无效页面回退和内置页面点击。以下命令使用与上文相同的变量。

~~~powershell
node standalone/stage/src/smoke/test-stage.mjs "$sample" --hidden --flywheel
node standalone/stage/src/smoke/test-stage.mjs "$sample" --hidden

$classes = 'standalone/stage/build/window-check'
& "$env:JAVA_HOME/bin/javac.exe" -encoding UTF-8 -cp $lib -d $classes standalone/stage/src/smoke/WindowCheck.java
foreach ($backend in 'flywheel','cef') {
    & "$env:JAVA_HOME/bin/java.exe" --enable-native-access=ALL-UNNAMED "-Daic.ui=$backend" -cp "$classes;$lib" dev.engine_room.flywheel.stage.WindowCheck "$sample"
}

.\standalone\stage\src\smoke\bench-ui.ps1 -Project "$sample"
~~~

[联调脚本](src/smoke/test-stage.mjs) 在私有副本中验证剧情选择、跨进程读档、语言切换、窗口设置与着色器热重载。`--hidden` 创建隐藏窗口并静音。测试会故意写入错误的 GLSL，检查上一次有效程序仍能工作。Flywheel 测试还会临时写入抛出异常的自定义页面，验证原生回退和重新加载。[指针测试](src/smoke/WindowCheck.java) 通过真实窗口坐标检查黑边、失焦、F11、分辨率变化、菜单、对话和分支。Flywheel 的 `WINDOW_FIRST_PAINT_MS` 记录首帧绘制那一次轮询占用 GLFW 线程的时间，不包含此前的异步等待。CEF 测试使用示例中的 `windows_amd64.tar.gz`。

[对照脚本](src/smoke/bench-ui.ps1) 在输出目录复制 V9 示例并使用[同一份 HTML](src/smoke/paired-ui.html)。先比较固定时间和同一条剧情分支的 6 个非文字像素，每通道容差为 4。随后交替启动独立 JVM，默认预热 512 帧、测量 2048 帧、重复两轮。静止与 30 Hz 灯光两种场景都写入 `results.jsonl`。通过 `-Cache` 可指定专用的 CEF 缓存目录。

以下命令分别使用项目的 CEF 与 Flywheel 页面，为同一剧情帧生成 PNG 并测量静态界面。保留 `$sample/ui.html`，省略 `$sample/flywheel.html` 即可观察内置 Vue 页面。测试存档和浏览器缓存写入构建目录。

~~~powershell
$out = Join-Path (Get-Location) "standalone/stage/build/stage-$([guid]::NewGuid().ToString('N'))"
$null = New-Item -ItemType Directory -Path $out
$flags = @('--enable-native-access=ALL-UNNAMED', '-Daic.offline=true', '-Daic.mute=true',
    "-Daic.archive=$sample/windows_amd64.tar.gz", "-Daic.cache=$out/cache", "-Daic.saves=$out/saves",
    '-Daic.buttons=start', '-Daic.answers=-1,-1', '-Daic.time=1.95', '-cp', $lib)
foreach ($backend in 'cef','flywheel') {
    & "$env:JAVA_HOME/bin/java.exe" @flags "-Daic.ui=$backend" $main "$sample/game.json" "$out/$backend.png"
    & "$env:JAVA_HOME/bin/java.exe" @flags "-Daic.ui=$backend" '-Daic.warmup=512' '-Daic.bench=2048' $main "$sample/game.json"
}
~~~

| 指标 | 含义 |
| --- | --- |
| `cpuFrameMs` | 相邻交换完成时刻之间的墙钟时间，包含输入、界面更新和场景绘制 |
| `cpuUiPaintMs`、`gpuUiPaintMs` | 宿主上传或绘制 UI 纹理的区间，包含缓存命中 |
| `cpuUiRepaintMs`、`gpuUiRepaintMs` | 仅有新纹理内容的帧，静止且无更新时不输出 |
| `gpuFrameMs`、`gpuUiMs` | 原有场景加最终合成的 GPU 区间，以及其中的 UI 合成区间 |
| `lightUpdates`、`uiRepaints` | 发送的灯光更新数和实际生成的新 UI 帧数。CEF 回调可合并更新 |
| `cefBytes`、`flywheelBytes` | CEF 的 BGRA 补丁字节数，以及 Flywheel 的实例与图集上传字节数 |
| `flywheelDrawCalls` | WebUI 绘制调用次数，最终合成单独计时 |

GPU 时间戳来自 Stage 上下文，包含命令之间的等待。CEF 子进程与独立 GPU 上下文的绘制开销不在这些计时中。两条路径的字体栅格和抗锯齿算法不同，像素抽查不代表整幅图片逐字节一致。

## 本机实测

Windows、GraalVM Community JDK 25、GeForce RTX 3060 Laptop GPU。每次启动新的 JVM，在 960 × 540 的隐藏窗口预热 512 帧，再测 2048 帧。两轮对照都用上面的固定剧情和同一份 HTML，第二轮调换启动顺序。末两行使用 V9 自带的 CEF 页面和内置 Vue 界面，仅用于查看实际场景的静态开销。时间单位为毫秒，双数值列依次为 p50 和 p95，发送与重绘列记录次数。

| 页面 · 轮次 · 更新频率 | 后端 | 发送 / 重绘 | 整帧间隔 | 宿主 UI 重绘 | GPU 最终合成 | UI 上传总字节 |
| --- | --- | ---: | ---: | ---: | ---: | ---: |
| 同一 HTML · 1 · 0 Hz | CEF | 0 / 0 | 0.80505 / 1.1016 | — | 0.007168 / 0.017408 | 0 |
| 同一 HTML · 1 · 0 Hz | Flywheel | 0 / 0 | 0.8187 / 1.1462 | — | 0.01024 / 0.017408 | 0 |
| 同一 HTML · 1 · 30 Hz | CEF | 86 / 75 | 1.23315 / 2.2757 | 0.05 / 0.0764 | 0.007168 / 0.017408 | 940800 |
| 同一 HTML · 1 · 30 Hz | Flywheel | 58 / 54 | 0.80025 / 1.32 | 2.78585 / 7.7195 | 0.008192 / 0.017408 | 25272 |
| 同一 HTML · 2 · 0 Hz | Flywheel | 0 / 0 | 0.806 / 1.108 | — | 0.009216 / 0.017408 | 0 |
| 同一 HTML · 2 · 0 Hz | CEF | 0 / 0 | 0.82425 / 1.1682 | — | 0.009216 / 0.017408 | 0 |
| 同一 HTML · 2 · 30 Hz | Flywheel | 67 / 57 | 0.9188 / 1.721 | 2.7885 / 6.6865 | 0.008192 / 0.018432 | 26676 |
| 同一 HTML · 2 · 30 Hz | CEF | 53 / 49 | 0.82355 / 1.216 | 0.0273 / 0.0328 | 0.008192 / 0.017408 | 614656 |
| V9 界面 · 静止 | CEF | 0 / 0 | 0.83445 / 1.1742 | — | 0.016384 / 0.019456 | 0 |
| V9 界面 · 静止 | Flywheel | 0 / 0 | 0.78945 / 1.0887 | — | 0.01536 / 0.017408 | 0 |

两条路径静止时都复用缓存。30 Hz 测试只改变 56 × 56 的色块，CEF 每次更新上传 12,544 字节，Flywheel 每次重绘用 1 次绘制调用和 468 字节。这里的传输差异随界面内容和脏区大小变化。Flywheel 的宿主重绘用时包含页面更新和布局，CEF 只记录宿主收到图像后的处理，因此该列不能用于比较两个引擎的全部 CPU 成本。

启动时用 `-Daic.timings=true` 记录进程开始到第一帧原生画面、目标剧情首帧的间隔。这次静态 V9 测试使用已有的 CEF 缓存，CEF 为 1.029 秒和 3.639 秒，Flywheel 为 1.061 秒和 7.281 秒。这些启动观测没有计入上表。单独测量标题页首次提交可见内容的 GLFW 轮询时，同步布局耗时约 1,904 毫秒，后台布局后为 78.6 毫秒，再把文字与 SVG 栅格化移到后台后为 21.7 毫秒。这三个数字都只计窗口线程的本次轮询时间。前后两次后台版本的固定剧情截图逐像素一致，共检查 960 × 540 个像素。

本机开启图形测试后，Stage 通过 77 项测试。另有 1 项存档目录重定向测试因 Windows 缺少创建符号链接的权限跳过。两个后端均通过 6 点像素比对、窗口与指针测试、V9 联调和重启读档。Flywheel 还通过故障回退和编辑后重载。
