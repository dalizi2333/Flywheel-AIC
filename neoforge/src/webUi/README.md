# Flywheel Web UI · NeoForge 验证客户端

正式模组已提供 [BundledPage 公共接口](../../../common/src/api/java/dev/engine_room/flywheel/api/gui/BundledPage.java)。正常客户端按[接入指南](../../../standalone/webui/sdk/README.md)使用，不需要 F8 测试模组。下文命令用于开发回归。

在仓库根目录使用 JDK 25 和具有 OpenGL 3.3 核心上下文的桌面会话。运行任务先构建 `standalone/webui` 的 `runtimeBundle`。首次运行还需要 NeoForge 和 Minecraft 的客户端资源。

```powershell
.\gradlew.bat -PflywheelWebUi :flywheel-neoforge:runWebUi
```

启动后自动打开 Shape Studio。用鼠标切换圆角形状和颜色，点击 Next color 会改变色板并记录 `count:N`。Tab 和 Shift+Tab 移动焦点，Enter 或空格激活按钮，Esc 返回原界面，F8 重新打开。窗口失去焦点时取消指针操作并暂停页面时钟，恢复焦点后继续。

## 调试本地 HTML

给交互任务传入 `-PflywheelWebUiPage=<绝对路径>`。以下命令打开从 `standalone/webui/components/src/MotionLab.vue` 构建的 Motion Lab。试试切换时长、循环播放和播放按钮。也可以换成自己的 UTF-8 HTML。每次通过 F8 打开时都会重读文件，编辑后按 Esc、F8 刷新。

```powershell
$page = (Resolve-Path -LiteralPath '.\standalone\webui\src\desktop\MotionLab.html').Path
.\gradlew.bat -PflywheelWebUi "-PflywheelWebUiPage=$page" :flywheel-neoforge:runWebUi
```

仅打开自己信任的自包含页面。请把 CSS 和脚本直接写入 HTML，Vue 由运行时提供。页面可以通过 `window.aicSend("action")` 向交互客户端发送日志动作。自动验收使用固定示例，忽略此路径参数。

- 页面使用 960 × 540 逻辑像素。目标按窗口物理像素等比缩放并居中，文字按目标分辨率栅格化。鼠标坐标从 Minecraft 向上取整的 GUI 尺寸换算回页面坐标。滚轮以行作为增量单位。除按钮操作外，界面还转发字符、方向键、Home、End、PageUp、PageDown、Delete、退格、Ctrl+A 和 Shift 选区操作。
- 读取文件、创建页面、执行脚本、布局与准备文字图块由同一个后台线程串行完成。加载中按 Esc 可立即返回，正在初始化的页面会在完成后释放。自定义页面出错时会显示原因，修正文件后按 Enter 重试，Esc 退出。
- 首次布局完成后，渲染线程才创建页面纹理。后台线程接收输入、执行回调并发布绘制指令。渲染线程每帧接收可用的指令，等待期间继续显示上一帧。调整窗口大小时先用现有指令适配新的像素密度，再接收后台更新的布局。耗时脚本仍会推迟页面响应。
- 可选的 `-PflywheelWebUiPreheat=32` 在启动时给后台线程安排一次预热，取值为 0 到 512，默认 0 关闭。预热使用隔离的 Shape Studio 示例，模拟指定次数的点击，不加载用户页面，也不产生用户动作。页面加载排在该任务后。预热未结束时，加载请求会等待该任务完成。

## 自动验收

```powershell
.\gradlew.bat -PflywheelWebUi :flywheel-neoforge:runWebUiTest :flywheel-neoforge:runWebUiTestCompat
.\gradlew.bat -PflywheelWebUi :flywheel-neoforge:runWebUiMotionTest :flywheel-neoforge:runWebUiMotionTestCompat
.\gradlew.bat :flywheel-neoforge:runTest :flywheel-neoforge:runTestCompat :flywheel-neoforge:jar
```

每组启动两个独立客户端，后缀为 `Compat` 的加载 Sodium 和 Iris。前两组检查模组列表、渲染线程、宿主 GL 状态、主画面合成和退出清理。每个客户端使用 `neoforge/run/` 下与配置同名的游戏目录，在 `neoforge/build/reports/webui/` 写入报告。任务要求文本报告开头为 `PASS`，并在后台线程与运行时关闭后收到 `shutdown=complete`。第三组运行原有的两组 mixin 审计并构建正式包。

| 任务 | 输出前缀 | 验证内容 |
| --- | --- | --- |
| `runWebUiTest`、`runWebUiTestCompat` | `webUiTest`、`webUiTestCompat` | Shape Studio 的 `.txt`、`.png`、`-resized.png`、`-early.csv`、`-latency.csv` |
| `runWebUiMotionTest`、`runWebUiMotionTestCompat` | `webUiMotionTest`、`webUiMotionTestCompat` | Motion Lab 的 `.txt`、`.png`、`-menu.png`、`-switch.png`、`-playing.png`、`-finished.png`、`-motion.csv` |

