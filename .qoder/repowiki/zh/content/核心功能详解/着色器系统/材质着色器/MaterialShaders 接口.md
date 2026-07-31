# MaterialShaders 接口

<cite>
**本文引用的文件**
- [MaterialShaders.java](file://common/src/api/java/dev/engine_room/flywheel/api/material/MaterialShaders.java)
- [SimpleMaterialShaders.java](file://common/src/lib/java/dev/engine_room/flywheel/lib/material/SimpleMaterialShaders.java)
- [StandardMaterialShaders.java](file://common/src/lib/java/dev/engine_room/flywheel/lib/material/StandardMaterialShaders.java)
- [ResourceUtil.java](file://common/src/lib/java/dev/engine_room/flywheel/lib/util/ResourceUtil.java)
- [Material.java](file://common/src/api/java/dev/engine_room/flywheel/api/material/Material.java)
- [LightShader.java](file://common/src/api/java/dev/engine_room/flywheel/api/material/LightShader.java)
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
本文件围绕 Flywheel 的 MaterialShaders 接口进行系统化文档化，解释其作为“顶点着色器与片段着色器对”的抽象定义，说明 vertexSource() 与 fragmentSource() 的作用机制，并重点阐述 ResourceLocation 路径的隐式前缀处理（flywheel/）以及如何在材质中正确引用着色器资源。同时提供实现示例与与 Material 系统集成方式，帮助读者快速、正确地使用与扩展该接口。

## 项目结构
MaterialShaders 位于 API 层，用于暴露材质所需的着色器对；SimpleMaterialShaders 是轻量实现；StandardMaterialShaders 提供常用预设；ResourceUtil 负责以 flywheel 命名空间构建资源路径；Material 通过 shaders() 方法消费 MaterialShaders。

```mermaid
graph TB
A["API: MaterialShaders<br/>定义顶点/片段着色器对"] --> B["实现: SimpleMaterialShaders<br/>记录类实现"]
C["工具: StandardMaterialShaders<br/>内置预设"] --> B
D["工具: ResourceUtil.rl()<br/>自动添加 flywheel 命名空间"] --> C
E["API: Material<br/>材质接口"] --> A
F["API: LightShader<br/>光照着色器同命名空间约定"] --> E
```

图示来源
- [MaterialShaders.java:1-18](file://common/src/api/java/dev/engine_room/flywheel/api/material/MaterialShaders.java#L1-L18)
- [SimpleMaterialShaders.java:1-8](file://common/src/lib/java/dev/engine_room/flywheel/lib/material/SimpleMaterialShaders.java#L1-L8)
- [StandardMaterialShaders.java:1-18](file://common/src/lib/java/dev/engine_room/flywheel/lib/material/StandardMaterialShaders.java#L1-L18)
- [ResourceUtil.java:18-20](file://common/src/lib/java/dev/engine_room/flywheel/lib/util/ResourceUtil.java#L18-L20)
- [Material.java:7-16](file://common/src/api/java/dev/engine_room/flywheel/api/material/Material.java#L7-L16)
- [LightShader.java:1-13](file://common/src/api/java/dev/engine_room/flywheel/api/material/LightShader.java#L1-L13)

章节来源
- [MaterialShaders.java:1-18](file://common/src/api/java/dev/engine_room/flywheel/api/material/MaterialShaders.java#L1-L18)
- [SimpleMaterialShaders.java:1-8](file://common/src/lib/java/dev/engine_room/flywheel/lib/material/SimpleMaterialShaders.java#L1-L8)
- [StandardMaterialShaders.java:1-18](file://common/src/lib/java/dev/engine_room/flywheel/lib/material/StandardMaterialShaders.java#L1-L18)
- [ResourceUtil.java:18-20](file://common/src/lib/java/dev/engine_room/flywheel/lib/util/ResourceUtil.java#L18-L20)
- [Material.java:7-16](file://common/src/api/java/dev/engine_room/flywheel/api/material/Material.java#L7-L16)
- [LightShader.java:1-13](file://common/src/api/java/dev/engine_room/flywheel/api/material/LightShader.java#L1-L13)

## 核心组件
- MaterialShaders：定义材质所需的顶点与片段着色器对的访问点。两个方法均返回 ResourceLocation，且路径会隐式加上 flywheel/ 前缀。
- SimpleMaterialShaders：基于 record 的极简实现，直接持有顶点与片段着色器的 ResourceLocation。
- StandardMaterialShaders：提供一组常用预设（如默认、线框、线条、闪烁），内部统一通过 ResourceUtil.rl() 构造路径。
- ResourceUtil.rl()：将传入的路径字符串与 Flywheel 的命名空间组合，生成最终 ResourceLocation，确保所有资源都在 flywheel 命名空间下。
- Material：材质接口，通过 shaders() 获取 MaterialShaders，并在 equals() 比较中包含着色器源位置。

章节来源
- [MaterialShaders.java:8-18](file://common/src/api/java/dev/engine_room/flywheel/api/material/MaterialShaders.java#L8-L18)
- [SimpleMaterialShaders.java:6-7](file://common/src/lib/java/dev/engine_room/flywheel/lib/material/SimpleMaterialShaders.java#L6-L7)
- [StandardMaterialShaders.java:6-18](file://common/src/lib/java/dev/engine_room/flywheel/lib/material/StandardMaterialShaders.java#L6-L18)
- [ResourceUtil.java:18-20](file://common/src/lib/java/dev/engine_room/flywheel/lib/util/ResourceUtil.java#L18-L20)
- [Material.java:7-16](file://common/src/api/java/dev/engine_room/flywheel/api/material/Material.java#L7-L16)

## 架构总览
下图展示了 MaterialShaders 在材质系统中的角色与调用关系：Material 通过 shaders() 获取着色器对；着色器对由 SimpleMaterialShaders 或自定义实现提供；路径由 ResourceUtil.rl() 统一注入 flywheel 命名空间。

```mermaid
classDiagram
class Material {
+shaders() MaterialShaders
+fog() FogShader
+cutout() CutoutShader
+light() LightShader
+texture() ResourceLocation
+blur() boolean
+mipmap() boolean
+backfaceCulling() boolean
+polygonOffset() boolean
+depthTest() DepthTest
+transparency() Transparency
+writeMask() WriteMask
+useOverlay() boolean
+useLight() boolean
+cardinalLightingMode() CardinalLightingMode
+ambientOcclusion() boolean
+equals(other) boolean
}
class MaterialShaders {
+vertexSource() ResourceLocation
+fragmentSource() ResourceLocation
}
class SimpleMaterialShaders {
+vertexSource : ResourceLocation
+fragmentSource : ResourceLocation
}
class StandardMaterialShaders {
<<static>> DEFAULT
<<static>> WIREFRAME
<<static>> LINE
<<static>> GLINT
}
class ResourceUtil {
+rl(path) ResourceLocation
}
Material --> MaterialShaders : "获取着色器对"
SimpleMaterialShaders ..|> MaterialShaders : "实现"
StandardMaterialShaders --> SimpleMaterialShaders : "创建实例"
StandardMaterialShaders --> ResourceUtil : "构造路径"
```

图示来源
- [Material.java:7-16](file://common/src/api/java/dev/engine_room/flywheel/api/material/Material.java#L7-L16)
- [MaterialShaders.java:8-18](file://common/src/api/java/dev/engine_room/flywheel/api/material/MaterialShaders.java#L8-L18)
- [SimpleMaterialShaders.java:6-7](file://common/src/lib/java/dev/engine_room/flywheel/lib/material/SimpleMaterialShaders.java#L6-L7)
- [StandardMaterialShaders.java:6-18](file://common/src/lib/java/dev/engine_room/flywheel/lib/material/StandardMaterialShaders.java#L6-L18)
- [ResourceUtil.java:18-20](file://common/src/lib/java/dev/engine_room/flywheel/lib/util/ResourceUtil.java#L18-L20)

## 详细组件分析

### MaterialShaders 接口
- 作用：为材质提供一对着色器源的位置（顶点与片段）。
- 关键约定：返回的 ResourceLocation 路径会隐式加上 flywheel/ 前缀，因此实现时只需给出相对路径即可，无需显式包含命名空间。
- 设计动机：解耦材质逻辑与具体着色器资源位置，便于替换与复用。

章节来源
- [MaterialShaders.java:8-18](file://common/src/api/java/dev/engine_room/flywheel/api/material/MaterialShaders.java#L8-L18)

### SimpleMaterialShaders 实现
- 类型：record，仅保存 vertexSource 与 fragmentSource 两个字段。
- 特点：无额外逻辑，适合快速组装自定义着色器对。
- 使用场景：当需要自定义着色器对但不想引入复杂工厂时，可直接 new SimpleMaterialShaders(...)。

章节来源
- [SimpleMaterialShaders.java:6-7](file://common/src/lib/java/dev/engine_room/flywheel/lib/material/SimpleMaterialShaders.java#L6-L7)

### StandardMaterialShaders 预设
- 提供常用预设：DEFAULT、WIREFRAME、LINE、GLINT。
- 路径构造：全部通过 ResourceUtil.rl("material/...") 生成，确保命名空间一致。
- 建议：优先使用这些预设，减少重复代码与路径错误风险。

章节来源
- [StandardMaterialShaders.java:6-18](file://common/src/lib/java/dev/engine_room/flywheel/lib/material/StandardMaterialShaders.java#L6-L18)
- [ResourceUtil.java:18-20](file://common/src/lib/java/dev/engine_room/flywheel/lib/util/ResourceUtil.java#L18-L20)

### ResourceUtil 路径前缀处理
- rl(path)：将 path 与 Flywheel.ID 命名空间组合，生成 ResourceLocation。
- 影响：所有通过 rl() 生成的路径都带有 flywheel 命名空间，从而满足 MaterialShaders 的隐式前缀约定。
- 注意：不要在传入的 path 中再手动添加 flywheel/ 前缀，避免重复。

章节来源
- [ResourceUtil.java:18-20](file://common/src/lib/java/dev/engine_room/flywheel/lib/util/ResourceUtil.java#L18-L20)

### 与 Material 系统的集成
- Material.shaders()：返回 MaterialShaders，渲染管线据此加载对应着色器。
- Material.equals()：比较时会包含 vertexSource() 与 fragmentSource() 的相等性，确保相同着色器对的材质被视为等价。
- 其他相关接口：FogShader、CutoutShader、LightShader 同样遵循 flywheel/ 命名空间约定（source() 方法）。

章节来源
- [Material.java:7-16](file://common/src/api/java/dev/engine_room/flywheel/api/material/Material.java#L7-L16)
- [Material.java:73-101](file://common/src/api/java/dev/engine_room/flywheel/api/material/Material.java#L73-L101)
- [LightShader.java:8-13](file://common/src/api/java/dev/engine_room/flywheel/api/material/LightShader.java#L8-L13)

### 自定义实现示例（步骤与要点）
- 步骤一：准备着色器资源文件，放置在 flywheel 命名空间下的 assets 目录中（例如 material/default.vert、material/default.frag）。
- 步骤二：使用 ResourceUtil.rl("material/xxx") 生成 ResourceLocation。
- 步骤三：用 SimpleMaterialShaders 或直接实现 MaterialShaders 接口，返回上述 ResourceLocation。
- 步骤四：在 Material 实现中通过 shaders() 返回你的 MaterialShaders 实例。
- 关键点：不要手动添加 flywheel/ 前缀；确保路径与资源文件实际位置一致。

章节来源
- [StandardMaterialShaders.java:6-18](file://common/src/lib/java/dev/engine_room/flywheel/lib/material/StandardMaterialShaders.java#L6-L18)
- [ResourceUtil.java:18-20](file://common/src/lib/java/dev/engine_room/flywheel/lib/util/ResourceUtil.java#L18-L20)
- [Material.java:7-16](file://common/src/api/java/dev/engine_room/flywheel/api/material/Material.java#L7-L16)

### 资源路径解析流程（序列图）
```mermaid
sequenceDiagram
participant App as "应用代码"
participant Std as "StandardMaterialShaders"
participant Util as "ResourceUtil"
participant RL as "ResourceLocation"
participant Mat as "Material"
participant MS as "MaterialShaders"
App->>Std : 获取预设如 DEFAULT
Std->>Util : rl("material/default.vert")
Util-->>RL : 生成带 flywheel 命名空间的 ResourceLocation
Std->>Util : rl("material/default.frag")
Util-->>RL : 生成带 flywheel 命名空间的 ResourceLocation
Std-->>App : 返回 SimpleMaterialShaders(vert, frag)
App->>Mat : 设置 shaders(MS)
Mat-->>MS : 调用 vertexSource()/fragmentSource()
MS-->>Mat : 返回 ResourceLocation
```

图示来源
- [StandardMaterialShaders.java:6-18](file://common/src/lib/java/dev/engine_room/flywheel/lib/material/StandardMaterialShaders.java#L6-L18)
- [ResourceUtil.java:18-20](file://common/src/lib/java/dev/engine_room/flywheel/lib/util/ResourceUtil.java#L18-L20)
- [Material.java:7-16](file://common/src/api/java/dev/engine_room/flywheel/api/material/Material.java#L7-L16)
- [MaterialShaders.java:8-18](file://common/src/api/java/dev/engine_room/flywheel/api/material/MaterialShaders.java#L8-L18)

## 依赖关系分析
- MaterialShaders 不依赖具体实现，保持高内聚低耦合。
- SimpleMaterialShaders 依赖 ResourceLocation，无外部运行时依赖。
- StandardMaterialShaders 依赖 ResourceUtil 以统一命名空间。
- Material 依赖 MaterialShaders 与其他材质相关接口（FogShader、CutoutShader、LightShader）。

```mermaid
graph LR
MS["MaterialShaders"] --> SM["SimpleMaterialShaders"]
STD["StandardMaterialShaders"] --> SM
STD --> RU["ResourceUtil"]
MAT["Material"] --> MS
MAT --> LS["LightShader"]
```

图示来源
- [MaterialShaders.java:8-18](file://common/src/api/java/dev/engine_room/flywheel/api/material/MaterialShaders.java#L8-L18)
- [SimpleMaterialShaders.java:6-7](file://common/src/lib/java/dev/engine_room/flywheel/lib/material/SimpleMaterialShaders.java#L6-L7)
- [StandardMaterialShaders.java:6-18](file://common/src/lib/java/dev/engine_room/flywheel/lib/material/StandardMaterialShaders.java#L6-L18)
- [ResourceUtil.java:18-20](file://common/src/lib/java/dev/engine_room/flywheel/lib/util/ResourceUtil.java#L18-L20)
- [Material.java:7-16](file://common/src/api/java/dev/engine_room/flywheel/api/material/Material.java#L7-L16)
- [LightShader.java:8-13](file://common/src/api/java/dev/engine_room/flywheel/api/material/LightShader.java#L8-L13)

章节来源
- [MaterialShaders.java:8-18](file://common/src/api/java/dev/engine_room/flywheel/api/material/MaterialShaders.java#L8-L18)
- [SimpleMaterialShaders.java:6-7](file://common/src/lib/java/dev/engine_room/flywheel/lib/material/SimpleMaterialShaders.java#L6-L7)
- [StandardMaterialShaders.java:6-18](file://common/src/lib/java/dev/engine_room/flywheel/lib/material/StandardMaterialShaders.java#L6-L18)
- [ResourceUtil.java:18-20](file://common/src/lib/java/dev/engine_room/flywheel/lib/util/ResourceUtil.java#L18-L20)
- [Material.java:7-16](file://common/src/api/java/dev/engine_room/flywheel/api/material/Material.java#L7-L16)
- [LightShader.java:8-13](file://common/src/api/java/dev/engine_room/flywheel/api/material/LightShader.java#L8-L13)

## 性能考虑
- 使用预设：优先使用 StandardMaterialShaders 的预设，减少重复对象创建与路径解析开销。
- 路径一致性：统一通过 ResourceUtil.rl() 生成路径，避免多次拼接导致的错误与额外计算。
- 材质比较：Material.equals() 包含着色器源位置的比较，合理复用 Material 实例可减少不必要的状态切换。

[本节为通用指导，不直接分析具体文件]

## 故障排查指南
- 资源未找到：检查 ResourceLocation 是否正确生成，确保路径与资源文件位置一致，且未重复添加 flywheel/ 前缀。
- 命名空间错误：确认使用了 ResourceUtil.rl()，而非自行拼接命名空间。
- 着色器不生效：核对 vertexSource() 与 fragmentSource() 指向的资源是否存在，并确保 Material.shaders() 返回了正确的实例。
- 材质比较异常：若期望相同着色器对视为等价，请确保 vertexSource() 与 fragmentSource() 的 ResourceLocation 完全一致。

章节来源
- [ResourceUtil.java:18-20](file://common/src/lib/java/dev/engine_room/flywheel/lib/util/ResourceUtil.java#L18-L20)
- [Material.java:73-101](file://common/src/api/java/dev/engine_room/flywheel/api/material/Material.java#L73-L101)
- [MaterialShaders.java:8-18](file://common/src/api/java/dev/engine_room/flywheel/api/material/MaterialShaders.java#L8-L18)

## 结论
MaterialShaders 以最小抽象定义了材质所需的顶点与片段着色器对，并通过隐式 flywheel/ 命名空间约定简化资源引用。配合 SimpleMaterialShaders 与 StandardMaterialShaders，开发者可以快速、安全地集成自定义着色器到 Material 系统中。遵循 ResourceUtil.rl() 的路径构造规范，可避免常见错误并提升一致性。

[本节为总结，不直接分析具体文件]

## 附录
- 最佳实践清单
  - 始终使用 ResourceUtil.rl() 生成 ResourceLocation。
  - 优先使用 StandardMaterialShaders 预设。
  - 自定义实现尽量保持简单，必要时直接实现 MaterialShaders。
  - 在 Material 中正确设置 shaders()，并确保 equals() 行为符合预期。

[本节为补充信息，不直接分析具体文件]