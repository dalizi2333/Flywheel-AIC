# Stage V9 · 窗口、分辨率与帧率

## 窗口与画质

打开「设置 → 显示设置 → 视频设置」切换窗口模式和分辨率。也可在菜单或剧情中按 **F11**。更改立即生效，写入本游戏的 SQLite 表 `player_window`，和进度槽分开存储。启动时先显示加载窗口，读完项目后恢复偏好。

| 选项 | 行为 |
|---|---|
| 窗口模式 | 默认自动，从 960 × 540 起步，允许拖动边框和最大化。选择具体档位时按目标尺寸调整窗口，超出桌面工作区就等比缩小 |
| 无边框全屏 | 覆盖与窗口重叠面积最大的屏幕，沿用桌面显示模式和刷新率。分辨率档位不变时，退出全屏恢复原窗口和最大化状态 |
| 自动 | 3D 场景跟随实际可见区域的帧缓冲像素数。手动拖出的尺寸和位置只在本次运行有效 |
| 固定档位 | 提供 960 × 540、1280 × 720、1600 × 900、1920 × 1080、2560 × 1440 和 3840 × 2160。档位限定 3D 场景的最大像素尺寸，窗口较小时按实际可见面积绘制 |

剧情和 UI 沿用 16∶9 构图，留黑区域不响应鼠标。示例网页按可见区域单独选择绘图尺寸，范围为 960 × 540 至 3840 × 2160。比如在 2560 × 1600 屏幕上全屏，画面是 2560 × 1440，上下各留 80 像素。选 960 × 540 后，3D 场景以该尺寸渲染，字幕和按钮仍以 2560 × 1440 绘制。字号仍由「设置」页的文字大小独立控制。

## 同步与帧率

标题页或剧情内打开「设置 → 显示设置」。点击选项循环切换，Esc 返回上级设置。变更即时生效，自动写入本游戏的 SQLite 表 `player_display`，独立于存档。旧数据库自动添加该表。首次游玩使用垂直同步、前台 60 FPS、后台 15 FPS。基准模式 `-Daic.bench` 单独运行，不读显示偏好来限帧，也不改写它。

| 同步选项 | 交换间隔请求 | 帧率控制 |
|---|---:|---|
| 垂直同步 | 1 | 可选额外上限。选「不额外限制」时只请求同步 |
| 配合 VRR | 1 | 软件上限取当前屏幕标称 Hz 减 3 和用户上限中较低者。取消额外上限仍保留 3 FPS 余量。检测不到有效刷新率时使用 60 FPS 作为保守上限 |
| 关闭 | 0 | 仅采用用户帧率上限。选「不额外限制」可取消软件限帧 |

