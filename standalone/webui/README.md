# Flywheel UI

Flywheel UI 从内联 HTML、CSS、JavaScript 和 Vue 3 页面生成有序的绘制指令。桌面窗口、[Stage](../stage/README.md) 和 [NeoForge 测试界面](../../neoforge/src/webUi/README.md) 复用同一套页面、输入与 OpenGL 代码。宿主保留窗口、帧缓冲和交换缓冲区的控制权。

## 主线公共 API

已有 Flywheel-AIC 依赖的客户端可直接使用 [BundledPage](../../common/src/api/java/dev/engine_room/flywheel/api/gui/BundledPage.java)。[接入说明](sdk/README.md) 和 [示例](sdk/Consumer.java) 演示共享运行库、隔离页面、宿主状态和操作回传。运行 `./gradlew guiSdkSmoke` 生成并从独立目录验证 `build/distributions/Flywheel-AIC-GUI.zip`。

## 试用

在本目录执行。使用 Windows x64、JDK 25 和有效的桌面图形会话。建议使用 GraalVM Community 25。普通 JDK 25 也通过了离线包验收，在未启用 JVMCI 的环境中 GraalJS 会提示使用解释执行。首次构建从 Gradle、Maven Central 和 npm 下载依赖。固定版本的 LinkeDOM 和 Vue 压缩包经过 SHA-256 校验，缓存在本模块 `.gradle/web-packages` 中。运行时不需要网络、Node、Rust 或浏览器进程。

~~~powershell
.\gradlew.bat desktopDemo
.\gradlew.bat desktopDemo --args="src/web/resources/dev/flywheelui/web/demo.html"
.\gradlew.bat desktopZip desktopSmoke
.\build\desktop\Flywheel-UI.cmd
.\build\desktop\MotionLab.cmd
~~~

[Shape Studio](src/web/resources/dev/flywheelui/web/demo.html) 支持鼠标点击、Tab、Enter 与 Esc。修改 HTML 后把文件路径作为首个参数传给启动器。离线分发包在 `build/distributions/Flywheel-UI-windows-x64.zip`，含启动器、示例、依赖和 Windows 原生库，需要宿主 Java。桌面示例以 960 × 540 为设计尺寸，按窗口物理像素等比缩放并居中。

[Motion Lab](components/README.md) 使用 Vite、Vue 单文件组件、TypeScript、Tailwind CSS、Headless UI Switch 和 Floating UI。直接运行 `MotionLab.cmd`，或用 `Flywheel-UI.cmd --responsive 文件路径` 将逻辑视口绑定到窗口。切换播放、开关和弹出菜单时可以拖动窗口观察重排。缩到任务栏会暂停页面时钟。

桌面启动器可以在第一个参数传入 `--preheat=256`，也可使用 `Flywheel-UI.cmd --preheat=256 --responsive MotionLab.html`。范围为 0–512，默认 0。独立工作线程只对内置 Shape Studio 执行预热。主线程读取自定义 HTML，等预热完成后才创建业务页面。控制台单独输出这段等待时间。该选项增加初次等待和分配量，实测见[启动成本](bench/FINAL.md)。

在 GraalVM Community 25 上可选 `Flywheel-UI-Quick.cmd` 或 `Flywheel-UI-Quick.cmd --responsive MotionLab.html`。这个入口只为当前桌面进程设置 960 MiB Java 堆上限和编译参数，不修改全局变量、Stage 或游戏设置。快速入口默认也不预热。持续运行的页面请同时参考长序列的 p95 和 p99。

## 编写页面

使用完整的 HTML 文档、内联样式和经典脚本。Vue 3.5.48 全局构建自带模板编译器，也可用 `Vue.h`。真实业务页面参见 [stage.html](src/web/resources/dev/flywheelui/web/stage.html)。仅加载可信项目，JS 虚拟机关闭了 Java 主机类访问，但不会限制脚本的执行时间和计算量。

