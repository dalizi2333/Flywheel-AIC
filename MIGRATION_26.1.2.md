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
- **BakedModelBufferer 类缓冲路径**须正确设置光照（QuadInstance 默认全亮）、保留 BlockPos 平移、处理液体渲染
- **fogShape** 在 26.1.2 无数据源，保持 SPHERE 默认；**constantAmbientLight** 需按维度恢复 End 语义
- **VirtualBlockGetter** 阴影语义（`getShade` 恒 1.0 → `cardinalLighting()` 语义反转）需显式决策
- **实体跳过渲染**（`renderEntity` 已删）需在 `extractVisibleEntities` 阶段重新设计拦截
- **MC 26.1.2 已内置**、无需重复实现：PoseStack Pose 复用、LightCoordsUtil、samplerCache、DynamicUniforms、GraphicsResourceAllocator

## 六、Repo Wiki

- 迁移目标已写入 `.qoder/repowiki/wiki_plan.yaml`，重新运行 Repo Wiki 构建即可生成文档
- 知识卡片已记录迁移目标与审查发现（跨会话可用）
