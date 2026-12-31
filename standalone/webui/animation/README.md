# 页面时钟与动画

`WebPage` 在同一个 GraalJS 上下文里驱动 Vue、DOM、动画和计时器。手动驱动适合确定性测试和录制。桌面和游戏交互可使用自动驱动的 `AsyncPage`。

## 手动驱动

```java
try (var page = new WebPage(html)) {
    page.prepare(960, 540, 1);
    page.advance(0);
    page.advance(125.5);
    page.prepare(960, 540, 1);
    double delay = page.nextWakeupMillis();
    page.pause();
    page.resume(1_000);
    page.advance(1_010);
}
```

- `advance` 接受导航开始后的绝对毫秒数。首帧可为零，重复值表示相同时刻的下一帧。负数、回退、NaN 和无穷大会被拒绝。一次调用推进一次调度，不会自动绘制。要观察 CSS 动画的起点，请先完成一次 `prepare` 或 `draw`。
- `performance.now()` 与 `document.timeline.currentTime` 使用相同的虚拟毫秒。示例中暂停前为 125.5，恢复后最后一次推进得到 135.5。暂停期间如果宿主仍传入时间，可调用无参数的 `resume()`。暂停期间停止传入时间时，恢复需提供当下的绝对时间。系统日期与 `Date.now()` 仍取墙钟时间。
- `nextWakeupMillis()` 返回相对延时，零表示下一帧继续，正无穷表示等待输入。返回值反映调度工作。宿主也需处理输入和 `dirty()` 指示的绘制工作。
- `prepare` 可以在没有 GL 上下文时计算布局。首次 `draw` 后在同一 GL 上下文关闭页面。关闭时清空回调、传递中的通知和动画引用。

## 一帧的执行顺序

1. 到期计时器和消息按截止时间与插入顺序出队。每次只执行一个回调，然后退回 Java，让 GraalJS 在下一次调用前执行 Promise、Vue、MutationObserver 和 `queueMicrotask` 的任务。到期任务每帧至多 256 个，避免计时器耗尽渲染机会。间隔计时器从实际执行时刻重新安排，不补发卡顿期间错过的所有间隔。
2. 采样动画，处理 `ready`、`finished` 及 CSS 动画与过渡事件。再固定本帧的 rAF 句柄列表。所有回调收到相同时刻，回调内部注册的 rAF 留到下一帧，同帧尚未执行的句柄可以取消。
3. 布局后处理尺寸、交集和其他已排队的通知。观察者回调可再次触发布局。每次布局请求最多执行十轮，每个宿主帧最多分发 512 次排队通知。这里的空闲回调提供固定的模拟预算，不测量硬件空闲时间。

计时器与微任务行为参照 [HTML timers](https://html.spec.whatwg.org/multipage/timers-and-user-prompts.html#timers)。消息端口支持局部通信、循环对象克隆和端口转移。ArrayBuffer 转移需要运行时支持 `transfer()`。AbortSignal 支持同步中止、组合和超时。此环境运行受信任的自包含页面，不创建 Worker、iframe 或跨页面通信通道。

## 动画与几何

- [effects.js](../src/web/resources/dev/flywheelui/web/effects.js) 共用一套时间计算，处理 `Element.animate`、`KeyframeEffect`、`Animation`、CSS 关键帧和过渡。覆盖负延迟、填充、方向、部分重复、播放控制、取消、反转及缩短反向过渡。支持线性、分段线性、三次贝塞尔和阶梯缓动。数字、常用长度和颜色可插值。颜色在预乘 alpha 后混合。动画时间接受数字或单项 CSS 时间单位，支持 `CSSNumericValue.parse('0.25s')`。数值接口只处理单个数值和单位转换，不解析完整 Typed OM 表达式。
- [transforms.js](../src/web/resources/dev/flywheelui/web/transforms.js) 将平移、旋转、缩放、倾斜和矩阵合成为二维仿射变换。保留同类变换的完整转数，异类后缀先进行矩阵分解。最终边框盒决定百分比平移与变换原点。绘制和命中使用相同的嵌套矩阵。三维透视、任意 3D 场景和独立合成线程不在覆盖范围内。
- [timeline.js](../src/web/resources/dev/flywheelui/web/timeline.js) 只在宿主提供的时间点处理回调。Vue 事件、异步布局和帧调度都可能增加真实交互延迟。虚拟时间测试不提供实际 FPS 指标。

计算规则参考 [Web Animations](https://www.w3.org/TR/web-animations-1/)、[CSS Animations](https://www.w3.org/TR/css-animations-1/)、[CSS Transitions](https://www.w3.org/TR/css-transitions-1/) 和 [CSS Transforms](https://www.w3.org/TR/css-transforms-1/)。

## 验证

使用 JDK 25，从仓库根目录运行。内置的 97 项断言不需要 GLFW、外部测试文件或网络。WPT 可单独按需获取。已缓存 Gradle 依赖后可以离线复测。

```powershell
.\gradlew.bat -p standalone/webui timelineProbe
.\gradlew.bat -p standalone/webui timelineProbe --args="--fetch-wpt"
.\gradlew.bat -p standalone/webui --offline timelineProbe --args="--wpt"
.\gradlew.bat -p standalone/webui --offline timelineProbe --args="--wpt web-animations/"
```

[TimelineProbe.java](../src/probe/java/TimelineProbe.java) 固定了 [Web Platform Tests 版本 7044bdb](https://github.com/web-platform-tests/wpt/tree/7044bdbb5896c941344bb8807916d4037c2c562e) 的文件清单和逐文件 SHA-256。默认缓存位于 standalone/webui 下的 `.gradle/api-wpt/<版本>`，也可通过 `FLYWHEEL_WPT_ROOT` 指定该版本的本地目录。只有显式的 `--fetch-wpt` 会获取缺少的测试文件。测试脚本及六个配套脚本均经校验。每个文件创建独立的窗口作用域，使用 [ApiProbe 的精简测试器](../src/probe/java/ApiProbe.java) 执行原有断言。单个文件失败会导致任务失败。

| 通过的选例 | 文件数 | 用例数 |
| --- | ---: | ---: |
| 计时器 | 13 | 20 |
| rAF | 9 | 13 |
| 微任务 | 2 | 7 |
| AbortSignal | 3 | 21 |
| 消息通道 | 12 | 15 |
| Web Animations | 23 | 249 |
| CSS Animations 与 Transitions | 8 | 36 |
| 合计 | 70 | 361 |

以上是本次选例结果。未运行完整的浏览器 WPT 套件。探索阶段另试了三个需要 iframe 或 Worker 与 BroadcastChannel 的文件，当前窗口环境无法通过，未纳入上述 70 个文件。
