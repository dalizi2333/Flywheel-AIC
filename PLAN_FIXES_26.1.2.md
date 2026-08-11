# Flywheel 26.1.2 功能缺失修复与委托边界计划

> 生成背景：对照 MIGRATION_26.1.2.md 原始设计审计代码落地状态，并经 MC 26.1.2/NeoForge 源码三视角调研（简洁/性能/最小改动）核实委托可行性后产出。本文件是实施计划，状态随代码落地更新。
> 计划日期：2026-08-02（2026-08-02 二次更新：testModelMod 接线 + C 组决策变更）

## 调研总结论（委托可行性依据）

MC 26.1.2 的 blaze3d 是一套完整的声明式 GPU 抽象（GpuDevice/CommandEncoder/RenderPass/RenderPipeline/FrameGraph），但有三堵硬墙：**①TextureFormat 仅 6 种（无 RGBA32UI/R32F/RGBA16F）、②无 SSBO/compute/indirect、③MAX_VERTEX_BUFFERS=1 无 divisor**。Flywheel 的性能优势（indirect culling、SSBO 实例数据、深度金字塔、OIT）恰在这三墙之后。

| 分类 | 项 |
|---|---|
| **完全委托不了**（MC 零等价物，必须自研） | GLSL 生成 DSL、`#include` 体系+循环检测+错误 span（C7）、Indirect 全家桶（D1）、divisor VAO（D2）、Plan/TaskExecutor 多线程（D5）、C12 多线程调度 |
| **部分委托**（格式墙/能力边界） | C9（drawIndexed 可委托，实例数据 buffer 自研创建）、C4（普通 buffer 可，SSBO 不可）、C5（普通纹理可，R32F/RGBA16F 不可） |
| **能委托**（受依赖链约束） | C3/C13/C8/C6（依赖链：C3/C6 → C9 → C4+C8 → C13） |

## 修复范围（本轮）

只修**影响 Create 渲染功能/正确性**的缺失项；C 组 GPU 委托（实现换底、API 不变、不影响 Create 调用）按依赖链延后。

## 落地状态（2026-08-05 更新）

| # | 项 | 状态 | 提交 |
|---|---|---|---|
| 1 | C14 LevelUniforms 光照 bug | ✅ 已完成 | a1b80078 |
| 2 | A7 实体渲染拦截 + 生命周期重挂 | ✅ 已完成 | 22c87b85 |
| 3 | B1 ModelUtil 材质映射重写 | ✅ 已完成 | dc5b77ef |
| 4 | D2 divisor VAO 评估 | ✅ 已完成（确认死代码并删除） | 827fcc49 |
| 5 | testModelMod runClient 渲染验证接线 | ✅ 已接线；C10 修复后 engine 创建不再崩 | 3864cbd1、6294a2b4、c29cb331 |
| 6 | C9 原型垂直切片：Instancing 后端 RenderPipeline 委托 | ✅ 已完成（绘制链路 + 光照质量修复，C9“渲染正确”验收达成） | 24e5bae2、ac335ea2、b8a6c8ef、57f28eb1 |
| 7 | testMod 审计触发点修复（runTest 挂起） | ✅ 已完成 | 52f7d81c |
| 8 | runClient 黑屏修复（主渲染目标全黑）+ InternalVertex 崩溃 | ✅ 已完成 | 2b79c9a8 |
| 9 | C13 + C4 实例/存储层 mapBuffer 零拷贝上传 | ✅ 已完成（全库上传点统一 mapBuffer 零拷贝；C13 现成 TODO 关闭） | 76a1621c |
| 10 | C8 程序编译委托 | ✅ 已完成（随 C9：FlwPipelines 用 precompilePipeline；GL 程序路径仅 OIT/indirect，D1 保留） | 随 C9 |
| 11 | C3 uniform 体系委托（std140 + 配置项） | ✅ 已完成（全局 UBO 写入配置项 `uniformWriterMode` 默认 RAW 无分配；材质块上传配置项 `materialUploadMode` 默认 BUFFER 无 fence；SIZE 用 Std140SizeCalculator 修正） | f78b3755、4552246c |
| 12 | C6 采样器委托 | ✅ 已完成（随 C9：instancing 路径 SamplerCache + bindTexture；TextureBinder 仅 indirect/D1 保留） | 随 C9 |
| 13 | C11 LevelAttached → AttachmentHolder | ✅ 已完成（2026-08-04：注册 AttachmentType 存 VisualizationManagerImpl，经 FlwImplXplat 暴露；getData 热路径 dev 校验经模拟确认无劣化；卸载 LevelEvent.Unload 显式 delete+removeData；删除 LevelAttached——非 Level 兜底按 R5 方案 B 恢复，见第 15 项） | 2ca30b8f |
| 14 | C5 + indirect 后端清理 | ✅ 已完成（2026-08-04：instancing 纹理已 MC 原生；INDIRECT 指向 INSTANCING 保留 API 兼容；移除 indirect 后端（IndirectDrawManager/IndirectPrograms/OitFramebuffer）+ GlBuffer 并行缓冲（MeshPool/IndexPool vbo/ebo）+ GlVertexArray/GlFence/GlPrimitive/GlTexture/TextureBuffer/GlException/GlError 死代码；DepthPyramid 保留静态方法。决策依据：官方实验性（配置仅 OFF/BATCHING/INSTANCING）+ 26.1.2 framegraph 下非功能性 + MC 自带优化使 INDIRECT 反而可能劣化，见第 14 行下注记。注：GlVertexArray/TextureBuffer 已按 C10 于当日恢复，供 OIT 裸 GL 段，见第 16 项） | f96bbbe7、b75afcf8 |
| 15 | R5 非 Level 契约兜底（方案 B，接口保留） | ✅ 已完成（2026-08-04：Level 走 C11 attachment、非 Level 恢复 `LevelAttached` 兜底，`get/getOrThrow/reset/resetAll` 双路径分叉；见第 12 节 R5） | cdf4aaa8、dfd2ded5 |
| 16 | C10 OIT 接回（instancing 后端 OIT 材质裸 GL 四阶段渲染） | ✅ 已完成（2026-08-04：OitFramebuffer 恢复至 instancing 包 + 裸 GL 基础设施（VAO/texel/UBO/fog/TextureBinder/GlBufferAccessor）+ 四阶段编排；try/catch/finally 快照状态恢复 + oitDisabled 仅 OIT 降级 + T4-T9 解绑）。**2026-08-05 运行实测与决策**：① testModelMod 方块实体（OIT 材质齿轮）runClient 验证：静止截图正确但无 VSync 时撕裂（仅齿轮区域，GPU 执行与 swap 竞争，26.1.2 无帧同步 fence）→ OIT 段后 glFinish 修复（等效 1.21.1 浅流水线，非 OIT 零影响）；② 帧数劣化实测 1210/680→750/520（glFinish 后 = GPU 总吞吐限制，OIT 四阶段全屏 ~0.5ms）；③ 半分辨率缓冲试验失败（位置错 + 仅回 830）回退；④ **决策：默认不支持真 OIT**——`BackendConfig.oitEnabled`（`flw_backends.enableOit`，默认 false）关闭时 ORDER_INDEPENDENT **降级为完全不透明**走委托路径（2026-08-10 定调：TRANSLUCENT 混合态排序必错、伪影重现；API 契约已同步修订，见 Transparency.ORDER_INDEPENDENT javadoc），真 OIT 代码保留、配置开启时恢复；效率优化（scissor/半分辨率/格式降级）留给官方（已知遗留）。**composite 深度风险已闭环**（2026-08-10：C1 depthWrite 恢复对齐官方 + Q1 fabulous 下 composite 后 itemEntity→main 深度整拷，runClient 实证；fabulous 下"半透明 OIT 硬挡后画 translucent"为已知架构取舍，见 README「C10 OIT 说明」）。**2026-08-05 委托推进（真 OIT 路径）**：⑤ 系数纹理 2D_ARRAY → 4×2D 重构（createRenderPass 拒绝 depthOrLayers>1 附件 + MC 采样器绑定硬编码 GL_TEXTURE_2D——RenderPass 采样前置；wavelet 按 layer 分派逐位等价，实测性能意外提升）；⑥ composite 全屏 quad 委托 RenderPipeline/RenderPass（OitTexture 桥：GlTexture 子类 fake RGBA8 元数据包装裸 GL 浮点纹理 + FlwOitPipelines 编译 composite 管线——import 展开 + #version 前缀 + precompilePipeline；删除 composite 的裸 GL 状态机，两级反射 targetFbo 仅异常恢复用）——OIT 五阶段第 2 个委托点（depthRange/transmittance/accumulate 几何段与 renderDepthFromTransmittance 全屏段仍裸 GL：blend MAX 硬墙 + depth-only pass 表达不清）；**已知现象：首次进世界 OIT 渲染时惰性编译（管线 + 裸 GL harness）阻塞首帧（一次性，后续无差异）**——预热尝试（InstancingPrograms.reload 内 precompilePipeline）失败：重载完成清理 shaderCache 导致管线失效，回退惰性编译 | 9fd84151、57eb0322、da2f9234、89b44371、c1010790、7f16f934、00282731、d295ee48 |
| 17 | crumbling 接回（instancing 后端破坏裂纹动画 RenderPipeline 委托） | ✅ 已完成（2026-08-04：FlwPipelines 条件声明 `_flw_crumblingTex` sampler；renderCrumbling 自建 RenderPass（doCrumblingSort→拍平→独立 crumblingMaterialBuffer 材质块 baseInstance=handle.index→单实例 drawIndexed）；帧级降级（失败跳过下帧重试，连续 120 帧失败禁用防刷屏，不击穿 fallback））。**2026-08-05 运行实测修复**：① pass 内 getTexture 触发纹理上传被 MC 拒（Close the existing render pass）→ 裂纹纹理预取移到拍平阶段（pass 前），CrumblingDraw 携带 GpuTextureView；② 裂纹不可见 → sampler CLAMP_TO_EDGE 改 REPEAT（裂纹 UV 基于未归一化模型坐标 -1..17，1.21.1 纹理默认参数同效）；runClient 实测裂纹正常。顺带修复 MeshPool.alloc：computeIfAbsent 命中已删 PooledMesh 崩溃（allDraws 空时 flush 提前 return 不清理 + 拆光后放置同模型触发，runClient 实测）——alloc 显式 get+isDeleted 重建 + processDeletions 按 key+value 删除防误删重建条目 | 7149cc1e、9d3a6af5、c1010790 |

