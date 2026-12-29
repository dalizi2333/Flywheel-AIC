# 会话皮肤与展示接口

本分支的 NeoForge 26.1.2 实验。协商可选的下行通道 `flywheel:skin_v1`、`flywheel:skin_model_v1`、`flywheel:skin_ref_v1` 和上行失败回执 `flywheel:skin_rejected_v1`，版本均为 `1`。原有两种下行消息的编码保持不变。客户端渲染入口仍限定在客户端，服务端只需注册传输。没有安装本实验的对端可继续使用已有路径。调用方在服务端完成外观授权和受众选择。每位接收者各自持有一套覆盖，不会自动广播给旁观者。

## 下发与撤销

服务端在玩家已进入 play 阶段后，从服务端线程调用下列接口。像素为按行排列的 ARGB8，数组在构造时复制。示例中的 `player` 为目标 `ServerPlayer`，`base` 和 `icon` 为预先准备的 `SkinPixels`，`version` 是该连接中该目标的单调递增正整数。

```java
import dev.engine_room.flywheel.api.skin.SkinUpdate;
import net.minecraft.resources.Identifier;

var adapter = Identifier.fromNamespaceAndPath("tacz", "display");
var target = Identifier.fromNamespaceAndPath("fwprobe", "gear");
boolean sent = new SkinUpdate(adapter, target, version, base, icon).sendTo(player);
// Later, revoke the override with a higher revision.
new SkinUpdate(adapter, target, version + 1, null, null).sendTo(player);
```

`sendTo` 返回 false 表示对端没有协商通道。true 只表示发出。适配器是否安装、用户是否选择当前皮肤及 GPU 上传是否成功，均不由服务端回执确认。实际运行不传远端文件名、目录、着色器、脚本、动画或任意模型解析指令。`SkinUpdate` 路径保留本地几何。版本和字段约束见 [SkinUpdate](../neoforge/src/api/java/dev/engine_room/flywheel/api/skin/SkinUpdate.java)。

| 接收端 | 目标 | 外观与生命周期 |
| --- | --- | --- |
| `tacz:display` | TaCZ 内容 ID 或 `flywheel:instance/<uuid>` | 基础色用于第一人称、地面和第三人称主手。可选图标用于 GUI，缺省使用基础色。整套安装后切换图集身份，删除时恢复原有贴图。 |
| `ysm:avatar` | `ysm:active` | 对当前本地模板提供同尺寸 RGB，沿用原透明覆盖和材质分类。全身、双臂与会话预览共享贴图。手动切换到不同模板时丢弃覆盖。 |

## 可选几何通道

[独立服务与进服演示](../tools/skin-service/README.md)使用 `SkinModelUpdate`。TaCZ 可在第一人称、地面和第三人称主手合批时换网格，并独立切换图标。完整模型、模型引用和材质更新共享同一目标的版本号和队列。高版本普通贴图更新会撤下模型，高版本空贴图更新恢复本地外观。服务端授权后再异步取件，发包前须在服务器线程重查玩家、当前选择版本及授权。禁止在 tick 或渲染线程阻塞等候服务。

```java
// One LocalSkinLibrary for the server lifetime. Close on shutdown.
library.load(trustedDigest).thenAcceptAsync(asset -> {
    if (server.getPlayerList().getPlayer(id) != player || !stillAuthorized.getAsBoolean()) return;
    new SkinModelUpdate(adapter, target, version, asset).sendTo(player);
}, server).exceptionally(error -> {
    logger.warn("Could not publish skin", error);
    return null;
});
```

[SkinAsset](../standalone/api/src/main/java/dev/engine_room/flywheel/api/skin/SkinAsset.java) 的物品格式为大端 FWS1 或 FWS2，最多 180,224 字节。魔数后依次是 16×16 ARGB8 调色板、32×32 ARGB8 图标及一个字节的部件数。1 到 32 个部件逐个写入单字节名长、1 到 64 字节的唯一 ASCII 名、无符号 16 位四边形数和连续四边形。每顶点为三个有符号 16 位部件局部坐标和两个归一化无符号 16 位 UV，坐标单位 1/1024 方块，各轴范围 ±2 方块。总上限 4,096 个四边形。

TaCZ 在完整匹配已烘焙的部件名和现有材质条件时，按本地矩阵顺序创建常驻网格。手部与世界使用独立缓存，世界替换网格随宿主光照档位的批次一起淘汰。首绘仍有客户端解码顶点、构造和上传成本。重载时失效重建，撤销或退出释放。物品沿用宿主的挂点、动作和物理。

### FWS2 物品材质

FWS2 把开头四字节写成 ASCII `FWS2`，在最后一个部件之后追加两幅 16×16 原始 ARGB8 像素。两张图各 1,024 字节，与枪身调色板共用 UV。按行写入，通道保持线性数值。缺图、截断或多余尾部都拒收。额外 2,048 字节计入原有包长和完整摘要，已解码及上传的各一份也计入预算。图标单独取色。

