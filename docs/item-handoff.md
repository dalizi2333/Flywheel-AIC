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
- 两端分别调用生产 `SkinRegistry.resolveTargets`。测试用 JDBC 记录器捕获 `PostgresSkinStore` 在 `executeQuery` 前绑定的参数，核对观察者、目标、空的旧摘要、绑定服组、适配器和授权服组。两行 `ITEM_HANDOFF_PASS` 应显示不同的 `realm` 和 `viewer`，相同的 `target`。

默认模式在执行 SQL 前停止，不模拟授权结果。它覆盖单件物品持久化和查询参数。[现有双服演练](flywheel-aic-postgres.md#跨服重连与两把枪同时授权)分别在两个世界创建同 UUID 的物品。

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

本机使用 PostgreSQL 17.12 和 JDBC 42.7.15 通过六次双观察者查询及 27 次写入拒绝检查。这里验证了生产查询和数据库角色权限，未覆盖托管库、远端 TLS、数据库行级隔离或游戏内真实跨服转手。
