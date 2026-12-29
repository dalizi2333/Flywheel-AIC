<!-- SPDX-License-Identifier: MIT -->

# S3 物品、预览和光影验收

2026-12-29，Minecraft 26.1.2，NeoForge 26.1.2.126，Java 25，Windows，GeForce RTX 3060 Laptop GPU。本次覆盖 Flywheel-AIC、配套 TaCZ 和 YSM。使用独立游戏目录、回环专服与一次性 PostgreSQL 实例。下文记录功能结果和复测条件，帧数来自同步读回开启的探针，不能换算成帧率。

后续[双服联合复测](item-handoff.md#光影角色和授权交接)在同一画面同时验证枪身、会话角色和光影合成。它还覆盖玩家携带唯一物品跨服、回到原服与两个客户端的 SQLite 文件检查。

## 同一把枪在两端的显示

A 和 B 都只装公开的 264 顶点齿轮枪和附件。A 持有两把同型号的枪，服务端只允许 A 看见其中一把的 Mare-io 外观。标记绑定在物品上，收件人取决于观察者的授权。B 可以捡起、装备和改装这把枪。

- **手持、地面和他人主手。** [交接探针](../neoforge/src/protectedProbe/java/dev/engine_room/flywheel/protectedprobe/IrisTransferCheck.java)逐帧检查模型版本、实际顶点范围和可见样本。A 在交接期间始终有 5,784 顶点授权枪身通过深度测试，未再收包。B 只提交宿主。两端都从包含完整枪身的稳定帧开始计数。不同端的画面不要求逐帧同步。
- **动态拆装。** [改装检查](../neoforge/src/protectedProbe/java/dev/engine_room/flywheel/protectedprobe/RefitCheck.java)让 B 打开真实菜单、卸握把、把枪口换成制退器、装回握把、卸制退器、装回原枪口并关闭。两端各七个检查点，每点连续五帧核对挂点与部件。枪口从 48 顶点变为 24 顶点。枪身版本和上传次数不变。24 顶点的半透明镜片属于宿主枪，保留在实心批次之后。
- **四倍镜。** [开镜检查](../neoforge/src/protectedProbe/java/dev/engine_room/flywheel/protectedprobe/OpticCheck.java)让 A 用菜单换上公开的四倍镜并瞄准，再换回原瞄具。第二次 A 用普通枪看 B 持有的标记枪。两个视野均检查独立网格，Iris 下窄视野也要提交完整三个骨骼区间。每段连续五帧，合成通过的样本数须等于两张深度图之差确定的开孔面积。准星刻意超出开孔，比较绘制前后颜色，要求孔内有变化、孔外零变化。
- **图集。** [HUD 检查](../neoforge/src/protectedProbe/java/dev/engine_room/flywheel/protectedprobe/AtlasCheck.java)在真实 GUI 中同屏提交普通与附魔副本，不修改库存。A 有授权时为四个图标键，撤权后为两个。B 始终为两个。B 再亮枪、A 再获授权时，A 的静态替换图标各重绘一次，随后五帧为零。授权状态下每六帧有 12 次闪光提交，共 8,322 个通过深度测试的样本。仅有宿主时为 6 次、6,144 个样本。热栏保留平面图标，附魔图标使用原版等深闪光，未增加 TaCZ 三维枪身的闪光材质。

| A 的配置 | 自持四倍镜开孔 / 准星变色像素 | 看 B 开孔 / 准星变色像素 | 交接观察帧 | A 空白 / 回退 | B 换手未画枪 |
| --- | ---: | ---: | ---: | ---: | ---: |
| 无 Iris | 34,969 / 791 | 30,394 / 208 | 仅检查稳定阶段 | — | — |
| Complementary Unbound r5.8.1 | 34,782 / 711 | 33,672 / 667 | 1,106 | 0 / 0 | 13 |
| Photon v1.4 | 34,225 / 751 | 34,225 / 715 | 1,104 | 0 / 0 | 13 |

表中镜内数字取每段最后一帧，受瞄准姿态影响。B 一直使用无光影路径，收起和举起原枪的过渡有未绘制枪身的帧。每轮另有收枪、亮枪、撤权和重新授权。A 共收 3 份 65,034 字节的模型及 2 次清除，B 收到 0 份、0 字节。每轮均检查 24 次客户端目录和 2 份 JFR 写入记录，未发现受测资产。此结论仅涵盖测试进程、目录和可观测写入，不能约束改造过的客户端。

## 材质、工作台与角色

[FWS2](session-skins.md#fws2-物品材质)在 FWS1 的基础上增加一对 16×16 的 [LabPBR](https://shaderlabs.org/wiki/LabPBR_Material_Standard) 图，增加 2,048 字节。沿用 180,224 字节、4,096 四边形的上限。普通渲染按底色显示。两个光影包中，[材质检查](../neoforge/src/protectedProbe/java/dev/engine_room/flywheel/protectedprobe/MaterialCheck.java)从 GPU 读回的两张图各 256 个像素与服务端资产逐通道相符，手持、落地、第三人称主手和镜内绘制程序实际绑定了这对纹理。最终光泽、金属和发光效果由光影包决定，不以成片色值一致为验收条件。

相同资产每个活动副本增加 2,048 字节编码、2,048 字节解码像素与约 2,048 字节基础纹理存储。常驻计费增加 6,144 字节，未计驱动及对象开销。每次绘制沿用已有 UV 和骨骼范围，材质图随绑定安装。四倍镜开启的额外开销包括窄视角的第二次世界渲染。逐像素读回、样本查询与写入审计只用于开发验收。

Iris 借用已上传的纹理，缓存查询命中时不会再把底色排进下一帧的延迟加载队列。最后一个绑定撤销时先解除对应关系，再释放材质。调试纹理导出未写出底色、图标、法线或材质图。新客户端可继续使用 62,986 字节的 FWS1。相同的改装、开镜和交接流程下，A 用 Complementary 连续检查 1,112 帧，空白和回退均为零。三次下发共 188,958 字节，B 收到零份。在旧 TaCZ 对照中，额外授予 B 同一份 FWS2 的权限，B 未声明材质能力，服务端仍发送 0 份。部署顺序和能力协商见[会话协议](session-skins.md)。

[共用材质检查](../neoforge/src/protectedProbe/java/dev/engine_room/flywheel/protectedprobe/BurstCheck.java)让同一观察者的 24 把库存枪引用同一份 FWS2。首轮实收 1 份完整消息（65,106 字节）和 23 个引用（每个 101 字节），合计 67,429 字节。若逐把发送完整消息则为 1,562,544 字节。此处统计压缩前的编码，不含外层协议。撤去 23 把枪的授权后，最后一把仍使用原来的法线、材质图和手部、世界两套缓冲。新增一把只增加一次引用。清除最后的绑定后，两张材质图和两套缓冲都已释放。A 的新进程重新接收一份模型和一个引用，恢复两把枪，退出时再次释放。

联合测试同时使用 104,452 字节的 FWY2 角色和 65,034 字节的 FWS2 枪身。A 在工作台、第一人称和 B 的第三人称之间切换。真实工作台共四次开关，临时配方与三种本地材质仅由测试探针注入。8 次授权网格绘制使用 3 个缓冲，缩放复用，资源重载释放旧缓冲且保留授权，提取后撤权时只提交宿主。两类资产分别撤权和恢复，B 离开跟踪范围后返回。A 收到 6 份模型、508,458 字节、4 次清除，B 仍为零。20 次双资产目录检查和两份写入审计通过。[YSM 选择器复测](flywheel-aic-postgres.md#混合版本与预览复测)另行核对入场、独立动作、返回手部和世界、窗口内撤权及当帧释放。另一次新旧 YSM 对照中，选择器入场检查覆盖 19 次绘制，返回后各检查 4 次手臂和身体。界面打开时撤权，预览变为全透明，颜色和深度视图当帧释放。此轮没有更改 YSM 接口。

本页八组专服复测合计通过 180 次客户端目录扫描和 18 份 JFR 写入审计。所有组的 B 均收到零字节的测试资产，其中两组故意给旧版 B 授权，单独验证能力协商。目录检查会复用未变化文件的摘要。

## 复测专服和两个客户端

使用 PowerShell 7.4 或更新版本，从仓库根目录运行。构建含 PostgreSQL 驱动的 Flywheel，用配套的 [TaCZ 分支](https://github.com/dalizi2333/TaCZ_Renovated/tree/codex/26.1.2-flywheel)和 [YSM 分支](https://github.com/dalizi2333/YesSteveModel/tree/codex/26.1.2-gpu-vertices)的 26.1.2 JAR。TaCZ 本机复测使用 ModDevGradle 2.0.141 与 NeoForge 26.1.2.126 的缓存，不改其发行版本属性。准备 Node.js、独立的 PostgreSQL 17 工具目录及本机游戏运行环境。不要设置正式数据库的环境变量。[运行器](../neoforge/src/verification/protected/run.ps1)在隔离目录内起服并连接，测试完成会关闭进程。

```powershell
./gradlew.bat :flywheel-neoforge:jar
node ../TaCZ_Renovated/src/probe/make-gear.mjs 1 build/fixture
node tools/skin-service/make-mare.mjs build/fixture/mare.fwskin --pbr
node tools/skin-service/make-mare.mjs build/fixture/legacy.fwskin
$test = './neoforge/src/verification/protected/run.ps1'
$shared = @{
    TaCZJar = './build/fixture/tacz.jar'
    PgBin = 'C:/PostgreSQL/17/bin'
}
$gun = @{
    Asset = './build/fixture/mare.fwskin'
    HostPack = './build/fixture/tacz/fwprobe'
}
$steps = @{ Instances = $true; Observers = $true; Parts = $true; Refit = $true; Optics = $true }
& $test @shared @gun @steps
& $test @shared @gun @steps -IrisFixture build/complementary -RequirePbrSamplers
& $test @shared @gun @steps -IrisFixture build/photon -RequirePbrSamplers
& $test @shared @gun -Reuse
& $test @shared @gun -Instances -Observers -LegacyTaCZJar build/fixture/older-tacz.jar
& $test @shared @gun -Combined -Workbench -Parts -YsmJar build/fixture/ysm.jar `
    -AvatarAsset build/fixture/mare.fwavatar -IrisFixture build/complementary -RequirePbrSamplers
& $test @shared -Selector -YsmJar build/fixture/ysm.jar -Asset build/fixture/mare.fwavatar -LegacyYsmJar build/fixture/legacy-ysm.jar
$gun.Asset = './build/fixture/legacy.fwskin'
& $test @shared @gun @steps -IrisFixture build/complementary
```

示例中的 JAR、PostgreSQL 路径和 [FWY2](flywheel-aic-postgres.md) 需要自行指定。旧 TaCZ 使用尚未声明 FWS2 的版本。旧 YSM 使用只支持 FWY1 的版本。始终将原始齿轮目录传给 `-HostPack`，脚本在副本上生成两个枪口、握把、固定瞄具和四倍镜。开镜测试在 A 的隔离配置中启用独立画中画、每帧重绘和光影支持，使用切换瞄准。

每个光影目录的 `mods/` 只需 Iris 1.11.4 和 Sodium 0.9.2，`shaderpacks/` 中放一个光影 ZIP 及同名的 `.zip.txt` 配置。只会复制给 A。Complementary 使用 `RP_MODE=3`。Photon 使用 `NORMAL_MAPPING=true`、`SPECULAR_MAPPING=true`、`TEXTURE_FORMAT=TEXTURE_FORMAT_LAB`，各占一行。只对实际使用法线及材质采样器的包传入 `-RequirePbrSamplers`。

## 锁定的客户端组合

[兼容测试](../neoforge/src/verification/compatibility.ps1)按顺序运行 `:flywheel-neoforge:` 下的八个任务。脚本为每个客户端建立独立目录。用 `-ShaderFixture` 指向含 `mods/colorwheel-neoforge-1.3.2+mc26.1.2.jar` 和 `shaderpacks/ComplementaryUnbound_r5.8.1.zip` 的目录。其余依赖使用仓库的 Gradle 配置。

```powershell
./neoforge/src/verification/compatibility.ps1 -ShaderFixture neoforge/run/shaders
```

| 任务 | 验收内容 |
| --- | --- |
| `runTest`、`runTestCompat` | Mixin 审计、后端初始化及正常退出，本机为 `flywheel:indirect` |
| `runClientVanilla` | 不装以下兼容模组的对照 |
| `runClient` | Iris 1.11.4、Sodium 0.9.2 和 ImmediatelyFast 1.15.3，关闭光影 |
| `runClientShaders` | 加入 Colorwheel 1.3.2 和 Complementary，保留 GL 校验，验证双手交换后的 LabPBR 重放和手部 OIT |
| `runClientJei`、`runClientRei`、`runClientEmi` | 在基础兼容组合上分别加入 JEI 29.53.0.115、REI 26.1.819 和 EMI 1.1.26 快照，确认各自被加载 |

六个客户端各检查 5 个阶段，每段连续 8 帧。覆盖手部、地面、创造物品栏、换手与重载后的重复进入。对照物品的附魔走游戏原有闪光层，另一只手走 GPU。每个稳定帧验证静态图标重绘为零、附魔图标重绘一次及通过深度测试的闪光样本。这里只验证配方模组共存，未逐一操作它们所有的配方界面。

开发环境下，Iris 扩展程序可能在原始管线声明之外使用覆盖层与光照图。若尚未绑定，[兼容层](../neoforge/src/main/java/dev/engine_room/flywheel/impl/IrisSamplerDefaults.java)在 GL 校验前使用 Iris 自己的默认纹理。保留原管线要求和显式绑定。

本次没有负载测试、作者防伪几何对照或远端云数据库验收。后续的[双服实物交接](item-handoff.md#双服实物交接)单独验证了两份玩家库存跨服往返。
