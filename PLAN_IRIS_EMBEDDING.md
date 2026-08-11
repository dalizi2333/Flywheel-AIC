# Colorwheel 式 Iris 嵌入点支持（Flywheel-AIC 内置）

本计划为第二个 alpha 版的更新内容（PLAN_FIXES_26.1.2.md 随第一个 alpha 完结归档）。

## 目标与范围

- **首发（P1）**：Iris + mellow/Steadfast 激活时，Flywheel 不透明+透明内容经嵌入点 instancing 渲染，效果与 shaderpack 匹配（透明走 clrwl_gbuffers_translucent 或 fallback gbuffers_water）
- **P2**：shadow pass 支持（Steadfast clrwl_shadow / mellow clrwl_shadow 已存在）
- **P3（后续）**：OIT-EMBEDDED（enableOit=true + OitBackend=EMBEDDED 时启用，复用 AIC 的 McGuire 2018 shader 资产，缓冲写 pack colortex0）
- **不做**：fallback-mode 合成源、Colorwheel 的告警聊天 UI、Steadfast 代码/shader 复制（GPLv3，仅运行时兼容）

## 已确认的关键约束（调研结论）

1. **IrisApi.assignPipeline 不适用**：Iris 拦截 RenderPipeline 编译替换为原版顶点格式程序，Flywheel 实例格式无法消费 → 必须自编译裸 GL 程序（Colorwheel 路线，iris-git `MixinShaderManager_Overrides` L53-75 验证）
2. **backend sourceSet 看不到 main**（common/build.gradle.kts L48 compileClasspath 仅 api+lib）→ Iris 能力必须经桥接接口暴露
3. **顶点布局不兼容**：Flywheel InternalVertex（overlay@3，6 项）vs 嵌入点 Iris terrain 扩展布局（10 项：+entity/midTexCoord/tangent/midBlock，overlay 尾置）→ 需独立 IrisMeshPool
4. **mellow 无 clrwl_gbuffers_translucent**：靠 program 的 base/fallback 链（→gbuffers_water）
5. **Iris mixin 需条件加载**：runTest 无 Iris 环境，Iris 类不在 classpath
6. Iris 依赖坐标已有：`maven.modrinth:YL57xq9U:BO8hxvMR`（common compileOnly + neoforge compatMain 运行时），编译期与 runTestCompat 运行期同一 jar
7. mixin 锚点已在 iris-git 26.1 验证存在：`NeoLambdas.NEO_RENDER_MAIN_PASS = "lambda$addMainPass$1"`、`ShadowRenderer` 的 `"build blockentities"`（L574）/`"translucent terrain"`（L592）

## 分支与提交策略（AGENTS.md 工作流）

- 单一分支 `26.1.2/iris-embed`，按 P1/P2 分阶段提交，每步独立提交（中文提交信息，说明改动+验证结果）
- 2026-08-11 sync：`26.1.2/iris-embed-sync` 从 iris-embed 切出承接 `26.1.2/dev-aic` 合并（oit-first-place-fix：Q1-Q5 委托路径修复 + VAO zombie 修复 + FlwPipelineKey 缓存键 + 不透明降级契约），iris-embed 本体不动保底；视觉验证通过并经用户确认后 sync 回合 `26.1.2/dev-aic`
- 渲染路径/mixin 改动后必须跑 `:neoforge:runTest` + `:neoforge:runTestCompat` 双审计（无头环境加 `xvfb-run -a`）
- 提交需用户明确批准；合并回 `26.1.2/dev-aic` 需用户确认
- 代码规范：tab 缩进、无通配符导入、导入顺序 `$* | java.** | javax.** | org.** | com.** | *`；参考重写（MIT 的 Colorwheel/mellow 可借鉴，Steadfast 仅运行时兼容）

## P1 实施步骤

### S1 — 配置面与后端注册骨架（行为零变化）

- `common/src/backend/java/dev/engine_room/flywheel/backend/BackendConfig.java`：新增 `enum OitBackend { AUTO, NATIVE, EMBEDDED }` 与 `OitBackend oitBackend()`（默认 AUTO；EMBEDDED 未实现时按 AUTO 语义回退，UI 标注未实现）；`oitEnabled()` 保持总开关语义不变
- `neoforge/src/main/java/dev/engine_room/flywheel/impl/NeoForgeFlwConfig.java`：按 L121-134 既有模式加 `ModConfigSpec.EnumValue<OitBackend> oitBackend`（注释说明：仅 enableOit=true 时生效）
- `common/src/backend/java/dev/engine_room/flywheel/backend/Backends.java`：注册 `flywheel:iris_instancing`（priority 400 < INSTANCING 的 500，supported() 暂恒 false（S8 实装）；INSTANCING/INDIRECT 的 `!isShaderPackInUse()` 门控保留（互斥保证））。priority 取 400 而非 600 的原因：`BackendManagerImpl.defaultBackend()` 取 priority 最高者且不看 supported，若高于 500 会把无 pack 环境的默认后端顶成 iris_instancing（每次选择都回退告警）；两后端 supported 互斥，priority 顺序不影响选择结果
- 验证：`:common:test` + 双审计（确认注册但不选中、无回归）

