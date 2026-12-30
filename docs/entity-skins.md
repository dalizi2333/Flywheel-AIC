# 按实体和观察者选择本地外观

需按服主授权下发模型字节时，参见[受保护的生物和刀剑](protected-actors.md)。以下接口用于同步客户端已有外观的选择。

`dev.engine_room.flywheel.api.skin.EntitySkins` 面向已加载的游戏实体。接入模组决定何时切换和使用哪套外观。Flywheel-AIC 负责把选择同步给正在跟踪该实体的客户端。每只羊的选择彼此独立，无需为每只羊重新下发模型。选用同一外观的实体可以共享模型和纹理，姿态和动画仍按实例维护。

## 服务端选择

```java
var adapter = Identifier.parse("example:mob");
var fleece = Identifier.parse("example:golden_fleece");
// Called by the owning mod on the game server thread.
if (useVariant) {
    EntitySkins.select(sheep, adapter, fleece);
} else {
    EntitySkins.clear(sheep, adapter);
}
```

- 这是接入示例，标识符不指向第三方资产。对接 DokiMobs 时，由它按照自己的实体标志、概率和配置计算 `useVariant`。生成或读档时设置一次，在规则或标志变化时更新。
- 每个实体只允许一个适配器占用。重复设置、其他适配器抢写或清除、实体已移除时返回 false。更新成功返回 true。异步调用方应先切回服务端线程，重新按维度和 UUID 查找存活实体，检查自身授权和版本，再做决定。
- 选择跟随实体对象，不保存到存档。实体卸载、重新创建或切服后由接入模组重放。需要长期保存时由业务方保存策略。使用 `select` 时所有跟踪者看到同一选择。外部系统没有远程写入口。

## 同一只羊，不同玩家看到不同外观

```java
// Called once when setting up this sheep. The mod owns the in-memory lookup.
EntitySkins.bind(sheep, adapter, (entity, viewerId) ->
    allowedViewers.contains(viewerId) ? fleece : null);

// On the server thread after a permission change, refresh only the affected viewer.
allowedViewers.remove(player.getUUID());
EntitySkins.refresh(sheep, adapter, player);
```

- `bind` 安装规则，立即对现有跟踪者分别求值。以后玩家开始跟踪时重新求值。规则只读取接入模组已准备好的内存数据，不在回调里查库、改动实体或持有玩家连接。规则返回 `null`、抛出运行时异常或返回无效 ID 时，该玩家回退到宿主模型。
- 服务端 `currentFor(sheep, adapter, viewerId)` 仅查询规则结果，不代表玩家正在跟踪或已收到更新。服务端 `current` 只返回固定选择。客户端仍用 `current` 读取自己的结果。
- 改动规则依赖的数据后，接入方对受影响的在线跟踪者调用 `refresh`。它只向指定跟踪者或实体自身提交一次更新，未跟踪时返回 false。下次跟踪会读取最新规则。相同结果再次刷新也会发包，避免每帧或每 tick 调用。
- 同一适配器可用 `select` 换回统一选择，用 `clear` 移除规则并让当前跟踪者全部回退。停止展示不会删除客户端已有的资产。受保护资产仍须在下发前单独鉴权，并由会话资源管理逻辑负责释放。

## 客户端消费

```java
// During render-state extraction on the client thread.
var selected = EntitySkins.current(sheep, adapter);
var model = selected == null ? null : localCatalog.findReady(selected);
if (model != null) {
    // Use the host mod's own rendering integration.
}
```

`localCatalog` 表示接入模组自己的资源表。仅解析已注册且匹配实体类型的本地资源。缺失、未就绪、无权使用或不支持的选择应保留原版绘制。只有替换模型已成功提交时才跳过宿主绘制。提取时将选择写进渲染状态，避免异步绘制时访问游戏对象。接入模组若已自行同步实体标志，也可以按本地标志选模型，避免重复同步。

## 传输与验收

可选 play 通道 `flywheel:entity_skin_v1` 只传实体运行时 ID、UUID、选择或清除标记，及选择时的适配器和外观 ID。客户端按当前连接和 UUID 核对，避免实体数字 ID 重用。不会发送模型、动画、纹理、路径、脚本或许可证。初次追踪补发选择，后续在更换绑定、清除或显式刷新时发送。客户端通过未持久化的实体附件读当前值。没有选项时保留原版。

