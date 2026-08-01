# Flywheel 26.1.2 迁移交接文档（记忆导出 + Agent 自检清单）

> 生成背景：IDE 从 Qoder CN 切换到 Qoder 国际版，记忆系统不迁移。本文档浓缩了全部关键记忆（项目目标、架构决策、运行时陷阱、遗留问题），并附接手自检清单。
> 目标分支：`26.1.2/dev-aic`（HEAD = `18cb8aeb`，其后无提交）

---

## 1. 项目概况与迁移目标

**项目**：Flywheel 渲染引擎（Minecraft 模组，Engine-Room 出品），从 1.21.1 迁移到 **MC 26.1.2 + NeoForge + Java 25**。

**目标（用户原话要点）**：
- Flywheel 对外接口（`api.*`）或 lib（`lib.*`）**不变**，Create 使用的 Flywheel API 几乎零改动即可落地
- 大幅复用 MC 26.1.2 相比 1.21.1 新增的原生能力（能委托 MC 就不手搓，Vulkan 视角：接回 MC 抽象 = 未来无痛切换）
- 编译硬阻断必须修复；运行时行为逐一验证

**范围决策（用户拍板）**：
- ✅ 兼容 Sodium 与 Iris（编译期 API + 运行测试均需；测试用完整 iris-git/sodium-git 仓库复合构建，非 API jar）
- ❌ 不再兼容 Embeddium（EmbeddiumCompat 已删除）
- ❌ 不支持 Vanillin（源码在仓库但由 Engine-Room 官方负责）
- 加载器仅 NeoForge

---

## 2. 构建与环境（记忆导出）

| 项 | 值 |
|---|---|
| Java | 25（`java_version = 25`，推荐 Temurin 25.0.4 LTS；编译用 `JAVA_HOME=/usr/lib/jvm/java-25-temurin`） |
| Gradle | 9.4.1 + ModDev 2.0.141（已从 Loom 迁移；Modrinth 仓库需显式声明） |
| 编译命令 | `./gradlew :neoforge:compileJava :neoforge:compileLibJava`（或 `:common:compileJava` 只看 common） |
| 运行测试 | `:neoforge:runClient` 完整验证（依赖下载 → 反混淆 → 编译 → mixin → 启动游戏） |
| Sodium 依赖 | `net.caffeinemc:sodium-neoforge-mod:0.9.1+mc26.1.2`（CaffeineMC Maven，compileOnly） |
| Iris 依赖 | `maven.modrinth:YL57xq9U:BO8hxvMR`（Modrinth Maven，compileOnly） |
| MC 反混淆源码 | `/home/dalizi233/.cache/mc-26.1.2-sources`（注意：`mc-26.1.2-compiled.jar` 是错的，真 merged jar 在 `~/.gradle/caches/neoformruntime/intermediate_results/applyDevTransforms_*.jar`，验证：`unzip -l | grep Identifier.class`） |
| 1.21.1 源码 | `/home/dalizi233/.cache/mc-1.21.1-sources`（对比用） |
| NeoForge 源码 | `/mnt/Data/Program Files (x86)/GoblinTechMotive/NeoForge`（**patch 形式仓库**，事件类在 `src/client/java` 下，`patches/` 下是补丁） |
| 复合构建 | `/mnt/Data/Program Files (x86)/GoblinTechMotive/iris-git`、`sodium-git`（includeBuild） |

---

## 3. 迁移完成状态（提交历史）

| 提交 | 内容 |
|---|---|
| `c240a880` | 明确 26.1.2 迁移目标，整理工作区（Flywheel-AIC 首个提交） |
| `909092ee` | 工具链迁移：Loom → ModDev 2.0.141（Gradle 9.4.1 / Java 25） |
| `2c4ad40b` | **适配 MC 26.1.2 API 重构，工程全量编译通过**（101 文件，+685/-906；Identifier 改名/LightTexture 拆分/BakedModel→ResolvedModel/模型提取链路重构/LevelRendererMixin renderLevel 新签名等） |
| `18cb8aeb` | **审查修复 + PartialModel/Fog/Debug 三 TODO 落地**（26 文件；含文件污染修复、二轮审查 4 项修复） |

**当前状态**：common + neoforge 全部 7 个 source set 编译全绿。**运行时调试尚未开始**（runClient 未跑）。

---