验证：`:common:test` 全绿；`:neoforge:runTest` + `:neoforge:runTestCompat` 双审计通过（Sodium/Iris 同载）；`:common:japicmpApi` 无新增不兼容（0/14 基线不变）。2026-08-04 对 76a1621..b75afcf8（C3/C6/C7/C11/C5 + 光照修复批次）做三视角代码评审，发现 #11/#13/#14 等交付项存在残留问题，见第 12 节，处理分支 `26.1.2/review-fixes`。**C9 进世界验证：绘制链路已通**（2026-08-03 runClient 实证：draws=1、instances=12、零编译错误、零 fallback，齿轮 visual 可渲染并旋转）；**光照质量缺陷已修复**（b8a6c8ef：26.1.2 BLOCK 顶点格式移除 NORMAL 导致法线读成垃圾，MeshEmitter 补自定义含 NORMAL 格式；57f28eb1：视角摇晃/传送门/晕眩乘进 GameRenderer 局部投影不再传参，捕获最终投影）——runClient 实测（Sodium/Iris 同载）`/flywheel debug shader diffuse/normals` 世界固定、视角摇晃无相对位移，“渲染正确”验收达成，见第 9 节。

### 7. testMod 审计触发点修复（runTest/runTestCompat 挂起）✅ 已完成

**症状**：双审计黑屏挂起（窗口在、Gradle 不返回），需手动关窗口。

**根因（26.1.2 源码实证 + 探针验证）**：`fireClientTickPost` 有 `gameLoadFinished` 守卫（Minecraft.tick 尾部）；而 `ShaderManager` 管线编译偶发失败 → `triggerResourcePackRecovery` → `abortResourcePackRecovery`（setScreen(TitleScreen) + toast）会绕过 `onResourceLoadFinished` → `gameLoadFinished` 永为 false → `ClientTickEvent.Post` 永不发布 → 审计永不触发。探针实证：`gameLoadFinished=false` + `screen=TitleScreen`。另发现 `pendingReload` 机制（重载期间 reloadResourcePacks 被 defer）导致二次重载的 LoadingOverlay(fadeIn=true) 在渲染/tick 异常时序下永不移除。

**修复（最终方案，5a6eb37d）**：审计触发改回原始设计的事件驱动——监听 `EndClientResourceReloadEvent`（成功路径由 FlywheelNeoForge 转发官方 `ClientResourceLoadFinishedEvent`；失败/回滚路径由 MinecraftMixin 在 `rollbackResourcePacks` 注入补发，即原始设计的"失败路径新注入点"）。两条路径都触发，与 gameLoadFinished 解耦；失败路径打印 error 后照常审计。中间尝试过的延迟 hack（RenderFrameEvent 8s/2s）已废弃。testMod 增加 api sourceSet 编译依赖（事件类在 api 包）。验证：runTest + runTestCompat 均完整退出，初始重载完成即审计（无延迟等待）。

