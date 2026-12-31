# Flywheel UI 兼容性报告

本报告对应 `26.1.2/flywheel-ui` 的独立 WebUI 运行时。页面使用 HTML、CSS 和经典 JavaScript 表达，宿主负责输入、时钟、逻辑视口与 OpenGL。Vue、React 或 Svelte 组件最终仍需调用宿主实现的 DOM、样式、布局和事件接口。**自包含的应用面板、菜单、设置页、剧情选择和简单动效**有实测样例。既有网页如依赖完整 Canvas、外部模块、完整文档排版或浏览器网络服务，应先核对下表。

## 已经验证的页面

| 页面 | 覆盖场景 | 证据和运行入口 |
| --- | --- | --- |
| Shape Studio | 原始 Vue 模板、形状与颜色、Tab 和 Enter、按下与取消、文字、图集、离屏纹理和窗口缩放 | [桌面与离屏回归](src/probe/java/PageProbe.java) · [游戏双客户端](../../neoforge/src/webUi/README.md) |
| Motion Lab | Vue 3.5.48 单文件组件、TypeScript、Vite、Tailwind CSS、Headless UI 开关、Floating UI 菜单、方向键和 Tab 导航、连续点击、媒体查询、尺寸观察、过渡和帧回调 | [源码与离线 HTML](components/README.md) · [坐标和像素断言](src/probe/java/ComponentProbe.java) |
| React 与 Svelte 计数器 | React DOM 19.3.1 和 Svelte 5.63.1 的挂载、事件委托、跨尺寸测量、外部状态、卸载与重挂 | [可选探针](frameworks/README.md)。这两个框架只进入各自的测试文件 |
| V9 剧情 | Stage 页面接口、存档、选择、滤镜、灯光和回退，使用相同 WebPage 与 GL 绘制 | [Stage 运行和复测](../stage/README.md) |

## 三组能力的边界

“已验证”指右侧说明与测试明确涉及的行为。“部分”表示有可用实现，但仍存在影响移植的语义差异。“未实现”表示页面需要宿主另行提供或更换实现。

| 能力 | 状态 | 覆盖与限制 |
| --- | --- | --- |
| 作者样式级联 | 已验证 | 选择器列表，`:is()`、`:not()`、`:where()` 和 `:has()` 的优先级，行内样式，`!important`，层顺序，继承和 `revert-layer`。匹配使用 LinkeDOM 随附的解析器 |
| 变量和动态值 | 已验证 | 大小写敏感的自定义属性、嵌套回退与循环、媒体查询、常用视口单位、`calc/min/max/clamp`。混合百分比按包含块求值，Taffy 迭代至多四遍 |
| 颜色与盒子 | 部分 | sRGB、HSL、HWB、OKLab、OKLCH、部分 `color-mix()`，最终裁剪为 8 位 sRGB。支持实色、统一圆角、超椭圆与实线边框。支持单层 linear-gradient（角度、方向、范围内的色标）和单层外阴影（近似模糊，最大 128 CSS px）。不支持内阴影、多层渐变及宽色域输出 |
| 布局 | 部分 | 逻辑像素、块、Flexbox、Grid（fr、minmax、repeat、命名线和区域、自动放置、实际轨道读回）、绝对与固定定位，Java2D 测量文字。横排为主。没有完整行内格式化、浮动、subgrid、印刷布局或伪元素生成内容 |
| 图片与画布 | 部分 | 本页 SVG 引用、受限 PNG/JPEG data URL、object-fit、单层背景图、Canvas 2D 子集。JSVG、Java2D 生成图块并由宿主合成。无网络图片或 WebGL 上下文 |
| 浮层和裁剪 | 部分 | 显式整数 `z-index`、常用定位与变换形成的层级、绘制逆序命中、`pointer-events`。`inert` 子树排除指针命中和常规焦点遍历，未实现完整的无障碍树。没有显式层级的页面沿用 DOM 顺序。后代按矩形边界裁剪，祖先旋转时采用外接矩形。未实现完整浏览器堆叠、顶层弹窗和独立透明度合成 |
| 几何与查询 | 已验证 | 从同一批 Taffy 几何与绘制矩阵提供 `getBoundingClientRect`、`client*`、`offset*`、`scroll*`、`getComputedStyle`、`elementFromPoint` 与 `elementsFromPoint`。计算样式仅涵盖实现的属性 |
| 观察器 | 部分 | MutationObserver、ResizeObserver、IntersectionObserver、matchMedia 和滚动事件。以宿主视口与绘制边界为准，交集不做像素遮挡分析 |
| 事件与滚动 | 部分 | 捕获、冒泡、取消、键盘焦点、滚轮嵌套滚动、单鼠标指针捕获与失焦取消。未覆盖多点触控、浏览器手势、惯性滚动和原生滚动条外观 |
| 文本输入 | 部分 | 文本框、密码掩码、选区、拖动、方向键、删除、组合文本提交与撤销、纯文本 contenteditable。支持宿主传入预编辑事件，GLFW 提供已提交字符。无系统候选窗定位、完整多行选区绘制、富文本编辑或系统剪贴板 |
| 时钟与事件循环 | 已验证 | 单调时间、到期任务、Promise / Vue 微任务、rAF 和取消、暂停恢复、可控时间、空闲等待、关闭清理。MessageChannel 与 AbortController 为页内实现 |
| 动效 | 部分 | CSS 过渡、关键帧、常用 `Element.animate()`、暂停、反向、取消和完成、常用缓动、二维矩阵变换。没有三维透视、任意属性插值、独立合成线程或完整的浏览器事件循环 |
| 网络与外部能力 | 未实现 | 运行时只接受可信的内联项目。无默认 Java 类访问、文件、联网、外部脚本解析、iframe、Worker 或 WebGL Canvas。脚本与宿主同进程，不执行不可信页面 |

