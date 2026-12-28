# Flywheel-AIC 独立角色渲染器

[Stage V10 本地物理试镜](PHYSICS.md)介绍如何挂载外部明文模型、在剧情或调试工具里选择 YSM 数值动作、逐角色切换物理和复测 GPU 约束。

目标是在普通桌面程序中把 YSM 角色、立体场景和网页 UI 合成一帧。桌面库可单独构建并通过本地 Maven 使用，见[模块与三个配套 Fork](MODULES.md#桌面应用接入)。服务端换肤、数据库和网络协议都是可选的宿主功能。

桌面渲染器默认优先用 SSBO，`-Daic.palette=ubo` 可显式使用 128 骨兼容路径。大骨架验证见[姿态计算](../docs/pose-compute.md)和[本机封装模型检查](legacy-probe/README.md)。后者单独调用官方导入器，演示包不含导入器、原始或转换后的测试模型。

## 桌面演示

[Stage V9 显示设置](DISPLAY.md) 支持按 F11 切换无边框全屏，也可在视频设置中选择自动或 540p 至 2160p。场景和 CEF 独立绘制，鼠标按视口映射。窗口、分辨率、同步模式和帧率偏好保存在 SQLite。默认垂直同步、前台 60 FPS、后台 15 FPS。

[Stage V7 的共享光照](SHADERS.md) 把一组剧情灯光传给 Flywheel 角色材质和 CEF 内的局部 WebGL 2 画布。马娘读取随包的 128 × 64 LabPBR 图集，徽章由网页生成。按 F8 切换灯光，Shift+F8 跟随剧情，F9 切换 PBR。[实机对照](PBR.md)包括角色和宿主合成开销、网页上传量。

[Stage V6 的 CEF 滤镜](SHADERS.md) 可从 [pages.js](examples/pages.js) 控制页面色调和强度，保留原始透明度。修改 [ui.glsl](examples/shaders/ui.glsl) 后按 F6 重编。F7 切换预览，Shift+F7 恢复本页设置。窗口调试支持 `ui_filter`。

[Stage 文本与配音](LIBRARY.md) 支持 SQLite 分章索引、全文检索、分页回顾、语音重播、玩家存档和成就。同级 Colorwheel/desktop 或 -PcolorwheelDesktopDir 指定的工程提供可选的角色 GLSL 组装模块。

[Stage V4 游戏入口](GAME.md) 先打开窗口显示原生加载画面，再进入标题、章节、设置、存读档和正文。菜单按钮与本页的 MCP 工具在 [pages.js](examples/pages.js) 一起声明。游戏运行页为 [ui.html](examples/ui.html)，简体中文与英文文案来自独立词典。

[Stage V3 文本项目](STORY.md) 提供播放窗口、控制台和可选的本机 Streamable HTTP MCP。用 [GraalJS 剧情](examples/story.js) 控制 [角色](examples/cast.json)，用 [CEF 页面](stage/src/main/resources/stage/ui.html) 呈现对话。修改文本后按 F5 或调用 `reload`。无需启动 Minecraft。批量骨骼求解保留为[显式接口](../docs/pose-batch-ab.md)，YSM 沿用单实例路径。

[Stage V2 角色与动作](SCENE.md) 支持指定模型、脚底坐标、朝向、动作时间线与右手道具。可从[单人](examples/scene.json)或[双人](examples/duo.json)脚本开始。

## 模块与构建

依赖关系和接入方法见[模块边界](MODULES.md)。[GpuPose](core/src/main/java/dev/engine_room/flywheel/backend/pose/GpuPose.java) 与 [solve.comp](core/src/main/resources/assets/flywheel/pose/solve.comp) 属于独立 GL 包。GPU 开发分支的 Minecraft 模组编译时包含相同源码。

| 产物 | 职责 | 依赖 |
| --- | --- | --- |
| `flywheel-aic-api` | 数据格式、模型引用和实例状态接口 | Java 21+ |
| `flywheel-aic-gl` | 常驻网格、基础色纹理、GPU 骨骼矩阵与 cutout 绘制 | 渲染 API、LWJGL、OpenGL 4.3 上下文 |
| `flywheel-aic-scene` | 明文模型、动作编排、手部道具 | API、ysm-model、Gson、JOML、ImageIO |
| `preview.jar` | 窗口、演示姿态、帧验证 | 渲染库、scene、GLFW、JOML |
| `stage.jar` | 剧情、控制台、调试服务及 UI 合成 | scene、core、cef、GLFW、GraalJS |
| Minecraft 适配层 | 游戏事件、资源管理、光照、物品与实体渲染 | 仍留在原工程 |

有同级 YesSteveModel/model 时，从仓库根目录运行。模型参数相对 standalone 目录，也可用绝对路径。示例路径对应本地工作区，样例资产未纳入源码仓库。

```powershell
.\gradlew.bat -p standalone :stage:installDist :stage:test :cef:check
.\gradlew.bat -p standalone :preview:installDist
.\gradlew.bat -p standalone :preview:smoke "-Pmodel=../../../YSMSkins/marigold"
.\standalone\preview\build\install\preview\bin\preview.bat ..\..\YSMSkins\marigold
```

在 Windows x64、JDK 25、RTX 3060 Laptop 验证。按 Esc 退出。smoke 在隐藏窗口中固定相机、改变局部姿态、校验 GL 错误与非空透明覆盖、检查前后帧像素差异，输出到 `preview/build/frames`。正常播放不读回帧或骨骼。该验证不代表跨平台测试或性能基准。

### 接口边界

- [ActorMesh](core/src/main/java/dev/engine_room/flywheel/render/gl/ActorMesh.java) 在当前 GL 线程创建和销毁。输入为静态三角形、骨架、RGBA8 图集。每帧传入局部姿态、时间步和观察投影矩阵，骨骼调度一次，绘制一次。沿用[姿态协议](../docs/pose-compute.md)。宿主绑定目标、设置视口、清屏、深度和混合，并在切换到其他 pass 时重绑 GL 状态。
- [OpenModel](scene/src/main/java/dev/engine_room/flywheel/scene/OpenModel.java) 只读可信的 Marigold 明文 spec 2 样例，由 YSM Fork 提供清单、骨架排序、UV 与方块烘焙。动画来自演示程序的局部骨骼控制。支持 Marigold 的 normal、specular 成对贴图。没有实现 YSM 动作图、脚本、加密包、任意模型兼容、全套 LabPBR 特性或连续半透明。
- 同一模型的网格、图集和绘制程序在多个实例间共享，每个实例独立维护姿态和弹簧历史。不要让 UI 线程持有 OpenGL 对象。

## 剧情联调与待验收项

从仓库根目录执行。通过 Node.js 运行[联调脚本](stage/src/smoke/test-stage.mjs)，参数指向完整 V3 至 V9 示例目录。V4 还会另起进程恢复存档，并验证跨语言重放、按页工具和脚本热重载。脚本只改动临时项目副本，先测无窗口，再用 Windows x64 随包 CEF 做窗口联调。脚本检查控制台与 HTTP 状态一致、角色参数、两条分支、错误恢复和热重载。

```powershell
node standalone/stage/src/smoke/test-stage.mjs ../../ModBuilds/Flywheel-AIC-Stage-V3
node standalone/stage/src/smoke/test-stage.mjs ../../ModBuilds/Flywheel-AIC-Stage-V3 --window
node standalone/stage/src/smoke/test-stage.mjs ../../ModBuilds/Flywheel-AIC-Stage-V4 --window
node standalone/stage/src/smoke/test-stage.mjs ../../ModBuilds/Flywheel-AIC-Stage-V9 --window --timing
node standalone/stage/src/smoke/boot.mjs ../../ModBuilds/Flywheel-AIC-Stage-V9
```

- 已在本机验证角色预设、表情、道具、CEF 鼠标输入与原生回退。详见 [CEF 管理](CEF.md)。已验证局部上传。仍需评估跨进程显示延迟和不同显卡上的帧时间与显存。
- 剧情可在会话中回退和重载。V4 支持按选择历史重放的本机存档，后续还需验证跨剧情版本的存档迁移、完整 YSM 动作图和通用 TaCZ 道具加载。
- 演示包使用本机 Java。独立发行前需在干净机器验证退出、兼容性与依赖替换，复核许可证及第三方声明，评估随包 JRE 和签名。

## Rinku 与许可边界

[Rinku](https://github.com/Keksuccino/Rinku) 当前把 JCEF 类合入模组。若复用并修改 Rinku，建议独立为可替换的库，保留修改标记、许可及声明，发行时向接收者提供该库完整对应源码和构建材料。独立引擎使用可替换的兼容库，分发条款须允许用户自行修改和为调试修改而逆向。详见 [LGPL 2.1 第 2、4、6 节](https://opensource.org/license/lgpl-2-1)。分成两个 JAR 不能自动保证符合许可。

当前 Stage 通过独立宿主使用 [jcef-rinku](https://github.com/Keksuccino/jcef-rinku/blob/master/LICENSE.txt) 与 [CEF](https://github.com/chromiumembedded/cef/blob/master/LICENSE.txt)。浏览器组件未引入 preview 或 Minecraft 模组。