**遗留观察点**：双审计环境 Active backend 为 `flywheel:off`（backend 选择未激活，与退出问题无关）~~需在 runClient 环境确认是否既有状态~~——**已澄清**（见第 8 节：程序未加载时的正常回退，进世界后经 onProgramsReady 恢复）。

### 8. runClient 黑屏修复（主渲染目标全黑）+ InternalVertex 崩溃 ✅ 已完成

**症状**：仅加载 Flywheel 时标题界面黑屏（有声音/按键反馈、渲染循环正常、F2 截图全黑 mean=0）；完整配置下偶发崩溃。纯净版（无 Flywheel）正常。

**根因（二分法 + 探针实证）**：`FlwPrograms.reload` 在 LoadingOverlay 完成瞬间（onEndClientResourceReload → chooseBackend → supported）执行；且 `InternalVertex` 类首次加载时 `VERTEX_FORMAT`（vertexSize=35 非 4 倍数，MC 26.1.2 校验拒绝）抛 `ExceptionInInitializerError`——被 supported 异常路径吞掉 → 概率性黑屏；渲染帧内执行后异常显性化（崩溃）暴露根因。

**修复**：① `VERTEX_FORMAT` 加 `padding(1)`（35→36，与 `LAYOUT.byteSize()` 自动对齐一致）；② 程序重建延迟到渲染帧内（`markForReload` + `reloadIfNeeded`，重载回调只标记）；③ `BackendManagerImpl.onProgramsReady()` 重建完成后重选 backend；④ `NoiseTextures` 懒加载（重载只标记，首次 OIT prepare 时创建 + 恢复 UNPACK_* pixelStore）。

**验证**：runClient 完整配置连续两次进世界正常；`:common:test` 全绿；双审计完整退出。顺带澄清：此前观察到的 "Active backend: flywheel:off" 是程序未加载时的正常回退，进世界后经 onProgramsReady 恢复。

### 9. 实体渲染问题修复 + 齿轮光照质量修复 ✅ 已完成

**症状**：Flywheel 存在时“实体不渲染”（盔甲架与齿轮 visual 均不可见），backend=OFF/DEFAULT 均复现，阻断 C9 原型运行时验收。

**根因链（三个独立问题叠加；实体抽取路径本身无 bug——已导出 LevelRenderer 混合字节码实证：Iris `@WrapOperation` 与 Flywheel `@ModifyExpressionValue` 在同一 `entitiesForRendering()` 调用点正确链式叠加，无损坏）**：

1. **配置解析 bug（backend=OFF 测试无效）**：`NeoForgeFlwConfig.parseBackend` 用 `Identifier.parse(value)`，配置写 `"OFF"` 被解析为 `minecraft:off`（默认命名空间），查无注册项 → 静默回退 DEFAULT。所谓“backend=OFF 仍不渲染”实跑的是 DEFAULT。修复：改用 `ResourceUtil.parseFlywheelDefault`（与 `/flywheel backend` 命令一致，无命名空间默认 flywheel）+ 大小写宽容。
2. **DEFAULT 选中未迁移的 indirect 后端**：`Backends.INDIRECT` 优先级 1000 > `INSTANCING` 500，非 Intel GPU 上 DEFAULT 选中 indirect；indirect 仍走 raw GL（SSBO/glDrawElementsIndirect），在 26.1.2 framegraph 架构下游离于 RenderPass 之外，静默不渲染（不报错）。修复：indirect 标记 `supported(() -> false)`（当时代码保留待迁移，后于 2026-08-04 直接移除，见落地表 #14），DEFAULT 回退 instancing。
3. **C9 instancing 绘制链两处致命 bug**（盔甲架被 `skipVanillaRender=true` 跳过原版渲染后本应由齿轮 visual 接替，但绘制失败 → 看似“实体消失”）：
   - **GLSL uint→int 隐式转换**：实例/光照 texel buffer 用 R8I（有符号格式），生成代码却声明 `usamplerBuffer`，`int tN = texelFetch(usampler...).r` 在 NVIDIA + `#version 460` 严格模式报 C7011（1.21.1 的 330 宽容，未暴露）。编译失败 → `triggerFallback` → `InstancingPrograms.kill()` → instancing 永久“未加载” → 连锁回退 OFF。修复：`BufferTextureInstanceComponent` 与 `instancing/light.glsl` 改用 `isamplerBuffer`（与 R8I 匹配）。
   - **Missing uniform**：首帧光照 section 为空时 `InstancedLight.lut()/sections()` 为 null，但 RenderPipeline 声明了这两个 TEXEL_BUFFER uniform，draw 时 MC 校验抛 `Missing uniform _flw_lightLut`。修复：`InstancedLight.flush` 在 capacity==0 时创建 4 字节零占位 buffer 保底。

**验证**：runClient 进世界 `draws=1 instancers=1 totalInstances=12`，零编译错误、零 fallback；盔甲架被齿轮 visual 替换并正常旋转（testModelMod 设计：`SimpleEntityVisualizer` 默认 `skipVanillaRender=true`，接管所有盔甲架为齿轮，属预期）；`:common:test` + 双审计全过。

**遗留**：① ~~齿轮光照质量缺陷~~ **已修复**（b8a6c8ef：根因为 26.1.2 `DefaultVertexFormat.BLOCK` 移除 NORMAL 元素且 BufferBuilder 仅在 ENTITY 格式下写法线，`blockVerticesToMesh` 复制 31 字节把下一顶点 Position 读成法线——MeshEmitter 改用含 NORMAL 的自定义格式，布局与 NoOverlayVertexView 31B 前缀一致；顺带修复视角摇晃位移 57f28eb1：26.1.2 相机后处理乘进 GameRenderer 局部投影不再传参，捕获最终投影）。runClient 实测光照世界固定、无相对位移，C9“渲染正确”验收达成，交接文档已移除；② indirect 后端待迁移 RenderPipeline（当前 `supported=false` 禁用，性能动机见第 11 节）——**已于 2026-08-04 移除**（非官方实验性后端，见落地表 #14）；③ ~~OIT/crumbling 未委托（C10 范围）~~ **OIT 已接回**（2026-08-04，见落地表 #16）**并默认降级委托**（2026-08-05，enableOit 配置项默认 false，ORDER_INDEPENDENT 降级为完全不透明走委托路径——2026-08-10 定调，原 TRANSLUCENT 降级废弃；真 OIT 效率优化——scissor/半分辨率/格式降级——为已知遗留，留给官方）；**crumbling 已接回**（2026-08-04，RenderPipeline 委托，见落地表 #17）**并经 runClient 实测正常**（2026-08-05）。

