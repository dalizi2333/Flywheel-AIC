# Stage V10 · 风起时

## 本地试镜

Windows x64、JDK 25、OpenGL 4.3。双击 `Physics.cmd`，选择「开始试镜」，用鼠标或空格切换七个镜头。`Debug.cmd` 另开控制台和仅监听本机的调试 MCP。随包有离线 CEF 时无需联网。第一次解包会在此目录创建独立浏览器缓存。

运行包和源码包均不包含模型。默认只读加载当前用户文档目录中 `Flywheel-AIC-Stage/Flywheel-gpu-item-vertices/standalone/examples/field/minecraft/snapshot` 下的 `lumine` 和 `paimon`。也可以把包含这两个目录的文件夹拖到启动脚本上，或设置 `FLYWHEEL_MODEL_ROOT`。不要选择外层旧模型目录。仅使用自己有权使用的本地文件。

## 接入现有项目

使用同版整套 `lib` 和 `bin`，保留项目自己的剧本、着色器和模型。直接运行 `bin\stage.bat 路径\game.json` 时，角色路径默认相对剧本目录。可由宿主用 JVM 参数 `-Daic.modelRoot=绝对目录` 单独指定模型根目录。道具、脚本、表情仍相对项目目录。目录越界会被拒绝。试镜脚本只在独立目录运行，不会覆盖 V9。

在剧情 JS 内使用模型自己的动作。内置的 `idle`、`wave`、`nod` 和持枪动作仍可用。

```js
const lead = actor("lumine");
lead.play("ysm:main:run");
yield say("跑步", "观察裙摆。");
lead.physics(false);
yield say("对照", "关键帧照常播放。");
lead.physics(true).play("ysm:extra:a_pose");
yield say("绑定", "A Pose 自动暂停解算。");
lead.play("ysm:extra:breeze");
yield say("恢复", "首次更新重置物理历史。");
```

进入剧情后，控制台或 MCP 的 `actor` 命令可读取或设置动作。返回值的 `poses` 为该角色可用动作，`constrained` 表示已加载约束，`physics` 为手动开关，`physicsActive` 表示当前动作允许启用约束。全局暂停冻结时间，不改变这些开关。

```text
actor {"id":"lumine"}
actor {"id":"lumine","pose":"ysm:main:run","physics":true}
actor {"id":"paimon","pose":"ysm:extra:a_pose"}
```

## 支持范围

- 支持解包的 spec 2 明文目录。读取 `files.player.animation` 下的 main 和 extra，按 `ysm:组:动作名` 调用。仅支持数值型 rotation、position 三元组及其线性时间键，秒为单位。每帧 CPU 采样关节局部变换，GPU 计算骨骼层级、视觉约束及顶点。相同模型共享网格和轨道，每个实例独立计时和解算。
- 只识别 extra 在 0 秒对 `v.field_bind_pose` 的 0/1 常量赋值。绑定姿态优先于手动开关。未实现通用 Molang、动画控制器、事件执行及原生刚体引擎。无法解释的动作会在控制台告警并跳过。
- 约束路径每实例最多 128 骨，支持这两份样本的单轴关节、距离链接和身体碰撞近似。普通无约束模型沿用原路径。强制推挤仍可能穿模。位置调整为屏幕构图，仅偏航变化驱动转身惯性。
- 使用自己的着色器时可读取 `restPoint`、`restNormal`。预摆手臂可在模型 `properties.stage_wave_scale` 设置 0 到 1 的挥手幅度。新版试镜包没有表情映射，示例没有绑定旧版脸部贴片。

## 从源码构建和复测

在 `standalone` 目录使用 Gradle 9.8.1 和 PowerShell 7.4。下面的三个绝对路径替换为本机已有的模型根目录、JCEF API 与 Windows CEF 归档。`assemble.ps1` 要求新的目标目录，避免覆盖项目。创建的试镜目录只用于本地开发，另行分发前需核对各依赖许可及随附文件。

```powershell
$models = 'C:/local/snapshot'
$jcef = 'C:/local/jcef-rinku.jar'
$cef = 'C:/local/windows_amd64.tar.gz'
gradle :stage:installDist :stage:test :preview:constraintCheck "-Psnapshot=$models" "-PjcefJar=$jcef"
./physics/assemble.ps1 -Destination ./build/motion -CefArchive $cef
node ./stage/src/smoke/test-stage.mjs ./build/motion "--models=$models" --window
./build/motion/Physics.cmd $models
```

本机验证了两套模型各 12 条动作，UBO 和 SSBO 两种姿态缓冲均绘制两遍。将实际跑步采样与独立参考插值逐骨对比，再对比开关碰撞。左侧裙摆与小腿在 72 个采样点的穿入由 2 次降至 0 次，强制推挤仍有约 8.8 毫米重叠。该结果只针对测试动作，不能推断其他模型、动作或任意帧率都无穿模。窗口测试通过本机 MCP 驱动七个镜头，含时间暂停、逐角色切换、重载和回退。