各主题的具体语义与上游参考见 [CSS](css/README.md)、[Web API](apis/README.md)、[动画与时钟](animation/README.md) 和 [Taffy 桥接](layout/README.md)。标准用例中的 `CSSNumericValue` 仅覆盖单值与单位换算。工程构建工具按需安装，分发包运行时不依赖构建工具。

## 验收证据

| 测试 | 本地验证 | 固定版本的上游输入 |
| --- | ---: | --- |
| [CssProbe](src/probe/java/CssProbe.java) | 132 项，含 58 项 Grid | 29 份视觉文档，54 个目标矩形。核对几何和完全被覆盖的内侧像素，RGB 每通道允许 1 级误差 |
| [ApiProbe](src/probe/java/ApiProbe.java) | 119 项 | 27 份脚本测试文件，148 项用例，含 75 项 CSS 选择器、层与变量检查 |
| [TimelineProbe](src/probe/java/TimelineProbe.java) | 97 项 | 70 份脚本测试文件，361 项用例，覆盖计时器、微任务、rAF、消息、取消和动画 |
| [RuntimeProbe](src/probe/java/RuntimeProbe.java) | 116 项 | 检查增量与强制重建的整帧像素一致性、浮层和变换命中、连续输入、`inert` 子树、空闲、实例隔离、失败释放与退役 |