### 10. 齿轮/测试模型昼夜全亮修复（bufferModel 烘焙光照恒全亮）✅ 已完成

**症状**：testModelMod 齿轮渲染光照恒全亮，昼夜无变化。问题在 C7 分支拉出前（dev-aic 基线）即存在，此前未按昼夜场景测过。1.21.1 基线分支（1.21.1/dev-testModel）实测光照正常，确认为迁移侧缺陷。

**诊断证据**（`/flywheel debug shader`）：LIGHT_LEVEL 恒黄（flw_fragLight 恒 (15,15)）、LIGHT_COLOR 纯白、`lightSections on` 无盒子（TRANSFORMED 实例不走 smooth light LUT，属预期）。

**根因**：26.1.2 删除 `BakedModel`，`BakedModelBufferer.bufferModel` 改为从 `QuadCollection` 直接提取 quad 并以 `new QuadInstance()` 输出——MC 的 `QuadInstance.lightCoords0..3` 默认值为 15728880（FULL_BRIGHT），迁移时未显式设置光照（1.21.1 该路径经 `ModelBlockRenderer.tesselateBlock` 从 level getter 烘焙光照，无 level 时为 FULL_DARK 虚拟 getter → 0）。全亮光照被烘焙进 mesh 顶点 UV2，shader 侧 `flw_vertexLight = max(实例光照, 顶点光照)` 恒为全亮，实例每帧经 `computePackedLight` 设置的动态光照被覆盖。

**修复**：[BakedModelBufferer.bufferModel](neoforge/src/lib/java/dev/engine_room/flywheel/lib/model/baked/BakedModelBufferer.java) 输出 quad 前显式 `instance.setLightCoords(LightCoordsUtil.pack(getBrightness(BLOCK), getBrightness(SKY)))`，从 level getter 取值（无 level → FULL_DARK → 0，与 1.21.1 语义一致）。

**验证**：runClient（Sodium/Iris 同载）进世界，`/time set day` → `/time set midnight` 齿轮光照随昼夜正常变化（用户实测确认，2026-08-03）。

### 11. 已知性能劣化：instancing 路径实例 texel 字节解码 ✅ 已定案：接受现状（C12 落地确认无法在 RenderPipeline 路径解决）

**症状**：26.1.2 测试场景（testModelMod 齿轮）渲染性能较 1.21.1 基线可感知偏低（2026-08-03 用户反馈）。第 10 节光照修复本身不引入逐帧开销（仅烘焙期一次性数据变化），劣化在 dev-aic 基线即存在。

**结构性原因（两层叠加）**：

1. **后端切换（主因）**：1.21.1 DEFAULT 选中 indirect 后端（实例数据 SSBO 直读，shader 按 uint 数组每分量一条 load）；26.1.2 indirect 未迁移 RenderPipeline（`supported=false`，见第 9 节根因链 2），DEFAULT 回退 instancing。
2. **texel buffer 字节级解码（叠加）**：[BufferTextureInstanceComponent](common/src/backend/java/dev/engine_room/flywheel/backend/compile/component/BufferTextureInstanceComponent.java) 把实例数据打包为 RED8I（1 字节/texel），vertex shader 每实例逐字节 `texelFetch`（TRANSFORMED 76 字节 = 76 次 fetch + 19 次位组装）；1.21.1 同名组件用 RGBA32UI，16 字节一次 fetch（76 字节 = 5 次）——shader 指令量约 15 倍差距。

**优化空间排查（全部撞墙，2026-08-03）**：

| 方案 | 结论 |
|---|---|
| 更宽 texel 格式（RGBA32I/RGBA16I） | MC 26.1.2 `TextureFormat` 枚举仅 6 种（RGBA8/RED8/RED8I/depth 系），无宽整数格式 |
| RGBA8 归一化采样器读整数 | 归一化格式配整数采样器为 GLSL 未定义行为 |
| SSBO 直读 | `UniformType` 仅 UNIFORM_BUFFER/TEXEL_BUFFER（源码注解：SSBO may be added，MC 自身未加） |
| 绑定时绕过声明格式 | `GlCommandEncoder` 每帧按声明格式 `glTexBuffer` 重绑，无稳定注入点 |
| UBO 装实例数据 | 受 UBO 尺寸上限约束（千实例级），需自研分配管理，工作量≈小半个 C12 |

**结论**：✅ **已定案（2026-08-04）——接受 RED8I 字节解码现状，取消攻坚**。原解法的"indirect 后端迁移 RenderPipeline（SSBO 直读结构）"路径已随 indirect 后端移除（见落地表第 14 项）取消——INDIRECT 是官方实验性后端，不再作为性能水位目标；C12 已落地（`uploadTiming` 配置项，FrameGraph 独立 pass 路线因时序结论放弃）且**明确不解决 texel 解码**（TextureFormat 硬墙，自建 TBO 需恢复裸 GL 路径、与委托原则相悖，决策见 C12_FRAME_GRAPH_26.1.2.md 第八节）。量化方法：同场景 `/flywheel backend` 切 INSTANCING vs OFF 对比（OFF = 纯 vanilla/Sodium 渲染基线）。

### 12. 代码评审发现项（76a1621..b75afcf8）✅ 已完成（1db5b916 合入 dev-aic，R1-R9 全部闭环）

2026-08-04 对 C3/C6（uniform 委托 + 配置项）、C7（GlslPreprocessor 委托）、光照修复、C11（AttachmentHolder）、C5（indirect 清理）批次做三视角评审（完整性/正确性/影响面），发现如下：

