# 场景中的角色、表情和装备

[cast.json](../examples/cast.json) 展示两名角色共享同一份模型的写法。与 [mare-faces.json](../examples/mare-faces.json)、明文 `model/` 和道具 `mare-io.fwskin` 一起放入本机项目目录。场景内资源用相对路径，解析后必须留在场景目录内。仅加载可信项目。

## 查询角色

宿主在渲染线程调用 `scene.actors()` 或 `scene.state("mare")` 获取快照。每次查询都能看到当前覆盖值。跟随时间线时，位置取上次绘制时刻的插值，动作名在过渡中点切换。尚未绘制时取零秒。

| 字段 | 内容 |
|---|---|
| `id`、`model` | 角色标识和明文目录相对路径 |
| `placement` | `x`、`y` 脚底坐标，`height` 标称高度，`yaw` 朝向角度。画布为 960 × 540 |
| `pose`、`poses` | 当前动作和宿主支持的动作名 |
| `expression`、`expressions` | 当前表情和该模型声明的表情名 |
| `equipment`、`items` | 当前装备控制值和此角色允许的控制值。自动模式返回 `auto` |

Java 宿主可以检验剧情操作。以下方法全部在渲染线程调用。对象由宿主持有，脚本只需知道参数。

```java
scene.place("mare", 340, 510, 455, 28);
scene.play("mare", Preset.parse("tac:hold:pistol"));
scene.expression("mare", "wink");
scene.equip("mare", "default");
scene.draw(1.2f);
scene.equip("mare", "none");
scene.resume("mare");
```

`resume` 让位置和动作重新跟随时间线，同时恢复 `neutral` 和 `auto`。动作列表和时间线规则见[场景编排](../SCENE.md)。当前支持七种本地动作预设。YSM 的任意动作控制器、Molang 和表情动画不在这套预设实现中。

## 表情描述文件

角色的 `expressions` 字段填写表情文件名。省略时只有 `neutral`。文件里的 `bone` 是目标骨骼，`u`、`v`、`width`、`height` 是整块面片在基础贴图中的实际像素矩形，原点在左上角。该骨骼上必须恰好有一个面片与矩形匹配。示例使用 Mare-io 的 Head 面片，起点为 (85, 1)，尺寸为 18 × 16。

`colors` 把单字符映射到六位 RGB 十六进制值。文件内的 `expressions` 把表情名映射到逐行像素图案，每个图案的行数和列数必须匹配面片尺寸。点号让基础贴图透出，其余符号使用指定颜色覆盖。保留名 `neutral` 表示停用覆盖。示例提供 `happy`、`wink`、`surprised`。

每个表情在场景加载时准备一张小贴图及两个三角形。共用模型和描述文件的角色共享这份资源。显示非中性表情时额外绘制一次，直接使用该角色的骨骼结果。支持不同角色同时选择不同表情，切换时不改写模型贴图。

## 道具

`prop` 注册名为 `default` 的道具。也可在角色的 `items` 中声明更多名称和文件，例如 `"items": {"pistol": "mare-io.fwskin"}`。同一文件只上传一次。模型需要 `RightHandLocator`。默认加载器适配演示用的三部件 FWS1 道具，其他格式可由宿主提供 `Scene.PropLoader`。

- `auto` 在持枪或瞄准动作中显示 `default`，其他动作中隐藏。
- `none` 卸下道具，持枪动作也不显示道具。
- 明确指定已声明的名称后，道具持续随右手移动，直到再次修改或恢复时间线。

更改项目里的表情和道具声明后需要重新加载场景。
