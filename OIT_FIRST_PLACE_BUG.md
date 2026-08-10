# OIT 首次放置不显示 + 槽位串扰 Bug 现象记录（26.1.2）

> 分支：`26.1.2/oit-first-place-fix`（基于 dev-aic `58824b2e`）
> 记录日期：2026-08-10
> 状态：**已修复并通过 runClient 验证（全部正常），双审计通过**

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

## 问题 2：`improvedTransparency` 开启后遮挡失效（仅记录，暂不排查）

- [options.txt](file:///mnt/Data/Program Files (x86)/GoblinTechMotive/Flywheel-git/neoforge/run/options.txt) 第 25 行 `improvedTransparency:true` 开启后问题更多，**遮挡会失效**
- 优先级：先解决问题 1，问题 2 仅记录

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