### S2 — Iris 桥接层（解决 sourceSet 约束）

- 新建 `common/src/backend/java/dev/engine_room/flywheel/backend/iris/IrisEmbedBridge.java`（接口）：能力查询（当前 pack 是否含 clrwl_gbuffers/fallback 模式、取 ProgramSource 文本、colorwheel.properties 只读视图）、gbuffers FBO 创建/销毁/变更信号、pipeline destroy 回调；无 Iris 时 Noop 实现（backend 内）
- 桥实现放 main sourceSet（可见 IrisCompat/Iris 类），经 `FlwLibLink` 同款静态 link 模式注入 backend
- 新建 `common/src/main/resources/flywheel.iris.mixins.json`（独立于 impl/backend mixins.json）+ MixinConfigPlugin：`ModList.get().isLoaded("iris")` 为 false 时 shouldApplyMixin 返回 false；在 `neoforge/src/main/resources/META-INF/neoforge.mods.toml` 登记
- mixin 包 `common/src/main/java/dev/engine_room/flywheel/impl/compat/iris/mixin/`，移植最小集（参考 Colorwheel `mixin/iris/`，require 策略：构造器锚点 require=1，字符串锚点 require=0 保底）：
  - `ProgramSetMixin`：注入构造，经 Iris readProgramSource 读 clrwl_* 源 + fallback 模式判定（无 clrwl_gbuffers → fallback 模式，用 Iris 标准 program 链）
  - `ProgramSourceMixin`：暴露 source 访问（#version/#extension 解析）
  - `ShaderPackSourceNamesMixin`：clrwl_* 文件名加入 Iris include 图白名单
  - `IrisRenderingPipelineMixin`：createSolid/TranslucentGbuffersFramebuffer 访问器 + consumeFramebufferChanged + destroy() HEAD 注入（→ 桥回调清理缓存）
  - `StandardMacrosMixin`：注入 `HAS_COLORWHEEL` define（与 mellow/Steadfast 现有代码兼容，不可改名）
  - `ShaderPackMixin`：解析 colorwheel.properties（首发只解析 OIT 键存 holder，P3 消费）
- 验证：runTest（无 Iris）确认 mixin 未注入且审计通过；runTestCompat（有 Iris 无 pack）确认注入正常

### S3 — 嵌入点契约与顶点布局（✅ 已完成，EmbedProgram 随 S2 提前落地）

- ✅ `common/src/backend/java/dev/engine_room/flywheel/backend/iris/EmbedProgram.java`：11 个 program（6 gbuffers + 5 shadow），**契约字符串 1:1 保留**（`clrwl_gbuffers`/`clrwl_gbuffers_additive`/`clrwl_gbuffers_glint`/`clrwl_gbuffers_lightning`/`clrwl_gbuffers_translucent`/`clrwl_gbuffers_damagedblock` + SHADOW 系列），带 base 链（TRANSLUCENT→GBUFFERS）+ Iris `ProgramId` fallback 链（Terrain/Water/ArmorGlint/DamagedBlock/Shadow）+ afterTranslucent 标志 + `fromTransparency(Transparency, isShadow)`（ORDER_INDEPENDENT 暂并入 TRANSLUCENT；2026-08-11 起改不透明降级 → GBUFFERS/SHADOW）
- ✅ `common/src/backend/java/dev/engine_room/flywheel/backend/iris/IrisVertex.java` + `IrisVertexView.java`：10 项布局 position/color/tex/light/normal + entity(SHORT2)/midTexCoord(FLOAT2)/tangent(BYTE4)/midBlock(BYTE4) + overlay(SHORT2 尾置)；**字段偏移在静态初始化时从 LAYOUT 动态解析**（不手写魔法数）
- ✅ 布局 shader `assets/flywheel/flywheel/internal/iris/vertex_input.vert`（clrwl_vertex* 全局变量名是嵌入点契约，不得改名）
- ✅ `common/src/backend/java/dev/engine_room/flywheel/backend/engine/iris/IrisMeshPool.java`：基于 AIC MeshPool 改造（GpuBuffer 双路径/IndexPool/ReferenceCounted/draw），上传时计算 meshCenter + tangent/midTexCoord（QuadMesh 用 Iris NormalHelper 真算，IrisVertexFormats.TERRAIN 源只 patchMidUVCoords 防退化三角形）
- ✅ 布局契约单测 `common/src/test/.../iris/IrisVertexLayoutTest.java`：STRIDE=56、offset 断言（midTexCoord@36）——**Colorwheel 手写 VertexView 的 midU/midV 偏移（38/40）与 LayoutBuilder 实际结果（36）不符，本实现动态解析规避该 bug**
- ⚠️ attribute location 编号修正：计划原文“(_flw_aPos(0)…_flw_aNormal(5)…_flw_aOverlay(10))”编号自相矛盾（11 个）；实际按 vertex_input.vert 的 in 声明顺序为 0-9（基础 5 项 0-4 + clrwl 扩展 4 项 5-8 + overlay 9）

