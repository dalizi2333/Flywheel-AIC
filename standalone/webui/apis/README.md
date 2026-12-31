# 页面几何、观察器与输入

[api.js](../src/web/resources/dev/flywheelui/web/api.js) 扩展每个 WebPage 已经创建的 LinkeDOM 文档。布局器、绘制器、Vue 的元素引用和事件目标持有同一个节点。给组件传入 `ref(button)` 时可保留节点身份，浮层定位和命中测试可以读到同一帧的位置。

## 运行验证

在 `standalone/webui` 使用本项目的 JDK 和 Gradle 包装脚本。默认探针只读本地资源。另两个命令分别用于首次下载选中的上游文件和离线重跑。

```powershell
.\gradlew.bat --max-workers=2 apiProbe
.\gradlew.bat --max-workers=2 apiProbe --args="--fetch-wpt"
.\gradlew.bat --offline --max-workers=2 apiProbe --args="--wpt"
.\gradlew.bat --offline --max-workers=2 apiProbe --args="--wpt ^resize-observer/"
```

也可以把环境变量 `FLYWHEEL_WPT_ROOT` 指向相同版本的本地 WPT 根目录。下载位置默认为 `.gradle/api-wpt/7044bdbb5896c941344bb8807916d4037c2c562e/`。源文件必须保留原始字节和换行。Java 探针在读取和下载时均校验 [ApiProbe.java](../src/probe/java/ApiProbe.java) 中列出的 SHA-256，已存在且校验失败的文件会报错。只有带 `--fetch-wpt` 的测试程序会向固定的 GitHub 仓库请求缺少的文件。

本地探针在实际 GraalJS、LinkeDOM 与 Taffy 上通过了 119 条断言，覆盖几何与嵌套滚动、遮挡与命中、动态样式、观察器顺序、Vue 浮层、焦点、文本编辑、拖选、Unicode 和输入法组合。无需 GL 上下文。配套的 `componentProbe` 用 GL 绘制 [MotionLab.vue](../components/src/MotionLab.vue)，检查真实 Vue SFC、Headless UI 开关、Floating UI 弹层与响应式重排。[Stage 联调](../../stage/README.md) 额外覆盖 GLFW 输入和真实页面时钟。

### WPT 抽样

