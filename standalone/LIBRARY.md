# Stage V9 · 窗口、SQLite、配音与共享光照

本机样例使用 Windows x64、Java 25 和 OpenGL 4.3。将完整演示包解压至可写目录，先运行 Play.bat。Debug.bat 额外提供控制台和仅监听本机的 MCP。Console.bat 不创建窗口、GL 或音频输出。

[显示设置](DISPLAY.md) 位于设置页，默认垂直同步、前台 60 FPS、后台 15 FPS。窗口最小化后暂停宿主绘制。配合 VRR 模式会考虑窗口所在屏幕的标称刷新率。

在「设置 → 显示设置 → 视频设置」切换无边框全屏与场景分辨率。F11 随时切换窗口模式。偏好写入 `player_window`。在视频设置页调用 `set_window {"fullscreen":"true","resolution":"1280x720"}`，再通过 `state.windowStatus` 检查场景和 GUI 的实际绘图尺寸。

游戏从标题进入章节。右上角可存档和切换语言、字号、语音。回到标题前请先保存未完成的进度。标题页的「回顾」显示最近读过的台词、配音重播与成就。回顾使用当时读到的文字和语言，音频取当前项目中该 ID 的录音。

## 写正文

[game.json](examples/game.json) 中 chapters 的值是章节 JS 路径，dialogue 的值是相同章节 ID 对应的 JSONL 文件。每行存一条对白。资产路径相对于项目根目录。使用 UTF-8，保留稳定的章节 ID 和行 ID。

```json
{"id":"greeting","speaker":"partner","text":{"zh-CN":"早上好。","en-US":"Good morning."},"voice":{"zh-CN":"voices/zh-CN/greeting.wav"}}
```

`speaker` 支持短词典里的键，也可直接用名字。缺少译文回退到第一种语言，配音仅取当前语言。缺少录音时继续显示文本。菜单、选项和人物名保留在 [locales](examples/locales/zh-CN.json) 中。长篇正文由 SQLite 按 ID 读取，GraalJS 只负责控制流程。

```js
const lead = actor("mare");
lead.play("wave").expression("happy");
yield line("greeting");
const route = yield line("where", ["看台", "跑道"]);
if (route === 0) yield passage("stands.", 1, 24);
else yield passage("track.", 1, 18);
unlock("rehearsal_clear");
```

这段示例需在本章添加对应记录。可运行的完整例子见 [rehearsal.js](examples/rehearsal.js) 和 [对白](examples/dialogue/rehearsal.jsonl)。

- `line(id, choices)` 可省略选项。正文每屏 1–112 个 UTF-16 单元，发言人最多 24 个，最多四项选择，每个 1–24 个单元。长段落需按屏分行。
- `passage("stands.",1,24)` 连续播放 stands.1 到 stands.24，包含两端。编号中间不能缺行。连续段没有逐句 JS、动作或分支，读档时可跳过其中的旧行，直接查询落点。需要演出变化时拆开两段，在中间调用角色指令。
- `unlock(id)` 在推进至下一句或结尾时记入成就。读档、切换语言、回退和重载不会重复写入旧句或重发成就。重放后主动读过的对白可以再次出现在回顾中。
- 保存当前章节、推进次数与选项。每槽最多十万次推进。任意 JS 的局部变量由重放恢复，调整分支顺序或使用非确定性逻辑可能使旧存档失效。当前没有通用脚本状态快照或跨版本迁移器。

## 工具和文件

控制台输入 help，MCP 客户端通过 tools/list 查询当前工具。页面逻辑见 [pages.js](examples/pages.js)，显示与点击见 [内置 Vue 页面](webui/src/web/resources/dev/flywheelui/web/stage.html)。本机调试端口无登录校验，请勿转发。F5 或 reload 重新校验项目和索引，脚本错误可保留原场景。GUI 页面 JS 和 GLSL 使用各自的加载机制。

| 控制台命令 | 用途 |
|---|---|
| `state` | 查当前章节、lineId、recording、voiceStatus、数据库路径、索引条数和着色器状态 |
| `search_text {"query":"训练员","limit":10,"offset":0}` | 按当前语言检索本项目全部已索引章节。三字符以上使用 FTS5 trigram，短字符串用子串匹配 |
| `history {"limit":20,"offset":0}` | 阅读历史与成就，按记录从新到旧排列。翻页上限 200 条 |
| `replay_voice` | 在演出页重播当前配音 |
| `reload_shaders` | 窗口模式重编角色、场景和 GUI 着色器，等同 F6，查看 diagnostic |
| `lighting` | 查询或预览角色与网页共享的灯光。可传 `{"direction":[-1,0.5,0.7],"radiance":[1.3,1.94,3.25],"ambient":0.32}` 或 `{"reset":true}` |
| `ui_filter` | 窗口模式查询或预览界面滤镜。用 `{"mode":2,"strength":0.8}` 试冷色，用 `{"reset":true}` 恢复页面配置 |
| `quit` | 只在控制台提供 |

用 STAGE_OPTS 中的 `-Daic.saves=目录` 自定义用户数据根目录。默认使用 `~/.flywheel-aic/saves/<游戏 ID>/`。

- **player.sqlite3** 保存三槽进度、偏好、语音开关、历史和成就。首次运行事务导入 V4 的 settings.json 和 slot-1.json 等有效记录。保留旧文件，后续以数据库为准。备份时请先关闭程序。
- **catalog.sqlite3** 缓存本地项目文本、语言、录音路径与全文索引。重载时流式核对文件摘要，仅重建变化的章节。退出后可从源文件重建。不要直接编辑数据库。本地小说内容会落盘，不适用于禁止客户端持久化的受保护资源。
- **voices/** 提供独立 WAV 文件，数据库只索引引用。支持 8–96 kHz、单或双声道、8 位无符号或 16 位小端有符号 PCM，每文件上限 32 MiB、5 分钟。切句停止旧音频，P 可暂停，未接输出设备也能读字幕。样例由 Windows 系统语音合成，仅用于本机联调。可替换为自己有权使用的录音。

## 作者着色器

GraalJS 剧情调用 `lighting([.64,.52,.74], [2.4,1.95,1.45], .45)`，下次 yield 时生效。F8 切换暖光与冷光，Shift+F8 恢复剧情，F9 对照卡通光照。示例第二章从第一句进入第二句时主动换光。[共享光照与测试结果](PBR.md)列出测量条件和限制。

[actor.glsl](examples/shaders/actor.glsl) 定义角色与道具的像素着色函数，顶点变换和骨骼仍由 Flywheel-AIC 处理。[scene.frag](examples/shaders/scene.frag) 读取背景和角色的颜色、深度，最后用 [ui.glsl](examples/shaders/ui.glsl) 处理 GUI 网页颜色并按原透明度合成。三道程序各自保留最后一次成功的版本。按 F6 可保留剧情现场重新编译。按 F7 循环预览原图、暖色胶片、冷蓝银印和双色网点。按 Shift+F7 恢复 [pages.js](examples/pages.js) 指定的滤镜。用 `-Daic.shader=false` 关闭全部自定义着色。详见[着色接口](SHADERS.md)。只加载可信项目。

桌面端基于 [Colorwheel 26.1/dev](https://github.com/djefrey/Colorwheel/tree/322321b3dd30f8a968829cf4ab33bd4cca1ca1b0) 的 Fork 新增独立 desktop 子工程，只提供面向作者的材质源码组装。没有载入 Minecraft、Iris 或完整 ShaderPack。场景后处理由 Stage 管理。
