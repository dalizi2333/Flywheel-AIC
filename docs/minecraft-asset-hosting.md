# Minecraft 可渲染资产托管

适用 Minecraft 26.1.2 的 NeoForge 模块。桌面应用继续由各自的模型库加载资源。本文与[资产数据库](asset-database.md)分别描述可重建的渲染数据和需要备份的业务数据。

## 信任边界

|来源|持有者和寿命|允许的操作|
|---|---|---|
|本机启用的明文资源|适配器枚举，Flywheel 索引|按需重新编译，可停服后删除缓存|
|服主主动导入的资产、付费授权、业务绑定|启动时锁定的 SQLite 或 PostgreSQL|只能通过显式管理操作修改，需单独备份|
|客户端收到的受保护模型、纹理和实例状态|当前连接及其 GPU 资源|撤权、断线或实例离开可见范围时释放相应引用，不写入任何本地库|

客户端扫描器只接收受信的本机来源。不得把会话模型、服务端下载的资源包、接收缓冲区或玩家身份传给本地编译接口。授权逻辑仍要按观察者检查，命中本机编译缓存不能替代这一步。内存驻留能限制正常客户端的持久化行为，无法阻止拥有本机控制权的人自行抓取内存。

## 资源重载与批量校验

1. 在资源重载的准备阶段按包优先级枚举最终可见资源。每个逻辑资产用一个 `PackSource` 表示，包含稳定 ID、解析器版本、产物格式、主文件和全部影响编译结果的依赖，以及一个工作线程可调用的编译函数。每个输入都应能重新打开。影响结果的配置需加入解析器版本或输入。
2. 为每个独立的完整扫描范围指定单独的 `PackIndex`。其本机缓存位于 `.cache/flywheel-aic/<scope>.sqlite`。同一范围的扫描串行执行，数据库代次变化使已存产品过期。枚举失败时不要把部分结果交给同步接口。明确传入空集合才表示整个范围已无资源。
3. `inspect` 批量比较，返回每项的 `HIT`、`MISSING`、`CHANGED`、`EXPIRED` 或 `CORRUPT`，另列出已删除 ID。`synchronize` 在同一事务中完成检查、增量编译、分批写入和删除，返回轻量句柄。编译结束后再次检查输入摘要，检测到变化或中途异常会回滚。手动调用 `inspect` 只用于诊断，无需在每次同步前重复调用。
4. `read(handle)` 用于工作线程按需提取单项。`prepare` 适用于创建模型时不能等 I/O 的宿主，它在同一次查询中将唯一产物解码成只读值，预算按唯一编码字节总量检查。解码器不得分配 GPU 资源。只有整个事务成功后才在应用阶段发布新映射。
5. 命中仍会读取输入并校验产物摘要，省去源格式解析和烘焙。默认最多 4 个并发指纹任务、1 至 2 个并发编译任务，使用 Java 25 虚拟线程和进程共享信号量。每个资产最多 4096 个输入，输入总量及单个编译结果分别限 96 MiB。单次最多 65536 个逻辑资产。每 32 项或累计到 4 MiB 就提交一批 SQL，一次事务提交整个范围。上述预算独立于网络消息上限。

同一机器上每个运行中的实例应有独立游戏目录。结构损坏的编译库会保留为同目录的 `.damaged-<UUID>` 文件，下一次完整扫描重建。只读、忙碌或未知版本不会被自动覆盖。可重建缓存不需要上传给服务器或其他玩家。

## 客户端宿主

|范围|命中后直接使用|宿主仍要保留或处理|
|---|---|---|
|YSM 的 `ysm_local`|身体、双臂、顶点、骨架、本地姿态约束、基础图及配对 LabPBR 像素。工作线程只读选中的产物，上传后丢弃暂存像素和源顶点|动作选择、局部姿态、手臂和玩家绑定、定位点、必要的骨架及 Java 后备状态。没有在这里移植上游 Native 或全部控制器|
|TaCZ 的 `tacz_geometry`|有效的 `geo_models` 及其中的 poly_mesh。命中后直接使用解码好的共享列数据，按需从紧凑二进制恢复各自可变的方块字段|物品逻辑、动画、附件、纹理管理器和材质。光照变化与 TML 回退仍需不可变的 CPU 顶点列。不能丢弃这些列后再承诺同样的回退能力|

