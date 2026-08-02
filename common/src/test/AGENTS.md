# AGENTS.md（common/src/test 局部）

本文件约定 `common/src/test/` 下引擎单元测试的定位、接缝模式与禁区。**动手写测试前先读本文件**，再查 [MIGRATION_26.1.2.md](../../../MIGRATION_26.1.2.md) 确认被测对象不在委托/重构清单上。

## 定位

- 单元测试是**秒级反馈的纯逻辑验证**（`./gradlew :common:test`，约 15s），不替代 `:neoforge:runTestCompat` / `runClient` 的集成审计
- 测试是迁移脚手架：优先覆盖**保留自研、不再改动**的稳定面（MIGRATION_26.1.2.md D 表与自研工具类），为剩余迁移（mixin 锚点、shader 编译、实体拦截）提供回归网
- 生产代码改动遵循最小原则：仅允许「单关键字可见性调整」级 seam，零行为变化，提交信息必须说明原因

## 测试资产清单（截至 2026-08-02，19 个文件 / 17 个测试类）

| 测试类 | 被测对象 | 覆盖点 |
| --- | --- | --- |
| TestMaterialRenderState | MaterialRenderState 纯静态方法 | 判等 / 非空校验 / 12 字段排序优先级 |
| TestLightLut | LightLut | 三级稀疏索引增删、rebase、prune、flatten 布局 |
| TestDrawManager | DrawManager 基类 | instancer 去重、延迟初始化队列、空实例丢弃、clear/delete |
| TestLightStorage | LightStorage 簿记 | section 请求收集、3×3×3 邻居扩散、未用 section 回收、LUT 标志、arena 扩容 |
| TestReferenceCounted | ReferenceCounted / AtomicReferenceCounted | 生命周期、异常路径、并发 smoke |
| TestCpuArena | AbstractArena / CpuArena | alloc 单调、free LIFO 复用、grow 数据保留、occupancy |
| TestTransferList | TransferList | 相邻同 vbo 传输合并、三条件破坏不合并、reset |
| TestScatterList | ScatterList | 256B 拆分、位打包布局读回 |
| TestMaterialEncoder | MaterialEncoder.packProperties | 18 位布局快照、逐字段位断言 |
| TestCommonCrumbling | CommonCrumbling | 9 个 crumble 覆盖字段 + copyFrom 保留字段 |
| 既有 8 个 | glsl 加载 / AtomicBitSet / 任务编排 | 辅助模块 |

## 接缝模式（新测试照此执行）

1. **同包放置**：测试类放在与源码相同的包（`dev.engine_room.flywheel.backend.engine` / `.indirect` / `.util`），直接访问 protected/包私有成员；命名 `Test*` 前缀
2. **手写 stub，不引入 Mockito**：被测接口均为窄接口，lambda/匿名类/`StubMaterial` 足够；`StubMaterial`（backend.engine 包）是可逐字段变异的 Material stub，材质相关测试直接复用，新增字段保持默认值=完整合法材质
3. **帧计划同步驱动**：`createFramePlan().execute(SerialTaskExecutor.INSTANCE, null)`（main sourceSet 的 `SerialTaskExecutor` 对 test 可见）
4. **伪造 LevelAccessor 免 bootstrap**：`java.lang.reflect.Proxy` + 仅 `getLightEngine()` 返回 `LevelLightEngine.EMPTY`（双 engine null → Dummy listener → 常量光照层），其余方法抛 `UnsupportedOperationException` 防越界
5. **native 资源 @AfterEach 释放**：CpuArena/MemoryBuffer/ScatterList 等 `delete()`；LWJGL 原生内存在 headless 环境可用（仅有 native-access 警告）
6. **契约锚定**：位打包/布局类（MaterialEncoder、ScatterList、LightLut.flatten）用「手工推导的精确整数快照」锚定着色器消费格式，注释写明推导过程
7. **截获式覆写必须维持内部状态**：覆写 `collectSection` 只记录调用会导致 `section2ArenaIndex` 永不填充；需把维持状态的方法（`indexForSection`）降为包私有并在覆写中调用——这是唯一已落地的生产可见性 seam

## 禁区（不写单测，归 runTestCompat/runClient）

- 一切 GL 调用：MaterialRenderState.setup/reset、LightStorage.upload/uploadChangedSections、MeshPool/IndexPool/ResizableStorageBuffer（构造即 GL）
- MC bootstrap 依赖：BlockState/Blocks（真实光照采集）、ModelBakery 静态（doCrumblingSort/crumbling 路径）
- 全局静态副作用：MaterialShaderIndices（未知 source 首调触发 `PipelineCompiler.deleteAll`）
- MIGRATION_26.1.2.md C 表（C1–C14）委托 MC 换底的组件：如 InstancedDrawManager 排序链（C9 整体重构对象，且构造被非静态内部类 PooledMesh + GL MeshPool 卡死）；其排序第三键 `MaterialRenderState.COMPARATOR` 已由 TestMaterialRenderState 覆盖

## 新增测试筛选流程

1. **可测性**：纯 JVM 可测（无 GL context、无 MC bootstrap）；否则进禁区
2. **稳定性**：不在 MIGRATION_26.1.2.md 委托/重构清单上（C 表换底项跳过，D 表保留项优先）
3. **风险**：需要生产改动时仅限可见性 seam，否则放弃或记录解锁条件

## 常用命令

| 命令 | 用途 |
| --- | --- |
| `./gradlew :common:test` | 全套测试（含既有 8 个测试文件） |
| `./gradlew :common:test --tests "dev.engine_room.flywheel.backend.engine.TestXxx"` | 单类聚焦 |
| 验证边界 | 只改测试/可见性 seam 时不需要 runTest/runTestCompat；`japicmpApi` 红为预期状态，与本目录无关 |