上限是目标值，驱动或桌面合成器可能覆盖[交换间隔请求](https://www.glfw.org/docs/latest/group__context.html)。VRR 的 3 FPS 余量是本项目选择的策略。程序不修改系统或显卡设置，也无法从 GLFW 的[当前显示模式](https://www.glfw.org/docs/latest/monitor_guide.html)推断面板是否正在进行可变刷新。使用 NVIDIA 时可参考[官方 G-SYNC 窗口模式设置](https://www.nvidia.com/content/Control-Panel-Help/vLatest/en-us/mergedProjects/nvdsp/To_use_variable_refresh_rates.htm)。

- 前台可选 30、60、90、120、144、165、240 FPS 或取消额外上限。后台可选 15、30、60 FPS，后台只会进一步降低帧率上限。
- 按窗口与各显示器的重叠面积选择屏幕，每半秒复查一次。窗口最小化后，宿主停止场景绘制和交换，仍处理GUI、事件和控制台消息。配音状态不随最小化自动切换。
- 等待时间按单调时钟计算，计入本帧绘制和交换已经花费的时间。等待期间仍处理 GLFW 事件。长时间停顿后重设目标时间，不积累补帧任务。

## 作者与调试接口

`pages.js` 读取 `state.display`。向宿主提交完整命令，例如 `{display:{sync:"vrr",fps:120,backgroundFps:15}}`。程序在页面布局校验成功后保存设置。无需修改进度或重启。

使用 Debug.bat，在显示子页可调用 MCP 工具 `set_display`。页面工具的参数为枚举字符串，控制台输入示例为

```text
settings
display
set_display {"sync":"vrr","fps":"0","background_fps":"15"}
state
```

在视频设置页，页面脚本可提交 `{window:{fullscreen:true,resolution:"1280x720"}}`。控制台与 MCP 工具 `set_window` 接受两个枚举字符串。以下命令从标题页开始。

```text
settings
display
video
set_window {"fullscreen":"true","resolution":"1280x720"}
state
```

`state.window` 保存全屏布尔值和分辨率档位（自动为 `auto`）。图形模式下，主循环应用后可查询 `state.windowStatus`。其中 `windowWidth/Height` 是窗口内容区尺寸，`framebufferWidth/Height` 是实际像素数，`viewportX/Y` 是画面左上角的像素偏移，`viewportWidth/Height` 是可见尺寸，`sceneWidth/Height` 和 `uiWidth/Height` 分别是场景和网页的绘制尺寸。拖动窗口时GUI画布在尺寸稳定约 125 毫秒后更新。

`state.display` 是偏好值。窗口主循环应用后，`state.displayStatus` 含标称刷新率 `refreshHz`、请求的交换间隔 `requestedSwapInterval`、实际软件上限 `softwareLimit`、焦点和最小化状态，以及约每秒更新的宿主帧率 `measuredFps`。0 表示没有软件上限，或刚开始测量时还没有帧率样本。无窗口模式仅提供偏好值。

## V9 窗口复测

在同一 GUI 实例中依次测试 1200 × 900 和 1500 × 675，验证上下、左右黑边不会触发动作。通过菜单切换全屏，再恢复窗口，点击开始游戏并推进对白。另用单元测试覆盖窗口与帧缓冲尺寸不一致的映射。实机使用单屏，未测试在不同 DPI 的实体屏幕间拖动。

运行包目录下用 JDK 25 和 PowerShell 7 可复测。测试使用临时存档和内置页面，注入窗口坐标及回调，不占用系统鼠标。

```powershell
$classes = Join-Path $env:TEMP ('aic-window-' + [guid]::NewGuid().ToString('N'))
New-Item -ItemType Directory -Path $classes
javac -encoding UTF-8 -cp 'lib/*' -d $classes WindowCheck.java
java --enable-native-access=ALL-UNNAMED -cp "$classes;lib/*" dev.engine_room.flywheel.stage.WindowCheck .
```

## V8 帧率实测（旧版 CEF 历史数据）

Windows x64，RTX 3060 Laptop，单屏 2560 × 1600 @ 165 Hz，960 × 540 游戏窗口。用实际 CEF 设置页的 MCP 工具切换，等待 2.3 秒再取一次宿主帧率样本。窗口内显示设置页打开时剧情场景暂停绘制。没有测量面板实际扫描时序。

| 模式 | 用户上限 | 软件上限 | 宿主 FPS |
|---|---:|---:|---:|
| 垂直同步 | 60 | 60 | 60 |
| 关闭 | 30 | 30 | 30 |
| 关闭 | 90 | 90 | 90 |
| 配合 VRR | 无 | 162 | 162 |
| 垂直同步 | 无 | 无 | 165 |
| 配合 VRR | 120 | 120 | 120 |

独立 GLFW 前后台切换测试在同一个调度器上测得后台 15、前台 60、最小化 0、恢复后 59.9 FPS。跨显示器面积选择和不同刷新率的限帧策略已单元测试，未做真实多屏切换。重启后显示设置、语音、语言和存档均可恢复。

在运行包目录使用 JDK 25 和 PowerShell 7 可复测焦点变化。测试会创建并最小化自己的窗口，需要交互桌面和至少 60 Hz 的屏幕。

```powershell
$classes = Join-Path $env:TEMP ('aic-display-' + [guid]::NewGuid().ToString('N'))
New-Item -ItemType Directory -Path $classes
javac -encoding UTF-8 -cp 'lib/*' -d $classes DisplayCheck.java
java --enable-native-access=ALL-UNNAMED -cp "$classes;lib/*" dev.engine_room.flywheel.stage.DisplayCheck
```

从源码复测当前 GUI 设置页可运行 `node standalone/stage/src/smoke/test-stage.mjs <运行包目录> --window --timing`。源码包中 DisplayCheck.java 也在该 smoke 目录下。
