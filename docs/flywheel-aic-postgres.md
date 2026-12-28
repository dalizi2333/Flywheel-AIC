# Flywheel-AIC · 随服资产服务

Flywheel-AIC 是当前 Flywheel Fork。NeoForge 游戏服务端随世界启动和关闭 Java 资产服务。每个游戏服直接访问同一 PostgreSQL，客户端只需连接游戏服。资产库只用 Java 直连。仅选择客户端已有实体外观时，可直接使用 [EntitySkins](entity-skins.md)，无需配置数据库。

## 启用

1. 在测试实例使用 Minecraft 26.1.2、NeoForge 26.1.2.126 和 JDK 25。测试包的 `mods/` 包含配套 Flywheel-AIC 和 TaCZ 构建。按目录复制 `fixtures/tacz/fwprobe/` 到实例 `tacz/fwprobe/`。避免混装其他同 ID 构建。单独从源码构建使用 `./gradlew :flywheel-neoforge:jar -PwithPostgres`。该开关内嵌 PostgreSQL JDBC 42.7.15，保留原 mod ID 和版本号。不要把管理工具的独立 JDBC JAR 放进 mods。
2. 准备一个 PostgreSQL 数据库。在服务端配置下表环境变量。每台游戏服使用相同的数据库和服组名。游戏服用只读账号。首次建表、发布和撤权使用独立管理终端。凭据由运行环境注入，不要放入资源包和客户端启动配置。
3. 先用下面的 Java 管理工具初始化和发布。然后启动游戏服即可。测试世界里查看 GPU 测试齿轮。未授权时保留原模型。内置服测试要把服务端变量传给测试 JVM，仅限可信的本机实例。

| 环境变量 | 用途 |
| --- | --- |
| FW_PG_HOST | 配置即启用 Java 直连。使用云数据库证书中的 DNS 主机名。仅 127.0.0.1 使用无 TLS 本机测试连接 |
| FW_PG_PORT | 默认 5432 |
| FW_PG_DATABASE | 数据库名，限 ASCII 字母、数字、下划线、短横线 |
| FW_PG_USER、FW_PG_PASSWORD | 游戏服访问三张表只需 SELECT 权限。管理终端另配能初始化或写入的账号 |
| FW_PG_ROOT_CERT | 远程强制 sslmode=verify-full。按供应商要求设置根 CA 文件路径，未设时使用驱动默认根证书路径 |
| FW_REALM | 服组标识，例如 `survival`。1 至 64 位小写字母、数字、点、短横线或下划线 |
| FW_ADAPTER | `tacz:display` |
| FW_TARGET | 游戏服使用宿主内容 ID，例如 `fwprobe:gear`。逐实例模式的管理终端使用实例目标 |
| FW_ITEM_INSTANCES | 游戏服可设为 `true` 启用逐物品授权。默认 `false`，按内容 ID 下发 |
| FW_ITEM_OBSERVERS | 仅逐物品模式生效，默认 `true`。按观察者查询地上和其他玩家手中的已标记物品。设为 `false` 限于持有者 |
| FW_PG_INIT | 默认关闭。仅开发库可设为 true，使首次查询前自动建表，要求 DDL 权限。生产部署建议一次性执行 init |

## 管理工具

在测试包根目录打开管理终端，设置以上数据库和目标变量。直接运行 Java 源文件需要 JDK 25。首次初始化只需一次。示例以新主体开始，实际操作前先用 show 读取当前版本。

```powershell
$cp = 'mods/flywheel-neoforge-1.0.7-mc26.1.jar;tools/postgresql-42.7.15.jar'
$id = '380df991-f603-344c-a090-369bad2a924a'  # 替换为目标玩家 UUID
java -cp $cp tools/Manage.java init
java -cp $cp tools/Manage.java show $id
java -cp $cp tools/Manage.java equip $id 0 fixtures/mare-io.fwskin
java -cp $cp tools/Manage.java show $id
java -cp $cp tools/Manage.java revoke $id 1
```

