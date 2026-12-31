Flywheel UI • Windows x64

安装 JDK 25 后运行 Flywheel-UI.cmd。使用 JAVA_HOME 下的 java.exe，未设置时使用 PATH。
建议使用 GraalVM Community JDK 25。需要 OpenGL 4.3 桌面驱动。
示例可以离线运行，首次启动会初始化 JavaScript 与 Wasm 引擎。

运行 MotionLab.cmd 体验 Vue 单文件组件。选择时长，切换 Loop playback，
点击 Play motion 播放。改变窗口尺寸时菜单跟随按钮，窄窗口只显示控制区。

鼠标选择形状、填色和 Next color，Tab 切换焦点，Enter 激活，Esc 退出。
demo.html 是可修改的 Vue 模板。编辑后用以下命令预览文件。
    .\Flywheel-UI.cmd .\demo.html

使用 UTF-8，提供完整的 <html><head>…</head><body>…</body></html>。
页面中的 CSS 和经典 JS 脚本应内联，已提供全局 Vue 和 window.aicSend。
默认固定 960 × 540 逻辑像素，窗口内等比缩放。响应式页面可使用窗口大小。
    .\Flywheel-UI.cmd --responsive .\MotionLab.html
支持块与弹性布局、定位、纯色、圆角、超椭圆、文本、内嵌 SVG、
表单输入、滚动、二维变换和动画。缩到任务栏时暂停页面时钟。
MotionLab-NOTICES.txt 列出组件示例依赖的许可。
不提供完整浏览器环境。仅打开信任的页面，脚本运行在当前进程内。
可选预热在打开页面前运行内置样例。范围 0–512，默认 0。预热会延长启动并增加内存分配。
    .\Flywheel-UI.cmd --preheat=256
    .\Flywheel-UI.cmd --preheat=256 --responsive .\MotionLab.html
自检命令为 .\Flywheel-UI.cmd --smoke。

GraalVM Community 25 用户可以试用独立的快速启动入口。仅影响此次桌面进程，
设置 Java 堆上限 960 MiB 并调整编译选项。其他 JVM 请使用原入口。
    .\Flywheel-UI-Quick.cmd
    .\Flywheel-UI-Quick.cmd --responsive .\MotionLab.html
    .\Flywheel-UI-Quick.cmd --preheat=256
快速启动默认不预热。长时间工作的页面请参考实测报告选择入口。
在时长按钮上按方向键展开选项，按 Home、End 或方向键选择，Enter 应用，
Esc 关闭菜单并回到按钮。再次按 Esc 退出。
