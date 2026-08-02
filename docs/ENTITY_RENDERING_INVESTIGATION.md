# 实体渲染问题排查交接文档

> 日期：2026-08-03
> 状态：未解决，阻断 C9 原型运行时验收
> 前置提交：ac335ea2（C9 五处致命修复已落地）

## 问题描述

Flywheel mod 存在时，**所有实体不渲染**（包括 vanilla 盔甲架、Flywheel testModelMod 齿轮 visual）。
去掉 Flywheel mod 后实体渲染恢复正常。

## 已确认的事实

| 测试条件 | 实体渲染 | 结论 |
|---|---|---|
| 无 Flywheel（clientNoFlw，仅 Sodium+Iris） | ✅ 正常 | Sodium+Iris 环境本身没问题 |
| 有 Flywheel，backend=OFF | ❌ 不渲染 | 不是 backend 开启导致的 |
| 有 Flywheel，backend=DEFAULT | ❌ 不渲染 | 同上 |
| 有 Flywheel，禁用 FixFabulousDepthMixin | ❌ 不渲染 | 不是这个 mixin |
| 有 Flywheel，禁用全部 mixin | 💥 崩溃 | 代码依赖 duck interface，无法全禁 |

## 已排除的嫌疑

1. **C9 五处修复**（USAGE_COPY_DST/stride/UBO 时序/precompile/layoutShader）：全在 backend 包内，不触碰实体渲染路径
2. **FixFabulousDepthMixin**（depthMask(false)）：禁用后仍不渲染
3. **Sodium/Iris 兼容性**：无 Flywheel 时二者共存正常
4. **模型烘焙**：诊断探针确认 QuadCollection allQuads=66 → Built model meshes=1，模型正常
5. **A7 实体过滤器**（extractVisibleEntities mixin）：backend=OFF 时 `supportsVisualization` 返回 false，过滤器放行所有实体；且 Iterator 实现经人工审查无 bug
6. **backend mixin 组的 GlStateManagerMixin/RenderSystemMixin/OptionsMixin**：仅做状态追踪/初始化
7. **impl mixin 组的 EntityTypeMixin/LevelMixin/PoseStackMixin/LevelMixin**：仅 duck interface，无行为注入

## 未排除的嫌疑

### 高优先级

1. **Flywheel mod 加载本身**（非 mixin）：
   - `FlywheelNeoForge` 注册的事件监听器（EntityJoinLevel/EntityLeaveLevel/LevelTick/RenderFrameEvent.Post/AfterOpaqueFeatures）
   - 事件监听器在 backend=OFF 时有 null 守卫，理论上不执行任何逻辑——但需验证是否有遗漏
   - `FlwPrograms.reloadIfNeeded()` 在 RenderFrameEvent.Post 编译 shader（首帧后执行一次），可能影响 GL 状态

2. **mixin 二分法**（需逐个测试）：
   - `LevelRendererMixin`（A7 entity filter + lifecycle rehook）——最高嫌疑
   - `MinecraftMixin`（resource reload lifecycle）
   - `visualmanage.*` 系列（BlockEntity/LevelChunk/LevelRenderer/SectionCompiler）
   - `ClientChunkCacheMixin`（light update）
   - backend 组的 light 相关 accessor/mixin

3. **Mixin 冲突**：Flywheel 的 mixin 与 Sodium/Iris 的 mixin 同时注入 LevelRenderer 可能产生字节码冲突

### 低优先级

4. **Flywheel 资源包**：shader sources 加载是否影响 MC 的 shader 编译管线
5. **PartialModelEventHandler**：standalone model 注册是否影响 ModelManager 状态

## 推荐排查方法

### 方法 A：Mixin 二分法（最可靠）

逐个禁用 mixin 需要配套修改（禁用 duck interface 会导致 ClassCastException），正确做法：

1. 保留 mixin 类文件，但把 mixin 注入行为改为 no-op：
   - 对 `@Inject` 类：在方法开头加 `if (true) return;`
   - 对 `@ModifyExpressionValue`：直接 `return original;`
   - 对 accessor/duck interface：不能禁，代码依赖它们
2. 按组测试：
   - 第一组：只禁用 `LevelRendererMixin`（A7 filter）的 `@ModifyExpressionValue` → 看实体是否恢复
   - 第二组：只禁用 `MinecraftMixin` 的两个 `@Inject`
   - 第三组：只禁用 `visualmanage.*` 的 `@Inject`
   - 第四组：只禁用 backend 组的行为注入

### 方法 B：事件监听器排除

在 `FlywheelNeoForge.registerImplEventListeners` 中逐个注释事件监听器：
1. 先注释 `RenderLevelStageEvent.AfterOpaqueFeatures`
2. 再注释 `RenderFrameEvent.Post`
3. 再注释 `EntityJoinLevel/EntityLeaveLevel/LevelTick`
4. 最后注释 `ReloadLevelRendererEvent`

### 方法 C：Mod 加载排除

在 `FlywheelNeoForge` 构造函数最开头加 `if (true) return;`（跳过所有初始化），确认是否是 mod 初始化代码的问题。若跳过初始化后实体恢复，再逐步恢复各段代码。

## 关键文件

| 文件 | 作用 |
|---|---|
| `common/src/main/java/dev/engine_room/flywheel/impl/mixin/LevelRendererMixin.java` | A7 实体过滤 + lifecycle rehook |
| `neoforge/src/main/java/dev/engine_room/flywheel/impl/FlywheelNeoForge.java` | 事件监听器注册 |
| `common/src/main/resources/flywheel.impl.mixins.json` | impl mixin 配置 |
| `common/src/backend/resources/flywheel.backend.mixins.json` | backend mixin 配置 |
| `neoforge/build.gradle.kts` L147-175 | run 配置（client/test/testCompat） |

## 对 C9 验收的影响

C9 原型验收条件："runClient + testModelMod 齿轮 solid 渲染正确"。
齿轮 visual 挂在盔甲架实体上，实体不渲染 → 无法验收。
解决本问题是 C9 验收的**前置条件**。

## 临时 run 配置（已删除，需要时可重建）

诊断时曾添加 `clientNoFlw` run 配置（仅 Sodium+Iris，不加载 Flywheel）：
```kotlin
create("clientNoFlw") {
    client()
    programArguments.addAll("--width", "1280", "--height", "720")
    gameDirectory.set(layout.projectDirectory.dir("run-noflw"))
    sourceSet.set(compatMain)
    loadedMods.set(setOf())
}
```
