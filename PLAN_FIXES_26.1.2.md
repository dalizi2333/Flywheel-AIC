# Flywheel 26.1.2 功能缺失修复与委托边界计划

> 生成背景：对照 MIGRATION_26.1.2.md 原始设计审计代码落地状态，并经 MC 26.1.2/NeoForge 源码三视角调研（简洁/性能/最小改动）核实委托可行性后产出。本文件是实施计划，状态随代码落地更新。
> 计划日期：2026-08-02

## 调研总结论（委托可行性依据）

MC 26.1.2 的 blaze3d 是一套完整的声明式 GPU 抽象（GpuDevice/CommandEncoder/RenderPass/RenderPipeline/FrameGraph），但有三堵硬墙：**①TextureFormat 仅 6 种（无 RGBA32UI/R32F/RGBA16F）、②无 SSBO/compute/indirect、③MAX_VERTEX_BUFFERS=1 无 divisor**。Flywheel 的性能优势（indirect culling、SSBO 实例数据、深度金字塔、OIT）恰在这三墙之后。

| 分类 | 项 |
|---|---|
| **完全委托不了**（MC 零等价物，必须自研） | GLSL 生成 DSL、`#include` 体系+循环检测+错误 span（C7）、Indirect 全家桶（D1）、divisor VAO（D2）、Plan/TaskExecutor 多线程（D5）、C12 多线程调度 |
| **部分委托**（格式墙/能力边界） | C9（drawIndexed 可委托，实例数据 buffer 自研创建）、C4（普通 buffer 可，SSBO 不可）、C5（普通纹理可，R32F/RGBA16F 不可） |
| **能委托**（受依赖链约束） | C3/C13/C8/C6（依赖链：C3/C6 → C9 → C4+C8 → C13） |

## 修复范围（本轮）

只修**影响 Create 渲染功能/正确性**的缺失项；C 组 GPU 委托（实现换底、API 不变、不影响 Create 调用）按依赖链延后。

## 落地状态（2026-08-02 更新）

| # | 项 | 状态 | 提交 |
|---|---|---|---|
| 1 | C14 LevelUniforms 光照 bug | ✅ 已完成 | a1b80078 |
| 2 | A7 实体渲染拦截 + 生命周期重挂 | ✅ 已完成 | 7b372be6 |
| 3 | B1 ModelUtil 材质映射重写 | ✅ 已完成 | dc5b77ef |
| 4 | D2 divisor VAO 评估 | ✅ 已完成（确认死代码并删除） | 827fcc49 |

验证：`:common:test` 全绿；`:neoforge:runTest` + `:neoforge:runTestCompat` 双审计通过（Sodium/Iris 同载，indirect backend 激活）；`:common:japicmpApi` 无新增不兼容（0/14 基线不变）。

### 1. C14 LevelUniforms 光照 bug（必修，最高优先级）✅ 已完成

**问题**：`common/src/backend/java/dev/engine_room/flywheel/backend/engine/uniform/LevelUniforms.java` L19-20 `LIGHT0_DIRECTION`/`LIGHT1_DIRECTION` 声明为 `new Vector3f()` 零向量，全仓库无赋值点，L40-41 直接写入 UBO → 光源方向恒零，漫反射光照失效。GlStateManagerMixin（L32 TODO）证实断链（1.21.1 的 `setupLevelDiffuseLighting` 数据源在 26.1.2 已删）。

**修复**（常量复制，~15 行，零风险）：
- 参考 MC `com/mojang/blaze3d/platform/Lighting.java` L19-22 的 `DIFFUSE_LIGHT_0/1` 与 `NETHER_DIFFUSE_LIGHT_0/1` 常量（private，故复制值；与 1.21.1 相同值）
- 在 `LevelUniforms.update()` 写入前，按 `cardinalLightType()`（L64 已算）分支赋值：`Type.NETHER` 用 Nether 变体常量，其余用 `DIFFUSE_LIGHT_0/1`
- 不"委托 Lighting UBO"：Flywheel 是裸 GL 路径（非 RenderPass），读 `getShaderLights()` 的 GpuBufferSlice 是 GPU 侧反读更重；常量复制最简且零风险