### S4 — 着色器编译管线（核心技术风险，尽早打通 mellow 单程序编译）（进行中：分两轮）

**关键决策：不用 glsl-transformer（AGPL）**——Colorwheel 的 ClrwlTransformPatcher 依赖 AGPL 的 glsl-transformer 做 AST 变换（变量替换 + main 改名），不可并入 MIT 项目；AIC 改为**文本级 patcher**（IrisShaderPatcher，词边界正则替换，替换表针对嵌入点契约实际用法），单测覆盖 mellow 真实片段。

**已确认的机制事实**：Iris 的 sourceProvider 已做 include 展开 + JCPP 预处理（ShaderPack 构造 L286-319），S4 拿到的是展开后源；patcher 把 pack main 改名为 `_clrwl_shader_main`，Flywheel 侧 main 调用它（避免双 main 冲突）；attribute 声明删除 + varying 转 in/out（core profile 语法）；`gl_TextureMatrix[0/1]` 替换为 `flw_textureMatrix0/1`（胶水声明默认单位阵）。

✅ 第一轮：`IrisShaderKey`（key record，去 debug/OIT 维度）+ `IrisShaderPatcher`（文本 patcher：版本/extension 剥离、变量/矩阵/uniform 替换、attribute 删除、varying 转换、main 改名）+ `IrisShaderPatcherTest`（6 用例，mellow 真实片段）。

✅ 第二轮（本提交）：`IrisProgramCompiler`（组件链编排：api_impl → InstanceStruct → instanceType → material → IrisVertex 布局 → iris_compat → BufferTextureInstanceComponent → patched pack → instancing_main；fragment 链同构）+ `EmbedIrisProgram`（Iris GlShader/ProgramUniforms/ProgramSamplers/ProgramImages + attrib 0-9 固定绑定 + flipped 三分 + CommonUniforms + addGbufferOrShadowSamplers，Iris 内部 API 唯一收拢点）+ `EmbedPrograms`（per-pipeline 缓存 + brokenShaders 负缓存）+ 胶水 shader 资源（iris_compat.vert/frag、instancing_main.vert/frag，材质块编码与 AIC 原生一致 uvec2）+ 桥接口扩展（getPipeline/getProgramVertexSource/getProgramFragmentSource）。

**机制要点**：fsh 侧 `_clrwl_main()`（调 pack 的 `_clrwl_shader_main`）在 iris_compat.frag 定义（前向声明）；vsh 侧 `_clrwl_main`（mesh center 变换 + 嵌入矩阵 + 光照 + overlay + 调 pack main）在后续 S5 的嵌入点 common.vert 提供（当前 vsh 链复用 AIC common.vert 的 `_flw_main`——待 S5 引擎接线时替换为嵌入点版，见 S5 备注）。

### S5 — DrawManager + 引擎（复用 AIC 性能资产）（✅ 完成：S5a + S5b/S6）

✅ S5a：嵌入点版 `common.vert`（`_clrwl_main`：mesh center 虚拟顶点变换 + 嵌入矩阵 + midMesh 更新 + fog 距离 + 调 pack main；instancing_main.vert 改 import）+ `IrisInstancedDrawManager`（复用 InstancedInstancer/InstancedLight/Uniforms，裸 GL 绘制到 Iris gbuffers framebuffer，per-program framebuffer 缓存，材质参数首发 uniform 直传）+ `Backends` 接线（engineFactory → IrisInstancedDrawManager，supported 实装：Iris + shaderpack + hasClrwlSupport）+ 桥扩展（create/destroyGbuffersFramebuffer/consumeFramebufferChanged）+ `EmbeddedEnvironment` 加 poseComposed/normalComposed getter。

