# Flywheel UI

Flywheel UI 从内联 HTML、CSS、JavaScript 和 Vue 3 页面生成有序的绘制指令。桌面窗口、[Stage](../stage/README.md) 和 [NeoForge 测试界面](../../neoforge/src/webUi/README.md) 复用同一套页面、输入与 OpenGL 代码。宿主保留窗口、帧缓冲和交换缓冲区的控制权。

## 试用

在本目录执行。使用 Windows x64、JDK 25 和有效的桌面图形会话。建议使用 GraalVM Community 25。普通 JDK 25 也通过了离线包验收，在未启用 JVMCI 的环境中 GraalJS 会提示使用解释执行。首次构建从 Gradle、Maven Central 和 npm 下载依赖。固定版本的 LinkeDOM 和 Vue 压缩包经过 SHA-256 校验，缓存在本模块 `.gradle/web-packages` 中。运行时不需要网络、Node、Rust 或浏览器进程。

~~~powershell
.\gradlew.bat desktopDemo
.\gradlew.bat desktopDemo --args="src/web/resources/dev/flywheelui/web/demo.html"
.\gradlew.bat desktopZip desktopSmoke
.\build\desktop\Flywheel-UI.cmd
~~~

[Shape Studio](src/web/resources/dev/flywheelui/web/demo.html) 支持鼠标点击、Tab、Enter 与 Esc。修改 HTML 后把文件路径作为首个参数传给启动器。离线分发包在 `build/distributions/Flywheel-UI-windows-x64.zip`，含启动器、示例、依赖和 Windows 原生库，需要宿主 Java。桌面示例以 960 × 540 为设计尺寸，按窗口物理像素等比缩放并居中。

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
| DOM 与样式 | LinkeDOM 0.18.15 持有唯一 DOM，解析样式表和选择器。支持行内声明、基础优先级、继承、CSS 变量和 hover / active / focus。 |
| 布局 | [Taffy Wasm](layout/README.md) 做块布局、Flexbox、定位、内外边距、换行、间距和百分比尺寸。JS 一次写入连续数组，Rust 按需回调 Java 测量文字，再返回绝对坐标。 |
| 图形 | 纯色背景、统一圆角、`round`、`bevel`、`squircle`、凸超椭圆、矩形 overflow 裁剪。角形指数为 2 的 k 次方，k 取 0 到 30。 |
| 字体和图标 | Java2D TextLayout 做字形塑形、换行和逻辑字体回退。使用系统字体。JSVG 处理静态内嵌 SVG，禁用外部资源，单图物理尺寸上限 2048 × 2048。 |
| 输入 | 按绘制逆序和角形命中，按下与释放在同一元素才产生点击。支持基础焦点和输入框追加已提交字符、退格。动作 FIFO 最多保留 32 项，每项最多 256 个 UTF-16 单元。 |

这是面向 GUI 的子集。没有浏览器级行内排版、完整层叠与选择器优先级、Grid、CSS 动画、任意渐变和阴影、复杂变换、滚动容器、外部网页、网络模块与 WebGL Canvas。节点依 DOM 顺序绘制，透明度按子图元相乘，圆角不裁剪后代。输入框没有选区、剪贴板和 IME 预编辑 UI。现有复杂网页继续使用 Stage 的 CEF 路径。

## 嵌入宿主

- `build/libs/*-SNAPSHOT.jar` 只含不可变的 [UiFrame](src/main/java/dev/flywheelui/api/UiFrame.java) 和 [UiRenderer](src/main/java/dev/flywheelui/api/UiRenderer.java)。`runtimeBundle` 在 `build/runtime/` 放置包含 API 的运行时 JAR 与 Java 依赖，LWJGL 由宿主提供。两者不应重复加载。
- [WebPage](src/web/java/dev/flywheelui/web/WebPage.java) 一次只归一个线程使用。构造与 `prepare(width,height,scale)` 可在后台进行。prepare 生成 CPU 绘制列表，提前栅格化文字和 SVG，首次绘制之前移交给渲染线程。每份准备好的绘制列表最多保留 16 MiB 像素数据。跨帧复用相同字形和图标。超出上限或缩放尚未同步时，按原始指令在渲染线程上按需栅格化。使用同一个当前 GL 上下文和 LWJGL capabilities 执行绘制与释放。脚本、事件和绘制均同步执行。
- [AsyncPage](src/web/java/dev/flywheelui/web/AsyncPage.java) 供游戏渲染循环使用。将后台线程执行器交给构造函数，在后台完成 `prepare` 后将页面交给渲染线程。每帧调用 `dirty()`，它会提交待处理的输入批次、接收异步结果，仅在有新绘制列表时返回 true。随后读取 `pollAction()`，按需绘制。在后台完成前保留上一次显示的画面。窗口尺寸变化时直接调用 `draw`，下一帧继续轮询。相邻的移动事件合并，每批最多 256 个事件。一次仅有一批脚本在执行。用同一 GL 上下文关闭页面，后台任务完成后释放正在使用的 JS 上下文，最后关闭执行器。
- 宿主设置 draw FBO 和第 0 个视口，尺寸为 `round(logicalSize * scale)`，可带偏移。使用单个颜色输出、默认左下角 GL 原点，调用时不要处于变换反馈中。外部宿主可用 3.3 core，桌面与 Stage 请求 4.3 core。渲染器不清屏、不换帧。若使用独立 UI 纹理，宿主在需要重新绘制时先清成透明黑。
- `draw(width,height,scale)` 使用左上角逻辑坐标。传入 `move(x,y)`、`mouse(x,y,down)`、`key(name)`、`input(text)` 后消费 `pollAction()`。`present(json)` 调用页面的 `window.aicRender`，`lighting(json)` 调用可选的 `window.aicLight`。离屏纹理在 `dirty()` 或尺寸变化时重画，其他帧复用。直接绘制到被清空的目标时每帧调用 draw。
- 颜色输入为直通道 ARGB，着色器预乘一次。输出按 ONE / ONE_MINUS_SRC_ALPHA 混合。每批至多 4096 个实例。纯矩形每实例 28 字节，带裁剪与图集的页面每实例 52 字节。统计接口报告实际绘制次数与实例、图集上传字节，排除分配和宿主合成。

## 验证

~~~powershell
.\gradlew.bat clean build glProbe renderProbe renderProbe33 baseRenderProbe33 layoutProbe pageProbe pageProbe33 desktopZip desktopSmoke
.\gradlew.bat interactionBench
~~~

- `build` 运行独立 Vue DOM 回归与 JS → Wasm → Java 探针。`glProbe` 单独验证设备和读回。
- `renderProbe` 与 `renderProbe33` 分别申请 4.3、3.3，检查 AA、预乘、绘制顺序、跨批次、缩放、视口、空帧和 GL 状态。`baseRenderProbe33` 另在 LWJGL 屏蔽部分 ARB 扩展后检查基础路径。
- `pageProbe` 和 `pageProbe33` 经过完整 Vue、CSS、Wasm 和着色器路径，覆盖桌面与 2 倍离屏 FBO、文字及 SVG、图集写满后的分批绘制、键鼠、中文输入、已有样式修改和 Stage 选项。异步测试还会暂停工作队列，检查旧帧复用、连续点击和键盘输入的顺序、缩放、关闭和异常回传。截图在 `build/reports/pages` 和 `build/reports/pages33`。
- `layoutProbe` 测量内存批传和 Rust 布局。`interactionBench` 在同一进程打开两次示例，分别统计初始化、首绘和 Vue 点击到 CPU 提交的耗时，不包括 GPU 完成和显示器呈现。
