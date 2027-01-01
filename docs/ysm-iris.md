# YSM 在 Iris 中的实体光照、投影与景深

适用于 Minecraft 26.1.2、NeoForge 26.1.2.126 和 Java 25。两端安装 [Flywheel-AIC 1.0.7.8](aic-install.md) 及配套 YSM-AIC。世界实例测试使用 YSM 的 `codex/26.1.2/colorwheel-hosts` 分支。以下光影选件只放在客户端。实测版本为 Iris 1.11.4、Sodium 0.9.2 和可选的官方 Colorwheel 1.3.2。

## 使用

1. 加载支持的本地角色或取得会话角色授权。选用提供实体着色、动态阴影、景深的光影包，在包内开启要使用的效果。材质有配对的法线和高光贴图时，启用对应的资源包支持。
2. 第三人称观察角色正面、地面投影和遮挡。切回第一人称可查看模型自带的左右臂。TaCZ 等宿主仍负责手持物和对应动作。
3. 调整光影包焦点，人物和远景将按深度分别清晰或失焦。关闭包时回到 YSM 原先的绘制路径。服务器上无需配置光影。

| 在测试包内改动的选项 | 实体与材质 | 景深 |
| --- | --- | --- |
| Photon v1.4 | `NORMAL_MAPPING=true`、`SPECULAR_MAPPING=true`、`ENTITY_SHADOWS=true` | `DOF=true`，`DOF_FOCUS=4.0` 或 `14.0` |
| Complementary Unbound r5.8.1 | `RP_MODE=3`、`ENTITY_SHADOW=2` | `WORLD_BLUR=2`，`WB_DOF_FOCUS=4` 或 `14` |

## 绘制顺序

- 生物提交时，YSM 保留宿主的姿态、受伤覆盖、光照、颜色和实体标识。主世界和阴影分别提交。骨骼、物理与动作按每个实例每帧最多求解一次。相机和太阳使用各自的视图变换。装备、名称和其他层仍由宿主控制。
- 使用官方 Colorwheel 1.3.2、当前后端为 `colorwheel:indirect` 且槽位可用时，世界身体进入 [WorldActors](../common/src/backend/java/dev/engine_room/flywheel/backend/actor/WorldActors.java)。YSM 等待本次实体的姿态回调结束，读取一次已合成的宿主动作。两个阶段分别复制相同的骨骼结果，主画面无需重复推进动画。骨骼为 GPU 结果时直接复制缓冲区，每根 128 字节，CPU 结果则只上传现有姿态。透明与不透明部件共用本次提交的骨骼数据。
- [SkinnedGeometry](../common/src/backend/java/dev/engine_room/flywheel/backend/actor/SkinnedGeometry.java) 只接受同骨骼、同分区且两个重复顶点完全相同的 `012,230`。保留每个四边形 112 字节的重建数据，YSM 将这部分计入资源预算。遇到不匹配的网格、槽位冲突或容量不足，整个身体保留原路径。第一人称手臂继续用 Iris 手部阶段。
- 独立路径的 [SkinnedEntityPass](../neoforge/src/main/java/dev/engine_room/flywheel/backend/actor/SkinnedEntityPass.java) 直接使用常驻网格和骨骼缓冲。[计算着色器](../neoforge/src/main/resources/assets/flywheel/pose/entity.comp) 把每顶点 36 字节的三角形数据转换为 Iris 当前的 56 字节扩展实体格式，包含法线、切线、UV 中心、分部件光照、颜色和标识。支持 GPU 调色板，也能上传已有 CPU 调色板。渲染线程复用输出缓冲，正式绘制无需读回蒙皮后的顶点。
- 实体裁剪、半透明、阴影和第一人称手部分别在宿主对应阶段使用活动程序、投影与深度目标。世界合成前就有角色深度，光影包据此处理景深和遮挡。材质链接把基础纹理及成对的法线、高光纹理提供给 Iris。阴影程序按包需求只取基础纹理也能正常工作。
- 车万女仆等使用本地 YSM 的宿主可传入 `SubmitNodeCollector` 请求接管身体。旧重载仍可用。回收或重新选择时，失效的排队绘制不会重新激活旧模型。断线、撤权、重载沿用原有生命周期。
- `colorwheel:indirect` 和 `flywheel:off` 描述常规世界实例化后端。独立的 YSM 蒙皮和实体提交不以该读数判断成功。Photon 不安装 Colorwheel 的实测中，常规后端为 `flywheel:off`，世界、阴影和手部提交仍分别达到 896、1,120 和 112 次，合成后回退为零。

## 支持范围

客户端可设 `-Dysm.colorwheel=false` 只关闭 YSM 的世界接入，或设 `-Dflywheel.actor.indirect=false` 一并关闭世界角色接入。官方 Colorwheel 为 Iris 缓冲绑定增加 10，故宿主占用 3 或 13 时不启用皮肤缓冲，5 或 15 被占用时自动关闭角色缓冲。独立桥接要求 OpenGL 计算着色器、SSBO 和已识别的 Iris 扩展布局。硬件或格式不支持、缓冲上限不足时保留合成后身体和宿主手部、阴影。管线异常会记录警告，资源重载后可重试。无光影包时独立路径不受影响。

