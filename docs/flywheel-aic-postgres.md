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
- 已在本地 PostgreSQL 17.12 上测试 NeoForge 内置服和双客户端专服。实际云数据库、证书链和多人负载压测仍待验证。单连接串行查询会累积云数据库网络延迟，规模部署前应测跨区往返和一轮刷新时间。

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

Windows 下使用 PowerShell 7.4 或更新版本、JDK 25、Node.js 22.2 或更新版本、PostgreSQL 17 的本地二进制文件和可用的图形桌面。先构建 [TaCZ 26.1.2 Fork](https://github.com/dalizi2333/TaCZ_Renovated/commit/c73735ddca2912e700124df360bc3c726097a5a0) 的模组 JAR。以下命令假设两个仓库位于同一父目录。指定实际 JAR 和 PostgreSQL 的 bin 目录。不要设置已有的游戏服数据库连接变量。

```powershell
node ../TaCZ_Renovated/src/probe/make-gear.mjs 1 build/fixture
node tools/skin-service/make-mare.mjs build/fixture/mare-io.fwskin
./neoforge/src/verification/protected/run.ps1 `
    -Asset build/fixture/mare-io.fwskin `
    -TaCZJar '../TaCZ_Renovated/build/libs/tacz-1.1.8+neoforge.26.1.2.R3-hotfix4.jar' `
    -HostPack build/fixture/tacz/fwprobe `
    -PgBin 'C:/Program Files/PostgreSQL/17/bin'
```

脚本在 `neoforge/run/s2c/<随机目录>` 内创建独立的世界、客户端和临时数据库。测试服与数据库只监听 127.0.0.1。测试服使用离线 UUID，只验证分发逻辑，不验证公网身份认证。只有专服获得测试库凭据，测试探针需要向新库写入样本和授权。运行结束后停止数据库，保留测试目录供复核。客户端仍会保存正常的模组文件、日志和配置。探针不截图，JFR 只记录写入元数据和调用栈。TaCZ 的 `@OnlyIn` 迁移提示会打断自动进服，因此只在新建测试实例中关闭启动警告页面，日志仍保留。实测四次主动退出时服务端均记录了 `Connection reset`。每次客户端都先完成资源释放检查，进程退出码为 0，专服确认离线后才允许同 UUID 重连。

## 复测记录

本机 Java 路径在不开 HTTP 资产服务的情况下完成两次进世界及资源重载。稳态 240 帧，手持模型每帧绘制一次，网格无重复上传。停掉测试库后约 16 秒从 5,784 顶点退回 264 顶点。重启后恢复，再用 Java 撤权恢复宿主。过期写入被拒绝。

独立规模测试使用可丢弃的回环测试库。完成 init 后设置 `FW_REALM=bench-local`，运行 `java -cp $cp tools/JavaScale.java fixtures/mare-io.fwskin`。每次会写入 10 万个合成主体和 500 个调色板变体。先验证四份冷资产，再按已安装摘要顺序核对 782 页。一次实测耗时 1,415.5 ms，单页 P50 / P95 / P99 为 1.71 / 2.43 / 3.23 ms。计时不含造数、冷模型传输和 GPU 绘制。
