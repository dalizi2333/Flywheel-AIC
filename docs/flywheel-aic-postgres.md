# Flywheel-AIC · 随服资产服务

NeoForge 游戏服务端随世界启动和关闭 Java 资产服务。单人和普通专服默认使用 [SQLite 本地库](asset-database.md)。多台专服可以用 JDBC 直连同一个 PostgreSQL，玩家只需连接游戏服。仅选择客户端已有实体外观时，可直接使用 [EntitySkins](entity-skins.md)。

## 启用

1. 在测试实例使用 Minecraft 26.1.2、NeoForge 26.1.2.126 和 JDK 25。用 `./gradlew :flywheel-neoforge:jar` 构建的模组内嵌 PostgreSQL JDBC 42.7.15 和 SQLite JDBC 3.55.0.0。勿将独立驱动 JAR 放进 mods。要复测齿轮，请同时安装配套的 TaCZ 构建，并把测试包中的 `fixtures/tacz/fwprobe/` 复制到实例的 `tacz/fwprobe/`。
2. 准备一个 PostgreSQL 数据库。在服务端配置下表环境变量。每台游戏服使用相同的数据库和服组名。游戏服用只读账号。首次建表、发布和撤权使用独立管理终端。凭据由运行环境注入，不要放入资源包和客户端启动配置。
3. 先用下面的 Java 管理工具初始化和发布。启动专服后确认日志中显示 `POSTGRESQL`。若启动时连接或权限检查失败，专服将使用本机 SQLite 直至重启，本地变更不会自动同步。内置服始终使用本地库。