原有的角色适用条件继续生效。玩家站立、潜行和兼容的本地生物姿态可用，隐身、旁观、发光轮廓、死亡、乘坐和其他未接管的玩家姿态由游戏处理。特殊透明材质的深度写入与排序、阴影距离、全局光照和后处理取决于具体光影包。未对全部第三方包和驱动做兼容保证。

## 复现

从仓库根目录使用 PowerShell。`$fw`、`$ysm`、`$iris`、`$sodium`、`$colorwheel`、`$photon`、`$comp` 都是本机文件绝对路径。`$model` 是测试者有权在本机使用的明文 YSM 目录，包含 `ysm.json`。拍摄场景会把这个目录复制到隔离的本地客户端，只用于公开测试角色。请勿用于不能留存图像的受保护会话模型。

```powershell
$actors = './neoforge/src/verification/actors'
$run = "$actors/run.ps1"
$mods = @($fw, $ysm)
$clients = @($iris, $sodium, $colorwheel)
$photo = @('NORMAL_MAPPING=true','SPECULAR_MAPPING=true','ENTITY_SHADOWS=true','DOF=true')
$unbound = @('RP_MODE=3','ENTITY_SHADOW=2','WORLD_BLUR=2')
& $run -Mods $mods -LocalAvatar $model
foreach ($n in 4,14) {
    & $run -Mods $mods -LocalAvatar $model -ClientMods $clients -ShaderPack $photon -PackOptions ($photo + "DOF_FOCUS=$n.0")
    & $run -Mods $mods -LocalAvatar $model -ClientMods $clients -ShaderPack $comp -PackOptions ($unbound + "WB_DOF_FOCUS=$n")
}
# 同一组模组，显式关闭角色间接绘制，验证独立 Iris 提交。
& $run -Mods $mods -LocalAvatar $model -ClientMods $clients -ShaderPack $photon -PackOptions ($photo + 'DOF_FOCUS=4.0') -Mode host
& $run -Mods $mods -LocalAvatar $model -ClientMods $iris,$sodium -ShaderPack $photon -PackOptions ($photo + 'DOF_FOCUS=4.0') -ExpectedBackend 'flywheel:off'
# 取同一个光影包焦点 4 和 14 两次输出的 ViewerA 目录。
java "$actors/measure/FocusComparison.java" $nearViewerA $farViewerA
```

[场景及绘制探针](../neoforge/src/verification/actors/lighting)只在验证实例加载。通过采样查询核对角色可见性、深度目标和材质绑定。固定太阳、相机和人物，在投影对照步骤只跳过角色写入阴影目标，随后恢复。其他物体照常投影。使用石顶挡住太阳时，人物可完全被挡在光源视野之外。第一人称检查有手臂提交且无重复的本地身体。

[画面对照](../neoforge/src/verification/actors/measure/FocusComparison.java)仅为 854×480、当前 Mare-io 身形与相机选取区域。亮度使用 0–255 的 RGB 加权值。清晰度用固定区域内亮度拉普拉斯响应的均方根表示。更换角色、场景或尺寸后应重新确定采样位置。读回和截图会改变帧时间，这组结果不用于推断性能。

## 1.0.7.8 世界实例复测

在同一台机器上使用 Mare-io 的 21 骨骼模型。表中命令要求实体为 `minecraft:player`，纹理来自 `ysm_aic`，每次有 1,596 个索引。仅跳过这个身体的阴影后，脚边明显变亮。恢复后亮度回到原值，远处对照点变化很小。

| 检查 | Photon v1.4 | Complementary Unbound r5.8.1 |
| --- | ---: | ---: |
| 主画面和阴影命令的可见样本 | 13,546 / 4,891 | 13,463 / 3,030 |
| 主画面、阴影、姿态求解、手臂提交 | 672 / 785 / 785 / 113 | 674 / 786 / 786 / 112 |
| 人物亮度，直射 → 石顶 → 恢复 | 150.01 → 60.69 → 150.78 | 148.94 → 53.59 → 149.15 |
| 脚边亮度，投影 → 跳过 → 恢复 | 108.58 → 188.67 → 108.44 | 106.77 → 198.42 → 106.45 |
| 地面另一处亮度变化 | 0.03 | 0.10 |
| 焦点 4 → 14，脸和衣服清晰度 | 65.23 → 22.65 | 65.60 → 29.43 |
| 焦点 4 → 14，远处砖墙清晰度 | 15.29 → 48.00 | 18.24 → 31.85 |

两次近焦运行的材质检查均覆盖三类程序，合成后回退和采样点 GL 错误为零。另用 Photon 分别关闭角色间接绘制和移除 Colorwheel，前者常规后端仍是 `colorwheel:indirect`，后者为 `flywheel:off`，两者均能使用独立 Iris 路径。关闭光影后 Iris 统计归零。其他宿主见[世界模型接入范围](colorwheel-hosts.md)。

