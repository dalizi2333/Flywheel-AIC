# Flywheel 26.1.2 迁移目标（Flywheel-AIC 分支）

> 分支：`26.1.2/dev-aic`（下文称 **Flywheel-AIC**）
> 基线：`02af394a`（Jozufozu 官方提交）
> 注意：官方 `26.1.2/dev` 分支名有误导性，其内容目前仍是 **MC 1.21.1 / Loom / Java 21**，官方尚未开始 26.1.2 迁移。
> 历史：GLM5.2 与 Qwen3.8-Max-Preview 的迁移成果（`Qwen3.8-Max-Preview's-fix` 分支）经审查判定不可靠，不并入本分支；本分支从官方基线重新迁移。

---

## 一、分支性质

**Flywheel-AIC 是临时分支**，专为 AIC（AsyncIndustrialCore）项目服务：
- AIC 通过本地 Maven（`publishToMavenLocal`）依赖本分支构建产物
- 将来官方完成 Flywheel 26.1.2 迁移后，AIC 切换到官方分支发布版本，本分支使命结束
- 因此不维护与 AIC 无关的平台/项目（Fabric、Vanillin 均随官方分支走）

## 二、迁移目标（用户拍板，2026-07-31）

| 项目 | 决策 |
|------|------|
| Minecraft | **26.1.2**（Java 25） |
| 加载器 | **仅 NeoForge**（Fabric 不支持） |
| Sodium | **兼容**（必须）：编译期 API + 运行测试 |
| Iris | **兼容**（必须）：编译期 API + 运行测试 |
| Embeddium | **不兼容**（不维护） |
| Vanillin | **不保留**（源码与项目均移出本分支，随官方分支迁移） |
| 测试方式 | 拉**完整** iris/sodium 仓库（非仅 API jar）跑构建与运行测试，不依赖本地 Maven 的 API 安装 |

## 三、工作区整理（本提交）

从官方基线删除与目标无关的项目/源码：

| 删除项 | 原因 |
|--------|------|
| `fabric/` | 加载器仅 NeoForge |
| `vanillinFabric/`、`vanillinNeoForge/` | Vanillin 不保留 |
| `common/src/vanillin/`（35 文件） | 同上 |
| `settings.gradle.kts` 中 fabric/vanillin 的 include | 项目已删，避免 Gradle 配置失败 |
| `common/build.gradle.kts` 中 vanillin sourceSet/jarSet/packageInfos | 同上 |

## 四、迁移步骤计划

按顺序执行（每步独立提交，避免"一炸全炸"）：

1. **明确迁移目标**（本提交，含 Repo Wiki 配置 `.qoder/repowiki/wiki_plan.yaml`）
2. **切换开发工具链**：Loom → ModDev（`net.neoforged.moddev`），Gradle 版本升级，Java 25，删除 buildSrc 中 Loom 专属逻辑（JarTaskSet/PlatformExtension 等）
3. **依赖配置**：minecraft/neoforge 版本 26.1.2；sodium/iris 以完整仓库源码形式接入（composite build 或本地路径），gradle.properties 版本项更新；group 坐标确认（`dev.engine-room.flywheel`，注意 AIC 侧依赖声明需同步）
4. **接口迁移**（核心，按模块分批）：
   - API 层：`ResourceLocation`→`Identifier`、注册体系、材质 API
   - 渲染后端：FrameGraph 适配（`initRenderer(GpuDevice)`、`GpuBufferSlice`、DynamicUniforms、fog 数据流、光照方向、PoseStack List 化）
   - 模型体系：`BakedModel`→`BlockStateModel`/`BlockStateModelPart`、`LightTexture`→`LightCoordsUtil`、BakedQuad→QuadInstance
   - Mixin 层：逐个核对注入目标（`submitBlockEntities`/`submitBlockDestroyAnimation`、MinecraftMixin lambda 序号等）
5. **运行验证**：带完整 Sodium/Iris 启动游戏，逐项验证渲染正确性

## 五、已知参考（避免重蹈覆辙）

GLM5.2/Qwen3.8 迁移的审查发现（详见知识卡片"Flywheel 26.1.2 迁移审查遗留问题清单"），重新迁移时须避免：

