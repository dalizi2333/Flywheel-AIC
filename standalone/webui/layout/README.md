# WebUI 布局与 Wasm 验证

运行时由 LinkeDOM 持有页面树，Vue 的事件、节点身份和更新都落在这棵树上。[样式适配器](../src/web/resources/dev/flywheelui/web/style.js) 把支持的样式转换成数字，[页面适配器](../src/web/resources/dev/flywheelui/web/page.js) 传入文本测量回调。[Taffy 0.17.0](https://docs.rs/taffy/0.17.0/taffy/) 在一次布局中建立临时几何树，返回每个节点的绝对逻辑坐标。最终绘制和命中检测使用同一份结果。

[Blitz](https://github.com/DioxusLabs/blitz) 的独立测试覆盖 HTML 解析、选择器、样式计算、布局、文字和绘制指令。它有自己的 DOM 和字体系统。当前保留单独的探针，避免页面运行时同时维护两棵可变 DOM、两套字体度量和两条绘制协议。

## 运行和重建

在 `standalone/webui` 使用 JDK 25 执行以下命令。常规构建直接打包 [taffy.wasm](runtime/dev/flywheelui/layout/taffy.wasm)、[bridge.js](runtime/dev/flywheelui/layout/bridge.js) 和[第三方声明](runtime/dev/flywheelui/layout/THIRD-PARTY-NOTICES.txt)，无需 Rust、Node 或浏览器。

```powershell
.\gradlew.bat --max-workers=2 layoutProbe
```

如需从[锁定的依赖](taffy/Cargo.lock)重建，使用 Rust 1.101.0 与 `wasm32-unknown-unknown` 标准库。[工具链配置](taffy/rust-toolchain.toml) 供 rustup 选择版本。首次下载 Rust 组件和 crates.io 依赖需要网络。验证模式不改动已打包文件。去掉 `-Verify` 才会更新模块。

```powershell
.\layout\rebuild.ps1 -Verify
```

Windows x64 上以锁文件进行离线重建并执行 `-Verify`，得到相同的 298,871 字节文件。SHA-256 为 `7bef59197e6bda81dddc98c152506d77b0d544e4d9b95ec0f9d322b1daadbfa6`。构建脚本通过路径映射去掉 crates.io 缓存和源码的本机路径。Grid 使用 Taffy 的 `grid` 和 `detailed_layout_info` 特性。由此引入的 [smallvec 1.16.7](https://crates.io/crates/smallvec/1.16.7) 已随模块保留 MIT 许可。

<details>
<summary>Windows x64 没有预装 Rust 时的独立重建步骤</summary>

在新的 PowerShell 窗口进入 `standalone/webui`。下方命令从 [Rust 官方发行清单](https://forge.rust-lang.org/infra/channel-layout.html)选取 GNU 宿主、Wasm 标准库等五个组件，校验清单和压缩包后解压到本次专用的临时目录。需要支持 xz 的 `tar.exe`。环境变量仅当前 PowerShell 进程生效，`$tmp` 保存下载目录。常规 Gradle 验证可以跳过此步骤。

```powershell
$tmp = (New-Item -ItemType Directory -Path (Join-Path $env:TEMP "flywheel-rust-$([guid]::NewGuid())")).FullName
$manifest = Join-Path $tmp 'rust.toml'
curl.exe -fsSL --retry 2 https://static.rust-lang.org/dist/channel-rust-1.101.0.toml -o $manifest
if ((Get-FileHash -LiteralPath $manifest).Hash -ne 'b750ac42a1da37e4f7cb272b27926dccfd7832a5c502ec5706a4bb9c6e1f441f') {
    throw 'Rust 1.101.0 manifest mismatch'
}
$pattern = '^\[pkg\.(cargo|rustc|rust-std|rust-mingw)\.target\.(x86_64-pc-windows-gnu|wasm32-unknown-unknown)\]'
foreach ($record in (Select-String -Path $manifest -Pattern $pattern -Context 0,5)) {
    $url = $record.Context.PostContext[3].Split('"')[1]
    $sha = $record.Context.PostContext[4].Split('"')[1]
    $archive = Join-Path $tmp ([IO.Path]::GetFileName($url))
    curl.exe -fsSL --retry 2 $url -o $archive
    if ((Get-FileHash -LiteralPath $archive).Hash -ne $sha) { throw "Bad archive $archive" }
    $component = $record.Matches[0].Groups[1].Value
    if ($component -eq 'rust-std') { $component += '-' + $record.Matches[0].Groups[2].Value }
    $root = [IO.Path]::GetFileName($archive).Replace('.tar.xz', '')
    tar.exe -xf $archive -C $tmp --strip-components 2 "$root/$component/"
    if ($LASTEXITCODE -ne 0) { throw "Could not extract $component" }
}
$env:PATH = "$tmp\bin;$tmp\lib\rustlib\x86_64-pc-windows-gnu\bin\self-contained;$env:PATH"
$env:CARGO_HOME = Join-Path $tmp 'cargo'
.\layout\rebuild.ps1 -Verify
```

使用这套临时工具链构建下方 Blitz 探针时，还要提供 Python 3 和 [MSYS2 MinGW64 binutils](https://packages.msys2.org/packages/mingw-w64-x86_64-binutils) 及其依赖，把包含 `as.exe` 和 `dlltool.exe` 的 `mingw64\bin` 加到当前进程 PATH 的最前面。单独构建 Taffy 时使用上述五个 Rust 组件即可。

</details>

## 调用与所有权

[WebPage](../src/web/java/dev/flywheelui/web/WebPage.java) 使用 GraalVM 25.3.4.1 的 JS 与 Wasm 上下文，启用 `js.webassembly`，允许 JS 求值 Wasm，开放这两个语言的多语言绑定，Java 反射访问保持关闭。宿主把随包模块的 Base64 内容传给初始化函数。实例的线性内存只属于这个页面上下文。

- `layoutTree(rows, width, height, measure)` 一次传整棵树。每行 32 个 float32，共 128 字节。输出是平铺的 `Float32Array`，每行四个 float32，共 16 字节，顺序为绝对 x、y、宽、高。坐标以左上为原点，单位为逻辑像素。Taffy 关闭取整，物理缩放交给绘制端。
- Rust 导出 `memory`、`input(count)`、`grid_input(words)`、`layout(width,height)`、`grid_output()`、`release()`。申请输入缓冲或计算布局时返回字节偏移，0 表示失败。没有轨道数据时 `grid_output()` 返回 0。Rust 保留并复用缓冲区，调用者无权释放指针。申请空间和布局期间内存可增长，每次按最新的 `memory.buffer` 创建视图。返回前复制到 JS 自有数组，下一帧和 `release` 都不会覆盖旧结果。
- 唯一导入是 `flywheel.measure`。桥接层用节点索引回查文字，向页面回调传入 `index, knownWidth, knownHeight, availableWidth, availableHeight`。未定尺寸为 NaN，可用空间的最小、最大内容尺寸分别编码为负无穷和正无穷。回调返回两个非负尺寸，桥接层同步写到 Rust 提供的两个 float32 槽内。回调不接触指针。Taffy 可以针对不同约束重复测量同一个叶节点。
- 回调期间禁止重入布局。桥接层等 Rust 释放本次借用后再抛回调异常。调用 `release()` 会归还 Rust 的向量容量，Wasm 内存的页数不会随之减少。关闭页面上下文时整个实例失效。
- 单次最多 16,384 个节点，根深度为 0，最深 48，线性内存上限为 64 MiB。空树返回空数组。父节点必须先于子节点。越界、循环引用、非有限结果与非法视口会使测试失败。

## 行字段

所有字段都是数值 float32，枚举和位掩码同样按数值传递。未指定的字段初始为 0，例外是 `flex-shrink` 默认为 1，第 9 到 15 和第 26 到 29 项默认为 NaN。NaN 表示 auto。根节点自动尺寸让含外边距的盒子充满视口，显式宽高仍遵循 `box-sizing`。

| 下标 | 用途 |
|---|---|
| 0 | 父索引，根为 -1 |
| 1 | 标记按位或。1 absolute、2 隐藏、4 测量叶、8 block、16 content-box、32 wrap、64 wrap-reverse、128 static、256 fixed、512 grid、1024 携带 Grid 扩展。省略相关位时采用 relative、flex、border-box、nowrap。三个定位标记互斥 |
| 2 | 依次为 row、column、row-reverse、column-reverse，起点为 0 |
| 3、31 | justify-content、align-content。依次为 normal、flex-start、flex-end、center、space-between、space-around、space-evenly、stretch |
| 4、5 | align-items、align-self。0 采用默认值，1 到 5 为 flex-start、flex-end、center、stretch、baseline |
| 6、7 | flex-grow、flex-shrink |
| 8 | 百分比掩码。第 i 项为百分比时设置 `1 << (i - 9)`，该项存比例值，例如 25% 存 0.25 |
| 9 到 15 | 宽、高、最小宽、最小高、最大宽、最大高、flex-basis |
| 16、17 | 列间距、行间距 |
| 18 到 21 | 内边距，左、上、右、下 |
| 22 到 25 | 外边距，左、上、右、下，允许用 NaN 表示 auto |
| 26 到 29 | inset，左、上、右、下 |
| 30 | 宽高比，0 表示未指定 |

## Grid 轨道与 CSSOM

[css-grid.js](../src/web/resources/dev/flywheelui/web/css-grid.js) 处理 Grid 声明和简写，生成 `row.grid` 数组。每个节点仍占 32 个基础字段。仅位 1024 为真的行按节点顺序拼入一块附加的 float32 输入，整页一次传入 `grid_input`。普通 Flexbox 与 Block 页面沿用原先的输入和输出。此协议不传颜色、绘制指令或 DOM 引用。

- [grid.rs](taffy/src/grid.rs) 先读 `justify-self` 和列起止线、行起止线。网格容器另传 `justify-items`、自动放置方向、显式列和行、隐式列和行、命名区域。名字按 UTF-16 码元编码，长度前缀最多 256。数字线支持负编号，跨度必须为正。
- 每条轨道由最小、最大两个值组成，均为单位代码和值。支持逻辑像素、比例、`auto`、`min-content`、`max-content`、`fr` 和 `fit-content()`。重复段同时记录次数或自动重复模式、轨道列表和命名线。固定次数展开后每轴最多 1,024 条显式轨道。自动重复次数由 Taffy 按实际可用空间计算。输入和轨道回读缓冲各最多 1,048,576 个 float32。
- Taffy 默认把无子节点的盒子当作测量叶。空网格使用一个仅布局树可见的 `display:none` 子节点，让显式轨道仍参与容器尺寸计算。该子节点没有 DOM 身份、测量回调、绘制命令或命中区域。
- `grid_output()` 指向的首项是总字数，后续按容器索引依次写入列、行的实际尺寸与命名线。JS 复制到 `boxes.gridTracks` 后，CSSOM 使用实际轨道结果，包含隐式轨道及收起的零宽轨道。视口、放置属性或模板变化后重新布局。示例及测试见 [CSS 文档](../css/README.md#grid-布局)。

## 本机布局测试

Windows x64、GraalVM Community JDK 25、GraalJS 与 GraalWasm 25.3.4.1。运行 `.\gradlew.bat --offline --max-workers=2 layoutProbe`，验证以下行为。

| 场景 | 结果 |
|---|---|
| 布局 | Flex 增长、收缩、轴线对齐、换行、间距、Block、Grid 跨行列和负编号、百分比、最小和最大尺寸、内外边距、隐藏节点、绝对与固定定位、视口变化均通过 |
| 边界和所有权 | 深度 48 和总节点数 16,384 通过。线性内存从 1,245,184 增至 24,707,072 字节。释放缓冲区并再次布局后，旧 JS 盒子和轨道数组仍能读出原始结果 |
| 异常恢复 | 错误父索引、超限深度、非法尺寸、缺失或截断的 Grid 数据、多余字段、测量异常和回调重入均被拒绝，之后可继续布局 |
| 真实字体回调 | Java → JS → Wasm → JS → Java AWT TextLayout 共触发 4 次测量请求。17 像素 SansSerif 下 `Flywheel UI` 返回 88.802 × 21.383，和 Java 直接测量一致 |
| 批传 | 129 行包含 16,512 字节输入和 2,064 字节输出。一次并发开发环境运行中，JVM 使用 `-XX:ActiveProcessorCount=3`，单独复制两段已打包数据的中位耗时为 9.03 微秒，执行完整行打包、Taffy 布局及结果复制为 5,227.99 微秒。该次样本不能与其他启动参数或负载下的测量直接比较 |

[探针](probe.js) 用独立实例测两段 TypedArray 复制，再通过运行时入口测包含布局的整批处理。每批为一个根和 128 个等宽子节点，根宽度交替取 512 和 513。纯复制先预热 2,000 批，每组 500 批。布局先预热 400 批，每组 100 批。Java 对各 7 组计时，报告单批均值的中位数，检查每组结果和。这里没有测试页面选择器、文本回调、GPU 指令或帧率。JIT 和同时运行的进程会影响结果。

## Blitz 对照实验

[独立工程](blitz/src/lib.rs) 锁定 `blitz-html`、`blitz-dom`、`blitz-traits`、`blitz-paint` 0.3.0-beta.8 和 AnyRender 0.16.0。它直接构建无窗口的 Rust 库，关掉 Blitz 默认特性，不使用[浏览器示例的 Trunk 和 WebGL 外壳](https://github.com/DioxusLabs/blitz/blob/main/HOWTO_WASM.md)。库和字体都不进入运行时 JAR。

从 `standalone/webui` 运行。除 Rust 工具链外，Stylo 生成属性代码时需要 Python 3，本机验证使用 3.12。可将 `PYTHON3` 指向具体解释器。Windows GNU 工具链还需要能调用 `dlltool.exe` 和 `as.exe`。首次编译使用单个作业减少内存压力。

```powershell
Push-Location layout/blitz
cargo build --locked --release --target wasm32-unknown-unknown -j 1
Pop-Location
.\gradlew.bat --max-workers=2 layoutProbe --args="blitz/target/wasm32-unknown-unknown/release/blitz_eval.wasm C:/Windows/Fonts/consola.ttf"
```

若设置了 `CARGO_TARGET_DIR`，请把第一个参数换成实际生成的 Wasm 路径。第二个参数是本机包含 ABC 字形的 TTF 文件。探针把字体读入线性内存，Blitz 使用它建立这次测试的字体集合。单个页面先取 320 像素宽，再在 480 与 320 之间切换。每次同步设置或移除行内宽度覆盖，检查选择器规则给出的 25% 和覆盖后的 37.5%、4 像素间距、第二个 flex 项的剩余宽度、红蓝填充色和有效字形数量。

本机使用 Rust 1.101.0 的 release 构建，`opt-level = "s"`。单作业构建耗时 15 分 33 秒。使用本机 Consolas 字体执行 [LayoutProbe](src/main/java/dev/flywheelui/layout/LayoutProbe.java)，159 帧断言均通过。一次并行开发期间的运行结果如下。

| 项目 | 结果 |
|---|---|
| Wasm 模块 | 8,559,752 字节，导入列表为空 |
| JS 解码 Base64、编译并实例化 | 2,725.78 毫秒，不含文件读取及 Java 侧 Base64 编码 |
| 第一帧 | 3,276.61 毫秒，包含字体注册、HTML 解析、样式、布局及生成命令 |
| 绘制命令 | 4 条，含 3 条填充和 1 组共 3 个非零字形 ID 的文字 |
| 复用同一 DOM，改变宽度和行内样式后重新布局及生成命令 | 第 6 至 12 帧中位数 91.24 毫秒，第 129 至 159 帧中位数 3.82 毫秒，后段第 95 百分位 42.56 毫秒 |

启动和预热成本在这次运行中明显，尾部耗时也存在波动。Blitz 测量包含 CSS、文字和绘制命令，前述 Taffy 测量只处理已转换的布局参数。两个时间不适合直接相除比较速度。

这项验证截至 AnyRender 命令列表。把任意路径、裁切层、滤镜、图像和字形命令映射成 Flywheel 绘制调用仍需独立的适配器。这里没有从 Blitz DOM 再反向同步 Vue。
