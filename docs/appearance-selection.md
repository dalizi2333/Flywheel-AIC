# 角色和逐枪外观

适用于 Minecraft 26.1.2 NeoForge 上的[配套构建](aic-install.md)。玩家在客户端打开衣橱，服务器确认他可以选择的项目和手上物品的身份。服务器发出与原有强制外观相同的[会话更新](session-skins.md)。客户端不需要安装服主的模型包。

## 玩家操作

| 入口 | 本地 | 服务器 |
| --- | --- | --- |
| `/ysm_skins` | 在 `config/yes_steve_model/custom/<目录>/ysm.json` 发现模型，支持搜索、翻页、纹理组、3D 预览、应用并记住、恢复原版 | 查看本人获准的外观，应用后右卡显示当前会话 |
| 主手持枪执行 `/tacz_skins` | 从 `config/tacz_aic/skins/<枪命名空间>/<枪路径>/` 读取 PNG 或 FWS1/FWS2，兼容的整模可以带 PBR。拖动旋转，滚轮缩放。保留枪上现有的附件 | 选择目标枪的外观。应用前只收目录名称，应用后显示服务器实际送到的模型 |

两个命令都有默认未绑定的按键。F3 + T 重新扫描本地文件。服务器菜单会在服主强制指定时锁定。清除服务器自选需要服务端确认。未被允许的模型不会为试穿提前发给客户端。

TaCZ 的本地资源包位置为 `assets/<枪命名空间>/tacz_aic/skins/<枪路径>/<名称>.fwskin`，同位置也可放单张 PNG。PNG 只替换枪身纹理，最大 256 × 256。整模按宿主刚性部件名称匹配，透明部件和配件由原枪控制。服务器资源包不参与本地选择目录。相同路径优先使用本地配置目录的文件。

玩家亲自确认的本地角色偏好写入 `config/yes_steve_model/active.txt`，本地逐枪偏好写入 `config/tacz_aic/finishes.txt`，只包含公开的物品编号和本地相对路径。服务端角色和枪械选项另由服务器记忆，不进入这两个文件。

## 服主提供选项

先按[本地管理](asset-database.md#管理本地角色)配置 JDK 25、数据库驱动、`$cp`、`$game`、`$id` 和 `$tool`。以下 PowerShell 示例在**单独的管理终端**执行。数据库管理环境变量不应意外改变游戏进程的适配器配置。PostgreSQL 写入端省略 `--local $game`，使用[数据库连接设置](flywheel-aic-postgres.md)和独立的管理账号。游戏读账号仍只需要查询权限。

```powershell
$env:FW_ADAPTER = 'ysm:avatar'
$env:FW_TARGET = 'ysm:active'
java -cp $cp $tool --local $game --choice mare_io show $id
java -cp $cp $tool --local $game --choice mare_io equip $id 0 ./character.fwavatar

$env:FW_ADAPTER = 'tacz:display'
$env:FW_TARGET = 'fwprobe:gear'
java -cp $cp $tool --local $game --choice sunset equip $id 0 ./finish.fwskin
java -cp $cp $tool --local $game --choice sunset show $id
```

- 使用自己的枪 ID 代替测试宿主 `fwprobe:gear`，可向指定玩家手中的该类枪提供一个选项。只有实际确认的那一把枪会使用它。若只允许某一把，填 `flywheel:instance/<物品 UUID>`。同名选项优先取该物品的精确项。
- `--choice` 后是 1 到 40 位小写字母、数字、点、短横或下划线，首位为字母或数字。每次菜单最多返回 48 项。单个选项有自己的修订号。首次写入用 0，后续写入先查 `show`。导入[已编译的本地服务器资产](minecraft-asset-hosting.md)可使用相同前缀的 `equip-index`。
- `--choice sunset unbind $id 1` 撤下该项。`--choice sunset revoke $id 1` 同时撤掉此玩家对同一资产摘要的授权及关联绑定。替换选项会更新版本，旧偏好失效，需要重新选。删去直接绑定时，仍有效的原自选可恢复。
- 省略 `--choice` 的 `equip` 对本人角色或指定物品编号设置强制外观。请使用**精确实例编号**指定某一把枪。枪型级的普通绑定仅适用于显式配置的旧内容模式。取消强制使用该直接绑定的修订号执行 `unbind`。
- 服务器默认启用本人角色和已注册的物品宿主。自定义 `FW_ADAPTER` 与 `FW_TARGET` 会选择旧的指定范围。此时逐枪模式需要 `FW_ITEM_INSTANCES=true`，合并角色适配器需要 `FW_PLAYER_AVATARS=true`。不启用逐实例模式时无法在界面给武器分配新编号。

## 边界

1. 打开菜单只返回名字、当前选择和短期操作凭据。持枪时服务器依据实际物品、枪型、数量、热键栏和当前槽检查目标，首次可给未标记的单件枪分配 UUID。物品上的公开编号本身没有阅读资产的权限。丢弃、拾取、查看他人手持时仍按观察者各自的授权查询。
2. 选项使用 `SkinChoices.key(scope, label)` 得到的独立绑定键，无需迁移数据库结构。菜单凭据限当前连接、目前目标、同一槽和相同的可选集合，最长两分钟。提交时重查数据库和持有关系。浏览时若被换枪或修订，请刷新或重新打开。
3. 玩家偏好保留在服务器玩家数据中，只记作用范围、选项名和修订号，不能用来恢复授权。每次实际解析都查当前授权，直接指定优先，即便指定资产缺少授权也不会退回其他服务器选项。慢读取结束后再复核授权。切换数据库不会从本地文件重新发放购买资格。
4. 客户端收到的远端模型、像素和渲染对象驻留会话内存。关闭预览释放独立资源，撤权、离开跟踪范围和断线按目标释放。模型在客户端渲染期间可以被拥有该机器控制权的人读取。此功能只约束正常模组的分发与持久化行为。