- **MinecraftMixin lambda 注入序号失效**（`lambda$new$8`/`lambda$reloadResourcePacks$21` → 26.1.2 为 `$4`/`$0`），defaultRequire=1 下启动即崩
- **BakedModelBufferer 类缓冲路径**须正确设置光照（QuadInstance 默认全亮；已修复：bufferModel 显式从 level getter 设置 lightCoords，见 PLAN_FIXES_26.1.2.md 第 10 节）、保留 BlockPos 平移、处理液体渲染
- **fogShape** 在 26.1.2 无数据源，保持 SPHERE 默认；**constantAmbientLight** 需按维度恢复 End 语义
- **VirtualBlockGetter** 阴影语义（`getShade` 恒 1.0 → `cardinalLighting()` 语义反转）需显式决策
- **实体跳过渲染**（`renderEntity` 已删）需在 `extractVisibleEntities` 阶段重新设计拦截
- **MC 26.1.2 已内置**、无需重复实现：PoseStack Pose 复用、LightCoordsUtil、samplerCache、DynamicUniforms、GraphicsResourceAllocator

## 六、Repo Wiki

- 迁移目标已写入 `.qoder/repowiki/wiki_plan.yaml`，重新运行 Repo Wiki 构建即可生成文档
- 知识卡片已记录迁移目标与审查发现（跨会话可用）

## 七、全量落地路径清单（原始规划）

> 性质：迁移规划阶段的原始全量清单（2026-07-31 产出），覆盖 api/ 58 接口 + lib/ 107 类的全部链路。
> 执行状态：A 组硬阻断已随提交 `2c4ad40b`（工程全量编译通过）与 `18cb8aeb`（审查修复）落地；
> **B1 PartialModel 运行时落地**（`get()` 现返回 `QuadCollection`，光照/视角修复后渲染正确——b8a6c8ef 修 26.1.2 BLOCK 格式丢 NORMAL、57f28eb1 修视角矩阵，齿轮 solid 实测通过）；
> **C9 垂直切片验收达成**（齿轮渲染正确，Sodium/Iris 同载实测，见 PLAN_FIXES 落地状态表）；**C 组已全部落地**（C1-C14 状态见下表，均已完成/已确认/已移除）；D1 已移除、D10 已实现；E 组为贯穿性约束，无独立落地项。
> 文件链接已由绝对路径转为仓库相对路径。

### A. 编译硬阻断（不修则编译不过，第一优先级，共 10 处）