### 2. A7 实体渲染拦截 + 渲染生命周期重挂（功能缺失，Create 需要）✅ 已完成

**问题**（两层断链，均已源码坐实）：
- [LevelRendererMixin.java](common/src/main/java/dev/engine_room/flywheel/impl/mixin/LevelRendererMixin.java) L83-85 TODO：renderEntity 已重构为 submitEntities，实体跳过渲染拦截未迁移（Create 需要此功能让某些实体由 Flywheel 渲染而阻止 MC 原生渲染）
- 更底层断链：`RenderDispatcher.afterEntities/beforeCrumbling` 自 1.21.1 popPush 锚点（"blockentities"/"destroyProgress"）消失后**无任何调用方**（全仓 grep 仅定义处），`VisualizationManagerImpl.render(ctx)`（L274）永不被调——**引擎当前每帧不执行渲染**，重挂生命周期是实体跳过之外的隐性前置

**调研结论**（MC 26.1.2 + NeoForge 26.1.2.53-beta 源码实证，2026-08-02，无不确定项）：

- **管线三段式**：`extractLevel`（CPU 提状态，GameRenderer L421 调用）→ `renderLevel` 建 FrameGraph（L502 `fireFrameGraphSetup`）→ `frame.execute` 统一调度（L552）。`targets.main = frame.importExternal("main", mc.getMainRenderTarget())`（LevelRenderer L485）——主目标即 MC 主帧缓冲本体，Flywheel 引擎自绑 FBO（OitFramebuffer 裸 `_glBindFramebuffer`）目标正确
- **SubmitNodeStorage 无实体级拦截能力**：per-order 节点仓库（`Int2ObjectAVLTreeMap<SubmitNodeCollection>`）；`submitEntities`（LevelRenderer L903-916）只迭代 `entityRenderStates`；`EntityRenderState` 无 Entity 回指（NeoForge `BaseRenderState` 仅 `setRenderData(ContextKey)` 扩展 map）→ submit/存储层无法按 `skipVanillaRender(entity)` 谓词过滤，**唯一干净锚点在 extract 阶段**，与 MIGRATION_26.1.2.md L63 一致
- **1.21.1 锚点等价映射（考古实证）**：popPush "blockentities"（1.21.1 LevelRenderer L1033，实体 opaque 批次已 flush、BE 未渲染——L1028-1031 endBatch entitySolid/Cutout 等实证）→ **`RenderLevelStageEvent.AfterOpaqueFeatures`**（26.1.2 main pass L709，renderSolidFeatures+endBatch 后、translucent features 前）；popPush "destroyProgress"（1.21.1 L1111）→ 同点调用（原版 crumbling 几何体在 feature 渲染期写入 crumblingBufferSource（BlockFeatureRenderer L64/144-150），实际绘制 flush 在 L727 `crumblingBufferSource.endBatch()`——AfterOpaqueFeatures 时尚未绘制，"before"语义保留；原版贴花作用于静态区块网格、Flywheel crumbling 作用于实例化 visual，几何体不相交，深度测试下无绘制顺序敏感）
- **NeoForge 钩子取舍**：`SubmitCustomGeometryEvent`（L704）是 `CustomGeometryRenderer.render(Pose, VertexConsumer)` 顶点流接口，接不了裸 GL 引擎——弃用；`ExtractLevelRenderStateEvent`（L621）只给 entityRenderStates（无 Entity 回指）——弃用于实体跳过；`FrameGraphSetupEvent` 无需加自定义 pass——不用
- **兼容性**：Sodium 全仓无 extractVisibleEntities/submitEntities/entitiesForRendering 引用，零冲突（mixin priority 1001 保持）；Iris 包装 main pass（`lambda$addMainPass$1`）但 stage 事件在 pass 执行内照常发布，运行时双审计 + runClient 验证；MixinExtras 由 NeoForge universal jar JiJ 内嵌、common 已 compileOnly 0.4.1——`@ModifyExpressionValue` 可用；**不注入 main pass lambda**（AGENTS.md lambda 序号漂移教训）

**修复**（三部分，确定性方案）：

