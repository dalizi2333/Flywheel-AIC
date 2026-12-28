# 浏览器运行时与原生对话回退

[独立构建](README.md)新增两个可选模块。原来的 preview 不依赖浏览器，也不需要下载 CEF。

- [cef](cef/src/main/java/dev/engine_room/flywheel/cef/CefRuntime.java) 负责解析平台、获取并核验运行时。[WebLayer](cef/src/main/java/dev/engine_room/flywheel/cef/WebLayer.java) 封装单个 JCEF 生命周期、消息泵和离屏画面。一个进程只创建一个 WebLayer，调用方每帧 tick，结束时 close。
- [stage](stage/src/main/java/dev/engine_room/flywheel/stage/Stage.java) 通过[剧情宿主](STORY.md)同步对话、选项、鼠标事件和页面重载。第一帧就显示原生文字，收到有效网页像素才替换。网页绘制回调只复制 BGRA 数据，GL 线程取最新帧，以预乘透明度混合。静止页面没有新回调时不传纹理。V9 支持按视口大小调整离屏浏览器。V7 起首幅有效页面完整上传，其后按 CEF 报告的脏矩形取外接矩形，跨回调合并未消费的修改，从最新完整画面复制紧密排列的 BGRA 行。交换槽最多保留两个直接缓冲区。无效范围或 `-Daic.fullUiUpload=true` 回退到整帧。GL 线程在下次取帧前完成该区域的上传。切页会重置首帧，后续全透明更新可正常擦除内容。
- `WebLayer.lighting(json)` 只传递光照参数。灯光变动不会推进剧情或重建菜单。新页面加载后会依次重放最近的页面与灯光。样例仅在正文且光源改变时重画徽章，WebGL 2 不可用时显示静态图形。浏览器异步返回像素，不能保证光照变化在两边严格同帧可见。

## 画布与指针坐标

给 `ui.html` 加入下面这一行即可启用自适应离屏画布。宿主按原文匹配标签，请保留双引号、属性顺序和空格。旧项目继续使用 960 × 540 画布，合成时等比缩放。

```html
<meta name="aic-viewport" content="responsive">
```

[示例网页](examples/ui.html) 以 960 × 540 为设计尺寸，在 `resize` 时把页面的 CSS `zoom` 设为 `innerWidth / 960`，以左上角为变换原点。画布宽高选最接近可见区域的 16∶9 整数倍，最低 960 × 540，最高 3840 × 2160。拖动窗口时沿用最近的纹理，停止约 125 毫秒后向 CEF 请求新尺寸。收到新尺寸的完整帧后再更新 GL 纹理，丢弃旧尺寸回调。

[窗口指针坐标](https://www.glfw.org/docs/latest/input_guide.html#cursor_pos) 和 [GL 帧缓冲像素](https://www.glfw.org/docs/latest/window_guide.html#window_fbsize) 可能使用不同单位。[StageViewport](stage/src/main/java/dev/engine_room/flywheel/stage/StageViewport.java) 以左上角为原点，对两轴分别计算。以 X 轴为例，先求 `px = cursorX * framebufferWidth / windowWidth - viewportX`。若两轴都在画面内，传给 CEF 的 X 坐标为 `floor(px * cefWidth / viewportWidth)`。网页直接使用 DOM 命中检测，无需再乘系统缩放率。原生回退界面将目标尺寸改为 960 × 540。黑边不触发按下，画面外松开、画布重建或窗口失焦会取消已有按压。

[窗口设置与复测](DISPLAY.md) 包含分辨率档位、状态字段和 CEF 点击测试命令。

## 版本与来源

使用 [jcef-rinku 的固定发布](https://github.com/Keksuccino/jcef-rinku/releases/tag/java-cef-8ea7ae14ab176a7064134f9e0cc3e0d20e60619e)。没有复制 Rinku 模组源码。构建时下载并校验 Java 绑定，随应用发布。原生包由运行时按平台取得。更新时要同时更新 cef.gradle 和 CefRuntime 中的版本及所有摘要，并重新验收。摘要用于核对预先锁定的字节，不是独立发布签名。构建只读可信配置，运行缓存应为当前用户私有。

1. 检查平台与版本对应的缓存。相同请求合并，多个安装者通过文件锁排队。
2. 逐个核对发布清单内运行时文件的实际大小和 SHA-256。缺失、错版或损坏时检查随包归档，再按顺序尝试 HTTPS 镜像和 GitHub。下载最多两轮，带连接和读取超时。离线模式禁止安装器联网，不控制网页本身的联网行为。
3. 在同一文件系统内暂存，通过固定摘要后才用系统 tar 解压。复核清单并原子移动安装目录。损坏的旧目录隔离保留，其他版本互不覆盖。需要系统 tar、可写目录和支持原子移动的文件系统。
4. 安装失败继续使用原生 UI。按 R 可再次安装。Windows 在独立启动线程加载 DLL。原生初始化已尝试后不重复启动单例，失败须重启。原生进程崩溃、系统级卡死不在 Java 异常恢复范围内。

## 复测

在仓库根目录使用 Java 21+ 和 Gradle wrapper。首次构建需要 Java 绑定，可用 `-PjcefJar=<绝对路径>` 指定已下载的匹配文件。

```powershell
.\gradlew.bat -p standalone :cef:check :stage:installDist
.\gradlew.bat -p standalone :cef:browserSmoke
.\gradlew.bat -p standalone :cef:browserSmoke "-PcefOffline=true"
.\standalone\stage\build\install\stage\bin\stage.bat ..\..\YSMSkins\marigold
```

冒烟测试可选 `-PcefArchive=<绝对路径>` 和 `-PcefCache=<绝对路径>`。Gradle 的 --offline 仅限制构建依赖，运行时须另设 -PcefOffline。stage 可在 STAGE_OPTS 设置 -Daic.offline=true、-Daic.archive=文件路径、-Daic.cache=目录。测试配置下附加第二个参数作为截图输出路径，期望回退时加 -Daic.expectFallback=true。

Windows x64 已验证真实下载、随包解压、热缓存离线、透明页面像素、中文对话、点击选择、页面替换和退出，及断网空缓存下的原生对话绘制。回环服务器测试覆盖镜像损坏、HTTP 503、重试、并发安装、文件缺失、同尺寸损坏修复和缓存版本校验。Linux 和 macOS 的 x64、ARM64 有归档映射，未实机验证。当前角色渲染要求 OpenGL 4.3，macOS 还需另选渲染后端，不能据此声称整个引擎已跨平台。
