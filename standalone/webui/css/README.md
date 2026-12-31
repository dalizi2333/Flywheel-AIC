# CSS 支持范围与回归测试

页面从内联 `<style>`、`style` 属性和 CSS 声明接口读取样式。运行时沿用随包发布的 LinkeDOM、GraalJS 和 Taffy，无需网络。用 Tailwind 时，先在构建阶段生成 CSS，再把结果随页面发布。实际组件见 [MotionLab.vue](../components/src/MotionLab.vue) 和 [theme.css](../components/src/theme.css)。

## 运行测试

在 `standalone/webui` 目录使用 Windows x64、JDK 25 和可用的桌面图形会话。工程依赖准备好后，常规回归不访问网络。`cssProbe` 在隐藏窗口中创建真实的 WebPage，检查计算样式、交互后的布局和帧缓冲颜色。`pageProbe` 及 `pageProbe33` 还覆盖 Vue 示例与 Stage 页面。

~~~powershell
.\gradlew.bat --offline --max-workers=2 cssProbe
.\gradlew.bat --offline --max-workers=2 cssProbe --args="--grid"
.\gradlew.bat --offline --max-workers=2 pageProbe pageProbe33
~~~

可选测试固定到 [WPT `7044bdb`](https://github.com/web-platform-tests/wpt/tree/7044bdbb5896c941344bb8807916d4037c2c562e)。首次运行时 `--fetch-wpt` 只下载清单里本地缺少的文件。每次都按 SHA-256 核验。默认缓存为 `.gradle/api-wpt/<完整提交号>`，也可将环境变量 `FLYWHEEL_WPT_ROOT` 指向该版本的 WPT 工作树。下载逻辑仅供测试使用。

~~~powershell
.\gradlew.bat --max-workers=2 cssProbe --args="--fetch-wpt"
.\gradlew.bat --max-workers=2 apiProbe --args="--fetch-wpt ^css/(selectors|css-cascade|css-variables)/"
~~~

缓存就绪后，可断网重跑。两个任务均接受路径正则，用于缩小范围。

~~~powershell
.\gradlew.bat --offline --max-workers=2 cssProbe --args="--wpt"
.\gradlew.bat --offline --max-workers=2 apiProbe --args="--wpt ^css/(selectors|css-cascade|css-variables)/"
~~~

## 支持的语义

| 主题 | 已接入 | 边界 |
| --- | --- | --- |
| 选择器 | [Selectors 4 优先级](https://www.w3.org/TR/selectors-4/#specificity-rules)按 ID、类与属性、类型逐项比较。逗号列表分别判断匹配。`:is()`、`:not()`、`:has()` 取参数列表的最大值，`:where()` 为零。支持组合符、属性、转义类名、悬停、按下和键盘焦点 | 依赖随包的 css-what / css-select。没有伪元素生成内容、完整的容错选择器列表或 Shadow DOM 样式作用域 |
| 级联 | [作者层顺序](https://www.w3.org/TR/css-cascade-5/#layer-order)、匿名及嵌套层、`!important` 反序、行内声明、同权重源码顺序、`inherit`、`initial`、`unset` 和 [`revert-layer`](https://drafts.csswg.org/css-cascade-5/#revert-layer) | 单一作者来源。没有独立用户样式表、导入规则和浏览器默认控件主题 |
| 自定义属性 | 变量名区分大小写。逐元素求值后再继承，支持嵌套回退、循环失效、`@property` 的 `inherits` 与 `initial-value`。遵循 [CSSWG #11500](https://github.com/w3c/csswg-drafts/issues/11500) 的惰性回退规则 | 不实现完整 Houdini 类型校验。嵌套回退上限 64 层，依赖递归上限 256 层，单次替换结果上限 131072 个 UTF-16 码元 |
| 尺寸与响应式 | [CSS 数学函数](https://www.w3.org/TR/css-values-4/#math) `calc/min/max/clamp`、四则运算、百分比、绝对长度、`em/rem`、视口单位、[媒体条件](https://www.w3.org/TR/mediaqueries-4/#mq-ranges) 与 `matchMedia`。断点中的 `em/rem` 使用初始 16px | 横排从左到右。`ch/ex` 近似为半个字体大小。小、大、动态视口共用宿主逻辑视口。`hover`、指针类型、配色和减少动画使用固定桌面特征 |
| 盒模型 | `margin/padding/inset`、逻辑轴简写、`flex`、`flex-flow`、`gap`、`place-*`、`font`、`overflow`、边框与圆角。支持嵌套 `&`、`@media`、`@layer` 和部分 `@supports` | Taffy 提供块、弹性盒、Grid 和绝对定位。边框与内边距合并传给布局，绘制与 DOM 接口分别读取。没有完整浏览器行内排版或浮动 |
| Grid | `display:grid/inline-grid`、显式模板和隐式轨道、重复段、弹性长度、命名线与区域、跨行列、自动放置和稠密回填、轨道尺寸回读 | 见下方[示例和限制](#grid-布局) |
| 颜色 | [CSS Color 4](https://www.w3.org/TR/css-color-4/#specifying-oklab-oklch) 命名色、十六进制、RGB、HSL、HWB、OKLab、OKLCH、`color(srgb …)`、`color(srgb-linear …)`、斜杠透明度、`currentColor`。[`color-mix()`](https://www.w3.org/TR/css-color-5/#color-mix) 支持两个端点与 sRGB、线性 sRGB、OKLab 插值 | 最后按通道裁至 sRGB 并量化为 8 位。没有宽色域输出、完整相对颜色语法或全套色彩空间 |
| 动画 | 暴露关键帧、变量替换、重要声明、变换与过渡相关的原始值供时间轴使用 | 样式解析通过不代表每个属性都有绘制和插值实现 |

## Grid 布局

下面的卡片容器在宽屏中使用三列，视口缩至 500px 及以下时改为两列。标题在两种布局中都横跨整行。列表长度不固定时，溢出的元素按行进入新轨道。

~~~css
.cards {
    display: grid;
    --columns: 3;
    grid-template-columns: repeat(var(--columns), minmax(0, 1fr));
    grid-auto-rows: minmax(48px, auto);
    gap: 10px;
}
.cards > h2 { grid-column: 1 / -1 }
@media (max-width: 500px) {
    .cards { --columns: 2 }
}
~~~

也可以用 `repeat(auto-fit, minmax(min(100%, 160px), 1fr))` 按容器宽度自动选列数。空轨道会收起。若要保留这些轨道和间距，使用 `auto-fill`。宽 410px、列间距 10px、最小列宽 90px 的容器放两个元素时，`getComputedStyle(container).gridTemplateColumns` 在两种模式下分别返回 `200px 200px 0px 0px` 和 `95px 95px 95px 95px`。

[css-grid.js](../src/web/resources/dev/flywheelui/web/css-grid.js) 与 [Taffy 桥接层](../layout/README.md#grid-轨道与-cssom) 共同处理以下 [CSS Grid Level 1](https://www.w3.org/TR/css-grid-1/) 行为。

- `grid`、`grid-template`、`grid-template-columns/rows`、`grid-auto-columns/rows` 支持像素、百分比、相对长度、`auto`、`min-content`、`max-content`、`fit-content()`、`fr`、`minmax()` 和含计算表达式的长度。显式模板还支持固定次数的多轨 `repeat()` 及自动重复。
- [放置简写](https://www.w3.org/TR/css-grid-1/#placement-shorthands) `grid-row`、`grid-column`、`grid-area` 展开为起止线。支持正负线号、`span`、命名线、带编号的同名线、命名矩形区域和 `.` 空格。自动放置按行或按列进行，`dense` 会尝试填补空位。可以在单元内使用 `place-items/self`，在容器内使用 `place-content`。
- `@supports` 与 `CSS.supports()` 可检查 `display:grid` 及支持的 Grid 语法。[轨道的解析值](https://www.w3.org/TR/css-grid-1/#resolved-track-list) 来自本次布局，展开重复段并保留命名线。CSSOM、绘制、层叠顺序与命中检测共享同一批几何结果。

布局仅覆盖横向从左到右。固定次数的模板每轴最多 1,024 条轨道。没有 `subgrid`、瀑布流、书写方向切换、`order` 重排、网格轨道动画或完整 CSS 标识符转义。冗长或嵌套的百分比计算受下方四轮布局上限约束。`inline-grid` 采用网格内部算法，外部仍受当前块与弹性盒排版范围限制。

[GridChecks](../src/probe/java/GridChecks.java) 使用同一份 HTML 测试 960 → 330 → 960 像素视口变化、嵌套和空网格、真实帧缓冲颜色及 CSSOM。改变自动放置方向后，在不读取几何、不先绘制一帧的情况下直接点击新位置，确认目标正确。该组随 `cssProbe` 运行，也可以单独使用 `--grid`。这些是项目回归用例，未计入下方 WPT 数量。

## 匹配、复用与布局

[css-rules.js](../src/web/resources/dev/flywheelui/web/css-rules.js) 在选择器编译前记录优先级与属性依赖。候选规则按最右复合选择器的 ID、类、标签或通用组分桶。关系选择器每次查找都会重新验证。属性变化分为无关、本元素、子树和跨子树四类，兄弟组合符和 `:has()` 需要时触发整树复核。

[style.js](../src/web/resources/dev/flywheelui/web/style.js) 为每个普通元素最多保留八种近期状态。命中要求匹配规则组、行内文本、隐藏状态、父样式对象和样式表对象都相同。父样式或样式表变化时，整组历史会失效。SVG 的尺寸还取决于属性，跳过这项复用。`cssProbe` 用 512 个元素和 1025 条规则统计真正调用 css-select 谓词的次数。首次绘制 512 次，切换最后一个元素的属性 1 次，写入无关属性 0 次。计数不含分桶、直接命中的简单规则或布局耗时。

[css-values.js](../src/web/resources/dev/flywheelui/web/css-values.js) 解析长度、媒体条件和颜色。纯百分比保持为 Taffy 百分比。混合表达式如 `calc(50% - 1rem)` 需要已测量的包含块。布局在独立行副本上重新求值，几何值不变时停止。含初次测量合计最多四轮。深层相互依赖或循环依赖的尺寸可能达不到稳定值。

## WPT 来源与判定

[ApiProbe](../src/probe/java/ApiProbe.java) 用本地断言适配层执行以下七个上游文件里的 75 个测试。这里统计原始脚本中的测试用例。

| 主题 | 原始文件 | 用例数 |
| --- | --- | ---: |
| 选择器优先级 | [is-specificity](https://github.com/web-platform-tests/wpt/blob/7044bdbb5896c941344bb8807916d4037c2c562e/css/selectors/is-specificity.html)、[not-specificity](https://github.com/web-platform-tests/wpt/blob/7044bdbb5896c941344bb8807916d4037c2c562e/css/selectors/not-specificity.html)、[has-specificity](https://github.com/web-platform-tests/wpt/blob/7044bdbb5896c941344bb8807916d4037c2c562e/css/selectors/has-specificity.html) | 17 |
| 级联层 | [layer-basic](https://github.com/web-platform-tests/wpt/blob/7044bdbb5896c941344bb8807916d4037c2c562e/css/css-cascade/layer-basic.html)、[layer-important](https://github.com/web-platform-tests/wpt/blob/7044bdbb5896c941344bb8807916d4037c2c562e/css/css-cascade/layer-important.html)、[layer-vs-inline-style](https://github.com/web-platform-tests/wpt/blob/7044bdbb5896c941344bb8807916d4037c2c562e/css/css-cascade/layer-vs-inline-style.html) | 47 |
| 变量循环 | [variable-cycles](https://github.com/web-platform-tests/wpt/blob/7044bdbb5896c941344bb8807916d4037c2c562e/css/css-variables/variable-cycles.html) | 11 |

[CssProbe](../src/probe/java/CssProbe.java) 另选 29 个 WPT 视觉参考测试文档。保留上游声明、页面内容和脚本，为缺省的 `html/head/body` 补齐容器。按清单检查目标矩形宽高及所有完整覆盖像素。每个 RGB 通道允许 1 级取整误差，忽略小数边缘覆盖。共检查 54 个矩形。范围限于目标区域，未运行 WPT 的整页参考图比较器。

| 文件范围 | 检查内容 |
| --- | --- |
| [revert-layer-001](https://github.com/web-platform-tests/wpt/blob/7044bdbb5896c941344bb8807916d4037c2c562e/css/css-cascade/revert-layer-001.html)、[002](https://github.com/web-platform-tests/wpt/blob/7044bdbb5896c941344bb8807916d4037c2c562e/css/css-cascade/revert-layer-002.html)、[003](https://github.com/web-platform-tests/wpt/blob/7044bdbb5896c941344bb8807916d4037c2c562e/css/css-cascade/revert-layer-003.html)、[005](https://github.com/web-platform-tests/wpt/blob/7044bdbb5896c941344bb8807916d4037c2c562e/css/css-cascade/revert-layer-005.html)、[007](https://github.com/web-platform-tests/wpt/blob/7044bdbb5896c941344bb8807916d4037c2c562e/css/css-cascade/revert-layer-007.html)、[009](https://github.com/web-platform-tests/wpt/blob/7044bdbb5896c941344bb8807916d4037c2c562e/css/css-cascade/revert-layer-009.html) | 回退到上一层、`all`、重要声明、连续回退及行内回退后的绿色方块 |
| [oklab-001](https://github.com/web-platform-tests/wpt/blob/7044bdbb5896c941344bb8807916d4037c2c562e/css/css-color/oklab-001.html) 至 [009](https://github.com/web-platform-tests/wpt/blob/7044bdbb5896c941344bb8807916d4037c2c562e/css/css-color/oklab-009.html)，[oklch-001](https://github.com/web-platform-tests/wpt/blob/7044bdbb5896c941344bb8807916d4037c2c562e/css/css-color/oklch-001.html) 至 [009](https://github.com/web-platform-tests/wpt/blob/7044bdbb5896c941344bb8807916d4037c2c562e/css/css-color/oklch-009.html) | 每个文档的 `.test` 色块，使用参考色对应的 8 位 sRGB。两组 008 使用设备 sRGB 裁剪后的纯绿 |
| [color-mix-basic-001](https://github.com/web-platform-tests/wpt/blob/7044bdbb5896c941344bb8807916d4037c2c562e/css/css-color/color-mix-basic-001.html) 与 [color-mix-currentcolor-001](https://github.com/web-platform-tests/wpt/blob/7044bdbb5896c941344bb8807916d4037c2c562e/css/css-color/color-mix-currentcolor-001.html) | 七对端点生成的 26 条色带，另测继承混色时的当前前景色 |
| [calc-in-calc](https://github.com/web-platform-tests/wpt/blob/7044bdbb5896c941344bb8807916d4037c2c562e/css/css-values/calc-in-calc.html)、[calc-in-max](https://github.com/web-platform-tests/wpt/blob/7044bdbb5896c941344bb8807916d4037c2c562e/css/css-values/calc-in-max.html) | 嵌套数学函数解析为整个视口高度 |
| [mq-range-001](https://github.com/web-platform-tests/wpt/blob/7044bdbb5896c941344bb8807916d4037c2c562e/css/mediaqueries/mq-range-001.html) | 含不成立的范围条件时，`or` 仍能匹配第二项 |

这些测试只覆盖表中列出的行为。它们不能用于推算整个 Web 平台测试集的兼容率。
