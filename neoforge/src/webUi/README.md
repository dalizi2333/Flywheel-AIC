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

仅打开自己信任的自包含页面。脚本在游戏进程的渲染线程执行，耗时脚本会阻塞客户端。请把 CSS 和脚本直接写入 HTML，Vue 由运行时提供。页面可以通过 `window.aicSend("action")` 向交互客户端发送日志动作。自动验收始终使用内置示例，忽略此路径参数。

## 自动验收

```powershell
.\gradlew.bat -PflywheelWebUi :neoforge:runWebUiTest :neoforge:runWebUiTestCompat
.\gradlew.bat :neoforge:runTest :neoforge:runTestCompat
```

第一条命令依次启动两个独立客户端，第二个加载 Sodium 与 Iris。每次都检查模组加载、渲染线程、宿主 GL 状态、透明页边、主画面合成和静止帧复用。测试给 `Screen` 发送两组鼠标按下与松开事件，再按一次 Enter，预期返回 `count:1`、`count:2`、`count:3`。随后按 Esc 关闭界面，沿 F8 使用的入口重新创建页面，把测试窗口改为奇数尺寸，检查新页面第一次点击的动作 `count:1` 和按钮像素，确认两次退出均释放纹理。第二条命令运行原有的两组 mixin 审计。

| 运行任务 | 游戏目录 | 验证输出 |
| --- | --- | --- |
| `runWebUi` | `neoforge/run/webUi` | 交互客户端，Esc 返回原界面 |
| `runWebUiTest` | `neoforge/run/webUiTest` | `neoforge/build/reports/webui/webUiTest.txt` 和两张同名前缀的 PNG |
| `runWebUiTestCompat` | `neoforge/run/webUiTestCompat` | `neoforge/build/reports/webui/webUiTestCompat.txt` 和两张同名前缀的 PNG |

PNG 取自主画面合成后的颜色缓冲。`-resized.png` 对应重开并调整窗口大小后的画面。报告中的 draw 和上传字节数仅统计页面实际重绘时的实例及文本等资源，不含 Minecraft 自身的 GUI 合成。

## 接入边界

- 只有传入 `-PflywheelWebUi` 才注册此测试源集和三个运行任务。Flywheel 正式包与原有运行配置均不加载此客户端。
- 页面运行时与 GraalJS、GraalWasm 放在单独的类加载器中。每次打开界面都创建新页面，关闭界面时释放页面、纹理和渲染资源。类加载器保留到客户端停止，避免第二次打开时重复加载 Truffle 原生库。LWJGL 和 OpenGL 上下文由 Minecraft 提供。
- `WebUiScreen` 在 `RenderFrameEvent.Pre` 中用 Minecraft 的颜色渲染通道更新透明 `TextureTarget`，再由原生 `GUI_TEXTURED_PREMULTIPLIED_ALPHA` 管线合成。交互运行不执行像素读回。
- 本测试覆盖独立界面和鼠标输入。它不打开存档，不测试世界内 HUD、光影包、键盘输入法或其他图形后端。
