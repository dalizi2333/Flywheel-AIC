# 生物和装备的分部件绘制

Flywheel-AIC 的 NeoForge 扩展从 `flywheel_aic 1.0.7.2` 起提供 `dev.engine_room.flywheel.backend.actor`。当前实现适用于由宿主计算骨骼矩阵、一个顶点只随一个部件变换的四边形模型。客户端在有效的世界渲染阶段提交。专服只加载资产服务和下游的游戏逻辑。桌面模块不依赖这套接口。

## 接口与生命周期

1. 宿主先确认渲染阶段、目标、材质、描边和着色包是否适配，再检查 `ActorRenderer.supports`。常规实体管线支持颜色、纹理、透明度裁剪、双面照明、自发光、光照贴图和受伤覆盖。自定义采样器、模板测试、轮廓与特殊合成应由宿主决定如何绘制。NeoForge 的模板测试由调用者检查。
2. 用 `ActorMesh` 上传一次局部顶点，按稠密部件编号填入完整四边形。一个网格可供多个实体使用。每次提交先重置 `ActorPose` 的颜色、光照和覆盖坐标，再复制每个部件的位置和法线矩阵，单独标记可见性。缺一项即隐藏。每个实例保留自己的动画状态。
3. 在同一个渲染流中给 `draw` 传入当帧编号、原管线和原纹理。渲染器当场复制当前调色板，可以在下一次提交时复用姿态暂存。每页最多 128 个部件，含页头占 14,368 字节。各页共享一个顶点缓冲区，用不同的顶点偏移绘制，整页不可见时不提交。每页是独立的 draw。没有跨实体合批或 GPU 骨骼求解的假设。
4. 持有者要在资源重载、退服、上下文重建及关闭时释放旧网格和渲染流。缓存键必须对应网格内容与版本。宿主继续管理原有材质和纹理。

## DokiMobs 对照

