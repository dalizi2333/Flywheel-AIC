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
- 窗口输入按 16∶9 画面映射，黑边不接收点击或滚轮。Flywheel 使用 960 × 540 逻辑像素，独立的 UI 画布从 960 × 540 缩放至 3840 × 2160。滚轮按每格三行向页面投递，保留触控板的小数增量。
- Flywheel 页面优先处理文本编辑、Tab、Shift+Tab、Ctrl+A、方向键、Home、End、Delete 和按钮确认。页面消费的按键不会同时推进剧情或改变播放位置。未消费的按键沿用原有剧情快捷键。F5 至 F9 及 F11 仍由宿主处理。GLFW 字符回调传递已提交的 Unicode 文本，包含输入法最终提交的文字。当前 GLFW 接口不提供原生预编辑过程，组合事件在 [Web API 探针](../webui/apis/README.md) 中单独验证。
- 取得页面所有权后，GLFW 线程通过 `WebPage.tick()` 推进计时器、动画和请求帧。静止帧只检查下一次任务的唤醒时间。退出窗口时先释放页面，再调用 `WebPage.shutdown()` 退役共享引擎。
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

.\standalone\stage\src\smoke\test-motion.ps1 -Project "$sample"
.\standalone\stage\src\smoke\bench-ui.ps1 -Project "$sample" -Repeats 2 -Warmup 512 -Frames 6144
~~~

[联调脚本](src/smoke/test-stage.mjs) 在私有副本中验证剧情选择、跨进程读档、语言切换、窗口设置与着色器热重载。`--hidden` 创建隐藏窗口并静音。测试会故意写入错误的 GLSL，检查上一次有效程序仍能工作。Flywheel 测试还会临时写入抛出异常的自定义页面，验证原生回退和重新加载。[指针测试](src/smoke/WindowCheck.java) 通过真实窗口坐标检查黑边、失焦、F11、分辨率变化、菜单、对话和分支。Flywheel 的 `WINDOW_FIRST_PAINT_MS` 记录首帧绘制那一次轮询占用 GLFW 线程的时间，不包含此前的异步等待。CEF 测试使用示例中的 `windows_amd64.tar.gz`。

窗口测试还会安装一个短小的文本页，调用实际注册的 GLFW 按键与字符回调，检查选区、中文与补充平面字符、键盘焦点、滚动容器、指针捕获、计时器和请求帧。滚轮测试从已知窗口坐标调用同一个映射函数，不移动用户鼠标。通过时输出 `WINDOW_WEB_INPUT_PASS`。

[MotionLab 联调](src/smoke/test-motion.ps1) 在新的构建目录复制 V9 项目。它把 [Vue SFC 的构建产物](../webui/src/desktop/MotionLab.html) 写到副本的 `flywheel.html`，只追加测试用的 `aicRender` 和消息名称映射。脚本先用 Stage 导出 `studio.png`，再通过隐藏窗口点击 Floating UI 浮层、选择 400 毫秒、切换 Headless UI 开关并播放动画。测试要求播放过程有多次重绘，结束后停画，成功时输出 `WINDOW_MOTION_PASS`。项目原件、组件产物和游戏命令列表都保持原样。

[对照脚本](src/smoke/bench-ui.ps1) 在输出目录复制 V9 示例并使用[同一份 HTML](src/smoke/paired-ui.html)。先比较固定时间和同一条剧情分支的 6 个非文字像素，每通道容差为 4。随后交替启动独立 JVM，默认预热 512 帧、测量 2048 帧、重复两轮。上面的命令把测量延长至 6144 帧，以收集足够的实际重绘样本。静止与 30 Hz 灯光两种场景都写入 `results.jsonl`。

两个 PowerShell 脚本均可用 `-StageHome` 指向解压的 `stage` 目录。对照脚本还可用 `-Cache` 指定专用 CEF 缓存。若只需复测第二轮动态场景，将 `-Repeats 2` 换为 `-FirstRound 2 -Repeats 1 -SweepHz 30`，即可保留先 Flywheel 后 CEF 的顺序。每次调用会单独生成输出目录，保留之前的记录。

