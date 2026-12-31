# 已标记物品跨服转手

物品迁移由宿主负责。Flywheel 用随栈保存的公开 UUID 识别同一件物品。A 将物品转给 B，B 只能按目的服组中 B 自己的绑定和授权看到外观。A 的授权不随物品转移，转手也不注销 A 的授权。开启旁观模式后，仍能跟踪该物品的 A 可能继续看到自己的外观。

## 宿主接入

1. 发放时对单件、不可堆叠的物品调用一次 [`ItemSkinInstance.mark`](../neoforge/src/api/java/dev/engine_room/flywheel/api/skin/ItemSkinInstance.java)，在宿主的发放记录中保存 UUID。已有标记的物品移动时保留完整的持久化组件。用对应游戏版本和注册表的 `ItemStack.CODEC` 保存并还原物品即可。
2. 接收时从实际物品重新识别宿主内容 ID，并与可信交接记录核对。若目标不同或为空，停止交接并由宿主处理。不要把来自客户端的标记本身当作发放证明。
3. 目的服使用[逐实例设置](flywheel-aic-postgres.md#同款枪的逐实例授权)。由 [`ItemSkinViews`](../neoforge/src/main/java/dev/engine_room/flywheel/impl/ItemSkinViews.java) 扫描持有和跟踪关系，[`ServerSkinBindings`](../neoforge/src/main/java/dev/engine_room/flywheel/impl/ServerSkinBindings.java) 以每个观察者的 UUID 和该目标查询。接收时无需写入授权、复制会话缓存或再次调用 `mark`。

```java
// restored 来自宿主的受信任迁移，expectedInstance 来自原发放记录。
var target = ItemSkinInstance.target(restored, adapter, actualContentId);
if (!ItemSkinInstance.key(expectedInstance).equals(target)) {
    throw new IllegalArgumentException("Transferred item identity mismatch");
}
```

`minecraft:custom_data` 中的 `flywheel:skin_instance` 包含 `adapter`、`content`、`id`。复制整个栈也会复制 UUID。宿主需要处理原物品的移除、交接失败回滚、重复提交和防复制。新造的独立物品使用新的 UUID。

## 离线复验

在仓库根目录使用 JDK 25 和 PowerShell 7.4，需已有本仓库的 Loom 26.1.2 与 NeoForge 26.1.2.126 开发缓存。

```powershell
pwsh -NoProfile -File neoforge/src/verification/handoff/run.ps1
```

[脚本](../neoforge/src/verification/handoff/run.ps1)用 `javac` 编译[测试](../neoforge/src/verification/handoff/HandoffProbe.java)和直接引用的生产源码。两个 JVM 串行使用同一个新建的 `neoforge/build/verification/handoff/<随机 UUID>/`，各自初始化原版注册表。物品编解码使用 Loom 缓存中的 Minecraft 和 NeoForge 提供的 `CustomData` 类，后者提供生产代码调用的 `contains`。整个过程不启动游戏、模组加载器、PostgreSQL 或网络服务。

- 源端使用一把原版弓，写入耐久损耗、宿主字段和实例标记，检查添加标记没有改变其他组件。通过 `ItemStack.CODEC` 及 `NbtIo` 写出 `item.nbt`。
- 目的端只从该 NBT 恢复新物品对象。检查实例 UUID、`flywheel:instance/<UUID>`、宿主字段及损耗保持一致。错误的适配器、内容 ID、数量、无效 UUID 和缺失标记均不能解析出目标。
- 两端分别调用生产 `SkinRegistry.resolveTargets`。测试用 JDBC 记录器捕获 `JdbcSkinStore` 在 `executeQuery` 前绑定的参数，核对观察者、目标、空的旧摘要、绑定服组、适配器和授权服组。两行 `ITEM_HANDOFF_PASS` 应显示不同的 `realm` 和 `viewer`，相同的 `target`。

默认模式在执行 SQL 前停止，不模拟授权结果。它覆盖单件物品持久化和查询参数。[双标记枪对照](flywheel-aic-postgres.md#跨服重连与两把枪同时授权)分别在两个世界创建同 UUID 的物品。

## 可选的本机 PostgreSQL 复验

在 Windows 上给同一条命令追加 PostgreSQL 的 `bin` 目录和 JDBC 驱动 JAR 路径。下例假定两者已在本地开发目录中备好。测试不需要已有数据库、数据库账号或可分发的模型。

```powershell
pwsh -NoProfile -File neoforge/src/verification/handoff/run.ps1 -PgBin build/pgtest/package/native/bin -JdbcJar build/pg-maven/org/postgresql/postgresql/42.7.15/postgresql-42.7.15.jar
```

离线检查通过后，[脚本](../neoforge/src/verification/handoff/postgres.ps1)在本次测试目录内创建独立的临时库，随机选取端口，仅监听 `127.0.0.1`。建表、写入和读取分别使用三个随机密码账号。只读 JVM 仅收到自己的密码。脚本退出前关闭本次 PostgreSQL 并移除临时数据目录。

[数据库测试](../neoforge/src/verification/handoff/HandoffDatabase.java)沿用刚通过 NBT 验证的实例 UUID、适配器、A 和 B。两个服组中，四条绑定共用一份现场合成的单面 FWS1，绑定版本始终为 1。写入端只改变目的服组的授权表，保留绑定，以检查缓存命中时是否仍会核验授权。

| 顺序 | 服组 | 观察者收到的结果 |
| --- | --- | --- |
| 1 | 源服 | 只有 A 取得模型 |
| 2 | 目的服 | 两人都没有摘要或模型 |
| 3 | 目的服授予 B | 只有 B 取得模型 |
| 4 | 目的服撤销 B | B 报告已安装原摘要，两人仍都收到空结果 |
| 5 | 目的服重新授予 B | 只有 B 取得模型 |
| 6 | 源服 | 仍只有 A 取得模型 |

目的服四次查询复用同一 `SkinRegistry` 和 JDBC 会话。游戏端账号只有三张业务表的 `SELECT` 权限。每个只读进程还会对每张表执行不匹配任何行的 `INSERT`、`UPDATE`、`DELETE`，均须返回权限错误 `42501`。

本机使用 PostgreSQL 17.12 和 JDBC 42.7.15 通过六次双观察者查询及 27 次写入拒绝检查。这里验证了生产查询和数据库角色权限，未覆盖托管库、远端 TLS、数据库行级隔离。游戏内的交接单独验证。

## 双服实物交接

`-Handoff` 在一服只发一次标记枪。A 带枪去二服，测试宿主用 TaCZ 的弹量接口将余弹从 5 改为 3，再让 A 丢枪。B 拾取后把它带回一服。两名玩家在各自原来的客户端进程中切服，客户端只预装公开的 264 顶点宿主和附件。A、B 对标记枪都有绑定，只有 A 可以取得模型。两人各自的未标记同款枪一直使用宿主外观。

| 阶段 | 位置与持有者 | 同服组的 A | 分服组的 A | B |
| --- | --- | --- | --- | --- |
| 0～2 | 一服，A 持枪 | 授权 → 撤权 → 重授 | 同左 | 原枪 |
| 3 | 二服，A 持枪 | 马娘枪 | 未授权，原枪 | 原枪 |
| 4 | 二服，地面掉落 | 马娘枪 | 二服授予 A 后显示马娘枪 | 原枪 |
| 5 | 二服，B 持枪 | 马娘枪 | 马娘枪 | 原枪 |
| 6～7 | 一服，B 持枪 | 马娘枪 → 撤权后原枪 | 同左 | 原枪 |

[库存宿主](../neoforge/src/protectedProbe/java/dev/engine_room/flywheel/protectedprobe/InventoryHandoff.java)只在 `protectedProbe` 中编译。两台专服使用各自的新世界。临时交接表保存由游戏注册表和 `ItemStackWithSlot.CODEC` 编码的槽位、物品组件及选中槽，不含皮肤模型、会话引用或授权。两次交接都执行以下检查。

1. 登出事件在游戏保存玩家之前触发。宿主逐槽回读并检查物品相等，提交暂存记录，确认接收端还不能领取，再清空离线方库存。两人均离线后，从原世界重新读取两个当前的玩家存档，确认均已保存空库存，才一起开放领取。
2. 目标服先检查双方库存为空。模拟只取走 A 记录后回滚，核对能再次取到同样的字节。随后在一个数据库事务内领取两人的库存，验证完整性并恢复。提交前后重复领取均应返回零条。
3. 核对发放序号、物品实例 UUID、枪口、握把、固定瞄具、弹量、未标记的对照枪和双方不同的普通物品。去程 A 持 5 发，回程 B 持 3 发。掉落和拾取使用同一个物品实体。最终回读两服当前存档，只有一服的 B 保留标记枪，交接表为空。

[管理进程](../neoforge/src/protectedProbe/java/dev/engine_room/flywheel/protectedprobe/ClusterOperator.java)单独建表，再以写账号导入模型、绑定和授权。两台专服只用 `probe_reader` 查询三张皮肤表，每台对三表尝试的九次写操作都须被拒绝。测试宿主的 `probe_host` 只能读写交接表，皮肤读写账号均无权操作它。服组隔离由应用查询验证，不等同于数据库行级隔离。

本机 PostgreSQL 17.12、NeoForge 26.1.2.126 和 [TaCZ 26.1.2](https://github.com/dalizi2333/TaCZ_Renovated/commit/5d03b76ef62f447fe0e8000ca6cf43f23472cfba) 上，FWS2 每份 65,034 字节。A 一服三份、二服一份，共 260,136 字节，撤权两次。B 收到的模型、引用和清除均为零。每轮核对六次客户端断线释放，A 的四对材质图均已关闭。两端 24 次目录检查、两份 JFR 写入审计未发现样本落盘。[审计边界](flywheel-aic-postgres.md#如何复测)不涵盖主动提取、内存转储、系统换页和驱动缓存。

给 A 开启 Complementary Unbound r5.8.1 后，八个阶段均确认 Iris 正在使用选定光影包。第一人称、掉落和第三人称都读到了 FWS2 法线与材质采样器。共享服组的二服交接区间连续监测 680 帧，原枪回退、空白和额外模型下发均为零。交接动画期间有 7 帧在多个位置提交枪身，统计覆盖从 A 持枪稳定可见到 B 拾取稳定可见的区间，切服加载画面不在其中。

### 同时验证 YSM 角色

给 `-Handoff` 同时传入 `-YsmJar` 和 `-AvatarAsset`，客户端加载 TaCZ 与 YSM，游戏服再开启 `FW_PLAYER_AVATARS` 和 `FW_AVATAR_OBSERVERS`。管理进程用 B 的玩家 UUID 为 A 绑定角色外观，也给 B 建立观察 A 的绑定，但只给 A 授权。两个玩家自己的 `ysm:active` 均为空。切服后重新查询每个观察者的绑定，YSM 数据不进入库存交接表。

| 阶段 | A 对枪的授权 | A 看到的 B | 要检查的变化 |
| --- | --- | --- | --- |
| 0 → 1 → 2 | 有 → 无 → 有 | 始终是 Mare-io | 只切换枪皮，角色的 GPU 资源不变 |
| 3 | 同组有，异组无 | 同组 Mare-io，异组原角色 | 进入新服后从零建立会话 |
| 4 | 有 | 原角色 | 同组只撤角色，异组只授予地面枪 |
| 5 | 有 | Mare-io | B 拾取时授予角色，枪不重发 |
| 6 → 7 | 有 → 无 | 始终是 Mare-io | 返回一服后独立撤销 B 手里的枪皮 |

[角色绘制检查](../neoforge/src/protectedProbe/java/dev/engine_room/flywheel/protectedprobe/HandoffAvatarCheck.java)核对 B 的模型、独立姿态、已绑定的 128×64 底色、法线及材质纹理。授权时必须有角色样本通过深度测试，原版人物不能同时绘制。撤权或断线后检查网格、姿态和贴图已关闭。只有完整释放旧会话后，才允许新服务器从较小的版本号开始。

### 光影、角色和授权交接

当前 `flywheel_aic 1.0.7.6` 配套 YSM 使用[光影包的实体、手部和阴影程序](ysm-iris.md)。受保护角色按世界合成前写入和保留的深度验证，合成后检查最终画面对比度。以下保留旧版本的逐像素对照。

开启 Iris 时，早期 YSM 会拒绝上传会话角色。上一轮的 [YSM 版本](https://github.com/dalizi2333/YesSteveModel/commit/ee7d43eab92f531edf3171e17504ab78043ac03c)在光影合成后、清除世界深度前绘制角色。模型仍走 YSM 的材质光照，不参与光影包的投影、景深和实体着色。第一人称手臂及阴影阶段保留宿主路径。TaCZ 独立枪身则接入光影包的手部或实体程序。

两轮使用共享服组、三件附件、FWS2 马娘枪和 FWY2 角色。仅 A 安装光影。A 在二服持枪、丢地、看 B 拾取期间逐帧检查可见样本。另在角色授权有效的七个阶段各抽一帧，用[主目标回读](../neoforge/src/protectedProbe/java/dev/engine_room/flywheel/protectedprobe/AvatarFrame.java)比较角色绘制前后及最终画面 RGB。测试时调整了相机方向，让第一人称武器与 B 分开，避免近处武器挡住角色。下表统计功能探针开启时的样本，不能据此比较帧率。

| 光影包 | 持枪至拾取 | 空白 / 原枪回退 / 漏绘 | 同帧多位置绘制 | 每次抽查角色改变的像素 | 最终保留 |
| --- | ---: | ---: | ---: | ---: | ---: |
| Complementary Unbound r5.8.1 | 748 帧 | 0 / 0 / 0 | 8 帧 | 3,556 至 4,895 | 7 次均全部保留 |
| Photon v1.4 | 777 帧 | 0 / 0 / 0 | 8 帧 | 3,953 至 5,039 | 7 次均全部保留 |

每轮 A 收到四份枪身和四份角色，共 677,944 字节。B 收到零字节。共核对八次双端回执、22 次[客户端本地库](asset-database.md)摘要、24 次客户端目录和两份 JFR。没有发现测试资产写入客户端文件。两台只读游戏服均使用 TLS 1.3 连接临时 PostgreSQL，错误根证书与错误主机名分别被拒绝。另用独立服组复测，A 收到四份枪身、三份角色，共 573,492 字节，B 仍为零。

### 复测双服交接

按[专服运行环境](flywheel-aic-postgres.md#如何复测)准备 TaCZ 和本机 PostgreSQL，替换示例路径。每条测试命令独立创建世界、客户端和临时库。

```powershell
node ../TaCZ_Renovated/src/probe/make-gear.mjs 1 build/fixture
node tools/skin-service/make-mare.mjs build/fixture/mare.fwskin --pbr
$test = './neoforge/src/verification/protected/run.ps1'
$gun = @{
    Asset = './build/fixture/mare.fwskin'
    TaCZJar = '../TaCZ_Renovated/build/libs/tacz-1.1.8+neoforge.26.1.2.R3-hotfix4.jar'
    HostPack = './build/fixture/tacz/fwprobe'
    PgBin = 'C:/Program Files/PostgreSQL/17/bin'
}
& $test @gun -Handoff
& $test @gun -Handoff -Realms
& $test @gun -Handoff -IrisFixture build/complementary -RequirePbrSamplers
```

最后一条命令可选，参照 [S3 光影配置](s3-acceptance.md)准备测试目录。仅 A 安装 Iris。客户端从首次登录前就开启光影，持续到最终退出。

当前脚本使用配套的 [YSM 26.1.2](https://github.com/dalizi2333/YesSteveModel/commit/7c39efc123ae8b72741a19437ea610e45c81f0f5) 和 [TaCZ 26.1.2](https://github.com/dalizi2333/TaCZ_Renovated/commit/3d71f297d199af2358b504a72341e6060c23622d)。复测联合场景时，按 [FWY2 打包方法](flywheel-aic-postgres.md#选择-fwy2-材质和动作)准备有权使用的 128×64 角色样本，示例路径需换成本机路径。

```powershell
$body = @{
    YsmJar = '../YesSteveModel/neoforge/build/libs/ysm-neoforge-3.0.1-gpu-dev+mc26.1.2.jar'
    AvatarAsset = './build/fixture/advanced.fwavatar'
}
& $test @gun @body -Handoff -Realms -Tls
& $test @gun @body -Handoff -Tls -IrisFixture build/photon -RequirePbrSamplers
& $test @gun @body -Handoff -Tls -IrisFixture build/complementary -RequirePbrSamplers
```

要复测[官方 Colorwheel](minecraft-submission.md#官方-colorwheel)，在带 `-IrisFixture` 的联合测试上加 `-ColorwheelJar` 并指定客户端构件路径。只给 A 加载光影扩展，保持 B 和两个独立服务器的环境不变。

`-Tls` 只操作本次回环测试库。临时 CA 不安装到系统，子进程使用独立的根证书文件。先核对 `DATABASE_RECOVERY_PASS` 与 `CLUSTER_TLS_PASS`，再核对两服的传输结果。

[脚本](../neoforge/src/verification/protected/cluster.ps1)交叉核对两服的发放序号、交接记录、持有者、最终玩家存档和两端逐阶段回执。以脚本正常退出并打印 `HANDOFF_PASS` 为准。

**使用边界**　仅用于一次性的平坦测试世界。宿主按固定顺序等两人离线，在服务端线程读写这两份测试库存。它没有实现在线无缝迁服、进程崩溃恢复或游戏存档与数据库间的原子提交。检查当前存档不代表历史备份已清理。请勿把测试宿主用于正式存档。