[开发分支](https://github.com/dalizi2333/dokimobs/tree/codex/26.1.2-flywheel)基于 [TT432/dokimobs 68a5474](https://github.com/TT432/dokimobs/tree/68a5474052bb548c933b5566e93dc3e6f9e3d02a)。测试使用 Minecraft 26.1.2、NeoForge 26.1.2.126、Java 25，以及从[未修改的 Eyelib 上游源码](https://github.com/TT432/eyelib/tree/b163842902b6336b0be1004474a5db90f882dc92)本机构建的 21.1.42。无需修改或 Fork Eyelib。32 个公开可见类型和 120 个成员的同版本签名检查通过。上游 `molangCheck` 报告 688 条表达式、0 个错误。

DokiMobs 负责概率、数据附件、交互和是否替换。Eyelib 负责模型载入、动画时钟、Molang、部件可见性、材质和姿态。适配器只在 DokiMobs 选中的生物上接管 Eyelib 的 `RenderSink`，通过 `SkinningSession` 取矩阵并交给 Flywheel 在 GPU 变换顶点。没有全局替换 Eyelib 的渲染器。相同烘焙模型共用网格。资源重载和离开世界时释放，未使用的网格每 60 帧清理一次，保留期为 180 帧。原有烘焙数据仍由 Eyelib 持有。

| 对照条件 | 稳定采样帧 | AIC 网格上传 / 释放 | AIC 绘制 |
| --- | ---: | ---: | ---: |
| 上游 JAR | 567 | 不适用 | 不适用 |
| AIC JAR 强制使用 Eyelib | 567 | 0 / 0 | 0 |
| AIC JAR 使用 Flywheel | 567 | 4 / 4 | 2,012 |

- 四只固定实体从一只变体狼、一只原版狼、一只红色变体羊、一只蓝色原版羊开始。右键第二只狼后道具从 2 减到 1。随后两只羊分别显示黄绿色和蓝色，第二只狼恢复原版。重载资源后再次检查，最后全部恢复原版。
- 每阶段跳过头 8 帧，余下 527 帧按每只狼一层、每只羊两层核对。无重复事件、无额外绘制、无适配器回退。总绘制数含加载画面和过渡，随机器时序变动。初次上传两份网格，重载时释放并重建两份，结束时在 251 帧原版阶段内清空。
- 五次截图各检查四个区域，RGB 每通道平均绝对误差相对上游最大 5.34 / 255，相对同 JAR 的强制宿主路径最大 3.62 / 255。最后全部为零。阈值为 16，保留动作、光照与粒子时间差。此项用于检测画面回归，没有给出加速比例。
- 联合安装 YSM、TaCZ 和 DokiMobs 的客户端及专服各加载 7 个相关 ID、4 个文件，另装原版 Eyelib。仅官方 Flywheel、缺少后端、扩展过旧的六次启动均被拒绝。单独构造 257 个部件，实机三页 RGB 像素计数依次为 `5402/5476/5402`、`5402/0/5402`、`0/5476/0`，未出现隐藏部件的测试色。

限制包括着色包启用、非世界预览、隐身和轮廓路径，它们保留原绘制。上游对照和改版专服都有 Eyelib 的部分基岩行为事件解析告警，例如 `has_component`。本轮只验证上述变体、交互、Molang 和绘制，未验证所有行为。测试使用上游自带包，没有研究其容器格式，没有把资产加入网络下发服务。原有代码及美术分别遵循上游许可。测试截图只保留在本机。

## SlashBlade Resharped

独立的 `slashblade_aic` 需要两端安装 `flywheel_aic [1.0.7.3,1.1)`。保留 `slashblade:` 的注册、配方和资产命名空间。入口和提交 API 已变，不能和 `slashblade` 同装。参见[开发分支](https://github.com/dalizi2333/SlashBlade_Resharped/tree/codex/26.1.2-flywheel)。

下游用 PMD/VMD 在 CPU 求出 `hardpointA` 和 `hardpointB`，在客户端按 OBJ 分组上传常驻网格。Flywheel-AIC 负责顶点变换、光照、发光和绘制。附魔闪光仍走宿主的 glint 通道。启用着色包时保留宿主提交，本轮未验收拔刀剑的光影画面。旧版的减色混合与只写颜色的特效目前使用标准透明或发光管线近似。这个路径没有把动作求解或跨实体合批计作 GPU 成果。

### 26.1.2 本机对照

- 独立专服与客户端加载 36 条拔刀剑配方。实做材料、刀架和带 101 击杀的升级。连续使用物品进入 A1、A2、A3，检查刀身、刀鞘相对矩阵和换刀、刀架、掉落物、第一与第三人称、物品栏、重载和回收。
- 只在客户端装官方 PAL 1.3.1。每个玩家有自己的动作层，采样后复制七个部位。两条不同片段交错采样 12 组，复读各自姿态未变。PAL 叠加的躯干变换对第三人称挂点只计算一次。默认 A1、A2、A3 以实际手掌修正持刀偏移。其他动作保留各自 VMD 挂点。
- PAL 加 Flywheel 一轮记录 42 个持刀帧、13 个出鞘帧、33 种刀鞘相对姿态。强制宿主绘制对照分别为 42、13、31。两轮左右握点最大偏差都低于 0.000001 格，换刀、丢弃后原动作层失活。计数会随帧率变化。检查握点使用测试层独立计算的原版手持物品变换。
- 不装 PAL 时保留原有玩家姿势回退，刀具照常执行 VMD。另一次无 PAL 回归统计 31 种相对姿态、2,736 次后端绘制、277 次发光、83 次动画 UV，刀身刀鞘未重复提交，20 个网格全部释放。此处测的是功能，未作吞吐量比较。
- 使用仅测试注册的根运动连招，让服务器上两个无 AI 的生物分别执行和静止对照。8 次移动事件中单 tick 峰值 0.365 格，累计位移 0.264 格，对照漂移为零。正式包没有改写内置连招去强制开启根运动。
- 客户端和专服分别安装后端及四个下游，额外提供 Eyelib。5 个主文件共 8 个受检 ID，每端资产服务只初始化 1 次。缺少、误装同版官方后端、扩展过旧均在两端被拒绝。独立的 `runClient` 到达标题页。

### 纹理变换与多页读回

`1.0.7.3` 增加带 `Matrix4fc uvTransform` 的 `ActorRenderer.draw` 重载，原调用默认使用单位矩阵。在同一块 257 部件网格上换用全透明区和白色区各占一半的二像素测试纹理。三页全部采样透明区时 RGB 为 `0/0/0`，采样白色区时为 `5402/5476/5402`，接着调用旧重载得到 `2664/2738/2738`。隐藏部件的洋红测试色在六次读回中始终为零。

## 本机复现

先构建后端、上游和下游 JAR，准备独立的测试目录。在 Flywheel-AIC 仓库根目录使用 PowerShell 7.4。下面的变量为已构建 JAR 的路径，`$sources` 指向下游仓库的场景代码。脚本创建临时回环专服和客户端并在结束后关闭。

```powershell
$run = './neoforge/src/verification/actors/run.ps1'
$sources = '../dokimobs/verification/actors'
& $run -Mode baseline -Sources $sources -Mods $eyelib,$cleanDoki
& $run -Mode host -Sources $sources -Mods $eyelib,$doki,$fw -HostProperty dokimobs.aic.host
& $run -Mode flywheel -Sources $sources -Mods $eyelib,$doki,$fw
& $run -Sources './neoforge/src/verification/actors/paging' -Mods $fw
java ../dokimobs/verification/CompareScene.java $baselineViewerDirectory $flywheelViewerDirectory

$sword = '../SlashBlade_Resharped/verification/actors'
& $run -Mode flywheel -Sources $sword -Mods $blade,$fw
& $run -Mode flywheel -Sources $sword,"$sword/pal" -Mods $blade,$fw -ClientMods $pal
& $run -Mode host -Sources $sword,"$sword/pal" -Mods $blade,$fw -ClientMods $pal -HostProperty slashblade.aic.host
```

每轮输出目录中的 `ViewerA` 即对应的截图目录。其他装包与依赖检查见[安装说明](aic-install.md)。