1. **实体跳过拦截**（LevelRendererMixin 新增唯一注入点，`require = 0`）：`@ModifyExpressionValue(method = "extractVisibleEntities", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/multiplayer/ClientLevel;entitiesForRendering()Ljava/lang/Iterable;"))`，返回惰性 Iterator 过滤包装（不引 Guava），谓词与 1.21.1 逐字相同：`VisualizationManager.supportsVisualization(entity.level()) && VisualizationHelper.skipVanillaRender(entity)`。被过滤实体不产生 EntityRenderState → 模型/影子/名牌/火焰全不画且不计入 haveGlowingEntities，与 1.21.1 cancel renderEntity 语义一致
2. **生命周期重挂**（无新注入点，纯 NeoForge 事件）：
   - 新增 duck 接口 `common/src/main/java/dev/engine_room/flywheel/impl/LevelRendererDuck.java`（实现路径：初版放 impl/mixin 包被 Mixin 定义包规则拒绝——该包类禁止被外部直接引用，最终落 impl 包）：`flywheel$getRenderContext()` + `flywheel$getDestructionProgress()`；LevelRendererMixin implements，getter 直返既有 `@Unique flywheel$renderContext` / `@Shadow destructionProgress`（纯 Java 方法，无注入点）
   - [FlywheelNeoForge.java](neoforge/src/main/java/dev/engine_room/flywheel/impl/FlywheelNeoForge.java) `registerImplEventListeners` 注册 `RenderLevelStageEvent.AfterOpaqueFeatures` 监听：duck 取 ctx（null 跳过）→ `VisualizationManager.get(ctx.level())`（null 跳过）→ `afterEntities(ctx)` + `beforeCrumbling(ctx, destructionProgress)`
3. **TODO 清理**：删除 LevelRendererMixin L83-85 两条 TODO（锚点消失已确认、功能已落地）

### 3. B1 ModelUtil 材质映射重写 ✅ 已完成

**问题**：`common/src/lib/java/dev/engine_room/flywheel/lib/model/ModelUtil.java` L22 TODO(B组)：26.1.2 区块图层从 RenderType 迁移到 `ChunkSectionLayer`+`RenderPipeline`，材质映射逻辑需重写。

**修复**：按 MIGRATION B1 落地路径，`RenderType`→`ChunkSectionLayer`（SOLID/CUTOUT/TRANSLUCENT）+`RenderPipeline` 映射重写材质提取逻辑；核对 `BakedModelBufferer`/`NeoforgeMeshEmitter` 链路一致性。

### 4. D2 divisor VAO GL3 fallback（评估）✅ 已完成

**问题**：`common/src/backend/java/dev/engine_room/flywheel/backend/gl/array/GlVertexArrayGL3.java` L158/163（`Core` 内部类 `setDivisor`/`setBindingDivisor`）`UnsupportedOperationException("Instanced arrays are not supported")`。

**评估**：确认 Flywheel 实际渲染路径是否用 divisor VAO——调研证实 Flywheel instancing 走 texel buffer（`BufferTextureInstanceComponent`，`setBindingDivisor` 无业务调用方），divisor VAO 可能已是死代码。若确认无调用方，标注为死代码或删除（与 00e8570f 死代码清理一致）；若有调用方，需经 C9 部分委托后的 texel 路径替代。

## C 组委托延后（理由）

- C3/C6 挂 RenderPass，在 C9 前物理上无法落地（半委托死代码风险）
- C9 是 C4+C8+C6+C3 的汇合点，重写面 ≈2000+ 行，OIT 四阶段拆 pass 是最大雷区（依赖 NeoForge NonExhaustiveEnum 扩展，未原型验证）
- 当前自研已适配 26.1.2 且稳定，C 组是"实现换底 API 不变"，不影响 Create 调用
- **前置条件**：C9 原型验证（OIT pass 拆分 + RenderPipeline 实例驻留）通过前，不启动 C 组委托
- **文档同步**：MIGRATION_26.1.2.md C 组状态标注需从"确认"修正为"延后/待 C9 原型"，避免文档与代码事实不符