## 4. 核心架构决策（记忆导出）

### 4.1 委托/保留边界（终版）

**MC 实例化能力真相**：RenderPass 只有 1 个顶点缓冲槽（`MAX_VERTEX_BUFFERS=1`）、VertexArrayCache 无 divisor——divisor 式实例化不可行；但 **texel buffer 式实例化完整支持**（`Uniform.Utb` + `USAGE_UNIFORM_TEXEL_BUFFER` + `glTexBuffer` + `drawIndexed(instanceCount, baseVertex)`），Flywheel instancing shader 恰好是 texelFetch 读实例数据 → **Instancing 后端可整体委托 RenderPass**（尚未实施，属后续工作）。

**可委托（14 条链路）**：RecyclingPoseStack→PoseStack 空壳；MaterialRenderState→RenderPipeline；DepthTest/WriteMask/Transparency 枚举→MC 状态对象；uniform/*→DynamicUniformStorage；GlBuffer→GpuDevice.createBuffer；GlTexture→GpuDevice.createTexture；Samplers→SamplerCache；ShaderSources→GlslPreprocessor；编译/缓存→GlDevice.precompilePipeline；InstancedDrawManager→RenderPass；OitFramebuffer→GpuTexture+DSA（GL_MAX 保留 raw GL）；LevelAttached→NeoForge Attachment；EngineImpl→FrameGraphBuilder；实例上传→mapBuffer。

**必须保留（9 项）**：Indirect 全家桶（SSBO/glDrawElementsIndirect/cull compute）；divisor VAO（GlVertexArrayDSA）；GLSL 生成 DSL；可视化调度全系；Plan 任务系统；LightDataCollector；Mesh/Model/VertexList；MemoryBlock；MeshTree/ModelTrees。

**编译硬阻断（原 2 个，已修）**：MaterialRenderState + OitFramebuffer（引用已删 RenderSystem/GlStateManager API）。

### 4.2 倒挂矩阵（1.21.1 落回 MC → 26.1.2 手搓）

**真倒挂 3 处**（均在 RenderSystem 即时状态机依赖层，已修）：
1. **OitFramebuffer**：RenderPipeline.BlendFunction 表达不了 `glBlendEquation(GL_MAX)` → 保留 raw GL；FBO 经 `GlTextureView.getFbo(DirectStateAccess, ...)` + 反射 `GlDevice.directStateAccess()`（包私有）
2. **TextureBinder**：LightTexture 类删除 → `gameRenderer.lightmap()/overlayTexture().getTextureView()` 返回 GpuTextureView；绑定动作手搓 `_activeTexture/_bindTexture`
3. **NoiseTextures**：`RenderSystem.texParameter` → `opengl.GlStateManager._texParameter`

**锚点消失有更好替代**：GlStateManagerMixin.setupLevelDiffuseLighting → Lighting UBO（setShaderLights）；RenderSystemMixin fog setter 全删 → fog 变 GpuBufferSlice；LevelRendererMixin renderEntity→submitEntities、runLightUpdates 调用点消失 → NeoForge 官方扩展点（fireFrameGraphSetup/SubmitCustomGeometryEvent/RenderLevelStageEvent——**实体渲染拦截仍未迁移，是已知 TODO**）。

**核心教训**：26.1.2 删掉全局 GL 状态机后，游离于 RenderPass 之外的路径（Flywheel indirect）必须自己维持 GL 状态；`_` 前缀方法（opengl.GlStateManager）无稳定性承诺，依赖隔离在 backend/gl/ 薄层，mixin 注入点变化 = 运行时崩溃（最大风险）。

### 4.3 26.1.2 API 关键变更速查（已适配）

| 1.21.1 | 26.1.2 |
|---|---|
| `ResourceLocation` | `net.minecraft.resources.Identifier`（异常类 `IdentifierException`） |
| `LightTexture` | `LightCoordsUtil`（pack/FULL_BRIGHT/`pack(15,0)`）+ `Lightmap.getBrightness` |
| `FastColor.ARGB32` | `net.minecraft.util.ARGB`（red/green/blue/alpha 同名） |
| `platform.GlStateManager` | `opengl.GlStateManager`（_ 方法保留） |
| `shaders.ProgramManager` | `opengl.GlStateManager._glUseProgram` |
| `BakedModel`（已删） | `ResolvedModel` + `UnbakedGeometry` + `QuadCollection`；`ModelManager.getBakedModel` → `getBlockStateModelSet()/getItemModel()` |
| `resources.model.Material` | `resources.model.sprite.Material`（record，sprite() 返回 Identifier） |
| `RenderType`（renderer 包） | `renderer.rendertype.RenderType`；区块图层 → `ChunkSectionLayer`（SOLID/CUTOUT/TRANSLUCENT）+ RenderPipeline |
| `ModelResourceLocation` | 删除（并入 Identifier） |
| `BlockAndTintGetter`（world.level） | `client.renderer.block`；`getShade` → `cardinalLighting()` |
| `Entity.noCulling`/`getBoundingBoxForCulling` | 删除/改 `getBoundingBox()` |
| `Camera.getPosition()` | `position()`；`xRot()/yRot()`；look 从 `rotation()` 推导 |
| `LevelRenderer.getLightColor` | `getLightCoords` |
| `level.getSkyColor/getCloudColor/getDayTime/getSunAngle/getMoonBrightness/getMoonPhase` | `camera.attributeProbe().getValue(EnvironmentAttributes.X, partialTick)`；月相亮度 `DimensionType.MOON_BRIGHTNESS_PER_PHASE[MoonPhase.index()]`；`getLevelData().getGameTime()%24000` |
| `DimensionType.cardinalLighting()`（不存在！） | `cardinalLightType()`（record accessor），`CardinalLighting.Type.NETHER` |
| `level.effects().constantAmbientLight()` | 26.1.2 无等价物，硬编码 `cardinalLightType()==NETHER`（自定义维度语义漂移，已知项） |
| `ClickEvent/HoverEvent` 抽象类 | 接口 + 子类型：`ClickEvent.CopyToClipboard(String)`/`OpenUrl(URI)`、`HoverEvent.ShowText(Component)` |
| `registryOrThrow` | `lookupOrThrow(...).getOrThrow(...).value()`（返回 Reference 需解包） |
| `getMinBuildHeight` | `getMinY` |
| `CustomizeGuiOverlayEvent.DebugText` | `RegisterDebugEntriesEvent` + `DebugScreenEntry`（见 5.2） |
| `RegisterClientReloadListenersEvent` | `AddClientReloadListenersEvent`（IModBusEvent，`e.addListener(Identifier, PreparableReloadListener)`） |
| `ModelEvent.RegisterAdditional/BakingCompleted` | `ModelEvent.RegisterStandalone` + `StandaloneModelLoader`（见 5.3） |
| `LightTexture.FULL_BLOCK` | `LightCoordsUtil.pack(15, 0)` |
| `VertexConsumer.setColor(int)` | 26.1.2 新增抽象方法（实现类需补） |

---

## 5. 已修复的运行时陷阱（新 Agent 接手必须知道）

### 5.1 Fog 取数时序陷阱（Critical，commit 18cb8aeb 修复）
26.1.2 中 `RenderSystem.setShaderFog(terrainFog)` 发生在 framegraph 区块 pass 的 executes 内（renderLevel 内部），而 Flywheel 引擎在 renderLevel **HEAD**（onStartLevelRender）渲染——此时 `getShaderFog()` 还是上一帧 GameRenderer 末尾设置的 `FogMode.NONE` 空 buffer（FogColor=0、距离全 MAX_VALUE）→ 物体完全无雾。
**正确做法**：用 `renderLevel` 方法签名自带的 `GpuBufferSlice terrainFog` 参数（LevelRendererMixin HEAD 注入可拿到），经 `FogUniforms.setFog(terrainFog)` 传入。绑定走 `GlBufferAccessor`（mixin @Accessor("handle")）读 handle。

### 5.2 RegisterDebugEntriesEvent 双步骤
F3 调试注入必须 `register(id, entry)` + `includeInProfile(id, DebugScreenProfile.DEFAULT, DebugScreenEntryStatus.IN_OVERLAY)` 两步——只 register 不会显示（rebuildCurrentList 只遍历 profile 表）。`DebugScreenEntry.display` 需判空 `mc.level`（主菜单按 F3 level 为 null）。事件是 IModBusEvent（modEventBus）。

### 5.3 StandaloneModelKey 按实例身份比较
NeoForge StandaloneModelLoader 用 IdentityHashMap 按 key 实例存取。PartialModel 若每次 `new StandaloneModelKey`，实例被 GC 后重建 → `getStandaloneModel(newKey)` 永远 miss。修复：key 按 modelLocation 全局复用（静态 ConcurrentMap 强引用）。

### 5.4 MinecraftMixin lambda 锚点（遗留问题清单，未确认是否已修）
`lambda$new$8`/`lambda$reloadResourcePacks$21` 在 26.1.2 不存在（实际 `lambda$new$4`/`lambda$reloadResourcePacks$0`），`defaultRequire=1` 下启动即崩。**需要验证 MinecraftMixin 当前注入点**。

### 5.5 历史遗留问题清单（be61ca61+32db7b60 审查发现，大多已修）
① MinecraftMixin lambda 锚点（见 5.4）；② BakedModelBufferer QuadInstance 光照（默认全亮 15728880 夜间全亮）/BlockPos 平移/fluid 参数（已修：26.1.2 ModelBlockRenderer 内部生成 QuadInstance + 绝对坐标 + 流体预检）；③ FogUniforms fogShape 硬编码 CYLINDER（已随 5.1 修复）；④ LevelUniforms constantAmbientLight 硬编码 0（已修 NETHER 判定）；⑤ VirtualBlockGetter 阴影语义（已修 cardinalLighting）；⑥ Fire/Hitbox pack(15,0) 天空光清零（已修）；⑦ ModelBlockRendererMixin 死代码（已删）；⑧ sodium/iris 依赖硬编码本地 m2 路径（已修，改在线依赖）。

---

## 6. 已知遗留项（未完成，接手后处理）

1. **运行时调试未开始**：runClient 一次都没跑过。mixin 锚点（GlBufferAccessor/RenderSystemMixin/LevelRendererMixin/MinecraftMixin）与 shader 编译（fog.glsl 新布局、flw_fogDistances varying）都是启动即崩/编译失败的高风险点
2. **实体渲染拦截未迁移**：LevelRendererMixin 中 renderEntity→submitEntities 的拦截（TODO 注释在 L78-80），需改用 SubmitNodeStorage/NeoForge 扩展点
3. **OitFramebuffer 静态反射初始化**：`DIRECT_STATE_ACCESS` 在类加载时调 `RenderSystem.getDevice()`（当前路径安全），建议改懒加载
4. **Fog binding 1 冲突**：MC GlProgram 从 binding 0 顺序分配 UBO 可能占用 binding 1，Flywheel 每帧覆盖；需与 Sodium/Iris 联测
5. **Create 迁移文档**：PartialModel.get() 返回 QuadCollection（1.21.1 为 BakedModel），Create 74 处调用需适配；粒子图标/自定义渲染语义缺失
6. **自定义维度 constantAmbientLight 漂移**：硬编码 NETHER 判定，modded 维度行为变化（文档标注）
7. **fabric 恢复成本**：common 层 PartialModel 已 import `net.neoforged.neoforge.client.model.standalone.StandaloneModelKey`（分支只维护 NeoForge 的既定设计）
8. **Instancing 后端委托 RenderPass**（架构终版方向，未实施）
9. **shader 文档**：`uniform Fog` 与 MC include 同名块，用户 shader 同时 include 会重复声明编译失败（文档已标注）

---

## 7. Agent 接手自检清单（按序执行）

### A. 环境确认
- [ ] `git -C "/mnt/Data/Program Files (x86)/GoblinTechMotive/Flywheel-git" status` 干净，分支 `26.1.2/dev-aic`，HEAD=`18cb8aeb`
- [ ] Java 25：`JAVA_HOME=/usr/lib/jvm/java-25-temurin`
- [ ] MC 源码 `/home/dalizi233/.cache/mc-26.1.2-sources`、NeoForge 源码 `/mnt/Data/Program Files (x86)/GoblinTechMotive/NeoForge`（patch 形式）可读

### B. 编译验证
- [ ] `./gradlew :neoforge:compileJava :neoforge:compileLibJava` 全绿（预期无错误，仅 deprecation/unchecked 警告）

### C. 静态审查（接手第一轮必查）
- [ ] mixin 锚点逐一核对 26.1.2 签名（重点：`MinecraftMixin` lambda 锚点 5.4、`GlBufferAccessor` handle 字段、`RenderSystemMixin.initRenderer(GpuDevice)`、`LevelRendererMixin.renderLevel` 9 参数）
- [ ] grep 残留扫描（全仓库 `common/src` + `neoforge/src`）：
  - `ResourceLocation|FieldsAreNonnullByDefault|MethodsReturnNonnullByDefault`
  - `platform\.GlStateManager|shaders\.ProgramManager|net\.minecraft\.Util\b`
  - `RenderSystem\.(bindTexture|depthMask|colorMask|enableBlend|blendFunc|blendEquation|disableBlend|depthFunc|clearColor|clear\(|setShaderTexture|enableCull|disableCull|polygonOffset|texParameter|setShaderFogStart|setShaderFogEnd|setShaderFogShape|setShaderFogColor)`
  - `flw_fogShape|flw_fogRange|flw_fogColor|_FlwFogUniforms`
  - `BakedModel|ModelResourceLocation|LightTexture\.|FastColor|getDepthTextureId|\.getPosition\(\)`
- [ ] shader 一致性：`flw_fogDistances` 在 api_impl.vert(out)/api_impl.frag(in)/common.vert(写) 三处声明一致；fog.glsl 的 `Fog` block 与 MC `shaders/include/fog.glsl` 布局一致（vec4 FogColor + 6 floats = 40 字节）
- [ ] `flywheel.backend.mixins.json` 含 `GlBufferAccessor`；两个 mixins.json 无重复块

### D. 运行时验证（runClient）
- [ ] `./gradlew :neoforge:runClient` 启动不崩（mixin apply 全部成功，无 MixinApplyError）
- [ ] 进入世界：方块实体/实体可视化正常渲染（Create 机械）
- [ ] **雾效**：远处方块实体随距离淡入雾中（验证 terrainFog 绑定生效，5.1）
- [ ] **F3**：显示 Flywheel 调试块（版本/后端/Update limiting/B/E/F 计数/Origin/Memory，验证 5.2）
- [ ] **PartialModel**：Create 的 partial 模型（如机械部件）正常显示（验证 StandaloneModelLoader 链路）
- [ ] 透明方块（OIT 路径）与间接绘制路径无崩溃/无渲染错乱
- [ ] 切换维度（下界验证 constantAmbientLight）、白天/黑夜（光照）
- [ ] 若装了 Sodium/Iris：复合构建联测，观察 binding 1 冲突（遗留项 4）

### E. 回归对照
- [ ] 对照遗留问题清单（5.5）逐项确认无复发
- [ ] 对照已知遗留项（第 6 节）更新状态

---

## 8. 关键文件索引

| 组件 | 路径 |
|---|---|
| 渲染调度 mixin | `common/src/main/java/dev/engine_room/flywheel/impl/mixin/LevelRendererMixin.java` |
| 启动生命周期 mixin | `common/src/main/java/dev/engine_room/flywheel/impl/mixin/MinecraftMixin.java`（⚠️ 验证 5.4） |
| fog 对接 | `common/src/backend/java/dev/engine_room/flywheel/backend/engine/uniform/FogUniforms.java` + `Uniforms.java` |
| fog shader | `common/src/backend/resources/assets/flywheel/flywheel/internal/uniforms/fog.glsl` + `internal/common.vert` + `lib/resources/.../fog/{linear,linear_fade,none}.glsl` |
| GlBuffer handle | `common/src/backend/java/dev/engine_room/flywheel/backend/mixin/GlBufferAccessor.java` |
| OIT 手搓 | `common/src/backend/java/dev/engine_room/flywheel/backend/engine/indirect/OitFramebuffer.java` |
| PartialModel | `common/src/lib/java/dev/engine_room/flywheel/lib/model/baked/PartialModel.java` + `neoforge/.../PartialModelEventHandler.java` |
| 模型提取链路 | `neoforge/src/lib/java/dev/engine_room/flywheel/lib/model/baked/{BakedModelBufferer,NeoforgeMeshEmitter,ModelBuilderImpl}.java` + `common/.../MeshEmitter{,Manager}.java` + `ModelUtil.java` |
| F3 调试 | `neoforge/src/main/java/dev/engine_room/flywheel/impl/{FlywheelDebugEntry,FlywheelNeoForge}.java` |
| 引擎入口 | `common/src/backend/java/dev/engine_room/flywheel/backend/engine/EngineImpl.java` |
