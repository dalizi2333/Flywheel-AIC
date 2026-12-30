# Flywheel UI 交接 · 路线 D

> 给接手 Agent 的第一条任务
> 请在当前 worktree 的 standalone/webui 中完成 M1。用已有 UiFrame 和 UiRenderer 做一条 OpenGL 4.3 实例化矩形管线，验证普通圆角、超椭圆、透明叠放及宿主 GL 状态恢复。运行下方基线和新增像素测试，报告命令、结果及剩余限制。先保留 Stage 现有 CEF 路径。

## 1. 从这里开始

这是 Flywheel-AIC 的独立 Git worktree。用整个 Flywheel-UI 目录打开新会话。当前分支为 **26.1.2/flywheel-ui**，起点为 26.1.2/dev-aic 的 227117952fc723b21a5aa2a68ed0c5d90498d729。Git 对象与原仓库共享，保留原仓库的 .git 目录。工作树有自己的 HEAD 和工作文件。不要把这个目录直接移动到别处，迁移时用 git worktree move。

只构建 [standalone/webui](standalone/webui/README.md) 即可开始。该目录有独立 settings.gradle 和 Wrapper，不会执行上层的 NeoForge、CEF 或 Stage 构建。Windows x64，JDK 25，本机已验证 GraalVM Community。下列命令从本 worktree 根目录执行。

~~~powershell
git status -sb
$env:JAVA_HOME = "$HOME\.jdks\graalvm-community-25.3.4.1+1.1"
Set-Location standalone/webui
.\gradlew.bat clean build glProbe
~~~

首次构建需要 Gradle 分发包、Maven Central 和 npm registry。vueProbe 下载两个固定版本的压缩包，校验 SHA-256 后解出指定脚本，无需 Node。若下载中断，只清理模块自己的 build 目录后重试。机器没有上述 JDK 路径时用本机 JDK 25。图形探针需要有效的桌面会话与 OpenGL 4.3 驱动。

## 2. 目标与当前证据

用户希望 AI 按常规 HTML、CSS、JS 和 Vue 方式写 GUI，可用于桌面应用、已有窗口的视觉小说 Stage、Minecraft 26.1.2 NeoForge。重点是超椭圆、原生 GPU 合成、成熟前端工具链、尽量复用已有组件并减少新增平台库。通用浏览器功能优先级低。

路线 D 探索 Flywheel-AIC 独立 2D 管线。现有 ActorMesh 负责骨骼模型，不能直接承担 CSS 绘制。先通过小型绘制协议解耦，保留以后接入其他后端的选择。

| 已运行 | 本机结果 | 证据边界 |
|---|---|---|
| polyglotProbe | Java 创建同一个 JS + Wasm Context，JS 调用 Wasm add(19,23)，Java 收到 42 | 未验证 Wasm 回调、线性内存批传或 Rust 大型库 |
| vueProbe | 原版 Vue runtime 3.5.48 + LinkeDOM 0.18.15 在 GraalJS 中挂载、点击、重排 123 → 314、复用节点、卸载 | 内存 DOM，未接样式、布局和 GPU |
| glProbe | RTX 3060 Laptop，OpenGL 4.3 core，隐藏窗口清屏读回 RGB 64/128/255，半径钳制通过 | 未绘制 UI，也未加载 Stage |
| clean build | 生成 Java API JAR，check 包含前两个探针 | glProbe 需单独指定。Java 25 的 Unsafe/native access 警告可见 |

三条验证彼此独立。当前没有端到端 Web 页面。Blitz、Taffy、AnyRender、GraalWasm 上的 Rust 构建和性能均未验证。原版 Stage 和 Minecraft 未在此 worktree 启动。现有依赖只用于 probe，API 不依赖 LWJGL、Arc3D 或 Graal。

## 3. M1 验收

1. 实现 [UiRenderer](standalone/webui/src/main/java/dev/flywheelui/api/UiRenderer.java)。宿主在渲染线程提供当前上下文、目标 framebuffer 和 viewport。后端不自行初始化 GLFW、交换缓冲或清空宿主背景。资源在当前上下文中释放。
2. [UiFrame](standalone/webui/src/main/java/dev/flywheelui/api/UiFrame.java) 使用左上角逻辑像素、正向 Y 向下。物理尺寸按 scale 换算。Box 输入为直通道 0xAARRGGBB，输出一次预乘，混合使用 ONE / ONE_MINUS_SRC_ALPHA。保持列表顺序，只合并顺序相容的绘制。
3. 以单位四边形、实例缓冲和一组 shader 起步。radius 只影响角区，直边保持直线。普通圆角指数 n=2，squircle 为 n=4，CSS superellipse(k) 对应 n=2^k。半径为零与零尺寸需单独处理。边缘用导数抗锯齿。隐式曲线值并非精确距离。
4. 新增独立的 renderProbe，在离屏 RGBA8 目标上检验内外像素、两种角形之间的差异点、半透明红蓝前后叠放、空帧、缩放和 resize。读回采用左下角坐标，比较时转换 Y。边沿留容差。验证绘制前后所有改动过的 GL 状态，包括 program、VAO、buffer 绑定、混合方程、深度、裁剪、viewport 和 FBO。保留 glProbe 作为设备基线。
5. 验收命令为 .\gradlew.bat clean build glProbe renderProbe。记录 GPU、驱动、实际 draw call 和上传字节数。renderProbe 是待新增任务。

## 4. 后续决策点

- M2 先用手写页面树或 Vue DOM 更新驱动 UiFrame，加入点击命中与逻辑尺寸换算。优先用同一页面验证桌面窗口和外部 framebuffer。
- M3 单独评估 [Blitz](https://github.com/DioxusLabs/blitz) 的 DOM、样式、布局、绘制指令。列出 Wasm imports，实测字体测量回调、内存所有权和批传开销。浏览器 WASM 示例依赖 Web API，不能据此认定能在 GraalWasm 运行。若阻塞，退到小型 Taffy 探针。LinkeDOM 与 Blitz DOM 最终选定一个权威来源，先测后定。
- M4 给 Stage 增加可选择的 UI 后端，保留 CEF 与原生文字回退。维持剧情和存档协议。使用同一剧情帧对照输入、透明边缘、滤镜、帧时间与上传量。文字塑形、字体回退、裁剪、SVG、IME 和滤镜仍需专门设计。
- M5 再接 NeoForge，针对游戏渲染线程与 GL 状态缓存单独验证。避免把 Minecraft 依赖带入通用 API。

## 5. Stage 入口与版本差异

本机参考快照位于 %USERPROFILE%\Documents\Flywheel-AIC-Stage。根 README 说明 V9 源码与 V10 运行包有区别。它没有 Git 历史，本次未修改。选取的 9 个文件中，Stage、StageWindow、Screen、UiFrames、UiShader、WebLayer、Renderer、GpuPose 与快照匹配。快照 ActorMesh 的顶点着色器多出 restPoint、restNormal 两项输出及赋值，共 4 行。没有移植这些差异。不要假定其他资产、分支或发行包完全相同。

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

后续接入可把 UI 渲染到透明 FBO，再复用现有滤镜合成。直接绘制到最终目标时要说明滤镜如何保留。避免 UI 线程持有 GL 对象。

旁边的 ModernWebUI 目录保留先前 ModernUI/Arc3D 桌面与 NeoForge 原型。可参考 shared/main/java/webui/CornerMesh.java 及桌面窗口测试。该原型和本工程独立，前者的 JS 计数器基于精简 DOM，不能据此推断已支持完整 Vue 页面。
