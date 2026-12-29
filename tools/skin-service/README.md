# Mare-io · Sunshine Derby

Minecraft 26.1.2，NeoForge 26.1.2.126，Java 25。配套 Flywheel 1.0.7、TaCZ Renovated 开发构建。此测试外观用栗发、白流星、花饰和螃蟹挂坠验证第一人称网格与快捷栏图标。FWS1 共 62,986 字节，1,446 个四边形、75 种颜色。保留宿主部件与动画。无需 YSM Native。

## 本机演示

使用独立测试实例。解压测试包后，将 `mods/` 中两个开发 JAR 和 `fixtures/tacz/` 中的 `fwprobe` 按目录放到实例的 `mods/` 和 `tacz/fwprobe/`。避免和其他同 ID 模组或旧测试包混装。客户端宿主为齿轮。单独的 `library/` 目录放在实例之外。

在测试包根目录运行以下 PowerShell 命令，要求 Node.js 22.2+。程序仅监听 127.0.0.1。测试后用 Ctrl+C 结束进程。

```powershell
$env:SKIN_PORT='38471'
node library/serve.mjs library/mare-io.fwskin
```

在启动游戏前设置以下 JVM 参数。内置服随游戏进程读取这些参数。打开测试世界，查看名为 GPU 测试齿轮的物品在热栏和第一人称的外观。没有参数时显示原始齿轮。服务只在服务器启动后异步取件一次，失败后恢复服务并重新进入世界。演示模式将同一份样例发送给每个协商成功的连接，不含私有授权或热更新管理。

```text
-Dflywheel.skin.demo.port=38471 -Dflywheel.skin.demo.sha256=3533e789aab230249a14453b739b3ec2e3b152a930559ec42e13af57e2102408 -Dflywheel.skin.demo.adapter=tacz:display -Dflywheel.skin.demo.target=fwprobe:gear
```

## 源码复测

可选 `node tools/skin-service/make-mare.mjs build/mare-pbr.fwskin --pbr` 生成 65,034 字节的 [FWS2](../../docs/session-skins.md#fws2-物品材质)。它复用原有几何与图标，增加两张 16×16 LabPBR 材质图。省略 `--pbr` 保持 FWS1。使用生成器输出的对应摘要。公开演示只在登录时向声明相应能力的适配器发送 FWS2。测试按观察者授权、撤权、重装附件和开镜时使用 [专服探针](../../docs/s3-acceptance.md)。

在 Flywheel 项目构建 `:flywheel-neoforge:jar` 后执行以下命令。服务启动时将指定文件读入内存，输出端口和目录。可通过 `GET /v1/catalog` 查看摘要。更换文件后重启服务并更新受信配置。正式接入不能把不可信目录提供的摘要当作授权。

```powershell
node tools/skin-service/make-mare.mjs build/mare-io.fwskin
java -cp neoforge/build/libs/flywheel-neoforge-1.0.7-mc26.1.jar tools/skin-service/LibraryCheck.java build/mare-io.fwskin
$env:SKIN_PORT='38471'
node tools/skin-service/serve.mjs build/mare-io.fwskin
```

在另一个终端进入相邻 TaCZ_Renovated 项目。以下指令在开发实例创建两个新测试世界，演示进入世界后从原外观切换。另加 `-PskinAuto=true` 验证进服模式。探针额外测试热栏、资源重载、断线重连与撤销。探针不会进入发布 JAR。

```powershell
./gradlew runProbe -PwithFlywheel -PprobeSkins=true -PskinPort=38471 -PskinDigest=3533e789aab230249a14453b739b3ec2e3b152a930559ec42e13af57e2102408
```

## 服务与线程

- 独立进程只提供预先指定的文件，按 SHA-256 读取。服务端客户端类 `LocalSkinLibrary` 仅访问回环地址，最多四个并行请求，同一摘要共享在途请求。限制响应长度、验证摘要、解析固定格式后再交付。独立测试覆盖正确文件、错误摘要、超大响应和不可达服务。
- 玩家所在服务器负责授权与玩家关联，异步返回时须重查连接及版本。客户端在帧边界接收，每帧最多两项，首次绘制建立网格。稳态复用，切换和退出释放。每个内容 ID 共享外观。只覆盖普通受光裁切、完整同纹理合批条件。部件名不合时保留原模型，图标可独立切换。
- YSM 的 SQLite 保存偏好与目录、远端、烘焙索引，文件池存放资产。可让独立服务管理目录、权限、预烘焙和分发，客户端缓存与渲染同步仍留本地。这里未改 YSM 数据库，也没有新增跨进程数据库锁。完整网络服务还需实现授权、流量限制、版本撤销和专用服实测。摘要只校验字节，客户端收到的载荷仍可被复制。
- 实测环境为本机内置服与 RTX 3060 Laptop。手动和进服模式各采集 240 个稳态帧。每帧手持样例一次绘制，无稳态网格上传。截图是不同测试运行，未测大规模并发或帧耗时改善。
