# Flywheel-AIC 资产管理

随服运行的 Java 服务直接访问 PostgreSQL。这里的 `schema.sql` 随模组打包，`Manage.java` 是独立的 Java 25 管理工具。部署和权限见[随服资产服务](../../docs/flywheel-aic-postgres.md)。

其他模组可以使用 [EntitySkins](../../docs/entity-skins.md) 按实体选择本地外观。此接口没有启动额外服务或要求访问数据库。