✅ S5b/S6：`IrisEmbeddingEngine`（extends EngineImpl，renderTranslucent + onIrisPipelineDestroy；EngineImpl.triggerFallback 为 private 故经 DrawManager 回退）+ 半透明时机——**发现 MC 26.1.2 有 `RenderLevelStageEvent.AfterTranslucentFeatures` 事件（translucent 地形之前）→ 无需 mixin**（比 Colorwheel 的 translucentTerrain CONSTANT 注入更稳），FlywheelNeoForge 监听 → `IrisEmbedCompat.renderTranslucent`（LevelRendererDuck 取 RenderContext → VisualizationManagerImpl.getEngineImpl → IrisEmbeddingEngine 分派）+ `IrisInstancedDrawManager` solid/translucent 分流（TRANSLUCENT → translucentDraws，renderTranslucent 经 GBUFFERS_TRANSLUCENT + translucent framebuffer 绘制；ORDER_INDEPENDENT 原并入 translucentDraws，2026-08-11 起降级不透明 → solidDraws）。

**已知取舍（性能优化列入后续迭代）**：① 材质块 UBO + glBindBufferRange 未做（uniform 直传）；② IrisDraw 删除标志用 instancer.vbo()==null；③ crumbling 不进嵌入点路径；④ shadow pass（P2）未做；⑤ IrisMeshPool.meshPool() 返回 null（无外部调用者）。

**S8 验证矩阵待执行**：runClient + mellow/Steadfast 实测（`/flywheel backend` = iris_instancing、齿轮渲染、brokenShaders 日志检查）。

- 新包 `common/src/backend/java/dev/engine_room/flywheel/backend/compile/iris/`：
  - `IrisProgramCompiler.java`（对照 Colorwheel `compile/ClrwlPipelineCompiler.java`）：Flywheel instancing 组件链（api_impl.vert + InstanceStructComponent + InstanceType vertex shader + IrisVertex 布局 shader）嫁接 pack 的 clrwl vsh/fsh；define `IS_COLORWHEEL`（保持 shaderpack 兼容）；**走裸 GL 编译路径，不经过 FlwPipelines/RenderPipeline**
  - `EmbedIrisProgram.java`（对照 Colorwheel `compile/ClrwlProgram.java` L93-220，**Iris 内部 API 调用唯一收拢点**）：Iris `ProgramUniforms/ProgramSamplers/ProgramImages` builder + `CommonUniforms.addDynamicUniforms(FogMode.PER_VERTEX)` + `customUniforms.assignTo` + `pipeline.addGbufferOrShadowSamplers`（保留 Flywheel 已占用纹理单元）；flipped supplier 三分（shadow→flippedBeforeShadow / afterTranslucent→flippedAfterTranslucent / 常规→flippedAfterPrepare）；`_FlwMaterialUniforms` 块 glUniformBlockBinding 到专用槽（避开 Iris UBO 槽位）
  - `EmbedPrograms.java`（对照 Colorwheel `compile/ClrwlInstancedPrograms.java`）：按 IrisRenderingPipeline 实例缓存（`Map<IrisRenderingPipeline, PipelineData>`）；patched source 按 EmbedProgram 共享；brokenShaders 负缓存（编译失败永久跳过 + 一次性日志）；监听 S2 的 destroy 回调释放
- `IrisShaderKey` = instanceType × materialShaders × fog × cutout × light × transparency × context × isShadow（**去掉 debug/OIT 维度避免组合膨胀**；现实规模 ~200-400 程序、惰性编译）

### S5 — DrawManager + 引擎（复用 AIC 性能资产）

- `common/src/backend/java/dev/engine_room/flywheel/backend/engine/iris/IrisInstancedDrawManager.java`（extends `DrawManager<InstancedInstancer<?>>`，对照 Colorwheel `instancing/ClrwlInstancedDrawManager.java`）：
  - 复用 AIC `InstancedInstancer`（实例 VBO 增量上传 + 裸 GL texel buffer bind L191-196）、`InstancedLight`、`TextureBuffer`/`GlVertexArray`
  - 排序分流：solidDraws/translucentDraws/oitDraws（首发 ORDER_INDEPENDENT 并入 translucentDraws；2026-08-11 起降级不透明 → solidDraws）；DRAW_COMPARATOR 按 bias→meshIndex→材质（最小化 program 切换）
  - 提交循环：prevProgram/prevFramebuffer 变更才 rebind；**材质参数走材质块 UBO**——复用 AIC `uploadMaterialBlocks`（BUFFER/RING_BUFFER 双模式），draw 时 `glBindBufferRange` 单调用替代 Colorwheel 每 draw ~10 次 glUniform（参考重写的实质性能优势）；embedded 矩阵启用材质块 @16 预留槽（writeMaterialBlock L633，EmbeddedEnvironment.flush 已产出数据）
  - 全局 UBO：主 pass 复用 `Uniforms.update/bindAll`（槽 0-4）；shadow pass 新建 `IrisShadowFrameUniforms`（阴影 modelView/projection/frustum，绑槽 0）
  - GL 状态纪律：所有裸 GL 段包 `GlStateTracker.getRestoreState()` + program unbind（ProgramUniforms.clearActiveUniforms/ProgramSamplers.clearActiveSamplers）+ framebuffer 绑定恢复 + blend equation 复位（InstancedDrawManager L389-478 的 OIT 段范式）
  - OIT 预留接口：`IrisOitContract`（prepare/depthRange/transmittance/accumulate/composite，对照 Colorwheel `ClrwlOitFramebuffers` L35-79 契约），首发无实现，getOitFramebuffers 返回 Optional.empty() + TODO 锚点
