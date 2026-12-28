# Stage 角色、场景与 CEF 着色器

Stage V9 依次绘制角色材质、处理背景与角色，再合成 CEF 页面。三道程序独立编译，各自保留最后一次成功的版本。按 F6 或调用 MCP 的 `reload_shaders` 无需重启剧情即可重编。`state.shaders` 包含可用状态和最近的诊断。首次编译失败时该层回退到默认画面。

## 马娘与网页共享光照

[实测数据与复测说明](PBR.md)使用两名角色和一枚网页徽章。V7 在 Stage 的 `game.json` 模式下提供一组方向光。GraalJS 可以在两次 yield 之间更新灯光。

```js
lighting([.64,.52,.74], [2.4,1.95,1.45], .45);
yield line("promise1");
lighting([-.8,.32,.6], [1.30,1.94,3.25], .32);
yield line("promise2");
```

第一个向量从表面指向光源，+X 向屏幕右侧、+Y 向上、+Z 向观察者。宿主归一化非零方向。第二个向量是线性 RGB 辐射量，各分量为 0 到 64。最后一个数是环境光倍率，范围 0 到 4。一次调用会覆盖前一盏灯，后续台词沿用最近一次设置。连续对白、读档、回退和脚本重载按同一路径重放。没指定时使用示例中的第一盏灯。

- 在窗口按 **F8** 切换暖光与冷光，**F9** 切换 PBR，**Shift+F8** 清除预览并恢复剧情。预览不写入存档。V7 示例关闭 PBR 时恢复 V6 卡通光照并隐藏徽章。
- 控制台和 MCP 的 `lighting` 接受 `{}` 查询、`{"direction":[-1,0,1]}` 等部分更新、`{"pbr":false}` 或 `{"reset":true}`。状态中的 `lighting` 为当前灯光，`lightPreview` 表示有临时覆盖。
- 启动参数 `-Daic.light=story|sun|dusk|mirror` 用于选定初始灯光。mirror 反转太阳方向的 X 和 Y 分量。可用 `-Daic.pbr=false` 从卡通模式开始。对照参数 `-Daic.actorPbr=false` 或 `-Daic.webPbr=false` 分别关闭角色或网页的 PBR 效果。`-Daic.shader=false` 控制宿主着色程序，网页自行执行的 WebGL 不受它控制。

### Flywheel 端

`ModelData` 在 RGBA 底色外可附加等尺寸的 normal 和 specular 两张直接缓冲区。桌面模型适配器读取第一套皮肤显式声明的两条路径。两张均缺少时继续使用原材质，只提供一张、尺寸不匹配或路径越界时拒绝。首次上传模型后静态贴图驻留在 GL，同一模型的两个角色共用。表情和道具若无贴图，继续使用卡通材质。

示例从 `actor.glsl` 引用 `light/labpbr.glsl`。共享的 `ActorMesh.Material` 使用底色、法线、材质三个纹理单元 0、1、2。程序可声明 `normalAtlas`、`specularAtlas`、`hasMaterialMaps`、`pbrEnabled`、`lightDirection`、`lightRadiance`、`ambientIntensity`。加载或重编后，宿主在首次绘制前设置灯光，后续仅在变化时更新。外部宿主在替换程序后也需调用 `Material.lighting(...)`。自定义着色器使用 `litPosition` 和 `litNormal` 获取当前正交相机下经骨骼、X 镜像与角色偏航变换的坐标和法线。

Marigold 示例按原贴图生成器约定解码。法线图 RG 为以 128 为中心的 XY 坡度，Y 沿 V 增长，B 为环境遮蔽。材质图 R 为感知光滑度，G 为介电 F0 或金属编码，231 使用金的反射率。使用导数构造切线基，在线性空间计算 GGX 直接光和近似环境反射。保留像素采样和透明裁切。未实现视差、其他金属逐种标定、次表面、发光、阴影贴图或全套 LabPBR 解码。

### 网页端

网页的 `window.aicRender(state)` 在页面更新时读取 `state.lighting`，独立灯光变化触发 `window.aicLight(light)`。两者拿到的灯光格式一致。

