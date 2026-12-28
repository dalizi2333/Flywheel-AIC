# Stage V3 · 文本项目与调试

V10 增加按角色枚举的本地数值动作和 `actor(id).physics(boolean)`，见[试镜与兼容范围](PHYSICS.md)。

本文说明 V3 的直入剧情模式。当前启动器已切到 [V4 标题项目](GAME.md)，V4 还提供页面工具、GET SSE 目录通知和本机存档。仍可用 `bin\stage.bat story.js --console` 启动 V3 项目。

直接编辑 UTF-8 文件。GraalJS 推进剧情，Java 保存当前进度并调用 Flywheel-AIC，CEF 页面用自己的 JavaScript 展示对话、接收点击。每次推进剧情时才执行下一段脚本。角色运动和骨骼更新由宿主每帧处理，CEF 不持有渲染对象。

## 启动

Windows x64 本机演示包需要可用的 Java 运行时，实测使用 GraalVM Community 25 和 JDK 25。启动器优先读取 `GRAALVM_HOME`，再读 `JAVA_HOME`，最后使用 PATH 中的 Java。窗口模式需要 OpenGL 4.3。解压到可写目录，首次打开窗口会解压随包的 CEF 到 `runtime-cache/`。CEF 无法安装时仍可用原生对话框操作剧情。

| 启动方式 | 功能 |
|---|---|
| `Play.bat` | 仅播放窗口，默认不开调试端口 |
| `Debug.bat` | 窗口、控制台及本机 Streamable HTTP MCP |
| `Console.bat` | 无窗口控制台，不创建 OpenGL 上下文或启动 CEF |
| `Console.bat --debug=8765` | 无窗口控制台与指定端口的 MCP |
| `bin\stage.bat story.js --console` | 同时使用窗口和控制台，关闭 MCP。直接调用 bin 时按 [CEF 配置](CEF.md) 指定缓存或离线包 |

从命令行也可以组合 `--console`、`--debug[=端口]`、`--headless`。无窗口运行需启用控制台或 MCP。控制台输入 `quit` 退出，使用管道时记得发送这一行。启动器附带的 CEF 离线包仅用于 Windows x64。

点击对话框、空格或回车继续。点击选项或按数字键 1–4 选择。Backspace 退一步，F5 重载，P 暂停或恢复动画，左右键调节动画时间，Esc 退出。结尾可点击重开。

## 文件与角色

| 文件 | 编辑内容 |
|---|---|
| [story.js](examples/story.js) | 角色指令、台词、变量和分支 |
| [cast.json](examples/cast.json) | 角色 ID、模型、初始位置、表情文件及道具 |
| [mare-faces.json](examples/mare-faces.json) | 与 Mare-io 的头部 UV 匹配的像素表情 |
| [ui.html](stage/src/main/resources/stage/ui.html) | 本地单页 UI，CSS 和脚本内联。项目里省略此文件会加载内置页面 |
| `model/`、`mare-io.fwskin` | 明文 YSM spec 2 角色及右手道具，随本机演示包提供 |

传入以 `.js` 结尾的剧情入口后，引擎在同目录找 `cast.json` 和 `ui.html`。剧情文件是一个生成器函数的函数体，直接写 `yield`，不用声明入口函数。每次遇到 `yield` 时宿主校验本段全部角色指令，然后更新场景和对话。选择结果从 0 开始计数。

```js
const mare = actor("mare");
mare.place(325, 508, 451, 8).play("wave").expression("happy").equip("none");
yield say("Mare-io", "训练员，今天先排哪一段？");
const answer = yield choose("训练员", "开始彩排吧。", ["发令", "打招呼"]);
if (answer === 0) {
    mare.place(342, 508, 451, 48).play("tac:hold:pistol").equip("default");
    yield say("Mare-io", "各就各位！");
} else {
    mare.play("nod").expression("wink");
    yield say("Mare-io", "那再来一次！");
}
```