Photon 近焦场景还复测了两种骨骼来源。设置 `-Dysm.gpu.palette=ubo` 后，YSM 确认使用 `compute / ubo`，角色主画面和投影的可见样本分别为 13,451 和 4,889，求解 785 次。再加 `-Dysm.gpu.pose=cpu` 后确认使用 `cpu / ubo`，对应为 13,568 和 4,892，求解 788 次。两轮均经 `colorwheel:indirect` 绘制，相同的 1,596 个索引覆盖两个阶段，三类程序材质检查通过，无合成后回退和采样点 GL 错误。这里的 UBO 指 YSM 侧的调色板设置。世界实例绘制仍从 SSBO 读取姿态，每根骨骼占 128 字节。

## 结果

以下记录为独立 Iris 路径的原始对照。该路径分别统计每个材质层，和上表按身体计算的提交次数口径不同。

2026-12-31，GeForce RTX 3060 Laptop GPU，两个包各运行一次近焦和一次远焦。下表前四项来自固定机位的近焦运行。光影包的曝光和色调不同，应在同一行、同一包内比较变化。

| 检查 | Photon | Complementary Unbound |
| --- | ---: | ---: |
| 人物亮度，直射 → 石顶 → 恢复 | 151.12 → 61.03 → 150.79 | 148.17 → 53.05 → 147.97 |
| 脚边地面亮度，投影 → 禁用该角色投影 → 恢复 | 108.73 → 188.52 → 108.37 | 106.27 → 198.43 → 106.44 |
| 同一帧地面另一处的亮度变化 | 0.08 | 0.14 |
| 人物可见采样峰值，空场 → 墙挡住腿部 | 13,503 → 8,968 | 13,530 → 8,894 |
| 焦距选项 4 → 14，脸和衣服清晰度 | 64.69 → 23.04 | 69.00 → 29.99 |
| 焦距选项 4 → 14，远处砖墙清晰度 | 15.30 → 48.04 | 18.24 → 31.94 |

两次近焦运行各检查 792 帧，均完成 790 次求解，同一帧多次求解为零。两个包都在实体、半透明和手部程序中找到角色对应的法线和高光纹理，均观察到场景深度和独立的阴影深度。第一人称手部提交各 114、112 次。四次光影运行均无合成后回退，采样点无 OpenGL 错误。投影负对照中，测试模组保留提交但跳过阴影写入。

### 骨骼调色板

Photon 近焦场景另强制了两种姿态配置。`-Dysm.gpu.palette=ubo` 时日志确认 `compute / ubo`，实体、阴影、手部绘制分别为 1,350、1,574、112 次。再加 `-Dysm.gpu.pose=cpu` 时日志确认 `cpu / ubo`，对应为 1,346、1,570、112 次。两轮均无合成后回退，检查到三种程序的材质绑定，采样点无 OpenGL 错误。

这些参数决定骨骼解算和已有调色板的来源。实体顶点转换仍由计算着色器经 SSBO 完成。CPU 解算时上传的是每骨骼 128 字节的结果，无需逐顶点上传。以上是绘制覆盖检查，采样帧数不同，不能由绘制次数比较性能。

### 非玩家角色

在[女仆装备场景](actor-rendering.md)中同时加载五个下游、Eyelib，并在客户端开启 Photon、PAL、Sodium、Iris 和 Colorwheel。三名女仆分别近战、持刀和持三附件 M4A1，玩家通过界面给近战女仆换上本地 YSM。此时玩家自身未启用 YSM 身体。观测到 23 帧有效握点、23 次求解、46 次实体绘制、46 次阴影绘制。上述绘制中 46 次为半透明，未回退到合成后路径。

### 联机会话

- 使用授权的 FWY2 角色和 FWS2 枪身，Photon、Iris、Colorwheel 下实测跨服交接。七个角色可见阶段的实体绘制改变了 5,276 到 5,679 个场景深度像素。世界合成后仍有 3,581 到 4,107 个保留，另核对最终画面对比度和材质释放。主服向 A 发 5 份模型共 404,006 B，第二服发 3 份共 273,938 B。两服均未向 B 发送模型。
- SQLite 联合场景经过 8 个阶段，含角色与枪械授权、工作台预览及光影开关。A 收到 6 份模型共 508,458 B，B 为零。切换光影时常规实例后端依次为 `flywheel:indirect`、`colorwheel:indirect`、`flywheel:indirect`。工作台 8 次绘制均检查通过。退出时模型缓冲释放，两端本地索引和空资产库保持不变。
- 联机检查使用内存中的深度与像素计数。复现条件见[交接验证](item-handoff.md#光影角色和授权交接)和[保护测试脚本](../neoforge/src/verification/protected/run.ps1)。需要 PBR 绑定检查时添加 `-RequirePbrSamplers`。测试角色和光影包均不随源码分发。
