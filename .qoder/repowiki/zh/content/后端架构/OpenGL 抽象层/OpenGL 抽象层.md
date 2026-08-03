# OpenGL 抽象层

<cite>
**本文引用的文件**   
- [Driver.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/gl/Driver.java)
- [GlObject.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/gl/GlObject.java)
- [Buffer.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/gl/buffer/Buffer.java)
- [GlBufferType.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/gl/buffer/GlBufferType.java)
- [GlProgram.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/gl/shader/GlProgram.java)
- [GlShader.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/gl/shader/GlShader.java)
- [ShaderType.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/gl/shader/ShaderType.java)
- [GlStateTracker.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/gl/GlStateTracker.java)
- [GlCompat.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/gl/GlCompat.java)
- [GlNumericType.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/gl/GlNumericType.java)
- [GlTextureUnit.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/gl/GlTextureUnit.java)
- [VertexAttribute.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/gl/array/vertex/VertexAttribute.java)
</cite>

## 更新摘要
**所做更改**
- 移除了已删除的低级GL工具类（GlVertexArray、GlFence、GlPrimitive、GlTexture、TextureBuffer、GlException、GlError）的相关文档内容
- 更新了架构总览和组件分析，反映当前OpenGL抽象层的简化结构
- 调整了依赖关系分析，移除对已删除类的引用
- 更新了故障排查指南，移除与已删除类相关的错误处理说明

