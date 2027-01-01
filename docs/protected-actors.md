# 按观察者下发生物外观与拔刀剑

Minecraft 26.1.2，NeoForge 26.1.2.126，Java 25。专服和客户端各安装一份 Flywheel-AIC。使用新版 DokiMobs 时需要 `flywheel_aic [1.0.7.7,1.1)`，配套的女仆和刀剑最低为 `1.0.7.8`，另装实际需要的下游。DokiMobs 仍依赖原版 Eyelib。服务端不装 Iris、Sodium 或 Colorwheel。

这三条路由都支持替换几何和材质。目标决定哪一个实体或物品换装，玩家 UUID 决定谁能看。玩家实际拿着物品也不会因此获权。两个观察者可以看同一把刀的不同外观。

| 宿主 | 管理端 `FW_ADAPTER` | 管理端 `FW_TARGET` | 宿主提供的状态 |
| --- | --- | --- | --- |
| DokiMobs | `dokimobs:body` | `flywheel:entity/<实体 UUID>` | 存活的非玩家生物，服务端已启用 Doki 状态。客户端还要能选中有效的公开变体和匹配的骨架。 |
| 车万女仆 | `touhou_little_maid:body` | `flywheel:entity/<实体 UUID>` | 存活的女仆，按当前基岩模型挂点取姿态。匹配的会话身体优先，未接管时沿用本地 YSM 或普通模型。 |
| 拔刀剑 | `slashblade:display` | `flywheel:instance/<单件 UUID>` | 标记随物品移动，玩家主副手、背包、掉落、其他生物持有或刀架按观察位置判断。刀身、鞘、耐久、发光、附魔和动作仍由拔刀剑控制。 |

## 服主操作