上游文件来自 [Web Platform Tests 固定提交 7044bdb](https://github.com/web-platform-tests/wpt/tree/7044bdbb5896c941344bb8807916d4037c2c562e)。脚本部分使用项目的精简执行器，保留上游测试断言。合计 509 项脚本用例，另有 29 份视觉文档。统计不包含完整浏览器测试器或整页参考图比较，不能换算成网站兼容率。探索时另外试过依赖 iframe、Worker 或 BroadcastChannel 的文件，这些能力尚未接入。

## 公共 API 和移除 CEF 后的复核

Windows x64，RTX 3060 Laptop，驱动 621.47，JDK 25。以下测试范围限于自包含的本地界面。首次游戏计时在最后一次 CSS 背景命中优化之前采集。启动客户端、读回截图与计时分开。游戏使用普通 JDK 25，未指定光影包。下表是一次功能回归的记录，测试期间还有其他构建，未做跨版本性能归因。

- GL 3.3 和 4.3 的 15 对基础页面、14 对组件页和 2 对图像截图逐字节相同。与 e31ae16 的 15 张基线图相比，变化集中在两张编辑图的插入光标（各 21 像素）和剧情图的徽章（3332 像素）。
- [主线接入](sdk/README.md)用正式 NeoForge JAR 在独立目录编译 Consumer，客户端类路径只额外提供宿主 LWJGL。取消加载、重开、宿主 JSON 状态、Vue 点击、操作回传和两倍缩放像素通过。常规客户端也分别通过原生、Sodium + Iris 的 mixin 审计。common 的 116 项单元测试和 japicmp API 检查通过。
- [图片探针](src/probe/java/ImageProbe.java)在 GL 3.3 和 4.3 各通过 102 项。覆盖图片变化事件、单层背景、SVG 引用、Canvas 2D 路径与裁剪、文字、drawImage、ImageData 和异步快照。仅接收内嵌 PNG/JPEG，源数据最多 16 MiB，每边最多 8192，面积最多 16 Mi 像素。复杂径向渐变近似处理。[装饰探针](src/probe/java/DecorationProbe.java)另测大尺寸线性渐变、阴影软边、排除透明中心、背景重置和图集复用。
- [Stage](../stage/README.md) 以 Flywheel GUI 为默认页面，原生菜单兜底。82 项通过，1 项因 Windows 创建符号链接权限跳过。发行包内 42 个文件与安装目录一致。核对 21,364 个 JAR 条目，未包含 CEF。支持 SVG 徽章光照联动，旧版 WebGL 着色过程没有移植。
- 游戏开两个示例，分别以原生和 Sodium + Iris 运行。四个进程都报告正常释放。Motion Lab 两端分别绘制 48 和 43 次，曲线最大纵向误差 0.117 和 0.175 逻辑像素。
- Shape Studio 不主动预热，先测四次功能输入（点击、点击、Enter、重开后点击）。首次合成耗时依次为原生 41.66、96.17、61.21、52.53 ms，兼容端 25.06、12.85、64.79、53.48 ms。首次点击到稳定帧分别为 126.65、125.01 ms。样本少，无法保证每次首次反馈低于 50 ms。

热态每组预热 20 次再取 120 次。下表为输入到首个含变更的合成帧，单位 ms，取最近秩。未测显示器实际呈现时间。

| 客户端 | 输入 | p50 | p95 | p99 |
| --- | --- | ---: | ---: | ---: |
| 原生 | 点击 | 17.22 | 34.32 | 35.85 |
| 原生 | hover | 16.65 | 17.99 | 18.92 |
| Sodium + Iris | 点击 | 16.76 | 33.50 | 37.73 |
| Sodium + Iris | hover | 16.74 | 17.75 | 18.21 |

最终代码再跑一轮，输入和统计方式不变。两轮均有其他构建同时进行。原生点击中位数有明显波动，不能据此认定性能提升。表中时间仍为输入至首个变化合成帧。

| 客户端 | 输入 | p50 | p95 | p99 |
| --- | --- | ---: | ---: | ---: |
| 原生 | 点击 | 33.36 | 39.20 | 45.98 |
| 原生 | hover | 16.55 | 18.08 | 18.52 |
| Sodium + Iris | 点击 | 16.66 | 32.77 | 34.20 |
| Sodium + Iris | hover | 16.57 | 17.70 | 18.05 |

最终版四次功能输入到首次合成耗时依次为原生 41.68、93.34、79.74、37.93 ms，兼容端 30.56、117.72、81.39、53.44 ms。第一击到稳定帧分别为 161.24、147.00 ms。系统剪贴板、系统输入法候选框定位和完整浏览器网页兼容仍不在已验证范围内。

## 历史跨宿主对照（5775391，替换 Stage 默认后端之前）

| 宿主 | 当时验证结果 |
| --- | --- |
| 独立桌面 | 3.3 和 4.3 core 各产生 15 张基础页面与 14 张组件截图，跨版本逐字节一致。960 × 540、740 × 510、540 × 540 三种逻辑窗口检查浮层定位，另在独立的 640 × 480 窗口检查尺寸变化、休眠、最小化与恢复。时长菜单连续三次点击之间不插入渲染或几何读取，另测方向键、Home、End、Tab、Shift+Tab、Esc 与 Enter |
| Stage | Flywheel 通过故事、读档、回退、窗口映射、编辑、滚轮与焦点检查。默认 CEF 通过窗口与指针检查。Motion Lab 用 Stage 适配脚本映射消息，选择 400 ms 后播放，实测重绘 14 次，结束后 120 ms 无新重绘和消息。固定剧情图与旧版逐字节一致。81 项测试中 80 项通过，Windows 缺少符号链接权限跳过 1 项 |
| NeoForge | 原生与 Sodium + Iris 两端都通过了 Shape Studio 和 Motion Lab。原生与兼容端分别记录 50 和 46 次绘制，均有 11 个滑块位置，曲线标记位置分别有 35 和 31 个。相对预期轨迹的最大纵向偏差为 0.157 和 0.134 逻辑像素。初始、菜单、开关、终点四组静态视口各 705,600 像素相同。播放时截图时刻不同，差异 631 像素。未启用指定光影包 |

两端游戏都正常关闭页面并释放类加载器。桌面与游戏复用同一个运行时 JAR。Stage 由相同的页面源码构建。Motion Lab 的 HTML 输入指纹以 `29EA5C62` 开头，Stage 另在装载时注入测试消息适配。首击与稳定帧数据见[最终复测](bench/FINAL.md)。测试使用已提交 Unicode 字符与直接注入的组合事件，没有接入操作系统输入法候选窗。兼容性结论只适用于上述组件与宿主配置。

## 复测

在 `standalone/webui` 目录使用 JDK 25 和有效 Windows 图形会话。常规集使用本地资源。已有构建和测试缓存时可运行 `.\gradlew.bat --offline --max-workers=2 webUiCheck wptCheck`。也可按组断网复测。

~~~powershell
.\gradlew.bat --offline --max-workers=2 cssProbe apiProbe timelineProbe
.\gradlew.bat --offline --max-workers=2 runtimeProbe runtimeProbe33 componentProbe componentProbe33
.\gradlew.bat --offline --max-workers=2 pageProbe pageProbe33 desktopSmoke
.\gradlew.bat --offline --max-workers=2 cssProbe --args="--wpt"
.\gradlew.bat --offline --max-workers=2 apiProbe --args="--wpt"
.\gradlew.bat --offline --max-workers=2 timelineProbe --args="--wpt"
~~~

首次下载选定上游文件时，把对应任务的 `--wpt` 改为 `--fetch-wpt` 并去掉 `--offline`。也可把 `FLYWHEEL_WPT_ROOT` 指向相同提交的本地文件。测试器在执行前校验文件 SHA-256。

[延迟报告](bench/RESULTS.md) 单列无 GL 的 CPU 准备、含 GL 的提交、异步交付和真实游戏帧。功能测试会读回像素，性能样本排除读回和截图。
