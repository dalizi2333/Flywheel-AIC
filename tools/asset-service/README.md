# Flywheel-AIC 资产管理

Java 25 管理工具 `Manage.java` 加 `--local 游戏目录` 时管理 [SQLite 本地库](../../docs/asset-database.md)，省略该选项时只连接 [PostgreSQL](../../docs/flywheel-aic-postgres.md)。两套建表脚本 `sqlite.sql` 和 `schema.sql` 随模组打包。管理工具不会根据专服的降级状态改变写入目标。

用 `--choice 名称` 管理[玩家自选、逐枪外观与强制指定](../../docs/appearance-selection.md)。客户端不会通过菜单获得数据库凭据。

开发套件中的 [local.ps1](local.ps1) 会从相邻的 `../mods` 和 `lib` 读取本地工具依赖。源码工作区传入[本地管理示例](../../docs/asset-database.md#管理本地角色)中的类路径。例中 `$game` 为游戏目录，`$id` 为玩家 UUID，环境变量指向要管理的适配器和目标。

```powershell
./tools/asset-service/local.ps1 -Classpath $cp -Choice dusk $game show $id
```

省略 `-Choice` 查询直接绑定。套件内使用 `./operator/local.ps1`，可省略 `-Classpath`。脚本仅操作指定目录的 SQLite，外部数据库继续使用 [PostgreSQL 管理端 Java 命令](../../docs/flywheel-aic-postgres.md#管理工具)。

管理端可用 [PackParts.java](PackParts.java) 把作者自己的分组 OBJ 和 PNG 打包成 FWS1 或 FWS2。用 [受保护生物与拔刀剑](../../docs/protected-actors.md)中的 `/aic_target` 查询实体或主手物品目标。管理员通过 `FW_ADAPTER` 和 `FW_TARGET` 指定要管理的单个目标，按观察者 UUID 操作授权。

其他模组可以使用 [EntitySkins](../../docs/entity-skins.md) 按实体选择本地外观。此接口没有启动额外服务或要求访问数据库。
