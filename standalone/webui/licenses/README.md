# WebGUI 发行核查

在 standalone/webui 执行 `gradlew check`。只打客户端 SDK 用 `gradlew guiSdkZip`，Windows 桌面示例用 `gradlew desktopZip`。两个 ZIP 都应整体保留 `lib/licenses/`。手工拷贝时请复制整个 lib，保留各 JAR 内的原始许可。运行时 JAR 也在 `META-INF/flywheel-ui/` 带有基础声明和 DToA 源码。

* collectGuiNotices 按实际 webRuntimeClasspath 的 JAR、JSVG 内部许可、npm 提取目录、Wasm 和布局声明生成交付文本。collectDesktopNotices 还检查 probeRuntimeClasspath 中实际分发的 LWJGL、原生库和 MotionLab。构建不需要另一个本地 GraalVM 安装，也不从网络临时抓取许可。
* approved.sha256 是审阅记录。JAR、Wasm、DToA.java.txt 按原始字节计算 SHA-256，其他项按 UTF-8、CRLF 归一到 LF 计算。加入、删除或变更依赖时，先审阅对应源码、锁文件、合并脚本、附带数据和原生库，更新声明，再更新清单。不要把自动接受新哈希作为构建步骤。若加入新的嵌入资源类别，同时扩展 gui-licenses.gradle 的扫描范围和验包规则。
* LinkeDOM 0.18.15 的 worker 内联依赖以同版上游 package-lock.json 的 19 个非开发包为准，逐包校验 npm integrity 后提取 LICENSE。保留脚本内声明及额外引用的 he、Sizzle、XRegExp。Vue 和 LinkeDOM 的原始许可证由 webPackages 从校验过的 tgz 提取。
* GraalJS 的 DToA.java.txt 从 overview.txt 指定的 Maven 源码包原样提取，适用 MPL 2.0。更新时重新检查同版源码中的文件级例外。icu.txt 来自 ICU 78.2，版本核对依据是打包的 ICU VersionInfo。XZ 的 0BSD 声明见 Graal-supplement.txt。
* 归档任务结束前会重读产物，检查声明和源码的内容、JAR 列表或嵌入资源列表。校验覆盖本目录构建的运行库、SDK 和桌面示例。下游自己打包的 HTML、其他发行包及新增第三方代码仍需单独审阅。

## Stage

Stage 直接编译 WebUI，使用同一份清单核对其运行类路径中解析出的 Graal 和 JSVG 组件、内嵌 JS 及 Wasm。声明和 DToA 源码同时进入 stage.jar 与安装目录的 lib/licenses。运行 `./gradlew -p standalone :stage:verifyGuiDistribution` 可检查安装结果。此项仅覆盖共享 UI 部分，Stage 自行引入的 LWJGL、Colorwheel Desktop、模型库、数据库驱动及最终应用内容仍需单独审查。