## 目录
1. [简介](#简介)
2. [项目结构](#项目结构)
3. [核心组件](#核心组件)
4. [架构总览](#架构总览)
5. [详细组件分析](#详细组件分析)
6. [依赖关系分析](#依赖关系分析)
7. [性能考虑](#性能考虑)
8. [故障排查指南](#故障排查指南)
9. [结论](#结论)
10. [附录](#附录)

## 简介
本文件系统性梳理 Flywheel 的 OpenGL 抽象层，重点解释如何通过 Driver 接口统一底层 OpenGL API，以及 GlObject 基类与对象生命周期管理。经过间接后端清理后，抽象层已移除多个低级GL工具类，包括顶点数组、纹理、错误处理等组件，使架构更加精简。文档覆盖缓冲区管理（Buffer、GlBuffer）、着色器程序（GlShader、GlProgram）和状态跟踪（GlStateTracker）的实现要点；同时记录兼容性处理（GlCompat）。文末提供使用示例路径、性能优化建议与常见问题解决方案，帮助读者快速上手并高效使用抽象接口进行渲染操作。

## 项目结构
OpenGL 抽象层位于 common 模块的 backend/gl 包下，按职责划分为：
- 驱动与基础：Driver、GlObject、GlCompat、GlStateTracker
- 资源封装：buffer（Buffer、GlBufferType）、shader（GlShader、GlProgram、ShaderType）
- 辅助组件：array（VertexAttribute）、texture单元（GlTextureUnit）、数值类型（GlNumericType）

```mermaid
graph TB
subgraph "驱动与基础"
D["Driver"]
GO["GlObject"]
GC["GlCompat"]
GST["GlStateTracker"]
end
subgraph "资源封装"
BUF["Buffer"]
GBT["GlBufferType"]
SH["GlShader"]
PRG["GlProgram"]
ST["ShaderType"]
end
subgraph "辅助组件"
VA["VertexAttribute"]
TU["GlTextureUnit"]
NT["GlNumericType"]
end
D --> GO
D --> BUF
D --> SH
D --> PRG
GO --> BUF
GO --> SH
GO --> PRG
BUF --> GBT
SH --> ST
```

图表来源
- [Driver.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/gl/Driver.java)
- [GlObject.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/gl/GlObject.java)
- [Buffer.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/gl/buffer/Buffer.java)
- [GlBufferType.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/gl/buffer/GlBufferType.java)
- [GlShader.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/gl/shader/GlShader.java)
- [GlProgram.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/gl/shader/GlProgram.java)
- [ShaderType.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/gl/shader/ShaderType.java)

章节来源
- [Driver.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/gl/Driver.java)
- [GlObject.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/gl/GlObject.java)
- [Buffer.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/gl/buffer/Buffer.java)
- [GlBufferType.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/gl/buffer/GlBufferType.java)
- [GlShader.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/gl/shader/GlShader.java)
- [GlProgram.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/gl/shader/GlProgram.java)
- [ShaderType.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/gl/shader/ShaderType.java)

## 核心组件
- Driver：抽象出 OpenGL 上下文与资源创建入口，向上暴露统一的创建与销毁方法，向下屏蔽不同后端实现差异。
- GlObject：所有 OpenGL 资源的基类，负责句柄持有、引用计数与释放策略，确保跨平台一致的生命周期管理。
- Buffer/GlBufferType：通用缓冲抽象与缓冲类型定义，支持多种用途与数据更新模式。
- GlShader/GlProgram：着色器编译与程序链接封装，提供属性/统一变量查询与绑定能力。
- GlStateTracker：OpenGL 状态追踪，减少冗余状态切换。
- GlCompat：特性探测与兼容层，屏蔽不同 OpenGL 版本与扩展差异。
- VertexAttribute：顶点属性描述，用于定义顶点数据的布局和格式。
- GlTextureUnit：纹理单元管理，控制纹理绑定的纹理单元。
- GlNumericType：OpenGL 数值类型映射，处理数据类型转换。

**更新** 经过间接后端清理后，以下组件已被移除：GlVertexArray（顶点数组封装）、GlFence（同步原语）、GlPrimitive（图元封装）、GlTexture（纹理对象）、TextureBuffer（纹理缓冲）、GlException（异常类）、GlError（错误处理）。这些组件的功能已被重新设计或移至其他模块。

章节来源
- [Driver.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/gl/Driver.java)
- [GlObject.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/gl/GlObject.java)
- [Buffer.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/gl/buffer/Buffer.java)
- [GlBufferType.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/gl/buffer/GlBufferType.java)
- [GlShader.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/gl/shader/GlShader.java)
- [GlProgram.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/gl/shader/GlProgram.java)
- [ShaderType.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/gl/shader/ShaderType.java)
- [GlStateTracker.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/gl/GlStateTracker.java)
- [GlCompat.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/gl/GlCompat.java)
- [VertexAttribute.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/gl/array/vertex/VertexAttribute.java)
- [GlTextureUnit.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/gl/GlTextureUnit.java)
- [GlNumericType.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/gl/GlNumericType.java)

## 架构总览
下图展示了抽象层的核心交互：上层通过 Driver 获取资源实例，资源继承自 GlObject 统一管理生命周期；状态由 GlStateTracker 维护，兼容性由 GlCompat 处理。经过重构后，架构更加简洁，专注于核心的缓冲和着色器管理。

```mermaid
classDiagram
class Driver {
+创建缓冲()
+创建着色器()
+创建程序()
+销毁资源()
}
class GlObject {
+句柄 : int
+释放()
+是否有效()
}
class Buffer {
+大小 : int
+用途 : enum
+上传数据()
+映射()
}
class GlBufferType {
+类型 : enum
+目标 : enum
+访问模式 : enum
}
class GlShader {
+源码 : string
+类型 : ShaderType
+编译()
}
class GlProgram {
+附加着色器()
+链接()
+使用()
+查询统一变量位置()
}
class GlStateTracker {
+当前程序 : int
+切换状态()
}
class GlCompat {
+版本 : int
+扩展名 : list
+检测特性()
}
class VertexAttribute {
+布局 : Layout
+偏移 : int
+步长 : int
+类型 : GlNumericType
}
class GlTextureUnit {
+当前单元 : int
+绑定纹理()
+解绑纹理()
}
Driver --> GlObject : "创建/销毁"
GlObject <|-- Buffer
Buffer --> GlBufferType
GlObject <|-- GlShader
GlObject <|-- GlProgram
Driver --> GlStateTracker : "状态管理"
Driver --> GlCompat : "特性探测"
GlShader --> ShaderType
VertexAttribute --> GlNumericType
```

图表来源
- [Driver.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/gl/Driver.java)
- [GlObject.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/gl/GlObject.java)
- [Buffer.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/gl/buffer/Buffer.java)
- [GlBufferType.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/gl/buffer/GlBufferType.java)
- [GlShader.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/gl/shader/GlShader.java)
- [GlProgram.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/gl/shader/GlProgram.java)
- [ShaderType.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/gl/shader/ShaderType.java)
- [GlStateTracker.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/gl/GlStateTracker.java)
- [GlCompat.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/gl/GlCompat.java)
- [VertexAttribute.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/gl/array/vertex/VertexAttribute.java)
- [GlTextureUnit.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/gl/GlTextureUnit.java)
- [GlNumericType.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/gl/GlNumericType.java)

## 详细组件分析

### Driver 接口与对象生命周期
- 设计目标：将 OpenGL 上下文、资源创建与销毁统一在 Driver 中，避免上层直接调用原生 GL 函数。
- 生命周期：所有资源均继承 GlObject，通过引用计数或 RAII 风格释放；Driver 负责分配与回收，确保跨平台一致性。
- 典型流程：创建资源 -> 绑定/配置 -> 使用 -> 释放。

```mermaid
sequenceDiagram
participant App as "应用代码"
participant Driver as "Driver"
participant Obj as "GlObject子类"
participant State as "GlStateTracker"
App->>Driver : 创建资源(参数)
Driver-->>Obj : new 具体资源
App->>Obj : 配置(上传数据/设置属性)
App->>State : 切换状态(绑定/启用)
App->>Driver : 执行绘制/计算
App->>Obj : 释放(引用计数归零)
Obj-->>Driver : 通知销毁
```

图表来源
- [Driver.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/gl/Driver.java)
- [GlObject.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/gl/GlObject.java)
- [GlStateTracker.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/gl/GlStateTracker.java)

章节来源
- [Driver.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/gl/Driver.java)
- [GlObject.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/gl/GlObject.java)

### 缓冲区管理（Buffer、GlBufferType）
- Buffer：定义缓冲抽象，包含大小、用途与数据访问接口（上传、映射等），屏蔽具体实现细节。
- GlBufferType：缓冲类型枚举，定义了不同类型的缓冲目标（如顶点缓冲、索引缓冲、统一变量缓冲等）。
- 复杂度与优化：频繁上传数据建议使用动态缓冲或映射写入；批量更新可减少状态切换次数。

```mermaid
flowchart TD
Start(["开始"]) --> Create["创建缓冲(Buffer)"]
Create --> SetType["设置缓冲类型(GlBufferType)"]
SetType --> Upload{"需要上传数据?"}
Upload --> |是| Data["上传数据(静态/动态)"]
Upload --> |否| Use["直接使用已存在数据"]
Data --> Draw["参与绘制/计算"]
Use --> Draw
Draw --> Release["释放引用计数"]
Release --> End(["结束"])
```

图表来源
- [Buffer.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/gl/buffer/Buffer.java)
- [GlBufferType.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/gl/buffer/GlBufferType.java)

章节来源
- [Buffer.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/gl/buffer/Buffer.java)
- [GlBufferType.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/gl/buffer/GlBufferType.java)

### 着色器程序（GlShader、GlProgram）
- GlShader：封装单个着色器源与编译过程，支持顶点/片段/计算等不同类型（通过 ShaderType 枚举）。
- GlProgram：组合多个着色器并进行链接，提供统一变量与属性位置查询、程序切换等功能。
- 错误处理：编译/链接失败时通过适当的错误机制上报，便于定位问题。

```mermaid
sequenceDiagram
participant App as "应用代码"
participant Sh as "GlShader"
participant Pr as "GlProgram"
App->>Sh : 创建着色器(源码, ShaderType)
Sh-->>App : 编译结果(成功/失败)
App->>Pr : 创建程序
App->>Pr : 附加着色器
Pr-->>App : 链接检查
App->>Pr : 使用程序
App->>Pr : 设置统一变量/属性
App->>Pr : 执行绘制/计算
App->>Pr : 释放引用计数
```

图表来源
- [GlShader.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/gl/shader/GlShader.java)
- [GlProgram.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/gl/shader/GlProgram.java)
- [ShaderType.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/gl/shader/ShaderType.java)

章节来源
- [GlShader.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/gl/shader/GlShader.java)
- [GlProgram.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/gl/shader/GlProgram.java)
- [ShaderType.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/gl/shader/ShaderType.java)

### 顶点属性（VertexAttribute）
- 功能：定义顶点属性的布局信息，包括偏移、步长和数据类型。
- 最佳实践：将多个属性的布局集中管理，减少重复绑定；按需启用属性以降低带宽消耗。
- 数据类型：通过 GlNumericType 枚举支持各种数值类型的映射。

```mermaid
flowchart TD
Start(["开始"]) --> CreateAttr["创建VertexAttribute"]
CreateAttr --> SetLayout["设置布局(偏移, 步长)"]
SetLayout --> SetType["设置数据类型(GlNumericType)"]
SetType --> Bind["绑定到缓冲"]
Bind --> Enable["启用属性"]
Enable --> Draw["提交绘制命令"]
Draw --> Unbind["解绑属性"]
Unbind --> Release["释放引用计数"]
Release --> End(["结束"])
```

图表来源
- [VertexAttribute.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/gl/array/vertex/VertexAttribute.java)
- [GlNumericType.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/gl/GlNumericType.java)

章节来源
- [VertexAttribute.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/gl/array/vertex/VertexAttribute.java)
- [GlNumericType.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/gl/GlNumericType.java)

### 状态跟踪机制（GlStateTracker）
- 作用：缓存当前 OpenGL 状态（如当前程序等），避免不必要的状态切换。
- 优势：降低驱动层开销，提升渲染吞吐；在复杂场景中尤为重要。
- 使用方式：通过 GlStateTracker 提供的切换方法，自动判断是否需要更新状态。

章节来源
- [GlStateTracker.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/gl/GlStateTracker.java)

### 兼容性处理（GlCompat）
- 功能：探测 OpenGL 版本与扩展，提供特性开关与适配逻辑。
- 价值：屏蔽不同硬件与驱动差异，保证跨平台一致性。
- 使用场景：根据特性选择最优实现路径（如 DSA、特定扩展等）。

章节来源
- [GlCompat.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/gl/GlCompat.java)

### 纹理单元管理（GlTextureUnit）
- 功能：管理纹理单元的绑定和解绑操作。
- 使用场景：在多纹理渲染时，需要正确管理纹理单元的切换。

章节来源
- [GlTextureUnit.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/gl/GlTextureUnit.java)

## 依赖关系分析
- 耦合性：Driver 作为中心入口，依赖 GlObject 及各类资源实现；GlObject 被所有资源继承，形成清晰的层次结构。
- 内聚性：每个资源类职责单一，专注于自身功能（如 Buffer 仅处理缓冲相关操作）。
- 外部依赖：GlStateTracker、GlCompat 为横切关注点，被多处复用。
- 组件依赖：VertexAttribute 依赖 GlNumericType 进行数据类型映射。

**更新** 经过间接后端清理后，依赖关系更加简洁，移除了对已删除组件的依赖。

```mermaid
graph LR
Driver --> GlObject
GlObject --> Buffer
Buffer --> GlBufferType
GlObject --> GlShader
GlObject --> GlProgram
Driver --> GlStateTracker
Driver --> GlCompat
GlShader --> ShaderType
VertexAttribute --> GlNumericType
```

图表来源
- [Driver.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/gl/Driver.java)
- [GlObject.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/gl/GlObject.java)
- [Buffer.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/gl/buffer/Buffer.java)
- [GlBufferType.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/gl/buffer/GlBufferType.java)
- [GlShader.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/gl/shader/GlShader.java)
- [GlProgram.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/gl/shader/GlProgram.java)
- [ShaderType.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/gl/shader/ShaderType.java)
- [GlStateTracker.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/gl/GlStateTracker.java)
- [GlCompat.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/gl/GlCompat.java)
- [VertexAttribute.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/gl/array/vertex/VertexAttribute.java)
- [GlNumericType.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/gl/GlNumericType.java)

章节来源
- [Driver.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/gl/Driver.java)
- [GlObject.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/gl/GlObject.java)

## 性能考虑
- 减少状态切换：利用 GlStateTracker 合并状态更新，避免频繁绑定/解绑。
- 批量操作：将多次数据上传合并为一次，或使用映射写入减少拷贝。
- 资源复用：重用缓冲与着色器对象，避免频繁创建销毁。
- 选择合适的用途：根据数据更新频率选择静态/动态缓冲，降低带宽压力。
- 顶点属性优化：合理设置顶点属性的偏移和步长，减少内存浪费。
- 纹理单元管理：正确使用纹理单元，避免不必要的切换。

## 故障排查指南
- 常见错误：
  - 着色器编译/链接失败：检查源码语法与统一变量命名，查看编译日志。
  - 缓冲区越界：确认上传数据大小与缓冲容量匹配。
  - 顶点属性配置错误：检查偏移、步长和数据类型设置。
  - 状态切换问题：确认 GlStateTracker 的状态管理是否正确。
- 调试技巧：
  - 在关键操作后调用错误检查，定位问题源头。
  - 启用详细日志，记录状态切换与资源生命周期。
  - 使用最小化复现案例隔离问题。
  - 检查顶点属性布局的正确性。

**更新** 由于 GlError 和 GlException 类已被移除，错误处理机制可能已重新设计，请参考新的错误处理实现。

章节来源
- [GlStateTracker.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/gl/GlStateTracker.java)
- [GlCompat.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/gl/GlCompat.java)
- [VertexAttribute.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/gl/array/vertex/VertexAttribute.java)
- [GlNumericType.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/gl/GlNumericType.java)

## 结论
Flywheel 的 OpenGL 抽象层通过 Driver 接口与 GlObject 基类实现了统一的资源管理与生命周期控制，结合 GlStateTracker 与 GlCompat 提供了健壮的状态跟踪与兼容性支持。经过间接后端清理后，架构更加简洁，移除了多个低级的GL工具类，专注于核心的缓冲和着色器管理。该设计使上层渲染代码简洁可靠，同时为性能优化与跨平台适配奠定基础。遵循本文档的最佳实践与故障排查建议，可有效提升开发效率与运行稳定性。

## 附录
- 使用示例路径（参考以下文件中的实际用法）：
  - 缓冲区创建与上传：[Buffer.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/gl/buffer/Buffer.java)、[GlBufferType.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/gl/buffer/GlBufferType.java)
  - 着色器编译与程序链接：[GlShader.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/gl/shader/GlShader.java)、[GlProgram.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/gl/shader/GlProgram.java)、[ShaderType.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/gl/shader/ShaderType.java)
  - 顶点属性设置：[VertexAttribute.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/gl/array/vertex/VertexAttribute.java)、[GlNumericType.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/gl/GlNumericType.java)
  - 状态跟踪与兼容性：[GlStateTracker.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/gl/GlStateTracker.java)、[GlCompat.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/gl/GlCompat.java)
  - 纹理单元管理：[GlTextureUnit.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/gl/GlTextureUnit.java)