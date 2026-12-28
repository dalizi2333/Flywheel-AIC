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
| FW_TARGET | `fwprobe:gear` |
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
- 每个游戏服务端在首个请求到达时延迟创建一个后台线程和一条连接。每页最多 128 个 UUID，最多取四种缺失资产，合为一条 SQL。按摘要复用最多 32 份模型。下载后复查绑定，游戏线程复核连接后每 tick 最多处理四项待发变化。客户端仍在帧边界切换资源。
- 数据库失联时丢弃失效连接，下一轮重新连接。约 15 秒未续期则在下一次检查回退，低 TPS 或积压会影响时效。已下发数据无法强制回收。暂时仅桥接一组适配器和内容 ID。同款物品共用外观。没有实现旁观者独立绑定、资产防提取、任意骨架或 PBR 通道。
- 测试只覆盖本地 PostgreSQL 17.12 和 NeoForge 内置服。未对实际云数据库、证书链、专用服或多人压测。单连接串行查询会累积云数据库网络延迟，规模部署前应测跨区往返和一轮刷新时间。

## 复测记录

本机 Java 路径在不开 HTTP 资产服务的情况下完成两次进世界及资源重载。稳态 240 帧，手持模型每帧绘制一次，网格无重复上传。停掉测试库后约 16 秒从 5,784 顶点退回 264 顶点。重启后恢复，再用 Java 撤权恢复宿主。过期写入被拒绝。

独立规模测试使用可丢弃的回环测试库。完成 init 后设置 `FW_REALM=bench-local`，运行 `java -cp $cp tools/JavaScale.java fixtures/mare-io.fwskin`。每次会写入 10 万个合成主体和 500 个调色板变体。先验证四份冷资产，再按已安装摘要顺序核对 782 页。一次实测耗时 1,415.5 ms，单页 P50 / P95 / P99 为 1.71 / 2.43 / 3.23 ms。计时不含造数、冷模型传输和 GPU 绘制。