| 顺序 | [LabPBR](https://shaderlabs.org/wiki/LabPBR_Material_Standard) 语义 |
| --- | --- |
| `_n` | R、G 为切线空间法线 XY，B 为环境遮蔽，A 为高度 |
| `_s` | R 为感知平滑度，G 为介质 F0 或金属编号，B 为孔隙或次表面参数，A 为自发光 |

先升级共享库的所有读取端，再发布 FWS2。客户端在登录时通过 [SkinItemMaterialReady](../neoforge/src/api/java/dev/engine_room/flywheel/api/skin/SkinItemMaterialReady.java) 一次性声明能整组安装材质的适配器。服务端另行复核授权和可见性。能力不足时停止下发该摘要，撤下此前安装的外观，继续显示宿主。FWS1 可以照常发送。直接调用 `SkinModelUpdate.sendTo` 也会核对能力，返回 `false` 时不能记作已发送。

TaCZ 用 [SkinTextures.installItem](../neoforge/src/api/java/dev/engine_room/flywheel/api/skin/SkinTextures.java) 一起安装底色、图标和两张材质图。Iris 使用会话贴图时直接借用已经上传的两张图，最后一个绑定离开时先解除关联再释放贴图。不开光影时枪身使用底色，光影包自行决定如何使用法线和材质。图标保持平面绘制，附魔闪光使用宿主深度测试。参见 [S3 复测](s3-acceptance.md)。

## 同一连接复用模型

内置 PostgreSQL 服务按目标独立复查授权和可见性。在同一连接、同一适配器内，首个目标收到完整模型，后续使用相同内容的目标可以收到 [SkinModelReference](../neoforge/src/api/java/dev/engine_room/flywheel/api/skin/SkinModelReference.java)。引用包含适配器、目标、版本号和 32 字节 SHA-256 摘要。两端必须同时支持引用和失败回执，缺少任一通道时沿用完整包。直接调用 `SkinModelUpdate.sendTo` 仍会发送完整模型。

- 客户端只查找本次连接已经接收、仍有目标获准使用的同摘要模型。它可以在首个目标的 GPU 上传前解析后续引用。更新、撤销和过期消息均按每个目标自己的版本处理。撤销最先收到完整模型的目标不会影响其他仍持有该模型的目标。
- 最后一项撤销时立即停止接受该摘要的引用，已安装的资源在帧边界释放。重新授权、重新连接或切换服务器，首个目标需重新接收完整模型。
- 引用缺失时，客户端清除该目标的旧覆盖并报告失败。服务端重查授权与可见性，使用更高版本补发完整模型。回执不能选择其他玩家或资产。摘要仅用于查找内容，授权由服务端决定。
- [双客户端测试](flywheel-aic-postgres.md#同一模型的多目标下发)分别记录完整模型、摘要引用和撤权消息，按解码器实际读取的字节统计模型与引用开销。

## 帧边界和成本

- [ClientSkins](../neoforge/src/api/java/dev/engine_room/flywheel/api/skin/ClientSkins.java) 只接纳当前连接、已注册适配器的更新。相同目标只保留最新待处理版本。撤销保留高水位，退出清空。[RevisionQueue](../common/src/api/java/dev/engine_room/flywheel/api/skin/RevisionQueue.java) 为每个已接收的 `(适配器, 目标)` 保存最高版本号。记录不占安装名额，内存随本次连接见过的不同目标数增长。服务端应复用稳定的目标 ID。
- 安装队列最多暂存 512 项（四个数据库页），同时受 16 MiB 载荷预算约束。计费包括模型编码和已解码像素。多个待安装目标共享同一模型对象时只计算一次载荷，每个目标仍占一项。合并同一目标的更新时仅替换其费用并保留原排队位置。每帧开始最多安装两项，加载遮罩期间暂停安装。撤权立即取消旧任务，在下一帧优先释放已安装的绑定，释放不消耗安装名额。
- [SkinResidency](../common/src/api/java/dev/engine_room/flywheel/api/skin/SkinResidency.java) 按连接、适配器和完整模型的 SHA-256 复用活动模型。默认预算 64 MiB，每目标预留 1 KiB，另计模型编码、解码像素和上传贴图的估算字节。纯材质按目标计费。配套 TaCZ 对同一模型和同一宿主批次共享顶点缓冲，手部与世界分开。替换顶点缓冲合计上限 128 MiB，超出时本次绘制沿用宿主，下次可重试。预算不含姿态缓冲、上传临时副本、原版图集和驱动开销。
- 安装排队或驻留超预算时，客户端放弃该版本、撤回该目标的旧覆盖并保留版本记录。安装回调抛异常也会回退。在双方协商失败回执时，客户端只回传适配器、目标和本次下发版本。内置 [PostgreSQL 桥接](flywheel-aic-postgres.md#批量安装与超预算重试) 处理重试。直接调用 `sendTo` 的其他发送方及旧服务器仍需自行节流和处理失败。
- 每图最大 256 × 256，原始像素最多 256 KiB，一包最多两图。服务端应在外观发生变化时发送，避免每帧重复发送。模型可按摘要复用，纯材质更新仍按目标传输。游戏会话层没有增量补丁、应用层压缩、签名或跨连接磁盘缓存。接收端不写资源包，不触发整包重载。
- [SkinTextures](../neoforge/src/api/java/dev/engine_room/flywheel/api/skin/SkinTextures.java) 复用同一模型的调色板和图标，更新时先准备新图，旧图在最后一个引用释放时关闭并归还命名槽位。GUI 身份按目标和安装独立更新，原版管理图集槽的物理回收。手部缓存按局部几何复用，不因纯颜色替换重烘。光照档、材质格式和资源重载仍可使网格失效。
- [HandTarget](../common/src/api/java/dev/engine_room/flywheel/api/skin/HandTarget.java) 借用当前主目标、深度和尺寸，遇目标重定向时拒绝。YSM 使用宿主挥动矩阵，在成功画完指定侧手臂后才取消事件。TaCZ 在手部 flush 前核对纹理、顺序、可见性及目标，按完整组绘制或由 TML 分段。两边保留原有动画所有权。
- [PreviewSurface](../common/src/api/java/dev/engine_room/flywheel/api/skin/PreviewSurface.java) 为单张活动卡片持有颜色与深度目标。GUI 合成时直接采样纹理。两张 256 × 320 卡片按 RGBA8 和 32 位深度估算约 1.25 MiB，不含透明临时缓冲、驱动及姿态存储。[PreviewTimeline](../common/src/api/java/dev/engine_room/flywheel/api/skin/PreviewTimeline.java) 提供入场、悬停、焦点插值与独立时钟，交互上限 30 Hz，空闲上限 12 Hz。未到采样时刻只复用颜色结果。
- GUI 提取先于帧首的换肤处理。卡片调用 `blit` 后，当前帧的绘制列表仍持有颜色视图。此时撤权会立即清空卡片颜色和深度，关闭独立姿态，并在 `GameRenderer.render` 返回时释放已借出的目标。没有待绘制命令时直接销毁。这个等待仅保护空白的离屏目标，不延长模型或材质的授权时间。
- 这条链路没有新增 YSM Native 往返、常驻 mmap 或逐顶点 JNI。TML 直接提供最终部件矩阵，YSM 每张更新的卡片独立调用姿态求解和绘制。同一卡片的物理历史只在采样时推进。不同卡片尚未批量调度。生产路径不读回 GPU 姿态或图像，测试端会回读校验。OpenGL 调用仍有驱动及语言边界成本。

## 共享 PostgreSQL 资产库

[Flywheel-AIC 随服资产服务](asset-database.md)默认从本地 SQLite 读取授权。专服也能连接 [PostgreSQL](flywheel-aic-postgres.md)。两种后端都在 Java 后台线程按服组和观察者查询绑定与授权，连接内下发序号独立于持久版本。

## 模组决定逐实体外观

[EntitySkins](entity-skins.md) 单独处理已经在客户端安装的外观。接入模组可指定统一外观 ID，也可为同一实体按观察者选择。Flywheel 在开始跟踪时同步，允许定向刷新。清除规则后所有跟踪者回退。该路径不走玩家会话队列，也不查询 PostgreSQL。

## 后续约束

规模化部署仍需要服务端带宽预算、跨区域撤销时效和模型格式兼容验证。默认按接收者和本地内容 ID 绑定。[逐物品模式](flywheel-aic-postgres.md#同款枪的逐实例授权)按观察者和实例 ID 查询。本人背包、跟踪中的掉落物及公开手持物共享同一实例目标。[专服验证](flywheel-aic-postgres.md#地面与第三人称验收)覆盖同款双枪、GUI、换槽、地面与第三人称主手、收回背包、转手和定向撤权。[跟踪和重连测试](flywheel-aic-postgres.md#离开跟踪范围返回与重连)另验证了观察者失去跟踪时的释放、恢复跟踪与换连接时的重新下发。设 `FW_ITEM_OBSERVERS=false` 可仅按持有者查询。

[双服测试](flywheel-aic-postgres.md#跨服重连与两把枪同时授权)在不重启客户端的情况下切换两台共用 PostgreSQL 的专服。观察者同时装载两把同款枪的不同外观，撤销其中一项保留另一项。退出旧连接时清空版本记录，新服的更新可从较低版本号重新开始。各服分别构造相同物品 UUID 的场景。

实体选择已通过本机专服双客户端验收，覆盖定向撤销、重新跟踪、重连和全局清除。[Mare-io 双客户端测试](flywheel-aic-postgres.md#专服双客户端验收)已覆盖模型字节按接收者授权下发、撤权释放、两种授权状态下的重连和客户端存储检查。正式冻结接口前另验不同拓扑、透明覆盖变化及光影重定向。
