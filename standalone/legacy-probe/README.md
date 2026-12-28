# 本机封装模型检查

该工具只用于在本机验证获准使用的旧模型。它不参与桌面产品和模组打包，也不提供资源导出。使用 Windows x64、JDK 25、可信的 1.20.1 Forge 开发缓存和官方 YSM 3.0 snap2 Forge JAR。脚本核对 JAR 的 SHA-256 并使用其中匹配的 JNI 库。不要使用来源不明的运行库。模型只经官方 LegacyModelImporter 和 ModelFileView 读取。转换中间文件在临时目录中，用完随即清理。异常退出可能留下临时文件。

从 Flywheel 根目录运行。先生成桌面依赖。官方版本的资源名为 `ysm-3.0-snap2-forge+mc1.20.1.jar`，可通过 `-YsmJar` 传入。若本机 SRG 缓存路径不同，用 `-MinecraftJar` 指定。脚本本身不下载模型或官方运行库。

```powershell
.\gradlew.bat -p standalone preview:installDist
$model = (Resolve-Path -LiteralPath 'D:\test\model.ysm').Path
$jar = (Resolve-Path -LiteralPath 'D:\test\ysm-3.0-snap2-forge+mc1.20.1.jar').Path
.\standalone\legacy-probe\run.ps1 -Model $model -YsmJar $jar
```

默认不保存截图。可用 `-Frames build/legacy-probe/frames` 显式保存两个本机检查帧。可通过 `-Hide` 传入以逗号分隔的骨骼名，手动选择要隐藏的互斥外观组。要求模型有超过 128 根骨骼、实际引用高编号骨骼的几何及 Head 节点。测试核对 SSBO 长度、所有世界矩阵、子树可见性和转头引起的画面变化。

## 本机批量求解对照

先在 Flywheel 根目录运行 `.\gradlew.bat -p standalone preview:installDist`，确保桌面 JAR 与基准源码同版。随后运行 `.\standalone\legacy-probe\run.ps1 -BatchBench -Model $model -YsmJar $jar -Hide $hide`。仅在需要手动选择外观时传入 `-Hide`。基准不保存截图。每个实例使用同一套待机初值和不同相位的头部旋转。超过 128 根的模型只运行 SSBO 对照。详见[批量求解对照](../../docs/pose-batch-ab.md)。

## 在配套 YSM 开发客户端复测

先构建 Flywheel NeoForge JAR。开发启动任务另需 Gradle 能找到 JDK 21 来准备游戏资源。配套的 YSM 工程需要有 marigold 明文测试皮肤，起始选择另一套有效皮肤。测试会在开发实例创建独立世界并保存本地截图。开发探针使用单独类加载器，传递内存中的几何、纹理、骨架和初始姿态。骨骼求解、SSBO 读取、着色和主目标提交使用游戏运行时的 Flywheel 及 YSM。每个视角前 60 帧检查 GPU 矩阵和实际通过深度测试的采样数。附加 `-PprobeTiming=true` 时，计时帧关闭同步检查。

```powershell
$p = .\standalone\legacy-probe\run.ps1 -CompileOnly -YsmJar $jar | ConvertFrom-Json
$env:YSM_PROBE_CP = $p.classpath
$env:YSM_PROBE_DLL = $p.dll
.\gradlew.bat -p ../YesSteveModel/neoforge runProbe -PprobeSkin=marigold -PprobePose=compute "-PprobeLegacy=$model"
```

需要选择预览外观时，另传 `"-PprobeHide=$hide"`，含义同桌面版的 `-Hide`。该探针仅替换第三人称身体，第一人称仍绘制宿主的手臂。按测试模型的命名选择 pre_parallel0、parallel2、idle_ground 的首个数值关键帧，额外驱动头部测试。跳过表达式、动作控制器和脚本。只验证主几何与首张基础图的二值透明材质。尚未接入日常选择器、旧模型动作运行时或服务器下发。