- `common/src/backend/java/dev/engine_room/flywheel/backend/engine/iris/IrisEmbeddingEngine.java`（extends `EngineImpl`，对照 Colorwheel `engine/ClrwlEngine.java` L153-165 分派）：覆写 render(RenderContext)——ShadowRenderContext→renderSolid/renderTranslucent(true)；TranslucentRenderContext→renderTranslucent(false)；常规→renderSolid(false)（主 solid 走 Flywheel 现有 afterEntities 入口，零新 hook）；beginFrame 捕获当前 ShaderPack/dimension/ProgramSet；异常走 EngineImpl 既有 triggerFallback
- 新增 RenderContext 类型（backend sourceSet）：`ShadowRenderContext`（含 ShadowRenderingPhase SOLID/TRANSLUCENT）、`TranslucentRenderContext`

### S6 — 渲染时机钩子（替代 Colorwheel 的 flw mixin，内置化的最大简化）

- 半透明 pass：新增 LevelRendererMixin（neoforge 或 common main），目标 `NeoLambdas.NEO_RENDER_MAIN_PASS`（"lambda$addMainPass$1"，priority 高于 Iris 的 2000），`@At(CONSTANT "translucentTerrain")` 前注入 → 经桥转发 `engine.render(TranslucentRenderContext)`
- 主 solid：FlywheelNeoForge L132-142 的 AfterOpaqueFeatures 入口不变（EngineImpl 分派自动处理）
- uploadTiming 适配：AFTER_OPAQUE（默认）下 solid 融合、translucent 锚点复用已上传数据（materialSlices/uboSlices 字段暂存机制照 InstancedDrawManager L126-131）；FRAME_START 模式下锚点只 draw

### S7 — 回退链与生命周期

- supported() 实装（Backends.java）：`GlCompat.SUPPORTS_INSTANCING && IrisCompat.ACTIVE（经桥）&& isShaderPackInUse() && （pack 含 clrwl programs || fallback 模式）&& 程序可编译`；不兼容 → flywheel:off（与现状一致，不黑屏）
- pack 热切换：桥监听 Iris.reload → levelRenderer.allChanged → `BackendManagerImpl.onReloadLevelRenderer`（既有 L123-126）重选后端 + engine 重建
- Iris pipeline destroy：桥回调 → 清单 pipeline 的 PipelineData（FBO + 程序缓存），仿 ClrwlEngine.onIrisPipelineDestroy L202-205
- 帧级降级：单程序编译失败 → brokenShaders 跳过；锚点段异常 → 本相位禁用计数（参照 crumblingDisabled L902-910 模式），持续故障才整后端 fallback
- `IrisInstancedDrawManager.delete()` 完备性：instancer/irisMeshPool/instanceTexture/light + PipelineData 全量释放 + InstancingPrograms.release()

### S8 — 验证（每步之后）

- 每步：`:common:test` + `:neoforge:runTest` + `:neoforge:runTestCompat`
- 渲染验证矩阵（`xvfb-run -a ./gradlew :neoforge:runClient`，client run 自带 Iris+testModelMod）：
  - 无 Iris → flywheel:instancing（无回归）
  - Iris 无 pack → flywheel:instancing
  - mellow（fallback translucent）/ Steadfast（原生 translucent program）→ flywheel:iris_instancing，testModelMod 齿轮/盔甲架带 shaderpack 效果，`/flywheel backend` 确认，日志无 fallback
  - 无 clrwl 的第三方 pack → flywheel:off 不黑屏
  - shaderpack 热切换/关闭 → 后端切换正常
