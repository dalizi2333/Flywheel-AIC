# testModelMod：runClient 渲染验证测试 Mod（存档计划）

> 状态：已规划，待执行。本文件为 2026-08-02 规划会议的存档文档，源计划见
> `~/.config/Qoder/SharedClientCache/cache/plans/testModelMod-render-verification_89c2ac6d.md`。

## 概述

Create 无法在 26.1.2 运行，需独立测试实体验证 Flywheel 渲染。在 `neoforge/src/testModelMod` 新建独立 mod（mod id `flywheel_testmodelmod`）：用 vanilla `ArmorStand` + `SimpleEntityVisualizer` + `AbstractEntityVisual` 渲染一圈持续旋转的带纹理模型，系统属性门控渲染模式（默认关闭 → 现有 CI 审计零影响）。开发在 1.21.1/dev 分支（Loom 工具链）完成并验证，再 cherry-pick 合并到 26.1.2/dev-aic（ModDev 工具链）。**不改动现有 testMod（flywheel_testmod）任何文件**——mixin 审计逻辑原样保留，冲突面最小。

## 关键决策

1. **独立 mod**（用户确认）：新建 `testModelMod` sourceSet + mod id `flywheel_testmodelmod`，与现有 testMod 完全解耦
2. **实体**：vanilla `ArmorStand`（两版本 `EntityType`/`Level.addFreshEntity`/`getSingleplayerServer` API 一致；有 vanilla renderer 兜底，skipVanillaRender mixin 失效只降级不崩溃；免去 EntityType 注册链路的 26.1.2 差异风险）
3. **素材**（用户确认，Create assets 为 All Rights Reserved 禁止复制）：首选**引用 MC 原版资产**（`Models.block(BlockState)` 零资产文件，或 `PartialModel.of(minecraft:block/xxx)`），替换素材只需改 `TestModelIds` 一处；用户提供 MIT/CC0 开源素材时放入 `assets/flywheel_testmodelmod/` 即可
4. **模式门控**：系统属性 `flywheel.testmodelmod.render`，默认关闭 → test/testCompat（26.1.2）与 remapTestModJar/CI（1.21.1）行为不变
5. **run 策略**：不新建 run；1.21.1 在 `setupLoomRuns` 的 client 块加 `property(...)`（与既有 `flw.dumpShaderSource` 同模式）；26.1.2 在现有 client run 加 `loadedMods` + `systemProperty(...)`
6. **渲染验证信号**：每帧旋转（`SimpleDynamicVisual`）+ 带纹理模型（旋转肉眼可见）+ 8 个实体绕玩家一圈 + 周期诊断日志（backend/visualCount/FPS）
7. **跨分支分叉收敛**：唯一 API 差异（1.21.1 `ResourceLocation` vs 26.1.2 `Identifier`）收敛进 `TestModelIds` 单文件；源码用 Java 21 语法（26.1.2 的 Java 25 可编译）；build.gradle.kts 两分支必然分叉，合并时 26.1.2 侧手写

## 阶段 1：1.21.1/dev 分支开发（分支名建议 `1.21.1/dev-testModel`）

### Step 1.1 — buildSrc：`setupTestMod` 支持自定义 classifier
- 文件：`buildSrc/src/main/kotlin/dev/engine_room/gradle/platform/PlatformExtension.kt`（L47-68）
- 现状：`setupTestMod(sourceSet)` 硬编码 `archiveClassifier = "testmod"`，两个测试 mod 产出同名 jar 冲突
- 改动：签名改 `setupTestMod(sourceSet: SourceSet, classifier: String = "testmod")`，`archiveClassifier` 与 `remapTestModJar.archiveClassifier` 用参数；testMod 调用不变（默认值）

### Step 1.2 — 1.21.1 neoforge 构建接线
- 文件：`neoforge/build.gradle.kts`
- 仿照 testMod（L20、L56-58）新增：`val testModelMod = sourceSets.create("testModelMod")`；`transitiveSourceSets` 内 `sourceSet(testModelMod) { rootCompile() }`；`platform { setupLoomMod(...); setupLoomRuns(); setupTestMod(testMod); setupTestMod(testModelMod, "testmodel") }`
- `setupLoomRuns()` 的 client 块内加一行：`property("flywheel.testmodelmod.render", "true")`（开箱即用，免 IDE 手动配置）
- 效果：`testModelModJar` → `build/devlibs/flywheel-neoforge-*-testmodel.jar`，Loom 自动加载进 dev run

### Step 1.3 — mods.toml
- 新建 `neoforge/src/testModelMod/resources/META-INF/neoforge.mods.toml`，仿照 testMod 的（9 行结构），modId 改 `flywheel_testmodelmod`，`modLoader="javafml"`、`loaderVersion="[1,)"`、displayName "Flywheel Test Model Mod"

