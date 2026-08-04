# C12 EngineImpl 渲染调度 FrameGraph pass 化 + 性能优化

分支：`26.1.2/c12-frame-graph`（从 `26.1.2/dev-aic` 切出，含 R5B 合并 + issue 链接改动）
状态来源：PLAN_FIXES_26.1.2.md L12/L90-108/L194/L237 + MIGRATION_26.1.2.md C12/L121 + D5/L133

## 一、目标与结论

**目标**：把 Flywheel 引擎的 instancing 渲染从"AfterOpaqueFeatures 事件回调里自建旁路 RenderPass"迁入 MC 26.1.2 原生 **FrameGraph 真实节点**（`FrameGraphSetupEvent` + `builder.addPass`），实现调度规范化（依赖排序 + 资源句柄 + 统一生命周期），并配套性能优化。

**关键认知（调研坐实，先对齐）**：
1. **性能劣化根因与 FrameGraph 无关**：第 11 节劣化是实例 texel 字节解码（RED8I 每实例 76 字节 = 76 次 fetch + 19 次位组装，vs 1.21.1 RGBA32UI 5 次）。
2. **TextureFormat 硬墙不可破**：枚举仅 6 种（RGBA8/RED8/RED8I/DEPTH32/DEPTH24_STENCIL8/DEPTH32_STENCIL8），NeoForge 只加了 depth 格式，**无 RGBA32UI/RGBA16I/RED32I**。RenderPipeline 声明式 TEXEL_BUFFER 无法用更宽格式 → **texel 解码性能在 RenderPipeline 路径下无法通过换格式解决**。
3. 因此 C12 的**性能收益**来自：①调度规范化带来的资源复用/减少每帧重建；②上传时机优化（局部更新、避免重复 flush）；③为后续（自建 TBO 绕过声明格式 / 等官方扩展）铺路。**不承诺解决第 11 节 texel 解码主因**——这是诚实边界。

## 二、现状分析

**调用链**（已调研确认）：
- `onStartLevelRender`（renderLevel HEAD 注入，[LevelRendererMixin.java](common/src/main/java/dev/engine_room/flywheel/impl/mixin/LevelRendererMixin.java) L60-75）→ 创建 `RenderContextImpl` → `renderDispatcher().onStartLevelRender(ctx)` → `beginFrame`（异步 framePlan，taskExecutor）
- `afterEntities`（[FlywheelNeoForge.java](neoforge/src/main/java/dev/engine_room/flywheel/impl/FlywheelNeoForge.java) L110-122，AfterOpaqueFeatures 事件）→ `render` → `syncUntil(frameFlag)` → `engine.render` → `drawManager.render`（**上传+绘制一把梭**）

**根本问题**：[InstancedDrawManager.render](common/src/backend/java/dev/engine_room/flywheel/backend/engine/instancing/InstancedDrawManager.java) L88-183 自己 `createCommandEncoder()` + 手选 target + 自建 RenderPass（L163-183），**绕过 FrameGraph**——不参与依赖排序/资源生命周期/异步调度。

**FrameGraph 接入点**（调研确认）：
- `FrameGraphSetupEvent`（[NeoForge 源码](neoforge src) 全名 `net.neoforged.neoforge.client.event.FrameGraphSetupEvent`）：在 renderLevel L502 `fireFrameGraphSetup` 触发，携带 `getFrameGrapBuilder()`/`getTargetBundle()`/`getCameraState()`/`getModelViewMatrix()`/`getDeltaTracker()`
- `LevelTargetBundle.main` 是 `ResourceHandle<RenderTarget>`，`pass.readsAndWrites(targets.main)` 必须赋回 `targets.main`（别名机制）
- `CommandEncoder` 在 RenderPass 内拒绝 `writeToBuffer/mapBuffer` → 上传必须在 executes 外

## 三、方案（调度规范化 + 性能）

