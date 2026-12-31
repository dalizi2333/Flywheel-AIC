# Flywheel-AIC 模块边界

一个宿主负责创建图形上下文和确定提交时机。模型格式、游戏事件和用户界面分别由接入方负责。下列 JAR 面向 Java 21+，Minecraft 26.1.2 模组仍按原项目使用 Java 25。

| 包 | 输入与输出 | 依赖 |
| --- | --- | --- |
| flywheel-aic-api | ModelData → Renderer.Model → Renderer.Instance。ModelLibrary 按标识管理常驻版本。 | java.base |
| flywheel-aic-gl | ActorMesh 实现 Renderer.Model，GpuPose 计算层级和骨骼矩阵 | api、LWJGL OpenGL 4.3 |
| ysm-model | PlayerAsset 读取明文清单和文件，BedrockGeometry 输出有序骨架与三角形 | Gson、JOML |
| tacz-model | PartModel 读取带 poly_mesh 的骨骼，PolyMeshData 烘焙部件局部顶点 | Gson |
| scene | Scene.Script 编排角色、预设和手部道具，OpenModel 组装网格和动作 | api、ysm-model、Gson、JOML、java.desktop |
| webui | [独立 GUI 运行时与客户端例子](webui/sdk/README.md) | GraalJS、Wasm、Taffy、JSVG，宿主提供 LWJGL |
| stage | 剧情、内容检索、玩家记录、配音、调试、窗口及后处理 | scene、core、webui、GLFW、GraalJS 25.3.4.1、SQLite JDBC 3.55.0.0、Java Sound、jdk.httpserver |
| colorwheel-desktop | 组装角色片元程序，解析本地 include | 可选同级 Fork 的 desktop 子工程，仅 JDK |
| preview、part-probe | 宿主示例，各自选择模型来源、窗口、姿态和 UI | 按场景组合 |

模型模块在各自 Fork 的 model 目录。两者可以单独构建，没有把 TaCZ 实现放进 Flywheel 或 YSM。TaCZ 部件探针独立构建，视觉小说示例不携带 TaCZ。各自的许可证随对应 JAR 保留。

## 桌面应用接入

桌面库使用 `dev.flywheel.aic` 组，当前版本为 `0.1.0-SNAPSHOT`。这些是本地构建坐标。正式模组以及第三方模型、配音不随这些 JAR 发布。只构建基础渲染器时，仅需检出 Flywheel-AIC。在仓库根目录执行下列命令。

```powershell
.\gradlew.bat -p standalone :api:build :core:build
.\gradlew.bat -p standalone :api:publishToMavenLocal :core:publishToMavenLocal
```

需要完整组合时，把下列 Fork 与 Flywheel-AIC 并排检出，按表中目录命名。也可以用最后一列中的 Gradle 属性指定模块绝对路径。

