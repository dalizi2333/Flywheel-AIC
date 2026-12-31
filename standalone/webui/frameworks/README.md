# React 与 Svelte 页面验收

这两份可选页面使用项目的 [WebPage](../src/web/java/dev/flywheelui/web/WebPage.java)、LinkeDOM、时间轴与 Taffy。每个框架分别编译为一个自带样式和经典脚本的 HTML 文件。页面构建完成后，运行验收只需桌面运行包和 JDK，无需 Node、开发服务器、浏览器或网络。

| 页面源码 | 框架 | 组件与状态 |
| --- | --- | --- |
| [react.jsx](src/react.jsx) | React 与 React DOM 19.3.1 | [`createRoot` 与 `unmount`](https://react.dev/reference/react-dom/client/createRoot)，[`useSyncExternalStore`](https://react.dev/reference/react/useSyncExternalStore) 连接同一个计数器 |
| [svelte.js](src/svelte.js) 与 [Counter.svelte](src/Counter.svelte) | Svelte 5.63.1 | 编译真实的 `.svelte` 组件，使用 [`mount/unmount`](https://svelte.dev/docs/svelte/imperative-component-api) 和 [`writable`](https://svelte.dev/docs/svelte/svelte-store#writable) |

## 构建与运行

在 `standalone/webui` 目录使用 Windows x64、JDK 25、Node 24 和 pnpm 11.25.0。首次准备依赖时需要访问工程的 Gradle、Maven 和 npm 源。安装时使用 [锁文件](pnpm-lock.yaml) 并关闭包安装脚本。探针独立于游戏和桌面发行包，常规构建不会运行 pnpm。

~~~powershell
.\gradlew.bat --max-workers=2 desktopBundle
Set-Location frameworks
pnpm install --frozen-lockfile --ignore-scripts
pnpm run build
.\run.ps1
.\run.ps1 -Gl
~~~

之后在 `frameworks` 目录可用 `pnpm install --offline --frozen-lockfile --ignore-scripts` 从本地缓存恢复依赖。已有两个 HTML 时可直接执行 [run.ps1](run.ps1)。脚本优先使用 `JAVA_HOME`，也接受 `-JavaHome` 指定 JDK 目录。修改 WebPage 或运行时 JS 后要先重建 `desktopBundle`，修改页面后要重新执行 `pnpm run build`。

[build.mjs](build.mjs) 使用 Vite 8.4.6 与 Svelte 插件 7.4.0，生成 `build/react/index.html` 和 `build/svelte/index.html`。Vite [生成依赖许可说明](https://vite.dev/config/build-options#build-license)，每个页面对应的 `LICENSES.md` 位于同一输出目录。随源码保留 [React、React DOM 与 scheduler 许可](licenses/react.md) 和 [Svelte 许可](licenses/svelte.md)。复制或分发生成页面时请同时保留对应许可。`build/` 和 `node_modules/` 均不入库。

## 检查内容

[FrameworkProbe.java](FrameworkProbe.java) 直接使用 `../build/desktop/lib/*`，分别为两个 HTML 创建互相独立的 WebPage。默认路径只走 CPU 准备阶段。`-Gl` 还需要可用的图形会话，在隐藏窗口绘制并回读背景和提示条像素，向每个输出目录写入 `mounted.png`、`open.png`、`narrow.png` 和 `remounted.png`。

1. 挂载后计数为 0，确认状态对象与订阅处于活动状态。React 记录订阅回调数量，Svelte 记录从首个订阅到最后退订的活动期。
2. 按实际布局取得嵌套标签的坐标，通过 `WebPage.mouse` 按下和释放。框架事件应从 `#label` 到达 `#anchor`。每次点击只允许一条 `aicSend` 消息，按钮节点与状态对象保持同一引用。
3. 在动画帧里读取按钮的 `getBoundingClientRect()`，由框架把测量值写回固定定位提示条。视口宽度由 960 改为 640 后，按钮左边缘应从 324 移到 164。提示条保持 312px 宽，并位于按钮下方 8px。
4. 计数达到 2 时卸载，检查根节点清空、订阅停止、旧按钮不再发送事件。宿主通过 `WebPage.present` 和 `window.aicRender` 将原状态更新到 3，再次挂载要看到新按钮和保留的值。
5. 第三次鼠标点击达到 4，确认按钮保有焦点。按下 Enter 后只触发一次操作，计数达到 5。第二次卸载再次检查清理和焦点释放。

以上范围限于这两个客户端组件。未覆盖服务端渲染与水合、路由、网络请求、浏览器插件、React 并发压力或其余组件库。
