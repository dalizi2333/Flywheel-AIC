# 从输入到画面的延迟复测

在 Windows x64、AMD Ryzen 7 5800H、16 GiB RAM、GeForce RTX 3060 Laptop、NVIDIA 621.47、GraalVM Community 25 上验证。实测结果与样本说明见 [本机结果](RESULTS.md)。完整平台边界见[兼容性报告](../COMPATIBILITY.md)。

## 复现

从 `standalone/webui` 运行。使用 `JAVA_HOME` 指定相同的 GraalVM JDK。需要 Windows 桌面 OpenGL 会话。首次构建完成后，采样脚本使用离线依赖。每个模式重新启动一个 JVM，在同一 JVM 打开两次 Shape Studio。奇数轮按给定顺序，偶数轮反向。复测时尽量保持供电、显示刷新率、后台负载、窗口大小和 JVM 参数不变。

~~~powershell
.\gradlew.bat --offline desktopBundle probeClasses
.\bench\collect.ps1 -Rounds 3 -Samples 120 -Preheat 32 -Modes cpu,gl,async,preheat,isolated
~~~

每轮进程运行记录、原始 CSV、逐项阶段表和总表在 `build/reports/latency/<时间>/`。Node 可选，安装后自动生成汇总。也可在数据目录准备好后运行 `node bench/summarize.mjs <目录>`，只读取形如 `gl-1.csv` 的文件。按开页序号与操作分别报告各轮和合并结果。合并使用原始样本，保留长尾。分位数只描述本机这批连续事件，各次点击共享同一 JVM 的编译与缓存状态。中位数取两个中间观测的均值，p95、p99 使用向上取整的最近秩。n 小于 20 不报 p95，小于 100 不报 p99。

保留原始口径的基线为 `e31ae16` 加测量提交 `190b09f`。如需重做，另在该提交的独立工作树构建 `desktopBundle probeClasses`，不修改正在运行的页面。将那个工作树的模块绝对路径作为 `$old` 使用。

~~~powershell
$old = 'D:\reference\standalone\webui'
$cp = "$old\build\classes\java\probe;$old\build\desktop\lib\*"
.\bench\collect.ps1 -BaselineClasspath $cp -Modes cpu,gl,async,preheat,isolated
~~~

单项复测可以使用 Gradle。阶段统计只有在开启 `-Dflywheelui.profile=true` 后才会生成，探针自己开启此开关。保留的 `interactionBench` 走直接 draw 路径，结果与先 prepare 再 draw 的分段基准分别记录。

~~~powershell
.\gradlew.bat --offline latencyBench --args="cpu cpu-1.csv 120 0"
.\gradlew.bat --offline latencyBench --args="gl gl-1.csv 120 0 motion"
.\gradlew.bat --offline latencyBench --args="cpu preheat-1.csv 120 32"
.\gradlew.bat --offline asyncBench --args="async-1.csv 120"
.\gradlew.bat --offline interactionBench
~~~

### 单独比较 Vue 模板编译方式

在 [组件项目](../components/README.md) 已按锁文件安装依赖后，运行下列命令。脚本仅把内联的 Vue 模板替换成同版本编译器生成的 render 函数，在临时类路径中覆盖该份资源。两边使用相同的运行时 JAR、点击坐标、动作断言与单次采样边界。生成文件不参与正常打包。交替顺序时可交换 `orig` 和 `compiled`。

~~~powershell
node components/compare-template.mjs
$cp = 'build/classes/java/probe;build/desktop/lib/*'
$java = Join-Path $env:JAVA_HOME 'bin/java.exe'
foreach ($round in 1..3) {
    $order = @('orig','compiled')
    if ($round % 2 -eq 0) { [array]::Reverse($order) }
    foreach ($type in $order) {
        $classes = if ($type -eq 'orig') { $cp } else { "build/template-classes;$cp" }
        & $java -Xmx960m --enable-native-access=ALL-UNNAMED -cp $classes LatencyBench cpu "templates/$type-$round.csv" 120 0
        if ($LASTEXITCODE) { throw 'Probe failed' }
    }
}
node bench/summarize.mjs build/reports/latency/templates
~~~

### 引擎模式与预热次数

下列两批复测分别只改一个参数。每次传入的 `$classPath` 均指向同一份桌面包。附加开关仅传给当前基准 JVM，不设置系统环境变量。使用独立目录防止把两批同名开页的样本合并。

~~~powershell
$java = Join-Path $env:JAVA_HOME 'bin/java.exe'
$classPath = 'build/classes/java/probe;build/desktop/lib/*'
foreach ($series in 'modes','preheat-scale') {
    $order = if ($series -eq 'modes') { @('default','latency','throughput') } else { @('warm0','warm32','warm256') }
    foreach ($round in 1..3) {
        foreach ($variant in $order) {
            $options = @('-Xmx960m','--enable-native-access=ALL-UNNAMED')
            $clicks = 0
            if ($series -eq 'modes') { $options += "-Dpolyglot.engine.Mode=$variant" }
            else { $clicks = [int]$variant.Substring(4) }
            & $java @options -cp $classPath LatencyBench cpu "$series/$variant-$round.csv" 120 $clicks
            if ($LASTEXITCODE) { throw 'Probe failed' }
        }
        $order = @($order[1],$order[2],$order[0])
    }
    node bench/summarize.mjs "build/reports/latency/$series"
}
~~~

## 采样边界