### 1. 上传提前到 FrameGraphSetupEvent 回调（用户已选）

`FrameGraphSetupEvent` 在 renderLevel L502（HEAD 注入 L61 之后）触发，此时 `flywheel$renderContext` 已由 duck 可取。回调内（渲染线程，frame.execute 前）：
1. 经 `LevelRendererDuck` 取 `flywheel$renderContext`（null 跳过）
2. `VisualizationManager.get(ctx.level())` 取 manager（null 跳过）
3. `taskExecutor.syncUntil(frameFlag::isRaised)` 等异步 framePlan 完成（与当前 afterEntities 行为等价，但时机更早——提前准备）
4. `engine.beginFrameUpload()`（新增）：`Uniforms.update` + `environmentStorage.flush` + `drawManager.upload(lightStorage, environmentStorage)`（把 `InstancedDrawManager.render` 拆成 upload + draw 两段，upload 含 updateBuffer/meshPool.flush/light.flush/materialBlocks/Uniforms.uploadAll）
5. `builder.addPass("flywheel_instancing")` + `targets.main = pass.readsAndWrites(targets.main)` + `pass.executes(绘制)`

### 2. 绘制进 FrameGraph pass executes

`pass.executes(() -> { ... })` 内：`RenderSystem.getDevice().createCommandEncoder()` → `createRenderPass(target.getColorTextureView(), target.getDepthTextureView())` → `bindDefaultUniforms` + `Uniforms.bindToPass` + `setVertexBuffer/setIndexBuffer` + 循环 `submitDraw`。

**拆分 `InstancedDrawManager.render` 为两段**：
- `upload(lightStorage, environmentStorage)`：现有的 L132-152（上传部分）
- `draw()`：现有的 L153-183（绘制部分，RenderPass 内），复用一个 `draw(GpuBufferSlice[] materialSlices, GpuBufferSlice[] uboSlices)` 方法，由 pass executes 调用

### 3. 移除 AfterOpaqueFeatures 的 afterEntities（绘制已迁入）

`FlywheelNeoForge` 的 AfterOpaqueFeatures 监听：**去掉 afterEntities 调用**，**保留 beforeCrumbling**（crumbling 未委托，C10 范围，仍走事件回调）。

### 4. 保留 beginFrame 异步调度（D5 纯自研不动）

`onStartLevelRender`（HEAD 注入）+ beginFrame + framePlan 异步执行**完全保留**。FrameGraph 只承载最终 GL 绘制（渲染线程同步），数据准备仍走自研 Plan/TaskExecutor。**不把调度坍缩成单线程同步 FrameGraph**。

### 5. 性能优化（诚实边界内）

- **上传时机**：FrameGraphSetupEvent 提前到 frame.execute 前，meshPool.flush 只在 mesh 变化时做（当前每帧 flush，需确认是否可条件化）
- **避免重复遍历**：draw 排序/分类在 upload 时完成，draw() 只遍历提交
- **texel 解码**：暂不解决（TextureFormat 硬墙），记录为后续/官方扩展的预留点

### 6. 崩溃/回退语义

`EngineImpl.render()` 的 try/fallback（`triggerFallback`）保留：上传在回调内、绘制在 executes 内，各自 try/catch + `triggerFallback`。

## 四、涉及文件

| 文件 | 改动 |
|---|---|
| [InstancedDrawManager.java](common/src/backend/java/dev/engine_room/flywheel/backend/engine/instancing/InstancedDrawManager.java) | `render()` 拆成 `upload()` + `draw()`；新增 `draw(materialSlices, uboSlices)` |
| [EngineImpl.java](common/src/backend/java/dev/engine_room/flywheel/backend/engine/EngineImpl.java) | `render()` 拆分；新增 `beginFrameUpload(RenderContext)` 供回调调用；`draw()` 供 pass executes 调用 |
| [FlywheelNeoForge.java](neoforge/src/main/java/dev/engine_room/flywheel/impl/FlywheelNeoForge.java) | 注册 `FrameGraphSetupEvent` 监听（上传+addPass）；AfterOpaqueFeatures 去掉 afterEntities |
| [LevelRendererMixin.java](common/src/main/java/dev/engine_room/flywheel/impl/mixin/LevelRendererMixin.java) | 无需改（HEAD 注入 + duck 已就绪） |