以下命令分别使用项目的 CEF 与 Flywheel 页面，为同一剧情帧生成 PNG 并测量静态界面。保留 `$sample/ui.html`，省略 `$sample/flywheel.html` 即可观察内置 Vue 页面。测试存档和浏览器缓存写入构建目录。

~~~powershell
$out = Join-Path (Get-Location) "standalone/stage/build/stage-$([guid]::NewGuid().ToString('N'))"
$null = New-Item -ItemType Directory -Path $out
$flags = @('--enable-native-access=ALL-UNNAMED', '-Xmx768m', '-Daic.timings=true', '-Daic.offline=true', '-Daic.mute=true',
    "-Daic.archive=$sample/windows_amd64.tar.gz", "-Daic.cache=$out/cache", "-Daic.saves=$out/saves",
    '-Daic.buttons=start', '-Daic.answers=-1,-1', '-Daic.time=1.95', '-cp', $lib)
foreach ($backend in 'cef','flywheel') {
    & "$env:JAVA_HOME/bin/java.exe" @flags "-Daic.ui=$backend" $main "$sample/game.json" "$out/$backend.png"
    & "$env:JAVA_HOME/bin/java.exe" @flags "-Daic.ui=$backend" '-Daic.warmup=512' '-Daic.bench=6144' $main "$sample/game.json"
}
~~~

| 指标 | 含义 |
| --- | --- |
| `cpuFrameMs` | 相邻交换完成时刻之间的墙钟时间，包含输入、界面更新和场景绘制 |
| `cpuUiPaintMs`、`gpuUiPaintMs` | 宿主上传或绘制 UI 纹理的区间，包含缓存命中 |
| `cpuUiRepaintMs`、`gpuUiRepaintMs` | 仅有新纹理内容的帧，静止且无更新时不输出 |
| `gpuFrameMs`、`gpuUiMs` | 原有场景加最终合成的 GPU 区间，以及其中的 UI 合成区间 |
| `gpuSamples`、`gpuRingWaits` | 纳入统计的 GPU 帧数和复用查询槽时 GPU 尾部时间戳尚未就绪的次数 |
| `lightUpdates`、`uiRepaints` | 发送的灯光更新数和实际生成的新 UI 帧数。CEF 回调可合并更新 |
| `cefBytes`、`flywheelBytes` | CEF 的 BGRA 补丁字节数，以及 Flywheel 的实例与图集上传字节数 |
| `flywheelDrawCalls` | WebUI 绘制调用次数，最终合成单独计时 |

每个时间指标分别排序。p50 取中位数，样本数为偶数时取中间两个数的平均值。p95 和 p99 使用最近秩，取从 1 起算的第 ⌈0.95 × n⌉ 和第 ⌈0.99 × n⌉ 项。某指标样本不足 20 时省略 p95，不足 100 时省略 p99 并单独输出 `max`。例如 `cpuUiRepaintMs` 的样本数是 `uiRepaints`，而 `gpuUiMs` 的样本数是 `gpuSamples`。

截图在单独进程完成。计时期间不回读帧缓冲像素。GPU 时间戳查询使用 64 帧环形缓冲，复用前获取旧的时间戳，尾部结果在墙钟计时结束后回收。GPU 区间来自 Stage 上下文，包含命令之间的等待。CEF 子进程与独立 GPU 上下文的绘制开销不在这些计时中。两条路径的字体栅格和抗锯齿算法不同，像素抽查不代表整幅图片逐字节一致。

## 最终发布包复测

`stage.zip` 的 SHA-256 前缀为 `A26ED7855290EC3C`。解压到带空格的路径，核对全部 44 个文件，以及 JAR 内 11 份 Web 资源。GL 套件 80 项通过，1 项因 Windows 符号链接权限跳过。默认 CEF 与 Flywheel 的 F11、失焦和指针检查通过，Flywheel 还验证了文本输入。固定剧情截图与 `e31ae16` 一致。