| # | 组件 | 阻断原因（引用已删 API） | 落地路径 |
|---|---|---|---|
| A1 | [MaterialRenderState](common/src/backend/java/dev/engine_room/flywheel/backend/engine/MaterialRenderState.java) | `RenderSystem.enableBlend/blendFunc/depthFunc/colorMask/depthMask/setShaderTexture/bindTexture/polygonOffset/enableCull` + `platform.GlStateManager.SourceFactor/DestFactor` 全删 | Material → `RenderPipeline`（BlendFunction/DepthStencilState/ColorTargetState）；DepthTest/WriteMask/Transparency 枚举映射 MC 状态对象；polygonOffset 若 Pipeline 表达不了则降级 `opengl.GlStateManager` |
| A2 | [OitFramebuffer](common/src/backend/java/dev/engine_room/flywheel/backend/engine/indirect/OitFramebuffer.java) | ~20 处 RenderSystem 状态 API + `RenderTarget.bindWrite/getDepthTextureId` + `platform.GlStateManager._glBindFramebuffer` | 手搓（MRT/浮点格式/blend MAX 均无锚点）；纹理创建等 `TextureFormat` 扩展或手搓 LWJGL；FBO 用 `DirectStateAccess.createFrameBufferObject`（需 Mixin 暴露）；`blendEquation(GL_MAX)` 保留 raw GL |
| A3 | [TextureBinder](common/src/backend/java/dev/engine_room/flywheel/backend/engine/TextureBinder.java) | `gameRenderer.lightTexture()`（LightTexture 类删除）+ `RenderSystem.bindTexture/getShaderTexture` + `setupOverlayColor` | 数据源换 `gameRenderer.lightmap()`（GpuTextureView）+ `overlayTexture().getTextureView()`；instancing 路径绑定归 `RenderPass.bindTexture`；indirect 路径已随 2026-08-04 后端移除；**TextureBinder 经 C10 恢复供 OIT 裸 GL 段**（T1/T2，见 C6 行） |
| A4 | [NoiseTextures](common/src/backend/java/dev/engine_room/flywheel/backend/NoiseTextures.java) | `RenderSystem.texParameter/bindTexture` | **接回**：`GpuDevice.createTexture(RED8)` + `CommandEncoder.writeToTexture` + `SamplerCache.getRepeat(LINEAR,false)`（零成本） |
| A5 | [FogUniforms](common/src/backend/java/dev/engine_room/flywheel/backend/engine/uniform/FogUniforms.java) | `RenderSystem` fog 状态 API + `FogShape`（迁移位置） | ✅ 已接回（C10）：裸 GL OIT 段经 FogUniforms 绑 MC fog 块；**数据源为 `renderLevel` 的 `terrainFog` 参数（LevelRendererMixin 接线），禁 `RenderSystem.getShaderFog()`**（framegraph 区块 pass 内才 setShaderFog，引擎渲染时为 stale）；RenderPipeline 委托路径由 bindDefaultUniforms 的 Fog 块覆盖 |
| A6 | backend [GlProgram](common/src/backend/java/dev/engine_room/flywheel/backend/gl/shader/GlProgram.java) | `blaze3d.shaders.ProgramManager` 删除 | 编译/链接委托 `GlDevice.precompilePipeline(pipeline, customShaderSource)`（接受自定义 ShaderSource，保留 GLSL 生成 DSL） |
| A7 | impl [LevelRendererMixin](common/src/main/java/dev/engine_room/flywheel/impl/mixin/LevelRendererMixin.java) | `LightTexture` import + `renderLevel` 签名变化 + `renderEntity` 重构 | ✅ 已落地：实体跳过拦截 = `extractVisibleEntities` 阶段对 `entitiesForRendering()` 的 `@ModifyExpressionValue` 过滤（LevelRendererMixin）；生命周期重挂 = `RenderLevelStageEvent.AfterOpaqueFeatures`（afterEntities/beforeCrumbling）；`SubmitCustomGeometryEvent` 为 VertexConsumer 顶点流接口，接不了裸 GL 引擎已弃用；`setBlockDirty` 锚点保留 |
| A8 | [RenderSystemMixin](common/src/backend/java/dev/engine_room/flywheel/backend/mixin/RenderSystemMixin.java) | `initRenderer(IZ)V` 签名变 + `setShaderFogStart/End/Shape/Color` 全删 | `GlCompat.init()` 挂到新初始化流程；fog 监听逻辑删除（FogUniforms 改 UBO） |
| A9 | [GlStateManagerMixin](common/src/backend/java/dev/engine_room/flywheel/backend/mixin/GlStateManagerMixin.java) | `platform.GlStateManager` 类删除 + `setupLevelDiffuseLighting` 重构 | mixin 目标改 `opengl.GlStateManager`（`_glBindBuffer/_glBindVertexArray/_glUseProgram` 还在）；光源方向改读 `Lighting` UBO（`RenderSystem.setShaderLights/getShaderLights`）或复制常量 |
| A10 | lib 层 LightTexture 引用 7 文件 | `LightTexture` 类删除 | `FULL_BRIGHT`→`LightCoordsUtil.FULL_BRIGHT`；`FULL_BLOCK`→`LightCoordsUtil.pack(15,0)`；`pack()`→`LightCoordsUtil.pack()`；`getBrightness()`→`Lightmap.getBrightness()`（MC 26.1.2 源码 `net.minecraft.client.renderer.Lightmap` L92） |

### B. API 适配面（编译过但语义/结构变化，第二优先级）

| # | 链路 | 26.1.2 变化 | 落地路径 |
|---|---|---|---|
| B1 | **PartialModel**（Create 74 次）、BakedModelBuilder、BlockModelBuilder、ModelUtil、FlwLibXplat | **BakedModel 类删除** → `ResolvedModel` + `UnbakedGeometry` + `QuadCollection`；`ModelManager.getBakedModel` 删除 | 网格提取改 `ResolvedModel.findTopGeometry()`；模型获取改 `getBlockStateModelSet()/getItemModel()/ResolvedModels`；FlwLibXplat 签名 `BakedModel→ResolvedModel` |
| B2 | BakedModelBuilder、TransformingVertexConsumer、ByteBufferBuilderStack | `VertexConsumer.putBulkData` 删除 → `putBakedQuad(Pose, BakedQuad, QuadInstance)`；BakedQuad 变 record | 顶点提交适配新签名 + QuadInstance 构造 |
| B3 | lib 6 文件（BakedModelBuilder/BlockMaterialFunction/BlockModelBuilder/MeshEmitter/MeshEmitterManager/ModelUtil） | `RenderType` 包路径：`renderer.RenderType` → `renderer.rendertype.RenderType` | 改 import（类本身还在） |
| B4 | VirtualBlockGetter 族 | `BlockAndTintGetter` 包路径变化 | 改 import |
| B5 | AbstractBlockEntityVisual L103/107/115/123 | `LevelRenderer.getLightColor` 删除 | 内部改 `getLightCoords`/`LightCoordsUtil`（签名不变） |
| B6 | PoseStackMixin/PoseStackAccessor | PoseStack 内部结构变（poses List+lastIndex） | 适配 mixin 字段/方法 |
| B7 | LevelRendererAccessor、LevelChunkMixin、SectionCompilerMixin、FixFabulousDepthMixin | 目标类都在但方法签名变 | 逐点适配（类存续已验证） |