### Step 1.4 — 源码（3 个新文件，包 `dev.engine_room.flywheel.testmodel`）
- **`TestModelIds.java`**（唯一跨分支分叉点）：
  - `id(String path)`：1.21.1 用 `ResourceLocation.fromNamespaceAndPath("flywheel_testmodelmod", path)`；26.1.2 改为 `Identifier.fromNamespaceAndPath(...)`（合并时单点改写）
  - 集中模型选择常量（如 `SHAFT_MODEL = id("block/test_shaft")`），换素材只改这里
- **`TestModelVisual.java`**：`extends AbstractEntityVisual<ArmorStand> implements SimpleDynamicVisual`（模板：`common/src/vanillin/java/dev/engine_room/vanillin/visuals/ItemDisplayVisual.java`，1.21.1 分支）：
  - 构造：`instancerProvider().instancer(InstanceTypes.TRANSFORMED, Models.partial(TestModelIds.SHAFT_MODEL)).createInstance()`；`PartialModel.of(...)` 的 location 走 `TestModelIds.id(...)`
  - `beginFrame(Context ctx)`：`instance.setIdentityTransform().translate(getVisualPosition(ctx.partialTick())).rotateYCentered(angle).light(computePackedLight(ctx.partialTick())).setChanged()`；`angle = (entity.getId() * 30 + ctx.partialTick() * 60) % 360`（每帧旋转，肉眼可见）
  - `_delete()`：`instance.delete()`（防孤儿实例）
  - 注意：instancer 每帧经 `instancerProvider()` 获取，禁止帧间缓存（`InstancerProvider` 契约）
- **`FlywheelTestModelMod.java`**：`@Mod("flywheel_testmodelmod")`，仅客户端构造逻辑：
  - 若 `Boolean.getBoolean("flywheel.testmodelmod.render")`：
    - `SimpleEntityVisualizer.builder(EntityType.ARMOR_STAND).factory(TestModelVisual::new).apply()`（默认 skipVanillaRender=true；测试存档无其他 ArmorStand，副作用可接受）
    - `NeoForge.EVENT_BUS.addListener((ClientTickEvent.Post e) -> ...)`：tick 计数 ≥40 且 `Minecraft.getInstance().getSingleplayerServer()` 非空时，`server.execute(() -> server.getLevel(Level.OVERWORLD).addFreshEntity(...))` 绕玩家（取客户端玩家位置）半径 3 格 8 个方向各 spawn 1 个 `new ArmorStand(level, x, y, z)`（`setNoGravity(true)`）；`spawned` flag 保证每会话一次；LOGGER 输出 `Spawning 8 test entities`
    - 每 100 tick 输出诊断日志：`backend={BackendManagerImpl.getBackendString()} visualCount={VisualizationManager.get(level).entities().visualCount()} fps={Minecraft.getInstance().getFps()}`（`BackendManagerImpl` 在 main sourceSet，testModelMod classpath 可见；`visualCount` 两分支 API 形态实现时核对，若 1.21.1 不同则仅输出 backend/fps）
  - 否则（默认）：仅 LOGGER.info 加载确认，**零副作用**（CI 审计 run 加载本 mod 无影响）

### Step 1.5 — 素材（默认零资产文件）
- 首选：`TestModelIds.SHAFT_MODEL = id("block/...")` 引用原版模型（如 `minecraft:block/furnace` 等带纹理的单 JSON 模型），或 Visual 构造里直接 `Models.block(Blocks.FURNACE.defaultBlockState())`（`Models.block` 两分支签名实现时核对，1.21.1 若无则退化用 PartialModel 原版引用）
- 用户提供开源素材（MIT/CC0）时：放 `neoforge/src/testModelMod/resources/assets/flywheel_testmodelmod/models/block/` + `textures/block/`，补 `pack.mcmeta`（pack_format 两分支各自适配，属分叉文件），`TestModelIds` 换引用

## 阶段 2：1.21.1 验证

1. `./gradlew :neoforge:runClient`（交互或 `xvfb-run -a`）：肉眼确认 8 个带纹理模型绕玩家旋转、动画流畅；日志出现 spawn 与诊断输出
2. 渲染正常判定标准：① 肉眼：8 个旋转实体环绕玩家 ② 日志：`Active backend: flywheel:indirect` + `visualCount=8` + FPS 正常 ③ `/flywheel debug info`：instancer=1（8 实体共享单 instancer）+ instances=8 ④ 可选 `/flywheel debug shader INSTANCE_ID` 高亮复核
3. 回归：`./gradlew remapTestModJar` 产出含双 testmod jar 正常；无属性运行时 testMod 审计行为不变（devlibs 双 jar 共存无冲突）
4. 提交拆分（中文提交信息，每步独立提交）：① buildSrc classifier 参数化 ② testModelMod 源码+资源+构建接线 ③ 验证结果说明

## 阶段 3：合并到 26.1.2/dev-aic

