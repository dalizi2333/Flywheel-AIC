# Flywheel-AIC

Flywheel-AIC 是基于 [Engine-Room/Flywheel](https://github.com/Engine-Room/Flywheel) 的独立开源渲染项目，面向 Minecraft 26.1.2 的 NeoForge 模组和独立桌面应用。下游负责模型格式、动作和游戏逻辑，Flywheel-AIC 提供渲染接口。多个模组可以共用一套客户端 WebGUI 运行库。

## 选择构建

| 目标 | 从哪里开始 |
| --- | --- |
| 安装 YSM-AIC、TaCZ-AIC 等下游，或开发 GPU 骨骼、物品和会话换肤 | 使用 [26.1.2/aic-gui-hosts](https://github.com/dalizi2333/Flywheel-AIC/tree/26.1.2/aic-gui-hosts) 的 NeoForge 模组。参阅[安装与版本要求](https://github.com/dalizi2333/Flywheel-AIC/blob/26.1.2/aic-gui-hosts/docs/aic-install.md) |
| 开发 WebGUI，或构建不依赖 Minecraft 的桌面渲染库 | 使用本目录的 [WebGUI SDK](standalone/webui/sdk/README.md) 和[桌面模块](standalone/MODULES.md) |
| 维护早期 NeoForge 迁移实现 | [26.1.2/dev-aic](https://github.com/dalizi2333/Flywheel-AIC/tree/26.1.2/dev-aic) 的根工程构建 1.0.6-aic-alpha，仅声明 `flywheel`，无法满足要求 `flywheel_aic` 的下游 |

**安装时只放一个 Flywheel-AIC JAR。** 当前下游使用的宿主构建同时声明 `flywheel` 1.0.7 和 `flywheel_aic` 1.0.7.6。客户端和专服各安装一份，按模组列表中的扩展版本检查兼容性。请勿再安装官方 Flywheel，或将后端嵌入下游 JAR。

## Minecraft 模组开发

使用 JDK 25。需要从源码构建双 ID 主模组时，在独立目录运行以下命令。Windows 可把 `./gradlew` 换成 `.\gradlew.bat`。

```bash
git clone --branch 26.1.2/aic-gui-hosts --single-branch https://github.com/dalizi2333/Flywheel-AIC.git Flywheel-AIC-host
cd Flywheel-AIC-host
./gradlew :flywheel-neoforge:jar
```

产物位于 `neoforge/build/libs/`。选择普通模组 JAR，文件名里的 1.0.7 是 Flywheel 版本。双 ID 主模组包含编译 GUI 所需的 API，编译和专服均无需下载 WebGUI SDK。

### 下游通过 CurseMaven 接入

1. 将 [flywheel-consumer.gradle](standalone/webui/sdk/flywheel-consumer.gradle) 复制到下游的 `gradle/`。在应用 Java 和 NeoForge ModDev 插件之后引入它，移除旧的同级仓库路径依赖和对应的文件存在检查。

   ```groovy
   apply from: 'gradle/flywheel-consumer.gradle'
   ```

2. 公开文件 ID 尚未确定时，直接传入本机文件。第二条命令演示启用可选界面。

   ```bash
   ./gradlew compileJava -PflywheelJar=/path/to/flywheel-aic.jar
   ./gradlew runClient -PflywheelJar=/path/to/flywheel-aic.jar -PguiSdkZip=/path/to/Flywheel-AIC-GUI.zip
   ```

3. 发布后，在下游的 `gradle.properties` 固定数字 ID。按 [CurseMaven 说明](https://www.cursemaven.com/) 从项目页查项目 ID，从具体文件页 URL 查文件 ID。以下均为占位符。只有 SDK ZIP 独立发布且可解析时才添加第二行。

   ```properties
   flywheelCurse=<主模组项目ID>:<主模组文件ID>
   guiSdkCurse=<SDK项目ID>:<SDK文件ID>
   ```

   脚本按 `curse.maven:flywheel-aic-项目ID:文件ID` 获取主模组。本机参数优先。若项目只允许在 settings.gradle 声明仓库，把脚本的 repositories 块移入 dependencyResolutionManagement。

4. 在下游的 `META-INF/neoforge.mods.toml` 声明必需依赖。将 `ysm_aic` 换成自己的模组 ID，按使用的接口确定版本范围。

   ```toml
   [[dependencies.ysm_aic]]
   modId="flywheel_aic"
   type="required"
   versionRange="[1.0.7.6,1.1)"
   side="BOTH"
   ```

CurseMaven 不会按 NeoForge 元数据递归安装其他模组。请分别声明下游需要的其他依赖，并在发布文件时标注必需关系。

### 后端与光影

[官方 Flywheel 1.0.7 的 26.1.2 实现](https://github.com/Engine-Room/Flywheel/blob/0c7023679001b31e58bdda2a9cbd97b31b66b1cb/common/src/backend/java/dev/engine_room/flywheel/backend/engine/indirect/IndirectDrawManager.java) 已包含完整的常规 `flywheel:indirect` 后端。`aic-gui-hosts` 已合入该实现。它利用深度金字塔和计算着色器裁剪实例，更新间接绘制命令，再按材质分组提交。仅早期 `dev-aic` 迁移实现将同名注册项映射到 `InstancedDrawManager`。

未启用光影包时，后端选择取决于 OpenGL 能力和着色器加载结果。通常优先选择 `flywheel:indirect`，使用多重间接绘制。Intel 驱动下优先选择 `flywheel:instancing`，若使用间接后端则逐条提交间接命令。

启用 Iris 光影包后，宿主分支的两个常规后端会让出绘制。兼容环境下可选装客户端 Colorwheel。日志中的 `flywheel:off` 只说明常规世界实例化后端关闭。判断独立网格、骨骼计算和光影是否生效，还需检查相应绘制路径。参阅 [YSM 与 Iris](https://github.com/dalizi2333/Flywheel-AIC/blob/26.1.2/aic-gui-hosts/docs/ysm-iris.md)。

服务端接入见[会话换肤](https://github.com/dalizi2333/Flywheel-AIC/blob/26.1.2/aic-gui-hosts/docs/session-skins.md)和[资产数据库](https://github.com/dalizi2333/Flywheel-AIC/blob/26.1.2/aic-gui-hosts/docs/asset-database.md)。

## WebGUI

在本仓库的 `standalone/webui` 目录执行以下命令。第一条构建 SDK 并校验第三方声明。第二条需要可用的图形环境。

```bash
./gradlew guiSdkZip
./gradlew guiSdkSmoke
```

SDK 位于 `build/distributions/Flywheel-AIC-GUI.zip`。下游脚本为 `runClient` 和 `runProbe` 解压完整的 `lib/` 并设置 `flywheel.webui.bundle`。手动安装时将它指向可信的本地 `lib` 绝对路径，保留许可目录。请勿把 Graal 运行库放进 `mods`，也不要执行服务器下发的页面脚本。

- [BundledPage API](common/src/api/java/dev/engine_room/flywheel/api/gui/BundledPage.java) · [接入与示例](standalone/webui/sdk/README.md) · [Web 能力范围](standalone/webui/COMPATIBILITY.md)
- [第三方许可与打包校验](standalone/webui/licenses/README.md) · [客户端面板](https://github.com/dalizi2333/Flywheel-AIC/blob/26.1.2/aic-gui-hosts/docs/client-panels.md)

## 桌面渲染库

在本仓库根目录执行 `./gradlew -p standalone desktopLibraries`。桌面 API 和 OpenGL 后端面向 Java 21+，由应用创建图形上下文。核心库无需安装 Minecraft。YSM、TaCZ 等可选模块按相邻源码目录或显式路径启用。

参阅[模块与依赖](standalone/MODULES.md)、[构建与运行示例](standalone/README.md)和 [Stage 接入](standalone/stage/README.md)。

## 许可

Flywheel 代码沿用 [MIT](LICENSE.md)，感谢上游作者和贡献者。`docs/` 另附 [CC BY-NC-SA 4.0](docs/LICENSE)。第三方组件及下游模型按各自的许可分发。