- 可选：testModelMod 诊断日志（FlywheelTestModelMod.java L79-90）追加当前 backend id

## P2 实施步骤（shadow pass）✅ 已完成（runClient + mellow 实测：齿轮有投影，后端切换正常）

- ✅ `ShadowRendererMixin`：注入 `"build blockentities"`（SOLID）与 `"translucent terrain"`（TRANSLUCENT）锚点（require=0 保底）；`<init>` 注入（require=1）从 pipeline 取 pack 判定门控
- ✅ `IrisShadowFrameUniforms`：阴影矩阵版 `_FlwFrameUniforms`（布局复用 FrameUniforms.SIZE，数据为 Iris ShadowRenderer 的正交阴影矩阵；frustum 用阴影 viewProjection 计算，当前嵌入点着色器无 cull 消费点，写入仅为布局完整性）
- ✅ shadow framebuffer：`IrisRenderingPipelineAccessor.createShadowFramebuffer`（经 ShadowRenderer 的 targets）+ `ShadowRenderTargetsMixin` 销毁（同步移除 Iris owned 引用）；per-program 缓存，pipeline destroy/resize 时清理
- ✅ `IrisInstancedDrawManager`：SOLID 相位完整上传+绘制（shadow 在 addMainPass 之前，framegraph 未执行可安全 encoder 上传），TRANSLUCENT 仅绘制；shadow 段 blend 强制 OFF；`IrisShaderKey.isShadow` 维度（CLRWL_IS_SHADOW define）
- ✅ `EmbedIrisProgram`：isShadow 从 program 组判定 + flipped 三分（shadow→beforeShadow / afterTranslucent→afterTranslucent / 常规→afterPrepare，与 Colorwheel ClrwlProgram 同款）
- ✅ 门控（方案偏差）：原计划 `PackShadowDirectivesMixin` 不可行——**ShaderPack.base 与维度 ProgramSet 的 packDirectives 是独立实例**（ProgramSet 构造各自 new PackDirectives），IrisRenderingPipeline 构造 ShadowRenderer 用的是维度 ProgramSet 的 directives，ShaderPackMixin 设置在 base 上的标志不可达 → 改为 ShadowRendererMixin `<init>` 注入经 pipeline.pack（IrisRenderingPipelineAccessor.flywheel$getPack）→ ShaderPackAccessor 读 colorwheel.properties 的 `shadow` 键（默认 true；PackShadowDirectivesMixin/Accessor 已删，避免死代码）
- ✅ `IrisShaderProperties` 解析 `shadow` 键（默认 true，与 Colorwheel 契约一致）
- 验证：`:common:test` + `:neoforge:runTest` + `:neoforge:runTestCompat` 通过；runClient + mellow 实测齿轮有投影。Steadfast（oit.shadow=false）实测列入后续（对比 1.21.1 行为时一并验证）
- ✅ 顶面阴影全黑修复（P2 验收发现）：mellow lighting 用 `gl_NormalMatrix`（patcher → `flw_normalMatrix`）把世界空间法线变换到 view space 计算 shadow bias；P1 的 `flw_normalMatrix = mat3(1.0)`（单位阵）使法线停在世界空间，高角度顺光俯视时顶面 bias 坐标系错误 → shadow 采样全遮蔽 → 顶面全黑。修复：`instancing_main.vert` main 赋值 `flw_normalMatrix = mat3(transpose(inverse(flw_view)))`（与 Colorwheel 的 `clrwl_normal` 同款）；低速旋转实测阴影平滑跟随。高速旋转的阴影抖动后续（2026-08-07）定位为**高帧率渲染滞后**（MC 26.1.2 framegraph 无 GPU 同步 → CPU 提交 > GPU 消化 → 驱动命令队列积压），非嵌入点 bug；帧率限制 ≤ GPU 实际消化能力（实测 150）即消除，详见 `HIGH_FPS_RENDER_LAG_26.1.2.md`

## P3 实施步骤（OIT-EMBEDDED，后续迭代）