```js
window.aicLight = ({direction, radiance, ambient, pbr}) => {
    // 更新局部 WebGL 材质或 CSS 变量。无需对每个物件跨进程查询。
};
```

示例只在对话框右上角的小画布计算鎏金与珐琅，文字仍由 HTML 绘制。WebGL 2 初始化失败时用静态 SVG。CEF 和 Flywheel 共用光照参数，各自负责材质、曝光与合成。背景插画、场景光晕与界面滤镜仍由作者独立控制。CEF 离屏帧异步到达，快速变化时可能比角色晚显示。

## CEF 页面滤镜

从 V6 开始，使用 `game.json` 启动的项目可以在 `shaders/ui.glsl` 里定义一个函数。下面的示例将页面变为单色，并在边缘做轻微暗角。保存后按 F6 查看效果。

```glsl
vec3 filterUi(vec3 rgb, vec2 uv) {
    float gray = dot(rgb, vec3(0.2126, 0.7152, 0.0722));
    vec2 d = uv - 0.5;
    return vec3(gray) * (1.0 - 0.25 * dot(d, d));
}
```

宿主提供 GLSL 4.30 的版本声明、输入和 `main()`。文件使用 UTF-8，最大 1 MiB，不展开 include。仅对 CEF 页面生效。原生加载画面和原生回退文字沿用原色。

| 输入 | 作者可用的信息 |
| --- | --- |
| `rgb` | 当前网页像素的 sRGB，已解除预乘，返回值也用直通 RGB |
| `uv` | 左上角为 (0, 0)，向右及向下递增到 1。Y 方向与场景程序相反 |
| `sampleUi(vec2 p)` | 取网页邻近像素，返回直通 RGBA。线性采样，越界时钳制到边缘，使用邻近像素时可用 alpha 加权 |
| `vec2 resolution` | CEF 源纹理的实际像素尺寸。自适应页面最高 3840 × 2160，旧页面沿用 960 × 540。相邻像素间距为 `1.0 / resolution` |
| `float seconds` | 独立的界面时钟，标题画面也计时，暂停时停止 |
| `int mode` | 整数 0 至 255。0 直通，其余编号由作者在函数内解释 |
| `float strength` | 0 至 1。宿主自动在原色与滤镜结果间混合一次，作者无需再混合 |

滤镜复用原本合成网页的全屏三角形和 CEF 纹理。没有新增绘制调用、全屏缓冲或 CPU 读回。暖色与冷色示例每个可见像素额外读取四个近邻，网点示例只读取当前像素。宿主跳过全透明像素，保留原 alpha 并重新预乘颜色。这样能保留文字抗锯齿和镂空区域。无法用这个 RGB 接口把光晕扩到透明区或模糊背后的 3D 场景。

### 从页面脚本控制风格

`pages.js` 返回的对象可带 `filter`。例如为回忆页指定冷色，修改脚本后按 F5。

```js
return {title: t("journal"), subtitle: t("title"), filter: {mode: 2, strength: 0.8}};
```

省略配置时取模式 1、强度 1。没有 `ui.glsl`、模式为 0 或强度为 0 时直接合成原图。示例在标题页使用 90% 暖色，正文降至 65%，回顾页使用 73% 网点。编辑 `ui.glsl` 可自行增加模式。

- **F7** 循环预览原图、暖色胶片、冷蓝银印、双色网点，每次使用 100% 强度。**Shift+F7** 恢复当前页配置。预览跨页面生效，不写入存档。
- `-Daic.uiMode=0` 启动时预览原图，亦可指定其他模式编号。用 `-Daic.shader=false` 关闭全部自定义着色。
- 窗口调试工具 `ui_filter` 可用 `{}` 查询，用 `{"mode":2,"strength":0.8}` 预览，用 `{"reset":true}` 恢复。只传模式或强度会保留另一个值。`state.shaders.ui` 表示程序可用，`filter` 表示当前参数，`preview` 表示是否覆盖了页面配置。

## 角色材质（启用 Colorwheel Desktop 时）