| 环境变量 | 用途 |
| --- | --- |
| FW_PG_ENABLED | 可选，`true` 或 `false`，优先于 TOML 的 `enabled` |
| FW_PG_HOST | 未指定开关时保留旧版自动启用行为。使用云数据库证书中的 DNS 主机名。仅 127.0.0.1 使用无 TLS 本机测试连接 |
| FW_PG_PORT | 默认 5432 |
| FW_PG_DATABASE | 数据库名，限 ASCII 字母、数字、下划线、短横线 |
| FW_PG_USER、FW_PG_PASSWORD | 游戏服访问三张表只需 SELECT 权限。管理终端另配能初始化或写入的账号 |
| FW_PG_ROOT_CERT | 远程强制 sslmode=verify-full。按供应商要求设置根 CA 文件路径，未设时使用驱动默认根证书路径 |
| FW_REALM | 服组标识，例如 `survival`。1 至 64 位小写字母、数字、点、短横线或下划线 |
| FW_ADAPTER | `tacz:display` 或 `ysm:avatar`，后者见 [YSM 会话角色](#ysm-会话角色) |
| FW_TARGET | 角色用 `ysm:active`。物品用宿主内容 ID，例如 `fwprobe:gear`。逐实例模式的管理终端使用实例目标 |
| FW_ITEM_INSTANCES | 游戏服可设为 `true` 启用逐物品授权。默认 `false`，按内容 ID 下发 |
| FW_ITEM_OBSERVERS | 仅逐物品模式生效，默认 `true`。按观察者查询地上和其他玩家手中的已标记物品。设为 `false` 限于持有者 |
| FW_PLAYER_AVATARS | 默认 `false`。主适配器为物品时，设为 `true` 额外启用 `ysm:avatar`。主适配器已是角色时无需设置 |
| FW_AVATAR_OBSERVERS | 默认 `false`。启用角色适配器后可设为 `true`，按观察者查询跟踪范围内的其他玩家 |
| FW_PG_INIT | 默认关闭。仅开发库可设为 true，使首次查询前自动建表，要求 DDL 权限。生产部署建议一次性执行 init |

## 管理工具

在管理端准备 JDK 25、生产模组及独立的 PostgreSQL 驱动。示例使用测试包的 `operator` 目录和一份自己有权使用的武器皮肤。管理工具不读专服的 TOML，请在该终端设置数据库、服组和目标变量。远端初始化只需一次。实际修改前先用 `show` 读取当前版本。若要修改本地库，请参照 [SQLite 命令](asset-database.md#管理本地角色)显式指定实例。

```powershell
$cp = 'mods/flywheel-neoforge-1.0.7-mc26.1.jar;operator/lib/*'
$id = '380df991-f603-344c-a090-369bad2a924a'  # 替换为目标玩家 UUID
java -cp $cp operator/Manage.java init
java -cp $cp operator/Manage.java show $id
java -cp $cp operator/Manage.java equip $id 0 './my-item.fwskin'
java -cp $cp operator/Manage.java show $id
java -cp $cp operator/Manage.java revoke $id 1
```

Linux 下 classpath 分隔符改为 `:`。源码中的管理工具在 `tools/asset-service/Manage.java`。事务内发布资产、授予访问权并绑定到目标。revoke 撤销该主体对当前摘要的授权，清空该主体使用相同摘要的全部目标。版本冲突时回滚，重新读取状态后再决定是否修改。服组隔离由应用层执行，数据库账号本身仍需受信任，管理员不能将其交给普通玩家。

## 运行边界

- Java 服务使用 fw_asset、fw_entitlement、fw_binding 三张表。受信的服主凭据与渲染客户端分离。每台游戏服独立缓存。仅查询协商了安装和撤销通道的在线玩家。每轮结束后按 20 tick 的检查周期发起下一轮，空服不查数据库。
- 每个游戏服务端在首个请求到达时延迟创建一个后台线程和一条连接。每页最多 128 个玩家与目标组合，最多取四种缺失资产，合为一条 SQL。按摘要复用最多 32 份模型。下载后复查绑定，游戏线程复核连接后每 tick 最多处理四项待发变化。客户端仍在帧边界切换资源。
- 数据库失联时丢弃失效连接，下一轮重新连接。约 15 秒未续期则在下一次检查回退，低 TPS 或积压会影响时效。已下发数据无法强制回收。主适配器和宿主内容 ID 仍各配置一个，可同时启用角色适配器。默认同款物品共用外观，逐实例模式可单独授权。物品可选 [FWS2 材质](session-skins.md#fws2-物品材质)，角色可选 FWY2，均须先升级共享库的读取端。物品仍要求兼容宿主骨架。
- 已在本地 PostgreSQL 17.12 上测试 NeoForge 内置服和双客户端专服。实际云数据库、证书链和多人负载压测仍待验证。单连接串行查询会累积云数据库网络延迟，规模部署前应测跨区往返和一轮刷新时间。

## YSM 会话角色

适配器 `ysm:avatar` 默认绑定本机玩家 `ysm:active`，可选按观察者替换其他玩家。服务端安装含 PostgreSQL 驱动的 Flywheel-AIC。客户端安装配套 Flywheel-AIC 与 [YSM 26.1.2 分支](https://github.com/dalizi2333/YesSteveModel/tree/codex/26.1.2-gpu-vertices/neoforge)，可不装任何本地模型。单独启用角色时两端无需 TaCZ。

### 准备与授权

用有权使用的本地 YSM 目录作为输入。[打包器](../tools/asset-service/PackAvatar.java)读取 `ysm.json` 的宽高、`files.player.model.main`、`arm` 与 `files.player.texture[0].uv`。路径必须在模型目录内。仅打包 Bedrock 1.12.0 单几何、父骨在前、逐面整数 UV 的立方体子集，含可选方块旋转。身体和手臂共用一张 ARGB8 底图。默认输出 FWY1，忽略附图、物理和动作。两版均不传封装的 .ysm、任意网格、脚本、Molang、控制器或原始配置文件。

在仓库根目录使用 JDK 25。先在管理终端设好上表数据库变量和 `FW_REALM`，准备本地 Gson 2.13.2 和 JDBC 文件。Gson 只用于离线打包。游戏服和管理终端应使用相同的适配器、目标和服组。

```powershell
$env:FW_ADAPTER = 'ysm:avatar'
$env:FW_TARGET = 'ysm:active'
$env:FW_ITEM_INSTANCES = 'false'
$fw = 'neoforge/build/libs/flywheel-neoforge-1.0.7-mc26.1.jar'
$admin = "$fw;tools/postgresql-42.7.15.jar"
$id = '380df991-f603-344c-a090-369bad2a924a'  # 替换为玩家 UUID
java -cp "$fw;tools/gson-2.13.2.jar" tools/asset-service/PackAvatar.java ./model build/fixture/mare-io.fwavatar
java -cp $admin tools/asset-service/Manage.java init
java -cp $admin tools/asset-service/Manage.java show $id
java -cp $admin tools/asset-service/Manage.java equip $id 0 build/fixture/mare-io.fwavatar
# 观察角色后按实际版本撤权
java -cp $admin tools/asset-service/Manage.java revoke $id 1
```

### 选择 FWY2 材质和动作

在打包命令最后增加 `--advanced`。至少提供下列一组数据，整个文件仍须在 5,125 至 180,224 字节内。打包器用客户端解码器复核成品后才写文件。使用同一套 `Manage.java`、`ysm:avatar` 及摘要授权，切换版本或修改任一通道后须按新摘要授权。

- `files.player.texture[0]` 的 `normal` 和 `specular` 必须成对，尺寸与 `uv` 完全相同。附图按线性数据使用，保留 alpha。接收队列和驻留预算均计入两张附图。
- 模型根目录的 `flywheel.physics.json` 可提供 1 至 32 个视觉弹簧。`tip` 为 Bedrock 绝对像素坐标，不能和枢轴重合。`limit` 为 0.01 至 80 度。刚度上限 10000，阻尼和重力上限 1000。离线打包不转换 `files.player.physics` 的本地关节和碰撞体，遇到该字段会拒绝高级打包。
- 根目录的 `flywheel.motion.json` 可提供 1 至 32 条加法正弦轨道。`trigger` 可取 ALWAYS、IDLE、WALK、CROUCH、PREVIEW。周期为 2 至 1200 tick，相位为 [0,1) 个周期，局部 XYZ 振幅各至多 45 度。两类轨道都必须指向身体骨骼，同类内骨名不可重复。以下分别为两个文件的示例。

```json
{"version":1,"springs":[{"bone":"Tail","tip":[-0.55,11.2,4.88],"limit":12,"stiffness":220,"drag":25,"gravity":1.2}]}
```

```json
{"version":1,"motions":[
  {"bone":"RightEar","trigger":"IDLE","period_ticks":40,"phase":0,"degrees":[12,0,0]},
  {"bone":"LeftEar","trigger":"PREVIEW","period_ticks":40,"phase":0,"degrees":[0,0,20]}
]}
```

FWY2 沿用 FWY1 的几何段，将魔数末字节改为 ASCII 2。手臂段后是一个标志字节。按位 1、2、4 依次追加两幅同尺寸 ARGB8 像素、弹簧和动作。轨道数和 ASCII 骨名长度各占一字节，弹簧跟 7 个大端 float32，动作跟一字节触发编号、两字节周期、相位和 XYZ 共 4 个 float32。未知位、尾随数据、非有限参数和不合法的骨名均拒收。

共享数据库须先升级所有读取资产的服务端，再发布 FWY2。旧版服务端无法解码新版记录。配套的 YSM 接收器会额外声明当前连接能处理 FWY2。内置服务只向声明过能力且通过原有授权、跟踪检查的观察者发送高级角色。旧连接遇到 FWY2 时清除旧绑定，显示宿主外观。服务端不会自动剥离材质生成另一个未授权摘要。自定义宿主直接调用发送接口也会检查能力，授权和跟踪仍由宿主负责。

本机以同一套 128×64、68 个方块、348 个面的马娘源文件对照。FWY1 为 38,753 字节，FWY2 带三节尾巴、两条耳朵轨道和双附图，共 104,452 字节。隐藏 GL 窗口通过材质像素、预览触发和姿态回读。游戏内的拒收、撤权与重连见[混合版本与预览复测](#混合版本与预览复测)。

### 传输与资源释放

- [FWY1 解码器](../standalone/api/src/main/java/dev/engine_room/flywheel/api/skin/AvatarGeometry.java)检查骨名、父节点顺序、有限坐标、有效面和纹理范围。身体与手臂合计最多 256 根骨骼、680 个方块，层级深度最多 32。单边最多 256 像素，数据库要求整个包 5,125 至 180,224 字节。客户端的实际骨骼容量还取决于渲染后端。
- 安装了 `ClientSkins.AvatarReceiver` 的客户端在登录时发送一次无参数能力声明。服务端按连接检查声明和可选通道，再按服组、UUID、目标与摘要查授权。能力声明本身不授予权限。FWY1 使用独立通道，旧 FWS1 物品包仍走原通道。两者不互发。
- 客户端只接收受限二进制。YSM 后台线程从校验过的内存数据生成几何并准备网格，在帧首上传。撤权或断线会清理任务和图形资源，回到本地模型或原版。迟到的失败回执只有在资产对象、目标和版本仍匹配时才会发出。服务端重试仍须重新查授权。

### 观察其他玩家与同服物品

使用 `ysm:player/<UUID>` 指向其他玩家。数据库的 `subject` 和管理命令里的第一个 UUID 始终是**收到数据的观察者**。玩家自己的角色仍用 `ysm:active`。玩家 UUID 必须是小写、带连字符的标准形式。玩家名、数字实体 ID 和物品 UUID 不能替代这个字段。

例如 A 应看到 B 的马娘角色和手里的马娘枪。专服使用原有 TaCZ 配置，加上两个角色开关。TaCZ 装在两端，YSM 只装在客户端。若只做角色，专服保持 `FW_ADAPTER=ysm:avatar`、`FW_TARGET=ysm:active`、`FW_ITEM_INSTANCES=false`，只需增开 `FW_AVATAR_OBSERVERS`。

```powershell
# 专服启动环境
$env:FW_ADAPTER = 'tacz:display'
$env:FW_TARGET = 'fwprobe:gear'
$env:FW_ITEM_INSTANCES = 'true'
$env:FW_ITEM_OBSERVERS = 'true'
$env:FW_PLAYER_AVATARS = 'true'
$env:FW_AVATAR_OBSERVERS = 'true'
```

另开管理终端，设置同一服组、数据库和上面的 `$admin` 类路径。下面以两个新绑定为例，用实际值替换三个 UUID。枪必须已经有[逐实例标记](#同款枪的逐实例授权)。

```powershell
$a = '380df991-f603-344c-a090-369bad2a924a'
$b = '0c473e4b-5760-4c11-b764-f42f1866c220'
$gun = '3e2ba932-0c20-4790-a09d-79947d3adbe8'
$env:FW_ADAPTER = 'tacz:display'
$env:FW_TARGET = "flywheel:instance/$gun"
java -cp $admin tools/asset-service/Manage.java equip $a 0 build/fixture/mare-io.fwskin
$env:FW_ADAPTER = 'ysm:avatar'
$env:FW_TARGET = "ysm:player/$b"
java -cp $admin tools/asset-service/Manage.java equip $a 0 build/fixture/mare-io.fwavatar
java -cp $admin tools/asset-service/Manage.java show $a
# 仅解除 A 看到的 B 的角色绑定，保留 A 的资产授权及其他绑定
java -cp $admin tools/asset-service/Manage.java unbind $a 1
```

- B 持有枪或成为观察目标都不会使 B 获权。每个方向都需独立授权。同一观察者对相同摘要的多个目标可复用数据。若要撤销此人对此摘要的访问权，对仍绑定的目标执行 `revoke`。使用 `unbind` 后当前目标已没有摘要，不能再从它推断要撤销的授权。
- 服务端要求连接声明支持远端角色，同时检查安装及清除通道。按游戏的实体跟踪关系收集可见目标，异步查询后再次核对当前连接、世界和实体对象。停止跟踪时立即撤下角色绑定，旧查询结果不能重新激活它。重新进入范围时再次查授权。服务端不会在物品元数据或玩家公开状态中携带角色包。
- 两个适配器共用一套数据库服务，独立维护授权目标和连接内引用。按页轮流查询，发送时轮流取任务。物品与角色**合计**每 tick 最多处理 4 条待发变化。离开跟踪和租约到期触发的清除无需排队。原有单适配器部署不必开启新开关。

### 角色双端复测

使用已有的 Mare-io 128×64 测试源目录执行上面的打包命令，然后在 PowerShell 7.4 或更高版本运行。共用探针编译依赖 TaCZ，游戏运行目录不装 TaCZ。探针会在回环地址创建独立服、库和两个客户端。勿把本机数据库凭据带入测试进程。

```powershell
./neoforge/src/verification/protected/avatar.ps1 `
    -Asset build/fixture/mare-io.fwavatar `
    -TaCZJar '../TaCZ_Renovated/build/libs/tacz-1.1.8+neoforge.26.1.2.R3-hotfix4.jar' `
    -YsmJar '../YesSteveModel/neoforge/build/libs/ysm-neoforge-3.0.1-gpu-dev+mc26.1.2.jar' `
    -PgBin 'C:/Program Files/PostgreSQL/17/bin'
```

本机角色复测使用 68 个方块、348 个面、38,705 字节的 FWY1。两端都没有预装这个角色，数据库为 A、B 设置同一个角色绑定，只给 A 授权。以下为 A 的累计收包和各阶段结束帧的第三人称检查。B 四阶段始终提交原版身体，服务端发送和客户端解码的模型、引用及清除包均为零。

| 阶段 | 完整包 / 清除包 | A 的角色 | 身体绘制通过深度测试的样本数 | 角色顶点缓冲 |
| --- | --- | --- | ---: | ---: |
| 未授权 | 0 / 0 | 原版 | 0 | 0 |
| 授权 | 1 / 0 | 会话模型 | 15,123 | 3 |
| 撤销 | 1 / 1 | 原版 | 0 | 0 |
| 再授权 | 2 / 1 | 会话模型 | 15,090 | 3 |

[客户端探针](../neoforge/src/protectedProbe/java/dev/engine_room/flywheel/protectedprobe/AvatarCheck.java)用 `GL_SAMPLES_PASSED` 检查实际可见输出，具体样本数会随画面变化。首次授权后切到第一人称，空手连续 30 帧各提交一次，末帧有 14,405 个样本通过。没有本地模板时，选择器仅生成会话预览，重绘 3 次后关闭并释放。再次授权后重载资源，原纹理及顶点缓冲仍有效，没有额外下发。

撤权和带模型退出均在 `ModelPack.close()` 返回时确认原纹理、身体和双臂的顶点缓冲已删除，随后复核会话状态。退出画面曾复用已删除的纹理和缓冲编号，因此不能只在退出画面出现后检查编号。

两端共通过 12 次目录扫描及 2 份 JFR 文件写入审计。测试包括原始包、几何片段和基础纹理特征。结果只覆盖本机测试目录和能被 JFR 观测的写入，无法阻止修改过的客户端另存数据。其他玩家的替换另见[同服联合验收](#同服联合验收)。

### 混合版本与预览复测

两轮均用本机 Minecraft 26.1.2、NeoForge 26.1.2.126、独立专服、临时 PostgreSQL 和两套空客户端目录。准备上文的高级角色包、枪包与公开宿主。选择器探针要求 Mare-io 的 Head、LeftEar、RightEar 和上例的两条轨道。下列路径均可替换，旧版 YSM 取自仅支持 FWY1 的 `d9183538`。

```powershell
$mods = @{
    TaCZJar = '../TaCZ_Renovated/build/libs/tacz-1.1.8+neoforge.26.1.2.R3-hotfix4.jar'
    YsmJar = '../YesSteveModel/neoforge/build/libs/ysm-neoforge-3.0.1-gpu-dev+mc26.1.2.jar'
    PgBin = 'C:/Program Files/PostgreSQL/17/bin'
}
$body = 'build/fixture/advanced.fwavatar'
./neoforge/src/verification/protected/avatar.ps1 @mods -Asset $body -Selector `
    -LegacyYsmJar 'build/fixture/legacy-ysm.jar'
./neoforge/src/verification/protected/run.ps1 @mods -Combined -Workbench `
    -Asset build/fixture/mare-io.fwskin -AvatarAsset $body -HostPack build/fixture/tacz/fwprobe
```

**只更换 B 的 YSM 版本。** 两端都用当前 Flywheel。B 在库中始终有权查看，连接未声明高级角色能力。五阶段逐次核对授权记录、能力、服务端发送和客户端接收，B 始终显示原版，模型、引用、清除和资产字节均为零。A 从无授权开始，依次经历授权、选择器打开时撤权、再授权和重启客户端重连。服务器向 A 发了 3 个完整包，共 313,356 字节和 1 次清除。资源重载没有额外收包，新进程收到完整包。

**预览和撤权。** [选择器探针](../neoforge/src/protectedProbe/java/dev/engine_room/flywheel/protectedprobe/SelectorCheck.java)验证入场缩放和三张纹理的实际绑定，读回 GPU 骨骼矩阵，消去头部变换后分别检查左耳预览和右耳待机动作。关闭后依次绘制手臂和第三人称身体，再次打开时由服务端撤权。GUI 已提取的纹理视图若立即销毁会导致提交时崩溃。现在撤权立即清空离屏内容，逐像素检查 256×320 的 RGBA 全零，再确认当帧渲染结束时颜色与深度纹理均释放。测试未保存画面。

**工作台与角色同服。** 两端都用新版 YSM 和 TaCZ。8 阶段覆盖枪和角色分别撤权、恢复，以及持枪者离开跟踪范围后返回。A 共收 6 个完整包、502,314 字节和 4 次清除，B 无授权，收包为零。A 看 B 手中为 5,784 顶点的马娘枪，B 看自己为 264 顶点的宿主枪。

[工作台探针](../neoforge/src/protectedProbe/java/dev/engine_room/flywheel/protectedprobe/WorkbenchCheck.java)使用专服打开的完整工作台，三次开关共 15 步。A 在内存中临时装入三个测试配方，通过结果按钮选择普通枪、临时标记枪和 B 持枪的副本。三种纯色材质由本地探针注入并释放。独立网格来自服务端。测试期间未点击方块、同步测试配方或合成物品。

[绘制检查](../neoforge/src/protectedProbe/java/dev/engine_room/flywheel/protectedprobe/WorkbenchMeshCheck.java)核对画中画颜色和深度目标、实际绑定的纹理、索引数量及通过深度测试的样本。临时网格在界面提取后撤权，只提交 264 顶点的原枪。选中获授权产物的 6 次绘制均只提交 5,784 顶点的独立网格。界面缩放 2 时，首次显示、重开、放大和放大后的下一帧分别有 26,661、26,803、44,998 和 44,425 个样本。样本数随自动旋转角度变化。

关窗重开及从 70 放大到 90 复用原顶点缓冲。重载资源释放旧缓冲，保留会话授权，无额外收包。第三次打开后重建一次并复用，随后服务端撤权释放新缓冲。世界渲染在重载后额外上传一次。物品栏两把枪的缓存键仅允许重新烘焙的 TaCZ 模型对象变化，贴图、物品外观键和授权令牌保持一致。下节单独复测多附件、半透明部件和光影包。

两轮分别通过 16、20 次客户端目录扫描和 3、2 份 JFR 写入审计。扫描包括 FWY2 几何、基础纹理、法线和高光图的特征。结论限于测试目录和可观测的写入，不能排除修改过的客户端自行保存资产。

### 三附件与半透明镜片

沿用上节的 `$mods`、`$body` 和[原始测试枪](#如何复测)。使用包含 `ShaderMesh` 和 `GunPickupParticlesMixin` 的配套 TaCZ 26.1.2 开发构建。第一轮让 A 持标记枪并在开关光影后换槽。A 重新持枪时再次开启光影，一直保持到 B 拾取并稳定持枪。第二轮需要 YSM，让 A 看 B 持标记枪并打开工作台。运行前将兼容 NeoForge 26.1.2 的 Iris 和 Sodium 放入 `build/iris/mods`，文件名分别以 `iris-`、`sodium-neoforge-` 开头。在 `build/iris/shaderpacks` 放一份光影 ZIP 和可选的同名配置文件。光影只装在 A，B 为对照。省略 `-IrisFixture` 可复测无光影路径。

```powershell
$test = './neoforge/src/verification/protected/run.ps1'
$gun = 'build/fixture/mare-io.fwskin'
$hostGun = 'build/fixture/tacz/fwprobe'
& $test -Parts -Instances -Observers -Asset $gun -HostPack $hostGun `
    -TaCZJar $mods.TaCZJar -PgBin $mods.PgBin -IrisFixture build/iris
& $test @mods -Combined -Workbench -Parts -Asset $gun -HostPack $hostGun `
    -AvatarAsset $body -IrisFixture build/iris
```

[生成脚本](../neoforge/src/verification/protected/parts.ps1)在隔离目录内扩展原始公开宿主。三个挂点和镜片均以宿主骨架为准，不修改 FWS1。专服通过 TaCZ 的 `installAttachment` 给带实例标记的枪安装三件自制附件。枪口、握把和固定瞄具分别为 48、72、96 个顶点。另有 24 顶点的 `translucent_glass` 骨骼，镜框拆下后这块测试玻璃仍在。两端都有这些公开部件。观察者的授权只决定 264 顶点的宿主枪身是否替换为 5,784 顶点的马娘枪身。

[绘制检查](../neoforge/src/protectedProbe/java/dev/engine_room/flywheel/protectedprobe/PartCheck.java)按贴图区分附件和玻璃。工作台只在该测试中固定旋转时钟，按实际提交的顶点均值核对间距，容差为 0.002 个模型单位。镜片中心与镜框中心重合。检查混合开关和 GPU 已绑定的公开镜片纹理，确认像素 Alpha 为 128。界面缩放为 2 时，分别统计通过深度测试的样本，数值会随投影和显卡变化。

| 工作台状态 | 枪身顶点 | 枪口 | 握把 | 瞄具 | 镜片 |
|---|---:|---:|---:|---:|---:|
| 开始与重开，缩放 70 | 5,784 | 1,421 | 1,699 | 2,027 | 458 |
| 放大到 90 | 5,784 | 1,589 | 2,815 | 3,321 | 737 |
| 旧版光影回退基线，缩放 70 | 264 | 1,672 | 1,936 | 1,614 | 144 |
| Iris 独立网格，缩放 70 | 5,784 | 1,421 | 1,699 | 2,027 | 458 |

手部原先在半透明层之后才绘制 GPU 枪身，带半透明骨骼的批次现在在手部实心阶段末尾绘制不透明组。普通手部和 Iris 的 `HAND_SOLID` 分别检查当前阶段，保留镜内二次渲染和高倍镜深度遮罩的原有时机。换槽和丢枪期间允许客户端把多个堆栈合并到一次绘制，稳定后逐件核对数量和顺序。

10 阶段转手复测中，A 首次持有马娘枪及换槽后重新拿起时都提交 5,784 顶点，三个附件各一份。丢地和 B 拾取后，A 继续看到 5,784 顶点，B 始终看到 264 顶点。地面阶段世界中有两把枪和两块镜片，只有一把枪安装了三件附件。A 共收 3 个模型包、188,958 字节和 2 次清除，B 零字节。两端合计 24 次目录扫描和两份 JFR 写入检查均通过。

**历史基线**（TaCZ `e5c67a9`，配套 Flywheel `15dc6b97`）。光影对照使用 NeoForge 26.1.2.126、Iris 1.11.4、Sodium 0.9.2 和 Complementary Unbound r5.8.1。通过 Iris API 在同一会话中开关光影，同时检查实际光影管线、包名和 TaCZ 的识别结果。A 持普通枪，B 持带标记的枪。四次打开工作台共 17 步。开光影时，A 看 B 和预览带标记配方产物都回退到宿主枪身，授权仍生效。关闭光影时 A 看 B 自动恢复马娘枪，之后再触发单独的资源重载。世界网格首次授权、关光影、资源重载分别上传一次，每次重建后只留一个有效缓冲。没有额外收包。

使用修复后的手部路径，开启光影时连续五帧都先画不透明组再画镜片，A 第一人称每帧有 118 个镜片样本通过深度测试。光影轮共 8 个授权阶段，A 收到 6 个模型包、502,314 字节，B 未收到受保护数据。两端 20 次目录扫描与两份 JFR 写入审计均通过。

[多视角对照](../neoforge/src/protectedProbe/java/dev/engine_room/flywheel/protectedprobe/LensView.java)中，B 保持原地持枪，专服仅移动 A。在 Iris 光影开启时，第三人称镜片在右侧 2.5 格近景累计通过 85 个样本，正面 6 格、正面 2.5 格、左侧 2.5 格和回到初始位置都为 0。每个位置连续采集五帧，均检查三件附件各一份、镜片一份及枪身先画。该对照验证了镜片确实可见，也说明单个视角的零样本不足以认定漏画。

### Iris 下的独立网格

下面记录独立 Iris 路径的实现和早期对照。使用 1.0.7.8 配套的 TaCZ 时，开启官方 Colorwheel 的地面和第三人称可由[世界实例](colorwheel-hosts.md)整网格提交。此时检查一次有效间接提交及其样本，第一人称仍检查三个连续区间。光影关掉、未装 Colorwheel 或退出世界实体作用域时各自保留原路径。

授权、协议和 FWS1 格式沿用原有实现。TaCZ 在提交组完整、骨骼顺序一致且光照和顶点格式匹配时，按目标取当前授权。每个布局上传一个按骨骼分段的扩展实体缓冲。手部与世界分别注册 Iris 的 HAND 和 ENTITIES 程序。每根骨骼独立绘制，保证着色器读取该骨骼的模型视图和法线变换。工作台使用 Flywheel 的离屏入口和常规刚性合批。

[绘制探针](../neoforge/src/protectedProbe/java/dev/engine_room/flywheel/protectedprobe/GunCheck.java)核对扩展步长、缓冲身份、连续顶点区间、会话纹理、Iris 变换 uniform 及通过深度测试的样本。测试包须提供 `iris_NormalMat` 或 `iris_ModelViewMatInverse`。关闭光影后还要确认旧扩展缓冲已释放。同一阶段内不允许因光影切换而额外收包。

[配套 TaCZ 构建](https://github.com/dalizi2333/TaCZ_Renovated/blob/dfc654855e68689e32668a8c505573317d43445d/docs/records/FLYWHEEL_IRIS_26_1_2.md)使用相同的渲染与收包代码跑两轮。A 自持标记枪时，开光影和关光影各连续五帧通过。光影开启时每帧三次绘制，最后一帧枪身通过 161,939 个样本，镜片通过 1,292 个样本。关闭光影后恢复单次合批，仍为 5,784 顶点。该版在关光影后丢地和转手。下节补测开启光影后的连续交接。

本机使用 NeoForge 26.1.2.126、Iris 1.11.4、Sodium 0.9.2 和 Complementary Unbound r5.8.1。标记枪由 B 持有时，A 手里同款未标记枪仍画 264 顶点。A 看 B 的 5 个视角各连续 5 帧通过，单帧枪身样本数为 2,671 到 23,932。世界缓冲只上传一次，步长 56 字节，共 323,904 字节。三个区间各有 1,128、2,400 和 2,256 个顶点。镜片在右侧近景和正面近景分别累计通过 1,151 和 730 个样本，其余三个位置为零。三个附件和镜片每帧各提交一份。

A 打开工作台时，带标记的配方产物在开光影的两次预览中都绘制 5,784 个独立顶点，原枪身提交 0 顶点，枪身各通过 28,186 个样本。全程四次开窗、17 步、8 次独立网格绘制。切换光影和资源重载各重建一次预览缓冲，同代复用，撤权后释放。

两轮分别通过 10 和 8 个阶段。A 分别收到 188,958 字节的枪模型和 502,314 字节的枪及角色模型。B 两轮均为零。两端共 44 次目录检查、4 份 JFR 写入审计通过。写入检查覆盖会话接收端和新建的 ShaderMesh。A 在第一轮撤权期间进入暂停菜单，恢复后由同一客户端继续完成测试。

本轮未覆盖高倍镜裁剪、镜内二次世界渲染、动态准星、其他光影包。只验证调色板和公开半透明镜片，未验证专用 PBR 贴图、按物品 ID 的材质规则或最终调色。采样数是通过深度测试的样本数，可含重复覆盖。测试不保存画面。

### Iris 下丢枪与拾取

沿用[三附件命令](#三附件与半透明镜片)的第一轮。A 获得单件授权，本轮 B 没有该模型的授权。第 3 阶段 A 选回标记枪并开启光影。第 4 阶段专服用玩家的丢弃钩子移出该枪，将物品实体固定在两人中间以便检查。第 5 阶段专服让 B 接触该实体并选中捡到的枪，随后恢复六格距离。两端稳定后才关闭 A 的光影。后续收起、重新展示、撤权和恢复授权走普通渲染。

[逐帧探针](../neoforge/src/protectedProbe/java/dev/engine_room/flywheel/protectedprobe/IrisTransferCheck.java)从两端各自第一次稳定显示起连续观察，包括等待对端和目录检查的时间。分别统计主手、地面及他人主手的实际绘制。地面包括拾取粒子的 GROUND 绘制。每次在 A 的 Iris 程序中核对会话贴图、同一缓冲的连续绘制区间和通过深度测试的样本。B 核对原枪顶点数和样本，并单独检查接收、挂载和图标。B 的换手动画可暂时不提交该枪。

`IRIS_MOVE` 的三个掩码分别记录当前在手或落地的标记来源、实际绘制和可见样本。自身主手为 1，地面为 2，他人主手为 4。拾取动画可能与新持有者主手同帧出现。来源为空时动画仍可绘制。A 的 `IRIS_TRANSFER` 要求原枪回退、普通收集器枪身和完全不可见的帧均为零。拾取姿态沿用原版已有粒子，只在等待加入粒子组且授权版本仍有效时使用，不增加模型包。

[配套 TaCZ 拾取修复](https://github.com/dalizi2333/TaCZ_Renovated/blob/166536e335e3d74f53ad41e8b2ed70decf334bbc/docs/records/FLYWHEEL_PICKUP_26_1_2.md)前，623 帧中有 1 帧完全空白。修复后两轮分别记录 613 和 603 帧，均未出现空白或原枪回退。最终构建在 Iris 1.11.4、Sodium 0.9.2 和 Complementary Unbound r5.8.1 下的观测如下。

| 标记枪的位置 | A 通过深度测试的枪身样本（检查点） | A 顶点数 | B 顶点数 |
|---|---:|---:|---:|
| A 主手 | 161,939 | 5,784 | 264 |
| 地面 | 5,586 | 5,784 | 264 |
| B 主手 | 2,675 | 5,784 | 264 |

A 有 9 帧在交接时两个位置都提交了枪身。拾取粒子等待进组时有 1 帧使用了起始姿态。A 的手部和世界各上传一次，B 捡起时沿用地面缓冲。交接前后 A 都只收过 1 个模型包，授权版本未变。B 的 658 帧中，换手期间有 12 帧没有绘制该枪，其余只见原枪。B 无补帧、无替换网格上传。

完整 10 阶段含后续收起、撤权和重新授权。A 累计收到 3 个模型包、188,958 字节及 2 次清除，B 零字节。两端合计 24 次客户端目录扫描和两份 JFR 写入审计通过。以上为本机回环测试，未模拟额外网络延迟。

### 四倍镜、改装与 FWS2

[S3 复测](s3-acceptance.md)补测了实时拆装附件、镜内二次世界渲染、遮罩、动态准星、附魔图标和两款光影包。物品仍用相同的绑定和授权表。使用 FWS2 时 `Manage.java equip` 的语法保持不变，摘要随整个资产变化。升级前先检查所有读库服务端均能解码 FWS2。无法安装新格式的客户端不会收到该资产，给旧客户端保留 FWS1 需要单独选择和授权对应版本。

### 同服联合验收

使用上面打出的 FWY1 和[枪包复测用的 FWS1 及宿主](#如何复测)。两个客户端只安装公开宿主和配套模组，服务端提供两份资产。测试使用本地离线 UUID、独立世界和回环 PostgreSQL。以下命令使用 PowerShell 7.4 或更高版本。

```powershell
./neoforge/src/verification/protected/run.ps1 -Combined `
    -Asset build/fixture/mare-io.fwskin `
    -AvatarAsset build/fixture/mare-io.fwavatar `
    -HostPack build/fixture/tacz/fwprobe `
    -TaCZJar '../TaCZ_Renovated/build/libs/tacz-1.1.8+neoforge.26.1.2.R3-hotfix4.jar' `
    -YsmJar '../YesSteveModel/neoforge/build/libs/ysm-neoforge-3.0.1-gpu-dev+mc26.1.2.jar' `
    -PgBin 'C:/Program Files/PostgreSQL/17/bin'
```

A 和 B 各持一把同款枪，只有 B 手里的枪有实例标记。数据库同时设置 A 看 B、B 看 A 的角色绑定，并为两人绑定同一把标记枪。只授予 A 访问权。下表记录 A 的画面与累计完整模型数。B 全程没有收到模型、引用或清除包，自己的枪一直使用原版宿主，两端都没有本机角色替换。

| 阶段 | A 看到的 B | B 手中枪的顶点数 | A 累计收到的模型 |
| --- | --- | ---: | ---: |
| 初始无权 | 原版 | 264 | 0 |
| 两项授权 | Mare-io | 5,784 | 2 |
| 仅撤枪 | Mare-io | 264 | 2 |
| 恢复枪 | Mare-io | 5,784 | 3 |
| 仅撤角色 | 原版 | 5,784 | 3 |
| 恢复角色 | Mare-io | 5,784 | 4 |
| B 移至 160 格外 | 离开跟踪 | 不绘制 | 4 |
| B 返回 6 格内 | Mare-io | 5,784 | 6 |

[双通道探针](../neoforge/src/protectedProbe/java/dev/engine_room/flywheel/protectedprobe/Combined.java)分别核对两项的授权、完整包、清除、客户端解码和实际绘制。[角色检查](../neoforge/src/protectedProbe/java/dev/engine_room/flywheel/protectedprobe/AvatarCheck.java)要求当前玩家身体产生可见样本，远端模型只上传身体。使用服务端传送改变跟踪范围，角色和枪在移出范围后释放，返回后复查授权并重新下发。最后 A 带两项授权退出，随后 B 退出。A 共收到三份 62,986 字节的枪包和三份 38,705 字节的角色包，合计 305,073 字节，不计协议开销和压缩。两端共完成 20 次双资产目录扫描及两份 JFR 写入检查。

### 多人共享同一角色

在[角色双端复测](#角色双端复测)的 `avatar.ps1` 命令上加 `-SharedAvatars`。使用相同的 Mare-io FWY1，只把文件交给专服。三个客户端都只安装 Flywheel 和 YSM。专服使用 `FW_ADAPTER=ysm:avatar`、`FW_TARGET=ysm:active` 和 `FW_AVATAR_OBSERVERS=true`。B 和 C 的数据库绑定也指向同一摘要，但都没有授权。

每个观察者与目标组合单独查授权。同一连接内，A 已有 B 的模型时，为 C 安装同一摘要只需发送一条引用。YSM 的远端玩家共享已烘焙的身体、静态顶点缓冲和基础纹理，各自保留动作历史、骨骼求解器和矩阵缓冲。最后一个目标解除绑定后删除共享上传，后续授权重新发送完整包。断线时清空连接状态。远端玩家不会占用本机第一人称手臂和选择器资源。

YSM 的串行烘焙队列含在途最多 128 项，每帧至多安装一个远端身体。64 MiB 是远端身体的显存估算预算，同摘要静态资源只计一次，骨骼缓冲按人计算，不含程序、公共绘制目标和驱动开销。

[测试专服](../neoforge/src/protectedProbe/java/dev/engine_room/flywheel/protectedprobe/SharedAvatarServer.java)通过数据库更改授权和绑定。切换世界及重连期间保持绑定不变。[渲染检查](../neoforge/src/protectedProbe/java/dev/engine_room/flywheel/protectedprobe/SharedAvatarCheck.java)在 A 的视角分别检查每次绘制通过深度测试的样本数、头部骨骼矩阵和各缓冲句柄。B 和 C 分别抬头与低头约 15°，中途交换方向。读回只发生在测试探针中。

本机 26.1.2 专服三端实测结果如下。后三列是 A 从连接开始累计收到的包数。

| 阶段 | 操作 | A 看到的马娘 | 完整包 | 引用 | 清除 |
| ---: | --- | --- | ---: | ---: | ---: |
| 0 | 初始无权 | 无 | 0 | 0 | 0 |
| 1 | 授权并绑定 B | B | 1 | 0 | 0 |
| 2 | 再绑定 C | B、C | 1 | 1 | 0 |
| 3 | 单独解除 B | C | 1 | 1 | 1 |
| 4 | 恢复 B，交换俯仰 | B、C | 1 | 2 | 1 |
| 5 | 单独解除 C | B | 1 | 2 | 2 |
| 6 | 解除最后一个绑定 | 无 | 1 | 2 | 3 |
| 7 | 同时绑定两人 | B、C | 2 | 3 | 3 |
| 8 | B 进入下界 | C | 2 | 3 | 4 |
| 9 | B 返回主世界 | B、C | 2 | 4 | 4 |
| 10 | B 退出游戏 | C | 2 | 4 | 5 |
| 11 | B 用同一 UUID 和新进程重连 | B、C | 2 | 5 | 5 |
| 12 | 按摘要撤销 A 的授权和绑定 | 无 | 2 | 5 | 7 |
| 13 | 恢复授权和两个绑定 | B、C | 3 | 6 | 7 |

- 每份 FWY1 原始数据 38,705 字节，完整消息编码后 38,725 字节，引用 92 字节。编码大小不计外层协议、压缩和清除消息。B 和 C 均未收到任何模型、引用或清除。
- 两人同屏时使用同一纹理与同一顶点缓冲。两个 GPU 骨骼缓冲的头部旋转分量分别约为 −0.26 和 +0.26，对换俯仰后符号对调。YSM 统计的静态资源为 93,680 字节，每份姿态预留 5,712 字节，单人 99,392 字节，双人 105,104 字节。这里仍逐人求解、逐人绘制，未测同屏人群帧耗时。
- 最后 A 带两个有效绑定断开。全程累计释放 9 份姿态和 3 组静态资源。Flywheel 会话和 YSM 远端模型的驻留计数均归零。41 份分阶段回执、48 次目录检查及 4 份客户端 JFR 写入审计通过。范围仅覆盖这些测试进程和目录。

### 不同观察者看到同一玩家的不同外观

假设 A 应看到马娘，B 应看到机器人，两人看的都是 C。在[角色观察模式](#观察其他玩家与同服物品)下只设置一个目标 `ysm:player/<C 的 UUID>`，分别以 A 和 B 为接收者写绑定。C 自己的 `ysm:active` 保持不变。

以下命令沿用上文的 `$admin`、`$a`、`$b`，请换成实际的三个 UUID。分别用 `show` 核对当前版本，示例中的 0 只适用于新绑定。

```powershell
$c = '448b1f8c-2cd9-42d3-a860-22a58011d9a6'
$env:FW_ADAPTER = 'ysm:avatar'
$env:FW_TARGET = "ysm:player/$c"
java -cp $admin tools/asset-service/Manage.java show $a
java -cp $admin tools/asset-service/Manage.java show $b
java -cp $admin tools/asset-service/Manage.java equip $a 0 build/fixture/mare-io.fwavatar
java -cp $admin tools/asset-service/Manage.java equip $b 0 build/fixture/robot.fwavatar
```

**复测**使用相同的 Mare-io 文件与[方块机器人生成器](../neoforge/src/verification/protected/RobotFixture.java)。机器人使用 128×64 贴图和 8 根身体骨骼。使用 JDK 25、Gson 2.13.2 和上面的 Flywheel JAR。三个客户端都不预装模型，TaCZ 只用于编译其他探针。

```powershell
$cp = "$fw;tools/gson-2.13.2.jar"
javac -cp $cp -d build/robot-classes tools/asset-service/PackAvatar.java neoforge/src/verification/protected/RobotFixture.java
java -cp "build/robot-classes;$cp" RobotFixture build/fixture/robot.fwavatar
./neoforge/src/verification/protected/avatar.ps1 -SplitViews `
    -Asset build/fixture/mare-io.fwavatar `
    -AvatarAsset build/fixture/robot.fwavatar `
    -TaCZJar '../TaCZ_Renovated/build/libs/tacz-1.1.8+neoforge.26.1.2.R3-hotfix4.jar' `
    -YsmJar '../YesSteveModel/neoforge/build/libs/ysm-neoforge-3.0.1-gpu-dev+mc26.1.2.jar' `
    -PgBin 'C:/Program Files/PostgreSQL/17/bin'
```

[本机专服探针](../neoforge/src/protectedProbe/java/dev/engine_room/flywheel/protectedprobe/SplitViewServer.java)直接改动隔离库中的绑定或授权，以便构造有绑定但无权的情况。`Manage.java equip` 会同时授予访问权，不能用它模拟错配。实测结果如下。

| 阶段 | 操作 | A 看到的 C | B 看到的 C |
| ---: | --- | --- | --- |
| 0 | 仅建立绑定 | 原版 | 原版 |
| 1 | A 只授权马娘，B 只授权机器人 | 马娘 | 机器人 |
| 2 | A 的绑定也指向机器人，授权不变 | 原版 | 机器人 |
| 3 | 恢复 A 的绑定 | 马娘 | 机器人 |
| 4 | 仅撤掉 B 的授权，保留绑定 | 马娘 | 原版 |
| 5 | 恢复 B 的授权 | 马娘 | 机器人 |
| 6 | B 退出 | 马娘 | 离线 |
| 7 | B 以同一 UUID 从新进程重连 | 马娘 | 机器人 |
| 8 | 对调两人的绑定，授权不变 | 原版 | 原版 |
| 9 | 恢复两人的绑定 | 马娘 | 机器人 |

[收发记录](../neoforge/src/protectedProbe/java/dev/engine_room/flywheel/protectedprobe/Receipt.java)核对服务端发送及客户端解码时的目标和摘要。[渲染探针](../neoforge/src/protectedProbe/java/dev/engine_room/flywheel/protectedprobe/SplitAvatarCheck.java)检查 C 的模型与纹理绑定、实际提交的网格和通过深度测试的样本。马娘身体为 1,596 个不透明顶点和 96 个半透明顶点，机器人为 864 个不透明顶点。B 撤权、退出及重连期间 A 的模型和姿态缓冲持续有效。

全程 A 收到 3 份马娘，合计 116,115 字节。B 跨两次登录收到 4 份机器人，合计 140,872 字节。两人各收到 2 次清除，均未收到对方的模型或引用。C 未收到模型、引用或清除，本机无角色替换。29 份回执、36 次双模型目录检查与 4 份客户端 JFR 写入审计通过，范围限本机标准客户端及指定目录。

### 同一观察者在线切换外观

**部署**时同步更新专服和客户端的 Flywheel，客户端还要更新 YSM。无需改数据库表。服务端在查询绑定的同一个 PostgreSQL 快照中检查新旧模型的授权。只有接收者仍能使用两者、上一投递版本与连接都匹配时，服务端才可通过可选的 [`skin_remote_avatar_swap_v1`](../neoforge/src/api/java/dev/engine_room/flywheel/api/skin/SkinRemoteAvatarSwap.java) 发送新模型和上一版本号。协议不会重发旧模型。未协商新通道时沿用原有更新消息。

YSM 只允许同一实体上仍在显示的指定版本继续绘制，限于空闲的远端烘焙队列。过渡最多 **3 个渲染帧或 100 毫秒**，以先到者为准。计时从客户端受理消息开始，包含收件队列里的时间，不包含数据库轮询及网络延迟。新结果就绪后，渲染线程在同一帧首释放旧实例并安装新模型。若更新因加载界面或每帧安装额度推迟，旧外观仍在帧首释放。过渡期间收到清除、失去跟踪或断线也会取消旧外观。烘焙过慢、队列拥堵、权限不足或使用旧版本时，仍可能暂时显示原版。

复测时把[上一节命令](#不同观察者看到同一玩家的不同外观)中的 `-SplitViews` 换成 `-HotSwap`。仍用同一套 Mare-io 和机器人文件、一个隔离的 PostgreSQL 实例、一台专服和三个客户端。A 同时获准使用两套模型，B 只获准使用机器人，目标都是 C。C 看到的 A 和 B 均为原版，三端都不替换自己的模型。

[专服探针](../neoforge/src/protectedProbe/java/dev/engine_room/flywheel/protectedprobe/HotSwapServer.java)只通过数据库修改外观。第 4 阶段在改绑时同时撤销旧授权，第 7 和 12 阶段只撤权、保留绑定。A 在同一进程内重连，B 和 C 全程在线。下表为每阶段稳定后的结果。

| 阶段 | A 对 C 的操作 | A 画面中的 C |
| --- | --- | --- |
| 0–1 | 建立绑定，再授权 | 原版 → 马娘 |
| 2–3 | 连续改绑，不发清除 | 机器人 → 马娘 |
| 4–5 | 切到机器人并撤销马娘授权，暂停烘焙。恢复马娘授权并改回后再放行 | 原版 → 马娘 |
| 6–8 | 再次暂停机器人，撤权后放行，随后恢复授权 | 原版 → 原版 → 机器人 |
| 9–10 | 暂停马娘，A 退出，离线时改绑机器人，重连收到新绑定后放行 | 原版 → 机器人 |
| 11–13 | 切到马娘，撤销马娘授权，再改绑机器人 | 马娘 → 原版 → 机器人 |

[测试探针](../neoforge/src/protectedProbe/java/dev/engine_room/flywheel/protectedprobe/BakeGate.java)在 CPU 已生成图像和顶点、后台任务尚未返回时暂停工作线程。它只在 A 的渲染端已移除旧条目或接收新条目后放行，逐个核对过期结果的对象身份、原生图像和顶点内存的释放。暂停时间不计入普通换肤的过渡帧统计。

[渲染检查](../neoforge/src/protectedProbe/java/dev/engine_room/flywheel/protectedprobe/HotAvatarCheck.java)核对每次成功提交时的网格、底色贴图句柄、姿态缓冲及客户端已应用的版本。每个阶段要求连续匹配至少 12 帧且持续至少 2 秒。普通切换从上一个稳定阶段开始逐帧检查，直到新模型稳定。正常世界画面中 C 必须恰好提交一次自定义身体，有样本通过深度测试，且不能同时提交原版身体。探针不读取屏幕像素。

本机 26.1.2 对照中，阶段 2、3、11 从每次 **1 帧原版降至 0 帧**，包含一次重连后的直接切换。三个观察窗口共检查 355 帧，未见漏绘、双绘或原版插帧。窗口从上个状态稳定开始，包含等待服务器查库和下发的帧。阶段 4 从新绑定发布起，马娘多绘制了 0 帧。阶段 6、9 故意阻塞新任务，旧授权仍有效，旧模型各保留 3 帧后回退原版。

服务端发送、A 端解码各记录 6 次带上一版本号的更新，内层模型只计一次。第 5 阶段的上一版本尚未装好，客户端跳过过渡，丢弃过期任务。此次版本号均可用 1 字节 VarLong 表示，因此相对原模型消息合计多 6 字节，未计通道及传输层开销。

| 客户端 | 收到的模型载荷 | 清除 | 实际安装 / 关闭 |
| --- | --- | ---: | ---: |
| A | 5 份马娘和 6 份机器人，共 404,833 字节 | 2 | 8 / 8 |
| B | 1 份机器人，35,218 字节 | 0 | 1 / 1 |
| C | 0 字节 | 0 | 0 / 0 |

三份被取代的后台结果均完成释放，渲染线程没有取用或上传它们。A 重连前的 5 份安装已全部关闭，重连后首个模型是离线期间改绑的机器人。B 始终复用同一次安装。三端均无模型引用包。上述字节数只计模型本体，排除协议开销。42 份阶段回执、48 次双模型目录检查、3 份客户端 JFR 写入审计均通过。检查限于本机标准客户端、被扫描目录及 JFR 记录的写入。

## 同款枪的逐实例授权

[跨服交接验证](item-handoff.md)覆盖两次独立进程的物品读写、服组隔离和 PostgreSQL 只读查询。云托管与本地部署使用相同的 JDBC 查询。关闭 `FW_PG_INIT` 后，游戏服账号只需连接、访问所在 schema 及读取三张表。建表、发放、授权、撤权交给独立管理账号。远端还需核实实际端点、证书、网络和连接限制。本机结果只覆盖回环 PostgreSQL。

游戏服设置 `FW_ADAPTER=tacz:display`、`FW_TARGET=fwprobe:gear` 和 `FW_ITEM_INSTANCES=true`。接入模组只在服务端首次发放单件、不可堆叠的枪时写标记，换槽、丢弃、拾取和重连时沿用同一个 ID。

```java
UUID instance = UUID.randomUUID();
ItemSkinInstance.mark(stack, Identifier.parse("tacz:display"), gun.getGunId(stack), instance);
Identifier target = ItemSkinInstance.key(instance);
```

[ItemSkinInstance](../neoforge/src/api/java/dev/engine_room/flywheel/api/skin/ItemSkinInstance.java) 把适配器、宿主内容 ID 和随机 UUID 写入物品的 `minecraft:custom_data`。其他玩家可以读到这三项。标记不包含模型、图标、摘要、玩家身份或任何授权凭证。发放系统应记录返回的 `target`，新建独立物品时重新分配 UUID，直接复制整栈会连标记一起复制。

- **游戏服** 保持 `FW_TARGET` 为宿主内容 ID。[可见实例收集](../neoforge/src/main/java/dev/engine_room/flywheel/impl/ItemSkinViews.java)每 20 tick 合并本人背包、正在跟踪的掉落物及其他玩家公开的主副手。观察范围以服务端实体跟踪为准，不要求在镜头内或无遮挡。其他玩家收进背包的物品不再公开。同一视野有重复标记时暂停该目标。
- **授权** [服务端桥接](../neoforge/src/main/java/dev/engine_room/flywheel/impl/ServerSkinBindings.java)始终使用观察者 UUID 和实例 ID。物品从本人手里移到地上再到他人手中，连续可见且摘要未变时复用原会话。失去可见性在下一轮检查时清除，数据库授权保留。异步下发前再核对连接、维度、来源实体、实际标记和跟踪关系。其他玩家拾取不会继承授权。
- **管理终端** 把自己的 `FW_TARGET` 设为上面返回的 `flywheel:instance/<uuid>`，按原有 `Manage.java` 命令向指定玩家授权。实例绑定精确到玩家和物品，`fw_entitlement` 仍按玩家和模型摘要共享。现有 `revoke` 会同时撤销该玩家使用同一摘要的其他绑定。
- **客户端** 按实例选择手部和世界网格、材质及快捷栏图标。匹配标记但没有授权时使用基础枪。未标记物品沿用内容 ID 查找。已处理的目标只在本连接保留版本记录，撤销不会耗用安装队列的容量。详见[安装与驻留预算](session-skins.md#帧边界和成本)。当前桥接配置一次服务一种宿主，已在共享同一数据库的两台本机专服之间验证切服。尚未覆盖箱子、物品栏跨服同步或防复制。

### 专服转手测试

在下方复测命令的 `run.ps1` 参数中仅增加 `-Instances`，脚本会显式设置 `FW_ITEM_OBSERVERS=false`，复测仅持有者模式。使用同一个 Mare-io 样本、两套独立客户端和新建的回环 PostgreSQL 库。A 的热栏里有两把同款枪，只有一把带标记。数据库中 A、B 的绑定指向相同的实例及摘要，只有 A 获得授权。丢枪时不改数据库。

| 阶段 | A 的第一人称绘制 | B 的第一人称绘制 | 新增的会话消息 |
|---|---|---|---|
| 初始 | 第一格，264 顶点 | 264 顶点 | 无 |
| 授权 A | 第一格，5,784 顶点 | 264 顶点 | A 收到 62,986 字节模型 |
| 交换两把枪，保持选中第一格 | 第一格，264 顶点 | 264 顶点 | 无 |
| 选中第二格 | 第二格，5,784 顶点 | 264 顶点 | 无 |
| A 丢出第二格的枪 | 第一格，264 顶点 | 264 顶点 | A 收到一次清除 |
| B 拾取并选中同一把枪 | 第一格，264 顶点 | 第二格，264 顶点 | 无 |

[专服操作](../neoforge/src/protectedProbe/java/dev/engine_room/flywheel/protectedprobe/GunTransfer.java)经过实际的物品抛出事件和 `ItemEntity.playerTouch`。为确保能观察到地面阶段，测试将掉落物放在两人中间并暂缓拾取，再让 B 接触该实体。掉落和拾取记录核对实体 UUID 与实例 ID。[客户端检查](../neoforge/src/protectedProbe/java/dev/engine_room/flywheel/protectedprobe/SlotCheck.java)核对两把枪的图集身份、GUI 图标提交和选中槽。地面及拾取阶段重新编码的完整物品栈均为 217 字节，这个数字不含游戏网络包头。

A 的第一人称替换网格只上传一次，失去持有权后由下一轮检查清除。B 拾取后必须有一次新的数据库查询命中该绑定且没有授权。专服向 B 提交及 B 客户端解码的模型、材质和清除包均为 0。两端合计 16 次目录扫描和两份 JVM 写入记录检查通过。该测试覆盖掉落实体的同步与归属，未验证地面物品的渲染像素。

### 地面与第三人称验收

在下方命令的 `run.ps1` 参数中增加 `-Instances -Observers`。使用[配套 TaCZ](https://github.com/dalizi2333/TaCZ_Renovated/blob/c6d1a464c678ee1f2c38cf51dbcce0c673599406/docs/records/FLYWHEEL_WORLD_26_1_2.md) 的默认世界 GPU 渲染，在平坦世界中让两人相距六格对视。两端均使用同款基础枪，未预装 Mare-io。前四个阶段沿用转手测试的初始、授权 A、交换热栏和选中第二格步骤。之后加入以下检查。

| 阶段 | A 看到的目标 | B 看到的目标 | A 新增的会话消息 |
|---|---|---|---|
| 4 · A 丢出 | 地面 Mare-io，5,784 顶点 | 地面基础枪，264 顶点 | 无 |
| 5 · B 拾取并选中 | B 主手 Mare-io，5,784 顶点 | 自己主手基础枪，264 顶点 | 无 |
| 6 · B 换回普通枪 | B 主手普通枪，264 顶点 | 标记枪留在背包，仍用基础图标 | 清除一次 |
| 7 · B 再次选中标记枪 | B 主手 Mare-io，5,784 顶点 | 基础枪，264 顶点 | 模型一份 |
| 8 · 撤销 A 的授权 | B 主手基础枪，264 顶点 | 基础枪，264 顶点 | 清除一次 |
| 9 · 恢复 A 的授权 | B 主手 Mare-io，5,784 顶点 | 基础枪，264 顶点 | 模型一份 |

[绘制检查](../neoforge/src/protectedProbe/java/dev/engine_room/flywheel/protectedprobe/GunCheck.java)按当前帧、物品实例和绘制上下文检查。每阶段要求连续满足条件至少 12 帧且至少两秒。落地时同时核对另一名玩家手里的未标记枪仍为 264 顶点。阶段 1 到 5，A 只收到一份 62,986 字节模型，手部和世界各上传一次替换网格。阶段 6、8 以及最终退出时检查先前借用的手部及世界顶点缓冲、两张 GPU 纹理和 CPU 图像均已关闭。全部十阶段 A 共收到 188,958 字节模型和两次清除。B 的服务端发送、客户端解码和替换网格上传均为零。两端共 24 次目录检查未找到样本，两份 JFR 均核对到十个已知回执，未发现皮肤接口直接写文件。早期测试两端按脚本同时退出时服务端记录了 `Connection reset`，客户端均已完成资源释放，三个游戏 JVM 的退出码均为 0。

[测试用 OpenGL 查询](../neoforge/src/protectedProbe/java/dev/engine_room/flywheel/protectedprobe/mixin/WorldSamplesMixin.java)包围实际的索引绘制，要求稳定帧中世界枪械的 `GL_SAMPLES_PASSED` 大于零。在一次验收帧中，落地枪在 A、B 端各有 5,094 和 3,603 个采样通过深度测试。B 拾取后，A 视角下 B 右手的 Mare-io 有 2,961 个采样通过。采样数随角度和动画变化，无法据此判断最终画面逐像素一致或估算渲染性能。探针只读取计数，未保存画面。

范围限于正常主画面的近距离 TaCZ 同骨架受光裁切网格。需要启用 `MeshGpuBaking`、`MeshGpuWorld` 和 Flywheel 适配。TaCZ 沿用主手判定，此处实测右主手。镜内二次渲染、半透明、展示框及 GPU 路径拒绝的提交仍走宿主回退。[Iris 的独立网格](#iris-下的独立网格)另有专项验收。

### 离开跟踪范围、返回与重连

给下方复测命令加 `-Tracking`，脚本自动启用 `-Instances -Observers`。前十个阶段沿用地面与第三人称测试。恢复 A 的授权后不再写数据库，B 持续选中第二格。服务端每 tick 核对 B 主手的宿主和物品实例 ID。

- **走出范围**　B 的客户端通过正常移动输入沿平地向后走 96 格。专服检查 A 对 B 的 `StopTracking`、双方跟踪列表和只查询 B 的拒绝结果。两端检查对方已从客户端世界消失。A 必须收到清除并关闭先前的世界顶点缓冲、基础色和图标的 GPU 纹理及两张 CPU 图像。
- **走回原位**　B 按前进键返回。专服检查同一连接上的 `StartTracking`。A 必须重新取得同一份模型，B 自己的第一人称和物品栏继续显示基础枪。
- **重启 A**　[客户端探针](../neoforge/src/protectedProbe/java/dev/engine_room/flywheel/protectedprobe/ProtectedClient.java)在 A 断线前确认世界网格与贴图正在使用，断线后检查绑定和资源释放。脚本等待原进程正常退出、专服确认离线并扫描两端目录，随后以原账号和原客户端目录启动新 JVM。服务端核对新连接和原 UUID，B 保持在线，双方不重新发枪。新进程单独统计收包。

本机平坦世界，服务端和客户端均设 4 区块视距。B 从 Z=11.50 退到 107.56，再回到 11.54 附近。A 停止跟踪时两人相距 64.00 格，重新跟踪时为 63.87 格。距离来自本次服务端事件，不作为固定阈值。停止跟踪后 A 收到一次清除，返回时收到 62,986 字节，重新绘制 5,784 顶点并通过深度测试。服务端每 20 tick 进行一次可见性差分，离开并返回都发生在同一轮检查之间时，可能保留现有会话。

A 断线后旧进程通过释放检查。以相同 UUID 重连后服务端玩家实体编号从 1 变为 17。新进程只收到一份 62,986 字节模型，世界替换网格只上传一次。第三人称主手绘制 5,784 顶点，验收帧有 3,440 个采样通过深度测试。B 始终绘制基础枪，模型、材质、清除包的服务端发送和客户端解码计数均为 0，替换网格上传次数为 0。

合并前十阶段后，A 共收五份模型（314,930 字节）和三次清除。重连后的收包从零独立计数。两端共 32 次目录检查未检出皮肤样本，三份 JFR 分别核对到 A 旧进程 12 个、A 新进程 1 个、B 进程 13 个回执，未发现皮肤调用栈写文件。首次验收的三次主动退出曾出现 `Connection reset`。探针改为先关闭游戏连接再清理客户端世界后，全量复测十三阶段通过，三次均正常断开，四个游戏 JVM 的退出码均为 0。检查覆盖模组持有的网格和动态贴图，不验证原版 GUI 图集残留像素或驱动显存擦除。

### 跨服重连与两把枪同时授权

在下方复测命令中增加 `-Cluster`。该选项启动两个独立的回环专服，各有自己的世界、进程和缓存，共享一个临时 PostgreSQL 库和服组。两个客户端在各自原有的 JVM 里依次连接一服、二服，再返回一服。首服种入两份 FWS1，二服目录不放皮肤文件。[第二份样本](../neoforge/src/verification/protected/cluster.ps1)更改调色板和图标，保留相同几何。两份摘要不同，可以分开授予或撤销。

[测试夹具](../neoforge/src/protectedProbe/java/dev/engine_room/flywheel/protectedprobe/ClusterFixture.java)让 A 持标记枪 X，B 持标记枪 Y。两人的第二格各留一把未标记的同款枪。首次进入每个世界时用同一对物品 UUID 创建场景，返回一服时核对原世界恢复的物品。要测试同一件物品随玩家库存跨服往返，使用[双服实物交接](item-handoff.md#双服实物交接)的 `-Handoff` 模式。两个玩家对 X、Y 都有绑定，绑定版本固定为 1。只有 A 能获得对应摘要的授权。

| 阶段 | 专服 | 操作 | A 手里的 X | A 看到 B 手里的 Y |
|---|---|---|---|---|
| 0 | 一服 | 授予两项 | 马娘 | 另一配色 |
| 1 | 一服 | 撤 X | 原枪 | 另一配色 |
| 2 | 一服 | 恢复 X | 马娘 | 另一配色 |
| 3 | 二服 | 两人离开一服后撤 Y，再接入二服 | 马娘 | 原枪 |
| 4 | 二服 | 恢复 Y | 马娘 | 另一配色 |
| 5 | 二服 | 撤 X | 原枪 | 另一配色 |
| 6 | 一服 | 带着阶段 5 的授权状态回到原服 | 原枪 | 另一配色 |
| 7 | 一服 | 恢复 X | 马娘 | 另一配色 |

每次切服由 A 先离线、B 后离线，等两端旧连接关闭并留出至少 21 个空服 tick。[双服探针](../neoforge/src/protectedProbe/java/dev/engine_room/flywheel/protectedprobe/ClusterServer.java)检查每个阶段都有四条绑定的完整查询结果，B 的两条均无授权。[客户端探针](../neoforge/src/protectedProbe/java/dev/engine_room/flywheel/protectedprobe/ClusterClient.java)核对实际连接端口、独立回执、解绑和资源释放。只切换一项时，另一项的版本、图标身份及贴图对象应保持不变。

本机八阶段验收通过。每个稳定帧均核对第一人称和第三人称的实际顶点数、第三人称深度采样和普通枪图标。装载的每个目标都校验了模型 SHA-256 和两张动态贴图的 CPU 像素，检查 GPU 纹理与网格的存续和关闭。A 同时获权时两个上下文各绘制 5,784 顶点，失去一项授权后仅对应的枪回退到 264 顶点。本次一服首次离开前，X 的会话版本为 5。切到二服后，客户端成功接纳该目标的版本 2，说明旧连接的版本记录没有拦截新服更新。返回一服时 X 仍是原枪，Y 恢复第二配色。B 全程两把枪均为 264 顶点。

| 发送方 | A 收到 X | A 收到 Y | A 收到的模型字节 | A 收到的清除次数 | B 收到的模型、材质、清除 |
|---|---:|---:|---:|---:|---:|
| 一服，两次连接合计 | 3 | 2 | 314,930 | 1 | 0 |
| 二服 | 1 | 1 | 125,972 | 1 | 0 |
| 两服合计 | 4 | 3 | 440,902 | 2 | 0 |

每次换服和结束时，两个客户端都验证了旧连接关闭、绑定移除和模组资源释放。两台空服各自通过了停止查询及发送的检查。两端合计 24 次目录扫描未发现两套样本，两份 JFR 各核对到 8 个回执，未发现来自皮肤接口的写入。两个客户端、两个专服正常退出。六次离线均由客户端先关闭网络连接，专服未记录连接重置。该结果只覆盖本地直连专服、同服组和两个独立摘要。尚未验证公网代理切服、云数据库或高并发负载。

### 同库不同服组的隔离

在[复测命令](#如何复测)中加 `-Realms`。沿用双服流程，二服使用另一个 `FW_REALM`。测试在同一事务中把两份资产和四条绑定复制到两个服组，玩家 UUID、物品实例 UUID、摘要和绑定版本完全一致。只在一服给 A 初始授权。二服没有本地模型文件。每阶段另查两组的实际授权行，和客户端回执、手持及远端第三人称绘制交叉核对。

| 当前连接 | 一服对 A 的授权 | 二服对 A 的授权 | A 看到的马娘枪 |
| --- | --- | --- | --- |
| 一服，阶段 0 至 2 | X+Y → Y → X+Y | 无 | 两把 → 远端 → 两把 |
| 二服，阶段 3 至 5 | X+Y | 无 → X → 无 | 无 → 手持 → 无 |
| 回到一服，阶段 6 至 7 | X+Y → Y | 无 | 两把 → 远端 |

两端切服使用原进程，旧连接释放后再进入下一个世界。验证的是游戏服务按服组查询和连接内资源的生命周期。数据库账户仍然受信任。需要数据库层的租户隔离时，应另配角色和访问策略。加上 `-Handoff` 可以检查二服独立授权前后同一把枪的外观。

## 批量安装与超预算重试

旧客户端将当前连接见过的所有目标计算在 16 项队列容量内。新增单元测试在处理完首批后复现第 17 个目标被拒收。现在同一容量连续处理 4,096 个目标，撤销、拒绝过期更新、排队期间替换、释放字节和断线重置分别测试。

下方复测命令可分别增加两个选项。两者使用独立的专服与两个真实客户端。

- `-Burst` 跳过数据库，可省略 `-PgBin`。专服使用正式消息在同一 tick 给 A 发送 24 个不同目标，再撤 23 个、撤最后一个、重放首批旧版本、下发 24 个新目标。测试直接调用 TaCZ 的手部和世界网格准备接口，核对相同宿主批次的缓冲身份和释放。没有让 48 把枪同时进入画面。
- `-Retry` 启用逐实例授权和观察者测试。在测试模组中将 A 首次入队的计费字节临时改为超预算值，触发正式拒收路径。之后正常换槽、丢弃、拾取、收起、重新展示、撤权和恢复授权。B 拾取后尝试回报 A 的当前版本，A 同时重复报告已失效的旧版本。两者均不应触发额外下发。

批量实测中，A 收到的 72 份模型包括 24 份刻意重放的旧消息。每份 62,986 字节，合计 4,534,992 字节。客户端在过滤前按目标核对摘要与计数。这个对照场景直接调用 `SkinModelUpdate.sendTo`，每个目标都发完整模型。由 PostgreSQL 服务管理的目标还可以使用[会话引用](#同一模型的多目标下发)。

| 阶段 | A 累计收到的模型包 | A 生效的目标 | 手部和世界的替换顶点缓冲总数 |
| --- | ---: | ---: | ---: |
| 登录 | 0 | 0 | 0 |
| 同一 tick 下发首批 | 24 | 24 | 2 |
| 撤掉前 23 个 | 24 | 1 | 2 |
| 撤掉最后一个 | 24 | 0 | 0 |
| 重放已撤销的版本 1 | 48 | 0 | 0 |
| 同一连接下发 24 个新目标 | 72 | 24 | 2 |
| 退出 | 72 | 0 | 0 |

本轮 B 未收到模型或材质消息。撤权前借到的目标对象不能再次申请网格。退出时检查了缓冲、贴图、CPU 图像与目标绑定的释放。16 次客户端目录扫描和两份 JFR 写入检查通过。[TaCZ 网格共享与预算记录](https://github.com/dalizi2333/TaCZ_Renovated/blob/862e0fa018171114c343e39ed91d2b99969d0f45/docs/records/FLYWHEEL_SHARED_MESH_26_1_2.md)列出缓冲计费方式和边界。

服务器按发送者的连接、玩家、适配器、目标和最近下发版本核对失败回执。匹配后只使该条已发记录失效。数据库继续检查授权，重发相同内容按 2、4、8、16、32 秒退避，等待下一轮查询并再次检查可见性，使用更高版本。授权取消或摘要变化会清除退避记录。正常接收无需逐包确认。客户端不能通过回执指定要取的模型或代替其他玩家收件。

本机 `-Retry` 十阶段实测，A 的版本 2 因测试计费超限而被拒，版本 3 重发后手部绘制 5,784 顶点，两次接收共上传一次手部替换网格。B 拾取后，A 看到 B 主手的 5,784 顶点模型，B 自己绘制 264 顶点的宿主。A 重报版本 2、B 报告版本 3，两个客户端均无额外收包。收起、重新选中、撤权和再授权后，A 累计四份模型（251,944 字节）和两次清除，B 收到零份。24 次目录扫描和两份 JFR 写入检查通过。此前客户端在正常拒收时写入了一条警告，触发了写入检查。协商成功的重试现由服务端记录调试信息，客户端写入检查保留原判定。

## 同一模型的多目标下发

在下方复测命令后加 `-Reuse`。这项测试开启逐件授权，关闭旁观者扫描。两台客户端均未预装皮肤。专服给 A、B 各放入 24 把标记各不相同的枪，所有目标都绑定同一份 Mare-io，只有 A 取得该模型的使用权。测试直接使用常规 PostgreSQL 查询和更新通道。

[服务器](../neoforge/src/main/java/dev/engine_room/flywheel/impl/ServerSkinBindings.java)先检查观察者的授权、目标和可见性，再按连接、适配器和内容摘要核对有效的已发记录。首件下发完整模型，其余目标可用 [32 字节摘要](session-skins.md#同一连接复用模型)关联本次连接已收到的内容。撤销、丢失可见性、失败回执或断开连接都会移除相应记录。没有协商引用与失败回执的客户端沿用完整包。每个目标仍各自占用发送和安装名额，数据库冷缓存读取仍遵循原有查询流程。

### 首批 24 件的载荷

测试端在消息解码前后读取缓冲区位置。完整模型的载荷为 63,058 字节，其中 FWS1 本体 62,986 字节。每条引用为 101 字节，含适配器、目标、版本和摘要。

| 发送方式 | 完整模型 | 引用 | 压缩前载荷 |
| --- | ---: | ---: | ---: |
| 逐件发完整包，按同一编码长度计算 | 24 | 0 | 1,513,392 字节 |
| 本机实测，协商引用 | 1 | 23 | 65,381 字节 |

首批减少 95.68%。统计只含两种模型消息的编码载荷，排除通道 ID、外层封包、网络压缩、授权查询与其他游戏流量。重复目标越少，能省下的流量越少。不同内容的模型仍分别传输。

### 回收、失败和重新登录

以下计数为各阶段新增的消息。测试在第 7 阶段让一次本来能命中的引用查询返回空，以便在真实游戏连接中触发失败回执和重新授权查询。

| 阶段 | 操作 | A 生效目标 | 新增完整模型 | 新增引用 | 新增清除 |
| ---: | --- | ---: | ---: | ---: | ---: |
| 0 | 双方未授权 | 0 | 0 | 0 | 0 |
| 1 | 授予 A | 24 | 1 | 23 | 0 |
| 2 | 解绑 23 件，含最先收到完整包的目标 | 1 | 0 | 0 | 23 |
| 3 | 加入第 25 件 | 2 | 0 | 1 | 0 |
| 4 | 解绑首批中剩余的目标 | 1 | 0 | 0 | 1 |
| 5 | 撤销 A 使用该模型的授权 | 0 | 0 | 0 | 1 |
| 6 | 恢复授权 | 1 | 1 | 0 | 0 |
| 7 | 加入第 26 件，模拟引用缺失 | 2 | 1 | 1 | 0 |
| 8 | A 重启并重连，B 保持在线 | 2 | 1 | 1 | 0 |

A 累计收到 4 份模型、26 条引用、25 条清除。模型和引用两类载荷共 254,858 字节。B 的三类消息在专服发送端和客户端解码端均为零。测试按背包内每件枪的标记核对绑定，通过手部和世界网格准备接口检查贴图及两份顶点缓冲的共享与释放。第 5 阶段和每次 A 退出时，已借用的缓冲、贴图和 CPU 图像均已关闭。24 次目录扫描和三份 JFR 写入检查通过。这里使用配套版本的本机客户端，没有混装旧客户端实测协议回退。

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

Windows 下使用 PowerShell 7.4 或更新版本、JDK 25、Node.js 22.2 或更新版本、PostgreSQL 17 的本地二进制文件和可用的图形桌面。先构建 [TaCZ 26.1.2 Fork](https://github.com/dalizi2333/TaCZ_Renovated/commit/5d03b76ef62f447fe0e8000ca6cf43f23472cfba) 的模组 JAR。以下命令假设两个仓库位于同一父目录。指定实际 JAR 和 PostgreSQL 的 bin 目录。不要设置已有的游戏服数据库连接变量。

```powershell
node ../TaCZ_Renovated/src/probe/make-gear.mjs 1 build/fixture
node tools/skin-service/make-mare.mjs build/fixture/mare-io.fwskin
./neoforge/src/verification/protected/run.ps1 `
    -Asset build/fixture/mare-io.fwskin `
    -TaCZJar '../TaCZ_Renovated/build/libs/tacz-1.1.8+neoforge.26.1.2.R3-hotfix4.jar' `
    -HostPack build/fixture/tacz/fwprobe `
    -PgBin 'C:/Program Files/PostgreSQL/17/bin'
```

脚本在 `neoforge/run/s2c/<随机目录>` 内创建独立的世界和客户端。除 `-Burst` 外，各模式还会建立临时数据库。测试服与数据库只监听 127.0.0.1。测试服使用离线 UUID，只验证分发逻辑，不验证公网身份认证。客户端不接收测试库凭据。双服模式由独立的[管理进程](../neoforge/src/protectedProbe/java/dev/engine_room/flywheel/protectedprobe/ClusterOperator.java)建表、写入样本和变更授权，游戏服使用只读账号查询皮肤。`-Handoff` 的宿主另有临时交接表的读写权限。单服数据库测试仍由服内探针操作新库。运行结束后停止数据库，保留测试目录供复核。客户端仍会保存正常的模组文件、日志和配置。探针不截图，JFR 只记录写入元数据和调用栈。TaCZ 的 `@OnlyIn` 迁移提示会打断自动进服，因此只在新建测试实例中关闭启动警告页面，日志仍保留。早期按内容 ID 的测试中，四次主动退出时服务端均记录了 `Connection reset`。每次客户端都先完成资源释放检查，进程退出码为 0，专服确认离线后才允许同 UUID 重连。

## 复测记录

本机 Java 路径在不开 HTTP 资产服务的情况下完成两次进世界及资源重载。稳态 240 帧，手持模型每帧绘制一次，网格无重复上传。停掉测试库后约 16 秒从 5,784 顶点退回 264 顶点。重启后恢复，再用 Java 撤权恢复宿主。过期写入被拒绝。

独立规模测试使用可丢弃的回环测试库。完成 init 后设置 `FW_REALM=bench-local`，运行 `java -cp $cp tools/JavaScale.java fixtures/mare-io.fwskin`。每次会写入 10 万个合成主体和 500 个调色板变体。先验证四份冷资产，再验证同一页中两人共用实例、其中一人无权和同一玩家另一个目标未绑定的情形。最后按已安装摘要顺序核对 782 页。一次实测耗时 1,415.5 ms，单页 P50 / P95 / P99 为 1.71 / 2.43 / 3.23 ms。计时不含造数、冷模型传输和 GPU 绘制。
