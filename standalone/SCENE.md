# Stage V2 · 角色和动作

这里记录 JSON 时间线模式。要使用 GraalJS 分支剧情、控制台和 MCP，请看 [Stage V3](STORY.md)。

把 [scene.json](examples/scene.json) 或 [duo.json](examples/duo.json) 放在可信的样例目录中。目录内的 model/ 是解包的 YSM spec 2 角色，含 ysm.json，mare-io.fwskin 是 TaCZ 联调时使用的三部件道具。源码只提供脚本，演示包已放好配套资产。

## 编排

```json
{
  "duration": 12,
  "actors": [{
    "id": "mare", "model": "model", "prop": "mare-io.fwskin",
    "x": 300, "y": 395, "height": 350, "yaw": 5,
    "actions": [
      { "at": 0, "pose": "wave" },
      { "at": 3, "pose": "tac:hold:pistol", "blend": 0.6,
        "move": { "x": 520, "y": 395, "height": 350, "yaw": 46 } },
      { "at": 6, "pose": "tac:aim:pistol", "blend": 0.4 },
      { "at": 9, "pose": "idle", "blend": 0.5 }
    ]
  }]
}
```

- 画布为 960 × 540，原点在左上角。x、y 是脚底锚点，y 向下。height 是 35 个建模单位在屏幕上的像素高度，另乘模型自身缩放。yaw 为角度。要做半身镜头，可以将脚底放在屏幕下方。
- 每个角色 id 唯一，路径相对脚本目录且必须在目录内。多个 id 可共用模型。prop 可省略，指定时模型须有 RightHandLocator。使用受信任的本地资源。
- duration 和 at、blend 以秒计。第一项从 0 开始，无过渡。时间严格递增，过渡不可重叠或越过片尾。move 给出完整目标位置，省略则沿用上一项。过渡用平滑插值，局部欧拉角和位移按分量混合。切换至持枪或退出持枪时，道具在过渡中点显隐。片尾回到首帧。
- 空格暂停，左右键前后跳一秒，Esc 退出。数字键覆盖第一个角色的动作，0 交还脚本。R 在允许重试时重试浏览器。对话文字仍为宿主示例。

| 键 | 动作 ID | 含义 |
|---|---|---|
| 1 | idle | 待机 |
| 2 | wave | 挥手 |
| 3 | nod | 点头 |
| 4 | tac:hold:pistol | 手枪持枪 |
| 5 | tac:aim:pistol | 手枪瞄准 |
| 6 | tac:hold:rifle | 步枪持枪 |
| 7 | tac:aim:rifle | 步枪瞄准 |

## 宿主接口

```java
try (var scene = Scene.open(ActorMesh::new, Path.of("scene.json"))) {
    scene.place("mare", 520, 400, 360, 45);
    scene.play("mare", Preset.HOLD_PISTOL);
    scene.draw(0);
    scene.resume("mare"); // 位置和动作重新跟随时间线
    scene.draw(6.5f);
}
```

宿主在 GL 线程创建、绘制和关闭场景，每帧传入绝对秒数。也可以直接构造 Scene.Script 传给 Scene.create。宿主在绘制前设置视口和深度状态，负责清屏与叠加 UI。每个角色拥有独立动作缓冲和 GPU 姿态。同一时间重复绘制会复用姿态。道具通过 Renderer.Instance.drawAttached 使用角色的 GPU 调色板，额外一次绘制，不复制骨骼回 CPU。

Scene.open 的第三个参数可传 PropLoader，返回网格和握把到手部的 4×4 列主序矩阵。默认加载器只处理 Mare-io 的 FWS1 三部件布局。步枪动作也使用脚本指定的同一件道具，不自动换造型。暂未对接完整 TaCZ 枪包、装填、瞄具和第二只手的 IK。

持枪动作取自 YesSteveModel 内置 default 的 animations/tac.animation.json（本地文件提交 81509d7，清单标记 CC 0），使用头部偏航和俯仰均为零时的数值。缺少 Arm 和 AllHead 时将角度近似叠加到上臂和头部。未执行 Molang、原版动作控制器或 Native 物理。待机、挥手和点头是本地程序动画。其他骨架可能需要重定向。

## 复测

从仓库根目录执行，story 指向放好 duo.json、model 和道具的样例目录。需要同级 YesSteveModel/model。

```powershell
.\gradlew.bat -p standalone :stage:installDist :scene:smoke "-Pstory=../../../ModBuilds/Flywheel-AIC-Stage-V2"
.\standalone\stage\build\install\stage\bin\stage.bat ..\..\ModBuilds\Flywheel-AIC-Stage-V2\duo.json
```

scene:smoke 使用记录调用的渲染器，校验资源共享、暂停、跳转、循环、覆盖、恢复和失败清理。实际窗口另测。设置 STAGE_OPTS 中的 -Daic.time=7.2 并提供第二个截图路径参数，可在固定时刻截图并退出。无 CEF 缓存的离线测试还须加 -Daic.offline=true -Daic.expectFallback=true。

## 封装模型的兼容性

ModelInput.probe 只读文件头。当前容器、Legacy v1/v2 和 Legacy v3 都可以识别类别，均未接入桌面播放。识别不验证完整性、授权或可渲染性。YSM 上游的 ModelSourceDiscovery 先检查当前容器签名，随后调用 LegacyContainerHeader.probe。加密 v3 走 LegacyModelImporter 和 NativeLegacyImporter。后续应把官方导入器作为可选模型来源，在导入完成后对接结构化模型，保留官方授权和缓存规则。桌面端仍需核对骨骼数量、材质与动作图适配。