### C. 可委托 MC 原生抽象（实现换底，API 不变，第三优先级）

| # | 链路 | 委托目标 | 状态 |
|---|---|---|---|
| C1 | RecyclingPoseStack | `PoseStack` 空壳化（内置 Pose 复用） | 已移除（00e8570f：MC 26.1.2 已内置 Pose 复用，无需委托） |
| C2 | TransformStack | `PoseTransformStack` 已包装 PoseStack | 已委托 |
| C3 | uniform/*（Uniforms/UniformWriter/UniformBuffer/FrameUniforms/LevelUniforms/FogUniforms/PlayerUniforms） | `DynamicUniforms`+`DynamicUniformStorage`（环形 UBO）+`Std140Builder`+`Std140SizeCalculator` | ✅ 已完成（2026-08-03：全局 UBO 写入做成配置项 `uniformWriterMode`，默认 RAW=raw 指针无分配，可选 STD140=Std140Builder；材质块上传配置项 `materialUploadMode`，默认 BUFFER 无 fence，可选 RING_BUFFER；SIZE 用 Std140SizeCalculator 修正） |
| C4 | GlBuffer/GlBufferType（存储层） | `GpuDevice.createBuffer`（persistent mapping）+`CommandEncoder.mapBuffer/writeToBuffer` | ✅ 已完成（2026-08-03：存储层上传统一 mapBuffer 持久映射零拷贝；GlBuffer 于 2026-08-04 移除——indirect 删除后仅 UniformBuffer GL 绑定路径引用，该路径随评审修复 R6 一并删除；GlBufferType 保留供状态跟踪） |
| C5 | GlTexture | `GpuDevice.createTexture` + `CommandEncoder.writeToTexture` | ✅ 已完成（2026-08-04：instancing 纹理已 MC 原生（DynamicTexture/GlTexture）；自研 GlTexture 死代码删除；indirect 后端整体移除，INDIRECT 指向 INSTANCING） |
| C6 | Samplers（Pipeline 路径）/TextureBinder | `SamplerCache` + `RenderPass.bindTexture(name, view, sampler)` 命名绑定 | ✅ 已完成（随 C9：instancing 路径用 SamplerCache + bindTexture；Samplers 仍供管线编译期 setSamplerBinding 使用；GL 直绑路径 TextureBinder 随 indirect 移除后零引用已删除，**C10 起恢复供 OIT 裸 GL 段使用**（T1/T2，数据源 gameRenderer.lightmap()/overlayTexture()）） |
| C7 | ShaderSources（加载/import/循环检测） | `GlslPreprocessor`（moj_import/#version/defines/#line） | ✅ 已完成（99a62cb6 落地：`#include`→`#moj_import`，import 展开扁平源，SourceComponent DSL 保留；R3/R4 评审修复随 1db5b916 合入） |
| C8 | ProgramLinker/ShaderCache | `GlDevice` 的 shaderCache/pipelineCache + `precompilePipeline` | ✅ 已完成（随 C9：FlwPipelines 用 precompilePipeline；GL 程序路径 = OIT（OitPrograms 由 instancing 管线使用，C10 已接回），indirect 程序已随 2026-08-04 后端移除删除） |
| C9 | **Instancing 后端**（InstancedDrawManager/InstancedInstancer/MeshPool 绘制） | `RenderPass`：顶点→`setVertexBuffer(0)`+VertexArrayCache；实例数据→texel buffer uniform（`USAGE_UNIFORM_TEXEL_BUFFER`+`setUniform`）；绘制→`drawIndexed(instanceCount, baseVertex)`；texture buffer 纹理对象自建 | ✅ 垂直切片已落地（24e5bae2、ac335ea2、b8a6c8ef、57f28eb1；齿轮 solid 渲染正确验收达成） |
| C10 | OitFramebuffer（部分） | `GpuTexture` 纹理 + `DirectStateAccess`（MRT/blend MAX 手搓） | ✅ 已接回（2026-08-04）：OitFramebuffer 恢复至 instancing 包（9fd84151）+ 裸 GL 基础设施恢复（57eb0322：GlVertexArray/TextureBuffer/GlBufferAccessor/TextureBinder/FogUniforms/Uniforms.bindAll）+ 四阶段绘制编排（da2f9234/89b44371：render/draw 双入口、快照状态恢复、oitDisabled 仅 OIT 降级、T4-T9 解绑）。数据通路委托 MC、绘制状态切换层自研（TextureFormat 无浮点格式的硬墙例外）；composite 深度风险已闭环（2026-08-10：C1 depthWrite 恢复对齐官方语义；Q1 fabulous 下 composite 后 itemEntity→main 深度整拷，runClient 实证，fabulous 下"半透明 OIT 硬挡后画 translucent"为已知架构取舍）。决策详情见 README C10 OIT 说明节 |
| C11 | LevelAttached | NeoForge `AttachmentHolder`（`Level extends AttachmentHolder`，`level.getData(attachmentType)`） | ✅ 已完成（2026-08-04：注册 AttachmentType 存 VisualizationManagerImpl，经 FlwImplXplat 暴露；getData 热路径 dev 校验经模拟确认无劣化；卸载时 LevelEvent.Unload 显式 delete+removeData；非 Level 兜底见 D10） |
| C12 | EngineImpl 渲染调度 | `uploadTiming` 配置项（AFTER_OPAQUE 默认=行为等价 dev-aic：afterEntities→engine.render 融合上传+绘制单 encoder；FRAME_START 可选：FrameGraphSetupEvent 提前上传）；FrameGraph 独立 pass 方案因时序结论放弃（见 C12_FRAME_GRAPH_26.1.2.md 第八节） | ✅ 已确认（c12-eq-revert 恢复默认模式，2026-08-04；**注：行为/功能等价 ≠ fps 已回基线——残余劣化未完全回到 1200/680，待归因，见 PLAN_FIXES 第 11 节**） |
| C13 | 实例数据上传（InstancedInstancer.updateBuffer） | `CommandEncoder.mapBuffer`（持久映射零拷贝） | ✅ 已完成（2026-08-03：updateBuffer 增长/局部更新路径改 mapBuffer 零拷贝，现成 TODO 关闭） |
| C14 | Lighting 方向（LevelUniforms） | `Lighting` UBO + `RenderSystem.setShaderLights/getShaderLights` | ✅ 已完成（a1b80078：**常量复制**自 MC Lighting 的 DIFFUSE_LIGHT_0/1 与 NETHER_DIFFUSE_LIGHT_0/1，按 cardinalLightType 分支写入；UBO 委托方案被否决——裸 GL 反读 GpuBufferSlice 更重） |

### D. 必须保留（MC 无等价物，D1 移除后 8 项）+ 26.1.2 落地路径

| # | 保留项 | 26.1.2 落地路径 | 风险 |
|---|---|---|---|
| D1 | ~~Indirect 全家桶（IndirectBuffers/IndirectDrawManager/cull compute）~~ | **已移除**（2026-08-04，见 C5）：官方实验性设计（后端配置仅 OFF/BATCHING/INSTANCING 无 INDIRECT）+ 26.1.2 framegraph 下 raw GL 无法绑定渲染目标，非功能性；`flywheel:indirect` 注册保留作 API 兼容别名指向 INSTANCING | 无（代码已删） |
| D2 | divisor VAO（GlVertexArrayDSA/Separate/GL3） | 已确认死代码并删除（827fcc49：instancing 走 texel buffer，setDivisor/setBindingDivisor 无业务调用方；GlVertexArray 本体经 C10 恢复供 OIT 裸 GL 段使用） | 无（已删除） |
| D3 | GLSL 生成 DSL（SourceComponent/InstanceAssembler/PipelineCompiler 生成侧） | 保留；只把编译/链接委托 C8 | 无 |
| D4 | 可视化调度（VisualizationManager 全系） | mixin 锚点换 NeoForge 官方事件（A7）；核心生命周期纯自研 | 中 |
| D5 | Plan/TaskExecutor 任务系统 | 纯自研不动 | 无 |
| D6 | LightDataCollector | MC 光照类（LightEngine/SkyLightSectionStorage）原样存在，mixin 仅签名适配 | 低 |
| D7 | Mesh/Model/VertexList/VertexView | 纯自研不动；BakedModel 相关入口走 B1 | 无 |
| D8 | MemoryBlock | 纯 LWJGL 不动；上传路径可委托 C13 | 无 |
| D9 | MeshTree/ModelTrees/InstanceTree | 纯自研不动；LightTexture 引用走 A10 | 无 |
| D10 | 非 Level VisualizationLevel 存储兜底（R5B） | Level 走 C11 AttachmentHolder（已完成）；非 Level 恢复自研 LevelAttached（Guava LoadingCache + removalListener finalizer + Cleaner）；get/getOrThrow/reset/resetAll 双路径分叉；非 Level 无卸载事件，清理走 reset/resetAll | 低 |

> **INDIRECT 后端决策（2026-08-04）**：INDIRECT 在官方设计中即实验性（后端配置仅 OFF/BATCHING/INSTANCING，无 INDIRECT；官方主推 instancing；PR #289 等记录显示其曾是 Intel 兼容麻烦源），26.1.2 framegraph 架构下 raw GL 无法绑定渲染目标、非功能性；且 MC 26.1.2 自带优化使 INDIRECT 反而可能劣化（接口变动导致部分取值麻烦）。本非官方分支移除 INDIRECT 专属代码，`flywheel:indirect` 注册保留作 API 兼容别名（实际指向 INSTANCING）；真需要 INDIRECT 可等官方决策。

### E. `_` 前缀方法风险管控（贯穿所有手搓路径）

| 原则 | 落地动作 |
|---|---|
| 薄层隔离 | `_` 方法依赖只允许出现在 `backend/gl/`（GlObject/GlStateTracker/GlVertexArray），禁止上层业务触碰 |
| 优先公开 API | 首选 `RenderSystem` 公开方法（getDevice/getSamplerCache/bindDefaultUniforms）和 `net.neoforged.neoforge.client` 扩展 |
| mixin 风险标记 | `remap=false` 注入 `_` 方法的（GlStateManagerMixin）单独标记「运行时风险点」，方法消失=运行时崩溃 |
| 未来 Vulkan 兼容 | 手搓部分保持「算法/shader 后端无关、仅 GL 调用在薄层」；`TextureFormat` 是 `@NonExhaustiveEnum`，NeoForge 扩展后 OIT 纹理可局部接回 |

**执行顺序建议**：A（硬阻断，先让工程编译过）→ B（适配，恢复功能正确性）→ C（委托重构，按收益排序 C9 instancing 重构最大）→ D/E（保留项确认与风险隔离）。

这四张表覆盖了 api/ 58 接口 + lib/ 107 类的全部链路，无遗漏。

## 八、API 兼容性检查（japicmp）基线已知差异

`:common:japicmpApi` 相对官方 1.21.1 正式版基线（`api_baseline_*` = 1.0.6-42）比对 api sourceSet，以下差异为**预期且被棘轮机制容忍**，不属新增不兼容：

1. **`--ignore-missing-classes` WARNING**：japicmp 标准选项——基线/当前 classpath 上缺失的类不参与比较（避免外部依赖差异干扰），非错误。
2. **`CLASS FILE FORMAT VERSION: 69.0 <- 65.0`**：基线 1.21.1 由 Java 21 编译（class 65），当前 26.1.2 由 Java 25 编译（class 69）。japicmp 将每个类报为 MODIFIED，但不在 `knownApiBreakages` 清单内，棘轮按清单双向比对忽略；含义：**本分支产物需 Java 25 运行**（下游 AIC 已对齐）。
3. **14 处剩余不兼容**（`📊 x/14`）：全部为 `ResourceLocation`→`Identifier` 改名波及的 API 签名（InstanceType/Material/MaterialShaders/IdRegistry 等），是 26.1.2 官方改名导致的**永久性基线差异**，属预期棘轮容忍项；`0/14 已修复`表示无新增不兼容，属预期输出。