> 状态：已开工（分支 `26.1.2/iris-embed` → `26.1.2/iris-embed-sync`，配置驱动架构，mellow 单秩 4 层首期 + Bliss 双秩扩展；2026-08-11 合并 dev-aic OIT 修复并对齐不透明降级）。
>
> **总原则（2026-08-08）**：1.21.1 下 flywheel/colorwheel 对 Iris 的 OIT 支持**一团浆糊**——实测多个 shaderpack（mellow/Bliss/Solas 等）**没有一个能完美支持 OIT 内容**（红蓝方块）：缺 `clrwl_gbuffers_translucent` 直接跳过渲染、或有程序也表现不完美；而这些 pack 对**原版染色玻璃的 OIT 是正常的**——根因在 flywheel/colorwheel 对 pack OIT 路径的接入，而非 pack。**原则上不积极维护 OIT 功能**，26.1.2 嵌入点 OIT 以"能用、不回归"为限，深度完善交给 flywheel/colorwheel 上游去头疼。
>
> **总原则澄清（2026-08-08 用户）**：上述"原则上"为**对外口径**（README 面向他人）——对内指不做无明确收益的深度调优、不保证修复所有 bug；**Colorwheel 式 OIT（ranks 参数化/双秩/frontmost/多 accumulate）为本计划既定目标**（总原则确立前已立项），**尽可能做完**，不因对外口径搁置。

- ✅ 消费 S2 已解析的 colorwheel.properties OIT 键（mellow 单秩 3/colortex0 override；双秩 Bliss 走扩展路径）
- ✅ `IrisOitFramebuffers`（参照 AIC `OitFramebuffer` + Colorwheel 配置驱动）：单 FBO（depthBounds + 4×系数 2D + accumulate）+ 挂 Iris gbuffers 深度纹理 + composite 到 pack translucent framebuffer（mellow colortex0）；blend 沿用 AIC FlwOitPipelines 注释等价式；renderDepthFromTransmittance 跳过（Colorwheel 同款）
- ✅ shader 资产复用 AIC McGuire 2018 实现（**裸 GL framebuffer 路径，非 RenderPass 委托**）：wavelet 函数组件注入；linearize_depth 因 mellow 自带单参数同名函数改为 common.frag 内联改名 `_flw_linearizeDepth`
- ✅ 嵌入点 OIT 四阶段接线：depthRange → GENERATE_COEFFICIENTS → EVALUATE → composite（IrisInstancedDrawManager.renderOitIris）；OIT 变体程序经 IrisShaderKey.oit 维度；异常仅 oitDisabled 降级（AIC C10 同款）
- ✅ 不透明降级对齐（2026-08-11，随 dev-aic 合并）：ORDER_INDEPENDENT 在嵌入 OIT 未启用时降级为**完全不透明**（splitDraws → solidDraws、fromTransparency → GBUFFERS/SHADOW、MaterialRenderState.setupTransparency 补 ORDER_INDEPENDENT case 并修掉 blend 沿用上一 draw 的状态泄漏），与原生委托路径 2026-08-10 契约一致；原"并入 translucent"行为废弃（TRANSLUCENT 混合态排序必错）
- ⬜ 移植 AIC 优化：scissor/clear、GpuFence（后续性能迭代；按总原则不主动推进）
- ✅ 扩展路径（**既定目标，2026-08-08 完成首版**）：ranks/drawBuffers/overrides 参数化已落地——`_FLW_OIT` 段改钩子调用（IrisOitCollect/EvaluateComponent 按配置生成）、系数 per-rank 2D_ARRAY、composite 按 (drawBuffers, ranks, overrides) key 化（IrisOitCompositeComponent）、frontmost 接入（Bliss colortex11/14）、GL_MAX_COLOR_ATTACHMENTS 超限降级（llvmpipe 8 上限，Bliss 需 13）
- ⬜ 备用 OIT 链路（**按需**，2026-08-08 立项，扩展路径前置项）：pack 无 `clrwl_gbuffers_translucent`（如 mellow——只有 gbuffers/shadow，`oit=true` 声明完整但缺程序）时，嵌入点 OIT 需一条不依赖 pack 源的通用 translucent OIT 程序（Flywheel 自带：标准 gbuffer 输出 + 系数收集，参照 AIC 原生 api_impl 链构造；当前 base 链回退 `gbuffers_water` 能渲染但不完美，water 程序带水特有效果）。背景：1.21.1 的 Colorwheel 1.2.9 同类场景直接 return 跳过（无 fallback），OIT 验收不可依赖 1.21.1 对照（用户实测 1.21.1 OIT 整体一堆 bug），26.1.2 独立做好；按总原则仅在影响验收时实施
- **shadow 侧 OIT**：mellow 的 `oit.shadow.shadowcolor0=frontmost` 若要完全对齐 1.21.1 透明阴影需 P3 的 shadow OIT（P2 当前透明内容直接绘入 shadowcolor0，blend OFF）；按总原则不主动推进
- 文档：本计划记录首次编译现象（OIT 变体/composite 程序首次出现时一次性编译，短暂卡顿后稳定——与 AIC OIT 委托同款说明）

## 依赖关系

