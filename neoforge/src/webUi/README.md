# Flywheel Web UI · NeoForge 验证客户端

在仓库根目录使用 JDK 25 和具有 OpenGL 3.3 核心上下文的桌面会话。每次运行会先构建 `standalone/webui` 的 `runtimeBundle`。首次运行还需要 NeoForge 和 Minecraft 的客户端资源。

```powershell
.\gradlew.bat -PflywheelWebUi :neoforge:runWebUi
```

启动后自动打开 Shape Studio。用鼠标切换圆角形状和颜色，点击 Next color 会改变色板并记录 `count:N`。按 Tab 移动焦点，Enter 或空格激活按钮，Esc 返回原界面，F8 重新打开。页面使用 960 × 540 逻辑像素。渲染目标按窗口物理像素等比缩放并居中，文字按目标分辨率栅格化。鼠标坐标从 Minecraft 向上取整的 GUI 尺寸换算回页面坐标。

## 调试本地 HTML

给交互任务传入 `-PflywheelWebUiPage=<绝对路径>`。下面以仓库中的示例文件演示，换成自己的 UTF-8 HTML 即可。每次通过 F8 打开时都重新读取文件，所以编辑后可以按 Esc、F8 刷新。

```powershell
$page = (Resolve-Path -LiteralPath '.\standalone\webui\src\web\resources\dev\flywheelui\web\demo.html').Path
.\gradlew.bat -PflywheelWebUi "-PflywheelWebUiPage=$page" :neoforge:runWebUi
```

仅打开自己信任的自包含页面。请把 CSS 和脚本直接写入 HTML，Vue 由运行时提供。页面可以通过 `window.aicSend("action")` 向交互客户端发送日志动作。自动验收始终使用内置示例，忽略此路径参数。

加载文件、创建页面、执行脚本、布局与准备文字图块由同一个后台线程串行完成。加载中按 Esc 可立即返回，仍在执行的初始化代码会在完成后释放页面，后续打开的页面排队等待。自定义页面出错时会显示原因，修正文件后按 Enter 可重试，Esc 可退出。

首次布局完成后，渲染线程才创建页面纹理。鼠标和键盘事件分批发往后台。渲染线程逐帧检查是否有可用的绘制指令，等待期间继续显示上一帧。调整窗口大小时，先用现有指令适配新的像素密度，再接收后台更新的布局。耗时脚本仍会推迟页面响应。

## 自动验收

```powershell
.\gradlew.bat -PflywheelWebUi :neoforge:runWebUiTest :neoforge:runWebUiTestCompat
.\gradlew.bat :neoforge:runTest :neoforge:runTestCompat
```

第一条命令依次启动两个独立客户端，第二个加载 Sodium 与 Iris。每次都检查模组加载、渲染线程、宿主 GL 状态、透明页边、主画面合成和静止帧复用。首次加载时测试按 Esc 取消，检查该界面没有申请页面纹理，再重新打开。加载完成后，测试给 `Screen` 发送两组鼠标按下与松开事件，再按一次 Enter，预期返回 `count:1`、`count:2`、`count:3`。随后按 Esc 关闭界面，沿 F8 使用的入口重新创建页面，把测试窗口改为奇数尺寸，检查新页面第一次点击的动作 `count:1` 和按钮像素，确认两次绘制后的退出均释放纹理。第二条命令运行原有的两组 mixin 审计。

| 运行任务 | 游戏目录 | 验证输出 |
| --- | --- | --- |
| `runWebUi` | `neoforge/run/webUi` | 交互客户端，Esc 返回原界面 |
| `runWebUiTest` | `neoforge/run/webUiTest` | `neoforge/build/reports/webui/webUiTest.txt` 和两张同名前缀的 PNG |
| `runWebUiTestCompat` | `neoforge/run/webUiTestCompat` | `neoforge/build/reports/webui/webUiTestCompat.txt` 和两张同名前缀的 PNG |

PNG 取自主画面合成后的颜色缓冲。`-resized.png` 对应重开并调整窗口大小后的画面。验收会等待输入处理和布局更新全部完成，再核对动作和合成像素。下列计时来自功能测试，包含驱动和宿主调度影响，不测 GPU 完成时间。

| 报告字段 | 含义 |
| --- | --- |
| `loading frames`、`pending frames` | 游戏在页面加载、等待异步更新时分别呈现的帧数 |
| `draws`、`uploaded bytes` | 每次页面重绘的 draw 调用次数，以及实例和文本等资源的上传字节数，不含 Minecraft 自身的 GUI 合成 |
| `CPU draw us` | 渲染线程执行每次页面 draw 的微秒数，含 GL 提交，排除后台脚本、布局、验证读回和宿主合成 |
| `Esc us` | 从发送 Esc 到返回上一界面的微秒数，依次对应首次取消、第一次退出、第二次退出 |
| `input to settled frame ms` | 从模拟输入到稳定画面的毫秒数，含后台处理、帧调度和验证开销 |

## 本机复测

Windows x64、GeForce RTX 3060 Laptop、驱动 621.47、OpenGL 3.3，Minecraft 26.1.2 与 NeoForge 26.1.2.53-beta。下表记录各跑一次完整验收的时间，单位为毫秒。每轮采样四次输入，含首次点按、再次点按、回车和重开后的点按。

| 路径 | 首次绘制 | 输入后绘制 | 输入到稳定帧 | Esc 返回 |
| --- | ---: | ---: | ---: | ---: |
| 原生 | 31.094 | 0.629–1.262 | 191–345 | 1.684–4.808 |
| Sodium + Iris | 18.224 | 0.459–0.653 | 174–301 | 1.286–2.308 |

等待输入结果期间，两个客户端累计分别呈现了 52 和 55 帧。窗口尺寸从 1120 × 700 变到 997 × 673，页面纹理从 1120 × 630 变到 997 × 561。比较两个客户端截图中面板的不透明内部区域，两种尺寸下分别有 489,922 和 387,549 个像素一致，差异数均为零。改为后台栅格化前后的同一客户端也通过了这两组比对。背景全景图在动画中，未纳入相等断言。Iris 没有开启光影包。

## 接入边界

- 只有传入 `-PflywheelWebUi` 才注册此测试源集和三个运行任务。Flywheel 正式包与原有运行配置均不加载此客户端。
- 页面运行时与 GraalJS、GraalWasm 放在单独的类加载器中。每次打开界面都创建新页面，关闭界面时同步释放纹理和 GL 资源，后台任务结束后再释放脚本上下文。类加载器保留到客户端停止，避免第二次打开时重复加载 Truffle 原生库。LWJGL 和 OpenGL 上下文由 Minecraft 提供。
- `WebUiScreen` 在 `RenderFrameEvent.Pre` 中用 Minecraft 的颜色渲染通道更新透明 `TextureTarget`，再由原生 `GUI_TEXTURED_PREMULTIPLIED_ALPHA` 管线合成。交互运行不执行像素读回。
- 本测试覆盖独立界面、鼠标输入和 Enter 键。它不打开存档，不测试世界内 HUD、光影包、键盘输入法或其他图形后端。
