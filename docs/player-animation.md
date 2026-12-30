# 26.1.2 玩家动作

## 分工

- YSM-AIC 和 TaCZ-AIC 都需要独立的 Flywheel-AIC。安装方式见[客户端和专服](aic-install.md)。[Player Animation Library 1.3.1](https://modrinth.com/mod/player-animation-library/version/akwsPdPB)（PAL）为客户端可选项。若启用 [Better Combat 3.2.2](https://modrinth.com/mod/better-combat/version/YPa9bdAg)，按它自己的要求在两端安装同版 Better Combat、PAL 和 Cloth Config。本轮采用 Cloth Config 26.1.170。
- 枪械持握、瞄准、射击、换弹由 TaCZ 选择下身循环、上身循环、上身单次动作和旋转调整四层。Better Combat 负责攻击与双持切换。PAL 在玩家模型的 `setupAnim` 阶段合成最终局部姿态。挂机、待机和暂停仍沿用宿主时钟。
- YSM 在同一个 `setupAnim` 返回后复制头、躯干与四肢。快照属于这一名玩家，不保留共享的 `ModelPart` 或 PAL 控制器。保留 PAL 已在 `PoseStack` 上施加的根变换。手臂挂在躯干下的 YSM 模型先抵消宿主躯干的影响，避免二次转身。附加动作、定位点和物理沿用原路径。无 PAL 或控制器不活跃时沿用 YSM 的常规移动和宿主手臂姿态。
- CPU 只转写姿态。Flywheel 负责逐级矩阵、可用的物理约束、法线和蒙皮。动作输入不取回 GPU 调色板。每实例每帧只解算一次。首次收到非单位缩放后沿用支持缩放的输入缓冲，避免每次淡入淡出时切换求解器。局部 TRS 对“旋转的子骨骼叠在非均匀缩放的父骨骼下”使用逐轴近似，不能精确表达任意剪切矩阵。
- 第一人称持枪由 TaCZ 管枪身、镜片和配件。它通过 Flywheel 的 `ArmSubmission` 请求单臂。YSM 确认实际提交成功后 TaCZ 跳过对应的原版手臂。PAL 的第一人称专用通道保留 PAL 的可见性选择，禁止替换成完整 YSM 身体。这里不承诺把 PAL 专用通道内的武器和全部手臂几何换成 YSM。
- 授权数据和动作数据各自独立。客户端可以收到玩家动作，同时只看见自己有权使用的模型。下发、撤权和清理规则见[外观选择](appearance-selection.md)。

## 如何复测

使用 Java 25 和 NeoForge 26.1.2.126，准备独立后端、TaCZ-AIC、YSM-AIC 和有权使用的测试资产。命令中的 `$ta`、`$ys` 为配套下游 JAR。以下示例使用本机的 Mare-io 测试件。角色格式为 FWY2，含双臂、`RightEar` 动作和 3 个弹簧。远端使用含手枪第三人称配置的 `fwprobe:gear` 主机枪包与单件 FWS2。不要把测试件预装进两个客户端。探针只在独立验证源集中启用。

```powershell
$run = './neoforge/src/verification/protected/run.ps1'
$base = @{ Actions=$true; LocalStore='SQLite'; TaCZJar=$ta; YsmJar=$ys }
$self = @{ Asset=$avatar }
$other = @{ Combined=$true; HostPack=$gear; Asset=$gunSkin; AvatarAsset=$avatar }
$withPal = @{ PalJar=$pal }
$combat = @{ PalJar=$pal; BetterCombatJar=$bc; ClothJar=$cloth }
& $run @base @self
& $run @base @other
& $run @base @self @withPal
& $run @base @other @withPal
& $run @base @self @combat
& $run @base @other @combat
```

每轮用新专服和两个新客户端。只授权 A。本人场景由 A 持 Glock 17，远端场景由 B 持独立实例的测试枪，A 观察 B。验证服务端弹量、控制器真实片段、模型局部变换、GPU 调色板有效性、第一人称绘制权及重复绘制。带 Better Combat 时在换弹后选中铁剑和副手钻石剑，连续攻击并切入第一人称，再恢复原物品。复测角色和枪分开撤权、断连释放、客户端 SQLite 库及 JFR 文件写入。采样数量随帧率变化，不能用于比较帧率。此处仅验收姿态接入及绘制权，未测打击伤害、所有武器和其他视角模组。

## 26.1.2 客户端实测

2026-12-30（本机时间），检测到的动作及有效帧数如下。分母是开火和换弹阶段成功绘制的角色身体帧，分子是其中启用了 PAL 姿态的帧。每一帧都检查骨骼输入、GPU 调色板与实际绘制帧号。

| 客户端组合 | A 操作自己 | A 观察 B | 切双剑后两臂的最大角差（左 / 右） |
| --- | ---: | ---: | --- |
| 不装 PAL | 0 / 150 | 0 / 150 | 未使用双剑 |
| 只装 PAL | 144 / 144 | 148 / 148 | 未使用双剑 |
| PAL 与 Better Combat | 149 / 149 | 149 / 149 | 本机 108° / 131°，远端 107° / 144° |

- 官方 PAL 单独测试时仅装在客户端。TaCZ 四层中实际观察到下半身持枪、上身持枪与瞄准、单次瞄准开火与换弹。旋转层播放 `empty`，未把它当成非零的旋转。各组均由服务端确认弹量从 5 变到 4 再到 17。
- Better Combat 双方安装 PAL、Better Combat 和 Cloth Config。双剑的角度是局部输入四元数相对该阶段首次有效姿态的最大差值。双向观察均出现正向和镜像片段。本人和旁观场景分别记录 110 和 193 帧有效双剑姿态。B 实际挥动了主手铁剑与副手钻石剑。两轮各 87 次第一人称专用通道中，整身替换均为 0。换回初始物品后核对 16 tick。
- 本人角色两只手都完成 TaCZ 单臂提交，逐帧检查同侧无重复。远端持枪者 B 没有 YSM 模型，保持原有手臂。模型的 3 个弹簧仍在，耳部自带局部动作峰值约 12°。测试没有回读发丝或裙摆的物理解算结果。
- 本人场景 4 个阶段，A 累计收 208,904 B。旁观场景 8 个阶段，A 累计收 508,458 B。均按模型载荷计算。六轮 B 全程 0 B。检查覆盖撤权、重新下发、释放、两端 JFR 写入、目录内容与本地索引。只证明本次对照场景，无法防止客户端自行抓取内存。

### 1.0.7.4 配套回归

使用 TaCZ 1.2.0 R1-hotfix、YSM-AIC 3.0.1、官方 PAL 和 Better Combat 重跑双客户端 SQLite 场景。A 操作自己时 149 / 149 帧采用 PAL 姿态，A 观察 B 时为 150 / 150，六个部位均有有效输入。双剑阶段分别有 113、194 帧双手姿态。两轮各核对 84 次第一人称通道，整身替换均为零。A 的 YSM 手臂成功提交 80 次，B 没有 YSM 身体，替换手臂次数为零。两轮均由服务端确认开火和换弹。

A 分别收到 208,904 B 和 508,458 B 模型载荷。两个场景的 B 都为零。两轮各自通过客户端目录、SQLite 和 JFR 写入检查。上述手臂计数包含实际游戏动作，独立的[手部性能对照](minecraft-submission.md)只测测试枪身的绘制提交。

## Epic Fight 可行性

2026-12-30（本机时间）核对 [Modrinth 发行列表](https://modrinth.com/mod/epic-fight/versions)、[上游分支](https://github.com/Antikythera-Studios/epicfight/branches)与[新分支版本表](https://github.com/Antikythera-Studios/epicfight/blob/52930fca4def2d188124cd71dc99ca151ed4d85b/gradle/libs.versions.toml)。未找到目标 26.1.2 可安装版。新版工程声明 Minecraft 26.2、NeoForge 26.2.0.59。下列是待验证的映射设计，未宣称可用。

[旧版 HumanoidArmature](https://github.com/Antikythera-Studios/epicfight/blob/7984532fda61ad16499daf9537c937e1364bf667/src/main/java/yesman/epicfight/model/armature/HumanoidArmature.java)把躯干与胸、肩与前臂、手与工具分开。只取六个玩家部件会丢失弯肘、屈膝和武器位置。若将来有相应版本，优先按下表接入目标版本公开的求值结果。

| 来源 | YSM 接入点 | 需要单独检查 |
| --- | --- | --- |
| 已求值的根与位移 | 玩家世界变换 | 根运动交由玩法端，渲染只保留一次。核对翻滚、击退和暂停 |
| 胸、肩、上臂与前臂 | 胸、上臂、肘和手对应的局部骨骼 | 按绑定姿态、单位和局部轴换算。没有肘部的简化模型合并链段 |
| 大腿、小腿及脚 | 对应左右腿链 | 核对屈膝方向、脚底接触和上下半身混合 |
| 武器插槽 | 左右手定位点与物品变换 | 单独核对换手、刀鞘、持枪、第一人称及原层抑制 |

先确认目标版本的动画所有权和求值时点，再为完整骨架提供一次性的骨名映射与每帧局部数据。若上游只公开最终绘制回调，暂缓接入。旧版渲染事件不列入兼容面。
