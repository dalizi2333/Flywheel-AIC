# 实例API

<cite>
**本文档引用的文件**   
- [Instance.java](file://common/src/api/java/dev/engine_room/flywheel/api/instance/Instance.java)
- [InstanceHandle.java](file://common/src/api/java/dev/engine_room/flywheel/api/instance/InstanceHandle.java)
- [Instancer.java](file://common/src/api/java/dev/engine_room/flywheel/api/instance/Instancer.java)
- [InstancerProvider.java](file://common/src/api/java/dev/engine_room/flywheel/api/instance/InstancerProvider.java)
- [InstanceType.java](file://common/src/api/java/dev/engine_room/flywheel/api/instance/InstanceType.java)
- [InstanceWriter.java](file://common/src/api/java/dev/engine_room/flywheel/api/instance/InstanceWriter.java)
- [Layout.java](file://common/src/api/java/dev/engine_room/flywheel/api/layout/Layout.java)
- [LayoutBuilder.java](file://common/src/api/java/dev/engine_room/flywheel/api/layout/LayoutBuilder.java)
- [ElementType.java](file://common/src/api/java/dev/engine_room/flywheel/api/layout/ElementType.java)
- [ArrayElementType.java](file://common/src/api/java/dev/engine_room/flywheel/api/layout/ArrayElementType.java)
- [MatrixElementType.java](file://common/src/api/java/dev/engine_room/flywheel/api/layout/MatrixElementType.java)
- [ScalarElementType.java](file://common/src/api/java/dev/engine_room/flywheel/api/layout/ScalarElementType.java)
- [VectorElementType.java](file://common/src/api/java/dev/engine_room/flywheel/api/layout/VectorElementType.java)
- [FloatRepr.java](file://common/src/api/java/dev/engine_room/flywheel/api/layout/FloatRepr.java)
- [IntegerRepr.java](file://common/src/api/java/dev/engine_room/flywheel/api/layout/IntegerRepr.java)
- [UnsignedIntegerRepr.java](file://common/src/api/java/dev/engine_room/flywheel/api/layout/UnsignedIntegerRepr.java)
- [ValueRepr.java](file://common/src/api/java/dev/engine_room/flywheel/api/layout/ValueRepr.java)
- [Engine.java](file://common/src/api/java/dev/engine_room/flywheel/api/backend/Engine.java)
- [BackendManager.java](file://common/src/api/java/dev/engine_room/flywheel/api/backend/BackendManager.java)
- [AbstractInstancer.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/AbstractInstancer.java)
- [BaseInstancer.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/BaseInstancer.java)
- [InstancedInstancer.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/instancing/InstancedInstancer.java)
- [InstancerKey.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/InstancerKey.java)
- [InstancerProviderImpl.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/InstancerProviderImpl.java)
- [InstanceHandleImpl.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/InstanceHandleImpl.java)
- [DrawManager.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/DrawManager.java)
- [InstancedDrawManager.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/instancing/InstancedDrawManager.java)
</cite>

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
本参考文档面向Flywheel的实例系统API，聚焦于Instance、InstanceHandle、Instancer、InstancerProvider等接口的使用方式与最佳实践。内容涵盖：
- 实例的创建、更新、销毁生命周期
- 实例数据写入与批量操作
- 布局定义与类型系统（Layout、ElementType）
- 动态可视化效果的实现思路
- 内存管理与资源清理的最佳实践

该文档旨在帮助开发者快速理解并高效使用Flywheel的实例化渲染管线，同时提供可操作的流程图与架构图，便于在复杂场景中定位问题与优化性能。

## 项目结构
Flywheel将实例系统的API与后端实现分离：
- API层位于 common/src/api/java/dev/engine_room/flywheel/api/instance 与 layout 包中，提供稳定的接口与类型定义
- 后端实现位于 common/src/backend/java/dev/engine_room/flywheel/backend/engine 及其子包，负责具体的实例管理、缓冲更新与绘制调度

```mermaid
graph TB
subgraph "API层"
A_Instance["Instance"]
A_Handle["InstanceHandle"]
A_Instancer["Instancer"]
A_Provider["InstancerProvider"]
A_Type["InstanceType"]
A_Writer["InstanceWriter"]
A_Layout["Layout / LayoutBuilder"]
A_Elem["ElementType / *Element*"]
end
subgraph "后端实现"
B_Abstract["AbstractInstancer"]
B_Base["BaseInstancer"]
B_Instanced["InstancedInstancer"]
B_Key["InstancerKey"]
B_ProvImpl["InstancerProviderImpl"]
B_HandleImpl["InstanceHandleImpl"]
B_DrawMgr["DrawManager / InstancedDrawManager"]
end
A_Provider --> B_ProvImpl
A_Instancer --> B_Abstract
B_Abstract --> B_Base
B_Base --> B_Instanced
A_Handle --> B_HandleImpl
A_Layout --> A_Elem
B_Instanced --> B_DrawMgr
```

图表来源
- [InstancerProvider.java](file://common/src/api/java/dev/engine_room/flywheel/api/instance/InstancerProvider.java)
- [InstancerProviderImpl.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/InstancerProviderImpl.java)
- [Instancer.java](file://common/src/api/java/dev/engine_room/flywheel/api/instance/Instancer.java)
- [AbstractInstancer.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/AbstractInstancer.java)
- [BaseInstancer.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/BaseInstancer.java)
- [InstancedInstancer.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/instancing/InstancedInstancer.java)
- [InstanceHandle.java](file://common/src/api/java/dev/engine_room/flywheel/api/instance/InstanceHandle.java)
- [InstanceHandleImpl.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/InstanceHandleImpl.java)
- [Layout.java](file://common/src/api/java/dev/engine_room/flywheel/api/layout/Layout.java)
- [ElementType.java](file://common/src/api/java/dev/engine_room/flywheel/api/layout/ElementType.java)
- [DrawManager.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/DrawManager.java)
- [InstancedDrawManager.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/instancing/InstancedDrawManager.java)

章节来源
- [Engine.java](file://common/src/api/java/dev/engine_room/flywheel/api/backend/Engine.java)
- [BackendManager.java](file://common/src/api/java/dev/engine_room/flywheel/api/backend/BackendManager.java)

## 核心组件
本节概述实例系统的核心接口与其职责边界，帮助读者建立整体认知。

- Instance：表示单个实例的数据视图，用于读取或写入实例属性（如位置、颜色、缩放等）。通常通过InstanceWriter进行批量写入。
- InstanceHandle：对具体实例的引用句柄，支持查询、更新与销毁等操作。
- Instancer：实例管理器，负责实例的创建、更新、销毁以及批处理提交。
- InstancerProvider：工厂提供者，根据InstanceType与Layout生成对应的Instancer实例。
- InstanceType：实例类型的标识，决定实例数据的结构与语义。
- InstanceWriter：用于高效写入实例数据的写入器，支持批量更新。
- Layout与ElementType：描述实例数据的布局与元素类型，包括标量、向量、矩阵、数组等。

章节来源
- [Instance.java](file://common/src/api/java/dev/engine_room/flywheel/api/instance/Instance.java)
- [InstanceHandle.java](file://common/src/api/java/dev/engine_room/flywheel/api/instance/InstanceHandle.java)
- [Instancer.java](file://common/src/api/java/dev/engine_room/flywheel/api/instance/Instancer.java)
- [InstancerProvider.java](file://common/src/api/java/dev/engine_room/flywheel/api/instance/InstancerProvider.java)
- [InstanceType.java](file://common/src/api/java/dev/engine_room/flywheel/api/instance/InstanceType.java)
- [InstanceWriter.java](file://common/src/api/java/dev/engine_room/flywheel/api/instance/InstanceWriter.java)
- [Layout.java](file://common/src/api/java/dev/engine_room/flywheel/api/layout/Layout.java)
- [LayoutBuilder.java](file://common/src/api/java/dev/engine_room/flywheel/api/layout/LayoutBuilder.java)
- [ElementType.java](file://common/src/api/java/dev/engine_room/flywheel/api/layout/ElementType.java)
- [ArrayElementType.java](file://common/src/api/java/dev/engine_room/flywheel/api/layout/ArrayElementType.java)
- [MatrixElementType.java](file://common/src/api/java/dev/engine_room/flywheel/api/layout/MatrixElementType.java)
- [ScalarElementType.java](file://common/src/api/java/dev/engine_room/flywheel/api/layout/ScalarElementType.java)
- [VectorElementType.java](file://common/src/api/java/dev/engine_room/flywheel/api/layout/VectorElementType.java)
- [FloatRepr.java](file://common/src/api/java/dev/engine_room/flywheel/api/layout/FloatRepr.java)
- [IntegerRepr.java](file://common/src/api/java/dev/engine_room/flywheel/api/layout/IntegerRepr.java)
- [UnsignedIntegerRepr.java](file://common/src/api/java/dev/engine_room/flywheel/api/layout/UnsignedIntegerRepr.java)
- [ValueRepr.java](file://common/src/api/java/dev/engine_room/flywheel/api/layout/ValueRepr.java)

## 架构总览
下图展示了从API到后端的调用链路与关键对象交互。

```mermaid
sequenceDiagram
participant App as "应用代码"
participant Provider as "InstancerProvider"
participant Instancer as "Instancer"
participant Writer as "InstanceWriter"
participant Handle as "InstanceHandle"
participant DrawMgr as "DrawManager/InstancedDrawManager"
App->>Provider : "获取Instancer(基于InstanceType与Layout)"
Provider-->>App : "返回Instancer实例"
App->>Instancer : "创建实例(返回Handle)"
Instancer-->>App : "InstanceHandle"
App->>Instancer : "获取InstanceWriter"
Instancer-->>App : "InstanceWriter"
App->>Writer : "批量写入实例数据"
Writer-->>App : "完成写入"
App->>Instancer : "提交更新"
Instancer->>DrawMgr : "注册绘制命令"
DrawMgr-->>App : "准备下一帧绘制"
App->>Instancer : "销毁实例(Handle)"
Instancer-->>App : "释放资源"
```

图表来源
- [InstancerProvider.java](file://common/src/api/java/dev/engine_room/flywheel/api/instance/InstancerProvider.java)
- [Instancer.java](file://common/src/api/java/dev/engine_room/flywheel/api/instance/Instancer.java)
- [InstanceWriter.java](file://common/src/api/java/dev/engine_room/flywheel/api/instance/InstanceWriter.java)
- [InstanceHandle.java](file://common/src/api/java/dev/engine_room/flywheel/api/instance/InstanceHandle.java)
- [InstancedDrawManager.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/instancing/InstancedDrawManager.java)

## 详细组件分析

### 实例生命周期：创建、更新、销毁
- 创建流程
  - 通过InstancerProvider获取Instancer
  - 调用Instancer创建实例，得到InstanceHandle
  - 使用InstanceWriter批量写入初始数据
  - 提交更新以生效
- 更新流程
  - 每帧或按需获取InstanceWriter
  - 批量写入变化数据
  - 提交更新，由后端合并为绘制命令
- 销毁流程
  - 调用Instancer销毁对应Handle
  - 释放相关GPU/CPU资源

```mermaid
flowchart TD
Start(["开始"]) --> Create["创建实例<br/>Instancer.create()"]
Create --> GetWriter["获取InstanceWriter"]
GetWriter --> BatchWrite["批量写入数据"]
BatchWrite --> Submit["提交更新"]
Submit --> UpdateLoop{"是否继续更新?"}
UpdateLoop --> |是| GetWriter
UpdateLoop --> |否| Destroy["销毁实例<br/>Instancer.destroy(handle)"]
Destroy --> End(["结束"])
```

章节来源
- [Instancer.java](file://common/src/api/java/dev/engine_room/flywheel/api/instance/Instancer.java)
- [InstanceWriter.java](file://common/src/api/java/dev/engine_room/flywheel/api/instance/InstanceWriter.java)
- [InstanceHandle.java](file://common/src/api/java/dev/engine_room/flywheel/api/instance/InstanceHandle.java)

### 实例数据写入与批量操作
- InstanceWriter提供高效的批量写入能力，避免频繁CPU-GPU同步
- 建议按帧或批次聚合更新，减少提交次数
- 对于高频变化的属性（如位置、颜色），优先使用向量/矩阵类型以减少序列化开销

```mermaid
classDiagram
class InstanceWriter {
+写入标量字段()
+写入向量字段()
+写入矩阵字段()
+批量提交()
}
class Instancer {
+获取InstanceWriter()
+提交更新()
}
class Instance {
+读取字段()
+设置字段()
}
Instancer --> InstanceWriter : "提供写入器"
InstanceWriter --> Instance : "写入数据"
```

图表来源
- [InstanceWriter.java](file://common/src/api/java/dev/engine_room/flywheel/api/instance/InstanceWriter.java)
- [Instancer.java](file://common/src/api/java/dev/engine_room/flywheel/api/instance/Instancer.java)
- [Instance.java](file://common/src/api/java/dev/engine_room/flywheel/api/instance/Instance.java)

章节来源
- [InstanceWriter.java](file://common/src/api/java/dev/engine_room/flywheel/api/instance/InstanceWriter.java)
- [Instancer.java](file://common/src/api/java/dev/engine_room/flywheel/api/instance/Instancer.java)

### 布局定义与类型系统
- LayoutBuilder用于构建实例数据的布局，声明每个字段的类型与顺序
- ElementType体系包括标量、向量、矩阵、数组等，支持浮点、整数、无符号整数等表示
- 合理选择数据类型可减少内存占用与带宽消耗

```mermaid
classDiagram
class LayoutBuilder {
+添加字段()
+构建Layout()
}
class Layout {
+获取字段偏移()
+计算步长()
}
class ScalarElementType
class VectorElementType
class MatrixElementType
class ArrayElementType
class FloatRepr
class IntegerRepr
class UnsignedIntegerRepr
class ValueRepr
LayoutBuilder --> Layout : "构建"
Layout --> ScalarElementType : "包含"
Layout --> VectorElementType : "包含"
Layout --> MatrixElementType : "包含"
Layout --> ArrayElementType : "包含"
ScalarElementType --> ValueRepr : "表示"
VectorElementType --> ValueRepr : "表示"
MatrixElementType --> ValueRepr : "表示"
ArrayElementType --> ValueRepr : "表示"
```

图表来源
- [LayoutBuilder.java](file://common/src/api/java/dev/engine_room/flywheel/api/layout/LayoutBuilder.java)
- [Layout.java](file://common/src/api/java/dev/engine_room/flywheel/api/layout/Layout.java)
- [ScalarElementType.java](file://common/src/api/java/dev/engine_room/flywheel/api/layout/ScalarElementType.java)
- [VectorElementType.java](file://common/src/api/java/dev/engine_room/flywheel/api/layout/VectorElementType.java)
- [MatrixElementType.java](file://common/src/api/java/dev/engine_room/flywheel/api/layout/MatrixElementType.java)
- [ArrayElementType.java](file://common/src/api/java/dev/engine_room/flywheel/api/layout/ArrayElementType.java)
- [FloatRepr.java](file://common/src/api/java/dev/engine_room/flywheel/api/layout/FloatRepr.java)
- [IntegerRepr.java](file://common/src/api/java/dev/engine_room/flywheel/api/layout/IntegerRepr.java)
- [UnsignedIntegerRepr.java](file://common/src/api/java/dev/engine_room/flywheel/api/layout/UnsignedIntegerRepr.java)
- [ValueRepr.java](file://common/src/api/java/dev/engine_room/flywheel/api/layout/ValueRepr.java)

章节来源
- [LayoutBuilder.java](file://common/src/api/java/dev/engine_room/flywheel/api/layout/LayoutBuilder.java)
- [Layout.java](file://common/src/api/java/dev/engine_room/flywheel/api/layout/Layout.java)
- [ElementType.java](file://common/src/api/java/dev/engine_room/flywheel/api/layout/ElementType.java)

### 动态可视化效果示例思路
- 使用InstancerProvider创建特定InstanceType的Instancer
- 每帧通过InstanceWriter批量更新位置、旋转、缩放等属性
- 结合布局中的向量/矩阵字段实现平滑动画
- 利用InstancedDrawManager进行批量绘制，提升渲染效率

```mermaid
sequenceDiagram
participant Visual as "可视化逻辑"
participant Instancer as "Instancer"
participant Writer as "InstanceWriter"
participant DrawMgr as "InstancedDrawManager"
Visual->>Instancer : "每帧获取InstanceWriter"
Instancer-->>Visual : "返回InstanceWriter"
Visual->>Writer : "批量更新位置/颜色/缩放"
Writer-->>Visual : "写入完成"
Visual->>Instancer : "提交更新"
Instancer->>DrawMgr : "注册批量绘制"
DrawMgr-->>Visual : "下一帧渲染"
```

图表来源
- [Instancer.java](file://common/src/api/java/dev/engine_room/flywheel/api/instance/Instancer.java)
- [InstanceWriter.java](file://common/src/api/java/dev/engine_room/flywheel/api/instance/InstanceWriter.java)
- [InstancedDrawManager.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/instancing/InstancedDrawManager.java)

章节来源
- [Instancer.java](file://common/src/api/java/dev/engine_room/flywheel/api/instance/Instancer.java)
- [InstanceWriter.java](file://common/src/api/java/dev/engine_room/flywheel/api/instance/InstanceWriter.java)
- [InstancedDrawManager.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/instancing/InstancedDrawManager.java)

### 内存管理与资源清理最佳实践
- 及时销毁不再使用的实例，避免内存泄漏
- 使用InstanceWriter批量写入，减少CPU-GPU同步开销
- 合理设计Layout，避免不必要的字段与对齐浪费
- 在引擎关闭或场景切换时，统一释放所有Instancer与实例资源

章节来源
- [InstanceHandle.java](file://common/src/api/java/dev/engine_room/flywheel/api/instance/InstanceHandle.java)
- [Instancer.java](file://common/src/api/java/dev/engine_room/flywheel/api/instance/Instancer.java)
- [Layout.java](file://common/src/api/java/dev/engine_room/flywheel/api/layout/Layout.java)

## 依赖关系分析
下图展示API与后端实现的依赖关系，以及关键类之间的交互。

```mermaid
graph LR
A_Provider["InstancerProvider(API)"] --> B_ProvImpl["InstancerProviderImpl(实现)"]
A_Instancer["Instancer(API)"] --> B_Abstract["AbstractInstancer(抽象)"]
B_Abstract --> B_Base["BaseInstancer(基础)"]
B_Base --> B_Instanced["InstancedInstancer(具体)"]
A_Handle["InstanceHandle(API)"] --> B_HandleImpl["InstanceHandleImpl(实现)"]
B_Instanced --> B_Key["InstancerKey(键)"]
B_Instanced --> B_DrawMgr["InstancedDrawManager(绘制)"]
```

图表来源
- [InstancerProvider.java](file://common/src/api/java/dev/engine_room/flywheel/api/instance/InstancerProvider.java)
- [InstancerProviderImpl.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/InstancerProviderImpl.java)
- [Instancer.java](file://common/src/api/java/dev/engine_room/flywheel/api/instance/Instancer.java)
- [AbstractInstancer.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/AbstractInstancer.java)
- [BaseInstancer.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/BaseInstancer.java)
- [InstancedInstancer.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/instancing/InstancedInstancer.java)
- [InstanceHandle.java](file://common/src/api/java/dev/engine_room/flywheel/api/instance/InstanceHandle.java)
- [InstanceHandleImpl.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/InstanceHandleImpl.java)
- [InstancerKey.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/InstancerKey.java)
- [InstancedDrawManager.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/instancing/InstancedDrawManager.java)

章节来源
- [InstancerProvider.java](file://common/src/api/java/dev/engine_room/flywheel/api/instance/InstancerProvider.java)
- [InstancerProviderImpl.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/InstancerProviderImpl.java)
- [Instancer.java](file://common/src/api/java/dev/engine_room/flywheel/api/instance/Instancer.java)
- [AbstractInstancer.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/AbstractInstancer.java)
- [BaseInstancer.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/BaseInstancer.java)
- [InstancedInstancer.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/instancing/InstancedInstancer.java)
- [InstanceHandle.java](file://common/src/api/java/dev/engine_room/flywheel/api/instance/InstanceHandle.java)
- [InstanceHandleImpl.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/InstanceHandleImpl.java)
- [InstancerKey.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/InstancerKey.java)
- [InstancedDrawManager.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/instancing/InstancedDrawManager.java)

## 性能考虑
- 批量写入：使用InstanceWriter一次性写入多个实例数据，减少提交次数
- 布局优化：选择合适的ElementType与ValueRepr，避免过度对齐与冗余字段
- 绘制合并：通过InstancedDrawManager合并绘制命令，降低驱动开销
- 更新频率控制：对非关键属性降低更新频率，避免每帧全量刷新
- 资源复用：重用Instancer与Layout对象，避免重复创建带来的开销

[本节为通用指导，不直接分析具体文件]

## 故障排查指南
- 实例未显示
  - 检查InstanceWriter是否正确写入布局字段
  - 确认Instancer已提交更新
  - 验证DrawManager是否注册了绘制命令
- 内存泄漏
  - 确保销毁所有InstanceHandle
  - 在引擎关闭时释放Instancer与相关资源
- 性能下降
  - 减少每帧更新次数
  - 优化Layout字段类型与数量
  - 检查是否存在频繁的CPU-GPU同步

章节来源
- [InstanceWriter.java](file://common/src/api/java/dev/engine_room/flywheel/api/instance/InstanceWriter.java)
- [Instancer.java](file://common/src/api/java/dev/engine_room/flywheel/api/instance/Instancer.java)
- [InstancedDrawManager.java](file://common/src/backend/java/dev/engine_room/flywheel/backend/engine/instancing/InstancedDrawManager.java)
- [InstanceHandle.java](file://common/src/api/java/dev/engine_room/flywheel/api/instance/InstanceHandle.java)

## 结论
Flywheel的实例系统通过清晰的API设计与强大的后端实现，提供了高效、灵活的实例化渲染能力。掌握Instance、InstanceHandle、Instancer、InstancerProvider等接口的使用方式，结合合理的布局定义与批量写入策略，能够显著提升动态可视化效果的性能与可维护性。遵循内存管理与资源清理的最佳实践，可确保系统在大规模实例场景下的稳定运行。

[本节为总结性内容，不直接分析具体文件]

## 附录
- 常用接口速查
  - InstancerProvider：获取Instancer
  - Instancer：创建、更新、销毁实例
  - InstanceWriter：批量写入实例数据
  - InstanceHandle：实例句柄，支持查询与销毁
  - LayoutBuilder：构建实例布局
  - ElementType：定义字段类型

章节来源
- [InstancerProvider.java](file://common/src/api/java/dev/engine_room/flywheel/api/instance/InstancerProvider.java)
- [Instancer.java](file://common/src/api/java/dev/engine_room/flywheel/api/instance/Instancer.java)
- [InstanceWriter.java](file://common/src/api/java/dev/engine_room/flywheel/api/instance/InstanceWriter.java)
- [InstanceHandle.java](file://common/src/api/java/dev/engine_room/flywheel/api/instance/InstanceHandle.java)
- [LayoutBuilder.java](file://common/src/api/java/dev/engine_room/flywheel/api/layout/LayoutBuilder.java)
- [ElementType.java](file://common/src/api/java/dev/engine_room/flywheel/api/layout/ElementType.java)