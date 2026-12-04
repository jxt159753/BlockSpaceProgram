# 天体地表颜色图原型

当前 `main` 上的天空着色器接口已与原型的资源生成任务失配。使用固定提交 `e4e4e504be6ea8b708fb23514f804dfd77b6bf1f` 生成着色器并构建原型。 [固定版本](https://github.com/jxt159753/BlockSpaceProgram/tree/e4e4e504be6ea8b708fb23514f804dfd77b6bf1f/experiments/surface-color-map)

```sh
git worktree add --detach ../bsp-surface-color-map e4e4e504be6ea8b708fb23514f804dfd77b6bf1f
cd ../bsp-surface-color-map
./gradlew -PsurfaceColorMap surfaceColorMapClasses build
```

服务端从已加载天体维度的区块生成器取得 `BiomeSource` 和 `RandomState`。后台线程按 #4 的等距圆柱投影采样格心。地图用生物群系 ID 调色板和每格一个字节的索引表示。SHA-256 覆盖格式版本、分辨率、调色板和网格。 [设计决策 #89](https://github.com/jxt159753/BlockSpaceProgram/issues/89)

玩家登录时收到当前清单。每张图完成后，服务端再次发送清单。客户端按维度请求缺少的图，服务端核对清单条目，同一连接每个维度最多发一张。着色器用天体的本初子午线和北极方向确定纹理坐标。地图到达前使用程序化配色。内置卫星只有一个生物群系，传输这张网格用于测量，渲染使用月面程序化配色。

## #105 海陆对照

扩展后的原型在 `atmosphericSurface()` 中切换大尺度地表颜色和水面比例。随后叠加 #94 的近地细节、云、昼夜光照和海面反光。大气散射和星空由同一套天空渲染绘制。类别配色取 #99 的起始值。海冰按冰雪上色，水面遮罩只覆盖浅海和深海。RGB 在线性颜色空间取平均后回写 sRGB，水面遮罩按比例取平均，mip 链缩到 1 × 1。经度环绕，纬度夹到边缘。缩小时，着色器用球面像素覆盖范围选 mip 层。 [#105](https://github.com/jxt159753/BlockSpaceProgram/issues/105) · [#99](https://github.com/jxt159753/BlockSpaceProgram/issues/99)

客户端切换命令如下。颜色图准备好后立即生效。

| 命令 | 画面 |
| --- | --- |
| `/bsp_surface_comparison baseline` | #94 的程序化海陆 |
| `/bsp_surface_comparison map` | 颜色图，对应 A，或使用改噪声存档时的 D |
| `/bsp_surface_comparison blend` | B。距球面 50 km 及以下用颜色图，50–200 km 平滑过渡，200 km 及以上用程序化海陆 |

### #105 专用服实测

Minecraft 1.21.1、NeoForge 21.1.267、Sable 2.0.6、Java 21.0.11。同机运行 Windows 11 客户端和专用服，显卡为 NVIDIA GeForce RTX 5070 Laptop GPU。截图为 1280 × 720，Fancy，视距 6，视场 70°，关闭光影和垂直同步，帧率无限制。Y=3,000 使用旁观模式平视。轨道机位在 `blockspaceprogram:orbital_space`，用测试参考轨道固定相机海拔，朝向母星中心，保持同一日照方向。

| 机位 | 四方案对照 |
| --- | --- |
| Y=3,000 | [地平线](evidence/issue105/y3000.jpg) |
| 海拔 10 km | [低轨](evidence/issue105/10km.jpg) |
| 海拔 140 km | [过渡区](evidence/issue105/140km.jpg) |
| 海拔 600 km | [高轨](evidence/issue105/600km.jpg) |

Y=3,000 和 10 km 处，B 与 A 的原始截图逐像素一致。140 km 处，A 的蓝色水面散落在陆地纹理中。B 中已出现程序化的成片大洋。D 在同一机位显示连续的真实海面，海面上有集中的反光。600 km 处，B 与 #94 基准逐像素一致。12 秒录屏用固定朝向，以等间隔的 240 帧从 10 km 升至 300 km。 [方案 B 升高录屏](evidence/issue105/ascent.mp4) · [D 的 -13 与 -15 对照](evidence/issue105/noise-variants.jpg)

种子 89，按 1024 × 512 图格计数。浅海与深海共同参与水面连通统计，程序化水面单独计数。

| 地表来源 | 陆地 | 浅海 | 深海 | 最大连通陆地 | 最大连通水面 |
| --- | ---: | ---: | ---: | ---: | ---: |
| #94 程序化 | 44.283% | 合计水面 55.717% | — | 21.262% | 53.243% |
| 原版，-9 | 70.098% | 20.325% | 9.577% | 68.928% | 0.093% |
| D，-13 | 64.350% | 22.884% | 12.766% | 62.972% | 19.573% |
| D，-14 | 70.123% | 16.532% | 13.345% | 69.261% | 10.799% |
| D，-15 | 50.419% | 31.950% | 17.630% | 26.375% | 35.228% |

-14 的浅海与深海合计占 29.877%，原版为 29.902%。在总水面比例接近时，最大连续水面由 489 格增至 56,619 格。-15 在同一种子上有更大的连续水面和更小的最大陆块。

以每个机位连续帧的时间间隔测量方案 B。依次测基准、B、B、基准，每轮先预热约 1.2 秒，再采样 3 秒。表中时间取两轮中位数的居中值。

| 海拔 | 基准样本 | B 样本 | 基准中位数 | B 中位数 | 增量 |
| --- | ---: | ---: | ---: | ---: | ---: |
| 75 km | 15,609 | 16,108 | 0.3185 ms | 0.3135 ms | -0.0050 ms |
| 125 km | 14,456 | 14,277 | 0.3112 ms | 0.3594 ms | +0.0483 ms |
| 175 km | 16,294 | 15,855 | 0.3253 ms | 0.3218 ms | -0.0035 ms |

### 方案 D 的地形

种子 89、90 和 91 各新建一组默认主世界和一组 `-14` 主世界。数据包仅覆盖 `minecraft:continentalness` 的 `firstOctave`。三个 D 存档在启动日志中均读取到 `-14`，出生点地表均为陆地。

| 种子 | `firstOctave` | 出生点地表 X/Y/Z | 陆地 | 浅海 | 深海 |
| --- | ---: | --- | ---: | ---: | ---: |
| 89 | -9 | 48 / 68 / 0 | 70.098% | 20.325% | 9.577% |
| 89 | -14 | 0 / 114 / 0 | 70.123% | 16.532% | 13.345% |
| 90 | -9 | 112 / 74 / 144 | 69.885% | 20.479% | 9.636% |
| 90 | -14 | 0 / 127 / 0 | 70.955% | 20.194% | 8.850% |
| 91 | -9 | 32 / 62 / 48 | 69.818% | 20.379% | 9.803% |
| 91 | -14 | 32 / 62 / 48 | 67.417% | 20.691% | 11.892% |

从出生点按 128 m 半径步长和 4° 方位步长寻找最近的海洋候选方向。沿所选方向每 4 m 测一列，从最后一个露出地面的岸点计算离岸距离，并在已生成区块中核对水深。有海冰时，从冰层下面开始计水深。表中距离以格为单位，括号内为测到的水深。

| 种子 | `firstOctave` | 岸点 X/Z | 内陆到岸 | 首次水深 ≥ 10 格 | 首次水深 ≥ 30 格 |
| --- | ---: | --- | ---: | ---: | ---: |
| 89 | -9 | 626 / 1,432 | 1,544 | 8（11） | 40（30） |
| 89 | -14 | 13,641 / 17,459 | 22,156 | 44（10） | 936（41） |
| 90 | -9 | 84 / 142 | 28 | 8（10） | 80（34） |
| 90 | -14 | -4,739 / -14,585 | 15,336 | 40（10，冰下） | 488（46，冰下） |
| 91 | -9 | 456 / -141 | 464 | 8（11） | 104（36） |
| 91 | -14 | 3,694 / 1,995 | 4,148 | 20（11） | 44（31，冰下） |

三个种子从内陆到采样找到的最近海岸都变远了。达到 30 格水深的距离在种子 89 和 90 增加，在种子 91 减少。

三个 D 存档都定位并拍到了河流、山地和村庄。表中为 `/locate` 返回的 X/Z 坐标。

| 种子 | 河流 | 山地 | 村庄 | 截图 |
| --- | --- | --- | --- | --- |
| 89 | -32 / -32 | 32 / 32 | -208 / -432 | [种子 89](evidence/issue105/terrain-89.jpg) |
| 90 | -96 / -64 | 896 / 704 | -368 / 848 | [种子 90](evidence/issue105/terrain-90.jpg) |
| 91 | 64 / -32 | -1,792 / 1,728 | 400 / 304 | [种子 91](evidence/issue105/terrain-91.jpg) |

### #105 复测

1. 按下文启动原型专用服和客户端。服务端加 `-PsurfaceColorMapWidth=1024`，采样高度用默认的 Y=256。新建默认生成器存档，种子为 89。客户端设 1280 × 720、Fancy、视距 6、视场 70°，关闭垂直同步和光影，帧率设为无限制。
2. 切到旁观模式，在主世界执行 `/tp @s 47136 3000 0 0 0` 看向地平线。固定机位依次执行三个切换命令并取图。在轨道中按海拔 10、140、600 km 朝向母星中心取图。也可在主世界把相机传到 Y=10,063、140,063、600,063 俯视，对照同一高度的地表配色。
3. 每组 D 单独新建存档。把原版 `data/minecraft/worldgen/noise/continentalness.json` 复制到该存档的 `datapacks/<包名>/data/minecraft/worldgen/noise/`，只把 `firstOctave` 改为 -13、-14 或 -15。包根目录的 `pack.mcmeta` 使用 `pack_format: 48`。开服后核对 `Surface comparison` 日志中的实际种子和 `firstOctave`。用 `map` 取图，-14 取四个机位，-13 和 -15 各取 140 km 和 600 km。
4. 在 `Surface comparison` 日志中查看地形比例和最大连通块。分母为 524,288 格。连通按四邻接计算，经度方向环绕。生物群系按浅海、深海和陆地划分，冻洋计入海洋。程序化海陆用 `landFraction >= 0.5` 划分。
5. 地形复测用种子 89、90、91，分别新建原版和 -14 的默认世界。用 `/locate biome #minecraft:is_river`、`/locate biome #minecraft:is_mountain` 和 `/locate structure #minecraft:village` 找到三类地形，传送后实地取图。沿选取的海岸横断面记录首次达到 10 格和 30 格水深的位置。

### #105 构建

```sh
./gradlew build
./gradlew -PsurfaceColorMap build
```

Windows 上两组离线构建均通过。启用原型时运行 75 项 JUnit 测试，全部通过。

## #89 专用服实测

以下记录采自 #89 原型。当时使用群系水色、草色和雪色，贴图使用最近邻采样。

Minecraft 1.21.1、NeoForge 21.1.267、Java 21.0.11、Sable 2.0.6。测试机运行 Windows 11，CPU 为 Intel Core Ultra 9 275HX，服务端 JVM 参数为 `-Xms2G -Xmx2G`。主世界为默认生成器，种子为 89。无客户端连接时采集基准。

### 采样、编码和服务端刻耗时

表中主世界在 Y=128 采样。后台耗时包含调色板编码、SHA-256 和 GZIP。MSPT 采集于生成窗口，P95 取排序后第 `ceil(0.95 × 样本数)` 项。压缩前后字节数均为地图数据，不含载荷外层字段。

| 维度 | 分辨率 | 首轮采样（ms） | 首轮后台耗时（ms） | 后台耗时中位数（ms） | 轮数 | Tick 样本 | MSPT 中位数（ms） | MSPT P95（ms） | 原始字节 | GZIP 字节 |
| --- | --- | ---: | ---: | ---: | ---: | ---: | ---: | ---: | ---: | ---: |
| 母星 | 1024 × 512 | 12,295.785 | 12,404.912 | 12,400.321 | 3 | 729 | 0.752 | 1.083 | 525,544 | 303,353 |
| 母星 | 2048 × 1024 | 49,798.591 | 50,327.077 | 47,030.845 | 3 | 2,818 | 0.644 | 0.894 | 2,098,408 | 1,049,548 |
| 卫星 | 512 × 256 | 2.206 | 5.596 | 2.806 | 701 | 40 | 0.617 | 0.979 | 131,104 | 193 |

生成前空闲窗口采了 40 tick，MSPT 中位数为 0.919 ms，P95 为 1.168 ms。单张卫星图生成用时短于一个 tick，表中卫星 MSPT 来自连续测量 2 秒的窗口。两种母星分辨率分别重复三次，卫星重复 701 次，各组哈希一致。

两个后台线程同时从同一个生成器重新生成 1024 × 512 图。两线程和基准的 SHA-256 均为 `5b13494546c60d3269bf0e3d9054a683b15f20b5ea9e7cc211f27570307ee666`。测试服一直在推进游戏刻，采样期间未观察到线程异常。结论覆盖此处测试的原版 `MultiNoiseBiomeSource` 和 `FixedBiomeSource`。

### 采样高度

1024 × 512 图中共 524,288 格。洞穴计数包括繁茂洞穴、溶洞和深暗之域。

| Y | 洞穴格 | 比例 |
| ---: | ---: | ---: |
| -32 | 68,708 | 13.1050% |
| 32 | 60,604 | 11.5593% |
| 63 | 20,962 | 3.9982% |
| 96 | 5,322 | 1.0151% |
| 128 | 840 | 0.1602% |
| 192 | 23 | 0.0044% |
| 256 | 0 | 0.0000% |

母星原型默认改用 Y=256。该高度在本轮扫描的候选高度中最先达到零洞穴格。2048 × 1024 图复测也为零，共 50 种生物群系。Sable 专用服该轮后台耗时 27.296 s，原始数据 2,098,359 字节，压缩后 1,047,705 字节。无 Sable 专用服生成了相同哈希的图。

### 登录和分包

地图已生成时，Sable 专用服上的本机客户端从进入 Play 阶段到收到母星图用时 283.1 ms，到贴图上传完成用时 357.9 ms。卫星图在 358.6 ms 到达。客户端校验了两张图的哈希。此轮母星图来自 Y=128，GZIP 数据为 1,049,548 字节。

分别关闭客户端和专用服的原型开关，两种组合都成功进入游戏。可选载荷经过协商后发送。

高熵测试图的 GZIP 数据为 2,098,793 字节。默认启用 Minecraft 网络压缩时，该图发送到客户端前触发 `Varint21LengthFieldPrepender` 的长度错误。报错时外层压缩帧为 2,099,137 字节，高于 3 字节 VarInt 能表示的 2,097,151 字节。NeoForge 的 `GenericPacketSplitter` 在管线有网络压缩器时按压缩前长度决定是否分包。

在无 Sable 专用服上将 `network-compression-threshold` 改为 `-1` 后，客户端成功重组同一个载荷，并验证 SHA-256 为 `7c094840f9452d6023aaf8172736a8731b07adee5cbfb720e84b97a320dae216`。实现时若要传送更大的图，建议让各片编码后的大小低于 1 MiB，以便沿用服务器的网络压缩设置。

母星格宽约为 368 m（1024 × 512）和 184 m（2048 × 1024）。选择分辨率时可对照生成等待时间、带宽和海岸线需要保留的细节。建议在确定正式分辨率后一并评估服务端持久缓存，尤其是 2048 × 1024 的启动生成成本。

### 地形和入轨画面对照

两套专用服均用 Y=256 生成 2048 × 1024 网格。玩家在 Y=3,000 旁观俯视，开启原型的地形对照模式。截图中央是已加载的真实区块，外围是球面贴图。四个地点的地表群系均由服务端 `execute if biome` 核对。格宽约 184 m，色块边缘是采样分辨率下的海岸位置。 [Sable 截图](evidence/terrain-sable.png) · [无 Sable 截图](evidence/terrain-plain.png)

| 地点 | X | Z | 色图格 | 地表核对 |
| --- | ---: | ---: | --- | --- |
| 海洋 | -288 | 64 | `minecraft:cold_ocean` | `#minecraft:is_ocean` |
| 沙漠 | -1920 | -224 | `minecraft:desert` | `minecraft:desert` |
| 雪原 | 256 | 32 | `minecraft:snowy_plains` | `minecraft:snowy_plains` |
| 丛林 | -1933 | -644 | `minecraft:jungle` | `#minecraft:is_jungle` |

入轨复测在 Sable 专用服进行。测试飞船质心置于 `(-191.5, 6053, 0.5)`，驾驶员入座后以 70% 节流点火。飞船越过 Y=6,063 时，服务端记录驾驶员随船进入 `blockspaceprogram:orbital_space`。切换前后的球面上可辨认同一个海湾和相邻海岸。两帧的相机方向有转动，圆圈标出同一段近岸海湾。 [入轨前后截图](evidence/orbit-handoff.png)

开启 Iris 1.8.14-beta.1 和 Complementary Reimagined r5.5.1，在 Y=18,000 确认 `AFTER_LEVEL` 路径显示地表颜色图。 [Iris 截图](evidence/iris-globe.jpg)

## 复测

需要 JDK 21。命令从仓库根目录运行。Windows 使用 `.\gradlew.bat`。

1. 在 `runs/surfaceColorMap/seed89/server/` 新建专用服目录，按本机约定处理 EULA。设置 `level-type=minecraft:normal`、`level-seed=89`、`server-ip=127.0.0.1`。Sable 组在服务端和客户端各自的 `mods/` 安装 Sable 2.0.6。 [Sable 2.0.6](https://modrinth.com/mod/sable/version/fg9dTRz9)
2. 启动服务端，等待日志出现两条 `Surface map generated`。要复现表中的尺寸和计时，加上 `-PsurfaceColorMapY=128`，待服务器空闲后在控制台执行 `bsp_surface_color_map benchmark`。用 `-PsurfaceColorMapWidth=1024` 可切换登录同步的母星图。

   ```sh
   ./gradlew -PsurfaceColorMap -PsurfaceColorMapRun=seed89 runSurfaceColorMapServer
   ```

3. 启动客户端。画面对照时加上 `-PsurfaceColorMapCompareTerrain`。该开关把远裁剪面和高空地形雾推到 4,096 m，并在原版区块可见性计算中沿纵向纳入已加载的区块。原版 32 区块视距的远裁剪面为 2,048 m，Y=3,000 处需开启对照模式才能看到下方地形。

   ```sh
   ./gradlew -PsurfaceColorMap -PsurfaceColorMapRun=seed89 -PsurfaceColorMapJoin=127.0.0.1:25565 -PsurfaceColorMapCompareTerrain runSurfaceColorMapClient
   ```

4. 查阅客户端日志的 `Surface map manifest` 和 `Surface map received`。其中 `login_ms` 从客户端的 Play 登录事件计时，`ready_ms` 计到贴图处理完成。分包诊断由测试玩家执行 `/bsp_surface_color_map split`。启用默认网络压缩时，该诊断可能让发起命令的测试玩家断线。关闭网络压缩的对照在 `server.properties` 设置 `network-compression-threshold=-1` 后重启。
5. 色图格的生物群系可用 `/bsp_surface_color_map cell <x> <z>` 查询。到达对应地点后，以 `/execute positioned <x> 0 <z> positioned over world_surface if biome ~ ~-1 ~ <生物群系或标签>` 核对脚下群系。海洋用 `#minecraft:is_ocean` 核对。
6. 入轨对照时，用带驾驶座和发动机的测试飞船。在 Sable 服上用 `/bsp_ship position <飞船UUID> -191.5 6053 0.5 0 0 0` 将已入座的飞船放到海岸上空，从舱内俯视取图，然后增推越过交接高度。等轨道局部物理区的天空显示后再截图。 [飞船调试命令](../../docs/flight.md#调试命令)

### 构建

```sh
./gradlew build
./gradlew -PsurfaceColorMap test --tests '*BiomeGridTest'
```