| # | 发现 | 级别 | 状态 |
|---|---|---|---|
| R1 | STD140 `UniformWriter.writeInFluidAndBlock` 缺 else 分支：流体非空且视角高于液面时少写 4 字节，`FrameUniforms`/`PlayerUniforms` 后续字段整体错位（仅 `uniformWriterMode=STD140` 触发，默认 RAW 免疫） | 严重 | ✅ 已修复（两版本均补 else 显式写 0：STD140 修布局错位，raw 版顺带消除 stale 残留） |
| R2 | C11 后 `VisualizationManagerImpl.reset/resetAll` 只 `removeData` 不再 `delete()`（NeoForge `AttachmentHolder.removeData` 无回调），每次资源重载（F3+T）/渲染器重载泄漏整套 engine GPU 资源；旧 `LevelAttached` 的 `removalListener` finalizer 语义丢失 | 严重 | ✅ 已修复（利用 `removeData` 返回值对旧 manager 调 `delete()` 补回 finalizer 语义） |
| R3 | shader 编译错误 `#line` fileId 双重错位：MC preprocessor 编号 0=顶层文件/1..N=import，Flywheel 编号 0=generated source/1 起=文件，`FailedCompilation` 反查错位——import 之后的自身代码错误被谎报为 "bug in Flywheel"，import 内部错误越界被吞 | 警告 | ✅ 已修复（`FlywheelGlslPreprocessor` 按展开顺序收集 import；`SourceFile.remapFileIds` 把 MC 编号改写为 Flywheel 编号，import 登记进 Compilation files 供反查；`FailedCompilation` 越界退化为原始信息而非吞掉） |
| R4 | import 失败处理契约漂移：循环 import 递归无深度限制（坏资源包可致 StackOverflowError，旧实现 `LoadError.CircularDependency` 优雅报错）；缺失 import 被静默注释推迟到编译期；相对路径/无命名空间语法失效且无日志 | 警告 | ✅ 已修复（单文件 import 展开上限 256，超限抛错经新增 `LoadError.PreprocessError` 在加载期快速失败；缺失/非法 import 打 WARN 日志） |
| R5 | C11 将 `VisualizationLevel` 公开 API 契约收窄为仅 `Level`：非 `Level` 自定义 level 从 1.21.1 可用变为 `get()/getOrThrow()` ClassCastException、`reset()` 静默 no-op | 警告 | ✅ 已实现（2026-08-04 随 `cdf4aaa8`/`dfd2ded5`：LevelAttached 恢复 + get/getOrThrow/reset/resetAll 双路径；LevelEvent.Unload 仍仅 Level 路径，非 Level 兜底清理走 reset/resetAll，invalidateLevel 为预留保留） |
| R6 | C5 清理遗漏：`Uniforms.bindAll()` 已无调用者，`UniformBuffer.bind()/delete()`（GlBuffer 路径）成死代码 | 建议 | ✅ 已清理（顺带删除链上全部零引用死代码：FogUniforms/GlBufferAccessor mixin/GlBuffer/GlBufferUsage/TextureBinder；fog 由 RenderPipeline 委托路径的 MC Fog 块覆盖。注：FogUniforms/GlBufferAccessor/TextureBinder/bindAll 已随 C10 接回复用于 OIT 裸 GL 段，见落地表第 16 项） |
| R7 | MIGRATION_26.1.2.md C4/C6/C8 行"仅 indirect/D1 保留"表述与 indirect 已删除现状矛盾 | 建议 | ✅ 已同步（C4：GlBuffer 已删；C6：TextureBinder 已删、Samplers 仍供管线编译期使用；C8：GL 程序仅剩 OIT） |
| R8 | `Backends.INDIRECT` 别名静默语义漂移：显式配置 indirect 无提示得到 instancing 行为，建议一次性 WARN | 建议 | ✅ 已实现（`BackendManagerImpl.chooseBackend` 命中 indirect 时一次性 WARN） |
| R9 | C12 上传/绘制拆分行为漂移（d1857d09 评审）：AfterOpaqueFeatures 不再调 `afterEntities`（RenderDispatcher 公开契约绕过）、`render() instanceof EngineImpl` 门控致第三方 Engine 静默 no-op、绘制目标硬编码 main 丢 `useShaderTransparency` 分支、默认路径残留字段暂存+二次 createCommandEncoder 开销（C12 文档实证 4% 劣化组成部分） | 严重 | ✅ 已修复（2026-08-04 分支 `26.1.2/c12-eq-revert`：恢复 afterEntities 入口 + render 多态分发 + EngineImpl 按 uploadTiming 分流 + 融合路径单 encoder 严格等价 dev-aic；FRAME_START 保留可选，详见 C12_FRAME_GRAPH_26.1.2.md 第八节） |

**R5 决策（2026-08-04 已定，方案 B：保留接口 + 非 Level 兜底）**：1.21.1 该接口真实可用——存储层为自研 `LevelAttached`（Guava `LoadingCache` 以任意 `LevelAccessor` 为 key + `removalListener` finalizer + `Cleaner` 兜底 + `invalidateLevel` 统一清理），非 `Level` 的自定义 `VisualizationLevel`（预览/虚拟场景）全链路可用；C11 迁到 NeoForge `AttachmentHolder`（仅 `Level` 可挂）后契约收窄。**决策依据**：①公开 API（`VisualizationLevel extends LevelAccessor`）契约不能倒退，非 `Level` 自定义 level 是接口语义承诺的一部分；②AIC/GTNH 巨构（schematic/蓝图）预览类场景有真实接入价值——"非 Level 方块容器 + 实例化视觉"是 GPU instancing 的自然应用；③Create/Ponder 实证（`VirtualRenderWorld`/`NonVisualizationLevel`/`PonderLevel` 均 `Level` 子类、仅调 `supportsVisualization`）确认当前无 CCE 触发者，方案 B 是无风险契约保真。**落地路径（MIGRATION D 组新增 D10，C11 行补注）**：`Level` 走 C11 AttachmentHolder（已完成）；非 `Level` 走自研 map 兜底（复用 1.21.1 `LevelAttached`：Guava `LoadingCache` + finalizer + `Cleaner` + `invalidateLevel`），`VisualizationManagerImpl.get/getOrThrow/reset/resetAll` 双路径分叉，`FlywheelNeoForge` 的 `LevelEvent.Unload` 双路径清理；引擎/渲染层零新自研（已站在 C 组换底后的 MC 原生 GPU 抽象上），唯一自研增量 = 存储兜底 ~80 行（源码现成可复用）。状态：✅ 已实现（2026-08-04 随 `cdf4aaa8` 落地于 `26.1.2/r5b-non-level-fallback`，`dfd2ded5` 合入 dev-aic；注：LevelEvent.Unload 实际仍仅处理 Level 路径，非 Level 清理走 reset/resetAll，`invalidateLevel` 保留无调用者）。

### 5. testModelMod runClient 渲染验证接线 ✅ 已完成

**现状**：`neoforge/src/testModelMod` 物品驱动渲染验证 mod（右键生成盔甲架 → `TestModelVisual` 以 `InstanceTypes.TRANSFORMED` 渲染旋转齿轮 PartialModel，每 100 tick 输出 fps/visualCount 诊断日志）；runClient 已接线（compatMain sourceSet + `flywheel.testmodelmod.render=true`，Sodium/Iris 同载）。**1.21.1（1.21.1/dev-testModel 分支）与 26.1.2 均已进世界验证渲染正常**（26.1.2 进世界崩溃随 C 组落地解除：OitFramebuffer DSA 反射修复 e5f11cf7；昼夜光照修复见第 10 节）。历史崩溃根因记录如下（C10 范畴，已修复）。