Linux 下 classpath 分隔符改为 `:`。源码中的管理工具在 `tools/asset-service/Manage.java`。事务内发布资产、授予访问权并绑定到目标。revoke 撤销该主体对当前摘要的授权，清空该主体使用相同摘要的全部目标。版本冲突时回滚，重新读取状态后再决定是否修改。服组隔离由应用层执行，数据库账号本身仍需受信任，管理员不能将其交给普通玩家。

## 运行边界

- Java 服务使用 fw_asset、fw_entitlement、fw_binding 三张表。受信的服主凭据与渲染客户端分离。每台游戏服独立缓存。仅查询协商了安装和撤销通道的在线玩家。每轮结束后按 20 tick 的检查周期发起下一轮，空服不查数据库。
- 每个游戏服务端在首个请求到达时延迟创建一个后台线程和一条连接。每页最多 128 个玩家与目标组合，最多取四种缺失资产，合为一条 SQL。按摘要复用最多 32 份模型。下载后复查绑定，游戏线程复核连接后每 tick 最多处理四项待发变化。客户端仍在帧边界切换资源。
- 数据库失联时丢弃失效连接，下一轮重新连接。约 15 秒未续期则在下一次检查回退，低 TPS 或积压会影响时效。已下发数据无法强制回收。每次配置一组适配器和宿主内容 ID。默认同款物品共用外观，逐实例模式可单独授权。资产防提取、任意骨架和 PBR 通道尚未实现。
- 已在本地 PostgreSQL 17.12 上测试 NeoForge 内置服和双客户端专服。实际云数据库、证书链和多人负载压测仍待验证。单连接串行查询会累积云数据库网络延迟，规模部署前应测跨区往返和一轮刷新时间。

## 同款枪的逐实例授权

游戏服设置 `FW_ADAPTER=tacz:display`、`FW_TARGET=fwprobe:gear` 和 `FW_ITEM_INSTANCES=true`。接入模组只在服务端首次发放单件、不可堆叠的枪时写标记，换槽、丢弃、拾取和重连时沿用同一个 ID。

```java
UUID instance = UUID.randomUUID();
ItemSkinInstance.mark(stack, Identifier.parse("tacz:display"), gun.getGunId(stack), instance);
Identifier target = ItemSkinInstance.key(instance);
```

[ItemSkinInstance](../neoforge/src/api/java/dev/engine_room/flywheel/api/skin/ItemSkinInstance.java) 把适配器、宿主内容 ID 和随机 UUID 写入物品的 `minecraft:custom_data`。其他玩家可以读到这三项。标记不包含模型、图标、摘要、玩家身份或任何授权凭证。发放系统应记录返回的 `target`，新建独立物品时重新分配 UUID，直接复制整栈会连标记一起复制。

- **游戏服** 保持 `FW_TARGET` 为宿主内容 ID。[可见实例收集](../neoforge/src/main/java/dev/engine_room/flywheel/impl/ItemSkinViews.java)每 20 tick 合并本人背包、正在跟踪的掉落物及其他玩家公开的主副手。观察范围以服务端实体跟踪为准，不要求在镜头内或无遮挡。其他玩家收进背包的物品不再公开。同一视野有重复标记时暂停该目标。
- **授权** [服务端桥接](../neoforge/src/main/java/dev/engine_room/flywheel/impl/ServerSkinBindings.java)始终使用观察者 UUID 和实例 ID。物品从本人手里移到地上再到他人手中，连续可见且摘要未变时复用原会话。失去可见性在下一轮检查时清除，数据库授权保留。异步下发前再核对连接、维度、来源实体、实际标记和跟踪关系。其他玩家拾取不会继承授权。
- **管理终端** 把自己的 `FW_TARGET` 设为上面返回的 `flywheel:instance/<uuid>`，按原有 `Manage.java` 命令向指定玩家授权。实例绑定精确到玩家和物品，`fw_entitlement` 仍按玩家和模型摘要共享。现有 `revoke` 会同时撤销该玩家使用同一摘要的其他绑定。
- **客户端** 按实例选择手部和世界网格、材质及快捷栏图标。匹配标记但没有授权时使用基础枪。未标记物品沿用内容 ID 查找。每连接仍有 16 个不同目标的接纳上限，撤销保留版本记录。当前桥接配置一次服务一种宿主，已在共享同一数据库的两台本机专服之间验证切服。尚未覆盖箱子、物品栏跨服同步或防复制。