## 五、实施步骤

1. 拆 `InstancedDrawManager.render` → `upload` + `draw`（先纯重构，行为不变，跑通）
2. `EngineImpl` 拆 `render` → `beginFrameUpload` + `draw`
3. `FlywheelNeoForge` 注册 `FrameGraphSetupEvent`：上传 + addPass + executes 绘制
4. AfterOpaqueFeatures 去掉 afterEntities
5. 验证：`:common:test` + 双审计 + runClient 进世界齿轮渲染

## 六、验证

- `./gradlew :common:test` 全绿
- `./gradlew :neoforge:runTest` + `:neoforge:runTestCompat` 双审计（Sodium/Iris 同载）
- `./gradlew :common:japicmpApi` 0/14 无新增
- runClient 进世界：齿轮渲染正常、`/flywheel backend` 显示 instancing、日志无 fallback

## 七、风险与诚实边界

- **texel 解码性能劣化不解决**（TextureFormat 硬墙），记录为后续/官方扩展点
- 上传/绘制拆分期间若崩溃，经 `triggerFallback` 回退 OFF，不影响其他功能
- FrameGraph 时序：上传在 renderLevel L502 回调（frame.execute 前）做，需验证 syncUntil 在此处不阻塞过度（当前 afterEntities 同样阻塞，时机更早更优）
- 与 Sodium/Iris 兼容：FrameGraph pass 是 MC 原生机制，Sodium/Iris 不拦截 builder.addPass，风险低；runTestCompat 验证

---

## 八、当前状态与劣化决策（2026-08-04 落地记录）

### 已落地（提交 `30b78668`，C12 分支）+ 等价性回退（分支 26.1.2/c12-eq-revert，2026-08-04）

C12 分支原始落地（`30b78668`）：

- **DrawManager**：`render` 拆为 `flushInitializations()`（protected）+ 抽象 `upload(LightStorage, EnvironmentStorage)` + `draw(RenderTarget)`
- **InstancedDrawManager**：`upload` 上传实例/光照/材质数据并暂存 `materialSlices`/`uboSlices`；`draw(target)` 在 FrameGraph/事件内绘制
- **EngineImpl**：`render` 拆为 `beginFrameUpload(context)` + `draw(target)`；`render` 保留为兼容委托入口
- **VisualizationManagerImpl**：新增 `beginFrameUpload/draw`；RenderDispatcher 兼容路径仍可同步上传+绘制
- **FlywheelNeoForge**：`FrameGraphSetupEvent` 做上传（frame.execute 前）；`AfterOpaqueFeatures` 做 `draw` + `beforeCrumbling`

c12-eq-revert 等价性回退（评审发现：afterEntities 调用被绕过致第三方 Engine 静默 no-op、绘制目标硬编码 main 丢 `useShaderTransparency` 分支、默认路径残留字段暂存+二次 createCommandEncoder 开销）：

- **FlywheelNeoForge**：`AfterOpaqueFeatures` 恢复基线入口 `afterEntities` + `beforeCrumbling`
- **VisualizationManagerImpl**：`render` 恢复无条件 `engine.render(context)` 多态分发；`draw(RenderTarget)` 删除（零调用方）；`beginFrameUpload` 保留（FRAME_START 专用）
- **EngineImpl**：`render` 按 `uploadTiming` 分流——AFTER_OPAQUE（默认）恢复基线单块融合路径（Uniforms.update + flush + `DrawManager.render` 单 encoder 无暂存）；FRAME_START 仅 `drawManager.draw(renderTargetForFrame())` 不重传
- **DrawManager**：恢复 `render` 具体方法（= flushInitializations）；新增 `renderTargetForFrame()` 静态助手（transparency 目标选择，null 回退 main）
- **InstancedDrawManager**：恢复 `render` 融合路径（单 encoder 上传+绘制）；`upload`/`draw` 保留（FRAME_START）