**崩溃根因（已源码坐实，C10 范畴）**：26.1.2 将 `GpuDevice` 从接口改为 wrapper 具体类——`RenderSystem.getDevice()` 返回 wrapper，`private final GpuDeviceBackend backend` 字段持有真正的 `GlDevice`（package-private，`GpuDeviceBackend` 接口本身无 `directStateAccess`）。[OitFramebuffer.java](common/src/backend/java/dev/engine_room/flywheel/backend/engine/indirect/OitFramebuffer.java) 的反射 `RenderSystem.getDevice().getClass().getDeclaredMethod("directStateAccess")` 在 wrapper 类上查找 → `NoSuchMethodException: com.mojang.blaze3d.systems.GpuDevice.directStateAccess()`。`IndirectDrawManager.<init>` `new OitFramebuffer(...)` 触发 `<clinit>`，engine 创建即崩（进世界首个 light update 经 `VisualizationManagerImpl.lateInit` 创建 engine），与世界内容无关。崩溃报告：`neoforge/run/crash-reports/crash-2026-08-02_20.07.30-client.txt`、`crash-2026-08-02_20.23.33-client.txt`。其余 blaze3d 内部接触点（`GlTextureView` 强转）在 26.1.2 仍成立（public 具体类），此反射假设是唯一已爆点。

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

## C 组委托：runClient 解锁前置（2026-08-02 决策更新）

**决策**：C 组完成前 runClient 进世界崩溃是**默认接受的预期状态**；不做单点补丁（如 C10 两步反射最小修复），解锁 runClient 的正确路径就是 C 组委托落地本身。验证闭环在此期间收缩为 `:common:test` + runTest/runTestCompat 双审计（不进世界、不创建 engine，不受 C10 崩溃影响）。

- 26.1.2 适配期累积的 blaze3d 内部结构反射假设（OitFramebuffer C10 已爆，见第 5 节）随 C 组"实现换底"整体消除；单点补丁只增加临时分支上的适配碎屑，官方迁移完成后同样废弃
- C3/C6 挂 RenderPass，在 C9 前物理上无法落地（半委托死代码风险）
- C9 是 C4+C8+C6+C3 的汇合点，重写面 ≈2000+ 行，OIT 四阶段拆 pass 是最大雷区（依赖 NeoForge NonExhaustiveEnum 扩展，未原型验证）
- **实施起点**：C10 DSA 修复先行（runClient 解锁前置，OIT 因浮点格式墙无法 RenderPass 化，C10 最终形态=裸 GL + 两级反射修 DSA 获取，见下节硬墙）；随后 C9 原型垂直切片（RenderPipeline 实例驻留 + 实例 texel buffer + RenderPass 绘制）
- **文档同步**：MIGRATION_26.1.2.md C 组状态标注需从"确认"修正为"待 C9 原型，runClient 阻断中"，避免文档与代码事实不符（✅ 已完成：2026-08-05 全量修订，C 组状态与落地事实对齐）

## C9 原型垂直切片方案（2026-08-02 调研产出，垂直切片已落地 24e5bae2，⚠️ 进世界验证失败）

### 委托链路已验证（MC 26.1.2 源码实证，无不确定项）

1. **RenderPass 完整 API**：`device.createCommandEncoder().createRenderPass(label, colorView, clearColor, depthView, clearDepth)` + `setPipeline` + `bindTexture(name, view, sampler)` + `setUniform(name, GpuBuffer/Slice)` + `setVertexBuffer(0)` + `setIndexBuffer` + `drawIndexed(baseVertex, firstIndex, indexCount, instanceCount)` + `drawMultipleIndexed`；MC 区块渲染 `ChunkSectionsToRender.renderGroup`（L30-66）是批量实例化绘制的黄金参考（pre-recorded draw 列表 + `Draw` record 的 uniformUploaderConsumer 按 draw 上传 UBO slice）
2. **TEXEL_BUFFER 官方先例**：`RenderPipelines.CLOUDS_SNIPPET`（L102，RED8I texel buffer + `DefaultVertexFormat.EMPTY`）；GlCommandEncoder L514-523 校验（整 buffer、必须 TextureFormat）；`UniformType` 是 `@NonExhaustiveEnum`（reason 注明 SSBO/StorageTexelBuffer may be added）
3. **precompilePipeline(pipeline, shaderSource)**：GpuDevice 公共 API（L182）；`ShaderSource` 是函数式接口 `String get(Identifier, ShaderType)`——可拦截任意 shader id 返回自定义 GLSL，Flywheel 的 PipelineCompiler DSL 产物无缝接入（A6/C8 链路成立）
4. **FrameGraphSetupEvent**：NeoForge 事件提供 `builder` + `LevelTargetBundle`（main/translucent/itemEntity/particles/weather/clouds/entityOutline 的 `ResourceHandle<RenderTarget>`）+ `renderTargetDescriptor`（C12 入口；A7 已用 AfterOpaqueFeatures，原型阶段复用该事件点创建 RenderPass）
5. **RenderPipeline.Builder 完整**：location/vertexShader/fragmentShader/ShaderDefines/samplers/uniforms(UNIFORM_BUFFER|TEXEL_BUFFER+TextureFormat)/ColorTargetState/DepthStencilState/PolygonMode/cull/VertexFormat+Mode/stencilTest(Neo)；VertexFormat 元素可 `register`（POSITION FLOAT3/COLOR UBYTE norm4/UV0 FLOAT2/UV1 SHORT2/UV2 SHORT2/NORMAL BYTE norm3），InternalVertex 布局可表达

### 硬墙（决定 C10 边界，已坐实）

- **TextureFormat 仅 6 种**（RGBA8/RED8/RED8I/DEPTH32/DEPTH24_STENCIL8/DEPTH32_STENCIL8；后两个是 Neo patch 直加，非运行时扩展机制——`NonExhaustiveEnum` 只是标注注解）；**无 RGBA32UI/R32F/RGBA16F**
- 实例 texel buffer：现用 GL_RGBA32UI（16B/texel，`BufferTextureInstanceComponent` 每实例按 16B texel fetch + `u{idx}.xyzw` 取 uint32）→ 委托后改用 **RED8I（1B/texel，整数格式配 usamplerBuffer，官方云渲染先例 `RenderPipelines.CLOUDS`）**，每 uint32 拆 4 texel 位组装（掩码去符号位后移位拼接），拆包生成器已改造（`texelFetch(...).r` 逐 texel + `uint(t & 0xFF) | ... << 8/16/24`）；InstancedLight 的 R32UI lut/sections 同改（R8I + shader 位组装）。注：最初调研结论写 RGBA8（4B/texel），实测归一化格式配整数采样器存在驱动兼容风险，已修正为 RED8I
- **OIT 浮点纹理（RGBA16F/R32F）TextureFormat 无法表达 → OIT 四阶段无法 RenderPass 化，C10 最终形态 = OitFramebuffer 保持裸 GL 手搓 + 修 DirectStateAccess 获取（两级反射：`GpuDevice.backend` 字段 → `GlDevice.directStateAccess()`，惰性缓存）**——C 组计划内项，同时是 runClient 解锁前置

