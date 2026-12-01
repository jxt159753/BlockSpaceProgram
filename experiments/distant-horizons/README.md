# Distant Horizons 升空原型

用方案 B 的原型比较母星和卫星的 LOD 曲率、球面接替远景的时机，以及两种停绘方式。 [#298](https://github.com/jxt159753/BlockSpaceProgram/issues/298)

## 编译和运行

```powershell
.\gradlew.bat build
.\gradlew.bat -PdistantHorizons build
.\gradlew.bat -PdistantHorizons -PdistantHorizonsFade=cut runClient
.\gradlew.bat -PdistantHorizons -PdistantHorizonsFade=fog runClient
```

原型构建输出 `build/libs/blockspaceprogram-0.2.0-distant-horizons.jar`。用 Gradle 启动时，把 DH 模组放进 `runs/client/mods`。用其他启动器时，安装原型 JAR 和 DH 模组。JVM 属性 `blockspaceprogram.distantHorizons` 接受 `cut`、`fog` 和 `off`，例如 `-Dblockspaceprogram.distantHorizons=fog`。默认是 `cut`。

普通构建的客户端视距查询默认返回 0。原型的额外客户端入口在检测到 `distanthorizons` 后注册联动。API 7.2.0 的 Maven 坐标为 `maven.modrinth:Xs0XTOVv:LTP8vW3B`，许可为 LGPL-3.0-only。Gradle 通过 `compileOnly` 引用 API，运行时从 DH 3.3.3 的模组 JAR 加载相同版本的 API。 [DH 3.3.3 发布页](https://modrinth.com/mod/distanthorizons/version/9w34y8ai) · [DH API 7.2.0 发布页](https://modrinth.com/mod/distanthorizonsapi/version/LTP8vW3B)

## 原型行为

- 有 `ship_flight` 的维度按 `round(6,371,000 / radius)` 设置曲率。DH 的配置范围是 −5,000 至 5,000，0 表示平面。正曲率的可用范围是 50 至 5,000。母星取 106，卫星取 531。离开维度或断开连接时清除本模组的覆盖。
- LOD 停绘前，`AscentSky` 取原版视距和 DH 视距中较大的值。停绘后使用原版视距。球面着色器中，近处地表的裁剪仍以实际加载的原版地形为准。
- `cut` 在阈值处取消 DH 的主渲染和延迟渲染事件。`fog` 从阈值的一半起增加 DH 每帧的远雾厚度，再在同一高度停绘。调雾取决于 DH 的雾渲染回调。
- 停绘阈值取 LOD 半径的 1.25 倍，并限制在大气层顶的 95% 以内。无大气时上限为天体半径的 10%。母星视距 128 和 256 区块时分别约为 2,560 m 和 3,800 m。卫星两档均为 1,200 m。
- 轨道空间和没有 `ship_flight` 的维度使用原有 DH 行为。

## 复测

- 使用 Minecraft 1.21.1、NeoForge 21.1.267、Java 21、Sable 2.0.6 和 DH 3.3.3。光影组加 Sodium 0.8.13、Iris 1.8.14-beta.1 和 Complementary Reimagined r5.5.1。
- 专用服世界种子用 `346169`。客户端原版视距 12 区块，视角 70°。等待当地 LOD 加载后再截图。母星和卫星的固定机位为 `x=19.5, z=3.5`，偏航角 135°。每个高度分别拍水平和竖直向下的画面。
- 高度按 `ship_flight` 的海平面计算。母星采样 300、1,000、3,000、3,975、10,000 和 30,000 m。3,975 m 距大气层顶 25 m。卫星没有大气，同位置以 1,475 m 代替 3,975 m，距默认上行交接高度 25 m。
- 对照组分别使用无 DH、未启用联动的 DH、`cut` 和 `fog`。对启用 DH 的组分别设置 128 和 256 区块。
- 在专用服用 `blockspaceprogram:planet` 创建环绕世界，安装 Exotic Worlds 1.4.6。分别从 `x=188492.5` 向东和 `x=-188492.5` 向西观察接缝。 [#165 的世界预设和版本](https://github.com/jxt159753/BlockSpaceProgram/issues/165)

## 画面对照

原始帧为 1088×608。对照图按高度排列，列标给出方案和 DH 视距。

| 维度 | 无光影 | Iris 与 Complementary |
| --- | --- | --- |
| 母星 | [俯视](evidence/overworld-plain-down.webp) · [水平](evidence/overworld-plain-horizon.webp) | [俯视](evidence/overworld-iris-down.webp) · [水平](evidence/overworld-iris-horizon.webp) |
| 卫星 | [俯视](evidence/moon-plain-down.webp) · [水平](evidence/moon-plain-horizon.webp) | [俯视](evidence/moon-iris-down.webp) · [水平](evidence/moon-iris-horizon.webp) |
| 轨道空间 | [水平对照](evidence/orbital-space.webp) | [同图第二行](evidence/orbital-space.webp) |

无光影时，基线在约 1,000 m 已能看到 LOD 边缘叠在球面上。3,000 m 和 3,975 m 的俯视画面有深色方块残留，256 区块时水平画面也能看到它们。直接停绘去掉了阈值之后的残留。256 区块的阈值约为 3,800 m，3,000 m 仍能看到 LOD。调雾在 256 区块、3,000 m 的俯视画面把 LOD 压成深色块，停绘时仍会跳变。

卫星基线在 1,000 m 出现方块状云，3,000 m 仍有黑白块叠在球面上。卫星的停绘阈值约为 1,200 m，原型在 1,475 m 已切到球面。轨道空间的样本只显示天空，服务端和客户端的 DH `FullData` 均为空。

Iris 接管渲染时，DH API 读回的 `enableDhFog` 为 `false`。无光影时为 `true`。用同一机位和光照临时跳过 `renderAfterShaderPack()`，1,000 m 和 3,000 m 俯视都显示了光影包合成的 DH 远景。恢复该调用后，球面覆盖远景，近处原版地形仍可见。这个深度合成问题在原型中仍可复现。 [Iris 后合成对照](evidence/iris-post-sky.webp)

Exotic Worlds 1.4.6 的母星接缝在 `x=±188544`。自然地形对照可以看到 LOD 仍在加载时的边缘。另在 `z=257…273`、`y=125…131` 放置跨缝的品红色标记，两半各宽 80 格。观测点仍在接缝两侧的 `z=3.5`，海拔 300 m，朝向南偏下 42°。客户端缓存中，两半对应的 `FullData.Mapping` 均含 `magenta_concrete`。启用 DH 时，两侧机位都看到了连续的标记。停绘 DH 后，标记从两个机位消失。 [接缝固定机位](evidence/exotic-seam.webp) · [跨缝标记对照](evidence/exotic-seam-marker.webp)

## API 实测

在游戏中读取 `earthCurvatureRatio().getCanBeOverrodeByApi()` 得到 `true`。母星和卫星的临时值分别为 106 和 531，`getTrueValue()` 保持为配置文件中的 0。进入轨道空间后，`getApiValue()` 恢复为 `null`。正常退出后，配置文件中的 `earthCurveRatio` 为 0。两档 `chunkRenderDistance()` 均可读回。取消渲染事件后，超过阈值的 LOD 从画面消失。

在隔离的接缝试验中，用 `renderingEnabled().setValue(false)` 切换 DH 后，`clearValue()` 仍读回 `false`，正常退出后的配置文件为 `rendererMode = "DISABLED"`。因此原型通过取消每帧的事件来停绘。

## 飞行和缓存

直接停绘原型在双端安装 DH 的专用服上使用 Wiki 的 25 方块、800 kg 燃料两级火箭。录像从发射台开始，覆盖约 4,000 m 的大气层顶并继续至轨道空间。交接时质心海拔约 6,004 m，飞船 UUID 保持一致。 [33.8 秒录像](evidence/ascent.mp4) · [火箭搭建](../../wiki/第一次入轨.md)

基线在单人和双端安装 DH 的专用服各完成一轮验收。先组装小型飞船并短程升降，记录落地事件，再组装 Wiki 火箭并滑行跨过上下行交接线。两次往返都保留飞船 UUID 和上级的 300 kg 燃料。下表的高度是交接后首次读取的质心海拔。

| 基线 | 着陆事件 | 进入轨道空间 | 返回母星 |
| --- | --- | ---: | ---: |
| 单人 | `LANDED` 1 次，取样速度约 0.030 m/s | 6,190 m | 4,628 m |
| 专用服 | `LANDED` 1 次，取样速度约 0.002 m/s | 6,090 m | 4,818 m |

飞行日志中，Sable 在 `x=z=20,481,032` 加载了 plot 方块。停机保存后，在母星的 DH SQLite 库查区块 `(1280064, 1280064)`。专用服、连接该服的客户端和单人存档都查到 `ChunkHash` 以及覆盖该位置的 `FullData`。这个坐标远离正常飞行区域，常见机位的画面未出现 plot 地形。

日志记录了 Sable 的 `Unknown block: create:flywheel`，无 DH 的对照组也有同样记录。DH 提示当前使用 G1，个别远景队列在断线时超过 5 秒才退出。光影组的 Complementary 报 `BIOME_PALE_GARDEN` uniform 缺失并继续渲染，这条警告也出现在无 DH 的光影组。

## 构建记录

实机对照以 `70e6c03` 为基线。同步 `738ca8f` 后，默认构建和 `-PdistantHorizons` 构建均通过。原型构建执行了 309 项测试，其中 3 项验证曲率和停绘阈值。检查两个 JAR 的条目，原型类只出现在启用开关的构建中。运行原型时由 DH 模组提供 API。
