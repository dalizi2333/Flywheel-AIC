# Flywheel-AIC 资产库

使用 Minecraft 26.1.2 与 NeoForge。常规安装只要放入模组并启动。SQLite 和 PostgreSQL 驱动已内嵌在 Flywheel 的 NeoForge JAR 中。无需单独启动资产进程。显示角色或枪械还需要对应的 YSM 或 TaCZ 适配器。

## 哪些数据放在哪里

| 运行环境 | 选择与作用域 |
| --- | --- |
| 客户端 | 启动时初始化游戏目录下的 `flywheel-aic/skins.sqlite`，保存主人主动导入的本地资产。联网收到的受保护模型只在当前会话内存中使用 |
| 单人内置服 | 使用同一份本地库和 `default` 服组。同一实例里的不同存档共享本地主人的库。即使配置了 PostgreSQL，也不会读取它的凭据或连接它 |
| 独立服务器 | 默认使用该实例的 SQLite。多个进程需要共享资产时，可显式开启 PostgreSQL 并使用相同服组 |
| 管理工具 | `--local 游戏目录` 操作指定实例的 SQLite。省略时只按环境变量连 PostgreSQL，连不上就报告失败。工具不会猜测专服当前使用哪一份库 |

库中保存模型、按观察者授予的摘要权限和展示目标的绑定。[本机模型扫描和数据包编译](minecraft-asset-hosting.md)使用独立的可重建索引，不会把现有模型目录自动导入授权库。默认目标是玩家自己的 `ysm:active`，其他玩家外观和逐物品展示请按[适配器设置](flywheel-aic-postgres.md#启用)开启。库存数据由物品宿主管理。

## 可选的外部库

独立服首次启动会在 `config/flywheel-aic.toml` 写入模板，不覆盖已有文件。未配置时即可使用 SQLite。明确禁用外部库可在 `[database]` 下写 `enabled = false`。若目录只读，仍可通过环境变量设置。以下示例供已[建表并分配读取权限](flywheel-aic-postgres.md#管理工具)的专服使用。

```toml
[database]
enabled = true
host = "db.example.org"
port = 5432
database = "flywheel"
username = "reader"
password = "" # 建议用 FW_PG_PASSWORD 注入
realm = "survival"
rootCert = "C:/certs/root.crt"
```

- 开关优先顺序为 `FW_PG_ENABLED`、TOML 的 `enabled`、旧配置是否设置了 `FW_PG_HOST`。因此模板中的 `enabled = false` 默认保持注释。开关值用 `true` 或 `false`。
- `FW_PG_HOST`、`FW_PG_PORT`、`FW_PG_DATABASE`、`FW_PG_USER`、`FW_PG_PASSWORD`、`FW_PG_ROOT_CERT`、`FW_REALM` 分别覆盖同一字段。配置不会回写环境里的密码。不要把带凭据的配置发给客户端。
- `realm` 同时用于本机和远端查询，限 1 至 64 位小写字母、数字、点、下划线或短横线，默认 `default`。不同的库即使使用相同名字也不会合并。
- 仅字面值 `127.0.0.1` 用于无 TLS 本机开发。其他主机名（含 `localhost`）使用 `verify-full`，同时验证证书链和主机名。未指定 `rootCert` 时使用 JDBC 驱动的默认路径。日常运行使用只读账号，`FW_PG_INIT` 保持关闭。

## 查看状态与恢复

在服务端日志查找 `Flywheel-AIC asset service started`。后台线程在第一批查询前完成选库，不在游戏 tick 里等待数据库。

| 日志 | 处理 |
| --- | --- |
| `SQLITE` | 正常使用本机库 |
| `POSTGRESQL` | 已成功连接并检查三张表的读取权限 |
| `SQLITE_FALLBACK` | 外部配置无效或启动检查失败，当前进程使用本地库。查看同一时间的错误警告，检查配置、登录、证书和读取权限 |

**远端不可用时专服可以继续启动。降级不会继承远端授权，只承认本地库已有的独立授权。降级期间的本地更改不会自动同步，重启切回后可能缺失数据。** 修复远端后先核对两边的绑定、授权和本地变更，再重启专服，确认日志切回 `POSTGRESQL`。不要把本地库当作远端镜像直接覆盖。连接后运行中失联只重连原后端，已有授权随租约到期清除。修改配置后也需重启。若本地库本身无法打开，请先检查目录写权限和版本，保留原文件。

## 管理本地角色

需要 JDK 25。以下 PowerShell 命令从仓库根目录运行。`$game` 指向含 `mods` 的实例目录，勿填 `saves` 或数据库文件名。`$id` 应为游戏内该玩家的 UUID。管理端 classpath 含生产模组、SQLite JDBC 3.55.0.0、SLF4J API 2 和 Gson 2.13.2。独立驱动可以从模组的 `META-INF/jarjar/` 取出。游戏内不需要解压。

```powershell
$game = 'D:/Games/Instance'
$id = '380df991-f603-344c-a090-369bad2a924a'
$cp = "$game/mods/flywheel-neoforge-1.0.7-mc26.1.jar;D:/tools/lib/*"
$tool = 'tools/asset-service/Manage.java'
java -cp $cp $tool --local $game show $id
java -cp $cp $tool --local $game equip $id 0 './my-character.fwavatar'
java -cp $cp $tool --local $game show $id
java -cp $cp $tool --local $game revoke $id 1
```

新绑定从版本 0 开始。每次修改传入上次 `show` 返回的版本，成功后加一。只取消当前目标用 `unbind`，移除该观察者对整个摘要的授权及相关绑定用 `revoke`。两者都保留主人导入的模型。显式 `equip` 导入文件，[`equip-index`](minecraft-asset-hosting.md#明确导入与授权) 可导入已确认摘要的数据包产物。角色支持已打包的 FWY1/FWY2，物品使用 FWS1/FWS2，具体大小与能力检查沿用[会话协议](session-skins.md)。在专服使用其他服组时，管理终端需设置相同的 `FW_REALM`。工具不读取服务器 TOML。

## 本机复测

在仓库根目录用 JDK 25、PowerShell 7.4 及配套开发构建运行。测试在独立游戏目录创建新世界。示例中的 `$avatar`、`$ysm`、`$tacz` 分别指向自己有权使用的 FWY2 文件、YSM 和 TaCZ 的 NeoForge JAR。

```powershell
./gradlew.bat :flywheel-neoforge:test :flywheel-common:test
./neoforge/src/verification/database/singleplayer.ps1 -Asset $avatar -YsmJar $ysm
./neoforge/src/verification/database/restart.ps1 -PgBin 'C:/Program Files/PostgreSQL/17/bin'
$test = @{ Asset = $avatar; YsmJar = $ysm; TaCZJar = $tacz; Selector = $true }
./neoforge/src/verification/protected/run.ps1 @test -LocalStore SQLite
./neoforge/src/verification/protected/run.ps1 @test -LocalStore Fallback
```

- [单人脚本](../neoforge/src/verification/database/singleplayer.ps1)只导入一次。两次启动、两个世界分别验证 20 次连续角色绘制观测。第二次写入无效的外部配置，检查内置服仍读取主人库。在线撤权后连续 20 次确认模型不再活跃。
- [专服重启脚本](../neoforge/src/verification/database/restart.ps1)使用 PostgreSQL 17 的回环实例。移除开发版类目录和外部驱动，只让 NeoForge 从 `mods` 加载正式 Flywheel JAR。首次连接失败后开服，恢复 PostgreSQL 时检查原进程没有登录。第二次启动使用相同配置进入远端，第三次关闭外部库。三个进程合计一次远端登录，SQLite 文件摘要保持不变。专服测试用临时管理账号建表，正式部署应预先建表并改用只读账号。
- [双客户端脚本](../neoforge/src/verification/protected/run.ps1)使用空配置或指向不可连接的本机端口。检查日志、选择器、撤权与重连。A 收到两份 104,452 字节的测试角色，B 收到零字节。对比入服前、阶段间及退出后的客户端 SQLite 文件摘要，检查旁文件，同时扫描客户端目录和 JFR 文件写入。范围见[审计边界](flywheel-aic-postgres.md#如何复测)。
- 在 [S3 的工作台和附件组合](s3-acceptance.md)上加 `-LocalStore Fallback`。本机分别配置枪身和角色权限，外部端口不可用。用 Photon v1.4 切换光影，分别撤销枪身和角色，再重连。八阶段中 A 收到三份 FWS2 和三份 FWY2，共 508,458 字节，B 收到零字节。工作台重用 3 个缓冲绘制 8 次授权枪身，撤权后缓冲释放。两端本地库摘要保持不变。
- 用 FWS2 枪身、公开宿主目录和 TaCZ 构建运行 `-LocalStore SQLite -Tracking`。这轮没有外部数据库。B 带枪走出跟踪范围时 A 释放贴图，B 返回和 A 重连各触发一次重新下发。十三阶段合计 A 收到 325,170 字节、三次清除，B 始终为零。30 次客户端库摘要检查和三个 JVM 的写入审计都通过。
- [双服交接](item-handoff.md#复测双服交接)加 `-Tls` 后，在临时 PostgreSQL 上对照错误证书链、错误主机名和有效证书。[恢复检查](../neoforge/src/verification/database/DatabaseRecovery.java)用独立测试角色触发登录失败，检查本机与远端各自的资产和权限。恢复登录后旧服务继续使用本地库，新启动的服务读取远端。再撤掉读取权限，查询按预期失败。恢复权限之后关闭测试连接并拒绝下一次登录，观察到连接失败和认证失败。重新放行后同一服务继续读 PostgreSQL，期间没有查询本机授权。此项重启的是资产服务实例，未使用托管云数据库。