### 时序结论（关键发现，已坐实）

**`FrameGraphSetupEvent` 天然在 clear pass 与 main pass 之前触发**（renderLevel L502 < L505 clear < L524 main）。因此：
- 若用独立 `builder.addPass("flywheel_instancing")` 注册绘制 pass，它会排在 clear 之前执行，
  绘制内容被 clear 清掉、再被 main 覆盖 → **齿轮不显示**（实测：pass executes 大量打印但画面无齿轮）。
- **无法在 FrameGraphSetupEvent 内让 pass 排在 main pass 之后**（main pass 尚未注册，无法引用依赖）。
- 结论：以"绘制在 opaque 之上"为语义的 Flywheel 渲染，**不能用 FrameGraphSetupEvent 的独立 pass 表达绘制时序**。
  当前实现改为"上传提前到 FrameGraphSetupEvent + 绘制回 `AfterOpaqueFeatures`（main pass 内 opaque 后）"。

### 劣化数据（用户实测，2026-08-04）

| 基线 | fps（测试场景） |
|---|---|
| dev-aic 主线（含 R5B，不含 C12） | **1200 / 680** |
| C12 分支（上传提前 + 绘制分离） | **1150 / 650** |

C12 存在约 4% 劣化，主因是**上传提前占据渲染线程 setup 阶段**（frame.execute 前渲染线程本就在做 chunk 提交等，上传无并行收益，反而拖慢），叠加上传/绘制拆分引入的字段暂存与二次 createCommandEncoder 开销。**功能正确、无报错**（齿轮显示、visualCount 14+、fps 1100+）。

> 2026-08-04（c12-eq-revert）：默认 AFTER_OPAQUE 已恢复基线融合路径（单 encoder、无字段暂存），拆分叠加开销归零；用户实测仍有劣化（未完全回到 1200/680 基线），`uploadTiming` 保留为配置项合入主线（AFTER_OPAQUE 默认 / FRAME_START 可选）。

### 决策：取消 texel 解码攻坚（2026-08-04 调研后推翻）

- **放弃攻坚 texel 解码**。调研坐实：唯一可行路径是**自建 TBO 绕过 RenderPipeline 声明**，但要求：
  1. 恢复 R6 已删的 `GlBufferAccessor` mixin（拿 GpuBuffer 底层 GL handle，`glTexBuffer` 需要）；
  2. 从 `FlwPipelines` 移除 TEXEL_BUFFER 声明（否则 `GlCommandEncoder.trySetup` 每帧用 `RED8I` 覆盖自建 TBO）；
  3. 实例数据绑定退回裸 GL（与 OIT 一致），失去 RenderPipeline 的声明式状态管理；
  4. 与 Sodium/Iris 兼容风险。
  → **与"尽量委托 MC 原生"原则相悖**，代价大，取消。
- **接受现状**：实例 texel buffer 保持 `RED8I`（76 字节 = 76 次 fetch + 19 次位组装），不再追求恢复 1.21.1 的 RGBA32UI 性能。
- **C12 现状重定**：本 C12 的"上传/绘制分离"做成可选配置项 `uploadTiming`（`AFTER_OPAQUE` 默认 / `FRAME_START` 可选），默认 `AFTER_OPAQUE` 避开 4% 劣化，合入主线。调度规范化的"上传提前"能力保留为可选，不默认开启。
- **可回退点**：若日后要恢复 C12 完整上下文，可从本分支 `30b78668` 恢复（上传/绘制分离 + FrameGraph 时序结论 + 劣化数据）。