在 `shaders/actor.glsl` 定义以下函数即可复现基础光照。

```glsl
vec3 shadeActor(vec3 albedo, vec3 normal, float shade, vec2 uv) {
    return albedo * shade;
}
```

`albedo` 是图集颜色，`normal` 是角色法线，`shade` 是基础亮度，`uv` 为图集坐标。宿主提供版本声明和 `main()`，先裁掉 alpha 小于 0.5 的像素，最终写入不透明颜色。可用 `#include "light/sunset.glsl"` 引入示例的侧光函数。所有引用均相对于项目的 `shaders/`，完整复用示例时请保留 `light/` 子目录。单文件限制 64 KiB，累计 256 KiB，含入口最多 8 层和 64 次展开。

## 场景后处理

把 UTF-8 的 `shaders/scene.frag` 放在项目目录中，保存后用 F5 重载。着色器由本机显卡驱动编译，建议只打开来源可信的项目。示例在夕阳方向给角色描一圈暖光，保留像素边缘，压暗画面四角。这个全屏效果只处理背景和角色，CEF 和原生文字层随后绘制。

删除或移走该文件再重载即可关闭。也可在启动 JVM 时加 `-Daic.shader=false` 同时关闭三道自定义程序。关闭时释放程序。场景尺寸等于视口时直接绘制，选择较小的分辨率时仍通过离屏帧缓冲缩放。重载时新程序编译、链接或参数类型检查失败，原程序仍可用。若首次加载就失败，保留普通场景。文件必须位于项目内，最大 1 MiB。

### 一个可直接改写的片元程序

```glsl
#version 430 core
in vec2 uv;
layout(binding = 0) uniform sampler2D sceneColor;
layout(binding = 1) uniform sampler2D sceneDepth;
uniform vec2 resolution;
uniform float seconds;
layout(location = 0) out vec4 color;
void main() {
    vec4 src = texture(sceneColor, uv);
    float actor = 1.0 - step(0.99999, texture(sceneDepth, uv).r);
    color = vec4(src.rgb * mix(0.85, 1.0, actor), src.a);
}
```

- `uv` 从左下角 `(0, 0)` 到右上角 `(1, 1)`。无需自行翻转 Y。
- `sceneColor` 是场景的 RGBA8 颜色。把最终颜色写入位置 0，每个像素都应写出。
- `sceneDepth` 读取 24 位归一化窗口深度，背景保留清屏值 1，角色的透明裁切空洞不会写深度。这个值不能直接当作距离。
- 两张纹理均为最近邻采样，越界采样钳制到边缘。相邻像素间距是 `1.0 / resolution`，分辨率取 3D 场景渲染目标的尺寸，可能小于最终视口。
- `seconds` 是宿主传入的秒数。无用的输入可以省略。场景文件是完整的 GLSL 4.30 程序，不做 include 展开。

## 运行和验证

宿主在主 GL 线程创建 `SceneShader(projectRoot)`，调用一次 `reload()`，并在后续重载时再次调用。成功返回 null，失败返回文件名与诊断。调用顺序为 `begin(w,h,scaleOnly)`（需要独立缩放时将第三个参数置为 `true`）、清深度、背景、角色、`end(seconds)`、UI。关闭项目时调用 `close()`。启用时增加一个全屏三角形和两张与场景渲染目标等大的纹理。960 × 540 时纹理约 4 MiB，实际分配依驱动而异。场景尺寸不变就复用纹理，无需把场景像素读回 CPU。

在源码仓库根目录可用 PowerShell 运行带隐藏窗口的回归测试，需桌面 OpenGL 4.3。

```powershell
$env:AIC_STAGE_GL_TEST = '1'
gradle -p standalone :stage:test --tests '*SceneShaderTest' --tests '*UiShaderTest' --rerun-tasks
```

测试用独立临时项目检查颜色和深度、尺寸变化、坏文件保留旧程序、资源释放与 GL 状态恢复。UI 测试还会读回像素，核对半透明混合、坐标方向、边界采样与滤镜旁路。