**Shape Studio** 在首次加载时模拟 Esc 取消，检查界面尚未申请页面纹理，再重新打开。它核对透明页边、合成后的像素、静止帧复用，以及两次鼠标点击和一次 Enter 对应的 `count:1`、`count:2`、`count:3`。随后按 Esc 关闭界面，沿 F8 的入口重新创建页面，把测试窗口改为奇数尺寸，核对新页面第一次点击、按住时的 `:active`、失焦取消与恢复、松开和两个选项的 `:hover` 像素。最后检查两次绘制后的退出均释放了纹理。

**Motion Lab** 从游戏主画面的颜色缓冲验证 Floating UI 菜单位置、1200 ms 时长、Headless UI 开关的 CSS 过渡和 Vue 逐帧更新的曲线标记。每次重绘后在对应区域采样，记录白色滑块或橙色标记的中心坐标，单位为逻辑像素。检查中间帧、终点、动作顺序与播放结束。标记中心与三次曲线在同一横坐标的纵向偏差须小于 2 个逻辑像素。文本报告包含传入页面的 UTF-8 HTML 的 SHA-256。截图和轨迹用于功能验收，不参与延迟采样。

## 延迟测量

Shape Studio 在功能验收后，先交替悬停 Bevel 与 Round，再连续点击 Next color。每类操作先跑 20 次预热，再测量 120 次。每次等待上一项稳定才发出输入。样本期间关闭截图、读回、逐帧 GL 状态快照和逐动作日志。最后一次稳定帧打点之后再检查按钮颜色并输出 CSV。报告的 p50 取中间两个数的均值，p95 和 p99 采用最近秩计算，以毫秒为单位，排除 `phase=warmup`。

| CSV 字段 | 含义 |
| --- | --- |
| `input_ns` | 测试直接调用 Minecraft Screen 的输入方法之前的单调时刻，鼠标按下与松开连续发送 |
| `first_draw_start_ns`、`first_draw_end_ns` | 新页面指令第一次送入渲染线程 draw 的开始与返回时刻，含 GL 提交 |
| `first_composite_ns` | 第一次更新纹理后在同帧 `RenderFrameEvent.Post` 入口的时刻 |
| `stable_composite_ns` | 所有已入队输入、布局和绘制都完成的 Post 时刻。按下与松开分两批处理时分别更新纹理 |
| `draws`、`frames` | 页面重绘次数和等待期间经过的 Post 次数 |
| `first_gl_draw_calls`、`first_upload_bytes` 及 `last_`、`total_` 对应字段 | 首次、最后一次和累计的页面 GL draw 调用次数和资源上传字节数。在 Post 打点后读取已有计数，不查询 GPU，也不含宿主 GUI 合成 |
| `first_`、`last_` 开头的其余字段 | 首次与最后一次重绘的 `AsyncPage.Timing`、`PageTrace.Sample`。其中 `input/start/ready/received` 是入队、后台开始、后台完成、渲染线程收到的绝对时刻，其余 `_ns` 字段记录阶段耗时，部分阶段互相包含，不宜直接相加 |

时间戳来自同一 JVM 的 `System.nanoTime()`。减去 `input_ns` 可得起点到各阶段的延时。它包含宿主帧调度和分析计数开销，未测量硬件输入、GPU 完成、交换缓冲或显示器扫描。另存的 `-early.csv` 记录功能验收中的头两次点击、Enter 和重开后的一次点击。`phase=functional` 按交互顺序编号，Enter 的坐标为 -1。起止打点同上，等待稳定帧后才读回像素。首次加载、Esc、`CPU draw us` 和 `input to settled frame ms` 来自功能验收，不纳入预热后统计。

比较启动预热时，请先保存每轮文件。下面的命令把三种设置的输出分开放到新目录，再用 [game.mjs](../../../standalone/webui/bench/game.mjs) 生成 `game-timings.csv`。运行前需准备 Node.js，并尽量保持相同窗口大小、帧率限制和系统负载。

```powershell
$reports = '.\neoforge\build\reports\webui'
$series = Join-Path $reports (Get-Date -Format 'yyyyMMdd-HHmmss')
foreach ($count in 0, 32, 256) {
    .\gradlew.bat -PflywheelWebUi "-PflywheelWebUiPreheat=$count" :flywheel-neoforge:runWebUiTest :flywheel-neoforge:runWebUiTestCompat
    if ($LASTEXITCODE) { throw "Web UI verification failed at $count" }
    $label = if ($count) { "preheat$count" } else { 'default' }
    $output = New-Item -ItemType Directory -Path (Join-Path $series $label)
    Get-ChildItem -LiteralPath $reports -File -Filter 'webUiTest*' | Copy-Item -Destination $output.FullName
}
node .\standalone\webui\bench\game.mjs $series
```

## 最终复测