- `place(x, y, height, yaw)` 使用 960 × 540 画布，从左上角向右、向下量到脚底，单位为像素。height 是 35 个建模单位对应的标称像素高度，yaw 用角度，省略时为 0。
- `play` 支持 idle、wave、nod 以及 tac:hold:pistol、tac:aim:pistol、tac:hold:rifle、tac:aim:rifle。动作来自本地预设。
- `expression` 在样例中可选 neutral、happy、wink、surprised。`equip` 支持 auto、none 及已声明的道具名。只有 mare 声明了 default。详见[表情和装备](scene/README.md)。
- 每句正文 1–112 个 UTF-16 单元，发言人最多 24 个。每次提供 1–4 个选项，每个 1–24 个单元。每段最多 256 条角色指令，脚本每次推进有 20 万条语句预算。请只加载可信项目。

## 用 LLM 调试

1. 启动 `Debug.bat`。把控制台输出的 `STAGE_MCP` 后面的完整 URL 填到本机 MCP 客户端，或者直接通过标准输入发送命令。固定端口可运行 `Debug.bat --debug=8765`，地址为 `http://127.0.0.1:8765/mcp`。
2. 调用 `state`，获取 `project`、`cast`、`ui` 的绝对路径，画布、对话、分支、动画时间和角色列表。每个角色的 `poses`、`expressions`、`items` 说明当前可用值。
3. 用 `actor` 试位置、动作、表情或道具。预览只在运行中生效，后续剧情指令可以覆盖它。让 LLM 用已有的本地文件工具把满意的参数写回对应的剧情段落或角色声明。
4. 调用 `reload`，再用 `state` 核对 `dialogue`、`actors`、`revision` 和 `view`。修改了分支结构时可用 `restart` 从头检查。

| 控制台输入 | MCP 工具与 arguments |
|---|---|
| `help` | 用 `tools/list` 查看所有输入结构 |
| `state` | `state {}` |
| `actor {"id":"mare"}` | `actor {"id":"mare"}` |
| `actor {"id":"mare","expression":"wink"}` | `actor {"id":"mare","expression":"wink"}` |
| `next` | `next {}` |
| `choose 0` | `choose {"index":0}` |
| `back` | `back {}` |
| `pause true` | `pause {"paused":true}` |
| `reload` | `reload {}` |
| `restart` | `restart {}` |
| `quit` | 仅控制台支持 |

以下请求同时预览四项参数。除 id 外各项可独立省略，提交 placement 时需提供完整的四个数值。

```json
{"name":"actor","arguments":{"id":"mare","pose":"tac:hold:pistol","expression":"wink","equipment":"default","placement":{"x":342,"y":508,"height":451,"yaw":48}}}
```

MCP 只在显式开启调试时绑定 127.0.0.1。默认端口随机，进程退出时关闭。本机其他进程也能调用，勿转发到公网。仅暴露上表的八个工具，无任意写文件或执行命令接口。支持 2025-11-25 与 2025-06-18。客户端 POST 到 /mcp，Accept 同时接受 application/json 和 text/event-stream。initialize 和 tools/list 返回 JSON，tools/call 在请求内以 SSE 返回结果。原始 V3 构建没有独立 GET 订阅或跨会话事件重放。

## 重载与 UI

`reload` 先建立新场景和脚本上下文，再按原先的推进次数与选项索引重放。若语法、角色声明或重放过程中出现错误，旧场景仍可用。尚未进入的分支需要另行测试。运行中遇到脚本错误时检查 `needsReload`，修正文档后重载。`back` 从磁盘重放到上一步。重放会清除临时预览、重置动画时间，剧情应尽量避免使用随机数和系统时钟。进度仅在内存中保存。

页面实现 `window.aicRender({speaker, text, choices, step, ended})`，使用 `window.aicSend("next")` 或 `window.aicSend("choice:0")` 报告输入。请使用 textContent 显示文本。宿主在页面变化时异步替换它，不预校验 HTML 和页面 JS。可用 `state.view` 区分 loading、cef、native 和 headless。无窗口模式适合检查分支和角色参数，画面须在窗口中验收。

当前范围为演示角色和本地预设。完整 YSM 动作图、封装 .ysm 的直接播放、通用 TaCZ 枪包、持久化存读档尚未接入。