更新后的 [Motion Lab](../webui/components/README.md) 浮层在隐藏时保留尺寸以便定位。未等下一帧就连续点击时，旧命中表可能把下一次输入投递给已经关闭的菜单。运行时现会在必要时重算下一次命中，测试无需手动插入重绘。未修改的窗口脚本成功选定 400 ms，播放时重绘 14 次，结束后 120 ms 没有重绘和新消息。

同一份解压包对 [paired-ui.html](src/smoke/paired-ui.html) 各开一个独立 JVM，先测 30 Hz，随后测 0 Hz。每次预热 512 帧、采样 6,144 帧，GPU 查询没有等待。30 Hz 的 172 次更新合并为 152 次重绘，CPU 重绘 p50 / p95 / p99 为 1.9164 / 4.8593 / 7.0166 ms，每次上传 468 B、发出 1 次绘制。GPU 最终合成 p50 为 0.01024 ms。0 Hz 时没有更新、重绘或上传，仍每帧合成已有页面纹理。见[两次原始输出](../webui/bench/results/final-stage.jsonl)。这一批只测 Flywheel，前一批的 CEF 对照保留如下。

## 首轮对照 · 219ca31

2026 年 12 月 31 日在 Windows、GraalVM Community JDK 25 和 GeForce RTX 3060 Laptop GPU 上，用解压后的 Stage 运行 V9 示例。每次启动新 JVM，堆上限 768 MiB，使用已有的 CEF 缓存。窗口为 960 × 540，隐藏且关闭垂直同步。每次预热 512 帧，测量 6144 帧。各时间列中的三个数依次为 p50、p95、p99。每次均取得全部 GPU 样本，`gpuRingWaits` 为 0。

### 同一页面，30 Hz 灯光更新

两个后端加载相同 HTML，使用相同剧情分支和着色器。第一轮先跑 CEF，第二轮先跑 Flywheel。正式计时前，两张截图的 6 处抽查均在容差内。更新期间只改变一个 56 × 56 的色块。每次重绘 CEF 上传 12,544 字节，Flywheel 上传 468 字节并使用一次 UI 绘制调用。这里只计算从宿主向界面纹理或渲染缓冲上传的数据，传输量随页面和脏区变化。

| 页面与后端 | 发送 / 重绘 | 整帧间隔 ms | 宿主 UI 重绘 ms | GPU 重绘区间 μs | GPU 合成 μs | 上传总字节 |
| --- | ---: | ---: | ---: | ---: | ---: | ---: |
| 同页 · 第 1 轮 · CEF | 195 / 174 | 0.98345 / 1.6477 / 2.0731 | 0.0388 / 0.062 / 0.0908 | 7.168 / 8.192 / 9.216 | 8.192 / 17.408 / 19.456 | 2182656 |
| 同页 · 第 1 轮 · Flywheel | 204 / 185 | 0.93045 / 1.8282 / 4.5359 | 2.3482 / 6.1615 / 9.0351 | 12.288 / 19.456 / 20.48 | 8.192 / 18.432 / 20.48 | 86580 |
| 同页 · 第 2 轮 * · Flywheel | 200 / 177 | 0.93455 / 1.7128 / 4.0647 | 2.3935 / 5.6317 / 6.8103 | 12.288 / 19.456 / 20.48 | 7.168 / 17.408 / 19.456 | 82836 |
| 同页 · 第 2 轮 * · CEF | 223 / 201 | 1.11975 / 1.9642 / 2.6402 | 0.0453 / 0.0848 / 0.2176 | 7.168 / 8.192 / 9.216 | 7.168 / 17.408 / 19.456 | 2521344 |
| 同页 · 复测 * · Flywheel | 219 / 199 | 1.0199 / 1.9418 / 4.6565 | 2.5796 / 4.6827 / 6.4242 | 12.288 / 19.456 / 19.456 | 7.168 / 17.408 / 19.456 | 93132 |
| 同页 · 复测 * · CEF | 258 / 232 | 1.31425 / 2.2838 / 3.3309 | 0.05535 / 0.107 / 0.1442 | 7.168 / 8.192 / 9.216 | 7.168 / 16.384 / 19.456 | 2910208 |

