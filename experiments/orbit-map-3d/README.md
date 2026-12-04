# 三维轨道地图原型

原型引用的 `PlanetSkyProjection.SUN_DIRECTION` 已从当前 `main` 移除。使用固定提交 `9f100c040c59aba73927d0939ffc2ff8eb400326` 编译原型并运行测试。 [固定版本](https://github.com/jxt159753/BlockSpaceProgram/tree/9f100c040c59aba73927d0939ffc2ff8eb400326/experiments/orbit-map-3d)

```sh
git worktree add --detach ../bsp-orbit-map-3d 9f100c040c59aba73927d0939ffc2ff8eb400326
cd ../bsp-orbit-map-3d
./gradlew -PorbitMap3d orbitMap3dClasses build
```

先在 Minecraft 的 `Screen` 内试验方案 A。左侧三维视图使用独立的颜色和深度缓冲。球体与轨道条带使用同一套透视投影，天体背后的轨道线保留 30% 的亮度，只把颜色复制到主缓冲。右侧的飞行计划、按钮和提示继续用 Minecraft 的 GUI 绘制。[设计决策 #274](https://github.com/jxt159753/BlockSpaceProgram/issues/274)

原型有三个固定工况。卫星转移采用拼接圆锥。轨道和节点工况可测试拾取与拖动。负载工况显示 3 个天体、20 艘飞船和 8 个节点。原型内的编辑只影响当前示例的预测。

## 第二轮

地图直接调用 `planet_sky`，使用天空同步的 `appearance` 和惯性系太阳方向。绘制球体时 `SurfaceMapWeight` 固定为 0。母星显示远景的程序化海陆、云、反光、晨昏线和大气边缘，卫星沿用天空中的地貌。

先在地图的帧缓冲里解析求交，只写入球面深度。再从远到近用天空着色器绘制天体的颜色和光晕。轨道条带做两次深度测试，位于球体后的片元使用 30% 亮度。主游戏接收地图的颜色结果，地图的深度留在原型的帧缓冲内。

其他飞船近看保留一条半透明灰蓝色轨道和一个小图标。完整卫星轨道进入视野后只留图标。负载场景中键点飞船即可设为目标，再点一次取消。目标的轨道和最近点用粉色。轨道标记的文字出现在悬停、选中或所属节点选中时。文字按优先级避让，天体名称会避开球面和轨道线。

### 第二轮实测

Minecraft 1.21.1、NeoForge 21.1.267 本机专用服，测试实例未安装 Sable。客户端使用 Windows 11、Java 21.0.11、RTX 5070 Laptop GPU、1920×1080，关闭垂直同步，帧率上限 40 FPS。光影组使用 Iris 1.8.14-beta.1、Sodium 0.8.13 和 Complementary Reimagined r5.5.1。

| 渲染 | 轨道与节点（第一轮） | 轨道与节点（第二轮，同机位） | 卫星转移 | 负载总览 |
| --- | --- | --- | --- | --- |
| 原版 | [截图](evidence/vanilla-picking-2.png) | [截图](evidence/round2/vanilla-picking-2.png) | [总览](evidence/round2/vanilla-transfer.png) · [飞掠](evidence/round2/vanilla-flyby.png) | [截图](evidence/round2/vanilla-load.png) |
| Iris | [截图](evidence/iris-picking-2.png) | [截图](evidence/round2/iris-picking-2.png) | [总览](evidence/round2/iris-transfer.png) · [飞掠](evidence/round2/iris-flyby.png) | [截图](evidence/round2/iris-load.png) |

第二轮同机位采用实际太阳方向，母星大部分为夜面。下方的热重载对照另取昼侧。昼侧地图截图中，琥珀色轨道前段在像素 `(705, 794)` 处为 `#ffbf68`，球后段在 `(727, 464)` 处为 `#4c391f`，对应 30% 亮度。[轨道遮挡截图](evidence/round2/vanilla-cloud-map-before.png)

原版专用服把母星的 `appearance.cloud_opacity` 从 `0.90` 改成 `0` 并执行 `/reload`。客户端在地图打开时收到更新。地图和天空的白色云层均消失。两张天空截图的位置相同，海拔约 200 km，俯仰 90°。

| 视图 | `cloud_opacity = 0.90` | `cloud_opacity = 0` |
| --- | --- | --- |
| 天空 | [重载前](evidence/round2/vanilla-cloud-sky-before.png) | [重载后](evidence/round2/vanilla-cloud-sky-after.png) |
| 地图 | [重载前](evidence/round2/vanilla-cloud-map-before.png) | [重载后](evidence/round2/vanilla-cloud-map-after.png) |

负载总览有 3 个天体、20 艘飞船、8 个节点。两组都收起了 19 艘非目标飞船的轨道，已绘制条带从第一轮的 2,694 个减到 864 个。两组各显示 3 个天体名称，文字重叠数为 0。GUI 缩放 2 和 3 的拾取结果与第一轮相同，6 px 内轨道和手柄样本分别命中 182/182 和 84/84。

开关地图使用同一个世界机位 `(-25704.832, 200064.62, 0)`，偏航 0°、俯仰 90°。两组均在打开地图和关闭地图时分别预热 80 帧，再各取 240 帧。整帧用相邻帧的时间差计算，地图 CPU 用 `Screen.render` 的耗时计算。四组整帧 P95 均高于 40 FPS 对应的 25 ms。

| 渲染 | 地图 | 整帧 P50 | 整帧 P95 | 整帧最大值 | 地图 CPU P95 |
| --- | --- | ---: | ---: | ---: | ---: |
| 原版 | 打开 | 25.61 ms | 27.22 ms | 29.87 ms | 1.96 ms |
| 原版 | 关闭 | 25.09 ms | 27.42 ms | 28.91 ms | — |
| Iris | 打开 | 25.20 ms | 27.41 ms | 29.34 ms | 1.88 ms |
| Iris | 关闭 | 25.17 ms | 26.91 ms | 29.79 ms | — |

同步主分支后，默认构建通过 284 项 JUnit 测试。启用原型的构建通过 292 项。

### 第二轮布局草图

右侧依次放节点切换和删除、目标入口、精确 Δv 输入、分级余量和时间加速。时间加速区包括节点前 30 秒、远点和近点。图中的控件和读数用于确认位置。

![第二轮布局草图](evidence/round2/layout.png)

### 第二轮复测

沿用下面的实例设置。另建一个本机专用服时，可用 `-PorbitMap3dServerRun=round2-server`，存档放在 `runs/orbitMap3d/round2-server`。分开运行两个客户端以测量各自的帧时间。

```powershell
.\gradlew.bat -PorbitMap3d -PorbitMap3dServerRun=round2-server runOrbitMap3dServer
.\gradlew.bat -PorbitMap3d -PorbitMap3dRun=round2-iris '-PorbitMap3dJoin=127.0.0.1:25674' -PorbitMap3dVerify runOrbitMap3dClient
.\gradlew.bat -PorbitMap3d -PorbitMap3dRun=round2-vanilla '-PorbitMap3dJoin=127.0.0.1:25674' -PorbitMap3dVerify runOrbitMap3dClient
```

复测 `/reload` 时，用数据包覆盖 `data/minecraft/ship_flight/overworld.json`，保留母星配置并设置 `appearance.cloud_opacity` 为 `0.90`。在本机专用服给测试账号 `OrbitProbe` 管理权限，在原版客户端命令里再加 `-PorbitMap3dVerifyReload`。测完负载后，脚本会将观察者放到母星昼侧上空 200 km，分别截取天空与地图。看到客户端日志里的 `Orbit map reload ready` 后，把数据包的数值改为 `0` 并在服务端执行 `reload`。客户端收到外观同步后从原机位再截图。

## 第一轮记录

第一轮的母星使用 `SurfaceMapClient` 纹理。下面是对照数据和原始布局。复现第一轮画面使用提交 `d17f109`。

### 第一轮布局提案

上方切换视角。左侧在轨道线上放置节点，拖动六个手柄改变 Δv，悬停查看轨道标记。右侧给当前节点预留三个精确输入框、点火时长、分级余量和时间加速按钮。图中的读数用于示意布局。布局等待维护者在 #274 的「决定」中确认。

![轨道地图布局草图](evidence/layout.png)

## 复测

1. 使用 Minecraft 1.21.1、NeoForge 21.1.267 和 Java 21。在 `runs/orbitMap3d/server` 准备测试存档。`eula.txt` 写入 `eula=true`。本机测试设置 `server-ip=127.0.0.1`、`server-port=25674`、`online-mode=false`、`level-seed=89`、`view-distance=4` 和 `simulation-distance=4`。
2. 启动测试服。客户端加入后输入 `/bsp_orbit_map_3d` 打开原型。拖动空白处旋转，滚轮缩放，双击飞船或天体聚焦，悬停卫星查看影响球。
3. 复测光影时，将 Iris 1.8.14-beta.1 和 Sodium 0.8.13 的 NeoForge JAR 放入 `runs/orbitMap3d/iris/mods`，将 Complementary Reimagined r5.5.1 放入 `runs/orbitMap3d/iris/shaderpacks`，在 Iris 中选中并启用该光影包。
4. 添加 `-PorbitMap3dVerify` 自动测量。首次进游戏出现辅助功能引导时选择继续。客户端关闭垂直同步并限制到 40 FPS，依次测量 GUI 缩放 2、3 的拾取、卫星转移和负载。数据写到 `logs/latest.log`，截图写到 `screenshots/`，均位于对应的客户端实例目录。

```powershell
.\gradlew.bat -PorbitMap3d runOrbitMap3dServer
.\gradlew.bat -PorbitMap3d -PorbitMap3dRun=vanilla '-PorbitMap3dJoin=127.0.0.1:25674' -PorbitMap3dVerify runOrbitMap3dClient
.\gradlew.bat -PorbitMap3d -PorbitMap3dRun=iris '-PorbitMap3dJoin=127.0.0.1:25674' -PorbitMap3dVerify runOrbitMap3dClient
```

## 实测

截图和帧时间采集使用 issue 开立时的 `45a4382` 基线。两组均连接本机 Minecraft 1.21.1、NeoForge 21.1.267 专用服，测试实例未安装 Sable。客户端使用 Windows 11、Java 21.0.11、RTX 5070 Laptop GPU 和 OpenGL 4.6 Core，分辨率 1920×1080，关闭垂直同步，帧率上限 40 FPS。光影组使用 Iris 1.8.14-beta.1、Sodium 0.8.13 和 Complementary Reimagined r5.5.1。

### 深度、球面和线宽

- 两组均显示了母星的颜色图、昼夜明暗、大气光晕和六向手柄。同机位的 GUI 缩放 2 截图 SHA-256 一致。飞行计划、顶部按钮和原版提示正常叠加。转移截图中，穿过母星背面的琥珀色线段像素为 `#4c391f`，可见部分为 `#ffbf68`。[原版 GUI 2](evidence/vanilla-picking-2.png) · [Iris GUI 2](evidence/iris-picking-2.png) · [深度与转移](evidence/vanilla-transfer.png)
- 专用服生成 1024×512 颜色图用时 11.99 s。客户端生成 11 级 mipmap 的用时分别为 104.04 ms 和 496.45 ms，上传调用分别为 1.97 ms 和 1.88 ms。纹理按 RGBA8 和实际 mip 尺寸计算为 2,796,204 B（2.67 MiB）。地图直接使用同一纹理 ID，新增地表纹理开销为 0 B。
- 轨道线是屏幕空间四边形条带。在两个 1080p 原版截图的近水平弧段逐像素检查，GUI 缩放 2 时第 656 列的第 169、170 行着色，GUI 缩放 3 时第 560 列的第 213、214 行着色。坐标从 0 起算，两处相邻行均为背景色。[GUI 2](evidence/vanilla-picking-2.png) · [GUI 3](evidence/vanilla-picking-3.png)

### 拾取

使用实际界面的拾取函数。轨道样本来自可见线段的中点，沿法线偏移。手柄样本来自六个端点，分别沿横向和纵向偏移。容差为 6 个物理像素。容差内取 0、±2、±4、±6 px。容差外取 ±8、±10 px。轨道样本以命中轨道为准，手柄样本要求命中对应方向。容差外的误点是命中邻近的轨道、节点、标记或手柄。

| 渲染与 GUI 缩放 | 轨道命中 | 轨道容差外误点 | 手柄命中 | 手柄容差外误点 |
| --- | ---: | ---: | ---: | ---: |
| 原版 2、原版 3、Iris 2、Iris 3，各组结果相同 | 182/182 | 8/104（7.69%） | 84/84 | 8/48（16.67%） |

### 负载

3 个天体、20 艘飞船、8 个串联节点和 2,694 个条带。预热 80 帧后连续取 240 帧。整帧以相邻渲染帧的时间间隔计，地图 CPU 用时以 `Screen.render` 调用计。两组的整帧 P95 均超过 40 FPS 对应的 25 ms。[负载工况](evidence/vanilla-load.png)

| 渲染 | 整帧 P50 | 整帧 P95 | 整帧最大值 | 地图 CPU P50 | 地图 CPU P95 |
| --- | ---: | ---: | ---: | ---: | ---: |
| 原版 | 25.93 ms | 33.16 ms | 274.46 ms | 2.55 ms | 3.50 ms |
| Iris | 25.48 ms | 30.15 ms | 175.69 ms | 2.70 ms | 3.40 ms |

### 远档卫星转移

母星停车轨道高度 9 km，卫星轨道半径 590 km。霍曼加速量为 241.8 m/s，起算后 65 s 点火。卫星相位相对正面交会偏移 −0.24 rad，使轨迹从卫星后方飞掠并返回母星。预测复用现有 `OrbitalSystem` 的拼接圆锥求解器，切换影响球的相邻段端点连续。

| 事件 | 起算后时间 |
| --- | ---: |
| 进入卫星影响球 | 3,704.70 s |
| 离开卫星影响球 | 4,670.80 s |
| 预测撞击母星 | 6,801.73 s |

琥珀色为出发段，青色为卫星影响球内的飞掠段，紫色为返回段。总览同时显示三段。卫星在图中取飞掠近点时的位置。[转移总览](evidence/vanilla-transfer.png) · [卫星飞掠局部](evidence/vanilla-flyby.png)

## 构建

```powershell
.\gradlew.bat --offline build
.\gradlew.bat --offline -PorbitMap3d build
```
