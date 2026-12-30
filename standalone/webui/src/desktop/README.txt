Flywheel UI • Windows x64

安装 JDK 25 后运行 Flywheel-UI.cmd。使用 JAVA_HOME 下的 java.exe，未设置时使用 PATH。
建议使用 GraalVM Community JDK 25。需要 OpenGL 4.3 桌面驱动。
示例可以离线运行，首次启动会初始化 JavaScript 与 Wasm 引擎。

鼠标选择形状、填色和 Next color，Tab 切换焦点，Enter 激活，Esc 退出。
demo.html 是可修改的 Vue 模板。编辑后用以下命令预览文件。
    .\Flywheel-UI.cmd .\demo.html

使用 UTF-8，提供完整的 <html><head>…</head><body>…</body></html>。
页面中的 CSS 和经典 JS 脚本应内联，已提供全局 Vue 和 window.aicSend。
桌面固定 960 × 540 逻辑像素，视口随窗口大小变化，空白区域不响应按钮。
支持块与弹性布局、定位、纯色、圆角、超椭圆、文本、嵌入式 SVG 和基础输入。
不提供完整浏览器环境。仅打开信任的页面，脚本运行在当前进程内。
自检命令为 .\Flywheel-UI.cmd --smoke。