~~~html
<!doctype html>
<html><head><style>
body { display:flex; justify-content:center; align-items:center; }
button { display:flex; justify-content:center; align-items:center;
  width:240px; height:88px; border-radius:36px; corner-shape:superellipse(2);
  background:#16463e; color:white; font-size:24px; }
button:hover { background:#265e53; }
</style></head><body>
<div id="app"></div>
<script>
Vue.createApp({
  setup() {
    const count = Vue.ref(0);
    return {count, next() { window.aicSend('count:' + ++count.value); }};
  },
  template: '<button @click="next">Count {{count}}</button>'
}).mount('#app');
</script>
</body></html>
~~~

| 范围 | 当前行为 |
| --- | --- |
| DOM 与样式 | LinkeDOM 0.18.15 持有唯一 DOM。支持作者层、选择器列表、优先级、继承、嵌套变量、媒体查询、常用 CSS 数学和现代颜色。见 [CSS 范围和回归](css/README.md)。 |
| 布局 | [Taffy Wasm](layout/README.md) 处理块、Flexbox、Grid、定位、内外边距、换行、间距和百分比。样式失效按节点与选择器依赖传播。文字重测结果相同、几何字段未变时保留布局。 |
| 图形 | 线性渐变、单层外阴影、内嵌 PNG/JPEG、Canvas 2D 子集、纯色背景、描边、统一圆角、超椭圆、矩形 overflow 裁剪、二维仿射变换与常用定位层级。静态 SVG 使用 JSVG，外部资源禁用，按 2048 × 2048 图集分块，超过 16384 物理像素的 SVG 边长跳过绘制。Java2D TextLayout 使用系统字体。 |
| 输入与测量 | 逆变换命中、滚动与指针捕获、焦点、选区、组合输入和纯文本编辑。支持布局矩形、尺寸、计算样式、尺寸与交集观察器、媒体查询。见 [Web API 说明](apis/README.md)。 |
| 时钟 | 定时器、微任务、帧回调、CSS 过渡与关键帧、常用 Web Animations 接口。见 [时钟与动画](animation/README.md)。 |

[兼容性报告](COMPATIBILITY.md) 列出边界与复测入口。完整行内排版、子网格、伪元素、径向渐变、内阴影、三维变换、浏览器网络环境和 WebGL Canvas 仍有缺口。透明度按子图元相乘，矩形裁剪不会沿圆角或旋转曲线切割后代。Stage 使用本运行时，旧页面需移植后以 `flywheel.html` 提供。

## 嵌入宿主

- `build/libs/*-SNAPSHOT.jar` 只含不可变的 [UiFrame](src/main/java/dev/flywheelui/api/UiFrame.java) 和 [UiRenderer](src/main/java/dev/flywheelui/api/UiRenderer.java)。`runtimeBundle` 在 `build/runtime/` 放置包含 API 的运行时 JAR 与 Java 依赖，LWJGL 由宿主提供。两者不应重复加载。
- [WebPage](src/web/java/dev/flywheelui/web/WebPage.java) 一次只归一个线程使用。构造与 `prepare(width,height,scale)` 可在后台进行。prepare 生成 CPU 绘制列表，提前栅格化文字和 SVG，首次绘制之前移交给渲染线程。每份准备好的绘制列表最多保留 16 MiB 像素数据。跨帧复用相同字形和图标。超出上限或缩放尚未同步时，按原始指令在渲染线程上按需栅格化。使用同一个当前 GL 上下文和 LWJGL capabilities 执行绘制与释放。脚本、事件和绘制均同步执行。
- 每轮宿主循环调用 `page.tick()`，按 `dirty()` 结果绘制。可以使用 `waitSeconds()` 决定等待期限，正无穷表示等待宿主输入。确定性测试改用 `advance(absoluteMillis)`。失焦期间需要取消拖动时调用 `cancelPointer()`，隐藏和恢复时调用 `pause()` 与 `resume()`。
- 同一类加载器内共享 Graal Engine 与固定脚本 Source，每页独立 Context。最后关闭宿主时调用 `WebPage.shutdown()`，已打开的页面在关闭后释放旧引擎。`-Dflywheelui.shared=false` 可用于隔离对照。`WebPage.warmUpAsync(worker,32)` 只在独立示例页面执行交互，代价见[延迟报告](bench/README.md)。
- [AsyncPage](src/web/java/dev/flywheelui/web/AsyncPage.java) 供游戏渲染循环使用。将后台线程执行器交给构造函数，在后台完成 `prepare` 后将页面交给渲染线程。首绘之后空闲的页面会在输入入队时直接唤醒工作线程。每帧调用 `dirty()` 收取已完成快照、安排到期的时钟和后续批次，仅在有新绘制列表时返回 true。随后读取 `pollAction()`，按需绘制。在后台完成前保留上一次显示的画面。窗口尺寸变化时直接调用 `draw`，下一帧继续轮询。相邻的移动事件合并，每批最多 256 个事件。一次仅有一批脚本在执行。用同一 GL 上下文关闭页面，后台任务完成后释放正在使用的 JS 上下文，最后关闭执行器。
- 宿主设置 draw FBO 和第 0 个视口，尺寸为 `round(logicalSize * scale)`，可带偏移。使用单个颜色输出、默认左下角 GL 原点，调用时不要处于变换反馈中。外部宿主可用 3.3 core，桌面与 Stage 请求 4.3 core。渲染器不清屏、不换帧。若使用独立 UI 纹理，宿主在需要重新绘制时先清成透明黑。
- `draw(width,height,scale)` 使用左上角逻辑坐标。传入 `move(x,y)`、`mouse(x,y,down)`、`wheel(x,y,dx,dy,mode)`、`key(name,shift,ctrl)`、`input(text)` 或 `composition(type,data)` 后消费 `pollAction()`。动作 FIFO 最多保留 32 项，每项最多 256 个 UTF-16 单元。`present(json)` 调用页面的 `window.aicRender`，`lighting(json)` 调用可选的 `window.aicLight`。离屏纹理在 `dirty()` 或尺寸变化时重画，其他帧复用。直接绘制到被清空的目标时每帧调用 draw。
- 颜色输入为直通道 ARGB，着色器预乘一次。输出按 ONE / ONE_MINUS_SRC_ALPHA 混合。每批至多 4096 个实例。纯矩形每实例 28 字节，带裁剪与图集的页面每实例 52 字节。统计接口报告实际绘制次数与实例、图集上传字节，排除分配和宿主合成。

## 验证

~~~powershell
.\gradlew.bat --offline --max-workers=2 build webUiCheck runtimeBundle desktopZip
# 已有固定版本 WPT 缓存后再运行这一项
.\gradlew.bat --offline --max-workers=2 wptCheck
.\gradlew.bat interactionBench
.\gradlew.bat latencyBench --args="gl gl-1.csv 120 0 motion"
.\gradlew.bat asyncBench --args="async-1.csv 120"
~~~

- `build` 运行独立 Vue DOM 回归与 JS → Wasm → Java 探针。`glProbe` 单独验证设备和读回。
- `renderProbe` 与 `renderProbe33` 分别申请 4.3、3.3，检查 AA、预乘、绘制顺序、跨批次、缩放、视口、空帧和 GL 状态。`baseRenderProbe33` 另在 LWJGL 屏蔽部分 ARB 扩展后检查基础路径。
- `pageProbe` 和 `pageProbe33` 经过完整 Vue、CSS、Wasm 和着色器路径，覆盖桌面与 2 倍离屏 FBO、文字及 SVG、图集写满后的分批绘制、键鼠、中文输入、已有样式修改和 Stage 选项。异步测试还会暂停工作队列，检查旧帧复用、连续点击和键盘输入的顺序、缩放、关闭和异常回传。截图在 `build/reports/pages` 和 `build/reports/pages33`。
- `layoutProbe` 测量内存批传和 Rust 布局。`interactionBench` 在同一进程打开两次示例，分别统计初始化、首绘和 Vue 点击到 CPU 提交的耗时，不包括 GPU 完成和显示器呈现。
- `runtimeProbe` 与 `runtimeProbe33` 逐像素比较增量更新和整页重建，检查点击、层级、失焦、独立页面、预热与关闭。`componentProbe` 与 `componentProbe33` 运行已打包的 Motion Lab。三套 CSS、Web API、时钟探针可分别加载固定版本的 WPT 子集。
- [最终复测](bench/FINAL.md)列出启动成本与实测差距，[首轮结果](bench/RESULTS.md)保留基线对照。[性能复测](bench/README.md) 说明如何记录新 JVM、重开、预热、连续动画及异步快照，区分 CPU 提交、游戏帧合成和稳定帧。
