# Stage 独立界面

Stage 默认在同一 JVM 内运行 [Flywheel UI](../webui/README.md)，用 OpenGL 4.3 合成角色、场景与透明界面。发布包包含内置 Vue 页面，启动无需浏览器进程、原生浏览器包、安装器或浏览器缓存。剧情、存档、语音、窗口设置和调试协议仍由 Stage 管理。

## 从旧项目迁移

| 项目内容 | Stage 启动行为 |
| --- | --- |
| `game.json` 或剧情 JS，目录中没有自定义页面 | 直接显示[内置 Vue 界面](../webui/src/web/resources/dev/flywheelui/web/stage.html) |
| 旧项目只有 `ui.html` | 保留原文件，不读取或执行。使用内置界面，在控制台及调试状态的 `uiMigration` 中提示迁移 |
| 剧情目录中有 `flywheel.html` | 只加载该文件。即使旁边还有 `ui.html`，也不会加载旧页 |
| 单独打开场景、演员清单或模型 | 使用内置页面，忽略旁边的界面脚本 |

原有剧情项目可以先直接运行。需要保留自定义外观时，参考 [Stage 示例页面](src/smoke/paired-ui.html)，把适配过的 HTML、CSS 和经典 JS 一起写入新的 `flywheel.html`。旧页面中依赖 Chromium、外部脚本、网络请求或 WebGL 画布的功能需要单独迁移。请保留旧文件并检查依赖，避免仅靠重命名旧页面来切换。Stage 页面使用[运行时支持的 Web API](../webui/apis/README.md)。

- `flywheel.html` 必须是项目根目录下的 UTF-8 普通文件，大小至多 1 MiB。目录、符号链接、无效编码和超限文件会在读取阶段报错。重新加载失败时保留当前可用剧情。
- Stage 只读取用户选择的本地项目。只应打开可信的模型、项目脚本与着色器。页面只能通过宿主提供的接口收发消息。
- 旧启动命令可以移除 `-Daic.ui`。保留 `-Daic.ui=flywheel` 不影响行为，其他显式值会在创建窗口前收到迁移提示。新包可以解压至新目录，避免旧版运行库与新包混放。项目目录及存档无需移动。

## 在 Windows 上运行

在仓库根目录打开 PowerShell 7，使用 JDK 25。Stage 编译目标为 Java 21。`$models` 表示包含 YesSteveModel 和 Colorwheel 的工作区，`$sample` 是完整 V9 示例目录。仓库中的 [examples](../examples) 不含模型。首次构建需解析 [WebUI 依赖](../webui/webui-runtime.gradle)。依赖已缓存后可加 `--offline`。

~~~powershell
$models = 'D:\MinecraftMods'
$sample = 'D:\Flywheel-AIC-Stage-V9'
$desktop = @('-p', 'standalone', '--max-workers=2', "-PysmModelDir=$models/YesSteveModel/model",
    "-PcolorwheelDesktopDir=$models/Colorwheel/desktop")
$env:AIC_STAGE_GL_TEST = '1'
.\gradlew.bat @desktop :stage:test :stage:installDist :stage:distZip :stage:verifyGuiDistribution

$stage = (Resolve-Path 'standalone/stage/build/install/stage').Path
& "$stage/bin/stage.bat" "$sample/game.json"
~~~

`:stage:verifyGuiDistribution` 会检查安装目录和所有依赖 JAR，拒绝浏览器组件并核对 Flywheel 页面与布局引擎。发布包是 `standalone/stage/build/distributions/stage.zip`。解压后使用其中的 `stage/bin/stage.bat`，也可以把项目拖到兼容入口 `stage-flywheel.cmd`。可选的第二个路径用于导出 PNG，不进入交互循环。发布包不含模型、剧情或存档。省略 Colorwheel 模块时 Stage 使用基础角色材质。下面的 V9 材质联调使用 Colorwheel。

~~~powershell
& "$stage/bin/stage.bat" "$sample/game.json" title.png
& "$stage/bin/stage.bat" --headless --console "$sample/game.json"
~~~

## 自定义页面与回退

最小的剧情页可以使用以下桥接。对话按钮、选项和菜单提交的是当前剧情允许的动作。使用 `textContent` 显示来自项目的文本，避免把台词当作 HTML 解析。

