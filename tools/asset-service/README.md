# Flywheel-AIC 资产管理

Java 25 管理工具 `Manage.java` 加 `--local 游戏目录` 时管理 [SQLite 本地库](../../docs/asset-database.md)，省略该选项时只连接 [PostgreSQL](../../docs/flywheel-aic-postgres.md)。两套建表脚本 `sqlite.sql` 和 `schema.sql` 随模组打包。管理工具不会根据专服的降级状态改变写入目标。

其他模组可以使用 [EntitySkins](../../docs/entity-skins.md) 按实体选择本地外观。此接口没有启动额外服务或要求访问数据库。