### 专服转手测试

在下方复测命令的 `run.ps1` 参数中仅增加 `-Instances`，脚本会显式设置 `FW_ITEM_OBSERVERS=false`，复测仅持有者模式。使用同一个 Mare-io 样本、两套独立客户端和新建的回环 PostgreSQL 库。A 的热栏里有两把同款枪，只有一把带标记。数据库中 A、B 的绑定指向相同的实例及摘要，只有 A 获得授权。丢枪时不改数据库。

| 阶段 | A 的第一人称绘制 | B 的第一人称绘制 | 新增的会话消息 |
|---|---|---|---|
| 初始 | 第一格，264 顶点 | 264 顶点 | 无 |
| 授权 A | 第一格，5,784 顶点 | 264 顶点 | A 收到 62,986 字节模型 |
| 交换两把枪，保持选中第一格 | 第一格，264 顶点 | 264 顶点 | 无 |
| 选中第二格 | 第二格，5,784 顶点 | 264 顶点 | 无 |
| A 丢出第二格的枪 | 第一格，264 顶点 | 264 顶点 | A 收到一次清除 |
| B 拾取并选中同一把枪 | 第一格，264 顶点 | 第二格，264 顶点 | 无 |

[专服操作](../neoforge/src/protectedProbe/java/dev/engine_room/flywheel/protectedprobe/GunTransfer.java)经过实际的物品抛出事件和 `ItemEntity.playerTouch`。为确保能观察到地面阶段，测试将掉落物放在两人中间并暂缓拾取，再让 B 接触该实体。掉落和拾取记录核对实体 UUID 与实例 ID。[客户端检查](../neoforge/src/protectedProbe/java/dev/engine_room/flywheel/protectedprobe/SlotCheck.java)核对两把枪的图集身份、GUI 图标提交和选中槽。地面及拾取阶段重新编码的完整物品栈均为 217 字节，这个数字不含游戏网络包头。

A 的第一人称替换网格只上传一次，失去持有权后由下一轮检查清除。B 拾取后必须有一次新的数据库查询命中该绑定且没有授权。专服向 B 提交及 B 客户端解码的模型、材质和清除包均为 0。两端合计 16 次目录扫描和两份 JVM 写入记录检查通过。该测试覆盖掉落实体的同步与归属，未验证地面物品的渲染像素。

### 地面与第三人称验收