| 工程目录与分支 | Maven 制品 | 路径属性 |
|---|---|---|
| [YesSteveModel](https://github.com/dalizi2333/YesSteveModel/tree/codex/26.1.2-gpu-vertices) | `ysm-model`，同时启用 Flywheel 的 `flywheel-aic-scene`、preview 和 stage | `-PysmModelDir=…/model` |
| [TaCZ_Renovated](https://github.com/dalizi2333/TaCZ_Renovated/tree/codex/26.1.2-flywheel) | `tacz-model`，同时启用 part-probe | `-PtaczModelDir=…/model` |
| [Colorwheel](https://github.com/dalizi2333/Colorwheel/tree/desktop/stage) | `colorwheel-desktop`，启用 Stage 角色着色器 | `-PcolorwheelDesktopDir=…/desktop` |

```powershell
.\gradlew.bat -p standalone desktopLibraries
.\gradlew.bat -p standalone publishToMavenLocal
```

第一条命令只构建当前可用的库及源码包，不启动游戏。第二条把这些库发布到本机 Maven 仓库。消费端的 Gradle 示例使用 OpenGL 后端，它会传递引入 API。宿主自行选择与操作系统及架构匹配的 LWJGL 原生库并创建上下文。

```groovy
repositories {
    mavenLocal { content { includeGroup 'dev.flywheel.aic' } }
    mavenCentral()
}
dependencies {
    implementation 'dev.flywheel.aic:flywheel-aic-gl:0.1.0-SNAPSHOT'
    // Optional YSM scene adapter, requires the local scene and ysm-model publications.
    // implementation 'dev.flywheel.aic:flywheel-aic-scene:0.1.0-SNAPSHOT'
    runtimeOnly 'org.lwjgl:lwjgl:3.4.1:natives-windows'
    runtimeOnly 'org.lwjgl:lwjgl-opengl:3.4.1:natives-windows'
}
```

游戏内适配、会话传输及性能探针位于 [GPU 开发分支](https://github.com/dalizi2333/Flywheel-AIC/tree/26.1.2/gpu-item-vertices)。`26.1.2/dev-aic` 主线提供独立的桌面构建，保留自身的 NeoForge 模组实现。两套 Minecraft 构建产物不可混装。

### 外部工程验收

检出三个配套分支并执行上面的本地发布后，用 JDK 21 运行独立消费示例。它从本地 Maven 解析六个制品，检查类是否重复、源码包是否匹配，实际加载几何与材质，并确认编译和运行时依赖不含游戏或浏览器。此检查不创建图形上下文。

```powershell
.\gradlew.bat -p standalone/consumer-smoke run
```

## 实例和状态

```java
Renderer backend = ActorMesh::new;
try (var models = new ModelLibrary<String>(backend)) {
    models.publish("actor", data);
    try (var a = models.instantiate("actor"); var b = models.instantiate("actor")) {
        a.update(localsA, seconds, false);
        b.update(localsB, seconds, false);
        a.draw(matrixA);
        b.draw(matrixB);
    }
}
```

发布和实例操作在渲染线程执行。上传期间借用直接缓冲区。骨架和局部姿态记录各 48 字节。每个顶点 36 字节，依次为位置 XYZ、UV、法线 XYZ 和 32 位标记，低 16 位为骨骼索引。图集为 RGBA8。矩阵列主序。运行时只更新姿态和变换，每个实例可以多次 draw，无需重复推进物理。发布同名新模型只影响未来实例。remove 禁止新建，活跃实例持有原版本直到 close。授权撤销时由宿主停止提交并关闭旧实例。

## 两种宿主

- 桌面预览用 OpenModel 解码图像和组装 ModelData，每个角色使用自己的 Motion。stage 通过 [Scene](SCENE.md) 播放时间线，或通过 [GraalJS](STORY.md) 执行剧情。传入 [game.json](GAME.md) 时会先加载菜单脚本，进入章节后再创建角色和演出上下文。控制台和 MCP 将命令提交给同一个宿主线程，无窗口调试跳过 GUI 和 OpenGL。part-probe 用自制齿轮验证 TaCZ 部件局部数据。
- GPU 开发分支的 Minecraft 构建通过源集组合共享实现并打入模组 JAR，部署时不另装重复的核心 JAR。Flywheel 的游戏渲染目标、状态恢复、光照和事件仍归游戏层。YSM 保留玩家绑定、皮肤选择、手臂姿态和 NativeImage。TaCZ 保留配置读取、物品状态和 Blaze3D 顶点提交。
- 当前两款模组已共享各自的模型处理源码，游戏内尚未全部改走 Renderer.Instance。桌面 GL 是刚性骨骼和 alpha cutout 通路。YSM 的连续半透明、完整动画图与物理配置接入，以及 TaCZ 的完整枪包、附件和瞄具语义都还有独立工作。同骨架群体可显式使用 [SSBO 批处理](../docs/pose-batch-ab.md)。保留给 DokiMobs、AIC 基地等场景，YSM 继续按单实例求解。

## 复测

在 Flywheel 根目录执行。未放置任一 Fork 时仍可构建前两包。可通过 -PysmModelDir 和 -PtaczModelDir 指向外部的 model 目录。各模型目录也是独立 Gradle 工程。示例路径依赖本机自制素材。

```powershell
.\gradlew.bat -p standalone :api:jar :core:jar
.\gradlew.bat -p ..\YesSteveModel\model jar
.\gradlew.bat -p ..\TaCZ_Renovated\model jar
.\gradlew.bat -p standalone :preview:smoke "-Pmodel=../../../YSMSkins/marigold"
.\gradlew.bat -p standalone :part-probe:smoke "-Pparts=$((Resolve-Path ../../../work/tacz-tools/fixture/fwprobe/assets/fwprobe).Path)"
```

已验证 21 骨骼角色两帧像素变化、三部件齿轮并发实例间的图像隔离、同名替换和移除后的旧实例绘制。未测游戏内这轮拆分后的画面对照。
