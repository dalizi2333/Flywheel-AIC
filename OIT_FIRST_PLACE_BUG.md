# OIT 首次放置不显示 + 槽位串扰 Bug 现象记录（26.1.2）

> 分支：`26.1.2/oit-first-place-fix`（基于 dev-aic `58824b2e`）
> 记录日期：2026-08-10
> 状态：**问题 1 已修复（VAO zombie buffer）；问题 2 已定位修复（C1 composite 深度写入回归 + C2 降级不透明化），已落地待最终回归**

## 前提与复现环境

dev-aic 分支从未考虑过开启着色器包，本文件所有问题的前提都是：**不启用着色器包 + OIT 开启**。

- 配置：[flywheel-client.toml](file:///mnt/Data/Program Files (x86)/GoblinTechMotive/Flywheel-git/neoforge/run/config/flywheel-client.toml) `enableOit = true`
- 对照基线：不开 OIT（或不开着色器包也不开 OIT）时，红蓝方块完全正常（dev-aic 已验证并提交 `58824b2e`）
- 相关历史：[PLAN_FIXES_26.1.2.md](file:///mnt/Data/Program Files (x86)/GoblinTechMotive/Flywheel-git/PLAN_FIXES_26.1.2.md) 第 16 项（C10 OIT 接回）、第 17 项（crumbling + MeshPool.alloc 修复）

## 测试方块图例

| 俗称 | 注册名 | 材质/外观 |
|---|---|---|
| 铁齿轮 | `test_model_block` | OIT（ORDER_INDEPENDENT）材质齿轮，instanced |
| 蓝方块 | `test_blue_block` | 蓝色冰质感，近不透明 alpha≈0.95，快转 |
| 红方块 | `test_red_block` | 红色羊毛质感，半透明 alpha=0.5，18°/tick 慢转 |
| 铜齿轮 | `test_solid_block` | SOLID 材质（非 OIT，对照组） |

---

## 问题 1：首个 OIT 方块之外的方块不显示；拆除后其余方块"出现"但内容错乱

### 1.0 总体现象

世界内原本不存在 OIT 方块（铁齿轮/红蓝方块）时，连续放置多个 OIT 方块，**只有一个能成功放下来（显示）**，其他的都无法显示。

### 1.1 清空那个成功放下来的 OIT 方块后，其他 OIT 方块会出现，但有各种错误

#### 1.1.1 先放铁齿轮

- 铁齿轮拆完后：红方块和蓝方块**不会显示成方块，而是显示成齿轮上的一个齿**，且蓝方块变成**黑方块**
- 在此基础上拆完红/蓝方块其一后：另一种方块会**重置为初始旋转**，但仍然是一个齿的样子
- 红蓝方块都拆完后：铁齿轮仍然正常显示

#### 1.1.2 先放蓝方块（蓝色冰）

- 蓝方块拆完后：红方块（原本应该是红色羊毛）变成**红冰**；铁齿轮仍然不显示
- 红方块再拆完后：铁齿轮变成**偏暗的蓝方块**
- 注：恢复顺序可能还跟东南西北朝向有关，而不一定是"不优先恢复齿轮"

#### 1.1.3 先放红方块

- 红方块拆完后：蓝方块变成**黑色（可能微微偏紫色）羊毛**；铁齿轮仍然不显示
- 继续拆掉蓝方块后：铁齿轮变成**偏暗的红方块**
- 注：恢复顺序同样可能跟东南西北朝向有关

### 1.2 铜齿轮（SOLID，非 OIT）同时在场时，情况更复杂

#### 1.2.1 先放铜齿轮再放铁齿轮，然后放红蓝方块

- 红蓝方块的情况类似 1.1.1（一个齿、蓝变黑）
- 但触发了红蓝方块"一个齿"的情况后，**铜齿轮被拆除时，铁齿轮会变成铜齿轮**
- 重新放回铜齿轮，铁齿轮拆完后，再次放铁齿轮就正常了

#### 1.2.2 先放铜齿轮再放蓝方块

- 情况更复杂到难以总结，总之会混上述很多问题

#### 1.2.3 先放铁齿轮再放铜齿轮

- 起码不会再出现"铁齿轮变成铜齿轮"的情况了

---

## 问题 2：遮挡正确性相关（仅记录，暂不排查）

优先级：先解决问题 1，问题 2 仅记录。早期粗观察记录（improvedTransparency:true 开启后遮挡失效、enableOit 影响实心方块遮挡）已被下方 2×2 矩阵细化取代，以矩阵为准。

### 2.1 `enableOit` × `improvedTransparency` 全组合矩阵（2026-08-10）

前提：不启用着色器包。测试对象：Flywheel 三个 OIT 方块（铁齿轮 `test_model_block` / 红方块 / 蓝方块）与原版透明物（染色玻璃、遮光玻璃、普通玻璃、云）、实心方块（砂岩、草方块）之间的互相遮挡。

| | `enableOit = false` | `enableOit = true` |
|---|---|---|
| **`improvedTransparency:false`** | 三个 Flywheel OIT 方块内/透过原版半透明方块（染色玻璃、遮光玻璃）或普通玻璃时是**正常的半透明效果**；但**透过 Flywheel OIT 方块看**原版半透明方块、普通玻璃或云时，原版半透明方块、普通玻璃和云**消失**；被垂直叠放的两个红方块**能看到中间应该被剔除的面** | **透过 Flywheel OIT 方块看**原版半透明方块、普通玻璃或云时，原版半透明方块、普通玻璃或云会**比砂岩这样的实心方块要亮很多**，疑似没有正确应用 OIT 效果；被垂直叠放的两个红方块**能看到中间应该被剔除的面** |
| **`improvedTransparency:true`** | 砂岩这样的实心方块**无法遮挡** Flywheel OIT 方块，但玻璃方块的不透明边框可以遮挡；**透过 Flywheel OIT 方块看**原版半透明方块、普通玻璃或云时，原版半透明方块、普通玻璃或云会**比砂岩这样的实心方块要亮很多**，疑似没有正确应用 OIT 效果；被垂直叠放的两个红方块**能看到中间应该被剔除的面** | 铁齿轮这种完全不透明的 OIT 方块**正确遮挡了砂岩**，但**无法正确遮挡**原版半透明方块、普通玻璃或云；被垂直叠放的两个红方块**能看到中间应该被剔除的面** |

### 2.2 共性与独立现象（供后续排查引用）

- **P2-a**：OIT 方块**在近处**（相机侧）时，与原版透明物的混合正确（false/false 格"正常半透明效果"）
- **P2-b**：**透过 OIT 方块看**原版半透明方块、普通玻璃或云时，它们要么**消失**（false/false），要么**比砂岩实心方块亮很多**（其余三格，疑似未正确应用 OIT）——方向性差异指向渲染 pass 顺序（Flywheel 透明早于原版 translucent）+ 深度/混合状态组合错误
- **P2-c**：实心方块遮挡 OIT 方块的能力异常（true/false 格：砂岩挡不住 OIT 方块，玻璃不透明边框却可遮挡；true/true 格：铁齿轮能挡砂岩但挡不住原版透明物）
- **P2-d（四格共性）**：垂直叠放两个红方块，**中间本应剔除的面可见**——OIT/降级路径的内面剔除或深度处理有缺陷

### 2.3 OIT 关闭时的降级策略与问题归类（2026-08-10 讨论结论）

**定调**：OIT 关闭（`enableOit = false`）时，ORDER_INDEPENDENT 材质应**降级为完全不透明**（彻底挡住后面），而非保留普通半透明效果。理由：降级为半透明无法与 MC 原版 translucent 在同一 pass 排序、自身多对象排序也必错，只能产生"半透明混合 + 不透明深度"的混合态伪影；不透明化是"可预期正确"的保底（近不透明方块视觉无差异，半透明方块实心化但可预期）。

**在该策略下，矩阵 `enableOit = false` 列的现象重新归类：**

| 现象 | 归类 |
|---|---|
| 透过 OIT 方块看原版半透明/玻璃/云**消失**（false/false 格） | 由"问题"转为**正确行为**（不透明方块本应挡住后面）；但需与"OIT 方块在近处时正常半透明"两向一致后再定 |
| 透过 OIT 方块看原版半透明/玻璃/云**变亮**（true/false 格，P2-b） | **必修 bug**：不透明化后应彻底挡住，仍穿透 = 降级路径未正确落地 |
| 砂岩实心方块**无法遮挡** OIT 方块（true/false 格，P2-c） | **必修 bug**：与 OIT 方块的混合策略无关，属 OIT 方块对 MC 实心方块的深度测试/写入问题 |
| 垂直叠放两个红方块**内面可见**（P2-d，false 列） | **必修 bug**：剔除/深度问题，独立于混合策略 |

注：P2-b/P2-c 在 `enableOit = true` 列的表现（变亮、挡不住原版透明物）与降级策略无关，属**真 OIT 路径深度处理缺陷**，另行排查。

### 2.4 问题 2 根因猜想与探针验证（2026-08-10 调查中）

**渲染时序（NeoForge 源码实锤）**：MC opaque（solid 写深度）→ `RenderLevelStageEvent.AfterOpaqueFeatures`（**Flywheel 在此渲染**：降级路径 RenderPass / 真 OIT 四阶段）→ MC translucent（原版玻璃/云，读深度不写深度）。见 [FlywheelNeoForge.java](file:///mnt/Data/Program Files (x86)/GoblinTechMotive/Flywheel-git/neoforge/src/main/java/dev/engine_room/flywheel/impl/FlywheelNeoForge.java#L131-L143)。

#### 候选 C1：`enableOit = true` 列 P2-b/P2-c 根因 —— composite 的 gl_FragDepth 被 depthMask=false 屏蔽

[FlwOitPipelines.java](file:///mnt/Data/Program Files (x86)/GoblinTechMotive/Flywheel-git/common/src/backend/java/dev/engine_room/flywheel/backend/compile/FlwOitPipelines.java) composite 委托管线 = `DepthStencilState(ALWAYS_PASS, false)`：**depthMask=false 把 [oit_composite.frag](file:///mnt/Data/Program Files (x86)/GoblinTechMotive/Flywheel-git/common/src/backend/resources/assets/flywheel/flywheel/internal/oit_composite.frag) 第 27 行 `gl_FragDepth` 写入掩码屏蔽** → OIT 方块最终深度从未进入主缓冲 → 之后 MC translucent pass 画玻璃/云时深度缓冲里根本没有 OIT 方块 → 玻璃/云直接画在 OIT 之上 → TRANSLUCENT blend 叠加 = **变亮/穿透**（P2-b 三格、P2-c true/true 格"铁齿轮挡不住玻璃"）。

对照解释"铁齿轮正确遮挡砂岩"（true/true 格）：**accumulate 阶段几何 depth test 是材质 LEQUAL**（`MaterialRenderState.setupOit → setupDepthTest`），砂岩在 opaque pass 先写深度 → 铁齿轮 accumulate 被剔除 → composite 该像素 `discard` → 正确显示砂岩。即 OIT vs 实心方块的遮挡判据在 accumulate，OIT vs MC 透明的遮挡判据在 composite 深度写入——后者被屏蔽。

#### 候选 C2：`enableOit = false` 列 P2-b/P2-c 根因 —— 降级路径 TRANSLUCENT blend + depthWrite 混合态

[FlwPipelines.java](file:///mnt/Data/Program Files (x86)/GoblinTechMotive/Flywheel-git/common/src/backend/java/dev/engine_room/flywheel/backend/compile/FlwPipelines.java) `colorTargetState` 把 `ORDER_INDEPENDENT` 编译为 `BlendFunction.TRANSLUCENT`，而材质默认 `writeMask=COLOR_DEPTH`（[SimpleMaterial.java](file:///mnt/Data/Program Files (x86)/GoblinTechMotive/Flywheel-git/common/src/lib/java/dev/engine_room/flywheel/lib/material/SimpleMaterial.java) builder 默认 `depthTest=LEQUAL`、`writeMask=COLOR_DEPTH`）→ **半透明混合 + 不透明深度**混合态：先画的 OIT 方块写深度，后画的 MC translucent 玻璃在远处被该深度挡掉（false/false 格"消失"）；improvedTransparency 改变目标（itemEntity 合成目标）后深度/混合错位表现为"变亮"。2.3 节已定调应降级为完全不透明。

#### 候选 C3：P2-d 红方块叠放内面可见 —— 待前两实验修完后复测

wavelet OIT 语义上内面参与 accumulate 混合（半透明无剔除概念）；降级路径 depthWrite=true 时贴合面深度相等、LEQUAL 通过 → 双面都画。旋转中方块"贴合面"因旋转分离可见属正常。**先修 C1/C2 再复测是否残留**。

#### 探针与实验开关（已接入本分支，编译通过）

探针：`[OIT-PROBE]` 前缀，变化才打印（[OitProbe.java](file:///mnt/Data/Program Files (x86)/GoblinTechMotive/Flywheel-git/common/src/backend/java/dev/engine_room/flywheel/backend/engine/instancing/OitProbe.java)）。

| key | 位置 | 内容 |
|---|---|---|
| `oitEnter` | renderOitDraws 入口 | target 尺寸/是否主目标/shaderTransparency/depthMask/depthFunc/cull/oitDraws 数 |
| `oitDraw.<MODE>` | submitOitDraws 每 draw | bv/fi/ic/实例数 + 材质 cull/depthTest/writeMask.depth（×4 阶段） |
| `compositePipeline` | FlwOitPipelines.compileComposite | composite 管线 depthWrite 开关与 blend |
| `oitFallbackPipeline` | FlwPipelines.compile（ORDER_INDEPENDENT 材质） | 降级管线 opaqueFallback/blend/writeMask.depth/depthTest |

实验开关（JVM -D 属性，分别验证 C1/C2）：

| 开关 | 作用 | 验证对象 |
|---|---|---|
| `-Dflw.oitCompositeWriteDepth=true` | composite 管线打开深度写入（gl_FragDepth 生效） | C1 |
| `-Dflw.oitOpaqueFallback=true` | OIT 关闭时 ORDER_INDEPENDENT 降级为完全不透明（无 blend） | C2 |

#### runClient 验证脚本

前提：不启用着色器包。四轮配置（改 `flywheel-client.toml` 的 `enableOit` + `options.txt` 的 `improvedTransparency` + JVM -D 属性）。

**第 1 轮（基线复现）**：`enableOit=true`、`improvedTransparency=false`、不加 -D。
- 肉眼：透过红/蓝方块看玻璃/云 → 应**变亮**（复现 P2-b）
- 日志：`oitEnter`（mainTarget=true）、`compositePipeline depthWrite=false`

#### 第 1 轮实测（2026-08-10 23:42，基线复现，无 -D）

配置：`enableOit=true`、`improvedTransparency=false`、不开着色器包。日志（latest.log 节选）：

```
oitEnter: target=2304x1296 mainTarget=true shaderTransparency=false depthMask=true depthFunc=0x203 cull=true oitDraws=6
oitDraw.DEPTH_RANGE:          bv=0 fi=0 ic=396 inst=1 cull=true depthTest=LEQUAL writeMask.depth=true   (齿轮)
oitDraw.DEPTH_RANGE:          bv=264 fi=0 ic=36 inst=1  cull=true depthTest=LEQUAL writeMask.depth=true   (方块)
oitDraw.DEPTH_RANGE:          bv=288 fi=0 ic=36 inst=1  cull=true depthTest=LEQUAL writeMask.depth=true   (方块)
oitDraw.GENERATE_COEFFICIENTS: （同上三组 ×2 次，4 阶段仅 3 个模式有 draw）
oitDraw.EVALUATE:             （同上三组 ×2 次）
compositePipeline: depthWrite=false blend=TRANSLUCENT cull=false
```

实测结论：

- **`compositePipeline: depthWrite=false` 实锤**：OIT composite 委托管线确认关闭深度写入 → C1 前置条件成立
- **`oitEnter` 无异常**：目标=主渲染目标、shaderTransparency=false（false/false 格配置）、depthMask 进入时 true、oitDraws=6（2 齿轮 + 4 方块，每帧多帧冗余调用属正常）
- **`oitDraw.*` 几何寻址全部正确**（bv=0/264/288，与 zombie 修复后一致），**材质状态一致**（cull=true、depthTest=LEQUAL、writeMask.depth=true）→ OIT 方块自身的深度/剔除设置与"遮挡判定在 accumulate 的 LEQUAL"分析一致
- **肉眼复现**：透过红/蓝方块看玻璃/云 → 变亮（P2-b 复现）

下一步：第 2 轮加 `-Dflw.oitCompositeWriteDepth=true` 验证 C1（变亮是否消失）。

**第 2 轮（C1 验证）**：同上但加 `-Dflw.oitCompositeWriteDepth=true`。

#### 第 2 轮实测（2026-08-10 23:47，C1 验证，depthWrite=true）

配置：`enableOit=true`、`improvedTransparency=false`、`-Dflw.oitCompositeWriteDepth=true`。

日志：`compositePipeline: depthWrite=true blend=TRANSLUCENT cull=false`（参数生效实锤）。

视觉（用户实测）：红方块**仍半透明**、可看穿被遮挡的砂岩（composite TRANSLUCENT blend 正确）；**玻璃/云在红方块半透明范围内消失**；垂直叠放两个红方块**中间面仍可见**（P2-d）。

**结论：C1 实锤 + 发现 26.1.2 移植回归**。查证 1.21.1 官方源码 [OitFramebuffer.java](file:///mnt/Data/Program Files (x86)/GoblinTechMotive/Flywheel-1.21.1-dev/common/src/backend/java/dev/engine_room/flywheel/backend/engine/indirect/OitFramebuffer.java#L183-L187)：

```java
// The composite shader writes out the closest depth to gl_FragDepth.
// depthMask = true: OIT stuff renders on top of other transparent stuff.
// depthMask = false: other transparent stuff renders on top of OIT stuff.
RenderSystem.depthMask(true);
```

- 1.21.1 官方 composite = **`depthMask(true)`**：OIT 方块**写深度、挡后方其他透明物**（玻璃/云被挡 = 官方明确选择的行为，官方注释承认"不完全正确，等 Neo wavelet OIT hooks"）
- 26.1.2 dev-aic 移植写成 `depthMask(false)`（注释"裸 GL 版继承 accumulate 的 _depthMask(false)"）→ **移植回归**：OIT 不写深度 → 玻璃/云叠上来 → 基线"变亮"（P2-b）
- 用户第 2 轮看到的"玻璃/云消失" = **1.21.1 官方语义**（OIT 挡其他透明），非新 bug
- depthRange/transmittance/accumulate 三阶段深度设置两版本一致（均 depthMask=false）→ **P2-d 与 composite 无关**，在 accumulate 链，另行排查

**C1 修复方向确认**：composite 恢复 `depthWrite=true`（对齐 1.21.1 官方），移除此处的实验开关。

**第 3 轮（C2 验证）**：`enableOit=false`、`improvedTransparency=false`、加 `-Dflw.oitOpaqueFallback=true`。
- 日志：`oitFallbackPipeline opaqueFallback=true blend=NONE(不透明)`
- 肉眼关键判读：
  - OIT 方块（红/蓝/齿轮）应**完全不透明**：挡住后方一切（实心/玻璃/云都不可见）
  - 实心方块（砂岩）在 OIT 方块前方时应能**挡住** OIT 方块（修复 false 列 P2-c）
  - 若以上成立 → C2 实锤 + 降级策略落地；若 OIT 方块仍半透明 → 开关未命中（查日志）

#### 第 3 轮实测（2026-08-10 23:56，C2 验证，opaqueFallback=true）

配置：`enableOit=false`、`improvedTransparency=false`、`-Dflw.oitOpaqueFallback=true`。

日志：`oitFallbackPipeline: opaqueFallback=true blend=NONE(不透明) writeMask.depth=true depthTest=LEQUAL`（参数生效实锤）。

视觉（用户实测）：

1. **红/蓝方块和铁齿轮完全不透明** ✓
2. **砂岩放在红/蓝方块前面（相机侧）能正常挡住它们** ✓（false 列 P2-c 修复）
3. 红方块呈现**红羊毛纹理的实心方块**（model = `Models.block(RED_WOOL)`，降级为不透明后的正确原貌，非纯色是预期）
4. 方块外**看不到中间面**（P2-d 随深度正确而解决）；走进方块内部仍可见内面——因 testModelBlock **碰撞箱比 1 格小**，属测试场景设计问题，非渲染 bug

**结论：C2 实锤，降级不透明化即为正确策略。**

#### 第 4 轮（P2-d 复测）

已在第 3 轮覆盖：降级路径方块外看不到中间面（P2-d 随 C2 解决）；OIT 开启路径的 P2-d 待 C1 修复后复测（第 2 轮实测中垂直叠放红方块中间面仍可见，但同帧 composite 深度未写，归因待定）。

## 修复落地（2026-08-10）

| # | 修复 | 文件 | 依据 |
|---|---|---|---|
| C1 | composite 深度写入恢复 `depthWrite=true` | [FlwOitPipelines.java](file:///mnt/Data/Program Files (x86)/GoblinTechMotive/Flywheel-git/common/src/backend/java/dev/engine_room/flywheel/backend/compile/FlwOitPipelines.java) | 对齐 1.21.1 官方 `depthMask(true)`（第 2 轮实测）；修复 OIT 开启时玻璃/云"变亮" |
| C2 | ORDER_INDEPENDENT 降级为完全不透明（无 blend） | [FlwPipelines.java](file:///mnt/Data/Program Files (x86)/GoblinTechMotive/Flywheel-git/common/src/backend/java/dev/engine_room/flywheel/backend/compile/FlwPipelines.java) | 第 3 轮实测实锤；修复 OIT 关闭时"混合态"伪影 + false 列 P2-c |

同时：移除全部临时探针（OitProbe 工具类 + 各探针点）与实验开关（`flw.oitCompositeWriteDepth`/`flw.oitOpaqueFallback`，build.gradle.kts 已还原）；`flywheel-client.toml` 恢复 `enableOit = true` 并更新注释（降级语义：不透明）。

---

## 现象规律初步归纳（待验证的假设线索）

| 现象 | 指向 |
|---|---|
| "只有一个能放下来，其余不显示" | 首个 OIT draw/instancer 之后的提交被丢弃，或 draw 列表/槽位分配在第二个起失败 |
| "显示成齿轮上的一个齿" | mesh 或 index/vertex range 指向了齿轮 mesh 的一部分；或实例数据只部分写入 |
| "蓝变黑 / 变暗 / 黑偏紫" | 材质 uniform 块或光照数据串槽（颜色/光照通道错） |
| "重置为初始旋转但仍是齿" | 变换数据写回了正确槽位，但 mesh 绑定仍错 |
| "铁齿轮变成铜齿轮" | SOLID 与 OIT 在 MeshPool/instancer key 层面混槽 |
| "恢复顺序与朝向有关" | 遍历/恢复顺序可能按 chunk section 或方位哈希，而非放置顺序 |

总体怀疑方向：**实例槽位 / mesh 槽位复用时状态未完全重置**（拆一个 → 槽位回收 → 另一个方块复用该槽位但带着上一个的 mesh/材质残留）。MeshPool.alloc 有前科（PLAN_FIXES 第 17 项：`computeIfAbsent` 命中已删 PooledMesh、"拆光后放置同模型"崩溃）。

## 候选排查方向

- [InstancedDrawManager.java](file:///mnt/Data/Program Files (x86)/GoblinTechMotive/Flywheel-git/common/src/backend/java/dev/engine_room/flywheel/backend/engine/instancing/InstancedDrawManager.java)：OIT 材质 draw 收集与四阶段编排，"只有一个能显示"的提交路径
- [MeshPool.java](file:///mnt/Data/Program Files (x86)/GoblinTechMotive/Flywheel-git/common/src/backend/java/dev/engine_room/flywheel/backend/engine/MeshPool.java)：alloc/槽位复用时的状态清理
- [InstancedInstancer.java](file:///mnt/Data/Program Files (x86)/GoblinTechMotive/Flywheel-git/common/src/backend/java/dev/engine_room/flywheel/backend/engine/instancing/InstancedInstancer.java)：实例槽位分配与删除回收
- [OitFramebuffer.java](file:///mnt/Data/Program Files (x86)/GoblinTechMotive/Flywheel-git/common/src/backend/java/dev/engine_room/flywheel/backend/engine/instancing/OitFramebuffer.java)、[FlwOitPipelines.java](file:///mnt/Data/Program Files (x86)/GoblinTechMotive/Flywheel-git/common/src/backend/java/dev/engine_room/flywheel/backend/compile/FlwOitPipelines.java)、[OitPrograms.java](file:///mnt/Data/Program Files (x86)/GoblinTechMotive/Flywheel-git/common/src/backend/java/dev/engine_room/flywheel/backend/compile/OitPrograms.java)：OIT pass 绘制链路

## 排查计划（待执行）

- [ ] 最小复现：铁齿轮 + 红方块两个方块验证"只有一个显示"
- [ ] 确认"不显示"是 draw 未提交、实例未写入，还是提交了但被剔除
- [ ] 追踪拆除后"出现但错乱"的槽位回收/复用路径
- [ ] 区分 OIT 特有问题 vs instancing 后端通用问题（用 SOLID 方块对照 1.2.3 已提供部分线索）
- [ ] 修复后回归验证 1.1.1/1.1.2/1.1.3/1.2.1 全部场景

---

## 静态分析结论（2026-08-10，探针设计依据）

三个测试方块共享**同一个材质实例** `Materials.TRANSLUCENT_BLOCK`（`Transparency.ORDER_INDEPENDENT`，红/蓝/齿轮差异仅在实例 colorArgb 与 mesh UV）→ 三者走同一 OIT 程序、同一纹理（方块图集），**draw 间差异只有 mesh 寻址（baseVertex/firstIndex）与实例 texel buffer**。这把嫌疑面收敛到两类：

- **H1 实例数据串槽**：[InstancedInstancer.bind](file:///mnt/Data/Program Files (x86)/GoblinTechMotive/Flywheel-git/common/src/backend/java/dev/engine_room/flywheel/backend/engine/instancing/InstancedInstancer.java) 在 `vbo == null` 时**静默 no-op**，但 [InstancedDraw.render](file:///mnt/Data/Program Files (x86)/GoblinTechMotive/Flywheel-git/common/src/backend/java/dev/engine_room/flywheel/backend/engine/instancing/InstancedDraw.java) 仍执行 `mesh.draw()` → 沿用上一个 draw 的实例 texel 绑定（陈旧/已删数据）。
- **H2 mesh 寻址串槽**：拆除触发 [MeshPool](file:///mnt/Data/Program Files (x86)/GoblinTechMotive/Flywheel-git/common/src/backend/java/dev/engine_room/flywheel/backend/engine/MeshPool.java) `processDeletions` + `uploadAll` 全量重写 VBO 并重排 baseVertex；"一个齿/红冰/偏暗方块"等几何与贴图错乱指向 draw 使用的 bv/fi 与 VBO 实际内容错位。
- **H3 分区/初始化缺失**：红蓝 draw 未进 `oitDraws`（静默跳过候选：`mesh.isInvalid()` 在 `baseVertex == -1` 时静默 return）。
- **H4 OIT 四阶段状态机**：depthRange/transmittance/accumulate/composite 数学或状态杀掉后续 draw 的像素（无法解释几何错乱，优先级最低）。

## 探针（已接入本分支，编译通过）

探针工具 [OitProbe.java](file:///mnt/Data/Program Files (x86)/GoblinTechMotive/Flywheel-git/common/src/backend/java/dev/engine_room/flywheel/backend/engine/instancing/OitProbe.java)：同一 key 内容变化才打印（防刷屏），`-Dflw.oitProbe=false` 关闭。日志前缀 `[OIT-PROBE]`。

| key | 位置 | 内容 |
|---|---|---|
| `partition` | InstancedDrawManager 分区后（render/upload 两路） | all/draws/oit 数量 + 每 OIT draw 的 vc/bv/fi/ic/实例数/vbo handle/mesh id |
| `renderOit` | renderOitDraws 入口 | oitDraws 数 + oitDisabled |
| `skipInvalidMesh@…` | InstancedDraw.render | mesh 无效（vc=0 / bv=-1 / 已删）导致**静默跳过** |
| `nullVboDraw@…` | InstancedDraw.render | vbo==null → bind no-op 但 draw 仍执行（H1 实锤信号） |
| `instVboCreate@…` / `instVboClose@…` | InstancedInstancer | 实例 buffer 创建/销毁（GL handle、实例数） |
| `uploadAll` | MeshPool | VBO 全量重写后的槽位布局（vc/bv/mesh id） |
| `processDeletions` | MeshPool | 槽位删除事件 |
| `vboRecreate` | MeshPool | VBO 重建（旧/新 size、新 handle） |

## runClient 验证流程与判读表

前提：`enableOit = true`、不开着色器包、`improvedTransparency:false`。抓日志中 `[OIT-PROBE]` 行。

### 步骤 A：放铁齿轮 → 放红、蓝方块（复现"红蓝不可见"）

**肉眼任务 A1**：凑近齿轮观察——是否有小方块/碎片**贴在齿轮上随它转**？
- 有 → 红蓝的提交发生了但数据串到齿轮（H1/H2 方向）
- 完全没有 → 提交被跳过或被 OIT 数学杀掉（H3/H4 方向）

**日志判读 A**：
- 出现 `nullVboDraw` → H1 实锤（实例 buffer 未建，沿用陈旧绑定）
- 出现 `skipInvalidMesh` → mesh 生命周期问题（bv=-1 / deleted）
- `partition` 里红蓝不在 oit 列表 → 上游初始化/分区问题（H3）
- `partition` 中红蓝的 bv/fi 与 `uploadAll` 布局不一致 → H2 实锤
- 日志全部正常但视觉不可见 → H4，需加阶段级实验开关

### 步骤 B：拆掉铁齿轮（复现"红蓝出现但显示为齿/黑"）

**肉眼任务 B1**："齿"出现在**红蓝自己的位置**还是**齿轮原位置**？
- 自己位置 → 几何串槽（mesh 寻址错、实例变换对）→ H2
- 齿轮原位置 → 实例串槽（变换错）→ H1

**日志判读 B**：对照拆齿轮瞬间的 `processDeletions` → `uploadAll` → `partition` 三连：
- meshList 已不含齿轮且 bv 重排正确 → 寻址元数据正确，嫌疑转向 VBO 内容/绑定（handle 复用等）
- `partition` 中 draw 的 bv 与 `uploadAll` 布局不一致 → 槽位重排未同步实锤

### 步骤 C（可选）：复现 1.1.2 / 1.1.3 / 1.2.1

同样用 `partition` × `uploadAll` 的 `mesh@` 标识对照错配关系；铜齿轮（SOLID）走委托路径，其在场时的串扰（1.2.1"铁变铜"）可用于判别两路径是否共享 MeshPool 槽位。

---

## 根因（2026-08-10 探针日志实锤）

**`GlVertexArray` 三个实现（DSA / SeparateAttributes / GL3）按 GL handle 值缓存 VBO/EBO 绑定并跳过"相同"重绑；而 MeshPool 扩容重建 GpuBuffer 时旧 handle 被删除、GL 立即回收复用同名 handle——缓存命中跳过重绑，VAO 永远引用已删除的旧 buffer（zombie，因仍被 VAO 引用而不释放，内容定格在删除前）。**

探针日志证据链（latest.log，20:24-20:25 run）：

1. `vboRecreate` 三次重建 handle 全是 121（同名回收实锤）；
2. CPU 侧元数据全部正确（partition 的 bv/fi 与 uploadAll 布局一致；`nullVboDraw`/`skipInvalidMesh` 从未触发）→ 排除 H1/H3，问题在 GL 绑定层；
3. 全现象逐一对应：
   - 放 cube 触发 VBO 扩容重建 → VAO 改读 zombie（仅 264 齿轮顶点）→ cube bv=264 **越界 → 不可见**（问题 1.0）；齿轮 bv=0 读 zombie 有效数据 → 仍正常；
   - 拆光齿轮后 cube bv=0/24 → 读 zombie 的齿轮顶点 0..47 → **自己位置上的"齿"、UV 垃圾发黑**（1.1.1）；
   - 红的 bv 落在 zombie 中蓝冰顶点区 → **红冰**（1.1.2）；铁的 bv 落在 zombie 蓝方块区 → **偏暗蓝方块**（1.1.3）；铜齿轮（SOLID 委托路径不经此 VAO）在场时 zombie 内容更杂 → 1.2 的混合错乱（含"铁变铜"=铁的 bv 落在 zombie 铜齿轮区）。
4. 委托路径（RenderPass）直接用当前 GpuBuffer 对象、不经此 VAO → 不开 OIT 一切正常（对照基线成立）。

注：gear/cube 共用 `QuadIndexSequence.INSTANCE` 单例（`QuadMesh.indexSequence()` 默认实现），`firstIndex` 恒 0 是**设计如此**（quad 三角化模式对同顶点数通用），非 bug——`IndexPool` 的 `Reference2IntOpenHashMap` 查找并未失效。

## 修复

三个 VAO 实现的 `bindVertexBuffer`/`setElementBuffer` 去除 handle 值缓存短路，无条件重绑（每帧 2 次 DSA 调用，开销可忽略）：

- [GlVertexArrayDSA.java](file:///mnt/Data/Program Files (x86)/GoblinTechMotive/Flywheel-git/common/src/backend/java/dev/engine_room/flywheel/backend/gl/array/GlVertexArrayDSA.java)
- [GlVertexArraySeparateAttributes.java](file:///mnt/Data/Program Files (x86)/GoblinTechMotive/Flywheel-git/common/src/backend/java/dev/engine_room/flywheel/backend/gl/array/GlVertexArraySeparateAttributes.java)（EBO 经 GlBufferType.ELEMENT_ARRAY_BUFFER，GlStateTracker 本就恒直发）
- [GlVertexArrayGL3.java](file:///mnt/Data/Program Files (x86)/GoblinTechMotive/Flywheel-git/common/src/backend/java/dev/engine_room/flywheel/backend/gl/array/GlVertexArrayGL3.java)（bindVertexBuffer 恒标 attributeDirty 重发 glVertexAttribPointer；EBO 去缓存判断）

重绑后 VAO 改挂新 buffer，zombie 失去引用被 GL 释放，无泄漏。探针（OitProbe）暂时保留，回归验证通过后随收尾移除。

## 回归验证清单（runClient）

- [ ] 齿轮+红+蓝任意顺序放置，全部正常显示（各自位置、各自转速、透叠正确）
- [ ] 任意顺序拆除，剩余方块保持正常，不再出现"齿/红冰/黑方块/偏暗方块"
- [ ] 铜齿轮在场时 1.2.1/1.2.2/1.2.3 场景全部正常
- [ ] 拆光后重新放置同模型正常（PLAN_FIXES #17 的既有修复不回退）