YSM 仅索引自带示例和 `config/yes_steve_model/custom/<名字>/ysm.json` 下的本地明文目录，每个目录内文件均计入依赖。选择仍用 `active.txt`。TaCZ 在资源包覆盖生效后取最终资源，仅持久化受信的 `DEFAULT` 和 `BUILT_IN` 来源，其余保留原加载器。TaCZ 库按唯一编码产物合计限 96 MiB。某些预置宿主内容本来就在客户端，它们与服务端授权的替换皮肤分开。关掉 Flywheel 的 TaCZ 仍能用原始加载路径。

### 上传和释放

`RenderAssets<K,G>` 在渲染线程上以布局键查找共用上传。只在首次 `acquire` 时调用上传函数。每个 `Instance<S>` 拥有独立的可变状态，`share` 仅能引用仍驻留的键。最后一个使用者关闭时释放静态对象，失败时保留仍在使用的旧实例。计费是适配器声明的静态和实例字节，无法涵盖驱动所有分配。接口不保存编译、上传的闭包，不执行网络或磁盘 I/O。

- YSM 把自身选择与远端玩家分池。远端同一摘要可共享静态网格、材质和骨架，每个用户有自己的姿态缓冲和弹簧历史。
- TaCZ 分开管理本地刚体与会话替换。只有逐段顶点来源和烘焙光照相同的本地布局才能共用。手部、地面、他人持有、工作台、光影及附件的替换布局分别校验。最后一个引用关闭时销毁对应缓冲。
- 在上下文可用时调用 `invalidate(false)`，确认上下文已经丢失后调用 `invalidate(true)`，避免删除新上下文中同名资源。后续由宿主从仍有效的来源重新申请。真实资源重载已测，失去整个显卡上下文的情况只验证了接口语义，未触发驱动重置。

### 本次客户端回归

