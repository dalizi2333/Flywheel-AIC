# Changelog

## [1.0.6-aic-alpha2] - 2026-08-11

OIT 委托路径修复（oit-first-place-fix：Q1-Q5 + VAO zombie + 管线缓存键 + 降级契约定稿，2026-08-10 定调）。

### 修复

- OIT 裸 GL 路径 VAO zombie buffer：三个 GlVertexArray 实现去除 handle 值缓存重绑短路（MeshPool 扩容同名 handle 回收致陈旧顶点，首个 OIT 方块不可见/拆除后网格串扰）
- OIT composite 深度写入恢复（depthMask(true) 对齐官方）：OIT 方块正确遮挡后方原版透明物
- OIT 关闭降级语义定稿：ORDER_INDEPENDENT 由降级 TRANSLUCENT 改为完全不透明委托（原 TRANSLUCENT 混合态排序伪影废弃，enableOit 配置注释同步）
- fabulous（improvedTransparency:true）下 OIT 遮挡修复（Q1-Q5）：委托路径不透明/半透明目标分流 → 单 pass 画主目标（删除 Q2 深度拷贝方案）→ OIT 段 draw target 透传 itemEntity 合成目标；修复透过铁齿轮看到玻璃/云
- 管线缓存键补齐固定功能状态（FlwPipelineKey）+ GL3 VAO 直发

## [1.0.6-aic-alpha] - 2026-08-05

Flywheel-AIC 临时分支首个 Alpha 版本（MC 26.1.2 / NeoForge 26.1.2.53-beta / Java 25）。
从官方 1.21.1 基线（`02af394a`）完成 26.1.2 全量迁移，A/B/C/D/E 迁移组全部落地，渲染验收通过（Sodium/Iris 同载）。

### 迁移（26.1.2 接口适配）

- **A 组编译硬阻断**：MaterialRenderState/NoiseTextures/FogUniforms/GlProgram 等适配 RenderPipeline 体系；LevelRendererMixin/RenderSystemMixin/GlStateManagerMixin 注入目标重写
- **B 组 API 适配**：PartialModel 网格提取改 `ResolvedModel`/`QuadCollection`；顶点提交改 `QuadInstance`；RenderType 包路径迁移
- **C 组 GPU 委托**（实现换底、API 不变）：
  - C3 uniform 体系：全局 UBO 写入 `uniformWriterMode`（默认 RAW 无分配，可选 STD140）、材质块上传 `materialUploadMode`（默认 BUFFER 无 fence，可选 RING_BUFFER）
  - C4/C13 存储与上传：`GpuDevice.createBuffer` + `mapBuffer` 持久映射零拷贝
  - C5 纹理：instancing 路径 MC 原生纹理，自研 GlTexture 死代码删除
  - C7 shader 加载：`#include` → `#moj_import`，委托 `GlslPreprocessor`
  - C8 程序编译：委托 `precompilePipeline`
  - C9 Instancing 后端：RenderPipeline/RenderPass 绘制链路（顶点/texel buffer/实例化 drawIndexed）
  - C10 OIT 接回：OitFramebuffer 裸 GL 四阶段 + composite 全屏 quad 委托 RenderPipeline；默认 `enableOit=false` 时 ORDER_INDEPENDENT 降级委托（降级语义定稿见 alpha2）
  - C11 LevelAttached → NeoForge `AttachmentHolder`
  - C12 渲染调度：`uploadTiming` 配置项（默认 AFTER_OPAQUE 等价 dev-aic 基线）
  - C14 光照方向：常量复制自 MC `Lighting`（DIFFUSE/NETHER 变体按维度分支）
- **D 组**：INDIRECT 后端移除（`flywheel:indirect` 注册保留作 API 兼容别名指向 INSTANCING）；divisor VAO 死代码删除；非 Level `VisualizationLevel` 存储兜底恢复（D10）

### 修复

- 昼夜全亮：QuadInstance 光照显式从 level getter 烘焙（BakedModelBufferer）
- 光照方向恒零：LevelUniforms 光源方向常量复制
- 实体跳过渲染与生命周期重挂：`extractVisibleEntities` 过滤 + `RenderLevelStageEvent.AfterOpaqueFeatures`
- crumbling 破坏裂纹动画：RenderPipeline 委托 + 纹理预取 + REPEAT 采样
- 齿轮光照/视角：26.1.2 BLOCK 顶点格式补 NORMAL、最终投影捕获
- runClient 黑屏 + InternalVertex 崩溃：顶点格式 padding + 程序延迟重建
- 物品模型紫黑立方体、OIT 撕裂（glFinish 同步）、MeshPool 空 draws 崩溃等

### 工程

- testModelMod 验证载体同步移植（OIT 齿轮 + crumbling 测试方块）
- runTest/runTestCompat 双审计 CI 恢复（mixin 审计，含 Sodium/Iris 同载）
- japicmp API 兼容性棘轮：XML 后处理双向比对，14 处 `ResourceLocation`→`Identifier` 永久基线差异预期容忍

> 历史版本（1.21.1 官方正式版 1.0.6-42 及更早）见官方 [Engine-Room/Flywheel](https://github.com/Engine-Room/Flywheel) 仓库。