~~~html
<!doctype html>
<html><head><meta charset="utf-8"><style>
body { margin:0; font:20px "Microsoft YaHei UI"; }
#panel { position:absolute; left:42px; top:240px; width:876px; padding:24px; background:#fff7e7; }
button { margin:6px; padding:12px; background:#f4c995; }
</style></head><body><div id="panel"></div><script>
const panel = document.getElementById('panel');
function button(label, action) {
    const el = document.createElement('button');
    el.textContent = label;
    el.onclick = () => window.aicSend(action);
    panel.appendChild(el);
}
window.aicRender = state => {
    panel.textContent = state.text || state.title || '';
    for (const a of state.actions || []) button(a.label, 'action:' + a.name);
    state.choices.forEach((label, i) => button(label, 'choice:' + i));
    if (state.step && !state.choices.length) button(state.ended ? '重新开始' : '继续', 'next');
};
</script></body></html>
~~~

`window.aicRender(state)` 接收完整状态。可选的 `window.aicLight(light)` 接收增量灯光。内置页面将勋章和高光作为静态 SVG 存入图集。高光位置跟随光源与视线的半角向量，光源辐射颜色和环境光影响釉面颜色。切换 PBR 时会显示或隐藏勋章。

- 后台线程创建 JS 与 Wasm，使用首次剧情和灯光快照计算布局、准备文字与 SVG。GLFW 线程接管页面，在绘制前同步最新状态并丢弃过期动作。GL 调用始终在窗口线程执行。
- 页面初始化、事件处理或绘制失败时，Stage 记录诊断并切回原生菜单与对话。按 R 重试当前文档，编辑后按 F5 重新读取。调试状态 `view` 的取值为 `loading`、`flywheel`、`native` 或 `headless`，`ui` 记录 `builtin` 或实际文件路径。
- UI 采用 960 × 540 逻辑像素，物理画布在 960 × 540 与 3840 × 2160 之间保持 16∶9。拖动窗口后等待 125 毫秒再调整画布。场景分辨率单独限制。`windowStatus.uiWidth` 和 `uiHeight` 反映物理画布尺寸。
- 黑边不接收点击或滚轮。滚轮按每格三行投递，保留小数增量。页面优先处理 Tab、Shift+Tab、Ctrl+A、编辑键和按钮确认，未消费的按键继续交给剧情。失焦和画布变更会取消按压与捕获。GLFW 提供已提交的 Unicode 文本，包含输入法最终提交的文字。预编辑事件在 JS 探针中单独验证。
- F6 重载着色器，F7 切换 [UI 滤镜](../SHADERS.md)，F8 切换光照，F9 切换 PBR，F11 切换全屏。用 `sampleUi()` 按左上角为原点采样相邻像素，合成保留预乘透明度。原生加载和回退画面不经过 UI 滤镜。
- `WebPage.tick()` 推进计时器、动画和请求帧。静止时复用 RGBA8 纹理，场景及最终合成仍按窗口节奏绘制。退出先释放页面，再由 `WebPage.shutdown()` 退役共享引擎。

## 验收命令

以下命令沿用前文变量。要验证实际 ZIP，请先将 `$stage` 设为新解压目录下包含 `bin` 和 `lib` 的 `stage` 目录。

~~~powershell
$env:STAGE_HOME = $stage
$smoke = (Resolve-Path 'standalone/stage/src/smoke').Path
$out = Join-Path (Get-Location) ("standalone/stage/build/check-" + [guid]::NewGuid().ToString('N'))
$classes = Join-Path $out 'classes'
$lib = "$stage/lib/*"
$null = New-Item -ItemType Directory -Path $out
node "$smoke/test-stage.mjs" "$sample" --hidden
& "$env:JAVA_HOME/bin/javac.exe" -encoding UTF-8 -cp $lib -d $classes "$smoke/WindowCheck.java" "$smoke/LightSync.java"
foreach ($check in 'WindowCheck','LightSync') {
    & "$env:JAVA_HOME/bin/java.exe" --enable-native-access=ALL-UNNAMED "-Daic.saves=$out/$check" -cp "$classes;$lib" "dev.engine_room.flywheel.stage.$check" "$sample"
}
& "$smoke/test-motion.ps1" -Project $sample -StageHome $stage -Output "$out/motion"
~~~

- [剧情联调](src/smoke/test-stage.mjs) 在私有副本中放入会抛出异常的旧页，验证它始终被忽略。另有意写入错误的自定义页及着色器，验证原生恢复、保留上一次有效程序和热重载。随后检查分支、语言切换、窗口与显示设置、保存以及跨进程读档。省略 `--hidden` 运行纯控制台路径。
- [窗口检查](src/smoke/WindowCheck.java) 通过真实 GLFW 坐标和回调验证菜单、分支、黑边、失焦、F11、滚轮、Unicode 编辑、指针捕获、计时器、原生剧情点击和恢复。`WINDOW_FIRST_PAINT_MS` 只计首次绘制时 GLFW 线程的那次调用。
- [光照检查](src/smoke/LightSync.java) 在内置页面上改变方向、色温和 PBR 状态，逐像素验证变化区域，恢复原始光线后比对整帧。重复同一灯光时要求不重绘。
- [MotionLab](src/smoke/test-motion.ps1) 将[真实组件](../webui/src/desktop/MotionLab.html) 写入 V9 副本的 `flywheel.html`，只添加测试消息映射。导出 `studio.png` 后，连续操作 Floating UI 浮层和 Headless UI 开关，播放 400 毫秒动画，检查结束后 120 毫秒内没有新绘制或消息。

## 性能复测

~~~powershell
& "$smoke/bench-ui.ps1" -Project $sample -StageHome $stage -Output "$out/swatch"
& "$smoke/bench-ui.ps1" -Project $sample -StageHome $stage -Output "$out/story" -Bundled
~~~

[基准脚本](src/smoke/bench-ui.ps1) 使用固定 V9 分支、相同灯光与着色器。默认页面只改变一个 56 × 56 的色块，`-Bundled` 测量内置 Vue 页面。脚本先在独立进程截图，在色块页检查 6 个非文字像素，每通道容差为 4。`-SkipCapture` 跳过截图。正式计时使用独立 JVM 和关闭垂直同步的隐藏窗口，不回读像素。默认预热 512 帧，测量 8192 帧。静止时要求无更新、无重绘、无 UI 绘制调用、无上传。30 Hz 表示目标灯光频率，实际重绘数必须至少 120。每次启动的原始日志和 `results.jsonl` 保留在指定目录。

| 指标 | 含义 |
| --- | --- |
| `cpuFrameMs` | 相邻交换完成的墙钟间隔，含输入、界面与场景 |
| `cpuUiPaintMs`、`gpuUiPaintMs` | UI 更新区间，含命中缓存的帧 |
| `cpuUiRepaintMs`、`gpuUiRepaintMs` | 仅重绘帧，零重绘时省略 |
| `gpuFrameMs`、`gpuActorsMs`、`gpuUiMs` | 场景及最终合成的 GPU 区间、角色区间和 UI 最终合成区间 |
| `gpuSamples`、`gpuRingWaits` | GPU 样本数和复用 64 帧查询环时仍未就绪的次数 |
| `lightUpdates`、`uiRepaints` | 发送灯光更新次数和实际生成新纹理内容的次数 |
| `flywheelDrawCalls`、`flywheelBytes` | Flywheel UI 绘制调用和实例与图集上传字节，最终合成独立统计 |

时间单位为毫秒。偶数样本的 p50 取中间两项平均值。p95 与 p99 使用最近秩，分别在至少 20、100 个样本时给出。少于 100 个样本时另报最大值。GPU 时间戳之间会包含等待，尾部查询结果在停止墙钟计时之后回收。

## 本机验收

Windows、GraalVM JDK 25、OpenGL 4.3，开启 Colorwheel。安装目录和解压目录的 42 个文件按 SHA-256 逐一核对。两条 Windows 入口都能从含空格的解压路径启动。开启 GL 的 83 项测试通过 82 项，当前 Windows 账户无法创建符号链接，跳过 `StageStorageTest.refusesRedirectedSaveDirectoryAndSlot` 一项。

- V9 剧情演示通过启动、选择、窗口、滤镜、光照、着色器热重载、原生回退、恢复、保存与再次启动后的读档。固定 960 × 540 画面与加入勋章受光效果前逐像素比较，勋章所在的 72 × 72 区域内改变了 3343 个像素，区域外完全一致。
- 单独镜像灯光、换成黄昏光、关闭 PBR 时，勋章分别改变 1055、3292、3520 个像素。切回初始光照后整帧一致，重复投递相同光照没有触发重绘。
- MotionLab 的浮层、开关、播放和休眠检查通过。播放帧数随主机负载变化，测试要求播放过程中确有绘制，结束后恢复空闲。

以上窗口及剧情记录来自实包联调。随后修复 CSS 背景重置时的命中检查，重新运行 Stage 测试和发布包检查。对两个 ZIP 逐项比较，只有 `stage.jar` 内的 `css-rules.js` 发生变化。窗口联调沿用修复前的记录，本轮未采集正式性能数据。
