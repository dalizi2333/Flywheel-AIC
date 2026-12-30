# Flywheel UI

路线 D 的独立验证工程。先读 [交接文档](../../HANDOFF.md)。在本目录运行以下命令。

~~~powershell
.\gradlew.bat clean build glProbe
~~~

JDK 25，Windows x64。build 验证 Vue DOM 与 GraalJS 调用 Wasm，glProbe 单独验证 OpenGL 4.3。src/main 为宿主绘制契约，src/probe 为实验代码。下一步实现 UiRenderer 并增加 renderProbe。
