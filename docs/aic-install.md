# Flywheel-AIC 的 Minecraft 安装与分发

## 给整合包作者

在 Minecraft 26.1.2 的 NeoForge 客户端和专服各放一份 Flywheel-AIC。它同时提供 `flywheel` 和 `flywheel_aic`。模组列表有两个条目，磁盘上只应有一个后端 JAR。不要再放一份官方 Flywheel。若其他模组内置了 Flywheel，请核对启动时选中的容器和实际来源。仅凭 `flywheel` 可以被发现，无法保证所有附属或 Create 版本都能正常工作。

| 安装文件 | NeoForge ID | 安装位置 |
| --- | --- | --- |
| Flywheel-AIC | `flywheel`、`flywheel_aic` | 两端 |
| TaCZ Renovated AIC | `tacz`、`tacz_aic` | 使用枪械时两端安装 |
| YSM-AIC | `ysm_aic` | 使用模型时两端安装，与 `ysm`、`yes_steve_model` 互斥 |
| DokiMobs AIC | `dokimobs`、`dokimobs_aic` | 两端，另装上游 Eyelib |
| SlashBlade Resharped AIC | `slashblade_aic` | 两端，与 `slashblade` 互斥。官方 PAL 仅客户端可选 |
| Touhou Little Maid AIC | `touhou_little_maid_aic` | 两端，与 `touhou_little_maid` 互斥。可选 YSM-AIC 3.0.1 |
| Vanillin AIC | `vanillin`、`vanillin_aic` | 仅客户端可选 |

上游兼容 ID `flywheel` 仍为 `1.0.7`。扩展 ID `flywheel_aic` 为 `1.0.7.8`，最后一位记录 AIC 接口修订。安装多个下游时取其中最高的最低版本，各版本范围的上界均为 `1.1`（不含）。文件名只带上游版本，请核对模组列表里的扩展 ID。

| 下游 | 最低扩展版本 | 使用的接口 |
| --- | --- | --- |
| Vanillin | 1.0.7 | 客户端实例化 |
| TaCZ-AIC | 1.0.7.8 | [方块枪身逐部件光照和分页](minecraft-submission.md)，两个 ID 均要求此版本 |
| YSM-AIC | 1.0.7.8 | [角色库与外观](appearance-selection.md)、[Iris 实体和阴影](ysm-iris.md) |
| DokiMobs AIC | 1.0.7.7 | [世界实例和骨骼计算](world-actors.md)、[生物网格与姿态](actor-rendering.md)、[按观察者下发身体](protected-actors.md) |
| SlashBlade 和 Touhou Little Maid | 1.0.7.8 | 角色绘制和动画 UV、[单把刀和女仆外观](protected-actors.md) |

本表的五个资产模组是已接入 [BundledPanel](client-panels.md) 的本地版本。客户端共用一份可选的 GUI 运行库，缺少运行库时保留原生界面。专服不要装 GUI 运行库。未接入新界面的旧模组仍按各自声明的最低版本加载。

[玩家动作联动](player-animation.md)可在客户端安装官方 Player Animation Library。使用 Better Combat 时，请同时满足其双端依赖。Flywheel-AIC 不内置这些模组。

光影所用的 Iris、Sodium 和官方 Colorwheel 是客户端选件。[世界绘制接入范围](colorwheel-hosts.md)列出了可用的实体和材质。专服加载通用资产服务、数据库、编译器和网络协议。不要在专服启动渲染器。独立的桌面库继续按[桌面模块说明](../standalone/MODULES.md)构建。

## 给下游开发者

在开发环境用 `compileOnly` 加独立运行时依赖，测试环境若启用 FML 也要加载同一产物。禁止 shade、Jar-in-Jar、复制后端类和独立再打一次 Flywheel。使用分离的渲染源集或客户端入口隔离客户端依赖。在每个使用后端的下游声明硬依赖。例如两端使用的模组在 `neoforge.mods.toml` 中写入以下内容，把 `my_mod` 换成自己的 ID。

```toml
[[dependencies.my_mod]]
modId = "flywheel_aic"
type = "required"
versionRange = "[1.0.7.8,1.1)"
ordering = "AFTER"
side = "BOTH"
```

保留原 API 的下游可以在同一个文件内增加扩展 ID，并指定唯一的注册入口。破坏原公共契约的下游使用独立 ID。资产键、网络通道、命令和存档无需跟着更名。YSM 继续使用 `ysm:avatar` 和 `ysm:active`。Vanillin 的 Fabric 变体仅使用客户端 `provides` 别名，本文的 FML 验收只适用于 NeoForge。

### 验证

在仓库根目录使用 PowerShell 7.4 及 Java 25。以下变量均为各自构建的绝对路径。`$previous` 是仍只提供 `flywheel_aic 1.0.7.7` 的上一版后端，没有此文件时省略 `-PreviousBackendJar`。`$official` 是没有 AIC 改动的同版本官方 Flywheel。测试目录位于被忽略的开发运行目录。

```powershell
$checks = "./neoforge/src/verification/distribution"
& "$checks/audit.ps1" -Backend $fw -Downstream $tacz,$ysm,$vanillin,$doki,$blade,$maid
& "$checks/load.ps1" -UpstreamJar $official -YsmJar $ysm -TaCZJar $tacz
& "$checks/load.ps1" -UpstreamJar $official -YsmJar $ysm -TaCZJar $tacz -AdditionalHosts $doki,$blade,$maid -Libraries $eyelib -PreviousBackendJar $previous
java "$checks/HostAbi.java" $cleanDoki $doki
java "$checks/HostAbi.java" $cleanTaCZ $tacz com/tacz/guns/api/
java "$checks/HostAbi.java" $cleanTaCZ $tacz
```

`audit.ps1` 检查依赖、ID、嵌套归档和常见的复制类路径。它不能证明任意重命名的字节码来源。`load.ps1` 从实际 mods 文件加载后端和所选下游，并用一个单独的测试模组检查同文件容器、启动次数、客户端标题页和专服就绪。每端各测五种拒绝情形，包括缺后端、只有官方 Flywheel、只有旧版扩展 ID，以及两个旧 YSM 标识各自存在。旧扩展用官方包配合只声明 `flywheel_aic` 1.0.7 的空模组模拟。旧模型模组标识用临时空模组声明。加入拔刀剑和女仆后，每端另测与旧 ID 互斥。指定上一版后端时，检查需要新扩展的下游因版本过旧而拒绝启动。TaCZ 两个 ID 都要求 1.0.7.8，上版 DokiMobs 使用的最低版本仍为 1.0.7.7。六个独立文件提供九个 AIC 相关 ID，另装原版 Eyelib。接口检查只对比同版可见类和成员签名，游戏行为还需要[会话与绘制验收](session-skins.md)。