## 测试影响与放宽授权（2026-08-02 确认）

- **common/src/test 单测系列**（17 测试类，`./gradlew :common:test`）：四个修复项与被测对象（MaterialRenderState/LightLut/DrawManager/LightStorage/ReferenceCounted/CpuArena/TransferList/ScatterList/MaterialEncoder/CommonCrumbling）零交集，不会导致失败，**无需放宽**；每步改完跑 `:common:test` 自检（秒级反馈）
- **runTest/runTestCompat mixin 审计**（CI test job）：仅 A7 涉及一个新注入点（extractVisibleEntities 内 entitiesForRendering 过滤，锚点已源码坐实），仍按约定 `require = 0` 保底——注入失败也不会让 audit 崩，功能正确性留给 runClient 进世界验证；**不动 CI 工作流与 testMod 审计逻辑本身**
- **japicmp API 棘轮**（CI build job）：四项修复均不改 api 包签名，不影响白名单，棘轮原样保留

## 实施顺序与依赖

1. **C14 光照 bug**（独立，立即，~15 行）
2. **D2 divisor VAO 评估**（独立，调研确认死代码与否）
3. **B1 ModelUtil 材质映射**（独立，需理解 ChunkSectionLayer 链路）
4. **A7 实体渲染拦截 + 生命周期重挂**（SubmitNodeStorage 调研已完成、锚点坐实，按第 2 节确定性方案落地；独立于 1-3）

每步独立提交（AGENTS.md 工作流规则：迁移/改动按模块分批，每步独立提交）；改动渲染路径或 mixin 后必须跑 `:neoforge:runTest` + `:neoforge:runTestCompat` 双审计。

## 风险与缓解

- **C14 常量选择**：Nether 变体与 `cardinalLightType` 分支错配会导致下界光照异常——修复后双审计 + 进世界验证下界光照
- **A7 事件点渲染时序**：拦截锚点已坐实（extract 阶段过滤 + AfterOpaqueFeatures 事件），剩余风险仅为 Iris 包装 main pass 下的 GL 状态交互与引擎在事件点渲染的实际表现——双审计 + runClient 进世界（含 Sodium/Iris 同载）验证
- **B1 映射语义漂移**：ChunkSectionLayer 三层（SOLID/CUTOUT/TRANSLUCENT）与 RenderType 多类型非一一对应——对照 MC `renderer.rendertype` 与 Create 实际使用的图层，避免材质错配
- **委托延后的文档同步**：MIGRATION_26.1.2.md C 组状态标注需从"确认"修正为"延后/待 C9 原型"

## Rejected Alternatives

- **C9 Instancing 整体委托 RenderPass（旧记忆结论）**：被 C9 格式墙（TextureFormat 无 RGBA32UI）推翻——实例数据 buffer 必须自研创建，只能"部分委托"（绘制调用），非整体；且 OIT 拆分未原型验证，连锁回归面最大
- **C 组全部委托（简洁视角）**：忽略依赖链（C3/C6 挂 RenderPass）与 C9 风险，会写出半委托死代码
- **只修 C14 其余全延后（最小改动视角）**：漏掉 A7 实体渲染拦截（Create 实际功能缺失），不满足"API/Lib 全通给 Create 调用"的目标
- **委托 Lighting UBO（C14）**：Flywheel 是裸 GL 路径，读 GPU 侧 GpuBufferSlice 反读更重，常量复制更简且零风险
- **A7 实体跳过走 submit/存储层或 NeoForge 声明式钩子**：`EntityRenderState` 无 Entity 回指，submitEntities/SubmitNodeStorage/`ExtractLevelRenderStateEvent` 均无法按 `skipVanillaRender(entity)` 谓词过滤；`SubmitCustomGeometryEvent` 是 VertexConsumer 顶点流接口接不了裸 GL 引擎——extract 阶段过滤 `entitiesForRendering()` 是唯一干净锚点
- **A7 注入 main pass lambda（`lambda$addMainPass$1`）重挂生命周期**：AGENTS.md 警示的 lambda 序号漂移雷区；NeoForge stage 事件是稳定 API 且语义与 1.21.1 锚点精确对应