| 记录 | 起点和终点 | 额外检查 |
| --- | --- | --- |
| startup | 创建页面前开始，直到完成第一次准备或提交 | 单独输出引擎、脚本初始化与首次 prepare 的时间。进程和 GLFW 启动时间不计入 |
| click | 调用第一次 mouse 之前开始，按下、释放后准备或提交 | 960 × 540，坐标 (745,410)。每次计时结束后断言动作序号 |
| hover | 调用 move 之前开始，直到准备或提交 | 交替悬停两个不同形状按钮，y 为 237 |
| motion | 调用 advance 前开始，直到完成该帧 CPU 提交 | 真实 Motion Lab 循环播放，时间按每秒 60 步推进。断言每次有重绘。这是处理开销，无法由此推导帧率 |
| async | 主线程调用 mouse 或 move 前开始，记录首个快照绘制与最终 settled | 串行工作线程通知接收者，不插入固定轮询间隔。数据含排队和交付，不含游戏帧间隔 |
| NeoForge | 调用 Screen 的输入方法前开始，分别记录首个更新绘制完成、该帧 Post 和含预期动作的稳定帧 Post | [真实游戏探针](../../../neoforge/src/webUi/README.md) 另验证按压、失焦取消、悬停、像素、重开与缩放，计时操作不读回 |
| Stage | 按固定输入序列单独采样 UI 更新、重绘与最终 GPU 合成 | [同页脚本](../../stage/src/smoke/bench-ui.ps1) 把截图检查放在另一批进程，CPU 和 GPU 时间分列 |

两个开页序列各自先做 20 次点击再做 120 次点击，随后对悬停重复同样的次数。记录开页后的第一击及整个预热序列。首击样本只在稳态统计中排除，不会把预热后的第一击当作冷首击。启用 `preheat` 时，另有一个独立页面先运行指定次数，后台执行用时、工作线程累计分配和预热前后 JVM 堆使用量均单列。累计分配不等于常驻内存，堆读数含未回收对象并受 GC 时机影响。

游戏运行后可把三种配置的 `webUiTest*.csv` 分别保存在 `neoforge/build/reports/webui/default`、`preheat32` 和 `preheat256`。在本模块运行 `node bench/game.mjs`，结果写入同一父目录的 `game-timings.csv`。默认配置和两种预热配置各用全新的游戏进程。首次点击与重开只各采一个功能样本，不能从这里得出稳定的分位数。Post 标记观察的是客户端合成进度。当前测试没有采集缓冲交换、GPU 完成、操作系统合成和显示器扫描的总延迟。

## 如何读阶段表

- `total_ns` 是独立墙钟。字段有嵌套，不能把各列相加。原始时延用纳秒，汇总转换为毫秒。分项中位数也不具有可加性。
- `event_ns` 包含 JS 事件调用与返回时的微任务。`checkpoint_ns` 从同步处理程序返回前的标记到调用返回，包含 Vue、MutationObserver、Promise 及边界开销。Shape Studio 在开启探针时用根组件 beforeUpdate 到 updated 记录 `vue_ns`，包含组件补丁与 DOM 写入。`callbacks_ns` 记录 advance 与任务检查点，包含 rAF 和由它引发的 Vue 更新。
- `style_ns` 包括遍历或局部修补、级联、继承和几何字段比较。`layout_ns` 含 Taffy 调用及 DOM 几何发布。即使 `layouts=0`，两个阶段标记之间也有少量耗时。`measure_ns` 为 Java 测量回调体，可能嵌在任一阶段。
- `emit_ns` 含矩阵、裁剪、命中数据与绘制指令写入。`paint_bridge_ns` 只测 Java 回调体，不能把差值全部归为跨语言开销。`raster_ns` 包含 CPU 快照准备，`text_raster_ns` 与 `svg_raster_ns` 标记实际生成字形和 SVG 像素的部分。缓存命中时可为零。
- `queue_ns` 为事件开始到首批工作线程进入的间隔，`worker_ns` 和 `handoff_ns` 累计每批的工作时间和就绪至接收的时间。`first_ns` 记录首个新快照的 CPU 提交。`frames` 记录该交互经过几次绘制。`submit_ns` 不等待驱动完成。
- `allocated_B` 从 JDK ThreadMXBean 取得同步调用线程，或异步时渲染线程与工作线程的累计分配差值。它不包含其他编译线程、原生内存和 GPU 显存。`upload_B` 记录实际实例数据和新图块的上传字节，`draws` 为绘制调用数。

## 运行时取舍

- 每个主机类加载器持有自己的可退役 [PageRuntime](../src/web/java/dev/flywheelui/web/PageRuntime.java)，稳定的源和 Wasm 输入可重用。每页的 Context、Vue、DOM、Wasm 实例和动作队列隔离。参见 [GraalVM 嵌入说明](https://www.graalvm.org/latest/reference-manual/embed-languages/) 和 [JavaScript 线程模型](https://www.graalvm.org/latest/reference-manual/js/Multithreading/)。`-Dflywheelui.shared=false` 可禁用共享。关闭顺序、错误构造和在途预热由 RuntimeProbe 覆盖。
- 按节点保留样式与命令，只有相关选择器、继承或子树失效时刷新。已有文字的相同测量结果可跳过重排。兄弟关系、结构变化和混合尺寸依赖会扩大工作范围。矩阵变化更新绘制和逆变换命中。这里没有建立独立合成线程。
- 按下样式来自实际 `:active` 状态。工作线程及时取得按下事件时可以先显示这一帧。若按下与释放合并，第一次看到的就是业务更新。没有伪造一次点击或在页面外画临时按钮。相邻移动事件合并，按键和点击保持顺序，快照未就绪时继续使用上一次画面。
- [PageTrace](../src/web/java/dev/flywheelui/web/PageTrace.java) 用于决定是否更换命令传输。基线 Java `__paint` 回调体只有总时长的一小部分，因此本轮保留局部命令写入，未引入 TypedArray / ByteBuffer 全量编解码。更大页面需要重新比较桥接、分配、布局和绘制成本。