### 垂直切片改动面（已全部落地 24e5bae2，⚠️ 代码审查发现 5 处阻断）

1. ✅ **C10 DSA 修复**（e5f11cf7，runClient 解锁前置）
2. ✅ **VertexFormat 映射**：InternalVertex.VERTEX_FORMAT（MC 元素，_flw_a* 名）+ vertex_input_instancing.vert（ivec2）
   - ⚠️ **阻断**：`PipelineCompiler.createStitcher` L133 硬编码 float 版 `LAYOUT_SHADER`，ivec2 版未接入 → overlay/light 整数属性以 vec2 读取，值错误
3. ✅ **管线定义层**：FlwPipelines（PipelineProgramKey+Material → RenderPipeline；uniforms/samplers/状态映射；OIT 变体拒绝）
4. ✅ **编译层**：Compilation/ShaderCache 纯拼装源码模式 + FlwShaderSource 接入 precompilePipeline；PipelineCompiler.createStitcher 与 GL 路径共享组件链
   - ⚠️ **阻断**：`FlwPipelines.compile()` 从未调用 `precompilePipeline(pipeline, shaderSource)` → 渲染时 cache miss 走 defaultShaderSource → 无法解析 `flywheel:` shader ID
5. ✅ **实例数据**：TextureBuffer 统一 R8I；BufferTextureInstanceComponent/light.glsl RED8I 位组装
   - ⚠️ **阻断**：CPU 侧 `InstancedInstancer.instanceStride = align16(byteSize)` vs shader 侧 `byteSize`，RED8I 无对齐要求，instance≥1 数据错位
6. ✅ **顶点/索引**：MeshPool/IndexPool 增 GpuBuffer 副本（GL 路径保留，indirect 共用）
   - ⚠️ **阻断**：全部 7 处 `createBuffer` 缺 `USAGE_COPY_DST`（MC `GlCommandEncoder.writeToBuffer` 无条件校验 usage&8）
7. ✅ **绘制**：InstancedDrawManager.render → RenderPass（createRenderPass/bindDefaultUniforms/setVertexBuffer/setIndexBuffer/drawIndexed）；OIT/crumbling 当时未委托（C10 范围）跳过并记日志——**均已接回**（OIT 裸 GL 见落地表 #16；crumbling RenderPipeline 委托见落地表 #17）
   - ⚠️ **阻断**：`Uniforms.bindToPass(pass, encoder)` 在 RenderPass 内调用 `encoder.writeToBuffer` → MC 禁止 pass 内 writeToBuffer
8. ✅ **UBO**：UniformBuffer.uploadGpu + Uniforms.bindToPass（GpuBuffer + setUniform；fog 由 MC bindDefaultUniforms 的 Fog 块覆盖）；C3 完整委托（DynamicUniforms）留待铺开阶段

### 原型验收

**验收条件**：runClient + testModelMod 齿轮 solid 渲染正确；`:common:test` 全绿；runTest/runTestCompat 双审计通过（已跑）。通过后按依赖链全面铺开（C4/C8/C13/C3/C6 → C12 FrameGraph pass 化）；INDIRECT 后端已移除（官方实验性后端，2026-08-04，见落地表 #14，`flywheel:indirect` 保留 API 兼容指向 INSTANCING），不再维持 D1 手搓。

**⚠️ 部分通过（2026-08-03）**：ac335ea2 修复上方 5 处阻断 + testModelMod 物品模型适配后，进世界仍无齿轮输出（visualCount>0）；进一步排查定位到另外三处根因（配置解析、indirect 默认选中、GLSL 采样器类型 + 光照 uniform 缺绑），全部修复后齿轮可渲染并旋转（draws=1、instances=12、零编译错误、零 fallback）。**但“渲染正确”未完全达成**：光照存在质量缺陷（阴影随旋转体转、非世界固定，疑似模型空间烘焙着色），需坐实根因并修复后重新验收。根因链见第 9 节。**后续已修复（b8a6c8ef/57f28eb1，2026-08-03）**：光照缺陷根因为 26.1.2 `DefaultVertexFormat.BLOCK` 移除 NORMAL 元素导致法线读成垃圾（MeshEmitter 补自定义含 NORMAL 格式）；视角摇晃位移为相机后处理投影不再传参（捕获最终投影）。runClient 实测（Sodium/Iris 同载）光照世界固定、无相对位移，**“渲染正确”验收达成**。

## 测试影响与放宽授权（2026-08-02 确认）

- **common/src/test 单测系列**（17 测试类，`./gradlew :common:test`）：四个修复项与被测对象（MaterialRenderState/LightLut/DrawManager/LightStorage/ReferenceCounted/CpuArena/TransferList/ScatterList/MaterialEncoder/CommonCrumbling）零交集，不会导致失败，**无需放宽**；每步改完跑 `:common:test` 自检（秒级反馈）
- **runTest/runTestCompat mixin 审计**（CI test job）：仅 A7 涉及一个新注入点（extractVisibleEntities 内 entitiesForRendering 过滤，锚点已源码坐实），仍按约定 `require = 0` 保底——注入失败也不会让 audit 崩；**不动 CI 工作流与 testMod 审计逻辑本身**
- **runClient 进世界验证**：（2026-08-04 起过期——C 组已全部落地、runClient 闭环已恢复，见实施顺序第 7 项）C 组完成前不纳入验证闭环（进世界即崩为预期，见 C 组决策节）；A7 实体跳过与生命周期重挂的运行时验证、testModelMod 渲染验证均待 C 组落地后一并恢复——✅ 已恢复（C9 验收达成后齿轮渲染实测通过）
- **japicmp API 棘轮**（CI build job）：四项修复均不改 api 包签名，不影响白名单，棘轮原样保留

## 实施顺序与依赖

1-4 已完成（见落地状态表）。后续按 C 组依赖链推进：