```
S1（配置/注册）→ S2（桥接/mixin，签名先定稿）→ S3（契约/布局）
S2 + S3 → S4（编译，关键路径，尽早打通 mellow 单程序）→ S5（DrawManager/引擎）
S3 与 S4 可部分并行；S5 → S6（钩子）→ S7（回退/生命周期）
S8 贯穿每步；P2 依赖 P1 完成；P3 依赖 P1+P2
```

## 风险与缓解

| 风险 | 缓解 |
|---|---|
| framegraph 下裸 GL 状态污染（MC/Iris/Flywheel 三方混用） | AIC OIT 段已验证的快照/恢复范式；裸 GL 收敛到 3 个锚点；异常→triggerFallback |
| Iris 内部 API 漂移（addGbufferOrShadowSamplers 等无稳定承诺） | Iris 内部调用收拢到 EmbedIrisProgram 单类；版本钉 gradle.properties iris_version；升级时唯一点检对象；字符串锚点 require=0 |
| runTest 无 Iris 环境 mixin 崩溃 | 独立 flywheel.iris.mixins.json + MixinConfigPlugin 门控，双审计两态分别验证 |
| 程序组合爆炸/首帧卡顿 | 惰性编译；patched source 按 EmbedProgram 共享；key 去 debug/OIT 维度；brokenShaders 负缓存；pipeline destroy 即释放 |
| attribute 位置错误（overlay@10 ≠ 原生@3） | 布局集中在 IrisVertex 单一定义；编译期断言 location 常量；runClient 目视审计 |
| mellow 无 translucent program | base 链回退（TRANSLUCENT→GBUFFERS→Iris gbuffers_water），测试矩阵分别覆盖 |
| GPLv3 污染（Steadfast） | 仅运行时兼容；代码按 Colorwheel（MIT）设计干净室重写、自有命名（clrwl_* 契约字符串是跨 mod 标准除外） |
| 双后端切换资源泄漏 | delete() 链完备性测试；onIrisPipelineDestroy 精确释放单 pipeline 缓存 |
| AIC 临时分支过度设计 | 首发砍掉 fallback-mode 合成源/告警 UI/视锥剔除（AIC 差异化优化放 P2 后评估）；够用就好 |

## Rejected Alternatives

1. **IrisApi.assignPipeline 公开 API 路线**：Iris 拦截 RenderPipeline 编译并替换为原版顶点格式程序，Flywheel 实例格式（texel buffer instancing）无法被消费——机制性不可行（Agent C 经 iris-git 源码验证）
2. **iris-flw-compat 的 shader 合并路线（glsl-transformer）**：Flywheel 1.x shader 已复杂到 1000+ 行（作者自认 0.6 方案不再适用）；且 glsl-transformer 是 AGPL-3.0，不能并入 MIT 项目
3. **直接移植 Colorwheel 代码**：用户选择参考重写——Colorwheel 的独立 mod 冗余（Xplat/SafeFlw/独立配置/8 个 flw mixin）与 AIC 分层架构不符，重写可获得材质块 UBO 等性能优势
4. **复用现有 MeshPool**：顶点布局不兼容（InternalVertex 6 项 vs 嵌入点 10 项），必须独立 IrisMeshPool
5. **MVP 只 opaque**：透明内容（Create 机壳/玻璃等）是常见渲染内容，缺失价值太低；改为 opaque+translucent 首发、shadow 放 P2 的折中
6. **OitBackend 单枚举含 OFF（兼任总开关）**：用户定案为 enableOit（总开关）+ OitBackend（AUTO/NATIVE/EMBEDDED）双配置，职责更清晰

## 关键参考文件

- Flywheel-AIC：`Backends.java`（注册点）、`engine/EngineImpl.java`（引擎基类）、`engine/instancing/InstancedDrawManager.java`（裸 GL 范式 + 性能资产）、`backend/InternalVertex.java`（布局对照）、`impl/compat/IrisCompat.java`（桥接蓝本）
- Colorwheel 26.1/dev：`compile/ClrwlProgram.java`（Iris 集成机制蓝本）、`shaderpack/ClrwlProgramId.java`（契约）、`instancing/ClrwlInstancedDrawManager.java`（提交模式）、`mixin/iris/ProgramSetMixin.java`（源加载）、`engine/ClrwlEngine.java`（分派）
- iris-git 26.1：`pipeline/IrisRenderingPipeline.java`、`shadows/ShadowRenderer.java`（锚点）、`NeoLambdas.java`、`api/v0/IrisApi.java`（公开 API 边界）
- shaderpack：`Shaders/mellow/shaders/program/clrwl_*` + `colorwheel.properties`（MIT，可深入参考）；`Shaders/Steadfast/shaders/clrwl_*`（仅契约参考，不复制）
