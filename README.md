<div align="center">
<img src=".github/logo.png" alt="Logo by jnix" width="250">
<h1>Flywheel</h1>
<h6>Reinventing the wheel so you don't have to.</h6>
<a href="/LICENSE.md"><img src="https://img.shields.io/github/license/dalizi2333/Flywheel-AIC?style=flat&color=900c3f" alt="License"></a>
<br>
</div>

> **⚠️ AIC 26.1.2 非官方 Alpha 分支**
>
> 本仓库是 Flywheel 面向 **AIC（AsyncIndustrialCore）** 的临时分支，已迁移至 Minecraft 26.1.2 / NeoForge 26.1.2.53-beta（A/B/C/D/E 迁移全部落地、渲染验收通过）。
> 由于 `ResourceLocation` 改名为 `Identifier`，**API 与官方版二进制不兼容**（属永久性基线差异，japicmp 棘轮已确认无新增不兼容）。
> **Alpha 状态：非官方发布版，仅供 AIC 及协作者使用。** 官方项目见 [Engine-Room/Flywheel](https://github.com/Engine-Room/Flywheel)。

### 下游模组开发指南（CurseMaven）

适用于 Minecraft 26.1.2、NeoForge ModDev、Java 25。YSM-AIC、TaCZ-AIC 等下游编译时只需引入 Flywheel-AIC 主模组。当前工作树用于构建 GUI SDK，需要 GPU 扩展时请使用 [AIC GUI 宿主分支](https://github.com/dalizi2333/Flywheel-AIC/tree/26.1.2/aic-gui-hosts) 的模组产物。**当前尚无公开文件 ID**，联调可直接用下面的本机命令。

1. 复制 [flywheel-consumer.gradle](standalone/webui/sdk/flywheel-consumer.gradle) 到下游项目的 `gradle/`，在应用 Java 和 ModDev 插件后引入。移除原先指向同级仓库的 Flywheel 文件依赖和路径检查。

   ```groovy
   apply from: 'gradle/flywheel-consumer.gradle'
   ```

2. 在下游模组目录运行以下命令。编译和专服无需 GUI。可选的 [GUI SDK](standalone/webui/sdk/README.md) 可在本仓库的 `standalone/webui` 下用 `./gradlew guiSdkZip` 构建，产物在 `build/distributions/`。

   ```bash
   ./gradlew compileJava -PflywheelJar=/path/to/flywheel-aic.jar
   ./gradlew runClient -PflywheelJar=/path/to/flywheel-aic.jar -PguiSdkZip=/path/to/Flywheel-AIC-GUI.zip
   ```

3. 文件发布后，在下游的 `gradle.properties` 提交固定版本的数字 ID。按 [CurseMaven 说明](https://www.cursemaven.com/) 从 CurseForge 项目页获取项目 ID，从具体文件页 URL 获取文件 ID。下面均为占位符。若 SDK 没有可解析的独立文件，删掉第二项并继续使用本机 ZIP。

   ```properties
   flywheelCurse=<主模组项目ID>:<主模组文件ID>
   guiSdkCurse=<SDK项目ID>:<SDK文件ID>
   ```

   脚本将第一项解析为 `curse.maven:flywheel-aic-项目ID:文件ID`。第二项仅由客户端开发任务解压到 `build/flywheel-gui/lib`，不进入模组类路径。设置本机参数时会覆盖对应的远端文件。若项目只允许在 settings.gradle 声明仓库，把脚本的 repositories 块移入 dependencyResolutionManagement。

4. 在下游的 `META-INF/neoforge.mods.toml` 声明必需依赖。将 `ysm_aic` 换成自己的模组 ID，按实际使用的 API 选择版本范围。

   ```toml
   [[dependencies.ysm_aic]]
   modId="flywheel_aic"
   type="required"
   versionRange="[1.0.7.6,1.1)"
   side="BOTH"
   ```

CurseMaven 不会根据 NeoForge 元数据递归安装其他 Mod。下游使用的其他依赖要分别声明，并在 CurseForge 发布文件时标注必需关系。客户端与专服各安装一份 Flywheel-AIC，它同时提供 `flywheel` 和 `flywheel_aic`。不要内嵌 Flywheel、重复安装官方版，或把 GUI 的 Graal 运行库放进 `mods`。

### Flywheel GUI

NeoForge 客户端从现有 Flywheel-AIC 依赖使用 [BundledPage](common/src/api/java/dev/engine_room/flywheel/api/gui/BundledPage.java)。在 `standalone/webui` 执行 `./gradlew guiSdkSmoke` 构建并验证共享运行库。各模组提供自己的页面和操作处理器。详见[客户端接入](standalone/webui/sdk/README.md)、[已验证的 Web 能力](standalone/webui/COMPATIBILITY.md)和 [Stage 旧项目迁移](standalone/stage/README.md)。常规渲染和专用服务端无需加载 GUI 运行库。

### 桌面应用与渲染库

在仓库根目录执行 `./gradlew -p standalone desktopLibraries`，可独立构建 Java 21 渲染 API 和 OpenGL 后端。通过 `./gradlew -p standalone publishToMavenLocal` 发布到本机 Maven 仓库。YSM 模型、TaCZ 部件和 Colorwheel 着色器各有独立的可选库。

- [模块边界、配套 Fork 分支和依赖坐标](standalone/MODULES.md)
- [Stage、示例宿主与运行验证](standalone/README.md)
- [GPU 物品、手部、会话换肤与专服开发分支](https://github.com/dalizi2333/Flywheel-AIC/tree/26.1.2/gpu-item-vertices)

本分支的桌面构建与 NeoForge 构建相互独立。下文的 Alpha 使用说明适用于 Minecraft 模组。

### 项目介绍

Flywheel 的目标是为模组开发者提供工具，使其不必再为 Minecraft 老旧渲染引擎的性能与限制操心。
引擎为实体与方块实体渲染提供统一的 GPU 实例化路径，开发者可以自定义实例格式并编写着色器来消费数据，
并借助自定义着色器加载与模板系统隐藏 CPU/GPU 交互的细节。

### 测试本 Alpha

环境要求：JDK 25（NeoForge 26.1.2.53-beta 由构建自动提供）。

```bash
./gradlew :neoforge:runClient
```

- 自动加载 **Sodium + Iris** 与 **test model mod**（`compatMain` source set）。
- 游戏中：获取 `flywheel_testmodelmod:test_model` 物品并右键，生成由旋转齿轮 visual 驱动的盔甲架
  （实例化渲染 + 世界空间光照）。
- 渲染调试：`/flywheel debug shader <mode>`，mode 取
  `off | normals | instance_id | light_level | light_color | overlay | diffuse | model_id`。
- 验证命令：
  - `./gradlew :common:test` —— 单元测试
  - `./gradlew :neoforge:runTest` + `./gradlew :neoforge:runTestCompat` —— mixin 审计（无/有 Sodium/Iris）
  - `./gradlew :common:japicmpApi` —— 相对官方 1.21.1 基线的 API 兼容性检查

### 渲染配置选项

客户端配置文件 `neoforge/run/config/flywheel-client.toml` 的 `[flw_backends]` 段提供五个 26.1.2 迁移
新增的渲染配置开关（默认均为性能优先，改后重启游戏生效）：

| 配置项 | 默认值 | 可选值 | 说明 |
|---|---|---|---|
| `materialUploadMode` | `BUFFER` | `BUFFER` / `RING_BUFFER` | 每 draw 材质块上传方式。`BUFFER`=单个持久 GpuBuffer + mapBuffer（无 GPU fence 同步，low 帧更稳）；`RING_BUFFER`=MC `DynamicUniformStorage` 环形 UBO（复用 MC 原生机制，但每帧有 fence 同步点，实测会拉低 low 帧） |
| `uniformWriterMode` | `RAW` | `RAW` / `STD140` | 全局 UBO（frame/options/player/level）写入方式。`RAW`=raw 指针直写（无分配、无对齐算术，low 帧更稳）；`STD140`=MC `Std140Builder`（复用 MC 原生 std140 机制，实测有轻微 low 帧劣化） |
| `uploadTiming` | `AFTER_OPAQUE` | `AFTER_OPAQUE` / `FRAME_START` | 上传/绘制调度（C12）。`AFTER_OPAQUE`=afterEntities 融合路径（上传+绘制单 encoder，严格等价 dev-aic 基线）；`FRAME_START`=FrameGraphSetupEvent 提前上传（拆分路径，实测约 4% 劣化，保留可选） |
| `enableOit` | `false` | `true` / `false` | 真 OIT（`ORDER_INDEPENDENT` 材质的裸 GL 四阶段）开关。关闭时 `ORDER_INDEPENDENT` 降级为完全不透明走 RenderPipeline 委托（零额外开销、无撕裂，2026-08-10 定调契约）；开启恢复真 OIT（约 0.5ms 全屏 GPU 开销 + 帧同步代价，详见下节 C10） |
| `oitBackend` | `AUTO` | `AUTO` / `NATIVE` / `EMBEDDED` | 仅 `enableOit=true` 时生效的 OIT 后端选择。`AUTO`=按环境自动（无 Iris→`NATIVE`，Iris+兼容 shaderpack→`EMBEDDED`）；`NATIVE`=Flywheel 原生 OitFramebuffer，Iris+shaderpack 下嵌入点侧不启用、`ORDER_INDEPENDENT` 降级为完全不透明（显式选择，非缺陷）；`EMBEDDED`=嵌入点 OIT（IrisOitFramebuffers 四阶段，mellow 单秩 4 层 + Bliss 双秩扩展；pack 未声明 `oit` 时嵌入点不启用、同样降级为完全不透明），无 Iris 时本项被原生路径忽略 |

> 说明：`STD140` / `RING_BUFFER` 为"复用 MC 原生能力"的可选路径，默认关闭以换取更稳的 low 帧；
> 需要对比或追求 MC 原生兼容性时可手动开启。

### C7 shader 加载委托（GlslPreprocessor）✅ 已合入主线

- 状态：已合入 dev-aic 主线（`99a62cb6`，2026-08-04），是当前默认 shader 加载路径（非可回退实验项）；R3/R4 评审修复随 `1db5b916` 合入。
- 内容：把 shader 的 `#include` 改成 MC 的 `#moj_import <flywheel:X>`，`ShaderSources` 委托
  `GlslPreprocessor` 做 import 展开为扁平源（`SourceComponent` DSL 保留用于程序化组件）。
- 基线（合入前，`26.1.2/dev-aic`）：CaChyOS / RTX3060 12G / i7 13900HX，AFK 30fps 恢复后
  **Low 帧稳定 710+，平均 1220+**。C7 是加载期改动（资源重载时执行，非每帧），不影响帧率。

### 后端说明（2026-08-04）

- **INSTANCING** 是唯一活跃后端（GPU 实例化，已委托 MC RenderPipeline）。
- **INDIRECT**（compute cull + glDrawElementsIndirect）在 26.1.2 framegraph 下非功能性（raw GL 无法绑定渲染目标），已移除其专属代码；`flywheel:indirect` 注册项保留作 **API 兼容，实际指向 INSTANCING**。
- 顺带清理了 indirect 死后端遗留的 GlBuffer 并行缓冲（MeshPool/IndexPool vbo/ebo）、GlFence/GlPrimitive/GlTexture/GlException/GlError 死代码；**GlVertexArray / TextureBuffer 已按 C10 部分恢复**（仅 OIT 裸 GL 段使用，见下节）。

**为什么移除 INDIRECT（决策依据）**：

1. **官方设计中 INDIRECT 即实验性**：官方后端配置只有 `OFF / BATCHING / INSTANCING` 三档，**INDIRECT 不在其中**；官方主推 instancing 路径，indirect 在官方仓库里长期少人使用，PR #289 等记录显示它曾是 Intel 兼容问题的来源。
2. **26.1.2 下非功能性**：MC 26.1.2 渲染走 framegraph（RenderPass 体系），INDIRECT 依赖 raw GL（SSBO + glDrawElementsIndirect）无法把渲染目标挂进 RenderPass，迁移到可用状态接近重写（接口变动导致部分取值也变得麻烦）。
3. **Minecraft 自带优化使 INDIRECT 反而可能劣化**：26.1.2 的 GpuDevice/framegraph 是完整的声明式 GPU 抽象，自带大量优化；对比已委托 RenderPipeline 的 INSTANCING，INDIRECT 的 raw GL 优势几乎不剩，迁移成本高、收益不确定——甚至可能更慢。
4. **本分支是非官方分支**：INDIRECT 保留与否不影响 AIC 的功能与性能验收，移除是合理取舍；真需要 INDIRECT 可等官方完成 26.1.2 迁移后的决策，届时从官方分支跟进。

### C10 OIT 说明（2026-08-04，2026-08-11 更新）

- **OIT 材质（`Transparency.ORDER_INDEPENDENT`）默认不支持真 OIT**：26.1.2 的 `TextureFormat` 仅 6 种、无 RGBA16F/R32F，OIT 四阶段 MRT 与 `blend MAX` 在 RenderPipeline 中无法表达，C10 以裸 GL 段接回（OitFramebuffer 浮点 MRT + 自研 VAO/texel 绑定 + `GlBufferAccessor` 取 MC `GpuBuffer` 原始句柄）——这是委托原则的**计划内硬墙例外**。**但 runClient 实测真 OIT 四阶段在 26.1.2 高帧率下有 ~0.5ms 全屏 GPU 开销 + 无帧同步 fence 下的撕裂**（glFinish 同步后 1210→750fps），故默认**不支持真 OIT**：`BackendConfig.oitEnabled`（`flywheel-client.toml` 的 `flw_backends.enableOit`，默认 `false`）关闭时，ORDER_INDEPENDENT 材质**降级为完全不透明**走 RenderPipeline 委托路径（2026-08-10 定调：降级为 TRANSLUCENT 的"半透明混合+不透明深度"混合态排序必错且无法与原版 translucent 同 pass 排序，只会产生"透过看消失/变亮"伪影；完全不透明是可预期正确的保底。API 契约已随定调修订：`Transparency.ORDER_INDEPENDENT` javadoc 明确"不支持 OIT 时按不透明渲染"）——零额外开销、无撕裂；近不透明材质（默认 OIT 齿轮）视觉等价，显式半透明材质（如 testModelMod 红方块 alpha=0.5）实心化但可预期。真 OIT 代码保留，配置开启时恢复。
- **维护预期**：本临时分支使命结束后**不会积极维护**该自研裸 GL 段；真 OIT 的效率优化（scissor 作业区域限定/半分辨率缓冲/格式降级）**留给官方**（若未来 NeoForge 通过 `@NonExhaustiveEnum` 扩展 `TextureFormat` 浮点格式，OIT 纹理创建与 composite 后处理可局部接回 RenderPipeline，届时 C10 应能**整体委托原生能力**）——需维护时从本分支跟进即可。
- **Iris 嵌入点侧（2026-08-08）**：1.21.1 下 flywheel/colorwheel 对 Iris 的 OIT 支持**一团浆糊**——实测已测试的多个 shaderpack（mellow/Bliss/Solas 等）**没有一个能完美支持 OIT 内容**（testModelMod 红蓝方块：缺 `clrwl_gbuffers_translucent` 直接跳过渲染、或有程序也表现不完美）；而这些 pack 对**原版染色玻璃的 OIT 是正常的**——根因在 flywheel/colorwheel 对 pack OIT 路径的接入，而非 pack 自身。嵌入点 OIT 同样**不积极维护**，以"能用、不回归"为限，深度完善交给 flywheel/colorwheel 上游去头疼。降级契约与原生路径一致（2026-08-11 对齐）：嵌入 OIT 未启用（配置关闭/pack 不支持）时 ORDER_INDEPENDENT 材质**降级为完全不透明**渲染，不走半透明混合。
- **2026-08-05 委托推进**：系数纹理 2D_ARRAY → 4×2D 重构 + **composite 全屏 quad 已委托 RenderPipeline/RenderPass**（OitTexture 桥包装浮点纹理 + 自编译 composite 管线）——五阶段中第 2 个委托点（depthRange 的 blend MAX 与几何段 MRT 仍裸 GL）。**已知现象**：真 OIT 首次进世界时惰性编译（composite 管线 + 裸 GL harness）阻塞首帧，一次性成本（后续进世界无差异）；预热到资源重载阶段会被 MC 的 shaderCache 清理失效，故保留惰性。
- **crumbling 采样器行为变更**：裂纹纹理 sampler 从 CLAMP_TO_EDGE 改为 REPEAT（与 1.21.1 默认参数对齐，修复 UV 越界模型裂纹不可见）——UV 超出 [0,1] 且边缘不透明的既有模型裂纹表现从钳制变平铺（常规模型无影响）。
- **⚠️ OIT 的 bug 清单（实测血泪，1.21.1 同源）**：
  - **crumbling 裂纹在 OIT 材质上完全不渲染**——嵌入点 crumbling shader 硬编码 `OitMode.OFF`，OIT 材质组合编译失败被静默跳过；同方块换 SOLID 材质立刻有裂纹（testModelMod 因此专门加了 SOLID 铜柱齿轮当对照基准，OIT 铁柱齿轮挖了没反应）。
  - **雾效不生效**——OIT 材质的视觉在雾中不随距离淡出（`flw_fogFilter` 恒等实现），同场景 SOLID 材质正常淡出。
  - **嵌入管线多处硬编码 OIT off**，预期是惊喜，不是半透明。
  - **几乎零下游使用**——每个试过 OIT 的集成最终都 revert、workaround 或偷偷换成 `SOLID_BLOCK`。
  - **结论**：能用 `Materials.SOLID_BLOCK` 就别碰 OIT，除非你热爱凌晨两点调试着色器（README 吐槽同款）。
- **2026-08-10 遮挡语义修复与已知限制**：
  - **composite 深度写入恢复（C1）**：26.1.2 移植误写 `depthMask(false)`（1.21.1 官方是 `depthMask(true)`），OIT 深度不进主缓冲 → 后方 MC 透明（玻璃/云）叠上来"变亮"。已恢复为官方语义：**真 OIT 开启且 `improvedTransparency:false` 时，OIT 方块正确遮挡/透过后方的原版透明物**（runClient 实测：铁齿轮挡玻璃/云 ✓，透过玻璃看铁齿轮 ✓）。
  - **`improvedTransparency:true`（fabulous）下的取舍**：OIT 深度写在 itemEntity 合成目标（MC 主 pass 在 AfterOpaqueFeatures 后 `copyDepthFrom(main→itemEntity)` 会覆盖），合成链 `assets/minecraft/shaders/post/transparency.fsh` 按深度排序混合。当前修复 = OIT 段绘制目标透传 itemEntity 合成目标（Q5 draw target 透传，composite 直接画入合成目标，合成链按深度排序混合时拿到 OIT 深度）——**代价是半透明 OIT 方块（如 alpha=0.5）也会硬挡后画的玻璃/云**，无法复刻原版“半透明对半透明”的软混合轮廓。
  - **为什么做不到"0.95 挡 95%"的软轮廓（架构边界，不修）**：原版染色玻璃 false 下"透过近玻璃看到远玻璃轮廓"靠 translucent 层内 `sortQuads` back-to-front 排序 + alpha 混合（软遮挡）；true 下靠深度隔离 + 合成链排序混合。OIT 方块是 `AfterOpaqueFeatures` 的**批量 instancing**（无法与 MC 方块逐块排序），与后画 MC translucent 之间只能硬挡（depth 淘汰，全有全无）或全透（不写深度），**无法表达中间 alpha 的软遮挡**。结论：真 OIT + fabulous 下，OIT 方块对原版透明物要么挡死（当前行为）、要么全透，二选一；需要正确混合请用普通 TRANSLUCENT 材质或关闭 fabulous。
 
 ### Iris 嵌入路径 CUTOUT 说明（2026-08-14，AIC 实测反馈）
 
 - **问题**：带透明像素纹理的面（模型烘焙判为 CUTOUT 材质，如格栅孔纹理）在全部测试光影包（mellow/Bliss/BSL/Complementary Re/Unbound/Solas）下**整面消失**；无光影正常。AIC 熔炉顶/底面实测，详见 `AIC_CUTOUT_EMBED_FIX.md`。
 - **根因**：`FaceBakery.computeMaterialTransparency` 按纹理 UV 区域像素 alpha 判定 CUTOUT → 该面进入独立 CUTOUT mesh；嵌入路径 `IrisProgramCompiler` 对 CUTOUT 定义 `_FLW_USE_DISCARD` → `clrwl_computeDiscard` 按采样色 alpha<0.5 discard——**但 CUTOUT mesh 混入 gbuffers_terrain（不透明通道），光影 terrain fsh 输出的 sampleColor 无 alpha 语义（实测为 0/不确定）→ 整个面被 discard**。
 - **修复（`26.1.2/aic-cutout-embed-fix`）**：嵌入路径对 CUTOUT **不再定义 `_FLW_USE_DISCARD`**，按不透明渲染；原生（非嵌入）路径不受影响，真镂空保留。
 - **副作用（已知）**：嵌入路径下透明像素显示为纹理色（实测被光影 terrain 提亮为**白色**），无光影下仍真镂空。**嵌入路径的 CUTOUT 语义 = 不透明**，与原生路径不一致。
 - **遗留（真镂空需官方决策）**：嵌入点 `EmbedProgram` 无 gbuffers_cutout 程序，且当前 6 个测试 pack 的 clrwl 程序覆盖均无 cutout——CUTOUT 内容只能混入 terrain 不透明通道。**光影下真镂空的规避方案：模型几何镂空**（孔位不生成面，任何渲染路径天然正确）。
 - **建议**：`Transparency` 为 OPAQUE 的 CUTOUT 材质（`CutoutShaders`）在嵌入路径按不透明消费；需要镂空效果请用几何镂空模型，不要依赖纹理 alpha。

### 使用 Qoder 打开项目

本仓库附带 **Repo Wiki**（`.qoder/repowiki/`，含迁移目标、架构决策、API 变更速查等文档）。
建议使用 [Qoder](https://qoder.ai) 打开项目：AI 助手可直接读取 Repo Wiki 与 AGENTS.md 工程约定，
获得项目上下文后再进行构建、调试与代码修改。

### 许可证

MIT —— 见 [LICENSE.md](LICENSE.md)。Fork 自 [Engine-Room/Flywheel](https://github.com/Engine-Room/Flywheel)。
