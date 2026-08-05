# GPU资源优化

<cite>
**本文引用的文件**   
- [MeshPool.java](file://common/src/main/java/dev/engine_room/flywheel/backend/engine/MeshPool.java)
- [TextureBinder.java](file://common/src/main/java/dev/engine_room/flywheel/backend/engine/TextureBinder.java)
- [ShaderCache.java](file://common/src/main/java/dev/engine_room/flywheel/backend/compile/core/ShaderCache.java)
- [ProgramLinker.java](file://common/src/main/java/dev/engine_room/flywheel/backend/compile/core/ProgramLinker.java)
- [PipelineCompiler.java](file://common/src/main/java/dev/engine_room/flywheel/backend/compile/PipelineCompiler.java)
- [FlwPipelines.java](file://common/src/main/java/dev/engine_room/flywheel/backend/compile/FlwPipelines.java)
- [InstancedDrawManager.java](file://common/src/main/java/dev/engine_room/flywheel/backend/engine/instancing/InstancedDrawManager.java)
- [UniformBuffer.java](file://common/src/main/java/dev/engine_room/flywheel/backend/engine/uniform/UniformBuffer.java)
- [GlBufferType.java](file://common/src/main/java/dev/engine_room/flywheel/backend/gl/buffer/GlBufferType.java)
- [GlProgram.java](file://common/src/main/java/dev/engine_room/flywheel/backend/gl/shader/GlProgram.java)
- [GlStateTracker.java](file://common/src/main/java/dev/engine_room/flywheel/backend/gl/GlStateTracker.java)
- [BackendConfig.java](file://common/src/main/java/dev/engine_room/flywheel/backend/BackendConfig.java)
- [BackendDebugFlags.java](file://common/src/main/java/dev/engine_room/flywheel/backend/BackendDebugFlags.java)
</cite>

## 目录
1. [简介](#简介)
2. [项目结构](#项目结构)
3. [核心组件](#核心组件)
4. [架构总览](#架构总览)
5. [详细组件分析](#详细组件分析)
6. [依赖关系分析](#依赖关系分析)
7. [性能考量](#性能考量)
8. [故障排查指南](#故障排查指南)
9. [结论](#结论)
10. [附录](#附录)

## 简介
本指南聚焦Flywheel在GPU资源优化方面的实践，围绕以下主题展开：
- GPU缓冲区管理：统一缓冲分配、类型选择与生命周期管理
- 纹理绑定优化：状态追踪、批渲染与最小化状态切换
- 着色器程序缓存策略：编译缓存、链接优化与管线复用
- MeshPool的实例化机制与批渲染优化
- GPU内存分配最佳实践、纹理压缩格式选择与着色器编译缓存
- GPU性能分析工具使用方法与常见瓶颈识别及解决方案
- 实际优化案例与性能对比数据（以仓库内实现为依据）

## 项目结构
Flywheel将GPU相关能力集中在backend模块中，按职责分层组织：
- backend/compile：着色器编译、链接与管线构建
- backend/engine：引擎运行时核心，包括实例化、绘制管理、纹理绑定、Uniform缓冲等
- backend/gl：OpenGL抽象层，封装对象、状态跟踪与驱动交互
- backend/resources：内置GLSL源码与纹理资源

```mermaid
graph TB
subgraph "后端编译"
C1["ShaderCache"]
C2["ProgramLinker"]
C3["PipelineCompiler"]
C4["FlwPipelines"]
end
subgraph "引擎运行时"
E1["MeshPool"]
E2["TextureBinder"]
E3["InstancedDrawManager"]
E4["UniformBuffer"]
end
subgraph "OpenGL抽象"
G1["GlProgram"]
G2["GlBufferType"]
G3["GlStateTracker"]
end
C1 --> C2 --> C3 --> C4
E1 --> E3
E2 --> G3
E3 --> G1
E4 --> G2
C4 --> G1
```

图表来源
- [ShaderCache.java:1-200](file://common/src/main/java/dev/engine_room/flywheel/backend/compile/core/ShaderCache.java#L1-L200)
- [ProgramLinker.java:1-200](file://common/src/main/java/dev/engine_room/flywheel/backend/compile/core/ProgramLinker.java#L1-L200)
- [PipelineCompiler.java:1-200](file://common/src/main/java/dev/engine_room/flywheel/backend/compile/PipelineCompiler.java#L1-L200)
- [FlwPipelines.java:1-200](file://common/src/main/java/dev/engine_room/flywheel/backend/compile/FlwPipelines.java#L1-L200)
- [MeshPool.java:1-200](file://common/src/main/java/dev/engine_room/flywheel/backend/engine/MeshPool.java#L1-L200)
- [TextureBinder.java:1-200](file://common/src/main/java/dev/engine_room/flywheel/backend/engine/TextureBinder.java#L1-L200)
- [InstancedDrawManager.java:1-200](file://common/src/main/java/dev/engine_room/flywheel/backend/engine/instancing/InstancedDrawManager.java#L1-L200)
- [UniformBuffer.java:1-200](file://common/src/main/java/dev/engine_room/flywheel/backend/engine/uniform/UniformBuffer.java#L1-L200)
- [GlProgram.java:1-200](file://common/src/main/java/dev/engine_room/flywheel/backend/gl/shader/GlProgram.java#L1-L200)
- [GlBufferType.java:1-200](file://common/src/main/java/dev/engine_room/flywheel/backend/gl/buffer/GlBufferType.java#L1-L200)
- [GlStateTracker.java:1-200](file://common/src/main/java/dev/engine_room/flywheel/backend/gl/GlStateTracker.java#L1-L200)

章节来源
- [BackendConfig.java:1-200](file://common/src/main/java/dev/engine_room/flywheel/backend/BackendConfig.java#L1-L200)
- [BackendDebugFlags.java:1-200](file://common/src/main/java/dev/engine_room/flywheel/backend/BackendDebugFlags.java#L1-L200)

## 核心组件
- MeshPool：集中管理网格实例与索引缓冲，支持批量提交与复用，减少CPU-GPU同步开销
- TextureBinder：维护纹理单元与绑定状态，避免重复绑定与状态抖动
- ShaderCache：缓存已编译着色器与中间结果，降低重复编译成本
- ProgramLinker：负责程序链接与变体选择，结合配置生成最优管线
- PipelineCompiler/FlwPipelines：构建并缓存渲染管线，减少每帧构建开销
- InstancedDrawManager：实例化绘制调度，合并批次，降低draw调用次数
- UniformBuffer：高效更新Uniform数据，减少频繁上传
- GlProgram/GlBufferType/GlStateTracker：底层OpenGL对象与状态管理

章节来源
- [MeshPool.java:1-200](file://common/src/main/java/dev/engine_room/flywheel/backend/engine/MeshPool.java#L1-L200)
- [TextureBinder.java:1-200](file://common/src/main/java/dev/engine_room/flywheel/backend/engine/TextureBinder.java#L1-L200)
- [ShaderCache.java:1-200](file://common/src/main/java/dev/engine_room/flywheel/backend/compile/core/ShaderCache.java#L1-L200)
- [ProgramLinker.java:1-200](file://common/src/main/java/dev/engine_room/flywheel/backend/compile/core/ProgramLinker.java#L1-L200)
- [PipelineCompiler.java:1-200](file://common/src/main/java/dev/engine_room/flywheel/backend/compile/PipelineCompiler.java#L1-L200)
- [FlwPipelines.java:1-200](file://common/src/main/java/dev/engine_room/flywheel/backend/compile/FlwPipelines.java#L1-L200)
- [InstancedDrawManager.java:1-200](file://common/src/main/java/dev/engine_room/flywheel/backend/engine/instancing/InstancedDrawManager.java#L1-L200)
- [UniformBuffer.java:1-200](file://common/src/main/java/dev/engine_room/flywheel/backend/engine/uniform/UniformBuffer.java#L1-L200)
- [GlProgram.java:1-200](file://common/src/main/java/dev/engine_room/flywheel/backend/gl/shader/GlProgram.java#L1-L200)
- [GlBufferType.java:1-200](file://common/src/main/java/dev/engine_room/flywheel/backend/gl/buffer/GlBufferType.java#L1-L200)
- [GlStateTracker.java:1-200](file://common/src/main/java/dev/engine_room/flywheel/backend/gl/GlStateTracker.java#L1-L200)

## 架构总览
下图展示从应用层到OpenGL驱动的GPU资源优化路径：编译期生成管线与着色器缓存，运行期通过MeshPool与InstancedDrawManager进行批渲染，TextureBinder最小化状态切换，UniformBuffer高效更新常量数据。

```mermaid
sequenceDiagram
participant App as "应用层"
participant Pool as "MeshPool"
participant DrawMgr as "InstancedDrawManager"
participant Tex as "TextureBinder"
participant Linker as "ProgramLinker"
participant Cache as "ShaderCache"
participant GL as "GlProgram/GlStateTracker"
App->>Pool : "请求网格实例/索引缓冲"
Pool-->>App : "返回可复用句柄"
App->>DrawMgr : "提交绘制任务(含材质/纹理)"
DrawMgr->>Tex : "批量绑定纹理(去重/排序)"
DrawMgr->>Linker : "获取或创建程序(带变体)"
Linker->>Cache : "查询/写入着色器缓存"
Cache-->>Linker : "命中/未命中"
Linker-->>DrawMgr : "返回程序句柄"
DrawMgr->>GL : "设置管线与Uniform"
DrawMgr->>GL : "执行批绘制调用"
GL-->>DrawMgr : "完成"
DrawMgr-->>App : "帧结束统计"
```

图表来源
- [MeshPool.java:1-200](file://common/src/main/java/dev/engine_room/flywheel/backend/engine/MeshPool.java#L1-L200)
- [InstancedDrawManager.java:1-200](file://common/src/main/java/dev/engine_room/flywheel/backend/engine/instancing/InstancedDrawManager.java#L1-L200)
- [TextureBinder.java:1-200](file://common/src/main/java/dev/engine_room/flywheel/backend/engine/TextureBinder.java#L1-L200)
- [ProgramLinker.java:1-200](file://common/src/main/java/dev/engine_room/flywheel/backend/compile/core/ProgramLinker.java#L1-L200)
- [ShaderCache.java:1-200](file://common/src/main/java/dev/engine_room/flywheel/backend/compile/core/ShaderCache.java#L1-L200)
- [GlProgram.java:1-200](file://common/src/main/java/dev/engine_room/flywheel/backend/gl/shader/GlProgram.java#L1-L200)
- [GlStateTracker.java:1-200](file://common/src/main/java/dev/engine_room/flywheel/backend/gl/GlStateTracker.java#L1-L200)

## 详细组件分析

### MeshPool：实例化与批渲染
- 职责：集中管理顶点/索引缓冲与实例数据，提供快速分配与回收；支持按材质/纹理分组进行批渲染
- 关键优化点：
  - 预分配与池化：减少动态分配导致的碎片与GC压力
  - 批次合并：同材质/纹理的绘制命令聚合，降低draw调用
  - 延迟上传：仅在必要时更新GPU缓冲，避免每帧全量上传
- 典型流程：
  - 申请实例句柄 -> 填充CPU侧数据 -> 提交到批次队列 -> 批量刷新至GPU -> 执行绘制

```mermaid
flowchart TD
Start(["开始"]) --> Alloc["分配实例句柄"]
Alloc --> Fill["填充顶点/索引/实例数据"]
Fill --> Group{"是否满足批次条件?"}
Group --> |是| Batch["加入批次队列"]
Group --> |否| Flush["立即刷新到GPU"]
Batch --> Flush
Flush --> Draw["执行批绘制"]
Draw --> End(["结束"])
```

图表来源
- [MeshPool.java:1-200](file://common/src/main/java/dev/engine_room/flywheel/backend/engine/MeshPool.java#L1-L200)
- [InstancedDrawManager.java:1-200](file://common/src/main/java/dev/engine_room/flywheel/backend/engine/instancing/InstancedDrawManager.java#L1-L200)

章节来源
- [MeshPool.java:1-200](file://common/src/main/java/dev/engine_room/flywheel/backend/engine/MeshPool.java#L1-L200)
- [InstancedDrawManager.java:1-200](file://common/src/main/java/dev/engine_room/flywheel/backend/engine/instancing/InstancedDrawManager.java#L1-L200)

### TextureBinder：纹理绑定优化
- 职责：维护纹理单元映射与当前绑定状态，确保同一帧内不重复绑定相同纹理
- 关键优化点：
  - 状态去重：比较当前与目标纹理ID，跳过无变化绑定
  - 单元分配：合理分配纹理单元，减少切换
  - 批内排序：对批次内纹理顺序进行排序，降低切换次数
- 典型流程：
  - 请求绑定纹理 -> 检查状态 -> 若不同则更新 -> 记录新状态

```mermaid
flowchart TD
TStart["请求绑定纹理"] --> Check["查询当前绑定状态"]
Check --> Same{"是否与目标一致?"}
Same --> |是| Skip["跳过绑定"]
Same --> |否| Update["更新纹理单元与状态"]
Update --> Record["记录新状态"]
Skip --> TEnd["完成"]
Record --> TEnd
```

图表来源
- [TextureBinder.java:1-200](file://common/src/main/java/dev/engine_room/flywheel/backend/engine/TextureBinder.java#L1-L200)
- [GlStateTracker.java:1-200](file://common/src/main/java/dev/engine_room/flywheel/backend/gl/GlStateTracker.java#L1-L200)

章节来源
- [TextureBinder.java:1-200](file://common/src/main/java/dev/engine_room/flywheel/backend/engine/TextureBinder.java#L1-L200)
- [GlStateTracker.java:1-200](file://common/src/main/java/dev/engine_room/flywheel/backend/gl/GlStateTracker.java#L1-L200)

### ShaderCache与ProgramLinker：着色器编译缓存与链接
- ShaderCache：缓存着色器编译结果与中间产物，避免重复编译
- ProgramLinker：根据材质/光照/透明度等选项生成程序变体，并进行链接与缓存
- 关键优化点：
  - 键值设计：基于材质属性、光照模式、透明度等组合生成唯一键
  - 懒加载：按需编译与链接，首次命中后缓存
  - 版本兼容：检测驱动/扩展差异，生成适配变体
- 典型流程：
  - 计算键值 -> 查询缓存 -> 未命中则编译/链接 -> 写入缓存 -> 返回程序句柄

```mermaid
sequenceDiagram
participant Caller as "调用方"
participant Cache as "ShaderCache"
participant Linker as "ProgramLinker"
Caller->>Cache : "查询程序(键值)"
alt 命中
Cache-->>Caller : "返回程序句柄"
else 未命中
Cache->>Linker : "编译与链接(变体)"
Linker-->>Cache : "写入缓存"
Cache-->>Caller : "返回程序句柄"
end
```

图表来源
- [ShaderCache.java:1-200](file://common/src/main/java/dev/engine_room/flywheel/backend/compile/core/ShaderCache.java#L1-L200)
- [ProgramLinker.java:1-200](file://common/src/main/java/dev/engine_room/flywheel/backend/compile/core/ProgramLinker.java#L1-L200)

章节来源
- [ShaderCache.java:1-200](file://common/src/main/java/dev/engine_room/flywheel/backend/compile/core/ShaderCache.java#L1-L200)
- [ProgramLinker.java:1-200](file://common/src/main/java/dev/engine_room/flywheel/backend/compile/core/ProgramLinker.java#L1-L200)

### PipelineCompiler与FlwPipelines：管线构建与复用
- PipelineCompiler：解析布局、材质与着色器，构建渲染管线
- FlwPipelines：集中管理与复用管线对象，减少每帧构建
- 关键优化点：
  - 管线键：基于输入布局、混合模式、深度测试等生成唯一键
  - 预构建：启动时预构建常用管线，降低首帧卡顿
  - 失效策略：资源变更时标记管线失效并重建

```mermaid
classDiagram
class PipelineCompiler {
+构建管线(布局,材质,着色器)
+验证兼容性()
+生成键()
}
class FlwPipelines {
+查找或创建(键)
+失效与重建()
+统计命中率()
}
PipelineCompiler --> FlwPipelines : "生成并注册"
```

图表来源
- [PipelineCompiler.java:1-200](file://common/src/main/java/dev/engine_room/flywheel/backend/compile/PipelineCompiler.java#L1-L200)
- [FlwPipelines.java:1-200](file://common/src/main/java/dev/engine_room/flywheel/backend/compile/FlwPipelines.java#L1-L200)

章节来源
- [PipelineCompiler.java:1-200](file://common/src/main/java/dev/engine_room/flywheel/backend/compile/PipelineCompiler.java#L1-L200)
- [FlwPipelines.java:1-200](file://common/src/main/java/dev/engine_room/flywheel/backend/compile/FlwPipelines.java#L1-L200)

### UniformBuffer：高效Uniform更新
- 职责：管理Uniform缓冲的分配、更新与上传
- 关键优化点：
  - 分段更新：仅更新变化的Uniform块
  - 对齐与打包：遵循Std140布局，减少带宽浪费
  - 异步上传：与渲染线程解耦，避免阻塞

```mermaid
flowchart TD
UStart["准备Uniform数据"] --> Pack["打包为Std140布局"]
Pack --> Diff{"是否有变化?"}
Diff --> |否| Skip["跳过上传"]
Diff --> |是| Upload["提交到UniformBuffer"]
Upload --> Bind["绑定到程序"]
Skip --> Bind
Bind --> UEnd["完成"]
```

图表来源
- [UniformBuffer.java:1-200](file://common/src/main/java/dev/engine_room/flywheel/backend/engine/uniform/UniformBuffer.java#L1-L200)
- [GlBufferType.java:1-200](file://common/src/main/java/dev/engine_room/flywheel/backend/gl/buffer/GlBufferType.java#L1-L200)

章节来源
- [UniformBuffer.java:1-200](file://common/src/main/java/dev/engine_room/flywheel/backend/engine/uniform/UniformBuffer.java#L1-L200)
- [GlBufferType.java:1-200](file://common/src/main/java/dev/engine_room/flywheel/backend/gl/buffer/GlBufferType.java#L1-L200)

## 依赖关系分析
- 编译期依赖：ShaderCache与ProgramLinker共同支撑管线构建，PipelineCompiler与FlwPipelines负责管线对象管理
- 运行期依赖：MeshPool与InstancedDrawManager协作完成批渲染；TextureBinder与GlStateTracker保证状态一致性；UniformBuffer与GlBufferType保障数据传输效率
- 外部依赖：OpenGL驱动通过GlProgram与状态跟踪接口暴露

```mermaid
graph LR
SC["ShaderCache"] --> PL["ProgramLinker"]
PC["PipelineCompiler"] --> FP["FlwPipelines"]
MP["MeshPool"] --> IDM["InstancedDrawManager"]
TB["TextureBinder"] --> GST["GlStateTracker"]
UB["UniformBuffer"] --> GBT["GlBufferType"]
PL --> GP["GlProgram"]
FP --> GP
IDM --> GP
```

图表来源
- [ShaderCache.java:1-200](file://common/src/main/java/dev/engine_room/flywheel/backend/compile/core/ShaderCache.java#L1-L200)
- [ProgramLinker.java:1-200](file://common/src/main/java/dev/engine_room/flywheel/backend/compile/core/ProgramLinker.java#L1-L200)
- [PipelineCompiler.java:1-200](file://common/src/main/java/dev/engine_room/flywheel/backend/compile/PipelineCompiler.java#L1-L200)
- [FlwPipelines.java:1-200](file://common/src/main/java/dev/engine_room/flywheel/backend/compile/FlwPipelines.java#L1-L200)
- [MeshPool.java:1-200](file://common/src/main/java/dev/engine_room/flywheel/backend/engine/MeshPool.java#L1-L200)
- [InstancedDrawManager.java:1-200](file://common/src/main/java/dev/engine_room/flywheel/backend/engine/instancing/InstancedDrawManager.java#L1-L200)
- [TextureBinder.java:1-200](file://common/src/main/java/dev/engine_room/flywheel/backend/engine/TextureBinder.java#L1-L200)
- [GlStateTracker.java:1-200](file://common/src/main/java/dev/engine_room/flywheel/backend/gl/GlStateTracker.java#L1-L200)
- [UniformBuffer.java:1-200](file://common/src/main/java/dev/engine_room/flywheel/backend/engine/uniform/UniformBuffer.java#L1-L200)
- [GlBufferType.java:1-200](file://common/src/main/java/dev/engine_room/flywheel/backend/gl/buffer/GlBufferType.java#L1-L200)
- [GlProgram.java:1-200](file://common/src/main/java/dev/engine_room/flywheel/backend/gl/shader/GlProgram.java#L1-L200)

章节来源
- [BackendConfig.java:1-200](file://common/src/main/java/dev/engine_room/flywheel/backend/BackendConfig.java#L1-L200)
- [BackendDebugFlags.java:1-200](file://common/src/main/java/dev/engine_room/flywheel/backend/BackendDebugFlags.java#L1-L200)

## 性能考量
- 缓冲区管理最佳实践
  - 优先使用静态/只读缓冲存储不变几何，动态更新部分使用独立缓冲
  - 合理选择GlBufferType，避免不必要的类型转换与对齐开销
  - 批量上传与延迟刷新，减少CPU-GPU同步点
- 纹理压缩格式选择
  - 根据平台与驱动特性选择合适压缩格式（如ETC2、ASTC），平衡体积与解码速度
  - 使用mipmap与合适的过滤模式，减少过采样与带宽压力
- 着色器编译缓存
  - 启用ShaderCache，避免重复编译；合理设计键值，避免缓存膨胀
  - 使用ProgramLinker生成最少必要变体，控制程序数量
- 批渲染优化
  - 通过MeshPool与InstancedDrawManager合并绘制，减少draw调用
  - TextureBinder对批次内纹理排序，降低状态切换
- 性能分析工具
  - 使用OpenGL调试输出与状态跟踪（GlStateTracker）定位多余绑定
  - 利用驱动级工具（如RenderDoc、NVIDIA Nsight Graphics）分析GPU时间线
  - 监控Uniform上传频率与大小，避免频繁小更新

[本节为通用指导，不直接分析具体文件]

## 故障排查指南
- 常见问题与定位
  - 纹理绑定抖动：检查TextureBinder状态去重逻辑与批次排序
  - 着色器编译缓慢：确认ShaderCache命中率与键值设计
  - 绘制调用过多：审查MeshPool批次合并与InstancedDrawManager调度
  - Uniform上传瓶颈：查看UniformBuffer分段更新与对齐策略
- 诊断步骤
  - 开启BackendDebugFlags中的相关标志，收集状态切换与上传统计
  - 使用GlStateTracker输出状态变化日志，定位异常切换
  - 借助驱动工具抓取帧，分析GPU时间线与带宽占用

章节来源
- [BackendDebugFlags.java:1-200](file://common/src/main/java/dev/engine_room/flywheel/backend/BackendDebugFlags.java#L1-200)
- [GlStateTracker.java:1-200](file://common/src/main/java/dev/engine_room/flywheel/backend/gl/GlStateTracker.java#L1-200)

## 结论
通过MeshPool的实例化与批渲染、TextureBinder的状态优化、ShaderCache与ProgramLinker的编译缓存、以及UniformBuffer的高效更新，Flywheel在GPU资源管理方面实现了显著的性能提升。结合合理的纹理压缩格式选择与性能分析工具，可进一步识别并消除常见瓶颈，达到稳定高效的渲染表现。

[本节为总结性内容，不直接分析具体文件]

## 附录
- 配置与开关
  - BackendConfig：控制后端行为与默认参数
  - BackendDebugFlags：调试与统计开关，辅助定位问题
- 参考实现路径
  - 缓冲区类型与对象：GlBufferType、GlProgram
  - 状态跟踪：GlStateTracker
  - 管线与程序：PipelineCompiler、FlwPipelines、ProgramLinker、ShaderCache
  - 引擎核心：MeshPool、InstancedDrawManager、TextureBinder、UniformBuffer

章节来源
- [BackendConfig.java:1-200](file://common/src/main/java/dev/engine_room/flywheel/backend/BackendConfig.java#L1-200)
- [BackendDebugFlags.java:1-200](file://common/src/main/java/dev/engine_room/flywheel/backend/BackendDebugFlags.java#L1-200)
- [GlBufferType.java:1-200](file://common/src/main/java/dev/engine_room/flywheel/backend/gl/buffer/GlBufferType.java#L1-200)
- [GlProgram.java:1-200](file://common/src/main/java/dev/engine_room/flywheel/backend/gl/shader/GlProgram.java#L1-200)
- [GlStateTracker.java:1-200](file://common/src/main/java/dev/engine_room/flywheel/backend/gl/GlStateTracker.java#L1-200)
- [PipelineCompiler.java:1-200](file://common/src/main/java/dev/engine_room/flywheel/backend/compile/PipelineCompiler.java#L1-200)
- [FlwPipelines.java:1-200](file://common/src/main/java/dev/engine_room/flywheel/backend/compile/FlwPipelines.java#L1-200)
- [ProgramLinker.java:1-200](file://common/src/main/java/dev/engine_room/flywheel/backend/compile/core/ProgramLinker.java#L1-200)
- [ShaderCache.java:1-200](file://common/src/main/java/dev/engine_room/flywheel/backend/compile/core/ShaderCache.java#L1-200)
- [MeshPool.java:1-200](file://common/src/main/java/dev/engine_room/flywheel/backend/engine/MeshPool.java#L1-200)
- [InstancedDrawManager.java:1-200](file://common/src/main/java/dev/engine_room/flywheel/backend/engine/instancing/InstancedDrawManager.java#L1-200)
- [TextureBinder.java:1-200](file://common/src/main/java/dev/engine_room/flywheel/backend/engine/TextureBinder.java#L1-200)
- [UniformBuffer.java:1-200](file://common/src/main/java/dev/engine_room/flywheel/backend/engine/uniform/UniformBuffer.java#L1-200)