固定使用 [web-platform-tests/wpt 的 7044bdbb 提交](https://github.com/web-platform-tests/wpt/tree/7044bdbb5896c941344bb8807916d4037c2c562e)。独立抽样的 27 个上游文件共通过 148 条测试。其他探针的统计不包含在本表内。

| 上游目录 | 文件数 | 通过数 | 重点 |
| --- | ---: | ---: | --- |
| [dom/events](https://github.com/web-platform-tests/wpt/tree/7044bdbb5896c941344bb8807916d4037c2c562e/dom/events) | 12 | 44 | 捕获与冒泡、目标移除、监听器选项与返回值 |
| [resize-observer](https://github.com/web-platform-tests/wpt/tree/7044bdbb5896c941344bb8807916d4037c2c562e/resize-observer) | 2 | 2 | 回调顺序与尺寸数组对象 |
| [intersection-observer](https://github.com/web-platform-tests/wpt/tree/7044bdbb5896c941344bb8807916d4037c2c562e/intersection-observer) | 3 | 19 | 属性、错误处理和回调参数 |
| [css/cssom-view](https://github.com/web-platform-tests/wpt/tree/7044bdbb5896c941344bb8807916d4037c2c562e/css/cssom-view) | 3 | 8 | 固定定位的 offsetParent、DOMRectList、命中测试参数 |
| [css/selectors](https://github.com/web-platform-tests/wpt/tree/7044bdbb5896c941344bb8807916d4037c2c562e/css/selectors) | 3 | 17 | :is、:has、:not 的优先级 |
| [css/css-cascade](https://github.com/web-platform-tests/wpt/tree/7044bdbb5896c941344bb8807916d4037c2c562e/css/css-cascade) | 3 | 47 | 层、重要声明和内联样式 |
| [css/css-variables](https://github.com/web-platform-tests/wpt/tree/7044bdbb5896c941344bb8807916d4037c2c562e/css/css-variables) | 1 | 11 | 自定义属性循环 |

每个文件使用独立的 Window 环境，测试脚本和断言保留上游内容。探针将 HTML 片段包装进一个已解析的文档，按源顺序执行内联脚本，`.any.js` 只跑 Window 版本。替代上游 testharness 与报告页的小型适配器提供本组测试用到的断言、异步结束条件和初始元素 ID 全局变量。同步测试用 `test`，异步测试用 `async_test` 或 `promise_test`。测试按确定性时钟推进，每步执行一次 `advance` 与 `prepare(800,600,1)`，等待时间依下次唤醒点决定。超时、断言失败和未知的外部依赖都会让测试失败。

这些结果只覆盖列出的上游用例。没有启动浏览器或完整 WPT 服务器，未跑 Worker、跨文档导航、测试驱动、交互授权、网络或所有参考截图。外部脚本加载、解析期间执行脚本及通用 Window 命名属性也不在这组适配器的验证范围内。

## 布局与时序

- `getBoundingClientRect()` 和 `getClientRects()` 使用绘制时的变换后包围盒，单位为 CSS 像素。宽高与 `client*`、`offset*` 区分边框、内边距和内容区。`offsetParent` 考虑定位和变换产生的包含块。几何读取会先同步未更新的布局。
- `getComputedStyle()` 提供随页面更新的只读声明，可读标准属性名、驼峰名和区分大小写的自定义属性。常用宽高、边距和行高按实际像素返回，颜色按 RGB 或 RGBA 序列化，动画中的变换由当前时间线解析为矩阵。未生成的伪元素没有样式表。
- `elementFromPoint()` 和 `elementsFromPoint()` 复用场景的绘制顺序、裁剪、变换和指针命中规则。滚动偏移同时作用于画面、命中和观察器。`scrollTo`、`scrollBy`、`scrollIntoView` 直接更新位置，边界由内容区决定。滚轮先派发可取消事件，剩余方向可交给祖先滚动容器。
- `matchMedia` 与 CSS 使用相同的媒体条件。视口变化会同步更新宽、高和设备像素比，媒体查询仅在匹配状态改变时发送 `change`。
- 布局后先收集 ResizeObserver 的内容区、边框区和设备像素内容区。回调依创建顺序进入宿主队列，两次回调之间允许 Promise 与 Vue 微任务执行。尺寸变化可触发更深节点的重排，同层循环延后并报告错误。随后按裁剪后的可见比例、根节点、边距和阈值更新 IntersectionObserver。当前实现只计算几何交集，不检测其他元素的遮挡。

浏览器对应语义见 [CSSOM View](https://drafts.csswg.org/cssom-view/)、[Resize Observer](https://drafts.csswg.org/resize-observer/) 和 [Intersection Observer](https://www.w3.org/TR/intersection-observer/)。目前每个布局节点对应一个框。跨行文字片段、复杂旋转裁剪、RTL 负滚动范围、平滑滚动动画、原生滚动条和跨文档框架尚不等同于完整浏览器。

## 焦点与宿主输入

- 鼠标由宿主提供逻辑坐标。`setPointerCapture` 设置待捕获目标，后续事件转交前派发 `gotpointercapture`。抬起或取消时释放，失去目标会派发 `lostpointercapture`。事件沿固定路径执行捕获、目标和冒泡，支持 `once`、`passive` 与 `signal`。宿主失焦时可调用 `cancelPointer()`。
- 窗口、文档和元素上的常用 `on*` 属性支持原位替换和取消。未赋值时不会注册对应监听器。键盘与指针事件提供 `getModifierState`，支持 Alt、Control、Meta 和 Shift。文本输入会派发 `beforeinput` 与 `input`，可编辑元素的 `beforeinput.getTargetRanges()` 提供替换前的 StaticRange。
- `handleKey(key,shift,ctrl)` 报告页面是否消费按键。Tab 和 Shift+Tab 切换焦点。文本控件提供 `selectionStart`、`selectionEnd`、`selectionDirection`、`setSelectionRange` 与 `setRangeText`。支持拖选、方向键、Home、End、Ctrl+A、退格和删除。索引以 UTF-16 码元表示，删除尽可能使用字素簇。
- 宿主通过 `input(text)` 提交 Unicode 文本。提供预编辑信息的宿主可调用 `composition("start","")`、若干次 `composition("update",text)` 和 `composition("end",text)`。空串结束会撤销尚未确认的替换。GLFW 路径目前只接收其字符回调提供的已提交文本。JS 组合事件验证与操作系统输入法候选窗是分开的能力。
- 文档有一个 `Selection`，`Range` 保存真实节点与边界，支持选中、提取、替换和文本矩形测量。可编辑元素支持纯文本插入和换行，保留未被替换的子节点。文本控件绘制一行选择标记或插入光标，密码显示使用掩码。未实现富文本排版命令、撤销栈、系统剪贴板和原生输入法候选窗定位。

输入语义参考 [Pointer Events](https://www.w3.org/TR/pointerevents3/)、[HTML 事件处理属性](https://html.spec.whatwg.org/multipage/webappapis.html#event-handler-attributes)、[UI Events](https://www.w3.org/TR/uievents/)、[Input Events](https://www.w3.org/TR/input-events-2/) 和 [HTML 文本选择](https://html.spec.whatwg.org/multipage/form-control-infrastructure.html#textFieldSelection)。

## 运行边界

组件兼容性考察了 [Happy DOM](https://github.com/capricorn86/happy-dom)、[jsdom](https://github.com/jsdom/jsdom) 的 DOM 接口和 [event-target-shim](https://github.com/mysticatea/event-target-shim) 的事件目标模型。保留 LinkeDOM 作为唯一节点来源能避免两套节点身份和监听器生命周期。语言内建、URL 和流可按组件需要分别评估 [core-js](https://github.com/zloirock/core-js)、[whatwg-url](https://github.com/jsdom/whatwg-url) 和 [web-streams-polyfill](https://github.com/MattiasBuelens/web-streams-polyfill)。这部分实现没有把这些库引入运行时，也没有向页面开放 Java、网络或文件系统访问。
