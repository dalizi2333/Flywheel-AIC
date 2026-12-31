# 五个模组共用一套客户端 GUI

适用于 Minecraft 26.1.2、NeoForge 26.1.2.126、Java 25 和 OpenGL。客户端仍由 Minecraft 管理窗口、输入、菜单和原生 3D 预览。下游把受信任的界面随自己的 JAR 发布，使用 `BundledPanel` 排版、绘制和收发界面消息。普通玩家不用单独安装浏览器。

## 安装

1. 两端各装一个带 `flywheel` 和 `flywheel_aic` 的 [Flywheel-AIC](aic-install.md)。使用本页列出的下游 GUI 版需要 `flywheel_aic` 在 `[1.0.7.6,1.1)`。文件名仍带 Flywheel 的上游版本 `1.0.7`，应核对扩展 ID 的版本。各下游可以单独使用，DokiMobs 还需要原版 Eyelib。
2. 想启用新界面时，在客户端把可信的 `Flywheel-AIC-GUI.zip` 解压到模组目录以外。在启动器的 JVM 参数中加入 `-Dflywheel.webui.bundle=<解压目录的绝对路径>/lib`。例如 `"-Dflywheel.webui.bundle=D:/Game Tools/FlywheelUI/lib"`。五个模组共用这一处设置。
3. `lib` 里是可执行的 Java 库。请勿放入 `mods`，也不要让资源包、服务器或远程脚本决定路径。专服只装模组，不需要 GUI 参数和运行库。客户端未配置、库缺失或页面加载失败时保留原生操作。首次加载期间原生界面也可用。

| 下游 GUI 版 | 入口 | 本轮范围 |
| --- | --- | --- |
| YSM | `/ysm_skins` | 搜索本地模型、切换纹理、旋转预览、记忆或恢复原版，查看服务端开放的选项。保留 `/ysm_skin` 快捷操作 |
| TaCZ | 手持目标枪执行 `/tacz_skins`，也可绑定按键 | 逐枪预览、配件、对比和应用。沿用本地及服务端选择规则 |
| DokiMobs | 默认 `Alt+E` | 筛选生物、本地清单、原生图标和原有保存对话框。服务端会话网格不进入本地清单 |
| SlashBlade | 持刀时默认 `Alt+B`，按键可改 | 只读鉴赏。主手优先，副手可用，支持刀鞘、旋转、缩放、状态和技能查看 |
| Touhou Little Maid | 女仆背包的普通皮肤入口 | 本地衣橱、包筛选、详情、预览、经典界面和服务端确认。专用 YSM 路径保留 |

这些入口需要配套的下游构建。只更新 Flywheel-AIC 不会自动改写其他模组的界面。下游其余菜单仍由各模组维护。

## 构建与接入

