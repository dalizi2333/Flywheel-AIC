# Motion Lab

[MotionLab.vue](src/MotionLab.vue) 是一个可以直接运行的 Vue 单文件组件。图中的圆点沿平滑曲线移动，右侧控件可以选时长、打开循环和开始或停止播放。窗口宽度低于 681 个逻辑像素时收起预览区，时长菜单随锚点移动。

## 运行

在 `standalone/webui` 使用 JDK 25 和 Windows 图形会话。

~~~powershell
.\gradlew.bat desktopDemo --args="--responsive src/desktop/MotionLab.html"
.\gradlew.bat --offline componentProbe componentProbe33
~~~

解压桌面包后也可双击 `MotionLab.cmd`。已编译的 [MotionLab.html](../src/desktop/MotionLab.html) 和[依赖许可](../src/desktop/MotionLab-NOTICES.txt) 一起随包提供。普通运行和 Gradle 测试不需要安装 Node。

## 菜单与交互成本

- 时长按钮支持鼠标和键盘。上下键打开选项并移动焦点，Home 与 End 跳到首尾，Enter 确认，Esc 收起并把焦点还给按钮。点击外部或按 Tab 也会关闭菜单。
- 这里有三个固定选项。挂载时在隐藏状态量好浮层，控件大小或窗口变化后用 Floating UI 更新位置。关闭时通过 `visibility`、`pointer-events`、`inert` 和 `aria-hidden` 隔离鼠标与焦点。展开时移除布尔属性 `inert`，不能把它保留为字符串 `false`。
- 时长文本保留最长标签的空间，边框保持 2 个逻辑像素。切换选项不改变布局尺寸。选项和图表按各自依赖使用 Vue 的 `v-memo`。这套实现会提前执行定位和文字测量，适用于这个小型菜单。大型列表仍需权衡首次挂载与常驻节点数。

## 开发和导出

使用 Node 24 和 pnpm 11.25.0。首次准备包缓存时需要网络。在 `standalone/webui/components` 运行以下命令。

~~~powershell
pnpm install --frozen-lockfile --ignore-scripts
pnpm run build
Set-Location ..
.\gradlew.bat componentProbe --args="components/dist/index.html"
~~~

生产构建先通过 `vue-tsc --noEmit`，再交给 Vite 和 Vue 插件。Tailwind 从源码提取使用到的类，生成主题与工具样式。预检样式由本页面显式设置。构建插件把脚本输出为 IIFE，把 CSS 与脚本放入同一份 HTML，Vue 由宿主统一提供。新增依赖时检查是否引入分包、网络字体、Worker、动态加载或额外授权文件。更新已分发样例时在组件目录运行以下命令。

~~~powershell
pnpm install --offline --frozen-lockfile --ignore-scripts
pnpm run export
pnpm run verify
git diff -- ../src/desktop/MotionLab.html ../src/desktop/MotionLab-NOTICES.txt
~~~

## 验收路径

- [Headless UI](https://headlessui.com/v1/vue/switch) 的真实 Switch 组件维护开关语义，通过 `aria-checked` 和模型状态交叉检查。CSS transition 在第 90 毫秒产生中间位置，结束时滑块移动 20 像素。
- [Floating UI](https://floating-ui.com/docs/computePosition) 从 DOM 引用读取锚点和浮层，用 `offset`、`flip` 与 `shift` 中间件计算位置。测试先打开，再改变窗口尺寸并重新定位，最后选择 400 ms。
- `requestAnimationFrame` 以宿主时钟驱动 Vue 响应式状态。400 ms 单次播放检查起点、中点、终点和中点颜色。关闭循环后，最后一帧既没有待绘内容，也没有下一次定时唤醒。
- [ComponentProbe](../src/probe/java/ComponentProbe.java) 通过真实坐标输入和 GL 读回验证 960 × 540、740 × 510 和 540 × 540。4.3 与 3.3 的 PNG 分别在 `build/reports/components/` 和 `build/reports/components33/`。测试元素定位与渲染，不代表这两个组件库的全部组件已经通过。

脚本发送的 `duration:400`、`repeat:true`、`play`、`stop` 和 `finished` 仅供示例宿主读取。Stage 和 NeoForge 使用独立的测试入口，保留原有业务动作约束。
