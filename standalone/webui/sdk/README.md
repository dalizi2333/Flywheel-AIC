# 在 Flywheel-AIC 客户端打开 GUI

NeoForge 26.1.2 使用已依赖的 Flywheel-AIC 提供的 `dev.engine_room.flywheel.api.gui.BundledPage`。客户端只部署一次匹配版本的 GUI 运行库。不同模组各自提供 HTML 资源，拥有独立页面和事件队列。Flywheel 的常规渲染不初始化 GUI。请勿在专用服务端创建页面。

## 安装与边界

1. 使用带该 API 的 Flywheel-AIC。解压 Flywheel-AIC-GUI.zip 到受信任的客户端目录。把 JVM 参数 `-Dflywheel.webui.bundle=<绝对路径>/lib` 指向解压后的 lib。路径含空格时将整个参数作为一个字符串传入。此处加载的是可执行 JAR，路径由部署者指定，禁止使用服务器或资源包提供的目录。
2. NeoForge 模组直接 import 公共类。不要复制 BundledPage.java，不要把 lib 下的 Graal、JSVG、Wasm 或语言提供者放入 mods，也不要再带一份 LWJGL。桌面宿主没有 Flywheel mod 时可编译随包提供的同一份 Java 源文件，并提供自己的 LWJGL 和 GL 上下文。
3. 仅打开可信的内联页面。参考 panel.html 和 Consumer.java。页面可以由 Vite、Vue、TypeScript 和 Tailwind 预构建为单文件。页面上下文与游戏同进程，禁止用它执行服务器下发的脚本。缺少运行库或加载失败时，宿主可显示原有界面。

## 从现有 Screen 接入

```java
import dev.engine_room.flywheel.api.gui.BundledPage;

// 客户端读取自己的 UTF-8 HTML。异步准备，宽高为 CSS 像素。
var pending = BundledPage.runtime().loadHtml(html, 480, 270, 2f);
```

在渲染线程每帧轮询 pending.poll()。返回 null 时继续画加载画面，拿到页面后清除 pending。加载期间退出调用 pending.abandon()。页面准备好后按以下流程处理。

- 业务数据变化时调用 page.present(json)。页面定义 window.aicRender = state => { ... }，接收 JSON.parse 后的数据。不要拼接脚本。
- 每帧调用 page.dirty()，有变化或尺寸改变时绑定宿主拥有的透明 RGBA 目标，设视口、清屏并 page.draw(480, 270, 2f)。本例绘图目标为 960 × 540 物理像素。每帧合成上次的目标纹理。不要在提取 GUI 指令的线程调用 GL。NeoForge 参考仓库 neoforge/src/webUi 中的 WebUiScreen 和 WebUiClient，绘制放在 RenderFrameEvent.Pre。
- 指针坐标转换为页面逻辑像素。用 (窗口内指针位置 − 界面原点) × 逻辑尺寸 / 界面显示尺寸，先统一坐标单位。转交 move、mouse、wheel（行）、key、input、composition。失焦时 paused(true)，恢复时 paused(false)。输入法需要宿主提供合成事件。
- 页面用 window.aicSend("enable") 等短字符串提出请求。每帧在 dirty() 后循环 pollAction() 至 null。限制每条 256 个 UTF-16 单元，队列最多 32 条。宿主检查白名单、当前菜单与权限，复用原来的数据包和服务端校验。确认后再 present 新状态。高频数据请合并，避免塞满输入队列。
- 退出时在 GL 上下文有效的线程关闭 page，释放自己的纹理。单个模组不要调用 BundledPage.shutdown()，Flywheel 在 ClientStoppedEvent 统一关闭运行时。独立桌面程序在所有页面关闭后调用一次。

## 从源码验证

在 standalone/webui 使用 JDK 25 运行 `./gradlew guiSdkSmoke`。任务把 SDK 解压到含空格的目录，单独编译 Consumer，检查取消加载、重开、宿主双向消息与两倍缩放像素。加 `-PguiHostJar=<正式 Flywheel NeoForge JAR 的绝对路径>` 可改为直接编译并运行于正式制品，排除随包 Java 桥源码。测试使用 Windows x64 的 GLFW 原生库。开发用 F8 示例仅在根构建指定 `-PflywheelWebUi` 时启用。支持范围见 COMPATIBILITY.md。
