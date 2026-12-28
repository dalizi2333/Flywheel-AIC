# Stage V4 · 启动、菜单和存档

本页记录 V4 文件格式和启动数据。当前 [V5](LIBRARY.md) 已将正文、配音路径、存档和历史接入 SQLite。示例目录中的正文使用 V5 的 `line()`，启动时自动迁移 V4 玩家记录。

解压到可写目录。Windows x64 样例内含离线 CEF 安装包和 GraalJS 依赖，需要本机 Java 25。启动器依次查找 GRAALVM_HOME、JAVA_HOME 和 PATH。窗口要求 OpenGL 4.3。只打开可信项目。

| 启动器 | 用途 |
|---|---|
| `Play.bat` | 游戏窗口。默认关闭调试服务 |
| `Debug.bat` | 窗口、控制台和本机 Streamable HTTP MCP |
| `Console.bat` | 无窗口调试，跳过 OpenGL 和 CEF |
| `Console.bat --debug=8765` | 无窗口调试并提供固定端口的 MCP |

窗口打开后立即绘制原生加载画面。背景的短条表示正在工作，文字随 CEF 安装阶段改变。菜单脚本与 CEF 并行准备。启动页只读清单、界面、文案和存档摘要。首次进入章节再读模型、准备 GPU 资源和执行剧情。CEF 安装失败时会继续提供原生菜单，按 R 可重试安装。

菜单用鼠标或数字键 1–5 选择，Enter 触发第一项。剧情中点击对话框、按空格或 Enter 继续，1–4 选分支，Backspace 回到上一句，P 暂停动画。F5 重新读项目。剧情页右上角可存档或修改设置。Esc 在标题页退出，在剧情中返回标题并丢弃未保存进度。要保留进度请先手动存档。

## 项目文件

- [game.json](examples/game.json) 定义项目 ID、支持的语言和章节 ID 到相对路径的映射。标题项目以 `game.json` 作为入口，沿用 V3 的单个 `.js` 文件作入口则直接进入剧情。
- [pages.js](examples/pages.js) 运行在宿主的 GraalJS 上。每次构建页面时调用，返回 title 和 subtitle，并注册本页操作。它和剧情脚本使用各自的 JS 上下文。
- [ui.html](examples/ui.html) 是在 CEF 中执行的本地单页应用。实现 `window.aicRender(state)`，通过 `window.aicSend("action:" + name)` 触发当前可见的按钮，剧情推进另用 `next` 和 `choice:0`。网页只收到显示需要的字段，无宿主对象和磁盘权限。无窗口时同一套页面脚本仍可驱动游戏。
- [rehearsal.js](examples/rehearsal.js) 和 [sunset.js](examples/sunset.js) 是两章正文。用 `actor(id)` 操作角色，`yield say(speaker,text)` 等待推进，`yield choose(speaker,text,choices)` 返回从 0 开始的索引。角色见 [cast.json](examples/cast.json) 和[表情与装备](scene/README.md)。
- [简体中文](examples/locales/zh-CN.json)和[英文](examples/locales/en-US.json)是扁平 UTF-8 词典。菜单和正文用 `t("key")`，缺项回退至清单中的第一种语言，再缺项就显示键名。以 ui 开头的键还会送到页面的 `state.strings`。修改文本后可用 reload。原生加载页在游戏词典就绪前使用内置英文。

## 给页面开放新操作

`pages.js` 的 state 提供 page、chapter、chapters、locale、locales、scale、mode 和 slots。按钮和工具均只在本次构建的页面有效。菜单至多 5 个按钮，剧情工具栏至多 3 个。每页合计最多 32 个自定义工具。名称为小写字母开头的英文小写字母、数字及下划线，最长 48 个字符，不能和其他命令重名。

```js
if (state.page === "chapters") {
    button("first_scene", "第一章", {start: "rehearsal"}, "从头开始");
    tool("chapter_title", "查询章节标题", {id: state.chapters},
        ({id}) => ({result: {id, title: t(id)}}));
    tool("jump", "进入指定章节", {id: state.chapters}, ({id}) => ({start: id}));
    button("return", "返回", {page: "title"});
    return {title: "选择章节", subtitle: t("title")};
}
```