游戏端和桌面使用同一份运行时，SHA-256 前缀为 `544F89BFE07BEC7B`。组件页面前缀为 `29EA5C624070C0DF`。三组预热配置各自运行原生与 Sodium + Iris 两个客户端，轮换顺序。最新的首次变化帧、稳定帧、重新开页、交互分位数与启动代价见[最终对照](../../../standalone/webui/bench/FINAL.md)。本节之后的旧数据单独保留以便复算。

## 首轮对照 · 219ca31

历史测试环境为 Windows x64、GeForce RTX 3060 Laptop、驱动 621.47、OpenGL 3.3，Minecraft 26.1.2 与 NeoForge 26.1.2.53-beta。兼容路径使用 Sodium 0.9.1 和 Iris 1.11.2 快照，未开启光影包。四组使用相同的运行时 JAR，SHA-256 前缀为 `26B47642FCB7BDB7`。更多采样说明见[延迟复测](../../../standalone/webui/bench/README.md)。

表中时间单位为毫秒。首次点击单独列出首个变化帧和稳定帧，每组只有一次观察。后两类交互每类各 120 个样本，列出首个变化帧的中位数和 p95。最后一列为点击时首次绘制就达到稳定状态的次数。

| 客户端 | 启动预热次数 | 首次点击 首帧 / 稳定 | 连续悬停 p50 / p95 | 连续点击 p50 / p95 | 点击首帧即稳定 |
| --- | ---: | ---: | ---: | ---: | ---: |
| 原生 | 0 | 42.81 / 161.83 | 16.70 / 17.70 | 16.65 / 18.15 | 120 / 120 |
| Sodium + Iris | 0 | 29.98 / 131.61 | 16.61 / 17.79 | 16.66 / 17.89 | 118 / 120 |
| 原生 | 32 | 25.83 / 94.83 | 16.61 / 18.15 | 16.68 / 18.44 | 117 / 120 |
| Sodium + Iris | 32 | 29.33 / 80.53 | 16.60 / 17.78 | 16.66 / 17.74 | 118 / 120 |
| 原生 | 256 | 29.10 / 78.57 | 16.57 / 18.08 | 16.72 / 18.98 | 117 / 120 |
| Sodium + Iris | 256 | 28.60 / 81.32 | 16.67 / 17.50 | 16.72 / 17.77 | 119 / 120 |

- 在这组记录中，预热后首次点击较早稳定。连续点击的中位数接近一帧。预热会占用启动资源，首次交互样本量不足以推断普遍收益，默认仍关闭。各次首次绘制前的等待见[启动时序](../../../standalone/webui/bench/results/game-startup.csv)，包含并行的游戏初始化。
- 预热 32 次的兼容客户端首次测量与另外两个游戏进程启动重叠。该轮连续点击 p50 / p95 为 16.81 / 33.36 毫秒，保留在 `preheat32-mixed`。表中采用其他客户端退出后单独补跑的一轮。
- 在 997 × 561 的页面纹理上，六组悬停和点击的页面 GL 调用中位数、p95 均为一次，悬停上传字节数的中位数和 p95 均为 1,768，点击两项均为 1,716。少数分两次绘制的点击上传 3,432 字节。两种窗口尺寸下原生与兼容截图的面板内部差异均为零，检查区域分别包含 489,922 与 387,549 个像素，未比较动画全景背景。

本次 Motion Lab 页面的 SHA-256 前缀为 `505AD49230DA4DA6`，两端均记录到 49 次重绘、10 个滑块位置和 35 个标记位置。曲线最大纵向偏差分别为 0.119 和 0.130 个逻辑像素。打开、展开菜单、开启循环和播放结束四个状态的两端截图，在 1120 × 630 页面区域中逐像素一致。播放中的截图取样时刻不同，所以按标记轨迹核对动画。

## 接入边界

- 只有传入 `-PflywheelWebUi` 才会注册测试源集和五个运行任务。Flywheel 正式包与原有运行配置均不加载此客户端。
- 页面运行时与 GraalJS、GraalWasm 位于单独的类加载器。每次打开界面都创建新页面，关闭界面时同步释放纹理和 GL 资源，后台任务结束后再释放脚本上下文。加载器保留到客户端停止，避免重复加载 Truffle 原生库。最后一个任务完成后调用 `WebPage.shutdown()` 并关闭加载器。
- LWJGL 和 OpenGL 上下文由 Minecraft 提供。`WebUiScreen` 在 `RenderFrameEvent.Pre` 中用 Minecraft 的颜色渲染通道更新透明 `TextureTarget`，再由原生 `GUI_TEXTURED_PREMULTIPLIED_ALPHA` 管线合成。交互运行不执行像素读回。
- 本测试使用独立界面，不打开存档，不验证世界内 HUD、光影包或其他图形后端。通过 `charTyped` 接收已提交的字符，未接入操作系统的输入法预编辑。交互模式在游戏 tick 和鼠标按下、松开时读取窗口焦点。自动验收注入确定的焦点与指针坐标，复用相同的焦点切换、取消、鼠标和键盘处理函数，避免操作者移动鼠标或切到后台干扰测试。它不验证操作系统向 GLFW 投递事件的先后。