在开发实例运行 `./gradlew :flywheel-neoforge:runS0 -PentitySkinProbe=true`。探针新建独立平坦世界，用两只原版羊验证预选、跟踪、跨实例切换、重复设置、错误适配器写入和恢复。检查标记 `ENTITY_SKIN_INITIAL_PASS`、`ENTITY_SKIN_SWAP_PASS` 和 `ENTITY_SKIN_CLEAR_PASS`。随后给第三只羊在开始跟踪前绑定规则，分别为真实客户端与另一个测试 UUID 选择金色和银色羊毛 ID。定向撤销、恢复真实客户端的选择，检查第二个 UUID 的服务端查询结果保持不变，最后清除整条规则。对应标记为 `ENTITY_SKIN_VIEWER_INITIAL_PASS`、`ENTITY_SKIN_VIEWER_REVOKE_PASS`、`ENTITY_SKIN_VIEWER_RESTORE_PASS` 和 `ENTITY_SKIN_VIEWER_CLEAR_PASS`。

这项内置服测试中的第二个 UUID 没有独立网络连接。双客户端验收使用下面的独立探针。

## 专用服与两名观察者

在仓库根目录用 PowerShell 7、JDK 25 和已有图形桌面运行 [S2c 脚本](../neoforge/src/verification/s2c/run.ps1)。它通过 ModDev 准备测试环境，在 `neoforge/run/s2c/<随机目录>` 中启动一台只监听 127.0.0.1 的离线开发服和两套独立客户端。测试会启动两个游戏窗口，A 重连时重启该客户端。每轮使用新世界和新配置。

```powershell
.\neoforge\src\verification\s2c\run.ps1
```

本机 NeoForge 26.1.2.126、854 × 480、Windows x64 实测如下。两名观察者跟踪同一只原版白羊。测试模组只在提取渲染状态时把本地外观 ID 映射为羊毛颜色，服务端和客户端羊实体的同步颜色始终为白色。共享目录传递阶段信号、目标 UUID 和截图，外观通过游戏网络到达。包数按每个客户端进程对该羊调用 `Update.apply` 的累计次数统计，画面取自主帧缓冲。

| 阶段 | A 的画面与包数 | B 的画面与包数 |
|---|---|---|
| 首次跟踪 | 黄，1 | 品红，1 |
| 仅撤销 A | 白，2 | 品红，1 |
| 仅恢复 A | 黄，3 | 品红，1 |
| A 离开跟踪范围 | 实体消失，3 | 品红，1 |
| A 返回 | 黄，4 | 品红，1 |
| A 进程退出 | 服务端确认离线 | 品红，1 |
| A 以原 UUID 重连 | 黄，新进程 1 | 品红，1 |
| 全局清除 | 白，2 | 白，2 |

脚本检查三方完成标记和进程退出状态。每轮可见阶段共落下 14 张本地测试截图。该探针独立于生产模组，不加载第三方模型，不传输受保护的模型或纹理。数据库授权、资源回收和客户端存储检查见独立的 [TaCZ 专服双客户端验收](flywheel-aic-postgres.md#专服双客户端验收)。

## DokiMobs 资产边界

[旧公开分支](https://github.com/TT432/dokimobs/tree/fea347ae1daae8489959d1f405e91eca3a0692ae)标注 MIT，实体状态可参考 [EntityDokiData](https://github.com/TT432/dokimobs/blob/fea347ae1daae8489959d1f405e91eca3a0692ae/src/main/java/io/github/tt432/dokimobs/data/EntityDokiData.java)。[CurseForge 发行许可](https://www.curseforge.com/minecraft/mc-mods/dokimobs/license)和 [Modrinth](https://modrinth.com/mod/dokimobs/) 标注保留全部权利。[单独发布的羊模型](https://www.patreon.com/u94643123/posts/dokimobs-sheep-138715986)另见[作者使用协议](https://www.patreon.com/cw/u94643123)。发布转换资产、服务端下发或打包前需核实目标版本的明确授权。本测试仅使用虚构 ID。