`button` 注册一个 CEF 按钮及对应的无参工具。第四个参数是可选副标题。`tool` 只向控制台和 MCP 注册，每个参数均为必填字符串枚举，由宿主校验。回调返回一条指令。支持的指令如下表。

| 返回值 | 行为 |
|---|---|
| `{result: {…}}` | 向调用者返回脚本计算的结果 |
| `{page: "settings"}` | 打开页面，title 释放当前章节，story 恢复已打开的章节 |
| `{start: "sunset"}` | 根据清单开始指定章节 |
| `{locale: "en-US"}`、`{scale: 1.15}` | 切换语言或字号并持久化。字号为 1 或 1.15 |
| `{mode: "save"}`、`{mode: "load"}` | 打开存档或读档页 |
| `{save: 1}`、`{load: 1}` | 写入或加载 1–3 号槽。样例脚本对已有槽提供覆盖确认 |
| `{message: "提示"}` | 显示提示 |

## LLM 联调

使用控制台打印的 STAGE_MCP 地址，固定端口示例为 `http://127.0.0.1:8765/mcp`。调试服务只监听本机，无登录验证。请勿对外转发。控制台输入 help，MCP 调用 tools/list。切换页面后重新获取目录。客户端可用 GET SSE 订阅 `notifications/tools/list_changed`，POST 的 tools/call 仍在各自的 SSE 响应中返回结果。离开页面后旧工具会被拒绝。

以下命令可以连续粘贴到控制台。MCP 使用同名工具，命令后的 JSON 对应 arguments。无参时使用空对象。

```text
state
chapters
chapter_info {"id":"rehearsal"}
play_chapter {"id":"rehearsal"}
actor {"id":"mare","expression":"wink"}
next
next
choose {"index":0}
save_menu
slot_info {"slot":"1"}
```

`state` 提供当前页、可用操作、角色状态、项目文件和存档目录的绝对路径。让 LLM 通过自己的本地文件工具编辑文本，然后调用 `reload`。若脚本、词典或当前进度的重放校验失败，保留原场景。页面 HTML 的脚本错误不在宿主的预校验范围。调试端口没有任意文件写入或执行系统命令的工具。用 `quit` 退出控制台进程。

## 持久化与边界

用户文件放在 `~/.flywheel-aic/saves/<游戏 ID>/`，可用 JVM 选项 `-Daic.saves=目录` 另设根目录。设置与三个槽位分别使用 settings.json、slot-1.json 到 slot-3.json。写入先完成临时文件，再在同目录原子替换。

存档保存章节 ID、推进与选择的历史及时间戳。读档从章节开头重放，用当前语言获取文案。剧情应避免随系统时间或随机值漂移。调整分支结构可能改变旧档含义。当前没有存档版本迁移、全局变量快照和云同步。模型仍适配本机明文 YSM 样例、七种动作预设、像素表情与演示道具。

## 启动实测

同一台 Windows x64 机器、GraalVM Community 25。计时从 Java 进程创建开始，到 GLFW 创建可见窗口、首张渲染画面换帧、首张可交互 CEF 画面换帧。热启动取三次中位数，空缓存用随包归档测一次。不同版本的首次内容不同，V3 直接进入演出，V4 先显示标题页。实际耗时受显卡驱动和磁盘影响。

| 版本 | 窗口 | 首帧 | CEF 可操作 |
|---|---:|---:|---:|
| V3 有缓存 | 1.06 s | 3.14 s | 4.69 s |
| V4 有缓存 | 0.91 s | 1.15 s | 3.24 s |
| V4 空缓存 | 1.64 s | 1.94 s | 9.96 s |

设置 `STAGE_OPTS=-Daic.timings=true` 后从终端运行 Debug.bat 可以看到本机各阶段毫秒数。
