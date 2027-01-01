# 生物和装备的分部件绘制

Flywheel-AIC 的 NeoForge 扩展从 `flywheel_aic 1.0.7.2` 起提供 `dev.engine_room.flywheel.backend.actor`。以下直接绘制接口适用于由宿主计算骨骼矩阵、一个顶点只随一个部件变换的四边形模型。1.0.7.7 新增的[世界实例接口](world-actors.md)允许改由计算着色器合成变换。客户端在有效的世界渲染阶段提交。专服只加载资产服务和下游的游戏逻辑。桌面模块不依赖这套接口。

1.0.7.8 加入世界实体的装备上下文与蒙皮实例。开启光影后各宿主的当前分工见[世界模型接入范围](colorwheel-hosts.md)。下文的直接绘制对照保留原测试版本的选择。

## 接口与生命周期

1. 宿主先确认渲染阶段、目标、材质、描边和着色包是否适配，再检查 `ActorRenderer.supports`。常规实体管线支持颜色、纹理、透明度裁剪、双面照明、自发光、光照贴图和受伤覆盖。自定义采样器、模板测试、轮廓与特殊合成应由宿主决定如何绘制。NeoForge 的模板测试由调用者检查。
2. 用 `ActorMesh` 上传一次局部顶点，按稠密部件编号填入完整四边形。一个网格可供多个实体使用。每次提交先重置 `ActorPose` 的颜色、光照和覆盖坐标，再复制每个部件的位置和法线矩阵，单独标记可见性。缺一项即隐藏。每个实例保留自己的动画状态。
3. 在同一个渲染流中给 `draw` 传入当帧编号、原管线和原纹理。渲染器当场复制当前调色板，可以在下一次提交时复用姿态暂存。每页最多 128 个部件，含页头占 14,368 字节。各页共享一个顶点缓冲区，用不同的顶点偏移绘制，整页不可见时不提交。每页是独立的 draw。没有跨实体合批或 GPU 骨骼求解的假设。
4. 持有者要在资源重载、退服、上下文重建及关闭时释放旧网格和渲染流。缓存键必须对应网格内容与版本。宿主继续管理原有材质和纹理。

## DokiMobs 直接绘制基线

本节记录直接路径及其原始对照。配套的 DokiMobs AIC 新版优先在支持的光影环境下使用 [Colorwheel Indirect](world-actors.md)，旧版的着色包结论只适用于宿主回退。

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