30 Hz 是宿主设定的更新频率。各次运行经过的墙钟时间不同，部分更新还可能合并。首轮 Flywheel 的整帧中位间隔较短，p99 较长。两者的最终合成区间接近。宿主重绘对 Flywheel 计入页面变化和布局处理，对 CEF 只计收到补丁后的处理。该列无法衡量两个引擎的完整 CPU 成本。

### 静止页面

同页行继续使用相同 HTML。V9 行使用示例的 CEF 界面与内置 Vue 界面，显示同一段剧情，仅用于检查实际页面在静止时的开销。

| 页面与后端 | 整帧间隔 ms | GPU 合成 μs | 重绘次数 | 上传总字节 |
| --- | ---: | ---: | ---: | ---: |
| 同页 · 第 1 轮 · CEF | 0.9583 / 1.5835 / 1.9255 | 7.168 / 17.408 / 19.456 | 0 | 0 |
| 同页 · 第 1 轮 · Flywheel | 0.8278 / 1.2242 / 1.5073 | 10.24 / 17.408 / 19.456 | 0 | 0 |
| 同页 · 第 2 轮 · Flywheel | 0.8449 / 1.256 / 1.5389 | 8.192 / 17.408 / 19.456 | 0 | 0 |
| 同页 · 第 2 轮 · CEF | 0.9254 / 1.502 / 1.8943 | 8.192 / 17.408 / 19.456 | 0 | 0 |
| V9 · 首次 * · CEF | 0.95755 / 1.531 / 1.916 | 16.384 / 19.456 / 21.504 | 1 | 30976 |
| V9 · 首次 * · Flywheel | 0.9687 / 1.6647 / 2.3477 | 9.216 / 18.432 / 20.48 | 0 | 0 |
| V9 · 复测 * · CEF | 1.139 / 2.0117 / 2.8048 | 15.36 / 20.48 / 22.528 | 1 | 30976 |
| V9 · 复测 * · Flywheel | 0.88565 / 1.5309 / 2.1093 | 12.288 / 17.408 / 20.48 | 0 | 0 |

星号标记可能受后台任务影响的记录。首次测试中，另一项 Java 任务在第二轮 30 Hz 切换后端时启动，并与随后两次 V9 测量重叠。复测从 Flywheel 开始，重复第二轮动态场景和 V9 静态场景。复测开始时已有一个外部 JVM，两个额外客户端在 CEF 动态场景期间启动。两次结果均保留，解读动态场景时优先看第一轮。静态 V9 的 CEF 两次各重绘一次，宿主耗时分别为 0.0452 和 0.0398 毫秒，只报告这两次原始重绘用时。

### 发布包与联调

本机启用图形测试后，Stage 的 81 项测试中有 80 项通过。Windows 未授予创建符号链接的权限，存档目录重定向测试 `StageStorageTest.refusesRedirectedSaveDirectoryAndSlot()` 跳过。Flywheel 的 V9 联调通过了剧情选择、重启读档、灯光与着色器切换、故障回退和重载。窗口检查通过了 F11、失焦、指针、滚轮、文本编辑和动画唤醒测试。本次 CEF 复测覆盖同页像素、动态对照、V9 静态画面、窗口、失焦与指针输入。

将 `stage.zip` 解压到带空格的路径后，44 个文件与 `installDist` 的对应文件逐一通过 SHA-256 比对。用 `stage-flywheel.cmd` 导出的 960 × 540 固定剧情 PNG 与 `e31ae16` 的 Flywheel 基线逐字节一致。用同一解压目录启动 MotionLab 后，浮层和开关操作成功，400 毫秒动画在首次验证和最终打包验证中分别重绘 12、20 次，结束后均停止重绘。重绘次数受窗口轮询与系统负载影响，只用来确认动画时钟在工作。补上小样本省略 p95 的规则后，最终 ZIP 还通过了双后端 12 帧短样本检查。

## 早期版本对照

<details>
<summary>e31ae16 的 2048 帧测量与启动优化记录</summary>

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

</details>