[开发主线的 GUI SDK](https://github.com/dalizi2333/Flywheel-AIC/tree/bbb0a73b326152473dd83425e7ba9d757c4c5b86/standalone/webui) 提供页面运行库和底层 `BundledPage`。本分支 `26.1.2/aic-gui-hosts` 在 GPU、资产和会话协议版本上提供相同的桥及 NeoForge 的 [BundledPanel](../neoforge/src/api/java/dev/engine_room/flywheel/api/gui/BundledPanel.java)。两份源码分开构建，游戏只放本分支的一个后端 JAR。若已取得运行库，可跳过 SDK 构建。

在本分支根目录使用 JDK 25。下例将 SDK 源码放在旁边已检出上述提交的 `Flywheel-AIC-mainline`。

```powershell
./gradlew.bat :flywheel-neoforge:jar :flywheel-neoforge:test
$fw = (Resolve-Path ./neoforge/build/libs/flywheel-neoforge-1.0.7-mc26.1.jar).Path
Push-Location ../Flywheel-AIC-mainline
try {
    ./gradlew.bat -p standalone/webui guiSdkZip guiSdkSmoke "-PguiHostJar=$fw"
} finally {
    Pop-Location
}
```

解压主线 `standalone/webui/build/distributions/Flywheel-AIC-GUI.zip`。SDK 的 Windows x64 冒烟测试使用独立 GLFW 上下文。可在 [SDK 文档](https://github.com/dalizi2333/Flywheel-AIC/blob/bbb0a73b326152473dd83425e7ba9d757c4c5b86/standalone/webui/sdk/README.md) 查看页面能力及输入约定。

- 只在物理客户端引用 `BundledPanel`。在 `Screen.init()` 首次打开或重开时使用 `BundledPanel.open(this, MyScreen.class, "/my_mod/ui/page.html", 960, 540)`。资源应为自己 JAR 内的单文件页面，路径写死在代码里，放在 `assets` 和 `data` 以外。重复初始化时复用面板。
- 通过 `present(json)` 更新状态。页面用 `window.aicRender` 接收数据，用 `window.aicSend` 发送短请求。使用 JSON 序列化器和文本节点。宿主保管模型、授权票据、私有标识、路径和持久化逻辑。页面仅使用显示所需的字段和临时索引。
- 在 `Screen.tick()` 中调用 `panel.tick(this::handleAction)`。重新核实菜单、目标、版本、条目及权限。应用和保存沿用宿主操作，服务端仍执行授权检查。撤权时丢弃过期选择。
- 在 `extractRenderState` 中画完背景后调用 `panel.extract(graphics)`。返回真时用 `guiX/Y` 放置原生预览，返回假时继续原生绘制。输入也以 `ready()` 为准，转发按下、释放、移动、滚轮、按键和文本事件。拖拽可通过 `pageX/Y` 换算，Esc 留给宿主。
- 在 `Screen.removed()` 调用 `close()` 并清空字段。面板自行处理失焦、缩放和帧事件，已提交的目标在 Post 后回收。不要从 GUI 提取阶段发起 GL 绘制，也不要自行关闭共享运行库。

## 联测

在 Windows PowerShell 7.4 以上运行下列脚本。将变量指向本地构建的正式 JAR 和已解压的运行库。验证脚本使用独立的回环专服、客户端和一次性世界。不要使用个人存档。脚本中的 `FW_GUI_TEST_BUNDLE` 仅用于验证程序模拟启动、回退和重开。联测时让测试游戏保持焦点。失焦后探针记录 `PANEL_WAIT_FOCUS`，暂停输入直至恢复焦点。

```powershell
$v = './neoforge/src/verification'
$hosts = @($ysm, $tacz, $doki, $blade, $maid)
& "$v/distribution/audit.ps1" -Backend $fw -Downstream $hosts
$env:FW_GUI_TEST_BUNDLE = (Resolve-Path $lib).Path
$mods = @($fw, $eyelib) + $hosts
& "$v/actors/run.ps1" -Mods $mods -Sources "$v/actors/gui" -Width 1280 -Height 720 -Language zh_cn
```

光影复测在最后一条命令追加 `-ClientMods $sodium,$iris,$colorwheel -ShaderPack $pack`。只在本地提供对应软件，使用官方 Colorwheel。探针要求世界阶段的实际光影后端生效。GUI 合成和原生预览属于客户端界面阶段。该场景检查五个面板共用一个运行库、按键注册与事件处理、冷加载取消、鼠标与焦点、主副手、搜索、切换、缩放、关闭和纹理回收。它不执行资产导出，也不替代各下游自己的授权测试。

若只需检查页面，使用 [probe.ps1](../neoforge/src/verification/gui/probe.ps1) 并指定 `-Backend $fw -Bundle $lib -Source <下游探针.java> -Page <下游页面.html>`。DokiMobs 的探针为 `verification/gui/CatalogProbe.java`，拔刀剑为 `verification/gui/InspectionProbe.java`。两者直接运行正式 JAR 的页面桥，不启动游戏。