1. **cherry-pick 策略**（禁止直接 merge：1.21.1/dev 相对共同祖先含大量上游旧代码，merge 会引入海量无关冲突）：
   - cherry-pick ②（源码+资源提交）：`TestModelIds.java` 手改 `ResourceLocation`→`Identifier`；`FlywheelTestModelMod.java` 核对 `ClientTickEvent.Post`/`FMLEnvironment` 等 26.1.2 API（现有 testMod 已示范）
   - cherry-pick ①（buildSrc 提交）：**丢弃**（26.1.2 无 Loom PlatformExtension），改动由 Step 3.2 手写替代
2. **26.1.2 `neoforge/build.gradle.kts` 手写**（两分支结构完全不同，不可 merge）：
   - `val testModelMod = sourceSets.create("testModelMod")`（L19 附近）
   - `named("testModelModCompileClasspath") { extendsFrom(compileClasspath) }` + RuntimeClasspath 同理（仿 L27-33）
   - `neoForge.mods.create("flywheel_testmodelmod") { sourceSet(testModelMod) }`（L127-129 附近）
   - client run（L132-141）加：`loadedMods.set(setOf(mods.getByName("flywheel"), mods.getByName("flywheel_testmodelmod")))` + `systemProperty("flywheel.testmodelmod.render", "true")`
   - test/testCompat run 不动（默认加载全部 mods → testModelMod 无操作模式，审计不受影响）

## 阶段 4：26.1.2 验证

1. `./gradlew :neoforge:runClient`（`xvfb-run -a`）：肉眼确认旋转测试实体 + 诊断日志（判定标准同阶段 2）
2. 必跑双审计：`./gradlew :neoforge:runTest` + `:neoforge:runTestCompat`（Sodium/Iris 下）确认 mixin 审计 + stop 行为不变
3. `./gradlew build publish`（CI 同款）确认无构建回归

## 依赖关系

- Step 1.1（classifier）→ 1.2（两个测试 mod 共存必需）；1.2 → 1.3/1.4（构建接线先于源码编译验证）
- 1.4（TestModelIds）→ 1.5（模型引用目标需存在或原版可达）
- 阶段 2 全部通过 → 阶段 3；阶段 3 完成 → 阶段 4
- 1.21.1 的 1.4 与 1.2 可并行，但提交顺序保持 ①→②

## 风险与规避

| 风险 | 规避 |
|---|---|
| 1.21.1 devlibs 同名 jar 冲突 | Step 1.1 classifier 参数化 |
| 26.1.2 test/testCompat 自动加载 testModelMod 破坏审计 | 渲染模式系统属性门控，默认零副作用 |
| 26.1.2 skipVanillaRender mixin（require=0）注入失败 | ArmorStand 有 vanilla renderer，仅降级为双重渲染不崩溃；诊断日志 visualCount 对比实体数可察觉 |
| 26.1.2 `Entity.noCulling` 已删（AbstractEntityVisual.isVisible TODO） | 测试实体 AABB 小、距离近，`EntityVisibilityTester`(scale 1.5) 不会误剔除 |
| spawn 线程安全/时机 | `server.execute(...)` + tick 计数 ≥40 守卫 + 每会话一次 flag |
| `Models.block`/`visualCount` 两分支签名差异 | 实现时核对，退化为 PartialModel 原版引用 / 仅 backend+fps 日志 |
| 素材（用户提供）pack_format 差异 | pack.mcmeta 属分叉文件，两分支各自适配 |
| 直接 merge 引入海量冲突 | cherry-pick + build 改动手写（计划已固定） |

## 假设

- 用户将提供或认可开源素材（MIT/CC0）；到位前用 MC 原版模型占位（零许可风险）
- 测试用全新存档（无其他 ArmorStand），全量 skipVanillaRender 可接受
- 两个测试 mod（audit + render）同时加载互不干扰（1.21.1 devlibs 与 26.1.2 loadedMods 均已验证机制）

## 被否决的替代方案

1. **扩展现有 testMod 加渲染模式**：用户选择独立 mod（概念清晰、与审计职责解耦）；代价是构建接线翻倍，已通过 classifier 参数化与 cherry-pick 策略消解
2. **复制 Create 素材**：Create `LICENSE.md` 明示 assets 目录 All Rights Reserved，禁止复制；用户选择另找开源素材
3. **自定义实体（TestEntity + DeferredRegister）**：26.1.2 的 `Registries.ENTITY_TYPE` API 形态有差异风险，注册链路长；ArmorStand 零注册且带 vanilla 兜底
4. **新建独立 run（testRender）**：不必要——client run 加 2 行配置即可，且交互 run 天然带 Sodium/Iris（compatMain）
5. **压力测试/动态增删场景（Agent B 的 F5-F8 方案）**：超"只验证渲染功能"需求；保留为未来扩展（诊断日志与视觉类已预留扩展点）
6. **程序生成条纹贴图**：仅作素材兜底（用户已选另找开源素材，原版引用可立即启动）