- 使用[单人脚本](../neoforge/src/verification/database/singleplayer.ps1)在两个世界间重启。主人只导入一次 FWY2，初次启动和重新进入分别连续 20 次观测到角色绘制。在第二次启动时写入无效的外部库配置，内置服仍只读写本机库。在线撤权后连续 20 次确认已退出模型绘制。
- 三个客户端使用[同一观察者在线切换外观](flywheel-aic-postgres.md#同一观察者在线切换外观)的 `-HotSwap` 路径。A 三次正常替换均为零原版插帧。另故意暂停三次烘焙，旧权限失效时未保留旧角色，另两次旧权限仍有效时各保留 3 帧，首末帧间隔约 50 毫秒，随后回到原版。过期任务未上传。B 只收到自己获准的一个模型，C 收到 0 字节。三端退出释放和 JFR 文件写入审计通过。
- 热切换与重载的复测使用隔离的测试实例。这里的零原版插帧仅适用于正常完成的三次切换。没有做大规模负载测试。

## 服务端数据包

在当前世界启用的原版数据包里放置下列文件，按数据包优先级取有效内容。目录中的所有文件都纳入依赖。使用 Minecraft 合法的命名空间和小写路径。服务端在启动及全服 `/reload` 后后台扫描，本地编译库为 `.cache/flywheel-aic/server_compiled.sqlite`。同一区域切换数据源时重新校验库代次。只有成功完成同步的整批结果才能发布。观察日志中的 `server pack index` 确认刷新结果。

|位置|编译入口|限制|
|---|---|---|
|`data/acme/flywheel/ready/*.fwskin` 或 `*.fwavatar`|Flywheel-AIC 自带|已经打包且通过会话解码检查的文件|
|`data/acme/flywheel/ysm/mare/ysm.json`|服务器安装本次 YSM Fork|spec 2 身体和双臂、单套纹理、Bedrock 1.12.0 方块、可选成对 PBR 和受限 `flywheel.physics.json`、`flywheel.motion.json`。不接收 `files.player.physics` 完整格式、任意动画控制器或脚本|
|`data/acme/flywheel/tacz/mare/skin.json`|服务器安装本次 TaCZ Fork|单份 Bedrock poly_mesh，1 至 32 段、至多 4,096 个面，16×16 材质和 32×32 图标。保留宿主原枪和附件的行为|

TaCZ 测试输入的清单如下。最后两项可同时省略。这个清单只定义本次独立网格输入，普通枪包继续由 TaCZ 加载。

```json
{
  "version": 1,
  "model": "model.json",
  "palette": "palette.png",
  "icon": "icon.png",
  "normal": "normal.png",
  "specular": "specular.png"
}
```

其他宿主可在模组构造时调用 `ServerAssetPacks.register` 注册目录、清单、解析器版本、类别及编译回调。输入仅在编译期间可用。服务器重新验证产物的类型和原有网络上限。未注册目录不会产生条目。数据包不能授予权限，也不会自动覆盖玩家绑定。

### 明确导入与授权

按[本地管理步骤](asset-database.md#管理本地角色)准备 `$cp`、`$tool`、`$game` 和 `$id`。以下示例先列目录，再把一份经服主确认的角色产物归档并授权。将示例摘要换成目录中该条目的完整值，将版本 0 换成 `show` 返回的当前版本。

```powershell
java -cp $cp $tool catalog $game
java -cp $cp $tool --local $game show $id
java -cp $cp $tool --local $game equip-index $id 0 $game acme:ysm/mare '<sha256>'
```

`catalog` 只列出本机服务器已发布的编译产物。第一次扫描前目录为空，命令会提示启动服务器，不创建数据库。索引损坏或格式不匹配仍会报错。直接用 `equip` 导入的授权请按目标用 `show` 查询。示例中第一个 `$game` 是本地业务库所属的实例，第二个是编译产物来源。

目录 ID 和摘要必须同时匹配。使用 PostgreSQL 的服主应配置相应的管理端环境，省略 `--local $game`，保留指向所选数据包索引的目录参数。物品还需[配置目标适配器](flywheel-aic-postgres.md)。`equip-index` 与 `equip` 一样会导入归档并创建明确的授权和绑定，不能由资源扫描代为调用。删除数据包不会吊销已购权限。要撤权请用 `revoke`。

发送时先查可见性和授权，再按授权摘要分组读取。编译库过时、缺失时可使用业务库中已归档的相同摘要，发送前复核绑定。更换数据库、恢复空库、删除编译索引均不会生成付费授权。编译库和授权库都在服务器，客户端接收会话数据时不调用本机编译器。

## 本地复测

下列验证需要 JDK 25、PowerShell 7.4+、配套的 [YSM 7c39efc1](https://github.com/dalizi2333/YesSteveModel/commit/7c39efc123ae8b72741a19437ea610e45c81f0f5) 和 [TaCZ 3d71f297](https://github.com/dalizi2333/TaCZ_Renovated/commit/3d71f297d199af2358b504a72341e6060c23622d)，以及可自行用于测试的模型。只在新建的测试目录运行。源目录 `build/fixture/raw/ysm/mare/` 放入[已通过 FWY2 打包](flywheel-aic-postgres.md#选择-fwy2-材质和动作)的明文源，`advanced.fwavatar` 须来自这份输入。枪械生成器会同时得到已打包与未打包两份输入。

```powershell
node tools/skin-service/make-mare.mjs build/fixture/mare.fwskin --pbr --source build/fixture/raw/tacz/mare
./gradlew :flywheel-neoforge:jar :flywheel-neoforge:test :flywheel-common:test
```

使用[双服复测的变量](item-handoff.md#复测双服交接)，将对应的 JAR 路径改为本次配套构建。打包服实例会在临时目录内操作副本。

```powershell
$raw = 'build/fixture/raw'
& ./neoforge/src/verification/database/restart.ps1 -PgBin $gun.PgBin -YsmJar $body.YsmJar -TaCZJar $gun.TaCZJar -ServerSources $raw
& $test @gun @body -Combined -ServerSources $raw -LocalStore SQLite
& $test @gun @body -Combined -ServerSources $raw -LocalStore Fallback
& $test @gun @body -Combined -ServerSources $raw
```

- [重启验证](../neoforge/src/verification/database/restart.ps1)使用四个实际服务器进程，覆盖降级、PostgreSQL、再次 PostgreSQL 和默认 SQLite。热启动、无变化重载、单项变化、移除、恢复、故意损坏清单同时移除另一项、修复后全命中都要通过。编译失败应显示出错资源 ID，不输出原始解析器消息。
- [字节往返](../neoforge/src/verification/database/PackRoundTrip.java)以配套生产 JAR 和管理工具依赖作为 classpath。参数依次为新目录、原始源目录、预期的 `.fwskin`、预期的 `.fwavatar`。两项应逐字节相同。手工管理时还需确认过时摘要被拒绝，版本检查及撤权继续生效。
- 双客户端测试的三种数据库模式各验证两次已授权的本地编译产物读取。发送计数由服务端汇总，客户端同时检查接收回执、释放、每阶段的本地数据库及编译索引、目录内容和 JFR 写入记录。外部 PostgreSQL 测试使用本机临时实例，不涉及真实云端账户。