1. 用游戏管理员权限执行 `/aic_target entity @e[type=minecraft:sheep,sort=nearest,limit=1]`。选择一名女仆也使用 `entity` 和单个实体选择器。命令列出可用的适配器和目标键，只判断实体类型。当前变体、跟踪关系和授权在下发时复核。
2. 对单把刀，让玩家主手只持这把刀。执行 `/aic_target mark ViewerA` 生成单件标记，以后用 `/aic_target held ViewerA` 只读查询。已有合法标记的物品保持原键。标记不含模型、摘要或许可。请勿用创造模式或编辑存档复制同一标记来代表两把独立武器。
3. 确认开服日志里选定的后端和 realm。把外观文件留在管理端或服务端的私有目录。用被授权**观察者**的 UUID 管理绑定。以下示例使用套件中的 PowerShell 7.4+ 脚本和 SQLite。使用源码树时改用 [local.ps1](../tools/asset-service/local.ps1) 并传入 [本地类路径](asset-database.md#管理本地角色)。

```powershell
$game = 'D:\Server'
$viewer = '<玩家 UUID>'
$env:FW_REALM = 'default'
$env:FW_ADAPTER = 'dokimobs:body'
$env:FW_TARGET = 'flywheel:entity/<上一步返回的实体 UUID>'
./operator/local.ps1 $game show $viewer
# 若 show 返回版本 0，给这个玩家授予并绑定此文件。
./operator/local.ps1 $game equip $viewer 0 D:\Private\bell.fwskin
./operator/local.ps1 $game show $viewer
# 再次核对版本。以下假设当前版本为 1。
./operator/local.ps1 $game revoke $viewer 1
```

`FW_ADAPTER`、`FW_TARGET` 是这个管理进程的选择器。服务器会自动注册以上路由，无需在启动时指定它们。对同一位观察者、同一目标再次更新前都重新 `show`，按当前修订号提交。`unbind` 仅解除当前绑定，`revoke` 同时撤掉该观察者对这份摘要的授权，会影响其复用同一资产的其他目标。管理 PostgreSQL 时使用 [Manage.java](flywheel-aic-postgres.md#管理工具)。两个数据库互不复制业务授权。

## 模型契约

[示例生成器](../tools/skin-service/make-actors.mjs) 只写全新的文件。用 `node tools/skin-service/make-actors.mjs D:\Private` 在服务端生成三个独立的原创测试外观。示例不读取第三方美术或 `pack.cospack`。

| 文件 | 分组 | 大小 | 挂接 |
| --- | ---: | ---: | --- |
| `bell.fwskin` | 4 | 10,810 B | Doki 绵羊的 `head`、`body`、`leftfoot`、`rightfoot`，按公开骨架原始空间建模 |
| `courier.fwskin` | 6 | 13,229 B | 女仆头、身体和四肢，顶点相对每根骨骼的枢轴，局部 Y 向下 |
| `jade.fwskin` | 14 | 19,422 B | 刀身、破损、碎片、鞘与物品显示组及对应的 `_luminous` 组，适配器恢复 OBJ 单位 |

服务端使用 [SkinAsset](../standalone/api/src/main/java/dev/engine_room/flywheel/api/skin/SkinAsset.java) 校验字节。FWS1 包含 16×16 色板、32×32 图标和命名四边形。FWS2 另附 16×16 法线及高光贴图。每包上限 180,224 字节、4,096 个四边形、1 到 32 个不重复分组，名字限 1 到 64 字符且匹配 `[A-Za-z0-9_.-]+`。坐标为有符号 16 位整数除以 1,024，限定在 [−2, 2]。UV 为归一化无符号 16 位整数。模型不携带脚本、AI、新骨架或任意宿主文件。

分组名区分大小写。Doki 和女仆需要当前骨架包含所请求的全部分组。拔刀剑按所需主体组判断，缺少时沿用对应公开绘制。数据包格式有效也可能不适合当前宿主。宿主会保留原模型的游戏逻辑和装备，遇到不匹配时跳过不兼容的外观。新版 DokiMobs 在支持的光影环境下通过[世界实例](world-actors.md)提交，材质和阴影由官方 Colorwheel 与 Iris 接管。配套女仆和刀剑的适配见[世界模型接入范围](colorwheel-hosts.md)。无法实例化的场合仍沿用宿主提交。

## 从自己的 OBJ 制作外观

套件中的 [PackParts.java](../tools/asset-service/PackParts.java) 只在管理端离线运行。每个输入目录放 `model.obj`、16×16 的 `palette.png` 和 32×32 的 `icon.png`。如果还提供 16×16 的 `normal.png` 和 `specular.png`，会生成 FWS2。缺两张时生成 FWS1，只放其中一张会报错。不要把输入目录部署到客户端。

```powershell
# 在解压后的套件目录运行，每个目标文件必须尚不存在。
$fw = 'mods/flywheel-neoforge-1.0.7-mc26.1.jar'
java -cp $fw operator/PackParts.java doki  D:/Art/Bell    D:/Private/bell.fwskin
java -cp $fw operator/PackParts.java maid  D:/Art/Courier D:/Private/courier.fwskin
java -cp $fw operator/PackParts.java blade D:/Art/Jade    D:/Private/jade.fwskin
```

- 模型用 `g` 或 `o` 提供单个分组名。角点写作 `v/vt` 或 `v/vt/vn`，接受负索引、三角形和四边形。三角形的最后一个角会重复一次。保留绕序，法线由面计算。所有分组共用一个色板，OBJ 的 V 翻转为图像坐标，不加载 MTL 或外部纹理。
- 放入各自宿主的坐标空间后再导出。Doki 使用原骨架的模型单位，女仆使用相对枢轴的像素单位，刀剑使用原挂点的 OBJ 单位。工具依次除以 1、16、160，不自动重定骨架。贴图坐标需位于 [0, 1]，不能依赖平铺或环绕。
- 拔刀剑的主体名为 `blade`、`sheath`、`blade_damaged`、`blade_fragment`、`item_blade`、`item_damaged`、`item_bladens`。对应发光层追加 `_luminous`。当前状态没有主体组时，沿用公开模型。菜单和战斗中的效果由模组管理。
- 源码工作区用 Node.js 22.2+ 运行 `node tools/skin-service/make-actors.mjs D:/Samples --source`，可获得上述三个模型的可编辑 OBJ 和 PNG 示例。配套的 [往返测试](../neoforge/src/verification/actors/Test-ActorPack.ps1) 执行 `-Backend $fw`，比较独立生成器和管理端工具的完整二进制。另测无 PBR 三角形、负索引、拒绝覆盖、非法数值、越界位置、分组名和不完整材质。
- 可直接 `equip`，也可以把成品放进服主私有数据包的 `data/<命名空间>/flywheel/ready/`，通过[服务器索引](minecraft-asset-hosting.md)构建后用 `equip-index`。索引和绑定分开管理，放置文件不授予玩家使用权。

## 下发与回收

- 实体宿主使用 [EntitySkinHost](../neoforge/src/api/java/dev/engine_room/flywheel/api/skin/EntitySkinHost.java) 注册类型和动态条件。服务端在主线程检查实际跟踪、相同世界、可见性及观察者的适配器握手。物品沿用 [ItemSkinInstance](../neoforge/src/api/java/dev/engine_room/flywheel/api/skin/ItemSkinInstance.java)。每 20 个服务器 tick 扫描候选，通过异步数据库查询绑定与授权，在发送前复查。退出跟踪会清理观察者状态。
- 同一连接中已驻留的相同资产可以发引用。客户端按目标持有绑定，按资产共享只读几何与贴图，各实例单独取当帧姿态。资源重载释放旧网格，仍有权的外观按需重建。最后一次解除后释放共享副本，断线清空会话。玩家重新连接需要重新校验和接收。
- 客户端本地数据库仅管理本地资源。联网得到的受保护模型、图标及材质不进入本地库、资源包或持久缓存。此约束适用于配套客户端的正常执行路径，不能阻止修改过的客户端、显卡调试器或系统转储读取已经授权的内存。

## 双客户端复测

使用 `neoforge/src/verification/actors/run.ps1` 创建一次性专服、客户端 A、客户端 B 和独立 SQLite。测试模组只放在这些实例中。三个模型由 Node.js 在服务端生成。以下变量为本地 JAR 和光影包的绝对路径。测试程序要求实例环境没有预设的 `FW_*` 连接、绑定或观察者开关，以免使用其他服组。

```powershell
$actors = './neoforge/src/verification/actors/run.ps1'
$mods = @($fw, $eyelib, $doki, $blade, $maid)
$shaderMods = @($iris, $sodium, $colorwheel)
$env:JDK_JAVA_OPTIONS = '-Dtouhou_little_maid.offline=true'
& $actors -Mods $mods -SecondViewer -ProtectedActors
& $actors -Mods $mods -SecondViewer -ProtectedActors -ClientMods $shaderMods -ShaderPack $photon
& $actors -Mods $mods -SecondViewer -ProtectedActors -SessionIndirect -ExactReturn -ClientMods $shaderMods -ShaderPack $photon
& $actors -Mods $mods -SecondViewer -ProtectedActors -SessionSolve -ExactReturn -ClientMods $shaderMods -ShaderPack $photon -ViewerAHeapMiB 2048
& $actors -Mods $mods -SecondViewer -ProtectedActors -SessionSolve -SessionPbr -ExactReturn -ClientMods $shaderMods -ShaderPack $photon -ViewerAHeapMiB 2048
```

[S10 测试](../neoforge/src/verification/actors/skins)给 B 写入相同的目标绑定，但不给摘要授权。计数点在客户端连接收包入口，会检查捆绑包里的模型及引用。A 和 B 都未预装测试文件。日志只输出计数，屏幕颜色在内存中统计，受保护模型不生成截图。测试结束检查连接、纹理、网格和目标引用的释放，扫描客户端文件、归档、解码图像及 JFR 记录。测试只证明这些检查范围内未发现落盘。

[流量核对](../neoforge/src/verification/actors/Test-ActorTraffic.ps1)按三份服务端文件的实际大小计算每个阶段累计收到的完整模型、引用、清除和模型字节数。重载期间应复用客户端会话数据。错配测试期间两个身体适配器各收一次刀剑模型，刀剑适配器收一次绵羊模型。两个客户端共需 28 个检查点。额外验证了 B 收到 1 B、重载多发一份、缺少或重复检查点时均会拒绝通过。这里的字节只统计编码模型，未计网络协议头或压缩。

[写入检查](../neoforge/src/verification/protected/WriteAudit.java)检查 JFR 记录和已知写入对照。普通刀剑也可能触发游戏引擎扩容 `DynamicUniformStorage` 的日志。只在调用栈同时命中该方法与日志框架、目标为控制台或标准日志时单独计数，客户端目录扫描仍检查日志内容。

| 阶段 | A 的结果 | B 的结果 |
| --- | --- | --- |
| 0、1 | 授权前为零，授权后 4 个目标、3 个完整模型共 43,461 B、1 个引用 | 零模型、零引用 |
| 2、3、4 | 单把刀从手上掉落，B 实际拾取并持有，之后移至刀架。复用原目标，累计字节不变。另一把同款刀没有标记 | 仅公开外观 |
| 5、6、7 | 关闭一只羊的变体后保留另一只。离开 320 格后释放全部目标，回来再收 43,461 B | 无新增数据 |
| 8、9、10 | 重载资源未重发模型。保留绑定仅删除授权时清空。重新授权后恢复 | 无新增数据 |
| 11 | A 退回标题后重连，重新收到 3 个模型和 1 个引用 | 全程在线，未收模型或引用 |
| 12、13 | 给两个身体通道发刀剑组，给刀剑发绵羊组。三方回退，再换回正确模型，恢复绘制 | 无新增数据 |

在原始对照中，普通模式和 Photon 开启官方 Colorwheel 的两个客户端都完成这 14 个阶段。普通模式下两端各扫描 1,301 个文件，Photon 各 1,312 个。每端均核对了 14 个写入对照点。测试加载前已知的模组 JAR 仅在文件哈希保持不变时跳过展开。无光影时 Doki、女仆和刀剑分别走共享网格，闪光等特殊层仍由宿主补画。Photon 下三方进入宿主光影提交，常规世界后端为 `colorwheel:indirect`。

加入 `-SessionIndirect -ExactReturn` 后另跑了原生和 Photon。A 在 Photon 的 14 阶段中对 Doki 会话模型各提交 965 次主画面和阴影，原生间接路径提交 1,009 次主画面。旧路径均为零。B 在两轮的受保护模型、引用、字节和绘制计数均为零。两端登出后无残留绑定或网格，每端各通过 14 个写入对照，Photon 各扫描 1,313 个文件，原生各扫描 1,302 个文件。计数为该次实测，随帧率变化。

`-SessionSolve` 在两只会话羊之外保留一只无绑定的公开角色。同一姿态缓冲同时容纳公开骨骼的 GPU 计算结果和会话外观的宿主矩阵。检查真实上传边界。原生间接模式观测到 A 共 572 个混合批次，Doki 会话外观 1,095 次主画面提交。Photon 下混合批次和会话提交分别为每阶段 506、979 次，主画面和阴影都满足。两种环境的 28 个观察点均与服务端对账，B 的模型、引用、字节和绘制仍为零。两个客户端的文件扫描和 JFR 写入检查均通过。计数随帧率变化。

第 12、13 阶段保持同一台相机和日照，移除已验证过的附魔闪光，待时域画面稳定后分别取五次测量的中位数。Photon 下从骨架错配恢复到授权模型，两只羊、女仆和刀架的目标颜色像素数量变化分别为 +217、+292、+525 和 +275。仅记录计数，不保存会话截图。

另用独立空库和配套 `local.ps1` 对三个通道逐一执行 `show / equip / show / revoke / show`，每个通道均观察到修订号 0 → 1 → 2。测试中的 B 未授权绑定和保留绑定撤权由隔离专服的测试写入器构造。

### 会话骨骼合成

在上面的双客户端场景中，另为 DokiMobs 放置一只始终使用公开外观的绵羊。以下命令单独运行，各自检查 14 个阶段、两个观察者的收包次数和字节、纹理与网格释放、写入审计及文件扫描。求解对照使用同一款三档铃铛和玉色刀鞘，避免把不同底色的亮度差归因于后端。普通示例保持原样。

```powershell
$pair = @{ Mods=$mods; SecondViewer=$true; ProtectedActors=$true; ExactReturn=$true; ViewerAHeapMiB=2048 }
$sh = @{ ClientMods=$shaderMods; ShaderPack=$photon }
& $actors @pair -SessionRig
& $actors @pair @sh -SessionSolve -SessionPbr
& $actors @pair @sh -SessionRig -SessionPbr
& $actors @pair @sh -RigReference -SessionPbr
& $actors @pair @sh -SessionCrowd -SessionPbr
& $actors @pair @sh -SessionJoints -SessionPbr
$pair.ViewerAHeapMiB = 2560
& $actors @pair @sh -SessionJoints -RigReference -SessionPbr
& $actors @pair -ClientMods $shaderMods -ShaderPack $complementary -RigReference -PackOptions @('RP_MODE=3','ENTITY_SHADOW=2')
```

| 选项 | 会话外观处理 | 本机 A 端抽查 |
| --- | --- | --- |
| `-SessionSolve` | 公开角色用 GPU，会话角色强制宿主矩阵 | Photon 主画面和阴影各 518 个混合批次，分别提交 989 次会话角色 |
| `-SessionRig` | 强制会话和公开角色都在 GPU 合成骨骼，无读回 | 原生间接主画面 1,047 次，Photon 主画面与阴影各 1,066 次 |
| `-RigReference` | 同时保留宿主参考，按部件读回姿态缓冲 | Photon 主画面和阴影各 918 次会话提交，Complementary 各 1,003 次 |
| `-SessionCrowd` | 四只同款铃铛按实际数量和上传量选择 | Photon 主画面和阴影各 2,049 次会话提交，铃铛走宿主矩阵，共享网格仍间接绘制 |

四部件铃铛的 95 骨宿主裁剪后只需 18 根。四实例的局部通道、作业、根变换与布局共需 4,020 B，已求得的矩阵只需 1,792 B。自动选择优先后者。数量与成本均由会话网格自身统计。公开角色的计算调度不算作会话模型已在 GPU 合成的证据。客户端可用 `-Ddokimobs.aic.skinCompute=false` 单独关闭会话骨骼计算。

另用 `-SessionJoints` 检查默认选择的另一种结果。这个开关启用四个同款自制发条模型，经由公开挂点增加配重、表盘、冠饰和腿部零件。14 个输出部件依赖 20 个节点。四实例计算输入是 764 + 4 × (112 + 20 × 40) = 4,412 B，宿主矩阵是 4 × 14 × 112 = 6,272 B，每阶段减少 29.7%。这是姿态数据量的比较。服务端对 A 发一份完整身体和三个引用，不会因为 GPU 在本地创建了四份姿态而下发四份模型。核对主画面和阴影都自动选用 GPU、阶段 5 对一只羊关闭 Doki 变体后都切回三实例的宿主矩阵、阶段 7 恢复四只后都回到 GPU。

Photon 的主画面与阴影各有 2,179 次发条模型提交，Complementary 各 2,057 次。再同时装入 YSM、TaCZ、DokiMobs、拔刀剑和女仆，用 `-SessionJoints -RigReference` 在 Photon 复测两个发条模型，强制计算并逐骨对照，主画面和阴影各 1,033 次。这里验证的是 DokiMobs 的会话网格。其他模组的提交路径分别记录。

读回检查涵盖位置、线性变换、可见性和退化标记。法线会受接近零的缩放影响，逐元素要求误差不超过 `0.00025 × max(1, |参考值|)`，另检查非退化法线列归一化后方向差不超过 0.0005。验收比较与性能计时分开。上述各轮中，A 的已使用会话骨架有五次释放，B 未接收模型或引用，未创建会话绑定。提交次数随帧率变化。

### 直接绘制与缺少 Colorwheel 的对照

以下沿用上面的 `$pair`。无光影时检查默认直接绘制，另以原生 Indirect 的计算路径回读旧版 FWS1。打开 Photon 并只安装 Iris 和 Sodium 时检查自动回退，不传强制关闭间接绘制的参数。

```powershell
& $actors @pair
& $actors @pair -LegacyActors -RigReference
$off = @{ ShaderPack=$photon; ClientMods=@($iris,$sodium); ExpectedBackend='flywheel:off' }
& $actors @pair @off -LabMaterials
& $actors @pair @off -Width 1280 -Height 720
```

默认直接绘制与 FWS1 回读均通过。缺少 Colorwheel 时实际后端为 `flywheel:off`，两端仍走宿主绘制。原深色刀鞘在 854 × 480 时标志色只增加 6 个像素，低于 8 个的验收线。这一次未通过屏幕检查。保留同一阈值和原刀鞘，在 1280 × 720 时标志色增加 15 个像素。同一机位、原分辨率改用求解对照的玉色刀鞘时增加 2,435 个像素。两次复测均通过所有 28 个收包检查点、JFR 审计和文件扫描。这里的屏幕检查只表示局部有对应标志色，不能据此推断完整的光照一致性。

### PostgreSQL 对照

在同一 Windows 测试机用 `-PgBin` 指向含 `initdb.exe`、`pg_ctl.exe` 的 PostgreSQL 二进制目录。脚本新建空库、生成一次性口令、只监听 `127.0.0.1`，仅将配置传给专服，并核对实际启动的后端。测试写入器与服务共用隔离的测试库，为了构造未授权绑定而使用写权限。实际部署的游戏服可按[读写权限说明](flywheel-aic-postgres.md)单独配置。

```powershell
& $actors -Mods $mods -SecondViewer -ProtectedActors -PgBin $pgBin -ExactReturn
```

无光影实测后端为 `POSTGRESQL`，完成上述 14 阶段。A 首次收到 43,461 B，离开跟踪后返回共收到 86,922 B，重载和撤权没有再发包体。两次连接均检查了 A 的重新安装，B 的模型、引用与字节数均为零。两端各验证 14 个写入对照点、1,301 个文件。脚本退出后确认数据库已关闭，未访问外部云实例。

### Photon 会话材质取样

`-SessionPbr` 将测试铃铛的非金属材质分为三档，保持 `_s.R/G/A` 为 61、10、255，令蓝通道为 0、160、255。测试模型另留两格未使用的标志色供文件扫描识别，刀鞘外层改用易识别的玉色。普通样本和网络格式保持原样。仅在 Photon v1.4 下使用此探针。

仅核对着色器里存在采样器会漏检错图。首次实测底图纹理名正确，法线与镜面纹理仍是默认的 1、2，变深的 6,154 个像素全部漏掉目标材质。绑定二维底图时同步通知 Iris 后，验证模组在真实的多重间接绘制前后读取 A 的深度，筛选此次绘制覆盖的像素，逐个核对 Photon 材质附件中的两组打包值，检查三张纹理的绑定和退役情况。

| A 的阶段 | 蓝 0 | 蓝 160 | 蓝 255 | 深度变化像素 |
| --- | --- | --- | --- | --- |
| 1 | 3,356 | 1,249 | 1,716 | 6,321 |
| 7 | 3,269 | 1,225 | 1,726 | 6,220 |
| 8 | 3,219 | 1,264 | 1,713 | 6,196 |
| 10 | 3,189 | 1,228 | 1,726 | 6,143 |
| 11 | 3,204 | 1,277 | 1,729 | 6,210 |
| 13 | 3,367 | 1,231 | 1,708 | 6,306 |

六次都匹配底图、法线和镜面纹理，三档像素之和均等于深度变化总数。重载、重连和重新绑定后验证了新纹理。A 在主画面和阴影各观察到 416 个混合批次。双端 14 阶段、28 次服务端对账通过，B 收到的模型数据为 0 B。两端各扫描 1,314 个文件、6,778 个归档条目和 382 张图，并核对 JFR 写入。没有保存会话画面。上述数字验证 DokiMobs 的 G-buffer 输入，不能据此推断女仆、刀剑或其他光影包的最终散射强度。

### 组合安装和轻量材质

另将 Flywheel-AIC、YSM-AIC、TaCZ-AIC、DokiMobs、拔刀剑、女仆和原版 Eyelib 一起安装，客户端再加官方 PAL、Iris、Sodium 和 Colorwheel。使用 Complementary Unbound r5.8.1 完成同样 14 个阶段。服务端执行了实体查询、主手标记和重复标记检查。A 从错误骨架切回正确模型时，两只羊、女仆和刀架四个屏幕区域的测试色计数分别变化 348、358、50 和 283。B 的模型和引用计数全程为零。每端检查了 5,532 个文件、8,970 个归档条目、1,354 张图及 14 个 JFR 写入对照点，另比对了 11 个未改动的输入 JAR。

五个下游同时安装时，最初两端均限制 1,450 MiB 的测试在 A 的资源重载期间耗尽堆，栈位于 Eyelib 的 JSON 读取。将重载端上限设为 2,560 MiB 后通过，另一端与专服仍为 1,450 MiB。这只是本机隔离场景的配置，不能推算整合包的最低内存。

```powershell
$full = @($fw, $tacz, $ysm, $eyelib, $doki, $blade, $maid)
& $actors -Mods $full -SecondViewer -ProtectedActors -ClientMods ($shaderMods + @($pal)) -ShaderPack $comp -PackOptions @('RP_MODE=3','ENTITY_SHADOW=2') -ViewerAHeapMiB 2560
& $actors -Mods $mods -SecondViewer -ProtectedActors -LegacyActors -ExactReturn
```

`-LegacyActors` 改用不带 PBR 的 FWS1。无光影双客户端首次传输 37,317 B，第二只绵羊复用引用。`-ExactReturn` 将跟踪外停留缩短到至少 24 tick，直接传回相同位置与视角。这一轮同样通过重载、撤权、重连、错误骨架和释放检查。

### 女仆已有本地 YSM 时

```powershell
& $actors -Mods ($mods + @($ysm)) -SecondViewer -ProtectedActors -YsmMaid -PgBin $pgBin -ExactReturn -ClientMods $shaderMods -ShaderPack $photon -ViewerAHeapMiB 2048
```

`-YsmMaid` 在服务端预选 `@example`，两端从各自 YSM 安装中读取本地示例。它不含测试用的信使外观。在 Photon 和回环 PostgreSQL 下逐帧按女仆 UUID 查询实际身体绘制。七个检查点结果如下。

| 阶段 | A | B |
| --- | --- | --- |
| 首次授权前、撤权后、收到错误骨架时 | 本地 YSM | 本地 YSM |
| 首次授权、再次授权、重连、恢复正确骨架 | 会话外观 | 本地 YSM |

A 的每个会话外观检查点都要求已绘制会话身体，且同帧没有再画本地 YSM。B 的模型、引用与字节数始终为零。两端各核对 1,313 个文件、14 个写入对照点。另在上述 `$full` 安装、SQLite 和 Complementary 下增加 `-YsmMaid -ExactReturn` 复验。两端的七个检查点结果相同，四个区域的测试色计数分别变化 311、234、105 和 8，每端仍通过 5,532 个文件及写入检查。角色重新创建和骨架不匹配只更新内存计数，不记录会话外观内容。测试报告同时保留了原始的文件写入检查和图像、归档扫描。

### 快速返回原机位

在带 Sodium 的光影环境曾复现以下情况。A 传送到 320 格外后很快回到相同机位，模型和引用都已到达，人物所在区块也已加载，但客户端可见区段数持续为零，生物和阴影提交都没有恢复。现在仅当安装 Sodium 且玩家一次移动超过有效视距时，在接下来的 60 tick 内检查视野。如果相机区块已到达、区段构建已完成且连续 6 tick 仍无可见区段，向世界渲染器请求一次可见性更新。该检查不会强制渲染实体、请求新区块或重载资源。

用 `-ExactReturn` 在 Photon 和全模组同装的 Complementary 下复验。两轮都完成了四个目标的移除和恢复。返回时 A 共收到 6 份模型、2 次引用、86,922 B，随后资源重载没有重复传输。B 的模型、引用与字节数始终为零。最终从错误骨架切回正确模型，Photon 两只羊、女仆、刀架四处的测试色计数变化为 351、282、793、36，Complementary 为 308、243、89、13。数值用于同一场景前后对照，不能直接比较不同光影包的颜色。