5. **C9 原型验证**（OIT pass 拆分 + RenderPipeline 实例驻留）——C 组总前置 ✅ 已完成（b8a6c8ef 光照 + 57f28eb1 视角矩阵后验收达成）
6. **C9 → C4+C8+C13 → C3/C6**（按依赖链：C3/C6 → C9 → C4+C8 → C13）——**C4/C8/C13 已完成**（2026-08-03）：C4/C8 委托主体随 C9 落地，本批补上 C13 与 C4 的 **mapBuffer 持久映射零拷贝**（全库上传点统一 mapBuffer 直写，C13 现成 TODO 关闭）；C8 用 precompilePipeline 确认完成，GL 程序路径仅 OIT/indirect（D1 保留）。**C3/C6 已完成**（2026-08-03）：C3 全局 UBO 写入做成配置项 **`uniformWriterMode`**（默认 RAW=raw 指针无分配低帧更稳，可选 STD140=MC Std140Builder——实测 std140 有轻微 low 帧劣化故默认改回 RAW 并保留 STD140 选项，顺带修复手算 SIZE 低估 LevelUniforms 112→116）；材质块上传做成配置项 **`materialUploadMode`**（默认 BUFFER=单 buffer mapBuffer 无 fence，可选 RING_BUFFER=DynamicUniformStorage 环形 UBO——实测默认 RING_BUFFER 有 fence 同步点拉低 low 帧故默认改回 BUFFER）；C6 确认 instancing 路径已用 SamplerCache + bindTexture（随 C9），TextureBinder 仅 indirect/D1 保留。**C7/C11 已完成**（2026-08-04）：C7 ShaderSources 委托 GlslPreprocessor（`#include`→`#moj_import`，import 展开扁平源，SourceComponent DSL 保留）；C11 LevelAttached → NeoForge `AttachmentHolder`（注册 AttachmentType 存 VisualizationManagerImpl，经 FlwImplXplat 暴露；**getData 热路径 dev 校验经插桩模拟确认无劣化**；卸载 LevelEvent.Unload 显式 delete+removeData；删除 LevelAttached）。**C5 + indirect 后端清理已完成**（2026-08-04）：instancing 纹理已 MC 原生；**INDIRECT 指向 INSTANCING（保留 `flywheel:indirect` 注册，API 兼容）**；移除整个 indirect 后端（IndirectDrawManager/IndirectPrograms/OitFramebuffer）+ GlBuffer 并行缓冲（MeshPool/IndexPool vbo/ebo）+ GlVertexArray/GlFence/GlPrimitive/GlTexture/TextureBuffer/GlException/GlError 死代码（决策依据：官方设计中 INDIRECT 即实验性——后端配置仅 OFF/BATCHING/INSTANCING 无 INDIRECT、官方主推 instancing、PR #289 显示其曾是 Intel 兼容麻烦源；26.1.2 framegraph 下 raw GL 无法绑定渲染目标、非功能性，迁移≈重写；且 MC 26.1.2 自带优化使 INDIRECT 反而可能劣化（接口变动致取值麻烦），收益不确定；本非官方分支移除合理，真需要可等官方决策）。**C12 已完成**（2026-08-04：`uploadTiming` 配置项，默认 AFTER_OPAQUE；FrameGraph 独立 pass 路线因时序结论放弃——pass 排在 clear 前内容被清除，见 C12_FRAME_GRAPH_26.1.2.md 第八节）；~~C10 OIT 保持（OitPrograms 编译、instancing 跳过 OIT 绘制）~~ **C10 OIT 已接回**（2026-08-04，见落地表第 16 项）
7. C 组落地后恢复 runClient 闭环：testModelMod 进世界渲染验证 + A7 实体跳过/生命周期运行时验证（含 Sodium/Iris 同载）✅ 已恢复（C9 验收达成后齿轮渲染实测通过，A7 的 afterEntities 事件随齿轮绘制隐式验证）

每步独立提交（AGENTS.md 工作流规则：迁移/改动按模块分批，每步独立提交）；改动渲染路径或 mixin 后必须跑 `:neoforge:runTest` + `:neoforge:runTestCompat` 双审计。

## 风险与缓解

- **C14 常量选择**：Nether 变体与 `cardinalLightType` 分支错配会导致下界光照异常——修复后双审计 + 进世界验证下界光照
- **A7 事件点渲染时序**：拦截锚点已坐实（extract 阶段过滤 + AfterOpaqueFeatures 事件）；双审计已过；进世界运行时验证（含 Sodium/Iris 同载）✅ 已恢复（C9 验收达成后齿轮渲染实测通过，A7 的 afterEntities 事件随齿轮绘制隐式验证）
- **B1 映射语义漂移**：ChunkSectionLayer 三层（SOLID/CUTOUT/TRANSLUCENT）与 RenderType 多类型非一一对应——对照 MC `renderer.rendertype` 与 Create 实际使用的图层，避免材质错配
- **C 组决策的文档同步**：MIGRATION_26.1.2.md C 组状态标注——✅ 已同步（2026-08-05 全量修订：C1-C14 状态与落地事实对齐）

## Rejected Alternatives

- **C9 Instancing 整体委托 RenderPass（旧记忆结论）**：被 C9 格式墙（TextureFormat 无 RGBA32UI）推翻——实例数据 buffer 必须自研创建，只能"部分委托"（绘制调用），非整体；且 OIT 拆分未原型验证，连锁回归面最大
- **C 组全部委托（简洁视角）**：忽略依赖链（C3/C6 挂 RenderPass）与 C9 风险，会写出半委托死代码
- **只修 C14 其余全延后（最小改动视角）**：漏掉 A7 实体渲染拦截（Create 实际功能缺失），不满足"API/Lib 全通给 Create 调用"的目标
- **委托 Lighting UBO（C14）**：Flywheel 是裸 GL 路径，读 GPU 侧 GpuBufferSlice 反读更重，常量复制更简且零风险
- **A7 实体跳过走 submit/存储层或 NeoForge 声明式钩子**：`EntityRenderState` 无 Entity 回指，submitEntities/SubmitNodeStorage/`ExtractLevelRenderStateEvent` 均无法按 `skipVanillaRender(entity)` 谓词过滤；`SubmitCustomGeometryEvent` 是 VertexConsumer 顶点流接口接不了裸 GL 引擎——extract 阶段过滤 `entitiesForRendering()` 是唯一干净锚点
- **A7 注入 main pass lambda（`lambda$addMainPass$1`）重挂生命周期**：AGENTS.md 警示的 lambda 序号漂移雷区；NeoForge stage 事件是稳定 API 且语义与 1.21.1 锚点精确对应
- **C10 两步反射最小补丁（`GpuDevice.backend` 字段 + `GlDevice.directStateAccess()`，~25 行即可解锁 runClient）**：技术上成立，但属于在临时分支上累积适配碎屑——C 组落地后该补丁同样废弃，且单点修复不消除 C 组其余 blaze3d 内部假设的运行时风险；决策为 C 组完成前接受 runClient 崩溃（2026-08-02）