在下方命令的 `run.ps1` 参数中增加 `-Instances -Observers`。使用[配套 TaCZ](https://github.com/dalizi2333/TaCZ_Renovated/blob/c6d1a464c678ee1f2c38cf51dbcce0c673599406/docs/records/FLYWHEEL_WORLD_26_1_2.md) 的默认世界 GPU 渲染，在平坦世界中让两人相距六格对视。两端均使用同款基础枪，未预装 Mare-io。前四个阶段沿用转手测试的初始、授权 A、交换热栏和选中第二格步骤。之后加入以下检查。

| 阶段 | A 看到的目标 | B 看到的目标 | A 新增的会话消息 |
|---|---|---|---|
| 4 · A 丢出 | 地面 Mare-io，5,784 顶点 | 地面基础枪，264 顶点 | 无 |
| 5 · B 拾取并选中 | B 主手 Mare-io，5,784 顶点 | 自己主手基础枪，264 顶点 | 无 |
| 6 · B 换回普通枪 | B 主手普通枪，264 顶点 | 标记枪留在背包，仍用基础图标 | 清除一次 |
| 7 · B 再次选中标记枪 | B 主手 Mare-io，5,784 顶点 | 基础枪，264 顶点 | 模型一份 |
| 8 · 撤销 A 的授权 | B 主手基础枪，264 顶点 | 基础枪，264 顶点 | 清除一次 |
| 9 · 恢复 A 的授权 | B 主手 Mare-io，5,784 顶点 | 基础枪，264 顶点 | 模型一份 |

[绘制检查](../neoforge/src/protectedProbe/java/dev/engine_room/flywheel/protectedprobe/GunCheck.java)按当前帧、物品实例和绘制上下文检查。每阶段要求连续满足条件至少 12 帧且至少两秒。落地时同时核对另一名玩家手里的未标记枪仍为 264 顶点。阶段 1 到 5，A 只收到一份 62,986 字节模型，手部和世界各上传一次替换网格。阶段 6、8 以及最终退出时检查先前借用的手部及世界顶点缓冲、两张 GPU 纹理和 CPU 图像均已关闭。全部十阶段 A 共收到 188,958 字节模型和两次清除。B 的服务端发送、客户端解码和替换网格上传均为零。两端共 24 次目录检查未找到样本，两份 JFR 均核对到十个已知回执，未发现皮肤接口直接写文件。早期测试两端按脚本同时退出时服务端记录了 `Connection reset`，客户端均已完成资源释放，三个游戏 JVM 的退出码均为 0。

[测试用 OpenGL 查询](../neoforge/src/protectedProbe/java/dev/engine_room/flywheel/protectedprobe/mixin/WorldSamplesMixin.java)包围实际的索引绘制，要求稳定帧中世界枪械的 `GL_SAMPLES_PASSED` 大于零。在一次验收帧中，落地枪在 A、B 端各有 5,094 和 3,603 个采样通过深度测试。B 拾取后，A 视角下 B 右手的 Mare-io 有 2,961 个采样通过。采样数随角度和动画变化，无法据此判断最终画面逐像素一致或估算渲染性能。探针只读取计数，未保存画面。

范围限于正常主画面的近距离 TaCZ 同骨架受光裁切网格。需要启用 `MeshGpuBaking`、`MeshGpuWorld` 和 Flywheel 合批。TaCZ 沿用主手判定，此处实测右主手。镜内二次渲染、光影、半透明、展示框及 GPU 路径拒绝的提交仍走宿主回退。该测试不证明所有距离、视角和光影组合都能换网格。

### 离开跟踪范围、返回与重连

给下方复测命令加 `-Tracking`，脚本自动启用 `-Instances -Observers`。前十个阶段沿用地面与第三人称测试。恢复 A 的授权后不再写数据库，B 持续选中第二格。服务端每 tick 核对 B 主手的宿主和物品实例 ID。

- **走出范围**　B 的客户端通过正常移动输入沿平地向后走 96 格。专服检查 A 对 B 的 `StopTracking`、双方跟踪列表和只查询 B 的拒绝结果。两端检查对方已从客户端世界消失。A 必须收到清除并关闭先前的世界顶点缓冲、基础色和图标的 GPU 纹理及两张 CPU 图像。
- **走回原位**　B 按前进键返回。专服检查同一连接上的 `StartTracking`。A 必须重新取得同一份模型，B 自己的第一人称和物品栏继续显示基础枪。
- **重启 A**　[客户端探针](../neoforge/src/protectedProbe/java/dev/engine_room/flywheel/protectedprobe/ProtectedClient.java)在 A 断线前确认世界网格与贴图正在使用，断线后检查绑定和资源释放。脚本等待原进程正常退出、专服确认离线并扫描两端目录，随后以原账号和原客户端目录启动新 JVM。服务端核对新连接和原 UUID，B 保持在线，双方不重新发枪。新进程单独统计收包。

本机平坦世界，服务端和客户端均设 4 区块视距。B 从 Z=11.50 退到 107.56，再回到 11.54 附近。A 停止跟踪时两人相距 64.00 格，重新跟踪时为 63.87 格。距离来自本次服务端事件，不作为固定阈值。停止跟踪后 A 收到一次清除，返回时收到 62,986 字节，重新绘制 5,784 顶点并通过深度测试。服务端每 20 tick 进行一次可见性差分，离开并返回都发生在同一轮检查之间时，可能保留现有会话。

A 断线后旧进程通过释放检查。以相同 UUID 重连后服务端玩家实体编号从 1 变为 17。新进程只收到一份 62,986 字节模型，世界替换网格只上传一次。第三人称主手绘制 5,784 顶点，验收帧有 3,440 个采样通过深度测试。B 始终绘制基础枪，模型、材质、清除包的服务端发送和客户端解码计数均为 0，替换网格上传次数为 0。

合并前十阶段后，A 共收五份模型（314,930 字节）和三次清除。重连后的收包从零独立计数。两端共 32 次目录检查未检出皮肤样本，三份 JFR 分别核对到 A 旧进程 12 个、A 新进程 1 个、B 进程 13 个回执，未发现皮肤调用栈写文件。首次验收的三次主动退出曾出现 `Connection reset`。探针改为先关闭游戏连接再清理客户端世界后，全量复测十三阶段通过，三次均正常断开，四个游戏 JVM 的退出码均为 0。检查覆盖模组持有的网格和动态贴图，不验证原版 GUI 图集残留像素或驱动显存擦除。

### 跨服重连与两把枪同时授权

在下方复测命令中增加 `-Cluster`。该选项启动两个独立的回环专服，各有自己的世界、进程和缓存，共享一个临时 PostgreSQL 库和服组。两个客户端在各自原有的 JVM 里依次连接一服、二服，再返回一服。首服种入两份 FWS1，二服目录不放皮肤文件。[第二份样本](../neoforge/src/verification/protected/cluster.ps1)更改调色板和图标，保留相同几何。两份摘要不同，可以分开授予或撤销。

[测试夹具](../neoforge/src/protectedProbe/java/dev/engine_room/flywheel/protectedprobe/ClusterFixture.java)让 A 持标记枪 X，B 持标记枪 Y。两人的第二格各留一把未标记的同款枪。首次进入每个世界时用同一对物品 UUID 创建场景，返回一服时核对原世界恢复的物品。这里只验证跨服授权，不迁移物品栏。两个玩家对 X、Y 都有绑定，绑定版本固定为 1。只有 A 能获得对应摘要的授权。

| 阶段 | 专服 | 操作 | A 手里的 X | A 看到 B 手里的 Y |
|---|---|---|---|---|
| 0 | 一服 | 授予两项 | 马娘 | 另一配色 |
| 1 | 一服 | 撤 X | 原枪 | 另一配色 |
| 2 | 一服 | 恢复 X | 马娘 | 另一配色 |
| 3 | 二服 | 两人离开一服后撤 Y，再接入二服 | 马娘 | 原枪 |
| 4 | 二服 | 恢复 Y | 马娘 | 另一配色 |
| 5 | 二服 | 撤 X | 原枪 | 另一配色 |
| 6 | 一服 | 带着阶段 5 的授权状态回到原服 | 原枪 | 另一配色 |
| 7 | 一服 | 恢复 X | 马娘 | 另一配色 |

每次切服由 A 先离线、B 后离线，等两端旧连接关闭并留出至少 21 个空服 tick。[双服探针](../neoforge/src/protectedProbe/java/dev/engine_room/flywheel/protectedprobe/ClusterServer.java)检查每个阶段都有四条绑定的完整查询结果，B 的两条均无授权。[客户端探针](../neoforge/src/protectedProbe/java/dev/engine_room/flywheel/protectedprobe/ClusterClient.java)核对实际连接端口、独立回执、解绑和资源释放。只切换一项时，另一项的版本、图标身份及贴图对象应保持不变。

本机八阶段验收通过。每个稳定帧均核对第一人称和第三人称的实际顶点数、第三人称深度采样和普通枪图标。装载的每个目标都校验了模型 SHA-256 和两张动态贴图的 CPU 像素，检查 GPU 纹理与网格的存续和关闭。A 同时获权时两个上下文各绘制 5,784 顶点，失去一项授权后仅对应的枪回退到 264 顶点。本次一服首次离开前，X 的会话版本为 5。切到二服后，客户端成功接纳该目标的版本 2，说明旧连接的版本记录没有拦截新服更新。返回一服时 X 仍是原枪，Y 恢复第二配色。B 全程两把枪均为 264 顶点。

| 发送方 | A 收到 X | A 收到 Y | A 收到的模型字节 | A 收到的清除次数 | B 收到的模型、材质、清除 |
|---|---:|---:|---:|---:|---:|
| 一服，两次连接合计 | 3 | 2 | 314,930 | 1 | 0 |
| 二服 | 1 | 1 | 125,972 | 1 | 0 |
| 两服合计 | 4 | 3 | 440,902 | 2 | 0 |

每次换服和结束时，两个客户端都验证了旧连接关闭、绑定移除和模组资源释放。两台空服各自通过了停止查询及发送的检查。两端合计 24 次目录扫描未发现两套样本，两份 JFR 各核对到 8 个回执，未发现来自皮肤接口的写入。两个客户端、两个专服正常退出。六次离线均由客户端先关闭网络连接，专服未记录连接重置。该结果只覆盖本地直连专服、同服组和两个独立摘要。每连接累计 16 个目标的上限仍在，未验证公网代理切服、云数据库或高并发负载。

## 专服双客户端验收

在本机 NeoForge 26.1.2.126 专服和 PostgreSQL 17.12 上验证了 [Mare-io 测试枪](../tools/skin-service/make-mare.mjs)。两套独立的客户端都有 TaCZ 和 264 顶点的基础齿轮枪，均未预装替换模型。两个玩家协商相同的安装与清除通道，数据库中两条绑定指向同一个摘要，版本始终为 1。测试只增删 A 的 `fw_entitlement` 行，B 从未获权。这样能覆盖服务端已缓存模型、玩家仍无权使用的情况。

下表按阶段记录**新增**消息。字节只计 FWS1 本体，不含协议开销或传输压缩。A 重启时复用自己的游戏目录和 UUID，B 一直在线。

| 操作 | A 新增模型字节 | A 清除包 | A 手持顶点 | B 新增模型字节 | B 手持顶点 |
|---|---:|---:|---:|---:|---:|
| 双方无权进服 | 0 | 0 | 264 | 0 | 264 |
| 授予 A | 62,986 | 0 | 5,784 | 0 | 264 |
| 撤掉 A 的授权，保留绑定 | 0 | 1 | 264 | 0 | 264 |
| A 无权重启并重连 | 0 | 0 | 264 | 0 | 264 |
| 再次授予 A | 62,986 | 0 | 5,784 | 0 | 264 |
| A 有权重启并重连 | 62,986 | 0 | 5,784 | 0 | 264 |
| 再次撤权 | 0 | 1 | 264 | 0 | 264 |

[测试模组](../neoforge/src/protectedProbe/java/dev/engine_room/flywheel/protectedprobe)检查每阶段完成的授权查询、专服提交以及客户端进入过滤队列前解码的更新。A 首次授权、重新授权和有权重连各收到一份与源文件 SHA-256 一致的模型，合计 188,958 字节。B 没收到模型或材质更新。两端每个稳定帧各有一次手持合批绘制。A 检查材质与图标像素，撤权或退出后检查绑定已清除、顶点缓冲、GPU 纹理和 CPU 图像已关闭。

[目录检查](../neoforge/src/verification/protected/Inspect-Clients.ps1)在启动前、七个阶段、两次重启间隙及全部退出后各做一次。两端共 22 次，覆盖实例目录、日志、独立的 Java 临时目录、常见压缩包和无损图片。检查 FWS1 头及调色板、几何片段、图标和纹理特征。重复文件重新校验 SHA-256。检查器先用内存中的完整模型、跨块几何、压缩纹理和 PNG 图标做阳性自检。各阶段未发现匹配的持久副本。

[写入检查](../neoforge/src/verification/protected/WriteAudit.java)还核对了四个客户端 JVM 的 JFR 文件写入事件。14 个已知回执文件验证记录确实启用。未发现调用栈经过 Flywheel 皮肤接口或 TaCZ `ItemSkins` 的文件写入。该结论限于被测版本与标准客户端路径。原生或异步写入、其他编码、操作系统换页、驱动缓存、转储和主动提取均不在保证范围内。撤权只能停止后续授权并释放正常客户端的资源。

### 如何复测

Windows 下使用 PowerShell 7.4 或更新版本、JDK 25、Node.js 22.2 或更新版本、PostgreSQL 17 的本地二进制文件和可用的图形桌面。先构建 [TaCZ 26.1.2 Fork](https://github.com/dalizi2333/TaCZ_Renovated/commit/c6d1a464c678ee1f2c38cf51dbcce0c673599406) 的模组 JAR。以下命令假设两个仓库位于同一父目录。指定实际 JAR 和 PostgreSQL 的 bin 目录。不要设置已有的游戏服数据库连接变量。

```powershell
node ../TaCZ_Renovated/src/probe/make-gear.mjs 1 build/fixture
node tools/skin-service/make-mare.mjs build/fixture/mare-io.fwskin
./neoforge/src/verification/protected/run.ps1 `
    -Asset build/fixture/mare-io.fwskin `
    -TaCZJar '../TaCZ_Renovated/build/libs/tacz-1.1.8+neoforge.26.1.2.R3-hotfix4.jar' `
    -HostPack build/fixture/tacz/fwprobe `
    -PgBin 'C:/Program Files/PostgreSQL/17/bin'
```

脚本在 `neoforge/run/s2c/<随机目录>` 内创建独立的世界、客户端和临时数据库。测试服与数据库只监听 127.0.0.1。测试服使用离线 UUID，只验证分发逻辑，不验证公网身份认证。只有专服获得测试库凭据，测试探针需要向新库写入样本和授权。运行结束后停止数据库，保留测试目录供复核。客户端仍会保存正常的模组文件、日志和配置。探针不截图，JFR 只记录写入元数据和调用栈。TaCZ 的 `@OnlyIn` 迁移提示会打断自动进服，因此只在新建测试实例中关闭启动警告页面，日志仍保留。早期按内容 ID 的测试中，四次主动退出时服务端均记录了 `Connection reset`。每次客户端都先完成资源释放检查，进程退出码为 0，专服确认离线后才允许同 UUID 重连。

## 复测记录

本机 Java 路径在不开 HTTP 资产服务的情况下完成两次进世界及资源重载。稳态 240 帧，手持模型每帧绘制一次，网格无重复上传。停掉测试库后约 16 秒从 5,784 顶点退回 264 顶点。重启后恢复，再用 Java 撤权恢复宿主。过期写入被拒绝。

独立规模测试使用可丢弃的回环测试库。完成 init 后设置 `FW_REALM=bench-local`，运行 `java -cp $cp tools/JavaScale.java fixtures/mare-io.fwskin`。每次会写入 10 万个合成主体和 500 个调色板变体。先验证四份冷资产，再验证同一页中两人共用实例、其中一人无权和同一玩家另一个目标未绑定的情形。最后按已安装摘要顺序核对 782 页。一次实测耗时 1,415.5 ms，单页 P50 / P95 / P99 为 1.71 / 2.43 / 3.23 ms。计时不含造数、冷模型传输和 GPU 绘制。