独立的 `slashblade_aic` 需要两端安装 `flywheel_aic [1.0.7.6,1.1)`。保留 `slashblade:` 的注册、配方和资产命名空间。入口和提交 API 已变，不能和 `slashblade` 同装。参见[开发分支](https://github.com/dalizi2333/SlashBlade_Resharped/tree/codex/26.1.2-flywheel)。

下游用 PMD/VMD 在 CPU 求出 `hardpointA` 和 `hardpointB`，在客户端按 OBJ 分组上传常驻网格。Flywheel-AIC 负责顶点变换、光照、发光和绘制。附魔闪光仍走宿主的 glint 通道。启用着色包时保留宿主提交，见下方光影对照。旧版的减色混合与只写颜色的特效目前使用标准透明或发光管线近似。这个路径没有把动作求解或跨实体合批计作 GPU 成果。

### 26.1.2 本机对照

- 独立专服与客户端加载 36 条拔刀剑配方。实做材料、刀架和带 101 击杀的升级。连续使用物品进入 A1、A2、A3，检查刀身、刀鞘相对矩阵和换刀、刀架、掉落物、第一与第三人称、物品栏、重载和回收。
- 只在客户端装官方 PAL 1.3.1。每个玩家有自己的动作层，采样后复制七个部位。两条不同片段交错采样 12 组，复读各自姿态未变。PAL 叠加的躯干变换对第三人称挂点只计算一次。默认 A1、A2、A3 以实际手掌修正持刀偏移。其他动作保留各自 VMD 挂点。
- PAL 加 Flywheel 一轮记录 42 个持刀帧、13 个出鞘帧、33 种刀鞘相对姿态。强制宿主绘制对照分别为 42、13、31。两轮左右握点最大偏差都低于 0.000001 格，换刀、丢弃后原动作层失活。计数会随帧率变化。检查握点使用测试层独立计算的原版手持物品变换。
- 不装 PAL 时保留原有玩家姿势回退，刀具照常执行 VMD。另一次无 PAL 回归统计 31 种相对姿态、2,736 次后端绘制、277 次发光、83 次动画 UV，刀身刀鞘未重复提交，20 个网格全部释放。此处测的是功能，未作吞吐量比较。
- 使用仅测试注册的根运动连招，让服务器上两个无 AI 的生物分别执行和静止对照。8 次移动事件中单 tick 峰值 0.365 格，累计位移 0.264 格，对照漂移为零。正式包没有改写内置连招去强制开启根运动。
- 客户端和专服分别安装后端及四个下游，额外提供 Eyelib。5 个主文件共 8 个受检 ID，每端资产服务只初始化 1 次。缺少、误装同版官方后端、扩展过旧均在两端被拒绝。独立的 `runClient` 到达标题页。

### 纹理变换与多页读回

`1.0.7.3` 增加带 `Matrix4fc uvTransform` 的 `ActorRenderer.draw` 重载，原调用默认使用单位矩阵。在同一块 257 部件网格上换用全透明区和白色区各占一半的二像素测试纹理。三页全部采样透明区时 RGB 为 `0/0/0`，采样白色区时为 `5402/5476/5402`，接着调用旧重载得到 `2664/2738/2738`。隐藏部件的洋红测试色在六次读回中始终为零。

## 方块枪身与逐部件光照

`1.0.7.4` 新增 `ActorPose.pageCapacity()`，宿主可据此评估是否合并静态子部件。调用 `ActorPose.set(slot, position, normal, packedLight)` 可以在同一页里覆盖任一部件的方块光和天空光。非发光部件仍可使用三参数重载继承页内光照。两个光照值存入法线矩阵原有的对齐空间，每页容量和大小均不变。普通重载会清除上一次的覆盖值。

257 部件的实际读回中，126 和 127 共用第一页，256 在第三页，跳过第二页。按亮、暗、暗分配时三个通道的峰值分别为 189、18、18，交换后为 18、189、189，恢复继承光照后均为 189。复用了可变姿态和同一份网格。

[TaCZ 方块枪身](minecraft-submission.md)在高细节地面和第三人称中按适用条件使用该接口。首个布局超过单页时由 TaCZ 正常绘制一帧，再把静态匿名叶节点的变换烘入父部件。低模与开启光影包时保留宿主提交。持枪、射击和附件仍由 TaCZ 管理。

## Touhou Little Maid AIC

[26.1.2 分支](https://github.com/dalizi2333/TouhouLittleMaid/tree/codex/26.1.2-flywheel)从上游 `1.21` 的 `ad41f45` 迁移。保留 `touhou_little_maid` 命名空间，模组 ID 为 `touhou_little_maid_aic`，与旧 ID 互斥。注册表、AI 和交互保留在宿主。原有直接绘制接口与附属没有整体兼容承诺。

- 女仆和座椅都从当前动画采集局部姿态，每个实体拥有自己的时钟、变量和弹簧状态。连续画两个同款角色前后均复位可变模型状态。固体世界路径使用 `ActorMesh`、`ActorPose` 和 `ActorRenderer`。网格按骨架模板复用，动作更新不重传顶点。GUI、轮廓、光影包与不能转换的材质保留宿主提交。
- 下游直接读包内的基岩几何、标注为 `is_gecko` 的动画和所需表达式。未修改 Eyelib 或 GeckoLib。原来的内置 GeckoLib 目录排除在编译之外。场景核对资源可读、矩阵、可见部件、动作变化、提交和释放。未宣称原引擎的表达式、特效、音效和外部模型包全部等效。
- 安装 YSM-AIC 3.0.1 后，女仆可使用独立的本地角色选择器。服主保存模型目录名和纹理序号，并向跟踪者发送这两个标识。客户端只按本机目录解析。其他玩家不具有同名内容时显示普通女仆，绝不从玩家会话池复制模型。YSM 接受身体时，宿主保留装备、特效和标签。刚性握点读取宿主局部姿态，物理父链退回宿主挂点。没有同步 GPU 读回。这里没有增加女仆的受保护网络资产权限或分发通道。

### 26.1.2 本机验收

| 场景 | 观察结果 |
| --- | --- |
| 三角色对照 | 不装 YSM 的宿主组检查 161 帧，852 次宿主提交，0 次 GPU 提交。YSM 组检查 167 帧，同模型两人和不同模型一人，头部与基岩动画均有 61 个姿态样本，身体重复提交为 0。选择器实际点击、坐姿与站姿共用模型、还原、重载、移除均通过。普通身体与装备在这轮有 914 次 GPU 提交、1,580 次绘制、3 次 GUI 宿主提交，4 次上传全部回收。 |
| 完整目录 | 106 组，每组至多 3 个实体。253 个女仆外观均有可见部件与姿态变化，含 27 个 Gecko 模型及其变体共 41 个外观。另有 63 件家具，其中 60 件保持静态。5,717 次 GPU 提交、10,845 次绘制、318 次上传和回收，宿主回退与重复提交均为 0。该项不代表 316 人同时在场。 |
| 任务和存档 | 43 个祭坛配方，含生成、重生与闪电。切换攻击任务后记忆剩余 43 tick，工作日程和坐姿保留。72 槽自动化接口验证回滚，提交 7 件物品后保存与读取数量相同。专服取拴绳位置正常。 |
| 双客户端换装 | 仅 A 预装本地明文模型。A 的选择写入存档并通过读回，B 同步收到目录名和纹理序号。连续 41 帧 A 显示 YSM 身体、普通身体提交为 0，B 显示原女仆 41 次。B 在交互距离内发送改选请求，服务端仍保留 A 的选择。A 恢复默认后，两端各检查 25 帧，移除实体后各释放一份普通网格。该场景不含网络模型下发。 |
| 装备与战斗 | 一名女仆近战命中，另一名佩刀，第三名持 Glock 17 取得目标并命中，弹药从 10 降至 9。切换到 YSM 后有 23 帧刚性握点。3 份刀剑网格全部释放，747 次绘制包含 249 次发光。原枪方块与地面同款枪各提交 249 次，共用一份 182,736 字节网格，销毁后驻留为 0。独立多边形网格计数为 0。 |
| 带附件步枪 | 默认配置。带 TA31 瞄具、RK-0 握把和枪口附件的 M4A1 命中目标，弹药 10 → 9。一次宿主提交后持枪和地面分别有 251 和 252 次 GPU 提交，复用一份 418,032 字节的枪身网格。移除后驻留归零。关闭方块路径的对照有 470 次宿主提交、零次 GPU 枪身提交。 |

上述数据取自不同的本地隔离场景。普通女仆另做下方光影对照。没有启用外部聊天、配音服务或测试下载站。兼容范围和测试代码见[下游说明](https://github.com/dalizi2333/TouhouLittleMaid/blob/codex/26.1.2-flywheel/README.md)。

## 会话资产与光影

配套的三个下游当前均要求 `flywheel_aic [1.0.7.6,1.1)`。[按观察者绑定模型](protected-actors.md)覆盖 Doki 生物、女仆和单把刀，允许复用当前骨骼与动作。YSM 的本地角色可以通过带 `SubmitNodeCollector` 的入口参与 [Iris 实体、手部与阴影阶段](ysm-iris.md)。下表保留此前公开模型的回归数据。

## 光影下的分工

在同一台 RTX 3060 Laptop 上，测试用 [Iris、Sodium 和官方 Colorwheel 构建](minecraft-submission.md) 加载 Complementary Unbound r5.8.1。每一轮都从干净的独立服和客户端启动。只有客户端装光影相关模组。没有加任何强制宿主开关。每个可采样世界帧均确认光影开启且实际后端为 `colorwheel:indirect`。

| 场景 | 后端检查帧 | 同一遍内重复事件 | 观察 |
| --- | ---: | ---: | --- |
| DokiMobs | 573 | 0 | 567 个场景帧，4 个实体切换变体、变色、重载与还原。Eyelib 提交，ActorMesh 上传和绘制均为 0。另计 2,818 个阴影事件。 |
| SlashBlade | 459 | 0 | 第一和第三人称、切刀、32 个相对姿态、刀架、掉落和物品栏。3,859 次宿主回退，426 次闪光计数，另计 1,234 个阴影部件事件。单持刀阶段每遍各一把刀和一把鞘。 |
| 普通女仆 | 164 | 0 | 161 个场景帧，头部 61 和 Gecko 62 个样本，重载和移除通过。1,717 次宿主提交，另计 857 个阴影事件。 |

测量按主画面和 Iris 阴影阶段分别记录。把两遍混在一起会把正常投影误判为重复提交。检查实体、刀与刀鞘的事件和宿主计数，查看关键帧截图。没有逐像素验证每种光影、每件装备或全部角色。Colorwheel 在这些场景中负责常规 Flywheel 世界实例。该轮的三个模型均由宿主提交。

### 五个下游同装（1.0.7.4 验收）

双端放入 Flywheel-AIC、TaCZ-AIC、YSM-AIC、DokiMobs AIC、SlashBlade AIC、Touhou Little Maid AIC 和未修改的 Eyelib。客户端另装 PAL 1.3.1。服务端确认三附件 M4A1 取得目标、射击命中、弹药 10 → 9。三名女仆包括近战、携带刀鞘和持枪。打开背包给其中一名选 YSM，均有 23 帧有效握点。DokiMobs 在此场景同时加载，变体由单独的生物场景验证。

| 路径 | 普通女仆 | 刀身与刀鞘 | M4A1 方块枪身 |
| --- | --- | --- | --- |
| 无光影 | 1,069 次 GPU 提交，1,615 次绘制 | 819 次绘制，含 273 次发光 | 第三人称 271 次、掉落 272 次，首次宿主提交 1 次，共用 1 份网格 |
| Complementary | 2,037 次宿主提交 | 1,512 次宿主提交 | 1,009 次宿主提交 |
| Photon 1.4 | 1,865 次宿主提交 | 1,386 次宿主提交 | 921 次宿主提交 |

三轮的帧数和渲染遍数不同。上表只用于核对绘制权。Complementary 的 201 帧和 Photon 的 180 帧均检测到 `colorwheel:indirect`，YSM 仍使用 compute 和 SSBO，当时在合成后绘制。新版结果见 [YSM 光影验收](ysm-iris.md)。装备场景现检查已选 YSM 女仆在光影下实际到达实体与阴影阶段，另有[按观察者覆盖本地 YSM](protected-actors.md#女仆已有本地-ysm-时)的双客户端场景。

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

$maids = '../TouhouLittleMaid/verification'
& $run -Mode host -Sources "$maids/actors" -Mods $maid,$fw -HostProperty touhou_little_maid.aic.host
& $run -Sources "$maids/actors" -Mods $maid,$fw,$ysm
& $run -Sources "$maids/catalog" -Mods $maid,$fw
# $isolatedConfig 指向独立的 yes_steve_model 目录。仅放测试模型 custom/actor-local/ysm.json 和它引用的文件。
& $run -Sources "$maids/ownership" -Mods $maid,$fw,$ysm -SecondViewer -ViewerAConfig $isolatedConfig
& $run -Sources "$maids/equipment" -Mods $maid,$fw,$ysm,$blade,$tacz -Language zh_cn -Width 1280 -Height 720

# 只给客户端装光影。host 表示要求观测到宿主提交，这里不设置 HostProperty。
$shader = @{ Mode='host'; ClientMods=@($iris,$sodium,$colorwheel); ShaderPack=$pack }
& $run @shader -Sources $sources -Mods $eyelib,$doki,$fw
& $run @shader -Sources $sword -Mods $blade,$fw
& $run @shader -Sources "$maids/actors" -Mods $maid,$fw -Language zh_cn -Width 1280 -Height 720

$all = @($fw,$tacz,$ysm,$doki,$blade,$maid,$eyelib)
$old = $env:JDK_JAVA_OPTIONS
try {
    $env:JDK_JAVA_OPTIONS = "$old -Dtouhou_little_maid.offline=true -Dmaid.rifle=true"
    & $run -Sources "$maids/equipment" -Mods $all -ClientMods $pal
    $shader.ClientMods += $pal
    & $run @shader -Sources "$maids/equipment" -Mods $all
} finally {
    $env:JDK_JAVA_OPTIONS = $old
}
```

每轮输出目录中的 `ViewerA` 即对应的截图目录。其他装包与依赖检查见[安装说明](aic-install.md)。
