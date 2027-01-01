<!-- SPDX-License-Identifier: MIT -->

# 光影下的世界模型接入

Minecraft 26.1.2、NeoForge 26.1.2.126、Java 25。两端各装一个 [Flywheel-AIC](aic-install.md)，扩展标识 `flywheel_aic` 版本为 `1.0.7.8`。配套 YSM、TaCZ、拔刀剑和女仆都要求这个版本，DokiMobs 的最低要求仍是 `1.0.7.7`。本地验证用的客户端另装 Sodium 0.9.2、Iris 1.11.4 和[官方 Colorwheel 1.3.2 源码构建](minecraft-submission.md#官方-colorwheel)。这些光影依赖不放到专服。桌面程序有自己的后端。

这里的官方构建取自 `26.1/dev` 的 `322321b`。本机有两份产物。逐项比较 278 个文件，只有 `META-INF/neoforge.mods.toml` 的 NeoForge 最低版本不同，分别为 26.1.2.78 和 26.1.2.126。两者均使用相同的上游渲染实现。未修改 Colorwheel、Eyelib 或 GeckoLib。

## 世界绘制的范围

| 来源 | 交给 `colorwheel:indirect` 的内容 | 仍由宿主或其他阶段处理的内容 |
| --- | --- | --- |
| [DokiMobs](world-actors.md) | 兼容的世界模型、会话身体，含光照和投影 | Eyelib 动画及模组的变体决定。满足条件的同模型群组另可在 GPU 合成父子变换 |
| 车万女仆 | 公开身体、授权身体、换装后的本地 YSM 身体。装备继承本次提交的实体类型 | AI、背包、选装、握点和特殊材质。换装后仅一个身体生效 |
| 拔刀剑 | 第三人称刀身、刀鞘、刀架及掉落物的兼容层，含获准的会话网格 | 动作与挂点、第一人称、发光、附魔和特殊效果 |
| [YSM](ysm-iris.md) | 合格的世界身体及阴影。主画面与阴影使用同一帧求出的骨骼，按层独立提交 | 动作和局部姿态由 YSM 提供，可选 Flywheel GPU 层级与物理求解。手臂走 Iris 手部阶段 |
| TaCZ | 近景高模方块枪、第三人称和掉落的多边形枪身、按物品授权的替换网格。公开半透明镜片单独提交 | 枪械行为、第一人称、瞄具画中画、物品栏、工作台、额外弹匣等保持原先时机。多边形投影遵守 `[mesh_loader] MeshPolyInShadow`，默认关闭 |

只有活跃的世界实体阶段才设置持有者。嵌套调用结束后恢复上层，描边和独立视图不继承世界目标。装备提交使用当前实体，服务端授权仍按观察者和真实目标检查。变更、撤权和断线经过原有释放路径。引擎按网格、材质和阶段管理实例。刚性部件用宿主矩阵，蒙皮实例用独立骨骼缓冲。GPU 已解算的姿态用设备内复制。调试用的读回和计数不装进发行包。

关闭光影通常仍用原有直接路径。缺少官方 Colorwheel、非目标后端、缓冲绑定冲突、模型布局不匹配或材质不受支持时保留相应的宿主或直接绘制。YSM 保留 Iris 实体路径。全局对照使用 `-Dflywheel.actor.indirect=false`。单独对照可以按需使用 `-Dysm.colorwheel=false`、`-Dtouhou_little_maid.aic.host=true`、`-Dslashblade.aic.host=true` 或 `-Dtacz.flywheel.enabled=false`。最后一个开关还会影响 TaCZ 的其他适配。

### 下游怎样避免漏画或重复绘制

1. 在客户端加载世界前调用 [WorldActors.requestShaderPass()](../common/src/backend/java/dev/engine_room/flywheel/backend/actor/WorldActors.java)。这一步登记需求。实际后端仍由 Flywheel 和客户端光影环境选择。
2. 每次提交时重新取 `WorldActors.current(level)`。装备需要从当前上下文读取 `entityType()`，沿用真正的持有者或地面物品类型。没有上下文、遇到描边或处理独立视图时，保留宿主的绘制顺序。不要跨帧保存这个对象。
3. 刚性部件使用 `submit`，传入原始姿态、光照和材质。投影阶段保留 Iris 提供的视图变换。只有返回 `true` 时才省去对应的原始层。其余层照常提交。
4. 蒙皮模型先用 `acceptsSkin` 检查。如需最终人形动作，用 `afterEntity` 在同一实体提交结束前读取。回调中再次确认实例、授权和阶段仍然有效。实际的 `submitSkin` 同时接收不透明与透明层。嵌套绘制占用缓冲后仍会发生容量不足，返回 `false` 时按原路径提交整个身体。撤权或已淘汰的旧实例直接丢弃。

## 实际绘制怎么确认

测试使用专服和本机构建的 NeoForge 模组。客户端在间接绘制调用前核对活跃后端、主画面或阴影阶段、实际纹理和索引数量。只统计存活实例，使用 `GL_SAMPLES_PASSED` 测量该次命令组。多个宿主都能匹配时放弃归因。带 `@纹理命名空间` 的测试逐层要求可见样本，避免把女仆本体当作手中武器。普通方块标记另计。采样时的同步会影响帧时间。

| 实测场景 | 结果 |
| --- | --- |
| 女仆 | Photon v1.4 和 Complementary Unbound r5.8.1 均画出主画面和阴影。后者两名同款女仆在单条命令中有两个有效实例，共 3,024 个索引，主画面和阴影样本分别为 40,220、4,710。Winefox 对应 14,688 个索引和 28,637、2,532 个样本 |
| 拔刀剑 | Photon 无 PAL，Complementary 加 PAL 1.3.1，均覆盖世界和阴影。后者主画面与阴影累计提交 834、880 层，9 个网格均已释放 |
| YSM | Mare-io 身体在两款光影下各检查近焦和远焦。两次近焦分别求解 785、786 次，无合成后回退。单独禁止角色投影后脚边地面明显变亮，移焦时人物和远景清晰度反向变化。详见[定量对照](ysm-iris.md#1078-世界实例复测) |
| TaCZ 方块枪 | 5,076 顶点 Glock 先在盔甲架、再落地，两款光影的两种位置各有 7,614 索引的主画面与阴影命令。网格各创建和释放一次，独立绘制和宿主回退计数均为零 |

### 五个下游同时加载

Photon 加 PAL 1.3.1 时，三名女仆分别执行近战、携刀和开枪。Glock 持有和落地用同一布局。先仅在女仆手中显示，再与地面的副本同场，最后仅留地面物品。两种单独显示阶段分别核对 `touhou_little_maid:maid` 和 `minecraft:item`。两个位置各有 7,614 个索引，主画面与阴影样本分别为 146 / 55 和 2,091 / 237。宿主弹药从 10 降至 9，目标受到伤害。近战女仆换上本地 YSM 身体后确认 22 帧握点有效，主画面和阴影各提交 22 次，姿态求解 22 次。清场后女仆的 3 个网格、刀剑的 2 个网格及枪身缓存都释放。

在 Complementary 中将同场枪械换成装有 TA31 瞄具、RK-0 握把和 Pioneer 枪口制退器的 M4A1。专服检查了三个附件的标识，开枪后弹药从 10 降至 9，目标受到伤害。枪身在手中和地面各有 17,418 个索引，主画面与阴影可见样本分别是 910 / 14 和 7,116 / 356。首次发现部件数超过单页容量时，TaCZ 用原有方式提交一次。之后复用折叠后的网格，持枪 248 次、地面 226 次。上传和释放各一次，清场后该缓存从 418,032 字节回到零。换装女仆的握点有效 23 帧，主画面、阴影和姿态求解各 23 次，无合成后回退。

最后用 Photon 和同一把三附件 M4A1 重跑可见性检查。持枪和掉落物仍各有 17,418 个索引，主画面与阴影样本分别为 924 / 204 和 7,013 / 610。首次由宿主提交一次，随后持枪 262 次、地面 241 次。枪身共上传和释放一次，清场后缓存归零。女仆和刀剑各释放 3 和 2 个网格。YSM 换装后的 22 帧握点、主画面、投影和单次姿态求解均通过。两端加载的 6 个配套模组与安装测试产物逐一比对了 SHA-256。

### 三名女仆的提交耗时

Windows、RTX 3060 Laptop、854 × 480、渲染距离 4、关闭垂直同步。JVM 用 Java 25，`ActiveProcessorCount=3`，客户端堆上限 1,152 MiB。五个下游和 PAL 同装，计时对象为三名女仆与装备，未布置羊群。第一名已换本地 YSM，另两名携带拔刀剑和三附件 M4A1。地面有同款枪。固定相机、站位、时间和天气。保留动画与掉落物旋转，不逐帧冻结姿态。

两边都开启同一个光影包，常规后端都为 `colorwheel:indirect`。测试模组只在对照段让 `WorldActors.current` 返回空值。此时女仆、刀剑和方块枪走各自的宿主实体绘制，YSM 用独立的 Iris 路径。世界段恢复自动选择。对照段逐帧核对 5 个宿主计数和 7 个世界计数，世界段逐帧检查 7 个世界计数都增长。主画面与阴影都在采样范围内。此轮不启用可见样本查询，也不把清场、切换和首次网格上传放入计时。

两种路径各预热 384 帧。令 A 为宿主对照、B 为世界提交，正序为 `ABBA BAAB`，反序交换 A 和 B。每段再预热 64 帧，采 160 帧，每轮记录 1,280 帧。使用渲染开始和结束时的 OpenGL 时间戳，整段采完再取结果。表格单位为毫秒，箭头方向都是宿主 → 世界。先按段取相应分位数，再对同一轮每条路径的四个结果取中位数。

| 光影与顺序 | CPU 提交 p50 | CPU 渲染 p50 | CPU 渲染 p95 | GPU 区间 p50 | GPU 区间 p95 |
| --- | ---: | ---: | ---: | ---: | ---: |
| Photon 正序 | 12.012 → 6.670 | 16.328 → 11.559 | 22.246 → 15.347 | 5.783 → 10.479 | 23.925 → 15.791 |
| Photon 反序 | 12.222 → 7.476 | 16.882 → 12.673 | 25.672 → 17.106 | 6.212 → 12.109 | 26.244 → 17.495 |
| Complementary 正序 | 13.208 → 6.265 | 17.703 → 10.108 | 24.748 → 14.006 | 5.849 → 9.359 | 27.572 → 13.687 |
| Complementary 反序 | 11.352 → 5.952 | 15.147 → 9.497 | 21.895 → 13.165 | 4.864 → 9.029 | 21.651 → 13.020 |

CPU 提交列取实体提交、实体特性绘制与 Flywheel 引擎执行的时间并集，重叠调用只计算一次，包含该范围内的等待。CPU 渲染列覆盖渲染帧开始到结束事件。GPU 列是两个 GPU 时间戳之差，包含队列等待和工作间空隙。三个区间会重叠，不能相加，也不能把时间戳变化直接归因于某个着色器。

四轮共 5,120 个计时帧，按每两个相邻段组成 16 对。16 对的 CPU 提交和渲染 p50、p95 都缩短，GPU 区间的 p50 都变长、p95 都缩短。本场景支持让符合条件的模型自动使用 Colorwheel，主要收益在 CPU 提交。显卡负载更高时需要重新测量。这里没有测量单个着色器或单一宿主的净耗时，也没有测试大规模并发。

世界段每帧记录到 19 次间接多绘制调用、24 个命令槽。刚性部件主画面和阴影各 7 层，合计写入 96,768 字节的矩阵数据。Photon 两轮和 Complementary 反序另统计了 YSM 骨骼，两个阶段合计在显卡内复制 15,616 字节，CPU 上传 0 字节，当前骨骼缓冲容量为 65,536 字节。只计入世界路径的这两类姿态数据。未统计材质、宿主绘制的全部传输或显卡总显存。采样段内没有重写受检查的模型网格。切换路径会清退部分缓存，各轮结束时检查了枪身、刀剑和女仆网格释放。

### 观察者隔离和材质

专服使用本地 SQLite。在双客户端测试中只有 A 获得外观。B 同样看到公开物体。下述为对应场景的服务端下发和客户端绘制检查，文件扫描和 JFR 覆盖测试目录及观测到的写入。

- 羊、女仆和刀架同场。两款光影各核对两端共 28 个检查点，含重连、重载、骨架不匹配和恢复。每轮 A 收到 18 份完整数据共 266,959 字节、6 次引用和 8 次清除。B 的三项均为零。两端每轮各有 14 个写入检查点，均通过。女仆在本地 YSM 和会话身体之间切换，分别核对两种纹理的主画面和阴影命令。
- 单独在检查场景里隐藏刀架会话主体和发光层、只留发光层、恢复完整效果。固定相机下目标色像素的五帧中位数在 Photon 为 0、17、2,342，在 Complementary 为 0、1,441、316。后者的发光条会被实体刀鞘遮挡，因此必须和两组对照分别比较。
- Photon 下[羊身会话材质](protected-actors.md#photon-会话材质取样)在 6 个检查点核对实际绑定与 G-buffer。最后一次 `_s.B` 为 0、160、255 的三个区域分别为 3,369、1,233、1,703 个像素。这个结论仅覆盖该材质和光影包。
- TaCZ 单独给 A 装光影、Sodium、Iris 和 Colorwheel。使用带附件的 5,784 顶点 Mare-io 枪身，B 的原枪为 264 顶点。第一人称用独立的 Iris 手部程序，地面和 B 拿起后的第三人称各用一条有效的 Colorwheel 枪身命令。三种视图都校验了法线与高光图。镜片使用公开底图单独提交。正面时镜片可能被剔除，测试分别检查命令覆盖和可见样本。
- 默认多边形阴影配置下，Photon、Complementary 分别检查 A 的 757 和 664 帧，未见空帧、原枪回退或误入普通收集器。交接中分别有 8、7 帧出现多个位置，含手部和拾取动画。B 换手时分别有 13/907、13/744 帧没有标记枪，先前的原枪场景也有短暂空档。两轮 A 各收到 3 份共 195,102 字节，清除两次，B 为零。
- 另给 A 开启 `MeshPolyInShadow`。Photon 下在地面和 B 拾取后分别测到 1,238、1,466 个枪身阴影样本。两次检查都与主画面确认的位置同时进行，防止误用较早出现的本地持枪投影。A 的 361 个交接采样帧未发现空帧或原枪回退。
- Complementary 联合角色与枪皮测试中，工作台打开 4 次，预览绘制 8 次，跨 3 个缓冲。热重载关闭旧缓冲并保留有效授权，撤权后释放。开关光影时，常规标记经历 `flywheel:indirect → colorwheel:indirect → flywheel:indirect`，每次均恰好一个可见实例。第三人称镜片正面、右侧、近景、左侧、回到正面各采样 5 帧，累计样本为 0、564、18、35、0。世界枪身在光影下核对一条有效命令。A 收到 6 份模型共 508,458 字节，清除 4 次，B 收到零个模型和零字节。两端各通过 8 个写入检查点及文件扫描。

### 只装 Iris 和 Sodium 的对照

用 Photon 重跑同一把三附件枪的交接，保留 `-RequirePbrSamplers`，不传 `-ColorwheelJar`。A 的常规后端为 `flywheel:off`。TaCZ 独立使用 Iris 手部和世界程序。A 在持有、落地、B 拾取后三处分别测到 161,992、3,945、2,723 个可见样本，各 5,784 个顶点。739 帧中未发现空帧、原枪回退或误入普通收集器，交接有 8 帧出现多个位置。B 只画 264 顶点的原枪，换手时有 10 / 820 帧空档。A 共收到 3 份模型、195,102 字节，撤销两次，B 为零。两端均通过释放、客户端文件和写入检查。两种路径都存在短暂交叠，不能只凭重叠帧数断定同一位置画了两次。

## 复测入口

使用 PowerShell 7.4 或更高版本，在 Flywheel-AIC 的根目录运行。变量均指向本机已有的 JAR、仓库或授权测试文件。三个光影依赖仅由 `-ClientMods` 或 A 的隔离光影目录引入。单场景结束后再启动下一个，以免共享 Gradle 游戏运行参数。

```powershell
$run = './neoforge/src/verification/actors/run.ps1'
$clients = @($iris, $sodium, $colorwheel)
$all = @($fw, $tacz, $ysm, $eyelib, $doki, $blade, $maid)
$sh = @{ ClientMods=$clients; ShaderPack=$photon }

& $run @sh -Mods $fw,$maid -Sources "$maidRepo/verification/actors" `
    -CheckWorld 'touhou_little_maid:maid'
& $run @sh -Mods $fw,$blade -Sources "$bladeRepo/verification/actors" `
    -CheckWorld 'minecraft:player','slashblade:blade_item_entity','slashblade:blade_stand_entity'
& $run @sh -Mods $fw,$tacz -Sources "$taczRepo/verification/world-cubes" `
    -CheckWorld 'minecraft:armor_stand@tacz','minecraft:item@tacz'

$loadout = @('touhou_little_maid:maid@touhou_little_maid','touhou_little_maid:maid@geckolib',
    'touhou_little_maid:maid@tacz','touhou_little_maid:maid@slashblade',
    'touhou_little_maid:maid@ysm_aic','minecraft:item@tacz')
& $run -ClientMods ($clients + $pal) -ShaderPack $photon -Mods $all `
    -Sources "$maidRepo/verification/equipment" -CheckWorld $loadout

$bodies = @{
    Mods = @($fw,$doki,$eyelib,$blade,$maid,$ysm)
    ProtectedActors = $true
    SecondViewer = $true
    ExactReturn = $true
    LabMaterials = $true
    YsmMaid = $true
    SessionIndirect = $true
    CheckWorld = @('minecraft:sheep','touhou_little_maid:maid','slashblade:blade_stand_entity')
}
& $run @bodies -ClientMods $clients -ShaderPack $photon -SessionPbr
& $run @bodies -ClientMods $clients -ShaderPack $comp
```

单独检查 YSM 的方法见[角色复测说明](ysm-iris.md#复现)。`$pal` 是可选的官方 Player Animation Library。女仆装备场景默认使用 Glock，可在隔离测试进程的 Java 参数中加入 `-Dmaid.rifle=true` 改用带附件的 M4A1。只有使用公开模型的场景会保存画面。

装备计时需要同一分支的验证代码。每次单独运行下面的命令，分别给 `$pack` 传入两个光影包，`$reverse` 依次为 `'false'` 和 `'true'`。这一轮不使用 `-CheckWorld`。

```powershell
$before = $env:JAVA_TOOL_OPTIONS
try {
    $env:JAVA_TOOL_OPTIONS = "$before -Dmaid.rifle=true -Dactor.timing.reverse=$reverse"
    $result = & $run -ClientMods ($clients + $pal) -ShaderPack $pack -Mods $all `
        -Sources "$maidRepo/verification/equipment" -ViewerAHeapMiB 1152 -WorldTiming 6>&1
    & ./neoforge/src/verification/actors/Measure-WorldTiming.ps1 -Result $result
} finally {
    $env:JAVA_TOOL_OPTIONS = $before
}
```

[汇总脚本](../neoforge/src/verification/actors/Measure-WorldTiming.ps1)检查完成标记、段落顺序、帧数和网格重写，再按毫秒输出各段统计。`PairedDeltaMs` 是每对相邻段的世界时间减宿主时间后所得的中位数，`FasterPairs` 是四对中世界路径耗时更短的对数。

枪身交接使用[三附件测试目录](flywheel-aic-postgres.md#三附件与半透明镜片)和 FWS2。联合工作台另用 FWY2。每个 `$fixture` 目录下的 `mods` 放 Iris 和 Sodium，`shaderpacks` 放单个光影 ZIP 和对应的选项文件。启用包的法线、高光、实体投影。官方 Colorwheel 以参数单独提供。

```powershell
$test = './neoforge/src/verification/protected/run.ps1'
$common = @{
    TaCZJar=$tacz; HostPack=$publicGun; Asset=$fws2
    Parts=$true; LocalStore='SQLite'; IrisFixture=$fixture
    ColorwheelJar=$colorwheel; RequirePbrSamplers=$true
}
& $test @common -Instances -Observers
& $test @common -Instances -Observers -PolyShadows
& $test @common -YsmJar $ysm -AvatarAsset $fwy2 -Combined -Workbench
```

同时运行两端内存紧张时，保护测试可通过 `-ServerHeapMiB 850 -ViewerHeapMiB 1152` 分别限制专服和每个客户端的 Java 堆。这些参数仅用于本机探针，不修改用户游戏的启动参数。仍需为显卡驱动、系统和堆外内存留出空间。

## 范围

从实际 JAR 启动客户端标题页和专服，6 个文件提供 9 个模组 ID，专服启动一次资产服务，加载 5 个适配器。双端各验证 8 组拒绝启动的配置，包括缺少后端、仅有官方 Flywheel、扩展标识版本过低、上一版 1.0.7.7 及四个互斥的旧标识。两端完整安装的 6 份文件各自通过 SHA-256 比对。复测方法见[依赖与安装检查](aic-install.md)。

完整安装的专服有独立的行为兼容警告。Eyelib 21.1.42 的 `VanillaBehaviorEntityLoader` 报告部分事件解析失败，包括 `has_component`、`has_biome_tag` 等条件。上轮角色分支的专服也有同类警告。上述完整安装检查中随后报告载入 121 个行为实体，资产服务和 5 个适配器正常启动。这里验证了所列的渲染、下发和装备操作，未逐项验证这些事件的游戏行为。

本轮本地单测共 240 项，失败、错误和跳过均为零。Flywheel 的 common 和 NeoForge 分别为 116 和 29 项，女仆 12 项、拔刀剑 9 项、YSM 的 NeoForge 模块 56 项、TaCZ 18 项。Flywheel 另跑原生和兼容两种游戏审计。对上个扩展版本的 JAR 做逐项比较，`dev/engine_room/flywheel/api` 下 189 个类完全相同。新接口位于后端扩展，仍需核对最低扩展版本。

这些结果证明相应层有可见绘制，授权和重载在所列场景下生效。不能据此推算 FPS、显存收益或大规模负载。没有覆盖所有材质、驱动、第三方光影包和透明排序。客户端测试没有把会话外观写到受检查的存储位置。更完整的下发边界见[会话外观](protected-actors.md)。
